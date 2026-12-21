# Armor / Character — Rig & Equipment — Design Notes

**Prompt:** 14  ·  **Folder:** `13_armor_character/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Equipment view (3 zones)
1. Fitting frame: 424px surveyed viewport (corner brackets, grid, LIVE FITTING LED, scanline). Paperdoll = custom SVG exosuit with brass/verdigris worn plates (helm/chest/legs; feet empty). GL clip-rect contract: implementation composites the real boxmodel into `armor.dollArea`; prototype SVG is the honest mock.
2. Rig rack: 4 slot cards (HEAD/CHEST/LEGS/FEET) with real icons, empty states (`EMPTY — NO FEET PIECE`), click → picker (`armor.slotClick`).
3. Telemetry: DEFENSE 11 · DAMAGE REDUCTION 23% (cap 75% noted) · POISE ×1.25 set bonus (2+ pieces) · HP 14/20 · 4 hazard meters (GLOOM/THERMAL/PRESSURE/THIN AIR with icon+label+value) · SET panel (3/4 SALVAGER, 4-piece hazard immunity pulse locked) · EQUIP HELD PIECE (disabled with reason tooltip).

## Picker drawer (380px right, scrimmed)
`armor.pickerOpen` — title per slot, candidates (icon, MK badge, durability, BROKEN disabled with reason), compare table CANDIDATE vs WORN NOW with ▲+N deltas (icon+number, never color-only), EQUIP (`armor.equipSelected`) + CANCEL, focus trap, Esc closes. Empty state: NO CANDIDATES FOR THIS SLOT.

## Character sheet (`nav.character`)
Vitals bars (HEALTH with lag, STAMINA, POISE), defenses grid, SUIT REPORT paragraph (real set semantics), MODE SURVIVAL/CYCLE 12, IN HAND (Arc Pike g3), HOTBAR SNAPSHOT 9-slot strip.

## States
`default` (3/4 set) · `picker` · `pickerempty` · `character` · `equiperror` (PACK FULL — CANNOT UNEQUIP, item kept safe). Toasts: ARMOR EQUIPPED / EQUIPPED — SALVAGER BOOTS.

## Truthfulness
DR cap 0.75, poise ×1.25 at 2+, 4-piece hazard pulse, broken pieces cannot equip — all from Equipment.java and reflected. `armor.*`/`char.*` bindings listed in prompt embedded verbatim above the component code.
