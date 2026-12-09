# DriveMate

DriveMate is an Android application for managing cars, recording GPS trips, reviewing driving statistics and using an AI driving assistant.

## Application

- Android client built with Kotlin and Room.
- Garage with car details, mileage, service intervals, power and drivetrain.
- GPS trip recording, trip history and driving statistics.
- Polish and English interface.
- AI chat and Weather Advisor use the configurable FastAPI backend address. The Android app does not call Gemini or Ollama directly.

## AI architecture

- ASUS Windows machine: lightweight FastAPI backend on TCP 8000.
- AI desktop: Ollama (Qwen 3 8B) on TCP 11434 and the separate RAG service on TCP 8100.
- Gemini is called by the ASUS backend.
- Android communicates only with the ASUS backend. ASUS forwards Ollama and RAG requests over Tailscale.
- Auto provider order is configured with `LLM_AUTO_ORDER`; the default is `gemini,ollama`.

## AI safeguards and evaluation

- Seven read-only DriveMate tools with an allowlist and argument validation.
- Tool execution in a separate worker process with a hard timeout.
- Sanitized and size-limited Room data and conversation history.
- Prompt-injection heuristics and assistant-output checks.
- Optional mini-RAG with a persistent SQLite-vec index and multilingual MiniLM embeddings. The embedding model and index stay on the AI desktop; ASUS proxies bounded retrieval requests.
- Source-attributed RAG context, retrieval evaluation and a deterministic red-team runner.
- RAG and red-team evaluation are regression aids, not proof that every hallucination or prompt-injection attack is prevented.

## Deployment and development

See [backend/README.md](backend/README.md) for the complete Windows/Linux setup, Tailscale deployment, environment variables, API examples, RAG setup, tests and evaluation commands.

Do not commit real `.env` files, API keys, generated indexes or local logs.
