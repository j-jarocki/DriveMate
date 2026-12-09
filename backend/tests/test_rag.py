"""Tests for bounded RAG context packing and optional agent integration."""
import unittest
from unittest.mock import patch

from app.rag import RAGUnavailable, chunk_text, pack_context
from app.agent import run_agent


class RAGUtilityTests(unittest.TestCase):
    def test_chunk_text_splits_long_documents_and_preserves_content(self):
        text = "A" * 1500 + "\n\n" + "Second paragraph."
        chunks = chunk_text(text, max_chars=500, overlap=50)
        self.assertGreaterEqual(len(chunks), 4)
        self.assertTrue(all(0 < len(chunk) <= 500 for chunk in chunks))
        self.assertIn("Second paragraph.", " ".join(chunks))

    def test_pack_context_keeps_source_metadata_and_respects_character_cap(self):
        context, sources = pack_context([
            {"source_id": "maintenance.md", "chunk_id": "0001", "title": "Maintenance",
             "content": "Oil interval calculation. " * 100},
            {"source_id": "trips.md", "chunk_id": "0002", "title": "Trips",
             "content": "Completed trips only."},
        ], max_chars=220)
        self.assertLessEqual(len(context), 220)
        self.assertIn("source_id=maintenance.md", context)
        self.assertEqual(sources, ["maintenance.md"])


class RAGAgentIntegrationTests(unittest.IsolatedAsyncioTestCase):
    async def test_agent_adds_retrieved_evidence_and_reports_sources(self):
        seen_messages = []

        async def ollama_turn(client, model, messages):
            seen_messages.extend(messages)
            return {"content": "Statystyki liczą tylko zakończone trasy.", "tool_calls": []}

        retrieved = {
            "context": "[source_id=trip_statistics.md; chunk_id=0001] Only completed trips.",
            "sources": ["trip_statistics.md"],
            "chunks": [{"source_id": "trip_statistics.md"}],
        }
        metadata = {}
        with patch("app.agent._retrieve_remote_knowledge", return_value=retrieved), \
             patch("app.agent._ollama_turn", side_effect=ollama_turn):
            answer, provider, tools = await run_agent(
                question="Jak liczone są statystyki?", language="pl", provider="ollama",
                context={"cars": [], "trips": []}, ollama_url="http://127.0.0.1:11434",
                ollama_model="qwen3:8b", gemini_key="", gemini_model="",
                use_rag=True, rag_k=3, metadata=metadata,
            )
        self.assertIn("zakończone trasy", answer)
        self.assertEqual(provider, "ollama")
        self.assertEqual(tools, [])
        self.assertTrue(any("REFERENCE EVIDENCE" in item.get("content", "") for item in seen_messages))
        self.assertEqual(metadata["rag_sources"], ["trip_statistics.md"])
        self.assertTrue(metadata["rag_used"])

    async def test_rag_failure_does_not_break_existing_chat(self):
        async def ollama_turn(client, model, messages):
            return {"content": "Odpowiedź bez RAG.", "tool_calls": []}

        metadata = {}
        with patch("app.agent._retrieve_remote_knowledge", side_effect=RAGUnavailable("index missing")), \
             patch("app.agent._ollama_turn", side_effect=ollama_turn):
            answer, _, _ = await run_agent(
                question="Cześć", language="pl", provider="ollama",
                context={"cars": [], "trips": []}, ollama_url="http://127.0.0.1:11434",
                ollama_model="qwen3:8b", gemini_key="", gemini_model="",
                use_rag=True, metadata=metadata,
            )
        self.assertEqual(answer, "Odpowiedź bez RAG.")
        self.assertFalse(metadata["rag_used"])
        self.assertTrue(any("RAG" in warning for warning in metadata["context_warnings"]))


if __name__ == "__main__":
    unittest.main()
