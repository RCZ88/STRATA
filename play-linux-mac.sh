#!/bin/sh
# STRATA launcher - Linux (macOS: also works if you have java 21 installed)
cd "$(dirname "$0")" || exit 1

if ! command -v java >/dev/null 2>&1; then
    echo "[ERROR] Java not found. Install Java 21 (Adoptium Temurin): https://adoptium.net"
    exit 1
fi

MAJOR=$(java -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/')
if [ "$MAJOR" -lt 21 ] 2>/dev/null; then
    echo "[WARN] STRATA needs Java 21+ (found major version $MAJOR)."
    echo "       Install from https://adoptium.net and retry."
    exit 1
fi

# IMPORTANT: Gradle compiles to build/classes/java/main + build/resources/main.
# build/classes is an OLD manual-javac tree from earlier sessions. Launching it
# silently runs months-old code (missing UI, bosses, terrain and render fixes),
# which is why the game kept "reverting" to broken builds.
CLASSES="build/classes/java/main"
RESOURCES="build/resources/main"
if [ ! -d "$CLASSES" ]; then
    CLASSES="build/classes"
    RESOURCES="src/main/resources"
fi

# Always sync with the sources so the launcher can never run a stale tree.
# Gradle is incremental, so this is a couple of seconds when nothing changed.
if [ -x ./gradlew ]; then
    echo "Building STRATA (incremental)..."
    if ! ./gradlew classes processResources -q; then
        echo "[ERROR] Build failed. Run './gradlew classes processResources' for details."
        exit 1
    fi
fi

echo "Starting STRATA... (first boot compiles shaders, give it ~30 seconds)"
exec java -Xmx3G -cp "$CLASSES:$RESOURCES:src/main/resources:lib/*" bf.Main "$@"
