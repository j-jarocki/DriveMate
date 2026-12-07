"""Isolated worker for the existing read-only DriveMate tools."""
import json
import os
import sys
import time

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
        if name == "_test_sleep" and os.environ.get("DRIVEMATE_TEST_TOOLS") == "1":
            pid_file = args.get("pid_file")
            if pid_file:
                with open(pid_file, "w", encoding="utf-8") as handle:
                    handle.write(str(os.getpid()))
            time.sleep(args["seconds"])
            result = {"slept": args["seconds"]}
        else:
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
