# POST-ROUND 10 — INTEGRATION, PROVENANCE AND RELEASE VERIFICATION

**Date:** 2026-12-10 · **Repo:** `/home/z/my-project` (branch `main`)
**Scope:** resolve the Round 9 / Round 10 integration problems and prove the final project contains the reported implementations. No redesign, no working system modified without proof of identity.

**Commits this round (each reversible):**
```
65c2292  POST-R10 COMMIT 1: the real DesignBridge authoring integration
244be62  POST-R10 COMMIT 2: production structures re-authored through the real compiler
a4f1b04  POST-R10 COMMIT 3: parity gate covers every expected asset + full placement
7953b1b  POST-R10 COMMIT 4: the flora pipeline, documented per asset class
6a6f4a6  POST-R10 COMMIT 5: per-rig weapon texture audit (the S5 verification)
0ac3427  POST-R10 COMMIT 6: per-rig weapon dimension audit + the migrated controls file
(+ COMMIT 7: this report + the final verified zip)
```

---

## 1. The Round 9 / Round 10 commit discrepancy — RESOLVED

`git log --graph --oneline --decorate --all` (actual, this session):

```
* 0ac3427 (this round) … POST-R10 commits 5-6 …
* 6a6f4a6  POST-R10 COMMIT 5 …
* 7953b1b  POST-R10 COMMIT 4 …
* a4f1b04  POST-R10 COMMIT 3 …
* 244be62  POST-R10 COMMIT 2 …
* 65c2292  POST-R10 COMMIT 1 …
* c2897ff  (round-10 closing commit: reports + upload evidence only, no source)
* 3463ea2  ROUND 10: KbProbe class
* b808af9  ROUND 10 FIXUP: keybind migration - CULL never collides with VIEW on F5
* 65d26ff  ROUND 10: recompiled Fix2Battery probe class + round10 probe classes + parity out dir
* f7a9d92  ROUND 10 report + portable parity gate + deliverable zip builder
* 3979bab  ROUND 10 COMMIT G: armor paper-doll in the inventory + third-person mode (F5)
* f940c12  ROUND 10 COMMIT F: in-game NVIDIA GPU selection toggle (Linux/hybrid)
* 620d3c5  ROUND 10 COMMIT E: water - ambient circulation floor + finer SSR march
* ec5da3d  ROUND 10 COMMIT D: non-flat terrain - shape variety, rolling relief, texture rotation
* cef40b1  ROUND 10 COMMIT C: partial-height gap fixes
* 0c5acc5  ROUND 10 COMMIT B: Studio<->engine parity check system + structure packed-channel fix
* 1ee50c3  ROUND 10 COMMIT A: held-rig size + orientation
* 57217f4  ROUND 9 report (repo copy + download deliverable)
* 42ca3e3  ROUND 9 fixtures: Fixtures A-F spatial conformance in HeadlessTest
* 6699ea5  ROUND 9 COMMIT C: anchor-correct placement + editor-matching rotation + spatial diagnostics
* e8b5a6d  ROUND 9 COMMIT B: authored placement metadata (strata.placement.v1) + boxmodel fidelity
* afca02b  ROUND 9 COMMIT A: enforce the strata.structure.v1 spatial contract at parse time
* 857653e  ROUND 9 baseline: verified Round 8 final state (content == R8 HEAD 42834c8)
* 4cebf35  Initial commit (the sandbox recycle's upload-only tree)
```

- **HEAD and working tree:** `main` at this round's commits, `git status` clean before each commit. HEAD before this round was `c2897ff` — a reports/evidence-only commit (no source files; the R10 source work all landed in `1ee50c3…3979bab`).
- **`42834c8` is not an object in THIS repository — and that is disclosed, not hidden.** The 2026-12-09 sandbox recycle reset git history to an upload-only initial commit; the R9 round then rebuilt the repo and verified the baseline `857653e` against the hash-verified R8 deliverable ZIP (R9 report §0: `blockforge/src` and `lib/` byte-identical, key hashes DesignBridge `7b71a6c7`, HandRenderer `32fb325a`, blocks.json `3f51e22f`). The pre-reset commit shas are unreachable by construction — the R9 report says exactly this. Nothing was reset or replaced by an earlier ZIP this round.
- **Relationship `42ca3e3` ↔ `57217f4`:** direct parent → child; `57217f4` differs from `42ca3e3` by EXACTLY two report-document files (`docs/` + `download/` copies of ROUND9_SPATIAL_FIDELITY_REPORT.md, +446 lines, 0 source). So the R10 base `57217f4` IS the complete R9 implementation plus its report.
- **The R10 report's parenthetical "(verified: content byte-identical to R8 HEAD 42834c8 per the R9 report)" is the mis-statement to correct:** that byte-identity claim belongs to the R9 BASELINE `857653e` (before any R9 edit), not to `57217f4` (which contains all R9 fixes). The lineage itself was correct — R10 built directly on the R9 final tree; only the parenthetical conflated the two commits. Corrected here; the reports are otherwise consistent.

**Proof that every Round 9 fix survived Round 10 (file-by-file):**

| R9 change (857653e→57217f4) | R10 activity on the same file (57217f4→c2897ff) | Survived? |
|---|---|---|
| `StructureLoader.java` +429 (strict adapter: format check, strictInt, cell/material bounds, occupied bounds) | +42 lines ONLY: `cellLight` channel extraction, crack-bits fix (49-50), light count in load summary | YES — every `ROUND 9` marker present at HEAD (14), occupied-space math untouched (diff verified hunk-by-hunk) |
| `StructureLoader.java` placement parse/validate + Landmark fields (schemaVersion, occ*, placementSchema, anchor, groundPlaneY, contactXZ) | not touched by those +42 lines | YES |
| `RegionFlora.java` +61 (anchor-correct origin, trunk-column sampling, authored groundPlaneY) | **untouched by R10 (0 diffs)** | YES |
| `DesignBridge.java` +298 (sockets objects, units/voxPerMetre validation, editor Euler order, strict vec, ignored-key counters) | +9 lines ONLY: `modelKeys()` accessor for the parity dump | YES (15 `ROUND 9` markers at HEAD) |
| `SpatialProbe.java` +217 (new probe) | +186 (parity dump — additive; this round further extended it, see §2) | YES |
| `CommandDispatcher.java` +31 (`/spatial`) | untouched | YES |
| `HeadlessTest.java` +449 (Fixtures A-F, 39 checks) | R10 checks added around them; R9 fixture block byte-identical | YES — all r9 fixture checks PASS in the final 1458/0 run |
| R9 battery contract updates (Fix1 sockets RESOLVE, Fix2 vox/32 loud rejection) | batteries re-run this round: Fix1 **20/0**, Fix2 **13/0** | YES |

Mechanical end-proof: the final build's HeadlessTest (which contains R9's Fixtures A-F) reports **1458 passed, 0 failed**, and the R9 E2E suite (`Round9E2E`) reports **0 failures** on the re-authored assets (tree cell-exact 0 wrong/0 missing/0 extra, sockets, FK).

---

## 2. Parity coverage: 33 dumped vs 32 compared — RESOLVED, inventory now explicit

**Which asset was excluded, and why (the original question):** the game dumps **33** structures because `StructureLoader` loads the 32 shipped `strata.structure.v1` JSONs PLUS `hydro_substation`, a landmark generated **in code** (`buildHydroSubstation`, 13×9×13) with no source JSON. The R10 checker skipped it with an INFO line ("procedural landmark") — a silent skip is what the round was asked to eliminate.

**What the gate does now (`scripts/round10/run_parity.sh`, re-run this round: `PARITY: PASS`, exit 0):**

- **Expected inventory, explicit:**
  - `248 boxmodel source JSONs + 13 documented placeholder rigs (engine fallback, no source by design)` = 261 loaded
  - `32 structure source JSONs + 1 procedural landmark(s) generated in code (hydro_substation)` = 33 loaded
- **Statuses separated:** IDENTICAL / INCOMPATIBLE / MISSING / UNSUPPORTED-source (the 13 placeholders are the documented "unsupported-source" class), plus UNEXPECTED for any game-only asset with no source and no documentation. Current result: `248 IDENTICAL / 0 INCOMPATIBLE / 0 MISSING / 13 UNSUPPORTED-source`; `32 IDENTICAL / 0 INCOMPATIBLE / 0 MISSING`; `procedural: 1 IDENTICAL-to-generator`.
- **The procedural asset is now a first-class check:** `reference.py` gained `ref_hydro_substation()` — a statement-by-statement Python mirror of `buildHydroSubstation` (floor, perimeter walls, interior pillars, turbine housing, materials {basalt→109, steel→138, bus→140}) — and the checker compares it coordinate-level like any JSON asset. **This immediately caught a real defect:** the procedural landmark's occupied bounds were hardcoded (`occMaxY=6`) while its perimeter walls reach y=8 — a violation of the R9 contract (occupied must be computed from actual cells). Fixed in `StructureLoader.buildHydroSubstation` (bounds now derived from the cells; the mirror agrees).
- **Comparison dimensions extended.** A geometry match without a placement match is no longer sufficient — for EVERY asset, authored or legacy, the checker now compares: placement schema+version (`strata.placement.v1`), authored anchor xyz, groundPlaneY, **every contact column** (full list, not just the count), the trunk column the fallback chain would use, the footing band the stamp path applies, and which fallback-chain link supplies the anchor. The game-side dump (`SpatialProbe --parity-dump`) emits all of them from the live objects; the reference recomputes them from the source JSON. Placement comparison line: `placement : 32/33 structures carry AUTHORED placement metadata (strata.placement.v1); every asset's placement block compared field-by-field` (the 33rd is the procedural landmark, whose authored=false/centre-fallback state is compared against the mirror).

---

## 3. The DesignBridge authoring integration — DONE in the authoritative source

**Which files are authoritative (determined from the supplied material):**
- `structurebridge.py` — the buildings/structures compiler, **2026-12-04 revision from `glmDesignBridgeBundle(16)(1).zip`** (1,604 lines; the newer of the two supplied revisions — the `selfcheck.zip` one is the 2026-11-30 992-line earlier revision; both carry the same locked packed-cell layout). This is the file the Studio imports as `sb_core` (`studio/compile_bridge.py`: `import structurebridge as sb_core`) and calls `sb_core.export_json(...)` through.
- `studio/compile_bridge.py::export_artifacts` — the authoritative export path for structure documents (writes `<slug>.structure.json`).
- The R9 vendored patch (`scripts/round9/studio_patch/structurebridge_placement.py`) was based on EXACTLY this 2026-12-04 file (diff: 33 lines of placement emission only) — but lived disconnected. **Nothing was wired into the real Studio bundle.**

**What is integrated now (POST-R10 COMMITS 1-2):**
- The project ships the authoritative compilers at **`designbridge/`** (`structurebridge.py`, its import dependency `designbridge.py`, `dbcheck.py`), with:
  1. `export_json` emitting `strata.placement.v1` for every `.sb` build (anchor = densest column with the tie-break LOCKED to `StructureLoader.trunkColumn()`, `groundPlaneY=0` authoring law, contact = every column whose lowest cell sits in the `groundPlaneY..+3` band — deliberately the same set the engine's footing derives, so authoring changes no behaviour); verified live: a fresh `.sb` document compiles (syntax PASS / geometry PASS) and exports with the placement block.
  2. A new **`reauthor`** mode that upgrades previously exported `.structure.json` files through the compiler itself: validates format/name/size, material ids 0..31 unique, every cell in-bounds, no duplicates, every packed channel round-trips through the locked bit layout, every form id declared — then re-emits with the placement block, preserving source order, forms table and seed verbatim.
- **All 32 production structures were regenerated through the real compiler** (`python3 designbridge/structurebridge.py reauthor …`, NOT hand-edited JSON). Per-file verification: the ONLY change is `+placement` (cells/materials/forms/size/name/seed byte-identical); in-place `--check` passes 32/32. The game's load summary now reads **`authored placement metadata: 32/33`** (the 33rd, the procedural landmark, has no authored metadata by construction — compared against its generator mirror instead).
- **"The game reads the generated information identically" — proven at the strongest level:** the new worldgen A/B gate (`scripts/round10/run_placement_ab.sh`) generates the same fixed 81-chunk window from the legacy (pre-placement, from git) JSONs and from the compiler-authored JSONs, on three seeds. **SHA-256 IDENTICAL worlds on all three seeds** (1.34M / 1.41M / 1.36M non-air voxels):
  - seed 1337 `e1ae91cc…`, seed 90210 `256c537a…`, seed 424242 `023ff2d2…` — identical A-side and B-side. The authored anchor IS the trunk column the runtime already inferred; the authored contact columns ARE the band-footprint the footing already used; authoring the metadata made the inference explicit and changed zero behaviour.
- The parity gate reads the authored blocks and compares every field (§2). The `/spatial` in-game command reports them.
- The vendored R9 patch remains under `scripts/round9/studio_patch/` for provenance; the authoritative copy is `designbridge/structurebridge.py`.
- **Disclosed:** `.sb` authoring documents for the 32 shipped assets were never retained in this repo (searched: no `.sb` exists in any upload or the tree) — the shipped JSONs ARE the compiler's own export format, which is why the compiler's `reauthor` mode (reading its own export) is the regeneration path. Nothing was fabricated as an "upstream integration": the integration lives in the project's authoritative compiler copy, which the Studio's `compile_bridge.py` imports when placed beside it.

---

## 4. The flora pipeline — documented and tested per asset class

Full document: `docs/FLORA_PIPELINE.md` (shipped in the ZIP). Summary with evidence:

| Class | Pipeline | Status |
|---|---|---|
| Trees & large flora (17 `tree_*` + 3 `flora_*` structures) | structure track → `strata.structure.v1` (+placement) → `StructureLoader`/`RegionFlora` | **TESTED**: compiler reauthor 32/32; parity IDENTICAL; worldgen A/B SHA-256-identical; `Round9E2E` 0 failures (cell-exact production tree, 0 wrong/missing/extra, 0 floating contacts); HeadlessTest g5.5 zero-floater checks green |
| Small flora / ground props (44-entry `FLORA_PROP_MODELS`, block 241 carrier) | model track → `designbridge.boxmodel.v1` → boxmodel render path | **34/44 present** (all inside the 248-model parity IDENTICAL set; gfix atlas/labels checks green); **10 `_2/_3` stage models MISSING** (R7B finding, unchanged) — explicit outstanding task, not fabricated |
| Organic meshes (`strata.flora.v1`, florabridge.py) | flora track → STL/OBJ/GLB/`strata.flora.v1` JSON | **Studio-side verified**: `florabridge.py selftest` PASS (2860 tris); a real trunk/root/branch/canopy document compiles (syntax+geometry PASS, 1452 tris) and exports a valid binary STL (72,684 B), OBJ (4,356 v / 1,452 f) and `strata.flora.v1` JSON. **Game-side: NO runtime consumer** (voxel engine consumes cells/boxmodels; verified by exhaustive grep) and **no flora→structure voxelizer exists in the supplied material**. The newest Studio bundle's `export_artifacts` still does not call `florabridge.export_json` (flora falls through to the generic STL/OBJ/GLB path) — the R7B "missing studio flora preview/export integration" is still outstanding. **No claim is made that structure parity proves flora mesh compatibility.** |

---

## 5. Weapon textures — per-rig verification, not sidecar lint

`scripts/round10/WeaponMaterialProbe.java` dumps the LIVE objects (after the game's own boot order: `BlockRegistry.load` → `Atlas.bake` → `DesignBridge.loadAll`); `weapon_texture_audit.py` verifies per rig. **Result: PASS, 49 rigs, 1,078 cuboids audited.**

- **Material resolution:** every cuboid's hex independently re-resolves to the palette row with the truly-nearest RGB — matches the game on all 1,078 cuboids (10 distinct materials).
- **Bound textures exist:** 7 of the 10 materials bind verified **16×16 PNGs** (`transformer_coil_face`, `poured_concrete_rebar`, `buttress_cedar_log_side/top`, `spire_ceramic`, `patina_copper_sheet`, `soot_basalt_masonry`, `cast_iron_plate`); 3 bind complete procedural paint recipes (`glow`, `metal`+`machine_glow` — base/accent/spread/seed present, baked into the atlas).
- **Slot resolution and sampling path:** `DesignBridge.resolveMaterials` chain (manifest → palette → block-3) re-walked per cuboid: **every cuboid's runtime atlas layers equal the borrowed BLOCK's registry layers exactly**; NO cuboid silently degraded to block 3.
- **UVs and texture dimensions:** all cuboid coordinates are parity-locked (from/to == vox×0.0625, +0.5 X/Z shift where applicable); all spans positive/finite under the shared `planarFaceUVs` (tileVoxels=16, the R8 fix, code-locked by the r8 checks); texel spans 0.05–19.00 — sub-voxel studio authoring is legal, no degenerate faces.
- **Weapons still borrowing unrelated block textures — the explicit answer:** **all 49** `wpn_*` rigs borrow BLOCK textures through the 12-entry `HEX_PALETTE` (no `wpn_*` materials sidecar exists — `sidecar_rigs=0`). This is the documented v5.9 palette design, not a defect introduced by loading; **dedicated weapon art remains an explicit outstanding asset-production task** (not invented, no production artwork overwritten).

**Per-rig dimensions/orientation (§6 overlap):** `weapon_dimension_audit.py` — 49 rigs, authored bboxes metre-scale (held spans under `WEAPON_VIEW_SCALE=0.6`: min 0.112 m, median 0.412 m, max 1.121 m; no rig carries the pre-R10 double-scale signature); canon heads author muzzle/vfx bones at −Z and grips at +Z, matching `emitCuboidRifle`. Live probe on the final build: `HandGunProbe` re-measures the held rim caster at **span 0.907 m, stock 0.21 m, muzzle 1.11 m** — the reported values.

---

## 6. Round 10 features — verified with concrete evidence

| Feature | Evidence (this round, final build) |
|---|---|
| Rifle dimensions + orientation across rigs | Per-rig audit (§5): 49 rigs metre-scale, muzzle −Z / grip +Z; `HandGunProbe` live: span 0.907 m / stock 0.205 m / muzzle 1.112 m; HeadlessTest `g2.3 hand: the held weapon renders at AUTHORED size (view span 0.91 m; pre-R10 double-scale showed ~0.03 m)` + lantern 0.66 m — PASS in the 1458/0 run |
| Partial-height terrain/structure transitions | HeadlessTest: `r10 gaps: fullOccluderAt is frac-aware`, `rigid cube over a 5/8 column closes the open band (skirt quad at x=9 spans 41.625..43)`, `a slab face beside a 3/8 column is no longer culled` — PASS |
| S1/S2/S4 height variation + shape distribution | HeadlessTest: `r10 terrain: S1 relief varies (stddev 3.37 m over 3969 samples, 1020 distinct dry heights)`, `shape accents (97 shaped cells, forms [1, 2, 19, 13])`, `per-cell top-face texture rotation active (4 distinct UV windings)` — PASS; `TerrainContinuityProbe` re-run: **0 jumps** (the 8 m continuity guard holds across the ±64 sample grid) |
| River and ocean transitions | covered by the same continuity probe (0 adjacent-column jumps > 8 m anywhere in the window, river banks + ocean shelf included); HeadlessTest scenario suite green |
| Water CA vs visual reflection (kept distinct) | **CA behavior (headless, verified)**: `water flows and spreads`, `lava + water interaction`, `g7.4 water: NO dead water - the ambient drift floor keeps velocity > 0.2 m/s (0.201 bt)` — PASS. **Visual reflection quality: NOT verifiable in this sandbox** — the GL boot log says `Software renderer detected - RT GI/SSR off for playability` (llvmpipe disables SSR). The 16-step march change (commit `620d3c5`) compiles and ships; native verification procedure: on a real GPU run with SSR on (MEDIUM/ULTRA preset), still ocean water must show screen-space reflections of the shoreline/structures (pre-R10: near-shore reflections fell back to sky); toggle the LOW preset to see SSR off for contrast |
| NVIDIA offload mode | Code-verified end to end: settings segment `LINUX GPU MODE` with `DEFAULT / DRI_PRIME 1 / NVIDIA OFFLOAD` (Menu.java:1113-1122), persisted in `gpu_prefs.json`, applied by APPLY GPU PREFERENCE through `Main.gpuRestart` → `GpuPrefs.restartProcess(args, env)` injecting `__NV_PRIME_RENDER_OFFLOAD=1 + __GLX_VENDOR_LIBRARY_NAME=nvidia` (or `DRI_PRIME=1`) into the restart child; HeadlessTest: `gpu: LINUX GPU MODE env maps (default empty / DRI_PRIME=1 / NVIDIA offload vars)` + `gpu: activeInCurrentProcess reflects the running env` — PASS. GLGate settings panel renders (pixel-verified, no blank bands). **Actual GL after relaunch in THIS sandbox: `vendor=Mesa | renderer=llvmpipe (LLVM 19.1.7, 256 bits) | version=4.5 Core Mesa 25.0.7`** — there is NO NVIDIA GPU here, so a saved preference selecting NVIDIA cannot change the vendor; per the requirement, the saved preference is NOT treated as proof. Native verification: on the hybrid laptop, set NVIDIA OFFLOAD, press APPLY (the game relaunches), then confirm in the F3/PERF overlay or the boot log that `vendor=NVIDIA Corporation` — only the vendor string after relaunch is proof |
| Inventory weapons + armor paper doll | Weapon boxmodel icons: all 49 rigs inside the 248-model parity set (IDENTICAL); inventory LOADOUT panel draws the paper doll through the live renderer bridge (`Inventory.java:950-957`, `Hud.designBridge()` — no second model instance); HeadlessTest `p3 doll: the paper doll is char_lineman + 4 attached armor meshes` + `all 4 equipped meshes resolve to boxmodels on disk` — PASS |
| F5 third-person, body + equipped armor | `KbProbe`: `VIEW=294 (F5)`, `CULL=301 (F12)`, `is(VIEW,294)=true`, `is(CULL,294)=false` — the migrated scheme is live; HeadlessTest `r10 ui: third-person body + armor share body space (body h=1.75 m, chest band inside)` and the equipped-set checks above — PASS. **Equipped armor, not just the mannequin:** the third-person pass renders `PaperDollRenderer.BASE_RIG` plus `attachmentsFor(player.equipment)` — the ACTUAL equipped meshes — through `renderBoxmodelEntity` (Renderer.java:3225-3228) |
| GLGate (visual) | Re-run on the final build: **17 passed, 0 failed, GL debug errors 0, exit 0** — every boss renders (pixel diffs 7.06–74.52% vs baselines), machines render at data-driven sizes, machine UI + settings panel + light checks pass; 22 screenshots written, pixel-statistics healthy (no blank frames) |
| New vs saved chunks (terrain) | The terrain change applies at GENERATION time only; saved chunks are loaded byte-exact and never re-generated (the worldgen path runs for new chunk keys only). No user save exists in this sandbox (the recycle removed them; the R9-era hash-guarded save disclosure stands) |
| Batteries / boot | Fix1Battery **20/0**, Fix2Battery **13/0**, TurretCrashBattery **20/0** (R5C markers intact), BootProbe **373 classes OK** |

---

## 7. The reporting discrepancies — reconciled against actual evidence

| Discrepancy | Resolution (with the evidence run) |
|---|---|
| 33 dumped vs 32 compared | The 33rd asset is the procedural `hydro_substation` (in-code landmark, no source JSON). Now explicitly accounted: the parity gate prints the expected inventory (32+1) and verifies the procedural asset against a mirror of its generator. It also CAUGHT the `occMaxY=6` hardcode defect (walls reach y=8) — fixed |
| 1,440 vs 1,447 "starting HeadlessTest count" | **1,440 is correct.** Mechanical proof: a `git worktree` at `57217f4` (the R10 base) was compiled (372 classes) and its HeadlessTest re-run → **`1440 passed, 0 failed`**. The R10 report's "1447 at round start" was a mid-round measurement taken AFTER commits A (+3 checks) and B (+4) had already landed (1440+7=1447) |
| 11 vs 18 new checks | **18 is correct** (1458 − 1440). The R10 report's own category list sums to 18 (3 hand-span + 4 structure-channel + 3 gap + 3 terrain + 3 water/GPU + 2 UI); the "+11" headline subtracted against the wrong baseline (1447). Static per-commit `check(` additions: A +3, B +4, C +3, D +5, E +1, F +3, G +2 (21 call sites; 18 net executed after replacements/tightenings) |
| R9/R10 base commit inconsistency | See §1: `57217f4` = R9 final + report; the "byte-identical to 42834c8" claim belongs to the R9 baseline `857653e`. Lineage was correct; the parenthetical was wrong. Corrected in this report |
| GLGate 0 errors (R10) vs 1 (R9) | **Re-measured on BOTH trees this round.** R9's committed report claimed `17 passed / 0 failed / GL errors 1, exit 1` (a `GL_INVALID_VALUE in glDrawArrays`, A/B'd then as pre-existing; raw txt lost with the `work/round9/` recycle). POST-R10: the R9 tree itself (`57217f4` worktree, fresh compile) re-runs **`17 passed, 0 failed, GL errors 0, exit 0`**, and the final build likewise **`17 passed, 0 failed, GL errors 0, exit 0`** (fresh full run, 22 healthy screenshots). Conclusion, measured: the single debug error does NOT reproduce in the current environment on EITHER tree — it was a transient of the 2026-12-09 session's software-GL stack, not a code defect and not something R10 "fixed". Both prior reports' GL-error narratives are corrected by measurement |
| Fix2 "fixture repaired post-recycle" | Verified as claimed: Fix2Battery green **13/0** on the final build with the synthesized-contract fixtures; the merge/stem/rejection semantics checks pass |
| "authored placement 0/33" (R9) | Was true then; **now 32/33 authored** after the compiler regeneration (§3) — the procedural 33rd compared against its generator instead |

**§7a — R9-tree GLGate repro (measured, closes the attribution):** the `57217f4` worktree was compiled fresh (372 classes) and its GLGate re-run to completion in this environment: **`=== GLGATE: 17 passed, 0 failed, GL errors 0 ===`, exit 0** (log: `work/p10/glgate_r9final.txt`). Identical outcome to the final build. Therefore the R9-era "1 GL debug error / exit 1" observation is not reproducible on the R9 tree today: it was a transient of that session's llvmpipe stack (the R9 report's A/B evidence files were lost to the sandbox recycle and cannot be re-inspected), not a property of the code. No GL-semantics change in R10 is credited with "fixing" it — the honest statement is that the error does not currently reproduce on either tree.

---

## 8. The final project ZIP — verified

The R10 report's claimed `download/STRATA_R10_PLAYABLE_LATEST.zip` **did not exist** in this sandbox (zips are gitignored and the recycle between sessions removed it — same class of loss as `tools/`, `blockforge/lib/` and `work/`, all restored/rebuilt this round). It has been **rebuilt from the actual final source** after all fixes:

- **Path:** `/home/z/my-project/download/STRATA_R10_PLAYABLE_LATEST.zip`
- **Size / SHA-256 / exact commit:** printed in `download/SHA256SUMS.txt` beside the archive (kept out of the embedded copy to avoid a self-referential hash) and in the delivery note — the archive is built by `scripts/round10/build_r10_zip.sh` directly from the working tree at the final commit
- **Corresponds to the actual final source:** built by `scripts/round10/build_r10_zip.sh` directly from the working tree (blockforge src/lib/build/classes/launch files, `designbridge/` authoritative compilers, `docs/` reports + contracts, `scripts/round4/5c/7b/9/10` gate tooling, `README_POST_R10.txt` reproduction instructions at the zip root)
- **Archive integrity:** `unzip -t` → exit 0, all 1,216 entries OK; no symlinks; no user saves (`saves/`, `*.db` excluded)
- **Every gate re-run green on the final build before zipping:** HeadlessTest **1458/0** · parity **PASS (exit 0)** · placement A/B **PASS (3 seeds, SHA-256 identical)** · Fix1 **20/0** · Fix2 **13/0** · Turret **20/0** · BootProbe **373 classes** · GLGate **17/0/0 GL errors** · Round9E2E **0 failures**

---

## What genuinely remains unfinished (nothing silently dropped)

1. **10 missing flora stage models** (`litho_slag_dendrite_spire_2/3`, `litho_siphon_glass_chimney_2/3`, `anomaly_prism_lattice_arbor_2/3`, `litho_resonant_tuning_spire_2/3`, `flora_conduit_mycelium_column_2/3`) — table entries with no JSON in any layer (R7B finding, unchanged; runtime degrades gracefully).
2. **Dedicated weapon textures** — all 49 rigs borrow block textures through the palette (§5); authoring `wpn_*` materials sidecars (or dedicated art) is a production task; nothing was invented.
3. **Studio flora preview/export integration** — the newest Studio bundle's `export_artifacts` still doesn't call `florabridge.export_json`/previews; outstanding in the STUDIO bundle (upstream material), documented.
4. **Flora mesh → structure voxelizer** — does not exist in the supplied material; until it does, flora-track authored trees cannot enter the game (trees are authored/converted as structure cell assets).
5. **Structure authored light channel (1359 cells) extracted + reported but not applied to the live light engine** (block-id-seeded lighting; per-position seeds need a chunk/save format change) — R10 limitation, unchanged, printed by the parity gate every run.
6. **Third-person body v1 is a static pose** (limb swing needs an armor↔body bone contract) — R10 limitation, unchanged.
7. **SSR visual quality unverifiable in this sandbox** (llvmpipe disables SSR); the CA water behavior is fully verified headless. Native procedure in §6.
8. **NVIDIA offload cannot be hardware-verified here** (no NVIDIA GPU; actual vendor = Mesa llvmpipe). Mechanism verified end-to-end in code + unit checks; native procedure in §6.
9. **Block 209** (`abyssal_seabed_rock`) still needs a dedicated DesignBridge texture export (R8 dependency, unchanged).
10. **Animation `scale`/`ease`/`visible`/`color` keys** remain counted-but-unsupported (R9 limitation, unchanged).

## Rollback

```bash
cd /home/z/my-project
git revert 0ac3427   # removes the dimension audit + controls migration copy
git revert 6a6f4a6   # removes the weapon texture audit tooling
git revert 7953b1b   # removes the flora pipeline doc
git revert a4f1b04   # removes the parity coverage extension + hydro occ-bounds fix (NOT recommended)
git revert 244be62   # returns the 32 structures to legacy (placement-less) JSONs (NOT recommended)
git revert 65c2292   # removes the designbridge/ authoritative integration (NOT recommended)
# c2897ff (and earlier) = the complete pre-POST-R10 state; each revert is independent.
```

**Definition of done, restated and met:** the final project contains the actual Round 9 spatial corrections (proven surviving, and now extended into authored placement metadata emitted by the real compiler) and the Round 10 feature work (re-verified gate-by-gate on the final build); the real DesignBridge compiler emits the spatial information the game consumes and the game demonstrably reads it identically (SHA-256-equal worlds); every expected production asset — 248+13 boxmodels, 32+1 structures — is accounted for in a parity gate that separates IDENTICAL / INCOMPATIBLE / MISSING / UNSUPPORTED; no feature is claimed complete on a synthetic test alone, and every unverifiable-here item carries its exact native verification procedure.
