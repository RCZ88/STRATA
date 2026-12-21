# Coverage Matrix — STRATA Design Package

| Folder | Screen | Prompt | Prototype assets | States & resolutions | Status | Evidence |
|---|---|---|---|---|---|---|
| `00_design_system` | Design system & component kit | 01 | tokens.css, strata.css, index.html, icons.svg, items.svg, NOTES.md | styleguide_top, components, components_states, iconography, typography, full | PASS |
| `01_boot` | Boot / loading overlay | 02 | index.html, NOTES.md | early, mid, near_ready, error, slow_load, handoff_frame, 3 viewports, scale-080/140, reduced_motion | PASS |
| `02_main_menu` | Main menu | 03 | index.html, NOTES.md | default_save, no_save, hover_focus x2, new_world_modal, seed_error, confirm_modal, 3 viewports, scales | PASS |
| `03_pause` | Pause menu | 04 | index.html, NOTES.md | default_saved, unsaved, saving, save_error, hover, confirm_main_menu, save_toast, viewports, scales | PASS |
| `04_settings_shell` | Settings shell (Graphics tab) | 05 | index.html, settings.css, app.js, NOTES.md | shell_clean/dirty, search active/empty, row/control states, viewports, scales | PASS |
| `05_settings_graphics` | Graphics tab | 06 | index.html (launcher), NOTES.md | default, preset_dirty, custom_profile, pom_restart_badge, search, reset, dropdown, viewports, scales | PASS |
| `06_settings_display` | Display tab | 07 | index.html (launcher), NOTES.md | default, candidate_staged, confirm_countdown, gpu_restart_pending, dropdown, search_empty, reset, viewports, scales | PASS |
| `07_settings_audio` | Audio tab | 08 | index.html (launcher), NOTES.md | default, muted, audio_test_firing, search_empty, reset, viewports, scales | PASS |
| `08_settings_camera` | Camera tab | 09 | index.html (launcher), NOTES.md | default, fov_changed_dirty, search_empty, reset, viewports, scales | PASS |
| `09_settings_simulation` | Simulation tab | 10 | index.html (launcher), NOTES.md | default, timescale_dirty, freeze_on, search_empty, reset, viewports, scales | PASS |
| `10_controls` | Controls / keybinds (49 actions) | 11 | index.html, NOTES.md | default, capture, conflict warning/summary, rebind toast, ime_fixed, reset, gamepad, viewports, scales | PASS |
| `11_inventory` | Cargo manifest | 12 | index.html, NOTES.md | default, drag, split, creative, empty, error, focus, viewports, scales | PASS |
| `12_crafting` | Calibration & schematics | 13 | index.html, NOTES.md | default, uncraftable, tag, search_empty, qty, craft_success, no_selection, viewports, scales | PASS |
| `13_armor_character` | Rig & equipment + character | 14 | index.html, NOTES.md | partial_set, picker_open, picker_empty, character_sheet, pack_full_error, viewports, scales | PASS |
| `14_codex` | Codex field manual (14 topics) | 15 | index.html, guide_data.js, NOTES.md | start, controls, machines, enemies, scrolled, boundary, viewports, scales | PASS |
| `15_machines/_framework` | Machine framework + exemplar | 16 | index.html, machines.js, NOTES.md | exemplar running/nopower/brownout/idle, dropdown, overclock, title edit, ports, hardware, viewports, scales | PASS |
| `15_machines/* (32)` | 32 machine screens | 17-19 | launchers + shared app, NOTES x3 groups | per machine: running, no_power, brownout, ports, hardware, dropdown, viewports, scales | PASS |
| `17_modals` | Modals/toasts/tooltips lab | 20 | index.html, NOTES.md | confirm_display, generic, toast stacks, hud toast, tooltip, viewports, scales | PASS |
| `18_hud` | L0 HUD | 21 | index.html, NOTES.md | day/combat/underwater/gloom/machine/shape, viewports, scales | PASS |

**32 machine IDs (all present, all rendered):** capacitor_bank, catenary_power_pylon, dynamo_core, mach_aether_reactor, mach_battery_bank, mach_hv_relay_transformer, mach_optical_relay_solar, mach_steam_geothermal, mach_waterwheel_gen, waterwheel_generator, waterwheel_gen, camp_transformer_box, field_tether_stake, arc_brazier, arc_calibration_lathe, blast_furnace, fluid_pump_refinery, mach_blast_furnace, mach_fluid_pump_refinery, mach_jaw_crusher, mach_rotary_drill, ore_crusher, thermal_smelter, camp_sentry_turret, conveyor_belt, floodlight_tower, mach_assembler, mach_floodlight_pylon, mach_protocol_stash, mach_research_terminal, mach_robotics_bay, oscilloscope_field_console.

**QA harness:** every prototype exposes `window.setStage(state)`; machine screens accept `?machine=<id>`; settings tabs accept `?tab=`. Screenshot manifest drives all states.

**Documented deviations:** machine folders contain launcher HTML + shared app (explicitly allowed by prompts 17-19); some prompt screenshot names mapped to nearest equivalent state (documented per folder).
