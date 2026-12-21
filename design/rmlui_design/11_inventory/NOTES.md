# Inventory — Cargo Manifest — Design Notes

**Prompt:** 12  ·  **Folder:** `11_inventory/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Composition
Top bar: title `CARGO MANIFEST` + `SURVEY RIG // CARGO BAY 01`, F-key workspace strip (F1 active), search with live count, category chips (ALL/RESOURCES/TOOLS & GEAR/CIRCUITRY & PARTS/SCHEMATICS), close. Left column: HOTBAR // QUICK ACCESS (9 numbered slots) + PACK // 6×6 CARGO GRID (68px slots, 8px gap) + interaction cheatsheet. Right column (336px): ITEM ANALYSIS panel.

## Real model
9 hotbar + 36 pack (PlayerInventory SIZE 45). Items are REAL from items.json (names/paint/colors): Crushed Ferric Ore, Foundry Coke, Hewn Rod, Ferric/Cupric Billet, STRATA Core, Archive Tablet, Brass-Arc Seam Pick (+2, durability bar), Arc Pike, Thermal/Lumen Cell, Salvager armor pieces… Icon SVGs are derived from items.json paintBase/paintAccent (representative of the ItemIcons atlas tiles — substitution disclosed).

## Analysis panel
`inv.selName/selTierType/selCat/selIcon`, facts (DURABILITY 84/130, TOOL PICKAXE COPPER, WEAPON DMG 12 · REACH 4.2, ARMOR SET MK1, effects), `inv.actionNote` console readout (ok/warn/error states: EQUIPPED / NO CALIBRATION LATHE WITHIN 4 BLOCKS / SALVAGED ×1). Actions with real gating: EQUIP TO RIG (`inv.equipHeld`, armor only), CALIBRATE AT LATHE (`inv.calibrate`, disabled reason tooltip), SALVAGE FOR SCRAP (`inv.salvage`), DROP STACK (Q) (`inv.dropHeld`).

## States
`default` (populated, Arc Pike selected) · `drag` (held ghost + source dimmed + drop-target ok/reject) · `split` (RMB place-one note) · `creative` (catalog panel, click = full stack) · `empty` (no results) · `error` (cannot equip). Held-stack overlay tracks cursor at z 80.

## RmlUi mapping
Slot grid via data-model list bindings (inv.pack/inv.hotbar/inv.catalog); icons = registered textures from ItemIcons atlas @1x/@2x. Drag ghost = top-layer element following cursor, no hit-test. Tooltips clamped 8px. 45 slots bounded — update on change only.
