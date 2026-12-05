# STRATA 120+ FPS Optimization Report & Backlog (v5.6.3 baseline)

> **Purpose.** Companion to `docs/STRATA_ENGINE_STACK.md`. This file separates
> (A) what the engine ALREADY does for performance, (B) the real bottlenecks
> found by reading the code and the perf logs, and (C) a prioritized, concretely
> anchored backlog to take rendering from "vsync-locked 60" to a smooth
> 120–240 FPS with 20 TPS simulation determinism. Written for an AI that will
> implement Phase 2 — every backlog item names the exact files/classes to touch.

---

## A. What is ALREADY implemented (do not re-do these)

| Optimization | Where | Effect |
| --- | --- | --- |
| Async chunk generation pool (`strata-gen-N`) | `bf.world.ChunkManager` (sized `max(1,min(4,cores/2-1))`) | worldgen never blocks the render thread |
| Async chunk MESHING pool (`strata-mesher-N`) + build-then-swap uploads | `bf.world.ChunkManager`, `Renderer.uploadAccum` | a failed upload keeps the old mesh (v5.6.1 invisible-chunk fix) |
| Budgeted relight drain (3/8/24 per tick, backlog-scaled) | `bf.Main` loop → `World.processRelights` | 383k relight backlog → 0 in ~25 s without frame stalls |
| GL program binary cache (driver-side) | `bf.gfx.ShaderCache` → `shader_cache/*.bin`, SHA-256-keyed | near-instant shader rebinds after first boot |
| CSM shadow maps, 3 cascades | `bf.gfx.CascadeShadowSystem` + `shadow.*` | shadow cost bounded, taps reduced on weak GL (`uShadowTaps` 8 vs 16, `uCheap` on software GL) |
| GTAO + separable blur compute | `gtao.comp`, `gtao_blur.comp` | one-pass AO |
| Voxel-GI ray march (optional, preset-gated) + denoise | `rt.comp` (3D `uCol`), `rt_denoise.comp` | GI quality scales by preset; OFF at default MEDIUM |
| TAA + FSR1 (EASU/RCAS) upscale | `taa.*`, `easu.*`, `rcas.*`, `scalePct` 50–100 | render-scale decoupled from preset (v5.6.1) |
| Eye adaptation via compute histogram | `eye_histogram.comp`, `eye_adapt.comp` | stable HDR exposure, no CPU readback |
| Zero-allocation weather pass (rain streaks, skylight-gated) | `WeatherSystem` + `rain.*` | rain costs no heap |
| Reused direct FloatBuffers for entity/machine quads (13 floats/vert) | `Renderer.entityMeshBuf`, `ensureBuffer`, `DesignBridge.appendModel` | no per-frame Java heap churn building entity meshes |
| Cuboid face culling between touching boxes | `DesignBridge.faceCulled` | internal faces of multi-cuboid rigs never submitted |
| Async SQLite batch writer | `bf.world.save.SaveManager` | autosave never stalls frames |
| Boot-time atlas bake into texture arrays (461 layers) | `bf.gfx.Atlas` | no runtime texture creation; one array bind per pass |
| Buffer orphaning for streaming vertex data | `glBufferData(..., GL_STREAM_DRAW)` ×5 sites in `Renderer` | avoids pipeline stalls vs re-specifying in-place |

**Measured sandbox reference** (`logs/perf_*.log`, software llvmpipe at ULTRA —
i.e. worst case): frame times dominated by fragment work; on real hardware
(`logs/latest_perf.log` from a hardware-GL session) the engine already sustains
**350–400 FPS** in an empty scene at ULTRA, so the 120 FPS goal is about worst-case
frames (chunk-stream spikes, entity-heavy fights, UI open), not average FPS.

---

## B. Bottleneck audit (verified in code)

1. **No render interpolation between 20 TPS ticks** — `bf.Main` renders the
   CURRENT tick state every frame. At >60 FPS, motion visibly steps at 20 Hz.
   This is a smoothness bottleneck, not a speed one. Fix = `alpha` (backlog #1).
2. **vsync is a bool, no fps cap, no frame pacer** — `glfwSwapInterval(0/1)` only
   (`Main` ~line 265, 769, 1172). With vsync OFF on a 144 Hz+ panel the loop
   free-runs; there is no 120/144/240 target or adaptive-sync support, and no
   CPU-side pacing → frame time jitter.
3. **5× full `glBufferData` re-allocations per frame** (entity, machine, particle,
   HUD-ish streams — `Renderer` lines ~2215/2716/3402/3505/3557). Orphaning is
   fine, but persistent mapped buffers (`GL_MAP_PERSISTENT_BIT`) or a ring of
   `glBufferSubData` slices would cut driver overhead and allow the 1-frame-ahead
   `GLsync` fence pattern (backlog #5).
4. **~27 draw-call sites, zero multi-draw** — every chunk section is its own
   `glDrawArrays` (plus water, shadows, per-machine batches). At `renderDistance`
   16 with ~300 chunks / ~160 meshed this is hundreds of draws — the CPU-side GL
   call count, not the GPU, is the first wall at 240 FPS. MDI is backlog #6.
5. **No frustum-plane extraction / front-to-back sorting of chunk sections** —
   visibility uses distance/fog culling only (see `visible=41` vs `meshed=161` in
   the F3 line — good ratio already, but no plane culling and no Early-Z ordering).
6. **UBO + uniform uploads are already centralized** (binding 0 once per frame)
   but per-program legacy uniforms (`uVP`, `uLightVP[3]`, etc.) are re-set per
   pass — minor, fold into GameplayStateUBO over time.
7. **GC**: `-Xmx3G`, streaming buffers are direct; the remaining per-frame heap
   comes from HUD string formatting and occasional `String.format` in hot paths
   (`Main` perf line, `ProfilerOverlay`). No G1 tuning flags shipped. Zero-allocation
   is NOT enforced or measured yet (backlog #8).
8. **Shader cache is per-machine, not seeded** — first boot on a new machine
   compiles all programs (~30 s on slow disks). Ship a pre-seeded cache per
   driver-class or accept the one-time cost (documented behavior).
9. **`rt.comp` GI pass re-marches the full screen** when enabled (ULTRA). At 120+
   FPS targets, GI must be half-res + temporally amortized (already partially:
   denoise; needs rate control).

---

## C. Frame budget targets (per subsystem)

| Budget @ 120 FPS (8.33 ms) | @ 144 (6.94 ms) | @ 240 (4.17 ms) | Subsystem |
| --- | --- | --- | --- |
| 0.30 ms | 0.25 | 0.15 | input poll + camera update |
| 1.20 ms | 1.00 | 0.60 | simulation catch-up (≤3 ticks × 0.4 ms worst) |
| 3.50 ms | 2.80 | 1.50 | terrain + water + shadows draw submission (MDI target) |
| 1.00 ms | 0.85 | 0.50 | entities/machines (batched, interpolated) |
| 1.00 ms | 0.85 | 0.60 | post chain (bloom/TAA/FSR/tonemap) at internal res |
| 0.60 ms | 0.60 | 0.40 | UI + HUD |
| 0.73 ms | 0.60 | 0.42 | driver + swap + pacer headroom |

Rule: a subsystem that busts its budget for >1% of frames must post its P99 to
the F3 overlay before it is considered "done".

---

## D. Prioritized implementation backlog (Phase 2 order)

### P0 — Determinism-preserving smoothness (no perf risk)
1. **Tick/render interpolation `alpha`** — add `prevX/Y/Z/yaw/pitch` to
   `bf.entity.Entity`/`Player` (and `prevRot` to animated boxmodel bones +
   `Renderer$MachineAnim` rotors), snapshot at each fixed tick, and render at
   `lerp(prev, curr, alpha)` with shortest-arc yaw lerp. Anchor: `bf.Main` loop
   (`var27` accumulator) + `MobRenderer` (`var19.ix(dt)` already interpolates
   mobs — extend the same pattern to the camera, projectiles and bone rotors).
   Add HeadlessTest checks: alpha ∈ [0,1] for frame deltas 4.16/8.33/16.67/50 ms,
   deterministic tick counts.
2. **FramePacer + fpsLimit/vsync modes** — `settings.json` gains
   `fpsLimit` (60|120|144|240|0) and `vsync` ("OFF"|"ON"|"ADAPTIVE");
   `glfwSwapInterval(0|-1|1)` with `WGL/GLX_EXT_swap_control_tear` fallback to 1;
   pacer = `LockSupport.parkNanos` until 1.5 ms before deadline then
   `Thread.onSpinWait` spin to target. Anchor: `bf.Main` (vsync call sites),
   `bf.gfx.Settings`, Settings UI rows in `bf.gfx.SettingsLayout`.

### P1 — Kill the worst-frame spikes
3. **Per-frame GPU upload budget** — wrap mesh/material uploads in a
   `MAX_UPLOAD_NS = 1.5 ms` budget in `Renderer.uploadAccum`; defer ready meshes
   to the next frame (the queue already exists conceptually in ChunkManager's
   build-then-swap handoff).
4. **1-frame GLsync fence ring** (low-latency mode) — `glFenceSync` after submit,
   `glClientWaitSync` before writing the next frame's streaming buffers, so the
   CPU never runs >1 frame ahead. Pairs with P2#5.
5. **Persistent mapped buffers** — replace the 5 `glBufferData` orphan sites with
   a persistent-mapped ring (`GL45C.glBufferStorage` + `GL_MAP_PERSISTENT_BIT`).

### P2 — Draw-call reduction (240 FPS territory)
6. **Frustum planes + front-to-back** — extract 6 planes from `u_viewProj` once
   per frame (zero `Vector4f` allocs), cull 16×256×16 columns, sort visible
   opaque sections by distance for Early-Z. Anchor: `Renderer.drawAccum` /
   `ChunkManager`.
7. **MDI terrain** — `glMultiDrawElementsIndirect` with a per-frame indirect
   command buffer built on the mesher pool; one draw for all opaque sections.
8. **Entity instancing** — per-model-type instance buffers for repeated machines
   (same rig, many placements) instead of re-appending cuboids per entity.

### P3 — Observability & guards (keeps the wins)
9. **F3 upgrade** — 1% low FPS, P99 frame ms, sim ms, interp alpha, upload-queue
   depth, GC pause total; keep zero-alloc formatting (the existing
   `ProfilerOverlay`/`PerfLogger` hooks are the anchor).
10. **Zero-allocation regression check** — HeadlessTest case using
    `ThreadMXBean.getThreadAllocatedBytes` around a render-frame dry run
    (headless-safe: skip GL, measure sim+mesh+UI-format paths).

### Non-goals / traps for the implementing AI
- Do NOT touch UBO bindings 0/1 (every shader hard-codes them).
- Do NOT add PNG textures/UV maps to `.boxmodel.json` rigs (material law —
  colors + shader-side detail only).
- Do NOT exceed block id 254; machines own 193–208, 46 ids stay free.
- The 20 TPS fixed step, seeds and save format must stay bit-compatible
  (HeadlessTest 1165 is the gate; GLGate 17/17 for visuals).
- Keep the launcher self-healing flow intact (§7 of the stack doc).

---

## E. Measured evidence pointers (in this repo)

- `logs/perf_*.log`, `logs/latest_perf.log` — per-frame fps/heap/gc/hitch lines.
- `bf.gfx.ProfilerOverlay` — live BUSY%/VRAM/DRAWS/TRIS overlay.
- `bf.debug.PerfTrace` — phase timers inside the main loop.
- GLGate runs print a `[perf] fps=… tps=… tickMs=… frameMs=… chunks/meshed/visible
  /machines/queues` line per scenario (see `glgate/report.txt`).
- HeadlessTest 1165/1165 + GLGate 17/17 @ v5.6.3 (2026-12-05) — the regression
  baseline any optimization PR must preserve.

*Generated for AI handoff — v5.6.3, 2026-12-05.*
