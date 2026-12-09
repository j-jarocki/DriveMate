"""Regression tests for the agreed provider/fallback policy."""
import unittest
from unittest.mock import patch

import httpx
from unittest.mock import AsyncMock

from app.agent import run_agent


def status_error(code: int) -> httpx.HTTPStatusError:
    request = httpx.Request("POST", "https://generativelanguage.googleapis.com/test")
    response = httpx.Response(code, request=request)
    return httpx.HTTPStatusError(f"HTTP {code}", request=request, response=response)


class ProviderRoutingTests(unittest.IsolatedAsyncioTestCase):

    async def test_successful_fallback_reports_actual_model_and_reason(self):
        seen = []

        async def gemini(client, key, model, contents, language):
            seen.append(model)
            if model == "primary":
                raise status_error(503)
            return {"parts": [{"text": "Dziala."}]}

        metadata = {}
        with patch("app.agent._gemini_turn", side_effect=gemini):
            answer, provider, _ = await run_agent(
                question="test", language="pl", provider="auto", context={"cars": [], "trips": []},
                ollama_url="http://127.0.0.1:11434", ollama_model="qwen3:8b",
                gemini_key="key", gemini_model="primary", gemini_alt_model="alternate",
                metadata=metadata,
            )

        self.assertEqual((answer, provider), ("Dziala.", "gemini"))
        self.assertEqual(metadata["model"], "alternate")
        self.assertTrue(metadata["fallback_used"])
        self.assertEqual(metadata["requested_provider"], "auto")
        self.assertIn("HTTPStatusError", metadata["fallback_reason"])

    async def test_forced_gemini_fallback_can_be_disabled(self):
        async def gemini(*args, **kwargs):
            raise status_error(503)

        with patch("app.agent._gemini_turn", side_effect=gemini), \
             patch("app.agent._ollama_turn") as local:
            with self.assertRaises(httpx.HTTPStatusError):
                await run_agent(
                    question="test", language="pl", provider="gemini", context={"cars": [], "trips": []},
                    ollama_url="http://127.0.0.1:11434", ollama_model="qwen3:8b",
                    gemini_key="key", gemini_model="primary", gemini_alt_model="",
                    gemini_fallback_to_ollama=False,
                )
        local.assert_not_called()

    async def test_gemini_retry_uses_retry_after_and_does_not_retry_http_500(self):
        import asyncio
        from app.agent import _gemini_turn

        request = httpx.Request("POST", "https://generativelanguage.googleapis.com/test")
        overloaded = httpx.Response(503, headers={"Retry-After": "0"}, request=request)
        ok = httpx.Response(200, json={"candidates": [{"content": {"parts": [{"text": "ok"}]}}]}, request=request)
        client = AsyncMock()
        client.post.side_effect = [overloaded, ok]
        with patch("app.agent.asyncio.sleep", new=unittest.mock.AsyncMock()) as sleep, \
             patch("app.agent.random.uniform", return_value=0.0):
            result = await _gemini_turn(client, "secret", "model", [], "pl")
        self.assertEqual(result["parts"][0]["text"], "ok")
        self.assertEqual(client.post.await_count, 2)
        sleep.assert_awaited_once_with(0.0)

        server_error = httpx.Response(500, request=request)
        client.post = unittest.mock.AsyncMock(return_value=server_error)
        with self.assertRaises(httpx.HTTPStatusError):
            await _gemini_turn(client, "secret", "model", [], "pl")
        self.assertEqual(client.post.await_count, 1)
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
