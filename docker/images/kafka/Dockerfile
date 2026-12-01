# Official Kafka image + security fixes that upstream hasn't shipped yet (found by scripts/scan-vulnerabilities.sh):
#   - Alpine packages upgraded (openssl/libssl/libcrypto, brotli, ...)
#   - the broker's bundled compression libraries replaced by fixed releases: the broker decompresses record
#     batches sent by producers, so a decompression flaw is reachable over the network
# Drop this image (use apache/kafka directly) once a Kafka release ships these versions; Dependabot bumps the tag.
FROM apache/kafka:4.1.2

USER root
RUN apk upgrade --no-cache

ARG LZ4_VERSION=1.11.4
ARG LZ4_SHA256=58c8e0b813960d2a248e050c353baea73139b48a2ffc55382d42c69707e17325
ARG SNAPPY_VERSION=1.1.10.12
ARG SNAPPY_SHA256=1c03ce77b3f2e926c25a952612e372404d80bc88c6c8052bede964804fabd732
# checksums are pinned here (not fetched from the same server as the jar), so a tampered download fails the build
RUN set -eu; cd /opt/kafka/libs; \
    rm -f lz4-java-*.jar snappy-java-*.jar; \
    wget -q -O lz4-java-${LZ4_VERSION}.jar \
      https://repo1.maven.org/maven2/at/yawk/lz4/lz4-java/${LZ4_VERSION}/lz4-java-${LZ4_VERSION}.jar; \
    wget -q -O snappy-java-${SNAPPY_VERSION}.jar \
      https://repo1.maven.org/maven2/org/xerial/snappy/snappy-java/${SNAPPY_VERSION}/snappy-java-${SNAPPY_VERSION}.jar; \
    echo "${LZ4_SHA256}  lz4-java-${LZ4_VERSION}.jar" | sha256sum -c -; \
    echo "${SNAPPY_SHA256}  snappy-java-${SNAPPY_VERSION}.jar" | sha256sum -c -; \
    chmod 644 lz4-java-*.jar snappy-java-*.jar

USER appuser
