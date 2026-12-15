#!/usr/bin/env bash
# ROUND 4 FIX 1 battery runner. Scratch CWD with FIXTURE A deployed exactly as
# the shipped game has it (boxmodels/floodlight_pylon.json = Fixture A bytes).
set -uo pipefail
RUN_DIR="/home/z/my-project/work/round4/fix1_battery"
ROOT="/home/z/my-project/blockforge"
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
rm -rf "$RUN_DIR"
mkdir -p "$RUN_DIR/boxmodels"
cp /home/z/my-project/audit_assets/zip247/floodlight_pylon/floodlight_pylon_v1.boxmodel.json \
   "$RUN_DIR/boxmodels/floodlight_pylon.json"
cd "$RUN_DIR"
CP="/home/z/my-project/scripts/round4/probe-classes:$ROOT/src/main/resources:$ROOT/build/classes:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
"$JDK/bin/java" -cp "$CP" Fix1Battery
EXIT=$?
echo "FIX1_BATTERY_EXIT=$EXIT"
exit $EXIT
