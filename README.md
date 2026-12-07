# DriveMate

DriveMate is an Android application for managing cars, recording trips and reviewing driving data. Its AI assistant is served by a FastAPI backend and can use Gemini API or a remote Ollama instance.

## Main components

- Android client: Kotlin, Room, GPS trip recording and AI chat.
- Backend: FastAPI endpoints `/ask`, `/chat`, provider routing and validated read-only tools.
- LLM providers: Gemini API and Ollama hosted separately from the backend.
- Backend setup and API examples: [backend/README.md](backend/README.md).

## Current AI backend safeguards

- Seven read-only DriveMate tools with an allowlist and argument validation.
- Isolated tool worker process with a configurable hard timeout.
- Prompt-injection heuristics for the current question, conversation history and accepted app-data text.
- Bounded and sanitized Room data before it is passed to tools.
- Provider retry/fallback policy and actual provider/model metadata in `/chat`.
- Tool execution logs and aggregate counters at `/metrics/tools`.

Mini-RAG, retrieval evaluation and an automated red-team report are not yet integrated.