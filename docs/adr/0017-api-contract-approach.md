# 0017: API contract: code-first OpenAPI, committed spec, hand-written Kotlin DTOs

- **Status**: Proposed (pending owner decision)
- **Date**: 2026-12-26

## Context
The Java backend and the Kotlin client must agree on every request and response ([API contract](../architecture/02-api-contract.md)). [ADR 0010](0010-testing-strategy.md) asks for contract tests between the API DTOs and an OpenAPI description. The team is one person, new to Kotlin, so code generation that is hard to read or debug is a real cost.

## Options
1. **Code-first, committed spec, hand-written Kotlin DTOs:**
   - The backend's Java records and controllers are the source.
   - springdoc-openapi generates the OpenAPI document. A test writes it to `api/openapi.json`, which is committed.
   - The Kotlin client has hand-written `kotlinx.serialization` classes, and contract tests check them against the committed spec.
2. **Code-first, generated Kotlin client:** as 1, but openapi-generator produces the Kotlin client and DTOs from the spec.
3. **Spec-first:** a hand-written `openapi.yaml` is the source. Java server interfaces and the Kotlin client are generated from it.

## Decision (recommended)
**Option 1.**
- **The spec is built by springdoc** (`springdoc-openapi-starter-webmvc-api`, the 3.x line for Spring Boot 4; checked in its docs). The no-UI starter is enough.
- **A backend test fetches `/v3/api-docs` and compares it with `api/openapi.json`.** CI fails if they differ. Every API change is therefore visible in the PR as a diff of `api/openapi.json`.
- **Kotlin client:** hand-written DTOs. A contract test reads `api/openapi.json` and checks that every DTO the client uses exists there with matching fields, types and required flags. The exact check (a small schema comparison, or validating recorded sample responses against the spec) is chosen in M3.
- **Errors use RFC 9457 problem details** with stable `type` URNs, as described in the API contract.

## Why not the others
- **2:** generated Kotlin is verbose and hard to read for a Kotlin beginner. It also brings a generator and its templates to maintain. The API has about 20 endpoints, which is small enough to write by hand.
- **3:** writing OpenAPI YAML by hand is slow and error-prone. Generated Spring interfaces fight with normal Spring code.

## Consequences
- `api/openapi.json` lives in the repository and changes only together with backend code. Reviewers read its diff.
- Hand-written DTOs can drift; the contract test catches that in CI.
- If the API grows a lot, or a TypeScript or other client appears, option 2 can be added later from the same committed spec.
