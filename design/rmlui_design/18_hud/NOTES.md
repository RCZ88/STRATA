# HUD — L0 In-World Instruments — Design Notes

**Prompt:** 21  ·  **Folder:** `18_hud/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Zones (real elements from Hud.java / HudA7Controller)
- **Top-center stack (priority):** compass tape 348px (15° ticks, N/E/S/W, center amber tick, boss/arena marker FORGE 84M ^ clamped) → Light Law badge (LIT ≥ 12 luminous / LUX mid / GLOOM ≤ 7 violet; 2.0s strip arc when gloom-strip active) → tide banner (telegraph/active hazard stripes, pulse ≤0.9Hz) → HUD toast (2.6s) → victory banner.
- **Center:** reticle crosshair + dot; machine prompt `[E] OPEN … — RIGHT-CLICK TO OPERATE` (+30px); machine status chip (5 codes: OUTPUT FULL/LOW VOLTAGE/FEED EMPTY/OVERHEAT/CLICK TO OPERATE, icon+label); damage arcs (camera-relative, 400ms decay).
- **Bottom-center choreography (slots above hotbar):** boss HUD (name/HP 46%/poise/locator BOSS 37M ^ pulsing bearing) → rewind bar → radio subtitle (`[RADIO] KAELEN VOSS: …` 62% wrap) → shape strip (12 forms + legend + lock warn) → selected item name (1.6s) → hotbar (law: slot 60px @1080p, 9 slots, sel bracket, counts, +2, durability).
- **Bottom-left:** vitals plate (HEALTH n/20 with lag trail, STAMINA, POISE, RIG CHARGE pips, conditional O2 BREATH) + 6 status glyphs on A7 anchors (WET/BURNING/SHOCKED/STAGGERED/GLOOMED/DIMMED — shapes distinct under greyscale; live mask currently only emits DIMMED — honesty flagged).
- **Right column:** save chip → stratum badge → quest tracker (collapsed J / expanded) → visor + telemetry.
- **Water cluster (A7 anchors):** O2 270° dial (band color/stroke: teal >50 / amber ≤50 / orange ≤25 / red ≤10, tabular N.Ns, threshold ticks), DEPTH panel (amber >20m), CURRENT compass needle, PRESSURE bezel (cool steel/violet, corner ticks, label moved off hotbar — collision resolved).

## Presets
`day` · `combat` (boss, low-HP heartbeat vignette, arcs, radio) · `underwater` (dial critical red, depth, bezel) · `gloom` (tide banner active, GLOOM badge, toast) · `machine` (prompt + status chip) · `shape`.

## L0 contract
No focus stealing, no input consumption, quest collapse via gameplay key J. Zero per-frame allocation: dirty-mask updates, tabular digits via fixed cells; all values from real snapshot fields (F_HP, F_STAMINA, F_O2, statusMask, lightLevel, gloomStripProgress01, nightDebt.tidePhase, saveStatusLine, bossHudGate…). Sample values disclosed.

## RmlUi/GL hybrid (recommended)
GL/command-ring: arcs, gauges, water cluster, damage ring, vignettes, droplets/bubbles. Optional RmlUi overlay docs for hotbar/vitals/compass/quest/subtitles IF zero-alloc budget holds; else stay GL-drawn with these designs as the spec. Icon/asset manifest: reticle, 6 glyphs, light badge shapes, 5 machine codes, hotbar frame, element glyphs, bearing arrow, hazard pattern.
