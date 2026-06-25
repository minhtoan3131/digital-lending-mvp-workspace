#!/usr/bin/env bash

# Script dừng các container local của MVP nhưng giữ nguyên volume dữ liệu.
# Dùng khi muốn tắt môi trường local tạm thời mà không mất database, Redis data, Keycloak data hoặc DMS binary volume.

set -euo pipefail

ENV_FILE=".env.local"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: ${ENV_FILE} not found." >&2
  exit 1
fi

echo "Stopping local containers and keeping volumes..."
docker compose --env-file "${ENV_FILE}" down

echo "LOCAL_INFRASTRUCTURE_STOPPED"
