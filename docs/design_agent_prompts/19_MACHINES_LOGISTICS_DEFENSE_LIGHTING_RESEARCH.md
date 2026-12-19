# 19 — MACHINE UIs: GROUP C — LOGISTICS / DEFENSE / LIGHTING / RESEARCH / TECH (9 machines)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `16_MACHINE_UI_FRAMEWORK.md` (shared workspace, widgets/binds, inventory pane, drawer, port configurator, states, responsive rules). Use the framework components/tokens; each machine gets a purpose-built process canvas, identity and layout.
> **Output folder:** `design/rmlui/15_machines/<machine_id>/` for each id, plus group gallery and per-machine/group NOTES.

---

## 1. Scope

Design the **9 logistics / defense / lighting / research / tech** machines:

1. `camp_sentry_turret`
2. `conveyor_belt`
3. `floodlight_tower`
4. `mach_assembler`
5. `mach_floodlight_pylon`
6. `mach_protocol_stash`
7. `mach_research_terminal`
8. `mach_robotics_bay`
9. `oscilloscope_field_console`

These machines are the base's **eyes, walls, hands and memory**: automation, defense, illumination, fabrication and knowledge. Their UIs should feel like specialized field instruments — radar/targeting console, light control, oscilloscope readouts, schematic queues, secure vault — each unmistakably distinct within the shared brass/glass/telemetry system.

---

## 2. Real behavior, data & bindings (authoritative)

Inspect per machine:
- `src/main/resources/ui_screens/machine_<id>.ui.json` and `machine_mach_*.ui.json` (watch for reused legacy `screenId` and inherited generic controls).
- `src/main/resources/machines.json` hints/power/recipes/pending `TODO(bible)` notes.
- `MachineScreenLayout.java` for widgets/binds (`machine.*`); `Screens.java` for routing; `relay_logs.json` for relay console lore/logs reference; item icons/boxmodels/textures for visuals.

**Shared machine binds/controls (use applicable subset per machine; framework defines visuals):**
- Header: `machine.powerOn` toggle, `machine.customName` editable title (max 28), `machine.statusCode` (`NO POWER / IDLE / RUNNING / BROWNOUT`), `machine.nightDebtDeltaKw` badge, close; recipe dropdown `machine.activeRecipeId` where present in JSON; metrics `machine.watts`, `machine.flowRateLs`, `machine.pressureBar`, `machine.tempRatio`, `machine.gridRatio`, `machine.cycleProgress`, `machine.overclockPct` (only where present); slots/tanks/heat where present; drawer I/O PORTS (`machine.portModes`) + HARDWARE (3) (`machine_hw_module`, startSlotIndex 10); inventory pane.

### Per-machine briefs

1. **`camp_sentry_turret`** — *Armed camp defense: auto-fires at hostiles while the camp transformer feeds it.* 120 W stat. Legacy binds: DRAW watts (listed twice), THERMAL (`tempRatio` "x"), status/power/heat/generic slots (input filter `ore` — nonsensical for turret; treat as legacy placeholder/hide unless real ammo feed exists), drawer, tanks generic.
   - **Visual:** camp defense targeting console — turret silhouette/radar sweep arc (decorative but driven by real state: RUNNING = active sweep, NO POWER = dark/offline), thermal readout, power draw, status/firing state from `statusCode`; use restrained amber/red/teal. If real target/ammo/range data is not exposed in machine binds, design the console around available real binds (`powerOn`, `statusCode`, `tempRatio`, `watts`, `cycleProgress`, ports, hardware, inventory) and mark proposed bindings (e.g. target, ammo, range, bearing) clearly in NOTES; do not display fabricated live numbers as if real (illustrative radar geometry/scan sweep okay if clearly state-driven/animated from status).
   - **Controls:** power toggle, title, status, debt badge, heat bar, voltage/watts metric, cycle/progress maybe as targeting pulse or omit if not meaningful, ports (POWER faces prominent), hardware, inventory. Remove nonsensical ore slot in design and document.

2. **`conveyor_belt`** — *Place in a line to move item entities. Feeds machines it runs into.* 150 W stat. Legacy binds: flow/pressure/temp/watts/cycleProgress, generic slots/tanks.
   - **Visual:** logistics lane console — top-down conveyor lane/route strip with moving chevron/items animation tied to `cycleProgress`/status (RUNNING moves, NO POWER stops), input→output flow diagram, throughput/speed readout using `flowRateLs` if that bind truly reflects belt throughput (otherwise label honestly as flow telemetry and propose dedicated throughput bind), watts draw, status. Show machine direction/route concept (belts connect to adjacent machines; describe in helper copy).
   - **Controls:** power toggle, title, status, debt badge, watts/flow telemetry, ports (ITEM_IN/ITEM_OUT/POWER modes highlighted in port configurator), hardware, inventory. Hide generic fluid tanks/ore slots unless real.

3. **`floodlight_tower`** — *GRID LAMP: wire to a live network — shines at full authored level while powered, goes dark on brownout.* 90 W stat. Legacy metrics DRAW watts, OUTPUT watts, GRID (`gridRatio` "x"), heat/progress.
   - **Visual:** perimeter floodlight control — lamp head/tower silhouette with a **light beam/lumen field cone** visualization; brightness/lit state derives from real status + gridRatio (powered/NO POWER/BROWNOUT dark vs lit), watts draw, grid ratio, temp; warm `lumenCurrent` amber-white glow on dark teal/steel. Avoid fake lumen numbers unless a real bind exists; use relative intensity/grid ratio honestly.
   - **Controls:** power toggle, title, status, debt badge, watts/grid metrics, heat bar, ports (POWER), hardware, inventory. Hide nonsense ore/fluid slots.

4. **`mach_assembler`** — *Canonical assembler bay. TODO(bible): assembly recipes not authored yet. Conductive grid member.* Legacy has dropdown activeRecipeId (template), flow/pressure/temp/watts/cycle binds, generic slots/tanks.
   - **Visual:** automated assembly bay console — gantry/robot arm assembly cell schematic with a queue/assembly-stage strip (stages driven by `cycleProgress`), recipe bay area with honest setup/standby state since recipes pending (dropdown may be disabled/empty `NO ASSEMBLY PROGRAM` or hidden; mark proposed recipe binding), power/flow/pressure/temp metrics where real, status. Show input/output material ports conceptually via port configurator; avoid fake item slot contents if recipes aren't authored (can show empty input/output slots as planned/disabled? Prefer honest state; document).
   - **Controls:** power toggle, title, status, debt badge, watts/flow/pressure/temp as available, ports, hardware, inventory; no fabricated recipes.

5. **`mach_floodlight_pylon`** — *CANONICAL GRID LAMP (floodlight_tower line): wire to a live network — shines at full authored level while powered, goes dark on brownout.* 90 W stat. Legacy (canonical file) uses floodlight_tower bindings (watts, gridRatio, temp, status).
   - **Visual:** canonical tall pylon floodlight — distinct from legacy `floodlight_tower`: multi-lamp mast / high-bay array, wider beam pattern fan, pylon structure motif; lit/beam driven by status/gridRatio; watts/grid/temp telemetry; same real bindings, but its own composition and identity (not a reskin).

6. **`mach_protocol_stash`** — *Canonical protocol stash. TODO(bible): interaction contract not authored yet. Conductive grid member.* Legacy file reuses `screenId: machine_field_tether_stake` (wrong base) with flow/pressure/temp/watts/cycle binds, generic slots/tanks.
   - **Visual:** secure protocol vault / archive locker — thick hatch/doors, lock/security seal motif, inventory-style stash grid or sealed compartment display, status/power, telemetry. Since interaction contract is not authored, build around real available binds (`powerOn`, `statusCode`, `customName`, `nightDebtDeltaKw`, `cycleProgress`, `tempRatio`, `watts`, ports, hardware, inventory) and design a clear **LOCKED / STANDBY / ACCESS** state driven by `statusCode`/`powerOn`; do not invent working stash transfer controls that have no actions. Mark proposed bindings/actions for stash contents/access in NOTES. Ensure it doesn't inherit the tether-stake screen.
   - **Controls:** power toggle, title, status, debt badge, available telemetry, ports/hardware/inventory, close. Visually compelling sealed vault while honest.

7. **`mach_research_terminal`** — *Canonical research terminal: consults the campaign ledger. TODO(bible): research tree hooks pending.* 20 W stat. Legacy reuses `screenId: machine_oscilloscope_field_console`, binds flow/pressure/temp/watts/cycle.
   - **Visual:** research terminal workstation — CRT/holo ledger screen, research node tree or ledger index schematic, status/power 20 W draw, telemetry; since hooks pending, base visible content on real state (`powerOn`, `statusCode`, `watts`, `cycleProgress`) and mark proposed bindings for research tree/ledger entries. Design an honest **TERMINAL STANDBY / LEDGER LINK** readout area clearly descriptive, not fake interactive nodes/buttons. Distinct from oscilloscope console (research/database terminal vs bench oscilloscope).

8. **`mach_robotics_bay`** — *Canonical robotics bay. TODO(bible): fabrication recipes not authored yet. Conductive grid member.* Legacy has dropdown activeRecipeId (template), flow/pressure/temp/watts/cycle, generic slots/tanks.
   - **Visual:** robotics fabrication bay console — articulated arm/robot cell, tool-changing carousel, fabrication queue stages driven by `cycleProgress`, recipe bay with honest unconfigured state (pending recipes; don't fabricate), power/thermal/pressure metrics (real binds where available), ports/hardware/inventory. Clearly distinct from assembler (robotics arms/tool carousel identity vs gantry assembly line).

9. **`oscilloscope_field_console`** — *Powered console: right-click plays archived RELAY LOGS (a dark console stays silent).* 20 W stat. Legacy binds flow/pressure/temp/watts/cycle, screenId `machine_oscilloscope_field_console`, generic slots/tanks.
   - **Visual:** field oscilloscope / relay console — retro-futurist scope screen with graticule grid, waveform trace (animated from real `cycleProgress`/status only as illustrative waveform or static derived signal; clearly decorative and honest in NOTES), LED indicators, power draw 20 W, status, thermal/telemetry, and a **RELAY LOG** readout region. `relay_logs.json` has 12 black-box logs played via powered consoles; check whether any real bind exposes log/heard state — if none exists in machine binds, present a descriptive `ARCHIVE LINK`/status panel plus proposed bindings/actions for log list/playback in NOTES rather than fake clickable logs. Console dark/silent when NO POWER / BROWNOUT.
   - **Controls:** power toggle, title, status, debt badge, available metrics (watts/temp/flow/pressure if real), ports/hardware/inventory, close; optional proposed relay log action/binding clearly marked.

---

## 3. Required deliverables per machine

For **each of the 9 machines**, folder `design/rmlui/15_machines/<machine_id>/` with rendered prototype (shared app parameterized acceptable if each machine clearly rendered) +:
```text
screenshots/
  1920x1080_running.png
  1920x1080_no_power_or_idle.png
  1920x1080_brownout_or_warning.png   (or active/standby variant if no warning state applies)
  1920x1080_<key_interaction>.png     (e.g. dropdown open where applicable, port hover/cycle, mode switch)
  1920x1080_io_ports_tab.png
  1920x1080_hardware_tab.png
  1280x720_running.png
  2560x1440_running.png
  3440x1440_running.png
  scale-080.png
  scale-140.png
```
Plus group **`logistics_defense_research_gallery.png` + `.html`** comparing all 9, and **machine matrix** in NOTES.

States to cover across each machine:
- RUNNING/active with representative real-state values (sample data disclosed), plus NO POWER (lamp/turret dark/offline etc.) and IDLE/BROWNOUT/warning where applicable.
- Power toggle, editable title, status pill variants, warnings with icon+label (never color-only).
- Ports drawer with varied modes; hardware drawer with module slot states; inventory pane populated + drag held stack feedback.
- Hover/focus-visible on primary controls; tooltips for icons/readouts/disabled states; reduced-motion note.

---

## 4. Interaction & truthfulness rules

- Use only real binds/actions or explicitly mark proposed controls/bindings in NOTES; never fake live mechanics for pending canonical machines (assembler, protocol stash, research terminal, robotics bay). Design honest standby/unconfigured states and attractive real-state visuals.
- Remove/repurpose clearly nonsensical inherited legacy controls (e.g. ore input slot on turret/floodlight, tether screen reused for protocol stash, generic fluid tanks on lamps) — document each change in NOTES/matrix and mark any needed new bindings.
- Real authored behavior (`camp_sentry_turret` defense, `conveyor_belt` item movement, lamps powered/brownout, `oscilloscope_field_console` relay logs) must be represented clearly and accurately.
- Interactions: power toggle, editable title (max 28), metrics/tanks/heat/slots where present, ports cycling, hardware slots, inventory drag/drop, tooltips hover+focus, keyboard/gamepad focus, close/Esc, input isolation per framework.
- Consistency: shared framework chrome + per-machine identity; no two machines looking like reskins of each other (especially legacy vs canonical pairs: floodlight_tower vs mach_floodlight_pylon; assembler vs robotics bay; oscilloscope vs research terminal).

---

## 5. Responsive & scale

Follow framework responsive rules for all 9; capture 1280×720 → 3440×1440 and 80/100/140% scale. Verify complex visualizations (radar arc, beam cone, oscilloscope graticule, vault, assembly queue) scale crisply and never clip controls; port configurator/drawer remain reachable.

---

## 6. Acceptance checklist (group C)

- [ ] All 9 machine ids designed, rendered, visually distinct and cohesive; legacy/canonical pairs clearly differentiated.
- [ ] Real behavior/binds/constants used; pending machines honest with proposed bindings/actions clearly marked; no invented fake mechanics presented as implemented.
- [ ] Nonsensical inherited legacy controls (ore slots on lamps/turret, wrong screenId bases, generic tanks) identified and resolved/marked in NOTES.
- [ ] All applicable shared binds/widgets handled (power, title, status, debt, watts/temp/flow/pressure/grid/cycle, recipe dropdown where real, ports, hardware, inventory, close).
- [ ] Required state screenshots per machine + group comparison gallery produced and visually inspected.
- [ ] Prototype interactions work: power toggle, title edit, ports cycling, hardware slots, inventory held-stack, tabs, hover/focus/tooltips.
- [ ] Keyboard/gamepad/focus/reduced-motion documented; 1280×720 → 3440×1440 + 80/100/140% verified, zero clipping.
- [ ] Per-machine NOTES + matrix complete (binds used, controls, proposed binds/actions, legacy mismatches, sample data, RmlUi mapping, assets).
- [ ] At least two critique/fix passes after visual inspection (identity, legibility, telemetry hierarchy, differentiation).
