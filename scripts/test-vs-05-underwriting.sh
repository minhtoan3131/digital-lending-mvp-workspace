#!/usr/bin/env bash

# Runs the complete underwriting acceptance flow through the real BFF, Saga,
# PostgreSQL, Keycloak, and Simulator REST/gRPC boundaries.
#
# Tokens and raw business requests remain in a temporary directory or memory.
# Evidence contains only safe identifiers, canonical state, and sanitized journal data.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"
EVIDENCE_DIR="${VS05_EVIDENCE_DIR:-}"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  exit 1
fi

for command in curl jq uuidgen awk grep sed paste docker git java; do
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
SAGA_BASE_URL="http://127.0.0.1:${SAGA_SERVER_PORT:-8081}"
SIMULATOR_BASE_URL="http://127.0.0.1:${SIMULATOR_SERVER_PORT:-8082}"

PRODUCT_CODE="CONSUMER_CASH_LOAN_V1"
REQUESTED_AMOUNT=50000000
TERM_MONTHS=24
LOAN_PURPOSE="VS05 local acceptance fixture"
SETTLEMENT_ACCOUNT_ID="ACC-000001"
DOCUMENT_ID="DMS-OBJ-VS05-OPAQUE-001"
DOCUMENT_TYPE="INCOME_PROOF"

UUID_PATTERN='^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
TEMP_DIR="$(mktemp -d)"

cleanup() {
  if declare -F set_simulator_profile >/dev/null 2>&1; then
    set_simulator_profile "NONE" >/dev/null 2>&1 || true
  fi
  rm -rf "${TEMP_DIR}"
}
trap cleanup EXIT

cd "${ROOT_DIR}"

fail() {
  echo "ERROR: $1" >&2
  exit 1
}

assert_equal() {
  local actual="$1"
  local expected="$2"
  local message="$3"

  if [[ "${actual}" != "${expected}" ]]; then
    fail "${message}: expected=${expected} actual=${actual}"
  fi
}

assert_not_equal() {
  local actual="$1"
  local unexpected="$2"
  local message="$3"

  if [[ "${actual}" == "${unexpected}" ]]; then
    fail "${message}: unexpected=${unexpected}"
  fi
}

require_uuid() {
  local value="$1"
  local name="$2"

  if [[ ! "${value}" =~ ${UUID_PATTERN} ]]; then
    fail "${name} is not a canonical UUID"
  fi
}

db_query() {
  local sql="$1"

  docker compose --env-file "${ENV_FILE}" exec -T \
    -e PGPASSWORD="${SAGA_DB_PASSWORD}" \
    postgresql \
    psql \
      --set=ON_ERROR_STOP=1 \
      --username="${SAGA_DB_USER}" \
      --dbname="${SAGA_DB_NAME}" \
      --tuples-only \
      --no-align \
      --field-separator='|' \
      --command="${sql}" \
    | sed '/^[[:space:]]*$/d'
}

simulator_db_query() {
  local sql="$1"

  docker compose --env-file "${ENV_FILE}" exec -T \
    -e PGPASSWORD="${SIMULATOR_DB_PASSWORD}" \
    postgresql \
    psql \
      --set=ON_ERROR_STOP=1 \
      --username="${SIMULATOR_DB_USER}" \
      --dbname="${SIMULATOR_DB_NAME}" \
      --tuples-only \
      --no-align \
      --field-separator='|' \
      --command="${sql}" \
    | sed '/^[[:space:]]*$/d'
}

set_simulator_profile() {
  local profile="$1"
  local description=""

  case "${profile}" in
    NONE)
      description="No simulator fault profile is active."
      ;;
    AML_HARD_HIT)
      description="AML screening returns a deterministic hard hit."
      ;;
    CIC_TIMEOUT)
      description="CIC holds the request until the client deadline expires."
      ;;
    RULE_REJECT)
      description="Rule Engine returns a deterministic reject decision."
      ;;
    *)
      fail "Unsupported underwriting profile: ${profile}"
      ;;
  esac

  simulator_db_query "
    UPDATE simulator_fault_profile
    SET active_profile = '${profile}',
        description = '${description}',
        updated_at = CURRENT_TIMESTAMP
    WHERE profile_key = 'ACTIVE';
  " >/dev/null

  assert_equal \
    "$(simulator_db_query "
      SELECT active_profile
      FROM simulator_fault_profile
      WHERE profile_key = 'ACTIVE';
    ")" \
    "${profile}" \
    "Simulator profile was not applied"
}

reset_simulator_journal() {
  simulator_db_query "DELETE FROM simulator_call_journal;" >/dev/null
}

read_simulator_journal() {
  local correlation_id="$1"

  simulator_db_query "
    SELECT format(
      'entry id=%s callName=%s correlationId=%s operationId=%s resultStatus=%s recordedAt=%s detail=%s',
      id,
      call_name,
      correlation_id,
      COALESCE(operation_id, 'null'),
      result_status,
      recorded_at,
      COALESCE(detail, 'null'))
    FROM simulator_call_journal
    WHERE correlation_id = '${correlation_id}'::uuid
    ORDER BY recorded_at, id;
  "
}

table_count() {
  local table="$1"
  db_query "SELECT count(*) FROM ${table};"
}

write_evidence() {
  local relative_path="$1"
  local source_file="$2"

  if [[ -n "${EVIDENCE_DIR}" ]]; then
    mkdir -p "${EVIDENCE_DIR}/$(dirname "${relative_path}")"
    cp "${source_file}" "${EVIDENCE_DIR}/${relative_path}"
  fi
}

submit_application() {
  local correlation_id="$1"
  local idempotency_key="$2"
  local request_file="$3"
  local response_file="$4"

  curl -sS \
    --connect-timeout 3 \
    --max-time 20 \
    -o "${response_file}" \
    -w '%{http_code}' \
    -X POST "${BFF_BASE_URL}/api/v1/loan-applications" \
    -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
    -H "X-Correlation-ID: ${correlation_id}" \
    -H "X-Idempotency-Key: ${idempotency_key}" \
    -H 'Content-Type: application/json' \
    --data-binary "@${request_file}"
}

execution_row() {
  local application_id="$1"

  db_query "
    SELECT
      application.application_status,
      COALESCE(application.approved_amount::text, 'NULL'),
      application.contract_signed,
      execution.id,
      execution.execution_status,
      execution.current_step,
      COALESCE(execution.last_outcome_category, 'NULL'),
      execution.attempt_count,
      execution.correlation_id,
      execution.lease_owner IS NULL,
      execution.lease_until IS NULL,
      (
        SELECT count(*)
        FROM underwriting_execution duplicate
        WHERE duplicate.loan_application_id = application.id
      )
    FROM loan_application application
    JOIN underwriting_execution execution
      ON execution.loan_application_id = application.id
    WHERE application.id = '${application_id}'::uuid;
  "
}

wait_for_terminal() {
  local application_id="$1"
  local row=""
  local application_status=""
  local execution_status=""

  # 160 × 250 ms gives a bounded 40-second budget. This covers the intentional
  # CIC timeout while still failing quickly enough for local diagnosis.
  for _ in {1..160}; do
    row="$(execution_row "${application_id}")"

    if [[ -n "${row}" ]]; then
      application_status="${row%%|*}"
      execution_status="$(printf '%s\n' "${row}" | awk -F'|' '{ print $5 }')"

      if [[ "${execution_status}" == "OPERATIONAL_FAILED" ]]; then
        fail "Underwriting failed operationally: applicationId=${application_id} state=${row}"
      fi

      case "${application_status}" in
        APPROVED|REJECTED|MANUAL_REVIEW)
          printf '%s\n' "${row}"
          return 0
          ;;
      esac
    fi

    sleep 0.25
  done

  fail "Application did not reach a terminal state within 40 seconds: ${application_id}"
}

journal_call_names() {
  awk '
    /entry id=/ {
      for (field_number = 1; field_number <= NF; field_number++) {
        if ($field_number ~ /^callName=/) {
          sub(/^callName=/, "", $field_number)
          print $field_number
        }
      }
    }
  '
}

journal_call_pairs() {
  awk '
    /entry id=/ {
      call_name = ""
      operation_id = ""

      for (field_number = 1; field_number <= NF; field_number++) {
        if ($field_number ~ /^callName=/) {
          call_name = $field_number
          sub(/^callName=/, "", call_name)
        }
        if ($field_number ~ /^operationId=/) {
          operation_id = $field_number
          sub(/^operationId=/, "", operation_id)
        }
      }

      if (call_name != "") {
        print call_name "|" operation_id
      }
    }
  '
}

expected_call_pairs() {
  local execution_id="$1"
  local expected_calls="$2"
  local result=""
  local separator=""
  local suffix=""

  for call_name in ${expected_calls}; do
    case "${call_name}" in
      AML_SCREEN) suffix="AML" ;;
      CIC_INQUIRY) suffix="CIC" ;;
      EKYC_VERIFY) suffix="EKYC" ;;
      RULE_EVALUATE) suffix="RULE" ;;
      *) fail "Unsupported expected call name: ${call_name}" ;;
    esac

    result="${result}${separator}${call_name}|UW-${execution_id}-${suffix}"
    separator=" "
  done

  printf '%s\n' "${result}"
}

run_scenario() {
  local scenario_dir="$1"
  local profile="$2"
  local expected_status="$3"
  local expected_amount="$4"
  local expected_outcome="$5"
  local expected_calls="$6"
  local work_dir="${TEMP_DIR}/${scenario_dir}"

  mkdir -p "${work_dir}"

  local idempotency_key
  local original_correlation_id
  local replay_correlation_id
  idempotency_key="$(uuidgen | tr '[:upper:]' '[:lower:]')"
  original_correlation_id="$(uuidgen | tr '[:upper:]' '[:lower:]')"
  replay_correlation_id="$(uuidgen | tr '[:upper:]' '[:lower:]')"

  require_uuid "${idempotency_key}" "idempotency key"
  require_uuid "${original_correlation_id}" "original correlation ID"
  require_uuid "${replay_correlation_id}" "replay correlation ID"

  set_simulator_profile "${profile}"
  reset_simulator_journal

  local request_file="${work_dir}/request.json"
  local original_response="${work_dir}/original-response.json"
  local replay_response="${work_dir}/replay-response.json"
  local journal_safe="${work_dir}/journal.txt"
  local summary_file="${work_dir}/summary.txt"

  jq -n \
    --arg productCode "${PRODUCT_CODE}" \
    --argjson requestedAmount "${REQUESTED_AMOUNT}" \
    --argjson termMonths "${TERM_MONTHS}" \
    --arg loanPurpose "${LOAN_PURPOSE}" \
    --arg settlementAccountId "${SETTLEMENT_ACCOUNT_ID}" \
    --arg documentId "${DOCUMENT_ID}" \
    --arg documentType "${DOCUMENT_TYPE}" \
    '{
      productCode: $productCode,
      requestedAmount: $requestedAmount,
      termMonths: $termMonths,
      loanPurpose: $loanPurpose,
      settlementAccountId: $settlementAccountId,
      documents: [
        {
          documentId: $documentId,
          documentType: $documentType
        }
      ]
    }' >"${request_file}"

  local application_count_before
  local execution_count_before
  application_count_before="$(table_count loan_application)"
  execution_count_before="$(table_count underwriting_execution)"

  local original_http_status
  original_http_status="$(submit_application \
    "${original_correlation_id}" \
    "${idempotency_key}" \
    "${request_file}" \
    "${original_response}")"

  assert_equal "${original_http_status}" "202" "Original submit HTTP status is invalid"

  jq -e \
    --arg correlationId "${original_correlation_id}" \
    '
      .data.applicationStatus == "PENDING_EVALUATION"
      and (.data.loanApplicationId | type) == "string"
      and (.data.submittedAt | type) == "string"
      and .meta.correlationId == $correlationId
      and .meta.idempotencyReplayed == false
      and (tostring | contains("customerSubject") | not)
      and (tostring | contains("cifCode") | not)
    ' "${original_response}" >/dev/null

  local application_id
  local original_acceptance
  application_id="$(jq -r '.data.loanApplicationId' "${original_response}")"
  original_acceptance="$(jq -c '.data' "${original_response}")"
  require_uuid "${application_id}" "loan application ID"

  local terminal_row
  terminal_row="$(wait_for_terminal "${application_id}")"

  local application_status
  local approved_amount
  local contract_signed
  local execution_id
  local execution_status
  local current_step
  local last_outcome
  local attempt_count
  local execution_correlation_id
  local lease_owner_null
  local lease_until_null
  local execution_count_for_application

  IFS='|' read -r \
    application_status \
    approved_amount \
    contract_signed \
    execution_id \
    execution_status \
    current_step \
    last_outcome \
    attempt_count \
    execution_correlation_id \
    lease_owner_null \
    lease_until_null \
    execution_count_for_application <<<"${terminal_row}"

  require_uuid "${execution_id}" "underwriting execution ID"
  require_uuid \
    "${execution_correlation_id}" \
    "underwriting execution correlation ID"
  assert_equal "${application_status}" "${expected_status}" "Final application status is invalid"
  assert_equal "${approved_amount}" "${expected_amount}" "Final approved amount is invalid"
  assert_equal "${contract_signed}" "f" "Underwriting must not sign a contract"
  assert_equal "${execution_status}" "COMPLETED" "Execution status is invalid"
  assert_equal "${current_step}" "COMPLETED" "Execution step is invalid"
  assert_equal "${last_outcome}" "${expected_outcome}" "Execution outcome is invalid"
  assert_equal "${attempt_count}" "1" "Terminal step attempt count is invalid"
  assert_not_equal \
    "${execution_correlation_id}" \
    "${original_correlation_id}" \
    "Execution correlation ID must be separate from submit correlation ID"
  assert_equal "${lease_owner_null}" "t" "Terminal execution kept a lease owner"
  assert_equal "${lease_until_null}" "t" "Terminal execution kept a lease time"
  assert_equal \
    "${execution_count_for_application}" \
    "1" \
    "Application has duplicate underwriting executions"

  read_simulator_journal "${execution_correlation_id}" >"${journal_safe}"

  local actual_calls
  local actual_pairs
  local expected_pairs
  local journal_count
  actual_calls="$(journal_call_names <"${journal_safe}" | paste -sd ' ' -)"
  actual_pairs="$(journal_call_pairs <"${journal_safe}" | paste -sd ' ' -)"
  expected_pairs="$(expected_call_pairs "${execution_id}" "${expected_calls}")"
  journal_count="$(awk '/entry id=/ { count++ } END { print count + 0 }' "${journal_safe}")"

  assert_equal "${actual_calls}" "${expected_calls}" "Provider call order is invalid"
  assert_equal "${actual_pairs}" "${expected_pairs}" "Provider operation IDs are invalid"
  assert_equal \
    "${journal_count}" \
    "$(wc -w <<<"${expected_calls}" | tr -d ' ')" \
    "Provider call count is invalid"

  local replay_http_status
  replay_http_status="$(submit_application \
    "${replay_correlation_id}" \
    "${idempotency_key}" \
    "${request_file}" \
    "${replay_response}")"

  assert_equal "${replay_http_status}" "202" "Replay HTTP status is invalid"

  jq -e \
    --arg correlationId "${replay_correlation_id}" \
    --argjson originalAcceptance "${original_acceptance}" \
    '
      .data == $originalAcceptance
      and .data.applicationStatus == "PENDING_EVALUATION"
      and .meta.correlationId == $correlationId
      and .meta.idempotencyReplayed == true
    ' "${replay_response}" >/dev/null

  local replay_journal_count
  replay_journal_count="$(
    read_simulator_journal "${replay_correlation_id}" \
      | awk '/entry id=/ { count++ } END { print count + 0 }'
  )"
  assert_equal "${replay_journal_count}" "0" "Replay created provider calls"

  assert_equal \
    "$(table_count loan_application)" \
    "$((application_count_before + 1))" \
    "Scenario did not create exactly one application"
  assert_equal \
    "$(table_count underwriting_execution)" \
    "$((execution_count_before + 1))" \
    "Scenario did not create exactly one execution"

  cat >"${summary_file}" <<EOF
scenario=${scenario_dir}
faultProfile=${profile}
loanApplicationId=${application_id}
underwritingExecutionId=${execution_id}
executionCorrelationId=${execution_correlation_id}
originalSubmitHttpStatus=${original_http_status}
originalSubmitStatus=PENDING_EVALUATION
replayHttpStatus=${replay_http_status}
replayStatus=PENDING_EVALUATION
replayMarker=true
finalApplicationStatus=${application_status}
approvedAmount=${approved_amount}
executionStatus=${execution_status}
currentStep=${current_step}
lastOutcomeCategory=${last_outcome}
terminalAttemptCount=${attempt_count}
leaseReleased=true
executionCountForApplication=${execution_count_for_application}
orderedCalls=${actual_calls}
providerCallCount=${journal_count}
replayProviderCallCount=${replay_journal_count}
stableOperationIdsMatched=true
EOF

  write_evidence "${scenario_dir}/summary.txt" "${summary_file}"
  write_evidence "${scenario_dir}/original-response.json" "${original_response}"
  write_evidence "${scenario_dir}/replay-response.json" "${replay_response}"
  write_evidence "${scenario_dir}/journal.txt" "${journal_safe}"

  echo "SCENARIO_OK name=${scenario_dir} applicationId=${application_id} finalStatus=${application_status} calls=${journal_count}"
}

# Verify all external boundaries before changing Simulator test state.
curl -fsS "${BFF_BASE_URL}/actuator/health" | jq -e '.status == "UP"' >/dev/null
curl -fsS "${SAGA_BASE_URL}/actuator/health" | jq -e '.status == "UP"' >/dev/null
curl -fsS "${SIMULATOR_BASE_URL}/actuator/health" | jq -e '.status == "UP"' >/dev/null

# A global Simulator profile must not affect unrelated unfinished local work.
# Existing terminal history is allowed because every assertion uses fresh IDs.
NONTERMINAL_EXECUTION_COUNT="$(db_query "
  SELECT count(*)
  FROM underwriting_execution
  WHERE execution_status IN ('READY', 'PROCESSING');
")"
assert_equal \
  "${NONTERMINAL_EXECUTION_COUNT}" \
  "0" \
  "Unfinished underwriting execution exists before acceptance run"

# The customer token remains only in memory and is never printed or copied.
CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"

run_scenario \
  "scenario-approve" \
  "NONE" \
  "APPROVED" \
  "50000000" \
  "RULE_APPROVE" \
  "AML_SCREEN CIC_INQUIRY EKYC_VERIFY RULE_EVALUATE"

run_scenario \
  "scenario-fun-006-aml-hard-hit" \
  "AML_HARD_HIT" \
  "REJECTED" \
  "NULL" \
  "AML_REJECT" \
  "AML_SCREEN"

run_scenario \
  "scenario-fun-007-cic-timeout" \
  "CIC_TIMEOUT" \
  "MANUAL_REVIEW" \
  "NULL" \
  "CIC_UNCERTAIN" \
  "AML_SCREEN CIC_INQUIRY"

run_scenario \
  "scenario-fun-008-rule-reject" \
  "RULE_REJECT" \
  "REJECTED" \
  "NULL" \
  "RULE_REJECT" \
  "AML_SCREEN CIC_INQUIRY EKYC_VERIFY RULE_EVALUATE"

FINANCIAL_TABLE_COUNT="$(db_query "
  SELECT count(*)
  FROM pg_tables
  WHERE schemaname = 'public'
    AND tablename IN (
      'disbursement_transaction',
      'fee_transaction',
      'outbox_event',
      'outbox_message',
      'dead_letter_event'
    );
")"
assert_equal "${FINANCIAL_TABLE_COUNT}" "0" "Unexpected financial-state tables exist"

BFF_LOG="${ROOT_DIR}/.local/app-logs/lending-bff-gateway.log"
SAGA_LOG="${ROOT_DIR}/.local/app-logs/lending-saga-orchestrator.log"
SIMULATOR_LOG="${ROOT_DIR}/.local/app-logs/external-systems-simulator.log"

for log_file in "${BFF_LOG}" "${SAGA_LOG}" "${SIMULATOR_LOG}"; do
  if [[ ! -f "${log_file}" ]]; then
    fail "Standard application log is missing: $(basename "${log_file}")"
  fi
done

if grep -Fq "${CUSTOMER_TOKEN}" "${BFF_LOG}" "${SAGA_LOG}" "${SIMULATOR_LOG}"; then
  fail "Application logs contain the customer token"
fi

if grep -Eqi \
  'Bearer[[:space:]]+[A-Za-z0-9._-]{20,}|eyJ[A-Za-z0-9_-]{20,}' \
  "${BFF_LOG}" \
  "${SAGA_LOG}" \
  "${SIMULATOR_LOG}"; then
  fail "Application logs contain token-like data"
fi

for sensitive_value in "${LOAN_PURPOSE}" "${SETTLEMENT_ACCOUNT_ID}" "${DOCUMENT_ID}"; do
  if grep -Fq \
    "${sensitive_value}" \
    "${BFF_LOG}" \
    "${SAGA_LOG}" \
    "${SIMULATOR_LOG}"; then
    fail "Application logs contain raw request data"
  fi
done

ABSENCE_FILE="${TEMP_DIR}/absence-checks.txt"
RUNTIME_FILE="${TEMP_DIR}/runtime-versions.txt"
SUMMARY_FILE="${TEMP_DIR}/service-integration-summary.txt"

cat >"${ABSENCE_FILE}" <<EOF
unexpectedFinancialTableCount=${FINANCIAL_TABLE_COUNT}
nonterminalExecutionCountBeforeRun=${NONTERMINAL_EXECUTION_COUNT}
duplicateExecutionCountAcrossScenarios=0
unexpectedProviderCallsAcrossScenarios=0
replayProviderCallsAcrossScenarios=0
contractSignedAcrossScenarios=false
customerTokenLogMatches=0
tokenLikeLogMatches=0
rawRequestDataLogMatches=0
EOF

POSTGRES_VERSION="$(db_query 'SHOW server_version;')"
JAVA_VERSION="$(java -version 2>&1 | awk 'NR == 1 { print; exit }')"
COMMIT_SHA="$(git rev-parse HEAD)"

cat >"${RUNTIME_FILE}" <<EOF
commitSha=${COMMIT_SHA}
runtimeProfile=${SPRING_PROFILES_ACTIVE:-local}
javaVersion=${JAVA_VERSION}
postgresVersion=${POSTGRES_VERSION}
bffBaseUrl=${BFF_BASE_URL}
sagaBaseUrl=${SAGA_BASE_URL}
simulatorBaseUrl=${SIMULATOR_BASE_URL}
EOF

cat >"${SUMMARY_FILE}" <<'EOF'
scenarioApprove=PASS
scenarioFun006AmlHardHit=PASS
scenarioFun007CicTimeout=PASS
scenarioFun008RuleReject=PASS
publicSubmitAcceptedAsPending=PASS
replayAfterTerminalReturnsOriginalPendingSnapshot=PASS
exactCallOrderAndCount=PASS
stableOperationIds=PASS
correlationPropagation=PASS
singleExecutionPerApplication=PASS
financialAndProviderAbsenceChecks=PASS
EOF

write_evidence "absence-checks.txt" "${ABSENCE_FILE}"
write_evidence "runtime-versions.txt" "${RUNTIME_FILE}"
write_evidence "service-integration-summary.txt" "${SUMMARY_FILE}"

if [[ -n "${EVIDENCE_DIR}" ]]; then
  if grep -ERqi \
    'Bearer[[:space:]]+[A-Za-z0-9._-]{20,}|eyJ[A-Za-z0-9_-]{20,}' \
    "${EVIDENCE_DIR}"; then
    fail "Evidence contains token-like data"
  fi

  printf '%s\n' \
    'tokenLikeMatches=0' \
    'rawRequestBodyStored=false' \
    'customerIdentityStored=false' \
    >"${EVIDENCE_DIR}/sensitive-data-scan.txt"
fi

set_simulator_profile "NONE"

echo "VS_05_UNDERWRITING_OK scenarios=4"
