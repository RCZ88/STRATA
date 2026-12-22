# STRATA R27 — KING TIDE CONTINUATION ROUND REPORT

**Date:** 2026-12-22. **Entry state:** the R26 working tree as left by the
recycle (damaged — see below). **Exit state:** HeadlessTest **2330 / 0**
(was 2325/0 at the R26 delivery; +5 R27 pins), rmlui GL gate green with the
new scroll probe, both leak-flood gates closed at the source.

**Mission order (the operator's):** complete the five standing bug reports,
continue the previous requests (the four-gate audit), and implement the
King Tide items that make the most sense first — never leave a phase
half-broken. Everything below follows that order.

## 0. The recycle repair (the precondition for everything)

The tree did NOT match the delivered R26 release: `javac` failed with 48
errors on arrival. 11 files were pruned and 10 rolled back by the sandbox
recycle (`ErrorLedger`, `NatureShowcase`, `R20NatureChecks`, `TpLandmarkProbe`,
`SfxV2`, `NatureFx`, 4 flora boxmodels, `sfx/`, `vfx/`, `structures/retired/`,
plus pre-R20 `Synth/FloraMesh/Particles/CommandDispatcher/WorldGen/RegionFlora`
and 4 manifests). **Fix:** joined the 30 delivered R26 chunks
(`STRATA_R26_KING_TIDE_LATEST.zip`, sha256 `d3e5a1df…` verified against
SHA256SUMS), diffed `src/` vs the tree, restored every pruned/rolled file.
After restore: `diff -rq` clean, full recompile clean, **battery 2325/0
exactly as the R26 report documented**. The libs (`lib/*.jar`) were also
re-extracted from the R14 PART1 backup and the Temurin 21 JDK re-fetched.

## 1. The five standing bug reports — verified + hardened

Each was fixed by R25/R26; this round VERIFIED the fix against the live tree
and closed the residual gaps (the four-gate audit in
`docs/R27_FOUR_GATE_AUDIT.md` carries the full per-gate evidence):

| # | The report | Status at R27 entry | R27 action |
|---|---|---|---|
| A | "st-scroll doesn't clip; scrolled-away content still renders" | RCSS `overflow:auto` + per-axis overflow legal in RmlUi 6.0; the R25 cappedDensity fix stopped the shell overflow; no live clip probe existed | **Added the scroll-clip probe to the rmlui gate** (mouse-park + 24 native wheel ticks + `scrollTop` telemetry in the bridge dump + a `r27_settings_scrolled` capture + a PASS/FAIL on scrollTop actually moving). nDebugScrollInfo now also reports `scrollTop` |
| B | "aspect ratio, fullscreen, FPS… nothing applies" | frameCap pacer + vsync live in Main's frame loop; display family staged → 12s KEEP/REVERT → `glfwSetWindowMonitor`; uiScale drives BOTH hosts | verified the full chain end-to-end; no gap found; documented in the audit |
| C | "inventory items don't load; no hotbar view" | Stage-3A boot schema binds 121 slots BEFORE documents load; `buildIconIndex` resolves blocks + egg aliases (**361 ids**, gate-proven) | verified via the gate's hotbar(9)/pack(36) bindings + the icon-index boot line |
| D | "ground/wood/natural blocks turn transparent on touch (older hashing/parsing?)" | **Root-caused:** the pre-R25 icon index walked ItemRegistry only → every dirt/stone/wood/canopy slot was an EMPTY BOX ("transparent on touch" in the inventory); the atlas itself is proven healthy (new `R27AtlasAlpha` forensic: every ground/wood/natural tile FULLY OPAQUE; the cutout set is exactly the intended flora/leaves/glass class; every tree material resolves to a real baked block — `R27TreeMaterials` probe) | verified with the atlas probe + the tree-material resolution table + VLM reads of the R26 world/tree captures (no missing-texture blocks) |
| E | "~100k [rml-bridge][WARN] lines, one per DOM element with full ancestor chain" | R25 shipped the graceful teardown (0 WARN at gate exit) — but the flood source, RmlUi's own static `ElementInstancer` destructor, still fires on ANY exit path that missed the teardown (abrupt kills, alt exit lanes) | **Killed at the source (2 layers):** (1) the vendored RmlUi `ElementInstancer.cpp` leak dump is now gated behind `STRATA_RML_LEAK_DUMP=1` — the default prints ONE summary line with the count + diagnosis; (2) the bridge's `LogMessage` hook aggregates any residual address-chain dump into a single line. `.so` rebuilt (librmlui.a + bridge) |

## 2. KING TIDE §3.1 completed — the WaveField port (the signature system)

The R26 handoff's honest gap ("the Gerstner field is the CPU authority;
water.vert still renders the R21 swell — two wave systems") is CLOSED. The
render path now consumes the CPU authority's own wave set — **one
evaluation** for the visible surface, the buoyancy/boats and the F3 overlay:

- `WaveField.uploadSet(tSec)` — the reusable float32 upload set (Law 7: zero
  per-frame heap), published after the float64 phase prewrap, once per
  instant; time base `dayTime * 86400` — identical to the F3 overlay's.
- `water.vert` — the same 8-wave Gerstner sum with the SAME shared Taylor
  sin/cos (one source), reading the uploaded PREWRAPPED `uWfPhase[8]` (the
  shader never multiplies omega*t — the t=86400 precision hole is
  structurally impossible); the analytic dY/dXZ slopes ride out per-vertex.
- `water.frag` — folds the field's analytic slope into the horizontal-face
  normal (spec: normal from analytic tangents), clamped so a crest alignment
  can never tip the normal below the surface.
- `Renderer` — uploads the set per frame beside the existing `uWaveAmp` gate
  (the settings row + `BF_WATER_WAVES_OFF` still govern the whole surface);
  `uWfMaster` stays 0 when no field is installed (headless/probes).
- Mesh safety preserved: vertical-only displacement (the R21 crack law —
  pure function of x,z; shared quads compute identical values), region curl
  + churn identity untouched (Stage-3A gates still pass).
- **Battery-pinned** (3 new checks): the shader consumes the uploaded set
  with no omega*t; the frag folds the slope; the Renderer uploads on the
  overlay's base.

## 3. KING TIDE §1.3 — the hit-feedback linger beat (the missing third beat)

The audit found flash + core + material-coloured linger already live
(CameraFeedback flash 0.85–1.0, per-connect burst, 0.7–1.2 s chips), but the
spec's own ruling — "linger must encode direction/material … heavy ≥600 ms
with BOUNCING directional debris" — was only half-met (isotropic chips, no
bounce). Added:

- `Particles.chips(world, x, y, z, materialId, nx, ny, nz, count, heavy)` —
  material-coloured chips launched AWAY FROM THE IMPACT NORMAL (0.70
  normal-biased + 0.30 isotropic, the trauma translation split), heavy
  connects get speed 2.6 + life up to 1.3 s.
- The heavy FLOOR BOUNCE: restitution 0.42 on floor contact (1–2 readable
  hops) — `P.bounce` + the bounce branch in the update tick.
- Wired on the melee connect path (`applyMeleeHit`): direction =
  attacker-eye → impact-point, heavy class = maul/finisher/crit poise —
  beside the unchanged burst. **Battery-pinned** (2 new checks).

## Gates (the evidence protocol)

- **HeadlessTest: 2330 passed / 0 failed** (2325 R26 + 5 R27 pins: 3 wave
  port + 2 hit feedback). Run in the canonical scratch (saves-guarded,
  blockforge/src/scripts symlinks).
- **The rmlui GL gate (the settled run, `evidence/r27/glgate_rmlui_r27_settled.log`):**
  **27 PASS / 0 FAIL / 0 GL errors**, including the new R27 scroll-clip
  probe: **scrollTop 0 → 499** (the full run to the list's bottom,
  max = scrollH 1061 − clientH 562), the live styled scrollbar (vis=1,
  thumb 8×295), and the settled capture's pixel forensics
  (`scripts/r27/clip_forensics2.py`): row text ends at **y 658 — INSIDE the
  scroller** (bottom edge ≈ 666), **0 bright pixels** in the strip below
  the scroller inside the shell, **0 bright pixels** below the shell —
  scrolled-away rows are clipped exactly as the operator demanded. (The
  pre-scroll capture's 112 below-shell bright pixels are the transient
  toast slot, x 320..480 — an overlay, not scroll content.)
  **0 `[rml-bridge][WARN]` lines** in both gate runs; the clean teardown
  lines fired; `GLGATE_EXIT=0`.
- The llvmpipe honesty note stands: real-GPU frame-rate/visual claims need
  the operator's machine; the wave port's parity is battery-carried
  (CPU float64 vs float32 < 1 mm at t = {0, 10.25, 3600, 86400} s).

## What shipped where (file manifest)

- `native/deps/RmlUi-6.0/Source/Core/ElementInstancer.cpp` — leak-dump env
  gate (+ `<cstdlib>`), rebuilt into `librmlui.a`
- `native/rmlui_bridge.cpp` — LogMessage aggregation + `scrollTop` in the
  STAGE-3B dump; `.so` rebuilt (twice, `lib/native/libstrata_rml.so`)
- `src/main/java/bf/water/WaveField.java` — `UploadSet` + `uploadSet()`
- `src/main/java/bf/gfx/Shader.java` — `set1fv` / `set2fv` array uploads
- `src/main/java/bf/gfx/Renderer.java` — the per-frame WaveField upload
- `src/main/resources/shaders/water.vert` + `water.frag` — the Gerstner
  port (shadow-copied into `build/classes/shaders/`, the classpath law)
- `src/main/java/bf/gfx/Particles.java` — `chips()` + the bounce
- `src/main/java/bf/game/InputController.java` — the connect-path wiring
- `src/main/java/bf/debug/KingTideChecks.java` — 5 new pins
- `src/main/java/bf/debug/GLGate.java` — the R27 scroll-clip probe
- `src/main/java/bf/debug/R27AtlasAlpha.java`, `R27TreeMaterials.java` —
  the forensic probes (kept, headless-runnable, documented in the audit)
- `docs/R27_FOUR_GATE_AUDIT.md` — the four-gate audit (the carry-over
  request), `docs/KING_TIDE_ROUND_REPORT_R27.md` (this file),
  `docs/KING_TIDE_HANDOFF.md` + `KING_TIDE_TUNING.md` updated
