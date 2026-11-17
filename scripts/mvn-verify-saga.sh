#!/usr/bin/env bash
# Shortcut: runs mvn-verify.sh for the saga application. See mvn-verify.sh for usage.
exec "$(dirname "${BASH_SOURCE[0]}")/mvn-verify.sh" saga "$@"
