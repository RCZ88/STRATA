# Pause Menu — Design Notes

**Prompt:** 04  ·  **Folder:** `03_pause/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Composition
Left-anchored instrument panel (480px) + floating status card (320px, lower-right over world). Backdrop: world at brightness .5, veil + radial vignette + grain. Panel header: strata-bands lockup row, `PAUSED` 42px with amber S, LED + `SURVEY SUSPENDED // WORLD CLOCK HELD`.

## All 8 actions (real, from pause.json / Screens.java)
CONTINUE `nav.continue` (primary, Esc hint) · SETTINGS `nav.graphics` · CONTROLS `nav.controls` · PERFORMANCE DIAGNOSTICS `pause.diagnostics` · CODEX `nav.codex` · SAVE WORLD `pause.save` (trailing state SYNCED/UNSAVED/SAVING/FAILED) · MAIN MENU `nav.mainMenu` (confirm on unsaved) · SAVE AND QUIT `pause.savequit`.

## Status card (right)
`pause.saveStatus` state machine: SAVED — 2 MIN AGO (ok) / UNSAVED CHANGES (amber) / SAVING… (teal spinner) / SAVE FAILED — CHECK DISK (red). World/mode/grid real fields. Key hints as keycap chips: `[E] INVENTORY WORKSPACE`, `[ESC] RESUME`, gamepad connected line.

## States
`default` · `unsaved` · `saving` (busy, double-fire blocked) · `saveerror` · `toast` (WORLD SAVED) · `confirm` (RETURN TO MAIN MENU?) · `hover` · `focus` · `reduced`. Exit ≤120ms so resume feels instant; Esc layering: modal → menu.

## RmlUi mapping
- Scrim/vignette = RCSS gradient layers + grain texture decorator; optional FBO blur if render path allows (fallback documented).
- Spinner = CSS class-driven rotation or controller-driven frame.
- Z-order: pause panel < confirm modal < toast. Click-through blocked: scrim consumes clicks, never resumes.
