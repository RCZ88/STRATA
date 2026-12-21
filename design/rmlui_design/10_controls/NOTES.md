# Controls / Keybinds — Control Deck — Design Notes

**Prompt:** 11  ·  **Folder:** `10_controls/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Composition
Left main: keyboard coverage map (stylized 60% board + F-row + mouse legend; bound keys lit, hovered key highlights — explanatory, non-interactive schematic) above 4 grouped lists. Right rail (288px): REBIND PROCEDURE card (1 select · 2 press key · 3 Esc cancels), IME GUARD card (`Ctrl+Space may be captured by the OS IME` + FIX CTRL+SPACE `kb.imefix` + WATCHING/FREED status), GAMEPAD card (connection + fixed glyph legend).

## All 49 actions (Keybinds.InputAction, exact defaults)
MOVEMENT & TRAVERSAL (12): FORWARD W · BACK S · LEFT A · RIGHT D · JUMP SPACE · SNEAK L-SHIFT · SPRINT L-CTRL · SPRINT_ALT R-SHIFT · DODGE Q · STEP_ASSIST O · FLY F · HEIGHT_STEP Y
COMBAT & SUIT TOOLS (12): ATTACK LMB · USE RMB · PICK MMB · BLOCK B · HEAL N · LANTERN L · VISOR K · REWIND Z · ROTATE R · SHAPE G · SHAPE_ALT V · SHAPE_EXIT X
WORKSPACE & HOTBAR (12): INVENTORY E · CONSOLE T · PAUSE ESC · SLOT_1..9 1..9
SYSTEM & DIAGNOSTICS (12): DEBUG_OVERLAY F3 · PROFILER F4 · PERF_DUMP F9 · DEBUG_VIEW P (F10 reserved for RTX GI) · CULL F12 · VIEW F5 · HIDE_HUD F1 · SCREENSHOT F2 · FULLSCREEN F11 · TRACE F8 · REGISTRY_RELOAD F6 · REGISTRY_SAVE F7

## States
`default` (0 CONFLICTS, green) · `capture` (REBIND ACTION modal, listening pulse, ESC CANCEL) · `conflict` (KEY CONFLICT panel: REPLACE explains the other action becomes unbound — proposed flow, marked) · `conflicted` (row-level red CONFLICT badge + summary + toast) · `rebound` (toast `REBOUND DODGE → C`) · `imefixed` · `gamepad` (not connected variant) · `reset` (RESET CONTROLS TO DEFAULTS? confirm).

## Bindings/actions
`kb.rows` (item.action/item.key/item.rowConflict/item.rowOk), `kb.conflicts`, `kb.gamepad`, `kb.imeGuard`, `kb.rebindHint`; actions `kb.rebind`, `kb.reset`, `kb.imefix`, `nav.*`, `nav.pause`. Bindings persist on change (verified semantics).

## RmlUi mapping
Keycap = machined cap (gradient + inset bevel + drop edge) as RCSS or ninepatch; mouse glyphs from atlas. Capture modal must steal ALL key input (Esc consumed) — document input routing order. Keyboard map as static SVG texture with highlight overlays driven by focus/hover bindings.
