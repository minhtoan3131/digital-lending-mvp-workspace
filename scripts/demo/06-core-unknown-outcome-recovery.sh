#!/usr/bin/env bash
#
# Unknown core result: Core Banking answers too late, and Saga never sends the transfer twice.
#
# When the answer to a transfer order does not come in time, Saga cannot know whether the money
# has moved. Sending the order again could pay the customer twice, and marking it failed could be
# wrong. Saga saves the transfer as CORE_TIMEOUT_UNKNOWN and later only asks Core Banking for the
# status of the same transfer reference (core_trace_no). The demo turns on CORE_UNKNOWN_OUTCOME in
# the Simulator: Core books the transfer but answers after Saga has stopped waiting.
#
# The report shows every BFF response as an expectation written in this script, the actual result, and a
# verdict. It does not show stored data: the script gives the read-only query (scripts/demo/sql.sh)
# and the expected rows, so the reader can check the Saga database or the Simulator, which plays
# Core Banking and keeps its own records. The script runs the same queries silently and stops on a
# mismatch.
#
# Needs: local infrastructure and the three applications running
#   bash scripts/local/start-infra.sh && bash scripts/local/start-apps.sh
#
# Usage:
#   bash scripts/demo/06-core-unknown-outcome-recovery.sh [--record FILE] [--no-color] [--cleanup]
#
# Creates one new loan application and its disbursement transaction in the local database.
# Changes the Simulator fault switch and sets it back to NONE on exit.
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

disbursement_status() {
  saga_sql "SELECT execution_status FROM disbursement_transaction WHERE id = '$1'::uuid;"
}

# Verification block: the application status that Saga stores, behind a read through BFF.
#   verify_application_status STATUS "Thời điểm 1" "why"
verify_application_status() {
  expect_rows <<EOF
id|application_status|updated_at
${APPLICATION_ID}|$1|<thời điểm cập nhật hồ sơ>
EOF
  expect_why <<EOF
$3
EOF
  demo_verify saga "trạng thái hồ sơ trong Saga ở $2" \
    "SELECT id, application_status, updated_at FROM loan_application WHERE id = '${APPLICATION_ID}'"
}

# HH:MM:SS.mmm from a PostgreSQL timestamp such as "2026-11-30 10:38:56.780314+00".
clock_time() { printf '%s' "$1" | cut -c12-23; }

demo_title "Demo hệ thống xử lý khi Core Banking trả lời quá chậm"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Khách hàng có hồ sơ vay 50.000.000 VND đã được duyệt và đã ký hợp đồng, rồi yêu cầu giải ngân.
Saga thu phí, rồi gửi lệnh chuyển tiền sang Core Banking và chỉ chờ Core Banking trả lời 2 giây.
Core Banking thực hiện ngay nhưng 5 giây sau mới trả lời Saga. Hết 2 giây, Saga không biết Core Banking đã thực hiện hay chưa.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Coi hết giờ chờ là thất bại và báo khách hàng giải ngân không thành công.
  Thực tế tiền đã chuyển: hồ sơ ghi thất bại trong khi khách hàng đã nhận tiền.
Tự động gửi lại lệnh chuyển tiền (retry) cho chắc.
  Lệnh đầu đã thành công, nên khách hàng nhận tiền hai lần.
Gửi lại lệnh với mã tham chiếu mới.
  Core Banking không nhận ra đây là lệnh cũ, nên vẫn chuyển tiền lần hai.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
Saga ghi "chưa rõ kết quả" (CORE_TIMEOUT_UNKNOWN), không ghi thất bại. Khách hàng vẫn thấy "đang giải ngân".
Saga không gửi lại lệnh chuyển tiền, mà hỏi Core Banking trạng thái của chính lệnh đã gửi, bằng mã tham chiếu cũ.
Khi Core Banking xác nhận đã chuyển, Saga ghi hoàn tất cùng mã giao dịch Core Banking cấp.
Phía Core Banking chỉ có đúng một giao dịch cho lần giải ngân này.
EOF
demo_see_also "Tài liệu highlight Không đoán khi không biết" docs/highlights/unknown-outcome.md
demo_see_also "Tài liệu highlight Kiểm thử bằng lỗi có chủ đích" docs/highlights/fault-injection.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Chuẩn bị một hồ sơ đã được duyệt và đã ký hợp đồng.
Bật lỗi giả lập CORE_UNKNOWN_OUTCOME trên Simulator. Từ lúc này, Core Banking chuyển tiền ngay khi nhận lệnh nhưng 5 giây sau mới trả lời.
Thời điểm 1: gửi yêu cầu giải ngân tới BFF. Ngay khi Saga hết 2 giây chờ, đọc database của Saga và của Simulator.
  Hai bên lệch nhau: Saga chưa biết kết quả, còn Core Banking đã chuyển tiền.
Thời điểm 2: chờ tới khi hồ sơ được giải ngân, rồi đọc nhật ký của Simulator và đối chiếu lại hai database.
  Nhật ký cho thấy lệnh chuyển tiền chỉ được gửi một lần; mã giao dịch Saga lưu khớp với Core Banking.
EOF

require_apps
sim_fault NONE >/dev/null
login_customer

# ---------------------------------------------------------------------------
demo_section "Báo cáo kết quả và tiến trình demo"
demo_step --plain "Chuẩn bị"
demo_item "1. Script nộp một hồ sơ 50.000.000 VND, chờ hồ sơ được duyệt rồi ký hợp đồng bằng OTP \
(không in request)"

api_call GET /api/v1/dashboard --quiet
SETTLEMENT_ACCOUNT="$(json '.data.account.accountId')"
[[ -n "${SETTLEMENT_ACCOUNT}" ]] || demo_fail "Không đọc được tài khoản nhận tiền từ dashboard."
api_call POST /api/v1/documents --quiet \
  --form "file=@${INCOME_PROOF};type=application/pdf" \
  --form "documentType=INCOME_PROOF"
DOCUMENT_ID="$(json '.data.documentId')"
[[ -n "${DOCUMENT_ID}" ]] || demo_fail "Không upload được chứng từ thu nhập."
api_call POST /api/v1/loan-applications --quiet \
  --idempotency-key "$(new_uuid)" \
  --json "$(jq -cn \
    --argjson amount "${REQUESTED_AMOUNT}" \
    --arg account "${SETTLEMENT_ACCOUNT}" \
    --arg document "${DOCUMENT_ID}" \
    '{productCode: "CONSUMER_CASH_LOAN_V1", requestedAmount: $amount, termMonths: 24,
      loanPurpose: "Sửa nhà", settlementAccountId: $account,
      documents: [{documentId: $document, documentType: "INCOME_PROOF"}]}')"
[[ "${LAST_STATUS}" == 202 ]] || demo_fail "Không nộp được hồ sơ chuẩn bị (HTTP ${LAST_STATUS})."
APPLICATION_ID="$(json '.data.loanApplicationId')"
wait_for "hồ sơ chuẩn bị" 90 APPROVED customer_status "${APPLICATION_ID}" >/dev/null
api_call POST "/api/v1/loan-applications/${APPLICATION_ID}/contract-signatures" --quiet \
  --json "$(jq -cn --arg otp "${DEMO_OTP}" '{contractVersion: "1.0", otpCode: $otp}')"
[[ "${LAST_STATUS}" == 200 ]] || demo_fail "Không ký được hợp đồng của hồ sơ chuẩn bị."
demo_filled "${APPLICATION_ID}" "loanApplicationId của hồ sơ tạo ở phần Chuẩn bị"
demo_note "Hồ sơ đã sẵn sàng giải ngân. Mã hồ sơ (loanApplicationId): ${APPLICATION_ID}"

demo_filled "${DOCUMENT_ID}" "documentId trong response upload chứng từ ở phần Chuẩn bị"
expect_rows <<EOF
id|requested_amount|approved_amount|contract_signed|contract_version|document_id
${APPLICATION_ID}|${REQUESTED_AMOUNT}|${REQUESTED_AMOUNT}|t|1.0|${DOCUMENT_ID}
EOF
expect_why <<'EOF'
approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.
contract_signed t (true), contract_version 1.0: hợp đồng đã ký.
document_id: chứng từ thu nhập đã upload được gắn với hồ sơ.
EOF
demo_verify saga "hồ sơ chuẩn bị trong Saga" \
  "SELECT a.id, a.requested_amount, a.approved_amount, a.contract_signed, a.contract_version,
    d.document_id
  FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id
  WHERE a.id = '${APPLICATION_ID}'"

demo_item "2. Script bật lỗi giả lập CORE_UNKNOWN_OUTCOME trên Simulator"
sim_fault CORE_UNKNOWN_OUTCOME >/dev/null
demo_note "Lúc này Simulator ở trạng thái: Core Banking chuyển tiền ngay khi nhận lệnh, nhưng 5 giây \
sau mới trả lời."

expect_rows <<'EOF'
active_profile|updated_at
CORE_UNKNOWN_OUTCOME|<thời điểm script bật lỗi giả lập>
EOF
expect_why <<'EOF'
Simulator đọc active_profile mỗi khi nhận một lệnh.
CORE_UNKNOWN_OUTCOME: lệnh chuyển tiền được Core Banking thực hiện ngay, nhưng câu trả lời bị giữ 5 giây.
EOF
demo_verify simulator "lỗi giả lập đang bật trên Simulator" \
  "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"

# ---------------------------------------------------------------------------
demo_step "Core Banking chuyển tiền nhưng trả lời quá muộn"

expect_response 202 <<EOF
{
  "data": {
    "loanApplicationId": "${APPLICATION_ID}",
    "disbursementTransactionId": "<UUID do Saga tạo cho giao dịch giải ngân>",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "<thời điểm BFF nhận yêu cầu>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
EOF
expect_why <<'EOF'
202 Accepted: BFF đã nhận yêu cầu và chuyển sang Saga. Saga thu phí và chuyển tiền ở nền, nên BFF trả lời ngay, không chờ Core Banking.
applicationStatus DISBURSING: hồ sơ đang giải ngân.
disbursementTransactionId: mã giao dịch giải ngân trong Saga. Script dùng mã này để tra database ở dưới.
idempotencyReplayed false: đây là lần gửi đầu tiên của request này, không phải kết quả cũ được trả lại.
EOF
api_call POST "/api/v1/loan-applications/${APPLICATION_ID}/disbursements" \
  --idempotency-key "$(new_uuid)" --json "$(jq -cn --argjson amount "${REQUESTED_AMOUNT}" \
    '{approvedAmount: $amount}')"
DISBURSEMENT_ID="$(json '.data.disbursementTransactionId')"
DISBURSEMENT_CORRELATION_ID="$(json '.meta.correlationId')"
demo_filled "${DISBURSEMENT_ID}" "disbursementTransactionId trong response BFF trả về ở Thời điểm 1"
demo_filled "${DISBURSEMENT_CORRELATION_ID}" "meta.correlationId trong response BFF trả về ở Thời điểm 1"

demo_note "Script chờ worker của Saga gửi lệnh chuyển tiền và hết 2 giây chờ Core Banking. Trong lúc \
chờ, script đọc trạng thái giao dịch trong database của Saga mỗi 0,5 giây."
wait_for "trạng thái giao dịch giải ngân trong Saga" 30 CORE_TIMEOUT_UNKNOWN \
  disbursement_status "${DISBURSEMENT_ID}" >/dev/null

SAGA_TRANSACTION_SQL="SELECT execution_status, core_trace_no, core_reference_no, updated_at,
    next_attempt_at
  FROM disbursement_transaction WHERE id = '${DISBURSEMENT_ID}'"
expect_rows <<'EOF'
execution_status|core_trace_no|core_reference_no|updated_at|next_attempt_at
CORE_TIMEOUT_UNKNOWN|<UUID mã tham chiếu Saga tạo>||<thời điểm hết giờ chờ>|<thời điểm 5 giây sau updated_at>
EOF
expect_why <<'EOF'
execution_status CORE_TIMEOUT_UNKNOWN: Saga đã gửi lệnh chuyển tiền nhưng hết 2 giây không có câu trả lời, nên ghi "chưa rõ kết quả", không ghi thất bại (FAILED).
core_trace_no: mã tham chiếu Saga tự tạo và gửi kèm lệnh chuyển tiền. Saga sẽ dùng lại đúng mã này để hỏi Core Banking.
core_reference_no trống: đây là mã giao dịch Core Banking cấp khi trả lời. Saga chưa nhận được câu trả lời nên chưa có.
next_attempt_at: lúc worker xử lý tiếp giao dịch này.
EOF
demo_verify saga "giao dịch giải ngân trong Saga, ngay sau khi hết giờ chờ" \
  "${SAGA_TRANSACTION_SQL}"
CORE_TRACE_NO="$(verify_field 1 2)"
UNKNOWN_AT="$(verify_field 1 4)"
demo_filled "${CORE_TRACE_NO}" "core_trace_no của giao dịch trong Saga ở Thời điểm 1"

demo_note "Script đọc hồ sơ qua BFF, như khách hàng mở ứng dụng lúc này."
expect_response 200 <<EOF
{
  "data": {
    "loanApplicationId": "${APPLICATION_ID}",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": ${REQUESTED_AMOUNT},
    "approvedAmount": ${REQUESTED_AMOUNT},
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSING",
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
expect_why <<'EOF'
applicationStatus DISBURSING: Saga chưa biết kết quả, nên khách hàng vẫn thấy hồ sơ đang giải ngân, không thấy báo thất bại.
EOF
api_call GET "/api/v1/loan-applications/${APPLICATION_ID}"
verify_application_status DISBURSING "Thời điểm 1" \
  "application_status DISBURSING: Saga lưu đúng trạng thái mà BFF vừa trả về."

CORE_SQL="SELECT client_transaction_ref, host_transaction_id, transaction_status,
    transaction_amount, booked_at
  FROM simulator_core_transaction WHERE client_transaction_ref = '${CORE_TRACE_NO}'"
expect_rows <<EOF
client_transaction_ref|host_transaction_id|transaction_status|transaction_amount|booked_at
${CORE_TRACE_NO}|<mã giao dịch Core Banking cấp>|BOOKED|${REQUESTED_AMOUNT}|<thời điểm chuyển tiền xong>
EOF
expect_why <<'EOF'
client_transaction_ref là mã tham chiếu Saga gửi kèm lệnh (core_trace_no ở trên). Có dòng này nghĩa là Core Banking đã nhận lệnh.
transaction_status BOOKED: Core Banking đã chuyển tiền. Đây chính là điều Saga chưa biết.
host_transaction_id: mã giao dịch Core Banking cấp. Saga chỉ có mã này khi hỏi lại thành công.
booked_at sớm hơn updated_at của giao dịch trong Saga ở trên: tiền đã chuyển trước khi Saga hết giờ chờ.
EOF
demo_verify simulator "giao dịch phía Core Banking có mã tham chiếu Saga đã gửi" "${CORE_SQL}"
HOST_TRANSACTION_ID="$(verify_field 1 2)"
BOOKED_AT="$(verify_field 1 5)"
demo_filled "${HOST_TRANSACTION_ID}" "host_transaction_id phía Core Banking ở Thời điểm 1"
demo_filled "${BOOKED_AT}" "booked_at phía Core Banking ở Thời điểm 1"

# ---------------------------------------------------------------------------
demo_step "Saga hỏi lại trạng thái, không gửi lại lệnh chuyển tiền"
wait_for "trạng thái hồ sơ mà khách hàng thấy" 60 DISBURSED \
  customer_status "${APPLICATION_ID}" >/dev/null

expect_response 200 <<EOF
{
  "data": {
    "loanApplicationId": "${APPLICATION_ID}",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": ${REQUESTED_AMOUNT},
    "approvedAmount": ${REQUESTED_AMOUNT},
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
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
expect_why <<'EOF'
applicationStatus DISBURSED: hồ sơ chỉ chuyển sang đã giải ngân khi Saga ghi giao dịch giải ngân là COMPLETED.
EOF
api_call GET "/api/v1/loan-applications/${APPLICATION_ID}"
verify_application_status DISBURSED "Thời điểm 2" \
  "application_status DISBURSED: Saga lưu đúng trạng thái mà BFF vừa trả về."

expect_rows <<EOF
call_name|operation_id|result_status|recorded_at
FEE_COLLECT|<UUID của lệnh thu phí>|SUCCESS|<thời điểm thu phí>
CORE_POST|${CORE_TRACE_NO}|SUCCESS|<thời điểm nhận lệnh chuyển tiền>
CORE_STATUS_GET|${CORE_TRACE_NO}|SUCCESS|<thời điểm nhận lệnh hỏi trạng thái>
EOF
expect_why <<'EOF'
Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. Saga không ghi vào bảng này.
FEE_COLLECT: lệnh thu phí. Saga thu phí trước khi chuyển tiền.
CORE_POST: lệnh chuyển tiền. Chỉ có một dòng CORE_POST nghĩa là lệnh chuyển tiền chỉ được gửi một lần. SUCCESS vì Core Banking đã thực hiện, chỉ là câu trả lời tới Saga quá muộn.
CORE_STATUS_GET: lệnh hỏi trạng thái, chỉ đọc, không chuyển tiền. Cùng operation_id với CORE_POST nghĩa là Saga hỏi đúng lệnh đã gửi.
recorded_at của CORE_STATUS_GET cách CORE_POST khoảng 7 giây: 2 giây chờ, cộng 5 giây tới next_attempt_at.
EOF
demo_verify simulator "nhật ký các lệnh Simulator nhận được trong lần giải ngân này" \
  "SELECT call_name, operation_id, result_status, recorded_at
  FROM simulator_call_journal WHERE correlation_id = '${DISBURSEMENT_CORRELATION_ID}'
  ORDER BY recorded_at"
STATUS_GET_AT="$(verify_field 3 4)"

expect_rows <<EOF
execution_status|core_trace_no|core_reference_no|updated_at|next_attempt_at
COMPLETED|${CORE_TRACE_NO}|${HOST_TRANSACTION_ID}|<thời điểm hoàn tất>|
EOF
expect_why <<'EOF'
Cùng câu truy vấn với lần xác minh giao dịch trong Saga ở Thời điểm 1, chạy lại sau khi hồ sơ được giải ngân.
execution_status COMPLETED: Saga ghi hoàn tất sau khi Core Banking xác nhận đã chuyển tiền.
core_trace_no không đổi: Saga không tạo lệnh chuyển tiền mới.
core_reference_no bằng host_transaction_id phía Core Banking: Saga lưu đúng mã giao dịch Core Banking cấp.
next_attempt_at trống: giao dịch đã xong, worker không còn việc gì với nó.
EOF
demo_verify saga "giao dịch giải ngân trong Saga, sau khi hoàn tất" "${SAGA_TRANSACTION_SQL}"
COMPLETED_AT="$(verify_field 1 4)"

expect_rows <<EOF
client_transaction_ref|host_transaction_id|transaction_status|transaction_amount|booked_at
${CORE_TRACE_NO}|${HOST_TRANSACTION_ID}|BOOKED|${REQUESTED_AMOUNT}|${BOOKED_AT}
EOF
expect_why <<'EOF'
Cùng câu truy vấn với lần xác minh phía Core Banking ở Thời điểm 1, và kết quả giống hệt: vẫn một dòng, Core Banking không nhận thêm lệnh chuyển tiền nào.
EOF
demo_verify simulator "giao dịch phía Core Banking, sau khi hoàn tất" "${CORE_SQL}"

echo
demo_timeline "Dòng thời gian, ghép từ dữ liệu trong database của lần chạy này (giờ UTC):" \
  "$(clock_time "${BOOKED_AT}")|Core Banking (booked_at)|chuyển tiền xong, chưa trả lời Saga
$(clock_time "${UNKNOWN_AT}")|Saga (updated_at)|hết giờ chờ, ghi CORE_TIMEOUT_UNKNOWN
$(clock_time "${STATUS_GET_AT}")|nhật ký của Simulator (recorded_at)|Saga hỏi trạng thái (CORE_STATUS_GET)
$(clock_time "${COMPLETED_AT}")|Saga (updated_at)|ghi COMPLETED với mã của Core Banking"
sim_fault NONE >/dev/null

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Saga; Simulator|Core Banking, thu phí
== Chuẩn bị
note Script,Saga: Hồ sơ 50.000.000 VND đã được duyệt và đã ký hợp đồng
Script -> Simulator: Bật lỗi giả lập CORE_UNKNOWN_OUTCOME
== Thời điểm 1 · Core Banking chuyển tiền nhưng trả lời quá muộn
Script -> BFF: Yêu cầu giải ngân
BFF -> Saga: Chuyển yêu cầu giải ngân
Saga --> BFF: Đã nhận yêu cầu
BFF --> Script: 202, DISBURSING
Saga -> Simulator: Thu phí
Simulator --> Saga: Thu phí thành công
Saga -> Simulator: Lệnh chuyển tiền (core_trace_no)
note Simulator: Chuyển tiền ngay, ghi BOOKED
note Saga: Hết 2 giây không có trả lời, ghi CORE_TIMEOUT_UNKNOWN
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSING
BFF --> Script: 200, DISBURSING
Simulator --x Saga: Trả lời sau 5 giây, Saga đã ngừng chờ
== Thời điểm 2 · Saga hỏi lại trạng thái, không gửi lại lệnh chuyển tiền
Saga -> Simulator: Hỏi trạng thái (cùng core_trace_no)
Simulator --> Saga: BOOKED, host_transaction_id
note Saga: Ghi COMPLETED, lưu core_reference_no
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSED
BFF --> Script: 200, DISBURSED
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
Saga ghi "chưa rõ kết quả" (CORE_TIMEOUT_UNKNOWN), không ghi thất bại. Khách hàng vẫn thấy "đang giải ngân".
  Bằng chứng: xác minh giao dịch trong Saga và lần đọc hồ sơ qua BFF ở Thời điểm 1.
Saga không gửi lại lệnh chuyển tiền, mà hỏi trạng thái bằng mã tham chiếu cũ.
  Bằng chứng: nhật ký của Simulator ở Thời điểm 2 có một CORE_POST và một CORE_STATUS_GET, cùng operation_id.
Saga ghi hoàn tất cùng mã giao dịch Core Banking cấp.
  Bằng chứng: xác minh giao dịch trong Saga sau khi hoàn tất.
Phía Core Banking chỉ có đúng một giao dịch cho lần giải ngân này.
  Bằng chứng: xác minh phía Core Banking sau khi hoàn tất.
EOF
demo_note "Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên \
đều Đạt."

demo_done
