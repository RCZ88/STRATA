# 18 — MACHINE UIs: GROUP B — THERMAL / PROCESSING / FLUID / DRILLING (10 machines)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `16_MACHINE_UI_FRAMEWORK.md` (shared workspace, widgets/binds, inventory pane, drawer, port configurator, states, responsive rules). Use the framework components/tokens; each machine gets its own purpose-built process canvas, identity and layout.
> **Output folder:** `design/rmlui/15_machines/<machine_id>/` for each id, plus group gallery and per-machine/group NOTES.

---

## 1. Scope

Design the **10 thermal / processing / fluid / drilling** machines — the industrial heart of the base:

1. `arc_brazier`
2. `arc_calibration_lathe`
3. `blast_furnace`
4. `fluid_pump_refinery`
5. `mach_blast_furnace`
6. `mach_fluid_pump_refinery`
7. `mach_jaw_crusher`
8. `mach_rotary_drill`
9. `ore_crusher`
10. `thermal_smelter`

These screens are about **matter and energy transformation**: input materials/fluids → heat/pressure/process → output. They must make it instantly clear what goes in, what comes out, what recipe is active, how far the cycle is, and what is blocking progress. Visual palette emphasizes `thermalHeat` orange/amber, `abyssalCryo` teal, glass/steel process chambers, and clear flow from input → process → output.

---

## 2. Real behavior, data & bindings (authoritative)

Inspect per machine:
- `src/main/resources/ui_screens/machine_<id>.ui.json` and canonical `machine_mach_*.ui.json`.
- `src/main/resources/machines.json` — recipes, power draws, hints, pending `TODO(bible)` notes.
- `MachineScreenLayout.java` — binds/widgets/status codes.
- `Screens.java` for machine open/recipe/overclock routing; `ItemIcons`/item registry/icons for real material icons.

**Shared machine binds/controls (use applicable subset per machine; framework defines visuals):**
- Header: `machine.powerOn` toggle, `machine.customName` editable title (max 28), `machine.statusCode` (`NO POWER / IDLE / RUNNING / BROWNOUT`), `machine.nightDebtDeltaKw` badge, close; recipe dropdown `machine.activeRecipeId` where present in JSON; overclock slider `machine.overclockPct` (25–200%, suffix `%`, width 150) where present.
- Process widgets: `machine.cycleProgress` progress arrow; `machine.tempRatio` heat bar (`warnAt` 0.8); `machine.flowRateLs` (L/s); `machine.pressureBar` (bar); `machine.watts` (W); `machine.gridRatio`; `machine.fluidIn[0].ratio/.hex`, `machine.fluidOut[0].ratio/.hex`; item slots (input slot 0 with filterTag — e.g. `ore`/`catalyst`; output slot 1 read-only), hardware slot grid (start index 10, `machine_hw_module`), I/O ports drawer (6 faces × `DISABLED/ITEM_IN/ITEM_OUT/FLUID_IN/FLUID_OUT/POWER`, bind `machine.portModes`), inventory pane.

### Per-machine briefs

1. **`arc_brazier`** — *GRID LAMP: the arc flame burns only while the network delivers power. Constant draw.* 60 W stat. JSON binds: gridRatio, tempRatio, watts, cycleProgress, status, heat bar etc. It is categorized in Group B in this pack for heat/arc apparatus but functions as a grid lamp/heat source. Legacy generic ore slots are nonsensical.
   - **Visual:** arc brazier chamber — twin carbon/brass electrode arc, contained flame/plasma arc in a bowl/furnace niche; heat glow (`thermalHeat`/`powerArc`) driven by real state; grid ratio / watts readout; heat bar; status. Show it only burns when powered (NO POWER state dark/emberless, RUNNING bright arc). Do **not** show fake item slots; use energy/temp/ports/hardware/inventory.

2. **`arc_calibration_lathe`** — *The gear forge: right-click opens calibration (E enhance, R reforge, K/V keep/revert, P pin, O surge).* 240 W stat, recipes empty in machines.json. Legacy binds: flow/pressure/temp/watts/cycleProgress, input slot 0 filter `ore`, output slot 1 readOnly, fluid tanks, heat, progress, drawer.
   - **Visual:** precision gear forge/calibration lathe: rotating chuck/gear blueprint, tool head, calibration dials/gauges, item input/output slots (calibrated piece in → result out), progress indicator as machining cycle, heat bar, flow/pressure metrics if real (legacy binds exist; present as machine fluid/coolant flow or explain honestly), watt draw. The Keybinds hint for calibration actions: design a **calibration operation legend** (E ENHANCE / R REFORGE / K KEEP / V REVERT / P PIN / O SURGE) as key-glyph instruction strip; these keys are game controls, not fake buttons. Do not invent separate clickable action buttons without marking proposed; keep real slots/metrics/drawer interactive.
   - Make it feel like the player's personal gear-up workstation — distinctive and iconic.

3. **`blast_furnace`** — *Heavy alloy smelting. Feed ore + fuel (key 1), extract alloys (key 2). Hungry draw.* 420 W stat. `machines.json` recipes: `crushed_ferric`×2→`iron_block`×1 (150 ticks), `crushed_cupric`×2→`copper_block`×1 (150), `gold_ore`×1→`gold_block`×1 (160), `iron_ore`×2→`iron_block`×1 (220). Legacy has dropdown activeRecipeId, input/output slots, fluid tanks generic, flow/pressure/temp metrics, heat bar, progress arrow.
   - **Visual:** heavy blast furnace cross-section: tall bricked/steel stack with glowing combustion zone, hot-blast pipes, charging hopper (input slot), tap/spruing output slot receiving alloy block, big temp/heat gauge (warnAt), progress arrow/flame cycle, recipe dropdown with actual recipe names/outputs, DRAW watts, flow/pressure only if meaningful (if legacy fluid binds unused, present metrics honestly or mark proposed; do not fake fluid flow numbers — use real bind values if bound). Strong warning state at high heat.

4. **`fluid_pump_refinery`** — *Legacy refinery pump (kept functional).* Legacy JSON: has dropdown activeRecipeId, overclock slider `machine.overclockPct` 25–200%, `FLOW RATE` L/s, `PRESSURE` bar, input/catalyst slot 0 filter `catalyst`, output/byproduct slot 1 readOnly, input/output fluid tanks with ratio+hex, progress arrow colorToken `abyssalCryo`, heat bar. No recipes/power listed in machines.json (legacy). Also the **framework exemplar** (see prompt 16) — this machine prompt should refine/confirm its full-screen design.
   - **Visual:** refinery pump station: tall glass input and output fluid tanks connected by pipes/valves through a central catalytic reactor/refinery column; flow rate & pressure gauges dominate; overclock slider as a machined throttle with percentage readout and warning range; catalyst slot + byproduct slot; progress arrow/flow animation; heat bar; recipe dropdown. Ensure all controls (overclock, recipe, slots, drawer, inventory) are integrated cleanly and legible.

5. **`mach_blast_furnace`** — *Canonical heavy alloy smelting (blast_furnace line). Feed ore + fuel (key 1), extract alloy (key 2).* 420 W stat, same recipes as blast_furnace, legacy dropdown/binds.
   - **Visual:** canonical blast furnace — should be a distinct, grander/different composition from legacy `blast_furnace` (e.g. twin-stack or monolith furnace with tap-channel and crucible view, different gauge arrangement), still using same real recipes/binds. Must not be a copy of legacy screen with title swapped.

6. **`mach_fluid_pump_refinery`** — *Canonical refinery pump: pressurizes and refines fluid loads. TODO(bible): watt draw + refinery recipes pending the bible pass.* Legacy has dropdown, overclock slider, fluid tanks ratio/hex, flow/pressure, progress arrow, catalyst/byproduct slots, heat bar, etc. (screenId `machine_fluid_pump_refinery`).
   - **Visual:** canonical next-gen refinery — distinct from legacy `fluid_pump_refinery` (e.g. taller multi-stage fractionation columns, pressure dome, dual-tank manifold) using real available binds (flowRateLs, pressureBar, tempRatio, overclockPct, fluidIn/Out ratios/hex, cycleProgress, powerOn/status/debt, dropdown/overclock). Since recipes/watt pending, design the recipe area with honest empty/standby state (`NO REFINERY PROCESS SELECTED` / `AWAITING CONFIGURATION`) and mark proposed recipe/watt bindings in NOTES; do not fake output values.

7. **`mach_jaw_crusher`** — *Canonical crusher (ore_crusher line): feed ORE (key 1) — crushes it into processed output (key 2 extracts). Needs grid power.* 240 W stat. Recipes: `iron_ore`→`crushed_ferric`×2 (60 ticks), `copper_ore`→`crushed_cupric`×2 (60), `coal_ore`→`coal`×3 (40), `gold_ore`→`coal`×1 (80). Legacy dropdown/binds similar to ore crusher.
   - **Visual:** massive jaw crusher — two serrated jaw plates/cheek plates animated with `cycleProgress` (open→closed cycle), ore feed hopper with input slot, crushed output chute/slot, dropdown recipe selector with real recipe names/outputs, heat/wear? (use temp/watts), output metric, status. Emphasize mechanical force/motion; distinct from legacy ore_crusher.

8. **`mach_rotary_drill`** — *Canonical drill rig — TODO(bible): power draw and processing recipes not authored yet. Conductive grid member.* Legacy has dropdown activeRecipeId (likely inherited/template; verify), generic flow/pressure/temp/watts/cycle binds, slots, tanks.
   - **Visual:** rotary drilling rig console — drill string/derrick schematic, rotating bit driven by `cycleProgress` when RUNNING, depth/torque-style informational gauges derived from available real binds (or labeled illustrative), heat bar, watts, status. Since power/recipes pending, avoid fake functional recipe/crafting controls; either hide inherited dropdown or show disabled `NO DRILL PROGRAM CONFIGURED` state and mark proposed bindings/actions (`drillDepth`, `drillTarget`, power draw) in NOTES. Keep real power/status/ports/hardware/inventory interactions.

9. **`ore_crusher`** — *Feed ORE (key 1) — crushes it into processed output (key 2 extracts). Needs grid power.* 240 W stat. Recipes same as jaw crusher; legacy dropdown, input slot filter `ore`, output slot readOnly, flow/pressure/temp/watts/cycle binds, tanks generic.
   - **Visual:** legacy field ore crusher — compact mechanical crusher/grinder (e.g. twin rollers or stamp mill) with hopper input, crushed output receptacle, recipe dropdown (real names/outputs), progress/cycle, watts draw, status; visually distinct from canonical jaw crusher (legacy compact vs canonical heavy jaw).

10. **`thermal_smelter`** — *Feed raw ingots/ore (key 1); the smelter bakes them at temperature (key 2 extracts). Draws watts while smelting.* 480 W stat. Recipes: `crushed_ferric`×2→`iron_block`×1 (120 ticks), `crushed_cupric`×2→`copper_block`×1 (120), `coal`×4→`coal_block`×1 (100), `crushed_ferric`×1→`ferric_billet`×1 (60), `crushed_cupric`×1→`cupric_billet`×1 (60), `sand`×1→`glass`×4 (80). Legacy dropdown, input/output slots, flow/pressure/temp/watts/cycle, heat bar, tanks.
    - **Visual:** thermal electric/induction smelter — glowing crucible/chamber with thermal coils, visible melt/heat gradient tied to `tempRatio` + heat bar with warning threshold 0.8; recipe dropdown listing real recipes; input hopper/output ingot slot; progress arrow; DRAW watts; flow/pressure metrics if meaningful. Distinct from blast furnaces (electric coil/clean thermal lab feel vs heavy industrial brick/stack).

---

## 3. Required deliverables per machine

For **each of the 10 machines**, folder `design/rmlui/15_machines/<machine_id>/` with rendered prototype (shared app parameterized is fine if each machine clearly rendered) +:
```text
screenshots/
  1920x1080_running.png
  1920x1080_no_power_or_idle.png
  1920x1080_brownout_or_warning.png
  1920x1080_recipe_dropdown_open.png    (for machines with real recipe dropdown: blast_furnace, mach_blast_furnace, ore_crusher, mach_jaw_crusher, thermal_smelter, fluid_pump_refinery, mach_fluid_pump_refinery where applicable; for others render an equivalent interaction state e.g. overclock/tooltip/focus)
  1920x1080_io_ports_tab.png
  1920x1080_hardware_tab.png
  1280x720_running.png
  2560x1440_running.png
  3440x1440_running.png
  scale-080.png
  scale-140.png
```
Plus group **`processing_gallery.png` + `.html`** comparing all 10, and **machine matrix** in NOTES.

Key states to include across each machine's gallery:
- RUNNING with real-looking state (recipe selected, input/output present using real item icons/names where possible, progress mid-cycle, temps/heat normal or active) — prototype sample data must be documented in NOTES.
- NO POWER and/or IDLE (at least one full state per machine; both where central to function).
- BROWNOUT / heat warning (`tempRatio >= 0.8` warning styling + icon/label) for heat-producing machines.
- Recipe dropdown open (real recipes from machines.json where authored) with hover/focus/selected; disabled/empty if no recipes.
- Overclock dragging/focus for refinery machines.
- I/O ports tab and HARDWARE tab active; port modes varied.
- Hover/focus-visible on primary controls (power, slots, dropdown, title).
- Reduced-motion note.

---

## 4. Interaction & truthfulness rules

- Use only real binds/actions or explicitly mark proposed controls/bindings in NOTES; never fake live recipe lists or stats for pending machines. Real recipes from `machines.json` and real item icons/names should be used for authored processing machines (disclose any representative live values).
- Item slots: input accepts filtered items (visual filter hint/tooltip); output slot read-only with extraction behavior consistent with game (clicking output collects/extracts if real implementation supports — verify `Screens.java`; mirror real behavior; otherwise show as read-only with tooltip). Drag/drop and held-stack behavior consistent with framework/inventory.
- Recipe dropdown: selecting recipe calls real action/binding; UI states open/list/selected/empty. Overclock slider drag/keyboard with readout and bounds 25–200%. Progress/heat/fluid/tank animations tied to real ratios (prototype uses simulated realistic states, clearly documented).
- Power toggle, editable title, ports, hardware, inventory, close/Esc, keyboard/gamepad focus, input isolation — per framework.
- Pending canonical machines (`mach_rotary_drill`, `mach_fluid_pump_refinery`, and other TODOs in group) must not present invented mechanics as implemented; mark proposals clearly in NOTES and use honest standby/configuration states in prototype where appropriate.

---

## 5. Responsive & scale

Follow framework responsive rules for all 10; capture 1280×720 → 3440×1440 and 80/100/140% scale. Watch complex process canvases (tanks + slots + gauges + recipe/overclock in header) for overlap at 720p/140%; ensure all controls remain reachable and legible.

---

## 6. Acceptance checklist (group B)

- [ ] All 10 machine ids designed, rendered, visually distinct, and cohesive; no template copy with only title/icon change.
- [ ] Real recipes/items/power draws/hints used accurately; pending machines honest with proposed bindings marked.
- [ ] Every applicable bind/widget from each machine's JSON handled (recipe dropdown, overclock, fluid tanks with hex, heat bar warnAt 0.8, flow/pressure/temp/watts, progress, slots, filters, ports, hardware, inventory).
- [ ] Legacy mismatches (nonsensical ore slots on arc_brazier, inherited dropdown on drill, duplicate/legacy vs canonical machines) identified and resolved/marked in NOTES.
- [ ] Required state screenshots per machine + group comparison gallery produced and visually inspected.
- [ ] Interactions work in prototype: recipe dropdown, overclock drag, slots/held item, ports, title edit, tabs, power toggle, focus states.
- [ ] Keyboard/gamepad/focus/tooltips documented; 1280×720 → 3440×1440 + 80/100/140% verified with zero clipping.
- [ ] Per-machine NOTES + matrix complete (binds used, controls, props, sample data, RmlUi mapping, assets).
- [ ] At least two critique/fix passes after visual inspection (hierarchy, gauge readability, process-flow clarity, differentiation).
