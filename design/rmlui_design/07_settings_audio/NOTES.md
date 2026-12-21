# Settings — AUDIO Tab — Design Notes

**Prompt:** 08  ·  **Folder:** `07_settings_audio/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Shares the shell
This tab renders inside `04_settings_shell/app.js` via `?tab=audio`; launcher in this folder selects the tab. All shell laws apply (staged changes, search, footer, dirty, modals, toasts).

## Hero — Field Mixer
4 channel strips (MASTER amber / SFX amber / AMBIENT teal / UI blue — labels always present, never color-only): 10-seg LED meter, large live % value, machined fader thumb, LIVE LED per channel. Muted state: value reads `MUTE` (red), meters drained, fill dimmed — matches real copy `MUTED (SLIDER SHOWS 0)` while row values persist. Transport strip: AUDIO TEST (`audio.test`, busy state + LAST DISPATCH updates to `ui_test_chime // UI BUS // 70%`), MUTE ALL toggle (`audio.mute`), `LAST DISPATCH: ui_valve_click // UI BUS // 70%` (`audio.lastDispatch`).

## All 5 rows (real)
masterGain 50 · sfxGain 100 · ambientGain 80 · uiGain 70 · uiTicks BOOL ON. Fader bank + rows stay synchronized (bank = theatrical control, rows = documented/default-aware controls; same staged values). Meters are SAMPLE animation in prototype — production: real bus levels or static calibration scale (aria-hidden).

## States
`default` `muted` `test` `searchempty` `reset` `hover` `reduced`.