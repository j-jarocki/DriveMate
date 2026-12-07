"""Isolated worker for the existing read-only DriveMate tools."""
import json
import sys

from app.agent import ToolCallRejected, execute_tool, validate_tool_arguments


def main() -> int:
    try:
        request = json.loads(sys.stdin.read())
        if not isinstance(request, dict):
            raise ToolCallRejected("validation_error", "Worker input must be an object.")
        name = request.get("name")
        args = validate_tool_arguments(name, request.get("args"))
        context = request.get("context")
        if not isinstance(context, dict):
            raise ToolCallRejected("validation_error", "Tool context must be an object.")
        result = execute_tool(name, args, context)
        response = {"ok": True, "result": result}
    except ToolCallRejected as exc:
        response = {"ok": False, "category": exc.category, "message": str(exc)}
    except Exception:
        response = {"ok": False, "category": "tool_error", "message": "Tool execution failed."}
    sys.stdout.write(json.dumps(response, ensure_ascii=False, separators=(",", ":")))
    sys.stdout.flush()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
