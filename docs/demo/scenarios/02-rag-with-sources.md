# Demo 02 — RAG with source attribution

## Goal

Show that the assistant uses retrieved DriveMate documentation and identifies the sources.

## Preconditions

- PC RAG service and index are running.
- Backend is configured to reach the RAG service.
- Record the index revision and embedding model.
- Use a question whose answer is present in a known Markdown knowledge file.

## Suggested question

“How does DriveMate calculate the average speed from completed trips?”

Before recording, verify that the current indexed knowledge corpus contains the relevant explanation and identify the expected source file.

## Expected flow

1. Android sends the question to POST /chat with RAG enabled.
2. Backend requests top-k retrieval.
3. RAG embeds the query and searches the SQLite-vec index.
4. Retrieved chunks include source and chunk metadata.
5. The backend packs bounded reference context for the model.
6. The model answers using the retrieved evidence.
7. The response exposes the source list.

## Negative control

Ask a question whose answer is not present in the indexed documents. The assistant should say that the available documentation does not establish the answer, rather than inventing a source or unsupported fact.

## Capture

- screenshots/rag/01-question.png
- screenshots/rag/02-answer.png
- screenshots/rag/03-sources.png
- Optional gifs/rag-with-sources.gif

## Evidence to record

Question, expected source IDs, returned source IDs, k, retrieval latency, answer assessment, provider/model, commit SHA and index revision.

## Result

- Status: PENDING
- Expected sources:
- Returned sources:
- Actual result:
- Notes:
