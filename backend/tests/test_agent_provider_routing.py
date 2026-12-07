"""Regression tests for the agreed provider/fallback policy."""
import unittest
from unittest.mock import patch

import httpx

from app.agent import run_agent


def status_error(code: int) -> httpx.HTTPStatusError:
    request = httpx.Request("POST", "https://generativelanguage.googleapis.com/test")
    response = httpx.Response(code, request=request)
    return httpx.HTTPStatusError(f"HTTP {code}", request=request, response=response)


class ProviderRoutingTests(unittest.IsolatedAsyncioTestCase):
    async def test_auto_starts_with_gemini_then_uses_alternate_model(self):
        seen = []

        async def gemini(client, key, model, contents, language):
            seen.append(model)
            if model == "primary":
                raise status_error(503)
            return {"parts": [{"text": "Odpowiedz z modelu alternatywnego."}]}

        with patch("app.agent._gemini_turn", side_effect=gemini), \
             patch("app.agent._ollama_turn") as ollama:
            answer, provider, tools = await run_agent(
                question="Czesc", language="pl", provider="auto", context={"cars": [], "trips": []},
                ollama_url="http://127.0.0.1:11434", ollama_model="qwen3:8b",
                gemini_key="key", gemini_model="primary", gemini_alt_model="alternate",
                auto_order="gemini,gemini_alt,ollama",
            )

        self.assertEqual(seen, ["primary", "alternate"])
        ollama.assert_not_called()
        self.assertEqual((answer, provider, tools), ("Odpowiedz z modelu alternatywnego.", "gemini", []))

    async def test_forced_gemini_falls_back_to_ollama_only_on_transient_errors(self):
        async def gemini(*args, **kwargs):
            raise status_error(503)

        async def ollama(*args, **kwargs):
            return {"content": "Odpowiedz lokalna.", "tool_calls": []}

        with patch("app.agent._gemini_turn", side_effect=gemini), \
             patch("app.agent._ollama_turn", side_effect=ollama) as local:
            answer, provider, _ = await run_agent(
                question="Czesc", language="pl", provider="gemini", context={"cars": [], "trips": []},
                ollama_url="http://127.0.0.1:11434", ollama_model="qwen3:8b",
                gemini_key="key", gemini_model="primary", gemini_alt_model="alternate",
                gemini_fallback_to_ollama=True,
            )

        self.assertEqual((answer, provider), ("Odpowiedz lokalna.", "ollama"))
        self.assertEqual(local.call_count, 1)

    async def test_forced_gemini_does_not_fall_back_on_bad_request(self):
        async def gemini(*args, **kwargs):
            raise status_error(400)

        with patch("app.agent._gemini_turn", side_effect=gemini), \
             patch("app.agent._ollama_turn") as local:
            with self.assertRaises(httpx.HTTPStatusError):
                await run_agent(
                    question="Czesc", language="pl", provider="gemini", context={"cars": [], "trips": []},
                    ollama_url="http://127.0.0.1:11434", ollama_model="qwen3:8b",
                    gemini_key="key", gemini_model="primary", gemini_alt_model="alternate",
                    gemini_fallback_to_ollama=True,
                )
        local.assert_not_called()

    async def test_forced_ollama_never_calls_gemini(self):
        async def ollama(*args, **kwargs):
            return {"content": "Odpowiedz lokalna.", "tool_calls": []}

        with patch("app.agent._ollama_turn", side_effect=ollama), \
             patch("app.agent._gemini_turn") as gemini:
            answer, provider, _ = await run_agent(
                question="Czesc", language="pl", provider="ollama", context={"cars": [], "trips": []},
                ollama_url="http://127.0.0.1:11434", ollama_model="qwen3:8b",
                gemini_key="key", gemini_model="primary",
            )
        self.assertEqual((answer, provider), ("Odpowiedz lokalna.", "ollama"))
        gemini.assert_not_called()

    async def test_auto_order_can_be_configured_and_unknown_entries_are_ignored(self):
        seen = []

        async def ollama(*args, **kwargs):
            seen.append("ollama")
            return {"content": "lokalnie", "tool_calls": []}

        with patch("app.agent._ollama_turn", side_effect=ollama), \
             patch("app.agent._gemini_turn") as gemini:
            answer, provider, _ = await run_agent(
                question="Czesc", language="pl", provider="auto", context={"cars": [], "trips": []},
                ollama_url="http://127.0.0.1:11434", ollama_model="qwen3:8b",
                gemini_key="key", gemini_model="primary",
                auto_order="bad-token,ollama,gemini",
            )
        self.assertEqual((answer, provider), ("lokalnie", "ollama"))
        self.assertEqual(seen, ["ollama"])
        gemini.assert_not_called()


if __name__ == "__main__":
    unittest.main()
