# W8 — A4-MACH (MACHINE RIGS): the 15 missing mach_* boxmodels

Agent: **A4-MACH** · Round: **STRATA VERIFY & COMPLETE / R28 W8**
Status: **DONE — 15/15 rigs authored, registered, pinned. Battery 2444 → 2449 passed, 0 failed.**

---

## 1. What was wrong

At boot the loader printed `[designbridge] MISSING MODEL 'mach_*'` for 13 of the
15 canon machine keys and fell back to `placeholderV1` (DesignBridge.java:539,
the 4-cube animated placeholder). The other two keys
(`mach_hv_relay_transformer`, `mach_floodlight_pylon`) were covered by
`MODEL_ALIASES` → rendered the shipped bespoke exports (`untitled_model_f942`,
`floodlight_pylon`). No `mach_*.json` existed under `src/main/resources/boxmodels/`
(270 models, none machine). The only machine-rig battery check
(HeadlessTest p1:14463-14481) passed via the placeholder + alias pair.

Measured baseline (evidence/r28_verify/w8_machine_battery_before.log):
`ROUND 9 contract: 281 models loaded, 0 rejected; units declared 16 / undeclared 265`,
13 distinct `MISSING MODEL 'mach_*'` boot lines (468 across the battery's many
`loadAll()` calls), 75 strata.materials.v1 manifests, **2444 passed / 0 failed**.

## 2. Key contract + how the assets load

* Files are named **exactly** the 15 boot-list keys + `.json`
  (DesignBridge.java:502-516, HeadlessTest:14471).
* Schema = `designbridge.boxmodel.v1` (template: `arc_calibration_lathe.json`):
  `bones[] {name,parent,pivot,cubes[{origin,size,color}]}`, 16 vox = 1 m,
  block-anchored (+0.5 x/z parse shift, so origin −16..16 spans a 2 m footprint
  centred on the block). All 15 declare `"units":"vox","voxPerMetre":16`
  (units-declared count 16 → 31).
* **Registration** (2 loader's-own extension points — additive, no logic changes;
  flagged as boundary judgment calls in §7):
  1. `boxmodels/_manifest.txt` += the 15 keys. The boot list loads the 13
     non-aliased keys from the classpath, but its guard
     `!MODEL_ALIASES.containsKey(key)` *skips* the two aliased keys entirely —
     the manifest loop (DesignBridge.java:557+) is the only path that loads their
     OWN rigs, and `modelAny`'s exact lookup then beats the alias.
  2. `DesignBridge.MANIFEST_STEMS` += the 15 sidecar stems. Sidecars are only
     discovered from a CWD `boxmodels/materials/` dir (absent) or this list —
     without it a classpath sidecar silently never binds (the WO2 law the
     vanguard entry closed). Manifests loaded: 75 → 90.
* **Animation decision: YES — one embedded looping idle clip per machine.**
  The machine lane plays model-embedded clips: canon machines (ids 193-208)
  have **no** hardcoded case in Renderer's machine switch, so the v5.6.1
  data-driven fallback applies (Renderer.java:4051-4062): `if (pose == null &&
  isMachine) firstLoopingClip(key)` — powered speed `0.4 + 0.9×power`, idle 0.12.
  Clip grammar found in shipped rigs (`floodlight_tower.sweep_scan`,
  `waterwheel_generator.spin_generate`, `capacitor_bank.charge_pulse`):
  `animations: {name: {loop, keys: [{t, bone, rot[3] (deg) | pos[3] (voxels)}]}}`.
  Constraint discovered: the machine lane calls `evaluatePose`/`evalClip` only —
  `color`/`scale`/`visible` keys ride `evalVisual` (AnimRuntime.java:257), which
  the machine lane **never calls**. So every clip is authored **rot/pos only**
  (core-glow pulsing is done as a pos bob on the glow bone, not a color key).
  Each rig ships exactly ONE looping clip, ≤ 8 keys/bone (max authored: 6).

## 3. Per-machine rigs (all: 2-5 bones, 6-16 cubes, ≥ 4 cuboids, one looping idle clip, `power_in` socket + thematic extras)

| model | cubes/bones | silhouette | sidecar stems (hex→stem) | idle clip (loop) |
|---|---|---|---|---|
| mach_rotary_drill | 15 / 3 | skid base + rear motor, vertical column w/ brass head, hanging **bit cage** (4 posts + shroud + aged tip) over the saddle | 22252a→shadow_steel, 3a3f45→foundry_riveted_steel, 5a5f66→cast_iron_plate, ffb830→warm_lantern_glass, c79a4b/8a6a30→brushed_brass, 2a2d33→wet_soot_recess | `idle_boring`: bit_cage rot y 0→360°/2 s + 2-vox feed bob (6 keys) |
| mach_fluid_pump_refinery | 15 / 4 | drip-tray base, twin riveted **tanks** w/ brass bands + cross pipe, side **pump head**, front **pressure-glass gauge** w/ amber needle | +a8c4cc→pressure_glass | `pump_stroke`: pump_head pos y bob 2.5 vox + dwell (4 keys, 1.6 s) |
| mach_jaw_crusher | 13 / 4 | cheek-plate base, 3-step **hopper** funnel + throat, hinged **jaw plates** w/ aged-brass teeth facing each other | 22252a/3a3f45/5a5f66/8a6a30/2a2d33 | `crush_idle`: jaw_l rot y +7°, jaw_r −7°, close, dwell (4 keys each, 1.6 s); sockets power_in/feed_in/extract_out |
| mach_blast_furnace | 14 / 4 | pad + toe ring, tapering **shaft** w/ two brass bands, **5 glow slots** (front/side vents), chimney w/ damper cap | ff6a1a→**smolder_slag_vent**, e8a020→warm_lantern_glass | `furnace_breath`: glow pos y pulse + stack 1° shiver (3 keys each, 3 s); socket vfx_sparks |
| mach_assembler | 13 / 4 | grate-topped base, 2-post **gantry frame** w/ brass rail, hanging **picker arm** (carriage/column/tool head/grippers), mirrored **build plate** on pedestal | 454a52→industrial_floor_grate, eae6df→mirror_reflector | `assemble_sweep`: arm pos x 0→10→0 vox rail traverse (3 keys, 4 s) |
| mach_robotics_bay | 14 / 5 | wide pad w/ amber safety stripe, tall **gantry** + light bar, two **tool arms** (brass shoulder/steel forearm/tool), ceramic **cradle** deck | eae6df→spire_ceramic_tile | `service_idle`: arm_l rot z ±12° vs arm_r anti-phase + dwell (4 keys each, 3.2 s) |
| mach_waterwheel_gen | 13 / 3 | concrete footing + penstock, **paddle wheel** (hub, 4 timber paddles, 2 steel rim arcs, brass axle), overhead **sluice trough** w/ water + gate | 8c8982→cast_concrete_brut, 6b5436→cut_timber, 2a6f8a→**spillway_water_surface** | `wheel_turn`: wheel rot z 0→−360°/2.4 s (matches legacy case-137 sign); socket fluid_intake |
| mach_steam_geothermal | 14 / 4 | concrete pad w/ bore collar, flanged **vent stack** w/ glow slit + cap, side **turbine housing** w/ brass pipe, 4-blade **rotor** on top | ff6a1a→smolder_slag_vent | `geyser_idle`: vent_stack pos y 1.5-vox puff + rotor rot y spin (4+3 keys, 2 s) |
| mach_optical_relay_solar | 10 / 3 | slim pad + hinge, telescoping **mast** w/ brass collar, stacked **mirror dish** plates + focus arm w/ cyan crystal | eae6df→**mirror_reflector**, 32e6ff→arc_conduit_core | `sun_track`: dish rot x +8°→−10°→+8° heliostat tilt (3 keys, 6 s) |
| mach_aether_reactor | 15 / 4 | pad + inner ring, floating square **containment torus** (4 arcs + 2 pods + brass inlays), cyan **core column** w/ white-hot inner + amber tip, 2 brass **emitter prongs** | 32e6ff→arc_conduit_core, eae6df→spire_ceramic_tile | `aether_spin`: core rot y 360°/2.5 s + torus 1-vox levitation bob (3 keys each) |
| mach_battery_bank | 16 / 5 | pad, open **rack** (2 frames + 3 shelves), 4 brass **cells**, 3 front **charge-glow bars**, copper **busbar** w/ terminals | ffb830→**voltage_strip_panel**, b54a26→conduit_trim | `charge_pulse_idle`: charge_glow pos z 0.5-vox pulse + dwell (4 keys, 2.4 s); sockets power_in/power_out |
| mach_hv_relay_transformer | 14 / 4 | pad + skirt, finned **tank** w/ front **coil face**, twin **HV coil stacks** w/ caps, ceramic **bushings**, amber terminals | 8a6a30→**transformer_coil_face**, eae6df→spire_ceramic_tile | `hv_hum`: coil_l vs coil_r anti-phase 0.6-vox pos hum (4 keys each, 1.6 s); sockets power_in/power_out |
| mach_floodlight_pylon | 12 / 3 | pad + collar, 3-segment tapering **mast** + yoke, caged **lamp head**: mirror reflector, **lit warm-lantern face**, cage bars, amber beacon | eae6df→mirror_reflector, ffb830→warm_lantern_glass | `grid_sweep`: head rot y −25°↔+25° over 6 s (the floodlight_tower sweep_scan lineage); socket light_origin |
| mach_protocol_stash | 12 / 5 | plinth + riveted **cabinet** w/ top band, hazard trim, hinged **door** (handle boss, cyan keypad), separate **vault dial** bone, 3 status LEDs | 32e6ff→arc_conduit_core, 4e7d70→oxidized_copper_plate (green), d94814→cinder_glass (red) | `vault_dial`: dial rot z 0→360° in 90° steps + dwell (6 keys, 3 s) |
| mach_research_terminal | 14 / 4 | plinth + console body w/ brass-trim desk, raised **screen** (soot bezel, cyan display, amber header bar), side **antenna rod** w/ brass reel + cyan nub | 0a1418/2a2d33→wet_soot_recess, 32e6ff→arc_conduit_core | `scan_idle`: screen rot x ±2° flicker + antenna rot y 360° (3 keys each, 4 s) |

Palette = the lathe's machine-industrial family (#22252a dark frame, #2a2d33
soot trim, #3a3f45 riveted steel, #5a5f66 iron, #c79a4b/#8a6a30 brass/aged
brass, #e8a020/#ffb830 amber/lit amber, #32e6ff cyan glass) plus sparing status
colours (#4e7d70 green, #d94814 red, #b54a26 copper). **Every stem referenced
is verified real**: 40 materials.txt stems + block-png paints (e.g.
smolder_slag_vent, transformer_coil_face, voltage_strip_panel,
industrial_floor_grate, spillway_water_surface, conduit_trim — all in
blocks.json "png" paints; foundry_riveted_steel via the grid_lamp precedent).

## 4. Battery before / after

| | before | after |
|---|---|---|
| HeadlessTest | **2444 passed / 0 failed** | **2449 passed / 0 failed** (+5 W8 pins) |
| ROUND 9 contract | 281 models, 0 rejected, units 16/265 | **283 models, 0 rejected, units 31/252, sockets 180/0** |
| `MISSING MODEL 'mach_*'` boot lines | 13 distinct (468 prints) | **0** |
| placeholder rigs in corpus | 12 | **0** |
| materials manifests loaded | 75 | **90** (+15 mach sidecars) |
| p1 pylon bind (HeadlessTest:14477) | floodlight 24 / stepdown 47 cuboids (via aliases) | floodlight **12** / stepdown **14** cuboids (OWN real rigs) |
| codex draw descriptors (HeadlessTest:15720) | jaw crusher **CUBE #195** (no model on disk) | jaw crusher **WEAPON/MODEL #195** (real boxmodel → ItemIcons projection) |

Full logs: `evidence/r28_verify/w8_machine_battery_before.log`,
`w8_machine_battery_after.log`. Compile: `scripts/r23/compile_only.sh` —
270 files, 0 errors, 0 warnings. Two consecutive post-change runs identical
(deterministic). No battery pin EXPECTED mach placeholders (searched
`placeholder|PLACEHOLDER` across HeadlessTest — only the unrelated
husk-king quest-text pin); the one placeholder-era expectation that existed is
the codex draw-descriptor pin — see §7.

## 5. W8 pins added (R28Checks.java, `r28 w8 (a..e)`)

1. `r28 w8 (a): all 15 mach_* rigs parse through the REAL DesignBridge loader with zero rejections`
   — fresh `DesignBridge.loadAll()`; all 15 keys present via `model()`; each
   file re-parsed via `parseJson` (the loader's own parser); private
   `r9Rejected` read by reflection (W4FX pattern) == 0.
   `[loaded=15/15 reparseBad=0 r9Rejected=0]`
2. `r28 w8 (b): every mach_* rig carries >= 4 cuboids and the two aliased keys bind their OWN rigs (exact beats MODEL_ALIASES)`
   — min cuboids 10; `modelAny == model` for hv/floodlight.
   `[minCuboids=10 exactBeatsAlias=true]`
3. `r28 w8 (c): no mach_* key takes the placeholder path — ZERO placeholder rigs in the loaded corpus (the boot MISSING MODEL fallback is gone)`
   — placeholderV1 marks rigs `name.contains("PLACEHOLDER")`; corpus-wide count 0.
   `[placeholderRigs=0]`
4. `r28 w8 (d): every mach_* sidecar slot resolves a real atlas texture layer and the draw lane applied it`
   — W3S-style drives: every manifest stem `Atlas.textureLayerAny >= 0`; every
   authored-hex precedence row WON via the sidecar channel with matching
   resolvedTexture; every cuboid carries top/side/bottom layers.
   `[stems=108 layers=108 slots=204 sidecarWins=204 cuboidsBound=204/204]`
5. `r28 w8 (e): each rig ships ONE looping rot/pos idle clip (<=8 keys/bone, no visual-grammar keys) that firstLoopingClip hands the machine lane a MOVING pose`
   — exactly 1 looping clip each; per-bone key count ≤ 8 (max 6); zero
   color/scale/visible elements (they would silently never play on the machine
   lane); `evaluatePose` at t=0 vs t=duration/4 must differ on ≥ 1 bone
   component (all 15 move). `[bad=0 maxKeysPerBone=6 allMove=true]`

Pre-existing machine checks re-verified green with the REAL rigs:
`boxmodels: all manifest models parse` (283 ≥ 248), `boxmodels: every cuboid
resolved to atlas layers` (corpus-wide, incl. all 204 mach cuboids),
`v5.9 machine-ui: ALL 29 live machines have JSON screens`,
`p1 machine: pylon rigs bind`, `p1 machine: all 16 canon machine UI screens load`.

## 6. Change surface (all additive; nothing committed, per orders)

* **NEW** `src/main/resources/boxmodels/mach_*.json` — 15 models (owned).
* **NEW** `src/main/resources/boxmodels/materials/mach_*.json` — 15 sidecars (owned).
* `src/main/resources/boxmodels/_manifest.txt` — +15 keys (loader's generated
  index; the designed classpath registration for new boxmodels).
* `src/main/java/bf/gfx/DesignBridge.java` — +15 MANIFEST_STEMS entries + W8
  comment (sidecar registration list; zero logic change).
* `src/main/java/bf/debug/R28Checks.java` — +W8 pin block (owned).
* `src/main/java/bf/debug/HeadlessTest.java` — one stale placeholder-era
  expectation updated (codex draw descriptor for mach_jaw_crusher: CUBE →
  WEAPON/MODEL #195), documented in-file with a W8 comment.

## 7. Boundary judgment calls + notes for the campaign owner

1. `_manifest.txt` and `MANIFEST_STEMS` are existing files outside the strict
   ownership list, but both are the loader's own registration *indexes* (the
   code comments describe the manifest as "generated from the resources dir",
   and the WO2 comment documents the no-stem silent-sidecar law). Without them
   2/15 models and 15/15 sidecars would be dead-on-disk assets. Both edits are
   additive lists, trivially revertable.
2. HeadlessTest:15720 expected `mach_jaw_crusher` as CUBE — that was only true
   because no model existed; `GuideData.iconDraw`'s documented rule ("canon
   machines with a boxmodel are WEAPON descriptors") now applies, same as the
   lathe. Per the task's instruction ("if a pin expects placeholders for these
   machines — report it and keep the pins green"), the expectation was updated
   to the real-rig semantics rather than leaving a red battery.
3. **BLOCKED/known gaps (out of W8 scope):** none for W8. Machine gameplay
   (recipes/power for the TODO(bible) machines) is untouched by design; the
   `mach_assembler`/`mach_robotics_bay` etc. rigs render + animate but their
   processing contracts remain the bible pass's work. The two legacy bespoke
   exports (`untitled_model_f942`, `floodlight_pylon`) remain shipped and now
   serve only as MODEL_ALIASES fallbacks.

**Bottom line:** 15 rigs authored y/n — **y (15/15)** · animation — **y, one
looping rot/pos idle clip each (machine lane plays it via firstLoopingClip)**
· battery — **2449 passed / 0 failed** · pins — **5 (r28 w8 a–e), all green**
· blocked — **none**.
