#!/bin/sh
# Creates the topics and the ACLs. With StandardAuthorizer and allow.everyone.if.no.acl.found=false,
# anything not granted here is denied: e.g. dispatch-service cannot publish fake "line closed" events.
set -eu
sh /opt/railway/client-admin.sh
# admin CLI tools against the broker, authenticated with the admin client config written above
topics() { /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --command-config /tmp/admin.properties "$@"; }
acls()   { /opt/kafka/bin/kafka-acls.sh   --bootstrap-server kafka:9092 --command-config /tmp/admin.properties "$@"; }

for topic in railway.trip-events railway.line-events; do
  topics --create --if-not-exists --topic "$topic" --partitions 3 --replication-factor 1
done

acl() { acls --add "$@"; }

# line-service: produces line status changes
acl --allow-principal User:line_service --operation Write --operation Describe --topic railway.line-events
# dispatch-service: produces trip events, consumes line events
acl --allow-principal User:dispatch_service --operation Write --operation Describe --topic railway.trip-events
acl --allow-principal User:dispatch_service --operation Read --operation Describe --topic railway.line-events
acl --allow-principal User:dispatch_service --operation Read --group dispatch-service
# notification-service: consumes both, produces nothing
acl --allow-principal User:notification_service --operation Read --operation Describe \
    --topic railway.trip-events --topic railway.line-events
acl --allow-principal User:notification_service --operation Read --group notification-service

acls --list
echo "kafka-init done"
