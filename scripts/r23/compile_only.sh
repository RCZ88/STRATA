#!/usr/bin/env bash
# R23 recovery: compile-only, verbatim compile block from scripts/build_blockforge.sh
# (the R14B-era compile_only.sh was lost in a recycle; recreated 2026-12-21).
# Usage: scripts/r23/compile_only.sh   -> exit 0 = compile OK
set -uo pipefail
ROOT="/home/z/my-project/blockforge"
# R27b: JDK resolution must survive sandbox recycles (the tools/ path and /tmp
# both get pruned). Resolve in order: JAVA_HOME -> tools/ -> /tmp candidates.
JDK=""
for cand in "${JAVA_HOME:-}" \
            "/home/z/my-project/tools/jdk-21.0.13.1+2" \
            /tmp/jdk-21.0.13.1+2 \
            /tmp/jdkdl/jdk-21.0.13.1+2 \
            /tmp/jdkdl/jdk-21*; do
  if [ -n "$cand" ] && [ -x "$cand/bin/javac" ]; then JDK="$cand"; break; fi
done
if [ -z "$JDK" ]; then
  echo "COMPILE FAILED: no JDK 21 with javac found (set JAVA_HOME or re-download per CONTEXT_HANDOFF.md §3c)"
  exit 1
fi
JAVAC="$JDK/bin/javac"
CP="$ROOT/src/main/resources"
for j in "$ROOT"/lib/*.jar; do CP="$CP:$j"; done
OUT="$ROOT/build/classes"
mkdir -p "$OUT"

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
exit 0
