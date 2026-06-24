#!/usr/bin/env bash
set -euo pipefail

require_identifier() {
  local name="$1"
  local value="$2"

  if [[ -z "${value}" ]]; then
    echo "Missing required value: ${name}" >&2
    exit 1
  fi

  if [[ ! "${value}" =~ ^[a-zA-Z_][a-zA-Z0-9_]*$ ]]; then
    echo "Invalid PostgreSQL identifier ${name}=${value}" >&2
    exit 1
  fi
}

require_simple_password() {
  local name="$1"
  local value="$2"

  if [[ -z "${value}" ]]; then
    echo "Missing required value: ${name}" >&2
    exit 1
  fi

  if [[ "${value}" == *"'"* ]]; then
    echo "Password ${name} must not contain single quote in local init script" >&2
    exit 1
  fi
}

create_role_if_missing() {
  local role_name="$1"
  local role_password="$2"

  echo "Ensuring role exists: ${role_name}"

  psql \
    --username "${POSTGRES_USER}" \
    --dbname "${POSTGRES_DB}" \
    --set ON_ERROR_STOP=1 \
    <<SQL
DO \$\$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM pg_catalog.pg_roles
    WHERE rolname = '${role_name}'
  ) THEN
    CREATE ROLE ${role_name} LOGIN PASSWORD '${role_password}';
  ELSE
    ALTER ROLE ${role_name} WITH PASSWORD '${role_password}';
  END IF;
END
\$\$;
SQL
}

create_database_if_missing() {
  local db_name="$1"
  local owner_name="$2"

  echo "Ensuring database exists: ${db_name} owned by ${owner_name}"

  psql \
    --username "${POSTGRES_USER}" \
    --dbname "${POSTGRES_DB}" \
    --set ON_ERROR_STOP=1 \
    <<SQL
SELECT 'CREATE DATABASE ${db_name} OWNER ${owner_name}'
WHERE NOT EXISTS (
  SELECT 1
  FROM pg_database
  WHERE datname = '${db_name}'
)\gexec

REVOKE CONNECT ON DATABASE ${db_name} FROM PUBLIC;
GRANT CONNECT ON DATABASE ${db_name} TO ${owner_name};
SQL

  psql \
    --username "${POSTGRES_USER}" \
    --dbname "${db_name}" \
    --set ON_ERROR_STOP=1 \
    <<SQL
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO ${owner_name};

ALTER DEFAULT PRIVILEGES IN SCHEMA public
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${owner_name};

ALTER DEFAULT PRIVILEGES IN SCHEMA public
GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO ${owner_name};
SQL
}

require_identifier "SAGA_DB_NAME" "${SAGA_DB_NAME}"
require_identifier "SAGA_DB_USER" "${SAGA_DB_USER}"
require_simple_password "SAGA_DB_PASSWORD" "${SAGA_DB_PASSWORD}"

require_identifier "SIMULATOR_DB_NAME" "${SIMULATOR_DB_NAME}"
require_identifier "SIMULATOR_DB_USER" "${SIMULATOR_DB_USER}"
require_simple_password "SIMULATOR_DB_PASSWORD" "${SIMULATOR_DB_PASSWORD}"

require_identifier "KEYCLOAK_DB_NAME" "${KEYCLOAK_DB_NAME}"
require_identifier "KEYCLOAK_DB_USER" "${KEYCLOAK_DB_USER}"
require_simple_password "KEYCLOAK_DB_PASSWORD" "${KEYCLOAK_DB_PASSWORD}"

create_role_if_missing "${SAGA_DB_USER}" "${SAGA_DB_PASSWORD}"
create_database_if_missing "${SAGA_DB_NAME}" "${SAGA_DB_USER}"

create_role_if_missing "${SIMULATOR_DB_USER}" "${SIMULATOR_DB_PASSWORD}"
create_database_if_missing "${SIMULATOR_DB_NAME}" "${SIMULATOR_DB_USER}"

create_role_if_missing "${KEYCLOAK_DB_USER}" "${KEYCLOAK_DB_PASSWORD}"
create_database_if_missing "${KEYCLOAK_DB_NAME}" "${KEYCLOAK_DB_USER}"

echo "POSTGRES_LOCAL_DATABASES_READY"
