# 07 — SETTINGS: DISPLAY TAB (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `05_SETTINGS_SHELL_AND_ROWS.md`. Reuse the shared shell, rows, footer, modals and toasts.
> **Output folder:** `design/rmlui/06_settings_display/`

---

## 1. Assignment

Design the **Display** tab: window mode, resolution, refresh rate, monitor, UI scale, frame cap, VSync, and preferred GPU adapter. This is the most safety-critical settings surface because display changes can blank or misconfigure the player's screen. It must make the **candidate-mode confirmation with 12-second countdown** unmistakable, and it must present the **four GPU facts** honestly and separately without conflating them.

---

## 2. Real settings & live facts (authoritative)

From `SettingsRegistry.java` and display view-model bindings:

### Settings rows

| Setting ID | Label | Type / format | Default | Detail / behavior |
|---|---|---|---|---|
| `display.uiScale` | UI scale | OPTION | `125%` | Options `100%`, `125%`, `150%`, `175%`, `200%`. Help: high-DPI laptops — keep 125% or larger for readable text; 200% for TV. Applies live (but staged through shell). |
| `display.frameCap` | Frame rate cap | NUMBER | 60 FPS | Range 30–240 (help: `0 = uncapped`; verify real UI handling of 0; present numeric readout + unit `FPS`). Help: a cap adds stability on hybrid laptops. |
| `display.vsync` | VSync | BOOL | OFF (false) | Applies live; prefer frame cap for sub-refresh latency. |
| `display.mode` | Window mode | OPTION | `windowed` | `windowed`, `borderless`, `fullscreen` (verify exact display labels from code). Applied through the 12-second confirmation flow. |
| `display.resolution` | Resolution | OPTION | first available (prototype sample e.g. `1920x1080` or `2560x1440`) | Dynamic list `resOptions` from detected monitor modes. Applied through 12-second confirmation flow. |
| `display.refresh` | Refresh rate | OPTION | first available (sample e.g. `60 Hz`) | Dynamic list `hzOptions`. Applied through 12-second confirmation flow (fullscreen). |
| `display.monitor` | Display | OPTION | `DISPLAY 1` | Dynamic `monOptions`; which monitor owns fullscreen. |
| `display.gpuMode` | Preferred GPU | OPTION | `savedGpuModeOption()` (e.g. Auto / detected adapters) | Hybrid laptops: adapter for the game. Driver chosen before game starts — APPLY, then SAVE + RESTART. Restart-required flag true. |

> For dynamic option lists in the prototype, derive plausible real-looking lists (e.g. `1280x720 … 3840x2160`; `60 Hz / 120 Hz / 144 Hz / 165 Hz`) and clearly note in `NOTES.md` that they are **sample values standing in for real driver/monitor enumeration** (`resOptions`, `hzOptions`, `monOptions`, GPU adapter options).

### Live facts & bindings

- `disp.current` — current active display mode/resolution summary, e.g. `WINDOWED · 1920×1080 · 60 HZ` (prototype sample).
- `disp.monitors` — monitor list summary, e.g. `DISPLAY 1 · 2560×1440 · 165 Hz / DISPLAY 2 · …`.
- **GPU four facts (never conflated):**
  - `disp.gpuSaved` — saved preference (what the player chose / config file says).
  - `disp.gpuDriver` — driver availability / what the driver exposes.
  - `disp.gpuDetected` — detected adapters (hardware enumeration).
  - `disp.gpuActive` — active renderer (`glGetString(GL_RENDERER)` in real runtime).
- `disp.gpuRestartPending` — visibility flag controlling the restart-pending banner/CTA.
- `set.search`, `set.dirty`.

### Actions

- `set.applyDisplay` — **TRY CANDIDATE MODE** (applies staged display mode/resolution/refresh and opens the 12-second confirmation modal).
- `set.apply`, `set.revert`, `set.reset`, `nav.*`, `nav.pause`.
- `gpu.restartNow` — `APPLY & RESTART (SAVES WORLD FIRST)` when GPU preference restart is pending.
- Confirm modal actions for display countdown: `confirm.keep` (`KEEP`) and `confirm.revert` (`REVERT`), using `confirm.isDisplay` variant (and shared confirm actions for generic modals).

---

## 3. Visual concept & layout

**Identity:** the display subsystem as a **signal desk / monitor calibration board**.

**Top "CURRENT DISPLAY" module:**
- A schematic monitor frame showing the active mode facts from `disp.current` and a compact list of connected monitors (`disp.monitors`), styled like a hardware inventory readout. Do not fabricate live hardware in final product; in prototype use clearly-labeled sample data.
- Next to it, the **candidate vs current** state when display settings are staged: `CURRENT` (neutral/teal) vs `CANDIDATE` (amber, dashed/survey outline), e.g. `2560×1440 · 165 Hz · FULLSCREEN` pending. This makes the risky change explicit before the confirm overlay.

**Sections:**
1. **WINDOW & SCALING** — `display.mode`, `display.resolution`, `display.refresh`, `display.monitor`, `display.uiScale`.
   - Highlight the three display-transaction rows (`mode`, `resolution`, `refresh`) as a sub-group; when any of them changes from applied state, show a **candidate status bar** with a prominent `TRY CANDIDATE MODE` button (mapping to `set.applyDisplay`) and note `You will have 12 seconds to keep or revert this mode.`
   - Monitor/refresh controls may disable when `windowed` (verify real behavior; if not disabled in code, design info hint instead of disabling falsely — state in NOTES).
2. **PERFORMANCE** — `display.frameCap`, `display.vsync`.
3. **GPU ADAPTER** — `display.gpuMode` row + the **Four Facts** panel:
   - Four distinct, labeled cards/rows with icons:
     - `SAVED PREFERENCE` (`disp.gpuSaved`)
     - `DRIVER AVAILABILITY` (`disp.gpuDriver`)
     - `DETECTED ADAPTERS` (`disp.gpuDetected`)
     - `ACTIVE RENDERER` (`disp.gpuActive`)
   - Each fact has a one-line honest description of what it means, so players understand why they can differ.
   - Explanatory copy (from legacy note, adapt cleanly): the driver is chosen before the game starts; restart injects the mode into the new process and the game verifies GL_RENDERER afterwards. Never merge these into one "GPU: X" label.
   - When `disp.gpuRestartPending` is true, show a **restart banner/card** with amber/attention styling and `APPLY & RESTART (SAVES WORLD FIRST)` button (`gpu.restartNow`), plus a quiet note that the world is saved before restart. Design the pending state clearly (maybe within module, not modal).
- The footer keeps shared `APPLY / REVERT / RESET / CLOSE`. Because display transaction rows require `set.applyDisplay`, clarify in the UI/footer contextual note when there are staged display-mode changes: either footer Apply stays for non-display settings while the candidate module owns the display action, or footer primary morphs into `TRY CANDIDATE MODE` — pick one clear model and document it. **Never** silently apply display mode via `set.apply` without the confirm flow.

**Layout balance:** two-column composition inside content area on wide screens can work well: left settings column, right sticky-ish "CURRENT DISPLAY + GPU FOUR FACTS + CANDIDATE" instrument column; at 1280×720 collapse to single column stacked (facts before or after rows? Candidate/current near transaction rows). Ensure it fits the shell scroll model and pinned footer.

---

## 4. Required states & modals (render all)

1. **Default clean** — windowed, resolved/refresh defaults, current display module, GPU four facts with plausible sample values, no restart pending.
2. **Candidate staged** — e.g. mode `fullscreen`, resolution `2560×1440`, refresh `165 Hz` staged: candidate bar visible, `TRY CANDIDATE MODE` prominent, dirty badge active.
3. **Display confirmation countdown modal** (the centerpiece): scrim over the settings screen; dialog with:
   - title e.g. `KEEP THIS DISPLAY MODE?`
   - candidate summary (mode · resolution · refresh · monitor) vs current.
   - a visual **countdown** (ring or horizontal drain bar) showing `12` → seconds, with mono readout; countdown ticks; clear explanation `Reverting automatically in 12 seconds…` (exact real behavior: 12-second confirmation flow).
   - actions: `KEEP` (primary, `confirm.keep`) and `REVERT` (secondary/danger-aware, `confirm.revert`); Esc/keyboard focus trap; focus starts on `KEEP` (or per real safety) — document.
   - timeout state/auto-revert feedback (design an `AUTO-REVERTING…` frame).
   - Do **not** show mouse cursor-dependent-only affordances; keyboard/gamepad focus must reach both actions.
4. **GPU restart pending** — `disp.gpuRestartPending` banner with `APPLY & RESTART (SAVES WORLD FIRST)`; show a confirm modal (`RESTART TO APPLY GPU ADAPTER?` with world-save note) if appropriate; design it via shared confirm.
5. **Hover + focus-visible** on rows, select, GPU restart CTA, candidate CTA.
6. **Dropdown open** (resolution list with many entries, selected check, scroll/focus) and **segmented** mode control states.
7. **Dirty / staged non-display setting** (e.g. UI scale) with footer Apply enabled.
8. **Search active / no results**.
9. **Reset defaults confirm** in context.
10. **Applied success toast** (non-display apply) and **GPU facts with long adapter names wrapping/truncating gracefully** (state).

---

## 5. Interaction rules & safety UX

- Changing display mode/resolution/refresh stages the candidate and **does not** apply instantly; pressing `TRY CANDIDATE MODE` triggers the apply + 12s confirmation. While modal is open, background settings interactions are blocked; timer continues visibly; `KEEP` closes and commits UI state; `REVERT` (or timeout) restores previous mode and keeps/restores staged values clearly (decide exact post-revert state: likely previous applied values and maybe staged candidate remains for correction — align with `Screens.java`; document actual).
- Countdown must be readable (not only a shrinking bar; numeric seconds + text), accessible live region, does not flash above photosensitivity thresholds.
- GPU restart action must explicitly say the world will be saved first; no accidental trigger (maybe hold-to-confirm? Keep standard click + confirm modal).
- UI scale applies live per registry but still respects staged shell semantics — prototype should show dirty/apply behavior consistent with shell, and NOTES should explain real live-apply nuance.
- Slider frame cap: if 0 means uncapped in help but registry min is 30, check actual `SettingsRegistry`/`Screens` behavior. Design a clean representation: either 0 = `UNCAPPED` endpoint if supported, or follow the real range 30–240 and remove conflicting hint. Document the verified truth in NOTES.md — do not ship contradictory copy.
- Selects: keyboard open/choose/close; long lists scroll; disabled options explained via tooltip/help.
- Gamepad/keyboard focus order and Esc layering (countdown modal Esc = REVERT? Decide and document; likely Esc triggers revert or is disabled during safety countdown — follow implementation, flag in NOTES).

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: single-column; candidate bar and transaction rows visible without hunting; four-facts panel readable; countdown modal fits with large touch targets.
- At 140% scale: verify GPU fact strings wrap (adapter names can be long), modal content doesn't clip, buttons remain visible.
- Ultrawide: right instrument column capped in width; no sprawling lines.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Table of all 8 rows (ID, label, control, options/dynamic list source, default, note, staged vs apply path).
- Binding table: `set.search`, `set.dirty`, `disp.current`, `disp.monitors`, `disp.gpuSaved`, `disp.gpuDriver`, `disp.gpuDetected`, `disp.gpuActive`, `disp.gpuRestartPending` — type, source, example, where rendered.
- Action table: `set.applyDisplay`, `confirm.keep`, `confirm.revert`, `gpu.restartNow`, `set.apply/revert/reset`, `nav.*`; exact enabled conditions and confirm requirements.
- Countdown state machine: staged → candidate applied → 12s modal → keep / revert / timeout, with UI changes at each step.
- Prototype sample data disclosure (resolution/refresh lists, monitor names, GPU strings).
- Proposed extra actions if needed (e.g. explicit display revert) clearly marked.

---

## 8. RmlUi 6 mapping notes

- Countdown ring/bar: RCSS animated progress vs controller-driven width/angle; recommend data-driven bar with tabular seconds readout; reduced-motion variant uses numeric seconds + bar without pulsing.
- Monitor schematic / GPU icons: SVG/PNG assets, crisp @2x.
- Dropdown menus with long dynamic lists: z-order, scroll clipping, keyboard focus risks.
- Four-fact cards: layout structure in RML flex; long string wrapping/ellipsis strategy; tooltip for full text.
- Candidate/current comparison treatment and disabled states via classes; document custom decorator or texture needs (glass, brackets, noise) consistent with shell.
- Modal focus trap, Esc handling, timer accessibility.

---

## 9. Deliverables

```text
design/rmlui/06_settings_display/
  index.html
  styles.css
  app.js
  assets/
  screenshots/
    1920x1080_default.png
    1920x1080_candidate_staged.png
    1920x1080_confirm_countdown.png
    1920x1080_confirm_timeout.png
    1920x1080_gpu_restart_pending.png
    1920x1080_gpu_long_names.png
    1920x1080_dropdown_open.png
    1920x1080_hover_focus.png
    1920x1080_search_empty.png
    1920x1080_reset_confirm.png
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

- [ ] All 8 display settings present with real labels/options/defaults/help; dynamic lists clearly identified as sample in prototype.
- [ ] Current display + monitors module and **four GPU facts** are distinct, labeled, icon-paired, never conflated; descriptions explain the difference.
- [ ] Candidate-mode transaction is unmistakable: staged vs current, `TRY CANDIDATE MODE` action, 12-second countdown modal with KEEP/REVERT and timeout state designed.
- [ ] GPU restart pending banner + `APPLY & RESTART (SAVES WORLD FIRST)` designed with confirm; world-save note clear.
- [ ] All required states and modals rendered; hover/focus/pressed/disabled distinct.
- [ ] Keyboard/gamepad focus model and Esc behavior during countdown documented.
- [ ] 1280×720 → 3440×1440 + 80/100/140% verified, long adapter/monitor names don't break layout.
- [ ] At least two critique/fix passes after viewing screenshots.
- [ ] `NOTES.md` includes data/binding/action contract, countdown state machine, sample-data disclosure, RmlUi mapping, risks, asset manifest.
