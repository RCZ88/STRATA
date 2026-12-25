# STRATA — R32 Continuation Plan (say "continue" to advance)

Status after the R32 round: **all four reported regressions fixed, test-pinned
(HeadlessTest 2486/0) and gate-proven (GLGate 1280x720 + 1920x1080 + 800x600,
exit 0, sampler-proof live)**. The overlay ZIP ships every changed + new file.

The markdown specs (WAVE_INSTRUCTIONS.md, REVIEW_TASK_TODO.md R32→R36,
PERFORMANCE_imrpov.md) contain far more than one round can absorb. Below is
the dependency-ordered queue. Each block is one "continue" command's worth of
work and ships a runnable, verified state. Nothing from the specs is dropped;
it is sequenced.

## DONE in R32 (this round)
- [x] Regression A (texture blur): runtime sampler-proof diagnostic (DSA
      read-back after every upload + live change), POM default aligned to the
      settings row, overlay excludes the user's settings.json.
- [x] Regression B (settings UI overflow): viewport-bounded shell, wrap laws,
      scroll containment — all handler bindings preserved (invariant battery).
- [x] Regression C (white icons): empty-slot presentation, _missing.png
      diagnostic fallback, per-broken-asset stderr line, 10-check headless
      battery.
- [x] Regression D (water): full per-body eligibility mask (FLAT / RIPPLING /
      FLOWING / SWELL / BREAKING), 9→11-float liquid layout, corner crack law,
      masked CPU/GPU single-evaluation contract, conditional foam, 23-check
      battery. Bonus: fixed the one-publish-stale WaveField phases bug.
- [x] PERFORMANCE doc §7 (Ticket 1): PerfEvents (JFR), GlTimerRing,
      GlDebugHook, BenchCsvWriter + BenchMode wiring.

## NEXT — say "continue" and work proceeds in this order:

### Continuation 1 — Performance P1 (the confirmed bottlenecks, measured first)
- Ticket 3: eliminate `Long.valueOf` boxing in the hot loops (relight queue,
  FluidSystem, electrical ticks, chunk drain, flora decorate) with primitive
  collections. Acceptance: JFR shows Long.valueOf allocations down ≥ 80%,
  HeadlessTest + KitBudgetProbe green.
- Ticket 4: relight queue coalescing (dedup set + near/far priority + chunk-
  level dirty fallback). Acceptance: relight_dropped == 0 in the battery run.
- Ticket 6: time-budget ChunkManager.drainFinished (1.5 ms/frame) + pooled
  SaveManager snapshots + batched SQLite WAL transactions
  (busy_timeout=5000, synchronous=NORMAL).
- Run the 300 s stress bench with the new instrumentation (bench_frames.csv)
  and record the before/after columns as evidence.

### Continuation 2 — Ticket 5 (GI upload bandwidth) + mesh upload budget
- Dirty-subregion GI/voxel uploads (16x16x16 sections via glTexSubImage3D)
  with a 2 MB/frame budget; acceptance: gi_upload_bytes P95 down ≥ 75%,
  no visual GI seams on chunk borders.
- Drain MeshReadyQueue under ≤ 2.0 ms/frame budget.

### Continuation 3 — REVIEW_TASK_TODO R32 (the render-interpolation spine)
- bf.core.RingQueues (SPSC/MPSC, VarHandle acquire/release)
- bf.core.FramePacket (triple-buffered SoA snapshot + atomic flip)
- bf.core.JobSystem (3-priority work-stealing, W=clamp(cores-2,2,8))
- bf.gfx.PersistentBufferRing (glNamedBufferStorage 3-slice + glFenceSync)
- Main loop split: 20 TPS accumulator + alpha interpolation; TAA velocity
  from interpolated matrices; cameraHistoryReset flush.
- Gates: 2048-chunk dirty-storm bench ≥ 600 chunks/s, p99.9 ≤ 16.5 ms,
  determinism CRC32 match, JFR alloc < 20 MB/s.

### Continuation 4 — R33 (Hybrid HSM, SpringBoneBank, CameraRig unification)
Per REVIEW_TASK_TODO §3.2/§3.3: the 4-layer quaternion stack, sync groups,
half-open event sweep, 120 Hz SoA springs with Tier 0/1/2, the reconciled
camera (5.0 m default, +0.62 shoulder, 5-ray DDA, thin-pillar dither,
half-life damping), fix the 17 boss clip bone names.

### Continuation 5 — R34 (combat alignment + weapon ribbon + 3-beat impact)
R1 dodge/cancel/ledge live, sub-tick render-clock hitstop, CombatDirector
attacker tokens, TTK band pass (124 → 0 out-of-band), zero-alloc Catmull-Rom
WeaponRibbonPool, ImpactBundle ±16 ms sync.

### Continuation 6 — R35 (4-layer SFX engine)
Transient/Body/Texture/Tail containers, container-level variance, shuffled
bags, concurrency caps + cooldowns, crowd-run aggregator, render-frame
footstep sync with 0.30 m foot-bone raycasts, underwater LPF + interior tails.

### Continuation 7 — R36 (rendering polish)
Castaño alpha-coverage + RMS roughness mip baker, 64-bin trimmed eye
adaptation, Karis bloom, water shoreline fade skirt + invisible buoyancy
layer, Brief D vegetation LOD 1/2 + SplitMix64 validator.

## Standing invariants every continuation must keep
- HeadlessTest ≥ 2486/0 (grows each round, never shrinks).
- GLGate battery green at 1280x720/1920x1080/800x600; RmlUi action bindings
  intact (the GLGate click/value-chain probes).
- NO BLUR: GL_NEAREST magnification on all world/UI textures (the
  sampler-proof line must always read `mag=9728(ok)` in CRISP).
- No lag: zero allocation in hot paths; every shader edit copied to
  build/classes/shaders/ before GL tests (Shadow Shader Law).
- Single overlay ZIP with ALL changed + new files at the end of each round.
