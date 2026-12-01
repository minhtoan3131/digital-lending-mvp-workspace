#!/usr/bin/env bash
#
# Deletes the local containers and volumes: all PostgreSQL, Keycloak and DMS data. This cannot be
# undone. It needs --force so that nobody runs it by mistake. Start again with start-infra.sh.
#
# Usage: scripts/local/reset-infra.sh --force   (works from any directory)

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "${ROOT_DIR}"

ENV_FILE=".env.local"
DMS_VOLUME_NAME="digital_lending_dms_binary_volume"

if [[ "${1:-}" != "--force" ]]; then
  echo "This command removes local containers and volumes for the MVP infrastructure." >&2
  echo "It will delete PostgreSQL, Keycloak and DMS local volume data." >&2
  echo >&2
  echo "Usage:" >&2
  echo "  $0 --force" >&2
  exit 1
fi

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: ${ENV_FILE} not found." >&2
  exit 1
fi

echo "Resetting local infrastructure volumes..."
docker compose --env-file "${ENV_FILE}" down -v --remove-orphans

# No service mounts the DMS volume, so "down -v" keeps it. Remove it here.
docker volume rm --force "${DMS_VOLUME_NAME}" >/dev/null

echo "LOCAL_INFRASTRUCTURE_RESET_OK"
