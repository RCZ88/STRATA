# Machines — Processing Thermal Fluid — Design Notes

**Prompt:** 18  ·  **Folder:** `15_machines/<machine_id>/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


# 18 — Group B: Thermal / Processing / Fluid / Drilling (10)
Shared framework + per-machine process canvas. Each `<machine_id>/index.html` launcher renders `_framework/index.html?machine=<id>` (per-prompt convention: shared app parameterized per machine — each machine has its own designed screen, screenshots, and this matrix).

| Machine ID | Screen title | Real type/hint | Notes | ★ Proposed binds |
|---|---|---|---|---|
| `arc_brazier` | ARC BRAZIER | GRID LAMP · 60 W · LIGHT 13 | Legacy ore slots nonsensical for a lamp — removed; energy/temp/ports only. | — |
| `arc_calibration_lathe` | ARC CALIBRATION LATHE | GEAR FORGE · 240 W | Calibration keys are in-world game controls (Keybinds), not fake buttons. | — |
| `blast_furnace` | BLAST FURNACE | HEAVY ALLOY SMELTING · 420 W | Real recipes from machines.json (150/150/160/220 ticks). | — |
| `fluid_pump_refinery` | FLUID PUMP REFINERY | LEGACY REFINERY PUMP | Framework exemplar. Recipes illustrative (machines.json has no refinery recipes yet). | — |
| `mach_blast_furnace` | BLAST FURNACE MK II | CANONICAL HEAVY SMELTING · 420 W | Grand monolith composition distinct from legacy blast_furnace. | — |
| `mach_fluid_pump_refinery` | REFINERY PUMP MK II | CANONICAL REFINERY · TODO(BIBLE) | Honest standby state — recipe/watt bindings pending the bible pass. | — |
| `mach_jaw_crusher` | JAW CRUSHER | CANONICAL CRUSHER · 240 W | Real recipes (60/60/40/80 ticks). Heavy jaw identity vs compact rollers. | — |
| `mach_rotary_drill` | ROTARY DRILL | CANONICAL RIG · TODO(BIBLE) | ★ Proposed binds: drillDepth, drillTarget, power draw. Dropdown hidden (inherited template). | yes |
| `ore_crusher` | ORE CRUSHER | LEGACY CRUSHER · 240 W | Legacy compact crusher vs canonical heavy jaw — different composition. | — |
| `thermal_smelter` | THERMAL SMELTER | INDUCTION SMELTING · 480 W | Electric coil / clean lab feel vs brick blast furnace. 6 real recipes. | — |

## Per-machine states captured
RUNNING / NO POWER (dimmed + zeroed) / IDLE or BROWNOUT (warning-capable machines) / I/O PORTS drawer / HARDWARE drawer / recipe dropdown open (where real recipes exist) / hover+focus / reduced-motion noted. Screenshots at 1280×720, 1920×1080, 2560×1440, 3440×1440 + scale 80/140.

## Group gallery
`processing_thermal_fluid_gallery.html` + `.png` — side-by-side comparison proving distinct-yet-cohesive identities.
