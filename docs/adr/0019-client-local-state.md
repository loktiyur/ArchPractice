# 0019: Client-local state as small JSON files, no local database

- **Status**: Proposed
- **Date**: 2026-12-26

## Context
All user data lives in the backend's PostgreSQL ([ADR 0008](0008-storage.md)), and offline editing is out of scope ([ADR 0004](0004-backend-runs-locally-first.md)). Still, the client must keep a little state of its own:
- **Settings:** the executor choice is a client setting, not stored in the database ([architecture.md §1.1](../architecture.md#11-what-lives-where)); also the `claude` path and the turn timeouts.
- **Unconfirmed review turns:** the Claude Code executor must keep a finished turn locally until the backend confirms it ([ADR 0001](0001-ai-reviewer-engines.md)).
- **Later, on mobile:** the user's own Claude API key, in the platform's secure storage ([ADR 0015](0015-ai-reviewer-on-mobile.md)).

The client architecture is in [docs/architecture/05-client.md](../architecture/05-client.md).

## Options
1. **Small JSON files in the app's data folder**, written with kotlinx.serialization, behind two interfaces (`SettingsStore`, `PendingTurnStore`).
   - For: no new dependency; easy to read and delete by hand; trivial to fake in tests.
   - Against: we write the file handling ourselves (atomic write by temp file + rename).
2. **Libraries:** multiplatform-settings for settings, SQLDelight for pending turns.
   - For: ready-made, multiplatform.
   - Against: two new dependencies and a local schema for a handful of values.
3. **`java.util.prefs`** for settings.
   - Against: desktop only; still needs something for pending turns.
4. **Keep unconfirmed turns in memory only.**
   - Against: a crash or quit between finishing a turn and the backend confirming it loses a reviewer answer that used up the user's plan limits. ADR 0001 requires keeping it.

## Decision
Option 1 (recommended, pending owner decision).
- **Location on macOS:** `~/Library/Application Support/ArchPractice/`:
  - `settings.json`: executor, `claude` path, timeouts;
  - `pending-turns/<turnId>.json`: one file per unconfirmed turn, deleted after the backend confirms it.
- **Writes are atomic:** write a temp file in the same folder, then rename it.
- **Unknown keys are ignored when reading,** and missing ones get defaults, so older and newer app versions can share the files.
- **Secrets never go in these files.** On mobile the API key goes through a separate `SecretStore` (Keystore / Keychain), per ADR 0015.
- **No local database.** If offline editing ever comes back, it gets its own ADR.

## Consequences
- No new dependencies.
- Pending turn files contain review text, which is user data on the local disk. They are deleted once confirmed.
- Android and iOS implement the same two interfaces later (app-private files).
- Window size and position (M8.3) can be added to `settings.json`.
