#!/usr/bin/env bash
# ROUND 9: run the shipped-asset parse sweep with the strict structure
# adapter (scratch CWD, disposable, no save writes).
set -uo pipefail
ROOT="/home/z/my-project/blockforge"
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2/bin"
RUN_DIR="/home/z/my-project/work/round9/commitA_parse_sweep"
rm -rf "$RUN_DIR"; mkdir -p "$RUN_DIR"
cd "$RUN_DIR"
CP="$ROOT/build/classes:$ROOT/src/main/resources:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
"$JDK/java" -cp "$CP" bf.debug.SpatialProbe --parse-sweep
EXIT=$?
echo "PARSE_SWEEP_EXIT=$EXIT"
exit $EXIT
