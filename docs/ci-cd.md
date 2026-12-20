# CI/CD pipeline

The repository must have a CI/CD pipeline from the first milestone, and every change goes through it.

**Platform**: GitHub Actions ([ADR 0005](adr/0005-ci-cd-github-actions.md)). Hooks, commit convention, versioning and releases: [ADR 0006](adr/0006-testing-commits-versioning.md). Testing levels: [ADR 0010](adr/0010-testing-strategy.md).

**Platforms built**: macOS now. Android, iOS and Windows are added in that order, each in its own phase ([ADR 0011](adr/0011-platform-order.md)).

## CI (on every pull request and push)
Tests run on `ubuntu-latest` (Docker for Testcontainers). macOS runners only build the installer.
- Build all parts: the backend (Java) and the clients for the platforms of the current phase
- Run unit and integration tests
- Static analysis and formatting checks (linters, code style)
- Validate task content: every task file matches the content schema, and every referenced sample codebase exists
- Dependency vulnerability scanning and secret scanning
- Report test coverage

## CD
- Build deployable artifacts (e.g. backend container images, desktop installers, mobile builds)
- Staging: after a merge to `main`, publish a rolling `staging` pre-release with the macOS installer. Once the backend is hosted, this also deploys to a staging server.
- Production: a `vX.Y.Z` release, published only after the owner's approval in the `production` environment
- Signing and store publishing are not done now ([ADR 0012](adr/0012-no-apple-developer-program.md)), but the pipeline structure must make them easy to add

## Rules
- Secrets (API keys, signing keys, deployment credentials) live only in the CI platform's secret store, never in the repository.
- The main branch is always green: a pull request can't be merged if the pipeline fails.
- Keep the pipeline fast. Split slow jobs (e.g. mobile builds) so they don't block quick feedback.
- When a new module or component is added, add it to the pipeline too (build, tests, checks).
