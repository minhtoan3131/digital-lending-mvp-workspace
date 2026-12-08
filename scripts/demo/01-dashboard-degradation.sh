#!/usr/bin/env bash
#
# Dashboard degradation: the dashboard still works when one backing system is down.
#
# The dashboard needs two systems: CRM for the customer name and Core Banking for the account
# balance. The demo loads the dashboard three times: with both systems healthy, with CRM down and
# with the Core balance down. The screen must still load (HTTP 200) and must say clearly which part
# is missing. A missing balance is null with status UNAVAILABLE, never 0.
#
# The report shows every BFF response as an expectation written in this script, the actual result, and a
# verdict. It does not show the calls that BFF sends to CRM and Core Banking: the script gives the
# read-only query (scripts/demo/sql.sh) and the expected rows, so the reader can check the call
# journal of the Simulator, which plays both systems. The script runs the same queries silently and
# stops on a mismatch.
#
# Needs: local infrastructure and the three applications running
#   bash scripts/local/start-infra.sh && bash scripts/local/start-apps.sh
#
# Usage:
#   bash scripts/demo/01-dashboard-degradation.sh [--record FILE] [--no-color] [--cleanup]
#
# Changes the Simulator fault switch and sets it back to NONE on exit. Creates no business data.

set -euo pipefail

# shellcheck source=lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
demo_init "$@"

# Loads the dashboard and keeps the correlation ID of that request in DASHBOARD_CORRELATION_ID.
#   load_dashboard "Thời điểm 1"
load_dashboard() {
  api_call GET /api/v1/dashboard
  DASHBOARD_CORRELATION_ID="$(json '.meta.correlationId')"
  demo_filled "${DASHBOARD_CORRELATION_ID}" "meta.correlationId trong response BFF trả về ở $1"
}

# Verification block: the calls that the Simulator received for the last dashboard request.
#   verify_journal "label"      (call expect_rows and expect_why first)
verify_journal() {
  demo_verify simulator "$1" \
    "SELECT call_name, result_status, recorded_at
  FROM simulator_call_journal WHERE correlation_id = '${DASHBOARD_CORRELATION_ID}'
  ORDER BY recorded_at"
}

# Verification block: the fault that is on in the Simulator right now.
#   verify_fault PROFILE "Thời điểm 2"
verify_fault() {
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

# The expected dashboard response. Only the greeting and the balance differ between the moments.
#   expect_dashboard GREETING GREETING_STATUS BALANCE_STATUS BALANCE
expect_dashboard() {
  expect_response 200 <<EOF
{
  "data": {
    "greeting": {
      "text": "$1",
      "sourceStatus": "$2"
    },
    "account": {
      "accountId": "ACC-000001",
      "balanceStatus": "$3",
      "availableBalance": $4,
      "currency": "VND"
    }
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
EOF
}

demo_title "Demo hệ thống xử lý khi CRM hoặc Core Banking gặp lỗi"
demo_legend

demo_list "Kịch bản tình huống" <<'EOF'
Khách hàng mở màn hình chính (dashboard) của ứng dụng.
BFF lấy tên khách hàng từ CRM và số dư tài khoản từ Core Banking để trả về dashboard.
Một trong hai hệ thống gặp lỗi và không trả được dữ liệu.
EOF

demo_list "Xử lý sai thường gặp" <<'EOF'
Một hệ thống lỗi thì trả lỗi cho cả dashboard.
  Khách hàng không xem được gì, dù hệ thống còn lại vẫn trả được dữ liệu.
Không lấy được số dư thì trả về 0.
  Khách hàng hiểu là tài khoản đã hết tiền.
Gọi lại liên tục hệ thống đang lỗi.
  Khách hàng phải chờ lâu hơn, còn hệ thống đang lỗi nhận thêm request.
EOF

demo_list "Xử lý đúng (kỳ vọng)" <<'EOF'
Dashboard vẫn trả về HTTP 200, phần dữ liệu lấy được vẫn hiển thị.
CRM lỗi: BFF trả lời chào chung "Dear customer" và đánh dấu sourceStatus FALLBACK.
Core Banking không trả được số dư: availableBalance là null với balanceStatus UNAVAILABLE, không phải 0.
Trong một lần mở dashboard, BFF chỉ gọi hệ thống đang lỗi đúng một lần.
EOF
demo_see_also "Tài liệu highlight Kiểm thử bằng lỗi có chủ đích" docs/highlights/fault-injection.md

demo_list --numbered "Tổng quan cách làm của script" <<'EOF'
Thời điểm 1: mở dashboard khi cả hai hệ thống bình thường, để có kết quả đối chiếu.
Thời điểm 2: bật lỗi giả lập CRM_UNAVAILABLE trên Simulator, rồi mở dashboard.
Thời điểm 3: bật lỗi giả lập CORE_BALANCE_UNAVAILABLE trên Simulator, rồi mở dashboard.
Ở mỗi thời điểm, đối chiếu response của BFF và nhật ký các lệnh mà Simulator nhận được.
EOF

require_apps
sim_fault NONE >/dev/null
login_customer

# ---------------------------------------------------------------------------
demo_section "Báo cáo kết quả và tiến trình demo"
demo_step "Cả hai hệ thống hoạt động bình thường"

expect_dashboard "Hello Nguyễn Văn A" AVAILABLE AVAILABLE 25000000
expect_why <<'EOF'
greeting.text có tên khách hàng lấy từ CRM, sourceStatus AVAILABLE.
account.availableBalance là số dư lấy từ Core Banking, balanceStatus AVAILABLE.
EOF
load_dashboard "Thời điểm 1"

expect_rows <<'EOF'
call_name|result_status|recorded_at
CRM_GET|SUCCESS|<thời điểm CRM nhận lệnh>
CORE_BALANCE_GET|SUCCESS|<thời điểm Core Banking nhận lệnh>
EOF
expect_why <<'EOF'
Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. BFF không ghi vào bảng này.
CRM_GET: lệnh lấy thông tin khách hàng từ CRM.
CORE_BALANCE_GET: lệnh lấy số dư từ Core Banking.
EOF
verify_journal "các lệnh Simulator nhận được ở Thời điểm 1"

# ---------------------------------------------------------------------------
demo_step "CRM gặp lỗi"
sim_fault CRM_UNAVAILABLE >/dev/null
demo_note "Script bật lỗi giả lập CRM_UNAVAILABLE trên Simulator. Lúc này CRM trả lỗi HTTP 503."
verify_fault CRM_UNAVAILABLE "Thời điểm 2"

expect_dashboard "Dear customer" FALLBACK AVAILABLE 25000000
expect_why <<'EOF'
HTTP 200: dashboard vẫn mở được khi CRM lỗi.
greeting.text là lời chào chung, sourceStatus FALLBACK: ứng dụng biết đây không phải tên lấy từ CRM.
Số dư vẫn hiển thị vì Core Banking bình thường.
EOF
load_dashboard "Thời điểm 2"
sim_fault NONE >/dev/null

expect_rows <<'EOF'
call_name|result_status|recorded_at
CRM_GET|UNAVAILABLE|<thời điểm CRM nhận lệnh>
CORE_BALANCE_GET|SUCCESS|<thời điểm Core Banking nhận lệnh>
EOF
expect_why <<'EOF'
Chỉ có một dòng CRM_GET: BFF gọi CRM đúng một lần, không gọi lại.
CORE_BALANCE_GET vẫn được gọi sau khi CRM lỗi.
EOF
verify_journal "các lệnh Simulator nhận được ở Thời điểm 2"

# ---------------------------------------------------------------------------
demo_step "Core Banking không trả được số dư"
sim_fault CORE_BALANCE_UNAVAILABLE >/dev/null
demo_note "Script bật lỗi giả lập CORE_BALANCE_UNAVAILABLE trên Simulator. Lúc này Core Banking trả \
lỗi HTTP 503 khi được hỏi số dư."
verify_fault CORE_BALANCE_UNAVAILABLE "Thời điểm 3"

expect_dashboard "Hello Nguyễn Văn A" AVAILABLE UNAVAILABLE null
expect_why <<'EOF'
HTTP 200: dashboard vẫn mở được khi không lấy được số dư.
availableBalance null, balanceStatus UNAVAILABLE: BFF không đoán số dư và không trả 0.
Tên khách hàng vẫn hiển thị vì CRM bình thường.
EOF
load_dashboard "Thời điểm 3"
sim_fault NONE >/dev/null

expect_rows <<'EOF'
call_name|result_status|recorded_at
CRM_GET|SUCCESS|<thời điểm CRM nhận lệnh>
CORE_BALANCE_GET|UNAVAILABLE|<thời điểm Core Banking nhận lệnh>
EOF
expect_why <<'EOF'
Chỉ có một dòng CORE_BALANCE_GET: BFF gọi Core Banking đúng một lần, không gọi lại.
EOF
verify_journal "các lệnh Simulator nhận được ở Thời điểm 3"

# ---------------------------------------------------------------------------
demo_sequence "Sơ đồ tuần tự của demo" <<'EOF'
participants: Script|ứng dụng di động; BFF; Simulator|CRM, Core Banking
== Thời điểm 1 · Cả hai hệ thống hoạt động bình thường
Script -> BFF: Mở dashboard
BFF -> Simulator: Lấy thông tin khách hàng (CRM_GET)
Simulator --> BFF: Tên khách hàng
BFF -> Simulator: Lấy số dư (CORE_BALANCE_GET)
Simulator --> BFF: Số dư 25.000.000 VND
BFF --> Script: 200, AVAILABLE
== Thời điểm 2 · CRM gặp lỗi
Script -> Simulator: Bật lỗi giả lập CRM_UNAVAILABLE
Script -> BFF: Mở dashboard
BFF -> Simulator: Lấy thông tin khách hàng (CRM_GET)
Simulator --> BFF: Lỗi 503
BFF -> Simulator: Lấy số dư (CORE_BALANCE_GET)
Simulator --> BFF: Số dư 25.000.000 VND
BFF --> Script: 200, lời chào FALLBACK
== Thời điểm 3 · Core Banking không trả được số dư
Script -> Simulator: Bật lỗi giả lập CORE_BALANCE_UNAVAILABLE
Script -> BFF: Mở dashboard
BFF -> Simulator: Lấy thông tin khách hàng (CRM_GET)
Simulator --> BFF: Tên khách hàng
BFF -> Simulator: Lấy số dư (CORE_BALANCE_GET)
Simulator --> BFF: Lỗi 503
BFF --> Script: 200, số dư UNAVAILABLE
EOF

# ---------------------------------------------------------------------------
demo_section "Kết luận"
demo_list "Đối chiếu với phần Xử lý đúng (kỳ vọng)" <<'EOF'
Dashboard vẫn trả về HTTP 200, phần dữ liệu lấy được vẫn hiển thị.
  Bằng chứng: response ở Thời điểm 2 và Thời điểm 3.
CRM lỗi: BFF trả lời chào chung "Dear customer" và đánh dấu sourceStatus FALLBACK.
  Bằng chứng: response ở Thời điểm 2.
Core Banking không trả được số dư: availableBalance là null với balanceStatus UNAVAILABLE, không phải 0.
  Bằng chứng: response ở Thời điểm 3.
Trong một lần mở dashboard, BFF chỉ gọi hệ thống đang lỗi đúng một lần.
  Bằng chứng: xác minh nhật ký của Simulator ở Thời điểm 2 và Thời điểm 3.
EOF
demo_note "Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên \
đều Đạt."

demo_done
