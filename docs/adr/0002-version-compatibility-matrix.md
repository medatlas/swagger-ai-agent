# 0002 — Version compatibility matrix

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Platform architecture

## Context

Spring Boot 4 moved to Jackson 3 (`tools.jackson`) and split its starters into technology-specific modules. Spring AI 2.x is built on Boot 4. Many OpenAPI libraries still use Jackson 2, which makes mixing versions a real risk. Section 3 of the implementation plan requires the matrix to be recorded before coding.

## Decision

These versions are pinned and tested together:

| Area | Component | Version | Notes |
|---|---|---|---|
| Runtime | JDK | 21 (LTS) | Virtual threads enabled |
| Backend | Spring Boot | 4.2.0 | Modular starters (`-webmvc`, `-restclient`, `-flyway`, `-jdbc`) |
| | Spring AI | 2.1.0 (BOM) | OpenAI chat and embeddings; Qdrant vector store |
| | springdoc-openapi | 3.3.0 | Backend and sample-service API docs |
| | JSON Schema validator (networknt) | 3.0.9 | Draft 2020-12, Jackson 3 API |
| | Jackson | 3.x (Boot-managed) | YAML via `tools.jackson.dataformat:jackson-dataformat-yaml` |
| | ArchUnit | 1.5.1 | |
| | JaCoCo | 0.8.16 | 80% line gate on `domain` and `application` packages |
| | Testcontainers | 2.x (Boot-managed) | |
| Data | PostgreSQL | 17 | Flyway migrations |
| | Qdrant | 1.x (compose pins `v1.12.4`) | Optional; gRPC port 6334 |
| Identity | Keycloak | 26.x | Local and dev only; any OIDC provider in other environments |
| Frontend | Node.js | 22 LTS or newer | |
| | React | 19 | |
| | TypeScript | 6 | Strict mode, `exactOptionalPropertyTypes` |
| | Vite / Vitest | 8 / 5 | |
| | React Router | 8 | |
| | TanStack Query | 5 | |
| | oidc-client-ts / react-oidc-context | 3.x / 3.x | Authorization Code + PKCE |
| Models | Chat | `gpt-4o-mini` (default) | Any tool-calling model via `AGENT_CHAT_MODEL` |
| | Embeddings | `text-embedding-3-small` | Only when `AGENT_INDEX_PROVIDER=qdrant` |

Rules:
- **Version management:** Spring and Spring AI versions come only from the Boot parent and the Spring AI BOM. Do not override managed versions in individual dependencies.
- **Embedding model changes:** changing the embedding model or its dimension is a re-index into a new collection, never an in-place change (IMPLEMENTATION_PLAN.md §3). The model ID is stored with every index record.
- **Upgrade gate:** an upgrade of any row in this table must pass `./mvnw verify`, including the Springdoc contract test (`SpringdocContractTest`), and must update this ADR.

## Consequences

- Swagger Parser cannot be used. It requires swagger-core 2.x on Jackson 2, which conflicts with springdoc 3.3's swagger-core 3 on Jackson 3. See ADR 0003.
- Spring AI 2.1's `ChatModel.call()` does not run tools; tool execution lives in `ChatClient` advisors. Because the application owns the tool loop (plan §4), the orchestrator calls `ChatModel` directly. This is verified against the 2.1.0 API.
- Spring AI auto-configuration is switched off by default (`spring.ai.model.*=none`, `spring.ai.vectorstore.type=none`), so a missing API key or Qdrant does not stop the app from starting.
