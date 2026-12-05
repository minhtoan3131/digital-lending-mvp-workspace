#!/usr/bin/env bash
#
# Shared helpers for the demo scripts in scripts/demo/.
#
# A demo script calls the public BFF API like a mobile app would and checks the result. It may also
# read the databases and the Simulator call journal to show what happened behind the API.
#
# The details of a run (requests, responses, expectations, stored data) go into an HTML report. The
# terminal shows only short notices (see _say) and ends with a link to that report. Whatever the
# helpers print on stdout is kept in a temporary file, which is how hidden steps are told apart.
#
# Code and comments are in English. Every text that the demo prints is in Vietnamese, because
# the project documents are in Vietnamese.
#
# Usage inside a demo script:
#
#   source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
#   demo_init "$@"
#   demo_title "Tiêu đề" "Demo này cho thấy điều gì."
#   demo_list "Kịch bản" <<'EOF'
#   Mỗi ý một dòng.
#   EOF
#   demo_see_also "Tài liệu thiết kế, cách xử lý" docs/highlights/name.md
#   demo_step "Khách hàng mở dashboard"
#   expect_response 200 <<'EOF'
#   { "data": { "greeting": { "sourceStatus": "AVAILABLE" } } }
#   EOF
#   api_call GET /api/v1/dashboard
#   demo_done
#
# Options for every demo script:
#   --record FILE   Also write the details of the run as Markdown to FILE.
#   --report FILE   Where to write the HTML report.
#   --no-color      Print without colors.
#   --cleanup       Delete the data the run creates on exit. By default the data stays, so a reader
#                   can run the printed checks again, and cleanup.sh deletes it later.
#
# Works with the Bash 3.2 that ships with macOS.

# ---------------------------------------------------------------------------
# Setup
# ---------------------------------------------------------------------------

DEMO_ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DEMO_ENV_FILE="${DEMO_ROOT_DIR}/.env.local"
DEMO_FAULT_ENUM_FILE="${DEMO_ROOT_DIR}/external-systems-simulator/src/main/java/com/digitalbank/lending/simulator/fault/SimulatorFaultProfile.java"

DEMO_RECORD_FILE=""
# Every run also writes an HTML report, built from the events in DEMO_EVENTS_FILE.
DEMO_REPORT_FILE=""
DEMO_REPORT_TEMPLATE="${DEMO_ROOT_DIR}/scripts/demo/report/template.html"
DEMO_EVENTS_FILE=""
DEMO_COLOR=true
DEMO_STEP_NO=0
DEMO_CHECKS_PASSED=0
DEMO_FAULT_CHANGED=false
DEMO_WORK_DIR=""
DEMO_ACCESS_TOKEN=""
# Where _say writes. demo_init moves it to fd 8, the real terminal.
DEMO_TERMINAL_FD=1
DEMO_REPORT_WRITTEN=false
DEMO_CLEANUP_ON_EXIT=false
# Every run gets an ID and a folder that remembers what the run created, so that cleanup.sh can
# delete exactly that data later. See "Data of a run" below.
DEMO_RUNS_DIR="${DEMO_ROOT_DIR}/.local/demo-runs"
DEMO_RUN_ID=""
DEMO_RUN_DIR=""
# The values of the last demo_verify query, one row per line, '|' between columns.
VERIFY_ROWS=""

# Values set by api_call, for the checks that follow it.
LAST_STATUS=""
LAST_BODY=""
LAST_CORRELATION_ID=""
LAST_HEADERS_FILE=""

# Vietnamese text has multi-byte characters. Without a UTF-8 locale, Bash, column and fold
# count bytes instead of characters, so tables and wrapped lines break.
_demo_use_utf8() {
  # Read the list first: "locale -a | grep -q" fails under pipefail when grep exits early.
  local candidate available
  available="$(locale -a 2>/dev/null || true)"
  for candidate in en_US.UTF-8 C.UTF-8; do
    if printf '%s\n' "${available}" | grep -x "${candidate}" >/dev/null; then
      export LC_ALL="${candidate}"
      return 0
    fi
  done
}
_demo_use_utf8

demo_init() {
  while [[ $# -gt 0 ]]; do
    case "$1" in
      --record)
        [[ $# -ge 2 ]] || demo_fail "--record cần đường dẫn file."
        DEMO_RECORD_FILE="$2"
        shift 2
        ;;
      --report)
        [[ $# -ge 2 ]] || demo_fail "--report cần đường dẫn file."
        DEMO_REPORT_FILE="$2"
        shift 2
        ;;
      --no-color)
        DEMO_COLOR=false
        shift
        ;;
      --cleanup)
        DEMO_CLEANUP_ON_EXIT=true
        shift
        ;;
      -h | --help)
        sed -n '2,/^$/p' "$0" | sed 's/^# \{0,1\}//'
        exit 0
        ;;
      *)
        demo_fail "Tùy chọn không hợp lệ: $1"
        ;;
    esac
  done

  if [[ ! -t 1 || -n "${NO_COLOR:-}" ]]; then
    DEMO_COLOR=false
  fi
  _demo_set_colors

  local tool
  for tool in curl jq docker uuidgen; do
    command -v "${tool}" >/dev/null 2>&1 || demo_fail "Thiếu công cụ: ${tool}"
  done
  demo_load_env

  DEMO_WORK_DIR="$(mktemp -d)"
  chmod 700 "${DEMO_WORK_DIR}"
  _demo_new_run
  trap _demo_cleanup EXIT
  trap 'exit 130' INT
  trap 'exit 143' TERM

  # Keep the terminal on fd 8 and send the detailed output to a file. fd 9 points to the same
  # file, so _output_hidden can compare against it.
  exec 8>&1
  DEMO_TERMINAL_FD=8
  exec 1>"${DEMO_WORK_DIR}/output.log"
  exec 9>&1

  if [[ -n "${DEMO_RECORD_FILE}" ]]; then
    mkdir -p "$(dirname "${DEMO_RECORD_FILE}")"
    : >"${DEMO_RECORD_FILE}"
  fi
  [[ -n "${DEMO_REPORT_FILE}" ]] \
    || DEMO_REPORT_FILE="${DEMO_ROOT_DIR}/.local/demo-reports/${DEMO_RUN_ID}.html"
  DEMO_EVENTS_FILE="${DEMO_WORK_DIR}/events.jsonl"
  : >"${DEMO_EVENTS_FILE}"
  _ev --arg id "${DEMO_RUN_ID}" --arg demo "$(basename "$0")" \
    --arg at "$(date '+%Y-%m-%d %H:%M:%S %z')" '{type: "run", id: $id, demo: $demo, startedAt: $at}'
}

# Reads .env.local and sets the URLs. Also used by cleanup.sh.
demo_load_env() {
  [[ -f "${DEMO_ENV_FILE}" ]] || demo_fail "Không có file .env.local. Hãy tạo từ .env.local.example."
  set -a
  # shellcheck source=/dev/null
  source "${DEMO_ENV_FILE}"
  set +a

  BFF_URL="http://127.0.0.1:${BFF_SERVER_PORT:-8080}"
  SAGA_URL="http://127.0.0.1:${SAGA_SERVER_PORT:-8081}"
  SIMULATOR_URL="http://127.0.0.1:${SIMULATOR_SERVER_PORT:-8082}"
  KEYCLOAK_TOKEN_URL="${KEYCLOAK_TOKEN_ENDPOINT:-http://127.0.0.1:8446/realms/${KEYCLOAK_REALM:-digital-lending-mvp}/protocol/openid-connect/token}"
  # The local Saga accepts one fixed OTP instead of sending a real one.
  DEMO_OTP="${SAGA_CONTRACT_OTP_FIXTURE_CODE:-123456}"
}

_demo_set_colors() {
  if [[ "${DEMO_COLOR}" == true ]]; then
    C_RESET=$'\033[0m'
    C_BOLD=$'\033[1m'
    C_UNDERLINE=$'\033[4m'
    C_DIM=$'\033[2m'
    C_RED=$'\033[31m'
    C_GREEN=$'\033[32m'
    C_YELLOW=$'\033[33m'
    C_BLUE=$'\033[34m'
    C_MAGENTA=$'\033[35m'
    C_CYAN=$'\033[36m'
  else
    C_RESET="" C_BOLD="" C_UNDERLINE="" C_DIM="" C_RED="" C_GREEN="" C_YELLOW="" C_BLUE="" C_MAGENTA="" C_CYAN=""
  fi
}

# Prints a short notice on the terminal. Takes the same arguments as printf.
_say() { printf "$@" >&"${DEMO_TERMINAL_FD}"; }

_demo_cleanup() {
  local exit_code=$?
  set +e
  # The messages from here on are for the terminal, even when the demo stopped inside a hidden step.
  [[ "${DEMO_TERMINAL_FD}" == 1 ]] || exec 1>&"${DEMO_TERMINAL_FD}"
  if [[ "${DEMO_FAULT_CHANGED}" == true ]]; then
    _sim_write_fault NONE >/dev/null 2>&1 \
      || echo "CẢNH BÁO: không tắt được lỗi giả lập của Simulator. Hãy chạy lại demo hoặc reset dữ liệu local." >&2
  fi
  _demo_write_report "${exit_code}"
  [[ -n "${DEMO_WORK_DIR}" ]] && rm -rf "${DEMO_WORK_DIR}"

  if [[ ! -s "${DEMO_RUN_DIR}/started-at" ]]; then
    # The run stopped before it created anything.
    rm -rf "${DEMO_RUN_DIR}"
  elif [[ ${exit_code} -ne 0 && ${exit_code} -ne 130 && ${exit_code} -ne 143 ]]; then
    printf '\n%sDữ liệu của lần chạy này được giữ lại để kiểm tra.%s\n' "${C_RED}" "${C_RESET}"
    _demo_print_cleanup_hint
  elif [[ "${DEMO_CLEANUP_ON_EXIT}" == true && ${exit_code} -eq 0 ]]; then
    demo_delete_run "${DEMO_RUN_DIR}" \
      || echo "CẢNH BÁO: không xóa hết được dữ liệu của lần chạy này. Thử lại: scripts/demo/cleanup.sh ${DEMO_RUN_ID}" >&2
  else
    _demo_print_cleanup_hint
  fi
  _demo_print_summary "${exit_code}"
  exit "${exit_code}"
}

# The last lines on the terminal: the result of the run and the link to the HTML report.
_demo_print_summary() {
  case "$1" in
    0) printf '\n%sKết quả: Đạt%s\n' "${C_BOLD}${C_GREEN}" "${C_RESET}" ;;
    130 | 143) printf '\n%sDemo bị dừng giữa chừng.%s\n' "${C_BOLD}${C_YELLOW}" "${C_RESET}" ;;
    *) printf '\n%sKết quả: Không đạt, demo dừng vì có lỗi.%s\n' "${C_BOLD}${C_RED}" "${C_RESET}" ;;
  esac
  [[ "${DEMO_REPORT_WRITTEN}" == true ]] || return 0
  printf '\n%sBáo cáo chi tiết của lần chạy này:%s\n' "${C_BOLD}" "${C_RESET}"
  printf '  %s%s%s\n\n' "${C_BOLD}${C_UNDERLINE}${C_CYAN}" "$(_demo_file_url "${DEMO_REPORT_FILE}")" \
    "${C_RESET}"
}

# A file:// link that a terminal can open. Spaces and characters such as '&' are percent-encoded.
_demo_file_url() {
  local path
  path="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
  printf 'file://%s' "$(jq -rn --arg path "${path}" '$path | split("/") | map(@uri) | join("/")')"
}

_demo_print_cleanup_hint() {
  printf '\n%sDữ liệu của lần chạy này (%s) vẫn còn trong database, để bạn tự chạy lại các lệnh kiểm tra.%s\n' \
    "${C_BOLD}" "${DEMO_RUN_ID}" "${C_RESET}"
  printf 'Xóa khi không cần nữa:  scripts/demo/cleanup.sh %s\n' "${DEMO_RUN_ID}"
  printf 'Xóa mọi lần chạy demo:  scripts/demo/cleanup.sh --all\n'
}

# ---------------------------------------------------------------------------
# Data of a run
# ---------------------------------------------------------------------------
#
# A run keeps its data, so a reader can run the printed checks again after the demo. It remembers,
# in .local/demo-runs/<run ID>/, when it started, the customers it logged in as and the correlation
# IDs it sent. cleanup.sh (or --cleanup) later deletes only the rows these customers created after
# that time, and the provider records that belong to them. Two demos must not run at the same time.

# Creates the folder of a new run. The ID starts with the demo number, then the start time.
_demo_new_run() {
  local name
  name="$(basename "$0" .sh)"
  DEMO_RUN_ID="${name%%-*}-$(date +%Y%m%d-%H%M%S)"
  [[ ! -e "${DEMO_RUNS_DIR}/${DEMO_RUN_ID}" ]] || DEMO_RUN_ID="${DEMO_RUN_ID}-$$"
  DEMO_RUN_DIR="${DEMO_RUNS_DIR}/${DEMO_RUN_ID}"
  mkdir -p "${DEMO_RUN_DIR}"
  printf '%s\n' "$(basename "$0")" >"${DEMO_RUN_DIR}/demo"
}

# _demo_track KIND VALUE   (KIND: subject, cif, correlation, fee or core)
_demo_track() {
  [[ -n "${DEMO_RUN_DIR}" && -n "$2" ]] && printf '%s\n' "$2" >>"${DEMO_RUN_DIR}/track-$1"
  return 0
}

# For requests a demo sends without api_call, such as parallel curl calls.
demo_track_correlation() { _demo_track correlation "$1"; }

# Prints the tracked values of one kind as a Postgres text array literal: {a,b,c}
_demo_tracked_array() {
  local file="${DEMO_RUN_DIR}/track-$1"
  if [[ -s "${file}" ]]; then
    printf '{%s}' "$(sort -u "${file}" | paste -sd, -)"
  else
    printf '{}'
  fi
}

# Deletes the data of one run, then its folder.
#   demo_delete_run RUN_DIR
demo_delete_run() {
  DEMO_RUN_DIR="$1"
  DEMO_RUN_ID="$(basename "$1")"
  _demo_delete_data || return 1
  rm -rf "${DEMO_RUN_DIR}"
}

_demo_delete_data() {
  local since subjects cifs
  since="$(cat "${DEMO_RUN_DIR}/started-at" 2>/dev/null || true)"
  [[ -n "${since}" ]] || return 0
  subjects="$(_demo_tracked_array subject)"
  cifs="$(_demo_tracked_array cif)"
  [[ "${subjects}" != '{}' ]] || return 0

  local apps="SELECT id FROM loan_application WHERE created_at >= '${since}'
    AND customer_subject = ANY('${subjects}'::text[])"

  # The background workers may still be busy with these applications. Wait for them, so that no
  # worker writes a provider call after the delete.
  local deadline=$(($(date +%s) + 30)) busy
  while :; do
    busy="$(saga_sql "SELECT
        (SELECT count(*) FROM underwriting_execution WHERE loan_application_id IN (${apps})
           AND execution_status IN ('READY', 'PROCESSING'))
      + (SELECT count(*) FROM disbursement_transaction WHERE loan_application_id IN (${apps})
           AND execution_status NOT IN ('COMPLETED', 'FAILED'));")" || return 1
    [[ "${busy}" == 0 || $(date +%s) -ge ${deadline} ]] && break
    sleep 1
  done

  # The provider records are found through the Saga rows, so read them before the delete.
  local line
  while IFS= read -r line; do
    [[ -n "${line}" ]] && _demo_track "${line%%|*}" "${line#*|}"
  done < <(saga_sql "
    SELECT 'correlation|' || correlation_id FROM underwriting_execution
      WHERE loan_application_id IN (${apps})
    UNION ALL SELECT 'correlation|' || correlation_id FROM disbursement_transaction
      WHERE loan_application_id IN (${apps})
    UNION ALL SELECT 'fee|' || fee_operation_id FROM disbursement_transaction
      WHERE loan_application_id IN (${apps})
    UNION ALL SELECT 'core|' || core_trace_no FROM disbursement_transaction
      WHERE loan_application_id IN (${apps}) AND core_trace_no IS NOT NULL;") || return 1

  local application_count storage_keys
  application_count="$(saga_sql "SELECT count(*) FROM (${apps}) a;")" || return 1
  storage_keys="$(sim_sql "SELECT storage_key FROM simulator_dms_object
    WHERE stored_at >= '${since}' AND owner_customer_no = ANY('${cifs}'::text[]);")" || return 1

  # One psql call per database runs as one transaction. The foreign keys do not cascade, so the
  # child rows go first.
  saga_sql "
    DELETE FROM security_audit_event WHERE created_at >= '${since}'
      AND (principal_id = ANY('${subjects}'::text[]) OR resource_id IN (${apps}));
    DELETE FROM idempotency_record WHERE created_at >= '${since}'
      AND principal_id = ANY('${subjects}'::text[]);
    DELETE FROM loan_document_reference WHERE loan_application_id IN (${apps});
    DELETE FROM underwriting_execution WHERE loan_application_id IN (${apps});
    DELETE FROM disbursement_transaction WHERE loan_application_id IN (${apps});
    DELETE FROM loan_application WHERE id IN (${apps});" || return 1

  sim_sql "
    DELETE FROM simulator_call_journal WHERE recorded_at >= '${since}'
      AND correlation_id::text = ANY('$(_demo_tracked_array correlation)'::text[]);
    DELETE FROM simulator_fee_refund
      WHERE fee_operation_id::text = ANY('$(_demo_tracked_array fee)'::text[]);
    DELETE FROM simulator_fee_operation
      WHERE fee_operation_id::text = ANY('$(_demo_tracked_array fee)'::text[]);
    DELETE FROM simulator_core_transaction
      WHERE client_transaction_ref::text = ANY('$(_demo_tracked_array core)'::text[]);
    DELETE FROM simulator_dms_object WHERE stored_at >= '${since}'
      AND owner_customer_no = ANY('${cifs}'::text[]);" || return 1

  # The Simulator keeps the uploaded files on this machine. A relative storage root starts at the
  # Simulator directory, where start-apps.sh runs it. Delete only names the Simulator makes itself.
  local storage_root="${SIMULATOR_DMS_STORAGE_ROOT:-}" key file_count=0
  [[ -z "${storage_root}" || "${storage_root}" == /* ]] \
    || storage_root="${DEMO_ROOT_DIR}/external-systems-simulator/${storage_root}"
  while IFS= read -r key; do
    if [[ -n "${storage_root}" && "${key}" =~ ^objects/DMS-OBJ-[0-9a-f]+\.bin$ \
        && -f "${storage_root}/${key}" ]]; then
      rm -f "${storage_root}/${key}" && file_count=$((file_count + 1))
    fi
  done <<<"${storage_keys}"

  printf '%s🧹 Đã xóa dữ liệu của lần chạy %s: %s hồ sơ vay, %s file chứng từ, cùng audit, journal và giao dịch liên quan.%s\n' \
    "${C_DIM}" "${DEMO_RUN_ID}" "${application_count}" "${file_count}" "${C_RESET}"
}

# ---------------------------------------------------------------------------
# Output
# ---------------------------------------------------------------------------

# Appends raw Markdown to the record file, when recording.
_md() {
  [[ -n "${DEMO_RECORD_FILE}" ]] && ! _output_hidden && printf '%s\n' "$@" >>"${DEMO_RECORD_FILE}"
  return 0
}

# True when the caller hides the output, with >/dev/null or inside $( ). Hidden steps stay out of
# the record too.
_output_hidden() { ! [[ /dev/fd/1 -ef /dev/fd/9 ]]; }

# Appends one event for the HTML report. The arguments are passed to "jq -cn", so the last one is
# the jq expression that builds the event.
#   _ev --arg text "$1" '{type: "note", text: $text}'
_ev() {
  [[ -n "${DEMO_EVENTS_FILE}" && -f "${DEMO_EVENTS_FILE}" ]] && ! _output_hidden || return 0
  jq -cn "$@" >>"${DEMO_EVENTS_FILE}" 2>/dev/null \
    || printf 'CẢNH BÁO: không ghi được một sự kiện vào báo cáo HTML.\n' >&2
  return 0
}

# Lines of text as a JSON array of strings, without empty lines.
_json_lines() { printf '%s\n' "$1" | jq -Rn '[inputs | select(length > 0)]'; }

# Builds the HTML report: the template with the events of this run inside it. The report is one
# file with no outside links, so it opens straight from disk.
_demo_write_report() {
  [[ -n "${DEMO_EVENTS_FILE}" && -f "${DEMO_EVENTS_FILE}" && -f "${DEMO_REPORT_TEMPLATE}" ]] \
    || return 0
  jq -cn --argjson code "$1" '{type: "end", exitCode: $code}' >>"${DEMO_EVENTS_FILE}"
  local data="${DEMO_WORK_DIR}/report-data.js"
  # "</" inside a string would end the script tag; "<\/" is the same JSON string.
  { printf 'window.DEMO_EVENTS = '
    jq -s . "${DEMO_EVENTS_FILE}" | sed 's#</#<\\/#g'
    printf ';\n'; } >"${data}" || return 0
  mkdir -p "$(dirname "${DEMO_REPORT_FILE}")"
  awk -v data="${data}" '
    /<!--DEMO_DATA-->/ { print "<script>"; while ((getline line < data) > 0) print line; print "</script>"; next }
    { print }' "${DEMO_REPORT_TEMPLATE}" >"${DEMO_REPORT_FILE}" || return 0
  DEMO_REPORT_WRITTEN=true
}

demo_fail() {
  printf '%s✘ %s%s\n' "${C_RED:-}" "$1" "${C_RESET:-}" >&2
  _md "" "> ✘ **Lỗi:** $1"
  _ev --arg text "$1" '{type: "fail", text: $text}'
  exit 1
}

# Prints the demo title and a short explanation. Call once, at the start.
demo_title() {
  local title="$1" summary="${2:-}"
  printf '\n%s%s%s\n' "${C_BOLD}" "${title}" "${C_RESET}"
  printf '%s\n' "$(printf '%*s' "${#title}" '' | tr ' ' '=')"
  [[ -n "${summary}" ]] && printf '%s\n' "${summary}" | fold -s -w 96
  _md "# ${title}" ""
  [[ -n "${summary}" ]] && _md "${summary}" ""
  _say '\n%s%s%s\n\n' "${C_BOLD}" "${title}" "${C_RESET}"
  _ev --arg title "${title}" --arg summary "${summary}" '{type: "title", text: $title, summary: $summary}'
  return 0
}

# Explains the marks and colors of the output. Call once, after the title.
demo_legend() {
  local line
  local -a lines=(
    "Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được."
    "Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>."
    "Thực tế: output sinh ra bởi demo."
    "Giá trị tự điền: lấy từ kết quả thực tế của demo."
    "Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó."
    "Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo."
  )
  printf '\n%sCách đọc output%s\n' "${C_BOLD}" "${C_RESET}"
  _md '> **Cách đọc output**' '>'
  for line in "${lines[@]}"; do
    printf '%s\n' "${line}" | fold -s -w 92 | sed '1s/^/  • /; 2,$s/^/    /'
    _md "> - ${line}"
  done
  _md ''
}

# Starts a top-level part of the output, such as "Kết quả demo".
demo_section() {
  printf '\n%s══ %s ══%s\n' "${C_BOLD}" "$1" "${C_RESET}"
  _md "" "## $1" ""
  _ev --arg text "$1" '{type: "section", text: $text}'
}

# Starts the next moment of the run. The output is a report of events, not instructions, so the
# heading names a moment ("Thời điểm"), not a step to do ("Bước").
#   demo_step "Title"            -> Thời điểm N · Title
#   demo_step --plain "Chuẩn bị" -> a heading without a number
demo_step() {
  if [[ "$1" == --plain ]]; then
    _say '• %s\n' "$2"
    printf '\n%s━━ %s%s\n' "${C_BOLD}${C_BLUE}" "$2" "${C_RESET}"
    _md "" "### $2" ""
    _ev --arg text "$2" '{type: "step", number: null, text: $text}'
    return 0
  fi
  DEMO_STEP_NO=$((DEMO_STEP_NO + 1))
  _say '• Thời điểm %d · %s\n' "${DEMO_STEP_NO}" "$1"
  printf '\n%s━━ Thời điểm %d · %s%s\n' "${C_BOLD}${C_BLUE}" "${DEMO_STEP_NO}" "$1" "${C_RESET}"
  _md "" "### Thời điểm ${DEMO_STEP_NO} · $1" ""
  _ev --argjson n "${DEMO_STEP_NO}" --arg text "$1" '{type: "step", number: $n, text: $text}'
}

# Prints one bold line that names what the script does next, such as "1. Script nộp hồ sơ".
demo_item() {
  printf '\n%s%s%s\n' "${C_BOLD}" "$*" "${C_RESET}" | fold -s -w 96
  _md "" "**$***" ""
  _ev --arg text "$*" '{type: "item", text: $text}'
}

# Points to the document that explains the design behind the demo, so the long explanation stays
# out of the demo output.
#   demo_see_also "Tài liệu thiết kế, cách xử lý" docs/highlights/name.md
demo_see_also() {
  local label="$1" path="$2"
  printf '\n%s%s:%s %s\n' "${C_BOLD}" "${label}" "${C_RESET}" "${path}"
  _md "**${label}:** [${path}]($(_demo_link_from "${DEMO_RECORD_FILE}" "${path}"))" ""
  _ev --arg label "${label}" --arg path "${path}" \
    --arg link "$(_demo_link_from "${DEMO_REPORT_FILE}" "${path}")" \
    '{type: "see_also", label: $label, path: $path, link: $link}'
}

# Turns a path from the repo root into a link that works from FILE.
#   _demo_link_from FILE PATH
_demo_link_from() {
  [[ -n "$1" ]] || return 0
  local dir prefix=""
  mkdir -p "$(dirname "$1")"
  dir="$(cd "$(dirname "$1")" && pwd)"
  shift
  if [[ "${dir}" == "${DEMO_ROOT_DIR}" ]]; then
    printf '%s' "$1"
  elif [[ "${dir}" == "${DEMO_ROOT_DIR}/"* ]]; then
    dir="${dir#"${DEMO_ROOT_DIR}"/}"
    while [[ -n "${dir}" ]]; do
      prefix+="../"
      [[ "${dir}" == */* ]] && dir="${dir#*/}" || dir=""
    done
    printf '%s%s' "${prefix}" "$1"
  else
    printf '%s/%s' "${DEMO_ROOT_DIR}" "$1"
  fi
}

# Prints a titled list of short points, read from stdin, one point per line. A line that starts
# with two spaces is a sub-point of the line above. Points read faster than a paragraph, so use
# this for context, requirements and how to read a table.
#   demo_list "Tiêu đề" <<'EOF'
#   Ý thứ nhất.
#     Ý con của ý thứ nhất.
#   EOF
#   demo_list --numbered "Tiêu đề" <<'EOF'   numbers the top-level points 1, 2, 3...
demo_list() {
  local numbered=false
  [[ "$1" == --numbered ]] && numbered=true && shift
  local title="$1" line text number=0 mark md_mark raw=""
  printf '\n%s%s%s\n' "${C_BOLD}" "${title}" "${C_RESET}"
  _md "" "**${title}**" ""
  while IFS= read -r line; do
    [[ -n "${line}" ]] || continue
    raw+="${line}"$'\n'
    if [[ "${line}" == "  "* ]]; then
      text="${line#  }"
      printf '%s\n' "${text}" | fold -s -w 86 | sed '1s/^/      - /; 2,$s/^/        /'
      if [[ "${numbered}" == true ]]; then _md "   - ${text}"; else _md "  - ${text}"; fi
    else
      mark="•" md_mark="-"
      if [[ "${numbered}" == true ]]; then
        number=$((number + 1)) mark="${number}." md_mark="${number}."
      fi
      printf '%s\n' "${line}" | fold -s -w 90 | sed "1s/^/  ${mark} /; 2,\$s/^/    /"
      _md "${md_mark} ${line}"
    fi
  done
  _md ""
  _ev --arg title "${title}" --argjson numbered "${numbered}" --arg raw "${raw}" \
    '{type: "list", title: $title, numbered: $numbered,
      items: ($raw | split("\n") | map(select(length > 0))
        | reduce .[] as $l ([];
            if ($l | startswith("  ")) and length > 0 then .[-1].sub += [$l[2:]]
            else . + [{text: $l, sub: []}] end))}'
}

# Prints a short explanation for the reader.
demo_note() {
  printf '\n%s%s%s\n' "${C_DIM}" "$*" "${C_RESET}" | fold -s -w 96
  _md "" "$*" ""
  _ev --arg text "$*" '{type: "note", text: $text}'
}

# Prints a short line about something the script does outside the API, such as a fault switch.
demo_action() {
  printf '%s⚙ %s%s\n' "${C_YELLOW}" "$*" "${C_RESET}"
  _md "" "⚙ _$*_" ""
  _ev --arg text "$*" '{type: "action", text: $text}'
}

# Draws the sequence diagram of the run, from lines read on stdin. It goes into the HTML report and,
# as Mermaid, into the recorded Markdown. The terminal cannot draw it, so it prints nothing there.
#   demo_sequence "Title" <<'EOF'
#   participants: Name|small text; Name
#   == Heading of a moment
#   Name -> Other: request
#   Other --> Name: answer
#   Other --x Name: answer that arrives too late
#   note Name: state          (or "note Name,Other: text" across several participants)
#   EOF
demo_sequence() {
  local title="$1" lines
  lines="$(grep -v '^[[:space:]]*$')"
  _md '' "## ${title}" '' '```mermaid' "$(_demo_mermaid "${lines}")" '```' ''
  _ev --arg title "${title}" --argjson lines "$(_json_lines "${lines}")" \
    '{type: "sequence", title: $title, lines: $lines}'
}

# The lines of demo_sequence as a Mermaid sequence diagram.
_demo_mermaid() {
  local line item first="" last=""
  local -a items
  printf 'sequenceDiagram\n'
  while IFS= read -r line; do
    case "${line}" in
      "participants: "*)
        IFS=';' read -r -a items <<<"${line#participants: }"
        for item in "${items[@]}"; do
          item="${item# }"
          [[ -n "${first}" ]] || first="${item%%|*}"
          last="${item%%|*}"
          if [[ "${item}" == *"|"* ]]; then
            printf '    participant %s as %s<br/>(%s)\n' "${item%%|*}" "${item%%|*}" "${item#*|}"
          else
            printf '    participant %s\n' "${item}"
          fi
        done
        ;;
      "== "*) printf '    Note over %s,%s: %s\n' "${first}" "${last}" "${line#== }" ;;
      "note "*)
        line="${line#note }"
        printf '    Note over %s: %s\n' "${line%%:*}" "${line#*: }"
        ;;
      *) printf '%s\n' "${line}" | sed -E 's/^([^ ]+) (--x|-->|->) ([^:]+): /\1 \2 \3: /; s/ --> / -->> /; s/ -> / ->> /; s/ --x / --x /; s/^/    /' ;;
    esac
  done <<<"$1"
}

# Ends the demo. Call once, at the end. When the demo has verification blocks, says that the script
# already checked them: it stops at the first mismatch, so reaching this line means they all match.
demo_done() {
  [[ -f "${DEMO_WORK_DIR}/verified" ]] || return 0
  demo_note "Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ \
thể, hãy chạy trực tiếp lệnh trong từng khối."
}

# Prints JSON with two-space indentation, or the raw text if it is not JSON.
_pretty() {
  if [[ -z "$1" ]]; then
    printf '%s(body rỗng)%s\n' "${C_DIM}" "${C_RESET}"
  elif ! printf '%s' "$1" | jq . 2>/dev/null; then
    printf '%s\n' "$1"
  fi
}

# Hides values that must never appear in demo output.
_redact_json() {
  printf '%s' "$1" | jq -c 'walk(if type == "object" then
      with_entries(if (.key | test("^(otpCode|password|access_token|refresh_token|client_secret)$"))
        then .value = "******" else . end)
    else . end)' 2>/dev/null || printf '%s' "$1"
}

_indent() { sed 's/^/  /'; }

# ---------------------------------------------------------------------------
# Passed checks
# ---------------------------------------------------------------------------

_check_pass() {
  # A hidden wait is preparation, not a check the reader sees.
  _output_hidden || DEMO_CHECKS_PASSED=$((DEMO_CHECKS_PASSED + 1))
  printf '%s✔%s %s\n' "${C_GREEN}" "${C_RESET}" "$1"
  _md "- ✔ $1"
  _ev --arg text "$1" '{type: "check", text: $text, ok: true}'
}

# ---------------------------------------------------------------------------
# Expectations
# ---------------------------------------------------------------------------
#
# The reader sees the expected output before the actual output, in the same raw form: an HTTP
# status line and JSON body for api_call, a psql table for demo_verify. Then the script compares
# the two and prints "Đạt", or "Không đạt" with every difference, and stops.
#
# A value that is new in every run (an ID, a time) is written as a placeholder:
#   <UUID ...>        must be a UUID
#   <thời điểm ...>   must be a timestamp
#   <...>             anything else: must not be empty
# Every other value must be equal. A value that an earlier result produced is written as itself
# (with ${VAR}) and registered with demo_filled, so it is colored and its source is listed.
#
#   expect_response 202 <<EOF            (JSON body; unquoted EOF so ${VAR} expands)
#   { "data": { "applicationStatus": "DISBURSING", "id": "<UUID do Saga tạo>" } }
#   EOF
#   expect_rows <<EOF                    (first line: column names; then rows; '|' between cells)
#   execution_status|core_trace_no
#   CORE_TIMEOUT_UNKNOWN|<UUID do Saga tạo>
#   EOF
#   expect_why <<'EOF'
#   Why this is the right result, one point per line.
#   EOF

DEMO_EXPECT_KIND=""
DEMO_EXPECT_STATUS=""
DEMO_EXPECT_TEXT=""
DEMO_EXPECT_WHY=""
DEMO_FILLED_VALUES=()
DEMO_FILLED_SOURCES=()

expect_response() {
  DEMO_EXPECT_KIND=response
  DEMO_EXPECT_STATUS="$1"
  DEMO_EXPECT_TEXT="$(cat)"
  printf '%s' "${DEMO_EXPECT_TEXT}" | jq -e . >/dev/null 2>&1 \
    || demo_fail "expect_response: kỳ vọng không phải JSON hợp lệ."
}

expect_rows() {
  DEMO_EXPECT_KIND=rows
  DEMO_EXPECT_TEXT="$(grep -v '^[[:space:]]*$')"
}

expect_why() { DEMO_EXPECT_WHY="$(cat)"; }

# Registers a value taken from an earlier actual result, and where it comes from.
#   demo_filled "${DISBURSEMENT_ID}" "disbursementTransactionId trong response ở Thời điểm 1"
demo_filled() {
  DEMO_FILLED_VALUES+=("$1")
  DEMO_FILLED_SOURCES+=("$2")
}

_demo_reset_expectation() {
  DEMO_EXPECT_KIND="" DEMO_EXPECT_STATUS="" DEMO_EXPECT_TEXT="" DEMO_EXPECT_WHY=""
}

# Colors every registered value inside TEXT, then goes back to COLOR.
#   _demo_color_filled TEXT COLOR
_demo_color_filled() {
  local text="$1" back="$2" i value
  for ((i = 0; i < ${#DEMO_FILLED_VALUES[@]}; i++)); do
    value="$(printf '%s' "${DEMO_FILLED_VALUES[$i]}" | sed 's/[][\.*^$/]/\\&/g')"
    text="$(printf '%s\n' "${text}" | sed "s/${value}/${C_MAGENTA}&${back}/g")"
  done
  printf '%s\n' "${text}"
}

# Lists the registered values that TEXT contains, with their source.
_demo_print_filled_in() {
  local text="$1" i list=""
  for ((i = 0; i < ${#DEMO_FILLED_VALUES[@]}; i++)); do
    [[ "${text}" == *"${DEMO_FILLED_VALUES[$i]}"* ]] \
      && list+="${DEMO_FILLED_VALUES[$i]}: ${DEMO_FILLED_SOURCES[$i]}"$'\n'
  done
  [[ -n "${list}" ]] || return 0
  _demo_bullets '     ' "${C_MAGENTA}" "${list}"
}

# Prints points, one per line of TEXT, in COLOR, and as a Markdown list.
#   _demo_bullets INDENT COLOR TEXT
_demo_bullets() {
  local indent="$1" color="$2" line
  while IFS= read -r line; do
    [[ -n "${line}" ]] || continue
    printf '%s\n' "${line}" | fold -s -w 88 \
      | sed "1s/^/• /; 2,\$s/^/  /; s/^/${indent}${color}/; s/\$/${C_RESET}/"
    _md "- ${line}"
  done <<<"$3"
  _md ''
}

# True when an actual value matches an expected value or placeholder.
_demo_value_matches() {
  local expected="$1" actual="$2"
  local uuid='^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
  local time='^[0-9]{4}-[0-9]{2}-[0-9]{2}[T ][0-9]{2}:[0-9]{2}:[0-9]{2}'
  if [[ "${expected}" == '<'*'>' ]]; then
    case "${expected}" in
      '<UUID'*) [[ "${actual}" =~ ${uuid} ]] ;;
      '<thời điểm'*) [[ "${actual}" =~ ${time} ]] ;;
      *) [[ -n "${actual}" ]] ;;
    esac
  else
    [[ "${expected}" == "${actual}" ]]
  fi
}

# Splits a '|' row into one cell per line, keeping empty cells at the end.
_demo_cells() { printf '%s|' "$1" | tr '|' '\n'; }

# Shows the expected rows exactly as psql prints them, by letting psql print them.
_demo_render_rows() {
  local header columns="" values="" line row cell
  header="$(printf '%s\n' "${DEMO_EXPECT_TEXT}" | sed -n 1p)"
  while IFS= read -r cell; do columns+="${columns:+, }\"${cell}\""; done < <(_demo_cells "${header}")
  while IFS= read -r line; do
    row=""
    while IFS= read -r cell; do
      if [[ "${cell}" =~ ^[0-9]+$ ]]; then
        row+="${row:+, }${cell}"
      else
        row+="${row:+, }'$(printf '%s' "${cell}" | sed "s/'/''/g")'"
      fi
    done < <(_demo_cells "${line}")
    values+="${values:+, }(${row})"
  done < <(printf '%s\n' "${DEMO_EXPECT_TEXT}" | sed 1d)
  "${DEMO_ROOT_DIR}/scripts/demo/sql.sh" saga \
    "SELECT * FROM (VALUES ${values}) AS expected(${columns})" \
    || demo_fail "Không dựng được bảng kỳ vọng."
}

# Prints the differences between the expected rows and the actual query result.
#   _demo_diff_rows ACTUAL_PSQL_OUTPUT   (VERIFY_ROWS holds the plain rows)
_demo_diff_rows() {
  local expected_header actual_header expected_rows r=0 line cells_expected cells_actual
  expected_header="$(printf '%s\n' "${DEMO_EXPECT_TEXT}" | sed -n 1p)"
  actual_header="$(printf '%s\n' "$1" | sed -n 1p | tr -d ' ')"
  [[ "${expected_header}" == "${actual_header}" ]] \
    || printf 'Tên cột: kỳ vọng %s, thực tế %s\n' "${expected_header}" "${actual_header}"
  expected_rows="$(printf '%s\n' "${DEMO_EXPECT_TEXT}" | sed 1d)"
  local expected_count actual_count
  expected_count="$(printf '%s\n' "${expected_rows}" | grep -c . || true)"
  actual_count="$(verify_row_count)"
  if [[ "${expected_count}" != "${actual_count}" ]]; then
    printf 'Số dòng: kỳ vọng %s, thực tế %s\n' "${expected_count}" "${actual_count}"
    return 0
  fi
  local -a names=()
  while IFS= read -r line; do names+=("${line}"); done < <(_demo_cells "${expected_header}")
  while IFS= read -r line; do
    r=$((r + 1))
    local -a want=() got=()
    while IFS= read -r cells_expected; do want+=("${cells_expected}"); done < <(_demo_cells "${line}")
    while IFS= read -r cells_actual; do got+=("${cells_actual}"); done \
      < <(_demo_cells "$(printf '%s\n' "${VERIFY_ROWS}" | sed -n "${r}p")")
    local c
    for ((c = 0; c < ${#want[@]}; c++)); do
      _demo_value_matches "${want[$c]}" "${got[$c]:-}" \
        || printf 'Dòng %d, cột %s: kỳ vọng "%s", thực tế "%s"\n' "${r}" "${names[$c]:-?}" \
          "${want[$c]}" "${got[$c]:-}"
    done
  done <<<"${expected_rows}"
}

# One line per JSON leaf: path<TAB>value. Keys keep their order.
_demo_json_leaves() {
  jq -r 'paths(type != "object" and type != "array") as $p
    | ($p | map(tostring) | join(".")) + "\t" + (getpath($p) | tostring)'
}

# Prints the differences between the expected response and the last actual response.
_demo_diff_response() {
  [[ "${LAST_STATUS}" == "${DEMO_EXPECT_STATUS}" ]] \
    || printf 'HTTP status: kỳ vọng %s, thực tế %s\n' "${DEMO_EXPECT_STATUS}" "${LAST_STATUS}"
  local expected actual
  expected="$(printf '%s' "${DEMO_EXPECT_TEXT}" | _demo_json_leaves)"
  actual="$(printf '%s' "${LAST_BODY}" | _demo_json_leaves 2>/dev/null || true)"
  local path value actual_value
  while IFS=$'\t' read -r path value; do
    actual_value="$(printf '%s\n' "${actual}" | awk -F'\t' -v p="${path}" '$1 == p { print $2; f = 1 } END { exit !f }')" \
      || { printf '%s: kỳ vọng "%s", thực tế không có trường này\n' "${path}" "${value}"; continue; }
    _demo_value_matches "${value}" "${actual_value}" \
      || printf '%s: kỳ vọng "%s", thực tế "%s"\n' "${path}" "${value}" "${actual_value}"
  done <<<"${expected}"
  while IFS=$'\t' read -r path value; do
    printf '%s\n' "${expected}" | cut -f1 | grep -Fqx -- "${path}" \
      || printf '%s: thực tế có trường "%s" không nằm trong kỳ vọng\n' "${path}" "${value}"
  done <<<"${actual}"
}

# Prints "Kỳ vọng" in raw form, the values filled from earlier results, and the explanation.
#   _demo_print_expected TEXT FENCE   (TEXT: what to show; FENCE: Markdown code language)
_demo_print_expected() {
  printf '   %sKỳ vọng:%s\n' "${C_BOLD}${C_BLUE}" "${C_RESET}"
  _demo_color_filled "$1" "${C_BLUE}" | sed "s/^/     ${C_BLUE}/; s/\$/${C_RESET}/"
  _md '**Kỳ vọng:**' '' "\`\`\`$2" "$1" '```' ''
  _demo_print_filled_in "$1"
  if [[ -n "${DEMO_EXPECT_WHY}" ]]; then
    printf '   %sGiải thích:%s\n' "${C_BOLD}" "${C_RESET}"
    _md '**Giải thích:**' ''
    _demo_bullets '     ' '' "${DEMO_EXPECT_WHY}"
  fi
}

# Prints the verdict for the differences found. Stops the demo when there is any.
_demo_verdict() {
  local differences="$1"
  _demo_reset_expectation
  if [[ -z "${differences}" ]]; then
    printf '   %sKhớp Kỳ vọng => Đạt%s\n' "${C_BOLD}${C_GREEN}" "${C_RESET}"
    _md '**Khớp Kỳ vọng => Đạt**' ''
  else
    printf '   %sKhông khớp Kỳ vọng => Không đạt, lệch ở:%s\n' "${C_BOLD}${C_RED}" "${C_RESET}"
    _md '**Không khớp Kỳ vọng => Không đạt, lệch ở:**' ''
    _demo_bullets '     ' "${C_RED}" "${differences}"
    printf '\n%sKhông khớp Kỳ vọng, lệch ở:%s\n%s\n' "${C_RED}" "${C_RESET}" "${differences}" >&2
    exit 1
  fi
}

# Compares a table that the script built from several actual results with the rows of expect_rows,
# and shows both with the verdict. ROWS has one row per line, '|' between cells, same columns as the
# expectation. Sets VERIFY_ROWS to ROWS.
#   demo_compare_table "What the rows show" "ROWS"
demo_compare_table() {
  local label="$1" rows="$2" wanted="${DEMO_EXPECT_TEXT}" header expected actual differences
  [[ "${DEMO_EXPECT_KIND}" == rows && -n "${rows}" ]] \
    || demo_fail "demo_compare_table: thiếu kỳ vọng hoặc kết quả thực tế cho: ${label}"
  header="$(printf '%s\n' "${wanted}" | sed -n 1p)"
  expected="$(_demo_render_rows)" || demo_fail "Không dựng được bảng kỳ vọng cho: ${label}"
  DEMO_EXPECT_TEXT="${header}"$'\n'"${rows}"
  actual="$(_demo_render_rows)" || demo_fail "Không dựng được bảng thực tế cho: ${label}"
  DEMO_EXPECT_TEXT="${wanted}"
  VERIFY_ROWS="${rows}"
  differences="$(_demo_diff_rows "${actual}")"

  printf '\n%s%s%s\n' "${C_BOLD}" "${label}" "${C_RESET}"
  _md '' "**${label}**" ''
  _demo_print_expected "${expected}" text
  printf '   %sThực tế:%s\n%s\n' "${C_BOLD}${C_MAGENTA}" "${C_RESET}" "${actual}"
  _md '**Thực tế:**' '' '```text' "${actual}" '```' ''
  _ev --arg label "${label}" --arg expectedRows "${wanted}" --arg actualRows "${rows}" \
    --argjson filled "$(_demo_filled_json "${wanted}")" \
    --argjson why "$(_json_lines "${DEMO_EXPECT_WHY}")" \
    --argjson differences "$(_json_lines "${differences}")" \
    'def cells: split("\n") | map(select(length > 0) | split("|"));
     ($expectedRows | cells) as $e
     | {type: "compare", label: $label, filled: $filled, why: $why,
        expected: {header: $e[0], rows: $e[1:]}, actual: {header: $e[0], rows: ($actualRows | cells)},
        differences: $differences, ok: ($differences | length == 0)}'
  _demo_verdict "${differences}"
}

# Field N (1-based) of row R (1-based) of the last demo_verify result.
verify_field() { printf '%s\n' "${VERIFY_ROWS}" | sed -n "${1}p" | cut -d'|' -f"$2"; }
verify_row_count() { printf '%s\n' "${VERIFY_ROWS}" | grep -c . || true; }

# Reads one value from the last response body. Prints an empty string when missing.
json() {
  # Not "// empty": that would also hide a real false value.
  printf '%s' "${LAST_BODY}" | jq -r "($1) | if . == null then empty else . end" 2>/dev/null || true
}

# Reads one response header of the last call. Prints an empty string when missing.
response_header() {
  [[ -f "${LAST_HEADERS_FILE}" ]] || return 0
  grep -i "^$1:" "${LAST_HEADERS_FILE}" | tail -n 1 | cut -d: -f2- | tr -d '\r' | sed 's/^ *//'
}

# ---------------------------------------------------------------------------
# Identity
# ---------------------------------------------------------------------------

new_uuid() { uuidgen | tr '[:upper:]' '[:lower:]'; }

# Logs in as a local test customer and keeps the access token for api_call. Later calls use this
# customer until the next login.
#
#   login_customer [USERNAME PASSWORD]   (default: the main test customer from .env.local)
login_customer() {
  local response
  response="$(curl -sS --connect-timeout 3 --max-time 15 -X POST "${KEYCLOAK_TOKEN_URL}" \
    -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=password' \
    --data-urlencode "client_id=${LOCAL_CUSTOMER_CLIENT_ID:-local-customer-cli}" \
    --data-urlencode "username=${1:-${CUSTOMER_TEST_USERNAME:-customer-user-001}}" \
    --data-urlencode "password=${2:-${CUSTOMER_TEST_PASSWORD:-local_customer_password}}")" \
    || demo_fail "Không kết nối được Keycloak."
  DEMO_ACCESS_TOKEN="$(printf '%s' "${response}" | jq -er '.access_token')" \
    || demo_fail "Keycloak không trả về token của khách hàng."
  printf 'header = "Authorization: Bearer %s"\n' "${DEMO_ACCESS_TOKEN}" >"${DEMO_WORK_DIR}/auth.cfg"
  chmod 600 "${DEMO_WORK_DIR}/auth.cfg"
  _demo_track subject "$(token_claim sub)"
  _demo_track cif "$(token_claim cifCode)"
}

# Prints one claim from the customer token, for example: token_claim cifCode
token_claim() {
  printf '%s' "${DEMO_ACCESS_TOKEN}" | jq -Rr --arg claim "$1" 'split(".")[1]
    | gsub("-";"+") | gsub("_";"/")
    | . + (if length % 4 == 2 then "==" elif length % 4 == 3 then "=" else "" end)
    | @base64d | fromjson | .[$claim] // empty'
}

# ---------------------------------------------------------------------------
# HTTP
# ---------------------------------------------------------------------------

# Calls the public BFF API, prints the request and the response, and keeps the result.
#
#   api_call METHOD PATH [options]
#
# Options:
#   --json BODY            JSON request body.
#   --form 'FIELD=@PATH;type=MIME'  Multipart file part (can repeat).
#   --form 'FIELD=VALUE'   Multipart text part (can repeat).
#   --header 'Name: value' Extra request header (can repeat).
#   --idempotency-key KEY  Adds X-Idempotency-Key.
#   --no-auth              Sends the request without a token.
#   --show-header NAME     Prints this response header (can repeat).
#   --quiet                Does not print the request and the response.
#
# Every call gets a new X-Correlation-ID. It is kept in LAST_CORRELATION_ID, so the demo can
# find the provider calls that belong to this request.
api_call() {
  local method="$1" path="$2"
  shift 2

  local body="" auth=true quiet=false
  local -a extra_headers=() files=() show_headers=()
  while [[ $# -gt 0 ]]; do
    case "$1" in
      --json) body="$2"; shift 2 ;;
      --form) files+=("$2"); shift 2 ;;
      --header) extra_headers+=("$2"); shift 2 ;;
      --idempotency-key) extra_headers+=("X-Idempotency-Key: $2"); shift 2 ;;
      --no-auth) auth=false; shift ;;
      --show-header) show_headers+=("$2"); shift 2 ;;
      --quiet) quiet=true; shift ;;
      *) demo_fail "api_call: tùy chọn không hợp lệ $1" ;;
    esac
  done

  LAST_CORRELATION_ID="$(new_uuid)"
  _demo_track correlation "${LAST_CORRELATION_ID}"
  LAST_HEADERS_FILE="${DEMO_WORK_DIR}/last-headers.txt"
  local body_file="${DEMO_WORK_DIR}/last-body.txt"
  local -a curl_args=(-sS --connect-timeout 3 --max-time 30 -X "${method}"
    -H "X-Correlation-ID: ${LAST_CORRELATION_ID}"
    -D "${LAST_HEADERS_FILE}" -o "${body_file}" -w '%{http_code}')

  if [[ "${auth}" == true ]]; then
    [[ -n "${DEMO_ACCESS_TOKEN}" ]] || login_customer
    curl_args+=(--config "${DEMO_WORK_DIR}/auth.cfg")
  fi
  local header
  for header in ${extra_headers[@]+"${extra_headers[@]}"}; do
    curl_args+=(-H "${header}")
  done
  if [[ -n "${body}" ]]; then
    printf '%s' "${body}" >"${DEMO_WORK_DIR}/request.json"
    curl_args+=(-H 'Content-Type: application/json' --data-binary "@${DEMO_WORK_DIR}/request.json")
  fi
  local file
  for file in ${files[@]+"${files[@]}"}; do
    if [[ "${file#*=}" == @* ]]; then
      curl_args+=(-F "${file}")
    else
      # A plain text field: --form-string never reads '@' or '<' as a file.
      curl_args+=(--form-string "${file}")
    fi
  done

  # Request
  if [[ "${quiet}" == false ]]; then
    _print_request "${method}" "${path}" "${auth}" "${body}" \
      ${extra_headers[@]+"${extra_headers[@]}"} -- ${files[@]+"${files[@]}"}
  fi

  LAST_STATUS="$(curl "${curl_args[@]}" "${BFF_URL}${path}")" \
    || demo_fail "Không gọi được BFF tại ${BFF_URL}. Ứng dụng đã chạy chưa?"
  LAST_BODY="$(cat "${body_file}")"

  # Response
  if [[ "${quiet}" == false ]]; then
    _print_response ${show_headers[@]+"${show_headers[@]}"}
  fi
}

_print_request() {
  local method="$1" path="$2" auth="$3" body="$4"
  shift 4
  local -a headers=() files=()
  while [[ $# -gt 0 && "$1" != "--" ]]; do headers+=("$1"); shift; done
  [[ "${1:-}" == "--" ]] && shift
  files=("$@")

  local lines=""
  [[ "${auth}" == true ]] && lines+="Authorization: Bearer <token của khách hàng>"$'\n'
  local header
  for header in ${headers[@]+"${headers[@]}"}; do lines+="${header}"$'\n'; done

  local pretty_body=""
  if [[ -n "${body}" ]]; then
    pretty_body="$(_pretty "$(_redact_json "${body}")")"
  fi
  local file_lines="" file name value file_path mime
  for file in ${files[@]+"${files[@]}"}; do
    name="${file%%=*}"
    value="${file#*=}"
    if [[ "${value}" == @* ]]; then
      file_path="${value#@}"
      file_path="${file_path%%;*}"
      mime="$(printf '%s' "${value}" | sed -n 's/.*;type=//p')"
      file_lines+="${name}: <file $(basename "${file_path}"), ${mime:-binary}, $(wc -c <"${file_path}" | tr -d ' ') byte>"$'\n'
    else
      file_lines+="${name}: ${value}"$'\n'
    fi
  done

  printf '%s→ Script gửi tới BFF: %s %s%s\n' "${C_CYAN}" "${method}" "${path}" "${C_RESET}"
  [[ -n "${lines}" ]] && printf '%s' "${lines}" | _indent | sed "s/^/${C_DIM}/;s/\$/${C_RESET}/"
  [[ -n "${pretty_body}" ]] && printf '%s\n' "${pretty_body}" | _indent
  [[ -n "${file_lines}" ]] && printf '%s' "${file_lines}" | _indent

  _md '**→ Script gửi tới BFF**' '' '```http' "${method} ${path}"
  [[ -n "${lines}" ]] && _md "${lines%$'\n'}"
  if [[ -n "${pretty_body}" ]]; then _md "" "${pretty_body}"; fi
  if [[ -n "${file_lines}" ]]; then _md "" "multipart/form-data" "${file_lines%$'\n'}"; fi
  _md '```' ''
  _ev --arg method "${method}" --arg path "${path}" --argjson headers "$(_json_lines "${lines}")" \
    --arg body "${pretty_body}" --argjson files "$(_json_lines "${file_lines}")" \
    '{type: "request", method: $method, path: $path, headers: $headers,
      body: (if $body == "" then null else ($body | fromjson? // $body) end), files: $files}'
}

# Spring Boot does not send a reason phrase, so the demo adds the standard one.
_status_text() {
  case "$1" in
    200) echo "OK" ;;
    201) echo "Created" ;;
    202) echo "Accepted" ;;
    204) echo "No Content" ;;
    400) echo "Bad Request" ;;
    401) echo "Unauthorized" ;;
    403) echo "Forbidden" ;;
    404) echo "Not Found" ;;
    409) echo "Conflict" ;;
    413) echo "Payload Too Large" ;;
    415) echo "Unsupported Media Type" ;;
    422) echo "Unprocessable Entity" ;;
    428) echo "Precondition Required" ;;
    500) echo "Internal Server Error" ;;
    502) echo "Bad Gateway" ;;
    503) echo "Service Unavailable" ;;
    504) echo "Gateway Timeout" ;;
    *) echo "" ;;
  esac
}

_print_response() {
  local reason
  reason="$(_status_text "${LAST_STATUS}")"
  local color="${C_GREEN}"
  [[ "${LAST_STATUS}" -ge 400 ]] && color="${C_YELLOW}"

  local header_lines="" name value
  for name in "$@"; do
    value="$(response_header "${name}")"
    [[ -n "${value}" ]] && header_lines+="${name}: ${value}"$'\n'
  done
  local pretty_body
  pretty_body="$(_pretty "${LAST_BODY}")"

  if [[ "${DEMO_EXPECT_KIND}" == response ]]; then
    local expected actual
    expected="HTTP ${DEMO_EXPECT_STATUS} $(_status_text "${DEMO_EXPECT_STATUS}")"$'\n\n'"$(printf '%s' "${DEMO_EXPECT_TEXT}" | jq .)"
    actual="HTTP ${LAST_STATUS} ${reason}"$'\n'"${header_lines}"$'\n'"${pretty_body}"
    printf '%s← BFF trả về%s\n' "${C_CYAN}" "${C_RESET}"
    _md '**← BFF trả về**' ''
    _demo_print_expected "${expected}" http
    printf '   %sThực tế:%s\n' "${C_BOLD}${C_MAGENTA}" "${C_RESET}"
    printf '%s\n' "${actual}" | sed "s/^/     ${C_MAGENTA}/; s/\$/${C_RESET}/"
    _md '**Thực tế:**' '' '```http' "${actual}" '```' ''
    local differences
    differences="$(_demo_diff_response)"
    _demo_response_event "${header_lines}" "$(jq -cn \
      --arg status "${DEMO_EXPECT_STATUS}" --arg reason "$(_status_text "${DEMO_EXPECT_STATUS}")" \
      --arg body "${DEMO_EXPECT_TEXT}" --argjson why "$(_json_lines "${DEMO_EXPECT_WHY}")" \
      --argjson filled "$(_demo_filled_json "${expected}")" \
      --argjson differences "$(_json_lines "${differences}")" \
      '{status: ($status | tonumber), reason: $reason, body: ($body | fromjson), why: $why,
        filled: $filled, differences: $differences, ok: ($differences | length == 0)}')"
    _demo_verdict "${differences}"
    return 0
  fi

  printf '%s← BFF trả về: %s %s%s\n' "${color}" "${LAST_STATUS}" "${reason}" "${C_RESET}"
  [[ -n "${header_lines}" ]] && printf '%s' "${header_lines}" | _indent \
    | sed "s/^/${C_DIM}/;s/\$/${C_RESET}/"
  printf '%s\n' "${pretty_body}" | _indent

  _md '**← BFF trả về**' '' '```http' "HTTP ${LAST_STATUS} ${reason}"
  [[ -n "${header_lines}" ]] && _md "${header_lines%$'\n'}"
  _md "" "${pretty_body}" '```' ''
  _demo_response_event "${header_lines}" null
}

# _demo_response_event HEADER_LINES CHECK_JSON   (CHECK_JSON: the expectation and verdict, or null)
_demo_response_event() {
  _ev --arg status "${LAST_STATUS}" --arg reason "$(_status_text "${LAST_STATUS}")" \
    --argjson headers "$(_json_lines "$1")" --arg body "${LAST_BODY}" --argjson check "$2" \
    '{type: "response", status: ($status | tonumber? // $status), reason: $reason,
      headers: $headers, body: (if $body == "" then null else ($body | fromjson? // $body) end),
      check: $check}'
}

# The registered values that TEXT contains, as [{value, source}].
_demo_filled_json() {
  local i list='[]'
  for ((i = 0; i < ${#DEMO_FILLED_VALUES[@]}; i++)); do
    [[ "$1" == *"${DEMO_FILLED_VALUES[$i]}"* ]] && list="$(printf '%s' "${list}" | jq -c \
      --arg v "${DEMO_FILLED_VALUES[$i]}" --arg s "${DEMO_FILLED_SOURCES[$i]}" \
      '. + [{value: $v, source: $s}]')"
  done
  printf '%s' "${list}"
}

# Fails early, with a clear message, when an application is not running.
require_apps() {
  local name url
  for name in BFF SAGA SIMULATOR; do
    case "${name}" in
      BFF) url="${BFF_URL}" ;;
      SAGA) url="${SAGA_URL}" ;;
      SIMULATOR) url="${SIMULATOR_URL}" ;;
    esac
    curl -fsS --connect-timeout 2 --max-time 5 "${url}/actuator/health" 2>/dev/null \
      | jq -e '.status == "UP"' >/dev/null 2>&1 \
      || demo_fail "${name} chưa chạy tại ${url}. Khởi động bằng: bash scripts/local/start-apps.sh"
  done
  [[ -s "${DEMO_RUN_DIR}/started-at" ]] || saga_sql "SELECT now();" >"${DEMO_RUN_DIR}/started-at"
}

# ---------------------------------------------------------------------------
# Databases (read-only, through the local PostgreSQL container)
# ---------------------------------------------------------------------------

_psql() {
  local database="$1" user="$2" password="$3" sql="$4"
  docker compose --project-directory "${DEMO_ROOT_DIR}" --env-file "${DEMO_ENV_FILE}" \
    exec -T -e PGPASSWORD="${password}" postgresql \
    psql -X -qAt --set=ON_ERROR_STOP=1 --username="${user}" --dbname="${database}" \
    --command="${sql}"
}

# Runs SQL on the Saga database and prints the result, one row per line, '|' between columns.
saga_sql() { _psql "${SAGA_DB_NAME}" "${SAGA_DB_USER}" "${SAGA_DB_PASSWORD}" "$1"; }

# Runs SQL on the Simulator database.
sim_sql() { _psql "${SIMULATOR_DB_NAME}" "${SIMULATOR_DB_USER}" "${SIMULATOR_DB_PASSWORD}" "$1"; }

# Prints the result of a query as an aligned table with a header line, for the reader.
#   show_table "Caption" "col1|col2" "$(saga_sql "SELECT ...")"
show_table() {
  local caption="$1" header="$2" rows="$3" kind="${4:-table}"
  printf '%s%s%s\n' "${C_DIM}" "${caption}" "${C_RESET}"
  local table
  table="$( { printf '%s\n' "${header}"; [[ -n "${rows}" ]] && printf '%s\n' "${rows}"; } \
    | column -t -s '|')"
  printf '%s\n' "${table}" | _indent
  _md '' "${caption}" '' '```text' "${table}" '```' ''
  _ev --arg kind "${kind}" --arg caption "${caption}" --arg header "${header}" --arg rows "${rows}" \
    '{type: $kind, caption: $caption, header: ($header | split("|")),
      rows: ($rows | split("\n") | map(select(length > 0) | split("|")))}'
}

# Shows events in time order. Each row is TIME|SOURCE|EVENT, with TIME as HH:MM:SS.mmm.
# The HTML report draws it as a time line with the time between events.
#   demo_timeline "Caption" "$(printf '%s\n' "10:00:01.000|Saga|...")"
demo_timeline() { show_table "$1" "giờ|nguồn|sự kiện" "$2" timeline; }

# Gives the reader an optional way to check stored data: the exact read-only command, what is
# expected (see "Expectations") and why.
#   expect_rows <<EOF ... EOF
#   demo_verify saga|simulator "What the rows show" "SELECT ..."
#
# The script also runs the same command silently. It prints the actual result and stops only when it
# does not match, or when there is no expectation to compare with. VERIFY_ROWS gets the rows in
# plain form ('|' between columns). Values registered with demo_filled are colored in the command
# and listed under it.
demo_verify() {
  local target="$1" label="$2" sql output command shown expected=""
  sql="$(printf '%s' "$3" | tr '\n' ' ' | tr -s ' ' | sed 's/^ //; s/ $//')"
  [[ $# -eq 3 ]] || demo_fail "demo_verify: thừa tham số sau câu SQL."
  if [[ "${DEMO_EXPECT_KIND}" == rows ]]; then
    expected="$(_demo_render_rows)" || demo_fail "Không dựng được bảng kỳ vọng cho: ${label}"
  fi
  [[ "${target}" == saga || "${target}" == simulator ]] \
    || demo_fail "demo_verify: database không hợp lệ: ${target}"
  command="scripts/demo/sql.sh ${target} \"${sql}\""

  output="$("${DEMO_ROOT_DIR}/scripts/demo/sql.sh" "${target}" "${sql}")" \
    || demo_fail "Không chạy được lệnh xác minh: ${command}"
  VERIFY_ROWS="$("${DEMO_ROOT_DIR}/scripts/demo/sql.sh" "${target}" "${sql}" --plain)" \
    || demo_fail "Không chạy được lệnh xác minh: ${command}"

  shown="$(_demo_color_filled "${command}" "${C_CYAN}")"

  printf '\n%sHướng dẫn xác minh: %s%s\n' "${C_CYAN}${C_BOLD}" "${label}" "${C_RESET}"
  printf '   %sChạy từ thư mục gốc repo:%s\n' "${C_BOLD}" "${C_RESET}"
  printf '     %s$ %s%s\n' "${C_CYAN}" "${shown}" "${C_RESET}"
  # <details> keeps the block closed in the recorded Markdown too.
  _md '' '<details>' "<summary><b>Hướng dẫn xác minh: ${label}</b></summary>" '' \
    '**Chạy từ thư mục gốc repo:**' '' '```bash' "${command}" '```' ''
  if [[ -n "${expected}" ]]; then
    _demo_print_expected "${expected}" text
  else
    _demo_print_filled_in "${command}"
  fi

  local differences=""
  [[ -n "${expected}" ]] && differences="$(_demo_diff_rows "${output}")"
  if [[ -z "${expected}" || -n "${differences}" ]]; then
    printf '   %sThực tế:%s\n' "${C_BOLD}${C_MAGENTA}" "${C_RESET}"
    printf '%s\n' "${output}" | sed "s/^/   ${C_MAGENTA}/; s/\$/${C_RESET}/"
    _md '**Thực tế:**' '' '```text' "${output}" '```' ''
  fi
  _ev --arg label "${label}" --arg target "${target}" --arg command "${command}" \
    --argjson filled "$(_demo_filled_json "${command}"$'\n'"${DEMO_EXPECT_TEXT}")" \
    --arg expectedRows "$([[ -n "${expected}" ]] && printf '%s' "${DEMO_EXPECT_TEXT}")" \
    --arg expectedText "${expected}" --arg actualText "${output}" --arg actualRows "${VERIFY_ROWS}" \
    --argjson why "$(_json_lines "${DEMO_EXPECT_WHY}")" \
    --argjson differences "$(_json_lines "${differences}")" \
    'def cells: split("\n") | map(select(length > 0) | split("|"));
     {type: "verify", label: $label, target: $target, command: $command,
      filled: $filled, why: $why,
      expected: (if $expectedRows == "" then null
        else ($expectedRows | cells) as $r | {header: $r[0], rows: $r[1:], text: $expectedText} end),
      actual: {header: ($actualText | split("\n")[0] | split("|") | map(gsub("^\\s+|\\s+$"; ""))),
        rows: ($actualRows | cells), text: $actualText},
      differences: $differences,
      ok: (if $expectedRows == "" then null else ($differences | length == 0) end)}'
  if [[ -n "${differences}" ]]; then
    _demo_verdict "${differences}"
  fi
  _md '</details>' ''
  _demo_reset_expectation
  _output_hidden || : >"${DEMO_WORK_DIR}/verified"
  return 0
}


# ---------------------------------------------------------------------------
# Simulator: fault switch and call journal
# ---------------------------------------------------------------------------

# The fault names that the Simulator knows, read from its source code.
_sim_known_faults() {
  sed -n 's/^ *\([A-Z][A-Z_]*\)(".*/\1/p' "${DEMO_FAULT_ENUM_FILE}"
}

# A Vietnamese description of each fault, for the demo output.
# A fault that is missing here falls back to the English description in the enum.
_sim_fault_description() {
  case "$1" in
    AML_HARD_HIT) echo "AML luôn trả kết quả trùng khớp nghiêm trọng (HARD_HIT)" ;;
    CIC_TIMEOUT) echo "CIC giữ request cho tới khi hết thời gian chờ" ;;
    RULE_REJECT) echo "Rule Engine luôn từ chối hồ sơ" ;;
    CRM_UNAVAILABLE) echo "CRM không phản hồi" ;;
    CORE_BALANCE_UNAVAILABLE) echo "Core Banking không trả được số dư" ;;
    DMS_UNAVAILABLE) echo "hệ thống lưu tài liệu (DMS) không phản hồi" ;;
    UNDERWRITING_PROVIDER_UNAVAILABLE) echo "các hệ thống thẩm định không phản hồi" ;;
    FEE_DECLINED) echo "dịch vụ thu phí từ chối mọi lệnh thu phí mới" ;;
    FEE_UNAVAILABLE) echo "dịch vụ thu phí không phản hồi" ;;
    CORE_REJECTED) echo "Core Banking từ chối lệnh chuyển tiền mới vì tài khoản nhận đã đóng" ;;
    CORE_UNKNOWN_OUTCOME) echo "Core Banking hạch toán xong nhưng không trả kết quả về" ;;
    *) sed -n "s/^ *$1(\"\\(.*\\)\").*/\\1/p" "${DEMO_FAULT_ENUM_FILE}" ;;
  esac
}

_sim_write_fault() {
  sim_sql "UPDATE simulator_fault_profile
    SET active_profile = '$1', description = 'Set by a demo script.', updated_at = now()
    WHERE profile_key = 'ACTIVE';"
}

# Turns on one Simulator fault, for example: sim_fault CRM_UNAVAILABLE
# The Simulator reads this value on every call, so it applies at once. The demo turns the fault
# off again when it ends, even when it fails.
sim_fault() {
  local profile="$1"
  _sim_known_faults | grep -qx "${profile}" || demo_fail "Simulator không có lỗi giả lập tên ${profile}."
  _sim_write_fault "${profile}" >/dev/null || demo_fail "Không đổi được lỗi giả lập của Simulator."
  [[ "$(sim_sql "SELECT active_profile FROM simulator_fault_profile
      WHERE profile_key = 'ACTIVE';")" == "${profile}" ]] \
    || demo_fail "Lỗi giả lập của Simulator chưa chuyển sang ${profile}."
  if [[ "${profile}" == NONE ]]; then
    DEMO_FAULT_CHANGED=false
    demo_action "Script tắt lỗi giả lập: các hệ thống bên ngoài hoạt động bình thường trở lại"
  else
    DEMO_FAULT_CHANGED=true
    demo_action "Script bật lỗi giả lập ${profile} trên Simulator: $(_sim_fault_description "${profile}")"
  fi
}

# Counts the recorded calls of one kind for one correlation ID.
sim_call_count() {
  sim_sql "SELECT count(*) FROM simulator_call_journal
    WHERE correlation_id = '$1'::uuid AND call_name = '$2';"
}

# ---------------------------------------------------------------------------
# Waiting
# ---------------------------------------------------------------------------

# Repeats a command until it prints the expected value or the time runs out.
#   wait_for "What we wait for" SECONDS EXPECTED COMMAND...
# Prints the last value in WAIT_RESULT.
WAIT_RESULT=""
wait_for() {
  local description="$1" seconds="$2" expected="$3"
  shift 3
  local deadline=$(($(date +%s) + seconds))
  _say '  %sĐang chờ: %s…%s\n' "${C_DIM}" "${description}" "${C_RESET}"
  while :; do
    WAIT_RESULT="$("$@" 2>/dev/null || true)"
    [[ "${WAIT_RESULT}" == "${expected}" ]] && break
    if [[ $(date +%s) -ge ${deadline} ]]; then
      demo_fail "${description}: vẫn là '${WAIT_RESULT}' sau ${seconds} giây (mong đợi '${expected}')"
    fi
    sleep 0.5
  done
  _check_pass "${description}: ${expected}"
}
