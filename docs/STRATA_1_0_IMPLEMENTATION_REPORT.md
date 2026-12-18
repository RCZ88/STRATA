# STRATA 1.0 — CRITICAL FIX & UI/PERFORMANCE OVERHAUL IMPLEMENTATION REPORT

Round: STRATA 1.0 (on the R15 baseline `f86c23b`). Commits this round: wave 1
`3822f85`, wave 2 `aafbf5d`, battery `3eb03d7`, evidence `1e3e723`, release (this
commit). Verification: **HeadlessTest 1791/0** (1759 baseline + 32 new R16
checks), **GLGate uiprod 39/0**, **GLGate f3 8/0 (new mode)**, GL debug errors 0,
VLM-assisted visual audits of every capture.

The mission's five tasks, each traced to root causes and closed with evidence:

## TASK 1 — Memory leaks, RAM exhaustion, lag spikes

Four audit passes (World/Mesher/Physics/Renderer/MobManager/Combat) found the
real hot-loop allocators. There is no fastutil in the project and no
Vector3f/BlockPos in hot paths — the equivalent churn was boxed `Long`s,
per-node `new long[]`, AABB storms, direct-`ByteBuffer.allocateDirect` per
frame, and the mesher's varargs path. All eliminated with in-repo primitive
collections (`bf.util.LongRing`, `LongOpenHashSet`, `LongIntMap`, `LongObjMap`)
and thread-local scratch pools. Behavior byte-identical (deterministic physics
audit + mesh parity checks green; the R16 allocation guard measures
**105 B/tick steady-state** across a live mob+relight loop).

Key fixes: mesher varargs `vert(float...)` removed (~4 MB float[13] churn per
chunk rebuild) + per-thread `BufSet` ring; `World` relight/initLight/bfsSpread
BFS queues converted to packed `LongRing`s (the #1 main-thread allocator);
`Physics.move` per-thread scratch (MoveResult + `Aabb.offsetInto/growInto`,
all 21 call sites audited consume-before-next-move); Renderer: frustum /
ghost-pass (was a **176 KB native malloc every frame**) / selection / template /
boss-arrow / denoise scratch preallocated, `meshes.values()` iteration (no Long
boxing), pooled upload buffers; **machineAnims leak fixed** (deleteChunk decodes
packed animKeys + removes, 4096 cap backstop); Main loop COW iterators → index
loops, turret maps → primitive maps, `Menu.liveRegionBody` cached;
`Chunk.stressLoad` (256 KB per EVERY chunk ≈ **330 MB at radius 16**) now
lazily allocated; ChunkManager eviction cap 8→32 when oversized + a
**free-memory guard** (no new gen/mesh submits below 15% free, resume at 20%);
`System.gc()` hints rate-limited to safe transitions (UI open, focus loss,
world load). New metrics: `GcMonitor.allocMbPerSec()` (ThreadMXBean),
`Renderer.vboCount/vaoCount/texCount` live counters (all 19 GL gen sites
paired with deletes). Chunk VBO/VAO lifecycle was audited CLEAN
(upload-swap-delete + deleteChunk + shutdown all match) — the leaks were
CPU-side churn + lazy-alloc RAM, both now closed.

## TASK 2 — Frozen mobs & AI stalls

The audit found there was NO pathfinding at all (steering agents) and five
concrete freeze mechanisms, all fixed:
1. `GloomStalker`/`FeralAutomaton` never decremented `staggerTicks` —
   permanently staggered after the first hit (the reported "unresponsive mob").
2. `unstickTick` existed but was only called by 4 boss subclasses — base
   `Mob.mobTick` now calls it (embedded mobs no longer freeze forever).
3. `EnemyBrain.SEARCH` had no timeout (walk-into-wall-forever) — now bounded
   by `def.searchMs`, plus a 10 s watchdog on ANY brain state (no lockable
   state exists anymore) and the dead `ATTACK` terminal state wired.
4. One mob exception aborted the whole `MobManager` pass every tick (mass
   freeze + toast spam) — per-mob exception fence with 3-strike eviction;
   `EnemyBrain.ensureLoaded` degrades log-once instead of throwing every tick.
5. Chunk-boundary chaos (mobs falling through `-1` space and dying at edges):
   `Mob.isSuspended` until the 3×3 chunks are valid (NPC pattern), checked
   every 10 ticks, no physics while suspended.

NEW `bf.entity.PathFinder`: local A* (25×11×25 region, node cap 900, packed
parallel arrays + int min-heap, zero alloc after warmup) under a
**MobManager-wide 2.5 ms/tick deadline**; requests past the budget DEFER to
next tick while the mob keeps the verified legacy steering (never blocks,
never freezes — R16 proves a 1 µs-exhausted budget aborts in 13 µs).
Stuck detection: 20 ticks without progress → wander reset + brain RETURN.
SlagHound/WeldHound wired to their (previously dead) brain defs. Orphaned
telegraph volumes now cancel on death/stagger. `MobManager.statsLine()` feeds
F3. Boss canon untouched (Valkor water-stun etc. is intended counterplay).

## TASK 3 — Spawn eggs & boss textures (no invisible entities)

Two REAL invisibility bugs found: (a) `spawnMobById` built a bare `Mob` for
boxmodel kinds which matched no renderer case — every mob-type spawn egg of a
boxmodel kind hatched INVISIBLE; now routed through the renderable factory.
(b) `mobModel()` ignored `MODEL_ALIASES` and a null model silently skipped the
render — now alias-chained + warn-once-per-key, and `renderBoxmodelEntity`
renders a cached magenta/black **warning rig** (never invisible, always
logged). Every `egg_*` item now paints a real 19-quad egg glyph (7-slice
silhouette, speckles, rim + specular) with 12-LUT canon palettes:
bramble_sentinel moss `#3f602f` + bark + **amber eye `#ffb830`**; valkor
(+valkor_boss, +iron_colossus) soot steel `#22252a` + molten `#ff6a1a`;
ophir abyssal teal `#32e6ff` + brass `#c79a4b`; solis_zero lumen white
`#eae6df` + prismatic `#1CE8FF` (bramble_sentinel & valkor_boss previously
fell to default gray). All 53 eggs verified non-empty by the battery;
`AssetValidator` gained entity-model-coverage + egg-icon rules and now runs at
boot (`asset_report.json`). The paper-doll-style rotating icon preview reuses
the same projection (Task 4).

## TASK 4 — Full tactical UI overhaul (the pre-C++-shift look, refined)

Kept the Java KitApp JSON document system (the look the owner wants refined)
and rebuilt it: weathered blue-steel surfaces with oxidized-brass edges,
bevels, corner rivets, brackets, scanlines, textured slot hatch — all batched
in the same quad stream, zero per-frame allocation, all previously hardcoded
colors tokenized. Amber `#FFB830` + teal `#1CE8FF` accents preserved per the
mission.

- **INVENTORY (CARGO PACK)**: the 5 mission tabs `[F1: CARGO PACK] [F2: RIG &
  EQUIPMENT] [F3: CALIBRATION & SCHEMATICS] [F4: CODEX & LOGS] [F5: SYSTEM
  SETTINGS]` (+ CHARACTER), one line, no wrap — and the F1-F5 KEYS actually
  switch them on every workspace screen; category chips
  ALL/RESOURCES/TOOLS & GEAR/CIRCUITRY & PARTS/SCHEMATICS combined with the
  search box + match counter; **6×6 pack grid** (36 slots, save additive
  inv_36..44, old saves default-empty) with quantity badges + tier/type/specs
  tooltips; right ITEM ANALYSIS panel with a slow-yaw **rotating 3D preview**
  and the four action buttons: EQUIP TO RIG, CALIBRATE AT LATHE (proximity),
  SALVAGE FOR SCRAP (recipe reverse-lookup, honest disabled reason), DROP
  STACK (Q — and the Q key works).
- **RIG & EQUIPMENT**: the **paper-doll now actually renders** (it was an
  empty placeholder — root cause: the paperdoll element type had no width
  default and drew at 15 px; fixed + VLM-verified mannequin with helmet/torso
  plates/boots, live-updating with equipment), mission slot labels
  (HELMET // VISOR … BOOTS // MAG-BOOTS), loadout HEAD // CUTTER / CAPACITOR
  // ARC CORE / RELIC // WARDEN'S LAMP (D3 display-only), and telemetry:
  INTEGRITY, ARMOR DR %, POISE, HAZARD RESIST (canon hazards are
  GLOOM/THERMAL/PRESSURE/THIN AIR — no "rift" exists in canon armor data, so
  none was invented), GRID LOAD kW.
- **CALIBRATION & SCHEMATICS** reachable again (was orphaned), restyled.
- **SETTINGS**: CONTROLS/GRAPHICS/DISPLAY/AUDIO/SIMULATION tabs; three new
  real SIMULATION settings (world time scale, freeze world clock, autosave
  cadence) wired through a rev-counter push (/time console stays authoritative
  between applies); keybind rows with per-row conflict highlight (rebind
  capture, conflict readout, reset, and settings search all preserved).
- **F11**: `toggleFullscreen` now syncs `DisplayService.noteQuickToggle` — the
  display screen's CURRENT line can never disagree with the real window and a
  manual toggle cancels an in-flight 12-second confirm.
- **FONTS/NEATNESS (the owner's note)**: bold headers, tabular mono stats;
  three systemic overflow bugs fixed — measure/paint rounding wrapped last
  label characters (`...PACK / ]`), leaf text could spill past its parent
  panel (now clamped + re-wrapped), section-head `grow` stretched tall
  banners. VLM audits confirmed each fix in the captures.

## TASK 5 — F3 debug overlay

The compact overlay is now the full mission layout, VLM-transcribed verbatim
from the live capture: `STRATA v1.0.0-PROD | bf.engine.v2`, FPS avg/min/max,
TPS + tick ms, RENDER draws/tris/VBOs + chunk updates, MEMORY heap + off-heap,
GC window/total + **alloc-rate MB/s**, XYZ + chunk, STRATUM + label + Y-Zone
(the stratum's elevation-band midpoint — no zone concept exists in worldgen)
+ light, Biome + block underfoot, ENTITIES total/active/suspended/wildlife/
mobs/bosses, AI pathing load + stuck counts; bottom strip NIGHT DEBT / GRID
kW / TETHER AURA; **F3+G** toggles a frame/tick sparkline (amber/teal, EMA
auto-scale, 60/30/20 FPS refs). F4 STATS pages untouched. New GLGate `f3`
mode captures both states with live subjects on screen (8/0).

## Verification summary

| Gate | Result |
| --- | --- |
| compile_only.sh | COMPILE OK |
| HeadlessTest 1337 | **1791 passed, 0 failed** (G1.3 async-gen is environment-load-flaky at its 600 ms wall-clock threshold on this 2-core sandbox — it fails on the untouched tree too at ~640 ms; idle runs pass, e.g. 499 ms) |
| GLGate uiprod | **39 passed, 0 failed**, GL errors 0 |
| GLGate f3 (new) | **8 passed, 0 failed**, GL errors 0 |
| Allocation guard (R16) | 105 B/tick steady-state (mob tick + relight loop) |
| Visual | VLM audit loop on every capture; all found defects fixed and re-verified |
| Release | STRATA_1_0_PLAYABLE_LATEST.zip (2577 entries, unzip -t clean, sha256 e2f25843…) + 4 parts + 21×2.45 MB chunks + joiners + SHA256SUMS; all git-tracked (recycle law) |

## Honest deviations & notes

- "fastutil" was not added (no new jars) — in-repo primitive collections
  instead, same contract.
- No `Vector3f`/`BlockPos` classes exist in hot paths; the equivalent
  allocation patterns (Aabb, boxed Long, long[]) were what got eliminated.
- HAZARD RESIST shows the four canon hazard keys; the mission's "RIFT" does
  not exist in armor canon data and was not invented.
- SALVAGE FOR SCRAP is recipe reverse-lookup (no scrap-item canon exists);
  non-recipe items show an honest disabled reason.
- The map's danger-volume GL decal pass remains the registered open task
  (unchanged scope from the R15 handoff).
- The R16 f3-mode spawn uses plain `Mob` for the wildlife kind, so the
  capture's WILDLIFE column reads 0 while hostile/boss/breakdown lines are
  live (classification keys on the Wildlife class instance).
