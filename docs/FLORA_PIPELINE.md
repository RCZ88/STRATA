# FLORA PIPELINE — the authoritative per-asset-class answer (POST-R10)

**Question this document answers:** what is the ACTUAL intended production
pipeline for every tree, plant and small-flora asset, what is tested, and
what is genuinely unfinished? Written for the POST-R10 integration round;
supersedes the one-line treatment in ROUND9_SPATIAL_FIDELITY_REPORT.md §1.

---

## 1. The three asset classes and their intended pipelines

| Class | Authoring track (Studio) | Export format | Game runtime consumer | Status |
|---|---|---|---|---|
| **Trees & large flora** (17 `tree_*` + 3 `flora_*` structures) | **Structure track** (`structurebridge.py`, the buildings/flora cell compiler) | `strata.structure.v1` (cells + `strata.placement.v1`) | `StructureLoader` strict adapter → `RegionFlora.stampOne` (authored anchor) → `stampFlora` footing | **TESTED END-TO-END** (see §2) |
| **Small flora / ground props** (44-entry `DesignBridge.FLORA_PROP_MODELS` table: 6 saplings `_s` + growth stages `_2`/`_3`) | **Model/prop track** (`designbridge.py` model/bone/box DSL) | `designbridge.boxmodel.v1` | block 241 `flora_prop` carrier (6-bit shape slot = variant) → `DesignBridge.FLORA_PROP_MODELS[variant]` → boxmodel render path | **44/44 present and TESTED** (the 10 missing stage models were NEWLY AUTHORED in ROUND 11 — see §4) |
| **Organic meshes** (`strata.flora.v1`) | **Flora track** (`florabridge.py` — trunks/roots/branches/canopies as real triangles; Studio preview/export wired in ROUND 11 COMMIT 1) | `strata.flora.v1` JSON + STL/OBJ/preview | **ROUND 11 COMMIT 2: `bf.gfx.FloraMesh`** — deterministic in-engine rebuild of the exported grammar, carrier variants 44..63, same 13-float kit contract as boxmodel props, species wired into the S1/S2/S4 groundcover plans | **TESTED END-TO-END** (authoring → compile → preview → export → load → worldgen → render; see §3) |

**Why trees are structures, not flora meshes:** the in-game trees are voxel
cell assets by design — `strata.structure.v1` is the only format the world
generator can stamp into chunk data (one cell = one block with material,
form, orientation, cladding, crack and light channels; the packed record is
locked with the engine). The flora track exists in the Studio for ORGANIC
mesh work (triangles, not cells); its output has no voxelizer in the
supplied Studio material, so no flora-authored mesh can become a game tree
without a new conversion step (see §4-outstanding).

## 2. Trees→structures: the conversion that IS tested (not pretended)

The shipped trees are structure assets and are verified as structure
assets at every level — with the placement metadata now AUTHORED by the
real compiler (POST-R10 COMMIT 1/2):

1. **Compiler validation** — all 32 structures re-authored through
   `designbridge/structurebridge.py reauthor`: every material id, cell
   bound and packed channel re-derived through the locked bit layout;
   placement block emitted by `authored_placement()` (anchor = densest
   column with the LOCKED tie-break, groundPlaneY=0, contact = band
   footprint). `--check` passes 32/32; per-file diff is placement-only.
2. **Studio↔Engine parity** — `scripts/round10/run_parity.sh`: all 32
   structure JSONs IDENTICAL to the reference parse (cells, occupied
   bounds, materials, AND the full placement block: schema, anchor, ground
   plane, every contact column, trunk fallback, footing band).
3. **Worldgen identity A/B** — `scripts/round10/run_placement_ab.sh`:
   legacy-fallback JSONs vs compiler-authored JSONs produce SHA-256
   IDENTICAL worlds (81 chunks, 1.3-1.4M voxels, seeds 1337/90210/424242).
   Authoring the placement changed zero behaviour — it made the inference
   explicit.
4. **Cell-exact E2E** — `scripts/round9/Round9E2E.java`: a production tree
   stamped through the real `stampFlora` path equals the JSON cells exactly
   (0 wrong / 0 missing / 0 extra, contacts grounded).
5. **Scenario checks** — HeadlessTest g5.5 (ZERO floating trunks), R8
   scenario suite (components 1/1/1/1, floaters 0/0) — green in the final
   1458/0 run.

**This proves the tree→structure pipeline. For `strata.flora.v1` organic
meshes, ROUND 11 added the separate consumer documented in §3 — trees stay
structures by design.**

## 3. The flora MESH track (strata.flora.v1) — CLOSED IN ROUND 11

The ROUND 7B gap (Studio flora preview/export not wired) was fixed in
ROUND 11 COMMIT 1 (+1b): `studio/payload.py::mesh_payload` shows the
compiler's own triangles grouped per part; `compile_bridge.py::export_artifacts`
exports `strata.flora.v1` JSON + STL + OBJ + preview PNG through florabridge
(flora is never routed through the prop exporter); thumbnails render through
the same builder; errors name the asset and the failing stage
(`scripts/round11/studio_flora_check.py` — 16/16).

ROUND 11 COMMIT 2 closed the game-side gap with the **deterministic rebuild**
approach (`bf.gfx.FloraMesh`): the exported `strata.flora.v1` JSON is the
GRAMMAR (parts + authored params + seed), and the engine rebuilds the SAME
mesh function-for-function from it — md5-seeded value noise, centripetal
catmull, parallel-transported tubes, fbm-displaced blobs, including the
compiler's documented quirks. The loader REFUSES an asset whose rebuild
does not match the export's own `triangles` count, whose verdicts say FAIL,
or whose px_per_m is not the locked 16. Parity is proven per asset against
`resources/flora/_reference/<key>.json` dumps produced by the REAL Python
build (triangles, occupied bounds, per-part ranges, sampled vertices and
colours — HeadlessTest `r11 flora:*`, 64 checks). Species ride block 241's
remaining 6-bit shape-variant band (44..63; the boxmodel band 0..43 is
bit-identical) and render through the same chunk-kit path as boxmodel props
(authored geometry, 16 px = 1 m, carrier-block centre anchor, kit yaw).
Four production species ship and SPAWN through their groundcover plans:
`flora_grove_duskcap_fern` (S1), `flora_ashen_bloomthorn_shrub` +
`flora_cedar_refinery_stand` (S2), `flora_cap_shelf_mosslet` (S4).

**Authoring contract for game-bound flora documents:** bind a part's material
ON THE PART HEADER LINE (`trunk stub material=stem`). The flora compiler
resolves the build colour from the header binding at parse time; an indented
`material=` records the param in the export but does NOT tint the Studio build
(supplied-compiler behaviour, kept for parity). Header bindings keep the Studio
build, the exported JSON and the engine rebuild in exact agreement.

## 4. Small flora / ground props — CLOSED IN ROUND 11

`DesignBridge.FLORA_PROP_MODELS` (DesignBridge.java:101+) names 44 variant
rigs; block 241 carries the variant in its 6-bit shape slot.

- **Present (34 through ROUND 10)**: all 6 saplings `*_s`, all
calciform/litho/flora `_2`/`_3` growth stages that existed as
`boxmodels/*.json`. They load through the same boxmodel adapter as every
other rig and are covered by the parity gate (IDENTICAL) plus the gfix
atlas/labels checks (HeadlessTest).
- **The 10 formerly missing stage models were CLOSED IN ROUND 11 COMMIT 3**:
`litho_slag_dendrite_spire_2/_3`, `litho_siphon_glass_chimney_2/_3`,
`anomaly_prism_lattice_arbor_2/_3`, `litho_resonant_tuning_spire_2/_3`,
`flora_conduit_mycelium_column_2/_3`. Their original authoring sources
DO NOT EXIST anywhere in the project (re-verified by filesystem walk +
repo grep this round), so they are **NEWLY AUTHORED replacements** — not
restored originals — compiled through the real `designbridge.py`
model grammar (`scripts/round11/assets/boxmodels/*.model`, all check/build
PASS), shipped under both `_2`/`_3` keys per the ground-species convention
(byte-identical pair, like every existing pair), each with a
`strata.materials.v1` sidecar binding its colours to the BASE SPECIES'
textures so the juvenile reads as the same lifeform as its landmark
structure. Manifest 248 -> 258; parity gate green; HeadlessTest locks
loading, layer resolution, pair geometry and carrier-band routing.

## 5. Outstanding (explicit, none silently dropped)

1. ~~10 missing flora stage models~~ — **CLOSED ROUND 11** (newly authored,
   see §4).
2. ~~Studio flora preview/export integration~~ — **CLOSED ROUND 11 COMMIT 1**
   (see §3).
3. ~~Flora mesh runtime consumer~~ — **CLOSED ROUND 11 COMMIT 2** (`FloraMesh`,
   see §3). A mesh-to-structure VOXELIZER remains deliberately unbuilt: trees
   continue as structure cell assets (the tested path); organic mesh species
   ride the carrier band instead. Building a voxelizer would be a new
   subsystem for no current asset need.
4. Dedicated weapon textures (POST-R10 S5 finding, unchanged): all 49 weapon
   rigs borrow block textures via the palette — an art-production task,
   deliberately not fabricated.

*Reproduction: the flora-track gates are `scripts/round11/studio_flora_check.py`
(Studio pipeline, 16/16), `scripts/round11/gen_flora_assets.py` (compiler
exports + `_reference` dumps), HeadlessTest `r11 flora:*` / `r11 stage models:*`
(engine side, 68 checks), the GLGate flora phase (in-game render proof), the
structure-track gates `scripts/round10/run_parity.sh` +
`scripts/round10/run_placement_ab.sh` + `scripts/round9/Round9E2E.java`, and
HeadlessTest g5.5.*
