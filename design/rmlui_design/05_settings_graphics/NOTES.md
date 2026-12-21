# Settings — GRAPHICS Tab — Design Notes

**Prompt:** 06  ·  **Folder:** `05_settings_graphics/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Shares the shell
This tab renders inside `04_settings_shell/app.js` via `?tab=graphics`; launcher in this folder selects the tab. All shell laws apply (staged changes, search, footer, dirty, modals, toasts).

## Hero — Master Profile
4 preset cards (LOW/MEDIUM/HIGH/ULTRA) with real tier descriptions; `CUSTOM` state appears as amber dashed note when rows differ (`Individual rows differ from the last preset.`). Pipeline strip (SHADOWS → VOXEL GI → SSR+AO → BLOOM·SHARPEN → UPSCALE %) reflects current staged values; informational, aria-hidden.

## All 13 rows (exact SettingsRegistry labels/defaults/ranges/help)
qualityTier OPTION low/medium/high/ultra/custom · renderScale 50–100% · shadowQuality OFF/LOW 1024/HIGH 2048/ULTRA 4096 · voxelGiQuality OFF/STANDARD/HIGH · bloomQuality OFF/STANDARD/HIGH · bloomIntensity 0–200% · ssr BOOL ON · gtao BOOL ON · taa BOOL ON · sharpenStrength 0–200% · pom BOOL OFF **+ RELOAD WORLD badge** · fog BOOL ON · vignette BOOL ON. Groups: PROFILE / RESOLUTION & PERFORMANCE / LIGHT & SHADOWS / POST-PROCESSING & IMAGE / DEPTH DETAIL.

## States
`default` (MEDIUM, clean) · `dirty` (HIGH preset staged) · `custom` (bloom 140% after preset) · `pom` (restart badge + tooltip `Requires a world reload to rebuild tile depth maps`) · `search` (7 matches) · `searchempty` · `reset` · `ddopen` · `hover` · `reduced`. Preset maps are ILLUSTRATIVE values consistent with registry options (real preset tables live in Settings.GRAPHIC_PRESETS).