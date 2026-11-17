#!/usr/bin/env bash
# Runs the test phase (*Test) of one application with compact output.
# Run it from anywhere; the script finds the application directory itself.
#
# Usage:
#   scripts/mvn-test.sh <app> [--clean|-c] [names...]
#
#   <app> is one of: bff | saga | simulator
#
# Examples:
#   scripts/mvn-test.sh saga                                   # all *Test
#   scripts/mvn-test.sh saga UserServiceTest OrderServiceTest  # several classes
#   scripts/mvn-test.sh saga UserServiceTest#shouldCreate      # a single method
#   scripts/mvn-test.sh saga UserServiceTest#a+b OrderTest     # several methods + a class
#   scripts/mvn-test.sh saga 'User*Test'                       # wildcard (needs quotes)
#   scripts/mvn-test.sh saga --clean [names...]                # run "clean" first
#
# Shortcuts: scripts/mvn-test-bff.sh, mvn-test-saga.sh, mvn-test-simulator.sh

if [ $# -eq 0 ] || [ "$1" = "-h" ] || [ "$1" = "--help" ]; then
  sed -n '2,/^$/p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
  exit 0
fi

MVN_APP="$1"
shift

source "$(dirname "${BASH_SOURCE[0]}")/lib-mvn.sh"

tests=""
MVN_CLEAN=""
for a in "$@"; do
  case "$a" in
    --clean|-c) MVN_CLEAN=1 ;;
    *)          tests="${tests:+$tests,}$a" ;;
  esac
done

args=(test)
if [ -n "$tests" ]; then
  args+=("-Dtest=$tests")
fi

run_mvn "${args[@]}"
exit $?
