# Demo 01 — Function calling

## Goal

Show a real read-only DriveMate tool call and its final answer.

## Preconditions

- Use a test account or synthetic app data.
- Backend and selected model are running.
- Record the exact commit and provider/model.
- Confirm that the tool is in the backend allowlist.

## Suggested question

“List the cars saved in DriveMate and show the current mileage of my selected car.”

Use only data that is safe to show in a public demo. If real user data is present, replace it with synthetic test data before recording.

## Expected flow

1. Android sends the question to POST /chat.
2. Backend validates the question and app data.
3. The model proposes a function call.
4. Backend checks the tool name against the allowlist and validates arguments.
5. The dispatcher runs the tool in its isolated worker with a hard timeout.
6. The tool result is returned to the model.
7. The model finalizes a natural-language answer.
8. The app displays the answer and tool metadata.

## Capture

- screenshots/function-calling/01-question.png
- screenshots/function-calling/02-answer.png
- screenshots/function-calling/03-sanitized-tool-log.png
- Optional gifs/function-calling.gif

## Evidence to record

Provider/model, commit SHA, tool name, argument validation result, execution status and duration. Redact car identifiers and personal data.

## Result

- Status: PENDING
- Actual result:
- Notes:
