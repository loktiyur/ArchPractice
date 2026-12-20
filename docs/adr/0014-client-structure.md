# 0014: Client structure, kept simple for a Kotlin beginner

- **Status**: Accepted (from the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md)). The libraries are confirmed in the spike ([ADR 0002](0002-client-technology.md)).
- **Date**: 2026-12-20

## Decision

### Modules (one Gradle monorepo)
- `backend/`: Java, Spring Boot ([ADR 0013](0013-backend-structure.md)).
- `client/shared`: Kotlin Multiplatform code shared by all clients: UI screens, view models, the API client and DTOs.
- `client/desktopApp`:
  - the desktop entry point;
  - the backend launcher (a child process, [ADR 0004](0004-backend-runs-locally-first.md));
  - the Claude Code turn executor ([ADR 0001](0001-ai-reviewer-engines.md));
  - packaging.
- **Later:** `client/androidApp` and `iosApp/` (Xcode).

The desktop module only bundles the backend's boot JAR as a resource. It must never use backend classes, and Gradle enforces this. No feature modules yet.

### Pattern
- **One `ViewModel` per screen** (JetBrains' multiplatform lifecycle-viewmodel; verify). It exposes a `StateFlow<UiState>` (an immutable data class) plus plain functions for user actions.
  - Compared to React: the state is like `useState`, and `collectAsState()` is the subscription.
- **Dependencies** are passed through constructors by hand, with no DI framework yet.
- **Navigation:** a simple screen stack (a sealed class) for the desktop MVP. No Decompose, Voyager or MVI frameworks for now.
- **The review chat** uses a client-side `ReviewSession` that returns `Flow<ReviewEvent>`. Screens don't care which executor produces the events.

### Libraries to check in the spike
All need their current version and maintenance verified.
- **HTTP:** Ktor client with kotlinx.serialization, plus Ktor's SSE support. Engines: OkHttp or CIO on desktop and Android, Darwin on iOS.
- **Syntax highlighting:** SnipMeDev "Highlights" or "KodeView". The fallback is a small hand-written tokenizer producing `AnnotatedString` for Java, Python and TypeScript.
- **Trees** (file tree, decomposition): built by hand on a `LazyColumn` with indentation and expand/collapse.
- **Markdown** (task, briefing and chat text): mikepenz "multiplatform-markdown-renderer".

### UX rules that affect shared code now
- **Decomposition editor:** buttons and keyboard shortcuts for indent, outdent and move up/down, not drag and drop, so it works on phones too.
- **Autosave:** drafts save automatically after a short pause in typing. On a `version` conflict, the UI warns the user instead of overwriting.

## Consequences
- The owner learns a small, standard set of patterns before any framework.
- If the shared code gets complex, a DI or navigation library can be added later through its own ADR.
