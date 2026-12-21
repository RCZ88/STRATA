# STRATA — Implement the Delivered RmlUi 6 Design Package (Coding Agent Prompt)

> **Your job:** integrate the completed **FIELD SURVEY // LIVING GRID** design package at
> `/home/clementzhao/Downloads/rmlui (1)/rmlui/` into the real STRATA game. This is an
> **implementation** task, not a redesign and not a description task. Ship the actual
> RmlUi 6 UI, wired to real game state, actions, and input, with in-engine evidence.
>
> This prompt is the implementation companion to the broader rebuild brief at
> `docs/RMLUI_REBUILD_PROMPT.md`. Read both. Where this prompt is more specific about the
> delivered designs, this prompt governs; all bridge-hardening, truthfulness, performance,
> input, and verification laws from `docs/RMLUI_REBUILD_PROMPT.md` still apply.

---

## 0. Mission and non-negotiable contract

Replace the current production UI presentation with the delivered design package, using
**RmlUi 6 (RML + RCSS + data bindings + JNI OpenGL bridge)** inside the existing
**Java 21 + LWJGL 3 (GLFW + OpenGL)** game:

- **Design package = visual source of truth.** Layout, hierarchy, typography, spacing,
  colors, components, states, motion, iconography, copy (where real), and screen identity
  come from the delivered prototypes, `tokens.css`, `strata.css`, `settings.css`, per-screen
  `NOTES.md`, and `qc/` files.
- **Repo code/data = behavioral/data source of truth.** Every label, number, range, option,
  default, count, recipe, item, machine state, action, and save/display transaction must
  come from the real game systems. Do not invent mechanics or values to make a design
  control look alive.
- **No fake UI.** Do not ship the prototype HTML/CSS/JS, do not embed a browser/CEF/WebView,
  do not blit prototype screenshots as UI, do not create a second window or GL context, and
  do not reimplement the designs as flat `KitDraw`/`Ui2D` quads. The shipped player-facing UI
  must be RmlUi documents rendered by the game's render thread in the existing GL context.
  (HUD stays GL/command-ring — see §6.8.)
- **No dead controls.** Every visible enabled control must have a real handler and produce
  its documented effect. Unavailable controls must be visibly disabled and explain why.
  Proposed bindings/actions may be implemented only when backed by authoritative state and
  tested; otherwise omit them or render honest read-only/standby state.
- **Preserve gameplay and saves.** UI is presentation + input routing. Game logic, simulation,
  save schema, cursor-grab state machine, and gameplay when UI is closed must remain intact.
- **Finish the whole UI, not one screen.** Boot → menus → settings → controls → inventory →
  crafting → armor/character → codex → all 32 machine workspaces → overlays → HUD/A7.
- **Evidence or it did not happen.** Real in-engine screenshots, real-input tests, passing
  regression gates, and a written implementation report are required.

---

## 1. What was delivered (and what was not)

Source root: `/home/clementzhao/Downloads/rmlui (1)/rmlui/` (mind the spaces and
parentheses when quoting paths). Treat it as read-only design source. If you want stable
provenance/evidence paths, copy it verbatim to `design/rmlui/` in the repo, but never treat
copied HTML/CSS/JS as runtime code.

Delivered contents:

| Area | Contents |
|---|---|
| Entry docs | `HANDOFF.md`, `README.md`, `final_gallery.html` |
| `00_design_system/` | `tokens.css`, `strata.css`, `index.html` (styleguide/component gallery), `NOTES.md`, `assets/` |
| `01_boot/` … `18_hud/` | Interactive HTML prototypes + `NOTES.md` for every screen family; settings tabs share `04_settings_shell/app.js` + `settings.css`; machine folders are launchers into `15_machines/_framework/index.html?machine=<id>` |
| `15_machines/` | Shared framework + exemplar `fluid_pump_refinery`, 32 machine launchers, 3 consolidated group NOTES (`NOTES_power_grid.md`, `NOTES_processing_thermal_fluid.md`, `NOTES_logistics_defense_research.md`), 3 group gallery PNGs |
| `17_modals/` | Confirm family, toasts, HUD toast, tooltips, item analysis, proposed context menu prototype + NOTES |
| `18_hud/` | Full L0 HUD prototype + NOTES |
| `qc/` | 13 audit docs: coverage, visual QA, token audit, component usage, states/input QA, accessibility, responsive, bindings/actions matrix, truthfulness matrix, data contract changes, RmlUi mapping, asset manifest, open issues |
| Assets | 11 OFL TTF files (Chakra Petch 400/500/600/700, Barlow 400/500/600/700, IBM Plex Mono 400/500/600); `icons.svg` (90 UI icons, 24px grid, 2px strokes); `items.svg` (36 prototype item icons); `grain.png`, `grid.png`, `hazard.png`; `boot_latent.png`; `world_*.png` dev-only backdrop mocks |

**Important delivered-package gaps — do not waste time looking for these, and do not
hallucinate them as present:**

- There are **no per-screen `screenshots/` folders** (only the 3 machine group gallery PNGs
  and texture/backdrop PNGs), even though `HANDOFF.md` and `qc/COVERAGE_MATRIX.md` claim
  screenshot sets exist. Final visual evidence must be captured from the real game. If you
  need browser reference frames, render the prototypes yourself (Chromium/headless) and keep
  them clearly labeled as reference, never as in-engine proof.
- Most screen-specific CSS is inline in each `index.html`; only `tokens.css`, `strata.css`,
  and `04_settings_shell/settings.css` are external stylesheets.
- `qc/` does not contain the `COPY_AUDIT.md`, `CONTACT_SHEET.html`, or contact-sheet PNGs
  promised by design prompt 22.
- Machine folders contain launchers, not separate per-machine NOTES or standalone CSS/JS;
  per-machine identity lives in `_framework/index.html` + `_framework/machines.js` and the
  consolidated group NOTES.
- Record these discrepancies in your implementation report rather than silently accepting
  the handoff's coverage claims.
- Prototype item SVGs are stand-ins derived from `items.json` paint colors. Production item
  icons must use the real `ItemIcons`/atlas/boxmodel pipeline.
- AI world backdrops are dev mocks only. Production renders the live GL world behind glass
  panels (with veil/vignette; optional FBO blur where supported).

---

## 2. Repo baseline you must understand first

Current production UI is **not** the RmlUi prototype:

- `src/main/java/bf/ui/kit/KitApp.java` is the current production host (custom Java/GL
  rendering via `KitDraw`/`KitLayout`/`KitFont`). `src/main/java/bf/ui/prod/Screens.java` is
  the real view-model/action layer (settings, inventory, crafting, armor, character, controls,
  codex, confirm, audio, display). `KitDocument` loads `src/main/resources/ui_documents/prod/*.json`
  (`strata.ui.doc.v1`). `KitApp.SCREENS` covers pause, inventory, armor, crafting, character,
  controls, codex, graphics, display, camera, audio, sim, confirm, main_menu.
- Machine UIs are currently drawn through `bf.ui.MachineScreenLayout` from
  `src/main/resources/ui_screens/machine_*.ui.json` inside `bf/gfx/Hud.java`
  (`drawMachineScreenJson`) — mostly read-only telemetry, opened through
  `GameState.machineOpen` / `InputController` / `Hud.drawMachinePanel`.
- RmlUi exists only as a prototype: `src/main/java/bf/ui/prototype/RmlHost.java`,
  `UiProto.java`, `native/rmlui_bridge.cpp`, `lib/native/libstrata_rml.so`, and 10 demo docs
  under `src/main/resources/rmlui/`. The bridge currently hardcodes 10 screens, forwards
  clicks by element id, exposes a few hardcoded live setters, passes raw GLFW key codes as
  RmlUi key identifiers, and is not wired to production data/actions. Treat it as a starting
  point to harden/replace, not as a finished production host.
- `src/main/resources/ui_theme.json` holds the shipped token names/values; `ui_kit_styles.json`
  holds kit styles; `ui_strings.json` and document `strings` tables provide localization-ready
  text. `src/main/resources/fonts/` already has some weights (Chakra Petch Bold/SemiBold,
  Barlow Regular, IBM Plex Mono Regular) plus legacy faces; add the missing design weights
  from the package (all OFL).
- Authoritative game data/systems: `SettingsRegistry` (+ `Settings`, `DisplayService`,
  `GpuPrefs`, `AudioBus`, `Player`, `GameState`), `PlayerInventory`, `Equipment`,
  `Crafting`, `Keybinds` (49 actions), `GuideData`/`guide.json` (14 topics),
  `src/main/resources/recipes.json` (55 entries today — iterate the real file, don't hardcode
  a count), `items.json`, `machines.json` (29 machine
  defs with recipes/hints/TODO notes), `ElectricalSystem` (grid/machine state), `Hud.java`,
  `bf/ui/a7/HudA7Controller.java` + `HudSnapshot`/`HudCommandRing`/`HudAccessibility`,
  `Main.java`, `InputController.java`.
- Machine ID reality: there are 32 `machine_*.ui.json` screens, but `machines.json` currently
  defines 29 machines; the UI-only IDs are `fluid_pump_refinery`, `waterwheel_gen`, and
  `waterwheel_generator`. Known legacy traps: `mach_aether_reactor` reuses
  `screenId: machine_dynamo_core`, `mach_protocol_stash` reuses `machine_field_tether_stake`,
  `mach_research_terminal` reuses `machine_oscilloscope_field_console`; several screens
  inherit nonsensical `ore` slots/fluid tanks/dropdowns for lamps/turrets/sources/conveyors.
  Fix these by **machine key + real behavior**, never by blindly copying the template.
- Settings count reality: design docs still quote "31 registered settings," but the current
  registry registers unique per-category rows across graphics (13), display (8), audio (5),
  camera (11 after the 9 feel rows), and simulation (3) — verify by iterating
  `SettingsRegistry.all()` at runtime and assert 100% coverage, not by hardcoding a stale
  count. Also resolve honestly: `display.frameCap` help says `0 = uncapped` while its
  registry min is 30; `sim.autosaveSec` help mentions Off/0 while its range starts at 30;
  graphics preset maps in the prototype are illustrative and must use real
  `Settings.GRAPHIC_PRESETS`; audio meters in the prototype are sample animation and must use
  real `AudioBus` levels or a clearly static `aria-hidden` calibration scale.
- Existing verification hooks: `scripts/dev_test.sh` (compile + `HeadlessTest`),
  `GLGate` modes including `STRATA_GLGATE_MODE=uiprod` (`scripts/run_glgate.sh`), and
  `./play-linux-mac.sh`. Some older scripts hardcode stale paths (e.g. `/home/z/my-project`);
  inspect and adapt them in place or work from the current repo without breaking existing
  gates.

---

## 3. Read first (in this order)

1. This prompt and `docs/RMLUI_REBUILD_PROMPT.md`.
2. Design package: `HANDOFF.md` → `README.md` → `00_design_system/NOTES.md` +
   `tokens.css` + `strata.css` → `qc/RMLUI_MAPPING.md`, `qc/DATA_CONTRACT_CHANGES.md`,
   `qc/BINDINGS_ACTIONS_MATRIX.md`, `qc/TRUTHFULNESS_MATRIX.md`, `qc/OPEN_ISSUES.md`,
   `qc/ACCESSIBILITY_QA.md`, `qc/RESPONSIVE_QA.md`, `qc/ASSET_MANIFEST.md`, `qc/TOKEN_AUDIT.md`
   → each screen `NOTES.md` + prototype `index.html`.
   - For machines, read `15_machines/_framework/NOTES.md`, `machines.js`, and the three
     group NOTES.
3. Repo docs: `docs/STRATA_UI_V2_HANDOFF.md`, `docs/STRATA_UI_INTERACTION_ACCEPTANCE.md`,
   `docs/STRATA_UI_TECHNOLOGY_COMPARISON.md`, `docs/UI_RENDERING_DIAGNOSTIC_REPORT.md`,
   `docs/STRATA_ENGINE_STACK.md`, `DESIGN.md`, `README-PLAY.md`.
4. Repo code: `KitApp`, `Screens`, `KitDocument`/`KitElement`/`KitStyle`/`KitLayout`/`KitFont`,
   `RmlHost`/`UiProto`, `native/rmlui_bridge.cpp`, `Main`, `InputController`,
   `SettingsRegistry`, `DisplayService`, `GpuPrefs`, `AudioBus`, `Hud`, `HudA7Controller`,
   `MachineScreenLayout`, `ElectricalSystem`, `PlayerInventory`, `Equipment`, `Crafting`,
   `Keybinds`, `GuideData`.
5. Data/resources: `ui_theme.json`, `ui_documents/prod/*.json`, `ui_screens/machine_*.ui.json`,
   `machines.json`, `items.json`, `recipes.json`, `guide.json`, `fonts/`, `textures/`,
   `boxmodels/`, `rmlui/*`.

---

## 4. Target architecture

### 4.1 Production RmlUi host

Build a clean production host (e.g. `bf.ui.rml.*`) that owns RmlUi 6 rendering and input
routing; `Main` boots it on the render thread in the existing GL context; RmlUi is the
production renderer for all redesigned screens. Keep `KitApp`/`Screens` controllers as
behavioral/porting references, then retire `KitDraw` rendering after parity (keep
`--legacy-ui` rollback only until parity is verified). Extract or share controller logic so
there is **one** source of truth for screen actions/view-model (do not fork business logic
between Kit and Rml paths).

Host responsibilities:

- Context/document lifecycle; dynamic document loading (not a hardcoded 10-screen list);
  screen stack with priority (console > confirm/display confirm > machine/inventory/UI >
  pause > gameplay); overlay documents for modals/toasts/tooltips/dropdowns/drag ghost;
  focus management + modal focus traps; Esc layering (tooltip → modal → screen); cursor
  state through `InputController`; per-frame update/render; resize/DPI/UI scale; screenshot
  and element-box debug APIs for tests.
- Data binding bridge: per-screen/shared data model with all real paths (preserve existing
  names such as `pause.saveStatus`, `set.search`, `set.dirty`, `inv.*`, `craft.*`, `armor.*`,
  `kb.*`, `codex.*`, `confirm.*`, `machine.*`); list repeaters for slots/recipes/rows/topics/
  toasts; class/state toggles; write back only on change; no per-frame DOM rebuild or layout
  churn. Values update from authoritative Java systems every frame/screen tick with change
  detection.
- Action bridge: one document-root bubbling listener → JNI callback carrying document id,
  element id, action id, item index, button, modifiers (extend the existing click-only
  callback). Java routes to the shared action layer. All mouse buttons (left/right/middle)
  forwarded on **down and up**, plus move/drag, wheel, key down/up, GLFW→RmlUi key mapping,
  text/char input, clipboard/copy/paste, IME composition, gamepad. Fix the raw-GLFW-key-code
  bug in the prototype bridge. UI coordinates must match rendered pixels at all scales/DPI.
- RmlUi feature audit: verify what the installed RmlUi 6 build supports (flexbox, gradients,
  border/radius, box-shadow, transforms, transitions/animations, pseudo-classes, scroll
  clipping/nested scroll, data bindings, decorators, textures, custom elements/events,
  text input). For anything missing (conic gradients, backdrop blur, noise, SVG filters/masks,
  complex blend modes, keyframe loops), implement a custom decorator/render-interface/GL
  composite or a documented static/segmented fallback. Never degrade to flat quads or fake
  assets.
- Native bridge hardening (from `RMLUI_REBUILD_PROMPT.md` Phase 0): resolve/validate all GL
  entry points at boot; single root listener (no per-widget listeners that crash teardown);
  safe process-lifetime context/clean exit code 0; full GL state save/restore with zero GL
  errors; all RmlUi calls on the GL render thread; package Linux `.so` (and Windows `.dll`
  with reproducible build if feasible).
- World backdrop: the game renders the live world first; UI applies scrim/veil/gradient/
  vignette/grain tokens over it. If blur is desired, composite a blurred world FBO or use
  the documented alpha-glass fallback. Never draw `world_*.png` in production.

### 4.2 Token and asset pipeline

- **Tokens:** RCSS has no CSS custom properties. Build a checked-in generator/step that
  flattens `00_design_system/tokens.css` + `ui_theme.json` into RCSS constants/classes
  (e.g. `src/main/resources/rmlui/tokens.rcss` or generated `.rcss` fragments). Preserve
  shipped token names (`void…raise`, `amber`, `teal`, `radar/r0..r4`, `focusRing`,
  `toggleOn/Off`, `optionSelectedBg/Text`, `scrollTrack/Thumb`, `veilTint`, light-law colors,
  status colors). New tokens are namespaced (`--st-*`). Add a test asserting token values
  match `ui_theme.json`/`tokens.css` and no screen hardcodes drifting colors.
- **Fonts:** bundle the missing OFL weights (Chakra Petch 400/500/600/700, Barlow
  400/500/600/700, IBM Plex Mono 400/500/600) into `src/main/resources/fonts/`; register
  them in RmlUi. Display = Chakra Petch, body = Barlow, telemetry/numerics = IBM Plex Mono
  (tabular). Do not use Inter/Roboto/system as the identity face. Keep CJK fallback if needed.
- **Icons:** export `icons.svg` and the needed symbol set into texture atlases at
  16/24/32/48 px @1x/@2x under `src/main/resources/textures/ui_atlas/` (or implement a
  supported SVG/texture path), with a manifest and a test that every referenced icon resolves
  to a real texture. Do not use CSS masks or icon fonts. Real item icons come from the
  game's `ItemIcons`/atlas/boxmodel pipeline, not prototype `items.svg`.
- **Textures/decorators:** export `grain.png`, `grid.png`, `hazard.png`, strata-bands/wordmark
  motifs, chamfered panel nine-patches (TL+BR 10px 45°), survey brackets, focus rings, and
  machine motifs (26 distinct compositions; PNG @2x or GL/RCSS redraw; `OPEN_ISSUES #4`).
  `backdrop-filter`, `mix-blend-mode`, and conic gradients are not assumed — use alpha/FBO
  glass, pre-composited texture tiles, or custom decorators; arc/ring gauges use texture +
  mask or segmented-bar fallback.

---

## 5. Real bindings, actions, and data-contract changes

Preserve these real action families verbatim (exact IDs from `Screens.java` /
`ui_documents/prod/*.json`): `nav.*` (`nav.continue`, `nav.close`, `nav.pause`,
`nav.graphics`, `nav.display`, `nav.camera`, `nav.audio`, `nav.sim`, `nav.controls`,
`nav.codex`, `nav.inventory`, `nav.armor`, `nav.character`, `nav.crafting`, `nav.mainMenu`),
`pause.*` (`pause.new`, `pause.save`, `pause.savequit`, `pause.diagnostics`, `pause.quit`),
`set.*` (`set.apply`, `set.revert`, `set.reset`, `set.applyDisplay`, per-setting action
`set.<settingId>`), `gpu.restartNow`, `audio.test`, `audio.mute`, `kb.*` (`kb.rebind`,
`kb.reset`, `kb.imefix`), `inv.*` (`inv.search`, `inv.cat.*`, `inv.hotbarSlot`,
`inv.packSlot`, `inv.slotCatalog`, `inv.equipHeld`, `inv.calibrate`, `inv.salvage`,
`inv.dropHeld`), `craft.*` (`craft.select`, `craft.make`, `craft.tag.*`),
`armor.*` (`armor.slotClick`, `armor.pickSelect`, `armor.equipSelected`, `armor.equipHeld`,
`armor.unequipSlot`, `armor.pickerClose`, `armor.unequip`), `confirm.keep`, `confirm.revert`,
`confirm.yes`, `confirm.no`, `codex.topic`, and machine controls.

Proposed actions/bindings marked ★ in the design package (`world.begin`,
`set.applyClose`, `set.discardClose`, `ctx.*` context menu, notification tone/icon/ttl,
tooltip focus trigger, machine extras such as `machine.solarIrradiance`, `machine.drillProgram`,
`machine.assemblerProgram`, `machine.roboticsProgram`, `machine.stashContents`,
`machine.researchTree`, `machine.relayLog*`, `machine.pylonLineLoad`, `machine.turret*`,
`machine.conveyorThroughput`, `machine.waterwheelHead`, `machine.capacitorFlowDir`) are
**optional proposals, not shipped actions**. For each one: implement fully with authoritative
state + persistence + tests if it is real and in scope, or omit it / render it as clearly
disabled/read-only; never leave a fake clickable control or invented live value.

Required data-contract work from `qc/DATA_CONTRACT_CHANGES.md` (implement or consciously
reject with documented reason):

1. **Confirm modal:** enforce `isDisplay = !isGeneric` mutual exclusion; Esc on generic
   cancels (`confirm.no`) and resets `pendingConfirm`; keep `confirm.keep/revert/yes/no`
   working; add optional `confirm.progress01`, `tone`, `busy`, `displayLine` if used; display
   confirm countdown is 12 seconds, survives mode changes, focus starts on KEEP, ≤3s critical
   styling, timeout auto-restores + toast. No countdown strobing.
2. **Notifications:** add severity `tone` (`info/success/warn/error`), icon, `ttlMs`; route
   `GameState.toast` through the production UI when a UI screen is active (HUD line only
   in-world); dedupe so each feed appears once; stack max 5, TTL 4.0s, hover pause, 336px
   card grammar, icon+label+accent (never color alone); HUD line top-center 2.6s, max 2 lines.
3. **Tooltips:** hover delay 0.30s + keyboard-focus trigger; anchor/placement with edge flip
   and 8px viewport clamp; long-content max-height/scroll or wrap; Esc dismisses tooltip
   first; disabled controls explain their reason; icon-only controls have tooltips.
4. **Settings rows:** expose `dirty`, `restart`, `disabledReason` to RML; Apply busy state;
   search over label/help/id across all tabs with match count + empty state; footer staged
   model (APPLY/REVERT/RESET/CLOSE + discard unsaved confirm).
5. **Machine workspace:** `machine.wattsLabel`; hide inherited slots/controls per machine
   (`screenId` reuse + template traps); honest empty standby dropdown; add
   `src/main/resources/templates/player_inventory_pane.ui.json` (designed in
   `15_machines/_framework`, 540px pane with hotbar + 6×6 pack + held-stack handling).
6. **HUD:** wire full 6-status mask (currently only DIMMED is emitted — verify live mask
   honestly), compute `gloomStripProgress01`, move pressure label off the hotbar, publish
   top-center/above-hotbar collision offsets; keep HUD L0 laws (`HudA7Controller`).
7. **Localization-ready strings:** preserve `ui_strings.json`/document strings; don't hardcode
   user-facing text in Java rendering where RML strings/keys belong.

---

## 6. Implementation phases and checkpoints

Keep the build green and make small, reviewable changes. Pilot one vertical slice (pause or
graphics) end-to-end before scaling: bridge → tokens/kit → RML/RCSS → real input/action →
automated test → in-engine screenshot review.

### Phase 0 — Baseline & source intake
- `git status` first; do not overwrite user work/backups. Inventory both trees; copy design
  source to `design/rmlui/` only if you need stable repo paths.
- Compile and run existing `HeadlessTest` and `uiprod` GLGate baseline; record results.
- Write `docs/RMLUI_SCREEN_MATRIX.md`: every screen, source prototype/NOTES, RmlUi document,
  controls, authoritative data source, action/handler, real vs proposed, test/evidence status.
- Generate reference captures from prototypes in Chromium if useful (state params listed in
  per-screen NOTES; settings `?tab=<id>`; machines `?machine=<id>`); label them reference only.
- Decide the machine→definition mapping for all 32 IDs, including the 3 UI-only IDs; list
  screens that must be honest standby/read-only.

### Phase 1 — Production RmlUi host + base kit
- Harden/extend the JNI bridge and build the production host (§4.1); verify dynamic docs,
  data bindings, actions, focus, input, scrolling/clipping, text input, GL state hygiene.
- Flatten tokens; add fonts/icon atlases/textures; build the shared RML/RCSS component kit
  matching `00_design_system/strata.css`: panels (base/glass/elevated/framed+brackets/inset/
  callout), buttons (primary/secondary/ghost/quiet/danger/icon/menu-list), nav (rail/
  segmented/chips/F-keys), forms (toggle/slider with ticks/default mark/readout/segmented/
  dropdown/input), rows (settings/keybind/keycaps), data instruments (metrics, status pills,
  segmented progress/heat/fluid tank/radial/durability), feedback (tooltip/toast/modal/scrim/
  empty/skeleton/scrollbar), item slots (rarity/count/durability/enhancement/selection/drag),
  machine controls, chrome (topbar/footer/brackets/version strip).
- **Check:** a dev-only styleguide document rendered in-engine matches the prototype's
  tokens/components/states; no CSS-var reliance; reduced-motion class works; 80/100/140%
  scale and 1280×720–3440×1440 hold.

### Phase 2 — Overlay layer
- Confirm family (display 12s + generic + reset/discard variants as real actions permit),
  toast stack, HUD toast line, tooltips (hover+focus), item analysis card, and (only if wired)
  context menu. Z-order: screen < scrim < modal < toast < tooltip < context menu; focus traps;
  Esc layering; click-through blocked; viewport clamping; hover pause.
- **Check:** countdown modal works over a live screen, corner cases (Esc, timeout, keep/revert,
  mode change), toasts dedupe once, tooltips work via keyboard focus.

### Phase 3 — Boot, main menu, pause
- Boot/loading overlay: use real boot stages/progress from the engine; no fabricated detail
  lines; smooth handoff to main menu; render before first world frame with no fallback flash.
- Main menu: live world backdrop, STRATA lockup, save/world card from real save metadata,
  all real actions (`CONTINUE`, new world with seed validation + confirm + save-first/archive
  old seed, codex, controls, settings, save & quit as applicable), version/build strip,
  keyboard/gamepad focus. Only add `world.begin` if you truly implement it.
- Pause: left panel + right status card, all 8 real actions, save-status state machine
  (saved/unsaved/saving/failed), Main Menu save-first/confirm, diagnostics opens real F4
  graphs, Esc resumes, exits fast, no click-through.
- **Check:** no save loss; cursor/grab transitions verified; focus/keyboard nav; screenshots.

### Phase 4 — Settings shell + 6 tabs
- Header/search/dirty/nav rail/scroll content/pinned footer; registry-driven rows generated
  from `SettingsRegistry.all()` — every unique registered setting present, searchable, with
  real label/help/control/range/options/default and staged edit → APPLY/REVERT/RESET/CLOSE
  semantics matching `Screens.java` (toasts, dirty flags, restart badges, disabled reasons).
- Tabs: graphics (preset hero + pipeline strip using real `Settings.GRAPHIC_PRESETS`, POM
  reload badge), display (current display + four separate GPU facts — saved preference,
  driver availability, detected adapters, active `glGetString` renderer — candidate flow,
  `set.applyDisplay`, 12s countdown, `gpu.restartNow` confirm), audio (4-channel mixer +
  transport `audio.test`/`audio.mute`/last dispatch; real bus levels or static scale;
  muted state copy honest), camera (value-driven FOV cone/exposure diagram, 11 real rows,
  photosensitivity card with exact help copy, `camera.*` live consumers), simulation
  (chronometer dial + freeze governor + autosave ruler, 3 real rows; dial illustrative only
  if labeled or value-driven from `sim.timeScale`).
- Dropdowns inside scroll must not clip (overlay/elevated layer); sliders drag live + keyboard
  fine adjust; search empty state; reset/discard confirms; fix/flag registry help-vs-range
  contradictions honestly.
- **Check:** all tabs operate real consumers (FOV reaches projection same frame, display
  12s transaction, audio faders, sim settings, UI scale live); staged/apply/revert/reset
  round-trips and persists `settings.json`.

### Phase 5 — Controls / keybinds
- 49 actions grouped exactly as `Keybinds.InputAction` defaults; keyboard coverage map
  schematic; rebind capture modal (all input consumed, Esc cancels, modifier handling),
  conflict detection + replacement flow only if implemented with real semantics, reset
  defaults confirm, IME guard `kb.imefix` + watch status, gamepad connected state/glyphs,
  persistence via `Keybinds.save()`. F10 stays reserved for voxel GI; DEBUG_VIEW on P.
- **Check:** real key capture, no duplicate conflicts, rebound keys persist, capture cannot
  leak to gameplay or close the screen accidentally.

### Phase 6 — Workspace screens
- **Inventory (`CARGO MANIFEST`):** hotbar 9 + pack 6×6 bound to `PlayerInventory` (45 slots);
  real item names/icons/counts/durability/rarity/enhancement/selection/hover/focus; search +
  category chips; analysis panel with real facts and gated actions (`inv.equipHeld` armor
  only, `inv.calibrate` with lathe proximity/reason, `inv.salvage` reverse-recipe refund,
  `inv.dropHeld`); drag/drop with exact cursor-held stack identity, left/right split/merge,
  drop outside, creative catalog only in creative mode; close/drop-screen safe (held stack
  returned/never lost); keyboard/gamepad nav; nested scroll safe.
- **Crafting (`CALIBRATION & SCHEMATICS`):** every real recipe from `recipes.json` (55 entries
  today; drive from the file, do not hardcode a stale count) with tags/
  search, station/era/description, real ingredient have/need from inventory, qty stepper,
  CRAFT through `Crafting.craft` overflow-safe, disabled reason when missing, output preview,
  empty/selected states, independent nested scroll.
- **Armor / Character (`RIG & EQUIPMENT` + character sheet):** real `Equipment` 4 slots
  (HEAD/CHEST/LEGS/FEET) and boxmodel paperdoll via GL clip-rect into the element rect
  (`armor.dollArea`), restoring GL state; real icons/empty states; picker (`armor.slotClick`,
  `armor.pickSelect`, `armor.equipSelected`, `armor.pickerClose`) only shows owned,
  compatible, non-broken pieces; compare CANDIDATE vs WORN with real deltas; equip/unequip
  through authoritative equipment operations (pack-full unequip refuses safely); telemetry
  (defense/DR cap 0.75/poise ×1.25 set bonus/HP/hazards/set/hazard immunity), defensive stats
  from real code; character sheet via `nav.character` with real vitals/defenses/suit report/
  mode/in-hand/hotbar snapshot.
- **Codex (`CODEX / FIELD MANUAL`):** 14 real topics from `GuideData`/`guide.json`; entry
  renderers for headers/paragraphs/keybind cards/item-machine cards/mob cards/gaps; keycaps
  read live `Keybinds`; prev/next boundaries; topic switch resets scroll; scroll preservation;
  78ch reading measure; no fake search (design intentionally omits it).
- **Check:** real-input tests for click/drag/split/slider/text/focus/gamepad; authoritative
  state changes and persistence; no item duplication/loss; paperdoll renders real boxmodel.

### Phase 7 — Machine framework + all 32 machines
- Build one shared RmlUi machine workspace template: 1440×780 centered over dimmed world,
  left player inventory pane (540px design width, real slots/held-stack/tooltips, context
  quick-transfer only if real), right machine frame (header ≥48px: power control, editable
  title max 28 chars, status pill icon+label+LED, night-debt badge, recipe dropdown only
  where recipes exist, overclock slider only where real, primary metric, close; process canvas
  with shared vocabulary; 256px side drawer with I/O PORTS cube port configurator + HARDWARE
  (3) module slots). Use a shared RML template + per-machine canvas partial/generator; do
  not copy-paste 32 full documents or use one generic screen with swapped titles.
- Per-machine identity: all 32 IDs (13 power/grid, 10 processing/thermal/fluid, 9 logistics/
  defense/research/tech) get their designed process-canvas motif/composition (see
  `_framework/machines.js`, group NOTES, galleries), while sharing frame/pane/drawer code.
- Bind real machine state from `ElectricalSystem.MachineDef`/`MachineState` and world grid:
  power/energized, status code, active recipe/progress, in/out slot item/count, watts,
  `gridRatio`, temp/heat, fluids, night debt, port modes if stored, custom name if stored,
  overclock if implemented. **Truthfulness rule:** current `MachineState` is mostly
  read/auto-driven; do not fake an interactive power toggle, recipe dropdown, overclock,
  port cycling, hardware inventory, or custom-name persistence. For each control either
  (a) wire the real authoritative behavior end-to-end (update `ElectricalSystem`, save/load
  if persistent, tick/affect simulation, add tests) or (b) render it as read-only/disabled
  with an explanatory label/tooltip. Pending `TODO(bible)` machines (`mach_aether_reactor`,
  `mach_optical_relay_solar`, `mach_steam_geothermal`, `mach_rotary_drill`,
  `mach_fluid_pump_refinery`, `mach_assembler`, `mach_robotics_bay`, `mach_protocol_stash`,
  `mach_research_terminal`) must stay honest standby/locked/no-program states — no invented
  recipes/fuel/tree/stash mechanics.
- Remove inherited nonsense controls per machine (ore slots on lamps/turrets/braziers,
  fluid tanks on conveyors, template dropdowns on sources where no recipe exists, etc.) per
  group NOTES; show only honest metrics. Legacy/canonical distinct identities must remain
  distinct (e.g. `blast_furnace` vs `mach_blast_furnace`, `waterwheel_generator`/
  `waterwheel_gen`/`mach_waterwheel_gen`, `floodlight_tower` vs `mach_floodlight_pylon`,
  `ore_crusher` vs `mach_jaw_crusher`).
- Input/open/close: route machine open/close through `InputController` / `GameState.machineOpen`
  (replace or coexist cleanly with `Hud.drawMachineScreenJson`); while open, consume all
  input, release cursor, suppress weapon fire/world clicks, Esc/close returns to play and
  recaptures correctly; resolve `CONSUME_ALL`; drawers/tabs/dropdowns keyboard+gamepad
  navigable; port configurator faces have clear hit targets + labels (or 6 labeled buttons
  fallback around the schematic if hit-testing is unreliable); responsive scale at
  1280×720 → 3440×1440 and 80/140%; keep nested scroll/clipping correct.
- **Check:** all 32 screens open with real data; status states (RUNNING/IDLE/NO POWER/
  BROWNOUT/OVERHEAT) render honestly; legacy JSON fixes verified; exemplar
  `fluid_pump_refinery` parity; no dead controls.

### Phase 8 — HUD / A7 integration
- HUD remains the L0 GL/command-ring layer (optional RmlUi HUD docs only if zero-alloc,
  dirty-mask, no-focus/no-input behavior is proven; otherwise use the design as spec).
- Implement/align geometry and visual language from `18_hud/NOTES.md` + prototype: top-center
  priority stack (compass 348px, Light Law badge ≥12 LIT / mid LUX / ≤7 GLOOM with 2.0s
  strip, tide banner, HUD toast 2.6s, victory banner), reticle, machine prompt (+30px) and
  5 status codes, damage arcs (400ms camera-relative), bottom-center stack (boss HUD, rewind
  bar, radio subtitles, shape strip 12 forms + lock warning, selected item name 1.6s, hotbar
  9 slots with selection/count/+N/durability), bottom-left vitals + 6 status glyphs,
  right column (save chip, stratum badge, quest tracker, visor/telemetry), water cluster
  (O2 270° dial, depth, current needle, pressure bezel moved off hotbar).
- Wire real snapshot fields; implement required additions: full 6-status mask (verify what
  emits today — only DIMMED is flagged), `gloomStripProgress01`, collision offsets for
  top-center/above-hotbar. Preserve `Hud.hotbarLayout` law unless the design explicitly
  reproduces it; verify all anchors.
- Accessibility: 6 status glyphs shape-distinct under greyscale/CVD (`HudAccessibility`
  flags), reduced-motion, photosensitivity-safe pulses, status never color-only, all values
  from real snapshot; zero per-frame heap allocation; dirty-mask redraws; L0 never focuses
  or consumes input; visibility matrix under menus/profiler.
- Verify on real bright/world frames (not AI backdrops); record comparison evidence.

### Phase 9 — Cleanup, packaging, docs
- After parity, retire `KitApp` rendering / legacy `Menu`/`Inventory` paths cleanly; keep
  `--legacy-ui` only if needed for rollback until acceptance passes. Remove prototype RML
  docs/screens that are superseded or clearly mark them dev-only.
- Update `docs/RMLUI_SCREEN_MATRIX.md` (all controls/handlers/verification), write
  `docs/RMLUI_DESIGN_IMPLEMENTATION_REPORT.md` (what changed, measured results, evidence
  paths, discrepancies found in the delivered package, remaining risks/hardware-only items),
  update `CHANGELOG.md`/README notes and `docs/STRATA_UI_INTERACTION_ACCEPTANCE.md`.
- Verify packaging scripts load native libs and run on Linux; include Windows native build
  if feasible. Clean exit code 0; no native crashes.

---

## 7. Screen-by-screen reference table

| Screen | RML/design source | Real repo source | Key pitfalls |
|---|---|---|---|
| Boot | `01_boot/` | `bf/gfx/BootOverlay.java`, `Main` boot phases | no fabricated lines; handoff timing; no fallback flash |
| Main menu | `02_main_menu/` | `Main`, save metadata, `pause.new` | seed validation; save-first/confirm; no fake continue |
| Pause | `03_pause/` | `Screens.bindPause`, `Services.saveStatus` | all 8 real actions; save state; no click-through |
| Settings shell | `04_settings_shell/` | `SettingsRegistry`, `Screens.bindSettings/onAction` | staged dirty model; dropdown z-order; real rows |
| Graphics | `05_settings_graphics/` | `SettingsRegistry`, `Settings.GRAPHIC_PRESETS` | use real preset tables, not illustrative maps |
| Display | `06_settings_display/` | `DisplayService`, `GpuPrefs`, `Renderer` GL strings | 4 separate GPU facts; 12s confirm; no conflated facts |
| Audio | `07_settings_audio/` | `AudioBus`, `Screens` audio live fields | meters real or static; muted copy honest |
| Camera | `08_settings_camera/` | `SettingsRegistry` camera.*, `Renderer.rtx` | value-driven diagrams; photosensitivity copy exact |
| Simulation | `09_settings_simulation/` | `SimSettings`, `SettingsRegistry` sim.* | dial honest; range vs help contradictions |
| Controls | `10_controls/` | `Keybinds` 49 actions, `Screens.kb*` | capture consumes keys; conflicts; IME; F10 reserved |
| Inventory | `11_inventory/` | `PlayerInventory`, `ItemRegistry`, `Equipment`, `Screens.inv*` | exact held-stack identity; no dup/loss; real icons |
| Crafting | `12_crafting/` | `recipes.json`, `Crafting`, `Screens.craft*` | all real recipes (55 today, don't hardcode); overflow-safe; nested scroll |
| Armor/Character | `13_armor_character/` | `Equipment`, `DesignBridgeHandle`, `Screens.armor/char*` | real boxmodel clip; pack-full safety; real deltas |
| Codex | `14_codex/` | `GuideData`/`guide.json`, `Keybinds` | 14 topics verbatim; conditional entry renderers; no fake search |
| Machines | `15_machines/_framework` + `<id>/` + group NOTES | `machines.json`, `ElectricalSystem`, `ui_screens/machine_*.ui.json`, `MachineScreenLayout`, `Hud` | 32 IDs; 3 UI-only; screenId reuse; inherited controls; TODO(bible) honesty; real vs proposed binds |
| Modals/overlays | `17_modals/` | `KitApp` confirm/notify/tooltips, `DisplayService`, `Screens` | confirm mutual exclusion; dedupe toast routing; focus trap |
| HUD | `18_hud/` | `Hud.java`, `HudA7Controller`, `HudSnapshot` | L0 zero-alloc/no-focus; 6-status mask; pressure/hotbar collision; bright-frame QA |

Machine groups from the design package:

- **Power/grid (13):** `capacitor_bank`, `catenary_power_pylon`, `dynamo_core`,
  `mach_aether_reactor`, `mach_battery_bank`, `mach_hv_relay_transformer`,
  `mach_optical_relay_solar`, `mach_steam_geothermal`, `mach_waterwheel_gen`,
  `waterwheel_generator`, `waterwheel_gen`, `camp_transformer_box`, `field_tether_stake`.
- **Processing/thermal/fluid (10):** `arc_brazier`, `arc_calibration_lathe`, `blast_furnace`,
  `fluid_pump_refinery`, `mach_blast_furnace`, `mach_fluid_pump_refinery`,
  `mach_jaw_crusher`, `mach_rotary_drill`, `ore_crusher`, `thermal_smelter`.
- **Logistics/defense/research/tech (9):** `camp_sentry_turret`, `conveyor_belt`,
  `floodlight_tower`, `mach_assembler`, `mach_floodlight_pylon`, `mach_protocol_stash`,
  `mach_research_terminal`, `mach_robotics_bay`, `oscilloscope_field_console`.

---

## 8. Performance, accessibility, and responsive laws

- **Performance budget:** do not regress UI render/boot cost by more than ~2× versus the
  measured baseline without a measured reason; record boot ms, render EMA, frame time,
  memory. Use change-detected data pushes, list diffing/bounded updates (45-slot inventory on
  events, machines ≤3 animated elements, toasts capped 5, ambient loops paused when
  inactive/reduced-motion). No per-frame DOM rebuild/layout churn; gauge fills via width/
  transform; HUD zero-alloc proof. Keep 3440×1440 responsive.
- **Input contract:** real mouse move/down/up/drag/right/middle release/wheel; text caret/
  selection/copy/paste/IME; Tab/Shift+Tab, arrows, Enter/Space, Esc, Home/End, PgUp/PgDn;
  gamepad focus/activate/adjust/scroll; visible 2px amber focus ring; modal traps; Esc
  closes topmost only; cursor grab/free + Alt peek preserved; no stale-hover activation; no
  cross-layer click-through; UI scale 80/100/140% + DPI keeps hitboxes exact.
- **Accessibility:** WCAG AA body contrast; ink-faint restricted to decorative micro-caps
  or raised to #66798A (OPEN_ISSUES #1); status always icon+label+LED, never color-only;
  dedicated disabled tokens + reason tooltips; hit targets ≥44px primary/≥32px compact;
  reduced-motion kills ambient loops/slides but keeps opacity fades; photosensitivity rules;
  +30% string-expansion check; keyboard/gamepad parity.
- **Responsive:** all screens + 32 machines at 1280×720, 1920×1080, 2560×1440, 3440×1440
  and scale 80/100/140 (plus 1366×768/1280×1080 where existing gates use them). No clipping,
  overlap, horizontal scroll, clipped dropdowns/modals/tooltips, or unreachable controls;
  content max-widths respected on ultrawide; machine workspace fits 720p without losing
  required controls (wrap/collapse drawer if needed).

---

## 9. Verification & evidence (mandatory)

1. **Real-input tests:** dispatch actual mouse/keyboard/gamepad/text events through
   `InputController` → production Rml host → action layer; do not bypass hit-testing with
   `clickById`/direct `onAction` shortcuts for acceptance. Cover every actionable control on
   every screen (generated 100% action-handler coverage), scroll + nested-scroll clicks,
   right-click split/merge, drag/drop/drop-to-world, sliders drag + keyboard, text editing/
   caret/selection/paste, tab/arrow focus, gamepad nav, modal focus trap, confirm countdown/
   timeout, all 32 machine screens (real interactions where wired; honest read-only checks),
   cursor grab/free and panel click isolation (no weapon fire).
2. **In-engine visual screenshot matrix:** all screens including 32 machines × viewports
   (1280×720, 1920×1080, 2560×1440, 3440×1440; include 1366×768/1280×1080 where available) ×
   scales 80/100/140; save under `docs/RMLUI_VISUAL_EVIDENCE/` with a report. Inspect the
   actual images yourself; compare against prototype reference captures for layout/identity;
   check pixel/contrast/theme law; iterate on typography, hierarchy, spacing, alignment, and
   visual defects until it genuinely matches the FIELD SURVEY // LIVING GRID package. Never
   present browser reference frames as in-engine captures.
3. **Asset validation:** every icon texture/atlas tile/item icon/machine motif resolves;
   no magenta/blank/placeholder icons; icon contact sheet; fonts render crisp at 1x/2x;
   token parity test with `ui_theme.json`/`tokens.css`.
4. **Regression gates:** `scripts/dev_test.sh` / `HeadlessTest` updated and green; `GLGate`
   (including production-UI path) green with 0 GL debug errors, clean exit code 0, says
   compatibility, gameplay unaffected when UI closed; HUD zero-alloc/dirty-mask evidence;
   packaging/native loading verified.
5. **Report hardware-only items honestly:** real monitor enumeration/fullscreen/display
   confirm on real GPU, GPU preference restart, real input devices, real frame performance
   under llvmpipe caveat — list operator-side checks separately.
6. **Deliverables:** `docs/RMLUI_SCREEN_MATRIX.md`, `docs/RMLUI_DESIGN_IMPLEMENTATION_REPORT.md`,
   `docs/RMLUI_VISUAL_EVIDENCE/`, updated acceptance/changelog/README; record design-package
   discrepancies and any consciously rejected proposed actions/bindings.

---

## 10. Definition of done

- [ ] Production player-facing UI renders from RmlUi 6 documents in the real game with the
      delivered FIELD SURVEY // LIVING GRID design language (tokens, type, chamfer/brackets,
      strata bands, telemetry, iconography, glass/veil over live world).
- [ ] Boot, main menu, pause, settings shell + all tabs, controls, inventory, crafting,
      armor/character, codex, overlays, and all 32 machine workspaces are implemented and
      reachable through real navigation.
- [ ] Every enabled control is wired to authoritative game state/action and tested; disabled
      controls explain themselves; no fabricated values or TODO-machine mechanics.
- [ ] Confirm/display transaction, notifications/tooltips, keybind capture, drag/drop,
      paperdoll, machine open/close, HUD/A7 integration all preserve real behavior and saves.
- [ ] HUD remains L0 (no focus/input steal, zero per-frame allocation, dirty masks, CVD/
      greyscale/reduced-motion) and matches the HUD design spec on in-engine frames.
- [ ] Real-input tests pass; HeadlessTest + GLGate green; zero GL errors; clean exit 0;
      performance measured; packaging verified.
- [ ] Full in-engine screenshot matrix captured and visually inspected; implementation
      report + screen matrix + evidence + updated docs delivered.
- [ ] Legacy/Kit rendering retired after parity (or documented rollback), with no dead code
      paths claiming to be production UI.

---

## 11. Working method

- Inspect `git status` and existing work first; never discard user changes, saves, backups,
  or unrelated files. Keep changes scoped and build green at each phase.
- Start with the pilot slice and the bridge/kit; prove real rendering + real input + real data
  before mass-producing screens.
- After every phase: build, run tests, capture real screenshots, inspect them, fix what looks
  wrong, and report concrete evidence. Do not claim completion from compilation or headless
  logic alone — the design package explicitly warns that a green interaction suite over a
  blank framebuffer is a failure.
- Report honestly: what changed, what was verified, what remains open/hardware-only, and any
  place where the delivered prototype conflicted with real game data or RmlUi capability.
