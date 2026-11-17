#!/usr/bin/env bash
# Shortcut: runs mvn-test.sh for the simulator application. See mvn-test.sh for usage.
exec "$(dirname "${BASH_SOURCE[0]}")/mvn-test.sh" simulator "$@"
