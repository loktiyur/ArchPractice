# 0011: Platform order and roadmap: macOS → hosting + accounts → Android → iOS → Windows

- **Status**: Accepted (revised after the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md))
- **Date**: 2026-12-20

## Context
The owner develops on a Mac and wants mobile before Windows. Compose Multiplatform covers all four targets from one codebase ([ADR 0002](0002-client-technology.md)).

A phone can't run the Spring Boot backend inside the app, so mobile needs the hosted backend, and with it, user accounts.

## Decision
The roadmap:
1. **macOS MVP**, for the owner's own Mac, with the backend running locally. The CI/CD pipeline comes first.
2. **Hosting + accounts:** the backend moves to the Hetzner VPS ([ADR 0007](0007-future-hosting-hetzner.md)), with user accounts and authentication (OAuth). The desktop app becomes a thin client, and the owner's local data is uploaded to their account ([ADR 0004](0004-backend-runs-locally-first.md), [ADR 0009](0009-sync-ready-data.md)).
3. **Android**
4. **iOS** (for the owner's own iPhone, [ADR 0012](0012-no-apple-developer-program.md))
5. **Windows**

Offline editing with sync is not on the roadmap until there is a real need.

## Consequences
- **The AI reviewer on mobile** is decided in [ADR 0015](0015-ai-reviewer-on-mobile.md): by default the review continues on desktop, and optionally the user's own API key is kept on the phone.
- **CI builds only the platforms of the current phase:** macOS now, with Android, iOS and Windows added in their phases. iOS builds need macOS runners (free on the public repository).
- **Shared code:** UI and client logic go in shared Kotlin Multiplatform code from the start, so each new platform is mostly a packaging step ([ADR 0014](0014-client-structure.md)).
- **Mobile layouts** for the code viewer and the decomposition editor are designed before the Android phase. Already in the MVP, the decomposition editor uses buttons and shortcuts rather than drag and drop, so it works on phones too.
