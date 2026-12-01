#!/usr/bin/env bash
set -euo pipefail

### Reads or resets the local Simulator call journal.
### This script does not call public business APIs.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

usage() {
  cat <<'EOF'
Usage:
  scripts/tools/simulator-journal.sh list
  scripts/tools/simulator-journal.sh list --correlation-id <UUID>
  scripts/tools/simulator-journal.sh list --operation-id <OPERATION_ID>
  scripts/tools/simulator-journal.sh reset

Examples:
  scripts/tools/simulator-journal.sh list
  scripts/tools/simulator-journal.sh list --correlation-id 11111111-1111-4111-8111-111111111111
  scripts/tools/simulator-journal.sh list --operation-id fee-operation-001
  scripts/tools/simulator-journal.sh reset
EOF
}

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  echo "Create it from .env.local.example before using simulator journal commands." >&2
  exit 1
fi

if [[ $# -lt 1 ]]; then
  usage
  exit 1
fi

COMMAND="$1"
shift

trap 'echo "SIMULATOR_JOURNAL_FAILED command=${COMMAND}" >&2' ERR

set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

# An admin run must not take the gRPC port of the running Simulator. Port 0 picks a free port.
export SIMULATOR_GRPC_PORT=0

cd "${ROOT_DIR}/external-systems-simulator"

case "${COMMAND}" in
  list)
    FILTER_ARGUMENT=""

    if [[ $# -eq 2 && "$1" == "--correlation-id" ]]; then
      FILTER_ARGUMENT=" --correlation-id=$2"
    elif [[ $# -eq 2 && "$1" == "--operation-id" ]]; then
      FILTER_ARGUMENT=" --operation-id=$2"
    elif [[ $# -ne 0 ]]; then
      echo "ERROR: unsupported journal list arguments." >&2
      usage
      exit 1
    fi

    RUN_ARGUMENTS="--spring.main.web-application-type=none"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --spring.main.banner-mode=off"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --logging.level.root=WARN"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --digital-lending.simulator.admin.command=journal"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --journal-command=list${FILTER_ARGUMENT}"

    SPRING_PROFILES_ACTIVE=local ./mvnw -q spring-boot:run \
      -Dspring-boot.run.arguments="${RUN_ARGUMENTS}"

    echo "SIMULATOR_JOURNAL_LIST_OK"
    ;;

  reset)
    if [[ $# -ne 0 ]]; then
      echo "ERROR: reset does not accept arguments." >&2
      usage
      exit 1
    fi

    RUN_ARGUMENTS="--spring.main.web-application-type=none"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --spring.main.banner-mode=off"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --logging.level.root=WARN"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --digital-lending.simulator.admin.command=journal"
    RUN_ARGUMENTS="${RUN_ARGUMENTS} --journal-command=reset"

    SPRING_PROFILES_ACTIVE=local ./mvnw -q spring-boot:run \
      -Dspring-boot.run.arguments="${RUN_ARGUMENTS}"

    echo "SIMULATOR_JOURNAL_RESET_OK"
    ;;

  *)
    echo "ERROR: unsupported simulator journal command: ${COMMAND}" >&2
    usage
    exit 1
    ;;
esac
