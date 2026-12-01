#!/usr/bin/env bash

# Builds and verifies the three applications one by one, each with its own Maven Wrapper. There
# is no shared parent build.
#
# Usage: scripts/build/build-all.sh   (works from any directory)

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

APPLICATIONS=(
  "lending-bff-gateway"
  "lending-saga-orchestrator"
  "external-systems-simulator"
)

echo "BUILD_ALL_START"
echo "ROOT_DIR=${ROOT_DIR}"

for app in "${APPLICATIONS[@]}"; do
  APP_DIR="${ROOT_DIR}/${app}"

  echo
  echo "============================================================"
  echo "Building ${app}"
  echo "============================================================"

  if [[ ! -d "${APP_DIR}" ]]; then
    echo "ERROR: Application directory not found: ${APP_DIR}" >&2
    exit 1
  fi

  if [[ ! -f "${APP_DIR}/pom.xml" ]]; then
    echo "ERROR: pom.xml not found in: ${APP_DIR}" >&2
    exit 1
  fi

  if [[ ! -x "${APP_DIR}/mvnw" ]]; then
    echo "ERROR: Maven Wrapper is missing or not executable: ${APP_DIR}/mvnw" >&2
    echo "Run: chmod +x ${APP_DIR}/mvnw" >&2
    exit 1
  fi

  (
    cd "${APP_DIR}"
    ./mvnw clean verify
  )

  echo "BUILD_OK app=${app}"
done

echo
echo "BUILD_ALL_OK"
