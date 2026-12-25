# R31 INVENTORY UI DESIGN — the Cargo Manifest and exactly how it works

    Round:      R31
    Status:     DESIGN DOCUMENT (designed first, separately, before the
                implementation that follows in this same round)
    Applies to: PlayerInventory.java, Screens.java (inventory paths),
                rmlui_prod/inventory.rml, ghost.rml, InputController
    Hard laws:  (1) no lag. (2) no blur.

---

## 1. WHAT THE SCREEN IS

INVENTORY ("CARGO MANIFEST", design/rmlui_design/11_inventory) is the
player's 45-slot container — 9 hotbar + 36 pack — shown over the frozen
live world, with a live search, five category chips, an ITEM ANALYSIS
panel, and (creative only) a scrollable catalog strip. Every number on
screen is the authoritative PlayerInventory state; nothing on this screen
is demo data.

```
+--------------------------------------------------------------------------+
| FIELD SURVEY  CARGO MANIFEST  [====]            SEARCH [____] (N ITEMS)  |
+--------------------------------------------------------------------------+
| [ALL] [RESOURCES] [TOOLS&GEAR] [CIRCUITRY&PARTS] [SCHEMATICS]            |
+--------------------------------------------------------------------------+
| (creative only) CREATIVE CATALOG — CLICK FOR A FULL STACK  [>>>>>>]      |
+--------------------------------------------------------------------------+
|  HOTBAR // QUICK ACCESS                    |  ANALYSIS                   |
|  [ 0][ 1][ 2][ 3][ 4][ 5][ 6][ 7][ 8]      |  <selected name>            |
|                                            |  TIER II - MAUL - MK 2      |
|  PACK // 6x6 CARGO GRID                    |  facts: DURABILITY, DMG...  |
|  [ 9][10][11][12][13][14][15][16][17]      |  ----------------------      |
|  [18][19][20][21][22][23][24][25][26]      |  action note (or reason)    |
|  [27][28][29][30][31][32][33][34][35]      |  [   EQUIP TO RIG    ]      |
|  [36][37][38][39][40][41][42][43][44]      |  [  CALIBRATE AT LATHE]    |
|                                            |  [  SALVAGE FOR SCRAP ]     |
|  (CATEGORY EMPTY state when filter empties)|  [  DROP STACK (Q)     ]    |
+--------------------------------------------------------------------------+
| LMB MOVE - RMB SPLIT/PLACE ONE - SHIFT-CLICK QUICK-MOVE - Q DROP          |
| 1-9 PLACE HELD ON BAR - [SORT PACK]         (R31)      [ CLOSE ]          |
+--------------------------------------------------------------------------+
        ^ cursor-held stack follows the mouse as a ghost slot (ghost.rml)
```

## 2. DATA FLOW (one direction each way, no forks)

```
PlayerInventory (ItemStack[45], bf.game.PlayerInventory)
     |  Screens.bindInventory()  (change-gated by invSignature)
     v
KitDocument.MODEL: inv.hotbar[9], inv.pack[<=36], inv.catalog[<=90],
                   inv.sel*, inv.can*, inv.matchCount, inv.catIs*,
                   inv.actionNote, inv.creative
     |  RmlUi.pushModel() (revision-gated, per-path diff)
     v
native rows -> data-for clones in inventory.rml (slot template)
     |  click: data-action + data-index (the FILTERED list position)
     v
RmlUi.onUiEvent -> Screens action case -> packSlotIndex() resolves the
filtered position to the REAL slot id -> clickInvSlot() mutates the
authoritative inventory -> signature changes -> next bind re-pushes.
```

- **Filter-safe identity:** with a chip/search active, the pack shows a
  SUBSET; each row carries its real slot index (`slotIndex` field),
  `packSlotIndex()` (Screens.java) maps list position -> real slot, with a
  fallback to the identity layout 9+i.
- **Signature gate:** the row lists are rebuilt only when
  `invSignature` (slot ids x counts : durability + search + selection +
  chip, Screens.java:147-157,336) changes. An idle inventory screen costs
  one string build per frame — no allocation, no relayout.

## 3. THE INTERACTION MODEL (complete law table)

`held` = the cursor stack (Ui.heldStack, rendered by ghost.rml). All
invariants below are HeadlessTest/GLGate-proven: counts never duplicate or
vanish.

| Input (on a slot) | Precondition | Effect |
|---|---|---|
| LMB (button 0) | hand empty, slot full | pick the WHOLE stack up (slot cleared, ghost holds it) |
| LMB | hand full, slot empty | place the whole held stack |
| LMB | hand full, same item, stackable | merge; remainder stays held |
| LMB | hand full, different item | SWAP the two stacks |
| RMB (button 1) | hand empty, slot has >=2 | pick up HALF (splitHalf, ceil stays in slot) |
| RMB | hand empty, slot has 1 | pick up the single item |
| RMB | hand full | place ONE item (placeOne); if slot occupied by a different item, nothing happens |
| SHIFT+LMB | hand empty, slot full | quick-move hotbar<->pack (quickMove: merge first, then first empty) |
| Q (key or DROP button) | hand holds a stack | drop the whole held stack into the world |
| 1..9 (R31) | hand holds a stack | place held into hotbar slot N-1; occupied by a different item -> SWAP with what was there; same item -> merge |
| click a slot | any | SELECT it for the ANALYSIS panel (invSelected) |
| click chip / type search | — | filter pack + catalog; match count chip is live |
| SORT PACK (R31) | pack has >= 2 items | consolidate + order the pack (section 5) |
| catalog click (creative) | hand empty | pick up a FULL max stack of that item |

Equip flow: EQUIP TO RIG works from BOTH the cursor stack (consumes
exactly ONE piece; the previously worn piece returns to the pack — the
lossless swap) and the selected pack/hotbar stack (equipFromPack).
CALIBRATE/SALVAGE run from the SELECTED stack and render their honest
ghost state when unavailable, with the reason in the action note.

## 4. THE FIVE CHIPS + SEARCH

Chips map real registry categories (invCategoryOf, Screens.java:167-203):
ALL / RESOURCES / TOOLS & GEAR / CIRCUITRY & PARTS / SCHEMATICS.
Search is lowercased contains-over-name. Both apply to the pack grid AND
the creative catalog. The teal pill shows the honest match count
("12 ITEMS" filtered, "36 PACK SLOTS" unfiltered). An empty filtered pack
shows the CATEGORY EMPTY state (the engine text, not a guess).

## 5. SORT / CONSOLIDATE (new in R31 — designed, then implemented)

**Command:** SORT PACK button in the footer (also the pack's context: the
button is always enabled; it simply does nothing when nothing can improve).

**Algorithm (authoritative, in PlayerInventory.sortPack):**
1. Scope: pack slots 9..44 ONLY. The hotbar is NEVER touched (the
   player's muscle memory is sacred).
2. Consolidate: for every item id present in the pack, merge stacks into
   the fewest possible stacks (respecting maxStack; items with durability
   or mk NEVER merge — each keeps its own).
3. Order: non-empty stacks first; group by category (the same chip
   order: resources, tools, circuitry, schematics), then by item id
   ascending, then count descending.
4. Invariants (battery-proven): the multiset of (id, count, durability,
   mk) over the whole 45-slot inventory is IDENTICAL before/after; the
   hotbar is bit-identical; empty slots end at the tail.
5. Cost: O(36 log 36) on a CLICK only. Zero per-frame cost.

**Why click-only:** sorting is an event, not an animation. No timer, no
per-frame tween — the signature gate makes the relayout exactly one
rebuild, same as any other inventory mutation.

## 6. NUMBER-KEY PLACEMENT (new in R31 — designed, then implemented)

While the inventory screen is open AND the cursor holds a stack, keys
1..9 (GLFW 49..57) place the held stack on the corresponding hotbar slot:

```
InputController.workspaceHotkey("inventory", key in 49..57)
    -> fireWorkspaceAction("inv.hk." + digit)      [same path as Q/F1-F5]
    -> Screens case "inv.hk.N":
         slot = N-1
         empty target      -> place whole held stack
         same item id      -> merge (remainder stays held)
         different item    -> swap (what was in the bar is now held)
    -> toast feedback ("PLACED CEDAR x12 ON SLOT 3" / "SWAPPED")
```

- Hand empty -> the keys keep their normal meaning (hotbar select is
  already frozen while the UI is modal, so the keys were DEAD on this
  screen — this gives them real work without stealing anything).
- The footer cheatsheet line gains "1-9 PLACE HELD ON BAR".

## 7. STATES EVERY CONTROL MUST RENDER

| State | Where visible | Driven by |
|---|---|---|
| selected slot | gold `st-slot--sel` outline | inv.catIs* + per-row i1 flag (the slot's identity vs invSelected) |
| hover | RCSS :hover ladder + tooltip | native hit-test |
| held ghost | ghost.rml, follows the mouse | ui_heldVisible/Icon/Count |
| action unavailable | EQUIP/CALIBRATE/SALVAGE ghost style + reason in action note | inv.canCalibrate / inv.canSalvage / inv.selIsArmor |
| category empty | CATEGORY EMPTY panel | inv.catEmpty |
| creative catalog | extra strip, hidden in survival | inv_creative |
| search focus | input focus ring | native |

## 8. WHAT DELIBERATELY STAYS OUT

- Drag-and-drop (pointer-down-move-release) is NOT added: the
  click-carry-click-place model is already proven end-to-end, works with
  the gamepad parity path, and a drag system would add native-capture
  complexity for zero new capability.
- Weight/bulk encumbrance: no engine system behind it — fake numbers are
  forbidden.
- Stack-all/loot-all buttons: no container system on this screen.

## 9. VERIFICATION (this round, all real gates)

1. GLGate inventory proofs (existing): model binding lift/place through
   the REAL onUiEvent path, selection binding, chip filter, ghost icon.
2. NEW R31 battery checks (added to GLGate, additive, none weakened):
   - sort preserves the inventory multiset + bit-identical hotbar;
   - sort actually consolidates (two half-stacks of one id -> one full);
   - 1-9 placement: place/merge/swap paths through the REAL action
     dispatch, counts exact;
   - atomic settings write leaves no temp files and re-reads identical.
3. PersistenceProbe: inventory image still round-trips through SQLite
   (unchanged R29/R30 laws, re-proven this round).
4. HeadlessTest full battery; KitBudgetProbe perf guard (no lag).
