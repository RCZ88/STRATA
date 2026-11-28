# STRATA Phase 9 Handoff — Comprehensive Playtest Repair: Water Physics Root Cause, Performance & Presets, Non-Cube Geometry, Landmark Spawning, Codex Crash & Input Fixes

**Date:** 2026-11-28 · **Project:** STRATA (terraflux / `bf.*`) · **Phase 9 of the Vertical Slice arc (all 17 playtest blockers + spec sections in one pass)**

---

## 1. The headline fix: a coordinate-decode ROOT CAUSE behind "water doesn't flow", flaky distant light, and odd gravity

`World.unpackX` carried `return (int)(p >> 38) << 26 >> 26;` — the `<< 26 >> 26` chain extracts a **6-bit** signed field, so **any |x| ≥ 32 decoded to garbage** (x=51 → −13). Every queued fluid wake, gravity check and relight seed outside a 32-block strip around the world origin was delivered **to the wrong cell**. This single line explains the live playtest report *"water is still treated like a block — there's NO physics of it flowing"* (the wake was enqueued for the correct cell, then executed against a wrong one), unreliable distant block-light, and sand/gravity misbehavior far from spawn. Fixed to the plain cast (the arithmetic `>>` already sign-extends the 26-bit field): `return (int)(p >> 38);`. A dedicated `PackTest` sweeps x,z ∈ ±2000 × y ∈ 0..255: **0 bad round-trips** (was 10.6M). The basin-breach repro that previously spilled **0** cells now flows **11** cells through a 2-wide breach in 80 ticks.

## 2. What landed, by spec section

### P0 — Critical blockers
1. **Real flowing water (spec §1)** — see the root cause above, plus: `FluidSystem.wake()` now wakes the cell + **6 orthogonal + 4 diagonal** neighbors on ANY edit (dig/place/fluid/explosion paths all route through `World.setBlock`); a **sleep guard** (`canMoveMass`) re-verifies any cell that still has a live escape route (horizontal spill edge / lower-level neighbor / free fall) so dormant-looking pools spill the moment a border opens; the tick budget is bounded at **1024 cells/tick** (fair bounded drain for ocean breaches); the player gets **buoyancy + current push** from the live CA `flowVector` (drift toward spill edges, capped). The Mesher already rendered sloped corner-height liquid surfaces; the headless gate now asserts a breached basin flows **within 10 ticks** with progressively sloped heights `h_start > h_mid > h_end`, and GLBootTest's live breach spills 11 cells on camera.
2. **Performance (spec §2)** — both unconditional full-screen `copyFbo` blits (glass + water) are now **frustum-gated** on actual visible glass/liquid geometry (dry desert/cave/interior views skip them entirely); the water shader setup + draw section runs only when liquid is in view; the visible-mesh list, far-to-near comparator (cached `sortDist` + static comparator) and the particle VP matrix are **reused fields (zero per-frame allocation)**; GL_TIME_ELAPSED query ring and draw-call counting added. Chunk streaming keeps its time-boxed generation (≤6 ms) + remesh submission caps; fluid ticks capped (above).
3. **Quality presets (spec §2)** — `bf.gfx.Settings` (persisted `settings.json`) with **LOW / MEDIUM / HIGH / ULTRA** presets + individual **RTGI / POM / SSR / CSM-shadows / render-scale** toggles, applied instantly through the renderer seam (`Settings.poll`), wired to a new ESC-menu **GRAPHICS** page and `/preset low|medium|high|ultra` + `/pom`. `chunk.frag`'s POM strength is now a real toggle (`uPom` 0/1). Software GL (llvmpipe) stays auto-degraded.
4. **Telemetry overlay (spec §3)** — F3 / `/perf on|off`: FPS + rolling avg frame-time, **TPS + per-tick ms**, JVM RAM, **GPU name + VRAM** (`GL_NVX_gpu_memory_info` / `GL_ATI_meminfo`, graceful "N/A" on llvmpipe — queried through capability flags, never the core-profile-illegal `glGetString(GL_EXTENSIONS)`), **GPU pass breakdown** (terrain/water/post ms via a 3-deep non-blocking GL_TIME_ELAPSED query ring that only reads slots it has actually begun), draw calls, loaded/meshed/visible chunks, active fluid queue, dynamic-light count, biome + XYZ.
5. **Codex crash + global crash handler (spec §4)** — the bug was exactly suspected: `Menu.click()` still dispatched **four** rows when the render drew **five**, so the row-3 click (`host.quit()`) sat under the **GUIDE / CODEX** button — clicking it closed the window instantly, silently. Rows now match (GUIDE→page, QUIT at row 5). Added `Thread.setDefaultUncaughtExceptionHandler` + a **try/catch around the whole main-loop body** that logs the full stack to stderr **and `crash.log`** and *continues* the loop (a frame bug can no longer silently kill the game). The Codex itself is rebuilt as a **tabbed, scrollable reference** (Controls / Crafting & Machines / Non-Cube Shapes / Lighting Tiers / Templates / Commands) with wheel scrolling, returning cleanly via ESC/BACK.
6. **Ctrl+Space (spec §5)** — root cause: sprint's default was **still LEFT_CONTROL**. All Control chords are purged from defaults; **sprint = LEFT_SHIFT (alt LEFT_ALT), sneak = C, jump = SPACE (jumpLatch armed)**, step-assist moved to X (G is now shape-cycling), the controls-overlay toggle moved to H, plus a **hard scrub** that rewrites any legacy `keybinds.json` Ctrl entries. A click-to-rebind page (ESC → CONTROLS → REBIND KEYS) captures the next physical key for 9 actions.

### P1 — Geometry, viewmodel, terrain, lighting, visuals
7. **Non-cube shapes (spec §6)** — the full system: `Chunk.shapeData` **lazily-allocated sidecar** (form bits 0..5, orientation bits 6..11) persisted through **save schema v5** (additive `shapes` BLOB column, sparse 4-byte records, migration is loss-free — old rows read as plain cubes); **`ShapeMesher` implements all 12 authored forms** (cube/slab_half/plate_quarter/stair/slope_45/slope_corner/chamfer_edge/column/girder/corbel_arch/channel_trough/trim_edge) across yaw quarters + vertical flip + mirror, with true wedge surfaces for slopes; **culling contract fixed**: a shaped neighbor never culls a full cube's face — including the same-material merge rule (`nb == selfId` now requires the neighbor to be a plain full cube; the old rule let a slab swallow the cube's +X face — headless-gated at exactly 5 visible faces); **physics**: cells collide as their actual sub-block AABBs (stair = 2 step boxes, slope_45 = quarter-height steps → walk-up without jumping; `obstacleTop` reads shape box tops for step-assist); **raycast** fits the form (a horizontal ray through a slab's empty half passes through and hits the wall behind — headless-gated); **R = rotate, G = cycle form** chisel workflow on held building blocks (rides the placement path, persists in the shape sidecar); landmarks stamp their **decoded forms + orientations** into the sidecar instead of collapsing to cubes. Held shapes render their true geometry in-hand.
8. **First-person viewmodel (spec §7)** — the **empty hand renders a first-person forearm + fist** (4 boxes, hand-layer skin) — the Phase 8 bug (weapon rig on empty slot) is gone; the modular cleaver rig shows **only when a weapon is equipped**; held blocks render 3D, held non-cube shapes render their true form, tools/potions carry distinct cant + use-dip poses; the hand pass now runs under a **dedicated 68° viewmodel projection** with its own cleared depth range (never clips into blocks, independent of gameplay FOV) while still receiving real sky/block light and Binding-1 dynamic lights.
9. **SurfaceNets watertightness (spec §8)** — an all-**3-axis** seam test (raycast-through-platform at the ±X, ±Z lattice lines + Y top over a 3×3-chunk span) reports **0 holes**; every seam-bordering chunk meshes a nonzero smooth surface; shaped and machine cells are excluded from the density mesh (same carve as renderType-3) so terrain never swallows their true geometry.
10. **Lighting tiers (spec §9)** — the five-tier table is **data-shipped**: T1 accent/tablet light **6** (`archived_tablet`), T2 torch/sconce **11** (+ new **wall_sconce** block, id 151), T3 lantern/lamp **13** (+ new **ceiling_lamp** block, id 152; brazier), T4 industrial/optic **14** (optic_cyan now emissive 14), T5 floodlight/magma **15** (floodlight, lava). Cross-chunk block-light BFS is verified through the seam (torch at the chunk border lights 9..10 two cells into the neighbor) — and note the unpackX root-cause fix in §1 is what made distant light delivery reliable. Landmarks get an **architectural lighting pass**: entry beacons, perimeter sconces every ~9 blocks at floor+3, interior lamps on a coarse grid (air-only cells, so interiors are never pitch dark).
11. **Lava + reflections (spec §10)** — lava re-textured as the **layered magma recipe** (dark basalt crust plates `#1C1716`/`#2E2522` + `#FF4D00`→`#FFA600`→`#FFF08A` molten fissure veins + bevel, 7 layers) at T5 light; the GL gate asserts **2.45–2.48% molten-orange pixels** (a flat/dark tile fails). Water keeps SSR with the guaranteed **procedural sky fallback** when SSR misses or is off (Schlick-weighted), glass keeps its Fresnel/refraction pass.

### P2 — Worldgen, UX, templates
12. **Landmarks spawn (spec §11)** — the region grid drops **24 → 11 chunks** (384→176-block spacing; occupancy 0.60→0.85); the hard slope rejection (max-min > 12) is replaced by **terrain grading**: the stamp flattens a clean terrace at the graded median height (fill up / cut down inside the footprint) so landmarks read as deliberately sited, with foundation skirts absorbing the residual (true cliffs > 22 still refuse); **the spawn region always hosts a landmark at a polar 150–250-block radius** (headless-gated: dist=187 for the test seed) so every new world has one findable early; the **legacy box-ruins generator (WorldGen type-4 roll) is removed entirely** (the playtest "useless box rectangular buildings" — the data-driven RuinGenerator with interiors/loot and the three landmarks replace it); `/locate <landmark>` prints coordinates + cardinal direction + distance.
13. **Boss locator (spec §12)** — shows for **live spawned bosses AND the nearest undefeated arena** (Valkor foundry + colossus blast hall) on CALM/STANDARD, with icon + **distance in meters + elevation arrow**; the Iron Colossus stealth flag now only hides on **HARSH**; defeat tracking moved onto `GameState.defeatedFoundries/defeatedForges` so the HUD and the spawn logic share one truth.
14. **Inventory controls (spec §13)** — creative clicks use **cursor-stack semantics** (left-click picks a full stack onto the cursor; clicks on hotbar slots place/merge/swap; **shift-click inserts into the first OPEN slot — never silently overwrites**; hover+1..9 swaps the hovered slot with hotbar n; the creative panel gained a hotbar row + cursor rendering). Survival grid keeps pick/split/swap/quick-move.
15. **Catalog + crafting (spec §14)** — raw placeholder names get real display names (**untitled_7d59 → "Deepstrata Panel"**, **untitled_a874 → "Relic Conduit Tile"**); the survival drawer is now a **RECIPE BOOK** with **live owned/required counts per ingredient** (`+3x copper(5)` when covered, `-2x timber(1)` when short) and craft-on-click; 153 blocks / 10 machines / all lighting tiers remain craftable; the Codex's Crafting & Machines tab documents the production line.
16. **Templates (spec §15)** — `bf.world.TemplateManager` + `/template pos1|pos2|save|load|list|delete|undo|clear`: region capture (48³ bounded) saves **blocks + non-cube forms + machine cells** to `templates/<name>.json`; **4 built-in starter templates ship** (`hydro_power_station`, `foundry_smelter_bay`, `perimeter_floodlight_tower`, `starter_workshop` — 52–239 cells each, including machine + torch + shaped cells); Creative RMB **ghost-stamps instantly at the aimed block** with **R rotation + 5-level undo**; a Survival `materialsNeeded` checklist maps block→missing-count against the live inventory (the blueprint-anchor hologram path reuses the existing ghost-shell renderer, proof-shot gated).

---

## 3. Contract integrity (Phase 5–8 non-regression)

- **80-byte std140 `GameplayStateUBO` binding 0 and 784-byte `DynamicLightsUBO` binding 1: bit-for-bit untouched** — the lantern/fixtures still only append through `DynamicLights.add`.
- **Bounded-energy PBR:** vEmis ∈ [0.15, 6.0], specular firefly clamp, bloom threshold, AgX day/night luminance bands — all re-verified green in GLBootTest (block/smooth means 130.3/115.1, day p7 110.0, night 95.4, Valkor 20271 body + 3564 emissive px, shockwave 5051 px, factory 25037 cyan + 2765 warm, dome 41576 optic-cyan, flinch-in-beam true).
- **RenderType-3 parity** for the new lighting blocks (sconce is cross-rendered non-occluder; lamp is a solid lit cube).
- **Zero per-frame parsing:** templates/structures/recipes/keybinds/settings parse at boot; the frame path reuses pooled buffers and cached query objects.
- **GL 4.5 Core cleanliness: 0 GL debug errors** across the full gate on Mesa/llvmpipe (Xvfb 640×360), including the new query ring, POM toggle, shape meshes, template ghosts and the HUD telemetry pass.

## 4. Verification results

### 4.1 HeadlessTest — **392 passed, 0 failed** (Phase 8 baseline 366 → +26)

New `phase9Checks`: basin breach flows within 10 ticks + sloped heights + sleep-guard liveness; LOW/ULTRA preset matrices; NO Ctrl defaults + sprint/sneak/jump mapping; all 12 forms mesh + form/orientation round-trip + shaped-neighbor-never-culls gate (5 faces) + stair/slope walkable collision boxes + raycast-through-empty-half; 3-axis SurfaceNets watertightness (0 holes) + nonzero seam-surface; five-tier light table + cross-chunk BFS (9/10 across the seam); spawn-region landmark at 150–250 blocks + REGION == 11; creative first-open-slot no-overwrite; 4 built-ins ship with machine/shape/torch cells + rotated stamp round-trip; arena trackability on STANDARD; layered-lava recipe. Updated legacy gates: 153 blocks (wall_sconce 151, ceiling_lamp 152), archived_tablet light 6.

### 4.2 GLBootTest — **BOOT GATE PASSED** (0 GL debug errors, 0 lum-gate failures)

- Phase 5–8 gates all green (same numbers as §3).
- **Phase 9 proof shots (in `screenshots/`):** `boot_p9_water_breach.png` (11 flowing cells through the breached wall, on-camera), `boot_p9_shapes.png` (12-form showcase row + stair flight), `boot_p9_lava.png` (layered magma, 2.45% molten-orange gate), `boot_p9_empty_hand_lantern.png` (empty-hand viewmodel + off-hand lantern at night), `boot_p9_perf_hud.png` (F3 telemetry: FPS/TPS/RAM/GPU/passes/world stats), `boot_p9_template_ghost.png` (starter-workshop ghost shells over terrain).
- Live water breach on the GL path: **11 flowing cells** in the dry zone after an 80-tick drain.

## 5. Modified / added file inventory

| File | Change |
|---|---|
| `src/main/java/bf/world/World.java` | **unpackX root-cause fix**, `fluid.wake` routing, `shapeAt`/`setShape`, shape-clear on replace |
| `src/main/java/bf/world/FluidSystem.java` | diagonal wake + `wake()`, sleep guard (`canMoveMass`), 1024-cell tick cap, `flowVector` (current push) |
| `src/main/java/bf/entity/Player.java` | buoyancy comment + current push from `flowVector` |
| `src/main/java/bf/world/Chunk.java` | `shapeData` sidecar + get/set/hasShapes |
| `src/main/java/bf/world/ShapeMesher.java` | **new** — 12-form geometry library + mesh emission + collision/raycast boxes |
| `src/main/java/bf/world/Mesher.java` | shape routing, shape-aware face culling + same-id merge fix, full-occluder AO helper |
| `src/main/java/bf/world/SurfaceNets.java` | shaped cells excluded from density mesh; MesherExtras routes shapes |
| `src/main/java/bf/world/BlockView.java` | `shapeAt` default |
| `src/main/java/bf/phys/Physics.java` | sub-block AABB collision + shape-aware `obstacleTop` |
| `src/main/java/bf/phys/Raycast.java` | shape-fitted ray selection |
| `src/main/java/bf/world/ChunkManager.java` | shape sidecar restore from save v5 |
| `src/main/java/bf/world/save/SaveManager.java` | **schema v5** (`shapes` BLOB, sparse records) + extras read |
| `src/main/java/bf/gfx/Renderer.java` | frustum-gated blits, zero-alloc visible list/comparator/VP, GPU query ring + draw-call counter, VRAM/GPU-name telemetry, viewmodel 68° projection, POM toggle uniform, Settings poll |
| `src/main/java/bf/gfx/Settings.java` | **new** — LOW..ULTRA presets + persisted toggles |
| `src/main/java/bf/gfx/HandRenderer.java` | empty-hand geometry, weapon-only rig, held-shape rendering, distinct tool/potion poses |
| `src/main/java/bf/gfx/Hud.java` | F3 perf/telemetry overlay; boss locator (live + nearest undefeated arena, stealth only on HARSH) |
| `src/main/java/bf/ui/Menu.java` | **Codex crash fix** (row mapping), tabbed scrollable Codex, GRAPHICS + REBIND pages |
| `src/main/java/bf/ui/Inventory.java` | creative cursor-stack + first-open-slot insert + hover 1-9 swap + hotbar row rendering; Recipe Book counts |
| `src/main/java/bf/ui/CommandDispatcher.java` | `/locate` `/perf` `/preset` `/pom` `/template` |
| `src/main/java/bf/world/TemplateManager.java` | **new** — region capture/save/load/rotate/stamp/undo + 4 built-ins |
| `src/main/resources/templates/*.json` | **new** — the 4 built-in templates |
| `src/main/java/bf/game/Keybinds.java` | Ctrl purge + Linux-safe defaults + hard scrub + keyName |
| `src/main/java/bf/game/InputController.java` | menu scroll, rebind capture, H/X/R/G keys, hover-swap, creative stamp path |
| `src/main/java/bf/game/GameState.java` | telemetry fields, shape-chisel state, defeat sets |
| `src/main/java/bf/game/BlockRegistry.java`/`Blocks.java` | 153 blocks (sconce 151, lamp 152) |
| `blocks.json` | 5-tier lights, layered lava, renames, wall_sconce + ceiling_lamp |
| `src/main/java/bf/Main.java` | **global crash handler + crash-safe frame loop**, Settings boot apply, TPS/RAM telemetry, help text |
| `src/main/java/bf/debug/HeadlessTest.java` | `phase9Checks` (+26) + count/tier updates |
| `scripts/GLBootTest.java` | 6 Phase 9 proof shots + lava gate + stage chunks |

## 6. How to run

```
./gradlew run                                            # game
java -cp build/classes:… bf.debug.HeadlessTest            # 392 checks
javac scripts/GLBootTest.java … && Xvfb :99 && DISPLAY=:99 java GLBootTest   # boot gate + p9 shots
```

New commands: `/locate <landmark>` · `/template pos1|pos2|save|load|list|delete|undo|clear` · `/preset low|medium|high|ultra` · `/pom on|off` · `/perf on|off`. New keys: **R** (rotate shape/template), **G** (cycle shape form), **C** (sneak), **X** (step-assist), **H** (controls overlay), **1–9 hover-swap** in inventory, **F3** (perf overlay). ESC → **GRAPHICS** (presets) / **CONTROLS → REBIND KEYS** / **GUIDE / CODEX** (tabbed, scrollable — and it no longer quits the game).

**Phase 10 hooks:** the shape sidecar is ready for authored structure forms at full fidelity (the two shipped exports now stamp forms — the remaining fidelity gap is per-form orientation semantics from the studio exports, currently mapped to yaw quarters); the template system is one UI panel away from a dedicated Creative stamp browser; `materialsNeeded` is ready to drive a Survival checklist HUD; the audio backend seam still awaits `org.lwjgl:lwjgl-openal`.
