"""Evaluate semantic retrieval against a small source-attribution test set."""
from __future__ import annotations

import argparse
import csv
import json
import statistics
import time
from pathlib import Path
from typing import Any, Callable

from app.rag import retrieve_knowledge


def score_case(case: dict[str, Any], returned_sources: list[str], latency_ms: float) -> dict[str, Any]:
    expected = set(case.get("expected_sources", []))
    returned = set(returned_sources)
    hits = expected.intersection(returned)
    recall = len(hits) / len(expected) if expected else 0.0
    return {
        "case_id": case.get("id", "unknown"),
        "query": case.get("query", ""),
        "expected_sources": ";".join(sorted(expected)),
        "returned_sources": ";".join(returned_sources),
        "recall_at_k": round(recall, 4),
        "hit": bool(hits),
        "latency_ms": round(latency_ms, 2),
    }


def evaluate_cases(
    cases: list[dict[str, Any]],
    k: int = 4,
    retriever: Callable[..., dict[str, Any]] = retrieve_knowledge,
) -> list[dict[str, Any]]:
    rows = []
    for case in cases:
        started = time.perf_counter()
        result = retriever(case["query"], k)
        latency_ms = (time.perf_counter() - started) * 1000
        rows.append(score_case(case, result.get("sources", []), latency_ms))
    return rows


def write_report(rows: list[dict[str, Any]], output_dir: str | Path) -> tuple[Path, Path]:
    output = Path(output_dir)
    output.mkdir(parents=True, exist_ok=True)
    csv_path = output / "rag_evaluation.csv"
    md_path = output / "rag_evaluation.md"
    fields = ["case_id", "query", "expected_sources", "returned_sources", "recall_at_k", "hit", "latency_ms"]
    with csv_path.open("w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)

    recalls = [float(row["recall_at_k"]) for row in rows]
    hits = [bool(row["hit"]) for row in rows]
    latencies = [float(row["latency_ms"]) for row in rows]
    mean_recall = statistics.mean(recalls) if recalls else 0.0
    hit_rate = sum(hits) / len(hits) if hits else 0.0
    mean_latency = statistics.mean(latencies) if latencies else 0.0
    lines = [
        "# DriveMate RAG retrieval evaluation",
        "",
        f"- Cases: {len(rows)}",
        f"- Mean Recall@k: {mean_recall:.3f}",
        f"- Source hit rate: {hit_rate:.1%}",
        f"- Mean retrieval latency: {mean_latency:.1f} ms",
        "",
        "| Case | Recall@k | Hit | Latency (ms) | Returned sources |",
        "|---|---:|:---:|---:|---|",
    ]
    for row in rows:
        lines.append(
            f"| {row['case_id']} | {row['recall_at_k']:.3f} | "
            f"{'yes' if row['hit'] else 'no'} | {row['latency_ms']:.1f} | "
            f"{row['returned_sources']} |"
        )
    lines.extend(["", "This report measures retrieval source coverage, not the factual correctness of generated LLM answers.", ""])
    md_path.write_text("\n".join(lines), encoding="utf-8")
    return csv_path, md_path


def main() -> int:
    backend_dir = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cases", default=str(backend_dir / "evaluation" / "rag_cases.json"))
    parser.add_argument("--output-dir", default=str(backend_dir / "reports"))
    parser.add_argument("--k", type=int, default=4)
    args = parser.parse_args()
    cases = json.loads(Path(args.cases).read_text(encoding="utf-8"))
    rows = evaluate_cases(cases, k=max(1, min(args.k, 10)))
    csv_path, md_path = write_report(rows, args.output_dir)
    print(f"Evaluated {len(rows)} RAG cases.")
    print(f"CSV: {csv_path}")
    print(f"Markdown: {md_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
