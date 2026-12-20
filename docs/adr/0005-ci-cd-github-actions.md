# 0005: CI/CD on GitHub Actions

- **Status**: Accepted (revised after the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md))
- **Date**: 2026-12-20

## Context
The repository is public on GitHub. GitHub-hosted standard runners are free and unlimited for public repositories, including macOS and Windows. Secret scanning, push protection, CodeQL, dependency review and Dependabot are also free for public repositories.

## Decision
Use **GitHub Actions** for CI and CD.

**Runner per job:**
- **`ubuntu-latest`:** builds, Spotless, unit and integration tests (Testcontainers needs Docker, which Linux runners have) and content validation.
- **macOS runners:** only for building the macOS installer. macOS runners probably can't run Docker (verify).

**Environments while the backend runs on the owner's Mac** ([ADR 0004](0004-backend-runs-locally-first.md)):
- **Staging:** after each merge to `main`, a rolling `staging` pre-release with the unsigned macOS `.dmg`. Nothing is deployed to a server.
- **Production:** a release tagged `vX.Y.Z`, whose installers are published only after the owner approves it in the `production` environment.

Android, iOS and Windows builds come in their phases ([ADR 0011](0011-platform-order.md)). Container builds and server deploys come once the backend is hosted ([ADR 0007](0007-future-hosting-hetzner.md)).

Details on hooks, commits, versioning and workflows: [ADR 0006](0006-testing-commits-versioning.md) and [docs/ci-cd.md](../ci-cd.md).

## Consequences
- **Everything in the repository is public,** including task content and sample codebases. Only content we may publish goes in: tasks we wrote or adapted with their sources recorded, and sample codebases that are our own or under a licence that allows it. Rubrics and reference solutions are readable by anyone ([ADR 0001](0001-ai-reviewer-engines.md)).
- **Secrets** live only in GitHub Actions secrets, scoped to an environment where possible.
- **Pull requests from forks** get no secrets. Don't use `pull_request_target`.
