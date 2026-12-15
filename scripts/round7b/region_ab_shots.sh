#!/usr/bin/env bash
# ROUND 7B-c: fixed-camera A/B region screenshots under Xvfb (llvmpipe/software,
# diagnostic only - the sandbox has no GPU/display).
#
# Pattern adapted from scripts/round4/run_glgate_control.sh (Round 4 proved that
# bf.Main --glgate under Xvfb :99 renders the world and writes glgate_00_world.png
# during the warmup phase). We reuse that mechanism, NOT by editing anything in
# blockforge/, but by giving each run its own CWD + save copy under
# work/round7b/region/ab/:
#   A = user's own save copy (seed 1337, spawn in Stratum 1 "Overgrown Shelf")
#   B = meta-only save (seed 1337, player dropped at x=1200 z=300 ->
#       Stratum 2 "Ashen Foundry Basin", sector S2_FOUNDRY_RING)
#   C = meta-only save (seed 1337, player dropped at x=2400 z=500 ->
#       Stratum 4 "Fractured Spire", sector S4_CROWN_APPROACH)  [best effort]
#
# Nothing under blockforge/ is written: the game runs with CWD=work dirs.
set -uo pipefail

ROOT=/home/z/my-project
BF=$ROOT/blockforge
WORK=$ROOT/work/round7b/region
AB=$WORK/ab
JDK=$ROOT/tools/jdk-21.0.13.1+2/bin
CP="$BF/build/classes:$BF/src/main/resources:$(ls "$BF"/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
export DISPLAY=:99
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -p "$XDG_RUNTIME_DIR" 2>/dev/null
rm -f /tmp/.X99-lock /tmp/.X11-unix/X99 2>/dev/null
mkdir -p /tmp/.X11-unix 2>/dev/null

wait_for_shot() { # $1=run_dir $2=timeout_s
    local dir=$1 tmo=$2 waited=0
    while [ $waited -lt "$tmo" ]; do
        if [ -s "$dir/glgate/glgate_00_world.png" ]; then
            sleep 4   # let the writer finish the PNG
            return 0
        fi
        sleep 2
        waited=$((waited + 2))
    done
    return 1
}

run_region() { # $1=run_dir $2=timeout $3=label
    local dir=$1 tmo=$2 label=$3
    cd "$dir"
    echo "[ab] launching STRATA --glgate in $dir (label $label)"
    "$JDK/java" -Xmx2G -Djava.awt.headless=false -Dorg.lwjgl.opengl.Display.allowSoftwareOpenGL=true \
        -cp "$CP" bf.Main --glgate > "$dir/boot.log" 2>&1 &
    local pid=$!
    if wait_for_shot "$dir" "$tmo"; then
        echo "[ab] shot appeared for $label"
        kill "$pid" 2>/dev/null; sleep 2; kill -9 "$pid" 2>/dev/null
        cp "$dir/glgate/glgate_00_world.png" "$WORK/shot_$label.png"
        echo "[ab] wrote $WORK/shot_$label.png"
        return 0
    fi
    echo "[ab] TIMEOUT/FAIL for $label (no glgate_00_world.png after ${tmo}s)"
    kill "$pid" 2>/dev/null; sleep 1; kill -9 "$pid" 2>/dev/null
    return 1
}

make_meta_save() { # $1=db_path $2=px $3=py $4=pz
    python3 - "$1" "$2" "$3" "$4" <<'PYEOF'
import sqlite3, sys
path, px, py, pz = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
con = sqlite3.connect(path)
cur = con.cursor()
cur.execute("CREATE TABLE chunks (seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL, placed BLOB, ghosts BLOB, shapes BLOB, heights BLOB, PRIMARY KEY(seed, cx, cz))")
cur.execute("CREATE TABLE ledger (seed INTEGER NOT NULL, k TEXT NOT NULL, type TEXT NOT NULL, v_num REAL, v_str TEXT, PRIMARY KEY(seed, k))")
cur.execute("CREATE TABLE machines (seed INTEGER NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, in_key TEXT NOT NULL DEFAULT '', in_count INTEGER NOT NULL DEFAULT 0, out_key TEXT NOT NULL DEFAULT '', out_count INTEGER NOT NULL DEFAULT 0, progress INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(seed, x, y, z))")
cur.execute("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)")
meta = {
 "schema_version": "7", "seed": "1337", "day_time": "0.3",
 "weather": "CLEAR", "weather_auto": "true", "weather_intensity": "0.0",
 "px": px, "py": py, "pz": pz, "yaw": "0.0", "pitch": "-0.12",
 "health": "20", "air": "200", "xp": "0", "level": "0",
 # creative+flying: the warmup window outlasts chunk-solidity, and the first
 # B/C runs proved it - the player fell through the generating chunk, died
 # ([death] Fell from a high place) and respawned at the world spawn, so the
 # shot came out at S1 spawn instead of the target region. Flying creative
 # keeps the camera parked exactly where we put it.
 "gamemode": "creative", "flying": "true", "stamina": "100.0", "poise": "100.0",
}
for k, v in meta.items():
    cur.execute("INSERT INTO meta(k, v) VALUES (?, ?)", (k, v))
# skip the fresh-boot bark path exactly like a real continuing save
con.execute("INSERT INTO ledger(seed, k, type, v_num) VALUES (1337, 'world.booted', 'bool', 1.0)")
con.commit(); con.close()
print("[ab] meta-only save written:", path, "player", px, py, pz, "(creative+flying)")
PYEOF
}

# --- 0. Xvfb --------------------------------------------------------------
echo "[ab] starting Xvfb :99 (1280x720x24, llvmpipe/software - diagnostic only)"
Xvfb :99 -screen 0 1280x720x24 > /tmp/xvfb_region7b.log 2>&1 &
XVFB_PID=$!
sleep 2

# --- 1. region A: the user's real save, spawn view ------------------------
A_DIR=$AB/A_s1_overgrown_shelf
mkdir -p "$A_DIR/saves"
cp "$BF/saves/strata.db" "$A_DIR/saves/strata.db"
cp "$BF/saves/strata.db-shm" "$A_DIR/saves/" 2>/dev/null || true
cp "$BF/saves/strata.db-wal" "$A_DIR/saves/" 2>/dev/null || true
run_region "$A_DIR" 240 s1_overgrown_shelf
A_RC=$?

# --- 2. region B: stratum 2 foundry ring (groundY=66 at 1200,300; hover 71)
B_DIR=$AB/B_s2_ashen_foundry
mkdir -p "$B_DIR/saves"
rm -f "$B_DIR/saves/strata.db"
make_meta_save "$B_DIR/saves/strata.db" "1200.5" "71.0" "300.5"
run_region "$B_DIR" 300 s2_ashen_foundry
B_RC=$?

# --- 3. region C: stratum 4 spire (groundY=161 at 2400,500; hover 166) -----
C_DIR=$AB/C_s4_fractured_spire
mkdir -p "$C_DIR/saves"
rm -f "$C_DIR/saves/strata.db"
make_meta_save "$C_DIR/saves/strata.db" "2400.5" "166.0" "500.5"
run_region "$C_DIR" 300 s4_fractured_spire
C_RC=$?

kill $XVFB_PID 2>/dev/null

# --- 4. pixel diff A vs B (+ C if present) ---------------------------------
python3 - <<'PYEOF'
import os
from PIL import Image, ImageChops
WORK = "/home/z/my-project/work/round7b/region"
def load(name):
    p = os.path.join(WORK, name)
    return Image.open(p).convert("RGB") if os.path.isfile(p) and os.path.getsize(p) > 0 else None
A = load("shot_s1_overgrown_shelf.png")
B = load("shot_s2_ashen_foundry.png")
C = load("shot_s4_fractured_spire.png")
def stats(x, y):
    if x is None or y is None or x.size != y.size:
        return None
    d = ImageChops.difference(x, y)
    px = d.load(); w, h = d.size
    tot = gt16 = gt32 = mad = 0
    for yy in range(0, h, 2):
        for xx in range(0, w, 2):
            r, g, b = px[xx, yy]
            m = (r + g + b) / 3.0
            mad += m; tot += 1
            if m > 16: gt16 += 1
            if m > 32: gt32 += 1
    return {"mean_abs_diff": round(mad / tot, 2), "pct_gt16": round(100.0 * gt16 / tot, 1),
            "pct_gt32": round(100.0 * gt32 / tot, 1)}
def diffimg(x, y, out):
    if x is None or y is None or x.size != y.size:
        return
    d = ImageChops.difference(x, y).point(lambda v: min(255, v * 4))
    d.save(out)
import json
report = {}
if A and B:
    report["A_vs_B"] = stats(A, B)
    diffimg(A, B, os.path.join(WORK, "diff_s1_overgrown_shelf_s2_ashen_foundry.png"))
if A and C:
    report["A_vs_C"] = stats(A, C)
    diffimg(A, C, os.path.join(WORK, "diff_s1_overgrown_shelf_s4_fractured_spire.png"))
if B and C:
    report["B_vs_C"] = stats(B, C)
    diffimg(B, C, os.path.join(WORK, "diff_s2_ashen_foundry_s4_fractured_spire.png"))
with open(os.path.join(WORK, "ab_shot_stats.json"), "w") as f:
    json.dump(report, f, indent=1)
print("[ab] shot stats:", json.dumps(report))
PYEOF

echo "[ab] region runs exit codes: A=$A_RC B=$B_RC C=$C_RC"
echo "[ab] done - shots + diff under $WORK (llvmpipe/software, diagnostic only)"
