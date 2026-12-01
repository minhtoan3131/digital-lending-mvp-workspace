#!/usr/bin/env bash
#
# Runs one read-only SQL query on a local database and prints the result the way psql prints it.
#
# The demos print this exact command next to each result they check, so a reader can run the same
# query and see the stored data with their own eyes. The query runs in a read-only transaction:
# INSERT, UPDATE and DELETE fail.
#
# Usage:
#   scripts/demo/sql.sh saga|simulator "SELECT ..." [--plain]
#
#   saga        the Saga database (loan applications, disbursement transactions, ...)
#   simulator   the Simulator database (the external systems: Core Banking, fee service, DMS, ...)
#   --plain     one row per line, '|' between columns, no header. The demos use it for checks.
#
# Needs: the local PostgreSQL container running (scripts/local/start-infra.sh).

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.local"

usage() {
  sed -n '2,/^$/p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

[[ $# -ge 2 ]] || usage 1
target="$1"
sql="$2"
format=(--pset=pager=off)
if [[ $# -ge 3 ]]; then
  [[ "$3" == --plain ]] || usage 1
  format=(--no-align --tuples-only)
fi

[[ -f "${ENV_FILE}" ]] || { echo "Missing .env.local. Create it from .env.local.example." >&2; exit 1; }
set -a
# shellcheck source=/dev/null
source "${ENV_FILE}"
set +a

case "${target}" in
  saga) database="${SAGA_DB_NAME}" user="${SAGA_DB_USER}" password="${SAGA_DB_PASSWORD}" ;;
  simulator)
    database="${SIMULATOR_DB_NAME}" user="${SIMULATOR_DB_USER}" password="${SIMULATOR_DB_PASSWORD}"
    ;;
  *) usage 1 ;;
esac

docker compose --project-directory "${ROOT_DIR}" --env-file "${ENV_FILE}" \
  exec -T -e PGPASSWORD="${password}" -e PGOPTIONS="-c default_transaction_read_only=on" \
  postgresql psql -X --quiet --set=ON_ERROR_STOP=1 "${format[@]}" \
  --username="${user}" --dbname="${database}" --command="${sql}"
