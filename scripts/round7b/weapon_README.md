# ROUND 7B — task 7B-b: weapon asset provenance + texture/UV/texel-density audit

Selected weapon: **CUTTER BLADE** — item `cutter_blade` (id 1112), family
`kinetic_rim_caster` (id 5000, `release: "1.0"` in weapons.json), held rigs
`wpn_rim_caster_mk1` / `mk2_gyro` / `mk3_arch`, canonical 3-socket loadout
(HEAD `cutter_blade`, CAPACITOR `strata_core`, RELIC `wardens_lamp`).

All scripts are READ-ONLY on `/home/z/my-project/blockforge/` — outputs land in
`/home/z/my-project/work/round7b/weapon/` and `/home/z/my-project/scripts/round7b/`.

## One-shot rerun

```sh
sh /home/z/my-project/scripts/round7b/weapon_run_probe.sh
```

Runs: compile+run Java probe (production CWD), sidecar-precedence run, headless
atlas bake/dump, provenance dump, UV/texel trace, software preview render.
Exits 0 when everything is green.

## Individual commands

### 1. Runtime probe (uv / layer binding / registry ids / precedence witnesses)
```sh
/home/z/my-project/tools/jdk-21.0.13.1+2/bin/javac \
  -cp "blockforge/build/classes:blockforge/src/main/resources:blockforge/lib/*" \
  -d work/round7b/weapon/classes scripts/round7b/WeaponRuntimeProbe.java
cd /home/z/my-project/blockforge && \
/home/z/my-project/tools/jdk-21.0.13.1+2/bin/java \
  -cp "build/classes:src/main/resources:/home/z/my-project/work/round7b/weapon/classes:lib/*" \
  WeaponRuntimeProbe /home/z/my-project/work/round7b/weapon
```
Writes `runtime_capture.json` (registry ids, per-cuboid layer bindings AFTER
`DesignBridge.resolveMaterials`, runtime UV stats, atlas cell owners) and
`runtime_verts.json` (1188 verts x 13 floats of the exact HandRenderer vertex
stream, captured by reflection on the private `HandRenderer.fb` in the
`renderer==null` headless test mode where `flush()` only counts verts).

### 2. Sidecar precedence proof (Round 4 FIX 2 semantics)
```sh
cd /home/z/my-project/work/round7b/weapon/cwdtest_sidecar && \
/home/z/my-project/tools/jdk-21.0.13.1+2/bin/java \
  -cp "/home/z/my-project/blockforge/build/classes:/home/z/my-project/blockforge/src/main/resources:/home/z/my-project/work/round7b/weapon/classes:/home/z/my-project/blockforge/lib/*" \
  WeaponRuntimeProbe /home/z/my-project/work/round7b/weapon/sidecar_run
```
With a CWD `boxmodels/materials/grid_lamp.json` + `boxmodels/wpn_rim_caster_mk1.json`
present, the CWD files win per key (model name marker + overridden slots prove it).
In the production launch (CWD=`blockforge/`) no sidecar exists -> classpath wins.

### 3. Headless atlas contact sheet (the `--atlas` mechanism)
```sh
cd /home/z/my-project/blockforge && \
/home/z/my-project/tools/jdk-21.0.13.1+2/bin/java \
  -cp "build/classes:src/main/resources:lib/*" \
  bf.debug.BootProbe atlas /home/z/my-project/work/round7b/weapon/atlas_dump.png
```
505 layers, 11141 distinct colors, 0 magenta tiles -> textures load CORRECTLY.

### 4-6. Python traces
```sh
python3 /home/z/my-project/scripts/round7b/weapon_provenance_dump.py   # -> provenance.json
python3 /home/z/my-project/scripts/round7b/weapon_uv_density.py        # -> texture_trace.json, uv_faces.json, texel_density.json
python3 /home/z/my-project/scripts/round7b/weapon_preview_render.py    # -> held_weapon_preview.png (+zoom), block_reference_strip.png
```

## Head notes

- **No weapon-dedicated PNG exists.** The prompt's `arc_conduit_core.png` is a
  *block* texture (`blocks.json` block `arc_conduit_core`, texture field at :5418).
  Weapon rig "textures" are borrowed block-atlas layers chosen by nearest-palette
  color (`hexMaterial` -> `materialBlockKey` -> block layers).
- **Head item icons are procedural**: `cutter_blade` renders as GLYPH `sword`;
  only the *family* item (`kinetic_rim_caster` id 5000) projects the mk1 boxmodel
  into flat colored quads (`ItemIcons.projectModel`). Neither samples a PNG.
- **There are no UVs in `designbridge.boxmodel.v1`**; both render paths synthesize
  constant full-tile UV 0..1 per face (HandRenderer.java:527-528,
  DesignBridge.java:1150-1151). This is the first pipeline boundary where output
  differs from artist expectation.
- Sampler: one shared `GL_TEXTURE_2D_ARRAY` (16x16 layers, MIN
  GL_LINEAR_MIPMAP_LINEAR, MAG GL_NEAREST, WRAP GL_REPEAT, aniso<=8,
  Atlas.java:1673-1690) used by BOTH terrain and the hand/weapon path
  (Renderer.drawDynamicChunkMesh Renderer.java:2219-2253; hand only swaps the VP
  matrix, 68deg/0.06 near, Renderer.java:2020).
- GL run (llvmpipe, diagnostic): the real game boots under Xvfb —
  `work/round7b/weapon/glrun/boot_log.txt` shows
  `GL vendor=Mesa renderer=llvmpipe version=4.5 (Core Profile) Mesa 25.0.7`;
  GLGate screenshots in `work/round7b/weapon/glrun/glgate/`. The default spawn
  hotbar holds no weapon, so no GPU frame shows the gun in hand; the held-weapon
  visual is the labeled software rasterization of the runtime vertex buffer.
- `glrun/saves/` sqlite files are created by that diagnostic run OUTSIDE the
  game tree; nothing under `blockforge/` was written by this audit except an
  mtime/hash change of the derived SQLite cache `saves/strata.db-shm`
  (data files `strata.db` + `strata.db-wal` untouched, mtimes predate the session;
  `-shm` is rebuilt from the WAL by SQLite on every open).
