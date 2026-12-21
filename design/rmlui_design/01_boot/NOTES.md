# Boot / Loading Overlay — Design Notes

**Prompt:** 02  ·  **Folder:** `01_boot/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Anatomy (1920×1080)
- Brand lockup lower-left: `STRATA` 88px Chakra Petch Bold, tracking 0.30em, amber "A" accent; strata-bands motif 92px + `THE LIVING GRID` 0.52em tracked; build microline `SURVEY TERMINAL // BUILD 1.0.6 · AURELIA-IX`.
- Instrument lower-right (560px): 6-stage rail (done=teal LED, active=amber pulse 2s, pending=ghost), ruled progress bar with 16 ticks + amber energy pulse, 34px tabular % readout, stage detail line, telemetry strip (GL 4.5 // RMLUI 6 · AGX TONE MAP · DO NOT POWER DOWN).
- Slow-load note (appears after threshold): `STILL WORKING — SHADER COMPILATION CAN TAKE A MOMENT ON FIRST LAUNCH`.
- Error state: centered service-hatch modal `BOOT INTERRUPTED`, human summary + mono diagnostic block (GLX_ERROR), RETRY primary / QUIT quiet.
- Handoff: 280ms strata-bands sweep (clip-path inset 0→50%), no blank frame.

## States (prototype `?state=`)
`early` (8%, stage 0) · `mid` (55%, stage 2) · `near` (92%, stage 5) · `slow` (46% + note) · `error` · `handoff` (sweep frame) · `reduced=1`.

## Bindings (proposed data model — implementation finalizes)
`boot.progress` (0..1, interpolated, never backwards), `boot.stageLabel`, `boot.stageDetail`, `boot.stageStates[6]` (pending/active/done), `boot.error` (title/summary/detail), `boot.version`. Stage names derived from real startup order (renderer → shaders → assets → grid network → RmlUi rig → world). Sample build string stands in for Main's version.

## RmlUi mapping
- Grain/grid/scanline = tileable texture decorators (assets included). Ambient drift = background-position animation or render-interface shader; reduced-motion stops it.
- Progress rule = element ticks + width-driven fill (cheap), pulse = texture/gradient element moved by transform.
- Boot overlay must draw before first GL frame — clear color = `void #06090C` so no white flash; overlay itself can be an early RmlUi document.
