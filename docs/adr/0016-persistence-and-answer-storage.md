# 0016: Persistence with Spring Data JDBC; answers as one JSON document per attempt

- **Status**: Accepted
- **Date**: 2026-12-21

## Context
User data lives in PostgreSQL ([ADR 0008](0008-storage.md)) and follows the sync-ready rules ([ADR 0009](0009-sync-ready-data.md)): IDs generated on the device, optimistic locking with `version`, and the attempt as the unit of change.

The answers a user writes are:
- the decomposition tree;
- chosen options and justifications;
- decision records;
- the Type B change plan;
- the twist changes.

They change shape with the difficulty level and task type. They are always saved and read as a whole, for one attempt. Nothing in the product spec searches inside them.

The data model is in [docs/architecture.md, section 1](../architecture.md#1-data-model).

## Options
**How the backend talks to the database:**
1. **Spring Data JDBC:**
   - one aggregate maps to its tables;
   - no lazy loading or dirty checking;
   - `@Version` locking that works with IDs assigned by the client (a 0 or null version means new, checked in the Spring Data docs).
2. **JPA / Hibernate:** the most features, but hidden behaviour (lazy loading, dirty checking, merge rules for client-assigned IDs).
3. **`JdbcClient` only:** fully explicit SQL, but repetitive.

**How answers are stored:**
1. **`jsonb` on the `attempt` row**, validated by versioned JSON Schemas.
3. **JSON files on disk**, with only their path in the table.
2. **Normalized tables** (`decomposition_node`, `decision`, …).

## Decision
- **Spring Data JDBC** for normal persistence. `JdbcClient` is used for special SQL:
  - posting a review turn under a row lock;
  - inserts with `on conflict`, for safe retries;
  - list queries that select only the columns they need.
- **All answers for an attempt are one `jsonb` document,** the column `attempt.work`. It holds `decomposition`, `solution` and `twist`, and carries its own `schemaVersion`. It is validated on every write and capped at 512 KB.
- **Not files on disk.** PostgreSQL already moves large values out of the row (TOAST) and reads them only when selected. Files would lose:
  - the shared transaction;
  - the `version` conflict check;
  - one backup.

  They would also add orphan cleanup.

## Consequences
- **Each table is its own aggregate.** Spring Data JDBC deletes and re-inserts child rows when the root is saved, so append-only rows (`attempt_summary`, `review_message`) must never be child collections.
- **`version` is a primitive `long`** (0 = new). The server compares the client's version explicitly before saving.
- **`created_at`/`updated_at`** are read-only in the code and set by the database. Rows are read again after writing.
- **`jsonb` needs small custom converters** (verify the exact setup when implementing M4.1/M5.1).
- **Searching inside answers** would later need GIN indexes or a projection. It isn't needed now.
