#!/usr/bin/env bash
# ROUND 5C turret-crash battery runner.
# Usage: run_turret_battery.sh [classes-dir]   (default: blockforge/build/classes)
# Runs the battery against the given compiled classes so the same battery can
# prove old-behavior failure and new-behavior pass on identical scenarios.
set -uo pipefail
RUN_DIR="/home/z/my-project/work/round5c/battery_run"
ROOT="/home/z/my-project/blockforge"
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
CLASSES="${1:-$ROOT/build/classes}"
rm -rf "$RUN_DIR"
mkdir -p "$RUN_DIR"
cd "$RUN_DIR"
CP="/home/z/my-project/scripts/round5c/probe-classes:$ROOT/src/main/resources:$CLASSES:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
echo "CLASSES UNDER TEST: $CLASSES"
echo "Main.class sha256: $(sha256sum "$CLASSES/bf/Main.class" | cut -d' ' -f1)"
"$JDK/bin/java" -cp "$CP" TurretCrashBattery
EXIT=$?
echo "TURRET_BATTERY_EXIT=$EXIT"
exit $EXIT
