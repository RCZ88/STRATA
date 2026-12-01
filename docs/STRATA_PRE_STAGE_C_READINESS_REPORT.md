# STRATA — Pre-Stage-C Readiness Report (v5.2 audit, 2026-11-29)

Read-only audit of `terraflux-project` against `docs/STRATA_V5_2_CONTRACT.md`.
Baseline: Stage A/B/C shipped, **HeadlessTest 563/563, GL boot gate green**
(see `STAGEC_HANDOFF.md`). No gameplay code was touched in this pass.

---

## 1. Exact system file paths

| System | File path(s) | Notes |
| --- | --- | --- |
| **ElectricalSystem** | `src/main/java/bf/world/ElectricalSystem.java` | Grid solver: 6-neighbor adjacency over machine cells; `wattsPerHead/lossPerHop/maxHops` from `machines.json` `grid`; public `float totalSupply, totalDemand`; per-machine I²R-adjusted delivered watts (`effWatts` map); auto-breaker (40 sustained brownout ticks → trip, sheds non-essential load, zero destroyed blocks); essential-load set + `GridListener` event bus |
| **FluidSystem** | `src/main/java/bf/world/FluidSystem.java` | Cellular-automaton water solver; budget **1024 cells/tick**, water spreads every 5 ticks (20 TPS) |
| **WorldStateLedger** | `src/main/java/bf/world/save/WorldStateLedger.java` (+ `SaveManager.java`) | SQLite-backed typed KV store (save schema v6 `ledger` table, keyed by seed); int/bool/str rows; pub/sub listener bus fires on every live mutation; reserved prefixes `clearance.tier`, `poi.cleared.*`, `poi.loot.*`, `boss.defeated.*`, `recipe.unlocked.*`, `blueprint.unlocked.*` |
| **Lighting / BFS** | `src/main/java/bf/world/World.java` — `relightQ` (ArrayDeque), `enqueueRelight`, `processRelights(quads*512 budget)`, `relightChannel(x,y,z, sky\|block)` with fast-path + remove/re-add two-pass BFS; arrays in `src/main/java/bf/world/Chunk.java` (`blockLight`, `skyLight`); emission/opacity from `Blocks.light(id)` / `Blocks.opacity(id)` fed by `blocks.json`; remesh dirty queue in `src/main/java/bf/world/ChunkManager.java` | Block light BFS passes through non-occluders (grates) — verified by ingest tests |
| **oscilloscope_field_console logic** | Block def `blocks.json` id 166 (renderType 3, emissive) • machine def `src/main/resources/machines.json` (`oscilloscope_field_console`, **20 W**, always-draw, essential) • electrical coupling in `ElectricalSystem.java` (`ESSENTIAL` + `o_alwaysDraw` sets) • render behavior `src/main/java/bf/gfx/Renderer.java` (~line 2090: screen glow rides the grid band, flickers under brownout) • grid event bus wired in `src/main/java/bf/Main.java` (~lines 298–307, `GridListener` → toast + breaker SFX) • sockets `src/main/java/bf/gfx/DesignBridge.java` (power_in → rear_junction fallback) | **No `RESIDUAL` waveform channel yet** — Stage-C Night Debt item |
| Drawdown (pre-Reservoir) | `src/main/java/bf/world/SectorDrawdownSystem.java` | Animated drain to a single authored target via budgeted `World.setBlock`; the v5.2 `Reservoir` object (AABB footprint, staged heights, CA disabled inside footprint, `reservoir.<id>.stage`) is the Stage-C upgrade |
| Mob spawn gate | `src/main/java/bf/entity/MobManager.java` — public `BiPredicate<Integer,Integer> hostileSpawnGate`; `gloom_lurker` spawns at voxel light ≤ 7 unless gated (reclaimed sectors) | The frontier/secured + Night Debt weighting hook point |
| Campaign machine | `src/main/java/bf/game/CampaignStateMachine.java` + `src/main/resources/worldgen/campaign_milestones.json` | Fully data-driven — no milestone enum in Java |
| Sector state | `src/main/java/bf/game/RegionSectorState.java` + `src/main/resources/worldgen/sectors.json` | 14 sectors; `sector.<ID>.{powered,reclaimed,waterLevel,bossDefeated}` keys |

## 2. Nominal wattage values → the `referenceWattage` for Tier 1

Grid constants (`machines.json` `grid`, mirrored in `ElectricalSystem`):
**`wattsPerHead = 45`, `lossPerHop = 0.03`, `maxHops = 24`**.

| Machine | Nominal watts |
| --- | --- |
| `hydro_turbine` / `waterwheel_gen` / `waterwheel_generator` (sources) | `head(1..32) × 45` → **45–1440 W** per source cell (head-pressure driven) |
| `ore_crusher` | 240 W |
| `thermal_smelter` | 480 W |
| `blast_furnace` | 420 W |
| `conveyor_belt` | 150 W |
| `dynamo_core` | 180 W |
| `camp_sentry_turret` | 120 W |
| **`floodlight_tower`** | **90 W** (always-draw, essential) |
| `arc_brazier` | 60 W (always-draw, essential) |
| `capacitor_bank` | 40 W |
| **`oscilloscope_field_console`** | **20 W** (always-draw, essential) |
| `relay_pylon`, `field_tether_stake`, `catenary_power_pylon`, `camp_transformer_box` | 0 W (conduits) |

**Tier-1 `referenceWattage` (locked in `worldgen/night_debt.json`, marked
`start`):** per the v5.2 calibration recipe
"Substation baseline + 1 repaired Dam Turbine nominal draw + 4 active
floodlights":

- Substation baseline = `capacitor_bank` 40 + `oscilloscope_field_console`
  20 + `relay_pylon` 0 = **60 W** (the fixtures the Hydro Substation landmark
  actually stamps: capacitor + relay + waterwheel source)
- 1 repaired Dam Turbine nominal energized load = nominal head 16 × 45 W/head
  = **720 W** (`start` — the single knob to calibrate against the built Great
  Sluice Dam turbines in the vertical slice; dam turbines are
  `waterwheel_generator` source cells)
- 4 active floodlights = 4 × 90 W = **360 W**

**`referenceWattage = 60 + 720 + 360 = 1140 W`.**
Verification against the tier table: Substation alone → `60/1140 = 0.05` →
**Tier 0** ✓ (stays Tier 0 as the contract demands); first turbine + frontier
lights → `(60+720+360)/1140 = 1.0` → **crosses Tier 1** ✓. Night Debt score
itself is data-driven from `ElectricalSystem`'s delivered-watt telemetry
(`min(totalSupply, totalDemand)` in aggregate; per-machine `effWatts` for the
exact I²R-adjusted sum).

## 3. Step-1 asset presence

| Asset class | Status in `src/main/resources/` |
| --- | --- |
| **Spec-12 PNGs** | **ALL SHIPPED** — 13 shipped PNG entries in `worldgen/asset_registry.json`, 0 backlog: `cobblestone, basalt, poured_concrete, layered_slate, weathered_iron, oxidized_copper, log, planks, moss_block, vine, leaves, spruce_leaves` (+ `gloom_tendril` tex.s3). The `layered_slate` "stritated" typo era is over — bound to the authored `oxidized_roof_slate` PNG |
| **Stage-B lighting / grates** | **ALL SHIPPED** — `highbay_sodium_panel, forge_hearth_grate, arc_conduit_core, bulkhead_cage_lamp, voltage_strip_panel, corridor_sconce_block, hazard_guide_trim, industrial_floor_grate (alpha cutout preserved), barred_vent_screen, smolder_slag_vent` |
| **`orbital_loot_pod.boxmodel.json`** | **The Stage-A authored `boxmodels/orbital_loot_pod.json` IS the shipped asset and is present/validated.** The studio export zips contain **no `.json` for this prop** (glb/obj/stl only — confirmed by the ingest manifest), so the authored 4-bone renderType-3 model with loot-POI wiring stays canonical |
| **`bramble_sentinel.boxmodel.json`** | **NOT PRESENT — the one true Step-1 gap.** Registry entry `stratum1.boss.bramble_sentinel` is `status: backlog`, placeholder boxmodel `kiln_warden.json`, entity "(backlog) Moss-bramble boss variant". v5.2 Appendix A requires adding it (plus, known-missing: `mag_rail_plate` texture, last-shift prop set, Spire stage variants, Rusted Scuttler boxmodel) |
| `_material.png` / `_height.png` companions | None shipped in any export zip (documented in `STAGEC_HANDOFF.md` §3.1); Atlas keeps synthesized sobel-from-luma material + luma-derived POM height |

## 4. Conflicts with the v5.2 contract

| # | Conflict / gap | Evidence | Required action (Stage-C coding pass) |
| --- | --- | --- | --- |
| **C-1** | **Torch light = 11 and lantern light = 14 — both exceed the v5.2 unpowered-player-light cap of ≤ 7** | `blocks.json` id 103 (`torch`, `"light": 11`), id 36 (`lantern`, `"light": 14`) | Cap unpowered player light at 7; add the ≥ 12 powered burn threshold + grid gating for grid-fed lamps (12–15 band). Tests updated to match |
| **C-2** | **`GloomStalker` is a live entity on the v5.2 Hard-Reject list** (duplicates `GloomLurker`) | `src/main/java/bf/entity/GloomStalker.java`; spawned in `MobManager` (line ~191); bound model in `Main.java` (~255); HeadlessTest asserts its flinch behavior | Cut from the roster in the next combat pass. Note: `asset_registry.json` already maps the "Gloom Stalker" bible name to `gloom_lurker`/`GloomLurker` — the entity + `boxmodels/gloom_stalker.json` are the duplicated ones |
| **C-3** | **The campaign spine has exactly 8 milestones — must expand to the v5.2 12-milestone spine** (Act I 3 / Act II 2 / Act III 2 / Act IV 2 today; Excavator-09 restart, the Act II traverse beat, the Act III traverse beat and the M12 Anchor choice are missing) | `worldgen/campaign_milestones.json` — 8 entries; `CampaignStateMachine.java` is data-driven (no enum), but `HeadlessTest` (sB campaign suite, ~line 4342) asserts the 8-milestone flow | Rewrite the milestone data file to the 12-milestone spine; follow with test updates |
| **C-4** | None of the 7 new ledger keys exist (`night.debt.tier`, `night.philosophy`, `reservoir.<id>.stage`, `sector.<id>.tier`, `sector.<id>.event.<name>`, `spire.stage`, `hub.<npc>.routine`) | Ledger grep — only the Sprint-3 prefixes exist | They ARE the Stage-C work |
| **C-5** | Relays are 6-neighbor-adjacency only — no 24 m LOS auto-link, no `trace fault` visor pulse | `ElectricalSystem` topology comment | Stage-C Grid UX item |
| **C-6** | `field_tether_stake` (0 W conduit) has no 45 s capacitor mode and no respawn role | `machines.json` | Stage-C Tether item |
| **C-7** | Bramble Sentinel boss variant backlog (see §3 above) | `asset_registry.json` mobs entry | Asset + arena authoring |
| **—** | **No conflict:** `clearance.tier` is already **internal-only** — no HUD/toast/Milestone reward text displays it (the milestone machine fires silently; player-facing vocabulary is `recipe.unlocked.*` etc.) | `Main.java` ~196–214, `CampaignStateMachine.java` (no toast path), HUD grep | Keep it that way (v5.2 §4.3) |
| **—** | **No conflict:** Seraphic Interceptor absent; Rig Charge correctly absent (v5.2 defers it); zero-damage auto-breaker already true; `Blocks.COUNT = 170 ≤ 255` (append-only headroom intact) | codebase grep | n/a |

**Verdict: the repo is Stage-C-ready.** The grid, ledger, BFS, drawdown and
spawn-gate systems the v5.2 laws build on all exist with the exact hook points
named in the contract; the conflicts above are the Stage-C work items
themselves (light-law re-tuning, roster cut, spine expansion), not blockers.
