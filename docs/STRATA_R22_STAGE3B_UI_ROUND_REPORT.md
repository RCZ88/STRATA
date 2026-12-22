# R22 STAGE-3B ROUND REPORT — THE PRODUCTION UI REPAIR (FIELD SURVEY // LIVING GRID)

**Date:** 2026-12-21. **Trigger:** the operator flagged the live UI as broken
(two captures: the SETTINGS screen and the CODEX / FIELD MANUAL, both rendered
as unreadable text piles) and ordered: "FIX ALL OF THE UI... UNTIL EVERYTHING
IS WORKING, CLICKING AND ARRANGED PROPERLY."

**Result:** every production screen now lays out, binds, styles and clicks.
GLGate rmlui battery **24/24 PASS, 0 GL errors** (was 10 pass / 2 fail at
Stage-2, with unreadable screens); HeadlessTest **2246 / 0** (was 2116/0; the
delta is the previous round's checks, all green). Visual evidence:
`evidence/r22-stage3b/glgate_rmlui_final/` (23 captures + report + run log).

---

## 0. Defect inventory (what the two captures actually were)

Reproduced under Xvfb + llvmpipe (gate run 1 of this round) and traced to
root causes. The screens were not "slightly off" — five independent defects
stacked:

| # | Defect | Root cause | Fix |
|---|--------|-----------|-----|
| 1 | Every bare `<div>` collapsed to inline flow: rows piled on top of each other, labels under values, codex entries stacked through the hotbar | **RmlUi ships NO user-agent stylesheet** — every element defaults to `display: inline` unless the RCSS says otherwise; our `strata.rcss` never declared `div { display: block }` | base element rules in `strata.src.rcss` (`div, p`; `h1..h3`) |
| 2 | Per-kind templates rendered ALL variants at once (settings rows showed toggle+slider+segments simultaneously; codex entries stacked all 6 kinds) | `data-visible` maps to CSS `visibility` — hidden elements KEEP their space, and RmlUi runs the expression per element; the docs needed space-collapsing `data-if` | 54 `data-visible` → `data-if` across 14 documents (transform script, idempotent) |
| 3 | 58 silently dead bindings | `data-view-on="value: x"` is not RmlUi grammar (`data-<type>-<modifier>`); RmlUi dropped them without a warning; each one sat next to a live `{{x}}` interpolation | stripped all 58 (transform script) |
| 4 | Buttons, chips, keycaps, segment buttons rendered as EMPTY bordered boxes (no labels) | **RmlUi's flex engine lays out ELEMENT children only** — a raw text node directly inside a flex container is silently dropped (no anonymous flex-item wrapping like the web). `.st-btn`/`.st-chip`/`.keycap`/`.st-seg > button`/`.st-fkey` were `inline-flex` with raw text | all text-bearing control classes → `inline-block` + `text-align: center` + `line-height == min-height` for vertical centering |
| 5 | No scrollbars anywhere (and the settings list silently crushed its rows instead of overflowing) | **RmlUi flex items shrink freely below their content**: the `data-for` row clones (bare divs, no min-height) crushed to fit the viewport, removing the very overflow that should create the scrollbar. Verified by a dedicated headless layout probe (`native/probe_scroll.cpp`): with `min-height` rows the scrollbar IS created; with bare clones it is not | `flex-shrink: 0` on every `data-for` anchor (18 anchors, 9 documents) — clones inherit it |

Plus the secondary findings fixed in the same sweep:

- **Scrollbars were styled with a web-ism** (`::-webkit-scrollbar` — parses as
  a never-matching pseudo-class in RCSS, styled nothing): replaced with real
  RmlUi scrollbar element styling (`scrollbarvertical/horizontal` +
  `slidertrack`/`sliderbar`, brass thumb on steel track). Verified live: the
  settings list shows the thumb at x1111..1118, y66..360.
- **Range sliders**: `<input type="range">` is a real RmlUi widget, but its
  thumb needs an explicit width (auto = no intrinsic size) — styled track +
  12x16 amber thumb; verified live ("Render scale ... 100" with the thumb on
  the track).
- **The selected tab / topic / chip states were invisible**:
  `data-class-sel` toggles a `sel` class that NO rule defined — added
  `.st-navitem.sel`, `.st-chip.sel` (amber rail/tint highlight). Verified:
  GRAPHICS active in the nav, GETTING STARTED active in the codex rail.
- **`flex-shrink` also gated the machine/codex/crafting lists** — same fix.
- **The game HUD bled through the translucent documents** (quest banner over
  the codex rail, hotbar under the reader — visible in the operator's second
  capture): the gameplay HUD now suspends while a production screen owns the
  viewport (`Main`: hud.render + damage numbers + name tags gated on
  `!Ui.active()`). The world keeps rendering behind the veil by design.
- **The machine workspace could not be closed by its own buttons**: the
  engine opens it through `GameState.machineOpen`, which the hosts mirror
  every frame; the click path (`nav.close`, cross-nav) never cleared the flag,
  so the screen bounced back open on the next frame. The controller now
  clears it (and calls `MachineScreens.close()`) on every nav away from the
  machine screen.
- **`craft.detailIcon` was pushed as a numeric item id but bound as an `<img
  src>`** (always `src="0"` — the boot-time texture-load failure in every
  gate log): the host now derives the staged icon path into a new
  `craft.detailIconPath` text slot; the bridge additionally refuses
  numeric/empty texture sources.
- **The dive fog gate expectation was wrong, not the engine**: the S3 dive
  vantage sits below Y55, so the documented under-shelf damp legitimately
  blends the palette (0.165/0.204/0.235 a=1.50). The check now pins the
  DETERMINISTIC pure law (`Renderer.biomeFogFor`) at the same pinned
  vantage — a live-pipeline-vs-law proof, and it passes.
- **The machine-workspace gate proof was hollow**: it opened the screen
  directly (bypassing the engine path), so the screen closed itself during
  the settle and `machine.title` read `null`. The gate now locates a real
  machine block, drives `machineOpen` exactly like an in-game right-click,
  and proves the model binds ("JAW CRUSHER / IDLE") plus that the CLOSE
  click really clears the flag.
- **Fonts**: `font-family: "Barlow, Strata"` is NOT a fallback list in
  RmlUi — the whole string is one family-map key, which killed ALL text
  (proven live). Fallbacks are a GLOBAL mechanism: the DejaVu "Strata"
  faces now register with `fallback_face=true`; family stacks stay single
  names.
- **Panel cascade**: `.st-panel { display: block }` overrode `u-col` on every
  `st-panel u-col` composite by cascade order — display removed from the
  class (the base div rule provides block).
- Minor: dead `{{set_graphics_note == '' ? '' : ''}}` ternary removed; the
  search fields gained visible SEARCH microlabels (RmlUi inputs have no
  placeholder support); `.u-gap6..9` utilities added (pause used an undefined
  `.u-gap9`); `.st-progress > .fill` rests at `width: 0%` so an unbound
  progress bar renders empty, never full.

## 1. The probe (new tooling, kept)

`native/probe_scroll.cpp` + `native/probe_scroll.rml` — a GL-free headless
RmlUi layout probe compiled directly against the vendored `librmlui.a`:
loads the real `strata.rcss`, replicates the game's settings document
structure, forces layout, dumps scroll extents + the full scrollbar element
tree, and records every rendered geometry batch with its scissor state. This
isolated defects 5 and the scrollbar chain in minutes instead of 8-minute
gate cycles. Build: `g++ -std=c++17 -I deps/RmlUi-6.0/Include -o probe_scroll
probe_scroll.cpp deps/rmlui-build/Source/Core/librmlui.a -lfreetype -lm`
(run from `native/`).

## 2. Gates (all measured, evidence in evidence/r22-stage3b/)

**GLGate STRATA_GLGATE_MODE=rmlui (Xvfb + llvmpipe, 1280x720):**

```
PASS rmlui: RmlUi production host booted (init=204.0ms ... docs=14 icons=38)
PASS rmlui: pause layout proven (resume button box 380x43)
PASS rmlui: settings rows registry-driven (15 graphics rows in the model)
PASS rmlui: confirm NO clicked through the native event path
PASS rmlui: SETTINGS button click navigated to the graphics tab
PASS rmlui: APPLY clicked through the native path
PASS rmlui: hotbar rows bound (9 slots) / pack rows bound (36 slots)
PASS rmlui: machine block located at 4,65,-29 - driving the real engine open path
PASS rmlui: machine workspace bound through the engine path (JAW CRUSHER / IDLE)
PASS rmlui: machine CLOSE click cleared the engine flag (no bounce-back)
PASS rmlui: fixture files restored after the battery
PASS rmlui stage3a: fog palettes x5 (incl. the dive law) + curl x2
=== GLGATE: 24 passed, 0 failed, GL errors 0 ===   RESULT: PASS
```

**HeadlessTest (repo root, seed 1337):** `=== HEADLESS TEST: 2246 passed,
0 failed ===` (Stage-2 baseline 2116/0; the +130 checks are the prior
round's combat/camera work, all passing. The 11 "failures" seen from a
scratch CWD are relative-path artifacts of that CWD, not code defects —
verified by the clean repo-root run.)

**Visual verification:** every screen capture VLM-verified (settings: nav
highlight, one row per line, readable segments, working sliders/toggles,
labeled footer buttons, styled thumb; codex: 14 topics, active highlight,
bound reader content; pause: all 9 buttons + live status card; confirm:
modal + buttons). Pixel forensics on the final captures: settings thumb =
2356 amber px at the list edge; the claimed "footer overlap" measured as
two cleanly separated bands (list text ends y613, footer text starts y654).

## 3. Files changed this round

| File | Change |
|------|--------|
| `src/main/resources/rmlui_prod/src/strata.src.rcss` | base element rules; scrollbar/slider styling; inline-block control classes; sel highlights; panel cascade fix; gap utils; fill rest state; seg wrap |
| `src/main/resources/rmlui_prod/strata.rcss` | regenerated (scripts/r22/gen_design.py) |
| `scripts/r22/gen_design.py` | font-family law documented (no lists; global fallback) |
| `src/main/resources/rmlui_prod/*.rml` (14) | data-if migration, dead data-view-on removal, flex-shrink floors on data-for anchors, icon path binding, search labels |
| `src/main/java/bf/ui/rml/RmlUi.java` | font fallback registration (nLoadFont +fallback), craft.detailIconPath slot + derivation |
| `src/main/java/bf/ui/prod/Screens.java` | machine screen closes/cross-nav clears machineOpen (the un-closable workspace) |
| `src/main/java/bf/Main.java` | gameplay HUD suspends while a production screen owns the viewport |
| `src/main/java/bf/debug/GLGate.java` | machine step drives the real engine path + close proof; settings scroll-state dump; dive fog pinned to the pure law |
| `src/main/java/bf/gfx/Renderer.java` | stage3aFogColor accessor (caller-owned) |
| `native/rmlui_bridge.cpp` | LoadTexture numeric/empty guard; nLoadFont fallback_face param; nDebugScrollInfo diagnostics export |
| `lib/native/libstrata_rml.so` | rebuilt from the fixed bridge |
| `native/probe_scroll.{cpp,rml}` | NEW — the GL-free layout probe |
| `scripts/r22_fix_docs.py` (repo scripts/) | the idempotent document transform (data-if / data-view-on) |

## 4. Honest notes

- All proofs are llvmpipe/Xvfb (wiring, layout, events, bindings). A real-GPU
  play session remains the only unexercised path (unchanged host honesty).
- The codex item cards render grey placeholders for items whose 3D-captured
  icon is not in the 38-icon staged set — an asset-pipeline coverage gap
  (content, not code; the mob-badge fallback already covers bestiary
  entries).
- `fb=1280x1080` in the boot log line is a stale host field printed before
  the gate pins the window; the context/viewport resize is proven live by
  the centered 720p captures.
