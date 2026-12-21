# Main Menu — Design Notes

**Prompt:** 03  ·  **Folder:** `02_main_menu/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Composition
Layout option 1 — left command column (472px) + open world vista. Directional scrim darkens left 40%, world breathes right. Corner meta top-right: slot/mode/cycle/coordinates (all real fields). Title lockup: custom wordmark with amber A, strata-bands + tagline, `SURVEY TERMINAL // BUILD 1.0.6`.

## Actions (real, from main_menu.json / Screens.java)
| Button | Action ID | Notes |
|---|---|---|
| CONTINUE (primary + save card) | `nav.continue` | Save card: mode SURVIVAL, playtime, seed AURELIA-88 (sample meta; bound at build) |
| NEW WORLD | `pause.new` | Opens seed modal (save-first semantics in copy) |
| SETTINGS | `nav.graphics` | |
| CONTROLS | `nav.controls` | |
| CODEX | `nav.codex` | |
| SAVE AND QUIT | `pause.savequit` | Quiet, below primary group |
| Seed modal: BEGIN SURVEY | proposed `world.begin` | Seed validation A–Z 0–9 - _ max 24; `confirm.yes/no` semantics if mapped |

## States
`default` (save exists) · `nosave` (Continue hidden, New World primary) · `newworld` (seed modal) · `seederror` (invalid chars) · `quit` (confirm) · `hover` · `focus` · `pressed` · `reduced`. Save card fields are SAMPLE — disclosed; main_menu.json has no live bindings.

## Interaction spec
Up/Down wrap, Enter activate, Esc back/focus-quit, focus starts on CONTINUE. Hover 90ms, panel enter 220ms ease-out, backdrop drift 48s (reduced-motion stops). Audio cues: `ui_tick_soft` on move, `ui_valve_click` on activate (motion tokens from ui_theme.json).

## RmlUi mapping
- Wordmark ships as SVG/PNG @2x asset (generator: this HTML render or the strata-bands + Chakra lockup rebuilt as vector).
- Seed input: RmlUi text field — caret/selection/IME per platform; validation classes `is-error`.
- Modal focus trap + Esc; scrim blocks pointer; dropdown-free page.
