#!/usr/bin/env bash

# Script kiểm tra readiness của hạ tầng local MVP.
# Xác nhận Docker Compose hợp lệ, PostgreSQL/Keycloak hoạt động, token local cấp được và DMS volume đọc/ghi được.

set -euo pipefail

ENV_FILE=".env.local"
WRITE_EVIDENCE="false"
EVIDENCE_DIR="evidence/phase-2"

if [[ "${1:-}" == "--evidence" ]]; then
  WRITE_EVIDENCE="true"
fi

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: ${ENV_FILE} not found." >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
source "${ENV_FILE}"
set +a

if [[ "${WRITE_EVIDENCE}" == "true" ]]; then
  mkdir -p "${EVIDENCE_DIR}"
fi

record() {
  local name="$1"
  local content="$2"

  echo "${content}"

  if [[ "${WRITE_EVIDENCE}" == "true" ]]; then
    printf '%s\n' "${content}" >"${EVIDENCE_DIR}/${name}"
  fi
}

echo "Checking Docker Compose configuration..."
docker compose --env-file "${ENV_FILE}" config >/dev/null
record "compose-config.txt" "COMPOSE_CONFIG_OK"

echo "Checking running containers..."
docker compose --env-file "${ENV_FILE}" ps
if [[ "${WRITE_EVIDENCE}" == "true" ]]; then
  docker compose --env-file "${ENV_FILE}" ps >"${EVIDENCE_DIR}/compose-ps.txt"
fi

echo "Checking PostgreSQL readiness..."
docker compose --env-file "${ENV_FILE}" exec -T postgresql \
  pg_isready -U "${POSTGRES_ADMIN_USER:-postgres}" -d "${POSTGRES_DEFAULT_DB:-postgres}" >/dev/null
record "postgres-ready.txt" "POSTGRES_READY_OK"

echo "Checking PostgreSQL local databases..."
{
  echo "Expected databases:"
  echo "  ${SAGA_DB_NAME:-saga_db}"
  echo "  ${SIMULATOR_DB_NAME:-simulator_db}"
  echo "  ${KEYCLOAK_DB_NAME:-keycloak_db}"
  docker compose --env-file "${ENV_FILE}" exec -T postgresql \
    psql -U "${POSTGRES_ADMIN_USER:-postgres}" -d "${POSTGRES_DEFAULT_DB:-postgres}" \
    -Atc "select datname from pg_database where datname in ('${SAGA_DB_NAME:-saga_db}', '${SIMULATOR_DB_NAME:-simulator_db}', '${KEYCLOAK_DB_NAME:-keycloak_db}') order by datname;"
} | tee /tmp/digital-lending-postgres-db-check.txt

if [[ "${WRITE_EVIDENCE}" == "true" ]]; then
  cp /tmp/digital-lending-postgres-db-check.txt "${EVIDENCE_DIR}/postgres-db-access-check.txt"
fi

echo "Checking Keycloak realm..."
REALM="${KEYCLOAK_REALM:-digital-lending-mvp}"
# Keycloak needs some time after start, longer on the first realm import. Wait up to two minutes.
curl -fsS --retry 60 --retry-delay 2 --retry-max-time 120 --retry-all-errors \
  --connect-timeout 3 --max-time 10 \
  "http://127.0.0.1:8446/realms/${REALM}/.well-known/openid-configuration" |
  jq '{issuer, token_endpoint, jwks_uri}' >/tmp/digital-lending-keycloak-health.json
record "keycloak-health.txt" "KEYCLOAK_REALM_OK"

if [[ "${WRITE_EVIDENCE}" == "true" ]]; then
  cp /tmp/digital-lending-keycloak-health.json "${EVIDENCE_DIR}/keycloak-health.json"
fi

echo "Checking Customer token issuance..."
CUSTOMER_TOKEN_LENGTH="$(
  ./scripts/get-token.sh customer | jq -r '.access_token' | awk '{ print length($0) }'
)"
if [[ "${CUSTOMER_TOKEN_LENGTH}" -le 0 ]]; then
  echo "ERROR: customer token was empty." >&2
  exit 1
fi
record "keycloak-token-customer.txt" "CUSTOMER_TOKEN_OK length=${CUSTOMER_TOKEN_LENGTH}"

echo "Checking Operator token issuance..."
OPERATOR_TOKEN_LENGTH="$(
  ./scripts/get-token.sh operator | jq -r '.access_token' | awk '{ print length($0) }'
)"
if [[ "${OPERATOR_TOKEN_LENGTH}" -le 0 ]]; then
  echo "ERROR: operator token was empty." >&2
  exit 1
fi
record "keycloak-token-operator.txt" "OPERATOR_TOKEN_OK length=${OPERATOR_TOKEN_LENGTH}"

echo "Checking Service token issuance..."
SERVICE_TOKEN_LENGTH="$(
  ./scripts/get-token.sh service | jq -r '.access_token' | awk '{ print length($0) }'
)"
if [[ "${SERVICE_TOKEN_LENGTH}" -le 0 ]]; then
  echo "ERROR: service token was empty." >&2
  exit 1
fi
record "keycloak-token-service.txt" "SERVICE_TOKEN_OK length=${SERVICE_TOKEN_LENGTH}"

echo "Checking DMS binary volume existence and local read/write..."
DMS_VOLUME_NAME="digital_lending_dms_binary_volume"
DMS_CHECK_FILE="phase-2-dms-volume-check.txt"
DMS_CHECK_CONTENT="DMS_VOLUME_RW_OK"

docker volume inspect "${DMS_VOLUME_NAME}" >/dev/null

docker run --rm \
  -v "${DMS_VOLUME_NAME}:/dms" \
  postgres:16-alpine \
  sh -c "printf '%s\n' '${DMS_CHECK_CONTENT}' > /dms/${DMS_CHECK_FILE} && grep -q '${DMS_CHECK_CONTENT}' /dms/${DMS_CHECK_FILE}"

record "dms-volume-check.txt" "DMS_VOLUME_EXISTS_AND_RW_OK"

echo "LOCAL_INFRASTRUCTURE_HEALTH_OK"
