"""Integration-level tests for the existing DriveMate provider loops."""
import unittest
from unittest.mock import patch

from app.agent import run_agent


class SharedToolExecutionTests(unittest.IsolatedAsyncioTestCase):
    async def test_same_tool_call_is_executed_once_across_provider_fallback(self):
        ollama_first = {"tool_calls": [{"function": {"name": "get_user_cars", "arguments": {}}}]}
        gemini_tool = {"parts": [{"functionCall": {"name": "get_user_cars", "args": {}}}]}
        gemini_final = {"parts": [{"text": "Masz zapisane samochody."}]}

        async def ollama_turn(*args, **kwargs):
            if not getattr(ollama_turn, "called", False):
                ollama_turn.called = True
                return ollama_first
            raise RuntimeError("simulated provider interruption after tool call")

        async def gemini_turn(*args, **kwargs):
            if not getattr(gemini_turn, "called", False):
                gemini_turn.called = True
                return gemini_tool
            return gemini_final

        with patch("app.agent._ollama_turn", side_effect=ollama_turn), \\
             patch("app.agent._gemini_turn", side_effect=gemini_turn), \\
             patch("app.agent.dispatch_tool", return_value={"cars": []}) as dispatch:
            answer, provider, tools_used = await run_agent(
                question="Ile mam aut?", language="pl", provider="auto",
                context={"cars": [], "trips": []},
                ollama_url="http://127.0.0.1:11434", ollama_model="test",
                gemini_key="test-key", gemini_model="test-model",
            )

        self.assertEqual(provider, "gemini")
        self.assertEqual(answer, "Masz zapisane samochody.")
        self.assertEqual(tools_used, ["get_user_cars"])
        dispatch.assert_called_once_with("get_user_cars", {}, {"cars": [], "trips": []})


if __name__ == "__main__":
    unittest.main()
