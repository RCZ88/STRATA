#!/usr/bin/env bash
# ROUND 5C sustained real-game run (disposable save copy).
# Boots the REAL game (bf.Main, normal boot - no harness flags) under Xvfb from
# a throwaway copy of the known-good round-3 scratch world, runs it for a
# sustained interval, then scans the captured log + crash.log for the repeated
# turretTick frame-crash and for any other frame-crash.
set -uo pipefail
SRC="/home/z/my-project/work/round3/glgate_diff"
RUN_DIR="/home/z/my-project/work/round5c/game_run"
ROOT="/home/z/my-project/blockforge"
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
DURATION="${1:-300}"

rm -rf "$RUN_DIR"
mkdir -p "$RUN_DIR"
# disposable copy: settings + controls + save (never touch the original scratch)
cp "$SRC/settings.json" "$RUN_DIR/"
cp "$SRC/controls.json" "$RUN_DIR/"
mkdir -p "$RUN_DIR/saves"
cp "$SRC/saves/strata.db" "$RUN_DIR/saves/"
cd "$RUN_DIR"

export DISPLAY=:99
export XDG_RUNTIME_DIR=/tmp/xdg_r5c
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X99-lock /tmp/X11-unix/X99 2>/dev/null
Xvfb :99 -screen 0 1280x720x24 > /tmp/xvfb_r5c.log 2>&1 &
XVFB_PID=$!
sleep 1.5

CP="$ROOT/build/classes:$ROOT/src/main/resources:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
echo "== sustained game run: ${DURATION}s, real main loop, disposable save =="
timeout "$DURATION" "$JDK/bin/java" -cp "$CP" -Djava.awt.headless=false bf.Main \
   > game_stdout.log 2> game_stderr.log
EXIT=$?
kill $XVFB_PID 2>/dev/null
echo "GAME_EXIT=$EXIT (124 = ran the full sustained interval, as expected)"

echo ""
echo "== frame-crash scan: stdout+stderr+crash.log =="
CRASHES=$(cat game_stdout.log game_stderr.log crash.log 2>/dev/null | grep -c "frame-crash" || true)
DEADNPE=$(cat game_stdout.log game_stderr.log crash.log 2>/dev/null | grep -c 'Cannot read field "dead"' || true)
echo "frame-crash lines: $CRASHES"
echo "Cannot-read-field-dead lines: $DEADNPE"
echo ""
echo "== boot + tick evidence (first lines / uptime markers) =="
head -5 game_stdout.log
grep -E "\[perf\]|saved|SPM|fps" game_stdout.log | head -5 || true
echo "..."
tail -3 game_stdout.log
echo ""
echo "== stderr tail (should be normal engine chatter, no NPE) =="
tail -5 game_stderr.log
exit 0
