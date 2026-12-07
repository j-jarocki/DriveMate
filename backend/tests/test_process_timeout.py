"""Tests for hard process deadlines used by model tools."""
import json
import os
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

from app.agent import dispatch_tool

from app.process_utils import run_process_with_timeout


class ProcessTimeoutTests(unittest.TestCase):

    @staticmethod
    def _pid_exists(pid: int) -> bool:
        try:
            os.kill(pid, 0)
            return True
        except ProcessLookupError:
            return False
        except PermissionError:
            return True
        except OSError:
            return False

    def test_drive_agent_dispatcher_times_out_its_tool_worker(self):
        with tempfile.TemporaryDirectory() as directory:
            pid_file = os.path.join(directory, "tool-worker.pid")
            with patch.dict(os.environ, {
                "DRIVEMATE_TEST_TOOLS": "1",
                "DRIVEMATE_TOOL_TIMEOUT_S": "0.25",
            }):
                started = time.monotonic()
                result = dispatch_tool(
                    "_test_sleep",
                    {"seconds": 20, "pid_file": pid_file},
                    {"cars": [], "trips": []},
                )
                elapsed = time.monotonic() - started

            self.assertEqual(result["error"]["category"], "tool_timeout")
            self.assertLess(elapsed, 4.0)
            self.assertTrue(os.path.isfile(pid_file), "Test worker did not start.")
            with open(pid_file, encoding="utf-8") as handle:
                worker_pid = int(handle.read())
            self.assertFalse(self._pid_exists(worker_pid), "Timed-out tool worker is still alive.")

    def test_worker_process_is_killed_after_timeout(self):
        result = run_process_with_timeout(
            [sys.executable, "-c", "import time; time.sleep(10)"],
            input_text="",
            timeout_s=0.2,
        )
        self.assertTrue(result.timed_out)
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(self._pid_exists(result.pid), "Timed-out subprocess is still alive.")

    def test_worker_process_returns_payload_before_deadline(self):
        result = run_process_with_timeout(
            [sys.executable, "-c", "import json; print(json.dumps({'ok': True}))"],
            input_text="",
            timeout_s=3,
        )
        self.assertFalse(result.timed_out)
        self.assertEqual(result.returncode, 0)
        self.assertEqual(json.loads(result.stdout), {"ok": True})


if __name__ == "__main__":
    unittest.main()
