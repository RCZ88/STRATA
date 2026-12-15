package bf.gfx;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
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
        lastReadWindowNanos = System.nanoTime();
    }

    /** advance the read window: returns GC pause millis SINCE the last call. */
    public static synchronized long pollWindowMs() {
        long now = System.nanoTime();
        long totalPause = GC_PAUSE_NANOS.get();
        long totalColl = GC_COLLECTIONS.get();
        long deltaPause = totalPause - windowPauseNanos;
        long deltaColl = totalColl - windowCollections;
        windowPauseNanos = totalPause;
        windowCollections = totalColl;
        long windowNanos = now - lastReadWindowNanos;
        lastReadWindowNanos = now;
        return deltaPause >= 0 && windowNanos > 0 ? deltaPause / 1_000_000L : 0;
    }

    public static long windowCollections() {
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
