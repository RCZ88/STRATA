package bf.debug;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;

/**
 * PART 1 (Stage E lag investigation): the main-thread stall watchdog.
 *
 * A daemon thread wakes every 50 ms and reads two volatile clocks maintained
 * by the main thread through {@link PerfTrace}:
 *   - {@code phaseStartNs} + {@code phase} - where the main thread is NOW;
 *   - {@code lastFrameHeartbeatNs} - when a frame last completed.
 *
 *  - phase (or frame gap) longer than 150 ms -> [HITCH]: phase name +
 *    duration + the top 15 frames of the main-thread stack. Logged once per
 *    stall episode (re-armed when the main thread leaves the phase or the
 *    frame heartbeat moves).
 *  - longer than 500 ms, and every 1000 ms after that -> [FREEZE]: full
 *    stack, Thread.State, lock ownership via
 *    ThreadMXBean.getThreadInfo(ids, true, true) (the blocked thread + the
 *    lock OWNER stack), heap/GC and the mesher/upload queue depths - all
 *    flushed immediately.
 *
 * All lines land in the PerfLogger's open log (logs/perf_*.log +
 * logs/latest_perf.log mirror) so one file tells the whole story.
 *
 * Diagnostic-only: the watchdog NEVER interrupts the main thread, never takes
 * any lock the main thread needs, and every read is a volatile load. If the
 * watchdog itself dies, the game does not notice.
 */
public final class StallWatchdog {

    private static final long HITCH_NS = 150_000_000L;      // 150 ms
    private static final long FREEZE_NS = 500_000_000L;     // 500 ms
    private static final long REFREEZE_NS = 1_000_000_000L; // then every 1 s
    private static final long TICK_MS = 50;

    private final PerfLogger log;
    private final PerfTrace trace;
    private final long mainThreadId;
    private Thread thread;
    private volatile boolean running;

    // episode state (watchdog thread only)
    private long lastHeartbeatSeen;
    private long hitchReportedAt;      // ns marker of the episode being reported
    private long lastFreezeReportNs;

    /** Queue-depth supplier, wired by Main (mesher backlog + upload backlog). */
    private volatile QueueDepths depths;

    public interface QueueDepths { int mesher(); int upload(); int dirty(); }

    public StallWatchdog(PerfLogger log, PerfTrace trace) {
        this.log = log;
        this.trace = trace;
        this.mainThreadId = Thread.currentThread().getId();   // constructed on the main thread
    }

    public void setQueueDepths(QueueDepths d) { depths = d; }

    public synchronized void start() {
        if (thread != null) return;
        running = true;
        lastHeartbeatSeen = trace.lastFrameHeartbeatNs;
        thread = new Thread(this::loop, "strata-watchdog");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY + 1);
        thread.start();
    }

    public void stop() { running = false; if (thread != null) thread.interrupt(); }

    /** Total hitches / freezes observed so far (overlay counter). */
    public int hitches() { return log.hitches(); }

    /** Total freeze reports so far (overlay counter). */
    public int freezes() { return log.freezes(); }

    // ------------------------------------------------------------------ stall classification (pure; unit-tested)

    /** Classifies a (phase age, frame gap) pair: 0 = healthy, 1 = HITCH
     *  (>150 ms), 2 = FREEZE (>500 ms). Pure static so HeadlessTest can pin
     *  the exact thresholds. */
    public static int classifyStall(long phaseAgeNs, long frameAgeNs) {
        long worst = Math.max(phaseAgeNs, frameAgeNs);
        if (worst >= FREEZE_NS) return 2;
        if (worst >= HITCH_NS) return 1;
        return 0;
    }

    // ------------------------------------------------------------------ loop

    private void loop() {
        while (running) {
            try { Thread.sleep(TICK_MS); } catch (InterruptedException e) { break; }
            long now = System.nanoTime();
            long phaseAge = now - trace.phaseStartNs;
            long frameAge = now - trace.lastFrameHeartbeatNs;

            boolean frameAdvanced = trace.lastFrameHeartbeatNs != lastHeartbeatSeen;
            if (frameAdvanced) {
                lastHeartbeatSeen = trace.lastFrameHeartbeatNs;
                hitchReportedAt = 0;              // fresh episode
                lastFreezeReportNs = 0;
            }

            long worst = Math.max(phaseAge, frameAge);
            if (worst >= FREEZE_NS) {
                long ref = lastFreezeReportNs > 0 ? lastFreezeReportNs : hitchEpisodeStart();
                if (now - ref >= REFREEZE_NS || lastFreezeReportNs == 0) {
                    lastFreezeReportNs = now;
                    freeze(now, phaseAge, frameAge);
                }
            } else if (worst >= HITCH_NS) {
                // one report per episode per phase: re-arm when the phase changes
                long marker = trace.phaseStartNs;
                if (marker != hitchReportedAt) {
                    hitchReportedAt = marker;
                    hitch(now, phaseAge, frameAge);
                }
            }
        }
    }

    private long hitchEpisodeStart() { return trace.phaseStartNs; }

    // ------------------------------------------------------------------ reports

    private void hitch(long now, long phaseAge, long frameAge) {
        Thread main = findMainThread();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(java.util.Locale.ROOT,
                "[HITCH] %d ms in phase=%s (phase for %.0f ms, frame gap %.0f ms)%s",
                Math.max(phaseAge, frameAge) / 1_000_000L,
                safePhaseName(), phaseAge / 1e6, frameAge / 1e6,
                main != null ? " stack top:" : " (main thread not found)"));
        if (main != null) sb.append(PerfLogger.stackOf(main, 15));
        log.countHitch();
        trace.flagLastFrame();
        log.line(sb.toString());
    }

    private void freeze(long now, long phaseAge, long frameAge) {
        Thread main = findMainThread();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(java.util.Locale.ROOT,
                "[FREEZE] %.1f s - main thread unresponsive (phase=%s, phase age %.1f s, frame gap %.1f s)",
                Math.max(phaseAge, frameAge) / 1e9, safePhaseName(),
                phaseAge / 1e9, frameAge / 1e9));
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        java.util.List<java.lang.management.GarbageCollectorMXBean> gcs =
                ManagementFactory.getGarbageCollectorMXBeans();
        long gcCnt = 0, gcMs = 0;
        for (java.lang.management.GarbageCollectorMXBean g : gcs) {
            gcCnt += Math.max(0, g.getCollectionCount());
            gcMs += Math.max(0, g.getCollectionTime());
        }
        sb.append(String.format(java.util.Locale.ROOT,
                "%n[heap] used=%dMB max=%dMB [gc] collections=%d time=%dms",
                heap.getUsed() >> 20, heap.getMax() >> 20, gcCnt, gcMs));
        QueueDepths d = depths;
        if (d != null) sb.append(String.format(java.util.Locale.ROOT,
                " [q] mesher=%d upload=%d dirty=%d", d.mesher(), d.upload(), d.dirty()));
        if (main != null) {
            sb.append("%n[thread] ").append(PerfLogger.mainThreadStack(main, 30));
            // lock ownership: which monitor/lock does the main thread wait on,
            // and WHO holds that lock (its stack)
            ThreadMXBean tmx = ManagementFactory.getThreadMXBean();
            ThreadInfo mi = tmx.getThreadInfo(new long[]{main.getId()}, true, true, 40)[0];
            if (mi != null && mi.getLockOwnerId() > 0) {
                ThreadInfo[] ownerArr = tmx.getThreadInfo(new long[]{mi.getLockOwnerId()}, true, true, 30);
                ThreadInfo owner = ownerArr != null && ownerArr.length > 0 ? ownerArr[0] : null;
                if (owner != null) {
                    sb.append("%n[lock] main waits on ").append(mi.getLockName())
                            .append(" held by ").append(owner.getThreadName())
                            .append(" (").append(owner.getThreadState()).append(") stack:");
                    for (StackTraceElement e2 : owner.getStackTrace())
                        sb.append("%n    at ").append(e2);
                }
            }
            // all other threads one-liner states (quick map of who is running)
            sb.append("%n[threads]");
            long[] ids = tmx.getAllThreadIds();
            for (ThreadInfo t : tmx.getThreadInfo(ids, 0)) {
                if (t == null) continue;
                String s = t.getThreadName();
                if (s.startsWith("strata-") || s.equals("main"))
                    sb.append("%n  ").append(s).append(' ').append(t.getThreadState());
            }
        }
        log.countFreeze();
        trace.flagLastFrame();
        log.line(sb.toString());
    }

    /** thread name lookup that works even while the thread is deep in JNI. */
    private Thread findMainThread() {
        Thread[] all = new Thread[Thread.activeCount() + 8];
        int n = Thread.enumerate(all);
        for (int i = 0; i < n; i++) {
            Thread t = all[i];
            if (t != null && t.getId() == mainThreadId) return t;
        }
        return null;
    }

    private String safePhaseName() {
        int p = trace.phase;
        return p >= 0 && p < PerfTrace.PHASE_NAMES.length ? PerfTrace.PHASE_NAMES[p] : "?" + p;
    }
}
