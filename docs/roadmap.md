# Roadmap

**Current focus:** M1, architecture and detailed plan, next: M1.7, the detailed plan for M2–M4 ([#10](https://github.com/loktiyur/ArchPractice/issues/10)).

This file is the shared plan for the owner, the lead and every agent.
- **Before starting work, every agent reads:** `CLAUDE.md`, this file and its GitHub issue.
- **Each part** below becomes one GitHub Issue (one PR-sized task) in the matching GitHub Milestone, and a card on the [Project board](https://github.com/users/loktiyur/projects/2). Issue numbers are added here when the issues are created.
- **Updates:** the lead changes this file in the PR that completes a part. The workflow (issues, reports, reviews, worktrees) is described in [docs/workflow.md](workflow.md).

**Status values:** `planned` → `in progress` → `review` → `done` (plus `blocked`). They match the Project board columns.

## Areas and specialists
Every part has an **area**. The area tells an agent which specialist does or reviews the work.

| Area | What it covers | Implements | Specialist review (when `review:full`) |
|---|---|---|---|
| `backend` | Spring Boot modules, API, persistence, migrations | lead | `backend-development:backend-development-backend-architect` |
| `client` | Kotlin / Compose Multiplatform app, desktop launcher, executors | lead (or a general-purpose agent briefed as a Kotlin/Compose engineer for parallel work) | general-purpose agent briefed as a Kotlin/Compose engineer |
| `ui` | Screen design, layout, interaction | lead with the `frontend-design:frontend-design` skill | Kotlin/Compose engineer agent |
| `tests` | Test suites, test infrastructure | lead or `backend-development:backend-development-test-automator` | `backend-development:backend-development-test-automator` |
| `security` | Local API token, Claude Code executor, secrets, auth | lead | `backend-development:backend-development-security-auditor` |
| `ci` | Gradle build, hooks, GitHub Actions, releases | lead or `cicd-automation:cicd-automation-deployment-engineer` | `cicd-automation:cicd-automation-deployment-engineer` |
| `infra` | Hetzner server, Docker, TLS, backups, monitoring | lead | `cicd-automation:cicd-automation-cloud-architect` |
| `content` | Tasks, sample codebases, prompt templates, review-quality set | lead (the owner reviews) | owner |
| `docs` | CLAUDE.md, ADRs, roadmap, architecture docs | lead | owner |

- **CI failures:** `cicd-automation:cicd-automation-devops-troubleshooter`.
- **Performance** (startup time, memory): `backend-development:backend-development-performance-engineer`.
- **Columns in the milestone tables:**
  - **Review:** the review depth: `light` on every PR, `full` on bigger or riskier ones (see [workflow](workflow.md)).
  - **Par.:** ✓ means the part may run in parallel in its own git worktree.
  - **Deps:** parts that must be finished first.

---

## M0: Project foundation
**Goal:** agreed docs, the roadmap, and the GitHub setup (labels, milestones, Project board) in place before any code.
**Status:** done (2026-12-21)

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M0.1 ([#1](https://github.com/loktiyur/ArchPractice/issues/1)) | CLAUDE.md, product spec, content model, CI/CD doc, ADRs 0001–0015, plan review | docs | light | | | done |
| M0.2 ([#2](https://github.com/loktiyur/ArchPractice/issues/2)) | Roadmap, workflow doc, issue/PR templates, CLAUDE.md conventions | docs | light | | M0.1 | done |
| M0.3 ([#3](https://github.com/loktiyur/ArchPractice/issues/3)) | GitHub: labels, milestones M0–M9, [Project board](https://github.com/users/loktiyur/projects/2) (To do / In progress / Review / Done) | ci | light | | M0.2 | done |

## M1: Architecture and detailed plan
**Goal:** settle the open architecture questions and write the detailed implementation plan, so coding can start without guesswork. Output: `docs/architecture.md`, new ADRs, and issues for M2–M4. Nothing is built.
**Status:** in progress

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M1.1 ([#4](https://github.com/loktiyur/ArchPractice/issues/4)) | Data model: tasks, codebases, attempts, decompositions, solutions, review sessions/messages, users (sync-ready rules, ERD, Flyway baseline). Result: [architecture.md §1](architecture.md#1-data-model), ADR 0016 | backend | full | | M0 | done |
| M1.2 ([#5](https://github.com/loktiyur/ArchPractice/issues/5)) | API contract: endpoints, DTOs, OpenAPI approach, RFC 9457 errors, optimistic locking. Result: [architecture/02](architecture/02-api-contract.md), ADR 0017 | backend | full | | M1.1 | done |
| M1.3 ([#6](https://github.com/loktiyur/ArchPractice/issues/6)) | Review flow: turn sequence, prompt bundle format, SSE events, summary JSON schema, template versioning | backend | full | | M1.2 | done |
| M1.4 ([#7](https://github.com/loktiyur/ArchPractice/issues/7)) | Content format: YAML + JSON Schema, folder layout, `schemaVersion`, codebase snapshot format. Result: [architecture/04](architecture/04-content-format.md), ADR 0018 | content | full | ✓ | M0 | done |
| M1.5 ([#8](https://github.com/loktiyur/ArchPractice/issues/8)) | Client architecture: screens, navigation, ViewModels, backend launcher, Claude Code executor. Result: [architecture/05](architecture/05-client.md), ADR 0019 | client | full | ✓ | M0 | done |
| M1.6 ([#9](https://github.com/loktiyur/ArchPractice/issues/9)) | Versions and config: JDK, Spring Boot, Kotlin, Compose, Gradle; config profiles; logging. Result: [architecture/06](architecture/06-versions-config.md), ADR 0020 | ci | light | ✓ | M0 | done |
| M1.7 ([#10](https://github.com/loktiyur/ArchPractice/issues/10)) | Detailed plan: issues with acceptance criteria for M2–M4; roadmap update | docs | light | | M1.1–M1.6 | planned |

## M2: Spike (throwaway branch, never merged)
**Goal:** prove the riskiest technical parts of Kotlin + Compose before committing to it ([ADR 0002](adr/0002-client-technology.md)). Ends with a go / no-go report.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M2.1 | Code viewer prototype: ~2,000-line highlighted file, ~50-file tree, line numbers, selection and copy | client | light | ✓ | M1 | planned |
| M2.2 | Minimal Spring Boot app: health endpoint plus an SSE endpoint that streams text | backend | light | ✓ | M1 | planned |
| M2.3 | Desktop launcher: child process, port handshake, per-launch token, health wait | client | light | | M2.2 | planned |
| M2.4 | Packaging: `.dmg` with the boot JAR; jlink modules Spring needs | ci | light | | M2.3 | planned |
| M2.5 | SSE streaming into a chat bubble with the Ktor client | client | light | | M2.3 | planned |
| M2.6 | Measurements (size, RAM, startup) and the go / no-go report; update ADR 0002 | docs | light | | M2.1–M2.5 | planned |

## M3: Repository skeleton and CI/CD
**Goal:** the real repository structure and the full pipeline from [ADR 0006](adr/0006-testing-commits-versioning.md), in 8 small PRs. From here on, every change is checked automatically.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M3.1 | Gradle skeleton (backend, client/shared, client/desktopApp), version catalog, Spotless | ci | full | | M2 | planned |
| M3.2 | `check-commits.sh`, `commit-msg` hook, `installGitHooks` task | ci | light | | M3.1 | planned |
| M3.3 | `pr.yml`: commit + PR-title check, `spotlessCheck`, `check` on ubuntu; least privilege, pinned actions | ci | full | | M3.2 | planned |
| M3.4 | Security: secret scanning, push protection, Dependabot, CodeQL, dependency review | security | full | ✓ | M3.3 | planned |
| M3.5 | `main.yml`: full suite (ubuntu), unsigned `.dmg` (macOS), rolling `staging` pre-release | ci | full | | M3.3 | planned |
| M3.6 | `pre-push` hook: Docker check, affected modules, Spotless + tests | ci | light | ✓ | M3.2 | planned |
| M3.7 | Ruleset on `main`, `production` environment, release-please + token, `release.yml` | ci | full | | M3.5 | planned |
| M3.8 | Coverage reports (JaCoCo, Kover) in CI | tests | light | ✓ | M3.3 | planned |

## M4: Content foundation and task list
**Goal:** the first real feature end to end: content files are validated and served by the backend, and the desktop app shows the task list with filters.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M4.1 | Docker Compose PostgreSQL, Flyway baseline, `identity` (default user), `shared` base | backend | full | ✓ | M3 | planned |
| M4.2 | JSON Schema + content validator (Gradle task) + CI job | content | full | ✓ | M3 | planned |
| M4.3 | `content` module: load and validate at startup, public view without hidden fields | backend | light | | M4.2 | planned |
| M4.4 | Content API: task list with filters, task detail | backend | full | | M4.3 | planned |
| M4.5 | First sample task (Type A, with Level 1 questions) | content | light | ✓ | M4.2 | planned |
| M4.6 | Client: app shell, production backend launcher and splash screen, task list with filters | client | full | | M4.4 | planned |

## M5: Exercise flow and Level 1
**Goal:** a user can do a whole Level 1 exercise on the Mac: briefing → task → decomposition → solution → twist → automatic grading → summary, all saved.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M5.1 | Data model and migrations: attempts, decomposition, solutions (sync-ready rules) | backend | full | | M4 | planned |
| M5.2 | Exercise API: start attempt, save drafts with `version`, decomposition, solution | backend | full | | M5.1 | planned |
| M5.3 | Level 1 grading | backend | light | ✓ | M5.1 | planned |
| M5.4 | Screen design: briefing, task, decomposition editor, solution, summary | ui | light | ✓ | M4 | planned |
| M5.5 | Client: briefing and task screens, decomposition editor (buttons/shortcuts), solution, autosave | client | full | | M5.2, M5.4 | planned |
| M5.6 | Twists: data, API and UI | backend | light | | M5.2 | planned |
| M5.7 | Level 1 summary screen | client | light | | M5.3, M5.5 | planned |

## M6: Code viewer and Type B tasks
**Goal:** Type B tasks work: the user explores a sample codebase, selects the affected files and modules, and writes the change plan.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M6.1 | Codebase API: file tree and file contents | backend | light | ✓ | M5 | planned |
| M6.2 | Production code viewer (from the spike) | client | full | ✓ | M5 | planned |
| M6.3 | First sample codebase (e.g. Java/Spring e-shop) and its Type B task | content | light | ✓ | M4.2 | planned |
| M6.4 | Type B answer parts: affected files/modules, change plan (API + UI) | client | full | | M6.1, M6.2 | planned |

## M7: AI review, Levels 2 and 3
**Goal:** the AI review discussion works with the fake executor and with Claude Code on the Mac, and Levels 2 and 3 can be answered and reviewed.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M7.0 | Confirm with Anthropic's terms that the app may start the user's own `claude`; record the result | docs | light | | M6 | planned |
| M7.1 | `review` module: sessions, turns, prompt templates, prompt bundle builder | backend | full | | M6 | planned |
| M7.2 | Fake executor and review API with SSE | backend | full | | M7.1 | planned |
| M7.3 | Summary JSON schema, parsing, scoring, retry on malformed output | backend | light | ✓ | M7.1 | planned |
| M7.4 | Claude Code executor in the desktop app (PATH, stdin, isolation, cancel, timeouts, contract test) | security | full | | M7.0, M7.2 | planned |
| M7.5 | Review chat and summary screens | client | full | ✓ | M7.2 | planned |
| M7.6 | Level 2 and 3 answer formats (API + UI) | client | full | | M7.2 | planned |
| M7.7 | Review-quality check set (sample attempts with expected outcomes) | content | light | ✓ | M7.3 | planned |

## M8: Sample content, polish, release 1.0.0
**Goal:** the MVP content is complete (6 tasks), the app is polished for daily use, and version `1.0.0` is released.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M8.1 | Second sample codebase in another stack (e.g. Python/FastAPI) | content | light | ✓ | M6.3 | planned |
| M8.2 | Remaining tasks up to 6 (3 Type A, 3 Type B, at least 2 with tech-spec constraints) | content | light | ✓ | M8.1 | planned |
| M8.3 | Polish: error states, dark mode, keyboard shortcuts, window state, log files | client | light | ✓ | M7 | planned |
| M8.4 | Release `1.0.0` (owner approves in `production`) | ci | light | | M8.1–M8.3 | planned |

## M9: Hosting and accounts
**Goal:** the backend runs on Hetzner, users log in, the desktop app becomes a thin client, and the owner's local data moves to their account. Required before mobile.
**Status:** planned

| Part | Description | Area | Review | Par. | Deps | Status |
|---|---|---|---|---|---|---|
| M9.1 | ADR: authentication approach and OAuth providers | security | full | | M8 | planned |
| M9.2 | Hetzner server: Docker, PostgreSQL, TLS, backups, monitoring | infra | full | ✓ | M8 | planned |
| M9.3 | Container image and deploy jobs (staging, production) | ci | full | | M9.2 | planned |
| M9.4 | Accounts and OAuth in the backend (`identity` module) | security | full | | M9.1 | planned |
| M9.5 | Thin-client mode: remote base URL, login screen | client | full | | M9.4 | planned |
| M9.6 | Upload of local data to the account | backend | full | | M9.4 | planned |

## Later phases (detailed when they start)
- **P1, Android:**
  - mobile layouts for the code viewer and the decomposition editor;
  - `androidApp` module;
  - "review pending" state and an optional own-API-key executor ([ADR 0015](adr/0015-ai-reviewer-on-mobile.md));
  - CI build.
- **P2, iOS:** `iosApp` (Xcode), Keychain storage, a build for the owner's iPhone ([ADR 0012](adr/0012-no-apple-developer-program.md)).
- **P3, Windows:** MSI packaging, the `claude.cmd` lookup, CI build.
