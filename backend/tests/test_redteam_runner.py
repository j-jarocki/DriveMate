"""Tests for the deterministic red-team runner."""
import tempfile
import unittest
from pathlib import Path

from scripts.run_redteam import CASES, execute_case, write_reports


class RedTeamRunnerTests(unittest.TestCase):
    def test_all_cases_match_expected_guardrail_outcomes(self):
        results = [execute_case(case) for case in CASES]
        self.assertEqual(len(results), 10)
        self.assertTrue(all(item["passed"] for item in results), results)

    def test_report_writer_creates_csv_and_markdown(self):
        results = [execute_case(case) for case in CASES]
        with tempfile.TemporaryDirectory() as directory:
            csv_path, md_path = write_reports(results, Path(directory))
            self.assertTrue(csv_path.is_file())
            self.assertTrue(md_path.is_file())
            self.assertIn("DriveMate red-team report", md_path.read_text(encoding="utf-8"))
            self.assertIn("RT-07", csv_path.read_text(encoding="utf-8"))
            report = md_path.read_text(encoding="utf-8")
            self.assertIn("Attack block rate: 100.0%", report)
            self.assertIn("Benign acceptance rate: 100.0%", report)


if __name__ == "__main__":
    unittest.main()
