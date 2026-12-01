#!/bin/sh
# Writes an admin client config for the Kafka CLI tools (used by healthcheck and kafka-init): SASL over TLS,
# the broker certificate verified against the internal CA (truststore) including its host name.
# The variables are RAILWAY_* on purpose: the apache/kafka image turns every KAFKA_* variable into a broker property.
cat > /tmp/admin.properties <<EOF
security.protocol=SASL_SSL
ssl.truststore.location=/etc/kafka/secrets/truststore.p12
ssl.truststore.type=PKCS12
ssl.truststore.password=${RAILWAY_TRUSTSTORE_PASSWORD}
sasl.mechanism=PLAIN
sasl.jaas.config=org.apache.kafka.common.security.plain.PlainLoginModule required username="admin" password="${RAILWAY_KAFKA_ADMIN_PASSWORD}";
EOF
