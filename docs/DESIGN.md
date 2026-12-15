# STRATA DESIGN SYSTEM — "THE LIVING GRID"

**Canonical design language for all STRATA interfaces.**
Status: AUTHORITATIVE (R14B). Applies to every production UiKit screen, the HUD,
notifications, tooltips and confirmations. Supersedes the informal "Ruined
Solarpunk-Brutalist" naming while keeping its token values (the palette
survives; the vocabulary becomes The Living Grid).

The single source of truth for VALUES is the asset pair:
- `src/main/resources/ui_theme.json` — design tokens (surfaces, Light Law,
  status, colorblind replacements, type scale, motion).
- `src/main/resources/ui_kit_styles.json` — component classes (the style names
  used by `ui_documents/prod/*.json`).

Ordinary styling changes are made in those JSON files — never in Java pixel
coordinates. Java owns layout math, state and data; assets own appearance.

---

## 1. IDENTITY AND RATIONALE

STRATA is industrial subterranean science-fiction survival: a world of drilled
strata, salvaged machinery, law-bound light and a power grid holding the dark
back. The interface is the equipment of that world — an instrument panel that
a field engineer of the Deep has maintained, repaired and trusted for years.

Three identity principles:

1. **The interface is equipment, not decoration.** Panels read as machined
   graphite housings. Brass accents are worn contact points. Cyan is current
   flowing through a circuit — reserved for live energy and focus signals.
2. **The grid is alive.** Measured rules, ticks, strata contours and industrial
   labels organize the screen the way core-sample markings organize a drill
   log. Grid lines are quiet: they establish hierarchy, never noise.
3. **Information is wealth.** In a survival game the truth about the world —
   inventory counts, save state, power draw, light level — is the most
   valuable thing on screen. Numbers are tabular, states are explicit,
   and nothing fakes what it does not know.

The screen should feel like it belongs to the same civilization as the
tether stakes, relay pylons and bathyspheres — which is why every surface
token traces back to the 12 LUT materials and the Light Law.

---

## 2. COLOR TOKENS AND SEMANTIC USE

Token values live in `ui_theme.json`. Semantic roles are law:

| Role | Token | Value | Used for |
|---|---|---|---|
| Base void | `surfaces.layer0Base` | `#0E1217E6` | screen backplates, HUD chips |
| Panel | `surfaces.layer1Panel` | `#161C24F2` | mid panels, tab bars |
| Elevated | `surfaces.layer2Elevated` | `#1E2631` | primary screens, buttons |
| Slot well | `surfaces.layer3Slot` | `#11161D` | item slots (recessed) |
| Border subtle | `surfaces.borderSubtle` | `#2C3746` | inner seams |
| Border strong | `surfaces.borderStrong` | `#47586E` | outer frames |
| Power arc | `lightLaw.powerArc` | `#FFB830` | interaction accents: hover borders, primary buttons, selection |
| Lumen current | `lightLaw.lumenCurrent` | `#FFD9A0` | section headers, warm readable emphasis |
| Thermal heat | `lightLaw.thermalHeat` | `#FF6A1A` | overheat / danger heat only |
| Abyssal cryo | `lightLaw.abyssalCryo` | `#1CE8FF` | live energy signals, active links, focus indicator |
| Gloom violet | `lightLaw.gloomViolet` | `#6A249E` | abyssal / epic rarity only |
| Kinetic armor | `status.kineticArmor` | `#C9D1D9` | neutral control labels (steel) |
| Poise brass | `status.poiseBrass` | `#C79A4B` | durable-value accents, crafted quality, save state |
| Running OK | `status.runningOk` | `#22C55E` | confirmed-good states only |
| Warn full | `status.warnFull` | `#F59E0B` | approaching-limit warnings |
| Crit jammed | `status.critJammed` | `#EF4444` | failure, disabled-danger, destructive actions |
| Text primary | `status.textPrimary` | `#EDF1F6` | headings, values |
| Text secondary | `status.textSecondary` | `#A3B1C2` | body copy |

Rules:
- **Brass is the interaction color.** Hover borders, primary buttons and
  selections use `powerArc`/`poiseBrass`. Brass is never a background wash
  larger than a button.
- **Cyan means "live".** `abyssalCryo` marks focus rings, live telemetry and
  energy flows. It is never decorative.
- **Green means verified good** — a crafted recipe, a kept display mode.
  Never for "available" (that is steel/neutral).
- **Colorblind safety**: status is always color + glyph + text (never
  color-only). The `colorblind.*` replacement pairs swap green/amber for
  blue/orange which survive all three deficiency simulations.
- Light Law semantics carry over: unpowered fire (warm, flickering) vs grid
  current (cool, steady) — the UI's amber/cyan split mirrors the game's law.

---

## 3. TYPOGRAPHY

One family (the engine's raster stack — Noto-class glyphs; CJK arrives via the
on-demand subsetting atlas), four weights, all sizes in px at 100% UI scale:

| Class | Token / size | Weight | Use |
|---|---|---|---|
| `display` | 32 (`typography.displayPx`) | bold, +6px tracking | STRATA wordmark only |
| `h1` | 20 | bold | screen titles (INVENTORY, CRAFTING) |
| `h2` | 16 | bold | section items, selected-recipe names |
| `body` | 14 | regular | labels, descriptions |
| `small` | 12 | regular | hints, help, statuses |
| `mono` | 13 | regular, tabular | coordinates, counts, telemetry |

Rules:
- ALL-CAPS + letter-spacing for machine labels (PAUSED, INGREDIENTS, ERA).
  Sentence case for readable copy (descriptions, help text).
- Numbers that change per frame render in tabular figures — gauges never
  jitter (the `FastText` law).
- Minimum on-screen size is 12 px at 100% scale; the UI-scale registry
  consumer keeps effective text ≥ 12 px at any window (see §5).
- Line height is the engine's font line-height; never compress below it.
- Headings never wrap mid-word; the layout engine wraps at word boundaries
  (`wrapText`).

---

## 4. GRID, SPACING, ALIGNMENT

- **4px base unit.** All paddings, gaps and sizes are multiples of 2 (4 for
  anything structural).
- Panel padding `[22,26]` (t/b, l/r) for elevated screens; row padding `[9,14]`.
- Gap scale: 4 (tight clusters) / 6 (control stacks) / 10 (row content) /
  12–14 (pane separation).
- **Alignment is left-edge for content**, center for menu stacks. Numeric
  columns align right (`align: right`) so tabular digits line up.
- Screens center on the stage; panels never exceed the stage minus a 24px
  safety margin (enforced by the effective-scale cap, §5).
- Industrial labels sit at panel tops with a 3px `voltage-rail` brass tick
  where a section change of owner occurs (save state, power, era).

## 5. RESPONSIVE BEHAVIOR

- The layout engine (`bf.ui.layout`) is row/column/flex with fixed, basis and
  grow sizing; no percentage units — responsive behavior is authored as:
  fixed content widths ≤ 900px at 100% + `grow` for flexible panes.
- The effective UI scale is `registry uiScale × OS DPI`, capped so the widest
  production panel always fits: `cap = min((fbW-24)/920, (fbH-24)/66)`.
  This is why 200% is honored on 1080p+ and honestly capped on 720p.
- Supported stage sizes: 960×540 (minimum), 1280×720 (reference),
  1920×1080 (large). Every production screen is gate-verified at all three.
- Breakpoints are behavioral, not pixel-hacked: below 720p height the
  profiler's expanded pages still render but the compact F3 readout sheds no
  lines (its width is content-measured).

---

## 6. SURFACES, BORDERS, DEPTH

Depth has exactly four layers — the interface gets its depth from surface
LADDERING, not shadows or glow:

1. `layer0Base` — the void behind everything (screen backplates).
2. `layer1Panel` — recessed panel (tab bars, sub-panels).
3. `layer2Elevated` — the primary elevated housing (screens, buttons).
4. `layer3Slot` — recessed wells inside elevated surfaces (item slots).

Border rules:
- Outer frames use `borderStrong`; inner seams `borderSubtle`.
- **Not every panel requires a border.** A panel whose background step already
  separates it from its parent may drop the border (see `row-panel`, whose
   1-alpha fill reads as an inset row without a full frame).
- Corners: 3px radius on controls, 6px on panels, chamfered corners are
  reserved for equipment identity (slots use 4px).
- Dividers are 1px `#2B3644`-class rules — used to separate OWNERSHIP of
  content (data sections), never as decoration.

---

## 7. COMPONENT CLASSES

All classes live in `ui_kit_styles.json`. The authored set:

| Class | Purpose | Notes |
|---|---|---|
| `screen` | stage root | transparent, centers content |
| `panel` / `panel-elevated` | containers | §6 ladder |
| `row-panel` | list rows | inset, whole-row actions |
| `section-head` | industrial label bar | `lumenCurrent`, +2 tracking |
| `menu-btn` | pause-menu stack buttons | 340×44, brass hover |
| `btn` | standard control | 34px, steel label |
| `btn-primary` | the ONE preferred action per screen | brass border |
| `btn-danger` | destructive | red border + tinted label |
| `tab` / `tab-selected` | workspace + settings navigation | 96×34 |
| `hud-chip` | compact inline datum | 20px pill |
| `slot` / `slot-rare` / `slot-epic` | item wells | 56px, rarity = border color |
| `divider` | ownership separator | 1px rule |
| `voltage-rail` | 3px brass tick | identity mark |
| text: `display`/`h1`/`h2`/`body`/`small`/`mono`/`accent`/`cyan` | | |

Composition rules:
- One `btn-primary` per screen. It is the action the screen exists for
  (CRAFT, APPLY, SAVE + RESTART).
- Danger buttons are never adjacent to primary ones; separation by at least
  one neutral control or a divider.
- Lists are `row-panel`s; a selected row reads via its content area, not a
  new border color (brass is reserved for hover/focus/selection of
  CONTROLS).
- Slots form uniform grids; a non-uniform grid is a bug, not a style.

---

## 8. INTERACTION STATES (the P0.3 law)

Five states, always visually distinct, never conflated:

| State | Signal |
|---|---|
| **hover** | brass border (`hoverBorder` #FFB830) + slightly lifted bg (`hoverBg` #2A3340); pointer-inside only — cleared the instant the pointer leaves, the screen changes, or the window loses focus |
| **pressed** | brass fill (`activeBg`) with inverted label; exists only while the button is held |
| **keyboard focus** | 2px cyan `abyssalCryo` ring (`focusBorder` #3BBDF5) — the deliberate accessibility indicator, ALWAYS visible on its own merit |
| **selected** | content-area emphasis (tab-selected bg lift; detail binding) — a click never repaints a control as permanently "hovered" |
| **disabled** | 35% border alpha + 45% dark overlay + reduced label; disabled controls stay focusable for discovery but announce their unavailable reason (e.g. the CRAFT button's state line) |

Motion between states: 80–110 ms ease (`motion.easeMsMin/Max`); the hover
tween is the only animated state. Focus and selection are instant — never
animate accessibility.

---

## 9. ICONS AND IMAGES

- Item icons are the authoritative 16×16 LUT atlas tiles rendered from the
  live atlas texture — the UI never ships its own redraws of game items.
- Slots render the item's real tile at 40–48px inside a 56px well.
- Icon-only affordances are forbidden outside the HUD; every action has a
  text label (localization + clarity law).
- The paper doll and world previews draw through the real renderer paths
  (`PaperDollRenderer`), never bitmaps baked at build time.

## 10. MOTION

- Allowed: hover tweens (80–110ms), notification slide-in (~120ms), tooltip
  fade after 300ms hover dwell, screen push/pop through the veil dim.
- Forbidden: looping idle animation on controls, glow pulsing on static
  panels, movement that overlaps gameplay input, any motion over ~150ms.
- Audio pairing: `ui_tick_soft` for passive ticks, `ui_valve_click` for
  commit actions (audio test covers the path).

---

## 11. SCREEN CONTRACTS (wireframes + behavior)

### 11.1 Pause (ESC)
```
STRATA ......... THE LIVING GRID        <- wordmark row (display + brass small)
PAUSED                                   <- machine label
[ CONTINUE ]                             <- menu stack, 340 wide
[ SETTINGS ]   -> graphics tab family
[ CONTROLS ]
[ CODEX ]
[ SAVE WORLD ]  -> real saveNow + toast
[ SAVE AND QUIT ]                       <- btn-primary (safe exit)
[E] INVENTORY WORKSPACE  [ESC] RESUME    <- hint row (textSecondary)
AUTOSAVE 60s - SAVED 12s AGO             <- live save status (poiseBrass)
```
ESC toggles; cursor releases on open and recaptures on close (P0.2).
Inventory/Loadout/Character are NOT destinations here.

### 11.2 E workspace (inventory / equipment / character)
```
INVENTORY [search........] held-item CLOSE      <- header row
[INVENTORY][EQUIPMENT][CHARACTER]               <- tab strip, owning tab selected
HOTBAR  [9 slot grid]
PACK    [27 slot grid]
-- divider --
SELECTED  [icon] name / category / facts (scroll)
[EQUIP]  [DROP HELD STACK]
LMB MOVE - RMB SPLIT/PLACE - SHIFT QUICK-MOVE
```
Tabs swap the whole screen (`nav.*` = show, no stack buildup). Drag-drop
moves real `PlayerInventory` stacks; equip/unequip goes through the
canonical Equipment bridge; nothing is fabricated.

### 11.3 Crafting
```
CRAFTING [search.....] ERA n  CLOSE
[ALL][BASICS][TOOLS][LIGHT][GRID][MACHINES][SPECIAL]
WORKBENCH IN RANGE ..... SELECT A RECIPE - REVIEW - CRAFT
-- divider ------------------------------------------
RECIPES (scroll)            | SELECTED RECIPE
 [icon] name / desc / state |  [icon] name
                             |  station requirement
                             |  desc
                             |  INGREDIENTS: icon name have/need
                             |  era line / lock reason
                             |  [ CRAFT ]  (btn-primary, honest enable)
```
Row click = SELECT. CRAFT is the only consuming path, enabled only when
`lockedReason == null`; the reason line states precisely why not otherwise.

### 11.4 Settings (graphics / display / audio)
```
<SCREEN> PENDING CHANGES   [APPLY][REVERT][RESET][CLOSE]
[GRAPHICS][DISPLAY][AUDIO]          <- tabs
<registry rows: label  control  help>
... DISPLAY adds: current mode row + GPU ADAPTER section:
    ACTIVE NOW: <real GL renderer + vendor>
    DETECTED ADAPTERS: <enumeration>
    SAVED: <preference>   [SAVE + RESTART TO APPLY GPU MODE]
A DISPLAY MODE CHANGE OPENS A 12-SECOND CONFIRMATION
```
Rows are generated from the typed SettingsRegistry — no hand-written
setting rows, no fake data.

### 11.5 HUD save chip
Top-right, `small` at 0.7 scale: `AUTOSAVE 60s - SAVED 12s AGO` /
`SAVING...`. Stands down while the profiler or a production screen owns
the corner.

---

## 12. ACCESSIBILITY, DPI, LOCALIZATION

- Focus is always visible (cyan ring) and reachable by Tab / Shift+Tab /
  arrows / gamepad; focus never animates.
- Color + glyph + text for every status (colorblind pairs in the theme).
- All text goes through `ui_strings.json` (localization-ready); authored
  literals in documents are English keys — no per-screen string tables in
  Java. CJK renders through the usage-driven subsetting atlas; missing
  glyphs fall back, never tofu.
- Contrast: textPrimary on layer2Elevated ≥ 12:1; `small` steel on base ≥ 4.5:1.
- DPI: OS ratio × registry scale with the stage-fit cap (§5) — no
  hand-tuned per-resolution layouts.
- Input: every visible action is reachable by keyboard and gamepad; the
  rebinding capture is production-tested.

## 13. CORRECT VS INCORRECT USAGE

CORRECT:
- `menu-btn` stack for the pause menu; one `btn-primary` (SAVE AND QUIT).
- Content-measured panel widths; `grow` panes for lists and detail columns.
- Brass hover that clears on leave; cyan focus ring; selected tab via class.
- Registry-generated settings rows; live bindings for save status, era,
  workbench proximity, ingredient counts.

INCORRECT (do not ship):
- A gold outline that persists after the pointer leaves (sticky hover).
- A click that leaves a control permanently highlighted.
- Two `btn-primary`s on one screen; a `btn-danger` next to the primary.
- Fixed 348px panel backgrounds under scaled text (overflow); panels wider
  than the stage.
- Exposed placeholder text (MISSING FIELD / TODO / ???) in any document.
- A settings row without a registry entry behind it; a GPU selector that
  does not report the real active renderer.
- Decorative glow, animated borders, or neon that is not the Light Law.

## 14. CHANGE CONTROL

- Token/style edits: change `ui_theme.json` / `ui_kit_styles.json`, never
  Java. Document any new class in §7.
- New screens: author `ui_documents/prod/<name>.json`, bind real data in
  `bf.ui.prod.Screens`, register any setting in `SettingsRegistry`, and add
  gate proofs for the interactions the screen promises.
- The `--legacy-ui` rollback stays available until migration parity is
  proven for every screen listed in §11.
