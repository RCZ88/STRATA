package bf.gfx;

import bf.debug.PerfTrace;
import bf.debug.StallWatchdog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ProfilerOverlay {
   public int page;
   public boolean logLive = true;
   public static final int PAGE_OFF = 0;
   public static final int PAGE_GPU = 1;
   public static final int PAGE_SYS = 2;
   public static final int PAGE_ALL = 3;
   /** R14B: the restrained expanded-profiler page (frame graph + the E1 metric
    *  panel). Deliberately a separate toggle from F3's compact corner readout. */
   public static final int PAGE_STATS = 4;
   public static final String[] PAGE_NAMES = new String[]{"OFF", "GPU", "SYSTEM", "ALL", "STATS"};
   private static final int RING = 180;
   private static final float GW = 368.0F;
   private static final float G1_H = 150.0F;
   private static final float G2_H = 130.0F;
   private static final float G3_H = 130.0F;
   private static final float GAP = 10.0F;
   private static final float[] C_TICK = new float[]{0.2F, 0.55F, 0.95F};
   private static final float[] C_GEN = new float[]{0.98F, 0.56F, 0.1F};
   private static final float[] C_MESH = new float[]{0.72F, 0.4F, 0.95F};
   private static final float[] C_SAVE = new float[]{0.95F, 0.22F, 0.28F};
   private static final float[] C_REND = new float[]{0.25F, 0.85F, 0.45F};
   private static final float[] C_OTH = new float[]{0.92F, 0.82F, 0.3F};
   private static final float[] C_REF_OK = new float[]{0.3F, 0.85F, 0.4F};
   private static final float[] C_REF_WARN = new float[]{0.95F, 0.75F, 0.25F};
   private static final float[] C_REF_BAD = new float[]{0.95F, 0.3F, 0.3F};
   private static final float[] C_WHITE = new float[]{0.95F, 0.97F, 1.0F};
   private static final float[] C_DIM = new float[]{0.5F, 0.55F, 0.62F};
   private static final float[] C_PANEL = new float[]{0.039F, 0.055F, 0.086F};
   private float frameScaleMs = 50.0F;
   private float gpuScaleMs = 40.0F;
   private final List<PerfTrace.Stats> frames = new ArrayList<>(180);
   public StallWatchdog watchdog;
   // STRATA 1.0 F3+G: the compact bottom-left frame/tick sparkline - its own
   // 180-frame ring view + EMA scale state (same idiom as the F4 frame
   // graph, but a tight 280x64 panel with two overlaid series).
   private final List<PerfTrace.Stats> sparkFrames = new ArrayList<>(180);
   private float sparkScaleMs = 50.0F;
   private static final float SPARK_W = 280.0F;
   private static final float SPARK_H = 64.0F;
   private static final float[] C_SPARK_FRAME = new float[]{0.98F, 0.66F, 0.22F};
   private static final float[] C_SPARK_TICK = new float[]{0.2F, 0.78F, 0.72F};

   /** R14B FIX (P0.1): the giant central performance text. The old call drew
    * this panel with s = 8 * (height/720) - the 8px margin had been folded into
    * the font scale, so every glyph was 5x8=40px wide, the panel 372*8=2976px
    * wide (far past the screen) and six 16*8=128px line advances covered the
    * whole world. Now s is the plain 720p-baseline scale like the graphs, the
    * F3 flag no longer drives ANY panel here (F3 is Hud's compact corner
    * readout), and the whole expanded profiler suspends while a production
    * screen owns the display. */
   public void draw(Ui2D var1, int var2, int var3, Renderer var5) {
      if (this.page == 0 || bf.ui.kit.KitApp.active()) {
         return;
      }

      boolean var7 = this.page == 1 || this.page == 3;
      boolean var8 = this.page == 2 || this.page == 3;
      boolean var14 = this.page == 4;
      this.frames.clear();
      PerfTrace.I.snapshot(180, this.frames);
      if (!this.frames.isEmpty()) {
         float var9 = Math.max(1.0F, (float)var3 / 720.0F);
         float var10 = (float)var2 - 368.0F * var9 - 8.0F * var9;
         float var11 = 8.0F * var9;
         if (var14) {
            this.drawFrameTimeGraph(var1, var10, var11, var9);
            var11 += 160.0F * var9;
            this.drawR14Stats(var1, var9, var5);
         }

         if (var7) {
            this.drawGpuGraph(var1, var10, var11, var9, var5);
            var11 += 140.0F * var9;
         }

         if (var8) {
            this.drawSystemGraph(var1, var10, var11, var9, var5);
         }
      }
   }

   private void drawR14Stats(Ui2D out, float s, Renderer r) {
      bf.gfx.FrameStats fs = bf.Main.perfStats();
      float x = 8.0F * s;
      float y = 8.0F * s;
      float w = 372.0F * s;
      float h = 118.0F * s;
      out.rect(x, y, w, h, 0.039F, 0.055F, 0.086F, 0.88F);
      out.rect(x, y, w, 2.0F * s, 0.98F, 0.72F, 0.19F, 0.9F);
      float ty = y + 10.0F * s;
      var txt = new String[] {
         String.format(java.util.Locale.ROOT, "FPS %.0f AVG  %.0f 1%%LOW   p99 %.2fms",
            fs.avgFps(), fs.fps1Low(), fs.p99Ms()),
         String.format(java.util.Locale.ROOT, "FRAME %.2fms avg  %.2fms worst   SIM %.2fms",
            fs.avgMs(), fs.worstMs(), fs.simMs()),
         String.format(java.util.Locale.ROOT,
            "GPU %.2fms (t %.2f w %.2f p %.2f)  DRAWS %d  TRIS %d",
            bf.Main.gpuTotalMs(), bf.Main.gpuTerrainMs(), bf.Main.gpuWaterMs(),
            bf.Main.gpuPostMs(), r.drawCalls, r.lastTriCount),
         String.format(java.util.Locale.ROOT, "CHUNKS %d vis / %d meshed   GC %dms",
            r.diagVisible, r.diagMeshed, bf.Main.gcPauseWindowMs()),
         bf.gfx.GcMonitor.heapLine(),
         bf.gfx.GcMonitor.directLine(),
      };
      for (String line : txt) {
         if (line != null && !line.isEmpty()) {
            // Ui2D.text(x, y, s, r, g, b, a, scale): the 5x7 bitmap glyphs at
            // scale s (s already tracks the 720p baseline like the graphs)
            out.text(x + 10.0F * s, ty, line, 0.82F, 0.88F, 0.94F, 0.95F, s);
         }
         ty += 16.0F * s;
      }
   }

   private void drawFrameTimeGraph(Ui2D var1, float var2, float var3, float var4) {
      float var5 = 368.0F * var4;
      float var6 = 150.0F * var4;
      this.panel(var1, var2, var3, var5, var6);
      float var7 = 0.0F;

      for (PerfTrace.Stats var9 : this.frames) {
         var7 = Math.max(var7, var9.frameMs);
      }

      this.frameScaleMs = this.frameScaleMs * 0.92F + Math.max(50.0F, var7) * 0.08F;
      float var18 = Math.max(50.0F, this.frameScaleMs * 1.08F);
      float var19 = var2 + 4.0F * var4;
      float var10 = var3 + 16.0F * var4;
      float var11 = var5 - 8.0F * var4;
      float var12 = var6 - 22.0F * var4;
      float var13 = var11 / 180.0F;

      for (int var14 = 0; var14 < this.frames.size(); var14++) {
         PerfTrace.Stats var15 = this.frames.get(var14);
         float var16 = var19 + (float)var14 * var13;
         float var17 = var16 + Math.max(1.0F, var13 * 0.9F);
         if (var17 > var19 + var11) {
            var17 = var19 + var11;
         }

         this.stack(var1, var15, var16, var10, var17, var10 + var12, var18, var15.hitch);
      }

      this.refLine(var1, var19, var10, var11, var12, 16.6F, var18, C_REF_OK, "60FPS");
      this.refLine(var1, var19, var10, var11, var12, 33.3F, var18, C_REF_WARN, "30FPS");
      this.refLine(var1, var19, var10, var11, var12, 50.0F, var18, C_REF_BAD, "20FPS");
      var1.text(var2 + 8.0F * var4, var3 + 3.0F * var4, "FRAME TIME " + (int)var18 + "MS SCALE", 0.85F, 0.88F, 0.95F, 0.95F, 0.75F * var4);
      this.legend(
         var1,
         var2 + 8.0F * var4,
         var3 + var6 - 9.0F * var4,
         var4,
         new float[][]{C_TICK, C_GEN, C_MESH, C_SAVE, C_REND, C_OTH},
         new String[]{"TICK", "GEN+LIGHT", "MESHUP", "SAVE", "RENDER", "OTHER"}
      );
   }

   /** STRATA 1.0 F3+G: the compact real-time frame(ms amber)/tick(ms teal)
    * sparkline, bottom-anchored at (x, bottomY), scaled to the 720p
    * baseline like the profiler graphs. Reuses the PerfTrace 180-frame ring
    * and the frame graph's auto-scale + 60/30/20 FPS reference idiom. The
    * existing F4 pages are untouched. */
   public void drawSparkline(Ui2D out, float x, float bottomY, float s) {
      this.sparkFrames.clear();
      PerfTrace.I.snapshot(180, this.sparkFrames);
      if (this.sparkFrames.isEmpty()) {
         return;
      }

      float w = SPARK_W * s;
      float h = SPARK_H * s;
      float y = bottomY - h;
      this.panel(out, x, y, w, h);
      float mx = 0.0F;

      for (PerfTrace.Stats st : this.sparkFrames) {
         mx = Math.max(mx, st.frameMs);
      }

      // same EMA auto-scale as drawFrameTimeGraph (50 ms floor keeps the
      // 20FPS reference on-scale in the calm case)
      this.sparkScaleMs = this.sparkScaleMs * 0.92F + Math.max(50.0F, mx) * 0.08F;
      float scale = Math.max(50.0F, this.sparkScaleMs * 1.08F);
      float gx = x + 4.0F * s;
      float gy = y + 12.0F * s;
      float gw = w - 8.0F * s;
      float gh = h - 20.0F * s;
      float bw = gw / 180.0F;

      for (int i = 0; i < this.sparkFrames.size(); i++) {
         PerfTrace.Stats st = this.sparkFrames.get(i);
         float bx = gx + (float)i * bw;
         float bwe = Math.max(1.0F, bw * 0.9F);
         float fh = Math.min(gh, st.frameMs / scale * gh);
         out.rect(bx, gy + gh - fh, bwe, fh, C_SPARK_FRAME[0], C_SPARK_FRAME[1], C_SPARK_FRAME[2], 0.85F);
         // tick ms overlays the frame bar (narrower, drawn on top)
         float th = Math.min(gh, st.tickMs / scale * gh);
         out.rect(bx, gy + gh - th, Math.max(1.0F, bwe * 0.45F), th, C_SPARK_TICK[0], C_SPARK_TICK[1], C_SPARK_TICK[2], 0.95F);
      }

      this.refLine(out, gx, gy, gw, gh, 16.6F, scale, C_REF_OK, "60FPS");
      this.refLine(out, gx, gy, gw, gh, 33.3F, scale, C_REF_WARN, "30FPS");
      this.refLine(out, gx, gy, gw, gh, 50.0F, scale, C_REF_BAD, "20FPS");
      out.text(x + 8.0F * s, y + 2.0F * s, "FRAME/TICK " + (int)scale + "MS SCALE", 0.85F, 0.88F, 0.95F, 0.95F, 0.75F * s);
      this.legend(
         out,
         x + 8.0F * s,
         y + h - 8.0F * s,
         s,
         new float[][]{C_SPARK_FRAME, C_SPARK_TICK},
         new String[]{"FRAME", "TICK"}
      );
   }

   private void stack(Ui2D var1, PerfTrace.Stats var2, float var3, float var4, float var5, float var6, float var7, boolean var8) {
      float var9 = (var6 - var4) / var7;
      float[] var10 = new float[]{
         var2.tickMs,
         var2.chunkGenMs + var2.lightMs,
         var2.meshSnapMs + var2.uploadMs,
         var2.saveMs,
         var2.renderMs + var2.swapMs + var2.shaderMs,
         var2.pollMs
            + Math.max(
               0.0F,
               var2.frameMs
                  - (var2.tickMs + var2.chunkGenMs + var2.lightMs + var2.meshSnapMs + var2.uploadMs + var2.saveMs + var2.renderMs + var2.swapMs + var2.shaderMs)
            )
      };
      float[][] var11 = new float[][]{C_TICK, C_GEN, C_MESH, C_SAVE, C_REND, C_OTH};
      float var12 = var6;

      for (int var13 = 0; var13 < var10.length; var13++) {
         float var14 = var10[var13] * var9;
         if (var14 > 0.0F && var12 - var14 >= var4 - 0.5F) {
            float var15 = Math.max(var4, var12 - var14);
            var1.rect(var3, var15, var5 - var3, var12 - var15, var11[var13][0], var11[var13][1], var11[var13][2], 0.78F);
            var12 = var15;
         }

         if (var12 <= var4) {
            break;
         }
      }

      if (var8) {
         var1.rect(var3, var4, Math.max(1.0F, var5 - var3) * 0.5F, var6 - var4, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.5F);
      }
   }

   private void drawGpuGraph(Ui2D var1, float var2, float var3, float var4, Renderer var5) {
      float var6 = 368.0F * var4;
      float var7 = 130.0F * var4;
      this.panel(var1, var2, var3, var6, var7);
      float var8 = 0.0F;

      for (PerfTrace.Stats var10 : this.frames) {
         var8 = Math.max(var8, var10.gpuTotalMs);
      }

      this.gpuScaleMs = this.gpuScaleMs * 0.92F + Math.max(16.7F, var8) * 0.08F;
      float var26 = Math.max(16.7F, this.gpuScaleMs * 1.08F);
      float var27 = var2 + 4.0F * var4;
      float var11 = var3 + 16.0F * var4;
      float var12 = var6 - 8.0F * var4;
      float var13 = var7 - 24.0F * var4;
      float var14 = var12 / 180.0F;

      for (int var15 = 0; var15 < this.frames.size(); var15++) {
         PerfTrace.Stats var16 = this.frames.get(var15);
         float var17 = var27 + (float)var15 * var14;
         float var18 = Math.min(var17 + Math.max(1.0F, var14 * 0.9F), var27 + var12);
         float var19 = var13 / var26;
         float var20 = var11 + var13;
         float[] var21 = new float[]{var16.gpuPostMs, var16.gpuWaterMs, var16.gpuTerrainMs, var16.gpuSkyMs};
         float[][] var22 = new float[][]{{0.55F, 0.35F, 0.95F}, {0.25F, 0.6F, 0.95F}, {0.2F, 0.5F, 0.35F}, {0.6F, 0.75F, 0.95F}};

         for (int var23 = 0; var23 < var21.length; var23++) {
            float var24 = var21[var23] * var19;
            if (var24 > 0.0F) {
               float var25 = Math.max(var11, var20 - var24);
               var1.rect(var17, var25, var18 - var17, var20 - var25, var22[var23][0], var22[var23][1], var22[var23][2], 0.8F);
               var20 = var25;
            }
         }

         if (var16.hitch) {
            var1.rect(var17, var11, Math.max(1.0F, var18 - var17) * 0.5F, var13, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.5F);
         }
      }

      this.refLine(var1, var27, var11, var12, var13, 16.6F, var26, C_REF_OK, "60HZ");
      this.refLine(var1, var27, var11, var12, var13, 33.3F, var26, C_REF_WARN, "30HZ");
      PerfTrace.Stats var28 = this.frames.get(this.frames.size() - 1);
      float var29 = var28.frameMs > 0.01F ? Math.min(999.0F, var28.gpuTotalMs / var28.frameMs * 100.0F) : 0.0F;
      String var30 = var5.vramTotalMb > 0 ? var5.vramUsedMb + "/" + var5.vramTotalMb + "MB" : "N/A";
      var1.text(var2 + 8.0F * var4, var3 + 3.0F * var4, "GPU PASSES  SCALE " + (int)var26 + "MS", 0.85F, 0.88F, 0.95F, 0.95F, 0.75F * var4);
      var1.text(
         var2 + 8.0F * var4,
         var3 + var7 - 9.0F * var4,
         String.format(Locale.ROOT, "BUSY %d%%   VRAM %s   DRAWS %d   TRIS %d", (int)var29, var30, var28.drawCalls, var28.tris),
         0.8F,
         0.85F,
         0.92F,
         0.95F,
         0.75F * var4
      );
   }

   private void drawSystemGraph(Ui2D var1, float var2, float var3, float var4, Renderer var5) {
      float var6 = 368.0F * var4;
      float var7 = 130.0F * var4;
      this.panel(var1, var2, var3, var6, var7);
      float var8 = var2 + 4.0F * var4;
      float var9 = var3 + 16.0F * var4;
      float var10 = var6 - 8.0F * var4;
      float var11 = var7 - 24.0F * var4;
      int var12 = this.frames.size();
      var1.rect(var8, var9 + var11 * 0.5F, var10, 1.0F, C_DIM[0], C_DIM[1], C_DIM[2], 0.35F);
      var1.rect(var8, var9, var10, 1.0F, C_DIM[0], C_DIM[1], C_DIM[2], 0.5F);
      float var13 = var10 / (float)Math.max(1, var12 - 1);

      for (int var14 = 0; var14 < var12; var14++) {
         PerfTrace.Stats var15 = this.frames.get(var14);
         float var16 = var8 + (float)var14 * var13;
         if (var14 > 0) {
            PerfTrace.Stats var17 = this.frames.get(var14 - 1);
            line(
               var1,
               var16 - var13,
               this.yOf(var17.heapUsedMb, var17.heapMaxMb, var9, var11),
               var16,
               this.yOf(var15.heapUsedMb, var15.heapMaxMb, var9, var11),
               0.3F,
               0.85F,
               0.92F
            );
            if (var17.cpuPct >= 0.0F && var15.cpuPct >= 0.0F) {
               line(
                  var1, var16 - var13, this.yOf((int)var17.cpuPct, 100, var9, var11), var16, this.yOf((int)var15.cpuPct, 100, var9, var11), 0.95F, 0.7F, 0.25F
               );
            }
         }

         if (var15.gcCount > 0 || var15.hitch) {
            var1.rect(var16, var9, Math.max(1.0F, var13 * 0.4F), 4.0F * var4, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.85F);
            var1.rect(var16, var9 + var11 - 2.0F * var4, Math.max(1.0F, var13 * 0.4F), 2.0F * var4, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.6F);
         }
      }

      PerfTrace.Stats var18 = this.frames.get(var12 - 1);
      String var19 = "MESHERQ " + var18.mesherQ + "  UPLOADQ " + var18.uploadQ + "  DIRTY " + var18.dirtyChunks + "  LOADED " + var18.loadedChunks;
      if (this.watchdog != null) {
         var19 = var19
            + "  STALLS "
            + (this.watchdog.hitches() + this.watchdog.freezes())
            + " (H"
            + this.watchdog.hitches()
            + "/F"
            + this.watchdog.freezes()
            + ")";
      }

      var1.text(var2 + 8.0F * var4, var3 + 3.0F * var4, "HEAP % + CPU %", 0.85F, 0.88F, 0.95F, 0.95F, 0.75F * var4);
      var1.text(var2 + 8.0F * var4, var3 + var7 - 18.0F * var4, var19.toUpperCase(), 0.8F, 0.85F, 0.92F, 0.95F, 0.75F * var4);
      var1.text(
         var2 + 8.0F * var4,
         var3 + var7 - 9.0F * var4,
         this.logLive ? "LOG: LOGS/LATEST_PERF.LOG" : "LOG: OFF",
         C_DIM[0],
         C_DIM[1],
         C_DIM[2],
         0.95F,
         0.75F * var4
      );
   }

   private float yOf(int var1, int var2, float var3, float var4) {
      float var5 = var2 > 0 ? Math.clamp((float)var1 / (float)var2, 0.0F, 1.0F) : 0.0F;
      return var3 + var4 * (1.0F - var5);
   }

   private void panel(Ui2D var1, float var2, float var3, float var4, float var5) {
      var1.rect(var2, var3, var4, var5, C_PANEL[0], C_PANEL[1], C_PANEL[2], 0.66F);
      var1.rect(var2, var3, var4, 1.0F, 0.55F, 0.6F, 0.68F, 0.85F);
      var1.rect(var2, var3 + var5 - 1.0F, var4, 1.0F, 0.3F, 0.33F, 0.38F, 0.7F);
   }

   private void refLine(Ui2D var1, float var2, float var3, float var4, float var5, float var6, float var7, float[] var8, String var9) {
      if (!(var6 > var7)) {
         float var10 = var3 + var5 * (1.0F - var6 / var7);
         var1.rect(var2, var10, var4, 1.0F, var8[0], var8[1], var8[2], 0.55F);
         var1.text(var2 + var4 - (float)var1.textWidth(var9, 0.6F) - 2.0F, var10 - 3.6000001F - 1.0F, var9, var8[0], var8[1], var8[2], 0.85F, 0.6F);
      }
   }

   private void legend(Ui2D var1, float var2, float var3, float var4, float[][] var5, String[] var6) {
      float var7 = var2;
      float var8 = 4.0F * var4;

      for (int var9 = 0; var9 < var6.length; var9++) {
         var1.rect(var7, var3, var8, var8, var5[var9][0], var5[var9][1], var5[var9][2], 0.9F);
         var1.text(var7 + var8 + 3.0F, var3 - 1.5F, var6[var9], C_WHITE[0], C_WHITE[1], C_WHITE[2], 0.7F, 0.62F * var4);
         var7 += var8 + (float)var1.textWidth(var6[var9], 0.62F * var4) + 12.0F;
      }
   }

   private static void line(Ui2D var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      float var8 = Math.max(Math.abs(var3 - var1), Math.abs(var4 - var2));
      if (var8 < 0.5F) {
         var0.rect(var1, var2, 1.0F, 1.0F, var5, var6, var7, 0.9F);
      } else {
         float var9 = 1.0F;
         if (Math.abs(var3 - var1) >= Math.abs(var4 - var2)) {
            var0.rect(Math.min(var1, var3), Math.min(var2, var4), Math.max(1.0F, Math.abs(var3 - var1)), var9, var5, var6, var7, 0.9F);
         } else {
            var0.rect(Math.min(var1, var3), Math.min(var2, var4), var9, Math.max(1.0F, Math.abs(var4 - var2)), var5, var6, var7, 0.9F);
         }
      }
   }
}
