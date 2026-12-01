#!/usr/bin/env bash
set -euo pipefail

# Stops the three applications started by start-apps.sh, using their PID files. It does not stop
# PostgreSQL or Keycloak.
#
# Usage: scripts/local/stop-apps.sh [--force]   (works from any directory)

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

PID_DIR="${ROOT_DIR}/.local/app-pids"

FORCE=false

usage() {
  echo "Usage: $0 [--force]" >&2
  echo "" >&2
  echo "Options:" >&2
  echo "  --force    Force kill application processes with SIGKILL" >&2
  echo "" >&2
  echo "Examples:" >&2
  echo "  $0" >&2
  echo "  $0 --force" >&2
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

if [[ $# -gt 1 ]]; then
  usage
  exit 1
fi

if [[ "${1:-}" == "--force" ]]; then
  FORCE=true
elif [[ $# -eq 1 ]]; then
  usage
  exit 1
fi

APPLICATIONS=(
  "lending-bff-gateway"
  "lending-saga-orchestrator"
  "external-systems-simulator"
)

is_running() {
  local pid="$1"
  kill -0 "${pid}" >/dev/null 2>&1
}

stop_app() {
  local app="$1"
  local pid_file="${PID_DIR}/${app}.pid"

  if [[ ! -f "${pid_file}" ]]; then
    echo "APP_NOT_RUNNING app=${app} reason=pid_file_not_found"
    return 0
  fi

  local pid
  pid="$(cat "${pid_file}")"

  if [[ ! "${pid}" =~ ^[0-9]+$ ]]; then
    echo "APP_PID_INVALID app=${app} pid=${pid}"
    rm -f "${pid_file}"
    return 0
  fi

  if ! is_running "${pid}"; then
    echo "APP_NOT_RUNNING app=${app} pid=${pid}"
    rm -f "${pid_file}"
    return 0
  fi

  if [[ "${FORCE}" == "true" ]]; then
    echo "APP_FORCE_STOPPING app=${app} pid=${pid}"
    kill -KILL "${pid}" >/dev/null 2>&1 || true
    rm -f "${pid_file}"
    echo "APP_STOPPED app=${app} pid=${pid}"
    return 0
  fi

  echo "APP_STOPPING app=${app} pid=${pid}"
  kill "${pid}" >/dev/null 2>&1 || true

  for _ in {1..15}; do
    if ! is_running "${pid}"; then
      rm -f "${pid_file}"
      echo "APP_STOPPED app=${app} pid=${pid}"
      return 0
    fi

    sleep 1

  done

  echo "APP_STILL_RUNNING app=${app} pid=${pid}"
  echo "Use: $0 --force" >&2
  exit 1
}

echo "STOP_APPS_START"
echo "ROOT_DIR=${ROOT_DIR}"
echo "PID_DIR=${PID_DIR}"

if [[ ! -d "${PID_DIR}" ]]; then
  echo "PID_DIR_NOT_FOUND"
  echo "STOP_APPS_OK"
  exit 0
fi

for app in "${APPLICATIONS[@]}"; do
  stop_app "${app}"
done

echo "STOP_APPS_OK"
