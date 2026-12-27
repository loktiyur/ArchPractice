# 4. Content format

Roadmap part M1.4 ([#7](https://github.com/loktiyur/ArchPractice/issues/7)). Decision record: [ADR 0018](../adr/0018-content-format.md) (Proposed). It builds on [ADR 0008](../adr/0008-storage.md) (content is files packaged into the backend) and the data model in [architecture.md §1](../architecture.md#1-data-model).

**Status:** agreed. The owner's decisions are in [4.13](#413-owner-decisions). Items marked **verify** are facts to check when implementing.

**Not covered here:** prompt templates and their location (M1.3), the grading formula (M5.3), the final `work` document schemas (M5–M7), the API DTOs (M1.2).

---

## 4.1 Format in one paragraph
- **Authoring format: YAML.** Long Markdown text stays readable as block scalars (`|`), comments are allowed, and diffs are small.
- **Validation: JSON Schema, draft 2020-12**, one schema per file kind. `additionalProperties: false` everywhere, so a misspelled field is an error, not a silently ignored key.
- **Enum values are lowercase `snake_case`**, the same in YAML and in the API (e.g. `type: a`, `format: customer_email`). IDs are kebab-case (4.8).
- **Plus cross-reference rules** that a schema can't express ([4.10](#410-validation-rules-beyond-the-schema)).
- **One validator, two places:** the backend's `content` module validates everything **at startup** and refuses to start on any error. **CI runs the same code** (as a backend test in `check`), so a broken file never reaches `main`.
- **Libraries** (approved by the owner):

  | Need | Recommendation | Checked |
  |---|---|---|
  | YAML parser | `jackson-dataformat-yaml`, in the Jackson line that our Spring Boot version uses (Jackson 2 or 3; set in M1.6) | Jackson 3 uses `YAMLMapper` (context7). Whether it uses SnakeYAML or snakeyaml-engine, and duplicate-key detection for YAML: **verify** |
  | Schema validator | `com.networknt:json-schema-validator`: line **2.x** for Jackson 2 / Java 8+, line **3.x** for Jackson 3 / Java 17+ | Supports drafts 4 to 2020-12 and YAML input (context7, README) |

  - Note: since draft 2019-09, `format` (e.g. `uri`) only annotates by default. Either enable format assertions in the validator or use `pattern` (context7).
  - Alternatives considered: other Java validators (everit, java-json-tools) support older drafts only (**verify**).

## 4.2 Folder layout
```
content/
  schemas/                      JSON Schemas, one per file kind
    task.schema.json
    codebase.schema.json
    rubric-areas.schema.json
  rubric-areas.yaml             shared rubric-area catalog (4.6)
  tasks/
    clinic-booking.yaml         one file per task; file name = task id
    eshop-discount-codes.yaml
  codebases/
    java-eshop/                 folder name = codebase id
      codebase.yaml             manifest (4.9)
      files/                    the snapshot, exactly as the viewer shows it
        build.gradle
        src/main/java/…
```
- **One YAML file per task**: the hash input is obvious, and a task is reviewed in one diff. The alternative, a folder per task with long Markdown in `.md` files, is easy to add later if files get too long.
- **Schemas live with the content**, because both the startup validator and the CI test read them from the same place.
- **Prompt templates are not here.** Where they live is decided in M1.3.
- **Everything under `content/` is packaged into the backend artifact**, never into the client ([ADR 0008](../adr/0008-storage.md)).

## 4.3 `schemaVersion`
- **Every YAML file starts with `schemaVersion`** (an integer, starting at `1`), one counter per file kind (task, codebase manifest, rubric catalog).
- **The backend accepts exactly one version per kind.** Content and code ship in the same artifact, so a format change migrates all files in the same PR; no multi-version reader is needed.
- **Why have it at all:** a file in an old format fails with one clear message ("task schemaVersion 1, expected 2") instead of many schema errors, and a format change is explicit in review.
- **Bump it only for breaking changes** (a field renamed, removed, or made required). Adding an optional field doesn't bump it.
- **It isn't stored in the database.** The content hash identifies the exact content version ([§1.3](../architecture.md#attempt-module-exercise)).

## 4.4 The task file
Fields are grouped by purpose. **Vis.** is the visibility class from [4.7](#47-visible-and-hidden-fields): **P** public, **S** shown at its step, **H** hidden (for grading and the AI reviewer only), **R** revealed in the summary.

### Metadata
| Field | Vis. | Why it exists |
|---|---|---|
| `schemaVersion` | – | 4.3 |
| `id` | P | Stable slug, referenced by `attempt.task_id`. Kebab-case, equals the file name |
| `title` | P | Task list |
| `type` | P | `a` (greenfield) or `b` (change in an existing project). Filter, and selects Type B rules |
| `levels` | P | The supported difficulty levels, each `{level, minutes, guidance?}`. Doubles as the **difficulty filter** and the **time estimate** per level (Level 3 takes much longer than Level 1). `guidance` is Level 3 only: a short Markdown note on what the answer should cover, without hints at the solution |
| `topics` | P | Kebab-case tags for the topic filter. Free tags for the MVP; a controlled list can come later if typos appear |
| `source` | P | `{kind, origins[], note}`. `kind`: `original`, `adapted` or `generated`. `origins`: `{title, url, licence}` for each source used. `note`: what was changed. **Public**, because licences such as CC BY require visible attribution |
| `retired` | – | Optional, default `false`. A retired task is kept: `GET /tasks` hides it, `GET /tasks/{id}` still serves it for existing attempts, and `POST /attempts` rejects it with `unknown-task` (4.8) |

### What the user reads
| Field | Vis. | Why it exists |
|---|---|---|
| `briefing` | P | Optional. `concepts`: 3–5 items of `{title, text, links}`, with 1–2 `{title, url}` links each. Must not give away the solution |
| `request` | P | `{format, body}`. `format`: `customer_email`, `ticket` or `tech_spec` (a change request is a `ticket`). `body`: Markdown, including any sender or subject line |
| `constraints` | P | A list of Markdown strings. **Every constraint is visible; there are no hidden constraints** (owner decision). Kept as a list, apart from the body, so the UI can show them as a checklist and the reviewer prompt can quote them exactly |
| `codebase` | P | Type B only: the `id` of a snapshot under `content/codebases/` (4.9); `codebaseId` in the API |

### Questions (Levels 1 and 2)
A task that supports Level 1 or 2 has `questions`. **Level 2 uses the same questions as Level 1**; the user also writes a justification (1–3 sentences, with a generic prompt in the UI), and the AI evaluates it.

| Field | Vis. | Why it exists |
|---|---|---|
| `id` | P | Stable, unique within the task (twist questions included). Referenced by `work` and `question_results` |
| `step` | P | `decomposition` or `solution`: the exercise step that shows it. Twist questions sit inside the twist instead |
| `text` | P | Markdown |
| `select` | P | `one` (radio buttons) or `many` (checkboxes) |
| `rubricAreaId` | H | The rubric area this question scores, so Level 1 is scored per area without AI ([§1.12](../architecture.md#112-follow-ups-for-other-m1-parts)) |
| `points` | H | The maximum points. The formula for `select: many` is set in M5.3 |
| `options[].id` | P | Stable, unique within the question |
| `options[].text` | P | Markdown (inline code is common in options) |
| `options[].correct` | R | Boolean. Shown in the summary |
| `options[].explanation` | R | Required on **every** option: why it does or doesn't fit **this** case. The summary stores each question's options with their correctness and explanation, so old results still display after content changes ([§1.3](../architecture.md#attempt_summary-module-exercise)) |
| `retired` | – | Optional, on questions only, not options (4.8) |

- **Decomposition at Levels 1 and 2 is asked through questions** with `step: decomposition` (e.g. "Which subtasks belong in the first release?"), so one grading rule covers everything (owner decision, 4.13 item 3; it changed the [§1.4](../architecture.md#14-the-work-document) sketch).
- **This means Levels 1 and 2 have no editable decomposition tree** (confirmed by the owner; step 3 of the [product spec](../product-spec.md#exercise-flow) is updated). The tree stays at Level 3.

### Twist
| Field | Vis. | Why it exists |
|---|---|---|
| `twist` | – | Optional, **at most one per task**. An object, so it has a stable `id` for `work.twist.twistId` |
| `twist.id`, `twist.title` | S | |
| `twist.text` | S | Markdown. Shown only when the attempt reaches the twist step, so it stays a surprise (hidden in the UI only, like everything else) |
| `twist.questions` | S / H / R | Same shape as `questions`, without `step`. Required if the task supports Level 1 or 2 |
| `twist.referenceChanges` | H | Markdown: how a good plan adapts. For the reviewer |

### Grading and review inputs (hidden)
| Field | Vis. | Why it exists |
|---|---|---|
| `rubric` | H | A list of `{areaId, weight, criteria}`. `areaId` comes from the shared catalog (4.6). `weight`: an integer; the weights of a task add up to 100. `criteria`: Markdown bullets saying what "good" means **for this task** |
| `referenceSolutions` | H | 1–3 items of `{title, decomposition, solution, tradeOffs}`, all Markdown; no IDs, because nothing refers to them. `decomposition` is the expected subtask tree (the content model's "expected decomposition"), kept separate so authors don't forget it |
| `expectedImpact` | H | Type B only: `{files, modules}`. `files`: paths relative to the snapshot's `files/`. `modules`: module IDs from the codebase manifest |

## 4.5 Markdown fields
- **Dialect:** CommonMark plus GitHub-style tables and fenced code blocks. The client's renderer is chosen in M1.5; if it lacks tables, tables are dropped from this list.
- **Not allowed:** raw HTML, images (content has no asset pipeline in the MVP), relative links. Links must be absolute `https://`.
- **Markdown:** every field described as Markdown above, plus `criteria` items and `constraints`.
- **Plain text:** IDs, titles, enum values, `url`, `licence`.

## 4.6 Rubric areas: a shared catalog
**Decision:** one file, `content/rubric-areas.yaml`, defines each area once; tasks pick areas and set weights and task-specific criteria.

```yaml
schemaVersion: 1
areas:
  - id: requirements-coverage
    title: Requirements coverage
    description: Every stated need is addressed; nothing important is missing.
    appliesTo: [a, b]
    resources:                  # optional: curated study links for review summaries
      - title: User story mapping
        url: https://example.com/story-mapping
  - id: migration-safety
    title: Migration safety
    description: Existing data and running users are safe during the change.
    appliesTo: [b]
  # …decomposition-quality, scalability, reliability, simplicity, cost,
  #   constraints-followed, reasoning-quality, impact-analysis,
  #   backward-compatibility, testing-and-rollout
```
- **Why a catalog:** the content model already lists a fixed set of areas for all tasks, plus four for Type B. One definition keeps IDs and titles identical across tasks, which the later skill map needs (scores are compared per area across tasks).
- **Alternative:** areas defined inline in each task (`{id, title, weight, criteria}`). No extra file, but titles drift and the same area gets different IDs.
- **`resources`** (optional): curated study links, each `{title, url}`. With the task's briefing links, they are the only links a review summary may give ([§3.7](03-review-flow.md#37-the-summary)).
- **Area IDs are published IDs** (4.8). The summary stores the area title, so old results still display after a title change.

## 4.7 Visible and hidden fields
"Hidden" means **hidden in the UI only**. The repository is public and Claude Code prompts pass through the client, so nothing here is secret ([ADR 0001](../adr/0001-ai-reviewer-engines.md)).

| Class | Fields | Served by the API |
|---|---|---|
| **P** public | metadata, `briefing`, `request`, `constraints`, `codebase`, question and option `id`/`text`/`select` | Task list (metadata only) and task detail |
| **S** at its step | `twist` (`id`, `title`, `text`, its questions' public fields) | When the attempt reaches the twist step (exercise API, M5.6) |
| **R** revealed in the summary | `options[].correct`, `options[].explanation` | Only inside the attempt's summary (stored with each question's options in `question_results`) |
| **H** hidden | `rubric`, `referenceSolutions`, `expectedImpact`, `rubricAreaId`, `points`, `twist.referenceChanges` | Never to the UI. Used by Level 1 grading and the review prompt bundle |

- **The public view is an allowlist.** The `content` module copies the allowed fields into separate public view types; it never strips fields from the full model. A field added to the schema later is therefore hidden until someone adds it to the public view on purpose.
- **A test guards it:** for every task, the serialized public view must not contain any H or R value (e.g. no option's `explanation` text appears in it).
- **The sample codebase is fully public** (file tree and contents, through the codebase API). Only `expectedImpact` points into it secretly.

## 4.8 Stable published IDs
- **Published** means merged to `main` (staging builds are made from every merge, and the owner uses them).
- **Scopes and format:** all IDs are kebab-case (`^[a-z0-9]+(-[a-z0-9]+)*$`).

  | ID | Unique within |
  |---|---|
  | task `id` | all tasks |
  | question `id` (twist questions included) | its task |
  | option `id` | its question |
  | twist `id` | its task |
  | rubric area `id` | the catalog |
  | codebase `id`, module `id` | all codebases / its codebase |

- **The rule:** a published ID is **never reused for something else and never deleted.** In-progress attempts refer to question, option and twist IDs in their `work` document, and summaries refer to area and question IDs.
- **To stop using a task or a question, mark it `retired: true`** (owner decision). It stays in the file, isn't offered to new attempts, and existing attempts still resolve their IDs. Options and twists can't be retired; a wrong option is fixed by editing its text, and a twist is replaced by a new one with a new `id`.
  - **Retired task:** `GET /tasks` hides it; `GET /tasks/{id}` still serves it, for existing attempts; `POST /attempts` rejects it with `unknown-task`.
  - **Retired question:** not shown in new attempts. How grading treats it in an in-progress attempt is set in M5.3.
- **Enforcement: one CI test.** It reads the content as it is on `origin/main` (`git show`), extracts every published ID, and fails if any of them is missing from the PR's content, unless it is marked `retired`. No ID list is kept in the repository. The details (fetching `origin/main` in the CI checkout) are part of M4.2.

## 4.9 Codebase snapshots
A snapshot is **a plain folder of files plus a small manifest**. No archive, no git history: the viewer shows exactly what is in `files/`.

```yaml
# content/codebases/java-eshop/codebase.yaml
schemaVersion: 1
id: java-eshop                    # equals the folder name
title: Small Java/Spring e-shop
stack: [java, spring-boot, postgresql]
description: |
  A shop backend from a small team: catalog, cart, checkout and orders.
  Some tests are missing and naming is inconsistent, as in real projects.
modules:
  - id: checkout
    title: Checkout
    paths: ["src/main/java/shop/checkout/**"]
  - id: orders
    title: Orders
    paths: ["src/main/java/shop/orders/**", "src/main/resources/db/migration/**"]
```

| Field | Why it exists |
|---|---|
| `id` | Referenced by `task.codebase` (`codebaseId` in the API); a published ID |
| `title`, `stack`, `description` | Shown in the viewer and the task detail; `stack` can also be a list filter |
| `modules` | Named areas of the code (`{id, title, paths}`). They give the user a pick list for "affected modules", so answers can be compared with `expectedImpact.modules` and used in Level 1 options |

- **Every file in `files/` is served.** There is no ignore list: files that shouldn't be shown (lockfiles, wrapper JARs, binaries) are simply not committed.
- **Limits are global validator rules, not manifest fields:** every file is UTF-8 text, at most **100 KB**; a snapshot has at most **100 files and 512 KB** in total. Over-limit files are trimmed or left out, never silently skipped. (Numbers are a proposal: they keep the viewer fast and match "a few dozen files" in the product spec.)
- **The review prompt bundle sends only selected files**, not the whole snapshot; the selection is defined in M1.3.
- **No symlinks**, and paths use `/`.
- **Syntax highlighting** follows the file extension; the manifest has no language field.
- **Reuse:** several tasks reference the same `codebase` id. Each task has its own `expectedImpact`, `questions` and references, so one snapshot can serve a feature task, a migration task and a bug-fix task. A change to the snapshot changes the content hash of every task that uses it, which is correct: the user would see different code.

## 4.10 Validation rules beyond the schema
The validator applies these after the schema check, and reports all errors at once, with file and path.

| # | Rule |
|---|---|
| 1 | Task file name = `id`; codebase folder name = codebase `id` |
| 2 | IDs are unique in their scope (4.8). (That every published ID still exists is the separate CI test in 4.8.) |
| 3 | `type: b` ⇔ `codebase` and `expectedImpact` are present; the codebase exists |
| 4 | Every `expectedImpact.files` path exists in the snapshot; every `expectedImpact.modules` ID exists in the manifest |
| 5 | Every module `paths` glob matches at least one served file |
| 6 | Every `rubric[].areaId` exists in the catalog, appears once per task, and its `appliesTo` includes the task's type. Weights add up to 100 |
| 7 | Every question's `rubricAreaId` is in **this task's** rubric |
| 8 | `select: one` has exactly one correct option; `select: many` has at least one correct and one wrong. Every question has 3–6 options, every option has an `explanation`, and `points` ≥ 1 |
| 9 | Level 1 or 2 supported ⇒ at least one non-retired question for each `step`, and the twist (if any) has questions. Questions present ⇒ Level 1 or 2 supported |
| 10 | `guidance` only on Level 3; each level appears at most once |
| 11 | 1–3 reference solutions; briefing has 3–5 concepts with 1–2 links each |
| 12 | Links are absolute `https://`; Markdown fields contain no raw HTML (a simple check) |
| 13 | Snapshot files: UTF-8 text, within the limits in 4.9, no symlinks |
| 14 | YAML: no duplicate keys, anchors, aliases, custom tags or multiple documents per file |
| 15 | Every enum value is lowercase `snake_case` (enforced by the schema's `enum` lists) |
| 16 | The files in `expectedImpact.files` add up to at most 60 KB, so the review context always fits ([§3.5](03-review-flow.md#35-what-goes-into-context-and-turn)) |
| 17 | Every `resources[].url` in `rubric-areas.yaml` is an absolute `https://` URL, and no URL appears twice ([§3.7](03-review-flow.md#37-the-summary)) |

- Rule 14 keeps files plain and predictable (duplicate-key detection in the YAML parser: **verify**).
- The checked-in content must also satisfy the MVP goals (6 tasks, 3 per type, 2 codebases in different stacks, 2 with tech-spec constraints). That is a review checklist item for M8.2, not a validator rule.

## 4.11 Content hash
Recorded as `task_content_hash` on attempts, summaries and review sessions ([§1.3](../architecture.md#13-tables)).

- **Input:** every file the task depends on:
  1. the task file;
  2. `content/rubric-areas.yaml` (if the catalog is accepted);
  3. Type B: the codebase manifest and every file in its `files/`.
- **Algorithm:**
  1. Take each input's path relative to `content/`, with `/` separators.
  2. Sort the paths by their UTF-8 bytes.
  3. For each file, write one line: `<path>\0<lowercase hex SHA-256 of the file bytes>\n`.
  4. Hash all the lines with SHA-256.
- **Format:** `sha256:<64 hex chars>`. The prefix allows a change of algorithm later without ambiguity.
- **Raw bytes, not parsed YAML:** simple and deterministic. A comment or whitespace edit also changes the hash, which is acceptable: it only marks a new content version.
- **Line endings:** files are hashed as stored. A `.gitattributes` rule, `* text=auto eol=lf`, keeps the bytes identical on every OS (added in M4.2).
- **Where it's computed:** once, at backend startup, from the files the `content` module has just loaded. Nothing is precomputed at build time. (Listing resource folders inside a JAR is awkward; how the loader finds the files is part of M4.3, **verify**.)
- **When content changes during an attempt:** the backend only has the current content. The attempt keeps going against it (stable IDs make the answers map), and the summary records the hash actually used ([§1.3](../architecture.md#attempt_summary-module-exercise)).

## 4.12 Examples

### Type A task (shortened)
```yaml
schemaVersion: 1
id: clinic-booking
title: Online appointment booking for a clinic network
type: a
levels:
  - { level: 1, minutes: 25 }
  - { level: 2, minutes: 40 }
  - level: 3
    minutes: 60
    guidance: Write 3–6 decision records for the decisions that matter most here.
topics: [booking, concurrency, notifications]
source:
  kind: adapted
  origins:
    - title: "System design practice: appointment booking"   # placeholder
      url: https://example.com/booking-exercise
      licence: CC BY 4.0
  note: New scenario, constraints, questions and rubric; only the idea is reused.

briefing:
  concepts:
    - title: Preventing double booking
      text: Two requests can read the same free slot before either writes. …
      links:
        - title: "PostgreSQL docs: explicit locking"
          url: https://www.postgresql.org/docs/current/explicit-locking.html
    # …2–4 more concepts

request:
  format: customer_email
  body: |
    **From:** Dr. Novak, Medica Clinics
    **Subject:** Online booking?

    Hi, our receptionists spend half the day on the phone. Patients should
    book, move and cancel appointments online, and get a reminder …

constraints:
  - Two developers who know Python; the backend must be Python.
  - Hosting budget under €100 per month.

questions:
  - id: q-first-release
    step: decomposition
    select: many
    text: Which subtasks belong in the first release?
    rubricAreaId: decomposition-quality
    points: 3
    options:
      - id: slots
        text: Doctor schedules and free slots
        correct: true
        explanation: Nothing can be booked without it.
      - id: booking
        text: Book, move and cancel an appointment
        correct: true
        explanation: This is the request itself.
      - id: microservices
        text: Separate booking, patient and notification services
        correct: false
        explanation: Two developers and €100/month; one deployable is enough.
  - id: q-double-booking
    step: solution
    select: one
    text: How do you stop two patients from booking the same slot?
    rubricAreaId: reliability
    points: 2
    options:
      - id: unique-constraint
        text: A unique constraint on `(doctor_id, slot_start)`
        correct: true
        explanation: The database rejects the second insert; simple and safe.
      - id: check-then-insert
        text: Check the slot is free in code, then insert
        correct: false
        explanation: Both requests can pass the check before either inserts.
      - id: distributed-lock
        text: A Redis lock around each booking
        correct: false
        explanation: Works, but adds a component the constraint makes unnecessary.

twist:
  id: twist-sms-outage
  title: The SMS provider is down for a day
  text: Reminders were not sent yesterday, and 30% of patients missed their visit. …
  questions:
    - id: tq-reminder-retry
      select: one
      text: What do you change first?
      rubricAreaId: reliability
      points: 2
      options: [ … ]
  referenceChanges: |
    Store reminders in an outbox table and retry with backoff; add email as a fallback. …

rubric:
  - areaId: requirements-coverage
    weight: 20
    criteria: [Covers moving and cancelling, not only booking., Reminders are planned.]
  - { areaId: decomposition-quality, weight: 20, criteria: [ … ] }
  - { areaId: reliability,           weight: 20, criteria: [Prevents double booking in the database.] }
  - { areaId: simplicity,            weight: 20, criteria: [One service; no message broker needed.] }
  - { areaId: cost,                  weight: 10, criteria: [ … ] }
  - { areaId: constraints-followed,  weight: 10, criteria: [Python backend.] }

referenceSolutions:
  - title: One Python service with PostgreSQL
    decomposition: |
      - Schedules and slots
      - Booking, moving, cancelling
      - Reminders (scheduled job + SMS provider)
    solution: |
      FastAPI app, PostgreSQL with a unique constraint on the slot, a cron job for reminders. …
    tradeOffs: |
      Simple and cheap; one instance is a single point of failure, acceptable for clinics' hours. …
```

### Type B fragment
```yaml
id: eshop-discount-codes
type: b
codebase: java-eshop
request:
  format: ticket
  body: |
    **SHOP-142:** As a marketer, I want to create discount codes that customers enter at checkout. …
questions:
  - id: q-affected-files
    step: solution
    select: many
    text: Which files must change?
    rubricAreaId: impact-analysis
    points: 3
    options:
      - { id: checkout-service, text: "`CheckoutService.java`", correct: true,  explanation: … }
      - { id: order-entity,     text: "`Order.java`",           correct: true,  explanation: … }
      - { id: product-search,   text: "`ProductSearch.java`",   correct: false, explanation: … }
expectedImpact:
  files:
    - src/main/java/shop/checkout/CheckoutService.java
    - src/main/java/shop/orders/Order.java
  modules: [checkout, orders]
```
- **New files:** `expectedImpact.files` lists only **existing** files (rule 4). Files a good solution adds, such as a new migration, are described in the reference solutions.

## 4.13 Owner decisions
All recommendations were accepted by the owner on 2026-12-27.

| # | Question | Options | Decision |
|---|---|---|---|
| 1 | Rubric areas | (a) shared catalog `rubric-areas.yaml`; (b) inline per task | (a): same IDs and titles across tasks, needed by the later skill map |
| 2 | Task file shape | (a) one YAML file per task; (b) a folder per task with long text in `.md` files | (a): one diff per task, obvious hash input; (b) can be added later |
| 3 | Level 1/2 decomposition | (a) questions with `step: decomposition`; (b) options attached to tree nodes, as in the [§1.4](../architecture.md#14-the-work-document) sketch | (a): one grading rule. It means **no editable tree at Levels 1–2** (confirmed by the owner). Then `work.decomposition` nodes need no `selectedOptionIds`; answers go in one `answers` list keyed by `questionId` (M5 updates §1.4) |
| 4 | Twists per task | (a) at most one; (b) a list, one picked per attempt | (a) for the MVP. The `id` already allows replacing it later |
| 5 | Removing content | (a) `retired: true` on tasks and questions; (b) never remove anything | (a): old attempts keep resolving, new ones don't see it |
| 6 | New dependencies | `jackson-dataformat-yaml` + `networknt json-schema-validator` (4.1) | Approve both; their major line follows M1.6 |
| 7 | Snapshot limits | (a) global limits (100 KB per file, 100 files, 512 KB per snapshot); (b) a per-codebase `maxFileSize` | (a) until a codebase needs more |
