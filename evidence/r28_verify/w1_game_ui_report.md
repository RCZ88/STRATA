# W1 GAME UI CONTROL AUDIT — RmlUi production host (R28 VERIFY)
Agent A2 GAME-UI | mode: RESEARCH+REPORT ONLY | tree: working-tree (commit 03d5a93 + uncommitted R25-R28 delta, see `uncommitted_baseline.txt`) | GLGate live — no game runs, no kills, no commits.

Scope: `bf.ui.rml.RmlUi` (production host) + `native/rmlui_bridge.cpp` + vendored RmlUi 6.0 core + `bf.ui.prod.Screens` / `bf.ui.prod.MachineScreens` (controllers) + `bf.game.InputController` / `Keybinds` + `src/main/resources/rmlui_prod/*.rml` (14 documents). Kit host (`bf.ui.kit.KitApp` + `ui_documents/prod/*.json`) audited as the `--legacy-kit` rollback for parity diffs.

---

## 1. CONTROLS REGISTRY (controls.json, W1.1)

Element id convention: `data-action` in the doc (underscore form) → `normalizeAction()` (RmlUi.java:991-998) → dotted action → `Screens.onAction` router (Screens.java:1367) or a special-cased family in `RmlUi.handleUiEvent` (RmlUi.java:1013-1062). Hit-test path for EVERY element: native `Context::GetElementAtPoint` (projection + clip-region + pointer-events, Context.cpp:1155-1230) → hover chain → press captures `active` (Context.cpp:636-637) → release Click → `ProdForwardListener` walks `data-action`/`data-sid`/`data-index`/`value` (rmlui_bridge.cpp:697-787) → JNI `RmlUi.onUiEvent` (RmlUi.java:1005). Scissor is RENDER-only (bridge:403-409, restored after nRender bridge:1646-1659); it never gates hit-testing.

### pause (pause.rml)
| id | kind | label | handler file:line | bound? | state change |
|---|---|---|---|---|---|
| btn-continue | button | RESUME | Screens.java:1396 (`nav.continue`→`Ui.close`) | Y | closes UI stack, recaptures cursor |
| btn-new | button | NEW WORLD | Screens.java:1419-1428 | Y | sets confirm.* model, pushes confirm screen |
| btn-save | button | SAVE | Screens.java:1430-1434 | Y | `saveNow()`; toast+notify |
| btn-settings | button | SETTINGS | Screens.java:1403 (`nav.graphics`) | Y | `Ui.show("graphics")` → settings doc, graphics tab |
| btn-controls | button | CONTROLS | Screens.java:1401 | Y | shows controls doc |
| btn-codex | button | CODEX | Screens.java:1402 | Y | shows codex doc |
| btn-diag | button | DIAGNOSTICS | Screens.java:1440-1446 | Y | `openDiagnostics()` + close UI |
| btn-mainmenu | button | MAIN MENU | Screens.java:1409-1414 | Y | save + `Ui.show("main_menu")` |
| btn-quit | button | QUIT | Screens.java:1447 | Y | `s.quit()` |

### main_menu (main_menu.rml)
| id | kind | label | handler | bound? | state change |
|---|---|---|---|---|---|
| btn-resume | button | RESUME | Screens.java:1396 | Y | close UI |
| btn-new | button | NEW WORLD | Screens.java:1419 | Y | confirm flow (save-first, then `regenerate`) |
| btn-settings / btn-controls / btn-codex | button | — | Screens.java:1401-1403 | Y | screen change |
| btn-savequit | button | SAVE AND QUIT | Screens.java:1435-1439 | Y | save + quit |

### settings (one doc, 5 tabs; 43 registry rows — SettingsRegistry.java:126-314, 43 `reg(` ids)
| id | kind | label | handler | bound? | state change |
|---|---|---|---|---|---|
| search-set | field | SEARCH (LABEL/HELP/ID) | RmlUi.java:1034-1036 (`ui.search`→`MODEL.set("set.search")`) → Screens.java:1282-1287 | Y | filters all 5 tabs' rows (settingMatchesSearch Screens.java:1206-1212) |
| nav rail ×5 | tab | GRAPHICS/DISPLAY/AUDIO/CAMERA/SIMULATION | Screens.java:1403-1407; tab highlight = `settings.tab` push (RmlUi.java:584-586) | Y | switches tab (`Ui.show(screen)`; exclusive nShow RmlUi.java:587) |
| 11 × `st-toggle` (BOOL rows: graphics.ssr/gtao/taa/pom/fog/waterWaves/vignette, camera.tpCombatZoom, display.vsync, audio.uiTicks, sim.freezeTime) | row/toggle | registry labels | RmlUi.java:1016 → Screens.java:1856-1874 (BOOL flip) → stageSetting | Y | registry stage + live apply + persist |
| 21 × `<input type=range>` (NUMBER rows: renderScale, bloomIntensity, sharpenStrength, fov, exposure, feelShake/Roll/FovKick/Bob/Hitstop/Flash, tpDistance, tpShoulder, renderDistance, frameCap, masterGain, sfxGain, ambientGain, uiGain, autosaveSec) | row/slider | registry labels | RmlUi.java:1018-1025 → Screens.java:1861-1868 (`snapToStep`) → stageSetting | Y | quantised stage + apply + persist |
| 11 × option groups (qualityTier, shadowQuality, voxelGiQuality, bloomQuality, textureQuality, uiScale, display.mode, display.resolution, display.refresh, display.monitor, gpuMode, timeScale) | row/option | registry labels | RmlUi.java:1017 → Screens.java:1869 → stageSetting (preset branch Screens.java:1880-1888) | Y | stage (+ live apply except display.* family, Screens.java:1895-1901) |
| btn-apply | button | APPLY | Screens.java:1702-1723 → SettingsRegistry.apply (SettingsRegistry.java:646-686) | Y | apply+persist; offers display confirm when family dirty |
| btn-applyDisplay | button | APPLY DISPLAY MODE | Screens.java:1724 → Ui.beginDisplayConfirm (Ui.java:358-367) | Y | 12s keep/revert GLFW transaction |
| btn-revert / btn-reset | button | REVERT / RESET | Screens.java:1733-1740 → SettingsRegistry.revert/resetCategory | Y | pending:=applied / category defaults |
| btn-close | button | CLOSE | Screens.java:1394 (`Ui.pop`) | Y | pop stack |

### controls (controls.rml) — keybind screen
| id | kind | label | handler | bound? | state change |
|---|---|---|---|---|---|
| 49 kb rows (data-index) | row | action names (Keybinds.all(), enum Keybinds.java:396-459) | RmlUi.java:1056 → Screens.java:1674-1681 (`kb.rebind` sets `kbRebinding`) | Y | enters capture; InputController.java:368-369 routes next key to `kbCaptureKey` (Screens.java:1049-1065 → `Keybinds.remap`+`save`) |
| btn-kb-reset | button | RESET DEFAULTS | Screens.java:1682-1686 | Y | Keybinds.resetDefaults + save |
| btn-imefix | button | IME FIX | Screens.java:1689-1696 | Y | LinuxIme.uiFixNow (writes IME state, toast result) |
| btn-kb-close | button | CLOSE | Screens.java:1394 | Y | pop |
| ⚠ 12 of the 49 rows are rebindable-but-not-honored — see §6 F3 | | | | | |

### inventory (inventory.rml)
| id | kind | label | handler | bound? | state change |
|---|---|---|---|---|---|
| search-inv | field | SEARCH MANIFEST | RmlUi.java:1030-1031 → Screens.setInvSearch (Screens.java:1921-1923) → bindInventory (310-364) | Y | filters pack+catalog by name (invItemMatches 201-206) |
| chip-all / resources / tools / circuitry / schematics | tab/chip | category chips | Screens.java:1463-1467 | Y | sets `invCat` → filtered row rebuild + `inv.catIs*` booleans (324-328) |
| 9 hotbar slots (inv_hotbarSlot, data-index) | slot | HOTBAR // QUICK ACCESS | Screens.java:1453-1456 → clickInvSlot (684-728) | Y | lift/place/swap stack via authoritative PlayerInventory ops; sets `invSelected` (highlight) |
| 36 pack slots (inv_packSlot, data-index) | slot | PACK // 6x6 | Screens.java:1457-1461 → packSlotIndex (583-592, filtered-row→slot) → clickInvSlot | Y | same + selection; highlight i1==1 (slotMap `sel` Screens.java:530 → packed i1 RmlUi.java:846-847 → `data-class-sel="r.i1 == 1"` inventory.rml:69) |
| ≤90 catalog slots (inv_slotCatalog; creative only, `data-if inv_creative == 1`) | slot | CREATIVE CATALOG | Screens.java:1468-1487 | Y | hands full stack (`Ui.setHeld` or `inventory.add`) |
| btn-equip | button | EQUIP TO RIG (`data-if inv_selIsArmor==1`) | Screens.java:1488-1532 | Y | equipFromPack / lossless equipPiece swap |
| btn-calibrate | button | CALIBRATE AT LATHE | Screens.java:1543-1545 → calibrateSelected (598-639) | Y | Enhancement.enhance (tier from grid supply, catalyst consumed) |
| btn-salvage | button | SALVAGE FOR SCRAP | Screens.java:1547-1549 → salvageSelected (645-679) | Y | lossy reverse-craft refund into pack |
| btn-drop | button | DROP STACK (Q) | Screens.java:1533-1539 | Y | dropStack + clear held; also via Q (InputController.java:246-248) |
| btn-close | button | CLOSE | Screens.java:1394 | Y | pop (held returned to inventory: RmlUi.java:595) |

### crafting (crafting.rml)
| id | kind | label | handler | bound? | state change |
|---|---|---|---|---|---|
| search-craft | field | SEARCH SCHEMATICS | RmlUi.java:1032-1033 → setCraftSearch → bindCrafting (731-817) | Y | filters recipe rows |
| 5 tag chips (all/basics/tools/light/grid) | tab/chip | tags | Screens.java:1580-1584 | Y | sets `craftTag` (⚠ machines/special tags not rendered — §6 F5) |
| ≤60 recipe rows (craft_select, data-index) | row | recipe list | Screens.java:1555-1562 | Y | selects recipe → details panel + honest enable |
| btn-craft | button | CRAFT | Screens.java:1563-1579 (`Crafting.craft`) | Y | consumes ingredients, adds output, toast+notify |
| btn-close | button | CLOSE | Screens.java:1394 | Y | pop |

### armor (armor.rml)
| id | kind | label | handler | bound? | state change |
|---|---|---|---|---|---|
| 4 rig slot rows (armor_slotClick, data-index) | row | RIG RACK | Screens.java:1589-1595 | Y | opens picker modal (`armorPickerSlot` → `armor.pickerOpen` model 897-903) |
| picker rows (armor_pickSelect, data-index; modal `data-if armor_pickerOpen==1`) | row | candidates | Screens.java:1596-1607 | Y | `armorPickerSel` → COMPARE panel (947-974) |
| btn-equip-selected | button | EQUIP SELECTED | Screens.java:1608-1621 (`equipFromPack`) | Y | authoritative equip/swap, toast |
| btn-picker-close | button | CLOSE | Screens.java:1632-1635 | Y | picker state reset |
| btn-character / btn-close | button | CHARACTER / CLOSE | Screens.java:1399/1394 | Y | nav change |

### character / codex / confirm / machine
| id | kind | label | handler | bound? | state change |
|---|---|---|---|---|---|
| char: btn-rig, btn-close | button | RIG / CLOSE | Screens.java:1398/1394 | Y | nav |
| char: 9 hotbar snapshot slots | slot (display-only by design — NO data-action, character.rml:76-82) | HOTBAR SNAPSHOT | n/a (intentional, comment character.rml:12-14) | n/a | none (snapshot) |
| codex: 14 topic rail buttons (codex_topic, data-index; guide.json topics) | tab | topics | Screens.java:1699 (`codexTopic=idx`) → bindCodex (1072-1167) | Y | switches guide topic (sel class `r.s0 == codex_title`) |
| codex: btn-close | button | CLOSE | Screens.java:1394 | Y | pop |
| confirm: btn-yes / btn-no (generic branch, `data-if confirm_isGeneric==1`) | button | YES / NO | Screens.java:1771-1790 | Y | new-world confirm (save first, regenerate) / cancel+pop |
| confirm: btn-keep / btn-revert (display branch) | button | KEEP / REVERT | RmlUi.java:1038-1051 → finishDisplayConfirm (1267-1279) + Ui.java:369-388 | Y | applyDisplayFamily persist / restore+revertDisplayFamily |
| machine: btn-close-top, btn-close | button | CLOSE [E] / CLOSE | Screens.java:1384-1394 (clears `state.machineOpen`, `MachineScreens.close`) | Y | engine flag cleared → host pops (RmlUi.java:715-718) — no bounce-back |
| machine: E key close | hotkey | CLOSE [E] | RmlUi.java:1090-1094; InputController.java:430-432 | Y | one close path for both hosts |
| toasts / ghost / boot overlays | overlay | — | pointer-events:none (toasts.rml:6, ghost.rml:6) / never shown (§6 F6) | n/a | — |

### Hotkey toggles (controls.json key→GLFW map, InputController routing)
49 InputAction binds (Keybinds.java:396-459) == 49 controls.json keys. Route verification: `Keybinds.is(...)` checks at InputController.java:321, 374-481 (PAUSE/INVENTORY/CONSOLE/DODGE), 514-604, 657-688 (BLOCK, HEAL, LANTERN, DEBUG_OVERLAY, PROFILER, PERF_DUMP, DEBUG_VIEW, CULL, VIEW, HIDE_HUD, TRACE, SCREENSHOT, FULLSCREEN, STEP_ASSIST, SHAPE_EXIT, ROTATE, SHAPE/SHAPE_ALT, REGISTRY_RELOAD/SAVE, FLY, GAMEMODE, VISOR, HEIGHT_STEP, CONSOLE); held-polling for movement/jump/sneak/sprint (1059-1062, Keybinds.java:75-83). UI-level keys: ESC (InputController.java:374-390), E inventory toggle (481-495), T/` console (449-456), F1-F5 workspace tabs (225-255), Q drop (246-248), F10 voxel-GI + P debug-view split (Keybinds.java:437-441). Lathe panel: legacy HUD path, `latheOpen` raw keys 1/2 (InputController.java:428-437, 1448-1459). HUD field guide modal: click-anywhere + C/H/ESC close (InputController.java:438-448, 865-867). Hotbar select: wheel (905-929) + raw 1-9 (670-672).

---

## 2. COUNTS + DEAD-CONTROL ANALYSIS

- **Distinct action routes across the 14 RML docs: 48. All 48 normalize + dispatch to a verified, state-writing handler (default router RmlUi.java:1052-1060 → Screens.onAction switch 1374-1794).**
- **Interactive element instances (survival defaults): 216** = 48 buttons + 3 text fields + 10 chips + 14 topic tabs + 43 settings row-controls + 49 keybind rows + 45 inventory slots (9 hotbar + 36 pack) + 4 armor rig rows — **plus bounded dynamic lists** (≤60 recipe rows, ≤90 creative catalog slots, armor picker rows) whose every instance routes through the same verified template.
- **Elements with verified handlers: 216/216 (+100% of dynamic instances). Zero elements are handler-DEAD.**
- **DEAD elements: none.** No `data-action` in any doc fails to reach a listener, and no handler writes zero state (the only no-op case, `inv.search` Screens.java:1550-1552, is a deliberate placeholder with no element using that action — RML inputs go through `ui.search` instead).

Element-behavior defects (advertised interactions unreachable / misrouted) are listed in §6.

---

## 3. THE FOUR W1.3 INTERACTION PROOFS

### 3.1 Hit-testing respects the CLIP stack, not just scissor — **PROVEN-IN-CODE**
`native/deps/RmlUi-6.0/Source/Core/Context.cpp:1223-1229` (inside `GetElementAtPoint`, called by nIsPointOverUi bridge:1696 and by every hover resolve):
```cpp
	bool within_element = (projection_result && element->IsPointWithinElement(point));
	if (within_element)
	{
		// The element may have been clipped out of view if it overflows an ancestor, so check its clipping region.
		Rectanglei clip_region;
		if (ElementUtilities::GetClippingRegion(element, clip_region))
			within_element = clip_region.Contains(Vector2i(point));
```
`pointer-events: none` is honored at 1216-1218 (toasts/ghost cannot intercept clicks). Scissor exists ONLY in the render interface (rmlui_bridge.cpp:403-409 `EnableScissorRegion`/`SetScissorRegion`; saved+restored around `nRender` at 1646-1659) and never gates hit-testing. No Java-side `hitTest`/`cursorIn` exists in RmlUi.java — the contract is entirely native, clip-aware.

### 3.2 Scroll content height measured from widget extents (not hardcoded) — **PROVEN-IN-CODE**
Layout measures the union of child boxes (`Source/Core/Layout/ContainerBox.cpp:222-224`):
```cpp
	// Scrollable overflow is the set of things extending our padding area, for which scrolling could be provided.
	const Vector2f scrollable_overflow_size = Math::Max(padding_size - scrollbar_size, padding_top_left + content_overflow_size);
	// Set the overflow size but defer clamping of the scroll offset, see `LayoutEngine::FormatElement`.
	element->SetScrollableOverflowRectangle(scrollable_overflow_size, false);
```
`Element::GetScrollHeight()` reads exactly that extent (`Source/Core/Element.cpp:963-965`: `return Math::Max(scrollable_overflow_rectangle.y, GetClientHeight());`). Live proof in evidence/r27/glgate_rmlui_r27_settled.log:571: settings list `scrollH=1061 clientH=562` (a dynamic figure, not a constant). Kit host parity: KitLayout.java:49-65 (`contentHeight(el)` → `scrollMax = content - el.h`). Legacy parity: SettingsLayout.java:196.

### 3.3 Wheel routing "resolved at frame start against a region table" — **MISSING as described; implemented differently (event-time hover-chain resolution)**
No region table and no frame-start resolution exists anywhere (grep `region table|regionTable`: zero hits). The implemented mechanism: GLFW scroll callback picks the consumer (InputController.java:891-905: console → `Ui.scroll` → UiProto → menu → inv → gameplay) → `RmlUi.scroll` (RmlUi.java:1114-1117) → `nScroll` (bridge:1613-1615) → `Context::ProcessMouseWheel` (Context.cpp:801-831):
```cpp
	if (!hover->DispatchEvent(EventId::Mousescroll, scroll_parameters))
		return false;
	...
	Element* target = hover->GetClosestScrollableContainer();   // Context.cpp:826
	if (scroll_controller->GetMode() == ScrollController::Mode::Smoothscroll && ...
```
`hover` is the element chain resolved by the last `ProcessMouseMove` (Context.cpp:1095) — i.e. resolution against the live layout at event time, always current because mouse-move precedes the wheel event. Functionally equivalent to a region-table test (correctness holds; the r27/r28 gates proved scrollTop 0→499), but the claim's wording has no code counterpart. Kit host likewise resolves at event time (KitApp.java:1564-1581 hover chain → first scroll-area).

### 3.4 Press → exclusive capture until release — **PROVEN-IN-CODE**
Native (RmlUi host): `Context::ProcessMouseButtonDown` (Context.cpp:636-637) captures the pressed element:
```cpp
		// Save the just-pressed-on element as the pressed element.
		active = new_focus;
```
`ProcessMouseButtonUp` (Context.cpp:736-738) releases exclusively against the captured element:
```cpp
		if (hover && active && active == FindFocusElement(hover))
		{
			active->DispatchEvent(EventId::Click, parameters);
```
with `active_chain` captured at press (646) and `IsMouseInteracting()` returning true while `active` is held, so no other consumer steals mid-press. Kit host parity: KitApp.java:1186-1188 (`pressedOn = hover`) and 1220-1230 (release activates only `pressedOn`, only if still hit).

---

## 4. SETTINGS CHAIN (click → onSettingValue → quantise → stage → apply → persist)
Every hop verified at file:line; also proven live by evidence/r28/glgate_rmlui_report.txt lines 22-37 (toggle, slider-quantise, option, persist-to-settings.json, rollback restore).

1. **Click/Change** on toggle div / range input / option button (settings.rml:55-62 etc.) → native forwarder: `data-action` walk (rmlui_bridge.cpp:725-733), `data-sid` row-id override (738-743), `value`/`data-value` (751-752), `data-index` (753-756) → JNI `RmlUi.onUiEvent` (RmlUi.java:1005-1011).
2. **normalizeAction** underscore→dot namespace bridge (RmlUi.java:991-998: `set_row.toggle` → `set.row.toggle`).
3. **handleUiEvent dispatch** (RmlUi.java:1015-1026): toggle → `Screens.onSettingValue(id, Boolean.class, null)`; slider → `(id, Double.class, parsed)`; option → `(id, String.class, value)` — `id` is the registry id carried by the row's `data-attr-data-sid="r.s0"` (settings.rml:53, packed s0 = `m.id`, Screens.java:1813).
4. **Quantise**: `onSettingValue` (Screens.java:1856-1874) — NUMBER rows: `yield st.snapToStep(d);` (1867) → `Setting.snapToStep` (SettingsRegistry.java:54-57: `Math.round(raw / s) * s` on the row's own registry step). BOOL flips (1859-1860); OPTION passes the label (1869).
5. **Stage**: `stageSetting` (Screens.java:1877-1905) → `SettingsRegistry.stage` (SettingsRegistry.java:443-456: `validate` → `coerce` → `st.pending = ...`). Preset branch: `graphics.qualityTier` stages the whole coherent preset (1880-1888).
6. **Apply**: non-display rows live-apply inside stageSetting (Screens.java:1899-1901 `SettingsRegistry.apply()`), the footer APPLY for the rest (Screens.java:1702-1723) → `apply()` (SettingsRegistry.java:646-686): per-row `applyOne` consumer writes (688-802, live renderer/audio/sim consumers), rollback on failure (662-667), uiScale pushed to BOTH hosts (678-682).
7. **Persist**: `persist(st, s)` at apply time (SettingsRegistry.java:661, body 830-851 into `Settings.flags/nums/presetName`) + forced file write `s.setBool("manualPreset", s.manualPreset)` (684). Display family exception: never live-applies (601-604, Screens.java:1895-1901) → APPLY offers `beginDisplayConfirm` (Screens.java:1719-1722) → `Ui.beginDisplayConfirm` stages from registry (Ui.java:358-367) → KEEP → `applyDisplayFamily` persist (SettingsRegistry.java:610-621) / REVERT → `revertDisplayFamily` (637-642) + auto-restore countdown (RmlUi.java:662-672).

**Verdict: the claimed chain is complete and live-safe (rollback + honest dirty chip `set.dirty` Screens.java:1313-1314).**

---

## 5. INVENTORY SUBSYSTEM (icon lookup, visibility, scroll, click hit-test)

- **Icon lookup**: `slotMap` puts `icon=itemId` (Screens.java:526) → `pushRowsGeneric` resolves `iconPath(nId)` into packed field s3 (RmlUi.java:829-833/837) → `buildIconIndex` (RmlUi.java:447-483) walks ItemRegistry ids 0..60000 AND the BlockRegistry block branch (463-481, R25 W-A — blocks were iconless before) with egg alias spellings (`iconPathForKey` 488-498) → doc binds `<img data-attr-src="r.s3">` (inventory.rml:50/63/70) → native `LoadTexture` stages + premultiplies (rmlui_bridge.cpp:333-382). [r22 boot log: 361 ids resolved.]
- **Row visibility**: chip + search filter (`invItemMatches` Screens.java:201-206; category map `invCategoryOf` 162-198) applied to pack, hotbar match count and creative catalog (322-364); signature-gated rebuild `invSignature` (142-152) → zero relayout when unchanged; per-chip visibility booleans `inv.catIs*/catNot*` (324-328) drive the `data-class-sel` chips; empty state `inv.catEmpty` (352). Change-detect: `setIfChanged` (41-47) + model revision gate (RmlUi.java:753-783).
- **Scroll/clip**: inventory pack is a fixed 6×6 wrap grid inside `overflow:hidden` (inventory.rml:57) — no scroll needed; the RML lists that do scroll use `overflow-y:auto` + RmlUi's own extent-measured scrollbars (§3.2). Row hit-tests are clip-stack-safe (§3.1) — a row scrolled out of view cannot be clicked.
- **Click hit-test**: slot div carries `data-action` + `data-attr-data-index="it_index"` (inventory.rml:62/69/49) → forwarder (bridge:753-756) → `inv.packSlot` (Screens.java:1457-1461) → **`packSlotIndex` resolves the FILTERED row position back to the real slot via the model's `slotIndex`** (Screens.java:583-592, slotMap 525) → `clickInvSlot` (684-728) runs authoritative `PlayerInventory` ops (`quickMove`/`splitHalf`/`placeOne`/`add`/`clearSlot`) with full item identity preserved (`copyStack`/`writeStack` 550-577). Mid-drag close returns the held stack (RmlUi.java:595 → Ui.returnHeldToInventory Ui.java:456-469).
- **Highlight**: `sel` channel (Screens.java:530) → packed i1 (RmlUi.java:846-847) → `data-class-sel="r.i1 == 1"` + `st-slot--sel` (inventory.rml:62/69). **The prior rounds' "r.i1==1 highlight" claim is verified.**
- **Live proof**: r28 gate lines 38-44 (lift/place/select/count conservation/search filter).

---

## 6. CANDIDATE FINDINGS (dead / unreachable / misrouted) — ranked

**No element is handler-dead. The findings below are interaction-contract defects and dead code, not missing listeners.**

- **F1 (HIGH, gameplay-facing): RMB "SPLIT / PLACE ONE" is unreachable in the production host.** `clickInvSlot` needs `button == 2` (Screens.java:696/707), but RmlUi core dispatches `Click` ONLY for the primary button (Context.cpp:728 guards the branch containing the Click dispatch at 738; non-primary gets only Mouseup), and the bridge forwards no other click types. The inventory footer advertises it anyway (inventory.rml:99 "LMB MOVE · RMB SPLIT / PLACE ONE · SHIFT-CLICK QUICK-MOVE · Q DROP"). Only the LEGACY `bf.ui.Inventory` path can trigger it — InputController.java:860 explicitly remaps GLFW RMB→2 (`var5 == 1 ? 2 : 0`). Same defect exists in the Kit host (RMB arrives as GLFW `1`). 
- **F2 (HIGH): SHIFT-CLICK QUICK-MOVE unreachable in the production host.** `clickInvSlot` gates on `(mods & 1) != 0` (Screens.java:688), but (a) `RmlUi.mouseDown` drops the mods param (RmlUi.java:1076-1079 — `nMouseButtonDown(button)` only), (b) the native forwarder forwards no modifier state (rmlui_bridge.cpp:684/707-756 — payload is doc/id/action/value/index/type/button), and (c) `handleUiEvent` hardcodes mods=0 (RmlUi.java:1056 `onAction(action, null, index, button, 0)`). Works in the Kit rollback (KitApp.java:1183 `pressMods` + 1293). Advertised in the same footer line as F1.
- **F3 (HIGH): 12 of the 49 rebindable keybind rows are display-only — the remap saves but gameplay never consults it.** ATTACK/USE/PICK read raw mouse buttons (InputController.java:1182-1183 polls, 871-878 callback), SLOT_1..9 read raw `var3 >= 49 && var3 <= 57` (InputController.java:670-672), REWIND polls raw key 90 (`GLFW.glfwGetKey(this.window, 90)`, InputController.java:1011). The controls screen nevertheless renders all 49 as rebindable (Screens.java:1023-1033) and `kbCaptureKey` happily remaps + persists them (Screens.java:1049-1065). The other 37 actions are routed through `Keybinds.is/held` and honor remaps.
- **F4 (MED): `armor.unequip` is a handler with no element in ANY host** (Screens.java:1636-1643; absent from armor.rml and from ui_documents/prod/armor.json). Unreachable case branch. Related: `armor.unequipSlot` (Screens.java:1622-1631) exists only in the Kit armor doc — missing from the RML production doc, so the production player cannot unequip from the picker at all (only swap via EQUIP SELECTED).
- **F5 (MED): RML production docs dropped four Kit-host controls** (feature regression vs the rollback host, handlers remain live): `audio.test` + `audio.mute` buttons (Kit audio.json; Screens.java:1743-1764), `gpu.restartNow` (Kit display.json; Screens.java:1725-1732), `craft.tag.machines` + `craft.tag.special` chips (Kit crafting.json; Screens.java:1585-1586 — RML crafting.rml:37-41 renders only all/basics/tools/light/grid).
- **F6 (LOW): boot.rml is a loaded-but-never-shown document with two never-written slots.** It is in DOCS (RmlUi.java:44) and hidden at boot (RmlUi.java:331 `nHide("boot")`); no code ever shows it or writes `boot.stage`/`boot.progress01` (grep: zero writers). Dead document + 2 dead bound slots.
- **F7 (LOW): four dead JNI exports.** `nIsPointOverUi` (RmlUi.java:1500; bridge:1690-1698) has ZERO Java callers despite the comment "the Java side uses this to suppress world clicks under overlapping panels" — actual suppression is the `Ui.active()` modal gate (InputController.java:850-864). Also uncalled: `nSetClass` (1458), `nFocusDocument` (1454), `nHideAll` (1498, prod side; referenced only in debug comments).
- **F8 (LOW): F1-F5 workspace-tab hotkeys not honored on the camera/sim settings tabs** — InputController.java:230-244 switch lists inventory/armor/crafting/character/codex/graphics/display/audio/controls but omits camera/sim, so F1-F5 fall through to the raw key path there (inconsistent with the other three settings tabs).
- **F9 (LOW): `MachineScreens.screenId()` (MachineScreens.java:112-114) has zero callers** — dead public API; only `SCREEN_BY_KEY.containsKey` is used (bind(), line 168).
- **F10 (INFO): id-as-action fallback forwards no-ops** — clicks on id-carrying non-action elements (armor `doll-area`, machine `mach-canvas`) forward `doll-area`/`mach-canvas` into the router's default case (bridge:728-731 id fallback; Screens.java:1792-1793 no-op). Harmless noise; the convention can misroute if an element id ever matches an action verb.
- **INFO: legacy fallbacks are reachable, not dead.** `bf.ui.Menu` (menu.toggle, InputController.java:478), legacy `bf.ui.Inventory` (inv.toggle 497; RMB remap 860) and the legacy lathe panel (latheOpen) only run when the production host fails to boot / for the lathe — they are the designed degradation path.

---

## 7. PRIOR-ROUND CLAIMS vs CODE — verdict table

| Claim | Verdict | Proof |
|---|---|---|
| settings row → onSettingValue → quantise → stage → apply → persist complete | **VERIFIED** | §4; live: r28 gate report lines 22-37 |
| inventory slot highlight (r.i1==1) | **VERIFIED** | §5 (Screens.java:530 → RmlUi.java:846 → inventory.rml:62/69) |
| scroll fixed R27 (wheel works, height from extents) | **VERIFIED** | §3.2/§3.3 + r27 log:571/647 (scrollTop 0→499) |
| clip fixed (hit-test respects clip, not just scissor) | **VERIFIED** | §3.1 Context.cpp:1223-1229 |
| press → exclusive capture until release | **VERIFIED** | §3.4 Context.cpp:636-637/736-738; KitApp.java:1186-1188/1223-1229 |
| "wheel routing resolved at frame start against region table" | **NOT IN CODE** — event-time hover-chain resolution instead (§3.3) | Context.cpp:801-831 |
| "Java side uses nIsPointOverUi to suppress world clicks" | **NOT IN CODE** — zero callers; Ui.active() gate instead | RmlUi.java:1500; InputController.java:850 |

**G1 note:** the UI is handler-clean (0 dead elements, 216/216 bound), but F1/F2/F3 are real player-facing interaction-contract defects (advertised mouse interactions + 12 dead remaps) that the GLGate probes never exercised — the gates only drove LMB flows (r28 report lines 38-44).
