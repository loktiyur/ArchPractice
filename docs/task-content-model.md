# Task content model

Tasks are stored as versioned content files, so new tasks can be added without code changes. They are packaged into the backend and validated at startup and in CI ([ADR 0008](adr/0008-storage.md)). Each file carries a `schemaVersion`.

**The exact format** (YAML + JSON Schema, folder layout, field list, visibility, stable IDs, content hash, codebase snapshots, validation rules) is in [architecture/04-content-format.md](architecture/04-content-format.md) and [ADR 0018](adr/0018-content-format.md) (Proposed). This page is the short overview; where they differ, the format doc wins.

## Fields of a task
- `id`, `title`, `type` (A: greenfield / B: existing project), the supported difficulty `levels` (each with a time estimate), topic tags, and the `source` (origins, licence, adaptation note)
- **briefing**: concepts and links
- **request**: text and format (customer email / ticket / tech spec; a change request is a ticket)
- **technical constraints**: stack, budget, team, deployment, compliance, downtime
- **No hidden constraints:** every constraint is written openly in the task (owner decision, 2026-12-21)
- **Type B only**: a reference to the sample codebase snapshot, plus the expected affected files and modules
- **multiple-choice questions** (for Levels 1 and 2), each with options (every option has an explanation), a rubric area and points
- **rubric**: areas, each with a weight and task-specific criteria. The areas come from a shared catalog (proposed):
  - all tasks: requirements coverage, decomposition quality, scalability, reliability, simplicity, cost, technical constraints followed, quality of reasoning
  - Type B also: impact analysis, backward compatibility, migration safety, testing and rollout
- **reference solutions** (1–3), each with the expected decomposition and its trade-offs
- **twist** (optional), with its own questions

## Sample codebases
Sample codebases live in `/content/codebases/<id>/` (a manifest plus a plain folder of files; every committed file is shown), so several Type B tasks can reuse one codebase.

CI validates content: every file must match its schema, and cross-references must hold (e.g. every referenced sample codebase and expected file exists). See [ci-cd.md](ci-cd.md) and the format doc.
