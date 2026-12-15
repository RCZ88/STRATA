#!/usr/bin/env bash
# ROUND 4 FIX 2 battery runner. Scratch CWD = THE DEPLOY TRAP layout:
# one CWD sidecar + a materials.txt naming ONLY the new texture stem.
#
# ROUND 10 NOTE: the sandbox recycle between rounds deleted work/round3/ (the
# original R3 fixture bytes). When the originals are absent the runner
# SYNTHESIZES semantically faithful fixtures from the R4 report's documented
# contract (docs/ROUND4_IMPLEMENTATION_REPORT.md: B-prime = 4 cuboids with a
# 'mast' bone wearing #6e5a4e; sidecar slots {6e5a4e=rusted_iron}; canary =
# units vox / voxPerMetre 32 for the R9 rejection contract). The battery
# asserts loader LOGIC (merge, stems, rejection), never fixture bytes.
set -uo pipefail
RUN_DIR="/home/z/my-project/work/round4/fix2_battery"
ROOT="/home/z/my-project/blockforge"
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
rm -rf "$RUN_DIR"
mkdir -p "$RUN_DIR/boxmodels/materials" "$RUN_DIR/textures"
SRC="/home/z/my-project/work/round3/loader_run"
if [ -f "$SRC/boxmodels/floodlight_pylon.json" ]; then
  cp "$SRC/boxmodels/floodlight_pylon.json" "$RUN_DIR/boxmodels/"
  cp "$SRC/boxmodels/canary_vpm32.json" "$RUN_DIR/boxmodels/"
  cp "$SRC/boxmodels/materials/floodlight_pylon.json" "$RUN_DIR/boxmodels/materials/"
  cp "$SRC/textures/rusted_iron.png" "$RUN_DIR/textures/"
else
  python3 - "$RUN_DIR" <<'PYEOF'
import json, struct, sys, zlib
run = sys.argv[1]
# B-prime: 4 cuboids, one 'mast' bone in #6e5a4e (R4 report contract)
model = {
    "name": "floodlight_pylon", "format": "designbridge.boxmodel.v1",
    "bones": [
        {"name": "plinth", "parent": None, "pivot": [0, 0, 0], "cubes": [
            {"origin": [-3, 0, -3], "size": [6, 2, 6], "color": "#292f34"}]},
        {"name": "mast", "parent": "plinth", "pivot": [0, 2, 0], "cubes": [
            {"origin": [-1, 2, -1], "size": [2, 14, 2], "color": "#6e5a4e"}]},
        {"name": "yoke", "parent": "mast", "pivot": [0, 16, 0], "cubes": [
            {"origin": [-2, 16, -2], "size": [4, 1, 4], "color": "#555b5d"}]},
        {"name": "lamp", "parent": "yoke", "pivot": [0, 17, 0], "cubes": [
            {"origin": [-1, 17, -1], "size": [2, 2, 2], "color": "#fff0a6"}]},
    ],
}
open(f"{run}/boxmodels/floodlight_pylon.json", "w").write(json.dumps(model))
# canary: declared units vox / voxPerMetre 32 -> must be REJECTED (R9 contract)
canary = {
    "name": "canary_vpm32", "format": "designbridge.boxmodel.v1",
    "units": "vox", "voxPerMetre": 32,
    "bones": [{"name": "b", "parent": None, "pivot": [0, 0, 0], "cubes": [
        {"origin": [0, 0, 0], "size": [2, 2, 2], "color": "#777975"}]}],
}
open(f"{run}/boxmodels/canary_vpm32.json", "w").write(json.dumps(canary))
sidecar = {"format": "strata.materials.v1", "slots": [
    {"color": "#6e5a4e", "texture": "rusted_iron"}]}
open(f"{run}/boxmodels/materials/floodlight_pylon.json", "w").write(json.dumps(sidecar))
# rusted_iron.png: valid 16x16 RGBA tile (PIL-encoded - byte-safe for ImageIO)
from PIL import Image
Image.new("RGBA", (16, 16), (0x6E, 0x5A, 0x4E, 0xFF)).save(f"{run}/textures/rusted_iron.png")
print("[fix2-runner] synthesized semantically faithful fixtures (work/round3 recycled)")
PYEOF
fi
printf 'rusted_iron\n' > "$RUN_DIR/textures/materials.txt"
cd "$RUN_DIR"
CP="/home/z/my-project/scripts/round4/probe-classes:$ROOT/src/main/resources:$ROOT/build/classes:$(ls $ROOT/lib/*.jar | tr '\n' ':' | sed 's/:$//')"
"$JDK/bin/java" -cp "$CP" Fix2Battery
EXIT=$?
echo "FIX2_BATTERY_EXIT=$EXIT"
exit $EXIT
