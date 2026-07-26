#!/usr/bin/env bash

# Runs VS-03 FUN-004 through the real BFF and Simulator.
# Required: local infrastructure, BFF, and Simulator are ready.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"
FIXTURE_FILE="${ROOT_DIR}/external-systems-simulator/src/test/resources/fixtures/dms/income-proof.pdf"

EXPECTED_FIXTURE_SIZE=13062
EXPECTED_FIXTURE_SHA256="6d1b6bad8eabe447572aaed33cc1e7d485c6ec7d2bdd86b85b34db442b772176"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  exit 1
fi

for command in curl jq uuidgen awk grep shasum wc find docker; do
  if ! command -v "${command}" >/dev/null 2>&1; then
    echo "ERROR: ${command} is required." >&2
    exit 1
  fi
done

if [[ ! -f "${FIXTURE_FILE}" ]]; then
  echo "ERROR: DMS fixture not found." >&2
  exit 1
fi

set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

BFF_BASE_URL="http://127.0.0.1:${BFF_SERVER_PORT:-8080}"
SIMULATOR_BASE_URL="http://127.0.0.1:${SIMULATOR_SERVER_PORT:-8082}"
CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"
NEGATIVE_CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"

TEMP_DIR="$(mktemp -d)"
RESPONSE_FILE="${TEMP_DIR}/upload-response.json"
NEGATIVE_RESPONSE_FILE="${TEMP_DIR}/invalid-upload-response.json"

cleanup() {
  rm -rf "${TEMP_DIR}"
}
trap cleanup EXIT

cd "${ROOT_DIR}"

db_query() {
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
      --command="${sql}"
}

count_final_objects() {
  find "${DMS_STORAGE_ROOT}/objects" \
    -type f \
    -name '*.bin' \
    2>/dev/null \
    | wc -l \
    | tr -d ' '
}

write_evidence() {
  local name="$1"
  local source="$2"

  if [[ -n "${VS03_EVIDENCE_DIR:-}" ]]; then
    mkdir -p "${VS03_EVIDENCE_DIR}"
    cp "${source}" "${VS03_EVIDENCE_DIR}/${name}"
  fi
}

curl -fsS "${BFF_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null
curl -fsS "${SIMULATOR_BASE_URL}/actuator/health" \
  | jq -e '.status == "UP"' >/dev/null

CONFIGURED_STORAGE_ROOT="${SIMULATOR_DMS_STORAGE_ROOT:-../.local/dms-binary}"

if [[ "${CONFIGURED_STORAGE_ROOT}" = /* ]]; then
  DMS_STORAGE_ROOT="${CONFIGURED_STORAGE_ROOT}"
else
  DMS_STORAGE_ROOT="$(
    cd "${ROOT_DIR}/external-systems-simulator"
    cd "${CONFIGURED_STORAGE_ROOT}"
    pwd -P
  )"
fi

if [[ ! -d "${DMS_STORAGE_ROOT}/tmp"
      || ! -d "${DMS_STORAGE_ROOT}/objects" ]]; then
  echo "ERROR: DMS storage directories are not ready." >&2
  exit 1
fi

FIXTURE_SIZE="$(
  wc -c <"${FIXTURE_FILE}" | tr -d ' '
)"
FIXTURE_SHA256="$(
  shasum -a 256 "${FIXTURE_FILE}" | awk '{print $1}'
)"

if [[ "${FIXTURE_SIZE}" -ne "${EXPECTED_FIXTURE_SIZE}" ]]; then
  echo "ERROR: fixture size does not match the committed oracle." >&2
  exit 1
fi

if [[ "${FIXTURE_SHA256}" != "${EXPECTED_FIXTURE_SHA256}" ]]; then
  echo "ERROR: fixture SHA-256 does not match the committed oracle." >&2
  exit 1
fi

CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"

./scripts/simulator-journal.sh reset >/dev/null

METADATA_COUNT_BEFORE="$(
  db_query "SELECT count(*) FROM simulator_dms_object;"
)"
OBJECT_COUNT_BEFORE="$(count_final_objects)"

HTTP_STATUS="$(
  curl -sS \
    -o "${RESPONSE_FILE}" \
    -w '%{http_code}' \
    -X POST "${BFF_BASE_URL}/api/v1/documents" \
    -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
    -H "X-Correlation-ID: ${CORRELATION_ID}" \
    -F "file=@${FIXTURE_FILE};type=application/pdf" \
    -F "documentType=INCOME_PROOF"
)"

if [[ "${HTTP_STATUS}" != "201" ]]; then
  echo "ERROR: expected HTTP 201, got ${HTTP_STATUS}." >&2
  jq . "${RESPONSE_FILE}" >&2 || true
  exit 1
fi

jq -e \
  --arg correlationId "${CORRELATION_ID}" \
  --argjson sizeBytes "${EXPECTED_FIXTURE_SIZE}" \
  --arg checksum "${EXPECTED_FIXTURE_SHA256}" \
  '
    (. | keys | sort) == ["data", "meta"]
    and (.data | keys | sort) == [
      "checksumSha256",
      "contentType",
      "documentId",
      "documentType",
      "originalFileName",
      "sizeBytes",
      "uploadedAt"
    ]
    and .data.documentId != ""
    and (.data.documentId | length) <= 64
    and .data.documentType == "INCOME_PROOF"
    and .data.originalFileName == "income-proof.pdf"
    and .data.contentType == "application/pdf"
    and .data.sizeBytes == $sizeBytes
    and .data.checksumSha256 == $checksum
    and (.data.uploadedAt | type) == "string"
    and .data.uploadedAt != ""
    and .meta.correlationId == $correlationId
    and (.meta.timestamp | type) == "string"
    and .meta.timestamp != ""
    and (tostring | contains("ownerCustomerNo") | not)
    and (tostring | contains("storageKey") | not)
    and (tostring | contains("storageStatus") | not)
  ' "${RESPONSE_FILE}" >/dev/null

DOCUMENT_ID="$(jq -r '.data.documentId' "${RESPONSE_FILE}")"

if [[ ! "${DOCUMENT_ID}" =~ ^[A-Za-z0-9-]{1,64}$ ]]; then
  echo "ERROR: documentId is not safe for evidence lookup." >&2
  exit 1
fi

JOURNAL_OUTPUT="$(
  ./scripts/simulator-journal.sh list \
    --correlation-id "${CORRELATION_ID}"
)"

DMS_UPLOAD_COUNT="$(
  printf '%s\n' "${JOURNAL_OUTPUT}" \
    | awk '/callName=DMS_UPLOAD / { count++ } END { print count + 0 }'
)"

if [[ "${DMS_UPLOAD_COUNT}" -ne 1 ]]; then
  echo "ERROR: expected exactly one DMS_UPLOAD journal entry." >&2
  exit 1
fi

if ! printf '%s\n' "${JOURNAL_OUTPUT}" \
  | grep -F "callName=DMS_UPLOAD" \
  | grep -F "correlationId=${CORRELATION_ID}" \
  | grep -F "operationId=${DOCUMENT_ID}" \
  | grep -F "resultStatus=SUCCESS" >/dev/null; then
  echo "ERROR: DMS journal does not match the public response." >&2
  exit 1
fi

if printf '%s\n' "${JOURNAL_OUTPUT}" \
  | grep -Eqi 'Bearer[[:space:]]+[A-Za-z0-9._-]+|eyJ[A-Za-z0-9_-]+'; then
  echo "ERROR: journal contains token-like data." >&2
  exit 1
fi

METADATA_ROW="$(
  db_query "
    SELECT
      document_reference,
      owner_customer_no,
      document_type,
      original_file_name,
      content_type,
      size_bytes,
      checksum_sha256,
      storage_key,
      stored_at
    FROM simulator_dms_object
    WHERE document_reference = '${DOCUMENT_ID}';
  "
)"

if [[ -z "${METADATA_ROW}" ]]; then
  echo "ERROR: DMS metadata row not found." >&2
  exit 1
fi

IFS='|' read -r \
  DB_DOCUMENT_ID \
  DB_OWNER \
  DB_DOCUMENT_TYPE \
  DB_FILE_NAME \
  DB_CONTENT_TYPE \
  DB_SIZE \
  DB_CHECKSUM \
  DB_STORAGE_KEY \
  DB_STORED_AT <<<"${METADATA_ROW}"

if [[ "${DB_DOCUMENT_ID}" != "${DOCUMENT_ID}"
      || "${DB_OWNER}" != "CIF000001"
      || "${DB_DOCUMENT_TYPE}" != "INCOME_PROOF"
      || "${DB_FILE_NAME}" != "income-proof.pdf"
      || "${DB_CONTENT_TYPE}" != "application/pdf"
      || "${DB_SIZE}" -ne "${EXPECTED_FIXTURE_SIZE}"
      || "${DB_CHECKSUM}" != "${EXPECTED_FIXTURE_SHA256}"
      || -z "${DB_STORED_AT}" ]]; then
  echo "ERROR: DMS metadata does not match the upload." >&2
  exit 1
fi

EXPECTED_STORAGE_KEY="objects/${DOCUMENT_ID}.bin"

if [[ "${DB_STORAGE_KEY}" != "${EXPECTED_STORAGE_KEY}" ]]; then
  echo "ERROR: DMS storage key is not the generated reference path." >&2
  exit 1
fi

BINARY_PATH="${DMS_STORAGE_ROOT}/${DB_STORAGE_KEY}"

if [[ ! -f "${BINARY_PATH}" ]]; then
  echo "ERROR: final DMS binary not found." >&2
  exit 1
fi

BINARY_SIZE="$(
  wc -c <"${BINARY_PATH}" | tr -d ' '
)"
BINARY_SHA256="$(
  shasum -a 256 "${BINARY_PATH}" | awk '{print $1}'
)"

if [[ "${BINARY_SIZE}" -ne "${EXPECTED_FIXTURE_SIZE}"
      || "${BINARY_SHA256}" != "${EXPECTED_FIXTURE_SHA256}" ]]; then
  echo "ERROR: stored binary does not match response and metadata." >&2
  exit 1
fi

if find "${DMS_STORAGE_ROOT}/tmp" -type f | grep -q .; then
  echo "ERROR: temporary DMS files remain after success." >&2
  exit 1
fi

METADATA_COUNT_AFTER_SUCCESS="$(
  db_query "SELECT count(*) FROM simulator_dms_object;"
)"
OBJECT_COUNT_AFTER_SUCCESS="$(count_final_objects)"

if [[ "${METADATA_COUNT_AFTER_SUCCESS}" -ne $((METADATA_COUNT_BEFORE + 1))
      || "${OBJECT_COUNT_AFTER_SUCCESS}" -ne $((OBJECT_COUNT_BEFORE + 1)) ]]; then
  echo "ERROR: happy upload did not create exactly one DMS object." >&2
  exit 1
fi

NEGATIVE_HTTP_STATUS="$(
  curl -sS \
    -o "${NEGATIVE_RESPONSE_FILE}" \
    -w '%{http_code}' \
    -X POST "${BFF_BASE_URL}/api/v1/documents" \
    -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
    -H "X-Correlation-ID: ${NEGATIVE_CORRELATION_ID}" \
    -F "file=@${FIXTURE_FILE};type=text/plain" \
    -F "documentType=INCOME_PROOF"
)"

if [[ "${NEGATIVE_HTTP_STATUS}" != "415" ]]; then
  echo "ERROR: expected HTTP 415 for unsupported MIME." >&2
  jq . "${NEGATIVE_RESPONSE_FILE}" >&2 || true
  exit 1
fi

jq -e \
  --arg correlationId "${NEGATIVE_CORRELATION_ID}" \
  '
    .error.code == "DOCUMENT_TYPE_NOT_SUPPORTED"
    and .error.retryable == false
    and .meta.correlationId == $correlationId
  ' "${NEGATIVE_RESPONSE_FILE}" >/dev/null

NEGATIVE_JOURNAL="$(
  ./scripts/simulator-journal.sh list \
    --correlation-id "${NEGATIVE_CORRELATION_ID}"
)"

NEGATIVE_DMS_COUNT="$(
  printf '%s\n' "${NEGATIVE_JOURNAL}" \
    | awk '/callName=DMS_UPLOAD / { count++ } END { print count + 0 }'
)"

METADATA_COUNT_AFTER_NEGATIVE="$(
  db_query "SELECT count(*) FROM simulator_dms_object;"
)"
OBJECT_COUNT_AFTER_NEGATIVE="$(count_final_objects)"

if [[ "${NEGATIVE_DMS_COUNT}" -ne 0
      || "${METADATA_COUNT_AFTER_NEGATIVE}" -ne "${METADATA_COUNT_AFTER_SUCCESS}"
      || "${OBJECT_COUNT_AFTER_NEGATIVE}" -ne "${OBJECT_COUNT_AFTER_SUCCESS}" ]]; then
  echo "ERROR: invalid upload created a DMS side effect." >&2
  exit 1
fi

if find "${DMS_STORAGE_ROOT}/tmp" -type f | grep -q .; then
  echo "ERROR: temporary DMS files remain after negative upload." >&2
  exit 1
fi

REQUEST_EVIDENCE="${TEMP_DIR}/upload-request-metadata.txt"
METADATA_EVIDENCE="${TEMP_DIR}/dms-metadata.txt"
BINARY_EVIDENCE="${TEMP_DIR}/dms-binary-verification.txt"
NEGATIVE_SIDE_EFFECT_EVIDENCE="${TEMP_DIR}/invalid-upload-no-side-effect.txt"
JOURNAL_EVIDENCE="${TEMP_DIR}/dms-journal.txt"

cat >"${REQUEST_EVIDENCE}" <<EOF
method=POST
path=/api/v1/documents
correlationId=${CORRELATION_ID}
documentType=INCOME_PROOF
originalFileName=income-proof.pdf
contentType=application/pdf
fixtureSizeBytes=${EXPECTED_FIXTURE_SIZE}
fixtureChecksumSha256=${EXPECTED_FIXTURE_SHA256}
EOF

printf '%s\n' "${JOURNAL_OUTPUT}" >"${JOURNAL_EVIDENCE}"

cat >"${METADATA_EVIDENCE}" <<EOF
documentReference=${DB_DOCUMENT_ID}
documentType=${DB_DOCUMENT_TYPE}
originalFileName=${DB_FILE_NAME}
contentType=${DB_CONTENT_TYPE}
sizeBytes=${DB_SIZE}
checksumSha256=${DB_CHECKSUM}
storageKey=${DB_STORAGE_KEY}
storedAt=${DB_STORED_AT}
EOF

cat >"${BINARY_EVIDENCE}" <<EOF
storageKey=${DB_STORAGE_KEY}
sizeBytes=${BINARY_SIZE}
checksumSha256=${BINARY_SHA256}
temporaryFileCount=0
EOF

cat >"${NEGATIVE_SIDE_EFFECT_EVIDENCE}" <<EOF
correlationId=${NEGATIVE_CORRELATION_ID}
httpStatus=${NEGATIVE_HTTP_STATUS}
dmsUploadJournalCount=${NEGATIVE_DMS_COUNT}
metadataCountBefore=${METADATA_COUNT_AFTER_SUCCESS}
metadataCountAfter=${METADATA_COUNT_AFTER_NEGATIVE}
objectCountBefore=${OBJECT_COUNT_AFTER_SUCCESS}
objectCountAfter=${OBJECT_COUNT_AFTER_NEGATIVE}
temporaryFileCount=0
EOF

write_evidence "upload-request-metadata.txt" "${REQUEST_EVIDENCE}"
write_evidence "upload-response.json" "${RESPONSE_FILE}"
write_evidence "dms-journal.txt" "${JOURNAL_EVIDENCE}"
write_evidence "dms-metadata.txt" "${METADATA_EVIDENCE}"
write_evidence "dms-binary-verification.txt" "${BINARY_EVIDENCE}"
write_evidence "invalid-upload-response.json" "${NEGATIVE_RESPONSE_FILE}"
write_evidence "invalid-upload-no-side-effect.txt" "${NEGATIVE_SIDE_EFFECT_EVIDENCE}"

echo "VS_03_DOCUMENT_UPLOAD_OK correlationId=${CORRELATION_ID} documentId=${DOCUMENT_ID} DMS_UPLOAD=${DMS_UPLOAD_COUNT}"
jq . "${RESPONSE_FILE}"
echo "VS_03_INVALID_UPLOAD_OK correlationId=${NEGATIVE_CORRELATION_ID} DMS_UPLOAD=${NEGATIVE_DMS_COUNT}"
jq . "${NEGATIVE_RESPONSE_FILE}"
