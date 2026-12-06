#!/bin/sh
# STRATA v5.7 launcher - SELF-HEALING.
#
# This fixes the "NoClassDefFoundError: bf/debug/StallWatchdog$QueueDepths"
# class of boot failures for good. Updating by unzipping over an existing
# install can leave build/classes in a mixed state (some new files, some old,
# some missing). Before starting the game this launcher:
#   1. checks the build stamp (build/classes/.build-stamp),
#   2. loads+links every installed class (bf.debug.BootProbe integrity),
#   3. and if anything is off, REBUILDS all classes from the shipped sources
#      (needs javac from a JDK 21; with only a JRE it falls back to the shipped
#      classes and explains the problem instead of failing silently).
#
# Usage:
#   ./play-linux-mac.sh                 normal boot (verify + auto-repair)
#   ./play-linux-mac.sh --rebuild       force a clean rebuild from source
#   ./play-linux-mac.sh --verify        check EVERY shipped file vs the manifest
#   ./play-linux-mac.sh --atlas F.png   dump the block-atlas contact sheet + audit
cd "$(dirname "$0")" || exit 1

VERSION=STRATA-1.0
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
    # fast path: classes match the shipped stamp - still verify they link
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

echo "Starting STRATA... (first boot compiles shaders, give it ~30 seconds)"
exec java -Xmx3G -cp "$CP" bf.Main
