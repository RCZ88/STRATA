# Token Audit

Source of truth: `ui_theme.json` (strata.ui.theme.v1 v2 port) -> `00_design_system/tokens.css`. No shipped token name renamed; additions namespaced.

## Preserved names (verbatim)
void/deep/base/surf/raise, brass/brass-hi, verdigris, amber/amber-deep, teal/teal-deep, blue/green/red/magenta, ink/ink-dim/ink-faint, ghost, hair/hair2/hairT, glass, rar0..rar4, lightLaw (powerArc/lumenCurrent/thermalHeat/abyssalCryo/gloomViolet), status (runningOk/warnFull/critJammed/kineticArmor/poiseBrass), kitChrome (focusRing/toggleOn/toggleOff/optionSelectedBg/optionSelectedText/inputFocusBg/toastBg/tooltipBg/scrollTrack/scrollThumb/veilTint/pressShade).

## Additions
glass-2/3, overlay-scrim/veil, ink-inverse/on-warm, dedicated disabled tokens, bevel-hi/lo, rarity frame classes r-g0..g4, hit targets, safe area, motion tokens, z-scale 0-80, type ramp, spacing sp-0..10.

All screens consume tokens.css + strata.css; layout-only styles reference tokens. RCSS: custom properties flattened at build (HANDOFF section 9).
