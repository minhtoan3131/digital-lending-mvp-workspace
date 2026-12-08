#!/usr/bin/env bash
#
# Contract signing security: only the owner signs, only with a valid OTP, and only once.
#
# The demo prepares one approved and one rejected application for the main test customer. Then it
# shows: another customer gets the same 404 as for an ID that does not exist, a wrong OTP changes
# nothing, the right OTP signs the contract, sending the same request again returns the first
# result, and signing a different contract version or a rejected application is refused. Every
# refused attempt that touches someone else's data or breaks a state rule is written to the Saga
# security audit table.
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
#   bash scripts/demo/04-contract-signing-security.sh [--record FILE] [--no-color] [--cleanup]
#
# Creates two new loan applications and a few security audit rows in the local database. Changes
# the Simulator fault switch and sets it back to NONE on exit.
# Keeps that data so the checks in the report can be run again later. Delete it with
# scripts/demo/cleanup.sh, or pass --cleanup to delete it on exit.

set -euo pipefail

# shellcheck source=lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
demo_init "$@"

INCOME_PROOF="${DEMO_ROOT_DIR}/external-systems-simulator/src/test/resources/fixtures/dms/income-proof.pdf"
OWNER_USERNAME="${CUSTOMER_TEST_USERNAME:-customer-user-001}"
OTHER_USERNAME="${CUSTOMER_B_TEST_USERNAME:-customer-user-002}"
OTHER_PASSWORD="${CUSTOMER_B_TEST_PASSWORD:-local_customer_b_password}"
WRONG_OTP=000000
[[ "${WRONG_OTP}" != "${DEMO_OTP}" ]] || WRONG_OTP=111111
REQUESTED_AMOUNT=50000000

# Reads the application status the way the customer sees it.
customer_status() {
  api_call GET "/api/v1/loan-applications/$1" --quiet
  json '.data.applicationStatus'
}

sign_body() {
  jq -cn --arg version "$1" --arg otp "$2" '{contractVersion: $version, otpCode: $otp}'
}

# Submits a new application without printing the request, waits for underwriting and gives the
# verification block. Sets APPLICATION_ID.
#   prepare_application STATUS "name of the application"
prepare_application() {
  api_call POST /api/v1/loan-applications --quiet \
    --idempotency-key "$(new_uuid)" --json "${SUBMIT_BODY}"
  [[ "${LAST_STATUS}" == 202 ]] || demo_fail "Không nộp được hồ sơ chuẩn bị (HTTP ${LAST_STATUS})."
  APPLICATION_ID="$(json '.data.loanApplicationId')"
  wait_for "$2" 90 "$1" customer_status "${APPLICATION_ID}" >/dev/null
  demo_filled "${APPLICATION_ID}" "loanApplicationId của $2"
  expect_rows <<EOF
id|customer_subject|requested_amount|application_status
${APPLICATION_ID}|${OWNER_SUBJECT}|${REQUESTED_AMOUNT}|$1
EOF
  expect_why <<EOF
customer_subject: hồ sơ thuộc về khách hàng chính ${OWNER_USERNAME}.
application_status $1: đúng trạng thái demo cần.
EOF
  demo_verify saga "$2 ở phần Chuẩn bị" \
    "SELECT id, customer_subject, requested_amount, application_status
  FROM loan_application WHERE id = '${APPLICATION_ID}'"
}

# Expectation for a refused request. Call before api_call.
#   expect_error STATUS CODE "message" "why"
expect_error() {
  expect_response "$1" <<EOF
{
  "error": {
    "code": "$2",
    "message": "$3",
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
$4
EOF
}

expect_not_found() {
  expect_error 404 RESOURCE_NOT_FOUND "The requested resource was not found." "$1"
}

expect_state_conflict() {
  expect_error 409 APPLICATION_STATE_CONFLICT \
    "The application is not in a valid state for this operation." "$1"
}

# Expectation for a successful signature. SIGNED_AT is a value or a placeholder.
#   expect_signed SIGNED_AT "why"
expect_signed() {
  expect_response 200 <<EOF
{
  "data": {
    "loanApplicationId": "${APPROVED_ID}",
    "contractVersion": "1.0",
    "contractSigned": true,
    "contractSignedAt": "$1"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
  expect_why <<EOF
$2
EOF
}

# Registers the correlation ID of the last request, which the audit queries use.
#   remember_request "request name"
remember_request() {
  REQUEST_ID="${LAST_CORRELATION_ID}"
  demo_filled "${REQUEST_ID}" "meta.correlationId trong response của $1"
}

# Same, plus the time BFF answered, to check the contract as it was at that moment.
remember_refusal() {
  remember_request "$1"
  ANSWERED_AT="$(json '.meta.timestamp')"
  demo_filled "${ANSWERED_AT}" "meta.timestamp trong response của $1"
}

# Verification block: a request for an ID that does not exist leaves no audit event.
#   verify_no_audit "request name"
verify_no_audit() {
  remember_request "$1"
  expect_rows <<'EOF'
audit_events
0
EOF
  expect_why <<'EOF'
Không có hồ sơ nào mang ID này, nên không có dữ liệu của ai bị truy cập và Saga không ghi audit.
EOF
  demo_verify saga "audit của $1" \
    "SELECT count(*) AS audit_events FROM security_audit_event
  WHERE correlation_id = '${REQUEST_ID}'"
}

demo_title "Demo ký hợp đồng an toàn: đúng chủ hồ sơ, đúng trạng thái, đúng OTP"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Khách hàng có một hồ sơ vay đã được duyệt và ký hợp đồng bằng mã OTP.
Khách hàng này còn có một hồ sơ bị từ chối.
Một khách hàng khác biết ID của hồ sơ được duyệt và thử đọc, thử ký.
Ứng dụng di động có thể gửi lại request ký khi không nhận được response.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Chỉ kiểm tra đăng nhập, không kiểm tra hồ sơ thuộc về ai.
  Khách hàng khác đọc hoặc ký được hồ sơ chỉ nhờ biết ID.
Trả lỗi "không có quyền" cho hồ sơ của người khác.
  Người ngoài biết được ID nào là thật.
Ký lại làm đổi thời điểm ký hoặc phiên bản hợp đồng.
  Mất bằng chứng về lần ký đầu tiên.
Không ghi lại các lần truy cập trái phép.
  Đội vận hành không có dữ liệu để điều tra.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
Khách hàng khác nhận 404 giống hệt như với ID không tồn tại, khi đọc và khi ký.
OTP sai: 422, hợp đồng không được ký.
OTP đúng: hợp đồng được ký.
Gửi lại đúng request ký: trả kết quả của lần ký đầu, không ghi gì thêm.
Ký phiên bản khác hoặc ký hồ sơ không ở trạng thái APPROVED: 409, dữ liệu không đổi.
Truy cập hồ sơ của người khác và vi phạm trạng thái được ghi vào bảng audit bảo mật.
EOF
demo_see_also "Tài liệu highlight Bảo mật và audit" docs/highlights/security-audit.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Chuẩn bị một hồ sơ được duyệt và một hồ sơ bị từ chối của khách hàng chính.
Thời điểm 1: khách hàng khác đọc và ký hồ sơ được duyệt, so với một ID không tồn tại.
Thời điểm 2: chủ hồ sơ gửi OTP sai.
Thời điểm 3: chủ hồ sơ gửi OTP đúng.
Thời điểm 4: gửi lại đúng request ký.
Thời điểm 5: ký lại với phiên bản hợp đồng khác.
Thời điểm 6: ký hồ sơ đã bị từ chối.
Sau mỗi thao tác, đọc database của Saga hoặc của Simulator.
EOF

require_apps
sim_fault NONE >/dev/null
login_customer
OWNER_SUBJECT="$(token_claim sub)"

# ---------------------------------------------------------------------------
demo_section "Báo cáo kết quả và tiến trình demo"
demo_step --plain "Chuẩn bị"
demo_note "Script đăng nhập khách hàng chính ${OWNER_USERNAME}, đọc tài khoản nhận tiền từ \
dashboard, upload một chứng từ thu nhập rồi nộp hai hồ sơ (không in request)."
demo_filled "${OWNER_SUBJECT}" "claim sub trong token của khách hàng chính ${OWNER_USERNAME}"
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

prepare_application APPROVED "hồ sơ được duyệt"
APPROVED_ID="${APPLICATION_ID}"
SIGN_PATH="/api/v1/loan-applications/${APPROVED_ID}/contract-signatures"

sim_fault AML_HARD_HIT >/dev/null
demo_note "Script bật lỗi giả lập AML_HARD_HIT trên Simulator, để hồ sơ thứ hai bị từ chối."
expect_rows <<'EOF'
active_profile|updated_at
AML_HARD_HIT|<thời điểm script bật lỗi giả lập>
EOF
expect_why <<'EOF'
Simulator đọc active_profile mỗi khi nhận một lệnh, nên AML_HARD_HIT có hiệu lực ngay.
EOF
demo_verify simulator "lỗi giả lập đang bật ở phần Chuẩn bị" \
  "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
prepare_application REJECTED "hồ sơ bị từ chối"
REJECTED_ID="${APPLICATION_ID}"
sim_fault NONE >/dev/null

# ---------------------------------------------------------------------------
demo_step "Khách hàng khác đọc và ký hồ sơ không phải của mình"
login_customer "${OTHER_USERNAME}" "${OTHER_PASSWORD}"
OTHER_SUBJECT="$(token_claim sub)"
[[ "${OTHER_SUBJECT}" != "${OWNER_SUBJECT}" ]] || demo_fail "Hai khách hàng test có cùng sub."
demo_filled "${OTHER_SUBJECT}" "claim sub trong token của khách hàng thứ hai ${OTHER_USERNAME}"
demo_note "Script đăng nhập khách hàng thứ hai ${OTHER_USERNAME}. Người này biết loanApplicationId \
của hồ sơ được duyệt."

demo_item "1. Đọc hồ sơ của người khác"
expect_not_found "404 chứ không phải 403: response không xác nhận hồ sơ này có tồn tại."
api_call GET "/api/v1/loan-applications/${APPROVED_ID}"
remember_request "request đọc hồ sơ của người khác"
expect_rows <<EOF
event_type|action|reason_code|principal_id|resource_id
RESOURCE_OWNERSHIP_VIOLATION|READ_APPLICATION|OWNERSHIP_MISMATCH|${OTHER_SUBJECT}|${APPROVED_ID}
EOF
expect_why <<'EOF'
Bên ngoài chỉ thấy 404, nhưng Saga ghi rõ: ai (principal_id) đã thử đọc hồ sơ nào (resource_id).
EOF
demo_verify saga "audit của request đọc hồ sơ của người khác" \
  "SELECT event_type, action, reason_code, principal_id, resource_id
  FROM security_audit_event WHERE correlation_id = '${REQUEST_ID}'"

demo_item "2. Đọc một ID không tồn tại"
MISSING_ID="$(new_uuid)"
demo_note "Script tạo ngẫu nhiên một ID không thuộc hồ sơ nào."
expect_not_found "Giống hệt lỗi ở request 1, chỉ khác correlationId và timestamp."
api_call GET "/api/v1/loan-applications/${MISSING_ID}"
verify_no_audit "request đọc ID không tồn tại"

demo_item "3. Ký hồ sơ của người khác bằng đúng OTP"
demo_note "Báo cáo luôn che mã OTP thành ******."
expect_not_found "Kiểm tra quyền sở hữu chạy trước, nên OTP đúng cũng không giúp được."
api_call POST "${SIGN_PATH}" --json "$(sign_body 1.0 "${DEMO_OTP}")"
remember_refusal "request ký hồ sơ của người khác"
expect_rows <<EOF
event_type|action|reason_code|principal_id|signed_by_then
RESOURCE_OWNERSHIP_VIOLATION|SIGN_CONTRACT|OWNERSHIP_MISMATCH|${OTHER_SUBJECT}|f
EOF
expect_why <<'EOF'
Saga ghi lại lần thử ký.
signed_by_then f: tính đến lúc BFF trả lời, hợp đồng chưa được ký.
EOF
demo_verify saga "audit và hợp đồng sau request ký hồ sơ của người khác" \
  "SELECT e.event_type, e.action, e.reason_code, e.principal_id,
    COALESCE(a.contract_signed_at <= '${ANSWERED_AT}', false) AS signed_by_then
  FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id
  WHERE e.correlation_id = '${REQUEST_ID}'"

demo_item "4. Ký một ID không tồn tại"
expect_not_found "Giống hệt lỗi ở request 3, chỉ khác correlationId và timestamp."
api_call POST "/api/v1/loan-applications/${MISSING_ID}/contract-signatures" \
  --json "$(sign_body 1.0 "${DEMO_OTP}")"
verify_no_audit "request ký ID không tồn tại"

# ---------------------------------------------------------------------------
demo_step "Chủ hồ sơ gửi OTP sai"
login_customer
demo_note "Script đăng nhập lại khách hàng chính ${OWNER_USERNAME} và gửi một mã OTP sai."
expect_error 422 OTP_VERIFICATION_FAILED "The OTP could not be verified." \
  "422 OTP_VERIFICATION_FAILED: hồ sơ và trạng thái hợp lệ, chỉ mã OTP không đúng."
api_call POST "${SIGN_PATH}" --json "$(sign_body 1.0 "${WRONG_OTP}")"
remember_refusal "request OTP sai"
expect_rows <<EOF
id|application_status|signed_by_then|audit_events
${APPROVED_ID}|APPROVED|f|0
EOF
expect_why <<'EOF'
signed_by_then f: tính đến lúc BFF trả lời, hợp đồng chưa được ký.
audit_events 0: nhập sai OTP không được ghi vào bảng audit bảo mật.
EOF
demo_verify saga "hợp đồng và audit sau request OTP sai" \
  "SELECT id, application_status,
    COALESCE(contract_signed_at <= '${ANSWERED_AT}', false) AS signed_by_then,
    (SELECT count(*) FROM security_audit_event
      WHERE correlation_id = '${REQUEST_ID}') AS audit_events
  FROM loan_application WHERE id = '${APPROVED_ID}'"

# ---------------------------------------------------------------------------
demo_step "Chủ hồ sơ gửi OTP đúng"
expect_signed "<thời điểm ký hợp đồng>" "Hợp đồng phiên bản 1.0 được ký."
api_call POST "${SIGN_PATH}" --json "$(sign_body 1.0 "${DEMO_OTP}")"
SIGNED_AT="$(json '.data.contractSignedAt')"
expect_rows <<EOF
id|application_status|contract_signed|contract_version|contract_signed_at|version
${APPROVED_ID}|APPROVED|t|1.0|<thời điểm ký hợp đồng>|<số phiên bản của dòng dữ liệu>
EOF
expect_why <<'EOF'
Saga lưu chữ ký. Hồ sơ vẫn ở APPROVED.
version: số tăng mỗi lần dòng dữ liệu của hồ sơ bị ghi. Thời điểm 4 và 5 đối chiếu lại số này.
EOF
demo_verify saga "hợp đồng vừa ký" \
  "SELECT id, application_status, contract_signed, contract_version, contract_signed_at, version
  FROM loan_application WHERE id = '${APPROVED_ID}'"
STORED_SIGNED_AT="$(verify_field 1 5)"
ROW_VERSION="$(verify_field 1 6)"
demo_filled "${STORED_SIGNED_AT}" "contract_signed_at trong Saga ở Thời điểm 3"

# ---------------------------------------------------------------------------
demo_step "Gửi lại đúng request ký"
demo_note "Ứng dụng không nhận được response nên gửi lại cùng nội dung."
demo_filled "${SIGNED_AT}" "contractSignedAt trong response ở Thời điểm 3"
expect_signed "${SIGNED_AT}" \
  "200 và contractSignedAt không đổi: Saga trả lại kết quả của lần ký đầu.
Với hợp đồng đã ký cùng phiên bản, Saga trả kết quả mà không kiểm tra lại OTP. Chỉ chủ hồ sơ nhận được, và không có gì được ghi."
api_call POST "${SIGN_PATH}" --json "$(sign_body 1.0 "${DEMO_OTP}")"
expect_rows <<EOF
id|contract_version|contract_signed_at|version
${APPROVED_ID}|1.0|${STORED_SIGNED_AT}|${ROW_VERSION}
EOF
expect_why <<'EOF'
contract_signed_at và version giống Thời điểm 3: request gửi lại không ghi gì vào hồ sơ.
EOF
demo_verify saga "hợp đồng sau khi gửi lại request ký" \
  "SELECT id, contract_version, contract_signed_at, version
  FROM loan_application WHERE id = '${APPROVED_ID}'"

# ---------------------------------------------------------------------------
demo_step "Ký lại với một phiên bản hợp đồng khác"
demo_note "Script gửi phiên bản 2.0 sau khi hợp đồng 1.0 đã được ký."
expect_state_conflict "409: mỗi hồ sơ chỉ ký một lần."
api_call POST "${SIGN_PATH}" --json "$(sign_body 2.0 "${DEMO_OTP}")"
remember_request "request ký phiên bản 2.0"
expect_rows <<EOF
event_type|reason_code|contract_version|contract_signed_at|version
APPLICATION_STATE_GUARD_REJECTED|CONTRACT_VERSION_CONFLICT|1.0|${STORED_SIGNED_AT}|${ROW_VERSION}
EOF
expect_why <<'EOF'
Saga ghi audit với lý do CONTRACT_VERSION_CONFLICT.
Chữ ký phiên bản 1.0 và version của dòng dữ liệu không đổi.
EOF
demo_verify saga "audit và hợp đồng sau request ký phiên bản 2.0" \
  "SELECT e.event_type, e.reason_code, a.contract_version, a.contract_signed_at, a.version
  FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id
  WHERE e.correlation_id = '${REQUEST_ID}'"

# ---------------------------------------------------------------------------
demo_step "Ký hợp đồng cho hồ sơ đã bị từ chối"
expect_state_conflict "409: chỉ hồ sơ APPROVED mới được ký. Saga kiểm tra trạng thái trước OTP, nên OTP đúng cũng không giúp được."
api_call POST "/api/v1/loan-applications/${REJECTED_ID}/contract-signatures" \
  --json "$(sign_body 1.0 "${DEMO_OTP}")"
remember_request "request ký hồ sơ bị từ chối"
expect_rows <<'EOF'
event_type|reason_code|application_status|contract_signed
APPLICATION_STATE_GUARD_REJECTED|APPLICATION_NOT_APPROVED|REJECTED|f
EOF
expect_why <<'EOF'
Saga ghi audit với lý do APPLICATION_NOT_APPROVED. Hồ sơ bị từ chối vẫn chưa ký.
EOF
demo_verify saga "audit và hợp đồng sau request ký hồ sơ bị từ chối" \
  "SELECT e.event_type, e.reason_code, a.application_status, a.contract_signed
  FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id
  WHERE e.correlation_id = '${REQUEST_ID}'"

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Saga; Simulator|AML, DMS
== Chuẩn bị
note Script,BFF: Khách hàng chính đọc tài khoản nhận tiền, upload chứng từ thu nhập
Script -> BFF: Nộp hồ sơ thứ nhất
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
note Saga: Hồ sơ APPROVED
Script -> Simulator: Bật lỗi giả lập AML_HARD_HIT
Script -> BFF: Nộp hồ sơ thứ hai
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
Saga -> Simulator: AML_SCREEN
Simulator --> Saga: HARD_HIT
note Saga: Hồ sơ REJECTED
== Thời điểm 1 · Khách hàng khác đọc và ký hồ sơ không phải của mình
note Script: Đăng nhập khách hàng thứ hai
Script -> BFF: Đọc hồ sơ được duyệt
BFF -> Saga: Đọc hồ sơ
note Saga: Ghi audit OWNERSHIP_MISMATCH
Saga --> BFF: Không tìm thấy
BFF --> Script: 404
Script -> BFF: Đọc ID không tồn tại
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: Không tìm thấy
BFF --> Script: 404
Script -> BFF: Ký hồ sơ được duyệt
BFF -> Saga: Ký hợp đồng
note Saga: Ghi audit OWNERSHIP_MISMATCH
Saga --> BFF: Không tìm thấy
BFF --> Script: 404
Script -> BFF: Ký ID không tồn tại
BFF -> Saga: Ký hợp đồng
Saga --> BFF: Không tìm thấy
BFF --> Script: 404
== Thời điểm 2 · Chủ hồ sơ gửi OTP sai
note Script: Đăng nhập lại khách hàng chính
Script -> BFF: Ký 1.0, OTP sai
BFF -> Saga: Ký hợp đồng
Saga --> BFF: OTP không đúng
BFF --> Script: 422
== Thời điểm 3 · Chủ hồ sơ gửi OTP đúng
Script -> BFF: Ký 1.0, OTP đúng
BFF -> Saga: Ký hợp đồng
note Saga: Lưu chữ ký
Saga --> BFF: Đã ký
BFF --> Script: 200
== Thời điểm 4 · Gửi lại đúng request ký
Script -> BFF: Ký 1.0, gửi lại
BFF -> Saga: Ký hợp đồng
Saga --> BFF: Kết quả của lần ký đầu
BFF --> Script: 200
== Thời điểm 5 · Ký lại với một phiên bản hợp đồng khác
Script -> BFF: Ký 2.0
BFF -> Saga: Ký hợp đồng
note Saga: Ghi audit CONTRACT_VERSION_CONFLICT
Saga --> BFF: Sai trạng thái
BFF --> Script: 409
== Thời điểm 6 · Ký hợp đồng cho hồ sơ đã bị từ chối
Script -> BFF: Ký hồ sơ bị từ chối
BFF -> Saga: Ký hợp đồng
note Saga: Ghi audit APPLICATION_NOT_APPROVED
Saga --> BFF: Sai trạng thái
BFF --> Script: 409
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
Khách hàng khác nhận 404 giống hệt như với ID không tồn tại, khi đọc và khi ký.
  Bằng chứng: bốn response ở Thời điểm 1.
OTP sai: 422, hợp đồng không được ký.
  Bằng chứng: response và xác minh hợp đồng ở Thời điểm 2.
OTP đúng: hợp đồng được ký.
  Bằng chứng: response và xác minh hợp đồng ở Thời điểm 3.
Gửi lại đúng request ký: trả kết quả của lần ký đầu, không ghi gì thêm.
  Bằng chứng: response và xác minh hợp đồng ở Thời điểm 4.
Ký phiên bản khác hoặc ký hồ sơ không ở trạng thái APPROVED: 409, dữ liệu không đổi.
  Bằng chứng: response và xác minh ở Thời điểm 5 và 6.
Truy cập hồ sơ của người khác và vi phạm trạng thái được ghi vào bảng audit bảo mật.
  Bằng chứng: xác minh audit ở Thời điểm 1, 5 và 6.
EOF
demo_note "Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên \
đều Đạt."

demo_done
