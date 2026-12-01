#!/usr/bin/env sh
# Code quality analysis with a local SonarQube (Community Build): the Java services, with the test coverage of unit
# AND integration tests (JaCoCo), and the web console, with its test coverage (Vitest).
#   sh scripts/sonar-scan.sh               # build, run all tests (coverage), analyse both projects
#   SKIP_TESTS=1 sh scripts/sonar-scan.sh  # reuse the coverage of the last ./mvnw verify and npm run coverage
#   MAKE_ROOM=1 sh scripts/sonar-scan.sh   # not enough Docker memory: pause Elasticsearch/APM during the scan
# Results: http://localhost:9000 (admin / SONAR_ADMIN_PASSWORD from .env). SonarQube needs ~2 GB of Docker memory.
cd "$(dirname "$0")/.." || exit 1
set -eu
# note: MSYS_NO_PATHCONV (Git Bash) only for docker run below: it breaks the Maven wrapper on Windows
sh scripts/init-env.sh > /dev/null   # adds the SONAR_* secrets to an older .env
set -a
# generated secrets, see scripts/init-env.sh
# shellcheck source=/dev/null
. ./.env
set +a
SONAR=http://localhost:9000
HOST_DIR=$(pwd -W 2>/dev/null || pwd)

echo "== tests and coverage (before SonarQube starts: both together would not fit in Docker memory)"
if [ "${SKIP_TESTS:-}" != 1 ]; then
  ./mvnw -B -ntp verify > reports/sonar-maven-verify.log 2>&1 || { echo "build or tests failed: see reports/sonar-maven-verify.log" >&2; exit 1; }
  grep -E "Tests run: [0-9]+, F" reports/sonar-maven-verify.log | grep -v "Time elapsed" \
    | awk -F'[ ,]+' '{ t += $4 } END { print "   Java tests passed: " t }'
  (cd web-console && npm ci --no-audit --no-fund > /dev/null && npm run coverage 2>&1 | grep -E "Tests |Lines")
fi

echo "== database sonar_db (the stack's TLS-only Postgres)"
# idempotent: also for a Postgres volume created before SonarQube was added
docker compose exec -T -u postgres postgres psql -q -v ON_ERROR_STOP=1 -v pw="$SONAR_DB_PASSWORD" -d postgres <<'SQL'
SELECT format('CREATE ROLE sonar LOGIN PASSWORD %L', :'pw') WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'sonar') \gexec
SELECT format('ALTER ROLE sonar PASSWORD %L', :'pw') \gexec
SELECT 'CREATE DATABASE sonar_db OWNER sonar' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'sonar_db') \gexec
REVOKE ALL ON DATABASE sonar_db FROM PUBLIC;
SQL

echo "== SonarQube"
# memory guard: SonarQube (~2.3 GB) and the scanner container (~1 GB) must fit into the free Docker memory.
# Without it the Docker VM runs out of memory: first its DNS times out, then the whole engine hangs.
free_mb() {
  total=$(docker info --format '{{.MemTotal}}')
  used=$(docker stats --no-stream --format '{{.MemUsage}}' | awk -F/ '{ v = $1
    if (v ~ /GiB/) { sub(/GiB/, "", v); t += v * 1024 } else if (v ~ /MiB/) { sub(/MiB/, "", v); t += v } } END { print int(t) }')
  echo $(( total / 1048576 - used ))
}
ensure_free() { # $1 MB needed, $2 for what
  free=$(free_mb)
  if [ "$free" -lt "$1" ] && [ "${MAKE_ROOM:-}" = 1 ]; then
    echo "   only ${free} MB free for $2: pausing Elasticsearch and the APM server (telemetry pauses)"
    docker compose stop apm-server elasticsearch > /dev/null 2>&1
    free=$(free_mb)
  fi
  if [ "$free" -lt "$1" ]; then
    echo "   only ${free} MB of Docker memory free, $2 needs ~$1 MB." >&2
    echo "   Run with MAKE_ROOM=1 (pauses Elasticsearch/APM during the scan) or give Docker more memory." >&2
    exit 1
  fi
}
if ! docker compose --profile quality ps --status running --services 2>/dev/null | grep -qx sonarqube; then
  ensure_free 2300 "SonarQube"
fi
docker compose --profile quality up -d sonarqube 2>&1 | grep -iE "error|fail" || true
printf "   waiting for it to be ready"
i=0
until curl -s "$SONAR/api/system/status" | grep -q '"status":"UP"'; do
  i=$((i + 1)); [ "$i" -gt 90 ] && { echo; echo "SonarQube did not start (docker compose logs sonarqube)" >&2; exit 1; }
  printf "."; sleep 5
done
echo " up"

# first start: replace the default admin/admin with the generated password
if curl -s -u admin:admin "$SONAR/api/authentication/validate" | grep -q '"valid":true'; then
  curl -sf -u admin:admin -X POST "$SONAR/api/users/change_password" -d login=admin -d previousPassword=admin \
    --data-urlencode "password=$SONAR_ADMIN_PASSWORD" > /dev/null
  echo "   default admin password replaced"
fi
auth="admin:$SONAR_ADMIN_PASSWORD"

# a token just for this run, revoked when the script ends
TOKEN_NAME="sonar-scan-$(date +%s)"
TOKEN=$(curl -sf -u "$auth" -X POST "$SONAR/api/user_tokens/generate" -d "name=$TOKEN_NAME" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
[ -n "$TOKEN" ] || { echo "could not create an analysis token" >&2; exit 1; }
revoke() { curl -s -u "$auth" -X POST "$SONAR/api/user_tokens/revoke" -d "name=$TOKEN_NAME" > /dev/null; }
trap revoke EXIT

echo "== Java services"
./mvnw -B -ntp sonar:sonar -Dsonar.token="$TOKEN" > reports/sonar-maven-analysis.log 2>&1 || { echo "Java analysis failed: see reports/sonar-maven-analysis.log" >&2; exit 1; }
grep -E "ANALYSIS SUCCESSFUL" reports/sonar-maven-analysis.log | sed 's/^\[INFO\] /   /' | head -1

echo "== web console"
# the analysis runs in a Linux container: report paths must use "/" (Vitest on Windows writes "src\App.tsx")
sed '/^SF:/ s#\\#/#g' web-console/coverage/lcov.info > web-console/coverage/lcov.tmp && mv web-console/coverage/lcov.tmp web-console/coverage/lcov.info
ensure_free 1600 "the scanner"
# hard memory cap so the scanner can't take the VM down, sized for BOTH of its processes: the JVM (512 MB) and the
# JavaScript analyzer's Node.js (512 MB) plus overhead. A cap below that starves them: constant GC, no progress.
MSYS_NO_PATHCONV=1 docker run --rm --network railway_default --memory 1536m -e SONAR_SCANNER_JAVA_OPTS=-Xmx512m \
  -e SONAR_HOST_URL=http://sonarqube:9000 -e SONAR_TOKEN="$TOKEN" -e SONAR_SCANNER_OPTS=-Dsonar.javascript.node.maxspace=512 \
  -v "$HOST_DIR/web-console:/usr/src" sonarsource/sonar-scanner-cli:12.5 > reports/sonar-console-analysis.log 2>&1 \
  || { echo "web console analysis failed: see reports/sonar-console-analysis.log" >&2; exit 1; }
grep -E "ANALYSIS SUCCESSFUL" reports/sonar-console-analysis.log | sed 's/^.*INFO *//' | head -1

echo "== results (http://localhost:9000)"
sleep 10   # the server processes the reports in the background
for key in railway-platform railway-web-console; do
  gate=$(curl -s -u "$auth" "$SONAR/api/qualitygates/project_status?projectKey=$key" | sed -n 's/.*"projectStatus":{"status":"\([A-Z_]*\)".*/\1/p')
  measures=$(curl -s -u "$auth" "$SONAR/api/measures/component?component=$key&metricKeys=bugs,vulnerabilities,security_hotspots,code_smells,coverage,duplicated_lines_density,ncloc" \
    | grep -oE '"metric":"[a-z_]+","value":"[0-9.]+"' | sed -E 's/"metric":"([a-z_]+)","value":"([0-9.]+)"/\1=\2/' | tr '\n' ' ')
  printf "  %-22s quality gate: %-6s %s\n" "$key" "${gate:-?}" "$measures"
done
echo
echo "SonarQube keeps running so you can browse the results. To give its memory back:"
echo "  docker compose --profile quality stop sonarqube && docker compose start elasticsearch apm-server"
