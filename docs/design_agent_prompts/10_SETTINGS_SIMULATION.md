# 10 — SETTINGS: SIMULATION TAB (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `05_SETTINGS_SHELL_AND_ROWS.md`. Reuse the shared shell, rows, footer, modals and toasts.
> **Output folder:** `design/rmlui/09_settings_simulation/`

---

## 1. Assignment

Design the **Simulation** tab: world time scale, freeze world clock, and autosave cadence. It has only **three real settings**, so the challenge is to make a sparse tab feel deliberate and instrument-like — not empty, not padded with fake controls. Compose it as a **world clock / simulation cadence instrument** with rich, honest diagrams and explanatory copy around the three controls.

---

## 2. Real settings (authoritative — from `SettingsRegistry.java`)

| Setting ID | Label | Type | Default | Range / options | Help / behavior |
|---|---|---|---|---|---|
| `sim.timeScale` | World time scale | OPTION | `100%` | `50%`, `75%`, `100%`, `150%`, `200%` | World tick multiplier — the sim step scales by this factor. Applies live. |
| `sim.freezeTime` | Freeze world clock | BOOL | OFF (false) | — | World clock, mob brains and machines idle; the player stays live. |
| `sim.autosaveSec` | Autosave cadence | NUMBER sec | 60 s | 30–300 s | Seconds between autosaves (30..300). Help also notes "Off/0 still uses the command" — verify actual behavior in code; if 0/off is not reachable on the slider (min 30), keep help truthful and note this in NOTES; prototype shows 30–300 range with default 60). |

**Actions:** shared `set.apply`, `set.revert`, `set.reset`, `nav.*`, `nav.pause`.
**Bindings:** `set.search`, `set.dirty`.

Legacy shell text: `WORLD CLOCK, TICK SCALE AND AUTOSAVE CADENCE - APPLIES LIVE` (title `SYSTEM SETTINGS // SIMULATION`). Keep truthful live/staged wording consistent with the shell.

---

## 3. Visual concept & layout

**Identity:** a **chronometer / simulation governor** module.

**Hero "WORLD CLOCK" module (top):**
- A beautiful clockwork/survey chronometer illustration (SVG/PNG or CSS shapes) with concentric tick rings or a horizon dial; reflects the staged `World time scale` visually (e.g. tick ring speed/indicator, a dial showing `0.5× · 0.75× · 1.0× · 1.5× · 2.0×`). Make clear these are explanatory diagrams; do not show fake in-game time/date as if live unless labeled sample.
- Large **Time scale segmented control** (`50% / 75% / 100% / 150% / 200%`) with current value readout (e.g. `1.00×` or `100%`) and a small descriptive line: `WORLD TICK MULTIPLIER — THE SIM STEP SCALES BY THIS FACTOR.`
- A tasteful horizontal scale/ruler mapping the five options, with `100%` marked as default/canon anchor.

**Second module — "WORLD CLOCK GOVERNOR / FREEZE":**
- `Freeze world clock` presented as a prominent but careful toggle row/panel with a snow/pause/clock icon and clear explanation: `World clock, mob brains and machines idle; the player stays live.`
- When ON, show a distinct active state/warning-accent panel ("SIMULATION HELD — PLAYER REMAINS LIVE") — icon + label, not color-only.
- Design the panel so it's obvious this is deliberate, not a visual error.

**Third module — "AUTOSAVE CADENCE":**
- `Autosave cadence` slider 30–300 s with ticks at meaningful marks (`30`, `60` default, `120`, `180`, `300`), unit `s`, live readout, default tick at 60. Optional cadence timeline diagram showing saves at intervals over a 5-minute ruler that rescales with value (purely illustrative, clearly derived from cadence), plus microcopy `SECONDS BETWEEN AUTOSAVES (30..300)`.
- Keep real setting rows (shared component) with label/help/control so accessibility/keyboard/default/dirty rules are consistent. You may combine the hero modules with the setting rows or make hero modules contain the controls while still showing label + help — do not duplicate controls confusingly; document the model.

**Layout:** because content is light, use a composed vertical stack with generous breathing room and strong panel framing; on wide screens, optionally a two-column split (left: clock dial + time scale; right: freeze governor + autosave cadence) within max content width. Do not fill the empty space with unrelated fake modules or marketing copy. A small informational footer strip can restate real behavior (`APPLIES LIVE THROUGH THE SETTINGS SHELL` etc.). Ensure the panel still sits correctly in the shell with footer pinned and scroll area.

---

## 4. Required states

1. **Default clean** — time scale 100%, freeze OFF, cadence 60s; clean footer; clock dial at canon 1.00×.
2. **Time scale changed (dirty)** — e.g. 150% selected; dial/ruler updates, dirty badge, Apply/Revert enabled, row dirty marker.
3. **Freeze ON** — governor active state with held/amber visual + icon/label; note explaining player stays live.
4. **Autosave cadence changed** — e.g. 180s with timeline updating; slider focus/drag state, readout updated.
5. **Hover / focus-visible** on segmented option, toggle, slider; distinct states.
6. **Extreme combination** — 200% + freeze off + 30s cadence; still coherent and readable.
7. **Search active** (`clock`, `autosave`) and **no results**.
8. **Reset defaults confirm** in context.
9. **Applied success toast**.
10. **Reduced-motion variant** — chronometer animation calmed/static.

---

## 5. Interactions & rules

- Time scale segmented control: click/keyboard arrows/Home/End; selection has strong active state; optionally preview the tick dial animated when changed but no infinite distracting motion.
- Freeze toggle: click/Space/Enter; ON/OFF text + icon; clear active treatment; no hidden auto-unfreeze.
- Autosave slider: drag, keyboard arrows/PageUp/PageDown/Home/End; step size per real registry (verify; likely 1s or 5s — document real or proposed step), default tick 60, unit label `s` / `SEC`.
- All staged through shell; Apply/Revert/Reset behave consistently; help texts real.
- Explain live semantics honestly: registry help says applies live, while shell stages through Apply. Verify actual `Screens.java` behavior and make copy truthful in NOTES and design (e.g. footer `APPLY` commits staged changes and applies live). Flag any inconsistency for the implementation agent.
- No fake "next autosave in 00:47" countdown unless implementation provides real data; if you include a cadence timeline, clearly mark it as illustrative and static-derived, not live telemetry.
- Keyboard/gamepad focus order documented; focus visible.

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: stack modules single-column; dial scales down but remains legible; sliders/segmented controls fit; no horizontal scrolling.
- At 140% scale: dial and module headers don't clip; 5-option segmented control still fits (allow wrap or compact labels if needed while preserving readability).
- Ultrawide: max width cap, don't stretch chronometer across full 3440px.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Table of all 3 settings: ID, label, control, options/range, default, unit, help, step (verified/proposed).
- Hero module behavior mappings (dial angle/speed/ruler → timeScale values; freeze active panel; autosave timeline formula).
- Actions (`set.apply/revert/reset`, `nav.*`) and modal flows.
- Bindings (`set.search`, `set.dirty`).
- Explanatory vs interactive elements clearly separated; sample/demo disclosures.
- Any code-verified notes on live vs staged behavior and autosave help wording.

---

## 8. RmlUi 6 mapping notes

- Chronometer dial: prefer prebuilt SVG/PNG at @2x or RCSS shapes if the build supports; if animated, use controller-driven transforms (prefer CSS transform/opacity over layout) or stepped frames; document performance and fallback.
- Segmented control, toggle, slider reuse shell/kit; note any custom styling for large hero variants.
- Module frames, hairlines, brackets via RCSS/decorators consistent with system.
- Reduced-motion variant; accessibility text alternatives for diagrams.
- No CSS features unsupported by RmlUi build without fallback; list all.

---

## 9. Deliverables

```text
design/rmlui/09_settings_simulation/
  index.html
  styles.css
  app.js
  assets/                    ← chronometer dial/art, icons
  screenshots/
    1920x1080_default.png
    1920x1080_timescale_changed_dirty.png
    1920x1080_freeze_on.png
    1920x1080_cadence_dragging.png
    1920x1080_extreme_combo.png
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

- [ ] All 3 simulation settings present with exact labels/options/ranges/defaults/help; no invented settings/rows.
- [ ] Sparse tab feels intentional and premium through composition and informative, honest diagrams — not padded with fake controls.
- [ ] Time scale dial/ruler and freeze governor active state are visually distinct, accessible (icon+label), and tied to staged values.
- [ ] Clean, dirty, freeze-on, dragging/focus, search/no-results, reset confirm, toast states all rendered.
- [ ] Live-vs-staged wording truthful; autosave help discrepancy handled honestly and noted.
- [ ] Keyboard/gamepad focus + reduced-motion documented.
- [ ] 1280×720 → 3440×1440 + 80/100/140% verified; zero clipping.
- [ ] At least two critique/fix passes after visual inspection.
- [ ] `NOTES.md` complete with data/action/diagram contracts, RmlUi mapping, assets, risks.
