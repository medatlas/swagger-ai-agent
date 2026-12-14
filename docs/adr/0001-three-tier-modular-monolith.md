# 0001 — Three tiers; the application tier is a modular monolith

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Platform architecture

## Context

The platform discovers enterprise APIs, governs them and lets an LLM call approved operations on behalf of users. That puts security-critical rules in one place: authorization, version pinning, destination control, redaction and audit. The pilot team is small, and the scope is three services with read-only operations.

We need:
- clear separation between UI, business logic and data;
- boundaries that stop the model-facing code from bypassing governance;
- a design that can be split later without a rewrite.

## Decision

1. **Three tiers.**
   - **Presentation:** a React SPA in `frontend/`.
   - **Application:** a Spring Boot service in `backend/`.
   - **Data:** PostgreSQL is authoritative. Qdrant is an optional, rebuildable index.

   Each tier talks only to the tier below it. The SPA calls only the backend's `/api/v1`. Only the backend touches data stores, model providers and target services.
2. **The application tier is one deployable** with package-level modules under `com.swaggeraiagent`:
   - `discovery`, `ingestion`, `registry`, `indexing`, `retrieval`, `orchestration`, `execution` and `governance`;
   - `shared`, a framework-free kernel;
   - `web`, the inbound REST adapters;
   - `bootstrap`.
3. **Each module has the same layers:**
   - `api`: published facades and records;
   - `application`: use cases and outbound ports;
   - `domain`: framework-free model and invariants;
   - `infrastructure`: adapters.
4. **ArchUnit tests enforce the boundaries in `./mvnw verify`:**
   - domain code has no framework dependencies;
   - application code does not use web, JDBC, Spring AI or `java.net.http`;
   - modules interact only through `api` packages;
   - `web` and `bootstrap` use only `api` packages;
   - `shared` depends on no module;
   - there are no cycles between modules;
   - `java.net.http` appears only in the execution and ingestion infrastructure.

## Consequences

- One build, one deployment and one transaction boundary. Ingestion writes the registry and the index outbox atomically, with no distributed transaction.
- The model-facing orchestration module can reach target services only through `execution.api.ToolExecutor`. That executor always applies policy, validation, quotas, redaction and audit, and the build fails if this rule is broken.
- Ingestion and chat share a process. To isolate them, run separate deployments of the same image with different settings (see DEPLOYMENT.md §7). A code split is not needed.
- Splitting a module into its own service later means replacing its `api` facade with a remote client. Callers do not change.

## Alternatives considered

- **Microservices per module.** Rejected for the pilot. The extra network hops, distributed transactions between the registry and the outbox, and operational cost bring no benefit at three services.
- **Maven multi-module build.** This would give compile-time boundaries, but it adds build complexity now. ArchUnit gives equivalent enforcement in CI, and the package layout makes a later split mechanical.
- **Spring Modulith.** A good fit, but ArchUnit rules are explicit and have no runtime footprint. We can revisit this when we need event publication or module documentation.
