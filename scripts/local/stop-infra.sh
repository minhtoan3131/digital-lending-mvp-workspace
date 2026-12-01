#!/usr/bin/env bash
#
# Stops the local containers and keeps every volume, so no data is lost.
#
# Usage: scripts/local/stop-infra.sh   (works from any directory)

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "${ROOT_DIR}"

ENV_FILE=".env.local"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: ${ENV_FILE} not found." >&2
  exit 1
fi

echo "Stopping local containers and keeping volumes..."
docker compose --env-file "${ENV_FILE}" down

echo "LOCAL_INFRASTRUCTURE_STOPPED"
