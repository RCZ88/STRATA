#!/bin/sh
# ROUND 7B task 7B-b - full diagnostic runner (weapon: cutter_blade / kinetic_rim_caster).
# READ-ONLY on /home/z/my-project/blockforge - all outputs go to work/round7b/weapon.
# Runs every diagnostic end-to-end:
#   1. compile + run the Java runtime probe (production CWD = blockforge/)
#   2. re-run the same probe with a synthetic CWD sidecar (layer-precedence proof)
#   3. headless atlas bake + contact sheet dump (BootProbe --atlas mechanism)
#   4. python provenance dump
#   5. python UV / texel-density trace
#   6. python software preview render of the runtime vertex buffer
set -e
JDK=/home/z/my-project/tools/jdk-21.0.13.1+2/bin
REPO=/home/z/my-project/blockforge
OUT=/home/z/my-project/work/round7b/weapon
SCRIPTS=/home/z/my-project/scripts/round7b
CP_BUILD="$REPO/build/classes:$REPO/src/main/resources:$REPO/lib/*"

echo "== [1/6] compile + run WeaponRuntimeProbe (production CWD)"
mkdir -p "$OUT/classes"
$JDK/javac -cp "$CP_BUILD" -d "$OUT/classes" "$SCRIPTS/WeaponRuntimeProbe.java"
( cd "$REPO" && $JDK/java -cp "$CP_BUILD:$OUT/classes" WeaponRuntimeProbe "$OUT" )

echo "== [2/6] sidecar precedence run (CWD with synthetic boxmodels/materials override)"
( cd "$OUT/cwdtest_sidecar" && $JDK/java -cp "$REPO/build/classes:$REPO/src/main/resources:$OUT/classes:$REPO/lib/*" \
    WeaponRuntimeProbe "$OUT/sidecar_run" )

echo "== [3/6] headless atlas bake + contact sheet"
( cd "$REPO" && $JDK/java -cp "$CP_BUILD" bf.debug.BootProbe atlas "$OUT/atlas_dump.png" )

echo "== [4/6] provenance dump"
python3 "$SCRIPTS/weapon_provenance_dump.py"

echo "== [5/6] UV / texel density trace"
python3 "$SCRIPTS/weapon_uv_density.py"

echo "== [6/6] software preview render (no GPU)"
python3 "$SCRIPTS/weapon_preview_render.py"

echo "All outputs in $OUT:"
ls -la "$OUT" | grep -v -E "^total|^d.*\s\.\.?$"
