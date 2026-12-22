# STRATA R27-B — GAP ANALYSIS + PRIORITIZATION (the Step 1/2 report)

**Date:** 2026-12-22. **Method:** five parallel code-exploration passes (water,
camera/player, render/threading/build, boss/animation/feel, worldgen) over the
recovered working tree, then per-spec verification against the live source.
**Entry state:** the recycle had pruned `bf/water/WaterRuntime.java` and rolled
back five core files (`gfx/Settings`, `gfx/Atlas`, `gfx/AssetValidator`,
`world/ChunkManager`, `world/save/SaveManager`) — 48 compile errors; restored
first (Phase 0), baseline battery back to **2330/0** before any feature work.

## STEP 1 — the gap table

| Spec | Status at entry | % Done | Key files | Dependencies | Effort |
|------|-----------------|--------|-----------|--------------|--------|
| R6 wave shader port | PORT SHIPPED (uncommitted, interrupted session): water.vert consumes the uploaded Gerstner set, Renderer uploads per frame — but the STAGE-3A curl still STACKED on top (shader-vs-buoyancy mismatch up to 0.35 m in the trench) | 90% | WaveField.java (UploadSet), water.vert, Renderer:3161-3171 | none | S — **CLOSED THIS ROUND (100%)** |
| R7 water rendering | SSR reflection + Fresnel (F0 .02) + Beer-Lambert + shore foam + caustics + far-first sort all live; foam/caustics do NOT read the Gerstner field; reflection is screen-space (no planar mirror) | 75% | water.frag, Renderer water pass | R6 (done) | M |
| R8 underwater | Swim physics, breath/O2, depth pressure, dive fog + post tint + surface-cross audio duck live; god rays 0%, true LPF 0% (pitch/gain only), no crossing state machine (hysteresis) | 70% | Player:579/592, water.frag:405, post.frag:185, AudioBus:157 | R7 | M |
| R9 boat physics | Kernels only: WaveField.sample (Newton inversion) + WaterPhysics.computeBuoyancy are proven by tests but consumed by NOTHING (F3 overlay only); no boat entity, propulsion, stability or platform riding | 10% | WaveField.java:302, WaterPhysics.java:98 | R6 (done) | L |
| R10/R11 boss AI | Bosses are bespoke hardcoded FSMs (Valkor actionState 0-3, fixed 30-tick telegraph; IronColossus distance-picker); EnemyBrain's weighted `pickAttack` + DangerVolume parity exist but only for 4 regular mobs; BossPhases framework is consumed by NO boss | 35% | Valkor.java, EnemyBrain.java:605, BossPhases.java, attacks.json | none | L |
| Brief A threading | Dual async pools (gen + mesher, `max(1,min(4,cores/2-1))`), ConcurrentLinkedQueue handoff, 2 ms upload budget, immutable MeshSnapshot leases, ThreadLocal mesher scratch — all live; missing: a generic job abstraction, priority lanes, persistent-mapped upload ring | 70% | ChunkManager.java:57/207/285, Mesher.java:741 | none | L |
| Brief B rendering/instancing | Chunks: per-section VAO + one draw per pass (~12 draws/chunk worst case, no MDI); ~270 boxmodel rigs CPU-skinned per frame into one streamed accum (1 draw) — the batching exists but skinning is 100% CPU and zero instancing; the 120fps report P2#7/#8 (MDI + instanced skinning) untouched | 10% | Renderer:5121-5323, MobRenderer, DesignBridge:2052 | none | XL |
| Brief C texture arrays | Already a full GL_TEXTURE_2D_ARRAY pipeline: 3 immutable arrays (albedo/height/material), per-vertex layer index, single bind per pass, quality tiers; R27AtlasAlpha proved the natural-tile alpha set healthy | 90% | Atlas.java:1138-1670, chunk.frag:199 | none | S (pin the alpha audit into the battery) |
| Brief D tree gen | Floating cells: FIXED at both layers (R23 asset fixes with before/after evidence `evidence/r23-trees/`; placement-side laws R8/R9/R14B/R20 in code); determinism solid (pure (seed,chunk) owner-pass, memoized); missing: the TreeStampProbe gate is standalone (NOT battery-wired), no authored-contact parse validation, zero flora LOD | 80% | RegionFlora.java:646, StructureLoader.java:1104/1326, TreeStampProbe.java | none | S (wiring) / M (LOD) |
| Brief E third-person camera | F5 TP toggle + boom with swept-sphere arm (r=0.28), right-shoulder offset, combat zoom ×0.75, velocity-lag, look-ahead — all live; MISSING: free orbit (boom locked to player.yaw/pitch), wheel zoom (none), body-yaw autonomy (body rendered at camera yaw), no retract/extend split | 50% | Renderer:2191-2231/4728, InputController:565/799/857 | none | M — **DONE THIS ROUND (100%)** |
| Brief F character alive | Animated TP rig (24 clips, poseDt-driven, exp(-12) smoothing), camera bob/land-spring/trauma live; MISSING entirely: procedural idle/breathing, head look-at for the player rig (mobs have it), weight shift, weapon sway | 55% | Renderer.thirdPersonPose:4731, CameraFeedback | Brief E (head needs the body/camera yaw split) | S/M — **DONE THIS ROUND (100%)** |
| Brief G polish pass | Full event grammar (10 canon types) + exactly-once dispatch on both lanes; gaps: hitstop is global (GameState.hitstopTicks) not per-entity, the mob cosmetic lane has no `fx` consumer, FeelProbe build-disabled | 65% | AnimRuntime.java:44/401, BoxmodelMob.java:131, PlayerActions | Brief F (done) | S |
| Brief H inspiration | Reference/inspiration brief — no direct code target | n/a | — | — | — |

## STEP 2 — priority scoring + implementation order

PRIORITY = IMPACT × (6 − EFFORT) + DEPENDENCY_BONUS (unblocks ≥1 high-impact item: +3; pairs with a done item: +1).

| # | Spec | Impact | Effort | Score | Note |
|---|------|--------|--------|-------|------|
| 1 | **Brief E camera** | 5 | 2 (M) | 20 + 1 | pairs with F; the feel everything else is judged through |
| 2 | **R6 wave port completion** | 4 | 1 (S) | 20 + 3 | unblocks R9 boat testing + R7 foam reads |
| 3 | **Brief F alive layer** | 5 | 2 (S/M) | 20 | rides E's body/camera yaw split |
| 4 | R7 water rendering | 4 | 3 (M) | 12 | visual payoff for R6 |
| 5 | R9 boats | 3 | 3 (L) | 9 + 3 | kernels ready; needs R6 (now done) |
| 6 | Brief D tree gate | 2 | 1 (S) | 10 | battery-wire the probe = cheap world-quality pin |
| 7 | R10/R11 boss AI | 3 | 3 (L) | 9 | gameplay depth |
| 8 | Brief C pin | 1 | 1 (S) | 5 | mostly done — pin the audit |
| 9 | R8 underwater | 2 | 3 (M) | 6 | extends R7 |
| 10 | Brief B rendering | 4 | 5 (XL) | 4 + 2 | biggest lever, biggest risk — needs its own round |
| 11 | Brief A job layer | 1 | 3 (L) | 2 + 2 | pools already capture most of the win |
| 12 | Brief G polish | 3 | 2 (S) | 8 | last pass by definition |

**Verified against the expected order:** the operator's expected top-3
(E → R6 → F) is confirmed by the gap analysis — with the refinement that R6
was already 90% wired in the interrupted session (uncommitted), so this round
CLOSED it (the single-evaluation gate) instead of re-porting.

## STEP 3 — the top-3 implementation plans (as executed)

### #1 Brief E — third-person free-orbit camera
- **New:** `bf/gfx/ThirdPersonFeel.java` — named config + pure math (orbit exp
  recenter 4.5/s, zoom law 1.6..6.5 m @ 0.4 m/notch, body-yaw step: velocity
  anchor / idle hold / combat anchor / 120° one-frame snap / shortest-arc
  wrap, whisker axis, boom rates 28 retract / 12 extend).
- **Modified:** `Renderer` — orbit offset folds into camera yaw/pitch (real-time
  recenter); wheel-zoom clamped both sides; spring arm probes THREE parallel
  swept spheres (center + ±0.14 m whiskers, min distance); `tpBodyYaw` stepped
  on poseDt in `renderThirdPersonBody` and drives the body render yaw.
- **Modified:** `InputController` — RMB-hold (button 1, free in live play)
  routes cursor deltas to the orbit; scroll wheel owns TP zoom; F5 clears
  orbit/zoom on exit, re-anchors body on entry.
- **Acceptance:** 22 R27Checks pins (decay law, clamp law, bodyyaw
  convergence/snap/hold/anchor/wrap, whisker math, wired source scans, the
  sim seam). **All green.**

### #2 R6 — wave shader port completion (the single-evaluation law)
- **Modified:** `water.vert` — the STAGE-3A curl+churn displacement is now
  gated behind `uWfMaster < 0.5`: when the Gerstner master is live it IS the
  surface alone (CPU buoyancy parity to the millimetre); the region curl keeps
  owning the surface on the no-field path. Stage-3A pins untouched (code,
  uniforms and constants unchanged).
- **Acceptance:** +1 KingTideChecks pin (the gate) beside the three existing
  R27 wave pins; parity battery (<1 mm at t={0, 10.25, 3600, 86400} s) green.

### #3 Brief F — the procedural alive layer
- **New:** `bf/gfx/PlayerFeel.java` — breath (0.22 Hz, 1.10° chest pitch +
  90°-phase 0.35° counter-roll), head look-at (±55°/±30°, gain 0.85 — the mob
  neck law), weight shift (0.10°/deg yaw-error + 2.5° strafe, clamp 6°),
  weapon sway (critically damped k=14/s spring, 0.90°/rad·s, clamp 4.5°).
- **Modified:** `Renderer.thirdPersonPose` — the layer folds in AFTER clip
  smoothing as clip+proc SUMS (pooled arrays, zero steady-state alloc, Law 7);
  stepped on poseDt so a hit-stop freezes it exactly like the clip.
- **Acceptance:** 9 R27Checks pins (bounded/periodic/phase law, clamps, gain,
  sway trail+settle+bit-identical determinism+absurd-input clamp, wired scan).
  **All green.**

## STEP 4 — executed
HeadlessTest: **2362 passed / 0 failed** (2330 recovered baseline + 22 Brief E
+ 1 R6 + 9 Brief F). Three `R27-*` commits on the recovered tree.
