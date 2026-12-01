#!/usr/bin/env sh
# Replays real attacks against the RUNNING stack and reports PASS/FAIL for each.
#   sh load-test/wait-ready.sh && sh scripts/security-check.sh
# Safe to re-run: the account used for the lockout test (viewer, a human account no script logs in with) is
# unlocked again at the end through Keycloak's admin API.
cd "$(dirname "$0")/.." || exit 1
# Requirements: curl >= 7.66 (--parallel), OpenSSL 3 (s_client -starttls postgres / -verify_hostname).
# macOS ships LibreSSL as "openssl": brew install openssl@3 and put $(brew --prefix openssl@3)/bin first in PATH.
openssl version 2>/dev/null | grep -qE '^OpenSSL [3-9]' || {
  echo "security-check needs OpenSSL 3.x as 'openssl' (found: $(openssl version 2>/dev/null || echo none))." >&2
  echo "macOS: brew install openssl@3 && export PATH=\"\$(brew --prefix openssl@3)/bin:\$PATH\"" >&2; exit 2; }
# generated secrets, see scripts/init-env.sh
set -a
# shellcheck source=/dev/null
. ./.env
set +a
E=${BASE_URL:-https://localhost}              # the public edge
KC=https://localhost:8443/auth                # Keycloak admin (this machine only)
REALM=$E/auth/realms/railway/protocol/openid-connect
J='Content-Type: application/json'
PASS=0; FAIL=0
check() { # $1 description, $2 expected, $3 actual
  if [ "$2" = "$3" ]; then PASS=$((PASS+1)); printf "  PASS  %-74s (%s)\n" "$1" "$3"
  else FAIL=$((FAIL+1)); printf "  FAIL  %-74s expected %s, got %s\n" "$1" "$2" "$3"; fi
}
# TLS verified against the internal CA. Windows (schannel) curl also needs revocation checks to be best-effort:
# a private CA publishes no CRL. Other curl builds don't need (and older ones don't know) that flag.
REVOKE=$(curl -V | grep -q Schannel && echo --ssl-revoke-best-effort)
c() { curl -s --cacert certs/ca.crt ${REVOKE:+"$REVOKE"} "$@"; }
code() { c -o /dev/null -w '%{http_code}' "$@"; }
json_field() { sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"; }
token() { # $1 role -> client-credentials token of railway-<role>-bot
  secret=$(eval echo \$"$(echo "$1" | tr '[:lower:]' '[:upper:]')_CLIENT_SECRET")
  c -X POST "$REALM/token" --data-urlencode grant_type=client_credentials \
    --data-urlencode "client_id=railway-$1-bot" --data-urlencode "client_secret=$secret" | json_field access_token
}
b64url() { base64 | tr -d '=\n' | tr '/+' '_-'; }
in_network() { docker exec -i railway-elasticsearch-1 "$@"; }       # an attacker foothold inside the Docker network
tls_verified() { # $1 host:port, [$2 starttls protocol] -> "verified" if the server proves its identity with our CA
  # shellcheck disable=SC2086
  echo | openssl s_client -connect "$1" -servername localhost -verify_hostname localhost -CAfile certs/ca.crt \
    ${2:+-starttls $2} 2>/dev/null | grep -q 'Verify return code: 0 (ok)' && echo verified || echo NOT-verified
}

VIEWER=$(token viewer); OPERATOR=$(token operator); DISPATCHER=$(token dispatcher); ADMIN=$(token admin)
KCADMIN=$(c -X POST "$KC/realms/master/protocol/openid-connect/token" --data-urlencode grant_type=password \
  --data-urlencode client_id=admin-cli --data-urlencode username=kcadmin \
  --data-urlencode "password=$KEYCLOAK_ADMIN_PASSWORD" | json_field access_token)
kc_admin() { c -H "Authorization: Bearer $KCADMIN" "$KC/admin/realms/railway$1"; }
EXP=$(( $(date +%s) + 600 ))
ADMIN_CLAIMS=$(printf '{"iss":"https://localhost/auth/realms/railway","aud":"railway-api","sub":"attacker","preferred_username":"attacker","roles":["ADMIN"],"exp":%s}' "$EXP" | b64url)

echo "== 1. Authentication and token forgery"
check "machine clients obtain Keycloak tokens (client credentials)" yes "$([ -n "$VIEWER" ] && [ -n "$ADMIN" ] && echo yes || echo no)"
check "no token -> rejected" 401 "$(code "$E/api/stations")"
H=$(printf '{"alg":"HS256","typ":"JWT"}' | b64url)
SIG=$(printf '%s.%s' "$H" "$ADMIN_CLAIMS" | openssl dgst -sha256 -hmac 'dev-only-secret-change-me-in-prod-0123456789' -binary | b64url)
check "admin token forged with the OLD committed HS256 secret" 401 "$(code -H "Authorization: Bearer $H.$ADMIN_CLAIMS.$SIG" "$E/api/trains")"
check "unsigned token (alg:none)" 401 "$(code -H "Authorization: Bearer $(printf '{"alg":"none"}' | b64url).$ADMIN_CLAIMS." "$E/api/trains")"
KEY=$(mktemp); openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$KEY" 2>/dev/null
H=$(printf '{"alg":"RS256","typ":"JWT","kid":"attacker"}' | b64url)
SIG=$(printf '%s.%s' "$H" "$ADMIN_CLAIMS" | openssl dgst -sha256 -sign "$KEY" -binary | b64url); rm -f "$KEY"
check "admin token signed with the attacker's own RSA key" 401 "$(code -H "Authorization: Bearer $H.$ADMIN_CLAIMS.$SIG" "$E/api/trains")"
V_HEAD=$(echo "$VIEWER" | cut -d. -f1); V_SIG=$(echo "$VIEWER" | cut -d. -f3)
check "real viewer token with roles edited to ADMIN (signature kept)" 401 "$(code -H "Authorization: Bearer $V_HEAD.$ADMIN_CLAIMS.$V_SIG" "$E/api/trains")"
check "genuine Keycloak token from another realm (master admin) is not accepted" 401 "$(code -H "Authorization: Bearer $KCADMIN" "$E/api/trains")"
check "the gateway's old home-made password login no longer exists" 404 "$(code -X POST -H "$J" -d '{"username":"admin","password":"x"}' "$E/auth/token")"
check "Keycloak JWKS exposes no private key material" 0 "$(c "$REALM/certs" | grep -cE '"(d|p|q|dp|dq|qi)":')"

echo "== 2. Identity provider (Keycloak): passwords, MFA, brute force"
check "password grant is disabled (passwords only on Keycloak's login page)" yes "$(c -X POST "$REALM/token" -d grant_type=password -d client_id=railway-web -d username=viewer --data-urlencode "password=$VIEWER_PASSWORD" | grep -q unauthorized_client && echo yes || echo no)"
REALM_JSON=$(kc_admin "")
check "realm requires TLS for every request" yes "$(echo "$REALM_JSON" | grep -q '"sslRequired":"all"' && echo yes || echo no)"
check "password policy: >= 12 chars, not the username, no reuse" yes "$(echo "$REALM_JSON" | grep -q 'length(12) and notUsername and passwordHistory(3)' && echo yes || echo no)"
check "brute-force detection is on" yes "$(echo "$REALM_JSON" | grep -q '"bruteForceProtected":true' && echo yes || echo no)"
check "login and admin events are recorded" yes "$(echo "$REALM_JSON" | grep -q '"eventsEnabled":true' && echo "$REALM_JSON" | grep -q '"adminEventsEnabled":true' && echo yes || echo no)"
login_page() { # $1 cookie jar -> the form's action URL of a fresh login page (authorization code + PKCE)
  c -c "$1" -b "$1" "$E/auth/realms/railway/protocol/openid-connect/auth?client_id=railway-web&response_type=code&scope=openid&redirect_uri=https://localhost/app&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256" \
    | sed -n 's/.*action="\([^"]*\)".*/\1/p' | sed 's/&amp;/\&/g'
}
login_as() { # $1 user, $2 password -> MFA | REJECTED | other
  jar=$(mktemp); action=$(login_page "$jar")
  # a correct password is answered with a redirect to the next step; a wrong one re-renders the form with an error
  page=$(c -b "$jar" -c "$jar" --data-urlencode "username=$1" --data-urlencode "password=$2" -w '\nREDIRECT:%{redirect_url}' "$action"); rm -f "$jar"
  if echo "$page" | grep -q 'REDIRECT:.*required-action?execution=CONFIGURE_TOTP'; then echo MFA
  elif echo "$page" | grep -qi 'Invalid username or password'; then echo REJECTED; else echo other; fi
}
check "correct password alone is not enough: TOTP second factor is demanded" MFA "$(login_as viewer "$VIEWER_PASSWORD")"
for i in 1 2 3 4 5; do login_as viewer "wrong-guess-$i-xxxxxx" >/dev/null; done
check "after 5 wrong guesses even the right password is refused (lockout)" REJECTED "$(login_as viewer "$VIEWER_PASSWORD")"
check "failed logins are visible as Keycloak events" yes "$([ "$(kc_admin '/events?type=LOGIN_ERROR&max=50' | grep -o '"type":"LOGIN_ERROR"' | wc -l)" -gt 0 ] && echo yes || echo no)"
VIEWER_ID=$(kc_admin '/users?username=viewer&exact=true' | sed -n 's/^\[{"id":"\([^"]*\)".*/\1/p')
[ -n "$VIEWER_ID" ] && c -X DELETE -H "Authorization: Bearer $KCADMIN" "$KC/admin/realms/railway/attack-detection/brute-force/users/$VIEWER_ID"
check "Keycloak admin console is not reachable through the edge" 403 "$(code "$E/auth/admin/master/console/")"
check "Keycloak admin REST API is not reachable through the edge" 403 "$(code -H "Authorization: Bearer $KCADMIN" "$E/auth/admin/realms/railway")"
check "master realm (Keycloak administrators) is not reachable through the edge" 403 "$(code "$E/auth/realms/master/.well-known/openid-configuration")"

echo "== 3. Authorization (privilege escalation)"
check "viewer tries to schedule a trip" 403 "$(code -X POST -H "Authorization: Bearer $VIEWER" -H "$J" "$E/api/trips" -d '{"trainNumber":"IC-743","lineCode":"L1","scheduledDeparture":"2026-12-01T08:00:00Z"}')"
check "operator (not dispatcher) tries to depart a trip" 403 "$(code -X POST -H "Authorization: Bearer $OPERATOR" "$E/api/trips/1/depart")"
check "viewer tries to close a line" 403 "$(code -X PATCH -H "Authorization: Bearer $VIEWER" -H "$J" "$E/api/lines/L1/status" -d '{"status":"CLOSED"}')"
check "non-admin reads actuator internals" 403 "$(code -H "Authorization: Bearer $OPERATOR" "$E/actuator/circuitbreakers")"
check "circuit-breaker fallback endpoint called directly" 403 "$(code -H "Authorization: Bearer $OPERATOR" "$E/fallback/line-service")"
check "anonymous health shows no internal details" 0 "$(c "$E/actuator/health" | grep -c components)"

echo "== 4. Input attacks and abuse"
check "SQL injection in a query parameter (handled as plain text)" 200 "$(code -H "Authorization: Bearer $VIEWER" "$E/api/stations?city=%27%20OR%20%271%27%3D%271")"
check "SQL injection returns no data" "[]" "$(c -H "Authorization: Bearer $VIEWER" "$E/api/stations?city=%27%20OR%20%271%27%3D%271")"
BIG=$(mktemp); { printf '{"name":"'; head -c 100000 /dev/zero | tr '\0' 'x'; printf '"}'; } > "$BIG"
check "oversized request body (100 KB) stopped at the edge" 413 "$(code -X POST -H "Authorization: Bearer $OPERATOR" -H "$J" "$E/api/stations" --data-binary @"$BIG")"; rm -f "$BIG"
check "table dump via huge page size (capped at 100)" 100 "$(c -H "Authorization: Bearer $VIEWER" "$E/api/trips?size=1000000" | sed -n 's/.*"size":\([0-9]*\).*/\1/p')"
check "lost update: PUT with a stale If-Match" 412 "$(code -X PUT -H "Authorization: Bearer $OPERATOR" -H "$J" -H 'If-Match: "999"' "$E/api/stations/LVIV" -d '{"code":"LVIV","name":"Lviv","city":"Lviv","platforms":8}')"
check "legitimate change by an operator still works (audited below)" 201 "$(code -X POST -H "Authorization: Bearer $OPERATOR" -H "$J" "$E/api/stations" -d "{\"code\":\"SEC-$(date +%s)\",\"name\":\"Audit probe\",\"city\":\"Test\",\"platforms\":1}")"
check "invalid input is a 400, not a 500" 400 "$(code -X POST -H "Authorization: Bearer $OPERATOR" -H "$J" "$E/api/stations" -d '{"code":"bad code!","name":"","city":"","platforms":-1}')"

echo "== 5. Floods (one process, 100 parallel streams; spawning a curl per request is far too slow)"
flood_config() { for i in $(seq 1 600); do printf 'url = "%s/api/lines"\noutput = "/dev/null"\nwrite-out = "%%{http_code}\\n"\n' "$1"; done; }
# (a) through the edge: nginx's per-IP limits answer before any Java code runs. Sent from a Linux container (one
# IP) because Windows curl can't exceed 100 req/s + burst over TLS on its own - which is exactly what's allowed.
edge_rejections() { docker logs railway-edge-1 2>/dev/null | grep -c 'limit_req=REJECTED'; }
BEFORE=$(edge_rejections)
RESULTS=$(flood_config https://edge | in_network curl -s --cacert config/certs/ca.crt --parallel --parallel-max 100 -H "Authorization: Bearer $VIEWER" -K -)
# counted in nginx's own log: a 429 could otherwise also come from the gateway's per-user limit
check "edge: flood from one IP (600 parallel requests) is throttled by nginx itself" yes "$([ "$(edge_rejections)" -gt "$BEFORE" ] && echo yes || echo no)"
check "edge: flood causes no 5xx" 0 "$(echo "$RESULTS" | grep -c '^5')"
AUTHFLOOD=$(for i in $(seq 1 60); do printf 'url = "%s/token"\noutput = "/dev/null"\nwrite-out = "%%{http_code}\\n"\n' "$REALM"; done \
  | c --parallel --parallel-max 30 -d grant_type=client_credentials -d client_id=railway-viewer-bot -d client_secret=wrong -K -)
check "edge: token-endpoint guessing (60 parallel) is rate-limited per IP" yes "$([ "$(echo "$AUTHFLOOD" | grep -c 429)" -gt 0 ] && echo yes || echo no)"
sleep 2
# (b) from inside the Docker network straight at the gateway (edge bypassed): the per-user limit in Redis holds,
# and another user keeps being served meanwhile
( sleep 0.5; for i in 1 2 3 4 5; do code -H "Authorization: Bearer $DISPATCHER" "$E/api/lines"; echo; sleep 0.2; done ) > other.tmp &
RESULTS=$(flood_config https://api-gateway:8443 | in_network curl -s --cacert config/certs/ca.crt --parallel --parallel-max 100 -H "Authorization: Bearer $VIEWER" -K -); wait
check "gateway: flood by one user (600 parallel, edge bypassed) is throttled" yes "$([ "$(echo "$RESULTS" | grep -c 429)" -gt 0 ] && echo yes || echo no)"
check "gateway: flood causes no 503s (no circuit opened by our own load)" 0 "$(echo "$RESULTS" | grep -c 503)"
check "gateway: another user is served normally during the flood" 5 "$(grep -c 200 other.tmp)"; rm -f other.tmp
# the counters expire within seconds, so look for the limiter's Lua script executions instead of keys
check "per-user limits are shared state in Redis (limiter scripts executed there)" yes "$([ "$(docker exec railway-redis-1 sh -c 'redis-cli --tls --cacert /certs/ca.crt -h redis info commandstats' 2>/dev/null | sed -n 's/^cmdstat_evalsha:calls=\([0-9]*\).*/\1/p;s/^cmdstat_eval:calls=\([0-9]*\).*/\1/p' | head -1)" -gt 0 ] 2>/dev/null && echo yes || echo no)"
check "circuit breakers still CLOSED after the floods" 0 "$(c -H "Authorization: Bearer $ADMIN" "$E/actuator/circuitbreakers" | grep -cE '"state":"(OPEN|HALF_OPEN)"')"

echo "== 5b. Web console"
CONSOLE_HEADERS=$(c -D - -o console.tmp "$E/")
check "console page is served" 1 "$(grep -c '<title>Railway Console' console.tmp)"
check "console CSP allows scripts from this origin only (no inline, no eval)" yes "$(echo "$CONSOLE_HEADERS" | grep -i '^content-security-policy:' | grep "script-src 'self'" | grep -qvE "unsafe-inline|unsafe-eval" && echo yes || echo no)"
check "console page contains no inline script (so the strict CSP can hold)" 0 "$(grep -cE '<script>|<script [^>]*>[^<]' console.tmp)"; rm -f console.tmp
check "console cannot be framed (clickjacking)" yes "$(echo "$CONSOLE_HEADERS" | grep -qi "frame-ancestors 'none'" && echo "$CONSOLE_HEADERS" | grep -qi '^x-frame-options: DENY' && echo yes || echo no)"
check "API keeps its stricter policy next to the console" yes "$(c -D - -o /dev/null "$E/api/stations" | grep -qi "^content-security-policy: default-src 'none'" && echo yes || echo no)"
check "login result cannot be sent to a foreign site (redirect_uri)" 400 "$(code "$E/auth/realms/railway/protocol/openid-connect/auth?client_id=railway-web&response_type=code&scope=openid&redirect_uri=https%3A%2F%2Fattacker.example%2F&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256")"

echo "== 5c. Swagger UI"
SWAGGER_HEADERS=$(c -D - -o /dev/null "$E/webjars/swagger-ui/index.html")
check "Swagger UI scripts from this origin only (inline styles only)" yes "$(echo "$SWAGGER_HEADERS" | grep -i '^content-security-policy:' | grep "script-src 'self';" | grep -qv "script-src 'self' 'unsafe" && echo yes || echo no)"
check "Swagger UI cannot be framed" yes "$(echo "$SWAGGER_HEADERS" | grep -qi "frame-ancestors 'none'" && echo yes || echo no)"
check "API descriptions are readable without a token (endpoints, no data)" 200 "$(code "$E/v3/api-docs/dispatch-service")"
check "'Try it out' without a token is rejected like any call" 401 "$(code "$E/api/trips")"
leaks=0; for p in "/v3/api-docs/dispatch-service/../../api/trips" "/v3/api-docs/dispatch-service/..%2F..%2Fapi%2Ftrips" "/v3/api-docs/dispatch-service%2F..%2F..%2Fapi%2Ftrips"; do c --path-as-is "$E$p" | grep -q "trainNumber" && leaks=$((leaks+1)); done
check "path tricks via the Swagger routes return no API data" 0 "$leaks"

echo "== 6. Transport security (TLS everywhere, plaintext refused)"
check "edge certificate verified (https://localhost)" verified "$(tls_verified localhost:443)"
check "plain HTTP is redirected to HTTPS" 301 "$(code http://localhost/api/stations)"
check "HSTS header is sent" 1 "$(c -D - -o /dev/null "$E/actuator/health" | grep -ci '^strict-transport-security: max-age=63072000')"
check "server version is not disclosed" 0 "$(c -D - -o /dev/null "$E/actuator/health" | grep -ci '^server: nginx/')"
check "Keycloak TLS verified" verified "$(tls_verified localhost:8443)"
check "Postgres TLS verified" verified "$(tls_verified localhost:15432 postgres)"
check "Postgres refuses unencrypted connections (even with the right password)" DENIED "$(docker exec -e PGPASSWORD="$STATION_DB_PASSWORD" railway-postgres-1 psql "host=localhost sslmode=disable user=station_svc dbname=station_db" -c 'select 1' >/dev/null 2>&1 && echo OK || echo DENIED)"
check "Kafka TLS verified" verified "$(tls_verified localhost:9094)"
check "Redis TLS verified" verified "$(tls_verified localhost:6379)"
check "Redis refuses plaintext" DENIED "$(docker exec railway-redis-1 sh -c 'redis-cli -h redis ping' 2>/dev/null | grep -q PONG && echo OK || echo DENIED)"
check "Redis refuses clients without the password" DENIED "$(docker exec railway-redis-1 sh -c 'env -u REDISCLI_AUTH redis-cli --tls --cacert /certs/ca.crt -h redis ping' 2>/dev/null | grep -q PONG && echo OK || echo DENIED)"
check "Elasticsearch TLS verified" verified "$(tls_verified localhost:9200)"
check "Elasticsearch refuses plaintext HTTP" no "$([ "$(code -u "elastic:$ELASTIC_PASSWORD" http://localhost:9200/)" = 200 ] && echo yes || echo no)"
check "APM server TLS verified" verified "$(tls_verified localhost:8200)"
check "gateway is not reachable from outside (only via the edge)" 000 "$(code --max-time 3 https://localhost:8080/api/stations)"

echo "== 7. Infrastructure (attacker inside the Docker network / on this host)"
# shellcheck disable=SC2016 # literal JSON: Eureka's port field is named "$"
ROGUE='{"instance":{"instanceId":"rogue","hostName":"evil","app":"DISPATCH-SERVICE","ipAddr":"6.6.6.6","status":"UP","port":{"$":8083,"@enabled":"true"},"dataCenterInfo":{"@class":"com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo","name":"MyOwn"}}}'
check "register a fake dispatch-service in Eureka (no credentials)" 401 "$(code -X POST -H "$J" -d "$ROGUE" http://localhost:8761/eureka/apps/DISPATCH-SERVICE)"
check "read Elasticsearch without credentials" 401 "$(code https://localhost:9200/_cat/indices)"
# explicit name: a wildcard would silently expand to "nothing readable" and return an empty 200
check "APM writer account cannot read trace data" 403 "$(code -u "apm_writer:$APM_ES_PASSWORD" "https://localhost:9200/traces-apm-default/_search")"
check "APM writer account cannot delete trace data" 403 "$(code -X POST -u "apm_writer:$APM_ES_PASSWORD" -H "$J" "https://localhost:9200/traces-apm-default/_delete_by_query" -d '{"query":{"match_all":{}}}')"
check "send fake telemetry to APM without the secret token" 401 "$(code -X POST -H 'Content-Type: application/x-protobuf' --data-binary 'x' https://localhost:8200/v1/traces)"
KAFKA_PRODUCE() { # $1 user, $2 password, $3 topic -> prints OK or DENIED
  docker exec railway-kafka-1 sh -c "printf 'security.protocol=SASL_SSL\nssl.truststore.location=/etc/kafka/secrets/truststore.p12\nssl.truststore.type=PKCS12\nssl.truststore.password=$TRUSTSTORE_PASSWORD\nsasl.mechanism=PLAIN\nsasl.jaas.config=org.apache.kafka.common.security.plain.PlainLoginModule required username=\"$1\" password=\"$2\";\n' > /tmp/p.properties; echo 'k:{\"forged\":true}' | timeout 25 /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:9092 --topic $3 --producer.config /tmp/p.properties --property parse.key=true --property key.separator=: --request-required-acks all 2>&1" | grep -qiE "Authorization|Authentication|not authorized|SaslAuthentication|Timeout|disconnected" && echo DENIED || echo OK
}
check "forge a 'line closed' Kafka event without credentials" DENIED "$(KAFKA_PRODUCE nobody wrong railway.line-events)"
check "dispatch's Kafka account forges a 'line closed' event" DENIED "$(KAFKA_PRODUCE dispatch_service "$KAFKA_DISPATCH_PASSWORD" railway.line-events)"
check "notification's Kafka account forges a trip event" DENIED "$(KAFKA_PRODUCE notification_service "$KAFKA_NOTIFICATION_PASSWORD" railway.trip-events)"
check "Kafka refuses SASL without TLS (credentials would travel in clear)" DENIED "$(docker exec railway-kafka-1 sh -c "printf 'security.protocol=SASL_PLAINTEXT\nsasl.mechanism=PLAIN\nsasl.jaas.config=org.apache.kafka.common.security.plain.PlainLoginModule required username=\"admin\" password=\"$KAFKA_ADMIN_PASSWORD\";\n' > /tmp/pt.properties; timeout 20 /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --command-config /tmp/pt.properties --list 2>&1" | grep -q 'railway\.' && echo OK || echo DENIED)"
check "old default DB credentials railway/railway" DENIED "$(docker exec -e PGPASSWORD=railway railway-postgres-1 psql -h localhost -U railway -d station_db -c 'select 1' >/dev/null 2>&1 && echo OK || echo DENIED)"
check "station's DB account reads dispatch's database" DENIED "$(docker exec -e PGPASSWORD="$STATION_DB_PASSWORD" railway-postgres-1 psql -h localhost -U station_svc -d dispatch_db -c 'select 1' >/dev/null 2>&1 && echo OK || echo DENIED)"
PUBLIC=$(docker ps --filter label=com.docker.compose.project=railway --format '{{.Ports}}' | tr ',' '\n' | grep -oE '0\.0\.0\.0:[0-9]+' | sort -u | tr '\n' ' ' | sed 's/ $//')
check "only the edge listens on all interfaces" "0.0.0.0:443 0.0.0.0:80" "$PUBLIC"
check "services run as non-root" "10001" "$(docker exec railway-dispatch-service-1 id -u)"

echo "== 8. Audit trail"
GW_LOG=$(docker logs railway-api-gateway-1 2>&1)
check "gateway audits authentication failures" yes "$(echo "$GW_LOG" | grep -q 'AUDIT.*authentication-failed' && echo yes || echo no)"
EDGE_IP=$(docker inspect railway-edge-1 --format '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}')
check "gateway audits access denials with the client's IP (not the edge proxy's)" yes "$(echo "$GW_LOG" | grep -E 'AUDIT.*access-denied' | tail -1 | grep -qE "from [0-9.]+$" && ! echo "$GW_LOG" | grep -E 'AUDIT.*access-denied' | grep -q "from $EDGE_IP$" && echo yes || echo no)"
check "gateway audits rate limiting" yes "$(echo "$GW_LOG" | grep -qE 'AUDIT.*(rate|concurrency)-limited' && echo yes || echo no)"
check "services audit who changed what" yes "$(docker compose logs dispatch-service line-service station-service 2>&1 | grep -q 'AUDIT.*change user=' && echo yes || echo no)"

echo "== 9. Secrets"
LEAKED=0; for k in ADMIN_PASSWORD ADMIN_CLIENT_SECRET KEYCLOAK_ADMIN_PASSWORD EUREKA_PASSWORD POSTGRES_PASSWORD KAFKA_ADMIN_PASSWORD REDIS_PASSWORD ELASTIC_PASSWORD APM_SECRET_TOKEN; do
  v=$(eval echo \$$k); [ -n "$v" ] && git grep -q -- "$v" && LEAKED=$((LEAKED+1)); done
check "generated secrets appear in no tracked file" 0 "$LEAKED"
check ".env is ignored by git" yes "$(git check-ignore -q .env && echo yes || echo no)"
check "TLS private keys are ignored by git" yes "$(git check-ignore -q certs/ca.key && echo yes || echo no)"

echo
echo "RESULT: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
