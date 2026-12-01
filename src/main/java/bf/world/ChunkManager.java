package bf.world;

import bf.debug.PerfTrace;
import bf.gfx.Renderer;
import bf.world.save.SaveManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Streams chunks around the player through the TERRAIN -> DECORATED -> LIT -> MESHED pipeline.
 *
 * Phase 1B additions (kept):
 *  - edge-aware water wake-up on generation (border-active liquid only);
 *  - save-restore chunks skip decorate();
 *  - modified chunks are flushed to the database BEFORE they unload.
 *
 * Phase 2A: background meshing. CPU vertex-array building (Mesher) runs on
 * a fixed daemon pool ("strata-mesher", cores/2 threads) over IMMUTABLE
 * MeshSnapshot copies of the 3x3 chunk neighborhood; the render thread
 * drains finished buffers and uploads them to OpenGL under a strict ~2
 * ms/frame budget. No more chunk-edit / exploration micro-stutters.
 * A deterministic synchronous fallback (syncMeshing=true, used by HeadlessTest)
 * keeps every build verifiable without threads.
 *
 * Wave 2: the dead smooth-mode branch is gone - every mesh goes through
 * Mesher.buildBlock (the unified fractional-height pipeline).
 */
public final class ChunkManager {
    private final World world;
    /** Nullable for headless runs (no GL context): finished meshes are marked
     *  directly instead of uploaded. */
    private final Renderer renderer;
    private final SaveManager save;   // nullable: headless runs pass null
    private int radius;

    // ------------------------------------------------------------------ async mesher

    /** A completed CPU mesh waiting for its GPU upload on the render thread. */
    public static final class MeshResult {
        public final long key;
        public final Chunk chunk;         // the live chunk the snapshot was taken from
        public final Mesher.Buf[] bufs;
        MeshResult(long key, Chunk chunk, Mesher.Buf[] bufs) { this.key = key; this.chunk = chunk; this.bufs = bufs; }
    }

    private final ConcurrentLinkedQueue<MeshResult> finished = new ConcurrentLinkedQueue<>();
    private final Set<Long> inFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private ExecutorService mesherPool;
    private final AtomicInteger poolThreadNo = new AtomicInteger();
    // ---- Phase 3D: zero-GC remeshing ----
    /** Bounded pool of reusable 3x3 MeshSnapshot buffers (~16). Worker jobs lease
     *  one, build into CPU buffers, then hand the snapshot back - multi-chunk
     *  structural collapses and fluid cascades no longer allocate ~13 MB of
     *  snapshot arrays per burst. Oversubscribed jobs fall back to allocation. */
    public static final int SNAPSHOT_POOL_SIZE = 16;
    private final ConcurrentLinkedQueue<MeshSnapshot> snapshotPool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger snapshotsLeased = new AtomicInteger();
    public int diagPoolHits, diagPoolMisses;
    /** Upload budget per frame (nanos). */
    private static final long UPLOAD_BUDGET_NS = 2_000_000L;
    public int diagSubmitted, diagUploaded, diagDropped;
    /** Deterministic no-thread mode (HeadlessTest). */
    public final boolean syncMeshing;

    // ------------------------------------------------------------------ G1.3 async generation

    /** G1.3: chunk GENERATION (terrain + decorate + light) on the
     *  "strata-gen" worker pool. The main thread only SUBMITS nearest-first
     *  tasks (microseconds) - the heavy density field, structure stamping and
     *  light bake happen off the render/sim thread, so a teleport fills the
     *  load radius in a fraction of the old 3 ms/frame trickle (which needed
     *  3+ seconds for a 8-radius ring). Disabled by default: Main enables it
     *  after boot; HeadlessTest drives the deterministic synchronous path. */
    private volatile boolean asyncGen;
    private ExecutorService genPool;
    private final Set<Long> genInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final AtomicInteger genThreadNo = new AtomicInteger();
    /** G1.3 telemetry: terrain chunks built / decorated+lit by workers. */
    public int diagGenTerrain, diagGenDecorated;

    /** Enables the background generation pool (Main calls once at boot). */
    public void enableAsyncGen() {
        asyncGen = true;
        ensureGenPool();
    }

    public boolean asyncGen() { return asyncGen; }

    /** In-flight generation tasks (watchdog / F3 telemetry). */
    public int pendingGenJobs() { return genInFlight.size(); }

    private void ensureGenPool() {
        if (!asyncGen || genPool != null) return;
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2 - 1));
        genPool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "strata-gen-" + genThreadNo.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
        System.out.println("[gen] async generation pool ready (" + threads + " thread"
                + (threads == 1 ? "" : "s") + ")");
    }

    /** One TERRAIN task: generate + (optional) save-image overlay + publish.
     *  Writes only the new chunk's arrays; the map publication is the
     *  happens-before edge so readers never see a half-filled column. */
    private void submitTerrainTask(int cx, int cz) {
        long key = Chunk.key(cx, cz);
        if (world.map.get(key) != null) return;             // already generated
        if (!genInFlight.add(key)) return;                  // already queued
        ensureGenPool();
        genPool.submit(() -> {
            try {
                if (world.map.get(key) != null) return;
                Chunk c = new Chunk(cx, cz);
                world.gen.generateTerrain(c);
                if (world.savedChunks != null) {
                    synchronized (world.savedChunks) {
                        byte[] img = world.savedChunks.remove(key);
                        if (img != null) world.applySavedImage(c, img);
                    }
                }
                if (world.savedExtras != null) {
                    synchronized (world.savedExtras) {
                        SaveManager.ChunkExtras e = world.savedExtras.remove(key);
                        if (e != null) {
                            world.ghosts.restoreChunk(c, e.placed, e.ghosts);
                            if (e.shapeData != null) c.shapeData = e.shapeData;
                            if (e.fracHeight != null) c.fracHeight = e.fracHeight;
                        }
                    }
                }
                world.map.put(key, c);
                diagGenTerrain++;
            } catch (Throwable t) {
                System.err.println("[gen] terrain task failed for " + cx + "," + cz + ": " + t);
            } finally {
                genInFlight.remove(key);
            }
        });
    }

    /** One DECORATE task: stamps features/structures (genLock - the world
     *  anchor lists + the structural pre-bake scratch are serialized), wakes
     *  border water (fluidLock) and bakes light (lightLock). Requires all 8
     *  neighbors at TERRAIN+; if one is still generating the task exits and
     *  update() resubmits it next frame. */
    private void submitDecorateTask(Chunk c) {
        long key = Chunk.key(c.cx, c.cz);
        if (c.stage != Chunk.Stage.TERRAIN) return;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (world.chunk(c.cx + dx, c.cz + dz) == null) return;   // neighbors not yet in
            }
        if (!genInFlight.add(key)) return;
        ensureGenPool();
        genPool.submit(() -> {
            try {
                Chunk live = world.map.get(key);
                if (live == null || live.stage != Chunk.Stage.TERRAIN) return;
                synchronized (world.genLock) {
                    world.gen.decorate(live);
                    world.wakeGeneratedWater(live, true);
                }
                synchronized (world.lightLock) {
                    world.initLight(live);
                }
                diagGenDecorated++;
            } catch (Throwable t) {
                System.err.println("[gen] decorate task failed for " + c.cx + "," + c.cz + ": " + t);
            } finally {
                genInFlight.remove(key);
            }
        });
    }

    /** One LIGHT task (save-image restores publish at DECORATED and skip
     *  decorate()): the light bake alone, under the shared lightLock. */
    private void submitLightTask(Chunk c) {
        long key = Chunk.key(c.cx, c.cz);
        if (c.stage != Chunk.Stage.DECORATED) return;
        if (!genInFlight.add(key)) return;
        ensureGenPool();
        genPool.submit(() -> {
            try {
                Chunk live = world.map.get(key);
                if (live == null || live.stage != Chunk.Stage.DECORATED) return;
                synchronized (world.lightLock) {
                    world.initLight(live);
                }
                diagGenDecorated++;
            } catch (Throwable t) {
                System.err.println("[gen] light task failed for " + c.cx + "," + c.cz + ": " + t);
            } finally {
                genInFlight.remove(key);
            }
        });
    }

    public ChunkManager(World world, Renderer renderer, int radius) {
        this(world, renderer, radius, null, false);
    }

    public ChunkManager(World world, Renderer renderer, int radius, SaveManager save) {
        this(world, renderer, radius, save, false);
    }

    public ChunkManager(World world, Renderer renderer, int radius, SaveManager save, boolean syncMeshing) {
        this.world = world;
        this.renderer = renderer;
        this.radius = radius;
        this.save = save;
        this.syncMeshing = syncMeshing;
    }

    /** Headless constructor (no GL, no save, async pool, deterministic test target). */
    public ChunkManager(World world, int radius) {
        this(world, null, radius, null, false);
    }

    private void ensurePool() {
        if (syncMeshing || mesherPool != null) return;
        // PART 2: bounded pool - max(1, min(4, cores/2 - 1)) mesher threads at
        // NORM_PRIORITY-1. The unbounded cores/2 pool (11 threads on a
        // 22-core box) over-scheduled the CPU during worldgen bursts and
        // starved the main-thread slice, feeding the <5 s freezes.
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2 - 1));
        mesherPool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "strata-mesher-" + poolThreadNo.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
        System.out.println("[mesher] async pool ready (" + threads + " thread" + (threads == 1 ? "" : "s") + ")");
    }

    /** Leases a snapshot: pooled refill when one is free, else allocates. */
    private MeshSnapshot leaseSnapshot(Chunk c) {
        MeshSnapshot pooled = snapshotPool.poll();
        if (pooled != null) {
            diagPoolHits++;
            return pooled.refill(world, c);
        }
        diagPoolMisses++;
        snapshotsLeased.incrementAndGet();
        return MeshSnapshot.of(world, c);
    }

    /** Returns a spent snapshot to the pool (bounded; extras are dropped for GC). */
    private void releaseSnapshot(MeshSnapshot s) {
        if (snapshotPool.size() < SNAPSHOT_POOL_SIZE) snapshotPool.add(s);
        else snapshotsLeased.decrementAndGet();
    }

    public int pooledSnapshots() { return snapshotPool.size(); }

    /** Schedules mesh building for one LIT chunk with LIT neighbors. */
    private void submitMesh(Chunk c) {
        long key = Chunk.key(c.cx, c.cz);
        if (!inFlight.add(key)) return;   // already queued / building
        ensurePool();
        PerfTrace.enter(PerfTrace.MESH_SNAPSHOT);
        MeshSnapshot snap = leaseSnapshot(c);
        PerfTrace.exit(PerfTrace.MESH_SNAPSHOT);
        Chunk center = snap.centerChunk();
        if (syncMeshing) {
            Mesher.Buf[] b = Mesher.buildBlock(snap, center);
            if (renderer != null) renderer.uploadBuffers(key, c, b);
            else markMeshed(c);
            inFlight.remove(key);
            diagSubmitted++;
            releaseSnapshot(snap);
            return;
        }
        diagSubmitted++;
        mesherPool.submit(() -> {
            try {
                Mesher.Buf[] b = Mesher.buildBlock(snap, center);
                finished.add(new MeshResult(key, c, b));
            } catch (Throwable t) {
                System.err.println("[mesher] job failed for chunk " + c.cx + "," + c.cz + ": " + t);
                inFlight.remove(key);   // let a later frame retry
            } finally {
                releaseSnapshot(snap);   // Phase 3D: buffer returns to the pool
            }
        });
    }

    private void markMeshed(Chunk c) {
        c.meshDirty = false;
        c.stage = Chunk.Stage.MESHED;
    }

    /** Render thread: drains finished CPU meshes into GPU buffers under the
     *  ~2 ms frame budget. Results for unloaded chunks are dropped. */
    private void drainFinished() {
        if (finished.isEmpty()) return;
        long deadline = System.nanoTime() + UPLOAD_BUDGET_NS;
        PerfTrace.enter(PerfTrace.VBO_UPLOAD);
        MeshResult r;
        while ((r = finished.poll()) != null) {
            inFlight.remove(r.key);
            diagUploaded++;
            Chunk live = world.map.get(r.key);
            if (live == null || live != r.chunk) { diagDropped++; continue; }   // unloaded while building
            if (renderer != null) renderer.uploadBuffers(r.key, r.chunk, r.bufs);
            else markMeshed(r.chunk);
            if (System.nanoTime() >= deadline) break;
        }
        PerfTrace.exit(PerfTrace.VBO_UPLOAD);
    }

    // ------------------------------------------------------------------ streaming

    public void setRadius(int r) {
        radius = Math.max(2, Math.min(16, r));
        // drop chunks now out of range
        List<Long> remove = new ArrayList<>();
        for (Chunk c : world.map.values()) {
            if (Math.max(Math.abs(c.cx - lastCx), Math.abs(c.cz - lastCz)) > radius + 2) remove.add(Chunk.key(c.cx, c.cz));
        }
        for (Long k : remove) {
            Chunk c = world.map.remove(k);
            if (c != null) {
                if (save != null) save.saveIfModified(c);
                if (renderer != null) renderer.deleteChunk(c);
            }
        }
    }

    public int radius() { return radius; }

    private int lastCx = Integer.MAX_VALUE, lastCz = Integer.MAX_VALUE;

    /** Creates a chunk with terrain; overlays the saved image when the save
     *  database has one for it (restore path skips decorate() entirely). */
    private Chunk createChunk(int cx, int cz) {
        Chunk c = new Chunk(cx, cz);
        world.gen.generateTerrain(c);
        if (world.savedChunks != null) {
            byte[] img = world.savedChunks.remove(Chunk.key(cx, cz));
            if (img != null) world.applySavedImage(c, img);
        }
        // Phase 3D: restore player-placed provenance + reconstruction ghosts (v3 DB)
        if (world.savedExtras != null) {
            SaveManager.ChunkExtras e = world.savedExtras.remove(Chunk.key(cx, cz));
            if (e != null) {
                world.ghosts.restoreChunk(c, e.placed, e.ghosts);
                // Phase 9 v5: restore the non-cube shape sidecar
                if (e.shapeData != null) c.shapeData = e.shapeData;
                // Wave 1 v7: restore the fractional-height sidecar (null on v6
                // rows = every cell full 8/8, the legacy default)
                if (e.fracHeight != null) c.fracHeight = e.fracHeight;
            }
        }
        world.map.put(Chunk.key(cx, cz), c);
        return c;
    }

    /** Forces the spawn area (3x3 chunks) through the whole pipeline synchronously. */
    public void ensureSpawn() {
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Chunk c = world.chunk(dx, dz);
                if (c == null) c = createChunk(dx, dz);
                decorateAround(dx, dz);
                if (c.stage == Chunk.Stage.DECORATED) world.wakeGeneratedWater(c, true);
                if (c.stage != Chunk.Stage.LIT && c.stage.ordinal() < 3) world.initLight(c);
            }
    }

    /** G4.5: forces the 5x5 chunk block around a world position through the
     *  FULL pipeline (terrain -> decorate/stamp -> light) synchronously - the
     *  /tp landmark path stamps its destination BEFORE the player lands. */
    public void ensureAreaLIT(int wx, int wz) {
        int ccx = Math.floorDiv(wx, 16), ccz = Math.floorDiv(wz, 16);
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                Chunk c = world.chunk(ccx + dx, ccz + dz);
                if (c == null) c = createChunk(ccx + dx, ccz + dz);
                decorateAround(ccx + dx, ccz + dz);
                if (c.stage == Chunk.Stage.DECORATED) world.wakeGeneratedWater(c, true);
                if (c.stage != Chunk.Stage.LIT && c.stage.ordinal() < 3) world.initLight(c);
            }
    }

    private void decorateAround(int cx, int cz) {
        Chunk c = world.chunk(cx, cz);
        if (c == null || c.stage == Chunk.Stage.EMPTY) return;
        // decorate requires all 8 neighbors to have terrain
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Chunk n = world.chunk(cx + dx, cz + dz);
                if (n == null) createChunk(cx + dx, cz + dz);
            }
        if (c.stage == Chunk.Stage.TERRAIN) {
            world.gen.decorate(c);
            // STRATA Phase 1B: enqueue ONLY border-active generated liquid
            // (open air / lower-level neighbor). Ocean interiors stay dormant.
            world.wakeGeneratedWater(c, true);
        }
    }

    public void update(double px, double pz) {
        int ccx = Math.floorDiv((int) Math.floor(px), 16);
        int ccz = Math.floorDiv((int) Math.floor(pz), 16);
        lastCx = ccx; lastCz = ccz;

        // PART 2: finished async meshes -> GPU (2 ms budget) FIRST so uploads
        // pace with builds
        drainFinished();

        // unload distant chunks
        if (world.map.size() > (radius * 2 + 3) * (radius * 2 + 3) + 64) {
            List<Chunk> far = new ArrayList<>();
            for (Chunk c : world.map.values()) {
                if (Math.max(Math.abs(c.cx - ccx), Math.abs(c.cz - ccz)) > radius + 2) far.add(c);
            }
            far.sort(Comparator.comparingLong((Chunk c) -> -Math.abs(c.cx - ccx) - Math.abs(c.cz - ccz)));
            for (int i = 0; i < Math.min(8, far.size()); i++) {
                Chunk c = far.get(i);
                world.map.remove(Chunk.key(c.cx, c.cz));
                if (save != null) save.saveIfModified(c);   // edits survive unloading
                if (renderer != null) renderer.deleteChunk(c);
            }
        }

        // candidate rings around player, nearest first
        List<int[]> wanted = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++)
                if (dx * dx + dz * dz <= radius * radius + radius) wanted.add(new int[]{ccx + dx, ccz + dz, dx * dx + dz * dz});
        wanted.sort(Comparator.comparingInt(a -> a[2]));

        if (asyncGen) {
            // ---- G1.3: nearest-first TASK SUBMISSION ONLY (the heavy work is
            // on the strata-gen pool; the main thread stays free for the
            // render loop). TERRAIN tasks for missing chunks, DECORATE tasks
            // for bare terrain (their own submission creates the missing
            // neighbor terrain tasks first). The budget counts SUBMISSIONS,
            // not iterations - already-complete chunks must never starve the
            // outer wanted ring (the "48 interior chunks eat the budget every
            // frame and the ring never generates" bug).
            int submitBudget = 48;
            for (int[] w : wanted) {
                int cx = w[0], cz = w[1];
                Chunk c = world.chunk(cx, cz);
                if (c == null) {
                    if (submitBudget-- <= 0) break;
                    submitTerrainTask(cx, cz);
                } else if (c.stage == Chunk.Stage.TERRAIN) {
                    if (submitBudget-- <= 0) break;
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dz == 0) continue;
                            if (world.chunk(cx + dx, cz + dz) == null) submitTerrainTask(cx + dx, cz + dz);
                        }
                    submitDecorateTask(c);
                } else if (c.stage == Chunk.Stage.DECORATED) {
                    if (submitBudget-- <= 0) break;
                    submitLightTask(c);   // save-image restores skip decorate()
                }
                if (c != null && c.stage == Chunk.Stage.LIT && c.meshDirty) {
                    if (neighborsLit(cx, cz)) submitMesh(c);   // async (or sync in fallback mode)
                }
            }
        } else {
        // PART 2: TIME-budgeted streaming with SPLIT phase budgets so the
        // watchdog phase graph can prove each one stays cheap on its own:
        // chunk GENERATION+DECORATION <= 3 ms, LIGHTING <= 2 ms (both were a
        // shared 6 ms pool before, which let lighting steal gen time).
        final long genDeadline = System.nanoTime() + 3_000_000L;
        final long lightDeadline = System.nanoTime() + 2_000_000L;
        int ops = 0;
        for (int[] w : wanted) {
            int cx = w[0], cz = w[1];
            Chunk c = world.chunk(cx, cz);
            if (c == null) {
                if (System.nanoTime() >= genDeadline && ops > 0) break;
                PerfTrace.enter(PerfTrace.CHUNK_GEN);
                createChunk(cx, cz);
                PerfTrace.exit(PerfTrace.CHUNK_GEN);
                ops++;
                continue;
            }
            if (c.stage == Chunk.Stage.TERRAIN) {
                if (System.nanoTime() >= genDeadline && ops > 0) break;
                PerfTrace.enter(PerfTrace.CHUNK_GEN);
                decorateAround(cx, cz);
                PerfTrace.exit(PerfTrace.CHUNK_GEN);
                ops++;
            }
            if (c.stage == Chunk.Stage.DECORATED) {
                if (System.nanoTime() >= lightDeadline && ops > 0) break;
                PerfTrace.enter(PerfTrace.LIGHTING);
                world.initLight(c);
                PerfTrace.exit(PerfTrace.LIGHTING);
                ops++;
            }
            if (c.stage == Chunk.Stage.LIT && c.meshDirty) {
                if (neighborsLit(cx, cz)) submitMesh(c);   // async (or sync in fallback mode)
            }
        }
        }   // end synchronous generation path

        // remesh dirty chunks (edits, relights) - nearest first, time-boxed
        final long remeshDeadline = System.nanoTime() + 5_000_000L;
        List<Chunk> dirty = new ArrayList<>();
        for (Chunk c : world.map.values()) {
            if (c.meshDirty && Math.max(Math.abs(c.cx - ccx), Math.abs(c.cz - ccz)) <= radius + 1
                    && c.stage.ordinal() >= Chunk.Stage.DECORATED.ordinal()) dirty.add(c);
        }
        dirty.sort(Comparator.comparingLong((Chunk c) -> Math.abs(c.cx - ccx) + Math.abs(c.cz - ccz)));
        int remeshBudget = 8;
        for (Chunk c : dirty) {
            if (remeshBudget-- <= 0) break;
            if (System.nanoTime() >= remeshDeadline) break;
            if (neighborsLit(c.cx, c.cz)) submitMesh(c);
        }
    }

    private boolean neighborsLit(int cx, int cz) {
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Chunk n = world.chunk(cx + dx, cz + dz);
                if (n == null || n.stage.ordinal() < Chunk.Stage.LIT.ordinal()) return false;
            }
        return true;
    }

    // ------------------------------------------------------------------ PART 1 telemetry accessors

    /** Mesh jobs queued or building right now (watchdog / overlay / log). */
    public int pendingMeshJobs() { return inFlight.size(); }

    /** Finished CPU meshes waiting for their GPU upload. */
    public int pendingUploads() { return finished.size(); }

    /** Chunks currently flagged for remesh (edit / relight backlog). */
    public int dirtyMeshCount() {
        int n = 0;
        for (Chunk c : world.map.values()) if (c.meshDirty) n++;
        return n;
    }

    /** Loaded chunk count. */
    public int loadedChunks() { return world.map.size(); }

    /** Blocks until every queued/in-flight mesh AND generation job finished
     *  (tests + shutdown). */
    public void awaitMeshing() {
        if (asyncGen && genPool != null) {
            long t0 = System.currentTimeMillis();
            while (!genInFlight.isEmpty() && System.currentTimeMillis() - t0 < 15000) {
                try { Thread.sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
        }
        if (syncMeshing) return;
        long t0 = System.currentTimeMillis();
        while (!inFlight.isEmpty() && System.currentTimeMillis() - t0 < 5000) {
            drainFinished();
            if (!inFlight.isEmpty()) {
                try { Thread.sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
        }
        drainFinished();
    }

    public void shutdown() {
        // flush every remaining modified chunk before the world map goes away
        if (save != null) for (Chunk c : world.map.values()) save.saveIfModified(c);
        awaitMeshing();
        if (genPool != null) {
            genPool.shutdown();
            try {
                if (!genPool.awaitTermination(3, TimeUnit.SECONDS)) genPool.shutdownNow();
            } catch (InterruptedException e) {
                genPool.shutdownNow();
                Thread.currentThread().interrupt();
            }
            genPool = null;
        }
        if (mesherPool != null) {
            mesherPool.shutdown();
            try {
                if (!mesherPool.awaitTermination(3, TimeUnit.SECONDS)) mesherPool.shutdownNow();
            } catch (InterruptedException e) {
                mesherPool.shutdownNow();
                Thread.currentThread().interrupt();
            }
            mesherPool = null;
        }
        if (renderer != null) for (Chunk c : world.map.values()) renderer.deleteChunk(c);
    }
}

