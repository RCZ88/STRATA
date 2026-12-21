# Accessibility QA

## Contrast (AA)
ink on surf 12.4:1 PASS - ink-dim on surf 6.9:1 PASS - amber on void 10.1:1 PASS - teal on void 9.6:1 PASS - red on void 6.1:1 PASS - ink-on-warm on amber 8.9:1 PASS. ink-faint (3.9:1) restricted to decorative micro-caps (flagged, OPEN_ISSUES #1). Disabled tokens paired with reason tooltips.

## Non-color status
Every pill: LED + icon + uppercase label. Hazards: icon + label + value. Machine states: icon + text. Rarity: frame + tooltip + glow. 6 status glyphs shape-distinct under greyscale/CVD. Water bands: stroke width + color + numeric. Damage arcs positional.

## Focus
2px amber ring + glow everywhere; visible over dark panels and world; modal focus traps; focus starts on primary action.

## Motion & photosensitivity
Ambient loops <=1Hz low amplitude; no >3Hz strobe; reduced-motion zeroes ambient, keeps directional damage; flash-safety copy exact (caps only flashes+roll).

## Scale & expansion
80/140% UI scale captured per screen; +30% string growth tested via long real strings; nothing clips (residuals in OPEN_ISSUES).
