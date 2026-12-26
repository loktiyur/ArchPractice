# 0018: Content format: YAML validated by JSON Schema, one file per task, hashed snapshots

- **Status**: Proposed
- **Date**: 2026-12-26

## Context
Task content is versioned files in the repository, packaged into the backend and validated at startup and in CI ([ADR 0008](0008-storage.md)). New tasks must need no code changes.

The format has to:
- hold long prose (task text, briefing, reference solutions) that the owner writes and reviews in pull requests;
- separate fields the UI may show from fields only grading and the AI reviewer use. "Hidden" means hidden in the UI only: the repository is public ([ADR 0001](0001-ai-reviewer-engines.md));
- keep IDs stable, because attempts and summaries refer to them ([architecture.md §1.1](../architecture.md#11-what-lives-where));
- give each task version a hash that also covers its sample codebase (`task_content_hash`, [§1.3](../architecture.md#13-tables)).

The details are in [architecture/04-content-format.md](../architecture/04-content-format.md).

## Options
**File format:**
1. **YAML + JSON Schema:** readable multi-line Markdown, comments, standard validation tooling. YAML has pitfalls (implicit types, anchors), handled by schema types and a few extra rules.
2. **JSON + JSON Schema:** no YAML pitfalls, but long Markdown in escaped strings is painful to write and review.
3. **Markdown files with YAML front matter:** pleasant for prose, but questions, options and rubrics are structured data that would end up in front matter anyway, and there is no standard way to validate the body.
4. **Java or Kotlin code (a DSL):** type-checked, but every new task becomes a code change.

**Layout:** one YAML file per task, or a folder per task with long text in `.md` files.

**Hash:** over the raw file bytes, or over a canonical form of the parsed data (e.g. RFC 8785 JSON).

## Decision
- **YAML for authoring, JSON Schema draft 2020-12 for validation**, one schema per file kind (task, codebase manifest, rubric catalog), with `additionalProperties: false`.
- **Extra cross-reference rules** in code (e.g. a question's rubric area exists in the task's rubric; Type B expected files exist in the snapshot).
- **One validator:** the backend's `content` module validates at startup and refuses to start on errors; CI runs the same code as a backend test.
- **Enum values are lowercase `snake_case`** in YAML and in the API (e.g. `type: a`, `format: customer_email`); IDs are kebab-case.
- **`schemaVersion`** in every file; the backend accepts exactly one version per file kind, because content and code ship together.
- **Layout:**
  - `content/tasks/<id>.yaml`, one file per task (pending owner decision);
  - `content/codebases/<id>/codebase.yaml` plus `files/` (a plain folder snapshot; every committed file is served, with no ignore list);
  - `content/rubric-areas.yaml`, a shared rubric-area catalog (pending owner decision);
  - `content/schemas/`.
- **Visibility classes:** public, shown at its step (the twist), revealed in the summary (correct options and explanations), hidden (rubric, reference solutions, expected impact, scoring fields). The API builds the public view from an **allowlist**, so new fields are hidden by default.
- **Stable IDs:** a published ID (merged to `main`) is never reused or deleted; tasks and questions that are no longer used are marked `retired: true` (pending owner decision). A retired task is hidden from `GET /tasks`, still served by `GET /tasks/{id}` for existing attempts, and rejected by `POST /attempts` with `unknown-task`. One CI test extracts the published IDs from `origin/main` and fails if any is missing from the PR, unless it is retired.
- **Content hash:** `sha256:` + SHA-256 over sorted lines of `<path>\0<sha256 of file bytes>`, covering the task file, the rubric catalog and, for Type B, the codebase manifest and every snapshot file. Raw bytes; LF line endings enforced by `.gitattributes` (`* text=auto eol=lf`). Computed once, at startup, from the loaded files.
- **Libraries** (pending owner approval as new dependencies): `jackson-dataformat-yaml` and `com.networknt:json-schema-validator` (2.x for Jackson 2, 3.x for Jackson 3; the line follows the Spring Boot version chosen in M1.6).

## Consequences
- Adding a task is adding a YAML file (and maybe a snapshot); CI catches schema errors, broken references and removed IDs.
- Long text stays readable in diffs. YAML pitfalls are contained by schema types and by rejecting duplicate keys, anchors, aliases and tags (duplicate-key detection in the parser: verify).
- Any edit to a task file, the rubric catalog or a used snapshot, even a comment, produces a new hash. That's harmless: the hash only labels the content version.
- A snapshot change affects every task that uses it; the validator re-checks each task's expected files.
- The backend keeps only the current content. An attempt started on older content continues on the current one; stable IDs make its answers map.
- Removing a question means retiring it, and options can't be removed at all, so task files can only grow. Acceptable at MVP size.
- Snapshots are small (at most 100 files and 512 KB; 100 KB per file), and the review prompt bundle sends only selected files (defined in M1.3).
- Prompt templates (M1.3), grading formulas (M5.3) and the `work` schemas (M5–M7) build on this format but are decided separately.
