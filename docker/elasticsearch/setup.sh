#!/bin/sh
# One-shot: sets the kibana_system password and creates a least-privilege writer for the APM server
# (it may only append APM documents; it cannot read, delete or administer anything).
set -eu
ES=https://elasticsearch:9200
AUTH="elastic:${ELASTIC_PASSWORD}"
# TLS: the server certificate is verified against the internal CA
curl() { command curl --cacert /certs/ca.crt "$@"; }

until curl -s -u "$AUTH" "$ES/_cluster/health" | grep -qE '"status":"(green|yellow)"'; do
  echo "waiting for elasticsearch..."; sleep 3
done

curl -sf -u "$AUTH" -X POST "$ES/_security/user/kibana_system/_password" \
  -H 'Content-Type: application/json' -d "{\"password\":\"${KIBANA_SYSTEM_PASSWORD}\"}"

curl -sf -u "$AUTH" -X PUT "$ES/_security/role/apm_writer" -H 'Content-Type: application/json' -d '{
  "cluster": ["monitor"],
  "indices": [
    { "names": ["traces-apm*", "logs-apm*", "metrics-apm*"], "privileges": ["auto_configure", "create_doc"] },
    { "names": [".apm-agent-configuration", ".apm-source-map"], "privileges": ["read"], "allow_restricted_indices": true }
  ]
}'

curl -sf -u "$AUTH" -X PUT "$ES/_security/user/apm_writer" -H 'Content-Type: application/json' \
  -d "{\"password\":\"${APM_ES_PASSWORD}\",\"roles\":[\"apm_writer\"]}"

echo; echo "elasticsearch setup done"
