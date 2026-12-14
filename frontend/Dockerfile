# syntax=docker/dockerfile:1.7
# Presentation tier image. Build context: frontend/
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
# Lint and tests run in CI (npm run lint && npm test); the image build type-checks and bundles.
RUN npm run build

FROM nginxinc/nginx-unprivileged:stable-alpine
COPY --from=build /app/dist /usr/share/nginx/html
# The build's placeholder is replaced by the runtime file served from /tmp/runtime.
RUN rm -f /usr/share/nginx/html/env-config.js
COPY docker/default.conf.template /etc/nginx/templates/default.conf.template
COPY --chmod=0755 docker/15-runtime-config.envsh docker/40-env-config.sh /docker-entrypoint.d/
ENV API_BASE_URL=/api OIDC_CLIENT_ID=agent-web
EXPOSE 8080
USER 101
HEALTHCHECK --interval=15s --timeout=3s CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
