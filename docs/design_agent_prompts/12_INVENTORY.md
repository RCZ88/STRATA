# 12 — INVENTORY / CARGO MANIFEST (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the frontend-design skill.
> **Output folder:** `design/rmlui/11_inventory/`

---

## 1. Assignment

Design the **Inventory workspace** (`CARGO MANIFEST`): the player's 6×6 cargo pack, 9-slot quick-access hotbar, item analysis panel, category/search filtering, creative catalog, drag/drop/split/merge/drop-to-world interactions, and equip/calibrate/salvage actions. It must feel like a tactile **field cargo console**: real item icons, rarity/durability/stack information, crisp slot craft, and rock-solid interaction states for dragging held stacks.

This page must preserve authoritative `PlayerInventory` semantics (hotbar + pack slots, durability, MK tiers, pins, enhancements, item loss safety) — design for the real model, not a mock toy grid.

---

## 2. Real content, actions & sources

Inspect:
- `src/main/java/bf/game/PlayerInventory.java` — 9 hotbar slots + 36 pack slots (`SIZE` 45; verify ordering/indexing and quick-move rules).
- `src/main/java/bf/ui/Inventory.java` — legacy inventory rendering/layout/logic (drag/drop, split/merge, tooltip, item analysis, creative catalog).
- `src/main/java/bf/ui/prod/Screens.java` — inventory view model (`inv.*`), actions, category/search/selection behavior, action gating (`canCalibrate`, `canSalvage`), creative mode, catalog.
- `src/main/resources/ui_documents/prod/inventory.json` — legacy structure, texts, actions, bindings.
- `src/main/java/bf/gfx/ItemIcons.java` — real item icon rendering (CUBE/WEAPON/GLYPH kinds, boxmodel projections, atlas tiles); `src/main/java/bf/item/Equipment.java`, `ArmorRegistry`, `Crafting`, `ItemRegistry` for facts/labels.
- `src/main/resources/ui_theme.json` — rarity tokens (`rar0`–`rar4`), slotHatch/hatchLine, chamfer, glass, etc.
- `src/main/resources/textures/`, `boxmodels/`, `ui_documents` assets for icon references.

### Authoritative actions (from `inventory.json` / `Screens.java`)

- `inv.search` (search input change; field id `inv.searchField`), category filters: `inv.cat.all`, `inv.cat.resources`, `inv.cat.tools`, `inv.cat.circuitry`, `inv.cat.schematics`.
- Slots: `inv.packSlot` (click pack slot with index), `inv.hotbarSlot` (click hotbar slot with index), `inv.slotCatalog` (click a catalog item in creative mode).
- Item actions: `inv.equipHeld` (`[ EQUIP TO RIG ]`), `inv.calibrate` (`[ CALIBRATE AT LATHE ]`), `inv.salvage` (`[ SALVAGE FOR SCRAP ]`), `inv.dropHeld` (`[ DROP STACK (Q) ]`).
- Navigation: `nav.inventory`, `nav.armor`, `nav.character`, `nav.crafting`, `nav.codex`, `nav.graphics`, `nav.close`.

### Bindings / view model

- `inv.search`, `inv.matchCount`, `inv.held` (cursor-held stack description / count), `inv.actionNote` (feedback/status line, e.g. result of equip/salvage/drop or refusal reason).
- Lists: `inv.pack` (36 slots), `inv.hotbar` (9 slots), `inv.catalog` (creative catalog entries) — item template fields include `{icon}`, `{count}`, and likely selection/hover/durability via template/controller; item facts via `item.icon` binding.
- Selection/preview: `inv.selIcon` / id `inv.selIconSlot` + `inv.selPreview`, `inv.selName`, `inv.selTierType`, `inv.selCat`, `inv.selFacts`, `inv.selIsArmor` (visibility of equip button/context), `inv.canCalibrate`, `inv.canSalvage`, `inv.creative` (creative catalog visible), `inv.catEmpty` (empty category message), `inv.catIsAll` / `inv.catNotAll`, `inv.catIsResources` / `inv.catNotResources`, `inv.catIsTools` / `inv.catNotTools`, `inv.catIsCircuitry` / `inv.catNotCircuitry`, `inv.catIsSchematics` / `inv.catNotSchematics`.
- Legacy interaction hints: `LMB MOVE - RMB SPLIT/PLACE ONE - SHIFT CLICK QUICK-MOVE`; `[ F1: CARGO PACK ] [ F2: RIG & EQUIPMENT ] [ F3: CALIBRATION & SCHEMATICS ] [ F4: CODEX & LOGS ] [ F5: SYSTEM SETTINGS ]`; `[ CHARACTER ]`; category chips `[ ALL ] [ RESOURCES ] [ TOOLS & GEAR ] [ CIRCUITRY & PARTS ] [ SCHEMATICS ]`; headers `HOTBAR // QUICK ACCESS`, `PACK // 6X6 CARGO GRID`, `CREATIVE CATALOG`, `ITEM ANALYSIS`, `NOTHING IN THIS CATEGORY`; button labels `[ EQUIP TO RIG ]`, `[ CALIBRATE AT LATHE ]`, `[ SALVAGE FOR SCRAP ]`, `[ DROP STACK (Q) ]`.

Use **real item names/icons from the repo** for prototype sample data (e.g. `iron_ore`, `copper_ore`, `coal`, `crushed_ferric`, `crushed_cupric`, `strata_core`, `archive_tablet`, armors/weapons from registries, machines/circuitry items — inspect `items.json`/`ItemRegistry` and `textures/` for real keys). Where real icon textures cannot be embedded in the HTML prototype, derive faithful placeholder-free icon tiles from the actual assets (extract/crop atlas tiles or reference actual boxmodel/icon renders) — **never** generic emoji or blank boxes. Document any representative substitutions in NOTES.md.

---

## 3. Visual concept & layout

**Identity:** a **field cargo case / manifest terminal** — machined slot grid, stencil-like section typography, brass hairline framing, subtle scanned/hatch textures, warm ink, rarity accents.

**Overall composition (16:9 baseline):**
- **Top bar:** page title `CARGO MANIFEST` with manifest/serial microcopy (`SURVEY RIG // CARGO BAY 01`), search input (with search icon, clear button, live match count `inv.matchCount`), category chip row (`ALL`, `RESOURCES`, `TOOLS & GEAR`, `CIRCUITRY & PARTS`, `SCHEMATICS` with active state + counts if derivable), and `CLOSE` / `ESC`. Include the **F-key workspace nav strip** (`F1 CARGO PACK` active, `F2 RIG & EQUIPMENT`, `F3 CALIBRATION & SCHEMATICS`, `F4 CODEX & LOGS`, `F5 SYSTEM SETTINGS`, `CHARACTER` action `nav.character`) styled as key-glyph tabs, not plain bracketed text.
- **Left/main column — slots:**
  - **HOTBAR // QUICK ACCESS:** 9 slots in a single row, prominently placed (numbered 1–9 micro-labels, selected/hotbar-active states), real item icons, counts, durability bars, rarity frames.
  - **PACK // 6X6 CARGO GRID:** 36 slots in a clean 6×6 grid; slot size ~72–84px at 1080p (verify scaling), 8px gaps, crisp frames, hover/focus/selected states, count badges bottom-right, durability bars bottom, rarity corner/frame accents, tiny MK/pin/enhancement badges where applicable (keep legible).
  - Between/alongside: held-item indicator (`inv.held`) showing what is on the cursor when dragging (in the prototype, show a held-stack ghost attached to cursor as an overlay).
  - **Creative catalog:** when `inv.creative` is true, a catalog panel/tab area displays searchable/filtered entries (`inv.catalog`) with action `inv.slotCatalog`; design its collapsed/expanded layout in the shell (panel below or side drawer), ensure it does not crowd normal survival inventory; if creative is a mode-controlled screen state, design both survival and creative variants.
  - **Empty states:** when a category/search yields no items, show designed empty state with icon + `NOTHING IN THIS CATEGORY` (or no matches copy with `CLEAR FILTERS`), not blank cells.
- **Right column — ITEM ANALYSIS panel (selected/focused item):**
  - Header with small label `ITEM ANALYSIS`, selection slot icon (`inv.selIcon` / `inv.selPreview`), item name (`inv.selName`), tier/type line (`inv.selTierType`), category label (`inv.selCat`), facts list (`inv.selFacts`) with real stats/durability/mk/pins/enhancements, rarity treatment.
  - Context action buttons (stacked or footer group, with clear enabled/disabled + reason):
    - `[ EQUIP TO RIG ]` (`inv.equipHeld`, shown when `inv.selIsArmor`, also works on held item; verify held vs selected semantics in `Screens.java` and label truthfully — legacy binds held actions; note in NOTES),
    - `[ CALIBRATE AT LATHE ]` (`inv.calibrate`, enabled per `inv.canCalibrate`, disabled tooltip explains why e.g. no lathe nearby / not calibratable),
    - `[ SALVAGE FOR SCRAP ]` (`inv.salvage`, enabled per `inv.canSalvage`, disabled reason),
    - `[ DROP STACK (Q) ]` (`inv.dropHeld`, only valid while holding a stack; disabled otherwise with reason).
  - `inv.actionNote` status/feedback line (e.g. `EQUIPPED — ...`, `SALVAGED 1 ...`, `CANNOT EQUIP: ...`) styled as a console readout / toast-in-panel, icon+text pairing for warnings.
  - Bottom interaction cheat-sheet: `LMB MOVE · RMB SPLIT/PLACE ONE · SHIFT-CLICK QUICK-MOVE · Q DROP` with key glyph styling.
- **Tooltips (hover and keyboard focus):** item name, tier/type, rarity, count, durability, key facts, maybe action hint; clamp inside viewport; styled per kit.
- **Held stack / drag overlay:** floating item icon + count badge + rarity border at cursor, slight lift/shadow, source slot ghosted; valid drop target highlights with brackets; invalid target shows rejection state; dropping outside panel/window triggers world drop if real implementation supports it (otherwise design explicit drop button/zone; verify behavior in `Inventory.java`/`InputController` and document).

---

## 4. Required states & interaction flows (render all key states)

1. **Default populated inventory** — hotbar + 6×6 pack with a varied, realistic set of items (mix of resources, tools/weapons, circuitry, schematics, armor; counts, a damaged item with durability bar, rare/epic items, a pinned/enhanced item), one item selected; analysis panel filled; clean no-held state.
2. **Hover on a slot** (tooltip) and **keyboard focus-visible on a slot** (ring + analysis maybe updates on focus or selection — define clearly).
3. **Selected slot + item analysis** with equip button visible for armor (`inv.selIsArmor`) and one disabled action example with tooltip explaining.
4. **Held stack / drag in progress** — cursor carrying a stack, source slot ghosted, valid drop target highlighted; second frame showing invalid/merge behavior or split prompt.
5. **Right-click split/merge** — visual state showing split half or place-one behavior (e.g. two stacks / cursor badge `x1`), plus hint.
6. **Filtered category** — e.g. `RESOURCES` active chip with matching subset and counts; **search active** with match count and highlighted matches; **empty state** for a category/search with no matches.
7. **Creative catalog open** — `inv.creative` state with catalog panel/list, one item hovered; `inv.slotCatalog` interaction affordance.
8. **Action feedback states** — actionNote showing equip success, salvage result, and a refusal/error (e.g. cannot salvage, pack full); disabled buttons have visible explanation.
9. **Held stack + characterize/equip button states** (canCalibrate false/true, canSalvage false/true).
10. **Hover / pressed / focus states** for category chips, search input with caret/clear, action buttons, F-key nav tabs.
11. **Item tooltip rare/epic variant** with long facts text wrapping cleanly.
12. **Reduced-motion variant**.

Keep interaction truthfulness: prototype should implement slot selection, category filtering, search filtering, holding/dragging a stack, split/merge demonstration, and action-note changes so reviewers can feel the flows. You may script representative data in `app.js`; production bindings are documented separately.

---

## 5. Interaction contract & authoritative semantics (document in NOTES)

- **Slot indexing:** confirm mapping between UI slots and `PlayerInventory` (9 hotbar + 36 pack); document index order (row-major 0..35 for pack; hotbar 0..8) and which action fires (`inv.packSlot` / `inv.hotbarSlot` with index payload; mark payload convention as proposal if implementation differs).
- **Left click:** pick up whole stack from slot; click empty or compatible slot to place/merge; click different item slot to swap (classic inventory) — verify exact `Inventory.java` behavior and mirror in prototype/NOTES. Left click with held stack on world? Drop semantics per real handling; design `Q` / drop button and drag-out.
- **Right click:** pick up half from slot; with held stack right-click places one into empty/compatible slot (or splits); mirror real behavior, state clearly.
- **Shift-click:** quick-move between hotbar and pack (or pack to hotbar), preserving semantics; show tooltip hint.
- **Drag & drop:** real pressed-move-release path, no stale hover, no item loss; if released on invalid area, stack returns to origin / stays held per implementation; document.
- **Drop to world:** only via valid drop path if supported (`inv.dropHeld` confirmed real action) — dropping outside the window/panel must not destroy items silently; design confirmation/known behavior.
- **Item facts:** authoritative durability, count, MK, pins, enhancements, rarity; no fabricated stats. Use sample values in prototype clearly disclosed.
- **Equip/salvage/calibrate:** enabled states solely from real view-model flags (`inv.selIsArmor`, `inv.canCalibrate`, `inv.canSalvage`, held state); never dead; disabled tools explain why via tooltip/inline reason.
- **Keyboard/gamepad:** arrow keys navigate slot grid + hotbar logically (2D grid movement for pack, row for hotbar); Enter/Space pick/place (with modifier keys for split if supported or action menu); F-key tabs; Tab/Shift+Tab focus; search typing; gamepad D-pad navigate, A pick/place, X/Y contextual action mapping if real (else document), shoulder buttons switch category tabs; Esc closes top layer (held stack first? If holding a stack, Esc should not delete it — verify/return stack; document).
- Cursor grab/free: opening inventory frees cursor, pauses gameplay input (no weapon fire), closing re-grabs if appropriate; alt-peek behavior preserved; UI consumes mouse.
- No click-through to world; inputs consumed while open.

---

## 6. Visual details & craft

- **Slot design:** layered surface (inset dark recess + subtle inner shadow/hatch), hairline borders, rarity frame/glow variants g0–g4 (use token colors; ensure selected/hover/focus states remain distinct from rarity). Rarity must not be color-only — pair with frame corner style / subtle marker or tooltip text.
- **Icons:** real game art; crisp at 1x/2x; consistent optical inset within slot; stack counts with tabular mono and dark backing for legibility over icons; durability bar thin bottom inset with color + tick or numeric tooltip; MK/pin/enhancement micro-badges.
- **Typography:** section headers engraved micro caps; item name in strong body/heading; stats in mono; key hints in key glyphs.
- **Depth & atmosphere:** panel material according to system (glass/framed, brass hairlines, corner brackets, subtle noise/scanline/grid); backdrop world dimmed behind inventory with a coherent scrim so cargo panel reads clearly.
- **Focus:** visible survey-bracket focus ring around slots/chips/buttons; no focus loss when filtering.
- **Transitions:** panel open/close 160–220ms; slot hover 80–100ms; held item pickup subtle scale/lift 90ms; buttons 90–120ms; filter list update immediate with small fade; reduced-motion variant.

---

## 7. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: layout must keep hotbar + 6×6 pack + analysis usable without clipping: reduce slot size appropriately or move analysis panel to a collapsible/secondary column; no horizontal scroll; primary actions still visible; test long item names/stats wrapping.
- At 140% scale: 6×6 grid + hotbar + panel must rearrange gracefully (e.g. analysis panel stacks below or becomes scrollable/collapsible; grid scales); verify slots not clipped by panel borders and held item/tooltip stays within viewport.
- At 3440×1440: do not stretch slots massively; anchor cargo console with max width, let atmospheric world show at sides; maintain composition balance.

---

## 8. RmlUi 6 mapping notes (required in NOTES.md)

- Slot grid as RML elements with list/data-model bindings (`inv.pack`, `inv.hotbar`, `inv.catalog`); icon textures registered in RmlUi (atlas/texture IDs) — specify how real item icons (CUBE/WEAPON/GLYPH) are provided to RmlUi (pre-rendered icon atlas tiles or texture references), resolution @1x/@2x.
- Held-stack overlay must render above all panels/cursor and track real cursor position; specify z-order and pointer-events/input capture; drag ghost doesn't steal hit tests.
- Tooltip positioning/clamping and hover/focus binding.
- Hit-testing caveat from legacy toolkit: avoid coordinate offsets with scroll containers; design coordinates/transform requirements for UI scale & DPI.
- RCSS: gradients/borders/shadows/transitions for slot states; custom decorator/ninepatch needs for chamfer/hatch/rarity frames; icon atlas source.
- Search input caret/selection/clear; IME/paste.
- Performance: avoid per-frame DOM rebuild; update item cells only on inventory change; bounded 45+ slots.

---

## 9. Deliverables

```text
design/rmlui/11_inventory/
  index.html
  styles.css
  app.js
  assets/                    ← real/derived item icons, textures, glyphs, fonts
  screenshots/
    1920x1080_default.png
    1920x1080_slot_hover_tooltip.png
    1920x1080_slot_focus_analysis.png
    1920x1080_drag_held_valid_target.png
    1920x1080_split_or_merge_state.png
    1920x1080_filtered_category.png
    1920x1080_search_no_results.png
    1920x1080_creative_catalog.png
    1920x1080_action_note_error.png
    1920x1080_disabled_actions_tooltips.png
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

- [ ] Feels like a distinctive field cargo console — tactile slots, strong hierarchy, consistent with STRATA art direction.
- [ ] 6×6 pack + 9-slot hotbar + search/categories + item analysis + creative catalog + F-key nav strip all present and accurate to real bindings/actions.
- [ ] Real icons (or faithful real-asset-derived) used; rarity, stack count, durability, selection/hover/focus, held stack visuals all covered; no placeholder/emoji icons.
- [ ] Drag/drop, split/merge, shift-click quick-move, drop-to-world flows designed and truthfully documented; no item-loss edge cases.
- [ ] Equip/calibrate/salvage/drop actions with real enabled conditions and clear disabled explanations; `inv.actionNote` states designed.
- [ ] Empty/no-results states, creative mode, hover/focus/pressed/dragging, tooltips all rendered.
- [ ] Keyboard/gamepad navigation model documented; focus visible; input isolation/cursor grab described.
- [ ] 1280×720 → 3440×1440 + 80/100/140% verified with zero clipping/overlap.
- [ ] At least two visual critique/fix passes after inspecting screenshots.
- [ ] `NOTES.md` complete with data/action contract, authoritative semantics, slot indexing, RmlUi mapping, icon atlas plan, sample-data disclosures, risks.
