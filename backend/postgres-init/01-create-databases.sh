#!/bin/sh
# Runs once, when the Postgres data volume is empty.
# Creates one database and one owner user per service, so no service can read another's data.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<EOSQL
CREATE USER auth_user WITH PASSWORD '${AUTH_DB_PASSWORD}';
CREATE DATABASE auth_db OWNER auth_user;
REVOKE ALL ON DATABASE auth_db FROM PUBLIC;

CREATE USER order_user WITH PASSWORD '${ORDER_DB_PASSWORD}';
CREATE DATABASE order_db OWNER order_user;
REVOKE ALL ON DATABASE order_db FROM PUBLIC;

CREATE USER analytics_user WITH PASSWORD '${ANALYTICS_DB_PASSWORD}';
CREATE DATABASE analytics_db OWNER analytics_user;
REVOKE ALL ON DATABASE analytics_db FROM PUBLIC;
EOSQL
