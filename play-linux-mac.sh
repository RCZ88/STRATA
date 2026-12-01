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

echo "Starting STRATA... (first boot compiles shaders, give it ~30 seconds)"
exec java -Xmx3G -cp "build/classes:src/main/resources:lib/*" bf.Main
