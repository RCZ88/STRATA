#!/usr/bin/env bash
# R14 E2 - the reproducible benchmark harness (eight directive scenarios).
#
# IMPORTANT - HARDWARE HONESTY:
#   This sandbox renders through llvmpipe (Mesa software GL). Numbers produced
#   here are DIRECTIONAL ONLY (relative regressions between scenarios and
#   builds). They are NOT evidence about the RTX 4050 target.
#
#   NATIVE RUNBOOK (reference laptop: Ultra 9 185H / RTX 4050 Max-Q 6 GB,
#   1080p HIGH target 60 FPS):
#     1. Install Java 21 + unzip this repository's release ZIP.
#     2. bash scripts/r14/bench.sh native          # runs all 8 scenarios
#     3. Paste the [bench] REPORT blocks + bench_report.csv into the master
#        register (register issue perf-real-hardware-profiling).
#     4. Compare ULTRA separately: STRATA_BENCH_PRESET=ultra bash scripts/r14/bench.sh native
#
# Usage:
#   bash scripts/r14/bench.sh [native|all|<scenario>] [seconds]
set -uo pipefail
ROOT="/home/z/my-project/blockforge"
MODE="${1:-all}"
SECONDS_M="${2:-20}"

SCENARIOS=(empty forest machinery structure water boss entities stress)

start_xvfb() {
  export DISPLAY=:99
  export XDG_RUNTIME_DIR=/tmp/xdg
  mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null || true
  rm -f /tmp/.X99-lock /tmp/.X11-unix/X99 2>/dev/null || true
  Xvfb :99 -screen 0 1920x1080x24 > /tmp/xvfb_bench.log 2>&1 &
  XVFB_PID=$!
  sleep 1.5
  kill -0 $XVFB_PID 2>/dev/null || { echo "XVFB FAILED"; cat /tmp/xvfb_bench.log; exit 2; }
}

run_scenario() {
  local scenario="$1" secs="$2"
  echo "=== BENCH: $scenario (${secs}s measure) ==="
  (cd "$ROOT" && CP="build/classes:src/main/resources:$(ls lib/*.jar | tr '\n' ':' | sed 's/:$//')" && \
   timeout $((secs + 300)) java -cp "$CP" -Djava.awt.headless=false bf.Main \
     --bench "$scenario" "$secs" --bench-out="bench_${scenario}.csv" \
     2>&1 | grep -E "\[bench\]|\[perf14\]" | tail -40)
}

case "$MODE" in
  native)
    # on real hardware: no Xvfb, windowed, GPU drivers pick the dGPU
    for s in "${SCENARIOS[@]}"; do
      run_scenario "$s" "$SECONDS_M"
    done
    ;;
  all)
    start_xvfb
    for s in "${SCENARIOS[@]}"; do
      run_scenario "$s" "$SECONDS_M"
    done
    kill $XVFB_PID 2>/dev/null || true
    ;;
  *)
    # single scenario
    if [ "$MODE" != "empty" ] && [ "$MODE" != "forest" ] && [ "$MODE" != "machinery" ] \
       && [ "$MODE" != "structure" ] && [ "$MODE" != "water" ] && [ "$MODE" != "boss" ] \
       && [ "$MODE" != "entities" ] && [ "$MODE" != "stress" ]; then
      echo "unknown scenario: $MODE (valid: ${SCENARIOS[*]})"
      exit 1
    fi
    start_xvfb
    run_scenario "$MODE" "$SECONDS_M"
    kill $XVFB_PID 2>/dev/null || true
    ;;
esac

echo ""
echo "=== CSV summaries (scenario,seed,fpsAvg,fps1Low,frameAvgMs,frameP99Ms,gpuMs,draws,tris,visibleChunks,frames) ==="
for f in "$ROOT"/bench_*.csv; do
  [ -f "$f" ] && { echo "--- $f"; cat "$f"; }
done
echo ""
echo "Reminder: llvmpipe numbers are DIRECTIONAL ONLY. See the NATIVE RUNBOOK at the top of this script."
