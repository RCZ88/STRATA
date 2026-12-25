# R33B ENGINE ROUND — PERFORMANCE (SODIUM CONCEPTS), EVASION R1, RAIN & WETNESS, GPU FRONTEND

Round owner: STRATA engine. Predecessor state: R33 UI v2 (LAMPWORK) delivered,
headless battery **2514/0**, full-tree compile clean (0 errors), GLGate law intact.
This document is the design contract for the four engineering batches of this
round. NOTHING ships without a headless pin or a GLGate proof.

---

## 0. WHY THIS ROUND EXISTS (operator directives, verbatim intent)

1. "COMPILE AND TEST FIRST" — the round STARTS from a 0-error compile + 0-fail
   battery, and every batch must keep it that way. No batch lands without
   re-running both.
2. "Research Minecraft performance mods (Sodium…) and apply the concepts" —
   Section 1 maps the confirmed Sodium wins onto OUR confirmed audit numbers
   (PERFORMANCE_imrpov.md: 8.7 GB / 27.5 MB/s allocation, 1.8 GB Long.valueOf,
   16 MB+ full-volume GI uploads, 250 k relight jobs shed).
3. "Rain: wet textures, water reflections, realistic puddles" — Section 3.
4. "Rolling forward / sideways / different types of dodge" — Section 2 promotes
   the R1 five-clip table from pinned data to the live evasion authority.
5. "NVIDIA configuration, ray tracing / path tracing / frame generation / DLSS
   integrated" — Section 4. HONESTY CLAUSE: this engine is OpenGL 4.5 core.
   Hardware RT cores, DLSS and hardware frame generation are NVIDIA Vulkan/SDK
   features that CANNOT be truthfully claimed from a GL 4.5 context. What we
   integrate is the *engine-side equivalent stack*, named truthfully in the UI:
   - DLSS-equivalent upscaling      -> FSR1 EASU/RCAS (already shipped R28;
                                        now exposed as a live render-scale slider)
   - Frame-generation-equivalent    -> render interpolation spine (Section 5)
   - Ray/path tracing equivalent    -> screen-space RT: SSR on water + wet
                                        surfaces, half-res interleaved GI probe
                                        pass (both real GLSL passes, toggleable)
   - NVIDIA configuration           -> GpuPrefs PRIME preflight (shipped R31) +
                                        live driver/preflight status surface in
                                        Settings (Section 4)
   The settings page will use the true names ("Screen-Space Reflections",
   "Render Scale (FSR1)", "Motion Smoothing") — no false "RTX ON" claims.
6. "Minimum 100 fps" — target hardware is a discrete GPU (llvmpipe cannot frame-
   count honestly; 368 ms GPU there is software raster, not evidence). The
   round's provable contribution: kill the two measured frame-spike sources
   (28 MB GI re-uploads per dirty chunk; 20.7% boxed-Long allocation) + drain
   budgets already in place (1.25 ms/3 uploads, R21). Frame-count targets are
   claimed ONLY from real-GPU bench runs, never from llvmpipe.

---

## 1. BATCH A — PERFORMANCE: SODIUM CONCEPTS APPLIED TO OUR AUDIT

Sodium's documented wins over vanilla rendering, and where each one is already
true, becomes true, or is rejected in STRATA:

| Sodium concept | STRATA state (R32) | This round's action |
| --- | --- | --- |
| Multi-threaded chunk meshing | SHIPPED (worker pool + budgeted 1.25 ms/3-upload drain) | keep; nothing to do |
| Chunk-neighbor face culling | SHIPPED (Mesher/SurfaceNets adjacency) | keep |
| Texture-array batching (no rebinds) | SHIPPED (GL_TEXTURE_2D_ARRAY) | keep |
| Compact vertex memory | partial | REJECTED this round: vertex layout is GLGate-pinned; touching it invalidates the whole geometry law. Documented, not attempted. |
| Avoid useless light updates | relight dedup SHIPPED this round (Ticket 4, battery P1 green) | keep |
| Avoid allocation churn in hot paths | 1.8 GB Long.valueOf confirmed | **TICKET 3 (boxing purge)** — below |
| Upload only what changed | 16 MB full-volume GI upload per dirty chunk confirmed | **TICKET 5 (dirty-subregion GI upload)** — below |
| Draw-call sorting / MDI | 1,610 draws (llvmpipe) | DEFERRED: no real-GPU evidence of driver bottleneck (P2 per audit). Next round after Tier-1/2 traces. |

### 1.1 TICKET 5 — Dirty-Subregion GI Upload (the 28 MB spike killer)

**Confirmed problem.** `Renderer.uploadVox()` re-uploads the ENTIRE voxel GI
volume every time any chunk inside the 128×256×128 region changes:
vox (GL_R8UI, 4 MB) + lit (GL_RG8, 8 MB) + col (GL_RGBA8, 16 MB) = **28 MB per
call**, and `updateChunkRegion` can trigger it up to 6× per frame (one per
regionDirty chunk). On a real GPU each upload forces a driver staging copy of
the whole volume; on llvmpipe it is a 28 MB memcpy. This is the single largest
confirmed per-frame byte cost in the engine.

**Design.** New `bf.gfx.GiUploadPlanner` (pure, headless-testable) +
Renderer wiring:

- A dirty chunk contributes a subregion {xoff, zoff, 16, 16, y full 0..255}
  clamped to the region window (`regionContains` law). Subregion byte cost =
  16×256×16 × (1 + 2 + 4) = **458,752 bytes ≈ 1/61 of the full volume**.
- The renderer keeps `giPending` (LongOpenHashSet of chunk keys, never drops;
  a re-dirty while pending is a no-op) and drains at most
  `GI_MAX_CHUNKS_PER_FRAME = 4` (≈ 1.8 MB) per frame. Leftovers stay pending —
  eventual correctness is never traded for smoothness.
- `copyChunkInto` is refactored to write into PARAMETERIZED buffers
  `(voxBuf, litBuf, colBuf, xOff, zOff)` so the SAME code path fills either the
  big region staging buffers (region rebuild) or the small subregion staging
  slab (16×256×16, allocated once). No repacking pass, no second copy loop.
- Full `uploadVox()` remains ONLY for the region-move/rebuild path (camera
  crossed into a new 128-block region: everything changed anyway, one full
  upload per region crossing is correct and rare).
- Kill switch: env `BF_GI_FULLUPLOAD=1` restores full-volume uploads on every
  dirty (documented rollback).
- Counters: `giSubBytes` (subregion bytes shipped), `giFullUploads` (count),
  `giPendingNow` (queue depth) — surfaced through PerfEvents.GiUploadEvent and
  printable by BenchMode.

**Verification.**
- `R33BChecks` headless: planner math pins (clamped offsets at all four region
  borders, byte accounting, budget pop order FIFO, never-drop under flood,
  full-upload gate stays closed when only subregions pend).
- Battery + GLGate visual parity at 720/800/1080 (lighting identical — the
  pixels written are identical bytes at identical offsets).

### 1.2 TICKET 3 — Boxing Purge (the 1.8 GB allocation killer)

Audit-named sites, their fix, and the primitive containers used (all shipped
in `bf.util`, zero new deps):

| Site (audit) | Current type | Fix |
| --- | --- | --- |
| `SurfaceNets.cellVerts` (meshing, worker-hot) | `HashMap<Long,int[]>` — a fresh boxed map per remesh | `bf.util.LongObjMap<int[]>` (primitive open-addressing, already in tree) |
| `RegionFlora.passCache` + per-call `passMemo` (decoration, worker-hot) | `HashMap<Long,List<Cand>>` + `Long` boxing per probe | `LongObjMap<List<Cand>>`; the per-call memo keeps allocation but loses ALL boxing; global cache keeps its 4096 cap + clear-wholesale law |
| `ElectricalSystem.machineById` (electrical ticks) | `HashMap<Integer,MachineDef>` — Integer boxing per `machineDef(int)` probe | `LongObjMap<MachineDef>` with int→long key widening (same container, no new class) |
| `ChunkManager.inFlight` / `genInFlight` (chunk-result draining) | `Set<Long>` (ConcurrentHashMap.newKeySet) | `LongOpenHashSet` — AFTER proving all touch points are main-thread (submit + drain both run on the main thread; workers only publish MeshResults into the ConcurrentLinkedQueue). If any worker touch is found, this row is REJECTED and documented instead of risked. |

**Explicitly deferred (documented, not hidden):** `World.map` is a
`ConcurrentHashMap<Long,Chunk>` touched from ~150 sites including worker
threads; a COW primitive table is the right shape but is a next-round item
after a threading audit — the audit's 1.8 GB does NOT primarily come from it
(relights/fluids/decoration do, and those are the rows above).

**Verification.** `R33BChecks`:
- source-scan pins (the four sites contain the primitive types; zero
  `HashMap<Long` / `Map<Integer` remain in those files),
- behavioral parity: SurfaceNets meshes a fixed fixture chunk and the emitted
  buffer is hash-pinned (golden hash captured at implementation time — the
  law is "bytes identical to the boxed implementation's output"),
- RegionFlora: 3×3 decorate over the fixture seed → identical stamp census vs
  a boxed-reference run (captured once, pinned),
- ElectricalSystem: every machines.json def retrievable through the widened
  key, count parity.

---

## 2. BATCH B — EVASION: THE R1 FIVE-CLIP TABLE GOES LIVE

**Confirmed gap.** `KingTide.DODGE_TABLE` carries the five R1 clips as pinned
data only; the live executor is ONE canon dodge (400 ms, i-frames [100,300),
fixed cost). The operator wants "rolling forward, sideways, different types of
dodge" — exactly R1's contract.

**Ruling (per REVIEW_TASK_TODO).** Keep CombatClock's playback-invariant
ms-exact window grammar; promote the per-clip R1 numbers to live authority:

| Clip | Duration | i-frames (ticks) | Perfect window | Distance | Cost | Ease curve |
| --- | --- | --- | --- | --- | --- | --- |
| backstep | 6 t (300 ms) | [0,4) | [2,3) | 0.9 m | 10 | D·(1−(1−u)²) |
| dodge_left | 8 t (400 ms) | [0,6) | [3,4) | 1.4 m | 14 | D·(3u²−2u³) |
| dodge_right | 8 t (400 ms) | [0,6) | [3,4) | 1.4 m | 14 | D·(3u²−2u³) |
| roll_forward | 12 t (600 ms) | [1,10) | [5,7) | 2.6 m | 18 | D·(1−(1−u)³) |
| slide | 12 t (600 ms) | [2,9) | [5,6) | 3.2 m | 20 | piecewise √u / linear / ease-out |

**Selection law (input → clip):** neutral tap = backstep (current law, kept);
strafe tap = dodge_left/right; forward tap = roll_forward; sprint+forward =
slide. All five route through ONE executor `Player.dodgeClip(int clipIdx,
double dx, double dz)`; the legacy `Player.dodge(dx,dz)` becomes a shim that
selects backstep (neutral) or dodge_left/right (directional) so every existing
caller and check keeps compiling and behaving.

**Displacement law:** per-tick displacement = ease(u)·D/totalTicks along the
LOCKED camera basis captured on entry (kills the lock-on spiral), swept by the
existing Physics.move capsule; i-frames remain ABSOLUTE clip ticks (never
scaled by playback speed) — `invulnerableAt(tick)` is already the KingTide law.

**Battery evolution (intentional, documented):** the two canon pins
("dodge fires with the canon 400 ms window", `dodgeTicks()==8`) evolve to the
five-clip law: directional dodge (the old canon case) still fires 8 t with
[0,6) i-frames — the old [100,300) ms window maps onto the dodge_l/r clip
within tick rounding, and the pin set is extended (not weakened) with per-clip
probes: duration, absolute i-frame ticks, cost, distance integral (numeric
integration of the ease curve within 1e-3), and the neutral-backstep law.

---

## 3. BATCH C — RAIN, WETNESS, PUDDLES, WATER REFLECTIONS

**Confirmed state.** R28 shipped rain lens + water extinction; WaveField
(Gerstner N=8) and WaterEligibility five-state cells exist; water.frag has
depth refraction + Beer-Lambert + shore foam. MISSING: surfaces stay dry
during rain, no puddle accumulation, no screen-space reflections, no rain
ripples.

### 3.1 The wetness channel (zero new upload cost)

`colData` is the 128×256×128 RGBA8 average-color volume; its ALPHA byte is
currently unused (255 constant). **Wetness rides colData.a**: 0 = bone dry,
255 = saturated. A CPU `WetnessSystem` (20 TPS, per region, off the render
thread's back) accumulates: rain exposure (sky-visible cells get +rate·dt·
rainIntensity), drying (−rate·dt·(1−humidity)), so puddle growth is physical
per cell, not a global shader trick. Block edits and the existing GI dirty
path already re-copy the chunk; the wetness byte writes into the same
`copyChunkInto` pass. The new subregion upload (Batch A) makes wetness
propagation cheap enough to update a whole storm front.

### 3.2 Shader read (chunk.frag + water.frag)

- Wet darkening + sheen: `albedo.rgb *= 1.0 − 0.35·wet`; roughness
  `r = mix(r, 0.08, wet)`; specular gain scaled `1 + 1.5·wet` — the classic
  wet-asphalt look, driven per-voxel so overhangs stay dry.
- **Puddle mask:** `puddle = wet² · smoothstep(0.30, 0.05, localDepth)` where
  localDepth = heightfield delta to the nearest runoff sink (baked per cell
  from the same column data the wetness sim already walks). Puddle cells get
  mirror-blended planar reflection + rain ripple normals (animated IGN-banded
  gerstnerlets, amplitude ∝ rainIntensity), and dry-island noise so edges are
  never plastic-tape sharp (WAVE_INSTRUCTIONS warning honored).
- **Water SSR:** water.frag gains a bounded screen-space reflection march
  (16 steps, binary refine, depth-buffer hit) for the sky/scene above the
  waterline, blended by Fresnel under the existing Snell ceiling. Kill
  switch: `BF_SSR_OFF=1` (invariant 3 law).
- Rain ripples on open water: water.frag adds `uRain` (0..1) driving two
  ripple normal octaves advected by wind; WaveField eligibility already
  keeps puddle-adjacent cells FLAT so ripples are normal-map-only there.

### 3.3 Verification

- `R33CChecks` headless: wetness accumulation law (exposed cell saturates in
  authored seconds; sheltered cell stays 0; drying half-life; block-edit
  recopy carries the byte), puddle-mask math pins, rain-ripple shader source
  pins (uRain consumed, BF_SSR_OFF present), water eligibility states
  untouched (existing W-checks stay green).
- GLGate: storm fixture scene renders without GL errors; SSR kill switch
  proves both branches execute.

---

## 4. BATCH D — GPU FRONTEND: SETTINGS THAT APPLY + NVIDIA STATUS

- **Settings apply law:** EVERY row in SettingsRegistry must have a proven
  live consumer. New headless check `R33DChecks` builds the full row list from
  the registry and asserts, per row, the consumer wiring (source-scan pin per
  row id + a runtime flip-probe for the rows with in-process effects). Any row
  without a consumer is a FAIL, not a warning — that is the operator's "ALL
  BUTTONS AND SLIDERS WORK AND APPLY THE SETTING" demand made executable.
- **New graphics rows (all real, all applied):** `graphics.renderScale`
  (0.50–1.00 → FSR1 EASU/RCAS path, existing), `graphics.ssReflections`
  (BOOL → water/wet SSR pass), `graphics.ssQuality` (LOW/HIGH → march steps),
  `graphics.rainWetness` (BOOL → Batch C pipeline), each with the
  reduced-motion/kill-switch coherence the UI v2 already carries.
- **NVIDIA status surface:** Settings > Graphics footer binds the GpuPrefs
  preflight state (requested mode, driver probe, PRIME env prepared, ACTIVE
  GL context vendor/renderer, PASSED / FAILED_FALLBACK_IGPU /
  SOFTWARE_ONLY_LLVMPIPE) — the exact PERFORMANCE §6.3 state table, live.

---

## 5. BATCH E — RENDER INTERPOLATION SPINE (the 20 Hz judder killer)

Deferred-by-design UNLESS time allows after A–D verify green: fixed-tick
accumulator already exists; the missing piece is the render-thread
prev/curr snapshot + alpha lerp for player/mob transforms + camera anchor +
TAA prev-interp viewproj. It is specified here so the next round starts from
paper, not improvisation. NOT claimed as shipped unless it ships.

---

## 6. DELIVERY LAW (operator directive, permanent)

- ONE SINGLE FULL ZIP. No chunked artifacts, ever again. The ZIP contains the
  ENTIRE project tree (src, resources, lib, native, scripts, design, docs)
  plus the report MDs, so "cannot find symbol" from a stale partial copy is
  structurally impossible.
- Report MD files ship as REAL FILES in download/, linked in the reply.
- Every claim in the report cites its battery check id or GLGate log line.
