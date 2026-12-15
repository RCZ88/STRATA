# ROUND 9 — IMPLEMENTATION REPORT: JSON Spatial Fidelity and World Placement

**Date:** 2026-12-09 · **Repo:** `/home/z/my-project` (branch `main`)
**Commits (this round):** `857653e` verified baseline → `afca02b` COMMIT A → `e8b5a6d` COMMIT B → `6699ea5` COMMIT C → `42ca3e3` fixtures
**Contract:** `docs/ROUND9_SPATIAL_CONTRACTS.md` (normative, written first — the code is bound to it)
**Baseline:** verified Round 8 tree — content byte-identical to the R8 deliverable (R8 HEAD `42834c8`); see §0.

---

## 0. Safety and preservation (verified at start and end)

| Requirement | Status |
|---|---|
| Repository state verified before editing | The 2026-12-09 sandbox recycle reset git history to a single upload-only init commit and deleted the root `docs/` + `README_FIRST.txt`. Working tree was verified against the hash-verified R8 deliverable `STRATA_R8_PLAYABLE_LATEST.zip`: `blockforge/src` and `lib/` **byte-identical (0 diffs)**, `scripts/` extras-only (0 modified), `work/` 0 diffs; key hashes match the R8 report (DesignBridge.java `7b71a6c7`, HandRenderer.java `32fb325a`, blocks.json `3f51e22f`). Restored pieces came only from that verified zip, then everything was committed as baseline `857653e`. Original R8 commit shas are unreachable after the history reset — disclosed, not hidden. |
| External backup incl. engine resources and saves | `work/backup_round9/blockforge_pre_round9.zip` (src+resources+lib+templates+scripts+docs) created BEFORE any edit; **user save copy `work/backup_round9/strata.db.pre_round9` = `d7106f5a…`**. |
| Round 4 FIX1/FIX2 preserved | verified at start: 3 `ROUND 4 FIX` markers in DesignBridge.java, Fix1 20/0 + Fix2 13/0 on the final build (see §6). |
| Round 5C preserved | 2 `ROUND 5C FIX` markers in Main.java; TurretCrashBattery **20/0** on the final build. |
| Round 8 weapon UV fix preserved | `planarFaceUVs` untouched (DesignBridge.java:544); Fix1/UV checks pass; 33-cuboid rim-caster E2E re-verified. |
| Round 8 tree fixes preserved | R8 scenario suite re-run on the R9 build: flat/step/5-8/slope components **1/1/1/1**, two-elevation floaters **0/0 (contact error 0)**, legacy-214 roots **403** (identical). |
| Round 8 block-210 fix preserved | untouched (`spire_ceramic_tile` in blocks.json; r8c3 checks pass inside HeadlessTest 1440/0). |
| Vertex format / rendering pipeline preserved | 13-float × 4-byte stride everywhere; `modelFloatNeed` untouched; no shader/lighting/sampler/aniso/camera/render-scale edits. |
| User's original saves | **`d7106f5a…` before and after every gate run** (hash-guarded). |
| Disposable worlds / scratch CWDs | every probe, battery, GLGate run and E2E used in-memory chunks or scratch CWDs. |

**Harness incident found and fixed this round (disclosure):** running `HeadlessTest` with CWD = `blockforge/` makes its g7.1 save check (`SaveManager.open()` after a futile `System.setProperty("user.dir", …)` redirect — `Path.of` resolves against the real JVM CWD) write into **the real save**: it wiped the `machines` table (14,196 rows) on my first gate run. The save was restored **byte-exact** from `work/backup_round9/strata.db.pre_round9` (hash re-verified) and kept an analysis copy. **Harness law from now on: HeadlessTest must run from the repo ROOT** (`/home/z/my-project`), where `readText` falls back to `blockforge/src/...` and the g7.1 write lands in the disposable root `saves/strata.db` — this is also how R8 ran it, which is why R8's hash checks stayed clean. Every later gate run was hash-guarded before/after.

---

## 1. The exact JSON-to-world data flow — before and after

### `strata.structure.v1` (trees, buildings, litho formations)

**BEFORE** (`StructureLoader.parse`, old):
```
JSON {name,size,materials,cells}                     [format field NEVER CHECKED]
  → Gson getAsInt (3.7→3, NaN→0 — silent)
  → cellX/Y/Z stored raw (out-of-size cells accepted silently)
  → material: texture→alias→id→SILENT block-35 fallback
  → placement origin INFERRED at stamp time:
      buildings: ay = median-of-5 heightAt samples + 1
      flora:     origin = anchorCell − (w/2, d/2)   (R8: anchor Y at trunk column)
  → stampIntersection: worldCell = (ax+lx, ay+ly, az+lz)
      + flora footing band = structure global minY..minY+3 (inferred)
```

**AFTER** (this round):
```
JSON {format:"strata.structure.v1", size, materials, cells[, placement]}
  → format checked; size/cells/materials strictly validated
    (finite+integral numbers, 0..31 material ids, cells inside declared
     size) — violations REJECT the template with a quoted reason
  → OCCUPIED bounds computed from actual cells (declared size = bbox only)
  → placement origin = anchorCell − AUTHORED anchor (strata.placement.v1)
                       | anchorCell − trunkColumn (R8 heuristic, reported)
                       | anchorCell − (w/2, d/2)  (documented fallback)
    ay = floor(exactHeightAt(anchor column)) + 1 − authored groundPlaneY
  → stampIntersection: worldCell = (ax+lx, ay+ly, az+lz)  (unchanged math)
      + flora footing band = AUTHORED groundPlaneY..+3 / authored contact
        columns; legacy assets keep minY..minY+3 (reported)
```

### `designbridge.boxmodel.v1` (machines, mobs, weapons, props)

**BEFORE:** format checked; `bones/cubes/animations` read; **`sockets` objects silently dropped (85 files)**; `units/voxPerMetre` ignored; animation keys `scale/ease/visible/color` silently ignored (104/102/10/25 keys); bone FK applied Euler X→Y→Z; malformed arrays failed via raw Gson exceptions ("skipping bad model: ArrayIndexOutOfBounds").

**AFTER:** `sockets` objects parsed (position = bone pivot + offset×0.0625, riding the bone; unknown bone → warn + drop, lint R2); `units`/`voxPerMetre` validated (≠ vox/16 → loud rejection; undeclared → counted); bone pivots and cube origin/size strictly validated with full field paths; unsupported anim keys counted and reported in one aggregated line; **Euler convention aligned with the editor (three.js 'XYZ' = Rx·Ry·Rz)** in `rotXyz`/`rotate`/`rotateNormal`. Verified unrelated-by-test: `pos` keys were already converted ×0.0625 at evalClip — a parse-time conversion would double-scale (caught by Fixture E, reverted, semantics pinned in a comment).

### `strata.flora.v1`

**Runtime consumer: NONE (verified by exhaustive grep).** It is the studio's mesh-export/verdict format (florabridge `export_json`: `size_px/size_m/px_per_m/triangles/parts/verdicts`). In-game flora uses the structure adapter (trees) and the boxmodel adapter (ground props via block 241 + `FLORA_PROP_MODELS`). No adapter was invented; the florabridge AUTHORING LAW (every non-`float` component reaches y ≤ 0) is imported into the contract as the ground-plane semantic.

---

## 2. Every confirmed spatial-interpretation defect

| # | Defect (first failing boundary) | Evidence (BEFORE, measured) | Fix |
|---|---|---|---|
| D1 | `format` never checked on structures | 0 enforcement; any JSON parsed | COMMIT A: reject with reason |
| D2 | Gson silent numeric corruption | `getAsInt`: 3.7→3, NaN→0 | strictInt: finite+integral or reject |
| D3 | Cells outside declared size accepted and stamped | 0 OOB in shipped assets, but accepted before | reject with per-defect diagnostics |
| D4 | Material id >31 silently became block 35 at stamp time | `packed&0xFFFF` unbounded | parse-time rejection |
| D5 | Unresolved texture → silent block-35 | shipped: 0 unresolved (fixtures showed it) | fallback kept + WARN with key/alias/stem |
| D6 | Occupied space never computed; bbox assumed | shipped structures fill **4.81–43.06 %** of their bbox | occMin*/occMax* at parse; probe reports fill% |
| D7 | Placement anchor inferred, never authored; even-size truncation bias; trunk off-anchor up to **10 blocks** (max Manhattan 15) | 17 shipped trees measured, displacements (0,0)…(+10,+3) | COMMIT C: origin = anchorCell − authored/trunk anchor |
| D8 | Contact band inferred (minY..minY+3), contact columns not authored | R8 heuristic | COMMIT B/C: authored band + contact columns |
| D9 | v1 `sockets` objects dropped by the adapter | **85 of 248** shipped files (149 sockets) | COMMIT B: parsed; armor/machine/vfx anchors now resolve |
| D10 | `units`/`voxPerMetre` ignored (JSON_FORMATS §2) | 0/248 declare; a vox/32 canary would silently mis-scale | declared ≠ vox/16 → reject; undeclared counted |
| D11 | Anim keys `scale/ease/visible/color` silently dropped | 104/102/10/25 keys | counted + reported (still unsupported, see §9) |
| D12 | **Euler order mismatch runtime vs editor** | 102 keys with ≥2 non-zero axes across 16 rigs (bosses, feral_automaton, floodlight_pylon, char_lineman…) rotated differently than authored | COMMIT C: Z→Y→X application = Rx·Ry·Rz, verified 0.0 vs editor math |
| D13 | Malformed boxmodel arrays fail without context | "skipping bad model: ArrayIndexOutOfBounds" | reject with exact field path (`model 'k' bone 'b' cube origin[i]`) |
| D14 | (found and REVERTED) pos keys looked raw-added as blocks | `evalClip` already ×0.0625 — a parse-time fix would double-scale | verified by Fixture E; comment pins semantics |
| D15 | `seed`/`forms[]`/`color` on materials, `fx` objects: fields read by the exporter, ignored by the runtime | documented in the contract §1/§2 (non-spatial or studio-only) | documented, not silently reinterpreted |
| D16 | Analytic terrain height vs voxelized surface | anchor sampling is analytic (REQUIRED: chunk-order-independent deterministic stamping); deviation is absorbed by the footing (≤12, contacts grounded — measured 0 floaters in all scenarios) | documented + mitigated; see §9 |

---

## 3. Exact files and functions changed

**Engine (`blockforge/src/main/java/bf/…`):**
- `world/gen/StructureLoader.java` — `parse(JsonObject, StringBuilder)` rewritten as the strict adapter (format check, `strictInt`, cell/material validation, occupied bounds); `loadAll` rejection counting + fallback-placement summary; `stampIntersection(…, floraMode)` authored contact band/columns; `Landmark` gained `schemaVersion`, `occMin*/occMax*`, `placementSchema`, `anchorX/Y/Z`, `hasAnchor`, `groundPlaneY`, `hasGroundPlane`, `contactXZ`, `hasContact`, `hasAuthoredPlacement()`, `placementSummary()`; `trunkColumn()` unchanged.
- `world/gen/RegionFlora.java` — `stampOne` anchor-correct origin (authored anchor → trunk column → centre fallback), trunk-Y sampled at the true trunk column, authored `groundPlaneY` applied.
- `gfx/DesignBridge.java` — `parseV1` units/sockets/strict-vec/ignored-key counters; `loadAll` null-model guards + aggregated contract line; `rotXyz`, `rotate`, `rotateNormal` editor Euler order; `ensureBoundsPublic` (probe accessor); `debugBoneChainPoint` (test hook, calls the same private implementation); ROUND 4/5C/8 markers untouched.
- `gfx/HandRenderer.java` — **unchanged** (R8 UV fix preserved; hand-space display transform documented in the contract).
- `debug/SpatialProbe.java` — **new**: `--parse-sweep`, `--structure <key>`, `--structure-file <path>`, `--boxmodel <key>`.
- `debug/HeadlessTest.java` — +`spatialConformanceChecks` (39 checks, Fixtures A–F + invalid inputs), +3-arg `check`, +r9 helpers; r8c3 block-210 checks untouched.
- `ui/CommandDispatcher.java` — new `/spatial <key>` command.

**Batteries:** `scripts/round4/Fix1Battery.java` (sockets check now asserts RESOLVE), `scripts/round4/Fix2Battery.java` (canary vox/32 now asserts loud rejection).

**Authoring side:** `scripts/round9/studio_patch/structurebridge_placement.py` — the studio's `structurebridge.py` with `export_json` extended to emit `strata.placement.v1` (groundPlaneY=0 authoring law, densest-column anchor, authored contact columns) — the fields are NOT arbitrary: the exporter owns them and the roundtrip is proven.

**Tools/evidence:** `scripts/round9/{measure_before.py, parse_sweep.sh, studio_export_fixture.py, Round9E2E.java}`; `docs/ROUND9_SPATIAL_CONTRACTS.md`; `work/round9/{before, commitA, commitB, commitC}/`.

---

## 4. Schema changes and migration behaviour

- **`strata.structure.v1`** gains an OPTIONAL `placement` object:
  ```json
  "placement": { "schema": "strata.placement.v1",
                 "anchor": [x,y,z], "groundPlaneY": 0,
                 "contact": [[x,z], …] }
  ```
  - Absent → legacy interpretation (trunk-column anchor, y=0 ground plane, contact band minY..minY+3), load summary reports the fallback count (`0/33` shipped assets authored today).
  - Present-but-invalid (wrong schema string, OOB anchor/contact, non-integral values) → **template REJECTED** — no silent partial reads.
  - Older assets need no migration; v1 semantics unchanged (proven: the strict parse sweep accepts all 32 shipped structures, 0 rejections, 0 material warnings).
- **`designbridge.boxmodel.v1`** gains OPTIONAL `units`/`voxPerMetre` and reads the schema's `sockets` object. No existing field changed meaning; all 248 shipped files parse identically before/after (HeadlessTest boxmodel suite unchanged 1401→1440 with only additions; `261 models loaded, 0 rejected`).

---

## 5. Before-and-after coordinate comparisons

**Production tree placement (17 shipped trees, origin offset vs anchor cell):**

| tree | size | trunk | OLD origin offset | NEW origin offset | world shift |
|---|---|---|---|---|---|
| tree_sluice_cedar_m | 7×7 | (3,3) | (−3,−3) | (−3,−3) | (0,0) |
| tree_sluice_cedar_l | 12×11 | (4,5) | (−6,−5) | (−4,−5) | (−2,0) |
| tree_sluice_cedar_xl | 24×18 | (20,11) | (−12,−9) | (−20,−11) | (+8,+2) |
| tree_spire_cypress_xl | 28×20 | (24,13) | (−14,−10) | (−24,−13) | (+10,+3) |
| tree_abyssal_mangrove_xl | 26×24 | (4,6) | (−13,−12) | (−4,−6) | (−9,−6) |
| … all 17 in `work/round9/commitC/e2e_stdout.txt` | | | | | max Manhattan **15** |

**Boxmodel cuboid coordinates (`wpn_rim_caster_mk1`, 33 cuboids):** every parsed `from/to` equals `origin×0.0625+0.5` / `(origin+size)×0.0625+0.5` on X/Z and `×0.0625` on Y, tol 1e-9 — **0 violations** (before: semantics existed but were untested; now coordinate-locked).

**Socket coordinates (`armor_bathysphere_mk2_boots:foot_step_l`, offset [0,0,−5] vox on bone `boot_l_anchor`):** BEFORE — socket absent (dropped); AFTER — **(0.6875, 0.0, 0.1875)** = bone pivot (0.6875, 0.0, 0.5) + (0, 0, −0.3125), exact match to the hand-computed value.

**Fixture E FK (probe point (0.9375, 0.125, 0.4375) on the arm):** BEFORE fix — runtime (0.9375, 0.07322, **−0.00391**) vs editor (0.9375, 0.07322, **−0.0625**): z off by 1/16² from the double-scale bug + chain error; AFTER fix — **runtime == editor to 0.0** (chain) and **0.0** (multi-axis rot [30,45,60]).

**Occupied-vs-bbox (whole asset set):** bbox fill 4.81–43.06 % measured at parse and printed per structure by the probe (e.g. fixture B: 99 of 405 bbox cells, empty regions verified air after stamping).

---

## 6. Test results for every fixture (HeadlessTest `spatialConformanceChecks`, 39 checks — total suite **1440/0**)

| Fixture | Checks | Result |
|---|---|---|
| **A** asymmetric cuboid 2×3×5, non-zero origin | from/to/dims exact (0.25,0.125,0.3125)/(0.375,0.3125,0.625); all 36 verts on the 8 corners | PASS |
| **B** L-shaped structure, large empty bbox | strict parse (99 cells), occupied bounds ≠ declared bbox, stamp exact (99× block 168), empty regions STAY EMPTY | PASS |
| **C** hollow structure | 170 shell cells parse; centre stays AIR after stamping | PASS |
| **D** rotated structure / cuboid 90° about non-zero pivot | corners (2,0,0)→(1,1,0), (0,0,0)→(1,−1,0); rotated bounds x[0..1] y[−1..1] z[0..2]; no unrotated vertex; structure.v1 has NO rotation semantic (documented) | PASS |
| **E** hierarchical model (parent+child, non-zero pivots, rot+pos) | runtime FK == independently-coded editor scene-graph FK, tol 1e-9; multi-axis rot [30,45,60] == editor Rx·Ry·Rz convention | PASS |
| **F** terrain contact (flat / 1-block step / 5/8 partial-height / uneven supports) | geometry preserved; authored contact columns grounded; footing uses the structure's own material; partial-height counts solid; nothing outside the footprint | PASS |
| **invalid inputs** (12) | missing/wrong format, fractional size, OOB cell, material id 32, cell mat 40, placement anchor OOB, unsupported placement schema, vox/32 units, short vec3 (exact path), unknown-bone socket | all REJECTED/diagnosed as specified |

**Other gates on the final build:** HeadlessTest **1440/0** · Fix1Battery **20/0** · Fix2Battery **13/0** · TurretCrashBattery **20/0** · GLGate **17 passed / 0 failed** (+1 GL debug error — see §9) · E2E suite **exit 0** · R8 tree scenarios components 1/1/1/1, floaters 0/0, legacy-214 = 403.

---

## 7. Real production asset verification (synthetic fixtures alone are not sufficient)

1. **`tree_sluice_cedar_l`** (307 JSON cells) stamped through the real `stampFlora` path onto synthetic terrain: world == JSON + predicted footing **EXACTLY** — 257 in-chunk cells (50 sit outside the 16×16 test chunk by geometry), `wrongId=0 wrongShape=0 missing=0 extra=0`, contact columns grounded (`floatingContacts=0`), empty bbox space untouched. Anchor correction verified: the trunk column now lands ON the species anchor cell (anchor world cell (2,2) = origin(−2,−3) + trunk(4,5)).
2. **`wpn_rim_caster_mk1`** (the R8-audited 33-cuboid weapon rig): JSON voxel cuboids vs parsed model space — 33/33 exact.
3. **All 32 shipped structures + procedural hydro substation** through the strict adapter: 33/33 parse, occupied bounds computed, 0 rejections, 0 material fallback warnings (`work/round9/commitA/parse_sweep_stdout.txt`).
4. **All 248 shipped boxmodels** load through the upgraded adapter: 261 models (248 + 13 placeholders), 0 rejected, **149 authored sockets now loaded** (was 0), 241 unsupported anim keys reported.
5. **R8 natural-seed scenario re-run** (production decorate path, seed 1337, 7×7 chunks): tree systems fully connected, contact error 0 (world layout shift from anchor correction recorded via fingerprints).

---

## 8. Evidence that preview and runtime spatial geometry agree

- **Fixture E**: the runtime's private `boneTransformPoint` (via `debugBoneChainPoint`, which calls the SAME implementation the mesher uses) equals an independently coded implementation of the editor's Three.js scene-graph composition (geometry −pivot; group at pivot−parentPivot; parent applied outside) to **0.0** — single-bone chain AND all-axes rotation.
- **Editor conventions verified against the studio source** (`ui/js/05-stage-core.js` `poseBones`: `rotation.set(rot×π/180)` [Euler 'XYZ'], `position.set(basePos+pos)` [stage units = voxels]; geometry translated by −pivot; bone groups parented): the runtime's degrees, pos-at-eval ×0.0625, pivot semantics and Euler order now all match.
- **Fixture A/D** lock the cuboid origin+size→from/to and rot+pivot semantics against hand-computed corner coordinates.
- **Exporter→runtime roundtrip** (`scripts/round9/studio_export_fixture.py` → strict adapter): the patched exporter emits `strata.placement.v1` and the runtime reads it AS AUTHORED (fixtures B/C JSONs + probe reports in `work/round9/commitB/`).
- The `/spatial` command and `SpatialProbe` print the same numbers from the same parsed data — diagnostics ARE the preview/runtime comparison surface.

---

## 9. All remaining limitations

1. **Animation `scale`/`ease`/`visible`/`color` keys remain unsupported** (104/102/10/25 shipped keys) — now counted and reported at load, but rigs still do not squash/stretch or ease. Implementing bone scale changes the pose contract (`float[6]`) across MobRenderer/BossSubPart — deliberately not attempted this round.
2. **`fx` objects (24 files)** still have no runtime consumer (studio-side VFX bindings).
3. **`strata.flora.v1` has no runtime consumer by design** (see §1); no adapter exists.
4. **Placement anchors sample the ANALYTIC terrain height** (`exactHeightAt`), not the voxelized surface — REQUIRED for chunk-order-independent deterministic stamping of multi-chunk assets. The analytic/voxel deviation (detail noise, caves) is absorbed by the flora footing (extends authored cells ≤12 to real solids; measured 0 floating contacts in every scenario); the accepted trade-off is that a base can bury into the hillside on the uphill side (R8 behaviour, unchanged).
5. **GLGate exits 1 with exactly 1 GL debug error (`GL_INVALID_VALUE in glDrawArrays`)** — proven pre-existing by an identical baseline A/B run (`work/round9/commitC/glgate_baseline_ab.txt` vs `glgate_final.txt`: both 17 passed / 0 failed / GL errors 1, llvmpipe). No GL code was touched this round.
6. **Spatial overlay** is delivered as the text/JSON report + `/spatial` command + the existing GenProvenance hover tags, not a new GL overlay (the sandbox has no GPU display; every render would be llvmpipe-diagnostic — the coordinate reports are exact where an overlay would be approximate).
7. **The DesignBridge Studio bundle in `upload/` is untouched**; the placement-emitting exporter is a vendored patched copy (`scripts/round9/studio_patch/`) with the provenance documented. Shipped tree JSONs are NOT regenerated — they intentionally stay legacy-fallback assets (reported as such).
8. Block 209 (`abyssal_seabed_rock`) still needs a dedicated DesignBridge texture export (R8 dependency, unchanged).
9. **Harness law:** `HeadlessTest` must run from the repo ROOT (see §0 incident) — from `blockforge/` its g7.1 check writes the real save.

---

## 10. Commit hashes and rollback commands

```
857653e  ROUND 9 baseline: verified Round 8 final state (content == R8 HEAD 42834c8)
afca02b  ROUND 9 COMMIT A: strata.structure.v1 contract enforcement at parse time
e8b5a6d  ROUND 9 COMMIT B: strata.placement.v1 metadata + boxmodel fidelity (sockets/units/validation)
6699ea5  ROUND 9 COMMIT C: anchor-correct placement + editor Euler order + /spatial diagnostics
42ca3e3  ROUND 9 fixtures: Fixtures A-F conformance in HeadlessTest + battery contract updates
```

```bash
cd /home/z/my-project
git revert 42ca3e3      # removes the conformance fixtures + battery expectation updates
git revert 6699ea5      # removes anchor-correct placement, Euler-order fix, /spatial command
git revert e8b5a6d      # removes placement metadata parsing + boxmodel sockets/units/validation
git revert afca02b      # removes strict structure adapter (format/bounds/numeric checks)
# 857653e = the complete pre-fix state (each revert is independent and clean)
```

**Definition of done, restated:** the JSON is the source of truth for asset geometry and authored placement information, and the game reconstructs and places that geometry without silently changing its intended space — proven at coordinate level: JSON cells == parsed cells == transformed cells == world cells (0 wrong / 0 missing / 0 extra on the production tree), FK == editor math to 0.0, empty space stays empty (fixtures B/C + 4.8–43 % measured bbox fill), authored contact metadata drives terrain alignment (Fixture F), and every default, fallback, or rejection is observable in stderr, the load summary, and `/spatial`.
