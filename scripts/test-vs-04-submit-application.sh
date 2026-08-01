#!/usr/bin/env bash

# Runs the complete public submit flow through the real BFF, Saga, and PostgreSQL.
# The script never writes tokens, secrets, or the raw business request to evidence.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"
EVIDENCE_DIR="${VS04_EVIDENCE_DIR:-}"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  exit 1
fi

for command in curl jq uuidgen awk grep shasum docker git; do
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

IDEMPOTENCY_KEY="$(uuidgen | tr '[:upper:]' '[:lower:]')"
UNUSED_IDEMPOTENCY_KEY="$(uuidgen | tr '[:upper:]' '[:lower:]')"
ORIGINAL_CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"
REPLAY_CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"
CONFLICT_CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"
VALIDATION_CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"
SECURITY_CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"

PRODUCT_CODE="CONSUMER_CASH_LOAN_V1"
ORIGINAL_AMOUNT=50000000
CONFLICT_AMOUNT=60000000
TERM_MONTHS=24
LOAN_PURPOSE="Mua sam thiet bi gia dinh"
SETTLEMENT_ACCOUNT_ID="ACC-000001"
DOCUMENT_TYPE="INCOME_PROOF"
DOCUMENT_ID="${VS04_DOCUMENT_ID:-DMS-OBJ-VS04-OPAQUE-001}"

if [[ -n "${VS04_DOCUMENT_ID:-}" ]]; then
  DOCUMENT_SOURCE="provided-vs03-reference"
else
  DOCUMENT_SOURCE="opaque-reference-fixture"
fi

UUID_V4_PATTERN='^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$'
SAFE_REFERENCE_PATTERN='^[A-Za-z0-9-]{1,64}$'
SAFE_SUBJECT_PATTERN='^[A-Za-z0-9._:@-]{1,128}$'
CIF_PATTERN='^[A-Z0-9]{6,32}$'

for value in \
  "${IDEMPOTENCY_KEY}" \
  "${UNUSED_IDEMPOTENCY_KEY}" \
  "${ORIGINAL_CORRELATION_ID}" \
  "${REPLAY_CORRELATION_ID}" \
  "${CONFLICT_CORRELATION_ID}" \
  "${VALIDATION_CORRELATION_ID}" \
  "${SECURITY_CORRELATION_ID}"; do
  if [[ ! "${value}" =~ ${UUID_V4_PATTERN} ]]; then
    echo "ERROR: uuidgen did not create a canonical UUID v4." >&2
    exit 1
  fi
done

if [[ ! "${DOCUMENT_ID}" =~ ${SAFE_REFERENCE_PATTERN} ]]; then
  echo "ERROR: VS04_DOCUMENT_ID must be a safe opaque reference." >&2
  exit 1
fi

TEMP_DIR="$(mktemp -d)"
ORIGINAL_REQUEST="${TEMP_DIR}/original-request.json"
CONFLICT_REQUEST="${TEMP_DIR}/conflict-request.json"
ORIGINAL_RESPONSE="${TEMP_DIR}/original-response.json"
ORIGINAL_HEADERS="${TEMP_DIR}/original-headers.txt"
REPLAY_RESPONSE="${TEMP_DIR}/replay-response.json"
REPLAY_HEADERS="${TEMP_DIR}/replay-headers.txt"
CONFLICT_RESPONSE="${TEMP_DIR}/conflict-response.json"
CONFLICT_HEADERS="${TEMP_DIR}/conflict-headers.txt"
VALIDATION_RESPONSE="${TEMP_DIR}/validation-response.json"
VALIDATION_HEADERS="${TEMP_DIR}/validation-headers.txt"
SECURITY_RESPONSE="${TEMP_DIR}/security-response.json"
SECURITY_HEADERS="${TEMP_DIR}/security-headers.txt"

cleanup() {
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

table_count() {
  local table="$1"
  db_query "SELECT count(*) FROM ${table};"
}

header_value() {
  local file="$1"
  local header_name="$2"

  awk -F': *' \
    -v expected="${header_name}" \
    'tolower($1) == tolower(expected) {
       sub("\r$", "", $2);
       value = $2
     }
     END { print value }' \
    "${file}"
}

write_evidence() {
  local name="$1"
  local source="$2"

  if [[ -n "${EVIDENCE_DIR}" ]]; then
    mkdir -p "${EVIDENCE_DIR}"
    cp "${source}" "${EVIDENCE_DIR}/${name}"
  fi
}

provider_call_count() {
  local correlation_id="$1"
  local output

  output="$(
    ./scripts/simulator-journal.sh list \
      --correlation-id "${correlation_id}"
  )"

  printf '%s\n' "${output}" \
    | awk '/callName=/ { count++ } END { print count + 0 }'
}

database_row() {
  db_query "
    SELECT
      la.id,
      la.customer_subject = '${CUSTOMER_SUBJECT}',
      la.cif_code = '${CUSTOMER_CIF}',
      la.product_code,
      la.requested_amount,
      la.term_months,
      la.currency,
      la.application_status,
      la.approved_amount IS NULL,
      la.contract_signed,
      la.loan_purpose = '${LOAN_PURPOSE}',
      la.settlement_account_id = '${SETTLEMENT_ACCOUNT_ID}',
      (
        SELECT count(*)
        FROM loan_document_reference document
        WHERE document.loan_application_id = la.id
      ),
      (
        SELECT count(*) = 1
        FROM loan_document_reference document
        WHERE document.loan_application_id = la.id
          AND document.document_id = '${DOCUMENT_ID}'
          AND document.document_type = '${DOCUMENT_TYPE}'
      ),
      ir.request_hash,
      ir.fingerprint_version,
      ir.processing_status,
      ir.resource_type,
      ir.resource_id,
      ir.snapshot_schema_version,
      ir.response_snapshot::text
    FROM idempotency_record ir
    JOIN loan_application la ON la.id = ir.resource_id
    WHERE ir.principal_id = '${CUSTOMER_SUBJECT}'
      AND ir.operation_type = 'SUBMIT_APPLICATION'
      AND ir.idempotency_key = '${IDEMPOTENCY_KEY}';
  "
}

submit_with_token() {
  local correlation_id="$1"
  local idempotency_key="$2"
  local request_file="$3"
  local response_file="$4"
  local headers_file="$5"

  curl -sS \
    --connect-timeout 3 \
    --max-time 20 \
    -D "${headers_file}" \
    -o "${response_file}" \
    -w '%{http_code}' \
    -X POST "${BFF_BASE_URL}/api/v1/loan-applications" \
    -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
    -H "X-Correlation-ID: ${correlation_id}" \
    -H "X-Idempotency-Key: ${idempotency_key}" \
    -H 'Content-Type: application/json' \
    --data-binary "@${request_file}"
}

curl -fsS "${BFF_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null
curl -fsS "${SAGA_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null
curl -fsS "${SIMULATOR_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null

CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"

# Decode only the trusted claims needed for database comparison.
# The token itself remains in memory and is never printed or copied.
TOKEN_IDENTITY="$(
  printf '%s' "${CUSTOMER_TOKEN}" \
    | jq -Rr '
        split(".")[1]
        | . + ("=" * ((4 - (length % 4)) % 4))
        | gsub("-"; "+")
        | gsub("_"; "/")
        | @base64d
        | fromjson
        | [.sub, .cifCode]
        | @tsv
      '
)"

IFS=$'\t' read -r CUSTOMER_SUBJECT CUSTOMER_CIF <<<"${TOKEN_IDENTITY}"

if [[ ! "${CUSTOMER_SUBJECT}" =~ ${SAFE_SUBJECT_PATTERN} ]]; then
  fail "Customer JWT subject is missing or unsafe for the test query"
fi
if [[ ! "${CUSTOMER_CIF}" =~ ${CIF_PATTERN} ]]; then
  fail "Customer JWT cifCode is missing or invalid"
fi

jq -n \
  --arg productCode "${PRODUCT_CODE}" \
  --argjson requestedAmount "${ORIGINAL_AMOUNT}" \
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
  }' >"${ORIGINAL_REQUEST}"

jq \
  --argjson requestedAmount "${CONFLICT_AMOUNT}" \
  '.requestedAmount = $requestedAmount' \
  "${ORIGINAL_REQUEST}" >"${CONFLICT_REQUEST}"

# This oracle is independent from SubmitApplicationFingerprint.
# Field order and compact UTF-8 JSON follow the version 1 contract.
CANONICAL_JSON="$(
  jq -cn \
    --arg productCode "${PRODUCT_CODE}" \
    --argjson requestedAmount "${ORIGINAL_AMOUNT}" \
    --argjson termMonths "${TERM_MONTHS}" \
    --arg loanPurpose "${LOAN_PURPOSE}" \
    --arg settlementAccountId "${SETTLEMENT_ACCOUNT_ID}" \
    --arg documentId "${DOCUMENT_ID}" \
    --arg documentType "${DOCUMENT_TYPE}" \
    '{
      fingerprintVersion: 1,
      operationType: "SUBMIT_APPLICATION",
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
    }'
)"

EXPECTED_REQUEST_HASH="$(
  printf '%s' "${CANONICAL_JSON}" \
    | shasum -a 256 \
    | awk '{print $1}'
)"

./scripts/simulator-journal.sh reset >/dev/null

APPLICATION_COUNT_BEFORE="$(table_count loan_application)"
DOCUMENT_COUNT_BEFORE="$(table_count loan_document_reference)"
IDEMPOTENCY_COUNT_BEFORE="$(table_count idempotency_record)"

ORIGINAL_STATUS="$(
  submit_with_token \
    "${ORIGINAL_CORRELATION_ID}" \
    "${IDEMPOTENCY_KEY}" \
    "${ORIGINAL_REQUEST}" \
    "${ORIGINAL_RESPONSE}" \
    "${ORIGINAL_HEADERS}"
)"

assert_equal "${ORIGINAL_STATUS}" "202" "Original submit HTTP status is invalid"

jq -e \
  --arg correlationId "${ORIGINAL_CORRELATION_ID}" \
  '
    (. | keys | sort) == ["data", "meta"]
    and (.data | keys | sort) == [
      "applicationStatus",
      "loanApplicationId",
      "submittedAt"
    ]
    and (.meta | keys | sort) == [
      "correlationId",
      "idempotencyReplayed"
    ]
    and (.data.loanApplicationId | type) == "string"
    and .data.applicationStatus == "PENDING_EVALUATION"
    and (.data.submittedAt | type) == "string"
    and .meta.correlationId == $correlationId
    and .meta.idempotencyReplayed == false
    and (tostring | contains("customerSubject") | not)
    and (tostring | contains("cifCode") | not)
    and (tostring | contains("requestHash") | not)
    and (tostring | contains("responseSnapshot") | not)
  ' "${ORIGINAL_RESPONSE}" >/dev/null

APPLICATION_ID="$(jq -r '.data.loanApplicationId' "${ORIGINAL_RESPONSE}")"
ORIGINAL_SUBMITTED_AT="$(jq -r '.data.submittedAt' "${ORIGINAL_RESPONSE}")"
ORIGINAL_ACCEPTANCE="$(jq -c '.data' "${ORIGINAL_RESPONSE}")"

if [[ ! "${APPLICATION_ID}" =~ ^[0-9a-f-]{36}$ ]]; then
  fail "Original response loanApplicationId is not a canonical UUID"
fi

assert_equal \
  "$(header_value "${ORIGINAL_HEADERS}" "Location")" \
  "/api/v1/loan-applications/${APPLICATION_ID}" \
  "Original Location header is invalid"
assert_equal \
  "$(header_value "${ORIGINAL_HEADERS}" "X-Idempotency-Replayed")" \
  "false" \
  "Original replay header is invalid"
assert_equal \
  "$(header_value "${ORIGINAL_HEADERS}" "X-Correlation-ID")" \
  "${ORIGINAL_CORRELATION_ID}" \
  "Original correlation header is invalid"

DATABASE_ROW_ORIGINAL="$(database_row)"

if [[ -z "${DATABASE_ROW_ORIGINAL}" ]]; then
  fail "Original durable state was not found"
fi

IFS='|' read -r \
  DB_APPLICATION_ID \
  DB_SUBJECT_MATCHED \
  DB_CIF_MATCHED \
  DB_PRODUCT_CODE \
  DB_REQUESTED_AMOUNT \
  DB_TERM_MONTHS \
  DB_CURRENCY \
  DB_APPLICATION_STATUS \
  DB_APPROVED_AMOUNT_NULL \
  DB_CONTRACT_SIGNED \
  DB_PURPOSE_MATCHED \
  DB_ACCOUNT_MATCHED \
  DB_DOCUMENT_COUNT \
  DB_DOCUMENT_MATCHED \
  DB_REQUEST_HASH \
  DB_FINGERPRINT_VERSION \
  DB_PROCESSING_STATUS \
  DB_RESOURCE_TYPE \
  DB_RESOURCE_ID \
  DB_SNAPSHOT_VERSION \
  DB_SNAPSHOT <<<"${DATABASE_ROW_ORIGINAL}"

assert_equal "${DB_APPLICATION_ID}" "${APPLICATION_ID}" "Application ID does not match database"
assert_equal "${DB_SUBJECT_MATCHED}" "t" "Stored subject does not match verified JWT"
assert_equal "${DB_CIF_MATCHED}" "t" "Stored cifCode does not match verified JWT"
assert_equal "${DB_PRODUCT_CODE}" "${PRODUCT_CODE}" "Stored product code is invalid"
assert_equal "${DB_REQUESTED_AMOUNT}" "${ORIGINAL_AMOUNT}" "Stored amount is invalid"
assert_equal "${DB_TERM_MONTHS}" "${TERM_MONTHS}" "Stored term is invalid"
assert_equal "${DB_CURRENCY}" "VND" "Stored currency is invalid"
assert_equal "${DB_APPLICATION_STATUS}" "PENDING_EVALUATION" "Stored status is invalid"
assert_equal "${DB_APPROVED_AMOUNT_NULL}" "t" "approvedAmount must be null"
assert_equal "${DB_CONTRACT_SIGNED}" "f" "contractSigned must be false"
assert_equal "${DB_PURPOSE_MATCHED}" "t" "Stored normalized purpose is invalid"
assert_equal "${DB_ACCOUNT_MATCHED}" "t" "Stored settlement account is invalid"
assert_equal "${DB_DOCUMENT_COUNT}" "1" "Document relation count is invalid"
assert_equal "${DB_DOCUMENT_MATCHED}" "t" "Stored document relation is invalid"
assert_equal "${DB_REQUEST_HASH}" "${EXPECTED_REQUEST_HASH}" "Request hash oracle does not match"
assert_equal "${DB_FINGERPRINT_VERSION}" "1" "Fingerprint version is invalid"
assert_equal "${DB_PROCESSING_STATUS}" "COMPLETED" "Idempotency status is invalid"
assert_equal "${DB_RESOURCE_TYPE}" "LOAN_APPLICATION" "Resource type is invalid"
assert_equal "${DB_RESOURCE_ID}" "${APPLICATION_ID}" "Resource ID is invalid"
assert_equal "${DB_SNAPSHOT_VERSION}" "1" "Snapshot schema version is invalid"

printf '%s' "${DB_SNAPSHOT}" \
  | jq -e \
      --arg applicationId "${APPLICATION_ID}" \
      --arg submittedAt "${ORIGINAL_SUBMITTED_AT}" \
      '
        (. | keys | sort) == [
          "applicationStatus",
          "loanApplicationId",
          "resultType",
          "schemaVersion",
          "submittedAt"
        ]
        and .schemaVersion == 1
        and .resultType == "SUBMIT_APPLICATION_ACCEPTED"
        and .loanApplicationId == $applicationId
        and .applicationStatus == "PENDING_EVALUATION"
        and .submittedAt == $submittedAt
      ' >/dev/null

assert_equal \
  "$(table_count loan_application)" \
  "$((APPLICATION_COUNT_BEFORE + 1))" \
  "Original submit did not create exactly one application"
assert_equal \
  "$(table_count loan_document_reference)" \
  "$((DOCUMENT_COUNT_BEFORE + 1))" \
  "Original submit did not create exactly one document relation"
assert_equal \
  "$(table_count idempotency_record)" \
  "$((IDEMPOTENCY_COUNT_BEFORE + 1))" \
  "Original submit did not create exactly one idempotency record"

REPLAY_STATUS="$(
  submit_with_token \
    "${REPLAY_CORRELATION_ID}" \
    "${IDEMPOTENCY_KEY}" \
    "${ORIGINAL_REQUEST}" \
    "${REPLAY_RESPONSE}" \
    "${REPLAY_HEADERS}"
)"

assert_equal "${REPLAY_STATUS}" "202" "Replay HTTP status is invalid"

jq -e \
  --arg correlationId "${REPLAY_CORRELATION_ID}" \
  --argjson originalAcceptance "${ORIGINAL_ACCEPTANCE}" \
  '
    .data == $originalAcceptance
    and .meta.correlationId == $correlationId
    and .meta.idempotencyReplayed == true
  ' "${REPLAY_RESPONSE}" >/dev/null

assert_equal \
  "$(header_value "${REPLAY_HEADERS}" "Location")" \
  "/api/v1/loan-applications/${APPLICATION_ID}" \
  "Replay Location header is invalid"
assert_equal \
  "$(header_value "${REPLAY_HEADERS}" "X-Idempotency-Replayed")" \
  "true" \
  "Replay header is invalid"
assert_equal \
  "$(header_value "${REPLAY_HEADERS}" "X-Correlation-ID")" \
  "${REPLAY_CORRELATION_ID}" \
  "Replay correlation header is invalid"
assert_equal \
  "$(database_row)" \
  "${DATABASE_ROW_ORIGINAL}" \
  "Replay changed the durable state"

CONFLICT_STATUS="$(
  submit_with_token \
    "${CONFLICT_CORRELATION_ID}" \
    "${IDEMPOTENCY_KEY}" \
    "${CONFLICT_REQUEST}" \
    "${CONFLICT_RESPONSE}" \
    "${CONFLICT_HEADERS}"
)"

assert_equal "${CONFLICT_STATUS}" "409" "Payload conflict HTTP status is invalid"

jq -e \
  --arg correlationId "${CONFLICT_CORRELATION_ID}" \
  '
    (. | keys | sort) == ["error", "meta"]
    and .error.code == "IDEMPOTENCY_PAYLOAD_CONFLICT"
    and .error.retryable == false
    and (.error.details | type) == "array"
    and .meta.correlationId == $correlationId
    and (tostring | contains("requestHash") | not)
    and (tostring | contains("responseSnapshot") | not)
  ' "${CONFLICT_RESPONSE}" >/dev/null

assert_equal \
  "$(header_value "${CONFLICT_HEADERS}" "X-Correlation-ID")" \
  "${CONFLICT_CORRELATION_ID}" \
  "Conflict correlation header is invalid"
assert_equal \
  "$(database_row)" \
  "${DATABASE_ROW_ORIGINAL}" \
  "Payload conflict changed the winner state"

# This request intentionally omits X-Idempotency-Key.
VALIDATION_STATUS="$(
  curl -sS \
    --connect-timeout 3 \
    --max-time 20 \
    -D "${VALIDATION_HEADERS}" \
    -o "${VALIDATION_RESPONSE}" \
    -w '%{http_code}' \
    -X POST "${BFF_BASE_URL}/api/v1/loan-applications" \
    -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
    -H "X-Correlation-ID: ${VALIDATION_CORRELATION_ID}" \
    -H 'Content-Type: application/json' \
    --data-binary "@${ORIGINAL_REQUEST}"
)"

assert_equal "${VALIDATION_STATUS}" "400" "Missing key HTTP status is invalid"

jq -e \
  --arg correlationId "${VALIDATION_CORRELATION_ID}" \
  '
    .error.code == "IDEMPOTENCY_KEY_REQUIRED"
    and .error.retryable == false
    and .meta.correlationId == $correlationId
  ' "${VALIDATION_RESPONSE}" >/dev/null

# This request intentionally omits Authorization.
SECURITY_STATUS="$(
  curl -sS \
    --connect-timeout 3 \
    --max-time 20 \
    -D "${SECURITY_HEADERS}" \
    -o "${SECURITY_RESPONSE}" \
    -w '%{http_code}' \
    -X POST "${BFF_BASE_URL}/api/v1/loan-applications" \
    -H "X-Correlation-ID: ${SECURITY_CORRELATION_ID}" \
    -H "X-Idempotency-Key: ${UNUSED_IDEMPOTENCY_KEY}" \
    -H 'Content-Type: application/json' \
    --data-binary "@${ORIGINAL_REQUEST}"
)"

assert_equal "${SECURITY_STATUS}" "401" "Unauthenticated submit HTTP status is invalid"

jq -e \
  --arg correlationId "${SECURITY_CORRELATION_ID}" \
  '
    .error.code == "UNAUTHORIZED"
    and .error.retryable == false
    and .meta.correlationId == $correlationId
  ' "${SECURITY_RESPONSE}" >/dev/null

assert_equal \
  "$(table_count loan_application)" \
  "$((APPLICATION_COUNT_BEFORE + 1))" \
  "A replay or rejection created another application"
assert_equal \
  "$(table_count loan_document_reference)" \
  "$((DOCUMENT_COUNT_BEFORE + 1))" \
  "A replay or rejection created another document relation"
assert_equal \
  "$(table_count idempotency_record)" \
  "$((IDEMPOTENCY_COUNT_BEFORE + 1))" \
  "A replay or rejection created another idempotency record"

ORIGINAL_PROVIDER_CALLS="$(provider_call_count "${ORIGINAL_CORRELATION_ID}")"
REPLAY_PROVIDER_CALLS="$(provider_call_count "${REPLAY_CORRELATION_ID}")"
CONFLICT_PROVIDER_CALLS="$(provider_call_count "${CONFLICT_CORRELATION_ID}")"
VALIDATION_PROVIDER_CALLS="$(provider_call_count "${VALIDATION_CORRELATION_ID}")"
SECURITY_PROVIDER_CALLS="$(provider_call_count "${SECURITY_CORRELATION_ID}")"

assert_equal "${ORIGINAL_PROVIDER_CALLS}" "0" "Original submit called a provider"
assert_equal "${REPLAY_PROVIDER_CALLS}" "0" "Replay called a provider"
assert_equal "${CONFLICT_PROVIDER_CALLS}" "0" "Payload conflict called a provider"
assert_equal "${VALIDATION_PROVIDER_CALLS}" "0" "Invalid request called a provider"
assert_equal "${SECURITY_PROVIDER_CALLS}" "0" "Unauthenticated request called a provider"

FINANCIAL_TABLE_COUNT="$(
  db_query "
    SELECT count(*)
    FROM pg_tables
    WHERE schemaname = 'public'
      AND tablename IN (
        'disbursement_transaction',
        'outbox_event',
        'outbox_message'
      );
  "
)"

assert_equal "${FINANCIAL_TABLE_COUNT}" "0" "Unexpected financial-state tables exist"

BFF_LOG="${ROOT_DIR}/.local/app-logs/lending-bff-gateway.log"
SAGA_LOG="${ROOT_DIR}/.local/app-logs/lending-saga-orchestrator.log"

if [[ ! -f "${BFF_LOG}" || ! -f "${SAGA_LOG}" ]]; then
  fail "Standard BFF and Saga app logs are required for the no-leak scan"
fi

if grep -Fq "${CUSTOMER_TOKEN}" "${BFF_LOG}" "${SAGA_LOG}"; then
  fail "Application logs contain the Customer Token"
fi

if grep -Eqi \
  'Bearer[[:space:]]+[A-Za-z0-9._-]+|eyJ[A-Za-z0-9_-]+' \
  "${BFF_LOG}" \
  "${SAGA_LOG}"; then
  fail "Application logs contain token-like data"
fi

for sensitive_value in \
  "${LOAN_PURPOSE}" \
  "${SETTLEMENT_ACCOUNT_ID}" \
  "${DOCUMENT_ID}"; do
  if grep -Fq "${sensitive_value}" "${BFF_LOG}" "${SAGA_LOG}"; then
    fail "Application logs contain raw submit business data"
  fi
done

# Saga logs this safe rejection classification with the propagated correlation ID.
# Observing it proves that the BFF-to-Saga HTTP call kept the request correlation.
if ! grep -F "${CONFLICT_CORRELATION_ID}" "${SAGA_LOG}" \
  | grep -Fq "Internal submit payload conflict"; then
  fail "Saga did not observe the propagated conflict correlation ID"
fi

REQUEST_METADATA="${TEMP_DIR}/request-metadata.txt"
DATABASE_EVIDENCE="${TEMP_DIR}/database-state.txt"
ABSENCE_EVIDENCE="${TEMP_DIR}/absence-checks.txt"
AUTOMATED_TEST_METADATA="${TEMP_DIR}/automated-test-metadata.txt"

cat >"${REQUEST_METADATA}" <<EOF
method=POST
publicPath=/api/v1/loan-applications
idempotencyKey=${IDEMPOTENCY_KEY}
idempotencyKeyClassification=test-only-uuid-v4
originalCorrelationId=${ORIGINAL_CORRELATION_ID}
replayCorrelationId=${REPLAY_CORRELATION_ID}
conflictCorrelationId=${CONFLICT_CORRELATION_ID}
validationCorrelationId=${VALIDATION_CORRELATION_ID}
securityCorrelationId=${SECURITY_CORRELATION_ID}
documentReference=${DOCUMENT_ID}
documentSource=${DOCUMENT_SOURCE}
documentVerificationBySubmit=not-performed
expectedRequestHash=${EXPECTED_REQUEST_HASH}
EOF

cat >"${DATABASE_EVIDENCE}" <<EOF
loanApplicationId=${APPLICATION_ID}
applicationStatus=${DB_APPLICATION_STATUS}
approvedAmountIsNull=${DB_APPROVED_AMOUNT_NULL}
contractSigned=${DB_CONTRACT_SIGNED}
trustedSubjectMatched=${DB_SUBJECT_MATCHED}
trustedCifMatched=${DB_CIF_MATCHED}
documentCountForApplication=${DB_DOCUMENT_COUNT}
documentReferenceMatched=${DB_DOCUMENT_MATCHED}
idempotencyStatus=${DB_PROCESSING_STATUS}
resourceType=${DB_RESOURCE_TYPE}
resourceIdMatched=true
requestHash=${DB_REQUEST_HASH}
fingerprintVersion=${DB_FINGERPRINT_VERSION}
snapshotSchemaVersion=${DB_SNAPSHOT_VERSION}
snapshot=${DB_SNAPSHOT}
applicationCountBefore=${APPLICATION_COUNT_BEFORE}
applicationCountAfter=$((APPLICATION_COUNT_BEFORE + 1))
documentCountBefore=${DOCUMENT_COUNT_BEFORE}
documentCountAfter=$((DOCUMENT_COUNT_BEFORE + 1))
idempotencyCountBefore=${IDEMPOTENCY_COUNT_BEFORE}
idempotencyCountAfter=$((IDEMPOTENCY_COUNT_BEFORE + 1))
durableStateUnchangedAfterReplay=true
durableStateUnchangedAfterConflict=true
EOF

cat >"${ABSENCE_EVIDENCE}" <<EOF
originalProviderCallCount=${ORIGINAL_PROVIDER_CALLS}
replayProviderCallCount=${REPLAY_PROVIDER_CALLS}
conflictProviderCallCount=${CONFLICT_PROVIDER_CALLS}
validationProviderCallCount=${VALIDATION_PROVIDER_CALLS}
securityProviderCallCount=${SECURITY_PROVIDER_CALLS}
financialTableCount=${FINANCIAL_TABLE_COUNT}
bffBusinessPersistence=absent-by-architecture
customerTokenForwardedToSaga=false
sagaTrustedBffServiceTokenAccepted=true
sagaConflictCorrelationObserved=true
tokenLikeLogMatches=0
rawSubmitBusinessDataLogMatches=0
EOF

POSTGRES_VERSION="$(db_query 'SHOW server_version;')"
COMMIT_SHA="$(git rev-parse HEAD)"

cat >"${AUTOMATED_TEST_METADATA}" <<EOF
commitSha=${COMMIT_SHA}
runtimeProfile=${SPRING_PROFILES_ACTIVE:-local}
postgresVersion=${POSTGRES_VERSION}
bffBaseUrl=${BFF_BASE_URL}
sagaBaseUrl=${SAGA_BASE_URL}
simulatorBaseUrl=${SIMULATOR_BASE_URL}
EOF

write_evidence "request-metadata.txt" "${REQUEST_METADATA}"
write_evidence "original-response.json" "${ORIGINAL_RESPONSE}"
write_evidence "original-headers.txt" "${ORIGINAL_HEADERS}"
write_evidence "replay-response.json" "${REPLAY_RESPONSE}"
write_evidence "replay-headers.txt" "${REPLAY_HEADERS}"
write_evidence "conflict-response.json" "${CONFLICT_RESPONSE}"
write_evidence "conflict-headers.txt" "${CONFLICT_HEADERS}"
write_evidence "validation-response.json" "${VALIDATION_RESPONSE}"
write_evidence "security-response.json" "${SECURITY_RESPONSE}"
write_evidence "database-state.txt" "${DATABASE_EVIDENCE}"
write_evidence "absence-checks.txt" "${ABSENCE_EVIDENCE}"
write_evidence "automated-test-metadata.txt" "${AUTOMATED_TEST_METADATA}"

echo "VS_04_ORIGINAL_OK correlationId=${ORIGINAL_CORRELATION_ID} applicationId=${APPLICATION_ID}"
echo "VS_04_REPLAY_OK correlationId=${REPLAY_CORRELATION_ID} replayed=true"
echo "VS_04_CONFLICT_OK correlationId=${CONFLICT_CORRELATION_ID} code=IDEMPOTENCY_PAYLOAD_CONFLICT"
echo "VS_04_VALIDATION_OK correlationId=${VALIDATION_CORRELATION_ID} code=IDEMPOTENCY_KEY_REQUIRED"
echo "VS_04_SECURITY_OK correlationId=${SECURITY_CORRELATION_ID} code=UNAUTHORIZED"
echo "VS_04_ABSENCE_OK providerCalls=0 financialTables=0 noLeak=true"
jq . "${ORIGINAL_RESPONSE}"
jq . "${REPLAY_RESPONSE}"
jq . "${CONFLICT_RESPONSE}"
