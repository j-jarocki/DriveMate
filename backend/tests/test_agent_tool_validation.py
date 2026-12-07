"""Security regression tests for the provider-facing DriveMate tool boundary."""
import unittest
from unittest.mock import patch

from app.agent import TOOL_DECLARATIONS, ToolCallRejected, dispatch_tool, validate_tool_arguments


class ToolArgumentValidationTests(unittest.TestCase):
    def test_only_declared_tools_are_allowed(self):
        names = {item["name"] for item in TOOL_DECLARATIONS}
        self.assertEqual(len(names), 7)
        with self.assertRaises(ToolCallRejected) as caught:
            validate_tool_arguments("run_shell", {})
        self.assertEqual(caught.exception.category, "security_blocked")

    def test_non_string_tool_name_is_rejected(self):
        for name in (None, [], {}):
            with self.subTest(name=name), self.assertRaises(ToolCallRejected):
                validate_tool_arguments(name, {})

    def test_arguments_must_be_an_object(self):
        with self.assertRaises(ToolCallRejected):
            validate_tool_arguments("get_car_details", ["7"])

    def test_required_car_id_is_enforced(self):
        with self.assertRaises(ToolCallRejected):
            validate_tool_arguments("get_car_details", {})

    def test_boolean_is_not_accepted_as_integer(self):
        with self.assertRaises(ToolCallRejected):
            validate_tool_arguments("get_car_details", {"car_id": True})

    def test_car_id_must_be_in_range(self):
        for value in (0, -1, 2147483648):
            with self.subTest(value=value), self.assertRaises(ToolCallRejected):
                validate_tool_arguments("get_car_details", {"car_id": value})

    def test_unknown_fields_are_rejected(self):
        with self.assertRaises(ToolCallRejected):
            validate_tool_arguments("get_trip_details", {"trip_id": 1, "path": "../../secret"})

    def test_trip_history_limit_is_bounded(self):
        self.assertEqual(validate_tool_arguments("get_trip_history", {"limit": 50}), {"limit": 50})
        for value in (0, 51, True, "10"):
            with self.subTest(value=value), self.assertRaises(ToolCallRejected):
                validate_tool_arguments("get_trip_history", {"limit": value})

    def test_empty_arguments_are_valid_for_no_argument_tools(self):
        self.assertEqual(validate_tool_arguments("get_user_cars", {}), {})
        self.assertEqual(validate_tool_arguments("analyze_driving_statistics", {}), {})

    def test_invalid_call_never_reaches_executor(self):
        with patch("app.agent.execute_tool") as execute:
            result = dispatch_tool("get_car_details", {"car_id": "7"}, {"cars": []})
        execute.assert_not_called()
        self.assertEqual(result["error"]["category"], "validation_error")


if __name__ == "__main__":
    unittest.main()
