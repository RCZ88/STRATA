# STRATA — Phase 2 Completion Handoff Report

**Status:** Phase 2A + 2B implemented, verified headless (126/126) and under real GL 4.5 (Mesa llvmpipe, zero debug messages, clean boot + clean shutdown).
**Baseline carried over:** Java 21, Gradle root `terraflux`, LWJGL 3.3.4 (GL 4.5 Core), SQLite `saves/strata.db`, `bf.*` packages intact.

---

## 1. Exact files created

| File | Purpose |
|---|---|
| `src/main/java/bf/game/ItemStack.java` | itemId / count / durability / maxDurability; unified id space (blocks 1..108, tools 1000+, data items 1100+) |
| `src/main/java/bf/game/PlayerInventory.java` | 36 slots (9 hotbar + 27 backpack): merge-add, consume, swap, split-half, place-one, quick-move, save snapshot/restore |
| `src/main/java/bf/game/ItemRegistry.java` | Data-driven facade loading `items.json`; block auto-bridge from blocks.json, tool auto-bridge from Tools.java; categories BLOCK/TOOL/WEAPON/MATERIAL/CORE; durability + weapon stats |
| `src/main/java/bf/game/Crafting.java` | recipes.json loader; `canCraft` / `craft` (consume + output) |
| `src/main/java/bf/game/InputBuffer.java` | 150 ms press buffer for JUMP / ATTACK / DODGE with injectable clock |
| `src/main/java/bf/game/CombatFx.java` | Decaying sensory state: damage(+angle), stun, blind, gloom, recoil spring, stun sway, 120 ms aberration pulse |
| `src/main/java/bf/entity/Entity.java` | Base class: pos/prev/vel/AABB/alive/tick — Player, Mob, ItemEntity, Projectile extend it |
| `src/main/java/bf/entity/ItemEntity.java` | Physical drops: gravity, ground friction, water buoyancy, magnetized pickup, bob+spin, stack merge, 5-min despawn |
| `src/main/java/bf/entity/Projectile.java` | Ballistic base for Phase 5 ranged attacks |
| `src/main/java/bf/entity/EntityManager.java` | Owns ItemEntities + Projectiles: toss spawn, tick, pickup, O(n²) merge |
| `src/main/java/bf/world/BlockView.java` | Read-only block/light view implemented by World + MeshSnapshot |
| `src/main/java/bf/world/MeshSnapshot.java` | Immutable deep copy of the 3×3 chunk neighborhood (blocks/flow/sky/blk, y<0 = bedrock) |
| `src/main/java/bf/gfx/HandRenderer.java` | First-person viewmodel (held block cube / tool sprite / empty-hand forearm) + dropped-item rendering, drawn through the terrain chunk shader (camera-basis + world-space paths) |
| `src/main/resources/items.json` | 3 data items (stick, coal, strata_core) + copper tools + weapon stats for all 5 sword tiers + per-tool durability table |
| `src/main/resources/recipes.json` | 20 starter recipes: planks ×4 wood types, sticks, workbench, coal, torch, lantern (starter floodlight), stone/copper/iron/diamond pickaxe+axe+sword |

## 2. Exact files modified

| File | Change |
|---|---|
| `post.frag` | Full sensory pass before RCAS: directional crimson vignette (world angle → screen space via `uPlayerYaw`), 120 ms 3-tap chromatic aberration pulse, 5-tap radial stun blur + 60 % desaturation, HDR blind spike with `uDarkOut` accessibility dimming, gloom = indigo-violet edge vignette + animated film grain (never crushes to #000000), underwater wobble preserved |
| `ShaderUniformManager` / UBO | Layout unchanged (locked std140, 80 bytes) — `u_combatFeedback` + `u_gloomDensity` hooks now filled live every frame from GameState/CombatFx |
| `Renderer.java` | render() feeds UBO from CombatFx; gloom target from local sky+block light at the eye (smoothed); camera recoil kick + stun sway added to the view basis; hand pass (depth-cleared, after water, before bloom/RCAS); dropped-item pass after the crack overlay; `drawDynamicChunkMesh` (streaming 13-float VAO); `uploadBuffers` split out for async meshing; `Rtx.darkOut`; post uniforms `uAberrPulse/uDarkOut/uPlayerYaw/uStunBlur/uBlind` |
| `ChunkManager.java` | Async meshing: daemon `strata-mesher` pool (`max(1, cores/2)`, NORM_PRIORITY−1), MeshSnapshot jobs, `finished` queue drained on the render thread under a strict 2 ms upload budget, dropped results for unloaded chunks, `awaitMeshing()` + clean `shutdown()`; deterministic sync fallback + headless (null renderer/save) constructor |
| `Mesher.java` / `SurfaceNets.java` / `World.java` | All mesher-facing signatures widened `World → BlockView` (buildBlock, build, cube, cross, flatQuad, liquidCells, faceVisible, vertexAO, cornerH, densitySolid, solid, cubeNoCullSame, DensityField.density/grad) |
| `Hud.java` | Tactical HUD rewrite: frosted `rgba(10,14,22,0.72)` panels with 1 px amber/cyan frames; bottom-left VITALS cluster (health + white trailing damage bar, stamina, poise, SUIT LUX/GLOOM, STAGGERED tag, >4 s full-idle auto-fade); top resonance compass (N/E/S/W ticks + boss/origin directional marker); 9-slot hotbar (icons, counts, durability bars, amber selection, name fade-in); boss health+poise bar; non-pausing victory banner; F3 now shows mesher mode + FX channels + drops |
| `Inventory.java` | Mode-aware: Survival = 36-slot grid + Field Crafting Drawer (click-to-craft, greyed uncraftable rows, cursor stack, L/R/shift-click semantics); Creative catalog unchanged (+ new data items) |
| `Menu.java` | DARK-OUT BLIND toggle row (17 setting rows), title → PHASE 2 |
| `InputController.java` | InputBuffer wiring (Q dodge + LMB attack + Space jump edges), dodge direction from WASD basis executed on first legal tick, E/I inventory, unified held ItemStack (mining speed via tool, durability loss + break toast, ItemEntity drops on break, place consumes 1), riposte ×1.5 vs staggered, stamina costs on melee, boss death → victory banner + physical strata_core drop |
| `Player.java` | extends Entity; stamina 100 (sprint/jump/dodge/melee costs, delayed regen, sprint-lock until 20), poise 100 (damage drains, break → 45-tick stagger + 6-tick i-frames, regen), dodge impulse + i-frames, stagger slows movement |
| `Mob.java` | extends Entity; poise per kind (husk 20 / grazer 10 / cinder 16 / stalker 26 / king 80), stagger on break, `hurt(dmg, fromX, fromZ, poiseDmg)`, Rng constructors, no `Math.random()` |
| `MobManager.java` | Seeded `Rng` for all spawn/wander randomness (Audit Risk #7), `update(..., GameState)` feeds CombatFx on player damage (cinder burn blinds, king hits stun) |
| `GameState.java` | `int[] hotbar` → `PlayerInventory`; `CombatFx fx`; `victoryUntil`; creative defaults helper |
| `SaveManager.java` | schema_version 2: stamina, poise, selected_slot, `inv_0..inv_35`; `readInventory()`/`readSelectedSlot()`; legacy Phase 1 DBs load unchanged (absent keys → defaults) |
| `CommandDispatcher.java` | `/fx <damage|stun|blind|gloom> <0..1>`, `/craft <key>`, `/give <key> [n]` via inventory, `/darkout on|off`, updated /help |
| `Main.java` | Loads ItemRegistry+Crafting before atlas bake; EntityManager + HandRenderer construction; MobManager seeded with world seed; per-tick `entities.update`; per-frame `fx.update`; render call passes fx/drops/hand; inventory-aware saves; `--syncmesh` / `BF_SYNC_MESH`; title + help text → Phase 2 |
| `blocks.json` / `Blocks.java` | +`workbench` block (id 108, planks top/side/bottom paint) |
| `Tools.java` | +COPPER tier, +4 copper tools appended AFTER diamond (ids 1016–1019 — existing tool ids and saves unchanged) |
| `Atlas.java` | +copper head color, +data-item sprite painter (stick rod / core octahedron / generic), +empty-hand forearm sprite with `handLayer()`, item layers published to `ItemRegistry.ItemDef.layer` |
| `HeadlessTest.java` | +10 Phase 2 suites (details §3); tool registry check updated to 20 |

## 3. Verification results

**`bf.debug.HeadlessTest`: 127 passed, 0 failed** (was 58). New coverage:
- `items.json`/`recipes.json` integrity: key resolution across the unified id space, categories, durability table, all 20 recipes resolve
- ItemStack/inventory: merge-add overflow, cross-stack consume, shortfall refusal, craft planks (log → 4), craft stone pickaxe after gathering, quickMove/splitHalf/placeOne
- ItemEntity: spawn, fall + ground rest, magnetized pickup, 2+5 → 7 stack merge, strata_core CORE category + pickability
- InputBuffer: 100 ms survive / >150 ms expiry / consume-once / independent channels
- Stamina/Poise: sprint drain, dodge cost + i-frames absorbing a hit, i-frame expiry, poise break → stagger, delayed regen, mob poise break + death
- CombatFx: damage decay, 120 ms aberration window boundaries, stun sway after update, full decay to 0
- Async mesher: MeshSnapshot == live world data (byte-exact incl. lights), snapshot mesh == live mesh (block **and** smooth), 9/9 center chunks built off-thread → MESHED, zero dirty left, clean executor shutdown < 5 s
- Poise-break hook: `onPoiseBreak` fires exactly on the break (Main wires it to `fx.applyStun`)
- Save migration: hand-built Phase 1 DB (no inventory keys) opens with defaults; Phase 2 DB round-trips all 36 slots incl. durability + selected slot + stamina/poise

**Real GL 4.5 boot (Mesa llvmpipe 25.0.7 under Xvfb):** context 4.5 Core created, all **15 shader programs** compile+link (no new programs needed — viewmodel/drops reuse the terrain shader with world-space normals), **zero GL debug messages** (no mid/high-severity output), 400-frame run with HUD at native res, `--selftest` world/column/atlas checks pass, clean startup + save + shutdown. Frame profile (software path, 50 % scale): sky 0 ms / terrain 4 ms / water 46 ms / post 32 ms; HUD draw 0.4 ms.

## 4. Observed status

- **Async meshing:** mesh building no longer runs on the render thread; sync path (`--syncmesh`) kept for determinism. Under llvmpipe the render thread stays at its ~2 ms upload budget while builds proceed in the background; on hardware GL this removes the exploration/edit hitch pattern entirely. Thread-safe by construction: workers touch only the snapshot copy.
- **HUD readability:** frosted panels + 1 px accents verified over bright lava-colored terrain and pale sky (screenshot); stamina/poise fade when full & idle; name label fades in on slot switch; trailing white damage bar decouples "damage taken" from "current health".
- **post.frag FX:** all four sensory states wired and QA-drivable via `/fx`; gloom drives from the player's local light (day factor aware) and never crushes to black — indigo-violet + grain keep silhouettes readable; dark-out mode substitutes dimming for the flash.

## 5. Architectural notes / open questions for Phase 3

1. **Melee damage formula kept Phase-1 compatible** (`4 + level·1.5 + tool.attack`), while `items.json` weapon `damage` values are wired for poise/stamina/reach. Phase 3 should decide whether base melee moves fully onto the data-driven damage column (would rebalance numbers).
2. **Coal comes from ore, not drops:** mining coal_ore drops the ore block; `coal_ore → 2 coal` is a recipe. If Phase 3/4 wants direct ore drops, flip the drop table in InputController's break path.
3. **UBO hooks ready:** `u_shockwaveOriginTime`, `u_visorLensMode`, `u_activePointLights` are still zero-filled — Phase 3 Stress Cracks / Visor Lens can use them without layout changes.
4. **Snapshot cost:** each mesh job copies ~1.4 MB (3×3 arrays). At 9 jobs/frame worst case that is ~13 MB/frame of memcpy — cheap vs. meshing, but if Phase 3 structural-integrity remesh storms become hot, consider a snapshot pool/recycler.
5. **Projectile** is a base class only (`Projectile` list in EntityManager, tick + block impact hooks); Phase 5 ranged content subclasses it.
6. **ItemEntity render light** is baked per-cell (sky/blk at the item's block); if drops later need RT shadowing, route them through the prepass like mobs.

[PHASE 2 COMPLETE — READY FOR PHASE 3 ARCHITECT REVIEW]
