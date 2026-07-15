#!/usr/bin/env bash

# Runs the VS-01 CRM fallback service integration test.
# Required before running: local infrastructure, BFF, and Simulator are ready.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  exit 1
fi

for command in curl jq uuidgen; do
  if ! command -v "${command}" >/dev/null 2>&1; then
    echo "ERROR: ${command} is required." >&2
    exit 1
  fi
done

set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

BFF_BASE_URL="http://127.0.0.1:${BFF_SERVER_PORT:-8080}"
SIMULATOR_BASE_URL="http://127.0.0.1:${SIMULATOR_SERVER_PORT:-8082}"
CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"
PROFILE_CHANGED=false

cd "${ROOT_DIR}"

cleanup() {
  if [[ "${PROFILE_CHANGED}" == true ]]; then
    ./scripts/simulator-profile.sh reset >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

curl -fsS "${BFF_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null
curl -fsS "${SIMULATOR_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null

CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"

./scripts/simulator-journal.sh reset >/dev/null
./scripts/simulator-profile.sh set CRM_UNAVAILABLE >/dev/null
PROFILE_CHANGED=true

DASHBOARD_RESPONSE="$(curl -fsS \
  -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
  -H "X-Correlation-ID: ${CORRELATION_ID}" \
  "${BFF_BASE_URL}/api/v1/dashboard")"

printf '%s' "${DASHBOARD_RESPONSE}" | jq -e \
  --arg correlationId "${CORRELATION_ID}" \
  '.data.greeting.text == "Chào Quý khách"
   and .data.greeting.sourceStatus == "FALLBACK"
   and .data.account.accountId == "ACC-000001"
   and .data.account.balanceStatus == "AVAILABLE"
   and .data.account.availableBalance == 25000000
   and .data.account.currency == "VND"
   and .meta.correlationId == $correlationId
   and (has("error") | not)' >/dev/null

if printf '%s\n' "${DASHBOARD_RESPONSE}" \
  | grep -Eqi 'Customer profile is unavailable|Service Unavailable|external-systems-simulator|RestClient|HttpServerErrorException|"status"[[:space:]]*:[[:space:]]*503'; then
  echo "ERROR: the Dashboard response contains raw provider error data." >&2
  exit 1
fi

JOURNAL_OUTPUT="$(./scripts/simulator-journal.sh list \
  --correlation-id "${CORRELATION_ID}")"

CRM_COUNT="$(printf '%s\n' "${JOURNAL_OUTPUT}" \
  | awk '/callName=CRM_GET / { count++ } END { print count + 0 }')"
CORE_COUNT="$(printf '%s\n' "${JOURNAL_OUTPUT}" \
  | awk '/callName=CORE_BALANCE_GET / { count++ } END { print count + 0 }')"

if [[ "${CRM_COUNT}" -ne 1 || "${CORE_COUNT}" -ne 1 ]]; then
  echo "ERROR: expected CRM_GET=1 and CORE_BALANCE_GET=1." >&2
  exit 1
fi

if ! printf '%s\n' "${JOURNAL_OUTPUT}" \
  | grep -Eq 'callName=CRM_GET .*resultStatus=UNAVAILABLE'; then
  echo "ERROR: CRM_GET journal result must be UNAVAILABLE." >&2
  exit 1
fi

if ! printf '%s\n' "${JOURNAL_OUTPUT}" \
  | grep -Eq 'callName=CORE_BALANCE_GET .*resultStatus=SUCCESS'; then
  echo "ERROR: CORE_BALANCE_GET journal result must be SUCCESS." >&2
  exit 1
fi

if printf '%s\n' "${JOURNAL_OUTPUT}" \
  | grep -Eqi 'Bearer[[:space:]]|eyJ[A-Za-z0-9_-]+'; then
  echo "ERROR: the Simulator journal contains token data." >&2
  exit 1
fi

echo "VS_01_CRM_FALLBACK_OK correlationId=${CORRELATION_ID} CRM_GET=${CRM_COUNT} CORE_BALANCE_GET=${CORE_COUNT}"
printf '%s\n' "${DASHBOARD_RESPONSE}" | jq .
