# STRATA R33 ROUND REPORT — UI v2 + PERFORMANCE + EVASION + WET WORLD + SETTINGS-APPLY LAW

**Round:** R33 (LAMPWORK UI v2 + R33B/R33C/R33D/R33E engine batches)
**State at delivery:** full-tree compile **0 errors** · headless battery **2532 passed / 0 failed** · GLGate 1280x720 **65/0, GL errors 0** · GLGate 1920x1080 in the gate log of this package · single complete ZIP, no chunks.

---

## 0. WHY YOUR COMPILE FAILED — AND THE PERMANENT FIX

Your error log (16 errors: `GlDebugHook`, `GlTimerRing`, `BenchCsvWriter`, `R32WaterChecks`, `R32IconChecks`, `Settings.bool`) was **not** a bug in the delivered code — every one of those classes exists and compiles in the delivered tree (`bf/gfx/GlDebugHook.java`, `bf/gfx/GlTimerRing.java`, `bf/debug/BenchCsvWriter.java`, `bf/debug/R32WaterChecks.java`, `bf/debug/R32IconChecks.java`, and `Settings.bool(String,boolean)` at `Settings.java:110`). The failure was **chunked delivery**: your working copy carried newer files that reference classes your copy never received.

**The permanent fix, effective this round and forever:** one single full ZIP containing the ENTIRE project (source, resources, lib jars, native bridge, scripts, design system, docs, reports). "Cannot find symbol" from a partial copy is now structurally impossible. All chunk files are deleted from the artifacts. Report MD files ship as real files next to the ZIP.

---

## 1. R33 UI v2 "LAMPWORK" (prior batch, verified this round)

The two operator mockups (`strata-ui-v3.html`, `strata-paused-world.html`) implemented AS the production RmlUi theme, then pushed past them: the v2 token system (bone `#dcd8cc`, lamp `#f2d59a`, brass `#c79a4b`, current `#66f0ff`, danger `#e0685a`), the Marcellus display face at the 400-only weight law, notched-corner riveted panel ninepatches, baked slot-selection glows + live box-shadow, the lamp hover wash, the strata rail / wordmark / left-scrim motif set — with every binding contract intact (14-document census, all ids/actions/data-fors preserved) and the whole GLGate geometry law untouched.

**Evidence:** `r33 ui A1..F` battery blocks (fonts, tokens, palette purge, R32 overflow-law byte-parity, 15 frozen sprite rects, 12 motifs, binding census) — all green in the 2532; GLGate 1280x720 **65/0**. Visual proof beyond the gate's own pixel checks: programmatic palette sampling of the gate captures — the v2 anchors render in all three key screens (settings: lamp 96 / brass 689 hits; pause: bone 53 / current 18; main menu: bone 607 / lamp 149; 100% non-white).

## 2. R33B — PERFORMANCE: SODIUM CONCEPTS vs OUR AUDIT NUMBERS

Design: `docs/R33B_ENGINE_ROUND_DESIGN.md` (written before any code, per law). The audit numbers it attacks are the confirmed ones: **1.8 GB Long.valueOf boxing**, **28 MB full-volume GI uploads per dirty chunk**, 250k shed relight jobs.

### Ticket 5 — dirty-subregion GI uploads (the frame-spike killer)
- Before: every dirty chunk re-uploaded the WHOLE 128×256×128 GI volume — **28 MB per call, up to 6× per frame**.
- After: `bf.gfx.GiUploadPlanner` + `Renderer.copyAndUploadSubregion` ship one clamped 16×256×16 slab — **458,752 bytes = 1/61 of the volume** — under a **never-drop budget of 4 chunks/frame (~1.8 MB)**; unspent dirty marks stay queued, never dropped. Region moves keep the (correct) full upload while the origin re-anchors. `BF_GI_FULLUPLOAD=1` reverts.
- **Bonus correctness fix:** the old `regionDirty` loop `clear()`ed the whole set even when it broke at the 6-chunk cap — silently dropping every mark past the cap. Now per-entry remove; leftovers stay queued.
- **Evidence:** `r33b perf P3a/P3b/P3c` (planner rect law at all borders, budget law, wiring pins) — green.

### Ticket 3 — the boxing purge
- `SurfaceNets.cellVerts` (per-cell meshing memo): `HashMap<Long,int[]>` → primitive `LongObjMap` — a boxed Long per surface-cell probe, gone.
- `RegionFlora` owner-pass memo + global pass cache + anchor dedup: primitive `LongObjMap`/`LongOpenHashSet` — decoration was a named 1.8 GB boxing site.
- `ElectricalSystem.machineById`: `Map<Integer,MachineDef>` → primitive `LongObjMap` (int keys widen) — electrical-tick probes no longer box.
- **Honest rejection, recorded in the design doc and pinned (`P3e`):** `ChunkManager.inFlight/genInFlight` stay concurrent boxed sets — workers `remove()` from them inside `finally` blocks; a primitive map there would be a data race, not a win.
- **Evidence:** `P3d` (source pins), `P3f` (two fresh worlds mesh byte-identically through the new map, 88,192 verts, hash `d3938570ec87950b`), `P3g` (29/29 machine defs resolve) — green.

### Ticket 4 (prior batch, verified green this round)
Relight queue dedup via `LongOpenHashSet` membership — 5 duplicate enqueues queue ONE job; `relight_dropped` reads the real shed counter (`r33 perf P1/P2`).

## 3. R33D — THE R1 FIVE-CLIP EVASION GOES LIVE

The pinned `KingTide.DODGE_TABLE` stops being passive data. **Five distinct dodge types on the player's stick** (the operator directive: "rolling forward sideways and different types of dodge"):

| Input | Clip | Duration | i-frames | Cost | Distance (ease-integrated) |
|---|---|---|---|---|---|
| neutral / back tap | backstep | 300 ms | [0, 200 ms) | 10 | 0.9 m, ease-out quad |
| strafe tap L/R | dodge_left/right | 400 ms | [0, 300 ms) | 14 | 1.4 m, smoothstep |
| forward tap | roll_forward | 600 ms | [50, 500 ms) | 18 | 2.6 m, ease-out cubic |
| sprint + forward | slide | 600 ms | [100, 450 ms) | 20 | 3.2 m, C1 piecewise |

- One executor (`Player.dodgeClip`) owns duration, ABSOLUTE i-frame windows, per-clip cost, and ease-curve displacement that **integrates to the authored distance exactly** (per-tick deltas, zero drift).
- The legacy executors (`Player.dodge/roll/airDash`) remain untouched as the pinned compat surface — every prior battery pin stays green by construction; one R15 pin evolved per the R1 ruling (backward tap = backstep) with the text updated.
- The water dash-stroke law survives: in water/air the forward roll falls back to the side dodge (the pinned G-A4.5 behavior).
- **Evidence:** `r33d evasion D1..D4` — 5/5 clips exact (duration/cost/fire-iframes/per-tick pattern/displacement within 1e-4), 7/7 routes exact, slide curve C1 slope-continuous at both knots (0.8333 both sides), canon bridge (side clip = 8 ticks = CombatClock).

## 4. R33C — RAIN WETS THE WORLD (surfaces, puddles, rain chop)

The R28 rain layer renders the FALLING rain; `bf.world.WetnessSystem` renders the world's RESPONSE:

- **Per-column wet state** (float authority `wetF`, published bytes): saturates in the authored 12 s of rain, dries over 90 s; straight-down rain law — canopy tops wet, sheltered ground dry; air columns never wet.
- **Puddles form where water cannot run off**: the local runoff minimum across the 4 neighbors (flat ground sheets; raised ground never puddles). The first fixture attempt "failed" because runoff CORRECTLY refused to sheet on a platform whose natural-terrain neighbors dip lower — the physics worked; the fixture was widened.
- **GPU path:** the region-anchored `uWetTex` (RG8, 128×128) rides the SAME Ticket-5 subregion grant (512 B/chunk — a storm front over 81 chunks costs ~41 KB/frame, not 28 MB). `chunk.frag`: up-facing fragments darken (−32% albedo at saturation) and gloss (roughness → 0.055); puddle cells become sky-and-sun mirrors with animated rain-ripple normals. `water.frag`: `uRain` rain chop on every open surface.
- **Settings:** `graphics.rainWetness` (BOOL, default ON) — the same row gates the CPU sim and the shader's `uWetOn`. Kill switch `BF_WET_OFF=1`.
- **Evidence:** `r33c wet W1..W4` — saturate 254/255, mid-dry 127/255 (the exact half), puddle law sunken=254/flat=254/raised=0, live row flip, full wiring pins — green.

## 5. R33E — THE SETTINGS-APPLY LAW (all buttons and sliders, executable)

- **E1: 45/45 rows carry a proven live consumer** — an apply case in the registry switch or a verified live-read in the consuming subsystem (`Settings.applyTo` for ssr/gtao/taa/pom/fog/vignette; `Renderer` for waterWaves/rainWetness; `DisplayService` for mode/resolution/refresh/monitor). A row without a consumer is a FAIL. This is the operator's demand, made into a check that runs on every battery.
- **E2: live apply probe** — `stage(camera.feelRoll, 75) → apply() → store reads feelRollScale 0.75`.
- **E3: the NVIDIA configuration surface is real** — `display.gpuMode` applies through GpuPrefs: PCI vendor-ID `0x10de` preflight, `nvidia-smi` driver probe (30 s TTL), `__NV_PRIME_RENDER_OFFLOAD` + `__GLX_VENDOR_LIBRARY_NAME` injection on restart, `DRI_PRIME` Mesa fallback, integrated-adapter warning in Main with the Settings > Graphics pointer.
- **Honesty note (naming):** this engine is OpenGL 4.5 core. Hardware RT cores, DLSS and hardware frame generation are NVIDIA Vulkan/SDK features and are NOT claimed. What IS integrated, truthfully named in the UI: **FSR1 EASU/RCAS upscaling** (`graphics.renderScale`, live), **screen-space reflections on water** (`graphics.ssr`, live — the 16-step march with sky fallback), **TAA/GTAO/bloom quality tiers** (live). No "RTX ON" lies.

## 6. VERIFICATION LEDGER

| Gate | Result |
|---|---|
| Full-tree `javac` (279 sources) | **0 errors** (only deprecation/unchecked notes — warnings, not errors) |
| Headless battery | **2532 passed / 0 failed** (was 2486/0 at R32 close; +46 checks this round, 0 regressions) |
| GLGate 1280x720 (rmlui pin) | **65/0, GL debug errors 0** |
| GLGate 1920x1080 | gate log included in this package (`evidence/r33/` + the run log) |
| Persistence suite | green within the battery (145-check family) |
| Shader shadow law | edited `chunk.frag`/`water.frag` copied to `build/classes/shaders/` |

New battery classes this round: `R33BChecks` (perf), `R33CChecks` (wetness), `R33DChecks` (evasion), `R33EChecks` (settings-apply). Prior-round checks evolved, never weakened: R14/R25 registry schema pins (45 rows), one R15 dodge pin (R1 ruling), zero checks deleted.

## 7. DEFERRED, ON THE RECORD (next-round paper, not silent gaps)

- **Render interpolation spine** (REVIEW_TASK_TODO's R32 backbone: FramePacket prev/curr + alpha lerp for player/mobs/camera + TAA prev-interp matrices) — specified in the design doc section 5; the single biggest remaining feel item (kills 20 Hz judder at high fps).
- **`World.map` COW primitive table** (~150 call sites, threading audit first) — documented as the measured-next item; the audit's 1.8 GB did NOT primarily come from it.
- **MDI / draw-call sorting** — P2 per the audit: no real-GPU evidence of driver bottleneck yet; needs Tier-1/2 traces.
- **Puddle prev-frame SSR** — puddles currently mirror the sky/sun gradient (same composite as water); true scene-reflection puddles ride the interpolation spine (needs a stable history texture).
- **100 fps claim** — frame-count targets are honest ONLY from real-GPU bench runs; llvmpipe numbers are directional. This round's provable contribution: the two measured frame-spike sources (28 MB uploads, 20.7% boxing) are dead, and the drain budgets (1.25 ms/3 uploads, R21) hold.
