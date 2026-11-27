# STRATA Phase 6 Handoff — Native `designbridge.boxmodel.v1` Loader, Keyframe Animator & Asset Integration

**Date:** 2026-11-27 · **Project:** STRATA (terraflux / `bf.*`) · **Phase 6 of the Vertical Slice arc**

---

## 1. What landed

### 1.1 Native v1 format parser (DesignBridge)
- `DesignBridge.parseV1()` detects `"format": "designbridge.boxmodel.v1"` and parses it **natively**; legacy `strata_boxmodel_v2`/`v3` files still parse through the untouched legacy path (regression-tested with inline fixtures).
- **Scale & coordinate frame:** 16 voxels = 1 block. `origin + size` → `from/to` per the spec (`origin/16`, `(origin+size)/16`), with the cell-center XZ alignment (`+0.5`) and `Y = 0` floor grounding for block-anchored models — 1×1 (relay pylon), 2×2 (turbine) and 2×3 (smelter/crusher) footprints sit flush on their placement cell, no sinking/floating.
- **Anchor split:** `valkor` is entity-anchored (local origin = feet anchor, model yaw around local `(0,0)`); machines + transition kit are cell-anchored (yaw around cell center `(0.5, 0.5)`).
- **Hierarchical bones:** `bones` parse as an ordered array; `pivot[0,0,0]` children (e.g. `chest_grate_and_fins`, `dorsal_heat_sinks`) inherit the parent chain transforms exactly like any other bone.
- **Empty-bone sockets:** bones with `cubes: []` (`vfx_exhaust_L/R`, `vfx_slam_origin`, `vfx_steam_vents`, `fluid_intake`, `power_in/out`, `feed`, `vfx_splash`, `vfx_arc`, `vfx_smoke`, `vfx_sparks`) register in the socket map with parent + pivot, queryable live via `DesignBridge.socketWorld(...)` = bone-chain pose transform → whole-model yaw → world position (+ render scale).
- **Hex → PBR material mapping** (case-insensitive, all 11 entries + nearest-RGB fallback that never fails or renders black/magenta):

| Hex | Material | Emissive channel |
|---|---|---|
| `#8C8982` | poured_concrete | – |
| `#3A3F45` | weathered_iron | – |
| `#6B5436` | cut_timber | – |
| `#4E7D70` | **oxidized_copper (new block 122)** | – |
| `#C79A4B` | **brushed_brass (new block 123)** | – |
| `#22252A` | **soot_basalt_steel (new block 124)** | – |
| `#1A1A1C` | wet_soot | – |
| `#E8A020` | hazard_enamel | – |
| `#EAE6DF` | **spire_ceramic (new block 125)** | – |
| `#FF6A1A` | thermal_smelter | **thermal** (rides `vEmis`) |
| `#FFB830` | relay_pylon | **voltage** (rides `vEmis`) |

### 1.2 Keyframe animator (`animations` block)
- `Clip` = keys grouped per bone, sorted by `t`, duration `max t`; `loop` wraps `t % duration`, non-loop clamps to `[0, duration]` and holds the last key.
- Interpolates `rot` (degrees, around each bone pivot) **and** `pos` (voxel units / 16 → block units) linearly.
- Poses carry `float[6] {rx,ry,rz,tx,ty,tz}` (legacy `float[3]` poses stay accepted); application order per the spec: static rot → bone chain (leaf→root: pivot rotation + translation) → whole-model yaw/world translation.
- Both clip-driven playback and procedural overrides are live (turbine `rotor_wheel` spin ∝ live water head pressure).

### 1.3 The 9 assets, wired
- **Valkor** (`valkor.json`, 20 bones, 4 clips): state machine maps to `prowl_stride` (movement-synchronized, 3× advance while charging) / `slam_telegraph` (non-loop hold) / `phase2_overdrive` (additive overlay in phase 2: open vent shutters + overdrive bob) / `thermal_stun` (folded legs + wide shutters). Crossfading via exponential blend (`k = 1−e^(−12dt)`) into a persistent `livePose` map — zero per-frame GC.
- `RENDER_SCALE = 0.5` fits the authored 4×5.5×9-block body into the 2.0×2.75×4.5 gameplay silhouette; the per-kind raycast box uses the same numbers.
- Slam shockwave: `u_shockwaveOriginTime` now arms from the transformed **`vfx_slam_origin` socket** (bone hierarchy + entity yaw + render scale) via `Renderer.triggerValkorShockwave()` — the ring breaks where the plow hits the ground. UBO layout untouched (80-byte std140, binding 0).
- `vEmis` drive unchanged and capped at 6.0: 0.45 dim (phase 1) → 1.1 telegraph flare → 2.6 overdrive (phase 2) → 0.3 quenched (thermal shock stun).
- **Machines** (live simulation drive in `Renderer.renderMachines`):
  - `hydro_turbine`: `rotor_wheel` spins ∝ `FluidSystem.getHeadPressure` (0 when dry); voltage emissive scales with wattage, **stutters on brownout**.
  - `relay_pylon`: voltage beacon emissive ∝ live grid load, flickers on brownout.
  - `thermal_smelter`: plays `smelt_cycle` (bellows + flue damper) while actively smelting, pulses thermal hearth emissive, **throttles playback speed under brownout**.
  - `ore_crusher`: plays `crush_cycle` (opposing jaws) scaled by live power ratio.
- **Ruin transition kit** (4 new renderType-3 blocks, ids 126–129): `rubble_skirt` / `sediment_fill` / `broken_edge_block` / `embedded_fragment` render as DesignBridge models in the `"skirt": true` pass of `RuinGenerator.rubbleSkirt` (dist 1 → broken masonry stubs, dist 2 → rubble/sediment mounds, dist 3–5 → sparse embedded fragments). `broken_edge_block` aligns its intact face to the neighboring ruin wall normal at render time; the others use deterministic position-hash 90° yaw. All four are non-occluders (`Blocks.occluder() == false`) — terrain/masonry faces behind them never cull → no void seams. Kit cells are collected per chunk at mesh upload (`Renderer.collectKitCells`) and batch into the SAME single draw call as the machines (pooled `FloatBuffer`, zero per-frame allocation).

### 1.4 New blocks (blocks.json 122–129, `Blocks.COUNT = 130`)
`oxidized_copper`, `brushed_brass`, `soot_basalt_steel`, `spire_ceramic` (PBR palette), `rubble_skirt`, `sediment_fill`, `broken_edge_block`, `embedded_fragment` (renderType 3, solid for physics/RT/light, drops cobblestone/dirt). Atlas paints them procedurally (existing paint kinds `weathered`/`metal`/`chaos`/`concrete`/`rubble`/`striated`).

### 1.5 Phase 6 quality fixes
- **Per-kind raycast boxes** (`MobManager.raycast`): replaces the single fixed `x±0.45 / y+1.95` box — Valkor's full body is now targetable (x/z ±1.0, height 2.75); every kind uses its own extents; shoulder shots above the old 1.95 line now connect.
- **Smooth-mode double render fixed:** `SurfaceNets.solid()` excludes renderType-3 cells from the smooth density mesh (machines/kit rendered ONLY as boxmodels — previously a full-cell blobby mound rendered under every model). Physics, light, the RT voxel tracer and smooth-mode picking are untouched.

---

## 2. Contract integrity (Phase 5 non-regression)
- 80-byte std140 `GameplayStateUBO` (binding 0): **untouched** — no field order or size change.
- `u_shockwaveOriginTime` / `u_visorLensMode`: preserved; the shockwave now sources from the socket, same UBO slot.
- Bounded-energy PBR: `vEmis` still capped at 6.0 / floored at 0.15 in `appendFace`; no uncapped emissives.
- `Blocks.occluder()` (`opaque && renderType != 3`): preserved and now load-bearing for the kit; regression-tested.
- Legacy `strata_boxmodel_v2`/`v3` parsing: intact (inline-fixture tests).
- SQLite v4 machine persistence: untouched (kit pieces are ordinary world blocks persisted through chunk saves).
- Zero per-frame JSON parsing (single `loadAll()` at boot); machines + kit batch into one draw call with pooled vertex buffers.

---

## 3. Verification results

### 3.1 HeadlessTest — **282 passed, 0 failed** (was 241; +41 net new checks)
New `phase6Checks` suite:
- All 9 v1 assets parse: non-empty geometry, finite/degenerate-free bounds, expected bone counts (valkor 20 / turbine 11 / pylon 9 / smelter 11 / crusher 9 / kit 1–2).
- Grounding/centering: turbine base centers on cell, Y=0 floor; valkor entity-anchored vs machines cell-anchored.
- Hex mapping: all 11 palette entries exact (case-insensitive) + nearest-RGB fallback (near-timber → cut_timber, near-orange → thermal emissive, garbage → smooth_stone).
- Sockets: empty-bone extraction; hierarchical world-transform evaluation with exact expected positions (unposed / posed / yaw+scale).
- Keyframes: mid-key lerp exactness, loop wrap `t % duration`, non-loop clamp-and-hold, rot+pos together, parent→child inheritance via mesh diff.
- Clip blending: all 20 Valkor bones live; stride rotations non-trivial; thermal_stun swings shutters + folds legs; 4 machine clips resolve; all 8 clip durations match the JSONs.
- Per-kind raycast: body hit / shoulder hit above old box / over-head miss / flank miss / husk unchanged.
- Kit: flags (renderType 3, solid, never occluder), block-key→model wiring, terrain face survival under a skirt piece, no chunk geometry inside kit cells.
- Legacy v2/v3 compat: parse + mesh + pose path.
- Adapted Phase 4/5 checks for the new assets: 9-model registry, `vfx_sparks` socket, v1 bone names, socket asymmetry (vfx_exhaust_L 5.5 vs R 4.75), skirt ring now counts kit blocks (35 cells incl. broken + embedded).

### 3.2 GL 4.5 boot gate (`scripts/GLBootTest.java`) — **BOOT GATE PASSED**
Real GL 4.5 Core context (llvmpipe/Mesa 25.0.7), Xvfb 640×360:
- **GL debug errors: 0** · **lum gate failures: 0**
- Noon luminance band: block mode mean **157.7** (nearwhite 8.66%), smooth mode mean **151.0** (nearwhite 4.35%) — calibrated band 70..165, well clear of the old ~197 whiteout.
- `boxmodels=9`, `valkor clips bound: 4`, `transition kit cells collected: 4`, visible machines 5.
- Grid staged in **BROWNOUT** (180W supply vs 240W demand) — the machine emissive stutter/flicker paths were exercised in the frames.
- Valkor socket world: `vfx_slam_origin = [15.02, 67.05, 9.50]` (posed, yawed, scaled).
- Shockwave via the socket path: **1746 thermal-orange pixels** (gate ≥ 20).
- Objective Valkor visibility gate (render-with vs render-without pixel diff): **10191 body pixels, 3243 orange-emissive pixels** (gate ≥ 3000).
- Both mesh modes (BLOCK 22292 tris / SMOOTH 20914 tris), visor lens modes 1+2, tonemapper A/B, SQLite v4 machine round-trip — all green.
- Proof shots: `boot_machines.png`, `boot_valkor.png`, `boot_shockwave.png` + the standard mode/visor/aces set (in `screenshots/` and `/tmp`).

### 3.3 File/bone/clip name discrepancies found in the exported JSONs
- Zip filenames carried export noise (`untitled_model_7d59_rubble_skirt.boxmodel.json`, `valkor_boss_v1.boxmodel.json`, `thermal_smelter_f09a_v1...`) — **normalized to the 9 canonical names** (`rubble_skirt.json` … `valkor.json`); model registry keys are the file stems.
- Two `thermal_smelter` exports shipped (plain + `f09a` revision, identical bones/clips, flue-cap geometry differs slightly) — took the plain export.
- Valkor v1 renames vs the old v3 stub: `torso→thorax_root`, `head→head_plow`, `shutter_l/r→vent_shutter_l/r`, `stack_l/r→smokestacks_and_pipes`, + new `shin_*` chains; sockets `core/vfx_exhaust_l/vfx_steam → vfx_exhaust_L/R + vfx_slam_origin + vfx_steam_vents`; X axis mirrored vs the old stub. All call sites rewritten.
- Machine bone renames: turbine `rotor→rotor_wheel` (+ `rotor_blades_diag/extra` children), crusher `jaw_l/r→jaw_front/jaw_rear`, smelter + `bellows_l/r`, `flue_damper`, pylon + `beacon_crown`.
- Valkor authored 4×5.5×9 blocks → rendered at `RENDER_SCALE 0.5` (≈2.0×2.75×4.5) to preserve the Phase 5 gameplay silhouette; raycast box matched to it.

---

## 4. Modified file inventory
| File | Change |
|---|---|
| `src/main/resources/boxmodels/*.json` (9) | replaced v3 stubs with the normalized v1 exports |
| `src/main/resources/blocks.json` | +8 blocks (ids 122–129) |
| `src/main/java/bf/game/Blocks.java` | `COUNT=130`, +8 constants/keys |
| `src/main/java/bf/gfx/DesignBridge.java` | v1 parser, hex palette, clips, sockets, `float[6]` poses, `socketWorld` |
| `src/main/java/bf/gfx/Renderer.java` | machine clip playback + brownout drives, kit collection/render, pooled buffers, `triggerValkorShockwave`, `kitCellCount` |
| `src/main/java/bf/gfx/MobRenderer.java` | Valkor case → clip pose + `RENDER_SCALE` |
| `src/main/java/bf/entity/Valkor.java` | clip-driven pose system, blending, socket slam origin, `bindModel` |
| `src/main/java/bf/entity/MobManager.java` | per-kind raycast hitboxes |
| `src/main/java/bf/world/gen/RuinGenerator.java` | skirt pass stamps kit blocks |
| `src/main/java/bf/world/SurfaceNets.java` | renderType-3 exclusion from the smooth density mesh |
| `src/main/java/bf/Main.java` | `Valkor.bindModel` at boot, socket-driven shockwave |
| `src/main/java/bf/debug/HeadlessTest.java` | adapted asset checks + `phase6Checks` (+41) |
| `scripts/GLBootTest.java` | 9-model gate, kit cells, socket shockwave, objective Valkor pixel gate, close-up shots |

Untouched: shaders, UBO/`ShaderUniformManager`, `Mesher` block path, `ElectricalSystem`, `FluidSystem`, save format.

---

## 5. How to run
```
./gradlew run                          # game
java -cp build/classes:... bf.debug.HeadlessTest     # 282 checks
javac scripts/GLBootTest.java ... && xvfb-run java GLBootTest   # GL 4.5 gate
```

**Next-phase hooks already in place:** machine clip playback state is per-cell cached (`Renderer.machineAnims`) — extension point for conveyor/assembly-line clips; kit yaw resolves wall normals live, so player-rebuilt walls re-align broken edges on the next remesh.
