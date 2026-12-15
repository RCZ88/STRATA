# ROUND 7B — Task 7B-a2: tree/flora asset provenance & runtime audit (completion)

Completion agent for the expired 7B-a run. All commands verified 2026-12-08 from a clean shell.
**blockforge/ is READ-ONLY** for this audit — every command below only reads it; all outputs go to
`work/round7b/tree/`. JDK: `/home/z/my-project/tools/jdk-21.0.13.1+2/bin/{java,javac}` (no `javac` on PATH).

## Environment / common variables

```bash
JDK=/home/z/my-project/tools/jdk-21.0.13.1+2/bin
BF=/home/z/my-project/blockforge
OUT=/home/z/my-project/work/round7b/tree
CP_PROBE="$OUT/classes:$BF/build/classes:$BF/src/main/resources:$BF/lib/*"
```

## 1. tree_save_scan.py → save_scan.json            (exit 0)

Scans `blockforge/saves/strata.db` READ-ONLY (sqlite `mode=ro`); flora_prop variant totals,
tree-block totals, nearest chunks/props to the saved player (seed 1337).

```bash
python3 /home/z/my-project/scripts/round7b/tree_save_scan.py
```

## 2. tree_provenance_dump.py → provenance.json      (exit 0)

Extracts FLORA_PROP_MODELS from DesignBridge.java source, resolves CWD-sidecar vs classpath layer
per key, sha256/semantic cross-checks against `upload/zip83|108|247` + `audit_assets/` manifests.

```bash
python3 /home/z/my-project/scripts/round7b/tree_provenance_dump.py
```

## 3. tree_geometry_source.py → geometry_source.json (exit 0)

Parses `boxmodels/tree_sluice_cedar_s.json` with the exact parseV1 math (vox*0.0625, x/z +0.5).

```bash
python3 /home/z/my-project/scripts/round7b/tree_geometry_source.py
```

## 4. TreeGeometryProbe (java) → geometry_runtime.json, probe_stderr.log, probe_stdout.log (exit 0)

Real production load path (BlockRegistry.load → Atlas.bake → DesignBridge.loadAll) from CWD=blockforge,
then modelForRender + appendModel dry-run per flora key. Writes only into `$OUT`.

```bash
cd "$OUT/classes" && "$JDK/javac" -cp "$CP_PROBE" TreeGeometryProbe.java TreeWorldgenProbe.java
cd "$BF" && "$JDK/java" -cp "$CP_PROBE" TreeGeometryProbe "$OUT"
```

## 5. tree_geometry_compare.py → gaps.json + json_vs_runtime.json  (exit 0)

Merges 3+4; emits per-cuboid/bone diffs, bone-attach gaps, material LUT resolution, warn-once stats,
and the definitive json-vs-runtime verdict deliverable (7B-a2 addition).

```bash
python3 /home/z/my-project/scripts/round7b/tree_geometry_compare.py
```

## 6. TreeWorldgenProbe (java) → tree_worldgen_check.json (exit 0)

Regenerates the 5x5 chunk area around spawn with the real production WorldGen (seed 1337, headless,
no GL) and dumps component analysis + stump column + per-chunk census + full tree-cell list
(`gen_tree_cells_5x5`, 7B-a2 addition used by step 7).

```bash
cd "$BF" && "$JDK/java" -cp "$CP_PROBE" TreeWorldgenProbe "$OUT"
```

## 7. tree_save_vs_gen.py → save_vs_gen.json        (exit 0, NEW in 7B-a2)

The attribution script: parses the AUTHORED structure JSONs (tree_sluice_cedar_l/m/xl) for
6-connected components + authored floaters, then diffs fresh-gen cells vs the user save cell-by-cell
in the same 5x5 window. Proves: detached legs are authored; save/load is lossless; vine groundcover
in the save is a v5.8-era legacy.

```bash
python3 /home/z/my-project/scripts/round7b/tree_save_vs_gen.py
```

## 8. tree_blocktree_connectivity.py → blocktree_connectivity.json (exit 0)

6-connected BFS over blocks 168/169/214/170 across ALL saved chunks. 7B-a2 additions: component
classification (tree_system / canopy_only_floating / vine_only), base-grounding of every tree_system,
and corrected canopy-only-floater counts (6 comps/69 voxels; the legacy field 77 included vine blobs).

```bash
python3 /home/z/my-project/scripts/round7b/tree_blocktree_connectivity.py
```

## 9. tree_summary_build.py → summary.json          (exit 0, NEW in 7B-a2)

Assembles the machine-readable deliverable from artifacts 1-8.

```bash
python3 /home/z/my-project/scripts/round7b/tree_summary_build.py
```

## 10. Screenshot (llvmpipe, DIAGNOSTIC ONLY) → tree_spawn_screenshot_llvmpipe_v2.png

The game cannot be pointed at a tree without editing game code, so the camera is aimed through the
SAVE meta (px/py/pz/yaw/pitch) inside a **snapshot copy** of the install. Never run this against the
real `blockforge/` — CWD-relative writes (saves/strata.db autosave, shader_cache, glgate/) would
mutate it (the previous agent's run3 did exactly that: `[save] session saved (59 edited chunks)`).

```bash
OUT=/home/z/my-project/work/round7b/tree
rm -rf $OUT/bf_shot && mkdir -p $OUT/bf_shot
cp -a /home/z/my-project/blockforge/build /home/z/my-project/blockforge/lib \
      /home/z/my-project/blockforge/src /home/z/my-project/blockforge/templates \
      /home/z/my-project/blockforge/settings.json /home/z/my-project/blockforge/controls.json $OUT/bf_shot/
mkdir -p $OUT/bf_shot/saves $OUT/bf_shot/glgate
cp /home/z/my-project/blockforge/saves/strata.db $OUT/bf_shot/saves/strata.db
# aim the camera at the fragmented cedar_l (bbox x -12..-2, y 67..81, z -8..2):
python3 - <<'PY'
import sqlite3
con = sqlite3.connect('/home/z/my-project/work/round7b/tree/bf_shot/saves/strata.db')
for k, v in [('px','-20.5'),('py','68.0'),('pz','8.5'),('yaw','0.865'),('pitch','0.28')]:
    con.execute("UPDATE meta SET v=? WHERE k=?", (v, k))
con.commit(); con.close()
PY
(Xvfb :77 -screen 0 1600x1200x24 -nolisten tcp >/tmp/xvfb77.log 2>&1 &)
mkdir -p /tmp/xdg && chmod 700 /tmp/xdg
cd $OUT/bf_shot
DISPLAY=:77 XDG_RUNTIME_DIR=/tmp/xdg LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe \
  nohup /home/z/my-project/tools/jdk-21.0.13.1+2/bin/java -Xmx3G \
  -cp "build/classes:src/main/resources:lib/*" bf.Main --glgate > glgate_run_a2b.log 2>&1 &
# poll for the GLGate world shot (~100 s on llvmpipe), then kill:
for i in $(seq 1 30); do [ -f glgate/glgate_00_world.png ] && break; sleep 10; done
pkill -f "bf.Main --glgate"
cp glgate/glgate_00_world.png ../tree_spawn_screenshot_llvmpipe_v2.png
```

GL line proves software rendering: `[GL] vendor=Mesa | renderer=llvmpipe (LLVM 19.1.7, 256 bits) |
version=4.5 (Core Profile) Mesa 25.0.7-2+deb13u1`; `[save] player restored at -20.5,68.0,8.5 (SURVIVAL)`.

## Artifact map (work/round7b/tree/)

| file | producer | notes |
|---|---|---|
| provenance.json | tree_provenance_dump.py | 44 flora keys, 24 structures, 13 textures, layer+sha audit |
| save_scan.json | tree_save_scan.py | save DB flora/tree census |
| geometry_source.json | tree_geometry_source.py | parseV1 math on cedar_s |
| geometry_runtime.json | TreeGeometryProbe | 44 keys, 34 resolved, warn-once capture |
| probe_stdout.log / probe_stderr.log | TreeGeometryProbe | captured load output |
| gaps.json | tree_geometry_compare.py | per-cuboid diffs + material LUT |
| json_vs_runtime.json | tree_geometry_compare.py (7B-a2) | DEFINITIVE boxmodel verdict |
| tree_worldgen_check.json | TreeWorldgenProbe | fresh-gen fragmentation + cell dump |
| save_vs_gen.json | tree_save_vs_gen.py (7B-a2) | attribution: authored vs worldgen vs save/load |
| blocktree_connectivity.json | tree_blocktree_connectivity.py | save-wide component classes |
| tree_provenance_at.json | previous agent | per-cell region_flora key probe (cedar_l) |
| summary.json | tree_summary_build.py (7B-a2) | machine-readable deliverable |
| tree_spawn_screenshot_llvmpipe*.png | GLGate run in bf_shot | llvmpipe, diagnostic only |
| glgate_run*.log, rerun_*.out | run logs | exit-code evidence |
| zipref/ | previous agent | 2 zip247 reference files |
| classes/ | probe sources+classes | compiled with bundled javac |
| bf_shot/ | snapshot install | contains the screenshot runs (safe to delete) |

## Key protected-code check

Round 4 markers verified in place and untouched by this audit:
`DesignBridge.java:26 MODEL_ALIASES`, `:423-429 ROUND 4 FIX 2`, `:493 modelForRender`,
`:524-526 warn-once`, `:991-994 ROUND 4 FIX 1`; `Main.java:2164/2209 ROUND 5C FIX`.
