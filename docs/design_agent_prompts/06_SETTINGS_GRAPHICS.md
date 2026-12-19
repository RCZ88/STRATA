# 06 — SETTINGS: GRAPHICS TAB (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `05_SETTINGS_SHELL_AND_ROWS.md`. Reuse the shell, row, footer, modal and toast components defined there; this prompt designs only the **Graphics tab content + its visual identity + its states** inside that shell.
> **Output folder:** `design/rmlui/05_settings_graphics/`

---

## 1. Assignment

Design the **Graphics** tab of System Settings: the rendering fidelity control room. It must make 13 technical rendering settings understandable at a glance, make the **Master graphics profile** preset feel like a first-class mode selector, and look like a precision render-pipeline instrument — not a flat list of toggles.

---

## 2. Real settings (authoritative — from `SettingsRegistry.java`)

Use these exact labels, defaults, ranges and help meanings. Verify option strings/casing against `Settings.java` constants before finalizing copy.

| Setting ID | Label | Type / options | Default | Range / options detail | Help / behavior |
|---|---|---|---|---|---|
| `graphics.qualityTier` | Master graphics profile | OPTION | `medium` | `low`, `medium`, `high`, `ultra`, `custom` | One-click preset that sets every graphics setting coherently. Shows `CUSTOM` the moment any single row is changed. |
| `graphics.renderScale` | Render scale | NUMBER % | 100% | 100 (range 50–100) | Renders the 3D scene at this fraction and upscales. Lower it for stable frame time. |
| `graphics.shadowQuality` | Shadow quality | OPTION | `HIGH` | `OFF / LOW 1024 / HIGH 2048 / ULTRA 4096` (use exact `Settings.SHADOW_QUALITY` values) | Cascaded shadow-map resolution. |
| `graphics.voxelGiQuality` | Voxel GI quality | OPTION | `OFF` | `OFF / STANDARD / HIGH` (`Settings.GI_QUALITY`; HIGH = 2x rays) | Indirect light re-uploads. Strongest on discrete GPUs. |
| `graphics.bloomQuality` | Bloom quality | OPTION | `STANDARD` | `OFF / STANDARD / HIGH` (`Settings.BLOOM_QUALITY`; HIGH = wider, brighter) | Emissive glow pass. |
| `graphics.bloomIntensity` | Bloom intensity | NUMBER % | 100 | 0–200% | Scaling of the bloom tier's base amount. 100 = engine default. |
| `graphics.ssr` | Screen-space reflections | BOOL | ON (true) | — | Water and metal reflect the scene. Heavy at ULTRA. |
| `graphics.gtao` | Ambient occlusion | BOOL | ON (true) | — | Contact shadowing in corners and under props. |
| `graphics.taa` | TAA + Sharpen | BOOL | ON (true) | — | Smooths voxel edges. Test OFF if pixel art softens. |
| `graphics.sharpenStrength` | Sharpen strength | NUMBER % | 100 | 0–200% | 0–200% RCAS sharpening. 100 = engine default. |
| `graphics.pom` | Parallax (POM) | BOOL | OFF (false) | — | Depth on 16x16 tiles. **Requires a world reload** (restart-required flag = true). |
| `graphics.fog` | Volumetric fog | BOOL | ON (true) | — | Atmospheric depth and weather haze. |
| `graphics.vignette` | Vignette | BOOL | ON (true) | — | Subtle screen-edge darkening. |

**Tab actions:** `nav.*` tabs, `nav.pause` close/back, `set.apply`, `set.revert`, `set.reset`.
**Bindings:** `set.search`, `set.dirty` (plus per-row staging state handled by shell).

---

## 3. Layout & visual concept

Use the shared settings shell (header/search, left category rail with `GRAPHICS` active, scrollable content, pinned footer with `APPLY / REVERT / RESET / CLOSE`, dirty badge).

**Graphic identity:** the render pipeline as a **signal chain / optics bench**:
- A hero **Master Profile module** above the rows: four coherent preset cards/segments `LOW · MEDIUM · HIGH · ULTRA` plus a `CUSTOM` state badge that only appears when active. Show a short line of what the tier targets (real facts only, e.g. relative cost/fidelity notes from existing docs — do not invent benchmark numbers). The active preset has a strong illuminated selector treatment; `CUSTOM` shows when overridden with a subtle explanation `Individual rows differ from the MEDIUM preset.` (or current base).
- Optionally a small **pipeline strip** diagram (shadows → GI → reflections/AO → bloom/sharpen → upscale/post) as informational context, with setting dots that reflect current values. This is a diagram, not fake controls; mark it informational in NOTES.md and keep it accessible (aria-hidden or text equivalent). It must adapt to current values in the prototype.
- Rows grouped into labeled sections, e.g.:
  1. **PROFILE** (qualityTier)
  2. **RESOLUTION & PERFORMANCE** (renderScale)
  3. **LIGHT & SHADOWS** (shadowQuality, voxelGiQuality, ssr, gtao, fog, vignette)
  4. **POST-PROCESSING & IMAGE** (bloomQuality, bloomIntensity, taa, sharpenStrength)
  5. **DEPTH DETAIL** (pom, with `RELOAD WORLD` badge)
  (Choose the clearest grouping; document rationale. Each row still shows its real label, help text and control.)
- The `pom` row must clearly carry a **RESTART / RELOAD WORLD** badge with tooltip `Requires a world reload to rebuild tile depth maps` (or exact help) and visually distinct staged state.
- Keep density readable: no cramped rows; use the component kit row with two-line help where needed.

**Search mode:** filtering by label/help/id should work in the prototype. Show match count and a designed no-results state. Preset row may always stay at top or hide if no match — define consistent behavior with the shell spec.

---

## 4. Required states to render

1. **Default / clean** — `MEDIUM` profile active, render-scale slider at 100, all defaults, footer Apply disabled, dirty badge clean.
2. **Preset changed (dirty)** — e.g. user selects `HIGH` or `ULTRA`: preset selector active, affected rows update in the prototype; dirty badge `UNSAVED CHANGES`; Apply/Revert enabled; dirty markers on rows that differ from applied config.
3. **Custom profile** — user edits `Bloom intensity` or `Render scale` after a preset: profile shows `CUSTOM` with explanation; that row dirty.
4. **POM staged on** — row shows restart/reload badge + dirty state, with tooltip; footer may show a contextual note that a world reload will be requested.
5. **Hover + focus-visible** — on preset card, on a slider, on an option segmented control, and on a toggle (show keyboard focus ring clearly).
6. **Slider dragging** — e.g. render scale / sharpen strength with live value readout and focus state.
7. **Dropdown/open segmented hover states** if used for tier/option controls.
8. **Search active** (`shadow` or `bloom`) and **no results**.
9. **Reset defaults confirm** — shared modal `RESET ALL SETTINGS?` from the shell, rendered in context.
10. **Applied success toast** — `SETTINGS APPLIED` in context.
11. **Reduced-motion note** in NOTES.

---

## 5. Interactions, rules & edge cases

- Selecting a Master profile stages all graphics rows to that preset; any manual edit afterwards switches display to `CUSTOM` while keeping the preset as the base for comparison. `CUSTOM` is not a clickable preset that resets anything — design it as a status/option that appears in the selector only when applicable (follow real registry option list: `low, medium, high, ultra, custom`; if the implementation allows selecting `custom`, define its behavior honestly or mark it display-only — state in NOTES).
- Sliders: drag live readout, keyboard left/right fine steps, Home/End min/max, focus ring, default tick (`100%` on bloom/sharpen, `100%` render scale), double-click or reset affordance optional (mark proposed if add).
- Toggles: click/Space/Enter, clear ON/OFF text + icon/shape, pressed/focus states.
- Options: segmented control for short option sets; keyboard arrows change selection; disabled options show reason.
- All changes stage per shell rules; no setting takes effect in the prototype world, but UI state must behave consistently (dirty state, apply clears dirty, revert restores applied values, reset stages defaults).
- Help text for every row must be present (use real registry help; can be shortened only if full text available via tooltip — do not lose meaning).
- No fake FPS counters or invented GPU stats in this tab unless clearly labeled sample and not presented as live measurement. Prefer a small honest note like `CHANGES APPLY THROUGH THE FOOTER · PRESET VALUES FROM SETTINGS REGISTRY` instead of fake numbers.

---

## 6. Responsive & scale

- Render at 1920×1080 baseline plus 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: hero preset module stays usable (may become 2×2 cards or compact segmented row); row controls can wrap below labels; no horizontal scroll; scrollable content works with pinned footer.
- At 140% scale: verify help text wrapping and control alignment, footer visibility, no clipping in dropdowns.
- Ultrawide: cap content width so sliders/rows don't stretch across 1600px; use shell margins.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Table of all 13 rows: ID, label, control variant, value display format (percentage, option label, ON/OFF), default, dirty/restart rules, help text source, binding names (`graphics.*`), and mock state transitions in prototype.
- Master profile behavior: preset → row values table for the prototype (use plausible coherent values consistent with registry defaults/options; clearly mark preset value maps as illustrative where the engine's exact preset tables are not read from code — or read the preset logic in SettingsRegistry/Settings and use real values).
- Actions used and modal flow.
- Accessibility notes: controls labelled, focus order, slider ARIA-equivalent info for RmlUi (role, value text), live announcements.

---

## 8. RmlUi 6 mapping notes

- Preset cards/segmented control: RCSS or custom decorator for illuminated active state; specify gradient/border/shadow recipes.
- Pipeline strip: inline SVG/PNG or RCSS boxes+textures; ensure it scales crisply and does not become an unmaintainable DOM explosion.
- Slider/toggle/segmented styling states; note any RmlUi widget styling constraints and fallback custom decorator plans.
- Dropdown z-order in scrollable content risk (same as shell).
- Restart badge icon asset + color pairing (icon+label, never color-only).
- Animations: preset selection transition 120–180ms, toggle 100–140ms, dirty marker fade 100ms; reduced-motion fallback.

---

## 9. Deliverables

```text
design/rmlui/05_settings_graphics/
  index.html
  styles.css
  app.js
  assets/
  screenshots/
    1920x1080_default.png
    1920x1080_preset_dirty.png
    1920x1080_custom_profile.png
    1920x1080_pom_restart_badge.png
    1920x1080_hover_focus.png
    1920x1080_slider_dragging.png
    1920x1080_search_results.png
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

- [ ] All 13 Graphics settings present with exact real labels/ranges/defaults/help; no invented rows, no omitted rows.
- [ ] Master profile module feels first-class and truthfully handles `CUSTOM`; POM has clear reload-required badge.
- [ ] Tab clearly reuses shared shell/rows/components while adding a distinctive render-pipeline identity.
- [ ] Clean, dirty, custom, restart-badge, hover, focus, dragging, search, no-results, reset-confirm, toast states all rendered.
- [ ] Footer pinned and functional in prototype; staged change flow works interactively.
- [ ] Keyboard/gamepad focus order & focus rings visible; slider keyboard adjustment described.
- [ ] 1280×720 → 3440×1440 and 80/100/140% verified; zero clipping.
- [ ] At least two visual critique/fix passes after inspecting screenshots.
- [ ] `NOTES.md` complete with data table, preset maps, binding/action contract, RmlUi mapping, asset manifest, sample-data disclosures.
