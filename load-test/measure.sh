#!/usr/bin/env sh
# Measures one JVM configuration under the k6 load test, identically every time, so configurations can be compared:
#   1. (re)deploys the Java services with the given JVM options / CPU limit
#   2. waits until every route answers, then a short warm-up run (discarded: the JIT compiler warms up)
#   3. the measured k6 run; GC pauses are taken from the GC log (-Xlog:gc) of exactly that window
#
#   JVM_OPTS='-XX:+UseSerialGC -Xlog:gc:stdout:uptime,level,tags' JVM_CPUS=0 sh load-test/measure.sh serial
#   sh load-test/measure.sh g1          # compose defaults
# JVM_CPUS=0 means no CPU limit. The JVM options must include -Xlog:gc:stdout for the GC part of the report.
# Report: reports/perf/<label>.txt (git-ignored)
cd "$(dirname "$0")/.." || exit 1
export MSYS_NO_PATHCONV=1
LABEL=${1:?usage: measure.sh <label>}
DURATION=${DURATION:-60s}
OUT=reports/perf; mkdir -p "$OUT"; REPORT="$OUT/$LABEL.txt"
JAVA_SERVICES="discovery-server api-gateway station-service line-service dispatch-service notification-service"
HOST_DIR=$(pwd -W 2>/dev/null || pwd)

k6() { # $1 duration
  docker run --rm --network railway_default --env-file .env -e SSL_CERT_FILE=/certs/ca.crt -e DURATION="$1" \
    -v "$HOST_DIR/certs/ca.crt:/certs/ca.crt:ro" -v "$HOST_DIR/load-test:/scripts" grafana/k6:1.8.3 \
    run --quiet --summary-trend-stats="avg,med,p(95),p(99),max" /scripts/railway-load.js
}

echo "== $LABEL: JVM_OPTS='${JVM_OPTS:-<compose default>}' JVM_CPUS=${JVM_CPUS:-<compose default>}"
# shellcheck disable=SC2086 # list of service names
docker compose up -d --force-recreate $JAVA_SERVICES 2>&1 | grep -iE "error|fail"
sh load-test/wait-ready.sh || exit 1
echo "== warm-up (discarded)"; k6 20s > /dev/null 2>&1
sleep 5
START=$(date -u +%Y-%m-%dT%H:%M:%SZ)
echo "== measured run ($DURATION) from $START"
k6 "$DURATION" > "$OUT/$LABEL.k6.txt" 2>&1

{
  echo "configuration: $LABEL"
  echo "JVM_OPTS=${JVM_OPTS:-<compose default>}"
  echo "JVM_CPUS=${JVM_CPUS:-<compose default>}"
  echo "measured from $START"
  echo
  echo "--- k6"
  grep -E "http_req_duration|http_req_failed|http_reqs|checks_succeeded|\{ scenario:" "$OUT/$LABEL.k6.txt"
  echo
  echo "--- GC pauses during the measured run (from -Xlog:gc)"
  printf "%-24s %8s %10s %9s %9s %9s %s\n" service pauses total_ms p50_ms p99_ms max_ms collector
  # shellcheck disable=SC2086 # list of service names
  for c in $(docker compose ps --format '{{.Name}}' $JAVA_SERVICES); do
    # e.g. [12.3s][info][gc] GC(7) Pause Young (Normal) (G1 Evacuation Pause) 40M->9M(296M) 3.456ms
    docker logs --since "$START" "$c" 2>&1 | grep -E '\]\[gc\] GC\([0-9]+\) Pause' > "$OUT/.gc.tmp"
    gcname=$(grep -oE 'Pause (Young|Full|Remark|Cleanup)' "$OUT/.gc.tmp" | sort | uniq -c | tr -s ' ' | tr '\n' ',' | sed 's/,$//')
    grep -oE '[0-9]+\.[0-9]+ms$' "$OUT/.gc.tmp" | sed 's/ms$//' | sort -n | awk -v svc="$c" -v kinds="$gcname" '
      { v[NR]=$1; sum+=$1 }
      END {
        if (NR == 0) { printf "%-24s %8d %10s %9s %9s %9s\n", svc, 0, "-", "-", "-", "-"; exit }
        p50=v[int((NR-1)*0.50)+1]; p99=v[int((NR-1)*0.99)+1]
        printf "%-24s %8d %10.1f %9.2f %9.2f %9.2f %s\n", svc, NR, sum, p50, p99, v[NR], kinds }'
  done
  rm -f "$OUT/.gc.tmp"
  echo
  echo "--- memory (container) after the run"
  # shellcheck disable=SC2046,SC2086 # lists of container and service names
  docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' $(docker compose ps -q $JAVA_SERVICES) | sed 's/^railway-//'
} > "$REPORT"
cat "$REPORT"
