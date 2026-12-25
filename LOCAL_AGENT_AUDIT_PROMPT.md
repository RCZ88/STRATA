# Local TUI agent mission: test STRATA, find real defects, and improve the UI

You are a local coding agent with terminal access to this repository. Your main job is to **run and inspect the actual game, reproduce problems, and report evidence-based root causes**. Then fix clear, bounded defects that you can verify. Do not guess from source alone, and do not spend the session rewriting code that is not used at runtime.

## Mission

Audit STRATA as a player would use it. Find what is broken, slow, visually wrong, confusing, or not saved. Test the production runtime paths, especially:

- Framerate hitches, world rendering, trees/foliage, and terrain holes/void views.
- Settings layout, overflow, scrolling, scaling, focus, input, and whether changes really persist.
- Inventory layout, missing/incorrect icons, grid alignment, selection and item movement.
- World creation/selection, automatic/manual save, quit/restart, and restoration of world/player/inventory state.
- Runtime logs, native UI warnings, missing assets, failed bindings, exceptions, and save errors.

Your deliverable is a prioritized, reproducible defect report and, where practical, small verified fixes. Do not treat this as a request to make superficial visual changes without testing.

## Repository-specific starting points

Verify these against the current checkout before relying on them:

- Production UI host: `src/main/java/bf/ui/rml/RmlUi.java`.
- Runtime UI documents/styles: `src/main/resources/rmlui_prod/*.rml` and `strata.rcss`.
- UI actions/view model: `src/main/java/bf/ui/prod/Screens.java` and `bf.ui.rml.RmlUi`.
- Settings: `bf.gfx.Settings`, `bf.gfx.SettingsRegistry`.
- Inventory state: `bf.game.PlayerInventory`.
- SQLite persistence: `bf.world.save.SaveManager`; game loop and shutdown wiring: `bf.Main`.
- Existing UI and GL checks/probes: `bf.debug.R22Checks`, `R25Checks`, `R28Checks`, `GLGate` rmlui mode, `UiClickProbe`, `KitBudgetProbe`, `AssetProbe`, `HeadlessTest`, and `scripts/run_gl.sh`.
- Design references in `design/rmlui_design/` are not proof that runtime uses them. Confirm which host and resources the game actually loads.

## Safety and workspace rules

1. Start with `pwd`, `git status --short`, and relevant project instructions. The working tree may already contain another agent’s changes. Never reset, clean, revert, or overwrite unrelated work.
2. Treat the existing `saves/strata.db` and all user save data as valuable. Never delete, replace, migrate destructively, or use it for test fixtures. Use a new temporary database path for save tests.
3. Do not run destructive cleanup commands. Do not kill unrelated processes. Avoid broad builds that rewrite checked-in/generated outputs unless required; record what the build changed.
4. First perform a read-only diagnosis and capture baseline evidence. Make focused fixes only after documenting a reproducible cause. Keep a list of every file changed.
5. Never claim success from a source grep or a headless test alone. A UI fix must be seen and interacted with in the actual game host. A save fix must be verified after reopening/restarting.
6. If hardware, display, native library, or sandbox limits block a test, state the exact limitation and continue with independent checks. Do not fabricate results.

## Test workflow

### 1. Establish baseline and launch path

- Read project instructions, launch scripts, build configuration, README, and current worktree status.
- Identify the actual supported launch command and production UI host selection. Determine whether the local machine has a usable GL context/display. Check available GPU/runtime information when possible.
- Launch with a bounded timeout and preserve stdout/stderr to a new file under `/tmp` or a dedicated new evidence directory. Never reuse or overwrite another run’s evidence.
- Confirm the loaded UI host, loaded document names, asset paths, save path, and whether failures fall back to another UI.
- Record startup time, steady-state FPS/frame time, and any repeated warnings/errors.

### 2. Reproduce player-facing UI defects

Use the actual runtime window and real input. Capture screenshots before changes. At minimum inspect:

- 1280x720, 1920x1080, and the smallest supported window size.
- Default and high UI scale, plus a resize after the screen is open.
- Settings: every tab, long content, scroll to bottom, search, each control type, apply/revert/reset, keyboard focus, Escape/back, and clicking near panel edges.
- Inventory: all rows/columns, empty and occupied slots, item icon/count, selected item, tooltips, keyboard/mouse selection, move/swap/equip actions supported by the game, and closing/reopening.
- Main menu/world select, pause, confirmation dialogs, and save status.

For each issue, write exact steps, expected result, actual result, screenshot path, relevant log excerpt, viewport and scale. Distinguish layout errors from dead event bindings, stale view model data, wrong coordinate transforms, and unavailable game actions.

### 3. Investigate rendering and lag

- Measure frame-time distribution (not only average FPS) with an idle scene and a representative forest/complex scene. Report median, p95, and worst spikes, resolution, render distance, GPU, and whether GL is hardware or software rendering.
- Use existing probes before building duplicates. Run `KitBudgetProbe` if its class/build is usable and inspect the current `Renderer` submission/buffer paths. A previous run at seed 1337/radius 8 reported 16,562 kit cells, 17,819,100 required floats versus 524,288 capacity, and 16,085 dropped cells. Re-run against current source/assets; numbers can change.
- Distinguish CPU generation/meshing, render submission, GPU fill/shader, and save stalls. Capture timing around each suspected subsystem.
- For trees that appear transparent or incomplete, inspect actual atlas alpha/material settings and capture a repeatable view. For terrain voids, determine whether the cell is air, a missing/unbuilt chunk mesh, an omitted face, a transparent material, or stale GPU geometry. Do not call all holes “texture bugs.”
- Compare identical seed/camera/settings before and after any fix. Add only small, focused counters/probes if existing evidence is inadequate.

### 4. Verify settings and world persistence

Use isolated temporary paths and process restarts:

- Change representative settings from different categories, apply, close/reopen the settings screen, fully exit and restart, and check both stored values and live runtime behavior.
- Check dirty state, cancel/revert, reset, restart-required options, and failure feedback.
- Create or open a **temporary test world**. Change a block, move the player, change inventory, and change a representative ledger/world-state value if accessible. Trigger autosave and manual save, exit cleanly, restart, reopen, and verify every change.
- Check save timing and logs: distinguish queued from committed. Verify close/shutdown waits for or reports pending work. Test a locked/unavailable temporary database if safe and practical; verify the UI does not falsely show success.
- Verify separate-world behavior if the UI offers multiple worlds. If the backend stores only one, report the mismatch instead of pretending multiple entries work.
- Record exact temp paths and clean up only files created by your test. Never touch the user’s existing database.

### 5. Check actual RML/RCSS and packaged output

- Verify the exact files loaded by the development run and built/packaged run. Check resource staging and manifest inclusion for changed RML, RCSS, fonts, and textures.
- Verify bindings are registered before documents load and that binding names/types match the view model. Search runtime logs for failed binding or event messages.
- Inspect RmlUi-supported layout/overflow behavior. Do not assume arbitrary browser CSS works. Confirm actual computed/layout bounds and native mouse/scroll coordinates at each scale.
- Ensure visuals, hit targets, and keyboard focus correspond. A styled control that cannot trigger its production action is broken.

## UI quality bar

When a real visual redesign is needed, design it as a coherent game interface rather than a collection of larger buttons:

- Clear hierarchy, consistent spacing/type/colors, strong contrast, readable labels, restrained decorative treatment.
- Settings content fits the viewport, long sections scroll inside their panel, and primary actions stay reachable.
- Inventory is a balanced, aligned grid with consistent slots, complete live contents, counts, selected/equipped feedback, and useful tooltips.
- Clear focus/hover/pressed/disabled/loading/success/error states.
- Responsive behavior at supported aspect ratios/scales; no text, panel, or clickable region escapes the viewport.
- Keep UI data live. Do not hardcode demo inventory or fake settings values to improve screenshots.

## Fix policy

- Fix the smallest proven cause first and rerun the exact reproduction. Avoid broad refactors until the defect is understood.
- Prefer the existing single source of truth for settings, inventory, screen navigation, and persistence.
- Add a regression test for the underlying behavior where useful, but pair it with an actual GL capture/input check for visual/runtime UI work.
- Keep before/after screenshots and test output. Report remaining issues honestly.
- If a change cannot be verified, label it unverified and explain what blocks verification.

## Final report format

Return a concise report with:

### Findings

Ranked P0/P1/P2/P3. For every issue include symptom, exact reproduction, root cause or confidence level, evidence path/log, and affected source files/lines.

### Fixes made

List changed files and describe behavior changed. If no safe fix was possible, say why.

### Verification

Give exact commands, test/capture results, measured FPS/frame-time, resolutions/scales tested, screenshots, and save round-trip results including the temp DB path. Mark each check PASS/FAIL/BLOCKED.

### Still broken

List remaining issues in priority order with next concrete diagnostic/action. Do not call the project fixed if important checks are unrun or failing.

## First response behavior

Do not immediately start changing files. First summarize the launch/test plan, inspect worktree and project instructions, then gather baseline evidence. Continue through the checks that can run locally without damaging user data. Ask only if a required choice cannot be inferred; otherwise make a careful, reversible assumption and state it.
