# Local Keycloak realm

`agent-fabric-realm.json` is imported by `infra/docker-compose.yml` on first start.

**Local development only.** It contains fixed passwords (`alice/alice`, `admin/admin`, `bob/bob`) and a public
client with `localhost` redirect URIs. Never import it into a shared environment.

What it sets up:

- Realm roles `agent-user` and `agent-admin`. Tokens carry them in `realm_access.roles`, which the backend maps to `ROLE_*`.
- Public client `agent-web`, which uses the Authorization Code flow with PKCE (S256) and accepts redirect URIs `http://localhost:5173/*` (Vite dev) and `http://localhost:3000/*` (web container).
- A declarative user profile with an admin-managed `tenant_id` attribute. A protocol mapper copies it into the `tenant_id` token claim.
- The following users:

| User | Roles | Tenant |
|---|---|---|
| alice | agent-user | acme |
| admin | agent-user, agent-admin | acme |
| bob | agent-user | globex |

To re-import after editing, remove the container (`docker compose rm -sf keycloak`) and start it again. Keycloak skips importing a realm that already exists.
