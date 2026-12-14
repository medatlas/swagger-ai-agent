# 0003 — In-house OpenAPI normalizer instead of Swagger Parser

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Platform architecture

## Context

Ingestion must turn each OpenAPI 3.0/3.1 document into stable, hashable capability contracts:
- parameters;
- request and response JSON Schemas;
- security requirements;
- risk hints (`x-ai-agent`).

The plan proposed Swagger Parser. On our stack (ADR 0002) it pulls swagger-core 2.x and Jackson 2, which conflicts with springdoc 3.3 (swagger-core 3 on Jackson 3) on the same classpath. We also need things Swagger Parser does not give directly:
- canonical JSON for hashing;
- JSON Schema 2020-12 output for validation;
- removal of examples and vendor extensions, so sample data never reaches the index or the model.

## Decision

Implement `OpenApiNormalizer` (`backend/.../ingestion/application`) on Jackson 3 and the Jackson 3 YAML module. It:

- **Input:** accepts JSON or YAML, OpenAPI 3.0.x and 3.1.x. Swagger 2.0 is rejected with `SPEC_INVALID`.
- **References:** resolves only local `$ref`s (`#/...`). Circular references fail the run, and recursive schemas are cut off with an open object schema. Remote or file references are rejected, so a spec cannot make the platform fetch arbitrary URLs.
- **Parameters:** merges path-level and operation-level parameters. Path parameters are always required.
- **Media types:** chooses JSON media types (`application/json`, `+json`). It falls back to `*/*` or `application/*` only when no explicit JSON type is declared, which is how Springdoc emits responses by default.
- **Schema conversion:** converts OpenAPI schemas to sanitized JSON Schema 2020-12. `nullable` becomes a type union. `example`, `examples`, `xml`, `externalDocs`, `discriminator` and every `x-*` key are stripped.
- **Unsupported operations:** skips operations without an `operationId`, or with unsupported shapes (cookie parameters, non-JSON bodies), and records a warning on the ingestion run. A duplicate `operationId` fails the whole run, because capability IDs must be unique.
- **Hashes:** computes a contract hash (method, path and schemas, in canonical JSON) and a separate semantic hash (summary, description, tags, deprecated). A wording change never creates a new executable version, and a contract change always does.
- **Risk:** sets the baseline risk from the HTTP method. `x-ai-agent` hints can raise the risk level, but never lower it.

## Consequences

- No Jackson 2 or swagger-core 2 on the classpath, and one JSON stack end to end.
- We own about 450 lines of parsing code. They are covered by `OpenApiNormalizerTest` and by `SpringdocContractTest`, which runs real Springdoc 3 output from the sample services through normalization, argument validation, response validation and redaction.
- **Not supported:** remote `$ref`s, discriminator mapping (only plain JSON Schema composition is kept), and Swagger 2.0. Services that need these must publish a bundled OpenAPI 3 document.

## Alternatives considered

- **Swagger Parser with dependency shading:** possible, but it means a fragile shaded fat dependency and two Jackson stacks.
- **openapi4j / kaizen-openapi-parser:** unmaintained or Jackson 2-based.
- **Running the parser in a separate service:** too much operational cost for the problem.
