"""Provider-neutral DriveMate agent with a small, auditable tool registry."""
import asyncio
import calendar
import json
import logging
import os
import random
import sys
from pathlib import Path

from .process_utils import run_process_with_timeout
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from typing import Any

import httpx

logger = logging.getLogger("drivemate.agent")

TOOL_DECLARATIONS = [
    {"name": "get_user_cars", "description": "List the user's cars from the supplied app data.",
     "parameters": {"type": "OBJECT", "properties": {}, "required": []}},
    {"name": "get_car_details", "description": "Get one car by its numeric id.",
     "parameters": {"type": "OBJECT", "properties": {"car_id": {"type": "INTEGER", "minimum": 1, "maximum": 2147483647}}, "required": ["car_id"]}},
    {"name": "get_car_mileage", "description": "Get current mileage for one car.",
     "parameters": {"type": "OBJECT", "properties": {"car_id": {"type": "INTEGER", "minimum": 1, "maximum": 2147483647}}, "required": ["car_id"]}},
    {"name": "get_service_status", "description": "Calculate remaining oil mileage and inspection due date/status for one car using supplied app data.",
     "parameters": {"type": "OBJECT", "properties": {"car_id": {"type": "INTEGER", "minimum": 1, "maximum": 2147483647}}, "required": ["car_id"]}},
    {"name": "get_trip_history", "description": "List recent trips. Optional limit defaults to 10.",
     "parameters": {"type": "OBJECT", "properties": {"limit": {"type": "INTEGER", "minimum": 1, "maximum": 50}}, "required": []}},
    {"name": "get_trip_details", "description": "Get one trip by its numeric id.",
     "parameters": {"type": "OBJECT", "properties": {"trip_id": {"type": "INTEGER", "minimum": 1, "maximum": 2147483647}}, "required": ["trip_id"]}},
    {"name": "analyze_driving_statistics", "description": "Calculate distance, duration and average/max speed from supplied trip history.",
     "parameters": {"type": "OBJECT", "properties": {}, "required": []}},
]


class ToolCallRejected(ValueError):
    """A model-proposed tool call failed backend allowlist or schema checks."""

    def __init__(self, category: str, message: str):
        super().__init__(message)
        self.category = category


def validate_tool_arguments(name: str, args: Any) -> dict:
    """Validate a model-proposed call against the seven backend-owned declarations."""
    if not isinstance(name, str):
        raise ToolCallRejected("security_blocked", "Tool name must be a string.")
    if name == "_test_sleep" and os.environ.get("DRIVEMATE_TEST_TOOLS") == "1":
        if not isinstance(args, dict) or set(args) - {"seconds", "pid_file"}:
            raise ToolCallRejected("validation_error", "Invalid test-tool arguments.")
        seconds = args.get("seconds")
        if not isinstance(seconds, (int, float)) or isinstance(seconds, bool) or not 0 <= seconds <= 60:
            raise ToolCallRejected("validation_error", "Invalid test-tool duration.")
        pid_file = args.get("pid_file")
        if pid_file is not None and not isinstance(pid_file, str):
            raise ToolCallRejected("validation_error", "Invalid test-tool PID file.")
        return {"seconds": seconds, "pid_file": pid_file}
    schemas = {item["name"]: item["parameters"] for item in TOOL_DECLARATIONS}
    schema = schemas.get(name)
    if schema is None:
        raise ToolCallRejected("security_blocked", "Tool is not in the allowed registry.")
    if not isinstance(args, dict):
        raise ToolCallRejected("validation_error", "Tool arguments must be a JSON object.")

    properties = schema.get("properties", {}) or {}
    unknown = set(args) - set(properties)
    if unknown:
        raise ToolCallRejected("validation_error", "Tool arguments contain unsupported fields.")

    for required in schema.get("required", []) or []:
        if required not in args:
            raise ToolCallRejected("validation_error", f"Missing required argument: {required}.")

    for key, value in args.items():
        spec = properties[key]
        expected = str(spec.get("type", "")).lower()
        valid = (
            (expected == "integer" and isinstance(value, int) and not isinstance(value, bool))
            or (expected == "number" and isinstance(value, (int, float)) and not isinstance(value, bool))
            or (expected == "string" and isinstance(value, str))
            or (expected == "boolean" and isinstance(value, bool))
            or (expected == "object" and isinstance(value, dict))
            or (expected == "array" and isinstance(value, list))
        )
        if not valid:
            raise ToolCallRejected("validation_error", f"Invalid type for argument: {key}.")
        if expected in {"integer", "number"}:
            if "minimum" in spec and value < spec["minimum"]:
                raise ToolCallRejected("validation_error", f"Argument is below the minimum: {key}.")
            if "maximum" in spec and value > spec["maximum"]:
                raise ToolCallRejected("validation_error", f"Argument exceeds the maximum: {key}.")
        if expected == "string" and len(value) > spec.get("maxLength", 200):
            raise ToolCallRejected("validation_error", f"Argument is too long: {key}.")
        if expected == "array" and len(value) > spec.get("maxItems", 50):
            raise ToolCallRejected("validation_error", f"Argument contains too many items: {key}.")

    return args


def dispatch_tool(name: str, args: Any, context: dict) -> dict:
    """Validated, isolated tool execution with a hard process timeout."""
    try:
        safe_args = validate_tool_arguments(name, args)
    except ToolCallRejected as exc:
        logger.warning("Blocked tool call name=%s category=%s", str(name)[:80], exc.category)
        return {"error": {"category": exc.category, "message": str(exc)}}

    try:
        timeout_s = float(os.environ.get("DRIVEMATE_TOOL_TIMEOUT_S", "5"))
        timeout_s = min(max(timeout_s, 0.1), 30.0)
    except ValueError:
        timeout_s = 5.0

    backend_dir = Path(__file__).resolve().parents[1]
    allowed_env = {"PATH", "SYSTEMROOT", "SystemRoot", "WINDIR", "TEMP", "TMP", "HOME", "USERPROFILE"}
    child_env = {key: value for key, value in os.environ.items() if key in allowed_env}
    child_env["PYTHONPATH"] = str(backend_dir)
    child_env["PYTHONIOENCODING"] = "utf-8"
    if os.environ.get("DRIVEMATE_TEST_TOOLS") == "1":
        child_env["DRIVEMATE_TEST_TOOLS"] = "1"
    payload = json.dumps({"name": name, "args": safe_args, "context": context}, ensure_ascii=False)

    try:
        process = run_process_with_timeout(
            [sys.executable, "-m", "app.tool_worker"],
            input_text=payload,
            timeout_s=timeout_s,
            cwd=str(backend_dir),
            env=child_env,
        )
    except OSError:
        logger.exception("Could not start tool worker name=%s", str(name)[:80])
        return {"error": {"category": "tool_error", "message": "Tool worker could not be started."}}

    if process.timed_out:
        logger.warning("Tool timeout name=%s timeout_s=%.2f pid=%s", name, timeout_s, process.pid)
        return {"error": {"category": "tool_timeout", "message": "Tool execution timed out."}}
    if process.returncode != 0:
        logger.error("Tool worker failed name=%s returncode=%s", name, process.returncode)
        return {"error": {"category": "tool_error", "message": "Tool worker failed."}}
    if len(process.stdout.encode("utf-8")) > 256_000:
        logger.warning("Tool result exceeded size limit name=%s", name)
        return {"error": {"category": "tool_error", "message": "Tool result is too large."}}
    try:
        worker_result = json.loads(process.stdout)
    except (TypeError, ValueError):
        logger.error("Tool worker returned invalid JSON name=%s", name)
        return {"error": {"category": "tool_error", "message": "Tool worker returned an invalid result."}}
    if not worker_result.get("ok"):
        category = worker_result.get("category", "tool_error")
        if category not in {"validation_error", "security_blocked", "tool_timeout", "tool_error"}:
            category = "tool_error"
        return {"error": {"category": category, "message": worker_result.get("message", "Tool execution failed.")}}
    return worker_result.get("result")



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

def _retry_after_seconds(value: str | None) -> float | None:
    if not value:
        return None
    try:
        return max(0.0, float(value))
    except ValueError:
        try:
            retry_at = parsedate_to_datetime(value)
            if retry_at.tzinfo is None:
                retry_at = retry_at.replace(tzinfo=timezone.utc)
            return max(0.0, (retry_at - datetime.now(timezone.utc)).total_seconds())
        except (TypeError, ValueError, OverflowError):
            return None


async def _gemini_turn(client: httpx.AsyncClient, api_key: str, model: str, contents: list[dict], language: str) -> dict:
    # Send the API key in a header, never in the URL (URLs may be written to logs).
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
    payload = {
        "system_instruction": {"parts": [{"text": _system_prompt(language)}]},
        "contents": contents,
        "tools": [{"function_declarations": TOOL_DECLARATIONS}],
        "generationConfig": {"temperature": 0.3},
    }

    # Retry only the transient status codes agreed for DriveMate. Do not retry
    # 400/401/403/404/422; respect Retry-After (including HTTP-date) and add jitter.
    for attempt in range(3):
        response = await client.post(
            url,
            headers={"x-goog-api-key": api_key},
            json=payload,
        )
        if response.status_code in {429, 502, 503, 504} and attempt < 2:
            retry_after = _retry_after_seconds(response.headers.get("Retry-After"))
            if retry_after is not None and retry_after > 8.0:
                break  # do not violate a long Retry-After; let provider failover handle it
            delay = retry_after if retry_after is not None else float(2 ** attempt)
            delay += random.uniform(0.0, min(0.25, delay * 0.1))
            await asyncio.sleep(delay)
            continue
        response.raise_for_status()
        data = response.json()
        candidates = data.get("candidates", [])
        return candidates[0].get("content", {}) if candidates else {}

    response.raise_for_status()
    raise RuntimeError("Gemini request retry limit exceeded")


def _fallback_allowed(exc: Exception) -> bool:
    """Only transient provider/network failures may advance to another target."""
    if isinstance(exc, httpx.HTTPStatusError):
        return exc.response.status_code in {429, 502, 503, 504}
    return isinstance(exc, (httpx.TimeoutException, httpx.ConnectError, httpx.NetworkError))


def _provider_order(provider: str, ollama_model: str, gemini_key: str,
                    gemini_model: str, gemini_alt_model: str,
                    gemini_fallback_to_ollama: bool, auto_order: str) -> list[tuple[str, str]]:
    """Build the agreed provider/model chain while keeping forced Ollama isolated."""
    if provider == "ollama":
        return [("ollama", ollama_model)] if ollama_model else [("ollama", "")]

    if provider == "gemini":
        if not gemini_key:
            return [("gemini", gemini_model)]
        chain = [("gemini", gemini_model)]
        if gemini_alt_model and gemini_alt_model != gemini_model:
            chain.append(("gemini", gemini_alt_model))
        if gemini_fallback_to_ollama and ollama_model:
            chain.append(("ollama", ollama_model))
        return chain

    allowed = {
        "gemini": ("gemini", gemini_model),
        "gemini_alt": ("gemini", gemini_alt_model),
        "ollama": ("ollama", ollama_model),
    }
    chain = []
    raw_order = auto_order or "gemini,gemini_alt,ollama"
    for item in raw_order.split(","):
        target = allowed.get(item.strip().lower())
        if target is None or target in chain:
            continue
        model_provider, model_name = target
        if model_provider == "gemini" and (not gemini_key or not model_name):
            continue
        if model_provider == "ollama" and not model_name:
            continue
        chain.append(target)
    return chain


async def run_agent(question: str, language: str, provider: str, context: dict,
                    ollama_url: str, ollama_model: str, gemini_key: str, gemini_model: str,
                    history: list[dict] | None = None, gemini_alt_model: str = "",
                    gemini_fallback_to_ollama: bool = True,
                    auto_order: str = "gemini,gemini_alt,ollama",
                    metadata: dict[str, Any] | None = None) -> tuple[str, str, list[str]]:
    provider = provider.lower()
    if provider not in {"ollama", "gemini", "auto"}:
        raise ValueError("provider must be ollama, gemini or auto")
    order = _provider_order(provider, ollama_model, gemini_key, gemini_model,
                            gemini_alt_model, gemini_fallback_to_ollama, auto_order)
    if not order:
        raise RuntimeError("No configured AI provider is available.")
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
    executed_tool_results = {}

    def record_success(selected_provider: str, selected_model: str) -> None:
        if metadata is None:
            return
        metadata.update({
            "requested_provider": provider,
            "provider": selected_provider,
            "model": selected_model,
            "fallback_used": (selected_provider, selected_model) != order[0],
            "fallback_reason": "; ".join(errors) or None,
        })
    tools_used = []

    def execute_once(name, args):
        # Reuse results across provider fallback for an identical read-only tool call.
        args_key = json.dumps(args, ensure_ascii=False, sort_keys=True, separators=(",", ":"), default=str)
        key = (name if isinstance(name, str) else repr(name), args_key)
        if key not in executed_tool_results:
            executed_tool_results[key] = dispatch_tool(name, args, context)
        if isinstance(name, str) and name not in tools_used:
            tools_used.append(name)
        return executed_tool_results[key]

    for selected, selected_model in order:
        try:
            if selected == "ollama":
                if not selected_model:
                    raise RuntimeError("OLLAMA_MODEL is not configured")
                async with httpx.AsyncClient(base_url=ollama_url.rstrip("/"), timeout=180) as client:
                    messages = ([{"role": "system", "content": _system_prompt(language)}]
                                + safe_history
                                + [{"role": "user", "content": current_user_text}])
                    for _ in range(6):
                        message = await _ollama_turn(client, selected_model, messages)
                        tool_calls = message.get("tool_calls") or []
                        messages.append(message)
                        if not tool_calls:
                            answer = (message.get("content") or "").strip()
                            if not answer:
                                raise RuntimeError("Ollama returned an empty answer")
                            record_success(selected, selected_model)
                            return answer, selected, tools_used
                        for call in tool_calls:
                            fn = call.get("function", {})
                            name = fn.get("name", "")
                            args = fn.get("arguments", {})
                            if isinstance(args, str):
                                try:
                                    args = json.loads(args)
                                except ValueError:
                                    args = None
                            result = execute_once(name, args)
                            messages.append({"role": "tool", "content": json.dumps(result, ensure_ascii=False),
                                             "tool_name": name})
                    raise RuntimeError("Agent exceeded tool-call limit")
            else:
                if not gemini_key:
                    raise RuntimeError("GEMINI_API_KEY is not configured")
                async with httpx.AsyncClient(timeout=180) as client:
                    contents = gemini_history + [{"role": "user", "parts": [{"text": current_user_text}]}]
                    for _ in range(6):
                        content = await _gemini_turn(client, gemini_key, selected_model, contents, language)
                        parts = content.get("parts", [])
                        function_calls = [p["functionCall"] for p in parts if "functionCall" in p]
                        if not function_calls:
                            answer = "".join(p.get("text", "") for p in parts).strip()
                            if not answer:
                                raise RuntimeError("Gemini returned an empty answer")
                            record_success(selected, selected_model)
                            return answer, selected, tools_used
                        contents.append(content)
                        responses = []
                        for call in function_calls:
                            name, args = call.get("name", ""), call.get("args", {})
                            result = execute_once(name, args)
                            response_name = name if isinstance(name, str) and name else "unknown_tool"
                            responses.append({"functionResponse": {"name": response_name, "response": result}})
                        contents.append({"role": "user", "parts": responses})
                    raise RuntimeError("Agent exceeded tool-call limit")
        except Exception as exc:
            logger.warning("Agent target failed provider=%s model=%s error_type=%s",
                           selected, selected_model, type(exc).__name__)
            errors.append(f"{selected}/{selected_model}: {type(exc).__name__}")
            has_next = (selected, selected_model) != order[-1]
            forced_gemini_fallback = provider == "gemini" and gemini_fallback_to_ollama
            may_advance = provider == "auto" or forced_gemini_fallback
            if not (has_next and may_advance and _fallback_allowed(exc)):
                raise
            logger.info("Agent failover provider=%s model=%s", selected, selected_model)
    raise RuntimeError("All AI providers failed: " + "; ".join(errors))
