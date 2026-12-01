#!/usr/bin/env sh
# Waits until every route answers 200 THROUGH the edge and the gateway (not just "registered in Eureka": an
# instance can be listed while its JVM is still booting) and all gateway circuit breakers are CLOSED.
# Tokens: Keycloak client-credentials grant; client secrets come from .env (scripts/init-env.sh).
# TLS: certificates are verified against the internal CA (certs/ca.crt).
cd "$(dirname "$0")/.." || exit 1
# generated secrets, see scripts/init-env.sh
set -a
# shellcheck source=/dev/null
. ./.env
set +a
BASE=${BASE_URL:-https://localhost}
# Windows (schannel) curl fails on a private CA without a CRL unless revocation checks are best-effort;
# other curl builds verify the same way without that flag (and older ones would reject it)
REVOKE=$(curl -V | grep -q Schannel && echo --ssl-revoke-best-effort)
CURL="curl -s --cacert certs/ca.crt ${REVOKE}"

token() { # $1 = role (admin, viewer, ...), $2 = client secret
  $CURL -X POST "$BASE/auth/realms/railway/protocol/openid-connect/token" \
    --data-urlencode grant_type=client_credentials --data-urlencode "client_id=railway-$1-bot" \
    --data-urlencode "client_secret=$2" | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'
}

for _ in $(seq 1 100); do
  VIEWER=$(token viewer "$VIEWER_CLIENT_SECRET")
  ok=0
  if [ -n "$VIEWER" ]; then
    for path in /api/stations /api/lines /api/trains /api/trips /api/notifications; do
      code=$($CURL -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $VIEWER" "$BASE$path")
      [ "$code" = "200" ] && ok=$((ok + 1))
    done
  fi
  if [ "$ok" = "5" ]; then
    ADMIN=$(token admin "$ADMIN_CLIENT_SECRET")
    if ! $CURL -H "Authorization: Bearer $ADMIN" "$BASE/actuator/circuitbreakers" | grep -qE '"state":"(OPEN|HALF_OPEN)"'; then
      echo "all routes ready, all circuit breakers CLOSED"; exit 0
    fi
  fi
  sleep 3
done
echo "timed out waiting for routes ($ok/5 ready)" >&2
exit 1
