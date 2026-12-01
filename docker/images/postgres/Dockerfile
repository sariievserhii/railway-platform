# Official PostgreSQL image + security fixes that upstream hasn't shipped yet (found by scripts/scan-vulnerabilities.sh):
#   - Alpine packages upgraded (libxml2, ...)
#   - gosu (a Go binary built with an outdated Go standard library) replaced by Alpine's su-exec, a tiny C program
#     with the same "gosu <user> <command>" interface that the official entrypoint uses to drop root
# Drop this image (use postgres directly) once upstream ships the fixes; Dependabot bumps the tag.
FROM postgres:17.12-alpine

# /usr/local/sbin comes first in PATH; the old binary is deleted (not overwritten) so scanners see it gone
RUN apk upgrade --no-cache \
 && apk add --no-cache su-exec \
 && rm /usr/local/bin/gosu \
 && mkdir -p /usr/local/sbin \
 && ln -s /sbin/su-exec /usr/local/sbin/gosu \
 && gosu nobody true
