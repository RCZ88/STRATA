# KING TIDE — TUNING.md (the parameter master sheet, final values)

Every value is a STARTING VALUE per hard rule R8. Where the live engine's
tuned value differs from the sprint spec, BOTH are recorded and the pinned
source (code + battery check) is named — a tuning change is a deliberate,
visible edit to one row, never a silent drift.

## HITSTOP (KingTide.java, pinned by KingTideChecks KT-1)

| Lever | Value | Range / note |
|---|---|---|
| authored light / heavy / finisher | 40 / 85 / 105 ms | spec start; live wires: ordinary→LIGHT, crit→HEAVY, 3rd-chain/charged→FINISHER |
| weight factors | fast .85, standard 1.00, heavy 1.15, finisher 1.30 | cutter=FAST, pike=STANDARD, maul=HEAVY (`weightOfFamily`) |
| tier factor | ×1.10 finisher-weight ONLY when authored < 100 ms | spec's exact conditional |
| clamp | 25–130 ms | binds both ends (200→130, 5→25) |
| tick conversion | once per resolution, `CombatClock.ticksOf` (20 TPS) | 34ms→1t, 97.75ms→2t, 130ms→3t |
| sweep secondaries | 0.6× (ceil, floor 1 tick), NEVER extend the primary | `secondaryHitstopTicks` + the wired never-extend branch |
| live feel scale | `camera.feelHitstop` settings row (0% = off) | unchanged from R18 W4 |
| particles during hold | REAL dt (R26 ruling) | pose freezes; world/audio/particles/camera continue |

Resolved live-tier table (what the player feels):
- cleaver ordinary 34 ms (1t) / crit 72 ms (1t) / finisher 105 ms (2t)
- pike ordinary 40 ms (1t) / crit 85 ms (2t) / finisher 105 ms (2t)
- maul ordinary 46 ms (1t) / crit 98 ms (2t) / finisher 121 ms (2t)
- finisher-weight finisher 130 ms (3t, clamp-bound)

## TRAUMA (CameraFeedback, pinned by KT-2)

| Lever | Value | Note |
|---|---|---|
| add: light / heavy / finisher | 0.18 / 0.34 / 0.55 | finisher tier NEW (R26) |
| parry / poiseBreak | 0.26 / 0.62 | unchanged live values |
| magnitude | trauma² | unchanged |
| decay | 1.55/s (live) vs 1.0/s (spec start) | live kept — the R2 tuning pass; both reach 0 < 1s |
| max translation | 0.16 m (live) vs 0.03 m (spec) | live kept (R2 A3 pins) |
| max roll | 2.6° (live) vs 1.2° (spec) | live kept; photosensitivity clamp scales it |
| direction | `hurtFrom` yaw-biased kick + roll | the impact-normal bias is the hurtFrom lane |
| accessibility | shake slider = feelShake row; reduce-motion = feelFlashClamp row (roll+flash only) | battery-proven contracts |

## DODGE (KingTide.DODGE_TABLE + CombatClock canon, pinned by KT-3)

The R1-brief five-clip table (spec) vs the LIVE A4 canon:

| Clip | spec table (ticks) | live canon (ms) |
|---|---|---|
| backstep | 6t, i-frames [0,4), 0.9 m, cost 10 | — (the live no-input dodge is the dash) |
| dodge_left/right | 8t, [0,6), 1.4 m, cost 14 | dash 400 ms, [100,300) |
| roll_forward | 12t, [1,10), 2.6 m, cost 18 | Q-roll 500 ms, [120,360) |
| slide | 12t, [2,9), 3.2 m, cost 20 | slide verb (PlayerActions) |
| buffer | 3 ticks (150 ms) | 150 ms — AGREES |
| cancel gates | rec+1 / +3 / +5 (cleaver/pike/maul) | `recoveryCancelOpenTicks` (R26 data) |
| surcharges | +0 / +2 / +4 | `dodgeSurcharge` (R26 data) |
| playback invariance | window in absolute ticks/ms, never scaled | battery-asserted (windows are state-clock functions) |

## PARRY / RIPOSTE (KingTide data, pinned by KT-5)

| Lever | Value |
|---|---|
| active window | .04–.20 s (live: 150 ms — inside the band) |
| whiff recovery | .30 s |
| riposte window | .20–.50 s, INPUT, 3.0x damage (live agrees — battery-proven) |
| just-guard | first .06 s (perfect block, no riposte) |
| boss parry | POSTURE only, 1.5x weapon poise; break → stagger 4.0 s, ONE riposte, refill 60% |

## POISE (KingTide tables + Mob, pinned by KT-4)

| Lever | Value |
|---|---|
| pools | player 100 / light 60 / medium 120 / elite 180 / boss 300 |
| base poise dmg | light 8 / medium 14 / maul 28 |
| refinement | +6% per rank (R25/W-C axis-2 law — ON the live hit path in R26) |
| live stagger | 2.5 s mob / 4.0 s boss, refill 50% (live; spec 1.2 s + 60% refill recorded) |
| decay | spec 10/s after 3 s (live: 0.25/tick = 5/s constant — live kept, recorded) |

## GAITS (KingTide constants)

walk 1.06 / run 2.46 / sprint 4.0 m/s (§2.3 starts; the live locomotion tuning is the R2 feel pass).

## WAVES (bf.water.WaveField, pinned by KT-7)

| Lever | Value |
|---|---|
| N | 8 |
| steepness | per-wave ≤ .28; HARD CAP Σ ≤ .85 (asserted across 100 seeds) |
| dispersion | deep ω=√(g·k); shallow via FIXED ω0 + Fenton–McKee k(d) |
| phase contract | float64 prewrap to [−π,π] once per frame (the GPU upload set) |
| trig | shared Taylor-poly sin/cos (one source; shader carries the same constants) |
| parity bar | max |y32−y64| < 1 mm over 10k points @ t={0,10.25,3600,86400} |
| buoyancy inversion | Newton–Raphson ≤4 iters, worst |dh| < 0.5 mm |
| determinism | same seed → bit-identical (R4) |
| dispersion check | λ=20 m crest travels 55.88 m ± .01 in 10 s (PASS, measured 55.883) |

## BOSS (KT-6 audit)

| Lever | Value |
|---|---|
| telegraph floor | ≥250 ms (knowledge check tag) — **0 violations across all mob attacks** |
| reaction-dodgeable | ≥400 ms — majority share, battery-gated |
| poise 300 / stagger / one-riposte / 60% refill | live boss system (Combat/Mob) |

## The feel worksheet (when it reads wrong, pull these FIRST)

- parry useless → raise parryable attack frequency; whiff .30→.25
- parry too easy → whiff .30→.35; anti-spam 30→40%; never cut the riposte
- heavy dominates → maul hyper-armour .50→.65; remove early-recovery HA
- light can't break → poise decay delay 3→4 s; decay 10→8/s
- breaks too often → medium pool 120→140; decay 10→12/s
- hitstop reads lag → keep clamp ≤130; pose-only freeze (already the law); particles/camera REAL time (R26)
- dodge unfair → telegraph ≥.4 s; i-frames ≥.20 s; buffer 2–4 ticks (3 is live)
- feet slide → match gait speed; stride-warp; foot-lock
- water plastic → roughness from steepness (min .05); F·refl+(1−F)·refr
- boat bobs wrong → use the Eulerian vertical rate (WaveField.Sample.eulerianVy), never the orbital vy

## R27 additions (the WaveField render port + the §1.3 linger)

| Lever | Where | Starting value |
|---|---|---|
| Gerstner on/off in the RENDER path | the same `graphics.waterWaves` row + `BF_WATER_WAVES_OFF` (uWfMaster follows) | on |
| per-wave render amplitude | `WaveField` ctor `amps[]` (0.30…0.010 m, λ 42→3.5 m) | as authored; ONE field for buoyancy + render |
| render slope strength in N | `water.frag` `wfSlope` clamp (±1.35) — full analytic fold | 1.0 |
| chip direction weight | `Particles.chips` `dirW` (heavy .70 / light .60) | .70 heavy |
| chip speed | `chips` `speed` (heavy 2.6 / light 1.6 m/s) | 2.6 heavy |
| heavy chip floor bounce | `Particles.update` restitution (kill under 0.35 vy) | 0.42 |
| heavy class for the bounce | `InputController.applyMeleeHit` (poise ≥14 or finisher or crit) | as authored |
| leak-dump diagnostic | env `STRATA_RML_LEAK_DUMP=1` (full per-element chain) | off (1 summary line) |

## R27-B additions (Brief E camera + Brief F alive layer — all starting values, battery-pinned)

| Lever | Where | Starting value | Tuning range | "Feels wrong when" |
|---|---|---|---|---|
| orbit recenter rate | `ThirdPersonFeel.ORBIT_RECENTER_RATE` | 4.5 /s | 2..8 | too slow: the camera never settles behind you; too fast: the free look snaps back like a rubber band |
| orbit pitch band | `ThirdPersonFeel.ORBIT_PITCH_CLAMP` | ±1.55 rad (the player.pitch band) | fixed by convention | never diverge from the look-pitch band |
| zoom step | `ThirdPersonFeel.ZOOM_STEP_M` | 0.40 m/notch | 0.2..0.8 | one notch should read as one discrete step, not a lurch |
| zoom range | `ZOOM_MIN_M` / `ZOOM_MAX_M` | 1.6 .. 6.5 m | 1.2..2.0 / 5..8 | min below ~1.2 clips the player silhouette; max above ~8 loses combat readability |
| combat zoom | `COMBAT_ZOOM_MULT` (via the `camera.tpCombatZoom` row) | ×0.75 | 0.6..0.9 | should tighten arcs without hiding the windup |
| whisker lateral | `ThirdPersonFeel.WHISKER_LATERAL_M` | 0.14 m (2 probes, r=0.28 sphere) | 0.10..0.18 | camera edge still clips a slid-past wall → raise; camera bumps off open doorframes → lower |
| boom retract / extend | `BOOM_RETRACT_RATE` / `BOOM_EXTEND_RATE` | 28 / 12 per-s (alpha units, legacy timebase) | retract ≥ extend, always | retract must stay ≥ extend — a wall must never out-run the arm |
| body yaw rate | `ThirdPersonFeel.BODY_YAW_RATE` | 10 /s | 6..16 | too slow: the body lags like a tank turret; too fast: the autonomy is invisible |
| body snap | `BODY_YAW_SNAP_DEG` | 120° (one-frame turn-in-place) | 90..160 | lower = twitchier idle turns; higher = visible spins |
| move anchor | `BODY_YAW_MOVE_ANCHOR_MS` | 1.2 m/s | 0.8..2.0 | below: tiny nudges re-face the body; above: slow walks never turn the character |
| breath rate | `PlayerFeel.BREATH_HZ` | 0.22 Hz (13/min) | 0.15..0.30 | combat reads too calm → raise; sleepwalk read → lower |
| breath chest pitch | `BREATH_CHEST_PITCH_DEG` | 1.10° | 0.6..2.0 | visible from the default boom: yes; reads as shivering: no |
| neck limits | `HEAD_YAW_LIMIT_DEG` / `HEAD_PITCH_LIMIT_DEG` | ±55° / ±30° (the mob law) | keep aligned with BoxmodelMob | exceeding breaks the owl-neck read |
| head follow gain | `HEAD_FOLLOW_GAIN` | 0.85 | 0.6..1.0 | 1.0 = the head leads the body (drives the turn) |
| lean clamp / per-err | `WEIGHT_LEAN_MAX_DEG` / `WEIGHT_LEAN_PER_ERR_DEG` | 6.0° / 0.10 | 4..8 / 0.06..0.15 | the carry should read at max orbit, not at a 30° glance |
| strafe lean | `STRAFE_LEAN_DEG` | 2.5° | 1.5..4 | inside the existing camera strafe-tilt family (1.2°) |
| sway gain / spring / clamp | `SWAY_GAIN_DEG_PER_RAD_S` / `SWAY_SPRING_RATE` / `SWAY_MAX_DEG` | 0.90 / 14 /s / 4.5° | 0.5..1.4 / 8..20 / 3..6 | weapon should trail a flick and settle in ~2 s — never oscillate |

**Pull these first:** body spins while idle → raise `BODY_YAW_MOVE_ANCHOR_MS` (the idle hold wins); camera rubber-bands after orbit → lower `ORBIT_RECENTER_RATE`; weapon jelly → raise `SWAY_SPRING_RATE` or lower the gain; camera clips corners sideways → raise `WHISKER_LATERAL_M` toward the sphere radius.

## R28 additions (the live-defect round — W1/W2/W3/W5/W6/TX, all battery-pinned in R28Checks)

| Lever | Where | R27 value | R28 value | Why it moved |
|---|---|---|---|---|
| default boom | `FeelSettings.tpDistance` / row `camera.tpDistance` | 3.2 (row 2..5) | **5.0 (row 3.0..8.0)** | the operator's "camera too close" report; 5 m frames the character with room to read ahead |
| zoom law | `ZOOM_MIN_M` / `ZOOM_MAX_M` | 1.6 / 6.5 | **3.0 / 8.0** | the wheel envelope must equal the row's law (the wheel undercut the row min) |
| arm floor | `ARM_MIN_M` | 0.5 | **1.2** | 0.5 m from the EYE anchor sits inside the head/shoulder volume — the camera clipped the player |
| collision pull-in | `Renderer.tpArmDist` (NEW) | one-frame teleport | **sprung 28/s in, 12/s out** | doorway pop + wall teleport; never clips (retract > extend) |
| boom easing timebase | `tpBoomDist` alpha | tick partial (saturates ≤240 fps) | **`PresentClock.frameDt()`** | the authored 12/28 rates never actually eased |
| default fov (fixture) | `settings.json` | 55 (row minimum) | **75** | fov 55 at 3 m filled 56% of screen height with character |
| atlas default tier | `Atlas.qualityTierFromSettings` | 1 (TRILINEAR) | **0 (CRISP: NEAREST mag + NEAREST_MIPMAP_LINEAR)** | LINEAR magnification smeared the 16px pixel art (the blur report) |
| RCAS native strength | `Renderer` (rcasShader uSharpness) | 0.12 | **0.20** | the old value was a smear next to genuine FSR1 RCAS |
| TAA history blend | `taa.frag` | mix(0.08, 0.22, vel) | **mix(0.05, 0.16, vel)** | 0.92 static history softened fresh profiles |
| POM texel budget | `chunk.frag` | 0.045 UV (≈0.72 texel) | **0.022** | 16px pixel art; crack overlay POM off entirely |
| sway predicate | `Mesher` (AO slot 2.0) | every cutout r0 block | **non-solid plants + `_leaves` canopies only** | solid trunks wobbled ±2.75 cm against rigid shapes — shearing slits |
| solid wood classification | `blocks.json` 214/215/219/221/222 | cutout, opacity 1 | **opaque, opacity 15** | trunk blocks rendered in the discard pass, leaked light, lost AO |
| kit sway marker | `KIT_SWAY_AO_MARKER` | 3.0 (±8.25 cm) | **2.4 (±3.9 cm); mag-rail cells rigid** | crown sheared against the trunk |
| water alpha | `water.frag` | fresnel-only 0.55/0.22 floor | **+ depth term `0.55 + dBelow*0.045`, floor 0.35** | "the planet through glass" — the floor at any depth |
| water extinction | `water.frag` | fixed ×(0.62,0.82,0.86) tint | **Beer-Lambert exp(-d·(0.34,0.14,0.10))** | real per-channel absorption on the transmitted scene |
| underwater ceiling | `water.frag` (uCamUnder==1) | sky through the underside | **dive-tint ceiling + Snell window, alpha ≥0.53** | the surface is a ceiling from below, not a window |
| droplet clock | `post.frag` uRainTime (NEW) | ubo frame count (frozen) | **wall-clock `rainClock`** | drops slid once per 50-170 s |
| glide clamp | `Player.GLIDE_FALL_CLAMP_BPT` | — | **-0.055 b/t (~1.1 m/s)** | hold-JUMP fall control; stamina 1.6/s |
| climb set | `Player.climbAdjacent` | — | **vine 55 + bramble_vine 170** (mag-rail keeps 188/193) | the authored climbable surfaces |
| place pose window | `PlayerActions.placeStartMs` | — | **500 ms one-shot** | the item_place reach-and-press |

**Pull these first (R28):** scene too dark under trees → the trunk light-blocking is new and honest — tune `opacity` per block if a species must glow; water too dense in shallows → lower the depth term's 0.045 slope, not the 0.55 base; glide too floaty → `-0.055` toward `-0.08`; camera still close indoors → `ARM_MIN_M` up (never below 1.2 near-plane math); place pose clips combat → shorten the 500 ms window in `classify`.
