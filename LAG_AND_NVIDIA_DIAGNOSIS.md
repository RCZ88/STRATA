# STRATA lag and NVIDIA diagnosis

## Executive summary

The current evidence points to several separate bottlenecks. The largest remaining lag source is CPU and memory pressure during world streaming, not a single shader:

1. Chunk decoration allocates heavily and dominates the streaming CPU path.
2. Per-frame and per-tick code still allocates boxed objects, creating sustained GC pressure and long pauses.
3. The lighting queue routinely overflows and sheds work, which means lighting production is outpacing processing.
4. Chunk GI/voxel uploads still upload a full 128×256×128 volume for each changed chunk instead of dirty slices.
5. The idle scene is already draw-call-heavy and GPU-heavy on llvmpipe.
6. Autosave has an asynchronous design, but the synchronous fallback and snapshot/capture work still need timing verification.

The old tree kit buffer overflow was real, but it is already fixed in the current checkout: `KitBudgetProbe` reports all static kit cells drawn with zero drops. It should not be treated as the primary current lag cause without reintroducing evidence.

The NVIDIA problem is mostly launch and driver selection. The engine reads the real OpenGL vendor/renderer and has a Linux PRIME restart path, but the normal Linux launcher only enables offload when `/sys/class/drm/card1` exists. That is an unreliable assumption about GPU numbering. The current process cannot switch adapters after the GL context is created. On the diagnostic machine, all GL captures use Xvfb + llvmpipe, so they cannot prove RTX performance or driver selection on the user's computer.

## Evidence from the current repository

### Measured performance

The existing performance audit (`evidence/audit/C_perf.txt`) reports:

- Headless battery: 2253/2253 checks passed in three runs.
- Async generation main-thread submission: 1129 ms, 661 ms, and 544 ms. The current check allows 1500 ms, but the original 600 ms target would fail two of those runs.
- Synchronous reference radius-4 generation: 6.4–11.4 seconds on the audit machine. Chunk streaming work is therefore visibly expensive even when the async path is enabled.
- Idle radius-8 scene under llvmpipe: about 1,610 draw calls, 412,512 triangles, 10 FPS cap, and a reported total GPU time around 368 ms. The absolute GPU time is directional because llvmpipe is software GL, but the workload is still large.
- Five-minute stress recording: roughly 8.7 GB of allocations, about 27.5 MB/s, 110 GC events, 3,221 ms total GC pause time, 10.13% of wall time in GC, and a worst pause of 170 ms.
- Hot allocation sources included `RegionFlora.decorate`, `ChunkManager.drainFinished`, `World.processRelights`, `SaveManager.capture`, `WorldGen.generateTerrain`, and `FluidSystem.tick`.
- `Long.valueOf` boxing alone accounted for about 1.8 GB of sampled allocation. This occurs in decoration, relights, fluid ticks, chunk result draining, and electrical ticks.
- The relight queue overflow guard shed 250,000 jobs repeatedly in the audit run. This prevents an infinite stall but proves lighting work is arriving faster than it is drained.
- The GI upload path currently copies one chunk into a full 128×256×128 volume and calls full-volume texture uploads for voxel, light and column data. Several changed chunks in one frame can therefore create large GL-thread transfer stalls.

The current `KitBudgetProbe 1337 8` result in this checkout is different from older reports: the static kit VBO path is present. Its current acceptance output is `statics drawn=ALL(16554), dynamics drawn=8, dropped=0`. The previous 97% tree-kit drop was a real historical bug, but it is not the current explanation unless a runtime build is using stale classes/resources.

### Why this produces visible lag

The frame loop is hit by a combination of costs:

```text
chunk enters view
  -> terrain generation/decorating allocates heavily
  -> relight and fluid queues grow
  -> worker results are drained and meshes are uploaded
  -> changed chunks trigger large GI texture uploads
  -> GC pauses interrupt the render/simulation loop
  -> the next frame has more queued work
```

This creates both steady low FPS and intermittent freezes. Reducing only shader quality will not fix the CPU/GC pauses. Increasing the heap may delay the pauses, but it will not remove the allocation rate or queue overload.

## NVIDIA diagnosis

### What the engine does correctly

`Main` logs `GL_VENDOR`, `GL_RENDERER`, and `GL_VERSION` immediately after creating the OpenGL context. It also detects a saved Linux NVIDIA mode and prints a mismatch if the process still runs on a non-NVIDIA vendor.

`GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD` prepares:

```text
__NV_PRIME_RENDER_OFFLOAD=1
__GLX_VENDOR_LIBRARY_NAME=nvidia
```

The restart code injects those variables into the child process before the JVM creates its GL context. This is the correct timing. A live process cannot migrate its existing OpenGL context to another adapter.

The Windows launcher writes `GpuPreference=2` for the resolved full `java.exe` and `javaw.exe` paths, which is the correct general Windows mechanism.

### What is unreliable or missing

The Linux launcher contains this gate:

```sh
if [ -z "$DRI_PRIME" ] && [ -d /sys/class/drm/card1 ]; then
    export DRI_PRIME=1
    export __NV_PRIME_RENDER_OFFLOAD=1
    export __GLX_VENDOR_LIBRARY_NAME=nvidia
fi
```

Problems:

1. `/sys/class/drm/card1` does not mean “NVIDIA.” GPU numbering is not stable. `card1` can be Intel, AMD, a USB adapter, or absent while an NVIDIA render node exists.
2. The launcher sets both Mesa `DRI_PRIME=1` and NVIDIA PRIME variables at once. That is not a reliable universal configuration; the NVIDIA path should be selected deliberately after identifying the driver.
3. There is no robust preflight that asks `nvidia-smi` whether the proprietary driver is loaded before claiming NVIDIA is available.
4. There is no use of `/dev/dri/by-path`, PCI vendor IDs, or render-node vendor identification to select a specific adapter.
5. The game can save “NVIDIA offload” and restart, yet still come back on Intel or llvmpipe. It reports the mismatch, but it cannot repair a broken system driver/PRIME setup.
6. Xvfb/llvmpipe test captures cannot validate an RTX machine. A successful headless GL boot only proves Mesa software rendering works.
7. The project’s render path is OpenGL 4.5. NVIDIA-specific capability use is minimal; there is no RTX, mesh-shader, or vendor-specific acceleration path. Using an RTX will improve normal OpenGL execution, but it will not automatically activate the README’s future RTX roadmap features.

### Correct NVIDIA fix

Implement a small launch preflight and make the selected mode explicit:

1. Detect OS and available adapters before starting Java.
2. On Linux, test `nvidia-smi` with a short timeout and inspect `/sys/class/drm/*/device/vendor` or render-node vendor information. Only offer NVIDIA offload if the NVIDIA vendor/driver is actually present.
3. If NVIDIA is selected, launch a child with `__NV_PRIME_RENDER_OFFLOAD=1` and `__GLX_VENDOR_LIBRARY_NAME=nvidia`. Do not infer NVIDIA from `card1`.
4. If Mesa PRIME is selected, use `DRI_PRIME=1` only. Do not combine it with NVIDIA variables unless the driver documentation explicitly requires it.
5. Log the requested mode, environment actually passed to the child, `GL_VENDOR`, `GL_RENDERER`, and a pass/fail verdict. The settings screen should show “requested,” “active,” and “driver unavailable” separately.
6. If active renderer is `llvmpipe`, `softpipe`, `Microsoft Basic Render Driver`, or another software renderer, report software fallback and explain that application settings cannot fix a missing/broken driver.
7. Test on the real machine with the output from:

```sh
nvidia-smi
glxinfo -B
echo "$DISPLAY"
echo "$XDG_SESSION_TYPE"
```

The decisive result is the game’s own boot line, for example `vendor=NVIDIA Corporation | renderer=NVIDIA GeForce RTX ...`. “NVIDIA installed” in `nvidia-smi` is not enough if the game’s OpenGL context still reports Intel or llvmpipe.

## Implementation plan for the lag

### P0: remove allocation and queue pressure

1. Profile a real movement/streaming run with JFR and the existing `perf14` output. Separate boot, chunk generation, decoration, mesh upload, simulation, relights, GI upload, save capture, and GC.
2. Remove boxing from hot loops. Replace `Long.valueOf`/temporary boxed map keys in `RegionFlora.decorate`, `FluidSystem.tick`, `World.processRelights`, `ChunkManager.drainFinished`, and `ElectricalSystem.machineDef` with primitive-key collections or reusable primitive scratch structures.
3. Reuse per-worker/per-chunk scratch buffers and lists. Do not share mutable scratch across workers.
4. Change flora decoration to produce compact placement data and compile it once per chunk. Do not allocate temporary arrays or maps per flora cell.
5. Measure relight production and consumption. Coalesce duplicate relight jobs by chunk/column, cap work per frame, and prioritize visible/near-player cells. A queue shed should become a visible metric and a correctness test, not normal steady-state behavior.

### P1: reduce upload and streaming stalls

1. Track dirty Y ranges or dirty slices per chunk for voxel/light/column data.
2. Upload only dirty texture regions. Batch adjacent dirty slices into one upload, with a per-frame byte budget.
3. Keep chunk generation and meshing asynchronous, but bound completed-result draining and GL uploads per frame. Prioritize chunks near the camera and avoid repeatedly remeshing unchanged chunks.
4. Add counters: generated, decorated, meshed, uploaded, deferred, relight queue depth, dropped/coalesced relights, GI bytes uploaded, and time per stage.
5. Validate that visible chunks never remain hollow because a budget deferred a required mesh. Deferred work must be queued, not discarded.

### P1: save without hitching

1. Keep snapshot capture incremental and measure its frame cost. The writer being asynchronous does not make a heavy render-thread snapshot free.
2. Ensure asynchronous save status distinguishes queued, writing, committed, failed, and shutdown-drained.
3. Keep the fallback budgeted, but test its worst-case frame time with hundreds of edited chunks. Do not report “saved” when only queued.

### P2: render workload

1. Use the existing per-chunk static kit VBO path and confirm the packaged runtime uses the same current classes/resources.
2. Add frustum/occlusion/distance culling metrics for terrain, kit, machines, water, shadows, and post effects.
3. Reduce draw-call count through chunk batching/material sorting where practical. Do not increase a shared dynamic buffer until profiling proves it is necessary.
4. Make expensive GI, SSR, GTAO and shadow settings scale with render resolution and quality tier. Keep software GL on a safe low-cost preset.

## Acceptance criteria

- No sustained `Long.valueOf`-style boxing in the named tick/frame hot paths.
- GC allocation rate and pause time are measured before and after; worst pauses are reduced, not merely hidden by a larger heap.
- Relight queue no longer repeatedly sheds 250,000 jobs during a normal movement test, or the remaining shedding has a documented, bounded correctness policy.
- GI uploads are dirty-region uploads with measured bytes/frame; no unchanged full-volume upload is issued.
- Chunk streaming remains visually complete while upload budgets are active.
- On the real NVIDIA machine, the game boot log reports an NVIDIA vendor and RTX renderer after the selected launch mode. If not, the report identifies the driver/PRIME blocker.
- The report distinguishes llvmpipe sandbox measurements from real-GPU measurements.

## Recommended verification commands

```sh
./gradlew compileJava
java -cp 'build/classes:build/resources/main:lib/*' bf.debug.HeadlessTest
java -cp 'build/classes:build/resources/main:lib/*' bf.debug.KitBudgetProbe 1337 8
java -XX:StartFlightRecording=settings=profile,filename=/tmp/strata_perf.jfr \
  -cp 'build/classes:build/resources/main:lib/*' bf.Main --bench stress 300 \
  --bench-out=/tmp/strata_stress.csv
```

On the real Linux NVIDIA machine, run the game through the launcher and save the boot line containing `[GL] vendor=... | renderer=...`. Use a separate output directory for every capture.

