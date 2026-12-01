#!/bin/sh
# Database-per-service with least privilege: each service gets its own login that owns only its database.
# A compromised service cannot read or modify another service's data. Passwords come from the environment.
set -eu

create() { # $1 = database, $2 = user, $3 = password
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-EOSQL
	CREATE USER $2 WITH PASSWORD '$3';
	CREATE DATABASE $1 OWNER $2;
	REVOKE ALL ON DATABASE $1 FROM PUBLIC;
EOSQL
}

create station_db      station_svc      "$STATION_DB_PASSWORD"
create line_db         line_svc         "$LINE_DB_PASSWORD"
create dispatch_db     dispatch_svc     "$DISPATCH_DB_PASSWORD"
create notification_db notification_svc "$NOTIFICATION_DB_PASSWORD"
create keycloak_db     keycloak         "$KEYCLOAK_DB_PASSWORD"
create sonar_db        sonar            "$SONAR_DB_PASSWORD"   # optional SonarQube (also created by scripts/sonar-scan.sh)
