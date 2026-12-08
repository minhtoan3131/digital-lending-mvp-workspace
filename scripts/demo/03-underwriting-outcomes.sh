#!/usr/bin/env bash
#
# Underwriting outcomes: approve, reject or send to manual review.
#
# A background worker in Saga checks every new application in four steps: AML, CIC, eKYC and the
# Rule Engine (gRPC). It saves progress after each step and stops early when a step already
# decides the result. A provider that does not answer in time never approves or rejects a loan:
# the application goes to manual review. The demo submits four applications, each with a
# different Simulator scenario.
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
#   bash scripts/demo/03-underwriting-outcomes.sh [--record FILE] [--no-color] [--cleanup]
#
# Creates four new loan applications in the local database. Changes the Simulator fault switch
# and sets it back to NONE on exit.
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

# Turns on one Simulator fault, says what it does and gives the verification block.
#   enable_fault PROFILE "Thời điểm 2" "what the external system does now"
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

# Submits a new application. Sets APPLICATION_ID.
#   submit_application "Thời điểm 1"
submit_application() {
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
  api_call POST /api/v1/loan-applications --idempotency-key "$(new_uuid)" --json "${SUBMIT_BODY}"
  APPLICATION_ID="$(json '.data.loanApplicationId')"
  demo_filled "${APPLICATION_ID}" "loanApplicationId trong response BFF trả về ở $1"
  demo_filled "${DOCUMENT_ID}" "documentId trong response upload chứng từ ở phần Chuẩn bị"

  expect_rows <<EOF
id|requested_amount|term_months|document_id
${APPLICATION_ID}|${REQUESTED_AMOUNT}|24|${DOCUMENT_ID}
EOF
  expect_why <<'EOF'
Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.
EOF
  demo_verify saga "hồ sơ vừa nộp ở $1" \
    "SELECT a.id, a.requested_amount, a.term_months, d.document_id
  FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id
  WHERE a.id = '${APPLICATION_ID}'"
}

# Waits for the worker, reads the application through BFF and gives the verification block.
#   read_result STATUS APPROVED_AMOUNT "Thời điểm 1" "why"   (APPROVED_AMOUNT: a number or null)
read_result() {
  demo_note "Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF."
  wait_for "trạng thái hồ sơ mà khách hàng thấy" 90 "$1" \
    customer_status "${APPLICATION_ID}" >/dev/null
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
    "contractSigned": false,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": null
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
  api_call GET "/api/v1/loan-applications/${APPLICATION_ID}"

  local stored_amount="$2"
  [[ "${stored_amount}" != null ]] || stored_amount=""
  expect_rows <<EOF
id|application_status|approved_amount
${APPLICATION_ID}|$1|${stored_amount}
EOF
  expect_why <<EOF
Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.
EOF
  demo_verify saga "kết quả hồ sơ trong Saga ở $3" \
    "SELECT id, application_status, approved_amount FROM loan_application
  WHERE id = '${APPLICATION_ID}'"
}

# Verification block: the calls the worker sent for this application. Call verify_execution,
# expect_rows and expect_why first.
#   verify_calls "Thời điểm 1"
verify_calls() {
  demo_verify simulator "các lệnh Simulator nhận được khi thẩm định hồ sơ ở $1" \
    "SELECT call_name, result_status, recorded_at
  FROM simulator_call_journal WHERE correlation_id = '${UNDERWRITING_CORRELATION_ID}'
  ORDER BY recorded_at"
}

# Verification block: how the worker finished. Sets UNDERWRITING_CORRELATION_ID, the ID that Saga
# creates for this underwriting run and sends with every provider call.
#   verify_execution OUTCOME "Thời điểm 1" "why"
verify_execution() {
  expect_rows <<EOF
correlation_id|execution_status|current_step|last_outcome_category
<UUID Saga tạo cho lần thẩm định>|COMPLETED|COMPLETED|$1
EOF
  expect_why <<EOF
$3
execution_status COMPLETED: worker đã kết luận xong hồ sơ này.
correlation_id: mã Saga tạo cho lần thẩm định và gửi kèm mọi lệnh gọi ra ngoài. Mã này khác meta.correlationId của request nộp hồ sơ.
EOF
  demo_verify saga "kết luận của worker thẩm định ở $2" \
    "SELECT correlation_id, execution_status, current_step, last_outcome_category
  FROM underwriting_execution WHERE loan_application_id = '${APPLICATION_ID}'"
  UNDERWRITING_CORRELATION_ID="$(verify_field 1 1)"
  demo_filled "${UNDERWRITING_CORRELATION_ID}" "correlation_id của lần thẩm định trong Saga ở $2"
}

demo_title "Demo hệ thống thẩm định hồ sơ vay: duyệt, từ chối hoặc chuyển xét duyệt thủ công"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Khách hàng nộp hồ sơ vay 50.000.000 VND.
Worker thẩm định trong Saga kiểm tra hồ sơ qua bốn bước: AML (chống rửa tiền), CIC (thông tin tín dụng), eKYC (xác thực danh tính) và Rule Engine (bộ quy tắc ra quyết định).
Saga chờ mỗi hệ thống bên ngoài tối đa 2 giây.
Kết quả kiểm tra có thể là đạt, không đạt, hoặc không có câu trả lời.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Hệ thống bên ngoài không trả lời kịp thì vẫn duyệt hồ sơ.
  Có thể cho vay khi chưa kiểm tra được tín dụng.
Hệ thống bên ngoài không trả lời kịp thì từ chối hồ sơ.
  Khách hàng đủ điều kiện bị từ chối chỉ vì lỗi kỹ thuật.
Đã đủ lý do từ chối mà vẫn gọi tiếp các bước sau.
  Tốn thêm chi phí và thời gian gọi hệ thống bên ngoài.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
Mọi bước đều đạt: hồ sơ APPROVED, số tiền được duyệt bằng số tiền đề nghị.
AML trùng khớp nghiêm trọng: hồ sơ REJECTED ngay, không gọi CIC, eKYC và Rule Engine.
CIC không trả lời trong 2 giây: hồ sơ MANUAL_REVIEW để nhân viên xem xét, không gọi các bước sau.
Rule Engine từ chối: hồ sơ REJECTED sau khi đã gọi đủ bốn bước.
EOF
demo_see_also "Tài liệu highlight Kiểm thử bằng lỗi có chủ đích" docs/highlights/fault-injection.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Chuẩn bị tài khoản nhận tiền và một chứng từ thu nhập.
Thời điểm 1: nộp hồ sơ khi mọi hệ thống bình thường.
Thời điểm 2: bật lỗi giả lập AML_HARD_HIT, rồi nộp một hồ sơ mới.
Thời điểm 3: bật lỗi giả lập CIC_TIMEOUT, rồi nộp một hồ sơ mới.
Thời điểm 4: bật lỗi giả lập RULE_REJECT, rồi nộp một hồ sơ mới.
Sau mỗi thao tác, đọc database của Saga hoặc nhật ký của Simulator.
EOF

require_apps
sim_fault NONE >/dev/null
login_customer

# ---------------------------------------------------------------------------
demo_section "Báo cáo kết quả và tiến trình demo"
demo_step --plain "Chuẩn bị"
demo_note "Script đọc tài khoản nhận tiền từ dashboard và upload một chứng từ thu nhập (không in \
request)."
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

# ---------------------------------------------------------------------------
demo_step "Mọi bước đều đạt: hồ sơ được duyệt"
submit_application "Thời điểm 1"
read_result APPROVED "${REQUESTED_AMOUNT}" "Thời điểm 1" \
  "applicationStatus APPROVED, approvedAmount bằng requestedAmount: hồ sơ được duyệt đủ số tiền."
verify_execution RULE_APPROVE "Thời điểm 1" \
  "last_outcome_category RULE_APPROVE: Rule Engine duyệt hồ sơ."
expect_rows <<'EOF'
call_name|result_status|recorded_at
AML_SCREEN|SUCCESS|<thời điểm nhận lệnh AML>
CIC_INQUIRY|SUCCESS|<thời điểm nhận lệnh CIC>
EKYC_VERIFY|SUCCESS|<thời điểm nhận lệnh eKYC>
RULE_EVALUATE|SUCCESS|<thời điểm nhận lệnh Rule Engine>
EOF
expect_why <<'EOF'
Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. Saga không ghi vào bảng này.
Worker gọi đủ bốn bước theo thứ tự, mỗi bước một lần.
EOF
verify_calls "Thời điểm 1"

# ---------------------------------------------------------------------------
demo_step "AML phát hiện trùng khớp nghiêm trọng: từ chối ngay"
enable_fault AML_HARD_HIT "Thời điểm 2" "Lúc này AML trả kết quả trùng khớp nghiêm trọng (HARD_HIT)."
submit_application "Thời điểm 2"
read_result REJECTED null "Thời điểm 2" \
  "applicationStatus REJECTED, approvedAmount null: hồ sơ bị từ chối, không có số tiền được duyệt."
sim_fault NONE >/dev/null
verify_execution AML_REJECT "Thời điểm 2" \
  "last_outcome_category AML_REJECT: hồ sơ bị từ chối ở bước AML."
expect_rows <<'EOF'
call_name|result_status|recorded_at
AML_SCREEN|BUSINESS_REJECTED|<thời điểm nhận lệnh AML>
EOF
expect_why <<'EOF'
Chỉ có một dòng AML_SCREEN: kết quả AML đã đủ để từ chối, nên worker không gọi CIC, eKYC và Rule Engine.
EOF
verify_calls "Thời điểm 2"

# ---------------------------------------------------------------------------
demo_step "CIC không trả lời kịp: chuyển xét duyệt thủ công"
enable_fault CIC_TIMEOUT "Thời điểm 3" "Lúc này CIC không trả lời trong thời gian Saga chờ."
submit_application "Thời điểm 3"
read_result MANUAL_REVIEW null "Thời điểm 3" \
  "applicationStatus MANUAL_REVIEW: Saga không biết kết quả tín dụng, nên không tự duyệt và không tự từ chối."
sim_fault NONE >/dev/null
verify_execution CIC_UNCERTAIN "Thời điểm 3" \
  "last_outcome_category CIC_UNCERTAIN: hồ sơ chuyển xét duyệt thủ công vì kết quả CIC chưa rõ."
expect_rows <<'EOF'
call_name|result_status|recorded_at
AML_SCREEN|SUCCESS|<thời điểm nhận lệnh AML>
CIC_INQUIRY|TECHNICAL_UNCERTAINTY|<thời điểm nhận lệnh CIC>
EOF
expect_why <<'EOF'
CIC_INQUIRY TECHNICAL_UNCERTAINTY: lệnh CIC không có kết quả nghiệp vụ.
Không có EKYC_VERIFY và RULE_EVALUATE: worker dừng sau CIC.
EOF
verify_calls "Thời điểm 3"

# ---------------------------------------------------------------------------
demo_step "Rule Engine từ chối: từ chối sau khi đã qua ba bước kiểm tra"
enable_fault RULE_REJECT "Thời điểm 4" "Lúc này Rule Engine từ chối hồ sơ."
submit_application "Thời điểm 4"
read_result REJECTED null "Thời điểm 4" \
  "applicationStatus REJECTED: AML, CIC và eKYC đều đạt, nhưng quyết định cuối cùng thuộc về Rule Engine."
sim_fault NONE >/dev/null
verify_execution RULE_REJECT "Thời điểm 4" \
  "last_outcome_category RULE_REJECT: hồ sơ bị từ chối ở bước Rule Engine."
expect_rows <<'EOF'
call_name|result_status|recorded_at
AML_SCREEN|SUCCESS|<thời điểm nhận lệnh AML>
CIC_INQUIRY|SUCCESS|<thời điểm nhận lệnh CIC>
EKYC_VERIFY|SUCCESS|<thời điểm nhận lệnh eKYC>
RULE_EVALUATE|BUSINESS_REJECTED|<thời điểm nhận lệnh Rule Engine>
EOF
expect_why <<'EOF'
Worker gọi đủ bốn bước. Chỉ bước cuối trả kết quả từ chối.
EOF
verify_calls "Thời điểm 4"

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Saga; Simulator|AML, CIC, eKYC, Rule Engine
== Chuẩn bị
note Script,BFF: Đọc tài khoản nhận tiền, upload chứng từ thu nhập
== Thời điểm 1 · Mọi bước đều đạt: hồ sơ được duyệt
Script -> BFF: Nộp hồ sơ 50.000.000 VND
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
Saga --> BFF: Đã nhận hồ sơ
BFF --> Script: 202, PENDING_EVALUATION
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
== Thời điểm 2 · AML phát hiện trùng khớp nghiêm trọng: từ chối ngay
Script -> Simulator: Bật lỗi giả lập AML_HARD_HIT
Script -> BFF: Nộp hồ sơ
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
Saga --> BFF: Đã nhận hồ sơ
BFF --> Script: 202, PENDING_EVALUATION
Saga -> Simulator: AML_SCREEN
Simulator --> Saga: HARD_HIT
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: REJECTED
BFF --> Script: 200, REJECTED
== Thời điểm 3 · CIC không trả lời kịp: chuyển xét duyệt thủ công
Script -> Simulator: Bật lỗi giả lập CIC_TIMEOUT
Script -> BFF: Nộp hồ sơ
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
Saga --> BFF: Đã nhận hồ sơ
BFF --> Script: 202, PENDING_EVALUATION
Saga -> Simulator: AML_SCREEN
Simulator --> Saga: Đạt
Saga -> Simulator: CIC_INQUIRY
note Saga: Hết 2 giây không có trả lời
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: MANUAL_REVIEW
BFF --> Script: 200, MANUAL_REVIEW
== Thời điểm 4 · Rule Engine từ chối: từ chối sau khi đã qua ba bước kiểm tra
Script -> Simulator: Bật lỗi giả lập RULE_REJECT
Script -> BFF: Nộp hồ sơ
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
Saga --> BFF: Đã nhận hồ sơ
BFF --> Script: 202, PENDING_EVALUATION
Saga -> Simulator: AML_SCREEN
Simulator --> Saga: Đạt
Saga -> Simulator: CIC_INQUIRY
Simulator --> Saga: Đạt
Saga -> Simulator: EKYC_VERIFY
Simulator --> Saga: Đạt
Saga -> Simulator: RULE_EVALUATE
Simulator --> Saga: Từ chối
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: REJECTED
BFF --> Script: 200, REJECTED
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
Mọi bước đều đạt: hồ sơ APPROVED, số tiền được duyệt bằng số tiền đề nghị.
  Bằng chứng: response đọc hồ sơ ở Thời điểm 1.
AML trùng khớp nghiêm trọng: hồ sơ REJECTED ngay, không gọi CIC, eKYC và Rule Engine.
  Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 2.
CIC không trả lời trong 2 giây: hồ sơ MANUAL_REVIEW để nhân viên xem xét, không gọi các bước sau.
  Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 3.
Rule Engine từ chối: hồ sơ REJECTED sau khi đã gọi đủ bốn bước.
  Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 4.
EOF
demo_note "Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên \
đều Đạt."

demo_done
