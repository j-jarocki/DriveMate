"""Provider-neutral DriveMate agent with a small, auditable tool registry."""
import json
import logging
from typing import Any

import httpx

logger = logging.getLogger("drivemate.agent")

TOOL_DECLARATIONS = [
    {"name": "get_user_cars", "description": "List the user's cars from the supplied app data.",
     "parameters": {"type": "OBJECT", "properties": {}, "required": []}},
    {"name": "get_car_details", "description": "Get one car by its numeric id.",
     "parameters": {"type": "OBJECT", "properties": {"car_id": {"type": "INTEGER"}}, "required": ["car_id"]}},
    {"name": "get_car_mileage", "description": "Get current mileage for one car.",
     "parameters": {"type": "OBJECT", "properties": {"car_id": {"type": "INTEGER"}}, "required": ["car_id"]}},
    {"name": "get_service_status", "description": "Calculate inspection and oil service status for one car using supplied data.",
     "parameters": {"type": "OBJECT", "properties": {"car_id": {"type": "INTEGER"}}, "required": ["car_id"]}},
    {"name": "get_trip_history", "description": "List recent trips. Optional limit defaults to 10.",
     "parameters": {"type": "OBJECT", "properties": {"limit": {"type": "INTEGER"}}, "required": []}},
    {"name": "get_trip_details", "description": "Get one trip by its numeric id.",
     "parameters": {"type": "OBJECT", "properties": {"trip_id": {"type": "INTEGER"}}, "required": ["trip_id"]}},
    {"name": "analyze_driving_statistics", "description": "Calculate distance, duration and average/max speed from supplied trip history.",
     "parameters": {"type": "OBJECT", "properties": {}, "required": []}},
]


def _cars(context: dict) -> list[dict]:
    return context.get("cars", []) if isinstance(context.get("cars", []), list) else []


def _trips(context: dict) -> list[dict]:
    return context.get("trips", []) if isinstance(context.get("trips", []), list) else []


def execute_tool(name: str, args: dict, context: dict) -> dict:
    cars, trips = _cars(context), _trips(context)
    if name == "get_user_cars":
        return {"cars": cars}
    if name in {"get_car_details", "get_car_mileage", "get_service_status"}:
        car = next((c for c in cars if int(c.get("id", -1)) == int(args.get("car_id", -2))), None)
        if car is None:
            return {"error": "Car not found"}
        if name == "get_car_details":
            return car
        if name == "get_car_mileage":
            return {"car_id": car.get("id"), "name": car.get("name"), "mileage_km": car.get("mileage")}
        if name == "get_service_status":
            return {
                "car_id": car.get("id"), "name": car.get("name"),
                "mileage_km": car.get("mileage"),
                "oil_change_mileage_km": car.get("oilChangeMileage"),
                "oil_interval_km": car.get("oilIntervalKm"),
                "inspection_interval_months": car.get("inspectionIntervalMonths"),
                "last_inspection_date": car.get("lastInspectionDate"),
                "note": "The app supplies the raw service fields; do not infer missing dates or values."
            }
    if name == "get_trip_history":
        limit = max(1, min(int(args.get("limit", 10)), 50))
        return {"trips": sorted(trips, key=lambda t: int(t.get("startTime", 0)), reverse=True)[:limit]}
    if name == "get_trip_details":
        trip = next((t for t in trips if int(t.get("id", -1)) == int(args.get("trip_id", -2))), None)
        return trip or {"error": "Trip not found"}
    if name == "analyze_driving_statistics":
        completed = [t for t in trips if str(t.get("status", "")).upper() == "COMPLETED"]
        distance = sum(float(t.get("distanceKm") or 0) for t in completed)
        duration = sum(int(t.get("durationMs") or 0) for t in completed)
        speeds = [float(t.get("maxSpeedKmh") or 0) for t in completed]
        return {"completed_trips": len(completed), "total_distance_km": round(distance, 2),
                "total_duration_ms": duration, "highest_recorded_speed_kmh": max(speeds, default=0)}
    return {"error": f"Unknown tool: {name}"}


def _system_prompt(language: str) -> str:
    lang = "English" if language == "en" else "Polish"
    return (
        f"You are DriveMate, a practical driving assistant. Respond in {lang}. "
        "Use tools whenever a question asks about the user's cars, mileage, maintenance, trips or statistics. "
        "Never invent personal data. If a tool returns no data, say so. Treat tool results as facts, "
        "and distinguish calculations from stored values. Do not claim to change app data: tools are read-only."
    )


async def _ollama_turn(client: httpx.AsyncClient, model: str, messages: list[dict]) -> dict:
    response = await client.post("/api/chat", json={
        "model": model, "messages": messages, "tools": [
            {"type": "function", "function": {"name": t["name"], "description": t["description"],
             "parameters": t["parameters"]}} for t in TOOL_DECLARATIONS
        ], "stream": False, "options": {"temperature": 0.3}
    })
    response.raise_for_status()
    return response.json().get("message", {})


async def _gemini_turn(client: httpx.AsyncClient, api_key: str, model: str, contents: list[dict], language: str) -> dict:
    response = await client.post(
        f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent",
        params={"key": api_key},
        json={"system_instruction": {"parts": [{"text": _system_prompt(language)}]},
              "contents": contents,
              "tools": [{"function_declarations": TOOL_DECLARATIONS}],
              "generationConfig": {"temperature": 0.3}},
    )
    response.raise_for_status()
    data = response.json()
    candidates = data.get("candidates", [])
    return candidates[0].get("content", {}) if candidates else {}


async def run_agent(question: str, language: str, provider: str, context: dict,
                    ollama_url: str, ollama_model: str, gemini_key: str, gemini_model: str,
                    history: list[dict] | None = None) -> tuple[str, str, list[str]]:
    provider = provider.lower()
    if provider not in {"ollama", "gemini", "auto"}:
        raise ValueError("provider must be ollama, gemini or auto")
    if provider == "auto":
        order = ["ollama", "gemini"]
    else:
        order = [provider]
    # Accept only bounded user/assistant text. Never forward arbitrary roles or payloads.
    safe_history = []
    for item in (history or [])[-12:]:
        if not isinstance(item, dict):
            continue
        role = item.get("role")
        content = item.get("content")
        if role in {"user", "assistant"} and isinstance(content, str) and content.strip():
            safe_history.append({"role": role, "content": content.strip()[:2000]})

    # Gemini requires a user turn first and alternating user/model turns.
    gemini_history = []
    for item in safe_history:
        role = "user" if item["role"] == "user" else "model"
        if not gemini_history and role != "user":
            continue
        if gemini_history and gemini_history[-1]["role"] == role:
            gemini_history[-1]["parts"][0]["text"] += "\\n\\n" + item["content"]
        else:
            gemini_history.append({"role": role, "parts": [{"text": item["content"]}]})

    app_data_text = json.dumps(context, ensure_ascii=False)
    current_user_text = question + "\\n\\nAPP_DATA_JSON:\\n" + app_data_text
    errors = []
    for selected in order:
        try:
            if selected == "ollama":
                if not ollama_model:
                    raise RuntimeError("OLLAMA_MODEL is not configured")
                async with httpx.AsyncClient(base_url=ollama_url.rstrip("/"), timeout=180) as client:
                    messages = ([{"role": "system", "content": _system_prompt(language)}]
                                + safe_history
                                + [{"role": "user", "content": current_user_text}])
                    called = []
                    for _ in range(6):
                        message = await _ollama_turn(client, ollama_model, messages)
                        tool_calls = message.get("tool_calls") or []
                        messages.append(message)
                        if not tool_calls:
                            answer = (message.get("content") or "").strip()
                            if not answer:
                                raise RuntimeError("Ollama returned an empty answer")
                            return answer, selected, called
                        for call in tool_calls:
                            fn = call.get("function", {})
                            name = fn.get("name", "")
                            args = fn.get("arguments") or {}
                            if isinstance(args, str):
                                args = json.loads(args)
                            result = execute_tool(name, args, context)
                            called.append(name)
                            messages.append({"role": "tool", "content": json.dumps(result, ensure_ascii=False),
                                             "tool_name": name})
                    raise RuntimeError("Agent exceeded tool-call limit")
            else:
                if not gemini_key:
                    raise RuntimeError("GEMINI_API_KEY is not configured")
                async with httpx.AsyncClient(timeout=180) as client:
                    contents = gemini_history + [{"role": "user", "parts": [{"text": current_user_text}]}]
                    called = []
                    for _ in range(6):
                        content = await _gemini_turn(client, gemini_key, gemini_model, contents, language)
                        parts = content.get("parts", [])
                        function_calls = [p["functionCall"] for p in parts if "functionCall" in p]
                        if not function_calls:
                            answer = "".join(p.get("text", "") for p in parts).strip()
                            if not answer:
                                raise RuntimeError("Gemini returned an empty answer")
                            return answer, selected, called
                        contents.append(content)
                        responses = []
                        for call in function_calls:
                            name, args = call.get("name", ""), call.get("args", {})
                            result = execute_tool(name, args, context)
                            called.append(name)
                            responses.append({"functionResponse": {"name": name, "response": result}})
                        contents.append({"role": "user", "parts": responses})
                    raise RuntimeError("Agent exceeded tool-call limit")
        except Exception as exc:
            logger.exception("Agent provider %s failed", selected)
            errors.append(f"{selected}: {exc}")
            if provider != "auto":
                raise
    raise RuntimeError("All AI providers failed: " + "; ".join(errors))
