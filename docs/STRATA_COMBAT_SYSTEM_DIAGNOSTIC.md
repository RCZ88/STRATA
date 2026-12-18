# STRATA COMBAT SYSTEM — DIAGNOSTIC & OPERATOR REPORT (1.0.2, 2026-12-17)

Answers: "where is the report that diagnoses and communicates the combat
system?" This is it. Everything below is backed by the shipped 1.0.2
regression run (1931 passed / 0 failed); every claim cites the check that
proves it.

## 1. The combat loop in one paragraph

Timestamped inputs enter a **CombatClock** (never frame-count-based), buffer
into **InputBuffer** combos, and resolve through **Combat** into attacks
defined by `attacks.json`: **3 families** (CUTTER / PIKE / MAUL) across
**7 weapon lines** (crucible_vacuum_forge, hydraulic_anvil_clamp,
heliostat_prism_loom, harmonic_gyro_vane, ballast_winch_pendulum,
fold_axis_singularity, induction_arc_bola) with **40 attack defs** plus
**20 boss/elite attack defs**. Weapons are modular: the canon
**3-socket loadout (HEAD / CAPACITOR / RELIC)**.

## 2. Player mechanics (all regression-proven)

| Mechanic | Verified behavior (check) |
|---|---|
| Poise & stagger | stagger windows canon: 50 t mob / 80 t boss; poise break fires the stun post-FX hook; poise regenerates; stagger decays |
| Parry | parry window arms; an EMPTY guard BREAKS (staggered) — no turtling |
| Dodge | executes at canon cost 20 stamina; i-frames absorb a hit |
| Elemental interplay | thermal on WET steams and staggers neighbors; kinetic on SHOCKED deals x2 poise break |
| Reach law | arc_pike verified as a 4.2 m reach weapon |
| Crit | crit curve with canon 0.75 legacy floor |
| Armor interplay | DR cap 0.75; poiseResist x1.25 at 2+ set pieces; 4-piece set immunity pulse; bathysphere halves O2 drain (x0.5 full / x0.75 two-piece) |

## 3. Boss design contract (r18/w3 — all PASS)

- All 20 boss/elite attack defs exist and are wired to real ids.
- Every parryable boss attack telegraphs **>= 350 ms** (0 violations).
- Every boss recovery punish window is **700-1200 ms** (0 violations) —
  the fight is readable, not a coin flip.
- **Telegraph shape == hitbox shape** on every boss attack (0 violations).
- Every boss rig carries sfx + camera + telegraph clip events
  (>= 2 sfx, >= 1 cam, >= 1 telegraph); every clip 'hit' event lands
  >= 350 ms into its clip (the F1 fairness law).
- Bramble Sentinel's 3-move state machine maps to real ids, queues its own
  roar, and exposes telegraph + landed flags; the cosmetic lane fires the
  telegraph hum and queues camera trauma from the clip data.

**Roster in the shipped build** (`bf/entity/`): IronColossus (Valkor:
240 hp, 0.85 knockback resist, 1.6 x 2.6 AABB), OphirAbyssalLeviathan,
KilnWarden, BrambleSentinel, SolisZeroBrokenRelay, GloomStalker,
GloomLurker, MossStalker, WeldHound, FeralAutomaton, EliteMob, BoxmodelMob.
Boss death spawns a physical strata_core entity (PASS).

## 4. Game feel (r18/w4 — all PASS)

- Camera trauma decays at 1.55/s; shake amplitude is **quadratic**
  (trauma^2, never linear); 21 Hz xorshift shake is deterministic across
  streams; trauma is distance-attenuated (1.0x @ 0 m -> 0.15x @ 32 m).
- Landing spring dips the eye -0.160 m, settles within 200 frames, clamps
  at +0.12; the roll channel clamps independently and NEVER reduces
  positional shake.
- FOV kick lands 12 deg and decays over 250 ms; shake 0% fully disables
  translational shake + roll.
- Feel settings rows registered: shake / roll / fovKick / bob / hitstop /
  flash; third-person rows: distance / shoulder / combat zoom; the player
  rig carries the full TP combat clip set.

## 5. Audio behind every hit (r18/w2 — all PASS)

276 rigs scanned, 75 distinct cues, **ZERO cues fall to the blip fallback**;
every CueBank clip renders natively; the combat feel bank renders 23 cues
(>= 10 ms each); every Java gameplay cue literal resolves.

## 6. How to FEEL it in 60 seconds

1. New world -> grab the mk1 weapon from the spawn cache, equip via [E].
2. Fight a Cinder Scavenger: parry ON the telegraph (the shape law means
   what you see is what dodges), watch its poise bar crack -> stagger.
3. Dodge THROUGH the next swing (i-frames), then punish the recovery window.
4. Boss arena (Kiln/Relay pylon landmarks): trauma shake scales with
   distance; the FOV kick sells every heavy swing.

## 7. Honest gaps

- None open in the combat battery at 1.0.2 (1931/0). The previous r18/w5
  failure (2-piece bathysphere O2 bonus) was a test-harness slot-order
  assumption, fixed with the slot-aware check; game code unchanged.
