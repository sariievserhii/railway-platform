#!/bin/sh
# Creates the topics and the ACLs. With StandardAuthorizer and allow.everyone.if.no.acl.found=false,
# anything not granted here is denied: e.g. dispatch-service cannot publish fake "line closed" events.
set -eu
sh /opt/railway/client-admin.sh
K=/opt/kafka/bin
B=kafka:9092
C="--bootstrap-server $B --command-config /tmp/admin.properties"

for topic in railway.trip-events railway.line-events; do
  $K/kafka-topics.sh $C --create --if-not-exists --topic "$topic" --partitions 3 --replication-factor 1
done

acl() { $K/kafka-acls.sh $C --add "$@"; }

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

$K/kafka-acls.sh $C --list
echo "kafka-init done"
