#!/usr/bin/env bash
# R14B P2: reproduce the reported tree defects in the actual game. Boots the
# REAL loop under Xvfb + llvmpipe, spirals out from spawn for canon species
# anchors (sluice cedar / cinder banyan / spire cypress / abyssal mangrove),
# teleports to each, checks grounding (surface gap) and captures fixed
# far/mid/near cameras per tree. Output: work/r14_test/trees_run/glgate/trees/
set -uo pipefail
REPO="/home/z/my-project"
ROOT="$REPO/blockforge"
OUT="$REPO/work/r14_test/trees_run"
JAVA="$REPO/tools/jdk-21.0.13.1+2/bin/java"
CP="$ROOT/build/classes:$ROOT/src/main/resources"
for j in "$ROOT"/lib/*.jar; do CP="$CP:$j"; done

rm -rf "$OUT"; mkdir -p "$OUT/saves"
cd "$OUT"

export DISPLAY=:98
export XDG_RUNTIME_DIR=/tmp/xdg_r14b
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X98-lock /tmp/X11-unix/X98 2>/dev/null
Xvfb :98 -screen 0 1920x1080x24 > "$OUT/xvfb.log" 2>&1 &
XVFB_PID=$!
sleep 2
if ! kill -0 "$XVFB_PID" 2>/dev/null; then
    echo "[trees] Xvfb failed"; cat "$OUT/xvfb.log"; exit 1
fi

export STRATA_GLGATE=1
export STRATA_GLGATE_MODE=trees
export STRATA_GLGATE_OUT="$OUT"
# the phase machine exits by itself; generous cap for chunk streaming
timeout 480 "$JAVA" -Xss8m -cp "$CP" bf.Main --glgate > "$OUT/run.log" 2>&1
RC=$?
kill "$XVFB_PID" 2>/dev/null

echo "== gate exit=$RC =="
grep -E "PASS|FAIL|\\[trees\\]" "$OUT/run.log" | tail -30
echo "== captures =="
ls -la "$OUT/glgate/trees/" 2>/dev/null
