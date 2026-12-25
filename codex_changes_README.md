# Codex Changes — Rendering, Export Geometry, and Physics Fixes

This archive contains the source files changed during the debugging pass. It
does not include unrelated existing worktree changes, generated class files,
saves, logs, native libraries, or assets.

## 1. Startup crash: GPU verification used `Main.state` too early

`Main.java` now creates the game state before GPU preference verification writes
the diagnostic note into it. Previously the game successfully opened the GL
context, then crashed with:

```text
NullPointerException: Cannot assign field "gpuVerifyNote" because "bf.Main.state" is null
```

The GPU message is still diagnostic only: it reports when Intel/Mesa is active
instead of the requested NVIDIA adapter. It does not pretend that NVIDIA RTX
is being used when the driver reports Intel.

## 2. Texture/frame crash: invalid atlas layer `-1`

`Atlas.java` now returns a neutral fallback color for null or out-of-range
texture layers. This prevents lighting/color baking from indexing the atlas
with `-1` and repeatedly crashing every frame.

`Blocks.java` also clamps invalid tile-layer values at the shared `tiles()`
boundary. That protects the renderer, hand rendering, ghost rendering, and
other callers from malformed or missing block texture layers.

## 3. DesignBridge structure-export parity

The DesignBridge `strata.structure.v1` exporter stores a natural-column
fractional top in packed bits 55–58. The game previously ignored those bits.

`StructureLoader.java` now:

- Reads the packed `H` value as 1–15 sixteenths of a block.
- Stores it per structure cell.
- Accepts exported form IDs 12–14.
- Marks structure-origin shapes with an internal export flag.

`ShapeMesher.java` now uses a separate DesignBridge rendering path for marked
structure shapes. This avoids breaking the older gameplay shapes that reused
rows 12–14 for legacy geometry.

Natural-column heights now render at the authored values, including:

- `H=8` → `0.5` block.
- `H=2` → `0.125` block (1/8 block).

The DesignBridge ground-extend form is represented with its authored stepped
box stack. The diagonal-brace form uses a conservative collision/render
envelope because the current native mesher is box-based and does not yet emit
arbitrary clipped half-spaces.

## 4. Constant camera shake on shape seams

`Physics.java` fixes the grounding oscillation that occurred when walking over
combinations of slabs, plates, stairs, and other shaped blocks.

Previously the player was considered grounded only when an AABB moved 0.02 m
down and overlapped a collision shape. At some shape seams, floating-point
placement put the feet just outside that tiny probe for one tick. The sequence
was:

1. `onGround` became false.
2. Gravity moved the player slightly.
3. `onGround` became true again.
4. The main loop interpreted that transition as a landing.
5. The landing camera spring was triggered repeatedly.

The fix adds a controlled 0.08 m downward grounding tolerance. When a nearby
surface is found, the same collision refinement routine places the player at
the exact non-penetrating contact point. It only applies while moving downward
or standing still, so it does not create upward teleportation or replace step
assist.

## Validation

- Modified Java classes compiled successfully with JBR 21.
- `git diff --check` passed for the modified source files.
- Shape height probe confirmed 0.5 and 0.125 block tops.
- Headless checks reached passes for player settling, jump, step assist,
  movement, shape collision, shape meshing, and structure stamping.
- The full headless suite was manually stopped because it is very long and
  continued generating large world-test output; no failure was reported before
  stopping.

## Known remaining audit items

- `strata.blockshape.v1` is not yet imported directly by the Java runtime.
- DesignBridge `yoff` placement offsets are not yet stored as a separate world
  property.
- Exact clipped half-space rendering for diagonal-brace exports still needs a
  non-box mesh path.
