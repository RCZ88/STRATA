package bf.world;

import bf.game.Blocks;
import bf.util.Noise;
import bf.world.Chunk.Stage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** World state: chunk map, lighting engine, fluid simulation. */
public final class World implements BlockView {
    public final Map<Long, Chunk> map = new ConcurrentHashMap<>();
    public long seed;
    public WorldGen gen;
    public double dayTime = 0.25;

    /** Chunk keys whose voxel data changed since the last RT-region upload. */
    public final Set<Long> voxelDirty = ConcurrentHashMap.newKeySet();

    private final ArrayDeque<Long> relightQ = new ArrayDeque<>();
    // ---- Phase 3B: fluid simulation now lives in FluidSystem (deterministic,
    //  same queue semantics); World keeps thin delegates for compatibility ----
    public final FluidSystem fluid = new FluidSystem(this);
    // ---- Phase 3A: event-driven structural integrity (always present; Main attaches the listener) ----
    public final bf.phys.StructuralSystem structural = new bf.phys.StructuralSystem(this);
    // ---- Phase 4: hydroelectric + electrical grid (event-driven, zero idle CPU) ----
    public final ElectricalSystem electrical = new ElectricalSystem(this);
    // ---- Phase 3A: blueprint reconstruction ghosts (listener wired by Main) ----
    public BlueprintGhostManager ghosts = new BlueprintGhostManager(this);
    // ---- Phase 3C: ruin loot pending first player proximity: {x, y, z, itemId, count, claimed} ----
    // G1.3 CONCURRENCY: generation workers append while Main iterates -> COW.
    public final List<long[]> pendingLoot = new java.util.concurrent.CopyOnWriteArrayList<>();
    // ---- Phase 5: Cold Forge Foundry arenas stamped by RuinGenerator:
    //      {centerX, padY, centerZ} - Main raises Valkor when the player closes in ----
    public final List<int[]> foundryCenters = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Phase 5: live foundry arena centers {centerX, padY, centerZ}. */
    public List<int[]> getFoundryCenters() { return foundryCenters; }

    // ---- Phase 8: Iron Colossus forge arenas (blast_hall_04 landmarks) +
    //      per-lore-tablet text keyed by the pendingLoot drop position ----
    public final List<int[]> forgeCenters = new java.util.concurrent.CopyOnWriteArrayList<>();
    public final Map<String, String> pendingLootLore = new ConcurrentHashMap<>();

    /** Phase 8: live colossus forge arena centers {centerX, padY, centerZ}. */
    public List<int[]> getForgeCenters() { return forgeCenters; }

    // ---- Stage C: macro-prefab anchors + camp sockets ----
    // G1.3 CONCURRENCY: the generation workers (strata-gen threads) append to
    // these lists while the main thread iterates them every tick - the plain
    // ArrayLists would throw ConcurrentModificationException mid-gameplay.
    // CopyOnWriteArrayList keeps every existing read/add compatible.
    /** Stage C3: the 3 Great Sluice Dam turbine machine cells {x, y, z} -
     *  repair gameplay increments poi.turbines_repaired through the ledger. */
    public final List<int[]> macroTurbines = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Stage C6: stamped enemy-camp centers {x, y, z, stratum, socketIdx} -
     *  the runtime CampSystem spawns/clears guards per entry. */
    public final List<int[]> campCenters = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** G3.4: stamped camp sentry turret cells {x, y, z, stratum, idx} - the
     *  CampSystem arms/fires them through the electrical grid. */
    public final List<int[]> campTurrets = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** PART 1: apex-boss arenas stamped by landmarks: {bossIdHash, x, y, z}.
     *  Main rises the named boss when the player closes within 26 blocks of
     *  an UNDEFEATED arena. */
    public final List<int[]> bossArenas = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** G5.5b: stamped landmark AABBs (x0, z0, x1, z1) + the spec's 6 m
     *  reservation margin - the flora pass refuses spots inside them. */
    public final List<int[]> landmarkBoxes = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** PART 1: bossIdHash -> boss id string ("ophir", "solis_zero", "valkor_iron_colossus"). */
    public final Map<Integer, String> bossArenaIds = new ConcurrentHashMap<>();
    /** PART 1: defeated arena keys (session-scoped; rides the ledger later). */
    public final Set<Long> defeatedArenas = ConcurrentHashMap.newKeySet();
    // ---- Stage C1: animated sector water drawdown (powered Valve-Station pumps) ----
    public final SectorDrawdownSystem drawdown = new SectorDrawdownSystem(this);
    /** Stage D1: the Night Debt engine + Gloom Tide scheduler (score tiers,
     *  frontier spawn weighting, tide telegraph/wave, the RESIDUAL console
     *  signal). Main wires it in wireStageD(); the ledger is the authority. */
    public final NightDebtSystem nightDebt = new NightDebtSystem(this);

    // ---- G1.3: cross-system locks for the off-thread chunk generation pool.
    //  Workers append camp/foundry/boss sockets (genLock), run initLight
    //  (lightLock, also taken by the main thread's processRelights), wake
    //  generated water (fluidLock, also taken by tickFluid) and consume the
    //  saved-chunk image map (savedChunks monitor). ----
    public final Object genLock = new Object();
    public final Object lightLock = new Object();
    public final Object fluidLock = new Object();

    public World(long seed) {
        this.seed = seed;
        this.gen = new WorldGen(seed);
        rewireGen();
    }

    /** Wires the generator's sub-loaders (ruins, landmarks, macro prefabs,
     *  camp spawner) to this world - constructor, /seed regenerate AND /load
     *  all land here, so a world switch can never silently drop the structure
     *  pipeline (the old regenerate() left ruins/landmarks null: latent bug). */
    public void rewireGen() {
        this.gen.ruins = new bf.world.gen.RuinGenerator(this, this.gen);
        this.gen.landmarks = new bf.world.gen.StructureLoader(this, this.gen);
        this.gen.macroPrefabs = new bf.world.gen.MacroPrefabStamper(this, this.gen);
        this.gen.campSpawner = new bf.world.gen.CampSpawner(this, this.gen);
    }

    // ------------------------------------------------------------------ chunks

    public Chunk chunk(int cx, int cz) { return map.get(Chunk.key(cx, cz)); }

    public Chunk chunkAt(int x, int z) { return map.get(Chunk.key(Math.floorDiv(x, 16), Math.floorDiv(z, 16))); }

    public int getBlock(int x, int y, int z) {
        if (y < 0) return Blocks.BEDROCK;
        if (y >= Chunk.SY) return 0;
        Chunk c = chunkAt(x, z);
        if (c == null || c.stage == Stage.EMPTY) return -1;
        return c.getBlock(x & 15, y, z & 15);
    }

    /** For physics: unloaded space is treated as solid so nothing falls into voids. */
    public boolean isSolidAt(int x, int y, int z) {
        if (y < 0) return true;
        if (y >= Chunk.SY) return false;
        Chunk c = chunkAt(x, z);
        if (c == null || c.stage == Stage.EMPTY) return true;
        return Blocks.solid(c.getBlock(x & 15, y, z & 15));
    }

    public int getSky(int x, int y, int z) {
        if (y < 0) return 0;
        if (y >= Chunk.SY) return 15;
        Chunk c = chunkAt(x, z);
        if (c == null) return 15;
        return c.getSky(x & 15, y, z & 15);
    }

    public int getBlk(int x, int y, int z) {
        if (y < 0 || y >= Chunk.SY) return 0;
        Chunk c = chunkAt(x, z);
        if (c == null) return 0;
        return c.getBlk(x & 15, y, z & 15);
    }

    /** Phase 3A: cached structural stress ratio for the mesher + visor shader. */
    @Override
    public float stressAt(int x, int y, int z) {
        if (y < 0 || y >= Chunk.SY) return 0f;
        Chunk c = chunkAt(x, z);
        if (c == null) return 0f;
        return (c.stress[Chunk.idx(x & 15, y, z & 15)] & 0xFF) / 255f;
    }

    /** Phase 4: cached electrical load ratio for the current visor + machine glow. */
    @Override
    public float powerAt(int x, int y, int z) {
        return electrical.powerAt(x, y, z);
    }

    /** Loaded and staged (not EMPTY)? */
    public boolean isLoaded(int x, int z) {
        Chunk c = chunkAt(x, z);
        return c != null && c.stage != Stage.EMPTY;
    }

    public void setBlock(int x, int y, int z, int id, boolean markGpu) {
        if (y < 0 || y >= Chunk.SY) return;
        Chunk c = chunkAt(x, z);
        if (c == null) return;
        int lx = x & 15, lz = z & 15;
        int prev = c.getBlock(lx, y, lz);
        if (prev == id) return;
        c.setBlockRaw(lx, y, lz, id);
        // freshly placed liquid is a full source (flow 8). Without this the
        // fluid sim sees level 0, concludes it is un-fed and deletes the
        // block on its next tick - "placed water instantly vanishes"
        if (Blocks.liquid(id)) c.setFlow(lx, y, lz, 8);
        // Phase 9: replacing a cell clears its non-cube shape word (the new
        // block starts as a plain cube; the chisel re-shapes it on demand)
        if (id == 0 || c.shapeData != null) c.setShape(lx, y, lz, 0);

        // ---- Wave 1 (nonflat terrain) Two-World mutation rules ----
        // Air: clear both sidecars at the cell so a mined fractional column
        // leaves no stale shape/height word behind.
        if (id == 0) {
            c.setShape(lx, y, lz, 0);
            c.setFracRaw(lx, y, lz, (byte) 0);
        }
        // Rigid solid: the cell itself is a full cube (clear its height word)
        // and any fractional Class N column below is promoted + pinned to
        // 8/8 so the two worlds can never disagree under a rigid block.
        // Liquids are excluded - water must be free to sit OVER fractional
        // cells (shoreline coupling) instead of flattening them.
        else if (Blocks.solid(id) && Blocks.isRigid(id)) {
            c.setFracRaw(lx, y, lz, (byte) 0);
            if (y > 0) promoteBelow(c, x, y, z, lx, lz, markGpu);
        }
        // Class S (surface-attached flora/decor): no promotion, no height
        // write - flora floats at the fractional surface by design.

        // heightmap
        int hIdx = (lz << 4) | lx;
        if (id != 0 && y + 1 > c.height[hIdx]) c.height[hIdx] = y + 1;
        else if (id == 0 && c.height[hIdx] == y + 1) c.computeHeight(lx, lz);

        // remesh this chunk + neighbors near borders
        c.markDirty();
        if (markGpu) voxelDirty.add(Chunk.key(c.cx, c.cz));
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                boolean border = (lx <= 1 && dx == -1) || (lx >= 14 && dx == 1)
                        || (lz <= 1 && dz == -1) || (lz >= 14 && dz == 1);
                if (!border) continue;
                Chunk n = chunk(c.cx + dx, c.cz + dz);
                if (n != null) {
                    n.markDirty();
                    if (markGpu) voxelDirty.add(Chunk.key(c.cx + dx, c.cz + dz));
                }
            }

        // relight locally (this cell + its 6 neighbors as seeds)
        enqueueRelight(x, y, z);
        enqueueRelight(x + 1, y, z); enqueueRelight(x - 1, y, z);
        enqueueRelight(x, y + 1, z); enqueueRelight(x, y - 1, z);
        enqueueRelight(x, y, z + 1); enqueueRelight(x, y, z - 1);

        // wake up fluids around the change (Phase 9: 6 orthogonal + 4 diagonal
        // through FluidSystem.wake - the old 6-only wake missed diagonal paths)
        fluid.wake(x, y, z);

        // Phase 3A: the edit changes structural support around this cell - the
        // StructuralSystem revalidates the bounded subgraph on its next tick
        enqueueStructural(x, y, z);
        enqueueStructural(x + 1, y, z); enqueueStructural(x - 1, y, z);
        enqueueStructural(x, y + 1, z); enqueueStructural(x, y - 1, z);
        enqueueStructural(x, y, z + 1); enqueueStructural(x, y, z - 1);
        enqueueStructural(x, y + 2, z);

        // Phase 4: a machine/conduit change re-solves the local grid; a fluid
        // change adjacent to a grid cell wakes the turbine head column too
        if (electrical.isGridBlock(id) || electrical.isGridBlock(prev)) {
            electrical.enqueueSeed(x, y, z);
            electrical.enqueueSeed(x, y + 1, z);   // the column above feeds turbines
        } else {
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}}) {
                if (electrical.isGridBlock(getBlock(x + d[0], y + d[1], z + d[2]))) {
                    electrical.enqueueSeed(x + d[0], y + d[1], z + d[2]);
                    break;
                }
            }
        }

        // gravity: the blocks around a change may have lost their support
        // (sand columns, tree trunks, torches, leaves). Sand/logs use short
        // delays, leaves a long staggered one so decay feels organic.
        scheduleSupportCheck(x, y + 1, z, 2);
        scheduleSupportCheck(x, y - 1, z, 2);
        scheduleSupportCheck(x + 1, y, z, 2);
        scheduleSupportCheck(x - 1, y, z, 2);
        scheduleSupportCheck(x, y, z + 1, 3);
        scheduleSupportCheck(x, y, z - 1, 3);
        for (int dx = -2; dx <= 2; dx += 2)
            for (int dy = -1; dy <= 2; dy += 1)
                for (int dz = -2; dz <= 2; dz += 2) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    if (isLeaf(getBlock(x + dx, y + dy, z + dz)))
                        scheduleSupportCheck(x + dx, y + dy, z + dz, 25 + (int) (Math.abs(hash2(x + dx, z + dz)) * 40));
                }
    }

    /** Wave 1 Two-World rule: promotes the fractional Class N cell at
     *  (x, y-1, z) to a pinned full 8/8 column. Returns true when a
     *  promotion actually happened (chunk + border neighbors remeshed). */
    private boolean promoteBelow(Chunk c, int x, int y, int z, int lx, int lz, boolean markGpu) {
        if (y <= 0) return false;
        int below = c.getBlock(lx, y - 1, lz);
        if (below <= 0 || !Blocks.isNatural(below)) return false;
        if (c.getFracSteps(lx, y - 1, lz) >= 8) return false;
        c.setFracSteps(lx, y - 1, lz, 8, true);
        c.markDirty();
        if (markGpu) voxelDirty.add(Chunk.key(c.cx, c.cz));
        // the promoted column may sit on a chunk border: its new full height
        // changes the neighbor chunk's face culling, so wake the borders
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                boolean border = (lx <= 1 && dx == -1) || (lx >= 14 && dx == 1)
                        || (lz <= 1 && dz == -1) || (lz >= 14 && dz == 1);
                if (!border) continue;
                Chunk n = chunk(c.cx + dx, c.cz + dz);
                if (n != null) {
                    n.markDirty();
                    if (markGpu) voxelDirty.add(Chunk.key(c.cx + dx, c.cz + dz));
                }
            }
        return true;
    }

    public void regenerate(long ns) {
        map.clear();
        seed = ns;
        gen = new WorldGen(ns);
        rewireGen();
        relightQ.clear();
        fluid.reset();
        voxelDirty.clear();
        gravQ.clear();
        gravScheduled.clear();
        events.clear();
        foundryCenters.clear();
        forgeCenters.clear();
        macroTurbines.clear();
        campCenters.clear();
        campTurrets.clear();
        pendingLoot.clear();
        pendingLootLore.clear();
        savedChunks = null;
        savedExtras = null;
    }

    // ------------------------------------------------------------------ save-database restore

    /**
     * STRATA save system: chunk images loaded from the local SQLite database,
     * keyed by Chunk.key(cx,cz) -> raw payload (blocks, flow, biome).
     * Main fills this once at startup (after loadChunks(seed)); ChunkManager
     * consumes entries as chunks stream in. Null = no save to restore.
     */
    public Map<Long, byte[]> savedChunks;

    /** Phase 3D: per-chunk playerPlaced + ghost records restored from the v3 DB.
     *  ChunkManager consumes entries as chunks stream in. Null = none. */
    public Map<Long, bf.world.save.SaveManager.ChunkExtras> savedExtras;

    /**
     * Overlays a saved chunk image onto a freshly terrain-generated chunk:
     * player/physics edits (blocks + liquid flow levels + biomes) replace the
     * generated terrain, and the chunk skips decorate() (decoration is worldgen;
     * the saved image is already the final block state). Lighting is recomputed
     * from the restored blocks by the normal LIT stage.
     */
    public void applySavedImage(Chunk c, byte[] raw) {
        if (raw == null || raw.length != Chunk.SX * Chunk.SY * Chunk.SZ * 2 + Chunk.SX * Chunk.SZ) return;
        int blocksBytes = Chunk.SX * Chunk.SY * Chunk.SZ;
        System.arraycopy(raw, 0, c.blocks, 0, blocksBytes);
        System.arraycopy(raw, blocksBytes, c.flow, 0, blocksBytes);
        System.arraycopy(raw, blocksBytes * 2, c.biome, 0, Chunk.SX * Chunk.SZ);
        // Wave 1: the saved image REPLACES the generated terrain - any
        // fractional heights generateTerrain stamped are stale. The v7 extras
        // restore (createChunk) re-applies the authoritative height word
        // right after this call.
        c.fracHeight = null;
        // heightmap + light recompute from the restored blocks
        for (int lx = 0; lx < 16; lx++)
            for (int lz = 0; lz < 16; lz++)
                c.computeHeight(lx, lz);
        c.stage = Stage.DECORATED;   // skip decorate(): the save IS the decorated state
        c.modified = true;           // keep tracking edits on top of the restored state
        // border-active restored water resumes flowing (same rule as fresh generation)
        wakeGeneratedWater(c, true);
    }

    public void enqueueRelight(int x, int y, int z) {
        if (y < 0 || y >= Chunk.SY || !isLoaded(x, z)) return;
        // G2 FIX (live-run finding): the async gen workers enqueue relights
        // while the render thread drains the queue in processRelights - an
        // unsynchronized ArrayDeque add/clear racing poll() corrupts the
        // circular buffer and delivers null mid-loop (frame-crash NPE spam).
        synchronized (lightLock) {
            relightQ.add(pack(x, y, z));
            if (relightQ.size() > 200_000) relightQ.clear();
        }
    }

    /** Stage D1 LIGHT LAW: the effective blocklight emission of a cell.
     *  Static {@code Blocks.light(id)} for every block EXCEPT grid-fed lamps
     *  (floodlight_tower / arc_brazier, identified by ElectricalSystem's
     *  12-15 band): those emit their full authored 12-15 only while the grid
     *  energizes the cell, and 0 while dark (unpowered grid lamps drop to 0).
     *  Unpowered player lights are authored <= 7 in blocks.json - they see,
     *  they never suppress gloom_lurker spawns. Structure emitters (IDs
     *  153-163) are untouched by decree. All light-BFS paths (initLight +
     *  the incremental relight) resolve emission through this single method. */
    public int emission(int id, int x, int y, int z) {
        int em = Blocks.light(id);
        if (em >= 12 && electrical.isGridLamp(id))
            return electrical.isCellEnergized(x, y, z) ? em : 0;
        return em;
    }

    /** Border-seam relight: gradient cells always; open-sky (15) cells every 4th row
     *  just to reconcile seams - enqueuing every row flooded the relight queue. */
    private void enqueueRelightIfLit(int wx, int y, int wz, Chunk c, int lx, int lz, int ly) {
        if (y < 0 || y >= Chunk.SY) return;
        int idx = Chunk.idx(lx, ly, lz);
        int sky = c.skyLight[idx] & 0xFF, blk = c.blockLight[idx] & 0xFF;
        if (sky < 15 || blk > 0) { enqueueRelight(wx, y, wz); return; }
        if (sky == 15 && y % 4 == 0) enqueueRelight(wx, y, wz);
    }

    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static int unpackX(long p) { return (int) (p >> 38); }
    // Phase 9 ROOT-CAUSE FIX: the old `<< 26 >> 26` chain extracted a 6-BIT
    // signed field, so ANY coordinate with |x| >= 32 decoded to garbage
    // (x=51 -> -13). Every queued fluid wake / gravity check / relight seed
    // outside a 32-block strip was delivered to the WRONG CELL - the live
    // "water never flows" + unreliable distant block-light bugs. The plain
    // cast already sign-extends the 26-bit field through the arithmetic >>.
    public static int unpackY(long p) { return (int) (p & 0xFFF); }
    public static int unpackZ(long p) { return (int) (p << 26 >> 38); }

    // ------------------------------------------------------------------ lighting

    /** One-time light bake for a freshly generated chunk. G1.3: may run on a
     *  strata-gen worker - the caller must hold {@link #lightLock} (the BFS
     * itself writes only this chunk; the seam-reconcile seeds push the shared
     * relight queue which the main thread also drains under the same lock). */
    public void initLight(Chunk c) {
        // vertical sky beams
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int cur = 15;
                for (int y = Chunk.SY - 1; y >= 0; y--) {
                    int id = c.getBlock(lx, y, lz);
                    int op = Blocks.opacity(id);
                    int beam = cur;
                    if (op >= 15) cur = 0;
                    else if (!(cur == 15 && op == 0)) cur = Math.max(0, cur - Math.max(1, op));
                    // Wave 3: a fractional natural surface does not block sky
                    // light for ITSELF - the cell carrying the 1/8..7/8 terrain
                    // top stays fully sky-lit so the mesher lights the visible
                    // top face at 15 (the cells below attenuate as usual).
                    boolean fracSurface = id > 0 && Blocks.isNatural(id) && c.getFracSteps(lx, y, lz) < 8;
                    c.setSky(lx, y, lz, fracSurface && beam == 15 ? 15 : cur);
                    if (cur == 0 && Blocks.opaque(id)) {
                        // everything below stays 0 until BFS reaches it
                    }
                }
            }
        }
        // block light sources
        List<long[]> skySeeds = new ArrayList<>();
        for (int lx = 0; lx < 16; lx++)
            for (int lz = 0; lz < 16; lz++)
                for (int y = 0; y < Chunk.SY; y++) {
                    int idx = Chunk.idx(lx, y, lz);
                    int em = emission(c.blocks[idx] & 0xFF, c.cx * 16 + lx, y, c.cz * 16 + lz);
                    if (em > 0) c.setBlk(lx, y, lz, em);
                    if (c.skyLight[idx] != 0) skySeeds.add(new long[]{pack(c.cx * 16 + lx, y, c.cz * 16 + lz)});
                }
        // in-chunk BFS for both channels
        bfsSpread(c, true, skySeeds);
        List<long[]> blkSeeds = new ArrayList<>();
        for (int lx = 0; lx < 16; lx++)
            for (int lz = 0; lz < 16; lz++)
                for (int y = 0; y < Chunk.SY; y++)
                    if ((c.blockLight[Chunk.idx(lx, y, lz)] & 0xFF) > 0)
                        blkSeeds.add(new long[]{pack(c.cx * 16 + lx, y, c.cz * 16 + lz)});
        bfsSpread(c, false, blkSeeds);

        // cross-chunk continuity: enqueue both border planes, but ONLY cells that
        // actually carry a light gradient. For open-sky borders (sky=15 everywhere,
        // no block light) there is nothing to reconcile - enqueueing them flooded
        // the relight queue (2000+ per chunk), which then cascaded markDirty into
        // constant chunk remeshing and tanked the FPS.
        int bx = c.cx * 16, bz = c.cz * 16;
        for (int i = 0; i < 16; i++) {
            for (int y = 0; y < Chunk.SY; y += 2) {
                enqueueRelightIfLit(bx, y, bz + i, c, 0, i, y);
                enqueueRelightIfLit(bx + 15, y, bz + i, c, 15, i, y);
                enqueueRelightIfLit(bx + i, y, bz, c, i, 0, y);
                enqueueRelightIfLit(bx + i, y, bz + 15, c, i, 15, y);
            }
        }
        c.lightDirty = false;
        c.stage = Stage.LIT;
        c.markDirty();
    }

    /** BFS spread inside one chunk from seed positions (used by initLight). */
    private void bfsSpread(Chunk c, boolean sky, List<long[]> seeds) {
        ArrayDeque<long[]> q = new ArrayDeque<>(seeds);
        while (!q.isEmpty()) {
            long[] e = q.poll();
            int x = World.unpackX(e[0]), y = World.unpackY(e[0]), z = World.unpackZ(e[0]);
            int lx = x - c.cx * 16, lz = z - c.cz * 16;
            if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
            int cur = sky ? c.getSky(lx, y, lz) : c.getBlk(lx, y, lz);
            if (cur <= 0) continue;
            for (int d = 0; d < 6; d++) {
                int nx = lx + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
                int nz = lz + (d == 4 ? 1 : d == 5 ? -1 : 0);
                if (nx < 0 || nx > 15 || nz < 0 || nz > 15 || ny < 0 || ny >= Chunk.SY) continue;
                int nb = c.blocks[Chunk.idx(nx, ny, nz)] & 0xFF;
                if (Blocks.opaque(nb)) continue;
                int step = Math.max(1, Blocks.opacity(nb));
                boolean beamDown = sky && d == 3 && cur == 15 && step == 1;
                int nv = beamDown ? 15 : cur - step;
                int old = sky ? c.getSky(nx, ny, nz) : c.getBlk(nx, ny, nz);
                if (nv > old) {
                    if (sky) c.setSky(nx, ny, nz, nv); else c.setBlk(nx, ny, nz, nv);
                    q.add(new long[]{pack(c.cx * 16 + nx, ny, c.cz * 16 + nz)});
                }
            }
        }
    }

    /** Incremental relight: processes up to `quads * 512` cell updates per call. */
    /** LAG FIX telemetry: pending relight backlog size. */
    public int relightQueueSize() { synchronized (lightLock) { return relightQ.size(); } }

    public void processRelights(int quads) {
        synchronized (lightLock) {
            int budget = quads * 512;
            while (budget-- > 0 && !relightQ.isEmpty()) {
                Long boxed = relightQ.poll();
                if (boxed == null) break;   // defensive: never unbox a drained slot
                long p = boxed;
                int x = unpackX(p), y = unpackY(p), z = unpackZ(p);
                if (y < 0 || y >= Chunk.SY || !isLoaded(x, z)) continue;
                relightCell(x, y, z);
            }
        }
    }

    private void relightCell(int x, int y, int z) {
        relightChannel(x, y, z, true);
        relightChannel(x, y, z, false);
    }

    private void relightChannel(int x, int y, int z, boolean sky) {
        Chunk c0 = chunkAt(x, z);
        if (c0 == null) return;
        int lx = x & 15, lz = z & 15;
        int old = sky ? c0.getSky(lx, y, lz) : c0.getBlk(lx, y, lz);
        int id0 = c0.getBlock(lx, y, lz);

        // FAST PATH: derive the value this cell SHOULD have from its neighbors and
        // its own emission. If it already matches, the remove/re-add BFS below would
        // cascade through hundreds of cells and markDirty whole chunks just to
        // restore the exact same light - skip it. This is what made queued seam
        // relights cost milliseconds each and tanked the tick loop.
        int selfStep = Math.max(1, Blocks.opacity(id0));
        int want = sky ? 0 : emission(id0, x, y, z);
        if (y + 1 < Chunk.SY) {
            int above = sky ? getSky(x, y + 1, z) : 0;
            want = Math.max(want, (sky && above == 15 && selfStep == 1) ? 15 : above - selfStep);
        }
        if (y - 1 >= 0) want = Math.max(want, (sky ? getSky(x, y - 1, z) : getBlk(x, y - 1, z)) - selfStep);
        // horizontal neighbors: unloaded chunks contribute nothing (same rule as the
        // BFS below), otherwise the frontier would get phantom light from getSky's
        // "unloaded = 15" default
        if (isLoaded(x + 1, z)) want = Math.max(want, (sky ? getSky(x + 1, y, z) : getBlk(x + 1, y, z)) - selfStep);
        if (isLoaded(x - 1, z)) want = Math.max(want, (sky ? getSky(x - 1, y, z) : getBlk(x - 1, y, z)) - selfStep);
        if (isLoaded(x, z + 1)) want = Math.max(want, (sky ? getSky(x, y, z + 1) : getBlk(x, y, z + 1)) - selfStep);
        if (isLoaded(x, z - 1)) want = Math.max(want, (sky ? getSky(x, y, z - 1) : getBlk(x, y, z - 1)) - selfStep);
        want = Math.clamp(want, 0, 15);
        if (want == old) return;

        ArrayDeque<long[]> removeQ = new ArrayDeque<>();
        ArrayDeque<long[]> addQ = new ArrayDeque<>();
        removeQ.add(new long[]{pack(x, y, z), old});
        if (sky) c0.setSky(lx, y, lz, 0); else c0.setBlk(lx, y, lz, 0);

        // removal pass
        while (!removeQ.isEmpty()) {
            long[] e = removeQ.poll();
            int px = unpackX(e[0]), py = unpackY(e[0]), pz = unpackZ(e[0]);
            int v = (int) e[1];
            for (int d = 0; d < 6; d++) {
                int nx = px + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int ny = py + (d == 2 ? 1 : d == 3 ? -1 : 0);
                int nz = pz + (d == 4 ? 1 : d == 5 ? -1 : 0);
                Chunk nc = chunkAt(nx, nz);
                if (nc == null || ny < 0 || ny >= Chunk.SY) continue;
                int nlx = nx & 15, nlz = nz & 15;
                int nv = sky ? nc.getSky(nlx, ny, nlz) : nc.getBlk(nlx, ny, nlz);
                if (nv == 0) continue;
                boolean beamDown = sky && d == 3 && v == 15 && nv == 15;
                if (nv < v || beamDown) {
                    if (sky) nc.setSky(nlx, ny, nlz, 0); else nc.setBlk(nlx, ny, nlz, 0);
                    removeQ.add(new long[]{pack(nx, ny, nz), nv});
                    nc.markDirty();
                } else {
                    addQ.add(new long[]{pack(nx, ny, nz)});
                }
            }
        }
        // re-add sources at the removed cell
        int em = sky ? 0 : emission(id0, x, y, z);
        if (em > 0) {
            if (sky) c0.setSky(lx, y, lz, em); else c0.setBlk(lx, y, lz, em);
            addQ.add(new long[]{pack(x, y, z)});
        }
        // propagation pass
        while (!addQ.isEmpty()) {
            long[] e = addQ.poll();
            int px = unpackX(e[0]), py = unpackY(e[0]), pz = unpackZ(e[0]);
            Chunk pc = chunkAt(px, pz);
            if (pc == null || py < 0 || py >= Chunk.SY) continue;
            int plx = px & 15, plz = pz & 15;
            int pv = sky ? pc.getSky(plx, py, plz) : pc.getBlk(plx, py, plz);
            if (pv <= 0) continue;
            for (int d = 0; d < 6; d++) {
                int nx = px + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int ny = py + (d == 2 ? 1 : d == 3 ? -1 : 0);
                int nz = pz + (d == 4 ? 1 : d == 5 ? -1 : 0);
                Chunk nc = chunkAt(nx, nz);
                if (nc == null || ny < 0 || ny >= Chunk.SY) continue;
                int nb = nc.getBlock(nx & 15, ny, nz & 15);
                if (Blocks.opaque(nb)) continue;
                int step = Math.max(1, Blocks.opacity(nb));
                boolean beamDown = sky && d == 3 && pv == 15 && step == 1;
                int nv = beamDown ? 15 : pv - step;
                int nlx = nx & 15, nlz = nz & 15;
                int oldV = sky ? nc.getSky(nlx, ny, nlz) : nc.getBlk(nlx, ny, nlz);
                if (nv > oldV) {
                    if (sky) nc.setSky(nlx, ny, nlz, nv); else nc.setBlk(nlx, ny, nlz, nv);
                    nc.markDirty();
                    addQ.add(new long[]{pack(nx, ny, nz)});
                }
            }
        }
    }

    // ------------------------------------------------------------------ fluids (Phase 3B: delegates to FluidSystem)

    public void scheduleFluid(int x, int y, int z, int delay) { fluid.scheduleFluid(x, y, z, delay); }

    /** Runs once per game tick (20 TPS). Water spreads every 5 ticks, lava 14. */
    public void tickFluid() { synchronized (fluidLock) { fluid.tick(); } }

    /** Phase 3B: hydrostatic head pressure (1..32) for turbines + F3 telemetry. */
    public int getHeadPressure(int x, int y, int z) { return fluid.getHeadPressure(x, y, z); }

    /** Phase 3A hook: StructuralSystem intake (always available). */
    public void enqueueStructural(int x, int y, int z) {
        structural.enqueue(x, y, z);
    }

    public int getFlowAt(int x, int y, int z) {
        Chunk c = chunkAt(x, z);
        if (c == null) return 0;
        return c.getFlow(x & 15, y, z & 15);
    }

    /** Phase 9: non-cube shape word of a world cell (0 = plain cube). */
    @Override
    public int shapeAt(int x, int y, int z) {
        if (y < 0 || y >= Chunk.SY) return 0;
        Chunk c = chunkAt(x, z);
        if (c == null) return 0;
        return c.getShape(x & 15, y, z & 15);
    }

    /** Wave 1: fractional column height in 1/8 m steps (8 = full/untracked).
     *  Unknown chunks read as full so meshing against unloaded space never
     *  invents fractional geometry. */
    @Override
    public int fracStepsAt(int x, int y, int z) {
        if (y < 0 || y >= Chunk.SY) return 8;
        Chunk c = chunkAt(x, z);
        if (c == null) return 8;
        return c.getFracSteps(x & 15, y, z & 15);
    }

    /** Wave 1: canonical top surface of a cell in world Y units. */
    @Override
    public float surfaceTopAt(int x, int y, int z) {
        return y + fracStepsAt(x, y, z) / 8.0f;
    }

    /** Wave 1: raw fractional-height byte of a world cell (0 = full). */
    public byte fracRawAt(int x, int y, int z) {
        if (y < 0 || y >= Chunk.SY) return 0;
        Chunk c = chunkAt(x, z);
        if (c == null) return 0;
        return c.getFracRaw(x & 15, y, z & 15);
    }

    /** Wave 1 (Two-World canonical geometry): the world-space boxes a solid cell
     *  occupies. Air/liquid/non-solid -> empty; shaped -> ShapeMesher.worldBoxes;
     *  Class N fractional (steps < 8) -> one squat box [y, y+steps/8];
     *  everything else -> the full unit cube. Mesher, physics and raycast all
     *  agree through this one query. */
    public bf.phys.Aabb[] cellBoxes(int x, int y, int z) {
        int id = getBlock(x, y, z);
        if (id <= 0 || !Blocks.solid(id)) return EMPTY_BOXES;
        int shape = shapeAt(x, y, z);
        if (shape != 0) {
            List<bf.phys.Aabb> out = ShapeMesher.worldBoxes(x, y, z, shape);
            return out.toArray(new bf.phys.Aabb[0]);
        }
        int steps = fracStepsAt(x, y, z);
        if (steps < 8 && Blocks.isNatural(id)) {
            float h = steps / 8.0f;
            return new bf.phys.Aabb[]{new bf.phys.Aabb(x, y, z, x + 1, y + h, z + 1)};
        }
        return new bf.phys.Aabb[]{bf.phys.Aabb.block(x, y, z)};
    }

    private static final bf.phys.Aabb[] EMPTY_BOXES = new bf.phys.Aabb[0];

    /** Wave 1: writes the fractional-height word of a world cell (remesh +
     *  save-dirty like setShape). */
    public void setFrac(int x, int y, int z, int steps, boolean pinned) {
        Chunk c = chunkAt(x, z);
        if (c == null) return;
        c.setFracSteps(x & 15, y, z & 15, steps, pinned);
        c.markDirty();
        voxelDirty.add(Chunk.key(c.cx, c.cz));
    }

    /** Phase 9: writes the shape/orientation word of a world cell and remeshes. */
    public void setShape(int x, int y, int z, int shape) {
        Chunk c = chunkAt(x, z);
        if (c == null) return;
        c.setShape(x & 15, y, z & 15, shape);
        c.markDirty();
        voxelDirty.add(Chunk.key(c.cx, c.cz));
    }

    // ------------------------------------------------------------------ generated water wake-up

    /**
     * STRATA Phase 1B: EDGE-AWARE generated water scheduling.
     *
     * World-generated oceans/lakes/rivers are STATIC by construction: their cells
     * are full sources resting on solid ground. Bulk-enqueueing every generated
     * liquid voxel on chunk load (the naive approach) floods the fluid queue with
     * hundreds of thousands of no-op updates and chokes the tick budget. Instead,
     * ONLY liquid cells that border at least one open air block or a lower-level
     * liquid cell are enqueued (with a small hash-staggered delay so freshly loaded
     * terrain doesn't dump a synchronized burst into one tick). Everything else
     * stays dormant until a player edit wakes it through setBlock().
     *
     * Called when a chunk is decorated (and for the border strips of its loaded
     * neighbors, so a river continues flowing the moment the chunk next door
     * streams in). Also used when chunks are restored from the save database.
     */
    /** Phase 3B: delegates to FluidSystem (edge-aware generated water wake-up). */
    public void wakeGeneratedWater(Chunk c, boolean includeNeighbors) {
        synchronized (fluidLock) { fluid.wakeGeneratedWater(c, includeNeighbors); }
    }

    private static final int[][] DIRS6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    // ------------------------------------------------------------------ gravity

    /** Client-side effect events drained by Main: {x, y, z, type} type 0 = landing dust,
     *  1 = leaf poof, 2 = torch/flora pop. */
    public final ArrayDeque<int[]> events = new ArrayDeque<>();

    private final PriorityQueue<long[]> gravQ = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
    private final Set<Long> gravScheduled = new HashSet<>();
    private long gravTick;

    public static boolean isSand(int id) { return id == Blocks.SAND || id == Blocks.RED_SAND || id == Blocks.GRAVEL; }

    public static boolean isLog(int id) {
        return id == Blocks.LOG || id == Blocks.BIRCH_LOG || id == Blocks.SPRUCE_LOG
                || id == Blocks.ACACIA_LOG || id == Blocks.CHERRY_LOG;
    }

    public static boolean isLeaf(int id) {
        return id == Blocks.LEAVES || id == Blocks.BIRCH_LEAVES || id == Blocks.SPRUCE_LEAVES
                || id == Blocks.ACACIA_LEAVES || id == Blocks.CHERRY_LEAVES;
    }

    private static boolean popsOff(int id) {
        return id == Blocks.TORCH || id == Blocks.TALL_GRASS || id == Blocks.POPPY
                || id == Blocks.DANDELION || id == Blocks.BLUE_ORCHID || id == Blocks.FERN
                || id == Blocks.DEAD_BUSH || id == Blocks.WHEAT || id == Blocks.MUSHROOM_RED
                || id == Blocks.MUSHROOM_BROWN || id == Blocks.SUGAR_CANE;
    }

    static double hash2(int x, int z) {
        long h = (long) x * 0x9E3779B97F4A7C15L ^ (long) z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33;
        return ((h >>> 40) & 0xFFFFFF) / 16777215.0;
    }

    public void scheduleSupportCheck(int x, int y, int z, int delay) {
        if (y < 0 || y >= Chunk.SY || !isLoaded(x, z)) return;
        long p = pack(x, y, z);
        if (gravScheduled.contains(p)) return;
        gravScheduled.add(p);
        gravQ.add(new long[]{gravTick + delay, p});
    }

    /** Runs once per game tick: sand falls, unsupported trunks topple, leaves decay. */
    public void tickGravity() {
        gravTick++;
        int budget = 400;
        while (budget-- > 0 && !gravQ.isEmpty() && gravQ.peek()[0] <= gravTick) {
            long[] e = gravQ.poll();
            gravScheduled.remove(e[1]);
            updateSupport(unpackX(e[1]), unpackY(e[1]), unpackZ(e[1]));
        }
    }

    private void updateSupport(int x, int y, int z) {
        int id = getBlock(x, y, z);
        if (id <= 0) return;
        if (isSand(id)) { tryFall(x, y, z, id); return; }
        if (isLog(id)) { if (!logSupported(x, y, z)) crumbleLog(x, y, z); return; }
        if (isLeaf(id)) { if (!logNearby(x, y, z, 4)) decayLeaf(x, y, z); return; }
        if (popsOff(id)) {
            int below = getBlock(x, y - 1, z);
            if (below == 0 || below == Blocks.WATER) popBlock(x, y, z);
        }
    }

    /** Can a falling block enter this cell? (air, water, soft flora) */
    private static boolean fallPassable(int b) {
        return b == 0 || (b > 0 && Blocks.replaceable(b) && !Blocks.solid(b));
    }

    /** A log stands if the cell below is solid ground or a sibling log, or a
     *  sibling log holds it horizontally (branch junction). */
    private boolean logSupported(int x, int y, int z) {
        int below = getBlock(x, y - 1, z);
        if (isLog(below)) return true;
        if (below > 0 && Blocks.solid(below) && !isLeaf(below) && below != Blocks.SNOW_BLOCK) return true;
        if (isLog(getBlock(x + 1, y, z)) || isLog(getBlock(x - 1, y, z))
                || isLog(getBlock(x, y, z + 1)) || isLog(getBlock(x, y, z - 1))) return true;
        return false;
    }

    /** Sparse log search in a cube of radius r (leaves only decay near trunks).
     *  Stride 1 but early exit; bounded by the tick budget. */
    private boolean logNearby(int x, int y, int z, int r) {
        for (int dy = -r; dy <= r; dy += 2)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    if (isLog(getBlock(x + dx, y + dy, z + dz))) return true;
                }
        return false;
    }

    /** Falls ONE cell per call (re-scheduled), so columns collapse visibly. */
    private void tryFall(int x, int y, int z, int id) {
        int below = getBlock(x, y - 1, z);
        if (below == -1) return;
        if (!fallPassable(below)) {
            addEvent(x, y, z, 0);   // landed: puff of dust
            return;
        }
        setBlock(x, y, z, 0, true);
        setBlock(x, y - 1, z, id, true);
        addEvent(x, y - 1, z, 0);
        // keep falling / wake the column above
        scheduleSupportCheck(x, y - 1, z, 2);
        scheduleSupportCheck(x, y + 1, z, 3);
    }

    /** A log with nothing to stand on CRUMBLES: the trunk cascades apart
     *  block-by-block upward (no floating logs, no magically re-stacked
     *  trunks) and the canopy follows. */
    private void crumbleLog(int x, int y, int z) {
        setBlock(x, y, z, 0, true);
        addEvent(x, y, z, 3);
        // the log above loses its footing next
        scheduleSupportCheck(x, y + 1, z, 3);
        // horizontal siblings lose their branch anchor too
        scheduleSupportCheck(x + 1, y, z, 5);
        scheduleSupportCheck(x - 1, y, z, 5);
        scheduleSupportCheck(x, y, z + 1, 5);
        scheduleSupportCheck(x, y, z - 1, 5);
        // wake the whole canopy patch around this log (leaves check themselves,
        // then chain to their neighbors as they decay)
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -1; dy <= 3; dy++)
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    if (isLeaf(getBlock(x + dx, y + dy, z + dz)))
                        scheduleSupportCheck(x + dx, y + dy, z + dz, 8 + (int) (Math.abs(hash2(x + dx, z + dz)) * 30));
                }
    }

    private void decayLeaf(int x, int y, int z) {
        setBlock(x, y, z, 0, true);
        addEvent(x, y, z, 1);
        // neighboring leaves may now be out of range of a trunk too
        scheduleSupportCheck(x + 1, y, z, 4);
        scheduleSupportCheck(x - 1, y, z, 4);
        scheduleSupportCheck(x, y, z + 1, 4);
        scheduleSupportCheck(x, y, z - 1, 4);
        scheduleSupportCheck(x, y + 1, z, 6);
    }

    private void popBlock(int x, int y, int z) {
        setBlock(x, y, z, 0, true);
        addEvent(x, y, z, 2);
    }

    private void addEvent(int x, int y, int z, int type) {
        if (events.size() < 256) events.add(new int[]{x, y, z, type});
    }

    /** Main drains these each frame to spawn particles. */
    public List<int[]> drainEvents() {
        if (events.isEmpty()) return List.of();
        List<int[]> out = new ArrayList<>(events);
        events.clear();
        return out;
    }

    // ------------------------------------------------------------------ misc

    /** Highest safe Y for spawn logic (uses heightmap when chunk exists). */
    public int topAt(int x, int z) {
        Chunk c = chunkAt(x, z);
        if (c == null) return -1;
        return c.heightAt(x & 15, z & 15);
    }

    /**
     * Smooth-mode density field compat facade (SurfaceNets and older probes
     * reference it as World.DensityField). Everything delegates to the
     * canonical stateless {@link bf.world.DensityField} over any BlockView
     * (fully qualified: this nested class's own simple name shadows the
     * top-level class inside World.java).
     */
    public static final class DensityField {
        /** Trilinear smoothed solidness in [-1,1]: 8 corner samples of the cell lattice. */
        public static double density(BlockView w, double x, double y, double z) {
            return bf.world.DensityField.density(w, x, y, z);
        }

        /** Gradient of the smoothed field - used for SurfaceNets normals. */
        public static double[] grad(BlockView w, double x, double y, double z) {
            return bf.world.DensityField.grad(w, x, y, z);
        }

        /** Boolean lattice solidity (same test the Surface Nets edge walk uses). */
        public static boolean densitySolid(BlockView w, int x, int y, int z) {
            return bf.world.DensityField.densitySolid(w, x, y, z);
        }
    }
}
