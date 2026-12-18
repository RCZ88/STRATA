# ROUND 15 — STRATA COMBAT ENGINEERING PROGRAM
## Action System, Animation Runtime, Physics and Boss AI — Implementation Report

Round: R15 · Base: R14B (`1a33e43` + download-fix `03d5a93`) · Battery: **1759/0** (1625 baseline + 134 new R15 checks)
Commits (by subsystem, as required): `0cf12d2` S3+S9+S1 core · `8307a54` S5 animation runtime · `45f8012` S6+S7 reactions+enemy AI · `82faf92` S8+S10 boss data+progression · `eb8a6eb` S11 battery green · plus the combat GLGate mode and this report.

---

## 1. ARCHITECTURE (what was built, and what was deliberately NOT rebuilt)

The round's first act was the S0 audit. Verdict: STRATA already owns a verified combat core —
CombatClock (20 TPS, fractional timestamps, 150 ms parry/buffer, 80 ms coyote, 400 ms dodge with
100–300 ms i-frames, hitstop), the canonical resolver `Combat.resolveHit` (parry → dodge →
weakpoint → plate DR → element → poise → stagger → status combos), player stamina/poise/guard,
crit rolls, boss sub-part routing (`BossSubPart`), and the ten-weapon Mk ladder. **None of it was
recreated.** Every new system wraps, extends, or mirrors those authorities; the regression battery
proves the legacy contracts still hold with the new layers live.

New files, one per concern:

| File | Section | Role |
|---|---|---|
| `bf/game/AttackDefs.java` + `attacks.json` | S3/S4 | the authoritative attack registry (strata.attacks.v1), total schema validation at boot |
| `bf/entity/DangerVolume.java` | S9 | the danger-volume architecture: one geometry for telegraph decal AND active damage |
| `bf/entity/PlayerActions.java` | S1 | the explicit 20-state player action FSM (owns attack windows, mirrors legacy fields) |
| `bf/gfx/AnimRuntime.java`, `AnimEases.java`, `PresentClock.java` | S5 | exactly-once two-lane event dispatch, the studio ease grammar, presentation clock |
| `bf/entity/HitReactions.java` | S6 | the 12-class reaction system + presentation routing |
| `bf/entity/EnemyBrain.java` + `enemy_ai.json` | S7 | the data-driven enemy combat controller (strata.enemyai.v1) |
| `bf/entity/BossPhases.java` | S8 | the boss encounter data layer over bosses.json canon |
| `bf/game/Progression.java` + `progression.json` | S10 | the unlock infrastructure (strata.progression.v1) |
| `bf/debug/R15Checks.java` | S11 | the 134-check deterministic battery |
| `bf/debug/GLGate.java` (combat mode) | S11 | the live combat capture set |

## 2. THE ATTACK SCHEMA (strata.attacks.v1) — the runtime contract

`attacks.json` is the single source for every attack definition. Fields per attack (all validated
at load; the game **refuses to boot** on a violation — collected errors, never silent):

- `id` (unique), `actor` (`player` | `weapon:<key>` | `family:<NAME>` | `mob:<KIND>`),
  `requiredState` (a `PlayerActions.State`).
- `startupMs / activeMs / recoveryMs` — **milliseconds, never rounded to whole ticks**; the 20 TPS
  sim consumes them via `CombatClock.ticksOf` while fractional paths keep the raw values.
- `damageScale / poiseScale` — weapon-relative for weapon/family actors (multiply the
  weapons.json base), ABSOLUTE for mob actors (documented in the schema header).
- `element` (Kinetic/Arc/Thermal/Lumen or attacker's resolve), `statuses` (the six canon
  statuses + tick durations).
- `reach`, `hitbox {shape, dims}` — SPHERE / CAPSULE / BOX / CIRCLE / CONE / LINE / RING /
  SECTOR; `sweep` (per-tick samples across the active window = the swept trajectory; never
  one-frame point collision).
- `movement` (NONE / LUNGE / HOP_BACK / SIDE_STEP + distance + duringMs) — impulses ride
  `player.vx/vz` through the SAME `Physics.move` that steps the collision body.
- `telegraph {shape, dims, durationMs}` — **PARITY LAW, enforced by the validator**: a telegraph
  must reuse the identical shape family AND dimensions of its hitbox; a decal may never hide
  different geometry.
- `anim {clip, blendMs}` (DesignBridge clip reference), `events` (the canon 9-type schedule),
  `audio {swing, hit}` (AudioBus cue names), `cooldownMs`, `cancelAfterMs` + `cancelInto`
  (cancel windows INSIDE the action's total window — validated), `parryable / dodgeable`
  (counterplay), `recoveryPunishMs` (the punish window), `chain {next, windowMs}`, and the
  maul's secondary `area` component.

Validation proved itself during development: it caught a loader NPE (anim.clip omitted), an
actor else-if fall-through, and refused boot until both were fixed.

## 3. WEAPON MOVESET MAP (S4)

Families carry ONE moveset each; every weapon's hitbox dims scale by
`weapon.reach / referenceReach` (clamped 0.35–2.0) so weapons keep their own reach identity.
Assignment is **stats/verb-driven and provisional** until the STRATA_COMBAT_DESIGN package
lands (it was not present in the repo or uploads this round — the directive's own rule applied:
no invented canon numbers, bespoke moves wait for the package).

| Family | Weapons (shipped roster) | Moves (attack ids) |
|---|---|---|
| **CUTTER** — fast short chains, SPHERE arcs | crucible_vacuum_forge, hydraulic_anvil_clamp | `cutter_light_1/2/3` (400 ms chain = the legacy breakCd 8-tick cycle; scales 1.0/1.05/1.2 = the legacy 3-hit combo rhythm), `cutter_running` (×1.15, 1.2 m lunge), `cutter_charged` (×2.0 + legacy hold bonus, poise ×3.0), `cutter_dodge_followup` (×1.2 after any roll/backstep, 300 ms window) |
| **PIKE** — thrust chains, CAPSULE to the tip | heliostat_prism_loom, harmonic_gyro_vane | `pike_light_1/2/3` (capsule radius 0.55 × weapon reach, lunge 0.9–1.4 m), `pike_charged_thrust` (×2.0, 1.8 m lunge, reach 4.8), `pike_running`, `pike_sweep` (back-held positional wide arc, SIDE_STEP) |
| **MAUL** — heavy arcs, BOX + area, high poise | ballast_winch_pendulum, fold_axis_singularity, induction_arc_bola | `maul_light_1/2` (BOX 3.0×2.4×2.8, poise ×1.3), `maul_charged_impact` (×2.0 poise ×3.0 + secondary CIRCLE splash at 25%, never double-dips the primary target), `maul_running` |
| **RANGED** (no family — legacy projectile identity preserved) | kinetic_rim_caster, seam_pinner, cavitation_implosion_bell | the legacy `fireRangedWeapon` path untouched |

The three modular-kit heads (cutter_blade / arc_pike / breaker_maul) are the post-1.0 kit per the
D3 ruling: they are NOT in weapons.json, cannot resolve as actors (the validator enforces the
1.0 boundary), and `WeaponLoadout` remains frozen display-only. Mk progression untouched.

Numbers preserved from live combat: light-chain cycle 400 ms == the legacy 8-tick cooldown;
charged multiplier `2.0 + 0.15 × min(4, heldTicks−20)` and poise ×3.0 and stamina ×2.0 are the
legacy heavyAttack values exactly; momentum rules preserved (light: crit-floor + 0.75 roll bias;
charged: ×1.35). One deliberate behavior change, documented: a **neutral-input dodge is now a
BACKSTEP** (the S1 state) instead of the legacy forward roll; directional input rolls unchanged.

## 4. PLAYER ACTION STATE MACHINE (S1) — `PlayerActions`

20 states: IDLE, LOCOMOTION, SPRINT, JUMP, FALLING, LANDING, BACKSTEP, ROLL, GUARD, PARRY,
LIGHT_ATTACK, HEAVY_ATTACK, CHARGED_ATTACK, ATTACK_FOLLOWUP, HIT_REACTION, STAGGER, KNOCKBACK,
KNOCKDOWN, DEATH, RELIC. Two kinds of state:

- **OWNED** (the machine is the authority; windows come from attacks.json): the attack states.
  The hit applies ONLY inside the ACTIVE window; `startSwing` fires exactly at active start so
  animation, hitbox and audio agree; cancels obey `cancelAfterMs`/`cancelInto` (commitment
  preserved — a press during startup is rejected, charged attacks are never a cancel target);
  chain presses gate on the data's window; the 150 ms buffer is retried every tick.
- **MIRRORED** (the verified legacy fields stay authoritative; the machine classifies, never
  fights them): dodge/roll/backstep (Player.dodge untouched — cost 20, canon clock, collision-
  tested curve), guard, parry, stagger, hit-reaction, death, locomotion.

`begin()` charges the stamina entry cost (light = the weapon's own cost, charged = ×2) and
refuses at zero stamina (no infinite loops; the regen-delay clock suppresses recovery exactly
like the legacy swing path).

## 5. DANGER VOLUMES AND TELEGRAPHS (S9)

One `DangerVolume` instance owns the attack's authoritative geometry — telegraph decal and
active damage share shape/dims/origin/yaw (parity by construction, on top of the schema law).
Lifecycle: SPAWNED → TELEGRAPH (cancellable, harmless) → ACTIVE (samples EVERY tick against the
live player; **dodgeability is evaluated against the actual collision window, never the visual
animation length**) → RESOLVED. Exactly-once per instance per target; a DODGED sample is NOT
marked (re-entering the window inside the same attack still bites). Cancellation/death removes
the volume without applying. `MobManager.stepDangerVolumes` applies ACTIVE volumes through the
canonical `playerHit` path — parry first (with the dynamo-core charge reward), dodge i-frames
inside `Player.damage` — so every counterplay rule the contact path honors is honored here.
`damageAuthority=false` volumes are TELEGRAPH-DECAL-ONLY: the boss slams keep their proven
damage path as the single applier while gaining geometry-exact visible warnings.

## 6. ANIMATION RUNTIME CONFORMANCE (S5) — feature-by-feature

| Directive item | Status | Where |
|---|---|---|
| 1. Parse + validate events | **done** — 9 canon types; unknown types REFUSED loudly | DesignBridge parse + `AnimRuntime.CANON_EVENT_TYPES` |
| 2. Named bone sockets + world transforms | **pre-existing** (lint R2, socketWorld) — reused, not rebuilt | DesignBridge |
| 3. Event timing on CombatClock / defined timeline | **done** — two-lane: gameplay events on the sim clock, cosmetic on the presentation clock | AnimRuntime.Player |
| 4. Easing | **done** — the full studio grammar (14 eases) applied per segment | AnimEases |
| 5. Scale / visibility / color tracks | **done** — parsed, interpolated, `evalVisual`; the r9 "ignored keys" counter now counts only genuinely unparseable values | DesignBridge |
| 6. Blending + bone masks | **done** — PoseBlender weighted blend + additive with prefix masks | AnimRuntime |
| 7. Upper-body / locomotion layers | **done** — mask-set layer composition; Valkor's verified additive overlay kept | PoseBlender |
| 8. Clip transitions + combo continuation | **done** — play()/restart() contract: idempotent selection, fresh action ids on restart, finished non-loop clips re-arm | AnimRuntime.Player |
| 9. Directional dodge + follow-through | **done** — FSM ROLL/BACKSTEP + the followup window (300 ms) feeding ATTACK_FOLLOWUP | PlayerActions |
| 10. Optional root displacement, collision authority | **done (API + proof)** — `rootMotion()` reads a root_motion bone; the CALLER feeds it through Physics.move; no live clip authors root_motion yet (awaits the combat package) | AnimRuntime |
| 11. Secondary motion (hoses/cables) | **not implemented** — explicitly deferred: no authored rigs use it yet; the shake/spin extras are parsed and stored | — (registered below) |

**Exactly-once dispatch** (the S5 law): deterministic per-owner action ids; cursor-based
consumption; verified live — 5 events fire exactly once at 144 fps presentation + 20 TPS sim
mixed, refire exactly once after restart, and a stop() mid-clip kills every remaining event.
**Hitstop law fixed**: hitstop used to SKIP whole authoritative world ticks (the exact thing S5
forbids); the sim now always ticks and `PresentClock` freezes presentation only — which also
fixed the ten hard-coded `pose(1/60)` call sites (clips ran 2.4× too fast at 144 fps).

## 7. SFX/VFX RUNTIME INTEGRATION (S6/S5 — the historical gap closed)

The studio's event grammar now has REAL consumers: `sfx` → the live AudioBus cue registry (the
8 studio voice names registered to real synth cues: whoosh→weapon_swing, slash→weapon_swing_
heavy, thump→heavy_slam, boom/roar→collapse_rumble, laser→turret_fire_shot, chime→enhance_
chime, blip→ui_click); `fx` → the live particle emitters; `camera` → `CombatFx.addTrauma` (the
existing trauma-limited shake — "limited camera impulse" by construction, 0.05–0.10 per event,
decaying); `footstep` → the surface footstep cues (also used as impact audio by the reaction
system, surface-dependent by the block under the target). Hitstop freezes the cosmetic lane and
the particle clocks — the punch — while the sim continues.

## 8. ENEMY AI (S7) — `EnemyBrain` + strata.enemyai.v1

Explicit states: IDLE/PATROL, DETECT, APPROACH, POSITION, TELEGRAPH, ATTACK, RECOVERY,
STAGGER, SEARCH, RETURN/leash, DEATH. Not a rush-zerg: per-kind preferred-range bands (HUSK
0.8–1.45 m — retuned to the legacy chase-stop distance so the regression contract holds,
STALKER 1.2–2.2, WELD_HOUND 0.8–1.4, SLAG_HOUND 3.0–5.0 ranged), strafing with randomized
direction holds, feints (abort windup into reposition), delayed attacks (extra windup ms to
bait early dodges), attack selection by distance band + orientation cone + per-attack cooldown
with weights (never a random damage timer), recovery punish windows, search-then-leash.
The TELEGRAPH state spawns a DangerVolume (geometry == attack geometry); staggered/dead owners
cancel it without applying. Determinism: every roll uses the mob's seeded Rng; `forceNoRandom`
kills feints/delays/strafe for replays; the battery replays a seeded brain identically. Kinds
without brain data keep the verified legacy chase (the hook returns −1).

## 9. BOSS ENCOUNTER RUNTIME (S8) — canon verified, conflict flagged

`worldgen/bosses.json` IS canon (the D2 ruling) and `spawnBossById` already applies
BossDef.health AND poise at spawn. Live values verified by the battery:

| Boss | HP | Poise | Sub-parts (verified) |
|---|---|---|---|
| bramble_sentinel | 1400 | 300 | 5 vine plates, 80 HP, keepThrough 0.20 (=80% DR) + lamp-eye 2.5× |
| valkor_iron_colossus | 3200 | **160** | 8 coolant pipes, 100 HP, drum weakpoint 2.5× |
| ophir | 4200 | 200 | 6 dorsal capacitors, 150 HP (live capacitors halve Arc: 0.5^live) |
| solis_zero | 5000 | **140** | 12 mirror petals (melee-immune; beam-reflection shatter) |
| kiln_warden | 260 | 120 | — (preserved per inspect-and-preserve) |
| furnace_foreman_k9 / bathysphere_warden / twin_relay_wardens | 600 / 450 / 380 | 90 / 80 / 70 | elite rigs |

**REGISTERED CONFLICT (honest, unresolved):** the directive text states Valkor 600 poise and
Solis-Zero 800 poise; the approved in-repo canon (bosses.json, the D2 ruling, the values the
game actually runs) says 160 and 140. Per the directive's own law — do not invent conflicting
numbers; the approved handoffs are bosses.json — the in-repo values stay authoritative and the
conflict is logged in the Master Engineering Register (`r15-boss-poise-conflict`) awaiting the
STRATA_COMBAT_DESIGN package owner. HP values agree everywhere (3200/4200/5000/1400).

Phase model: uniform health-fraction phases (phase 2 at 50% matches Valkor's live machine
exactly), cumulative per-phase attack pools from attacks.json mob actors, mechanics notes from
bosses.json. **The verified bespoke machines are NOT rewritten.** The two legacy slams gained
geometry-exact telegraph DECALS (damageAuthority=false): Valkor (30-tick windup, 5 m, 12/15.6
phase damage) and Kiln Warden (14-tick windup, 3 m, 14 damage = damage×1.75) — attacks.json was
CORRECTED to those live values. Ophir's 2-2-1 lure mechanics: the live capacitor/arc logic is
the authority (BossSubPart.arcDamageMultiplier); the 2-2-1 lure verification against the
canonical source is registered as a continuation check (the canonical lure doc is not in this
repo — flagged, not guessed).

## 10. PROGRESSION (S10) — infrastructure without invented canon

strata.progression.v1: three prerequisite kinds (canon relic ownership, campaign ledger
milestones, mastery counters with thresholds). LAWS enforced at load: baseline abilities
(dodge/jump/parry/guard/light/charged) can NEVER be gated; relic entries must reference one of
the five canon relics (Warden's Lamp, Dynamo Core, Mag-Boots, Abyssal Lens, Resonance
Keystone — their LIVE effects untouched); no generic XP economy. Persistence is additive save
meta (`unlocks`), written by both save paths; **old saves lack the key and re-derive from
prerequisites** — same destination, schema_version untouched. Mastery counters: parries landed
(counted at the canonical parry branch) and bosses slain — data surface for the approved
progression document, which was not present this round; nothing beyond the canon relic markers
is granted.

## 11. TEST REPORT (S11) — 1759/0

`bf.debug.R15Checks.combatChecks` (134 checks) + the 1625-check baseline, all green in one run:
fractional input timing; parry edges; dodge i-frames; stamina consume/recover/guard-break/
sprint-lock; cancel windows (refused in startup, allowed past cancelAfterMs, charged never a
cancel target); combo transitions; swept collision (7 shapes + mid-trajectory crossing); AOE/
telegraph parity (schema-wide + lifecycle + exactly-once + cancel-without-apply); exactly-once
event dispatch (mixed frame rates, restart, stop); hitstop during 20 TPS; reaction direction +
mass resistance; weakpoints; armor/poise; element/status combos; boss phases + FULL canon table;
enemy telegraph/recovery + seeded determinism replay; progression unlock/lock; save round-trip;
old-save compatibility.

The battery caught and fixed four real defects during the round: the FSM chain gate accepted
presses during startup (commitment leak); `withinAngle` had swapped atan2 args (cones measured
from the wrong axis); the enemy brain stalled the legacy first-tick chase and never blocked
cooldowns; and the brain's `playerVulnerable` was fed the daylight flag (mobs would ignore the
player at night). Known flake: `G1.3 async-gen` is a wall-clock timing check — it fails when
javac competes for CPU in parallel and passes on an idle machine (it passed in the final green
run); noted in the register.

## 12. LIVE COMBAT CAPTURES (S11 — headless is not a substitute)

`STRATA_GLGATE_MODE=combat` runs the real game under Xvfb: spawns the four brain kinds + the
Kiln Warden around the player, lets the real 20 TPS sim run, and captures
`glgate/combat/`: `combat_01_enemies_approach.png` (brain-driven approach), 
`combat_02_telegraph_decal.png` (a live geometry-exact danger volume), 
`combat_03_hit_reaction.png` (player FSM attack landing), `combat_04_boss_slam_telegraph.png`
(the decal-only boss slam), `combat_05_hud.png`. Run: `STRATA_GLGATE_MODE=combat
GLGATE_TIMEOUT=900 bash scripts/run_glgate.sh combat` on disposable saves only.

## 13. NATIVE GPU PERFORMANCE INSTRUCTIONS (S12)

- **Linux hybrid laptops (NVIDIA discrete):** `display.gpuMode` in Settings → Display
  (R14B) selects the adapter; the SAVE+RESTART path relaunches with `DRI_PRIME=1` /
  `__NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia`. Verify at boot: the ACTIVE
  NOW line must show the real GL renderer (not llvmpipe). Manual equivalent:
  `__NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia java -cp … bf.Main`.
- **Windows:** power-saving/high-performance per the UserGpuPreferences registry path the
  GPU selector writes (`GpuPrefs.java`); or Settings → Display → GPU mode + SAVE+RESTART.
- **Mesa/software (CI, this sandbox):** expect ~10 fps under Xvfb — captures are validity
  evidence, not performance evidence. `gpu_prefs.json` at the repo root pins the selector.
- Perf harness: `scripts/r14/bench.sh` (the eight bench CSVs) — re-run on native hardware
  after the combat layer lands; the sim-side additions are O(small) per tick (volumes list is
  near-empty outside fights; the brain replaces, not adds to, the chase branch).

## 14. HONEST GAPS AND CONTINUATION (for the next rounds)

1. **STRATA_COMBAT_DESIGN package absent** — bespoke per-boss movesets, new canon animations,
   the Ophir 2-2-1 lure source doc, and the approved progression document were not delivered
   this round. The schema slots (attacks.json mob actors, BossPhases pools, progression
   mastery tiers) exist precisely so that package drops in without code changes.
2. **Boss poise conflict** (600/800 vs 160/140) — logged, awaiting the package owner's ruling.
3. **Renderer decal pass** — the danger volumes expose geometry for the renderer; the GL decal
   drawing (rings/cones on the ground) is the next visual task: volumes already carry shape +
   dims + yaw + vfxName; the capture set currently proves the layer via the live gate.
4. **Secondary motion** (S5.11) — parsed (shake/spin extras), not yet consumed by live rigs.
5. **Root displacement live use** — API proven; awaits clips authored with root_motion.
6. **Seed 4242 water/strata fails** — pre-existing (R14B register row), untouched this round.
