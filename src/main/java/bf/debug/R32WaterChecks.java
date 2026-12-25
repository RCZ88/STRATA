package bf.debug;

import bf.world.BlockView;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R32 battery — the water-body ELIGIBILITY MASK (regression D: "every water
 * surface appears wavy / the global ocean bug") + the inventory icon chain
 * is pinned by R32IconChecks, the settings overflow law by the GLGate sweep.
 *
 * Everything here runs headless: the classification kernel is exercised on
 * synthetic BlockView geometry (the exact shapes the spec demands - puddle,
 * pond, river, lake, ocean, shoreline, waterfall lip), the crack law is
 * proven by evaluating the same world cell from two different chunk-cache
 * states, and the shader/layout wiring is pinned by source scans (the
 * KingTideChecks/R28Checks pattern).
 */
public final class R32WaterChecks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   private static String src(String rel) {
      try {
         return Files.readString(Path.of(rel));
      } catch (Throwable t) {
         return "";
      }
   }

   // =====================================================================
   // synthetic geometry: a water-body grid the eligibility kernel can walk
   // =====================================================================
   /** id 9 = water throughout; 1 = solid; 0 = air; flow level per cell. */
   static final class Grid implements BlockView {
      final int w;
      final int h;
      final int d;
      final int[] blocks;
      final int[] flow;

      Grid(int w, int h, int d) {
         this.w = w;
         this.h = h;
         this.d = d;
         this.blocks = new int[w * h * d];
         this.flow = new int[w * h * d];
      }

      void set(int x, int y, int z, int id, int flowLevel) {
         if (x < 0 || y < 0 || z < 0 || x >= this.w || y >= this.h || z >= this.d) {
            return;
         }
         int i = (y * this.d + z) * this.w + x;
         this.blocks[i] = id;
         this.flow[i] = flowLevel;
      }

      void pool(int x0, int z0, int x1, int z1, int y, int depth) {
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               for (int dy = 0; dy < depth; dy++) {
                  this.set(x, y - dy, z, 9, dy == 0 ? 8 : 0);
               }
            }
         }
      }

      @Override
      public int getBlock(int x, int y, int z) {
         if (x < 0 || y < 0 || z < 0 || x >= this.w || y >= this.h || z >= this.d) {
            return 0; // outside reads as air (never -1: registry-safe)
         }
         return this.blocks[(y * this.d + z) * this.w + x];
      }

      @Override
      public int getSky(int x, int y, int z) {
         return 15;
      }

      @Override
      public int getBlk(int x, int y, int z) {
         return 15;
      }

      @Override
      public int getFlowAt(int x, int y, int z) {
         if (x < 0 || y < 0 || z < 0 || x >= this.w || y >= this.h || z >= this.d) {
            return 0;
         }
         return this.flow[(y * this.d + z) * this.w + x];
      }
   }

   public static void run() {
      // ------------------------------------------------------------------
      // A. the pure classification kernel (spec thresholds, no BlockView)
      // ------------------------------------------------------------------
      int puddle = bf.water.WaterEligibility.classify(7.0F, false, 1.5F, 1.0F, 1, 0.0F, false);
      check("r32 water A1: an isolated puddle classifies FLAT with zero geo weight",
          bf.water.WaterEligibility.stateOf(puddle) == bf.water.WaterEligibility.STATE_FLAT
              && bf.water.WaterEligibility.geoWeightOf(puddle) == 0.0F,
          "state=" + bf.water.WaterEligibility.stateOf(puddle));

      int pond = bf.water.WaterEligibility.classify(80.0F, false, 2.5F, 2.5F, 2, 0.0F, false);
      check("r32 water A2: a small enclosed pond classifies RIPPLING, never swell",
          bf.water.WaterEligibility.stateOf(pond) == bf.water.WaterEligibility.STATE_RIPPLING
              && bf.water.WaterEligibility.geoWeightOf(pond) == 0.0F,
          "state=" + bf.water.WaterEligibility.stateOf(pond));

      int river = bf.water.WaterEligibility.classify(500.0F, true, 8.0F, 1.0F, 4, 1.5F, false);
      check("r32 water A3: a river with live flow classifies FLOWING (never ocean swell)",
          bf.water.WaterEligibility.stateOf(river) == bf.water.WaterEligibility.STATE_FLOWING
              && bf.water.WaterEligibility.geoWeightOf(river) == 0.0F,
          "state=" + bf.water.WaterEligibility.stateOf(river));

      int lake = bf.water.WaterEligibility.classify(512.0F, true, 8.0F, 4.0F, 6, 0.0F, false);
      check("r32 water A4: an open fetch-eligible deep body classifies SWELL with full geo weight",
          bf.water.WaterEligibility.stateOf(lake) == bf.water.WaterEligibility.STATE_SWELL
              && bf.water.WaterEligibility.geoWeightOf(lake) >= 0.99F,
          "state=" + bf.water.WaterEligibility.stateOf(lake)
              + " geo=" + bf.water.WaterEligibility.geoWeightOf(lake));

      int shoal = bf.water.WaterEligibility.classify(512.0F, true, 8.0F, 2.0F, 2, 0.0F, false);
      check("r32 water A5: swell shoaling into shallow water classifies BREAKING (foam lane)",
          bf.water.WaterEligibility.stateOf(shoal) == bf.water.WaterEligibility.STATE_BREAKING,
          "state=" + bf.water.WaterEligibility.stateOf(shoal));

      int shore = bf.water.WaterEligibility.classify(512.0F, true, 8.0F, 0.0F, 6, 0.0F, false);
      check("r32 water A6: a cell AT the bank has zero geo weight (the shoreline weld)",
          bf.water.WaterEligibility.geoWeightOf(shore) == 0.0F,
          "geo=" + bf.water.WaterEligibility.geoWeightOf(shore));

      int shallow = bf.water.WaterEligibility.classify(512.0F, true, 8.0F, 4.0F, 1, 0.0F, false);
      check("r32 water A7: a 1 m deep column cannot carry swell (depth ramp floor)",
          bf.water.WaterEligibility.geoWeightOf(shallow) == 0.0F,
          "geo=" + bf.water.WaterEligibility.geoWeightOf(shallow));

      // ------------------------------------------------------------------
      // B. the synthetic-grid battery (the full evaluation path)
      // ------------------------------------------------------------------
      // B1. a 3x3 puddle on solid ground: every cell FLAT.
      Grid g1 = new Grid(24, 8, 24);
      g1.pool(10, 10, 12, 12, 4, 1);
      int p1 = bf.water.WaterEligibility.evaluate(g1, 11, 4, 11, 9);
      check("r32 water B1: a 3x3 one-deep puddle evaluates FLAT (no heaving puddles)",
          bf.water.WaterEligibility.stateOf(p1) == bf.water.WaterEligibility.STATE_FLAT,
          "state=" + bf.water.WaterEligibility.stateOf(p1));

      // B2. a 10x10 pond, 2 deep: RIPPLING, zero displacement.
      Grid g2 = new Grid(40, 8, 40);
      g2.pool(5, 5, 14, 14, 4, 2);
      int p2 = bf.water.WaterEligibility.evaluate(g2, 9, 4, 9, 9);
      check("r32 water B2: a 10x10 pond evaluates RIPPLING (normal-map life only)",
          bf.water.WaterEligibility.stateOf(p2) == bf.water.WaterEligibility.STATE_RIPPLING
              && bf.water.WaterEligibility.geoWeightOf(p2) == 0.0F,
          "state=" + bf.water.WaterEligibility.stateOf(p2));

      // B3. a wide ocean: interior SWELL, geo 1; the bank-adjacent cell lower.
      Grid g3 = new Grid(48, 8, 48);
      g3.pool(8, 8, 39, 39, 4, 6);
      int oceanIn = bf.water.WaterEligibility.evaluate(g3, 24, 4, 24, 9);
      int oceanEdge = bf.water.WaterEligibility.evaluate(g3, 10, 4, 24, 9);
      check("r32 water B3: an open ocean interior evaluates SWELL at full weight",
          bf.water.WaterEligibility.stateOf(oceanIn) == bf.water.WaterEligibility.STATE_SWELL
              && bf.water.WaterEligibility.geoWeightOf(oceanIn) >= 0.99F,
          "state=" + bf.water.WaterEligibility.stateOf(oceanIn)
              + " geo=" + bf.water.WaterEligibility.geoWeightOf(oceanIn));
      check("r32 water B4: the ocean's bank-adjacent cell carries strictly less weight (shore damping)",
          bf.water.WaterEligibility.geoWeightOf(oceanEdge) < bf.water.WaterEligibility.geoWeightOf(oceanIn)
              && bf.water.WaterEligibility.geoWeightOf(oceanEdge) >= 0.0F,
          "edgeGeo=" + bf.water.WaterEligibility.geoWeightOf(oceanEdge));

      // B5. a river: a 3-wide channel with a live CA gradient -> FLOWING.
      Grid g4 = new Grid(48, 8, 48);
      for (int z = 4; z < 44; z++) {
         for (int x = 22; x <= 24; x++) {
            for (int dy = 0; dy < 3; dy++) {
               int lvl = x == 22 ? 8 : (x == 23 ? 6 : 4);
               g4.set(x, 4 - dy, z, 9, dy == 0 ? lvl : 0);
            }
         }
      }
      int riverCell = bf.water.WaterEligibility.evaluate(g4, 23, 4, 24, 9);
      check("r32 water B5: a flowing river channel evaluates FLOWING (no cross-channel ocean swell)",
          bf.water.WaterEligibility.stateOf(riverCell) == bf.water.WaterEligibility.STATE_FLOWING,
          "state=" + bf.water.WaterEligibility.stateOf(riverCell));

      // B6. the corner rule: a shoreline corner welds to 0, the offshore
      //     corner rides the average of its 4 cells.
      float geoBank = bf.water.WaterEligibility.cornerGeo(g3, 8, 4, 24, 9);
      float geoIn = bf.water.WaterEligibility.cornerGeo(g3, 24, 4, 24, 9);
      check("r32 water B6: the corner rule locks the shoreline corner to zero displacement",
          geoBank == 0.0F && geoIn >= 0.99F,
          "bank=" + geoBank + " interior=" + geoIn);

      // B7. the crack law: the same cell + corner evaluate IDENTICALLY from
      //     a different chunk-cache state (the cache reset path) and the
      //     probe cap keeps far-shore geometry from changing the verdict.
      int first = bf.water.WaterEligibility.cellMask(g3, 24, 4, 24, 9);
      int again = bf.water.WaterEligibility.cellMask(g3, 24, 4, 24, 9);
      int shifted = bf.water.WaterEligibility.cellMask(g3, 24, 4, 25, 9); // cz shift clears the cache
      check("r32 water B7: chunk-cache resets never change a cell's verdict (cross-chunk crack law)",
          first == again && first == shifted,
          "first=" + first + " again=" + again + " shifted=" + shifted);

      // B8. the probe cap law: an ocean whose shore lies BEYOND the probe cap
      //     classifies exactly like an infinite one (determinism at the
      //     snapshot margin - two adjacent chunks must agree).
      Grid g5 = new Grid(48, 8, 48);
      g5.pool(4, 4, 43, 43, 4, 6);
      int wide = bf.water.WaterEligibility.evaluate(g5, 24, 4, 24, 9);
      int wideState = bf.water.WaterEligibility.stateOf(wide);
      check("r32 water B8: probe-capped open water reads as open water (the cap cannot invent shores)",
          wideState == bf.water.WaterEligibility.STATE_SWELL
              && wideState == bf.water.WaterEligibility.stateOf(oceanIn),
          "state=" + wideState);

      // ------------------------------------------------------------------
      // C. the wiring pins (shader + layout + renderer)
      // ------------------------------------------------------------------
      String vert = src("src/main/resources/shaders/water.vert");
      check("r32 water C1: water.vert gates the Gerstner field by the per-corner mask",
          vert.contains("layout(location = 7) in float aGeoWeight")
              && vert.contains("layout(location = 8) in float aWaterState")
              && vert.contains("uWfMaster > 0.5 && aGeoWeight > 0.001")
              && vert.contains("gy *= aGeoWeight")
              && vert.contains("vGeoWeight")
              && vert.contains("vWaterState"));
      check("r32 water C2: the no-field curl path scales swell by the mask + churn by the state",
          vert.contains("swell * aGeoWeight + churn * r32RippleWeight(aWaterState)")
              && vert.contains("if (uWfMaster < 0.5) {"));
      String frag = src("src/main/resources/shaders/water.frag");
      check("r32 water C3: water.frag consumes the mask + state (normal, curl, foam)",
          frag.contains("in float vGeoWeight")
              && frag.contains("in float vWaterState")
              && frag.contains("float ripW = 0.15 + 0.85 * max(r32RippleWeight(vWaterState), vGeoWeight)")
              && frag.contains("curlSlope *= (vEmis > 0.5) ? 1.0"));
      check("r32 water C4: foam is CONDITIONAL (shore gate + flow gate + crest whitecaps)",
          frag.contains("r32ShoreGate")
              && frag.contains("r32FlowGate")
              && frag.contains("float crestFoam")
              && frag.contains("vWaterState >= 2.5")
              && frag.contains("0.55 * clamp(flowMag * 3.0, 0.0, 1.0)"));
      String vf = src("src/main/java/bf/gfx/VertexFormat.java");
      check("r32 water C5: the liquid layout is 11 floats / 44 bytes with the mask attributes",
          vf.contains("LIQUID_FLOATS = 11")
              && vf.contains("LIQUID_STRIDE = 44")
              && vf.contains("44, 36L") && vf.contains("44, 40L"));
      String mesher = src("src/main/java/bf/world/Mesher.java");
      check("r32 water C6: the mesher bakes per-corner geo + state on the top face",
          mesher.contains("WaterEligibility.cornerGeo(var0, var2, var3, var4, var5)")
              && mesher.contains("WaterEligibility.cornerState(var0, var2, var3, var4 + 1, var5)")
              && mesher.contains("new Mesher.Buf(11)"));
      String rnd = src("src/main/java/bf/gfx/Renderer.java");
      check("r32 water C7: Renderer binds the 11-float liquid layout everywhere it matters",
          rnd.contains("this.makeVao(var4[3], 11, var5, 3)")
              && rnd.contains("var2 == 11")
              && rnd.contains("int r28Stride = var8b == 3 ? 11 : 13;"));

      // ------------------------------------------------------------------
      // D. the CPU/GPU single-evaluation law on the masked path
      // ------------------------------------------------------------------
      bf.water.WaveField wf = new bf.water.WaveField(1337L);
      double t = 12345.678;
      double raw = wf.heightAt(64.0, 64.0, t);
      double masked0 = wf.heightAt(64.0, 64.0, t, 0.0F);
      double masked1 = wf.heightAt(64.0, 64.0, t, 1.0F);
      double maskedHalf = wf.heightAt(64.0, 64.0, t, 0.5F);
      check("r32 water D1: the masked CPU height matches the GPU's linear mask (geo=0 flat, geo=1 raw)",
          masked0 == 0.0
              && Math.abs(masked1 - raw) < 1.0E-9
              && Math.abs(maskedHalf - raw * 0.5) < 1.0E-9,
          "raw=" + (float)raw + " m0=" + (float)masked0 + " mHalf=" + (float)maskedHalf);
   }
}
