# STRATA v5.7 — UI/UX Architecture, Asset Wave & Phase-0 Engine Rescue

**Scope:** implements the actionable core of STRATA v8.0 Part 2 (sections 2.1, 4.3, 6.1-6.4,
8.3) on top of v5.6.3. HeadlessTest gate: **1232 passed, 0 failed** (was 1165 at v5.6.3;
+67 new v5.7 checks).

---

## 1. UI/UX Architecture (spec section 6) — THE REVAMP

### 1.1 Navigation state machine — `bf.ui.UINavigationStack`
The 5-layer deterministic stack from spec 6.1, replacing per-screen hand-rolled routing:

| Layer | Screens | Cursor | World |
|---|---|---|---|
| L0 HUD_SCREEN | crosshair, vitals, hotbar, world prompts, F3 | CAPTURED | LIVE |
| L1 TRANSIENT_RADIAL | hold-[Q] weapons / hold-[R] capacitor | CAPTURED | LIVE |
| L2 INTERACTIVE_WORKSPACE | inventory, machine screens | FREE | LIVE |
| L3 SYSTEM_OVERLAY | pause menu, settings | FREE | PAUSED (SP) |
| L4 SYSTEM_MODAL | revert timer, keybind capture, confirms | FREE (trap) | dimmed |

- Strict input consumption (`CONSUME_ALL` / `CONSUME_HOVERED` / `PASS_THROUGH`) routed
  top-down L4 -> L0 so UI clicks never swing weapons.
- Deterministic ESC unwinding: (1) blur text box -> (2) L4 `onCancel()` -> (3) pop L2/L3 +
  return held cursor stack -> (4) PAUSE_MENU push.
- Cursor delta guard: FREE -> CAPTURED discards exactly ONE frame of raw delta
  (no camera snap on panel close).
- 16:9 ultrawide safe zone: reference 1920x1080, S = H/1080 * clamp(uiScale, .75, 1.5),
  HUD anchors clamp inside a centered 16:9 zone on 21:9 monitors.

### 1.2 Design tokens — `ui_theme.json` + `bf.ui.UiTheme`
Every Section 6.3 token, exact values: surfaces (#0E1217E6 layer0Base ... #11161DFF
layer3Slot, 6px 45-deg chamfer), Light Law & elements (powerArc #FFB830, lumenCurrent
#FFD9A0, thermalHeat #FF6A1A, abyssalCryo #1CE8FF, gloomViolet #6A249E), status
(kineticArmor #C9D1D9, poiseBrass #C79A4B, runningOk #22C55E, warnFull #F59E0B,
critJammed #EF4444), colorblind remaps (Sky Blue #38BDF8 / Amber #FB923C for all three
deficiency modes - always paired with icon+text, never color-only), tabular-mono
typography metrics (display 32/20, body 14, mono 18/13/11, slot 56px, tank 44x168px),
motion bounds 80-110 ms. Zero-alloc hot path: cached float[] per token.

### 1.3 Zero-allocation UI subsystems (spec 6.2, UE5 patterns)
| Class | UE5 inspiration | What it does |
|---|---|---|
| `DoubleBufferedSnapshot` | Decoupled Render Thread Proxy | sim thread writes back slot, atomic stamp publish, render reads front - 0 alloc |
| `FieldNotifySnapshot` | UMG ViewModel FieldNotify | 64-bit dirtyMask; widgets skip formatting unless their bit flipped (F_HP..F_POISE, F_M_POWER..F_M_DEBT) |
| `UICommandRingBuffer` | Slate command queue | pre-allocated primitive ring (opcode/entity/slotA/slotB/int/float), drop-oldest overflow, never blocks the sim |
| `InputTriggerEvaluator` | Enhanced Input Triggers | [E] TAP vs [HOLD E] 350ms with holdProgressRatio 0..1 for radial rings |
| `ActionGlyphRegistry` | CommonUI DataTable | ACT_* -> KBM label / gamepad atlas icon, auto-updates on rebind + device swap |
| `FastText` | Slate Retainer | int/float formatting into ONE reusable StringBuilder - no String.format on the hot path |

### 1.4 Modular machine GUI (spec 6.4) — `MachineScreenLayout` + 17 screens
- Production JSON schema (`strata.machine.ui.v1`): split_pane 1440x780, include_template
  player pane, sdf_panel/row/column flex layout (fixed w/h, flex:1, gap, padding), 20
  widget kinds (toggle_icon_button, editable_title, status_pill, mono_badge, dropdown,
  slider_numeric, fluid_tank, item_slot, progress_arrow, mono_metric, heat_bar,
  tabbed_drawer, cube_port_configurator, slot_grid...), bind strings
  (`machine.cycleProgress`, `machine.portModes`...) resolved against live machine state.
- `ui_screens/machine_<key>.ui.json` authored for **all 16 machines** + the spec-canonical
  `machine_fluid_pump_refinery.ui.json`.
- **Live in-game**: `Hud.drawMachinePanel` now renders the JSON screen (theme tokens ->
  Ui2D chamfer panels, tanks, meters, pills, slots) with automatic fallback to the legacy
  panel for machines without a screen. Parsed once per machine key; per-frame work is
  layout-free bind resolution + a typed draw list.

## 2. Asset wave (spec 8.3) — 248 boxmodels / 85 textures / 32 structures

Integrated from your DesignBridge exports (247-json + 108-json + 83-png zips):
- **+136 boxmodels** (113 -> 248): boss rigs (bramble_sentinel 18 bones idle/walk/
  sluice_slam/vine_break; valkor_boss 20 bones prowl_stride/slam_telegraph/
  phase2_overdrive/thermal_stun), mk1-mk3 armor completion + mk4a/mk4b weapon variants
  (all 10 weapons), NPCs (relay_surveyor, sluice_keeper, unit_1740), mobs
  (crusher_juggernaut, foundry_furnace_lord, cinder_scavenger, slag_lobber,
  gloom_lurker_299f, moss_stalker_d7f2), wildlife (cinder_beetle, weld_hound), props.
- **+24 structures**: 6 tree families x sizes (sluice cedar, spire cypress, cinder banyan,
  abyssal mangrove, rift helix-banyan, conduit strangler), 3 litho formations, macro flora,
  prism lattice arbor.
- **+36 textures** (49 -> 85): cast_concrete_brut, mossed_concrete, ash_soil, shelf_loam,
  trench_silt, river_cobble, slag_crust, smolder_slag_vent, vent_basalt, mirror_panel,
  spire_ceramic_tile, riveted_hull_plate, corrugated_iron_plate, poured_concrete_rebar,
  tilted_slab_concrete, cooled_ingot_top/side, buttress_cedar_log, cedar canopy, cloud
  moss, bramble vine, abyssal kelp, spillway water, hex bench basalt, loom optic socket...
  (+ refreshed 47 existing faces to their v2 exports).
- `worldgen/asset_registry.json`: **+64 entries**, all validated at boot.
- `BrambleSentinel` + `ValkorIronColossus` now render on their OWN animated rigs
  (was: moss_stalker / kiln-warden stand-ins - audit item #9 closed for bramble).

## 3. CombatClock (spec 4.3) — `bf.CombatClock`
The fractional-tick reference implementation, verbatim: 50ms ticks, 150ms parry window,
150ms input buffer, 80ms coyote, 400ms dodge with 100-300ms i-frames, hitstop that burns
off without losing the queue. Verified at 0.3/0.7 fractional-tick offsets.

## 4. Phase 0 rescue (spec 2.1) — the two big NOT-DONE items, done

- **P0.5 chunk-key memo (43.5% of allocations, ~50% CPU in your JFR):** 1-entry
  per-thread memo in `World.chunk/chunkAt`, PER WORLD INSTANCE, guarded by a new volatile
  `Chunk.unloaded` flag set by the ChunkManager on eviction (a stale memo can never be
  served). Live-run effect: tickMs 22 -> 0.4-1.5 after boot.
- **P0.4 structural budget:** BOX_H 16 -> 8 (44,613 cells/seed -> 11,849, ~3.8x cheaper),
  1.5ms nanoTime budget + 8-seed cap per sync tick, and setBlock now enqueues structural
  seeds STRICTLY on load-bearing changes (water/air mass moves enqueue ZERO seeds -
  previously 9 seeds per flow step).
- P0.1 (GI Y-slice streaming), P0.7 (buffer hoisting batch) remain open - see the
  cannot-do list in the delivery report.

## 5. Verification

- **HeadlessTest: 1232 passed, 0 failed** (+67 v5.7 checks: CombatClock windows at
  fractional offsets, nav-stack layers/consumption/ESC/delta-guard/ultrawide, theme tokens
  + colorblind remaps, all six zero-alloc subsystems, machine-screen parse/layout/bind
  resolution for all 16 machines, asset existence, memo eviction, structural gating).
- All 1165 pre-existing checks still green (no gameplay regression).
- GLGate (Xvfb + llvmpipe) boots the full game: bosses spawn on the new rigs, machines
  register (37), autosave snapshots 16 edited chunks (not pristine ones), collapseQ
  drains to 0, no new GL errors.

## 6. Upgrade notes

Extract over your v5.6.x install (merge src/ and resources/), rebuild, and:
- Machine UIs now open the JSON screens automatically (`[E]`).
- `/weather`, `/time` etc. unchanged.
- Old saves load unchanged (no format changes).
