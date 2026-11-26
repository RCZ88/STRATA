package bf.world;

import bf.gfx.Renderer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Streaming pipeline. Workers: generation (pure) + meshing (captured snapshots).
 * All map mutation, lighting, and GL uploads: main thread. Version counters kill stale meshes.
 */
public final class ChunkManager {
    private final World world;
    private final WorldGen gen;
    private final Renderer renderer;
    private final int rd;
    private final int threads;
    private final ExecutorService pool;
    private final ConcurrentLinkedQueue<Runnable> done = new ConcurrentLinkedQueue<>();
    private final int[][] offsets;
    private int genInFlight, lastCx, lastCz;

    public ChunkManager(World world, Renderer renderer, int rd) {
        this.world = world;
        this.gen = world.gen;
        this.renderer = renderer;
        this.rd = rd;
        this.threads = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() - 2));
        this.pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "bf-worker");
            t.setDaemon(true);
            return t;
        });
        List<int[]> off = new ArrayList<>();
        int R = rd + 1;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) off.add(new int[]{dx, dz});
        off.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        offsets = off.toArray(new int[0][]);
    }

    public void ensureSpawn() {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Chunk c = new Chunk(dx, dz);
            world.gen.generate(c);
            c.hasData = true;
            world.map.put(Chunk.key(dx, dz), c);
        }
        world.stitch(world.chunkAt(0, 0));
    }

    private boolean neighborsReady(int cx, int cz) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Chunk n = world.chunkAt(cx + dx, cz + dz);
            if (n == null || !n.hasData) return false;
        }
        return true;
    }

    public void update(double px, double pz) {
        int ccx = (int) Math.floor(px / 16.0), ccz = (int) Math.floor(pz / 16.0);
        lastCx = ccx; lastCz = ccz;

        // 1. Unload
        Iterator<Map.Entry<Long, Chunk>> it = world.map.entrySet().iterator();
        while (it.hasNext()) {
            Chunk c = it.next().getValue();
            if (Math.max(Math.abs(c.cx - ccx), Math.abs(c.cz - ccz)) > rd + 2) {
                renderer.deleteChunk(c);
                it.remove();
            }
        }

        // 2. Submit generation (data ring = rd+1)
        for (int[] o : offsets) {
            if (genInFlight >= threads * 2) break;
            int cx = ccx + o[0], cz = ccz + o[1];
            long key = Chunk.key(cx, cz);
            if (world.map.containsKey(key)) continue;
            Chunk c = new Chunk(cx, cz);
            world.map.put(key, c);
            genInFlight++;
                pool.submit(() -> {
                    gen.generate(c);
                    done.add(() -> {
                        genInFlight--;
                        if (world.map.get(key) == c) c.hasData = true;
                    });
                });
        }

        // 3. Border light stitching (budgeted)
        int stitchBudget = 3;
        for (Chunk c : world.map.values()) {
            if (stitchBudget <= 0) break;
            if (c.hasData && !c.stitched && neighborsReady(c.cx, c.cz)) {
                world.stitch(c);
                stitchBudget--;
            }
        }

        // 4. Submit meshing (budgeted)
        int meshBudget = 8;
        for (Chunk c : world.map.values()) {
            if (meshBudget <= 0) break;
            if (!c.hasData || !c.stitched || c.meshPending) continue;
            if (!c.meshDirty && c.meshed) continue;
            if (Math.max(Math.abs(c.cx - ccx), Math.abs(c.cz - ccz)) > rd) continue;
            if (!neighborsReady(c.cx, c.cz)) continue;

            Chunk[] view = new Chunk[9];
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                view[(dz + 1) * 3 + (dx + 1)] = world.chunkAt(c.cx + dx, c.cz + dz);
            long ver = c.version, lver = c.lightVersion;
            long key = Chunk.key(c.cx, c.cz);
            c.meshPending = true;
            meshBudget--;
            pool.submit(() -> {
                Mesher.MeshResult r = new Mesher(view).mesh();
                done.add(() -> {
                    c.meshPending = false;
                    if (world.map.get(key) == c) {
                        renderer.upload(c, r);
                        c.meshed = true;
                        c.meshDirty = c.version != ver || c.lightVersion != lver;
                    }
                });
            });
        }
        // ---- U2: smooth pipeline (only when smooth mode is on; block mesh stays as fallback) ----
        if (renderer.smoothMode) {
            int sbudget = 4;
            for (Chunk c : world.map.values()) {
                if (sbudget <= 0) break;
                if (!c.hasData || c.smoothPending) continue;
                if (c.cntS > 0 && !c.smoothDirty) continue;
                if (Math.max(Math.abs(c.cx - ccx), Math.abs(c.cz - ccz)) > rd) continue;
                c.smoothPending = true; sbudget--;
                final long skey = Chunk.key(c.cx, c.cz);
                pool.submit(() -> {
                    if (c.field == null) c.field = bf.field.DensityField.generate(world.gen, c.cx, c.cz);
                    SurfaceNets.Result r = SurfaceNets.mesh(gen, c, c.field);
                    done.add(() -> {
                        c.smoothPending = false;
                        if (world.map.get(skey) == c) {
                            renderer.uploadSmooth(c, r.verts(), r.indices());
                            c.smoothDirty = false;
                        }
                    });
                });
            }
        }

        // 5. Completions (GL uploads on main thread, budgeted)
        int runBudget = 10;
        Runnable task;
        while (runBudget-- > 0 && (task = done.poll()) != null) task.run();
    }

    public void shutdown() { pool.shutdownNow(); }
}