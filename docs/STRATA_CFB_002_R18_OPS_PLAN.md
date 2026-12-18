# STRATA-CFB-002 — ROUND 18 OPERATIONS PLAN
## "Make It Play. Make It Sound. Make It Fun."

**Date:** 2026-12-17 · **Author:** Game-side AI (STRATA combat engineering) · **Status:** EXECUTING
**Companion rounds:** R15 (combat FSM/brain/anim runtime), R16, R17 (armor/camera UI), this file is the R18 master plan.
**Standing rules inherited:** STRATA UI INTEGRATION HANDOFF (discovery-first, UiKit-only, zero data loss, UI never owns game state, SettingsRegistry end-to-end, `git status` before every wave). DesignBridge authoring tools are **never modified** — engine-side code only consumes/validates/bakes their exports, and engine-authored rigs ride the exact same `designbridge.boxmodel.v1` format + validator (operator-authorized).

---

## 0. WHY THIS ROUND EXISTS (operator direction, condensed)

The operator's verdict on the prior round: *too fast, no proper planning, no actual gameplay integration, bosses don't attack with proper SFX, third-person/feel/motion-graphics missing, Ctrl+Space still fires the Fedora input-method switcher, no new strata bosses/mobs designed, no S3 water traversal concept, and the fun of combat was not engineered.* R18 exists to close exactly that, inside the **real game** (`blockforge/`), with tests proving every claim.

---

## 1. HONEST BASELINE AUDIT (verified by reading the live tree, 2026-12-17)

### 1.1 What already works (do not rebuild)
| System | File(s) | State |
| --- | --- | --- |
| Canon hit resolver (parry→dodge→weakpoint→plate→element→poise→stagger→combos) | `bf/entity/Combat.java` | Live, battery-covered |
| Player action FSM (LIGHT/CHARGED/FOLLOWUP, chains, cancel gates, lunges, backstep) | `bf/entity/PlayerActions.java` | Live since R15 |
| EnemyBrain (POSITION/TELEGRAPH/ATTACK/RECOVERY, feints, delays, strafing, A*-steer, leash) | `bf/entity/EnemyBrain.java` | Live but **only 4 base mobs have brain data** |
| DangerVolume telegraph decal = damage shape parity law | `bf/entity/DangerVolume.java`, `MobManager.stepDangerVolumes` | Live |
| Dual-lane animation events (gameplay vs cosmetic, exactly-once, hitstop-safe) | `bf/gfx/AnimRuntime.java` + `PresentClock` | Live |
| Combat trauma shake (yaw/pitch only), hitstop ticks | `bf/game/CombatFx.java`, `Renderer` 1413–1445 | **Minimal 2-channel** — R18 W4 upgrades |
| Third-person toggle F5, raycast-clamped fixed 3.2 m boom, PaperDoll body+armor | `Renderer` 1430, `PaperDollRenderer` | Live but **primitive** — no shoulder offset, no smoothing, no combat zoom, no TP combat clips |
| Procedural SFX synth (44 cues) + OpenAL backend + acoustics occlusion + underwater muffle | `bf/audio/Synth.java`, `OpenAlBackend.java`, `Acoustics.java` | Live; **boss cues missing** |
| 265 boxmodel rigs (armor sets, weapons, mobs, 4 anchor bosses + elites), DesignBridge v1 parser | `resources/boxmodels/*`, `bf/gfx/DesignBridge.java` | Live |
| Settings registry: staged pending → apply with rollback + error report, searchable rows | `bf/gfx/SettingsRegistry.java` | Live — R18 W7 audits every row |
| Keybind system with schema migrations | `bf/game/Keybinds.java` | Live |

### 1.2 The verified gaps R18 must close
1. **Ctrl+Space on Fedora/Linux:** `WinIme.java` detaches the IME **on Windows only** (imm32). No Linux equivalent exists → Ctrl+Space (sprint) + Space (jump) held together — and any Ctrl+Space game bind — also fires the GNOME/IBus input-source switcher on Fedora. **Fix: W1.**
2. **Bosses attack without proper SFX/animation:**
   - `attacks.json` has **22** defs, of which only **2** are boss attacks (`valkor_gantry_slam`, `kiln_warden_crucible_slam`). Bramble/Ophir/Solis-Zero have **zero** data-driven attacks; bespoke `attackT/attackCd` loops in `OphirAbyssalLeviathan`/`SolisZeroBrokenRelay` fire **no sound and no attack clip**.
   - `enemy_ai.json` covers only HUSK/STALKER/WELD_HOUND/SLAG_HOUND — no boss or elite has brain data.
   - Rig clip sets are locomotion-only: `bramble_sentinel.json` has `idle/walk/sluice_slam/vine_break`; Ophir/Solis rigs lack telegraph/active/recovery attack clip triples. 18 of 265 rigs carry any sfx/camera events; **74 sfx event names exist but many are unregistered cues** (e.g. `roar`, `rebar_charge`, `basalt_armor_shift`, `mortar_charge` …) → they fall back to `Synth.blip()` = random beeps. That is literally "bosses don't attack with proper SFX."
3. **Feel/motion graphics:** `CombatFx` shakes yaw/pitch with stacked sines; no roll channel, no FOV kick, no landing spring, no distance attenuation, no accessibility clamp, no `FeelSettings`. Hit-stop exists but is flat.
4. **Third-person system:** fixed boom, no shoulder offset, no smoothing, no combat mode; player rig `char_lineman.json` has `attack/attack_2/hurt` clips only — **no roll/backstep/guard/parry clips**, so TP dodges are invisible.
5. **S3 water world:** no swim controller (no O₂, no buoyancy control, no dash-stroke, no current interaction beyond legacy fluid drag), no traversal design.
6. **Content per stratum:** canon roster units missing from the live game (floodlight_spotter, rusted_scuttler, conduit_eel, loom_knight, lantern_ray…); zero **new** bosses/mobs beyond the canon list — operator wants a few more of each per stratum.
7. **Testing:** no SFX parity test (unregistered cue names ship silently), no boss clip-pacing contract test, no swim/O₂ tests, no TP camera math test.

---

## 2. THE FUN DOCTRINE (what "FUCKING FUN AS HELL" means in engineering terms)

Every W2–W5 change is judged against these seven laws, each with a test:

| # | Law | Engineering expression |
| --- | --- | --- |
| F1 | **Every threat is legible** | Every enemy attack emits a telegraph decal AND a distinct audio windup ≥350 ms before active frames; the amber flip instant == `CombatClock.parryTicks()` on every difficulty. Test: clip pacing + DangerVolume parity. |
| F2 | **Every dodge is earned** | 400 ms dodge, i-frames 100–300 ms exactly (CombatClock), cancel gates from data (`cancelAfterMs`), buffered inputs 150 ms — never a whole-tick rounding. Test: CombatClock invariants. |
| F3 | **Every parry is a moment** | Parry → clang + spark burst + attacker +30 poise + camera kick 0.25 + hit-stop 4 ticks; poise break → 3.0× riposte window with `stagger_break` audio. Test: resolver + wiring counters. |
| F4 | **Impact must be felt** | Trauma² amplitude, 21 Hz deterministic noise, FOV kick `exp(−dt·9)`, roll `exp(−dt·7)`, landing spring k=190 d=19, hit-stop 0/2/4/5 by damage class, distance-attenuated boss impulses. Test: CombatFx channel math. |
| F5 | **Aggression is always rewarded** | Every heavy enemy attack opens a 750–1500 ms recovery punish window; stagger windows vulnerable ×3. Test: attack def contract. |
| F6 | **The arena is a weapon** | Bosses interact with light/current/mirrors (existing arena systems stay authorities); new bosses add one legible environmental counterplay each. Test: design dossier + wiring. |
| F7 | **Motion reads at 20 TPS but feels at 144 fps** | Sim stays 20 TPS; every feel channel integrates on presentation dt; hit-stop scales presentation only. Test: PresentClock invariants already live. |

---

## 3. WORK ORDERS

### W1 — Fedora Ctrl+Space guard (`bf/util/LinuxIme.java`)
- On Linux: snapshot `org.gnome.desktop.wm.keybindings switch-input-source[-backward]` and `org.freedesktop.ibus.general.hotkey triggers`; strip `<Control>space`/`Control+space` entries; persist originals to `.strata/ime-guard-restore.json`; restore on shutdown hook + explicit quit. Idempotent, never-throws, honest logging.
- X11 fallback: `XGrabKeyboard` via `GLFWNativeX11` while the game holds an grabbed, focused window (ungrab on focus loss) — covers plain-X11 ibus where gsettings is absent.
- Launcher `play-linux-mac.sh` gains an early guard call so the fix also works for JRE-only players before Java boots (belt and suspenders; the in-game guard stays authoritative for restore).
- CONTROLS screen row: status + one-click FIX (`ACTION` row in SettingsRegistry → runs guard → toasts result).
- Tests: fake `gsettings` stub on PATH — snapshot/strip/restore/idempotency/no-throw matrix.

### W2 — Combat & boss SFX bank
- ~18 new `Synth` cues: 4 boss roars (vegetal groan / forge bell / sub-aquatic grind / glass shriek), `telegraph_hum`, `boss_slam_crack`, `arc_discharge`, `steam_vent`, `lumen_flash`, `guard_block`, `dodge_roll`, `stagger_break`, `riposte_crit`, `chain_zap`, `mirror_ping`, `tide_pull`, `o2_warn`, `drown_gasp`. All procedural, zero new assets, all cache-keyed.
- Register every cue + alias in `Main` boot table; add a **SFX parity test**: every `sfx` event name in every boxmodel animation must resolve through the Synth registry (no silent `blip()` fallback ships again).

### W3 — Boss attack movesets & wiring
- `attacks.json`: full move sets — Bramble (floodgate shield slam, vine whip lash, root burst, aerial jet slam), Valkor (+crucible sweep, ingot hurl, coolant burst on top of gantry slam), Ophir (tail sweep, capacitor arc beam, undertow drag, leaping bite), Solis-Zero (mirror beam sweep, petal shatter ring, resonance pulse, eclipse dash), Kiln Warden (+furnace-door slam exists), elites (foreman: mortar/ram; warden: chain-anchor sweep/grab; twins: linked lunge).
- `enemy_ai.json`: brain defs for kiln_warden + 3 elites + the 4 new W6 bosses (bespoke anchor-boss machines stay authorities; they gain SFX + clip wiring, not new brains).
- Boss rigs: author telegraph/active/recovery clip triples with `sfx` + `camera` events for bramble/valkor/ophir/solis rigs (crusher_juggernaut template); wire bespoke `attackState` → clip + roar-at-telegraph + slam-at-land through `MobManager`'s boss paths.
- Tests: attack def contract (telegraph ≥350 ms or flagged unblockable, recovery punish 750–1500 ms, reach sane), boss clip pacing (active event − telegraph start ≥350 ms), amber flip == parry window.

### W4 — Feel pass: channels, accessibility, third-person
- `CombatFx` → full channel stack: trauma decay 1.55/s, 21 Hz xorshift noise (deterministic), yaw/pitch/roll, FOV kick `exp(−dt·9)`, land spring (k=190, d=19, clamp −0.32..+0.12), `addTraumaAt(x,y,z,s)` distance attenuation (1.0 → 0.15 at 32 m).
- `FeelSettings` (7 knobs: shakeScale, flashClamp, bobScale, fovKickScale, hitstopScale, rollScale, cameraNoiseHz) — persisted through SettingsRegistry rows in the CAMERA screen; photosensitivity clamp caps flash+roll only (never the translational shake), per accessibility contract.
- Hit-stop tiers by damage class: light 0, heavy 2, riposte 4, boss-slam-received 5 — presentation only (`PresentClock` law).
- Third-person: right-shoulder offset (setting 0–0.6 m), smoothed boom lerp (12/s), combat zoom (boom 3.2→2.4 m while attacking/locked), shake applied in TP. Settings rows: `tpDistance`, `tpShoulder`, `tpCombatZoom`.
- `char_lineman.json`: add `roll`, `backstep`, `guard`, `parry` clips; wire selection from `PlayerActions.state()` in the TP render path; dodge dust burst + parry spark burst particles.
- Tests: channel math (decay/clamp/determinism/attenuation), TP boom clamp against a fake raycast, settings rows exist + apply.

### W5 — S3 water traversal (design + implementation)
- Design doc `STRATA_S3_SWIM_TRAVERSAL_DESIGN.md`: depth banding (Sunlit 0–8 m / Twilight 8–24 m / Abyss 24 m+), O₂ economy (100 pool, 1.0/s submerged, ×0.5 bathysphere 2-piece/full, refill at surface/air pockets/bubble vents, drowning ramp), buoyancy (auto-level idle, jump=rise, sneak=descend, sprint=burst), dash-stroke dodge (300 ms, i-frames 100–300, costs 12 stamina), current navigation (HydroField push, Hydro-Traction −40% drag, tether-stake anchors), light-pocket survival (lantern_ray escort, pylons, kelp lamps strip gloom), hazards (conduit_eel arc chains, pressure_crab seabed, undertow cells), waypoint aids (buoy chains, biolume breadcrumbs).
- Implementation: `Player` O₂ + buoyancy + dash-stroke; `ArmorSetTable` env-mitigation hooks (existing schema fields consumed); HUD O₂ bar + warning; bubble VFX + gasp SFX; depth muffle (existing Acoustics underwater path).
- Tests: O₂ drain matrix (base/2-piece/full), buoyancy convergence, dash i-frame parity with land dodge, current drag multiplier.

### W6 — New bosses + mobs per stratum (DesignBridge authoring, engine-side)
- **4 new bosses:** S1 `gratewyrm` (Gratewyrm, the Silt Constrictor — sluice-gate serpent, cable-bind + jaw-snap, weakpoint: grate manifold core), S2 `cindermaul` (Cindermaul, the Quench-Bell Ringer — bronze bell golem, quench shockwaves, weakpoint: clapper), S3 `tidecutter` (Tidecutter, Current-Engine Prime — drowned pump turbine, vortex cells + arc rings, weakpoint: 3 turbine shafts), S4 `cathexis` (Cathexis, the Halo Warden — broken counter-rotating halo, sweeping lumen arcs, weakpoint: 2 gimbal locks).
- **4 new mobs:** S1 `floodlight_spotter` (target-painter, battery weakpoint, strips its buff when pack dies), S2 `rusted_scuttler` (cable-shearer, chews grid wires → light drop), S3 `conduit_eel` (6-segment arc swimmer, parry-reflect), S4 `loom_knight` (3-hit parryable rapier duelist).
- Authoring pipeline (deterministic, reviewable): `scripts/r18/gen_rigs.py` parameter tables → `designbridge.boxmodel.v1` JSON (12-LUT only, rig-hygiene laws: boot gap ≥2 vox, zero floating gaps, neck ≥2 vox, weapon-in-hand) → `scripts/r18/validate_rigs.py` (schema + LAW 1–4 lint) → wire into `bosses.json` (subparts/weakpoints/drops), `enemy_ai.json`, `attacks.json`, `SpawnTables`.
- **Syntax report** ships for every authored rig (standing operator rule): `R18_BOSS_DOSSIERS_AND_SYNTAX_REPORT.md`.

### W7 — UI apply audit
- Walk every `prod/*.json` row × `SettingsRegistry` handler: confirm stage→apply→persist→live; fix any row that stages without applying or applies without persisting; add the new CAMERA/FEEL/CONTROLS rows from W1/W4/W5 through the same pipeline (no Java-side pixel/UI law violations).
- Tests: registry-level apply round-trip for every new row; ACTION rows have handlers.

### W8 — Battery + honest report
- New `bf/debug/R18Checks.java` (~20 checks) + full `HeadlessTest` run; every failure either fixed or honestly reported in `ROUND18_IMPLEMENTATION_REPORT.md`. No fabricated greens.

### W9 — Changelog, README, register
- Repo-root `CHANGELOG.md`: operator request **verbatim**, changes, dates (standing format).
- `README.md` (repo + module): updated controls (F5 TP, swim keys, Ctrl+Space fix), new content list, test status.
- `STRATA_MASTER_ENGINEERING_REGISTER.*`: R18 rows appended, statuses honest.

---

## 4. WAVE ORDER & COMMIT DISCIPLINE

W0 (this doc) → W1 → W2 → W3 → W4 → W5 → W6 → W7 → W8 → W9. `git status` before every wave; one commit per wave with a truthful message. No wave may leave the battery red. DesignBridge Studio tools untouched at all times.

## 5. RISK REGISTER
| Risk | Mitigation |
| --- | --- |
| Bespoke boss machines regress when SFX/clips are wired | Wire-on only (no state logic edits); battery + boss GLGate captures |
| gsettings absent (KDE/X11-only ibus) | X11 keyboard-grab fallback + honest UI notice; never throw |
| New rigs break rig-hygiene laws | Generator + validator + HeadlessTest gate before merge |
| Feel settings regress "screenshake" v5.9.1 fix | Bob interpolation path untouched; channels are additive; math test pins decay/clamp |
| Swim changes drown survival balance | O₂ matrix test + drain rates from SPEC-01 canon (2.0 → 1.0/s with set) |
