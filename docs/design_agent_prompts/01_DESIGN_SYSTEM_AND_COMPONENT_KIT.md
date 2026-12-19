# 01 — DESIGN SYSTEM & COMPONENT KIT (Design Agent Prompt)

> **Prerequisite:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md` and `/home/clementzhao/Documents/CZVault/C_AGENT/Skills/frontend-design/SKILL.md` first.
> **Goal:** Build the single source of truth for the entire STRATA RmlUi 6 UI: tokens, typography, color, spacing, depth, iconography, motion, and every reusable component + state. Every later page prompt will consume this kit.

---

## 1. Assignment

Design and render a complete **STRATA Design System & Component Kit** under `design/rmlui/00_design_system/` for the **`FIELD SURVEY // LIVING GRID`** direction: ruined solarpunk + industrial field-survey instrumentation. It must be cohesive with the actual game world (voxel terrain, brass/verdigris machinery, amber voltage, teal cryo, gloom violet, warm ink).

Deliver a living style guide (`index.html` / `components.html`) that showcases every token, type style, icon, and component in every state, plus a real `tokens.css`, `design_system.md`, and inspected screenshots. This kit is the law the page prompts will follow.

Before designing, inspect:
- `src/main/resources/ui_theme.json` (seed palette + legacy token names)
- `src/main/resources/ui_kit_styles.json` (legacy type/panel classes)
- `src/main/resources/fonts/` (bundled OFL faces)
- `src/main/resources/rmlui/theme.rcss` (old prototype CSS approach)
- `src/main/java/bf/gfx/Ui2D.java` (legacy color/design tokens)
- `src/main/resources/guide.json`, `ui_documents/prod/*.json`, `ui_screens/machine_*.ui.json` (real content types to style)
- `DESIGN.md`, `docs/STRATA_UI_V2_HANDOFF.md`

---

## 2. Deliverables

```text
design/rmlui/00_design_system/
  index.html          ← visual style guide + all components in all states (interactive demo)
  tokens.css          ← full CSS variables: color, surface, type, spacing, radii/chamfer, shadows, motion, z-index, icon sizes
  components.css      ← component styles used by prototypes
  components.js       ← optional state toggles / hover/focus demo
  design_system.md    ← written contract: direction, tokens, usage rules, do/don't, RmlUi mapping notes
  assets/
    fonts/            ← actual TTF files used (OFL) or documented references to /fonts
    icons/            ← SVG/PNG icon sheet sources (organized)
    textures/         ← grain/noise/scanline/grid/strata-band textures if used (lightweight, tileable)
  screenshots/
    1920x1080_styleguide_top.png
    1920x1080_components.png
    1920x1080_components_states.png
    1920x1080_iconography.png
    1920x1080_typography.png
```

---

## 3. Required design decisions

### 3.1 Art direction contract (write this in `design_system.md`)
- Name the direction and state the 3–5 visual signatures that make STRATA instantly recognizable.
- Define the material vocabulary: e.g. glass/smoked obsidian panels, brass hairline frames, machined bevels/chamfers, survey brackets, strata bands, engraved micro-labels, telemetry tick marks, oxidized verdigris/amber/teal accents, parchment-warm ink on deep blue-black.
- Define the lighting/mood: dark, moody, high-contrast focal points, warm amber/brass highlights against cool deep surfaces, subtle atmospheric grain/vignette, glass panels over blurred live world.
- Define what is forbidden (generic SaaS, neon slop, flat boxes, emoji, etc.).

### 3.2 Color & surface system
Define named tokens with usage rules and contrast validation:
- **Base surfaces / glass ladder:** `void`, `deep`, `base`, `surf`, `raise`, `glass-1..3`, `overlay-scrim`, `overlay-veil`, `panel-inner-glow`.
- **Ink/text:** `ink`, `ink-dim`, `ink-faint`, `ink-disabled`, `ink-inverse`, link/accent text.
- **Accents/semantics:** `amber` (primary energy/selection), `amber-hi`, `amber-deep`, `teal` (cryo/telemetry), `blue` (info), `green` (success), `red` (danger), `magenta`/gloom, `verdigris`; plus paired icon+label variants for colorblind-safe status.
- **Brass/frames:** `brass`, `brass-hi`, `hairline`, `hairline-strong`, `bracket-amber`, `bevel-hi`, `bevel-lo`.
- **Light law:** `powerArc`, `lumenCurrent`, `thermalHeat`, `abyssalCryo`, `gloomViolet`.
- **Rarity g0..g4:** fill, border, glow, text pairing.
- **State tokens:** hover/press/focus/selected/disabled/danger/success/warning fills, borders, glows, focus ring.
- Ensure body text contrast ≥ 4.5:1 and large text/UI glyphs ≥ 3:1 on every surface it sits on. Show a contrast table in `design_system.md`.

### 3.3 Typography system
- Choose a **distinctive 3-face pairing**, all OFL and bundleable:
  - **Display / headings:** characterful, technical or editorial, confident — e.g. Chakra Petch / Rajdhani / Saira / Oxanium / Archivo Expanded / Syne / Fraunces / Bricolage Grotesque / Instrument Serif / etc. Pick what truly fits `FIELD SURVEY // LIVING GRID`; do not default to Inter/Space Grotesk.
  - **Body / UI labels:** highly legible humanist/grotesk with personality and real weights (400/500/600), e.g. Barlow, IBM Plex Sans, Archivo, Manrope, Sora, Source Sans 3 — pick one that pairs with the display face.
  - **Mono / telemetry / keys:** IBM Plex Mono, JetBrains Mono, Space Mono, DM Mono, etc.
  - If you pick new fonts, list exact filenames + download source/OFL license and copy them into `assets/fonts/`. Verify rendering in browser.
- Define a type scale with pixel sizes, line-heights, weights, letter-spacing, casing rules (e.g. uppercase micro-labels with tracking, display headlines with tighter tracking):
  - e.g. `display-xl` (48–64px), `display-l` (36–44), `h1` (28–32), `h2` (20–24), `h3` (16–18), `body-l` (16), `body` (14), `label` (12–13), `micro` (10–11 uppercase tracked), `mono-readout` (numbers), `mono-key` (key chips).
  - Provide usage examples and a specimen sheet (`1920x1080_typography.png`).
- Ensure numbers use tabular figures where possible (mono) for telemetry alignment.

### 3.4 Spacing, grid, radii, layout
- 4px base spacing scale (2/4/8/12/16/20/24/32/40/48/64) with semantic names (`space-1..`).
- Layout grid: 12-column stage; standard content measure; panel margins; screen safe area (24–32px); gutters 16/24px; max content width for readability (codex ~70–80ch).
- Radius/chamfer language: panels mostly square/small 2–6px soft corners with **chamfered** controls (e.g. 6–10px 45° cut on one/two corners) as a signature; consistent hierarchy for panels vs buttons vs chips vs slots.
- Z-index layers: world-backdrop (0), screen scrim (10), panels (20), sticky bars (30), tooltips (40), modals (50), toasts (60), cursor/held item (70).

### 3.5 Elevation, depth, texture
- Define elevation levels (0 flat/inline, 1 panel, 2 floating panel/rail, 3 modal/tooltip) with concrete CSS recipes: layered shadow values, inner top highlight, subtle inner gradient, hairline border, glass alpha + optional backdrop blur (flag RmlUi support).
- Define reusable **atmosphere layers**: world scrim/veil (e.g. `rgba(6,9,12,0.55)` + radial vignette), grain/noise tile (low alpha), fine cartographic grid overlay, scanline micro-pattern, strata-bands decorative motif.
- Provide CSS for button/panel materials and a sample composition showing glass over a busy world-like background.

### 3.6 Iconography system (must solve the game's icon problem)
Design a cohesive icon language and build a real sample sheet of ~40–60 icons covering:
- UI/actions: close, back, settings/gear, controls/keyboard, codex/book, save, quit, play/continue, new world, resume, diagnostics, search, filter, sort, reset, apply, revert, info, warning, danger, lock, check, chevrons, plus/minus, drag handle, external, edit/pencil, eye/visibility.
- Game/status: power, watts/energy, voltage/bolt, heat/flame, cryo/snow, fluid/droplet, pressure/gauge, grid/network, battery/charge, clock/time, durability/shield, heart/health, stamina, poise, defense, armor slots (head/chest/legs/feet), weight/stack, rarity, boss, hostile/dark, light/lumen, machine status (running/idle/starved/no-power/blocked), key/mouse/gamepad glyphs.
- Categories/topics: resources, tools, circuitry, schematics, basics, light, grid, machines, special, codex topics.
- Machine family glyphs for power/thermal/fluid/logistics/defense/lighting/research (can be abstract geometric marks in the same style).
- **Spec:** e.g. 24px base grid, 1.75–2px strokes, chamfered/technical corners, 16/20/24/32/48px sizes, optical alignment, single-color/tintable where possible, no emoji, no mixed icon styles, accessible labels, SVG source (crisp) + optional PNG @1x/@2x fallback. Consistent visual weight.
- Build `assets/icons/icons.svg` (symbol sheet or individual SVGs) and a rendered `1920x1080_iconography.png` contact sheet with names + sizes.
- Define how item/block/machine game icons integrate: frames, rarity treatments, stack count badges, durability bar, selection brackets, hover lift, disabled/equipped state; document that real game icons come from `ItemIcons`/atlas/boxmodel renders and provide a placeholder-free slot mock using real repo textures/boxmodel references where possible.

### 3.7 Motion tokens
Define durations/easings and use cases:
- `fast` 80–100ms (hover/press), `base` 140–180ms (tabs/selection), `slow` 200–260ms (panel/screen enter), `ambient` 2–6s loops (LED pulse, scanline drift, target reticle breathing — subtle).
- Easings: standard ease-out, emphasized spring-like (via cubic-bezier), linear for gauges; reduced-motion fallback rules.
- Specify where transitions are supported in RmlUi/RCSS vs where a JS/controller tween or static fallback is needed.

### 3.8 Component kit (design every component with anatomy, sizes, states)
In `index.html` render a gallery of every component in **default, hover, focus-visible, pressed, disabled, selected, loading** (as applicable), on both a dark panel and over the world-like background:

1. **Panels/cards:** base panel, glass panel, elevated panel, framed panel (brass hairline + corner brackets), inset section, scrollable panel, callout/notice panel, tooltip card, modal surface.
2. **Buttons:** primary (amber/brass fill or framed), secondary (outlined), ghost/text, danger, icon-button, square icon-with-label machine button, split button, link button, toggle icon button, big menu-list button with left brass accent/chevron and trailing shortcut chip.
3. **Navigation:** primary tab bar (vertical rail/sidebar + horizontal), segmented control, category chips, breadcrumb, back/close icon button, page indicators, focus brackets.
4. **Form controls:** toggle switch (with labels/ON-OFF), slider (track, filled track, ticks, thumb, value readout, min/max labels, keyboard focus), numeric stepper, segmented option selector (low/medium/high/ultra/custom), dropdown/select (closed + open menu states), text input (default/placeholder/focus/filled/error/disabled/clear), search input with leading icon + clear.
5. **Rows/lists:** settings row (label + help + control + value + tooltip/restart badge), keybind row, list row, recipe row, codex nav row, inventory slot, slot grid, hotbar slot.
6. **Data display:** stat row, mono metric, badge, status pill (running/idle/error/warning), progress bar, segmented gauge bar, vertical/horizontal fill meters, energy/heat/fluid tank, radial gauge/ring, mini sparkline/oscilloscope placeholder style, coordinate/crosshair readout, durability bar.
7. **Feedback/overlay:** tooltip, toast/notification (info/success/warn/error), banner, modal/dialog (confirm/danger), focus ring, scrim/veil, loading spinner/progress bar, skeleton, empty state, scrollbar (vertical/horizontal).
8. **Icon/input:** key glyph chip, gamepad glyph chip, modifier combo chip, mouse glyph, icon tile (32/40/48/56px), rarity frame variants g0–g4, item slot with count/durability/selection/equipped/disabled.
9. **Machine-specific controls:** editable title field, status pill + LED, mono badge, fluid tank (fill/full/empty/hot), heat bar (cold→amber→red), progress arrow/canvas frame, tabbed drawer (tabs + content), cube port configurator (6-face port map), recipe dropdown, overclock slider.
10. **Screen chrome:** top bar / screen header (back/title/subtitle/right actions), sticky footer action bar (Apply/Revert/Reset/Close), F-key navigation strip used in inventory/crafting/armor/codex (`[F1: CARGO PACK]` etc.), corner brackets, status strip.

For each component document in `design_system.md`:
- anatomy + measurements (padding, heights, gaps, radius/chamfer, border, shadows, colors), state deltas, hover/focus/pressed behavior, keyboard/gamepad behavior, accessibility notes, RmlUi/RCSS implementation notes.

---

## 4. RmlUi/RCSS mapping requirements (document in `design_system.md`)

List for the implementation agent:
- CSS features used directly supported in RCSS (colors, gradients, border, radius, box-shadow if supported, flexbox, transitions, transforms, cursor, overflow).
- Features needing **custom RmlUi decorators or render-interface work**: e.g. noise/grain textures, scanlines, conic gradients, backdrop blur/glass blur, masks, clip-path, CSS variables (if unsupported, specify a token-generation step into flattened RCSS constants), complex keyframe animations (provide keyframe specs/durations), SVG rendering details, icon textures registration.
- Font files + weights/sizes/line-height mapping for RmlUi font faces.
- Texture/icon atlas plan: which icons are SVG, which are PNG textures/atlases, which are resolved dynamically from game item/machine boxmodels; required sizes/DPR variants.
- Data/state contract examples: how component states are driven (`data-bind-*`, classes toggled by controller).

---

## 5. Process & verification

1. Build tokens + style guide + component gallery in real HTML/CSS.
2. Render at 1920×1080 with Playwright/headless browser; inspect screenshots visually.
3. Check contrast programmatically (compute ratios for body/large text on every surface).
4. Check state gallery covers all states, keyboard focus rings visible, disabled clearly distinct, icons consistent at 16/24/32/48px.
5. Iterate at least twice on aesthetics: refine type scale, panel depth, spacing, accents, icon consistency until it looks premium and distinctive.
6. Save final screenshots and write `design_system.md`.

## 6. Acceptance checklist

- [ ] Distinctive, cohesive art direction — not generic dark UI; matches `FIELD SURVEY // LIVING GRID` world.
- [ ] `tokens.css` has complete color/surface/type/spacing/radius/shadow/motion/z-index/state tokens with usage comments.
- [ ] 3-face OFL font pairing verified in browser and bundled/licensed; avoid default AI fonts.
- [ ] Contrast table passes AA for text/UI combos.
- [ ] Icon sheet ≥ 40 icons, consistent style, no emoji; includes UI, status, categories, machine families, key/gamepad glyphs.
- [ ] All 10 component families rendered in all states on dark panel + world-like backdrop.
- [ ] State gallery screenshot exists and was visually inspected.
- [ ] RmlUi/RCSS mapping + custom decorator/shader needs clearly listed.
- [ ] `design_system.md` is complete enough for other pages to follow without ambiguity.
