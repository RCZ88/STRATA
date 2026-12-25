#!/bin/bash
set -uo pipefail
cd /home/z/my-project/blockforge
rm -f /tmp/.X98-lock /tmp/.X11-unix/X98 2>/dev/null
Xvfb :98 -screen 0 1280x720x24 > /home/z/my-project/blockforge/evidence/r33/xvfb_bench.log 2>&1 &
XPID=$!
sleep 2
if ! kill -0 $XPID 2>/dev/null; then echo "XVFB_FAILED"; exit 2; fi
rm -rf /tmp/bench_cwd && mkdir -p /tmp/bench_cwd && cd /tmp/bench_cwd
export DISPLAY=:98
export XDG_RUNTIME_DIR=/tmp/xdg98
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
CP="/home/z/my-project/blockforge/build/classes:/home/z/my-project/blockforge/src/main/resources:$(ls /home/z/my-project/blockforge/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
timeout 700 java -Xmx2g -Djava.awt.headless=false -cp "$CP" bf.Main --win 1280x720 --bench stress 300 --bench-out=/home/z/my-project/blockforge/evidence/r33/bench_report_r33.csv --bench-frames-out=/home/z/my-project/blockforge/evidence/r33/bench_frames_r33.csv > /home/z/my-project/blockforge/evidence/r33/bench_r33.log 2>&1
echo "BENCH_EXIT=$?" >> /home/z/my-project/blockforge/evidence/r33/bench_r33.log
kill $XPID 2>/dev/null
