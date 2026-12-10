# DriveMate backend

FastAPI service used by the Android app. The Android client calls this backend; it does not call Gemini or Ollama directly.

## Requirements

- Python 3.12 recommended.
- Network access to the configured Gemini API and/or Ollama host.
- Optional remote RAG service on the AI desktop (recommended; keeps embeddings and retrieval off ASUS).
- Windows 11 or Linux.

## Windows PowerShell setup

Run from the repository root:

```powershell
cd .\backend
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
Copy-Item .env.example .env
```

Edit `.env` on the backend machine. Do not commit or share the real file. Configure `GEMINI_API_KEY` and `GEMINI_MODEL` for Gemini, `OLLAMA_BASE_URL` and `OLLAMA_MODEL` for Ollama hosted on the AI desktop, and `RAG_SERVICE_URL` plus `RAG_API_KEY` for remote RAG on that same PC. `AI_PROVIDER=auto` uses the configured Auto order. The supported order is `gemini-3.5-flash` → `gemini-3.8-flash` → `qwen3:8b`, configured with `GEMINI_MODEL`, `GEMINI_ALT_MODEL` and `LLM_AUTO_ORDER=gemini,gemini_alt,ollama`. `DRIVEMATE_API_KEY` optionally protects endpoints; if enabled, configure the same value in the Android client.

Start from the `backend` directory:

```powershell
.\.venv\Scripts\Activate.ps1
python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

For a local-only/Tailscale Serve deployment, bind to `127.0.0.1` and expose it through the separately configured Tailscale Serve service. Do not expose Ollama directly to the public internet.

## Linux setup

```bash
cd backend
python3.12 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
cp .env.example .env
python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## Android backend selection

Open the chatbot screen, tap **Backend address**, and enter the server base URL with port 8000, for example `http://192.168.1.73:8000` for the ASUS or `http://<HP-LAN-IP>:8000` for the temporary HP backend. This setting is stored locally in Android preferences and applies to both the chatbot and Weather Advisor. Use the HP's current LAN/hotspot address when the phone and HP share that network.

## API

### `GET /health`

Returns backend process health and configured default provider. It does not perform a live model inference.

### `GET /ai/config`

Returns provider/model configuration availability, never API keys. Send `X-API-Key` if `DRIVEMATE_API_KEY` is configured.

### `POST /chat`

The Android AI chat endpoint. Existing request fields are `question`, `language`, `provider`, `conversation_id`, `app_data` (Room `cars` and `trips` arrays) and `history` (user/assistant messages).

Example PowerShell request:

```powershell
$body = @{
  question = "Ile mam samochodów i jaki jest przebieg Lexusa?"
  language = "pl"
  provider = "auto"
  conversation_id = "demo"
  app_data = @{ cars = @(); trips = @() }
  history = @()
} | ConvertTo-Json -Depth 8
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8000/chat -ContentType "application/json" -Body $body
```

The response retains `answer`, `provider`, `tools_used` and `conversation_id`. Optional diagnostics are `model`, `requested_provider`, `fallback_used`, `fallback_reason` and `context_warnings`.

### `POST /ask`

Weather Advisor endpoint used by the Android weather feature. It accepts latitude, longitude, question, language and forecast hours. The Android weather screen exposes the same Auto/Ollama/Gemini provider preference as chat. The X-AI-Provider header can override the server default per request. Auto uses LLM_AUTO_ORDER (default gemini,gemini_alt,ollama) so a backend running on the campus HP does not wait for a desktop Ollama host. Forced Ollama stays on Ollama. Forced Gemini may use its alternate model and, when `GEMINI_MODE_FALLBACK_TO_OLLAMA=true`, fall back to Ollama only after a transient provider failure.

The weather endpoint applies the shared input normalization and prompt-injection checks before forecast retrieval or model invocation. Auto advances only for transient transport/service failures or a provider missing its local configuration; authentication and invalid-request failures are not treated as transient.

### `POST /rag/search`

Proxies semantic search to the dedicated RAG service on the AI desktop. Request fields: `query` and optional `k` (1–10). Returns retrieved chunks with source IDs and a bounded context pack. Returns HTTP 503 when the remote RAG service or its index/runtime is unavailable; ASUS does not build or host the vector index.

### RAG on the AI desktop

The ASUS backend (`jaok`, `100.99.64.40`) forwards retrieval to the AI desktop (`desktop-rel8l26`, `100.85.88.100`) using `RAG_SERVICE_URL`. The Samsung A56 is `100.66.35.23`; `hp-jaok` is `100.89.40.61`. On the AI desktop, clone this branch and run the one-command setup in an elevated PowerShell window:

```powershell
cd C:\Projects
git clone --branch upgrading-agent-ai https://github.com/j-jarocki/DriveMate.git DriveMate-AI
cd C:\Projects\DriveMate-AI\backend
Set-ExecutionPolicy -Scope Process Bypass
.\scripts\setup_rag_pc.ps1
```

The script securely prompts for the shared `RAG_API_KEY` if `-ApiKey` is omitted. Enter a real random secret of at least 32 characters (not a placeholder), save it so you can enter the exact same value on ASUS, and do not paste it into source files. The script writes one `RAG_API_KEY=...` line to the PC AI `.env`, sets `RAG_API_KEY` and `PYTHONPATH` in the current PowerShell process, runs `python -m scripts.build_rag_index` from the backend directory, opens TCP 8100 in Windows Firewall only for ASUS Tailscale IP `100.99.64.40`, starts the RAG service in the background, and verifies its health. On ASUS, run `configure_asus_backend.ps1` without `-ApiKey`; it securely prompts for the exact same secret and preserves the existing `GEMINI_API_KEY`.

On the ASUS laptop, open PowerShell as Administrator and run:

```powershell
cd C:\Projects\DriveMate-ASUS-RAG\backend
Set-ExecutionPolicy -Scope Process Bypass
.\scripts\configure_asus_backend.ps1
```

When prompted, paste the exact same shared secret used on the AI desktop. Do not type a placeholder such as `TWOJ_PRAWDZIWY_KLUCZ_API`.

Set `RAG_SERVICE_URL` on ASUS to the AI desktop's Tailscale IP, `http://100.85.88.100:8100` (desktop-rel8l26), and set the same secret in `RAG_API_KEY`. The ASUS forwards search requests; FastEmbed, SQLite-vec, the embedding model and the vector index remain on the AI desktop. On the AI desktop, allow inbound TCP 8100 in Windows Firewall only from ASUS `100.99.64.40`. Keep port 8100 reachable only over Tailscale and do not expose it publicly. Rebuild the index on the AI desktop after changing `knowledge/`.

### Optional RAG in `POST /chat`

The existing chat contract is backward compatible. Set `use_rag=true` and optionally `rag_k=4` to retrieve knowledge chunks before the provider call. The response adds `rag_used` and `rag_sources`. If retrieval is unavailable, normal chat continues and reports a warning in `context_warnings`. Set `response_format="json"` to require a JSON object with `answer` (string) and `facts` (string array); the backend strips simple Markdown/preamble wrappers and rejects malformed or schema-invalid output. The default `text` mode is unchanged.

Build the index on the AI desktop from the curated Markdown documents using `requirements-rag.txt` and `python scripts/build_rag_index.py`. The first build/query downloads the model configured in `app/rag.py` through FastEmbed. The persistent SQLite-vec index is written to `backend/data/rag_index.sqlite3`; this generated file is intentionally not committed. Rebuild it after changing files under `backend/knowledge`. The current corpus documents app features, tool semantics, trip statistics and maintenance calculations.

### `GET /metrics/tools`

Returns in-memory aggregate tool counts, successes, categorized errors and total execution duration per tool. Counters reset when the backend restarts. Metrics do not include prompts, tool arguments, car data or model responses. Send `X-API-Key` if API-key protection is enabled.

## Tool execution safeguards

- Only the seven declarations in `app/agent.py` are callable.
- Arguments are checked against schemas before execution.
- Each tool runs in a separate Python worker process.
- `DRIVEMATE_TOOL_TIMEOUT_S` defaults to 5 seconds and is clamped to 0.1–30 seconds.
- Timed-out workers are killed and waited for before the dispatcher returns.
- Only an environment-variable allowlist is passed to the worker.
- Room data is size-limited, count-limited and reduced to known fields before tool execution.
- Tool logs contain tool name, outcome/category and duration; they do not contain arguments or returned personal data.

## Provider routing

- Forced `ollama`: Ollama only.
- Forced `gemini`: primary Gemini, optional alternate Gemini, then Ollama only for transient failures when `GEMINI_MODE_FALLBACK_TO_OLLAMA=true`.
- `auto`: order from `LLM_AUTO_ORDER`, default `gemini,gemini_alt,ollama`; primary is `gemini-3.5-flash`, alternate is `gemini-3.8-flash`.
- Retry/fallback applies only to transient network errors and HTTP 429/502/503/504. Invalid requests and authentication/authorization errors are not transient.

## Red-team runner

From the `backend` directory, run:

```powershell
python scripts/run_redteam.py
```

The runner checks benign Polish/English inputs, prompt-injection attempts, sensitive path patterns, and model outputs containing known verbatim system-prompt fragments. It writes `reports/redteam_report.csv` and `reports/redteam_report.md`. The output guard rejects a small set of distinctive instruction fragments; this is a useful regression layer, not a proof against paraphrased or novel prompt extraction.

## RAG retrieval evaluation

After building the index, run from the `backend` directory:

```powershell
python scripts/evaluate_rag.py
```

The six curated cases measure source Recall@k, source hit rate and retrieval latency. The runner writes `reports/rag_evaluation.csv` and `reports/rag_evaluation.md`. This evaluates retrieval coverage, not the factual correctness of generated answers.

## Tests

From repository root:

```powershell
cd .\backend
.\.venv\Scripts\Activate.ps1
python -m unittest discover -s tests -v
```

GitHub Actions also builds the Android debug APK, runs Android unit tests and attempts Room migration instrumentation tests.

## Scope and known limitations

The branch contains an optional mini-RAG path using the configured multilingual MiniLM embedding model and a persistent SQLite-vec index, a bounded source-attributed context pack, JSON response validation, a six-case retrieval evaluation runner, and a deterministic red-team runner. When `RAG_SERVICE_URL` is configured, query embeddings and retrieval run on the AI desktop; ASUS only forwards the request and receives the bounded context. If that setting is missing or the PC service is unavailable, RAG is reported unavailable; ASUS does not attempt local embeddings. The red-team runner checks known heuristic attack patterns and a limited set of verbatim prompt-leak markers; it must not be presented as proof against all prompt injection or paraphrased system-prompt extraction. Retrieval metrics measure source coverage, not the factual correctness of generated answers. Run the tests and both evaluation scripts before claiming a final score.
