# Product spec: task types, exercise flow, difficulty levels, AI reviewer

Read [CLAUDE.md](../CLAUDE.md) first for the project overview. The content model is in [task-content-model.md](task-content-model.md).

## Task types

### Type A: Greenfield design
The user designs a new system or feature from scratch, based on a request (e.g. "A clinic network wants online appointment booking").

### Type B: Change in an existing project
The user gets an existing (sample) project and plans how to implement a new feature or change in it. Examples:
- add a new feature (e.g. "Add discount codes to the existing e-shop checkout"),
- change existing behaviour (e.g. "Orders must now support multiple currencies"),
- refactoring (e.g. "Extract the notification logic from the monolith into a separate module"),
- a performance or scalability fix (e.g. "The product search endpoint is too slow at 10× traffic"),
- a migration (e.g. "Move from SQLite to PostgreSQL" or "Upgrade a major framework version"),
- a bug fix with design impact (e.g. "Duplicate payments happen when users double-click").

For Type B, the user must:
1. Explore the existing codebase in a read-only code viewer (file tree and file contents).
2. Identify the affected modules, files and data structures.
3. Break the change down into subtasks.
4. Propose the implementation approach: what changes where, new components, data/database migrations, API changes, backward compatibility, testing strategy, rollout plan (e.g. a feature flag) and risks.

The sample projects are small but realistic codebases (a few dozen files). They use different stacks (e.g. Java/Spring, Python/FastAPI, TypeScript/Node) and have realistic imperfections, such as some technical debt, missing tests and inconsistent naming. They are stored as part of the task content.

## Exercise flow
1. **Briefing** (optional, skippable): a short intro to 3–5 key concepts needed for the task. Each concept has 1–2 links to reliable external sources, such as official docs or well-known engineering blogs. The briefing must not give away the solution.
2. **Task**: the problem, in one of these formats:
   - a vague customer request (e.g. an email from a client),
   - a product ticket (e.g. a Jira-style story or change request),
   - a technical spec with constraints (e.g. "Main language is Python", "Database must be PostgreSQL", "Must run on-premise", "Team of 3 juniors", "Budget €500/month", "No downtime allowed during migration").

   For Type B, the task also includes the existing codebase.
3. **Decomposition**: the user breaks the task into subtasks. At Level 3 this is an editable tree or list. At Levels 1–2 it is asked as multiple-choice questions (e.g. "Which subtasks belong in the first release?"), with a short justification at Level 2. Later steps and the review refer back to the subtasks.
4. **Solution**: the user designs the solution or implementation approach for each subtask. The answer format depends on the difficulty level.
5. **Twist** (optional, on some tasks): a requirement changes (e.g. traffic grows 50×, a new GDPR requirement, a service outage, a smaller team, "the feature must ship in 1 week"), and the user adapts the plan.
6. **AI review discussion**: the user discusses the solution with the AI reviewer.
7. **Summary**: strengths, weaknesses, a score per rubric area, and 1–2 targeted topics to study next, with links. The scores judge the written solution; the discussion never lowers them. A solution that was correct without the reviewer's help gets a **"Perfectly made"** badge, shown on the summary and on the task in the task list.

## Difficulty levels
- **Level 1 (Guided)**: multiple-choice options for decomposition and design/implementation decisions. The wrong options must be plausible (things a real developer might choose), and each option explains why it does or doesn't fit this specific case. Graded automatically, without AI.
- **Level 2 (Justified)**: the user picks an option and explains why in 1–3 sentences. The AI evaluates the reasoning.
- **Level 3 (Free)**: the user writes their own decomposition and solution with full explanations, as decision records: the decision, alternatives considered, reasons and consequences. For Type B this includes the list of affected files and modules and the change plan. The AI evaluates it against the rubric.

## AI reviewer behaviour
- **Inputs**: the task (including its constraints, which are always visible to the user), the hidden rubric and 1–3 reference solutions. For Type B, it also gets the codebase and the files and modules a good solution would touch. The UI shows none of this before the review. They are hidden in the UI only, not secret: the repository is public.
- **Review style**: it acts like a senior engineer in a design or code-change review, and asks probing questions before giving a verdict. Examples: "What happens if the payment service is down?", "Why is subtask 3 one unit and not two?", "How do existing orders behave after your migration?", "Which existing tests will break?"
- **Alternatives**: it challenges weak points, but accepts well-argued alternatives that differ from the reference solutions.
- **Simplicity**: it penalizes overengineering and, for Type B, unnecessary rewrites. It rewards the simplest safe change that meets the requirements and fits the existing codebase.
- **Constraints**: it respects the task's technical constraints. For example, if Python is required, it doesn't suggest a Java-based solution.
- **Type B checks**: impact on existing functionality, backward compatibility, data migration safety, testing and rollout.
- **Ending**: a structured summary with rubric scores, strengths, weaknesses and what to study next.
- **Language**: the first versions are English-only. Answers and messages that aren't in English get a notice and are not sent to the reviewer.
- **Implementation**: the backend owns the review session (prompts, conversation, scoring), and pluggable turn executors answer each turn: the user's own local Claude Code run by the desktop app, the Claude API in the backend, and a fake for tests ([ADR 0001](adr/0001-ai-reviewer-engines.md)). Prompts are kept in versioned template files, not hard-coded strings.

## Progress and motivation (later phase, not in the MVP)
- A user profile with the history of attempts and scores per topic and task type
- A skill map showing strong and weak topics
- Recommendations for the next task, based on weak areas
- A portfolio of completed designs
