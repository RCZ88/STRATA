#!/usr/bin/env bash
# ROUND 4 CONTROL: PRE-FIX (baseline 8a3f43f) classes on a COPY of the current
# glgate_diff save state. Proves: (a) lamp phase failure is save-state, not
# FIX 1; (b) the orange tree-sluice column difference is save drift, not FIX 1;
# (c) the pylon stays INVISIBLE with baseline code on this save (the A/B for
# FIX 1's pylon appearance).
set -uo pipefail
RUN_DIR="/home/z/my-project/work/round4/glgate_control"
cd "$RUN_DIR"
export DISPLAY=:99
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X99-lock /tmp/X11-unix/X99 2>/dev/null
Xvfb :99 -screen 0 1280x720x24 > /tmp/xvfb_gate_r4c.log 2>&1 &
XVFB_PID=$!
sleep 1.5
CP="/tmp/r4-baseline-classes:/home/z/my-project/blockforge/src/main/resources:$(ls /home/z/my-project/blockforge/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
timeout "${GLGATE_TIMEOUT:-900}" java -cp "$CP" -Djava.awt.headless=false bf.Main --glgate
EXIT=$?
kill $XVFB_PID 2>/dev/null
echo "GLGATE_EXIT=$EXIT"
exit $EXIT
