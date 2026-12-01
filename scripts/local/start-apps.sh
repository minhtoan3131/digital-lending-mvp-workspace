#!/usr/bin/env bash
set -euo pipefail

# Starts the three Spring Boot applications in the background with their Maven Wrappers, then
# waits until each one is healthy. Logs and PID files go to .local/app-logs and .local/app-pids.
# Start the infrastructure first: scripts/local/start-infra.sh
#
# Usage: scripts/local/start-apps.sh   (works from any directory)

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

PID_DIR="${ROOT_DIR}/.local/app-pids"
LOG_DIR="${ROOT_DIR}/.local/app-logs"

SPRING_PROFILE="${SPRING_PROFILE:-local}"

APPLICATIONS=(
  "external-systems-simulator:8082"
  "lending-saga-orchestrator:8081"
  "lending-bff-gateway:8080"
)

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  echo "Create it with:" >&2
  echo "  cp .env.local.example .env.local" >&2
  echo "  chmod 600 .env.local" >&2
  exit 1
fi

if ! command -v curl >/dev/null 2>&1; then
  echo "ERROR: curl is required but not found." >&2
  exit 1
fi

set -a

# shellcheck disable=SC1090

source "${ENV_FILE}"
set +a

mkdir -p "${PID_DIR}" "${LOG_DIR}"

port_in_use() {
  local port="$1"

  if command -v lsof >/dev/null 2>&1; then
    lsof -iTCP:"${port}" -sTCP:LISTEN -Pn >/dev/null 2>&1
  else
    return 1
  fi
}

wait_for_health() {
  local app="$1"
  local port="$2"
  local pid_file="$3"
  local log_file="$4"

  echo "Waiting for ${app} health on port ${port}..."

  for _ in {1..60}; do
    health_response="$(curl -fsS "http://127.0.0.1:${port}/actuator/health" 2>/dev/null || true)"

    if echo "${health_response}" | grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"'; then
      echo "APP_READY app=${app} port=${port}"
      return 0
    fi

    if [[ -f "${pid_file}" ]]; then
      local pid
      pid="$(cat "${pid_file}")"

      if ! kill -0 "${pid}" >/dev/null 2>&1; then
        echo "ERROR: ${app} process exited before becoming ready." >&2
        echo "Log file: ${log_file}" >&2
        exit 1
      fi
    fi

    sleep 2
  done

  echo "ERROR: ${app} did not become ready in time." >&2
  echo "Log file: ${log_file}" >&2
  exit 1
}

start_app() {
  local app="$1"
  local port="$2"

  local app_dir="${ROOT_DIR}/${app}"
  local pid_file="${PID_DIR}/${app}.pid"
  local log_file="${LOG_DIR}/${app}.log"

  if [[ ! -d "${app_dir}" ]]; then
    echo "ERROR: Application directory not found: ${app_dir}" >&2
    exit 1
  fi

  if [[ ! -f "${app_dir}/pom.xml" ]]; then
    echo "ERROR: pom.xml not found in: ${app_dir}" >&2
    exit 1
  fi

  if [[ ! -x "${app_dir}/mvnw" ]]; then
    echo "ERROR: Maven Wrapper is missing or not executable: ${app_dir}/mvnw" >&2
    echo "Run: chmod +x ${app_dir}/mvnw" >&2
    exit 1
  fi

  if [[ -f "${pid_file}" ]]; then
    local existing_pid
    existing_pid="$(cat "${pid_file}")"

    if kill -0 "${existing_pid}" >/dev/null 2>&1; then
      echo "APP_ALREADY_RUNNING app=${app} pid=${existing_pid} port=${port}"
      return 0
    fi

    rm -f "${pid_file}"

  fi

  if port_in_use "${port}"; then
    echo "ERROR: Port ${port} is already in use. Cannot start ${app}." >&2
    exit 1
  fi

  echo
  echo "============================================================"
  echo "Starting ${app}"
  echo "Port: ${port}"
  echo "Profile: ${SPRING_PROFILE}"
  echo "Log: ${log_file}"
  echo "============================================================"

  (
    cd "${app_dir}"

    SPRING_PROFILES_ACTIVE="${SPRING_PROFILE}" \
      SERVER_PORT="${port}" \
      nohup ./mvnw spring-boot:run >"${log_file}" 2>&1 &

    echo $! >"${pid_file}"

  )

  echo "APP_STARTED app=${app} pid=$(cat "${pid_file}") port=${port}"
  wait_for_health "${app}" "${port}" "${pid_file}" "${log_file}"
}

echo "START_APPS_START"
echo "ROOT_DIR=${ROOT_DIR}"
echo "PID_DIR=${PID_DIR}"
echo "LOG_DIR=${LOG_DIR}"

for item in "${APPLICATIONS[@]}"; do
  app="${item%%:*}"
  port="${item##*:}"

  start_app "${app}" "${port}"
done

echo
echo "START_APPS_OK"
echo
echo "Application URLs:"
echo "  external-systems-simulator  http://127.0.0.1:8082/actuator/health"
echo "  lending-saga-orchestrator   http://127.0.0.1:8081/actuator/health"
echo "  lending-bff-gateway         http://127.0.0.1:8080/actuator/health"
echo
echo "Logs:"
echo "  ${LOG_DIR}"
echo
echo "PIDs:"
echo "  ${PID_DIR}"
