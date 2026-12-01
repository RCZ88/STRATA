# NONFLAT_TERRAIN_PLAN — Watertight Variable-Height Terrain & The Lag Audit

**Stage T-Plan** · STRATA v5.2 · 2026-11-29 · PLANNING ONLY (no code was modified in
this turn; every finding below is read-only evidence)

**Method.** This document is grounded in two evidence passes over the exact tree that
passed 608/608 HeadlessTest + GLBootTest this week:

1. **Code audit** — full reads of `Chunk`, `Mesher`, `SurfaceNets`, `ShapeMesher`,
   `World`, `Physics`, `Raycast`, `Player`, `ChunkManager`, `SaveManager`,
   `Settings`, `WorldGen`, `FluidSystem`, `Main`, plus line-precise deep dives into
   `Renderer` (2,830 lines) + terrain shaders, mobs/entities/particles, structures
   (stamper/camps/landmarks/reservoirs), and the test harnesses. Every claim cites
   `file:line` in `src/main/java/...`.
2. **Empirical profile** — a 160-second live `bf.Main` session under Xvfb/llvmpipe
   recorded with JFR (`settings=profile`, 2 mid-run dumps + exit dump). Findings in
   **Section 5** are measured, not guessed.

**The verdict in one paragraph.** The current "smooth" terrain is not a heightfield —
it is a *cosmetic blob* over the same integer block grid, and four different systems
define four different surfaces for it (mesh, player collision, crosshair raycast, mob
collision). That disagreement — not the meshing itself — is the holes/cracks/jank.
The clean fix in THIS engine is to stop faking smoothness and make the terrain itself
sub-block accurate: **fractional-height natural blocks (Option C data → Option A
render/collision), evolved out of the Phase-9 shape sidecar that already exists**.
That path is watertight by construction, reuses the already-proven `ShapeMesher`
collision/raycast machinery, keeps all 608 tests green, and deletes the broken
triangle mode instead of fighting it. Separately, the 4-FPS lag is *not* GPU-bound:
five measured CPU/driver causes are documented in Section 5 with fixes.

---

## SECTION 0 — Executive Summary & Primary Recommendation

| # | Finding | Evidence |
| --- | --- | --- |
| 1 | Smooth mode is a binary-grid SurfaceNets with **all edge crossings forced to t=0.5** and vertices averaged per cell — half-block-quantized, not a heightfield | `SurfaceNets.java:161-164` (`double t = 0.5`), `:148-172` |
| 2 | Smooth vertices carry **uv = (0,0) always**; texture comes from shader triplanar; POM/backface-flip are disabled in smooth mode | `SurfaceNets.java:201-205`, `chunk.frag:242-246`, `:235`, `:308` |
| 3 | Normals come from a *different* field (`World.DensityField.grad`, e=0.45) than the vertex positions | `SurfaceNets.java:174`, `World.java:848-856` |
| 4 | Player collision in smooth mode = **12-point density sampling**, step-assist uses the **block grid**, raycast = sphere-march on density, mobs = **always block-grid** — four inconsistent surfaces | `Physics.java:66-77`, `:159-170`, `World.java:778-823`, `Mob.java:269` |
| 5 | The GL_EQUAL prepass contract is broken by the shockwave displacement and by smooth-cutout/POM discard mismatches → flicker/holes during slams and near cutouts | `Renderer.java:1389`, `chunk.vert:43-55` vs `prepass.vert:33-39`, `Renderer.java:1177-1189`, `chunk.frag:256-267` vs `prepass.frag:17-18` |
| 6 | A sub-block geometry system **already exists and is proven**: Phase-9 shape sidecar (`short[] shapeData`), 12 forms incl. 45° slopes with real collision + raycast + hand rendering | `Chunk.java:34-40,82-100`, `ShapeMesher.java:54-90,264-270`, `Raycast.java:62-70,85-117` |
| 7 | **Primary recommendation: Option C + A.** One unified terrain mode — natural terrain cells carry a fractional height (1/16 granularity) in the existing shape sidecar; interval-based watertight meshing; exact `[y, y+h]` AABB collision through the existing `ShapeMesher.worldBoxes` path; damped camera + downhill snap + smooth step. Delete SurfaceNets smooth mode. | §2.4, §3 |

**Performance verdict (Section 5, measured with JFR):** 4 FPS + "not responding" is
five stacked CPU/driver problems, all fixable without touching gameplay:

1. Default preset "high" silently enables voxel GI on hardware GL; every dirty chunk
   triggers **three full 128×256×128 3D-texture re-uploads (~28 MB each, up to 6
   chunks/frame ≈ 170 MB/frame of `glTexSubImage3D`)**. Fluids/relights mark chunks
   dirty *continuously*. (`Settings.java:89-93,108`, `Renderer.java:659-667,731-742`,
   `FluidSystem.java:228-236`)
2. `StructuralSystem.revalidate` scans a **33×41×33 = 44,613-cell box per seed** with
   boxed-Long map lookups; 7.9% of *all* JVM samples. (`StructuralSystem.java:66,111-119,190-205`)
3. **Boxed-Long chunk keys**: `Long.valueOf` = **43.5% of all allocation pressure**,
   `ConcurrentHashMap.get` = 31.8% of samples. Every block/light/shape read boxes a key.
   (`World.java:87-121`, JFR tables §5.2)
4. **Autosave writes 144–184 chunks every 60 s on the render thread** because worldgen's
   water-fill marks pristine chunks `modified` after the reset point — each save =
   131 KB copy + deflate + SQLite per chunk → multi-second main-thread stall =
   "Not Responding". (`WorldGen.java:226` vs `:266-281`, `Main.java:750-755`,
   `SaveManager.java:355-386,521-557`)
5. Per-frame allocation churn (frustum direct buffers, `Integer[]` light sort, 180 KB
   ghost buffer, particles, `String.format`) + **698 GC pauses / 3.7 s** in the 160 s
   window (median 4.3 ms, P90 9.8 ms). (§5.2-5.3)

---

## SECTION 1 — Full Audit of the Current Terrain & Movement Stack

### 1.1 Chunk & voxel data layout

**Storage** — `src/main/java/bf/world/Chunk.java`. Column chunks `16 × 256 × 16`
(`SX/SY/SZ`, `Chunk.java:5`), flat `byte[]` arrays, index `idx(lx,ly,lz) =
(ly<<8)|(lz<<4)|lx` (`:58`):

| Array | Size | Purpose | Line |
| --- | --- | --- | --- |
| `blocks` | 65,536 B | block id per cell | `:15` |
| `flow` | 65,536 B | liquid level 0..7 flowing, 8 source | `:16-17` |
| `skyLight` / `blockLight` | 2 × 65,536 B | BFS light channels | `:18-19` |
| `stress` / `stressLoad` | 65,536 B + `int[]` | structural cache | `:21-24` |
| `power` | 65,536 B | electrical load 0..15 | `:28` |
| `playerPlaced` | `BitSet(65536)` | provenance | `:31` |
| `ghosts` | `ArrayList<int[]>` | reconstruction ghosts | `:33` |
| `shapeData` | `short[]` **lazy** | Phase-9 non-cube shape word (bits 0..5 form, 6..11 orientation) | `:34-40` |
| `height` | `int[256]` | top non-air y+1 (sky-light heightmap) | `:41,132-140` |
| `biome`, `noFeature` | `byte[256]`, `boolean[256]` | biome + structure stamp masks | `:42-43` |

`setBlockRaw` sets `modified = true` on every post-generation write (`:65-72`); the
comment at `:69-70` states the contract *"WorldGen resets the flag at the end of
generateTerrain()/decorate(), so pristine chunks stay cheap"* — **Section 5.4 shows
this contract is currently broken by the water-plane fill.**

**Serialization** — `src/main/java/bf/world/save/SaveManager.java` (SQLite at
`saves/strata.db`, WAL, schema v6):

- Chunk image = `blocks + flow + biome` concatenated, zlib level 4
  (`PAYLOAD_BYTES = 65536*2 + 256`, `SaveManager.java:53-54`; deflate at `:362-366`).
- Player-placed bitset + ghost records + **sparse shape sidecar** persist as BLOB
  columns `placed/ghosts/shapes` (`:367-381`); shapes encode as `{index:u16, word:u16}`
  pairs (`:398-410`) and decode into a fresh `short[65536]` (`:413-423`). **The v5
  `shapes` column is the persistence carrier a fractional-height system needs — no
  schema change required** (§3.1).
- Untouched chunks are never stored ("terrain is generated from a pure seed
  function", `:40-46`) — but `saveAll` (`:521-557`) writes **every chunk whose
  `modified` flag is set** inside one transaction (`:537-548`), and autosave calls it
  on the render thread (`Main.java:750-755`).
- Restore path: `World.applySavedImage` (`World.java:273-287`) overwrites a generated
  chunk, recompute heightmaps, skips decorate; `ChunkManager.createChunk` consumes
  `savedChunks`/`savedExtras` (`ChunkManager.java:200-218`).

### 1.2 The two terrain modes and the exact root causes

Mode flag: `world.smooth` + `renderer.smoothMode`, set by `--smooth`
(`Main.java:129-135,249-250`), menu (`:357-362`), F10 (`InputController` — marks **every
chunk dirty**, a full-world remesh storm), `/terrain` command. Mesher dispatch:
`ChunkManager.submitMesh` → `smooth ? SurfaceNets.build : Mesher.buildBlock`
(`ChunkManager.java:131,142`).

#### 1.2.1 Block mode (`Mesher.buildBlock`)

Three 13-float buffers + liquid buffer (`Mesher.java:83-131`), per-face emission with
neighbor culling (`faceVisible :133-150`), per-vertex AO (`vertexAO :182-202`),
per-face `uv ∈ [0,1]` + atlas layer (`FACE_UV :66-72`; layer = tile index in a
GL_TEXTURE_2D_ARRAY of 16×16 DesignBridge tiles, `Atlas.java:26`). This mode is
**structurally sound** — seams are impossible because neighbors share the same cell
grid. Its remaining issues are cosmetic (1-block staircase from `groundHeight`
rounding, `WorldGen.java:161`).

#### 1.2.2 Smooth mode (`SurfaceNets.build`) — root causes, ranked

**(A) It is not a heightfield — it is a half-block blob over the block grid.**
`SurfaceNets.solid()` samples `Mesher.densitySolid` (binary per-cell solidity,
`SurfaceNets.java:40-55`, `Mesher.java:391-396`). Every edge crossing is forced to
`t = 0.5` (`SurfaceNets.java:161-164`) and a cell's vertex is the **average of its
edge crossings** (`:172`). The result is a midpoint-lattice blob: terrain can never
look flatter than half-block steps, and features like the Stage-B 6-block benches and
7-block spire terraces (`StrataLayout.java:320-321,328-330`) turn into rounded mounds
instead of readable terraces.

**(B) Four different "surfaces" disagree → the jank.** This is the single biggest
cause of "walking feels rough/snaggy/bumpy":

| Surface | Definition | Where |
| --- | --- | --- |
| What you SEE | SurfaceNets blob (midpoint-averaged vertices) | `SurfaceNets.java:131-208` |
| What you COLLIDE with | trilinear field of binary corner solidness sampled at **12 box corner points** | `Physics.collidesSmooth`, `Physics.java:66-77`; field at `World.java:833-845` |
| What you AIM at | sphere-march + 10-iteration bisection on the same trilinear field | `World.raycastSmooth`, `World.java:778-823` |
| What MOBS collide with | the raw block grid, **always** (`false` passed for smooth) | `Mob.java:269` |

The mesh surface and the density surface are different functions of the same data:
the mesh averages edge midpoints; the density field trilinear-interpolates corner
signs. On slopes they differ by up to ~half a block. Consequences: the player floats
or sinks against the visual surface,snags on invisible density bulges, the
block-highlight wireframe (a full unit cube around the crossing *cell*,
`Main.java:676-684`) does not touch the visible surface, and mobs visibly stand on
invisible stairs.

**(C) Step-assist mixes block-grid logic into smooth movement.** `Physics.tryStep`
computes lift height from `obstacleTop` — a **block-grid** scan
(`Physics.java:159-170`, `:85-102`) — even when `move()` was called with
`smooth=true`; the lift validity probes then run with `smooth=false` (`:166-167`).
Uphill step behavior in smooth mode is literally governed by a different terrain than
downhill gravity, and there is **no downhill ground-snap** anywhere in `Physics.move`
(`:110-145`) — walking down any slope is a series of 1-block micro-falls.

**(D) Camera Y has no damping beyond linear tick interpolation.** The 20 TPS fixed
step (`Main.java:497`) means every step-up is a discrete 0.5–1.0 m position jump;
rendering interpolates `py → y` over one 50 ms tick (`Main.java:670-672`) — an instant
lurch, then still. There is no eye-height smoothing term (contrast: head-bob exists,
`Player.java:462-465`).

**(E) Shading/UV/PBR issues in smooth mode.**

- Vertices emit `uv = (0,0)` (`SurfaceNets.java:201-205`); `chunk.frag` switches to
  **triplanar** world-position UVs when `uSmoothMode==1` (`chunk.frag:242-246`) — 6
  texture fetches per pixel vs 2, and one atlas layer per *vertex* chosen from a
  dominant-block probe (`SurfaceNets.java:177-190`), so material boundaries blur
  across faces.
- **POM is disabled in smooth mode** (single-tap parallax only exists in the block
  branch, `chunk.frag:256-266`) and the backface normal flip is skipped
  (`chunk.frag:235,308`).
- Normals come from `World.DensityField.grad` — central differences (e=0.45, 6
  density calls = 48 `isSolidAt` each) of the *trilinear* field, which is not the
  field the vertices were placed on (`SurfaceNets.java:174`, `World.java:848-856`).
- Vertex AO is a single density-magnitude heuristic (`SurfaceNets.java:175`), not the
  corner-occlusion AO block mode uses (`Mesher.vertexAO :182-202`).
- **Dead visor bands**: `chunk.vert:70` clamps `vAO = min(aAO, 1.0)` so the stress /
  power bands (8..23) written by `Mesher.encodeAO` (`Mesher.java:384-388`) can never
  reach the `vAO >= 8.0` decode in `chunk.frag:356-360` — the current-visor heatmap is
  silently broken for every meshed surface.

**(F) Hole/crack mechanisms that remain in smooth mode.**

- The mesh is topologically watertight on a *consistent* field: each boundary edge is
  emitted exactly once by the chunk owning its low corner (x and z loops run to 16 —
  the documented Phase-8 +Z seam fix, `SurfaceNets.java:60-89`), and all four cells
  around a sign-changing edge necessarily contain both endpoints (binary field ⇒
  every surrounding cell has a crossing). The residual crack vectors are therefore
  *consistency* bugs, not topology:
  1. **GL_EQUAL prepass contract breaks** (scene re-draw at `GL_EQUAL`,
     `Renderer.java:1389`): the Valkor/IronColossus shockwave displaces `p.y` in
     `chunk.vert:43-55` but `prepass.vert:33-39` has no such term → during every boss
     slam the scene pass fails the depth equality and terrain flickers/holes; TAA, GTAO
     and RT all consume the poisoned prepass depth (`Renderer.java:1656,1227-1233,1280`).
  2. Smooth-mode cutout cubes are excluded from the prepass draw
     (`Renderer.java:1177-1189`) and re-drawn at `GL_LEQUAL` (`:1423`) — leaves/glass
     can pop in front of terrain that the prepass recorded closer.
  3. Discard-set mismatch: `prepass.frag:17-18` discards on the *attribute* UV alpha
     (always (0,0) in smooth), scene discards on triplanar alpha — today benign only
     because the atlas audit locked opaque tiles alpha=1 (`Atlas.java:1114+`).
  4. Border-consistency: neighbor remesh marking window is `lx<=1 / lx>=14`
     (`World.java:171-173`); cell-vertex dependencies reach exactly 1 cell across the
     border, so the window is *just* sufficient — any future widening of the sample
     radius silently reintroduces seam cracks (e.g., if AO ever samples 2 cells out).
- **Missing faces next to machines/shapes**: renderType-3 machines and shaped cells
  are excluded from the density (`SurfaceNets.solid :40-55`), so their surroundings
  mesh correctly — but the exclusion means the blob never closes *against* boxmodel
  geometry that is narrower than its cell (a documented trade: boxmodel cells render
  narrow, physics stays full-cell, `Mesher.java:103-107`).

**(G) Water/liquid in smooth mode.** `liquidCells` is shared by both modes
(`SurfaceNets.java:36`, `Mesher.java:259-343`) with corner-height averaging
(`cornerH :361-378`). Against the blob terrain the water planes (integer Y,
`WorldGen.java:266-281`) show visible gaps at shorelines: the blob surface sits below
the block top that the water was filled to, so the water's side quads float above the
visual ground or the ground pokes through the water sheet.

### 1.3 Physics, locomotion & interaction

- **Fixed-step movement** (`Main.java:497-504,540-654`): 20 TPS accumulator; per tick:
  player → fluid (budget 1024 cells, `FluidSystem.java:107`) → gravity (budget 400,
  `World.java:642-650`) → structural (1 seed/tick, `StructuralSystem.java:111-119`) →
  electrical → territory → night-debt → drawdown → camps → `processRelights(2)`
  (2×512 cell budget, `World.java:424-432`) → audio → loot → particles-events →
  mobs (`MobManager.update`) → entities → `stageATick`.
- **Player move**: `Physics.move` (substeps ≤0.25/axis `:114`, axis-separated
  X→Z→Y `:119-137`, binary refine 6 iters on blocked axes `:148-157`, onGround probe
  `:142-144`), step-assist only on ground and never sneaking
  (`Player.java:432`), `STEP_HEIGHT = 1.05` (`Physics.java:25`), jump v=0.42/gravity
  0.08 (`:22-23`), coyote 6 + buffer 7 ticks (`Player.java:142`), sprint 0.285,
  walk 0.19 (`:143`). Fall damage from `fallVy²/2g` (`:451-457`).
- **Camera**: `eyeH()` 1.62 (1.5 sneaking, `Player.java:152`); render position is
  prev→cur linear interp (`Main.java:670-672`); view bob accumulates from horizontal
  speed (`Player.java:462-465`). No slope/step damping term exists.
- **Interaction**: block-mode crosshair = DDA raycast with shape-aware slab tests
  (`Raycast.cast :39-81`, `shapeHit :85-117`); smooth-mode crosshair =
  `raycastSmooth` sphere-march (6 m, 0.06 steps + bisection, `Main.java:676-684`,
  `World.java:778-823`). Mining = hardness/time (`Player.advanceMining :280-302`);
  placing goes through `World.setBlock` (`World.java:144-229`) which fans out: remesh
  self + border neighbors (`:165-179`), 7 relight seeds (`:181-185`), fluid wake
  6+4 diagonals (`:187-189`), **8+1 structural seeds** (`:193-197`), electrical
  seed/grill check (`:199-211`), 6 gravity/support checks + 60-cell leaf scan
  (`:216-228`).
- **Mobs**: no pathfinding; per moving mob 3 `isSolidAt` jump-over probes
  (`Mob.java:260-266`) + `Physics.move` in block mode always (`:269`); mobs never
  step-assist (`allowStep=false`).

### 1.4 Engine couplings that assume 1×1×1 integer blocks

| System | Assumption | Where |
| --- | --- | --- |
| WorldGen fill | column solid `y=0..groundHeight(x,z)`; `groundHeight = round(terrainHeight)` | `WorldGen.java:161,238,245-256` |
| WorldGen water | integer water plane; floods full cells `waterTop..first solid`, `flow=8` | `WorldGen.java:266-281` |
| Smooth density | `cornerDensity` ramp is ±2 around the *integer* `h` | `WorldGen.java:173-189` |
| Chunk heightmap | `top non-air + 1`, drives sky beams + decorators + spawn | `Chunk.java:132-140`, `World.initLight :338-354` |
| Lighting BFS | per-cell opacity steps; sky beams; relight fast-path assumes neighbor-cell steps | `World.java:338-421,439-532` |
| FluidSystem | all rules index `y±1` full cells; mass byte 0..8; "free fall" = air at `y-1`; `canEnter` = air/replaceable | `FluidSystem.java:239-246,252-276,277-384` |
| Reservoirs | stage heights integer `[62,50,39,28]`; drains edit only WATER cells; CA suppressed inside AABB | `SectorDrawdownSystem.java:55-77,207-211,217-228,329-398` |
| MacroPrefabStamper | heights from JSON `padY` (dam 84, excavator 118, cathedral 30, drum 186); per-column `put/putForm/putIfAir` into full cells; terrain pre-flattened by `MacroSiteRegistry.carve` (Hermite skirt, `radius*0.6` fully flat) | `MacroPrefabStamper.java:52-119,177+`; `MacroSiteRegistry.java:106,162-187` |
| ⚠ `foundation()` | fills down from `min(wy-1, max(ground,1))` — when `ground < wy-1` the loop starts *on* solid ground and never bridges a pad→terrain air gap (latent; camps have no carve) | `MacroPrefabStamper.java:104-113`, same helper `CampSpawner.java:151-160` |
| CampSpawner | pad Y = **one** `heightAt` sample at the socket center; overwrite-only puts; **no cut-down/fill-up** → pads float over 1–6 block gaps on downhill sides | `CampSpawner.java:59,63-73` |
| StructureLoader | 5-probe median base Y (`MAX_SLOPE_DELTA 22`); the **only true regrade** in the codebase (fill up / cut down keeping 2-block skin); foundation from pure `heightAt` | `StructureLoader.java:91,289-298,367-386,396-418` |
| StrataLayout | S2 hex benches quantize `floor(q+0.5)*6`; S4 spires quantize `*7`; trench skirt Hermite 40 m; sump terraces `ledgeStep*3` — **designed 3–7 block cliffs** | `StrataLayout.java:286-336,406-435`; `MacroSiteRegistry.java:181-183` |
| Electrical | machine cells occupy full cells (solid+opaque); `knownCells` grid; head pressure counts integer column | `ElectricalSystem.java:205,525-528`; `Mesher.java:103-107` |
| Physics shapes | Phase-9 forms already give sub-cell collision (`slope_45` = 4 quarter steps) | `ShapeMesher.java:59-64,264-270` |
| CampSystem | `CampSystem.tick` reads camps per tick with ledger string concats (perf, §5.6) | `CampSystem.java:59-93` |

**Takeaway:** every system keys off either `groundHeight` (the *pure function* —
safe to re-derive) or the *chunk heightmap/block grid* (safe to extend with a
sidecar). Nothing stores its own baked copy of surface Y except the chunk heightmap
— which is recomputed from blocks (`computeHeight`), so a sidecar height that
participates in `computeHeight` propagates everywhere automatically.

---

## SECTION 2 — Architecture Options & Honest Tradeoff Matrix

### 2.1 Option A — Stratified Variable-Height Natural Blocks (0.2–1.0 steps)

Natural terrain cells store a fractional height (5 steps of 0.2 or 8 steps of 0.125)
derived from the continuous `terrainHeight`; closed vertical side quads; world-Y UVs;
exact `[y, y+h]` AABB collision; auto-step; damped camera.

- *Holes/cracks:* **guaranteed absent by construction** — heights come from the pure
  function `WorldGen.terrainHeight` (`WorldGen.java:118-127`), so two neighboring
  chunks compute identical heights for the same border column and emit identical quad
  edges. Side faces are closed intervals; no neighbor sampling needed (contrast with
  SurfaceNets, which needs 3×3 snapshot consistency).
- *Walking:* exact AABBs make collision boring in the good sense — the same code path
  as today's Phase-9 shapes (`ShapeMesher.worldBoxes`), so no new physics class.
  With 1/16 steps + auto-step + downhill snap, traversal is smooth; with 0.2 steps
  it is *smooth enough* but visibly terraced on shallow slopes (aliasing: a 10°
  slope renders as 5 ledges per block column).
- *Visuals:* each partial cell still gets real per-face normals + AO + POM (it is
  regular meshed geometry, not shader triplanar) → PBR/POM/CassShadows all work
  unchanged. Texture stretching on short side quads must be handled (§3.3 world-Y
  UVs solve it).
- *Interaction:* raycast = existing DDA + `shapeHit` slab tests — exact; mining a
  partial cell, placing on it, machine placement all have crisp rules (§3.4).
- *Cost:* sidecar writes in worldgen (~1 short per surface column, sparse);
  mesher extra side quads (~+10–20% verts on hillsides); saves unchanged (v5 column
  already exists); risk **low** — no new math beyond interval bookkeeping.

### 2.2 Option B — True Watertight Smooth Non-Flat (SurfaceNets rewrite)

Shared 17×17 halo lattice per chunk, height-clamped density, pinning to prefabs,
cliff skirts, one canonical barycentric height query shared by mesher + physics,
ground-snap walking, smooth normals, world-XZ UVs.

- *Holes/cracks:* achievable but only by making **five** systems read one shared
  query (mesh, player collision, raycast, mob collision, highlight). Today there are
  four inconsistent ones (§1.2.2-B) plus the GL_EQUAL prepass contract (§1.2.2-F) —
  every one of them must be re-proven watertight, and each edit-storm remesh must
  keep 3×3 snapshots coherent (`ChunkManager.java:103-118`).
- *Walking:* best feel on pure terrain (true slopes) — but only after the shared
  query exists; ground-snap and step math must be written against a *field*, not
  boxes.
- *Visuals:* best-case silhouettes; but STRATA's DesignBridge PBR is per-face-tile
  oriented — triplanar in shader costs 6 fetches/px and loses POM (today's reality,
  `chunk.frag:242-266`) unless UVs become per-vertex computed (more float work).
- *Interaction:* a barycentric height query shared with physics gives exact hits,
  but *placement* on slopes needs new rules (what cell does a machine snap to?).
- *Cost:* highest. Rewrites `SurfaceNets` + `Physics` + `World.raycastSmooth` +
  highlight + mob mode; keeps the GL_EQUAL contract fragile; saves nothing to the
  608-test baseline (block mode stays primary). Risk **high** — and it duplicates
  what Option A gets for free, since S2/S4 terraces (6–7 block cliffs by design,
  `StrataLayout.java:320-330`) look *better* as crisp terraced blocks than as blobs.

### 2.3 Option C — Unified Fractional-Height Sidecar (foundation)

Store one clean per-cell fractional surface height in the chunk sidecar
(`shapeData`), so Option A works out of the box, and any future graphics mode reads
the same data. This is *not* a third renderer — it is the data contract that A (and,
if ever revived, B) consume.

- The sidecar machinery is fully proven: lazy allocation (`Chunk.java:88-100`),
  sparse persistence v5 (`SaveManager.java:398-423`), remesh integration
  (`World.setShape :565-571`), collision integration (`Physics.cellSolid :55-63`),
  raycast integration (`Raycast.java:62-70`), hand rendering (`ShapeMesher` forms).
- Option C costs almost nothing alone (sidecar writes + a getter); its value is that
  A ships with **zero new persistence, zero new collision classes, zero new raycast
  code**.

### 2.4 Tradeoff Matrix (against this codebase)

| Criterion | A — fractional blocks | B — smooth rewrite | C — sidecar foundation |
| --- | --- | --- | --- |
| Hole/crack guarantee (borders, cliffs, caves, prefabs, water) | **Provable** — pure-function heights, interval faces, no neighbor sampling | Conditional on 5 systems sharing 1 query + snapshot coherence + prepass contract | N/A (enabler) |
| Walking/mob smoothness | Auto-step + snap on exact AABBs; mob path reuses the same `worldBoxes` (fixes `Mob.java:269` divergence for free) | Best on open terrain, worst near prefabs/caves; needs field-based step math | N/A |
| Visual quality (PBR/POM/shadows) | Full per-face pipeline preserved; world-Y UVs fix stretching | Triplanar (6 fetches), POM lost, single-layer blending | N/A |
| Interaction (mine/place/machines) | Crisp: partial cells are cells; DDA + slab hit exact | Exact aim, but placement rules on slopes are new design | N/A |
| Saves / memory / meshing perf / risk | +~1 sparse short per surface column (v5 column exists); +10–20% verts on slopes; **low risk** | Rewrites 4 subsystems; **high risk**; keeps GL_EQUAL fragility | ~0 cost |
| 608-test regression risk | Low (block mode evolves; SurfaceNets deleted) | High | None |

### 2.5 Primary Recommendation

**Adopt Option C as the data foundation and Option A as the shipped terrain; delete
the smooth/triangle mode (Option B) instead of rewriting it.** Evidence from
Section 1:

1. The failure mode users feel is *system disagreement* (§1.2.2-B/D), not missing
   math — A collapses all consumers onto one exact interval model.
2. Sub-block geometry, collision, raycast and persistence plumbing already exist and
   are tested (Phase-9 shapes, §1.4) — A is an extension, B is a rewrite.
3. STRATA's art direction is terrace-driven (Stage-B benches/spires are *designed*
   6–7 block steps, `StrataLayout.java:320-330`); fractional blocks render terraces
   crisply and render shallow slopes smoothly — the best of both.
4. The GL_EQUAL prepass contract (§1.2.2-F) stays intact because partial cells are
   ordinary opaque mesh — no shader-mode divergence at all.
5. Cleanup deletes ~280 lines of SurfaceNets + shader triplanar branch + the
   smooth-raycast path, removing the four-surface disagreement permanently.

---

## SECTION 3 — Deep Technical Specification (Recommended Architecture: C + A)

### 3.1 Data model & persistence

**Carrier: the existing Phase-9 shape word** (`Chunk.java:34-40`): `short` per cell,
bits 0..5 = form, bits 6..11 = orientation (`Chunk.getShape/setShape :82-100`).

- **New form id `12 = NATURAL_COLUMN`** (`ShapeMesher.FORMS` grows 12→13,
  `ShapeMesher.java:283`). Orientation bits are unused for natural terrain, so:
  **bits 6..9 = height code h01..h15 (1..15 ⇒ height = code/16), bits 10..11 reserved.**
  Full cubes remain word 0 — unchanged rendering, collision, save, and meshing.
- Granularity: **1/16** (16 levels). The 0.2-step (5 levels) variant is a `#define`-style
  change of one quantizer (§4 Open Decision 1); 1/16 kills slope aliasing on S1
  hillsides while costing the same memory.
- **Who carries it:** only *natural terrain surface* cells. A cell is natural iff its
  block id is in the new `BlockRegistry.Def.natural` flag (JSON tag list in
  `blocks.json`: stone/dirt/grass/sand/gravel/clay/snow/moss/tuff/deepslate/basalt
  families + their variant patches from `stoneOr`, `WorldGen.java:290-297`). Rigid
  categories (machines renderType 3, constructed/prefab blocks, camp pad grate,
  structure templates, player-placed via `playerPlaced` bitset) are **never**
  fractional — they pin to full cubes.
- **Write path:** `WorldGen.generateTerrain` computes, per column, the continuous
  `h = terrainHeight(wx,wz)` (already there, `WorldGen.java:118-127`), then
  `yStar = floor(h)`, `frac = h - yStar`. Fill as today up to `yStar` (inclusive);
  if `frac ≥ 1/16` and the biome/patch block at the top is natural, `setShape(lx,
  yStar, lz, form12 | heightCode(frac))`. Columns under prefabs/pads/water-surface
  get **no** sidecar (pinning, §3.2).
- **`computeHeight` participates:** fractional top cell ⇒ `height = yStar + 1`
  (unchanged semantics: "top non-air y+1") — sky beams, decorators, spawn `topAt`
  all keep working without modification because the *cell* is still occupied
  (`Chunk.java:132-140`).
- **Persistence:** zero schema change — the v5 sparse `shapes` BLOB
  (`SaveManager.java:398-423`) already round-trips arbitrary words; tests exist
  (`HeadlessTest` v5 migration + snapshot restore sections). New worlds write
  `meta key "terrain_frac" = "1"` (`SaveManager.putMeta :273-280`).
- **Backward compatibility contract:** if `terrain_frac` is absent (every existing
  save), `generateTerrain` runs in legacy mode (no sidecar writes) ⇒ old worlds look
  byte-identical forever, and a saved chunk restored next to a freshly generated
  one can never disagree, because *both* modes are active world-wide per world, not
  per chunk. A `/upgrade-terrain` command (optional, Open Decision 2) may stamp the
  sidecar onto an existing world by re-deriving `terrainHeight` per column
  (safe: pure function; it must refuse inside prefab/pad footprints and respect
  `playerPlaced`).

### 3.2 Worldgen & structure pinning rules

1. **Pure-function derivation.** The fractional surface is `terrainHeight(x,z)`
   rounded *once* at the pin layer: `yStar = floor(h)`, `frac = h - yStar`. All
   Stage-B landform recipes (tilted slabs, bench/spire quantizers, trench Hermite)
   stay upstream of that single rounding (`WorldGen.java:118-127`) — their designed
   3–7 block cliffs (`StrataLayout.java:320-336`) become crisp block walls with at
   most one fractional step on the lip.
2. **Prefab/pad pinning.** Inside any `MacroSiteRegistry` footprint (`carve`
   support radius, `MacroSiteRegistry.java:162-187`), inside `CampSpawner` pad
   disks (`CampSpawner.java:63-73`), inside `StructureLoader` graded footprints
   (`StructureLoader.java:367-386`), and on any column stamped by a stamper
   (`noFeature` mask, `Chunk.java:142-143`): **no sidecar writes** — the surface
   stays a full cube so `padY`, `foundation`, `gradeY` and machine placement are
   bit-identical to today. Transition ring: 1 column outside the footprint edge,
   `frac` is clamped to 0 (full cube) so prefab edges meet *exact* cube tops.
3. **Camp pad gap fix (required regardless of terrain mode).** Change the
   `foundation()` start index from `min(wy-1, max(ground,1))` to `wy-1` bounded by
   `ground` (`MacroPrefabStamper.java:104-113`, mirrored in `CampSpawner.java:151-160`)
   and give CampSpawner the StructureLoader-style per-column fill/cut
   (`CampSpawner.java:59-73`) — this closes the existing floating-pad bug.
4. **Caves & overhangs.** `cornerDensity`/`caveAt` carving is unchanged and
   applies to full cells only (`WorldGen.java:187,251-254`); the fractional cell is
   only the *top* of a column (heightmap-style). Cave mouths therefore always
   intersect full cubes — no partial-geometry interactions underground.
5. **Reservoirs / water planes.** Stage planes stay integer Y
   (`SectorDrawdownSystem.java:60`); water fills full cells above the fractional
   floor exactly as it fills above full cubes today (`WorldGen.java:266-281`). The
   visible floor of water on a fractional shore is handled at mesh time (§3.3 water
   anchoring), not by moving water cells. `SectorDrawdownSystem` drains WATER cells
   only and `caSuppressed` logic is untouched (`SectorDrawdownSystem.java:207-211,
   329-398`); `liveWaterSurface` keeps integer resolution (`:245-262`).
6. **Re-derivation on worldgen edits.** `World.setBlock` clearing or overwriting a
   natural cell clears its word (already: `World.java:158`); a cell re-exposed by
   mining (the cell below becomes the new surface) is stamped fractional by a new
   `restampNaturalSurface(x,y,z)` helper invoked from the existing support-check
   pass (`World.java:216-228`) using the saved `terrainHeight` — player terrain
   edits converge back to the authored surface without re-running worldgen.

### 3.3 Watertight meshing contract (evolve `Mesher.buildBlock` in place)

**The interval rule (the only meshing law needed).** For every solid cell, define
its solid vertical interval `I(cell) = [bottom, top]` in cell-local units:

- full cube ⇒ `[0, 1]`; natural top cell with code c ⇒ `[0, c/16]`; every other
  cell (machines, shapes) keeps its existing handling.

Two horizontally adjacent cells (in the same or neighboring chunk) share a vertical
face plane. Let `Ia` and `Ib` be their intervals. Emit on the shared plane the
symmetric difference `Ia Δ Ib` as one or two axis-aligned quads (up-facing where the
left interval ends below the right's, down-facing where it ends above). Consequences:

- Two equal intervals ⇒ no face (today's culling rule, `Mesher.faceVisible
  :133-150`, is the special case `Ia == Ib`).
- A partial cell beside air ⇒ one closed top quad `[0,frac]` wide + four side quads
  closing the interval to the cell boundary ⇒ **no open geometry anywhere**.
- A partial cell beside a taller/shorter cell (cliff, prefab edge, cave lip) ⇒ the
  difference quads close the step exactly — chunk-border cracks are impossible
  because both sides derive `I` from the same pure function (§3.1-3.2), not from
  neighbor sampling.
- Translucents/cutout/liquid paths are untouched.

**Face emission details.**

- Top quad: y = `yStar + frac`, world-XZ UVs (`u = wx + localX`, `v = wz + localZ`
  in *blocks*, not tiles) so grass tops tile continuously across columns and no
  stretching occurs; layer = the cell's own top-layer tile (`layerOf`, `Mesher.java:75-79`).
- Side quads: V coordinate spans exactly the quad's world-Y extent
  (`v0 = worldY(bottom)`, `v1 = worldY(top)`) — side textures keep a uniform 1
  tile-per-meter vertical scale at any height code (kills the squish artifact).
- Normals: exact axis normals (top `+Y`, sides outward) — no gradient smoothing
  needed; the existing per-face lighting + `vertexAO` apply unchanged
  (`Mesher.java:152-202`), with AO occluder tests using interval overlap instead of
  full-cube only (`ShapeMesher.fullOccluderAt` pattern, `ShapeMesher.java:138-142`).
- Light Law sampling unchanged: light for a face is sampled in the *air* neighbor
  cell as today (`Mesher.java:157-158`); for the fractional top cell the "above"
  cell is `yStar+1` — matches `computeHeight` semantics, so `initLight` sky beams
  and BFS never leak through the solid part (the BFS still sees the cell as opaque,
  `Blocks.opacity`, `World.java:338-354,439-532`).
- **Water anchoring:** `Mesher.liquidCells` gains floor-aware bottoms — when the
  cell below a liquid cell is solid, the liquid's bottom edge = the support cell's
  `top` (fractional), via one `BlockView.surfaceTop(x,y,z)` query (default 1.0);
  side quads between water and air on shores span from that floor to the water
  surface (`Mesher.java:259-343`; `cornerH` already averages corners — extend it
  with the floor heights). Result: no floating water edges on fractional shores.
- **Chunk halos:** the interval rule needs at most the 4-neighborhood at the same
  layer — the existing 3×3 `MeshSnapshot` and the `lx≤1/lx≥14` remesh window
  (`World.java:171-173`, `ChunkManager.java:103-118`) remain sufficient *by proof*,
  not by luck (interval difference needs exactly 1 neighbor cell).

### 3.4 Unified physics, locomotion & raycast contract

**Single source of truth:** the cell's solid interval (§3.3). Collision = the
existing `ShapeMesher.worldBoxes` path: form-12 words produce **one AABB
`[x, yStar, z]..[x+1, yStar+frac, z+1]`** appended in `ShapeMesher.baseBoxes`
(`ShapeMesher.java:54-90`, new case 12) — `Physics.cellSolid`
(`Physics.java:55-63`), `Physics.obstacleTop` (`:85-102`), `Raycast.shapeHit`
(`Raycast.java:85-117`), `HandRenderer` and the highlight renderer all consume
`worldBoxes` today and require **no changes**.

- `Physics.collidesSmooth` / `World.raycastSmooth` / `World.DensityField` are
  **deleted** (§3.6); `Physics.move` keeps `smooth=false` permanently; `Player.tick`
  passes `false` (`Player.java:432`); `Main` crosshair always uses `Raycast.cast`
  (`Main.java:674-684` smooth branch removed).
- **Step-up (already correct, now on fractional data):** `tryStep` lifts by the
  exact obstacle top ≤ `STEP_HEIGHT=1.05` (`Physics.java:159-170`); fractional tops
  mean slope steps are ≤ 1/16 — step assist fires constantly and invisibly.
- **NEW downhill ground-snap:** when `onGround`, `vy ≤ 0`, no jump buffered, and the
  support top under the box drops by `d ≤ SNAP_DEPTH (0.45)` within the horizontal
  move, snap down to the support and keep `onGround=true` (implementation: after
  the horizontal pass in `Physics.move :119-137`, probe
  `obstacleTop(box.grow(0.001,0,0.001), cur.y1 - SNAP_DEPTH)`; if `top ∈
  [cur.y1 - SNAP_DEPTH, cur.y1)` set `cur = cur.offset(0, top - cur.y1, 0)`).
  Kills slope micro-falls; jump arcs and ledges > 0.45 still fall normally.
- **NEW camera eye-Y damping (render-side only):** `Main` keeps the raw
  interpolated `ey` for logic (`Main.java:670-672`) and adds
  `smoothedEyeY += (ey - smoothedEyeY) * (1 - exp(-dt/0.06))`, with a hard
  re-sync when `|ey - smoothedEyeY| > 1.2` (teleport/respawn/fall damage) and
  re-sync on step events (`r.stepped`). Bounded lag ≤ ~6 cm on slopes, no motion
  sickness drift on stairs; the highlight/raycast still use the *raw* `ey`.
- **Steep-slope handling:** intervals make every slope a staircase of ≤ 1/16 steps
  → the existing `tryStep` + snap covers all walkable grades; faces steeper than
  one block per step (S2/S4 walls, `StrataLayout.java:320-330`) are walls, as
  designed.
- **Ceiling/headroom:** unchanged — interval tops only ever *lower* a surface;
  head-bump logic (`Player.java:460`) is conservative already.
- **Mobs:** switch `Mob.java:269` (and `GloomLurker:73`, `MossStalker:65`,
  `SlagHound:74`) to `allowStep=true` so mobs climb 1/16–1 block fractional steps
  without the hop-jump hack (`Mob.java:260-266` becomes a fallback for >1-block
  walls only). Mob physics is then on the *same* surface as the player — the
  divergence disappears.
- **Mining/placement rules (exact):**
  - Mine a natural partial cell ⇒ breaks like a block; drop = its block; the cell
    becomes air; the cell below is re-stamped fractional (§3.2-6). Mining progress
    unchanged (`Player.advanceMining`, `Player.java:280-302`).
  - Place a block **on** a partial cell ⇒ the target cell is auto-leveled to a full
    cube (word cleared); place **beside/below** works as today. Rationale: no
    "partial fill" inventory items; placement stays 1-cell deterministic.
  - Place a machine/pylon/floodlight ⇒ requires a **full-cube support**: if the
    target support cell is fractional, auto-fill it to a full cube with its own
    natural block (one-line reuse of the pin rule §3.2-2) — mirrors the existing
    stamper `foundation` philosophy (`MacroPrefabStamper.java:104-113`).
  - Block highlight wireframe = the interval AABB (`Raycast.Hit` +
    `ShapeMesher.worldBoxes` in the renderer's drawSelection) — fits the surface
    exactly, smooth mode's full-cell mismatch is gone.
- **Rewind (Z) and ghosts:** operate on block ids + shape words already — the
  sidecar rides existing persistence (`SaveManager.ChunkExtras`), no new replay
  state.

### 3.5 Lighting, fluids & reservoir compatibility

- **BFS light:** unchanged. The BFS world is still cells; a fractional cell is
  opaque for propagation exactly like a full cube (`World.initLight/bfsSpread/
  relightChannel`, `World.java:338-532`). Only *meshing* reads the interval. The
  Light Law thresholds (`World.emission`, `World.java:304-309`) and all 45 Stage-D1
  checks are untouched.
- **Sky beams:** `initLight` walks the block column — the fractional cell is a
  block ⇒ beam stops at `yStar+1` exactly where the visible surface is. No light
  leaks under partial tops.
- **Fluids:** CA rules untouched (full cells, mass byte 0..8,
  `FluidSystem.java:252-384`). The only fluid change is mesh-side anchoring (§3.3).
  Water never *enters* a partial cell (`canEnter` sees a solid cell,
  `FluidSystem.java:239-246`) ⇒ no half-filled-cell semantics to invent, no mass
  conservation changes, milestone-5 sector drain and all sD1 reservoir checks stay
  green (`SectorDrawdownSystem.java:329-398`).
- **Reservoir drawdowns:** integer planes drain integer WATER cells; fractional
  floors are exposed progressively and the mesher re-anchors water bottoms
  automatically because every affected chunk is already re-meshed by the drain's
  `setBlock` path (`World.java:165-179` remesh fan-out). `FluidSystem.scheduleFluid`
  suppression inside footprints (`FluidSystem.java:93`) unchanged.
- **Structural/electrical/gravity:** machines sit on full cubes (§3.4) ⇒ support
  checks, stress, grids, `getHeadPressure` integer columns — all unchanged
  (`World.java:193-228`, `ElectricalSystem.java:98-100,205`).

### 3.6 Cleanup plan (delete, don't deprecate)

| Legacy piece | Action | Reference |
| --- | --- | --- |
| `SurfaceNets.java` (278 lines) + `MesherExtras` | **delete**; `ChunkManager.submitMesh` drops the `smooth` branch (`ChunkManager.java:129-142`) | whole file |
| `World.DensityField`, `densitySolid`, `raycastSmooth` | **delete** | `World.java:760-857` |
| `Physics.collidesSmooth` + the `smooth` parameter of `collides/move` | **delete parameter** (single mode) | `Physics.java:66-81,110-145` |
| `uSmoothMode` shader branch (triplanar path) | **delete** from `chunk.vert/frag` + uniform sets (`Renderer.java:1404,1820,2490`) | `chunk.frag:242-246` |
| `world.smooth` / `renderer.smoothMode` / `--smooth` / F10 toggle / menu toggle | **remove** (terrain mode becomes one unified mode) | `Main.java:129-135,249-250,357-362`; `Renderer.java:50` |
| `Chunk.smoothDirty` | **delete** flag | `Chunk.java:47,145-148` |
| GL_EQUAL prepass contract violations | **fix in the same pass**: mirror the shockwave displacement into `prepass.vert`; keep smooth-cutout removal consistent | `chunk.vert:43-55` vs `prepass.vert:33-39`, `Renderer.java:1177-1189` |
| Dead `vAO>=8` visor decode | **fix**: `chunk.vert:70` must not clamp away the 8..23 band | `chunk.vert:70`, `chunk.frag:356-360` |
| Dead `SurfaceNets.MesherHeight` | already dead — removed with the file | `SurfaceNets.java:272-277` |
| `SelfTest.smoothChecks` | rewrite against `Raycast.cast` | `SelfTest.java:29-33` |

---

## SECTION 4 — Phased Implementation Plan & Automated Proof Gates

Test conventions follow the existing harness: new section method appended to
`HeadlessTest.main`'s call list (`HeadlessTest.java:35-67`), checks via
`check(name, ok)` (`:73-76`), fresh `new World(seed)` + the `generate(...)` helper
(`:84-101`) per subsection, try/catch armor per section, check-name prefix
**`sT`**; GL-level gates as a `seamGate(...)` static beside the other pixel gates in
`scripts/GLBootTest.java:698-970`, invoked inside the dual-mode loop slot
(`:268-325`) and after Phase-9 staging (`:463-478`).

### Phase 0 — Performance rescue (ships FIRST, independent of terrain work)

*Goal: the game is playable at your settings before terrain changes land.* All items
from Section 5 with their own gates:

- P0.1 GI region uploads: sub-scoped `glTexSubImage3D` (dirty z-slices only) +
  delete `regionAll` (`Renderer.java:650-668,731-742`). Gate: edit-storm replay in
  GLBootTest asserts ≤ 8 MB texture traffic/frame via the existing GL timer ring.
- P0.2 `WorldGen` pristine-chunk fix: reset `modified=false` **after** the water
  fill (`WorldGen.java:266-286`); gate: `sT perf: generated ocean chunk is pristine`
  (generate a SWAMP/OCEAN chunk → `c.modified == false`).
- P0.3 Autosave off the render thread: deflate+SQLite on a single save-thread with a
  chunk snapshot; main thread only hands off references (`Main.java:750-755`,
  `SaveManager.saveAll :521-557`). Gate: `sT perf: saveAll(200 chunks) < 250 ms
  on the save thread; main thread blocked < 16 ms` (JFR re-run shows no >1 s
  main-thread pause).
- P0.4 Structural solver: budget-by-time (≤ 1.5 ms/tick, K seeds/tick), box shrink
  (BOX_H 16→8), skip pure-anchor boxes, and **stop enqueueing structural seeds for
  fluid mass moves** (only lava/stone conversions, gravity events, player edits —
  `World.java:193-197` vs `FluidSystem.setLevel :228-236`). Gate: `sT perf:
  revalidate ≤ 2 ms median over 500 seeds` + JFR re-profile shows StructuralSystem
  < 1% of samples.
- P0.5 Chunk-key de-boxing: last-chunk memo (`chunkAt` caches cx,cz→Chunk) +
  `World.getBlock/getSky/getBlk/isSolidAt` fast path; gate: JFR re-profile shows
  `Long.valueOf` < 5% of allocation pressure (from 43.5%).
- P0.6 First-run default preset `medium` + explicit GI toggle copy in settings
  (`Settings.java:63,89-93`); gate: settings.json created with `"preset":"medium"`.
- P0.7 Allocation hygiene batch: hoist frustum/eye-adapt buffers, `Integer[]` in
  `DynamicLights.commitBudget`, 180 KB ghost buffer, particle pool, `visibleMachines`
  cache when player cell unchanged (`Renderer.java:792-800,1847,2551,2597`;
  `DynamicLights.java:127`; `Particles.java:60-115`; `Main.java:689`).
  Gate: GC pauses < 1.5 s per 160 s JFR window (from 3.7 s / 698 pauses).

### Phase 1 — Data + save + worldgen (the C foundation)

- `BlockRegistry.Def.natural` flag + `blocks.json` tag list.
- Form 12 `NATURAL_COLUMN` in `ShapeMesher` (boxes + mesh emission stubs).
- `generateTerrain` fractional stamping + pinning rules (§3.1-3.2) + `terrain_frac`
  meta + `foundation()` start-index fix + camp pad fill/cut.
- **Gates (all `sT`-prefixed):**
  - `sT data: terrain frac matches floor(h) for 64×64 sampled columns (seed sweep)`.
  - `sT data: prefab/pad/camp footprints contain zero fractional cells` (stamps the
    dam + excavator + cathedral + 3 camps over hills; scans sidecars).
  - `sT data: v5 save roundtrip preserves height words` (openAt temp dir, saveAll →
    reopen → word equality; mirrors `saveChecks` idiom `:460-508`).
  - `sT data: legacy save (no terrain_frac meta) generates full cubes`.
  - `sT data: 608 legacy checks still pass` (the whole existing suite runs green —
    run order places new section last).

### Phase 2 — Watertight interval mesher + lighting + water anchoring

- Interval face emission in `Mesher.buildBlock` (§3.3), world-Y UVs, AO via interval
  overlap, `surfaceTop` water anchoring, `chunk.vert:70` visor-band fix,
  `prepass.vert` shockwave mirror.
- **Gates:**
  - `sT mesh: shared-border interval faces match exactly on both sides` (5×5 hill
    field straddling chunk borders; extract emitted side-quad Y extents per border
    column from the vertex arrays; assert equality — generalizes the existing
    3-axis seam check `HeadlessTest.java:3437-3474`).
  - `sT mesh: zero open intervals` (for every (air, solid) adjacent pair across the
    field, exactly one difference quad exists; count via vertex scan).
  - `sT mesh: cliff lip at bench steps closes with ≤1 fractional step` (Stage-B S2
    seed column pair).
  - `sT mesh: water bottoms anchor to fractional floors (shoreline has no gap
    quads)` (basin with fractional floor; assert water side-quad bottoms ==
    support tops within 1e-3).
  - `sT light: BFS values on fractional terrain == block-mode BFS at corresponding
    air cells` + torch-across-seam parity (`:3485-3495` idiom).
  - GLBootTest `seamGate`: render the same field both in Phase-2 mode and legacy
    mode; background-leak pixel count at seams == 0; lum gates unchanged.

### Phase 3 — Unified physics + camera + raycast + mobs + interaction

- Delete smooth paths (§3.6 rows 2-6); snap + camera damping; mob `allowStep`;
  placement/mining rules; highlight from `worldBoxes`.
- **Gates:**
  - `sT phys: scripted walk across hill+border+pad edge: no penetration, no NaN,
    onGround stable, per-tick |Δy| ≤ 1.05` (drive `Player.tick` 600 ticks over a
    generated course; assert every tick the AABB does not intersect any solid
    interval — the penetration oracle uses the same interval model, so this test
    *proves* render/collision agreement).
  - `sT phys: downhill snap holds onGround for slope ≤ 0.45 drop per tick` (walk
    down a 1/16-per-column ramp: zero airborne ticks).
  - `sT phys: step-up animates bounded camera delta ≤ 1.2 blocks post-damp` (camera
    math harness against recorded `r.stepped` events).
  - `sT ray: crosshair hit within 1/32 of the interval surface on 64 random rays`
    (DDA vs analytic interval intersection).
  - `sT mobs: husk/lurker/hound traverse the fractional course without jump-spam`
    (tick 3 mob kinds along the course; assert jump count ≤ walls crossed).
  - `sT interact: mining a partial cell re-stamps the cell below; placing a machine
    auto-levels the support` (state assertions + word scans).
  - GLBootTest: walk-camera frame capture with per-frame eye-delta gate (≤ 0.35 px
    of screen height per frame while ground-walking).

### Phase 4 — Polish + legacy removal

- Execute the §3.6 cleanup table; drop the `--smooth`/F10 surfaces; regenerate
  the codex LIGHTING/TERRAIN pages; delete dead `MesherHeight`-class leftovers.
- Final gates: full 608 + all `sT` sections green in one run; GLBootTest full pass
  with the dual-mode loop replaced by the unified mode; JFR re-profile demonstrating
  the Section-5 budgets; a 200-frame Xvfb play session with zero frame-crash lines
  in `crash.log`.

### Open Decisions for approval (blocking coding)

1. **Height granularity:** 1/16 (16 steps, recommended) vs 0.2 (5 steps) vs 0.125
   (8 steps). One quantizer change; recommend 1/16 for slope smoothness.
2. **Legacy worlds:** stay full-cube forever (recommended; `terrain_frac` gate) vs
   ship `/upgrade-terrain` (re-derives `terrainHeight`, refuses prefab/pad columns).
3. **Unified mode commitment:** delete smooth/triangle mode entirely (recommended)
   vs keep a hidden `--smooth` debug toggle for art comparisons during Phase 2-3.
4. **Placement on partial cells:** auto-level to full cube (recommended) vs
   introducing placeable partial volumes (big new inventory/UX surface).
5. **Machine support rule:** auto-fill fractional supports under machine footprints
   (recommended) vs require the player to level ground manually.
6. **Water bottom anchoring:** anchor water quads to fractional floors (recommended)
   vs keep full-cell water with visible seam risk.
7. **Phase-0 preset default:** first-run `medium` with GI off (recommended) vs keep
   `high` + fix the upload path only.
8. **Perf fix scope:** ship Phase 0 as its own build first (recommended) vs bundle
   with Phase 1.

---

## SECTION 5 — PERFORMANCE AUDIT: the 4 FPS / "Not Responding" root causes

*All measurements: 160 s live `bf.Main` session (fresh world, seed 1337, radius 8,
Xvfb/llvmpipe, `-Xmx2G`), JFR `settings=profile`, two mid-run dumps + exit dump
(6.2 MB recording). The user's machine differs in GPU, but **every cause below is
CPU/driver work that is identical or worse on hardware GL**; llvmpipe only adds a
constant software-render tax on top.*

### 5.1 Measured symptoms in the profile window

- **2 autosaves** in 160 s wrote **144 then 184 chunk images** (log:
  `[save] autosaved 144 edited chunk(s)` at ~60 s, `184` at ~120 s) — i.e. nearly
  *every loaded chunk* is flagged modified on a fresh world with no player edits.
- **GC: 698 pauses totaling 3.70 s** (median 4.28 ms, P90 9.78 ms) — ~4.4 pauses/s.
- CPU samples: `ConcurrentHashMap.get` **31.8%**, `HashMap.getNode` **14.0%**,
  HashMap TreeNode machinery ~20%, `bf.phys.StructuralSystem.revalidate` **7.9%**,
  `World.chunkAt` 4.6%, mesher ~3.5%.
- Allocation: `Long.valueOf` **43.5%** of all allocation pressure; SQLite/JDBC
  reflection metadata (`ClassRepository.getSuperInterfaces` +
  `ParameterizedTypeImpl.getActualTypeArguments`) **32%** (autosave path);
  `StructuralSystem.revalidate` 3.6%; mesher buffers ~5%.

### 5.2 Cause 1 — GI dirty-chunk uploads: up to ~170 MB of `glTexSubImage3D` per frame (the 4 FPS)

- Default preset is **"high" ⇒ `rtgi=true`, POM, SSR, shadows, bloom**
  (`Settings.java:63,89-93`); software GL caps GI to 0 (`Settings.java:108`) —
  **hardware GL does not**, so on the user's machine the voxel-GI path is live.
- Every dirty chunk enqueues `updateChunkRegion` → `copyChunkInto` + **`uploadVox()`
  which re-uploads ALL THREE 3D textures (R8UI + RG8 + RGBA8 at 128×256×128 ≈ 28 MB)
  unscoped** (`Renderer.java:686-691,731-742`), up to 6 chunks/frame
  (`:659-667`) ⇒ ~170 MB/frame of texture traffic after any edit/water/relight storm.
- What marks chunks dirty *constantly*: every fluid mass move
  (`FluidSystem.setLevel :228-236` → `markDirty()` + `voxelDirty.add`) and every
  relight pass (`World.relightChannel :489-527` `nc.markDirty()`), i.e. **any time
  water flows, dusk falls, or a lamp toggles**.
- Chunk crossing re-centers the region and re-uploads all 81 chunk slices
  (`Renderer.java:650-658`), and the `regionAll` set built there is **dead code**
  (written, never read).
- **Fix:** sub-scoped `glTexSubImage3D` (dirty Y-slices only), delete `regionAll`,
  recenter-upload only newly entered chunks, and skip `voxelDirty` for pure flow
  byte changes (they don't change the voxel solid grid).

### 5.3 Cause 2 — `StructuralSystem.revalidate`: a 44,613-cell box per seed, forever

- `BOX_H = 16, BOX_V = 20` (`StructuralSystem.java:66`) ⇒ each revalidate builds a
  `boolean[33][41][33]` grid (44,613 `world.getBlock` calls = 44,613 boxed-Long
  chunk-map lookups), runs a 0-1 BFS over `HashMap<Long,Integer>` + `HashMap<Long,
  Long>` (`:192-247`), sorts cells (`:248`), and merges loads (`:283`).
- `tick()` processes **one seed per tick** (`:111-119`) — but `World.setBlock`
  enqueues **8 + 1 seeds per edit** (`World.java:193-197`), and *every fluid/relight
  edit goes through setBlock-ish paths*, so during exploration near water the queue
  never empties ⇒ the solver runs continuously. JFR: 7.9% of ALL samples (the render
  thread included) ⇒ realistically ~20% of the main thread.
- **Fix (§4 Phase 0.4):** time-budgeted K seeds/tick (≤1.5 ms), `BOX_H 16→8`,
  early-out on anchor-only boxes, and stop enqueueing for fluid mass moves
  (`setLevel/setFluid` never call `World.setBlock` today — verify the lava/stone
  conversion path is the only fluid→structural edge and keep that one).

### 5.4 Cause 3 — Boxed-Long chunk keys: 43.5% of allocations, ~50% of CPU samples

- Every `getBlock/getSky/getBlk/isSolidAt/shapeAt` call does
  `map.get(Chunk.key(cx,cz))` (`World.java:87-121`) — `Chunk.key` returns `long`,
  the CHM boxes it → `Long.valueOf` dominates allocation (43.5%) and the lookup
  chain (`CHM.get` 31.8% + `HashMap.getNode` 14%) dominates CPU. At 4 FPS the frame
  budget is 250 ms; these lookups are the single largest slice.
- **Fix (§4 Phase 0.5):** 1-entry memo in `chunkAt` (cx,cz,Chunk — terrain access is
  extremely cache-local, hit rate >95%) + optionally an open-addressed long-key map
  for `World.map`. Expected: −30-40% of main-thread tick cost, GC pressure −40%.

### 5.5 Cause 4 — Autosave on the render thread + the broken "pristine chunk" contract

- `Chunk.java:69-72` documents "WorldGen resets the flag at the end of
  generateTerrain()" — and it does, at `WorldGen.java:226`… **before** the water
  plane fill (`:266-281`), which `setBlockRaw`s every ocean/river/lake column and
  leaves `modified=true` (`:282-287` never resets). Result: every water chunk and
  its neighbors are "edited" forever ⇒ **144–184 chunk images (each a 131 KB copy +
  zlib-4 deflate + SQLite upsert) every 60 s** (`SaveManager.saveChunk :355-386`,
  `saveAll :521-557`) — all on the **render thread** (`Main.java:750-755`).
- Multi-second main-thread stalls = the Windows "Not Responding" state; the JDBC
  reflection allocation spike (32% of allocation pressure) rides the same path.
- **Fix (§4 Phase 0.2+0.3):** reset `modified=false` after the water fill (and after
  ICE/swamp adjustments); move deflate+SQLite to a save thread (snapshot the small
  chunk arrays under the existing single-writer discipline); cap per-save chunk
  count with carry-over.

### 5.6 Cause 5 — Per-tick / per-frame allocation & scanning churn

| Item | Cost | Reference |
| --- | --- | --- |
| `LightLaw.stakeAura` iterates **all** `electrical.knownCells` per gloom mob per tick | O(gloomMobs × gridCells), 2 map lookups/cell | `LightLaw.java:56`, `MobManager.java:64` |
| `CampSystem.tick`: ledger string concat + sector scan per camp **before** the radius check; `pack.removeIf(... mobs.mobs.contains(m))` = O(camps×guards×mobs) | per tick, distance-blind | `CampSystem.java:59-93` |
| Item entities: no cap + O(n²) merge per tick + full `Physics.move` each | grows with playtime | `EntityManager.java:19,78,87-104` |
| Particles: allocate-per-spawn, 3 `isSolidAt` per particle per frame | up to 2048 × 3 lookups/frame | `Particles.java:16,60-128` |
| Per-frame direct buffers: frustum (64 B `allocateDirect`), eye-adapt readback, 180 KB ghost buffer, selection buffer; `Integer[]` light sort; `String.format` damage numbers; `visibleMachines` O(knownCells) list per frame | steady GC churn at any FPS | `Renderer.java:792-800,1847,2551,2597`; `DynamicLights.java:127`; `DamageNumbers.java:67,94`; `Main.java:689` |
| `Physics.move` allocations per entity per tick (`MoveResult`, `int[1]`, `Aabb.offset`) | dozens per entity-tick | `Physics.java:112-113`, `Aabb.java:15` |
| `uploadBuffers` destroys + recreates 12 GL objects per remesh + `allocateDirect` staging | remesh storms multiply it | `Renderer.java:561-633` |
| Spawn cycle: ~12 column-scan spot searches (up to ~900 block reads each) every 2-4.5 s | periodic hitch | `MobManager.java:133-155,319,343` |
| `[prof]` line prints **once at frame 120** — no ongoing visibility | diagnosis blind spot | `Renderer.java:1734-1737` |

### 5.7 Why the current build reaches 4 FPS on hardware while the sandbox shows ~6 FPS on software

The sandbox disables GI/SSR via `renderer.softwareGL` (`Settings.java:108-115`,
`Main.java:237-241`) — so **my profiled runs never executed Cause 1**; the 6 FPS I
measure is the *floor* from Causes 2-5 alone. On the user's GPU, GI is on, and Cause
1's 28 MB×6/frame uploads + 9 compute dispatches + 3-cascade CSM at 2048² + 16-tap
PCF ×2 bands (`Renderer.java:1081-1147,2467`, `chunk.frag:113-137`) explain the drop
to 4 FPS, with Causes 2-5 (main-thread) producing the freezes. Both layers must be
fixed; Phase 0 addresses both.

### 5.8 Performance proof gates (recap)

See §4 Phase 0 — each fix carries a `sT perf` HeadlessTest gate and the closing JFR
re-profile must show: `Long.valueOf` < 5% allocation, StructuralSystem < 1% samples,
GC < 1.5 s/160 s, zero >1 s main-thread pauses, and ≤ 8 MB/frame texture traffic in
the GLBootTest edit-storm replay.

---

*End of plan. No code was modified in this planning turn; `docs/NONFLAT_TERRAIN_PLAN.md`
is the single deliverable, plus this chat summary.*
