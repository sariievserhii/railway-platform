#!/usr/bin/env sh
# Creates a private certificate authority and one TLS certificate per server (into ./certs, git-ignored).
#   sh scripts/init-certs.sh          -> creates what is missing
#   sh scripts/init-certs.sh --force  -> regenerates everything
# Production: replace with certificates from your real CA (e.g. Let's Encrypt for the edge, an internal CA or
# cert-manager for infrastructure). Needs openssl (any 3.x) and Docker (or a local JDK) for the Java truststore.
set -eu
cd "$(dirname "$0")/.."
[ -f .env ] || { echo "run scripts/init-env.sh first"; exit 1; }
# generated secrets, see scripts/init-env.sh
set -a
# shellcheck source=/dev/null
. ./.env
set +a
D=certs
[ "${1:-}" = "--force" ] && rm -rf "$D"
mkdir -p "$D"
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'  # Git Bash: don't rewrite "/CN=..." into Windows paths

if [ ! -f "$D/ca.crt" ]; then
  openssl req -x509 -newkey rsa:3072 -sha256 -days 3650 -nodes -keyout "$D/ca.key" -out "$D/ca.crt" \
    -subj "/CN=Railway Platform Internal CA" -addext "basicConstraints=critical,CA:TRUE" \
    -addext "keyUsage=critical,keyCertSign,cRLSign" 2>/dev/null
  echo "created CA"
fi

# name -> DNS names it must be valid for (Docker service name for internal clients, localhost for this host)
issue() {
  name=$1; shift
  [ -f "$D/$name.crt" ] && return 0
  san=$(for h in "$@"; do printf 'DNS:%s,' "$h"; done)IP:127.0.0.1
  openssl req -newkey rsa:2048 -nodes -keyout "$D/$name.key" -out "$D/$name.csr" -subj "/CN=$1" 2>/dev/null
  printf 'subjectAltName=%s\nbasicConstraints=CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth,clientAuth\n' "$san" > "$D/$name.ext"
  openssl x509 -req -in "$D/$name.csr" -CA "$D/ca.crt" -CAkey "$D/ca.key" -CAcreateserial -days 397 -sha256 \
    -extfile "$D/$name.ext" -out "$D/$name.crt" 2>/dev/null
  rm -f "$D/$name.csr" "$D/$name.ext"
  echo "issued $name ($*)"
}
issue edge          localhost edge
issue api-gateway   api-gateway localhost
issue keycloak      keycloak localhost
issue postgres      postgres localhost
issue kafka         kafka localhost
issue elasticsearch elasticsearch localhost
issue kibana        kibana localhost
issue apm-server    apm-server localhost
issue redis         redis localhost

# Kafka broker key store (PKCS12: key + certificate chain)
if [ ! -f "$D/kafka.keystore.p12" ]; then
  openssl pkcs12 -export -inkey "$D/kafka.key" -in "$D/kafka.crt" -certfile "$D/ca.crt" -name kafka \
    -out "$D/kafka.keystore.p12" -passout "pass:$KAFKA_KEYSTORE_PASSWORD"
  echo "created kafka keystore"
fi

# Java truststore with the CA, used by every JVM (services, gateway, Kafka clients)
if [ ! -f "$D/truststore.p12" ]; then
  # keytool from a local JDK, otherwise from the same JRE image the services run on (works on any OS with
  # Docker, which the stack needs anyway). openssl's -jdktrust is not an option: it needs OpenSSL >= 3.2,
  # newer than e.g. Debian 12 / Ubuntu 22.04 ship.
  if command -v keytool >/dev/null 2>&1; then
    keytool -importcert -noprompt -alias railway-ca -file "$D/ca.crt" -keystore "$D/truststore.p12" \
      -storetype PKCS12 -storepass "$TRUSTSTORE_PASSWORD" >/dev/null
  else
    HOST_DIR=$(pwd -W 2>/dev/null || pwd)
    docker run --rm -e STOREPASS="$TRUSTSTORE_PASSWORD" -v "$HOST_DIR/$D:/certs" eclipse-temurin:25-jre \
      sh -c 'keytool -importcert -noprompt -alias railway-ca -file /certs/ca.crt -keystore /certs/truststore.p12 \
        -storetype PKCS12 -storepass "$STOREPASS" >/dev/null && chmod 644 /certs/truststore.p12'
  fi
  echo "created truststore"
fi

# containers run as various non-root users and must read their own key; the directory itself stays git-ignored
chmod 644 "$D"/*.crt "$D"/*.key "$D"/*.p12 2>/dev/null || true
echo "certificates in ./$D (CA: $D/ca.crt)"
