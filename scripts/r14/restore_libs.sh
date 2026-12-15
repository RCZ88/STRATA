#!/usr/bin/env bash
# R14: reproducible lib/ reconstruction. The blockforge/lib/*.jar set is
# gitignored (build/OS binaries policy) and the sandbox recycle wiped it once
# (2026-12-13) - this script pins EXACT versions + sha256 so the toolchain is
# one command away after any future wipe.
#
# LWJGL pin: 3.3.3 (the ONLY 3.3.x line release whose yoga module carries the
# YGNodeStyleSetGap / YGNodeSetMeasureFunc surface bf.ui.layout.YogaBackend
# compiles against; 3.2.x yoga lacks YGNodeStyleSetGap, sqlite-jdbc >= 3.45
# drags in slf4j which the game never shipped).
# Primary = Maven Central; on HTTP 429 rate limits falls back to Aliyun.
set -euo pipefail
LIB="/home/z/my-project/blockforge/lib"
SUMS="$(dirname "$0")/lib_jars.sha256"
mkdir -p "$LIB"

JARS=(
  "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar"
  "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar"
  "org/lwjgl/lwjgl-glfw/3.3.3/lwjgl-glfw-3.3.3.jar"
  "org/lwjgl/lwjgl-glfw/3.3.3/lwjgl-glfw-3.3.3-natives-linux.jar"
  "org/lwjgl/lwjgl-opengl/3.3.3/lwjgl-opengl-3.3.3.jar"
  "org/lwjgl/lwjgl-opengl/3.3.3/lwjgl-opengl-3.3.3-natives-linux.jar"
  "org/lwjgl/lwjgl-openal/3.3.3/lwjgl-openal-3.3.3.jar"
  "org/lwjgl/lwjgl-openal/3.3.3/lwjgl-openal-3.3.3-natives-linux.jar"
  "org/lwjgl/lwjgl-yoga/3.3.3/lwjgl-yoga-3.3.3.jar"
  "org/lwjgl/lwjgl-yoga/3.3.3/lwjgl-yoga-3.3.3-natives-linux.jar"
  "com/google/code/gson/gson/2.10.1/gson-2.10.1.jar"
  "org/joml/joml/1.10.5/joml-1.10.5.jar"
  "org/xerial/sqlite-jdbc/3.42.0.0/sqlite-jdbc-3.42.0.0.jar"
)
# brigadier lives on Mojang's library host (Maven Central copy is unreliable)
SPECIAL=(
  "https://libraries.minecraft.net/com/mojang/brigadier/1.0.18/brigadier-1.0.18.jar"
)

dl() { # dl <url> <outfile>
  curl -sL --max-time 180 -o "$2" "$1"
  file "$2" | grep -q -E "Java archive|Zip archive" || { echo "BAD DOWNLOAD: $2"; exit 1; }
}

echo "== lwjgl + gson + joml + sqlite (Maven) =="
for path in "${JARS[@]}"; do
  name="$(basename "$path")"
  [ -s "$LIB/$name" ] && { echo "have   $name"; continue; }
  dl "https://repo1.maven.org/maven2/$path" "$LIB/$name" \
    || dl "https://maven.aliyun.com/repository/public/$path" "$LIB/$name"
  echo "fetched $name"
done

echo "== brigadier (Mojang host) =="
for url in "${SPECIAL[@]}"; do
  name="$(basename "$url")"
  [ -s "$LIB/$name" ] && { echo "have   $name"; continue; }
  dl "$url" "$LIB/$name"
  echo "fetched $name"
done

echo "== sha256 verification =="
( cd "$LIB" && sha256sum -c "$SUMS" )
echo "== lib/ complete: $(ls "$LIB"/*.jar | wc -l) jars verified =="
