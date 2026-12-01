# STRATA — Design Bridge Briefs · Structures (Batch 1 · Top 5)

**For:** Design Bridge Studio (3D asset authoring) · **From:** STRATA engine team
**Source material:** `STRATA_Architecture_Plans.zip` (24 structures, 4-Strata architecture kit) — this
document converts the five highest-priority pieces into self-contained **Visual & Technical Briefs**.
**Rule of engagement (unchanged):** the studio authors every 3D asset — structure files, socket
anchors, boxmodel rigs. The engine team only wires exports into the live game (collision, lighting,
tests). Nothing in this brief asks the engine team to hand-author geometry.

---

## 0 · Shared contract — read before authoring anything

### 0.1 Deliverables per structure

1. **Structure file** — `structures/<id>.json`, engine format `strata.structure.v1`.
2. **Sockets manifest** — `sockets/<id>.sockets.json` (prop / machine / light / mob / boss anchors).
3. **Anchor rigs** — `designbridge.boxmodel.v1` files for any socket type listed as an
   **asset gap** in the briefs below (everything else already exists in the engine roster).

### 0.2 The structure file format (as decoded by the live `StructureLoader`)

```json
{
  "name": "spillway_dam_drum",
  "format": "strata.structure.v1",
  "size": [72, 42, 56],          // blocks: X, Y, Z
  "seed": 4101,                    // authoring seed (deterministic re-exports)
  "materials": [                   // palette table, alias -> engine block key
    { "id": 1, "alias": "mossed_concrete", "texture": "mossed_concrete", "color": "#6A6D6B" }
  ],
  "cells": [                       // sparse; only non-air cells
    { "at": [2, 0, 6], "packed": 1 }
  ]
}
```

**`packed` bit layout (fixed contract):**

| Bits | Field | Meaning |
| --- | --- | --- |
| 0–15 | material id | index into `materials[]` |
| 16–21 | form | 0 = full cube, 1–12 = authored sub-voxel form (see 0.3) |
| 22–31 | orientation | yaw quarter + vertical flip + mirror bits |
| 48+ | damage / weathering | optional aging bits |

### 0.3 The sub-voxel form vocabulary (the anti-"shoebox" rule)

The engine ships 12 authored forms. **A structure with < 8% authored forms fails the headless
gate** — this is the regression that killed the "useless square buildings" playtest report. Use them:

| Form | Architectural job |
| --- | --- |
| `slab_half` (1) | thin roof caps, plates, walkway decks |
| `plate_quarter` (2) | trim, coping strips |
| `stair` (3) | walkable benches, ramps, terrace steps |
| `slope_45` (4) | **battered footings** — every exterior wall base rises inward |
| `slope_corner` (5) | battered corners where two slope walls meet |
| `chamfer_edge` (6) | **cornices + coping** — chamfered top courses, crown steps |
| `column` (7) | vertical ribs, masts, colonnades, cable lines |
| `girder` (8) | beams, ceiling girders, cross-bracing, trusses |
| `corbel_arch` (9) | door/portal heads, culverts, corbelled arches |
| `channel_trough` (10) | drainage runs, cable trenches, raceways |
| `trim_edge` (11) | lintels, sill bands, ring trims |

### 0.4 The four global architectural rules (every structure, no exceptions)

1. **Silhouette First** — recognizable at 160+ blocks: bold vertical ribs, battered slope footings,
   cantilevered overhangs, stepped roof crowns, asymmetric scars (never a symmetric box).
2. **Playable Interior & Traversal Loop** — one primary entrance + at least one secondary vertical
   route (spiral stair, catwalk, maintenance shaft, mag-rail climb, vine climb). Corridors ≥ 4
   blocks clear; boss/machine halls 8–14 blocks headroom.
3. **Terrain Seating Contract** — declare `padY` datum in the sockets manifest; the engine's
   foundation extrusion seats load-bearing columns onto solid ground (6–10 deep). **All
   load-bearing cells are Class R (rigid)**; Class N/S (`shelf_loam`, `river_cobble`,
   `cedar_canopy_plate`, `bramble_vine`, `ash_soil`, `slag_crust`, `trench_silt`, `abyssal_kelp`,
   `cloud_moss`) appear **only** as overgrowth, rubble, moss trim.
4. **Named Prop & Spawn Sockets** — machines/mobs/bosses are never bulky voxel approximations.
   Leave the pad clean and emit the exact anchor to `sockets.json` as `{type, x, y, z, yaw}`.

### 0.5 Material & light discipline (Art Direction v4 — binding)

- **No albedo ever reads brighter in frame than the dimmest emissive.** All ten materials are
  *lit*, never luminous. `brushed_brass` catches a highlight; it never glows.
- **Three faction lights + one cost light:**
  - `optic` cyan `#1CE8FF` — Loom-Keeper (ancient, still powered). Standing-wave animation,
    concentric, synchronized across a whole structure — never random flicker.
  - `voltage` amber `#FFB830` — the player's grid. Tracks I²R in real time; stutters on brownout.
  - `thermal` orange `#FF6A1A` — the cost of running anything (furnaces, lava, overloaded wire).
    Cycles with charge/load.
  - `gloom` violet `#4A1C6B` — the parasite. Creeps and breathes; never on player-built things.
- **The grid is the mark of hands.** Blocky voxel geometry = built; smooth terrain = untouched
  nature. Structures must read as *authored* against the world's smooth terrain.
- **Dead circuits are gameplay.** Where the brief calls for `grid_lamp_off` sockets, the dark
  sectors are deliberate: relighting a structure is the reward loop (which breaker feeds this hall?).

### 0.6 Engine-side status (already live — no waiting on the engine)

- Full palette registered: engine ids 162–198 cover every alias in these briefs.
- `StructureLoader` parses + validates `strata.structure.v1` (materials resolve, bounds, forms).
- Sockets wiring path: stamp-time registration into `ElectricalSystem` (machines) and
  `MobManager` spawn gates (mobs/bosses).
- Structure eggs: once a structure is wired, `/give egg structure <id>` + Creative palette
  ghost-stamp (R rotates, RMB stamps, `/undo` reverts) come free through `EggRegistry`.
- Validation: headless gates (loader count, ≥ 8% forms, palette resolution) run on every build.

---

## 1 · The Great Sluice Dam — `spillway_dam_drum` (S1 HERO)

| | |
| --- | --- |
| **Stratum / role** | S1 Spillway Shelf · HERO Mega-Monument (Act I finale arena) |
| **Size / mass** | 72 × 42 × 56 blocks · 15,590 cells · 17% authored forms |
| **Arena verb** | Bramble Sentinel — "light burns the armor" (Tier-4 Apex rises basin-centre) |
| **Anchor mode** | River-valley sector, +Z downstream face open, basin floor at valley datum |
| **Macro-site** | Reserve like `great_sluice_dam` in `worldgen/macro_sites.json` — guaranteed per world |

### 1.1 Visual brief — three reads

- **160+ blocks out:** a long, battered concrete horizon with two lantern crowns and three
  vertical gate stacks catching light. The dam is the S1 navigation landmark — it must read
  from across the valley.
- **60 blocks:** the downstream face resolves into **angled buttress piers every 9 blocks**
  (triangular `cast_concrete_brut` supports with slope aprons) and the **upper gantry
  walkway** along the crest (cedar-railed catwalk + `grid_lamp` every 6 blocks).
- **At the base:** the **36-block sunken circular Spillway Basin** — tiered seating rings
  (2-step benches on an 18-radius disc), drainage grates in a cross, a ring of cedars +
  canopy + vines as the "fracture" scar. Overgrown hydro-brutalism: board-formed concrete
  the colour of wet moss, water still trying to do its job, cedar roots pulling the geometry apart.

### 1.2 Elevation profile

Basin floor y0 (sea-adjacent datum) → seating tiers to y6 → dam base aprons y0–1 (battered
`slope_45` downstream face) → three recessed **sluice intakes** y10–16 (5-wide gate chambers,
half-lowered `sluice_gate_steel` gates on slab-top forms, steel lintel rows) → internal
**inspection gallery** y7–9 (grate floor + girder ceiling, runs the full 68-length) → crest
y30 (tilted-slab coping, chamfered upstream overhang).

### 1.3 Material mix (palette → engine ids)

| Alias | Role | Approx. share |
| --- | --- | --- |
| `mossed_concrete` / `tilted_slab_concrete` (170/171) | mass wall faces | 40% |
| `cast_concrete_brut` (198) | buttress piers, basin floor, aprons | 18% |
| `sluice_gate_steel` (182) | gate stacks, lintels, gantry rail | 10% |
| `buttress_cedar_log` (174) + `cedar_canopy_plate` (180) | catwalk rails, ring cedars, scar | 12% |
| `industrial_floor_grate` (162) | gallery floor, drainage strips | 8% |
| `bramble_vine` (181) + `river_cobble` (173) + `shelf_loam` (172) | overgrowth, haunch, trim (Class N/S, non-bearing) | 10% |
| `grid_lamp` (195) + `charter_lamp` (197) | crest gantry lamps, crowns | 2% |

**Lighting mood:** daylight green-haze; at night the three gate stacks + gantry lamps make the dam
read as a lit wall; basin rim `grid_lamp` pairs at 24/48. Emissive discipline: player-amber
`voltage` only (this is your infrastructure-era architecture — the amber grid is yours; the cold
cyan is Loom-Keeper and does NOT appear on the dam).

### 1.4 Form authoring map

- Every exterior wall base (bottom 2 courses) → `slope_45` battered aprons, corners `slope_corner`.
- Topmost exterior courses → `chamfer_edge` coping.
- Buttress piers → battered `slope_45` + `slope_corner` feet, `column` ribs up the piers.
- Gallery ceiling → `girder` beams; intake gate chambers → `corbel_arch` heads + `trim_edge` lintels.
- Seating rings → `stair` benches; roof caps + coping → `slab_half`; drainage → `channel_trough`.

### 1.5 Sockets manifest (23 anchors — padY = basin floor at valley datum)

| Type | Count | Engine roster status |
| --- | --- | --- |
| `bramble_sentinel` (Act I Apex, basin centre) | 1 | **ASSET GAP — boss rig required** |
| `floodlight_tower` (rim quadrants) | 4 | exists |
| `hydro_turbine` (turbine hall under the intakes) | 5 | exists |
| `waterwheel_generator` (west abutment bay) | 1 | exists |
| `catenary_power_pylon` (crest masts) | 2 | exists |
| `relay_pylon`, `field_tether_stake`, `camp_sentry_turret`, `camp_transformer_box` | 1 each | exists |
| `moss_stalker` / `gloom_lurker` (gloom pair) | 2 / 1 | exists |
| `grid_lamp` / `charter_lamp` | 2 / 1 | exists |

### 1.6 Traversal + placement

Primary: downstream basin ramp (stair-formed seating, walk-up). Secondary: crest gantry walkway →
internal gallery stair → waterwheel-generator bay cut through the west abutment base. Tertiary:
`bramble_vine` climb on the ring cedars. Stamp on a river-valley sector with the water plane
feeding the intakes; keep the +Z downstream face open for the basin. Foundation extrusion seats
every footprint column 6–10 deep.

### 1.7 Engine integration (the team's side, for reference)

Copy structure + sockets; loader count gate 9 → 33 across the full kit; register macro-site;
`egg_structure_spillway_dam_drum` free via EggRegistry. Gates: ≥ 8% forms, materials resolve,
basin headroom for the Sentinel (8–14 blocks over the seating).

---

## 2 · The Crucible Kiln Gantry — `crucible_kiln_gantry` (S2 HERO)

| | |
| --- | --- |
| **Stratum / role** | S2 Slag Foundry & Basalt Quarry · HERO (Act II finale arena) |
| **Size / mass** | 68 × 48 × 68 blocks · 17,442 cells · 15% authored forms |
| **Arena verb** | Valkor, the Cold Forge — "water against heat; prepare the arena" |
| **Anchor mode** | Quarry basin 40 m below the S1 shelf; stacks clear NE/SW |
| **Macro-site** | Reserved macro-site; hex-bench terrain continues the authored terraces |

### 2.1 Visual brief — three reads

- **160+ blocks out:** two ribbed furnace stacks crowning a quarry amphitheatre; a foundry that
  was **flash-frozen mid-shift** — riveted steel the colour of old blood, sodium-orange highbays,
  cinder glass glowing with banked heat.
- **60 blocks:** three **concentric hex terrace rings** stepping down to the central casting pit
  — the quarry benches ARE the amphitheatre; every ring wall is crowned with chamfered coping and
  the bench drops are stair-formed (walkable terrain, not decoration). Overhead `coolant_pipe`
  bridge loops span the pit.
- **At the pit:** 12-radius ash floor ringed by slag crust, 8 `arc_brazier` sockets on a
  14-radius circle, 2 `blast_furnace` alcoves carved into the ring walls, the boss datum
  dead centre.

### 2.2 Elevation profile

Pit floor y0 → ring walls y0–10 → terrace crowns y4/y10 → pipe loops y16–17 → stack tops y33.
Interior clear volume over the pit: **16 blocks headroom** (camera + Valkor-scale bosses never
clip). Twin ribbed furnace stacks at NE + SW: radiused shells tapering 6→4, vertical column ribs
every 4th shell cell, `frozen_titanium` upper courses, chamfered caps at y33, `cooled_ingot` glow
collars where they breach the terraces. Each stack foot is a `kiln_warden` hall.

### 2.3 Material mix

| Alias | Role | Approx. share |
| --- | --- | --- |
| `hex_bench_basalt` (177) | terrace rings, benches | 35% |
| `riveted_hull_plate` (187) + `weathered_iron` | stacks, gantries | 18% |
| `frozen_titanium` (183) | upper stack courses, blast doors | 10% |
| `cooled_ingot` (184, emissive 4) | glow collars | 3% |
| `cinder_glass` (186) | clerestory band | 5% |
| `ash_soil` (175) + `slag_crust` (176) | pit floor, crust rings (Class N/S trim) | 12% |
| `industrial_floor_grate` (162) | catwalks, trench floors | 7% |
| `highbay_sodium_panel` (153, light 15) + `grid_lamp` (195) | sodium strips, lamps | 5% |

**Lighting mood:** sodium-orange highbay strips every 10 blocks on the outer wall, cinder-glass
clerestory band, 3 `grid_lamp` sockets; at distance the two stack collars + sodium strips make
the pit read like a dimmed furnace from across the basin. Emissive: `thermal` orange only —
banked heat that cycles with the charge; the overhead pipe loops are the destructible
gameplay pipes (breaking one floods its sector — pairs with the Valkor steam-stun loop).

### 2.4 Sockets manifest (29 anchors — padY = pit floor at basin datum)

| Type | Count | Engine roster status |
| --- | --- | --- |
| `valkor_boss` (boss datum, dead centre) | 1 | exists (alias → `valkor` rig) |
| `kiln_warden` (stack-foot halls) | 3 | exists |
| `blast_furnace` (ring-wall alcoves) | 2 | exists |
| `arc_brazier` (14-radius circle) | 8 | exists |
| `thermal_smelter`, `ore_crusher`, `conveyor_belt` (north terrace line) | 1 / 2 / 2 | exists |
| `capacitor_bank`, `grid_stepdown_pylon` (south terrace) | 1 / 1 | **grid_stepdown_pylon = ASSET GAP** |
| `slag_hound` / `weld_hound` / `feral_automaton` | 2 / 1 / 2 | exists |
| `grid_lamp` | 3 | exists |
| `coolant_pipe` (the breakable loop) | — | exists (the pipe run IS the structure cells) |

### 2.5 Traversal + placement

Primary: north terrace trench ramp into the pit (stair benches). Secondary: the pipe-loop gantry
hop between stacks. Tertiary: ring-wall blast-furnace alcoves as flanking balconies. Stamp into
the quarry sector's hex-bench terrain so the authored terraces continue the worldgen benches;
keep NE/SW clear so the stacks crown the skyline.

---

## 3 · The Bathysphere Vent Harvester — `bathysphere_vent_harvester` (S3 HERO)

| | |
| --- | --- |
| **Stratum / role** | S3 Abyssal Trench · HERO (Act III finale arena) |
| **Size / mass** | 60 × 44 × 60 blocks · 11,818 cells · 12% authored forms |
| **Arena verb** | Ophir-class leviathan — "drain the water to beach it; the level is a weapon" |
| **Anchor mode** | Trench floor sector (60–90 m deep) over the volcanic fissure |
| **Macro-site** | Reserved; buttress feet must reach trench walls |

### 3.1 Visual brief — three reads

- **160+ blocks out (through the water):** a three-tier octagonal pressure dome anchored over
  a volcanic fissure; crush-depth industry — riveted hull plate under chitin-barnacle load,
  cyan pressure glass, geothermal stacks breathing.
- **60 blocks:** 24-radius base ring (y14) → 20-radius (y24) → 14-radius (y34), each tier a
  10-block riveted-hull drum with chamfered crowns; every tier floor is an
  `industrial_floor_grate` plate — walkable, drainable, pressure-hull honest.
- **At the dome:** the panoramic `pressure_glass` ring gallery at tier 2 (y28–31) — the
  observation ring players fight along; the flooded **moonpool shaft** (open 4-radius core
  from dome floor to bed — the leviathan's ingress); twin geothermal collector stacks (NE/SW)
  rising the full height over the fissure; eight diagonal hull buttresses clamping the dome
  against the trench current.

### 3.2 Elevation profile

Silt bed y0 → moonpool shaft open to y40 → tier floors y14/y24/y34 → gallery band y28–31 →
stack tops y42. Boss chamber (tier-1 floor) has **14 blocks headroom**. Control bridge: a
grated span across the moonpool at y26 with the `oscilloscope_field_console` at its centre —
the boss-encounter control position.

### 3.3 Material mix

| Alias | Role | Approx. share |
| --- | --- | --- |
| `riveted_hull_plate` (187) | dome drums, buttresses | 38% |
| `pressure_glass` (114) | gallery band, switch cabins | 8% |
| `vent_basalt` (179) | collector stacks | 12% |
| `industrial_floor_grate` (162) | tier floors, bridge | 10% |
| `trench_silt` (178) + `abyssal_kelp` (188, light 6) | bed, dressing rings (Class N/S trim) | 14% |
| `barred_vent_screen` (163) + hull trims | flank vents, collars | 8% |
| `grid_lamp` (195) / `grid_lamp_off` (196) | live + dead circuits | 4% |

**Lighting mood:** cyan caustics through the gallery band, vent-glow from the stacks, pockets of
`grid_lamp_off` darkness for gloom_lurker spawns — **lamp sockets deliberately mix powered and
dead sectors so re-lighting the dome is gameplay** (Art Direction rule: dead circuits are the
reward loop). Abyssal-kelp cells carry their own faint light-6 — the only "natural" emissive in
the trench.

### 3.4 Sockets manifest (17 anchors — padY = silt datum)

| Type | Count | Engine roster status |
| --- | --- | --- |
| `bathysphere_warden` (boss chamber) | 1 | **ASSET GAP — Tier-3 Lieutenant rig required** |
| `dynamo_core` (stack feet) | 2 | exists |
| `oscilloscope_field_console` (control bridge) | 1 | exists |
| `orbital_loot_pod`, `lantern` | 1 / 1 | exists |
| `grid_lamp` / `grid_lamp_off` | 3 / 2 | exists (block + rig) |
| `conduit_eel` / `pressure_crab` | 2 / 2 | **ASSET GAP ×2 — mob rigs required** |
| `capacitor_bank`, `relay_pylon` | 1 / 1 | exists |

### 3.5 Traversal + placement

Primary: drowned moonpool dive (Mag-Boots) up the shaft to tier 1. Secondary: exterior buttress
climb (columns + kelp). Tertiary: stack catwalk collars. Trench floor sector, padY = silt datum;
the engine's foundation extrusion guarantees buttress feet reach the trench walls.

---

## 4 · The Heliostat Crown Spire — `heliostat_crown_spire` (S4 HERO)

| | |
| --- | --- |
| **Stratum / role** | S4 Cloud Spire · HERO (Act IV finale arena + the game's skyline signature) |
| **Size / mass** | 54 × 76 × 54 blocks · 7,490 cells · 18% authored forms |
| **Arena verb** | Solis-Zero, the Broken Relay — "aim the mirrors; the boss steals your grid" |
| **Anchor mode** | PEAK_CROWN at the world's centre summit; line-of-sight from every hub-facing horizon |
| **Macro-site** | Reserved — the Spire's six campaign stages depend on the visibility |

### 4.1 Visual brief — three reads

- **160+ blocks out (from any hub horizon):** a soaring white-ceramic vertical monolith — white
  ceramic + brass against the sky; a citadel that catches sun and turns it into current.
- **60 blocks:** tapering shaft with setbacks every 16 blocks (15→11→7→4 radius), chamfered
  coping at every setback crown, brass trim finials; **four cantilevered solar wings at three
  levels (y20/y38/y56)** — brass-gimbal mount arms extending 12 blocks out, each carrying an
  angled `mirror_panel` array. The wings are THE silhouette: a white needle with six cruciform
  mirror crosses.
- **At the plinth:** exterior `mag_rail_plate` vertical climb tracks on two faces (full-height
  amber-chevron ribbons); terraced `cloud_moss` sky-gardens on every setback (slab-form moss
  planters); crown ring observatory with pressure-glass band and the charter beacon at the top.

### 4.2 Elevation profile

Plinth y0 → wings y20/38/56 → observatory y70 → beacon y75. Core clear height **76** — the whole
interior is one vertical space with the interior **spiral stair** to the crown observatory.

### 4.3 Material mix

| Alias | Role | Approx. share |
| --- | --- | --- |
| `spire_ceramic_tile` (189) | shaft mass, plinth | 42% |
| `brass_gimbal_block` (191) | wing mounts, gimbal joints, finials | 10% |
| `mirror_panel` (190, dual-state: floor `mirror_panel_floor` 185 full cube vs `mirror_panel_upright` 199 thin reflector) | wing arrays | 12% |
| `pressure_glass` (114) | observatory band, switch cabins | 6% |
| `mag_rail_plate` (193, climbable) | the two climb faces | 8% |
| `cloud_moss` (192, Class S trim) | sky-garden planters | 10% |
| `charter_lamp` (197) + `buried_conduit` (194) | lamp ladder, base runs | 4% |

**Lighting mood:** zenith white with brass glints; charter lamps at setbacks make a **rising lamp
ladder at night**; mirror wings flash on the hour as they track the sun. Emissive: `optic` cyan
read-out glints on the gimbal crowns ONLY (Loom-Keeper optics still running in the citadel's
ancient core) — everything else is reflected daylight, never self-luminous.

### 4.4 Sockets manifest (12 anchors — padY = summit datum)

| Type | Count | Engine roster status |
| --- | --- | --- |
| `dynamo_core` (central plinth) | 1 | exists |
| `orbital_loot_pod` (crown arrival deck) | 1 | exists |
| `capacitor_bank` (base vault) | 2 | exists |
| `relay_pylon`, `charter_lamp` ×3 | 1 / 3 | exists |
| `mag_rail_climb` (the two climb faces) | 2 | **ASSET GAP — route-marker rig required** |
| `prism_wraith` / `loom_knight` (guardians) | 1 / 1 | **ASSET GAP ×2 — mob rigs required** |

### 4.5 Traversal + placement

Primary: interior spiral stair. Secondary: the two mag-rail faces (Mag-Boots). Tertiary: wing
hops between levels for Mag-Boots players. PEAK_CROWN anchor at the world's centre summit.

---

## 5 · The Smelter Viaduct Depot — `smelter_viaduct_depot` (S2 MID)

| | |
| --- | --- |
| **Stratum / role** | S2 · MID-Tier Landmark (the kit's highest form-density piece) |
| **Size / mass** | 44 × 22 × 16 blocks · 905 cells · **54% authored forms** |
| **Arena verb** | Riveter Heavy escort fight — "the crush bays under the line" |
| **Anchor mode** | GORGE_SPAN — spans a slag canyon or two quarry benches |
| **Macro-site** | Standard REGION grid (11-chunk) placement |

### 5.1 Visual brief — three reads

- **160+ blocks out:** an elevated riveted ore-rail viaduct striding across a slag canyon —
  two battered cross-braced pylon towers with chamfered caps, a y14 trussed deck, sodium highbays
  over the line.
- **60 blocks:** the deck reads in parts — twin girder rails + grate bed + column posts every 5,
  slag spill crusted off the deck edge, `barred_vent_screen` side screens.
- **Underneath:** **crush bays between the pylons** — three corbel-arch chambers carrying
  `ore_crusher` / `thermal_smelter` / `ore_crusher` + conveyor runs out the back. The bays are
  the fought-over space (shade, headroom, machine cover).

### 5.2 Elevation profile

Canyon floor y0 → corbel-arch crush-bay crowns y6–8 → deck y14 → rail + highbay tops y22.
Deck width 16 (rail twin + walkway both sides); bay headroom 8 blocks.

### 5.3 Material mix

`riveted_hull_plate` 30%, `cast_concrete_brut` 25% (pylon bases, battered feet), `girder`-form
`weathered_iron` trusses 20%, `industrial_floor_grate` deck bed 10%, `slag_crust` spill +
`ash_soil` floor 10% (Class N/S trim), `highbay_sodium_panel` + `grid_lamp` 5%.

**Lighting mood:** sodium-orange over the line (voltage/thermal mix — the sodium panels are
light-15 fixtures); the crush bays sit in sodium spill-light with `grid_lamp` anchors at the
bay mouths. Night read: a lit bridge across a black canyon — a navigation landmark that also
guards its own dark underside.

### 5.4 Form authoring (why this piece is 54% forms — hold the standard)

Pylon towers: battered `slope_45` feet + `slope_corner` edges, `column` legs, `girder`
cross-bracing every 2, `chamfer_edge` caps. Deck: `girder` twin rails, `plate_quarter` edge
trims, `column` posts. Crush bays: `corbel_arch` chambers. Slag spill down the deck edge:
`slope_45` crust runs.

### 5.5 Sockets manifest (15 anchors — padY = canyon floor)

`ore_crusher` ×2, `thermal_smelter` ×1, `conveyor_belt` ×3, `capacitor_bank` ×1,
`grid_stepdown_pylon` ×1 (**ASSET GAP**), `slag_hound` ×1, `weld_hound` ×1,
`feral_automaton` ×1, `grid_lamp` ×4. All others exist in the roster.

---

## 6 · Batch-2 backlog (the remaining 19 — priority order)

| # | id | Stratum · tier | Size | Cells · forms | One-line read |
| --- | --- | --- | --- | --- | --- |
| 6 | `heliostat_relay_array` | S4 · MID | 28×24×28 | 4,545 · 6%* | three parabolic mirror frames on a stepped ceramic plinth, battery vault beneath |
| 7 | `intake_penstock_tower` | S1 · MID | 20×34×20 | 1,781 · 30% | octagonal surge tower, cedar-braced scaffolding rings, broken channel spill |
| 8 | `hydro_substation_bridge` | S1 · MID | 26×18×22 | 2,142 · 23% | brutalist control room cantilevered over a stream, pylon masts on the roof |
| 9 | `cryo_stepdown_bunker` | S2 · MID | 22×16×22 | 1,199 · 23% | armored substation, frozen-titanium blast doors punched out of a basalt face |
| 10 | `submerged_transit_tube` | S3 · MID | 36×10×10 | 408 · 22% | pressurized glass-and-rib corridor, dual airlocks, dead-lamp sections |
| 11 | `diving_bell_winch_rig` | S3 · MID | 18×38×18 | 340 · **80%** | lattice-mast crane gantry, cantilever jib, octagonal diving cage over the drop |
| 12 | `mag_rail_switch_tower` | S4 · MID | 16×40×16 | 341 · 26% | narrow sky-pylon, dual mag-rail lanes, three balconies, switch cabin crown |
| 13 | `basalt_loading_dock` | S2 · MICRO | 12×5×8 | 218 · 16% | hex-bench dock, frozen-titanium girder frame, slag spill piles |
| 14 | `ruptured_coolant_trench` | S2 · MICRO | 10×4×8 | 256 · 3%* | coolant race cut through basalt, bridging pipe runs, slag vents |
| 15 | `spillway_culvert_arch` | S1 · MICRO | 8×8×6 | 344 · 2%* | corbel-arch culvert through a mossed wall, grate floor, vine haunches |
| 16 | `vent_tap_manifold` | S3 · MICRO | 8×6×8 | 85 · 14% | vent-basalt pad, tapped manifold over a live vent |
| 17 | `charter_relay_shrine` | S1 · MICRO | 6×8×6 | 84 · 14% | river-cobble shrine, 4-post frame, tilted-slab roof, charter lamp |
| 18 | `ceramic_colonnade_stub` | S4 · MICRO | 8×10×8 | 81 · **100%** | free ceramic colonnade fragment, column forms + girder architrave |
| 19 | `sky_anchor_bollard` | S4 · MICRO | 6×8×6 | 59 · 17% | tether bollard: ceramic plinth, twin gimbal columns, girder cap |
| 20 | `sunken_bulkhead_rib` | S3 · MICRO | 6×8×6 | 68 · 12% | half-buried hull rib frame, silt bed, chamfered crown |
| 21 | `collapsed_sonar_pylon` | S3 · MICRO | 6×14×6 | 53 · 19% | sonar mast snapped at 45°, cross-braced legs |
| 22 | `gimbal_mirror_pylon` | S4 · MICRO | 6×16×6 | 48 · **98%** | single tracking mirror on a gimbal mast |
| 23 | `collapsed_gantry_leg` | S2 · MICRO | 6×12×6 | 58 · 29% | gantry leg with the boom snapped down at 45° |
| 24 | `broken_aqueduct_pier` | S1 · MICRO | 6×10×6 | 104 · 3%* | solitary pier, channel broken off at 45°, cedar brace |

\* pieces below 8% forms are pre-existing kit exports slated for form re-authoring pass 2
(the same battered-footing/cornice treatment the shipped landmarks got in the hotfix).

**Wildcards queued after Batch 2** (from the creative critique — briefs on request):
`excavator_09` (the walking 120 m bucket-wheel landmark), the Vertical World-Strut
(one continuous mag-rail shaft from Cloud Spire crown to Under-Shelf vault), and the
Under-Shelf mega-region pieces (CEILING_HANG / CAVERN_SUBTERRANEAN datum set).

---

## 7 · Cross-batch anchor-rig gap list (boxmodels the studio owes)

| Anchor | Type | Needed by |
| --- | --- | --- |
| `bramble_sentinel` | Tier-4 Apex boss rig | spillway_dam_drum (Act I finale) |
| `bathysphere_warden` | Tier-3 Lieutenant rig | bathysphere_vent_harvester |
| `conduit_eel` | Tier-1 mob rig | bathysphere_vent_harvester, transit tube, micro kits |
| `pressure_crab` | Tier-2 mob rig | bathysphere_vent_harvester, diving-bell rig |
| `prism_wraith` | Tier-2 mob rig | heliostat_crown_spire, relay arrays |
| `loom_knight` | Tier-2 mob rig | heliostat_crown_spire, switch towers |
| `mag_rail_climb` | route-marker rig (climb-face chevrons) | heliostat_crown_spire, switch towers |
| `grid_stepdown_pylon` | machine rig | crucible_kiln_gantry, viaduct depot, bunker |

Naming/versioning: `designbridge.boxmodel.v1`, registry key = file stem (`bramble_sentinel.json`
→ key `bramble_sentinel`); version suffixes `_v1.._v4` / `_2-2` are stripped by the engine's
importer. Every export batch ships a `MANIFEST.txt` + per-asset `materials.json` sidecar
(alias / texture / color) as in the BlockTypes/Bosses/Textures batches.
