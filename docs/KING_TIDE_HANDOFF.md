# KING TIDE — HANDOFF.md (Phase 6.4)

**Round:** R26 — OPERATION KING TIDE, the flooded-combat vertical-slice sprint,
delivered on top of the R25 settings/inventory/progression round.
**R27 continuation (2026-12-22):** the WaveField render port (§3.1 complete),
the §1.3 linger beat, the leak-flood source gate + the scroll-clip probe —
see `KING_TIDE_ROUND_REPORT_R27.md` and `R27_FOUR_GATE_AUDIT.md`. Battery:
**2330/0**.

## What shipped (all battery-pinned; KT numbers below are the R26 delta)

### R25 — the operator's live-session defect set (delivered first, 2288/0)
1. **Settings overload FIXED**: the camera feel/tp rows were registered TWICE
   since R18 — every camera row rendered double (the "settings UI is
   overloaded" report). Honest schema now 43 rows / 11 camera (the R21 pin of
   52/20-camera enshrined the inflation; corrected + re-pinned with a
   duplicate-reg guard that now throws at boot).
2. **Display settings apply FIXED**: `SettingsRegistry.applyDisplayFamily()`
   existed since R14B with ZERO production callers — fullscreen/resolution/
   refresh/monitor could never apply or persist in ANY host. The pipeline is
   now: rows → `DisplayService.stageFromRegistry()` → the 12-second KEEP/REVERT
   confirm → `applyDisplayFamily()` commit (+ `revertDisplayFamily()` on
   timeout). The RML settings screen gained the explicit APPLY DISPLAY MODE
   button; footer APPLY also offers the transaction when the family is staged.
3. **Slider steps FIXED**: `onSettingValue` used `Math.round` on EVERY slider —
   exposure/tpDistance/tpShoulder could never hold fractional values. Rows
   now carry real steps (0.05/0.1/0.02) and quantize to their own grid.
4. **Settings screen overflow FIXED (the RML host)**: the host pushed the raw
   OS dpi ratio and ignored `display.uiScale` — no cap, fixed 960x640 shells
   overflowed. `RmlUi.cappedDensity()` implements the R14B KitApp law
   (registry scale × OS dpi, capped so the shells always fit) and
   `display.uiScale` now drives BOTH hosts.
5. **Inventory icons FIXED (W-A)**: `buildIconIndex` only walked ItemRegistry
   — every dirt/stone/wood/canopy slot rendered an empty box. Blocks resolve
   now too (+ egg alias law): 361 ids → staged captured icons.
6. **The 12-second countdown** never ticked under the RML host (KitApp-only)
   — a ignored confirm modal kept the candidate forever. Fixed + the family
   rows revert with the window.
7. **Native shutdown crash FIXED (W-N)**: Main's exit path never called
   `RmlUi.shutdown()` — ~2200 live elements outlived the process and the
   `.so`'s static pool destructor walked freed parent chains at exit: the
   `[rml-bridge][WARN]` address-chain flood (one line per element) + the
   SIGSEGV. `bf.ui.Ui.shutdown()` now runs on the main GL thread before
   window destroy; the bridge got the ONE guarded full teardown
   (documents→pointers→`Rml::Shutdown()`, idempotent).
8. **W-C three-axis progression**: `bf.combat.WeaponInstance` (32-bit
   instance word, round-trip proven), the §5 math (finalDMG/finalPoise/
   finalStatus), the MK_MULT migration {1.00,1.30,1.60,1.90} (pin updated
   deliberately), the promotion contract (Mk.I+3 27.6 → Mk.II+0 31.2), the
   calibration-ladder fold (+0..+20 → 4 bands), the three live melee sites
   routed through the new multiplier.
9. **W-E element identity LUT**: `bf.combat.ElementLUT` — the §6 table
   byte-exact (incl. the two documented substitutions), capacitor conversion
   15/30/45% + buildup, single-source law battery-proven; the
   `u_refinementGlow` uniform (0.00/.33/.66/1.00) on the held-weapon draw
   only; the parry-chime rate law (1 + .04×rank) through the new AudioBus
   rate overload.
10. **W-D eco-harvest drops**: `data/flora_drops.json` (strata.flora_drops.v1,
    42 rows), `bf.game.FloraDrops` (warn-latch: unkeyed props latch ONCE,
    never silent, never crash), the break-path consumer (flora prop shape
    band + tree provenance → table row → deterministic drops), 28 ECO_HARVEST
    items + painted icons.
11. **W-B ladder lane**: `scripts/r25/obj_to_boxmodel.py` (OBJ→boxmodel:
    voxelize + greedy merge + palette + grammar; self-test PASS) + the
    manifest's honest `pending-asset` declarations. The 12 ladder + 3 head
    OBJ exports were NEVER DELIVERED to the workspace — no geometry invented.

### R26 — KING TIDE (the feel deltas, `KingTideChecks` battery)
12. **§1.1 hitstop law** — authored(40/85/105) × weight(.85/1.0/1.15/1.30) ×
    tier conditional, clamp 25–130 ms, tick-converted once; sweep secondaries
    0.6× and never extend the primary (wired branch + pinned function);
    particles + ambient FX now tick on REAL time through the hold (only pose
    freezes).
13. **§1.2 finisher tier** — `CameraFeedback.finisher()`: trauma 0.55,
    105 ms authored hold, deeper FOV pull; the finisher connect (3rd chain /
    charged) lands it. Accessibility contracts battery-proven (shake-0 still
    reads; the photosensitivity clamp touches roll+flash only).
14. **§1.4 dodge** — the R1-brief five-clip table pinned as data beside the
    live A4 canon (dash [100,300), roll [120,360) ms — playback-invariant by
    construction, asserted); weapon-weight cancel gates (rec+1/+3/+5) +
    surcharges (+0/+2/+4) pinned; buffer 3 ticks agrees.
15. **§1.5 parry data** — active .04–.20, whiff .30, riposte .20–.50 @3.0x
    (the live 3.0x agreement battery-proven), just-guard .06, boss
    posture-only 1.5×.
16. **§1.6 poise refinement** — +6%/rank ON the live hit path; the spec pool
    table pinned.
17. **§1.7 debug overlay** — the F3 row: `KT: hitstop Nt | trauma | poise |
    stam | IFRAME:lane | wave height`. The live tuning sliders ARE the
    `camera.feel*` settings rows.
18. **§3.1 the water signature** — `bf.water.WaveField`: N=8 Gerstner, hard
    cap Σs≤.85 (100 seeds), deep dispersion (the 20 m crest = 55.88 m/10 s
    check), Fenton–McKee shallow k at fixed ω0, float64 phase prewrap (the
    upload contract), the shared Taylor sin/cos (one source for shader +
    CPU), Newton buoyancy inversion (≤4 iters, <0.5 mm), CPU/GPU parity <1 mm
    over 10k points at t={0,10.25,3600,86400}, determinism. Main installs the
    world-seeded field at boot.
19. **P4 boss fairness audit** — every mob attack in attacks.json telegraphs
    ≥250 ms (0 violations); the majority ≥400 ms reaction-dodgeable — a
    battery gate now, so a future attack under the floor cannot merge.

## What was cut (the cut lines honored)

- **Planar reflection / underwater COULD (3.2/3.3)** — the R21 water shader
  stack already ships Fresnel/refraction/foam + the A1 underwater systems;
  not duplicated.
- **P2 animation runtime rework** — the R15/WO2 event system already owns
  ms-exact windows/cancels/chains with pinned batteries; the R26 audit found
  no honest gap worth destabilizing proven systems. Recorded in RECON.
- **P5 model authoring** — audit-only (the ladder OBJs undelivered; the
  converter + declarations shipped in W-B).
- **Wave shader re-port** — WaveField's phase set + shared trig are the
  upload contract; porting water.vert to consume them is a contained follow-up
  (the current R21 swell stays live until then — no double wave systems in
  the render path, CPU authority is additive for buoyancy/overlay/boats).

## Known issues (honest)

1. The dev `settings.json` in the repo carries a persisted
   `display.modeIdx=2` (fullscreen) from an old gate session — legit
   persisted state; the delta-based battery checks treat it as boot truth.
2. The Gerstner field is the CPU authority (buoyancy, overlay, boats);
   `water.vert` still renders the R21 swell — the two agree qualitatively
   (same amplitudes/frequencies class) but are not yet one evaluation.
3. ~~The rmlui/trees GL gates for THIS round: re-run scheduled~~ — BOTH RUN
   GREEN this round: rmlui 24/24 PASS, 0 GL errors, **0 [rml-bridge] WARN
   lines at exit, clean teardown lines fired** (the operator's error flood
   is dead); trees 36 PASS / 3 documented R23 fixed-vantage occlusion
   artifacts / 0 GL errors, clean exit (logs + captures shipped in
   evidence/r26-king-tide/).
4. The KT hitstop table is the SPEC's starting table — ordinary connects now
   read 1 tick (34–46 ms) vs the legacy fixed 2; the tuning worksheet rows in
   TUNING.md are the levers if the operator wants the longer read back.
5. An ABRUPT process death (display server killed under the process, an
   OOM kill) still bypasses the graceful teardown and can print the leak
   dump — no graceful-shutdown code can cover a hard kill; the R26 trees
   gate first reproduced this when its Xvfb was OOM-killed mid-run, which
   is how the hole was found and closed for every GLGate exit path.
   **R27 CLOSED THE RESIDUAL:** the dump is now gated at the SOURCE (the
   vendored RmlUi `ElementInstancer` destructor prints ONE summary line
   unless `STRATA_RML_LEAK_DUMP=1`) and the bridge's LogMessage hook
   aggregates any residual address-chain dump to one line. A hard kill can
   no longer flood the console — it can print at most ONE line per pool.

## The demo (P6.1 — the live game is the slice)

- Controls (the live Keybinds defaults): WASD move, Space jump/dodge-verb
  family, Shift sprint, LMB light attack, RMB heavy/interact, Q the Q-hold
  roll, E interact/dodge-right lane, F parry lane, F3 the KT debug readout,
  F4 the stats page. `/spawn mob husk` / `spawnBossById` for instant combat.
- The flooded combat read: the R21 water regions (knee/waist/trench tiers)
  + the KT wave row under the player on F3.

## Where every lever lives

- `bf/combat/KingTide.java` — the master sheet (all tables + pure laws)
- `bf/water/WaveField.java` — the wave authority (+ `uploadSet` — the GPU
  contract; ONE evaluation since R27: buoyancy, overlay AND water.vert)
- `bf/gfx/CameraFeedback.java` — the trauma channels (+ finisher)
- `bf/gfx/Particles.java` — `chips()` (the §1.3 directional linger, R27)
- `bf/debug/KingTideChecks.java` — every contract above, pinned (R27: 2325
  + the 3 wave-port pins + the 2 linger pins = 2330)
- `docs/KING_TIDE_TUNING.md` — the worksheet (what to pull when it feels wrong)
- `docs/KING_TIDE_RECON.md` — the stack map + the adapt decisions
- `docs/R27_FOUR_GATE_AUDIT.md` — the AUTHORED→SHIPPED→VISIBLE audit
- `docs/KING_TIDE_ROUND_REPORT_R27.md` — the continuation round report
