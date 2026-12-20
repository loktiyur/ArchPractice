# 0008: Storage: task content as files in the backend, user data in PostgreSQL

- **Status**: Accepted (revised after the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md))
- **Date**: 2026-12-20

## Context
There are two kinds of data:
- **Task content** (tasks, sample codebases): written by us, read-only for users, changes with releases.
- **User data** (attempts, decompositions, solutions, review conversations): written by users, linked to a user ID.

The backend runs on the owner's Mac first, then on a Hetzner VPS ([ADR 0004](0004-backend-runs-locally-first.md), [ADR 0007](0007-future-hosting-hetzner.md)).

Options considered for user data:
- **SQLite now, PostgreSQL later:** the most robust local file, but two SQL dialects.
- **H2:** the easiest to use from Spring, but less crash-safe.
- **PostgreSQL from the start.**

## Decision
- **Task content:**
  - Versioned files in the repository (the format and schema get their own ADR in the architecture step).
  - **Packaged into the backend artifact**, never into the client.
  - At startup, the backend loads and validates it with the same validator CI uses.
  - The client reads content only through the API: the task list, a task with its hidden fields removed, and the codebase file tree and files.
- **User data: PostgreSQL from the start**, so moving to hosting needs no database change. Schema changes go through **Flyway**, with one migration history for the whole backend.

## Consequences
- One SQL dialect everywhere, and integration tests run against real PostgreSQL using Testcontainers ([ADR 0010](0010-testing-strategy.md)).
- **Running PostgreSQL:**
  - **Owner's Mac (development and daily use):** Docker Compose. The owner has approved Docker on the Mac. Docker Desktop is free for personal use; check its current licence terms.
  - **Integration tests:** Testcontainers needs a running Docker engine, locally (including in the pre-push hook) and in CI (Linux runners).
  - **Other users before hosting:** not needed. The macOS build is for the owner only ([ADR 0012](0012-no-apple-developer-program.md)), and other users come with the hosted backend. **Embedded PostgreSQL is not bundled**, because it would mean native binaries for each OS, notarization and upgrade handling, all for a mode that hosting retires.
