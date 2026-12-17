# Generic runtime image for any service module.
# Build jars first:  ./mvnw clean package -DskipTests
# Then:              docker compose up --build
FROM eclipse-temurin:25-jre
ARG MODULE
# Security fixes the base image hasn't shipped yet (found by scripts/scan-vulnerabilities.sh):
#   - Ubuntu packages upgraded (glibc CVE-2026-136270, ...)
#   - pebble removed: a Go service manager built with an outdated Go standard library; the JVM is our only process,
#     so nothing uses it
# unprivileged user: a compromised JVM is not root inside the container
RUN apt-get update \
 && DEBIAN_FRONTEND=noninteractive apt-get upgrade -y --no-install-recommends \
 && rm -rf /var/lib/apt/lists/* \
 && rm -f /usr/bin/pebble \
 && groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
WORKDIR /app
COPY --chown=app:app ${MODULE}/target/${MODULE}-*.jar app.jar
USER 10001:10001
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
