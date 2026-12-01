# Official nginx image + Alpine package upgrades that upstream hasn't shipped yet (libxml2, ...), found by
# scripts/scan-vulnerabilities.sh. Drop this image (use nginx directly) once upstream rebuilds; Dependabot bumps the tag.
FROM nginx:1.30.8-alpine

RUN apk upgrade --no-cache
