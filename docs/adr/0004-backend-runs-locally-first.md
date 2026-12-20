# 0004: Backend runs on the owner's Mac first, as a separate local process, then on a hosted server

- **Status**: Accepted (revised after the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md))
- **Date**: 2026-12-20

## Context
- Running costs must stay near zero.
- The macOS build is for the owner's own Mac ([ADR 0012](0012-no-apple-developer-program.md)).
- Mobile needs a hosted backend ([ADR 0011](0011-platform-order.md)).

## Options
1. **Hosted server from day 1.** Costs money before anyone needs it.
2. **Backend on the owner's Mac first, hosted later.** No hosting cost, and the client still talks to the backend over a real API.
3. **No backend in the first year.** Goes against [ADR 0003](0003-backend-language.md) and means a rewrite later.

Within option 2: running Spring Boot **inside** the Compose JVM brings library conflicts, a shared heap (one crash takes down both) and an artifact that differs from the hosted one. A **separate child process** avoids all three.

## Decision
Option 2, with the backend as a **separate child process**.
- **Launch:** the desktop app starts the backend's boot JAR on the bundled Java runtime.
- **Network:** it binds to `127.0.0.1` on a random free port. The port goes back to the app through a handshake (stdout or a file).
- **Startup:** the app shows a splash screen and waits for the health endpoint (`/actuator/health`), with a timeout.
- **Shutdown:** the app stops the backend when it quits, and the backend exits by itself if the app dies, so no orphan processes remain.
- **Protection:** the app generates a **new random token at each launch**. The backend rejects requests without it, and also checks the `Host` and `Origin` headers. Without this, any web page in the user's browser could call the local API.
- **Task content** is packaged into the backend artifact, not the client ([ADR 0008](0008-storage.md)).

**When the backend moves to the Hetzner VPS** ([ADR 0007](0007-future-hosting-hetzner.md)), with the accounts milestone:
- The desktop app stops starting a local backend and becomes a thin client of the hosted one, like mobile. Continuing on another device then comes for free.
- **Offline editing with sync is out of scope** until there is a real need ([ADR 0009](0009-sync-ready-data.md)).
- A one-time upload moves the local data, all owned by the default development user, into the owner's real account. Device-generated UUIDs make it safe to repeat.

## Consequences
- The client only ever uses the backend's HTTP API. The desktop module may only bundle the boot JAR, never use backend classes, and the build enforces this.
- **The same boot JAR** runs locally and, later, in a container on the server.
- The Claude Code executor runs in the client; the API and fake executors run in the backend ([ADR 0001](0001-ai-reviewer-engines.md)). The local backend never starts other programs.
- **Verify:** the Java runtime that the Compose packaging builds must include every JDK module Spring needs (e.g. `java.sql`, `java.naming`, `java.management`, `jdk.unsupported`). Startup time may be improved with CDS or Spring AOT.
- **Running PostgreSQL:** the owner runs it with Docker Compose ([ADR 0008](0008-storage.md)).
