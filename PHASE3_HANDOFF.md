# STRATA — Phase 3 Completion Handoff Report
**Physics Core, Volumetric Fluids & Procedural Ruin Engine**
Repo: `terraflux` (package `bf.*`) · Java 21 · LWJGL 3.3.4 · OpenGL 4.5 Core · SQLite

---

## 0. CRITICAL REGRESSIONS FIXED BEFORE PHASE 3 (both reproduced and verified fixed)

### 0.1 "Unable to place any blocks" — TWO stacked root causes, both fixed
1. **`World.raycastSmooth` returned `hit == adjacent == the same solid cell`.**
   The trilinear density isosurface cuts through cell *interiors* (a flat slab's
   surface sits mid-cell), so the old `±0.01` offsets around the crossing never
   left the crossing cell. Placement always targeted the solid terrain block,
   which `Blocks.replaceable()` rejects — silently, every time, in smooth mode.
   Fixed convention: `hit` = refined crossing cell; `place` = first DISTINCT
   cell marched toward the **non-solid side** (backward for air→solid entries,
   forward for solid→air exits), with a dominant-axis fallback for glancing
   rays. `bf.debug.HeadlessTest` now locks this in
   (`smooth raycast returns [surface cell, DISTINCT air cell]`).
2. **`blocks.json` `air` was missing `"replaceable": true`** —
   `Blocks.replaceable(0)` evaluated false, so the place condition failed **in
   BOTH mesh modes** (this is what you were hitting in BLOCK mode).
   Fixed in data AND defensively in code (`id == 0 → replaceable`).

### 0.2 The yellow-orange "lava hyperplane" — liquid VAO stride corruption
`Renderer.uploadBuffers` passed hardcoded `6` as the liquid vertex size while
`VertexFormat.LIQUID_FLOATS` is **7** (`pos3 sky blk emis lvl`). `makeVao` fell
into `applyPosLightLayout()` (stride 16 bytes vs the real 28), so every liquid
vertex after the first reinterpreted the stream: positions exploded into giant
stretched triangles across the terrain, and the misread `vEmis` floats flipped
fragments into `water.frag`'s **lava branch** → yellow-orange wedges that
covered the screen whenever you faced water. Fixed: `makeVao(b[3],
VertexFormat.LIQUID_FLOATS, ...)`. Verified by a yaw-sweep screenshot regression
(the wedge field at yaw 240 is gone; water renders as water).

---

## 1. Phase 3A — Event-Driven Structural Integrity, Strain Warnings & Ghosts

| File | Status |
|---|---|
| `blocks.json` | Every block carries `mass`, `maxHorizontalSupport` (Dirt/Sand 1, Timber/Planks 4, Stone/Brick 5, Iron/Reinforced 10, Bedrock/**monolith_plating** −1), `compressiveStrength`; optional `dropId`/`dropCount` (glass shatters, cracked/mossy bricks → cobblestone, rubble → cobblestone, **coal_ore stays a block** for Phase 4 crushers) |
| `Blocks.java` / `BlockRegistry.java` | `COUNT = 111`; `MONOLITH_PLATING=109`, `RUBBLE=110`; structural accessors `mass/maxHorizontalSupport/compressiveStrength/dropKey/dropCount/structural` |
| **`bf/phys/StructuralSystem.java`** (new) | Event-driven solver. **Zero idle CPU cost** — dirty seeds enqueued from `World.setBlock`, fluid erosion hooks, `/stress`. Per seed: bounded box (±16 h / ±20 v) → anchors (y ≤ SEA, sup −1 blocks, conservative box-edge cells so chunk borders never false-collapse) → **0-1 BFS** (vertical free, horizontal +1) → **load-flow accumulation** (carried mass splits across potential supports: bulk terrain stays safe, true pillars/cantilevers concentrate load) → `stressRatio = max(hDist/support, carried/compressiveStrength)` cached as `Chunk.stress` 0..255 |
| Graceful strain (`0.75 ≤ ratio < 1.0`) | Hairline stress cracks in `chunk.frag` (procedural vein mask) + throttled "STRUCTURAL STRAIN DETECTED" creak toast. Strained blocks **do not vanish** (audit fix #2) |
| Staggered collapse (`ratio ≥ 1.0`) | Rate-limited **max 16 blocks / 20-TPS tick**, progressive cascade (a peeled shelf re-queues the newly-overloaded cells), recovery hysteresis 0.9 |
| **`bf/entity/FallingBlockEntity.java`** (new) | Gravity fall, cell-descent landing, **impact damage** to player + mobs under the landing cell (`IMPACT_DMG_PER_BLOCK = 1.6`, cap 14), solidifies into the original block — or **rubble** when the fall exceeds 9 blocks; player-placed provenance carried through |
| **`bf/world/BlueprintGhostManager.java`** (new) | Player-placed tracking via per-chunk `Chunk.playerPlaced` BitSet. Collapse/combat/explosion destruction of player-placed blocks records a cyan **Reconstruction Ghost** `(x,y,z,blockId)` (mining never does). Right-clicking a ghost with the matching block **snaps it back and consumes 1 item** |
| Structural Stress Visor | **V** key (or `/visor`) toggles `u_visorLensMode` 0↔2 through the 80-byte `GameplayStateUBO`. `chunk.frag` tints emerald (0.0) → amber (0.5) → crimson (0.9+); stress rides the existing vertex ao slot (bands 8..23, zero new vertex floats — see architecture notes); `Hud` draws the pulsing "VISOR: STRUCTURAL STRESS" badge |

## 2. Phase 3B — Volumetric Fluids & Hydrostatic Head Pressure
| Item | Status |
|---|---|
| **`bf/world/FluidSystem.java`** (new) | Fluid sim fully extracted from `World.java` (queue, levels 1..8, lazy sources, lava/water interaction, edge-aware wake-up) — byte-for-byte the same deterministic behavior, now with **erosion hooks** feeding the StructuralSystem. `World` keeps thin delegates (`tickFluid`, `scheduleFluid`, `wakeGeneratedWater`) so nothing else moved |
| **`getHeadPressure(x,y,z)`** | Vertical connected liquid column height, **1..32** (0 = not liquid) — the Phase 4 Hydroelectric Turbine contract + `/stress` F3 telemetry |
| Liquid surface heights | `Mesher.heightOf` now maps levels to **0.12..0.94**; corners shared with a cell that has liquid above read 0.94 (submerged columns stay watertight). Rivers, waterfalls and player dams show visible level gradients |

## 3. Phase 3C — Physics-Verified Procedural Ruin Engine
| Item | Status |
|---|---|
| **`src/main/resources/ruins/*.json`** (5 templates) | `vanguard_stasis_pod` (micro, loot: lantern + archive_tablet + sticks), `lattice_relay_pylon` (micro), `stone_aqueduct` (meso, live water channel), `collapsed_smelter_hall` (meso, scorched pillars + coal heat beds), `cold_forge_monolith` (macro) — palettes, footprints, biome gates, per-chunk chances, damage, loot tables, lore vignettes |
| **`bf/world/gen/RuinGenerator.java`** (new) | Data-driven archetypes parameterized by the JSON. **Foundation extrusion**: every footprint column casts `smooth_stone` down to solid ground before stamping. **Pre-bake structural validation** during `WorldGen.decorate`: the finished ruin is stress-checked and overloaded spans crumble to rubble *before* `Stage.DECORATED` completes — **zero chunk-load collapse storms** (locked by test `pre-bake validation: zero failing structural cells after decoration`) |
| Cold Forge Monolith | Whole arena floor + skirt = **resonance-locked monolith plating** (hardness −1, sup −1 → no pit/pillar cheese); perimeter wall with sea-lantern notches; **destructible** stone-brick interior pillars; amethyst boss pad |
| `archive_tablet` | `items.json` (category **ARCHIVE**, stack 16, cyan-on-slate sprite), right-click scan toast, stasis-pod/ruin loot |
| Loot | Ruin caches register into `World.pendingLoot` and materialize as physical ItemEntities on first player proximity (sea-lantern cache marker) |
| QA | `/ruin <id|list>` spawns any template at the player position |

## 4. Phase 3D — MeshSnapshotPool & SQLite v3
| Item | Status |
|---|---|
| **MeshSnapshotPool** | Bounded pool of **16** reusable 3×3 snapshot buffers in `ChunkManager` (`leaseSnapshot`/`releaseSnapshot`, refill in place). Structural-collapse and fluid-cascade remesh bursts no longer allocate ~13 MB/frame of snapshot churn; oversubscribed jobs fall back to allocation. Test: warm pool serves a full remesh wave with **0 new allocations** |
| **SQLite schema v3** | `chunks` table gains `placed BLOB` (playerPlaced BitSet) + `ghosts BLOB` (16-byte ghost records). `migrateToV3()` ALTERs legacy v1/v2 databases in place via PRAGMA check — **v1→v2→v3 migration loss-free** (locked by tests). `schema_version = 3`; Main restores extras through `ChunkManager.createChunk` |
| Commands | `/visor on|off`, `/stress` (targeted block mass/cantilever/compressive/stress/carried + fluid head pressure + solver telemetry), `/ruin <id|list>` |

## 5. Verification & Gate Results

- **HeadlessTest: 169 passed, 0 failed** (Phase 2 was 127 → **+42 Phase 3 tests**):
  - smooth-raycast `[hit, DISTINCT adjacent]` convention + simulated RMB placement end-to-end (+ blocky-mode normal check) — the regression locks
  - cantilever failure threshold, cantilever-root safety, **graceful strain band without collapse**, compressive pillar crush, staggered collapse queue → FallingBlockEntity spawn → landing re-solidify
  - ghost record/refuse-mismatch/snap-rebuild/consume + "mining never ghosts" + "worldgen never ghosts"
  - hydrostatic head pressure (1..32), air = 0, deterministic flow after extraction
  - ruin engine: 5 templates, pod loot, QA stamp, plating anti-cheese, pre-bake zero-failure, foundation extrusion
  - MeshSnapshotPool retention/warm-pool/no-alloc + pooled-vs-fresh mesh equality
  - SQLite v3 extras roundtrip + v1/v2 → v3 migration
  - stress encoding lossless/decodable, structural fields complete, new blocks registered
- **Real OpenGL 4.5 boot gate: PASSED** — all shader programs compiled (incl. the updated `chunk.frag` with `u_visorLensMode` + `uGhost`), **zero GL debug errors** across block + smooth mode sessions with visor toggling and a live ruin stamp; clean shutdown.
- Visual regression evidence: `boot_block_normal.png` (no wedge field), `boot_block_visor.png` (heatmap active).

## 6. Architecture Notes for Phase 4

1. **Stress rides the vertex ao slot** (bands 8..23 in `Mesher.encodeAO`; shader decodes before AO/warm-light math). No vertex-format change, no new UBO fields. Chunks remesh only when the quantized stress band (16 levels) changes, so the visor stays cheap.
2. **`u_shockwaveOriginTime` remains reserved** (zero-filled each frame) — boss slams can drive it without further plumbing. `u_visorLensMode = 1` (Electrical) is reserved for Phase 4; the UBO contract (80 bytes, `std140, binding = 0`, identical declaration in every consuming stage) is untouched.
3. **StructuralSystem is worldgen-aware**: ruins pre-validate before `DECORATED`; box-edge anchoring makes streaming borders conservative (no collapse storms at chunk loads).
4. **`world.structural` is final on World** and listener-driven — Main wires toasts/FallingBlockEntity/ghosts; headless tests wire their own listeners. The ghost pipeline persists through the v3 DB via `ChunkManager.createChunk`.
5. **FallingBlockEntity renders through `HandRenderer.renderFalling`** (13-float chunk shader, no new program) — the same path ItemEntities use; `renderer.fallingBlocks`/`renderer.ghostList` are fed per frame by Main.
6. **Coal ore still drops as a block** (`dropId` table ready for Phase 4 crushers/smelters). Projectile remains the lightweight base class for future falling-debris reuse; ItemEntity keeps per-cell sky/block lighting.
7. Fluid erosion → structural intake is wired in `FluidSystem.setFluid/removeFluid`; dams that unblock columns now trigger revalidation.

## 7. Exact File Inventory (Phase 3 delta)

**New:** `bf/phys/StructuralSystem.java`, `bf/entity/FallingBlockEntity.java`, `bf/world/BlueprintGhostManager.java`, `bf/world/FluidSystem.java`, `bf/world/gen/RuinGenerator.java` (+ `bf/world/gen` package), `src/main/resources/ruins/*.json` ×5
**Modified:** `blocks.json` (+2 blocks, structural + drop fields), `Blocks.java`, `BlockRegistry.java`, `Atlas.java` (monolith/rubble paints), `Chunk.java` (stress/stressLoad/playerPlaced/ghosts), `World.java` (fluid delegation, structural hooks, stressAt, pendingLoot, savedExtras, ruin wiring), `BlockView.java` (`stressAt`), `Mesher.java` (heights 0.12..0.94, corner submersion rule, `encodeAO`), `SurfaceNets.java` (stress encoding), `MeshSnapshot.java` (stress copy + pooling refill), `ChunkManager.java` (MeshSnapshotPool, extras restore), `SaveManager.java` (v3), `ItemRegistry.java` (+ARCHIVE), `items.json` (archive_tablet), `InputController.java` (V key, ghost snap, tablet scan, data-driven melee), `CommandDispatcher.java` (/visor /stress /ruin), `Hud.java` (visor badge), `HandRenderer.java` (renderFalling), `Renderer.java` (liquid VAO fix, visor, ghost pass, falling blocks), `chunk.frag` (stress decode, hairline cracks, visor heatmap, ghost pass), `Main.java` (wiring + banner), `HeadlessTest.java` (+42 tests)

**Melee decision implemented:** damage/poise/stamina/reach are fully data-driven from `items.json` weapon stats; unarmed fallback `2.0 + 0.25·level` (+half tool attack for non-weapon tools). Tier progression is mechanical.

[PHASE 3 COMPLETE — READY FOR PHASE 4 ARCHITECT REVIEW]
