#!/usr/bin/env bash
# compile-only helper
set -uo pipefail
ROOT="/home/z/my-project/blockforge"
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
if [ -x "$JDK/bin/javac" ]; then JAVAC="$JDK/bin/javac"; else JAVAC="javac"; fi
CP="$ROOT/src/main/resources"
for j in "$ROOT"/lib/*.jar; do CP="$CP:$j"; done
OUT="$ROOT/build/classes"
mkdir -p "$OUT"
# keep classpath resources in sync (Kit documents/styles/fonts live there)
cp -r "$ROOT/src/main/resources/." "$OUT/"
SRC_LIST=$(mktemp)
find "$ROOT/src/main/java" -name "*.java" > "$SRC_LIST"
"$JAVAC" -nowarn -encoding UTF-8 -d "$OUT" -cp "$CP" @"$SRC_LIST" 2> "$ROOT/build/javac.err"
STATUS=$?
rm -f "$SRC_LIST"
if [ $STATUS -ne 0 ]; then
  echo "COMPILE FAILED ($(grep -c 'error:' $ROOT/build/javac.err) errors)"
  exit 1
fi
echo "COMPILE OK"
exit 0
