# STRATA — Phase 5 Completion Handoff Report
**"Vertical Slice: Boss & Foundry" — Valkor, Articulated Boxmodels, Smooth-to-Voxel Transitions & Diegetic UI — plus the Round 5 image-quality stabilization (grain / brightness / settings UI)**
Repo: `terraflux` (package `bf.*`) · Java 21 · LWJGL 3.3.4 · OpenGL 4.5 Core · SQLite v4

---

## 0. ROUND 5 USER-REPORTED ISSUES (diagnosed from the live tree, then fixed & gated)

### "Why is everything so grainy? Why is the light SO BRIGHT?"
Root causes found in the real shaders (not guessed):
1. **Animated film grain at 5.5% amplitude, re-randomized EVERY frame** (`post.frag` gloom
   section, `fract(u_time)*91.7`) — a full-screen shimmer in any Gloom > 0 area that read
   as broken denoising. Now a 1.6% static-per-scene dither refreshed at 12 Hz.
2. **RTGI residual noise**: half-res 1-ray/pixel with only 2 À-Trous iterations (5 px reach)
   and a permissive firefly clamp of 24. Now **3 iterations (steps 1/2/4)**, firefly clamp
   24 → 12, static temporal blend 0.22 → 0.14 (deeper convergence; reprojection handles motion).
3. **"Light shine SO BRIGHT"**: `chunk.frag` computed an UNCLAMPED GGX lobe times a
   **4× energy multiplier** (`spec * F * 4.0`) — low-roughness materials hit D ≈ 7900 and
   blasted hundreds of nits into the tonemapper, wrapped in bloom halos at threshold 1.35.
   Fixed with the AAA playbook: roughness floor (r ≥ 0.15), **firefly clamp `spec*F` ≤ 8.0**,
   multiplier 4.0 → 1.25, bloom threshold 1.35 → 1.6, amount 0.22 → 0.16. (Energy
   conservation references: Boksansky "Crash Course in BRDF Implementation",
   c0de517e "Misunderstanding Multilayering".)
4. **"Exposure doesn't help"**: the night eye-adaptation curve was ×2.4 and `post.frag`
   hard-clamped exposure to [0.25, 4.0] — the menu floor fought the slider. Now night
   adaptation 2.4 → 1.75, shader clamp [0.12, 4.0], menu range 0.5–2.5 → **0.30–3.00 EV**
   in 0.10 steps.
5. **The settings "+" hitbox literally did not exist**: `clickRange` hit-tested x+370..400
   while `rangeRow` DRAWS the "+" at x+400..430 — 30 px apart, so EXPOSURE / FOV /
   SENSITIVITY / RENDER DISTANCE could never be raised by mouse. Hitboxes now match the
   drawn rects exactly, with hover highlighting.

### Gate result (real GL 4.5 boot, Mesa llvmpipe)
- **Zero GL debug errors**; all programs compiled (new `chunk.vert` shockwave varying included).
- Noon luminance band: block mean 157.7 / smooth 153.1, near-white 8.66% / 4.35%, near-black
  0.00% — inside the calibrated 70–165 band. Evidence: `boot_block_normal.png`,
  `boot_shockwave.png`, `boot_smooth_normal.png` (+ per-mode visor/ACES dumps).

---

## 1. Priority-0 Carry-Over Checks (from the Phase 5 brief)

### renderType 3 + opaque neighbor culling — CONFIRMED AND FIXED
`Mesher.faceVisible` line 134 culled every face whose neighbor was `Blocks.opaque`, and all
machine blocks are `opaque:true, renderType:3` while emitting **zero chunk geometry** — the
boxmodels span only 0.06–0.94 of the cell, so solid floor/wall faces behind narrow machine
bodies were culled into void seams. New `Blocks.occluder()` (opaque && renderType != 3)
now drives face culling, vertex AO and liquid checks; the RT voxel tracer still treats
machines as opaque occluders (correct for sun shadows). Locked by new headless mesher
tests (floor face under a turbine survives; machines never occlude).

### SQLite v4 additive machine persistence — LANDED
`migrateToV4()` creates `machines(seed, x, y, z, in_key, in_count, out_key, out_count,
progress)` — v3-style additive (CREATE IF NOT EXISTS, nothing touched). `saveAll` writes
every live machine buffer; `/load` restores them and re-arms in-flight recipes so a
mid-smelt reload resumes exactly where it stopped. Verified in-gate (round-trip preserved
progress=33) and by headless tests.

---

## 2. Pillar 1 — Valkor & the Cold Forge Foundry
- **Arena**: `ruins/cold_forge_foundry.json` (15×12×15 macro, chance 0.004, coexists with
  the monolith): indestructible monolith-plating floor, boss pad with amethyst inlay,
  destructible stone-brick cover pillars, **4 elevated coolant tanks** (water in a
  hazard-enamel shell). Rupturing a tank floods the arena through the vanilla FluidSystem
  (57 floor cells wet in the test). No fill lights — the room is lit by Valkor's thermal
  core, recessed optic notches, and player voltage.
- **Valkor** (`bf/entity/Valkor.java`, Kind.VALKOR): 240 HP quadruped. Phase 1 stalk →
  telegraph → 3× charge → **SLAM** (AOE damage + `u_shockwaveOriginTime` floor ring +
  structural damage to nearby pillars). Phase 2 at 50% HP: vent shutters OPEN, relentless
  charges, core hits ×1.35 crit readouts. **Water-cooling counterplay**: in Phase 2, feet
  in water → thermal-shock stun (emissive quenched to 0.3, damage taken ×1.5, 120 ticks).
  Loot: 4× ferric_billet + 4× cupric_billet + archive_tablet. Renders as a v3 boxmodel
  with asymmetric exhaust stacks (visible over cover), bone-animated every frame.
- **Crafting loop closed**: smelter recipes `crushed_ferric → ferric_billet`,
  `crushed_cupric → cupric_billet`; billet forging recipes into the iron tool tier.

## 3. Pillar 2 — DesignBridge `strata_boxmodel_v3` (backward compatible)
- `"bones": {name: {pivot, parent}}` + per-cuboid `"bone"`; runtime pose map (leaf→root
  chain around each pivot, after static rot) + whole-model yaw; **dynamic emissive
  multiplier** rides the free `vEmis` vertex float (no shader/UBO/vertex-format changes,
  capped at 6). v2 models parse identically; boned/rotated cuboids never cull.
- **Machines are alive**: turbine rotor spins ∝ live water head; crusher jaws oscillate
  while powered; smelter/turbine emissives track the electrical load.
- `Renderer.renderBoxmodelEntity(...)` renders posed boxmodel entities (Valkor) through
  the same chunk shader path.

## 4. Pillar 3 — Smooth-to-Voxel Transition Kit
Ruin templates with `"skirt": true` now stamp a rubble skirt ring + embedded fragments
where voxel ruins meet smooth terrain ("the grid is the mark of hands" — structures read
as anchored into earth, not pasted onto a mesh). 38 skirt cells verified in the headless
gate; material parity holds because both passes already share the PBR material atlas.

## 5. Pillar 4 — Achromatic Diegetic UI & Bottleneck Icons
- **Achromatic chrome**: hotbar frame, vitals cluster, quest tracker, F3 debug, controls
  overlay and boss bar now neutral steel-grey/white; the compass keeps its single optic
  hue (Loom-Keeper signal, the one allowed colored UI element). Crimson is scoped to
  player damage edge / machine overheat / lens-2 stress only.
- **Visor edge framing**: thin achromatic corner brackets while a lens is active.
- **Shape-first bottleneck icons** (legible in greyscale): CLOG = blocked square ·
  BROWNOUT = sagging wave · MISSING_INPUT = hollow outline · OVERHEAT = radiating burst
  (crimson). Fed from the aimed machine's live state via `Hud.machineStatus`.

---

## 6. Verification & Gates
- **HeadlessTest: 241 passed, 0 failed** (Round 4 was 200 → **+41 Round 5 tests**):
  mesher occluder split, v4 persistence round-trip, valkor boxmodel parse/asymmetry/pose
  compile, boss state machine (telegraph→charge→slam, phase 2, thermal shock, death+loot),
  foundry stamping/flood/center registration, rubble skirt, billet smelt + crafting
  end-to-end, determinism hash. (Also verified on alternate seed 777: 241/0.)
- **Real OpenGL 4.5 boot gate: PASSED** — zero GL debug errors across block+smooth modes,
  visor 1/2, both tonemappers, live grid (180 W supply / 240 W demand BROWNOUT), 5
  boxmodels + Valkor rendered, shockwave frame visible (1774 thermal-orange pixels),
  luminance band asserted, v4 round-trip asserted, clean shutdown.
- **Game Manual**: `download/STRATA_Field_Manual.docx` (+ PDF) — commands, controls,
  settings guidance (incl. "too bright / too grainy" tuning), machines & grid, biomes,
  ruins, bosses; postcheck 0 errors.

## 7. Architecture Notes for Phase 6
1. **UBO contract untouched** (80 bytes, std140, binding 0) — `u_shockwaveOriginTime` is
   now live (vertex lift + thermal ring); `u_visorLensMode` unchanged.
2. **Lighting model is now bounded-energy end-to-end**: roughness floor + specular
   firefly clamp + GI firefly clamp 12 + 3-iteration À-Trous + HDR-only bloom (1.6) +
   12 Hz dither. If Phase 6 adds lights, they enter through the same budget.
3. The next lighting upgrade candidates (per the AAA research): AgX-style tunable
   sigmoid as a third `/tone` mode, and blue-noise (R2 sequence) GI sampling — the
   temporal accumulation plumbing for both already exists.
4. Machine animation is data-driven (bones in JSON) — new machines get animation by
   authoring bones, not Java.
5. `MobManager.raycast` still uses one fixed mob box; a per-kind reach box is a
   recommended Phase 6 quality fix (Valkor's 2.6-tall body is hard to click high).

## 8. Exact File Inventory (Round 5 delta)
**New:** `bf/entity/Valkor.java`, `boxmodels/valkor.json`, `ruins/cold_forge_foundry.json`,
`download/STRATA_Field_Manual.docx` (+ PDF).

**Modified:** `post.frag` (grain, exposure clamp), `chunk.frag` (specular firefly clamp,
shockwave tint), `chunk.vert` (shockwave lift + varying), `rt.comp` (firefly 12),
`Renderer.java` (3-iteration denoise, blend, bloom 1.6/0.16, night adaptation 1.75,
shockwave UBO, machine animation, renderBoxmodelEntity), `Menu.java` ("+" hitbox fix,
exposure 0.30–3.00), `Blocks.java` (occluder), `Mesher.java` (occluder culling/AO),
`SaveManager.java` (v4 machines), `ElectricalSystem.java` (machineRows/restore),
`Main.java` (v4 restore wiring, machineStatus feed, Valkor spawn/shockwave/death),
`Mob.java`/`MobManager.java`/`MobRenderer.java` (VALKOR + boss paths),
`RuinGenerator.java` (foundry stamp, skirts, centers), `World.java` (foundryCenters),
`machines.json`/`recipes.json` (billet path), `Hud.java` (achromatic pass, bottleneck
icons, visor edge), `boxmodels/{hydro_turbine,ore_crusher}.json` (v3 bones),
`HeadlessTest.java` (+41), `scripts/GLBootTest.java` (Round 5 gate).

[PHASE 5 COMPLETE — READY FOR PHASE 6 ARCHITECT REVIEW]
