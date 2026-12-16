package bf.gfx;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;

/**
 * R14 E1 - GC PAUSE + MEMORY MONITOR.
 *
 * Real GC pause accumulation via the GC notification listener (per-collection
 * GCInfo durations - not a guess from bean counters), plus heap and direct-
 * buffer pools for the F3 memory lines. Allocation-free reads; the listener
 * runs on the GC notification thread and only writes one AtomicLong.
 */
public final class GcMonitor {
    private static final AtomicLong GC_PAUSE_NANOS = new AtomicLong();
    private static final AtomicLong GC_COLLECTIONS = new AtomicLong();
    private static boolean installed;
    private static long lastReadWindowNanos;
    private static long windowPauseNanos;
    private static long windowCollections;
    // STRATA 1.0 F3: collections that fell inside the LAST poll window (the
    // same window pollWindowMs() reports pause ms for).
    private static long windowDeltaCollections;

    // STRATA 1.0 metrics: thread allocation-rate sampling via the HotSpot
    // com.sun.management.ThreadMXBean. Non-HotSpot / disabled runtimes degrade
    // to -1. The sampling path itself is allocation-free EXCEPT
    // getAllThreadIds/getThreadAllocatedBytes(long[]) - once per poll window
    // (5 s), an accepted, documented cost.
    private static com.sun.management.ThreadMXBean threadAllocBean;
    private static long lastAllocTotalBytes = -1L;
    private static double lastAllocMbPerSec = -1.0;

    private GcMonitor() {
    }

    public static synchronized void install() {
        if (installed) return;
        installed = true;
        NotificationListener listener = (Notification n, Object handback) -> {
            if ("javax.management.notification".equals(n.getType())) {
                // GarbageCollectionNotificationInfo.ACTION
                String type = n.getType();
                if (type != null && type.contains("garbage.collection")) {
                    Object ud = n.getUserData();
                    try {
                        // com.sun.management.GarbageCollectionNotificationInfo
                        java.lang.reflect.Method m = ud.getClass().getMethod("getGcInfo");
                        Object gcInfo = m.invoke(ud);
                        java.lang.reflect.Method d = gcInfo.getClass().getMethod("getDuration");
                        long ms = (Long) d.invoke(gcInfo);
                        GC_PAUSE_NANOS.addAndGet(ms * 1_000_000L);
                        GC_COLLECTIONS.incrementAndGet();
                    } catch (Throwable ignore) {
                        // reflection-free fallback: count only
                        GC_COLLECTIONS.incrementAndGet();
                    }
                }
            }
        };
        for (java.lang.management.GarbageCollectorMXBean bean :
                ManagementFactory.getGarbageCollectorMXBeans()) {
            if (bean instanceof NotificationEmitter emitter) {
                try {
                    emitter.addNotificationListener(listener, null, null);
                } catch (Throwable ignore) {
                }
            }
        }
        // STRATA 1.0 metrics: allocation-rate support probe (HotSpot only).
        try {
            java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
            if (bean instanceof com.sun.management.ThreadMXBean sunBean
                    && sunBean.isThreadAllocatedMemorySupported()) {
                try {
                    sunBean.setThreadAllocatedMemoryEnabled(true);
                } catch (Throwable ignore) {
                }
                if (sunBean.isThreadAllocatedMemoryEnabled()) {
                    threadAllocBean = sunBean;
                }
            }
        } catch (Throwable ignore) {
            threadAllocBean = null;
        }
        lastReadWindowNanos = System.nanoTime();
    }

    /** advance the read window: returns GC pause millis SINCE the last call.
     * Also samples the per-thread allocation counters for allocMbPerSec(). */
    public static synchronized long pollWindowMs() {
        long now = System.nanoTime();
        long totalPause = GC_PAUSE_NANOS.get();
        long totalColl = GC_COLLECTIONS.get();
        long deltaPause = totalPause - windowPauseNanos;
        long deltaColl = totalColl - windowCollections;
        windowPauseNanos = totalPause;
        windowCollections = totalColl;
        windowDeltaCollections = deltaColl;
        long windowNanos = now - lastReadWindowNanos;
        lastReadWindowNanos = now;
        sampleAllocation(windowNanos);
        return deltaPause >= 0 && windowNanos > 0 ? deltaPause / 1_000_000L : 0;
    }

    /** MB/s allocated across ALL threads since the previous poll window, or
     * -1 when the HotSpot thread-alloc counter is unavailable. */
    public static double allocMbPerSec() {
        return lastAllocMbPerSec;
    }

    private static void sampleAllocation(long windowNanos) {
        if (threadAllocBean == null) {
            lastAllocMbPerSec = -1.0;
            return;
        }
        try {
            // the one per-window allocation (ids + per-thread results), noted above
            long[] ids = threadAllocBean.getAllThreadIds();
            long[] bytes = threadAllocBean.getThreadAllocatedBytes(ids);
            long total = 0L;
            for (long b : bytes) {
                if (b > 0L) total += b;
            }
            if (lastAllocTotalBytes >= 0L && windowNanos > 0 && total >= lastAllocTotalBytes) {
                lastAllocMbPerSec =
                    (double)(total - lastAllocTotalBytes) / (1024.0 * 1024.0) / ((double)windowNanos / 1.0E9);
            }
            lastAllocTotalBytes = total;
        } catch (Throwable t) {
            lastAllocMbPerSec = -1.0;
        }
    }

    public static long windowCollections() {
        return GC_COLLECTIONS.get();
    }

    /** STRATA 1.0 F3: collections inside the LAST pollWindowMs() window. */
    public static long lastWindowCollections() {
        return windowDeltaCollections;
    }

    /** STRATA 1.0 F3: total accumulated GC pause over the whole run (ms) -
     * the notification listener's per-collection durations, summed. */
    public static long totalPauseMs() {
        return GC_PAUSE_NANOS.get() / 1_000_000L;
    }

    /** STRATA 1.0 F3: total collections observed since install(). */
    public static long totalCollections() {
        return GC_COLLECTIONS.get();
    }

    public static String heapLine() {
        try {
            MemoryMXBean mem = ManagementFactory.getMemoryMXBean();
            long used = mem.getHeapMemoryUsage().getUsed() >> 20;
            long max = mem.getHeapMemoryUsage().getMax() >> 20;
            long committed = mem.getHeapMemoryUsage().getCommitted() >> 20;
            return String.format(Locale.ROOT, "heap %d/%d MB (committed %d)", used, max, committed);
        } catch (Throwable t) {
            return "heap n/a";
        }
    }

    public static String directLine() {
        try {
            List<BufferPoolMXBean> pools =
                ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class);
            long count = 0, cap = 0;
            for (BufferPoolMXBean p : pools) {
                if ("direct".equals(p.getName())) {
                    count = p.getCount();
                    cap = p.getTotalCapacity() >> 20;
                }
            }
            return String.format(Locale.ROOT, "direct buffers %d (%d MB)", count, cap);
        } catch (Throwable t) {
            return "direct n/a";
        }
    }

    // ---- STRATA 1.0 F3: numeric getters (the overlay composes its own
    // lines; the String *Line() helpers above stay for the perf log).

    /** heap used, MB (-1 when the bean is unavailable). */
    public static int heapUsedMb() {
        try {
            return (int) (ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() >> 20);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** heap max (-Xmx), MB (-1 unknown). */
    public static int heapMaxMb() {
        try {
            long max = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax();
            return max < 0L ? -1 : (int) (max >> 20);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** heap free (max - used), MB (-1 unknown). */
    public static int heapFreeMb() {
        try {
            MemoryUsage u = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            long max = u.getMax();
            return max < 0L ? -1 : (int) ((max - u.getUsed()) >> 20);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** off-heap DIRECT-buffer pool capacity, MB (-1 unavailable). */
    public static int directMb() {
        try {
            long cap = -1L;
            for (BufferPoolMXBean p : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
                if ("direct".equals(p.getName())) {
                    cap = p.getTotalCapacity() >> 20;
                }
            }
            return (int) cap;
        } catch (Throwable t) {
            return -1;
        }
    }

    public static String nativeLine() {
        try {
            MemoryMXBean mem = ManagementFactory.getMemoryMXBean();
            long nonHeap = mem.getNonHeapMemoryUsage().getUsed() >> 20;
            return String.format(Locale.ROOT, "jvm non-heap %d MB", nonHeap);
        } catch (Throwable t) {
            return "non-heap n/a";
        }
    }
}
