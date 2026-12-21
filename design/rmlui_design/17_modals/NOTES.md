# Modals, Toasts, Tooltips & Context Menus — Design Notes

**Prompt:** 20  ·  **Folder:** `17_modals/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Confirm family
- **Display (12s):** KEEP THIS DISPLAY MODE? + candidate line (`FULLSCREEN 2560×1440@144` from DisplayService.candidateLabel()) + ring countdown 12→0 (numeric seconds + REVERTING AUTOMATICALLY line; ≤3s critical red; no strobe) + KEEP (`confirm.keep`) / REVERT (`confirm.revert`); timeout auto-restores; focus starts KEEP; readable after mode change.
- **Generic:** START A NEW WORLD? with exact shipped body copy; CONFIRM (`confirm.yes`) 150×34 primary / CANCEL (`confirm.no`) 120×34.
- **Proposed variants (marked):** settings reset confirm, unsaved-discard (APPLY & CLOSE/DISCARD/CANCEL — proposed `set.applyClose`/`set.discardClose`), GPU restart confirm.
- **Required contract fix flagged:** `isDisplay`/`isGeneric` mutual exclusion; Esc on generic = confirm.no + pendingConfirm reset; proposed `confirm.progress01`/`confirm.tone`/`confirm.busy`.

## Notifications
Bottom-right stack: max 5, TTL 4.0s, 336×~64, left accent + severity icon + bold title + body. Real pairs used verbatim (LATHE/CALIBRATED +n · SAVE/n CHUNKS STORED · CRAFT/INVENTORY FULL · SETTINGS/APPLIED · GPU/RESTART FAILED · DISPLAY/MODE KEPT… · CONTROLLER/… CONNECTED · NEW WORLD/OLD SEED ARCHIVED). HUD line: top-center 2.6s, max 2 lines (PARRY! · GRID BREAKER TRIPPED…). **Dedupe rule:** KitApp active → both feeds route once into stack; in-world → HUD line only (code change flagged). Severity = icon+label+accent, never color alone.

## Tooltips
Dark-glass card, brass top edge, 0.30s hover delay + keyboard focus trigger (proposed), clamp 8px, edge flip. Variants: disabled action (NO CALIBRATION LATHE WITHIN 4 BLOCKS), key conflict (red), rich item (title + tier + wrapped body + facts grid). Non-interactive; Esc dismisses first.

## Item analysis card
Populated / empty (`NOTHING SELECTED — LMB A CARGO SLOT`) / armor (EQUIP visible) / calibrate disabled with reason / salvage refused (`NO KNOWN SCHEMATIC BREAKDOWN`). Shares grammar with the floating tooltip — same tokens, same fact alignment.

## Context menu (★ PROPOSED — clearly marked)
Opens at pointer on secondary click; real inventory actions only (EQUIP TO RIG/CALIBRATE/SALVAGE/DROP with keycap hints); direct RMB split/place-one gestures remain canonical until actions exist. Tagged `★ PROPOSED WIRING` in the gallery only.

## Z-order (decided)
screen < scrim < modal < toast < tooltip < context menu. Focus trap per modal; gamepad A/B.
