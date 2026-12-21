# STRATA — RmlUi 6 Design Package

**Direction:** FIELD SURVEY // LIVING GRID — ruined solarpunk industrial field instrumentation.
Glass-and-ink panels over a live voxel world · brass hairlines · machined chamfers · survey brackets · strata bands · tabular telemetry · Chakra Petch / Barlow / IBM Plex Mono.

## Map
| Folder | Screen | Prompt |
|---|---|---|
| `00_design_system/` | tokens + components + style guide | 01 |
| `01_boot/` | boot / loading overlay | 02 |
| `02_main_menu/` | main menu | 03 |
| `03_pause/` | pause menu | 04 |
| `04_settings_shell/` | settings shell + shared app | 05 |
| `05..09_settings_*/` | graphics / display / audio / camera / simulation tabs | 06–10 |
| `10_controls/` | controls & keybinds (49 actions) | 11 |
| `11_inventory/` | cargo manifest | 12 |
| `12_crafting/` | calibration & schematics | 13 |
| `13_armor_character/` | rig & equipment + character sheet | 14 |
| `14_codex/` | field manual (14 topics, real content) | 15 |
| `15_machines/_framework/` | shared machine workspace + exemplar | 16 |
| `15_machines/<machine_id>/` | 32 machine screens (launchers → shared app) | 17–19 |
| `17_modals/` | modals / toasts / tooltips / context menu lab | 20 |
| `18_hud/` | L0 in-world HUD | 21 |
| `qc/` | audits + contact sheets | 22 |
| `HANDOFF.md` | implementation entry point | 22 |

## Viewing
Open any `index.html` in a browser (Chromium recommended). Machine screens accept `?machine=<id>&state=<qa-state>`; screens accept `?state=`; settings tabs accept `?tab=`. Screenshots in each `screenshots/` folder.

## QA state harness
Every prototype exposes `window.setStage(state)` used by the screenshot manifest; states are listed in each NOTES.md.
