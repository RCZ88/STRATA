# STRATA Design Bible v5.2 — Canon & Agent Contract

> **THIS DOCUMENT IS THE SINGLE SOURCE OF TRUTH.**
> It supersedes the STRATA Design Bible v5.1, `DESIGN.md`, and every earlier spec
> note wherever they conflict. Source record: *STRATA — Design Arbitration &
> Story/Combat Bible Lock (v5.2 Decisions)* (Nov 29 2026 arbitration panel).
> Any future agent pass that cites v5.1 for a ruling that v5.2 reverses is
> **wrong by definition** — check here first, always.
>
> Status: **LOCKED for Stage C and all 1.0 coding passes.**
> Scope of this lock: design canon, scope law, mechanical laws, ledger schema.
> This document changes ONLY through a new arbitration doc that names itself as
> its successor. Numbers marked `start` are tuning starting points, not canon —
> they live in `src/main/resources/worldgen/night_debt.json` and may be tuned in
> playtest without touching this file. Every other ruling here is canon.

---

## 0. Authority & Precedence

1. `docs/STRATA_V5_2_CONTRACT.md` (this file) — canon for all rulings.
2. `src/main/resources/worldgen/night_debt.json` — the data-driven Night Debt
   calibration numbers (the ONLY tunables this contract blesses).
3. The v5.2 arbitration record (uploaded PDF) — background rationale, not
   gameplay law. When its prose and this contract disagree, this contract wins.
4. `DESIGN.md` (Terraflux-era doc) and every phase/handoff note — history.
5. Stage A/B/C shipped behavior — engine truth where this contract does not
   explicitly overrule it (Section 4 lists the overrules).

---

## 1. Core Design Law & Narrative Spine — "The Shelving"

### 1.1 Design Law (add to the bible, never remove)

> **Fire lets you see. Current keeps you safe. Every watt you draw is borrowed
> from the dark.**

Every Stage-C system must be readable through this sentence. Light that costs
nothing is a bug in the design; power that costs nothing is a bug in the world.

### 1.2 Premise (§1.1 — The Shelving)

The Rift created thermodynamic debt — the Gloom. The **Sustainment Conclave**
answered with a deliberate emergency shutdown to stop the margin call: workers
ordered out mid-shift, safeguards left running to keep the megastructure OFF.
Spillways choked, furnaces banked, the trench flooded as a seal, half the
mirrors turned down. The **Ascension Directorate** fought the order, and the
**Split Mirror Hall is that civil war frozen in place**. The Gloom arrived
anyway, because the debt was already owed.

**The player is restarting a machine its makers turned off on purpose.**
Every ruin asks "why did they leave?". Every boss is a safeguard still obeying
its last human order. The drained trench is a broken seal. Nothing about this
changes; everything built after this line deepens it.

### 1.3 Bosses as Safeguards — no-text ending beats

Killing a machine still obeying its last human order carries weight a health
bar never will. No dialogue delivers these beats; the world does.

| Boss | Act | Safeguard role | Ending beat (no text) | Arena verb |
| --- | --- | --- | --- | --- |
| **Bramble Sentinel** | I (teacher boss) | Spillway warden keeping the dam choked | On death the spillway opens and the river runs | 4 pre-wireable floodlight sockets fed from the dam; powered light burns off vine armor; the choice is which side to light first |
| **Valkor** | II | Foreman running a banked furnace shift | On death the furnaces go cold — the first silence in the basin | Keep v5.1 arena: coolant pipes + steam stun + slag crane |
| **Ophir** | III | Trench seal-keeper | On death releases the Abyssal Lens it was ordered never to surrender | Build answer: 2+ seabed floodlights; in-fight: 2-stage Reservoir drain beaches it and exposes the dorsal capacitors, Ophir smashes the valve to re-flood; Mag-Boots make the submerged phase fightable. **Fallback: ship the v5.1 arena unchanged if the Reservoir slips** |
| **Solis-Zero** | IV (final 1.0 boss) | The artificial sun, split down the middle | Goes dark last — 1.0's final image | Mirrors during Eclipse Blackout; the ONLY boss that targets the player's arena pylons |

### 1.4 Story delivery budget & the argument relay (§1.3)

**No cutscene system, ever. Sol-Remnant is a voice inside the Spire only —
never a hub body.** Budget for 1.0:

- **3 hub specialists** (Kaelen, UNIT-07, Okafor) × **8 barks, each ≤ 12
  words**, fired by ledger keys = **24 lines total.**
- **12 optional black-box logs, ≤ 15 s**, played at powered Relay Consoles.
- Environment first, barks second, logs third. Nothing else.

**The argument relay (the ideological fight, staged across the acts):**

| Voice | Role | Acts |
| --- | --- | --- |
| Kaelen | The constant: "light it all up" | I–IV |
| UNIT-07 | Feels it — memory of the Shelving | I–II |
| Okafor | Proves it — the equation; **names the RESIDUAL waveform** | III |
| Sol-Remnant | Confesses it — the civil war | IV |
| **The player** | Decides it — Rekindle vs Harvest at the Rift Anchor | end of IV |

### 1.5 Hub as stage & the skyline promise

- **Empty bunks before each rescue** — an empty chair you filled is felt; a shop
  menu unlocking is not. Kaelen pins blueprints and adds lamps; UNIT-07 stacks
  recovered worker ID badges and turns away from the Spire window.
- **Specialist routines shift on milestones** (`hub.<npc>.routine`, §3.7).
- **The hub beacon flickers when the frontier is under pressure** (Gloom Tide
  warning / Night Debt tier crossing).
- **The Spire visibly reacts once per milestone** (`spire.stage`): night mirror
  flash from minute 1 → ring of lamps after the dam → counterweight drop after
  Valkor → low hum after the drain.
- **Last-shift tableau**: 6–10 hand-placed static props on the drained trench
  floor at Y=28 (bulkhead welded from inside, evacuation tram frozen mid-rail,
  lunch tray, clock stopped at the Shelving hour, locker with a name,
  floodlights aimed at a breached door). The game's emotional peak, read in
  three seconds, screenshotted forever.

---

## 2. 1.0 Scope Lock

### 2.1 The campaign spine — 4 Acts, 12 milestones

Pattern: **Traverse → Engineer → Boss → Transform**, with a **hub beat after
every boss that changes something you can see**. Act I teaches with two
engineering beats first. 1.0 ends **immediately after Solis-Zero** with the
**Rekindle vs Harvest choice at the Rift Anchor**, permanently setting the
Night Debt philosophy multiplier (§3.2).

| # | Act | Milestone | Beat | Reward verb (first use ≤ 5 min) |
| --- | --- | --- | --- | --- |
| M1 | I | **Light the Substation** (relay + floodlight) | Engineer | Relay + floodlight: light the shrine |
| M2 | I | **Three Dam Turbines** — 3 distinct verbs: **Current** (auto-link a relay chain + first power-budget choice), **Light** (dark bay held with Tether Stakes against gloom_lurker), **Load** (shore the collapsed intake gantry under strain preview, Scuttler nest inside); any order, each lights one dam bay | Engineer | Dam completes → midspan gantry extends → **ride your own catenary span across the 40 m canyon** |
| M3 | I | **Bramble Sentinel** | Boss | UNIT-07 joins the hub; Spire lights its first ring of lamps |
| M4 | II | Cross the catenary span into the Foundry Ring | Traverse | The Era-2 traversal verb delivered as a first-use moment |
| M5 | II | **Restart Excavator-09** — route Aqueduct water to quench the Frozen Slag-Lock, power the bucket-wheel (biggest draw yet); its swing opens the route to Valkor; the routed water fills Valkor's coolant pipes | Engineer | Prep becomes the boss's build answer |
| M6 | II | **Valkor** | Boss | Grants **Mag-Boots** (seabed locomotion + ladder-physics climbing on `mag_rail_plate` ONLY) + **High Voltage**; hub beat: counterweight drop |
| M7 | III | Descend the flooded Valve-Station (Mag-Boots seabed) | Traverse | Walk the flooded station before the drain |
| M8 | III | **Power the Valve-Station Pump — staged drawdown `62 → 50 → 39 → 28`**; the pump's draw forces a choice (cut floodlights or defenses); optional overcharge drains faster at the cost of a frontier brownout; each stage reveals something, the last reveals the tableau | Engineer | The signature moment is play, not a progress bar; no stage runs > 30 s without a decision |
| M9 | III | **Ophir** | Boss | **Abyssal Lens unlocks optical relays for ALL of Act IV**; hub beat: low hum |
| M10 | IV | **Split Mirror Hall** — calm 4–5 element optical puzzle, one power-gated rotator; the beam visibly travels to the Crown Tether Drum | Traverse | A thinking pause; pressure is saved for Solis-Zero |
| M11 | IV | **Solis-Zero** | Boss | The only boss that targets the player's arena pylons |
| M12 | IV | **Rift Anchor — the Rekindle vs Harvest choice** | Transform | The ending choice is the 1.0 terminus; it permanently sets the Night Debt philosophy multiplier |

`clearance.tier` stays an **internal ledger key, never reward text**. Players
remember what they can now DO, not a tier number. Every unlock gets a first-use
moment within 5 minutes.

### 2.2 Hard Defer to post-1.0 ("Overclock" update) — NEVER in 1.0

Rift Strata (Act V region) • Rift Stabilization Network • world mutators •
Rift Sovereign procedural boss • co-op/netcode/raids • blueprint save/copy UI •
Phase-2 MNA solver • Vulkan • DLSS/FSR.

### 2.3 Hard Reject — do NOT build (any agent proposing these fails review)

- **Companion drone AI for UNIT-07.** UNIT-07's function lives in the hub and
  the visor.
- **Wall/ceiling gravity-reorientation for Mag-Boots.** `mag_rail_plate`
  ladder-physics climbing is the whole vertical answer.
- **Survival meter menus** (equipment battery, hazard resistance, exposure,
  expedition supplies). The one resource is Rig Charge, and even that waits
  (§3.6).
- **Cutting Orbital Loot Pods.** Keep 10–12 finite pods along the crash debris
  trail (which doubles as early navigation toward the Substation); each holds
  one guaranteed tool component + one personal log from the lost crew. No
  random sky drops.
- **`Gloom Stalker`** — duplicates `Gloom Lurker` (§4.3 conflict C-2).
- **`Seraphic Interceptor`** (flight AI).
- Eight camp families; 4-socket weapons; 21-combatant roster; repairing an
  orbital landing platform; full playtest programme beyond the Appendix-B gates.

### 2.4 Roster, camp & weapon caps

- **~10 base enemies + elites** (mini-bosses become elite variants, e.g.
  Furnace-Foreman K9 = elite `kiln_warden`). Every enemy gets a **Fight Answer
  AND a non-mandatory Build Answer** (the build answer is an advantage, never a
  requirement).
- **~12 camps across Strata 1–4**, built from **3 archetypes**: Power camp
  (transformer + turret sabotage), Gloom nest (light puzzle), Hazard camp
  (steam / flood / collapse) — each on a power chokepoint. Reclaiming converts
  it to an outpost (Relay Outpost → grid junction, Scrap-Burrow → salvage
  depot, Slag-Picket → bridgehead lift, Smelter Garrison → foundry).
- **Weapons: 2 sockets + Boss Relic slot, Mk.I–III** (no 4-socket, no Mk.IV).

---

## 3. Locked Mechanical Laws — Stage-C Engine Truths

### 3.1 The Light Law (§2.4)

| Emitter class | Voxel light | Rule |
| --- | --- | --- |
| **Unpowered player light** (torch, flare, hand lantern) | **≤ 7** | Visibility only — does **NOT** stop `gloom_lurker` spawns |
| **Grid-fed lamps** (floodlight, arc brazier, wired sconces) | **12–15** | Light value **gated by `ElectricalSystem`** (grid state, brownouts dim them) |
| **Second threshold: powered light ≥ 12** (or Field Tether Stake aura) | — | **Strips armor from and burns Gloom-tagged enemies.** Placing a floodlight mid-fight is an attack, not a toggle |
| **Structure-authored emitters (block IDs 153–163)** | as shipped | **Unchanged.** |

### 3.2 Night Debt (§1.2, §5.3) — "the Conservation of Night, felt"

- **Formula:** `nightDebtScore = (totalDeliveredWattage / referenceWattage) × philosophyMultiplier`
- `totalDeliveredWattage` = the watts the grid actually serves to loads (the
  I²R-adjusted delivered sum `ElectricalSystem` already computes; aggregate
  `min(totalSupply, totalDemand)` when both > 0).
- **Philosophy multiplier:** `1.0` pre-ending • `0.6` Rekindle • `1.5` Harvest
  (`start` values; set permanently by M12).
- **`referenceWattage` calibration (data-driven, in `worldgen/night_debt.json`):**
  `Substation baseline + 1 repaired Dam Turbine nominal draw + 4 active floodlights`.
  With the shipped repo numbers (§4.2):
  `60 W (substation baseline: capacitor_bank 40 + oscilloscope console 20 + relay 0)
   + 720 W (1 repaired dam turbine's nominal energized load, nominalHead = 16 × 45 W/head, `start`)
   + 360 W (4 × 90 W floodlights)`
  = **`referenceWattage = 1140 W` (`start`)**.
  - Lighting the Substation alone: `60 / 1140 = 0.05` → **Tier 0** ✓
  - First turbine + frontier lights: `(60 + 720 + 360) / 1140 = 1.0` → **crosses Tier 1** ✓
  - `nominalHead` is the single knob to calibrate against the built Great Sluice
    Dam during the vertical slice (dam turbines are `waterwheel_generator`
    source cells; `watts = head(1..32) × 45`).
- **Tiers 0–4** (score thresholds): `<1.0` / `1.0` / `2.0` / `3.5` / `5.5`,
  stored as `night.debt.tier` (int) in the ledger.
- **What a tier does:** frontier spawn weight scales `×1.5` per tier
  (`start`). Crossing a NEW tier schedules **one frontier Gloom Tide** after a
  loud **60 s warning** — hub beacon flicker, low hum, Spire pulse. Secured
  sectors are immune except at their borders. **No block is ever destroyed.**
- **The temptation:** Tides drop `gloom_tendril` residue (shipped as the
  `gloom_vein_stone` material family) for top-tier crafting — drawing more is
  rewarded, which is exactly the Loom-Keepers' mistake, offered to the player.
- **The reveal:** from **minute 1**, `oscilloscope_field_console` displays an
  **unlabelled `RESIDUAL` waveform** tracking live Night Debt. In Act III
  **Okafor names it** — it was never noise. The twist was on the screen the
  player has been staring at the whole game.

### 3.3 Two Territory Tiers (§4.1)

| Tier | Definition | Rules |
| --- | --- | --- |
| **frontier** | Held by Tether Stakes / field lines | Night Debt pressure applies. If power is lost, lights flicker for a **90 s warning**, then lurkers may return |
| **secured** | Reclaimed sector with its substation restored | **Never decays.** Only its border feels Gloom Tides, and only when the player chose to cross a debt tier. Gains outpost function, ambient hum, specialist presence |

`sector.<id>.tier` is the authority key (§3.7); the existing
`sector.<id>.reclaimed` / `.powered` keys remain the persistence substrate the
tier derives from.

### 3.4 Grid UX & frontier threats (§5.3)

- **Relays auto-link** within line of sight + radius (**start 24 m**, tune in
  playtest). Catenary spans are the explicit long-range option and are
  **rideable**. The player chooses topology, never individual cable segments.
- **Visor Mode 1 gains `trace fault`**: the first dead link pulses red.
- **Rusted Scuttler** = copper thief: strips frontier cable and **trips the
  existing zero-damage auto-breaker** (never destroys base blocks). Grid attacks
  hit only the frontier — never a secured base. **Only Solis-Zero targets the
  player's infrastructure**, as its signature.
- **Field Tether Stake gains a 45 s unwired capacitor mode** (emergency
  quick-snap pylon) and acts as **nearest powered respawn point** (keeping boss
  runback < 30 s alongside the Corpse Beacon).

### 3.5 Reservoir Architecture (§5.2) — the drawdown is authored, never simulated

Large drawdowns use a deterministic **`Reservoir` object**: AABB footprint,
authored stage heights **`62 → 50 → 39 → 28`**, cellular-automaton
`FluidSystem` **disabled inside its footprint**, layers removed by **budgeted
scripted chunk edits per tick**, stage persisted as `reservoir.<id>.stage` in
the ledger. The CA keeps handling local water. **Never drain a canyon with the
CA fluid sim.** The same object powers Ophir's 2-stage arena drain (§1.3).

### 3.6 Rig Charge ruling

**Deferred until after the Act I vertical-slice playtest. Do NOT add it in
Stage C.** (If it enters later: one resource powering the lantern beyond the
grid, underwater breathing, and the visor; recharges inside powered light;
cut it if playtests call it a chore.)

### 3.7 Authoritative Ledger Keys (§6.6)

Spawning, gloom, build rights, ambience MUST derive from the ledger — **no
duplicate state caches.** Existing reserved prefixes stay:
`clearance.tier` (internal only), `poi.cleared.*`, `poi.loot.*`,
`boss.defeated.*`, `recipe.unlocked.*`, `blueprint.unlocked.*`,
`sector.<ID>.{powered,reclaimed,waterLevel,bossDefeated}`.

**Required NEW keys (Stage C):**

| Key | Type | Semantics |
| --- | --- | --- |
| `night.debt.tier` | int 0–4 | Current Night Debt tier |
| `night.philosophy` | str `pre` \| `rekindle` \| `harvest` | Philosophy multiplier source |
| `reservoir.<id>.stage` | int 0–3 | Drawdown stage index into authored heights |
| `sector.<id>.tier` | str `frontier` \| `secured` | Territory tier authority |
| `sector.<id>.event.<name>` | bool | Partial sector progress (e.g. a tide, a stage flip) |
| `spire.stage` | int 0–12 | One Spire skyline change per milestone |
| `hub.<npc>.routine` | str | Specialist hub routine state (shifts on milestones) |

---

## 4. Current Engine Reality (pre-Stage-C audit, 2026-11-29)

Baseline: Stage A/B/C shipped; **HeadlessTest 563/563, GL boot gate green.**
The full audit lives in
`docs/STRATA_PRE_STAGE_C_READINESS_REPORT.md`. Summary of the systems this
contract builds on:

| System | Path | State vs. this contract |
| --- | --- | --- |
| Electrical grid | `src/main/java/bf/world/ElectricalSystem.java` + `src/main/resources/machines.json` | `wattsPerHead=45`, `lossPerHop=0.03`, `maxHops=24`; public `totalSupply/totalDemand` + per-machine delivered watts. **Night Debt hook-ready** |
| Fluid CA | `src/main/java/bf/world/FluidSystem.java` | 1024 cells/tick, water every 5 ticks. **Stays out of Reservoir footprints** (§3.5) |
| World-state ledger | `src/main/java/bf/world/save/WorldStateLedger.java` | SQLite, typed KV, pub/sub listener bus. **Authority substrate — extend, never cache** |
| Lighting BFS | `src/main/java/bf/world/World.java` (`relightQ`, `processRelights`, `relightChannel`) + `Chunk.blockLight/skyLight` + `Blocks.light/opacity` | Emission values from `blocks.json`. Needs the Light Law split (below) |
| Oscilloscope console | `blocks.json` id 166 (20 W essential load) + `Renderer.java` (~line 2090) screen-glow/brownout-flicker + `Main.java` GridListener bus | **No `RESIDUAL` waveform yet — Stage C adds it** |
| Drawdown | `src/main/java/bf/world/SectorDrawdownSystem.java` | Animated drain to a single target via budgeted `setBlock`. **Becomes the Reservoir's animator; add staged heights + CA suppression + `reservoir.*` keys** |
| Mob spawn gate | `src/main/java/bf/entity/MobManager.java` — `hostileSpawnGate` BiPredicate + `gloom_lurker` light ≤ 7 rule | **Hook point for frontier/secured + Night Debt weighting** |

### 4.1 Light values as shipped (audit)

| Block | ID | Light | Verdict |
| --- | --- | --- | --- |
| torch | 103 | **11** | **CONFLICT — must drop to ≤ 7** (§3.1) |
| lantern | 36 | **14** | **CONFLICT — unpowered player light, must drop to ≤ 7** |
| floodlight_tower | 131 | 15, 90 W always-draw | In-band 12–15; Stage C adds grid gating |
| arc_brazier | 132 | 13, 60 W always-draw | In-band; grid gating |
| IDs 153–163 structure emitters | 153–163 | 15/15/15/14/14/10/7/7/4/0/0 | **Unchanged by decree** |

### 4.2 Nominal wattage table (audit — the reference calibration inputs)

Sources: `hydro_turbine`, `waterwheel_gen`, `waterwheel_generator` —
`watts = head(1..32) × 45`. Consumers: `ore_crusher` 240, `thermal_smelter`
480, `blast_furnace` 420, `conveyor_belt` 150, `dynamo_core` 180,
`camp_sentry_turret` 120, `capacitor_bank` 40, `floodlight_tower` 90,
`arc_brazier` 60, `oscilloscope_field_console` 20. Zero-draw conduits:
`relay_pylon`, `field_tether_stake`, `catenary_power_pylon`,
`camp_transformer_box`. Essential load set (survive breaker trips):
`floodlight_tower`, `arc_brazier`, `oscilloscope_field_console`. Breaker: 40
sustained brownout ticks → trip, **zero destroyed blocks**.

### 4.3 Conflicts & gaps to resolve in Stage-C coding passes

- **C-1 Light Law**: torch (11) and lantern (14) exceed the unpowered ≤ 7 cap;
  grid-fed lamp values must become grid-gated. (blocks.json + electrical
  coupling; tests updated to match.)
- **C-2 `GloomStalker`**: a live entity (`bf/entity/GloomStalker.java`,
  spawned by `MobManager`, tested in HeadlessTest) — **Hard Reject §2.3**.
  Remove from the spawn roster in the next combat pass (the registry already
  maps the "Gloom Stalker" bible name to `GloomLurker`).
- **C-3 Campaign spine**: `worldgen/campaign_milestones.json` carries exactly
  **8 milestones** — must expand to the **12-milestone spine** (§2.1). The
  state machine itself is data-driven (no enum to change); tests assert the
  8-milestone flow and must follow.
- **C-4 Night Debt / territory / Spire / hub keys**: none of the §3.7 keys
  exist yet (expected — they ARE the Stage-C work).
- **C-5 Relay auto-link**: current topology is 6-neighbor adjacency only; no
  24 m LOS auto-link, no `trace fault` pulse. Stage C.
- **C-6 Tether capacitor mode**: `field_tether_stake` exists (conduit) but has
  no 45 s capacitor mode and no respawn role. Stage C.
- **C-7 Bramble Sentinel asset**: `bramble_sentinel.boxmodel.json` **not
  shipped** (registry: backlog, placeholder `kiln_warden`). The Act I teacher
  boss needs its model + light-arena (4 pre-wireable sockets). Also known
  missing: `mag_rail_plate` texture, last-shift prop set, Spire stage
  variants, Rusted Scuttler boxmodel.
- **No conflicts found** on: `clearance.tier` (already internal-only, no UI
  strings — keep it that way), Seraphic Interceptor (absent), Rig Charge
  (correctly absent), zero-damage breaker (already true).

---

## 5. Frozen Invariants — every agent, every pass

1. **Binding 0 (80 B) / Binding 1 (784 B) UBO layouts are frozen.** No layout
   or size changes.
2. **`Blocks.COUNT ≤ 255`** (currently 170). **Append-only**: never renumber,
   never reuse an ID; new blocks get the next free ID.
3. **Binding 2 = EnvironmentFrameUBO** (gloom/fog environment channel).
4. `HeadlessTest` stays green (currently 563) and `GLBootTest`'s boot gate
   stays green after every pass.
5. Save/load mid-Tide and mid-drain must restore exact state; no player falls
   through removed water layers.
6. The ledger is authoritative — spawning, gloom, build rights, ambience
   derive from it; duplicate state caches are rejected in review.
7. PBR contracts (bounded-energy, AgX luminance bands) are not touched by
   gameplay passes.
8. Any number marked `start` lives in `worldgen/night_debt.json` (or a sibling
   config) — tuning it does not require editing this contract.

---

## 6. v5.1 → v5.2 Patch Table (Appendix A canon patch list)

| v5.1 section | Change |
| --- | --- |
| §1.1 Premise | Add **The Shelving**: the Conclave's deliberate shutdown, safeguards left running, the Gloom arriving anyway |
| §1.2 Twist | Delivered mechanically through **Night Debt**; seed the unlabelled `RESIDUAL` waveform on the console from minute 1; Okafor names it in Act III |
| §1.3 Cast | UNIT-07 carries the memory of the Shelving. Sol-Remnant is voice-only. Dialogue budget: 24 barks + 12 logs |
| §1.4 Era 5 | Rekindle vs Harvest becomes the 1.0 ending at the Rift Anchor; it sets the Night Debt multiplier permanently |
| §2.4 Lighting | Add the **Light Law** (§3.1): unpowered ≤ 7; grid-fed 12–15 gated by `ElectricalSystem`; the ≥ 12 burn threshold. Structure emitters 153–163 unchanged |
| §3.1 Regions | Cap the hostile roster; Rift Strata moves post-1.0; Bramble Sentinel becomes the Act I boss |
| §3.2 Boss arenas | Add the Bramble Sentinel light arena; add the Ophir 2-stage reservoir variant with the v5.1 version as fallback |
| §3.3 Campaign matrix | Replace with the 12-milestone spine; Mag-Boots granted by Valkor; Abyssal Lens unlocks optical relays for all of Act IV |
| §3.4 Prefabs | Three camp archetypes; reclaimed-camp conversions; `orbital_loot_pod` placed along the crash debris trail, known category each |
| §4.1 Synergy | Tether capacitor mode; respawn at powered stakes; Frontier/Secured tiers; second light threshold |
| §4.3 Crafting | Every unlock gets a first-use moment; `clearance.tier` internal only |
| §5.2 Fluids | The `Reservoir` object owns large drawdowns; the CA is disabled inside its footprint |
| §5.3 Electrical | Relay auto-link radius + LOS; `trace fault` in Visor mode 1; Scuttler cable stripping trips the breaker; Night Debt reads total draw |
| §6.6 Ledger | New keys: `night.debt.tier`, `night.philosophy`, `reservoir.<id>.stage`, `sector.<id>.tier`, `sector.<id>.event.<name>`, `spire.stage`, `hub.<npc>.routine` |
| §7.2 Assets | Add: Bramble Sentinel boxmodel, Rusted Scuttler boxmodel, `mag_rail_plate` texture, last-shift prop set (6–10 static boxmodels), Spire stage variants |

Stage A/B/C shipped work is otherwise unaffected and stands as written.

---

## 7. Stage-C Scope (Appendix C — the Act I slice systems + the Reservoir prototype)

1. **Light Law**: lamp light gated by grid power; unpowered emitters capped at
   7; the ≥ 12 burn check on Gloom-tagged mobs.
2. **Night Debt**: tiers from total draw, frontier spawn weighting, Gloom Tide
   scheduler with warnings, the `RESIDUAL` console channel.
3. **Territory**: `sector.<id>.tier` with Frontier and Secured rules derived
   from the ledger.
4. **Grid UX**: relay auto-link, `trace fault`, Scuttler cable stripping
   through the existing auto-breaker.
5. **Tether Stake**: capacitor mode and stake respawn.
6. **Narrative hooks**: ledger-to-bark trigger table, hub routine states,
   Spire stage swap.
7. **Bramble Sentinel**: arena with 4 pre-wireable floodlight sockets and
   burnable vine armor.
8. **Reservoir prototype** in an isolated test world, with HeadlessTest
   coverage of stage persistence.

Nothing from Acts II–IV content beyond what Stage C already shipped.

---

## 8. Vertical Slice Acceptance Gates (Appendix B — pass/fail, not vibes)

Run with ≥ 5 people who have never seen STRATA. Observe; do not explain the
route.

- 80% connect their first relay within 3 minutes.
- The Substation is lit and the Gloom visibly recedes by minute 5.
- No more than 8 minutes between visible world changes in Act I.
- No mandatory wait longer than 30 s without a decision.
- After each turbine, the player can say what it changed.
- After 20 minutes, 70% can explain one power-budget choice they made.
- Median Bramble Sentinel runback < 30 s; in 90% of deaths the player can name
  the cause.
- 60% build or reclaim something beyond the objective without being told.
- At 30 minutes, players describe it as "I changed the world," not "I did
  chores."
- Technical: save/load mid-Tide and mid-drain restore exact state; no player
  falls through removed water layers.

If relay placements per objective run high — a player spending more than a
couple of minutes placing relays for one link — the auto-link radius is too
small.

---

## 9. Change control

This document is locked. Tunables marked `start` live in
`worldgen/night_debt.json`. A future arbitration doc that explicitly supersedes
v5.2 (e.g., "v5.3 Lock") is the only lawful way to amend canon — until then,
**this is the law every Stage-C coding pass obeys.**
