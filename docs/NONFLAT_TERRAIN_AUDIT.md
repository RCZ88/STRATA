# NONFLAT_TERRAIN_AUDIT — Read-Only Integration Audit for the Fractional-Height Migration

Stage E audit. Every claim below cites **file → class/method → line numbers** from the
current tree (`src/main/java/bf/**` as shipped in this build). Where a thing does not
exist, it says **NOT FOUND** rather than guessing. This document is the evidence base
for the migration designed in `docs/NONFLAT_TERRAIN_PLAN.md` (Sections 1–4 there; this
audit is the "pin the integration points + confirm/refute + change list + dead code"
companion the coder asked for). No source file was modified for this audit; the only
edits in this build are the separately-reported LAG FIXES (`StructuralSystem`,
`SaveManager`, `Settings`/`Main` perf-guard — see the chat summary), which are
orthogonal to terrain.

---

## PART A — The integration points, pinned

### A1. Chunk block storage

**File:** `src/main/java/bf/world/Chunk.java` (class `bf.world.Chunk`, 203 lines)

| What | Evidence |
| --- | --- |
| Array type | `public final byte[] blocks = new byte[SIZE]` — one byte per cell, ids 0..255 (`Chunk.java:15`). `SIZE = SX*SY*SZ = 16*256*16 = 65536` (`Chunk.java:5-7`) |
| Index packing | `public static int idx(int lx, int ly, int lz) { return (ly << 8) | (lz << 4) | lx; }` (`Chunk.java:58`) — y-major, then z, then x; 16×16 columns, y 0..255 |
| Existing sidecars in the SAME class | `byte[] flow` (liquid CA level, `:17`), `byte[] skyLight`/`blockLight` (`:18-19`), `byte[] stress` + `int[] stressLoad` (structural cache, `:22-24`), `byte[] power` (electrical, `:28`), `java.util.BitSet playerPlaced` (`:31`), `ArrayList<int[]> ghosts` (`:33`), **`short[] shapeData` — LAZY, the Phase-9 non-cube shape word, bits 0..5 form (0/1..12), bits 6..11 orientation (`:40`)**, `int[] height` heightmap (`:41`), `byte[] biome` (`:42`), `boolean[] noFeature` (`:43`) |
| Chunk key | `public static long key(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL); }` (`Chunk.java:56`) |
| Stage machine | `enum Stage { EMPTY, TERRAIN, DECORATED, LIT, MESHED }` (`Chunk.java:8`); `meshDirty`/`smoothDirty` volatile (`:46-47`), `lightDirty` (`:48`) |
| Per-cell write choke point | `setBlockRaw(lx, ly, lz, id)` writes + sets `modified = true` (`:65-72`); `setShape(lx, ly, lz, shape)` lazily allocates `shapeData` (`:88-97`, `modified=true` at `:96`); `getShape` reads with `& 0xFFFF` (`:82-85`) |

**Key fact for the migration:** a per-cell, lazily-allocated, per-`short` sidecar
already exists and is already persisted — the fractional-height word can live in the
SAME slot family (new bits or a new parallel array; see plan §3.1). The bit budget
today: form 6 bits + orientation 6 bits = 12 of 16 used; 4 bits free.

### A2. SaveManager

**File:** `src/main/java/bf/world/save/SaveManager.java` (566 lines, class `bf.world.save.SaveManager`)

| What | Evidence |
| --- | --- |
| Chunk row schema | Table `chunks` created in `open()`: `CREATE TABLE IF NOT EXISTS chunks (...)` (`SaveManager.java:84`); columns: `(seed, cx, cz, data, placed, ghosts, shapes)` with `ON CONFLICT(seed,cx,cz) DO UPDATE` upsert (`:370-372`) |
| Serialise | `public void saveChunk(Chunk c)` (`:355-393`): packs `raw = blocks || flow || biome` (`:358-361`, `PAYLOAD_BYTES`/`CHUNK_BYTES` constants), deflate level 4 (`:362-366`), `placed = c.playerPlaced.toByteArray()` (`:367`), `ghostsToBytes(c)` 16 bytes/record (`:368`, impl `:389-394`), `shapesToBytes(c)` sparse `{index:u16, short}` 4 bytes/entry (`:369`, impl `:398-410`). LAG FIX in this build: `c.modified = false` after a successful write (`:388`) |
| Deserialise | `loadChunks(long seed)` (`:470-500`) — SELECT cx,cz,data, inflate into `Map<Long, byte[]>`; `loadExtras(long seed)` (`:443-466`) — SELECT placed/ghosts/shapes into `Map<Long, ChunkExtras>`; decode helpers `shapesFromBytes` (`:413-423`), `ghostsFromBytes` (`:425-432`); consumer side `World.applySavedImage` + `ChunkManager.createChunk` (`ChunkManager.java:200-218`) |
| The exact latest migrateToVN pattern to copy for v7 | `private void migrateToV6()` (`:155-170` area): `open()` calls `s.migrateToV3(); s.migrateToV4(); s.migrateToV5(); s.migrateToV6();` (`:88-91`); each migration is: `PRAGMA table_info(chunks)` → for each column name set a flag → `ALTER TABLE chunks ADD COLUMN <name> BLOB` when absent → bump `putMeta("schema_version", "6")` (`:291`). Concrete exemplars: `migrateToV3` (`:104-120`, adds `placed`+`ghosts`), `migrateToV4` (`:122-133`, ADDITIVE new `machines` table via `CREATE TABLE IF NOT EXISTS`), `migrateToV5` (`:138-152`, adds `shapes` BLOB — **the closest template for a v7 sidecar column**), `migrateToV6` (`:155-170`, additive `ledger` table). `putMeta("schema_version", "6")` at `:291`; schema read back in `hasSave()/readMeta()` path |
| Transaction shape | `saveAll(World, Player, PlayerInventory, int, WorldStateLedger)` (`:532-557`): `setAutoCommit(false)` → per-modified-chunk `saveChunk` → `savePlayer` → `saveMachines` → `ledger.write` → `commit()` |

**For v7:** copy `migrateToV5` verbatim (additive BLOB column, e.g. `heights`), add
`heightsToBytes/heightsFromBytes` mirroring `shapesToBytes/shapesFromBytes`
(`:398-423`), extend the INSERT/upsert column list (`:370-372`), and bump
`putMeta("schema_version","7")` (`:291`).

### A3. Mesher

**File:** `src/main/java/bf/world/Mesher.java` (404 lines, class `bf.world.Mesher`)

| What | Evidence |
| --- | --- |
| Entry points | Block mode: `public static Buf[] buildBlock(BlockView w, Chunk c)` (`Mesher.java:83-131`). Smooth mode: `bf/world/SurfaceNets.java` → `public static Buf[] build(BlockView w, Chunk c)` (`SurfaceNets.java:30-38`). Selection happens in `ChunkManager.submitMesh` (`ChunkManager.java:129-142`): `Mesher.Buf[] b = smooth ? SurfaceNets.build(snap, center) : Mesher.buildBlock(snap, center)` |
| How it fetches neighbour chunks for face culling | Through the `BlockView` interface (`src/main/java/bf/world/BlockView.java:12-35`): `getBlock/getSky/getBlk/getFlowAt` + defaults `shapeAt/stressAt/powerAt/isSolidAt`. Two implementations: **live** `World` (render-thread sync path) and **snapshot** `MeshSnapshot` (worker threads) |
| The halo | **A full 3×3-chunk (one-chunk) halo already exists and is the default path**: `src/main/java/bf/world/MeshSnapshot.java` — class doc "immutable deep copy of the 3x3 chunk neighborhood" (`:3-11`); `copy()` duplicates blocks/flow/sky/blk/stress of center + 8 neighbours (`:52-64`); `getBlock` maps world coords into the 3×3 area and returns 0 outside (`:77-85`). `submitMesh` leases a snapshot (pool, `ChunkManager.java:103-118`) and meshes the center chunk on a worker (`:140-150`), the render thread drains finished buffers under a 2 ms budget (`drainFinished`, `:161-174`) |
| Exact vertex layout | **One source of truth:** `src/main/java/bf/gfx/VertexFormat.java` — terrain 13 floats: `pos3 | uv2 | layer1 | normal3 | sky1 | blk1 | ao1 | emis1` (`CHUNK_FLOATS=13`, `:17-24`, attribute slots/sizes/offsets `:20-21`); liquid 9 floats: `pos3 | sky1 | blk1 | emis1 | flowLevel1 | flowX1 | flowZ1` (`:26-31`); mob 10 floats (`:33-36`); line 7 floats (`:38-41`). `Mesher.Buf` grows float[]/int[] and `vert(float...)` writes (`Mesher.java:18-53`) |
| Face tables | `FACE_N` (6 normals), `FACE_V` (4 corners × 12 floats), `FACE_UV` (4×2 per-face 0..1 UVs) (`Mesher.java:57-72`) — per-face UVs are **0..1 on unit quads, NOT world-Y based** (B5 below) |
| Face visibility rule | `faceVisible(BlockView w, int nx, int ny, int nz, int selfId, Def self)` (`Mesher.java:133-150`): never against `-1` (unloaded); same-id merge suppressed for cutout cubes & shaped cells; only full-cube occluders cull (`:146`) |
| AO | `vertexAO(BlockView w, int x, int y, int z, int f, int k, int[] occl)` (`Mesher.java:182-202`) — 3-neighbour rule at the FACE's neighbour cell; `encodeAO(ao, band)` packs stress/power bands 8..23 into the ao slot (`:384-388`) |
| Liquids | `liquidCells(...)` (`:259-343`): per-level corner heights `heightOf(lvl)` (`:254-257`), 4-corner averaging `cornerH` (`:361-378`), top + side + bottom quads with **shared corner heights so neighbouring cells of different levels stay watertight** (`:300-330`) — this is exactly the skirt pattern the plan §3.3 wants for fractional terrain |

### A4. WorldGen

**File:** `src/main/java/bf/world/WorldGen.java` (991 lines, class `bf.world.WorldGen`)

| What | Evidence |
| --- | --- |
| Continuous height function | `public double terrainHeight(int x, int z)` (`WorldGen.java:118-127`): `legacyTerrainHeight` (continents/erosion/ridges/hills/rivers/badlands, `:131-159`) → `strata.shape(x, z, h)` (Stage-B landforms) → `macroSites.carve(x, z, h)` (macro-site carve profiles) → clamp 8..190. Class doc: "whole chain is pure + continuous, so chunk seams stay impossible" (`:118-122`) |
| Integer alias | `public int groundHeight(int x, int z) { return (int) Math.round(terrainHeight(x, z)); }` (`:161`); `public int heightAt(int x, int z)` same (`:166`) |
| Where a column is filled | `public void generateTerrain(Chunk c)` (`:223-288`): per (lx,lz): `h = groundHeight(wx, wz)`, `biome = biomeAt(wx, wz, h)` (`:239-241`), y 0..localH stone family + bedrock + cave carve via interpolated 5×33×5 density grid (`:227-251`), surface layers `applySurface` (`:327+`), water flooding to the sector plane (`:264-281`), `c.computeHeight` (`:283`) |
| Smooth-mode field API (currently dead) | `public float cornerDensity(int x, int y, int z)` / 4-arg form (`:173-189`) — **zero callers in src (NOT FOUND)** and its doc references `bf.field.DensityField`, a package that does not exist (Part D) |
| Sector water plane | `waterPlane` provider + `SEA = 62` (`:51`); plane consulted at `:266` |

### A5. Player collision

**Files:** `src/main/java/bf/phys/Physics.java`, `src/main/java/bf/entity/Player.java`

| What | Evidence |
| --- | --- |
| The "swept-AABB equivalent" | `public static MoveResult move(World w, Aabb box, double dx, double dy, double dz, boolean smooth, boolean allowStep)` (`Physics.java:110-145`): axis-separated X→Z→Y with per-axis **binary refine** (`refine`, `:148-157`, 6 halving steps) and **substeps** ≤0.25 blocks/tick against tunneling (`:114-115`). This is not a swept test; it is sub-stepped discrete collision + refine — the fractional-height `[y, y+h]` AABBs slot in through `collidesBlocks` (`:40-52`) which iterates overlapped cells and asks `cellSolid` (`:55-63`) |
| Step-up code | `tryStep(World w, Aabb cur, Aabb blocked, MoveResult r)` (`Physics.java:159-170`) with `obstacleTop(w, box, yTop)` (`:85-102`): lifts the box to the obstacle's top (`STEP_HEIGHT = 1.05`, `:25`) — **note `tryStep` collision-tests with hardcoded block mode `collides(w, lifted, false, null)` (`:166-167`) even when `smooth` is on** |
| The grounded test | `r.onGround = collides(w, cur.offset(0, -0.02, 0), smooth, counter)` (`Physics.java:142-143`); block-mode solidity comes from `World.isSolidAt` (`World.java:100-106`, unloaded = solid) via `collidesBlocks`→`cellSolid`→`Blocks.solid` |
| Player per-tick driver | `Player.tick()` (`Player.java:315-478`); the move call: `Physics.MoveResult r = Physics.move(world, aabb(), vx, vy, vz, world.smooth, onGround && !sneak && !flying && stepAssist)` (`:432`) |
| Player AABB | `public Aabb aabb() { return new Aabb(x-0.3, y, z-0.3, x+0.3, y+1.8, z+0.3); }` (`Player.java:151`) |
| Eye height & camera Y | `public double eyeH() { return sneak && !flying ? 1.5 : 1.62; }` (`Player.java:152`) — **no smoothing/damping of eye-Y anywhere (NOT FOUND)**. Camera Y is computed PER FRAME in `Main.main`: `double ey = player.py + (player.y - player.py) * alpha + player.eyeH();` (`Main.java` render-prepare block, ~line 676 of the current file, `player.py→player.y` tick interpolation only); same formula inside `Renderer.render` (`Renderer.java:887-889`). Movement constants: `WALK 0.19 / SPRINT 0.285 / SNEAK 0.07 / FLY 0.55 / SWIM 0.115`, coyote 6, jump buffer 7 (`Player.java:142-143`); jump `JUMP_V 0.42`, `GRAVITY 0.08`, `TERMINAL 3.6` (`Physics.java:22-24`) |
| Smooth-mode player collision | `collidesSmooth(World w, Aabb box, int[] counter)` (`Physics.java:66-77`): 2×3×2 = **12 point samples of `DensityField.density`** — not an AABB-vs-mesh test (B3 below) |

### A6. Mob collision and pathfinding

**Files:** `src/main/java/bf/entity/Mob.java` (304), `src/main/java/bf/entity/MobManager.java`

| What | Evidence |
| --- | --- |
| Per-tick driver | `public void mobTick(World w, double plX, double plY, double plZ, boolean day)` (`Mob.java:197-288`), called from `MobManager` at `:60` (`m.mobTick(w, player.x, player.y, player.z, !night)`) |
| The equivalent collision call | `Physics.MoveResult r = Physics.move(w, aabb(), vx, vy, vz, false, false);` (`Mob.java:269`) — **hardcoded BLOCK-mode collision and NO step assist, even in smooth mode**; obstacle handling is the manual hop: probe `w.isSolidAt` at the front cell and `vy = Physics.JUMP_V` (`Mob.java:259-264`) |
| Pathfinding | **NOT FOUND** — no A*/steering graph. Steering is direct: chase = `yaw = atan2(dx,-dz)` + `moveSpeed`, wander = random `wanderYaw` every 60–180 ticks (`Mob.java:221-247`); despawn radii 72 (110 boss) (`:283-284`) |
| Per-kind constants | HP/speed/damage/xp/poise/knockbackResist per `Kind` in the constructor switch (`Mob.java:78-97`): e.g. HUSK 0.155, GRAZER 0.045, CINDER 0.21, STALKER 0.19, HUSK_KING 0.11, KILN_WARDEN 0.085 …; per-kind AABBs in `aabb()` (`Mob.java:130-152`) |
| Bosses/boxmodel mobs | subclasses (Valkor, GloomStalker, IronColossus, …) reuse `mobTick` physics; mob-render interpolation `snapshotPose/ix/iy/iz/yawAt` (`Mob.java:109-127`) |

### A7. Voxel raycast

**File:** `src/main/java/bf/phys/Raycast.java` (119 lines, class `bf.phys.Raycast`)

| What | Evidence |
| --- | --- |
| DDA method | `public static Hit cast(World w, double ox, double oy, double oz, double dx, double dy, double dz, double maxDist)` (`Raycast.java:39-81`): classic Amanatides–Woo traversal (`tMaxX/Y/Z`, `tDelta`, axis stepping `:71-77`), returns on the first cell with `id > 0 && !Blocks.liquid(id)` (`:60-64`) |
| How the hit face is returned | The **face normal is the axis last stepped**, stored as `nx/ny/nz` during traversal (`:72-76`) and carried in `Hit` (`:14-35`, accessors `x() y() z() nx() ny() nz() id()`); placement code consumes it as `hit.x() + hit.nx()` etc. (`InputController.java:541-543`) |
| Partial blocks | shaped cells hit only if the ray crosses one of `ShapeMesher.worldBoxes(x,y,z,shape)` via the slab test `shapeHit` (`Raycast.java:85-117`) |
| Smooth-mode override | `World.raycastSmooth(ox,oy,oz,dx,dy,dz,maxDist)` (`World.java:781-826`): 0.06 sphere-march + 10-step bisection on `densitySolid`, returns `{hitCell, placeCell}` — Main overrides `input.hit` with it when `world.smooth` (`Main.java:676-684`) and `InputController` calls it again per interaction (`InputController.java:482-489, 536-543`); face = "first distinct cell toward the non-solid side" (`:802-820`) |

### A8. MacroPrefabStamper and CampSystem

**Files:** `src/main/java/bf/world/gen/MacroPrefabStamper.java`, `src/main/java/bf/world/gen/CampSpawner.java`, `src/main/java/bf/world/gen/MacroSiteRegistry.java`, `src/main/java/bf/entity/CampSystem.java`

| What | Evidence |
| --- | --- |
| Prefab entry | `public void stampForChunk(Chunk c)` (`MacroPrefabStamper.java:52-75`) — dispatches `great_sluice_dam / excavator_09 / abyssal_sump_cathedral / crown_tether_drum` (`:60-63`), called from `WorldGen.decorate` after landmarks |
| Where a footprint is claimed | `MacroSiteRegistry.ReservedSite` fields `cx, cz, radius=64, skirt=32, stratum, padY=64` (`MacroSiteRegistry.java:37`); `padY` from json (`MacroSiteRegistry.java:106`: `s.padY = o.has("padY") ? o.get("padY").getAsInt() : 64`), clamped `:186`. Footprint columns are marked `noFeature(c, wx, wz)` (`MacroPrefabStamper.java:116-120`) so trees/flora never punch through |
| Where terrain is flattened/graded | **Macro prefabs:** `put(Chunk, wx, wy, wz, id)` writes chunk-slice cells (`MacroPrefabStamper.java:81-87`); `putForm` also writes the shape word (`:89-95`); `foundation(Chunk, wx, wy, wz, material)` extrudes load-bearing fill **down to solid ground via `gen.heightAt(wx, wz)`** (`:104-114`); the Dam's concrete body spans `baseY = s.padY - 4` … `crestY = s.padY + 30`, R = 64 (`:175-177`). **Camps:** `CampSpawner.stampCamp(MacroSiteRegistry.CampSocket s, int idx, Chunk c)` — `int padY = Math.max(WorldGen.SEA + 2, gen.heightAt(cx, cz));` (`CampSpawner.java:59`), then a **flat graded pad**: `put(c, x, padY, z, d < 6.5 ? INDUSTRIAL_FLOOR_GRATE : COBBLESTONE)` + `foundation(...)` for every column within `s.radius` (`:71-73`), girder ring/turrets/tents all placed at `padY + n` (`:77-101`) |
| CampSystem runtime | `bf/entity/CampSystem.java` — guards/clears tick; pads themselves are stamped by `CampSpawner` (above); camp socket positions come from `MacroSiteRegistry` camp sockets |
| The 1×1×1 assumption | Both stampers write **integer cell columns at one padY**; nothing queries a fractional surface. `foundation` anchors to `gen.heightAt` (the integer alias of `terrainHeight`) — the migration's pinning rules (plan §3.2) must keep `heightAt` returning the integer base while adding the fractional accessor |

### A9. The block list — candidate `"natural": true`

**Source:** `src/main/resources/blocks.json` (170 defs; fields `key, name, solid, opaque, opacity, light, category, hardness, textures, mass, maxHorizontalSupport…`).

`blocks.json` already carries a `category` field; `category == "natural"` has 30
entries, `category == "stone"` 22. **A `"natural": true` flag does NOT exist today**
(NOT FOUND as a field). Candidate list = worldgen-placed, full-cube, renderType 0,
plain-cubic materials (categories `natural` + the generator-placed subset of `stone`),
excluding flora (cross renderType 1), liquids, ores, and any industrial/built/machine
blocks:

```json
// candidate "natural": true list (34 keys)
"grass", "dirt", "sand", "red_sand", "gravel", "clay", "mud", "packed_mud",
"stone", "cobblestone", "mossy_cobble", "smooth_stone", "bedrock",
"deepslate", "tuff", "granite", "diorite", "andesite",
"sandstone", "red_sandstone", "basalt", "blackstone", "calcite", "dripstone_block",
"snow_block", "snow_grass", "podzol", "mycelium", "moss_block",
"ice", "packed_ice", "blue_ice",
"weathered_basalt", "layered_slate"
```

Evidence these are the generator's terrain materials: `WorldGen.generateTerrain`
fills with `stoneOr(y,wx,wz)` variants (`WorldGen.java:284-298`: STONE/GRANITE/DIORITE/ANDESITE),
`applySurface` tops with SAND/GRAVEL/CLAY/RED_SAND/SANDSTONE per biome (`:327+`),
`y<11` → DEEPSLATE/TUFF (`:246-247`), bedrock at `y==0` (`:244`); strata landforms use
`basalt/layered_slate/weathered_basalt` (StrataLayout), snow/ice from biome code, and
mud/podzol from swamp/forest paths. Non-cubic flora (leaves, cactus, corals,
tall_grass, seagrass — category natural but renderType 1/cross) is deliberately
excluded; they stay unit-cubes/plants under the plan.

---

## PART B — Hypotheses, confirmed or refuted with evidence

### B1. "The current non-flat mode samples the height function per chunk without a shared halo, so neighbouring chunks disagree at seams." — **REFUTED (in the literal form); CONFIRMED in the equivalent, deadlier form below.**

The smooth mode does **not** sample `terrainHeight` at all. `SurfaceNets.build`
(`SurfaceNets.java:30-38`) reads the **cell-lattice solidity** through a `BlockView`
(`solid(w,x,y,z)`, `:40-55` → `Mesher.densitySolid`, `Mesher.java:391-396`), and —
when run through the production path — that `BlockView` is a `MeshSnapshot` carrying
the **full 3×3-chunk halo** (`MeshSnapshot.java:52-64`), and cell vertices are
"computed statelessly from world samples, so smooth terrain never seams" (class doc,
`SurfaceNets.java:7-11`). The lattice itself is generated by a continuous, pure
function (`WorldGen.terrainHeight`, `WorldGen.java:118-127`), and the HeadlessTest
gate asserts "height function continuous across chunk borders".

**The CONFIRMED variant:** the *runtime density* used by physics
(`World.DensityField.density` → `w.isSolidAt`, `World.java:836-848`) and the smooth
raycast (`densitySolid`, `:829-831`) is **binary cell solidity**, not the generator's
height function; and the collider runs on the LIVE world while the mesher runs on the
3×3 SNAPSHOT. They are different data, different moments, and different code (see
B3). Additionally `SurfaceNets.cellVerts` keys a per-build `HashMap<Long,int[]>`
(`:16, :131-134`) whose key `(x&0xFFFF)<<48 ^ (z&0xFFFF)<<16 ^ y` (`:132`) aliases
for |x|,|z| > 32767 — harmless in practice, but a latent seam-risk to note.

### B2. "No vertical skirt is emitted where adjacent heights differ, producing holes at cliffs, cave mouths and prefab edges." — **CONFIRMED (for smooth-mode terrain); block mode + liquids already solved it.**

Smooth mode (`SurfaceNets.emit`) only emits quads for edges where the binary
solidity **changes sign along one axis** (`SurfaceNets.java:57-90`). There is no
concept of a "column height" and therefore **no vertical skirt at all**: where a
column of solids meets air laterally the x/z-edge quads do cover the step face, but
(a) the vertex position is the **average of binary edge midpoints** (`cellVertex`,
`:149-172`), i.e. every crossing sits at t=0.5 — a *plateau* staircase, not a slope
matching the visual surface the density isosurface implies; and (b) the isosurface
the **shader/physics** use (`World.DensityField.density`, trilinear ±1,
`World.java:836-848`) cuts **through cell interiors**, so between the meshed
staircase and the density surface there are wedges where geometry is missing or
duplicated — at cliff feet, cave mouths (`y0` clamped `:193`), and around prefab
edges (machines/renderType-3 and shaped cells are **excluded from the density mesh**
(`SurfaceNets.solid`, `:40-55`), leaving exactly "holes at prefab edges" unless the
MesherExtras path emits cubes there, `:221-269`). The known Phase-8 "+Z seam"
(`:76-89` comment) shows the family of these bugs; it was patched for one border
direction only.

**Counter-evidence that the engine already knows the fix:** liquids are meshed
watertight with **shared corner heights + side skirts** (`Mesher.liquidCells`
`Mesher.java:259-343`, corner averaging `:361-378`, side faces with top edges from
shared corners `:300-330`) — the exact pattern plan §3.3 generalises to fractional
terrain.

### B3. "The mesher and the collider compute surface height by different code paths." — **CONFIRMED — three different paths, in fact.**

1. **Mesher (visual surface):** SurfaceNets vertex = average of binary edge
   midpoints at t=0.5 (`SurfaceNets.java:149-172`).
2. **Collider (walkable surface):** `Physics.collidesSmooth` samples
   `DensityField.density` — the **trilinear ±1 interpolation of binary cells** — at
   12 points of the player box (`Physics.java:66-77`); grounded test at −0.02
   (`:142-143`); **step assist and mobs use yet another** binary-cell mode
   (`Physics.tryStep` hardcodes block mode `:166-167`; `Mob.java:269` hardcodes
   `smooth=false`).
3. **Picking surface:** `World.raycastSmooth` sphere-marches the density field with
   bisection (`World.java:781-826`).

The density isosurface sits up to ~0.5 blocks away from the meshed staircase and up
to ~0.5 from the integer cell tops, so the player visibly floats/sinks relative to
the drawn surface — this is the mechanism behind "janky movement" in smooth mode.
In block mode mesher+collider+raycast all agree on integer cells (no bug there).

### B4. "Normals are per-triangle, and light is sampled from a position that can fall in a different cell than the one the surface belongs to." — **PART CONFIRMED / PART REFUTED.**

- **Normals:** REFUTED for smooth mode — normals are **per-vertex** from
  `World.DensityField.grad` (central difference of the trilinear field,
  `World.java:851-859`) written into every vertex (`SurfaceNets.java:174, 201-205`);
  the quad is then wound to match the field normal (`quadForEdge`,
  `SurfaceNets.java:112-122`). CONFIRMED for block mode in a harmless way: cube faces
  carry the 6 axis normals per vertex (`Mesher.java:56-58, 173-176`), i.e. per-face
  constants, not per-triangle.
- **Light sampling:** CONFIRMED. Smooth-mode light is sampled at
  `airCell = floor(p − n*0.7)` and the texture id at `domCell = floor(p + n*0.7)`
  (`SurfaceNets.java:177-198`). With a plateau vertex (t=0.5 crossings) and a normal
  dominated by one axis, **both offsets land in cells the vertex is not on the border
  of** — the sampled sky/block light (and the dominant texture id) can belong to a
  neighbouring column or the interior of the solid, not the cell owning the surface.
  Block mode samples light from the face's **neighbour** cell exactly
  (`Mesher.cube`: `sky = w.getSky(tx, ty, tz)` at the face target, `:157-158`) —
  correct by construction, the pattern to keep.

### B5. "Side-face UVs are not world-Y based, which breaks POM on steep faces." — **CONFIRMED (block mode, latent) and CONFIRMED-AS-WORSE (smooth mode).**

- Block mode writes per-face 0..1 UVs from `FACE_UV` (`Mesher.java:66-72, 173-176`)
  — correct for unit cubes, **not world-Y anchored**. The moment a face is taller or
  shorter than 1.0 (fractional heights!), the tile stretches: a 1.7-high side face
  shows 1.7× squished texels and POM relief is stretched with it. Today nothing
  exposes it (all cube faces are 1.0) — it is the exact seam the migration must fix
  (plan §3.3: world-Y side UVs / triplanar for fractional surfaces).
- Smooth mode: SurfaceNets writes UV **(0, 0)** for every vertex
  (`SurfaceNets.java:201-205`) and the shader switches to **triplanar worldPos
  sampling with POM entirely skipped** (`shaders/chunk.frag`, `uSmoothMode == 1`
  branch: `base = triplanar(vPos, N, uAlbedo, tpn); matTriplanar(...)` — the POM
  block only runs in the else branch, guarded by `uPom > 0.5`, `uSmoothMode` is not
  consulted there). So POM is absent (not broken) on smooth terrain, and the 0,0
  UVs are dead weights in the vertex format.

---

## PART C — Every file that must change for the plan (one line each) + contradictions found

Plan reference: `docs/NONFLAT_TERRAIN_PLAN.md` §2.4/§3 (Option C sidecar + Option A
fractional natural blocks, watertight interval meshing, unified physics).

**Data & persistence (plan §3.1)**
1. `src/main/java/bf/world/Chunk.java` — add the fractional-height word (new lazy sidecar or spare bits of `shapeData` `:40`) + getter/setter + heightmap semantics.
2. `src/main/java/bf/world/save/SaveManager.java` — v7 additive migration (copy `migrateToV5` `:138-152`), `heightsToBytes/FromBytes` (mirror `:398-423`), extend the upsert (`:370-372`), `putMeta("schema_version","7")` (`:291`).
3. `src/main/java/bf/world/World.java` — height accessor bridge (`getHeightAt`/canonical surface query), `setBlock` height handling in the `:144-229` choke point (markDirty/neighbour wake rules).

**Generation & pinning (plan §3.2)**
4. `src/main/java/bf/world/WorldGen.java` — write fractional heights into the sidecar where `generateTerrain` fills columns (`:223-288`); keep `groundHeight/heightAt` integer semantics for pinning consumers.
5. `src/main/java/bf/world/gen/MacroPrefabStamper.java` — pin rules: pad/footprint cells force height = 1.0 (flat pads) — `put/foundation` (`:81-114`) plus pad edges.
6. `src/main/java/bf/world/gen/CampSpawner.java` — same pinning at `padY` columns (`:59, 71-73`).
7. `src/main/java/bf/world/gen/MacroSiteRegistry.java` — padY/terrain-pin metadata if authored fractional grades are wanted (`:37, :106`).
8. `src/main/java/bf/world/gen/StrataLayout.java` + `MacroSiteRegistry.carve` consumers — landform step heights quantize to the fractional granularity (plan §3.2 terrace rules).

**Meshing (plan §3.3)**
9. `src/main/java/bf/world/Mesher.java` — watertight interval meshing in `buildBlock` (`:83-131`): top faces at `y+h`, side faces with world-Y UVs + shared corner heights (pattern already proven in `liquidCells` `:259-343`), skirts at height discontinuities.
10. `src/main/java/bf/world/MeshSnapshot.java` — **must copy the new sidecar** (today it copies blocks/flow/sky/blk/stress only, `:52-64`) — also flag the pre-existing gap that it does NOT copy `shapeData` (see Contradictions).
11. `src/main/java/bf/world/SurfaceNets.java` + `bf/world/ShapeMesher.java` — per plan §3.6: DELETE SurfaceNets smooth mode (and its BlockView branching); ShapeMesher's `worldBoxes`/slope forms become the fractional collision source (`ShapeMesher.worldBoxes`, used by `Physics.cellSolid` `Physics.java:55-63` and `Raycast.shapeHit` `:85-117`).
12. `src/main/java/bf/gfx/VertexFormat.java` — no layout change required (13 floats fit), but CHUNK_UV semantics (world-Y) documented + liquid corner-height convention shared.
13. `src/main/resources/shaders/chunk.vert` / `chunk.frag` — side-face UV world-Y mapping (B5), remove the `uSmoothMode` triplanar branch after deletion; keep POM on fractional top faces (guard `uPom`, `chunk.frag:54-55, 257-268`).
14. `src/main/java/bf/gfx/Renderer.java` — delete the smooth-mode mesh selection (`uploadChunk` `:530-536` is already dead — Part D), keep `uploadBuffers` (`:561-579`); kit/machine path unchanged.

**Physics, locomotion, picking (plan §3.4)**
15. `src/main/java/bf/phys/Physics.java` — `[y, y+h]` AABB collision via the `ShapeMesher.worldBoxes` path (already plumbed for shaped cells, `:40-63`); rework `collidesSmooth` (`:66-77`) or delete it; step assist on fractional tops in `tryStep/obstacleTop` (`:85-170`).
16. `src/main/java/bf/entity/Player.java` — damped camera eye-Y / downhill ground-snap in `tick()` (`:315-478`, move call `:432`); eye height per-frame path in `Main.java:675+` (ey formula) and `Renderer.java:887-889`.
17. `src/main/java/bf/entity/Mob.java` — one shared collision mode (replace the hardcoded `smooth=false` at `:269`); hop probe becomes height-aware (`:259-264`).
18. `src/main/java/bf/phys/Raycast.java` — fractional cell entry test (ray vs `[y, y+h]` slab) inside the DDA loop (`:59-81`); `World.raycastSmooth` deleted with the mode.
19. `src/main/java/bf/Main.java` — remove the `raycastSmooth` override block (`Main.java:676-684`).
20. `src/main/java/bf/game/InputController.java` — remove the `world.smooth` interaction branches (`:482-489` mining, `:536-543` placement), F10 toggle (`:266-268`).

**Lighting / fluids / reservoirs / grid (plan §3.5 — must stay intact)**
21. `src/main/java/bf/world/World.java` — `initLight/bfsSpread` (`:338-421`) and `enqueueRelight` seeds must sample the fractional top cell (today sky beams run per integer column `:340-353`); relight queue mechanics unchanged.
22. `src/main/java/bf/world/FluidSystem.java` — water plane interactions with fractional shores (pour into cells whose `y+h < 1.0`); `getHeadPressure` (`:74-84`) unchanged semantics.
23. `src/main/java/bf/world/SectorDrawdownSystem.java` + `WorldGen` waterPlane — reservoir stage planes vs fractional column heights (`effectiveWaterPlane` `:217-228`).
24. `src/main/java/bf/world/ElectricalSystem.java` — NO change expected (grid cells are pinned full-height); verify `isCellEnergized/isGridLamp` unaffected (they are cell-keyed).
25. `src/main/java/bf/game/LightLaw.java` + `TerritorySystem` + `NightDebtSystem` — NO change expected (cell-keyed BFS); regression by the 608-gate suite.
26. `src/main/java/bf/debug/HeadlessTest.java` — new gates for watertightness/heights; existing 608 must stay green.

**Contradictions in the codebase (things the plan must reconcile):**
- **`MeshSnapshot` omits `shapeData`** (`MeshSnapshot.java:52-64`): the production async mesher reads `shapeAt` through the `BlockView` **default = 0** (`BlockView.java:18-20`), so shaped cells mesh as full cubes off-thread, while `HeadlessTest` shape tests call `Mesher.buildBlock(w, c)` with the **live World** (e.g. `HeadlessTest.java:670, 836, 2517`) where shapes render correctly — **a live test-vs-production divergence today**; the migration MUST carry the new height sidecar in the snapshot or it will repeat this bug at terrain scale.
- **`Physics.tryStep` and `Mob` hardcode block-mode collision** even when `world.smooth` is true (`Physics.java:166-167`, `Mob.java:269`) — one more "surface height by different code paths" instance the unified contract removes.
- **`Renderer.uploadChunk`** (`Renderer.java:530-536`) is the only place that meshes with the live World — and it has **zero callers** (dead) — so ALL production meshing goes through snapshots; the plan's mesh changes must be validated through `ChunkManager.submitMesh`, not just the sync test path.
- **`WorldGen.cornerDensity`** (`WorldGen.java:173-189`) documents a smooth-field API consumed by a `bf.field.DensityField` package that **does not exist** — the plan replaces this dead aspiration with the real sidecar.
- The liquids mesher already implements the target geometry (corner-height skirts) — plan §3.3 should reuse it rather than invent a new convention.

---

## PART D — Dead or conflicting code paths from the current triangle/smooth mode

1. **`bf/world/SurfaceNets.java` (the whole class, 278 lines)** — the triangle/"smooth" mesher: `build` (`:30-38`), `emit` (`:57-90`), `quadForEdge` (`:96-123`), `cellVertex` (`:131-209`), `normalAt` (`:211-218`), `MesherExtras` (`:221-269`). Deletes wholesale under plan §3.6; its watertight ideas live on in `Mesher.liquidCells`.
2. **`SurfaceNets.MesherHeight` (`:272-277`)** — private nested class, **zero references** (dead inside the dead class).
3. **`World.raycastSmooth` + `densitySolid` + `World.DensityField`** (`World.java:781-860`) — smooth-mode picking/physics field; superseded by the unified contract; the ONLY remaining consumers after the F10 branch removal are `Physics.collidesSmooth` and `InputController` smooth branches (below).
4. **`Physics.collidesSmooth`** (`Physics.java:66-77`) — the 12-point density sampler; delete with the mode (keep `collidesBlocks`).
5. **`Chunk.smoothDirty`** (`Chunk.java:47`) — write-only flag: set in `markDirty` (`:147`), cleared in `Renderer.uploadBuffers` (`Renderer.java:577`) and `ChunkManager.markMeshed` (`ChunkManager.java:155`); **nothing ever branches on it** (grep: only those three sites) — dead state.
6. **`Renderer.uploadChunk`** (`Renderer.java:530-536`) — the live-World sync mesh path; **zero callers** (dead). Its `w.smooth ? SurfaceNets.build : Mesher.buildBlock` selection is the last compile-time coupling of the renderer to smooth mode.
7. **`Main.main` smooth plumbing** — `--smooth` CLI arg + `smoothArg` (`Main.java:129, 135`), the `input.hit` override via `raycastSmooth` (`Main.java:687-695`), `renderer.smoothMode = smoothArg` / `world.smooth = smoothArg` (`Main.java:249-250`).
8. **`InputController` F10 terrain-mode toggle + smooth interaction branches** (`InputController.java:266-268` toggle; `:482-489` smooth mining; `:536-543` smooth placement/machine targeting; the `world.smooth` guards at `:536+`).
9. **`Renderer.smoothMode` + shader `uSmoothMode` uniform** — `Renderer.smoothMode` field (`Renderer.java:50`, set at `Main.java:249` and `:358` via F10) feeding `chunk.frag`'s `uSmoothMode` triplanar branch (`shaders/chunk.frag` `uSmoothMode == 1` path, incl. `matTriplanar` + the smooth-gated normal-mix at the end); the uniform is set per frame at `Renderer.java:1404` (`chunkShader.set("uSmoothMode", smoothMode ? 1 : 0)`). The triplanar branch is ONLY reachable in smooth mode — it dies with it (or survives as the fractional-steep-face texturing per plan §3.3 — that is a design decision to sign off).
10. **`WorldGen.cornerDensity` (3- and 4-arg)** (`WorldGen.java:173-189`) — dead smooth-field API, zero callers, doc references the nonexistent `bf.field.DensityField` package.
11. **`SelfTest.smoothChecks(World)`** (`src/main/java/bf/debug/SelfTest.java:29-32`, plus `Main.java` selftest calls `SelfTest.smoothChecks(world)` in the `--selftest` block) — exercises `PhysicsProbe`/`raycastSmooth`; deletes or gets rewritten against the unified mode.
12. **`StructuralSystem` dead `parent` map** — REMOVED in this build's lag fix (was `Map<Long,Long> parent`, write-only, `StructuralSystem.java` old `:239`); listed here for the record since the audit spec asks for dead paths found in the current triangle era (this one predated smooth mode but was in the same subsystem).
13. **`Mesher.faceVisible`'s shape-vs-cube carve-outs** (`Mesher.java:141-146`) — not dead, but note: they exist ONLY to protect shaped/fractional cells from being culled by neighbours; the migration generalises this rule (fractional tops never cull taller neighbours) — keep, don't delete.
14. **Settings/UI surface for terrain mode** — NOT FOUND: no settings.json flag persists smooth mode (it is CLI `--smooth` + F10 runtime only), so there is no settings key to retire — the settings menu itself needs no change for the migration.

---

### Bottom line for the coder

The engine **already contains every primitive the fractional-height migration needs**
(lazy per-`short` sidecar + v5 persistence template, `worldBoxes` sub-block
collision, liquid-style watertight corner skirts, `BlockView` halo snapshots, the
13-float vertex budget), and the smooth/triangle mode is **structurally
unsalvageable** (B1–B5: three disagreeing surface definitions, no skirts, interior
isosurfaces, air-cell light sampling, zero UVs). The single hardest integration risk
is `MeshSnapshot` not carrying cell metadata (it must carry the new height word —
and should be fixed for `shapeData` while we are in there). Everything else is
plumbing around the four pinned choke points: `Chunk.setBlockRaw`-family writes,
`World.setBlock` (`:144-229`), `Mesher.buildBlock` (`:83-131`), and
`Physics.collidesBlocks/cellSolid` (`:40-63`).
