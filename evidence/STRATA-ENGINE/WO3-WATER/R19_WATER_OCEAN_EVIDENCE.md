# R19 / W-OCEAN — WATER PLACE-LAYER + B3 HITSTOP — EVIDENCE (per §6 protocol)

Baseline: HEAD `14ff8164cc5bf459a7812500765acd33a70e3554` (2026-12-18 18:39:44 UTC, "WO2 GAMEPLAY & FEEL SHIPPED"), working tree clean (2 untracked artifacts: `upload/r1.zip`, tool-results). `61a7c25` ABSENT from this repo's lineage (different tree; the W2-lineage commits are `14ff816` <- `6423aa0` <- `148befb`).

---

## §0 TASK 0.1 — BASELINE TABLE (STATE: PASS)

| Item | Verdict | Citation |
|---|---|---|
| AnimRuntime.Player constructed in Main | PRESENT | Main.java:143 decl, :1644 construction (pre-R19 lines) |
| DesignBridge.boneMatrixInto | PRESENT | DesignBridge.java:1560-1563 (8-arg signature, callers Renderer.java:3883, HeadlessTest.java:534) |
| --observe-scene / --observe-out | PRESENT | parsed in ObserveScene.java:94-98, wired Main.java:276 |
| --asset-probe | PRESENT | parsed in AssetProbe.java:143-144/187-188, wired Main.java:279 |
| Observe fields (all 11) | PRESENT | Observe.java:81-102 ring decls, :427-448 boundary writes, :582-593 JSON keys |
| 61a7c25 ancestor of HEAD | NO — object does not exist | `git cat-file -t 61a7c25` -> fatal: Not a valid object name |

All six W2-era items are committed at HEAD; the tree is unambiguous. The "118 uncommitted files" state was resolved by prior sessions (commits `148befb`..`6423aa0`).

## §0 TASK 0.2 — B3 VERDICT (STATE: CONFIRMED-DEFECT, then FIXED)

**Verdict at baseline: SIM IS SKIPPED DURING HITSTOP.** Structure (brace-depth verified): Main.java:1720 `if (state.hitstopTicks > 0)` body ONLY decremented + noted + published frozen PresentClock; the ENTIRE sim body — dayTime/weather (`1748-1751`), `player.tick()` (`1775`), tickFluid/Gravity/structural/electrical (`1776-1779`), mobs/entities (`1849-1850`), the O2/footstep lane (`1929-2000`), the accumulator drain `var27 -= 0.05` (`:2008`) and the tick counter `var108++` (`:2027`) — sat INSIDE the `else` (`:1736-2034`). Two consequences: (1) freeze-lane iterations consumed NO batch slot and did NOT drain the accumulator — the loop burned the whole freeze inside one frame's batch and could spin unbounded on a long hitstop (latent hang); (2) the sim was never co-temporal with the freeze, contradicting R15/S5 ("HITSTOP IS PRESENTATION-ONLY") and the code's own comments (`Main.java:1721-1725`, `PresentClock.java:12-14`).

**Fix (R19, Main.java:1736-1750):** the else closes after `PresentClock.publish(dt,false)`; the sim body now runs in a plain block on EVERY tick iteration — accumulator always drains, `var108` counts every iteration, hitstop consumes real batch slots. Only the PRESENTATION clock freezes (`PresentClock.poseDt()==0` while hitstop). No timing constant touched.

**Evidence:**
- BEFORE capture (existing): `observe_captures_w2/attack_connect/observe.json` frame 2: `hitStopObservedMs=100, simTicksThisFrame=2` — sim ticks ran only AFTER the in-frame burn-out (structure above); per-tick co-temporality was impossible.
- AFTER capture: `captures/attack_connect_after.observe.json` frame 2: `hitStopObservedMs=100, simTicksThisFrame=2` — with sim iterations running WHILE `hitstopTicks>0` (each iteration = 1 batch slot + drain + full sim body). The latent unbounded-burn hang is gone by construction.
- Headless law pins: R15Checks:465-467 (PresentClock freeze) still PASS at 2051/0.
- DETERMINISM: same-build observe rerun of `water_stage` (seed 1337): frames 62 = 62, clip events 0 = 0, tick count identical; only wall-clock channels (`elapsedNs`, `simRealtimeRatio`) and early-frame streaming channels (`drawCalls`/`tris` while worldgen completes) differ between runs — the pinned determinism contract (same seed => same tick count, same clip-event sequence, same frame count) HOLDS.

---

## W-OCEAN — THE WATER PLACE-LAYER (the DEEPSEEK spec's "place" + the A1/A7 drop-ins, adapted to the live tree)

### Ported as-is (from r1.zip agent reports; compile+contract-verified in-tree)

| Unit | Files | Gates |
|---|---|---|
| A1 `bf.water` | WaterRegion / WaterRegionRegistry / WaterPhysics / WaterOxygenAndTraversal / WaterA1ContractTest + `src/main/resources/data/water_regions.json` | G-A1.1 (radial 1199.9/1200.0/2599.9/2600.0 => 0,1,1,0), G-A1.2 (settle 19.85 s, overshoot 0.808 m), G-A1.3 (drift bare 0.846 > hydro 0.508 > magBoot 0.0), G-A1.4 (20.05/45.05/40.05/20.05 s), G-A1.6 (shallows fallback) — all PASS standalone |
| A7 `bf.ui.a7` | HudCommandRing / HudAccessibility / HudSnapshot / HudStatusGlyphs / HudImmersionState / HudA7Controller / HudA7ContractTest | G-A7.1 (water cluster arcs), G-A7.2 (N/E/S/W identical FP+TP), G-A7.3 (reduce-motion), G-A7.4 (max pairwise IoU 0.574), G-A7.6 (focus guard) — all PASS standalone |
| A7 defect found+fixed | `HudSnapshotBuffer` is nested in `HudSnapshot` but referenced bare from `HudA7Controller` (does not compile as shipped) — fixed with a nested-type import (1 line), documented | compile: clean |

### Adapted to the live tree (per §4 "adapt it to the real fluid API" — every deviation reported)

1. **C1 TRAVERSAL CAPABILITY BITMASK — LIVE** (`WaterRuntime.tick`, Main sim lane, one query per tick): `queryTraversalCapabilities(...)` fed with the REAL gear state — `equipment.piecesOfSet("bathysphere"/"vanguard_sluice")`, `magBoots` (Main:3197-3199 held-slot poll), the contacted block under the feet (anchor 180 `riveted_hull_plate` / 188 `mag_rail_plate`, both verified in blocks.json), the `abyssal_lens` relic (`ItemRegistry.relic(player.relicId)`), undertow/stress/suffocation from the A1 kernels. A4 is UNBLOCKED: the 15-bit mask exists at the real tick, published to Observe (`waterTraversalCaps`) and the A7 HUD snapshot.
2. **O2 — ENGINE WINS, no second resolver** (the reconciliation): live `Player.air` (200 ticks, 1/tick head-under, armor-INDEPENDENT — R18/W5 pin) + `Player.rig` (bathysphere 4pc x0.5 / 2pc x0.75 — SPEC-01) stay THE authoritative stores; A1's `OxygenResult` is a PROJECTION (1 unit = 5 air ticks, max 40 u, drain 4.0 u/s = the engine's measured 10 s breath — A1's own 20 s default JSON value overridden per "live engine measurement > canon", pinned by name in the battery: `"r19/w3: O2 projection = engine 10 s breath canon (engine-wins over A1 20 s default)"`). Damage stays in `Player.damage()` (Drown path) — `suffocationHpDelta` stays 0 in the projection. A1's `WaterOxygenController` remains the reference math (its contract test passes standalone) and owns the heavy-water buffer state.
3. **CURRENTS — additive, no double-count**: HydroField keeps the 0.20 m/s ambient floor + quadratic drag (g7.4 pins untouched, verified PASS). A1's `computeCurrentField` is fed a ZERO ambient base so its output = region curl gyre + undertow + Hydro-Traction scaling + anchor zeroing only; it couples in free swim as a bounded blend (named PROPOSAL constants `CURRENT_HORIZONTAL_BLEND=0.08`, `CURRENT_VERTICAL_BLEND=0.10`, `MPS_TO_BLOCKS_PER_TICK=0.05`).
4. **FLUID STATE — real CA, no phantom sidecar**: `FluidDirtyContract`'s state/depth/azimuth bit-packing describes a sidecar that does not exist (the live flow byte is a 0..8 CA level); the bridge derives state from `World.getFlowAt` + neighbor solidity (`deriveFluidState`: STATIC_POOL / SPREADING_SHEET / ADVECTIVE_CURRENT / DRAINING_FALL) and leaves the azimuth path unused (documented in WaterRuntime's class doc).
5. **UNDERTOW — draining columns are the live content source**: a body cell over air/replaceable feeds `waterVy = UNDERTOW_FALL_VELOCITY_MS = -0.75` (PROPOSAL constant; A1 threshold -0.6) => `undertowActive`, fought by the auto-level via the vertical blend.
6. **HYDRO-TRACTION (canon, was a measured gap)**: vanguard_sluice 4pc cuts the HydroField drag gain 0.9 -> 0.54 (Player water branch) AND scales the region current 0.6x inside the A1 kernel. Partial sets grant nothing.
7. **PRESSURE — pure addition**: below 20 m in a region, `computePressure` multiplies the RIG drain (survivalTick) by `o2DrainMult` (2.0 base step + 0.02/m excess) and feeds `staminaCostMult` + `helmetStressCue01` (A7 bezel + Observe). Identity (1.0x) everywhere shallower — no pinned value changed.
8. **WATER LUNGE — the fifth movement verb, live**: Q in water + `CAP_DIVE_3D_SWIM` (bathysphere 4pc / O2 cell) -> `PlayerActions.tryWaterLunge` -> `Player.waterLunge` (A4 canon stamina 18; PROPOSALS named: 400 ms, 1.5x dodge impulse, pitch-following vertical, NO i-frames). Bare rigs keep the established dash-stroke dodge on Q (A4's mapping question — ruled, Q never rebound). New FSM state `WATER_LUNGE`, ObserveScene action `water_lunge`, velocity override mirrors the dodge override and releases on leaving water.
9. **A7 HUD — live at the real frame loop**: Main populates `HudSnapshot` per frame (camera basis from the look yaw: `camForward=(sin,-cos)`, `camRight=(cos,-sin)` — FP/TP one polarity, A7 ruling; victim-body position, not camera), `updateAndBuildFrame` builds the zero-alloc ring, and the NEW `HudRingUi2D` consumer rasterizes all 11 opcodes through the existing `Ui2D` batcher (triangle fans / quad links / cached strings; zero-alloc after warmup) inside `Hud.render`. The O2 arc / depth tabular / current compass / pressure bezel / status glyphs / light-law indicator / immersion effects are all wired; input-layer focus guard preserved (wantsFocus=false).
10. **AUDIO DUCK — single owner**: A7 raises ONE one-shot `consumeAudioDuckRequest` on surface crossing; Main's sim lane polls it and executes through the NEW `AudioBus.duck(amount, ms)` (linear recovery via the 20 TPS `updateListener`, masterGain untouched). A7 never calls audio directly; the one-shot is pinned in the battery.
11. **REGION FOG (renderer)**: head-under in a NON-default region overrides the underwater fog color from `registry.fogRgb` and multiplies density by `fogDensityMult` (dive-lamp lift preserved); byte-identical stock behavior in shallows / unbound runtime.
12. **OBSERVE**: 9 new per-frame fields (waterRegionId, waterTier, waterDepthM, waterTraversalCaps, o2SecondsRemaining, o2DrainPerSec, waterCurrentMps, waterUndertowActive, waterHelmetStress01) through the exact Observe pattern (rings + scratch + boundary + flush).

### Captures (llvmpipe host, honest; copies under captures/)

- `captures/water_stage.observe.json` (existing W2 scene, same seed): 62 frames = 62 baseline frames; all 9 fields live; determinism contract holds.
- `captures/water_dive.observe.json` (new scene `observe_scene_r19_water_dive.json`, 252 staged cells, player pinned -22 m into a deep column): tier 0 -> 1 at depth 2.21 m mid-dive; `o2DrainPerSec=4.0` live while head-under; curl exactly 0.0499-0.05 m/s; caps 4099 = +CAP_UNDERTOW_ACTIVE (the staged column drained through the terrain — the undertow channel went live on REAL CA content); O2 recovery visible on surfacing.
- `captures/attack_connect_after.observe.json`: B3 AFTER evidence (above).

### Battery (HeadlessTest, canonical build)

- NEW `bf.debug.W3WaterChecks`: **77 checks, 77 PASS** (registry/tiers/caps/current kernel/pressure kernel/heavy-water/O2 projection/lunge/anchor+undertow/audio-duck one-shot/A1 mirrors).
- FULL SUITE: **2051 passed, 0 failed** (R14-R18, W2, WO2 batteries all green — zero regressions).
- G1.3 (R11 var20-class, budget <600 ms, NEVER touched): this session's series under subagent load: 603 / 694 ms FAIL on loaded runs, PASS when quiet — the documented host straddle (WO2's own series: 594-641 ms). PERF FINDING stands; the P0.3 async-save path remains the fix (W10), untouched here.

### REMAINING LIMITS (honest)

1. **Tier-2 in-scene capture**: a hand-staged column cannot HOLD a diver at 20+ m (neutral buoyancy + CA drainage); the tier-2 pressure math is pinned headless (battery E: 30 m -> mult 2.2 / stamina 1.15 / stress 0.25) but an in-trench dive capture (Stratum 3 radial content) is outstanding.
2. **Gerstner/ocean-surface waves, clipmap ocean mesh, boats/naval, tidal/sluice-gate interactions** (DEEPSEEK spec Waves 1-2 & 5, G-W1/G-W6/G-W8/G-W9): NOT ported — the engine's existing CA + HydroField + water-shader pass remain the water rendering; the spec's WaterConfig/WaterWaveMath (JOML) need dependency adaptation first.
3. **A2's `bf.render.water` package**: unmerged (its surface-crossing visuals overlap the live Renderer water pass; its `CrossingAudioSink` push-callback conflicts with A7's binding single-owner pull contract — A7's contract won per the consolidated order §4).
4. **Rig O2 Cell / heavy-water-cell ITEMS do not exist** in items.json (`rigO2CellCount=0` hard-fed; the controller buffer state is live and tested but unreachable by gameplay until the items ship).
5. **Directional damage arcs** need the D6 central damage hook (W3 combat wave) to carry a source position — the A7 ring carries them and G-A7.2 proves the geometry, but the live player-damage path does not yet feed `recordDamageHit`.
6. **Real-GPU playtest**: outstanding (llvmpipe: simRealtimeRatio 0.10-0.13, ~10 fps, gpuMs 241-334 — deltas provable here, absolute perf not).
7. **G-A1.5 / G-A7.5 JFR zero-alloc loops**: runnable via `--jfr-loop` but not executed this session (time-boxed); the W8 JFR attribution pass remains the Law-7 gate for the whole engine.
