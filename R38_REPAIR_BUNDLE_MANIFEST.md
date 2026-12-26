# R38 Repair Bundle Manifest

This is a focused context bundle, not a complete project archive. Apply it alongside the full MinecraftClone checkout.

## Handoff

- `AI_AGENT_R38_FULL_REPAIR_HANDOFF.md`
- `AI_AGENT_FIX_HANDOFF_PROMPT.md`
- `AI_AGENT_VISUAL_DEFECT_ADDENDUM.md`

## Reports and evidence

- `docs/R37_ROUND_REPORT.md`
- `docs/R37_WETNESS_RESEARCH.md`
- `docs/R36_REPAIR_REPORT.md`
- `docs/R35_DESIGN_CHARACTER_SYSTEM.md`
- `docs/R31_DESIGN_UI_SYSTEM.md`
- `docs/R31_DESIGN_INVENTORY_UI.md`
- `docs/STRATA_120FPS_OPTIMIZATION_REPORT.md`
- `LAG_AND_NVIDIA_DIAGNOSIS.md`
- `logs/perf_20261226_190658.log`

## Runtime, camera, rig, model, and rendering sources

- `src/main.java/bf/Main.java` (see actual archive path: `src/main/java/bf/Main.java`)
- `src/main/java/bf/gfx/Renderer.java`
- `src/main/java/bf/gfx/DesignBridge.java`
- `src/main/java/bf/gfx/CharacterRigs.java`
- `src/main/java/bf/gfx/CameraFeedback.java`
- `src/main/java/bf/gfx/FeelSettings.java`
- `src/main/java/bf/gfx/PlayerFeel.java`
- `src/main/java/bf/gfx/ThirdPersonFeel.java`
- `src/main/java/bf/gfx/AnimRuntime.java`
- `src/main/java/bf/gfx/Atlas.java`
- `src/main/java/bf/gfx/ItemIcons.java`
- `src/main/java/bf/gfx/HandRenderer.java`
- `src/main/java/bf/game/CombatFx.java`
- `src/main/java/bf/entity/Player.java`
- `src/main/java/bf/entity/BoxmodelMob.java`
- `src/main/java/bf/entity/MobManager.java`
- `src/main/java/bf/world/World.java`
- `src/main/java/bf/world/ChunkManager.java`
- `src/main/java/bf/world/Mesher.java`
- `src/main/java/bf/world/MeshSnapshot.java`
- `src/main/java/bf/world/FluidSystem.java`

## UI and input sources

- `src/main/java/bf/ui/Ui.java`
- `src/main/java/bf/ui/rml/RmlUi.java`
- `src/main/java/bf/ui/prod/Screens.java`
- `src/main/java/bf/ui/BrigadierCommands.java`
- `src/main/java/bf/ui/Console.java`
- `src/main/java/bf/ui/CommandDispatcher.java`
- `src/main/java/bf/ui/kit/KitLayout.java`
- `src/main/java/bf/ui/kit/KitApp.java`
- `src/main/java/bf/game/InputController.java`
- `src/main/resources/rmlui_prod/settings.rml`
- `src/main/resources/rmlui_prod/inventory.rml`
- `src/main/resources/rmlui_prod/character_select.rml`
- `src/main/resources/rmlui_prod/strata.rcss`
- `src/main/resources/ui_documents/prod/graphics.json`
- `src/main/resources/ui_documents/prod/inventory.json`
- `src/main/resources/ui_kit_styles.json`
- `src/main/resources/ui_theme.json`

## Focused assets and shaders

- selectable character boxmodels: `vanguard_base_rig`, `vein_walker`, `runeblade_vanguard`, `char_lineman`, `core_knight`, `horizon_vane`, `vein_walker_v9`
- focused held-weapon boxmodels referenced by the rig registry
- `chunk.vert`, `chunk.frag`, `prepass.vert`, `shadow.vert`
- `blur.vert`, `blur.frag`, `easu.vert`, `easu.frag`, `rcas.vert`, `rcas.frag`
- `eye_adapt.comp`, `eye_histogram.comp`
- `native/rmlui_bridge.cpp`
