#!/usr/bin/env bash

# Exercises the real BFF, Saga, Keycloak, and PostgreSQL signing boundaries.
# Input: a fresh VS-05 evidence directory, then a new VS-06 evidence directory.
# Creates two extra local applications. Does not delete rows or change profiles.
# Raw tokens, OTP requests, and private database digests never leave WORK_DIR.
set -euo pipefail

if [[ "$-" == *x* ]]; then
  echo "ERROR: Shell tracing must be disabled." >&2
  exit 1
fi
umask 077

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT_DIR}"
if [[ $# -ne 2 || ! -d "$1" || -e "$2" ]]; then
  echo "Usage: bash scripts/test-vs-06-contract-signing.sh <fresh-vs05-dir> <new-vs06-dir>" >&2
  exit 1
fi
INPUT_DIR="$(cd "$1" && pwd)"
OUTPUT_DIR="$2"
[[ "${OUTPUT_DIR}" == evidence/VS-06-application-query-and-contract-signing/* ]] || {
  echo "ERROR: Output must be a new directory under the VS-06 evidence root." >&2
  exit 1
}
[[ "${OUTPUT_DIR}" != *..* ]] || exit 1
for tool in curl jq docker uuidgen awk grep sed cmp git java; do
  command -v "${tool}" >/dev/null || { echo "ERROR: Missing tool: ${tool}" >&2; exit 1; }
done
[[ -f .env.local ]] || { echo "ERROR: .env.local is missing." >&2; exit 1; }
set -a
# shellcheck source=/dev/null
source .env.local
set +a
WORK_DIR="$(mktemp -d)"
mkdir "${WORK_DIR}/safe"
PIDS=""
cleanup() {
  # Join background requests before removing their private response files.
  for pid in ${PIDS}; do wait "${pid}" 2>/dev/null || true; done
  if [[ -d "${WORK_DIR}" && "${WORK_DIR}" != / ]]; then rm -rf "${WORK_DIR}"; fi
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

fail() { echo "ERROR: $1" >&2; exit 1; }
uuid() { uuidgen | tr '[:upper:]' '[:lower:]'; }
require_id() {
  [[ "$1" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$ ]] \
    || fail "Application ID must be a canonical UUID v4."
}
check() {
  local file="$1" expression="$2" message="$3"
  jq -e "${expression}" "${file}" >/dev/null || fail "${message}"
}
same_snapshot() { cmp -s "$1" "$2" || fail "Database snapshot changed unexpectedly."; }

# All SQL here is read-only. IDs are validated before entering SQL literals.
db() {
  docker compose --env-file .env.local exec -T -e PGPASSWORD="${SAGA_DB_PASSWORD}" \
    postgresql psql -X -qAt --set=ON_ERROR_STOP=1 \
    --username="${SAGA_DB_USER}" --dbname="${SAGA_DB_NAME}" --command="$1"
}
sim_db() {
  docker compose --env-file .env.local exec -T -e PGPASSWORD="${SIMULATOR_DB_PASSWORD}" \
    postgresql psql -X -qAt --set=ON_ERROR_STOP=1 \
    --username="${SIMULATOR_DB_USER}" --dbname="${SIMULATOR_DB_NAME}" --command="$1"
}

BFF_URL="http://127.0.0.1:${BFF_SERVER_PORT:-8080}"
SAGA_URL="http://127.0.0.1:${SAGA_SERVER_PORT:-8081}"
SIM_URL="http://127.0.0.1:${SIMULATOR_SERVER_PORT:-8082}"
for base in "${BFF_URL}" "${SAGA_URL}" "${SIM_URL}"; do
  curl -fsS --connect-timeout 3 --max-time 10 "${base}/actuator/health" \
    | jq -e '.status == "UP"' >/dev/null || fail "An application is not healthy."
done
[[ "$(sim_db "SELECT active_profile FROM simulator_fault_profile WHERE profile_key='ACTIVE';")" == NONE ]] \
  || fail "Simulator must use profile NONE."
[[ "$(db "SELECT count(*) FROM underwriting_execution WHERE execution_status <> 'COMPLETED';")" == 0 ]] \
  || fail "Finish existing underwriting work before acceptance."
[[ "$(db "SELECT count(*) FROM flyway_schema_history WHERE version='5' AND success;")" == 1 ]] \
  || fail "Flyway V5 is not installed successfully."

APPROVED_ID="$(awk -F= '$1=="loanApplicationId" {print $2}' "${INPUT_DIR}/scenario-approve/summary.txt")"
REJECTED_ID="$(awk -F= '$1=="loanApplicationId" {print $2}' "${INPUT_DIR}/scenario-fun-006-aml-hard-hit/summary.txt")"
REVIEW_ID="$(awk -F= '$1=="loanApplicationId" {print $2}' "${INPUT_DIR}/scenario-fun-007-cic-timeout/summary.txt")"
for id in "${APPROVED_ID}" "${REJECTED_ID}" "${REVIEW_ID}"; do require_id "${id}"; done
RUN_IDS="'${APPROVED_ID}','${REJECTED_ID}','${REVIEW_ID}'"

TOKEN_A="$(bash scripts/get-token.sh customer --raw)"
TOKEN_ENDPOINT="${KEYCLOAK_TOKEN_ENDPOINT:-http://127.0.0.1:8446/realms/digital-lending-mvp/protocol/openid-connect/token}"
# The form file keeps the password out of curl command arguments and shell history.
jq -jnr --arg client "${LOCAL_CUSTOMER_CLIENT_ID:-local-customer-cli}" \
  --arg user "${VS06_CUSTOMER_B_USERNAME:-customer-user-002}" \
  --arg password "${VS06_CUSTOMER_B_PASSWORD:-local_customer_b_password}" \
  '"grant_type=password&client_id=\($client|@uri)&username=\($user|@uri)&password=\($password|@uri)"' \
  >"${WORK_DIR}/login-form.txt"
curl -sS --connect-timeout 3 --max-time 10 \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-binary "@${WORK_DIR}/login-form.txt" "${TOKEN_ENDPOINT}" \
  -o "${WORK_DIR}/login-response.json"
TOKEN_B="$(jq -er '.access_token | select(type=="string" and length>0)' \
  "${WORK_DIR}/login-response.json")" || fail "Customer B login failed."

# Decoding only checks fixtures. It does not replace JWT verification in BFF/Saga.
claims() {
  printf '%s' "$1" | jq -R 'split(".")[1] | gsub("-";"+") | gsub("_";"/")
    | . + (if length % 4 == 2 then "==" elif length % 4 == 3 then "=" else "" end)
    | @base64d | fromjson'
}
claims "${TOKEN_A}" >"${WORK_DIR}/claims-a.json"
claims "${TOKEN_B}" >"${WORK_DIR}/claims-b.json"
for name in a b; do
  check "${WORK_DIR}/claims-${name}.json" \
    '(.scope|split(" ")|index("lending.application.read")) != null
     and (.scope|split(" ")|index("lending.contract.sign")) != null
     and (.sub|type)=="string" and (.sub|length)>0
     and (.cifCode|type)=="string" and (.cifCode|test("^[A-Z0-9]{6,32}$"))
     and (.primaryAccountRef|type)=="string"
     and (.primaryAccountRef|test("^[A-Z0-9-]{6,64}$"))' \
    "A customer token is missing required scopes or identity claims."
done
SUBJECT_A="$(jq -r .sub "${WORK_DIR}/claims-a.json")"
CIF_A="$(jq -r .cifCode "${WORK_DIR}/claims-a.json")"
SUBJECT_B="$(jq -r .sub "${WORK_DIR}/claims-b.json")"
CIF_B="$(jq -r .cifCode "${WORK_DIR}/claims-b.json")"
[[ "${SUBJECT_A}" != "${SUBJECT_B}" && "${CIF_A}" != "${CIF_B}" ]] \
  || fail "Customers A and B must have different ownership values."
for token in "${TOKEN_A}" "${TOKEN_B}"; do
  [[ "${token}" =~ ^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$ ]] \
    || fail "Token format is invalid."
done
printf 'header = "Authorization: Bearer %s"\n' "${TOKEN_A}" >"${WORK_DIR}/auth-a.cfg"
printf 'header = "Authorization: Bearer %s"\n' "${TOKEN_B}" >"${WORK_DIR}/auth-b.cfg"
: >"${WORK_DIR}/auth-none.cfg"

# The caller enters the fixture silently; it must match the running Saga config.
if [[ -z "${VS06_VALID_OTP:-}" ]]; then
  read -r -s -p 'Enter the local Saga OTP fixture: ' VS06_VALID_OTP
  printf '\n'
fi
[[ "${VS06_VALID_OTP}" =~ ^[0-9]{6}$ ]] || fail "OTP fixture must contain six digits."
INVALID_OTP=000000
[[ "${INVALID_OTP}" != "${VS06_VALID_OTP}" ]] || INVALID_OTP=111111
body() {
  jq -n --arg version "$2" --arg otp "$3" \
    '{contractVersion:$version,otpCode:$otp}' >"$1"
}
body "${WORK_DIR}/valid.json" 1.0 "${VS06_VALID_OTP}"
body "${WORK_DIR}/invalid.json" 1.0 "${INVALID_OTP}"
body "${WORK_DIR}/different.json" 1.00 "${VS06_VALID_OTP}"
jq '. + {applicationStatus:"APPROVED"}' "${WORK_DIR}/valid.json" >"${WORK_DIR}/unknown.json"

# Each call has its own correlation and private response files. Never retry POST.
http() {
  local name="$1" method="$2" path="$3" customer="$4" request="${5:-}"
  local base="${6:-${BFF_URL}}"
  local corr status
  corr="$(uuid)"
  printf '%s' "${corr}" >"${WORK_DIR}/${name}.corr"
  local args=(--config "${WORK_DIR}/auth-${customer}.cfg" --silent --show-error
    --connect-timeout 3 --max-time 20 --request "${method}"
    --header "X-Correlation-ID: ${corr}" --header 'Content-Type: application/json'
    --dump-header "${WORK_DIR}/${name}.headers" --output "${WORK_DIR}/${name}.json"
    --write-out '%{http_code}')
  if [[ -n "${request}" ]]; then args+=(--data-binary "@${request}"); fi
  status="$(curl "${args[@]}" "${base}${path}")" || fail "HTTP transport failed: ${name}"
  printf '%s' "${status}" >"${WORK_DIR}/${name}.status"
  jq -e --arg corr "${corr}" '.meta.correlationId==$corr and (.meta.timestamp|type)=="string"' \
    "${WORK_DIR}/${name}.json" >/dev/null || fail "Response correlation/meta mismatch: ${name}"
  awk -v corr="${corr}" 'tolower($1)=="x-correlation-id:" {
    gsub("\r","",$2); if ($2==corr) found=1 } END {exit !found}' \
    "${WORK_DIR}/${name}.headers" || fail "Response correlation header mismatch: ${name}"
  if grep -qi '^X-Idempotency-Replayed:' "${WORK_DIR}/${name}.headers"; then
    fail "Read/sign must not emit a replay header."
  fi
}
expect_status() { [[ "$(<"${WORK_DIR}/$1.status")" == "$2" ]] || fail "Unexpected HTTP status: $1"; }
expect_error() {
  expect_status "$1" "$2"
  jq -e --arg code "$3" '.error.code==$code and .error.retryable==false
    and .error.details==[] and (keys|sort)==["error","meta"]' \
    "${WORK_DIR}/$1.json" >/dev/null || fail "Unexpected safe error: $1"
}
no_provider_call() {
  local corr
  corr="$(<"${WORK_DIR}/$1.corr")"
  [[ "$(sim_db "SELECT count(*) FROM simulator_call_journal WHERE correlation_id='${corr}'::uuid;")" == 0 ]] \
    || fail "Read/sign created a Simulator call: $1"
}
expect_saga_log() {
  local corr
  corr="$(<"${WORK_DIR}/$1.corr")"
  grep -F "correlationId=${corr}" .local/app-logs/lending-saga-orchestrator.log \
    | grep -F "operation=$2 outcome=$3" >/dev/null \
    || fail "Saga operation/correlation log is missing: $1"
}

# Digests are comparison tools, not cryptographic signatures or public evidence.
# Only the safe scalar projection is exported. Owner/account values remain private.
snapshot() {
  require_id "$1"
  db "SELECT jsonb_build_object(
    'id',a.id,'version',a.version,'status',a.application_status,
    'requestedAmount',a.requested_amount,'approvedAmount',a.approved_amount,
    'signed',a.contract_signed,'contractVersion',a.contract_version,
    'signedAt',a.contract_signed_at,'updatedAt',a.updated_at,
    'immutableDigest',md5((to_jsonb(a)-ARRAY['version','contract_signed',
      'contract_version','contract_signed_at','updated_at'])::text),
    'documentsDigest',(SELECT md5(COALESCE(jsonb_agg(to_jsonb(d) ORDER BY d.id)::text,'[]'))
      FROM loan_document_reference d WHERE d.loan_application_id=a.id),
    'underwritingDigest',(SELECT md5(COALESCE(jsonb_agg(to_jsonb(u) ORDER BY u.id)::text,'[]'))
      FROM underwriting_execution u WHERE u.loan_application_id=a.id),
    'idempotencyDigest',(SELECT md5(COALESCE(jsonb_agg(to_jsonb(i) ORDER BY i.id)::text,'[]'))
      FROM idempotency_record i WHERE i.resource_id=a.id))
    FROM loan_application a WHERE a.id='$1'::uuid;" >"$2"
  jq -e 'type=="object"' "$2" >/dev/null || fail "Application snapshot is missing."
}
write_safe_snapshot() {
  jq 'del(.immutableDigest,.documentsDigest,.underwritingDigest,.idempotencyDigest)' "$1" >"$2"
}
check_signature() {
  local id="$1" before="$2" after="$3" response="$4"
  jq -en --arg id "${id}" --slurpfile b "${before}" --slurpfile a "${after}" --slurpfile r "${response}" '
    $a[0].version==$b[0].version+1 and $a[0].status=="APPROVED" and $a[0].signed==true
    and $a[0].approvedAmount==$b[0].approvedAmount
    and $a[0].immutableDigest==$b[0].immutableDigest
    and $a[0].documentsDigest==$b[0].documentsDigest
    and $a[0].underwritingDigest==$b[0].underwritingDigest
    and $a[0].idempotencyDigest==$b[0].idempotencyDigest
    and $r[0].data.loanApplicationId==$id
    and $a[0].contractVersion==$r[0].data.contractVersion
    and $r[0].data.contractSigned==true
    and ($r[0].data|keys|sort)==["contractSigned","contractSignedAt","contractVersion","loanApplicationId"]
    and ($r[0].meta|keys|sort)==["correlationId","timestamp"]
    and ($r[0]|keys|sort)==["data","meta"]' >/dev/null || fail "Signature/state invariants failed."
  local time
  time="$(jq -r '.data.contractSignedAt' "${response}")"
  [[ "${time}" =~ ^[0-9TZ:.+-]+$ ]] || fail "Signing time format is invalid."
  [[ "$(db "SELECT contract_signed_at='${time}'::timestamptz
    AND updated_at=contract_signed_at FROM loan_application WHERE id='${id}'::uuid;")" == t ]] \
    || fail "Response signing time differs from the persisted time."
}
check_read() {
  local name="$1" signed="$2"
  jq -e --arg id "${APPROVED_ID}" --argjson signed "${signed}" '
    (keys|sort)==["data","meta"] and (.meta|keys|sort)==["correlationId","timestamp"]
    and (.data|keys|sort)==["applicationStatus","approvedAmount","contractSigned",
      "currency","disbursementTransactionId","loanApplicationId","loanPurpose",
      "productCode","requestedAmount","submittedAt","termMonths","updatedAt"]
    and .data.loanApplicationId==$id and .data.applicationStatus=="APPROVED"
    and .data.productCode=="CONSUMER_CASH_LOAN_V1" and .data.currency=="VND"
    and .data.requestedAmount==50000000 and .data.approvedAmount==50000000
    and .data.termMonths==24 and .data.disbursementTransactionId==null
    and .data.contractSigned==$signed' "${WORK_DIR}/${name}.json" >/dev/null \
    || fail "Read allowlist or business result failed: ${name}"
  local submitted updated
  submitted="$(jq -r '.data.submittedAt' "${WORK_DIR}/${name}.json")"
  updated="$(jq -r '.data.updatedAt' "${WORK_DIR}/${name}.json")"
  [[ "${submitted}" =~ ^[0-9TZ:.+-]+$ && "${updated}" =~ ^[0-9TZ:.+-]+$ ]] \
    || fail "Read business time format is invalid."
  [[ "$(db "SELECT submitted_at='${submitted}'::timestamptz
    AND updated_at='${updated}'::timestamptz FROM loan_application
    WHERE id='${APPROVED_ID}'::uuid;")" == t ]] || fail "Read business times differ from database."
}
record_call() {
  local name="$1"
  no_provider_call "${name}"
  # Only response JSON and a safe request description reach the evidence staging area.
  jq 'if .data.loanPurpose? != null then .data.loanPurpose="REDACTED" else . end' \
    "${WORK_DIR}/${name}.json" >"${WORK_DIR}/safe/${name}-response.json"
  printf 'scenario=%s\nhttpStatus=%s\ncorrelationId=%s\nproviderCalls=0\n' \
    "${name}" "$(<"${WORK_DIR}/${name}.status")" "$(<"${WORK_DIR}/${name}.corr")" \
    >"${WORK_DIR}/safe/${name}-summary.txt"
}

snapshot "${APPROVED_ID}" "${WORK_DIR}/before.json"
check "${WORK_DIR}/before.json" '.status=="APPROVED" and .signed==false
  and .contractVersion==null and .signedAt==null and .approvedAmount==50000000' \
  "Use a fresh APPROVED unsigned VS-05 application."
BASE_PATH="/api/v1/loan-applications/${APPROVED_ID}"
http read-before GET "${BASE_PATH}" a
expect_status read-before 200
check_read read-before false
snapshot "${APPROVED_ID}" "${WORK_DIR}/read-before-after.json"
same_snapshot "${WORK_DIR}/before.json" "${WORK_DIR}/read-before-after.json"
expect_saga_log read-before READ_APPLICATION SUCCESS
record_call read-before

# Rejections run before first signing, so an OTP failure cannot become a replay.
http invalid-otp POST "${BASE_PATH}/contract-signatures" a "${WORK_DIR}/invalid.json"
expect_error invalid-otp 422 OTP_VERIFICATION_FAILED
snapshot "${APPROVED_ID}" "${WORK_DIR}/negative-after.json"
same_snapshot "${WORK_DIR}/before.json" "${WORK_DIR}/negative-after.json"
record_call invalid-otp
http unknown-field POST "${BASE_PATH}/contract-signatures" a "${WORK_DIR}/unknown.json"
expect_error unknown-field 400 REQUEST_UNKNOWN_FIELD
snapshot "${APPROVED_ID}" "${WORK_DIR}/negative-after.json"
same_snapshot "${WORK_DIR}/before.json" "${WORK_DIR}/negative-after.json"
record_call unknown-field

MISSING_ID="$(uuid)"
[[ "$(db "SELECT count(*) FROM loan_application WHERE id='${MISSING_ID}'::uuid;")" == 0 ]] || fail "Missing-ID fixture exists."
http owner-read GET "${BASE_PATH}" b
expect_error owner-read 404 RESOURCE_NOT_FOUND
http missing-read GET "/api/v1/loan-applications/${MISSING_ID}" a
expect_error missing-read 404 RESOURCE_NOT_FOUND
http owner-sign POST "${BASE_PATH}/contract-signatures" b "${WORK_DIR}/valid.json"
expect_error owner-sign 404 RESOURCE_NOT_FOUND
http missing-sign POST "/api/v1/loan-applications/${MISSING_ID}/contract-signatures" a "${WORK_DIR}/valid.json"
expect_error missing-sign 404 RESOURCE_NOT_FOUND
for name in owner-read missing-read owner-sign missing-sign; do
  jq -S '.error' "${WORK_DIR}/${name}.json" >"${WORK_DIR}/${name}-error.json"
  record_call "${name}"
done
cmp -s "${WORK_DIR}/owner-read-error.json" "${WORK_DIR}/missing-read-error.json" || fail "Read exposes ownership existence."
cmp -s "${WORK_DIR}/owner-sign-error.json" "${WORK_DIR}/missing-sign-error.json" || fail "Sign exposes ownership existence."
snapshot "${APPROVED_ID}" "${WORK_DIR}/negative-after.json"
same_snapshot "${WORK_DIR}/before.json" "${WORK_DIR}/negative-after.json"

for entry in "rejected:${REJECTED_ID}" "manual-review:${REVIEW_ID}"; do
  name="${entry%%:*}"; id="${entry#*:}"
  snapshot "${id}" "${WORK_DIR}/${name}-before.json"
  if [[ "${name}" == rejected ]]; then expected=REJECTED; else expected=MANUAL_REVIEW; fi
  check "${WORK_DIR}/${name}-before.json" ".status==\"${expected}\" and .signed==false" "Unexpected non-approved fixture."
  http "${name}" POST "/api/v1/loan-applications/${id}/contract-signatures" a "${WORK_DIR}/valid.json"
  expect_error "${name}" 409 APPLICATION_STATE_CONFLICT
  snapshot "${id}" "${WORK_DIR}/${name}-after.json"
  same_snapshot "${WORK_DIR}/${name}-before.json" "${WORK_DIR}/${name}-after.json"
  record_call "${name}"
  write_safe_snapshot "${WORK_DIR}/${name}-before.json" "${WORK_DIR}/safe/${name}-before-db.json"
  write_safe_snapshot "${WORK_DIR}/${name}-after.json" "${WORK_DIR}/safe/${name}-after-db.json"
done
http unauthenticated-read GET "${BASE_PATH}" none
expect_error unauthenticated-read 401 AUTHENTICATION_REQUIRED
record_call unauthenticated-read
http unauthenticated-sign POST "${BASE_PATH}/contract-signatures" none "${WORK_DIR}/valid.json"
expect_error unauthenticated-sign 401 AUTHENTICATION_REQUIRED
record_call unauthenticated-sign
http internal-customer-read GET "/internal/v1/loan-applications/${APPROVED_ID}" a "" "${SAGA_URL}"
expect_error internal-customer-read 401 AUTHENTICATION_REQUIRED
record_call internal-customer-read
http internal-customer-sign POST "/internal/v1/loan-applications/${APPROVED_ID}/contract-signatures" \
  a "${WORK_DIR}/valid.json" "${SAGA_URL}"
expect_error internal-customer-sign 401 AUTHENTICATION_REQUIRED
record_call internal-customer-sign
snapshot "${APPROVED_ID}" "${WORK_DIR}/negative-after.json"
same_snapshot "${WORK_DIR}/before.json" "${WORK_DIR}/negative-after.json"

http first-sign POST "${BASE_PATH}/contract-signatures" a "${WORK_DIR}/valid.json"
expect_status first-sign 200
snapshot "${APPROVED_ID}" "${WORK_DIR}/signed.json"
check_signature "${APPROVED_ID}" "${WORK_DIR}/before.json" "${WORK_DIR}/signed.json" "${WORK_DIR}/first-sign.json"
expect_saga_log first-sign SIGN_CONTRACT SUCCESS
record_call first-sign
http read-after GET "${BASE_PATH}" a
expect_status read-after 200
check_read read-after true
snapshot "${APPROVED_ID}" "${WORK_DIR}/after-read.json"
same_snapshot "${WORK_DIR}/signed.json" "${WORK_DIR}/after-read.json"
record_call read-after

# A wrong but well-shaped OTP proves replay does not re-verify the OTP.
http same-version-replay POST "${BASE_PATH}/contract-signatures" a "${WORK_DIR}/invalid.json"
expect_status same-version-replay 200
jq -en --slurpfile a "${WORK_DIR}/first-sign.json" --slurpfile b "${WORK_DIR}/same-version-replay.json" \
  '$a[0].data==$b[0].data' >/dev/null || fail "Replay changed the signing result."
snapshot "${APPROVED_ID}" "${WORK_DIR}/after-replay.json"
same_snapshot "${WORK_DIR}/signed.json" "${WORK_DIR}/after-replay.json"
expect_saga_log same-version-replay SIGN_CONTRACT REPLAY
record_call same-version-replay
http different-version POST "${BASE_PATH}/contract-signatures" a "${WORK_DIR}/different.json"
expect_error different-version 409 APPLICATION_STATE_CONFLICT
snapshot "${APPROVED_ID}" "${WORK_DIR}/after-conflict.json"
same_snapshot "${WORK_DIR}/signed.json" "${WORK_DIR}/after-conflict.json"
record_call different-version
write_safe_snapshot "${WORK_DIR}/before.json" "${WORK_DIR}/safe/read-before-db.json"
write_safe_snapshot "${WORK_DIR}/signed.json" "${WORK_DIR}/safe/first-sign-after-db.json"
write_safe_snapshot "${WORK_DIR}/after-read.json" "${WORK_DIR}/safe/read-after-db.json"
write_safe_snapshot "${WORK_DIR}/after-replay.json" "${WORK_DIR}/safe/replay-after-db.json"
printf '%s\n' '{"contractVersion":"1.0","otpCode":"REDACTED"}' \
  >"${WORK_DIR}/safe/first-sign-request-redacted.json"

# Prepare fresh race rows through real submit and the real VS-05 worker.
prepare_approved() {
  local name="$1" id
  jq -n '{productCode:"CONSUMER_CASH_LOAN_V1",requestedAmount:50000000,
    termMonths:24,loanPurpose:"VS06 local acceptance fixture",
    settlementAccountId:"ACC-000001",
    documents:[{documentId:"DMS-OBJ-VS06-OPAQUE-001",documentType:"INCOME_PROOF"}]}' \
    >"${WORK_DIR}/submit.json"
  local status
  status="$(curl --config "${WORK_DIR}/auth-a.cfg" -sS --connect-timeout 3 --max-time 20 \
    -H "X-Correlation-ID: $(uuid)" -H "X-Idempotency-Key: $(uuid)" \
    -H 'Content-Type: application/json' --data-binary "@${WORK_DIR}/submit.json" \
    -o "${WORK_DIR}/${name}-submit.json" -w '%{http_code}' "${BFF_URL}/api/v1/loan-applications")"
  [[ "${status}" == 202 ]] || fail "Race application submit failed."
  id="$(jq -er .data.loanApplicationId "${WORK_DIR}/${name}-submit.json")"
  require_id "${id}"
  for _ in {1..160}; do
    if [[ "$(db "SELECT a.application_status='APPROVED' AND NOT a.contract_signed
      AND u.execution_status='COMPLETED' FROM loan_application a
      JOIN underwriting_execution u ON u.loan_application_id=a.id WHERE a.id='${id}'::uuid;")" == t ]]; then
      printf '%s' "${id}"
      return 0
    fi
    sleep 0.25
  done
  fail "Race application was not approved within the bounded wait."
}
for mode in same different; do
  id="$(prepare_approved "race-${mode}")"
  RUN_IDS="${RUN_IDS},'${id}'"
  snapshot "${id}" "${WORK_DIR}/race-before.json"
  request2="${WORK_DIR}/valid.json"
  [[ "${mode}" == same ]] || request2="${WORK_DIR}/different.json"
  # Near-simultaneous HTTP requests are not a deterministic post-read barrier.
  http "race-${mode}-1" POST "/api/v1/loan-applications/${id}/contract-signatures" a "${WORK_DIR}/valid.json" &
  pid1=$!; PIDS="${pid1}"
  http "race-${mode}-2" POST "/api/v1/loan-applications/${id}/contract-signatures" a "${request2}" &
  pid2=$!; PIDS="${pid1} ${pid2}"
  wait "${pid1}" || fail "First race request failed."
  wait "${pid2}" || fail "Second race request failed."
  PIDS=""
  status1="$(<"${WORK_DIR}/race-${mode}-1.status")"
  status2="$(<"${WORK_DIR}/race-${mode}-2.status")"
  winner="race-${mode}-1"
  if [[ "${mode}" == same ]]; then
    [[ "${status1}" == 200 && "${status2}" == 200 ]] || fail "Same-version outcomes failed."
    jq -en --slurpfile a "${WORK_DIR}/race-same-1.json" --slurpfile b "${WORK_DIR}/race-same-2.json" \
      '$a[0].data==$b[0].data' >/dev/null || fail "Same-version results differ."
  else
    [[ "${status1}:${status2}" == 200:409 || "${status1}:${status2}" == 409:200 ]] \
      || fail "Different-version outcomes failed."
    loser="race-different-2"
    if [[ "${status1}" == 409 ]]; then winner="race-different-2"; loser="race-different-1"; fi
    expect_error "${loser}" 409 APPLICATION_STATE_CONFLICT
  fi
  snapshot "${id}" "${WORK_DIR}/race-after.json"
  check_signature "${id}" "${WORK_DIR}/race-before.json" "${WORK_DIR}/race-after.json" "${WORK_DIR}/${winner}.json"
  record_call "race-${mode}-1"
  record_call "race-${mode}-2"
  write_safe_snapshot "${WORK_DIR}/race-before.json" "${WORK_DIR}/safe/race-${mode}-before-db.json"
  write_safe_snapshot "${WORK_DIR}/race-after.json" "${WORK_DIR}/safe/race-${mode}-after-db.json"
done

# Schema checks complement behavior tests. They cannot prove arbitrary data never leaked.
[[ "$(db "SELECT count(*) FROM information_schema.columns WHERE table_schema='public'
  AND lower(column_name) ~ '(otp|token|secret)';")" == 0 ]] || fail "Unexpected sensitive storage columns."
TABLES="$(db "SELECT string_agg(tablename,',' ORDER BY tablename) FROM pg_tables WHERE schemaname='public';")"
[[ "${TABLES}" == 'flyway_schema_history,idempotency_record,loan_application,loan_document_reference,persistence_probe,underwriting_execution' ]] \
  || fail "Unexpected public database tables; review the VS-06 absence contract."

# Scan only rows owned by this run. Return counts, never database payloads.
for otp in "${VS06_VALID_OTP}" "${INVALID_OTP}"; do
  [[ "$(db "SELECT count(*) FROM (
    SELECT to_jsonb(a)::text AS payload FROM loan_application a WHERE a.id IN (${RUN_IDS})
    UNION ALL SELECT to_jsonb(d)::text FROM loan_document_reference d
      WHERE d.loan_application_id IN (${RUN_IDS})
    UNION ALL SELECT to_jsonb(u)::text FROM underwriting_execution u
      WHERE u.loan_application_id IN (${RUN_IDS})
    UNION ALL SELECT to_jsonb(i)::text FROM idempotency_record i
      WHERE i.resource_id IN (${RUN_IDS})) own_rows
    WHERE payload ~ '(^|[^0-9])${otp}([^0-9]|$)';")" == 0 ]] \
    || fail "OTP-like data was found in a database row from this run."
done

TREE_STATE=clean
if [[ -n "$(git status --porcelain -- lending-saga-orchestrator lending-bff-gateway \
  external-systems-simulator scripts infrastructure/keycloak)" ]]; then TREE_STATE=dirty; fi
printf 'sourceCommit=%s\nworkingTree=%s\njava=%s\npostgres=%s\nmode=local-configured-fixture\n' \
  "$(git rev-parse HEAD)" "${TREE_STATE}" "$(java -version 2>&1 | awk 'NR==1')" "$(db 'SHOW server_version;')" \
  >"${WORK_DIR}/safe/runtime-versions.txt"

# Fail closed. Scan logs privately; never copy them or print matching lines.
for file in .local/app-logs/lending-bff-gateway.log .local/app-logs/lending-saga-orchestrator.log \
  .local/app-logs/external-systems-simulator.log; do
  [[ -f "${file}" ]] || fail "A standard application log is missing."
  for value in "${TOKEN_A}" "${TOKEN_B}" "${SUBJECT_A}" "${SUBJECT_B}" "${CIF_A}" "${CIF_B}"; do
    if grep -Fq -- "${value}" "${file}"; then fail "Sensitive data was found in an application log."; fi
  done
  for otp in "${VS06_VALID_OTP}" "${INVALID_OTP}"; do
    if grep -Eq "(^|[^0-9])${otp}([^0-9]|$)" "${file}"; then fail "An OTP value was found in an application log."; fi
  done
  if grep -Eqi 'Bearer[[:space:]]+[A-Za-z0-9._-]{20,}|eyJ[A-Za-z0-9_-]{20,}' "${file}"; then
    fail "Token-like data was found in an application log."
  fi
done
for value in "${TOKEN_A}" "${TOKEN_B}" "${SUBJECT_A}" "${SUBJECT_B}" "${CIF_A}" "${CIF_B}"; do
  if grep -RFq -- "${value}" "${WORK_DIR}/safe"; then fail "Sensitive data was found in staged evidence."; fi
done
for otp in "${VS06_VALID_OTP}" "${INVALID_OTP}"; do
  if grep -REq "(^|[^0-9])${otp}([^0-9]|$)" "${WORK_DIR}/safe"; then fail "OTP-like data was found in staged evidence."; fi
done
if grep -REqi 'Bearer[[:space:]]+[A-Za-z0-9._-]{20,}|eyJ[A-Za-z0-9_-]{20,}|customerSubject|cifCode|settlementAccountId' "${WORK_DIR}/safe"; then
  fail "A forbidden token or identity field was found in staged evidence."
fi
printf '%s\n' 'serviceScenarios=PASS' 'readNoMutation=PASS' 'firstSignSingleVersionIncrement=PASS' \
  'replayNoMutation=PASS' 'ownershipAntiEnumeration=PASS' 'negativeNoMutation=PASS' \
  'nearSimultaneousHttpSameAndDifferentVersion=PASS' 'deterministicBarrier=SEE_W6_TEST_RESULTS' \
  'relatedStateUnchanged=PASS' 'readSignSimulatorCalls=0' 'unexpectedTables=0' \
  'customerTokenRejectedAtInternalReadSign=PASS' 'runDatabaseKnownOtpMatches=0' \
  >"${WORK_DIR}/safe/service-integration-summary.txt"
printf '%s\n' 'knownTokenMatches=0' 'knownIdentityMatches=0' 'knownOtpMatches=0' \
  'tokenLikeMatches=0' 'rawLogsExported=false' 'rawRequestsExported=false' \
  'scanScope=stagedServiceEvidenceStandardApplicationLogsAndRunDatabaseRows' \
  >"${WORK_DIR}/safe/sensitive-data-scan.txt"
# Publish only after all checks. Do not reuse or overwrite an earlier run directory.
mkdir -p "$(dirname "${OUTPUT_DIR}")"
mkdir "${OUTPUT_DIR}" || fail "Output directory already exists. Choose a new run."
cp "${WORK_DIR}/safe/"* "${OUTPUT_DIR}/"
echo "VS_06_SERVICE_ACCEPTANCE_OK"
