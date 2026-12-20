# 0002: Client technology: Kotlin + Compose Multiplatform

- **Status**: Accepted, on condition that the spike passes (see Decision)
- **Date**: 2026-12-20

## Context
- **Platform order:** macOS → Android → iOS → Windows ([ADR 0011](0011-platform-order.md)).
- **Owner's skills:** knows Java, Python and TypeScript, and some React. Willing to learn Kotlin, which is in demand and close to Java.
- **Hardest screens:** text-heavy ones: a read-only code viewer (file tree and syntax highlighting), the decomposition tree editor, and the review chat with streamed text.

## Options
1. **Kotlin + Compose Multiplatform.**
   - For: one codebase for desktop, Android and iOS (all Stable per JetBrains' docs); Kotlin is close to Java and in high demand; the same JVM as the Java backend.
   - Against: a new language and UI framework; fewer ready-made code-viewer and editor components than on the web; larger installers (they bundle a JVM).
2. **Electron + TypeScript + React.**
   - For: uses a known language; the most mature editor and code-viewer components.
   - Against: heavy installers; only partial reuse for mobile.
3. **Tauri + TypeScript.**
   - Against: its native side is Rust, which is far from the owner's languages.
4. **Flutter (Dart).**
   - Against: a new language with narrower demand.

## Decision
Option 1: **Kotlin + Compose Multiplatform** for all clients.

**Condition: the first implementation task is a spike on the owner's Mac.** It must show all of these:
- **Code viewer:**
  - a syntax-highlighted file of about 2,000 lines scrolls smoothly;
  - a file tree of about 50 files works;
  - line numbers show;
  - text can be selected and copied.
- **Packaging:** a `.dmg` built with the backend's boot JAR inside.
- **Backend launch:** the app starts the backend as a child process, waits until it's healthy, and calls it with the Ktor client ([ADR 0004](0004-backend-runs-locally-first.md)).
- **Streaming:** a streamed (SSE) text response appears in a chat bubble.
- **Measurements:** the installer size, RAM use and startup time are recorded. The estimates are 150–250 MB, 400 MB or more, and 3–8 s.

If the code-viewer part fails or would be too costly to build, revisit this ADR and consider option 2 before building other features. If only the plumbing has problems, fix them within option 1.

## Consequences
- The owner learns Kotlin and Compose. Expect a slower start.
- macOS builds are made now with the Compose Gradle plugin's native packaging, unsigned ([ADR 0012](0012-no-apple-developer-program.md)). Windows comes in its phase.
- Client structure and libraries are in [ADR 0014](0014-client-structure.md).
