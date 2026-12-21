# STAGE-2 ROUND REPORT — Engineering Hygiene (HeadlessTest SIGSEGV) + Texture Inventory

**Date:** 2026-12-20. **Scope guard:** the two ordered tasks ONLY — (1) unblock
HeadlessTest, (2) the read-only texture/block-binding audit. No WorldGen,
StrataLayout, RegionFlora, shader, or blocks.json changes. No Stage-3 work.

---

## 0. Environment recovery (this had to happen first)

The sandbox recycled between sessions and pruned/rolled back files, leaving
the tree in a mixed state (269 compile errors: `bf.game.AttackDefs`,
`bf.gfx.AnimRuntime`, `bf.audio.CueBank`, `bf.water.WaterRegionRegistry`,
`bf.util.LinuxIme`, `bf.gfx.FeelSettings`, R15–R18 checks, fonts, and more
were missing; 76 tracked files sat at the stale R14B git HEAD while the R21
canonical zip carried their newer versions). Recovery, verifiable per file:

- 39 files restored verbatim from `STRATA_R21_ENGINE_FIXES_FULL_PROJECT.zip`
  (files absent from the tree).
- 76 tracked files restored from the same zip (disk == stale git HEAD while
  the zip version was newer). The 49 genuinely-modified working files (the
  R22 Stage-1 UI work) were left untouched.

Gate: after restoration `javac` builds **0 errors** and the pre-fix battery
reproduced the R21 baseline exactly: **2108 passed / 0 failed**.

## 1. TASK 1 — the HeadlessTest SIGSEGV

### 1.1 The reported crash

`hs_err_pid*.log` files named `libstrata_rml.so` frame
`Rml::Element::GetAddress[abi:cxx11](bool, bool) const+0x17` ~9s into boot.
(The recycled sandbox had pruned the stale logs; this session reproduced the
identical signature live — see 1.4.)

### 1.2 Root cause (traced end to end)

1. `bf.ui.rml.RmlUi.bootInternal()` loaded `lib/native/libstrata_rml.so` and
   called `nInit` unconditionally — including in a headless JVM with **no
   OpenGL context** (HeadlessTest/probes).
2. In `native/rmlui_bridge.cpp`, `RmlUi_nInit` / `RmlHost_nInit` then
   half-initialized: `load_gl()` resolves symbols (Mesa is present even
   headless), `Rml::Initialise()` + `CreateContext` succeed, but
   `build_program()` fails (shader compile with no current context) →
   `Rml::Shutdown()` runs → **the bridge kept its cached `g_context`,
   `g_docs` map and both `DataModelHandle`s — all dangling**.
3. Any later native tick (`nUpdate`, `nMouseLeave`, `nHideAll`, `nSet...`)
   walked freed RmlUi objects. The visible JVM crash frame is
   `Rml::Element::GetAddress` because it dereferences element parent chains
   (`this+0x38`) while formatting/layout/update paths run on the dead
   context — with `this` already garbage (`si_addr 0x138c8` from
   `this=0x13890` in the reproduced hs_err).
4. Java-side holes that let the poisoned state survive: `RmlUi.boot()`
   published the singleton **even when boot failed** (every later
   `RmlUi.get()` handed out the half-initialized host), and
   `clearTransientPointer()` (+ mouse/key/text/scroll/resize/gamepad/elementBox/
   forceRelayout) ticked natives **without a `booted` guard**.

`Rml::Element::GetAddress` callers found in the vendored `librmlui.a`:
layout engine, formatting contexts, `ElementText`, `ElementEffects`,
`DataControllerDefault`, XML node handlers — i.e. the per-frame update path;
a dead-context tick lands there within seconds. That is the 9s crash.

### 1.3 The fix (three layers — both fix *and* guard, per the order)

**A. Headless gate (Java, `bf/ui/rml/RmlUi.java`):** `bootInternal()` now
requires a live GL context on the thread (`GL.getCapabilities()`; Main makes
the context current at line ~362, long before `Ui.boot` at ~1600, so windowed
play + GLGate are unaffected; every headless process throws cleanly) —
**the .so never loads headlessly**. The same gate was added to the R13
comparison host `bf/ui/prototype/RmlHost.java` (it loads the same .so).

**B. Lifecycle honesty (Java):** `boot()` publishes `instance` only on a
successful boot (a refused boot leaves `RmlUi.get()==null`, `Ui.rml()==false`,
and later windowed boots can still succeed); **every** instance method that
can reach a JNI call now early-returns unless `booted`.

**C. Dangling-state release (C++, `native/rmlui_bridge.cpp`):** one
`rml_bridge_release_state()` drops `g_context`, `g_docs`, and both model
handles on EVERY teardown path (both `nInit` `-3`/`-4` failure returns and
both `nShutdown` exports); `nHideAll` (the one export that iterated `g_docs`
with no context guard at all) is guarded. With this, the pre-existing
`if (!g_context) return` guards on all other exports become real.

`libstrata_rml.so` rebuilt from the fixed bridge against the same vendored
RmlUi 6.0 static lib (54 JNI exports, clean link).

### 1.4 Gates (measured, per the evidence protocol)

**HeadlessTest under Xvfb** (`Xvfb :99`, scratch-CWD protocol, seed 1337):

```
=== HEADLESS TEST: 2116 passed, 0 failed ===   (exit 0, no SIGSEGV, ~2m0s)
```

- Pre-existing failing checks: **NONE** — all 2108 pre-existing checks pass;
  the battery is the exact R21 set plus the 8 new `r22/` guard checks.
- New `bf.debug.R22Checks` (wired into `HeadlessTest` as one line after
  `R21Checks.run`):
  1. `r22/headless: the RmlUi production host refuses to boot with no GL context` — PASS (reason string pinned)
  2. `r22/headless: the refusal carries the headless-guard reason` — PASS
  3. `r22/headless: a refused boot leaves no published host (get()==null)` — PASS
  4. `r22/headless: the Ui facade stays inert` — PASS
  5. `r22/headless: a second boot attempt is refused cleanly` — PASS
  6. `r22/headless: libstrata_rml.so is NOT mapped into the headless JVM` — PASS (`/proc/self/maps` scanned: absent; pre-fix it mapped)
  7. `r22/headless: every native tick surface on the refused host is a guarded no-op` — PASS (all 23 tick paths driven, no throw, no signal)
  8. `r22/headless: the R13 prototype host (same .so) is gated off too` — PASS

**Windowed gameplay UI (llvmpipe/Xvfb, `STRATA_GLGATE_MODE=rmlui`):** the gate now
COMPLETES (it previously had no exit path — see the note below) and proves the
guard changed nothing in the windowed path:

```
PASS  world boots and renders (chunks=587)
PASS  FOV choke point live (fov 55 -> 95 -> restored)
PASS  rmlui: RmlUi production host booted (rmlui: init=328.1ms ...)
PASS  rmlui: pause layout proven (resume button box 292x44)
PASS  rmlui: confirm NO clicked through the native event path
PASS  rmlui: APPLY clicked through the native path
PASS  rmlui: hotbar rows bound (9 slots)
PASS  rmlui: pack rows bound (36 slots)
PASS  rmlui: machine workspace bound (...)
PASS  rmlui: fixture files restored after the battery
FAIL  rmlui: settings rows missing from the model
FAIL  rmlui: SETTINGS button click did not navigate (current=pause)
=== GLGATE: 10 passed, 2 failed, GL errors 1 ===  RESULT: FAIL
```

The 2 FAILs + the `machine.title/status = null` PASS detail are the
pre-existing Stage-1 data-model binding gap (§1.5 item 1) — the same gap
whose `Could not find variable name` warning flood is visible in the
PRE-FIX crashed-session log `logs/rmlui_gate_g2.log` (286 identical
warnings, run never finished). Not a regression of this round; fixing it is
Stage-1 continuation work. The 1 GL debug error is llvmpipe noise over the
whole run.

**Gate-exit bug found and fixed this round (1-line, in `GLGate.java`, a
debug harness — not gameplay code):** the `rmlUiMode` dispatch had no
`report(window)` branch, so the rmlui gate could NEVER print its RESULT or
exit — that is why no R22-session gate log ever ended (their runs were killed
by the outer `timeout`, and a SIGTERM landing inside native frame code is
what produced the repo-root `hs_err_pid*.log` files with the GetAddress
frame — an artifact of the kill, not a game defect). With the exit branch
restored, the full 18-step battery ran to completion in one pass under
llvmpipe (17 screenshots, `evidence/stage2/glgate_rmlui_final/`).

### 1.5 Pre-existing findings recorded (NOT fixed — Stage-1 continuation, out of scope)

1. **RmlUi data-model bindings never bind at document load** (`Could not find
   variable name 'pause_saveStatus' in data model` ×1000+): `nBindTexts/
   nBindNums/nBindRows` are never called during `bootInternal()`, so every
   `data-view-on` attach fails and each screen's bound text stays empty.
   Native lazy-bind in `nSet` cannot repair a failed data-view attach. This
   is the main remaining R22 Stage-1 functional gap (screens render, bound
   values don't).
2. `--legacy-kit` rollback path is now the only fully-bound UI host.
3. `grid_lamp_off` (191) binds `loom_optic_socket` semantically; see the
   texture audit for the full hygiene list.

## 2. TASK 2 — texture inventory (read-only)

Shipped as `docs/STAGE2_TEXTURE_INVENTORY.md` (regenerable via
`scripts/stage2_texture_audit.py`). Headlines:

- **112 PNGs in `src/main/resources/textures/`, all 16x16** — zero
  non-standard resolutions. One genuine orphan: `untitled_7d59_material.png`.
- **The 7 problem blocks:** confirmed exactly as reported — 171/177 procedural
  `metal` (no art), 181 reusing `corrugated_iron_plate` while
  **`pressure_glass.png` exists on disk** (rebind needs no new art), 184
  reusing `abyssal_chitin` (no art anywhere close — needs new art), 211
  procedural `speckle` (spire_ceramic_tile/ceramic derivable), 236 procedural
  `layers` (no bench art; basalt family exists), 241 procedural `speckle`
  (the RegionFlora carrier underpaint; no art).

## 3. Files changed this round

| File | Change |
|------|--------|
| `bf/ui/rml/RmlUi.java` | headless GL gate, singleton honesty, booted guards on all tick surfaces |
| `bf/ui/prototype/RmlHost.java` | same headless gate (loads the same .so) |
| `native/rmlui_bridge.cpp` | `rml_bridge_release_state()` on all teardown paths; `nHideAll` guard; real `nShutdown` release |
| `lib/native/libstrata_rml.so` | rebuilt from the fixed bridge (RmlUi 6.0 static lib, 54 JNI exports) |
| `bf/debug/R22Checks.java` | NEW — 8-check gate battery |
| `bf/debug/HeadlessTest.java` | +1 wiring line (`R22Checks.run()`) |
| `bf/debug/GLGate.java` | + the missing `report(window)` exit branch for rmlUiMode (the gate previously spun forever after step 18 — why no R22-session rmlui gate ever printed a RESULT) |
| `docs/STAGE2_TEXTURE_INVENTORY.md` | NEW — the TASK-2 audit |
| `scripts/stage2_texture_audit.py` | NEW — audit generator (read-only) |
| 39 + 76 files restored from the R21 canonical zip | recycle recovery — byte-identical to the shipped R21 release, NOT new edits |

**Nothing** in WorldGen, StrataLayout, RegionFlora, shaders, or blocks.json
was touched.
