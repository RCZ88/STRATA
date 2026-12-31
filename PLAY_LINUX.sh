#!/usr/bin/env bash
# =============================================================================
# STRATA - RTX-LOCKED LAUNCHER (R41)
#
# WHY THIS EXISTS: environment variables that steer PRIME offload must exist
# BEFORE the JVM starts - setting them in Java is too late for GLFW/GL. This
# script reads the same user_gpu_prefs.json the game writes, engages the
# NVIDIA offload for the whole process tree (X11/GLX + Wayland/EGL + Vulkan),
# strips any desktop-session DRI_PRIME that would outrank it, then execs the
# game. Launch the game through this script (or the in-game RESTART GPU NOW,
# which re-execs with the identical env) and the RTX renders every frame.
#
# Usage:   ./PLAY_LINUX.sh [game args...]
# Force iGPU (debug): STRATA_GPU=intel ./PLAY_LINUX.sh
# =============================================================================
set -u
cd "$(dirname "$0")"

GPU_MODE="${STRATA_GPU:-}"

# ---- 1. read the saved preference (same file + semantics as GpuPrefs.java) --
PREF="HIGH_PERFORMANCE"   # the default law: never the integrated adapter
if [ -f user_gpu_prefs.json ]; then
    SAVED=$(grep -o '"pref"[[:space:]]*:[[:space:]]*"[A-Z_]*"' user_gpu_prefs.json \
            | grep -o '[A-Z_]*"$' | grep -o '^[A-Z_]*')
    [ -n "${SAVED:-}" ] && PREF="$SAVED"
fi

# ---- 2. is an NVIDIA driver present at all? --------------------------------
NVIDIA_OK=0
[ -e /proc/driver/nvidia/version ] && NVIDIA_OK=1
[ -e /dev/nvidia0 ] && NVIDIA_OK=1
if [ "$NVIDIA_OK" -eq 0 ] && command -v nvidia-smi >/dev/null 2>&1; then
    nvidia-smi -L >/dev/null 2>&1 && NVIDIA_OK=1
fi

# ---- 3. decide the mode ------------------------------------------------------
if [ -z "$GPU_MODE" ]; then
    if [ "$PREF" = "HIGH_PERFORMANCE" ]; then
        GPU_MODE="nvidia"
    else
        GPU_MODE="default"
    fi
fi

echo "== STRATA RTX LAUNCHER ===================================================="
echo " saved preference : $PREF   (user_gpu_prefs.json)"
echo " nvidia driver    : $([ $NVIDIA_OK -eq 1 ] && echo PRESENT || echo NOT FOUND)"
echo " gpu mode         : $GPU_MODE"

# ---- 4. engage the NVIDIA offload (GLX + EGL + VK lanes) --------------------
if [ "$GPU_MODE" = "nvidia" ]; then
    if [ "$NVIDIA_OK" -eq 1 ]; then
        unset DRI_PRIME
        export __NV_PRIME_RENDER_OFFLOAD=1
        export __GLX_VENDOR_LIBRARY_NAME=nvidia
        export __VK_LAYER_NV_optimus=NVIDIA_only
        # Wayland/EGL lane: only when the vendor JSON exists (never blank the ICD)
        for ICD in /usr/share/glvnd/egl_vendor.d/10_nvidia.json \
                   /etc/glvnd/egl_vendor.d/10_nvidia.json; do
            if [ -f "$ICD" ]; then
                export __EGL_VENDOR_LIBRARY_FILENAMES="$ICD"
                echo " egl vendor json  : $ICD"
                break
            fi
        done
        echo " offload env      : __NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia __VK_LAYER_NV_optimus=NVIDIA_only${__EGL_VENDOR_LIBRARY_FILENAMES:+ __EGL_VENDOR_LIBRARY_FILENAMES=$__EGL_VENDOR_LIBRARY_FILENAMES}"
        echo " dri prime        : ${DRI_PRIME:-<unset, good>}"
    else
        echo " !! no NVIDIA driver detected - launching WITHOUT offload"
        GPU_MODE="default"
    fi
fi
if [ "$GPU_MODE" = "default" ]; then
    unset __NV_PRIME_RENDER_OFFLOAD __GLX_VENDOR_LIBRARY_NAME __VK_LAYER_NV_optimus __EGL_VENDOR_LIBRARY_FILENAMES
fi

# ---- 5. optional pre-flight: what would glxinfo report? ---------------------
if command -v glxinfo >/dev/null 2>&1 && [ "$GPU_MODE" = "nvidia" ]; then
    RENDERER=$(glxinfo -B 2>/dev/null | grep -m1 -i 'renderer' | cut -d: -f2- | xargs)
    VENDOR=$(glxinfo -B 2>/dev/null | grep -m1 -i 'vendor' | cut -d: -f2- | xargs)
    echo " glxinfo (offload): vendor=${VENDOR:-?} renderer=${RENDERER:-?}"
    case "$RENDERER $VENDOR" in
        *[Nn][Vv][Ii][Dd][Ii][Aa]*|*RTX*|*GeForce*)
            echo " pre-flight       : NVIDIA CONTEXT CONFIRMED";;
        *)
            echo " !! pre-flight still reports a non-NVIDIA renderer - the game's";;
    esac
fi
echo "=========================================================================="

# ---- 6. classpath + natives -------------------------------------------------
if [ ! -f build/classes/bf/Main.class ]; then
    if command -v javac >/dev/null 2>&1; then
        echo "[launcher] build/classes missing - compiling from src/main/java..."
        find src/main/java -name '*.java' > /tmp/strata_sources.txt
        CP_JARS=$(find lib -name '*.jar' -printf '%p:' 2>/dev/null)
        javac -encoding UTF-8 -cp "$CP_JARS" -d build/classes @/tmp/strata_sources.txt \
            || { echo "[launcher] COMPILE FAILED - fix the errors above and relaunch"; exit 1; }
    else
        echo "[launcher] build/classes/bf/Main.class missing and no javac found - build the project first"; exit 1
    fi
fi

CP="build/classes"
for J in lib/*.jar; do [ -f "$J" ] && CP="$CP:$J"; done
[ -d lib/windows ] && for J in lib/windows/*.jar; do [ -f "$J" ] && CP="$CP:$J"; done

JVM_ARGS=()
if [ -f lib/native/libstrata_rml.so ]; then
    JVM_ARGS+=("-Djava.library.path=lib/native")
    echo "[launcher] natives: lib/native (strata_rml bridge)"
fi

# ---- 7. launch ---------------------------------------------------------------
echo "[launcher] exec java -cp ... bf.Main $*"
exec java "${JVM_ARGS[@]}" -cp "$CP" bf.Main "$@"
