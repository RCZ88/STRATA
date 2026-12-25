# STRATA — R33 Continuation Plan (say "continue" to advance)

Status after the R33 round: **the LAMPWORK UI system v2 implemented and
pinned (HeadlessTest 2514/0) + gate-proven at 1280x720 / 1920x1080 /
800x600**, the R32 continuation Ticket 4 (relight coalescing) done and
its relight_dropped metric live. The overlay ZIP ships every changed +
new file. The markdown specs still hold far more than any one round
can absorb; the dependency-ordered queue below carries forward.

## DONE in R33 (this round)
- [x] The operator's two UI mockups implemented AS the game's UI
      system: v2 "LAMPWORK" token set (bone/lamp/brass/current/danger),
      Marcellus bundled + registered at the 400-only law, the notched
      riveted panel atlas repaint from the SAME tokens into the frozen
      sprite map, the v3 slot-selection glow (baked wash + live
      box-shadow), the lamp hover wash, the strata rail + left scrim +
      wordmark motifs, the v3 HUD palette, the segmeter + flow
      keyframes, the "Reduce interface motion" accessibility row
      (44-row schema), all with the 15-document binding census green.
- [x] Continuation 1, Ticket 4: relight coalescing (one queued revisit
      per cell) + the relight_dropped World counter wired into the
      bench CSV column.
- [x] The 300 s stress bench with the R32 instrumentation recorded.

## NEXT — say "continue" and work proceeds in this order:

### Continuation 1 (remainder) — Performance P1
- Ticket 3: eliminate `Long.valueOf` boxing in the remaining hot loops
  (electrical ticks, chunk drain bookkeeping, flora decorate) with
  primitive collections. Acceptance: JFR shows Long.valueOf
  allocations down >= 80% in the bench window; HeadlessTest +
  KitBudgetProbe green.
- Ticket 6: pooled SaveManager snapshots + batched SQLite WAL
  transactions review (busy_timeout=5000 + synchronous=NORMAL already
  in place since R32; verify the writer_drain probe under the new
  coalescing load).

### Continuation 2 — Ticket 5 (GI upload bandwidth) + mesh upload budget
- Dirty-subregion GI/voxel uploads (16x16x16 sections via
  glTexSubImage3D) with a 2 MB/frame budget; acceptance:
  gi_upload_bytes P95 down >= 75%, no visual GI seams on chunk borders
  (the R33 gate captures become the before shots).
- Drain MeshReadyQueue under <= 2.0 ms/frame budget (the R21 1.25 ms/3
  cap review — measure whether the coalesced relight headroom allows
  the mesh drain to grow).

### Continuation 3 — REVIEW_TASK_TODO R32 (the render-interpolation spine)
- bf.core.RingQueues (SPSC/MPSC, VarHandle acquire/release)
- bf.core.FramePacket (triple-buffered SoA snapshot + atomic flip)
- bf.core.JobSystem (3-priority work-stealing, W=clamp(cores-2,2,8))
- bf.gfx.PersistentBufferRing (glNamedBufferStorage 3-slice + glFenceSync)
- Main loop split: 20 TPS accumulator + alpha interpolation; TAA
  velocity from interpolated matrices; cameraHistoryReset flush.
- Gates: 2048-chunk dirty-storm bench >= 600 chunks/s, p99.9 <= 16.5 ms,
  determinism CRC32 match, JFR alloc < 20 MB/s.

### Continuation 4 — R34 (Hybrid HSM, SpringBoneBank, CameraRig unification)
Per REVIEW_TASK_TODO 3.2/3.3: the 4-layer quaternion stack, sync
groups, half-open event sweep, 120 Hz SoA springs with Tier 0/1/2, the
reconciled camera (5.0 m default, +0.62 shoulder, 5-ray DDA,
thin-pillar dither, half-life damping), fix the 17 boss clip bone
names (the standing asset backlog).

### Continuation 5 — R35 (combat alignment + weapon ribbon + 3-beat impact)
R1 dodge/cancel/ledge live, sub-tick render-clock hitstop,
CombatDirector attacker tokens, TTK band pass (124 -> 0 out-of-band),
zero-alloc Catmull-Rom WeaponRibbonPool, ImpactBundle +/-16 ms sync.

### Continuation 6 — R36 (4-layer SFX engine) then Continuation 7 (R37 rendering polish)
Transient/Body/Texture/Tail containers, crowd-run aggregator,
underwater LPF + interior tails; then Castano alpha-coverage + RMS
roughness mip baker, 64-bin eye adaptation, Karis bloom, shoreline
fade skirt, Brief D vegetation LOD 1/2 + SplitMix64 validator.

## Standing invariants every continuation must keep
- HeadlessTest >= 2514/0 (grows each round, never shrinks; the R33
  census + palette-purge pins guard the v2 theme).
- GLGate battery green at 1280x720/1920x1080/800x600; the rmlui action
  bindings intact (the GLGate click/value-chain probes).
- NO BLUR: GL_NEAREST magnification on all world/UI textures (the
  sampler-proof line must always read `mag=9728(ok)` in CRISP); no
  overlay ever ships the user's settings.json.
- No lag: zero allocation in hot paths; every shader edit copied to
  build/classes/shaders/ before GL tests (Shadow Shader Law); the
  reduced-motion row's edge-gated push pattern is the law for any new
  per-frame model write.
- The R32 settings-overflow law stays byte-identical through every
  gen_design.py regeneration (pinned by the r33 ui C1 battery check).
- Single overlay ZIP with ALL changed + new files at the end of each
  round; the recycle-prune repair path (R29 chunk join -> diff ->
  restore -> recompile -> battery) is MANDATORY after any sandbox
  recycle before trusting the tree.
