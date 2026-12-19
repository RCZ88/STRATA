# STRATA — Full RmlUi 6 Production UI Rebuild (Agent Task Prompt)

## Mission

Replace the hand-written Java UI toolkit (`bf.ui.kit.KitApp`, `KitLayout`, `KitDraw`, `KitFont`, `KitStyle`, `KitDocument`, `bf.ui.prod.Screens`) and the legacy `bf.ui.Menu` / `Inventory` / `MachineScreenLayout` screens with a **complete, production-grade RmlUi 6 UI** that covers **every player-facing interface in STRATA**: main menu, pause, settings, controls/keybinds, inventory, crafting, armor/character/equipment, codex, confirm dialogs, notifications/tooltips, HUD, **all 32 machine UIs**, and all icons/assets.

This is not a "settings-only" restyle. **Everything must be beautiful, cohesive, professional, intentionally art-directed, and actually functional.** Every button, slider, toggle, tab, text field, slot, drag/drop, keyboard shortcut, and gamepad path must work with real mouse/keyboard/gamepad input.

Constraints:
- Stay on **Java 21 + LWJGL 3 (GLFW + OpenGL) + the existing JNI bridge + RmlUi 6**. Do not rewrite the game in another language.
- Do not create a second window or GL context. RmlUi renders into the game's existing GL context on the render thread.
- Game logic and authoritative game systems stay intact. UI is presentation + input routing only.
- Do not stop at a prototype or one screen. Ship the entire UI.

---

## Skills & references to read first

1. Read and actively follow `/home/clementzhao/Documents/CZVault/C_AGENT/Skills/frontend-design/SKILL.md`.
   - Commit to one **bold, clear aesthetic direction** with precision; no generic AI aesthetics, no overused default font choices (Inter/Roboto/Arial/system), no predictable dark-SaaS dashboard look, no purple-gradient slop.
   - Deliver distinctive typography, deliberate color/theme, motion/micro-interactions, strong spatial composition, atmospheric backgrounds/depth, and meticulous detail.
2. Read the project docs before changing anything:
   - `docs/STRATA_UI_TECHNOLOGY_COMPARISON.md`
   - `docs/STRATA_UI_V2_HANDOFF.md`
   - `docs/STRATA_UI_RECOVERY_REPORT.md`
   - `docs/STRATA_UI_INTERACTION_ACCEPTANCE.md`
   - `docs/UI_RENDERING_DIAGNOSTIC_REPORT.md`
   - `docs/STRATA_ENGINE_STACK.md`
   - `DESIGN.md`
3. Inspect the existing RmlUi 6 prototype and current production UI:
   - `native/rmlui_bridge.cpp` (~729 lines JNI RenderInterface/SystemInterface/event bridge)
   - `src/main/java/bf/ui/prototype/RmlHost.java` and `UiProto.java`
   - `src/main/resources/rmlui/*.rml` + `theme.rcss` (10 prototype screens)
   - `lib/native/libstrata_rml.so`
   - `src/main/java/bf/ui/kit/*` (to be replaced)
   - `src/main/java/bf/ui/prod/Screens.java` (current action router + view-model bindings)
   - `src/main/java/bf/ui/Menu.java`, `Inventory.java`, `MachineScreenLayout.java`
   - `src/main/java/bf/Main.java` (UI boot, frame composite site, resize/DPI, state priority)
   - `src/main/java/bf/game/InputController.java` (GLFW input, cursor grab/free, UI coordinate scaling)
   - `src/main/java/bf/gfx/SettingsRegistry.java`, `Hud.java`, `Ui2D.java`
   - Gameplay authorities: `PlayerInventory`, `Equipment`, `Crafting`, `Keybinds`, `GuideData`, `Player`, machine systems/world state
   - Legacy content: `src/main/resources/ui_documents/prod/*.json` (15 screens), `src/main/resources/ui_screens/machine_*.ui.json` (32 machines + templates in `src/main/resources/templates/`), `ui_theme.json`, `ui_kit_styles.json`, fonts, textures, boxmodels.
4. Check build/packaging scripts: `build.gradle`, `play-linux-mac.sh`, `PLAY_WINDOWS.bat`, `PLAY_STRATA_R6A.sh`, plus `HeadlessTest` / `GLGate` harnesses.

---

## Phase 0 — Audit + harden the RmlUi 6 bridge (do this before UI design work)

The prior prototype was rejected for engineering reasons, not because RmlUi is incapable. Fix those first:

1. **Bridge stability**
   - Audit the GL function pointer table (`dlsym` in `rmlui_bridge.cpp`). A missing `glUniform2f` entry previously caused a delayed null-pointer crash. Resolve/validate **all** GL entry points used by the render interface at boot and fail fast with a clear error if missing.
   - Remove per-element event listeners on form widgets (previously caused a crash in `EventDispatcher::DetachAllEvents`). Use root/document bubbling listeners + RmlUi data bindings instead.
   - Teardown: keep the RmlUi context process-lifetime to avoid the in-process destruction SIGABRT. If clean destruction remains unsafe, intentionally skip destruction at exit and document it, but **process exit code must be 0** on Linux and Windows.
   - GL state hygiene: save/restore all GL state around RmlUi rendering; scissor/blend/depth/VAO/program/texture bindings must be restored for the subsequent frame; zero GL debug errors.
   - All RmlUi calls must stay on the render thread that owns the GL context.
2. **Input completeness**
   - Forward mouse move, left/right/middle down/up, drag, scroll, key down/up, char/text input (including IME/paste where supported), and gamepad navigation.
   - Preserve the framebuffer/window DPI scaling and UI-scale transform so hit-testing matches rendering exactly.
   - **Right/middle button release must be forwarded** (previous code dropped them). RmlUi must handle scroll/nested-scroll hit-testing correctly.
3. **Production integration**
   - Promote RmlUi to the default production UI path; keep `--legacy-ui` as a temporary rollback only until parity is verified, then remove/retire legacy code cleanly.
   - Build clean host layer (e.g. `bf.ui.rml.*`): context lifecycle, document manager, resource staging (RML/RCSS/fonts/textures/icons/strings), data models, root event bubbling → action router, Java↔RmlUi two-way bindings with change detection, texture registration for icons/atlases, resize/DPI/UI-scale, screenshot/debug API.
   - Support dynamic documents: all screens including 32 machine UIs (the prototype hardcodes 10 screens; do not keep that limit).
4. **Native packaging**
   - Keep/build Linux `.so`; add reproducible **Windows DLL** build (and macOS if feasible) with scripts and docs; package natives in `lib/native/` + resources fallback; verify loading in packaged runs.
5. **Screen/action matrix**
   - Produce `docs/RMLUI_SCREEN_MATRIX.md`: every screen, every control, its authoritative data source, its action, and its verification status. Every markup action must have a real Java handler — zero dead controls.

---

## Design direction — must look genuinely professional and unforgettable

Commit to one cohesive aesthetic that belongs to STRATA's world: **ruined solarpunk + industrial sci-fi + field-survey instrument + frontier cartography**. Name the direction and write a one-page contract in `docs/RMLUI_DESIGN_SYSTEM.md` before building screens.

Follow the frontend-design skill:
- **Typography:** choose a characterful display face + a refined body face + technical mono for telemetry/keys, bundled as OFL TTFs. Avoid generic/overused defaults. Define a full type scale, weights, tracking, line heights, casing rules; verify crisp rendering at 1x/2x DPI and all UI scales.
- **Color & theme:** build a layered token system — void/deep/base/surface/raised/glass + ink tiers + signature accent(s) + semantic success/warn/danger/cryo/voltage. Dominant dark surfaces with sharp accent punctuation; maintain ≥ 4.5:1 body-text contrast; never flat uniform boxes. Define every token in one place (shared RCSS/token generation step) and document it.
- **Surfaces & depth:** real gradients, layered alpha/glass panels, hairline borders, soft shadows, inner bevels, corner brackets/selection signature, subtle noise/scanline/grid/cartographic texture, vignette/blurred world backdrop behind menus (render blurred world to FBO and composite, or equivalent). Every new visual effect must be implemented in the RmlUi render interface/decorators/shaders, not faked with flat quads.
- **Spatial composition:** clear hierarchy, deliberate grid + spacing scale, generous margins, anchored panels/headers/footers, asymmetric or branded layout moments where appropriate; no cramped rows or random empty voids.
- **Motion:** polished transitions for screen enter/exit, hover/press/focus, tab/selection indicators, modal open/close, progress/energy/flow effects, warning pulses, staggered content reveals. Keep durations ~100–250ms, consistent ease curves, and honor a reduced-motion setting.
- **Components library (RML + RCSS):** panels, headers, sidebar/tab nav, list rows, button variants (primary/secondary/ghost/danger/icon), toggles, draggable sliders with value readout, segmented options, selects, text/search inputs with caret/selection, tooltips, modals, toasts, badges/chips, progress/energy/heat/fluid bars, item slots, slot grids, stat rows, key glyphs, scrollbars, focus ring, empty states, skeleton/loading states.
- **Accessibility/robustness:** visible keyboard focus, logical tab order, arrow/Enter/Space/Escape navigation, tooltips on focus, hit targets ≥ 32px, text wrap/ellipsis with no clipping, locale-ready strings, status never conveyed by color alone (pair icon/label), disabled controls explain why via tooltip.

Verify which RCSS features the installed RmlUi 6 build supports (gradients, box-shadow, border-radius, transforms, transitions/animations, flex, grid, custom decorators, data bindings, SVG/image support). If a capability is missing, implement a custom decorator/render-interface path rather than degrading the design.

---

## Icon & asset system — fix this everywhere

- Kill placeholder/missing/dummy icon textures. Build **one coherent icon pipeline**:
  - Real item/block/machine icons from the game's data (`ItemIcons`, atlas tiles, boxmodel renders); crisp at every scale; generate 1x/2x or vector/SVG sources as appropriate.
  - Machine glyphs, status glyphs, energy/heat/fluid icons, key glyphs, category/topic icons.
  - Consistent optical sizing/grid, stroke weights, color tinting, and state variants (normal/hover/selected/disabled/active/warning).
- Inventory/crafting/armor/codex/machine slots and lists must show **real icons** with stack count, durability bar, rarity frame, selection/hover/focus states; tooltips show real facts/stats.
- Keep the true 3D boxmodel paperdoll/equipment preview (GL side-channel) but clip/composite it correctly inside the RmlUi layout; armor pieces must render their real boxmodels.
- Machine UI decorations use the same icon system, not random glyph characters.
- Add an icon contact-sheet verification artifact and automated checks that every referenced item/machine/status icon resolves to a real texture.

---

## Screen-by-screen requirements (all must be finished, styled, and functional)

1. **Boot/loading overlay (`BootOverlay`)** — branded, consistent with the new design system, smooth handoff into the main menu, no visual flash or default-looking fallback.
2. **Main menu** — live world/hero backdrop; strong STRATA title lockup with custom typography; Continue / New World (save-first + confirm modal) / Load or world library if present / Settings / Controls / Codex / Quit; seed input with validation; version/build info; hover/focus motion; full keyboard/gamepad nav.
3. **Pause menu** — Resume, Settings, Controls, Codex, Performance Diagnostics, Save World, Main Menu (warn/confirm if unsaved), Save & Quit; status strip (mode, save status, gamepad, version, persistence state); dim/blur behind live world; Escape resumes.
4. **Settings shell** — category nav (Graphics, Display, Audio, Controls, Simulation, Camera) + search filter; pinned header/footer + scrollable content; staged changes with Apply / Discard / Revert; reset-to-defaults; per-setting label, help text, value, tooltip; dirty indicator; keyboard/gamepad navigation. All 31 registered settings must be present, searchable by label/help/id, and wired to real consumers. No dead or fake rows.
5. **Graphics / Display / Audio / Sim / Camera settings** — draggable sliders (live value while dragging + keyboard fine adjustment), toggles, segmented/option controls, selects, text inputs; display mode changes go through the 12-second confirm transaction; GPU facts are honest and separate: saved preference vs driver availability vs detected adapters vs active renderer (`glGetString`); FOV reaches the live projection the same frame; apply/persist/restart states clearly explained.
6. **Controls / keybind screen** — all 49 actions grouped by category, current key glyphs, conflict detection, click-to-rebind capture modal (press key, Esc cancels, conflict warning), reset defaults, save/persist, gamepad glyphs, zero duplicate-key conflicts.
7. **Inventory** — full-featured: slot grid with real icons, counts, durability, rarity, hover/selected/focus; drag & drop with held stack attached to cursor; left-click move, right-click split/merge, drop outside to world; hotbar; search + category chips (all/resources/tools/circuitry/schematics); sorting; tooltips; empty states; no item-loss edge cases; keyboard/gamepad navigation. Preserve authoritative `PlayerInventory` semantics (durability, mk, pins, enhancements).
8. **Crafting** — recipe list with search/tags/categories + scroll; selected recipe detail with ingredient icons and have/need counts; availability styling; quantity selector; CRAFT consumes ingredients authoritatively via `Crafting.craft` and is overflow-safe; output preview; nested scroll areas must hit-test and clip correctly; no dead CRAFT.
9. **Armor / Character / Equipment** — paperdoll/equipment layout with real boxmodel/item visuals; clicking a slot opens the armor picker modal with candidates + compare panel; EQUIP/UNEQUIP route through authoritative equipment operations; 3-socket law/pins respected; unequip with full pack refuses safely; character stats/sheet readouts.
10. **Codex / Guide** — 10-topic navigation, search, rich content rendering (headings, body, callouts, key-value tables, lists, inline item/machine icons), comfortable reading measure, scroll preservation, prev/next topic navigation, live region info, cross-references; long content must never clip or overflow.
11. **Machine UIs — all 32 machines** — start from `src/main/resources/ui_screens/machine_*.ui.json`, templates, `MachineScreenLayout`, and machine game systems. Build one shared machine panel framework: header (machine name/custom name, power toggle, status LEDs), player inventory pane (or contextual inventory access), machine-specific workspace, energy/fuel/heat/fluid/progress gauges, input/output slots, controls/toggles, diagnostics/telemetry. Each of the 32 machines must have a **purpose-built layout and visual identity reflecting its actual function** — e.g. blast furnace/thermal smelter/ore crusher (thermal + process + progress), battery/capacitor/dynamo/aether reactor (charge/voltage/flow), waterwheel/pump/refinery (fluid tanks/flow), turrets (range/ammo/target/status), conveyor/routing/assembler/robotics (queues/routes), research terminal/oscilloscope (readouts/controls), lathe/brazier/field tether/etc. Every control must bind to real machine state and work (power on/off, slots, toggles, gauges update live). No placeholder/dead controls; no reusing one generic screen with swapped titles. Machine open/close must integrate with InputController state, consume input while open, and never leak clicks to weapons/world.
12. **Confirm modal** — structured title/body, primary/danger actions, focus trap, Escape cancels, timed countdown for display confirm, save-first for destructive world actions.
13. **Notifications / toasts / tooltips / context menus** — stacked, severity-styled, auto-dismiss with hover pause, tooltips on hover/focus, viewport-clamped, readable, animated.
14. **HUD in-world** — hotbar with real icons/selection, health/energy/hunger/status, crosshair, boss bar/status effects, minimal survey-instrument styling, doesn't interfere with cursor grab/gameplay, scales across resolutions, respects visibility settings, zero frame-time regression.
15. **World/save surfaces** — seed input/new-world flow, save status, any world list/library surfaces represented in navigation.

---

## Interaction contract (hard requirements)

- Real input path everywhere: `mouseMove → hover`, `mouseDown → press`, drag updates while pressed, `mouseUp → release/activate`. **All buttons (left/right/middle) forwarded on both down and up.** No stale-hover activation; no hit-test offsets; no click-through to the world.
- Sliders drag live and update value/consumer continuously (and on release); text inputs have working caret, selection, copy/paste, edit keys; Tab/Shift+Tab, arrows, Enter/Space, Escape, Home/End, PgUp/PgDn work; gamepad focus/activate/adjust/scroll works; focus ring always visible.
- Modal focus traps and priority order preserved (console > confirm/display confirm > machine/inventory/UI screens > pause > gameplay). Escape closes top layer. Alt-hold cursor peek and mouse recapture behavior preserved. Wheel routed to UI when open.
- UI scale 80/100/140% and framebuffer/window DPI ratios must keep rendering, layout, and click coordinates perfectly aligned.
- Every enabled control must produce its real effect; disabled controls must not fire and must explain why.
- No action in RML/RCSS is unmatched; no Java handler is unreachable; no setting is cosmetic.

---

## Architecture & performance requirements

- RmlUi 6 owns all player-facing UI: RML for structure, RCSS for styling, RmlUi data models/bindings for reactive values, root event bubbling → Java action router. Java owns game state/actions. No game logic inside markup.
- Data flows only from authoritative systems (`SettingsRegistry`, `PlayerInventory`, `Equipment`, `Crafting`, `Keybinds`, `GuideData`, machine state, `Player`); never fabricate values. Bindings write only on change; no per-frame DOM rebuild/layout churn.
- Preserve game saves and behavior when UI is closed.
- Performance budget: prototype measured ~0.08–0.13 ms/frame render and 31–56 ms boot; do not regress more than ~2x without a measured reason. Record boot, render EMA, frame time, memory. Keep 3440×1440 responsive.
- Zero GL errors, zero native crashes, clean exit code 0. Keep `--legacy-ui` only until the RmlUi implementation passes parity, then remove/retire `KitApp` and legacy UI code cleanly.

---

## Verification & acceptance (real evidence, no fake passes)

1. **Real-input automated tests** — dispatch actual mouseMove/mouseDown/mouseUp/drag/wheel/key/text/gamepad through production InputController → RmlHost path and assert state changes. Do **not** bypass hit-testing with `clickById` / direct `onAction` helpers. Cover at minimum:
   - click every actionable control on every screen (generated coverage test asserting 100% action-handler coverage)
   - click after scrolling + click inside nested scroll areas
   - right-click split/merge, drag/drop, drop-to-world
   - slider drag and keyboard adjustment
   - text input editing, caret/selection, copy/paste
   - keyboard tab/arrow focus, gamepad navigation, modal focus trap
   - display confirm countdown/timeout
   - machine power toggles/slot interactions/gauges for all 32 machines
   - cursor grab/free transitions and panel click isolation (no weapon fire)
2. **Visual screenshot matrix** — every screen including **all 32 machine UIs** × 6 viewports (1280×1080, 1280×720, 1366×768, 1920×1080, 2560×1440, 3440×1440) × UI scale 80/100/140% = zero clipping/overlap/empty regions. Save captures + report under `docs/RMLUI_VISUAL_EVIDENCE/`. Use element-box assertions **and** inspect the actual images yourself; iterate on typography/hierarchy/spacing/alignment/contrast/color/icons until they genuinely look professional.
3. **Icon/asset validation** — every referenced icon resolves to real atlas/boxmodel/texture; no magenta/placeholder/blank-icon artifacts; contact-sheet artifact checked.
4. **Regression gates** — run and pass existing `HeadlessTest` and `GLGate` (or their updated equivalents), including GL debug errors = 0, save compatibility, gameplay unaffected with UI closed.
5. **Packaging** — verify Linux + Windows build/run scripts and native library loading in packaged mode.
6. **Deliverables/docs** — `docs/RMLUI_DESIGN_SYSTEM.md`, `docs/RMLUI_SCREEN_MATRIX.md`, `docs/RMLUI_IMPLEMENTATION_REPORT.md` (what changed, measured results, evidence paths, remaining risks), updated changelog/README notes, and screenshots.

---

## Working method

- Inspect repo + git status first; do not overwrite user work. Keep the build green at every phase; make incremental commits or clear diffs.
- Pilot **one screen first** (pause or settings) end-to-end: bridge → design system → RML/RCSS → real input → automated test → screenshot review. Prove the pipeline before scaling.
- Then proceed in phases: settings suite → main/pause/controls → inventory/crafting/armor/character → codex → machine framework + all 32 machines → HUD/overlays → polish/motion/accessibility → verification/cleanup/removal of KitApp + legacy UI.
- After each phase: build, run tests, capture screenshots, **look at them**, fix what looks bad, and report concrete evidence. Do not claim completion without it.
