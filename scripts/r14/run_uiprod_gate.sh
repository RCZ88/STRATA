#!/usr/bin/env bash
# R14: GLGate production-UI verification (STRATA_GLGATE_MODE=uiprod).
# Runs the REAL game loop under Xvfb + llvmpipe (sandbox GL) and captures
# the production screens at 1280x720 + responsive checks at 960x540/1920x1080.
# llvmpipe verifies LAYOUT/LOGIC/BOUNDS, not GPU performance (see bench.sh).
set -uo pipefail
REPO="/home/z/my-project"
ROOT="$REPO/blockforge"
OUT="$REPO/work/r14_test/uiprod_run"
JAVA="$REPO/tools/jdk-21.0.13.1+2/bin/java"
CP="$ROOT/build/classes:$ROOT/src/main/resources"
for j in "$ROOT"/lib/*.jar; do CP="$CP:$j"; done

rm -rf "$OUT"; mkdir -p "$OUT/saves"
cd "$OUT"

export DISPLAY=:98
export XDG_RUNTIME_DIR=/tmp/xdg_r14
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X98-lock /tmp/X11-unix/X98 2>/dev/null
Xvfb :98 -screen 0 1920x1080x24 > "$OUT/xvfb.log" 2>&1 &
XVFB_PID=$!
sleep 2
if ! kill -0 "$XVFB_PID" 2>/dev/null; then
    echo "[uiprod] Xvfb failed to start"; cat "$OUT/xvfb.log"; exit 1
fi

export STRATA_GLGATE=1
export STRATA_GLGATE_MODE=uiprod
export STRATA_GLGATE_OUT="$OUT"
# 6.5 min hard cap: the phase machine exits by itself; -Xss keeps the deep
# headless-call recursion stable under llvmpipe.
timeout 390 "$JAVA" -Xss8m -cp "$CP" bf.Main --glgate > "$OUT/run.log" 2>&1
RC=$?
kill "$XVFB_PID" 2>/dev/null

echo "== gate exit=$RC =="
grep -E "^\[glgate\]|PASS|FAIL|uiprod" "$OUT/run.log" | tail -60
SHOTS=$(ls "$OUT"/glgate/uiprod/*.png 2>/dev/null | wc -l)
echo "== captures: $SHOTS pngs in $OUT/glgate/uiprod/ =="
ls -la "$OUT/glgate/uiprod/" 2>/dev/null | head -20
