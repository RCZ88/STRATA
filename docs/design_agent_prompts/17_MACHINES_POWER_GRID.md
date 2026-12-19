# 17 — MACHINE UIs: GROUP A — POWER GENERATION / STORAGE / GRID (13 machines)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and especially `16_MACHINE_UI_FRAMEWORK.md` (shared workspace, widget/bind contract, inventory pane, drawer, port configurator, states, responsive rules). Use the framework's components/tokens; **each machine below still gets a purpose-built process canvas, visual identity and layout tailored to its real function**.
> **Output folder:** `design/rmlui/15_machines/` — one subfolder per machine id (`design/rmlui/15_machines/<machine_id>/`), plus a shared group `state_gallery.png` / index if useful. You may implement one shared HTML/CSS app parameterized per machine, but each machine must have its own designed screen, screenshots, and notes.

---

## 1. Scope

Design the **13 power generation / storage / grid** machines:

1. `capacitor_bank`
2. `catenary_power_pylon`
3. `dynamo_core`
4. `mach_aether_reactor`
5. `mach_battery_bank`
6. `mach_hv_relay_transformer`
7. `mach_optical_relay_solar`
8. `mach_steam_geothermal`
9. `mach_waterwheel_gen`
10. `waterwheel_generator`
11. `waterwheel_gen`
12. `camp_transformer_box`
13. `field_tether_stake`

These are the machines that generate, buffer, transmit, transform or project the electrical grid (and the related field tether / camp breaker hardware). Their UIs should feel like the **power backbone**: high-energy amber (`powerArc`) / teal (`abyssalCryo`) / green grid health, clear source→storage→grid flow, large readable watts/voltage/charge indicators, and a distinct silhouette/diagram per machine.

---

## 2. Real behavior, data & bindings (authoritative)

Inspect per machine:
- `src/main/resources/ui_screens/machine_<id>.ui.json` + `machine_mach_*.ui.json` for controls/binds actually present (all include may have shared binds; some have extra metrics/tanks).
- `src/main/resources/machines.json` (entries/hints for each key; note pending `TODO(bible)` status for canonical machines) and machine/grid code (`ElectricalSystem`, `HeadlessTest` references if useful).
- `MachineScreenLayout.java` for bind semantics (`machine.*`).
- `ui_documents/prod` / docs for grid terminology (wattsPerHead = 45, lossPerHop = 0.03, maxHops = 24 from `machines.json` `grid` — use these real constants where you display explanatory grid info).

**Shared machine controls/binds available (use what applies to each machine):**
- Header: `machine.powerOn` toggle, `machine.customName` editable title (max 28), `machine.statusCode` status pill (`NO POWER / IDLE / RUNNING / BROWNOUT`), `machine.nightDebtDeltaKw` (kW DEBT badge), close.
- Metrics: `machine.watts` (W; labels may be `DRAW`/`OUTPUT`), `machine.gridRatio` (`x`; grid load/output ratio), `machine.flowRateLs` (L/s), `machine.pressureBar` (bar), `machine.tempRatio` (x / heat), `machine.cycleProgress` (0..1 progress arrow), `machine.fluidIn[0]` / `fluidOut[0]` ratio+hex (only if present in JSON — check per file!), `machine.overclockPct` (only on specific machines), `machine.activeRecipeId` (only if present).
- Slots: legacy JSON includes `slot_input` (slotIndex 0, filterTag varies) and `slot_output` (slotIndex 1, readOnlyInput true); **only show if the machine genuinely uses items** (e.g. dynamo fuel). For machines where inherited slots are nonsensical (lamps/pylons/reactors without item I/O), replace with honest machine-specific panels or hide; document in NOTES and mark any proposed binding needed for real capability.
- Drawer: `I/O PORTS` (cube port configurator, 6 faces × modes `DISABLED / ITEM_IN / ITEM_OUT / FLUID_IN / FLUID_OUT / POWER`, bound `machine.portModes`) and `HARDWARE (3)` (3 slots, `machine_hw_module`, startSlotIndex 10). These are shared machine capabilities; include where appropriate/consistent with framework.
- Inventory pane on left included via split pane (540px design width, shared compact pack/hotbar pane) per framework.

### Per-machine briefs

Use exact ids for filenames/folders. For each: identity/visual concept, real function, process canvas focus, controls to include, states to highlight, and pending/TODO caveats.

1. **`capacitor_bank`** — *Buffers surplus watts; charge bars mirror the live network ratio* (power draw stat 40 W in machines.json). Legacy metrics: DRAW (watts), OUTPUT (watts), GRID LOAD (`mesh.gridRatio`), fluid/heat legacy generic.
   - **Visual:** bank of heavy capacitor cells/canisters (3–5 charge columns) linked by bus bars; charge fill mirrors `gridRatio`; input/output power flow line; temperature gauge for thermal safety; status LED rail.
   - **Canvas:** large charge bank + grid load gauge (radial or segmented) + watts in/out; optional subtle electrical arc motif when charging/discharging. Show charge direction (charging vs discharging) only if real state supports; otherwise show static grid ratio honestly + flow arrows derived from watts/status.
   - **Controls:** power toggle, title, status, debt badge, metrics DRAW/OUTPUT/GRID LOAD, heat bar, progress/cycle indicator if meaningful, drawer/inventory. Avoid fake ore slots (mark hidden/repurposed).

2. **`catenary_power_pylon`** — *Carries power across long distances (hops cost loss %). Chain pylons between networks.* 0 power in machines.json. Grid constants: lossPerHop 3%, maxHops 24.
   - **Visual:** a pylon line / catenary span diagram across a survey grid segment: source node → repeater hops → load, with hop count scale, per-hop loss annotation (real 3% constant), flow telemetry (`FLOW`, `PRESSURE`? For pylon, legacy binds include FLOW/PRESSURE — reinterpret labels honestly or show as power-line flow/pressure if real data maps; if flow/pressure values are not meaningful for a pylon, propose proper line-load/hop metrics and mark proposed). Big line diagram with pylons/cables, status lights at nodes.
   - **Controls:** power toggle, title, status, debt badge, watts, grid/flow meters, ports (POWER faces emphasized in port configurator), hardware, inventory. No item slots unless real.

3. **`dynamo_core`** — *Fuel-burning source: load fuel (key 1) — it burns watts into the grid.* 180 W stat. Legacy: input slot 0, output slot 1, progress arrow, heat bar, DRAW/OUTPUT/GRID LOAD metrics, fluid tanks generic.
   - **Visual:** cutaway dynamo/rotor with spinning flywheel/coil rings; fuel hopper/input slot feeding a burn chamber; progress arrow as burn cycle; heat bar as coil temperature; output watts and grid load/grid ratio prominent; fuel slot real (filter tag from JSON says `ore` but real hint says fuel — design as fuel intake and note the legacy filter mismatch to fix in implementation).
   - **Canvas:** left fuel intake + burn chamber, center rotor/generator with cycle progress, right output watts flying to grid; temperature and meters. Drawer ports/hardware.

4. **`mach_aether_reactor`** — *Canonical aether reactor core. TODO(bible): reactor I/O not authored yet. Conductive grid member.* Legacy file `machine_mach_aether_reactor.ui.json` reuses `screenId: machine_dynamo_core` and has gridRatio/GRID LOAD binds.
   - **Visual:** the marquee "wonder machine": containment chamber / aether core with concentric rings, lattice or plasma-like restrained energy motif (amber/teal, no generic purple slop), grid load output gauge, thermal containment bar, status. Since I/O pending, base UI on real available binds (`powerOn`, `customName`, `statusCode`, `nightDebtDeltaKw`, `watts`, `gridRatio`, `tempRatio`, `cycleProgress`, ports/hardware). Do not fabricate reactor fuel/recipe controls; design a clean **planned/I/O telemetry** panel if needed and list proposed bindings in NOTES (e.g. `reactorOutput`, `containment`) clearly marked.
   - **States:** NO POWER/BROWNOUT/RUNNING/IDLE; showcase as a hero power machine.

5. **`mach_battery_bank`** — *Canonical storage bank (capacitor_bank line): buffers surplus watts. Its charge bars mirror the live network ratio.* Legacy reuses `machine_capacitor_bank` layout/binds (gridRatio etc.).
   - **Visual:** canonical heavy storage rack distinct from legacy capacitor bank — e.g. stacked cell modules with charge segments, bus bars, percent readout, grid load gauge, subtle cell-balance ticks; can share component vocabulary with capacitor_bank but must have its own silhouette/composition (larger modular rack, different gauge layout).

6. **`mach_hv_relay_transformer`** — *Canonical HV relay: carries power across long distances (hops cost loss %). Chain them between sources and loads.* Title in JSON: `HV RELAY TRANSFORMER`. Legacy reuses pylon bindings (FLOW/PRESSURE/DRAW etc.).
   - **Visual:** high-voltage transformer with coil windings, insulator bushings, step-up/step-down schematic and hop/link diagram; emphasize grid transmission and loss; distinct from catenary pylon (transformer hardware focus vs span). If real relay data limited to legacy binds, display them with honest labels/tooltips and mark proposed relay metrics.

7. **`mach_optical_relay_solar`** — *Canonical solar relay. TODO(bible): source tuning pending — intended as a daylight power source.* Title JSON: `OPTICAL RELAY SOLAR`. Legacy binds flow/pressure/temp/watts/cycle.
   - **Visual:** solar collector array/optics dish + daylight collector schematic; power curve/irradiance-style indicator that maps to available real metric (`tempRatio`/watts/cycleProgress) only if truthful; annotate as illustrative diagram. Amber-sun/lumen current accents, cool slate glass. Avoid claiming a specific daylight % numeric unless real bind exists — propose binding `machine.solarIrradiance` in NOTES if needed.

8. **`mach_steam_geothermal`** — *Canonical geothermal bore. TODO(bible): source tuning pending — intended as a heat-driven power source.* Legacy has dropdown activeRecipeId (odd for a source; check if genuine — likely inherited; note it) and flow/pressure/temp/watts/cycle, fluid tanks.
   - **Visual:** geothermal bore/steam cycle schematic — borehole cross-section, steam pressure vessel, turbine/piston; big TEMP + PRESSURE gauges, fluid tank(s) with real hex colors, steam flow (flowRateLs), output watts, heat bar. Use real bindings (flowRateLs, pressureBar, tempRatio, watts, fluid tanks, cycleProgress). If `activeRecipeId` dropdown is inherited/nonsensical for this source, hide it or mark proposed and document.

9. **`mach_waterwheel_gen`** — *CONSOLIDATED HYDRO SOURCE (was hydro_turbine / waterwheel_gen / waterwheel_generator): needs a water head above the wheel — deeper column = more watts.* 0 power stat. Legacy reuses waterwheel/dynamo-ish gridRatio binds.
   - **Visual:** canonical hydro source — waterwheel/turbine cross-section with **water head column** height visualization (derived from real readable state/status or illustrative with note), wheel rotation tied to `cycleProgress` (if it represents wheel cycle) or subtle ambient when RUNNING, output watts + grid load (`gridRatio`), temperature. Distinct as the flagship hydro machine.

10. **`waterwheel_generator`** — *Legacy hydro machine kept functional for saves/camps.* Legacy binds gridRatio/watts/heat/status.
    - **Visual:** classic legacy waterwheel generator screen — simpler wooden/brass wheel, river-flow schematic, output watts + grid load, status; visually related to `mach_waterwheel_gen` but clearly a different legacy unit (not a copy-paste); note legacy compatibility in NOTES.

11. **`waterwheel_gen`** — *Legacy hydro machine (another legacy hydro block id) kept functional for saves/camps.* Legacy binds gridRatio/watts/heat/status.
    - **Visual:** third hydro variant — differentiate clearly (e.g. compact camp micro-hydro turbine / older mark) within same family; avoid confusing players: show machine family tag (`HYDRO // LEGACY` or canonical vs legacy marker) honestly in header/title fallback, using actual machine name from game if available. If distinction is purely internal, document design treatment; still produce distinct UI composition per requirement.

12. **`camp_transformer_box`** — *Raider-camp generator source. Right-click trips/resets its manual breaker.* 0 W stat. Legacy generic binds (flow/pressure/temp/watts/cycle/ports/hardware).
    - **Visual:** rugged camp transformer cabinet with a big **manual breaker lever** (TRIPPED / ON / RESET affordance), warning-stripe micro-accents, coil/transformer schematic, output/flow metrics, status. The breaker trip/reset actual control should map to real behavior; if no existing bind/action exists in legacy JSON, design the breaker as a status/indicator driven by `powerOn`/`statusCode` plus mark proposed action/binding for explicit trip/reset in NOTES (do not show a fake clickable breaker without marking proposed). You may design `powerOn` toggle as the breaker-like control if semantically appropriate — document decision.

13. **`field_tether_stake`** — *Anchors a tether field when powered. Pair stakes to fence hostile spawns.* 0 W stat. Legacy `screenId: machine_field_tether_stake`, generic binds.
    - **Visual:** tether field geometry — two stakes/anchors connected by a glowing field line, radius/boundary arc, power feed node, status indicator (ACTIVE when RUNNING/powered); field strength/coverage diagram derived only from real binds (`powerOn`, `statusCode`, `cycleProgress`/`watts`/`tempRatio`); mark proposed bindings for linked stake count/field radius if needed. Keep palette teal/verdigris for containment field, not purple-slop.

---

## 3. Required design deliverables per machine

For **each of the 13 machine folders** `design/rmlui/15_machines/<machine_id>/`:
```text
<machine_id>/
  index.html (or shared app with route; folder may contain machine-specific HTML/partial + assets or a README linking to shared prototype with `?machine=<id>` — must clearly render this machine)
  assets/ (machine-specific diagrams/icons as needed; shared assets may be referenced)
  screenshots/
    1920x1080_running.png
    1920x1080_no_power_or_idle.png
    1920x1080_brownout_warning.png
    1920x1080_io_ports_tab.png
    1920x1080_hardware_tab.png
    1280x720_running.png
    2560x1440_running.png
    3440x1440_running.png
    scale-080.png
    scale-140.png
  NOTES.md (or consolidated group NOTES.md with per-machine sections — must cover every machine)
```
Plus a **group comparison sheet** `design/rmlui/15_machines/power_grid_gallery.png` (and `.html`) showing all 13 screens side-by-side/thumbnails so reviewers can verify they are distinct yet cohesive, and a **machine matrix** in NOTES mapping machine id → real binds used → controls included → proposed binds/actions → legacy mismatches resolved.

Group-specific states to render for each machine:
- RUNNING at a representative live state (power on, active values)
- NO POWER (or IDLE if more illustrative — include both across the group and at least one full no-power state per machine in state gallery)
- BROWNOUT / heat warning where applicable (at least the warning-capable ones; render warning variants)
- Drawer I/O PORTS active with varied port modes; HARDWARE active with module slots
- Hover + focus-visible state on primary controls; focus ring visible
- Reduced-motion noted in NOTES

You may use prototype interaction to switch states (buttons/query params) and capture screenshots of each.

---

## 4. Interaction & truthfulness rules

- Every visible control maps to a real action/bind from the framework or is explicitly documented as a **proposed** control in NOTES (and ideally visually marked in prototype state label only, not shipped UI). No dead decorative controls masquerading as interactive.
- Use real machine names/hints/recipes/constants (e.g. 3% loss per hop, 24 max hops, watts values from machines.json where shown as nominal/current draw; in prototype label representative live values clearly in NOTES).
- Pending canonical machines (`mach_aether_reactor`, `mach_optical_relay_solar`, `mach_steam_geothermal`) must not invent fake mechanics presented as implemented; design attractive layouts around real binds and clearly propose needed bindings/actions for implementation.
- Power toggle, editable title (max 28), recipe/overclock if applicable, ports cycling, hardware slots, inventory drag/drop, tooltips hover+focus, keyboard/gamepad focus, Esc/close, input isolation over world — all follow framework contract.
- Visual consistency: shared typography/controls/panel language/icon style; differentiated machine canvases, accent emphasis, gauge types, diagram motifs, headers within framework norms.

---

## 5. Responsive & scale

Apply framework responsive rules to all 13 machines and capture the required screenshots at 1280×720, 1920×1080, 2560×1440, 3440×1440, and 80/100/140% scale. Watch for tall diagrams/labels clipping at 140%; ensure port configurator/drawer remain usable in compact mode.

---

## 6. Acceptance checklist (group A)

- [ ] All 13 machine ids have a completed, rendered, visually distinct screen; no generic layout reused with only title/icon swapped.
- [ ] Each screen uses shared framework chrome (inventory pane, header controls, drawer, inventory, states) while expressing its real power/grid function.
- [ ] Exact real binds/controls per machine JSON/machines.json handled; legacy mismatches (inherited ore slots/dropdowns/flow labels, screenId reuse, missing template) identified and resolved or marked proposed in NOTES.
- [ ] Pending TODO(bible) machines designed honestly without fabricated live mechanics.
- [ ] Power visual language: watts/grid ratio/charge/heat/status icon+label pairing; BROWNOUT/heat warning states clear and non-color-only.
- [ ] All required per-machine screenshots + group comparison gallery produced and inspected; 1280→3440 + 80/100/140% no clipping.
- [ ] Focus/hover/pressed/disabled/keyboard/gamepad/tooltips documented; editable title and port cycling interactive in prototypes.
- [ ] Per-machine NOTES + matrix complete: binds used, controls included, proposed binds/actions, legacy mismatches, sample-data disclosures, RmlUi mapping notes, assets.
- [ ] At least two critique/fix passes after visual inspection (composition, gauge legibility, differentiation, hierarchy).
