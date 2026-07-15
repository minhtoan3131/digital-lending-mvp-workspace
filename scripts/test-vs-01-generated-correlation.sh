#!/usr/bin/env bash

# Verifies that the BFF generates and propagates a correlation ID for VS-01.
# Required before running: local infrastructure, BFF, and Simulator are ready.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  exit 1
fi

for command in curl jq; do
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
RESPONSE_HEADERS="$(mktemp "${TMPDIR:-/tmp}/vs-01-correlation.XXXXXX")"

cleanup() {
  rm -f "${RESPONSE_HEADERS}"
}
trap cleanup EXIT

cd "${ROOT_DIR}"

curl -fsS "${BFF_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null
curl -fsS "${SIMULATOR_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null

CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"

./scripts/simulator-profile.sh reset >/dev/null
./scripts/simulator-journal.sh reset >/dev/null

DASHBOARD_RESPONSE="$(curl -fsS \
  -D "${RESPONSE_HEADERS}" \
  -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
  "${BFF_BASE_URL}/api/v1/dashboard")"

GENERATED_CORRELATION_ID="$(
  tr -d '\r' <"${RESPONSE_HEADERS}" \
    | awk -F': ' 'tolower($1) == "x-correlation-id" { print $2 }' \
    | tail -n 1
)"

if [[ ! "${GENERATED_CORRELATION_ID}" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]; then
  echo "ERROR: BFF did not return a generated UUID correlation ID." >&2
  exit 1
fi

printf '%s' "${DASHBOARD_RESPONSE}" | jq -e \
  --arg correlationId "${GENERATED_CORRELATION_ID}" \
  '.data.greeting.sourceStatus == "AVAILABLE"
   and .data.account.balanceStatus == "AVAILABLE"
   and .meta.correlationId == $correlationId' >/dev/null

JOURNAL_OUTPUT="$(./scripts/simulator-journal.sh list \
  --correlation-id "${GENERATED_CORRELATION_ID}")"

CRM_COUNT="$(printf '%s\n' "${JOURNAL_OUTPUT}" \
  | awk '/callName=CRM_GET / { count++ } END { print count + 0 }')"
CORE_COUNT="$(printf '%s\n' "${JOURNAL_OUTPUT}" \
  | awk '/callName=CORE_BALANCE_GET / { count++ } END { print count + 0 }')"

if [[ "${CRM_COUNT}" -ne 1 || "${CORE_COUNT}" -ne 1 ]]; then
  echo "ERROR: generated correlation ID did not reach both providers." >&2
  exit 1
fi

if printf '%s\n' "${JOURNAL_OUTPUT}" \
  | grep -Eqi 'Bearer[[:space:]]|eyJ[A-Za-z0-9_-]+'; then
  echo "ERROR: the Simulator journal contains token data." >&2
  exit 1
fi

echo "VS_01_GENERATED_CORRELATION_OK correlationId=${GENERATED_CORRELATION_ID} CRM_GET=${CRM_COUNT} CORE_BALANCE_GET=${CORE_COUNT}"
printf '%s\n' "${DASHBOARD_RESPONSE}" | jq .
