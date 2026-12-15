# ROUND 8 — IMPLEMENTATION REPORT: STRATA Confirmed Visual Fixes

**Date:** 2026-12-09 · **Repo:** `/home/z/my-project/blockforge` (branch `main`)
**Commits (this round):** `d6c1123` baseline → `c919108` COMMIT 1 → `1e75c13` COMMIT 2 → `42834c8` COMMIT 3
**Baseline:** ROUND7B_MINECRAFTCLONE_ASSET_AUDIT.md (measured defects and first failing boundaries)

---

## 0. Safety and preservation (verified at start, re-verified at end)

| Requirement | Status |
|---|---|
| Repository root / branch / HEAD verified before editing | root `/home/z/my-project`, branch `main`, HEAD `9eece3e` at start; working tree fully re-audited |
| External backup incl. engine resources and saves | `work/backup_round8/blockforge_pre_round8.zip` (src/main java+resources + saves, created before any edit); pre-existing `work/backup_round4/` (engine+saves) and `work/backup_round5c/` also intact |
| Round 4 FIX1/FIX2 preserved | verified: `DesignBridge.java` 3 `ROUND 4 FIX` markers (L26 MODEL_ALIASES, FIX2 sidecar merge, FIX1 appendModel path); Fix1Battery 20/0, Fix2Battery 13/0 on final HEAD |
| Round 5C preserved | verified: `Main.java` 2 `ROUND 5C FIX` markers; TurretCrashBattery **20/0** on final HEAD |
| 13-float / 52-byte vertex format preserved | COMMIT 1 changes UV *values* only; `Renderer.modelFloatNeed` still `cuboids × 36 × 13` (Renderer.java:3121); no layout change anywhere |
| No shader / lighting / filtering / anisotropy / camera / culling / render-scale edits | `git diff d6c1123..HEAD` touches zero files outside the 3 commits' listed paths; `shaders/` and `Renderer.java` sampler code untouched |
| No tests wrote into the user's original save | every probe/gate/screenshot ran from scratch CWDs or disposable copies; `saves/strata.db` + `-wal` hash-verified UNCHANGED before and after all work (`work/round8/save_hash_before_anything.txt`) |
| No destructive cleanup / reset / restore | none used; the only `git checkout` operations were the controlled per-commit before/after build flips for evidence capture, always restored immediately and hash-verified |
| Three separate, reversible commits | yes — one per defect family, each with independent regression evidence; rollback = `git revert <sha>` (baseline `d6c1123` exists precisely so each revert is clean) |

**Sandbox incident handled this round (disclosure):** the 2026-12-09 sandbox recycle deleted 171 resource files from `blockforge/src/main/resources/` (incl. `recipes.json`, many boxmodels, shaders, worldgen JSONs) and the bundled JDK + `lib/` jars. All were restored byte-exact from the hash-verified `STRATA_R6A_PLAYABLE_LATEST.zip` (0 content differences, 0 extras; `work/round8` holds the missing list) and the identical JDK 21.0.13.1+2 (Adoptium, sha256-verified). HeadlessTest initially crashed on the damaged tree (recipes.json missing) — after restoration it passed 1397/0 on the same pre-fix source, proving the crash was recycle damage, not the fix.

---

## COMMIT 1 — Correct weapon UV projection (`c919108`)

**Root cause (first boundary: runtime UV synthesis):** the held-weapon path (`HandRenderer.emitCuboidForward` / `emitCuboidUpright`) and the machine/kit mesher (`DesignBridge.appendFace`) assigned the FULL texture tile (uv 0..1) to every cuboid face regardless of size — measured 52×–1,639× the 16-texels/m block convention, with >30× pattern-scale jumps and up to 7.41:1 aspect stretch on the cutter_blade rig (1,188 verts / 33 cuboids).

**Correction:** one shared implementation, `DesignBridge.planarFaceUVs` — a faithful Java port of the DesignBridge Studio reference `ui/js/07-slot-textures.js` `generatePlanarUVsInto` (~L188-207; the verbatim JS is frozen at `scripts/round8/js_reference_uv.js`). Dominant axis from |normal| (X→(z,y), Y→(x,z), Z→(x,y)); `uv = voxel / tileVoxels` with `tileVoxels = 16`; computed from STATIC pivot-relative model-space corners (no pose/yaw/hand transforms → animated rigs keep stable UVs); both call sites use the one implementation so the paths cannot diverge. Sampler/wrap (GL_REPEAT), PNGs, atlas, mipmaps untouched.

**Exact changed files:** `blockforge/src/main/java/bf/gfx/DesignBridge.java`, `blockforge/src/main/java/bf/gfx/HandRenderer.java` + 10 new test tools under `scripts/round8/`.

**Before/after hashes (changed files):**
- `DesignBridge.java`: `d1d27793…` → `7b71a6c7…`
- `HandRenderer.java`: `160b9d46…` → `32fb325a…`

**Tests added:** `UVProjectionCheck.java` (synthetic faces), `compare_java_js.py` + `js_reference_uv.js` (numeric vs the verbatim JS), `uv_face_report.py` (real rig per-face report), `capture_weapon.sh` + `weapon_pattern_visual.py` (runtime capture + before/after diagnostic images), `weapon_uv_density.py`/`weapon_preview_render.py` (parameterized round7b analyzers).

**Tests executed (all exit 0 unless noted):**
| Test | Result |
|---|---|
| UVProjectionCheck (16×16, 8×8, 1×1, thin 10×1.8 voxel faces, ±n orientations, axis selection) | **43 checks / 0 failures** |
| Java vs VERBATIM JS reference (node), same triangles in voxel units | **24 uv pairs, maxAbsDiff 0.0 → PASS** |
| Real `wpn_rim_caster_mk1`, 198 faces (runtime `HandRenderer.renderHand` capture) | per-face machine-scale density **23.27–731.43 → 16.0–16.0 texels/m (uniform, block convention)** → PASS |
| Held-weapon path before/after diagnostic images | u-cells per face **constant 16.0 (any face size) → 0.35–11.0 (proportional to width)** → PASS; images: `work/round8/commit1/after/uv_pattern_*`, `uv_field_*` (software rasterization of the real runtime vertex buffer; the real atlas tiles are too low-contrast to photograph the defect — labeled diagnostic) |
| HeadlessTest on the fixed build | 1397/0 |
| Fix1Battery / Fix2Battery | 20/0 / 13/0 |

**Numerical measurements:** before: unique UV pairs in the 1,188-vert buffer = **4** ({0,1}²); density at machine scale 23.27–731.43 texels/m. After: unique UV pairs in the hundreds, range [-0.1125, 1.25]; density **exactly 16.0** on both in-plane axes of all 198 faces. Vertex format unchanged (13 floats; vert count unchanged 1,188).

**Known non-goals (asset-production task, not claimed done):** weapon-dedicated PNGs and MAP TEXTURES slot bindings.

---

## COMMIT 2 — Fix block-built tree geometry, roots and terrain placement (`1e75c13`)

**Root causes (first boundaries: the assets themselves, then placement):**
- (A) **Assets** — 7 of 17 deployed tree structures shipped 6-neighborhood-detached islands (measured: cedar_l two leg groups 11+4 cells; mangrove_l a 30-cell hull root pillar; banyan_l a 9-cell basalt pad; four single-cell islands).
- (B) **Placement** — `RegionFlora` anchored every tree at the FOOTPRINT-MAX column (`RegionFlora.java:639-657`), floating all downhill contacts: 23% of cedar logs floated, 36/56 tree systems air-based (ROUND7B, user's save region).
- (C) **Roots** — `WorldGen.stampButtressCedar` corner roots targeted the solid surface block and underground (`var7-1`/`var7-2`), so never-overwrite-solid + stop-at-first-solid produced ~zero BUTTRESS_CEDAR_ROOT (214) at grade (17 blocks total across a 13×13-chunk legacy area, all on slope edges; zero on flat ground).

**Corrections:**
- (A) `scripts/round8/tree_repair.py`: game-side resource revision (the DesignBridge source DSL is ABSENT — only exported JSONs exist, byte-identical in `audit_assets/zip247`; the DesignBridge source is NOT claimed updated). Minimal bridge cells (16 total across the 7 files) along the nearest-pair path, each using the island's own source-cell material; no cells moved or deleted; materials/texture ids/size/seed preserved; branch/canopy openings untouched.
- (B) `RegionFlora` now anchors at the structure's OWN TRUNK COLUMN terrain (cell-densest column, resolved at parse: `Landmark.trunkColumn()`); `StructureLoader.stampIntersection(floraMode=true)` gained the root/contact-aware footing: for each column with a cell in the structure's bottom band (global minY..+3 — the designated contact layer), the structure's OWN bottom-cell material extends down through empty cells to the first solid block. 1/8-block partial-height surfaces count as solid; solids never overwritten; depth ≤ 12 (the existing slope gate); terrain never modified; NO generic smooth-stone pillars; the whole tree is neither stretched nor moved to satisfy the highest column.
- (C) `WorldGen` corner roots now start at trunk grade (first air cell) and grow down each corner column through empty cells to solid terrain — visible nubs on flat ground, slope-clasping columns on hills; `rootDown`/`setGen` semantics (never overwrite solids, deterministic, depth-capped) kept.

**Exact changed files:** `bf/world/gen/StructureLoader.java`, `bf/world/gen/RegionFlora.java`, `bf/world/WorldGen.java`, 7 structure JSONs (`tree_sluice_cedar_l/m`, `tree_abyssal_mangrove_l/m`, `tree_cinder_banyan_l/m`, `tree_spire_cypress_m`) + 5 test tools (`Round8TreeScenarios.java`, `TreeSpotFinder.java`, `tree_components.py`, `tree_repair.py`, `tree_ab_shot.sh`).

**Before/after hashes:** `work/round8/commit2/changed_files_after.sha256` (10 files; pre-fix values recorded in the commit-1 baseline `git show d6c1123:...`). Asset example `tree_sluice_cedar_l.json`: 23,191 B `e0c0bdbf…` (pre) → repaired (bridged, +6 cells); per-file diffs in `git show 1e75c13`.

**Tests executed (fixed seeds, disposable in-memory worlds, no save writes):** `Round8TreeScenarios` — 7 scenarios, run identically on the pre-fix and fixed builds:

| Metric | BEFORE | AFTER |
|---|---|---|
| Synthetic flat / 1-8 step / 5-8 surface: components | 3 | **1** |
| — detached log cells | 8 | **0** |
| — floating base-contact columns (err) | 10 (1) | **0 (0)** — partial-height (1/8, 5/8) surfaces correctly solid |
| Synthetic slope (6 blocks across footprint): floaters (err) | 15 (3) | **0 (0)** |
| Two trees at different elevations: floaters | 10 / 7 | **0 / 0** |
| Cells outside the tree footprint | 0 | **0** (both) |
| Natural seed 1337 (production path, spawn area): tree components | 6 (largest 256 — matches ROUND7B) | **2** (each fully connected: main 286 + islands + bridges = 304) |
| — floating log cells | 47 | **21** (the remainder are architectural branch undersides — attached above; ROUND7B's placement floaters eliminated) |
| — root 214 count (structure path uses its own materials; near spawn the legacy path is suppressed by region flora) | 0 | 0 |
| Legacy-214 scenario (regionFlora=null, 13×13 chunks): 214 blocks | 17 (slope-edge cells only, none at grade) | **403** (30 cedars × corner roots at grade) |
| Same-seed reload determinism | — | identical tree-layout fingerprints across two independent JVM runs (`dbd4fa3a…` both) |

**Before/after captures:** fixed-camera screenshots from identical world coordinates (308.5, 66, 66.5, facing north at the 182-log cedar at (309,55)) in freshly generated chunks (outside the saved extent, so each build's own worldgen made the tree): `work/round8/commit2/tree_shot_before.png` / `tree_shot_after.png` (llvmpipe/Xvfb, diagnostic only). VLM-verified: before — detached floating log/bark fragments around the trunk and the base hovering over the downhill slope; after — fragments gone, trunk continuous to the ground with roots meeting terrain. (First-attempt shots at a flat-terrain tree were identical by design — trunk column == footprint max there — and were discarded as uninformative; the reported pair is from sloped terrain where the anchors differ.)

**Gates on the fixed build:** HeadlessTest 1397/0, Fix1Battery 20/0, Fix2Battery 13/0.

---

## COMMIT 3 — Correct regional texture assignment for block 210 (`42834c8`)

**Confirmed finding (first boundary: the block→stem mapping in `blocks.json`):** block 210 (`spire_ceramic_slab`, S4 surface) bound `spire_ceramic` (pixel-identical to block 125's cell) while a dedicated `spire_ceramic_tile.png` existed unused for that purpose.

**Correction:** exactly one line — block 210 `textures.all.texture`: `spire_ceramic` → `spire_ceramic_tile`; every other property preserved (`git diff`: 1 insertion, 1 deletion). S1 sector sameness is BY DESIGN and untouched: 233 → `shelf_moss_turf_3a4d` layer 297, 164 → `mossed_concrete` layer 220, identical before/after. No invented per-sector variation anywhere.

**Documented dependency (NOT silently substituted):** block 209 (`abyssal_seabed_rock`, S3 surface) intentionally still uses `abyssal_chitin` (identical to ore 184 and a mob material). It requires a **dedicated `abyssal_seabed_rock` texture exported from DesignBridge** — recorded in the HeadlessTest source comment, the commit message and here. No substitute was wired in.

**Exact changed files:** `blockforge/src/main/resources/blocks.json` (1 line), `blockforge/src/main/java/bf/debug/HeadlessTest.java` (+43 lines of regression assertion).

**Before/after hashes:** `blocks.json`: `9eacf6d8…` → `3f51e22f…` (`work/round8/commit3/`).

**Chain verified end-to-end (RegionAtlasProbe, `work/round8/commit3/atlas_probe_stdout.txt`):**
- BEFORE: 210 → stem `spire_ceramic` → layer 274, cellsha `c89861fd…`
- AFTER: 210 → stem `spire_ceramic_tile` → classpath PNG `textures/spire_ceramic_tile.png` (16×16) → layer 274, cellsha `3dd65141…` (the distinct tile's pixels)
- 209 (dependency) unchanged: stem `abyssal_chitin`, layer 273, cellsha `732b8f12…`; S1 unchanged (above).

**Regression assertion added (HeadlessTest `r8c3` checks):** (1) `def(210).side.png == "spire_ceramic_tile"`; (2) the classpath PNG resolves and is 16×16; (3) block 210's baked atlas-cell pixels == block 186's cell (bake paints one layer per def, so the assertion is on cell CONTENT, not layer index); (4) 210's cell pixels ≠ block 125's cell.

**Tests executed:** HeadlessTest **1401 passed / 0 failed** (1397 + 4 new r8c3 checks); Fix1Battery 20/0; Fix2Battery 13/0.

---

## Final acceptance state (HEAD = `42834c8`)

| Gate | Result |
|---|---|
| HeadlessTest | **1401 / 0** (exit 0) |
| Fix1Battery | **20 / 0** (exit 0) |
| Fix2Battery | **13 / 0** (exit 0) |
| TurretCrashBattery (Round 5C preservation) | **20 / 0** (exit 0) |
| BootProbe integrity | 370 classes OK; build stamp matches source (launcher will not force-rebuild) |
| Round 4 markers / Round 5C markers / vertex format | 3 / 2 / 13-float — all intact |
| User's original save | hash-verified unchanged across the entire round |

**Rollback commands:**
```bash
cd /home/z/my-project
git revert 42834c8      # removes COMMIT 3 (block 210 texture + its checks)
git revert 1e75c13      # removes COMMIT 2 (trees: code + asset revision)
git revert c919108      # removes COMMIT 1 (weapon UV projection)
# baseline commit d6c1123 = the complete pre-fix state
```

**Evidence directories:** `work/round8/commit1/` (weapon UV), `work/round8/commit2/` (trees incl. scenario JSONs, screenshots, component measurements, repair report), `work/round8/commit3/` (atlas chain).

**Not done by design:** weapon-dedicated PNGs / MAP TEXTURES bindings (asset production); dedicated `abyssal_seabed_rock` texture (needs a DesignBridge export); any change to S1 sector sameness (shipped intent); interactive GPU verification (no display in the sandbox — all renders are llvmpipe software, labeled diagnostic).
