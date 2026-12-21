# Machine UI Framework — Design Notes

**Prompt:** 16  ·  **Folder:** `15_machines/_framework/`
**Direction:** FIELD SURVEY // LIVING GRID (ruined solarpunk industrial field instrumentation)
**Fonts:** Chakra Petch (display) · Barlow (body) · IBM Plex Mono (telemetry) — OFL, bundled at `00_design_system/assets/fonts/` mirroring `src/main/resources/fonts/`


## Shared workspace (1440×780 anchored center, gap 16)
- **Left — Player Inventory Pane (540px design width):** hotbar 9 + pack 6×6 (54px slots) + held-item handling + cheatsheet. Addresses the missing `templates/player_inventory_pane.ui.json` gap.
- **Right — Machine Frame:** header ≥48px (power toggle with LED + `machine.powerOn`, editable title `machine.customName` max 28 (click-to-edit, caret, Esc cancel, placeholder fallback), status pill `machine.statusCode` (NO POWER/IDLE/RUNNING/BROWNOUT with icon+label+LED), night-debt badge `machine.nightDebtDeltaKw`, recipe dropdown `machine.activeRecipeId` (width 200, empty `— RECIPE —`), overclock slider `machine.overclockPct` 25–200% (width 150, live %), primary metric DRAW/OUTPUT watts, close).
- **Process canvas:** value-driven machine-specific SVG compositions + THERMAL heat bar (warnAt 0.8 → critical + icon), progress arrow (`machine.cycleProgress`, colorToken per machine), canvas metrics row (FLOW/PRESSURE/TEMP/GRID/HEAD/THROUGHPUT), slot bays (input with filter tag, read-only output).
- **Side drawer (256px):** tabbed I/O PORTS (cube port configurator: 6 faces, click cycles DISABLED/ITEM_IN/ITEM_OUT/FLUID_IN/FLUID_OUT/POWER, distinct icon+color+label, legend) + HARDWARE (3) (module slots, startSlotIndex 10, filter machine_hw_module, empty/filled states).

## Machine state language
NO POWER (canvas dimmed, metrics zeroed/dimmed, power path unlit) · IDLE (amber dot) · RUNNING (energy accent, gauge motion) · BROWNOUT (warn accents + debt badge hot) · OVERHEAT (heat bar critical + icon/label, never color-only).

## States (QA harness)
`default` `nopower` `idle` `brownout` `warn` `ddopen` `ocdrag` `titleedit` `ports` `hardware`.

## Exemplar
`fluid_pump_refinery` — recipe dropdown + overclock + tanks (hex fills) + catalyst/byproduct slots + progress + heat, fully interactive.

## Legacy traps handled (see machines.js notes per entry)
screenId reuse (aether_reactor→dynamo, protocol_stash→tether, research→oscilloscope), inherited ore slots on lamps/turrets (removed), inherited dropdowns on sources (hidden or honest standby), FLOW/PRESSURE relabeled truthfully, missing inventory pane (designed here).

## RmlUi architecture
Per-machine RML documents generated from shared template + per-machine canvas partial; machine data model feeds all `machine.*` bindings; gauge fills via width transforms (no relayout); port configurator = 6 buttons around schematic (hit-test safe fallback); drag/drop over scale/DPI documented.
