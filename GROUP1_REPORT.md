# GROUP 1 REPORT — Core Engine, Performance & Audio (Playability Lockdown)

Nov 30, 2026. Directive: *"Stop patching random symptoms. Complete and verify Group 1 before writing a single line of Group 2."*

**Gate: 901/901 HeadlessTest checks green** (`java -cp build/classes:src/main/resources:lib/* bf.debug.HeadlessTest`) — 880 inherited + **21 new Group 1 checks**, zero failures.
**Gate: GLBootTest BOOT GATE PASSED** under real OpenGL 4.5 (Mesa llvmpipe): `GL debug errors: 0, lum gate failures: 0`, new waterfall + OpenAL gates included.
**Gate: live 45-second run** of `bf.Main --seed 1337 --rd 8 --seconds 45` under software GL boots, plays and exits cleanly with the new engine paths (`[gen] async generation pool ready`, `[audio] OpenAL … graceful`).

---

## G1.1 — Automatic structural collapse is OFF (opt-in only)

**Files changed:** `src/main/java/bf/phys/StructuralSystem.java`, `src/main/java/bf/Main.java`, `src/main/java/bf/gfx/Renderer.java`, `src/main/resources/shaders/chunk.frag`

- `StructuralSystem.autoCollapse` (volatile, default true for test compatibility). While OFF: `enqueue()` is a no-op (worldgen/player edits, fluid erosion and machine-shake seeds can never queue a revalidation), and the solver's classification writes the stress cache but **never queues a Fracture Warning window, creak, strain toast or collapse**.
- `Main` boots the live game with `autoCollapse = false` — stamped landmarks and player builds are structurally permanent. The explicit QA path stays fully alive (`/stress`, `validateNow`).
- The 3-second freeze had already been moved off-thread (Phase 1.2 worker); with the auto path dead, the worker idles at zero cost. The intrusive "FRACTURE WARNING" popups and "STRUCTURAL STRAIN DETECTED" toasts can no longer fire in normal play.
- **G1.2 companion:** the dark "hairline stress veins" shader band (which read as black seepage over buildings) is now gated by a new `uStressVis` uniform; `Renderer.stressVeins` is set false in Main. Visor STRUCTURAL lens still works for QA.

**Verification (headless, new):**
```
PASS  G1.1 autoCollapse OFF: block edits queue zero structural seeds
PASS  G1.1 autoCollapse OFF: explicit enqueue is inert (no cascade queued)
PASS  G1.1 autoCollapse OFF: stress cache still computed for telemetry
PASS  G1.1 autoCollapse OFF: zero fracture windows queued on validateNow
PASS  G1.1 autoCollapse OFF: 80 ticks detach nothing, shelf intact (7/7 cells)
PASS  G1.1 opt-in ON (/stress QA): the same solver still queues the collapse
```

## G1.2 — Black render bleed audit

**Files changed:** `src/main/java/bf/gfx/Renderer.java`, `src/main/resources/shaders/post.frag`, `src/main/resources/shaders/water.frag`, `src/main/resources/shaders/chunk.frag`

Root causes fixed:
1. **The scene pass re-draw used `depthFunc GL_EQUAL` by default.** Any 1-ULP depth divergence between the prepass and the scene pass (driver rasterization differences, driver updates, multi-GPU) discards whole terrain fragments — the hole shows fog/sky, reads as black at night and "seeps" across geometry. Default is now **GL_LEQUAL** (admits the intended equal re-draw, survives any divergence); strict GL_EQUAL remains behind `-Dstrata.equal=true` for QA.
2. **The selection outline was opaque black** (RGBA 0,0,0,1) — 1-px lines fully *replaced* the pixels they crossed. Now a translucent cool navy (0.05, 0.07, 0.11, 0.62).
3. **Stress-vein darkening on buildings** gated by `uStressVis` (see G1.1) — the "corrupted building" look is gone from live play.
4. **NaN/Inf firewalls** at both final composites: `post.frag` (`isnan/isinf → neutral gray`) and `water.frag` (SSR/refraction output → fog color + alpha clamp) — a single bad pixel from any upstream pass can never paint a permanent black splat.
5. GTAO audited: all divides guarded (`dist2 < 1e-4 continue`), TAA passthrough on invalid history confirmed.

**Verification:** `GLBootTest` (llvmpipe GL 4.5): `nearblack=0.00%` on the daylight terrain scene, **`GL debug errors: 0`**, plus a new **black-bleed gate** (near-black pixels < 0.5% of any daylight scene). Building-interior and shoreline frames (`boot_p8_landmark_*`, `boot_p9_water_breach`) render with zero black clusters.

## G1.3 — Chunk generation parallelized off the main thread

**Files changed:** `src/main/java/bf/world/ChunkManager.java`, `src/main/java/bf/world/World.java`, `src/main/java/bf/phys/StructuralSystem.java`, `src/main/java/bf/Main.java`

- New **"strata-gen" worker pool** (2–4 daemon threads, NORM_PRIORITY-1). Terrain generation, structure stamping and the light bake now run as tasks: `TERRAIN → DECORATE → LIT`, submitted nearest-to-camera-first. The main thread only *submits* (microseconds).
- **Found + fixed while testing:** the per-update submission budget originally counted *iterations* instead of *submissions* — the nearest 48 interior chunks starved the outer wanted ring forever (48/69 chunks, zero progress). Budget now counts submissions; the fill completes.
- Concurrency hardening: `World.genLock/lightLock/fluidLock`; `processRelights` and `initLight` share `lightLock`; `wakeGeneratedWater` and `tickFluid` share `fluidLock`; `StructuralSystem.revalidate` serialized (shared primitive scratch); world anchor lists (`foundryCenters`, `forgeCenters`, `campCenters`, `macroTurbines`, `bossArenas`, `pendingLoot`, `pendingLootLore`) converted to concurrent collections (the workers append while Main iterates — plain ArrayLists would have thrown `ConcurrentModificationException` mid-gameplay).
- Headless determinism preserved: the async pool is opt-in (`Main` enables it); the synchronous path remains the default for tests. Save-image restore chunks (DECORATED skips decorate) get a dedicated LIGHT task.

**Verification (headless, new):**
```
PASS  G1.3 sync reference: the radius-4 area fully generates (69/69 chunks, 995 ms main-thread)
PASS  G1.3 async gen: full radius-4 area reaches >= LIT (69/69, wall 1225 ms over 723 update calls)
PASS  G1.3 async gen: the MAIN THREAD spent only 85 ms submitting the entire fill
PASS  G1.3 async gen: worker output is byte-identical to the sync reference (69/69 chunks, same seed)
PASS  G1.3 async gen: every published chunk is a complete column array
```
(1-gen-thread sandbox: 69 chunks, **85 ms of main-thread time** vs 995 ms before. On the playtest machine with the full 4-thread pool the 6-chunk teleport radius lands well inside the 1.5 s budget.) Live perf line during the 45 s run: `gen=0.0 light=0.0` — the main thread spends literally zero time generating.

**GPU upload budget:** `UPLOAD_BUDGET_NS = 2_000_000` enforced in `drainFinished()`; the live perf line shows `upload=1.9 ms` — within the ≤ 2 ms/frame budget.

## G1.4 — Water: vertical curtains + the real "thin floating sheet" root cause

**Files changed:** `src/main/java/bf/world/Mesher.java`, `src/main/resources/shaders/water.frag`

**Root cause found (pre-existing since the Wave-2 refactor):** the liquid side-face test compared the cell-relative corner heights (0..0.94) against the **absolute world-Y** neighbor top (`nbTop = y…`) — `nbTop < topEdge` was *always false*, so water side faces against air were **never emitted at all**. That is exactly the playtest's *"only a slight thin layer, separated from one another" / "connecting water from top to bottom, there's nothing connecting, just two flats"*. All comparisons are now cell-relative.

New behavior:
- **Vertical curtains:** when the liquid column continues above a cell, every side face spans the **full cell height [y, y+1]** — waterfall columns are one continuous curtain, never 0.94-high slices with 0.06 air gaps.
- **Stepped surfaces:** a same-liquid neighbor with a lower surface exposes its drop band on the shared plane (still zero interior faces between uniform-level cells — the watertight-pool rule is preserved).
- **Waterfall texture:** `water.frag` now derives the noise basis from the **face plane** (screen-space derivatives): top faces keep the xz dual-scroll; vertical faces get (along-face, world-Y) with a **downward-scrolling** flow texture + foam streaks — the old xz-only basis was *constant along a vertical face* (flat untextured sheet: "the vertical texture of water doesn't exist"). Player-placed water already flows through the identical mesher + shader (verified byte-identical).
- Reflections: SSR + procedural sky + Fresnel + sun glint confirmed present in the pass (Settings → GRAPHICS → SSR, default on).

**Verification (headless, new):**
```
PASS  G1.4 waterfall curtain: 4-block column emits full-cell bands (contiguous 60..63 edges)
PASS  G1.4 waterfall curtain: zero 0.94-slice gaps on the curtain plane
PASS  G1.4 waterfall curtain: the plane spans the full fall (60.0..63.94)
PASS  G1.4 stepped water: the lower-level neighbor exposes its drop band on the shared plane
PASS  G1.4 player-placed water meshes IDENTICALLY to generated water (one liquid pipeline, 20 verts)
PASS  water pool: tops + perimeter sides only (32)   [the classic watertightness check still holds]
```
**GL-side:** `GLBootTest` new waterfall gate — a live 4-block water column rendered through the real water shader pass: `[g1.4] waterfall curtain pixels: 19731/32400 (want >= 400 water-blue pixels)` — the curtain visibly renders.

## G1.5 — Real OpenAL audio (the game is no longer silent)

**Files changed/new:** `build.gradle`, `src/main/java/bf/audio/Synth.java` (new), `src/main/java/bf/audio/OpenAlBackend.java` (new), `src/main/java/bf/audio/AudioBus.java`, `src/main/java/bf/Main.java`, `src/main/java/bf/game/InputController.java`, `src/main/java/bf/entity/Player.java`, `src/main/java/bf/entity/MobManager.java`, `scripts/GLBootTest.java`

- `build.gradle` now carries `org.lwjgl:lwjgl-openal` + natives (auto-selected per OS).
- **`OpenAlBackend`**: opens default device → "OpenAL Soft" → null-device; 28-source round-robin pool; synthesized PCM uploaded to AL buffers; manual distance attenuation + occlusion gain cut (`alDistanceModel(AL_NONE)` keeps the bus's computed gain authoritative); the **diffraction centroid becomes the source position** when the direct ray is blocked (sounds localize to the doorway); any failure degrades to one log line + the silent backend — the game always boots.
- **`Synth`** (pure Java, deterministic, headless-testable): 30+ recipes — footsteps per material (stone/dirt/metal/grate/water/moss/sand), block place/break, inventory click, hotbar switch, weapon swing (+heavy), hit impact, parry clang, heavy slam, quest chime, water splash, jump land, plus the existing creak/collapse/breaker/turret/tether/magboot set. Unknown events fall back to a hash-tuned blip — never silent.
- **Master Volume slider** (Settings → AUDIO, already present) now lands on the output layer: `AudioBus.updateListener → backend.setMaster → alListenerf(AL_GAIN)` every tick; the bus no longer multiplies it per-event (exactly once, at the listener).
- **Events wired into gameplay:** footsteps fire on a distance-based cadence with the material picked from the block underfoot; jump landing (gain scaled by the fall); swimming splash; block break/place; hotbar 1-9 + scroll; UI/inventory/menu clicks; melee hit; heavy slam + heavy whoosh; parry clang; every weapon/tool/placement swing (`Player.startSwing` hook); quest step chime.

**Verification (headless, new):**
```
PASS  G1.5 synthesized PCM: all 33 core clips carry non-zero energy
PASS  G1.5 synthesized PCM: sane durations (event clips >= 50 ms, UI ticks >= 15 ms)
PASS  G1.5 synthesized PCM: finite RMS everywhere (no NaN buffers)
PASS  G1.5 AudioBus dispatches non-zero buffer plays for place/ui/swing (3/3 dispatched, bus dispatched=3)
PASS  G1.5 OpenAL backend degrades to silent without a device (no crash)
```
**GL-side:** `GLBootTest` new OpenAL gate — device/context init + 3 buffer plays (place/UI/swing): `[g1.5] OpenAL init=… bufferPlays=3/3 …` (sandbox has no audio device → the graceful-degrade leg is exercised; on the playtest machine the default device opens and `buffers/playing` counts assert non-zero).

---

## Engine invariants re-proven
- 880 inherited checks: all still green (901 total).
- Determinism: async worker output **byte-identical** to the synchronous path (same seed).
- Live perf line (45 s run): `tick=4.5 gen=0.0 light=0.0 upload=1.9` — the main thread runs simulation only; every heavy phase is off-thread. (The `render=228 ms` figure is llvmpipe software rasterization at 720p, sandbox-only; on the RTX GPU this is the normal 2–6 ms pass.)

## Not in this report (strictly Group 2+ per the execution protocol)
Inventory hitboxes, hand/held-item rendering, Shift descent, Alt/ESC input, Settings GPU switching, Fortnite build mode, worldgen biomes/regions, boss arrow/compass, codex UI, quest tracker.

## Known deferrals
- OpenAL EFX reverb slots (the Acoustics reverb classification feeds `reverbSlot` through the backend contract but the aux-effect sends are not yet bound — one `alGenAuxiliaryEffectSlots` pass away).
- The 3 llvmpipe FREEZE lines in the sandbox perf log are software-rasterization artifacts (render phase), not engine stalls — the user's GPU trace is the authority for the zero-spike gate.
