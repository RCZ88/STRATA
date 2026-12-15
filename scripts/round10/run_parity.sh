#!/usr/bin/env bash
# ROUND 10 PARITY CHECK SYSTEM gate: proves the game loads and interprets
# every shipped asset EXACTLY the way the DesignBridge Studio compilers
# authored it. Exit 0 = full parity.
#
#   Java side : SpatialProbe --parity-dump  (live loader objects -> canonical JSON)
#   Ref side  : scripts/round10/parity/reference.py (Studio compiler semantics)
#   Checker   : scripts/round10/parity/parity_check.py  (coordinate-level diff)
#
# Portable layout: expects this script at <game>/scripts/round10/ with the
# game root one level up (the zip layout). Falls back to the absolute
# sandbox path when run from a loose checkout.
set -uo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -f "$HERE/../../src/main/resources/blocks.json" ]; then
  ROOT="$(cd "$HERE/../.." && pwd)"
else
  ROOT="/home/z/my-project/blockforge"
fi
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
if [ -x "$JDK/bin/java" ]; then JAVA="$JDK/bin/java"; else JAVA="java"; fi
OUT="$(dirname "$HERE")/round10_parity_out"
[ -w "$(dirname "$HERE")" ] || OUT="/tmp/round10_parity_out"
SCRATCH="$OUT/scratch"
rm -rf "$OUT"
mkdir -p "$OUT" "$SCRATCH/saves"
cp "$ROOT/settings.json" "$SCRATCH/" 2>/dev/null || true
cp "$ROOT/controls.json" "$SCRATCH/" 2>/dev/null || true
cd "$SCRATCH"
CP="$ROOT/build/classes:$ROOT/src/main/resources:$(ls "$ROOT"/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
"$JAVA" -cp "$CP" bf.debug.SpatialProbe --parity-dump "$OUT" || exit 2
python3 "$HERE/parity/parity_check.py" "$OUT"
