# 14 — ARMOR / CHARACTER / EQUIPMENT (RIG & EQUIPMENT) (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the frontend-design skill.
> **Output folder:** `design/rmlui/13_armor_character/`

---

## 1. Assignment

Design the **Rig & Equipment** page (and its linked **Character** sheet view): the player's reclamation rig fitting bay with 4 armor slots around a true 3D boxmodel/paperdoll preview area, armor picker + candidate-vs-worn comparison, set bonuses, hazard resistances, sockets/pins, equip/unequip flows, and character vitals/stat readouts.

This is the page where the player's **suit** is the hero. Make it feel like a vanguard industrial exosuit maintenance bay — tactile, protective, technical, with real armor pieces and honest stats.

---

## 2. Real content, actions & sources

Inspect:
- `src/main/java/bf/item/Equipment.java` — 4 slots `HEAD`, `CHEST`, `LEGS`, `FEET`; `DR_total` capped at 0.75; poise set bonus ×1.25 at 2+ pieces; 4-piece hazard immunity pulse; broken pieces can never be equipped; dominant set/pieces count; hazard resistances (gloom, thermal, pressure, thin air).
- `src/main/java/bf/game/ArmorRegistry.java` (+ `armor.json` / items data) — real armor pieces, sets, slots, stats, icons/boxmodels, MK tiers.
- `src/main/java/bf/ui/prod/Screens.java` — armor/character view models (`armor.*`, `char.*`), actions, picker/selection/equip/unequip logic, full-pack refusal handling.
- `src/main/java/bf/ui/Inventory.java` or legacy armor screen rendering — how the boxmodel/paperdoll preview (`armor.dollArea`) and GL side-channel clipping worked.
- `src/main/resources/ui_documents/prod/armor.json` and `character.json` — legacy layout, actions, bindings.
- `src/main/resources/ui_theme.json`; `src/main/resources/boxmodels/` for armor model references; `src/main/java/bf/gfx/ItemIcons.java`.

### Authoritative actions

- `armor.slotClick` — click an armor slot (opens/selects picker for that slot).
- `armor.pickSelect` — select a candidate in the picker.
- `armor.equipSelected` — equip the selected candidate (`EQUIP`).
- `armor.equipHeld` — equip the held piece (`[ EQUIP HELD PIECE ]`).
- `armor.unequipSlot` — unequip a worn slot (returns to pack; refuses safely if pack full).
- `armor.pickerClose` — close picker.
- Navigation: `nav.armor`, `nav.character`, `nav.inventory`, `nav.crafting`, `nav.codex`, `nav.graphics`, `nav.close`.
- Character view: navigation actions only in legacy; character data comes from bindings.

### Bindings / view model

**Equipment view (`armor.*`):**
- `armor.slots` list — 4 slot entries (fields include slot label `{label}`, equipped item name `{name}`, icon `item.icon` / visibility `item.sel`, etc. — inspect template in `armor.json`/Screens.java).
- `armor.sockets` list — socket/pin info (3-socket law/pins — inspect `Screens.java`/`Equipment`/armor data for real semantics; design panel bound to this list without inventing rules).
- `armor.picker`, `armor.pickerOpen`, `armor.pickerClosed`, `armor.pickerEmpty`, `armor.pickerTitle` — picker visibility, candidates list (icon, mk, name, count via `{icon}`, `{mk}`, `{count}` etc.), empty state, title per slot.
- Candidate comparison (`armor.cmp*`): `armor.cmpName`, `armor.cmpMk`, `armor.cmpDef`, `armor.cmpDr`, `armor.cmpPoise`, `armor.cmpSet`, `armor.cmpHazGloom`, `armor.cmpHazPressure`, `armor.cmpHazThermal`, `armor.cmpHazThinAir`, plus current/worn counterparts visible in labels (`CANDIDATE:` vs `WORN NOW:`; legacy binds `armor.cmpCur` for worn name; current stats likely via main panel/stats).
- Summary stats: `armor.held` (held piece/drag context text), `armor.hp`, `armor.poise`, `armor.defense`, `armor.dr`, `armor.set`, `armor.setPieces`, `armor.gridLoad`, `armor.hazGloom`, `armor.hazPressure`, `armor.hazThermal`, `armor.hazThinAir`.
- ID `armor.dollArea` — 3D boxmodel paperdoll preview region (GL side-channel in implementation; in prototype use a dedicated preview frame with a high-quality mock suited to the game — real armor boxmodel-style silhouette/rendering or real asset crop, no generic placeholder).
- Legacy texts: `RIG & EQUIPMENT`, `VANGUARD RECLAMATION RIG - LIVE FITTING`, `[ EQUIP HELD PIECE ]`, `ARMOR FITTING PICKER`, `CANDIDATE:`, `WORN NOW:`, stat labels `DEF`, `DR%`, `POISE`, `SET`, `GLOOM`, `THRM`, `PRESS`, `AIR`, `EQUIP`, `{}`.

**Character view (`char.*`):**
- `char.mode`, `char.hp`, `char.stamina`, `char.poise`, `char.dr`, `char.defense`, `char.set`, `char.describe`, `char.heldName`, `char.hotbar` list (icon/count).
- Legacy texts: `CHARACTER`, `VITALS`, `HEALTH`, `STAMINA`, `POISE`, `DEFENSE`, `DAMAGE REDUCTION`, `FLAT DEFENSE`, `ARMOR SET`, `SUIT REPORT`, `HOTBAR SNAPSHOT`, `IN HAND`.

**F-key workspace nav strip:** F1 Cargo Pack, F2 Rig & Equipment (active), F3 Calibration & Schematics, F4 Codex & Logs, F5 System Settings, `CHARACTER` (toggles character sheet).

---

## 3. Visual concept & layout

**Identity:** **VANGUARD RECLAMATION RIG — live fitting bay**. Think industrial exosuit maintenance gantry meets field instrumentation: brass/verdigris frames, hazard-stripe micro-accents used sparingly, measured survey brackets around the paperdoll, suit telemetry in mono, warm amber energy highlights, cool teal cryo/hazard readouts.

Choose one coherent layout (document rationale):

**Option A — Equipment view (3-zone):**
1. **Left / center-left — Fitting frame (hero):** framed 3D preview region (`armor.dollArea` in implementation) with a surveyed viewport, corner brackets, subtle grid/scanline/grain, labeled `LIVE FITTING` LED, maybe silhouette plate. Around the preview: 4 armor slots positioned anatomically or as a clean vertical "rig rack":
   - HEAD (helmet), CHEST (cuirass), LEGS, FEET — each slot shows slot label, equipped item icon/name, empty state (`EMPTY — NO HEAD PIECE` + ghost slot silhouette), hover/focus/selected, click opens picker (`armor.slotClick`).
   - Show equipped item's real icon or name; empty slots designed intentionally.
2. **Right — Rig telemetry & context:**
   - **Protection readouts:** DEFENSE, DAMAGE REDUCTION (`armor.dr` with cap 0.75 note), POISE, HP; **SET** module (`armor.set`, `armor.setPieces`, set bonus status: 2+ poise bonus ×1.25, 4-piece hazard immunity pulse; show which threshold is active/unmet using icon + text, not color only).
   - **Hazard resistances:** four rows/gauges GLOOM, THERMAL, PRESSURE, THIN AIR with values (`armor.haz*`), icon + label + meter; show 4-piece hazard immunity state clearly when applicable.
   - **Sockets / pins** panel bound to `armor.sockets` (3-socket law/pins) — read actual semantics from code before writing labels; show socket slots, pinned/empty states, and real rules in tooltip/copy.
   - **Held piece / quick actions:** `armor.held` context with `[ EQUIP HELD PIECE ]` (`armor.equipHeld`, disabled when nothing held/not equippable with reason), `armor.gridLoad` readout, `UNEQUIP` control for worn slots (`armor.unequipSlot`, clear affordance on each worn slot or in telemetry panel). If pack is full, unequip refusal feedback designed (inline/toast) — no item loss.
   - **Character switch** button/tab to `nav.character` (character sheet view).
3. **Armor Fitting Picker (modal / side drawer over right side or center):**
   - Appears when a slot is clicked (bound to `armor.pickerOpen`).
   - Title (`armor.pickerTitle`, e.g. `ARMOR FITTING PICKER // HEAD`), close `armor.pickerClose` with `ESC`.
   - Candidate list (`armor.picker`): real armor candidates for that slot with icons, name, MK badge, count, maybe set tag; selected candidate state; hover/focus; empty state (`armor.pickerEmpty` e.g. `NO CANDIDATES FOR THIS SLOT` with guidance); if many candidates, scrollable.
   - **Compare panel:** `CANDIDATE:` selected item (`armor.cmpName`, `armor.cmpMk`) vs `WORN NOW:` (`armor.cmpCur`/current values) across `DEF`, `DR%`, `POISE`, `SET`, `GLOOM`, `THRM`, `PRESS`, `AIR` — use **delta cues** (▲/▼ with explicit +/− numbers and icon labels, not color alone) to show improvement/tradeoff. Values from `armor.cmp*`; worn counterparts from current stats/current set — mark how prototype mirrors real data.
   - Primary `EQUIP` (`armor.equipSelected`) enabled only when a valid candidate is selected and equippable (broken piece disabled with reason); secondary `CANCEL`/close; focus trap; Esc closes picker first.
   - If picker is implemented as a right-side drawer, keep rig preview visible for context; if modal, scrim the background. Either is acceptable — document.

**Option B — Split view with persistent Character sheet:** if you choose to show equipment and character sheet side-by-side instead of a toggle, ensure both have room at 1280×720; otherwise use the explicit `CHARACTER` toggle for a dedicated **Character sheet view**:
- Character sheet should feel like a **pilot dossier / vitals board**: vitals (HEALTH with bar, STAMINA, POISE), defenses (DAMAGE REDUCTION, FLAT DEFENSE, ARMOR SET + pieces), SUIT REPORT (`char.describe` rich text block), mode (`char.mode`), IN HAND held item (`char.heldName` + icon), HOTBAR SNAPSHOT 9-slot strip with icons/counts.
- Clear way back to Rig & Equipment (`nav.armor`), F-key strip consistent.

---

## 4. Required states (render all)

1. **Default equipment view — partially outfitted** (e.g. 2–3 pieces worn, one slot empty) with realistic real armor pieces/icons, stats/hazards/set state, paperdoll mock showing equipped pieces (or representative suit figure), clean telemetry.
2. **Full 4-piece set / 4-piece set bonus active** (hazard immunity pulse indicator) vs **no armor / empty slots** state — show empty slots intentionally styled and zeroed stats.
3. **Slot hover / keyboard focus-visible** on armor slot and on picker/unequip buttons.
4. **Picker open — candidate list with selected candidate** and comparison deltas (positive/negative).
5. **Picker open — no candidates empty state**; **broken/unusable candidate disabled with reason** if applicable.
6. **Picker open — long list scrolled + focus** (scroll/hit-test safe).
7. **Equip success** feedback (toast/actionNote) and **unequip success**.
8. **Unequip refused — pack full** error state with clear reason; item not lost.
9. **Equip held piece** available/disabled states.
10. **Sockets/pins panel** populated vs empty (whatever real sockets represent; show 3-socket law/pin states accurately).
11. **Character sheet view** — vitals, stats, suit report, in-hand, hotbar snapshot; default + focused/hovered states.
12. **Search/empty not applicable** (no search in bindings; do not add fake search).
13. **Reduced-motion variant**.

---

## 5. Interaction & semantics contract (document in NOTES.md)

- Clicking a slot (`armor.slotClick`) opens the picker for that slot; clicking another slot while picker open switches candidate context (or closes/reopens per real behavior — document); picker selection (`armor.pickSelect`) updates compare; `EQUIP` (`armor.equipSelected`) equips and updates worn slots, stats, set/hazard, sockets, compare/worn values; toast/inline feedback; picker remains open or closes per implementation (verify `Screens.java`; design both possibilities and document chosen behavior).
- `armor.equipHeld`: equips held piece from cursor/inventory context; enabled only when held piece is valid armor; show `armor.held` label; refusal/feedback designed. If no held piece, disabled with reason.
- `armor.unequipSlot`: unequip worn piece to pack; if pack full, refuse safely with clear feedback (`PACK FULL — CANNOT UNEQUIP`); never destroy/lose item; confirm if needed? (non-destructive usually no confirm, but note).
- Respect 3-socket law/pins and broken-piece rule from code; never show fake sockets; if `armor.sockets` list items are interactive (pins?), document real actions/behavior — otherwise render informational.
- No drag/drop required unless real armor screen supports it; if held piece is represented via cursor/inventory, describe how `armor.held` communicates it; keep consistent with inventory held-stack behavior.
- Keyboard/gamepad: F-key strip and tabs; Tab focus order across slots → telemetry actions → nav; arrow/D-pad chooses slot/candidate; Enter/A activates; Esc closes picker or page; focus ring always visible; focus returns to triggering slot on picker close.
- Paperdoll GL region: in implementation it is a separate GL draw composited in a clipped rectangle. In prototype reserve the exact rectangular region with a frame and mock content; specify required clip rect coordinates semantics/resize scaling in NOTES (must align with RmlUi layout at all scales/DPI; hides/clears correctly when picker modal covers it, never bleeds outside bounds).
- Input isolation: cursor free, no world interaction/weapon fire; scrolling inside picker/panels handled; clicking outside modal only closes picker if specified (otherwise blocked).

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: three-zone layout may need compacting — paperdoll + slots top/left, telemetry right, picker as full-height side drawer/modal that fits without clipping; all 4 slots, 4 hazards, set module, actions remain usable; no horizontal scroll.
- At 140% scale: picker compare table must fit (stack compare rows if necessary), long armor names wrap/ellipsis cleanly, preview frame scales proportionally and doesn't push actions off-screen.
- At 3440×1440: cap content width/composition so preview isn't absurdly stretched; use world backdrop margins intentionally.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Complete binding table: `armor.*` (slots fields, sockets fields, picker list fields, pickerOpen/Closed/Empty/Title, cmp* fields, summary stats, hazards, held, gridLoad, set bits, dollArea), `char.*` (mode, hp, stamina, poise, dr, defense, set, describe, heldName, hotbar fields), and sample values used in prototype.
- Action table: all `armor.*` actions + `nav.*`; triggers, enabled conditions, feedback, confirmations.
- Semantics documented from code: 4 slots, DR cap 75%, poise set bonus 2+ ×1.25, 4-piece hazard immunity pulse, broken pieces cannot equip, sockets/pins law (describe actual behavior found), unequip-to-full-pack refusal.
- Paperdoll GL region contract: rectangle, z-order relative to panels/picker, clip behavior, DPI/scale notes.
- Prototype sample-data disclosure (armor pieces/icons/stats, picker candidates, sockets examples).

---

## 8. RmlUi 6 mapping notes

- Paperdoll preview is a GL side-channel: RmlUi document provides a measured placeholder/region (`armor.dollArea` box); implementation draws boxmodel into that rect with scissor/clip. Document exact layout hooks, resizing, and z-order rules. In prototype show a high-quality mock in the reserved frame.
- Armor icons: real icons from ItemIcons/textures; provide @2x crisp assets or texture atlas tiles.
- Picker as modal/drawer within RmlUi document; focus trap, scroll list, candidate list bindings; z-order above content but below tooltips? Decide/document (tooltips should render above picker; toasts above).
- Compare table: reuse stat row components; delta indicators (icon/label + number) not color-only; wrapping behavior.
- Hazard/set gauges: progress/meter components; custom decorator needs for segmented bars/glow.
- Sockets/pins: styled slots based on real list data.
- Animations: equip slot glow/flash 150–200ms, picker open 180–220ms, selection 100–140ms, preview ambient subtle; reduced-motion variant.
- Performance: preview rendering budget noted (GL boxmodel render should not inflate frame cost; measure in implementation report).

---

## 9. Deliverables

```text
design/rmlui/13_armor_character/
  index.html
  styles.css
  app.js
  assets/                    ← armor icons/boxmodel mock, glyphs, textures, fonts
  screenshots/
    1920x1080_equipment_partial_set.png
    1920x1080_equipment_full_set_hazard_pulse.png
    1920x1080_equipment_empty_slots.png
    1920x1080_hover_focus_slot.png
    1920x1080_picker_open_compare.png
    1920x1080_picker_empty.png
    1920x1080_picker_broken_disabled.png
    1920x1080_equip_success_toast.png
    1920x1080_unequip_pack_full_error.png
    1920x1080_sockets_panel.png
    1920x1080_character_sheet.png
    1280x720_equipment.png
    1280x720_picker.png
    2560x1440_equipment.png
    3440x1440_equipment.png
    scale-080.png
    scale-140.png
    state_gallery.png
  NOTES.md
```

---

## 10. Acceptance checklist

- [ ] Distinctive fitting-bay identity with hero paperdoll frame; feels premium and cohesive with STRATA.
- [ ] All 4 armor slots, stats (DEF/DR/POISE/HP/SET), 4 hazard resistances, sockets/pins, held/grid load, and character sheet bindings represented accurately.
- [ ] Picker: slot-click flow, candidates list, empty state, candidate-vs-worn compare with clear deltas, EQUIP enabled/disabled conditions, focus trap, close behavior all designed.
- [ ] Equip/unequip/equip-held actions wired in prototype with success/error/pack-full feedback; authoritative rules respected and documented (DR cap, set bonuses, broken pieces, sockets).
- [ ] Character view complete (vitals, stats, suit report, in-hand, hotbar snapshot) and switchable.
- [ ] Paperdoll GL clip-region contract documented; prototype frame looks intentional (no empty placeholder box).
- [ ] Keyboard/gamepad navigation + focus return documented; focus visible.
- [ ] 1280×720 → 3440×1440 + 80/100/140% verified; picker/compare/long names don't clip.
- [ ] At least two critique/fix passes after inspecting screenshots.
- [ ] `NOTES.md` complete with binding/action/semantics contract, GL region contract, RmlUi mapping, assets, sample-data disclosures, risks.
