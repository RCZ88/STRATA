#!/bin/sh
# STRATA dev harness: full rebuild + HeadlessTest (+ optional probes)
# Usage: scripts/dev_test.sh [extra Main args]
cd "$(dirname "$0")/.." || exit 1
CP="build/classes:src/main/resources:$(ls lib/*.jar | tr '\n' ':')"
echo "[dev_test] compiling..."
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -Xmaxerrs 40 \
  -d build/classes -cp "src/main/resources:$(ls lib/*.jar | tr '\n' ':')" \
  @build/.sources.txt || { echo "[dev_test] COMPILE FAILED"; exit 1; }
echo "[dev_test] running HeadlessTest..."
java -Djava.awt.headless=true -cp "$CP" bf.Main --selftest "$@"
