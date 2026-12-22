package bf.debug;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class PerfTrace {
   public static final int IDLE = 0;
   public static final int GLFW_POLL = 1;
   public static final int SIM_TICK = 2;
   public static final int CHUNK_GEN = 3;
   public static final int LIGHTING = 4;
   public static final int MESH_SNAPSHOT = 5;
   public static final int VBO_UPLOAD = 6;
   public static final int AUTOSAVE = 7;
   public static final int RENDER_SUBMIT = 8;
   public static final int GLFW_SWAP = 9;
   public static final int SHADER_COMPILE = 10;
   public static final String[] PHASE_NAMES = new String[]{
      "idle", "glfwPollEvents", "simTick", "chunkGen", "lighting", "meshSnapshot", "vboUpload", "autosave", "renderSubmit", "glfwSwapBuffers", "shaderCompile"
   };
   public static final PerfTrace I = new PerfTrace();
   public static final int RING = 180;
   public volatile long phaseStartNs = System.nanoTime();
   public volatile int phase = 0;
   public volatile long lastFrameHeartbeatNs = System.nanoTime();
   public volatile long frameNo;
   private final long[] accNs = new long[PHASE_NAMES.length];
   private volatile long lastThreadId = -1L;
   private long gcCountBase;
   private long gcTimeBase;
   private final PerfTrace.Stats[] ring = new PerfTrace.Stats[180];
   private int head;
   private final PerfTrace.Stats scratch = new PerfTrace.Stats();
   private static final OperatingSystemMXBean OS_BEAN = (OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();

   private PerfTrace() {
   }

   public static void enter(int var0) {
      PerfTrace var1 = I;
      var1.phaseStartNs = System.nanoTime();
      var1.phase = var0;
   }

   public static long exit(int var0) {
      PerfTrace var1 = I;
      long var2 = System.nanoTime();
      long var4 = var2 - var1.phaseStartNs;
      var1.accNs[var0] = var1.accNs[var0] + var4;
      var1.phase = 0;
      var1.phaseStartNs = var2;
      return var4;
   }

   public double phaseMsSoFar(int var1) {
      return (double)this.accNs[var1] / 1000000.0;
   }

   public void frameEnd(float var1, float var2, float var3, float var4, float var5, int var6, long var7, int var9, int var10, int var11, int var12) {
      long var13 = System.nanoTime();
      PerfTrace.Stats var15 = this.scratch;
      long var16 = 0L;

      for (int var18 = 1; var18 < this.accNs.length; var18++) {
         var16 += this.accNs[var18];
      }

      var15.wallNs = var13;
      var15.frameMs = (float)var16 / 1000000.0F;
      var15.pollMs = this.ns(1);
      var15.tickMs = this.ns(2);
      var15.chunkGenMs = this.ns(3);
      var15.lightMs = this.ns(4);
      var15.meshSnapMs = this.ns(5);
      var15.uploadMs = this.ns(6);
      var15.saveMs = this.ns(7);
      var15.renderMs = this.ns(8);
      var15.swapMs = this.ns(9);
      var15.shaderMs = this.ns(10);
      var15.gpuSkyMs = var1;
      var15.gpuTerrainMs = var2;
      var15.gpuWaterMs = var3;
      var15.gpuPostMs = var4;
      var15.gpuTotalMs = var5;
      var15.drawCalls = var6;
      var15.tris = var7;
      var15.mesherQ = var9;
      var15.uploadQ = var10;
      var15.dirtyChunks = var11;
      var15.loadedChunks = var12;
      List<GarbageCollectorMXBean> var27 = ManagementFactory.getGarbageCollectorMXBeans();
      long var19 = 0L;
      long var21 = 0L;

      for (GarbageCollectorMXBean var24 : var27) {
         var19 += Math.max(0L, var24.getCollectionCount());
         var21 += Math.max(0L, var24.getCollectionTime());
      }

      var15.gcCount = (int)(var19 - this.gcCountBase);
      var15.gcTimeMs = (int)(var21 - this.gcTimeBase);
      this.gcCountBase = var19;
      this.gcTimeBase = var21;
      MemoryUsage var28 = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
      var15.heapUsedMb = (int)(var28.getUsed() >> 20);
      var15.heapMaxMb = (int)(var28.getMax() >> 20);
      var15.cpuPct = cpuPct();
      var15.hitch = false;
      synchronized (this.ring) {
         this.ring[this.head] = copy(var15);
         this.head = (this.head + 1) % 180;
      }

      Arrays.fill(this.accNs, 0L);
      this.lastFrameHeartbeatNs = var13;
      this.frameNo++;
      this.lastThreadId = Thread.currentThread().getId();
   }

   public void flagLastFrame() {
      synchronized (this.ring) {
         int var2 = (this.head - 1 + 180) % 180;
         if (this.ring[var2] != null) {
            this.ring[var2].hitch = true;
         }
      }
   }

   private float ns(int var1) {
      return (float)this.accNs[var1] / 1000000.0F;
   }

   private static PerfTrace.Stats copy(PerfTrace.Stats var0) {
      PerfTrace.Stats var1 = new PerfTrace.Stats();
      var1.wallNs = var0.wallNs;
      var1.frameMs = var0.frameMs;
      var1.pollMs = var0.pollMs;
      var1.tickMs = var0.tickMs;
      var1.chunkGenMs = var0.chunkGenMs;
      var1.lightMs = var0.lightMs;
      var1.meshSnapMs = var0.meshSnapMs;
      var1.uploadMs = var0.uploadMs;
      var1.saveMs = var0.saveMs;
      var1.renderMs = var0.renderMs;
      var1.swapMs = var0.swapMs;
      var1.shaderMs = var0.shaderMs;
      var1.otherMs = var0.otherMs;
      var1.gpuSkyMs = var0.gpuSkyMs;
      var1.gpuTerrainMs = var0.gpuTerrainMs;
      var1.gpuWaterMs = var0.gpuWaterMs;
      var1.gpuPostMs = var0.gpuPostMs;
      var1.gpuTotalMs = var0.gpuTotalMs;
      var1.heapUsedMb = var0.heapUsedMb;
      var1.heapMaxMb = var0.heapMaxMb;
      var1.gcCount = var0.gcCount;
      var1.gcTimeMs = var0.gcTimeMs;
      var1.mesherQ = var0.mesherQ;
      var1.uploadQ = var0.uploadQ;
      var1.dirtyChunks = var0.dirtyChunks;
      var1.loadedChunks = var0.loadedChunks;
      var1.drawCalls = var0.drawCalls;
      var1.tris = var0.tris;
      var1.cpuPct = var0.cpuPct;
      var1.hitch = var0.hitch;
      return var1;
   }

   public int snapshot(int var1, List<PerfTrace.Stats> var2) {
      synchronized (this.ring) {
         int var4 = 0;

         for (int var5 = 0; var5 < 180 && var4 < var1; var5++) {
            int var6 = (this.head - 1 - var5 + 360) % 180;
            PerfTrace.Stats var7 = this.ring[var6];
            if (var7 != null) {
               var2.add(0, var7);
               var4++;
            }
         }

         return var4;
      }
   }

   public long frames() {
      return this.frameNo;
   }

   public static float cpuPct() {
      double var0 = OS_BEAN.getProcessCpuLoad();
      return var0 < 0.0 ? -1.0F : (float)Math.round(var0 * 100.0);
   }

   public static double[] aggregate(List<PerfTrace.Stats> var0) {
      double[] var1 = new double[15];
      if (var0 != null && !var0.isEmpty()) {
         int var2 = var0.size();
         double var3 = 0.0;
         double[] var5 = new double[var2];

         for (int var6 = 0; var6 < var2; var6++) {
            PerfTrace.Stats var7 = (PerfTrace.Stats)var0.get(var6);
            var3 += (double)var7.frameMs;
            var5[var6] = (double)var7.frameMs;
            var1[4] += (double)var7.pollMs;
            var1[5] += (double)var7.tickMs;
            var1[6] += (double)var7.chunkGenMs;
            var1[7] += (double)var7.lightMs;
            var1[8] += (double)var7.meshSnapMs;
            var1[9] += (double)var7.uploadMs;
            var1[10] += (double)var7.saveMs;
            var1[11] += (double)var7.renderMs;
            var1[12] += (double)var7.swapMs;
            var1[13] += (double)var7.shaderMs;
         }

         var1[1] = var3 / (double)var2;
         var1[0] = var2 > 0 && var3 > 0.0 ? 1000.0 / var1[1] : 0.0;
         Arrays.sort(var5);
         var1[2] = var5[Math.min(var2 - 1, (int)Math.floor((double)var2 * 0.95))];
         var1[3] = var5[var2 - 1];
         var1[14] = Math.max(
            0.0, var1[1] * (double)var2 - (var1[4] + var1[5] + var1[6] + var1[7] + var1[8] + var1[9] + var1[10] + var1[11] + var1[12] + var1[13])
         );
         return var1;
      } else {
         return var1;
      }
   }

   public static String heartbeatLine(double[] var0, int var1, PerfTrace.Stats var2, int var3) {
      int var4 = Math.max(1, var1);
      return String.format(
         Locale.ROOT,
         "[hb] fps=%d avgMs=%.1f p95=%.1f max=%.1f | poll=%.1f tick=%.1f gen=%.1f light=%.1f meshUp=%.1f upload=%.1f save=%.1f render=%.1f swap=%.1f | gpu: sky=%.0f terr=%.0f water=%.0f post=%.0f total=%.0f | heap=%d/%dMB gc=%d/%dms | q: mesher=%d upload=%d dirty=%d loaded=%d | cpu=%d%% hitches=%d",
         (int)Math.round(var0[0]),
         var0[1],
         var0[2],
         var0[3],
         var0[4] / (double)var4,
         var0[5] / (double)var4,
         var0[6] / (double)var4,
         var0[7] / (double)var4,
         var0[8] / (double)var4,
         var0[9] / (double)var4,
         var0[10] / (double)var4,
         var0[11] / (double)var4,
         var0[12] / (double)var4,
         var2 == null ? 0.0F : var2.gpuSkyMs,
         var2 == null ? 0.0F : var2.gpuTerrainMs,
         var2 == null ? 0.0F : var2.gpuWaterMs,
         var2 == null ? 0.0F : var2.gpuPostMs,
         var2 == null ? 0.0F : var2.gpuTotalMs,
         var2 == null ? 0 : var2.heapUsedMb,
         var2 == null ? 0 : var2.heapMaxMb,
         var2 == null ? 0 : var2.gcCount,
         var2 == null ? 0 : var2.gcTimeMs,
         var2 == null ? 0 : var2.mesherQ,
         var2 == null ? 0 : var2.uploadQ,
         var2 == null ? 0 : var2.dirtyChunks,
         var2 == null ? 0 : var2.loadedChunks,
         var2 == null ? -1 : (int)var2.cpuPct,
         var3
      );
   }

   public static final class Stats {
      public long wallNs;
      public float frameMs;
      public float pollMs;
      public float tickMs;
      public float chunkGenMs;
      public float lightMs;
      public float meshSnapMs;
      public float uploadMs;
      public float saveMs;
      public float renderMs;
      public float swapMs;
      public float shaderMs;
      public float otherMs;
      public float gpuSkyMs;
      public float gpuTerrainMs;
      public float gpuWaterMs;
      public float gpuPostMs;
      public float gpuTotalMs;
      public int heapUsedMb;
      public int heapMaxMb;
      public int gcCount;
      public int gcTimeMs;
      public int mesherQ;
      public int uploadQ;
      public int dirtyChunks;
      public int loadedChunks;
      public int drawCalls;
      public long tris;
      public float cpuPct;
      public boolean hitch;
   }
}
