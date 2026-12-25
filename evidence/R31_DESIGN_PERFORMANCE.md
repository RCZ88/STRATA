# R31 PERFORMANCE ENGINEERING DESIGN — the system that keeps STRATA fast

    Round:      R31
    Status:     DESIGN DOCUMENT (the operator's directive: "engineer the
                system that allows the game to not lag". This documents the
                laws, the existing enforcement machinery with file:line,
                and the R31 additions.)
    Hard laws:  (1) NO LAG — no change may introduce a frame-time
                regression. (2) NO BLUR — no change may soften a texture.

---

## 1. THE FRAME BUDGET CONTRACT

At 60 Hz the frame has **16.6 ms**. Measured software-GL gate baseline
(fps~10 on llvmpipe, simTickMs~2.1) is the regression reference; on real
hardware the budget is the same law. Distribution:

| Slice | Owner | Law |
|---|---|---|
| simulation tick | world/mobs/machines | ~2 ms (measured simTickMs 2.1) |
| UI bind pass | Screens.bindFrame | ~0 ms when idle (signature-gated) |
| UI model push | RmlUi.pushModel | ~0 ms when unchanged (revision-gated) |
| world render | Renderer | the rest; NEAREST sampling, no per-frame re-upload |
| save | NEVER in frame | all disk I/O on the strata-save thread |

**The prime directive: nothing that touches disk, allocates unboundedly,
or scans the world may run on the render thread.** Every mechanism below
exists because a specific past failure broke this law (each carries its
round number in the source comments).

## 2. THE EIGHT GUARDRAILS (existing, load-bearing, with citations)

1. **Signature-gated binds.** Every screen bind rebuilds lists ONLY when a
   cheap signature string changes (inventory: invSignature =
   45 slots' id x count : durability + search + selection + chip,
   Screens.java:147-157, 336-369; crafting same pattern at 758-763).
   Idle screen -> one string compare. LAW for any new bind.
2. **Revision-gated push.** KitDocument.MODEL counts actual changes;
   pushModel iterates only when the revision moved (RmlUi.java:794-831),
   and every individual path diff-checks against the last pushed value
   before crossing JNI (pushText/pushNum:837-849). An unchanged frame
   crosses the JNI boundary ZERO times for data.
3. **No per-frame world scans from UI.** Proximity features cache:
   the lathe scan caches 400ms (Screens.java:441-451); the pattern is
   the law for any future "is there X near me" feature.
4. **Off-thread persistence (the R21 frame-drop fix).** Autosave =
   snapshot memcpy (<=16 chunk images, 128KB each) on the frame thread,
   then EVERYTHING (deflate level 4, fsync, commit) happens on the
   dedicated "strata-save" daemon thread (SaveManager.java:938-1015).
   Single-writer coalescing via writerBusy CAS (941) — no queue pileup.
5. **Budgeted sync fallback.** If the async writer is unavailable,
   saveAllBudgeted (781-829) writes at most maxChunks per call, caller
   retries 2s later — a multi-hundred-ms hitch can never come back.
6. **GC pause visibility.** GcMonitor (R14 E1) accumulates REAL GC pause
   durations from the GC notification listener (allocation-free reads,
   one AtomicLong window) — F3 shows pause ms; regressions are visible,
   not vibes.
7. **Worldgen memoization (the R14B fix).** Pure functions of
   (seed,cx,cz) — owner-pass placement, strata passes — are memoized with
   capped wholesale-clear caches; per-chunk worldgen math runs once per
   session, not per decorate call.
8. **Static-bake over dynamic assembly (the ENG-T1 law).** Kit cells are
   baked per chunk; the budget probe proves headroom (KitBudgetProbe,
   seed 1337 / radius 8: 16,562 cells vs a 524,288-float budget — dropped
   16,085 are individually accounted, never silently skipped).

## 3. THE INPUT PATH COSTS WHAT A COMPARISON COSTS

InputController routes window callbacks to at most one consumer; the
scaled-mouse correction is 2 float multiplies (updateUiScale:351-359);
hotkeys are one switch on the key code (workspaceHotkey:305-335). R31's
number-key placement slots into the EXISTING switch — no new listener, no
new allocation, zero cost when unpressed.

## 4. THE TEXTURE SHARPNESS LAW (no blur)

1. World/UI atlases are GL_TEXTURE_2D_ARRAY sampled NEAREST/NEAREST
   (Renderer.java:609-610, GL constants 9728). This is the voxel crisp
   contract; anything that changes sampler state to LINEAR for gameplay
   textures is a regression.
2. UI geometry is dp-integer on the slot grid; icons never receive
   fractional CSS scaling (the density law caps uiScale so panels fit,
   they do not resample icons).
3. Mipmaps/settings rows that alter rendering quality are registry-gated
   and default-preserving; no R31 change touches them.
4. The GLGate battery's visual captures at 3 resolutions are diffed
   against the R29/R30 captures — a blur regression would show as a
   capture diff and FAIL the gate.

## 5. WHAT R31 ADDS (and why each is free)

| Addition | Cost analysis |
|---|---|
| PlayerInventory.sortPack | O(36 log 36) on the SORT PACK CLICK only; no timers, no per-frame work; signature gate relayouts exactly once |
| 1-9 held placement | one switch case in the existing workspaceHotkey dispatch; event-driven only |
| Atomic settings write | one extra Files.move per settings CHANGE (user-paced, sub-ms) — never per-frame |
| Codex topic tooltips | hover-event driven; zero cost unhovered |
| Version stamp R31 | constant |

**Explicit non-additions (kept out on purpose):** no per-frame tweening,
no scroll shadows, no polling timers, no per-frame texture re-uploads,
no new listeners on the render loop.

## 6. HOW A CHANGE PROVES IT DID NOT REGRESS (the gate)

1. compile + HeadlessTest full battery (2449+ checks) — logic invariants.
2. PersistenceProbe in fresh temp cwds — persistence contracts.
3. GLGate at 1280x720, 1920x1080, 1024x768 with captures — real-window UI
   proofs; frame pacing recorded in the run logs (llvmpipe fps + simTickMs
   compared against the R30 baseline runs).
4. KitBudgetProbe (seed 1337) — the ENG-T1 statics budget stays PASS.
5. Capture diff vs the R30 captures — visual identity where nothing
   should change (no blur, no layout drift).

A change that cannot show these five green does not ship.

## 7. OPERATOR REDLINES (verbatim, standing)

- DO NOT MAKE THE GAME LAGGY AGAIN — every R31 change is event-driven or
  change-gated; nothing new runs per frame.
- DO NOT MAKE THE TEXTURE BLURRY AGAIN — no sampler state, no mip level,
  no icon rescale was touched; capture diff proves it.
