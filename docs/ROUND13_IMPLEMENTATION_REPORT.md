# ROUND 13 IMPLEMENTATION REPORT - the STRATA master engineering directive (UI-first execution)

**Executive summary.** This round executed the directive's mandated path:
plan and register first, build BOTH UI prototypes inside the real game,
measure, decide on evidence, then implement the production UI + the
settings-that-actually-work layer - with every claim backed by in-game
captures, not synthetic passes. The complete issue register (141 reconciled
entries) tracks everything not finished here with exact next steps.

---

## 1. Provenance and baseline (TRACK A)

- Repository HEAD was reconciled mechanically: R12 complete (8 commits),
  working tree clean; **HeadlessTest 1526/0** re-verified before any change.
- The sandbox recycle had removed the JDK and every release ZIP: the JDK was
  rebuilt from the Debian 21.0.13.1+2 package (assembled to the path the
  build scripts expect) and the LWJGL 3.3.4 jar set restored from the
  uploaded playable archive (19 jars, byte-identical dependency set).
- **Master Issue Register**: `docs/STRATA_MASTER_ENGINEERING_REGISTER.md`
  (+ `.json`/`.csv`), 141 issues mined from every round report R5-R12 and
  reconciled with R13 deltas. The 7 mandate-disclosed known-unfinished items
  are preserved with their documented statuses.

## 2. The UI decision, made on evidence (TRACK B)

`docs/STRATA_UI_TECHNOLOGY_COMPARISON.md` contains the full story:

- **RmlUi 6.0 (JNI)** was really built and mounted: 63 s static build,
  custom RenderInterface/SystemInterface bridge (~640 lines C++), RCSS
  theme, 10 RML screens, data-model bindings, in-game captures via the new
  GLGate `uiproto` mode. Gate: **19 PASS / 0 FAIL**, boot 31-56 ms,
  render EMA 0.08-0.13 ms, latency 147-165 us.
  Honest costs recorded: **three native crash classes** (missing dlsym
  entry -> SIGSEGV at runtime; form-widget listener lifetime -> SIGSEGV at
  shutdown; in-process teardown unresolvable -> process-lifetime context +
  exit 134), Windows cross-compile not done, one unexplained composite-site
  visibility quirk (documented, worked around in the harness).
- **UiKit (Java-native retained mode)** - built as the production
  candidate: KitFont (AWT-rasterized DejaVu TTF, headless-verified, full
  lowercase + Latin-1 + Latin Ext-A - replaces the 5x7 uppercase bitmap),
  KitDraw (existing hud shader contract), KitStyle (token cascade from
  `ui_kit_styles.json`), KitLayout (deterministic flexbox with wrap/reflow),
  KitDocument (`strata.ui.doc.v1` JSON + view-model bindings).
  Gate: **19 PASS / 0 FAIL, exit 0**, boot 211-257 ms (font rasterization,
  once per process), render EMA 0.74 ms, layout 0.03 ms on resize only,
  latency 7-40 us.
- **Vision-model verdict on like-for-like captures: UiKit clearly better**
  (crisp text, centered panel, clean title). Decision: **UiKit is the
  production UI**; RmlUi preserved as the documented fallback
  (`--ui-prototype=rml`, `scripts/r13/build_rml_bridge.sh`).
- Rollback for the whole transformation: **`--legacy-ui`**.

## 3. The production UI is live (TRACK B/C/D)

- **UiKit owns the modal role by default**: ESC opens the UiKit pause menu
  (rendered over the live world through the real pipeline - captured and
  VLM-verified at `glgate/uiprod/`).
- **Settings that actually work**: `bf.gfx.SettingsRegistry` - 18 typed
  settings (id, type, default, range/options, persistence key, consumer,
  restart flag, validation). GLGate `uiprod` **8 PASS / 0 FAIL** proves:
  tier click -> staged+applied preset; registry write -> live renderer
  value change; `apply()` leaves no pending changes (rollback on failure);
  stage->revert semantics; persistence in settings.json.
- **New real consumers**: frame-rate cap (Main-loop limiter), live VSync
  (glfwSwapInterval on change), UI scale + render scale through the
  existing verified apply path.
- Settings rows render from the registry schema - **an unregistered
  setting cannot appear in the UI**, and every registered one has a
  consumer.

## 4. Regression battery (nothing else broke)

| Gate | Result |
|---|---|
| HeadlessTest (incl. Fix1/Fix2/TurretCrash/BootProbe/registry round-trip) | **1526 passed, 0 failed** (exit 0) |
| Studio<->engine parity (R8-R12 spatial contracts) | **PASS, exit 0** |
| GLGate uiproto (rml) | 19/0 (exit 134 at teardown - documented RmlUi cost) |
| GLGate uiproto (kit) | **19/0, exit 0** |
| GLGate uiprod (production UI) | **8/0, exit 0** |
| UiClickProbe / UiLayoutDump (new, in-suite) | PASS (latency + layout fixtures) |

## 5. What was deliberately NOT done this round (tracked in the register)

Per the directive's own execution rules, the unfinished tracks are
preserved with exact next steps in the register, not claimed:

1. **Elite boss bespoke rigs** (Bathysphere Warden, Twin Relay Wardens) -
   still on the R12-documented fallback rigs; authoring via the R12 model
   grammar is the register's next step with the full gate chain.
2. **Physics audit** - not attempted; the UI mandate consumed the round.
   PhysicsProbe-based scenario plan is in the register.
3. **Real-GPU benchmarks** - this environment is llvmpipe-only;
   `scripts/r13/bench.sh` is the runbook for the reference laptop
   (Ultra 9 185H + RTX 4050). No hardware claims were fabricated.
4. **Inventory/Codex/Controls migration to UiKit** - prototype screens
   exist and capture cleanly; production still uses the mature legacy
   screens (the register documents the port plan; --legacy-ui is the
   interim rollback).
5. **The 230 off-LUT non-weapon models** - R12 bound all 49 weapons; the
   per-model remainder analysis + targeted re-authors are queued.
6. Controller polling, CJK subsetting, display-confirm flow, unsupported
   animation keys, structure light channel, third-person animation - all
   carried in the register with dependencies.

## 6. Deliverables

- `STRATA_R13_PLAYABLE_LATEST.zip` - 2,425 entries, `unzip -t` clean,
  SHA-256 `724b5004af5e49caf4e01e90d61c4e235349429ac4076ede4ca8b8b3b757a177`
  (recorded in `download/SHA256SUMS.txt` with the R12 record preserved).
  Contains: full source + resources (ui_documents, rmlui, fonts, native
  bridge source + built .so), compiled classes, DesignBridge compilers,
  every round's scripts (incl. `scripts/r13/`), the register, the UI
  comparison, and all visual evidence (both candidates' 13 captures, the
  production gate shots, the VLM-verified screens).
- `docs/STRATA_MASTER_ENGINEERING_REGISTER.{md,json,csv}` - the register.
- `docs/STRATA_UI_TECHNOLOGY_COMPARISON.md` - prototypes, measurements,
  decision, and the RmlUi fallback instructions.
- Commit `d09ee28` (this round; single reversible group + `--legacy-ui`
  runtime rollback; `git revert d09ee28` removes the transformation).
