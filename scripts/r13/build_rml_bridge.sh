#!/usr/bin/env bash
# Builds the RmlUi JNI bridge (prototype A) for the R13 UI comparison.
# Linux reference build. The Windows build is an UNMEASURED COST in the
# comparison report: mingw-w64 + MSVC-free cross compile of RmlUi + this
# bridge has not been done in this round (see the report for the packaging
# implication of that).
set -euo pipefail
ROOT="/home/z/my-project/blockforge"
RMLUI="/home/z/my-project/work/rmlui/RmlUi-6.0"
OUT="$ROOT/lib/native"
mkdir -p "$OUT"

JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"

echo "== compiling rmlui_bridge.cpp =="
g++ -std=c++17 -O2 -fPIC -fvisibility=hidden \
    -I"$RMLUI/Include" \
    -I"$JDK/include" -I"$JDK/include/linux" \
    -shared -o "$OUT/libstrata_rml.so" \
    "$ROOT/native/rmlui_bridge.cpp" \
    "$RMLUI/build/Source/Core/librmlui.a" \
    -lfreetype \
    -lstdc++ -lm

echo "built: $OUT/libstrata_rml.so"
ls -la "$OUT/libstrata_rml.so"
