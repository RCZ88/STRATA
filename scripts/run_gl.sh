#!/bin/sh
# W2 GL-run wrapper: owns a throwaway Xvfb display for one java invocation
# (observe-scene / asset-probe / GLGate captures on this headless sandbox).
# Usage: scripts/run_gl.sh <java args...>
# Env in: none special. Env out: none. Xvfb dies with the run.
set -u
DISP=":77"
SOCKET="/tmp/.X11-unix/X77"
rm -f "$SOCKET" 2>/dev/null
Xvfb "$DISP" -screen 0 1280x720x24 -nolisten tcp >/tmp/xvfb_run_gl.log 2>&1 &
XPID=$!
for i in $(seq 1 50); do
   [ -S "$SOCKET" ] && break
   sleep 0.1
done
if [ ! -S "$SOCKET" ]; then
   echo "[run_gl] Xvfb failed to create $SOCKET - see /tmp/xvfb_run_gl.log" >&2
   kill $XPID 2>/dev/null
   exit 3
fi
mkdir -p /tmp/xdg && chmod 700 /tmp/xdg
export DISPLAY="$DISP"
export XDG_RUNTIME_DIR=/tmp/xdg
cd "$(dirname "$0")/.." || exit 1
CP="build/classes:src/main/resources:$(ls lib/*.jar | tr '\n' ':')"
java -Djava.awt.headless=true -cp "$CP" bf.Main "$@"
RC=$?
kill $XPID 2>/dev/null
exit $RC
