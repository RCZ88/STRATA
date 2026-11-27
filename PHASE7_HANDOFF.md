# STRATA Phase 7 Handoff — Updated Lighting / RTX Pipeline & Wave 2 Asset Integration

**Date:** 2026-11-27 · **Project:** STRATA (terraflux / `bf.*`) · **Phase 7 of the Vertical Slice arc**

---

## 1. What landed

### 1.1 The lighting overhaul (reviewed + adapted from the attached RTX specification)

The grainy, washed-out, unshadowed pipeline is replaced by a clean, physically-calibrated one. Every stage of the attached spec was reviewed against the actual codebase and adapted where it conflicted with hard-won engine contracts (the notable review corrections: the spec's single-normal Cook-Torrance block would have fed the noise-perturbed normal into `NdotL` — the diffuse keeps the stable face normal `Ng` that fixed the Phase-3 "speckled sunlit faces" bug; the spec's `chunk.frag` light-volume sampling was adapted to the actual `rt.comp` consumer; AgX was added as a third tonemapper instead of deleting the calibrated PBR Neutral/ACES A/B pair).

**Frame graph (per frame):**
1. CSM shadow pass — 3 texel-snapped cascades (2048²; 1024² software), terrain + machines + entity boxmodels + mob limbs + alpha-tested foliage all render into a `GL_TEXTURE_2D_ARRAY` depth atlas (hardware `GL_COMPARE_REF_TO_TEXTURE` PCF, `GL_DEPTH_CLAMP`, polygon offset).
2. Opaque depth + world-normal prepass — now ALWAYS runs (GTAO/TAA read it even with voxel-RT GI off); machines + posed entity boxmodels write depth/normals too, so GTAO grounds them.
3. GTAO compute (half res; quarter on llvmpipe) + separable depth-aware bilateral blur, N-weighted slice integration.
4. Scene pass — sky → terrain (`GL_EQUAL` redraw over prepass depth) → cutout → translucent → machines → ghosts → cube mobs (CSM+GTAO+dynamic lights) → posed entity accum → particles → water (CSM + dynamic lights) → first-person hand.
5. TAA resolve — Halton(2,3) jitter, 3×3 closest-depth reprojection, YCoCg variance clamp in Reinhard-compressed HDR space; history reset on resize/teleport; **the prepass + scene pass use the SAME jittered VP so the GL_EQUAL depth contract holds exactly**.
6. FSR1 EASU upscale (only when render scale < 100%).
7. Linear-HDR RCAS sharpening BEFORE the tone mapper (per-channel ±0.125-clamped correction, 0.12 at 100% scale / 0.30 upscaling) — replaces the old display-referred post-tonemap RCAS; the 8-bit `postFbo` is gone, post writes straight to the default framebuffer.
8. GPU eye adaptation — 64-bin log-luminance histogram (center-weighted metering) + trimmed-mean (bottom 45% / top 5% discarded) + asymmetric temporal response (bright 2.6 τ, dark 0.75 τ), clamped by authored per-keyframe exposure bands. `uDt` is the fixed 1/60 render cadence so adaptation is framerate-independent AND deterministic for the boot gates. Exposure telemetry mirrors to the CPU through an SSBO side channel (`expoSSBO`) — `glGetTexImage` on the compute-written exposure texture corrupts Mesa's staging heap (real llvmpipe bug, worked around).
9. Bloom over the TAA-stabilized HDR image (threshold 1.6, amount 0.10).
10. Final post: **AgX filmic tone mapper (default)** with the manual EV slider preserved; gloom grain gated to `gloomDensity > 0.05` (static, no per-frame shimmer); combat FX overlays on both the legacy (0/1) and AgX paths.

**New pipeline state (all CPU-side classes):** `TimeOfDayPresets` (authored 8-keyframe table: dawn → golden hour → noon → afternoon → dusk → blue hour → midnight → pre-dawn, each with sun/sky/ground/fog linear HDR values + exposure clamps; midnight raised in calibration so moonlit silhouettes never crush to black), `CascadeShadowSystem` (bounding-sphere + light-view texel-snapped ortho fits), `DynamicLights` (16-light registry, cone + window-falloff `(1-(d/r)²)²`, CPU `illuminationAt`/`inAnyCone`/`strongestLightAt` for gameplay).

**litTex integer-texture fix:** `GL_RG8UI`/`GL_RG_INTEGER` → **`GL_RG8` + `GL_LINEAR` + `GL_RG`** (integer textures can never be filtered — `GL_LINEAR` on them is an incomplete texture). `rt.comp` now samples the smooth light volume via `sampler3D` × `17.0` — no more blocky light steps for the RT tracer.

**PI-normalized PBR (`chunk.frag`):** Cook-Torrance GGX with `/π` diffuse, energy-clamped specular (firefly clamp at 8.0), Toksvig-style screen-space roughness AA (`normalVariance` floor), distance-faded micro-normal detail (4→18 blocks — the distant "grain" is gone), hemispheric sky/ground irradiance with `uGroundBounce`, sun back-bounce fill, environment specular for metals/wet stone, bounded rt.comp GI term (legacy voxel-GI still available via `/gi low|high`).

**Binding-1 `DynamicLightsUBO` (784 bytes std140):** 16 lights × {pos+radius, rgb+intensity, dir+coneCos} + count. Three authored emissive channels inject distinct colored light: `#FF6A1A` thermal, `#FFB830` voltage, `#32E6FF` optic. Consumed by `chunk.frag` (machines + boxmodel entities + terrain), `box.frag` (cube mobs) and `water.frag` (beam-lit water). **Binding 0 (`GameplayStateUBO`) is bit-for-bit untouched — same 80 bytes, same field order.**

**Runtime controls:** `/csm on|off`, `/taa on|off`, `/gtao on|off`, `/adapt on|off` (plus the existing `/rt`, `/gi`, `/denoise`, `/sharp`, `/scale`, `/tone agx|neutral|aces` — the tonemapper A/B is now an A/B/C). Software-GL degrade: 1024² shadows, 8 PCF taps, quarter-res GTAO, 1 slice / 2 steps.

### 1.2 Wave 2 assets (13 boxmodels + 4 recipe textures ingested)

Zip filenames carried export noise — normalized to canonical stems; every bone/socket/clip name below was verified against the shipped JSONs (never the task's stub names):

| Zip file | Canonical key | Class | Bones | Sockets | Clips |
|---|---|---|---|---|---|
| `floodlight_tower_v1` | `floodlight_tower` | machine 131 | 6 | `light_origin`, `light_target`, `power_in` | `sweep_scan` |
| `arc_brazier_v1` | `arc_brazier` | fixture 132 | 5 | `light_origin`, `vfx_flame_origin` | `ember_pulse` |
| `conveyor_belt_v1` | `conveyor_belt` | machine 133 | 6 | `item_anchor`, `power_in` | `belt_drive` |
| `capacitor_bank_v1` | `capacitor_bank` | machine 134 | 8 | `power_in`, `power_out`, `vfx_arc` | `charge_pulse` |
| `blast_furnace_v1` | `blast_furnace` | machine 135 | 7 | – | `smelt_pump` |
| `dynamo_core_v1` | `dynamo_core` | machine 136 | 8 | – | – |
| `waterwheel_gen_v1` | `waterwheel_gen` | source 137 | 12 | – | `spin_loop` |
| `lantern_v1` | `lantern` | fixture (model only) | 6 | – | – |
| `weld_hound_2-1` (name "gloom_stalker") | `gloom_stalker` | mob | 10 | – | `idle`, `lunge_slash`, `light_flinch` |
| `untitled_model_2ce3_3-1` (name "iron_colossus") | `iron_colossus` | boss mob | 10 | – | `idle`, `seismic_slam`, `thermal_overdrive`, `stagger_kneel` |
| `blade_foundry_cleaver_v1` | `blade_foundry_cleaver` | prop (item hook) | 3-bone | – | – |
| `guard_ribbed_collar_v1` | `guard_ribbed_collar` | prop (item hook) | 3-bone | – | – |
| `handle_copper_capacitor_v1` | `handle_copper_capacitor` | prop (item hook) | 4-bone | – | – |

- **Task-name deviations (bound to shipped names):** the task's `prowl_run` clip does not exist on gloom_stalker — the shipped movement clip is `idle`; the task's `feral_automaton` (`idle_twitch`/`walk_limp`/`arc_jab`, `vfx_welder_tip`/`vfx_optic` sockets) is **not in the zip** — the second mob in the zip is `iron_colossus` (idle/seismic_slam/thermal_overdrive/stagger_kneel), wired with the same conventions. `gantry_pillar` and `broken_conduit` are **not in the zip** — their lighting role is covered by the foundry/smelter-hall stamps below. `#32E6FF` optic cubes exist on `dynamo_core` (optic_ring) — the optic channel is live through the whole stack.
- **Gameplay wiring:** floodlight `sweep_scan` pans the housing ∝ power ratio (stalls at 0 W, flickers under brownout) and the `light_origin`/`light_target` sockets push the live 26-block SPOT beam (coneCos 0.88); arc_brazier breathes `ember_pulse` + a warm thermal light; conveyor plays `belt_drive` ∝ power with `item_anchor` exposed; capacitor_bank plays `charge_pulse` with **per-bone emissive charge_bar_1..4 ladder against the live grid charge ratio** (DesignBridge gained a per-bone emissive override) + intermittent `vfx_arc` spark light; blast_furnace runs `smelt_pump` while smelting with hearth thermal light; waterwheel spins procedurally ∝ water head and is a second head-pressure SOURCE; dynamo_core's optic ring glows ∝ power.
- **Gloom stalker lighting-gameplay coupling:** each frame the renderer evaluates `DynamicLights.illuminationAt` (+ sky-light term) at every gloom stalker; crossing the 0.55 threshold arms `light_flinch` + stagger + a retreat away from the strongest light. Headless-tested with a synthetic beam.
- **Iron colossus:** patrol/telegraph/slam ladder (slam drives the Valkor shockwave path + a 60-tick stagger-kneel riposte window), thermal emissives 0.5 → 2.2 overdrive, `RENDER_SCALE 0.32` (authored 7.1×14×4.75 → 2.3×4.5×1.5), per-kind raycast box to 4.5 blocks.
- **RuinGenerator stamps:** foundry halls + collapsed smelter halls now carry an `arc_brazier` mid-edge + a `floodlight_tower` on the perimeter (never on the 5×5 boss pad — the Phase 5 pad-clear test stays green), so ruin interiors read warm + lit under the new pipeline.
- **Prop models** (blade/guard/grip) parse + mesh through the registry and are exposed for Phase 8 hand/item hooks; no gameplay footprint yet.

### 1.3 New blocks (blocks.json 130→139, `Blocks.COUNT = 139`)

`optic_cyan` (130, hex `#32E6FF` → emissive channel `optic` in the DesignBridge palette), `floodlight_tower` 131, `arc_brazier` 132 (light 7), `conveyor_belt` 133, `capacitor_bank` 134, `blast_furnace` 135, `dynamo_core` 136, `waterwheel_gen` 137 (all renderType-3 non-occluders, solid for physics/RT/light, excluded from `SurfaceNets.solid()`), `foundry_riveted_steel` 138 (full block). The three authored recipe textures from the zip (`monolith_plating`, `rubble`, `foundry_riveted_steel`) drive a new **"layers" Atlas paint kind** (fill/brick/noise/veins/scatter/bevel/gradient/outline layer stacks — authored alpha blends) — monolith_plating + rubble got their authored refinements, foundry_riveted_steel is new. `untitled_texture_31ff` (a gray noise texture) is registered in the handoff only. `machines.json` grew to 9 defs (floodlight 90 W + brazier 60 W are **always-draw** fixtures — they count toward demand with no recipe buffer, so brownouts genuinely dim lights; waterwheel is a source; blast_furnace 420 W with hot-blast recipes).

### 1.4 Latent bugs found + fixed along the way

- `machineVerts` was computed from `fb.position()` **after** `flip()` (= 0) — the entire machine+kit mesh silently never drew; now `remaining()/13` (matches the entity path).
- `ensureBuffer` realloc dropped already-accumulated entity content mid-frame (Valkor/stalkers vanished when the colossus landed) — realloc now preserves `[0..position)`.
- Machine sway wobble: the `aAO > 1.5` sway condition also matched power/stress bands (8..23) — powered machines wobbled ±0.2 blocks in wind; sway is now range-limited to real foliage markers (1.5..6) in `chunk.vert` + `prepass.vert` + `shadow.vert`.
- `glDrawElements` GL_INVALID_OPERATION: the CSM FBO was created with zero attachments (incomplete) — layer 0 is attached at init.
- Water pass never bound/set the CSM shadow samplers it declared → recurring per-frame GL_INVALID_OPERATION.
- `glGetTexImage` on the compute-written exposure texture corrupts Mesa's heap — SSBO telemetry channel replaces it; exposure texture is R32F (llvmpipe-safe image format).

---

## 2. Contract integrity (Phase 5/6 non-regression checklist)

- **80-byte std140 `GameplayStateUBO` binding 0:** untouched — field order, size, `u_shockwaveOriginTime` (still armed from Valkor's `vfx_slam_origin` socket) and `u_visorLensMode` (0/1/2 all still drive the lens passes) identical. All new lighting state lives in the new **binding 1** `DynamicLightsUBO`.
- **Bounded-energy PBR:** `vEmis` still capped [0.15, 6.0] in `appendFace` (incl. the per-bone override path); specular firefly clamp at 8.0; bloom threshold 1.6.
- **Calibrated noon gate:** preserved band 70..165 with low near-white — the spec did not override the target band, so the eye-adaptation clamps were calibrated TO the existing band (see §3.2).
- **RenderType-3 parity:** every new machine/fixture block is `opaque && renderType==3` → `Blocks.occluder() == false`, excluded from `SurfaceNets.solid()`; headless mesh tests confirm terrain faces below fixtures survive in BOTH mesh modes and no vertex lands inside fixture cells.
- **Zero per-frame JSON/parsing:** `loadAll()` at boot only; machines + kit + entities build into pooled buffers once per frame and draw 3× (CSM/prepass/scene) from one upload; zero per-frame GC in the hot paths.
- **Legacy + saves:** legacy `strata_boxmodel_v2`/`v3` parsing intact (fixture tests); SQLite v4 machine round-trip green in the boot gate.
- **GL 4.5 Core cleanliness:** 0 GL debug errors across the full gate (Mesa/llvmpipe, Xvfb 640×360, full-quality 2048² cascades + 16-tap PCF).

---

## 3. Verification results

### 3.1 HeadlessTest — **320 passed, 0 failed** (was 282; +38 net new checks)

New `phase7Checks`: all 13 assets parse with shipped bone/socket/clip counts + grounding/centering + entity/cell anchor split; 3 prop models; exact socket+clip names for every machine; `#32E6FF` optic mapping + case-insensitivity + nearest-RGB fallback; TimeOfDayPresets keyframes/noon/midnight/wrap; CascadeShadowSystem texel fit; DynamicLights falloff/cone/illumination; eye-adaptation mirror; UBO block sizes (80 / 784); socket world-transforms (floodlight sweep swing, light_target +Z, brazier, capacitor, conveyor); gloom-stalker flinch (lit vs dark, threshold band, pose, tick); per-kind raycast (gloom/colossus/tall-body + Valkor/Husk regression + aabb match); renderType-3/occluder/density-exclusion + both-mode seam tests. Existing count checks updated: 139 blocks, 9 machine defs (alwaysDraw + source semantics), 22 boxmodels.

### 3.2 GLBootTest — **BOOT GATE PASSED** (real GL 4.5 Core, llvmpipe/Mesa 25.0.7, Xvfb 640×360)

- **GL debug errors: 0 · lum gate failures: 0** · 22 boxmodels · wave-2 mob clips bound (3 + 4) · visible machines 12 · kit cells 4 · SQLite v4 round-trip.
- Block mode mean **131.3** (nearwhite 0.42%), smooth mode mean **118.7**, day p7 **113.2** (nearwhite 0.00%) — calibrated band 70..165 held with far less whiteout than the Phase 6 ~152-157 readings (the old "too bright" complaint is gone).
- **Night mean 101.8** (band 10..115 readable moonlit night) with the eye adapted to **exposure 3.0** (vs 1.0 at day — the pupil genuinely opens).
- Valkor gate: **19888 body / 3576 orange-emissive pixels** (socket slam origin [19.02, 67.05, 9.50]); shockwave **7399 thermal-orange pixels**.
- Wave-2 mob pixel gate: **14515 body pixels, 2589 cyan-lit**; factory line: **25175 optic-cyan + 2735 warm-thermal pixels**; ruin interior warm bounce **255 px**.
- Grid staged in BROWNOUT (360 W supply vs 390 W demand) — floodlight/brazier flicker + machine stutter exercised in-frame; gloom stalker flinch armed in the beam.
- Proof shots (in `screenshots/`): `boot_p7_lighting_day.png`, `boot_p7_lighting_night.png`, `boot_p7_ruin_interior.png`, `boot_p7_floodlight_mobs.png`, `boot_p7_factory_line.png` + the full standard mode/visor/aces/machines/valkor/shockwave set.
- Pass-verification experiment (separate harness): CSM on/off diff = 10.9% of pixels change concentrated in the cast-shadow footprint; frame-to-frame shimmer ≈ 3.5% (animated machines + water, not noise).
- VLM (vision model) review of the shots: confirms the machines/entities render coherently with shadows in isolation tests; its low scores on the small 640×360 llvmpipe frames center on "shadows/contrast could be stronger" and it reads the **pre-existing SurfaceNets triangle aesthetic as artifacts — the same signature appears in the untouched Phase 6 baseline screenshot**, so that is the smooth-mode look, not a regression. Calibration round raised night ambient, day sun saturation and AgX punch in response.

### 3.3 Performance (llvmpipe frame profile)

~112 ms/frame at 640×360 on software GL with everything on (sky 63 / terrain 4 / water 29 / post 17) — the hardware target runs the same graph an order of magnitude faster; the RT voxel GI is now opt-in (`/gi`), so the default path costs no region uploads or half-res temporal compute.

---

## 4. Modified / added file inventory

| File | Change |
|---|---|
| `src/main/resources/shaders/chunk.frag` | PI-normalized PBR + CSM + GTAO + dynamic lights + distance-faded micro-normals + roughness AA |
| `src/main/resources/shaders/box.frag`, `water.frag` | CSM + GTAO + dynamic socket lights |
| `src/main/resources/shaders/post.frag` | AgX filmic (mode 2, default) + adaptive exposure + gloom-gated grain |
| `src/main/resources/shaders/rcas.frag` | rewritten: linear-HDR clamped sharpening, pre-tonemap placement |
| `src/main/resources/shaders/rt.comp` | filterable `GL_RG8` light volume (×17.0) |
| `src/main/resources/shaders/{shadow,gtao,gtao_blur,eye_histogram,eye_adapt,taa}.{vert,frag,comp}` | **new** (7 files) |
| `src/main/resources/shaders/{chunk,prepass}.vert` | sway range fix (power bands never wobble) |
| `src/main/java/bf/gfx/Renderer.java` | new frame graph, CSM/GTAO/TAA/eye-adapt/bloom wiring, machine/entity accum meshes, dynamic light collection, litTex fix |
| `src/main/java/bf/gfx/{TimeOfDayPresets,CascadeShadowSystem,DynamicLights}.java` | **new** |
| `src/main/java/bf/gfx/ShaderUniformManager.java` | binding-1 DynamicLightsUBO (binding 0 untouched) |
| `src/main/java/bf/gfx/DesignBridge.java` | `#32E6FF` optic palette entry, entity-anchored set, per-bone emissive map, 22-model load list |
| `src/main/java/bf/gfx/MobRenderer.java` | entity mesh accumulation (build once / draw 3×), mob shadow pass, CSM uniforms |
| `src/main/java/bf/entity/{BoxmodelMob,GloomStalker,IronColossus}.java` | **new** Wave-2 mobs |
| `src/main/java/bf/entity/{Mob,MobManager}.java` | new kinds: stats, colliders, per-kind hitboxes, spawns, death strings |
| `src/main/java/bf/game/{Blocks,BlockRegistry}.java` + `blocks.json` | 139 blocks, optic_cyan, recipe "layers" paint parsing |
| `src/main/java/bf/gfx/Atlas.java` | "layers" paint kind (8 layer types) |
| `src/main/resources/machines.json` | 9 defs, alwaysDraw fixtures, waterwheel source |
| `src/main/java/bf/world/ElectricalSystem.java` | source set {hydro_turbine, waterwheel_gen}, alwaysDraw demand |
| `src/main/java/bf/world/gen/RuinGenerator.java` | brazier + floodlight stamps in foundry/smelter halls |
| `src/main/java/bf/Main.java` | wave-2 boot binding, AgX default, software-GL degrade |
| `src/main/java/bf/ui/CommandDispatcher.java` | `/csm /taa /gtao /adapt` + 3-way `/tone` |
| `src/main/java/bf/debug/HeadlessTest.java` | `phase7Checks` (+38), count updates |
| `scripts/GLBootTest.java` | 22-model gate, wave-2 staging, 5 proof shots + 4 new gates |
| `scripts/{GLTest7,GLTest8}.java` | **new** isolation harnesses (kept for future pass debugging) |
| `src/main/resources/boxmodels/*.json` | +13 normalized Wave-2 assets (22 total) |

---

## 5. How to run

```
./gradlew run                                        # game (AgX + CSM + GTAO + TAA + eye adaptation defaults)
java -cp build/classes:... bf.debug.HeadlessTest     # 320 checks
javac scripts/GLBootTest.java ... && xvfb-run java GLBootTest   # GL 4.5 boot gate + 5 proof shots
```

Debug tools: `-Dstrata.glprobe=true` (per-pass glGetError probes), `-Dstrata.trace=true` (frame-graph traces), `GLTest8` (per-pass isolation + objective diffs).

**Phase 8 hooks in place:** the binding-1 light list is the seam for player-held lanterns and spell light; `blade_foundry_cleaver`/`guard_ribbed_collar`/`handle_copper_capacitor` prop models await hand-renderer wiring; the colossus slam reuses the Valkor shockwave path for a second boss arena; the "layers" recipe paint kind accepts any future DesignBridge texture export as block paint.
