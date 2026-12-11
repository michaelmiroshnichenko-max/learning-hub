#!/bin/sh
# Runs once on an empty data volume (docker-entrypoint-initdb.d): one database and role each for the app and
# Keycloak (ADR 0007). Passwords come from the environment, never from this file.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
    -v app_password="$LEARNINGHUB_DB_PASSWORD" \
    -v keycloak_password="$KEYCLOAK_DB_PASSWORD" <<'SQL'
CREATE ROLE learninghub LOGIN PASSWORD :'app_password';
CREATE DATABASE learninghub OWNER learninghub;
CREATE ROLE keycloak LOGIN PASSWORD :'keycloak_password';
CREATE DATABASE keycloak OWNER keycloak;
SQL
