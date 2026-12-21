# Design System & Component Kit — Design Notes

**Prompt:** 01  ·  **Folder:** `00_design_system/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Deliverables
- `tokens.css` — full token system (surfaces, glass ladder, brass hairlines, ink, rarity g0–g4, light-law, status, states, type scale, spacing, radii/chamfer, elevation, motion, z-index, hit targets, safe area). Token NAMES preserve `ui_theme.json` vocabulary (`void…raise`, `amber`, `teal`, `rar0..rar4`, `focusRing`, `toggleOn/Off`, `optionSelectedBg/Text`, `scrollTrack/Thumb`, `veilTint`…).
- `strata.css` — component library, 10 families: panels (base/glass/elevated/framed+brackets/inset/callout), buttons (primary/secondary/ghost/quiet/danger/icon/menu-list), navigation (navitem rail/segmented/chips/F-keys), forms (toggle/slider with ticks+default mark+readout/segmented/dropdown/input), rows (settings row with dirty marker + restart badge, keybind row, keycaps), data (metrics, status pills with LED icon+label, progress, heat bar, fluid tank, radial, durability), feedback (tooltip with facts grid, toast stack, HUD toast, modal, scrim, empty, skeleton, scrollbar), item slots (rarity frames, count, durability, enhancement +N, selection, drag states), machine controls (editable title, mono badge, process arrow, port configurator, status pills), chrome (topbar, footer, brackets, version strip).
- `index.html` — interactive style guide: surfaces, typography ramp, icon grid (90 UI icons), item icons (36), all components in all states.
- `assets/icons/icons.svg` — 90-icon sprite, 24px grid, 2px strokes, currentColor, tintable. Includes A7 status glyphs (wet/burning/shocked/staggered/gloomed/dimmed), 5 machine status codes (clog/brownout/feed/overheat/ok), mouse L/R/M glyphs, strata-bands brand marks.
- `assets/icons/items.svg` — 36 item icons generated from real `items.json` paintBase/paintAccent (voxel-cube/pile/billet/rod/tablet/core/tool/cell styles). Represents CUBE/WEAPON/GLYPH IconDraw kinds.
- `assets/textures/` — grain tile (128px), cartographic grid tile (256px), hazard stripe tile (32px), AI-generated world backdrops (day/night/underwater/sump/boot) used as honest "live world" mocks.

## Key decisions
- **Type pairing:** Chakra Petch + Barlow + IBM Plex Mono (all OFL, all already in the repo bundle — no new font licensing needed). Chakra Petch squared terminals echo the machined/technical world; Barlow carries UI copy; Plex Mono carries tabular telemetry.
- **Chamfer signature:** panels cut 10px 45° on TL+BR corners (STRATA mark); controls use small 2–6px radii; nothing above 12px radius (no SaaS bubbles).
- **Depth = borders + glass, not shadows.** Dark theme law: hairline brass edges + layered alpha surfaces + 1px top bevel; occlusion shadow only.
- **Contrast:** body ink #ECE4D3 on surf #131D25 ≈ 12.4:1; ink-dim #93A6B0 ≈ 6.9:1; amber on void ≈ 9.1:1. All pass AA. Disabled uses dedicated tokens (#4A5A64 on #0A0F14+55%), never raw opacity.
- **Status is never color-only:** every pill pairs LED/icon + label + text.

## RmlUi 6 mapping
- Native RCSS: colors, gradients, borders, border-radius (soft corners), box-shadow, flexbox, transitions, pseudo-classes.
- Custom decorators needed: chamfer (ninepatch or clip), grain/grid/hazard tiles (texture decorators), strata-bands motif (texture), scanlines (repeating gradient OK), backdrop blur (FBO world dim; alpha-only fallback documented per screen).
- CSS custom properties do not exist in RCSS — tokens.css feeds a build-time flatten step generating RCSS constants (HANDOFF §9).
- Icons become a texture atlas at 16/24/32/48px @1x/@2x; `ItemIcons`/boxmodel renders replace the prototype item SVGs at implementation.

## Screenshots
See `screenshots/` — styleguide top, components, states, iconography, typography (1920×1080) + viewports.
