#!/usr/bin/env bash
# R30: resolution-variant GLGate run (R29's runner carried forward) - same
# battery, explicit Xvfb screen AND launch window size (Main --win). The R30
# battery adds the uiScale-law + tooltip proof steps and names its captures
# with the actual pin (STRATA_GLGATE_PIN drives the pin + capture naming).
# Usage: STRATA_GLGATE_PIN=1920x1080 run_glgate_res.sh 1920 1080
set -uo pipefail
ROOT="/home/z/my-project/blockforge"
W="${1:-1920}"; H="${2:-1080}"
cd "$ROOT"
export DISPLAY=:99
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X99-lock /tmp/.X11-unix/X99 2>/dev/null
Xvfb :99 -screen 0 "${W}x${H}x24" > /tmp/xvfb_gate_${W}.log 2>&1 &
XVFB_PID=$!
sleep 1.5
if ! kill -0 $XVFB_PID 2>/dev/null; then
  echo "XVFB FAILED TO START"; cat /tmp/xvfb_gate_${W}.log; exit 2
fi
CP="build/classes:src/main/resources:$(ls lib/*.jar | tr '\n' ':' | sed 's/:$//')"
timeout "${GLGATE_TIMEOUT:-1400}" java -cp "$CP" -Djava.awt.headless=false bf.Main --glgate --win "${W}x${H}" ${EXTRA_ARGS:-}
EXIT=$?
kill $XVFB_PID 2>/dev/null
echo "GLGATE_EXIT=$EXIT (window ${W}x${H})"
exit $EXIT
