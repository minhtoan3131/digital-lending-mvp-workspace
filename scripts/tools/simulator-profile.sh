#!/usr/bin/env bash
set -euo pipefail

### Manages the local Simulator fault profile.
### This script does not call public business APIs.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

usage() {
  cat <<'EOF'
Usage:
  scripts/tools/simulator-profile.sh show
  scripts/tools/simulator-profile.sh set <PROFILE>
  scripts/tools/simulator-profile.sh reset

Examples:
  scripts/tools/simulator-profile.sh show
  scripts/tools/simulator-profile.sh set CRM_UNAVAILABLE
  scripts/tools/simulator-profile.sh reset
EOF
}

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  echo "Create it from .env.local.example before using simulator profile commands." >&2
  exit 1
fi

if [[ $# -lt 1 ]]; then
  usage
  exit 1
fi

COMMAND="$1"

trap 'echo "SIMULATOR_PROFILE_FAILED command=${COMMAND}" >&2' ERR

set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

# An admin run must not take the gRPC port of the running Simulator. Port 0 picks a free port.
export SIMULATOR_GRPC_PORT=0

cd "${ROOT_DIR}/external-systems-simulator"

case "${COMMAND}" in
  show)
    SPRING_PROFILES_ACTIVE=local ./mvnw -q spring-boot:run \
      -Dspring-boot.run.arguments="--spring.main.web-application-type=none --digital-lending.simulator.admin.command=profile --profile-command=show"

    echo "SIMULATOR_PROFILE_SHOW_OK"
    ;;

  set)
    if [[ $# -ne 2 ]]; then
      echo "ERROR: profile name is required." >&2
      usage
      exit 1
    fi

    PROFILE="$2"

    SPRING_PROFILES_ACTIVE=local ./mvnw -q spring-boot:run \
      -Dspring-boot.run.arguments="--spring.main.web-application-type=none --digital-lending.simulator.admin.command=profile --profile-command=set --profile=${PROFILE}"

    echo "SIMULATOR_PROFILE_SET_OK profile=${PROFILE}"
    ;;

  reset)
    SPRING_PROFILES_ACTIVE=local ./mvnw -q spring-boot:run \
      -Dspring-boot.run.arguments="--spring.main.web-application-type=none --digital-lending.simulator.admin.command=profile --profile-command=reset"

    echo "SIMULATOR_PROFILE_RESET_OK"
    ;;

  *)
    echo "ERROR: unsupported simulator profile command: ${COMMAND}" >&2
    usage
    exit 1
    ;;
esac