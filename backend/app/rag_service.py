"""Small remote RAG HTTP service intended to run on the DriveMate AI desktop."""
import os
import secrets

from fastapi import FastAPI, Header, HTTPException
from dotenv import load_dotenv
from pydantic import BaseModel, Field

from .rag import RAGUnavailable, retrieve_knowledge, build_index
from pathlib import Path
from starlette.concurrency import run_in_threadpool

load_dotenv()

app = FastAPI(title="DriveMate RAG Service", version="1.0.0")
API_KEY = os.getenv("RAG_API_KEY", "").strip()
if not API_KEY:
    raise RuntimeError("RAG_API_KEY must be configured before starting the RAG service.")
BACKEND_DIR = Path(__file__).resolve().parents[1]


def authorize(provided: str | None) -> None:
    if API_KEY and (not provided or not secrets.compare_digest(provided, API_KEY)):
        raise HTTPException(status_code=401, detail="Invalid RAG API key.")


class SearchRequest(BaseModel):
    query: str = Field(min_length=1, max_length=2000)
    k: int = Field(default=4, ge=1, le=10)


@app.get("/health")
async def health():
    index_path = BACKEND_DIR / "data" / "rag_index.sqlite3"
    return {
        "status": "ok" if index_path.is_file() else "degraded",
        "service": "drivemate-rag",
        "index_ready": index_path.is_file(),
    }


@app.post("/search")
async def search(request: SearchRequest, x_rag_api_key: str | None = Header(default=None, alias="X-RAG-API-Key")):
    authorize(x_rag_api_key)
    try:
        result = await run_in_threadpool(retrieve_knowledge, request.query, request.k)
        return {
            "query": request.query,
            "count": len(result.get("chunks", [])),
            "sources": result.get("sources", []),
            "context": result.get("context", ""),
            "chunks": result.get("chunks", []),
        }
    except RAGUnavailable as exc:
        raise HTTPException(status_code=503, detail="RAG index or embedding model is unavailable.") from exc


@app.post("/rebuild")
async def rebuild(x_rag_api_key: str | None = Header(default=None, alias="X-RAG-API-Key")):
    authorize(x_rag_api_key)
    try:
        count = await run_in_threadpool(
            build_index,
            BACKEND_DIR / "knowledge",
            BACKEND_DIR / "data" / "rag_index.sqlite3",
        )
        return {"status": "ok", "chunks": count}
    except Exception as exc:
        raise HTTPException(status_code=500, detail="RAG index rebuild failed.") from exc
