package bf.debug;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class PerfLogger {
   private static final long HEARTBEAT_MS = 2000L;
   public volatile Path logDir = Paths.get("logs");
   private volatile BufferedWriter writer;
   private volatile Path currentLog;
   private Thread hbThread;
   private Thread hook;
   private volatile boolean closed;
   private final long startNs = System.nanoTime();
   private final List<PerfTrace.Stats> scratch = new ArrayList<>();
   private volatile int hitches;
   private volatile int freezes;
   private volatile long framesLogged;
   private final double[] phaseTotals = new double[PerfTrace.PHASE_NAMES.length];
   private volatile BufferedWriter mirrorWriter;

   public synchronized void init(String var1, String var2, String var3, String var4, int var5, int var6, int var7) {
      if (this.hbThread == null) {
         String var8 = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
         Path var9 = this.logDir;

         try {
            Files.createDirectories(var9);
            this.currentLog = var9.resolve("perf_" + var8 + ".log");
            Path var10 = var9.resolve("latest_perf.log");
            this.writer = Files.newBufferedWriter(this.currentLog, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            this.mirrorWriter = Files.newBufferedWriter(var10, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            this.w(this.headerBlock(var1, var2, var3, var4, var5, var6, var7));
         } catch (IOException var11) {
            System.err.println("[perf] log open failed: " + var11);
            this.writer = null;
            return;
         }

         this.hbThread = new Thread(this::loop, "strata-perflog");
         this.hbThread.setDaemon(true);
         this.hbThread.setPriority(2);
         this.hbThread.start();
         this.hook = new Thread(this::finalSummary, "strata-perflog-shutdown");
         Runtime.getRuntime().addShutdownHook(this.hook);
      }
   }

   private String headerBlock(String var1, String var2, String var3, String var4, int var5, int var6, int var7) {
      Runtime var8 = Runtime.getRuntime();
      return "=== STRATA perf log "
         + new Date()
         + " ===\n[sys] os="
         + System.getProperty("os.name")
         + " "
         + System.getProperty("os.arch")
         + " cores="
         + Runtime.getRuntime().availableProcessors()
         + " jvmHeapMax="
         + (var8.maxMemory() >> 20)
         + "MB java="
         + System.getProperty("java.version")
         + "\n[gl] vendor="
         + var1
         + " renderer="
         + var2
         + " version="
         + var3
         + "\n[cfg] preset="
         + var4
         + " renderScale="
         + var5
         + "% viewDistance="
         + var6
         + " mesherThreads="
         + var7
         + "\n[note] heartbeat every 2000ms wall-clock; phases: poll/tick/gen/light/meshUp/upload/save/render/swap; HITCH>150ms FREEZE>500ms come from StallWatchdog\n";
   }

   private void loop() {
      long var1 = System.currentTimeMillis();

      while (!this.closed) {
         try {
            Thread.sleep(200L);
         } catch (InterruptedException var5) {
            break;
         }

         long var3 = System.currentTimeMillis();
         if (var3 - var1 >= 2000L) {
            var1 += 2000L;
            this.heartbeat();
         }
      }
   }

   private void heartbeat() {
      if (this.writer != null) {
         this.scratch.clear();
         int var1 = PerfTrace.I.snapshot(64, this.scratch);
         if (var1 == 0) {
            this.w("[hb] no frames yet (menu/loading)");
         } else {
            double[] var2 = PerfTrace.aggregate(this.scratch);
            PerfTrace.Stats var3 = this.scratch.get(this.scratch.size() - 1);
            long var4 = PerfTrace.I.frames();
            String var6 = PerfTrace.heartbeatLine(var2, var1, var3, this.hitches);
            this.framesLogged += (long)var1;
            synchronized (this.phaseTotals) {
               for (int var8 = 4; var8 < 14 && var8 < var2.length; var8++) {
                  this.phaseTotals[var8 - 4 + 1] = this.phaseTotals[var8 - 4 + 1] + var2[var8];
               }
            }

            this.w(var6);
            if (var3 != null && var3.gcTimeMs > 40) {
               this.w("[gc] " + var3.gcTimeMs + "ms across " + var3.gcCount + " collection(s) in the last window - sustained GC pressure");
            }
         }
      }
   }

   public void line(String var1) {
      this.w(var1);
   }

   private void w(String var1) {
      BufferedWriter var2 = this.writer;
      BufferedWriter var3 = this.mirrorWriter;
      if (var2 != null) {
         try {
            var2.write(var1.endsWith("\n") ? var1 : var1 + "\n");
            var2.flush();
         } catch (IOException var6) {
         }
      }

      if (var3 != null) {
         try {
            var3.write(var1.endsWith("\n") ? var1 : var1 + "\n");
            var3.flush();
         } catch (IOException var5) {
         }
      }
   }

   public synchronized String dump() {
      String var1 = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
      Path var2 = Paths.get("logs").resolve("perf_dump_" + var1 + ".log");

      try {
         Files.createDirectories(var2.getParent());
         StringBuilder var3 = new StringBuilder();
         var3.append("=== perf dump ").append(new Date()).append(" ===\n");
         var3.append("[phase] now=")
            .append(PerfTrace.PHASE_NAMES[PerfTrace.I.phase])
            .append(" phaseStartAgoMs=")
            .append((double)(System.nanoTime() - PerfTrace.I.phaseStartNs) / 1000000.0)
            .append(" frameNo=")
            .append(PerfTrace.I.frames())
            .append(" lastFrameAgoMs=")
            .append((double)(System.nanoTime() - PerfTrace.I.lastFrameHeartbeatNs) / 1000000.0)
            .append("\n");
         var3.append("[main] ").append(mainThreadStack(Thread.currentThread(), 24));
         this.scratch.clear();
         int var4 = PerfTrace.I.snapshot(180, this.scratch);
         var3.append("[ring] last ").append(var4).append(" frames (newest last)\n");

         for (PerfTrace.Stats var6 : this.scratch) {
            var3.append(
               String.format(
                  Locale.ROOT,
                  "  f=%8.2f poll=%5.2f tick=%5.2f gen=%5.2f light=%5.2f meshUp=%5.2f up=%5.2f save=%5.2f rend=%6.2f swap=%5.2f gpu=%5.1f heap=%d gc=%d/%dms q=%d/%d hitch=%s%n",
                  var6.frameMs,
                  var6.pollMs,
                  var6.tickMs,
                  var6.chunkGenMs,
                  var6.lightMs,
                  var6.meshSnapMs,
                  var6.uploadMs,
                  var6.saveMs,
                  var6.renderMs,
                  var6.swapMs,
                  var6.gpuTotalMs,
                  var6.heapUsedMb,
                  var6.gcCount,
                  var6.gcTimeMs,
                  var6.mesherQ,
                  var6.uploadQ,
                  var6.hitch
               )
            );
         }

         Files.writeString(var2, var3.toString());
         return "perf dump -> " + var2;
      } catch (IOException var7) {
         return "perf dump failed: " + var7;
      }
   }

   private void finalSummary() {
      if (!this.closed) {
         this.closed = true;

         try {
            Thread.sleep(50L);
         } catch (InterruptedException var8) {
         }

         if (this.writer != null) {
            double var1 = (double)(System.nanoTime() - this.startNs) / 1.0E9;
            StringBuilder var3 = new StringBuilder();
            var3.append("=== final summary ").append(new Date()).append(" ===\n");
            var3.append(
               String.format(
                  Locale.ROOT,
                  "[sum] uptime=%.1fs frames=%d avgFps=%.1f hitches=%d freezes=%d%n",
                  var1,
                  Math.max(this.framesLogged, PerfTrace.I.frames()),
                  var1 > 0.0 ? (double)PerfTrace.I.frames() / var1 : 0.0,
                  this.hitches,
                  this.freezes
               )
            );
            synchronized (this.phaseTotals) {
               StringBuilder var5 = new StringBuilder();

               for (int var6 = 1; var6 < this.phaseTotals.length; var6++) {
                  if (this.phaseTotals[var6] > 0.0) {
                     var5.append(String.format(Locale.ROOT, "%s=%.0fms ", PerfTrace.PHASE_NAMES[var6], this.phaseTotals[var6]));
                  }
               }

               var3.append("[sum] phase totals: ").append((CharSequence)var5).append('\n');
            }

            this.scratch.clear();
            int var10 = PerfTrace.I.snapshot(60, this.scratch);
            var3.append("[tail] last ").append(var10).append(" frames:\n");

            for (PerfTrace.Stats var12 : this.scratch) {
               var3.append(
                  String.format(
                     Locale.ROOT,
                     "  f=%8.2f gpu=%5.1f heap=%d/%dMB gc=%d/%dms q=%d/%d hitch=%s%n",
                     var12.frameMs,
                     var12.gpuTotalMs,
                     var12.heapUsedMb,
                     var12.heapMaxMb,
                     var12.gcCount,
                     var12.gcTimeMs,
                     var12.mesherQ,
                     var12.uploadQ,
                     var12.hitch
                  )
               );
            }

            var3.append("=== end of log ===\n");
            this.w(var3.toString());
            this.closeFiles();
         }
      }
   }

   public void close() {
      this.finalSummary();
   }

   private void closeFiles() {
      try {
         if (this.writer != null) {
            this.writer.close();
         }
      } catch (IOException var3) {
      }

      try {
         if (this.mirrorWriter != null) {
            this.mirrorWriter.close();
         }
      } catch (IOException var2) {
      }

      this.writer = null;
      this.mirrorWriter = null;
   }

   public void countHitch() {
      this.hitches++;
   }

   public void countFreeze() {
      this.freezes++;
   }

   public int hitches() {
      return this.hitches;
   }

   public int freezes() {
      return this.freezes;
   }

   public Path currentLog() {
      return this.currentLog;
   }

   static String stackOf(Thread var0, int var1) {
      StringBuilder var2 = new StringBuilder();
      StackTraceElement[] var3 = var0.getStackTrace();

      for (int var4 = 0; var4 < Math.min(var1, var3.length); var4++) {
         var2.append("\n    at ").append(var3[var4]);
      }

      return var2.toString();
   }

   static String mainThreadStack(Thread var0, int var1) {
      return "thread=" + var0.getName() + " state=" + var0.getState() + stackOf(var0, var1);
   }
}
