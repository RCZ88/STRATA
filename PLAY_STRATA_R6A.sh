#!/usr/bin/env bash
# STRATA convenience wrapper - the verified launcher is scripts/round6a/play_interactive.sh
DIR=$(cd "$(dirname "$0")" && pwd)
exec bash "$DIR/scripts/round6a/play_interactive.sh" "$@"
