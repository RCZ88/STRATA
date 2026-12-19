# 13 — CRAFTING / CALIBRATION & SCHEMATICS (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the frontend-design skill.
> **Output folder:** `design/rmlui/12_crafting/`

---

## 1. Assignment

Design the **Crafting** workspace (`CALIBRATION & SCHEMATICS`): a recipe browser + selected recipe workbench where players search/filter recipes, inspect ingredient requirements, choose craft quantity, and execute crafting through `craft.make`. It must feel like a technical **field fabricator / schematic binder**: precise, legible, tactile, with clear availability and a satisfying selected-recipe work area.

---

## 2. Real content, actions & sources

Inspect:
- `src/main/java/bf/ui/prod/Screens.java` — crafting view model (`craft.*`), recipe list/detail population, `craft.make` flow, tags/eras/benches, quantity, availability/overflow checks.
- `src/main/resources/ui_documents/prod/crafting.json` — legacy structure/texts/actions/bindings.
- `src/main/java/bf/game/Crafting.java` (or recipe system) and `src/main/resources/recipes.json` — authoritative recipes, outputs, ingredients, station/era/tier tags.
- `src/main/java/bf/gfx/ItemIcons.java`, `src/main/java/bf/game/ItemRegistry.java`, `Blocks.java` — real item/block icons and names.
- `src/main/java/bf/ui/Inventory.java` (F-key nav strip styling/behavior), `ui_theme.json`, fonts.

### Authoritative actions

- Recipe selection: `craft.select` (payload = recipe id; prototype selects by click).
- Craft: `craft.make` (crafts selected recipe at chosen quantity; authoritative consumption via `Crafting.craft`, overflow-safe).
- Category/tag filters: `craft.tag.all`, `craft.tag.basics`, `craft.tag.tools`, `craft.tag.light`, `craft.tag.grid`, `craft.tag.machines`, `craft.tag.special`.
- Navigation: `nav.inventory`, `nav.armor`, `nav.character`, `nav.crafting`, `nav.codex`, `nav.graphics`, `nav.close`.
- Search: field id `craft.searchField` with text binding `craft.search` (search filtering likely via input event; verify `Screens.java` whether an existing action name exists for search; document).

### Bindings / view model

- `craft.recipes` list: recipe rows (fields used in template: `{icon}`/`item.icon`, `{name}`, `{desc}`, `{state}`, `{station}` etc. — inspect `crafting.json` and `Screens.java` for exact item keys).
- `craft.ingredients` list: ingredient rows (real ingredient icon, name, have/need counts; exact field names from template/Screens.java).
- `craft.detailIcon`, `craft.detailName`, `craft.detailDesc`, `craft.detailEra`, `craft.detailState`, `craft.detailStation`, `craft.bench`.
- `craft.qty` (selected craft quantity, e.g. `x1`, cycled/adjusted), `craft.canCraft` (enables CRAFT button), `craft.era`, `craft.search`.
- Legacy texts: title `CALIBRATION & SCHEMATICS`, search placeholder `craft.search`, era chip `craft.era`, F-key strip, tag chips `[ ALL ] [ BASICS ] [ TOOLS ] [ LIGHT ] [ GRID ] [ MACHINES ] [ SPECIAL ]`, bench line `craft.bench`, hint `SELECT A RECIPE - REVIEW ITS REQUIREMENTS - CRAFT`, list header `FIELD DRAWER RECIPES`, detail headers `SELECTED RECIPE`, `INGREDIENTS - HAVE / NEED`, `{qty}`, state `craft.detailState`, button `CRAFT`.

Use **real recipes from `recipes.json`** for prototype sample rows/detail (e.g. `arc_brazier`, `camp_sentry_turret`, `oscilloscope_field_console`, and others — inspect file for exact ingredient names/counts/icons/era/station and use them; disclose any representative sample quantities in NOTES.md).

---

## 3. Visual concept & layout

**Identity:** a **schematic binder + fabrication console** — the left side reads like a field index of schematics (ruled rows, category tabs, search), the right side is the precision workbench with a large output "blueprint card" and ingredient manifest.

**Top bar:**
- Title `CALIBRATION & SCHEMATICS` with a small calibrated/drafting motif (compass/ruler ticks, blueprint hairlines), `craft.bench` status line (`FIELD DRAWER RECIPES` / active station context), `craft.era` era badge, search input (leading search icon, clear button), and `CLOSE`/`ESC`.
- **F-key workspace nav strip** (`F1 CARGO PACK`, `F2 RIG & EQUIPMENT`, `F3 CALIBRATION & SCHEMATICS` active, `F4 CODEX & LOGS`, `F5 SYSTEM SETTINGS`, `CHARACTER`), styled as key-glyph tabs.

**Left column — recipe browser (scrollable, ~40–44% width):**
- Category/tag chip row: `ALL`, `BASICS`, `TOOLS`, `LIGHT`, `GRID`, `MACHINES`, `SPECIAL` — active pill with clear selection signature; counts optional if real/derivable.
- Search field filtering recipes by name/description/ingredients; match/no-results empty state (`NO SCHEMATICS MATCH "QUERY"` + clear affordance).
- Scrollable recipe list (`craft.recipes`), each row:
  - real output icon tile (from ItemIcons; crisp),
  - recipe name (strong), tiny secondary line (station/era or short desc excerpt; keep uncluttered),
  - state/availability indicator (`{state}` e.g. `READY` / `MISSING` / `LOCKED` — use real state field semantics from Screens.java; pair color with icon + label),
  - selected row: strong amber/left rail + raised surface + survey bracket; hover/focus-visible distinct.
- Scrollbar custom; list clips cleanly under chip/search header; nested scroll areas must hit-test correctly (no offset bugs, list and detail scroll independently).

**Right column — selected recipe workbench:**
- **Blueprint header:** large output icon in a framed display tile, recipe name (`craft.detailName`), station (`craft.detailStation`), era (`craft.detailEra`), state badge (`craft.detailState`), description (`craft.detailDesc`), decorative blueprint/schematic hairlines or grid behind header.
- **Ingredients panel (`INGREDIENTS - HAVE / NEED`):** grid/list of ingredient cards with real item icons, ingredient names, `have / need` counts (multiplied by quantity) rendered in tabular mono; satisfied rows show check icon + calm styling; missing rows show warning icon + deficit count + clear amber/red styling (never color-only); tooltips show item details. Keep readable for 1–6 ingredients; grid 2–3 columns on wide, stack on narrow.
- **Quantity selector (`craft.qty`):** clean stepper/segmented affordance (e.g. `−  1  +`, maybe max/craft-all only if real action/logic supports; verify how `craft.qty` is adjusted in implementation — otherwise mark proposed and design a clear quantity readout driven by real logic). Show what qty multiplies in ingredient needs and output count.
- **Output preview / summary:** total output count (qty × outputCount), maybe output item facts; ensure authoritative numbers from recipe data.
- **Primary CRAFT button (`craft.make`):** large, unmistakable amber/primary machined button with icon + `CRAFT`; enabled only per `craft.canCraft` (authoritative availability + overflow safety). Disabled state clearly explains why (`MISSING MATERIALS`, `INVENTORY FULL` etc. using real `craft.detailState`/logic); never a dead button, never fires when disabled.
- **Action feedback:** success state/toast (`CRAFTED ×N — ITEM`), error/refusal state (e.g. inventory overflow) shown near button and via shared toast; ingredient list and availability update after craft. Prototype should simulate craft consumption for representative recipes so the flow is feelable.
- **Empty/unselected state:** when no recipe selected (if possible), show designed empty workbench state with prompt `SELECT A RECIPE` and blueprint illustration; no blank panel.
- **Scroll:** detail pane scrolls independently when content overflows (long descriptions/ingredients) while CRAFT stays reachable (sticky footer within detail or fixed action bar); note nested scroll hit-test correctness.

**Crafting hints/footer:** interaction hint line `SELECT A RECIPE · REVIEW REQUIREMENTS · CRAFT`; key/gamepad hints; maybe category chip counts if real.

---

## 4. Required states (render all)

1. **Default selected craftable recipe** — recipe list with variety, selected row, full blueprint detail, ingredients all satisfied, CRAFT enabled.
2. **Selected uncraftable recipe** — missing ingredient rows styled clearly with have/need deficit; CRAFT disabled with visible reason; state badge.
3. **Hover on recipe row + keyboard focus-visible on recipe row** (distinct); hover/focus on chip/search/button.
4. **Tag filter active** (e.g. `MACHINES` or `GRID`) and **search active** with results; **search no-results empty state**.
5. **Quantity changed** (e.g. qty 3) — ingredient have/need and output preview update; CRAFT state reflects feasibility.
6. **Craft success** — after pressing CRAFT: feedback toast/inline confirmation, ingredient counts reduced, button state updates (simulate in prototype).
7. **Craft refused / overflow or error** — CRAFT disabled or action shows refusal message clearly; toast error variant.
8. **No recipe selected** empty workbench state.
9. **List scrolled + detail scrolled** visually demonstrating independent nested scroll & clipping without artifact.
10. **Hover/pressed/focus states** of CRAFT button, chips, search clear.
11. **Reduced-motion variant**.

---

## 5. Interaction contract & rules

- Selecting recipe (`craft.select`) updates detail immediately; selection stays visible in list; keyboard arrows move selection when list focused; Enter selects (or moves to detail? define clearly).
- Search filters list live; clear button restores; category + search combine (verify real behavior; document); switching category keeps/clears selection according to real implementation (if selection falls out of filter, either keep detail displayed or auto-select first visible recipe — choose sensible behavior and note; ensure no blank confusing state).
- Quantity control updates ingredient math + craft feasibility per authoritative logic (prototype simulates; real implementation binds `craft.qty` and `craft.canCraft`). If quantity adjustment isn't wired in existing actions, mark clearly as **proposed** and design the UI state for implementation.
- CRAFT triggers `craft.make` once per press; busy/feedback state; prevents double-fire; consumes ingredients authoritatively; overflow-safe; success/error feedback clear; focus retained on a sensible element after craft.
- Disabled CRAFT never fires on click/keyboard/gamepad; disabled reason visible inline and tooltip; state transitions real.
- Tooltips for ingredient icons/recipe rows; viewport clamped.
- Keyboard/gamepad: F-key tabs, Tab focus order (chips → search → list → detail/qauntity → CRAFT), arrows navigate recipes/chips/quantity, Enter/Space activates, Esc closes search/returns/closes page per layer, gamepad shoulders switch tags; focus ring always visible.
- Input isolation: no world clicks/weapon fire while open; cursor free; scroll wheel routed to hovered scroll area and correctly hit-tested (call out legacy KitApp scroll-offset bug as an explicit test requirement: click rows after scrolling must select the visually clicked row).
- Motion: selection transition 120–160ms, chips 90ms, CRAFT press 90ms, detail change cross-fade/slide ≤160ms, toast 180ms; reduced-motion removes transforms.

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: two-pane layout can remain side-by-side with narrower list (≥34% width) or collapse detail to a bottom sheet/panel — choose what keeps recipe list, ingredients, and CRAFT visible/usable; no horizontal scroll; nested scroll areas must remain obvious and usable.
- At 140% scale: ensure recipe names wrap/ellipsis with tooltip, ingredient grids reflow (2→1 columns as needed), CRAFT/footer stays accessible without hiding under content; test list scrolling and sticky detail action area.
- Ultrawide: cap total content width (center console with max ~1680–1800px) so rows/slots don't stretch excessively; let world backdrop show at edges.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Data table for recipe rows and detail: binding names, fields, formats, exact sample recipes used (from `recipes.json` with counts/ingredients/station/era).
- Ingredient math: how qty multiplies have/need and output; how availability state (`craft.canCraft`, `craft.detailState`, recipe state) is represented; overflow refusal scenarios.
- Action table: `craft.select`, `craft.make`, all `craft.tag.*`, `nav.*`, search binding/event; triggers, payloads, confirmations, enabled rules.
- State machine: select → quantity → craft success/failure; disabled reasons copy; empty states; filter/search interplay.
- Proposed enhancements (qty stepper actions, per-row quick craft) clearly marked vs existing.
- Keyboard/gamepad map and nested scroll hit-test acceptance notes.

---

## 8. RmlUi 6 mapping notes

- Nested scroll areas (recipe list + detail) require correct clipping and hit-testing; describe structure and coordinate/transform assumptions; call out testing rows after scroll.
- Recipe list & ingredient list via RmlUi data models / for-each list bindings; icons via registered textures/atlas.
- RCSS styling for blueprint card, chips, ingredient rows; any custom decorator needs (blueprint grid/noise, chamfer, icon frames) specified.
- Quantity stepper and CRAFT disabled/enabled states; focus/pressed/disabled selectors.
- Toast integration for craft feedback.
- Performance: avoid rebuilding list every frame; update on search/tag/selection/qty/inventory events; 30–60 recipes max typical.

---

## 9. Deliverables

```text
design/rmlui/12_crafting/
  index.html
  styles.css
  app.js
  assets/                    ← real/derived item icons, blueprint motifs, glyphs, fonts
  screenshots/
    1920x1080_default_craftable.png
    1920x1080_uncraftable_disabled.png
    1920x1080_hover_focus_list.png
    1920x1080_tag_filter.png
    1920x1080_search_no_results.png
    1920x1080_quantity_changed.png
    1920x1080_craft_success.png
    1920x1080_craft_error.png
    1920x1080_no_selection_empty.png
    1920x1080_nested_scroll_state.png
    1280x720_default.png
    2560x1440_default.png
    3440x1440_default.png
    scale-080.png
    scale-140.png
    state_gallery.png
  NOTES.md
```

---

## 10. Acceptance checklist

- [ ] Distinctive schematic-binder/fabricator identity; feels part of STRATA system.
- [ ] Real recipes/ingredients/icons used; list, tags, search, detail, ingredients have/need, qty, CRAFT, bench/era/state bindings all represented accurately.
- [ ] All required actions wired in prototype; CRAFT enabled/disabled logic truthful; no dead CRAFT; feedback success/error designed.
- [ ] Empty states (no results, no selection, filtered empty) designed; hover/focus/pressed/disabled states complete.
- [ ] Nested scroll works visually and hit-testing acceptance is documented; rows after scroll select correctly in prototype.
- [ ] Keyboard/gamepad focus order + focus ring documented; input isolation from world described.
- [ ] 1280×720 → 3440×1440 and 80/100/140% verified; zero clipping/overlap.
- [ ] At least two critique/fix passes after viewing screenshots.
- [ ] `NOTES.md` complete with data/bindings/actions, state machine, RmlUi mapping, assets, sample-data disclosures, risks.
