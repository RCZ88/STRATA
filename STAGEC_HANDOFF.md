# STAGE C HANDOFF — World Reclamation Systems + DesignBridge Asset Ingestion

Stage C ships the entire Stage-C queue from `STAGEB_HANDOFF.md` (drawdown,
gloom recession consumers, the four macro landmarks, rib-arch SDF landforms,
the backlog PBR textures, camp sockets) **plus** the Step-1 DesignBridge asset
ingestion from the 2026-11-29 studio export zips. Stage A/B remain green and
untouched in behavior.

## 1. Gates (both green)

- **HeadlessTest: 563 passed, 0 failed** (549 Stage-C baseline + 14 ingest
  checks; Stage B baseline was 514).
- **GLBootTest boot gate: PASSED** under Xvfb 640x360 llvmpipe — 0 GL debug
  errors, 0 lum gate failures, 35 boxmodels / 15 machine defs, 3 dam turbines,
  water breach live, dam vista + gloom A/B gates green.

## 2. Stage C modules

| Module | Delivery |
| --- | --- |
| `bf/world/SectorDrawdownSystem.java` | **C1 animated sector water drawdown**: a ledger listener enqueues a drain on every `sector.<ID>.waterLevel` write (milestone 5 powers the Valve-Station pump); `tick()` sinks the surface 1 cell/column/tick through `World.setBlock` (relight + remesh + fluid wake fire; shorelines ripple) until a full sweep runs dry. An animation-cursor map survives milestone-before-listener ordering; restored saves configure straight to the persisted plane with no animation. `WorldGen` gained a `WaterPlane` provider so chunks generated AFTER a drain flood to the drained level — the worldgen fill and the live animation agree. |
| `bf/gfx/Renderer.java` (gloom) | **C2 ambient clarity**: `gloom` float (fog color tint + up to ~9x fog density at full gloom) set per frame by `Main.gloomAt()` — base haze per stratum depth (S1 0.10 .. S5 0.62), lifted 70% by sector reclamation. The AgX day/night luminance bands and every bounded-energy PBR contract stay untouched. |
| `bf/entity/MobManager.hostileSpawnGate` | **C2 gloom recession consumer**: reclaimed sectors gate the `gloom_lurker` spawn rule (light<=7 AND not-reclaimed) — cleared country stays clear. Wired in `Main.wireStageC()` at boot, /load and /seed. |
| `bf/world/gen/MacroPrefabStamper.java` | **C3 the four .strata_prefab macro landmarks**: Great Sluice Dam (R=64 tapering ring wall, 3 bored gate tunnels, 3 registered `macroTurbines`, slab crest road, hazard parapet, sodium floodlights every 60°, moss apron + vines), Excavator-09 (girder track beds, riveted hull, ceramic cab with pressure glass, inclined boom + bucket wheel, counterweight, transformer/console/floodlight anchors), Abyssal Sump-Cathedral (basalt nave with cyan window veins + corbel buttresses, flooded interior under the water plane, sealed bell-tower lantern, loot pod + Okafor lore), Crown Tether Drum (ceramic spool, brass rims, cat's-cradle cables, 4 optic mirror pillars, console + loot anchor). All stamp chunk-slice by chunk-slice during decorate with foundation extrusion + noFeature marking + Core-12 forms through the shape sidecar. |
| `InputController.repairMacroTurbine` | **C3 repair gameplay**: right-clicking one of the Dam's 3 turbines flips `poi.turbine.<n>` + increments `poi.turbines_repaired` — the CampaignStateMachine milestone-2 trigger (repair 3 turbines -> reclaim the valley). |
| `bf/world/gen/StrataLayout.ribLift` | **C4 mega rib-arch SDF landform**: arch-ring distance field on hosted cells (S2 cell 420 / apex 40 / density 0.45; S4 cell 360 / apex 60 / density 0.5), falloff (1-d/tube)^1.5, continuous by construction (max of continuous functions), feeds the existing quantization — the broken mining ribs read on the horizon alongside the spires. |
| blocks.json + `asset_registry.json` | **C5 the 12 backlog PBR stems** — authored as layered recipes first, then **overwritten by the real studio PNGs** in the Step-1 ingest below (both paths verified). |
| `bf/world/gen/CampSpawner.java` | **C6 camp sockets stamp as enemy camps**: graded pad + grate yard, sentry turret on a pedestal, camp transformer box, two crew tents with slab roofs, girder fence + torch ring, orbital loot pod, center registered into `world.campCenters`. |
| `bf/entity/CampSystem.java` | **C6 runtime camp guards**: engaging an uncleared camp (48 m) spawns a per-stratum guard pack (S1: slag hound + moss stalkers; S2: feral automaton + slag hounds); the last guard's death flips `poi.cleared.camp_<s>_<i>` + increments `poi.camps_cleared`; camps inside RECLAIMED sectors convert to safe build zones (no guards ever). Wired through `Main.wireStageC()`. |
| `World.rewireGen()` | Fixes a latent /load + /seed bug: every world rebuild now rewires ruins/landmarks/macroPrefabs/campSpawner (the old `regenerate()` silently dropped the structure pipeline). |

Stage-C data files: `worldgen/strata_layout.json` (+ribArches for S2/S4).

## 3. Step-1 Ingest Report (the 2026-11-29 export zips)

Zips processed: `strata_all_needed_assets_20261129-000702` (repo export —
MANIFEST only, nothing written), `strata_all_textures_png_20261129-000640`
(65 PNGs), `strata_batch_c_textures_png_20261129-000357` (10 PNGs, subset),
`strata_5_boxmodels_json_20261129-000648` (4 boxmodel JSONs + manifest).

### 3.1 PNGs installed and wired

**28 canonical 16x16 PNG tiles** installed into `src/main/resources/textures/`
(version suffixes `_v1/_v2` stripped; 4-hex dedup variants like
`soot_basalt_masonry_b3ef` skipped as duplicates). 27 blocks rebound
(`paint:"png"`, `texture:<stem>`; PBR numbers/light/solidity untouched):

- Spec-12 backlog stems: `cobblestone`<-weathered_cobblestone,
  `basalt`<-dressed_basalt_masonry, `poured_concrete`<-brutalist_cast_concrete,
  `layered_slate`<-oxidized_roof_slate (the flat-baked `stritated` typo era is
  over), `weathered_iron`<-weathered_iron_cladding,
  `oxidized_copper`<-patina_copper_sheet, `log`(side)<-weathered_timber_bark,
  `planks`<-salvaged_oak_planks, `moss_block`<-lush_moss_turf,
  `vine`<-mossy_vine_foliage, `leaves`<-overgrown_canopy_leaves,
  `spruce_leaves`<-pine_needle_leaves.
- Material aliases: `gloom_vein_stone`, `soot_basalt_steel`<-soot_basalt_masonry,
  `cut_timber`<-cut_timber_deck, `smolder_slag_vent`<-slag_crust_vent,
  `hazard_enamel`<-hazard_enamel_trim, `brushed_brass`<-transformer_coil_face.
- Stage-B lighting & grate blocks: `highbay_sodium_panel`,
  `forge_hearth_grate`, `arc_conduit_core`, `bulkhead_cage_lamp`,
  `voltage_strip_panel`, `corridor_sconce_block`, `hazard_guide_trim`,
  `industrial_floor_grate` (32 transparent texels — alpha cutout preserved),
  `barred_vent_screen` (51 transparent texels).
- The 9 pre-existing companions (monolith_plating, rubble, spire_ceramic,
  foundry_riveted_steel, rusted_pipes, conduit_trim, worn_timber_beam,
  cushioned_bulkhead, oxidized_copper_plate) were already png-bound — verified
  (the new zips carry byte-identical revisions).

`_material.png` companions: **none shipped in any zip** (the studio's repo
export lists them as available but the png bulk export skipped them) — Atlas
keeps the sobel-from-luma synthesized material for every png tile; only
`untitled_7d59_material.png` (pre-existing) bakes real companion data
(`companionTilesLoaded() == 1`). No `_height.png` files shipped either (POM
relief keeps the luma-derived height field). `untitled_a874` (145) and
`archived_tablet` (147) stay on their authored layered recipes — the wiring
condition (`.png` + `_material.png` pair) was not met.

### 3.2 asset_registry.json promotions

All 12 texture entries promoted `backlog` -> `shipped` pointing at the real PNG
files (`textures/<stem>.png`), plus a new `tex.s3.tendril` entry for the landed
`gloom_tendril.png` — **13 shipped PNG entries, 0 backlog textures remain**
(only the Bramble Sentinel boss variant stays backlog in `mobs`). The
validator now checks that every shipped `textures/*.png` entry exists on the
classpath. Still missing from the export (documented, not required): the
`*_material.png` companions for the PBR data and any Stratum 3-5 batch
(future exports).

### 3.3 orbital_loot_pod + the 4 socketed boxmodels

- `orbital_loot_pod.boxmodel.json`: the studio manifest confirms **no .json
  export exists** for that prop (glb/obj/stl only) — the Stage-A authored
  `boxmodels/orbital_loot_pod.json` (4 bones, renderType-3 machine path, loot
  POI wiring) remains the shipped asset; loads cleanly and passes validation.
- The 4 v3 boxmodel exports (field_tether_stake, catenary_power_pylon,
  oscilloscope_field_console, kiln_warden) are **byte-identical in geometry**
  to the already-ingested Stage-A files, which additionally carry the authored
  socket bones — the socket-enriched files were kept (strict supersets).
- **Deterministic socket fallback chain** implemented in
  `DesignBridge.socketWorld`/`socketResolves`: a missing authored socket
  resolves to the model's own same-named bone (the Stage-A socket bones), then
  to a named fallback table (`kiln_warden:weakpoint_drum`->radiator,
  `field_tether_stake:power_in`->capacitor / `light_origin`->lantern_crown,
  `catenary_power_pylon:cable_anchor_L/R`->insulator_left/right,
  `oscilloscope_field_console:power_in`->rear_junction), then null. All four
  models resolve all their sockets (headless-gated), and the Kiln Warden
  weakpoint now resolves at the authored drum pivot (y=1.56) instead of the
  y+1.4 guess.

### 3.4 Final gate results

- **HeadlessTest: 563 passed, 0 failed.** New ingest checks: layered_slate
  binds the authored PNG; stripes/dither/planks layer kinds still exercised and
  bake with variation; grate + barred vent are non-occluders AND blocklight
  BFS passes through them (light 8 above a torch under both); orbital_loot_pod
  + all 4 socket fallbacks resolve; `AssetRegistry.validate` passes with 13
  shipped PNG entries; 37 png tiles bake (10 + 27); highbay lamp cores read
  warm + arc conduit tile reads cool (recalibrated to the authored art).
- **GLBootTest: BOOT GATE PASSED** — 0 GL debug errors, 0 lum gate failures,
  35 boxmodels / 15 machine defs (unchanged: same-stem files), all Phase 5-9 +
  Stage A/B/C gates green including the new dam vista gate (9578 concrete-grey
  pixels) and the gloom A/B clarity gate (136.3 -> 127.6).

## 4. Stage-C proof shots (GLBootTest `screenshots/`)

`boot_stageC_dam.png` (the Great Sluice Dam macro prefab vista from the valley
pad), `boot_stageC_gloom.png` (same camera under r.gloom=0.62 — the
unreclaimed-strata haze).

## 5. How to run

```
javac @srcs (scripts/build_strata.sh or the gradle build)
java -cp build/classes:src/main/resources:<libs> bf.debug.HeadlessTest   # 563
Xvfb :99 & DISPLAY=:99 java -cp ... GLBootTest                           # boot gate
```

New gameplay: right-click a Dam turbine to repair it (3 repairs reclaim the
valley); powering the Valve-Station milestone drains the S3 trench before
your eyes; raider camps guard their pads and clear permanently; reclaimed
sectels lose their gloom haze and their lurker spawns.
