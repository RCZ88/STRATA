# Visual Defect Addendum — Attach to the STRATA Repair Brief

The attached screenshots are not acceptable intermediate results. Treat them as concrete reproduction evidence, not as a styling preference.

## Screenshot A — gameplay/rendering failure

The world render is visibly corrupted in several independent ways:

- Large irregular gray and near-black regions appear on the ground and between structures. These are void-like holes, missing terrain, invalid chunk meshes, missing light/voxel data, or failed material samples. They are not intentional shadows.
- The corrupted regions have hard, unnatural silhouettes that do not match terrain geometry, fog, or normal occlusion.
- Some surfaces are blown out with bright orange/white edges while nearby surfaces are extremely dark. This suggests a broken material/lighting/normal/texture path, not merely a high-exposure setting.
- The scene contains obvious texture/material inconsistency: some blocks are readable, while other blocks, props, vegetation, and structures appear noisy, oversaturated, smeared, or incorrectly sampled.
- The player-held object/hand is visually cut off and unclear at the lower-right of the frame. A third-person evidence capture is still required to prove the held item is attached to the player.
- The HUD is layered over the corrupted scene and remains visually noisy. Quest text, gloom/status text, the warning strip, world labels, and hotbar compete with the scene instead of being composited cleanly.
- The overall image appears over-sharpened and unstable: small geometry and textures show harsh edge noise rather than clean voxel surfaces.

### Required rendering investigation

Do not hide the holes by changing fog, exposure, color grading, or adding a black overlay. Determine which of these is responsible for each region:

1. no chunk mesh was generated;
2. chunk mesh exists but was not uploaded;
3. mesh uploaded with invalid vertex/index bounds;
4. terrain/voxel/light texture upload is incomplete or stale;
5. atlas layer or UV is invalid;
6. alpha/cutout blending is wrong;
7. depth state or face winding is wrong;
8. GI/SSR/post-processing is producing the dark/bright regions;
9. camera/frustum/clip state is exposing uninitialized geometry;
10. chunk streaming is removing old geometry before replacement is ready.

For one reproducible position, capture all of the following in the same frame:

- player position and camera position;
- visible, loaded, meshed, dirty, queued, uploaded, and failed chunk counts;
- terrain vertex count and draw count;
- chunk key(s) covering the gray/black hole;
- mesh generation result and upload result for those chunk keys;
- light/GI queue depth and upload byte count;
- active render scale, TAA, GI, SSR, shadows, exposure, and texture-quality tier;
- GL error state after terrain, lighting, and post passes;
- a debug capture with post-processing/GI disabled;
- a wireframe or unlit capture if available.

The defect is only understood when the report identifies the exact failing stage and shows that the same world position renders correctly after the fix.

## Screenshot B — inventory UI failure

The inventory screen is structurally broken, not merely unattractive:

- A huge white rectangular strip appears across the upper-middle of the screen. It is clearly outside the intended inventory panel and covers the UI/world behind it.
- Item icons inside that strip are clipped into partial circular/semicircular fragments. They are not correctly sized slots, and they are not contained by the creative catalog panel.
- The creative catalog is laid out as one overflowing horizontal row rather than a bounded multi-column grid.
- The catalog extends beyond the right edge of the framebuffer. The layout has no effective max width, wrapping, clipping, or scroll viewport.
- The white strip strongly suggests a missing/invalid transparent background, an atlas/texture sampling failure, or a renderer state leak where the slot/icon batch is drawing into a white quad. It must be investigated, not dismissed as a screenshot artifact.
- The normal inventory area shows an empty pack while the hotbar contains items. The UI must prove whether the pack really has no stacks, whether filtering hides them, or whether the pack binding is stale/wrong.
- The hotbar slots are visible, but there is no trustworthy visual indication that a pack item can be dragged into a specific hotbar slot.
- The selected-slot treatment is not clear. Selection must be a bounded state on one slot, not a flashing white block or an oversized highlight.
- The analysis panel occupies a large area while the catalog/grid is allowed to escape the panel. This is a layout ownership failure.
- The bottom instruction line is cramped and wraps awkwardly, which confirms that the screen is not responding cleanly to available width.

### Required inventory investigation

Instrument the inventory screen and report:

- every root and child rectangle after layout;
- the creative catalog viewport rectangle;
- catalog content width/height;
- number of columns and rows actually emitted;
- every icon rectangle and its bound item ID;
- whether icons are drawn inside or outside the catalog scissor;
- the active texture/atlas ID and layer for each broken icon;
- the GL blend, scissor, texture, shader, and framebuffer state before and after the catalog draw;
- the selected item ID, held cursor stack, pack contents, hotbar contents, filter/category, and search query;
- mouse hit-test coordinates and the slot resolved under the cursor.

The catalog must be a bounded grid. It must never render a single unbounded horizontal line. At minimum, it needs:

- a fixed or responsive column count;
- rows that grow vertically;
- a clipped scroll viewport;
- a real scroll range based on content height;
- hit testing transformed by the same scroll offset used for drawing;
- transparent/valid icon backgrounds;
- consistent icon scale and padding;
- no pixels outside the owning panel.

The white strip must be diagnosed by isolating these captures:

1. slot backgrounds only;
2. icon layers only;
3. catalog with the atlas unbound;
4. catalog with a known valid dummy texture;
5. catalog with scissor enabled and disabled;
6. catalog at 1x and 2x UI scale;
7. catalog with the creative list reduced to 9 items;
8. catalog with the list empty.

If the white strip remains with an empty list, the problem is the container/background/compositor. If it appears only with icons, the problem is icon texture/layer/alpha/sampling. If it appears only at a certain list length, the problem is layout overflow or buffer/index corruption.

## Required visual acceptance criteria

Do not mark the repair complete until new captures prove:

- no gray or black void patches at the previously failing world coordinates;
- no unexplained blown-out orange/white material edges;
- blocks, player, armor, tools, weapons, and icons use deliberate consistent texture filtering;
- no inventory pixels escape the inventory shell;
- creative catalog is a readable multi-column grid with bounded scrolling;
- no white strip, clipped semicircle icons, flashing full-slot artifact, or atlas bleed;
- selected item state is clear and stable;
- pack-to-hotbar drag/drop works in the live build;
- the world remains correctly composited behind the inventory;
- before/after screenshots are taken from the same resolution, camera position, UI scale, and graphics settings.

## Required response format for this visual addendum

For each screenshot defect, reply with:

```text
DEFECT:
OBSERVED SYMPTOM:
ROOT CAUSE:
FILES CHANGED:
RUNTIME PATH:
REPRODUCTION:
INSTRUMENTATION ADDED:
BEFORE EVIDENCE:
AFTER EVIDENCE:
AUTOMATED TEST RESULT:
LIVE INTERACTION RESULT:
REMAINING RISK:
```

If the root cause is not known, write `UNKNOWN` and provide the next diagnostic capture required. Do not replace this with a claim that the screen is “better” or that the issue is “probably fixed.”
