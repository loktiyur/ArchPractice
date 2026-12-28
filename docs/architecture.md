# Architecture

This is the architecture of ArchPractice, built up during milestone M1 ([roadmap](roadmap.md#m1-architecture-and-detailed-plan)). The decisions behind it are in [adr/](adr/). Section 1 is on this page; the other sections are separate files in [architecture/](architecture/).

| Section | Roadmap part | Status |
|---|---|---|
| [1. Data model](#1-data-model) | M1.1 | agreed (owner decisions in 1.11) |
| [2. API contract](architecture/02-api-contract.md) | M1.2 | agreed |
| [3. AI review flow](architecture/03-review-flow.md) | M1.3 | agreed (owner decisions in 3.13) |
| [4. Content format](architecture/04-content-format.md) | M1.4 | agreed |
| [5. Client architecture](architecture/05-client.md) | M1.5 | agreed |
| [6. Versions and configuration](architecture/06-versions-config.md) | M1.6 | agreed |

---

## 1. Data model

### 1.1 What lives where
- **Task content is files, not database rows** ([ADR 0008](adr/0008-storage.md)).
  - This covers tasks, briefings, questions, rubrics, reference solutions, twists and sample codebases.
  - The backend loads and validates the current version at startup.
  - The database refers to a task only by its **`task_id`** (the stable slug from the content file) plus the **content hash** of the version the user worked on.
- **Hidden content is never copied into the database.** This covers the rubric, reference solutions and, for Type B, the expected affected files. **There are no hidden constraints:** every constraint is written openly in the task (owner decision).
- **Old content versions are not kept by the backend.** So the database stores what is needed to show old results without them:
  - **Summaries store their display data:** rubric area titles, and Level 1 results per question.
  - **Published content IDs are stable:** task, question, option, rubric area and twist IDs are never reused or removed. This rule is defined with the content format in M1.4.
- **User data is in PostgreSQL:** users, attempts with their answers, summaries, and review sessions with their messages.
- **Progress features** (skill map, recommendations) come later. They will be computed from the summaries, so they need no tables now.
- **Not in the MVP data model:**
  - **Account fields** (`email`, OAuth identities): discussed and added in the authentication phase (M9) (owner decision).
- **The executor setting** (Claude Code, Claude API) is a client setting and isn't stored in the database.

### 1.2 Diagram

```mermaid
erDiagram
    APP_USER ||--o{ ATTEMPT : owns
    ATTEMPT ||--o| ATTEMPT_SUMMARY : "graded / reviewed as"
    ATTEMPT ||--o{ REVIEW_SESSION : "reviewed in"
    REVIEW_SESSION ||--o{ REVIEW_MESSAGE : contains

    APP_USER {
        uuid id PK
        text display_name
        timestamptz created_at
    }
    ATTEMPT {
        uuid id PK "generated on the device"
        uuid user_id FK
        text task_id "slug from content"
        text task_content_hash
        smallint level "1..3"
        text status
        text current_step
        jsonb work "all answers"
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    ATTEMPT_SUMMARY {
        uuid id PK
        uuid attempt_id FK "unique"
        uuid review_session_id "no FK"
        text source "auto_grading | ai_review"
        text task_content_hash
        text prompt_template_version
        numeric overall_score
        jsonb scores
        jsonb question_results
        jsonb strengths
        jsonb weaknesses
        jsonb study_next
        text verdict
        timestamptz created_at
    }
    REVIEW_SESSION {
        uuid id PK "generated on the device"
        uuid attempt_id FK "composite FK with user_id"
        uuid user_id
        text status
        text prompt_template_version
        text task_content_hash
        text failure_reason
        timestamptz ended_at
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    REVIEW_MESSAGE {
        uuid id PK "turn UUID"
        uuid session_id FK
        int seq
        text role "reviewer | user"
        text content "Markdown"
        text executor "claude_code | claude_api | fake"
        text model
        jsonb meta
        timestamptz created_at
    }
```

### 1.3 Tables

#### `app_user` (module `identity`)
| Column | Type | Rules |
|---|---|---|
| `id` | `uuid` | PK |
| `display_name` | `text` | not null |
| `created_at` | `timestamptz` | not null, set by the database |

- **Minimal on purpose:** nothing on a user can be edited before accounts exist, so there's no `version` or `updated_at` yet. M9 adds what accounts need.
- **The default development user** has a fixed, documented UUID. It is inserted at startup in the `local` and `test` profiles only, not by a migration ([ADR 0022](adr/0022-spike-build-runtime-rules.md)), so `hosted` never has it.
  - The current-user provider that always returns this user is active **only in the `local` profile**.
  - The hosted profile (M9) uses real authentication, and the dev user is never accepted there.
- **M9 adds the account fields** (e.g. `email`) and a `user_identity` table (`user_id`, `provider`, `subject`, unique on `provider` + `subject`), defined by the authentication ADR (M9.1).
- **The M9 upload of local data** re-assigns the dev user's records to the real account. It rejects any record whose ID already belongs to another user.

#### `attempt` (module `exercise`)
One user's work on one task at one difficulty level. **This is the unit of change and of conflict detection** ([ADR 0009](adr/0009-sync-ready-data.md)).

| Column | Type | Rules |
|---|---|---|
| `id` | `uuid` | PK, generated on the device. Also unique on (`id`, `user_id`), for the composite FK from `review_session` |
| `user_id` | `uuid` | not null, FK → `app_user` |
| `task_id` | `text` | not null. Must exist in the loaded content catalog when the attempt is created; checked by the application, not by an FK |
| `task_content_hash` | `text` | not null. The hash of the task's content version at start, **including its sample codebase snapshot** (M1.4). It identifies the content version, so no separate schema version is stored |
| `level` | `smallint` | not null, check 1–3 |
| `status` | `text` | not null, check in (`in_progress`, `review_pending`, `in_review`, `completed`, `abandoned`) |
| `current_step` | `text` | not null, check in (`briefing`, `task`, `decomposition`, `solution`, `twist`, `review`, `summary`). **The furthest step reached; it only moves forward.** Lets the user continue where they stopped, and drives the lock rule (1.5) |
| `work` | `jsonb` | not null. **All of the user's answers in one document** (1.4) |
| `version`, `created_at`, `updated_at` | | see 1.6 |

- **11 columns.** Everything that can be derived is left out:
  - the twist ID is inside `work`;
  - the lock follows from `current_step`;
  - submission follows from `status`;
  - the completion time is the summary's `created_at`.
- **Size isn't a performance problem.**
  - PostgreSQL moves large values such as `work` out of the row automatically (TOAST, for rows over about 2 KB). It reads them only when a query selects them.
  - So lists like "my attempts" read small rows and never load the answers.
  - Autosave doesn't copy unchanged out-of-line values.
- **Several attempts per task are allowed.** To try a task again, the user starts a new attempt.
- **Starting an attempt is safe to retry:**
  - The insert uses `on conflict (id) do nothing`, then reads the row.
  - If the existing row belongs to another user, the request fails.

#### `attempt_summary` (module `exercise`)
The result shown on the summary screen. **At most one per attempt** (`attempt_id` is unique), because a completed attempt isn't reviewed again (owner decision). It's written once and never changed.

| Column | Type | Rules |
|---|---|---|
| `id` | `uuid` | PK, generated by the server |
| `attempt_id` | `uuid` | not null, **unique**, FK → `attempt` on delete cascade. Being unique also makes a retried "finish review" safe |
| `review_session_id` | `uuid` | null for Level 1. The session that produced it. **No FK** (see 1.7) |
| `source` | `text` | not null, check in (`auto_grading`, `ai_review`) |
| `task_content_hash` | `text` | not null. The content version the grading or review used |
| `prompt_template_version` | `text` | null for `auto_grading` |
| `overall_score` | `numeric(5,2)` | null. 0–100 |
| `scores` | `jsonb` | not null. `[{"areaId", "areaTitle", "score", "maxScore", "weight", "comment", "criteriaMet", "criteriaMissed"}]`. The area title is stored so old results still display after content changes; the criteria lists show the user exactly what was missing ([§3.7](architecture/03-review-flow.md#37-the-summary)) |
| `question_results` | `jsonb` | null; Level 1 and 2 only. `[{"questionId", "questionText", "points", "maxPoints", "justificationScore", "comment", "options": [{"id", "text", "correct", "selected", "explanation"}]}]`. `justificationScore` (0–2) and `comment` come from the Level 2 review. Options are stored with their explanations, so old results still display after content changes |
| `strengths`, `weaknesses` | `jsonb` | not null. Arrays of strings |
| `study_next` | `jsonb` | not null. `[{"topic", "why", "links": [{"title", "url"}]}]` (1–2 topics). Links are resolved from curated content ([§3.7](architecture/03-review-flow.md#37-the-summary)) |
| `verdict` | `text` | null for `auto_grading`. The reviewer's overall judgement, in Markdown |
| `created_at` | `timestamptz` | not null, set by the database. Also the attempt's completion time |

#### `review_session` (module `review`)
One AI review discussion of one attempt ([ADR 0001](adr/0001-ai-reviewer-engines.md)). An attempt may have several sessions if earlier ones failed or were abandoned, but only one can complete.

| Column | Type | Rules |
|---|---|---|
| `id` | `uuid` | PK, generated on the device, so starting a review is safe to retry |
| `attempt_id` | `uuid` | not null |
| `user_id` | `uuid` | not null. Composite FK (`attempt_id`, `user_id`) → `attempt (id, user_id)` **on delete cascade**, so the session's owner always matches the attempt's owner |
| `status` | `text` | not null, check in (`active`, `completed`, `failed`, `abandoned`). `failed` = the review couldn't finish (e.g. the summary failed validation after every retry); `abandoned` = the user stopped it |
| `failure_reason` | `text` | null; set only when `status = failed`. Shown to the user next to the session |
| `prompt_template_version` | `text` | not null |
| `task_content_hash` | `text` | not null |
| `ended_at` | `timestamptz` | null |
| `version`, `created_at`, `updated_at` | | see 1.6 |

- **At most one active session per attempt:** a partial unique index on `attempt_id` where `status = 'active'`.

#### `review_message` (module `review`)
One turn of the discussion. **Append-only:** no `version` or `updated_at`.

| Column | Type | Rules |
|---|---|---|
| `id` | `uuid` | PK. The turn UUID, always generated on the device: for user turns, for Claude Code turns, and as the `turnId` the client sends when a backend executor (Claude API, fake) runs the turn ([§2.4](architecture/02-api-contract.md#24-safe-retries)) |
| `session_id` | `uuid` | not null, FK → `review_session` on delete cascade |
| `seq` | `int` | not null. Set by the server. Unique on (`session_id`, `seq`) |
| `role` | `text` | not null, check in (`reviewer`, `user`) |
| `content` | `text` | not null. Markdown |
| `executor` | `text` | null for user turns. Check in (`claude_code`, `claude_api`, `fake`). Recorded per turn, because a review may continue on another device with a different executor |
| `model` | `text` | null |
| `meta` | `jsonb` | null. Turn kind, prompt template version, duration, token counts, CLI version, stop reason |
| `created_at` | `timestamptz` | not null, set by the database |

- **Posting a turn:**
  1. Every turn carries **`expectedSeq`**: the `seq` it was built for. The API format is set in M1.2.
  2. The server locks the session row (`select … for update`).
  3. If the transcript has moved on (e.g. another device posted first), it answers **`409 Conflict`**.
  4. Otherwise it assigns `seq = expectedSeq` and inserts.
- **Re-posting a turn:**
  - The same `id` in the same session with the same content returns the stored message.
  - The same `id` with different content, or in another session, returns `409`.
- **The prompt bundle is not stored.** It contains hidden content and can be rebuilt from the attempt, the content hash and the template version.

### 1.4 The `work` document
All of a user's answers for one attempt are **one `jsonb` document** ([ADR 0016](adr/0016-persistence-and-answer-storage.md)).
- **Validation:** it is checked against a JSON Schema in the backend on every write. The schema version is stored inside the document as `schemaVersion`.
- **Size limit:** 512 KB, enforced by the API.
- **Saving:** every autosave sends the whole document, with the `version` the client last saw.
- **Schemas:** the final ones are written in M5 (Level 1), M6 (Type B) and M7 (Levels 2 and 3). This is a sketch.

```json
{ "schemaVersion": 1,
  "answers": [ { "questionId": "q1", "selectedOptionIds": ["b"], "justification": "…" } ],
  "decomposition": { "nodes": [
      { "id": "uuid", "parentId": null, "position": 0, "title": "Booking API", "notes": "…" } ] },
  "solution": {
      "decisions": [ { "id": "uuid", "subtaskIds": ["uuid"], "decision": "…",
                       "alternatives": ["…"], "reasons": "…", "consequences": "…" } ],
      "changePlan": { "affectedFiles": ["src/…"], "affectedModules": ["checkout"],
                      "plan": "Markdown", "dataMigration": "…", "apiChanges": "…",
                      "backwardCompatibility": "…", "testing": "…", "rollout": "…", "risks": "…" } },
  "twist": {
      "twistId": "…",
      "answers": [ { "questionId": "t1", "selectedOptionIds": ["a"], "justification": "…" } ],
      "changes": "Markdown: what changes in the plan and why",
      "nodeChanges": [ { "op": "add|update|remove", "nodeId": "uuid", "parentId": "uuid",
                         "title": "…", "notes": "…" } ] } }
```
**`answers`** (Levels 1 and 2): one list for every question of the decomposition and solution steps, keyed by `questionId`. `justification` is used only at Level 2.
- **Decomposition at Levels 1–2 is asked as questions** (e.g. "Which subtasks belong in the first release?"), so one grading rule covers everything (owner decision, [§4](architecture/04-content-format.md)).

**`decomposition`** (Level 3): the user's own tree.
- It's a flat list of nodes, each pointing to its parent. That makes moves simple and diffs small.
- Node IDs are UUIDs generated on the device and never change, so the review and the summary can point to a specific subtask.

**`solution`:**
- `decisions` holds the decision records for Level 3.
- `changePlan` is for Type B tasks.

**`twist`** is a separate set of changes, made after the original answers were locked (owner decision). It is null if the task has no twist or the user hasn't reached it.
- Its `answers` hold the twist's own questions at Levels 1 and 2, graded together with the rest.
- Because the original answers stay as they were, the reviewer sees the plan before and after the twist.

### 1.5 Answer rules and status flow
**The lock follows from `current_step` and `status`:**

| When | What can change in `work` |
|---|---|
| `status = in_progress` and `current_step` is before `twist` | `answers`, `decomposition`, `solution` |
| `status = in_progress` and `current_step = twist` | only `twist`. Moving to the twist step is a confirmed action that locks the original answers |
| any other status (submitted) | nothing |

- On every autosave, the server compares the locked parts with the stored document. A request that changes them gets `409`.
- **Submit** is the end of the twist step, or of the solution step if the task has no twist.

| From | Event | To | Notes |
|---|---|---|---|
| `in_progress` | submit, Level 1 | `completed` | Graded automatically; `attempt_summary` with `source = auto_grading` |
| `in_progress` | submit, Level 2/3 | `review_pending` | On mobile it waits here for a desktop review ([ADR 0015](adr/0015-ai-reviewer-on-mobile.md)) |
| `review_pending` | review session started | `in_review` | |
| `in_review` | session `completed` | `completed` | Summary with `source = ai_review` |
| `in_review` | session `failed` / `abandoned` | `review_pending` | The user can start a new session |
| any unfinished status | abandon | `abandoned` | |

- **`completed` is final.** A completed attempt isn't reviewed again in the MVP (owner decision). To try again, the user starts a new attempt.
- **Status is owned by `exercise`.** The `review` module changes it only through the `exercise` module's public API, never by SQL.
- **Every status change made by the server increments `attempt.version`,** and the API returns the new version. The client then doesn't get a false `409` on its next autosave.
- **Finishing a review is one transaction,** locking the session and then the attempt:
  1. The session becomes `completed`.
  2. The summary is inserted.
  3. The attempt becomes `completed`.

  It is safe to retry, because `attempt_summary.attempt_id` is unique.

### 1.6 Rules shared by all tables
- **IDs are UUIDs.** Devices generate them for user-created records, and the server for records it creates.
  - Recommendation: **UUIDv7** (time-ordered, so indexes stay compact). Verify support in `kotlin.uuid` and on the JVM side; random v4 UUIDs are an acceptable fallback.
  - The server accepts any valid UUID.
- **`version`** (`bigint`, not null) is used for optimistic locking on the tables that can change (`attempt`, `review_session`).
  - The client always sends the version it last saw.
  - The server compares it **explicitly** with the stored version, and answers `409` if they differ. A plain load-modify-save would compare against the database's own version and could lose an update.
  - The API format is set in M1.2.
- **Timestamps are `timestamptz`, in UTC, and always set by the database.**
  - `created_at` has the default `now()`.
  - A shared trigger function, `set_updated_at()`, sets `updated_at` on every update, on the tables that have it.
  - The client never sends timestamps.
  - Because `now()` is the transaction time, "newest" queries also sort by `id` to break ties.
  - **Each table has only the timestamps it uses:**
    - changeable tables have `created_at` and `updated_at`;
    - write-once tables (`app_user` for now, `attempt_summary`, `review_message`) have only `created_at`;
    - `review_session.ended_at` is the only event timestamp kept, because it is the review's duration.
- **Hard deletes, not soft deletes** ([ADR 0009](adr/0009-sync-ready-data.md), amended).
  - Deleting an attempt removes the row. The database removes its summary, review sessions and messages by `ON DELETE CASCADE`.
  - **Why this respects the module boundaries ([ADR 0013](adr/0013-backend-structure.md)):** each cascade is declared in the owning module's own migration, on its own foreign key. The `exercise` code never touches `review` tables.
  - There's no undo. The client asks for confirmation before deleting.
  - **Why soft deletes were dropped:** they existed so that other devices could learn about deletions while syncing. With thin clients and no offline sync they bring no benefit, and they cost a filter in every query plus partial unique indexes.
- **Every query on user data applies the current user.** Each module's data-access layer does this, never each caller.
- **The ADR 0009 exception for `user_id`:**
  - Child rows have no `user_id` of their own: `attempt_summary` (child of `attempt`) and `review_message` (child of `review_session`). They take their owner from the parent.
  - `review_session` keeps `user_id`, secured by the composite FK.
- **Status-like columns are `text` with `CHECK` constraints,** not PostgreSQL enum types. Adding a value is then a simple migration.
- **Naming:** `snake_case` tables and columns, with singular table names. Foreign key columns are named `<table>_id`.

### 1.7 Ownership and boundaries
| Module ([ADR 0013](adr/0013-backend-structure.md)) | Tables | Foreign keys out |
|---|---|---|
| `identity` | `app_user` | none |
| `exercise` | `attempt`, `attempt_summary` | → `app_user` |
| `review` | `review_session`, `review_message` | → `attempt` (composite, with `user_id`) |

- **Foreign keys follow the allowed module dependencies only** (`review` → `exercise` → `identity`).
- **`attempt_summary.review_session_id` therefore has no foreign key.**
  - An FK there would make `exercise` depend on `review` at the database level.
  - The `review` module creates AI summaries through the `exercise` module's public API.
  - Integrity comes from the unique `attempt_id` and from that single API call.
- **A module only reads and writes its own tables.** Other modules go through its public Java API, never through SQL on its tables. Cascading deletes are the one database-level effect, declared by the owning module (1.6).

### 1.8 Indexes
| Index | Unique | Purpose |
|---|---|---|
| `attempt (user_id, updated_at desc)` | | "My attempts", most recent first |
| `attempt (user_id, task_id)` | | "My attempts at this task" |
| `attempt (id, user_id)` | yes | The target of the composite FK |
| `attempt_summary (attempt_id)` | yes | One summary per attempt; makes finishing a review safe to retry |
| `review_session (attempt_id, user_id)` | | The FK and its cascade |
| `review_session (attempt_id) where status = 'active'` | yes | One active session per attempt |
| `review_message (session_id, seq)` | yes | The ordered transcript; also covers its FK |

There are no GIN indexes on `jsonb` columns: we never search inside the answers.

### 1.9 Migrations (Flyway, one history)
Each table is created in the milestone that first needs it.
- **`V1__identity_baseline.sql`** (M4.1): the `set_updated_at()` function and `app_user`. The development user is not in a migration (see 1.3).
- **`V2__exercise_attempts.sql`** (M5.1): `attempt`, `attempt_summary`.
- **`V3__review_sessions.sql`** (M7.1): `review_session`, `review_message`.

**Naming rule:** `V<n>__<module>_<description>.sql`. Migrations only move forward; a mistake is fixed by a new migration, never by editing an applied one.

### 1.10 Persistence with Spring Data JDBC ([ADR 0016](adr/0016-persistence-and-answer-storage.md))
These details were checked in the Spring Data JDBC docs unless marked "verify".
- **Aggregates:** `attempt`, `attempt_summary`, `review_session`, `review_message` and `app_user` are **each their own aggregate**. Spring Data JDBC deletes and re-inserts an aggregate's child rows whenever the root is saved, so write-once rows must never be child collections.
- **`version` is a primitive `long`:** 0 means new, and the first stored version is 1. That keeps 0 out of the API.
- **Server-set columns:** `created_at` and `updated_at` are marked `@ReadOnlyProperty`, so the database default and the trigger apply. The row is read again after a write, before it is returned.
- **`jsonb` columns** use small custom read and write converters (verify the exact setup).
- **Special SQL** uses `JdbcClient`:
  - posting a turn (the lock and `seq`);
  - the insert with `on conflict`, for retries;
  - list queries that select only the columns a list needs, so `work` is never loaded.

### 1.11 Owner decisions
| # | Question | Decision |
|---|---|---|
| 1 | Persistence library | **Spring Data JDBC**, with `JdbcClient` for special SQL ([ADR 0016](adr/0016-persistence-and-answer-storage.md)) |
| 2 | How answers are stored | **`jsonb` documents per attempt** ([ADR 0016](adr/0016-persistence-and-answer-storage.md)) |
| 3 | Twist | **The original answers lock; the twist is a separate set of changes** |
| 4 | Reviewing a completed attempt again | **Not in the MVP.** To try again, the user starts a new attempt |
| 5 | Hidden constraints | **None.** Every constraint is written openly in the task |
| 6 | Old content versions | **Summaries store their display data, and published content IDs never change** |
| 7 | Account fields (`email`, …) | **Discussed in the authentication phase (M9)** |
| 8 | Slimmer tables | **One `work` document instead of three answer columns; derived columns removed; hard deletes instead of soft deletes ([ADR 0009](adr/0009-sync-ready-data.md) amended); minimal `app_user`** |
| 9 | Review session `failed` status | **Kept, with `failure_reason`**, so the user can see later which reviews failed and why. Sessions and their messages are never deleted except with their attempt, so every past discussion, failed ones included, stays readable |
| 10 | Decomposition at Levels 1–2 | **Asked as multiple-choice questions** (no editable tree); Level 3 keeps the free tree |

### 1.12 Follow-ups for other M1 parts
- **M1.2 (API):**
  - the format for `version` (`If-Match` header or a body field);
  - `expectedSeq` on posted turns;
  - returning the new `version` after server-side changes;
  - the 512 KB limit on the `work` document;
  - deleting an attempt (with confirmation in the client).
- **M1.3 (review flow):** what happens when an app update removes the prompt-template version that an active session recorded.
- **M1.4 (content):**
  - published IDs are stable;
  - the content hash includes the codebase snapshot;
  - Level 1 questions carry a `rubricAreaId` and points, so Level 1 can be scored per rubric area without AI;
  - twists can have their own questions.
- **Verify:**
  - UUIDv7 in `kotlin.uuid` and on the JVM;
  - the `jsonb` converter setup in Spring Data JDBC;
  - Spring Modulith's transaction behaviour, in case events are used later.
