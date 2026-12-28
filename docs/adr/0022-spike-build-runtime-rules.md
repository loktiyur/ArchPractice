# 0022: Spike, build and runtime rules

- **Status**: Accepted (2026-12-28)
- **Date**: 2026-12-28

## Context
The detailed plan for M2–M4 ([docs/plans/m2-m4.md](../plans/m2-m4.md), section 3) needed a few rules before coding starts. They concern the spike, the Mac builds, updates, the web stack, the local API protection, the JDK, packaging checks and releases. A deployment engineer, a backend architect and a Kotlin/Compose engineer reviewed them.

## Decision
1. **The spike (M2)**
   - **Where:** on a `spike/m2` branch, with one PR per part into it.
   - **No CI:** the spike branch has none. This is the only exception to "every change passes CI".
   - **Never merged:** the branch is kept as the tag `spike-m2`. Code that is reused later is copied by hand into reviewed PRs on `main`.
   - **The report:** only the go / no-go report (an ADR 0002 update) goes to `main`.
2. **The spike's red lines:** the four pass/fail checks from ADR 0002 decide. On the owner's Mac, the numbers mean no-go past any of these:
   - an installer over 350 MB;
   - an idle RSS of app + backend over 1 GB, after 2 minutes, without PostgreSQL;
   - a median warm start to "Ready" over 15 s;
   - a code-viewer scroll p95 frame time over 16.7 ms.
3. **Mac architectures: Apple Silicon and Intel.**
   - Two installers, `…-arm64.dmg` and `…-x64.dmg`, each with a runtime for its architecture.
   - The x64 build comes from an Intel runner or from an x64 JDK under Rosetta 2. M2.4 decides which.
   - The x64 build is tested under Rosetta 2.
   - Reviewed again in a year, because Apple is ending Intel support.
4. **Updates:**
   - **MVP:** manual downloads from GitHub Releases, with "Open Anyway" steps in the README, because the app is unsigned (ADR 0012).
   - **Later (M8.3):** a "new version available" notice, with no auto-install.
5. **Web stack:** Spring MVC with virtual threads.
6. **Local API protection:**
   - A plain servlet filter checks the per-launch token (constant time), `Host` (with the actual port) and `Origin` (any one is rejected).
   - `identity` sets the current user as a request attribute.
   - Spring Security comes with real accounts in M9.4.
   - Until then, the `hosted` profile refuses to start.
7. **JDK 25:** CI gets it from `actions/setup-java`; developers install Temurin 25 once. Gradle's toolchain finds it, with downloading turned off, so there is no toolchain plugin.
8. **Packaging check on PRs:** a non-required macOS job runs on PRs that touch packaging or the desktop app, plus a manual run button.
9. **The development user** is inserted at startup in `local` and `test` only, not by a migration. The Flyway history is then the same everywhere, and `hosted` never has that user. This amends [§1.9](../architecture.md#19-migrations-flyway-one-history).
10. **release-please starts in M8.4,** together with the token choice and the licence decision. M3.7 builds and dry-runs the release workflow without it.

## Options considered
- **Merging the spike into `main`:** throwaway code would become the base of the product.
- **Apple Silicon only** (the first recommendation): one runtime and half the macOS CI time. The owner chose Intel support too.
- **A universal `.dmg`:** jpackage can't build one, so it would mean merging two runtimes by hand.
- **Auto-update:** needs signing in practice.
- **WebFlux:** reactive code, and nothing here needs it.
- **Spring Security now:** more setup before there are users.
- **The foojay toolchain plugin:** one more plugin, to save a single install.
- **The development user in `V1`:** it would exist in `hosted` too.
- **release-please now:** it would open a 1.0.0 release PR at once.

## Consequences
- The macOS CI work doubles: two packaging jobs, which are free for a public repository.
- Developers need Temurin 25 installed (written in the README).
- The pre-push hook is simplified in [ADR 0006](0006-testing-commits-versioning.md) (amended the same day).
