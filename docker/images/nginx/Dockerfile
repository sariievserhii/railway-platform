# The edge: official nginx + Alpine package upgrades that upstream hasn't shipped yet (libxml2, ...), found by
# scripts/scan-vulnerabilities.sh, plus the web console's static files. Build context: the repository root.
# Dependabot bumps both base images.

# 1) build the web console (type check, tests, production bundle)
FROM node:24.23.0-alpine AS web-console
WORKDIR /build
COPY web-console/package.json web-console/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web-console/ ./
RUN npm run typecheck && npm test && npx vite build

# 2) the edge itself
FROM nginx:1.30.8-alpine
RUN apk upgrade --no-cache
COPY --from=web-console /build/dist /usr/share/nginx/web-console
