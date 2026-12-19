#!/bin/sh
# GLGate harness (reconstructed): run a STRATA_GLGATE_MODE gate under Xvfb.
# Usage: STRATA_GLGATE_MODE=uiprod GLGATE_TIMEOUT=900 bash scripts/run_glgate.sh
# (disposable saves only - gates boot the real game)
cd "$(dirname "$0")/.." || exit 1
CP="build/classes:src/main/resources:$(ls lib/*.jar | tr '\n' ':')"
MODE="${STRATA_GLGATE_MODE:-uiprod}"
TIMEOUT="${GLGATE_TIMEOUT:-900}"
echo "[glgate] mode=$MODE timeout=${TIMEOUT}s"
xvfb-run -a -s "-screen 0 1280x720x24" \
  timeout "${TIMEOUT}" \
  java -Djava.awt.headless=false -cp "$CP" bf.Main --seed 1337 --seconds "${TIMEOUT}"
rc=$?
echo "[glgate] main exited rc=$rc"
cat glgate/*/report.txt 2>/dev/null | tail -5
exit $rc
