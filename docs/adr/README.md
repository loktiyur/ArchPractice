# Architecture Decision Records

Each technical decision gets a short ADR in this folder, named `NNNN-short-title.md` (e.g. `0001-client-technology.md`).

Each ADR has four sections:
- **Context**: the problem and the constraints.
- **Options**: the options considered, with their trade-offs.
- **Decision**: what was chosen, and why.
- **Consequences**: what follows from the decision, good and bad.

When a decision changes, add a new ADR that supersedes the old one, and mark the old one as superseded.

## Decisions
- [0001: AI reviewer: the backend owns the review session, and pluggable turn executors run each turn](0001-ai-reviewer-engines.md)
- [0002: Client technology: Kotlin + Compose Multiplatform](0002-client-technology.md)
- [0003: Backend in Java (Spring Boot) only](0003-backend-language.md)
- [0004: Backend runs on the owner's Mac first, as a separate local process, then on a hosted server](0004-backend-runs-locally-first.md)
- [0005: CI/CD on GitHub Actions](0005-ci-cd-github-actions.md)
- [0006: Local checks, commit convention, versioning and releases](0006-testing-commits-versioning.md)
- [0007: Future backend hosting on a small Hetzner Cloud VPS](0007-future-hosting-hetzner.md)
- [0008: Storage: task content as files in the backend, user data in PostgreSQL](0008-storage.md)
- [0009: Sync-ready data rules from the start](0009-sync-ready-data.md)
- [0010: Testing strategy](0010-testing-strategy.md)
- [0011: Platform order and roadmap: macOS → hosting + accounts → Android → iOS → Windows](0011-platform-order.md)
- [0012: No Apple Developer Program; Apple builds for the owner's own devices](0012-no-apple-developer-program.md)
- [0013: Backend structure: a modular monolith](0013-backend-structure.md)
- [0014: Client structure, kept simple for a Kotlin beginner](0014-client-structure.md)
- [0015: AI reviewer on mobile: review on desktop by default, own API key optional](0015-ai-reviewer-on-mobile.md)
- [0016: Persistence with Spring Data JDBC; answers as one JSON document per attempt](0016-persistence-and-answer-storage.md)
- [0017: API contract: code-first OpenAPI, committed spec, hand-written Kotlin DTOs](0017-api-contract-approach.md)
- [0018: Content format: YAML validated by JSON Schema, one file per task, hashed snapshots](0018-content-format.md)
- [0019: Client-local state as small JSON files, no local database](0019-client-local-state.md)
- [0020: Pinned versions and the version policy](0020-versions.md)
- [0021: AI review flow: turn protocol, prompt bundle, summary scoring, template versions](0021-review-flow.md)
- [0022: Spike, build and runtime rules](0022-spike-build-runtime-rules.md)
