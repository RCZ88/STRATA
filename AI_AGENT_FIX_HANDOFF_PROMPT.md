# STRATA/MinecraftClone Repair Agent Brief

You are repairing the current STRATA/MinecraftClone checkout. Treat this as an engineering task, not a visual mockup task. Implement the design through the real game systems, preserve authoritative gameplay state, and prove every important claim with runtime evidence.

## Required collaboration protocol

Work in small, verifiable phases. After each phase, stop and report:

1. What you changed, with exact file paths and line ranges.
2. What you deliberately did not change.
3. Which runtime path is active: production UI, legacy UI, RmlUi, or another fallback.
4. The exact commands/tests/captures you ran.
5. The result of each test, including failures.
6. Any screenshot, log, JSON dump, or performance trace needed for independent confirmation.
7. The next decision you need from the reviewer, if blocked or uncertain.

Do not say “fixed”, “working”, or “implemented” without evidence. If an automated test passes but the live result is still visually or interactively wrong, report the discrepancy and continue diagnosing.

Before making edits, send a short baseline report containing:

- current git commit and dirty-worktree summary;
- active launch command and flags;
- active UI host at runtime;
- a baseline screenshot or capture for pause, settings, inventory, command console, first person, and third person;
- baseline `[GL] vendor=... renderer=... version=...` output;
- baseline FPS/frame-time/1% low, draw calls, triangles, heap/GC, chunk queues, relight queue, and GPU pass timings;
- any compile or runtime errors.

Do not overwrite user changes, generated evidence, saves, or unrelated work. Use a separate evidence directory for every run. Do not use stale `build/classes` as proof: rebuild before testing and record the build command.

## Phase 1 — Establish the active runtime and reproduce the defects

Rebuild from source. Start the game using the same path the user uses, then also run an explicit production-UI launch and an explicit legacy-UI launch if both are supported. Record which one the normal launcher selects.

Verify whether the visible command console is the old HUD console or a production UI document. Verify whether inventory/settings input is handled by `KitApp`, RmlUi, `UiProto`, or the legacy `Inventory/Menu` path.

Create a reproducible defect matrix with PASS/FAIL evidence for:

- `/` shows root commands;
- `/game` or `/gamemode` shows the expected next-word suggestions;
- `/gamemode creative` and `/gamemode survival` execute;
- `/gamemode <partial>` filters suggestions;
- inventory opens, shows a real grid, scrolls, selects an item, drags an item, swaps items, and puts an item into hotbar slots;
- creative catalog can add a full stack to inventory/hotbar;
- settings remains inside the viewport at 1280x720, 1920x1080, and a small window, including non-default UI scale;
- pause keeps the world visible and does not show stale HUD/boss elements over the modal;
- third-person visibly renders the held block, tool, weapon, and equipment;
- camera does not continuously shake when idle;
- textures are crisp and use consistent filtering across blocks, item icons, player, armor, and weapons;
- the runtime renderer is actually NVIDIA when NVIDIA mode is selected.

Do not proceed to broad redesign until this matrix identifies the failing path for every item.

## Phase 2 — Repair command suggestions

Use one command schema as the source of truth. The Brigadier tree, suggestion UI, parser, executor, help text, and command tests must agree.

At minimum, register and test:

- `/gamemode survival|creative|s|c|0|1`;
- `/fly on|off`;
- all commands accepted by `CommandDispatcher` but absent from `BrigadierCommands`;
- nested commands and arguments such as `/spawn mob`, `/give`, `/tp`, `/weather`, `/time`, `/gpu`, `/perf`, and their valid next words.

Suggestions must update after every edit, not only after submit. They must show the next valid token, filter by the current partial token, support keyboard navigation, support Tab completion, and preserve the caret correctly. A bare `/` must show root commands. `/game` must show `gamemode`; `/gamemode ` must show modes; `/gamemode c` must show or complete `creative` and `c` according to the chosen canonical syntax.

The visible suggestion panel must use the current UI design system and must not silently fall back to the old HUD renderer. Add headless parser tests and a live capture proving the visible panel.

## Phase 3 — Repair the production UI host and layout engine

Remove ambiguity between UI hosts. The normal launch path must select one supported production host. If fallback is necessary, log the reason prominently and make the fallback intentional and testable.

Fix layout behavior at the engine level, not by adding arbitrary offsets to individual screens:

- children inside scroll containers must not shrink merely because the viewport is smaller;
- scroll containers must compute real content height and a nonzero scroll range;
- nested scroll containers must apply their own offset and intersect their scissor rectangles;
- hit testing must use the same transformed coordinates as rendering;
- slot grids must remain grids at all supported sizes;
- text must not wrap critical labels, tabs, or button captions unexpectedly;
- fixed-width panels must respond to viewport size and UI scale;
- all modal and workspace screens must stay inside the framebuffer.

Add layout probes that report element rectangles, content height, viewport height, scroll max, and hit-test results. Capture settings and inventory at 1280x720, 1920x1080, and one smaller resolution.

## Phase 4 — Make inventory genuinely usable

Inventory behavior must be authoritative and Minecraft-like:

- clicking a slot selects it;
- dragging carries the exact `ItemStack` identity, count, durability, MK/refinement data, and metadata;
- dropping onto another slot swaps or merges according to the inventory rules;
- dragging a pack item to a hotbar slot places it there;
- right-click/shift-click behavior must be explicit and tested;
- clicking outside returns the held stack safely;
- creative catalog insertion must not duplicate or delete unrelated stacks;
- hotbar selection and inventory selection must not fight each other;
- the selected state must be a clear bounded focus/selection treatment, not a random square or full-screen glow;
- empty, filtered, selected, and held states must all render correctly.

Use one authoritative inventory mutation API. Do not maintain a separate fake UI inventory model. Add a deterministic interaction test covering pick up, move to hotbar, swap, merge, cancel, and close-with-held-stack. Provide a live capture and a before/after inventory dump.

## Phase 5 — Repair settings and pause presentation

Settings must use a responsive shell with a bounded scroll viewport. Test every settings tab, search/filter behavior, apply/revert/reset, and live application. A setting that only changes text but not the renderer is not implemented.

Pause must:

- show the game behind the menu;
- use a translucent glass/tinted veil;
- suppress gameplay HUD elements that should not bleed through;
- avoid turning the entire background opaque black;
- avoid claiming blur if the renderer has no blur pass.

If real background blur is required by the design, implement it as a measured post-process pass or explicitly report the technical limitation and propose the exact implementation. Do not substitute a black rectangle and call it glass.

## Phase 6 — Repair textures, held items, and player presentation

Audit every texture path separately:

- block atlas;
- item/icon textures;
- boxmodel/material textures;
- player rig and armor textures;
- third-person held block/tool/weapon rendering.

For each path, report texture dimensions, color format, mipmap state, minification filter, magnification filter, anisotropy, alpha/cutout mode, and the active shader/sampler. Ensure the intended crisp/quality setting is applied consistently. Do not assume the block atlas setting affects player or item textures.

Add a live third-person evidence scene that cycles through an empty hand, block, tool, weapon, and armor. Record held item ID, resolved asset/model key, socket name, submitted vertex count, and whether the draw reached the entity batch. A screenshot alone is insufficient for a missing-object diagnosis.

## Phase 7 — Diagnose and fix shaking/jitter

Instrument the camera before changing values. For a reproducible idle run, record:

- camera position/orientation over time;
- trauma value and trauma additions;
- bob, landing spring, recoil, sway, FOV kick, and hit-stop contributions;
- fixed-tick count and render-frame count;
- interpolation alpha and frame-time distribution;
- whether the camera is updated once or multiple times per frame.

Test these cases independently: idle, walking, landing, taking damage, attacking, third person, first person, UI open, and chunk streaming. Determine whether the visible shaking is camera feedback, 20-TPS stepping, frame pacing, chunk-stream stalls, or multiple camera owners. Do not merely reduce shake constants until the source is known.

The camera should be stable at idle, interpolate simulation state smoothly, decay trauma to zero, and expose accessibility settings that actually disable the desired channels.

## Phase 8 — Performance and NVIDIA proof

Measure CPU and GPU separately. Do not infer GPU usage from the presence of an RTX laptop or a saved preference.

The runtime proof must include:

```text
[GL] vendor=...
[GL] renderer=...
[GL] version=...
```

On Linux also report `nvidia-smi` output and the selected PRIME/offload environment. If `nvidia-smi` fails, state that NVIDIA execution is unproven. The game must not claim “NVIDIA active” from a preference flag alone.

Report whether the project actually implements DLSS, frame generation, ray tracing, and path tracing. If it does not, say so explicitly. Do not label OpenGL GI/SSR or FSR1 EASU/RCAS as DLSS or NVIDIA frame generation.

Profile at least these buckets:

- simulation/tick;
- chunk generation and decoration;
- meshing and upload;
- relighting;
- GI/voxel texture upload;
- entities and particles;
- UI layout/render;
- garbage collection;
- GPU terrain, water, GI, post, and UI passes.

Prioritize fixes based on measured worst-frame and 1% low impact. Specifically check allocation/boxing in hot loops, relight queue growth, full-volume uploads, excessive draw calls, and missing render interpolation. Provide before/after numbers from the same scene and settings.

## Final acceptance report

Do not finish with a prose claim alone. Deliver:

- changed-file list;
- build command and clean build result;
- automated test results;
- defect matrix with PASS/FAIL;
- screenshots/captures for every repaired UI and rendering issue;
- command suggestion transcript or dump;
- inventory interaction transcript and state dump;
- settings overflow measurements;
- camera instrumentation summary;
- before/after performance table;
- exact active GL vendor/renderer proof;
- known limitations and unresolved failures;
- reproduction instructions for the reviewer.

If any acceptance item fails, mark the task incomplete and explain the blocker. Do not hide failures behind screenshots, stale compiled classes, increased heap size, or a lower render scale.
