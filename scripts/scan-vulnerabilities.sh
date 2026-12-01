#!/usr/bin/env sh
# Known-vulnerability scan with Trivy (no account or API key needed):
#   - every image the stack runs: OS packages AND the Java libraries inside our boot jars
#   - the repository itself: accidentally committed secrets
# Reports HIGH and CRITICAL findings that already have a fix (nothing to act on otherwise).
#   sh scripts/scan-vulnerabilities.sh            # all images (build ours first: docker compose build)
#   sh scripts/scan-vulnerabilities.sh ours       # only our service images (fast, for CI on every build)
# Exit code 1 when anything was found, so CI can fail the build. Full reports: reports/trivy/*.txt (git-ignored, survives mvn clean)
cd "$(dirname "$0")/.." || exit 1
export MSYS_NO_PATHCONV=1   # Git Bash on Windows: keep /var/run/docker.sock etc. as Linux paths
TRIVY_IMAGE=aquasec/trivy:0.76.2
OUT=reports/trivy; mkdir -p "$OUT"
HOST_DIR=$(pwd -W 2>/dev/null || pwd)

# Docker's socket: the standard path (Linux, Docker Desktop on macOS/Windows) or a rootless/custom DOCKER_HOST
case "${DOCKER_HOST:-}" in unix://*) SOCK=${DOCKER_HOST#unix://} ;; *) SOCK=/var/run/docker.sock ;; esac

trivy() { # vulnerability DB cached in a named volume: downloaded once, then refreshed daily
  docker run --rm -v "$SOCK:/var/run/docker.sock" -v railway-trivy-cache:/root/.cache/ \
    -v "$HOST_DIR:/src:ro" "$TRIVY_IMAGE" "$@"
}

# our services, built from this repo's Java modules (the patched infrastructure images carry a version tag)
OURS=$(docker compose config --images | grep -E '^railway-[a-z-]+$' | sort -u)
if [ "$1" = "ours" ]; then IMAGES=$OURS
elif [ $# -gt 0 ]; then IMAGES="$*"                  # specific images: sh scripts/scan-vulnerabilities.sh nginx:1.30.8
else IMAGES=$(docker compose --profile ui --profile tools config --images | sort -u); fi

FOUND=0
printf "%-48s %8s %6s\n" IMAGE CRITICAL HIGH
for image in $IMAGES; do
  report="$OUT/$(echo "$image" | tr '/:' '__').txt"
  trivy image --quiet --timeout 20m --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed --format table \
    "$image" > "$report" 2>&1
  if grep -qE 'FATAL|ERROR' "$report"; then   # a scan that failed must never look like a clean result
    printf "%-48s %15s\n" "$image" "SCAN ERROR"; FOUND=1; continue
  fi
  crit=$(grep -oE 'CRITICAL: [0-9]+' "$report" | awk '{s+=$2} END {print s+0}')
  high=$(grep -oE 'HIGH: [0-9]+' "$report" | awk '{s+=$2} END {print s+0}')
  printf "%-48s %8s %6s\n" "$image" "$crit" "$high"
  [ $((crit + high)) -gt 0 ] && FOUND=1
done

echo
echo "== secrets committed to the repository"
trivy fs --quiet --scanners secret --skip-dirs /src/target --skip-dirs /src/certs --skip-files /src/.env \
  --format table /src > "$OUT/repository-secrets.txt" 2>&1
if grep -qE 'Total: [1-9]' "$OUT/repository-secrets.txt"; then cat "$OUT/repository-secrets.txt"; FOUND=1
else echo "none"; fi

echo
[ "$FOUND" -eq 0 ] && echo "RESULT: no fixable HIGH/CRITICAL vulnerabilities" || echo "RESULT: findings above - details in $OUT/"
exit "$FOUND"
