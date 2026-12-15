#!/usr/bin/env bash
# ROUND 4 post-FIX2 GLGate: real game boot from the pylon-world scratch
# (CWD sidecar + full materials.txt -> post-FIX2 loads 16 manifests).
set -uo pipefail
RUN_DIR="/home/z/my-project/work/round3/glgate_diff"
ROOT="/home/z/my-project/blockforge"
cd "$RUN_DIR"
export DISPLAY=:99
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X99-lock /tmp/X11-unix/X99 2>/dev/null
Xvfb :99 -screen 0 1280x720x24 > /tmp/xvfb_gate_r4f2.log 2>&1 &
XVFB_PID=$!
sleep 1.5
CP="$ROOT/build/classes:$ROOT/src/main/resources:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
timeout "${GLGATE_TIMEOUT:-900}" java -cp "$CP" -Djava.awt.headless=false bf.Main --glgate
EXIT=$?
kill $XVFB_PID 2>/dev/null
echo "GLGATE_EXIT=$EXIT"
exit $EXIT
