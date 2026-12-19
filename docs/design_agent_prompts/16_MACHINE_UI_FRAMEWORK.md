# 16 — MACHINE UI FRAMEWORK (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, `12_INVENTORY.md` (player inventory pane & held-stack semantics), and the frontend-design skill.
> **Output folder:** `design/rmlui/15_machines/_framework/`

---

## 1. Assignment

Design the **shared Machine Workspace framework** that all **32 machine UIs** will use. Individual machine prompts (`17`, `18`, `19`) then create purpose-built layouts and visual identities inside this framework — the framework must give them strong shared anatomy, controls, states and tokens **without forcing every machine into the same generic screen**.

Deliver:
1. The complete shared machine workspace shell + components (rendered, interactive).
2. A fully realized exemplar machine screen (`fluid_pump_refinery` is a good complex case: has recipe dropdown, overclock slider, fluid tanks, heat bar, progress, slots, drawer) showing the framework in action.
3. Written framework contract (`NOTES.md`) that prompts 17–19 follow.

---

## 2. Real context & machine data model

Inspect these first — they define exact controls, bindings, geometry and capabilities:
- `src/main/resources/ui_screens/machine_*.ui.json` — 32 machine screen files, format `strata.machine.ui.v1`, with `layer: "INTERACTIVE_WORKSPACE"`, `inputPolicy: "CONSUME_ALL"`, root `split_pane` anchored center, size `[1440, 780]`, gap 16; `include_template` `templates/player_inventory_pane.ui.json` width 540; `machine_frame` SDF panel; header row 48; `process_canvas`; `side_drawer` width 256.
  - **Known gap:** `templates/player_inventory_pane.ui.json` is referenced by all machine JSON files but does not exist as a standalone file in the repo — design the player inventory pane as part of this framework using the inventory design language from prompt 12 (hotbar + pack slots, item icons, counts, held item drag/drop). Flag this in NOTES for implementation.
  - **Known trap:** several canonical `machine_mach_*.ui.json` files reuse a legacy `screenId`/template (e.g. `mach_aether_reactor` uses `screenId: machine_dynamo_core`, `mach_protocol_stash` uses `machine_field_tether_stake`, `mach_research_terminal` uses `machine_oscilloscope_field_console`) and inherit generic example controls (e.g. `ore` input slots on lamps/turrets). Design by **machine key** and actual machine behavior, not blindly by legacy screenId; keep only controls backed by real machine semantics/bindings, and mark missing bindings/actions as **proposed** for the implementation agent.
- `src/main/java/bf/ui/MachineScreenLayout.java` — widget list, binding semantics, status codes, dimensions, process canvas behavior.
- `src/main/java/bf/ui/prod/Screens.java` — machine screen open/close/action routing, machine view-model feeding (`machine.*` binds), inventory/slot interactions, recipe/overclock handling.
- `src/main/resources/machines.json` — authoritative machine hints, power draws, recipes, console comments, pending `TODO(bible)` notes for canonical machines. Use real behavior; do not invent fake mechanics for pending machines.
- `src/main/resources/ui_screens/machine_*.ui.json` for per-machine variations (some include `dropdown` activeRecipeId, `slider_numeric` overclockPct min 25 max 200 suffix `%` width 150, `title` overrides for HV RELAY TRANSFORMER / OPTICAL RELAY SOLAR).
- `ui_theme.json` light-law colors (`powerArc`, `thermalHeat`, `abyssalCryo`, `lumenCurrent`, `gloomViolet`, status colors `runningOk`, `warnFull`, `critJammed`, `poiseBrass`, `kineticArmor`), `src/main/resources/rmlui/theme.rcss` (old prototype machine styling), `MachineScreenLayout.java` draw commands.

### Machine widget & binding contract

| Widget / control | Bind / behavior |
|---|---|
| `toggle_icon_button` (power) | `machine.powerOn` (bool) — toggles machine power. Icon + clear ON/OFF state; keyboard/gamepad + click. |
| `editable_title` | `machine.customName` (string, max 28 chars) — click to edit in place, caret/selection, Enter commits, Esc cancels; dirty/error states; fallback to machine type name when empty. |
| `status_pill` | `machine.statusCode` — real values from `MachineBinds.setStatusCode`: `NO POWER`, `IDLE`, `RUNNING`, `BROWNOUT` (also possibly other machine states; handle generic status strings). Always icon + label, never color-only. |
| `mono_badge` | `machine.nightDebtDeltaKw` — signed kW debt readout (`format: "kW DEBT"`), warning styling via `warnFull`; icon/label paired. |
| `dropdown` | `machine.activeRecipeId` — recipe selector (only on machines with recipes). Closed/open/keyboard/focus states; displays recipe names or `— RECIPE —` when empty. |
| `slider_numeric` | `machine.overclockPct` — 25–200%, suffix `%`, drag + keyboard; value readout; focus ring; used by `fluid_pump_refinery` and `mach_fluid_pump_refinery`. |
| `mono_metric` | `machine.watts` (W; labels `DRAW`, `OUTPUT`), `machine.flowRateLs` (L/s, label `FLOW`/`FLOW RATE`), `machine.pressureBar` (bar, label `PRESSURE`), `machine.tempRatio` (label `THERMAL`, format `x`), `machine.gridRatio` (label `GRID`/`GRID LOAD`, format `x`), `machine.overclockPct` (%) — large readable telemetry values. |
| `progress_arrow` | `machine.cycleProgress` (0..1) — direction/process indicator; `colorToken` varies by machine (e.g. `abyssalCryo`, `powerArc`). Must animate smoothly from real values, not fake. |
| `heat_bar` | `machine.tempRatio` (0..1) with `warnAt` (0.8 in legacy JSON) — heat gradient from cool to `thermalHeat`; at/above warn threshold shifts to `critJammed` + warning icon/label (never color-only). |
| `fluid_tank` | `machine.fluidIn[0].ratio` / `machine.fluidOut[0].ratio` (0..1) + `.hex` color (fluid color); segmented/glass tank with fill level, surface/flow cue, capacity tick scale, empty/full/hot states. |
| `item_slot` | `slotIndex` (0 input, 1 output in legacy process canvas; 0 may have `filterTag` e.g. `ore`/`catalyst`, 1 may be `readOnlyInput: true` output slot), real item icon when filled, count, filter/acceptance feedback, hover/focus/drag/drop consistent with prompt 12 (held stack behavior, no item loss). |
| `slot_grid` | Hardware module slots: 3 columns × 1 row starting at `startSlotIndex: 10`, `filterTag: "machine_hw_module"` — inside HARDWARE drawer tab. |
| `tabbed_drawer` | Side drawer width 256 with tabs: `I/O PORTS` and `HARDWARE (3)`. Active tab state, keyboard switching. |
| `cube_port_configurator` | 6-face port map bound to `machine.portModes` (int[6]); cycle modes: `DISABLED`, `ITEM_IN`, `ITEM_OUT`, `FLUID_IN`, `FLUID_OUT`, `POWER`. Each face clickable to cycle mode; needs clear face orientation labels (top/bottom/north/south/east/west or actual machine facing) and distinct icon+label+color for each mode. |
| `sdf_panel` / layout containment | Styled panel surface (`machine_frame`, inner `process_canvas` surface `layer0Base`) with anchor/width/flex behavior. |

**Machine layer/input contract:** screen opens as an interactive workspace over the live world: cursor released, gameplay input and weapon fire suppressed (`inputPolicy: CONSUME_ALL`), Esc/close returns to play; clicks/wheel/keyboard all route to UI while open. Machines should share a close affordance (`X`/`ESC` glyph) and work with keyboard/gamepad focus.

---

## 3. Visual concept & shared anatomy

**Direction:** `FIELD SURVEY // LIVING GRID` industrial apparatus consoles — **each machine is a distinct field instrument**, but all live in the same brass/glass/gunmetal instrumentation family. No flat rectangles; use layered glass/steel panels, hairline brass frames, chamfered corners, survey brackets, subtle grid/noise/scanline, engraved micro-headers, tabular mono telemetry, segmented gauges/LED ladders, light-law accent colors.

**Shared workspace layout (baseline 1440×780 at 1080p, anchored center over dimmed world):**
- **Backdrop:** world scrim/veil + vignette; machine workspace floats above, still showing hints of world at edges.
- **Split:**
  - **Left: Player Inventory Pane (540px design width)** — reuse inventory components: compact pack grid (6×6 or adapted) + hotbar row + held-item handling + tooltips, with clear section headers (`CARGO // PACK`, `HOTBAR`); drop target for quick transfer where real implementation supports it; focus/hover/drag states consistent with prompt 12. Must fit height ~780 without cramped slots (compute slot size; e.g. 6×6 grid ~46–52px slots at 1080p or similar; check legibility).
  - **Right: Machine Frame** — flex 1, contains:
    - **Machine Header (>=48px):** left→right: power toggle (machined illuminated switch with `ico_power` or custom icon, active state), editable custom name (display typography/strong label, inline click-to-edit), status pill (`statusCode` with icon+label + LED), night-debt badge, context controls where applicable (recipe dropdown width ~200, overclock slider ~150), spacer, primary metric (e.g. `DRAW 180 W`), close button. For per-machine layouts, the header anatomy can adapt/reflow but must contain all applicable controls for that machine.
    - **Process Canvas (flex 1, surface `layer0Base`):** the purpose-built heart of each machine. Shared component vocabulary:
      - fluid tanks (in/out) with real hex color and level; pipe/flow connectors showing direction
      - input/output slots (`slot_input`, `slot_output` etc.) with filter/read-only states and labels (`INPUT`, `OUTPUT`, `CATALYST`, `BYPRODUCT`)
      - progress/process indicator (`progress_arrow` or a more bespoke machine-specific visualization within same semantics; must reflect `cycleProgress`)
      - heat bar, metrics (FLOW/PRESSURE/TEMP/WATT/GRID LOAD), status lights
      - machine-specific visual motif (see prompts 17–19) — e.g. furnace chamber cross-section, crusher jaw plates, turbine wheel, battery cells, pylon span, relay oscilloscope trace, conveyor flow lane, turret radar arc, research terminal readout. Use SVG/PNG/Rcss shapes built for this kit; **consistent style** across all 32.
    - **Side Drawer (256px):** tabbed `I/O PORTS` (cube port configurator, 6 faces; mode cycling with immediate visual feedback + tooltip naming mode) and `HARDWARE (3)` (3 module slots, `machine_hw_module` filter, item icons/counts/tooltips). Collapsible/alternative placement allowed on narrower layouts, but both tabs/controls remain reachable; document responsive behavior.

**Machine state language (shared):**
- **NO POWER:** dim/desaturated power path, unlit status LED, label `NO POWER` + plug-off icon; controls that require power visually explain cause (not dead).
- **IDLE:** powered, standby amber/teal dot, progress at rest, label `IDLE`.
- **RUNNING:** active energy flow accent (`powerArc` amber or machine-light-law color), progress animation, gentle gauge motion, label `RUNNING`.
- **BROWNOUT:** warning state with amber/red accents + icon/label `BROWNOUT`, grid ratio warning; never rely on color alone.
- **Heat warning (`tempRatio >= warnAt`):** heat bar shifts to critical styling + icon/label (`OVERHEAT`/`HOT`) with accessible text; avoid flashing.
- **Warning / debt:** `nightDebtDeltaKw` badge with sign and `kW DEBT`.

**Controls & components to design (framework deliverable):**
- Power toggle (on/off/hover/focus/pressed/disabled? states)
- Editable title (display, hover, editing with caret/selection, empty placeholder `UNNAMED <MACHINE>`, max 28, error/commit/cancel)
- Status pill + LED states (RUNNING / IDLE / NO POWER / BROWNOUT / generic)
- Mono badge (debt warning/neutral)
- Recipe dropdown (closed/open/long list/selected/disabled/empty)
- Numeric overclock slider (default/drag/focus/min/max, readout `150%`)
- Mono metrics (with labels/units, delta/warning states where applicable)
- Fluid tank (levels 0/25/50/75/100, custom fluid hex colors, hot/warn state, bubbles/flow cue subtle; labels IN/OUT)
- Heat bar & threshold warning
- Progress arrow / progress ring / cycle tracker (0%, mid, complete, paused; color tokens)
- Item slots (empty/filled/icon/count/hover/focus/filter mismatch/read-only output/disabled; held item drag ghost and drop highlight)
- Player inventory pane (compact pack + hotbar + held stack; empty slots; tooltips)
- Tabbed drawer (I/O PORTS active, HARDWARE active; tab hover/focus)
- Cube port configurator: 6-face cube diagram (isometric/schematic), each face showing current mode icon/color/label, hover/focus, cycle interaction, legend of all 6 modes (`DISABLED`, `ITEM_IN`, `ITEM_OUT`, `FLUID_IN`, `FLUID_OUT`, `POWER`) with icon + text; tooltips.
- Hardware module slot grid (3 slots, empty/filled/hover/focus/drag)
- Close button / Esc hint
- Tooltips for every icon-only control / technical readout (hover + keyboard focus)

---

## 4. Framework states to render (gallery + exemplar)

Render these states at minimum in `_framework` (using exemplar `fluid_pump_refinery` or composited states):
1. Machine RUNNING, powered, cycle mid-progress, fluids partly filled, input item present, output present, heat normal, drawer on I/O PORTS.
2. Machine NO POWER (dimmed power path, status, still interactive controls where appropriate).
3. Machine BROWNOUT + heat warning (`tempRatio >= 0.8`), night debt warning badge.
4. Machine IDLE (powered, no cycle).
5. Recipe dropdown open with several real/representative recipes (from machines.json recipes for this machine or plausible; disclose sample).
6. Overclock slider dragging + focus (readout updating, e.g. 175%).
7. Editable title in edit mode (caret, selection) + empty placeholder state.
8. I/O PORTS drawer active — port modes varied across 6 faces (all six modes represented across gallery) and hovered/focused face showing tooltip/cycle affordance.
9. HARDWARE tab active — module slots empty and filled, hover/focus/drag acceptance.
10. Inventory pane: populated, slot hover/focus, held stack dragged over an accepted input slot (valid highlight) and over invalid slot (reject cue).
11. Focus-visible states for power toggle, recipe dropdown, overclock, slots, tabs, port faces, close; gamepad/keyboard hints.
12. Reduced-motion variant.

All states must live in an interactive HTML prototype (`index.html` with controls switching states/drawer tabs/port modes/sliders/title editing/held stack), plus a state contact sheet.

---

## 5. Individual machine customization contract

Framework defines tokens/components; **each of the 32 machines must still have a purpose-built layout and visual identity reflecting its actual function** (prompts 17–19). For each machine, the design agent must:
- Keep all applicable real binds/controls from its JSON (`powerOn`, `customName`, `statusCode`, `nightDebtDeltaKw`, `activeRecipeId` if present, `overclockPct` if present, metrics/tanks/heat/progress/slots/ports/hardware drawer present or intentionally adapted per real semantics).
- Define a custom **process canvas composition** (not just a title/icon swap): machine-specific diagram/illustration, gauge arrangement, input/output flow.
- Use real machine behavior from `machines.json` hints; for canonical machines with pending `TODO(bible)` behavior, design within available fields and explicitly mark proposed bindings/controls in NOTES instead of inventing fake live values.
- Document any controls present in legacy JSON that are nonsensical for that machine (e.g. `ore` slot on a lamp) and whether they should be removed/hidden or repurposed; do not preserve fake/dead controls in the redesign.

---

## 6. Responsive & scale

- Legacy canvas 1440×780 anchored center. Must work at **1280×720** (scale/fit or responsive reflow: likely reduce inventory panel width/slot size, compact header, drawer behavior) through **3440×1440** (stay anchored/centered, do not stretch meters across huge width), UI scales **80/100/140%**.
- Define breakpoints/behaviors:
  - 1280×720: canvas fit/scale strategy; inventory pane compact; header controls may wrap into a second row; drawer may become collapsible tabbed strip/overlay while remaining complete; no clipping/overlap; all controls reachable.
  - 140% scale: reflow/reflow priority; inner process canvas scroll only if unavoidable; CRAFT no—no scroll traps; port configurator stays legible.
- No horizontal scrolling of the whole workspace; fixed/sticky headers inside machine frame if content overflows (prefer layouts that fit).

---

## 7. RmlUi 6 mapping notes (required in NOTES.md)

- Document RML structure: workspace root split pane, inventory pane template, machine frame, header, process canvas, drawer; semantic component classes.
- Machine bindings as data model fields; how dynamic per-machine widgets/visibility are toggled (controller-provided model or per-machine RML documents generated from shared template + per-machine partials). Recommend an architecture that lets all 32 screens have bespoke layouts without duplicating inventory pane code.
- SVG/PNG strategy for machine diagrams/icons; crisp at @2x; how tank fill/heat/progress are rendered (RCSS widths/gradients vs custom decorators) and updated from binds without per-frame layout churn.
- Editable title text input behavior (caret/selection, max 28, IME/paste, commit/cancel) and focus management in RmlUi.
- Dropdown overlay z-order inside machine frame; tooltip z-order; drawer clipping constraints.
- Cube port configurator interaction (hit-testing six faces; need face hit regions) — describe implementation approach and fallback (6 labeled buttons arranged around cube schematic).
- Drag/drop/hover coordinates with UI scale/DPI; no hit-test offset bugs; right/middle release forwarding notes for machine UI.
- Reduced motion: gauge/progress animation fallback; no flashing > safe thresholds.

---

## 8. Deliverables

```text
design/rmlui/15_machines/_framework/
  index.html                    ← interactive framework + exemplar machine (fluid_pump_refinery) with all states/controls
  styles.css
  app.js
  components.html               ← optional separate component/state gallery (or section in index.html)
  assets/                       ← machine diagrams, icons, textures, item icons, glyphs, fonts
  screenshots/
    1920x1080_exemplar_running.png
    1920x1080_exemplar_no_power.png
    1920x1080_exemplar_brownout_heat.png
    1920x1080_exemplar_idle.png
    1920x1080_dropdown_open.png
    1920x1080_overclock_dragging_focus.png
    1920x1080_title_editing.png
    1920x1080_io_ports_tab.active.png
    1920x1080_hardware_tab_active.png
    1920x1080_inventory_drag_valid_invalid.png
    1920x1080_focus_states.png
    1280x720_exemplar_running.png
    2560x1440_exemplar_running.png
    3440x1440_exemplar_running.png
    scale-080.png
    scale-140.png
    state_gallery.png
  NOTES.md                      ← full framework contract, bindings/widgets table, states, responsive rules, RmlUi mapping, asset manifest, proposed vs existing behavior for pending machines
```

---

## 9. Acceptance checklist

- [ ] Shared framework is complete, cohesive with STRATA, and beautiful as a standalone instrument console.
- [ ] Every widget/bind from `MachineScreenLayout` and machine JSON represented with real names/semantics; status codes and warning thresholds honest.
- [ ] Player inventory pane designed (missing `templates/player_inventory_pane.ui.json` gap addressed) reusing inventory design language with real icons/drag states.
- [ ] I/O port configurator (6 faces, 6 modes) and HARDWARE (3) drawer tabs fully designed and interactive; module grid uses startSlotIndex 10 semantics.
- [ ] Exemplar `fluid_pump_refinery` full flowing design proves dynamic machine UI with recipe dropdown, overclock slider, fluid tanks, heat, progress, slots, inventory.
- [ ] All framework states rendered, interactive, and visually inspected; hover/focus/pressed/disabled distinct.
- [ ] Keyboard/gamepad focus model + Esc/close, editable title, dropdown, slider, ports, drag/drop documented; focus visible.
- [ ] 1280×720 → 3440×1440 + 80/100/140% verified; no clipping/overlap.
- [ ] `NOTES.md` is a complete contract prompts 17–19 can follow: per-machine requirements, legacy mismatches/traps (`screenId` reuse, missing template, nonsensical inherited slots), proposed binding/action list, RmlUi architecture, responsive rules, assets.
- [ ] At least two critique/fix passes after screenshot inspection.
