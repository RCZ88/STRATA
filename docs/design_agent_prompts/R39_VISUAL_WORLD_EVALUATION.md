# STRATA R39 — Visual, World-Population, Animation, and Stability Evaluation

## Purpose

This is the evaluation brief for the next repair round. It is based on the R38 report at:

`/home/clementzhao/Downloads/R38_BASELINE_AND_PHASE_REPORT.md`

R38 contains useful source-level hypotheses and headless checks, but it explicitly states that live GPU screenshots and live rendering proof were blocked. The current screenshot is therefore a failed live acceptance result, not a contradiction of the report.

## Current visual failures

### 1. Square void patches and incorrect world rendering

The screenshot shows large axis-aligned rectangular gray/white/black regions where terrain should be visible. They have hard square or chunk-like boundaries and expose an apparently empty or incorrect surface below the world.

Treat these as unresolved until the agent proves which layer is responsible:

1. stale or incorrectly addressed GI/voxel texture slots;
2. a missing or stale chunk mesh;
3. a mesh with invalid/empty vertex data;
4. a depth, clip-plane, framebuffer, or post-processing failure;
5. a region-anchor/origin mismatch;
6. fog or transparency incorrectly hiding the terrain.

R38 identified two possible hole families: stale GI data near the player and an unmeshed streaming rim. R38 did not prove that either was fixed on the real GPU. The next agent must capture the scene with GI enabled and disabled, and with the R38 full-upload switch enabled, before claiming a cause.

### 2. World shaking

The world still appears to shake. R38 identified a player animation camera-event auto-rearm bug and also documented two remaining contributors: moving FOV/look-ahead inputs and TAA/RCAS shimmer.

The next round must separate these categories instead of calling all movement “camera shake”:

- idle camera movement with no input;
- movement-only camera motion;
- attack/damage/landing camera trauma;
- chunk streaming or region-anchor movement;
- TAA/RCAS edge shimmer;
- model-only movement while the world is stable.

### 3. Character model, rig, and texture failure

The character does not visually match the selected design. The model shape, proportions, skin/texture quality, held item, rig, and animation must be verified against the actual DesignBridge asset rather than inferred from a registry name.

R38 claimed fixes for keyed rig caching, authored frame size, entity anchoring, paper-doll selection, and atlas sampler state. Those claims require live proof for every selected rig. A successful headless rig matrix is not sufficient to prove that the rendered model is correct.

Required checks:

- selected character key;
- selected source model and DesignBridge asset ID;
- resolved body model;
- resolved skeleton/bone names;
- texture/material/atlas layer;
- frame voxel extent and scale;
- entity anchor and world position;
- armor anchor policy;
- held-item socket and third-person draw result;
- screenshots of the same rig in first person, third person, and character UI.

### 4. Missing attack animation

Clicking attack currently produces no visible attack animation. Trace the complete path:

`mouse/button input → attack action/state → selected player clip → animation runtime → pose/bone update → renderer draw`

Do not assume this is a missing model. Prove whether the input is not received, the action is not entered, the clip key is absent, the clip is rejected by the rig, the animation time is not advancing, or the pose is rendered but visually unchanged.

### 5. Under-populated world

The world contains many trees but very few mobs, authored structures, buildings, or signature landmarks. This must be separated into:

- generation/placement not producing structures or mobs;
- structures/mobs generated but filtered by spawn rules;
- entities present but not streamed into the active region;
- entities present but culled or not rendered;
- DesignBridge assets missing or failing to load;
- camera/fog hiding distant content;
- population intentionally configured too low.

Use DesignBridge to enumerate the authored structures, mobs, models, and expected IDs. Then compare that inventory to runtime generation, loaded entity counts, visible draw counts, and screenshots at fixed seeds/coordinates.

## Acceptance standard

No visual issue is considered fixed from a compile result or headless test alone. Each claimed fix needs:

- the exact root cause;
- the files and symbols changed;
- a reproducible test;
- before/after runtime evidence;
- logs proving the relevant runtime path;
- a statement of what remains unverified.

