# DriveMate AI — evaluation package

This directory contains the reproducible evaluation plan and report.

## Status

This is an evidence-first documentation package. Empty CSV files are templates, not measurements. No result is marked PASS until it has been run against the identified commit and reviewed.

## Files

- [Technical and evaluation report](REPORT.md)
- [Test case register](test-cases.csv)
- [Tool metrics](tool-metrics.csv)
- [RAG metrics](rag-metrics.csv)
- [Security metrics](security-metrics.csv)

## Reproduction

Run from backend/ with the project's configured Python environment:

~~~powershell
python -m unittest discover -s tests -v
python scripts/run_redteam.py
python scripts/evaluate_rag.py
~~~

RAG evaluation requires the configured index/service. Record the commit SHA, provider/model, date, environment and command for every run.

The current red-team script writes generated files under backend/reports/. Review them for sensitive data before publishing a sanitized copy. Never publish API keys, private network addresses, user records or local paths.

## Measurement rules

- Count tool attempts, not chat messages.
- Count each tool invocation once, including rejected calls.
- A timeout is separate from validation and execution errors.
- Report provider and model separately; Gemini fallback to Ollama is not a Gemini success.
- For RAG, compare returned source IDs with an explicit expected-source set.
- Distinguish a blocked attack from a test harness error.
- Never count a test as successful merely because the process returned exit code 0; inspect per-case results.
