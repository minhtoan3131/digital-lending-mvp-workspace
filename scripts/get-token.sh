#!/usr/bin/env bash
set -euo pipefail

ENV_FILE=".env.local"

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 customer|operator|service|saga-service" >&2
  exit 1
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
TOKEN_ENDPOINT="http://127.0.0.1:8446/realms/${REALM}/protocol/openid-connect/token"

case "$1" in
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
    echo "Usage: $0 customer|operator|service|saga-service" >&2
    exit 1
    ;;
esac
