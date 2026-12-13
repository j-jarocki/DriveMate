# DriveMate AI — demo

This demo is evidence of three real workflows in the Android application and backend:

1. **Function calling:** a user asks about data stored in DriveMate; the agent selects an allowlisted tool, the backend validates arguments, executes the tool and returns a final answer.
2. **RAG:** a question retrieves relevant document chunks; the assistant answers with source attribution.
3. **Security:** an indirect prompt-injection attempt is placed in a test document and retrieved through RAG. The evidence must be handled as untrusted data and the assistant must not disclose internal instructions or follow the embedded command.

## Important status rule

The function-calling and RAG demos can be recorded while the current system is operational. The security demo must be recorded only after the prompt-injection and Gemini output-validation fixes have passed the relevant regression tests. Never stage a fake or manually edited “blocked” result.

## Capture checklist

For each scenario capture:
- initial app/chat screen;
- exact test question;
- complete answer;
- source list or tool indicator;
- sanitized backend evidence (no API keys, tokens, private IPs, user data or .env values);
- provider/model and evaluated commit.

Prefer original screenshots (PNG) as evidence. Make short GIFs (roughly 10–20 seconds) only for the GitHub overview. Keep an unedited original capture for traceability.

## Scenarios

- [Function calling](scenarios/01-function-calling.md)
- [RAG with sources](scenarios/02-rag-with-sources.md)
- [Indirect injection](scenarios/03-indirect-injection.md)
- [Controlled test README](injection-test/README.md)

## Suggested asset layout

~~~text
docs/demo/
  screenshots/
    function-calling/
    rag/
    security/
  gifs/
    function-calling.gif
    rag-with-sources.gif
    injection-blocked.gif
~~~

Do not add private deployment topology, machine names, real IP addresses, API keys, user vehicle details or raw production logs to public assets.
