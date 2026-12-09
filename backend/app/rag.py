"""SQLite-vec backed multilingual retrieval for curated DriveMate knowledge."""
from __future__ import annotations

import os
import re
import sqlite3
from functools import lru_cache
from pathlib import Path
from typing import Any

DEFAULT_MODEL = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
EMBEDDING_DIMENSION = 384
DEFAULT_DB_PATH = Path(__file__).resolve().parents[1] / "data" / "rag_index.sqlite3"


class RAGUnavailable(RuntimeError):
    """Raised when the vector index or its runtime dependencies are unavailable."""


def chunk_text(text: str, max_chars: int = 1100, overlap: int = 140) -> list[str]:
    """Split Markdown/plain text into bounded overlapping chunks without empty entries."""
    if max_chars < 200 or overlap < 0 or overlap >= max_chars:
        raise ValueError("Invalid chunk size or overlap.")
    normalized = text.replace("\r\n", "\n").strip()
    if not normalized:
        return []
    paragraphs = [part.strip() for part in re.split(r"\n\s*\n", normalized) if part.strip()]
    chunks: list[str] = []
    current = ""
    for paragraph in paragraphs:
        if len(paragraph) > max_chars:
            if current:
                chunks.append(current)
                current = ""
            start = 0
            while start < len(paragraph):
                end = min(start + max_chars, len(paragraph))
                piece = paragraph[start:end].strip()
                if piece:
                    chunks.append(piece)
                if end >= len(paragraph):
                    break
                start = end - overlap
            continue
        candidate = f"{current}\n\n{paragraph}" if current else paragraph
        if len(candidate) <= max_chars:
            current = candidate
        else:
            if current:
                chunks.append(current)
            tail = current[-overlap:] if current and overlap else ""
            current = f"{tail}\n{paragraph}".strip() if tail else paragraph
    if current:
        chunks.append(current)
    return chunks


def pack_context(chunks: list[dict[str, Any]], max_chars: int = 5200) -> tuple[str, list[str]]:
    """Pack retrieved evidence with source metadata under a strict character budget."""
    if max_chars < 1:
        raise ValueError("max_chars must be positive.")
    blocks: list[str] = []
    sources: list[str] = []
    used = 0
    for item in chunks:
        source_id = str(item.get("source_id", "unknown"))[:160]
        chunk_id = str(item.get("chunk_id", "unknown"))[:80]
        title = str(item.get("title", "DriveMate reference"))[:160]
        content = str(item.get("content", "")).strip()
        if not content:
            continue
        header = f"[source_id={source_id}; chunk_id={chunk_id}; title={title}]\n"
        separator = "\n\n" if blocks else ""
        available = max_chars - used - len(separator) - len(header)
        if available <= 0:
            break
        block = header + content[:available]
        blocks.append(block)
        used += len(separator) + len(block)
        if source_id not in sources:
            sources.append(source_id)
        if used >= max_chars:
            break
    return "\n\n".join(blocks), sources


@lru_cache(maxsize=2)
def _embedding_model(model_name: str):
    try:
        from fastembed import TextEmbedding
        return TextEmbedding(model_name=model_name)
    except Exception as exc:
        raise RAGUnavailable("FastEmbed model runtime is unavailable.") from exc


def _load_sqlite_vec(connection: sqlite3.Connection) -> None:
    try:
        import sqlite_vec
        connection.enable_load_extension(True)
        sqlite_vec.load(connection)
        connection.enable_load_extension(False)
    except Exception as exc:
        raise RAGUnavailable("sqlite-vec extension could not be loaded.") from exc


def _serialize_vector(vector):
    try:
        import sqlite_vec
        return sqlite_vec.serialize_float32(vector.tolist() if hasattr(vector, "tolist") else list(vector))
    except Exception as exc:
        raise RAGUnavailable("Could not serialize the embedding vector.") from exc


def retrieve_knowledge(
    query: str,
    k: int = 4,
    max_chars: int = 5200,
    db_path: str | Path | None = None,
    model_name: str = DEFAULT_MODEL,
) -> dict[str, Any]:
    """Retrieve top-k semantic chunks and return a bounded, source-attributed context pack."""
    if not isinstance(query, str) or not query.strip():
        raise ValueError("RAG query must be a non-empty string.")
    k = max(1, min(int(k), 10))
    max_chars = max(500, min(int(max_chars), 12000))
    path = Path(db_path) if db_path else Path(os.getenv("DRIVEMATE_RAG_DB", str(DEFAULT_DB_PATH)))
    if not path.is_file():
        raise RAGUnavailable(f"RAG index not found: {path}")
    model = _embedding_model(model_name)
    try:
        vector = next(model.query_embed([query]))
        connection = sqlite3.connect(str(path), timeout=5.0)
        try:
            _load_sqlite_vec(connection)
            rows = connection.execute(
                """
                SELECT m.source_id, m.chunk_id, m.title, m.content, v.distance
                FROM vec_chunks AS v
                JOIN rag_metadata AS m ON m.rowid = v.rowid
                WHERE v.embedding MATCH ? AND k = ?
                ORDER BY v.distance ASC
                """,
                (_serialize_vector(vector), k),
            ).fetchall()
        finally:
            connection.close()
    except RAGUnavailable:
        raise
    except Exception as exc:
        raise RAGUnavailable("RAG retrieval failed; check the index and embedding model.") from exc

    chunks = [
        {
            "source_id": row[0],
            "chunk_id": row[1],
            "title": row[2],
            "content": row[3],
            "distance": float(row[4]),
        }
        for row in rows
    ]
    context, sources = pack_context(chunks, max_chars=max_chars)
    return {"chunks": chunks, "context": context, "sources": sources}


def build_index(
    knowledge_dir: str | Path,
    db_path: str | Path,
    model_name: str = DEFAULT_MODEL,
    batch_size: int = 32,
) -> int:
    """Build/rebuild a persistent SQLite-vec index from curated Markdown/text documents."""
    root = Path(knowledge_dir).resolve()
    target = Path(db_path).resolve()
    documents = sorted(
        path for path in root.rglob("*")
        if path.is_file() and path.suffix.lower() in {".md", ".txt"}
    )
    records: list[dict[str, str]] = []
    for path in documents:
        try:
            relative = path.resolve().relative_to(root).as_posix()
        except ValueError:
            continue
        title = path.stem.replace("_", " ").replace("-", " ").title()
        for index, content in enumerate(chunk_text(path.read_text(encoding="utf-8-sig")), start=1):
            records.append({
                "source_id": relative,
                "chunk_id": f"{index:04d}",
                "title": title,
                "content": content,
            })
    if not records:
        raise ValueError(f"No Markdown or text knowledge documents found in {root}")

    model = _embedding_model(model_name)
    target.parent.mkdir(parents=True, exist_ok=True)
    if target.exists():
        target.unlink()
    connection = sqlite3.connect(str(target))
    try:
        _load_sqlite_vec(connection)
        connection.execute(
            f"CREATE VIRTUAL TABLE vec_chunks USING vec0(embedding float[{EMBEDDING_DIMENSION}])"
        )
        connection.execute(
            """CREATE TABLE rag_metadata (
                rowid INTEGER PRIMARY KEY,
                source_id TEXT NOT NULL,
                chunk_id TEXT NOT NULL,
                title TEXT NOT NULL,
                content TEXT NOT NULL
            )"""
        )
        for start in range(0, len(records), max(1, batch_size)):
            batch = records[start:start + max(1, batch_size)]
            embeddings = list(model.passage_embed([item["content"] for item in batch]))
            if len(embeddings) != len(batch):
                raise RuntimeError("Embedding model returned an unexpected batch size.")
            for offset, (item, embedding) in enumerate(zip(batch, embeddings), start=1):
                rowid = start + offset
                connection.execute(
                    "INSERT INTO vec_chunks(rowid, embedding) VALUES (?, ?)",
                    (rowid, _serialize_vector(embedding)),
                )
                connection.execute(
                    """INSERT INTO rag_metadata(rowid, source_id, chunk_id, title, content)
                       VALUES (?, ?, ?, ?, ?)""",
                    (rowid, item["source_id"], item["chunk_id"], item["title"], item["content"]),
                )
        connection.commit()
    except Exception:
        connection.close()
        if target.exists():
            target.unlink()
        raise
    else:
        connection.close()
    return len(records)
