# AI Prompts: Texture Blur, UI Layout, Inventory Icons, and Water

This document contains two prompts:

1. **Implementation prompt** — give this to the coding AI working on the MinecraftClone repository.
2. **Research prompt** — give this to a research-capable AI first, then attach its result to the implementation prompt.

The prompts are intentionally strict because previous pasted changes regressed fixes that were already working.

---

## Prompt 1 — Implementation and Regression-Proof Fix

```text
You are working in the MinecraftClone repository at:

/home/clementzhao/IdeaProjects/MinecraftClone

The current build has four regressions that must be diagnosed from the actual
source and fixed, not papered over:

1. Block/material textures are blurry again after another AI pasted changes.
2. The Settings UI still overflows and becomes unusable at different window
   sizes/UI scales.
3. Inventory item icons sometimes render as the wrong white texture or a white
   fallback.
4. The water waves look extremely ugly and every water surface appears wavy.

Do not blindly overwrite existing fixes. Inspect the current git diff and the
actual runtime paths first. Preserve unrelated user changes.

============================================================
A. TEXTURE BLUR: FIND THE REAL REGRESSION
============================================================

Inspect at minimum:

- src/main/java/bf/gfx/Atlas.java
- src/main/java/bf/gfx/Renderer.java
- src/main/resources/shaders/chunk.frag
- src/main/resources/shaders/water.frag
- settings.json and the Settings/SettingsRegistry code
- every texture-array upload and sampler/filter call

The repository already had a texture-quality fix. Its intended behavior is:

- CRISP/default: GL_NEAREST magnification and nearest sampling within the
  selected mip level, so 16x16 voxel textures do not become bilinear mush.
- QUALITY/ULTRA: linear filtering is allowed only when the user explicitly
  selects it.
- The chosen tier must be applied after every texture-array creation and must
  also be applied when settings are changed live.

OpenGL distinguishes magnification and minification filtering. GL_NEAREST
selects the nearest texel; GL_LINEAR blends adjacent texels. Mipmap modes are
separate from the magnification mode. Verify the actual GL state, not only the
settings label:

- Query/log GL_TEXTURE_MAG_FILTER and GL_TEXTURE_MIN_FILTER for albedoTex,
  heightTex, and matTex after upload.
- Verify the active settings tier is not silently reset by a later upload or
  renderer initialization path.
- Verify no shader or post-process pass is blurring the block atlas after the
  atlas sampler is correct.
- Verify texture coordinates are not bleeding across atlas layers or across
  mip levels. If mipmaps are used for a 16x16 array atlas, use safe borders or
  an atlas strategy that cannot bleed neighboring tiles.
- Verify the render-resolution/upscaling/TAA path is not being mistaken for
  texture filtering. Capture the texture at native resolution and after post.
- Add a diagnostic line that reports the actual filters and texture tier.

Do not solve this by globally disabling all mipmaps, TAA, POM, or post effects.
Fix the incorrect state/asset/UV path and keep distant surfaces stable.

Acceptance criteria:

- CRISP mode visibly preserves hard 16x16 texel edges up close.
- The result remains stable after restarting the game, changing settings,
  reloading the world, and reopening the Settings screen.
- The runtime log proves the actual GL sampler state.
- Add or update a headless/unit check for the selected tier and a runtime
  diagnostic if a GL test is required.

============================================================
B. SETTINGS UI: REMOVE OVERFLOW WITHOUT BREAKING ACTIONS
============================================================

Inspect:

- src/main/resources/rmlui_prod/settings.rml
- src/main/resources/rmlui_prod/strata.rcss
- src/main/java/bf/ui/rml/RmlUi.java
- the settings screen action handlers and SettingsRegistry

The Settings screen must remain functional, not merely look less crowded.

Required layout rules:

- Use a bounded viewport based on available screen size, not a fixed shell that
  exceeds small windows.
- Keep the header and footer visible.
- Make only the center content region scroll vertically.
- Prevent horizontal overflow with min-width: 0, flex-shrink, max-width, and
  explicit overflow-x: hidden where RmlUi requires it.
- Long labels/help text must wrap or ellipsize instead of forcing row width.
- Option button groups must wrap or scroll horizontally inside their own row;
  they must never push the whole screen wider.
- Settings rows must remain clickable after scrolling.
- Apply, Revert, Reset, Close, sliders, toggles, option buttons, tab buttons,
  and GPU restart actions must all still dispatch their existing actions.
- Do not use a global CSS rule that changes every div to a layout mode that
  breaks screens elsewhere. Scope layout fixes to the affected screen/classes.
- Account for RmlUi differences from browser CSS, especially scrollbar width,
  positioned elements, flex children, and clipping.

Test at minimum:

- 1280x1080
- 1280x720
- 1920x1080
- 800x600
- the smallest supported UI scale and one enlarged UI scale

Add a debug layout report or screenshot checklist showing the content bounds,
scroll viewport bounds, and footer bounds at each size.

============================================================
C. INVENTORY: STOP WHITE/WRONG ITEM ICONS
============================================================

Inspect:

- src/main/resources/rmlui_prod/inventory.rml
- src/main/resources/rmlui_prod/strata.rcss
- RmlUi model publishing in src/main/java/bf/ui/rml/RmlUi.java
- inventory item-to-icon mapping and asset/texture URL generation
- Atlas material/block lookup and missing-texture fallback behavior

For every inventory row, trace this exact chain:

authoritative item id/key
  -> model field r.s3
  -> img src attribute
  -> RmlUi resource load
  -> actual texture/material or intentional empty-slot icon

Do not guess that a white square is a shader problem. Log the item id, key,
src URL, resolved asset, and fallback reason for the white icon.

Required behavior:

- Empty slots show the intentional empty-slot presentation.
- Valid items show their own icon/material.
- Missing assets show a visible diagnostic fallback, not a misleading white
  item texture.
- Never reuse a stale src from the previous selected item.
- Ensure repeated data-for rows have stable keys/indices if RmlUi requires them.
- Ensure inventory icon images are not being tinted white by a CSS color,
  opacity, blend, filter, or an inherited material rule.
- Ensure `img` dimensions preserve the icon aspect ratio and do not stretch a
  1x1/white fallback over the slot.

Add a diagnostic mode that prints one line per broken icon and a headless test
for empty slot, ordinary block, tool, armor, and a missing asset.

============================================================
D. WATER: REPLACE THE GLOBAL UGLY WAVE WITH A MASKED WATER MODEL
============================================================

Inspect:

- src/main/resources/shaders/water.vert
- src/main/resources/shaders/water.frag
- water mesh generation and fluid metadata
- bf.water.WaterRuntime and WaterRegionRegistry
- Renderer water uniform uploads around the water pass
- the CPU wave/buoyancy implementation, if present

The current design has global wave uniforms such as uWaveAmp and region curl
parameters. Do not simply increase/decrease the global amplitude. The central
bug is that all water surfaces are treated as one ocean, including isolated
water blocks, puddles, tiny pools, narrow channels, and shallow water.

Implement a physically motivated but game-appropriate water classification:

1. Build or cache connected water-surface components/regions.
2. For each region calculate at least:
   - surface area in blocks/metres;
   - maximum usable fetch in the wind direction;
   - local water depth;
   - flow speed/direction;
   - shoreline distance and bottom/terrain slope;
   - whether the surface is open, enclosed, narrow, or a waterfall/fall face.
3. Derive a per-vertex/per-cell wave mask and amplitude from those values.
4. Never apply ocean-scale displacement to a one-block puddle or isolated
   water cell.

Use these as tunable starting rules, not as universal constants:

- Isolated cells and tiny puddles: flat surface; optional tiny normal ripple,
  zero geometric displacement.
- Small enclosed pools: nearly flat, low-frequency ripple only.
- Narrow rivers/channels: directional flow ripples, low amplitude, no large
  cross-channel ocean swell.
- Lakes/large reservoirs: swell only when connected area and fetch exceed an
  explicit threshold; amplitude remains limited by depth and shoreline.
- Open ocean/very large trench water: full multi-wave Gerstner displacement,
  with amplitude based on wind/fetch/region settings.
- Waterfalls and vertical fluid faces: do not use the horizontal ocean wave
  function; use flow/foam animation appropriate to the face.

Use a stable sum of a few Gerstner waves or another documented real-time model.
Keep CPU buoyancy and GPU visual displacement on the same wave field or clearly
document why they intentionally differ. Do not create visible cracks between
water chunks: evaluate waves in world coordinates and use identical shared
parameters on both sides of a chunk boundary.

Foam and breaking behavior must be conditional, not a permanent white stripe.
Use wave steepness and depth limits. A practical initial breaking test is:

- break/foam only where H / depth approaches the configured breaking ratio
  (around 0.78 as a starting coastal criterion);
- also require sufficient wave steepness and proximity to a shore/obstacle;
- suppress foam in deep calm water and in tiny pools;
- scale foam by flow speed and terrain slope for rapids/waterfalls.

Do not use the same “waves on” boolean for every liquid vertex. The settings
toggle may enable the system, but the per-water-body mask decides whether the
surface actually displaces.

Required visual targets:

- A one-block water cell is not visibly heaving.
- A small pond is mostly calm.
- A river has directional movement without ocean-sized waves.
- A large lake has restrained long swells.
- An open ocean/trench can have large swells when wind/fetch/depth justify it.
- Foam appears only at breaking/flow/shore conditions.
- No water surface has tiled, repetitive, high-frequency chop.
- Water remains temporally stable and does not shimmer because of inconsistent
  phase, normals, TAA history, or chunk-local coordinates.

============================================================
E. REQUIRED WORKFLOW AND HANDOFF
============================================================

Before editing:

- Read the current source and git diff.
- Identify exactly which pasted GLM changes regressed the prior behavior.
- Write a short root-cause table with file, symptom, cause, and proof.

While editing:

- Make small, focused changes.
- Preserve working commands, gamemode, flight, physics grounding, atlas crash
  guards, and DesignBridge structure-export support.
- Do not delete diagnostics or replace real data with hardcoded mock values.
- Do not claim NVIDIA RTX is active unless the GL vendor/renderer proves it.

Before finishing:

- Compile the project.
- Run headless tests.
- Run shader compilation/validation if available.
- Test the four window sizes and two UI scales.
- Test texture state after cold boot and after settings changes.
- Test inventory empty, valid, and missing-icon cases.
- Test tiny puddle, river, lake, ocean, shoreline, and waterfall water.
- Report every command, pass, failure, and known limitation.
```

---

## Prompt 2 — Research Prompt for the Water and Rendering Design

```text
Research the rendering and water requirements for a voxel/sparse-block game
with block-sized water cells, screen-space water shading, and a real-time GPU
renderer. Produce a technical brief that another coding AI can directly use.

The brief must answer:

1. Texture filtering and blur
   - Explain magnification vs minification filtering.
   - Explain GL_NEAREST, GL_LINEAR, nearest-mipmap-linear, and trilinear
     filtering for 16x16 pixel-art/block textures.
   - Explain atlas mip bleeding and safe solutions for texture arrays/atlases.
   - Explain how TAA, upscaling, post-processing, and render resolution can
     make a sharp texture look blurry even when the atlas sampler is correct.
   - Give a diagnostic checklist that proves the actual runtime GL state.

2. Water wave model selection
   - Compare Gerstner waves, summed sines, FFT/Tessendorf ocean spectra, and
     shallow-water height-field simulation.
   - Recommend a practical model for a voxel game with small ponds, rivers,
     lakes, oceans, and waterfalls.
   - Explain how to keep GPU rendering, CPU buoyancy, and chunk boundaries in
     phase.

3. Physical/geographic controls
   - Explain the roles of wind speed, wind duration, fetch, water depth, bottom
     slope, flow velocity, shoreline distance, wave height, wavelength, period,
     and steepness.
   - Explain when deep-water waves transform in shallow water.
   - Explain reasonable breaking/foam criteria and clearly label which values
     are empirical starting points versus universal laws.
   - Explain why a small enclosed pool should not look like an open ocean.

4. Game implementation thresholds
   Propose explicit, tunable starting thresholds for:
   - minimum connected surface area for geometric waves;
   - minimum fetch for lake/ocean swell;
   - maximum amplitude for puddles and shallow water;
   - river/channel directional ripple behavior;
   - shoreline and waterfall foam masks;
   - depth/steepness conditions for breaking waves.

5. UI and icon diagnostics
   - Explain robust flex/scroll containment for RmlUi-like interfaces.
   - Explain why a scrolling child or scrollbar can collapse/overflow a layout.
   - Give a deterministic debugging method for an image element showing white:
     trace model value -> src -> resource load -> texture -> tint/blend.

Use authoritative or primary sources where possible. At minimum consult:

- NOAA/NOS material on wind speed, wind duration, fetch, depth, shoaling, and
  breaking waves.
- NVIDIA GPU Gems material on real-time physical water models and Gerstner
  waves.
- Khronos/OpenGL documentation on texture filters and mipmaps.
- RmlUi documentation on clipping and overflow.

Return:

- a concise executive summary;
- a source-linked technical explanation;
- equations and units where useful;
- a recommended design for this specific game;
- a table of parameters and proposed defaults;
- a test matrix for puddle/river/lake/ocean/shoreline/waterfall;
- warnings about common visually ugly implementations.

Do not recommend making every water vertex wave. The final design must include
a water-body eligibility mask and must distinguish flat, rippling, flowing,
swell, and breaking water.
```

---

## Research Findings Already Confirmed

These points should be attached to the implementation prompt even before the
second AI returns its report:

- NOAA identifies wind strength, wind duration, and fetch as the main controls
  on wind-generated wave size. Short fetch or short wind duration cannot create
  large waves even if the other factor is strong. See [NOAA Waves — Currents
  Tutorial](https://oceanservice.noaa.gov/education/tutorial_currents/03coastal1.html).

- NOAA explains that as waves approach shallow water, bottom friction slows the
  lower part of the wave, increasing height and steepness until the wave becomes
  unstable and breaks. See [NOAA Ocean Exploration — What causes ocean
  waves?](https://oceanexplorer.noaa.gov/ocean-fact/waves/).

- NOAA coastal-process guidance gives a practical depth-limited starting point:
  a wave breaks when wave height is roughly 80% of water depth. This is an
  engineering approximation for a game threshold, not a law that should be
  applied to every water cell. See [NOAA Coastal Processes PDF](https://repository.library.noaa.gov/view/noaa/46278/noaa_46278_DS1.pdf#page=4).

- NOAA describes wave transformation when depth approaches about half the
  wavelength, including slowing, shortening, height increase, and eventual
  breaking. See [NOAA Coastal Processes PDF, wave transformation section](https://repository.library.noaa.gov/view/noaa/40320/noaa_40320_DS1.pdf#page=13).

- NVIDIA GPU Gems describes Gerstner waves as a physically motivated model and
  emphasizes controlling wave steepness. It is a good fit for a small number of
  coherent real-time swell components, but it does not by itself decide which
  water bodies should receive ocean waves. See [GPU Gems — Effective Water
  Simulation from Physical Models](https://developer.nvidia.com/gpugems/gpugems/part-i-natural-effects/chapter-1-effective-water-simulation-physical-models).

- Khronos documents that GL_NEAREST selects the nearest texel while GL_LINEAR
  blends adjacent samples, and that minification/mipmap choices are separate
  from magnification. See [Khronos OpenGL Sampler Object](https://wikis.khronos.org/opengl/Sampler_Object).

- RmlUi clipping documentation notes that positioned/transformed elements can
  escape normal clipping and that explicit clipping/hidden overflow may be
  needed. See [RmlUi Visual Effects and Clipping](https://mikke89.github.io/RmlUiDoc/pages/rcss/visual_effects.html).

## Codebase-Specific Facts the Implementation AI Must Check

- `Atlas.java` currently contains a CRISP texture tier using nearest
  magnification and mipmap sampling, plus live quality reapplication. A pasted
  change may have reset the tier, bypassed live reapplication, or changed a
  later texture upload.
- `water.vert` currently has global wave controls (`uWaveAmp`) and region curl
  controls. The implementation must add water-body eligibility/masking rather
  than only retuning global amplitude.
- `Renderer.java` uploads the water uniforms during the water pass. Verify all
  uniforms are set every frame and that stale values cannot leak between water
  regions.
- `settings.rml` uses a fixed 960dp x 640dp shell and generated settings rows;
  the implementation must make this bounded and responsive without losing
  actions.
- `inventory.rml` uses generated `inv_hotbar`, `inv_pack`, and catalog rows;
  the implementation must trace `r.s3` all the way to the loaded image and
  diagnose white icons instead of hiding the problem with a CSS tint.
