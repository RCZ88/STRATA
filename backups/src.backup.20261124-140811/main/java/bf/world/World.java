package bf.world;

import bf.game.Blocks;

import java.util.HashMap;
import java.util.HashSet;

/** Chunk storage + global flood-fill lighting. Main thread only. */
public final class World {
    public final HashMap<Long, Chunk> map = new HashMap<>();
    public WorldGen gen;
    public long seed;
    public double dayTime = 0.08; // fraction of a 20-minute day; 0 = sunrise, 0.25 = noon
    public boolean smooth = false;
    public static final int SAFE_SPAWN_MIN = 63;

    private static final int[] DX = {1, -1, 0, 0, 0, 0}, DY = {0, 0, 1, -1, 0, 0}, DZ = {0, 0, 0, 0, 1, -1};

    public record FPos(int x, int y, int z) {}
    public final java.util.ArrayDeque<FPos> fluidQueue = new java.util.ArrayDeque<>();
    public void scheduleFluid(int x, int y, int z) { fluidQueue.add(new FPos(x, y, z)); }

    /** Give every generated water cell source level so default lakes flow too. */
    public void initWaterFlow(Chunk c) {
        for (int i = 0; i < c.blocks.length; i++)
            if ((c.blocks[i] & 0xFF) == Blocks.WATER) c.flow[i] = 8;
    }

    private final java.util.HashSet<Long> relightPending = new java.util.HashSet<>();

    public void setBlockNoRelight(int x, int y, int z, int id) {
        if (y < 0 || y > 255) return;
        Chunk c = chunkAt(x >> 4, z >> 4);
        if (c == null || !c.hasData) return;
        int i = Chunk.idx(x & 15, y, z & 15);
        if ((c.blocks[i] & 0xFF) == id) return;
        c.blocks[i] = (byte) id;
        c.version++;
        int top = 0;
        for (int yy = 255; yy >= 0; yy--)
            if (Blocks.solid(c.blocks[Chunk.idx(x & 15, yy, z & 15)] & 0xFF)) { top = yy; break; }
        c.height[(z & 15) * 16 + (x & 15)] = top;
        relightPending.add(Chunk.key(x >> 4, z >> 4));
        if (id == Blocks.WATER) scheduleFluid(x, y, z);
        if (getBlock(x, y + 1, z) == Blocks.WATER) scheduleFluid(x, y + 1, z);
    }

    public void processRelights(int budget) {
        if (relightPending.isEmpty()) return;
        var it = relightPending.iterator();
        while (budget-- > 0 && it.hasNext()) {
            long key = it.next(); it.remove();
            Chunk c = map.get(key);
            if (c == null || !c.hasData) continue;
            relightRegion(c.cx * 16 + 8, c.cz * 16 + 8);
        }
    }

    public float fieldAt(double wx, double wy, double wz) {
        if (wy < 0) return -bf.field.DensityField.CLAMP;
        if (wy > 256) return bf.field.DensityField.CLAMP;
        Chunk c = chunkAt((int) Math.floor(wx) >> 4, (int) Math.floor(wz) >> 4);
        if (c == null || !c.hasData) return bf.field.DensityField.CLAMP;
        if (c.field == null) c.field = bf.field.DensityField.generate(gen, c.cx, c.cz);
        return c.field.sampleTrilin(wx, wy, wz);
    }

    public void regenerate(long newSeed) {
        map.clear(); fluidQueue.clear(); relightPending.clear(); touched.clear();
        seed = newSeed; gen = new WorldGen(newSeed); dayTime = 0.08;
    }
    private static final int[] FX = {1,-1,0,0}, FZ = {0,0,1,-1};
    public int flowAt(int x,int y,int z){
        Chunk c = chunkAt(x>>4,z>>4);
        if (c==null||!c.hasData) return 0;
        return c.flow[Chunk.idx(x&15,y,z&15)] & 0xFF;
    }
    public void setFlow(int x,int y,int z,int lv){
        Chunk c = chunkAt(x>>4,z>>4);
        if (c==null||!c.hasData) return;
        c.flow[Chunk.idx(x&15,y,z&15)] = (byte)lv;
        c.meshDirty = true; c.version++;
    }
    /** Level-based fluid: falls, spreads up to 7 cells, recedes when unsupported. */
    public void tickFluid() {
        int budget = 500;
        while (budget-- > 0 && !fluidQueue.isEmpty()) {
            FPos p = fluidQueue.poll();
            int x=p.x(), y=p.y(), z=p.z();
            if (getBlock(x,y,z) != Blocks.WATER) continue;
            int lv = flowAt(x,y,z);
            int below = getBlock(x,y-1,z);
            if (below == Blocks.AIR || Blocks.cross(below)) {
                setBlockNoRelight(x,y-1,z,Blocks.WATER); setFlow(x,y-1,z,8);
                scheduleFluid(x,y-1,z); continue;
            }
            if (below == Blocks.WATER) scheduleFluid(x,y-1,z);
            boolean fed = getBlock(x,y+1,z) == Blocks.WATER || lv >= 8;
            if (!fed) {
                int best = 0;
                for (int d=0;d<4;d++) best = Math.max(best, flowAt(x+FX[d],y,z+FZ[d]));
                if (best <= lv) { setBlockNoRelight(x,y,z,Blocks.AIR); continue; }
                setFlow(x,y,z,best-1); lv = best-1;
            }
            if (lv > 1 && (Blocks.solid(below) || below == Blocks.WATER)) {
                for (int d=0;d<4;d++) {
                    int nx=x+FX[d], nz=z+FZ[d], nid=getBlock(nx,y,nz);
                    if (nid == Blocks.AIR || Blocks.cross(nid)) {
                        setBlockNoRelight(nx,y,nz,Blocks.WATER); setFlow(nx,y,nz,lv-1);
                        scheduleFluid(nx,y,nz);
                    } else if (nid == Blocks.WATER && flowAt(nx,y,nz) < lv-1) {
                        setFlow(nx,y,nz,lv-1); scheduleFluid(nx,y,nz);
                    }
                }
            }
        }
    }
    private static final class LightQueue {
        int[] xs = new int[1 << 16], ys = new int[1 << 16], zs = new int[1 << 16];
        int head, tail;
        void clear() { head = tail = 0; }
        void add(int x, int y, int z) {
            if (tail == xs.length) {
                int nl = xs.length * 2;
                xs = java.util.Arrays.copyOf(xs, nl);
                ys = java.util.Arrays.copyOf(ys, nl);
                zs = java.util.Arrays.copyOf(zs, nl);
            }
            xs[tail] = x; ys[tail] = y; zs[tail] = z; tail++;
        }
    }

    private final LightQueue skyQ = new LightQueue(), blkQ = new LightQueue();
    private final HashSet<Chunk> touched = new HashSet<>();

    public World(long seed) { this.seed = seed; this.gen = new WorldGen(seed); }

    public Chunk chunkAt(int cx, int cz) { return map.get(Chunk.key(cx, cz)); }

    public int getBlock(int x, int y, int z) {
        if (y < 0) return Blocks.BEDROCK;
        if (y > 255) return Blocks.AIR;
        Chunk c = chunkAt(x >> 4, z >> 4);
        if (c == null || !c.hasData) return -1;
        return c.blocks[Chunk.idx(x & 15, y, z & 15)] & 0xFF;
    }

    public int getSky(int x, int y, int z) {
        if (y > 255) return 15;
        if (y < 0) return 0;
        Chunk c = chunkAt(x >> 4, z >> 4);
        return c == null || !c.hasData ? 15 : c.sky[Chunk.idx(x & 15, y, z & 15)];
    }

    public int getBlk(int x, int y, int z) {
        if (y < 0 || y > 255) return 0;
        Chunk c = chunkAt(x >> 4, z >> 4);
        return c == null || !c.hasData ? 0 : c.blk[Chunk.idx(x & 15, y, z & 15)];
    }

    public boolean isSolid(int x, int y, int z) {
        return Blocks.solid(getBlock(x, y, z));
    }
    /** Replicate a cell edit into every field whose lattice touches it. */
    public void applyEdit(int wx, int wy, int wz, boolean solid) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Chunk c = chunkAt((wx >> 4) + dx, (wz >> 4) + dz);
            if (c == null || !c.hasData) continue;
            if (c.field == null) c.field = bf.field.DensityField.generate(gen, c.cx, c.cz);
            c.field.setOverride(wx, wy, wz, solid);
            c.smoothDirty = true;
        }
    }

    /** Sphere-march the field. Returns {hitCell, prevCell} or null. */
    public int[] raycastSmooth(double ox, double oy, double oz,
                               double dx, double dy, double dz, double max) {
        double t = 0;
        int px = (int) Math.floor(ox), py = (int) Math.floor(oy), pz = (int) Math.floor(oz);
        for (int i = 0; i < 220 && t < max; i++) {
            double x = ox + dx*t, y = oy + dy*t, z = oz + dz*t;
            int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
            Chunk c = chunkAt(bx >> 4, bz >> 4);
            if (c == null || !c.hasData || c.field == null) return null;
            float d = c.field.sampleTrilin(x, y, z);
            if (d < 0.03f) return new int[]{bx, by, bz, px, py, pz};
            px = bx; py = by; pz = bz;
            t += Math.max(0.02, d * 0.8);
        }
        return null;
    }
    public void setBlock(int x, int y, int z, int id) {
        if (y < 0 || y > 255) return;
        Chunk c = chunkAt(x >> 4, z >> 4);
        if (c == null || !c.hasData) return;
        int i = Chunk.idx(x & 15, y, z & 15);
        if ((c.blocks[i] & 0xFF) == id) return;
        c.blocks[i] = (byte) id;
        c.flow[i] = (byte)(id == Blocks.WATER ? 8 : 0);
        c.version++;
        for (int d = 0; d < 4; d++) {
            int nx = x + FX[d], nz = z + FZ[d];
            if (getBlock(nx, y, nz) == Blocks.WATER) scheduleFluid(nx, y, nz);
        }
        if (getBlock(x, y + 1, z) == Blocks.WATER) scheduleFluid(x, y + 1, z);
        int top = 0;
        for (int yy = 255; yy >= 0; yy--) {
            if (Blocks.solid(c.blocks[Chunk.idx(x & 15, yy, z & 15)] & 0xFF)) { top = yy; break; }
        }
        c.height[(z & 15) * 16 + (x & 15)] = top;
        relightRegion(x, z);
        if (smooth) applyEdit(x, y, z, Blocks.solid(id));
        if (id == Blocks.WATER) scheduleFluid(x, y, z);
        if (getBlock(x, y + 1, z) == Blocks.WATER) scheduleFluid(x, y + 1, z);
    }

    /** Equalize light across a newly generated chunk's borders (both directions, both channels). */
    public void stitch(Chunk c) {
        for (int ch = 0; ch < 2; ch++) {
            LightQueue q = ch == 0 ? skyQ : blkQ;
            q.clear(); touched.clear();
            for (int s = 0; s < 4; s++) for (int a = 0; a < 16; a++) for (int y = 0; y < 256; y++) {
                int x, z, nx, nz;
                if (s == 0)      { x = c.cx * 16;      z = c.cz * 16 + a;  nx = x - 1; nz = z; }
                else if (s == 1) { x = c.cx * 16 + 15; z = c.cz * 16 + a;  nx = x + 1; nz = z; }
                else if (s == 2) { x = c.cx * 16 + a;  z = c.cz * 16;      nx = x;     nz = z - 1; }
                else             { x = c.cx * 16 + a;  z = c.cz * 16 + 15; nx = x;     nz = z + 1; }
                Chunk n = chunkAt(nx >> 4, nz >> 4);
                if (n == null || !n.hasData) continue;
                int i = Chunk.idx(x & 15, y, z & 15), ni = Chunk.idx(nx & 15, y, nz & 15);
                byte[] A = ch == 0 ? c.sky : c.blk, B = ch == 0 ? n.sky : n.blk;
                int la = A[i], lb = B[ni];
                int opA = Blocks.opacity(c.blocks[i] & 0xFF), opB = Blocks.opacity(n.blocks[ni] & 0xFF);
                if (la - Math.max(1, opB) > lb) q.add(x, y, z);
                if (lb - Math.max(1, opA) > la) q.add(nx, y, nz);
            }
            runQueue(ch);
            finishLight();
        }
        c.stitched = true;
    }

    /**
     * Provably-correct local relight after an edit: light travels at most 15 blocks, so recomputing
     * a 31x31-column region (vertical beams + BFS re-seeded from region sources and the border ring)
     * is exact. ~3-6 ms; replaced by incremental removal/add in M2 if profiling demands.
     */
    private void relightRegion(int wx, int wz) {
        skyQ.clear(); blkQ.clear(); touched.clear();
        final int R = 15;
        for (int x = wx - R; x <= wx + R; x++) for (int z = wz - R; z <= wz + R; z++) {
            Chunk c = chunkAt(x >> 4, z >> 4);
            if (c == null || !c.hasData) continue;
            int lx = x & 15, lz = z & 15, l = 15;
            for (int y = 255; y >= 0; y--) {
                int i = Chunk.idx(lx, y, lz);
                int id = c.blocks[i] & 0xFF;
                int op = Blocks.opacity(id);
                if (op >= 15) l = 0; else l = Math.max(0, l - op);
                c.sky[i] = (byte) l;
                int bl = Blocks.light(id);
                c.blk[i] = (byte) bl;
                if (l > 1) skyQ.add(x, y, z);
                if (bl > 1) blkQ.add(x, y, z);
            }
            touched.add(c);
        }
        for (int x = wx - R - 1; x <= wx + R + 1; x++) for (int z = wz - R - 1; z <= wz + R + 1; z++) {
            if (x != wx - R - 1 && x != wx + R + 1 && z != wz - R - 1 && z != wz + R + 1) continue;
            Chunk c = chunkAt(x >> 4, z >> 4);
            if (c == null || !c.hasData) continue;
            int lx = x & 15, lz = z & 15;
            for (int y = 0; y < 256; y++) {
                int i = Chunk.idx(lx, y, lz);
                if (c.sky[i] > 1) skyQ.add(x, y, z);
                if (c.blk[i] > 1) blkQ.add(x, y, z);
            }
        }
        runQueue(0);
        runQueue(1);
        finishLight();
    }

    private void runQueue(int ch) {
        LightQueue q = ch == 0 ? skyQ : blkQ;
        int cxc = Integer.MIN_VALUE, czc = 0;
        Chunk cc = null;
        while (q.head < q.tail) {
            int x = q.xs[q.head], y = q.ys[q.head], z = q.zs[q.head];
            q.head++;
            int cx = x >> 4, cz = z >> 4;
            if (cx != cxc || cz != czc) { cc = chunkAt(cx, cz); cxc = cx; czc = cz; }
            if (cc == null || !cc.hasData) continue;
            int l = ch == 0 ? cc.sky[Chunk.idx(x & 15, y, z & 15)] : cc.blk[Chunk.idx(x & 15, y, z & 15)];
            if (l <= 1) continue;
            for (int d = 0; d < 6; d++) {
                int nx = x + DX[d], ny = y + DY[d], nz = z + DZ[d];
                if (ny < 0 || ny > 255) continue;
                int ncx = nx >> 4, ncz = nz >> 4;
                Chunk nc = (ncx == cx && ncz == cz) ? cc : chunkAt(ncx, ncz);
                if (nc == null || !nc.hasData) continue;
                int ni = Chunk.idx(nx & 15, ny, nz & 15);
                int op = Blocks.opacity(nc.blocks[ni] & 0xFF);
                if (op >= 15) continue;
                int nl = l - Math.max(1, op);
                byte[] arr = ch == 0 ? nc.sky : nc.blk;
                if (nl > arr[ni]) {
                    arr[ni] = (byte) nl;
                    touched.add(nc);
                    q.add(nx, ny, nz);
                }
            }
        }
    }

    private void finishLight() {
        for (Chunk c : touched) {
            c.meshDirty = true;
            c.lightVersion++;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                Chunk n = chunkAt(c.cx + dx, c.cz + dz);
                if (n != null && n.hasData) { n.meshDirty = true; n.lightVersion++; }
            }
        }
        touched.clear();
    }
}