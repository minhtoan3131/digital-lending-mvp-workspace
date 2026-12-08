#!/usr/bin/env bash
#
# Idempotent submit: sending the same loan application again never creates a second one.
#
# A mobile app may send a request again after a timeout or a lost connection. The client puts a
# UUID v4 in X-Idempotency-Key. Saga stores one record per customer + operation + key, together
# with a hash of the request. The demo shows a safe replay, a key reused with different data,
# five parallel requests with one key, and requests that BFF rejects.
#
# The report shows every BFF response as an expectation written in this script, the actual result,
# and a verdict. It does not show stored data: the script gives the read-only query
# (scripts/demo/sql.sh) and the expected rows, so the reader can check the Saga database. The script
# runs the same queries silently and stops on a mismatch.
#
# Needs: local infrastructure and the three applications running
#   bash scripts/local/start-infra.sh && bash scripts/local/start-apps.sh
#
# Usage:
#   bash scripts/demo/02-idempotent-submit.sh [--record FILE] [--no-color] [--cleanup]
#
# Creates two new loan applications in the local database.
# Keeps that data so the checks in the report can be run again later. Delete it with
# scripts/demo/cleanup.sh, or pass --cleanup to delete it on exit.

set -euo pipefail

# shellcheck source=lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
demo_init "$@"

INCOME_PROOF="${DEMO_ROOT_DIR}/external-systems-simulator/src/test/resources/fixtures/dms/income-proof.pdf"
PARALLEL_REQUESTS=5

# Builds the submit body. The amount is the only value the demo changes.
submit_body() {
  jq -cn \
    --argjson amount "$1" \
    --arg account "${SETTLEMENT_ACCOUNT}" \
    --arg document "${DOCUMENT_ID}" \
    '{productCode: "CONSUMER_CASH_LOAN_V1", requestedAmount: $amount, termMonths: 24,
      loanPurpose: "Sửa nhà", settlementAccountId: $account,
      documents: [{documentId: $document, documentType: "INCOME_PROOF"}]}'
}

# The expected response of an accepted submission.
#   expect_accepted APPLICATION_ID SUBMITTED_AT REPLAYED
expect_accepted() {
  expect_response 202 <<EOF
{
  "data": {
    "loanApplicationId": "$1",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "$2"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": $3
  }
}
EOF
}

# The expected error response.
#   expect_error STATUS CODE MESSAGE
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
}

# Verification block, used after every operation: all applications that the run has created up to
# now, each with the idempotency record that points to it. The time limits keep the result the same
# when the reader runs the query later. Call expect_rows and expect_why first.
#   verify_applications "Thời điểm N"
verify_applications() {
  local checked_at
  checked_at="$(saga_sql "SELECT now();")"
  demo_filled "${checked_at}" "thời điểm ngay sau response ở $1, theo giờ của database"
  demo_verify saga "hồ sơ và bản ghi idempotency sau $1" \
    "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash
  FROM loan_application a
  LEFT JOIN idempotency_record r
    ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION'
  WHERE a.customer_subject = '${CUSTOMER_SUBJECT}'
    AND a.created_at BETWEEN '${RUN_STARTED_AT}' AND '${checked_at}'
  ORDER BY a.created_at"
}

# The expected rows of that query while only the first application exists.
expect_first_application_only() {
  expect_rows <<EOF
loan_application_id|requested_amount|idempotency_key|request_hash
${APPLICATION_ID}|50000000|${FIRST_KEY}|${FIRST_HASH}
EOF
}

# The expected rows after the parallel requests: one application per key.
expect_both_applications() {
  expect_rows <<EOF
loan_application_id|requested_amount|idempotency_key|request_hash
${APPLICATION_ID}|50000000|${FIRST_KEY}|${FIRST_HASH}
${PARALLEL_ID}|30000000|${PARALLEL_KEY}|${PARALLEL_HASH}
EOF
}

demo_title "Demo hệ thống xử lý khi ứng dụng gửi lại request nộp hồ sơ"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Khách hàng nộp hồ sơ vay trên ứng dụng di động.
Mạng chập chờn, ứng dụng không nhận được response nên gửi lại request. Có khi nhiều request giống nhau đến cùng lúc.
Mỗi lần nộp hồ sơ, ứng dụng gửi kèm một UUID v4 trong header X-Idempotency-Key. Khi gửi lại, ứng dụng dùng lại đúng key đó.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Cứ nhận được request là tạo một hồ sơ mới.
  Khách hàng có nhiều hồ sơ vay cho một lần nộp.
Kiểm tra key đã có chưa rồi mới ghi, database không có ràng buộc duy nhất.
  Các request đến cùng lúc đều thấy chưa có key, nên cùng tạo hồ sơ.
Chỉ so key, không so nội dung request.
  Request đổi số tiền vay nhận lại kết quả cũ, khách hàng tưởng số tiền mới đã được nhận.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
Gửi lại cùng key, cùng nội dung: nhận lại đúng hồ sơ cũ, được đánh dấu idempotencyReplayed true.
Cùng key nhưng khác nội dung: HTTP 409 IDEMPOTENCY_PAYLOAD_CONFLICT, hồ sơ cũ không đổi.
Nhiều request cùng key đến cùng lúc: chỉ một request tạo hồ sơ, tất cả nhận về cùng một hồ sơ.
Thiếu key, key không phải UUID v4 hoặc không có token: BFF từ chối, không tạo hồ sơ.
EOF
demo_see_also "Tài liệu highlight Idempotency" docs/highlights/idempotency.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Thời điểm 1: nộp hồ sơ 50.000.000 VND với một key mới.
Thời điểm 2: gửi lại đúng request đó.
Thời điểm 3: dùng lại key đó nhưng đổi số tiền thành 80.000.000 VND.
Thời điểm 4: gửi cùng lúc 5 request giống nhau với một key mới.
Thời điểm 5: gửi ba request sai.
Sau mỗi thao tác, đọc database của Saga để biết có những hồ sơ và bản ghi idempotency nào.
EOF

require_apps
sim_fault NONE >/dev/null
login_customer
CUSTOMER_SUBJECT="$(token_claim sub)"
RUN_STARTED_AT="$(cat "${DEMO_RUN_DIR}/started-at")"
demo_filled "${CUSTOMER_SUBJECT}" "claim sub trong token đăng nhập của khách hàng"
demo_filled "${RUN_STARTED_AT}" "thời điểm lần chạy demo bắt đầu, theo giờ của database"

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

# ---------------------------------------------------------------------------
demo_step "Nộp hồ sơ lần đầu"
FIRST_KEY="$(new_uuid)"
FIRST_BODY="$(submit_body 50000000)"
expect_accepted "<UUID của hồ sơ mới>" "<thời điểm nộp hồ sơ>" false
expect_why <<'EOF'
202 Accepted: hồ sơ đã được nhận, việc thẩm định chạy ở nền.
idempotencyReplayed false: đây là lần xử lý thật.
EOF
api_call POST /api/v1/loan-applications --idempotency-key "${FIRST_KEY}" --json "${FIRST_BODY}"
APPLICATION_ID="$(json '.data.loanApplicationId')"
SUBMITTED_AT="$(json '.data.submittedAt')"
demo_filled "${FIRST_KEY}" "X-Idempotency-Key script gửi ở Thời điểm 1"
demo_filled "${APPLICATION_ID}" "loanApplicationId trong response BFF trả về ở Thời điểm 1"
demo_filled "${SUBMITTED_AT}" "submittedAt trong response BFF trả về ở Thời điểm 1"

expect_rows <<EOF
loan_application_id|requested_amount|idempotency_key|request_hash
${APPLICATION_ID}|50000000|${FIRST_KEY}|<mã băm của nội dung request>
EOF
expect_why <<'EOF'
Có một hồ sơ, gắn với bản ghi idempotency của key vừa gửi.
request_hash: mã băm của nội dung request. Saga so mã này để biết request gửi lại có đổi nội dung hay không.
EOF
verify_applications "Thời điểm 1"
FIRST_HASH="$(verify_field 1 4)"
demo_filled "${FIRST_HASH}" "request_hash trong database của Saga ở Thời điểm 1"

# ---------------------------------------------------------------------------
demo_step "Gửi lại đúng request đó"
demo_note "Script gửi lại request, cùng key và cùng nội dung, như khi ứng dụng không nhận được \
response lần đầu."
expect_accepted "${APPLICATION_ID}" "${SUBMITTED_AT}" true
expect_why <<'EOF'
loanApplicationId và submittedAt giống lần đầu: Saga trả lại kết quả đã lưu, không tạo hồ sơ mới.
idempotencyReplayed true: đây là kết quả gửi lại.
applicationStatus PENDING_EVALUATION là trạng thái tại lúc nhận hồ sơ, được lưu cùng kết quả của lần đầu.
EOF
api_call POST /api/v1/loan-applications --idempotency-key "${FIRST_KEY}" --json "${FIRST_BODY}"

expect_first_application_only
expect_why <<'EOF'
Vẫn một dòng, giống Thời điểm 1: gửi lại không tạo hồ sơ mới và không tạo bản ghi idempotency mới.
EOF
verify_applications "Thời điểm 2"

# ---------------------------------------------------------------------------
demo_step "Dùng lại key cũ nhưng đổi số tiền vay"
demo_note "Script gửi lại với key của Thời điểm 1, số tiền vay đổi thành 80.000.000 VND."
expect_error 409 IDEMPOTENCY_PAYLOAD_CONFLICT "The idempotency key was used with different data"
expect_why <<'EOF'
409 Conflict: cùng key nhưng nội dung khác là lỗi của phía gửi.
retryable false: gửi lại y như vậy sẽ vẫn lỗi, ứng dụng phải dùng key mới.
EOF
api_call POST /api/v1/loan-applications --idempotency-key "${FIRST_KEY}" \
  --json "$(submit_body 80000000)"

expect_first_application_only
expect_why <<'EOF'
Vẫn một dòng: không có hồ sơ 80.000.000 nào được tạo.
requested_amount và request_hash không đổi: hồ sơ cũ và bản ghi idempotency không bị ghi đè.
EOF
verify_applications "Thời điểm 3"

# ---------------------------------------------------------------------------
demo_step "${PARALLEL_REQUESTS} request cùng key gửi đồng thời"
PARALLEL_KEY="$(new_uuid)"
submit_body 30000000 >"${DEMO_WORK_DIR}/parallel-body.json"
demo_note "Script gửi cùng lúc ${PARALLEL_REQUESTS} request POST /api/v1/loan-applications, số tiền \
vay 30.000.000 VND, cùng X-Idempotency-Key ${PARALLEL_KEY}."

for i in $(seq 1 "${PARALLEL_REQUESTS}"); do
  correlation_id="$(new_uuid)"
  demo_track_correlation "${correlation_id}"
  curl -sS --connect-timeout 3 --max-time 30 -X POST \
    --config "${DEMO_WORK_DIR}/auth.cfg" \
    -H "X-Correlation-ID: ${correlation_id}" \
    -H "X-Idempotency-Key: ${PARALLEL_KEY}" \
    -H 'Content-Type: application/json' \
    --data-binary "@${DEMO_WORK_DIR}/parallel-body.json" \
    -D "${DEMO_WORK_DIR}/parallel-${i}.headers" -o "${DEMO_WORK_DIR}/parallel-${i}.body" \
    -w '%{http_code}' "${BFF_URL}/api/v1/loan-applications" >"${DEMO_WORK_DIR}/parallel-${i}.status" &
done
wait

PARALLEL_ROWS=""
for i in $(seq 1 "${PARALLEL_REQUESTS}"); do
  status="$(cat "${DEMO_WORK_DIR}/parallel-${i}.status")"
  replayed="$(jq -r '.meta.idempotencyReplayed | if . == null then "-" else . end' "${DEMO_WORK_DIR}/parallel-${i}.body")"
  id="$(jq -r '.data.loanApplicationId // .error.code // "-"' "${DEMO_WORK_DIR}/parallel-${i}.body")"
  PARALLEL_ROWS+="${status}|${replayed}|${id}"$'\n'
done
# The request that did the work goes first, whichever of the parallel calls it was.
PARALLEL_ROWS="$(printf '%s' "${PARALLEL_ROWS}" | sort -s -t'|' -k2,2)"
PARALLEL_ID="$(printf '%s\n' "${PARALLEL_ROWS}" | awk -F'|' '$2 == "false" { print $3; exit }')"
[[ -n "${PARALLEL_ID}" ]] || demo_fail "Không có request nào được xử lý thật (idempotencyReplayed false)."
demo_filled "${PARALLEL_KEY}" "X-Idempotency-Key script gửi ở Thời điểm 4"
demo_filled "${PARALLEL_ID}" "loanApplicationId của request được xử lý thật ở Thời điểm 4"

expect_rows <<EOF
HTTP|idempotencyReplayed|loanApplicationId
202|false|${PARALLEL_ID}
$(for ((i = 1; i < PARALLEL_REQUESTS; i++)); do echo "202|true|${PARALLEL_ID}"; done)
EOF
expect_why <<'EOF'
Cả 5 request đều nhận 202.
Đúng một dòng idempotencyReplayed false: chỉ một request tạo hồ sơ.
Cả 5 dòng cùng một loanApplicationId: các request còn lại nhận lại hồ sơ đó.
Bảng xếp request được xử lý thật lên đầu. Request nào được xử lý thật thay đổi giữa các lần chạy.
EOF
demo_compare_table "Kết quả của ${PARALLEL_REQUESTS} request" "${PARALLEL_ROWS}"

expect_rows <<EOF
loan_application_id|requested_amount|idempotency_key|request_hash
${APPLICATION_ID}|50000000|${FIRST_KEY}|${FIRST_HASH}
${PARALLEL_ID}|30000000|${PARALLEL_KEY}|<mã băm của nội dung request>
EOF
expect_why <<'EOF'
Chỉ thêm một dòng: 5 request cùng key tạo đúng một hồ sơ.
Ràng buộc UNIQUE (khách hàng, thao tác, key) trong database chỉ cho một request ghi được bản ghi idempotency.
EOF
verify_applications "Thời điểm 4"
PARALLEL_HASH="$(verify_field 2 4)"
demo_filled "${PARALLEL_HASH}" "request_hash của key dùng cho 5 request ở Thời điểm 4"

# ---------------------------------------------------------------------------
demo_step "Request sai bị BFF từ chối"
demo_item "1. Script gửi request không có X-Idempotency-Key"
expect_error 400 IDEMPOTENCY_KEY_REQUIRED "The idempotency key is required"
api_call POST /api/v1/loan-applications --json "${FIRST_BODY}"
expect_both_applications
expect_why <<'EOF'
Vẫn hai dòng, giống Thời điểm 4: request thiếu key không tạo hồ sơ.
EOF
verify_applications "Thời điểm 5, request thiếu key"

demo_item "2. Script gửi key không phải UUID v4"
expect_error 400 IDEMPOTENCY_KEY_INVALID "The idempotency key is invalid"
api_call POST /api/v1/loan-applications --idempotency-key "order-12345" --json "${FIRST_BODY}"
expect_both_applications
expect_why <<'EOF'
Vẫn hai dòng: request có key sai định dạng không tạo hồ sơ.
EOF
verify_applications "Thời điểm 5, key không phải UUID v4"

demo_item "3. Script gửi request không có token đăng nhập"
expect_error 401 UNAUTHORIZED "Authentication is required"
api_call POST /api/v1/loan-applications --no-auth \
  --idempotency-key "$(new_uuid)" --json "${FIRST_BODY}"
expect_both_applications
expect_why <<'EOF'
Vẫn hai dòng: request không có token không tạo hồ sơ.
EOF
verify_applications "Thời điểm 5, request không có token"

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Saga
== Chuẩn bị
note Script,BFF: Đọc tài khoản nhận tiền, upload chứng từ thu nhập
== Thời điểm 1 · Nộp hồ sơ lần đầu
Script -> BFF: Nộp hồ sơ 50.000.000 VND, key mới
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
note Saga: Tạo hồ sơ, lưu bản ghi idempotency
Saga --> BFF: Hồ sơ mới
BFF --> Script: 202, idempotencyReplayed false
== Thời điểm 2 · Gửi lại đúng request đó
Script -> BFF: Cùng key, cùng nội dung
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
Saga --> BFF: Kết quả đã lưu
BFF --> Script: 202, idempotencyReplayed true
== Thời điểm 3 · Dùng lại key cũ nhưng đổi số tiền vay
Script -> BFF: Cùng key, 80.000.000 VND
BFF -> Saga: Chuyển yêu cầu nộp hồ sơ
note Saga: Mã băm khác với bản ghi đã lưu
Saga --> BFF: Từ chối
BFF --> Script: 409, IDEMPOTENCY_PAYLOAD_CONFLICT
== Thời điểm 4 · 5 request cùng key gửi đồng thời
Script -> BFF: 5 request cùng lúc, key mới
BFF -> Saga: Chuyển 5 yêu cầu nộp hồ sơ
note Saga: Một request tạo hồ sơ, 4 request đọc kết quả đó
Saga --> BFF: Cùng một hồ sơ
BFF --> Script: 5 response 202
== Thời điểm 5 · Request sai bị BFF từ chối
Script -> BFF: Thiếu key
BFF --> Script: 400, IDEMPOTENCY_KEY_REQUIRED
Script -> BFF: Key không phải UUID v4
BFF --> Script: 400, IDEMPOTENCY_KEY_INVALID
Script -> BFF: Không có token
BFF --> Script: 401, UNAUTHORIZED
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
Gửi lại cùng key, cùng nội dung: nhận lại đúng hồ sơ cũ, được đánh dấu idempotencyReplayed true.
  Bằng chứng: response và xác minh ở Thời điểm 2.
Cùng key nhưng khác nội dung: HTTP 409 IDEMPOTENCY_PAYLOAD_CONFLICT, hồ sơ cũ không đổi.
  Bằng chứng: response và xác minh ở Thời điểm 3.
Nhiều request cùng key đến cùng lúc: chỉ một request tạo hồ sơ, tất cả nhận về cùng một hồ sơ.
  Bằng chứng: bảng kết quả 5 request và xác minh ở Thời điểm 4.
Thiếu key, key không phải UUID v4 hoặc không có token: BFF từ chối, không tạo hồ sơ.
  Bằng chứng: ba response và ba xác minh ở Thời điểm 5.
EOF
demo_note "Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên \
đều Đạt."

demo_done
