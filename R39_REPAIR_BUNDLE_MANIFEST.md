# R39 GLM Handoff Bundle Manifest

This is a focused context bundle for GLM (no local repo access), not a full project archive and not a fix claim. It contains the complete paste-ready handoff packet plus focused source files and evidence needed for round-1 diagnosis/approval.

## Read first

- `R39_GLM_HANDOFF_PACKET.md` — single paste-ready file: GLM handoff prompt + user raw requirements verbatim + back-and-forth protocol + R39 visual evaluation + OpenCode round-1 evidence report.
- `R39_OPENCODE_EVIDENCE_REPORT.md` — OpenCode round-1 diagnostic evidence (runtime truth, confirmed CME/native crash blockers, Issue 0 RCSS/font failures, DesignBridge catalog summary, open gaps).
- `R39_REPAIR_BUNDLE_MANIFEST.md` — this file.

## Reports and prompts

- `docs/design_agent_prompts/R39_GLM_FULL_HANDOFF_PROMPT.md`
- `docs/design_agent_prompts/R39_OPENCODE_PROMPT.md`
- `docs/design_agent_prompts/R39_GLM_PROMPT.md`
- `docs/design_agent_prompts/R39_USER_RAW_REQUIREMENTS_VERBATIM.md`
- `docs/design_agent_prompts/R39_AGENT_BACK_AND_FORTH_PROTOCOL.md`
- `docs/design_agent_prompts/R39_VISUAL_WORLD_EVALUATION.md`
- `reports/R38_BASELINE_AND_PHASE_REPORT.md`

## Evidence included

- `evidence/crash.log` — confirmed `ConcurrentModificationException` stack (`Renderer.updateRegion:1689`).
- `evidence/r36gate.log` — live gate log showing `[frame-crash]`, 284 font-face warnings, RCSS syntax errors, no captures.
- `evidence/run_ui.log` — live boot log (GPU verify failure, unresolved model keys, structures, UI host boot, rig boot, perf lines).
- `evidence/latest_perf.log` — hitch/freeze stacks from 23:41 run.
- `evidence/asset_report.json` — 336 errors, 1 warning, 36 checked / 12 missing entities, 53 egg icons / 0 missing.
- `evidence/hs_err_pid483149.log`, `evidence/hs_err_pid488850.log` — native teardown SIGSEGV crash dumps.
- `evidence/r36_console_root_window_1280x720.png`, `evidence/r36_console_gamemode_suggestions_1280x720.png` — pre-existing/stale gate captures (not current proof; console not visibly painted).

## Focused source/resource files included

UI/input: `InputController.java`, `Ui.java`, `RmlUi.java`, `Screens.java`, `Console.java`, `CommandDispatcher.java`, `BrigadierCommands.java`, `console.rml`, `strata.rcss`, `native/rmlui_bridge.cpp`.
Runtime/world/render: `Main.java`, `Renderer.java`, `ChunkManager.java`, `World.java`, `DesignBridge.java`, `CharacterRigs.java`, `AnimRuntime.java`, `Atlas.java`, `HandRenderer.java`, `Player.java`, `BoxmodelMob.java`, `MobManager.java`, `Mesher.java`, `FluidSystem.java`, `ThirdPersonFeel.java`, `CameraFeedback.java`, `FeelSettings.java`, `PlayerFeel.java`, `CombatFx.java`, `ItemIcons.java`.
Focused assets/shaders: local boxmodels for selectable rigs, weapon boxmodels, relevant shaders (`chunk.vert/frag`, `prepass.vert`, `shadow.vert`, `blur.*`, `easu.*`, `rcas.*`, `eye_adapt.comp`, `eye_histogram.comp`).

## Explicit gaps (must not be treated as verified)

- No live screenshot yet for `/`, `/game`, or game-mode suggestions; current live gate was blocked by the confirmed CME frame crash.
- Issues A–F are not yet live-verified; see the table in `R39_OPENCODE_EVIDENCE_REPORT.md` §3.
- Full per-asset DesignBridge metadata inventory (bones/clips/dimensions/anchors/sockets/material bindings for every rig, mob, structure) is not yet extracted; only catalog-level facts are included.
