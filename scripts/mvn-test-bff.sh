#!/usr/bin/env bash
# Shortcut: runs mvn-test.sh for the bff application. See mvn-test.sh for usage.
exec "$(dirname "${BASH_SOURCE[0]}")/mvn-test.sh" bff "$@"
