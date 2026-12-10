# DriveMate

DriveMate is an Android application for managing cars, recording GPS trips, reviewing driving statistics and using an AI driving assistant.

## Application

- Android client built with Kotlin and Room.
- Garage with car details, mileage, service intervals, power and drivetrain.
- GPS trip recording, trip history and driving statistics.
- Polish and English interface.
- AI chat and Weather Advisor use the configurable FastAPI backend address. The Android app does not call Gemini or Ollama directly.

## AI architecture

- Backend host: lightweight FastAPI service on its configured API port.
- Separate inference host: Ollama and the optional RAG service, when enabled.
- Gemini requests originate from the backend host.
- Android communicates with the backend; provider and optional RAG traffic are routed according to local deployment configuration.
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
