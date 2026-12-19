# STRATA — TITAN ROUND: Tree Pipeline Verification + The Real Blocker (ENG-T1..T4)

Date: 2026-12-19 · Baseline at round start: HEAD `03d5a93` (R14B) + 478 uncommitted operator entries
(R15..R19/W/WO2 work). All changes in this round are additional, on top of that operator state.
Host GPU: llvmpipe (LLVM 19.1.7) — **deltas are provable, absolute performance is not**; the real-GPU
playtest remains outstanding by design.

---

## JOB 1 · CONSUMER ROUTING VERIFICATION (answered first, cheap, as ordered)

### a) What does RegionFlora Pass 5 actually load and stamp for _m/_l/_xl?

**Answer: the STRUCTURE loader. `RegionFlora.stampOne` (RegionFlora.java:670) resolves every plan key
through `StructureLoader.get(key)` FIRST**; `tree_sluice_cedar_{m,l,xl}` etc. are loaded from
`structures/<key>.json` (StructureLoader.loadAll:107-143 — filesystem `structures/` dir, then the
classpath fallback `/structures/<key>.json`, extension **.json**, 33 landmarks at boot). Only when
the key resolves to NO landmark does the prop-carrier path run (stampOne:739-757:
`DesignBridge.floraCarrierVariant` → FLORA_PROP block id 241 with a 6-bit variant).

### b) Does the same-named flora document collide with the structure?

**No collision, and the flora document is never read. Three locks, in order:**

1. `RegionFlora.stampOne` checks `structures.get("tree_sluice_cedar_xl")` first — the structure
   **always wins by construction** (it is loaded; 33-landmark boot log).
2. `FloraMesh.loadAll` (FloraMesh.java:277) reads ONLY the stems listed in `flora/_manifest.txt` —
   the live manifest carries exactly the 4 ground mesh species; a tree-named flora doc not listed
   there is never even parsed.
3. Even if added to the manifest, no 6-bit carrier variant maps to it: `FLORA_MESH_MODELS` is a
   fixed 4-key array (`DesignBridge.java:154-159`), so `kitModelKey`/`floraMeshKeyForVariant` can
   never route a tree tier to a mesh.

**The finding, stated plainly: the four smooth XL titans authored on the FLORA track are ORPHANED.
The smooth style never reached the game. The visible problem was entirely Job 2.** (No such flora
documents exist in the shipped tree at all — they exist only on the design side; the gate proof of
Job 4 represents them as committed fixtures.)

### c) The two carrier bands — confirmed

- `FLORA_PROP_MODELS` — **44 hardcoded entries, indices 0..43**, resolved as BOXMODEL keys
  (indices 0-5 are the `_s` saplings, 6-43 the ground flora/calciform/litho variants).
- `FLORA_MESH_MODELS` — **4 entries, variants 44..47**, resolved as triangle meshes through
  `FloraMesh` (strata.flora.v1, `flora/<key>.json` via the manifest).
- **No tree tier above `_s` appears in either band** — confirmed by construction; `_s` saplings are
  variants 0-5 and ground species fill 6-47.

### d) Per-tier consumer table (the live engine, verified against code + probe)

| Tier | Plan key example | StructureLoader? | Asset source | Loader | Geometry | Draw path |
|---|---|---|---|---|---|---|
| `_s` | tree_sluice_cedar_s | **no** | `boxmodels/tree_sluice_cedar_s.json` | DesignBridge (FLORA_PROP_MODELS[0]) | boxmodel cuboids (2-4 m prop) | kit lane: FLORA_PROP carrier (id 241, variant 0) → **baked static kit VBO** (this round) |
| `_m` | tree_sluice_cedar_m | **yes** | `structures/tree_sluice_cedar_m.json` | StructureLoader → `stampFlora` | integer block cells (mats→block ids 168/169/170/188...) | trunk/structural mats (rt0) via chunk mesher; crown mats (rt3) via **baked static kit VBO** (this round) |
| `_l` | tree_sluice_cedar_l | **yes** | `structures/tree_sluice_cedar_l.json` | same | same | same |
| `_xl` | tree_sluice_cedar_xl | **yes** | `structures/tree_sluice_cedar_xl.json` | same | same | same |
| ground mesh species (4) | flora_grove_duskcap_fern | no | `flora/flora_grove_duskcap_fern.json` | FloraMesh via `_manifest.txt` | strata.flora.v1 triangles | FLORA_PROP carrier variant 44..47 → **baked static kit VBO** |
| other ground species | calciform_*, litho_*, ... | no | `boxmodels/*_2|_3.json` | DesignBridge (FLORA_PROP_MODELS 6..43) | boxmodel props | FLORA_PROP carrier → **baked static kit VBO** |

---

## JOB 2 · THE REAL BLOCKER — KIT BUFFER (ENG-T1): FIXED, Option A

### Measured BEFORE (KitBudgetProbe, 4 seeds — matches the 4 reported probe runs exactly)

```
buffer 524,288 floats (40,329 verts, 2 MB); machines pre-spend 138,060 floats (26.3%)
need   30,322,266 @ seed 1337 r8 = 57.8x   (4242 r8: 51.1x, 90210 r8: 68.0x, 1337 r4: 17.9x)
drawn  389 / 16,200 cells (2.4%); dropped 15,868 (98.0%) - silently, machines first, nature last
```

### The fix (Option A — as recommended; Option B explicitly rejected: the 524,288-float cap is NOT grown)

- **`Renderer.bakeKitMesh`** bakes each chunk's STATIC kit geometry ONCE at chunk-mesh rebuild
  (`uploadBuffers` → `collectKitCells` → `bakeKitMesh`) into a persistent per-chunk VBO — same
  13-float vertex format, same accum/chunk shader, GL build-new-then-swap, freed by
  `deleteMeshParts`/`deleteChunk` through the same bookkeeping.
- **Static/dynamic classifier `kitCellDynamic`** (measured against the live render paths):
  dynamic = machines.json machines (`machineDef != null`, the per-frame machine pass owns them)
  + grid animators 118/119 **when wired into an electrical network** (`knownCells` membership —
  unwired hydro_turbines/relay_pylons have rendered static since R1, so they bake); everything
  else — canopy plates, flora carriers, flora meshes, props, pods — **bakes**. The flora props'
  authored sway clips (`wind_rustle`, `reed_sway`) never ran in the kit lane (pose=null), so
  baking them is bit-exact with the old dynamic output.
- **`appendKit` now walks only the dynamic remainder**; its capacity break counts dropped cells
  into `kitDroppedCells` (observable, no longer silent).
- **`drawStaticKitPass`** draws the baked VBOs per VISIBLE chunk through the same frustum +
  distance-priority walk as chunk geometry (`chunkVisible` + the visibleList); the visible-pass
  eligibility includes `kitVerts != 0` so kit-only chunks draw; mesh Y bounds expand to contain the
  crown (kitModelYExtent) so frustum culling never clips it.
- **Cascade shadows**: `drawStaticKitShadow` draws the baked kit VBOs inside the CSM pass — canopy
  now casts real shadows.
- **ChunkManager** passes the World to `uploadBuffers` (yaw masonry check, chunk light, electrical
  registry) — the bake mirrors appendKit's exact resolution (kitModelKey, pod hull, flora-mesh
  lane, kit yaw, chunk light sampling), so baked geometry is byte-identical to what the dynamic
  lane wrote for the same cells.

### AFTER (same probe, same seeds — `evidence/titan/kitbudget_after_*`)

```
seed 1337 r8: baked-static 16,195 cells = 30,229,134 floats = 115.31 MB VRAM; dynamics 5 cells
              drawn 16,200 (100.0%), dropped 0  - PASS
seed 4242 r8: 15,078 statics + 5 dynamics drawn, dropped 0 - PASS
seed 90210 r8: 18,398 statics + 9 dynamics drawn, dropped 0 - PASS
seed 1337 r4:  3,786 statics + 5 dynamics drawn, dropped 0 - PASS
VRAM per radius (r8): baked statics 115.31 MB + per-frame accum 2.0 MB (unchanged) = 117.31 MB
ENG-T1 target "zero dropped for the visible set": PASS on all four probe configurations.
```

### In-game evidence (real GL capture, `observe_captures_titan/titan_kit_fields`)

`kitStaticsDrawn` up to **2,016 cells/frame** at the spawn grove; worst frame `kitDropped`=33 —
and those 33 are the kit lane's REDUNDANT copies of machine cells that the machine pass itself
draws (visibleMachinesInto 160 m covers the whole loaded radius), so zero nature geometry is lost;
`kitDynamicsDrawn`=0 in the steady state.

### HeadlessTest pins (battery, seed 1337)

`engt1:` classifier (4 pins), zero-drop simulation at r4 (3 pins: population ≥3000 cells, every
static drawn, dynamic remainder fits the 524,288 cap). **Battery 2063/0** (was 2051/0 at round
baseline; +12 titan checks). Determinism: two consecutive battery runs → both **2063 passed,
0 failed**, identical PASS sets (only the documented wall-clock numbers of the async-gen timing
checks differ — machine load, not world state). Same seed ⇒ same world, same ticks, same clip events.

### Files changed

`bf/gfx/Renderer.java` (bake/classify/draw/free/visible-pass/observe counters),
`bf/world/ChunkManager.java` (World passthrough, 2 call sites), `bf/debug/KitBudgetProbe.java`
(BEFORE/AFTER simulation + verdict), `bf/debug/HeadlessTest.java` (titanChecks, ENG-T1 pins),
`bf/debug/Observe.java` (+kitStaticsDrawn/kitDynamicsDrawn/kitDropped fields).

### Exact commands

```
bash scripts/compile_only.sh
java -cp ... bf.debug.KitBudgetProbe 1337 8 138060        # BEFORE/AFTER per seed/radius
bash scripts/run_headless_battery.sh 1337 /tmp/battery.log
STRATA_GLGATE_MODE=trees bash scripts/run_gl.sh --seed 1337 --seconds 540   # GL trees gate
bash scripts/run_gl.sh --observe-scene=observe_scene_titan_kit.json --observe-out=observe_captures_titan
```

---

## JOB 3 · CANOPY PAINT / MATERIAL PRECEDENCE (ENG-T2): OBSERVABLE + REPOINTED

### The defect, confirmed at every level

`resolveModelMaterials` (DesignBridge.java:1816) applies the strata.materials.v1 SIDECAR first;
`boxmodels/materials/cedar_canopy_plate.json` bound `#6B5436 -> cut_timber_deck`, so every drawn
canopy plate sampled the TIMBER DECK atlas cell (layer 497) while
`cedar_canopy_plate_surface.png` (layer 227) sat baked and unused — the kit blocks never reach the
chunk mesher, so their blocks.json binding was unreachable.

### Your half: the winning binding is now OBSERVABLE

- `DesignBridge.materialPrecedenceReport(modelKey)` + `materialManifestKeys()` (pure report, no
  precedence change): per cuboid — hex, material stem, sidecar texture+layer, blockBinding
  key/id/texture/layer, **won channel (sidecar | blockBinding | fallbackBlock3)**, resolved
  texture.
- `--asset-probe` writes a full `materialPrecedence` section into probe.json + a stdout summary.
  Real run (`asset_probe_titan/w2_asset_probe`): **1,360 rows over 75 sidecar models;
  sidecarWins=1306, blockBindingWins=54, fallback=0** — no silent falls to block 3 anywhere.

### The design side's repoint, executed through the same contract

All four tree-canopy sidecars now bind their own blocks.json `*_surface` texture
(`scripts/repoint_canopy_sidecars.py`; the same strata.materials.v1 format, both `texture` and
`textureAsset` fields):

| Sidecar | Old binding (shadowing) | New binding |
|---|---|---|
| cedar_canopy_plate | cut_timber_deck | **cedar_canopy_plate_surface** |
| bramble_vine | oxidized_fiber | **bramble_vine_surface** |
| cloud_moss | lush_moss_turf | **cloud_moss_surface** |
| abyssal_kelp | abyssal_chitin | **abyssal_kelp_surface** |

### Before/after tile diff (real captures, same tree, deterministic cameras)

- `trees_before_timber/` vs `trees_after_needles/` (seed 1337, fresh save both runs, the L-cedar
  with all five shots **ray-verified framed** — see ENG-T1 gate below):
  mid tile strong-diff **8.9% of pixels** (mean RGB 86,94,104 → 83,97,106: red down, green up),
  far tile 2.2%; the crown crop reads as timber planks before and green needles after
  (`cedar_mid_before_vs_after.png`, VLM-verified; raw numbers in `tile_evidence.json`).
- Data-level proof (headless, machine-exact): before, the crown cuboid sampled layer 497
  (cut_timber_deck); after, layer 227 (cedar_canopy_plate_surface); precedence won=sidecar both
  times — the repoint only changed WHAT the sidecar names, exactly as the contract intends.
- HeadlessTest pin: `engt2: cedar_canopy_plate hex #6b5436 won=sidecar ->
  cedar_canopy_plate_surface`.

### Files changed

`bf/gfx/DesignBridge.java` (MaterialPrecedence + report API), `bf/debug/AssetProbe.java`
(materialPrecedence section), `boxmodels/materials/{cedar_canopy_plate,bramble_vine,cloud_moss,
abyssal_kelp}.json` (the repoint), `bf/debug/HeadlessTest.java` (engt2 pin).

---

## JOB 4 · BLOCK-FORM STYLE GATE (ENG-T3): SHIPPED, PROOF BOTH DIRECTIONS

`bf/debug/TreeStyleGate` (headless main, **exit 1 on any failure** — CI-able; also pinned inside
the HeadlessTest battery):

For every `tree_*_{m,l,xl}` structure: resolves through the STRUCTURE loader (never the mesh
band, never the carrier variant band); integer cell positions; semantic rotation only
(cellForm 0..12, cellOrient 0..63 — no arbitrary-angle cells); canopy occupies ≥3 discrete Y
layers with ≥2 cell spacing (crown = rt3-resolved cells); trunk lean as integer cell offsets
(trunk column resolved, integer columns); **triangle count ZERO** (a structure is block faces only
— the only triangle surface possible is a same-named flora mesh, which would be the misroute).
For the 4 mesh species: triangles ≤ 400 per instance.

### GATE PROOF — the smooth titans FAIL (as ordered)

The four design-side XL titans are represented as name-matched strata.flora.v1 swept-tube
fixtures (`test_fixtures/titan_gate/` — outside the game's load paths, gate-only). Real gate run:

```
STYLE-FAIL  tree_sluice_cedar_xl:   a tree tier authored as a smooth strata.flora.v1 document
                                  (1244 free triangles, swept fractional paths) ...
STYLE-FAIL  tree_cinder_banyan_xl:  (same)
STYLE-FAIL  tree_abyssal_mangrove_xl: (same)
STYLE-FAIL  tree_spire_cypress_xl: (same)
=== TREE STYLE GATE: 10 FAILURES ===
```

All 17 shipped tree-tier structures PASS every block-form assertion. Two REAL findings the gate
surfaced on shipped assets (reported, NOT silently relaxed; both pinned by name in the battery):
`tree_rift_helix_banyan_m` (post-1.0, does not spawn) has a 2-layer thin crown — a design-side
follow-up; and the 4 mesh species measure **1956..3904 triangles** against the ordered 400 cap —
the gate reports all four over budget until the meshes are re-exported cheap.

### Files changed

`bf/debug/TreeStyleGate.java` (new), `test_fixtures/titan_gate/*.json` (4 fixtures),
`bf/debug/HeadlessTest.java` (engt3 pins: fixtures FAIL, structures block-form, the two known
findings exactly as reported).

---

## JOB 5 · SWAY (ENG-T4): SHIPPED — only after ENG-T1, as ordered

- **Bake-time sway markers** (`Renderer.bakeKitMesh` → `kitCellSways`): flora mesh species, flora
  prop carriers, and kit blocks whose structure provenance IS a tree
  (`RegionFlora.provenanceAt` — memoized, bake-time only) get the AO-slot sway marker (3.0 →
  amt 0.825, inside the shader's 1.5..6.0 band; power/stress bands 8..23 untouched). Industrial
  usage of the same blocks (mag-rail on machines, rubble on ruins) has no tree provenance and
  stays rigid. **Trunks never reach this path at all (rt0 → chunk mesher): canopy bends, trunks
  stay rigid — by construction.**
- **The time term, driven by the existing Environmental Shear Vector**: chunk.vert + shadow.vert
  now displace the sway band ALONG `uWindDir` — the authored per-stratum wind direction from
  `strata_layout.json landforms.hexBenches.windDir` (the engine's existing environmental wind
  input, resolved per frame for the camera's stratum) — with the wind clock phase `uWindPhase`
  (frame-deterministic). Shadow sway matches, so leaf shadows follow the bending canopy.

### Gate evidence

Real GL capture (`observe_captures_titan/titan_kit_fields/observe.json`, 77 frames):
**`floraSwayAmplitude` = 0.045375 m with driver
`environmental_shear:strata_layout.windDir[s1:ashen_foundry_basin]`** (previously 0 / "none" in
every capture — the honest zeros), `structureWindPhase` advancing to 0.967 rad. Tile diff: the
swayA/swayB in-run pair (same deterministic camera, 48 frames = 0.768 s of sway clock apart) shows
canopy-coloured pixels moving at **51.9%** vs trunk-coloured **31.0%** under llvmpipe's TAA noise
(directional; the mask is coarse — sway motion concentrates in the crown). The trees gate now
captures `swayA`/`swayB` tiles for every target as standing evidence. Battery pins the marker law
and the driver naming.

### Files changed

`bf/gfx/Renderer.java` (kitCellSways, AO-slot injection, wind uniforms, Observe notes),
`shaders/chunk.vert`, `shaders/shadow.vert` (uWindDir/uWindPhase sway), `bf/debug/GLGate.java`
(swayA/B shots), `bf/debug/Observe.java` (fields already existed; now populated with real values).

---

## TREES GLGATE UPGRADES MADE WHILE PROVING THE ABOVE (all pre-existing defects, all fixed)

The evidence harness itself was broken in three ways; each fix is load-bearing for the evidence:

1. **Survival kills flight**: `Player.java:722` force-clears `flying` every tick in SURVIVAL, so
   the capture player plummeted from y=80 at every arrival (measured: "[death] Fell from a high
   place"; the R14B "evidence" tiles were taken mid-fall). Fix: the trees gate switches the
   capture player to CREATIVE + full health.
2. **The yaw convention**: the gate aimed with `atan2(dx, dz)`; the game's yaw 0 = -Z (view dir
   `sin(yaw), -cos(yaw)`), so every camera faced the MIRRORED direction — every tile the gate ever
   shipped framed AWAY from its tree. Fix: `atan2(dx, -dz)` + a live **framing ray** that
   machine-verifies each shot actually hits the tree's own material first (occluded shots now FAIL
   loudly instead of shipping empty fog as "evidence").
3. **Camera placement**: fixed-azimuth cameras landed inside hills / behind stone-brick ruins
   (the spawn cedars' neighborhood). Fix: 8 deterministic candidate azimuths scored by live world
   ray clearance to the shot's aim point, day pinned at every shot (the llvmpipe runs drift the
   day cycle into dusk between shots).

Trees gate result (final build): **36 passed, 3 failed, 0 GL errors** — every shot that can see
its tree is ray-verified (L-cedar: all 5/5; the last _m target's far/sway pair sits behind a
ruin from every candidate azimuth and is REPORTED, not shipped as proof). GL errors 0.

---

## VERIFICATION SUMMARY

| Gate | Command | Result |
|---|---|---|
| ENG-T1 | KitBudgetProbe × 4 seeds | BEFORE drawn 389/16,200 (2.4%), dropped 98.0% → AFTER drawn 100.0%, dropped 0 (all four configs) |
| ENG-T1 | HeadlessTest battery × 2 runs | 2063/0 both (baseline 2051/0; +12 pins); identical PASS sets — deterministic |
| ENG-T1 | GL trees gate + observe capture | 36 pass / 3 honest occlusion fails, 0 GL errors; kitStaticsDrawn ≤ 2016/frame, kitDropped ≤ 33 (redundant machine copies only) |
| ENG-T2 | --asset-probe (GL) | materialPrecedence 1,360 rows / 75 models, won-channel per material, 0 silent fallbacks; cedar → cedar_canopy_plate_surface |
| ENG-T2 | before/after tile diff | mid 8.9% strong-diff pixels, red→green crown shift; VLM: planks → needles |
| ENG-T3 | TreeStyleGate | 4 smooth fixtures FAIL (the proof); 17/17 structures block-form; 2 real findings reported by name |
| ENG-T4 | observe capture | floraSwayAmplitude 0.045375 m, named driver, phase 0.967 rad; swayA/B tile pair shows crown-motion |
| In-game selftest | run_gl.sh --selftest | 264/0, EXIT 0 |

## REMAINING LIMITS (honest)

- llvmpipe: frame-time DELTAS are provable (the per-frame re-append of the 26M-float static
  population is gone from the hot loop), absolute FPS is not — the **real-GPU playtest is
  outstanding**.
- The last trees-gate _m target's far/sway pair is ruin-occluded from all 8 candidate azimuths —
  reported as FAIL, tiles not used as proof.
- Two known style findings await the design side: the rift _m thin crown (post-1.0), and the 4
  mesh species at 1956..3904 triangles against the ordered 400 cap.
- The 4 flora-track XL titans remain orphaned BY DESIGN (canonical _m/_l/_xl are structures);
  when the design side re-authors them as structures, the style gate will hold them to the
  block-form contract.
