#!/usr/bin/env bash

# Gets an access token from the local Keycloak for a test customer, a test operator, the BFF
# service client or the Saga service client. Useful for manual curl calls.
#
# Usage: scripts/tools/get-token.sh customer|operator|service|saga-service [--raw]
#        (works from any directory)

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

usage() {
  echo "Usage: $0 customer|operator|service|saga-service [--raw]" >&2
  echo "" >&2
  echo "Examples:" >&2
  echo "  $0 customer" >&2
  echo "  $0 customer --raw" >&2
  echo "  $0 operator --raw" >&2
  echo "  $0 service --raw" >&2
  echo "  $0 saga-service --raw" >&2
}

if [[ $# -lt 1 || $# -gt 2 ]]; then
  usage
  exit 1
fi

TOKEN_KIND="$1"
OUTPUT_RAW=false

if [[ $# -eq 2 ]]; then
  case "$2" in
  --raw)
    OUTPUT_RAW=true
    ;;
  *)
    usage
    exit 1
    ;;
  esac
fi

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

require_jq_for_raw_output() {
  if [[ "${OUTPUT_RAW}" == "true" ]] && ! command -v jq >/dev/null 2>&1; then
    echo "ERROR: jq is required when using --raw." >&2
    exit 1
  fi
}

request_token() {
  case "${TOKEN_KIND}" in
  customer)
    curl -fsS -X POST "${TOKEN_ENDPOINT}" \
      -H 'Content-Type: application/x-www-form-urlencoded' \
      -d 'grant_type=password' \
      -d "client_id=${LOCAL_CUSTOMER_CLIENT_ID:-local-customer-cli}" \
      -d "username=${CUSTOMER_TEST_USERNAME:-customer-user-001}" \
      -d "password=${CUSTOMER_TEST_PASSWORD:-local_customer_password}"
    ;;

  operator)
    curl -fsS -X POST "${TOKEN_ENDPOINT}" \
      -H 'Content-Type: application/x-www-form-urlencoded' \
      -d 'grant_type=password' \
      -d "client_id=${LOCAL_OPERATIONS_CLIENT_ID:-local-operations-cli}" \
      -d "username=${OPERATOR_TEST_USERNAME:-operator-001}" \
      -d "password=${OPERATOR_TEST_PASSWORD:-local_operator_password}"
    ;;

  service)
    curl -fsS -X POST "${TOKEN_ENDPOINT}" \
      -H 'Content-Type: application/x-www-form-urlencoded' \
      -d 'grant_type=client_credentials' \
      -d "client_id=${BFF_SERVICE_CLIENT_ID:-lending-bff-gateway}" \
      -d "client_secret=${BFF_SERVICE_CLIENT_SECRET:-local_bff_service_client_secret}"
    ;;

  saga-service)
    curl -fsS -X POST "${TOKEN_ENDPOINT}" \
      -H 'Content-Type: application/x-www-form-urlencoded' \
      -d 'grant_type=client_credentials' \
      -d "client_id=${SAGA_SERVICE_CLIENT_ID:-lending-saga-orchestrator}" \
      -d "client_secret=${SAGA_SERVICE_CLIENT_SECRET:-local_saga_service_client_secret}"
    ;;

  *)
    usage
    exit 1
    ;;
  esac
}

require_jq_for_raw_output

TOKEN_RESPONSE="$(request_token)"

if [[ "${OUTPUT_RAW}" == "true" ]]; then
  printf '%s' "${TOKEN_RESPONSE}" | jq -er '.access_token'
else
  printf '%s' "${TOKEN_RESPONSE}" | jq .
fi
