# DriveMate AI architecture

This document describes the deployed topology and the request path used by the Android application. The backend remains the only network entry point used by Android; the app never calls Gemini or Ollama directly.

## Runtime topology

```mermaid
flowchart LR
    A[Samsung Galaxy A56<br/>DriveMate Android] -->|HTTP on trusted LAN / VPN| B[FastAPI backend<br/>ASUS 24/7 or HP demo]
    B --> C[Provider router]
    C -->|Gemini mode / fallback| D[Gemini API]
    C -->|Ollama mode / fallback| E[Desktop PC<br/>Ollama + Qwen]
    B --> F[Agent and tool registry]
    F --> G[Isolated tool worker]
    B --> H[RAG retriever]
    H --> I[SQLite-vec index]
    J[Desktop PC<br/>index build + evaluation] -->|copy index artifact| I
```

- **ASUS** is the normal always-on FastAPI host. It does not run Ollama.
- **HP** can temporarily host the same FastAPI backend for a campus demo. Android's backend address is configurable in the chat screen, so no APK rebuild is needed when switching hosts.
- **Desktop PC** runs the heavy local model and can build the RAG index. It may be offline; retrieval query embeddings are computed on the backend host so RAG does not require the desktop to stay online.
- When the desktop is offline, choose Gemini or Auto on a backend with a valid Gemini API key. Forced Ollama requires the configured Ollama host to be reachable.

## Agent request path

```mermaid
flowchart TD
    A[Android /chat request] --> B[Validate question, history and Room snapshot]
    B --> C[Optional RAG retrieval]
    C --> D[Select provider and model]
    D --> E[LLM response / function call]
    E --> F{Function call?}
    F -->|Yes| G[Allowlist + schema validation]
    G --> H[Isolated worker with timeout]
    H --> I[Sanitized tool result]
    I --> E
    F -->|No| J[Validate assistant output]
    J --> K[Optional JSON contract validation]
    K --> L[Return answer, provider, model, fallback and RAG diagnostics]
```

## Security boundaries

- User questions, conversation history and accepted Room fields are normalized and checked before being sent to the model.
- Only registered read-only tools are callable. Arguments are validated before dispatch.
- Each tool runs in a separate worker process with a bounded timeout and a restricted environment.
- Provider failover is limited to configured targets and transient network/service errors. Invalid requests and authentication failures are not treated as transient.
- Assistant output validation rejects known verbatim internal-prompt fragments. This is a regression guard, not a guarantee against paraphrased prompt extraction.
- Keep FastAPI on a trusted LAN or private VPN. Do not expose Ollama directly to the public internet.

## RAG lifecycle

1. Curated Markdown knowledge files live under `backend/knowledge`.
2. Build the SQLite-vec index on the desktop PC with `python scripts/build_rag_index.py`.
3. Copy `backend/data/rag_index.sqlite3` to the backend host using the same relative path or configure `DRIVEMATE_RAG_DB`.
4. The backend computes query embeddings locally with FastEmbed and retrieves bounded, source-attributed chunks.
5. The Android chatbot's **Use DriveMate knowledge base (RAG)** toggle enables retrieval. If the index is absent or retrieval fails, chat continues without RAG and reports a warning.

The retrieval evaluation measures source Recall@k, source hit rate and latency. It does not claim to measure the factual correctness of generated answers.
