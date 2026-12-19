# 05 — SETTINGS SHELL & SETTING ROWS (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the frontend-design skill.
> **Output folder:** `design/rmlui/04_settings_shell/`

---

## 1. Assignment

Design the **shared settings workspace shell and the complete setting-row component family** used by every settings tab (Graphics, Display, Camera, Audio, Simulation). Individual tab content prompts (`06`–`10`) will fill this shell; this prompt defines the chrome, navigation, search, staged-change workflow, row anatomy, and control styling they must all reuse.

This is the hardest-working surface in the game: dense, technical, high-frequency. It must be **calm, instrument-like, effortlessly scannable, and beautiful** — not a wall of toggles on a dark rectangle.

---

## 2. Real context, data & sources

Inspect carefully:
- `src/main/java/bf/gfx/SettingsRegistry.java` — authoritative schema. Every setting has: `id`, label, type (`BOOL`, `NUMBER`, `OPTION`, `ACTION`), default, min/max/step, options list, help text, persistence key, consumer, restart-required flag.
- `src/main/java/bf/ui/prod/Screens.java` — how settings rows are built, staged values, Apply/Revert/Reset, search filtering, dirty indicator, display-mode special case, restart handling.
- `src/main/resources/ui_documents/prod/graphics.json`, `display.json`, `camera.json`, `audio.json`, `sim.json` — existing shared shell structure: top title `SYSTEM SETTINGS // <TAB>`, search field, dirty badge (`set.dirty`), tabs `GRAPHICS / DISPLAY / CAMERA / AUDIO / SIMULATION / CONTROLS`, scrollable rows area, footer `APPLY / REVERT / RESET / CLOSE`.
- `src/main/resources/ui_theme.json` — tokens (`focusRing`, `toggleOn`, `toggleOff`, `optionSelectedBg`, `optionBg`, `inputFocusBg`, `scrollTrack`, `scrollThumb`, etc.).
- `src/main/java/bf/gfx/Ui2D.java` / legacy kit styles for any existing visual cues.

**Authoritative actions available to settings tabs:**
- `nav.graphics`, `nav.display`, `nav.camera`, `nav.audio`, `nav.sim`, `nav.controls` — tab switching.
- `nav.pause` — close/back (for tabs opened from pause; main-menu entry behaves as documented in Screens.java).
- `set.apply` — commit staged values.
- `set.revert` — discard staged changes.
- `set.reset` — reset to defaults (must confirm if destructive/undoable semantics require; coordinate with `Screens.java`).
- `set.applyDisplay` (Display tab only) — attempt candidate display mode through the 12-second confirmation flow.
- `gpu.restartNow` (Display tab only, conditional).

**Bindings:** `set.search` (search field text), `set.dirty` (dirty indicator label/state).

---

## 3. Screen architecture & layout

Design a full-screen settings workspace with three fixed zones and one scrolling zone:

1. **Top header bar (pinned)**
   - Left: back/close affordance with key glyph (`ESC`) and title `SYSTEM SETTINGS` + current category subtitle / index (`// GRAPHICS`).
   - Center/right: **search input** with search icon, placeholder (`SEARCH SETTINGS…`), clear button, keyboard shortcut hint (`/` to focus if supported by implementation; mark as proposal if not existing), focus ring.
   - Right: **dirty status indicator** bound to `set.dirty` — calm `ALL CHANGES APPLIED` / `UNSAVED CHANGES` pill (icon + text, never color-only).
   - Far right: close button.

2. **Category navigation rail (pinned left)**
   - Vertical instrument-tab rail with icons + labels:
     - `GRAPHICS`
     - `DISPLAY`
     - `CAMERA`
     - `AUDIO`
     - `SIMULATION`
     - `CONTROLS` (opens Controls/keybinds page, prompt 11; distinct icon/arrow to show it leaves the settings shell)
   - Active tab has strong selection signature: amber/brass left marker, raised glass surface, survey bracket, clear focus ring.
   - Each item can show a small count of staged changes in that category (if real data available; otherwise omit).
   - Optionally footer microcopy in rail: registry schema version / config file note (real from `SettingsRegistry.SCHEMA_VERSION`).

3. **Content column (scrollable)**
   - Section header for the active tab (injected by tab prompts) with a short description; rows arranged in **grouped sections** (e.g. "PERFORMANCE", "LIGHTING", "PROJECTION") with engraved uppercase micro-headers and hairline rules.
   - Rows use the shared **Setting Row** anatomy (below).
   - Max readable width ~1080–1200px; comfortable padding; scrollbar custom-styled; top/bottom fade or scroll cue showing more content.
   - Search mode: filters rows across the active tab (or all tabs if implementation searches globally — verify `Screens.java`; design both active-tab filter and global grouped results gracefully; document actual contract). Show match highlighting (design-level), count (`7 MATCHES`), and a designed **no-results empty state** with the query and `CLEAR SEARCH` affordance.
   - When a tab has enough rows to scroll, keep section headers sticky if feasible (optional; document if unsupported in RCSS).

4. **Footer action bar (pinned)**
   - Left: contextual hint (`CHANGES APPLY TO THE LIVE GAME` / `SOME CHANGES REQUIRE A WORLD RELOAD` — only if accurate from registry flags).
   - Right: `RESET DEFAULTS` (quiet, with confirm), `REVERT` (secondary, enabled only when dirty? Design disabled state when clean), `APPLY` (primary; enabled when dirty/valid; busy state while applying; disabled with reason tooltip when clean), `CLOSE` (secondary/quiet).
   - Footer stays visible while content scrolls.

---

## 4. Setting row component family (design all variants + states)

Each row is a horizontal instrument strip with clear columns. Minimum anatomy:
- **Label** (body-emphasis, readable, sentence case as in registry: e.g. "Render scale", "Screen-space reflections").
- **Help text** (ink-dim, 1–2 lines max, wrapping gracefully; full help always available; do not truncate meaning).
- **Control** (right-aligned column, consistent width ~320–420px so controls align down the column):
  - `BOOL` → custom **toggle switch** with clear ON/OFF label and state icon; not a default checkbox.
  - `NUMBER` percentage/strength/fader → **slider** with track, filled range, ticks/scale, machined thumb, live value readout (tabular mono), current value badge, min/max labels or semantic endpoints (e.g. `55°` — `110°`, `0%` — `200%`, `SOFT` — `HEAVY`), default marker/tick, keyboard focus ring, drag affordance.
  - `NUMBER` plain integer (frame cap, autosave cadence) → slider + numeric stepper or editable numeric field (with unit `FPS` / `SEC`); design both if stepper is supported.
  - `OPTION` with 2–5 short choices (e.g. master profile low/medium/high/ultra/custom, quality tiers, window mode) → **segmented option control** with clear selected state and focus; if long option names don't fit, use a styled select/dropdown.
  - `OPTION` with many/long choices (resolution, refresh rate, monitor, GPU) → **custom dropdown/select** with menu open state, selected check, keyboard navigation, scroll for long lists.
  - `ACTION` if any → button row with clear action verb.
  - `TEXT` settings (if any appear later) → text input styled to kit.
- **Value state cues:**
  - **Dirty** (staged change differs from applied): amber left accent/dot + "was X → Y" or trailing revert-this-row icon-button if implementation supports per-row revert; otherwise just dirty marker. Must not scream.
  - **Restart required / world reload required** (e.g. PREFERRED GPU, POM): small icon + label badge `RESTART` / `RELOAD WORLD` with tooltip explaining.
  - **Default state**: subtle default tick on sliders / reset-to-default mini affordance (if row-level reset is supported; mark as proposed otherwise).
  - **Disabled/unavailable** (e.g. option not supported on current adapter/monitor): distinct disabled styling + inline reason / tooltip.
  - **Modified preset**: when an individual graphics row changes, Master graphics profile shows `CUSTOM` (handled in tab prompt 06).
- **Tooltips** on label/help/icon badges explaining deeper technical details; available on hover and focus.

**Row states required in gallery:** default, hover, focus-within (keyboard focus on control), slider dragging, toggle on/off, option selected/unselected/hover/focus, dropdown closed/open/item hover/item disabled, dirty, restart-badge, disabled, error/validation (if any).

Spacing: row min-height ~64–76px (44px+ interactive target), 16–24px vertical rhythm, hairline separators, subtle hover row tint, no zebra-stripe noise. Group headers with more space above than below.

---

## 5. Staged-change interaction model (design it explicitly)

From `Screens.java` / registry, reflect the real semantics:
- Changing any control stages a value (does **not** necessarily persist/apply until Apply — verify which settings apply live vs staged; the shell copy must be truthful, e.g. all tabs show Apply/Revert/Reset).
- The dirty badge activates, footer Apply enables, dirty rows show markers, tab rail shows change count if used.
- `APPLY` commits; show busy state for a beat if slow, then dirty badge returns to clean + toast (`SETTINGS APPLIED`, icon+text). If apply fails for a row, keep that row dirty, mark error, show toast with reason (design error state).
- `REVERT` discards all staged changes; if clicked while dirty, immediate revert must be clearly safe (non-destructive to disk); design a subtle undo toast or confirmation only if accidental-loss risk warrants (document choice). Clean state: button disabled with tooltip `NO CHANGES TO REVERT`.
- `RESET` restores registry defaults as a staged change set (or immediate, per implementation) — design a **confirm modal** variant (`RESET ALL SETTINGS?`) with clear consequence copy, actions `RESET DEFAULTS` / `CANCEL`; after reset, dirty state reflects defaults vs applied.
- `CLOSE` / `ESC`: if dirty, must prompt with a confirm/discard modal (`UNSAVED SETTING CHANGES` — `APPLY & CLOSE` / `DISCARD` / `CANCEL`) per real logic; design this modal using shared confirm component; document exact mapping.
- `set.search`: filters rows; when search is non-empty and user switches tabs, define behavior (persist query vs clear — verify implementation; otherwise recommend and mark). Focus stays usable; Escape clears search before closing screen.
- Display tab has special `APPLY` flow via prompt 07; shell must allow the tab to override the primary footer action label/behavior (e.g., `APPLY` → `TRY CANDIDATE MODE`). Document the slot/prop concept for NOTES.

---

## 6. Input, accessibility & motion

- Keyboard: Tab/Shift+Tab moves through header → nav rail → rows' controls in visual order → footer; arrow keys/Home/End within segmented controls, dropdowns, and sliders; Enter/Space toggles/activates; Esc closes or clears active layer; type-to-search in search field; `/` focuses search if supported.
- Gamepad: D-pad/left stick navigates focus; A activates/adjusts; B back/close; shoulder buttons switch settings tabs (document mapping); sliders adjust with D-pad left/right; hold repeat works with visible focus.
- Focus ring: high-contrast amber ring + bracket, never removed, visible on both dark panel and hovered row.
- Screen readers/live region: changes to `set.dirty` and Apply status announced; label/help tied to controls.
- Contrast: body ≥ 4.5:1, help text still legible (≥ 4.5:1 for normal text), disabled clearly distinguishable not just by opacity that kills readability.
- Motion: tab switch content transition ≤160ms cross-fade/slide 6–8px; row hover 90ms; toggle/slider 100–140ms; search filter updates instantly (no anim delays); apply toast 180ms. Reduced-motion variant removes non-essential movement.
- No layout shift when dirty badges or validation texts appear — reserve space or animate height minimally without jumping controls.

---

## 7. Responsive & scale

- Baseline 1920×1080; render at 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: nav rail collapses to a **top horizontal tab bar** or compact icon rail (choose the clearest); rows may stack label/help over control with the control full-width; footer buttons stay visible; no horizontal scroll.
- On ultrawide: content max-width caps; nav rail stays pinned; avoid stretching sliders to 1600px.
- At 140% scale: verify rows wrap help text, controls don't collide with labels, footer fits; scroll is acceptable inside rows area but not horizontally.

---

## 8. RmlUi 6 mapping notes (required)

- Document which shell effects are RCSS-native (flex, gradients, box-shadow, border-radius, transitions) vs custom decorators/shaders (noise, glass blur, custom slider/thumb if RmlUi form widget styling is limited).
- Recommend element structure for reusable components in RML: `.settings-shell`, `.settings-nav`, `.settings-row`, `.row-control`, etc., with data model bindings (`set.search`, `set.dirty`, row lists per tab with `data-bind-*` for current value/options/dirty/restart). Include example snippets in NOTES.md.
- Note scroll-area clipping + nested scrollbar styling considerations from earlier RmlUi prototype.
- Sliders must support dragging + keyboard increments; specify needed events/RCSS states.
- Dropdown menus inside scroll areas require correct z-order/clipping behavior — flag implementation risk.
- Document proposed RCSS tokens/variables or flattened constant generation step for the implementation (if RCSS custom properties unsupported in the build).
- Provide a component state class matrix (e.g. `.is-dirty`, `.is-disabled`, `.is-restart`, `.is-focus`).

---

## 9. Deliverables

```text
design/rmlui/04_settings_shell/
  index.html                  ← full interactive shell with Graphics tab rows as living sample content (using real registry settings), plus a "component gallery" section/mode for all row variants/states
  styles.css
  app.js                      ← staged changes, dirty state, search filter, modal open/close, focus demo
  assets/
  screenshots/
    1920x1080_shell_clean.png
    1920x1080_shell_dirty.png
    1920x1080_search_active.png
    1920x1080_search_no_results.png
    1920x1080_row_states_gallery.png
    1920x1080_control_states_gallery.png
    1920x1080_reset_confirm.png
    1920x1080_discard_confirm.png
    1280x720_shell.png
    2560x1440_shell.png
    3440x1440_shell.png
    scale-080.png
    scale-140.png
  NOTES.md
```

---

## 10. Acceptance checklist

- [ ] Shell looks like a premium field-instrument console, not a generic settings page.
- [ ] Header/search/dirty/nav rail/content/footer all present and aligned; pinned header/footer verified with content scrolled.
- [ ] All control types (toggle, slider, segmented, dropdown, numeric, button) and row modifiers (dirty, restart, disabled, default) rendered in every state.
- [ ] Staged change model (dirty → apply/revert/reset/close-confirm) is visually honest and interactive in the prototype.
- [ ] Real setting labels/help/options from `SettingsRegistry` used as sample content; no lorem ipsum.
- [ ] Search filtering and no-results state designed and functional.
- [ ] Keyboard/gamepad focus model explicit; focus ring visible; focus order documented.
- [ ] 1280×720 through 3440×1440 + 80/100/140% verified with screenshots; no clipping/overflow.
- [ ] At least two critique/fix passes after visual inspection.
- [ ] `NOTES.md` includes component anatomy/measurements, state classes, data/action contract, proposed additions, RmlUi/RCSS mapping, risks, assets.
