# w4_fx_fix.md — the two broken fx consumer hops (W4, VERIFY & COMPLETE round)

## ROOT CAUSE (verified by the chain audit, w4_chains_report.md)
- HOP 1 (player lane) — AnimRuntime.java:457-459 (pre-fix): the DefaultSink
  fetched the event's authored fx name into a local and DROPPED it, spawning a
  generic material-39 burst at entity center+1 whatever the clip asked for.
- HOP 2 (mob lane) — BoxmodelMob.java:160-165 (pre-fix): the event dispatch
  had NO "fx" branch at all; 116/141 corpus fx events spawned nothing;
  Valkor read no clip events (Valkor.java:299-346).
- The fx recipe bank (DesignBridge.Model.fx) was parsed since R15 and never
  consumed by any lane.

## THE FIX
- AnimRuntime: a shared static resolver `resolveFx(bridge, modelKey, fxName,
  event, ex, ey, ez, yawDeg, posScale, pose, out, scratch)` + reused
  `FxSpawn` descriptor + `spawnResolvedFx(particles, world, spawn)`.
  - ANCHOR: the EVENT's own socket (bone fallback) resolved through the same
    `socketWorldInto` the held-item grip uses; pose evaluated AT the fire
    instant into a reused buffer (cleared once per action instance).
  - RECIPE: the model's fx bank drives count/color/color2/size/life/kind
    (hexes parsed ONCE per (model, fx) into a static latch - Law 7).
  - NO recipe + NO resolvable anchor = today's exact generic burst (never
    lost). Kinds shipped: flash/aura/muzzle, ring, smoke, spark, debris,
    and trail/beam emit a dense short-lived socket-anchored cluster (the
    RIBBON geometry system is DEFERRED by design - a half-built ribbon would
    be worse than none).
  - The player-lane state gate became the particles gate it always implied.
- BoxmodelMob: the missing "fx" branch + queueFx (symmetric to the sfx
  branch), spawning live through the renderer's particle system on the
  render thread; headless, the resolved request rides the pendingFx*
  mailbox so the battery can pin it.
- Law 7 audit of the new path: reused FxSpawn + double[3] scratch per
  consumer, zero string work per event (names latched by the parse), one
  socket resolve per anchored event (the same resolver the grip pays per
  frame). Matches the existing Math.random usage of the particle lane.

## VERIFICATION
- compile: 270 files, 0 errors.
- battery at land time: 2416 passed / 0 failed (+8 new pins):
  r28 w4fx: player recipe (dodge_puff 8 smoke), socket-anchored spawn
  (not center+1), recipe color latch (#8c8982), no-recipe generic law kept,
  mob lane consumes authored fx (furnace_soot 22, #171b20), mob bone anchor,
  named-no-recipe generic law, fx exactly-once at 1x + 2x (8 per fire, stop
  kills the rest).
- G9 triple: 2449/0 x3 on the final tree.

## DEFERRED (explicit, in BLOCKED-adjacent notes)
- The swing TRAIL as ribbon geometry (Catmull-Rom strip socket_hilt ->
  socket_tip, the spec's VFX layer 1) — NOT BUILT; every authored trail fx
  EVENT is visible and correctly anchored instead.
- Player-lane per-loop event re-arm (mob lane has it; player clips are
  once-per-action by design today - masked, not broken).
