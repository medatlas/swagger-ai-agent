# Swagger AI Agent — Implementation Plan

## 1. Objective

Build a governed platform that:

- discovers Spring Boot services through their OpenAPI documents;
- makes each API operation searchable as a separate capability;
- lets a Spring AI orchestrator choose and call approved operations on behalf of an authenticated user.

The pilot uses three representative services and read-only operations. Write operations come later, and only after identity, policy, approvals and audit controls have been shown to work.

The design follows the *Swagger AI Agent* architecture document:

- PostgreSQL is the authoritative capability registry.
- A vector database is a derived semantic index that can be rebuilt.
- A deterministic execution engine, not the model, validates and calls registered operations.
- The LLM is an untrusted planner, never a security authority.
- APIs are tools, not agents. Existing controllers need no mandatory changes.

### 1.1 Pilot scope and non-goals

| In scope (pilot) | Out of scope until justified by pilot evidence |
|---|---|
| 3 services; curated read-only operations (risk level 1) | Write operations (risk levels 2–3) before Phase 5 |
| Scheduled ingestion plus manual trigger | Kafka and event-driven discovery, outbox fan-out |
| Hybrid domain and dynamic agent orchestration | One agent per service or per endpoint |
| React chat UI; admin approval through a secured API | Full admin console, MCP gateway, graph database, workflow engine |
| Single modular Spring Boot deployable | Microservice split of the platform itself |

## 2. Three-tier architecture

The system is built as three tiers with strict dependency direction. Each tier talks only to the tier directly below it, through an explicit contract.

```text
┌──────────────────────────────────────────────────────────────────────────┐
│ TIER 1 — PRESENTATION                                                    │
│  frontend/ : React + TypeScript SPA (chat, evidence, admin review views) │
│  Talks only to the Tier 2 REST API (OpenAPI-described, OIDC bearer)      │
└───────────────────────────────▲──────────────────────────────────────────┘
                                │ HTTPS / JSON, versioned /api/v1, SSE for progress
┌───────────────────────────────┴──────────────────────────────────────────┐
│ TIER 2 — APPLICATION (Spring Boot modular monolith)                      │
│  web adapters → module api → application (use cases) → domain            │
│  Modules: discovery · ingestion · registry · indexing · retrieval ·      │
│           orchestration · execution · governance · observability         │
│  Sole owner of all data access and of all calls to target services      │
└───────┬───────────────────────┬───────────────────────────┬──────────────┘
        │ JDBC (Flyway schema)  │ Spring AI VectorStore     │ JDK HttpClient (allowlisted)
┌───────▼──────────┐   ┌────────▼─────────┐   ┌─────────────▼──────────────┐
│ TIER 3 — DATA    │   │ TIER 3 — DATA    │   │ INTEGRATION BOUNDARY       │
│ PostgreSQL       │   │ Qdrant           │   │ Target Spring services,    │
│ registry, audit, │   │ derived semantic │   │ OIDC provider, LLM and     │
│ approvals, state │   │ index (rebuildable)│ │ embedding providers        │
└──────────────────┘   └──────────────────┘   └────────────────────────────┘
```

### 2.1 Tier rules (enforced, not advisory)

1. **Presentation** holds no business rules, no credentials other than the user's own OIDC session, and no direct access to data stores, LLM providers or target services. It renders server-provided state and evidence only.
2. **Application** is the only tier that reads or writes PostgreSQL and Qdrant, calls LLM or embedding providers, or calls target services. All authorization, validation, policy and budget decisions happen here.
3. **Data** stores are private to the application tier. Each store is owned by exactly one module, and other modules reach that data through the owning module's interface, never through shared tables or repositories.
4. Target services, model providers and the identity provider are **external integrations**. They are reached only through ports (interfaces) in the application tier, with adapters in `infrastructure` packages.

### 2.2 Layering inside the application tier

Every backend module uses the same internal layering (ports and adapters). Dependencies point inward:

| Layer (package) | Contains | May depend on | Must not depend on |
|---|---|---|---|
| `api` (published module API) | Facade interfaces and immutable records other modules and `web` may use (`CapabilityRegistry`, `ToolExecutor`, `CapabilityView`) | `shared` | the module's `application`, `domain`, `infrastructure` |
| `application` | Use-case services implementing the `api` facades, transactions, outbound ports (`HttpInvoker`, `VectorIndexPort`, `AgentModelPort`) | own `api` and `domain`; other modules' `api`; `shared` | Spring AI, JDBC, `spring-web`, servlet API, `java.net.http` |
| `domain` | Entities and value objects (`Capability`, `ServiceSource`, `CapabilityId`, `RiskLevel`) with their invariants | JDK and `shared` only | Spring, Jackson, Spring AI |
| `infrastructure` (outbound adapters) | JDBC repositories, JDK `HttpClient` invoker, Spring AI chat and vector-store adapters, schedulers | `application` ports, `domain` | `web` |

Inbound HTTP lives in a separate top-level `web` package (controllers, DTOs, security, problem details). It depends only on module `api` packages. `bootstrap` (demo seeding) follows the same rule.

Cross-module calls go only through a module's `api` package. Seven ArchUnit rules enforce these boundaries in `./mvnw verify`, so a layering violation fails the build (`backend/src/test/java/.../architecture/ArchitectureTest.java`).

### 2.3 Backend modules

| Module | Responsibility | Owns (Tier 3) | Key ports |
|---|---|---|---|
| `service-discovery` | Administrator-registered sources; later K8s, Eureka, Consul and CI/CD events | `service_source` | `DiscoverySource` |
| `openapi-ingestion` | Fetch `/v3/api-docs`, `/v3/api-docs.yaml`, `/v3/api-docs/{group}`; parse, resolve `$ref`, normalize, hash, diff | `ingestion_run`, `spec_snapshot` | `SpecFetcher`, `SpecParser` |
| `capability-registry` | Versioned capability contracts, lifecycle, approval state, runtime health | `capability`, `capability_version`, `approval` | `CapabilityRepository` |
| `capability-indexing` | Semantic documents, embeddings, upsert/delete and reconciliation of the index | Qdrant collection | `EmbeddingPort`, `VectorIndexPort` |
| `capability-retrieval` | Hybrid search, authorization and version filters, reranking, retrieval evidence | — (reads index plus registry API) | `VectorSearchPort`, `Reranker` |
| `agent-orchestration` | Domain profiles, bounded tool selection, application-controlled tool loop, clarification, evidence | `conversation`, `execution_trace` | `ChatModelPort`, `ToolCallbackFactory` |
| `tool-execution` | Argument validation, safe HTTP serialization, destination allowlist, identity propagation, response validation and redaction | `execution_attempt` | `HttpInvoker`, `CredentialResolver` |
| `security-governance` | Policy decisions, risk levels, quotas, approvals bound to arguments, audit | `audit_event`, `policy` | `PolicyDecisionPoint` (OPA-ready) |
| `observability` | Metrics, traces, correlation IDs, structured logs | — | — |
| `platform-api` | Public REST API for the SPA and administrators; DTOs; error model | — | — |
| `shared-kernel` | Shared IDs, value types, error codes; framework-free | — | — |

Keep `domain` and `application` code independent of Spring AI so that model providers, vector stores and policy engines can change without affecting capability identity or authorization rules.

As built, each module is a Java package under `com.swaggeraiagent` in one Maven project: `discovery`, `ingestion`, `registry`, `indexing`, `retrieval`, `orchestration`, `execution`, `governance` and `shared` (the shared kernel). `platform-api` is the `web` package. Observability is cross-cutting: correlation-ID filter, ECS JSON logs, and Actuator with Prometheus. ArchUnit enforces the package boundaries. Splitting into Maven modules later is a mechanical change.

### 2.4 Main flows across tiers

**Runtime request (read-only):**

1. The SPA sends the user message with an OIDC token.
2. `platform-api` authenticates the user and resolves tenant and roles.
3. `capability-retrieval` returns a bounded set of candidates filtered by tenant, permission, active, approved and current-version.
4. The registry loads the exact contracts.
5. `ToolCallbackFactory` builds the Spring AI tools.
6. The orchestrator runs an application-controlled loop. On every proposed call it validates arguments, checks policy, budget and version, then executes, then validates and redacts the response.
7. The answer is returned with evidence (service, operation and version used).
8. Progress events stream to the SPA. The trace and correlation IDs are persisted.

**Ingestion:**

1. A scheduled or manual trigger fetches the spec. A failure keeps the last known-good state.
2. The spec is parsed and normalized; content hashes are computed and diffed against the registry.
3. New, changed and removed versions are written transactionally together with an index-sync record.
4. The indexer re-embeds only the changed semantic content.
5. Newly added or changed capabilities stay non-executable until approved.

## 3. Technology choices

| Area | Choice |
|---|---|
| Runtime | Java 21 (LTS), Spring Boot 4.2; one Maven project with package-level modules enforced by ArchUnit (ADR 0001) |
| Agent | Spring AI 2.1 `ChatModel` called directly (its `call()` does not execute tools; tool execution lives in `ChatClient` advisors, which are not used), provider-neutral `EmbeddingModel`, tool definitions built per request. Framework-internal tool auto-execution is disabled so the application owns the loop. Exact APIs are verified against the pinned release. |
| OpenAPI | In-house Jackson 3 normalizer for OpenAPI 3.0/3.1 JSON/YAML (local `$ref`s only; ADR 0003), with JSON Schema 2020-12 validation (networknt) for arguments and responses |
| Registry | PostgreSQL with Flyway migrations; JDBC or JPA restricted to `infrastructure` |
| Semantic index | Qdrant through Spring AI `VectorStore`, with provider-specific hybrid search behind `VectorSearchPort`. pgvector is an allowed alternative. |
| Execution | JDK `HttpClient` with connection and read timeouts, response-size limits, and redirects never followed |
| Security | Spring Security resource server (OIDC/OAuth2), token exchange or on-behalf-of for downstream calls, policy engine port (in-process first, OPA optional) |
| Resilience | Pilot: timeouts, an in-process per-service circuit breaker and sliding-window quotas; no retries. Resilience4j is the upgrade path when distributed limits or bulkheads are needed. |
| Observability | Micrometer, OpenTelemetry traces, structured JSON logs with correlation IDs |
| Presentation | React 19 + TypeScript (strict), Vite, TanStack Query, React Router, `react-oidc-context` (Authorization Code + PKCE). The typed API client is hand-written in `frontend/src/api` and can later be generated from the backend's OpenAPI document. |
| Local and dev environment | Docker Compose for PostgreSQL, Qdrant, an OIDC provider and the three sample services; Testcontainers in tests |
| Deferred | MCP gateway, Neo4j graph, Kafka and outbox fan-out, Temporal or Camunda, admin console, `spring-ai-capability-starter` |

Record the compatibility matrix (Spring Boot, Spring AI, PostgreSQL, Qdrant, model and embedding provider) in an ADR before coding. Store the embedding model ID and dimension with every index record, and treat a model change as a full re-index into a new collection followed by an alias switch, never an in-place mutation.

## 4. Core data and execution invariants

1. A capability has a stable ID (`service.operationId`). Each operation version is immutable and derived from a hash of the normalized contract.
2. PostgreSQL is authoritative for endpoint, method, parameter and body schemas, response schema, auth requirements, lifecycle, approval, risk level and policy. Vector records hold only searchable text and filter metadata (`capabilityId`, `version`, `domain`, `operationType`, `active`).
3. A capability can be offered for execution only if it is active, approved, healthy and its registry version equals the retrieved index version.
4. OpenAPI describes a contract, not business authorization. Service-side authorization and validation stay mandatory.
5. The model may propose a tool and arguments. Application code validates authorization, version, schema, destination, policy, budget and approval before any request is sent.
6. User and tenant identity is enforced in both retrieval and execution. Secrets, tokens and sensitive examples are never embedded, logged or returned to the model.
7. OpenAPI descriptions, examples and tool responses are untrusted input. They are delimited and treated as data, never as instructions.
8. Execution has bounded steps, wall-clock time, response size and token budget. Retries are allowed only where the operation is verified idempotent.
9. Risk follows business semantics, not HTTP method:

| Level | Meaning | Policy |
|---|---|---|
| 1 | Read-only | Execute when authorized; protect sensitive data |
| 2 | Low-risk write | Policy checks; reversible operations only |
| 3 | Business-critical write | Explicit approval bound to exact arguments; verified preconditions |
| 4 | Restricted | Deny by default |

### 4.1 Ingestion change handling

| Event | Platform behavior |
|---|---|
| New service or operation | Register version with status `PENDING_APPROVAL`; index it as non-executable |
| Description changed only | New semantic document and re-embed; contract version unchanged |
| Schema changed | New contract version; requires re-approval; old version is non-executable |
| Breaking change | Same as schema change, plus invalidating in-flight plans and conversations that reference the old version |
| Deprecated or removed | Mark `DEPRECATED` or `REMOVED`; disable execution; remove from the index |
| Spec unreachable or invalid | Record a failed run and raise an alert; keep the last known-good state |
| Service unavailable at runtime | Track health separately from the contract; exclude from tool sets while unhealthy |

## 5. Engineering standards

These standards apply to every phase and are part of the definition of done.

### 5.1 Design and code

- SOLID principles, small cohesive modules, and constructor injection only (no field injection).
- Immutable domain value objects (Java `record`s) and explicit domain types instead of primitive strings and maps.
- No business logic in controllers, repositories or React components.
- Sealed result types or domain exceptions for expected failures, mapped once at the API edge. No silent catch-and-continue.
- Configuration goes through typed `@ConfigurationProperties` that are validated at startup. Secrets come from a secrets manager and never from the repository.
- Formatting and static analysis are enforced in CI: Spotless, Checkstyle or Error Prone, SpotBugs, and ESLint plus Prettier for the frontend.
- Architecture decisions are recorded as ADRs in `docs/adr/`. Any change to a tier or layer rule requires an ADR.

### 5.2 API (Tier 1 ↔ Tier 2)

- Contract-first: the platform's own OpenAPI document is versioned, linted (for example with Spectral) and used to generate the TypeScript client.
- URI versioning (`/api/v1`). Breaking changes require a new version.
- Errors use RFC 9457 Problem Details with stable error codes and a correlation ID. No stack traces or internal details are returned.
- Pagination, input size limits and validation (Bean Validation) on every endpoint. `Idempotency-Key` is required on state-changing admin endpoints.
- Progress events use Server-Sent Events. Model reasoning is never streamed.

### 5.3 Data (Tier 2 ↔ Tier 3)

- All schema changes go through forward-only Flyway migrations reviewed with the code. No manual DDL.
- Transactions are defined in application services, not in controllers or repositories.
- Optimistic locking on registry aggregates. Unique constraints enforce capability ID and version invariants at the database level.
- The vector index is rebuildable from the registry at any time, and a rebuild job is tested in CI.
- Audit events are append-only, with defined retention and PII classification per column.

### 5.4 Testing

| Level | Scope | Tooling |
|---|---|---|
| Unit | Domain and application logic, no Spring context | JUnit 5, AssertJ, Mockito |
| Architecture | Tier and layer rules, module boundaries, no cycles | ArchUnit / Spring Modulith |
| Integration | Repositories, Qdrant adapter, HTTP executor | Testcontainers (PostgreSQL, Qdrant), WireMock |
| Contract | Platform API vs. generated client; sample-service specs | OpenAPI diff / consumer contract tests |
| Security | AuthN/AuthZ, tenant isolation, SSRF/allowlist, prompt injection fixtures | Spring Security Test, custom suites |
| Evaluation | Retrieval recall@k/precision@k, tool selection, argument accuracy | Versioned eval dataset and harness |
| Frontend | Components, accessibility, end-to-end chat flows | Vitest, Testing Library, Playwright, axe |

Quality gates: line coverage of at least 80% on `domain` and `application` code (target agreed in Phase 0), zero critical static-analysis findings, and every test level green before merge.

### 5.5 Security engineering

- Threat model (STRIDE) maintained from Phase 0 and updated each phase.
- Least-privilege credentials per target service, with scoped and short-lived downstream tokens.
- SSRF protection: destinations come only from the registry allowlist. Redirects outside it are blocked, and private-range addresses are rejected unless allowlisted.
- Dependency and container scanning, a generated SBOM, and secret scanning in CI.
- Logs are redacted by default. Prompts and tool payloads are stored only when classification allows it.

### 5.6 Observability and operations

- Every request carries a correlation ID from the SPA through orchestration, each tool call and each downstream request.
- Metrics: ingestion freshness, index drift, retrieval latency, tool outcomes by capability, token usage and cost, p50/p95 end-to-end latency.
- Health probes per tier. Alerts have owners and runbooks.

### 5.7 Presentation tier

- TypeScript `strict`, feature-based folder structure, and a typed API client only (no hand-written fetch calls to the backend).
- Server state through a query library (for example TanStack Query). No secrets or tokens in local storage. PKCE plus in-memory tokens or a BFF cookie pattern, decided by ADR.
- WCAG 2.2 AA accessibility. Clear loading, clarification, partial-failure and error states.
- Evidence panel shows the service, operation, version and timestamp for each tool used. Raw sensitive payloads are never shown.

### 5.8 Delivery

- Trunk-based development with short-lived branches, mandatory code review, and CI on every pull request covering build, tests, architecture rules, linters and scans.
- One versioned container image per backend deployable and one static bundle for the SPA. Environment configuration is externalized.
- Deployment profiles (`ingestion`, `runtime`) let ingestion and runtime scale separately later without code changes.

## 6. Delivery phases

Effort ranges assume a small team, usable OpenAPI specifications, and access to representative services and identity infrastructure. They are indicative, not commitments.

### Phase 0 — Decisions, foundations and baseline (1–2 weeks)

**Work**
- Select three services and read-only operations with clear owners and useful descriptions.
- Confirm OpenAPI URLs and their authentication, environments, destination allowlist, identity propagation pattern, tenant model and data classification.
- Choose model and embedding providers, deployment approach for Qdrant and PostgreSQL, and supported dependency versions.
- Define capability ID and version rules, approval ownership, audit retention and the risk taxonomy (§4).
- Create the repository skeleton:
  - three-tier layout and a modular build (package modules with ArchUnit, ADR 0001);
  - ArchUnit rules;
  - CI pipeline with quality gates;
  - Docker Compose environment;
  - ADR template and initial ADRs (tiers and layering, compatibility matrix, token handling, error model).
- Build a sanitized evaluation dataset: queries mapped to the expected operations and arguments.

**Exit criteria**
- ADRs approved. CI fails on an intentional layering violation.
- All three services are reachable in a non-production environment and their specs can be fetched safely.
- Security and service owners approve the read-only pilot scope. Numeric evaluation thresholds are agreed.

### Phase 1 — Registry and OpenAPI ingestion (2–4 weeks)

**Work**
- Registry schema and migrations; `domain` model for capability, version, lifecycle and approval.
- Administrator-controlled service sources (base URL, spec path or group, credential reference).
- Fetch, parse, resolve references and normalize each operation. Capture parameters, schemas, security requirements, tags, deprecation, servers and the source hash.
- Idempotent reconciliation following §4.1, producing a reviewable diff per ingestion run.
- Admin REST endpoints for listing diffs, approving and rejecting, protected by an admin role and audited.

**Exit criteria**
- Repeated ingestion is idempotent. Added, changed and removed operations appear in the diff.
- An invalid or unreachable spec fails visibly and never replaces the last known-good state.
- Tests cover `$ref` resolution, duplicate or missing operation IDs, schema changes, deprecation and removal, and concurrent runs.

### Phase 2 — Operation-level semantic retrieval (2–3 weeks)

**Work**
- One semantic document per operation, built from summary, description, tags and domain metadata. Reviewed synonyms are stored as non-authoritative hints.
- Index sync driven by registry change records: upsert, delete, retry, and periodic full reconciliation.
- Hybrid retrieval (vector plus keyword where supported) with tenant, permission, active, approved and version filters, followed by reranking.
- Retrieval returns capability references and evidence only, never endpoint details from the index.

**Exit criteria**
- Automated checks show that no secrets or sensitive examples are indexed.
- Stale, unapproved, deprecated, unhealthy or unauthorized results are never returned as executable candidates.
- Baseline recall@k and precision@k are reported against the Phase 0 dataset.

### Phase 3 — Governed single-operation execution (3–5 weeks)

**Work**
- Registry-backed `ToolCallbackFactory` that produces names, descriptions and JSON schemas for a bounded, authorized set of tools.
- Deterministic argument validation and serialization for path, query, header and body parameters.
- Destination resolution only from the registry, with redirects restricted to the allowlist and identity propagated through the chosen OIDC pattern.
- Response status and schema validation, field redaction, normalized errors, and an audit record for every attempt.
- Per-user and per-service quotas, timeouts, response-size limits, circuit breakers, and retries only for idempotent operations.

**Exit criteria**
- Authorized read-only calls work end to end for each pilot service.
- Invalid arguments, stale versions, disallowed destinations, authorization failures, timeouts and malformed responses all fail closed with observable errors.
- Tests show that model output cannot reach an unregistered endpoint or bypass service authorization.

### Phase 4 — Orchestration, chat UI and pilot (3–5 weeks)

**Work**
- Hybrid agent model: domain profiles (instructions, vocabulary, policy boundaries) combined with dynamic retrieval of a bounded tool set per request. No per-endpoint agents.
- Application-controlled tool loop with maximum steps, deadline and token budget, and deterministic result handling.
- Validated cross-operation parameter mappings (for example `customerId` produced by one operation and required by the next), seeded from OpenAPI Links and schemas and confirmed by owners. Matching field names alone is not sufficient.
- Clarification when entity resolution is ambiguous. "Latest" and similar terms are resolved from reliable fields.
- Conversation memory kept separate from durable execution state and traces.
- React chat UI: history, composer, streamed progress, clarification prompts, expandable evidence, and accessible error states. Read-only for the pilot.
- Evaluation harness covering tool selection, argument accuracy, task completion, latency, cost and refusals. Pilot with real users on non-production data.

**Exit criteria**
- Multi-step read-only tasks run only through approved tool callbacks and stay within budget.
- Users can complete the supported tasks from the UI and inspect the source operations.
- Evaluation meets the Phase 0 thresholds, and every failure can be attributed to retrieval, planning, validation, execution or the source API.
- Dashboards and alerts cover ingestion freshness, index drift, execution outcomes, latency and cost.

### Phase 5 — Security hardening and controlled writes (4–8 weeks)

**Work**
- Complete the threat model and run security tests: prompt injection in descriptions and responses, cross-tenant isolation, data leakage, replay, and denial-of-service limits.
- Assign risk levels 2–4 based on business semantics, with owner-provided permissions, preconditions, verified idempotency and compensation guidance.
- Approvals bound to the exact capability version and canonical arguments. Authorization and preconditions are re-checked immediately before execution.
- Durable approval and execution state, audit retention, runbooks and incident response procedures.

**Exit criteria**
- Writes are disabled by default and cannot proceed without explicit approval and all required policy checks.
- Tests show that unauthorized actions are denied, approvals cannot be reused with changed arguments, and duplicate or retried requests are handled safely.
- Security, legal/privacy and service owners approve production rollout.

### Phase 6 — Ecosystem extensions (prioritized separately)

Add these only when usage justifies them, and keep the same tier, layer and governance rules:

- Event-driven discovery (Kubernetes, Eureka, Consul, CI/CD) with an outbox, while keeping reconciliation.
- MCP gateway exposing authorized `tools/list` and `tools/call` over the same execution engine.
- Admin console for registration, approval, version diffs and health.
- `spring-ai-capability-starter` and `x-ai-agent` vendor extensions (risk, permissions, preconditions, idempotency). These are treated as hints and verified independently.
- Validated dependency graph, workflow engine and reusable domain workflows.
- Separate ingestion and runtime deployments if their scaling or security needs diverge.

## 7. Verification and success measures

- **Ingestion:** valid and invalid specs, `$ref` resolution, duplicate operation IDs, hashes, breaking changes, removals, retries and reconciliation.
- **Index and retrieval:** recall@k, precision@k, tenant and permission filters, stale-version rejection, rebuild, and absence of sensitive content.
- **Execution:** schema validation, safe URI construction, allowlist and SSRF protection, identity propagation, response validation and redaction, timeouts, rate limits and idempotency.
- **Orchestration:** tool selection, argument mapping, clarification, bounded steps, partial failures and evidence-backed answers.
- **Governance:** unapproved tools denied by default, approvals bound to exact arguments, authorization re-checks, and end-to-end audit correlation.
- **Architecture:** tier and layer rules enforced in CI, no module cycles, no direct data access from outside the owning module.
- **Operations:** sync latency, end-to-end p50/p95 latency, availability, cost per task and actionable error rates.

Numeric launch thresholds are set with stakeholders from the Phase 0 baseline.

## 8. Key risks and mitigations

| Risk | Mitigation |
|---|---|
| Sparse or inaccurate OpenAPI descriptions | Choose pilot APIs that have owners; track retrieval quality; treat enrichment as reviewed, non-authoritative hints |
| OpenAPI omits business rules | Keep validation in services; add explicit policy and precondition checks in the control plane |
| Registry and index drift | Versioned records, retryable sync, periodic reconciliation, mismatch rejection at execution |
| Unsafe or hallucinated tool calls | Registry-derived bounded tools; schema, identity, policy and destination validation in code |
| Prompt injection through specs or responses | Treat as untrusted data, delimit them, strip instructions from tool output, run injection test suites |
| Sensitive data in prompts or embeddings | Classify and redact before indexing and model use; minimize returned fields; tenant-aware access |
| Architecture erosion (layer and tier leaks) | ArchUnit/Modulith rules in CI, ADRs for exceptions, module ownership |
| Multi-step partial failure | Read-only first; persist execution state; writes only with recovery and compensation designs |
| Spring AI API or provider changes | Pin the release; isolate Spring AI behind ports; compile-time and integration tests |
| Premature platform complexity | Defer graph, MCP, workflow engine, Kafka, admin UI and starter until pilot evidence supports them |

## 9. Immediate next steps

1. Confirm the pilot services, read-only use cases, owners and non-production access.
2. Decide identity propagation, tenant boundaries, destination allowlist and data classification.
3. Pin Spring Boot and Spring AI versions, the model and embedding provider, and the Qdrant and PostgreSQL deployment. Record them in ADRs.
4. Create the three-tier repository skeleton, the CI quality gates and the architecture tests.
5. Define the platform REST API contract (chat, evidence, admin approval) and the SPA authentication flow.
6. Agree the evaluation dataset and pilot thresholds, then start Phase 1.
