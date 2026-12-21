# Machines — Logistics Defense Research — Design Notes

**Prompt:** 19  ·  **Folder:** `15_machines/<machine_id>/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


# 19 — Group C: Logistics / Defense / Lighting / Research (9)
Shared framework + per-machine process canvas. Each `<machine_id>/index.html` launcher renders `_framework/index.html?machine=<id>` (per-prompt convention: shared app parameterized per machine — each machine has its own designed screen, screenshots, and this matrix).

| Machine ID | Screen title | Real type/hint | Notes | ★ Proposed binds |
|---|---|---|---|---|
| `camp_sentry_turret` | CAMP SENTRY TURRET | ARMED DEFENSE · 120 W · 12 M ARC | Ore slot inherited from template — removed. ★ Proposed: target/ammo/range binds. | yes |
| `conveyor_belt` | CONVEYOR BELT | LOGISTICS LANE · 150 W | flowRateLs relabeled honestly as throughput (proposed bind). Fluid tanks hidden. | — |
| `floodlight_tower` | FLOODLIGHT TOWER | GRID LAMP · 90 W · LIGHT 15 | Dark on brownout. Legacy DRAW/OUTPUT watts shown. Ore slots removed. | — |
| `mach_assembler` | ASSEMBLER BAY | CANONICAL · TODO(BIBLE) | ★ Proposed recipe bindings. Honest NO ASSEMBLY PROGRAM state. | yes |
| `mach_floodlight_pylon` | FLOODLIGHT PYLON | CANONICAL GRID LAMP · 90 W · LIGHT 15 | Distinct multi-lamp mast composition vs legacy tower — not a reskin. | — |
| `mach_protocol_stash` | PROTOCOL STASH | SECURE VAULT · TODO(BIBLE) | ★ Proposed stash contents/access binds. LOCKED / STANDBY / ACCESS states driven by statusCode. | yes |
| `mach_research_terminal` | RESEARCH TERMINAL | LEDGER LINK · 20 W | Distinct from oscilloscope (database terminal vs bench scope). ★ Proposed tree binds. | yes |
| `mach_robotics_bay` | ROBOTICS BAY | CANONICAL FABRICATION · TODO(BIBLE) | Articulated arm + tool carousel identity vs assembler gantry. | yes |
| `oscilloscope_field_console` | OSCILLOSCOPE FIELD CONSOLE | RELAY LOGS · 20 W | ★ Proposed log list/playback binds. Dark console stays silent on NO POWER. | yes |

## Per-machine states captured
RUNNING / NO POWER (dimmed + zeroed) / IDLE or BROWNOUT (warning-capable machines) / I/O PORTS drawer / HARDWARE drawer / recipe dropdown open (where real recipes exist) / hover+focus / reduced-motion noted. Screenshots at 1280×720, 1920×1080, 2560×1440, 3440×1440 + scale 80/140.

## Group gallery
`logistics_defense_research_gallery.html` + `.png` — side-by-side comparison proving distinct-yet-cohesive identities.
