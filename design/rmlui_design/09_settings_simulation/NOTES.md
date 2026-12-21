# Settings — SIMULATION Tab — Design Notes

**Prompt:** 10  ·  **Folder:** `09_settings_simulation/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Shares the shell
This tab renders inside `04_settings_shell/app.js` via `?tab=simulation`; launcher in this folder selects the tab. All shell laws apply (staged changes, search, footer, dirty, modals, toasts).

## Hero — chronometer governor
Left: 60-tick chrono dial, teal arc = staged timescale ÷ 200, center readout `100%`, scale labels 0.5×–2.0×. Right: freeze governor panel (IDLE → SIMULATION HELD amber active state, `World clock, mob brains and machines idle — the player stays live.`) + autosave ruler (save marks over 300s ruler, clearly ILLUSTRATIVE).

## All 3 rows (real)
timeScale 50/75/100/150/200% (applies live) · freezeTime BOOL · autosaveSec 30–300 s def 60 (help mentions Off/0 command — range starts at 30, contradiction noted for implementation honesty).

## States
`default` `freeze` `dirty` (150%) `searchempty` `reset` `hover` `reduced` (static dial).