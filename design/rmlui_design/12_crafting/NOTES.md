# Crafting — Calibration & Schematics — Design Notes

**Prompt:** 13  ·  **Folder:** `12_crafting/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Composition
Left browser (490px): tag chips (ALL/BASICS/TOOLS/LIGHT/GRID/MACHINES/SPECIAL — real recipe.json tags), search, recipe rows (icon tile · name · station/era/×count · READY/MISSING state pill). Right workbench: blueprint header (framed output tile + name + state + station + era badges + desc, cartographic grid behind), INGREDIENTS — HAVE / NEED cards (real icons, tabular counts, ✓/▲ + deficit red), quantity stepper (− 1 +), output summary, CRAFT primary.

## Real data
30 recipes embedded from recipes.json with real ingredient counts, station, era, and descriptions (relay_pylon, field_tether_stake, floodlight_tower, arc_brazier, ore_crusher, thermal_smelter, blast_furnace, waterwheel_generator, dynamo_core, catenary_power_pylon, camp_sentry_turret, oscilloscope_field_console, mag_boots, arc_pike, breaker_maul, thermal/arc/lumen cells, tools…). HAVE values are SAMPLE pack contents (disclosed) so availability math is interactive.

## Interactions
`craft.select` (row click — selection rail + raised surface), `craft.make` (consumes, updates availability, toast `CRAFTED ×N`), tags `craft.tag.*`, search `craft.search` (no-results empty state `NO SCHEMATICS MATCH "…"`), qty multiplies needs + output; CRAFT disabled with visible reason `MISSING MATERIALS — CANNOT CRAFT`. Independent nested scroll areas verified hit-safe.

## States
`default` (Planks READY) · `missing` (Lantern — torch 0/1 red) · `tag` (MACHINES) · `search`/`searchempty` · `qty` (×3) · `crafted` (toast) · `none` (SELECT A RECIPE empty workbench).
