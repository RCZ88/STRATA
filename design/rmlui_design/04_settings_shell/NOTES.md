# Settings Shell & Rows — Design Notes

**Prompt:** 05  ·  **Folder:** `04_settings_shell/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Architecture
Header (back `ESC` glyph · title `SYSTEM SETTINGS // <TAB>` · search 300px with `/` hint · dirty pill · close) / left nav rail 232px (6 tabs, Controls marked external with ▸) / scrollable content (max 1060px) / pinned footer (contextual hint · RESET DEFAULTS · REVERT · APPLY · CLOSE).

## Row anatomy
Grid `1fr / 360px`, min-height 64px: label + help (real registry copy) left; control right-aligned column. Controls: BOOL→toggle (ON/OFF text), NUMBER→slider (ticks, default tick at registry default, live mono readout, min/max labels), OPTION≤4→segmented, OPTION many/long→dropdown. Dirty: amber left rail + `MODIFIED` tag on label. Restart: blue `RESTART`/`RELOAD WORLD` badge (icon + label). Disabled: dedicated tokens + reason tooltip.

## Staged-change model (mirrors Screens.java)
edit → pending ≠ applied → dirty pill + footer APPLY/REVERT enable → APPLY commits (toast `SETTINGS APPLIED`) → REVERT discards (toast) → RESET opens confirm (`RESET ALL SETTINGS?`) → CLOSE with dirty opens `UNSAVED SETTING CHANGES` (APPLY & CLOSE / DISCARD / CANCEL — proposed actions `set.applyClose`/`set.discardClose` marked). Display tab overrides footer primary with TRY CANDIDATE MODE slot. Search filters across ALL tabs with match count + no-results empty state.

## QA states
`clean` `dirty` `custom` `pom` `search` `searchempty` `reset` `ddopen` `hover` `reduced`.

## RmlUi mapping
- `data-bind`: `set.search`, `set.dirty` + per-row `data-bind-value=id`, `:disabled`, classes `.is-dirty/.is-restart` from controller.
- Slider = custom control (RCSS track/thumb + drag events + keyboard arrows/Home/End); RmlUi widget styling is limited — custom decorator for thumb.
- Sticky section headers optional; scroll fade cue = gradient element.
- Dropdown inside scroll area: flag z-order/clip risk — implement as overlay doc or elevated layer.
