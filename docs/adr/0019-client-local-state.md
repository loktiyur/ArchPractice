# 0019: Client-local state as small JSON files, no local database

- **Status**: Accepted (2026-12-27)
- **Date**: 2026-12-26

## Context
User data lives in the backend's PostgreSQL ([ADR 0008](0008-storage.md)), and offline editing is out of scope ([ADR 0004](0004-backend-runs-locally-first.md)). The desktop client still keeps two things of its own:
- **Settings:** the path to `claude` (per device, [architecture §6.4](../architecture/06-versions-config.md)).
- **Unconfirmed review turns:** a finished Claude Code turn must stay on the device until the backend confirms it ([ADR 0001](0001-ai-reviewer-engines.md)).

## Options
1. **Small JSON files** written with kotlinx.serialization, behind `SettingsStore` and `PendingTurnStore`. No new dependency; easy to inspect and fake.
2. **Libraries** (multiplatform-settings, SQLDelight): two new dependencies and a local schema for a handful of values.
3. **Memory only for turns:** a crash before confirmation loses an answer that used up the user's plan limits. ADR 0001 forbids it.

## Decision
Option 1. In `~/Library/Application Support/ArchPractice/`:
- `settings.json`: the `claude` path;
- `pending-turns/<turnId>.json`: one file per unconfirmed turn (`turnId`, `kind`, `expectedSeq`, `content`, `model`, `meta`, `templateVersion`, `rerunCount`), deleted once the backend confirms it.

Writes are atomic (temp file + rename). Unknown keys are ignored when reading. No secrets in these files. No local database.

## Consequences
- No new dependencies.
- Review text sits on the local disk until confirmed.
- Android and iOS implement the same interfaces later; the mobile API key uses a separate secure store ([ADR 0015](0015-ai-reviewer-on-mobile.md)).
