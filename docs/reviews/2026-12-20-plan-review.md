# Plan and stack review, 2026-12-20

**Reviewers:**
- **Backend:** the backend-architect agent (backend-development plugin).
- **CI/CD:** the deployment-engineer agent (cicd-automation plugin).
- **Client:** a general-purpose agent briefed as a senior Kotlin / Compose Multiplatform engineer. There is no frontend engineer agent among the installed plugins.

**Input:** `CLAUDE.md`, `docs/product-spec.md`, `docs/task-content-model.md`, `docs/ci-cd.md`, ADRs 0001–0011.

**Status:** **applied** on 2026-12-20 at the owner's request. Section 1 is now in ADRs 0001, 0002, 0004–0006, 0008–0011 and the new ADRs 0013 and 0014. Owner decisions in section 2: point 1 done; point 4 decided ([ADR 0012](../adr/0012-no-apple-developer-program.md)); points 2 and 3 were applied as recommended (public answers accepted for now; integration tests stay in the pre-push hook, with a Docker check). The owner may still change them.

Items marked **verify** are facts the reviewers couldn't confirm against official sources. Check them during implementation.

## Verdict
All three reviewers **agree with the stack and the roadmap**:
- Kotlin + Compose Multiplatform for the client;
- Java + Spring Boot for the backend;
- PostgreSQL + Flyway;
- GitHub Actions;
- Hetzner later;
- the order macOS → hosting + accounts → Android → iOS → Windows.

Nobody proposed changing a technology. They found gaps and a few contradictions in **how** the pieces fit together. Every disagreement between reviewers is resolved below.

## 1. Agreed changes (all reviewers agree)

### 1.1 The backend owns the review session; the engines only run turns
*Amends ADR 0001 and 0004.*

**Problem:** ADR 0004 put the Claude Code engine in the client and the API engine in the backend. "One interface" then can't be one Java interface, and the prompt-building logic would exist twice (Java and Kotlin).

**Agreed design:**
- **The backend owns the whole session:** building prompts from the versioned templates, storing the conversation, and parsing and scoring the final summary.
- **Engines become "turn executors."** The **fake** and **Claude API** executors run in the backend.
- **The Claude Code executor runs in the desktop client** from the start:
  - The backend returns a prepared turn (a prompt bundle).
  - The client runs `claude` locally, streams the output to the UI, and posts the transcript back.
  - The same flow works with a local or a hosted backend, so nothing moves later.
  - The local backend never starts other programs.
- **Client-side requirements for the Claude Code executor:**
  - **Finding `claude`:** apps started from Finder don't get the shell's PATH. Check the common install locations, offer a path setting, and give separate messages for "not installed", "not logged in" and "plan limit reached".
  - **Stateless turns:** every prompt bundle carries the full history, and we don't use `--resume`. A review can then continue on any device. Pass the prompt on stdin, not as command-line arguments (length limits, and arguments are visible in `ps`).
  - **Isolation:** run it with tools restricted, in an empty temporary folder, with the codebase read-only. Delete the folder after each turn.
  - **Cancel and quit:** kill the whole process tree on cancel and when the app quits. Allow one running turn per session.
  - **Timeouts:** one for the first output and one for the whole turn. Show a "timed out" state with a retry button.
  - **Output:** read the stream-json output line by line, tolerating partial lines (flags: verify). Write stderr to the log. Add a contract test against a recorded sample, because the CLI output format may change.
  - **Posting the transcript:** must be safe to resend. Use a turn UUID generated on the device, and keep the transcript locally until the backend confirms it.
  - **Tests:** the client has its own fake executor for UI tests.
  - **Later:** on Windows the CLI may be installed as `claude.cmd` (verify).
- **Terms (verify):** check that a desktop app starting the user's unmodified `claude` binary, under the user's own login, still counts as permitted use under the terms quoted in ADR 0001.

### 1.2 The backend is a separate process, and its local API is protected
*Amends ADR 0004.*
- **Separate process:** the desktop app starts the backend's boot JAR as a **child process** on the bundled Java runtime, not inside the Compose JVM. This avoids library conflicts, keeps one crash from taking down both, and means the local backend is the same artifact as the hosted one.
- **Network:** bind to `127.0.0.1` on a random free port. Wait for the health check (`/actuator/health`) with a timeout, showing a splash screen meanwhile. Stop the child when the app quits, and have the backend exit if the app dies.
- **A new random token at every launch**, required on every request. The backend also checks the `Host` and `Origin` headers. Without this, any web page open in your browser could call the local API.
- **Verify:** the Java runtime that the Compose packaging builds must include every JDK module Spring needs (`java.sql`, `java.naming`, `java.management`, `jdk.unsupported`, …).
- **Estimates** (measure in the spike): installer about 150–250 MB, RAM 400 MB or more, startup about 3–8 s.

### 1.3 CI runners: tests on Linux, macOS only for packaging
*Amends ADR 0005, 0006 and 0010.*
- macOS GitHub runners probably can't run Docker (verify). So Testcontainers tests, `check` and content validation run on `ubuntu-latest`, and macOS runners only build the installer.
- Compose UI tests on Linux may need a virtual display (xvfb) (verify).

### 1.4 Release mechanics fixes
*Amends ADR 0006.*
- **Tag collision:** a staging tag such as `v1.0.0-staging.5` would start the production release workflow. Fix:
  - staging uses a rolling `staging` release (or `staging-*` tags);
  - `release.yml` runs only on tags matching `vX.Y.Z` (all digits).
- **Double release:** set release-please's `skip-github-release` (verify), and have `release.yml` create or complete the GitHub Release with the installers attached, after approval.
- **Token:** release-please needs a fine-grained personal access token or a GitHub App token. With `GITHUB_TOKEN`, its PR gets no checks and its tag doesn't start `release.yml`.
- **Staging installer names:** `ArchPractice-X.Y.Z-staging.<run>.dmg`. The package version stays plain `X.Y.Z`. Recreate the rolling release each time so old and new files don't mix.
- **Your own approval:** on a personal repository you can probably approve your own `production` deployment (verify). The gate is then a deliberate click, not a second person.
- **Wording:** fix the ADR 0006 mention of "Windows staging builds" (Windows is last), and the line in `ci-cd.md` saying CI "deploys" to staging (it publishes a pre-release).

### 1.5 macOS signing *(decided by the owner: [ADR 0012](../adr/0012-no-apple-developer-program.md))*
- Without Apple Developer ID signing and notarization, macOS blocks downloaded apps. Users can open them only through a manual step (right-click → Open, or System Settings → Privacy & Security; verify for current macOS).
- **Agreed:** ship **unsigned** builds to the small group, with written instructions.
- **Cost:** the Apple Developer Program costs about **US$99/year** (verify). Buy it when the iOS phase starts, which needs it anyway, or before any public macOS release.
- **Later:** Google Play costs a one-time fee of about US$25 (verify). Signing secrets will go in the `production` environment.

### 1.6 PostgreSQL for other users before hosting: don't bundle it
*Closes ADR 0008's open question.*
- Bundling PostgreSQL means native binaries for each OS, notarization and upgrade handling, all for a mode that hosting will retire.
- **Agreed:**
  - you run PostgreSQL with Docker Compose;
  - the small group (developers) can use the same Compose file, or wait for hosting;
  - if they need access sooner, move the Hetzner VPS (about €4/month) forward.

### 1.7 Task content goes into the backend, not the client
*Amends ADR 0008.*
- Content is packaged into the **backend** artifact and loaded and validated at startup, with the same validator CI uses.
- The client always fetches content through the API: the task list, a task with its hidden fields removed, and the codebase file tree and files.

### 1.8 Smaller sync scope, and moving local data to the server
*Amends ADR 0009 and 0011.*
- **Thin clients:** once the backend is hosted, desktop and mobile become thin clients of it, and the backend built into the desktop app goes away. Continuing on another device then comes for free. **Offline editing with sync is out of scope** until there is a real need.
- **Moving local data:** plan an export/upload of the local data, all under the default development user, that assigns it to your real account. Device-generated UUIDs make the upload safe to repeat.
- **Roadmap:** split "hosting + accounts" from any later offline sync.

### 1.9 Data rule refinements
*Amends ADR 0009.*
- **`updated_at`:** set by the server, not the device (device clocks drift).
- **Unique constraints** on soft-deleted tables must be partial indexes (`WHERE deleted_at IS NULL`).
- **Review messages:** append-only, so no `version` column.
- **Unit of sync:** the attempt, not each decomposition node.
- **Traceability:** every attempt and review records the **task content version or hash** and the **prompt-template version**.

### 1.10 "Hidden" inputs aren't secret
*Amends ADR 0001 and the product spec.*
- The repository is public, and Claude Code prompts pass through the client. So the rubric, hidden constraints and reference solutions are **hidden only in the UI**. Anyone can read them on GitHub.
- See owner decision 2.

### 1.11 Backend structure: a modular monolith
*New ADR.*
- **One Spring Boot Gradle module** with these packages:
  - `content`: the task catalog, codebases, the public view of a task;
  - `exercise`: attempts, decomposition, solutions, twists, Level 1 grading;
  - `review`: sessions, messages, templates, the turn-executor interface, summary and scoring;
  - `identity`: the current-user provider, later authentication;
  - `shared`: IDs, time, the soft-delete base.
- **Allowed dependencies:** `review → exercise, content`; `exercise → content`; every module may use `identity`.
- **Enforcement:** a Spring Modulith `verify()` test (verify which version fits our Spring Boot version). Plain ArchUnit is the fallback.
- **One Flyway migration history** for the whole backend.

### 1.12 Client structure, kept simple for a Kotlin beginner
*New ADR.*
- **Modules:**
  - `backend/` (Java);
  - `client/shared` (Kotlin Multiplatform: UI, view models, API client, DTOs);
  - `client/desktopApp` (entry point, backend launcher, Claude Code executor, packaging);
  - later `client/androidApp` and `iosApp/`.

  The desktop module only copies in the backend's boot JAR. It must never use backend classes; Gradle enforces this.
- **Pattern:**
  - one `ViewModel` per screen, exposing a `StateFlow<UiState>` plus plain functions for user actions. This is like React's state, and `collectAsState()` is the subscription.
  - Dependencies passed through constructors by hand, with no DI framework yet.
  - Navigation by a simple screen stack.
  - No Decompose, Voyager or MVI frameworks for now.
- **Libraries to check in the spike:**
  - **HTTP:** Ktor client with kotlinx.serialization, plus Ktor's SSE support.
  - **Syntax highlighting:** SnipMeDev "Highlights" or "KodeView". The fallback is a small hand-written tokenizer producing `AnnotatedString`.
  - **Trees:** built by hand on a `LazyColumn`.
  - **Markdown:** mikepenz "multiplatform-markdown-renderer".

  All of these: verify the current version and maintenance.
- **Decomposition editor:** buttons and shortcuts for indent, outdent and move up/down, not drag and drop, so it also works on phones.

### 1.13 A wider spike with pass/fail criteria
*Amends ADR 0002.* The spike must show all of these work:
- a highlighted file of about 2,000 lines that scrolls smoothly, a file tree of about 50 files, line numbers, and text selection and copying;
- a `.dmg` built with the backend JAR inside;
- the app starting the backend and calling it with Ktor;
- a streamed (SSE) text response appearing in a chat bubble.

If the viewer part fails, ADR 0002's fallback (Electron + TypeScript) applies.

### 1.14 First CI/CD milestone, as small pull requests in order
1. **Gradle skeleton:** modules, version catalog, Spotless (ktlint + google-java-format). No features.
2. **Commit checks:** `scripts/check-commits.sh`, the `commit-msg` hook, the `installGitHooks` task, and `pr.yml` checking commit messages and the PR title.
3. **`pr.yml` on `ubuntu-latest`:** `spotlessCheck` + `check`. Default `permissions: contents: read`; actions pinned to commit SHAs.
4. **Repository security:** secret scanning + push protection, `dependabot.yml` (Gradle and GitHub Actions), CodeQL, and the dependency-review workflow. All free for public repositories.
5. **`main.yml`:** a rolling staging pre-release with an unsigned macOS `.dmg`, built on macOS.
6. **`pre-push` hook,** with a Docker check.
7. **Rules and releases:** the ruleset on `main`, the `production` environment, release-please with its token, and `release.yml` with the fixed tag pattern.
8. **Last:** content validation (once the schema exists), then the coverage report.

## 2. Decisions for the owner

1. **Apply section 1 to the docs?** That means updating ADRs 0001, 0002, 0004–0006, 0008–0011 and `CLAUDE.md`, and adding new ADRs for macOS signing, backend structure and client structure.
2. **Public answers:** with a public repository, anyone can read reference solutions and rubrics, including users practising for interviews. Options:
   - accept it ("hidden only in the UI");
   - keep task content in a separate private repository (private repositories have a limited free CI minutes quota);
   - publish only some tasks.

   **Recommendation:** accept it for now. Revisit before opening the app to a wider audience.
3. **Integration tests in the pre-push hook:** the CI/CD reviewer suggests leaving database tests to CI only, because they need Docker running and can be slow. You already decided to run them on push.

   **Recommendation:** keep your rule. The hook checks first that Docker is running and fails with a clear message if it isn't.
4. **Apple Developer Program:** ~~recommendation: buy it at the start of the iOS phase~~. **Decided:** not bought. Apple builds are for the owner's own devices only; reconsider after Windows, with no commitment ([ADR 0012](../adr/0012-no-apple-developer-program.md)).

## 3. Settle in the architecture step
These are gaps the reviewers found. They belong in the architecture proposal, not in separate decisions now:
- **API contract:**
  - **Error format:** RFC 9457 Problem Details.
  - **Optimistic locking:** a `version` field or `If-Match` header.
  - **Client code:** the reviewers disagree. The backend reviewer wants a Kotlin client generated from OpenAPI. The client reviewer prefers OpenAPI (springdoc) plus hand-written Kotlin DTOs and a CI check that catches drift. **Lean:** hand-written DTOs plus the drift check for the MVP, which means less tooling for a Kotlin beginner.
- **Review streaming:** SSE; timeouts and cancellation; a JSON schema for the summary; retry on malformed output.
- **Backend:** Spring MVC with virtual threads (verify); Spring Data JPA vs. JDBC; JSONB for the decomposition tree and answers that vary by level.
- **Content format:** YAML + JSON Schema (needs an ADR).
- **Versions:** one JDK version for the backend and the bundled runtime; pinned Spring Boot version.
- **Running locally:** config profiles (local / hosted), log file locations, structured logs with correlation IDs.
- **Client UX:** autosave (debounced draft saves) and what the UI does on a `version` conflict; Markdown for task, briefing and chat text; error states (backend down, PostgreSQL missing); dark mode, keyboard shortcuts, remembering window size.
- **Distribution:** how users get updates (manual `.dmg` vs. an in-app update check); Apple Silicon only, or Intel too (Intel macOS runners may be retired; verify).
- **CI/CD:** fork PR policy (no secrets for PRs from forks; avoid `pull_request_target`); Gradle caching and artifact retention; rolling back a bad release.
- **Mobile:** layouts for the code viewer and tree editor; the AI reviewer on mobile (ADR 0011).
