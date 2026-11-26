package bf.phys;

import bf.game.Blocks;
import bf.world.Chunk;
import bf.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    }

    public static final float STRAIN_THRESHOLD = 0.75f;
    public static final int MAX_COLLAPSES_PER_TICK = 16;
    /** Validation box half-extents around each dirty seed. */
    private static final int BOX_H = 16, BOX_V = 20;
    /** Hysteresis: a cell must fall below this to leave the collapse queue. */
    public static final float RECOVERY_RATIO = 0.9f;

    private final World world;
    private Listener listener;

    private final Deque<long[]> dirtyQ = new ArrayDeque<>();
    private final Set<Long> dirtySet = new HashSet<>();
    private final Deque<long[]> collapseQ = new ArrayDeque<>();   // {packedPos, blockId}
    private final Set<Long> collapseSet = new HashSet<>();

    private double lastCreakAt = -10;
    private long revalidations;

    public StructuralSystem(World world) { this.world = world; }

    public void setListener(Listener l) { this.listener = l; }

    public long revalidationCount() { return revalidations; }
    public int pendingCollapses() { return collapseQ.size(); }
    public int dirtySeeds() { return dirtyQ.size(); }

    // ------------------------------------------------------------------ event intake

    /** Enqueue a position whose support neighborhood changed (block edit, erosion). */
    public void enqueue(int x, int y, int z) {
        if (y < 0 || y >= Chunk.SY) return;
        if (!world.isLoaded(x, z)) return;
        long p = World.pack(x, y, z);
        if (dirtySet.add(p)) dirtyQ.add(new long[]{p});
    }

    /** Debug/QA: force a full revalidation now (used by /stress). */
    public void forceValidate(int x, int y, int z) { dirtySet.remove(World.pack(x, y, z)); revalidate(x, y, z); }

    // ------------------------------------------------------------------ per-tick driver

    /** Runs once per game tick. Processes at most one dirty region + up to
     *  MAX_COLLAPSES_PER_TICK detachments. Costs nothing when idle. */
    public void tick() {
        if (!dirtyQ.isEmpty()) {
            long[] seed = dirtyQ.poll();
            int x = World.unpackX(seed[0]), y = World.unpackY(seed[0]), z = World.unpackZ(seed[0]);
            dirtySet.remove(seed[0]);
            revalidate(x, y, z);
        }
        int budget = MAX_COLLAPSES_PER_TICK;
        while (budget-- > 0 && !collapseQ.isEmpty()) {
            long[] e = collapseQ.poll();
            long p = e[0];
            collapseSet.remove(p);
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            int id = world.getBlock(x, y, z);
            if (id <= 0 || !Blocks.structural(id)) continue;
            float ratio = stressAt(x, y, z);
            if (ratio < RECOVERY_RATIO && ratio < 1.0f) continue;   // recovered meanwhile
            if (listener != null) listener.onBlockCollapsed(x, y, z, id);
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
     */
    private void revalidate(int sx, int sy, int sz) {
        revalidations++;
        int x0 = sx - BOX_H, x1 = sx + BOX_H;
        int y0 = Math.max(sy - BOX_V, 0), y1 = Math.min(sy + BOX_V, Chunk.SY - 1);
        int z0 = sz - BOX_H, z1 = sz + BOX_H;
        if (x1 < x0 || z1 < z0 || y1 < y0) return;

        Map<Long, Integer> hDist = new HashMap<>();
        Map<Long, Long> parent = new HashMap<>();
        ArrayDeque<long[]> q = new ArrayDeque<>();   // 0-1 BFS deque (head = 0-cost)

        boolean[][][] solid = new boolean[x1 - x0 + 1][y1 - y0 + 1][z1 - z0 + 1];
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++)
                    solid[x - x0][y - y0][z - z0] = Blocks.structural(world.getBlock(x, y, z));

        // ---- anchors: sea level, infinite-support blocks, box edges ----
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) {
                    if (!solid[x - x0][y - y0][z - z0]) continue;
                    boolean anchor = y <= bf.world.WorldGen.SEA
                            || Blocks.maxHorizontalSupport(world.getBlock(x, y, z)) < 0
                            || x == x0 || x == x1 || z == z0 || z == z1;
                    if (anchor) {
                        long p = World.pack(x, y, z);
                        hDist.put(p, 0);
                        q.add(new long[]{p});
                    }
                }
        if (hDist.isEmpty()) { clearStress(x0, x1, y0, y1, z0, z1); return; }

        // ---- 0-1 BFS: vertical = free, horizontal = 1 ----
        while (!q.isEmpty()) {
            long[] e = q.poll();
            long p = e[0];
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            int d = hDist.get(p);
            for (int[] dir : DIRS6) {
                int nx = x + dir[0], ny = y + dir[1], nz = z + dir[2];
                if (nx < x0 || nx > x1 || ny < y0 || ny > y1 || nz < z0 || nz > z1) continue;
                if (!solid[nx - x0][ny - y0][nz - z0]) continue;
                int cost = dir[1] == 0 && (dir[0] != 0 || dir[2] != 0) ? 1 : 0;
                int nd = d + cost;
                long np = World.pack(nx, ny, nz);
                Integer old = hDist.get(np);
                if (old == null || nd < old) {
                    hDist.put(np, nd);
                    parent.put(np, p);
                    if (cost == 0) q.addFirst(new long[]{np}); else q.addLast(new long[]{np});
                }
            }
        }

        // ---- load flow top-down (children always processed before parents) ----
        List<long[]> cells = new ArrayList<>(hDist.size());
        for (Map.Entry<Long, Integer> en : hDist.entrySet()) cells.add(new long[]{en.getKey(), en.getValue()});
        cells.sort((a, b) -> {
            if (a[1] != b[1]) return Long.compare(b[1], a[1]);            // hDist desc
            int ya = World.unpackY(a[0]), yb = World.unpackY(b[0]);
            return Long.compare(yb, ya);                                   // then y desc
        });

        Map<Long, Float> carried = new HashMap<>(cells.size() * 2);
        for (long[] e : cells) {
            long p = e[0];
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            carried.put(p, Blocks.mass(world.getBlock(x, y, z)));
        }
        // children (higher hDist / higher y at equal hDist) are processed first and
        // split their accumulated load across their potential supports
        for (long[] e : cells) {
            long p = e[0];
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            // count this cell's potential supports AND push its load into them
            int supports = 0;
            for (int[] dir : DIRS6) {
                int nx = x + dir[0], ny = y + dir[1], nz = z + dir[2];
                long np = World.pack(nx, ny, nz);
                Integer nd = hDist.get(np);
                if (nd == null) continue;
                boolean bears = nd < e[1] || (nd == e[1] && ny < y);
                if (bears) supports++;
            }
            if (supports == 0) supports = 1;   // floating fragment: it carries itself
            float load = carried.get(p);
            for (int[] dir : DIRS6) {
                int nx = x + dir[0], ny = y + dir[1], nz = z + dir[2];
                long np = World.pack(nx, ny, nz);
                Integer nd = hDist.get(np);
                if (nd == null) continue;
                boolean bears = nd < e[1] || (nd == e[1] && ny < y);
                if (bears) carried.merge(np, load / supports, Float::sum);
            }
        }

        // ---- classification + cache ----
        double now = netNow();
        boolean creaked = false;
        for (long[] e : cells) {
            long p = e[0];
            int x = World.unpackX(p), y = World.unpackY(p), z = World.unpackZ(p);
            int id = world.getBlock(x, y, z);
            if (id <= 0 || !Blocks.structural(id)) continue;
            int hD = (int) e[1];
            float hRatio = hD >= 0 && Blocks.maxHorizontalSupport(id) < 0 ? 0f
                    : Math.min(1.25f, (float) hD / Math.max(1, Blocks.maxHorizontalSupport(id)));
            float load = carried.getOrDefault(p, 0f);
            float vRatio = Blocks.compressiveStrength(id) <= 0 ? 0f
                    : Math.min(1.25f, load / Blocks.compressiveStrength(id));
            float ratio = Math.max(hRatio, vRatio);
            writeStress(x, y, z, ratio, load);

            long pk = World.pack(x, y, z);
            if (ratio >= 1.0f) {
                if (collapseSet.add(pk)) collapseQ.add(new long[]{pk, id});
            } else if (ratio >= STRAIN_THRESHOLD) {
                if (listener != null && now - lastCreakAt > 4.0 && !creaked) {
                    lastCreakAt = now;
                    creaked = true;
                    listener.onStrainWarning(x, y, z, ratio);
                }
            } else {
                collapseSet.remove(pk);
            }
        }
    }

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
