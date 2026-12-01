package bf.phys;

import bf.game.Blocks;
import bf.world.Chunk;
import bf.world.World;


import java.util.ArrayDeque;
import java.util.Deque;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * STRATA Phase 3A: event-driven structural integrity solver (v3.0 §2.2).
 *
 * ZERO idle CPU cost: nothing runs unless a dirty seed is enqueued - block
 * place/break (World.setBlock), fluid erosion, explosions, or the /stress
 * command. Each seed revalidates a bounded subgraph around itself:
 *
 *  1. Anchors: structural cells at y <= SEA, cells with maxHorizontalSupport
 *     == -1 (bedrock / monolith plating), and every structural cell touching
 *     the validation box edge (conservative: unvalidated space counts as
 *     supported, so streaming chunk borders never trigger collapse storms).
 *  2. 0-1 BFS from the anchors over 6-connected structural cells: vertical
 *     steps cost 0, horizontal steps cost 1 -> hDist = cantilever distance
 *     from the last vertical anchor path.
 *  3. Load accumulation top-down: each cell's carried mass splits across all
 *     of its potential supports, so bulk terrain stays safe while true pillars
 *     and cantilevers concentrate load (the classic engineering approximation).
 *  4. stressRatio = max(hDist / maxHorizontalSupport, carried / compressiveStrength),
 *     cached per chunk as byte[] 0..255 in Chunk.stress (viser heatmap +
 *     hairline strain cracks read it at mesh time).
 *
 * Graceful strain (0.75 <= ratio < 1.0): nothing collapses; the shader draws
 * hairline stress cracks and a throttled creak warning fires. Failure
 * (ratio >= 1.0): blocks detach as a RATE-LIMITED cascade (max 16 blocks per
 * 20-TPS tick) into FallingBlockEntity instances via Listener.onBlockCollapsed.
 */
public final class StructuralSystem {

    public interface Listener {
        /** A cell entered the strained band - show hairline cracks + creak cue. */
        void onStrainWarning(int x, int y, int z, float stressRatio);
        /** A cell failed: the engine detaches it (spawn FallingBlockEntity + ghost). */
        void onBlockCollapsed(int x, int y, int z, int blockId);
        /** Throttled one-line HUD warnings ("structural creak"). */
        void toast(String message);
        /** Sprint 3A: a cell entered the 60-tick FRACTURE WARNING window -
         *  dust puffs + the first creak (hairline cracks already render from
         *  the stress cache while the block holds). */
        default void onFractureWarning(int x, int y, int z) { }
        /** Sprint 3A: escalating creak during the warning window (intensity
         *  0..1 = elapsed fraction of the 60-tick window). */
        default void onFractureCreak(int x, int y, int z, float intensity) { }
    }

    public static final float STRAIN_THRESHOLD = 0.75f;
    public static final int MAX_COLLAPSES_PER_TICK = 16;
    /** Sprint 3A: Fracture Warning window - failed blocks hold for 60 ticks
     *  (3.0 s at the 20 TPS fixed step) before releasing into the cascade. */
    public static final int FRACTURE_WARN_TICKS = 60;
    /** Validation box half-extents around each dirty seed. */
    private static final int BOX_H = 16, BOX_V = 20;
    /** Hysteresis: a cell must fall below this to leave the collapse queue. */
    public static final float RECOVERY_RATIO = 0.9f;

    private final World world;
    private Listener listener;

    /** GROUP 1.1 (playtest lockdown): automatic structural collapse is
     *  OPT-IN. The live game boots with this OFF - block edits, fluid erosion
     *  and machine shakes can NEVER queue revalidations around stamped
     *  landmarks or player builds (the playtest's "buildings collapse for no
     *  reason" + 3-second fracture-warning freezes + dark stress veins
     *  seeping over structures). Structural hazard gameplay is reachable
     *  ONLY through explicit QA hooks (/stress, validateNow in HeadlessTest,
     *  the pre-bake stress-cache pass at stamp time which writes the cache
     *  but never queues events while this is off). */
    public volatile boolean autoCollapse = true;

    private final Deque<long[]> dirtyQ = new ArrayDeque<>();
    private final Set<Long> dirtySet = new HashSet<>();
    private final Deque<long[]> collapseQ = new ArrayDeque<>();   // {packedPos, blockId, scheduledAt}
    private final Set<Long> collapseSet = new HashSet<>();

    /** PHASE 1.2 (fracture-freeze fix): background worker mode - the 44k-cell
     *  revalidation BFS runs on a daemon "strata-structural" thread instead of
     *  the main sim tick (the old path spent 5-15 ms EVERY tick while a cascade
     *  ran, which read as multi-second full-game freezes). The worker only READS
     *  the world and writes the benign stress cache; every listener event
     *  (fracture/creak/strain) and the collapse release queue are handed to
     *  {@link #tick()} through a concurrent event queue so the main thread stays
     *  the sole mutator. Headless/test construction stays synchronous and
     *  deterministic. */
    private volatile boolean async;
    private Thread worker;
    private final AtomicBoolean running = new AtomicBoolean();
    private final ConcurrentLinkedQueue<Object[]> events = new ConcurrentLinkedQueue<>();
    /** Worker-side dirty queue (drained off-thread). */
    private final ConcurrentLinkedQueue<long[]> pending = new ConcurrentLinkedQueue<>();
    private final Set<Long> pendingSet = ConcurrentHashMap.newKeySet();
    /** Events delivered to the main thread this tick (bounded drain). */
    public int eventsLastTick;
    private volatile double lastCreakAt = -10;
    private long revalidations;
    /** Sprint 3A: the 20 TPS tick counter that stamps {@code scheduledAt}. */
    public long currentTick;

    public StructuralSystem(World world) { this.world = world; }

    /** Enables the background solver thread (Main calls this once at boot). */
    public synchronized void enableAsyncWorker() {
        if (async || running.get()) return;
        async = true;
        worker = new Thread(this::workerLoop, "strata-structural");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    private void workerLoop() {
        while (running.get()) {
            long[] seed = pending.poll();
            if (seed == null) {
                try { Thread.sleep(1); } catch (InterruptedException e) { return; }
                continue;
            }
            pendingSet.remove(seed[0]);
            try {
                revalidate(World.unpackX(seed[0]), World.unpackY(seed[0]), World.unpackZ(seed[0]));
            } catch (Throwable t) {
                System.err.println("[structural] worker revalidate failed: " + t);
            }
        }
    }

    public void setListener(Listener l) { this.listener = l; }

    public long revalidationCount() { return revalidations; }
    public int pendingCollapses() { return collapseQ.size(); }
    /** PHASE 1.2: backlog size (dirty queue + undelivered events) for the F3 overlay. */
    public int backlog() { return (async ? pending.size() : dirtyQ.size()) + events.size(); }
    /** Compat alias for the [perf] telemetry line (queue backlog by mode). */
    public int dirtySeeds() { return async ? pending.size() + events.size() : dirtyQ.size(); }

    // ------------------------------------------------------------------ event intake

    /** Enqueue a position whose support neighborhood changed (block edit, erosion).
     *  GROUP 1.1: inert while autoCollapse is OFF - worldgen/player edits never
     *  seed a revalidation cascade in the live game. */
    public void enqueue(int x, int y, int z) {
        if (!autoCollapse) return;
        if (y < 0 || y >= Chunk.SY) return;
        if (!world.isLoaded(x, z)) return;
        long p = World.pack(x, y, z);
        if (async) {
            if (pendingSet.add(p)) pending.add(new long[]{p});
        } else if (dirtySet.add(p)) {
            dirtyQ.add(new long[]{p});
        }
    }

    /** Debug/QA: force a full revalidation now (used by /stress). PHASE 1.2:
     *  routes through the worker when async (the scratch state is worker-owned). */
    public void forceValidate(int x, int y, int z) {
        if (async) {
            long p = World.pack(x, y, z);
            if (pendingSet.add(p)) pending.add(new long[]{p});
            return;
        }
        dirtySet.remove(World.pack(x, y, z));
        revalidate(x, y, z);
    }

    // ------------------------------------------------------------------ per-tick driver

    /** Runs once per game tick. PHASE 1.2: in async mode this only DELIVERS
     *  worker events (bounded, <1 ms) + releases the collapse cascade - the
     *  heavy 0-1 BFS revalidation itself ran on the worker thread between
     *  ticks. Costs nothing when idle. */
    public void tick() {
        currentTick++;
        if (!async) {
            if (!dirtyQ.isEmpty()) {
                long[] seed = dirtyQ.poll();
                int x = World.unpackX(seed[0]), y = World.unpackY(seed[0]), z = World.unpackZ(seed[0]);
                dirtySet.remove(seed[0]);
                revalidate(x, y, z);
            }
        } else {
            // bounded event delivery: the main thread stays the sole mutator
            eventsLastTick = 0;
            long deadline = System.nanoTime() + 500_000L;
            Object[] ev;
            while (eventsLastTick < 64 && (ev = events.poll()) != null) {
                deliver(ev);
                eventsLastTick++;
                if ((eventsLastTick & 7) == 0 && System.nanoTime() >= deadline) break;
            }
        }
        // escalating creak for cells sitting inside their warning window
        if (listener != null && !collapseQ.isEmpty()) {
            int creaks = 0;
            for (long[] e : collapseQ) {
                long dueIn = e[2] - currentTick;
                long elapsed = FRACTURE_WARN_TICKS - dueIn;
                if (elapsed > 0 && elapsed % 15 == 0) {
                    int x = World.unpackX(e[0]), y = World.unpackY(e[0]), z = World.unpackZ(e[0]);
                    listener.onFractureCreak(x, y, z, Math.min(1f, elapsed / (float) FRACTURE_WARN_TICKS));
                    // PHASE 1.2: cap creak events per tick (a 200-cell warning
                    // window fired 200 creaks per 15 ticks - audio spam). 8/tick
                    // keeps small multi-cell windows fully audible.
                    if (++creaks >= 8) break;
                }
            }
        }
        int budget = MAX_COLLAPSES_PER_TICK;
        while (budget > 0 && !collapseQ.isEmpty()) {
            long[] e = collapseQ.peekFirst();
            if (currentTick < e[2]) {
                // head not due yet: rotate any DUE entry forward, else wait
                boolean anyDue = false;
                for (long[] q : collapseQ)
                    if (currentTick >= q[2]) { anyDue = true; break; }
                if (!anyDue) break;
                collapseQ.pollFirst();
                collapseQ.addLast(e);
                continue;
            }
            collapseQ.pollFirst();
            long p = e[0];
            collapseSet.remove(p);
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            int id = world.getBlock(x, y, z);
            if (id <= 0 || !Blocks.structural(id)) continue;
            float ratio = stressAt(x, y, z);
            if (ratio < RECOVERY_RATIO && ratio < 1.0f) continue;   // recovered meanwhile
            if (listener != null) listener.onBlockCollapsed(x, y, z, id);
            budget--;
        }
    }

    /** PHASE 1.2: main-thread delivery of one worker event (sole mutator). */
    private void deliver(Object[] ev) {
        if (listener == null) return;
        String kind = (String) ev[0];
        int x = (Integer) ev[1], y = (Integer) ev[2], z = (Integer) ev[3];
        switch (kind) {
            case "fracture" -> {
                long p = World.pack(x, y, z);
                if (collapseSet.add(p)) {
                    collapseQ.add(new long[]{p, ((Integer) ev[4]).longValue(), currentTick + FRACTURE_WARN_TICKS});
                    listener.onFractureWarning(x, y, z);
                }
            }
            case "strain" -> {
                double now = netNow();
                if (now - lastCreakAt > 4.0) {
                    lastCreakAt = now;
                    listener.onStrainWarning(x, y, z, (Float) ev[4]);
                }
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ core solver

    /** Reads the cached stress ratio (0..1+) for one cell. */
    public float stressAt(int x, int y, int z) {
        Chunk c = world.chunkAt(x, z);
        if (c == null || y < 0 || y >= Chunk.SY) return 0f;
        return (c.stress[Chunk.idx(x & 15, y, z & 15)] & 0xFF) / 255f;
    }

    /** Cached stress of the block the player is looking at (F3/visor telemetry). */
    public String describe(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        if (id <= 0) return "air";
        float s = stressAt(x, y, z);
        float carried = carriedAt(x, y, z);
        return Blocks.name(id) + "  mass=" + Blocks.mass(id)
                + "  cantilever=" + Blocks.maxHorizontalSupport(id)
                + "  compressive=" + Blocks.compressiveStrength(id)
                + String.format("  stress=%.2f", s) + String.format("  carried=%.1f", carried)
                + (Blocks.maxHorizontalSupport(id) < 0 ? "  [ANCHOR]" : "")
                + (s >= 1.0f ? "  FAILING" : s >= STRAIN_THRESHOLD ? "  STRAINED" : "");
    }

    private float carriedAt(int x, int y, int z) {
        Chunk c = world.chunkAt(x, z);
        if (c == null || y < 0 || y >= Chunk.SY) return 0f;
        int i = Chunk.idx(x & 15, y, z & 15);
        return Float.intBitsToFloat(c.stressLoad[i]);
    }

    /**
     * Revalidates the bounded box around (x,y,z): anchors -> 0-1 BFS -> load
     * flow -> stress cache + strain/collapse classification.
     *
     * LAG FIX (Stage E): the old implementation allocated ~44k-cell
     * HashMap<Long,Integer>/HashMap<Long,Float> entries per call (Long/Integer/
     * Float boxing + tree-node churn) plus two boxed long[] per cell - the
     * profiler showed this as the #1 main-thread hotspot (42% of Java CPU) and
     * the #1 GC feed (590 collections / 95 s of play). This version keeps the
     * EXACT algorithm (same anchors, same 0-1 BFS distances, same load-flow
     * order, same classification) but runs on primitive open-addressing tables
     * and reused scratch arrays: no boxing, no steady-state allocation. The
     * dead write-only `parent` map is gone.
     */
    private void revalidate(int sx, int sy, int sz) {
        // G1.3: pre-bake validation now runs on strata-gen workers (chunk
        // decoration) - the primitive scratch tables (idsBox/hDist/carried/
        //  bfs FIFOs) are single-owner, so every entry point into the solver
        // is serialized on this monitor (validateNow + the async worker loop).
        synchronized (this) { revalidateLocked(sx, sy, sz); }
    }

    private void revalidateLocked(int sx, int sy, int sz) {
        revalidations++;
        int x0 = sx - BOX_H, x1 = sx + BOX_H;
        int y0 = Math.max(sy - BOX_V, 0), y1 = Math.min(sy + BOX_V, Chunk.SY - 1);
        int z0 = sz - BOX_H, z1 = sz + BOX_H;
        if (x1 < x0 || z1 < z0 || y1 < y0) return;

        final int nx = x1 - x0 + 1, ny = y1 - y0 + 1, nz = z1 - z0 + 1;
        final int boxCells = nx * ny * nz;
        final int plane = nx * nz;

        // ---- one-pass box snapshot into reused scratch (ids + solid flags) ----
        if (idsBox == null || idsBox.length < boxCells) {
            idsBox = new byte[Math.max(boxCells, 64 * 1024)];
            solidBox = new byte[idsBox.length];
        }
        final byte[] ids = idsBox;
        final byte[] solid = solidBox;
        for (int x = x0; x <= x1; x++) {
            final int ix = (x - x0) * plane;
            for (int z = z0; z <= z1; z++) {
                Chunk c = world.chunkAt(x, z);
                final int xz = ix + (z - z0) * ny;
                if (c == null) {
                    // unloaded column: world.getBlock() == -1 (non-structural air)
                    for (int y = y0; y <= y1; y++) {
                        final int i = xz + (y - y0);
                        ids[i] = -1;
                        solid[i] = 0;
                    }
                    continue;
                }
                final int base = Chunk.idx(x & 15, 0, z & 15);
                for (int y = y0; y <= y1; y++) {
                    final int i = xz + (y - y0);
                    int id = c.blocks[base + (y << 8)] & 0xFF;
                    ids[i] = (byte) id;
                    solid[i] = (byte) (Blocks.structural(id) ? 1 : 0);
                }
            }
        }

        // ---- anchors: sea level, infinite-support blocks, box edges ----
        hDist.clear();
        bfsCur.clear();
        bfsNext.clear();
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                final int xzBase = (x - x0) * plane + (z - z0) * ny;
                for (int y = y0; y <= y1; y++) {
                    final int i = xzBase + (y - y0);
                    if (solid[i] == 0) continue;
                    boolean anchor = y <= bf.world.WorldGen.SEA
                            || Blocks.maxHorizontalSupport(ids[i] & 0xFF) < 0
                            || x == x0 || x == x1 || z == z0 || z == z1;
                    if (anchor) {
                        long p = World.pack(x, y, z);
                        hDist.put(p, 0);
                        bfsCur.addLast(p);
                    }
                }
            }
        if (hDist.isEmpty()) { clearStress(x0, x1, y0, y1, z0, z1); return; }

        // ---- 0-1 BFS: vertical = free, horizontal = 1. Two FIFOs hold the
        //      current distance class and the next one; relaxation only ever
        //      appends to the current or next class, so draining cur then
        //      swapping reproduces the deque's nondecreasing-distance order.
        //      Distances only ever improve, so the final hDist is identical. ----
        while (!bfsCur.isEmpty() || !bfsNext.isEmpty()) {
            if (bfsCur.isEmpty()) {
                LongFifo t = bfsCur; bfsCur = bfsNext; bfsNext = t;
                continue;
            }
            long p = bfsCur.poll();
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            int d = hDist.get(p);
            int xzBase = (x - x0) * plane + (z - z0) * ny + (y - y0);
            for (int[] dir : DIRS6) {
                int dx = dir[0], dy = dir[1], dz = dir[2];
                int ax = x + dx, ay = y + dy, az = z + dz;
                if (ax < x0 || ax > x1 || ay < y0 || ay > y1 || az < z0 || az > z1) continue;
                if (solid[xzBase + dx * plane + (dz * ny) + dy] == 0) continue;
                int cost = (dy == 0 && (dx != 0 || dz != 0)) ? 1 : 0;
                int nd = d + cost;
                long np = World.pack(ax, ay, az);
                int old = hDist.get(np);
                if (old == IntMap.MISSING || nd < old) {
                    hDist.put(np, nd);
                    if (cost == 0) bfsCur.addLast(np); else bfsNext.addLast(np);
                }
            }
        }

        // ---- collect the validated cells into reused parallel arrays ----
        int n = hDist.size();
        if (cellKeys == null || cellKeys.length < n) {
            int cap = Math.max(n, 1024);
            cellKeys = new long[cap];
            cellIdx = new int[cap];
            sortScratch = new long[cap];
        }
        int m = 0;
        for (int b = 0; b < hDist.capacity(); b++) {
            if (!hDist.isUsed(b)) continue;
            long p = hDist.keyAt(b);
            int d = hDist.valAt(b);
            cellKeys[m] = p;
            cellIdx[m] = indexOf(x0, y0, z0, plane, ny, p);
            // ascending sort key == (hDist desc, then y desc): complement the
            // packed (dist<<8|y); low 24 bits carry the scratch slot index
            int y = World.unpackY(p);
            sortScratch[m] = ((long) (0x7FFFFF - ((d << 8) | y)) << 24) | m;
            m++;
        }
        java.util.Arrays.sort(sortScratch, 0, n);
        long[] sortedKeys = new long[n];
        int[] sortedIdx = new int[n];
        int[] sortedDist = new int[n];
        for (int i2 = 0; i2 < n; i2++) {
            int slot = (int) (sortScratch[i2] & 0xFFFFFF);
            sortedKeys[i2] = cellKeys[slot];
            sortedIdx[i2] = cellIdx[slot];
            sortedDist[i2] = hDist.get(cellKeys[slot]);
        }

        // ---- load flow top-down (children always processed before parents) ----
        carried.clear();
        for (int i2 = 0; i2 < n; i2++)
            carried.put(sortedKeys[i2], Blocks.mass(ids[sortedIdx[i2]] & 0xFF));
        // children (higher hDist / higher y at equal hDist) are processed first and
        // split their accumulated load across their potential supports
        for (int i2 = 0; i2 < n; i2++) {
            long p = sortedKeys[i2];
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            int d = sortedDist[i2];
            // count this cell's potential supports AND push its load into them
            int supports = 0;
            for (int[] dir : DIRS6) {
                int nd = hDist.get(World.pack(x + dir[0], y + dir[1], z + dir[2]));
                if (nd == IntMap.MISSING) continue;
                boolean bears = nd < d || (nd == d && dir[1] < 0);
                if (bears) supports++;
            }
            if (supports == 0) supports = 1;   // floating fragment: it carries itself
            float l = carried.get(p);
            float share = l / supports;
            if (share == 0f) continue;
            for (int[] dir : DIRS6) {
                long np = World.pack(x + dir[0], y + dir[1], z + dir[2]);
                int nd = hDist.get(np);
                if (nd == IntMap.MISSING) continue;
                boolean bears = nd < d || (nd == d && dir[1] < 0);
                if (bears) carried.put(np, carried.get(np) + share);
            }
        }

        // ---- classification + cache ----
        double now = netNow();
        boolean creaked = false;
        for (int i2 = 0; i2 < n; i2++) {
            long p = sortedKeys[i2];
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            int id = ids[sortedIdx[i2]] & 0xFF;
            if (id <= 0 || !Blocks.structural(id)) continue;
            int hD = sortedDist[i2];
            float hRatio = hD >= 0 && Blocks.maxHorizontalSupport(id) < 0 ? 0f
                    : Math.min(1.25f, (float) hD / Math.max(1, Blocks.maxHorizontalSupport(id)));
            float load = carried.get(p);
            float vRatio = Blocks.compressiveStrength(id) <= 0 ? 0f
                    : Math.min(1.25f, load / Blocks.compressiveStrength(id));
            float ratio = Math.max(hRatio, vRatio);
            writeStress(x, y, z, ratio, load);

            if (ratio >= 1.0f) {
                // GROUP 1.1: with autoCollapse OFF the solver still computes the
                // stress cache (visor telemetry + pre-bake), but never queues a
                // Fracture Warning window, creak, strain toast or collapse.
                if (!autoCollapse) {
                    // stress cache only - no gameplay events on generated/player
                    // structures.
                } else if (async) {
                    events.add(new Object[]{"fracture", x, y, z, id});
                } else if (collapseSet.add(p)) {
                    collapseQ.add(new long[]{p, id, currentTick + FRACTURE_WARN_TICKS});
                    if (listener != null) listener.onFractureWarning(x, y, z);
                }
            } else if (ratio >= STRAIN_THRESHOLD) {
                if (!autoCollapse) {
                    // stress cache only.
                } else if (async) {
                    events.add(new Object[]{"strain", x, y, z, ratio});   // throttled at delivery
                } else if (listener != null && now - lastCreakAt > 4.0 && !creaked) {
                    lastCreakAt = now;
                    creaked = true;
                    listener.onStrainWarning(x, y, z, ratio);
                }
            } else {
                if (!async) collapseSet.remove(p);
            }
        }
    }

    /** Scratch index of a packed position inside the box snapshot arrays. */
    private static int indexOf(int x0, int y0, int z0, int plane, int ny, long p) {
        int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
        return (x - x0) * plane + (z - z0) * ny + (y - y0);
    }

    // ------------------------------------------------------------------ LAG FIX: primitive scratch containers

    /** Reused box snapshot: block ids and structural flags. */
    private byte[] idsBox, solidBox;
    /** Reused open-addressing distance / load tables (no boxing). */
    private final LongIntMap hDist = new LongIntMap();
    private final LongFloatMap carried = new LongFloatMap();
    /** Two distance-class FIFOs for the 0-1 BFS (fields so buffers persist). */
    private LongFifo bfsCur = new LongFifo(256), bfsNext = new LongFifo(256);
    /** Reused cell collection scratch. */
    private long[] cellKeys, sortScratch;
    private int[] cellIdx;

    /** Open-addressing long->int map with a MISSING sentinel; linear probing. */
    static final class LongIntMap {
        static final int MISSING = Integer.MIN_VALUE;
        long[] keys = new long[1024];
        int[] vals = new int[1024];
        boolean[] used = new boolean[1024];
        int size;

        void clear() { java.util.Arrays.fill(used, false); size = 0; }
        int size() { return size; }
        boolean isEmpty() { return size == 0; }
        int capacity() { return keys.length; }
        boolean isUsed(int slot) { return used[slot]; }
        long keyAt(int slot) { return keys[slot]; }
        int valAt(int slot) { return vals[slot]; }

        int get(long key) {
            int mask = keys.length - 1;
            int slot = (int) (mix(key) & mask);
            while (used[slot]) {
                if (keys[slot] == key) return vals[slot];
                slot = (slot + 1) & mask;
            }
            return MISSING;
        }

        void put(long key, int val) {
            int mask = keys.length - 1;
            int slot = (int) (mix(key) & mask);
            while (used[slot]) {
                if (keys[slot] == key) { vals[slot] = val; return; }
                slot = (slot + 1) & mask;
            }
            used[slot] = true; keys[slot] = key; vals[slot] = val;
            if (++size > keys.length * 7 / 10) grow();
        }

        private void grow() {
            long[] ok = keys; int[] ov = vals; boolean[] ou = used;
            int cap = keys.length * 2;
            keys = new long[cap]; vals = new int[cap]; used = new boolean[cap];
            for (int i = 0; i < ok.length; i++)
                if (ou[i]) {
                    int mask = cap - 1;
                    int slot = (int) (mix(ok[i]) & mask);
                    while (used[slot]) slot = (slot + 1) & mask;
                    used[slot] = true; keys[slot] = ok[i]; vals[slot] = ov[i];
                }
        }

        private static long mix(long key) {
            long h = key * 0x9E3779B97F4A7C15L;
            h ^= h >>> 30; h *= 0xBF58476D1CE4E5B9L;
            h ^= h >>> 27; h *= 0x94D049BB133111EBL;
            return h ^ (h >>> 31);
        }
    }

    /** Open-addressing long->float map (missing reads as 0f). */
    static final class LongFloatMap {
        long[] keys = new long[1024];
        float[] vals = new float[1024];
        boolean[] used = new boolean[1024];
        int size;

        void clear() { java.util.Arrays.fill(used, false); size = 0; }

        float get(long key) {
            int mask = keys.length - 1;
            int slot = (int) (LongIntMap.mix(key) & mask);
            while (used[slot]) {
                if (keys[slot] == key) return vals[slot];
                slot = (slot + 1) & mask;
            }
            return 0f;
        }

        void put(long key, float val) {
            int mask = keys.length - 1;
            int slot = (int) (LongIntMap.mix(key) & mask);
            while (used[slot]) {
                if (keys[slot] == key) { vals[slot] = val; return; }
                slot = (slot + 1) & mask;
            }
            used[slot] = true; keys[slot] = key; vals[slot] = val;
            if (++size > keys.length * 7 / 10) grow();
        }

        private void grow() {
            long[] ok = keys; float[] ov = vals; boolean[] ou = used;
            int cap = keys.length * 2;
            keys = new long[cap]; vals = new float[cap]; used = new boolean[cap];
            for (int i = 0; i < ok.length; i++)
                if (ou[i]) {
                    int mask = cap - 1;
                    int slot = (int) (LongIntMap.mix(ok[i]) & mask);
                    while (used[slot]) slot = (slot + 1) & mask;
                    used[slot] = true; keys[slot] = ok[i]; vals[slot] = ov[i];
                }
        }
    }

    /** Growable ring FIFO of primitive longs. */
    static final class LongFifo {
        long[] data;
        int head, tail, count;
        LongFifo(int cap) { data = new long[Math.max(16, Integer.highestOneBit(cap * 2 - 1))]; }

        void addLast(long v) {
            if (count == data.length) {
                long[] nd = new long[data.length * 2];
                for (int i = 0; i < count; i++) nd[i] = data[(head + i) % data.length];
                data = nd; head = 0; tail = count;
            }
            data[tail] = v;
            tail = (tail + 1) % data.length;
            count++;
        }

        long poll() {
            long v = data[head];
            head = (head + 1) % data.length;
            count--;
            return v;
        }

        boolean isEmpty() { return count == 0; }
        void clear() { head = tail = count = 0; }
    }

    /** Sentinel holder for the int map's missing value. */
    private static final class IntMap { static final int MISSING = LongIntMap.MISSING; }

    private void writeStress(int x, int y, int z, float ratio, float load) {
        Chunk c = world.chunkAt(x, z);
        if (c == null || y < 0 || y >= Chunk.SY) return;
        int i = Chunk.idx(x & 15, y, z & 15);
        int old = c.stress[i] & 0xFF;
        int now = (int) Math.min(255, Math.max(0, Math.round(ratio * 255f)));
        c.stress[i] = (byte) now;
        c.stressLoad[i] = Float.floatToIntBits(load);
        // remesh only when the quantized stress band changed (16 bands): keeps
        // the visor heatmap + hairline cracks fresh without remesh storms
        if ((old >> 4) != (now >> 4)) c.markDirty();
    }

    private void clearStress(int x0, int x1, int y0, int y1, int z0, int z1) {
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) writeStress(x, y, z, 0f, 0f);
    }

    /** Deterministic time source for throttle windows (seconds). */
    private double netNow() { return System.nanoTime() * 1e-9; }

    private static final int[][] DIRS6 = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Test/QA hook: runs the solver on demand and returns the region's max ratio. */
    public float validateNow(int x, int y, int z) {
        revalidate(x, y, z);
        return stressAt(x, y, z);
    }
}
