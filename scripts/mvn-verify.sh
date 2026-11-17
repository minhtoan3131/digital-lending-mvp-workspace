#!/usr/bin/env bash
# Runs the verify phase (*Test first, then *IT) of one application with compact output.
# A name ending in "IT" runs in the integration-test phase; any other name runs in the
# unit-test phase. With no names, everything runs. *IT needs Docker (Testcontainers).
# Run it from anywhere; the script finds the application directory itself.
#
# Usage:
#   scripts/mvn-verify.sh <app> [--clean|-c] [names...]
#
#   <app> is one of: bff | saga | simulator
#
# Examples:
#   scripts/mvn-verify.sh saga                                    # all *Test, then all *IT
#   scripts/mvn-verify.sh saga UserApiIT OrderApiIT               # only these ITs
#   scripts/mvn-verify.sh saga UserServiceTest UserApiIT          # the given tests + ITs
#   scripts/mvn-verify.sh saga UserApiIT#shouldReturn404+shouldReturn201
#   scripts/mvn-verify.sh saga UserServiceTest#a+b UserApiIT#c    # mix of classes/methods
#   scripts/mvn-verify.sh saga --clean [names...]                 # run "clean" first
#
# Shortcuts: scripts/mvn-verify-bff.sh, mvn-verify-saga.sh, mvn-verify-simulator.sh

if [ $# -eq 0 ] || [ "$1" = "-h" ] || [ "$1" = "--help" ]; then
  sed -n '2,/^$/p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
  exit 0
fi

MVN_APP="$1"
shift

source "$(dirname "${BASH_SOURCE[0]}")/lib-mvn.sh"

unit=""
it=""
MVN_CLEAN=""
for a in "$@"; do
  case "$a" in
    --clean|-c) MVN_CLEAN=1; continue ;;
  esac
  cls="${a%%#*}"   # strip the #method part before checking the class name suffix
  if [[ "$cls" == *IT ]]; then
    it="${it:+$it,}$a"
  else
    unit="${unit:+$unit,}$a"
  fi
done

args=(verify)
if [ -n "$unit$it" ]; then
  # A phase with nothing specified is pointed at a dummy name so it runs nothing
  args+=("-Dtest=${unit:-__none__}" "-Dit.test=${it:-__none__}")
  args+=(-Dsurefire.failIfNoSpecifiedTests=false -Dit.failIfNoSpecifiedTests=false)
fi

run_mvn "${args[@]}"
exit $?
