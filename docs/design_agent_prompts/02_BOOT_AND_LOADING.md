# 02 — BOOT / LOADING OVERLAY (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `/home/clementzhao/Documents/CZVault/C_AGENT/Skills/frontend-design/SKILL.md` before starting.
> **Output folder:** `design/rmlui/01_boot/`

---

## 1. Assignment

Design the **entire cold-start experience** for STRATA: the moment the window opens through the first frame of the main menu. Today the game shows a plain loading overlay and can flash a default-looking frame before the real UI appears. Replace that experience in concept with a branded, deliberate, atmospheric boot sequence that feels like powering up a field-survey instrument in a ruined world.

The boot overlay must:
- immediately establish the `FIELD SURVEY // LIVING GRID` art direction and the STRATA brand,
- show **real loading progress and stage text** (no fake loops or decorative progress that never moves),
- cover the transition from GL context creation → font/texture/shader staging → RmlUi document load → world/save hydration → ready,
- visually hand off into the main menu with **zero flash of unstyled/default UI**,
- handle slow loads and fatal init errors honestly and gracefully.

This is a non-interactive screen except for an error/retry state; do not invent Cancel/Skip/Play buttons that do not exist in the boot contract.

---

## 2. Real context & sources to inspect

Read before designing:
- `src/main/java/bf/ui/BootOverlay.java` (or wherever the legacy boot overlay lives) — actual stage list, progress semantics, error display.
- `src/main/java/bf/Main.java` — boot order, when the GL window becomes visible, when the main menu first renders.
- `src/main/resources/fonts/` — bundled faces.
- `src/main/resources/rmlui/main_menu.rml` and `theme.rcss` — existing prototype look to surpass.
- `src/main/resources/ui_theme.json` — token palette and strata-bands motif.
- `docs/UI_RENDERING_DIAGNOSTIC_REPORT.md` — any known boot flash/black frame issues.

Use **real stage names** derived from the game's startup sequence (for example: `INITIALIZING RENDERER`, `COMPILING SHADERS`, `STAGING WORLD ASSETS`, `RESTORING GRID NETWORK`, `CALIBRATING SURVEY RIG`, `ENTERING THE STRATA`) — verify the actual labels/stages in code and use them or map them faithfully. Do not use generic "Loading assets... 42%" with invented numbers; the prototype may show a representative progress value, but `NOTES.md` must specify that the bar/text are driven by real boot progress signals.

---

## 3. Visual concept

Design a **full-viewport boot theater**:

- **Backdrop:** deep `void`/`deep` field with an atmospheric, slowly drifting voxel/terrain horizon silhouette or a blurred/latent hero still (never a flat black screen). Layer a radial vignette, a very subtle fine survey grid (aligned to the 12-column stage or a cartographic graticule), and a delicate grain/scanline texture. The atmosphere should feel cold and still, with a single warm energy source (`amber` / `powerArc`) coming alive as loading progresses.
- **Brand lockup:** the STRATA wordmark (custom display typography, wide tracking) with the **STRATA bands** geological motif and tagline `THE LIVING GRID`. This is the first impression of the brand; make it iconic, restrained and sharp — not a generic centered spinner.
- **Loading instrument:** treat the progress indicator like a piece of field equipment:
  - a thin **segmented / ruled progress rule** with tick marks, a live percentage in tabular mono, and a moving amber energy pulse;
  - a stage list / stage rail on one side showing completed stages (check/illuminated tick), current stage (pulsing LED + label), and pending stages (dim);
  - optional live telemetry microline (`GL 4.5 // RMLUI 6`, version/build string) in tiny mono.
- **Asymmetry:** consider placing the title lockup left or lower-left and the progress instrumentation lower-right, leaving the upper-middle open for atmosphere/hero silhouette. Avoid a centered modal box stuck in the middle of a black screen.

The screen must feel related to the main menu and pause menu so the handoff is seamless.

---

## 4. Required states & layout zones

Design the following states (each rendered in the state gallery):

1. **Cold start / early init (0–15%)** — logo animates in, stage list mostly pending, progress rule near zero, subtle ambient motion.
2. **Mid-load (≈55%)** — completed stages show illuminated ticks, active stage has a live pulse, progress bar and percentage match, a rotating/updating field-survey tip may appear (only if the game has a tip system; otherwise use real stage detail text such as `compiling 14 shader programs`).
3. **Near-ready (≈92%)** — final stage active, screen begins a slight brightness/scale lift, logo settles.
4. **Ready handoff** — a 180–300ms transition: strata bands sweep open, veil lifts/iris reveal into the main menu; design the exact transition frames and document timing/easing.
5. **Slow load** — after a threshold, add a restrained line such as `STILL WORKING — SHADER COMPILATION CAN TAKE A MOMENT ON FIRST LAUNCH` without changing layout or panicking the player.
6. **Error / fatal init failure** — replace progress instrumentation with a clear, calm diagnostic panel:
   - title like `BOOT INTERRUPTED`,
   - human-readable error summary + mono diagnostic detail (selectable/copyable in implementation),
   - actionable buttons: `RETRY` (primary) and `QUIT` (secondary/danger-quiet),
   - no blame-y language, no raw stack trace as the main message,
   - maintain brand and atmosphere.
7. **Reduced-motion variant** — ambient drift/pulse disabled or calmed; progress and text remain clear.

Layout must hold from **1280×720** to **3440×1440** and UI scales 80/100/140%. Define safe-area margins (32–48px at 1080p), max width of the progress block, and how the title scales on ultrawide.

---

## 5. Motion specification

- Logo: subtle reveal (opacity + 6–10px rise or strata bands drawing in), 300–450ms, ease-out, once — no endless bounce.
- Progress: numeric and bar updates smoothly (interpolate displayed percentage toward actual so it never snaps backwards; never display a value higher than real progress).
- Active stage pulse: slow breathing LED/glow, 1.8–2.4s loop, low amplitude.
- Background: very slow parallax/drift (20–60s cycle) or subtle scanline shimmer; must not compete with text.
- Handoff: documented transition to main menu, ≤300ms, with no blank frames.
- Reduced motion: all ambient loops stop or reduce to opacity-only.

---

## 6. RmlUi 6 implementation mapping (document in NOTES.md)

- The boot overlay may render **before** the full RmlUi context or via an early RmlUi document; design both as one visual language. Note that the implementation must cover the GL clear color / initial frame so there is never a white/default flash before the overlay draws.
- Identify which effects require textures/shaders vs native RCSS:
  - noise/grain, scanline, survey grid, vignette: tileable textures or custom decorator;
  - progress rule ticks: RML elements or a custom decorator;
  - ambient parallax: render-interface shader or animated background-position.
- Progress and stage list bindings: `boot.progress`, `boot.stageLabel`, `boot.stageDetail`, `boot.stageStates`, `boot.error`, `boot.version`. Document exact data model names proposed in NOTES.md (implementation will finalize).
- Provide the exact asset list: logo treatment as outlined text/SVG/PNG, grain tile, grid tile, strata-bands graphic.

---

## 7. Deliverables

```text
design/rmlui/01_boot/
  index.html                 ← interactive prototype (cycles states with query params/keys, includes error + slow + reduced-motion)
  styles.css
  app.js
  assets/                    ← logo/svg, textures, fonts referenced
  screenshots/
    1920x1080_early.png
    1920x1080_mid.png
    1920x1080_near_ready.png
    1920x1080_error.png
    1920x1080_slow_load.png
    1920x1080_handoff_frame.png
    1280x720_mid.png
    2560x1440_mid.png
    3440x1440_mid.png
    scale-080.png
    scale-140.png
    state_gallery.png
  NOTES.md                   ← anatomy, measurements, transitions, real loading signals, bindings, RmlUi mapping, assets
```

---

## 8. Acceptance checklist

- [ ] First frame is branded and atmospheric; no flat black/empty screen, no default UI flash.
- [ ] STRATA lockup + strata bands + tagline are unmistakably present and match the main menu.
- [ ] Progress UI looks like a survey instrument, not a stock spinner/progress bar.
- [ ] All 6 states designed and rendered; error state is clear and actionable.
- [ ] Reaches 1280×720 through 3440×1440 and 80/100/140% scale without clipping.
- [ ] Reduced-motion variant exists.
- [ ] Handoff transition specified with timing/easing and no blank frame.
- [ ] Screenshots rendered and visually inspected; at least two critique/fix passes completed.
- [ ] `NOTES.md` covers real stage/progress signals, bindings, assets, custom decorators/shaders, and implementation risks.
