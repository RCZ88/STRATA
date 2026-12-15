#!/usr/bin/env bash
# STRATA build script (v5.6 era) — compiles the full source tree and runs gates.
set -uo pipefail
ROOT="/home/z/my-project/blockforge"
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
JAVAC="$JDK/bin/javac"
JAVA="$JDK/bin/java"
CP="$ROOT/src/main/resources"
for j in "$ROOT"/lib/*.jar; do CP="$CP:$j"; done
OUT="$ROOT/build/classes"
mkdir -p "$OUT"
MODE="${1:---headless}"

echo "== compile =="
SRC_LIST=$(mktemp)
find "$ROOT/src/main/java" -name "*.java" > "$SRC_LIST"
COUNT=$(wc -l < "$SRC_LIST")
echo "compiling $COUNT source files..."
"$JAVAC" -nowarn -encoding UTF-8 -d "$OUT" -cp "$CP" @"$SRC_LIST" 2> "$ROOT/build/javac.err"
STATUS=$?
if [ $STATUS -ne 0 ]; then
  echo "COMPILE FAILED:"
  head -80 "$ROOT/build/javac.err"
  rm -f "$SRC_LIST"
  exit 1
fi
ERRCOUNT=$(grep -c "error:" "$ROOT/build/javac.err" || true)
WARN=$(grep -c "warning:" "$ROOT/build/javac.err" || true)
echo "compile OK (errors in stderr file: $ERRCOUNT, warnings: $WARN)"
rm -f "$SRC_LIST"

if [ "$MODE" == "--headless" ] || [ "$MODE" == "--all" ]; then
  echo "== HeadlessTest gate =="
  "$JAVA" -cp "$OUT:$CP" bf.debug.HeadlessTest
  HS=$?
  echo "HeadlessTest exit=$HS"
  if [ $HS -ne 0 ]; then exit $HS; fi
fi
if [ "$MODE" == "--gl" ] || [ "$MODE" == "--all" ]; then
  echo "== GLBootTest gate =="
  "$JAVA" -cp "$OUT:$CP" -Dstrata.gltest=true bf.debug.HeadlessTest
  GL=$?
  echo "GLBootTest exit=$GL"
  if [ $GL -ne 0 ]; then exit $GL; fi
fi
echo "== build script done (mode=$MODE) =="
