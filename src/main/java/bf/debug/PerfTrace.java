package bf.debug;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.List;

/**
 * PART 1 (Stage E lag investigation): the single main-thread phase tracker that
 * feeds all three diagnostics built on top of it:
 *
 *  1. {@link StallWatchdog} - a 50 ms daemon watching {@link #phaseStartNs} /
 *     {@link #lastFrameHeartbeatNs} for >150 ms hitches and >500 ms freezes,
 *     reporting the exact phase + main-thread stack.
 *  2. {@link PerfLogger} - a 2.0 s heartbeat aggregating the per-frame phase
 *     durations from this ring into logs/perf_*.log.
 *  3. The F3/F4 profiler overlay - the 180-frame ring drawn as stacked
 *     frame-time / GPU / heap graphs.
 *
 * Contract (single writer = main thread, many readers):
 *  - enter()/exit() bracket each measured phase. Flat, never nested: entering a
 *    new phase while another is open ends nothing implicitly; the watchdog only
 *    ever needs "where is the main thread RIGHT NOW", which is the volatile
 *    phase + phaseStartNs pair.
 *  - enter/exit cost is two System.nanoTime() calls + two volatile writes
 *    (~100 ns); the frame end pushes one Stats row into the ring.
 *  - The ring itself is guarded (lock held for a struct copy only) so the
 *    logger thread and the watchdog read consistent snapshots.
 *
 * Phase set (PART 1 spec): GLFW_POLL, SIM_TICK, CHUNK_GEN, LIGHTING,
 * MESH_SNAPSHOT, VBO_UPLOAD, AUTOSAVE, RENDER_SUBMIT, GLFW_SWAP, SHADER_COMPILE.
 */
public final class PerfTrace {

    // ------------------------------------------------------------------ phases

    public static final int IDLE = 0, GLFW_POLL = 1, SIM_TICK = 2, CHUNK_GEN = 3,
            LIGHTING = 4, MESH_SNAPSHOT = 5, VBO_UPLOAD = 6, AUTOSAVE = 7,
            RENDER_SUBMIT = 8, GLFW_SWAP = 9, SHADER_COMPILE = 10;

    public static final String[] PHASE_NAMES = {
            "idle", "glfwPollEvents", "simTick", "chunkGen", "lighting",
            "meshSnapshot", "vboUpload", "autosave", "renderSubmit", "glfwSwapBuffers", "shaderCompile"
    };

    // ------------------------------------------------------------------ singleton

    public static final PerfTrace I = new PerfTrace();
    private PerfTrace() { }

    /** Frames kept in the ring (matches the 180-frame overlay spec). */
    public static final int RING = 180;

    // ------------------------------------------------------------------ watchdog-visible live state

    /** NanoTime when the current phase was entered (volatile: watchdog reads it).
     *  Initialized to "watchdog start" so the pre-loop boot window (registry
     *  loading, first GL init) never reads as a 5000 s stale phase. */
    public volatile long phaseStartNs = System.nanoTime();
    /** Current phase ordinal (volatile: watchdog reads it). */
    public volatile int phase = IDLE;
    /** NanoTime of the last completed frame - the "frame heartbeat". */
    public volatile long lastFrameHeartbeatNs = System.nanoTime();
    /** Monotonic frame counter (also lets the watchdog spot a fully stuck loop). */
    public volatile long frameNo;

    // ------------------------------------------------------------------ per-frame accumulators (main thread only)

    private final long[] accNs = new long[PHASE_NAMES.length];
    /** Live thread-stack snapshot read by PerfLogger.getThreadCounts (probe API). */
    private volatile long lastThreadId = -1;

    /** GC baseline (updated per frame; deltas computed at heartbeat time). */
    private long gcCountBase, gcTimeBase;

    // ------------------------------------------------------------------ ring

    /** One frame of telemetry. Plain fields; copied under the ring lock. */
    public static final class Stats {
        public long wallNs;
        public float frameMs, pollMs, tickMs, chunkGenMs, lightMs, meshSnapMs,
                uploadMs, saveMs, renderMs, swapMs, shaderMs, otherMs;
        public float gpuSkyMs, gpuTerrainMs, gpuWaterMs, gpuPostMs, gpuTotalMs;
        public int heapUsedMb, heapMaxMb, gcCount, gcTimeMs;
        public int mesherQ, uploadQ, dirtyChunks, loadedChunks, drawCalls;
        public long tris;
        public float cpuPct;
        public boolean hitch;   // watchdog flagged this frame
    }

    private final Stats[] ring = new Stats[RING];
    private int head;   // next write slot

    /** Scratch Stats the main thread fills before publishing (reused, zero-GC). */
    private final Stats scratch = new Stats();

    // ------------------------------------------------------------------ phase marking API (main thread)

    /** Marks the start of a phase (and publishes it for the watchdog). */
    public static void enter(int p) {
        PerfTrace t = I;
        t.phaseStartNs = System.nanoTime();
        t.phase = p;
    }

    /** Ends a phase, accumulating its duration into the current frame. */
    public static long exit(int p) {
        PerfTrace t = I;
        long now = System.nanoTime();
        long dt = now - t.phaseStartNs;
        t.accNs[p] += dt;
        t.phase = IDLE;
        t.phaseStartNs = now;
        return dt;
    }

    /** Accumulator read (overlay uses it mid-frame for the "now" column). */
    public double phaseMsSoFar(int p) { return accNs[p] / 1e6; }

    // ------------------------------------------------------------------ frame end (main thread, once per frame)

    /** Publishes the finished frame into the ring and resets the accumulators.
     *  Call on the main thread exactly once per frame, after glfwSwapBuffers.
     *  The extra telemetry (GPU passes, queues, draw stats) is passed in here so
     *  PerfTrace stays free of Renderer dependencies. */
    public void frameEnd(float gpuSky, float gpuTerrain, float gpuWater, float gpuPost, float gpuTotal,
                         int drawCalls, long tris, int mesherQ, int uploadQ, int dirty, int loaded) {
        long now = System.nanoTime();
        Stats s = scratch;
        long total = 0;
        for (int i = 1; i < accNs.length; i++) total += accNs[i];
        s.wallNs = now;
        s.frameMs = total / 1e6f;
        s.pollMs = ns(1); s.tickMs = ns(2); s.chunkGenMs = ns(3); s.lightMs = ns(4);
        s.meshSnapMs = ns(5); s.uploadMs = ns(6); s.saveMs = ns(7); s.renderMs = ns(8);
        s.swapMs = ns(9); s.shaderMs = ns(10);
        s.gpuSkyMs = gpuSky; s.gpuTerrainMs = gpuTerrain; s.gpuWaterMs = gpuWater;
        s.gpuPostMs = gpuPost; s.gpuTotalMs = gpuTotal;
        s.drawCalls = drawCalls; s.tris = tris;
        s.mesherQ = mesherQ; s.uploadQ = uploadQ; s.dirtyChunks = dirty; s.loadedChunks = loaded;
        List<java.lang.management.GarbageCollectorMXBean> gcs =
                ManagementFactory.getGarbageCollectorMXBeans();
        long cnt = 0, time = 0;
        for (java.lang.management.GarbageCollectorMXBean g : gcs) {
            cnt += Math.max(0, g.getCollectionCount());
            time += Math.max(0, g.getCollectionTime());
        }
        s.gcCount = (int) (cnt - gcCountBase);
        s.gcTimeMs = (int) (time - gcTimeBase);
        gcCountBase = cnt; gcTimeBase = time;
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        s.heapUsedMb = (int) (heap.getUsed() >> 20);
        s.heapMaxMb = (int) (heap.getMax() >> 20);
        s.cpuPct = PerfTrace.cpuPct();
        s.hitch = false;

        synchronized (ring) {
            ring[head] = copy(s);
            head = (head + 1) % RING;
        }
        java.util.Arrays.fill(accNs, 0);
        lastFrameHeartbeatNs = now;
        frameNo++;
        lastThreadId = Thread.currentThread().getId();
    }

    /** Flags the most recently published frame as a hitch (watchdog calls this). */
    public void flagLastFrame() {
        synchronized (ring) {
            int last = (head - 1 + RING) % RING;
            if (ring[last] != null) ring[last].hitch = true;
        }
    }

    private float ns(int i) { return accNs[i] / 1e6f; }

    private static Stats copy(Stats s) {
        Stats c = new Stats();
        c.wallNs = s.wallNs;
        c.frameMs = s.frameMs; c.pollMs = s.pollMs; c.tickMs = s.tickMs;
        c.chunkGenMs = s.chunkGenMs; c.lightMs = s.lightMs; c.meshSnapMs = s.meshSnapMs;
        c.uploadMs = s.uploadMs; c.saveMs = s.saveMs; c.renderMs = s.renderMs;
        c.swapMs = s.swapMs; c.shaderMs = s.shaderMs; c.otherMs = s.otherMs;
        c.gpuSkyMs = s.gpuSkyMs; c.gpuTerrainMs = s.gpuTerrainMs; c.gpuWaterMs = s.gpuWaterMs;
        c.gpuPostMs = s.gpuPostMs; c.gpuTotalMs = s.gpuTotalMs;
        c.heapUsedMb = s.heapUsedMb; c.heapMaxMb = s.heapMaxMb;
        c.gcCount = s.gcCount; c.gcTimeMs = s.gcTimeMs;
        c.mesherQ = s.mesherQ; c.uploadQ = s.uploadQ;
        c.dirtyChunks = s.dirtyChunks; c.loadedChunks = s.loadedChunks;
        c.drawCalls = s.drawCalls; c.tris = s.tris;
        c.cpuPct = s.cpuPct; c.hitch = s.hitch;
        return c;
    }

    // ------------------------------------------------------------------ reader API (watchdog / logger / overlay)

    /** Copies up to n newest frames, oldest first, into the given list. */
    public int snapshot(int n, List<Stats> out) {
        synchronized (ring) {
            int count = 0;
            for (int k = 0; k < RING && count < n; k++) {
                int idx = (head - 1 - k + RING * 2) % RING;   // newest backwards
                Stats s = ring[idx];
                if (s == null) continue;
                out.add(0, s);
                count++;
            }
            return count;
        }
    }

    /** How many frames have been published (monotonic counter). */
    public long frames() { return frameNo; }

    // ------------------------------------------------------------------ process CPU%

    private static final com.sun.management.OperatingSystemMXBean OS_BEAN =
            (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

    /** Process CPU load 0..100 (rounded), or -1 when unavailable. */
    public static float cpuPct() {
        double load = OS_BEAN.getProcessCpuLoad();
        if (load < 0) return -1;
        return (float) Math.round(load * 100.0);
    }

    // ------------------------------------------------------------------ aggregation (pure; unit-tested)

    /**
     * Aggregates a frame window for the heartbeat line. Pure static so
     * HeadlessTest can verify the math: fps, avg, p95, max, per-phase sums.
     */
    public static double[] aggregate(List<Stats> frames) {
        // [0]=fps [1]=avgMs [2]=p95Ms [3]=maxMs [4..14]=phase sums ms
        // (poll, tick, chunkGen, light, meshSnap, upload, save, render, swap, shader, other)
        double[] out = new double[15];
        if (frames == null || frames.isEmpty()) return out;
        int n = frames.size();
        double total = 0;
        double[] maxes = new double[n];
        for (int i = 0; i < n; i++) {
            Stats s = frames.get(i);
            total += s.frameMs;
            maxes[i] = s.frameMs;
            out[4] += s.pollMs; out[5] += s.tickMs; out[6] += s.chunkGenMs;
            out[7] += s.lightMs; out[8] += s.meshSnapMs; out[9] += s.uploadMs;
            out[10] += s.saveMs; out[11] += s.renderMs; out[12] += s.swapMs;
            out[13] += s.shaderMs;
        }
        out[1] = total / n;
        out[0] = n > 0 && total > 0 ? 1000.0 / out[1] : 0;
        java.util.Arrays.sort(maxes);
        out[2] = maxes[Math.min(n - 1, (int) Math.floor(n * 0.95))];
        out[3] = maxes[n - 1];
        out[14] = Math.max(0, out[1] * n - (out[4] + out[5] + out[6] + out[7] + out[8]
                + out[9] + out[10] + out[11] + out[12] + out[13]));
        return out;
    }

    /** Formats one heartbeat line from the aggregate (pure; unit-tested). */
    public static String heartbeatLine(double[] a, int frames, Stats last, int hitches) {
        int n = Math.max(1, frames);
        return String.format(java.util.Locale.ROOT,
                "[hb] fps=%d avgMs=%.1f p95=%.1f max=%.1f | poll=%.1f tick=%.1f gen=%.1f light=%.1f "
                        + "meshUp=%.1f upload=%.1f save=%.1f render=%.1f swap=%.1f | gpu: sky=%.0f terr=%.0f "
                        + "water=%.0f post=%.0f total=%.0f | heap=%d/%dMB gc=%d/%dms | q: mesher=%d upload=%d "
                        + "dirty=%d loaded=%d | cpu=%d%% hitches=%d",
                (int) Math.round(a[0]), a[1], a[2], a[3],
                a[4] / n, a[5] / n, a[6] / n, a[7] / n, a[8] / n, a[9] / n,
                a[10] / n, a[11] / n, a[12] / n,
                last == null ? 0 : last.gpuSkyMs, last == null ? 0 : last.gpuTerrainMs,
                last == null ? 0 : last.gpuWaterMs, last == null ? 0 : last.gpuPostMs,
                last == null ? 0 : last.gpuTotalMs,
                last == null ? 0 : last.heapUsedMb, last == null ? 0 : last.heapMaxMb,
                last == null ? 0 : last.gcCount, last == null ? 0 : last.gcTimeMs,
                last == null ? 0 : last.mesherQ, last == null ? 0 : last.uploadQ,
                last == null ? 0 : last.dirtyChunks, last == null ? 0 : last.loadedChunks,
                last == null ? -1 : (int) last.cpuPct, hitches);
    }
}
