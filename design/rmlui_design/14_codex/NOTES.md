# Codex — Field Manual — Design Notes

**Prompt:** 15  ·  **Folder:** `14_codex/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Composition
Left rail (292px): 14 real topics (icons derived per topic semantics) with active amber rail, count `01 / 14`, footer key hints. Reader: chapter marker `FIELD MANUAL // TOPIC NN`, 30px title, entry count, 78ch centered measure, sticky PREV/NEXT footer. NO search input (not in the data model — omitted rather than faked; proposed search documented as concept only).

## Entry rendering (real guide.json content, all 14 topics embedded verbatim in guide_data.js)
- `h` section headers with brass rule · `p` 15px/1.68 warm ink paragraphs
- `keys` keybind cards: label + live keycap chips (defaults; production reads current Keybinds)
- `card` item/machine plates: icon tile + title + desc + stat chips (CATEGORY: CORE, STACK: 8…)
- `mob` bestiary cards: initials badge per GuideData rules (BOSS amber B, ELITE red initials, WILDLIFE green, DARK gloom-violet, default lumen) + tag chip + HP/DMG/POISE mono stats
- `gap` rhythm spacers

## States
`default` (GETTING STARTED) · `controls` (keys cards) · `machines` (10-card grid) · `enemies` (12-mob bestiary) · `scrolled` (GPU topic mid-scroll) · `last` (NEXT disabled boundary). Consecutive cards flow into responsive grids; topic switch resets scroll to top.

## RmlUi mapping
`codex.entries` list with per-kind conditional visibility (`item.isHeader/isPara/isKeys/isCard/isMob/isGap`); entry templates map to the classes above. Text wrapping: RCSS lacks hyphenation — long words break via character wrap fallback. Wheel routing per pane; custom scrollbars.
