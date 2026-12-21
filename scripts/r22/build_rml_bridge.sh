#!/bin/sh
# STRATA R22: build lib/native/libstrata_rml.so (RmlUi 6.0 static + JNI bridge).
#
# Prerequisites (one-time, reproducible):
#   native/deps/RmlUi-6.0     - upstream RmlUi 6.0 source (github.com/mikke89/RmlUi tag 6.0)
#   native/deps/stb_image.h   - stb_image.h (github.com/nothings/stb master)
#   native/deps/rmlui-build   - cmake build of the static library:
#       cmake -S RmlUi-6.0 -B rmlui-build -DCMAKE_BUILD_TYPE=Release \
#             -DBUILD_SHARED_LIBS=OFF -DRMLUI_SAMPLES=OFF \
#             -DRMLUI_PRECOMPILED_HEADERS=OFF -DRMLUI_LUA_BINDINGS=OFF \
#             -DRMLUI_LOTTIE_PLUGIN=OFF -DRMLUI_SVG_PLUGIN=OFF
#       cmake --build rmlui-build -j$(nproc)
#
# The .so links the system libfreetype (same as the R13 build); no harfbuzz,
# no lua, no plugins. GL entry points are resolved at runtime from the game's
# libGL, so the .so never links libGL itself.
set -e
cd "$(dirname "$0")/../.."

# Resolve a JDK with JNI headers (Temurin 21 preferred; auto-download if absent).
JNI_INC=""
for d in /tmp/jdk21/jdk-*/include "$JAVA_HOME"/include /usr/lib/jvm/*/include; do
    if [ -f "$d/jni.h" ]; then JNI_INC="$d"; break; fi
done
if [ -z "$JNI_INC" ]; then
    echo "[build_rml_bridge] no JDK include dir found - downloading Temurin 21 (same build the project verifies with)"
    mkdir -p /tmp/jdk21 && cd /tmp/jdk21
    if [ ! -f jdk.tar.gz ]; then
        curl -sL -m 300 -o jdk.tar.gz "https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jdk/hotspot/normal/eclipse"
    fi
    tar xzf jdk.tar.gz
    cd - >/dev/null
    for d in /tmp/jdk21/jdk-*/include; do
        if [ -f "$d/jni.h" ]; then JNI_INC="$d"; break; fi
    done
fi
if [ -z "$JNI_INC" ]; then
    echo "[build_rml_bridge] FAILED to obtain JNI headers" >&2
    exit 4
fi
echo "[build_rml_bridge] using JNI headers: $JNI_INC"

g++ -std=c++17 -O2 -fPIC -shared \
    -Wall -Wno-unused-parameter \
    -o lib/native/libstrata_rml.so \
    native/rmlui_bridge.cpp \
    -I"$JNI_INC" -I"$JNI_INC/linux" \
    -Inative/deps/RmlUi-6.0/Include \
    -Inative/deps \
    native/deps/rmlui-build/Source/Core/librmlui.a \
    -lfreetype -lm \
    -Wl,--no-undefined
echo "[build_rml_bridge] OK: lib/native/libstrata_rml.so"
ls -la lib/native/libstrata_rml.so
