# DriveMate backend

FastAPI backend for the DriveMate Android application. The Android client communicates with this service; provider credentials remain on the backend host.

## Features

- Chat and Weather Advisor API.
- Gemini and Ollama provider routing, including configurable automatic fallback.
- Validated, allowlisted read-only application tools.
- Optional retrieval-augmented generation (RAG) with source attribution.
- Bounded request/context handling, prompt-injection checks and tool timeouts.
- Retrieval evaluation and deterministic red-team regression scripts.

## Requirements

- Python 3.12 recommended.
- Windows 11 or Linux.
- Network access to whichever LLM provider(s) are enabled.
- Optional separately hosted RAG service.

## Local setup

Run from the repository root.

### Windows PowerShell

```powershell
Set-Location .\backend
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
Copy-Item .env.example .env
```

### Linux

```bash
cd backend
python3.12 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
cp .env.example .env
```

Edit the local `.env` file and configure only the providers/services you intend to use. Never commit a real `.env` file or paste credentials into source code, documentation, issue reports or logs.

Common settings include:

- `AI_PROVIDER`: `gemini`, `ollama` or `auto`.
- `GEMINI_API_KEY` and `GEMINI_MODEL`: Gemini credentials and model.
- `OLLAMA_BASE_URL` and `OLLAMA_MODEL`: Ollama service endpoint and model.
- `LLM_AUTO_ORDER`: provider order used by automatic routing.
- `RAG_SERVICE_URL` and `RAG_API_KEY`: optional remote RAG service.
- `DRIVEMATE_API_KEY`: optional authentication for protected backend endpoints.

Use the variable names and defaults documented in `.env.example`; do not copy private machine addresses or credentials into this README.

## Run the API

From the `backend` directory, with the virtual environment activated:

```powershell
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

For a trusted remote deployment, choose the bind address and network access rules deliberately. Restrict backend and model-service ports to trusted clients or a private network. Do not expose Ollama or the RAG service directly to the public internet.

## Android configuration

In the app, open the chatbot's backend-address setting and enter the base URL of the backend reachable from the phone. The setting is stored locally on the device and is shared by the chatbot and Weather Advisor. Use a development or deployment address appropriate to the network in use; do not hardcode a personal address in public documentation.

## API overview

- `GET /`: basic service information.
- `GET /health`: backend process health and provider configuration status.
- `GET /ai/config`: available provider/model configuration (does not return API keys).
- `POST /chat`: AI chat; accepts the question, language, provider preference, conversation context and bounded application data.
- `POST /ask`: Weather Advisor request.
- `POST /rag/search`: optional semantic retrieval proxy when remote RAG is configured.
- `GET /metrics/tools`: in-memory aggregate tool execution metrics.

When `DRIVEMATE_API_KEY` is enabled, send the configured key using the documented `X-API-Key` header. Keep the key out of client-visible source control and rotate it if it may have been exposed.

## Provider routing

- Forced provider selection uses the selected provider, subject to the fallback behavior configured by the backend.
- `auto` follows `LLM_AUTO_ORDER`.
- Transient service/network failures may trigger retries or fallback according to configuration.
- Invalid requests and authentication/authorization failures should not be treated as transient provider outages.

Check the current `.env.example` and provider implementation for the exact supported settings and defaults.

## RAG

RAG is optional. When configured, the backend sends bounded retrieval requests to the separately deployed RAG service and uses returned source-attributed context. The RAG service, embedding model and generated index can be hosted independently from the API backend.

Follow the setup scripts and configuration templates in the repository for the deployment you control. Keep service credentials in local environment files or a secrets manager. Generated indexes and local reports are runtime artifacts and should not be committed unless a specific, reviewed fixture is required.

The deployment scripts take network-specific values as parameters instead of storing private addresses in source control. Run them from the `backend` directory:

```powershell
.\scripts\setup_rag_pc.ps1 -AllowedClientAddress "BACKEND_PRIVATE_IP" -ServiceAddress "http://RAG_HOST:8100"
.\scripts\configure_asus_backend.ps1 -OllamaBaseUrl "http://OLLAMA_HOST:11434" -RagServiceUrl "http://RAG_HOST:8100" -AllowedClientAddress "PHONE_OR_CLIENT_IP"
```

The scripts prompt for the shared RAG key when it is not supplied. Replace the example host values with addresses from your own private deployment.

## Safeguards and limitations

- Only explicitly allowlisted tools may be called.
- Tool arguments are validated before execution.
- Tool execution is isolated and time-limited.
- Application data and conversation context are bounded and reduced to expected fields.
- Tool metrics are aggregate diagnostics and are not a formal security audit.
- Prompt-injection checks and red-team tests are defense-in-depth regression measures, not proof that all attacks or prompt extraction are prevented.
- Retrieval evaluation measures retrieval behavior; it does not establish factual correctness of generated answers.

## Tests and evaluation

From the `backend` directory:

```powershell
python -m unittest discover -s tests -v
python scripts/run_redteam.py
python scripts/evaluate_rag.py
```

RAG evaluation requires a working RAG index/service. Review generated reports locally before sharing them; reports may contain environment-specific diagnostics.

## Repository hygiene

Do not commit:

- `.env` files or real API/shared keys.
- Private IP addresses, device names, private hostnames or network topology.
- Personal deployment paths, firewall rules or machine-specific setup transcripts.
- Generated vector indexes, local logs or unreviewed diagnostic reports.

Use `.env.example` with empty or clearly fake placeholders, and keep machine-specific deployment instructions outside the public repository.
