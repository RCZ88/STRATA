# 04 — PAUSE MENU (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the frontend-design skill.
> **Output folder:** `design/rmlui/03_pause/`

---

## 1. Assignment

Design the **in-game pause menu** that appears when the player presses Escape during play. It overlays the live 3D world (which must be visibly dimmed/blurred/vignetted, still alive in the background) and gives quick, confident access to resume, save, settings, controls, diagnostics, codex, and safe exit paths.

It must feel like part of the same cover-system as the main menu, but clearly an **in-session instrument pause panel** — compact, fast to scan, low friction to resume.

---

## 2. Real content, actions & sources

Inspect:
- `src/main/java/bf/ui/prod/Screens.java` (pause actions, save status text, unsaved-state logic)
- `src/main/resources/ui_documents/prod/pause.json` (existing structure/content)
- `src/main/resources/ui_documents/prod/confirm.json`
- `src/main/java/bf/Main.java` (pause state, save/quit behaviors, diagnostics screen)
- `src/main/resources/ui_theme.json`, `src/main/resources/fonts/`
- Legacy prototype `src/main/resources/rmlui/pause_menu.rml`

**Authoritative menu actions:**

| Button | Action ID | Notes / behavior to communicate |
|---|---|---|
| CONTINUE | `nav.continue` | Primary action; also Esc resumes. Resume must feel instant (no slow exit animation blocking input) |
| SETTINGS | `nav.graphics` | Opens settings shell |
| CONTROLS | `nav.controls` | Opens controls/keybinds |
| PERFORMANCE DIAGNOSTICS | `pause.diagnostics` | Opens in-game diagnostics/overlay screen |
| CODEX | `nav.codex` | Opens codex/guide |
| SAVE WORLD | `pause.save` | Saves immediately; must show saving progress and honest success/error feedback |
| MAIN MENU | `nav.mainMenu` | If there are unsaved changes, must warn/confirm and offer to save first; otherwise returns to main menu |
| SAVE AND QUIT | `pause.savequit` | Save-first quit; confirm if needed by save failure/unsaved state |

**Live binding:** `pause.saveStatus` — displayed in the status strip (e.g. `SAVED — 2 MIN AGO`, `UNSAVED CHANGES`, `SAVING…`, `SAVE FAILED — CHECK DISK`).

**Keyboard hint copy from legacy:** `[E] INVENTORY WORKSPACE   [ESC] RESUME` — keep discoverable reminders, localized as needed; use styled key glyph chips rather than plain bracketed text.

Additional real status info to surface if available (check code; otherwise omit rather than fake):
- current game mode / world name or seed
- persistence state / region
- gamepad connection indicator
- build/version string
- last save timestamp
- play session time (optional)

---

## 3. Visual concept & composition

**Backdrop treatment:** the live world stays visible behind the pause layer, but with a deliberate separation stack:
- a dark translucent scrim (`overlay-scrim` / veil tint from `ui_theme.json`),
- a soft radial vignette drawing focus toward the panel,
- optional subtle blur/saturation reduction if the render path supports FBO blur (document fallback if not),
- fine grain/scanline overlay at low alpha.

Avoid a generic centered dark box. Preferred composition:
- **Left-anchored instrument panel** (roughly 480–560px wide) vertically centered or slightly below center, with a glass/framed surface, corner survey brackets, brass hairline edge, and a top brand strip (`STRATA` small lockup + strata bands + `THE LIVING GRID`).
- On the right/lower-right, a slim **status strip / world telemetry card** that floats directly over the world (not inside the button panel): pause title (`PAUSED // SURVEY SUSPENDED`), save status with icon, world/mode, input hints, version.
- Alternatively a wider two-column panel if it reads better at 720p; the button column should remain compact and every action visible without scrolling at 1280×720.

**Panel header:**
- Small STRATA lockup row with strata-bands motif.
- Large `PAUSED` status heading in display typography, with a micro status line such as `SIMULATION SUSPENDED // WORLD CLOCK HELD` if true, or `PAUSED`.
- A thin live status LED (amber when paused).

**Button hierarchy:**
- `CONTINUE` primary, with a subtle survey-bracket/filled accent treatment and a prominent key hint `ESC`.
- Group the other actions by intent with quiet engraved micro-headers:
  - **CONFIGURE** — SETTINGS, CONTROLS, PERFORMANCE DIAGNOSTICS
  - **REFERENCE** — CODEX
  - **SESSION** — SAVE WORLD, MAIN MENU, SAVE AND QUIT
- Each row can carry a small icon, label, and trailing key/gamepad hint where real; keep hit area ≥ 44px.
- `SAVE WORLD` displays current save status or a trailing state (`SYNCED`, `UNSAVED`, `BUSY`).
- `MAIN MENU` and `SAVE AND QUIT` are visually quieter/destructive-aware (not bright primary); still fully legible.

**Status strip (right or bottom):**
- Save status pill with icon + text (never color-only): e.g. green check `SAVED`, amber dot `UNSAVED CHANGES`, spinner `SAVING…`, red warning `SAVE FAILED`.
- World/mode info (only real fields).
- Key hints: `[E] INVENTORY WORKSPACE` and `[ESC] RESUME`; gamepad hints if connected.
- Version/build string.

---

## 4. Required states & modals

Render and design:
1. **Default paused (saved state)** — status shows saved/last save time.
2. **Unsaved changes state** — amber `UNSAVED CHANGES` status; `SAVE WORLD` emphasized; `MAIN MENU` warns before leaving.
3. **Saving in progress** — Save World row shows busy/spinner state and is disabled from double-fire; status `SAVING…`.
4. **Save success toast** (within pause or global toast layer) — `WORLD SAVED` with icon, auto-dismiss.
5. **Save failure state** — red/error status with clear reason and retry; do not silently drop failure.
6. **Hover** on a secondary button and on Continue; **focus-visible** on Continue and a secondary row (must read clearly over world).
7. **Pressed** state.
8. **Confirm modal — return to main menu / save-first** (shared confirm modal): title `RETURN TO MAIN MENU?` or `UNSAVED PROGRESS`, body explaining unsaved changes; actions: primary `SAVE & EXIT` (or `SAVE & CONTINUE`), secondary `CANCEL`, and a quiet danger action `LEAVE WITHOUT SAVING` only if the game supports it. Map to confirm actions legibly; document proposed vs existing actions.
9. **Confirm modal — save & quit** if required.
10. **Diagnostics overlay preview** (optional context frame so the handoff looks cohesive; full diagnostics is not this page's job).
11. **Reduced-motion variant**.

---

## 5. Interaction & input contract

- `Esc` toggles pause closed (resumes); if the confirm modal is open, `Esc` cancels the modal first.
- Full keyboard & gamepad navigation: Up/Down or D-pad/stick, Enter/A activate, B/Esc back, shoulder buttons may switch groups but there is only one list; ensure wrap-around and clear focused row.
- Default focus on `CONTINUE` every time pause opens.
- All buttons fire at most once per press; disabled/busy buttons ignore clicks/keypresses and explain why via tooltip or status line.
- `E` while paused should be documented according to real InputController behavior: the legacy copy promises `[E] INVENTORY WORKSPACE`. Design the pause panel to accommodate an `INVENTORY` shortcut hint row: if `E` opens inventory from pause, reflect that; the implementation maps the real action. (Coordinate with prompt 12 for the inventory workspace transition; do not invent a fake button — treat the hint as a keyboard shortcut if supported.)
- Clicking outside the panel must **not** accidentally resume or click through to the world; a deliberate scrim click does nothing unless implementation specifies close-on-backdrop (prefer no accidental resume).
- When pause is open, gameplay input is suppressed (cursor released, weapons don't fire).
- Save action feedback: immediate pressed state → saving state → toast + status update; no input lockups.
- Motion: panel enters 180–240ms ease-out + slight rise/scale; scrim fades 160–200ms; exit must be ≤120ms so resuming feels instantaneous. Reduced motion removes slide/scale, keeps opacity.
- Audio cue spec (document): open/close whoosh/valve, button hover/click using existing UI sounds.

---

## 6. Responsive & scale

- Render at 1280×720, 1920×1080, 2560×1440, 3440×1440 and 80/100/140% UI scale.
- At 1280×720 all 8 actions + header + status must fit without scrolling or cramped spacing; if a two-column layout is used, collapse gracefully (e.g. status strip becomes a bottom bar) — document breakpoint behavior.
- On ultrawide, anchor the panel left-of-center or left within safe margins and let the world breathe on the right; keep panel width capped (~560px) and status card width capped.
- Text must remain legible over the brightest plausible world frame: verify contrast with the scrim applied.

---

## 7. Data, bindings & action contract (for NOTES.md)

Include:
- Table of every button with action ID, enabled rules, confirm requirement, focus index.
- `pause.saveStatus` state machine: values and visual mappings (`SAVED`, `UNSAVED`, `SAVING`, `ERROR` + detail), including icon + label pairing.
- Real data fields used vs sample/demo values in the prototype.
- Behavior of `E` shortcut, `Esc` layer rules, and click-through prevention.
- Proposed new actions if any (e.g. open inventory from pause) clearly marked as proposals.

---

## 8. RmlUi 6 mapping notes

- Scrim/grain/vignette layers over the live world — specify exact alpha values and CSS recipes; note whether blur needs an FBO pass or should be a static dim fallback.
- Panel glass/frame effect: gradients + border + box-shadow + pseudo-element brackets if RCSS supports; otherwise custom decorator/ninepatch texture — specify which.
- Save spinner/busy state animation: CSS/document animation vs controller-driven progress-bar class; reduced-motion fallback.
- Toast and modal layers belong to shared components (prompt 20); document z-order: pause panel < confirm modal < toast? (Decide and state clearly; toasts should be above pause but not blocking modal.)
- Focus management and Esc layer priority must match the implementation's root event routing; note key handling expectations.

---

## 9. Deliverables

```text
design/rmlui/03_pause/
  index.html
  styles.css
  app.js
  assets/                      ← backdrop mock, icons/glyphs, textures
  screenshots/
    1920x1080_default_saved.png
    1920x1080_unsaved.png
    1920x1080_saving.png
    1920x1080_save_error.png
    1920x1080_hover_focus.png
    1920x1080_confirm_main_menu.png
    1920x1080_save_toast.png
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

- [ ] Clearly belongs to the STRATA visual system and feels like a premium in-game pause overlay.
- [ ] All 8 authoritative actions present with real action IDs; primary/secondary/quiet hierarchy is clear.
- [ ] Save status is honest, icon+label paired, with saved/unsaved/saving/error variants designed.
- [ ] World backdrop dimming keeps the panel legible while the world remains visible.
- [ ] `[E] INVENTORY WORKSPACE` and `[ESC] RESUME` hints rendered as key glyph chips; gamepad equivalent shown.
- [ ] Confirm modal for leaving/save-first is designed with clear consequences and focus trap.
- [ ] Esc behavior & click-through prevention documented; no accidental resume on backdrop click.
- [ ] Fit at 1280×720 with no scroll; all required viewports/scales rendered and checked.
- [ ] At least two visual critique/fix passes after viewing screenshots.
- [ ] `NOTES.md` complete with bindings/state machine, RmlUi mapping, asset manifest, sample-data disclosures.
