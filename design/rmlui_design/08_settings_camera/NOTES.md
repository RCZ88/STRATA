# Settings — CAMERA Tab — Design Notes

**Prompt:** 09  ·  **Folder:** `08_settings_camera/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Shares the shell
This tab renders inside `04_settings_shell/app.js` via `?tab=camera`; launcher in this folder selects the tab. All shell laws apply (staged changes, search, footer, dirty, modals, toasts).

## Projection hero (two diagrams, both value-driven)
FOV cone: pixel-scaled half-angle always fits card; degree readout 26px; marks TIGHT 55 — CANON 85 — WIDE 110; dashed center axis. Exposure: teal tone-response curve vs dashed amber 1.0× reference; readout `1.05×`. Diagrams aria-hidden — readouts carry the value.

## All 11 rows (real)
fov 55–110° def 85 · exposure 0.30–3.00× def 1.0 · feelShake/feelRoll/feelFovKick/feelBob/feelHitstop 0–150% def 100 · feelFlash 0–100% def 100 · tpDistance 2.0–5.0 m def 3.2 · tpShoulder 0.00–0.60 m def 0.32 · tpCombatZoom BOOL ON (pulls boom in 25%). Flash safety visually SET APART with eye icon + callout `Caps ONLY flashes + roll (strobe safety). Never reduces positional shake.` — exact help semantics preserved.

## States
`default` `fov` (105° wide cone) `searchempty` `reset` `hover` `reduced` (static diagrams).

## RmlUi mapping
Inline SVG works if the RmlUi build supports it; fallback = pre-rendered PNG frames per value bucket (10 frames) or RCSS shapes. Controller-driven transform updates, <0.4ms/frame budget.