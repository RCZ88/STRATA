# STRATA R27-B — IMPLEMENTATION ROUND REPORT (Brief E + R6 + Brief F)

**Date:** 2026-12-22. **Entry:** recycle-damaged tree (6 files pruned/rolled,
48 compile errors). **Exit:** HeadlessTest **2362 passed / 0 failed**
(the recovered 2330 baseline + 22 Brief E + 1 R6 + 9 Brief F pins), three
`R27-*` commits, the full-project ZIP + chunked insurance in `download/`.

**Mission order:** gap-analysis first (five parallel subsystem maps), then
priority scoring, then the top-3 items as working code — exactly the
implementation-engineer directive. No redesign of the research specs; every
spec value landed as a named constant with a battery pin and a TUNING.md row.

## 0. Phase 0 — the recycle repair (the precondition)

The sandbox recycle pruned `bf/water/WaterRuntime.java` (19,070 B) and rolled
back `gfx/Settings`, `gfx/Atlas`, `gfx/AssetValidator`, `world/ChunkManager`,
`world/save/SaveManager` to pre-R15 versions → 48 compile errors on arrival.
All six restored from the surviving R27-environment copy (byte-verified
vintage: Dec 19-22, the R26/R27 exit state), the 31 pinned jars re-seated
(`lib/*.jar` is gitignored by policy — they ship in the ZIP and are
recoverable from the chunk set / `backup_r14`), and `scripts/run_headless.sh`
now creates the `blockforge`/`src`/`scripts` read-through symlinks the
battery's relative source-scans resolve through (the R27 session's scratch
law, previously undocumented in the runner). **Baseline after repair:
2330/0 — exactly the R27 delivery's number.**

## 1. Brief E — the third-person free-orbit camera (priority #1)

The gap analysis found the boom/spring-arm/shoulder/combat-zoom already live
(R10 + R2/T1) but the camera LOCKED to player.yaw/pitch: no free orbit, no
zoom, and the body rendered AT the camera yaw (an orbiting view spun a
mannequin). Shipped:

- **`bf/gfx/ThirdPersonFeel.java`** (new, named config + pure math, zero
  alloc): `orbitRecenter` (exp 4.5/s, sign-hold, never overshoots),
  `zoomDeltaAfter`/`zoomClampMeters` (the 1.6..6.5 m law, 0.4 m/notch),
  `bodyYawStep` (velocity-anchored facing with idle hold, combat/blocking
  anchor to the camera yaw, 120° one-frame snap, shortest-arc wrap at
  10/s), `cameraRightXZ` (the whisker axis), boom retract 28/s vs extend
  12/s, `COMBAT_ZOOM_MULT` 0.75, `ARM_MIN_M` 0.5.
- **Renderer**: the orbit offset folds into the camera yaw/pitch and
  re-centers on REAL frame time (the hitstop law: camera channels never
  freeze on presentation clock for recenter); the wheel zoom is clamped at
  the camera too (defense in depth); **the spring arm now sweeps THREE
  parallel rays** — center + two lateral whiskers at ±0.14 m along the
  camera's ground right — taking the shortest safe distance so the 0.28 m
  camera sphere cannot clip a wall it slides past sideways (all three
  share the one caller-owned `boomSweep` scratch, zero alloc);
  `tpBodyYaw` steps in `renderThirdPersonBody` on `poseDt` and drives the
  body + socket rendering.
- **InputController**: RMB-hold (button 1 — free in live play: LMB attacks,
  MMB picks) routes cursor deltas to the orbit offset while held; the scroll
  wheel owns TP zoom (hotbar keeps its 1..9 keys, first person keeps the
  wheel); F5 clears the orbit/zoom on exit and re-anchors the body on
  entry. The hold is grabbed-pointer-only, so every UI path auto-releases it.
- **The 20 TPS sim seam**: pinned — `Player.java` never reads orbit or
  body-yaw state; `player.yaw` stays the aim/attack authority; WASD stays
  yaw-relative (camera-relative by construction since the yaw IS the camera
  yaw outside an orbit hold).

## 2. R6 — the wave shader port COMPLETED (priority #2)

The interrupted R27 session shipped the port itself (water.vert consuming the
uploaded Gerstner set, Renderer's per-frame upload on the overlay's
`dayTime*86400` base) but left one honest gap: the STAGE-3A region curl STILL
displaced the surface on top of the field, while the CPU buoyancy authority
evaluates ONLY the field — a shader-vs-buoyancy mismatch up to the trench
curl's full 0.35 m. **Closed this round:** the curl+churn displacement is
gated behind `uWfMaster < 0.5` — when the Gerstner master is live it IS the
surface, alone (single evaluation, millimetre parity); the region curl keeps
owning the whole surface exactly as authored on the no-field path (headless,
probes, `BF_WATER_WAVES_OFF`). All Stage-3A curl battery pins stay green
(the code is unchanged — only the path is gated); the mesh-safety laws
(vertical-only displacement, the shared-quad crack law, film scaling) are
untouched. +1 KingTideChecks pin.

## 3. Brief F — the procedural alive layer (priority #3)

Four additive channels on the TP rig, all on `poseDt` (a camera hit-stop
freezes them exactly like the clip), all folded as clip+proc SUMS so the
persistent clip-live buffers never accumulate:

- **procedural idle** — the breath: chest pitch 1.10° + a 90°-phase-shifted
  0.35° counter-roll at 0.22 Hz. A stock still pose now breathes.
- **head look-at** — the head tracks the camera aim (including the free-orbit
  offset) inside the mob neck law (±55° yaw / ±30° pitch, gain 0.85), the
  same channel/sign grammar as `BoxmodelMob.applyLookAt`.
- **weight shift** — chest + hips carry the camera-body yaw error
  (0.10°/deg, clamp 6°) + the strafe side-step (2.5°): a turning,
  side-stepping body visibly carries its weight.
- **weapon sway** — the hand chain LAGS view rotation through a critically
  damped spring (k=14/s, 0.90° per rad/s, hard clamp 4.5°): the held weapon
  trails a fast look and settles in ~2 s, never oscillating.

Pooled per-bone offset/sum arrays — zero steady-state heap (Law 7). Bones the
rig does not carry are ignored (the char_lineman fallback simply reads no
layer). +9 R27Checks pins including bit-identical two-run sway determinism.

## Gates

- **HeadlessTest: 2362 passed / 0 failed** (2330 recovered baseline + 32 new
  pins across the three commits). `HeadlessTest.main` runs `R27Checks.run()`
  as the final battery group after `KingTideChecks.run()`.
- The llvmpipe honesty note stands: real-GPU visual claims need the
  operator's machine; every camera/wave/feel law here is battery-carried
  (pure-math pins + wired-contract source scans), not visual-gate-carried.

## What shipped where (the R27-B delta)

- `src/main/java/bf/gfx/ThirdPersonFeel.java` — NEW (config + math)
- `src/main/java/bf/gfx/PlayerFeel.java` — NEW (config + math)
- `src/main/java/bf/gfx/Renderer.java` — orbit/zoom/whiskers/body-yaw
  (camera block) + the alive layer (thirdPersonPose + tpApplyProc)
- `src/main/java/bf/game/InputController.java` — RMB orbit routing, wheel
  zoom, F5 state resets
- `src/main/resources/shaders/water.vert` — the R6 single-evaluation gate
- `src/main/java/bf/debug/KingTideChecks.java` — +1 wave pin
- `src/main/java/bf/debug/R27Checks.java` — NEW (31 pins, E + F groups)
- `src/main/java/bf/debug/HeadlessTest.java` — R27Checks wiring
- `docs/KING_TIDE_TUNING.md` — the R27-B parameter table (every new value,
  range, and "feels wrong when")
- `docs/STRATA_R27B_GAP_ANALYSIS.md` — the Step 1/2 evidence
- Restored for the round: `bf/water/WaterRuntime.java`, `gfx/Settings.java`,
  `gfx/Atlas.java`, `gfx/AssetValidator.java`, `world/ChunkManager.java`,
  `world/save/SaveManager.java`, 31 `lib/*.jar`,
  `scripts/run_headless.sh` (scratch symlinks)

## Next in the priority order (for the next round)

1. **R7** (M): fold `vWfSlope`/Jacobian into the foam + caustics so they read
   the field; a planar reflection pass (the SSR march exists as fallback).
2. **R9** (L): the boat entity — `WaveField.sample` + the proven buoyancy
   kernel, stability/drag/propulsion, platform riding hooks in
   EntityManager.
3. **Brief D** (S): battery-wire `TreeStampProbe` (stamped=grounded,
   floating=0 as a battery gate) + authored-contact parse validation.
4. **R10/R11** (L): wire `BossPhases.phaseAt/poolFor` into the bespoke boss
   FSMs; attack-selection scoring off `AttackDefs`.
