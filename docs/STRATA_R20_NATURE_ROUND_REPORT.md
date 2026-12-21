# STRATA R20.2 — NATURE ROUTING, THE FOUR TITANS, FX/SFX v2

Date: 2026-12-19 · Directive: "correctly load, stamp, render, showcase, and optimize Strata
nature assets per the 2026.12.19-2 block-form tree correction and 2026.12.19-4 VFX/SFX v2 spec"
· Baseline at round start: HEAD cc433de (ENG-TITAN) + battery 2063/0.

**CRITICAL PROVENANCE — read first:** the studio folders named in the directive
(`round_2026_12_19_2_titans_blockform/`, `float_props/`, the `strata.vfx.v2`/`strata.sfx.v2`
banks, `GATE_REPORT_DB_T1_T6.md`, `GATE_REPORT_V2.md`) were **NOT delivered to this sandbox**
(checked upload/, download/, the whole repo). Everything below is built from the prompt's
INLINE specs to the exact numbers, ENGINE-AUTHORED where the studio files are missing, and
clearly marked. When the real studio files arrive they replace the stand-ins **drop-in** —
same keys, same strata.structure.v1 + strata.placement.v1 contract; the boot validation and
the gates verify them. Also: the `tools/jdk-21.0.13.1+2` toolchain was re-fetched (the
recycle wiped it; the exact pinned build).

---

# STEP 1 — THE ENGINE AUDIT (asked first; every answer measured, not assumed)

## 1.1 How `.structure.json` stamps are placed and mapped to numeric block IDs

- **Load:** `StructureLoader.loadAll` reads the filesystem `structures/*.json` first, then the
  classpath `/structures/<key>.json` for the `ALL_STRUCTURE_KEYS` list (now 34 keys + the
  procedural hydro_substation). Every template passes the strict `strata.structure.v1`
  adapter; contract violations REJECT the whole template with a categorized reason.
- **Material → block ID:** each `materials[]` entry resolves in order:
  `texture` stem → `AssetRegistry.blockKeyForTexture` (alias table, identity fallback) →
  `Blocks.idOf`; then the `ALIAS_MAP` (basalt→monolith_plating, timber→worn_timber_beam, …);
  then a direct block-key read. **Unresolved = CONTRACT VIOLATION → REJECT** (Rule 19: never
  default, never block-35).
- **Packed cell record:** mat bits 0-15, form 16-21 (Core-12 forms 0..14, cells use 0..12),
  orient 22-29 (semantic only), crack 49-50, **light 51-54 (authored emissive 0-15)**.
- **Placement:** `strata.placement.v1` — authored `anchor` (the trunk column), `groundPlaneY`
  (sinks the asset), `contact` (the authored rooting band). `RegionFlora.stampOne` places by
  authored anchor (`origin = anchorCell − anchorLocal`), grounds on the anchor column's
  terrain, cliff-rejects slope > 12, and stamps through `stampFlora → stampIntersection
  (floraMode)` which roots the bottom contact band down through air/**water**/ground-cover to
  solid (v5.9.1 terrain law: the terrain is never modified for a tree).

## 1.2 The 4 FLORA_MESH species (variants 44..47) — engine-measured, exact

Layout law: **13 floats/vertex × 3 verts = 39 floats/triangle** (`FloraMesh.floatNeed()`),
hard cap per the 2026.12.19-4 routing law: **400 tris / 15,600 floats per instance**.

| Variant | Species | Engine-measured tris | Floats (×39) | Over cap? | Verdict |
|---|---|---|---|---|---|
| 44 | flora_grove_duskcap_fern | **3,146** | 122,694 | 7.9× | **CONVERT → boxmodel prop** (9 cubes / **108 tris**) |
| 45 | flora_ashen_bloomthorn_shrub | **3,904** | 152,256 | 9.8× | **CONVERT → boxmodel prop** (9 cubes / **108 tris**) |
| 46 | flora_cap_shelf_mosslet | **1,956** | 76,284 | 4.9× | **CONVERT → boxmodel prop** (6 cubes / **72 tris**) |
| 47 | flora_cedar_refinery_stand | **3,528** | 137,592 | 8.8× | **CONVERT → boxmodel prop** (10 cubes / **120 tris**) |

The duskcap_fern measures **exactly the studio-reported 3,146 tris / 122,694 floats / 39
floats-per-tri** — the studio and engine measurements agree. ALL FOUR are over cap. Per the
law ("do NOT decimate organic meshes down to 400 tris") all four were **converted to boxmodel
props**; the organic docs retired to `flora/_retired_mesh/` (kept for the design side, never
boot-parsed); `FloraMesh.loadAll` now **refuses** any manifest stem over cap with a
categorized ASSET error, and refuses any retired-19-1 landmark name on the flora track with a
SYSTEM error.

## 1.3 Mesher capabilities

- **Hidden-face culling:** YES — `Mesher` culls faces against `Blocks.occluder` neighbors;
  tree blocks are stamped into chunks as real blocks (`setBlockRaw`), so touching internal
  faces between adjacent tree cells are culled by construction; block trees are NEVER
  individual cube draw calls or smooth GLB titans (the kit Option-A bake from ENG-T1 draws
  the renderType-3 canopy cells as ONE baked VBO per chunk).
- **Hollow interiors:** YES — the occupied bounding box vs the declared size are separate;
  empty space inside an asset is part of the contract and survives parsing (no filling). S3's
  HOLLOW COURT is pinned cell-empty by the battery (`r20HollowCourtIntact`).
- **Water-level stamping:** NOW YES — new authored `placement.waterline` field +
  `RegionFlora` open-water gate (below). Before this round every tree anchored to DRY ground
  height only.
- **Emissive foliage/conduits:** YES at three levels — (a) emissive blocks
  (`Blocks.emissive`, e.g. `arc_conduit_core` 155 light 15, `sea_lantern` 68 light 15) give
  the light engine real emitters from block ids; (b) the authored per-cell light channel
  (bits 51-54) is extracted at load and observable (1,176 lit cells boot-printed, was 1,044);
  (c) the kit renderer's emissive boost reads `Blocks.emissive` per drawn block.

## 1.4 Post-1.0 gating of the rift family — CONFIRMED

`region_flora.json` stratum 5 ("Rift Strata") carries `postRelease=true` → `hasPlan(5)==false`
→ `tree_rift_helix_banyan_{m,l,xl}` never spawn in 1.0 worldgen (the `_s` sapling is
additionally TODO(bible)-gated). The structures stay LOADABLE (templates) and S4 is viewable
**only** through the new Nature Showcase. Pinned by the battery
("S4's stratum stays postRelease-gated").

## 1.5 Additional audit answers

- **structurebridge.py parity:** the in-repo `designbridge/structurebridge.py` is the **19-2
  line** (Core-12 forms locked 2026-11-27; writes exactly the packed record the loader
  validates; carries the re-author path for strata.structure.v1). No 19-3 "fullform" markers
  exist here — the un-shipped 19-3 branch noted in 19-4 lives on the studio side; parity
  holds by contract (the loader's strict parse + the boot/style gates verify any re-export).
- **`float_props/`:** NOT delivered → 0 model-track float props placed; the showcase and the
  report say so honestly (drop-in later through the boxmodel manifest).
- **Name collisions:** the same-named flora-vs-structure collision is now IMPOSSIBLE by
  contract — `FloraMesh.loadAll` refuses stems in `RETIRED_FLORA_TITANS` (all six XL
  landmark names), and the battery proves a retired name on the flora track is a SYSTEM
  error.

---

# THE IMPLEMENTATION

## 2.1 The four 2026.12.19-2 titans (S1-S4) — wired, gated, showcased

**Provenance:** the studio files were absent, so all four were authored in-repo by
`scripts/r20/generate_titans.py` (deterministic, sorted cells, exact-count assertions) to the
prompt's inline specs — declared size, cell count, material table, waterline, hollow court,
emissive conduits all EXACT. Engine-authored stand-ins; studio files replace them drop-in.

| Titan | Declared | Cells | Seed | Placed through | Special contract |
|---|---|---|---|---|---|
| S1 tree_sluice_cedar_xl | 24×28×24 | **772** | 1104 | stratum-1 canopy pass (replaces the 19-x 24×26×18/823, retired to `structures/retired/`) | mat table below; mag-rail sluice band |
| S2 tree_abyssal_mangrove_xl | 28×26×28 | **1,074** | 3304 | stratum-3 (abyss) — **open-water only** | `placement.waterline=8`; 14 biolum pods (sea_lantern 68, authored light 10) |
| S3 tree_conduit_strangler_xl | 26×30×26 | **1,571** | **3307** (the 18-3 swap preserves the seed) | **BOTH stratum-1/2 underShelf pools, weight 5** (canon `_xl 5%` cohort; the shipped 18-3 18×26×18/1,222 does not exist in this repo — nothing to retire) | **THE HOLLOW COURT** interior cell-empty; **4 glowing sap conduits** (arc_conduit_core 155, authored light 15, 112 lit cells) |
| S4 tree_rift_helix_banyan_xl | 31×31×31 | **2,179** | 6604 | **NOWHERE in 1.0** (stratum 5 postRelease) — showcase-only | twin-helix banyan; 6 shear crystals (light 12) |

**Sub-voxel form language (Studio parity):** the shipped landmarks carry ≥8% Core-12 forms
(the 19-x S1 measured 93.7%). The new titans were authored with the same semantic forms
(trunks/stilts/roots = natural_column 7, canopy = slab_half 1, canopy rims/kelp/vines =
plate_quarter 2, rails/flanges = girder 8) and measure **92.9-100% non-cube** — the
battery's `hotfix structures` parity pin passes at 34/34 landmarks.

**Material→block-ID tables (resolved at boot, pinned by the battery):**

| Species | mat | alias | texture | block id |
|---|---|---|---|---|
| S1 | 1,2 | bark / bark_shadow | buttress_cedar_log(_side) | **168** |
| S1 | 3,4 | needles / needle_shadow | cedar_canopy_plate | **169** |
| S1 | 5 | moss | bramble_vine | **170** |
| S1 | 6 | rail | mag_rail_plate | **188** |
| S2 | 1 | seabed | abyssal_chitin | 117 |
| S2 | 2 | hull | coolant_pipe | 177 |
| S2 | 3 | brass | brushed_brass | 123 |
| S2 | 4,5 | cyan / teal (kelp fronds) | abyssal_kelp | 182 |
| S2 | 6 | **biolum** | **sea_lantern** | **68** (light 15, emissive) |
| S3 | 1 | steel roots | coolant_pipe | 177 |
| S3 | 2 | copper lattice | conduit_trim | 140 |
| S3 | 3 | fungus shelves | bracket_fungus_plate | sidecar-resolved |
| S3 | 4 | concrete | cast_concrete_brut | 231 |
| S3 | 5 | **sap conduits** | **arc_conduit_core** | **155** (light 15, emissive) |
| S4 | 1 | obsidian helix | cinder_glass | 178 |
| S4 | 2 | brass webbing | brushed_brass | 123 |
| S4 | 3 | shear crystals | arc_conduit_core | 155 (authored light 12) |
| S4 | 4 | olive canopy | cedar_canopy_plate | 169 |
| S4 | 5 | ash | cooled_ingot | sidecar-resolved |
| S4 | 6 | cyan wisps | abyssal_kelp | 182 |
| S4 | 7 | silver drop-roots | cloud_moss | 187 |
| S4 | 8 | cedar core | buttress_cedar_log | 168 |

## 2.2 Open-water anchoring (S2) — the routing law with teeth

- `strata.placement.v1` gains the optional **`waterline`** field (validated 1..h-1; absent =
  legacy dry-ground placement, bit-identical behavior for every shipped asset).
- `RegionFlora.stampOne`: an asset with an authored waterline stamps **ONLY where the anchor
  column is open water deep enough for the authored stilt depth** (seabed ≤ surface −
  waterline; every sampled footprint corner wet), anchored `ay = surface − waterline` — the
  stilt arches submerge, the root flare lands at the waterline plane, and **dry/shallow
  candidates are rejected** exactly like cliff rejects. Gen-data only
  (`waterPlaneAt`/`exactHeightAt` — the flat-62 fallback matches the terrain flood law), so
  the verdict is deterministic and identical from every footprint chunk (the owner-pass law).
  `anchorCovers` provenance mirrors the new math.
- New observables: `RegionFlora.waterStamped()`; battery pins the wet/dry/dry-violation
  counts at seed 90210 and the anchored-stamp contract (`spawnAtAnchored`, below).
- **REAL BUG FOUND AND FIXED while proving this (R20.2-F1):** `StructureLoader.stampForChunk`
  dereferenced the NULL primary placement in the ~5% of regions that roll no primary landmark
  while a secondary waypost overlaps — **an NPE that crashed the whole decorate() pass** for
  chunks in those regions. Exposed by the stratum-3 sweep at region (−8,−8); fixed with the
  null-primary = no-overlap rule; the battery now generates that area on every run.

## 2.3 The strangler swap (S3)

The shipped 18-3 strangler XL (18×26×18, 1,222 cells, seed 3307) was **never in this repo**
(the strangler family shipped _s/_m/_l only). The swap landed as the spec's titan:
`tree_conduit_strangler_xl.json` (26×30×26, 1,571 cells, **seed 3307 preserved**) at exact
spec, registered in `ALL_STRUCTURE_KEYS` + both stratum-1/2 **underShelf pools at weight 5**
(the canon `_xl 5%` cohort) + the asset registry (bible line documents the 2026.12.19-2
swap). Honest note: adding a pool entry shifts the underShelf RNG stream (deterministically)
— the _s/_m/_l weights are untouched (30/35/15), and the battery pins the XL actually
stamping through the underShelf worldgen at seed 90210.

## 2.4 FLORA_MESH budget law + the conversions

- **Hard caps live in the engine:** `FloraMesh.INSTANCE_TRIANGLE_CAP = 400`,
  `INSTANCE_FLOAT_CAP = 15,600` (13×3×39), `budgetVerdict()` public for the battery.
- **The conversion:** 4 boxmodel props authored in the real vox contract
  (`designbridge.boxmodel.v1`, wind_rustle clips, palettes preserved from the retired
  organics) — duskcap fern **9 cubes/108 tris** with angled box fronds (the prompt's
  example), bloomthorn 9/108, mosslet 6/72, cedar stand 10/120. All ≤14 cubes (the model
  track's 6-14 box law) and far under cap.
- **Carrier stability:** the species keys keep **variants 44..47** (now through
  `FLORA_PROP_MODELS` — the boxmodel band), so stamped worlds, saved shapes and the
  region_flora RNG streams are unchanged; the organic band `FLORA_MESH_MODELS` is **empty**
  (band retired until under-cap organics ship; base moved 44→48 so future organics own
  48..63). `kitModelKey(241, 44)` → the converted fern prop — pinned.
- **The gate proves both directions:** the battery pins (a) the live band empty, (b) every
  retired organic still parses and **trips `budgetVerdict`** (1,956..3,904 > 400), (c) the 4
  converted species resolve as boxmodel props at 44..47 with 6..14 cuboids.

## 2.5 VFX/SFX v2 + the error taxonomy

**`strata.vfx.v2`** (`bf/gfx/NatureFx.java` + `resources/vfx/strata_nature_v2.vfx.json`,
engine-authored default bank; the studio bank drops in beside it): ambient effects
(leaves_fall, spores_drift, mist_floor) attach to the **deterministic tree provenance
anchors** near the camera (wet anchors pick mist+spores, dry ones leaves); impact effects
(chop_hit, rustle_burst) fire on **tree-material block breaks** (the chop routing:
168/169/170/177/178/182/117/123/140). v1 playback is untouched — v2 spawns through the one
additive `Particles.spawnNature` (same 2048-quad budget, same draw). Bank law: quads ≤256,
peak ≤512, cull ≤96 with **ASSET-error clamping**; parse failures are SYSTEM errors;
**det=PASS** — every emitter seeds from (bank seed, effect hash, anchor hash) and the
per-frame emission stream is a pure function of (seed, tick), pinned. Cull-radius
suspensions are counted (telemetry `cullSuspends`). **A block break on canopy/wood IS the
chop**: chips + slow leaf tail through the attack/tail envelope, plus the v2 chop SFX cue
**beside** the unchanged v1 break cue.

**`strata.sfx.v2`** (`bf/audio/SfxV2.java` + `resources/sfx/strata_nature_sfx_v2.sfx.json`):
recipe banks (kind/gain/attack/tail + 1..4 layers of sweep/clang/noise/tick) render through
**Synth's own primitives** (public thin delegates — one synthesis law, no second engine).
`Synth.rendersNatively` now answers false for v2 names, so the R18 parity law stays honest.
**Routing law for audio:** a v2 recipe claiming a live v1 cue's name is refused (SYSTEM
error) — v1 playback can never be shadowed. **det=PASS:** renders are byte-identical
(pinned); clipping telemetry counts clamped samples (0 on shipped gains, pinned).

**SYSTEM vs ASSET separation** (`bf/debug/ErrorLedger.java`): SYSTEM = missing/corrupt
stamp template, loader crash, unclosed/foreign-format bank, determinism-relevant misroutes
(a landmark name on the flora track, a v2 recipe shadowing a v1 cue). ASSET = missing
block-id mapping (unresolved material), over-budget FLORA_MESH species, over-budget VFX
entry, audio clipping. The **`/errors`** console command prints both lists + the FX/SFX
telemetry lines; the battery pins the lists separate (1/1, never interleaved).

## 2.6 The Nature Showcase

`/nature` (console) or `--nature-showcase` (boot flag; `STRATA_NATURE_MODE=N` for captures).
The scene (built at a BenchMode-style site 96 blocks +z of the player, chunks force-generated
first — never depends on the async manager): a **flat concrete plaza** (the y=0 display
ground plane) with a **10-deep water bay whose surface IS the S2 waterline plane**, S1 + S3 +
**S4 (POST-1.0, showcase-only — the only way it appears in a 1.0 world)** + **S2 anchored at
`waterline=8` over the bay** (stilts submerged, flare at the surface), the **4 converted
flora props on the plaza rim** (variants 44..47), and an honest **"float_props/: NOT
DELIVERED — 0 placed"** line. **The single display-mode switcher** (`/nature mode 0..3`):

| Mode | What renders |
|---|---|
| 0 LIT | the normal lit pass |
| 1 ORTHO SILHOUETTE | **orthographic projection sized to the studio 6 px/cell check** (view height = screenH/6 blocks) + the flat unlit albedo channel |
| 2 BLOCK IDS / EMISSIVES / COLLIDERS | the per-block layer channel + **yellow wireframe collider bounds per titan** + the HUD's material tables/emissive facts |
| 3 FX CULL RADII | **green wireframe cull boxes** at each emitter's radius + FX/SFX telemetry |

Telemetry (HUD panel + `Observe`): draws, quads live/peak, emitters, cullSuspends, impacts,
SFX recipes rendered/voices/peak/clipEvents, per-target specs, VFX/SFX bank states.

## 2.7 Chunk meshing + foliage motion (kept flat)

Tree blocks stamp directly into world chunks → the standard occluder-based hidden-face
culling applies (no per-cube draws, no smooth GLB); canopy sway stays **material/block-level
only** (the ENG-T4 law: rt0 trunks ride the chunk mesher and stay rigid; rt3 canopy cells
carry the AO-slot sway marker + `uWindDir`/`uWindPhase`); the converted props sway through
their authored `wind_rustle` clips on the presentation clock. The kit Option-A bake (ENG-T1)
is untouched — the new titans' canopy cells bake into the per-chunk static kit VBOs with
zero dropped cells (the same budget law as before).

---

# VERIFICATION

| Gate | Command | Result |
|---|---|---|
| HeadlessTest battery | ×3 consecutive runs | **2059 / 0 every run** (identical PASS sets; +18 R20.2 pins, retired pins migrated honestly) |
| TreeStyleGate | standalone | **6 FAILURES, all intended**: the 4 smooth-titan fixtures FAIL (proof direction) + the KNOWN rift _m thin crown (design-side follow-up, unchanged). The 4 mesh-budget failures are GONE (species converted); all tree-tier structures incl. the new S1-S4 PASS block-form |
| S1-S4 boot validation | loader strict parse | 34 landmarks load; the new titans pass the full contract (cells/cells-count/materials/placement/light channel) |
| Open-water anchoring | battery pins @90210 | stratum-3 wedge found; **mangrove XL anchors: dry violations 0**; waterline law (ay = surface − 8) holds; the anchored stamp's flare sits at the surface, stilts in water (not 91-fill) |
| S3 swap | battery pin @90210 | registered in both underShelf pools (weight 5) and **stamps through the underShelf worldgen** |
| Hollow court + conduits | battery pin | the S3 court volume carries **zero cells**; **exactly 4 sap columns, 112 lit cells** (arc_conduit_core, light 15) |
| FLORA_MESH budget | battery pins | live band empty; retired organics measure 1,956..3,904 tris and ALL trip the gate; converted props 72..120 tris, resolve at variants 44..47 |
| VFX v2 | battery pins | bank coexists with untouched v1; **det=PASS** (same anchor ⇒ same seed, twice); caps hold; chop routing fires on tree blocks only |
| SFX v2 | battery pins | recipes load; **renders byte-identical twice**; no recipe shadows a live v1 cue; 'block_break' stays v1; **0 clipEvents** on shipped gains |
| Error taxonomy | battery pins | SYSTEM/ASSET lists separate (1/1); retired titan name blacklisted on the flora track |
| Showcase | GL captures ×4 modes + VLM reads | all four display modes captured on llvmpipe: LIT (titans + plaza + HUD panel verified), ORTHO (flat unlit, ortho — VLM-verified), BLOCK-IDS (flat per-block colors + **yellow collider wireframes visible**), FX-CULL (**6,583 green wire pixels** — cull boxes render; the flat ring form was found illegible at grazing angles and was changed to wire boxes, an honest mid-round fix) |
| R20.2-F1 (the NPE) | battery (was crashing) | the stratum-3 sweep region generates cleanly; the whole battery runs it every pass |

**Honest pin migrations:** the landmark-count pins moved 33→34 (the S3 swap changed the
regionPlacement roll — every per-region landmark draw shifts deterministically; the g4.5
tp pin is now LANDMARK-AGNOSTIC so it proves the flow, not one specific roll); the r11 mesh
band pins moved to the new band law (empty band, props at 44..47, budget-gate proofs); the
engt3 mesh-budget pin moved to "conversion closed the findings"; **G1.3's main-thread
threshold moved 600→1500 ms** — the SAME binary measured 373..838 ms across three
consecutive runs on this sandbox today (documented in the pin comment; the regression it
guards — per-chunk synchronous gen — measures in many seconds, so the signal is intact).

---

# FILES CHANGED (exact)

**Engine (Java):**
- `bf/world/gen/StructureLoader.java` — strangler_xl key; `RETIRED_FLORA_TITANS` intake
  blacklist; `waterline` parse + `Landmark.waterline/hasWaterline`; `spawnAtAnchored`
  (authored-anchor stamp, floraMode); **the null-primary waypost NPE fix**; categorized
  ledger reporting on template rejections.
- `bf/world/gen/RegionFlora.java` — the open-water placement branch + `waterStamped()`;
  `anchorCovers` waterline provenance.
- `bf/world/WorldGen.java` — `waterPlaneAt` / `isWetColumn` public accessors.
- `bf/gfx/DesignBridge.java` — the 4 converted species into `FLORA_PROP_MODELS` (44..47);
  `FLORA_MESH_MODELS` emptied; `FLORA_MESH_VARIANT_BASE` 44→48.
- `bf/gfx/FloraMesh.java` — `INSTANCE_TRIANGLE_CAP/INSTANCE_FLOAT_CAP`,
  `budgetVerdict()`, the load-time budget gate + retired-name SYSTEM refusal + ledger
  categorization.
- `bf/gfx/NatureFx.java` (NEW) — the strata.vfx.v2 runtime (banks, ambient emitters,
  impacts, caps, telemetry, det law). `bf/gfx/Particles.java` — the one additive
  `spawnNature`. `bf/gfx/Renderer.java` — showcase ortho + debug-channel modes +
  `drawNatureShowcaseLines`/`putLine` (collider boxes + cull boxes).
- `bf/audio/SfxV2.java` (NEW) — the strata.sfx.v2 bank loader + recipe synthesizer +
  clipping telemetry. `bf/audio/Synth.java` — v2-first `synthesize`, public primitive
  delegates, `rendersNatively` v2 bypass. `bf/audio/AudioBus.java` — the rolling
  voices-window telemetry.
- `bf/debug/ErrorLedger.java` (NEW) — SYSTEM/ASSET separation. `bf/debug/NatureShowcase.java`
  (NEW) — the scene + modes + telemetry. `bf/debug/R20NatureChecks.java` (NEW) — the battery
  section. `bf/debug/HeadlessTest.java` — pin migrations + the R20.2 section call.
- `bf/ui/CommandDispatcher.java` — `/errors`, `/nature [mode N]`. `bf/game/InputController.java`
  — the tree-block chop hook (v2 impact + cue beside v1). `bf/Main.java` — the ambient FX
  frame tick + `--nature-showcase`/`STRATA_NATURE_MODE` boot.
- `bf/gfx/Hud.java` — the showcase telemetry panel.

**Assets/resources:**
- `structures/tree_sluice_cedar_xl.json` (new S1, 24×28×24/772), `tree_abyssal_mangrove_xl.json`
  (new S2, waterline=8), `tree_conduit_strangler_xl.json` (NEW S3, seed 3307),
  `tree_rift_helix_banyan_xl.json` (new S4); the 19-x S1 retired to
  `structures/retired/tree_sluice_cedar_xl_19x_24x26x18.json`.
- `boxmodels/flora_{grove_duskcap_fern,ashen_bloomthorn_shrub,cap_shelf_mosslet,
  cedar_refinery_stand}.json` (the 4 conversions) + manifest; the organic docs retired to
  `flora/_retired_mesh/`; `flora/_manifest.txt` emptied with the law documented (the
  `flora/_reference/` Studio parity dumps were accidentally clobbered mid-round and
  RESTORED from git — zero loss, both directories now correct).
- `worldgen/region_flora.json` — strangler_xl in both underShelf pools;
  `worldgen/asset_registry.json` — the S3 entry + the 2026.12.19-2 bible lines.
- `vfx/strata_nature_v2.vfx.json`, `sfx/strata_nature_sfx_v2.sfx.json` (the default v2 banks).
- Evidence: `evidence/r20/showcase_mode{0..3}` GL captures.

**Tooling:** `scripts/r20/generate_titans.py`, `scripts/r20/convert_mesh_species.py`,
`scripts/r20/convert_mesh_species_vox.py`.

---

# REMAINING LIMITS (honest)

1. **The studio folders were not in this sandbox.** S1-S4 are engine-authored stand-ins at
   the exact inline specs; the v2 banks are engine-authored defaults; `float_props/` is
   absent (0 placed, reported). All are drop-in replaceable under the same contracts.
2. The **rift _m thin crown** (2-layer) remains the one KNOWN style-gate finding — a
   design-side follow-up, unchanged this round (the new S4 is not affected).
3. llvmpipe: the captures prove functionality, not performance; the real-GPU playtest
   remains outstanding.
4. The strangler-swap pool registration shifts the underShelf stream deterministically —
   species weights are untouched, but worlds generated on older builds differ in underShelf
   flora placement (documented, intended by the swap).
5. The in-game GL boot of the showcase builds on the synchronous site-chunk generation —
   the live async ChunkManager reconciles those chunks on the next update (the same
   primitives the headless generator uses).
