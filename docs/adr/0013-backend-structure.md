# 0013: Backend structure: a modular monolith

- **Status**: Accepted (from the [2026-12-20 plan review](../reviews/2026-12-20-plan-review.md))
- **Date**: 2026-12-20

## Context
A solo developer, one Java backend ([ADR 0003](0003-backend-language.md)), and a small user group. Separate services would add deployment and communication cost with no benefit. The template asks for the simplest style that fits.

## Decision
**One Spring Boot application in one Gradle module, split into modules by package.**

| Module | Owns |
|---|---|
| `content` | Task catalog, sample codebases, the public view of a task (hidden fields removed), loading and validating content at startup |
| `exercise` | Attempts, decomposition, solutions, twists, Level 1 grading |
| `review` | Review sessions and messages, prompt templates, the turn-executor interface and the API/fake executors, summary parsing and scoring ([ADR 0001](0001-ai-reviewer-engines.md)) |
| `identity` | The current-user provider (the default development user now, real authentication later) |
| `shared` | IDs, time, the soft-delete base, the error format |

**Allowed dependencies:**
- `review` → `exercise`, `content`
- `exercise` → `content`
- every module → `identity`, `shared`
- nothing else

**Enforced** by a Spring Modulith `verify()` test (verify which version fits our Spring Boot version). Plain ArchUnit is the fallback.

**Other rules:**
- **One Flyway migration history** for the whole backend.
- **Modules call each other only through their public API** (the top-level package). Internals live in sub-packages.

## Consequences
- A module can be split into a separate service later if a real need appears, but that is not planned.
- Persistence (Spring Data JPA or JDBC, JSONB columns), the web stack (Spring MVC with virtual threads is the lean; verify) and the error format (RFC 9457 Problem Details) are settled in the architecture step.
