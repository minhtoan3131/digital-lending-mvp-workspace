#!/usr/bin/env bash
set -euo pipefail

ENV_FILE=".env.local"
DMS_VOLUME_NAME="digital_lending_dms_binary_volume"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: ${ENV_FILE} not found." >&2
  echo "Create it with:" >&2
  echo "  cp .env.local.example .env.local" >&2
  echo "  chmod 600 .env.local" >&2
  exit 1
fi

if ! docker info >/dev/null 2>&1; then
  echo "ERROR: Docker is not running or not accessible." >&2
  exit 1
fi

echo "Ensuring DMS binary volume exists: ${DMS_VOLUME_NAME}"
docker volume create "${DMS_VOLUME_NAME}" >/dev/null

echo "Starting local infrastructure: postgresql redis keycloak"
docker compose --env-file "${ENV_FILE}" up -d postgresql redis keycloak

echo "Current containers:"
docker compose --env-file "${ENV_FILE}" ps

echo
echo "Run health check:"
echo "  ./scripts/health-check.sh"