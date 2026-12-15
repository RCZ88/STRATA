#!/usr/bin/env bash
# R13 BENCHMARK HARNESS (directive section 5.1).
#
# Reproducible scenario sweep: every quality preset, measured through the
# engine's perf heartbeat ([perf]/[frame] lines), then printed.
#
# HONESTY RULE: this sandbox renders through Mesa llvmpipe (software GL) -
# the numbers are ARCHITECTURE/FUNCTIONAL evidence (allocation churn, queue
# depths, tick costs), NOT real-GPU evidence. Real-GPU results for the
# reference laptop (Ultra 9 185H + RTX 4050 Max-Q) must be produced by
# running this same script on that hardware and pasting [perf]/F9 dumps
# into the register. No hardware claims are made here.
set -uo pipefail
ROOT="/home/z/my-project/blockforge"
JAVA="/home/z/my-project/tools/jdk-21.0.13.1+2/bin/java"
export DISPLAY=:99
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -p "$XDG_RUNTIME_DIR"
rm -f /tmp/.X99-lock /tmp/.X11-unix/X99 2>/dev/null
Xvfb :99 -screen 0 1280x720x24 > /tmp/xvfb_bench.log 2>&1 &
XVFB_PID=$!
sleep 1.5
CP="$ROOT/build/classes:$ROOT/src/main/resources:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
ORIG_SETTINGS=$(cat "$ROOT/settings.json" 2>/dev/null || echo '{}')

restore() {
  echo "$ORIG_SETTINGS" > "$ROOT/settings.json"
}
trap restore EXIT

echo "== STRATA R13 benchmark scenarios (presets: low medium high ultra) =="
for PRESET in low medium high ultra; do
  # set the preset by hand (the same keys the settings menu writes)
  python3 - "$PRESET" <<'PYEOF'
import json, sys
p = "/home/z/my-project/blockforge/settings.json"
try:
    d = json.load(open(p))
except Exception:
    d = {}
d["preset"] = sys.argv[1]
if sys.argv[1] == "low":
    d.update({"rtgi": False, "pom": False, "ssr": False, "shadows": False, "bloom": False})
elif sys.argv[1] == "medium":
    d.update({"rtgi": False, "pom": False, "ssr": True, "shadows": True, "bloom": True})
elif sys.argv[1] == "high":
    d.update({"rtgi": True, "pom": True, "ssr": True, "shadows": True, "bloom": True})
else:
    d.update({"rtgi": True, "pom": True, "ssr": True, "shadows": True, "bloom": True})
json.dump(d, open(p, "w"))
PYEOF
  echo ""
  echo "--- scenario: preset=$PRESET, 1280x720, live world ---"
  timeout -k 3 60 "$JAVA" -cp "$CP" bf.Main 2>/dev/null \
    | grep -E "^\[perf\]|^\[frame\]" | tail -4
done

kill $XVFB_PID 2>/dev/null
echo ""
echo "== budget reference: 60 FPS = 16.67 ms frame. Report 1% lows via F9 perf dumps. =="
echo "== this environment: llvmpipe (software GL) - see the honesty rule in this header =="
