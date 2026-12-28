# 0006: Local checks, commit convention, versioning and releases

- **Status**: Accepted (revised after the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md); the `pre-push` hook amended on 2026-12-28, [ADR 0022](0022-spike-build-runtime-rules.md))
- **Date**: 2026-12-20

## Context
Owner's requirements:
- **Before pushing:** run the tests of the changed parts locally, including their integration tests.
- **Code conventions:** checked automatically.
- **Commit messages:** standardized (Conventional Commits).
- **Versions and releases:** the project has them.
- **Merging to `main`:** the whole test suite runs.
- **Pull requests:** every change goes through one, the owner's included.

Everything should avoid extra runtimes (no Node.js or Python just for tooling) and cost nothing.

## Decision

### 1. Local git hooks (no extra tools)
- Hooks live in `.githooks/`. A Gradle task, `installGitHooks`, sets `core.hooksPath` once after cloning.
- **`commit-msg` hook:** rejects messages that don't follow Conventional Commits.
- **`pre-push` hook:**
  - First checks that Docker is running (`docker info`). If not, it fails with a clear message.
  - Finds the commits being pushed. For a new branch, it compares against the merge-base with `origin/main`.
  - Runs `./gradlew spotlessCheck check`. **Amended (2026-12-28):** Gradle's up-to-date checks skip modules whose inputs didn't change, and rerun the tests of every module that depends on a changed one, so no script maps files to modules. Content and API files are declared as inputs of the backend tests.
  - A push that changes only Markdown or `docs/**` skips Gradle.
- The Gradle build cache is enabled.

### 2. Commit convention
- **Conventional Commits:** `feat`, `fix`, `perf`, `refactor`, `docs`, `test`, `build`, `ci`, `chore`, `style`, `revert`. A breaking change is marked with `!` or a `BREAKING CHANGE:` footer.
- **One script, `scripts/check-commits.sh`,** is used by the local hook and by CI. CI checks every commit in a pull request, plus the PR title (squash merges use the title as the commit message).

### 3. Code conventions
- **Spotless,** with ktlint for Kotlin and google-java-format for Java. `spotlessCheck` is part of `check`. detekt may be added later.

### 4. Versioning
- **One product version for the whole repository** (all parts ship together), following SemVer:
  - `fix`/`perf` bump PATCH.
  - `feat` bumps MINOR.
  - a breaking change bumps MAJOR.
- **Content files** carry their own `schemaVersion` field, which CI checks. Content has no separate release track.
- **Installer version numbers** can only be plain numbers, and macOS installers need MAJOR > 0 (verify; this may be a jpackage rule). So:
  - Installers always use the plain `X.Y.Z` version.
  - The first release is **`1.0.0`**.
  - Staging labels appear only in file names, e.g. `ArchPractice-1.2.0-staging.<run>.dmg`.

### 5. Releases
- **release-please** (a GitHub Action, no local install):
  - Keeps an open release PR with the next version and the CHANGELOG.
  - Merging that PR creates the `vX.Y.Z` tag.
  - It runs with `skip-github-release` set (verify the option), so a GitHub Release appears only after approval.
  - It needs a **fine-grained personal access token or a GitHub App token** (in GitHub secrets). With `GITHUB_TOKEN`, its PR gets no checks and its tag doesn't start other workflows.
- **`release.yml`:**
  - Runs only on tags matching `v[0-9]+.[0-9]+.[0-9]+`.
  - Uses the `production` environment, which requires the owner's approval and deploys from `main` only.
  - After approval: builds the installers and creates the GitHub Release with them attached.
- **Staging:** never creates `v*` tags. `main.yml` recreates a rolling `staging` pre-release each run, so old and new files don't mix.
- **Rollback:** re-publish the previous release's installers. Database migrations are forward-only, so a fix ships as a new PATCH release.

### 6. Workflows and repository settings

| Workflow | Runs on | Runner | What it does |
|---|---|---|---|
| `pr.yml` | pull requests | ubuntu | commit and PR-title check, `spotlessCheck`, **full** `check` |
| `main.yml` | push to `main` | ubuntu + macOS | full test suite (ubuntu), macOS `.dmg` (macOS), rolling `staging` pre-release |
| `release-please.yml` | push to `main` | ubuntu | maintains the release PR |
| `release.yml` | `vX.Y.Z` tags | ubuntu + macOS | gated by `production`; builds and publishes the release |
| `codeql.yml`, `dependency-review.yml` | PRs and schedule | ubuntu | security scanning |

- **Ruleset on `main`:**
  - pull request required
  - the `pr.yml` checks must pass
  - linear history; squash merge using the PR title
  - no force push, no deletion
  - applies to admins too
- **Ruleset on `v*` tags:** restrict who can create them.
- **Least privilege:** each workflow defaults to `permissions: contents: read`, and jobs widen only what they need. Pin third-party actions to commit SHAs.
- **Free for public repositories:**
  - secret scanning and push protection on;
  - Dependabot for Gradle and GitHub Actions.

## Consequences
- Local hooks catch most problems before a push, and CI runs everything again, so a skipped hook (`--no-verify`) can't break `main`.
- **Docker** must be running to push changes that affect modules with integration tests.
- **Solo approval:** on a personal repository the owner can probably approve their own `production` deployment (verify). The gate is a deliberate click, not a second reviewer.
- **Windows (later):** staging installers that share a version number may not upgrade in place. Reinstall them when that happens.
