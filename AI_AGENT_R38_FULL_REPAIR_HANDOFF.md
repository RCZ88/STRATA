# STRATA R38 Full Repair Handoff — Fresh AI Session

You are taking over the STRATA/MinecraftClone project in a completely fresh session. Do not trust previous round claims. The current project has many passing headless checks but the live game is still visibly broken. Treat the screenshots, source, and latest runtime log as the truth.

## First response required: baseline only

Before editing anything, inspect the supplied files and reply with a baseline report. Do not begin a broad rewrite until the report is complete.

Your baseline report must contain:

- current commit and dirty-worktree summary;
- exact build/run command used;
- active UI host and active renderer path;
- active player rig key and the model key actually rendered;
- the exact texture sampler settings loaded from `user_settings.json`;
- `[GL] vendor=... renderer=... version=...`;
- a fresh screenshot of gameplay, third person, settings, inventory, and character select;
- latest FPS, 1% low, frame time, hitch count, freeze count, queue depths, and GPU pass timings;
- whether each issue below reproduces.

Never use a passing headless battery as proof that the live visual problem is fixed. Never use stale `build/classes` as proof. Rebuild from source and record the build output.

## Current confirmed evidence

The latest runtime log shows a severe performance failure:

- approximately 11 FPS average;
- 114 hitches and 17 freezes in about 98 seconds;
- main-thread contention in `World.enqueueRelight`, `World.relightQueueSize`, and `LongOpenHashSet`;
- fluid updates repeatedly enqueue relights;
- `Renderer.runEyeAdaptation` blocks on synchronous `glGetBufferSubData` calls for 150–480 ms;
- large synchronous voxel/GI uploads block in `glTexSubImage3D`;
- mesher/upload/dirty queues grow continuously;
- `RmlUi.nUpdate` also creates 150–190 ms stalls;
- the latest local run reports Intel Arc, not NVIDIA RTX.

Use `logs/perf_20261226_190658.log` as the performance baseline.

## Issue 1 — Character rig does not follow the selected character

The selected character/skin and the visible third-person body are not reliably the same model.

Audit this exact chain:

```text
character-select click or C key
 -> CharacterRigs.select()/debugCycle()
 -> Settings playerRigIdx
 -> CharacterRigs.selectedKey()
 -> Renderer.tpRigKey()
 -> Renderer.tpRigModel()
 -> renderThirdPersonBody()
 -> AnimRuntime.Player owner key
 -> DesignBridge model and clip data
```

There is an especially suspicious cache in `Renderer`: `tpRigModelCache` is initialized once, while `tpRigKey()` can change at runtime. Prove whether changing the rig leaves the cached model from the previous rig. Invalidate or key the cache by the active rig key if confirmed.

Every rig switch must atomically update:

- registry selection;
- visible third-person model;
- animation owner/model;
- clip vocabulary;
- grip socket;
- held item attachment;
- paper-doll/character-select preview;
- armor overlay policy;
- displayed active rig name.

Add a live rig-switch test that cycles through every rig and records:

```text
selected index:
selected registry key:
Renderer.tpRigKey:
resolved DesignBridge model key:
tpRigModel identity/key:
AnimRuntime owner key:
clip name:
body vertex count:
socket name and resolve result:
held-item draw result:
fallback warning, if any:
```

No silent fallback is acceptable. If a model cannot load, show the requested key, failure reason, fallback key, and missing file.

## Issue 2 — Character shape, skin, and proportions do not match the authored model

Do not keep tuning arbitrary scale or offsets by eye. Compare the actual DesignBridge model to the rendered body.

For every selectable rig, dump:

- model key and source JSON;
- bone hierarchy and parent transforms;
- authored frame height/width/depth;
- cube bounds in model space;
- pivot and socket positions;
- texture/material assignments;
- selected `CharacterRigs.scaleFor()` value;
- final world transform used by `renderBoxmodelEntity`;
- armor overlay transform and whether it is allowed for that rig.

The same model must match across character select, paper doll, and third person. Do not normalize each part independently. Do not use the `char_lineman` frame or armor anchors for a rig with a different authored skeleton unless a documented retarget transform exists.

Verify that the body, armor, weapon, and player texture all use the correct DesignBridge model and material. A successful parse is not proof of visual correctness.

Required evidence:

- side-by-side model-space bounds and rendered silhouette;
- third-person captures for every rig;
- character-select preview capture;
- one frame with bone/socket debug lines;
- proof that the currently selected rig is the one rendered.

## Issue 3 — Persistent shaking / character jitter

The previous report removed looping mob camera events, but the live problem remains unproven. Find the actual active source instead of lowering random amplitudes.

Instrument the camera every render frame with:

- camera position and rotation;
- player position and rotation;
- interpolation alpha;
- trauma before/after integration;
- trauma additions and call site;
- shake X/Y, roll, kick, FOV kick;
- walk bob and landing spring;
- third-person orbit/boom/shoulder values;
- chunk/camera transform updates;
- number of camera update calls per frame.

Test separately:

1. idle in an empty stable world;
2. idle near mobs;
3. walking;
4. landing;
5. taking damage;
6. attacking;
7. switching first/third person;
8. opening UI;
9. moving while chunks stream;
10. disabling post-processing and TAA.

The report must identify whether the shaking is:

- repeated trauma;
- bob/landing spring;
- third-person camera spring/orbit;
- missing render interpolation;
- duplicate camera ownership;
- chunk/mesh replacement;
- frame-time hitches perceived as shaking;
- TAA/post-processing instability.

Add a regression test proving the idle camera remains numerically stable for at least 10 seconds with no input and no nearby combat events.

## Issue 4 — Hole-shaped square patches / seeing through the world

The ground contains large gray/black square or irregular patches that expose void-like regions. Do not hide them with fog, exposure, wetness, blur, or a darker sky.

Trace one visible hole from screen pixel to world/chunk:

- camera ray and world coordinate;
- chunk key and local coordinate;
- block/shape/material expected there;
- chunk stage/state;
- mesh existence and vertex count;
- upload status and GL buffer ID;
- terrain/light/GI texture layer and data validity;
- depth state, culling, winding, and alpha state;
- whether the hole exists with GI/post/TAA disabled;
- whether the hole exists in wireframe/unlit mode.

Test and distinguish:

- missing mesh;
- stale mesh removed before replacement;
- invalid mesh/index bounds;
- missing chunk data;
- invalid atlas layer/UV;
- broken alpha/cutout;
- depth buffer corruption;
- incorrect chunk visibility/frustum bounds;
- full-volume voxel/light upload failure.

Required proof is a before/after capture at the same camera/world position and a log naming the exact fixed stage.

## Issue 5 — Texture quality is blurry or inconsistent again

The current `user_settings.json` contains `textureQualityIdx: 2` and `taa: true`. Do not assume the project-wide CRISP default is active. Report the effective sampler state at runtime for:

- terrain atlas;
- height/material atlas;
- item icons;
- DesignBridge/player textures;
- armor;
- held items;
- UI icons.

For each path report minification filter, magnification filter, mip state, anisotropy, alpha mode, shader sampler, and texture dimensions. The block texture setting must not be the only path configured.

Prove blur with two captures:

- TAA off / CRISP sampling;
- TAA on / current settings.

Do not fix blur by applying sharpening alone. Make the texture-quality setting authoritative across all relevant asset paths, and persist it without import/reset corruption.

## Issue 6 — Settings UI overflow and overlap

The settings screen still overflows, collapses, and overlaps despite previous density/scroll claims.

Instrument the live RmlUi layout and report every element rectangle, computed width/height, min/max size, overflow mode, scroll viewport, scroll content extent, and z-order. Test 1280x720, 1920x1080, 1280x1080, a small window, and UI scale 1.0/1.5.

Fix the actual layout ownership:

- one bounded shell;
- header and tabs with no wrapping of critical labels;
- one scroll viewport for rows;
- rows that retain their minimum height;
- no absolute child escaping its parent;
- no duplicate settings rows;
- no stale legacy settings document painted over production settings;
- hit testing matching visible controls.

Provide an overflow scan that fails if any visible element lies outside the viewport except intentional overlays/tooltips.

## Issue 7 — Inventory and overall UI remain messy

Treat the inventory, settings, pause, character, and console as one production UI system. They must use the current STRATA design tokens and one active host. Remove legacy overlays and duplicate rendering paths.

For inventory specifically verify:

- bounded hotbar and pack grids;
- creative catalog uses a multi-column grid;
- no white strip or atlas bleed;
- no horizontal overflow;
- scroll clipping and hit testing agree;
- selection is stable and bounded;
- pack-to-hotbar placement works;
- held cursor stack is visible;
- item icon identity and texture are correct.

Capture each screen at the same resolution and provide the element-bound report.

## Issue 8 — Performance repair order

Do not start by adding DLSS labels or reducing random graphics settings. Fix measured stalls in this order:

1. remove main-thread/worker lock contention around relight queues;
2. coalesce and bound relight production from fluid and chunk initialization;
3. prevent full synchronous GPU readbacks from eye adaptation;
4. budget or defer 3D voxel/light texture uploads;
5. bound chunk generation/meshing/upload work per frame;
6. remove expensive per-frame DesignBridge/model rebuilding or cache it safely;
7. profile and bound native RmlUi updates;
8. only then tune render distance, GI, TAA, and render scale.

Each step needs before/after measurements from the same scene. Report average FPS, 1% low, P95/P99 frame time, worst frame, hitch count, freeze count, queue depths, and stage timings. Do not claim optimization from a lower render scale alone.

## Runtime truth requirements

The latest local capture reports Intel Arc rather than RTX. NVIDIA use is unproven unless the same run reports an NVIDIA GL vendor/renderer. Do not claim DLSS, Frame Generation, hardware ray tracing, or path tracing unless actual SDK/API code and runtime evidence exist. The current engine appears to use OpenGL, custom GI/SSR, TAA, and FSR1 EASU/RCAS.

## Required phase-by-phase response format

After each phase, stop and report:

```text
PHASE:
FILES CHANGED:
ROOT CAUSE CONFIRMED:
ROOT CAUSE DISPROVED:
RUNTIME PATH:
TEST COMMANDS:
AUTOMATED RESULTS:
LIVE CAPTURES:
PERFORMANCE BEFORE/AFTER:
REMAINING FAILURES:
NEXT ACTION OR BLOCKER:
```

Do not mark a symptom fixed because a headless test passes. Do not silently fall back to an older renderer. Do not overwrite user saves/settings. If a live proof is blocked by the GPU/driver, state that clearly and provide the exact command the reviewer must run on the real machine.

## Supplied context files

Read these before coding:

- `docs/R37_ROUND_REPORT.md`
- `docs/R36_REPAIR_REPORT.md`
- `docs/R35_DESIGN_CHARACTER_SYSTEM.md`
- `LAG_AND_NVIDIA_DIAGNOSIS.md`
- `logs/perf_20261226_190658.log`
- `src/main/java/bf/gfx/CharacterRigs.java`
- `src/main/java/bf/gfx/Renderer.java`
- `src/main/java/bf/gfx/DesignBridge.java`
- `src/main/java/bf/gfx/CameraFeedback.java`
- `src/main/java/bf/game/CombatFx.java`
- `src/main/java/bf/world/World.java`
- `src/main/java/bf/world/ChunkManager.java`
- `src/main/java/bf/world/FluidSystem.java`
- `src/main/java/bf/ui/rml/RmlUi.java`
- `src/main/java/bf/ui/prod/Screens.java`
- `src/main/resources/rmlui_prod/settings.rml`
- `src/main/resources/rmlui_prod/inventory.rml`
- `src/main/resources/rmlui_prod/strata.rcss`

The small ZIP accompanying this prompt contains the focused source/resources and reports. It is not a complete project archive; use it as a repair-context bundle applied to the full checkout.
