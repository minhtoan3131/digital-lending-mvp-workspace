#!/usr/bin/env bash

# Script reset sạch hạ tầng local MVP bằng cách xóa container và volume Docker Compose.
# Đây là thao tác phá hủy dữ liệu local của PostgreSQL, Keycloak và DMS volume.
# Bắt buộc truyền --force để tránh xóa nhầm dữ liệu khi thao tác.

set -euo pipefail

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
