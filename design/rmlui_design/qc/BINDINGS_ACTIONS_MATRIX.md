# Bindings & Actions Matrix

## Real (preserved verbatim)
Navigation: nav.continue/mainMenu/graphics/display/camera/audio/sim/controls/codex/inventory/armor/character/crafting/close/pause
Session: pause.new/save/savequit/diagnostics
Settings: set.apply/revert/reset/applyDisplay + gpu.restartNow + set.search/set.dirty
Audio: audio.test/audio.mute + audio.*Live/lastDispatch
Keybinds: kb.rebind/reset/imefix + kb.rows/conflicts/gamepad/imeGuard/rebindHint
Inventory: inv.search, inv.cat.*, inv.packSlot/hotbarSlot/slotCatalog, inv.equipHeld/calibrate/salvage/dropHeld + inv.held/actionNote/sel*/can*/creative/cat*
Crafting: craft.select/make + craft.tag.* + craft.searchField/recipes/ingredients/detail*/qty/canCraft/bench/era
Armor: armor.slotClick/pickSelect/equipSelected/equipHeld/unequipSlot/pickerClose + armor.* view model
Confirm: confirm.yes/no/keep/revert + confirm.title/body/isDisplay/isGeneric
Codex: codex.topic + codex.topics/topicCount/title/entries
Machines: machine.powerOn/customName/statusCode/nightDebtDeltaKw/activeRecipeId/overclockPct/watts/flowRateLs/pressureBar/tempRatio/gridRatio/cycleProgress/fluidIn[0]/fluidOut[0]/portModes

## Proposed (marked in prototypes & NOTES)
world.begin - set.applyClose/discardClose - confirm.progress01/tone/busy - notification tone/icon/ttl - toast routing dedupe - tooltip focus trigger - context menu ctx.* - machine: solarIrradiance, drillProgram, assemblerProgram, roboticsProgram, stashContents, researchTree, relayLog*, pylonLineLoad, turretTarget/ammo/range, conveyorThroughput, waterwheelHead, capacitorFlowDir.

Full required data-contract changes: DATA_CONTRACT_CHANGES.md.
