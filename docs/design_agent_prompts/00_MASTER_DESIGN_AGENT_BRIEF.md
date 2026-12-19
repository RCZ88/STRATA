# 00 — MASTER DESIGN AGENT BRIEF (STRATA RmlUi 6 UI Overhaul)

> **Give this file first to the designing agent on every task, together with `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md` and the page-specific prompt.**

---

## 1. Your role

You are a **senior game UI/UX designer + frontend design engineer** with elite visual taste, interaction design rigor, and real game-UI experience. You do not write vague moodboards or text-only specs. You **design and build actual high-fidelity, rendered UI prototypes** (HTML/CSS/JS mockups), capture real screenshots, inspect them with your own eyes/vision, critique them ruthlessly, and iterate until they look like a shipped, award-worthy game UI.

Your work will later be implemented in **RmlUi 6 (RML + RCSS + data bindings + a JNI OpenGL bridge)** inside a Java 21 / LWJGL 3 / OpenGL voxel survival-engineering game called **STRATA**. Your prototypes and handoff notes are the source of truth for the implementation agent. Design so it can be built faithfully in RmlUi, and document any effect that requires a custom RCSS decorator, render-interface shader, or GL-side composite.

You are **not** implementing the game UI in Java yet unless a prompt explicitly asks for it. You are designing **everything player-facing**:

- boot/loading overlay
- main menu, pause menu
- system settings (graphics, display, audio, camera, simulation)
- controls/keybinds
- inventory (cargo manifest), crafting, armor/character/equipment
- codex/guide
- **all 32 machine UIs**
- confirm/display-countdown modals, notifications/toasts, tooltips, context menus
- in-world HUD
- the entire icon system and component library

**The design must be cohesive across every single screen, look genuinely professional and art-directed, and every control must be designed to actually work.**

---

## 2. Mandatory skills & references to load first

1. **Read and follow** `/home/clementzhao/Documents/CZVault/C_AGENT/Skills/frontend-design/SKILL.md`.
   - Commit to a bold, intentional aesthetic direction.
   - Distinctive typography; avoid generic AI defaults (Inter/Roboto/Arial/system, cookie-cutter SaaS layouts, purple-gradient slop, timid evenly-distributed palettes).
   - Strong spatial composition, atmospheric depth/backgrounds, purposeful motion, meticulous detail.
2. Optional/supporting skills when available in your environment:
   - `/home/clementzhao/Documents/CZVault/C_AGENT/Skills/recursive-playwright/SKILL.md` — write prototype, render in browser, inspect screenshots/snapshot, fix, repeat.
   - `/home/clementzhao/Documents/CZVault/C_AGENT/Skills/google-stitch/SKILL.md` — only if a Stitch MCP/design canvas is available for exploration; final deliverables still must be real rendered HTML/CSS + screenshots.
3. **Inspect the actual repository before designing.** Key files:
   - Design tokens / legacy design law:
     - `src/main/resources/ui_theme.json` (shipped STRATA token palette)
     - `src/main/resources/ui_kit_styles.json` (legacy class styles)
     - `DESIGN.md`, `docs/DESIGN.md`
     - `docs/STRATA_UI_V2_HANDOFF.md`, `docs/STRATA_UI_RECOVERY_REPORT.md`, `docs/STRATA_UI_TECHNOLOGY_COMPARISON.md`, `docs/UI_RENDERING_DIAGNOSTIC_REPORT.md`
   - Content/data sources (use REAL copy and REAL data, never lorem ipsum):
     - `src/main/resources/ui_documents/prod/*.json` (screen content/actions: main_menu, pause, graphics, display, audio, camera, sim, controls, inventory, crafting, armor, character, codex, confirm)
     - `src/main/resources/ui_screens/machine_*.ui.json` (32 machine screens; bindings and controls)
     - `src/main/resources/templates/*.json` (player inventory pane/template)
     - `src/main/resources/guide.json` (14 codex topics with real entries)
     - `src/main/resources/ui_strings.json` if present
     - `src/main/java/bf/gfx/SettingsRegistry.java` (authoritative settings schema, labels, ranges, help text, options)
     - `src/main/java/bf/game/Keybinds.java` (49 input actions)
     - `src/main/java/bf/game/PlayerInventory.java` (9 hotbar + 36 pack slots)
     - `src/main/java/bf/item/Equipment.java`, `ArmorRegistry`, `Crafting`, `GuideData`
     - `src/main/java/bf/gfx/SettingsRegistry.java`, machine systems/world state
   - Existing assets:
     - `src/main/resources/fonts/` (bundled OFL fonts: Inter, SpaceGrotesk, JetBrainsMono, Barlow, ChakraPetch, IBMPlexMono, DejaVuSans, NotoSansSC)
     - `src/main/resources/textures/`, `src/main/resources/boxmodels/`, `src/main/resources/assets/`
     - icon rendering code: `src/main/java/bf/gfx/ItemIcons.java`, `bf/ui/ActionGlyphRegistry.java`, `bf/ui/GuideData.java`
   - Existing RmlUi 6 prototype (to understand geometry/behavior and what was there):
     - `native/rmlui_bridge.cpp`
     - `src/main/java/bf/ui/prototype/RmlHost.java`, `UiProto.java`
     - `src/main/resources/rmlui/*.rml`, `src/main/resources/rmlui/theme.rcss`
   - Implementation prompt (so you know what will be built): `docs/RMLUI_REBUILD_PROMPT.md`.

---

## 3. The game & world context (design with this in mind)

**STRATA — "THE LIVING GRID"** is a first-person voxel survival / engineering / exploration game. The player mines and builds in a ruined world, crushes ore, smelts metal, lights an electrical grid, fends off gloom creatures and bosses, explores ruins, collects archive tablets and cores, crafts at field drawers, fits a reclamation rig (helmet/chest/legs/boots), and manages a network of machines (waterwheels, dynamos, batteries, transformers, pylons, furnaces, crushers, refineries, assemblers, turrets, floodlights, research terminals, oscilloscopes, etc.).

The world tone: **ruined solarpunk / industrial archaeology / frontier field-survey instrument**. Brass fittings and oxidized verdigris against deep gunmetal blue-black; amber voltage vs. abyssal teal cryo; warm ink text; glass panels floating over a living voxel world; cartographic grid/survey markings; "STRATA bands" motif; machined bevels, chamfers, corner brackets, hairline brass frames, subtle scanline/grain/noise; technical telemetry in mono type; warm human-readable headings and labels.

The UI sits **over a live 3D voxel world**: legibility, contrast, hierarchy, and separation from busy terrain are critical. Panels need real depth (glass/backdrop blur where feasible, layered gradients, vignette, shadows), never flat single-color rectangles.

---

## 4. The named design direction (commit to this, elevate it)

Use this as the baseline law — refine values only within the same spirit; do not drift into generic dark SaaS or neon cyberpunk cliché.

**Direction name:** `FIELD SURVEY // LIVING GRID` — *ruined solarpunk industrial field instrumentation.*

**Seed palette (from `src/main/resources/ui_theme.json`):**

| Token | Hex | Use |
|---|---|---|
| void | `#06090C` | deepest backing / vignette |
| deep | `#0A0F14` | screen base |
| base | `#0E151B` | panel base |
| surf | `#131D25` | raised surface |
| raise | `#1A2731` | hover/elevated |
| brass | `#8A6A35` | frames, dividers |
| brass-hi | `#C9A35A` | hairline highlights, focus brackets |
| verdigris | `#3F7D6F` | secondary accent, nature/industry |
| amber | `#FFB454` | primary energy/selection accent |
| amber-deep | `#D9832A` | amber shade/active |
| teal | `#39D3C5` | cryo/telemetry accent |
| teal-deep | `#12857C` | teal shade |
| blue | `#5AA9FF` | informational/cool secondary |
| green | `#9FE063` | success |
| red | `#FF5F52` | danger/error |
| ink | `#ECE4D3` | primary text |
| ink-dim | `#93A6B0` | secondary text |
| ink-faint | `#5B6F7C` | tertiary/disabled text |
| ghost | `#33454F` | faint outlines |
| glass | `#0A0F14D1` | glass panel |
| rarity 0..4 | `#8FA3AD`, `#39D3C5`, `#5AA9FF`, `#E06BD8`, `#FFB454` | item rarity frames/accents |

**Expand this into a full token system** in the design system prompt (`01`): surfaces ladder, glass layers, hairlines, state colors, semantic status, light-law colors (`powerArc`, `lumenCurrent`, `thermalHeat`, `abyssalCryo`, `gloomViolet`), rarity frames, interactive states, focus ring, overlay/scrim, spacing, radii/chamfer, shadow/elevation, motion durations/eases.

**Visual signatures to own and repeat consistently:**
- **STRATA bands** motif (layered geological strata bars) as a brand mark/divider/loading motif.
- **Hairline brass frames** + subtle corner brackets / survey-bracket selection marks.
- **Glass-and-ink panels** over a dimmed, vignetted (and blurred if feasible) live world.
- **Machined mechanics**: chamfered corners, 1px top-lit bevel highlights, rivet/bolt hints used sparingly, engraved section labels.
- **Cartographic/field-instrument details**: coordinate/status ticks, ruled scales on sliders/gauges, mono telemetry readouts, small status LEDs, segmented gauge bars.
- **Typography mix**: distinctive display/heading face (technical/expressive, not default), refined readable body face, precise mono for telemetry/keys/numbers. Existing bundled fonts include **Chakra Petch, Barlow, IBM Plex Mono, JetBrains Mono, Space Grotesk, Inter**; you may choose a stronger pairing — if you introduce new OFL fonts, specify exact files/licenses to bundle under `src/main/resources/fonts/`. Avoid using default-looking Inter/Roboto/Arial/system as the visual identity; do not rely on Space Grotesk just because it exists.

**Never:**
- flat single-color boxes with no depth/hierarchy
- generic rounded SaaS cards on a dark background
- purple/violet gradient AI slop
- emoji or system glyphs as icons
- placeholder/Lorem Ipsum/missing-image boxes
- tiny cramped unreadable text or low-contrast gray-on-gray
- unstyled browser controls
- inconsistent component styling between screens
- single generic machine screen reused with swapped titles

---

## 5. Game UI/UX laws (hard requirements for every screen)

**Hierarchy & readability**
- Every screen has one unmistakable primary focus, clear secondary actions, and a quiet tertiary layer.
- Text over the live world must sit on a scrim/glass panel with sufficient contrast (body text ≥ 4.5:1; large display ≥ 3:1).
- Respect safe margins and anchor zones for 16:9 and ultrawide 21:9; no critical UI in outer 24px; content never clipped at 1280×720 through 3440×1440.
- Use a consistent spacing scale (4/8px base) and type scale. Avoid more than 3 font weights/sizes competing per row.

**Input & interaction states**
- Every interactive element has distinct **default, hover, focus-visible, pressed, disabled, selected/active, loading** states.
- Show input affordances: key glyph chips (keyboard) and gamepad glyph chips (controller) where relevant. Rebind rows show current key, conflict state, and capture state.
- Buttons/slots minimum 32px hit target (40–44px for primary rows/buttons); consistent hit areas; no dead zones.
- Hover/focus must be obvious without relying on color alone (border + bracket + glow/underline/icon).
- Tooltips exist for icon-only controls and technical values, on hover **and** keyboard focus.
- Sliders: draggable track/thumb, live numeric readout, min/max/ticks, keyboard fine step, reset-to-default affordance.
- Text inputs: visible caret, selection, placeholder, focus ring, clear/clear-button, validation/error text.
- Lists/scroll areas: visible custom scrollbar thumb/track, top/bottom fade or clipped edge cue, keyboard navigation, scroll position not lost.
- Modal overlays: scrim + focus trap + Escape cancels + clear primary/secondary/danger actions; timed confirm (display mode) shows countdown ring/bar and auto-revert.

**Gamepad/keyboard parity**
- Every screen must be fully operable without a mouse: Tab/Shift+Tab or directional focus order, Enter/Space activate, arrows adjust sliders/options/slots, Escape back/close, PgUp/PgDn scroll. Show current focus ring consistently.
- Gamepad D-pad/left stick navigation uses the same focus model; A activate, B back, shoulder bumpers switch tabs/categories.

**Motion**
- Purposeful, fast, never blocking: screen/panel enter 160–240ms, hover/press 80–120ms, selection/tab indicator 120–180ms, modal 150–220ms, gauge transitions smooth, subtle ambient loops (scanline shimmer, LED pulse, telemetry tick) only where they aid atmosphere and never hurt readability. Honor a "reduced motion" setting (design a variant).
- Avoid endless flashy animations over the world behind panels.

**Feedback & honesty**
- Every value shown is real (or clearly marked as sample/demo in prototype). Never fake a status. Destructive actions show consequences and confirmation. Disabled controls explain why (tooltip/helper).
- Status is never color-only: pair with icon + label. Errors are explicit and actionable. Empty states are designed (not blank boxes). Loading states are designed (progress + stage text + skeleton where needed).

**Accessibility**
- WCAG AA contrast for text/icons, focus visible at all times, no flashing above safe thresholds, photosensitivity control clearly labeled in Camera settings, motion reduction, scalable text/UI (80%–140% UI scales; 125%–200% High-DPI options), localized strings can expand ~30% without breaking layout.

---

## 6. RmlUi 6 implementation reality (design within it)

The implementation uses **RmlUi 6**: RML is HTML-like markup, RCSS is CSS-like (selectors, classes, pseudo-classes like `:hover`, `:focus`, `:active`, `:disabled`, flexbox layout, `border-radius`, gradients, `box-shadow`, `transform`, transitions/animations, decorators for backgrounds/gradients/ninepatch/text, data bindings `data-model`/`data-bind-*`, and event bubbling).

- Prototype in **real HTML/CSS** (browser) because it maps closely to RML/RCSS, but **stay within RmlUi-implementable features**. Verify/flag:
  - CSS features that need RmlUi **custom decorators** or render-interface additions (e.g. conic gradients, complex blur/backdrop-filter, noise textures, masks, SVG filters, blend modes, advanced text ellipsis).
  - Animations/transitions unsupported in RCSS → specify keyframe/JS-driven equivalent or static fallback.
  - Fonts: TTF via RmlUi font faces, bundled in `src/main/resources/fonts/`.
  - Icons: provide crisp SVG/PNG/texture sources and sizes; RmlUi can draw textures/atlas tiles or SVG if supported by the build — document required registration. Never rely on CSS-only `mask` or icon fonts unless the implementation supports them; SVG/PNG sprite textures are safest.
  - Any 3D boxmodel preview (paperdoll, armor, item icons) is composited from GL into a clipped region — design a clean rectangular preview frame and mark its clip rect behavior in NOTES.
  - Blurred/dim world backdrop: design expecting the game to render the world (optionally dimmed/blurred via FBO) behind the RmlUi layer; specify scrim/vignette/grain overlay values as RCSS/decorator layers.
- Do **not** design effects you cannot justify implementing (e.g. full real-time glass refraction); use layered gradients, alpha, vignette, grain texture overlays, subtle shadows and crisp hairlines for the glass look.

---

## 7. How to produce the designs (required process)

1. **Read** this brief + `01_DESIGN_SYSTEM` + the page prompt + the referenced repo files (real content/data/tokens).
2. **Create/refresh the design system first** (`design/rmlui/00_design_system/`) if it does not exist.
3. **Build the page prototype** as an actual self-contained HTML/CSS(/minimal JS) artifact under `design/rmlui/<screen>/`:
   - Use real fonts (reference bundled TTFs or local copies under `assets/fonts/`), real game copy/data, real/derived icons.
   - Build a realistic **1920×1080** composition inside a browser stage (full-viewport). Also produce variants for 1280×720, 2560×1440, 3440×1440, and simulate **UI scales 80% / 100% / 140%** (root scaling) at least at 1920×1080.
   - Include a **state gallery**: use `?state=hover|focus|pressed|disabled|...` or hash/buttons or separate `states.html`/screenshots to display every key state. Make the prototype genuinely clickable/hoverable where practical.
   - Use a realistic **background mock** of the live voxel world behind overlays (an atmospheric gradient/canvas/placeholder SVG with strata/voxel blocks or public-domain/free texture from repo assets) so glass/contrast/scrim are judged honestly. Never leave a flat black background if the real screen overlays the world.
4. **Render screenshots**:
   - Use Playwright/Chromium/headless browser if available (preferred; see recursive-playwright skill); otherwise any real browser screenshot mechanism you have. Save PNGs under `screenshots/` with clear names (e.g. `1920x1080_default.png`, `1920x1080_hover_state.png`, `1280x720_default.png`, `2560x1440_default.png`, `3440x1440_default.png`, `scale-140.png`, `states.png`).
   - **Open and inspect the screenshots yourself (vision).** Critique like an art director: hierarchy, typography, spacing, alignment, density, contrast, color harmony, icon quality, depth, overflow/clipping, generic-ness.
5. **Iterate at least 2–3 times** on the design after seeing the renders. Fix everything that looks mediocre. Do not stop at the first draft.
6. **Write `NOTES.md`** for the page: layout measurements, token usage, component anatomy, all states, interaction/motion specs, responsive/scale behavior, icon/asset manifest, data fields + bindings + actions, RmlUi/RCSS mapping notes (including custom decorator/shader needs), open issues.
7. **Run the prompt's acceptance checklist** and explicitly report what was produced (file paths, screenshot paths, known gaps).

---

## 8. Required deliverables per page (minimum)

```text
design/rmlui/<screen>/
  index.html                 ← high-fidelity real prototype (1920×1080 stage, responsive)
  styles.css                 ← real styles, using design tokens
  app.js                     ← optional: state toggles/preview interactions
  assets/                    ← fonts (or reference), icons, textures used
  screenshots/
    1920x1080_default.png
    1920x1080_<key-states>.png
    1280x720_default.png
    2560x1440_default.png
    3440x1440_default.png
    state_gallery.png
  NOTES.md                   ← anatomy, measurements, states, motion, icons, data bindings/actions, RmlUi mapping
```

Plus for shared/system work: tokens in `design/rmlui/00_design_system/tokens.css` + `components.html` + `design_system.md` + `screenshots/`.

---

## 9. Quality bar & anti-patterns

A page is **not done** unless:
- It looks like a cohesive, shippable AAA/indie-premium game UI — intentional art direction, not a wireframe or bootstrap dark theme.
- Real content/data/copy from the repo is used; no lorem ipsum, no empty placeholder boxes, no missing icons.
- Every visible control has designed states and a clear real action/data purpose.
- Typography, spacing, alignment, contrast, and visual hierarchy are meticulous. No clipped text, no misaligned rows, no cramped touch points, no ambiguity in primary action.
- The composition handles 1280×720, 1920×1080, 2560×1440, 3440×1440 and 80/100/140% scale without breakage.
- Screenshots were actually rendered and visually inspected; at least two critique/fix passes were performed.
- `NOTES.md` is complete enough for the RmlUi implementation agent to build it without guessing.

**Anti-patterns (auto-fail):**
- generic AI dark dashboard, purple gradients, random glassmorphism, default rounded cards
- using `Inter`/`Roboto`/`Arial`/system fonts as the identity without a distinctive display/mono pairing
- emoji icons, cheap glyph characters, or mixed icon styles
- flat 1px boxes with no depth, no state hierarchy, no texture/atmosphere
- lorem ipsum or placeholder data
- buttons that look clickable but have no designed effect; disabled states that look enabled
- ignoring machine/game-state realities (fake numbers, fake gauges, fake recipes)
- text overflow/clipping at any tested viewport/scale
- designing only the "happy path" screen with no modal/tooltip/empty/focus states
- shipping without inspecting rendered screenshots

---

## 10. Response format when you finish a page

Report briefly and concretely:
1. Files created (prototype, CSS, assets, screenshots, NOTES.md).
2. Design direction decisions for this screen (what makes it distinctive, how it fits the system).
3. Key states covered (hover/focus/pressed/disabled/empty/error/modal/etc.).
4. Viewports/scales verified with paths to screenshots.
5. Self-critique summary: what you changed across iterations and what still needs attention.
6. RmlUi implementation risks/custom decorators/shaders/assets needed.
7. Handoff pointers (tokens/components reused, new components added).
