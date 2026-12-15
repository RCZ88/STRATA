#!/usr/bin/env bash
# ROUND 4 GLGate runner: boots the REAL game with CWD = the round-3
# glgate_diff scratch (pylon world: mach_floodlight_pylon id 206 injected at
# (-3,82,-3), CWD has floodlight_pylon.json but NOT mach_floodlight_pylon.json).
# Pre-fix this world rendered the pylon INVISIBLE (round 3 world_nokey_R5.png);
# with R4-FIX1 the MODEL_ALIASES fallback must render it with no deploy file.
set -uo pipefail
RUN_DIR="/home/z/my-project/work/round3/glgate_diff"
ROOT="/home/z/my-project/blockforge"
cd "$RUN_DIR"
export DISPLAY=:99
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X99-lock /tmp/X11-unix/X99 2>/dev/null
Xvfb :99 -screen 0 1280x720x24 > /tmp/xvfb_gate_r4.log 2>&1 &
XVFB_PID=$!
sleep 1.5
if ! kill -0 $XVFB_PID 2>/dev/null; then
  echo "XVFB FAILED TO START"; cat /tmp/xvfb_gate_r4.log; exit 2
fi
CP="$ROOT/build/classes:$ROOT/src/main/resources:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
timeout "${GLGATE_TIMEOUT:-900}" java -cp "$CP" -Djava.awt.headless=false bf.Main --glgate
EXIT=$?
kill $XVFB_PID 2>/dev/null
echo "GLGATE_EXIT=$EXIT"
exit $EXIT
