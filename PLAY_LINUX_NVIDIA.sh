#!/usr/bin/env bash
# ============================================================================
# PLAY_LINUX_NVIDIA.sh - R40 full drop-in (repo root)
#
# The proven NVIDIA offload launch. Fixes vs the previous version:
#   1. DRI_PRIME is explicitly unset (a Mesa-to-Mesa selector exported
#      alongside the NVIDIA pair leaves the Mesa/Intel vendor active - the
#      exact observed failure).
#   2. EGL/Wayland native contexts are covered too: the NVIDIA glvnd ICD
#      json is exported when present.
#   3. WAYLAND_DISPLAY is dropped (the R39-proven X11/XWayland GLX lane,
#      identical to GpuPrefs.restartProcess) so __GLX_VENDOR_LIBRARY_NAME
#      actually applies - GLFW would otherwise prefer a Wayland/EGL context
#      where that variable is inert.
#   4. The classpath is verified against the real build layout before
#      launch (stale/missing build/classes is refused with the exact
#      rebuild command instead of a confusing runtime failure).
#   5. "$@" is forwarded (window/seed/gate args survive).
# ============================================================================
set -euo pipefail
cd "$(dirname "$0")"

echo "[gpu] launcher: $0 (NVIDIA PRIME offload lane)"

# --- build sanity: refuse to launch a stale/absent build --------------------
if [ ! -f build/classes/bf/Main.class ]; then
  echo "[gpu] build/classes/bf/Main.class MISSING - rebuild first:"
  echo "      find src/main/java -name '*.java' > /tmp/srcs.txt && \\"
  echo "      javac -Xlint:none -d build/classes -cp 'lib/*' @/tmp/srcs.txt"
  exit 1
fi
if ! ls lib/*lwjgl*.jar >/dev/null 2>&1; then
  echo "[gpu] WARNING: no LWJGL jars found in lib/ - confirm the real classpath layout"
fi

# --- the canonical NVIDIA offload env (mirrors GpuPrefs.LinuxGpu.env()) ----
unset DRI_PRIME
export __NV_PRIME_RENDER_OFFLOAD=1
export __GLX_VENDOR_LIBRARY_NAME=nvidia
export __VK_LAYER_NV_optimus=NVIDIA_only
EGL_JSON=/usr/share/glvnd/egl_vendor.d/10_nvidia.json
if [ -f "$EGL_JSON" ]; then
  export __EGL_VENDOR_LIBRARY_FILENAMES="$EGL_JSON"
fi

# --- force the proven X11/XWayland GLX lane ----------------------------------
# (comment these two lines out ONLY to test the EGL/Wayland lane with the
#  vendor json above; the R39 live evidence for a working run is X11.)
if [ -n "${WAYLAND_DISPLAY:-}" ]; then
  echo "[gpu] launcher: dropping WAYLAND_DISPLAY (X11/XWayland GLX lane for the offload pair)"
  unset WAYLAND_DISPLAY
fi
: "${DISPLAY:=:0}"
export DISPLAY

echo "[gpu] launcher: DRI_PRIME=${DRI_PRIME:-<unset>} __GLX_VENDOR_LIBRARY_NAME=$__GLX_VENDOR_LIBRARY_NAME"

exec java -Xmx3G -ea -cp "build/classes:src/main/resources:lib/*" bf.Main "$@"
