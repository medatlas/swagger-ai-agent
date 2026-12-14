# Swagger AI Agent — Deployment Guide

This guide covers how to run the platform locally, in a non-production pilot environment, and in production. It describes deployment units, configuration, data stores, security hardening, scaling limits, upgrades and operational runbooks.

Architecture background is in [IMPLEMENTATION_PLAN.md](../IMPLEMENTATION_PLAN.md). Architecture decisions are in [docs/adr/](adr/).

---

## 1. Deployment topology

The platform has three tiers. Each tier is deployed and scaled on its own.

| Tier | Deployment unit | Source | Default port | State |
|---|---|---|---|---|
| 1 — Presentation | `swagger-ai-agent-web`: static SPA served by unprivileged nginx | `frontend/` | 8080 in container (5173 in dev) | Stateless |
| 2 — Application | `swagger-ai-agent-backend`: Spring Boot app (Java 21) | `backend/` | 8080 | Stateless, apart from per-node caches (§7) |
| 3 — Data | PostgreSQL: authoritative registry, audit and conversations | managed service or `infra/` | 5432 | **Stateful: back it up** |
| 3 — Data | Qdrant: derived vector index | managed service or `infra/` | 6333 (HTTP), 6334 (gRPC) | Rebuildable from PostgreSQL |

| External dependency | Purpose | Called by |
|---|---|---|
| OIDC provider (Keycloak locally) | User login (SPA) and token validation (backend) | Browser, backend |
| LLM and embedding provider (OpenAI or an OpenAI-compatible endpoint) | Chat model and embeddings | Backend only |
| Target Spring Boot services | OpenAPI documents and governed tool calls | Backend only |

```text
 Browser ──HTTPS──► Ingress / reverse proxy
                      ├── /            ──► web (nginx, static SPA)
                      └── /api, /actuator/health ──► backend (Spring Boot)
                                                     ├── PostgreSQL   (JDBC)
                                                     ├── Qdrant       (gRPC 6334)
                                                     ├── OIDC issuer  (JWKS)
                                                     ├── LLM provider (HTTPS)
                                                     └── Target services (allowlisted base URLs only)
```

The browser never talks to the data tier, the LLM provider or the target services directly.

---

## 2. Prerequisites

| Tool | Version | Used for |
|---|---|---|
| JDK | 21 | Building and running the backend and sample service |
| Node.js / npm | 22 LTS or newer / 10+ | Building the frontend |
| Docker with Compose v2 | Recent | Local infrastructure and container builds |
| Maven | Not required | Each Java project ships a Maven wrapper (`./mvnw`) |

Pinned platform versions (see ADR 0002):

| Component | Version |
|---|---|
| Spring Boot | 4.2.0 |
| Spring AI | 2.1.0 |
| springdoc-openapi | 3.3.0 |
| PostgreSQL | 17 |
| Qdrant | 1.x (latest stable image) |
| Keycloak (local/dev only) | 26.x |

---

## 3. Local environment

### 3.1 Start infrastructure

```bash
cd infra
docker compose up -d                       # PostgreSQL + Keycloak
docker compose --profile vector up -d      # optional: add Qdrant
```

| Container | URL | Credentials (local only) |
|---|---|---|
| PostgreSQL | `localhost:5432`, database `agent_fabric` | `agent` / `agent` |
| Keycloak | http://localhost:8180 (realm `agent-fabric`) | admin console: `admin` / `admin` |
| Qdrant | http://localhost:6333/dashboard | none |

The Keycloak realm is imported from `infra/keycloak/agent-fabric-realm.json`. It contains:

| User | Password | Roles | Tenant |
|---|---|---|---|
| `alice` | `alice` | `agent-user` | `acme` |
| `admin` | `admin` | `agent-user`, `agent-admin` | `acme` |
| `bob` | `bob` | `agent-user` | `globex` |

> These accounts and passwords are for local development only. Never import this realm file into a shared environment.

### 3.2 Start the sample services (three pilot "services")

```bash
cd sample-services/commerce-demo
./mvnw spring-boot:run                     # http://localhost:8081
```

The demo app publishes three Springdoc groups. Each is registered as a separate service:

| Service ID | Domain | OpenAPI URL |
|---|---|---|
| `customer-service` | `customer-management` | http://localhost:8081/v3/api-docs/customers |
| `order-service` | `order-management` | http://localhost:8081/v3/api-docs/orders |
| `shipping-service` | `shipping` | http://localhost:8081/v3/api-docs/shipping |

### 3.3 Start the backend

```bash
cd backend
export OPENAI_API_KEY=...                  # optional: without it, chat returns 503 MODEL_UNAVAILABLE
SPRING_PROFILES_ACTIVE=demo ./mvnw spring-boot:run   # http://localhost:8080
```

- **`demo` profile:** registers the three sample services at startup and runs a first ingestion. Discovered operations are left in `PENDING_APPROVAL`; an administrator approves them in the UI.
- **Default index:** without further settings the backend uses the in-memory lexical index (`AGENT_INDEX_PROVIDER=memory`). Set `AGENT_INDEX_PROVIDER=qdrant` (§4.3) to use Qdrant with embeddings.
- **API docs:** Swagger UI is at http://localhost:8080/swagger-ui.html.

### 3.4 Start the frontend

```bash
cd frontend
npm ci
npm run dev                                # http://localhost:5173
```

The dev server proxies `/api` to `http://localhost:8080`. Sign in as `admin`, approve the read-only operations under **Capabilities** (pending approvals are shown first), then use **Chat**.

### 3.5 Run everything in containers (optional)

```bash
cd infra
docker compose --profile vector --profile apps up -d --build
```

The `apps` profile builds and starts the backend, frontend and sample-service images (Dockerfiles in each project folder).

| Container | URL |
|---|---|
| web (nginx) | http://localhost:3000 |
| backend | http://localhost:8080 |
| commerce-demo | http://localhost:8081 |

- **Containerized issuer setting:** when the backend runs in a container, `OIDC_ISSUER_URI` must still be the URL the **browser** uses (`http://localhost:8180/realms/agent-fabric`). The issuer in the token must match exactly.
- **How containers reach Keycloak:** inside the compose network `localhost:8180` is not Keycloak, so the compose file also sets `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI=http://keycloak:8080/realms/agent-fabric/protocol/openid-connect/certs`. Signing keys are then fetched from the internal address while the `iss` claim is still checked against `OIDC_ISSUER_URI`. Use the same pattern wherever the browser-facing and in-cluster IdP addresses differ.
- **Keycloak hostname:** Keycloak runs with `KC_HOSTNAME=http://localhost:8180` and `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`, so tokens always carry the browser-facing issuer.

---

## 4. Configuration reference

All settings are externalized. Secrets must come from a secrets manager or orchestrator secrets, never from files in the repository.

### 4.1 Backend: core

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8080` | HTTP port |
| `SPRING_PROFILES_ACTIVE` | (none) | `demo` seeds the sample services. Leave empty in shared environments. |
| `DB_URL` | `jdbc:postgresql://localhost:5432/agent_fabric` | PostgreSQL JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `agent` / `agent` | **Secret.** Application database user |
| `FLYWAY_ENABLED` | `true` | Runs migrations at startup. Set `false` when migrations run as a separate job (§8). |
| `OIDC_ISSUER_URI` | `http://localhost:8180/realms/agent-fabric` | Token issuer; JWKS is discovered from it |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI` | (unset) | Optional. Fetch signing keys from this URL instead of discovering them from the issuer; the issuer is still validated. Use it when the backend reaches the IdP on a different address than browsers (§3.5). |
| `AGENT_TENANT_CLAIM` | `tenant_id` | JWT claim with the tenant. Tokens without it are rejected. |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated SPA origins. Not needed when the SPA is served from the same origin. |

### 4.2 Backend: model provider (Spring AI, OpenAI-compatible)

| Variable | Default | Description |
|---|---|---|
| `OPENAI_API_KEY` | (empty) | **Secret.** Empty disables chat (HTTP 503 `MODEL_UNAVAILABLE`). Ingestion, approval and retrieval still work. |
| `OPENAI_BASE_URL` | `https://api.openai.com` | Any OpenAI-compatible endpoint (Azure gateway, vLLM, Ollama `http://host:11434`, enterprise gateway) |
| `AGENT_CHAT_MODEL` | `gpt-4o-mini` | Chat model name. Must support tool calling. |
| `AGENT_CHAT_PROVIDER` | `openai` | `none` turns off chat model auto-configuration |
| `AGENT_EMBEDDING_PROVIDER` | `none` | `openai` enables embeddings. Required when `AGENT_INDEX_PROVIDER=qdrant`. |
| `AGENT_EMBEDDING_MODEL` | `text-embedding-3-small` | Embedding model name. Also recorded on every vector (see §6.3). |

### 4.3 Backend: semantic index

| Variable | Default | Description |
|---|---|---|
| `AGENT_INDEX_PROVIDER` | `memory` | `memory` is the in-process lexical index for local use, single node only. `qdrant` uses Spring AI `VectorStore` with embeddings. |
| `QDRANT_HOST` / `QDRANT_PORT` | `localhost` / `6334` | Qdrant gRPC endpoint |
| `QDRANT_API_KEY` | (empty) | **Secret.** Required for managed or secured Qdrant |
| `QDRANT_USE_TLS` | `false` | Must be `true` outside local development |
| `QDRANT_COLLECTION` | `capabilities` | Collection name. Use a new name per embedding model (§6.3). |
| `AGENT_INDEX_SYNC_INTERVAL` | `5s` | How often the registry outbox is drained into the index |

### 4.4 Backend: ingestion, execution, governance and budgets

| Variable | Default | Description |
|---|---|---|
| `AGENT_INGESTION_SCHEDULER_ENABLED` | `true` | Periodic reconciliation. Enable on **one** replica only (§7). |
| `AGENT_INGESTION_SCHEDULE` | `0 */15 * * * *` | Cron schedule; `-` disables the schedule |
| `AGENT_EXECUTION_ALLOWED_HOSTS` | (empty) | Comma-separated global host allowlist. When set, a registered base URL whose host is not listed cannot be called. **Set it in every shared environment.** |
| `AGENT_EXECUTION_READ_TIMEOUT` | `10s` | Per tool call |
| `AGENT_EXECUTION_MAX_RESPONSE_SIZE` | `512KB` | Downstream response cap |
| `AGENT_GOVERNANCE_MAX_EXECUTABLE_RISK` | `READ_ONLY` | Highest risk level that may execute. Keep `READ_ONLY` until Phase 5 controls are in place. |
| `AGENT_GOVERNANCE_USER_CALLS_PER_MINUTE` | `60` | Per-user tool-call quota (per node) |
| `AGENT_GOVERNANCE_SERVICE_CALLS_PER_MINUTE` | `600` | Per-target-service quota (per node) |
| `AGENT_ORCHESTRATION_MAX_STEPS` | `6` | Model round trips per chat turn |
| `AGENT_ORCHESTRATION_MAX_TOOL_CALLS` | `8` | Tool calls per chat turn |
| `AGENT_ORCHESTRATION_TIMEOUT` | `60s` | Wall-clock deadline per chat turn |
| `AGENT_ORCHESTRATION_MAX_TOKENS` | `40000` | Token budget per chat turn |

### 4.5 Frontend (runtime configuration)

The web image writes `/env-config.js` from environment variables when the container starts, so the same image works in every environment.

| Variable | Example | Description |
|---|---|---|
| `API_BASE_URL` | `/api` or `https://agent.example.com/api` | Backend API base. Prefer same-origin `/api` behind the ingress. |
| `OIDC_AUTHORITY` | `https://sso.example.com/realms/agent-fabric` | Must equal the backend's `OIDC_ISSUER_URI` |
| `OIDC_CLIENT_ID` | `agent-web` | Public client using Authorization Code + PKCE |

For `npm run dev` the same values come from `frontend/.env.development`.

Container behavior:
- **Content-Security-Policy:** `connect-src` and `frame-src` are derived at start-up from the origins of `API_BASE_URL` and `OIDC_AUTHORITY` (`docker/15-runtime-config.envsh`). No CSP edits are needed per environment.
- **Validation:** the container refuses to start if `OIDC_AUTHORITY` is missing or any value contains a line break.
- **Read-only root filesystem:** supported. Mount writable `emptyDir` volumes at `/tmp` (runtime `env-config.js`, nginx temp files) and `/etc/nginx/conf.d` (rendered server config).
- **Health:** `GET /healthz` on port 8080.

### 4.6 Sample service (demo only)

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8081` | HTTP port |
| `OIDC_ISSUER_URI` | `http://localhost:8180/realms/agent-fabric` | The demo enforces its own JWT validation and tenant isolation, as a real service would |

---

## 5. Building artifacts

```bash
# Backend: tests, architecture rules and coverage gate, then the jar
cd backend && ./mvnw verify
docker build -t swagger-ai-agent-backend:$(git rev-parse --short HEAD) .

# Frontend: type-check, lint, unit tests, production bundle
cd frontend && npm ci && npm run lint && npm run test && npm run build
docker build -t swagger-ai-agent-web:$(git rev-parse --short HEAD) .

# Sample service (demo only)
cd sample-services/commerce-demo && ./mvnw verify
docker build -t commerce-demo:$(git rev-parse --short HEAD) .
```

Image conventions:
- **Base images and user:** multi-stage builds. The runtime images are JRE 21 and unprivileged nginx, and both run as a non-root user.
- **Tags:** one immutable tag per commit SHA. Promote the same image through environments; never rebuild per environment.
- **Supply chain:** generate an SBOM and scan images in CI before promotion (IMPLEMENTATION_PLAN.md §5.5).

---

## 6. Data tier operations

### 6.1 PostgreSQL (authoritative, must be protected)

PostgreSQL holds the following tables:

| Group | Tables |
|---|---|
| Service registrations | `service_source` |
| Capabilities and contract versions | `capability`, `capability_version` |
| Approvals | `approval_decision` |
| Ingestion history | `ingestion_run` |
| Index outbox | `index_outbox` |
| Audit trail | `audit_event` |
| Conversational memory | `conversation`, `conversation_message` |

**Database users and access**
- Use a managed PostgreSQL 17 instance with encryption at rest, TLS (`?sslmode=verify-full` in `DB_URL`) and automated backups with point-in-time recovery.
- Create two database users:
  - **Migration user:** owns the schema; used only by the Flyway job.
  - **Application user:** has `SELECT/INSERT/UPDATE` only. It needs no `DELETE` on `audit_event`, and no `UPDATE` on it either, because audit is append-only.

**Retention**
- Agree retention for `audit_event` and `conversation_message` with security and legal/privacy.
- Implement retention as a scheduled database job, never as application deletes from request paths.

### 6.2 Qdrant (derived, rebuildable)

Qdrant holds one vector per **active, approved** capability version. Each vector carries only text and filter metadata; endpoints and schemas stay in PostgreSQL.

- **Backups:** Qdrant does **not** require backups.
- **Rebuild:** after data loss, a collection change or drift, run:
  ```bash
  curl -X POST -H "Authorization: Bearer $ADMIN_TOKEN" https://<host>/api/v1/admin/index/rebuild
  ```
- **Security in shared environments:** enable the API key and TLS, and expose Qdrant only on the internal network.
- **Startup behaviour:** with the `memory` provider the index is rebuilt automatically at every startup. With `qdrant`, the outbox keeps it in sync, and a rebuild is only needed after the events above.

### 6.3 Changing the embedding model

Vectors from different embedding models are not comparable, so never mix them in one collection.

1. Deploy with the new `AGENT_EMBEDDING_MODEL` and a **new** `QDRANT_COLLECTION` name (for example `capabilities-te3l-v2`).
2. Call `POST /api/v1/admin/index/rebuild`.
3. Verify retrieval quality against the evaluation dataset.
4. Delete the old collection.

---

## 7. Scaling and high availability

The pilot runs as **one backend replica**. Before running more than one, note these per-node behaviours:

| Concern | Current behaviour | Multi-replica requirement |
|---|---|---|
| Semantic index | `memory` provider is per node | Use `AGENT_INDEX_PROVIDER=qdrant` |
| Scheduled ingestion | Runs on every node with the scheduler enabled; duplicate runs are only blocked within one node | Set `AGENT_INGESTION_SCHEDULER_ENABLED=true` on exactly one replica (or a separate `ingestion` deployment) and `false` elsewhere |
| Outbox drain | Every node drains the outbox; upserts and deletes are idempotent, so this is safe but wasteful | Acceptable. Optionally drain only on the ingestion replica. |
| Quotas | Sliding window held in memory per node | Effective limit is roughly limit × replicas. Introduce a shared limiter (for example Redis) before relying on quotas for protection. |
| Service health (circuit breaker) | Per node | Acceptable |
| Chat streaming (SSE) | Long-lived HTTP response, up to the orchestration timeout | Ingress idle timeout must be greater than `AGENT_ORCHESTRATION_TIMEOUT` plus a margin (120s or more); disable proxy buffering for `/api/v1/chat/stream` |

Recommended production layout:
- **Runtime deployment:** 2 or more replicas with the scheduler off.
- **Ingestion deployment:** 1 replica with the scheduler on, using the same image with different environment variables.
- **Data tier:** managed PostgreSQL (HA) and managed or clustered Qdrant.

Starting resource requests per backend replica are `500m` CPU and `768Mi` memory, with a limit of `1Gi`; the JVM uses `-XX:MaxRAMPercentage=75`. Tune from load tests.

---

## 8. Database migrations, upgrades and rollback

- **Migration files:** Flyway migrations live in `backend/src/main/resources/db/migration`. They are forward-only and reviewed with the code.
- **Small installs:** `FLYWAY_ENABLED=true` (the default) migrates at startup.
- **Production:** run migrations as a separate pre-deploy job with the migration user, then deploy the application with `FLYWAY_ENABLED=false`:
  ```bash
  java -jar app.jar --spring.main.web-application-type=none \
       --spring.flyway.enabled=true --spring.flyway.user=$MIGRATION_USER \
       --spring.flyway.password=$MIGRATION_PASSWORD --spring.main.lazy-initialization=true
  ```
- **Schema changes:** use expand/contract. Add columns and tables first, deploy code that works with both shapes, and drop old structures in a later release.
- **Rollback:** roll back the application image only. Because migrations are forward-only, a rollback is safe only when the schema change was additive.
- **Verification after upgrade:** check the following:
  - readiness is `UP`;
  - `/actuator/health` shows the database `UP`;
  - a manual ingestion of one service returns `SUCCEEDED` or `UNCHANGED`;
  - one known read-only chat question succeeds.

---

## 9. Health, monitoring and logging

| Endpoint | Exposure | Use |
|---|---|---|
| `/actuator/health/liveness` | Public within the cluster | Kubernetes liveness probe |
| `/actuator/health/readiness` | Public within the cluster | Readiness probe (includes the database) |
| `/actuator/info` | Public within the cluster | Build information |
| `/actuator/prometheus` | Internal network only | Metrics scraping |

Example probes:

```yaml
livenessProbe:
  httpGet: { path: /actuator/health/liveness, port: 8080 }
  initialDelaySeconds: 30
readinessProbe:
  httpGet: { path: /actuator/health/readiness, port: 8080 }
  periodSeconds: 10
```

**Logs**
- Logs are written to stdout as structured JSON (ECS format) and include `correlationId`.
- Each response returns `X-Correlation-Id`. Use it to join the following records:
  - application logs;
  - `audit_event` rows;
  - downstream service logs (the header is propagated on every tool call).

**What to alert on**

| Signal | Source | Suggested alert |
|---|---|---|
| Ingestion failures | `audit_event.event_type = 'INGESTION_FAILED'`, `ingestion_run.status = 'FAILED'` | Any failure for 2 consecutive runs of a service |
| Index drift | `index_outbox` rows with `processed_at is null` and `attempts >= 10` | Greater than 0 |
| Tool execution errors | `audit_event` `TOOL_EXECUTION` with outcome `FAILURE`, grouped by `capability_id` | Error rate above 10% over 15 minutes |
| Model availability | HTTP 503 with `code = MODEL_UNAVAILABLE` | Any sustained occurrence |
| Latency | `http.server.requests` for `/api/v1/chat*` | p95 above the agreed threshold |
| Cost | `CHAT_TURN` audit detail `tokens` | Daily token total above budget |

---

## 10. Security hardening checklist (shared and production environments)

**Identity**
- [ ] Use the enterprise OIDC provider; Keycloak `start-dev` and the sample realm are for local use only.
- [ ] The SPA client is public, uses PKCE, and has exact redirect URIs (no wildcards).
- [ ] Access tokens are short-lived.
- [ ] Every user token carries `tenant_id` and realm roles (`agent-user`, `agent-admin`).
- [ ] `agent-admin` is granted to platform administrators only.

**Network**
- [ ] TLS terminates at the ingress.
- [ ] HSTS is enabled.
- [ ] The SPA and the API are served from one origin, so CORS is unnecessary.
- [ ] Egress from backend pods is limited (for example with a Kubernetes `NetworkPolicy`) to:
  - PostgreSQL;
  - Qdrant;
  - the OIDC issuer;
  - the LLM provider;
  - the base URLs of registered target services.
- [ ] `AGENT_EXECUTION_ALLOWED_HOSTS` lists exactly the target service hosts. It works as a second layer behind network policy.
- [ ] `/actuator/prometheus` and Qdrant are not reachable from outside the cluster.

**Application**
- [ ] `SPRING_PROFILES_ACTIVE` does not include `demo`.
- [ ] `AGENT_GOVERNANCE_MAX_EXECUTABLE_RISK=READ_ONLY` until write controls (Phase 5) are approved.
- [ ] Swagger UI is disabled in production (`SPRINGDOC_SWAGGER_UI_ENABLED=false`). The API document may stay available internally for client generation.
- [ ] Target services are registered with `RELAY_USER_TOKEN` where they enforce their own authorization; `NONE` is only for network-protected, non-production services.

**Secrets and data**
- [ ] DB credentials, `OPENAI_API_KEY` and `QDRANT_API_KEY` come from the secrets manager and are rotated.
- [ ] Data classification of tool responses has been reviewed.
- [ ] `agent.execution.sensitive-fields` has been extended for domain-specific fields.
- [ ] The LLM provider's data-retention terms are approved for the data the pilot services return.

**Supply chain**
- [ ] Images are scanned.
- [ ] An SBOM is stored per release.
- [ ] Dependencies are updated on a regular schedule.

---

## 11. Runbooks

| Symptom | Likely cause | Action |
|---|---|---|
| Chat returns 503 `MODEL_UNAVAILABLE` | Missing or invalid `OPENAI_API_KEY`, provider outage, or wrong `OPENAI_BASE_URL` | Check backend logs for `Model provider call failed`; verify the secret and the endpoint; ingestion and admin still work |
| Chat answers "could not find an approved capability" | Operations not approved, index empty, or the user lacks the domain role | Check **Admin → Capabilities** for `PENDING_APPROVAL`; check `index_outbox` backlog; run an index rebuild; check the user's roles |
| Ingestion run `FAILED` with `SPEC_UNREACHABLE` | Service down, wrong spec path, or a network policy | Fetch the spec URL from a backend pod; fix the registration. The registry keeps the last known-good state. |
| Ingestion run `FAILED` with `SPEC_INVALID` | Invalid document, duplicate `operationId`, or an external `$ref` | Read the `error` field of the run; ask the service owner to fix the spec |
| Many `index_outbox` rows with `attempts >= 10` | Embedding provider or Qdrant unavailable | Fix the dependency, reset `attempts` to 0 for the affected rows (or run a rebuild), and watch the drain |
| Tool calls fail with `DESTINATION_NOT_ALLOWED` | Base URL host missing from `AGENT_EXECUTION_ALLOWED_HOSTS` | Add the host if the registration is legitimate; otherwise investigate the registration |
| Tool calls fail with `SERVICE_UNAVAILABLE` | Circuit open after repeated 5xx responses or timeouts | Check the target service; the circuit closes automatically after 30s |
| HTTP 401 on every request | Issuer mismatch between token `iss` and `OIDC_ISSUER_URI`, or clock skew | Make the browser-facing issuer URL identical in the backend, the frontend and the IdP |
| HTTP 403 `Token has no tenant claim` | IdP mapper for `tenant_id` missing | Add a user-attribute protocol mapper for the access token |
