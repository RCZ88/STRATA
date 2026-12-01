# STAGE D-1 HANDOFF — v5.2 Core Engine Spine & Stage-C Reconciliation

Stage D-1 ships the **Night Debt engine**, the **Gloom Tide scheduler**, the **two
territory tiers**, the **Light Law**, the **deterministic staged Reservoirs**, the
**12-milestone campaign spine** and the **UI design system** — plus three real
engine bugs found and fixed along the way. Stage A/B/C behavior is preserved
except where the v5.2 contract explicitly overrules it (`docs/STRATA_V5_2_CONTRACT.md`
§4). Act I boss combat (Bramble Sentinel), Scuttler AI, relay auto-link UX and the
Dam Turbine multi-verb puzzles are **NOT implemented** — those are Stage D-2.

## 1. Gates (both green)

- **HeadlessTest: 608 passed, 0 failed** (563 Stage-C baseline + 45 new Stage-D1
  checks + the reconciled Light Law assertions). The three reconciled checks are
  the ones the D-1 brief called out: the torch-grate BFS assertion, the p9
  lighting-tier registry and the cross-seam torch values (§3.4).
- **GLBootTest: BOOT GATE PASSED** under Xvfb 640x360 llvmpipe —
  **0 GL debug errors, 0 lum gate failures**, all Stage A/B/C gates green,
  35 boxmodels / 15 machine defs, 3 dam turbines, dam vista + gloom A/B green.
- **The real game boots and plays**: `bf.Main` was run to a 200-frame session
  under Xvfb (world generated, reservoir loaded, session saved, no crash) — this
  matters because the shipped Stage C build could NOT do that (see §6, Bug #1).

## 2. The Night Debt engine (`bf/world/NightDebtSystem.java` + `worldgen/night_debt.json`)

`nightDebtScore = (totalDeliveredWattage / referenceWattage) × philosophyMultiplier`,
computed from **`ElectricalSystem.totalDelivered`** (the new
`min(totalSupply, totalDemand)` telemetry — the I²R-adjusted aggregate the solver
already computes, now exposed as a field).

### 2.1 The exact wattage numbers found in ElectricalSystem / machines.json

| Machine | Watts | Machine | Watts |
| --- | --- | --- | --- |
| ore_crusher | 240 | conveyor_belt | 150 |
| thermal_smelter | 480 | capacitor_bank | 40 |
| floodlight_tower | 90 | dynamo_core | 180 |
| arc_brazier | 60 | blast_furnace | 420 |
| oscilloscope_field_console | 20 | camp_sentry_turret | 120 |
| waterwheel_gen / waterwheel_generator / field_tether_stake / catenary_power_pylon / camp_transformer_box | 0 (conduits + sources) | | |

Grid constants: `wattsPerHead = 45`, `lossPerHop = 0.03`, `maxHops = 24`.
Sources: `watts = head(1..32) × 45`. Essential loads: floodlight_tower,
arc_brazier, oscilloscope_field_console. Breaker: 0.60 ratio for 40 ticks → trip.

### 2.2 The computed referenceWattage (calibrated from the live numbers)

```
referenceWattage = Substation baseline + 1 repaired Dam Turbine nominal draw + 4 active floodlights
                 = 60 W (capacitor_bank 40 + oscilloscope console 20 + relay 0)
                 + 720 W (nominalHead 16 × 45 W/head)
                 + 360 W (4 × 90 W floodlights)
                 = 1140 W  (night_debt.json reference.referenceWattage)
```

- Lighting the Substation alone: `60/1140 = 0.053` → **Tier 0** (the shrine is safe).
- First turbine + frontier floodlights: `(60+720+360)/1140 = 1.0` → **Tier 1**
  trips naturally, exactly as the contract's calibration intends.
- Philosophy multipliers: `neutral/pre 1.0`, `rekindle 0.6`, `harvest 1.5`
  (ledger key `night.philosophy`; the M12 Rift Anchor choice sets it in D-2).
- Tier thresholds (score): `<1.0 / 1.0 / 2.0 / 3.5 / 5.5` → `night.debt.tier`
  0..4 in the ledger. Frontier hostile spawn weight scales `1.5^tier`
  (secured sectors immune internally — `spawnWeightAt` returns 1.0 there).

### 2.3 Gloom Tide scheduler

- An **upward** tier crossing schedules exactly **one** frontier Gloom Tide behind
  a **60 s telegraph** (`night.tide.phase/remaining/tier` ledger keys +
  `sector.<id>.event.tide_telegraph` on every non-secured sector — the beacon
  flicker / hum / Spire pulse hook keys).
- When the telegraph expires the tide **breaks as a bounded wave**
  (`3 + tier` gloom_lurkers, capped 8) at dark frontier spots within 16..40 blocks
  of the player; secured sectors never host the wave.
- Tide mobs are flagged `tideSpawned`; on death each drops **gloom_tendril
  residue** (a `gloom_vein_stone` item — the `gloom_vein_stone` material family,
  `night_debt.json tide.residueMaterial`), wired through
  `NightDebtSystem.residueDrop` → `EntityManager.spawnDrop` in Main.
- **A tide never touches a single block** — asserted by a region hash across the
  whole telegraph→wave→recede cycle ("the tide NEVER breaks or destroys any
  block" check).
- **Mid-Tide state survives save/load exactly**: the phase/countdown/tier ride
  the ledger (`night.tide.*`), restored by `restoreTideFromLedger()`. Verified
  by a real `SaveManager.openAt(...)` save→re-open→restore round-trip test.
- The wave ends when defeated (all tide mobs dead — detection runs BEFORE the
  residue harvest) or when the wave clock (120 s) expires; either way the
  `sector.<id>.event.gloom_tide` keys clear.
- Telegraph audio hooks: `tether_hum` under the warning, `breaker_trip` as the
  tide breaks (Main's `tideToast` consumer).

### 2.4 The unlabelled RESIDUAL waveform

- `NightDebtSystem.residual()` returns the live score; `residualNormalized()`
  the 0..1 render amplitude. Tests prove it **scales monotonically with
  delivered wattage AND with the philosophy multiplier**.
- `Renderer`'s `OSCILLOSCOPE_FIELD_CONSOLE` case now passes a per-bone emissive
  (`boneEmis["oscilloscope"]`) — the amber screen strip pulses as a waveform whose
  **amplitude and frequency both grow with the live Night Debt**, available from
  minute 1 (live even unpowered, only dimmed). Okafor names it in Act III (D-2).
- The console's `emisMult`/brownout flicker behavior is unchanged.

## 3. The Light Law (§3.1)

- **Unpowered player light caps at 7**: `torch` 11→7, `lantern` 14→7,
  `wall_sconce` 11→7, `ceiling_lamp` 13→7 in `blocks.json`. They provide
  visibility only — the `gloom_lurker` spawn rule (`light ≤ 7` in unreclaimed
  country) is **never** suppressed by them (new check: light @0/@1/@3 all ≤ 7).
- **Grid-fed lamps emit 12–15 only while energized**: `floodlight_tower` (15) /
  `arc_brazier` (13) are identified data-driven (`ElectricalSystem.gridLampIds`
  = machine blocks with authored light in the 12–15 band). All light-BFS paths
  (`World.initLight`, `relightChannel` fast path + re-add) resolve emission
  through the new **`World.emission(id,x,y,z)`**; unpowered grid lamps drop to
  **0** (a detached floodlight reads 0). When `setCellPower` crosses the
  energized boundary the grid enqueues a relight seed so the world
  darkens/brightens live.
- **Structure emitters (IDs 153–163) unchanged by decree** (asserted in tests).
- **The second threshold**: powered light **≥ 12** OR an active
  `field_tether_stake` aura (`LightLaw.burnZone`, aura radius 8) **strips
  Gloom-shroud armor and applies periodic burn** (1.0 dmg/s) to Gloom-tagged
  entities (`GloomLurker` armor 3, `GloomStalker` armor 2; `Mob.armor` applies
  the flat reduction in `hurt()`; the shroud never grows back). The burn pass
  runs from `MobManager.update` after every `mobTick` — placing a floodlight
  mid-fight is an attack, not a toggle. Tests cover: powered lamp blocks
  spawns + burns; unpowered lamp burns nothing; stake aura strips + burns in
  the dark.
- Test reconciliation (the three the brief called out):
  - the torch-grate BFS check now asserts torch emits **7**, the grate cell
    reads `torchLight - 1`, light passes both non-occluders (above = 4);
  - `p9 lighting` registry now reads `(6/7/7/14/15)` under the Law;
  - the cross-seam check reads `blk@16 = 6, blk@17 = 5`.
  - One adjacent reconciliation: the **smelter billet test's water column**
    5→11 deep. The old 225 W column fed a 480 W smelter — a genuine brownout
    (ratio 0.47, breaker trip at tick 40) that only completed because the
    stale-solve bug (§6 Bug #3) froze the smelter's no-load power band 15.
    With per-tick re-solves the smelt now runs at full power — the same recipe
    loop, verified end-to-end.

## 4. Territory tiers + the 90 s blackout grace (`bf/game/TerritorySystem.java`)

- **`sector.<id>.tier` is the authority key**: `secured` (reclaimed — written
  instantly on the reclaim listener; never decays) and `frontier` (unreclaimed
  with live player grid power, derived each tick from
  `ElectricalSystem.knownCells` energized cells — a view, never authority).
- **Secured**: lurkers never spawn (the spawn gate reads the tier key), camps
  stay safe build zones (CampSystem reads the same ledger substrate), spawn
  weight stays 1.0, no grace countdown ever arms — asserted across 200 ticks
  after a full power rip.
- **Frontier power loss**: a 90 s flickering grace countdown arms
  (`sector.<id>.blackout_remaining` int + `sector.<id>.event.blackout` bool,
  both persisted — save/load mid-grace restores exactly). Spawns stay
  suppressed through the window and resume when it expires. Power returning
  clears the grace early.
- Spawning / gloom haze / Tide targeting all read the ledger through the wired
  systems (Main's `wireStageD()` re-wires the spawn gate at boot, /load and
  /seed); a live tide presses the frontier's ambient gloom (`Main.gloomAt`
  +0.10..0.30 by tier; secured interiors stay clear).

## 5. Deterministic staged Reservoirs (`SectorDrawdownSystem.java` + `worldgen/reservoirs.json`)

- **Named `Reservoir` definitions** with explicit AABB footprints + authored
  stage heights `[62, 50, 39, 28]`, keyed `reservoir.<id>.stage`. Shipped:
  `trench_west` (the S3_VALVE_WEST valve trench around the Abyssal
  Sump-Cathedral, footprint 700..1050 × 1341..1691). Tests register their own
  isolated reservoirs through `addReservoir`.
- **Backward compatibility preserved**: plain `sector.<ID>.waterLevel` writes
  keep the legacy sector-wide animation (milestone-5 test stays green,
  re-verified); M8's milestone data now writes **both**
  `sector.S3_VALVE_WEST.waterLevel = 28` and `reservoir.trench_west.stage = 3`
  so either path reaches the same trench floor.
- **CA suppression strictly inside an active footprint**: `FluidSystem.scheduleFluid`
  gates on `drawdown.caSuppressed(x,z)` — draining a canyon never triggers a CA
  fluid storm. Verified: zero queued cells inside while a wake outside queues.
- **Strict budgets**: `maxChunksPerTick` (16) + the new
  `maxBlockEditsPerTick` (4096, configurable) bound the sweep; the plane cursor
  sinks **one cell only after a full unthrottled sweep** — a budget-paused
  sweep holds the cursor so no column is ever skipped above it (no phantom
  sheets, no stall). The 64/tick budget test spans stage 1 over 192 ticks.
- **Entity safety**: a drain only ever removes WATER cells — a swimming
  GloomLurker ticked through a full 39→28 drain lands on the solid floor and
  never clips below it (asserted per-tick over the whole drain).
- **Mid-drain persistence**: `configure()` reconciles — the live water surface
  is scanned and the drain **resumes toward the ledger stage** deterministically
  (tested: partial 50→39 drain at surface 45, fresh system + ledger reload,
  completes to 39 with zero phantom sheets above the target).
- `WorldGen`'s `WaterPlane` provider now resolves through
  `drawdown.effectiveWaterPlane(...)` (reservoir stage plane inside footprints,
  sector override elsewhere) — chunks generated during/after a staged drain
  flood to the authored level. `WorldGen`/the provider were evolved in place,
  never replaced.

## 6. Three real engine bugs found and fixed (beyond the D-1 brief)

1. **The shipped game could not boot** — `wireStageC()` ran at `Main.main`
   line 215 while `mobs` was constructed at line 285: assigning
   `mobs.hostileSpawnGate` threw `NullPointerException` on every real launch
   (both gates missed it — HeadlessTest never boots Main; GLBootTest boots its
   own harness). Fixed by constructing `mobs` + `entities` before the wiring
   (verified with a full 200-frame Xvfb session).
2. **Recipe-less always-draw machines lost their power band one tick after
   every solve** — `advanceMachines()` dropped `machineState` entries and
   zeroed power for any def without recipes: `floodlight_tower`,
   `arc_brazier`, `oscilloscope_field_console` and the landmark
   `waterwheel_generator` cells went dark one tick after energizing and never
   recovered (the floodlight boxmodel glow, dynamic beam and brownout flicker
   were all reading a dead band). Fixed: entries persist for recipe-less
   fixtures; only a genuinely removed machine drops state.
3. **`solvedNetworks` was never cleared** — the per-tick solve dedup
   accumulated forever, so a network whose cell-set hash was seen once could
   never re-solve: removing and replacing a turbine/source left that grid dead
   for the whole session. Fixed: cleared at the top of every `tick()`.

(2) and (3) are exactly why the Light Law could never have worked on the
shipped engine — grid lamps had no persistent energized state to gate their
emission on.

## 7. The 12-milestone spine (contract §2.1 / C-3 reconciliation)

`campaign_milestones.json` expanded 8 → **12 milestones** across 4 Acts (the
state machine needed no code change; `fire()` gained `str:VALUE` set support for
string keys):

| # | id | act | trigger |
| --- | --- | --- | --- |
| M1 | power_substation_shrine | I | `poi.cleared.substation_shrine` (+`hub.kaelen.routine`) |
| M2 | repair_sluice_turbines | I | `poi.turbines_repaired ≥ 3` (sets `spire.stage 1`) |
| M3 | defeat_bramble_sentinel | I | `boss.defeated.bramble_sentinel` |
| M4 | cross_foundry_span | II | `poi.cleared.foundry_span` — **live: Main writes it when the player physically enters Stratum 2** |
| M5 | restart_excavator_09 | II | `poi.cleared.excavator_09` (D-2 writes) |
| M6 | defeat_valkor | II | `boss.defeated.valkor` (sets `spire.stage 2`, `hub.kaelen.routine`) |
| M7 | descend_valve_station | III | `poi.cleared.valve_station_descent` — **live: Main writes it on the S3 seabed below Y=61** |
| M8 | power_valve_station_pump | III | `poi.cleared.valve_station_west` (also writes `reservoir.trench_west.stage 3` + `spire.stage 3`) |
| M9 | defeat_ophir | III | `boss.defeated.ophir` (+`hub.okafor.routine = names_the_residual`) |
| M10 | align_split_mirror_hall | IV | `poi.mirrors_aligned ≥ 2` |
| M11 | defeat_solis_zero | IV | `boss.defeated.solis_zero` (sets `spire.stage 4`) |
| M12 | rift_anchor_choice | IV | `poi.cleared.rift_anchor` (+`hub.kaelen.routine = anchor_vigil`) |

All §3.7 ledger keys are now live: `night.debt.tier`, `night.philosophy`,
`reservoir.<id>.stage`, `sector.<id>.tier`, `sector.<id>.event.<name>`,
`spire.stage` (0..4, written by milestones) and `hub.<npc>.routine`
(kaelen/unit07/okafor). The sB campaign test now asserts 12 milestones.

## 8. The UI design system (extra pass, per the brief's "settings/crafting UI must match the game")

`Ui2D` gained the shared STRATA industrial language (palette mirrors the
DesignBridge HEX_PALETTE the world uses): `plate()` (poured-concrete panels
with chamfered corner cuts + machined hairline edges), `screenPanel()`
(brass-bezeled oscilloscope glass with scanlines — every readout), 
`voltageRail()` (amber selection marker), `hazardStripes()` (hazard-enamel
warning trims), `toggleSwitch()` (industrial breaker switches), `meter()`,
`hazardTicks()`, and a `triangle()` primitive. Applied across:

- **Escape menu**: masthead plate with hazard trim + voltage wordmark, machined
  buttons with hover rails (QUIT wears the hazard trim), a styled settings page
  (amber section header, brass rule, console-screen seed field, amber APPLY),
  the codex tab strip as machined plates, graphics header, dimmed row specs.
- **Inventory + crafting**: chamfered panels, amber mastheads with brass rules,
  machined slot wells, amber hotbar rails, the recipe drawer with voltage-railed
  craftable rows (energized vs cold states), and the hover stat card restyled as
  a brass-bezeled oscilloscope screen (cyan data readout).
- **Console**: the log now renders as the oscilloscope screen with an amber
  entry caret and cyan data lines.
- All hitboxes/geometry preserved — pure visual upgrade, 0 GL errors.
- The Codex **LIGHTING TIERS** tab was rewritten as **THE LIGHT LAW** page
  (the ≤7 cap, the 12–15 grid band, the ≥12 burn threshold, the stake aura,
  the 90 s grace and the RESIDUAL trace).

## 9. Stage D-2 hooks ready

- **Bramble Sentinel**: the Light Law burn threshold is live — the boss's
  burnable vine armor plugs straight into `Mob.armor`/`armorStripped` (the
  Gloom-shroud contract); `boss.defeated.bramble_sentinel` (M3) is armed.
  Its boxmodel remains backlog (`asset_registry mobs`).
- **Relay auto-link / trace fault (C-5)**: `night_debt.json relayAutoLink`
  (24 m + LOS) is already parsed config awaiting the topology pass;
  `ElectricalSystem` now re-solves networks per tick, so auto-linked pylons
  will live-update correctly.
- **Rusted Scuttler**: the zero-damage breaker contract is intact
  (`tripBreaker` never destroys blocks); `Mob.tideSpawned` shows the
  flag-a-mob pattern for cable-thief marking.
- **The 3 Dam Turbines**: `poi.turbine.<n>` / `poi.turbines_repaired` (M2)
  unchanged; `Main.wireStageD()` shows where the multi-verb verbs
  (Current/Light/Load) plug into the same ledger listeners; the frontier
  tier/grace machinery is ready for "losing grid power" pressure.
- **Tether Stake capacitor mode (C-6)**: `LightLaw.stakeAura` is live (the
  aura radius + energized check are the same contract a capacitor mode would
  pulse); the 45 s config value sits in `night_debt.json tetherStake`.
- **Ophir's arena drain**: the Reservoir object is the same machinery a
  2-stage arena drain uses (`addReservoir` + stage writes).

## 10. File manifest

| Area | Files |
| --- | --- |
| New systems | `bf/world/NightDebtSystem.java`, `bf/game/TerritorySystem.java`, `bf/game/LightLaw.java` |
| Evolved | `bf/world/ElectricalSystem.java` (totalDelivered, gridLampIds, setCellPower relight hook, 2 bug fixes), `bf/world/World.java` (`emission()`, nightDebt field), `bf/world/SectorDrawdownSystem.java` (Reservoirs + budgets), `bf/world/FluidSystem.java` (CA gate), `bf/entity/Mob.java` (armor/tideSpawned/gloomBurnCd), `bf/entity/MobManager.java` (burn pass + weight), `bf/game/CampaignStateMachine.java` (str: sets), `bf/Main.java` (wireStageD + tick order + boot fix + hooks), `bf/gfx/Renderer.java` (RESIDUAL waveform), `bf/gfx/Ui2D.java`, `bf/ui/Menu.java`, `bf/ui/Inventory.java`, `bf/gfx/Hud.java` (console) |
| Data | `worldgen/reservoirs.json` (new), `blocks.json` (4 light clamps), `campaign_milestones.json` (12 milestones), `night_debt.json` (unchanged numbers, now live) |
| Tests | `HeadlessTest.java` — 45 new `sD1` checks + reconciliations |
| Docs | this file; `docs/STRATA_V5_2_CONTRACT.md` (locked, unchanged) |
