# W5 COMBAT FEEL BASELINE — R28 VERIFY & COMPLETE (agent A6 COMBAT)

Date: 2025-12-22 · Mode: RESEARCH + REPORT ONLY — no tuning, no game run, no file touched except this report.
Method: every number below is mined from source (`bf.*` under `/home/z/my-project/blockforge`) with file:line.
Engine: 20 TPS fixed tick (`bf/CombatClock.java:16` `TICK_MS = 50.0`); attacks `resources/attacks.json` format
`strata.attacks.v1`; clips via `bf.gfx.AnimRuntime` + `DesignBridge`. Canon pins (parry 150 ms / buffer 150 ms /
coyote 80 ms / dodge 400 ms with i-frames only 100–300 ms) all CONFIRMED in code and pinned by the battery (§3).

---

## 1. THE CANON WINDOWS (CombatClock) — all values in MS

Source: `src/main/java/bf/CombatClock.java` (v5.7 spec 4.3, "integrated VERBATIM from the STRATA v8.0 Part 2
reference implementation", lines 6–14).

| Window | Value (ms) | Ticks @20 TPS | file:line |
|---|---|---|---|
| Tick period | **50.0** (= 20 TPS) | 1 | CombatClock.java:16 |
| Parry window | **150.0** | 3 (`parryTicks()` = `ticksOf(150)`) | CombatClock.java:17, :37-39 |
| Input buffer | **150.0** | 3 (`bufferTicks()`) | CombatClock.java:18, :54-56 |
| Coyote | **80.0** | 2 rounded (`coyoteTicks()`), but live gate is ms-exact | CombatClock.java:19, :58-60, :136-139 |
| Dodge (dash) duration | **400.0** | 8 (`dodgeTicks()`) | CombatClock.java:20, :41-43 |
| Dash i-frames | **[100, 300)** — start 100 inclusive, end 300 exclusive | 4 (`dodgeIframeTicks()` = ticksOf(300−100)) | CombatClock.java:21-22, :50-52, :125-128 |
| Roll (Q-hold) duration | **500.0** | 10 (`rollTicks()`) | CombatClock.java:26, :46-48 |
| Roll i-frames | **[120, 360)** | own executor, distinct from dash | CombatClock.java:27-28, :131-134 |
| Queue trim (buffer expiry) | inputs older than `now − 150 ms` dropped each tick | — | CombatClock.java:101-105 |
| Hitstop | freezes resolution clock only; queue keeps trimming; sim never pauses (presentation-only, R15/S5) | — | CombatClock.java:96-98, :108-118; Main.java:1845-1863 |

Gates (the live player mirrors these exactly):
- `isParryActiveAt` — `0 ≤ t−start ≤ 150` (CombatClock.java:120-123). Live trigger: `InputController.java:1192-1193`
  (`buffer.consume(BLOCK) && player.canAct()` → `player.parryTicks = CombatClock.parryTicks()`), decay 1 tick/tick
  at Player.java:869-871.
- `isDodgeInvulnerableAt` — `100 ≤ t−start < 300` (CombatClock.java:125-128); live mirror `Player.dodgeIframesActive()`
  Player.java:272-276; age advance Player.java:856-857.
- `isRollInvulnerableAt` — `120 ≤ t−start < 360` (CombatClock.java:131-134); live mirror `Player.rollIframesActive()`
  Player.java:400-404; age advance Player.java:863-866.
- `isCoyoteEligible` — `0 ≤ t−start ≤ 80` (CombatClock.java:136-139); live ms-exact gate `Player.coyoteActive()`
  Player.java:283-285, grant/consume Player.java:290-299, age advance Player.java:1048-1059 (the W3 fix: the rounded
  `coyoteTicks()` = 2 ticks silently granted 100 ms; the fractional path restored 80 ms).
- Buffered consumption: `consumeBuffered(action, now)` accepts an unconsumed queued press of that action whose age
  is `0..150 ms` and bumps the monotonic counter (CombatClock.java:141-157, :159-162).

Dodge executors: dash `Player.dodge()` Player.java:227-267 (cost 22, 400 ms, i-frames via CombatClock); roll
`Player.roll()` Player.java:423-453 (cost 26, own 500 ms executor, neutral input = backstep); air-dash reuses the
400 ms dash clock, 1 charge refilled on landing (Player.java:455-472, :375, :1337); water lunge = mobility, NO
i-frames (Player.java:301-309). Verbs are mutually exclusive by entry gate (Player.java:228, :424-425; proven by
EngineR2Checks.java:417-423).

---

## 2. PER-ATTACK FRAME DATA (attacks.json, `strata.attacks.v1`)

Durations are MILLISECONDS authored in data and "never rounded to whole ticks by this file" (attacks.json comment,
lines 4-6); the 20 TPS sim consumes them via `CombatClock.ticksOf()` (attacks.json comment; CombatClock.java:33-35).
Damage scale semantics (attacks.json comment lines 8-13): `family:`/`weapon:` actor scales MULTIPLY the weapon's
weapons.json base; `mob:` actor scales ARE the absolute hit damage/poise; `player:` = absolute.

### 2a. Player weapon movesets (families per attacks.json "families" block)

Family map (attacks.json "families", S4, "provisional"): CUTTER = crucible_vacuum_forge, hydraulic_anvil_clamp;
PIKE = heliostat_prism_loom, harmonic_gyro_vane; MAUL = ballast_winch_pendulum, fold_axis_singularity,
induction_arc_bola; ranged trio has NO family by design: kinetic_rim_caster, seam_pinner, cavitation_implosion_bell
(attacks.json comment lines 26-28). HEAD families: cutter_blade / arc_pike / breaker_maul.

| Attack (attacks.json:line) | State | Windup/Startup | Active | Recovery | Total (ms) | dmgScale | poiseScale | Reach | cancelAfter (ms) | cancelInto | Chain (window) | Stamina (light = weapon cost; charged ×2) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| cutter_light_1 (:65) | LIGHT_ATTACK | 100 | 120 | 180 | 400 | 1.00 | 1.0 | 3.0 | 220 | ROLL/BACKSTEP/GUARD | →2 (600 ms) | weapon `staminaCost` (crucible 12 / clamp 14) |
| cutter_light_2 (:107) | LIGHT_ATTACK | 90 | 120 | 190 | 400 | 1.05 | 1.0 | 3.0 | 210 | same | →3 (600 ms) | same |
| cutter_light_3 (:149) | LIGHT_ATTACK | 120 | 150 | 260 | 530 | 1.20 | 1.2 | 3.0 | 270 | same | end (recoveryPunish 60) | same |
| cutter_running (:188) | LIGHT_ATTACK | 140 | 160 | 260 | 560 | 1.15 | 1.1 | 3.0 | 300 | same | — (punish 80) | same |
| cutter_charged (:227) | CHARGED_ATTACK | 150 | 180 | 300 | 630 | 2.00 | 3.0 | 3.0 | 330 | none (punish 150) | — | ×2 weapon cost |
| cutter_dodge_followup (:262) | ATTACK_FOLLOWUP | 90 | 120 | 240 | 450 | 1.20 | 1.1 | 3.0 | 210 | ROLL/GUARD | — (punish 40) | weapon cost |
| pike_light_1 (:295) | LIGHT_ATTACK | 130 | 140 | 210 | 480 | 1.00 | 0.9 | 4.2 | 270 | ROLL/BACKSTEP/GUARD | →2 (600 ms) | loom 10 / vane 9 |
| pike_light_2 (:338) | LIGHT_ATTACK | 120 | 140 | 220 | 480 | 1.05 | 0.9 | 4.2 | 260 | same | →3 (600 ms) | same |
| pike_light_3 (:381) | LIGHT_ATTACK | 140 | 150 | 300 | 590 | 1.25 | 1.1 | 4.4 | 290 | same | end (punish 80) | same |
| pike_charged_thrust (:421) | CHARGED_ATTACK | 170 | 200 | 380 | 750 | 2.00 | 3.0 | 4.8 | 370 | none (punish 180) | — | ×2 |
| pike_running (:457) | LIGHT_ATTACK | 150 | 150 | 280 | 580 | 1.15 | 1.0 | 4.2 | 300 | same | — (punish 80) | weapon cost |
| pike_sweep (:497) | LIGHT_ATTACK | 200 | 160 | 440 | 800 | 1.10 | 1.3 | 3.4 | 360 | ROLL/BACKSTEP | — (punish 120) | weapon cost |
| maul_light_1 (:535) | LIGHT_ATTACK | 190 | 170 | 320 | 680 | 1.00 | 1.3 | 3.6 | 360 | ROLL/BACKSTEP | →2 (700 ms) | pendulum 15 / fold 13 / bola 10 |
| maul_light_2 (:573) | LIGHT_ATTACK | 180 | 170 | 340 | 690 | 1.05 | 1.3 | 3.6 | 350 | same | end (punish 100) | same |
| maul_charged_impact (:608) | CHARGED_ATTACK | 220 | 220 | 520 | 960 | 2.00 | 3.0 | 3.6 + CIRCLE splash r2.6 ×0.25 | 440 | none (punish 260) | — | ×2 |
| maul_running (:652) | LIGHT_ATTACK | 200 | 170 | 400 | 770 | 1.30 | 1.5 | 3.6 | 370 | ROLL/BACKSTEP | — (punish 140) | weapon cost |
| cutter_head_light (:1584) | LIGHT_ATTACK | 171 | 99 | 180 | 450 | 1.00 | 1.0 | 2.2 | 315 | ROLL/BACKSTEP/GUARD | — (WO2 canon row 0-171-270-450) | cutter_blade 10 |
| cutter_head_charged (:1625) | CHARGED_ATTACK | 171 | 99 | 180 | 450 | 2.00 | 3.0 | 2.2 | 315 | none (punish 150) | — | ×2 = 20 |
| pike_head_light (:1663) | LIGHT_ATTACK | 209 | 121 | 220 | 550 | 1.00 | 0.9 | 3.2 | 385 | ROLL/BACKSTEP/GUARD | — (canon 0-209-330-550) | arc_pike 11 |
| pike_head_charged (:1705) | CHARGED_ATTACK | 209 | 121 | 220 | 550 | 2.00 | 2.0 | 3.2 | 385 | none (punish 200) | — | ×2 = 22 |
| maul_head_light (:1743) | LIGHT_ATTACK | 285 | 165 | 300 | 750 | 1.00 | 2.0 | 2.4 | 525 | ROLL/BACKSTEP | — (canon 0-285-450-750) | breaker_maul 14 |
| maul_head_charged (:1780) | CHARGED_ATTACK | 285 | 165 | 300 | 750 | 2.00 | 3.0 | 2.4 + CIRCLE r1.8 ×0.5 | 525 | none (punish 250) | — | ×2 = 28 |

Weapon base damage (weapons.json): crucible_vacuum_forge 5.0 (:118), hydraulic_anvil_clamp 6.5 (:152),
heliostat_prism_loom 5.2 (:254), harmonic_gyro_vane 4.6 (:288), ballast_winch_pendulum 5.5 (:220),
fold_axis_singularity 6.0 (:322), induction_arc_bola 3.6 (:84); ranged (no family): kinetic_rim_caster 4.5 (:16),
seam_pinner 4.0 (:50), cavitation_implosion_bell 4.8 (:186). HEAD items (items.json): cutter_blade 9.5 (:223),
arc_pike 10.5 (:237), breaker_maul 14.0 (:251). Damage ladder: mk tiers ×1.0/1.3/1.6/1.9 (WeaponMk.java:20
`MK_MULT = {1.0,1.3,1.6,1.9}`) × refine +5%/rank capped 3 (WeaponInstance.java:98-100, :47). Live damage formula:
`weapon.damage × (def.damageScale + chargeBonus)` (InputController.java:1805-1806) × crit × (staggered ? 3.0 : 1.0)
× (combo-finisher ? 1.2) × weakpoint (InputController.java:1936).

### 2b. Enemy attacks (actor `mob:` — damageScale/poiseScale are ABSOLUTE hit damage/poise)

| Attack (attacks.json:line) | Mob | Startup | Active | Recovery | Total | Dmg | Poise | Reach | Telegraph (shape, ms) | Parryable | recoveryPunish (ms) |
|---|---|---|---|---|---|---|---|---|---|---|---|
| husk_swipe (:692) | HUSK | 0 | 80 | 720 | 800 | 2 | 8 | 2.6 | CONE r2.6/90°, **350** | yes | 350 |
| stalker_lunge (:728) | STALKER | 60 | 120 | 920 | 1100 | 3 | 12 | 3.0 | LINE r0.6/l3.0, **400** | yes | 420 |
| weld_hound_bite (:770) | WELD_HOUND | 0 | 80 | 640 | 720 | 4 | 10 | 2.2 | CONE r2.2/70°, **300** | yes | 300 |
| slag_hound_ember_spit (:806) | SLAG_HOUND | 0 | 100 | 1100 | 1200 | 2 (+BURNING 80, THERMAL) | 6 | 1.8 | CIRCLE r1.8, **600** | **no** (dodgeable) | 500 |
| valkor_gantry_slam (:844) | VALKOR_IRON_COLOSSUS | 0 | 140 | 1360 | 1500 | 12 (KINETIC) | 40 | 4.5 | CIRCLE r5.0, **1500** | yes | 800 |
| kiln_warden_crucible_slam (:881) | KILN_WARDEN | 0 | 120 | 1180 | 1300 | 14 (THERMAL) | 30 | 3.5 | CIRCLE r3.0, **700** | yes | 800 |
| bramble_floodgate_slam (:917) | BRAMBLE_SENTINEL | 0 | 150 | 1150 | 1300 | 10 | 35 | 3.4 | CIRCLE r3.4, **700** | yes | 900 |
| bramble_vine_whip_lash (:952) | BRAMBLE_SENTINEL | 0 | 120 | 800 | 920 | 7 | 20 | 4.2 | CONE r4.2/70°, **550** | yes | 900 |
| bramble_root_burst (:989) | BRAMBLE_SENTINEL | 0 | 100 | 1000 | 1100 | 8 | 18 | 5.5 | RING 1.5–5.5, **850** | **no** | 900 |
| valkor_crucible_sweep (:1026) | VALKOR_IRON_COLOSSUS | 0 | 140 | 1200 | 1340 | 12 | 40 | 5.5 | CONE r5.5/100°, **600** | yes | 900 |
| valkor_ingot_hurl (:1063) | VALKOR_IRON_COLOSSUS | 0 | 200 | 1100 | 1300 | 9 | 15 | 12.0 | CONE r12/18°, **900** | yes | 900 |
| ophir_jaw_snap (:1100) | OPHIR_LEVIATHAN | 0 | 150 | 900 | 1050 | 14 | 30 | 3.5 | CONE r3.5/60°, **600** | yes | 900 |
| ophir_capacitor_surge (:1137) | OPHIR_LEVIATHAN | 0 | 120 | 1100 | 1220 | 12 (ARC) | 20 | 6.5 | RING 2.0–6.5, **900** | **no** | 900 |
| ophir_undertow_drag (:1175) | OPHIR_LEVIATHAN | 0 | 200 | 1000 | 1200 | 6 | 12 | 5.0 | CIRCLE r5.0, **1000** | yes | 900 |
| solis_mirror_beam_sweep (:1210) | SOLIS_ZERO | 0 | 200 | 1000 | 1200 | 12 (LUMEN) | 15 | 14.0 | CONE r14/30°, **800** | yes (mirror-reflectable) | 900 |
| solis_petal_shatter_ring (:1248) | SOLIS_ZERO | 0 | 100 | 900 | 1000 | 10 (LUMEN) | 18 | 7.0 | RING 1.5–7.0, **700** | **no** | 900 |
| solis_resonance_pulse (:1286) | SOLIS_ZERO | 0 | 150 | 850 | 1000 | 8 | 22 | 5.0 | CIRCLE r5.0, **600** | yes | 900 |
| kiln_warden_shield_bash (:1321) | KILN_WARDEN | 0 | 100 | 700 | 800 | 6 | 25 | 3.2 | CONE r3.2/80°, **450** | yes | 900 |
| kiln_warden_vent_burst (:1358) | KILN_WARDEN | 0 | 100 | 800 | 900 | 5 (THERMAL) | 10 | 4.5 | RING 1.0–4.5, **500** | **no** | 900 |
| foreman_mortar_lob (:1396) | FURNACE_FOREMAN_K9 | 0 | 100 | 1000 | 1100 | 8 (THERMAL) | 12 | 6.0 | RING 2.0–6.0, **800** | **no** | 900 |
| foreman_poker_ram (:1434) | FURNACE_FOREMAN_K9 | 0 | 120 | 700 | 820 | 7 | 25 | 4.0 | CONE r4.0/50°, **500** | yes | 900 |
| warden_chain_anchor_sweep (:1471) | BATHYSPHERE_WARDEN | 0 | 130 | 900 | 1030 | 9 | 22 | 4.5 | CONE r4.5/120°, **650** | yes | 900 |
| warden_linked_lunge (:1508) | TWIN_RELAY_WARDEN | 0 | 120 | 750 | 870 | 8 (ARC) | 18 | 5.0 | CONE r5.0/40°, **550** | yes | 900 |
| warden_beam_pulse (:1546) | TWIN_RELAY_WARDEN | 0 | 150 | 900 | 1050 | 7 (LUMEN) | 10 | 10.0 | CONE r10/25°, **750** | yes | 900 |

Telegraph→damage law: the danger volume holds TELEGRAPH for `telegraph.durationMs`, then ACTIVE for `activeMs`,
applying damage once per instance through the canonical playerHit path (DangerVolume.java:209-224 advance;
EnemyBrain.java:37-41 "telegraph geometry IS the attack geometry (the parity law)"). Boss rows marked
`comment_live` in attacks.json carry `damageAuthority=false` — the volume is the TELEGRAPH DECAL ONLY and the boss's
proven bespoke damage path stays authoritative (e.g. attacks.json:844 "Valkor slamDamage 12/15.6 phase-scaled").

---

## 3. CANON PINS AND THE BATTERY CHECKS THAT PROVE THEM

The live combat battery order is wired in `HeadlessTest.java:340-398` (EngineR2Checks at :377, KingTideChecks at
:391). `R28Checks.java` (header :7-29) contains **no** dodge/parry/cancel/buffer/hitstop pins — it is the
blur/water/rain/UI/camera/PLACE-GLIDE-CLIMB live-defect round. The feel canon lives in the four sets below.

### 3a. CombatClock / fractional-tick canon (`HeadlessTest.combatClockChecks`, v5.7)

| Check (HeadlessTest.java) | What it proves |
|---|---|
| :14493 "p2 combat: CombatClock windows in ticks (parry 3, dodge 8, iframes 4+2, buffer 3, coyote 2)" | `ticksOf` conversion of the ms canon: parry 150→3, dodge 400→8, i-frame span 200→4, buffer 150→3, coyote 80→2 |
| :13756/:13758 "buffered PARRY consumed inside the 150 ms window" | `consumeBuffered` honors the 150 ms buffer on a 0.3-alpha press |
| :13760/:13766 "parry ACTIVE across the whole 150 ms window… resolution at 0.3 vs 0.7 fractional offsets" | parry gate is ms-exact at fractional tick offsets (150.001 fails) |
| :13772 "dodge i-frames exactly 100..300 ms" | 99.999 not invulnerable, 100.0 and 299.999 invulnerable, 300.0 not |
| :13779 "coyote window 80 ms" | 79.999/80 eligible, 80.001/−0.001 not |
| :13786/:13789 "inputs inside the 150 ms buffer survive trim / queue trim drops inputs past the buffer" | stepTick trim law (CombatClock.java:101-105) |
| :13793/:13797 "hitstop engages / 120 ms hitstop burns off after 3 ticks without losing the queue" | hitstop freezes resolution, never the queue |

### 3b. The p2 combat resolver + player executors (`HeadlessTest.phase2CombatChecks`, :14490-14759)

| Check (HeadlessTest.java) | What it proves |
|---|---|
| :14514 "the dodge fires with the canon 400 ms window (i-frames open at 100 ms)" | dash executor arms `dodgeTicks()==8`, age 0, iframes 0 (WO2 §3 pin; the old front-loaded counter measured ~350 ms tail vs canon 300) |
| :14522 "the canon i-frame window opens at 100 ms (ms-exact)" | live `dodgeIframesActive()` at age 100 ms |
| :14529 "i-frames expire after the canon window (… 0 at 300 ms, ms-exact)" | live expiry at 300 ms |
| :14552-:14557 "coyote ACTIVE at grant / +50 ms / EXPIRED at +100 ms" | the W3 ms-exact 80 ms coyote (the old rounding granted 100 ms) |
| :14576 "a live PARRY negates the hit and grants +30 attacker poise" | Combat.resolveHit parry branch (Combat.java:241-245, `PARRY_ATTACKER_POISE=30` :42) |
| :14586 "active DODGE i-frames negate the hit (no poise)" | dodge branch (Combat.java:248-251) |
| :14594/:14602 "weakpoint_lamp_eye ×2.5 / weakpoint_crucible ×3.0" | weakpoint multipliers (Combat.java:30-32, :57-64) |
| :14611 "vine plate 0.80 DR + Gloomed 0.50 DR stack (10 → 4)" | plate DR law (Combat.java:34, :36, :256-262) |
| :14624 "MAUL 2.0× poise + Kinetic-on-Shocked 2.0× poise (60 → 240)" | poise riders (Combat.java:37-38) |
| :14643 "poise break staggers 2.5 s mob / 4.0 s boss" | STAGGER_MOB_TICKS 50 / STAGGER_BOSS_TICKS 80 (Combat.java:39-40, :80-82) |
| :14666 "status combos (Wet+Arc chains 4 m; Wet+Thermal steam-staggers)" | element/status grammar (Combat.java:264-269+) |
| :660/:675 (w2) "vanguard TP rig authors dodge clip events / player dodge events fire exactly once (sim: window, pres: whoosh+puff)" | the dodge clip event lane through AnimRuntime (SEAM-5): events `window@0.1`, `sfx@0.02`, `fx@0.06` |

### 3c. The R2/A4 feel battery (`EngineR2Checks.java`) — including the 30/60/144 render-FPS validation

| Check (EngineR2Checks.java) | What it proves |
|---|---|
| :372 "the roll i-frame window holds in MS at 30 fps" + :384 (dash) + same at **60** and **144** (:360 `int[] fpses = {30,60,144}`) | **the canon-pins-at-30/60/144 claim**: every sample phase those frame rates produce keeps roll [120,360) (:363-373) and dash [100,300) (:375-385) ms-exact — no sample-rate jitter (G-A4.1) |
| :389 "the roll executor carries the canon 500 ms (10 ticks)" | ROLL_DURATION_MS 500 / rollTicks 10 (CombatClock.java:26, :46-48) |
| :396-:405 roll invulnerable turns at 150 ms, holds through 350 ms, ENDS at 400 ms (window closed at 360) | live rollIframesActive() honors [120,360) |
| :417 "the roll REFUSES while a dash is live (mutual exclusion)"; :422 "dash refuses a second dash inside its window" | verb entry gates |
| :435-:444 air-dash consumes its one charge; landing refills (ruling R2-d) | charge grammar |
| :467/:482/:496/:508 cancel matrix — "the dash cancels an owned attack (dodge-cancel)", "the roll cancels (roll-cancel)", "the slide does NOT cancel (locomotion waits)", "stagger refuses dash, roll and slide" | the attacks.json `cancelInto` data is enforced through the FSM (G-A4.2) |
| :519-:524 "buffer consumption counter starts at zero / a buffered input that feeds an action bumps the counter" | CombatClock.consumedCount (G-A4.3, CombatClock.java:159-162) |
| :645 "the R2-d stamina costs are canon (dash 22 / roll 26 / air-dash 30 / lunge 18)" | Player.java:366-369, :307 |
| :655/:658/:662 "base regen is 18/s (0.9/tick) / a spend arms the 600 ms regen delay (12 ticks) / no regen inside the delay window" | Player.java:373, :147, :873-886 |
| :673 "lit Hydro-Traction regens 24/s (1.2/tick)" | Player.java:374, :881-883 |
| :690 "the slide drains 12/s (0.6/tick)" | Player.java:370, :1193-1195 |
| :701-:712 "the exhausted state is visible (exhausted()) / a zero-stamina dash is REFUSED / roll REFUSED (distinct lane tick)" | exhaustion lane: refusalSeq + VERB_* events (Player.java:396-412, :415-417) |

### 3d. OPERATION KING TIDE (`KingTideChecks.java`, R26) — the feel spec deltas

| Check (KingTideChecks.java) | What it proves (KingTide.java source) |
|---|---|
| :37 "authored table light/heavy/finisher = 40/85/105 ms" | HITSTOP_LIGHT/HEAVY/FINISHER_MS (KingTide.java:44-46) |
| :41 "weight factors fast .85 / standard 1.00 / heavy 1.15 / finisher 1.30" | WeaponWeight enum (KingTide.java:51-59) |
| :47 tier factor 1.10 only on low-end finishers (40×1.30×1.10=57.2; 105×1.30=136.5→clamp 130) | effectiveHitstopMs law (KingTide.java:66-71) |
| :53 "the 25..130 ms clamp binds both ends" | HITSTOP_MIN/MAX_MS (KingTide.java:47-48) |
| :57 live tier table → ticks converted ONCE (40 FAST→1t, 85 HEAVY→2t, 105 FINISHER→3t) | effectiveHitstopTicks via CombatClock.ticksOf (KingTide.java:74-76) |
| :63 sweep secondaries ceil(0.6×primary), floored 1, never extend the primary | SWEEP_SECONDARY_FACTOR 0.6 (KingTide.java:79-88) |
| :86 the live applyMeleeHit routes through the KingTide law (source scan of InputController.java) | wired contract (InputController.java:2055-2064) |
| :97 "particles + ambient FX tick on REAL time through the presentation hold (only POSE freezes)" | Main.java:2256 area |
| :105-:114 "trauma tier adds 0.18 / 0.34 / 0.55" + finisher hold = 105 ms authored | TRAUMA_* (KingTide.java:93-95) |
| :127/:136 accessibility — shake 0 keeps the hit readable; photosensitivity clamp kills roll+flash only | FeelSettings contracts |
| :145 five-clip dodge table pinned (durations 6/8/8/12/12 ticks, windows [0,4) [0,6) [0,6) [1,10) [2,9), distances 0.9/1.4/1.4/2.6/3.2 m, stamina 10/14/14/18/20) | DODGE_TABLE (KingTide.java:146-152) — the R1-brief spelling, recorded for honest diffing |
| :161 "the live engine canon is ms-absolute (dash [100,300), roll [120,360)) — a playback multiplier cannot stretch them" | playback-invariance law (§1.4) |
| :172 "the buffer is 3 ticks (150 ms) — the R1-brief TTL" | INPUT_BUFFER_TICKS 3 (KingTide.java:154) = CombatClock.bufferTicks() |
| :175 "weapon-weight cancel gates cleaver/pike/maul = rec+1/+3/+5 ticks with +0/+2/+4 stamina surcharge" | recoveryCancelOpenTicks / dodgeSurcharge (KingTide.java:205-219) |
| :184 family weights: cutter→FAST, pike(seam_pinner)→STANDARD, maul(anvil_clamp)→HEAVY | weightOfFamily (KingTide.java:180-192) |
| :193 "+6% poise damage per refinement rank (1.00/1.06/1.12/1.18, clamped +3)"; :201 live +10 stack = 1.12; :205 pools ladder 100/60/120/180/300 | poiseRefinementMultiplier / POISE_POOLS (KingTide.java:107-112) |
| :212 "parry data — active .04-.20 s, whiff recovery .30 s, riposte window .20-.50 s at 3.0×, just-guard .06 s" | PARRY_* / RIPOSTE_* / JUST_GUARD (KingTide.java:159-165) |
| :221 "the live window is 150 ms (CombatClock canon, inside the .04-.20 spec band) and boss posture multiplier is 1.5×" | parryTicks()==3; BOSS_PARRY_POSTURE_MULT 1.5 (KingTide.java:166) |
| :233 "the live stagger-riposte carries the 3.0× table value" | InputController riposte (`var56 ? 3.0 : 1.0`), Combat.java:41 |
| :270 "every mob attack telegraphs ≥ 250 ms (the danger-volume lead; 0 violations over 24 mob defs)" | **the P4 boss fairness floor audit over attacks.json** (KT-6, KingTideChecks.java:239-272) |
| :273 "the majority of mob attacks are reaction-dodgeable (telegraph ≥ 400 ms)" | 22/24 ≥ 400 ms ⇒ 2×majority holds (only husk_swipe 350 and weld_hound_bite 300 below) |

R15 canon boss/elite pins (R15Checks.java:626-643): bramble 1400/300, valkor 3200/160, ophir 4200/200, solis
5000/140, kiln warden 260/120, elites 600/90, 450/80, 380/70; bramble = 5×80 HP vine plates at 80% DR
(R15Checks.java:634), ophir 6×150 HP capacitors (:635), valkor 8 coolant pipes (:636), solis 12 mirror petals
(:637); phase-2 threshold 50% (:639). Brain checks (R15Checks.java:554-621): preferred range band (not rush-zerg)
:559, telegraph volume spawns in TELEGRAPH state :591, telegraph geometry == attack geometry parity :592, staggered
owner cancels its telegraph :595, seeded determinism :618, recovery punish window declared :620.

---

## 4. ENEMY ROSTER — HP / DAMAGE / DR / TELEGRAPH

HP is authored in two layers: the `Mob` constructor per kind (Mob.java:118-470) and the canon boss catalog
`worldgen/bosses.json`, which OVERRIDES at spawn (`MobManager.java:354` `maxHealth = data.health`, :384 for twin
relay; the log line at :406 names "data=bosses.json hp"). Field `damage` below = contact damage; DR = damage
reduction mechanics actually read at hit time.

| Enemy | HP | Contact dmg | Poise pool | DR (code-read) | Tier (band used) | Source |
|---|---|---|---|---|---|---|
| CINDER | 12 | 3 | 16 | — | trash | Mob.java:142-150 |
| STALKER | 16 | 3 | 26 | — | trash | Mob.java:153-161 |
| HUSK | 20 | 2 | 20 | — | trash | Mob.java:120-128 |
| RUSTED_SCUTTLER | 25 | 3 | 5 | — | trash | Mob.java:329-337 |
| FERAL_AUTOMATON | 26 | 3 | 22 | — | trash | Mob.java:208-216 |
| GLOOM_STALKER | 34 | 4 | 30 | Gloom-tagged (LightLaw.tag, Mob.java:473-475) | trash | Mob.java:186-194 |
| GLOOM_LURKER | 45 | 5 | 20 | Gloom-tagged | trash | Mob.java:241-249 |
| WELD_HOUND | 55 | 4 | 28 | — (pack) | trash | Mob.java:318-326 |
| MOSS_STALKER | 60 | 4 | 30 | — | trash | Mob.java:230-238 |
| SLAG_HOUND | 70 | 3 | 35 | — (pack, ranged ember spit) | trash | Mob.java:252-260 |
| PRISM_WRAITH | 70 | 5 | 20 | `phase_dr`: ×0.25 dmg in darkness (light ≤ 7) — StrataMob.java:98-108 | trash | Mob.java:362-370 |
| CONDUIT_EEL | 90 | 5 | 40 | — (swimmer, arc_discharge) | heavy | Mob.java:340-348 |
| PRESSURE_CRAB | 180 | 6 | 90 | `frontal_resist`: frontal hits ×0.4 — StrataMob.java:87-96 | heavy | Mob.java:351-359 |
| LOOM_KNIGHT | 320 | 7 | 140 | `parry_duelist` guard (StrataMob.java:80-85) | heavy | Mob.java:373-381 |
| KILN_WARDEN | 260 (boss=true) | 6/8 | 120 | weakpoint drum ×2.5 (Combat.java:31) | elite | Mob.java:263-271; bosses.json:340-347 |
| TWIN_RELAY_WARDEN | 380 (boss=true; tether mechanics imply a linked pair — see §5 caveat) | 6 | 70 | tether lunge faster while linked (attacks.json:1508 comment) | elite | Mob.java:450-458; bosses.json:386-393 |
| BATHYSPHERE_WARDEN | 450 (boss=true) | 9 | 80 | — | elite | Mob.java:439-447; bosses.json:369-376 |
| FURNACE_FOREMAN_K9 | 600 (boss=true) | 8 | 90 | — | elite | Mob.java:428-436; bosses.json:354-361 |
| BRAMBLE_SENTINEL (S1 anchor) | 1400 | 6 | 300 | 5 vine plates ×80 HP at 0.80 keep (plate DR, Combat.java:34/:256-257) shielding lamp-eye ×2.5 weakpoint | anchor | Mob.java:307-315; bosses.json:6-70 |
| VALKOR, IRON COLOSSUS (S2 anchor) | 3200 | 10 | 160 | 8 coolant pipes ×100 HP, drum weakpoint ×2.5 | anchor | Mob.java:274-282; bosses.json:72-158 |
| OPHIR, ABYSSAL LEVIATHAN (S3 anchor) | 4200 | 11 | 200 | 6 dorsal capacitors ×150 HP, each live one halves incoming ARC (InputController.java:1999-2002) | anchor | Mob.java:285-293; bosses.json:159-222 |
| SOLIS ZERO (S4 anchor) | 5000 | 8 | 140 | 12 mirror petals, shatter only via her own reflected beam (bosses.json:232+ mechanics; reflect-gated) | anchor | Mob.java:296-304; bosses.json:223+ |

Legacy world-boss kinds not in the bosses.json catalog: HUSK_KING 120/80 poise (Mob.java:164-172), VALKOR 240/120
(:175-183), IRON_COLOSSUS 200/100 (:197-205). Player: MAX_HEALTH 20 (Player.java:61), MAX_STAMINA 100 (:66),
MAX_POISE 100 (:67).

Per-kind AI (enemy_ai.json): HUSK detect 18 / leash 40 / preferred band [0.8, 1.45] / strafe 0.25 / feint 0 /
delayed 0% (extra 200-450 ms) / husk_swipe cd 900 ms (:26-51); STALKER 18/48/[1.2,2.2]/0.45/feint 0.15/delayed 0.35
(+150-400)/stalker_lunge cd 1600 (:52-77); WELD_HOUND 18/36/[0.8,1.4]/0.35/0/0.15 (+100-250)/bite cd 750 (:78-103);
SLAG_HOUND 18/36/[3.0,5.0] (holds range!)/0.5/0.10/0.25 (+200-500)/ember spit cd 2000, range gate 1.5-7.0
(:104-129). Only these 4 kinds have brain data (R15Checks.java:555-557 — everything else keeps legacy chase).
Determinism: every decision rolls the mob's own seeded Rng (enemy_ai.json comment :22-23; EnemyBrain.java:43-46).

---

## 5. TTK MATRIX — derived from attacks.json damage values (NO tuning)

Model (stated for honesty): damage/hit = weapons.json base × chain-step damageScale (InputController.java:1805),
committed full-cycle cadence (each step takes its authored startup+active+recovery — the frame data of §2a), combo
cycled in file order. Mk.I weapon, no crits (critRate 0.05-0.09, ×1.5-1.75), no combo-finisher bonus (×1.2 on every
3rd consecutive hit in a 1200 ms window — InputController.java:1893-1896, :1936), no stagger-riposte (×3.0), no
weakpoints, no mk/refine ladder (×1.0-1.9). All of those make live play FASTER; this table is the deterministic
floor. `hitCd` (Mob.java:735: 6 ticks non-boss = 300 ms, 3 ticks boss = 150 ms) never throttles these chains —
shortest step is 400 ms.

Worked arithmetic (crucible_vacuum_forge × HUSK, 20 HP): hits = 5.00 (light_1, 400 ms) → 10.25 (light_2 ×1.05,
cum 800 ms) → 16.25 (light_3 ×1.2, cum 1330 ms) → 21.25 ≥ 20 (light_1, cum 1730 ms) = **4 hits, 1.73 s**.
Family cycles: CUTTER 3 steps = 1330 ms per 3.25×base; PIKE 3 steps = 1550 ms per 3.30×base; MAUL 2 steps
= 1370 ms per 2.05×base; HEADs 1-step cycles 450/550/750 ms at 1.0×base.

Band verdicts (task bands: trash 3-12 s, heavy 15-30 s, elite 45-90 s, anchor 180-300 s):

**Light-chain matrix — 10 melee weapons × 22 targets = 220 pairs: 96 IN-BAND (43.6%), 99 LOW (too fast), 25 HIGH
(too slow).** Per tier: trash 61 IN / 47 LOW / 2 HIGH · heavy 12/13/5 · elite 12/27/1 · anchor 11/12/17.

Full matrix (seconds; LOW/HIGH = out-of-band):

| weapon (base dmg) | CIN 12 | STK 16 | HUSK 20 | RSC 25 | FER 26 | GLS 34 | GLL 45 | WH 55 | MS 60 | SH 70 | PW 70 | CE 90 | PC 180 | LK 320 | KW 260 | TRW 380 | BW 450 | FF 600 | BRAM 1400 | VALK 3200 | OPHIR 4200 | SOLIS 5000 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| crucible_vacuum_forge (5.0) | 1.33 L | 1.33 L | 1.73 L | 2.13 L | 2.13 L | 3.06 | 3.99 | 4.79 | 5.32 | 5.72 | 5.72 | 7.45 L | 15.03 | 26.60 | 21.28 L | 31.39 L | 37.24 L | 49.21 | 114.78 L | 262.01 | 343.94 H | 409.64 H |
| hydraulic_anvil_clamp (6.5) | 0.80 L | 1.33 L | 1.33 L | 1.73 L | 1.73 L | 2.13 L | 3.06 | 3.46 | 3.99 | 4.79 | 4.79 | 5.72 L | 11.44 L | 20.35 | 16.36 L | 23.94 L | 28.33 L | 38.04 L | 88.18 L | 201.63 | 264.67 | 315.21 H |
| heliostat_prism_loom (5.2) | 1.55 L | 1.55 L | 2.03 L | 2.51 L | 2.51 L | 3.10 | 4.65 | 5.13 | 5.61 | 6.68 | 6.68 | 8.23 L | 16.46 | 29.45 | 23.73 L | 34.58 L | 40.78 L | 54.25 | 126.51 L | 289.26 | 379.75 H | 452.01 H |
| harmonic_gyro_vane (4.6) | 1.55 L | 2.03 L | 2.51 L | 3.10 | 3.10 | 3.58 | 4.65 | 6.20 | 6.20 | 7.16 | 7.16 | 9.30 L | 18.60 | 33.03 H | 26.83 L | 39.23 L | 46.50 | 61.41 | 143.08 L | 327.05 H | 429.35 H | 510.91 H |
| ballast_winch_pendulum (5.5) | 2.05 L | 2.05 L | 2.74 L | 3.42 | 3.42 | 4.79 | 5.48 | 6.85 | 7.53 | 8.90 | 8.90 | 10.96 L | 21.92 | 39.04 H | 32.19 L | 46.58 | 54.80 | 73.29 | 170.56 L | 389.08 H | 511.01 H | 607.59 H |
| fold_axis_singularity (6.0) | 1.37 L | 2.05 L | 2.74 L | 3.42 | 3.42 | 4.11 | 5.48 | 6.16 | 6.85 | 8.22 | 8.22 | 10.27 L | 20.55 | 36.30 H | 29.45 L | 42.47 L | 50.69 | 67.13 | 156.18 L | 356.88 H | 467.85 H | 557.59 H |
| induction_arc_bola (3.6) | 2.74 L | 3.42 | 4.11 | 4.79 | 5.48 | 6.85 | 8.90 | 10.27 | 11.64 | 13.01 H | 13.01 H | 17.12 | 33.56 H | 59.59 H | 48.63 | 71.24 | 83.57 | 111.65 H | 260.30 | 594.58 H | 780.21 H | 928.86 H |
| cutter_blade head (9.5) | 0.90 L | 0.90 L | 1.35 L | 1.35 L | 1.35 L | 1.80 L | 2.25 L | 2.70 L | 3.15 | 3.60 | 3.60 | 4.50 L | 8.55 L | 15.30 | 12.60 L | 18.00 L | 21.60 L | 28.80 L | 66.60 L | 151.65 L | 199.35 | 237.15 |
| arc_pike head (10.5) | 1.10 L | 1.10 L | 1.10 L | 1.65 L | 1.65 L | 2.20 L | 2.75 L | 3.30 | 3.30 | 3.85 | 3.85 | 4.95 L | 9.90 L | 17.05 | 13.75 L | 20.35 L | 23.65 L | 31.90 L | 73.70 L | 167.75 L | 220.00 | 262.35 |
| breaker_maul head (14.0) | 0.75 L | 1.50 L | 1.50 L | 1.50 L | 1.50 L | 2.25 | 3.00 | 3.00 | 3.75 | 3.75 | 3.75 | 5.25 L | 9.75 L | 17.25 | 14.25 L | 21.00 L | 24.75 L | 32.25 L | 75.00 L | 171.75 L | 225.00 | 268.50 |

(L = below band floor, H = above band ceiling. Key: CIN CINDER, STK STALKER, HUSK, RSC rusted_scuttler,
FER feral_automaton, GLS gloom_stalker, GLL gloom_lurker, WH weld_hound, MS moss_stalker, SH slag_hound,
PW prism_wraith, CE conduit_eel, PC pressure_crab, LK loom_knight, KW kiln_warden, TRW twin_relay_warden,
BW bathysphere_warden, FF furnace_foreman, BRAM bramble, VALK, OPHIR, SOLIS.)

**Charged-spam comparison** (scale 2.0, charged cycle; floor of the charge-bonus range +0.15×min(4, chargeTicks−20)
per attacks.json comment :22-24): 230 pairs → 64 IN / 143 LOW / 13 HIGH — charged play is systematically FASTER
than light chains (e.g. breaker_maul charged: SOLIS 134.2 s vs 268.5 s light).

Findings distilled from the matrix (numbers only, per order — no rebalance suggestions):
- **Trash under-band is pervasive**: 47/132 trash pairs are < 3 s; the smallest is breaker_maul × CINDER at
  **0.75 s** (2 hits × 14 dmg; 12 HP dies to 1 hit + overkill). Even mid trash (HUSK 20 HP) dies in 1.10-1.50 s to
  every head weapon (one to two hits).
- **Elites are LOW for the head weapons**: kiln_warden 12.6-14.25 s, twin_relay 18-21 s, bathysphere 21.6-24.75 s,
  foreman 28.8-32.25 s — all below the 45-90 s elite band; only the weak mk1 family weapons (arc_bola, vane) land
  in-band there.
- **Anchors split by weapon class**: head weapons land Valkor LOW (151.65-172 s < 180) and Ophir/Solis IN;
  family weapons push Ophir HIGH in 6/7 cases (265-780 s; only hydraulic_anvil_clamp 264.67 s stays IN) and
  Solis HIGH in 7/7 (315-929 s); Valkor goes HIGH for the three slow families (vane/pendulum/fold, 327-357 s).
  Worst: induction_arc_bola × SOLIS **928.86 s** (3.1× the 300 s ceiling).
- **Bramble is LOW for 9/10 weapons** (67-260 s at body HP) even before adding the plate phase: 5 plates × 80 HP
  at 0.80 keep ⇒ 400 raw damage per plate ⇒ +2000 raw ⇒ e.g. cutter_blade ≈ +95 s (42.1 hits/plate × 0.45 s),
  arc_pike ≈ +105 s, breaker_maul ≈ +107 s, crucible ≈ +164 s — still under the 180 s floor for the heads.
- Solis body TTK is a LOWER BOUND: her 12 petals are reflect-gated (bosses.json mechanics), so raw DPS does not
  reach the body until the reflect loop resolves.
- Ranged trio (kinetic_rim_caster, seam_pinner, cavitation_implosion_bell) has **no family and no attacks.json
  windows** (attacks.json comment :26-28 — projectile primaries on the legacy fireRangedWeapon path) ⇒ their TTK
  is NOT derivable from attacks.json. Documented non-derivation, not a gap in this audit.
- Twin relay wardens ship as one 380 HP catalog entry (bosses.json:386-393); the linked-tether attack
  (attacks.json:1508 "faster while the tether is alive") implies a two-body encounter — IF the spawn is a pair,
  pair TTK is ~2× the listed value (inference from the tether mechanic, not measured in this audit).
- Combo-finisher stacking observation: the 3rd chain step's authored ×1.2 (attacks.json) AND the legacy combo
  counter ×1.2 (InputController.java:1936, window 1200 ms at :1895) both apply to a chained 3rd hit ⇒ effective
  ×1.44 on that hit. Measured stacking, reported as-is.

---

## 6. FAIRNESS FLOORS — telegraph audit of every damage-dealing enemy action

Battery floor (KT-6, KingTideChecks.java:270): every `mob:` attack in attacks.json telegraphs **≥ 250 ms**
(0 violations over 24 defs; :259-272 reads `telegraph.durationMs`, NOT `startupMs`); majority ≥ 400 ms
(:273-275, 19/24 hold). All 24 pass the battery floor. The task's stricter band audit (light ≥ 350 / heavy
600-900 / boss-big 800-1200) over the same authored values, tiered by enemy class:

**Sub-floor moves (12) — FINDINGS, numbers only:**
1. `weld_hound_bite` **300 ms < 350 ms light floor** (attacks.json:770; WELD_HOUND trash).
2. `foreman_poker_ram` **500 ms < 600 ms heavy floor** (attacks.json:1434; elite foreman).
3. `warden_linked_lunge` **550 ms < 600 ms heavy floor** (attacks.json:1508; twin relay elite).
4. `kiln_warden_shield_bash` **450 ms < 800 ms boss-big floor** (attacks.json:1321).
5. `kiln_warden_vent_burst` **500 ms < 800** (attacks.json:1358).
6. `kiln_warden_crucible_slam` **700 ms < 800** (attacks.json:881).
7. `bramble_vine_whip_lash` **550 ms < 800** (attacks.json:952).
8. `bramble_floodgate_slam` **700 ms < 800** (attacks.json:917).
9. `valkor_crucible_sweep` **600 ms < 800** (attacks.json:1026).
10. `ophir_jaw_snap` **600 ms < 800** (attacks.json:1100).
11. `solis_petal_shatter_ring` **700 ms < 800** (attacks.json:1248).
12. `solis_resonance_pulse` **600 ms < 800** (attacks.json:1286).

Over-band (generous, not sub-floor): `valkor_gantry_slam` **1500 ms > 1200 ms** boss-big ceiling
(attacks.json:844). Exactly at the light floor: `husk_swipe` 350 ms (attacks.json:692). Note the two unparryable
AOEs (bramble_root_burst 850, solis_petal_shatter_ring, ophir_capacitor_surge 900, kiln_warden_vent_burst,
foreman_mortar_lob, slag_hound_ember_spit) are dodge-only by data (`parryable:false`) — all are ring/aoe shapes,
consistent with the "dodge OUT" authoring comments. Delayed-attack randomizers can only STRETCH windups
(enemy_ai.json `delayedExtraMs` 100-500 ms), never shorten them; feints abort into reposition (no damage).

---

## 7. CONCURRENCY — the simultaneous-attacker cap

**FINDING: there is NO explicit simultaneous-attacker cap in the enemy AI code.** Searched
`attacker|concurrent|cap|token|engag|swarm|budget` across `bf/entity` + `bf/game`:
- `EnemyBrain.drive()` (EnemyBrain.java:339-600) is fully per-mob — no global gate, token, or count of mobs in
  TELEGRAPH/ATTACK. Every brainy mob that reaches POSITION with a legal, off-cooldown attack may telegraph in the
  same tick as any other.
- `DangerVolume.Manager` (DangerVolume.java:416-471) holds an UNBOUNDED live volume list; `spawn()` just appends
  (:424-427). No cap on simultaneous danger volumes.
- The only numeric caps are POPULATION caps (not concurrency): spawns.json:181 `"caps": {"basePerKind": 3,
  "wildlife": 5, "darkWeight": 2.0, "weldHoundPack": 2, "scuttler": 2}` (parsed at SpawnTables.java:157-159;
  enforced e.g. MobManager.java:1095, :1141, :1167). With basePerKind 3, up to 3 husks may legally telegraph
  simultaneously; weld_hound packs cap at 2 alive.
- Indirect shaping only: per-attack cooldowns (enemy_ai.json cooldownMs 750-2000, gated at EnemyBrain.java:610-611),
  preferred-range bands (R15Checks.java:559 "not rush-zerg"), stagger cancels (EnemyBrain.java:369-378), leash
  (:578-592), and the recovery punish window (:542-549).
So the assumed "cap = 2" is NOT in the code; the effective worst case is bounded by the population caps (3 per
kind, cross-kind additive) plus boss arenas being single-spawn. This is a measured absence, reported without
suggestion.

---

## 8. STAMINA ECONOMY (player)

Costs (all file:line in Player.java unless noted):

| Action | Cost | Source |
|---|---|---|
| Dash (Q tap) | **22.0** | DASH_STAMINA :366; spent :239 |
| Roll (Q hold) | **26.0** | ROLL_STAMINA :367; spent :432 |
| Air-dash | **30.0** (1 charge, refills on landing) | AIR_DASH_STAMINA :368, :375; :470-472, :1337 |
| Water lunge | **18.0** | WATER_LUNGE_STAMINA :307 / WATER_LUNGE_STAMINA_R2 :369; spent :331 |
| Light attack | weapon `staminaCost` (weapons.json; heads items.json: cutter_blade 10 / arc_pike 11 / breaker_maul 14) | PlayerActions.java:568-572, ItemRegistry weapon cost; spent via onMeleeSwing :577 |
| Charged attack | weapon `staminaCost` **× 2.0** | PlayerActions.java:573-575 ("charged = x2, the legacy heavyAttack cost") |
| Jump | 6.0 flat | :1081 (mag-boots), :1231 |
| Sprint | 0.3/tick = 6/s | :1022-1024 |
| Slide | 12.0/s (0.6/tick) | SLIDE_STAMINA_PER_S :370; :1193-1195 |
| Glide (hold jump falling) | 1.6/s (0.08/tick) | :1217-1223 |
| Climb (vines, jump-held) | 0.20/tick | :1161-1163 |
| Rail climb (jump-held) | 0.25/tick | :1177-1179 |
| Swim-up (jump held in water) | 0.15/tick | :1084-1088 |
| Melee swing (any hit path) | onMeleeSwing(cost) → staminaDelay = **35 ticks** | :353-356 |

Regen: base **18/s (0.9/tick)** after a **600 ms (12-tick) post-spend delay**; lit Hydro-Traction (vanguard_sluice
4pc) **24/s (1.2/tick)**; cap 100 (STAMINA_REGEN_PER_S_R2 :373, STAMINA_REGEN_LIT_PER_S_R2 :374,
STAMINA_DELAY_TICKS 12 :147, regen path :873-886). Delay arming per action: dash/roll/air-dash/lunge = 12 ticks
(:240, :433, :473, :332); melee swing = 35 ticks (:355); sprint = 25 (:1024); jump = 20 (:1082, :1232); slide
re-arms 12 (:1195); glide 6 (:1222); climb/rail 10 (:1163, :1179).

Exhausted rules: `exhausted()` = survival && stamina ≤ 0.01 (:415-417); below-cost verbs are REFUSED and bump the
monotonic `refusalSeq` + `lastRefusalVerb` + the `onVerbRefused` hook (:406-412, :231, :427-428, :464-467);
attack entry gate is "any positive stamina" (PlayerActions.java:510-516 — never fully locked out, but the cost
lands at start); sprintLock latches at ≤ 0.01 and releases at ≥ 20 (:888-894). Battery proof: EngineR2Checks.java
:645, :655-:691, :701-:712. Poise side: MAX_POISE 100, regen 0.8/tick when not staggered (:896-900), break →
2.5 s mob / 4.0 s boss stagger, bar refunds half (Combat.java:75-88). Dead constant: STAMINA_REGEN_PER_TICK 1.25
(:146) has no live consumer — the live path is the R2 18/s law (:879).

---

## 9. INPUT LATENCY BUDGET — from code constants

What the code actually does (cited):
1. **Poll**: GLFW events polled ONCE PER FRAME at Main.java:1793 (`glfwPollEvents`).
2. **Latch/press**: key edges timestamp and press the buffer at event time — `InputBuffer.press()` records
   `glfwGetTime()` (InputBuffer.java:20-22); combat verbs press on the raw key evaluator
   (InputController.java:324, :510, :872) and jump on the space edge (:1038).
3. **Consume**: `InputController.frameUpdate()` — called ONCE PER FRAME at Main.java:1832, immediately after the
   poll and BEFORE the same frame's tick batch (Main.java:1837) — consumes buffered presses and fires the
   verbs: dodge family :1110-1143 (`buffer.consume(DODGE)` after tryRoll/tryWaterLunge/tryAirDash/tryDodge), parry
   :1192-1193 (`buffer.consume(BLOCK)` → `parryTicks = CombatClock.parryTicks()`), attacks :1213-1252, jump
   buffer = `CombatClock.bufferTicks()` 3 ticks (Player.java:1034-1041) with a 4-tick jumpLatch hold
   (InputController.java:1052). Buffer TTL = **150 ms** (InputBuffer.java:8 `WINDOW_SEC = 0.15`, :24-26; = canon
   CombatClock.INPUT_BUFFER_MS; KingTide.INPUT_BUFFER_TICKS 3).
4. **Sim**: fixed 50 ms ticks from an accumulator, ≤ 3 ticks per frame (Main.java:1837 `while (var27 >= 0.05 &&
   var108 < 3)`); the tick batch of the same frame runs AFTER frameUpdate, so an accepted action's first sim tick
   lands within ≤ 50 ms of acceptance.
5. **Render interpolation**: tick alpha `var109 = var27 / 0.05` (Main.java:2254) interpolates player/mob pose
   (Main.java:2277-2279) — presentation trails the sim by ≤ 1 tick, drawn ≤ 1 frame later.

So the precise statement is: **presses are latched at GLFW event time and consumed at the next frame boundary,
immediately before that frame's tick batch** (a stricter statement than "consumed at tick start": acceptance is
frame-rate-locked, effects are tick-locked). Worst-case input→accepted-action from the constants:
- acceptance: up to one poll frame = **1000/fps ms** (33.3 ms @30, 16.7 @60, 6.9 @144) — the press just missed the
  poll;
- first sim effect (state consumed by the 20 TPS loop): + up to **50 ms** (TICK_MS, CombatClock.java:16) —
  worst case **83.3 ms @30 fps / 66.7 ms @60 fps / 56.9 ms @144 fps**;
- first VISIBLE response: + ≤ 1 render frame (vsync) on top.
The 150 ms buffer never ADDS latency — it rescues early presses during startup/recovery windows (proven:
HeadlessTest.java:13758, EngineR2Checks.java:519-524). Hitstop freezes only the presentation pose clock
(Main.java:1845-1863, PresentClock law — KingTideChecks.java:97), so the input path is never delayed by hitstop.

---

## 10. HONESTY NOTE — what only a human playtest can verify

Everything above is timing/data truth, not feel. Still requiring hands on the build:
- **Whether the numbers read as fun**: 400 ms dash with 200 ms of i-frames and a 150 ms parry are proven
  ms-exact, but the SUBJECTIVE snap of the dash (velocity 0.5 impulse, Player.java:253-254), the weight
  difference between FAST/STANDARD/HEAVY cancel gates (1/3/5 ticks), and whether 40/85/105 ms hitstop + trauma
  0.18/0.34/0.55 land as "crunch" need a human at 60+ fps with audio.
- **Readability of telegraphs**: durations are legal (≥ 250 ms everywhere), but decal contrast, shape legibility
  (RING vs CONE), and the unparryable-AOE "dodge OUT" teaching are visual/perception calls — headless shape math
  cannot judge them.
- **The 12 sub-floor moves** may still FEEL fair if the decal is huge/slow-moving (e.g. kiln_warder_shield_bash
  450 ms is a "check-bash" that opens the furnace door, attacks.json:1321 comment) — only play tells.
- **Crowd feel**: no concurrency cap exists (§7) — whether 3 same-kind telegraphs stacking reads as pressure or
  unfairness is a playtest question the battery cannot answer.
- **Stamina pacing**: 22/26 dash/roll against 18/s regen with a 600 ms delay is arithmetically ~1.2-1.4 s of
  regen per dash; whether that reads as "manageable resource" or "starved" depends on encounter density.
- **Audio/presentation sync** of the event lane (window@0.1, sfx@0.02, fx@0.06 fire exactly once — proven at
  HeadlessTest.java:675) — correctness is pinned, but the mix is human territory.
- The existing build-only instrumentation for a measured follow-up is already in place: `bf.debug.FeelProbe`
  (R23 W6, FeelProbe.java:10-48) records input→action-start→active-frame→hit-resolve→hitstop at 11 sites,
  ENABLED=false by default — a live session with it on would give the human-played latency percentiles this
  static audit bounds only in the worst case.

---

## 11. FINDINGS INDEX (numbers, never rebalance suggestions)

1. Canon pins all confirmed in code + battery (§1, §3): parry 150 / buffer 150 / coyote 80 / dodge 400 with
   i-frames [100,300) / roll 500 [120,360) — validated ms-exact at 30/60/144 render FPS (EngineR2Checks.java:360-385).
2. TTK matrix: 220 light-chain pairs → 96 in-band, 99 LOW, 25 HIGH (§5); charged-spam is faster still (64/143/13).
   Worst offenders: breaker_maul × CINDER 0.75 s; induction_arc_bola × SOLIS 928.86 s.
3. 12 sub-floor telegraphs (1 light, 2 heavy, 9 boss-class) + 1 over-band (valkor_gantry_slam 1500 ms) (§6).
4. NO simultaneous-attacker concurrency cap in code — population caps only (basePerKind 3) (§7).
5. Stale doc/comment drift: PlayerActions.java:35 says dodge costs "20 stamina" (live: 22, Player.java:366);
   Player.java:146 `STAMINA_REGEN_PER_TICK = 1.25F` is a dead constant (live regen is 18/s R2 law, :879).
6. Combo-finisher ×1.2 (legacy counter) stacks with the authored 3rd-step ×1.2 → ×1.44 on chained 3rd hits
   (§5 observation).
7. Ranged trio TTK not derivable from attacks.json (no family/windows by design) (§5).
8. progression.json contains unlock/prerequisite data only — no enemy HP; HP lives in Mob.java + bosses.json/
   spawns.json (§4). Bosses.json HP overrides the Mob constructor at spawn (MobManager.java:354, :384).
9. Enemy hit acceptance throttle: `hitCd` 300 ms non-boss / 150 ms boss between accepted hits (Mob.java:735) —
   never binds the shipped chains (min step 400 ms) but caps multi-hit DPS designs.
10. Input worst case 50 ms + one frame (§9): 66.7 ms @60 fps to first sim effect; buffer 150 ms only rescues.
