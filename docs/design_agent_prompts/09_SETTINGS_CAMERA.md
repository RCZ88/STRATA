# 09 — SETTINGS: CAMERA TAB (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `05_SETTINGS_SHELL_AND_ROWS.md`. Reuse the shared shell, rows, footer, modals and toasts.
> **Output folder:** `design/rmlui/08_settings_camera/`

---

## 1. Assignment

Design the **Camera** tab: field of view, exposure, combat-feel tuning, photosensitivity/flash safety, and third-person camera controls. This tab mixes **creative/feel tuning** with **accessibility & motion-safety** settings, so it must be clearly organized, visually explain each parameter (lens/optics for projection, motion channels for game feel, boom diagram for third-person), and treat photosensitivity settings with care and dignity.

---

## 2. Real settings (authoritative — from `SettingsRegistry.java`)

### Projection (live — no restart)

| Setting ID | Label | Type | Default | Range | Help / behavior |
|---|---|---|---|---|---|
| `camera.fov` | Field of view | NUMBER ° | 85° | 55–110° | Camera FOV in degrees. Live: the projection updates the same frame. |
| `camera.exposure` | Exposure | NUMBER | 1.0 | 0.3–3.0 | Scene brightness for the tone map. 1.0 = default. |

### Combat feel & comfort

| Setting ID | Label | Type | Default | Range | Help |
|---|---|---|---|---|---|
| `camera.feelShake` | Combat shake amplitude | NUMBER % | 100% | 0–150% | Camera shake strength. 0% for motion sickness, 100% canon, 150% heavy. |
| `camera.feelRoll` | Camera roll | NUMBER % | 100% | 0–150% | Roll channel strength (the banking/sway of impacts). |
| `camera.feelFovKick` | FOV punch | NUMBER % | 100% | 0–150% | The field-of-view punch on heavy hits and ripostes. |
| `camera.feelBob` | Walk bob | NUMBER % | 100% | 0–150% | The walk-cycle head bob amplitude. |
| `camera.feelHitstop` | Hit-stop | NUMBER % | 100% | 0–150% | The freeze-frame on heavy impacts. 0% disables it. |
| `camera.feelFlash` | Flash safety (photosensitivity) | NUMBER % | 100% | 0–100% | **Caps ONLY flashes + roll (strobe safety). Never reduces positional shake.** |

### Third person

| Setting ID | Label | Type | Default | Range | Help |
|---|---|---|---|---|---|
| `camera.tpDistance` | Third-person distance | NUMBER m | 3.2 m | 2.0–5.0 m | The F5 third-person boom length (meters). |
| `camera.tpShoulder` | Third-person shoulder | NUMBER m | 0.32 m | 0.0–0.6 m | Right-shoulder offset (meters) so the crosshair owns the screen. |
| `camera.tpCombatZoom` | Third-person combat zoom | BOOL | ON (true) | — | Pull the boom in 25% while you are attacking for readable arcs. |

**Actions:** shared `set.apply`, `set.revert`, `set.reset`, `nav.*`, `nav.pause`.
**Bindings:** `set.search`, `set.dirty`.

Use exact labels and numeric formats from registry; values like `85°`, `1.00×` (or `1.0`), `%`, `m` need clear units and default ticks.

---

## 3. Visual concept & layout

**Identity:** an **optical bench / survey camera rig**:
- **Top Projection module** — two-column mini bench:
  - **Field of View**: a large lens/FOV cone diagram (top-down or plan view) whose angle visibly expands/contracts with the staged FOV value (e.g. 55° narrow cone → 110° wide cone); degree readout in large tabular mono; marks at 55 / 85 (default) / 110 with semantic labels `TIGHT` / `CANON` / `WIDE` (avoid inventing gameplay advantage claims). Note that changes reflect live through the same frame in real runtime.
  - **Exposure**: a tone-response curve / aperture strip graphic responding to the staged value (0.3–3.0), with readout `1.00×`, default tick at 1.0, dark-to-bright gradient scale; live note.
  - Both are informational previews driven by the controls (in prototype, interactive). Document in NOTES that diagrams are explanatory illustrations linked to current values, not fake game footage.
- **Combat Feel & Comfort section** — six sliders grouped visually:
  - Motion channels: Shake amplitude, Camera roll, FOV punch, Walk bob, Hit-stop.
  - **Flash safety (photosensitivity)** visually set apart with a shield/eye icon and a clear note that it caps **only flashes + roll** (strobe safety) and **never reduces positional shake** — must not be visually lumped as another one of the motion sliders. Design a helpful callout: `SENSITIVE TO MOTION?` quick guidance (e.g. lower shake/roll/bob; flash safety caps strobe) without adding fake one-click presets unless supported. If a "comfort preset" is not in registry actions, do not add a control; you may add informational copy / links to the rows.
  - Each slider shows default tick at 100% (or 100% / 0% for hitstop help says 0% disables), semantic scale (0% `OFF / MIN` → 100% `CANON` → 150% `HEAVY`), live readout.
  - Flash safety scale 0–100% with endpoints labeled (`MAX CAP` / `NO CAP` — use accurate meaning: 0% = strongest cap, 100% = default/full allowed; verify phrasing against help; don't misstate).
- **Third-Person section** — boom diagram: a simple side/top-view rig illustration showing shoulder offset and boom length changing with staged values, crosshair marker, plus `Third-person combat zoom` toggle labeled with its 25% pull-in behavior. Note F5 key hint as the real in-game toggle (key glyph `F5` if accurate from Keybinds `VIEW("F5")`).
- Use shared setting rows with label/help/control; layout can be two-column within content area on wide screens (left diagrams, right rows or grouped cards) with max widths — ensure 1280×720 single column works and no row gets too wide.

---

## 4. Required states

1. **Default clean** — FOV 85, exposure 1.0, all feel 100, tp distance 3.2, shoulder 0.32, combat zoom ON; projection diagrams at defaults.
2. **FOV interaction** — dragging/slider focus at e.g. 105° with cone visibly wider, live readout updated, dirty badge + row dirty; keyboard focus-visible on slider.
3. **Exposure extreme** — e.g. 2.4 / 0.5 preview curve, value formatting `2.40`.
4. **Flash safety emphasized** — e.g. staged 0% with clear flash-safety callout styling, not alarmist; maybe show help tooltip expanded.
5. **Third-person values changed** — boom diagram updating with 4.8m distance / 0.55m shoulder, combat zoom OFF toggle state.
6. **Hover / focus-visible** on slider thumb, toggle, a row label.
7. **Dirty + applied feedback** — multiple channels changed, footer Apply enabled; applied toast state.
8. **Search active** (`fov`, `flash`, `third`) and **no results**.
9. **Reset defaults confirm** in context.
10. **Reduced-motion variant** — diagrams static, no animated pulsing; document.
11. **Long help/expanded tooltip** state for Flash safety (shows full explanation without clipping).

---

## 5. Interactions & rules

- Sliders: drag + keyboard arrows/Home/End/PageUp/PageDown; steps sized sensibly per setting (FOV 1°, exposure 0.05 or 0.1, percentages 5% or 1%, tp distance 0.1m, shoulder 0.01m — verify real step values from code/registry; document; use real if present else proposed and marked).
- Default markers on tracks; dirty row markers; revert/reset semantics per shell.
- Diagrams update live from staged values (prototype) and never block input; they must be `aria-hidden` or given text equivalents; the numeric readouts carry the real value.
- Flash safety copy must never imply it reduces positional shake; ensure tooltip/callout states the truth. Avoid fear-based or clinical-sounding labeling; respectful, clear language.
- Toggle ON/OFF clear; gamepad left/right adjusts focused slider, A on toggle.
- Ensure no flashing animation in the UI itself that could bother photosensitive players — especially in the preview diagrams/meters; keep animations smooth and within safe luminance deltas; reduced-motion support.

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: projection module stacks diagrams above controls or side-by-side compactly; all 11 rows reachable by scroll; footer pinned; no clipped diagrams.
- At 140% scale: diagram labels/degree readouts don't overlap controls; help text wraps cleanly.
- Ultrawide: cap module and row widths; keep diagrams proportionate (e.g. SVG viewBox); no giant stretched canvases.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Table of all 11 rows: ID, label, control, unit/format, default, min/max, default tick, help text, proposed step size (verified vs proposed).
- Diagram specs: what each preview shows, how it maps to value (formula/ranges), what is purely illustrative, accessibility text equivalents.
- Actions & modal flows; staged dirty model.
- Binding list: `set.search`, `set.dirty` (tab content mostly static rows + controller state).
- Safety copy review: exact wording for flash safety callout, verified against registry help.

---

## 8. RmlUi 6 mapping notes

- SVG inline is ideal for cone/tone curve/boom diagrams; if the RmlUi build lacks inline SVG support, provide pre-rendered PNG sprite frames or implement as RCSS shapes with a documented fallback. Flag this decision and asset sizes clearly.
- If diagrams animate with value changes, use controller-driven transforms/redraw or prebuilt frames; document approach and performance impact (should remain <0.4ms/frame).
- Slider/toggle reuse from shell; callout component from base kit.
- Tooltip long-text clipping and z-order.
- Reduced-motion behavior.

---

## 9. Deliverables

```text
design/rmlui/08_settings_camera/
  index.html
  styles.css
  app.js
  assets/                    ← cone/tone/boom diagrams (SVG or PNG), icons
  screenshots/
    1920x1080_default.png
    1920x1080_fov_changed_dirty.png
    1920x1080_exposure_extreme.png
    1920x1080_flash_safety_focus.png
    1920x1080_third_person_changed.png
    1920x1080_hover_focus.png
    1920x1080_search_empty.png
    1920x1080_reset_confirm.png
    1920x1080_applied_toast.png
    1280x720_default.png
    2560x1440_default.png
    3440x1440_default.png
    scale-080.png
    scale-140.png
    state_gallery.png
  NOTES.md
```

---

## 10. Acceptance checklist

- [ ] All 11 camera settings present with exact real labels/ranges/defaults/help and correct units.
- [ ] Projection module (FOV cone + exposure curve) is genuinely tied to staged values, legible, and crisp at all scales.
- [ ] Combat feel grouped clearly; Flash safety is visually distinct and copy accurately states it caps only flashes + roll and never reduces positional shake.
- [ ] Third-person boom diagram + combat zoom toggle designed.
- [ ] All required states rendered and interactive; dirty/apply flow works.
- [ ] Keyboard/gamepad focus order and slider adjust behavior documented; no UI flashing hazards.
- [ ] 1280×720 → 3440×1440 + 80/100/140% verified with zero clipping.
- [ ] At least two critique/fix passes after visual inspection.
- [ ] `NOTES.md` complete with data/figure/diagram/action contract, RmlUi mapping, fallback plans, assets.
