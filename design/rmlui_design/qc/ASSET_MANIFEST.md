# Asset Manifest

| Asset | Path | Source | License | RmlUi target |
|---|---|---|---|---|
| tokens.css / strata.css | 00_design_system/ | authored | project | flattened RCSS constants |
| icons.svg (90) | assets/icons/ | hand-crafted 24px/2px stroke | project | atlas PNG @1x/@2x 16/24/32/48 |
| items.svg (36) | assets/icons/ | generated from items.json paints | project | real ItemIcons atlas at build |
| grain/grid/hazard tiles | assets/textures/ | generated script | project | decorator textures |
| world backdrops x5 | assets/textures/ | AI-generated mocks | project-internal | none (dev-only, live world at build) |
| Fonts x11 TTF | assets/fonts/ | google/fonts OFL | OFL 1.1 | src/main/resources/fonts/ |
| machine motifs | inline SVG | authored | project | texture sheets or GL redraw |
| guide_data.js | 14_codex/ | verbatim from guide.json | repo | n/a |

Item icon substitution: prototype SVGs colored from items.json paintBase/paintAccent; implementation uses real ItemIcons/atlas/boxmodel renders; grammar identical.
