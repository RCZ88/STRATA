# OPERATION KING TIDE — R26 ROUND REPORT

**Date:** 2026-12-22. **Baseline:** the R25 tree (HeadlessTest 2288/0).
**Delivered:** the combat-feel core + the water signature + the fairness
gate, every contract battery-pinned. See KING_TIDE_RECON.md (the stack map
+ adapt decisions), KING_TIDE_TUNING.md (the parameter master sheet +
worksheet), KING_TIDE_HANDOFF.md (what shipped / cut / known issues).

## The sprint's law: adapt, never duplicate (hard rule R1)

Recon found the engine already deep into the spec's territory — 20 TPS fixed
tick (the brief's own R2), presentation-only hitstop, the R15 attack state
machine (46 ms-based defs with cancel graphs, chains, sweeps), A4 dodge
verbs with ms-exact i-frames, parry + stagger-riposte 3.0x, poise pools, and
a trauma² camera stack. The 10x came from filling the GENUINE gaps:

## 1. The hitstop law (§1.1 — "the single biggest feel lever")

- **Before:** a fixed `hitstopTicks = crit ? 3 : 2` on every connect, and the
  R19 law froze particles with the pose.
- **Now:** `authored(40/85/105 ms) × weaponWeight(.85/1.0/1.15/1.30) ×
  tierFactor(1.10 only on low-end finishers)`, clamped 25–130 ms, tick-converted
  ONCE. The finisher connect (3rd chain hit / charged) is a THIRD tier with
  its own trauma beat. Multi-target sweeps: secondaries hold at ceil(0.6×)
  and NEVER extend the primary (a wired branch + the pinned function).
  Particles + ambient FX tick on REAL time through the hold — only POSE
  freezes, exactly the spec's ruling.
- The live read (pinned): cleaver 34ms / pike 40ms / maul 46ms ordinary;
  72/85/98ms crits; 105/105/121ms finishers; 130ms clamp-bound at
  finisher-weight.

## 2. The finisher trauma tier (§1.2)

`CameraFeedback.finisher()` — trauma 0.55, the 105 ms authored hold, a
deeper FOV pull, a fuller flash. The accessibility contracts are now
battery-proven: shake-0% still reads a hit (trauma + hitstop + audio); the
photosensitivity clamp touches roll+flash only.

## 3. The dodge contracts (§1.4, the R1 brief)

The five-clip table pinned as data (`KingTide.DODGE_TABLE`: backstep [0,4)
4t, dodge_l/r [0,6) 6t, roll [1,10) 9t, slide [2,9) 7t; distances
0.9/1.4/2.6/3.2 m; costs 10/14/18/20) beside the LIVE A4 canon (dash
[100,300) ms, Q-roll [120,360) ms) — and the invariance law asserted:
windows are functions of the state clock, never the presentation clock, so
playback speed cannot stretch them. The weapon-weight cancel gates
(rec+1/+3/+5) and surcharges (+0/+2/+4) are pinned data. The buffer (3
ticks / 150 ms) agrees across both spellings.

## 4. Parry/riposte data (§1.5) + poise refinement (§1.6)

The spec table pinned (active .04–.20, whiff .30, riposte .20–.50 @3.0x,
just-guard .06, boss posture-only 1.5×) with the live 3.0x riposte
agreement battery-proven. Poise: +6% per refinement rank ON the live hit path
(the R25/W-C axis-2 law finally reaches combat), pools 100/60/120/180/300.

## 5. The debug overlay (§1.7 — "it's how you tune")

The F3 corner gained the KT row: `KT: hitstop Nt | trauma | poise | stam |
IFRAME:lane | wave height under the player`. The live tuning sliders are the
settings registry's `camera.feel*` rows (shake/roll/fovKick/bob/hitstop/
flash — all live-applied through FeelSettings).

## 6. The water signature (§3.1 — the sprint's MUST)

`bf.water.WaveField` — the engine's first CPU wave authority at buoyancy
grade:

- N=8 Gerstner waves, **hard cap Σ steepness ≤ 0.85** (asserted across 100
  seeds; the seeded set scales down if it ever exceeds)
- deep dispersion ω=√(g·k) — **the 20 m crest travels 55.88 m ± .01 in 10 s**
  (measured 55.883)
- **Fenton–McKee shallow k(d) at FIXED ω0** (never a spatially-varying
  ω·t): shallow k exceeds deep k, converges to ω0²/g at depth — proven
- **the parity contract:** per-frame float64 phase prewrap to [−π,π] (the
  GPU upload set) + a shared Taylor-polynomial sin/cos (ONE source — the
  shader carries the same constants; no vendor SFU divergence possible) →
  **CPU float64 vs the float32 GPU-path transcription: worst |Δy| < 1 mm over
  10k points at t = {0, 10.25, 3600, 86400} s**
- **CPU buoyancy:** 2D Newton–Raphson inversion (≤4 iters) recovering the
  undisplaced origin from the displaced world position — worst |dh| < 0.5 mm
  across the probe grid; returns height + analytic normal (O(s²) kept) +
  orbital velocity + **Eulerian vertical rate** (the boat-damping contract)
  + Jacobian determinant
- **determinism (R4):** same seed → bit-identical samples
- **wired:** Main installs the world-seeded field at boot; the F3 overlay
  reads live wave height; the phase set is the shader's upload contract.
  (The R21 swell stays live in water.vert until the port — CPU authority is
  additive; no double wave systems.)

## 7. The boss fairness gate (§P4)

Every mob attack in attacks.json now passes a battery gate on its
danger-volume telegraph: **0 violations under 250 ms** (the knowledge-check
floor), **majority ≥400 ms reaction-dodgeable**. The audit reads the right
field (`telegraph.durationMs`, 300–1500 ms live — my first pass wrongly read
the anim `startupMs`, fixed). A future attack under the floor cannot merge.

## What was cut (per the cut lines) — see HANDOFF for the full list

- 3.2/3.3 shading/underwater COULD — the R21 stack ships it; not duplicated.
- P2 animation runtime — the R15/WO2 systems own the contracts with pinned
  batteries; the audit found no honest gap worth the destabilization.
- P5 model authoring — audit-only (the ladder OBJs were never delivered;
  the converter + honest declarations shipped in R25/W-B).

## Gates (the evidence protocol)

- HeadlessTest: **2325 passed / 0 failed** — three identical runs recorded
  (v2 + run3 + run4; logs shipped in evidence/r26-king-tide/). The R25 lane
  ended at 2288/0; KING TIDE added the 37 pins.
- **The rmlui GL gate: 24 passed, 0 failed, 0 GL errors — and 0
  [rml-bridge][WARN] lines at exit** (the operator's error flood), with the
  clean teardown lines firing (`documents closed, Rml::Shutdown done` /
  `context + documents released`). Live-boot proof of the W-A fix in the
  same log: `icon index: 361 ids resolved` (the R22-era booted at 38).
- **The trees GL gate: 36 passed, 3 failed, 0 GL errors** — the 3 are the
  documented R23 fixed-vantage occlusion artifacts (stone bricks in front
  of two cedar camera angles; a capture artifact, not a tree defect), and
  with the R26 exit fix the gate now closes CLEAN (first run of the round
  still crashed at exit — GLGate's System.exit skipped the teardown for
  every non-rmlui mode; found via an OOM-killed Xvfb mid-run, closed for
  ALL gate modes).
- The llvmpipe honesty note applies as always — a real-GPU play session
  remains the unexercised path.
