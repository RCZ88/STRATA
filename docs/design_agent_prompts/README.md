# STRATA — RmlUi 6 Design Agent Prompt Pack

This folder contains the **design-phase prompts** for the RmlUi 6 UI overhaul. They are written for a **designing agent** (a UI/UX + frontend/game-UI specialist with browser/screenshot/vision capability) whose job is to produce **actual, rendered high-fidelity designs** — HTML/CSS prototypes, state galleries, screenshots, tokens, and an implementation handoff spec — before the implementation agent writes RmlUi/Java code.

The implementation prompt lives separately at `docs/RMLUI_REBUILD_PROMPT.md`.

## How to use

1. Give the designing agent `00_MASTER_DESIGN_AGENT_BRIEF.md` **first** (always, for every task).
2. Give it `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md` **once** to establish tokens, typography, components, icons and motion. Do not design individual screens before the design system exists.
3. Then assign **one page prompt at a time** (or a small cluster). Each prompt assumes the agent has read 00 + 01 and the skill files they reference.
4. After each page, require the agent to **render and inspect real screenshots**, self-critique, and iterate before reporting done.
5. After all pages are designed, run `22_DESIGN_HANDOFF_AND_QC.md` for the final cross-screen QA, handoff pack, and RML/RCSS mapping.

## Files

| # | File | Scope |
|---|---|---|
| 00 | `00_MASTER_DESIGN_AGENT_BRIEF.md` | Role, art direction, skills, repo context, game-UI UX law, output format, workflow, quality bar |
| 01 | `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md` | Tokens, typography, color, spacing, depth, motion, iconography, component kit, states, accessibility |
| 02 | `02_BOOT_AND_LOADING.md` | Boot/loading overlay, shader/asset progress, handoff into main menu |
| 03 | `03_MAIN_MENU.md` | Title lockup, live world backdrop, main nav, seed/new world, version strip |
| 04 | `04_PAUSE_MENU.md` | Pause panel, status strip, save/diagnostics/codex actions, resume affordances |
| 05 | `05_SETTINGS_SHELL_AND_ROWS.md` | Settings shell, nav, search, staged apply/revert bar, setting row anatomy, control states |
| 06 | `06_SETTINGS_GRAPHICS.md` | Graphics tab: 13 graphics settings + presets + restart badges |
| 07 | `07_SETTINGS_DISPLAY.md` | Display tab: window/resolution/refresh/monitor/UI scale/frame cap/vsync + GPU four-facts + 12s confirm |
| 08 | `08_SETTINGS_AUDIO.md` | Audio tab: live faders, mute, audio test, last dispatch |
| 09 | `09_SETTINGS_CAMERA.md` | Camera tab: FOV/exposure/combat feel/accessibility/photosensitivity/third person |
| 10 | `10_SETTINGS_SIMULATION.md` | Simulation tab: time scale, autosave cadence |
| 11 | `11_CONTROLS_KEYBINDS.md` | Controls/keybind page: 49 actions, conflict detection, rebind capture modal, gamepad glyphs |
| 12 | `12_INVENTORY.md` | Cargo manifest: 6×6 pack + 9 hotbar, item analysis, search/categories, drag/drop/split/salvage/catalog |
| 13 | `13_CRAFTING.md` | Calibration & schematics: recipe list/tags/search, selected recipe detail, ingredients, craft state |
| 14 | `14_ARMOR_CHARACTER_EQUIPMENT.md` | Rig & equipment: paperdoll, 4 armor slots, picker modal, compare, character/vitals |
| 15 | `15_CODEX_GUIDE.md` | Codex/guide: 14 topics, rich entries (headers, paragraphs, key chips, item/machine cards, mob cards) |
| 16 | `16_MACHINE_UI_FRAMEWORK.md` | Shared machine screen framework: split pane, header, power/status, gauges, process canvas, drawers, ports, inventory pane |
| 17 | `17_MACHINES_POWER_GRID.md` | Machine group A: 13 power generation/storage/grid machines |
| 18 | `18_MACHINES_PROCESSING_THERMAL_FLUID.md` | Machine group B: 10 thermal/processing/fluid/drilling machines |
| 19 | `19_MACHINES_LOGISTICS_DEFENSE_LIGHTING_RESEARCH.md` | Machine group C: 9 logistics/defense/lighting/research/tech machines |
| 20 | `20_MODALS_TOASTS_TOOLTIPS.md` | Shared overlay layer: confirm/display-countdown/reset/discard modals, toast & notification systems, tooltips (hover+focus), rich item analysis card, proposed context menu |
| 21 | `21_HUD_IN_WORLD.md` | L0 in-game HUD: hotbar, vitals, A7 status/light/water/damage instruments, boss HUD, compass/quest/save/visor, prompts, shape strip, radio subtitles, tide/rewind banners, accessibility/CVD/reduced-motion |
| 22 | `22_DESIGN_HANDOFF_AND_QC.md` | Cross-screen coverage/visual/token/component/accessibility/truthfulness QA, binding-action matrix, data-contract changes, asset manifest, RML/RCSS mapping, `design/rmlui/HANDOFF.md` package |

## Output convention

The designing agent writes all design artifacts under:

```text
design/rmlui/
  00_design_system/       tokens.css, components.html, design_system.md, screenshots/
  01_boot/
  02_main_menu/
  03_pause/
  04_settings_shell/
  05_settings_graphics/
  06_settings_display/
  07_settings_audio/
  08_settings_camera/
  09_settings_simulation/
  10_controls/
  11_inventory/
  12_crafting/
  13_armor_character/
  14_codex/
  15_machines/
    _framework/                (prompt 16: shared machine framework + exemplar)
    <machine_id>/              (prompts 17–19: 32 per-machine folders)
    power_grid_gallery.*       (group comparison galleries, PNG + HTML)
    processing_thermal_fluid_gallery.*
    logistics_defense_research_gallery.*
  17_modals/
  18_hud/
  qc/                          (prompt 22 audit files + contact sheets)
  HANDOFF.md                   (prompt 22 final implementation entry point)
  README.md                    (optional design-package map)
```

Each page folder must contain: `index.html` (high-fidelity prototype), `styles.css`, optional `app.js` (only for state toggling/preview), `assets/`, `screenshots/` (at required resolutions and states), and `NOTES.md` (anatomy, measurements, states, motion, RmlUi/RCSS mapping, bindings/actions, icon manifests, open questions). Prompt 22 consolidates and verifies the whole tree before implementation begins.
