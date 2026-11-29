#!/usr/bin/env bash
set -euo pipefail

### Runs local Simulator seed foundation.
### This script does not run any business flow.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: .env.local not found." >&2
  echo "Create it from .env.local.example before running seed." >&2
  exit 1
fi

set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

# An admin run must not take the gRPC port of the running Simulator. Port 0 picks a free port.
export SIMULATOR_GRPC_PORT=0

cd "${ROOT_DIR}/external-systems-simulator"

SPRING_PROFILES_ACTIVE=local ./mvnw -q spring-boot:run \
  -Dspring-boot.run.arguments="--spring.main.web-application-type=none --digital-lending.simulator.admin.command=seed"

echo "SIMULATOR_SEED_OK"
