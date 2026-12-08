#!/usr/bin/env bash
#
# Full customer journey: from opening the app to receiving the loan.
#
# The customer loads the dashboard, uploads an income proof, submits a loan application,
# waits for the automatic credit check, signs the contract with an OTP and confirms the
# disbursement. Every call goes through the public BFF API with a real customer token.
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
#   bash scripts/demo/00-full-journey.sh [--record FILE] [--no-color] [--cleanup]
#
# Creates one new loan application and its disbursement transaction in the local database.
# Keeps that data so the checks in the report can be run again later. Delete it with
# scripts/demo/cleanup.sh, or pass --cleanup to delete it on exit.

set -euo pipefail

# shellcheck source=lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
demo_init "$@"

INCOME_PROOF="${DEMO_ROOT_DIR}/external-systems-simulator/src/test/resources/fixtures/dms/income-proof.pdf"
REQUESTED_AMOUNT=50000000

# Reads the application status the way the customer sees it.
customer_status() {
  api_call GET "/api/v1/loan-applications/$1" --quiet
  json '.data.applicationStatus'
}

# Reads the application through BFF and checks the status Saga stores.
#   read_application STATUS APPROVED_AMOUNT SIGNED DISBURSEMENT_ID_JSON "Thời điểm 4" "why"
read_application() {
  expect_response 200 <<EOF
{
  "data": {
    "loanApplicationId": "${APPLICATION_ID}",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": ${REQUESTED_AMOUNT},
    "approvedAmount": $2,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "$1",
    "contractSigned": $3,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": $4
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
  expect_why <<EOF
$6
EOF
  api_call GET "/api/v1/loan-applications/${APPLICATION_ID}"
  expect_rows <<EOF
id|application_status|approved_amount
${APPLICATION_ID}|$1|$2
EOF
  expect_why <<'EOF'
Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.
EOF
  demo_verify saga "trạng thái hồ sơ trong Saga ở $5" \
    "SELECT id, application_status, approved_amount FROM loan_application
  WHERE id = '${APPLICATION_ID}'"
}

# Verification block: the calls the Simulator received with one correlation ID. Call expect_rows
# and expect_why first.
#   verify_calls CORRELATION_ID "label"
verify_calls() {
  demo_verify simulator "$2" \
    "SELECT call_name, result_status, recorded_at
  FROM simulator_call_journal WHERE correlation_id = '$1'
  ORDER BY recorded_at"
}

demo_title "Demo hành trình vay trọn vẹn: từ mở ứng dụng đến nhận tiền"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Một khách hàng vay 50.000.000 VND từ đầu đến cuối trên ứng dụng di động.
Ứng dụng chỉ gọi API công khai của BFF, với token của khách hàng.
Việc thẩm định và giải ngân chạy ở nền.
Các hệ thống bên ngoài (CRM, Core Banking, DMS, AML, CIC, eKYC, Rule Engine, dịch vụ thu phí) do Simulator đóng vai.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Lấy danh tính khách hàng từ body của request.
  Người dùng có thể mạo danh khách hàng khác.
Bắt ứng dụng chờ thẩm định hoặc chuyển tiền xong mới trả lời.
  Request dễ hết giờ chờ, khách hàng không biết kết quả.
Chuyển tiền khi chưa ký hợp đồng hoặc chưa thu phí.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
BFF xác định khách hàng từ token (subject và mã CIF).
Nộp hồ sơ và xác nhận giải ngân trả 202 ngay, việc xử lý chạy ở nền.
Thẩm định lần lượt qua AML, CIC, eKYC và Rule Engine, hồ sơ APPROVED.
Khách hàng ký hợp đồng bằng OTP trước khi giải ngân.
Giải ngân thu phí trước, chuyển tiền sau, đúng một lần; hồ sơ DISBURSED.
EOF
demo_see_also "Danh sách tài liệu highlight" docs/highlights/README.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Thời điểm 1: đăng nhập và mở dashboard.
Thời điểm 2: upload chứng từ thu nhập.
Thời điểm 3: nộp hồ sơ vay.
Thời điểm 4: chờ thẩm định tự động rồi đọc hồ sơ.
Thời điểm 5: ký hợp đồng bằng OTP.
Thời điểm 6: xác nhận giải ngân.
Thời điểm 7: chờ chuyển tiền rồi đọc hồ sơ.
Sau mỗi thao tác, đọc database của Saga hoặc của Simulator.
EOF

require_apps
sim_fault NONE >/dev/null

# ---------------------------------------------------------------------------
demo_section "Báo cáo kết quả và tiến trình demo"
demo_step "Đăng nhập và mở dashboard"
login_customer
CUSTOMER_SUBJECT="$(token_claim sub)"
CUSTOMER_CIF="$(token_claim cifCode)"
demo_note "Khách hàng đăng nhập qua Keycloak (không in request). Token có sub=${CUSTOMER_SUBJECT} và \
cifCode=${CUSTOMER_CIF}."
expect_response 200 <<'EOF'
{
  "data": {
    "greeting": {
      "text": "Hello Nguyễn Văn A",
      "sourceStatus": "AVAILABLE"
    },
    "account": {
      "accountId": "ACC-000001",
      "balanceStatus": "AVAILABLE",
      "availableBalance": 25000000,
      "currency": "VND"
    }
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
expect_why <<'EOF'
greeting AVAILABLE: lời chào lấy từ CRM.
account AVAILABLE: số dư lấy từ Core Banking.
EOF
api_call GET /api/v1/dashboard
SETTLEMENT_ACCOUNT="$(json '.data.account.accountId')"
DASHBOARD_ID="$(json '.meta.correlationId')"
demo_filled "${DASHBOARD_ID}" "meta.correlationId trong response dashboard ở Thời điểm 1"
expect_rows <<'EOF'
call_name|result_status|recorded_at
CRM_GET|SUCCESS|<thời điểm nhận lệnh CRM>
CORE_BALANCE_GET|SUCCESS|<thời điểm nhận lệnh đọc số dư>
EOF
expect_why <<'EOF'
Bảng nhật ký này do Simulator tự ghi khi nhận lệnh.
Để dựng một màn hình, BFF gọi hai hệ thống.
EOF
verify_calls "${DASHBOARD_ID}" "các lệnh Simulator nhận được khi mở dashboard"

# ---------------------------------------------------------------------------
demo_step "Upload chứng từ thu nhập"
demo_note "File đi qua BFF tới hệ thống lưu tài liệu (DMS). Ứng dụng chỉ giữ lại documentId được \
trả về."
FILE_SIZE="$(wc -c <"${INCOME_PROOF}" | tr -d ' ')"
FILE_CHECKSUM="$(shasum -a 256 "${INCOME_PROOF}" | cut -d' ' -f1)"
expect_response 201 <<EOF
{
  "data": {
    "documentId": "<mã chứng từ DMS cấp>",
    "documentType": "INCOME_PROOF",
    "originalFileName": "income-proof.pdf",
    "contentType": "application/pdf",
    "sizeBytes": ${FILE_SIZE},
    "checksumSha256": "${FILE_CHECKSUM}",
    "uploadedAt": "<thời điểm lưu chứng từ>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
expect_why <<'EOF'
201 Created: DMS đã lưu chứng từ.
sizeBytes và checksumSha256 khớp file trên máy: script tự tính hai giá trị này trước khi gửi.
EOF
api_call POST /api/v1/documents \
  --form "file=@${INCOME_PROOF};type=application/pdf" \
  --form "documentType=INCOME_PROOF"
DOCUMENT_ID="$(json '.data.documentId')"
demo_filled "${DOCUMENT_ID}" "documentId trong response upload chứng từ ở Thời điểm 2"
expect_rows <<EOF
document_reference|document_type|original_file_name|size_bytes|checksum_sha256
${DOCUMENT_ID}|INCOME_PROOF|income-proof.pdf|${FILE_SIZE}|${FILE_CHECKSUM}
EOF
expect_why <<'EOF'
Simulator đóng vai DMS và đã nhận đúng file script upload.
EOF
demo_verify simulator "chứng từ đã upload" \
  "SELECT document_reference, document_type, original_file_name, size_bytes, checksum_sha256
  FROM simulator_dms_object WHERE document_reference = '${DOCUMENT_ID}'"

# ---------------------------------------------------------------------------
demo_step "Nộp hồ sơ vay"
demo_note "X-Idempotency-Key giúp ứng dụng gửi lại request mà không tạo hồ sơ thứ hai."
expect_response 202 <<'EOF'
{
  "data": {
    "loanApplicationId": "<UUID của hồ sơ mới>",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "<thời điểm nộp hồ sơ>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
EOF
expect_why <<'EOF'
202 Accepted: BFF trả lời ngay khi hồ sơ được nhận, không chờ thẩm định.
applicationStatus PENDING_EVALUATION: hồ sơ đang chờ worker thẩm định.
EOF
api_call POST /api/v1/loan-applications --idempotency-key "$(new_uuid)" --json "$(jq -cn \
  --argjson amount "${REQUESTED_AMOUNT}" \
  --arg account "${SETTLEMENT_ACCOUNT}" \
  --arg document "${DOCUMENT_ID}" \
  '{productCode: "CONSUMER_CASH_LOAN_V1", requestedAmount: $amount, termMonths: 24,
    loanPurpose: "Sửa nhà", settlementAccountId: $account,
    documents: [{documentId: $document, documentType: "INCOME_PROOF"}]}')"
APPLICATION_ID="$(json '.data.loanApplicationId')"
demo_filled "${APPLICATION_ID}" "loanApplicationId trong response BFF trả về ở Thời điểm 3"
demo_filled "${CUSTOMER_SUBJECT}" "claim sub trong token của khách hàng"
demo_filled "${CUSTOMER_CIF}" "claim cifCode trong token của khách hàng"
expect_rows <<EOF
id|customer_subject|cif_code|requested_amount|term_months|document_id
${APPLICATION_ID}|${CUSTOMER_SUBJECT}|${CUSTOMER_CIF}|${REQUESTED_AMOUNT}|24|${DOCUMENT_ID}
EOF
expect_why <<'EOF'
customer_subject và cif_code: request không gửi hai giá trị này, chúng lấy từ token.
Hồ sơ lưu đúng số tiền, kỳ hạn và chứng từ đã gửi.
EOF
demo_verify saga "hồ sơ vừa nộp" \
  "SELECT a.id, a.customer_subject, a.cif_code, a.requested_amount, a.term_months, d.document_id
  FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id
  WHERE a.id = '${APPLICATION_ID}'"

# ---------------------------------------------------------------------------
demo_step "Thẩm định tự động chạy nền"
demo_note "Worker trong Saga lần lượt kiểm tra AML (chống rửa tiền), CIC (thông tin tín dụng), \
eKYC (xác thực danh tính) và Rule Engine. Script chờ worker xong rồi đọc hồ sơ qua BFF."
wait_for "trạng thái hồ sơ mà khách hàng thấy" 90 APPROVED \
  customer_status "${APPLICATION_ID}" >/dev/null
read_application APPROVED "${REQUESTED_AMOUNT}" false null "Thời điểm 4" \
  "applicationStatus APPROVED, approvedAmount bằng requestedAmount: hồ sơ được duyệt đủ số tiền.
contractSigned false: hợp đồng chưa ký."
expect_rows <<'EOF'
correlation_id|execution_status|last_outcome_category
<UUID Saga tạo cho lần thẩm định>|COMPLETED|RULE_APPROVE
EOF
expect_why <<'EOF'
execution_status COMPLETED, RULE_APPROVE: worker đã chạy xong và Rule Engine duyệt hồ sơ.
correlation_id: mã Saga tạo cho lần thẩm định, khác mã của request nộp hồ sơ.
EOF
demo_verify saga "kết luận của worker thẩm định" \
  "SELECT correlation_id, execution_status, last_outcome_category
  FROM underwriting_execution WHERE loan_application_id = '${APPLICATION_ID}'"
UNDERWRITING_ID="$(verify_field 1 1)"
demo_filled "${UNDERWRITING_ID}" "correlation_id của lần thẩm định trong Saga ở Thời điểm 4"
expect_rows <<'EOF'
call_name|result_status|recorded_at
AML_SCREEN|SUCCESS|<thời điểm nhận lệnh AML>
CIC_INQUIRY|SUCCESS|<thời điểm nhận lệnh CIC>
EKYC_VERIFY|SUCCESS|<thời điểm nhận lệnh eKYC>
RULE_EVALUATE|SUCCESS|<thời điểm nhận lệnh Rule Engine>
EOF
expect_why <<'EOF'
Worker gọi đủ bốn bước theo thứ tự, mỗi bước một lần.
EOF
verify_calls "${UNDERWRITING_ID}" "các lệnh Simulator nhận được khi thẩm định"

# ---------------------------------------------------------------------------
demo_step "Ký hợp đồng bằng OTP"
demo_note "Saga ở môi trường local chấp nhận một mã OTP test cố định thay vì gửi SMS thật. Báo cáo \
che mã này."
expect_response 200 <<EOF
{
  "data": {
    "loanApplicationId": "${APPLICATION_ID}",
    "contractVersion": "1.0",
    "contractSigned": true,
    "contractSignedAt": "<thời điểm ký hợp đồng>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
expect_why <<'EOF'
Hợp đồng phiên bản 1.0 được ký.
EOF
api_call POST "/api/v1/loan-applications/${APPLICATION_ID}/contract-signatures" \
  --json "$(jq -cn --arg otp "${DEMO_OTP}" '{contractVersion: "1.0", otpCode: $otp}')"
expect_rows <<EOF
id|contract_signed|contract_version|contract_signed_at
${APPLICATION_ID}|t|1.0|<thời điểm ký hợp đồng>
EOF
expect_why <<'EOF'
contract_signed t (true): Saga đã lưu chữ ký.
EOF
demo_verify saga "hợp đồng vừa ký" \
  "SELECT id, contract_signed, contract_version, contract_signed_at
  FROM loan_application WHERE id = '${APPLICATION_ID}'"

# ---------------------------------------------------------------------------
demo_step "Xác nhận giải ngân"
demo_note "Khách hàng xác nhận đúng số tiền được duyệt."
expect_response 202 <<EOF
{
  "data": {
    "loanApplicationId": "${APPLICATION_ID}",
    "disbursementTransactionId": "<UUID do Saga tạo cho giao dịch giải ngân>",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "<thời điểm Saga nhận yêu cầu>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
EOF
expect_why <<'EOF'
202 Accepted: Saga đã lưu một giao dịch giải ngân và trả lời ngay. Việc chuyển tiền do worker làm sau đó.
applicationStatus DISBURSING: hồ sơ đang giải ngân.
EOF
api_call POST "/api/v1/loan-applications/${APPLICATION_ID}/disbursements" \
  --idempotency-key "$(new_uuid)" \
  --json "$(jq -cn --argjson amount "${REQUESTED_AMOUNT}" '{approvedAmount: $amount}')"
DISBURSEMENT_ID="$(json '.data.disbursementTransactionId')"
DISBURSEMENT_CORRELATION_ID="$(json '.meta.correlationId')"
demo_filled "${DISBURSEMENT_ID}" "disbursementTransactionId trong response BFF trả về ở Thời điểm 6"
demo_filled "${DISBURSEMENT_CORRELATION_ID}" "meta.correlationId trong response BFF trả về ở Thời điểm 6"
expect_rows <<EOF
id|loan_application_id|correlation_id|fee_operation_id
${DISBURSEMENT_ID}|${APPLICATION_ID}|${DISBURSEMENT_CORRELATION_ID}|<UUID mã thao tác thu phí>
EOF
expect_why <<'EOF'
Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.
EOF
demo_verify saga "giao dịch giải ngân vừa tạo" \
  "SELECT id, loan_application_id, correlation_id, fee_operation_id
  FROM disbursement_transaction WHERE id = '${DISBURSEMENT_ID}'"

# ---------------------------------------------------------------------------
demo_step "Chuyển tiền chạy nền"
demo_note "Worker thu phí giải ngân 100.000 VND, sau đó yêu cầu Core Banking chuyển tiền. Script \
chờ worker xong rồi đọc hồ sơ qua BFF."
wait_for "trạng thái hồ sơ mà khách hàng thấy" 90 DISBURSED \
  customer_status "${APPLICATION_ID}" >/dev/null
read_application DISBURSED "${REQUESTED_AMOUNT}" true "\"${DISBURSEMENT_ID}\"" "Thời điểm 7" \
  "applicationStatus DISBURSED: tiền đã được chuyển.
disbursementTransactionId trùng với mã BFF trả về lúc xác nhận."
expect_rows <<'EOF'
call_name|result_status|recorded_at
FEE_COLLECT|SUCCESS|<thời điểm thu phí>
CORE_POST|SUCCESS|<thời điểm nhận lệnh chuyển tiền>
EOF
expect_why <<'EOF'
Thu phí trước, chuyển tiền sau, mỗi việc một lần.
EOF
verify_calls "${DISBURSEMENT_CORRELATION_ID}" "các lệnh Simulator nhận được khi giải ngân"
expect_rows <<'EOF'
execution_status|fee_transaction_ref|core_trace_no|core_reference_no
COMPLETED|<mã giao dịch phí>|<UUID mã tham chiếu Saga gửi Core Banking>|<mã giao dịch Core Banking cấp>
EOF
expect_why <<'EOF'
execution_status COMPLETED: Saga ghi hoàn tất, kèm mã của dịch vụ phí và của Core Banking.
EOF
demo_verify saga "giao dịch giải ngân đã hoàn tất" \
  "SELECT execution_status, fee_transaction_ref, core_trace_no, core_reference_no
  FROM disbursement_transaction WHERE id = '${DISBURSEMENT_ID}'"
CORE_TRACE_NO="$(verify_field 1 3)"
CORE_REFERENCE_NO="$(verify_field 1 4)"
demo_filled "${CORE_TRACE_NO}" "core_trace_no của giao dịch trong Saga ở Thời điểm 7"
demo_filled "${CORE_REFERENCE_NO}" "core_reference_no của giao dịch trong Saga ở Thời điểm 7"
expect_rows <<EOF
client_transaction_ref|host_transaction_id|transaction_status|transaction_amount
${CORE_TRACE_NO}|${CORE_REFERENCE_NO}|BOOKED|${REQUESTED_AMOUNT}
EOF
expect_why <<'EOF'
Core Banking có đúng một giao dịch mang mã tham chiếu Saga đã gửi, đúng số tiền được duyệt.
EOF
demo_verify simulator "giao dịch phía Core Banking" \
  "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount
  FROM simulator_core_transaction WHERE client_transaction_ref = '${CORE_TRACE_NO}'"

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Saga; Simulator|hệ thống bên ngoài
== Thời điểm 1 · Đăng nhập và mở dashboard
note Script: Đăng nhập qua Keycloak
Script -> BFF: Mở dashboard
BFF -> Simulator: CRM_GET
Simulator --> BFF: Lời chào
BFF -> Simulator: CORE_BALANCE_GET
Simulator --> BFF: Số dư
BFF --> Script: 200
== Thời điểm 2 · Upload chứng từ thu nhập
Script -> BFF: Upload income-proof.pdf
BFF -> Simulator: Lưu chứng từ vào DMS
Simulator --> BFF: documentId
BFF --> Script: 201
== Thời điểm 3 · Nộp hồ sơ vay
Script -> BFF: Nộp hồ sơ 50.000.000 VND
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
Saga --> BFF: Đã nhận hồ sơ
BFF --> Script: 202, PENDING_EVALUATION
== Thời điểm 4 · Thẩm định tự động chạy nền
Saga -> Simulator: AML_SCREEN
Simulator --> Saga: Đạt
Saga -> Simulator: CIC_INQUIRY
Simulator --> Saga: Đạt
Saga -> Simulator: EKYC_VERIFY
Simulator --> Saga: Đạt
Saga -> Simulator: RULE_EVALUATE
Simulator --> Saga: Duyệt
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: APPROVED
BFF --> Script: 200, APPROVED
== Thời điểm 5 · Ký hợp đồng bằng OTP
Script -> BFF: Ký hợp đồng 1.0
BFF -> Saga: Ký hợp đồng
Saga --> BFF: Đã ký
BFF --> Script: 200
== Thời điểm 6 · Xác nhận giải ngân
Script -> BFF: Giải ngân 50.000.000 VND
BFF -> Saga: Chuyển yêu cầu giải ngân
Saga --> BFF: Đã nhận yêu cầu
BFF --> Script: 202, DISBURSING
== Thời điểm 7 · Chuyển tiền chạy nền
Saga -> Simulator: Thu phí
Simulator --> Saga: Thu phí thành công
Saga -> Simulator: Lệnh chuyển tiền
Simulator --> Saga: Đã chuyển
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSED
BFF --> Script: 200, DISBURSED
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
BFF xác định khách hàng từ token (subject và mã CIF).
  Bằng chứng: xác minh hồ sơ vừa nộp ở Thời điểm 3.
Nộp hồ sơ và xác nhận giải ngân trả 202 ngay, việc xử lý chạy ở nền.
  Bằng chứng: response ở Thời điểm 3 và 6.
Thẩm định lần lượt qua AML, CIC, eKYC và Rule Engine, hồ sơ APPROVED.
  Bằng chứng: response và các xác minh ở Thời điểm 4.
Khách hàng ký hợp đồng bằng OTP trước khi giải ngân.
  Bằng chứng: response và xác minh hợp đồng ở Thời điểm 5.
Giải ngân thu phí trước, chuyển tiền sau, đúng một lần; hồ sơ DISBURSED.
  Bằng chứng: response và các xác minh ở Thời điểm 7.
EOF
demo_note "Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên \
đều Đạt."

demo_done
