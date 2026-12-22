# KING TIDE — RECON (Phase 0)

**Date:** 2026-12-22 (R26). **Agent timebox:** the 5-hour vertical-slice sprint.

## The stack (detected, not assumed — hard rule R1)

| Spec ask | What the engine actually is |
|---|---|
| Language / runtime | Java 21 (`bf.*`), plain `javac` + classpath (no Gradle), LWJGL 3.3.3, OpenGL 4.5 core, forward+ renderer (CSM, GTAO, voxel-GI, TAA+FSR1, eye-adaptation) |
| Tick loop | **20 TPS fixed simulation** (`bf.CombatClock.TICK_MS = 50.0`) — the accumulator loop in `bf.Main` (drain ≤3 ticks/frame). Matches the brief's R2 conversion (1 tick = 50 ms) exactly. Render interpolation is presentation-only (`bf.gfx.PresentClock`); pose clocks freeze during hitstop, the sim never does (R15/R19 law) |
| Player controller | `bf.entity.Player` (movement/swim) + `bf.game.InputController` (2503 lines: mining, melee, parry, dodge verbs, interact) + `bf.entity.PlayerActions` (state machine: roll/airDash/waterLunge/slide, ms-exact i-frames) |
| Animation evaluator | `bf.gfx.AnimRuntime` + `bf.gfx.DesignBridge` (270+ boxmodel rigs, 36-clip vanguard rig, WO2 ease ingestion, clips carry sfx/camera/telegraph events). Attacks are DATA: `attacks.json` (strata.attacks.v1) — 46 defs with startup/active/recovery ms windows, cancel graphs (`cancelAfterMs`/`cancelInto`), chains, sweeps, movement lunges |
| Event dispatch | The R15 attack system fires windowed events off the attack clock; `bf.CombatClock` owns the fractional-tick queue (150 ms input buffer, fire-once consume) |
| Damage / hitstop path | `InputController.applyMeleeHit` (the R15 canonical resolution: crits, weakpoints, sub-part routing, riposte, element riders, damage numbers, durability, hitstop) → `Mob.hurt` → `bf.entity.HitReactions` (12-class reaction system) → `bf.entity.Combat` (stagger + riposte 3.0x). Hitstop = `GameState.hitstopTicks`, PRESENTATION-ONLY |
| Camera rig | `bf.gfx.CameraFeedback` — trauma² amplitude, exponential relaxations, xorshift noise, spring landings, `hurtFrom` directional kicks, photosensitivity clamp on roll+flash only. Feel rows in the settings registry (shake/roll/fovKick/bob/hitstop/flash) |
| Audio mixer | `bf.audio.AudioBus` (category faders master/sfx/ambient/ui, occlusion via `Acoustics`, per-cue pitch jitter; R26 adds the rate-multiplier overload for the refinement chime) + `bf.audio.SfxV2` banks + `CueBank`/`Synth` |
| Input buffering | `bf.CombatClock` (150 ms TTL, consumed-on-fire) + `bf.game.InputBuffer` |
| Water | R21: `water.vert` 3-octave directional swell (uWaveAmp + `BF_WATER_WAVES_OFF`), `bf.water.WaterRuntime` (A1 seam: regions/tiers/currents/pressure/O2), `HydroField` ambient lane, `FluidSystem` CA. **Missing before R26:** a CPU wave authority with buoyancy-grade math — added as `bf.water.WaveField` (§3.1) |
| Debug UI | F3 compact corner readout (Hud), F4 stats page, `ProfilerOverlay` (F+G graphs), GLGate/Observe harnesses, `HeadlessTest` battery (2288 checks pre-KT) |
| designbridge.py / dbcheck.py | NOT present in this tree — the R23 boxmodel grammar (`boxmodels/*.json`, `designbridge.boxmodel.v1`) is the asset path; `scripts/r25/obj_to_boxmodel.py` is the OBJ importer (self-test PASS). The GLB exporter bug is documented and deliberately untouched (R7) |
| Player rig / weapon ladders | `vanguard_base_rig` 19 bones / 90 boxes / 36 clips (in-tree, proven); weapon families resolve through `WeaponMk`/`weapons.json` — the ladder OBJ exports were never delivered to the workspace (declared `pending-asset` in the bridge manifest, WB-05 law) |

## Build / test / run

```sh
cd blockforge
sh scripts/r23/compile_only.sh                     # javac, exit 0 = green
# battery (repo CWD; scratch CWDs fail ~11 path-relative checks by design):
java -Xmx2g -Djava.awt.headless=true \
  -cp "build/classes:src/main/resources:lib/*" bf.debug.HeadlessTest
# windowed GL gates (llvmpipe via Xvfb):
STRATA_GLGATE_MODE=rmlui  ... bf.Main    # UI gate (needs ≥900 s)
STRATA_GLGATE_MODE=trees  ... bf.Main    # trees gate
./PLAY_WINDOWS.bat | play-linux-mac.sh   # the self-healing player launcher
```

## Baseline at sprint start

- HEADLESS TEST: **2288 passed, 0 failed** (the R25 settings/inventory/progression round — see the R25 report)
- git tree clean at `f57ecfb` + the R25/R26 working set
- The `rmlui`/`trees` GL gates: NOT_RUN this session yet (queued below)

## What Phase 1-6 mapped onto (the adapt decisions)

- **1.1 Hitstop** — the engine already had presentation-only hitstop with a fixed 2/3-tick table. R26 adds the spec's authored×weight×tier law with the 25–130 ms clamp, the FINISHER tier, the 0.6× sweep-secondary law (never extends), and the particles-on-real-time ruling.
- **1.2 Trauma** — CameraFeedback already had light 0.18 / heavy 0.34 / parry 0.26 / poiseBreak 0.62. R26 adds the FINISHER 0.55 tier + the accessibility check proofs.
- **1.3 Feedback stack** — `Particles.burst` + `HitReactions` + `AudioBus` per-cue jitter + damage numbers already implement the three-beat stack; the spec's ms tables are recorded in TUNING.md, no rewrite (the R15 checks pin the live behavior).
- **1.4 Dodge** — the A4 canon already ships the dash [100,300) ms + Q-roll [120,360) ms i-frames, 3-tick buffer, basis-lock verbs, stamina economy, cancel gates by weapon. The R1-brief five-clip table is PINNED as data (`KingTide.DODGE_TABLE`) with the live windows recorded alongside; playback invariance is asserted (windows are functions of the state clock, never the presentation clock).
- **1.5 Parry** — 150 ms live window + whiff recovery + stagger-riposte 3.0x exist. R26 pins the spec data (active .04–.20, whiff .30, riposte .20–.50 @3.0x, just-guard .06, boss posture-only 1.5x) and the agreement of the live 3.0x with the table.
- **1.6 Poise** — pools/stagger/riposte exist (mob poise + `staggered()`, player 0–100). R26 adds the +6%/rank refinement law on the live hit path + the spec pool table.
- **1.7 Debug overlay** — F3 readout extended with the KT combat/water row (hitstop ticks, trauma, poise, stamina, i-frame lane, wave height under the player). The live tuning sliders ARE the settings registry's `camera.feel*` rows (applied live through `FeelSettings`).
- **2.x Animation** — the event scheduler/rotation/blending contracts are the R15+WO2 systems (ms-based attacks.json, clip events, blends pinned by their batteries). NOT reworked: the R26 audit found no gaps that justify destabilizing proven, pinned systems; recorded as-is.
- **3.1 Water** — `bf.water.WaveField` is new (the R26 signature system): N=8 Gerstner, hard cap Σs≤0.85, deep dispersion, Fenton–McKee shallow k (fixed ω0), float64 phase prewrap, Newton buoyancy inversion, shared polynomial trig, CPU/GPU parity harness (<1 mm), determinism. Wired: Main installs the world-seeded field; the F3 overlay reads live wave height; the phase set is the shader upload contract.
- **3.2/3.3 shading + underwater** — the R21 water shader stack (Fresnel/refraction/foam lanes) + the A1 underwater systems (fog/pressure/O2) already ship; NOT duplicated.
- **4 Boss** — bosses + `BossPhases` + `EnemyBrain` + attacks.json telegraphs exist. R26 ships the FAIRNESS AUDIT (every mob attack ≥250 ms; majority ≥400 ms reaction-dodgeable) as a battery gate. The flooded-arena slice reuses the existing bosses per the spec's own reuse directive.
- **5 Models** — audit-only per the cut lines (the ladder OBJs undelivered; `obj_to_boxmodel.py` + the honest manifest declarations shipped in R25/W-B).
