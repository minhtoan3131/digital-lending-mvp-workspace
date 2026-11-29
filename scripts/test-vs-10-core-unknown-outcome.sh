#!/usr/bin/env bash

# Runs one disbursement where Core books the transfer but the Saga gets no answer.
# The script kills the Saga, starts it again, and waits until the Saga asks Core for the status.
#
# Creates one new local application. Does not delete rows.
# Kills the local Saga process once and starts it again.
# Changes the Simulator fault profile and sets it back to NONE on exit.
# Tokens and the OTP stay in memory or in a private temporary directory.
set -euo pipefail

if [[ "$-" == *x* ]]; then
  echo "ERROR: Shell tracing must be disabled." >&2
  exit 1
fi
# Keep the normal mask for the application that this script starts again.
ORIGINAL_UMASK="$(umask)"
umask 077

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"
ENV_FILE="${ROOT_DIR}/.env.local"
SAGA_APP="lending-saga-orchestrator"
SAGA_PID_FILE="${ROOT_DIR}/.local/app-pids/${SAGA_APP}.pid"

fail() { echo "ERROR: $1" >&2; exit 1; }
step() { echo "STEP $1"; }

for tool in curl jq docker uuidgen lsof; do
  command -v "${tool}" >/dev/null || fail "Missing tool: ${tool}"
done
[[ -f "${ENV_FILE}" ]] || fail ".env.local is missing."
set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

BFF_URL="http://127.0.0.1:${BFF_SERVER_PORT:-8080}"
SAGA_PORT="${SAGA_SERVER_PORT:-8081}"
SAGA_URL="http://127.0.0.1:${SAGA_PORT}"
SIM_URL="http://127.0.0.1:${SIMULATOR_SERVER_PORT:-8082}"
REALM="${KEYCLOAK_REALM:-digital-lending-mvp}"
TOKEN_ENDPOINT="${KEYCLOAK_TOKEN_ENDPOINT:-http://127.0.0.1:8446/realms/${REALM}/protocol/openid-connect/token}"

REQUESTED_AMOUNT=50000000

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

# Sets the Simulator fault profile and checks the stored value.
set_profile() {
  local profile="$1"
  (umask "${ORIGINAL_UMASK}" && bash scripts/simulator-profile.sh set "${profile}") \
    >"${WORK_DIR}/profile.log" 2>&1 || fail "Cannot set the Simulator profile: ${profile}"
  assert_equal "$(sim_db "SELECT active_profile FROM simulator_fault_profile
    WHERE profile_key='ACTIVE';")" "${profile}" "Profile was not applied"
}

WORK_DIR="$(mktemp -d)"
PROFILE_CHANGED=false
SAGA_KILLED=false
cleanup() {
  if [[ "${PROFILE_CHANGED}" == true ]]; then
    (set_profile NONE) >/dev/null 2>&1 || echo "WARNING: Set the Simulator profile to NONE." >&2
  fi
  if [[ "${SAGA_KILLED}" == true ]]; then
    echo "WARNING: The Saga may be down. Run: bash scripts/start-apps.sh" >&2
  fi
  rm -rf "${WORK_DIR}"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

saga_listener_pid() {
  lsof -tiTCP:"${SAGA_PORT}" -sTCP:LISTEN 2>/dev/null || true
}

step "preflight"
for base in "${BFF_URL}" "${SAGA_URL}" "${SIM_URL}"; do
  curl -fsS --connect-timeout 3 --max-time 10 "${base}/actuator/health" \
    | jq -e '.status == "UP"' >/dev/null || fail "An application is not healthy: ${base}"
done
[[ -f "${SAGA_PID_FILE}" ]] || fail "Start the applications with scripts/start-apps.sh."
kill -0 "$(cat "${SAGA_PID_FILE}")" 2>/dev/null \
  || fail "The Saga PID file is old. Restart with scripts/stop-apps.sh and start-apps.sh."
assert_equal "$(db "SELECT count(*) FROM flyway_schema_history
  WHERE version='10' AND success;")" 1 "Saga migration V10 is missing"
assert_equal "$(sim_db "SELECT count(*) FROM flyway_schema_history
  WHERE version='7' AND success;")" 1 "Simulator migration V7 is missing"
assert_equal "$(db "SELECT count(*) FROM underwriting_execution
  WHERE execution_status IN ('READY','PROCESSING');")" 0 "Unfinished underwriting work exists"
# Old open tickets would also receive the fault profile of this run.
assert_equal "$(db "SELECT count(*) FROM disbursement_transaction
  WHERE execution_status IN ('INIT','FEE_COLLECTED');")" 0 "Unfinished disbursement work exists"

# The Saga must be allowed to ask Keycloak for all three disbursement scopes.
for scope in simulator.fee.invoke simulator.core.disburse simulator.core.status.read; do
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

# A customer token lives for a short time. Call this again after a long wait.
login_customer() {
  local token
  token="$(bash scripts/get-token.sh customer --raw)"
  printf '%s' "${token}" | jq -R 'split(".")[1] | gsub("-";"+") | gsub("_";"/")
    | . + (if length % 4 == 2 then "==" elif length % 4 == 3 then "=" else "" end)
    | @base64d | fromjson' \
    | jq -e '(.scope | split(" ") | index("lending.disbursement.confirm")) != null' \
      >/dev/null || fail "The customer token cannot confirm a disbursement."
  printf 'header = "Authorization: Bearer %s"\n' "${token}" >"${WORK_DIR}/auth.cfg"
}
login_customer

if [[ -z "${LOCAL_VALID_OTP:-}" ]]; then
  read -r -s -p 'Enter the local Saga OTP fixture: ' LOCAL_VALID_OTP
  printf '\n'
fi
[[ "${LOCAL_VALID_OTP}" =~ ^[0-9]{6}$ ]] || fail "OTP fixture must contain six digits."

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
      loanPurpose:"Local recovery demo fixture",settlementAccountId:"ACC-000001",
      documents:[{documentId:"DMS-OBJ-RECOVERY-OPAQUE-001",documentType:"INCOME_PROOF"}]}' \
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

  jq -n --arg otp "${LOCAL_VALID_OTP}" '{contractVersion:"1.0",otpCode:$otp}' \
    >"${WORK_DIR}/sign-request.json"
  post sign "/api/v1/loan-applications/${APPLICATION_ID}/contract-signatures" \
    "${WORK_DIR}/sign-request.json" 200
}

ticket_status() {
  db "SELECT execution_status FROM disbursement_transaction WHERE id='$1'::uuid;"
}

# The journal rows of one ticket, in time order, as CALL:RESULT:OPERATION_ID.
journal_of() {
  sim_db "SELECT COALESCE(string_agg(
      call_name || ':' || result_status || ':' || operation_id, ' ' ORDER BY recorded_at, id), '')
    FROM simulator_call_journal WHERE correlation_id='$1'::uuid;"
}

# Counts the journal rows of one call name for one ticket.
call_count() {
  sim_db "SELECT count(*) FROM simulator_call_journal
    WHERE correlation_id='$1'::uuid AND call_name='$2';"
}

step "submit, approve, sign"
prepare_signed_application

step "confirm the disbursement while Core loses its answer"
set_profile CORE_UNKNOWN_OUTCOME
jq -n --argjson amount "${REQUESTED_AMOUNT}" '{approvedAmount:$amount}' \
  >"${WORK_DIR}/confirm-request.json"
post confirm "/api/v1/loan-applications/${APPLICATION_ID}/disbursements" \
  "${WORK_DIR}/confirm-request.json" 202
TICKET_ID="$(jq -er '.data.disbursementTransactionId' "${WORK_DIR}/confirm.json")"
[[ "${TICKET_ID}" =~ ^[0-9a-f-]{36}$ ]] || fail "Ticket ID is invalid."

step "wait for the unknown result"
status=""
for _ in {1..160}; do
  status="$(ticket_status "${TICKET_ID}")"
  case "${status}" in
    CORE_TIMEOUT_UNKNOWN|COMPLETED|FAILED) break ;;
  esac
  sleep 0.25
done
assert_equal "${status}" CORE_TIMEOUT_UNKNOWN "Ticket did not become unknown"

# Kill the Saga now. The first status check is due a few seconds after the unknown save.
step "kill the Saga"
maven_pid="$(cat "${SAGA_PID_FILE}")"
saga_pid="$(saga_listener_pid)"
[[ "${saga_pid}" =~ ^[0-9]+$ ]] || fail "Cannot find one process on the Saga port."
# Check the working directory, so the script never kills another program.
lsof -a -p "${saga_pid}" -d cwd -Fn | grep -Fqx "n${ROOT_DIR}/${SAGA_APP}" \
  || fail "The process on the Saga port is not the local Saga."
SAGA_KILLED=true
kill -KILL "${saga_pid}"
for _ in {1..120}; do
  if [[ -z "$(saga_listener_pid)" ]] && ! kill -0 "${maven_pid}" 2>/dev/null; then
    break
  fi
  sleep 0.25
done
[[ -z "$(saga_listener_pid)" ]] || fail "The Saga port is still open."
if kill -0 "${maven_pid}" 2>/dev/null; then
  fail "The Maven process of the Saga is still running."
fi
rm -f "${SAGA_PID_FILE}"

step "check the stored state while the Saga is down"
row="$(db "SELECT concat_ws('|', execution_status, correlation_id, core_trace_no,
    COALESCE(core_reference_no,'-'), (next_attempt_at IS NOT NULL)::text,
    (lease_owner IS NULL AND lease_until IS NULL)::text)
  FROM disbursement_transaction WHERE id='${TICKET_ID}'::uuid;")"
IFS='|' read -r status correlation_id core_trace core_ref has_next lease_free <<<"${row}"
assert_equal "${status}|${core_ref}|${has_next}|${lease_free}" \
  "CORE_TIMEOUT_UNKNOWN|-|true|true" "Stored unknown ticket is wrong"
assert_equal "$(db "SELECT application_status FROM loan_application
  WHERE id='${APPLICATION_ID}'::uuid;")" DISBURSING "Application status is wrong"
core_row="$(sim_db "SELECT concat_ws('|', transaction_status, host_transaction_id)
  FROM simulator_core_transaction WHERE client_transaction_ref='${core_trace}'::uuid;")"
IFS='|' read -r core_status host_id <<<"${core_row}"
assert_equal "${core_status}" BOOKED "Core did not book the transfer"
assert_equal "$(call_count "${correlation_id}" CORE_POST)" 1 "Core POST count is wrong"
assert_equal "$(call_count "${correlation_id}" CORE_STATUS_GET)" 0 \
  "The status was checked before the Saga stopped. Run the script again"
echo "BEFORE_RESTART ticketStatus=${status} coreStatus=${core_status} coreTraceNo=${core_trace}"

step "turn off the fault and start the Saga again"
set_profile NONE
PROFILE_CHANGED=false
(umask "${ORIGINAL_UMASK}" && bash scripts/start-apps.sh) || fail "The Saga did not start."
SAGA_KILLED=false

step "wait for the recovery"
for _ in {1..240}; do
  status="$(ticket_status "${TICKET_ID}")"
  [[ "${status}" == COMPLETED ]] && break
  sleep 0.25
done
assert_equal "${status}" COMPLETED "Ticket was not completed after the restart"
login_customer
assert_equal "$(read_application_status "${APPLICATION_ID}")" DISBURSED \
  "Customer read shows a wrong status"

step "compare the journal with the database"
row="$(db "SELECT concat_ws('|', core_trace_no, COALESCE(core_reference_no,'-'),
    COALESCE(failure_reason,'-'), (next_attempt_at IS NULL)::text,
    (lease_owner IS NULL AND lease_until IS NULL)::text, attempt_count)
  FROM disbursement_transaction WHERE id='${TICKET_ID}'::uuid;")"
IFS='|' read -r final_trace core_ref failure no_next lease_free attempts <<<"${row}"
assert_equal "${final_trace}" "${core_trace}" "The core trace number changed"
assert_equal "${core_ref}|${failure}|${no_next}|${lease_free}" "${host_id}|-|true|true" \
  "Stored completed ticket is wrong"

post_count="$(call_count "${correlation_id}" CORE_POST)"
get_count="$(call_count "${correlation_id}" CORE_STATUS_GET)"
assert_equal "${post_count}" 1 "The transfer was sent again"
[[ "${get_count}" -ge 1 ]] || fail "No status check is in the journal."
assert_equal "$(sim_db "SELECT count(*) FROM simulator_call_journal
  WHERE correlation_id='${correlation_id}'::uuid
    AND call_name IN ('CORE_POST','CORE_STATUS_GET')
    AND operation_id IS DISTINCT FROM '${core_trace}';")" 0 \
  "A core call used another reference"

# Longer than the status check interval. A finished ticket must not cause new calls.
journal="$(journal_of "${correlation_id}")"
sleep 7
assert_equal "$(journal_of "${correlation_id}")" "${journal}" \
  "A finished ticket caused new calls"

echo "AFTER_RESTART ticketStatus=${status} applicationStatus=DISBURSED attempts=${attempts}"
printf '%s\n' "${journal}" | tr ' ' '\n' | sed 's/^/  journal /'
echo "CORE_RECOVERY_OK corePost=${post_count} coreStatusGet=${get_count}"
