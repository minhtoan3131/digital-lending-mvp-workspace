#!/usr/bin/env bash
#
# Trình diễn hoàn phí khi Core Banking từ chối chuyển tiền vì tài khoản nhận đã đóng.
#
# Khởi động hạ tầng local và ba ứng dụng trước khi chạy demo.
# Cách chạy: scripts/demo/07-core-rejection-fee-refund.sh [--record FILE] [--report FILE] [--no-color] [--cleanup]

set -euo pipefail

# shellcheck source=lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
demo_init "$@"

INCOME_PROOF="${DEMO_ROOT_DIR}/external-systems-simulator/src/test/resources/fixtures/dms/income-proof.pdf"
REQUESTED_AMOUNT=50000000

customer_status() {
  api_call GET "/api/v1/loan-applications/$1" --quiet
  json '.data.applicationStatus'
}

demo_title "Demo hoàn phí khi Core Banking từ chối chuyển tiền"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Khách hàng có hồ sơ vay 50.000.000 VND đã được duyệt và đã ký hợp đồng, rồi yêu cầu giải ngân.
Saga thu phí xong và gửi lệnh chuyển tiền. Core Banking từ chối vì tài khoản nhận đã đóng.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Bỏ qua bước hoàn phí, khiến khách chịu phí cho lần giải ngân thất bại.
Hoàn phí lần nữa bằng mã mới khi chưa nhận được phản hồi, khiến cùng khoản phí được hoàn hai lần.
Coi HTTP 4xx hoặc timeout là từ chối dứt khoát, rồi hoàn phí dù tiền có thể đã chuyển.
Báo giải ngân thất bại trước khi trả lại phí cho khách.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
Saga chỉ coi Core Banking từ chối dứt khoát khi phản hồi thành công có REJECTED, đúng mã lệnh đã gửi và mã từ chối hợp lệ. Khi chưa rõ kết quả, Saga hỏi trạng thái của chính lệnh cũ.
Saga lưu một mã hoàn phí cho khoản phí đã thu và dùng lại mã đó nếu phải thử lại. Simulator chỉ ghi nhận một lần hoàn cho mỗi khoản phí.
Saga gọi dịch vụ hoàn phí ngoài transaction của database. Trong lúc chờ xác nhận hoàn phí, hồ sơ vẫn DISBURSING.
Sau khi phí được hoàn, Saga ghi FAILED cho giao dịch và DISBURSEMENT_FAILED cho hồ sơ trong cùng transaction.
EOF
demo_see_also "Tài liệu highlight Saga bù trừ" docs/highlights/saga-compensation.md
demo_see_also "Tài liệu highlight Kiểm thử bằng lỗi có chủ đích" docs/highlights/fault-injection.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Chuẩn bị một hồ sơ đã được duyệt và đã ký hợp đồng.
Bật CORE_REJECTED trên Simulator để Core Banking từ chối lệnh chuyển tiền mới.
Gửi yêu cầu giải ngân đến BFF và chờ khách hàng thấy hồ sơ DISBURSEMENT_FAILED.
Đối chiếu mã giao dịch, khoản phí và khoản hoàn giữa hai database. Đếm các lời gọi trong nhật ký của Simulator.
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

demo_item "2. Script bật lỗi giả lập CORE_REJECTED trên Simulator"
sim_fault CORE_REJECTED >/dev/null

expect_rows <<'EOF'
active_profile|updated_at
CORE_REJECTED|<thời điểm script bật lỗi giả lập>
EOF
expect_why <<'EOF'
CORE_REJECTED: Core Banking lưu kết quả từ chối cho lệnh chuyển tiền mới và trả HTTP 200 với REJECTED và mã ACCOUNT_CLOSED.
EOF
demo_verify simulator "lỗi giả lập đang bật trên Simulator" \
  "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"

# ---------------------------------------------------------------------------
demo_step "Gửi yêu cầu giải ngân qua BFF"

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
202 Accepted: BFF đã nhận yêu cầu và chuyển sang Saga. Saga xử lý giải ngân ở nền, nên BFF trả lời ngay.
applicationStatus DISBURSING: hồ sơ đang giải ngân.
disbursementTransactionId: mã giao dịch giải ngân trong Saga. Script dùng mã này để tra database ở dưới.
idempotencyReplayed false: đây là lần gửi đầu tiên của request này, không phải kết quả cũ được trả lại.
EOF
api_call POST "/api/v1/loan-applications/${APPLICATION_ID}/disbursements" \
  --idempotency-key "$(new_uuid)" --json "$(jq -cn --argjson amount "${REQUESTED_AMOUNT}" \
    '{approvedAmount: $amount}')"
DISBURSEMENT_ID="$(json '.data.disbursementTransactionId')"
DISBURSEMENT_CORRELATION_ID="$(json '.meta.correlationId')"
demo_filled "${DISBURSEMENT_ID}" "disbursementTransactionId trong phản hồi xác nhận giải ngân"
demo_filled "${DISBURSEMENT_CORRELATION_ID}" "meta.correlationId trong phản hồi xác nhận giải ngân"

# ---------------------------------------------------------------------------
demo_step "Đọc kết quả giải ngân sau khi hoàn phí"

wait_for "hồ sơ chuyển sang DISBURSEMENT_FAILED" 60 DISBURSEMENT_FAILED \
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
    "applicationStatus": "DISBURSEMENT_FAILED",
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
applicationStatus DISBURSEMENT_FAILED: khách hàng thấy kết quả giải ngân thất bại sau khi hoàn phí.
disbursementTransactionId khớp với mã trong phản hồi xác nhận giải ngân.
EOF
api_call GET "/api/v1/loan-applications/${APPLICATION_ID}"

expect_rows <<'EOF'
application_status|execution_status|failure_reason|fee_operation_id|fee_transaction_ref|core_trace_no|core_rejection_code|refund_operation_id|fee_refund_ref
DISBURSEMENT_FAILED|FAILED|CORE_REJECTED_FEE_REFUNDED|<UUID lệnh thu phí>|<mã giao dịch thu phí>|<UUID lệnh chuyển tiền>|ACCOUNT_CLOSED|<UUID lệnh hoàn phí>|<mã giao dịch hoàn phí>
EOF
expect_why <<'EOF'
Saga lưu DISBURSEMENT_FAILED cho hồ sơ và FAILED cho giao dịch trong cùng transaction sau khi đã có fee_refund_ref.
core_rejection_code ACCOUNT_CLOSED: Core Banking từ chối vì tài khoản nhận đã đóng.
fee_operation_id và fee_transaction_ref nhận diện khoản phí đã thu. refund_operation_id nhận diện lệnh hoàn phí, còn fee_refund_ref là mã kết quả do dịch vụ phí cấp.
EOF
demo_verify saga "hồ sơ và giao dịch giải ngân trong Saga" \
  "SELECT a.application_status, t.execution_status, t.failure_reason, t.fee_operation_id,
    t.fee_transaction_ref, t.core_trace_no, t.core_rejection_code, t.refund_operation_id,
    t.fee_refund_ref
  FROM disbursement_transaction t JOIN loan_application a ON a.id = t.loan_application_id
  WHERE t.id = '${DISBURSEMENT_ID}' AND a.id = '${APPLICATION_ID}'"

FEE_OPERATION_ID="$(verify_field 1 4)"
FEE_TRANSACTION_REF="$(verify_field 1 5)"
CORE_TRACE_NO="$(verify_field 1 6)"
REFUND_OPERATION_ID="$(verify_field 1 8)"
FEE_REFUND_REF="$(verify_field 1 9)"
demo_filled "${FEE_OPERATION_ID}" "fee_operation_id từ giao dịch Saga"
demo_filled "${FEE_TRANSACTION_REF}" "fee_transaction_ref từ giao dịch Saga"
demo_filled "${CORE_TRACE_NO}" "core_trace_no từ giao dịch Saga"
demo_filled "${REFUND_OPERATION_ID}" "refund_operation_id từ giao dịch Saga"
demo_filled "${FEE_REFUND_REF}" "fee_refund_ref từ giao dịch Saga"

# ---------------------------------------------------------------------------
demo_step "Đối chiếu dữ liệu từ Core Banking và dịch vụ phí"

expect_rows <<EOF
client_transaction_ref|transaction_status|rejection_code|transaction_amount|host_transaction_id|booked_at
${CORE_TRACE_NO}|REJECTED|ACCOUNT_CLOSED|${REQUESTED_AMOUNT}||
EOF
expect_why <<'EOF'
Core Banking lưu đúng một dòng REJECTED với client_transaction_ref khớp core_trace_no của Saga.
host_transaction_id và booked_at trống vì Core Banking đã từ chối lệnh, nên không có giao dịch hạch toán.
EOF
demo_verify simulator "lệnh chuyển tiền bị từ chối trong Core Banking" \
  "SELECT client_transaction_ref, transaction_status, rejection_code, transaction_amount,
    host_transaction_id, booked_at
  FROM simulator_core_transaction WHERE client_transaction_ref = '${CORE_TRACE_NO}'"

expect_rows <<EOF
fee_operation_id|outcome|transaction_reference|refund_operation_id|refund_reference|same_amount|currency
${FEE_OPERATION_ID}|COLLECTED|${FEE_TRANSACTION_REF}|${REFUND_OPERATION_ID}|${FEE_REFUND_REF}|t|VND
EOF
expect_why <<'EOF'
Truy vấn theo mã thu phí gốc để kiểm tra chỉ có một dòng hoàn phí cho khoản đó.
transaction_reference và refund_reference khớp với fee_transaction_ref và fee_refund_ref trong Saga.
same_amount t (true): số tiền hoàn bằng số tiền đã thu. Hai khoản đều có đơn vị VND.
EOF
demo_verify simulator "khoản hoàn phí ứng với đúng khoản phí đã thu" \
  "SELECT f.fee_operation_id, f.outcome, f.transaction_reference, r.refund_operation_id,
    r.refund_reference, (r.refund_amount = f.fee_amount AND r.currency = f.currency) AS same_amount,
    r.currency
  FROM simulator_fee_refund r JOIN simulator_fee_operation f ON f.fee_operation_id = r.fee_operation_id
  WHERE r.fee_operation_id = '${FEE_OPERATION_ID}' AND r.application_reference = '${APPLICATION_ID}'"

expect_rows <<EOF
call_name|operation_id|result_status|recorded_at
FEE_COLLECT|${FEE_OPERATION_ID}|SUCCESS|<thời điểm thu phí>
CORE_POST|${CORE_TRACE_NO}|REJECTED|<thời điểm Core Banking từ chối>
FEE_REFUND|${REFUND_OPERATION_ID}|SUCCESS|<thời điểm hoàn phí>
EOF
expect_why <<'EOF'
Simulator ghi nhật ký ở phía nhận lệnh. Cùng correlation_id có đúng ba lời gọi theo thứ tự: thu phí, gửi lệnh chuyển tiền, hoàn phí.
Chỉ có một CORE_POST và một FEE_REFUND. Mỗi operation_id khớp với mã tương ứng của Saga.
EOF
demo_verify simulator "nhật ký các lời gọi của lần giải ngân" \
  "SELECT call_name, operation_id, result_status, recorded_at
  FROM simulator_call_journal WHERE correlation_id = '${DISBURSEMENT_CORRELATION_ID}'
  ORDER BY recorded_at"

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Saga; Simulator|Core Banking, dịch vụ phí
== Chuẩn bị
note Script,Saga: Hồ sơ 50.000.000 VND đã được duyệt và đã ký hợp đồng
Script -> Simulator: Bật CORE_REJECTED
== Gửi yêu cầu giải ngân
Script -> BFF: Yêu cầu giải ngân
BFF -> Saga: Chuyển yêu cầu giải ngân
Saga --> BFF: Đã nhận yêu cầu
BFF --> Script: 202, DISBURSING
== Core Banking từ chối, Saga hoàn phí
Saga -> Simulator: Thu phí (fee_operation_id)
Simulator --> Saga: Thu phí thành công
Saga -> Simulator: Gửi lệnh chuyển tiền (core_trace_no)
Simulator --> Saga: HTTP 200, REJECTED, ACCOUNT_CLOSED
note Saga: Lưu FEE_REFUNDING và refund_operation_id, hồ sơ vẫn DISBURSING
Saga -> Simulator: Hoàn phí (refund_operation_id)
Simulator --> Saga: Hoàn phí thành công, trả refund_reference
note Saga: Ghi giao dịch FAILED và hồ sơ DISBURSEMENT_FAILED trong cùng transaction
== Đọc kết quả
Script -> BFF: Đọc hồ sơ
BFF -> Saga: Đọc hồ sơ
Saga --> BFF: DISBURSEMENT_FAILED
BFF --> Script: 200, DISBURSEMENT_FAILED
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
Core Banking từ chối lệnh chuyển tiền vì tài khoản nhận đã đóng.
  Bằng chứng: Core Banking lưu REJECTED, ACCOUNT_CLOSED và cùng mã lệnh với Saga.
Saga gửi lệnh chuyển tiền một lần và hoàn đúng số phí đã thu một lần.
  Bằng chứng: nhật ký có đúng một FEE_COLLECT, một CORE_POST và một FEE_REFUND. Bản ghi hoàn phí khớp mã và số tiền của khoản đã thu.
Giao dịch kết thúc là FAILED với lý do CORE_REJECTED_FEE_REFUNDED. Khách hàng đọc được DISBURSEMENT_FAILED qua BFF.
  Bằng chứng: hồ sơ và giao dịch trong Saga có trạng thái kết thúc, kèm mã hoàn phí khớp với Simulator.
EOF

demo_done

demo_section "Ngoài phạm vi của kịch bản demo này"
demo_list "Các tình huống và nội dung không được trình diễn" <<'EOF'
Nếu hoàn phí chưa được xác nhận và còn trong thời hạn tự xử lý, Saga thử lại với cùng mã hoàn phí. Quá hạn hoặc dịch vụ phí từ chối chính yêu cầu hoàn phí thì Saga gắn cờ chờ người vận hành, giữ giao dịch ở FEE_REFUNDING và hồ sơ ở DISBURSING.
Nếu kết quả chuyển tiền vẫn chưa rõ sau thời hạn đối soát, Saga gắn cờ CORE_OUTCOME_UNRESOLVED. Giao dịch giữ CORE_TIMEOUT_UNKNOWN, hồ sơ vẫn DISBURSING và worker dừng xử lý tự động giao dịch đó.
Gửi thông báo riêng cho khách hàng. Khách hàng xem trạng thái qua API hồ sơ hiện có của BFF.
Mở rộng API của BFF. Demo sử dụng các trường hiện có, gồm applicationStatus và disbursementTransactionId.
Dùng Redis, bảng outbox riêng hoặc hệ thống trung chuyển thông điệp (message broker).
EOF
demo_see_also "Cách xử lý khi hoàn phí chưa được xác nhận" docs/highlights/saga-compensation.md
demo_see_also "Cách xử lý khi quá hạn đối soát Core Banking" docs/highlights/unknown-outcome.md
