#!/usr/bin/env bash
# R28-verify: rebuild librmlui.a from the vendored tree + relink the JNI bridge.
# Reproduces scripts/r13/build_rml_bridge.sh without the pruned tools/ JDK and
# without the pruned work/rmlui prebuilt static lib: compiles the vendored
# native/deps/RmlUi-6.0 Core sources directly with g++ (fPIC, O2, C++17).
set -euo pipefail
ROOT="/home/z/my-project/blockforge"
DEPS="$ROOT/native/deps/RmlUi-6.0"
BUILD="/home/z/my-project/work/rmlui_build"
JDK="/tmp/jdkdl/jdk-21.0.13.1+2"
[ -x "$JDK/bin/javac" ] || JDK=$(ls -d /tmp/jdkdl/jdk-21* 2>/dev/null | head -1)
OUT="$ROOT/lib/native"

mkdir -p "$BUILD/obj"

echo "== compiling RmlUi Core (all .cpp RECURSIVELY - FontEngineDefault + Elements + Layout) =="
# R28-verify: RMLUI_FONT_ENGINE_FREETYPE is what the upstream CMake build
# defines for the default config - without it Core.cpp:119 skips installing
# the FreeType engine at Initialise() and the bridge dies with
# "No font engine interface set!" (init -2, KitApp fallback).
CXX_FLAGS="-std=c++17 -O2 -fPIC -fvisibility=hidden -DRMLUI_FONT_ENGINE_FREETYPE -I$DEPS/Include -I$DEPS/Source -I$DEPS/Dependencies -I/usr/include/freetype2"
cd "$DEPS/Source/Core"
N=0
# R28-verify CORRECTION: the first version globbed only the top level
# (*.cpp) and silently dropped the three subdirectories - the rebuilt .so
# then had NO FontEngineDefault, the bridge logged
# "[rml-bridge][ERROR] No font engine interface set!" and RmlUi fell back
# to the Kit host (init -2). Compile every .cpp under Source/Core.
while IFS= read -r src; do
  rel="${src#./}"
  obj="$BUILD/obj/$(echo "$rel" | tr '/' '_')"
  obj="${obj%.cpp}.o"
  if [ ! -f "$obj" ] || [ "$src" -nt "$obj" ] || [ "$0" -nt "$obj" ]; then
    g++ $CXX_FLAGS -c "$src" -o "$obj"
    N=$((N+1))
  fi
done < <(find . -name "*.cpp")
echo "compiled $N objects"
ar rcs "$BUILD/librmlui.a" "$BUILD/obj/"*.o
echo "== static lib: $(ls -la "$BUILD/librmlui.a" | awk '{print $5}') bytes =="

echo "== linking libstrata_rml.so =="
g++ -std=c++17 -O2 -fPIC -fvisibility=hidden -shared \
    -o "$OUT/libstrata_rml.so" \
    "$ROOT/native/rmlui_bridge.cpp" \
    "$BUILD/librmlui.a" \
    -I"$DEPS/Include" \
    -I"$JDK/include" -I"$JDK/include/linux" \
    -lfreetype -lstdc++ -lm
echo "built: $OUT/libstrata_rml.so ($(ls -la "$OUT/libstrata_rml.so" | awk '{print $5}') bytes)"
nm -D "$OUT/libstrata_rml.so" | grep -c " Java_bf" || true
