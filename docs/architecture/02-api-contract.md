# 2. API contract

Part of the [architecture](../architecture.md), roadmap part M1.2 ([#5](https://github.com/loktiyur/ArchPractice/issues/5)). It builds on the [data model](../architecture.md#1-data-model) and the [content format](04-content-format.md). How the contract is kept in sync between backend and client is [ADR 0017](../adr/0017-api-contract-approach.md).

The client only ever talks to the backend through this HTTP API ([ADR 0004](../adr/0004-backend-runs-locally-first.md)). The same API serves the local backend now and the hosted one after M9.

## 2.1 Conventions
| Topic | Rule |
|---|---|
| Base path | `/api/v1`. A breaking change gets `/api/v2`; additions don't |
| Format | JSON, UTF-8. Field names in `camelCase` |
| IDs | UUID strings. Records the user creates get their ID from the device, including review turn IDs (ADR 0009) |
| Timestamps | ISO-8601 in UTC (`2026-12-26T10:15:00Z`), always set by the server |
| Enum values | Lowercase `snake_case` strings, the same in the content files, the API and the database (`in_progress`, `tech_spec`, `a`) |
| Nullable fields | Always present, with `null` when empty, never left out. Every DTO field is annotated `@NotNull` or `@Nullable`, so the OpenAPI document is exact (ADR 0017) |
| Unknown fields | Both sides ignore unknown fields, so adding a field never breaks the other side. The `work` document is the exception: it is validated against its JSON Schema |
| Lists | Wrapped in an object, `{ "items": [...] }`. A `nextCursor` can be added later without breaking clients. No pagination in the MVP |
| Size limits | Request body 1 MB; the `work` document 512 KB; a review message's `content` 64 KB |
| Current user | Never in the URL. The backend takes it from the request's authentication. Locally, that is the default dev user |
| Hidden content | Never in task responses. It leaves the backend only inside the review prompt bundle, and in the summary after completion |

## 2.2 Authentication and transport
- **Local (now):** every request on every path, including `/actuator/health`, carries `Authorization: Bearer <launch token>`.
  - The desktop app generates the token at each launch. It passes it to the backend child process in the `ARCHPRACTICE_TOKEN` environment variable, never as a command-line argument, which `ps` would show ([§6.3](06-versions-config.md)).
  - The backend compares the token in constant time.
  - **Any request with an `Origin` header is rejected:** only a browser sends one, and the desktop client never does.
  - `Host` must be `127.0.0.1:<port>`.
  - A missing or wrong token, an `Origin` header, or a wrong `Host` → `401` `unauthorized`.
- **The OpenAPI endpoint `/v3/api-docs` is turned off outside the `test` profile.** The drift test is its only user (ADR 0017).
- **Hosted (M9):** real user authentication, defined by the authentication ADR. The endpoints stay the same.

## 2.3 Optimistic locking
- **The version is a field in the JSON body,** not an `ETag`/`If-Match` header.
  - Every changeable resource (`attempt`, `reviewSession`) returns `version`.
  - Every command that changes it sends the `version` the client last saw.
- **A mismatch → `409` `version-conflict`.** The response includes `currentVersion`. The client then offers to reload.
- **Server-side changes also increment `version`,** e.g. the status change when a review completes. Responses always return the new version.
- **Why a body field and not `If-Match`:** it's simpler in the Kotlin client and in tests, and it's visible in the OpenAPI schema. HTTP caching, the main benefit of ETags, isn't needed here.

## 2.4 Safe retries
A request can be sent again after a timeout without creating duplicates.

| Operation | How it's safe |
|---|---|
| Create attempt, start review session | The client sends the new record's UUID. The same ID with the same content → `200` with the stored record (the first call returns `201`). The same ID with different content → `409` `id-conflict` |
| Post a review message | The message UUID, plus `expectedSeq` ([§1.3](../architecture.md#review_message-module-review)) |
| Run a backend turn | The client's `turnId`. Sent again after it finished → the stored message, without running the executor again. Sent again while it is still running → `409` `invalid-state` |
| Save work, change step, submit, abandon | The `version` check: a repeat of an already applied change gets `409`. The client then re-reads the attempt, compares it with what it sent, and sees that the change was applied |
| Finish a review | `attempt_summary.attempt_id` is unique: a repeat returns the stored summary. A rejected summary (`422`) stores nothing; the re-run is a new run with a new `turnId` |
| Delete an attempt | `DELETE` of a missing attempt → `204` too |

## 2.5 Errors: RFC 9457 problem details
Every error response is `application/problem+json`:
```json
{ "type": "urn:archpractice:problem:version-conflict",
  "title": "The attempt was changed elsewhere",
  "status": 409,
  "detail": "Expected version 7, current version is 8.",
  "instance": "/api/v1/attempts/0193…/work",
  "currentVersion": 8 }
```
- **The client decides by `type`**, never by `title` or `detail`, which are for people and logs.
- **Extra fields sit at the top level.** Each one is documented in the OpenAPI schema. On the client, that fits one `ProblemDetails` class with nullable fields.
- **Spring's built-in `ProblemDetail` support** produces the responses (verify the exact setup for Spring Boot 4.2 in M3).
- **Framework errors** such as `405` or `415` come back with `type: about:blank`. The client treats them by status, as bugs.
- **Error types:**

| `type` (after `urn:archpractice:problem:`) | Status | When | Extra fields |
|---|---|---|---|
| `validation-failed` | 400 | A malformed request; `work` failing its JSON Schema; a level the task doesn't offer; unanswered Level 1 questions at submit | `errors: [{ "pointer", "message" }]` (JSON Pointer) |
| `unauthorized` | 401 | A missing or wrong token, an `Origin` header, or a wrong `Host` | |
| `not-found` | 404 | An unknown ID, or a record of another user (never `403`, so IDs can't be probed) | |
| `version-conflict` | 409 | A stale `version` | `currentVersion` |
| `id-conflict` | 409 | The same client ID with different content | |
| `invalid-state` | 409 | The command isn't allowed now. Examples: changing locked answers; submitting twice; abandoning during a review; starting a second review session; a turn already running | `currentStatus`, `currentStep`, `activeSessionId` (each when relevant) |
| `transcript-moved` | 409 | `expectedSeq` is behind the session's transcript | `nextSeq` |
| `payload-too-large` | 413 | Over the size limits | |
| `unknown-task` | 422 | `taskId` isn't in the loaded content, or the task is retired | |
| `summary-invalid` | 422 | The reviewer's summary doesn't match the summary schema (M1.3) | `errors` |
| `internal` | 500 | Anything unexpected. `detail` never contains a stack trace | `traceId` |

## 2.6 Endpoints
All paths are under `/api/v1`. The module column is the backend module that owns the controller ([ADR 0013](../adr/0013-backend-structure.md)).

**The launcher's readiness check is Spring Actuator's `GET /actuator/health`,** outside `/api/v1`, as in [ADR 0004](../adr/0004-backend-runs-locally-first.md). Only the `health` endpoint is exposed, and it needs the token too.

| Method and path | Module | Purpose |
|---|---|---|
| `GET /me` | identity | The current user |
| `GET /tasks` | content | The task list |
| `GET /tasks/{taskId}` | content | One task's visible content |
| `GET /codebases/{codebaseId}` | content | A codebase's description, modules and file list, for the code viewer |
| `GET /codebases/{codebaseId}/file?path=` | content | One file's content |
| `GET /attempts` | exercise | My attempts, newest first |
| `POST /attempts` | exercise | Start an attempt |
| `GET /attempts/{id}` | exercise | One attempt, with its `work` and, once completed, its summary |
| `PUT /attempts/{id}/work` | exercise | Autosave the `work` document |
| `POST /attempts/{id}/step` | exercise | Move `currentStep` forward |
| `POST /attempts/{id}/submit` | exercise | Submit the answers |
| `POST /attempts/{id}/abandon` | exercise | Abandon an unfinished attempt |
| `DELETE /attempts/{id}` | exercise | Delete an attempt and everything under it |
| `POST /attempts/{id}/review-sessions` | review | Start a review session |
| `GET /attempts/{id}/review-sessions` | review | All sessions of an attempt, newest first, including failed and abandoned ones |
| `GET /review-sessions/{id}` | review | A session with its messages |
| `GET /review-sessions/{id}/turn-request` | review | The prompt bundle for the next reviewer turn (Claude Code executor) |
| `POST /review-sessions/{id}/messages` | review | Post a user message, or a reviewer turn from the client |
| `POST /review-sessions/{id}/turns` | review | Run the next reviewer turn in the backend (Claude API or fake executor), streamed over SSE |
| `POST /review-sessions/{id}/summary` | review | Post the reviewer's final summary and complete the review |
| `POST /review-sessions/{id}/abandon` | review | Stop the session |

### Tasks and codebases (`content`)
**`GET /tasks`** returns the list for the task screen, without retired tasks. With only a few tasks, the client filters by type, level and topic itself (MVP item 2). Query parameters can be added later without breaking anything.
```json
{ "items": [ { "id": "clinic-booking", "title": "Online booking for a clinic network",
               "type": "a", "topics": ["api-design", "data-modeling"],
               "levels": [ { "level": 1, "minutes": 30 }, { "level": 3, "minutes": 60 } ],
               "codebaseId": null } ] }
```

**`GET /tasks/{taskId}`** returns the task's full public view for every level it offers. The field structure comes from the content format's allowlist ([§4](04-content-format.md)):
- the briefing, the task text, the constraints, and the questions and options without correctness or explanations;
- **`hasTwist`**, but not the twist itself, which is revealed only when the attempt reaches the twist step (see `GET /attempts/{id}`);
- retired tasks are still served here, so existing attempts can show them.

**`GET /codebases/{codebaseId}`** returns `{ "id", "title", "stack", "description", "modules": [ { "id", "title", "paths" } ], "files": [ { "path", "sizeBytes" } ] }`.
- The client builds the file tree from the paths.
- The list of modules feeds the "affected modules" picker in Type B change plans.

**`GET /codebases/{codebaseId}/file?path=src/orders/OrderService.java`** returns `{ "path", "language", "content" }`.
- `language` is a hint for syntax highlighting, taken from the file extension.
- The path must exactly match an entry in the codebase's file list; it is never resolved on disk directly, which prevents path traversal.
- The content validator already rejects files over the snapshot limits ([§4](04-content-format.md)), so oversized files can't reach the viewer.

### Attempts (`exercise`)
**`GET /attempts?taskId=`**: the list, without `work`.
```json
{ "items": [ { "id": "…", "taskId": "clinic-booking", "taskTitle": "…", "level": 2,
               "status": "review_pending", "currentStep": "review",
               "overallScore": null, "perfectlyMade": false, "createdAt": "…", "updatedAt": "…" } ] }
```
- `taskTitle` comes from the current content, so the list needs no second request.
- `overallScore` and `perfectlyMade` come from the summary, if there is one. The task list shows the "Perfectly made" badge on a task if any of its attempts has it ([§3.7](03-review-flow.md#37-the-summary)).

**`POST /attempts`**: `{ "id": "<uuid from device>", "taskId": "clinic-booking", "level": 2 }`
- Returns `201` with the full attempt: `version: 1`, `status: in_progress`, `currentStep: briefing`, an empty `work`.
- The server records the task's current content hash.
- An unknown or retired task → `422` `unknown-task`. A level the task doesn't offer → `400` `validation-failed`.

**`GET /attempts/{id}`**: the full attempt.
```json
{ "id": "…", "taskId": "…", "level": 2, "status": "in_progress", "currentStep": "solution",
  "work": { "schemaVersion": 1, "decomposition": { "nodes": [] }, "solution": {}, "twist": null },
  "twistContent": null, "summary": null, "contentChanged": false,
  "version": 7, "createdAt": "…", "updatedAt": "…" }
```
- **`twistContent`**: the twist's visible text and questions, once `currentStep` is `twist` or later. Otherwise `null`.
- **`summary`**: the result, once the attempt is `completed`, with the fields of [§1.3](../architecture.md#attempt_summary-module-exercise). Otherwise `null`. It also carries `perfectlyMade`, derived from the stored scores.
- **`contentChanged`**: `true` if the task's content hash changed since the attempt started, e.g. after an app update or a rubric edit. The client shows a short notice; published IDs are stable ([§4](04-content-format.md)).

**`PUT /attempts/{id}/work`**: `{ "version": 7, "work": { … } }` → `200 { "version": 8, "updatedAt": "…" }`.
- **The whole document every time.** The client debounces autosave and keeps one request in flight.
- Allowed while `status = in_progress`, at any step:
  - before the twist step, `answers`, `decomposition` and `solution` can change;
  - at the twist step, only `twist` can change.
- Validated against the `work` JSON Schema.
- A change to a locked part → `409` `invalid-state`.

**`POST /attempts/{id}/step`**: `{ "version": 8, "step": "twist" }` → the full attempt.
- **Allowed targets:** `task`, `decomposition`, `solution` and `twist`. `review` and `summary` are set only by submit.
- Moves `currentStep` forward only, and skipping steps forward is allowed (e.g. skipping the briefing). Moving back → `409` `invalid-state`. The client can still *show* earlier steps; it just doesn't change `currentStep`.
- **Moving to `twist` locks `answers`, `decomposition` and `solution`,** so the client confirms it with the user first.
  - The server sets `work.twist.twistId` and returns `twistContent`.
  - A task without a twist → `409` `invalid-state`.

**`POST /attempts/{id}/submit`**: `{ "version": 9 }` → the full attempt.
- If the task has a twist, `currentStep` must be `twist`. Otherwise → `409` `invalid-state`.
- **Level 1:** every question must be answered, otherwise `400` `validation-failed` with a pointer to each unanswered one. It is graded at once: status `completed`, `currentStep: summary`, and the response includes `summary`.
- **Levels 2–3:** status `review_pending`, `currentStep: review`. Free-text answers that aren't in English → `400` `validation-failed`, with a pointer to each ([§3.6](03-review-flow.md#36-the-reviewers-instructions-system)).
- Submitting again → `409` `invalid-state`.

**`POST /attempts/{id}/abandon`**: `{ "version": 9 }` → the full attempt, status `abandoned`.
- Allowed in `in_progress` and `review_pending`.
- During a review (`in_review`) → `409` `invalid-state`. The client abandons the review session first, which returns the attempt to `review_pending`. That keeps `exercise` from calling `review` ([ADR 0013](../adr/0013-backend-structure.md)).

**`DELETE /attempts/{id}`** → `204`. It's a hard delete, with no `version` needed; the client asks the user to confirm first.

### Review (`review`)
**The review flow itself is in [§3](03-review-flow.md):** the turn sequence and kinds, the prompt bundle, the file selection, how the user asks for the verdict, the SSE events and the summary schema. This section fixes the endpoints and their safety rules.

**`POST /attempts/{attemptId}/review-sessions`**: `{ "id": "<uuid from device>" }` → `201` with the session.
- The attempt must be `review_pending`, and becomes `in_review`.
- If another session is active → `409` `invalid-state` with `activeSessionId`, so a second device can join that session instead.
- The session records `promptTemplateVersion` and `taskContentHash`.

**`GET /attempts/{attemptId}/review-sessions`**: `{ "items": [ { "id", "status", "failureReason", "messageCount", "createdAt", "endedAt" } ] }`, newest first. The client uses it to show the history of an attempt's reviews, so past discussions, failed ones included, stay readable.

**`GET /review-sessions/{id}`**: the session (`status`, `failureReason`, `version`, `nextSeq`) with all its messages in `seq` order. A second device uses this to catch up.

**`GET /review-sessions/{id}/turn-request`**: for the **Claude Code executor** on desktop.
- Returns `{ "expectedSeq": 4, "kind": "opening" | "follow_up" | "summary", "bundle": { … } }`, with `Cache-Control: no-store`. The bundle is described in [§3.4](03-review-flow.md#34-the-prompt-bundle).
- **`?kind=summary`** asks for the verdict. That is allowed once the user has replied at least once. Without the parameter, the backend picks the kind from the session state ([§3.3](03-review-flow.md#33-the-turn-sequence)); a question turn while the reviewer is waiting for the user → `409 invalid-state`.
- It contains hidden content. That is the one place it leaves the backend before the summary.
- `summary` means the reviewer should now write the final summary; the bundle then has an `outputSchema`. After the last question turn, the backend returns `summary` by itself ([§3.3](03-review-flow.md#33-the-turn-sequence)).

**`POST /review-sessions/{id}/messages`**: one message.
```json
{ "id": "<turn uuid>", "expectedSeq": 4, "role": "reviewer",
  "content": "Markdown…", "executor": "claude_code", "model": "…", "meta": { "durationMs": 41000 } }
```
- User messages have `role: user` and `executor: null`.
- **Response:** `201` with the stored message (or `200` if it's a resend).
- **Conflicts:** a stale `expectedSeq` → `409` `transcript-moved`; a reused `id` with different content → `409` `id-conflict`.
- Posting a message doesn't change the session's `version`; `expectedSeq` protects the transcript. A reviewer message after the turn limit → `409 invalid-state`; a user message over 2,000 characters, or not in English ([§3.6](03-review-flow.md#36-the-reviewers-instructions-system)) → `400 validation-failed`. For `role: reviewer`, `executor` is set by the server from the endpoint (`claude_code`), not trusted from the body.

**`POST /review-sessions/{id}/turns`**: for **backend executors** (Claude API, fake).
- Request: `{ "turnId": "<uuid>", "expectedSeq": 4, "kind": null }`. `kind` is null, or `summary` to ask for the verdict.
- **Errors before the stream starts** are normal `problem+json` responses.
- **On success,** the response is `text/event-stream`: the reviewer's text as it is produced, then the stored message or summary. An error during the stream is an `error` event that carries the same problem JSON. The events are in [§3.8](03-review-flow.md#38-server-run-turns-the-sse-events).
- **Resending a `turnId`:** while it's still running → `409 invalid-state`. Once it has finished → a short stream with only the `message` or `summary` event. A client disconnect doesn't cancel the turn: it finishes and is stored ([§3.8](03-review-flow.md#38-server-run-turns-the-sse-events)).

**`POST /review-sessions/{id}/summary`**: `{ "turnId": "<uuid>", "expectedSeq": 9, "content": "<the summary JSON>", "templateVersion": "3f9a1c2b4d5e", "model": "…", "meta": { … } }`
- `templateVersion` echoes the bundle's. `executor` is set by the server (`claude_code` for this endpoint), not taken from the body.
- The backend validates the summary ([§3.7](03-review-flow.md#37-the-summary)), stores it as the final reviewer message (the canonical JSON; the transcript shows its `verdict`), and in one transaction, locking the session and then the attempt:
  1. marks the session `completed`;
  2. inserts the `attempt_summary`, computed by `exercise`;
  3. marks the attempt `completed`.
- Returns `201` with the summary.
- Output that doesn't pass validation → `422` `summary-invalid` with `errors: [{ "pointer", "message" }]`, and nothing is stored. The client runs the summary again with a new `turnId`: at most 2 re-runs, then it ends the session as `failed`, with the reason ([§3.3](03-review-flow.md#33-the-turn-sequence)).
- With a backend executor, the summary is the last turn of `POST …/turns` instead.

**`POST /review-sessions/{id}/abandon`**: `{ "version": 3, "failureReason": null }`.
- The session ends, and the attempt goes back to `review_pending`.
- With a `failureReason` (e.g. the summary failed validation after every retry), the session status is `failed` instead of `abandoned`, and the reason is stored (owner decision).

## 2.7 What is shared, and where it is checked
- **The backend's Java records are the source of the contract.** springdoc generates the OpenAPI document from them. It's committed as `api/openapi.json`, and CI fails if it changes without being committed ([ADR 0017](../adr/0017-api-contract-approach.md)).
- **The Kotlin client has its own DTOs** (`kotlinx.serialization`). Golden JSON samples written by the backend tests are decoded strictly by client tests ([ADR 0010](../adr/0010-testing-strategy.md), ADR 0017).
- **The `work` document and the content files** are validated with the same JSON Schema library ([ADR 0018](../adr/0018-content-format.md)).
- **Integration tests** cover every error type in 2.5, the retry cases in 2.4, the lock and step rules, and the security checks in 2.2.

## 2.8 Not in the MVP
- Pagination, server-side filtering and sorting (added without breaking anything when needed).
- Rate limiting: there's one local user. It's needed with hosting in M9.
- Account endpoints (sign-in, OAuth, the data upload): M9.
- Caching headers (`ETag`, `Cache-Control`): the API serves one user over localhost.
- Tolerance of unknown enum values: the client and backend ship together in the MVP. It's needed once hosted clients can lag behind (M9).
