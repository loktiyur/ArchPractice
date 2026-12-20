# Task content model

Tasks are stored as versioned content files (YAML + JSON Schema is the lean), so new tasks can be added without code changes. They are packaged into the backend and validated at startup and in CI ([ADR 0008](adr/0008-storage.md)). Each file carries a `schemaVersion`. The exact format and schema are decided in the architecture step and recorded as an ADR in [adr/](adr/).

## Fields of a task
- `id`, `title`, `type` (A: greenfield / B: existing project), `difficulty`, topic tags
- **briefing**: concepts and links
- **request**: text and format (customer email / ticket / change request / tech spec)
- **technical constraints**: stack, budget, team, deployment, compliance, downtime
- **hidden constraints** (optional feature): revealed only if the user asks the right clarifying questions
- **Type B only**: a reference to the sample codebase snapshot, plus the expected affected files and modules
- **expected decomposition**: the reference subtasks
- **multiple-choice questions**, with options and explanations (for Levels 1 and 2)
- **rubric**: areas, each with criteria and weights:
  - all tasks: requirements coverage, decomposition quality, scalability, reliability, simplicity, cost, technical constraints followed, quality of reasoning
  - Type B also: impact analysis, backward compatibility, migration safety, testing and rollout
- **reference solutions** (1–3), with their trade-offs
- **twists** (optional)

## Sample codebases
Sample codebases live in a separate content folder (e.g. `/content/codebases/<name>/`), so several Type B tasks can reuse one codebase.

CI validates content: every task file must match the schema, and every referenced sample codebase must exist. See [ci-cd.md](ci-cd.md).
