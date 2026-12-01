#!/usr/bin/env bash
#
# Deletes the data that demo runs created and kept.
#
# A demo keeps its data, so a reader can run the printed checks (scripts/demo/sql.sh ...) again
# after it ends. Each run remembers what it created in .local/demo-runs/<run ID>/. This script
# deletes exactly that data: the loan applications, disbursement transactions, idempotency and
# audit rows of the run, the Simulator journal, fee, Core Banking and DMS rows, and the uploaded
# files. Data that the run did not create is never touched.
#
# Usage:
#   scripts/demo/cleanup.sh RUN_ID...   delete the data of these runs
#   scripts/demo/cleanup.sh --all       delete the data of every kept run
#   scripts/demo/cleanup.sh --list      list the kept runs, delete nothing
#
# Do not run it while a demo is running.

set -euo pipefail

# shellcheck source=lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

usage() {
  sed -n '2,/^$/p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

[[ $# -ge 1 ]] || usage 1
[[ ! -t 1 || -n "${NO_COLOR:-}" ]] && DEMO_COLOR=false
_demo_set_colors
# The output helpers compare against fd 9 to find hidden output.
exec 9>&1

kept_runs() {
  [[ -d "${DEMO_RUNS_DIR}" ]] || return 0
  find "${DEMO_RUNS_DIR}" -mindepth 1 -maxdepth 1 -type d -exec basename {} \; | sort
}

case "$1" in
  -h | --help) usage 0 ;;
  --list)
    runs="$(kept_runs)"
    if [[ -z "${runs}" ]]; then
      echo "Không có lần chạy demo nào còn giữ dữ liệu."
    else
      while IFS= read -r run; do
        printf '%s  %s\n' "${run}" "$(cat "${DEMO_RUNS_DIR}/${run}/demo" 2>/dev/null || true)"
      done <<<"${runs}"
    fi
    exit 0
    ;;
  --all) set -- $(kept_runs) ;;
esac

if [[ $# -eq 0 ]]; then
  echo "Không có lần chạy demo nào còn giữ dữ liệu."
  exit 0
fi

demo_load_env
failed=0
for run in "$@"; do
  # A run ID is a folder name; never let it point outside the runs folder.
  if [[ ! "${run}" =~ ^[0-9A-Za-z-]+$ || ! -d "${DEMO_RUNS_DIR}/${run}" ]]; then
    echo "Không tìm thấy lần chạy: ${run}. Xem danh sách bằng: scripts/demo/cleanup.sh --list" >&2
    failed=1
    continue
  fi
  if ! demo_delete_run "${DEMO_RUNS_DIR}/${run}"; then
    echo "CẢNH BÁO: không xóa hết được dữ liệu của lần chạy ${run}." >&2
    failed=1
  fi
done
exit "${failed}"
