# ROUND 7B — MinecraftClone Production Asset Provenance & Runtime Audit

**Date:** 2026-12-08 · **Scope:** read-only audit · **Repo:** `/home/z/my-project/blockforge/` (seed of the user's live world: 1337)
**Deliverable of record:** this file. Raw evidence: `work/round7b/{tree,weapon,region}/` (JSON dumps, screenshots, probe logs), tooling in `scripts/round7b/`.

Classification scheme used throughout, per the round instructions: **CONFIRMED**, **CONTRADICTED**, **NOT TESTED**, **BLOCKED BY MISSING FILE**. For every confirmed problem, the *first pipeline boundary* where output differs from expectation is named.

---

## 0. Read-only attestation and integrity note

- **No source edits, no asset replacement, no shader/UV/texture/terrain/importer changes were made.** Verified: `git -C blockforge status --porcelain -- src/main/java src/main/resources` → **0 entries** (tracked tree clean).
- **Round 4 and Round 5C fixes preserved and re-verified in place after the audit:** `DesignBridge.java` — L26 `MODEL_ALIASES`, L423-429 `ROUND 4 FIX 2`, L493 `modelForRender`, L524-526 warn-once, L991-994 `ROUND 4 FIX 1` (3 `ROUND 4 FIX` markers); `Main.java` — 2 `ROUND 5C FIX` hunks (turretTick ~L2163-2209).
- **Integrity event you must know about:** one diagnostic GLGate boot by the (expired) first tree-audit agent ran with the production CWD and **autosaved into the real sandbox save** `blockforge/saves/strata.db` (log evidence: `work/round7b/tree/glgate_run3.log` lines 9-16 boot against the real DB; file mtime 15:40; SHA-256 moved from the Round 6A baseline `a4218c1a…` to `d7106f5a…`). The autosave is gameplay-state (59 edited chunks from a scripted headless boot), not an audit edit. Consequences measured by the audit itself: world seed and structure content unchanged (gen-vs-save cell comparison: **0 block ids changed** in the sampled 5×5-chunk region). All subsequent agents used disposable snapshot copies only. No restore was performed (forbidden this round). A pre-event snapshot does **not** exist on this side — the Round 6A disposable copy was itself autosaved by earlier authorized boot tests. Your playable machine copy (delivered ZIP) is unaffected.
- All in-sandbox renders in this report are **llvmpipe / software GL (Xvfb), diagnostic only**. No interactive GPU testing is claimed anywhere; the sandbox has no display.

---

## 1. The actual production assets

Layer resolution facts (empirically verified by probes in all three domains): the production launcher (`play-linux-mac.sh`) runs with **CWD = `blockforge/`**, which contains **no sidecar** `textures/`, `boxmodels/`, `structures/` or `blocks.json` — so **the classpath (`src/main/resources/…`) wins for every audited key**, and no key exists in both layers. The Round 4 FIX2 sidecar-over-classpath merge was separately proven working with a synthetic sidecar (per-key override confirmed; weapon rig replaced by marker model in the sidecar run).

Provenance baseline used for classification: the most recent DesignBridge export batches on record — `upload/83-assets_head_png_20261205-125951.zip` (PNGs), `upload/108-`/`247-assets_head_json_20261205-131158.zip` (JSON), cross-checked via SHA-256 against `audit_assets/` classification data. "Legacy" = pre-DesignBridge pipeline content authored into `blocks.json`/`WorldGen`.

### 1.1 Tree / flora assets currently loaded

Two distinct production paths produce "trees":

**A. Block-built trees (what the user sees at spawn).** Stamped by worldgen region flora (`bf/world/gen/RegionFlora.java:590-679`) from structure assets:

| Asset ID | Version | Runtime path (layer) | Size | SHA-256 (16) | Loader | Format consumed | Provenance |
|---|---|---|---|---|---|---|---|
| `tree_sluice_cedar_l` (+ `_m/_xl`, 6 more families ×m/l/xl = 24 total) | v2/v3 | `src/main/resources/structures/tree_sluice_cedar_l.json` — **classpath** | 23,191 B (l) | `e0c0bdbf68ea…` | `StructureLoader.loadAll` L100-164 / `parse` L166-211; stamped by `RegionFlora.java:590-679→474-487→545-647` | `strata.structure.v1` block placements (log 168 / canopy 169 / vine 170 via matBlocks) | recent DesignBridge export — **byte-identical to zip247** |
| Blocks 168 (cedar log), 169 (canopy), 170 (bramble vine), 214 (buttress root) | — | `src/main/resources/blocks.json` — classpath | — | — | `WorldGen.java:614-639/719-746/703-717/996-1009` | voxel block placement | **legacy** WorldGen strata flora; **id 214 root is dead in current code** |
| 13 tree textures (cedar log/canopy/top, bramble, kelp, moss…) | v1 | `src/main/resources/textures/*.png` — classpath | 121-218 B each | all match zip83 | `Atlas.loadPngTile` L151-163 → `Atlas.bake` | PNG 16×16 RGBA8 atlas layers | recent export — **all 13 SHA-identical to zip83** |

**B. Flora-prop boxmodels (block id 241 `flora_prop`, 6-bit shape variant).** Variant table at `DesignBridge.java:101-146` — 44 keys: 6 saplings `_s` + 28 ground-flora/calciform/litho variants (+_2/_3 growth stages). Per-asset facts (full 116-row table: `work/round7b/tree/provenance.json`, `summary.json`):

| Asset ID (representative) | Version | Runtime path (layer) | Size | SHA-256 (16) | Loader | Format consumed | Provenance |
|---|---|---|---|---|---|---|---|
| `tree_sluice_cedar_s` (variant 0; stamped 21× near saved spawn) | v1 | `src/main/resources/boxmodels/tree_sluice_cedar_s.json` — classpath | 2,284 B | `18738318ee36eb3d` | `DesignBridge.loadAll` L253-394 (manifest loop L382-394) → `parseV1` L595-690 → render via `Renderer.java:2733-2749→977-1015` | flora boxmodel JSON (`designbridge.boxmodel.v1`) | recent export — semantically identical to zip247 |
| 33 further resolved flora boxmodels | v1 | classpath `boxmodels/*.json` | 1.8-4.5 KB each | (per key, in provenance.json) | same | flora boxmodel JSON | recent export — 24 byte-identical + 10 semantic matches |
| 10 flora `_2/_3` stage models — `litho_slag_dendrite_spire_2/3`, `litho_siphon_glass_chimney_2/3`, `anomaly_prism_lattice_arbor_2/3`, `litho_resonant_tuning_spire_2/3`, `flora_conduit_mycelium_column_2/3` | v1 | **MISSING in both layers** | — | — | table `DesignBridge.java:101-146` → miss → warn-once L519-529 → 0 verts | (would be) boxmodel JSON | **MISSING ASSET** — table entry without JSON |

**Test-fixture contamination check:** none — no audited runtime tree asset resolves to a test directory. The disposable test world (`work/round6a/test_run/`) carries only a *copy* of the same save, never consulted by the production launch.

### 1.2 Selected weapon and all host/module assets

Selected: **CUTTER BLADE (`cutter_blade`)**, family `kinetic_rim_caster` — first canon-1.0 head (`WeaponLoadout.java:46`), clearest host+module structure: 3 versioned sockets HEAD/CAPACITOR/RELIC (`WeaponLoadout.java:19-23`); test-canonical loadout = cutter_blade + `strata_core` + `wardens_lamp` (`HeadlessTest.java:13035-13040`). Candidates were enumerated first (10 families; arc_pike, breaker_maul, +7 mk4-gated — see `work/round7b/weapon/provenance.json`).

| Asset | ID / version source | Runtime path (layer) | Size | SHA-256 (16) | Loader | Format | Provenance |
|---|---|---|---|---|---|---|---|
| Host family def | `kinetic_rim_caster`, `strata.weapons.v1`, release "1.0" (weapons.json L2,37) | classpath `weapons.json` | 9,141 B | `485254a9…` | `WeaponMk.ensureLoaded` (WeaponMk.java:27); `ItemRegistry.registerStrataWeapons` (ItemRegistry.java:94-118, family item id 5000) | JSON catalog | current |
| Weapon item (head) | `cutter_blade` (items.json L216-228) → **runtime id 1112** | classpath `items.json` | 7,967 B | `85bd674d…` | `ItemRegistry.load` L42-51 / `parse` L120-188 | JSON item def | current |
| Held rig mk1 | `wpn_rim_caster_mk1` **v1** (zip247 MANIFEST:127) | classpath `boxmodels/wpn_rim_caster_mk1.json` | 4,948 B | `b51d82c3…` | `_manifest.txt` loop `DesignBridge.java:382-400` → `parseV1` :595-690 → `modelForRender` :503-517 ← `HandRenderer.headRigFor` (HandRenderer.java:420-443) | boxmodel v1 | recent export; shipped copy is a **minified re-export — same 26 bones/33 cubes, identical color histogram** |
| Held rigs mk2/mk3 | `wpn_rim_caster_mk2_gyro` / `mk3_arch` v1 | classpath boxmodels/ | 2,466 / 2,548 B | `4dec5bc8…` / `f83a8b40…` | same; `WeaponLoadout.headModelFor` :70-95 | boxmodel v1 | recent export |
| CAPACITOR module | `strata_core` → id 1102 | classpath `items.json` | — | — | `ItemRegistry.parse` :156-162 | JSON (no PNG) | current |
| RELIC module | `wardens_lamp` (items.json L294-301) → id 1118 | classpath `items.json` | — | — | `ItemRegistry.parse` :164 | JSON (no PNG) | current |
| Rig textures (borrowed block tiles) | soot_basalt_masonry **v2**, buttress_cedar_log_top/side **v1**, cast_iron_plate **v1**, poured_concrete_rebar **v2** | classpath `textures/*.png` — **byte-identical to zip83** | 121-212 B | e.g. `57f21fe6…` | `Atlas.loadPngTile` L151-163 → bake case :1107-1126 | PNG 16×16 RGBA8 | recent export (batch 83) |
| Rig layers 155/156/157 | relay_pylon top/bottom/side (blocks.json id 119) | **procedural paint — no PNG exists** | — | — | `Atlas.paint` cases ~Atlas.java:1050-1101 | procedural 16×16 | legacy procedural |

**There is no weapon-dedicated PNG anywhere on disk** — CONFIRMED as a design fact (§2.2). `arc_conduit_core.png` was checked and is BLOCK art (`blocks.json:5407, :5418`), not a weapon texture.

### 1.3 Region-specific blocks/surfaces that are supposed to differ

Region system: **5 concentric strata rings**, seed-independent (`worldgen/strata_layout.json`; `StrataLayout.ringStratum` L180-195, `stratumAt` L239-243, `trenchMask` L401-432) + 14 named sectors (`worldgen/sectors.json`). Surface assignment: `WorldGen.applyStratumSurface` L553-612 — **S1→233/164, S2→236/173, S3→209/24, S4→210/211, S5→213/24**. Flora sector overrides (`worldgen/region_flora.json`) carry **density only — no per-sector surface palettes**.

The user's save (sampled read-only, seed 1337, 134 chunks, x/z ∈ [-136,152]): **every chunk is Stratum 1** across its five sectors (S1_VALLEY_DAM 35, S1_STAIR_WEST 33, S1_SPILLWAY_SOUTH 26, S1_RELAY_NORTH 22, S1_TERRACE_EAST 18).

| Stratum | Role | Block | Stem/paint | Texture (classpath, SHA-256 16) | Atlas layer | Provenance |
|---|---|---|---|---|---|---|
| S1 Overgrown Shelf | surface / under | 233 moss_concrete_deck / 164 mossed_concrete | shelf_moss_turf_3a4d / mossed_concrete | 140 B `0a0afba07182…` / 218 B `6ca7784729a7…` | 297 / 220 | DesignBridge export exact (`_v2` / `_v4`) |
| S2 Ashen Foundry | surface / under | 236 quarry_basalt_bench / 173 slag_crust | procedural `layers` paint / slag_crust | — / 271 B `fc157dc042d7…` | 300 / 231 | procedural / export exact (`_v3`) |
| S3 Abyssal Trench | surface / under | 209 abyssal_seabed_rock / 24 deepslate | **abyssal_chitin** / striated procedural | 134 B `c475dc7a6418…` / — | 273 / 30 | export exact (`_v1`) — see §2.3 |
| S4 Fractured Spire | surface / under | 210 spire_ceramic_slab / 211 spire_ceramic_trim | **spire_ceramic** / speckle procedural | 185 B `99d886f895fc…` / — | 274 / 275 | export exact (`_v1`) — see §2.3 |
| S5 Rift Strata | surface / under | 213 rift_shear_rock / 24 deepslate | speckle procedural / striated procedural | — / — | 277 / 30 | procedural |

---

## 2. Actual runtime results

### 2.1 Tree — the "fragmented / structurally incorrect" complaint

**CONFIRMED** — and the defect is measurable at *two* upstream boundaries, before any rendering happens.

Runtime geometry of the representative boxmodel prop (`tree_sluice_cedar_s`, dump: `work/round7b/tree/json_vs_runtime.json`): **the boxmodel path is lossless and NOT the source of fragmentation** — 7 bones / 20 cubes preserved exactly (max coordinate error 0.0, max pivot error 0.0), 1 touch-connected component, worst bone-attach gap 1.0 voxel = 6.25 cm hairline (`rebar_loop_left`↔`root`, below any disconnect threshold), appendModel dry-run 109/120 faces (11 interior seams culled by design), `modelFloatNeed` 9,360 floats = cuboids×36×13 (`Renderer.java:3115-3122`), consistent. Cosmetic only: flora props receive a deterministic per-position yaw (0/90/180/270) from `kitYaw` (`Renderer.java:3124-3149`, fed at :2715, record built :627-628).

**The fragmentation lives in the block-built tree path, in the user's actual save region** (fresh 5×5-chunk regeneration with production WorldGen, seed 1337 — `work/round7b/tree/tree_worldgen_check.json`, `blocktree_connectivity.json`, `save_vs_gen.json`):

- Each of the two spawn trees (`tree_sluice_cedar_l` stamps) = 75 logs + 181 canopy correctly connected, **plus 8 logs detached into 5+3-block "leg" islands and 23/19 floating logs with air directly below**.
- Save-wide: **56 tree-system components** (1,642 logs, 2,380 canopy, **0 roots**); **36/56 components have air under their bottom log layer**; **378/1,642 log positions (23%) float**; 6 genuine canopy-only floating slabs (69 voxels); 71 vine-only legacy blobs (41,309 voxels of v5.8-era groundcover the current code no longer generates — `BRAMBLE_VINE` 170 in the save but written only inside cedar structures by current gen).
- Stump column `(-3, y65..72, -3)` reproduces from generation exactly: air / air / log / log / air×4 — a detached floating segment with a visible gap under it.
- Save/load corrupts trees? **CONTRADICTED** — gen-vs-save cell comparison: 544 identical cells, **0 block ids changed**, 26 gen-only (one canopy-top slice), 6,500 save-only (all legacy vine).

First pipeline boundaries, in order:

1. **The region-flora asset itself** — `structures/tree_sluice_cedar_l.json` is *authored* as 3 disconnected tree components `[256, 5, 3]` (buttress legs at x9..11/z5/y0..2 and x5/z1..2/y0..1, concrete pads included in `[286,11,4]`); `tree_sluice_cedar_xl.json` has 6 components `[690,6,2,2,1,1]`. Runtime stamps 1:1 — nothing is lost in loading.
2. **Worldgen placement floats the base on slopes** — `RegionFlora.java:639-657` anchors the structure at the **footprint-MAX surface column +1** (slope gate only rejects >12 at :651-653), while `StructureLoader.java:549-557` ("v5.9.1 TERRAIN LAW INVERSION") removed the smooth-stone foundation pillars under trees and `:581-607` skips footing entirely in `floraMode` → downhill base cells hover. The same structure stamped twice on different slopes yields 23 vs 19 floaters — pure slope effect.
3. **Roots can never generate** — `WorldGen.rootDown` L703-717 returns at the first solid block and `setGen` L996-1009 only writes into air/leaves; **block 214 (`BUTTRESS_CEDAR_ROOT`) count = 0** everywhere. Missing-model fallbacks: the 10 missing flora `_2/_3` boxmodels each fire the DesignBridge warn-once exactly once (L519-529) in probe loads, but **reachability is LOW** — no flora_prop block carries those variants in the save and no flora warn-once appears in real-game logs (the 13 observed `mach_*` placeholder fallbacks are machine-domain, not tree).

Verdicts: block-tree fragmentation **CONFIRMED** (boundaries: authored asset → worldgen placement); root generation **CONFIRMED dead**; save/load corruption **CONTRADICTED**; boxmodel-flora fragmentation **CONTRADICTED** (conversion lossless); 10 missing stage models **CONFIRMED missing, low impact**.

### 2.2 Weapon — the "incorrect scale or texel density" complaint

**CONFIRMED**, with the exact boundary isolated. Facts (dumps: `work/round7b/weapon/{texture_trace,uv_faces,texel_density}.json`; one-shot rerun `scripts/round7b/weapon_run_probe.sh`, exit 0):

- **PNG:** every weapon-bound texture is **16×16 RGBA8** (PIL + `file` decoded; e.g. soot_basalt_masonry.png 212 B `57f21fe6…`). 0 of 85 texture PNGs are non-16×16. The 16×16→16×16 resample branch (`Atlas.loadPngTile` L168-174, Graphics2D NEAREST) is **dormant** for this content.
- **Binding chain:** `WeaponLoadout.headModelFor` (:70-95) → `HandRenderer.headRigFor` (:420-443) → `DesignBridge.modelForRender` (:503-517) → per-cuboid `color` → nearest-RGB `hexMaterial` of `HEX_PALETTE` (DesignBridge.java:210-251) → `materialBlockKey` → BlockRegistry def layers → `Atlas.bake` (:1169-1198). `resolveMaterials` (:859-889): `wpn_*` has **no materials manifest** → block-anchor path. Result: 7 hex colors → atlas layers 155/156/157 (procedural relay_pylon), 166, 224/225/226, 250, 295 (+ icon layers 349/339/355/468).
- **UV:** the `designbridge.boxmodel.v1` format **has no UV fields** (parser reads only origin/size/color — :545-561/:616-632). Runtime capture of the real `HandRenderer` vertex buffer (1,188 verts): **u,v ∈ {0,1} on every face of all 33 cuboids** — each face samples the *entire* 16×16 tile; **no atlas repacking**; `(u,v,layer)` samples `GL_TEXTURE_2D_ARRAY` directly (`chunk.frag:172-177`).
- **Texel density:** engine block convention = **16 texels per metre** (blocks.json:3 `tileSize:16`, atlas layers 16×16, face UV 0..1). The weapon at hand scale 0.028 (`HandRenderer.java:616`) renders at **914-26,230 texels/m** — **52× to 1,639× the block convention**, with texel-size discontinuities **>30× between neighbouring cuboids** and aspect stretch up to **7.41:1** (e.g. a 10×1.8-texel flywheel rim bar).
- **Sampler:** one shared sampler for terrain and weapons (`Atlas.applyMipmapSampling` Atlas.java:1673-1690): MIN `GL_LINEAR_MIPMAP_LINEAR` (9986), MAG `GL_NEAREST` (9728), WRAP S/T `GL_REPEAT` (10497), aniso ≤8×. The weapon path differs from blocks only in camera VP (68° FOV, near 0.06 — Renderer.java:2020-2021, selected :2247).
- **Verdict:** the wrong-scale defect is **rooted in runtime UV synthesis at `HandRenderer.java:527-528`** (twin constant in `DesignBridge.java:1150-1151` for machine/kit props) — that is the **first pipeline boundary** where output differs from expectation. Explicitly **not** atlas packing (no repack exists), **not** resize (dormant — **CONTRADICTED** as the cause; latent risk for future hi-res art), **not** the sampler (**CONTRADICTED** — shared and sane). Combined with §1.2: the deeper design gap is that **no weapon-dedicated texture exists** (rig borrows 5 block PNGs + 3 procedural layers through a nearest-palette LUT; icons are procedural quads — `ItemIcons.java:23-44,204-238,351-408`, `Hud.java:488-497`).
- **NOT TESTED:** a GPU-rendered frame with the weapon *equipped* — GLGate exposes no weapon-equip phase and the spawn hotbar holds no weapon; equipping requires interactive play or source edits (forbidden). Compensated: the exact runtime vertex stream was software-rasterized (`work/round7b/weapon/held_weapon_preview*.png` + `block_reference_strip.png`, labeled diagnostic).

### 2.3 Regional textures — the "identical when they should differ" complaint

Split verdict (dumps: `work/round7b/region/{provenance,identity_matrix,atlas_cells}.json`; 19 pairs with amplified diff images):

- **Where the user's save actually is (all 5 S1 sectors) — identity is BY DESIGN, not a bug (CONFIRMED as shipped intent).** All S1 sectors share one surface chain: stratum 1 → block 233 → stem `shelf_moss_turf_3a4d` → atlas cell 297. Worldgen defines **no per-sector surface palette** (`region_flora.json` sectorOverrides = density only). So "regions look identical" in the explored area matches the shipped data — the user has not yet walked into a different stratum in this save (S2 begins at r≈900; the save extent is r≤152).
- **Cross-strata surfaces genuinely differ — CONTRADICTED as a texture-assignment bug.** S1 vs S2 vs S4 cells: pixel mean-abs-diff 29.0-136.7/255 with 26-100% pixels differing; in-game fixed-camera frames (llvmpipe, three strata) differ too (mad 32.4-34.85). Sameness elsewhere is perceptual only (look-alike probes: shelf_moss vs lush_moss mad 33.5, vs cloud_moss 47.9; dressed_masonry vs hex_bench 16.7; spire_ceramic vs spire_ceramic_tile 15.0 — different files, similar palette).
- **S3 surface — CONFIRMED genuine identical assignment.** `abyssal_seabed_rock` (block 209) ships with the **`abyssal_chitin`** texture — pixel-identical (mad 0, same cell SHA `732b8f12…`) to ore block 184 `voidsteel_nodule_ore` and to the mob-material tile (cells 273/246/486). No dedicated seabed-rock texture exists on disk. **First pipeline boundary: the block→stem mapping in `blocks.json` (id 209 `textures.all.texture="abyssal_chitin"`)** — worldgen block choice, stem→PNG resolution, atlas packing and the sidecar are all correct downstream.
- **S4 surface — CONFIRMED (low severity).** `spire_ceramic_slab` (210) reuses `spire_ceramic.png` (bound to block 125) while a distinct `spire_ceramic_tile.png` exists on disk (bound to block 186, mad 15.0 to the slab's tile). Boundary: same stage — `blocks.json` id 210 stem choice.
- **NOT TESTED:** S3 in-game frame (trench surface lies below the Y=62 water plane; needs the drain mechanic) and S5 in-game frame (postRelease-gated, `region_flora.json` L108-123, no runtime chunks) — both verified at file + atlas-cell level only.

---

## 3. Reproducible diagnostics (all machine-readable)

One-shot reruns (each prints where it writes; all exit 0 at audit time):

| Domain | Script(s) | Captures |
|---|---|---|
| Tree | `scripts/round7b/tree_provenance_dump.py`, `tree_save_scan.py`, `tree_geometry_source.py`, `tree_geometry_compare.py`, `tree_blocktree_connectivity.py`, `tree_save_vs_gen.py`, `tree_summary_build.py`; java probes `TreeGeometryProbe`, `TreeWorldgenProbe` (sources + classes under `work/round7b/tree/`; exact commands in `scripts/round7b/tree_README.md`) | provenance + hashes + layer winner; save census; source-JSON parse; runtime parse **before draw submission** (vertex counts, transforms, warn-once capture); attachment gaps; 5×5-chunk worldgen census; gen-vs-save cell diff; summary |
| Weapon | `weapon_provenance_dump.py`, `weapon_uv_density.py`, `weapon_preview_render.py`, `WeaponRuntimeProbe.java`, `weapon_run_probe.sh` (one-shot) | provenance; runtime vertex buffer **before draw submission** (1,188 verts with u,v,layer); per-face UV + texel density (33 rows); atlas dump + 13 cropped cells; software rasterization of the runtime stream |
| Region | `region_provenance_dump.py`, `region_identity_check.py`, `region_ab_shots.sh`; probes `RegionAtlasProbe.java`, `RegionGroundProbe.java` (exact commands in `scripts/round7b/region_README.md`) | region→block→stem→PNG→hash→atlas cell; pairwise identity matrix + diff images; fixed-camera A/B/C strata screenshots with HUD-XYZ verification |
| §4 (ready) | `scripts/round7b/verify_r7a_fixture.sh` | hash-manifest verification + disposable-classpath load of the supplied fixture bytes, fixture-vs-runtime deltas (see §4) |

Importer-vs-render separation: every domain records the loader/parse output (JSON dumps) **separately** from rendered images (Xvfb/llvmpipe screenshots + the weapon vertex-stream rasterization), so the stage introducing each defect is identifiable — and in all three confirmed cases the defect is already present **before** rendering (authored asset / worldgen stamping / UV synthesis), not in GL.

Screenshots (all labeled llvmpipe, diagnostic only): `work/round7b/tree/tree_spawn_screenshot_llvmpipe_v2.png`, `work/round7b/weapon/{atlas_dump.png, atlas_cell_*.png, held_weapon_preview*.png, glrun/glgate/*.png}`, `work/round7b/region/{shot_s1_…, shot_s2_…, shot_s4_…, diff_*.png}` (49 atlas cells + 19 pair diffs also saved).

---

## 4. Comparison with DesignBridge exports — **BLOCKED BY MISSING FILE**

**No Round 7A fixture package has been supplied** (checked `upload/`; latest DesignBridge-related inputs remain the 2026-12-05 head-export batches). Per instructions nothing was substituted. What WAS possible, and was done: every audited runtime file was SHA-256-cross-checked against those December export heads (`83-`/`108-`/`247-assets_head_*.zip`, `audit_assets/`) — result: **PNG textures byte-identical (batch 83); boxmodels byte- or semantically-identical (batch 247; the shipped weapon rig is a minified re-export with identical bones/cubes/color histogram); structures byte-identical**. That establishes the current assets *are* the latest export lineage, not stale or test copies.

When the Round 7A package arrives, run exactly:

```bash
bash /home/z/my-project/scripts/round7b/verify_r7a_fixture.sh <fixture.zip>
```

It verifies member hashes against the fixture manifest (reject on mismatch), loads **only the supplied bytes** in a disposable classpath layer (fixture wins per key, Round 4 FIX2 semantics; CWD = fixture dir; nothing is copied into `blockforge/`), and writes fixture-vs-runtime deltas for geometry/materials/UV/PNG dimensions into `work/round7b/fixture/<ts>/verify_report.json`, comparable against the §2-§3 dumps.

## 5. Findings summary (classification per finding)

| # | Finding | Classification | First pipeline boundary |
|---|---|---|---|
| 1 | Block-built trees fragmented/structurally incorrect (23% of logs floating, 36/56 components air-based, authored leg islands) | **CONFIRMED** | Authored structure asset (`structures/tree_sluice_cedar_l.json` = 3 components) → then worldgen placement (`RegionFlora.java:639-657` footprint-MAX anchor; `StructureLoader.java:549-557,581-607` floraMode footing removed) floats bases on slopes |
| 2 | Buttress roots (block 214) never generate | **CONFIRMED** | `WorldGen.rootDown` L703-717 + `setGen` L996-1009 (air/leaves-only writes) |
| 3 | Weapon texel scale/density wrong (52×-1,639× block convention, full-tile UV per face, ≤7.41:1 stretch) | **CONFIRMED** | Runtime UV synthesis — `HandRenderer.java:527-528` (twin `DesignBridge.java:1150-1151`); root design gap: no weapon-dedicated texture (nearest-palette LUT borrows block tiles) |
| 4 | Region textures "identical" in the area the user explored (S1) | **CONFIRMED as shipped intent** — identity by design, no per-sector surface palettes exist | Data design (`region_flora.json` density-only overrides), not a texture pipeline defect |
| 5 | S3 seabed surface shares one texture with ore 184 and mob material | **CONFIRMED** | `blocks.json` id 209 stem mapping (`abyssal_chitin`) |
| 6 | S4 spire surface reuses block-125 texture though a distinct tile PNG exists | **CONFIRMED** (low severity) | `blocks.json` id 210 stem choice |
| 7 | Cross-strata surfaces all identical | **CONTRADICTED** (genuinely different files/cells/pixels) | — |
| 8 | Save/load corrupts trees | **CONTRADICTED** (0 changed block ids gen-vs-save) | — |
| 9 | Boxmodel flora conversion fragments geometry | **CONTRADICTED** (lossless: err 0.0, worst gap 1.0 vox) | — |
| 10 | 10 flora `_2/_3` stage boxmodels missing | **CONFIRMED missing, low impact** (warn-once, unreachable in current plans) | Asset layer (classpath `boxmodels/`) |
| 11 | Texture resize degradation / weapon-specific sampler | **CONTRADICTED** (resize dormant; sampler shared and sane) | — |
| 12 | GPU frame with weapon equipped in hand; S3/S5 in-game frames; interactive-visual confirmation | **NOT TESTED** (no display; GLGate has no weapon-equip phase; equipping needs interactive play or forbidden edits; S3 below water plane; S5 postRelease-gated) | — |
| 13 | Round 7A fixture comparison | **BLOCKED BY MISSING FILE** (protocol ready: §4 script) | — |

**No source edits, asset replacements, shader modifications, texture-filtering changes or production deployment were performed.** Round 4 alias/material fixes and the Round 5C turret fix are preserved and re-verified (§0).
