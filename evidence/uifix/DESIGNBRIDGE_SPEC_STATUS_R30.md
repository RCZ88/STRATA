# STRATA R30 — DESIGNBRIDGE / COMBAT / VFX / ANIMATION / WEAPONS / REGIONS
## Spec-vs-implementation status audit (continuation of the failed designbridge-audit session)

The interrupted session's mission: *"report and give a showing of the state in
which how close we are to fully implementing the animations, visual effects and
everything that is already planned and signed for the designbridge feature, and
the resources for the weapons and the regions."* This report completes that
mission against the current worktree (`blockforge`, HEAD 03d5a93 + R30 dirty
tree, battery 2449/0, GLGate 52/0 baseline re-proven this session) and the
in-workspace spec corpus:

- **STRATA-CFB-001** — Combat, Feel & DesignBridge Master Specification
  (damage pipeline, 5-verb action state machine, camera/feel, animation layer
  stack, VFX event→effect table, perspective/weapon sockets, DesignBridge
  weapon export schema, boss encounters, W0–W7 swarm plan, acceptance matrix)
- **Weapons bundle handoff** — `strata_vanguard_weapons_banks.zip` engine
  integration contract (12 tier ladders, VFX/SFX banks, boxmodel-over-GLB law)
- **Master Content Bible v7/v8** — 16 machines, NPCs, 10 base mobs + 3 elites
  + 4 anchor bosses, block-ID budget 193–208

Every claim below is **IMPLEMENTED** (file:line in the current tree), counts
are from the live resources, and **GAP** marks a spec item not yet in the
tree. Nothing is padded: what is missing is listed as missing.

---

## 1. THE FOUR-GATE FRAME (AUTHORED → IMPORTED → SHIPPED → VISIBLE)

The forensic-audit frame asks which features survive all four gates. Current
state:

| Gate | State | Evidence |
|---|---|---|
| AUTHORED (studio side) | **DONE for the shipped set** | 283 boxmodel JSONs in `resources/boxmodels/` + `_manifest.txt` (loaded DesignBridge.java:576); textures + materials manifests |
| IMPORTED (engine loads) | **DONE, proven** | HeadlessTest 2449/0 includes the designbridge/rig batteries (r28 w8: 108/108 mach_* sidecar slots resolve real atlas layers; every rig ships one looping idle clip) |
| SHIPPED (in the zip you run) | **DONE** — R14B release audit fixed the dead-download problem; the current release lineage (R27/R28/R29 chunks + zips in `download/`) is git-tracked | `download/STRATA_R29_UI_PERSISTENCE_RESULT.zip`, chunked full-project zips with SHA256SUMS + joiners |
| VISIBLE/PLAYABLE (on GPU) | **PROVEN for UI/atmosphere** (GLGate rmlui battery 52/52 with captures at 3 resolutions; stage3a per-stratum vantages) — combat-clip VISIBLE proof on a real GPU remains a hardware-GPU task (software GL captures exist; see §6) |

---

## 2. ANIMATION SYSTEM — vs spec §7 (layer stack, timing, hit-stop)

**IMPLEMENTED (engine):**
- Two-lane clocks exactly as the "action clock is authoritative" law demands:
  GAMEPLAY lane on the 20 TPS sim (`AnimRuntime.java:131-132`), COSMETIC lane
  on the presentation clock that **freezes during hit-stop**
  (`AnimRuntime.java:162,185-186`; `PresentClock.java:18-42`).
- Hit-stop scales the presentation lane, not the sim (spec §7.4 shape):
  constants 40/85/105 ms clamped 25–130 (`bf/combat/KingTide.java:44-48`),
  applied via `CameraFeedback.hitStopMs` (`CameraFeedback.java:40-80`).
- Upper-body overlay over locomotion base with bone-prefix masks and
  cross-fades — the spec's L1/L2 separation (`AnimRuntime.java:264-268`).
- Clip `camera` events forward to `fx.addTrauma` (`AnimRuntime.java:786`) —
  the read-only-subscriber law.

**Resource state (measured this session from the resources):**
- **283 boxmodel JSONs; 153 models carry `animations`; 394 clips total
  (194 looping); 4,138 keys; 308 distinct bone names; max 42 bones/model;
  483 clip events.**
- **9 ClipEvent types** — hit, window, telegraph, fx, sfx, camera, footstep,
  projectile, message (`DesignBridge.java:2617-2619`) — covers the spec's
  event grammar (hit/window/fx/sfx/camera) and extends it.
- Example authored boss clip set (bramble_sentinel): idle, walk,
  sluice_slam, vine_break, telegraph_floodgate_slam, vine_whip_lash,
  root_burst, stagger, death — windup/active/recovery readable from names,
  matching the §7.2 timing contract pattern.

**GAPS vs spec §7:**
- The spec's exact L0 blend-space / L4 additive-impulse layering is only
  partially expressed (PoseBlender has base+overlay; a distinct decaying
  impulse layer is not a named concept in AnimRuntime).
- No per-bone key-count limit enforcement (only `Clip.keyCount()`,
  DesignBridge.java:2546); HeadlessTest's r28 w8 enforces ≤8 keys/bone on the
  machine rigs as a test-side law.
- The spec's ms-exact cancel windows (70% of total etc.) live in
  `attacks.json` per-attack `startup/active/recovery` ms — proven for the 46
  defined attacks — but no dedicated frame-by-frame i-frame probe battery
  exists for the dodge sub-window (spec acceptance row "i-frames").

## 3. VFX — vs spec §8 (event→effect table, telegraph contract)

**IMPLEMENTED (engine + content):**
- Feel stack: `CombatFx.java` trauma/noise/shake/kick/land channels +
  damage-angle vignette, stun/blind/gloom/recoil/sway (:26-122), all wired to
  `CameraFeedback` (17 named camera moments — lightHit/heavyHit/finisher/
  parry/poiseBreak/dash/airDash/waterLunge/roll/slide/jump/land/hurt/
  hurtFrom/attackSwing/death + addTrauma, CameraFeedback.java:51-80).
- Particle emitters, pooled, cap 2048 (`Particles.java:13`): burst (:72),
  directional impact chips with bounce (:102), dust (:132), splash (:153),
  spawnNature (:253).
- **Telegraph system: YES** — per-attack telegraphShape/dims/ms
  (AttackDefs.java:139-203) with an AOE parity law (:522-536), runtime decal
  volume `DangerVolume.java` (:53-125), spawned at MobManager.java:1566
  (mob attacks) and :1605 (boss telegraphs). 24/46 attacks telegraphed.
- Event→effect wiring proven at call sites: melee connect →
  burst+crit sizing + chips along impact normal
  (InputController.java:2187, :2199), camera moments on connect
  (InputController.java:2144-2148), player-hurt vignette
  (MobManager.java:698-776), parry beat (MobManager.java:1649),
  swing/poise/jump/dash/roll/slide hooks (Main.java:1377-1403, :2161).
- Per-model FX banks: **25 models declare banks, 81 named fx recipes**
  (step_dust, shock_arc, kiln_shockwave, relay_discharge, ...) — matches the
  spec's fx-bank-per-model intent.

**GAPS vs spec §8:**
- The spec's exact per-event table (LUT colour/lifetime/count per event) is
  not encoded as one auditable table; the values live across the emitters and
  fx banks. Effect inventory is close but not 1:1 with §8.2's 14 rows
  (e.g. no dedicated "hexagonal shield glyph" parry VFX or chromatic riposte
  streak recipe named in the banks).
- Telegraph amber-flip in the final parryWindowMs (§8.3 clause 2) and the
  violet+dashed unparryable shape language are the two most specific
  readability clauses not yet evidenced in captures.

## 4. WEAPONS — resources vs spec §2.2 + the bundle handoff

**IMPLEMENTED (data-driven, all four families the canon needs):**
- `attacks.json` (`strata.attacks.v1`): **46 attacks = 22 family
  (CUTTER 6 / PIKE 6 / MAUL 4 / per-head 2+2+2) + 24 mob**; 8 hitbox shapes;
  canon event grammar + 6 statuses validated (AttackDefs.java:499-536).
  Family timing example: cutter_light_1 = 100/120/180 ms, SPHERE r=1.7,
  LUNGE 0.6 m — the ms-exact contract style of spec §7.2.
- `weapons.json` (`strata.weapons.v1`): 10 weapon families, 3 released for
  1.0 (kinetic_rim_caster 4.5 dmg / 3.2 m, seam_pinner 4.0/3.4,
  hydraulic_anvil_clamp 6.5/2.9, fold_axis_singularity 6.0/3.4) + 7 gated
  `release:"1.0"`.
- 3D resources **shipped in-tree**: **49 `wpn_*` boxmodels + 20 `wpn_*`
  textures**, mk-tier ladders (e.g. `wpn_anvil_clamp_mk4b_forgefoot_copy.json`,
  `wpn_rim_caster_mk4a_claw.json`, `wpn_prism_loom_mk3_petals.json`),
  `weapon_bridge_manifest.json` (10 families / 27 mk models / 3 ladderImports /
  3 headImports), weapon icons rendered 3D from mk1 boxmodels
  (ItemIcons.java:20-45) — no separate icon atlas needed.
- The bundle handoff's `.boxmodel.json`-over-`.glb` loader law is what the
  engine implements (DesignBridge loads boxmodels + materials manifests).

**GAPS vs the bundle/spec:**
- `cavitation_implosion_bell` ships **0 boxmodels** (manifest WB-05 flag).
- No per-attack `events` arrays in attacks.json (schedules live on the clips
  only) — the dual-source redundancy the spec warns about is avoided, but
  per-attack event overrides are absent.
- Spec §2.2's raw base-damage table (cutter 22 / pike 27 / maul 40) is
  expressed as damageScale on attacks + weapon bases, not as that exact table;
  the TTK fun bands (trash 3–12, heavy 15–30, elite 45–90, anchor 180–300)
  have no solver battery in-tree.

## 5. REGIONS / STRATA — the stratum world

**IMPLEMENTED:**
- 5 strata authored: S1 Overgrown Shelf, S2 Ashen Foundry Basin, S3 Abyssal
  Trench, S4 Fractured Spire, S5 Rift Strata (`worldgen/strata_layout.json`,
  StrataLayout.java:31-60); water-region ids carry the snake_case forms
  (`data/water_regions.json:35`).
- **14 tactical sectors** (S1×5, S2×4, S3×2, S4×2, S5×1) with per-sector
  powered/reclaimed/bossDefeated/waterLevel state in the ledger
  (RegionSectorState.java:56-152).
- Fog palettes per stratum (BIOME_FOG_PALETTE, Renderer.java:330-352) — the
  same palettes the GLGate stage3a battery reads back LIVE off the GPU and
  checks against the authored values (52/52 baseline includes all five
  vantages: S1 ripple, S2/S3/S4 fog, trench dive).

**GAPS:** strata_layout.json carries no fog keys (palette lives in Renderer
constants — single source, but not data-driven); S5 is stock-look (post-1.0).

## 6. BOSSES / ENCOUNTERS — vs spec §11

**IMPLEMENTED:** all four anchor encounters exist as classes with the canon
identity: BrambleSentinel (1400/300; 3-attack machine: floodgate slam CIRCLE
3.4 m/800 ms, vine whip CONE 4.6/600, root burst RING 6.0/900 unparryable;
tether-shield counterplay), ValkorIronColossus (3200; 2-state FSM + 8 coolant
weakpoints + phase 2 @50%), OphirAbyssalLeviathan (4200; jaw snap + capacitor
surge + 6 dorsal capacitors), SolisZeroBrokenRelay (5000; 2 states + 12 mirror
petals) + KilnWarden + 3 elites = **8 encounters**
(BossPhases.java:51-54), attack tables data-driven from attacks.json
(`mob:` ids), cumulative per-phase pools (BossPhases.java:105-137), arena
controller `BossArenaController.java`.

**GAPS:** bosses.json has no explicit `phases` arrays (a default 2-phase
model is synthesized); poise constants flagged as S8-directive conflict
(BossPhases.java:18-20) — deliberate, documented, unresolved.

## 7. DIFFICULTY — vs spec §3 (56 variables)

**The one large spec gap:** the spec's 56-variable difficulty table with five
presets is NOT in the tree. Implemented instead: 3 presets
(CALM/STANDARD/HARSH, GameState.java:45-46) consumed as hostile damage
multipliers 0.7/1.0/1.4 (World.java:59-66) + ~15 canon combat constants
(Combat.java:30-54) + the 8-step damage resolver (:231-319). Persistence
contract is simpler than spec §3.5 (an int + /difficulty command).

## 8. WHERE THIS LEAVES THE FEATURE SET (honest close-the-gap list)

| Spec area | Coverage | Missing to "fully implemented" |
|---|---|---|
| Damage/8-stage resolver | High | golden-value fixture battery (acceptance row) |
| 5-verb action machine + clips | High | frame-by-frame i-frame/dodge probe |
| Camera/feel (17 moments) | Complete | — |
| Hit-stop (two-lane clocks) | Complete | — |
| Animation content (394 clips) | High | L4 impulse layer as a named concept; per-bone key lint |
| VFX (telegraphs, banks, particles) | High | §8.2 exact table encoding; amber-flip + violet-dashed decal evidence |
| Weapons (10 families, 49 models) | High | cavitation bell models; per-attack event overrides; TTK solver |
| Bosses (4 anchors + 4 more) | Complete (data) | explicit phase arrays in bosses.json |
| Regions/strata (5 + 14 sectors) | High | data-driven fog; S5 look |
| Difficulty (56 vars/5 presets) | **Low** | the table itself |
| Icon bake (248 assets, 1 page) | Alternate form | icons are 3D-rendered per-model, not a baked 1-page atlas |

**Bottom line:** the animation/VFX/weapon/boss/region feature set the specs
signed is largely AUTHORED, IMPORTED and SHIPPED, with battery-backed proof at
the import gate (2449/0) and visual proof at the UI/atmosphere level (GLGate
52/52 + captures). The largest signed-but-unbuilt item is the 56-variable
difficulty system; the largest unproven-at-4th-gate item is combat VFX
readability on a hardware GPU. None of the R30 UI/persistence work regressed
any of this: the HeadlessTest battery stayed 2449/0 and the kit-overflow
renderer fix (ENG-T1 KIT OPTION A) is in-tree and PASS
(statics baked per chunk, dropped=0 — probe output archived this session).
