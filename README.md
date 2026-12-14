# Swagger AI Agent

**Ask your business systems questions in plain language. The agent answers by calling your organization's own APIs, under your identity, and only through operations an administrator has approved.**

The Swagger AI Agent reads the OpenAPI (Swagger) documents your Spring Boot services already publish. It turns every operation into a governed, searchable *capability*. A user asks *"Can order O-5002 still be cancelled?"*. The agent then:
1. finds the right operations;
2. calls them with the user's own token;
3. checks and redacts the responses;
4. answers, and lists every API call it relied on.

Services need no code changes.

---

## Contents

1. [Business benefits](#1-business-benefits)
2. [Features](#2-features)
3. [How it works](#3-how-it-works)
4. [Architecture](#4-architecture)
5. [Repository layout](#5-repository-layout)
6. [Quick start](#6-quick-start)
7. [Dependencies](#7-dependencies)
8. [Quality and engineering standards](#8-quality-and-engineering-standards)
9. [API overview](#9-api-overview)
10. [Roadmap](#10-roadmap)
11. [Further documentation](#11-further-documentation)

---

## 1. Business benefits

| Benefit | What it means in practice | How the platform delivers it |
|---|---|---|
| **Faster answers for frontline teams** | Support, sales and operations staff get order, customer and shipment answers in seconds, without switching between back-office screens or filing tickets with IT. | A chat interface over the APIs you already run. The agent combines calls across services, for example customer → orders → shipment, in one answer. |
| **Reuse of existing investment** | No new integration layer and no rewrites. Every Spring Boot service with Springdoc becomes usable by the agent. | Automatic discovery from `/v3/api-docs`. Services stay unchanged; they can optionally add `x-ai-agent` risk hints. |
| **Trustworthy, auditable AI** | Answers can be checked, and compliance can see who asked what, which systems were called, and with what result. | Every answer lists its evidence: service, operation, version, HTTP status and latency. Every call is written to an append-only audit log with a correlation ID. |
| **No new data-access risk** | The agent can never see more than the signed-in user can. A model mistake cannot turn into a data breach or an unintended write. | The user's own token is relayed to each service, and tenant isolation is enforced by the service. Writes are blocked by policy in the pilot. Destinations are allowlisted. Sensitive fields such as date of birth, card number and SSN are redacted before the model sees them. |
| **Controlled change** | API changes never silently change what the agent does. | Each contract version is immutable and hashed. A changed contract needs new approval before the agent can call it. Approvals are pinned to the exact version that was reviewed. |
| **Predictable cost** | LLM spend and load on back-end systems stay bounded. | Per-request budgets for model steps, tool calls, tokens and wall-clock time; per-user and per-service quotas; circuit breakers for unhealthy services. |
| **No lock-in** | Model or vector-database choices can change later at low cost. | Provider-neutral Spring AI ports. The vector index is optional and rebuildable, and PostgreSQL stays the source of truth. |

**Typical pilot outcome:** three services (customers, orders, shipping) answering read-only questions, with administrator approval, audit and evidence on every answer. That is a foundation for adding write workflows with confirmation in a later phase.

---

## 2. Features

### For business users (Chat)
- **Natural-language questions** across several services, with **live progress**: finding capabilities, calling an API, writing the answer. Progress is streamed over Server-Sent Events.
- **Evidence on every answer**: which operations were called, their versions, their outcome and how long they took.
- **Clarifying questions** instead of guesses when required information, such as an order number, is missing.
- **Conversation history** per user, isolated by tenant.

### For administrators
- **Service registry:** register OpenAPI sources by base URL and spec path, a business domain and a credential mode (relay the user's token, or none).
- **Ingestion:** scheduled or on demand. Each run reports what changed (added, contract changed, metadata changed, reactivated, removed) and any skipped operations with warnings.
- **Capability review:** filter by approval state and lifecycle, and review the parameters and the request and response schemas of the exact version before approving or rejecting it. The reason is recorded in the audit log.
- **Index rebuild** on demand. The search index can always be rebuilt from the registry.

### Security and governance (enforced in the backend, not in the UI)
- OIDC/OAuth2 resource server. Roles `agent-user` and `agent-admin`. A tenant claim is required on every token.
- A capability can be executed only if it is **active**, **approved**, and its **version equals the current version**. The registry is checked again at execution time, so the vector index is never trusted.
- **Risk levels:**
  - The HTTP method gives the baseline risk. `x-ai-agent` hints can only *raise* it.
  - Policy allows `READ_ONLY` operations only (configurable).
- **Outbound HTTP:**
  - Calls are limited to the registered base URL plus an optional global allowlist.
  - Redirects are never followed.
  - Requests are RFC 3986-encoded, with CRLF and header-injection guards and reserved headers protected.
  - Response size is limited.
- **Argument and response checks:**
  - Arguments are validated against the operation's JSON Schema, which is closed: unknown fields are rejected.
  - Responses are validated against the registered schema and fail closed.
  - Sensitive fields are redacted and output is bounded.
- **OpenAPI ingestion:**
  - Only local `$ref`s are resolved.
  - Examples and vendor extensions are stripped before indexing, so sample data never reaches the model.
- **Frontend:**
  - Tokens are kept in memory only (Authorization Code + PKCE).
  - A strict Content-Security-Policy is derived from the runtime configuration.

### Operations
- A stateless backend that scales horizontally. Flyway migrations. Health, liveness and readiness probes, and Prometheus metrics.
- ECS JSON structured logs. An `X-Correlation-Id` is propagated end to end and returned in every error (RFC 9457 problem details).
- One container image per tier, configured entirely by environment variables, running as a non-root user. The web container supports a read-only root filesystem.

---

## 3. How it works

```text
 ┌──────────── Ingestion (scheduled / on demand) ────────────┐
 │ fetch /v3/api-docs → normalize & hash → diff vs registry  │
 │ → new versions PENDING_APPROVAL → index outbox            │
 └───────────────────────────────────────────────────────────┘
                     │ admin approves version N
                     ▼
 ┌──────────── Indexing (async, from outbox) ────────────────┐
 │ only ACTIVE + APPROVED capabilities → semantic documents  │
 │ → BM25 in-memory index (default) or Qdrant + embeddings   │
 └───────────────────────────────────────────────────────────┘

 User question
   │
   ▼
 Retrieval ── top-k candidates, filtered by domain access, then re-checked against the registry
   │
   ▼
 Orchestrator ── app-controlled tool loop with step, tool-call, token and time budgets
   │   model proposes a call
   ▼
 Governed executor ── policy → quota → argument schema → destination check
   │                  → HTTP with the user's token → response schema → redaction → audit
   ▼
 Answer + evidence (service, operation, version, status, latency)
```

**What lives where:**
- **PostgreSQL** is authoritative for contracts, approvals, audit and conversations.
- **The vector index** holds only the searchable text (summary, description, tags) and filter metadata. It is derived from the registry and can always be rebuilt.
- **The LLM** is treated as an untrusted planner. It proposes tool calls, and the platform decides whether to run them.

---

## 4. Architecture

Three tiers with strict dependency direction. The application tier is a modular monolith ([ADR 0001](docs/adr/0001-three-tier-modular-monolith.md)).

```text
┌─────────────────────────────────────────────────────────────────────┐
│ TIER 1 — PRESENTATION   frontend/                                   │
│ React 19 + TypeScript SPA · chat · evidence · admin review          │
└──────────────────────────────▲──────────────────────────────────────┘
                               │ HTTPS/JSON /api/v1 · SSE · OIDC bearer
┌──────────────────────────────┴──────────────────────────────────────┐
│ TIER 2 — APPLICATION    backend/  (Spring Boot 4.2, Spring AI 2.1)  │
│ web → module api → application → domain   (ports & adapters)        │
│ discovery · ingestion · registry · indexing · retrieval ·           │
│ orchestration · execution · governance · shared                     │
└──────┬──────────────────────┬────────────────────────┬──────────────┘
       │ JDBC + Flyway        │ Spring AI VectorStore  │ JDK HttpClient (allowlisted)
┌──────▼─────────┐   ┌────────▼────────┐   ┌───────────▼──────────────┐
│ PostgreSQL 17  │   │ Qdrant (opt.)   │   │ Target services · OIDC   │
│ authoritative  │   │ rebuildable     │   │ provider · LLM provider  │
└────────────────┘   └─────────────────┘   └──────────────────────────┘
```

| Backend module | Responsibility |
|---|---|
| `discovery` | Registered OpenAPI sources (base URL, spec path, domain, credential mode) |
| `ingestion` | Fetch (no redirects, size-capped), normalize OpenAPI 3.0/3.1, hash, diff, scheduler |
| `registry` | Immutable capability versions, lifecycle, approvals, optimistic locking, index outbox |
| `indexing` | Semantic documents (with sensitive text filtered out), BM25 or Qdrant index, outbox sync |
| `retrieval` | Candidate search with domain filters, registry re-validation, lexical re-ranking |
| `orchestration` | Prompting, bounded tool loop, clarification, budgets, conversations, progress events |
| `execution` | Governed HTTP execution: validation, destination control, identity relay, redaction, health |
| `governance` | Policy decision point, quotas, audit trail |
| `web` | REST and SSE API, security configuration, problem details, correlation IDs |

**Layer rules, checked by ArchUnit on every build:**
- `domain` is framework-free.
- `application` uses no web, JDBC, Spring AI or `java.net.http` types.
- Modules talk only through their `api` packages.
- There are no cycles between modules.

---

## 5. Repository layout

```text
.
├── backend/                    Tier 2 — Spring Boot application (Maven wrapper, Dockerfile)
│   └── src/main/java/com/swaggeraiagent/<module>/{api,application,domain,infrastructure}
├── frontend/                   Tier 1 — React SPA (Vite, Dockerfile, nginx runtime config)
├── sample-services/
│   └── commerce-demo/          Demo downstream services: customers, orders, shipping (port 8081)
├── infra/
│   ├── docker-compose.yml      PostgreSQL, Keycloak, Qdrant (profile vector), apps (profile apps)
│   └── keycloak/               Local realm: users, roles, tenant claim
├── docs/
│   ├── DEPLOYMENT.md           Configuration, deployment, scaling, runbooks
│   └── adr/                    Architecture Decision Records
└── IMPLEMENTATION_PLAN.md      Target architecture, standards and delivery phases
```

---

## 6. Quick start

Prerequisites: JDK 21, Node.js 22+, Docker with Compose v2.

```bash
# 1. Infrastructure: PostgreSQL + Keycloak
cd infra && docker compose up -d && cd ..

# 2. Sample services: customers, orders, shipping on :8081
(cd sample-services/commerce-demo && ./mvnw spring-boot:run) &

# 3. Backend on :8080. The demo profile registers and ingests the sample services.
export OPENAI_API_KEY=sk-...          # without it, chat returns 503 MODEL_UNAVAILABLE
(cd backend && SPRING_PROFILES_ACTIVE=demo ./mvnw spring-boot:run) &

# 4. Frontend on :5173
cd frontend && npm ci && npm run dev
```

Then:
1. Open http://localhost:5173 and sign in as **admin / admin**.
2. Open **Capabilities**. The newly discovered operations are *pending approval*. Review and approve the read-only ones.
3. Open **Chat** and try one of these questions:
   - *"What is the status of order O-5001?"*
   - *"Show Jane Cooper's recent orders and where the shipped one is."*
   - *"Can order O-5002 still be cancelled?"* The agent checks eligibility. It cannot cancel, because `cancelOrder` is a critical write and policy blocks it.
4. Sign in as **bob / bob** (tenant `globex`). He cannot see `acme` data, because the sample service enforces tenant isolation using the relayed token.

To run everything in containers instead: `cd infra && docker compose --profile apps up -d --build`, then open http://localhost:3000. See [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for every setting, including Qdrant with embeddings (`AGENT_INDEX_PROVIDER=qdrant`).

---

## 7. Dependencies

### Backend (`backend/pom.xml`)

| Dependency | Version | Purpose | License |
|---|---|---|---|
| Java (Temurin) | 21 | Runtime; virtual threads for chat streaming | GPLv2 + CE |
| Spring Boot (webmvc, validation, security / OAuth2 resource server, jdbc, flyway, actuator, restclient) | 4.2.0 | Application framework, REST, security, data access, operations | Apache-2.0 |
| Spring AI (OpenAI model, Qdrant vector store) | 2.1.0 | Chat model and embedding abstraction; vector store | Apache-2.0 |
| springdoc-openapi | 3.3.0 | The backend's own OpenAPI document and Swagger UI | Apache-2.0 |
| Jackson 3 + YAML data format | Boot-managed | JSON/YAML parsing, including OpenAPI documents | Apache-2.0 |
| networknt json-schema-validator | 3.0.9 | JSON Schema 2020-12 validation of tool arguments and responses | Apache-2.0 |
| Flyway (+ PostgreSQL module) | Boot-managed | Schema migrations | Apache-2.0 |
| PostgreSQL JDBC driver | Boot-managed | Database access | BSD-2-Clause |
| Micrometer Prometheus registry | Boot-managed | Metrics | Apache-2.0 |
| *Test:* JUnit 5, Mockito, AssertJ, Spring Security Test | Boot-managed | Unit and slice tests | EPL-2.0 / MIT / Apache-2.0 |
| *Test:* ArchUnit | 1.5.1 | Architecture rules | Apache-2.0 |
| *Test:* Testcontainers (PostgreSQL) | Boot-managed | Integration tests against real PostgreSQL | MIT |
| *Build:* JaCoCo | 0.8.16 | Coverage gate (80% lines, domain and application) | EPL-2.0 |

### Frontend (`frontend/package.json`)

| Dependency | Version | Purpose | License |
|---|---|---|---|
| React / React DOM | 19 | UI | MIT |
| React Router | 8 | Routing | MIT |
| TanStack Query | 5 | Server state, caching, mutations | MIT |
| oidc-client-ts + react-oidc-context | 3.x | OIDC Authorization Code + PKCE, silent renewal | Apache-2.0 / MIT |
| *Dev:* TypeScript (strict) | 6 | Type safety | Apache-2.0 |
| *Dev:* Vite | 8 | Dev server and bundler | MIT |
| *Dev:* Vitest, Testing Library, jsdom | 5 / 16 / 31 | Unit and component tests | MIT |
| *Dev:* ESLint + typescript-eslint (strict, type-checked), react-hooks | 10 / 8 / 7 | Static analysis | MIT |

### Infrastructure and external services

| Component | Version | Role | Required? |
|---|---|---|---|
| PostgreSQL | 17 | Authoritative registry, approvals, audit, conversations | Yes |
| OIDC provider (Keycloak locally) | Keycloak 26.x | User login; token issuance with roles and a `tenant_id` claim | Yes |
| LLM provider (OpenAI-compatible) | `gpt-4o-mini` by default | Planning and answer writing; must support tool calling | Yes, for chat |
| Qdrant | 1.x | Semantic vector index | Optional (default is in-memory BM25) |
| Embedding model | `text-embedding-3-small` by default | Embeddings for Qdrant | Only with Qdrant |
| nginx (unprivileged) | stable-alpine | Serves the SPA with runtime configuration and CSP | For container deployments |

### Sample services (`sample-services/commerce-demo`, demo only)
Spring Boot 4.2 (webmvc, validation, OAuth2 resource server, actuator) and springdoc-openapi 3.3.0.

All versions are pinned and tested together. See [ADR 0002](docs/adr/0002-version-compatibility-matrix.md).

---

## 8. Quality and engineering standards

| Gate | Command | What it enforces |
|---|---|---|
| Backend build | `cd backend && ./mvnw verify` | 101 tests (unit, web slice, contract), plus 2 PostgreSQL integration tests via Testcontainers that run when Docker is available, 7 ArchUnit rules, and the JaCoCo gate of at least 80% line coverage per `domain`/`application` package (currently 94–100%) |
| Springdoc contract | part of the above | Real Springdoc output from the sample services must normalize, validate and redact correctly |
| Frontend | `cd frontend && npm run lint && npm test && npm run build` | ESLint strict type-checked rules with zero warnings, 19 tests, strict TypeScript (`noUncheckedIndexedAccess`, `exactOptionalPropertyTypes`) |
| Sample services | `cd sample-services/commerce-demo && ./mvnw verify` | Spec publication, authentication, tenant isolation, cancellation rules |

Design principles applied throughout:
- **Immutability and invariants in the domain:** records with validating constructors, and capability state transitions as pure functions.
- **Fail-closed defaults:** writes are denied by default, invalid responses are rejected, and tokens without a tenant are refused.
- **Explicit boundaries and dependency inversion:** application ports, infrastructure adapters.
- **Stable error contract:** RFC 9457 problem details with a machine-readable `code` and a `correlationId`.
- **Configuration only through environment variables,** with defaults that are safe for local use.

---

## 9. API overview

All endpoints are under `/api/v1` and require a bearer token. Full OpenAPI documentation is at `/swagger-ui.html` when enabled.

| Method and path | Role | Purpose |
|---|---|---|
| `POST /chat` | agent-user | Ask a question; returns the answer and its evidence |
| `POST /chat/stream` | agent-user | The same, streamed as SSE: `progress`, then `result` or `error` |
| `GET /conversations`, `GET /conversations/{id}` | agent-user | The user's conversation history |
| `GET /me` | agent-user | Username, tenant and roles as the backend sees them |
| `GET, POST /admin/services`; `PUT /admin/services/{id}` | agent-admin | Manage OpenAPI sources |
| `POST, GET /admin/services/{id}/ingestions` | agent-admin | Trigger an ingestion, or list ingestion runs |
| `GET /admin/capabilities[/{id}[/versions]]` | agent-admin | Browse capabilities and contract versions |
| `POST /admin/capabilities/{id}/decisions` | agent-admin | Approve or reject a specific version |
| `POST /admin/index/rebuild` | agent-admin | Rebuild the search index from the registry |

---

## 10. Roadmap

Following [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md):

| Phase | Status | Scope |
|---|---|---|
| 0–3: foundations, registry and ingestion, semantic retrieval, governed execution | **Implemented** | Everything described above |
| 4: orchestration, chat UI and pilot | **Code implemented**; pilot pending | Bounded tool loop, clarification, chat UI with evidence. Still open: evaluation harness and thresholds, validated cross-operation parameter mappings, dashboards and alerts, a pilot with real users |
| 5: security hardening and controlled writes | Planned | Threat model and security tests, risk levels 2–4, approvals bound to version and arguments, idempotency |
| 6: ecosystem extensions | When justified | Event-driven discovery, MCP gateway, `spring-ai-capability-starter`, dependency graph and workflows |

---

## 11. Further documentation

- [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md): every configuration variable, local and container setup, production checklist, scaling, runbooks and troubleshooting.
- [docs/adr/](docs/adr/): architecture decisions (tiers and modules, version matrix, OpenAPI normalizer).
- [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md): target architecture, engineering standards, phases and risks.
- [infra/keycloak/README.md](infra/keycloak/README.md): the local identity setup.
