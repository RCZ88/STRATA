# Mission prompt: make STRATA UI work end to end

You are the implementation agent for STRATA's production UI. Your job is to fix the UI the game actually loads, make it usable at real window sizes, connect every control to live game state, and prove that settings and world data survive restart in SQLite. Do not stop after producing a mockup, editing design references, or making headless assertions pass.

## Non-negotiable working rules

1. Start by tracing the live boot and screen path from `Main` through `Ui` / `bf.ui.rml.RmlUi`, `bf.ui.prod.Screens`, the native RmlUi bridge, loaded documents, styles, and input callbacks. Confirm which files the packaged game loads. The production host exists under `src/main/java/bf/ui/rml/`, and runtime documents/styles are under `src/main/resources/rmlui_prod/`. Design references under `design/rmlui_design/` are not runtime evidence.
2. Preserve a distinction between three things: visual design, runtime rendering/layout, and game/persistence behavior. A polished RML/RCSS file is not a fix if data bindings or actions are dead. A passing binding unit test is not proof the screen looks or works in the actual GL window.
3. Before editing, record `git status --short`. This workspace may contain unrelated user/agent changes. Do not reset, clean, checkout, or overwrite them. Keep your diff focused and report every file changed.
4. Reproduce each issue in the actual production host at a fixed resolution and UI scale. Save before screenshots and logs. Make one coherent change at a time, rebuild the actual packaged/runtime resources, then capture after screenshots. If a visual issue cannot be reproduced, explain the evidence and continue on independent work.
5. Avoid speculative stack changes. First identify the precise failure in the RmlUi/RML/RCSS host, native bridge, model binding, input routing, or persistence path. Keep the current stack unless measured evidence shows it cannot satisfy a requirement.
6. Do not declare success from a source grep, test count, or screenshot alone. Verify layout, interaction, state mutation, disk persistence, and restart restoration.

## Repository facts to verify against the current checkout

- Production UI host: `src/main/java/bf/ui/rml/RmlUi.java`. Its own contract describes a presentation host that consumes `bf.ui.prod.Screens` view-model data and routes native UI events back to the shared action router.
- Runtime RML and RCSS: `src/main/resources/rmlui_prod/*.rml` and `strata.rcss`. The project has a native bridge; inspect its C++ implementation and JNI build/staging path too.
- Settings registry/controller: `bf.gfx.SettingsRegistry`, `bf.gfx.Settings`, `bf.ui.prod.Screens`.
- Inventory state/controller: `bf.game.PlayerInventory`, `bf.ui.prod.Screens`, and `inventory.rml`.
- SQLite world persistence: `bf.world.save.SaveManager`; main loop integration and shutdown are in `bf.Main`. Verify actual world identity/seed semantics and do not assume one database file means all save flows work.
- Existing UI checks include `R22Checks`, `R25Checks`, `R28Checks`, and the GLGate `rmlui` mode. Existing screenshots are evidence to inspect, not evidence that current behavior is correct.
- KitBudgetProbe independently measured a severe renderer issue: at seed 1337/radius 8 it found 16,562 kit cells requiring 17,819,100 floats against 524,288 floats, with simulated current behavior drawing 665 and dropping 16,085 cells. This is a separate renderer task; don’t let it distract from finishing UI and save work.

## Required execution phases

### Phase 1 — establish the runtime truth

Trace and write down:

- Which UI host is selected at boot and what happens if native initialization fails. Ensure failure is visible and intentional; avoid silently showing an unrelated fallback that hides the real problem.
- Exact runtime files and asset paths loaded in development and packaged builds.
- The full model flow for settings, inventory, pause/menu, world selection, and save status: source of state → view model → native binding → RML → event → action handler → state mutation.
- Input ownership/focus, mouse coordinate scaling, framebuffer versus logical window dimensions, resize callbacks, scroll delivery, and screen/modal lifecycle.
- Current screenshots/logs at 1280x720, 1920x1080, and the smallest supported window, at default and high UI scale. Record clipping, overflow, overlap, invisible controls, broken icons, dead clicks, and console/native warnings.

Create a concise issue table with symptom, reproducible steps, root cause, affected files, and proposed acceptance check. Do not begin broad styling until this is understood.

### Phase 2 — define and implement the UI system

Build a consistent interface from the existing visual language. Keep the industrial STRATA palette, typography, spacing, readable hierarchy, restrained texture, and clear interaction states. Use the design package as a source of intent, then implement in the production runtime files.

Requirements:

- Establish shared tokens/components in production RCSS: spacing, type scale, colors, borders, surfaces, focus, hover, pressed, disabled, warning/error/success states. Avoid copy-paste one-off values across documents.
- Build adaptive layout using supported RmlUi/RCSS features. Explicitly test viewport constraints and overflow behavior; do not assume browser-only CSS properties work in RmlUi.
- Long content must scroll inside a bounded viewport. Header, navigation, and action footer must remain usable. Content cannot paint or receive clicks outside its panel. Scrollbar/wheel/drag behavior must work through native input.
- Align drawing and interaction: an element’s visible bounds, focus bounds, and clickable bounds must agree at all scales and after resize.
- All dialogs have clear titles, primary/secondary actions, keyboard navigation, escape/back behavior, and focus restoration. Destructive actions require a clear confirmation flow.
- Use proper loading, empty, disabled, pending, success, and failure states. Never leave a blank panel or silently ignore an unavailable action.

### Phase 3 — finish the required screens

**Settings:**

- Every registry row must show the correct label, help text, current/staged value, and a control matching its type. Bind interactions to the actual `SettingsRegistry` rows and preserve validation/ranges.
- Implement apply/revert/reset behavior with an honest dirty state. A successful Apply must persist and show success; failures must remain visible and retain recoverable user input.
- Long tabs/search results must scroll without overflowing. Apply/reset controls remain reachable. Search, tab navigation, sliders, toggles, options, and text inputs must work with mouse and keyboard.
- Changing settings must not claim persistence before the disk write succeeds. Test close/reopen of settings and full process restart.

**Inventory:**

- Render the complete live inventory in a stable, clearly aligned grid. For each slot show correct icon, count, selection, durability/equipment state where applicable, and empty state.
- Use a single slot geometry source for both rendering and hit-testing. Implement and test selection, move/swap, split/stack, equip/unequip, crafting handoff, and close behavior as supported by existing game semantics.
- Confirm all slots fit at tested viewport sizes; long item names/tooltips must not escape the screen. Do not fake inventory content with static demo rows.

**Main menu / world selection / pause / save feedback:**

- The world screen must list actual saved worlds with useful identity (name/seed/last saved), allow create/open/return, and show empty/error states. If current persistence supports only one world, either make that limitation explicit in the UI or implement isolated world identities end to end; never show selectable worlds that all load the same state.
- Pause must offer a real save action/status and return-to-menu flow. Show pending/success/failure accurately. Closing the game must not discard accepted save work.

### Phase 4 — persistence contract and implementation

First map current behavior; then fix gaps. Keep SQLite as the authoritative world store unless evidence proves otherwise.

**Settings:** enumerate every visible setting and trace edit → apply → serialization → disk → new process → restored value → applied runtime consumer. Include key migration/backward compatibility and malformed-file/database handling as appropriate. Settings persistence is distinct from world persistence; make both reliable.

**Worlds:** define/verify world identity. Trace create → select → load → mutate chunks → mutate player/inventory/ledger → autosave → close → reopen. Ensure separate worlds cannot overwrite each other if multiple worlds are offered. Ensure save completion means the background writer has completed the transaction, not merely queued a request. Drain or safely finish queued writes on shutdown. Surface busy/failure/recovery states to the user.

Use temporary isolated database paths for all automated tests. Never wipe or repurpose the user’s existing `saves/strata.db`. Exercise WAL, reopen after abrupt interruption where feasible, migration, writer unavailable/locked database behavior, and retry semantics. Keep fallback save work bounded on the render thread.

### Phase 5 — test the real product loop

Use the existing GLGate `rmlui` capture route and actual game host. Add automation only where it drives real production input and events. A probe that directly invokes controller methods does not prove a button works.

Required verification:

1. Compile/package with the project’s actual build process and verify the built artifact includes current RML, RCSS, fonts, and textures. Confirm runtime logs show the production host and expected documents loaded without binding/native errors.
2. Capture before/after production screens for settings, inventory, world menu, pause/save state at 1280x720 and 1920x1080, plus the smallest supported size; include a high UI scale case.
3. Drive real clicks/scroll/keyboard: switch settings tabs, adjust at least one toggle/slider/option, apply, reopen settings, restart the process, and verify restoration. Exercise inventory selection/move/equip and confirm the actual player inventory changes.
4. Create/open a temp world, make a block edit, change player position and inventory, save, quit, restart, reopen, and verify all return. Test a second world if multi-world UI exists. Verify a failed or locked save displays failure and does not say “saved.”
5. Re-run relevant automated tests and report exact command/output. Include screenshots, logs, and a concise result table. Fix failures before reporting completion.

## Stop-the-loop rules

- Do not repeatedly tweak CSS by eye without checking screenshots and computed/observed bounds. Record the viewport, scale, and exact element that failed.
- Do not add a second controller or persistence source for the same feature. Route through the current single source of truth unless you document and migrate the old path.
- Do not add “success” test assertions that only search source text or directly call handlers while bypassing the UI event route.
- If a feature cannot be completed because an API or host limitation is real, first produce a minimal reproducer, identify the exact limit in the bridge/runtime, and propose the smallest compatible bridge change. Don’t silently fake the feature.
- Finish one screen and its real interactions before spreading incomplete styling across every screen.

## Delivery format

At the end provide:

1. Root causes found, with file/line references.
2. Files changed and why.
3. Exact build/test/capture commands and pass/fail output.
4. Before/after screenshot paths at each required resolution.
5. Settings and world save round-trip results, including the temporary DB path used.
6. Remaining failures/limitations, with reproduction steps. Do not call the work complete while required checks are failing or unrun.
