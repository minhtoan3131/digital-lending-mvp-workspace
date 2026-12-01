#!/usr/bin/env bash
#
# Checks that the local infrastructure is ready: the Compose file is valid, PostgreSQL answers and
# has the three databases, the Keycloak realm is up and gives tokens, and the DMS volume can be
# written. It leaves no file behind.
#
# Usage: scripts/local/check-infra.sh   (works from any directory)

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "${ROOT_DIR}"

ENV_FILE=".env.local"
DMS_VOLUME_NAME="digital_lending_dms_binary_volume"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: ${ENV_FILE} not found." >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
source "${ENV_FILE}"
set +a

REALM="${KEYCLOAK_REALM:-digital-lending-mvp}"
TOKEN_ENDPOINT="${KEYCLOAK_TOKEN_ENDPOINT:-http://127.0.0.1:8446/realms/${REALM}/protocol/openid-connect/token}"

# Asks Keycloak for a token and fails when the answer has none. The token is never printed.
check_token() {
  local name="$1"
  shift
  curl -fsS -X POST "${TOKEN_ENDPOINT}" \
    -H 'Content-Type: application/x-www-form-urlencoded' "$@" \
    | jq -e '.access_token | length > 0' >/dev/null \
    || { echo "ERROR: no ${name} token from Keycloak." >&2; exit 1; }
  echo "${name}_TOKEN_OK"
}

echo "Checking Docker Compose configuration..."
docker compose --env-file "${ENV_FILE}" config >/dev/null
echo "COMPOSE_CONFIG_OK"

echo "Checking running containers..."
docker compose --env-file "${ENV_FILE}" ps

echo "Checking PostgreSQL readiness..."
docker compose --env-file "${ENV_FILE}" exec -T postgresql \
  pg_isready -U "${POSTGRES_ADMIN_USER:-postgres}" -d "${POSTGRES_DEFAULT_DB:-postgres}" >/dev/null
echo "POSTGRES_READY_OK"

echo "Checking PostgreSQL local databases..."
EXPECTED_DATABASES="$(printf '%s\n' "${KEYCLOAK_DB_NAME:-keycloak_db}" "${SAGA_DB_NAME:-saga_db}" \
  "${SIMULATOR_DB_NAME:-simulator_db}" | sort)"
FOUND_DATABASES="$(docker compose --env-file "${ENV_FILE}" exec -T postgresql \
  psql -U "${POSTGRES_ADMIN_USER:-postgres}" -d "${POSTGRES_DEFAULT_DB:-postgres}" -Atc \
  "SELECT datname FROM pg_database WHERE datname IN ('${SAGA_DB_NAME:-saga_db}',
     '${SIMULATOR_DB_NAME:-simulator_db}', '${KEYCLOAK_DB_NAME:-keycloak_db}') ORDER BY datname;" \
  | sort)"
if [[ "${FOUND_DATABASES}" != "${EXPECTED_DATABASES}" ]]; then
  echo "ERROR: expected databases:" >&2
  printf '  %s\n' ${EXPECTED_DATABASES} >&2
  exit 1
fi
echo "POSTGRES_DATABASES_OK"

echo "Checking Keycloak realm..."
# Keycloak needs some time after start, longer on the first realm import. Wait up to two minutes.
curl -fsS --retry 60 --retry-delay 2 --retry-max-time 120 --retry-all-errors \
  --connect-timeout 3 --max-time 10 \
  "http://127.0.0.1:8446/realms/${REALM}/.well-known/openid-configuration" >/dev/null
echo "KEYCLOAK_REALM_OK"

echo "Checking token issuance..."
check_token CUSTOMER -d grant_type=password \
  -d "client_id=${LOCAL_CUSTOMER_CLIENT_ID:-local-customer-cli}" \
  --data-urlencode "username=${CUSTOMER_TEST_USERNAME:-customer-user-001}" \
  --data-urlencode "password=${CUSTOMER_TEST_PASSWORD:-local_customer_password}"
check_token OPERATOR -d grant_type=password \
  -d "client_id=${LOCAL_OPERATIONS_CLIENT_ID:-local-operations-cli}" \
  --data-urlencode "username=${OPERATOR_TEST_USERNAME:-operator-001}" \
  --data-urlencode "password=${OPERATOR_TEST_PASSWORD:-local_operator_password}"
check_token SERVICE -d grant_type=client_credentials \
  -d "client_id=${BFF_SERVICE_CLIENT_ID:-lending-bff-gateway}" \
  --data-urlencode "client_secret=${BFF_SERVICE_CLIENT_SECRET:-local_bff_service_client_secret}"

echo "Checking DMS binary volume..."
docker volume inspect "${DMS_VOLUME_NAME}" >/dev/null
# Write a file, read it back and delete it, in one throwaway container.
docker run --rm -v "${DMS_VOLUME_NAME}:/dms" postgres:16-alpine sh -c \
  'f=/dms/.check-infra-$$ && echo ok >"$f" && grep -q ok "$f" && rm -f "$f"'
echo "DMS_VOLUME_RW_OK"

echo "LOCAL_INFRASTRUCTURE_HEALTH_OK"
