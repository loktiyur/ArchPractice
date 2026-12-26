# 0017: API contract: code-first OpenAPI, committed spec, hand-written Kotlin DTOs

- **Status**: Proposed (pending owner decision)
- **Date**: 2026-12-26

## Context
The Java backend and the Kotlin client must agree on every request and response ([API contract](../architecture/02-api-contract.md)). [ADR 0010](0010-testing-strategy.md) asks for contract tests between the API DTOs and an OpenAPI description. The team is one person, new to Kotlin, so code generation that is hard to read or debug is a real cost.

## Options
1. **Code-first, committed spec, hand-written Kotlin DTOs:**
   - The backend's Java records and controllers are the source.
   - springdoc-openapi generates the OpenAPI document. A test writes it to `api/openapi.json`, which is committed.
   - The Kotlin client has hand-written `kotlinx.serialization` classes, checked by contract tests.
2. **Code-first, generated Kotlin client:** as 1, but openapi-generator produces the Kotlin client and DTOs from the spec.
3. **Spec-first:** a hand-written `openapi.yaml` is the source. Java server interfaces and the Kotlin client are generated from it.

## Decision (recommended)
**Option 1.**
- **The spec is built by springdoc** (`springdoc-openapi-starter-webmvc-api`, the 3.x line for Spring Boot 4; checked in its docs). The no-UI starter is enough.
- **A backend test fetches `/v3/api-docs` and compares it with `api/openapi.json`.** CI fails if they differ. Every API change is therefore visible in the PR as a diff of `api/openapi.json`.
- **A stable, exact spec:**
  - every DTO record component is annotated `@NotNull` or `@Nullable`, because springdoc doesn't mark record fields as required without annotations (checked in its docs);
  - `springdoc.writer-with-order-by-keys=true`, so the output order is stable and the drift test isn't noisy;
  - extra problem-detail fields get explicit schemas;
  - a Gradle task regenerates `api/openapi.json` (name chosen in M3).
- **`/v3/api-docs` is enabled only in the `test` profile.** Nothing else needs it, and it would otherwise be one more endpoint to protect.
- **Kotlin client:** hand-written DTOs, checked by **golden JSON**:
  - backend integration tests write sample responses for every endpoint and error type into committed files;
  - client tests decode them strictly, with `ignoreUnknownKeys = false`.

  This is simpler and stronger than comparing schemas, because it checks real responses, including nullability.
- **Errors use RFC 9457 problem details** with stable `type` URNs, as described in the API contract.

## Why not the others
- **2:** generated Kotlin is verbose and hard to read for a Kotlin beginner. It also brings a generator and its templates to maintain. The API has about 20 endpoints, which is small enough to write by hand.
- **3:** writing OpenAPI YAML by hand is slow and error-prone. Generated Spring interfaces fight with normal Spring code.

## Consequences
- `api/openapi.json` lives in the repository and changes only together with backend code. Reviewers read its diff.
- Hand-written DTOs can drift; the golden JSON test catches that in CI.
- The `work` document is validated with the same JSON Schema library as the content files ([ADR 0018](0018-content-format.md)).
- If the API grows a lot, or a TypeScript or other client appears, option 2 can be added later from the same committed spec.
