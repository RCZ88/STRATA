package bf.debug;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.List;
import java.util.Locale;

public final class StallWatchdog {
   private static final long HITCH_NS = 150000000L;
   private static final long FREEZE_NS = 500000000L;
   private static final long REFREEZE_NS = 1000000000L;
   private static final long TICK_MS = 50L;
   private final PerfLogger log;
   private final PerfTrace trace;
   private final long mainThreadId;
   private Thread thread;
   private volatile boolean running;
   private long lastHeartbeatSeen;
   private long hitchReportedAt;
   private long lastFreezeReportNs;
   private volatile StallWatchdog.QueueDepths depths;

   public StallWatchdog(PerfLogger var1, PerfTrace var2) {
      this.log = var1;
      this.trace = var2;
      this.mainThreadId = Thread.currentThread().getId();
   }

   public void setQueueDepths(StallWatchdog.QueueDepths var1) {
      this.depths = var1;
   }

   public synchronized void start() {
      if (this.thread == null) {
         this.running = true;
         this.lastHeartbeatSeen = this.trace.lastFrameHeartbeatNs;
         this.thread = new Thread(this::loop, "strata-watchdog");
         this.thread.setDaemon(true);
         this.thread.setPriority(6);
         this.thread.start();
      }
   }

   public void stop() {
      this.running = false;
      if (this.thread != null) {
         this.thread.interrupt();
      }
   }

   public int hitches() {
      return this.log.hitches();
   }

   public int freezes() {
      return this.log.freezes();
   }

   public static int classifyStall(long var0, long var2) {
      long var4 = Math.max(var0, var2);
      if (var4 >= 500000000L) {
         return 2;
      } else {
         return var4 >= 150000000L ? 1 : 0;
      }
   }

   private void loop() {
      while (this.running) {
         try {
            Thread.sleep(50L);
         } catch (InterruptedException var12) {
            break;
         }

         long var1 = System.nanoTime();
         long var3 = var1 - this.trace.phaseStartNs;
         long var5 = var1 - this.trace.lastFrameHeartbeatNs;
         boolean var7 = this.trace.lastFrameHeartbeatNs != this.lastHeartbeatSeen;
         if (var7) {
            this.lastHeartbeatSeen = this.trace.lastFrameHeartbeatNs;
            this.hitchReportedAt = 0L;
            this.lastFreezeReportNs = 0L;
         }

         long var8 = Math.max(var3, var5);
         if (var8 >= 500000000L) {
            long var13 = this.lastFreezeReportNs > 0L ? this.lastFreezeReportNs : this.hitchEpisodeStart();
            if (var1 - var13 >= 1000000000L || this.lastFreezeReportNs == 0L) {
               this.lastFreezeReportNs = var1;
               this.freeze(var1, var3, var5);
            }
         } else if (var8 >= 150000000L) {
            long var10 = this.trace.phaseStartNs;
            if (var10 != this.hitchReportedAt) {
               this.hitchReportedAt = var10;
               this.hitch(var1, var3, var5);
            }
         }
      }
   }

   private long hitchEpisodeStart() {
      return this.trace.phaseStartNs;
   }

   private void hitch(long var1, long var3, long var5) {
      Thread var7 = this.findMainThread();
      StringBuilder var8 = new StringBuilder();
      var8.append(
         String.format(
            Locale.ROOT,
            "[HITCH] %d ms in phase=%s (phase for %.0f ms, frame gap %.0f ms)%s",
            Math.max(var3, var5) / 1000000L,
            this.safePhaseName(),
            (double)var3 / 1000000.0,
            (double)var5 / 1000000.0,
            var7 != null ? " stack top:" : " (main thread not found)"
         )
      );
      if (var7 != null) {
         var8.append(PerfLogger.stackOf(var7, 15));
      }

      this.log.countHitch();
      this.trace.flagLastFrame();
      this.log.line(var8.toString());
   }

   private void freeze(long var1, long var3, long var5) {
      Thread var7 = this.findMainThread();
      StringBuilder var8 = new StringBuilder();
      var8.append(
         String.format(
            Locale.ROOT,
            "[FREEZE] %.1f s - main thread unresponsive (phase=%s, phase age %.1f s, frame gap %.1f s)",
            (double)Math.max(var3, var5) / 1.0E9,
            this.safePhaseName(),
            (double)var3 / 1.0E9,
            (double)var5 / 1.0E9
         )
      );
      MemoryUsage var9 = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
      List<GarbageCollectorMXBean> var10 = ManagementFactory.getGarbageCollectorMXBeans();
      long var11 = 0L;
      long var13 = 0L;

      for (GarbageCollectorMXBean var16 : var10) {
         var11 += Math.max(0L, var16.getCollectionCount());
         var13 += Math.max(0L, var16.getCollectionTime());
      }

      var8.append(
         String.format(Locale.ROOT, "%n[heap] used=%dMB max=%dMB [gc] collections=%d time=%dms", var9.getUsed() >> 20, var9.getMax() >> 20, var11, var13)
      );
      StallWatchdog.QueueDepths var24 = this.depths;
      if (var24 != null) {
         var8.append(String.format(Locale.ROOT, " [q] mesher=%d upload=%d dirty=%d", var24.mesher(), var24.upload(), var24.dirty()));
      }

      if (var7 != null) {
         var8.append("%n[thread] ").append(PerfLogger.mainThreadStack(var7, 30));
         ThreadMXBean var25 = ManagementFactory.getThreadMXBean();
         ThreadInfo var17 = var25.getThreadInfo(new long[]{var7.getId()}, true, true, 40)[0];
         if (var17 != null && var17.getLockOwnerId() > 0L) {
            ThreadInfo[] var18 = var25.getThreadInfo(new long[]{var17.getLockOwnerId()}, true, true, 30);
            ThreadInfo var19 = var18 != null && var18.length > 0 ? var18[0] : null;
            if (var19 != null) {
               var8.append("%n[lock] main waits on ")
                  .append(var17.getLockName())
                  .append(" held by ")
                  .append(var19.getThreadName())
                  .append(" (")
                  .append(var19.getThreadState())
                  .append(") stack:");

               for (StackTraceElement var23 : var19.getStackTrace()) {
                  var8.append("%n    at ").append(var23);
               }
            }
         }

         var8.append("%n[threads]");
         long[] var26 = var25.getAllThreadIds();

         for (ThreadInfo var30 : var25.getThreadInfo(var26, 0)) {
            if (var30 != null) {
               String var31 = var30.getThreadName();
               if (var31.startsWith("strata-") || var31.equals("main")) {
                  var8.append("%n  ").append(var31).append(' ').append(var30.getThreadState());
               }
            }
         }
      }

      this.log.countFreeze();
      this.trace.flagLastFrame();
      this.log.line(var8.toString());
   }

   private Thread findMainThread() {
      Thread[] var1 = new Thread[Thread.activeCount() + 8];
      int var2 = Thread.enumerate(var1);

      for (int var3 = 0; var3 < var2; var3++) {
         Thread var4 = var1[var3];
         if (var4 != null && var4.getId() == this.mainThreadId) {
            return var4;
         }
      }

      return null;
   }

   private String safePhaseName() {
      int var1 = this.trace.phase;
      return var1 >= 0 && var1 < PerfTrace.PHASE_NAMES.length ? PerfTrace.PHASE_NAMES[var1] : "?" + var1;
   }

   public interface QueueDepths {
      int mesher();

      int upload();

      int dirty();
   }
}
