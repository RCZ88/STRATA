# 03 — MAIN MENU (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the frontend-design skill.
> **Output folder:** `design/rmlui/02_main_menu/`

---

## 1. Assignment

Design the **main menu** of STRATA as a statement piece: the cover of the game. It sits over a live voxel world backdrop and must carry the full `FIELD SURVEY // LIVING GRID` art direction while giving the player a clear, confident set of actions.

This screen is the first interactive surface after boot. It must look like a premium survival-engineering game, not a dark web dashboard with a title on top.

---

## 2. Real content, actions & sources

Inspect:
- `src/main/java/bf/ui/prod/Screens.java` (main menu actions and routing)
- `src/main/resources/ui_documents/prod/main_menu.json` (existing layout/content)
- `src/main/resources/ui_documents/prod/confirm.json` (confirm modal structure)
- `src/main/java/bf/Main.java` (window/version/build info, continue/new-world flow)
- `src/main/resources/ui_theme.json`, `src/main/resources/fonts/`
- `src/main/java/bf/gfx/Hud.java` for HUD styling continuity (covered in prompt 21)
- Legacy prototype `src/main/resources/rmlui/main_menu.rml`

**Authoritative actions (from `main_menu.json` / `Screens.java`):**

| Button label | Action ID | Behavior to design around |
|---|---|---|
| CONTINUE | `nav.continue` | Resume the current/last save; should be the primary action when a save exists, with latest world meta visible (mode, playtime, seed) if available from real data |
| NEW WORLD | `pause.new` | Starts new-world flow. Must allow entering/validating a world seed, and must save/confirm first if an active run would be replaced |
| SETTINGS | `nav.graphics` | Opens settings shell on Graphics tab |
| CONTROLS | `nav.controls` | Opens Controls/keybinds page |
| CODEX | `nav.codex` | Opens Codex/guide |
| SAVE AND QUIT | `pause.savequit` | Exits cleanly (with save-first semantics) |

Notes:
- `main_menu.json` has no live bindings. Keep the menu data-driven: use real values where available (version/build string, save metadata, current mode). For anything unavailable at main menu, show honest empty/disabled states rather than fake numbers.
- If a **world library / load list** surface exists in the implementation, design a slot for it (documented in NOTES.md) but do **not** add a dead "LOAD" button if the game does not support it. Prefer an integrated "Continue" module that shows the saved world card.
- Confirm modals use the shared confirm-modal design from prompt 20 and actions `confirm.yes` / `confirm.no` (and `confirm.keep` / `confirm.revert` for display mode countdowns). Do not invent new backend actions.

---

## 3. Visual concept & composition

**Backdrop:** a mock of the live transformed world — a voxel valley at golden/teal dusk with ruined solarpunk machinery: a turning waterwheel, a brass-and-verdigris power pylon in the middle distance, lit amber windows, drifting mist, distant gloom-violet clouds. The game renders the live world behind the menu; your prototype must show an atmospheric equivalent so glass/contrast can be judged honestly. Apply:
- a **directional scrim** (darker on the side where the menu lives, letting the world breathe on the other side);
- a radial vignette and very subtle grain/scanline/cartographic grid overlay;
- a soft amber glow from the machinery/energy sources; no purple gradient wash.

**Title lockup:**
- Make `STRATA` a true logotype treatment, not just a large font string. Consider a bespoke typographic lockup with wide-tracked display capitals, an integrated **strata bands** motif (layered geological bars cutting through/under the letterforms), and `THE LIVING GRID` as a tracked subtitle with a thin brass rule.
- Optional small technical coordinate/version microtype such as `SURVEY TERMINAL // BUILD 1.0.x` and seed/world tag.
- The title should feel like it belongs to the world: carved, machined, or instrument-printed — pick one clear treatment and execute it with restraint.

**Layout options (choose one, document rationale):**
1. **Left command column + open world vista:** title top-left, a compact glass/framed command panel below it (or floating nav stack), world fills the right 55–65% of the screen. Best for showing the world and making a strong asymmetric cover.
2. **Lower-left hero title with vertical right-side nav rail:** dramatic, very game-cover-like; ensure keyboard/gamepad focus order is obvious.
3. **Full-width title over lower third, horizontal bottom nav shelf:** risky for ultrawide; use only if you can keep hierarchy strong.

Requirements regardless of layout:
- Primary action `CONTINUE` (when save exists) must be unmistakable: amber/brass primary treatment, largest hit area, optional saved-world summary card (world seed, mode, last played, playtime — real fields only).
- Secondary actions (`NEW WORLD`, `SETTINGS`, `CONTROLS`, `CODEX`) form a calm, scannable group; `SAVE AND QUIT` sits apart as a quiet lower-frequency action (not visually louder than Continue).
- A bottom or corner **status strip**: version/build, input hint chips (`[↑↓] NAVIGATE  [ENTER] SELECT  [ESC] BACK` / gamepad `A/B`), maybe online/gamepad status if real.
- Include a subtle custom focus indicator: survey brackets / amber left rail + glow, visible for keyboard and gamepad focus.

---

## 4. Required states & modals

Design and render:
1. **Default with existing save** — Continue shows saved-world summary (use clearly representative sample data in the prototype; note in NOTES.md which fields are bound when built).
2. **No save / fresh install** — Continue is hidden or shown disabled with an explanatory tooltip (`NO SURVEY RECORD ON FILE — START A NEW WORLD`); New World becomes primary. Do not show a fake save.
3. **Hover state** on a secondary action; **focus-visible state** on Continue and on a secondary action (must be distinct from hover).
4. **Pressed state**.
5. **New World modal/flow:** a beautifully designed seed entry panel:
   - title `NEW WORLD`, explanatory copy that starting a new world may overwrite/replace the active run (save-first warning if applicable),
   - seed input with label, placeholder (`LEAVE BLANK FOR A RANDOM SEED` or exact game behavior), character validation/error state (invalid characters/too long),
   - optional seed preview/randomize affordance only if supported; otherwise keep it minimal,
   - actions `BEGIN SURVEY` (primary) / `CANCEL` (secondary). If it maps to existing confirm actions, document the mapping; implementation will wire the actual new-world action.
6. **Save-first / destructive confirm modal** (shared component): e.g. `START A NEW WORLD?` with body explaining the current run will be saved first / replaced, actions `SAVE & CONTINUE` / `CANCEL` (or the exact confirm action semantics — document).
7. **Quit confirm** if required by implementation.
8. **Reduced-motion variant** (no continuous background drift).

---

## 5. Interaction & input contract

- Full keyboard & gamepad operation: Up/Down (or stick/D-pad) moves focus through the menu with wrap; Enter/A activates; Escape/B backs out of modal or focuses quit; Tab/Shift+Tab also works.
- Focus starts on the primary action (CONTINUE if available, else NEW WORLD), never hidden/invisible.
- Hover and focus are separate states; mouse hover does not steal keyboard focus styling in a confusing way, but moving the mouse over a button makes it clearly interactive.
- Pressing Enter/Space on a focused button triggers it once (no double-activate on key repeat).
- Seed input: visible caret, selection, paste support, Enter submits when valid, Escape cancels; inline validation error text + error styling; no disabled-submit without explanation.
- Modals trap focus, scrim blocks clicks to the menu, Escape cancels.
- Animated hover/focus motion 80–120ms; panel entrance 200–260ms with slight stagger; background drift very slow (20–60s) and subtle.
- Audio cue spec (document in NOTES.md): soft relay click on move (`ui_tick_soft`), valve click on activate (`ui_valve_click`), in line with `ui_theme.json` motion/audio tokens.

---

## 6. Responsive & scale requirements

- Test and render at **1280×720, 1920×1080, 2560×1440, 3440×1440**, plus UI scale **80% / 100% / 140%** at 1920×1080.
- At 1280×720, the command column must fit without scrolling or clipping and the title must remain legible; at 3440×1440, use the extra horizontal space intentionally (world breathes; panel doesn't stretch absurdly wide — cap measure ~520–640px).
- Keep critical content inside safe margins (≥32px at 1080p, ≥24px at 720p). Never place menu items over the brightest/highest-contrast part of the backdrop without a scrim/glass panel.

---

## 7. Data, bindings & actions contract (for NOTES.md)

Document a table with:
- every visible text/value (static copy, version/build, save metadata fields, seed input, error messages) and whether it is static, bound, or modal-local;
- every interactive element: label, action ID, enabled/disabled conditions, focus order index, keyboard/gamepad binding, confirmation requirements;
- modal transitions and focus management;
- which values in the prototype are sample data (e.g. demo save metadata) vs real static copy from the repo.

Actions available: `nav.continue`, `pause.new`, `nav.graphics`, `nav.controls`, `nav.codex`, `pause.savequit`, plus confirm actions `confirm.yes`, `confirm.no`, `confirm.keep`, `confirm.revert` where a confirm modal is used. Document any new action IDs required for seed submission / world creation as **proposed** and mark them clearly.

---

## 8. RmlUi 6 mapping notes (required in NOTES.md)

- Screen document sits in the existing GL context over the live world; specify the scrim/vignette/grain overlay stack values so the implementation can render them as RCSS layers/decorators over the 3D scene.
- Title lockup: if it uses custom lettering/strata-band integration, provide it as **SVG/PNG assets with crisp @2x sizing** (document generator/source) rather than relying on CSS effects RmlUi might not support.
- List which RCSS features you rely on (gradients, border-radius, box-shadow, transitions, pseudo-classes) vs which need custom decorators/shaders (noise, backdrop blur, animated scanline).
- Seed modal input: RmlUi text field / custom decorator; specify caret/selection/IME behavior requirements and validation state classes.
- Modal focus trap and root bubbling event routing notes.
- Layout should be achievable with RmlUi flexbox; avoid CSS grid-only constructs unless confirmed supported — provide fallback structure.

---

## 9. Deliverables

```text
design/rmlui/02_main_menu/
  index.html
  styles.css
  app.js                       ← view switching for states/modals + optional hover/focus demo
  assets/                      ← title lockup SVG/PNG, backdrop mock, grain/grid tiles, fonts
  screenshots/
    1920x1080_default_save.png
    1920x1080_no_save.png
    1920x1080_hover_focus.png
    1920x1080_new_world_modal.png
    1920x1080_new_world_seed_error.png
    1920x1080_confirm_modal.png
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

- [ ] Feels like a game cover / premium title screen with unmistakable STRATA identity.
- [ ] Title lockup is custom and iconic (not a bare text node); strata bands and `THE LIVING GRID` present.
- [ ] Live-world-style backdrop with honest scrim/glass contrast; test text contrast over bright areas.
- [ ] Every action from `main_menu.json` is represented once, with a real handler ID; no dead buttons.
- [ ] Continue/no-save states honest and clear; New World seed modal with validation and save-first/destructive confirmation designed.
- [ ] Hover, focus-visible, pressed, disabled, modal, error states all rendered and distinct.
- [ ] Keyboard + gamepad focus order and hints documented; focus visible at all times.
- [ ] All required viewports and UI scales rendered with zero clipping/overflow.
- [ ] At least two visual critique/iteration passes after inspecting screenshots.
- [ ] `NOTES.md` includes data/action contract, bindings, sample-data disclosures, RmlUi/RCSS mapping, custom shader/decorator needs, asset manifest.
- [ ] No lorem ipsum, no placeholder boxes, no purple-gradient AI-slop, no emoji icons, no generic SaaS styling.
