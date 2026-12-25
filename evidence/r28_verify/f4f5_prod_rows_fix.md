# R28 VERIFY & COMPLETE — F4/F5 PROD ROWS RESTORE (agent A2c)

Campaign: STRATA VERIFY & COMPLETE, closing W1-audit findings **F4** (armor unequip pair)
and **F5** (four dropped Kit-host controls) from `evidence/r28_verify/w1_game_ui_report.md` §6.

Lane ownership respected: only `src/main/resources/rmlui_prod/*.rml`,
`src/main/java/bf/ui/prod/Screens.java` (read-only — handlers were already live),
`src/main/java/bf/ui/prod/MachineScreens.java`, and pin checks in
`src/main/java/bf/debug/R28Checks.java` were touched. No commit, no process kills,
no graphical game run (headless probes only).

## The defect (W1 audit F4/F5, verified before the fix)

`Screens.onAction` kept live handlers for actions that had **no element in any
production RML document**: `armor.unequip` (dead in BOTH hosts — an unreachable
case branch), `armor.unequipSlot` (Kit armor.json only), `audio.test`,
`audio.mute` (Kit audio.json), `gpu.restartNow` (Kit display.json),
`craft.tag.machines`, `craft.tag.special` (Kit crafting.json). The production
player could not reach any of them; 5 `machines` + 4 `special` recipes existed in
`recipes.json` but were unfilterable, and a worn armor piece could only be
*swapped* (EQUIP SELECTED), never removed.

## Restored controls (Kit-era behavior → production markup → handler → pins)

### 1. `audio.test` — AUDIO TEST button
- **Kit behavior** (`ui_documents/prod/audio.json:313-324`): plain `btn`
  "AUDIO TEST" beside the last-dispatch readout; handler dispatches three known
  event classes (ui_click, block_place, the weather-ambient target) through the
  live `AudioBus`.
- **Markup added**: `settings.rml:160` — `<button class="st-btn"
  data-action="audio_test" id="btn-audio-test">AUDIO TEST</button>` in a `u-row`
  placed directly under the audio tab's LAST DISPATCH inset (the Kit placement).
- **Handler reached**: `Screens.java:1754-1764` (plays ui_click + block_place,
  `setWeatherAmbient(0.8, 0.0)`, notify + toast).
- **Pins**: `r28 f5: the audio tab carries the Kit AUDIO TEST + MUTE ALL pair…`
  (doc scan), `r28 f5: AUDIO TEST dispatches the known ui + sfx events through
  the live bus [backendPlays=2]` (headless `onAction` drive through a real
  `GameState.audio` + recording `AudioBus.Backend`).

### 2. `audio.mute` — MUTE ALL button
- **Kit behavior** (`ui_documents/prod/audio.json:325-337`): plain `btn`
  "MUTE ALL"; handler toggles `AudioBus.masterGain` 1→0→1 and stages
  `audio.masterGain` through the real `SettingsRegistry` + apply, so the master
  slider follows the honest state.
- **Markup added**: `settings.rml:161` — `<button class="st-btn st-btn--quiet"
  data-action="audio_mute" id="btn-audio-mute">MUTE ALL</button>` beside AUDIO TEST.
- **Handler reached**: `Screens.java:1765-1775`.
- **Pins**: same doc scan as (1) + `r28 f5: MUTE ALL floors the master fader +
  stages the registry row at 0 [master=0.0]` and `r28 f5: MUTE ALL toggles back
  to unity + restages the row at 100 [master=1.0]` (settings.json is
  snapshotted + restored around the stage/apply — the F3 controls.json law).

### 3. `gpu.restartNow` — RESTART GPU NOW quiet button
- **Kit behavior** (`ui_documents/prod/display.json:331-345`): "APPLY & RESTART
  (SAVES WORLD FIRST)" `btn btn-primary`, **visible only while
  `disp.gpuRestartPending`** (the saved GPU preference is not the active one —
  the mode only applies at relaunch); `gpuRestart()` saves the world first.
- **Markup added**: `settings.rml:122-125` — a `u-row` right under the display
  tab's APPLY DISPLAY MODE transaction row: `data-if="disp_gpuRestartPending == 1"`
  (the production host already publishes that exact NUM_PATH —
  `Screens.java:1347` + `RmlUi.java:149`) with
  `<button class="st-btn st-btn--quiet" data-action="gpu_restartNow"
  id="btn-gpu-restart">RESTART GPU NOW</button>`.
- **Handler reached**: `Screens.java:1736-1743`.
- **Pins**: `r28 f5: the display tab carries the Kit GPU restart entry (quiet
  button, pending-gated like the Kit display doc)` + `r28 f5: RESTART GPU NOW
  reaches the gpuRestart service (the save-first relaunch) [restarts=1]` +
  `r28 f5: a failed gpuRestart reports the honest manual-relaunch toast
  [restarts=2]` (a headless `KitApp.Services` with a counting `gpuRestart()`
  override proves both the success and the honest-failure branch).

### 4/5. `craft.tag.machines` + `craft.tag.special` — MACHINES / SPECIAL chips
- **Kit behavior** (`ui_documents/prod/crafting.json:189-204`): `[ MACHINES ]` /
  `[ SPECIAL ]` `chip` buttons continuing the tag row; handlers set the
  `craftTag` filter that `bindCrafting` applies to the recipe list.
- **Markup added**: `crafting.rml:46-47` — `<button class="st-chip"
  data-action="craft_tag.machines" id="tag-machines">MACHINES</button>` and
  `…craft_tag.special" id="tag-special">SPECIAL</button>`, appended after the
  existing GRID chip with the same `st-chip` class family (no new CSS).
- **Handlers reached**: `Screens.java:1596` / `Screens.java:1597`.
- **Pins**: doc scan `r28 f5: the crafting chip row carries the Kit MACHINES +
  SPECIAL tag filters…`; registry proof `r28 f5: the recipe registry really
  carries machines + special recipes to filter [machines=5 special=4]`; live
  filter proof `r28 f5: the MACHINES chip filters the bound list to exactly the
  machines recipes [shown=5 expected=5]` and `…SPECIAL chip… [shown=4
  expected=4]` (headless `onAction("craft.tag.machines"/".special")` +
  `bindFrame("crafting")`, comparing the bound rows' out-item ids against
  `Crafting.all()`'s own tag sets — set equality, not just counts).

### 6. `armor.unequip` — per-row UNEQUIP button on the rig rack
- **Kit behavior**: none — the audit found this handler dead in **both** hosts
  (`Screens.java:1647` pre-restore, no element in armor.rml or Kit armor.json).
  Its contract is index-based: `data-index` on the clicked element is the rig
  slot (0=HEAD..3=FEET), `unequipPiece(itemIndex)` moves the piece to the pack.
- **Markup added**: `armor.rml:54` — inside each `armor_slots` row, after the
  name column: `<button class="st-btn st-btn--sm st-btn--ghost"
  data-if="r.i0 == 0" data-action="armor_unequip"
  data-attr-data-index="it_index" style="flex-shrink: 0;">UNEQUIP</button>`
  (hidden while the slot is empty, `r.i0 == 0` = a piece is worn — the packed
  row flag the doc header documents). Nesting is safe by bridge construction:
  `ProdForwardListener` fires once at the document root and walks up from
  `GetTargetElement()` to the **nearest** `data-action` (`rmlui_bridge.cpp:735-750`),
  so the button's click stops at `armor_unequip` and never bubbles the row's
  `armor_slotClick` (FITTING PICKER).
- **Handler reached**: `Screens.java:1647-1654` — now reachable for the first
  time in any host.
- **Pins**: `r28 f4: every rig rack row carries the per-slot UNEQUIP control
  (armor_unequip, data-index = slot, hidden while empty)` + live drives
  `r28 f4: precondition - the chest piece sits at rig slot 1 [slot1=3001]` and
  `r28 f4: the row's UNEQUIP returns the worn chest piece to the pack
  [slot1=0 pack=1]` (real `Equipment` + `PlayerInventory`, authoritative
  `unequipPiece` semantics incl. the pack-full rollback).

### 7. `armor.unequipSlot` — UNEQUIP SLOT button in the fitting picker
- **Kit behavior** (`ui_documents/prod/armor.json:694-706`): plain `btn`
  "UNEQUIP SLOT" between EQUIP and CLOSE in the armor fitting picker; handler
  unequips `armorPickerSlot` (the slot being fitted).
- **Markup added**: `armor.rml:210` — `<button class="st-btn"
  data-action="armor_unequipSlot" id="btn-unequip-slot" style="flex-grow: 1;">
  UNEQUIP SLOT</button>` between EQUIP SELECTED and CLOSE (Kit order). The
  footer hint (`armor.rml:177`) now reads "CLICK A RIG SLOT TO FIT · UNEQUIP
  RETURNS A WORN PIECE TO THE PACK".
- **Handler reached**: `Screens.java:1633-1642`.
- **Pins**: `r28 f4: the fitting picker carries the Kit UNEQUIP SLOT button
  (armor_unequipSlot) beside EQUIP SELECTED` + live drives `r28 f4: the picker's
  UNEQUIP SLOT clears the fitted slot back to the pack [slot2=0 last=UNEQUIPPED:
  BATHYSPHERE LEGS MK1 (DEF 1) - RETURNED TO THE PACK]` and `r28 f4: UNEQUIP
  SLOT on an empty slot speaks the honest EMPTY toast` (via
  `armor.slotClick` → picker open → `armor.unequipSlot` → `armor.pickerClose`).

## F9 (low) — fixed in passing

`MachineScreens.screenId()` was a dead public API (zero callers across the tree —
the W1 audit's finding). Deleted; `SCREEN_BY_KEY` stays because `bind()`'s
`SCREEN_BY_KEY.containsKey` registration check is live. A note documents the
removal at `MachineScreens.java:111-113`. Pin:
`r28 f9: the dead MachineScreens screenId API is gone; bind()'s registration
check stays live`.

## Deliberately NOT touched (with reasons)

- **F6 (boot.rml never shown + 2 dead slots)**: the show/hide lifecycle and the
  `boot.stage`/`boot.progress01` writers live in `RmlUi.java`/`Main.java`
  (other lanes). Hiding the slots in the doc alone would be cosmetic; left
  as-is for the owner.
- **F7 (4 dead JNI exports `nIsPointOverUi`/`nSetClass`/`nFocusDocument`/
  `nHideAll`)**: `RmlUi.java` + `native/rmlui_bridge.cpp` — both outside this
  lane. Left in place per the task note ("prefer leaving with a note").
- **F8 (F1-F5 workspace-tab hotkeys dead on the camera/sim tabs)**:
  `InputController.java:230-244` — outside this lane. Assessed, not fixed.
- **No new CSS classes**: every restored control reuses existing stylesheet
  families (`st-chip`, `st-btn`, `st-btn--sm`, `st-btn--ghost`,
  `st-btn--quiet`, `u-row`, `microlabel`) — verified against `strata.rcss`
  (`.st-btn--sm` line 221, `.st-chip` 297, `.st-btn--quiet` 211).
- **`MANIFEST.txt` unchanged**: it stages *files*, and armor/settings/crafting
  .rml are already listed (lines 3/15/9); no new files were added.
- **`Screens.java` unchanged**: the audit's premise was "handler live, element
  missing" — only the documents needed the controls back.

## Verification

- Compile: `JAVA_HOME=/tmp/jdkdl/jdk-21.0.13.1+2 sh scripts/r23/compile_only.sh`
  → **270 source files, 0 errors, 0 warnings**.
- Headless battery: `bf.debug.HeadlessTest` → **2444 passed / 0 failed**
  (baseline entering this lane was quoted 2416/0; this lane adds exactly **20
  pins** — 2 F4 doc scans, 6 F4 live drives, 3 F5 doc scans, 8 F5 live drives,
  1 F9 scan — all listed above and all PASS; the remaining delta is concurrent
  lanes' pins landing in the shared tree).
- The three edited .rml documents re-validated as well-formed XML.
- `settings.json` verified unchanged by the mute pin's apply (snapshot +
  byte-restore; `masterGain` still 0.5 in the working file).

## Files changed

| file | change |
|---|---|
| `src/main/resources/rmlui_prod/crafting.rml` | +MACHINES/SPECIAL chips (lines 42-47) |
| `src/main/resources/rmlui_prod/settings.rml` | +AUDIO TEST / MUTE ALL row (149-163), +RESTART GPU NOW pending-gated row (116-125) |
| `src/main/resources/rmlui_prod/armor.rml` | +per-row UNEQUIP button (47-54), +picker UNEQUIP SLOT (210), footer hint (177), picker comment (183-188) |
| `src/main/java/bf/ui/prod/MachineScreens.java` | dead `screenId()` removed, note left (F9) |
| `src/main/java/bf/debug/R28Checks.java` | F4/F5 pin section (lines ~496-712) + `rowIcons` helper |
