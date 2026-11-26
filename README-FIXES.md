# STRATA — Engine Dev (Phase 1) — Delivery Notes

**Date: 2026-11-25. This build implements the locked STRATA Phase 1 plan
(1A graphics/RT pipeline + 1B engine hygiene/gameplay), the STRATA rebrand,
your WASD control-inversion fix, and the local-database save system.**

Everything below is in the code, verified by `bf.debug.HeadlessTest`
(58 checks, all passing) and a full boot of the real GL 4.5 pipeline
(all 15 shader programs compile, zero GL debug errors).

---

## 1. Your two extra requests

### 1.1 The WASD combo / "A and D feel inverted" bug — FIXED

What was actually wrong: the strafe basis used by movement was a **mirrored**
version of the camera basis. Forward is `(sin yaw, -cos yaw)` — that part
matched the view matrix — but left/right were `(±cos yaw, ∓sin yaw)`, which is
forward's *mirror*, not forward *rotated 90°*. Consequence: at yaw 0° and 180°
everything looked fine, but as you turned, strafe skewed off by up to 45°+, and
combos like W+A dragged each other toward zero (at yaw 45° they cancelled
completely). That is exactly the "controls break and A/D flip when I press
combos" you described.

The fix (in `Player.tick`): strafe is now forward rotated 90°, computed with
the same convention the renderer's view matrix uses:
`right = (-fz, fx) = (cos yaw, sin yaw)`, `left = -right`.

Proof it's fixed: `HeadlessTest` now holds a player at yaw ≈ 47° and asserts
- `W+A` moves along `normalize(forward + right)` (cos = 1.000),
- `A` moves exactly camera-left (dot = −1.000),
- `D` moves exactly camera-right (dot = +1.000).

(If you ever saw it *after* this build — you were running the previous zip;
this behavior is now regression-tested so it cannot silently return.)

### 1.2 Save system — local SQLite database, DONE

New `bf.world.save.SaveManager` + a real local database at
**`saves/strata.db`** (SQLite, WAL mode, created automatically).

What is saved:
- **Player**: position, yaw/pitch, health, air, XP/level, game mode, flight state.
- **World clock** (time of day) and the **seed**.
- **Edited chunks only** — every chunk you mined, built on, or that physics
  changed (falling sand, flowing water, tree crumble) is stored as a
  zlib-compressed block/flow/biome image keyed by `(seed, x, z)`. Untouched
  chunks are never written: they regenerate from the seed, so a save stays a
  few KB even in a huge world.

When it saves: autosave every 60 s (only changed chunks), on window close, and
on demand. On startup the game restores the saved seed, clock, player and all
edited chunks automatically — it prints `[save] N edited chunk(s) queued for
restore` when it does.

Commands:
- `/save` — save now
- `/load` — drop the current session and restore everything from the database
- `/autosave <seconds|off>` — tune or disable autosave

Switching seeds (`/seed n`, menu seed field) is safe: chunks are grouped by
seed, so several worlds can coexist in one database without clobbering.

---

## 2. Phase 1A — graphics / RT pipeline (architect-locked order)

The render pass order is now exactly the locked one, in `Renderer.render`:

1. **Opaque Depth + World-Normal pre-pass** (render res, `prepass` +
   `boxprepass` shaders) — terrain + mobs write this frame's depth and world
   normals into a shared g-buffer.
2. **`rt.comp`** (half res) — voxel DDA ray tracer reading the *current-frame*
   depth/normals. The 1-frame stale-depth smear is gone. History is reprojected
   with `prevViewProj * worldPos`, validated against the previous frame's
   depth (clean disocclusion rejection) and clamped with a 3×3 neighborhood
   variance bound.
3. **`rt_denoise.comp`** (half res) — 2-iteration edge-stopping À-Trous filter
   (depth + normal weighted) so GI=LOW (1 ray/pixel) looks smooth without
   smearing across block edges.
4. **Scene shading** (render res) — sky → terrain with `GL_EQUAL` depth reuse →
   cutout → translucent → **staged break-crack overlay** → **RT-lit mobs**
   (`box.frag` samples `uRT`: mobs now sit in the ray-traced shadows and bounce
   light) → particles → selection outline → copy FBO → water.
5. **Bloom → FSR1 EASU upscale → ACES post → RCAS sharpening.**
   Configurable internal render scale (50 / 67 / 77 / 100 %) in the settings
   menu and `/scale <50|67|77|100>`; UI is drawn at native window resolution
   afterwards, so the HUD stays razor-sharp.
6. **Native-resolution UI pass** — HUD/inventory/menu/console on the default
   framebuffer.

Also in 1A:
- **`GameplayStateUBO`** (`std140`, binding 0) shared across chunk/box/water/
  rt.comp/post via `ShaderUniformManager` — `u_time`, `u_sunDir`,
  `u_worldGravity` live; combat/gloom fields zero-initialized for Phase 2.
- **Atlas mipmaps + anisotropic filtering** (`GL_NEAREST_MIPMAP_LINEAR` +
  aniso 8× when supported) — distant shimmer is gone, texels stay crisp up
  close.
- **`VertexFormat`** — all vertex layouts (13-float chunk, 7-float liquid,
  10-float mob, 7-float line) declared once; mesher/renderer/mobs read the
  same constants.
- **`Shader.java`** logs a one-time warning for any uniform that resolves to
  −1 (this caught one dead uniform during verification).
- **Per-stage UBO declarations** — GLSL uniform blocks are per-stage; every
  shader stage that reads `u_sunDir`/`u_time` now declares the block itself
  (chunk.frag + water.frag were silently relying on their vertex shaders,
  which is a link error on strict drivers — caught by the Mesa boot test).

## 3. Phase 1B — engine hygiene & gameplay

- **Main.java decoupled** (819 → ~430 lines): `bf.game.GameState` (session
  state), `bf.game.InputController` (all GLFW callbacks, movement polling,
  block interaction), `bf.ui.CommandDispatcher` (console). Keybinds and
  commands are unchanged.
- **Game modes**: `M` toggles, `/gamemode survival|creative`, and a
  **GAME MODE row in the settings menu**. Survival: hearts + regen, timed
  mining, no flight. Creative: no hearts, invulnerable, flight, instant break.
  The HUD shows hearts only in survival (yellow CREATIVE tag otherwise).
- **Dynamic crack overlay**: 10 prebuilt inflated crack cubes (one per stage)
  drawn over the mined block with `uOffset` — zero chunk remeshing, works in
  block and smooth mode.
- **Edge-aware generated water**: `World.wakeGeneratedWater` enqueues ONLY
  generated liquid cells that border open air or a lower-level liquid cell
  (hash-staggered), called at chunk decoration and save-restore. Ocean
  interiors stay dormant; rivers/waterfalls flow without choking the tick
  budget.
- **Repo hygiene**: window title now **"STRATA - Engine Dev (Phase 1)"**,
  `hs_err_pid2570.log` deleted, `.gitignore` added (build/, saves/, crash
  dumps, screenshots), and `Blocks.java` no longer references the deleted
  `scripts/patch_blocks.py` — `blocks.json` + `BlockRegistry` are the single
  source of truth, enforced by a new HeadlessTest reflection check
  ("Blocks.java constants align with blocks.json (all)").

## 4. New console commands this round

| Command | Effect |
|---|---|
| `/scale <50|67|77|100>` | internal render scale (FSR1 EASU + RCAS to native) |
| `/denoise on|off` | À-Trous RT denoiser toggle |
| `/sharp on|off` | RCAS sharpening toggle |
| `/save` | write player + edited chunks to `saves/strata.db` |
| `/load` | restore world + player from the database |
| `/autosave <sec|off>` | autosave interval |

## 5. Verification

- `bf.debug.HeadlessTest`: **58 passed, 0 failed** (worldgen, determinism,
  physics, jump apex, step assist, **strafe basis at 47° yaw**, modes, tools,
  registry alignment, **save roundtrip**, fluids, **water wake**, lighting,
  meshing, journal, raycast).
- Full boot on OpenGL 4.5 Core (Mesa/llvmpipe via Xvfb): **all 15 shader
  programs compile and link, zero GL debug output**, world streams in, save
  restore works across restarts, screenshot path clean.
- Shader sources statically checked: every stage `#version 450 core`, balanced
  blocks, exactly one identical `GameplayStateUBO` declaration shared by
  chunk/box/water/prepass/rt/post.
