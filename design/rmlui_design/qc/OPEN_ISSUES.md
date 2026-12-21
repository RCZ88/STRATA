# Open Issues

| # | Severity | Issue | Files | Resolution | Acceptance |
|---|---|---|---|---|---|
| 1 | Minor | ink-faint micro-labels ~3.9:1 (decorative micro-caps only) | tokens.css | raise to #66798A or restrict usage | WCAG re-check |
| 2 | Minor | Audio meters are sample animation | 07_settings_audio | real bus levels or static scale (aria-hidden) | runtime check |
| 3 | Minor | Drag ghost static in prototype | 11_inventory | pointer-follow at implementation | manual drag test |
| 4 | Minor | Machine motif SVGs need texture export | 15_machines/_framework | PNG @2x export or GL redraw | parity check |
| 5 | Minor | HUD verified on AI backdrops; re-verify in-engine on bright frames | 18_hud | in-engine QA pass | in-engine screenshot |
| 6 | Minor | Graphics preset maps illustrative | 05_settings_graphics | swap real GRAPHIC_PRESETS | unit test |
| 7 | Minor | Screenshot name mapping deviations documented | all | rename if strict parity needed | matrix re-check |
| 8 | Minor | Codex search intentionally omitted (no binding; concept only) | 14_codex | product decision | n/a |
| 9 | Minor | AI backdrop mocks show gradient banding when zoomed (upscaled 1344px sources) — dev mocks only; the live GL world replaces them at runtime | 00_design_system/assets/textures | swap in live-world frames or higher-res captures | visual check in-engine |

No Critical or Major issues open.
