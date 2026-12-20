# 0010: Testing strategy

- **Status**: Accepted (revised after the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md))
- **Date**: 2026-12-20

## Decision

| Level | What | Tools |
|---|---|---|
| Unit | Backend logic, Level 1 grading, content parsing, summary parsing and scoring, client view models | JUnit 5, AssertJ (kotlin.test for Kotlin) |
| Integration | Backend API, repositories and Flyway migrations against **real PostgreSQL**. Content validation: every task file matches the schema, and every referenced sample codebase exists. Module boundaries (Spring Modulith `verify()`). | Spring Boot test support, Testcontainers |
| Contracts | The Kotlin client's DTOs match the backend's OpenAPI document. The Claude Code executor parses a recorded sample of CLI output. | (set in the architecture step) |
| UI | A few tests of key screens only (code viewer, decomposition editor, review chat), using a client-side fake executor | Compose UI testing |
| AI reviewer | In CI, the backend's **fake executor** with scripted answers, so tests are free, fast and repeatable | — |
| Review quality | Checked by hand, outside CI, on a small set of sample attempts with expected outcomes. Never in CI, because it uses up a Claude plan or costs money, and the answers vary. | — |
| Coverage | Reported in CI, no required minimum at first | JaCoCo (Java), Kover (Kotlin) |

Which tests run when (pre-push hook, pull request, `main`) is set in [ADR 0006](0006-testing-commits-versioning.md).

## Consequences
- Integration tests need Docker. In CI they run on Linux runners ([ADR 0005](0005-ci-cd-github-actions.md)), and locally Docker must be running.
- Compose UI tests on Linux runners may need a virtual display (xvfb) (verify).
- Executors sit behind the turn-executor interface ([ADR 0001](0001-ai-reviewer-engines.md)), so fakes replace them in tests.
