"""Tests for structured JSON output validation."""
import json
import unittest

from app.agent import ModelOutputValidationError, validate_json_output


class JSONOutputValidationTests(unittest.TestCase):
    def test_valid_json_is_normalized(self):
        result = validate_json_output('{"answer":"Gotowe","facts":["Fakt 1"]}')
        self.assertEqual(json.loads(result), {"answer": "Gotowe", "facts": ["Fakt 1"]})

    def test_markdown_fence_and_preamble_are_repaired(self):
        raw = 'Wynik:\n```json\n{"answer":"Odpowiedź","facts":[]}\n```'
        result = validate_json_output(raw)
        self.assertEqual(json.loads(result)["answer"], "Odpowiedź")

    def test_malformed_json_is_rejected(self):
        with self.assertRaises(ModelOutputValidationError):
            validate_json_output('{"answer": "missing closing brace"')

    def test_wrong_schema_is_rejected(self):
        with self.assertRaises(ModelOutputValidationError):
            validate_json_output('{"result":"not the agreed schema"}')


if __name__ == "__main__":
    unittest.main()
