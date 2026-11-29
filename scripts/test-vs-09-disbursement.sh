#!/usr/bin/env bash

# Runs two disbursements through the real BFF, Saga, Simulator, Keycloak, and PostgreSQL:
#   booked      : the fee is collected, then Core books the transfer.
#   feeDeclined : the fee is declined, so Core is never called.
#
# Creates two new local applications. Does not delete rows.
# Changes the Simulator fault profile and sets it back to NONE on exit.
# Tokens and the OTP stay in memory or in a private temporary directory.
set -euo pipefail

if [[ "$-" == *x* ]]; then
  echo "ERROR: Shell tracing must be disabled." >&2
  exit 1
fi
umask 077

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"
ENV_FILE="${ROOT_DIR}/.env.local"

fail() { echo "ERROR: $1" >&2; exit 1; }
step() { echo "STEP $1"; }

for tool in curl jq docker uuidgen; do
  command -v "${tool}" >/dev/null || fail "Missing tool: ${tool}"
done
[[ -f "${ENV_FILE}" ]] || fail ".env.local is missing."
set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

BFF_URL="http://127.0.0.1:${BFF_SERVER_PORT:-8080}"
SAGA_URL="http://127.0.0.1:${SAGA_SERVER_PORT:-8081}"
SIM_URL="http://127.0.0.1:${SIMULATOR_SERVER_PORT:-8082}"
REALM="${KEYCLOAK_REALM:-digital-lending-mvp}"
TOKEN_ENDPOINT="${KEYCLOAK_TOKEN_ENDPOINT:-http://127.0.0.1:8446/realms/${REALM}/protocol/openid-connect/token}"

REQUESTED_AMOUNT=50000000
FEE_AMOUNT="${SAGA_DISBURSEMENT_FEE_AMOUNT:-100000}"

uuid() { uuidgen | tr '[:upper:]' '[:lower:]'; }
assert_equal() {
  [[ "$1" == "$2" ]] || fail "$3: expected=$2 actual=$1"
}

query() {
  local database="$1" user="$2" password="$3" sql="$4"
  docker compose --env-file "${ENV_FILE}" exec -T -e PGPASSWORD="${password}" \
    postgresql psql -X -qAt --set=ON_ERROR_STOP=1 \
    --username="${user}" --dbname="${database}" --command="${sql}"
}
db() { query "${SAGA_DB_NAME}" "${SAGA_DB_USER}" "${SAGA_DB_PASSWORD}" "$1"; }
sim_db() {
  query "${SIMULATOR_DB_NAME}" "${SIMULATOR_DB_USER}" "${SIMULATOR_DB_PASSWORD}" "$1"
}

# The admin script starts a second Simulator, which cannot use the same gRPC port.
# So the running Simulator is controlled through its profile row.
set_profile() {
  local profile="$1" description
  case "${profile}" in
    NONE) description="No simulator fault profile is active." ;;
    FEE_DECLINED) description="Fee service declines new fee collections." ;;
    *) fail "Unsupported profile: ${profile}" ;;
  esac
  sim_db "UPDATE simulator_fault_profile
    SET active_profile='${profile}', description='${description}', updated_at=CURRENT_TIMESTAMP
    WHERE profile_key='ACTIVE';" >/dev/null
  assert_equal "$(sim_db "SELECT active_profile FROM simulator_fault_profile
    WHERE profile_key='ACTIVE';")" "${profile}" "Profile was not applied"
}

WORK_DIR="$(mktemp -d)"
PROFILE_CHANGED=false
cleanup() {
  if [[ "${PROFILE_CHANGED}" == true ]]; then
    set_profile NONE >/dev/null 2>&1 || echo "WARNING: Set the Simulator profile to NONE." >&2
  fi
  rm -rf "${WORK_DIR}"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

step "preflight"
for base in "${BFF_URL}" "${SAGA_URL}" "${SIM_URL}"; do
  curl -fsS --connect-timeout 3 --max-time 10 "${base}/actuator/health" \
    | jq -e '.status == "UP"' >/dev/null || fail "An application is not healthy: ${base}"
done
assert_equal "$(db "SELECT count(*) FROM flyway_schema_history
  WHERE version='9' AND success;")" 1 "Saga migration V9 is missing"
assert_equal "$(sim_db "SELECT count(*) FROM flyway_schema_history
  WHERE version='7' AND success;")" 1 "Simulator migration V7 is missing"
assert_equal "$(db "SELECT count(*) FROM underwriting_execution
  WHERE execution_status IN ('READY','PROCESSING');")" 0 "Unfinished underwriting work exists"
# Old open tickets would also receive the fault profile of this run.
assert_equal "$(db "SELECT count(*) FROM disbursement_transaction
  WHERE execution_status IN ('INIT','FEE_COLLECTED');")" 0 "Unfinished disbursement work exists"

# The Saga must be allowed to ask Keycloak for both disbursement scopes.
for scope in simulator.fee.invoke simulator.core.disburse; do
  jq -jnr --arg client "${SAGA_SERVICE_CLIENT_ID:-lending-saga-orchestrator}" \
    --arg secret "${SAGA_SERVICE_CLIENT_SECRET}" --arg scope "${scope}" \
    '"grant_type=client_credentials&client_id=\($client|@uri)&client_secret=\($secret|@uri)&scope=\($scope|@uri)"' \
    >"${WORK_DIR}/saga-form.txt"
  curl -sS --connect-timeout 3 --max-time 10 \
    -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-binary "@${WORK_DIR}/saga-form.txt" "${TOKEN_ENDPOINT}" \
    | jq -e --arg scope "${scope}" '(.scope // "" | split(" ") | index($scope)) != null' \
      >/dev/null || fail "Keycloak did not grant the Saga scope: ${scope}"
done

TOKEN="$(bash scripts/get-token.sh customer --raw)"
printf '%s' "${TOKEN}" | jq -R 'split(".")[1] | gsub("-";"+") | gsub("_";"/")
  | . + (if length % 4 == 2 then "==" elif length % 4 == 3 then "=" else "" end)
  | @base64d | fromjson' \
  | jq -e '(.scope | split(" ") | index("lending.disbursement.confirm")) != null' \
    >/dev/null || fail "The customer token cannot confirm a disbursement."
printf 'header = "Authorization: Bearer %s"\n' "${TOKEN}" >"${WORK_DIR}/auth.cfg"

if [[ -z "${VS09_VALID_OTP:-}" ]]; then
  read -r -s -p 'Enter the local Saga OTP fixture: ' VS09_VALID_OTP
  printf '\n'
fi
[[ "${VS09_VALID_OTP}" =~ ^[0-9]{6}$ ]] || fail "OTP fixture must contain six digits."

PROFILE_CHANGED=true
set_profile NONE

# Sends one POST and checks the HTTP status. It never retries.
post() {
  local name="$1" path="$2" body="$3" expected="$4" status
  status="$(curl --config "${WORK_DIR}/auth.cfg" -sS --connect-timeout 3 --max-time 20 \
    -H "X-Correlation-ID: $(uuid)" -H "X-Idempotency-Key: $(uuid)" \
    -H 'Content-Type: application/json' --data-binary "@${body}" \
    -o "${WORK_DIR}/${name}.json" -w '%{http_code}' "${BFF_URL}${path}")" \
    || fail "HTTP transport failed: ${name}"
  assert_equal "${status}" "${expected}" "Unexpected HTTP status for ${name}"
}

read_application_status() {
  curl --config "${WORK_DIR}/auth.cfg" -fsS --connect-timeout 3 --max-time 20 \
    -H "X-Correlation-ID: $(uuid)" "${BFF_URL}/api/v1/loan-applications/$1" \
    | jq -er '.data.applicationStatus'
}

# Creates one approved and signed application. Sets APPLICATION_ID.
prepare_signed_application() {
  local state=""
  jq -n --argjson amount "${REQUESTED_AMOUNT}" \
    '{productCode:"CONSUMER_CASH_LOAN_V1",requestedAmount:$amount,termMonths:24,
      loanPurpose:"VS09 local demo fixture",settlementAccountId:"ACC-000001",
      documents:[{documentId:"DMS-OBJ-VS09-OPAQUE-001",documentType:"INCOME_PROOF"}]}' \
    >"${WORK_DIR}/submit-request.json"
  post submit /api/v1/loan-applications "${WORK_DIR}/submit-request.json" 202
  APPLICATION_ID="$(jq -er '.data.loanApplicationId' "${WORK_DIR}/submit.json")"
  [[ "${APPLICATION_ID}" =~ ^[0-9a-f-]{36}$ ]] || fail "Application ID is invalid."

  for _ in {1..160}; do
    state="$(db "SELECT a.application_status || ':' || u.execution_status
      FROM loan_application a
      JOIN underwriting_execution u ON u.loan_application_id=a.id
      WHERE a.id='${APPLICATION_ID}'::uuid;")"
    [[ "${state}" == APPROVED:COMPLETED ]] && break
    sleep 0.25
  done
  assert_equal "${state}" APPROVED:COMPLETED "Application was not approved in time"

  jq -n --arg otp "${VS09_VALID_OTP}" '{contractVersion:"1.0",otpCode:$otp}' \
    >"${WORK_DIR}/sign-request.json"
  post sign "/api/v1/loan-applications/${APPLICATION_ID}/contract-signatures" \
    "${WORK_DIR}/sign-request.json" 200
}

# The journal rows of one ticket, in time order, as CALL:RESULT:OPERATION_ID.
journal_of() {
  sim_db "SELECT COALESCE(string_agg(
      call_name || ':' || result_status || ':' || operation_id, ' ' ORDER BY recorded_at, id), '')
    FROM simulator_call_journal WHERE correlation_id='$1'::uuid;"
}

wait_for_ticket() {
  local ticket_id="$1" expected="$2" status=""
  for _ in {1..160}; do
    status="$(db "SELECT execution_status FROM disbursement_transaction
      WHERE id='${ticket_id}'::uuid;")"
    [[ "${status}" == "${expected}" ]] && return 0
    case "${status}" in
      COMPLETED|FAILED|CORE_TIMEOUT_UNKNOWN) break ;;
    esac
    sleep 0.25
  done
  fail "Ticket did not reach ${expected}: ticketId=${ticket_id} status=${status}"
}

run_scenario() {
  local name="$1" profile="$2" ticket_status="$3" application_status="$4"
  local ticket_id row correlation_id fee_id fee_ref core_trace core_ref failure attempts
  local expected_journal journal core_count_before

  step "${name}: submit, approve, sign"
  set_profile NONE
  prepare_signed_application

  step "${name}: confirm the disbursement with profile ${profile}"
  set_profile "${profile}"
  core_count_before="$(sim_db "SELECT count(*) FROM simulator_core_transaction;")"
  jq -n --argjson amount "${REQUESTED_AMOUNT}" '{approvedAmount:$amount}' \
    >"${WORK_DIR}/confirm-request.json"
  post confirm "/api/v1/loan-applications/${APPLICATION_ID}/disbursements" \
    "${WORK_DIR}/confirm-request.json" 202
  assert_equal "$(jq -r '.data.applicationStatus' "${WORK_DIR}/confirm.json")" \
    DISBURSING "Confirm answer is invalid"
  ticket_id="$(jq -er '.data.disbursementTransactionId' "${WORK_DIR}/confirm.json")"
  [[ "${ticket_id}" =~ ^[0-9a-f-]{36}$ ]] || fail "Ticket ID is invalid."

  step "${name}: wait for the worker"
  wait_for_ticket "${ticket_id}" "${ticket_status}"
  assert_equal "$(read_application_status "${APPLICATION_ID}")" \
    "${application_status}" "Customer read shows a wrong status"

  row="$(db "SELECT concat_ws('|', correlation_id, fee_operation_id,
      COALESCE(fee_transaction_ref,'-'), COALESCE(core_trace_no::text,'-'),
      COALESCE(core_reference_no,'-'), COALESCE(failure_reason,'-'), attempt_count)
    FROM disbursement_transaction
    WHERE id='${ticket_id}'::uuid AND lease_owner IS NULL AND lease_until IS NULL;")"
  [[ -n "${row}" ]] || fail "Finished ticket is missing or still has a lease."
  IFS='|' read -r correlation_id fee_id fee_ref core_trace core_ref failure attempts <<<"${row}"

  if [[ "${ticket_status}" == COMPLETED ]]; then
    assert_equal "${failure}" - "A completed ticket has a failure reason"
    assert_equal "$(sim_db "SELECT concat_ws('|', outcome, transaction_reference, fee_amount)
      FROM simulator_fee_operation WHERE fee_operation_id='${fee_id}'::uuid;")" \
      "COLLECTED|${fee_ref}|${FEE_AMOUNT}" "Stored fee result is wrong"
    assert_equal "$(sim_db "SELECT concat_ws('|', transaction_status, host_transaction_id,
        transaction_amount)
      FROM simulator_core_transaction WHERE client_transaction_ref='${core_trace}'::uuid;")" \
      "BOOKED|${core_ref}|${REQUESTED_AMOUNT}" "Stored core transaction is wrong"
    expected_journal="FEE_COLLECT:SUCCESS:${fee_id} CORE_POST:SUCCESS:${core_trace}"
  else
    assert_equal "${failure}" FEE_COLLECTION_DEFINITIVE_FAILURE "Failure reason is wrong"
    assert_equal "${fee_ref}|${core_trace}|${core_ref}" "-|-|-" "A failed ticket has references"
    assert_equal "$(sim_db "SELECT outcome FROM simulator_fee_operation
      WHERE fee_operation_id='${fee_id}'::uuid;")" DECLINED "Stored fee result is wrong"
    assert_equal "$(sim_db "SELECT count(*) FROM simulator_core_transaction;")" \
      "${core_count_before}" "Core stored a transaction for a declined fee"
    expected_journal="FEE_COLLECT:BUSINESS_REJECTED:${fee_id}"
  fi

  journal="$(journal_of "${correlation_id}")"
  assert_equal "${journal}" "${expected_journal}" "Provider calls are wrong"

  # Longer than several polling rounds. A finished ticket must not cause new calls.
  sleep 3
  assert_equal "$(journal_of "${correlation_id}")" "${expected_journal}" \
    "A finished ticket was sent again"

  echo "SCENARIO_OK name=${name} applicationStatus=${application_status}" \
    "ticketStatus=${ticket_status} attempts=${attempts}"
  printf '%s\n' "${journal}" | tr ' ' '\n' | sed 's/^/  journal /'
}

run_scenario booked NONE COMPLETED DISBURSED
run_scenario feeDeclined FEE_DECLINED FAILED DISBURSEMENT_FAILED

set_profile NONE
PROFILE_CHANGED=false
echo "VS_09_DISBURSEMENT_OK scenarios=2"
