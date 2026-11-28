# STRATA Phase 8 Handoff — Landmark Structures, Wave 3 Textures, First-Person Weapon & Lantern + Playtest Fixes, Water/Glass/RTGI/Smooth-Terrain Repair, Boss Locator, Guide & Acoustics

**Date:** 2026-11-28 · **Project:** STRATA (terraflux / `bf.*`) · **Phase 8 of the Vertical Slice arc (main prompt + addendum executed as ONE pass)**

---

## 1. What landed

### 1.1 Wave 3 assets (10 PNG textures + recipe + 4 boxmodels → 151 blocks / 25 boxmodels / 10 machine defs)

- **Shipped PNG tile set** (16×16 RGBA, `src/main/resources/textures/`): `monolith_plating` (v2), `rubble`, `foundry_riveted_steel` (v2), `rusted_pipes`, `conduit_trim`, `worn_timber_beam`, `spire_ceramic`, `cushioned_bulkhead`, `oxidized_copper_plate`, `untitled_7d59` (v6). `Atlas.java` gained the **"png" paint kind**: tiles load at native atlas resolution at bake-time only (disk `textures/` or classpath), luma-derived relief height feeds the new POM height atlas, missing files fall back to flat gray (boot never breaks), and existing procedural/recipe tiles are untouched.
- **Updated blocks** to their shipped textures: `monolith_plating` 109, `rubble` 110, `foundry_riveted_steel` 138, `spire_ceramic` 125.
- **New blocks (ids 139–150, `Blocks.COUNT = 151`)**: `rusted_pipes` 139, `conduit_trim` 140, `worn_timber_beam` 141, `cushioned_bulkhead` 142, `oxidized_copper_plate` 143 (the five Wave-3 structure materials), `untitled_7d59` 144, `untitled_a874` 145 (the shipped layers recipe: fill/noise/bevel/outline), `optic_glass` 146 (tinted translucent dome glass), `archived_tablet` 147 (placeable lore block, light 3, emissive cyan rune veins), `weathered_basalt` 148 + `layered_slate` 149 (terrain variety), `waterwheel_generator` 150 (landmark turbine machine, renderType-3, the 3rd head-pressure SOURCE in `machines.json`/`ElectricalSystem`).
- **New boxmodels (25 total)**: `feral_automaton` (6 bones, `idle_twitch`/`walk_limp`/`arc_jab`, dual `#FF6A1A`+`#FFB830` emissive cubes — the Phase 7 task's mob finally shipped), `waterwheel_generator` (2 bones, `idle_dry`/`spin_generate`, the Hydro landmark turbine — its machine case drives the shipped clips by live head pressure), `untitled_45a1` (2-bone clipless rest-pose ambient critter).
- **Duplicate-resolution decisions (bound to shipped files, never task stubs):** the zip's `gloom_stalker_v1` is an OLDER revision than the repo's (the repo model == the zip's `weld_hound_2-1`), so no rollback; `weld_hound_2-1` is byte-identical to the repo model (no-op); all other Wave-3 re-exports were byte-identical to the repo.

### 1.2 Landmark StructureLoader (`bf.world.gen.StructureLoader`) — the three landmarks

Boot-time parser for the shipped `strata.structure.v1` exports (`structures/*.json`) + stamper, verified against the shipped JSONs:
- **Format decode:** materials `{id, alias, texture, color}` → block ids through an authored alias map (basalt→monolith_plating, debris→rubble, steel→foundry_riveted_steel, pipes→rusted_pipes, bus→conduit_trim, timber→worn_timber_beam, ceramic→spire_ceramic, bulkhead→cushioned_bulkhead, copper→oxidized_copper_plate); cells `{at, packed}` decode as bits 0–15 material / 16–21 form / 22–31 orientation / 49+50 damage flags. **Documented deviation:** the engine renders full-cube voxels only, so the 12 authored forms (cube/slab_half/stair/slope_45/…) stamp as their material's full block — the authored hollow interiors and arches ARE preserved by the absent cells (massing + interior volume authentic). The damage bit 49 stamps `rubble` (authored weathering channel) instead of pristine material on steel/basalt/bulkhead cells.
- **Macro-region determinism:** 24-chunk REGION grid, `hash(seed, regionX, regionZ)` decides presence/landmark/anchor; every chunk queries its own + 8 neighbor regions (multi-chunk halls never slice at chunk borders); slope gating (4 corners + center, max-min > 12 rejects); AABB carve for hollow interiors; per-column foundation extrusion so corners never float in EITHER mesh mode; pre-bake structural validation (the collapse-storm killer).
- **Landmarks:** `blast_hall_04` (the Cold Forge 64×42×56 colossus arena — clear 5×5 combat pad, 2× blast_furnace + 2× arc_brazier + 2× floodlight_tower fixtures, `world.forgeCenters` registration → the Iron Colossus rises on proximity with the SAME `u_shockwaveOriginTime` slam path as Valkor, defeat tracked per-arena), `habitat_theta_7` (the Bathyal 52×28×52 research dome — dynamo_core + 24-cell optic_cyan floor ring + 2 floodlight towers casting live optic-cyan Binding-1 light), `hydro_substation` (**built procedurally — the studio export manifest SKIPPED it: "struct 3-1 - does not compile"** — riveted-steel valve vault with a sealed water basin above a `waterwheel_generator`, capacitor_bank + relay_pylon on the grid, live head pressure).
- **`/stamp <name>`** stamps any loaded landmark near the player (multi-chunk correct: every intersecting chunk's slice); `/stamp list` browses. `/creative` prints the browsable creative catalog; the ESC menu gained a **GUIDE / CODEX** page.

### 1.3 First-person modular weapon assembly + player lantern

- The three Wave-2 prop boxmodels (`blade_foundry_cleaver` 4 bones / `guard_ribbed_collar` 3 / `handle_copper_capacitor` 4 — verified against the shipped JSONs) are assembled into ONE composite viewmodel rig on their shared vertical authoring axis: walk bob + idle sway, a melee slash arc (yaw 52° + pitch 34° on the swing), and a strike emissive pulse (thermal fuller + copper pommel `#FFB830`, bounded ≤ 6). The rig replaces the flat empty-hand sprite and also shows for held WEAPON items; held blocks/tools keep their cube/sprite cards.
- **Lantern** (`lantern.json`, 6 bones): toggle with **L** or `/lantern on|off`; rendered upright off-hand with a breathing mantle pulse; its live world position injects a warm point light (1.0/0.72/0.42, radius 11, window falloff) as the FIRST slot of Binding-1 `DynamicLightsUBO` (priority over machine lights), feeding `chunk.frag`/`box.frag`/`water.frag` AND `DynamicLights.illuminationAt` — the GloomStalker flinch threshold coupling is headless-tested lit vs dark.

### 1.4 Critical engine/rendering/input bug fixes

- **RTGI pale-white blowout + distance blur (1.1):** GI irradiance now passes through the receiving surface's diffuse BRDF (`* (diffuse/PI)` in chunk.frag, `* vColor.rgb` in box.frag) instead of landing raw; rt.comp sky-visible rays contribute a 0.45 bounce-scale fraction instead of the FULL `uSkyAmbient` (the ambient was counted twice — the actual whiteout); the denoiser got an **SVGF-style plane-aware depth test** (tap depth predicted from the local depth gradient, residual distance-normalized by `40+z²·600`) so distant facing surfaces no longer smear, with sigmaL tightened 2.6→1.8.
- **Smooth terrain holes (1.2):** ROOT CAUSE — the z-edge scan loop ran `k < 15` while x-edges ran `i < 16`: the z-edge crossing the +Z chunk border was emitted by NO chunk, leaving a permanent open seam ("see straight through the world"). One-line fix + headless watertightness test.
- **Stone & grass falling like sand (1.3):** soil family `maxHorizontalSupport` raised 1→6 (grass over caves no longer fails at 2 horizontal steps), stone family `compressiveStrength` raised to 400 (deep natural columns no longer exceed it; player-built cantilever gameplay via maxHorizontalSupport is untouched), and **fluid fill/drain no longer wakes the structural solver** (ocean/lake churn revalidated pristine coasts and carved holes into mountains). Sand/gravel remain the granular gravity blocks.
- **Linux Ctrl+Space (1.4):** `bf.game.Keybinds` config layer (JSON-persisted, remappable via `/keybind`) with Linux-safe defaults — sprint also holds **LEFT_ALT** so IME users never need Ctrl; the previously DEAD `jumpLatch` is armed (a held jump latches 4 extra ticks so an IME-swallowed key release cannot cut the jump). Documented limit: a true X11/Wayland keyboard grab (zwp_keyboard_shortcuts_inhibit_v1 / XGrabKeyboard) needs windowing bindings outside the local LWJGL jar set.

### 1.5 Realistic water (finite CA) + optical water & glass

- **FluidSystem rewritten as a mass-conserving finite cellular automaton:** gravity transfer first (falling water is FLOWING mass that drains its cell — the infinite-source bug where falling columns self-perpetuated is gone), horizontal 4-neighbor equalization (hydrostatic leveling, impermeable solids block + hold pressure, permeable flora washes away, pours cap targets at level 7 — level 8 is SOURCES ONLY), thin-film evaporation below the minimum mass threshold, sources (level 8 with no liquid above) remain the only infinite taps. The `Chunk.flow` byte contract (0 none, 1..7 flowing mass, 8 source), `getHeadPressure`, saves and the hydroelectric grid are untouched. `getFlowSpeed` exposes |flow_vector| for audio/telemetry.
- **Optical water:** liquid vertices extended 7→9 floats with the **CA outflow vector** (mesher computes the dominant gradient direction); water.vert bobs harder + faster along it; water.frag **dual-scrolls the wave normals along the flow direction**, adds **screen-space refraction of the underwater scene** (normal-perturbed offset, Beer-Lambert absorption takes over with depth) and subtle **underwater caustics** on the refracted floor. Schlick Fresnel, SSR, CSM + dynamic-light reception all preserved.
- **Realistic glass:** the translucent pass now snapshots the opaque scene (`copyFbo` blit) and `chunk.frag` gains a physically-based glass path — refraction offset by the material normal, angle-dependent Fresnel, pane tint from the albedo alpha (glass 130 / optic_glass 92), sun glint — enabling tinted optic glass for the dome. (A sampler-type mismatch that raised one GL_INVALID_OPERATION on chunk draws is fixed by pinning `uSceneTex` to unit 7 with a 2D placeholder.)

### 1.6 Gameplay systems, boss locator, equipment/potion/tablet UX

- **Conditional boss locator** (HUD compass): spawn-gated (never shows before the boss is alive), difficulty-gated (CALM/STANDARD show, HARSH hides — `/difficulty calm|standard|harsh`), trait-gated (stealthy bosses — the Iron Colossus lurking in dark halls — never show). Matrix headless-tested.
- **Equipment tooltips:** rich hover STAT CARDS in BOTH the creative catalog and the survival grid — exact weapon DMG/POISE/REACH/STAMINA, tool durability, block hardness/light/mass, and the new **enhanced potion tiers** (lesser/standard/enhanced `potion_*.json` items, real drink effects: heal + stamina + timed potency regen window).
- **`archived_tablet` fixed:** the dead lore-marker pipeline is live — landmark loot registers lore-aware tablet drops (`ItemEntity.loreTag`), pickup records `state.lastTabletLore`, right-click READS the collected vignette (Journal entry) and, with a solid face targeted, PLACES the glowing `archived_tablet` block. All landmark tablets now carry their own vignettes.
- **Asset/worldgen audit:** every shipped mob boxmodel is on the natural spawn table (feral automatons ambush dark metal strata, critters graze daylight, gloom stalkers + the colossus spawn naturally as before); landmark placement is region-spaced with slope gating (no dense identical clusters — each region rolls at most one landmark; the legacy ruin stamps are unchanged).
- **POM:** the atlas bakes a third **GL_R8 height/relief texture array** (luma-derived for PNG tiles, authored for recipe tiles); `chunk.frag` applies single-occlusion parallax along the tangent-space view ray, **fading out 5..15 blocks** to preserve Phase 7's zero-grain distance clarity.
- **Voxel sound physics (`bf.audio`):** `Acoustics` implements the full physics layer — 3D DDA direct-occlusion (wall muffling → low-pass mapping), 16-ray Fibonacci multi-bounce reverb probes weighted by the material acoustic table (stone .85/1.0, metal .90/.95, glass .80/.65, wood .45/.55, dirt .25/.75, foliage .10/.35, open grates .00/.05) classifying 4 EAXReverb slots, diffraction centroids for occluded sources, plus `/sounddebug` telemetry. `AudioBus` routes events with anti-repetition pools, pitch/gain randomization, underwater/enclosure ambience state and CA water-rush coupling to a pluggable `Backend`. **The shipped default backend is SILENT** — the local jar set has no `org.lwjgl:lwjgl-openal` artifact; the OpenAL Soft EFX/HRTF output layer is a drop-in `Backend` implementation once that dependency joins the set (documented deviation, the physics side is live and tested).

### 1.7 Latent bugs found + fixed along the way

- **`BoxmodelMob.boundClips` was ONE shared static** — every subclass's `bindModel` clobbered it, so only the LAST-bound mob owned its clips and every other posed mob silently fell back to the rest pose. Now a per-model-key registry (`CLIPS_BY_MODEL`), each mob class resolves its own clip set through `modelKey()`.
- `spawnAt` stamped only the anchor's single chunk — multi-chunk landmarks now stamp every intersecting chunk slice.
- `neighborLevel` wall-gradient edge case and the Player potion int casts (compile-time), the Hud boss-locator scan floor, and the box.frag `vec3*vec4` mismatch (GL compile error) — all fixed.

---

## 2. Contract integrity (Phase 5–7 non-regression checklist)

- **80-byte std140 `GameplayStateUBO` binding 0: bit-for-bit untouched** — field order, `u_shockwaveOriginTime` (armed from Valkor's socket AND now the colossus slam), `u_visorLensMode` all identical.
- **784-byte std140 `DynamicLightsUBO` binding 1: bit-for-bit untouched** — same 16-light layout; the lantern and landmark fixtures only APPEND to the list through the existing `DynamicLights.add`.
- **Bounded-energy PBR:** `vEmis ∈ [0.15, 6.0]` (weapon/lantern pulses clamp at 6), specular firefly clamp 8.0, bloom threshold 1.6 — all preserved; the RTGI fix only REMOVED an un-bounded double-count.
- **Calibrated luminance gates: preserved and green** — day mean 110.0 (band 70..165, near-white 0.00%), night mean 95.4 with eye adaptation at exposure 3.0.
- **RenderType-3 parity:** the new machine (`waterwheel_generator`) is `opaque && renderType==3` → non-occluder, excluded from `SurfaceNets.solid()`, light/physics solid — same contract as the Phase 7 machines; headless mesh tests confirm terrain faces below survive in both mesh modes.
- **Zero per-frame JSON/parsing:** structures/recipes/boxmodels parse at boot (`loadAll()` / `StructureLoader.loadAll()`); the water CA runs on the existing dirty-cell queue with static pools asleep; viewmodel math is allocation-free (scratch-field transforms).
- **GL 4.5 Core cleanliness:** 0 GL debug errors across the full gate (Mesa/llvmpipe 25.0.7, Xvfb 640×360) including the new glass pass, 9-float liquid layout, POM sampler and landmark stamps.

---

## 3. Verification results

### 3.1 HeadlessTest — **366 passed, 0 failed** (was 320; +46 net new checks)

New `phase8Checks`: PNG tile bake count + paint-kind + tile validity for all new blocks; 25-boxmodel parse with shipped bone/clip/emissive assertions (feral dual emissives, waterwheel clips, no gloom rollback); StructureLoader (3 landmarks, bounded cells, valid material block ids, stamping, pad clearance, fixtures, forgeCenters registration, hydro turbine+water+capacitor+head pressure); weapon rig (3 prop models + lantern, finite cuboids, resolved tiles, shared assembly axis); DynamicLights 16-cap + lantern falloff/flinch threshold + lit-vs-dark stalker coupling; water CA (no mass creation in a sealed box, solver movement telemetry, impermeable box containment, sleep stability); SurfaceNets +Z seam watertightness (both bordering chunks mesh the platform); stone/grass gravity immunity (grass cap over a cave survives, no ceiling collapse) under edit-driven revalidation; boss locator visibility matrix (unspawned/CALM/HARSH/stealth); potions + tablet resolution; acoustics (3-stone occlusion ≥ 3, open-air ≈ 0, material table sanity). Updated legacy checks: 151 blocks, 10 machine defs, 25 boxmodels, finite-CA water semantics (mass never grows; the old `remaining == 0` level-decay deletion is superseded by mass conservation).

### 3.2 GLBootTest — **BOOT GATE PASSED** (real GL 4.5 Core, llvmpipe, Xvfb 640×360)

- **GL debug errors: 0 · lum gate failures: 0** · 25 boxmodels · wave-3 mob clips bound (feral 3 / untitled_45a1 2 bones) · 10 machine defs · SQLite v4 round-trip.
- Phase 5–7 gates ALL still green: block/smooth means 130.3/115.1, day p7 110.0, night 95.4, Valkor 20279 body + 3552 emissive px, shockwave 5043 px, factory line 25037 cyan + 2765 warm, flinch-in-beam true, brownout staging intact.
- **Phase 8 proof shots (in `screenshots/`):** `boot_p8_hand_weapon_lantern.png` (modular cleaver + lit lantern at night with a flinching stalker — lantern-flinch gate in-log), `boot_p8_landmark_substation.png` (hydro substation, waterwheel + capacitor), `boot_p8_landmark_forge_boss.png` (blast hall colossus arena + live shockwave through the shared slam path), `boot_p8_landmark_dome.png` (**dome gate: 41576 optic-cyan pixels** — the interior reads optic-cyan lit).
- All landmarks stamp multi-chunk-clean in the live renderer (12 chunks for the hall, 4 for the vault).

### 3.3 Performance

The llvmpipe frame profile stays in the Phase 7 envelope (~110–140 ms at 640×360 software GL, water 22–29 ms with the refraction path); the water CA adds no cost to static pools (asleep), and the POM fades to zero past 15 blocks.

---

## 4. Modified / added file inventory

| File | Change |
|---|---|
| `src/main/resources/textures/*.png` | **new** — the 10 shipped Wave 3 tiles |
| `src/main/resources/structures/{blast_hall_04,habitat_theta_7}.json` | **new** — shipped landmark exports |
| `src/main/resources/boxmodels/{feral_automaton,waterwheel_generator,untitled_45a1}.json` | **new** — Wave 3 boxmodels |
| `blocks.json` | PNG paints for 4 blocks + 12 new blocks (139–150) + soil/stone structural fixes |
| `items.json` | 3 enhanced potion tiers |
| `machines.json` | waterwheel_generator source def (10 defs) |
| `src/main/java/bf/gfx/Atlas.java` | "png" paint kind + height/relief atlas (GL_R8) + PNG cache |
| `src/main/java/bf/gfx/Renderer.java` | glass pass (scene snapshot + uSceneTex/uGlass), POM/height binding, lantern light in collectDynamicLights, waterwheel_generator machine case + light |
| `src/main/java/bf/gfx/HandRenderer.java` | modular weapon rig + off-hand lantern + emissive pulses |
| `src/main/java/bf/gfx/Hud.java` | boss-locator gating |
| `src/main/java/bf/gfx/MobRenderer.java` | wave-3 mob entity-mesh cases |
| `shaders/chunk.frag` | RTGI albedo fix, glass pass, POM, blockSampleAt |
| `shaders/box.frag` | RTGI albedo fix |
| `shaders/rt.comp` | sky double-count fix (0.45 bounce scale) |
| `shaders/rt_denoise.comp` | plane-aware depth edge stopping + tighter sigmaL |
| `shaders/water.vert` / `water.frag` | 9-float layout, flow-driven dual-scroll normals, refraction, caustics |
| `src/main/java/bf/world/FluidSystem.java` | **finite CA rewrite** (mass-conserving rules, getFlowSpeed) |
| `src/main/java/bf/world/Mesher.java` | liquid 9-float vertices + outflow vector |
| `src/main/java/bf/gfx/VertexFormat.java` | LIQUID_FLOATS 7→9 + layout |
| `src/main/java/bf/world/SurfaceNets.java` | +Z seam watertightness fix |
| `src/main/java/bf/world/gen/StructureLoader.java` | **new** — landmark loader/stamper + hydro substation |
| `src/main/java/bf/world/{World,WorldGen}.java` | forgeCenters/pendingLootLore/landmarks wiring |
| `src/main/java/bf/entity/{MobManager,Mob,BoxmodelMob}.java` | FERAL_AUTOMATON + CRITTER_45A1 kinds (stats/aabb/spawns/hitboxes), per-model clip registry fix |
| `src/main/java/bf/entity/{FeralAutomaton,Critter45a1}.java` | **new** — Wave 3 mobs |
| `src/main/java/bf/entity/{Player,ItemEntity,EntityManager}.java` | lantern state, potion regen, lore-tagged drops |
| `src/main/java/bf/game/{GameState,Keybinds,InputController,ItemRegistry,PlayerInventory…}.java` | difficulty, lastTabletLore, AudioBus, keybind layer + jumpLatch, potion defs, tooltip plumbing |
| `src/main/java/bf/ui/{CommandDispatcher,Menu,Inventory}.java` | /stamp /lantern /difficulty /sounddebug /creative /keybind, GUIDE page, stat cards |
| `src/main/java/bf/audio/{Acoustics,AudioBus}.java` | **new** — voxel sound physics + event bus |
| `src/main/java/bf/Main.java` | colossus forge hook, lore-aware loot, audio listener |
| `src/main/java/bf/debug/HeadlessTest.java` | phase8Checks (+46) + count updates |
| `scripts/GLBootTest.java` | 25/10 model gates, wave-3 binds, 4 Phase 8 proof shots + dome gate |

---

## 5. How to run

```
./gradlew run                                        # game (weapon rig + lantern L + landmarks via /stamp)
java -cp build/classes:… bf.debug.HeadlessTest       # 366 checks
javac scripts/GLBootTest.java … && Xvfb :99 && DISPLAY=:99 java GLBootTest   # GL boot gate + 4 p8 shots
```

New commands: `/stamp list|<structure>` · `/lantern on|off` · `/difficulty calm|standard|harsh` · `/keybind list|<action> <KEY>` · `/sounddebug` · `/creative`. New key: **L** (lantern). ESC → **GUIDE / CODEX** for the in-game guide + command catalog.

**Phase 9 hooks:** the `AudioBus.Backend` seam awaits `org.lwjgl:lwjgl-openal` (EFX/HRTF output layer); the structure format's orientation + form channels are decoded but not yet geometric (a non-cube form mesher is the natural next step); `world.forgeCenters` + `defeatedForges` support a third boss arena as a pure data drop; the water CA's `getFlowSpeed` is ready for audio coupling + erosion extension; the height atlas can carry authored relief for every tile.
