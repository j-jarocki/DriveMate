"""Unit tests for RAG retrieval evaluation metrics/report generation."""
import tempfile
import unittest
from pathlib import Path

from scripts.evaluate_rag import evaluate_cases, score_case, write_report


class RAGEvaluationTests(unittest.TestCase):
    def test_recall_at_k_and_hit_are_computed_from_source_ids(self):
        row = score_case(
            {"id": "case-1", "query": "test", "expected_sources": ["a.md", "b.md"]},
            ["a.md", "other.md"], 12.5,
        )
        self.assertEqual(row["recall_at_k"], 0.5)
        self.assertTrue(row["hit"])
        self.assertEqual(row["latency_ms"], 12.5)

    def test_evaluator_uses_injected_retriever(self):
        cases = [
            {"id": "one", "query": "question one", "expected_sources": ["one.md"]},
            {"id": "two", "query": "question two", "expected_sources": ["two.md"]},
        ]

        def fake_retriever(query, k):
            return {"sources": ["one.md" if query.endswith("one") else "two.md"]}

        rows = evaluate_cases(cases, k=3, retriever=fake_retriever)
        self.assertEqual([row["recall_at_k"] for row in rows], [1.0, 1.0])

    def test_report_writes_csv_and_markdown(self):
        rows = [score_case(
            {"id": "case-1", "query": "question", "expected_sources": ["source.md"]},
            ["source.md"], 10.0,
        )]
        with tempfile.TemporaryDirectory() as directory:
            csv_path, md_path = write_report(rows, directory)
            self.assertTrue(csv_path.is_file())
            self.assertTrue(md_path.is_file())
            self.assertIn("Mean Recall@k: 1.000", md_path.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
