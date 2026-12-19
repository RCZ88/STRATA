# 11 — CONTROLS / KEYBINDS PAGE (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `05_SETTINGS_SHELL_AND_ROWS.md` (reuse shell components, key glyph chips, modal, toast, focus rules).
> **Output folder:** `design/rmlui/10_controls/`

---

## 1. Assignment

Design the **Controls / Keybinds** page: an instrument-grade key mapping console listing all **49 input actions**, grouped logically, with current key glyphs, live conflict detection, click-to-rebind modal, reset-to-defaults, gamepad glyphs, and the IME guard helper. It must look like a precision control panel and make rebinding feel fast, obvious, and safe (focus trap, Esc cancels, conflict warnings).

---

## 2. Real content, actions & sources

Inspect:
- `src/main/java/bf/game/Keybinds.java` — enum `InputAction` (49 entries), default keys, display names, category context (read comments near the enum for intended meanings).
- `src/main/java/bf/ui/prod/Screens.java` — controls screen view-model (`kb.*`), conflict detection, rebind flow, reset, IME guard, gamepad status.
- `src/main/resources/ui_documents/prod/controls.json` — legacy structure/copy.
- `src/main/resources/ui_theme.json`, `src/main/resources/fonts/`.
- `src/main/resources/rmlui/keybind.rml` — legacy prototype (to surpass).

### Authoritative actions

`kb.rebind` (row click → enter capture / apply new key), `kb.reset` (reset defaults; confirm if needed), `kb.imefix` (`FIX CTRL+SPACE` IME guard helper), `nav.graphics`, `nav.display`, `nav.camera`, `nav.audio`, `nav.sim`, `nav.controls` (tab navigation), `nav.pause` (close/back).

### Bindings

- `kb.rows` — repeating rows with fields: `item.action` (display name), `item.key` (current key label/glyph), `item.rowConflict` (conflict state visible), `item.rowOk` (ok state visible).
- `kb.conflicts` — conflict count/summary line, e.g. `0 CONFLICTS` or `1 CONFLICT — SPRINT / ...` (prototype sample).
- `kb.gamepad` — gamepad connection/status line, e.g. `GAMEPAD: NOT CONNECTED` / `XBOX CONTROLLER CONNECTED` (prototype sample unless real data).
- `kb.imeGuard` — IME guard helper copy/status (e.g. `CTRL+SPACE MAY BE CAPTURED BY THE OS IME` / `ACTIVE`).
- `kb.rebindHint` — instruction line (e.g. `CLICK A BINDING TO REBIND · PRESS ESC TO CANCEL`).
- Legacy static texts: title `CONTROLS`, tabs, `RESET DEFAULTS`, `CLOSE`, `{action}`, `{key}`, `CLICK TO REBIND`, `FIX CTRL+SPACE`.

### All 49 actions & defaults (group them for design; verify labels/display names from code)

- **Movement / Traversal:** `FORWARD` (W), `BACK` (S), `LEFT` (A), `RIGHT` (D), `JUMP` (SPACE), `SNEAK` (LEFT_SHIFT), `SPRINT` (LEFT_CONTROL), `SPRINT_ALT` (RIGHT_SHIFT), `DODGE` (Q), `STEP_ASSIST` (O), `FLY` (F), `HEIGHT_STEP` (Y).
- **Combat / Interaction / Suit tools:** `ATTACK` (MOUSE_LEFT), `USE` (MOUSE_RIGHT), `PICK` (MOUSE_MIDDLE), `BLOCK` (B), `HEAL` (N), `LANTERN` (L), `VISOR` (K), `REWIND` (Z), `ROTATE` (R), `SHAPE` (G), `SHAPE_ALT` (V), `SHAPE_EXIT` (X).
- **Workspace / Hotbar:** `INVENTORY` (E), `CONSOLE` (T), `PAUSE` (ESC), `SLOT_1`–`SLOT_9` (`1`–`9`).
- **System / Diagnostics / View:** `DEBUG_OVERLAY` (F3), `PROFILER` (F4), `PERF_DUMP` (F9), `DEBUG_VIEW` (P), `CULL` (F12), `VIEW` (F5), `HIDE_HUD` (F1), `SCREENSHOT` (F2), `FULLSCREEN` (F11), `TRACE` (F8), `REGISTRY_RELOAD` (F6), `REGISTRY_SAVE` (F7).

> **Design note from Keybinds.java:** F10 is the RTX voxel-GI hotkey and is intentionally not in this action list; `DEBUG_VIEW` uses `P` to avoid a conflict. When grouping/ordering, keep the 49 real actions only — do not add/remove actions. Use human-friendly display labels (e.g. `DEBUG OVERLAY`, `HIDE HUD`, `SLOT 1`) while showing the action identity in tooltip/subtitle where helpful. Verify exact grouping against code if categories exist; otherwise use the logical groups above and document them as design grouping.

---

## 3. Visual concept & layout

**Identity:** a **control deck / machined key console**.

Use the settings-style shell with `CONTROLS` as the active category tab (left nav rail). Because this page has 49 rows and no text search binding in the data model, design for efficient scanning:

- **Top header:** back/close with `ESC` glyph, title `CONTROLS` / `CONTROL DECK`, short hint line (`kb.rebindHint`), status cluster: conflicts pill (`kb.conflicts` with icon+label; green check when 0, warning when >0), gamepad status (`kb.gamepad`, icon + text), maybe save-state note (`BINDINGS PERSIST ON CHANGE` if true — verify; otherwise omit/word accurately).
- **Keyboard map overview (optional but recommended distinctive module):** a compact stylized keyboard + mouse diagram (60% board layout, mouse with L/R/M buttons) highlighting bound keys with tiny action labels or heat ticks; hovering/focusing a binding row can highlight its physical key in the diagram in the prototype. This is explanatory; must not become a dead interactive control (if not clickable, mark non-interactive). In implementation, if too costly, make it a static high-craft schematic; document in NOTES. It gives the page a real signature and helps players see keyboard coverage.
- **Main list — grouped action rows:**
  - Group containers with engraved section headers (Movement, Combat & Tools, Workspace & Hotbar, System & Diagnostics) and counts (e.g. `MOVEMENT — 12 BINDINGS`), each scrollable as one page (single scroll container, sticky section headers optional).
  - Each **keybind row** (`kb.rows` item) anatomy:
    - left: action display label (strong) + optional tiny mono action key/id or category micro-tag; small icon for category if useful.
    - right: **key glyph cap** (large, tactile, machined keycap with key name/glyph; mouse glyphs for MOUSE_LEFT/RIGHT/MIDDLE, modifier combos as separate caps where applicable) — this is the primary interactive element; the whole row is clickable to rebind (`kb.rebind`). Show `CLICK TO REBIND` microcopy on hover/focus, or a subtle pencil/rebind icon.
    - conflict state: if duplicate binding exists, row shows `rowConflict` state: amber/red conflict badge `CONFLICT` + icon + explanation text naming the other action (use `kb.conflicts` summary + row styling; rowConflict flag only exists in legacy binding, so show row-level conflict styling + global summary).
    - ok state: subtle check/neutral indicator (`rowOk`) — don't clutter every row with a loud green check; consider showing ok only on recently changed/validated rows. Document the choice.
  - Hover/focus-visible/pressed states: keyboard focus ring around the keycap/row; row selected for capture has active amber outline + pulsing indicator.
- **Right-side context rail (optional, wide screens)** or bottom strip:
  - **Rebind hint card** (`kb.rebindHint`) with steps: `1. SELECT A BINDING  2. PRESS A KEY OR MOUSE BUTTON  3. ESC CANCELS` plus gamepad navigation reminder.
  - **IME guard card** (`kb.imeGuard`): explains OS/IME capturing Ctrl+Space; `FIX CTRL+SPACE` button (`kb.imefix`) with clear effect note; status indicator if guard applied/available. Must look like an instrument advisory, not an error unless actually conflicting.
  - **Gamepad card** (`kb.gamepad`): connection status + fixed controller mapping glyph legend (A/B/X/Y, D-pad, bumpers, sticks) if the gamepad mapping is fixed; show as informational and mark sample if not real.
  - If right rail makes 1280×720 cramped, collapse it into a horizontal strip above/below list or a collapsible info panel; document behavior.
- **Footer:** `RESET DEFAULTS` (quiet, with confirm modal), `CLOSE` / back (`nav.pause`), conflict summary repeated maybe. There is no Apply/Revert pair in controls data; bindings persist on change (verify `Screens.java`; if saving is explicit, design Save/Apply accordingly and note discrepancy). If reset requires confirmation, use shared confirm modal (`RESET CONTROLS TO DEFAULTS?`).

---

## 4. Capture modal & rebind states (must be fully designed)

1. **Default clean** — 49 rows grouped, default keys shown as keycaps, `0 CONFLICTS`, gamepad status, IME card, hover/focus examples.
2. **Row hover + keyboard focus-visible** — clearly distinct; focus shows keycap highlight + row ring; optional keyboard map highlight.
3. **Rebind capture modal** — center/inline overlay on a scrim (prefer a focused modal card):
   - Title `REBIND ACTION` / action display name + current key → `PRESS A KEY OR MOUSE BUTTON`.
   - Large animated capture target / listening indicator (subtle pulse; reduced-motion static).
   - `ESC CANCEL` affordance + hint that Esc cancels capture (do not bind Esc accidentally in prototype).
   - Shows action description/category.
   - Momentary `WAITING FOR INPUT…` state; accessible live region.
4. **Conflict state during/after rebind** — if pressed key is already bound (e.g. reassign `LEFT_SHIFT` or `W`):
   - Conflict warning panel inside modal or row-level after: `CONFLICT: [KEY] IS ALREADY BOUND TO [ACTION]` with options `REPLACE` (and clear what happens to the other action — likely becomes unbound/conflict?) / `CANCEL`. If the real system only flags conflicts without auto-swap, design the warning truthfully and document the proposed flow clearly (mark proposed vs existing behavior). At minimum design the conflict row state + summary + resolution path.
5. **Rebind success** — modal closes, keycap updates with a small confirmation pulse; row briefly shows updated/ok state; toast `BINDING UPDATED — [ACTION] → [KEY]`.
6. **Conflict summary state** — global conflict pill amber/red, rows flagged, `kb.conflicts` copy e.g. `1 CONFLICT DETECTED`; show how player resolves.
7. **IME guard / FIX CTRL+SPACE** — default state and activated state with feedback; if it opens OS instructions or triggers a command, reflect real behavior truthfully in NOTES.
8. **Reset defaults confirm modal** — `RESET CONTROLS TO DEFAULTS?` body notes all custom bindings will be replaced; `RESET DEFAULTS` danger-primary vs `CANCEL`; after reset toast.
9. **Gamepad connected vs disconnected** states (`kb.gamepad`), plus **keyboard-only** layout.
10. **Reduced-motion** state.

---

## 5. Interaction & input contracts

- Mouse: click row/keycap → open capture modal (`kb.rebind`); capture modal listens for next key/mouse button (except Esc which cancels). Clicking outside modal cancels or is blocked — prefer scrim click cancel with clear behavior, document.
- Keyboard: Tab/Shift+Tab through rows and buttons; Enter/Space on a focused row starts capture; while capture modal open, focus trap inside modal, Escape cancels capture, next key/mouse button assigns; conflict flow is keyboard operable.
- Gamepad: navigate rows with D-pad/stick, A opens capture; gamepad capture semantics per implementation (if gamepad buttons can be bound, design it; otherwise capture only keyboard/mouse and document). B closes modal.
- On-screen key glyphs: distinct caps for single letters, modifiers (`LEFT SHIFT` → `L-SHIFT` / `SHIFT` label with left/right distinction clear), mouse buttons with mouse icons, function keys, numbers. Keep glyphs legible and consistent; do not use emoji. Provide glyph assets/spec.
- Long action lists: scroll smoothly; keyboard focus scrolls row into view; section headers readable; no hidden rows under pinned footer.
- Live updates: conflict count and row states update immediately after rebind; gamepad status reflects connection changes.
- Persistence: reflect real behavior (probably immediate persist + `Settings`/keybinds file); show a brief `SAVED` confirmation or toast if helpful; document actual mechanism.

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: two-column (list + right info rail) may collapse info cards to a top/bottom summary strip; rows compact but ≥44px hit area; list scrolls under pinned footer; no clipping of keycaps/labels.
- At 140% scale: long action names + keycaps don't collide; wrap or truncate with tooltip gracefully; modal fits.
- Ultrawide: cap list width or let right rail use space meaningfully; avoid overly wide rows (use readable columns).
- All interactive targets ≥ 40px (rows/caps); modal primary actions large.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Complete table of all **49 actions**: enum name, design display label, default key, group, proposed keyboard-map highlight region, capture restrictions (e.g. reserved keys if any, mouse buttons allowed, Esc always cancels).
- Binding fields consumed: `kb.rows` (`item.action`, `item.key`, `item.rowConflict`, `item.rowOk`), `kb.conflicts`, `kb.gamepad`, `kb.imeGuard`, `kb.rebindHint` — type/format/example.
- Actions: `kb.rebind`, `kb.reset`, `kb.imefix`, `nav.*` — triggers, confirmations, state transitions.
- Capture + conflict state machine: idle → capturing → captured-valid / captured-conflict → applied/cancelled; Esc behavior; persistence notes; mark proposed enhancements (replace flow, per-row reset) explicitly vs existing handlers.
- Sample/demo disclosures: gamepad connection line, conflict example.

---

## 8. RmlUi 6 mapping notes

- Keycap component: RCSS styling vs ninepatch/decorator for machined cap; provide @2x assets if texture-based. Mouse glyphs and modifier caps assets.
- Keyboard mapper diagram: static SVG/PNG with highlight overlays in prototype; if live highlight implemented, use overlay rects/textures driven by focus/hover bindings; document complexity and fallback to static schematic.
- Capture modal focus trap & global key capture conflict with game keybinds (input routing must route to UI when open, Esc consumed by modal; document ordering).
- Scroll list with many rows: element recycling not needed for 49 rows, but avoid per-frame rebuilds; data model list updates on rebind only.
- Reduced-motion pulse; live-region announcements for capture/conflict.

---

## 9. Deliverables

```text
design/rmlui/10_controls/
  index.html
  styles.css
  app.js
  assets/                    ← keycap/mouse/gamepad glyph sources, keyboard map diagram
  screenshots/
    1920x1080_default.png
    1920x1080_hover_focus.png
    1920x1080_capture_modal.png
    1920x1080_conflict_warning.png
    1920x1080_conflict_summary_state.png
    1920x1080_rebind_success_toast.png
    1920x1080_ime_guard_fixed.png
    1920x1080_reset_confirm.png
    1920x1080_gamepad_connected.png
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

- [ ] All **49 real actions** listed with correct default keys, logical grouping, and no invented/removed actions.
- [ ] Key glyphs (keyboard, mouse buttons, modifier distinctions, gamepad) are crisp, consistent, readable, not emoji.
- [ ] Capture modal, conflict warning, conflict summary, success feedback, reset confirm, IME guard, gamepad states all designed and interactive.
- [ ] Esc cancels capture; modal traps focus; keyboard/gamepad navigation documented.
- [ ] Conflict resolution flow truthful and clearly marked if proposed; zero-dead-control rule respected.
- [ ] Keyboard map / visual signature module adds value without becoming fake interactivity.
- [ ] 1280×720 → 3440×1440 and 80/100/140% verified; 49 rows scroll with pinned footer, no clipping.
- [ ] At least two critique/fix passes after screenshot inspection.
- [ ] `NOTES.md` complete: 49-action table, bindings/actions/state machine, RmlUi mapping, assets, proposed vs existing behavior.
