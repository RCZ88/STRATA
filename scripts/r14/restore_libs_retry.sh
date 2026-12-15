#!/usr/bin/env bash
# R14 recovery: robust fetch of the remaining pinned lib jars after the
# 2026-12-14 sandbox recycle. Same pins as lib_jars.sha256 (LWJGL 3.3.3,
# gson 2.10.1, joml 1.10.5, sqlite-jdbc 3.42.0.0, brigadier 1.0.18).
# Mirrors are tried in order with per-file sha256 verification, so a
# rate-limited HTML error page can never pass as a jar.
set -uo pipefail
LIB="/home/z/my-project/blockforge/lib"
SUMS="/home/z/my-project/scripts/r14/lib_jars.sha256"
mkdir -p "$LIB"

MIRRORS=(
  "https://repo1.maven.org/maven2"
  "https://maven.aliyun.com/repository/public"
  "https://repo.maven.apache.org/maven2"
  "https://mirrors.cloud.tencent.com/nexus/repository/maven-public"
  "https://maven.huaweicloud.com/repository/maven-public"
)

# artifact-path-in-repo : expected-sha256  (ALL 14 pins - a recycle can wipe
# any subset, so the fetch list must be complete, not incremental)
WANT=(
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

expected() { grep -E " $(basename "$1")\$" "$SUMS" | awk '{print $1}'; }

fetch() { # fetch <url> <outfile> <sha256> ; returns 0 on verified success
  local url="$1" out="$2" want="$3" got
  curl -sfL --max-time 240 -o "$out" "$url" || return 1
  [ -s "$out" ] || return 1
  got=$(sha256sum "$out" | awk '{print $1}')
  [ "$got" = "$want" ] || { echo "  sha mismatch for $(basename "$out")"; return 1; }
  return 0
}

FAILED=0
for path in "${WANT[@]}"; do
  name="$(basename "$path")"
  want=$(expected "$path")
  [ -z "$want" ] && { echo "NO PIN for $name in $SUMS"; FAILED=1; continue; }
  if [ -s "$LIB/$name" ] && [ "$(sha256sum "$LIB/$name" | awk '{print $1}')" = "$want" ]; then
    echo "have   $name"; continue
  fi
  rm -f "$LIB/$name"   # drop any garbage/leftover partial
  ok=""
  for m in "${MIRRORS[@]}"; do
    echo "  try $name <- $m"
    if fetch "$m/$path" "$LIB/$name" "$want"; then ok="$m"; break; fi
    rm -f "$LIB/$name"
    sleep 3
  done
  if [ -n "$ok" ]; then echo "fetched $name (via ${ok##*/})"; else echo "FAILED  $name"; FAILED=1; fi
done

# brigadier: Mojang host only (Maven Central copy unreliable, per R14 pin)
name="brigadier-1.0.18.jar"
want=$(expected "x/$name")
if [ -s "$LIB/$name" ] && [ "$(sha256sum "$LIB/$name" | awk '{print $1}')" = "$want" ]; then
  echo "have   $name"
else
  rm -f "$LIB/$name"
  if fetch "https://libraries.minecraft.net/com/mojang/brigadier/1.0.18/$name" "$LIB/$name" "$want"; then
    echo "fetched $name (Mojang host)"
  else
    echo "FAILED  $name"; FAILED=1
  fi
fi

echo "== final verification (all 14 pins) =="
( cd "$LIB" && sha256sum -c "$SUMS" )
echo "exit=$? jars=$(ls "$LIB"/*.jar | wc -l)"
exit "$FAILED"
