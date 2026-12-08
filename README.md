# DriveMate

DriveMate is an Android application for managing cars, recording trips and reviewing driving data. Its AI assistant is served by a FastAPI backend and can use Gemini API or a remote Ollama instance.

## Main components

- Android client: Kotlin, Room, GPS trip recording and AI chat. The AI backend URL is configurable in the chat screen, so the phone can switch between the ASUS and HP servers without rebuilding the APK.
- Backend: FastAPI endpoints `/ask`, `/chat`, provider routing and validated read-only tools.
- LLM providers: Gemini API and Ollama hosted separately from the backend.
- Backend setup and API examples: [backend/README.md](backend/README.md). Architecture and data-flow diagrams: [docs/ai-architecture.md](docs/ai-architecture.md).

## Current AI backend safeguards

- Seven read-only DriveMate tools with an allowlist and argument validation.
- Isolated tool worker process with a configurable hard timeout.
- Prompt-injection heuristics for the current question, conversation history and accepted app-data text, plus output checks for known verbatim system-prompt fragments.
- Bounded and sanitized Room data before it is passed to tools.
- Shared Auto provider order for chatbot and weather assistant; weather requests can explicitly select Gemini, Ollama or Auto.
- Weather /ask validates user input with the same prompt-injection guardrail before fetching forecasts or invoking an LLM.
- Optional mini-RAG using multilingual-e5-small embeddings and SQLite-vec, with source-attributed context in `/chat`; the Android chatbot exposes a persisted RAG toggle and displays retrieved sources or an unavailable-index warning.
- Retrieval evaluation and a 10-case deterministic red-team runner that produces CSV/Markdown reports.
- Tool execution logs and aggregate counters at `/metrics/tools`.

The red-team runner is a heuristic regression suite, not a formal proof that prompt injection or prompt extraction is impossible. The backend computes query embeddings locally; the desktop PC can build the index, but is not required to remain online for each retrieval.
