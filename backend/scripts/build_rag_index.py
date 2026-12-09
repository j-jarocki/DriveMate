"""Build the local DriveMate semantic knowledge index."""
from pathlib import Path
import argparse

from app.rag import DEFAULT_MODEL, build_index


def main() -> int:
    backend_dir = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--knowledge-dir", default=str(backend_dir / "knowledge"))
    parser.add_argument("--db", default=str(backend_dir / "data" / "rag_index.sqlite3"))
    parser.add_argument("--model", default=DEFAULT_MODEL)
    args = parser.parse_args()
    count = build_index(args.knowledge_dir, args.db, model_name=args.model)
    print(f"Built DriveMate RAG index: {count} chunks -> {args.db}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
