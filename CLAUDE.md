# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# ArchPractice: an app for practising software architecture and problem decomposition

## Your role
You are a senior software architect and full-stack engineer. Help me design and build this application step by step.
- Technical decisions are made together with me. Propose options with their trade-offs, give your recommendation, and wait for my decision.
- Before writing code, propose the architecture and an implementation plan, and wait for my approval.
- Work in small, reviewable increments.

## Current state
No code yet. The repository holds only docs, and the remote is GitHub (`origin`, public). The stack and the architecture are decided (see "Technical direction"), and the detailed plan for M2–M4 is in [docs/plans/m2-m4.md](docs/plans/m2-m4.md). There are no build or test commands yet: add them here when the Gradle skeleton exists (M3.1). The latest plan review is [docs/reviews/2026-12-20-plan-review.md](docs/reviews/2026-12-20-plan-review.md).

**Plan and progress:** [docs/roadmap.md](docs/roadmap.md) (milestones, parts, areas, status). **How work is done:** [docs/workflow.md](docs/workflow.md) (issues, Project board, reviews, agent reports). Read both before starting any task.

## Goal of the application
The app trains programmers to understand a request, break it into subtasks, choose a design or implementation approach, and defend their decisions. It is NOT a coding-puzzle site. The focus is on decisions and reasoning, not on writing production code.

## Platforms
Roadmap: **macOS MVP → hosting + accounts → Android → iOS → Windows** ([ADR 0011](docs/adr/0011-platform-order.md)). macOS is the main dev and test machine.
- Mobile needs the hosted backend and user accounts, so it comes after those.
- No Apple Developer Program: the macOS and iOS builds are unsigned, for the owner's own devices only ([ADR 0012](docs/adr/0012-no-apple-developer-program.md)).
- Once the backend is hosted, every client is a thin client of it, so users can continue an exercise on another device. Offline editing with sync is out of scope.

## Target users
Junior to mid-level developers, and people preparing for interviews. In the first year: the owner and a small group of people.

## Cost
Keep running costs as close to zero as possible (hosting, CI, AI). Treat cost as a key factor in every technical decision.

## Product in brief
Full details are in [docs/product-spec.md](docs/product-spec.md).
- **Task types**:
  - **A, greenfield design**: design a new system or feature from a request.
  - **B, change in an existing project**: explore a sample codebase in a read-only viewer, find the affected modules, break the change down into subtasks, and plan the implementation (migrations, API changes, backward compatibility, tests, rollout, risks). Sample codebases are small, realistic and imperfect, in several stacks.
- **Exercise flow**: briefing (optional) → task (customer email / ticket / tech spec) → decomposition (editable tree) → solution → twist (optional) → AI review discussion → summary (scores per rubric area, strengths, weaknesses, what to study next).
- **Difficulty levels**:
  - **1, Guided**: multiple choice with plausible wrong options, graded without AI.
  - **2, Justified**: an option plus a short justification, evaluated by AI.
  - **3, Free**: decision records, evaluated by AI against the rubric.
- **AI reviewer**:
  - The backend owns the review session: it builds prompts from versioned templates, stores the conversation, and parses and scores the summary. Pluggable **turn executors** answer each turn:
    - **Claude Code:** run by the desktop app, under the user's own login, at no extra cost (the default);
    - **Claude API:** in the backend, later and optional;
    - **Fake:** for tests.
  - Never run reviews for other users on the owner's Claude login. See [ADR 0001](docs/adr/0001-ai-reviewer-engines.md).
  - Sees hidden inputs: the rubric and the reference solutions (for Type B, also the files and modules a good solution touches). They are hidden in the UI only: the repository is public, and they pass through the client. All technical constraints are written openly in the task; there are no hidden constraints.
  - Asks probing questions before giving a verdict, and accepts well-argued alternatives.
  - Penalizes overengineering and unnecessary rewrites, and respects the task's constraints.
  - Prompts live in versioned template files, never in hard-coded strings.
- **Task content**: versioned content files, so new tasks need no code changes. They are packaged into the backend, and the client reads them only through the API. Sample codebases live under `/content/codebases/<name>/` and several tasks can reuse one. Schema: [docs/task-content-model.md](docs/task-content-model.md).

## Scope
MVP, in priority order:
1. A CI/CD pipeline for the repository, from the very beginning ([docs/ci-cd.md](docs/ci-cd.md))
2. A task list with filters (type, difficulty, topic)
3. The full exercise flow: briefing → task → decomposition → solution → AI review → summary
4. All three difficulty levels
5. A read-only code viewer (file tree and syntax-highlighted file contents) for Type B tasks
6. 6 high-quality sample tasks:
   - 3 of Type A and 3 of Type B
   - the Type B tasks use at least 2 sample codebases in different stacks
   - at least 2 tasks have technical-spec constraints
7. Storing attempts and review conversations
8. **Last milestone**: the backend moves to the Hetzner VPS, with user accounts and authentication (including OAuth). The desktop app becomes a thin client, and the owner's local data is uploaded to their account.

Until authentication exists:
- Use a single default development user, with no login screen.
- Keep the data model and APIs **auth-ready**. Every attempt, review and progress record is linked to a user ID, and all access to user-related data goes through one place in the code, so adding real auth later needs no rewrite.

Not in the MVP:
- A diagram canvas
- Writing or executing real code
- Traffic simulation, peer review, gamification
- Progress and motivation features (see the product spec)

## Technical direction
Decided (all ADRs are in [docs/adr/](docs/adr/)):
- **Client**: Kotlin + Compose Multiplatform, the same code for every platform ([ADR 0002](docs/adr/0002-client-technology.md)).
  - The first task is a spike with pass/fail criteria: code viewer, `.dmg` with the backend inside, backend launch, SSE streaming.
  - **The spike** lives on the `spike/m2` branch, which is never merged and has no CI. Code reused later is copied by hand ([ADR 0022](docs/adr/0022-spike-build-runtime-rules.md)).
  - Structure: `client/shared` + `client/desktopApp`; one ViewModel with a `StateFlow` per screen; dependencies passed by hand; no DI or navigation frameworks yet ([ADR 0014](docs/adr/0014-client-structure.md)).
- **Backend**: Java with Spring Boot only; no Python in the app ([ADR 0003](docs/adr/0003-backend-language.md)).
  - A modular monolith with the modules `content`, `exercise`, `review`, `identity` and `shared`, its boundaries checked by Spring Modulith ([ADR 0013](docs/adr/0013-backend-structure.md)).
  - **Web stack:** Spring MVC with virtual threads ([ADR 0022](docs/adr/0022-spike-build-runtime-rules.md)).
  - **Local API protection:** a plain servlet filter (token, `Host`, `Origin`); Spring Security only with real accounts in M9.4. Until then, the `hosted` profile refuses to start.
- **AI reviewer**: the backend owns the session; pluggable turn executors (Claude Code in the desktop app, Claude API and Fake in the backend) ([ADR 0001](docs/adr/0001-ai-reviewer-engines.md)).
  - On mobile, the review continues on desktop by default; a user may add their own API key, kept only on the phone ([ADR 0015](docs/adr/0015-ai-reviewer-on-mobile.md)).
- **Deployment** ([ADR 0004](docs/adr/0004-backend-runs-locally-first.md), [ADR 0007](docs/adr/0007-future-hosting-hetzner.md)):
  - **First:** the desktop app starts the backend's boot JAR as a **child process** on `127.0.0.1`, with a random port and a per-launch token (the `Host` and `Origin` headers are checked too).
  - **Later:** the backend moves to a small Hetzner Cloud VPS (Docker), and clients become thin clients.
  - The client only ever uses the HTTP API.
- **Apple**: no Apple Developer Program. macOS and iOS builds are unsigned, for the owner's own devices only ([ADR 0012](docs/adr/0012-no-apple-developer-program.md)).
  - **Mac architectures:** Apple Silicon and Intel, as two installers (`-arm64.dmg`, `-x64.dmg`) ([ADR 0022](docs/adr/0022-spike-build-runtime-rules.md)).
  - **Updates:** manual downloads from GitHub Releases for the MVP; a "new version available" notice later (M8.3).
- **CI/CD**: GitHub Actions ([ADR 0005](docs/adr/0005-ci-cd-github-actions.md)).
  - **Runners:** tests run on `ubuntu-latest` (Docker for Testcontainers); macOS runners only build the `.dmg`.
  - **Staging:** a rolling `staging` pre-release after each merge to `main`.
  - **Production:** a `vX.Y.Z` release, published after the owner's approval.
- **Commits and releases** ([ADR 0006](docs/adr/0006-testing-commits-versioning.md)):
  - **Commits:** Conventional Commits (`feat:`, `fix:`, `chore:`, …), enforced by a `commit-msg` hook and in CI.
  - **Pre-push hook:** checks that Docker is running, then runs `./gradlew spotlessCheck check`; Gradle skips unchanged modules. Docs-only pushes skip Gradle (ADR 0006, amended by ADR 0022).
  - **CI** runs the full suite.
  - **Pull requests:** every change goes through one, the owner's included.
  - **Versions:** one SemVer version for the whole app, starting at `1.0.0`, managed by release-please.
- **Storage** ([ADR 0008](docs/adr/0008-storage.md)):
  - **Task content:** files in the repository, packaged into the backend.
  - **User data:** PostgreSQL from the start (Docker Compose on the Mac), with Flyway and one migration history.
  - **Access and answers** ([ADR 0016](docs/adr/0016-persistence-and-answer-storage.md)): Spring Data JDBC (plus `JdbcClient` for special SQL); a user's answers are one `jsonb` document (`attempt.work`). Data model: [docs/architecture.md](docs/architecture.md#1-data-model).
- **Data rules (sync-ready)** ([ADR 0009](docs/adr/0009-sync-ready-data.md)):
  - IDs are UUIDs generated on the device.
  - Every user record has `user_id` and `version`, and `created_at`/`updated_at` set by the server.
  - Deletes are hard, with `ON DELETE CASCADE` (soft deletes dropped; ADR 0009 amended).
  - Attempts and reviews record the content version and the prompt-template version.
- **Architecture** ([docs/architecture.md](docs/architecture.md), sections in [docs/architecture/](docs/architecture/)):
  - **API** ([ADR 0017](docs/adr/0017-api-contract-approach.md)): REST under `/api/v1`, `version` in the body for optimistic locking, RFC 9457 errors. The backend generates the OpenAPI spec (springdoc), committed as `api/openapi.json`. Kotlin DTOs are hand-written and checked by golden JSON tests.
  - **Content** ([ADR 0018](docs/adr/0018-content-format.md)): one YAML file per task, validated by JSON Schema 2020-12 at startup and in CI; a shared rubric-area catalog; published IDs are stable (`retired`, never deleted); a SHA-256 content hash that includes the codebase snapshot.
  - **Client-local state** ([ADR 0019](docs/adr/0019-client-local-state.md)): small JSON files (settings, unsent review turns), no local database.
  - **AI review flow** ([ADR 0021](docs/adr/0021-review-flow.md), [section 3](docs/architecture/03-review-flow.md)):
    - **Turns:** the reviewer asks first; the user ends with "Get the verdict", or at the limit of 6 reviewer turns (Level 3) or 3 (Level 2); user messages are at most 2,000 characters.
    - **Prompts:** the backend builds one bundle (`system` / `context` / `turn` / `outputSchema`) from templates in `backend/src/main/resources/prompts/review/`; the template version is a hash.
    - **Summary:** evidence-first JSON, 0–4 per rubric area (Level 2: 0–2 per justification, 50/50 with the option grading); the backend computes all totals.
    - **Scores:** they judge only the written solution, and the discussion never changes them. A "Perfectly made" badge marks a solution correct without help.
    - **Language:** English only for now; non-English input gets a notice and isn't sent.
  - **Versions** ([ADR 0020](docs/adr/0020-versions.md)): JDK 25, Spring Boot 4.2.1, Kotlin 2.4.20, Compose Multiplatform 1.13.0, Gradle 9.9.4, PostgreSQL 18; all in `gradle/libs.versions.toml`. Profiles `local` / `test` / `hosted`; config through `ARCHPRACTICE_*` environment variables.
- **Testing** ([ADR 0010](docs/adr/0010-testing-strategy.md)):
  - unit tests;
  - integration tests against real PostgreSQL (Testcontainers);
  - contract tests (API DTOs, Claude CLI output);
  - a few UI tests;
  - fake executors in CI.

  Real review quality is checked by hand.

Known preferences:
- **Owner's skills**: knows Java, Python and TypeScript, and a little React. Kotlin is new; explain Kotlin idioms that differ from Java when they first come up.
- **Task content**: collected from various internet sources and adapted, or generated with AI. Adapt it rather than copying it, and record the source of each task.

Open questions. For each one, propose options, trade-offs and a recommendation:
- **Public answers:** rubrics and reference solutions are readable in the public repository. Accepted for now; revisit before a wider audience.
- **Before the Android phase:** mobile layouts for the code viewer and the decomposition editor.
- **Accounts milestone:** the authentication approach and OAuth providers. The data model is ready from the start.

Record every decision as a short ADR in [docs/adr/](docs/adr/), and update this file when decisions are made.

## Tools: MCP servers, plugins and skills
Configured in `.claude/settings.json`.

### MCP servers
- **github** (from the `github` plugin): pull requests, issues and GitHub Actions runs for the `origin` repository. It needs the `GITHUB_PERSONAL_ACCESS_TOKEN` environment variable set before Claude Code starts. Without it, it fails with "Authorization header is badly formatted". The `gh` CLI is the fallback.
- **context7** (from the `context7` plugin): up-to-date documentation for the libraries and frameworks we pick (e.g. the Claude API SDK, the backend framework, the client framework), checked before writing code against them.

### Plugins
- **superpowers**: process skills for planning, TDD, debugging, and the review/verification steps before PRs.
- **backend-development**: backend architecture, API design and test skills, plus agents (backend-architect, security-auditor, test-automator, performance-engineer).
- **cicd-automation**: designing and building the CI/CD pipeline, plus agents (deployment-engineer, devops-troubleshooter, cloud-architect).
- **frontend-design**: visual and UX design of the desktop and mobile client screens.
- **claude-md-management**: keeping this CLAUDE.md accurate as decisions are made.
- **context7**: provides the context7 MCP server (above).
- **github**: provides the github MCP server (above).

### Skills
- `superpowers:brainstorming`: explore options before each technical decision or new feature.
- `superpowers:writing-plans` / `superpowers:executing-plans`: write and carry out the milestone implementation plans.
- `superpowers:test-driven-development`: tests first, for features and bug fixes.
- `superpowers:systematic-debugging`: bugs and CI failures.
- `superpowers:requesting-code-review`, `superpowers:receiving-code-review`, `superpowers:verification-before-completion`, `superpowers:finishing-a-development-branch`: the PR workflow.
- `backend-development:architecture-patterns`: architecture style (modular monolith, hexagonal, module boundaries).
- `backend-development:api-design-principles`: the main backend APIs.
- `backend-development:feature-development`: end-to-end delivery of a feature milestone.
- `cicd-automation:github-actions-templates`: the GitHub Actions workflows.
- `cicd-automation:deployment-pipeline-design`: staging/production stages and the manual approval gate.
- `cicd-automation:secrets-management`: keeping API keys and signing keys in the CI secret store.
- `cicd-automation:workflow-automate`: automating the CI checks (lint, content validation, scans).
- `frontend-design:frontend-design`: client UI design.
- `claude-md-management:revise-claude-md`, `claude-md-management:claude-md-improver`: updating and auditing this file.
- `context7-mcp`: looking up current library docs.

## Working conventions
- Propose a plan before larger changes, and wait for approval.
- For technical decisions, present options, trade-offs and a recommendation, and let me decide.
- Every change goes through a pull request and must pass the CI pipeline. The main branch stays green.
- When adding a new module or component, also add it to the CI pipeline (build, tests, checks).
- Make small commits with clear messages.
- Work directly in this folder, with one branch per pull request. Use git worktrees **only for parallel work** by several agents.
- Every task is a GitHub Issue from a roadmap part, on the Project board (To do → In progress → Review → Done). See [docs/workflow.md](docs/workflow.md).
- Every agent works on one issue only and ends with the agent report from the workflow doc. The lead posts the report on the issue.
- Review depth: a light review on every PR; a full specialist review (`review:full`) on bigger or riskier ones (new module, API or data-model change, security, CI/release, more than ~400 lines).
- Keep `docs/roadmap.md` up to date in the PR that completes a part.
- Update CLAUDE.md, /docs and the ADRs when the architecture or conventions change.
- Ask before adding new dependencies or tools.
- Use environment variables for configuration. Keep secrets out of the repository; they live only in the CI secret store.

## How to start
1. Ask me any clarifying questions you need (max 5).
2. ~~Go through the open questions in "Technical direction" with me.~~ Done: ADRs 0001–0015 and the [plan review](docs/reviews/2026-12-20-plan-review.md).
3. ~~Propose the architecture~~ Done: [docs/architecture.md](docs/architecture.md) and ADRs 0016–0021 (M1.1–M1.6).
4. ~~Propose an implementation plan~~ Done: the [roadmap](docs/roadmap.md) and the [detailed plan for M2–M4](docs/plans/m2-m4.md) (M1.7). The order stays:
   - first: the repository structure and the CI/CD pipeline,
   - then: the core features (content, exercise flow, difficulty levels, code viewer, AI reviewer, sample tasks),
   - last: hosting on Hetzner, user accounts and authentication (OAuth), and the desktop app as a thin client. Then Android, iOS and Windows.
5. Wait for my approval. Then implement milestone by milestone, and summarize what was done after each one.
