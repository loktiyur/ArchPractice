# 2. API contract

Part of the [architecture](../architecture.md), roadmap part M1.2 ([#5](https://github.com/loktiyur/ArchPractice/issues/5)). It builds on the [data model](../architecture.md#1-data-model). How the contract is kept in sync between backend and client is [ADR 0017](../adr/0017-api-contract-approach.md).

The client only ever talks to the backend through this HTTP API ([ADR 0004](../adr/0004-backend-runs-locally-first.md)). The same API serves the local backend now and the hosted one after M9.

## 2.1 Conventions
| Topic | Rule |
|---|---|
| Base path | `/api/v1`. A breaking change gets `/api/v2`; additions don't |
| Format | JSON, UTF-8. Field names in `camelCase` |
| IDs | UUID strings. Records the user creates get their ID from the device (ADR 0009) |
| Timestamps | ISO-8601 in UTC (`2026-12-26T10:15:00Z`), always set by the server |
| Enum values | Lowercase `snake_case` strings, the same as in the database (`in_progress`) |
| Unknown fields | Both sides ignore unknown fields, so adding a field never breaks the other side. The `work` document is the exception: it is validated against its JSON Schema |
| Lists | Wrapped in an object, `{ "items": [...] }`. A `nextCursor` can be added later without breaking clients. No pagination in the MVP |
| Size limits | Request body 1 MB; the `work` document 512 KB |
| Current user | Never in the URL. The backend takes it from the request's authentication. Locally, that is the default dev user |
| Hidden content | Never in task responses. It leaves the backend only inside the review prompt bundle, and in the summary after completion |

## 2.2 Authentication and transport
- **Local (now):** every request carries `Authorization: Bearer <launch token>`. The desktop app generates the token at each launch and passes it to the backend child process ([ADR 0004](../adr/0004-backend-runs-locally-first.md)).
  - The backend also checks `Host` (`127.0.0.1:<port>`) and rejects any request with a browser `Origin`.
  - A wrong or missing token → `401`.
- **Hosted (M9):** real user authentication, defined by the authentication ADR. The endpoints stay the same.

## 2.3 Optimistic locking
- **The version is a field in the JSON body,** not an `ETag`/`If-Match` header.
  - Every changeable resource (`attempt`, `reviewSession`) returns `version`.
  - Every command that changes it sends the `version` the client last saw.
- **A mismatch → `409`, problem type `version-conflict`.** The response includes `currentVersion`. The client then offers to reload.
- **Server-side changes also increment `version`,** e.g. the status change when a review completes. The response always returns the new version.
- **Why a body field and not `If-Match`:** it's simpler in the Kotlin client and in tests, and it's visible in the OpenAPI schema. HTTP caching, the main benefit of ETags, isn't needed here.

## 2.4 Safe retries
A request can be sent again after a timeout without creating duplicates.

| Operation | How it's safe |
|---|---|
| Create attempt, start review session | The client sends the new record's UUID. The same ID with the same content → `200` with the stored record (the first call returns `201`). The same ID with different content → `409` `id-conflict` |
| Post a review message | The message UUID, plus `expectedSeq` ([§1.3](../architecture.md#review_message-module-review)) |
| Save work, change step, submit, abandon | The `version` check: a repeat of an already applied change gets `409`. The client then re-reads the attempt and sees the change was applied |
| Finish a review | `attempt_summary.attempt_id` is unique: a repeat returns the stored summary |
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
- **Spring's built-in `ProblemDetail` support** produces the responses (verify the exact setup for the chosen Spring Boot version in M1.6).
- **Error types:**

| `type` (after `urn:archpractice:problem:`) | Status | When | Extra fields |
|---|---|---|---|
| `validation-failed` | 400 | Malformed request, or `work` fails its JSON Schema | `errors: [{ "pointer", "message" }]` (JSON Pointer) |
| `unauthorized` | 401 | Missing or wrong token | |
| `not-found` | 404 | Unknown ID, or a record of another user (never `403`, so IDs can't be probed) | |
| `version-conflict` | 409 | Stale `version` | `currentVersion` |
| `id-conflict` | 409 | The same client ID with different content | |
| `answers-locked` | 409 | Changing locked parts of `work` ([§1.5](../architecture.md#15-answer-rules-and-status-flow)) | |
| `invalid-state` | 409 | The command isn't allowed in the current status or step, e.g. submitting twice | `currentStatus`, `currentStep` |
| `transcript-moved` | 409 | `expectedSeq` is behind the session's transcript | `nextSeq` |
| `review-active` | 409 | Starting a session while another is active | `activeSessionId` |
| `summary-invalid` | 422 | The reviewer's summary doesn't match the summary schema (M1.3) | `errors` |
| `payload-too-large` | 413 | Over the size limits | |
| `unknown-task` | 422 | `taskId` isn't in the loaded content | |
| `internal` | 500 | Anything unexpected. `detail` never contains a stack trace | `traceId` |

## 2.6 Endpoints
All paths are under `/api/v1`. The module column is the backend module that owns the controller ([ADR 0013](../adr/0013-backend-structure.md)).

**The launcher's readiness check is Spring Actuator's `GET /actuator/health`,** outside `/api/v1`, as in [ADR 0004](../adr/0004-backend-runs-locally-first.md). Only the `health` endpoint is exposed, and it needs the token too.

| Method and path | Module | Purpose |
|---|---|---|
| `GET /me` | identity | The current user |
| `GET /tasks` | content | The task list |
| `GET /tasks/{taskId}` | content | One task's visible content |
| `GET /codebases/{codebaseId}/tree` | content | The file tree for the code viewer |
| `GET /codebases/{codebaseId}/file?path=` | content | One file's content |
| `GET /attempts` | exercise | My attempts, newest first |
| `POST /attempts` | exercise | Start an attempt |
| `GET /attempts/{id}` | exercise | One attempt, with its `work` |
| `PUT /attempts/{id}/work` | exercise | Autosave the `work` document |
| `POST /attempts/{id}/step` | exercise | Move `currentStep` forward |
| `POST /attempts/{id}/submit` | exercise | Submit the answers |
| `POST /attempts/{id}/abandon` | exercise | Abandon an unfinished attempt |
| `DELETE /attempts/{id}` | exercise | Delete an attempt and everything under it |
| `GET /attempts/{id}/summary` | exercise | The result |
| `POST /attempts/{id}/review-sessions` | review | Start a review session |
| `GET /review-sessions/{id}` | review | A session with its messages |
| `GET /review-sessions/{id}/turn-request` | review | The prompt bundle for the next reviewer turn (Claude Code executor) |
| `POST /review-sessions/{id}/messages` | review | Post a user message, or a reviewer turn from the client |
| `POST /review-sessions/{id}/turns` | review | Run the next reviewer turn in the backend (Claude API or fake executor), streamed over SSE |
| `POST /review-sessions/{id}/summary` | review | Post the reviewer's final summary and complete the review |
| `POST /review-sessions/{id}/abandon` | review | Stop the session |

### Tasks and codebases (`content`)
**`GET /tasks`** returns the list for the task screen. With only a few tasks, the client filters by type, level and topic itself (MVP item 2). Query parameters can be added later without breaking anything.
```json
{ "items": [ { "id": "clinic-booking", "title": "Online booking for a clinic network",
               "type": "a", "levels": [1, 2, 3], "topics": ["api-design", "data-modeling"],
               "estimatedMinutes": 45, "codebaseId": null } ] }
```

**`GET /tasks/{taskId}?level=2`** returns the visible content for one level:
- the briefing, the task text, the constraints, and the questions and options without correctness or explanations;
- **the twist is not included**, because it is revealed only when the attempt reaches the twist step (see `GET /attempts/{id}`);
- the field structure follows the content format (M1.4).
- It also returns `contentHash`, the hash a new attempt will record.

**`GET /codebases/{codebaseId}/tree`** returns the whole file tree: `{ "items": [ { "path": "src/orders/OrderService.java", "sizeBytes": 4210 } ] }`. It's a flat list; the client builds the tree from the paths.

**`GET /codebases/{codebaseId}/file?path=src/orders/OrderService.java`** returns `{ "path", "language", "content", "lineCount" }`.
- `language` is a hint for syntax highlighting, taken from the file extension.
- The path is checked against the codebase's file list, never resolved on disk directly, which prevents path traversal.
- Files over the snapshot's size limit (M1.4) → `413`.

### Attempts (`exercise`)
**`GET /attempts?taskId=`**: the list, without `work`.
```json
{ "items": [ { "id": "…", "taskId": "clinic-booking", "taskTitle": "…", "level": 2,
               "status": "review_pending", "currentStep": "review",
               "overallScore": null, "createdAt": "…", "updatedAt": "…" } ] }
```
- `taskTitle` comes from the current content, so the list needs no second request.
- `overallScore` comes from the summary, if there is one.

**`POST /attempts`**: `{ "id": "<uuid from device>", "taskId": "clinic-booking", "level": 2 }`
- Returns `201` with the full attempt: `version: 1`, `status: in_progress`, `currentStep: briefing`, an empty `work`.
- An unknown task → `422` `unknown-task`.

**`GET /attempts/{id}`**: the full attempt.
```json
{ "id": "…", "taskId": "…", "level": 2, "status": "in_progress", "currentStep": "solution",
  "work": { "schemaVersion": 1, "decomposition": { "nodes": [] }, "solution": {}, "twist": null },
  "twist": null, "contentChanged": false,
  "version": 7, "createdAt": "…", "updatedAt": "…" }
```
- **`twist`** holds the twist's visible text and questions once `currentStep` is `twist` or later. Otherwise it's `null`.
- **`contentChanged`** is `true` if the task's content hash changed since the attempt started, e.g. after an app update. The client shows a short notice; published IDs are stable (M1.4).

**`PUT /attempts/{id}/work`**: `{ "version": 7, "work": { … } }` → `200 { "version": 8, "updatedAt": "…" }`.
- **The whole document every time** (autosave, debounced by the client).
- Validated against the `work` JSON Schema.
- Changing a locked part → `409` `answers-locked`.

**`POST /attempts/{id}/step`**: `{ "version": 8, "step": "twist" }` → the full attempt.
- Moves `currentStep` forward only. Moving back → `409` `invalid-state`. The client can still *show* earlier steps; it just doesn't change `currentStep`.
- **Moving to `twist` locks `decomposition` and `solution`.** The client confirms this with the user first. The response includes the twist.
- Skipping steps forward is allowed (e.g. skipping the briefing).

**`POST /attempts/{id}/submit`**: `{ "version": 9 }` → the full attempt.
- **Level 1:** graded at once. Status `completed`, `currentStep: summary`.
- **Levels 2–3:** status `review_pending`, `currentStep: review`.
- Submitting again → `409` `invalid-state`.

**`POST /attempts/{id}/abandon`**: `{ "version": 9 }` → the full attempt, status `abandoned`.

**`DELETE /attempts/{id}`** → `204`. It's a hard delete, with no `version` needed; the client asks the user to confirm first.

**`GET /attempts/{id}/summary`** → the summary (fields as in [§1.3](../architecture.md#attempt_summary-module-exercise)): `overallScore`, `scores`, `questionResults`, `strengths`, `weaknesses`, `studyNext`, `source`, `createdAt`. If there's no summary yet → `404`.

### Review (`review`)
The review flow itself, meaning the turn sequence, the prompt bundle format, the SSE events and the summary JSON schema, is designed in M1.3. This section fixes only the endpoints and their safety rules.

**`POST /attempts/{attemptId}/review-sessions`**: `{ "id": "<uuid from device>" }` → `201` with the session.
- The attempt must be `review_pending`, and becomes `in_review`.
- Another session already active → `409` `review-active` with its ID, so a second device can join it instead.
- The session records `promptTemplateVersion` and `taskContentHash`.

**`GET /review-sessions/{id}`**: the session (`status`, `version`, `nextSeq`) with all its messages in `seq` order. A second device uses this to catch up.

**`GET /review-sessions/{id}/turn-request`**: for the **Claude Code executor** on desktop.
- Returns `{ "expectedSeq": 4, "kind": "question" | "summary", "bundle": { … } }`. The bundle format is M1.3.
- It contains hidden content. That is the one place it leaves the backend before the summary.
- `kind: summary` means the reviewer should now write the final summary.

**`POST /review-sessions/{id}/messages`**: one message.
```json
{ "id": "<turn uuid>", "expectedSeq": 4, "role": "reviewer",
  "content": "Markdown…", "executor": "claude_code", "model": "…", "meta": { "durationMs": 41000 } }
```
- User messages have `role: user` and no `executor`.
- **Response:** `201` with the stored message (or `200` if it's a resend).
- **Conflicts:** a stale `expectedSeq` → `409` `transcript-moved`; a reused `id` with different content → `409` `id-conflict`.

**`POST /review-sessions/{id}/turns`**: for **backend executors** (Claude API, fake).
- Request: `{ "turnId": "<uuid>", "expectedSeq": 4 }`. Response: `text/event-stream`.
- The stream sends the reviewer's text as it is produced, then the stored message, or an error. The event names are M1.3.
- The same `turnId` sent again returns the stored message, without running the executor again.

**`POST /review-sessions/{id}/summary`**: `{ "turnId": "<uuid>", "expectedSeq": 9, "content": "<the reviewer's raw summary output>", "executor": "claude_code", "model": "…" }`
- The backend validates and parses the summary, stores it as the final reviewer message, and in one transaction:
  1. inserts the `attempt_summary`;
  2. marks the session `completed`;
  3. marks the attempt `completed`.
- Returns `201` with the summary.
- Output that doesn't match the schema → `422` `summary-invalid`. The client retries the summary turn (the retry policy is M1.3).
- With a backend executor, the summary is the last turn of `POST …/turns` instead.

**`POST /review-sessions/{id}/abandon`**: `{ "version": 3 }`. The session becomes `abandoned`, and the attempt goes back to `review_pending`.

## 2.7 What is shared, and where it is checked
- **The backend's Java records are the source of the contract.** springdoc generates the OpenAPI document from them. It's committed as `api/openapi.json`, and CI fails if it changes without being committed ([ADR 0017](../adr/0017-api-contract-approach.md)).
- **The Kotlin client has its own DTOs** (`kotlinx.serialization`). Contract tests check them against `api/openapi.json` ([ADR 0010](../adr/0010-testing-strategy.md)).
- **Integration tests** cover every error type in 2.5, the retry cases in 2.4, and the lock rules.

## 2.8 Not in the MVP
- Pagination, server-side filtering and sorting (added without breaking anything when needed).
- Rate limiting: there's one local user. It's needed with hosting in M9.
- Account endpoints (sign-in, OAuth, the data upload): M9.
- Caching headers (`ETag`, `Cache-Control`): the API serves one user over localhost.
