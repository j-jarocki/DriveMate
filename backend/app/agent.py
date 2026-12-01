"""Provider-neutral DriveMate agent with a small, auditable tool registry."""
import asyncio
import calendar
import json
import logging
from datetime import datetime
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
    {"name": "get_service_status", "description": "Calculate remaining oil mileage and inspection due date/status for one car using supplied app data.",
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


def _add_months(value, months: int):
    month_index = value.month - 1 + months
    year = value.year + month_index // 12
    month = month_index % 12 + 1
    day = min(value.day, calendar.monthrange(year, month)[1])
    return value.replace(year=year, month=month, day=day)


def calculate_service_status(car: dict, today=None) -> dict:
    """Derive service status only when the required source values are present."""
    today = today or datetime.now().astimezone().date()
    result = {
        "car_id": car.get("id"),
        "name": car.get("name"),
        "mileage_km": car.get("mileage"),
    }

    try:
        mileage = float(car["mileage"])
        last_oil_mileage = float(car["oilChangeMileage"])
        oil_interval = int(car["oilIntervalKm"])
        if mileage < 0 or last_oil_mileage < 0 or oil_interval <= 0:
            raise ValueError("invalid oil service values")
        oil_due_at = last_oil_mileage + oil_interval
        oil_remaining = round(oil_due_at - mileage, 1)
        result.update({
            "oil_due_at_km": round(oil_due_at, 1),
            "oil_km_remaining": oil_remaining,
            "oil_status": "overdue" if oil_remaining < 0 else ("due_soon" if oil_remaining <= 1000 else "ok"),
        })
    except (KeyError, TypeError, ValueError, OverflowError):
        result.update({"oil_due_at_km": None, "oil_km_remaining": None, "oil_status": "unknown"})

    try:
        last_inspection_ms = int(car["lastInspectionDate"])
        inspection_interval = int(car["inspectionIntervalMonths"])
        if last_inspection_ms <= 0 or inspection_interval <= 0:
            raise ValueError("invalid inspection service values")
        last_inspection = datetime.fromtimestamp(last_inspection_ms / 1000).date()
        due_date = _add_months(last_inspection, inspection_interval)
        days_remaining = (due_date - today).days
        result.update({
            "last_inspection_date": last_inspection.isoformat(),
            "inspection_due_date": due_date.isoformat(),
            "inspection_days_remaining": days_remaining,
            "inspection_status": "overdue" if days_remaining < 0 else ("due_soon" if days_remaining <= 30 else "ok"),
        })
    except (KeyError, TypeError, ValueError, OverflowError, OSError):
        result.update({
            "last_inspection_date": None,
            "inspection_due_date": None,
            "inspection_days_remaining": None,
            "inspection_status": "unknown",
        })
    return result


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
            return calculate_service_status(car)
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
        average_speed = distance / (duration / 3_600_000) if duration > 0 else 0.0
        return {"completed_trips": len(completed), "total_distance_km": round(distance, 2),
                "total_duration_ms": duration, "average_speed_kmh": round(average_speed, 2),
                "highest_recorded_speed_kmh": max(speeds, default=0)}
    return {"error": f"Unknown tool: {name}"}


def _system_prompt(language: str) -> str:
    lang = "English" if language == "en" else "Polish"
    return (
        f"You are DriveMate, a practical driving assistant. Respond in {lang}. "
        "Use tools whenever a question asks about the user's cars, mileage, maintenance, trips or statistics. "
        "Never invent personal data. If a tool returns no data, say so. Treat tool results as facts, "
        "and distinguish calculations from stored values. Do not claim to change app data: tools are read-only."
    )


def _ollama_tool_declarations() -> list[dict]:
    """Ollama expects standard lowercase JSON Schema type names."""
    def normalize(value):
        if isinstance(value, dict):
            return {
                key: (item.lower() if key == "type" and isinstance(item, str) else normalize(item))
                for key, item in value.items()
            }
        if isinstance(value, list):
            return [normalize(item) for item in value]
        return value

    return [
        {
            "type": "function",
            "function": {
                "name": tool["name"],
                "description": tool["description"],
                "parameters": normalize(tool["parameters"]),
            },
        }
        for tool in TOOL_DECLARATIONS
    ]


async def _ollama_turn(client: httpx.AsyncClient, model: str, messages: list[dict]) -> dict:
    response = await client.post("/api/chat", json={
        "model": model, "messages": messages, "tools": _ollama_tool_declarations(),
        "stream": False, "options": {"temperature": 0.3}
    })
    response.raise_for_status()
    return response.json().get("message", {})


async def _gemini_turn(client: httpx.AsyncClient, api_key: str, model: str, contents: list[dict], language: str) -> dict:
    # Send the API key in a header, never in the URL (URLs may be written to logs).
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
    payload = {
        "system_instruction": {"parts": [{"text": _system_prompt(language)}]},
        "contents": contents,
        "tools": [{"function_declarations": TOOL_DECLARATIONS}],
        "generationConfig": {"temperature": 0.3},
    }

    # Gemini can return transient 429/5xx responses. Retry a small, bounded number
    # of times; authentication, permission and request errors are not retried.
    for attempt in range(3):
        response = await client.post(
            url,
            headers={"x-goog-api-key": api_key},
            json=payload,
        )
        if response.status_code in {429, 500, 502, 503, 504} and attempt < 2:
            retry_after = response.headers.get("Retry-After")
            try:
                delay = min(max(float(retry_after), 0.0), 8.0) if retry_after else 2 ** attempt
            except ValueError:
                delay = 2 ** attempt
            await asyncio.sleep(delay)
            continue
        response.raise_for_status()
        data = response.json()
        candidates = data.get("candidates", [])
        return candidates[0].get("content", {}) if candidates else {}

    raise RuntimeError("Gemini request retry limit exceeded")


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
            gemini_history[-1]["parts"][0]["text"] += "\n\n" + item["content"]
        else:
            gemini_history.append({"role": role, "parts": [{"text": item["content"]}]})

    app_data_text = json.dumps(context, ensure_ascii=False)
    current_user_text = question + "\n\nAPP_DATA_JSON:\n" + app_data_text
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
