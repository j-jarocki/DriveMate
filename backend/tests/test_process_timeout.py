"""Tests for hard process deadlines used by model tools."""
import json
import sys
import unittest

from app.process_utils import run_process_with_timeout


class ProcessTimeoutTests(unittest.TestCase):
    def test_worker_process_is_killed_after_timeout(self):
        result = run_process_with_timeout(
            [sys.executable, "-c", "import time; time.sleep(10)"],
            input_text="",
            timeout_s=0.2,
        )
        self.assertTrue(result.timed_out)
        self.assertNotEqual(result.returncode, 0)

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
