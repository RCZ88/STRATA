#!/bin/sh
# STRATA v5.7.1 launcher - SELF-HEALING + LIB GUARDIAN.
#
# This launcher fixes BOTH known "unzip-over-install" failure classes for good:
#
#  A) MIXED build/classes ("NoClassDefFoundError: bf/world/World$LightScratch"):
#     updating by unzipping over an existing install can leave build/classes
#     half-new/half-old. The OLD integrity probe loaded every .class but never
#     resolved the classes each one references - so a new World.class whose
#     nested World$LightScratch.class never arrived PASSED the probe and died
#     at World.<clinit>. The probe now constant-pool-scans every class and
#     resolves every referenced type, and the launcher rebuilds on any miss.
#
#  B) MIXED lib/ ("[LWJGL] Incompatible Java and native library versions"):
#     old LWJGL jars from a previous install sitting next to the new ones get
#     ALL loaded via lib/*. This launcher keeps only the newest LWJGL version
#     family and moves every foreign-version jar to lib/stale/ (never deleted).
#
# Usage:
#   ./play-linux-mac.sh                 normal boot (verify + auto-repair)
#   ./play-linux-mac.sh --rebuild       force a clean rebuild from source
#   ./play-linux-mac.sh --verify        check EVERY shipped file vs the manifest
#   ./play-linux-mac.sh --atlas F.png   dump the block-atlas contact sheet + audit
cd "$(dirname "$0")" || exit 1

VERSION=STRATA-1.0.2
STAMP=build/classes/.build-stamp
CP="build/classes:src/main/resources:lib/*"

if ! command -v java >/dev/null 2>&1; then
    echo "[ERROR] Java not found. Install Java 21 (Adoptium Temurin): https://adoptium.net"
    exit 1
fi

MAJOR=$(java -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/')
if [ "$MAJOR" -lt 21 ] 2>/dev/null; then
    echo "[ERROR] STRATA needs Java 21+ (found major version $MAJOR)."
    echo "        Install from https://adoptium.net and retry."
    exit 1
fi

# ---- B) LWJGL jar guardian (pure sh - runs even if build/classes is broken) ----
# Rule: every lwjgl*.jar version must equal the newest core lwjgl-<v>.jar.
# Foreign versions (left behind by an unzip-over-install) -> lib/stale/.
ver3() {
    echo "$1" | awk -F. '{printf "%d%03d%03d\n", $1+0, ($2+0 < 999 ? $2+0 : 999), ($3+0 < 999 ? $3+0 : 999)}'
}
CORE=""; COREN=0
for f in lib/lwjgl-[0-9]*.jar; do
    [ -e "$f" ] || continue
    v=$(basename "$f" | sed -nE 's/^lwjgl-([0-9]+\.[0-9]+(\.[0-9]+)?)\.jar$/\1/p')
    [ -n "$v" ] || continue
    n=$(ver3 "$v")
    if [ -z "$CORE" ] || [ "$n" -gt "$COREN" ]; then CORE=$v; COREN=$n; fi
done
if [ -n "$CORE" ]; then
    MOVED=0
    mkdir -p lib/stale
    for f in lib/lwjgl*.jar; do
        [ -e "$f" ] || continue
        v=$(basename "$f" | sed -nE 's/^lwjgl(-[a-z0-9]+)?-([0-9]+\.[0-9]+(\.[0-9]+)?)((-natives-)?[a-z0-9-]*)*\.jar$/\2/p')
        [ -n "$v" ] || continue
        n=$(ver3 "$v")
        if [ "$n" != "$COREN" ]; then
            mv "$f" "lib/stale/$(basename "$f")"
            MOVED=$((MOVED+1))
        fi
    done
    if [ "$MOVED" -gt 0 ]; then
        echo "[launcher] lib guardian: moved $MOVED foreign-version LWJGL jar(s) to lib/stale/ (kept LWJGL $CORE)"
    fi
fi

case "${1:-}" in
    --atlas)
        exec java -cp "$CP" bf.debug.BootProbe atlas "${2:-atlas_dump.png}"
        ;;
    --verify)
        exec java -cp "$CP" bf.debug.BootProbe verify packaging/manifest-sha256.txt
        ;;
esac

NEED=0
if [ "${1:-}" = "--rebuild" ]; then
    NEED=1
fi

if [ "$NEED" -eq 0 ] && [ "$(cat "$STAMP" 2>/dev/null)" != "$VERSION" ]; then
    NEED=1
fi

if [ "$NEED" -eq 0 ]; then
    # fast path: classes match the shipped stamp - still verify they link AND
    # that every referenced class (nested classes included) is really there.
    java -cp "$CP" bf.debug.BootProbe integrity >/dev/null 2>&1 || NEED=1
fi

if [ "$NEED" -ne 0 ]; then
    if command -v javac >/dev/null 2>&1; then
        echo "[launcher] repairing the install: rebuilding every class from source (one-time, ~20-40 s)..."
        rm -rf build/classes
        mkdir -p build/classes
        find src/main/java -name '*.java' > build/.sources.txt
        if javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @build/.sources.txt; then
            echo "$VERSION" > "$STAMP"
            if java -cp "$CP" bf.debug.BootProbe integrity; then
                echo "[launcher] repair OK"
            else
                echo "[ERROR] classes still inconsistent after a clean rebuild -"
                echo "        your source tree is incomplete. Re-extract the full zip over this folder."
                exit 1
            fi
        else
            echo "[ERROR] rebuild failed - see the compiler messages above."
            echo "        Your source files may be from two different versions (partial copy)."
            echo "        Re-extract the full zip over this folder and run again."
            exit 1
        fi
    else
        echo "[WARN] javac not found (JRE-only install) - cannot auto-repair. Trying the shipped classes as-is..."
        if ! java -cp "$CP" bf.debug.BootProbe integrity; then
            echo "[ERROR] the shipped classes are inconsistent (a partial copy-paste?) and javac"
            echo "        is not available to repair them."
            echo "        Fix ONE of these ways:"
            echo "          1) install a JDK 21 (https://adoptium.net) and run ./play-linux-mac.sh again"
            echo "          2) re-extract the complete zip over this folder so no file is half-copied"
            exit 1
        fi
    fi
fi

# ---- final LWJGL gate: the game must boot with ONE version family or not at all
if ! java -cp "$CP" bf.debug.BootProbe lwjgl >/dev/null 2>&1; then
    echo "[ERROR] lib/ still holds inconsistent LWJGL jar versions."
    echo "        Delete every lwjgl*.jar in lib/ and re-extract the release zip over lib/."
    exit 1
fi

# ---- R28-verify W6.2: DETERMINISTIC DISCRETE-GPU SELECTION ----------------
# Hybrid-graphics laptops default the JVM to the power-saving iGPU, which
# silently caps FSR1/CSM/GTAO throughput. The offload variables MUST be
# exported BEFORE the JVM starts (they are read by the driver at GL context
# creation, not per-frame). We set both families:
#   DRI_PRIME=1                              (Mesa PRIME: render on card1)
#   __NV_PRIME_RENDER_OFFLOAD=1 + __GLX_VENDOR_LIBRARY_NAME=nvidia
#                                            (NVIDIA PRIME render offload)
# Verify in-game: the settings ACTIVE GPU row (or the boot [gfx] log line)
# must show the discrete adapter (NOT llvmpipe/softpipe/swiftshader and not
# the iGPU string). The engine already toasts a loud SOFTWARE GL warning
# (InputController) and auto-disables GI/SSR when it detects software GL.
if [ -n "${STRATA_FORCE_NVIDIA:-}" ] || [ "${PREFERRED_GPU:-nvidia}" = "nvidia" ]; then
    unset DRI_PRIME
    export __NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia __VK_LAYER_NV_optimus=NVIDIA_only
    EGL_JSON=/usr/share/glvnd/egl_vendor.d/10_nvidia.json
    [ -f "$EGL_JSON" ] && export __EGL_VENDOR_LIBRARY_FILENAMES="$EGL_JSON"
    unset WAYLAND_DISPLAY 2>/dev/null || true
    echo "[gpu] launcher: NVIDIA PRIME offload lane (DRI_PRIME unset)"
else
    unset __NV_PRIME_RENDER_OFFLOAD __GLX_VENDOR_LIBRARY_NAME __VK_LAYER_NV_optimus __EGL_VENDOR_LIBRARY_FILENAMES
    export DRI_PRIME=1
    echo "[gpu] launcher: Mesa lane (DRI_PRIME=1)"
fi

echo "Starting STRATA... (first boot compiles shaders, give it ~30 seconds)"
exec java -Xmx3G -cp "$CP" bf.Main "$@"
