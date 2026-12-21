# Machines — Power Grid — Design Notes

**Prompt:** 17  ·  **Folder:** `15_machines/<machine_id>/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


# 17 — Group A: Power Generation / Storage / Grid (13)
Shared framework + per-machine process canvas. Each `<machine_id>/index.html` launcher renders `_framework/index.html?machine=<id>` (per-prompt convention: shared app parameterized per machine — each machine has its own designed screen, screenshots, and this matrix).

| Machine ID | Screen title | Real type/hint | Notes | ★ Proposed binds |
|---|---|---|---|---|
| `capacitor_bank` | CAPACITOR BANK | GRID BUFFER · 40 W | Legacy ore slots hidden — nonsensical for a buffer. Proposal: keep watts in/out + gridRatio only. | — |
| `catenary_power_pylon` | CATENARY POWER PYLON | GRID RELAY · 0 W | Legacy FLOW/PRESSURE labels reinterpreted honestly as line load; proposed line-load metric in NOTES. | — |
| `dynamo_core` | DYNAMO CORE | FUEL-BURNING SOURCE · 180 W | Input slot filterTag says "ore" but real behavior is fuel — designed as FUEL INTAKE; fix documented. | — |
| `mach_aether_reactor` | AETHER REACTOR | CANONICAL CORE · TODO(BIBLE) | ★ Proposed binds: reactorOutput, containment. No fabricated fuel/recipe controls. | yes |
| `mach_battery_bank` | BATTERY BANK | CANONICAL STORAGE · 40 W | Distinct silhouette from capacitor_bank (modular rack vs canister bank). | — |
| `mach_hv_relay_transformer` | HV RELAY TRANSFORMER | CANONICAL RELAY · 0 W | Transformer hardware focus vs pylon span. ★ Proposed: lineLoad metric. | yes |
| `mach_optical_relay_solar` | OPTICAL RELAY SOLAR | CANONICAL SOURCE · TODO(BIBLE) | ★ Proposed bind: machine.solarIrradiance. No fake daylight % presented as live. | yes |
| `mach_steam_geothermal` | STEAM GEOTHERMAL BORE | CANONICAL SOURCE · TODO(BIBLE) | activeRecipeId dropdown inherited from template — hidden (nonsensical for a source); documented. | — |
| `mach_waterwheel_gen` | WATERWHEEL GENERATOR | CONSOLIDATED HYDRO SOURCE · W = HEAD × 45 | Flagship hydro machine. Head readout illustrative (from readable state). | — |
| `waterwheel_generator` | WATERWHEEL GENERATOR | LEGACY HYDRO UNIT | Legacy variant: brass/wood identity, family tag HYDRO // LEGACY shown in header fallback. | — |
| `waterwheel_gen` | WATERWHEEL GEN | LEGACY CAMP MICRO-HYDRO | Third hydro variant — compact camp turbine composition, not a copy-paste. | — |
| `camp_transformer_box` | CAMP TRANSFORMER BOX | RAIDER-CAMP SOURCE · MANUAL BREAKER | Breaker lever designed as powerOn-mapped control; ★ proposed explicit trip/reset action. | yes |
| `field_tether_stake` | FIELD TETHER STAKE | CONTAINMENT FIELD · PAIR TO FENCE SPAWNS | ★ Proposed binds: linkedStakeCount, fieldRadius. Teal/verdigris containment field. | yes |

## Per-machine states captured
RUNNING / NO POWER (dimmed + zeroed) / IDLE or BROWNOUT (warning-capable machines) / I/O PORTS drawer / HARDWARE drawer / recipe dropdown open (where real recipes exist) / hover+focus / reduced-motion noted. Screenshots at 1280×720, 1920×1080, 2560×1440, 3440×1440 + scale 80/140.

## Group gallery
`power_grid_gallery.html` + `.png` — side-by-side comparison proving distinct-yet-cohesive identities.
