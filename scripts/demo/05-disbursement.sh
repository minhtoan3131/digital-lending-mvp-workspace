#!/usr/bin/env bash
#
# Disbursement: the customer confirms, a background worker collects the fee and then asks Core
# Banking to move the money.
#
# Saga accepts a confirmation only for an approved application with a signed contract and only
# with the exact approved amount. The answer comes at once (202); a worker does the money steps
# later. The demo shows the refused confirmations, a repeated confirmation, the normal path, a fee
# that is declined (Core Banking is never called), and a fee service that is down for a while (the
# worker tries again with the same fee operation ID).
#
# The report shows every BFF response as an expectation written in this script, the actual result,
# and a verdict. It does not show stored data: after every operation the script gives the read-only
# query (scripts/demo/sql.sh) and the expected rows, so the reader can check the Saga database or
# the Simulator, which plays the external systems. The script runs the same queries silently and
# stops on a mismatch.
#
# Needs: local infrastructure and the three applications running
#   bash scripts/local/start-infra.sh && bash scripts/local/start-apps.sh
#
# Usage:
#   bash scripts/demo/05-disbursement.sh [--record FILE] [--no-color] [--cleanup]
#
# Creates three new loan applications, their disbursement transactions and two security audit rows
# in the local database. Changes the Simulator fault switch and sets it back to NONE on exit.
# Keeps that data so the checks in the report can be run again later. Delete it with
# scripts/demo/cleanup.sh, or pass --cleanup to delete it on exit.

set -euo pipefail

# shellcheck source=lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
demo_init "$@"

INCOME_PROOF="${DEMO_ROOT_DIR}/external-systems-simulator/src/test/resources/fixtures/dms/income-proof.pdf"
REQUESTED_AMOUNT=50000000
WRONG_AMOUNT=80000000
FEE_AMOUNT=100000

# Reads the application status the way the customer sees it.
customer_status() {
  api_call GET "/api/v1/loan-applications/$1" --quiet
  json '.data.applicationStatus'
}

amount_body() { jq -cn --argjson amount "$1" '{approvedAmount: $amount}'; }

# Submits a new application without printing the request and waits until it is approved. Sets
# APPLICATION_ID.
#   prepare_application "hồ sơ A"
prepare_application() {
  api_call POST /api/v1/loan-applications --quiet \
    --idempotency-key "$(new_uuid)" --json "${SUBMIT_BODY}"
  [[ "${LAST_STATUS}" == 202 ]] || demo_fail "Không nộp được hồ sơ chuẩn bị (HTTP ${LAST_STATUS})."
  APPLICATION_ID="$(json '.data.loanApplicationId')"
  wait_for "$1" 90 APPROVED customer_status "${APPLICATION_ID}" >/dev/null
  demo_filled "${APPLICATION_ID}" "loanApplicationId của $1"
  expect_rows <<EOF
id|requested_amount|approved_amount
${APPLICATION_ID}|${REQUESTED_AMOUNT}|${REQUESTED_AMOUNT}
EOF
  expect_why <<'EOF'
approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.
EOF
  demo_verify saga "$1 sau khi được duyệt" \
    "SELECT id, requested_amount, approved_amount FROM loan_application
  WHERE id = '${APPLICATION_ID}'"
}

# Signs the contract without printing the request and gives the verification block.
#   sign_contract APPLICATION_ID "hồ sơ B"
sign_contract() {
  api_call POST "/api/v1/loan-applications/$1/contract-signatures" --quiet \
    --json "$(jq -cn --arg otp "${DEMO_OTP}" '{contractVersion: "1.0", otpCode: $otp}')"
  [[ "${LAST_STATUS}" == 200 ]] || demo_fail "Không ký được hợp đồng của $2."
  expect_rows <<EOF
id|contract_signed|contract_version
$1|t|1.0
EOF
  expect_why <<'EOF'
contract_signed t (true): hợp đồng đã ký.
EOF
  demo_verify saga "hợp đồng của $2" \
    "SELECT id, contract_signed, contract_version FROM loan_application WHERE id = '$1'"
}

# Turns on one Simulator fault, says what it does and gives the verification block.
#   enable_fault PROFILE "Thời điểm 6" "what the external system does now"
enable_fault() {
  sim_fault "$1" >/dev/null
  demo_note "Script bật lỗi giả lập $1 trên Simulator. $3"
  expect_rows <<EOF
active_profile|updated_at
$1|<thời điểm script bật lỗi giả lập>
EOF
  expect_why <<EOF
Simulator đọc active_profile mỗi khi nhận một lệnh, nên $1 có hiệu lực ngay.
EOF
  demo_verify simulator "lỗi giả lập đang bật ở $2" \
    "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
}

# Expectation for a refused confirmation. Call before api_call.
#   expect_error CODE "message" "why"
expect_error() {
  expect_response 409 <<EOF
{
  "error": {
    "code": "$1",
    "message": "$2",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
  expect_why <<EOF
$3
EOF
}

# Verification block of a refused confirmation: the audit event, and the state at the time BFF
# answered.
#   verify_refusal "request name" EVENT_TYPE REASON SIGNED "why"
verify_refusal() {
  local request_id answered_at
  request_id="${LAST_CORRELATION_ID}"
  answered_at="$(json '.meta.timestamp')"
  demo_filled "${request_id}" "meta.correlationId trong response của $1"
  demo_filled "${answered_at}" "meta.timestamp trong response của $1"
  expect_rows <<EOF
event_type|action|reason_code|signed_by_then|tickets_by_then
$2|CONFIRM_DISBURSEMENT|$3|$4|0
EOF
  expect_why <<EOF
$5
tickets_by_then 0: tính đến lúc BFF trả lời, Saga không tạo giao dịch giải ngân nào cho hồ sơ.
EOF
  demo_verify saga "audit và hồ sơ sau $1" \
    "SELECT e.event_type, e.action, e.reason_code,
    COALESCE(a.contract_signed_at <= '${answered_at}', false) AS signed_by_then,
    (SELECT count(*) FROM disbursement_transaction d
      WHERE d.loan_application_id = a.id AND d.created_at <= '${answered_at}') AS tickets_by_then
  FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id
  WHERE e.correlation_id = '${request_id}'"
}

# Expectation for an accepted confirmation. Call before api_call.
#   expect_accepted APPLICATION_ID DISBURSEMENT_ID ACCEPTED_AT REPLAYED "why"
expect_accepted() {
  expect_response 202 <<EOF
{
  "data": {
    "loanApplicationId": "$1",
    "disbursementTransactionId": "$2",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "$3"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": $4
  }
}
EOF
  expect_why <<EOF
$5
EOF
}

# Sends the confirmation with the right amount and gives the verification block of the ticket that
# Saga created. Sets CONFIRM_KEY, DISBURSEMENT_ID, ACCEPTED_AT, FEE_OPERATION_ID and
# DISBURSEMENT_CORRELATION_ID.
#   confirm_disbursement APPLICATION_ID "Thời điểm 3"
confirm_disbursement() {
  expect_accepted "$1" "<UUID do Saga tạo cho giao dịch giải ngân>" \
    "<thời điểm Saga nhận yêu cầu>" false \
    "202 Accepted: Saga đã nhận yêu cầu. Thu phí và chuyển tiền chạy ở nền, nên BFF trả lời ngay.
applicationStatus DISBURSING: hồ sơ đang giải ngân."
  CONFIRM_KEY="$(new_uuid)"
  api_call POST "/api/v1/loan-applications/$1/disbursements" \
    --idempotency-key "${CONFIRM_KEY}" --json "$(amount_body "${REQUESTED_AMOUNT}")"
  DISBURSEMENT_ID="$(json '.data.disbursementTransactionId')"
  ACCEPTED_AT="$(json '.data.acceptedAt')"
  DISBURSEMENT_CORRELATION_ID="$(json '.meta.correlationId')"
  demo_filled "${DISBURSEMENT_ID}" "disbursementTransactionId trong response BFF trả về ở $2"
  demo_filled "${DISBURSEMENT_CORRELATION_ID}" "meta.correlationId trong response BFF trả về ở $2"
  expect_rows <<EOF
id|loan_application_id|correlation_id|fee_operation_id
${DISBURSEMENT_ID}|$1|${DISBURSEMENT_CORRELATION_ID}|<UUID mã thao tác thu phí>
EOF
  expect_why <<'EOF'
Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.
fee_operation_id: mã thao tác thu phí, Saga tạo sẵn cùng giao dịch.
EOF
  demo_verify saga "giao dịch giải ngân vừa tạo ở $2" \
    "SELECT id, loan_application_id, correlation_id, fee_operation_id
  FROM disbursement_transaction WHERE id = '${DISBURSEMENT_ID}'"
  FEE_OPERATION_ID="$(verify_field 1 4)"
  demo_filled "${FEE_OPERATION_ID}" "fee_operation_id của giao dịch trong Saga ở $2"
}

# Reads the application through BFF and checks the status Saga stores.
#   read_application APPLICATION_ID STATUS "Thời điểm 5" "why"
read_application() {
  expect_response 200 <<EOF
{
  "data": {
    "loanApplicationId": "$1",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": ${REQUESTED_AMOUNT},
    "approvedAmount": ${REQUESTED_AMOUNT},
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "$2",
    "contractSigned": true,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": "${DISBURSEMENT_ID}"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
  expect_why <<EOF
$4
EOF
  api_call GET "/api/v1/loan-applications/$1"
  expect_rows <<EOF
id|application_status|updated_at
$1|$2|<thời điểm cập nhật hồ sơ>
EOF
  expect_why <<EOF
application_status $2: Saga lưu đúng trạng thái mà BFF vừa trả về.
EOF
  demo_verify saga "trạng thái hồ sơ trong Saga ở $3" \
    "SELECT id, application_status, updated_at FROM loan_application WHERE id = '$1'"
}

# Verification block: the calls the worker sent for this disbursement. Call expect_rows and
# expect_why first.
#   verify_calls "Thời điểm 5" ["SQL tail"]
verify_calls() {
  demo_verify simulator "các lệnh Simulator nhận được khi giải ngân ở $1" \
    "SELECT call_name, operation_id, result_status, recorded_at
  FROM simulator_call_journal WHERE correlation_id = '${DISBURSEMENT_CORRELATION_ID}'
  ORDER BY recorded_at ${2:-}"
}

# Verification block: what the fee service stored for this fee operation.
#   verify_fee OUTCOME "Thời điểm 5" "why"   (sets FEE_TRANSACTION_REF, empty when declined)
verify_fee() {
  local reference="<mã giao dịch phí do dịch vụ phí cấp>"
  [[ "$1" == COLLECTED ]] || reference=""
  expect_rows <<EOF
fee_operation_id|outcome|transaction_reference|fee_amount|currency
${FEE_OPERATION_ID}|$1|${reference}|${FEE_AMOUNT}|VND
EOF
  expect_why <<EOF
$3
EOF
  demo_verify simulator "kết quả thu phí phía dịch vụ phí ở $2" \
    "SELECT fee_operation_id, outcome, transaction_reference, fee_amount, currency
  FROM simulator_fee_operation WHERE application_reference = '${APPLICATION_ID}'"
  FEE_TRANSACTION_REF="$(verify_field 1 3)"
}

# Verification blocks of a finished transfer: the Saga ticket and the Core Banking record.
#   verify_completed ATTEMPTS "Thời điểm 5" "why attempts"
verify_completed() {
  demo_filled "${FEE_TRANSACTION_REF}" "transaction_reference phía dịch vụ phí ở $2"
  expect_rows <<EOF
execution_status|attempt_count|fee_transaction_ref|core_trace_no|core_reference_no|failure_reason
COMPLETED|$1|${FEE_TRANSACTION_REF}|<UUID mã tham chiếu Saga gửi Core Banking>|<mã giao dịch Core Banking cấp>|
EOF
  expect_why <<EOF
execution_status COMPLETED: Saga ghi hoàn tất sau khi Core Banking đã chuyển tiền.
attempt_count $1: $3
fee_transaction_ref khớp mã giao dịch của dịch vụ phí.
failure_reason trống: không có lỗi cuối cùng.
EOF
  demo_verify saga "giao dịch giải ngân đã hoàn tất ở $2" \
    "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no,
    failure_reason
  FROM disbursement_transaction WHERE id = '${DISBURSEMENT_ID}'"
  local core_trace_no core_reference_no
  core_trace_no="$(verify_field 1 4)"
  core_reference_no="$(verify_field 1 5)"
  demo_filled "${core_trace_no}" "core_trace_no của giao dịch trong Saga ở $2"
  demo_filled "${core_reference_no}" "core_reference_no của giao dịch trong Saga ở $2"
  expect_rows <<EOF
client_transaction_ref|host_transaction_id|transaction_status|transaction_amount
${core_trace_no}|${core_reference_no}|BOOKED|${REQUESTED_AMOUNT}
EOF
  expect_why <<'EOF'
Core Banking có đúng một giao dịch mang mã tham chiếu Saga đã gửi.
transaction_status BOOKED: tiền đã chuyển, đúng số tiền được duyệt. Phí không bị trừ vào số tiền chuyển.
EOF
  demo_verify simulator "giao dịch phía Core Banking ở $2" \
    "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount
  FROM simulator_core_transaction WHERE client_transaction_ref = '${core_trace_no}'"
}

demo_title "Demo giải ngân khoản vay: kiểm tra điều kiện, thu phí trước, chuyển tiền sau"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Khách hàng có hồ sơ vay 50.000.000 VND đã được duyệt và yêu cầu giải ngân.
Saga nhận yêu cầu rồi để worker chạy nền thu phí giải ngân 100.000 VND qua dịch vụ phí, sau đó yêu cầu Core Banking chuyển tiền.
Ứng dụng có thể gửi sai dữ liệu hoặc gửi lại yêu cầu.
Dịch vụ phí có thể từ chối thu phí, hoặc tạm thời không hoạt động.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Giải ngân khi hợp đồng chưa ký, hoặc chuyển đúng số tiền ứng dụng gửi lên.
  Có thể cho vay khi chưa có hợp đồng, hoặc chuyển nhiều hơn số được duyệt.
Gửi lại yêu cầu tạo ra giao dịch giải ngân thứ hai.
  Khách hàng nhận tiền hai lần.
Chuyển tiền trước hoặc song song với việc thu phí.
  Phí không thu được thì tiền đã chuyển.
Coi dịch vụ phí tạm lỗi là thất bại, hoặc thử lại bằng mã thao tác mới.
  Khách hàng bị từ chối oan, hoặc bị thu phí hai lần.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
Chưa ký hợp đồng hoặc sai số tiền: 409, không tạo giao dịch giải ngân, ghi audit bảo mật.
Gửi lại đúng yêu cầu: trả giao dịch đã tạo, không tạo giao dịch thứ hai.
Bình thường: thu phí trước, chuyển tiền sau, mỗi việc một lần; hồ sơ DISBURSED.
Phí bị từ chối: hồ sơ DISBURSEMENT_FAILED, Core Banking không bị gọi.
Dịch vụ phí tạm lỗi: không đánh dấu thất bại; thử lại bằng cùng mã thao tác phí, chỉ thu phí một lần rồi mới chuyển tiền.
EOF
demo_see_also "Tài liệu highlight Idempotency" docs/highlights/idempotency.md
demo_see_also "Tài liệu highlight Bảo mật và audit" docs/highlights/security-audit.md
demo_see_also "Tài liệu highlight Kiểm thử bằng lỗi có chủ đích" docs/highlights/fault-injection.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Chuẩn bị ba hồ sơ được duyệt: hồ sơ A chưa ký hợp đồng, hồ sơ B và C đã ký.
Thời điểm 1 và 2: xác nhận giải ngân hồ sơ A khi chưa ký, rồi khi đã ký nhưng gửi sai số tiền.
Thời điểm 3 và 4: xác nhận đúng số tiền, rồi gửi lại đúng request đó.
Thời điểm 5: chờ worker giải ngân hồ sơ A.
Thời điểm 6: bật lỗi giả lập FEE_DECLINED và giải ngân hồ sơ B.
Thời điểm 7 và 8: bật lỗi giả lập FEE_UNAVAILABLE và giải ngân hồ sơ C, rồi cho dịch vụ phí hoạt động lại.
Sau mỗi thao tác, đọc database của Saga hoặc của Simulator.
EOF

require_apps
sim_fault NONE >/dev/null
login_customer

# ---------------------------------------------------------------------------
demo_section "Báo cáo kết quả và tiến trình demo"
demo_step --plain "Chuẩn bị"
demo_note "Script đọc tài khoản nhận tiền từ dashboard, upload một chứng từ thu nhập, nộp ba hồ sơ \
và ký hợp đồng cho hồ sơ B và C (không in request)."
api_call GET /api/v1/dashboard --quiet
SETTLEMENT_ACCOUNT="$(json '.data.account.accountId')"
[[ -n "${SETTLEMENT_ACCOUNT}" ]] || demo_fail "Không đọc được tài khoản nhận tiền từ dashboard."
api_call POST /api/v1/documents --quiet \
  --form "file=@${INCOME_PROOF};type=application/pdf" \
  --form "documentType=INCOME_PROOF"
DOCUMENT_ID="$(json '.data.documentId')"
[[ -n "${DOCUMENT_ID}" ]] || demo_fail "Không upload được chứng từ thu nhập."
demo_filled "${DOCUMENT_ID}" "documentId trong response upload chứng từ ở phần Chuẩn bị"
expect_rows <<EOF
document_reference|document_type|original_file_name|size_bytes|stored_at
${DOCUMENT_ID}|INCOME_PROOF|income-proof.pdf|$(wc -c <"${INCOME_PROOF}" | tr -d ' ')|<thời điểm lưu chứng từ>
EOF
expect_why <<'EOF'
Simulator đóng vai hệ thống lưu tài liệu (DMS) và đã nhận đúng file script upload.
EOF
demo_verify simulator "chứng từ đã upload ở phần Chuẩn bị" \
  "SELECT document_reference, document_type, original_file_name, size_bytes, stored_at
  FROM simulator_dms_object WHERE document_reference = '${DOCUMENT_ID}'"
SUBMIT_BODY="$(jq -cn \
  --argjson amount "${REQUESTED_AMOUNT}" \
  --arg account "${SETTLEMENT_ACCOUNT}" \
  --arg document "${DOCUMENT_ID}" \
  '{productCode: "CONSUMER_CASH_LOAN_V1", requestedAmount: $amount, termMonths: 24,
    loanPurpose: "Sửa nhà", settlementAccountId: $account,
    documents: [{documentId: $document, documentType: "INCOME_PROOF"}]}')"

prepare_application "hồ sơ A"
APPLICATION_A="${APPLICATION_ID}"
prepare_application "hồ sơ B"
APPLICATION_B="${APPLICATION_ID}"
prepare_application "hồ sơ C"
APPLICATION_C="${APPLICATION_ID}"
sign_contract "${APPLICATION_B}" "hồ sơ B"
sign_contract "${APPLICATION_C}" "hồ sơ C"
PATH_A="/api/v1/loan-applications/${APPLICATION_A}/disbursements"

# ---------------------------------------------------------------------------
demo_step "Xác nhận giải ngân khi chưa ký hợp đồng"
demo_note "Script gửi yêu cầu giải ngân hồ sơ A, đúng số tiền được duyệt."
expect_error APPLICATION_STATE_CONFLICT \
  "The application is not in a valid state for this operation." \
  "409: hồ sơ chưa đủ điều kiện giải ngân vì hợp đồng chưa ký."
api_call POST "${PATH_A}" --idempotency-key "$(new_uuid)" \
  --json "$(amount_body "${REQUESTED_AMOUNT}")"
verify_refusal "request giải ngân khi chưa ký" APPLICATION_STATE_GUARD_REJECTED \
  CONTRACT_NOT_SIGNED f \
  "Saga ghi audit với lý do CONTRACT_NOT_SIGNED.
signed_by_then f: lúc đó hợp đồng chưa ký."

# ---------------------------------------------------------------------------
demo_step "Xác nhận sai số tiền được duyệt"
demo_note "Script ký hợp đồng hồ sơ A (không in request), rồi gửi yêu cầu giải ngân 80.000.000 VND \
thay vì 50.000.000 VND."
sign_contract "${APPLICATION_A}" "hồ sơ A"
expect_error DISBURSEMENT_CONFIRMATION_INVALID "The disbursement confirmation is not valid." \
  "409: số tiền gửi lên không khớp số tiền được duyệt lưu trong Saga. Saga không dùng số tiền của ứng dụng để chuyển."
api_call POST "${PATH_A}" --idempotency-key "$(new_uuid)" \
  --json "$(amount_body "${WRONG_AMOUNT}")"
verify_refusal "request giải ngân sai số tiền" APPROVED_AMOUNT_TAMPERING \
  APPROVED_AMOUNT_MISMATCH t \
  "Saga ghi audit APPROVED_AMOUNT_TAMPERING: gửi sai số tiền bị coi là dữ liệu bị sửa."

# ---------------------------------------------------------------------------
demo_step "Xác nhận đúng số tiền"
confirm_disbursement "${APPLICATION_A}" "Thời điểm 3"
KEY_A="${CONFIRM_KEY}"
ACCEPTED_A="${ACCEPTED_AT}"

# ---------------------------------------------------------------------------
demo_step "Gửi lại đúng request giải ngân"
demo_note "Ứng dụng không nhận được response nên gửi lại, cùng X-Idempotency-Key và cùng nội dung."
demo_filled "${ACCEPTED_A}" "acceptedAt trong response ở Thời điểm 3"
demo_filled "${KEY_A}" "X-Idempotency-Key script gửi ở Thời điểm 3"
expect_accepted "${APPLICATION_A}" "${DISBURSEMENT_ID}" "${ACCEPTED_A}" true \
  "Cùng disbursementTransactionId và acceptedAt: Saga trả lại câu trả lời đã lưu.
idempotencyReplayed true: đây là kết quả của lần gửi trước."
api_call POST "${PATH_A}" --idempotency-key "${KEY_A}" \
  --json "$(amount_body "${REQUESTED_AMOUNT}")"
expect_rows <<'EOF'
tickets|key_records
1|1
EOF
expect_why <<'EOF'
tickets 1: hồ sơ A chỉ có một giao dịch giải ngân.
key_records 1: key này chỉ được lưu một lần.
EOF
demo_verify saga "số giao dịch sau khi gửi lại request" \
  "SELECT
    (SELECT count(*) FROM disbursement_transaction
      WHERE loan_application_id = '${APPLICATION_A}') AS tickets,
    (SELECT count(*) FROM idempotency_record
      WHERE operation_type = 'CONFIRM_DISBURSEMENT' AND idempotency_key = '${KEY_A}') AS key_records"

# ---------------------------------------------------------------------------
demo_step "Worker thu phí rồi chuyển tiền"
demo_note "Script chờ worker giải ngân xong hồ sơ A rồi đọc hồ sơ qua BFF."
APPLICATION_ID="${APPLICATION_A}"
wait_for "trạng thái hồ sơ mà khách hàng thấy" 90 DISBURSED \
  customer_status "${APPLICATION_A}" >/dev/null
read_application "${APPLICATION_A}" DISBURSED "Thời điểm 5" \
  "applicationStatus DISBURSED: tiền đã được chuyển."
expect_rows <<EOF
call_name|operation_id|result_status|recorded_at
FEE_COLLECT|${FEE_OPERATION_ID}|SUCCESS|<thời điểm thu phí>
CORE_POST|<UUID mã tham chiếu lệnh chuyển tiền>|SUCCESS|<thời điểm nhận lệnh chuyển tiền>
EOF
expect_why <<'EOF'
Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. Saga không ghi vào bảng này.
Thu phí trước, chuyển tiền sau, mỗi việc một lần.
EOF
verify_calls "Thời điểm 5"
verify_fee COLLECTED "Thời điểm 5" "Dịch vụ phí đã thu đúng 100.000 VND, một lần."
verify_completed 2 "Thời điểm 5" "một lượt worker thu phí, một lượt chuyển tiền."

# ---------------------------------------------------------------------------
demo_step "Dịch vụ phí từ chối thu phí"
enable_fault FEE_DECLINED "Thời điểm 6" \
  "Lúc này dịch vụ phí trả lời rõ ràng là không thu được phí."
demo_note "Script gửi yêu cầu giải ngân hồ sơ B."
APPLICATION_ID="${APPLICATION_B}"
confirm_disbursement "${APPLICATION_B}" "Thời điểm 6"
demo_note "Script chờ worker xử lý rồi đọc hồ sơ qua BFF."
wait_for "trạng thái hồ sơ mà khách hàng thấy" 90 DISBURSEMENT_FAILED \
  customer_status "${APPLICATION_B}" >/dev/null
read_application "${APPLICATION_B}" DISBURSEMENT_FAILED "Thời điểm 6" \
  "applicationStatus DISBURSEMENT_FAILED: kết quả thu phí là chắc chắn, nên Saga dừng giao dịch."
sim_fault NONE >/dev/null
expect_rows <<EOF
call_name|operation_id|result_status|recorded_at
FEE_COLLECT|${FEE_OPERATION_ID}|BUSINESS_REJECTED|<thời điểm thu phí>
EOF
expect_why <<'EOF'
Chỉ có một dòng FEE_COLLECT và không có CORE_POST: phí chưa thu được thì Core Banking không bị gọi.
EOF
verify_calls "Thời điểm 6"
verify_fee DECLINED "Thời điểm 6" \
  "outcome DECLINED, transaction_reference trống: không có tiền phí nào được thu."
expect_rows <<'EOF'
execution_status|attempt_count|fee_transaction_ref|core_trace_no|core_reference_no|failure_reason
FAILED|1||||FEE_COLLECTION_DEFINITIVE_FAILURE
EOF
expect_why <<'EOF'
execution_status FAILED, failure_reason FEE_COLLECTION_DEFINITIVE_FAILURE: giao dịch dừng vì phí bị từ chối.
core_trace_no trống: Saga chưa từng chuẩn bị lệnh chuyển tiền.
EOF
demo_verify saga "giao dịch giải ngân thất bại ở Thời điểm 6" \
  "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no,
    failure_reason
  FROM disbursement_transaction WHERE id = '${DISBURSEMENT_ID}'"

# ---------------------------------------------------------------------------
demo_step "Dịch vụ phí tạm thời không hoạt động"
enable_fault FEE_UNAVAILABLE "Thời điểm 7" "Lúc này dịch vụ phí báo lỗi kỹ thuật tạm thời."
demo_note "Script gửi yêu cầu giải ngân hồ sơ C."
APPLICATION_ID="${APPLICATION_C}"
confirm_disbursement "${APPLICATION_C}" "Thời điểm 7"
demo_note "Script chờ worker gọi dịch vụ phí lần đầu."
wait_for "số lần dịch vụ phí bị gọi" 30 1 \
  sim_call_count "${DISBURSEMENT_CORRELATION_ID}" FEE_COLLECT >/dev/null
expect_rows <<'EOF'
execution_status|fee_transaction_ref|core_trace_no|failure_reason
INIT|||
EOF
expect_why <<'EOF'
execution_status INIT, failure_reason trống: lỗi tạm thời không phải kết quả chắc chắn, nên Saga không đánh dấu thất bại.
Saga sẽ thử lại sau khi hết thời gian giữ việc (lease, 15 giây ở môi trường local).
EOF
demo_verify saga "giao dịch giải ngân trong lúc dịch vụ phí lỗi" \
  "SELECT execution_status, fee_transaction_ref, core_trace_no, failure_reason
  FROM disbursement_transaction WHERE id = '${DISBURSEMENT_ID}'"
read_application "${APPLICATION_C}" DISBURSING "Thời điểm 7" \
  "applicationStatus DISBURSING: khách hàng thấy hồ sơ vẫn đang giải ngân."
expect_rows <<EOF
call_name|operation_id|result_status|recorded_at
FEE_COLLECT|${FEE_OPERATION_ID}|UNAVAILABLE|<thời điểm thu phí lần đầu>
EOF
expect_why <<'EOF'
Câu truy vấn chỉ lấy lệnh đầu tiên: dịch vụ phí nhận lệnh nhưng báo UNAVAILABLE.
EOF
verify_calls "Thời điểm 7" "LIMIT 1"

# ---------------------------------------------------------------------------
demo_step "Dịch vụ phí hoạt động lại: worker tự thử lại"
sim_fault NONE >/dev/null
demo_note "Dịch vụ phí hoạt động bình thường. Script không gửi thêm request nào, chỉ chờ worker thử \
lại."
wait_for "trạng thái hồ sơ mà khách hàng thấy" 60 DISBURSED \
  customer_status "${APPLICATION_C}" >/dev/null
read_application "${APPLICATION_C}" DISBURSED "Thời điểm 8" \
  "applicationStatus DISBURSED: giải ngân hoàn tất mà khách hàng không phải làm lại."
expect_rows <<EOF
call_name|operation_id|result_status|recorded_at
FEE_COLLECT|${FEE_OPERATION_ID}|UNAVAILABLE|<thời điểm thu phí lần đầu>
FEE_COLLECT|${FEE_OPERATION_ID}|SUCCESS|<thời điểm thu phí lần hai>
CORE_POST|<UUID mã tham chiếu lệnh chuyển tiền>|SUCCESS|<thời điểm nhận lệnh chuyển tiền>
EOF
expect_why <<'EOF'
Hai lệnh FEE_COLLECT cùng operation_id: lần thử lại dùng đúng mã thao tác phí cũ, nên dịch vụ phí nhận ra đây là cùng một lần thu.
recorded_at của hai lệnh cách nhau khoảng 15 giây, bằng thời gian lease.
CORE_POST chỉ xuất hiện sau khi thu phí thành công.
EOF
verify_calls "Thời điểm 8"
verify_fee COLLECTED "Thời điểm 8" "Chỉ có một kết quả thu phí cho hồ sơ C: phí được thu một lần."
verify_completed 3 "Thời điểm 8" \
  "một lượt thu phí lỗi, một lượt thu phí thành công, một lượt chuyển tiền."

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Saga; Simulator|thu phí, Core Banking
== Chuẩn bị
note Script,Saga: Ba hồ sơ 50.000.000 VND được duyệt; hồ sơ B và C đã ký hợp đồng
== Thời điểm 1 · Xác nhận giải ngân khi chưa ký hợp đồng
Script -> BFF: Giải ngân hồ sơ A
BFF -> Saga: Chuyển yêu cầu giải ngân
note Saga: Ghi audit CONTRACT_NOT_SIGNED
Saga --> BFF: Sai trạng thái
BFF --> Script: 409
== Thời điểm 2 · Xác nhận sai số tiền được duyệt
note Script,Saga: Ký hợp đồng hồ sơ A
Script -> BFF: Giải ngân 80.000.000 VND
BFF -> Saga: Chuyển yêu cầu giải ngân
note Saga: Ghi audit APPROVED_AMOUNT_TAMPERING
Saga --> BFF: Xác nhận không hợp lệ
BFF --> Script: 409
== Thời điểm 3 · Xác nhận đúng số tiền
Script -> BFF: Giải ngân 50.000.000 VND
BFF -> Saga: Chuyển yêu cầu giải ngân
Saga --> BFF: Đã nhận yêu cầu
BFF --> Script: 202, DISBURSING
== Thời điểm 4 · Gửi lại đúng request giải ngân
Script -> BFF: Gửi lại, cùng key
BFF -> Saga: Chuyển yêu cầu giải ngân
Saga --> BFF: Kết quả đã lưu
BFF --> Script: 202, idempotencyReplayed true
== Thời điểm 5 · Worker thu phí rồi chuyển tiền
Saga -> Simulator: Thu phí 100.000 VND
Simulator --> Saga: Thu phí thành công
Saga -> Simulator: Lệnh chuyển tiền
Simulator --> Saga: Đã chuyển
Script -> BFF: Đọc hồ sơ A
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSED
BFF --> Script: 200, DISBURSED
== Thời điểm 6 · Dịch vụ phí từ chối thu phí
Script -> Simulator: Bật lỗi giả lập FEE_DECLINED
Script -> BFF: Giải ngân hồ sơ B
BFF -> Saga: Chuyển yêu cầu giải ngân
Saga --> BFF: Đã nhận yêu cầu
BFF --> Script: 202, DISBURSING
Saga -> Simulator: Thu phí
Simulator --> Saga: Từ chối
note Saga: Ghi FAILED, không gọi Core Banking
Script -> BFF: Đọc hồ sơ B
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSEMENT_FAILED
BFF --> Script: 200, DISBURSEMENT_FAILED
== Thời điểm 7 · Dịch vụ phí tạm thời không hoạt động
Script -> Simulator: Bật lỗi giả lập FEE_UNAVAILABLE
Script -> BFF: Giải ngân hồ sơ C
BFF -> Saga: Chuyển yêu cầu giải ngân
Saga --> BFF: Đã nhận yêu cầu
BFF --> Script: 202, DISBURSING
Saga -> Simulator: Thu phí
Simulator --> Saga: Không hoạt động
note Saga: Giữ INIT, chờ hết lease
Script -> BFF: Đọc hồ sơ C
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSING
BFF --> Script: 200, DISBURSING
== Thời điểm 8 · Dịch vụ phí hoạt động lại: worker tự thử lại
Saga -> Simulator: Thu phí, cùng fee_operation_id
Simulator --> Saga: Thu phí thành công
Saga -> Simulator: Lệnh chuyển tiền
Simulator --> Saga: Đã chuyển
Script -> BFF: Đọc hồ sơ C
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSED
BFF --> Script: 200, DISBURSED
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
Chưa ký hợp đồng hoặc sai số tiền: 409, không tạo giao dịch giải ngân, ghi audit bảo mật.
  Bằng chứng: response và xác minh ở Thời điểm 1 và 2.
Gửi lại đúng yêu cầu: trả giao dịch đã tạo, không tạo giao dịch thứ hai.
  Bằng chứng: response và xác minh số giao dịch ở Thời điểm 4.
Bình thường: thu phí trước, chuyển tiền sau, mỗi việc một lần; hồ sơ DISBURSED.
  Bằng chứng: response và các xác minh ở Thời điểm 5.
Phí bị từ chối: hồ sơ DISBURSEMENT_FAILED, Core Banking không bị gọi.
  Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 6.
Dịch vụ phí tạm lỗi: không đánh dấu thất bại; thử lại bằng cùng mã thao tác phí, chỉ thu phí một lần rồi mới chuyển tiền.
  Bằng chứng: xác minh ở Thời điểm 7 và 8.
EOF
demo_note "Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên \
đều Đạt."

demo_done
