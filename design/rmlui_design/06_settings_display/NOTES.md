# Settings — DISPLAY Tab — Design Notes

**Prompt:** 07  ·  **Folder:** `06_settings_display/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Shares the shell
This tab renders inside `04_settings_shell/app.js` via `?tab=display`; launcher in this folder selects the tab. All shell laws apply (staged changes, search, footer, dirty, modals, toasts).

## Hero — CURRENT DISPLAY module
Monitor schematic (mode/res/refresh/UI), monitor inventory line (sample), GPU four facts as separate labelled cards: SAVED PREFERENCE (config file) / DRIVER AVAILABILITY (nvidia-smi) / DETECTED ADAPTERS (enumeration) / ACTIVE RENDERER (glGetString GL_RENDERER) — never conflated, each with one-line meaning. Dynamic lists (res/refresh/monitor/GPU) are SAMPLE — disclosed.

## Candidate flow (the centerpiece)
Staging mode/res/refresh shows dashed amber candidate bar: `CANDIDATE ▸ FULLSCREEN · 2560×1440 · 165 HZ` + `TRY CANDIDATE MODE` (`set.applyDisplay`) + `You will have 12 seconds to keep or revert.` Confirm modal: title + candidate line + 12s ring (dashoffset animated) + numeric seconds + `KEEP` (`confirm.keep`) / `REVERT` (`confirm.revert`), critical red ≤3s, timeout auto-restores + toast `UNCHANGED — PREVIOUS MODE RESTORED`. GPU restart pending: banner + `APPLY & RESTART (SAVES WORLD FIRST)` (`gpu.restartNow`) + confirm.

## All 8 rows (real)
mode windowed/borderless/fullscreen · resolution (list) · refresh (list) · monitor · uiScale 100–200% (help: 125% laptops / 200% TV) · frameCap 30–240 FPS (help `0 = uncapped` — registry min is 30; contradiction flagged for implementation) · vsync BOOL OFF · gpuMode auto/integrated/nvidia (RESTART badge, help: driver chosen before game starts).

## States
`default` `candidate` `countdown` `restartpending` `ddopen` `searchempty` `reset` `hover` `reduced`.