package bf.world.gen;

import bf.util.Noise;
import bf.util.Rng;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class StrataLayout {
   private final List<StrataLayout.Stratum> strata = new ArrayList<>();
   private final long seed;
   private final double ringBlend;
   private final Noise nSlab;
   private final Noise nPool;
   private final Noise nWarp;
   private final Noise nTrenchFloor;
   private final Noise nFault;
   private final long cellHashSeed;

   private StrataLayout(long var1, double var3) {
      this.seed = var1;
      this.ringBlend = var3;
      this.nSlab = new Noise(var1 ^ 1366402993L);
      this.nPool = new Noise(var1 ^ 1366402994L);
      this.nWarp = new Noise(var1 ^ 1366402995L);
      this.nTrenchFloor = new Noise(var1 ^ 1366402996L);
      this.nFault = new Noise(var1 ^ 1366402997L);
      this.cellHashSeed = var1 ^ 1366402998L;
   }

   public static StrataLayout load(long var0) {
      double var2 = 60.0;
      List<StrataLayout.Stratum> var4 = new ArrayList<>();

      try (InputStream var5 = StrataLayout.class.getResourceAsStream("/worldgen/strata_layout.json")) {
         if (var5 == null) {
            throw new IllegalStateException("strata_layout.json missing from classpath");
         }

         JsonObject var6 = (JsonObject)new Gson().fromJson(new String(var5.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
         if (var6.has("ringBlend")) {
            var2 = var6.get("ringBlend").getAsDouble();
         }

         for (JsonElement var8 : var6.getAsJsonArray("strata")) {
            JsonObject var9 = var8.getAsJsonObject();
            StrataLayout.Stratum var10 = new StrataLayout.Stratum();
            var10.id = var9.get("id").getAsInt();
            var10.name = var9.has("name") ? var9.get("name").getAsString() : "";
            var10.rInner = var9.get("rInner").getAsInt();
            var10.rOuter = var9.get("rOuter").getAsInt();
            var10.yMin = var9.get("yMin").getAsInt();
            var10.yMax = var9.get("yMax").getAsInt();
            var10.campaign = var9.has("campaign") ? var9.get("campaign").getAsString() : "";
            JsonObject var11 = var9.has("landforms") ? var9.getAsJsonObject("landforms") : null;
            if (var11 != null) {
               if (var11.has("tiltedSlabs")) {
                  JsonObject var12 = var11.getAsJsonObject("tiltedSlabs");
                  var10.slabWavelength = var12.has("wavelength") ? var12.get("wavelength").getAsDouble() : var10.slabWavelength;
                  var10.slabAmplitude = var12.has("amplitude") ? var12.get("amplitude").getAsDouble() : var10.slabAmplitude;
                  var10.slabOctaves = var12.has("octaves") ? var12.get("octaves").getAsInt() : var10.slabOctaves;
                  var10.poolThreshold = var12.has("poolThreshold") ? var12.get("poolThreshold").getAsDouble() : var10.poolThreshold;
                  var10.poolTarget = var12.has("poolTarget") ? var12.get("poolTarget").getAsDouble() : var10.poolTarget;
               }

               if (var11.has("hexBenches")) {
                  JsonObject var24 = var11.getAsJsonObject("hexBenches");
                  var10.benchStep = var24.has("step") ? var24.get("step").getAsDouble() : var10.benchStep;
                  JsonArray var13 = var24.has("windDir") ? var24.getAsJsonArray("windDir") : null;
                  if (var13 != null && var13.size() == 2) {
                     double var14 = var13.get(0).getAsDouble();
                     double var16 = var13.get(1).getAsDouble();
                     double var18 = Math.hypot(var14, var16);
                     if (var18 > 1.0E-6) {
                        var10.windX = var14 / var18;
                        var10.windZ = var16 / var18;
                     }
                  }

                  var10.stretch = var24.has("stretch") ? var24.get("stretch").getAsDouble() : var10.stretch;
                  var10.warpAmplitude = var24.has("warpAmplitude") ? var24.get("warpAmplitude").getAsDouble() : var10.warpAmplitude;
               }

               if (var11.has("trench")) {
                  JsonObject var25 = var11.getAsJsonObject("trench");
                  var10.trenchFloorMin = var25.has("floorMin") ? var25.get("floorMin").getAsInt() : var10.trenchFloorMin;
                  var10.trenchFloorMax = var25.has("floorMax") ? var25.get("floorMax").getAsInt() : var10.trenchFloorMax;
                  var10.trenchFloorWavelength = var25.has("floorWavelength") ? var25.get("floorWavelength").getAsInt() : var10.trenchFloorWavelength;
                  var10.sectorBlendDeg = var25.has("sectorBlendDeg") ? var25.get("sectorBlendDeg").getAsInt() : var10.sectorBlendDeg;
                  if (var25.has("sectorsDeg")) {
                     JsonArray var29 = var25.getAsJsonArray("sectorsDeg");
                     var10.trenchSectorsDeg = new double[var29.size()][];
                     var10.trenchOnly = var29.size() > 0;

                     for (int var30 = 0; var30 < var29.size(); var30++) {
                        JsonArray var15 = var29.get(var30).getAsJsonArray();
                        var10.trenchSectorsDeg[var30] = new double[]{var15.get(0).getAsDouble(), var15.get(1).getAsDouble()};
                     }
                  }
               }

               if (var11.has("spires")) {
                  JsonObject var26 = var11.getAsJsonObject("spires");
                  var10.spireCell = var26.has("cell") ? var26.get("cell").getAsDouble() : var10.spireCell;
                  var10.spireLiftMax = var26.has("liftMax") ? var26.get("liftMax").getAsDouble() : var10.spireLiftMax;
                  var10.spireQuantStep = var26.has("quantStep") ? var26.get("quantStep").getAsDouble() : var10.spireQuantStep;
               }

               if (var11.has("rift")) {
                  JsonObject var27 = var11.getAsJsonObject("rift");
                  var10.faultOffset = var27.has("faultOffset") ? var27.get("faultOffset").getAsDouble() : var10.faultOffset;
                  var10.faultWavelength = var27.has("faultFieldWavelength") ? var27.get("faultFieldWavelength").getAsDouble() : var10.faultWavelength;
                  var10.faultSharpness = var27.has("faultSharpness") ? var27.get("faultSharpness").getAsDouble() : var10.faultSharpness;
               }

               if (var11.has("ribArches")) {
                  JsonObject var28 = var11.getAsJsonObject("ribArches");
                  var10.ribCell = var28.has("cell") ? var28.get("cell").getAsDouble() : 0.0;
                  var10.ribTube = var28.has("tube") ? var28.get("tube").getAsDouble() : 13.0;
                  var10.ribApex = var28.has("apex") ? var28.get("apex").getAsDouble() : 40.0;
                  var10.ribDensity = var28.has("density") ? var28.get("density").getAsDouble() : 0.0;
               }
            }

            var4.add(var10);
         }
      } catch (Exception var22) {
         System.err.println("[strata] layout JSON failed, using built-in rings: " + var22);
      }

      if (var4.isEmpty()) {
         var4 = defaultStrata();
      }

      var4.sort((var0x, var1) -> Integer.compare(var0x.rInner, var1.rInner));
      StrataLayout var23 = new StrataLayout(var0, var2);
      var23.strata.addAll((Collection<? extends StrataLayout.Stratum>)var4);
      return var23;
   }

   private static List<StrataLayout.Stratum> defaultStrata() {
      ArrayList var0 = new ArrayList();
      double[][] var1 = new double[][]{{1.0, 0.0, 900.0}, {2.0, 900.0, 2100.0}, {3.0, 1200.0, 2600.0}, {4.0, 2100.0, 3200.0}, {5.0, 3200.0, 100000.0}};
      String[] var2 = new String[]{"Overgrown Shelf", "Ashen Foundry Basin", "Abyssal Trench", "Fractured Spire", "Rift Strata"};

      for (double[] var6 : var1) {
         StrataLayout.Stratum var7 = new StrataLayout.Stratum();
         var7.id = (int)var6[0];
         var7.name = var2[var7.id - 1];
         var7.rInner = (int)var6[1];
         var7.rOuter = (int)var6[2];
         if (var7.id == 3) {
            var7.trenchSectorsDeg = new double[][]{{30.0, 90.0}, {210.0, 270.0}};
         }

         var0.add(var7);
      }

      return var0;
   }

   public int size() {
      return this.strata.size();
   }

   public StrataLayout.Stratum stratum(int var1) {
      return this.strata.get(Math.clamp((long)var1, 0, this.strata.size() - 1));
   }

   public List<StrataLayout.Stratum> all() {
      return this.strata;
   }

   public int ringStratum(double var1) {
      for (StrataLayout.Stratum var4 : this.strata) {
         if (!var4.trenchOnly && var1 >= (double)var4.rInner && var1 < (double)var4.rOuter) {
            return var4.id;
         }
      }

      for (int var5 = this.strata.size() - 1; var5 >= 0; var5--) {
         StrataLayout.Stratum var6 = this.strata.get(var5);
         if (!var6.trenchOnly) {
            return var6.id;
         }
      }

      return this.strata.isEmpty() ? 1 : this.strata.get(this.strata.size() - 1).id;
   }

   private int ringIndex(double var1) {
      int var3 = 0;

      for (StrataLayout.Stratum var5 : this.strata) {
         if (!var5.trenchOnly) {
            if (var1 >= (double)var5.rInner && var1 < (double)var5.rOuter) {
               return var3;
            }

            var3++;
         }
      }

      return Math.max(0, var3 - (var3 > 0 ? 1 : 0));
   }

   private StrataLayout.Stratum ringRecord(int var1) {
      int var2 = 0;

      for (StrataLayout.Stratum var4 : this.strata) {
         if (!var4.trenchOnly) {
            if (var2 == var1) {
               return var4;
            }

            var2++;
         }
      }

      return null;
   }

   private StrataLayout.Stratum stratumById(int var1) {
      for (StrataLayout.Stratum var3 : this.strata) {
         if (var3.id == var1) {
            return var3;
         }
      }

      return null;
   }

   public int stratumAt(int var1, int var2) {
      double var3 = Math.hypot((double)var1, (double)var2);
      int var5 = this.ringStratum(var3);
      return this.trenchMask(var1, var2, var3) > 0.5 ? 3 : var5;
   }

   public boolean trenchAt(int var1, int var2) {
      double var3 = Math.hypot((double)var1, (double)var2);
      return this.trenchMask(var1, var2, var3) > 0.5;
   }

   public double ringBlend() {
      return this.ringBlend;
   }

   public long seed() {
      return this.seed;
   }

   public double shape(int var1, int var2, double var3) {
      double var5 = Math.hypot((double)var1, (double)var2);
      int var7 = this.ringIndex(var5);
      StrataLayout.Stratum var8 = this.ringRecord(var7);
      if (var8 == null) {
         return var3;
      } else {
         double var9 = this.shapeFor(var8, var1, var2, var3);
         if (var7 > 0) {
            StrataLayout.Stratum var11 = this.ringRecord(var7 - 1);
            double var12 = (double)var11.rOuter;
            if (var5 < var12 + this.ringBlend) {
               double var14 = ss(var12 - this.ringBlend, var12 + this.ringBlend, var5);
               var9 = lerp(this.shapeFor(var11, var1, var2, var3), var9, var14);
            }
         }

         if (var5 > (double)var8.rOuter - this.ringBlend) {
            StrataLayout.Stratum var16 = this.ringRecord(var7 + 1);
            if (var16 != null) {
               double var18 = ss((double)var8.rOuter - this.ringBlend, (double)var8.rOuter + this.ringBlend, var5);
               var9 = lerp(var9, this.shapeFor(var16, var1, var2, var3), var18);
            }
         }

         double var17 = this.trenchMask(var1, var2, var5);
         if (var17 > 0.0) {
            double var13 = this.trenchFloor(var1, var2);
            var9 = lerp(var9, var13, var17);
         }

         return var9;
      }
   }

   private double shapeFor(StrataLayout.Stratum var1, int var2, int var3, double var4) {
      if (var1 == null) {
         return var4;
      } else {
         switch (var1.id) {
            case 1:
               double var16 = this.nSlab.fbm2((double)var2 / var1.slabWavelength, (double)var3 / var1.slabWavelength, 41, var1.slabOctaves)
                  * var1.slabAmplitude;
               double var18 = var4 + var16;
               double var19 = ss(var1.poolThreshold, var1.poolThreshold * 2.0, var16);
               if (var19 > 0.0) {
                  // v5.8 FLOOD FIX: poolTarget 61 sat BELOW the sector water
                  // plane (62) - every slab low became a sheet of 1-deep water
                  // ("why are the regions underwater"). Pools now target 63:
                  // dry mossy basins in S1; real water stays in rivers/lakes.
                  double var20 = Math.max(63.0, var1.poolTarget + 1.0)
                     + this.nPool.fbm2((double)var2 / 40.0, (double)var3 / 40.0, 42, 2) * 1.5;
                  var18 = lerp(var18, var20, var19 * 0.95);
               }

               // ROUND 10: the hard Math.max(var18, 63.0) clamp erased every
               // shallow slab dip - S1's dry land read as ONE DEAD-FLAT 63
               // plateau with only upward relief ("the land must not be
               // flat"). The dry floor now ROLLS (63.0..~64.8, 29 m nPool
               // wavelength), but ONLY on interior columns (legacy height >
               // 64): at the wet boundary the old hard 63.0 floor is kept
               // EXACTLY, because the ocean/land shelf edge there has a
               // 1-column warp fold whose continuity margin was 7.96/8.00 m
               // before this round - any floor movement at the coast would
               // push shelf cliffs over the guard. Interior-only roll keeps
               // the flood-proof 63 floor and the shelf guard untouched.
               double r10roll = var4 > 64.0 ? (this.nPool.fbm2((double)var2 / 29.0, (double)var3 / 29.0, 45, 2) + 1.0) * 0.9 : 0.0;
               return var4 > 62.0 ? Math.max(var18, 63.0 + r10roll) : var18;
            case 2:
               double var15 = (double)var2 * var1.windX + (double)var3 * var1.windZ;
               double var17 = (double)(-var2) * var1.windZ + (double)var3 * var1.windX;
               double var10 = this.nWarp.fbm2(var15 / 38.0, var17 / (38.0 * var1.stretch), 43, 3) * var1.warpAmplitude;
               double var12 = (var4 + var10 + this.ribLift(var1, var2, var3)) / var1.benchStep;
               double var13b = var1.benchStep * Math.floor(var12 + 0.5);
               // v5.8 FLOOD FIX: with benchStep 6 the quantizer used to land
               // whole benches on 54 / 60 - below the 62 water plane, so the
               // Ashen Foundry read as shallow sea. DRY columns clamp to 66+;
               // river/lake carves (incoming height <= 62) stay wet.
               return var4 > 62.0 ? Math.max(var13b, 66.0) : var13b;
            case 3:
            default:
               return var4;
            case 4:
               double var14 = this.spireLift(var1, var2, var3) + this.ribLift(var1, var2, var3);
               double var8 = var4 + var14;
               // v5.8 FLOOD FIX: quantized spire valleys used to dip to ~54 -
               // flooded. Dry columns clamp above sea; carved water stays.
               double var9q = var1.spireQuantStep * Math.floor(var8 / var1.spireQuantStep + 0.5);
               return var4 > 62.0 ? Math.max(var9q, 64.0) : var9q;
            case 5:
               double var6 = this.nFault.value2((double)var2 / var1.faultWavelength, (double)var3 / var1.faultWavelength, 44);
               // v5.8 FLOOD FIX: the +-30 tanh fault swing used to drop ~half
               // the rift to ~36 (underwater). Rift floor stays above sea on
               // dry columns; designed water (rivers/lakes/sumps) is untouched.
               double var7f = var4 + var1.faultOffset * Math.tanh(var6 * var1.faultSharpness);
               return var4 > 62.0 ? Math.max(var7f, 64.0) : var7f;
         }
      }
   }

   private double spireLift(StrataLayout.Stratum var1, int var2, int var3) {
      double var4 = 1.0 / var1.spireCell;
      double var6 = (double)var2 * var4;
      double var8 = (double)var3 * var4;
      int var10 = (int)Math.floor(var6);
      int var11 = (int)Math.floor(var8);
      double var12 = var6 - (double)var10;
      double var14 = var8 - (double)var11;
      double var16 = this.cellLift(var1, var10, var11);
      double var18 = this.cellLift(var1, var10 + 1, var11);
      double var20 = this.cellLift(var1, var10, var11 + 1);
      double var22 = this.cellLift(var1, var10 + 1, var11 + 1);
      return lerp(lerp(var16, var18, var12), lerp(var20, var22, var12), var14);
   }

   private double cellLift(StrataLayout.Stratum var1, int var2, int var3) {
      Rng var4 = Rng.seed2(this.cellHashSeed, 20849, var2, var3);
      return var4.nextDouble() * var1.spireLiftMax;
   }

   private double ribLift(StrataLayout.Stratum var1, int var2, int var3) {
      if (!(var1.ribCell <= 0.0) && !(var1.ribDensity <= 0.0)) {
         int var4 = (int)Math.floor((double)var2 / var1.ribCell);
         int var5 = (int)Math.floor((double)var3 / var1.ribCell);
         double var6 = 0.0;

         for (int var8 = var4 - 1; var8 <= var4 + 1; var8++) {
            for (int var9 = var5 - 1; var9 <= var5 + 1; var9++) {
               Rng var10 = Rng.seed2(this.cellHashSeed, 20922, var8, var9);
               if (var10.chance(var1.ribDensity)) {
                  double var11 = (var10.nextDouble() - 0.5) * 0.3 * var1.ribCell;
                  double var13 = (var10.nextDouble() - 0.5) * 0.3 * var1.ribCell;
                  double var15 = var1.ribCell * (0.4 + var10.nextDouble() * 0.15);
                  double var17 = (double)var8 * var1.ribCell + var1.ribCell * 0.5 + var11;
                  double var19 = (double)var9 * var1.ribCell + var1.ribCell * 0.5 + var13;
                  double var21 = Math.abs(Math.hypot((double)var2 - var17, (double)var3 - var19) - var15);
                  if (var21 < var1.ribTube) {
                     double var23 = 1.0 - var21 / var1.ribTube;
                     var6 = Math.max(var6, var1.ribApex * var23 * Math.sqrt(var23));
                  }
               }
            }
         }

         return var6;
      } else {
         return 0.0;
      }
   }

   public double ribLiftAt(int var1, int var2) {
      StrataLayout.Stratum var3 = this.stratumById(this.stratumAt(var1, var2));
      return var3 == null ? 0.0 : this.ribLift(var3, var1, var2);
   }

   public double trenchMask(int var1, int var2, double var3) {
      StrataLayout.Stratum var5 = this.stratumById(3);
      if (var5 != null && var5.trenchSectorsDeg.length != 0) {
         if (!(var3 < (double)(var5.rInner - 40)) && !(var3 > (double)(var5.rOuter + 40))) {
            double var6 = ss((double)(var5.rInner - 40), (double)(var5.rInner + 40), var3)
               * (1.0 - ss((double)(var5.rOuter - 40), (double)(var5.rOuter + 40), var3));
            if (var6 <= 0.0) {
               return 0.0;
            } else {
               double var8 = Math.toDegrees(Math.atan2((double)var2, (double)var1));
               double var10 = (var8 % 360.0 + 360.0) % 360.0;
               double var12 = 0.0;

               for (double[] var17 : var5.trenchSectorsDeg) {
                  double var18 = var17[0];
                  double var20 = var17[1];
                  boolean var22 = var18 <= var20 ? var10 >= var18 && var10 < var20 : var10 >= var18 || var10 < var20;
                  if (var22) {
                     double var23 = Math.min(angDist(var10, var18), angDist(var10, var20));
                     var12 = Math.max(var12, ss(0.0, (double)var5.sectorBlendDeg, var23));
                  }
               }

               return var12 * var6;
            }
         } else {
            return 0.0;
         }
      } else {
         return 0.0;
      }
   }

   private static double angDist(double var0, double var2) {
      double var4 = Math.abs(var0 - var2) % 360.0;
      return Math.min(var4, 360.0 - var4);
   }

   private double trenchFloor(int var1, int var2) {
      StrataLayout.Stratum var3 = this.stratumById(3);
      double var4 = this.nTrenchFloor.fbm2((double)(var1 / var3.trenchFloorWavelength), (double)(var2 / var3.trenchFloorWavelength), 45, 2) * 0.5 + 0.5;
      return (double)var3.trenchFloorMin + (double)(var3.trenchFloorMax - var3.trenchFloorMin) * var4;
   }

   private static double ss(double var0, double var2, double var4) {
      double var6 = Math.clamp((var4 - var0) / (var2 - var0), 0.0, 1.0);
      return var6 * var6 * (3.0 - 2.0 * var6);
   }

   private static double lerp(double var0, double var2, double var4) {
      return var0 + (var2 - var0) * var4;
   }

   public static final class Stratum {
      public int id;
      public String name = "";
      public int rInner;
      public int rOuter;
      public int yMin;
      public int yMax;
      public String campaign = "";
      public boolean trenchOnly;
      public double slabWavelength = 190.0;
      public double slabAmplitude = 14.0;
      public double poolThreshold = -6.0;
      public double poolTarget = 61.0;
      public int slabOctaves = 2;
      public double benchStep = 6.0;
      public double windX = 0.83;
      public double windZ = 0.55;
      public double stretch = 6.0;
      public double warpAmplitude = 5.0;
      public int trenchFloorMin = 8;
      public int trenchFloorMax = 38;
      public int trenchFloorWavelength = 260;
      public int sectorBlendDeg = 8;
      public double[][] trenchSectorsDeg = new double[0][];
      public double spireCell = 220.0;
      public double spireLiftMax = 140.0;
      public double spireQuantStep = 7.0;
      public double faultOffset = 30.0;
      public double faultWavelength = 220.0;
      public double faultSharpness = 30.0;
      public double ribCell = 0.0;
      public double ribTube = 13.0;
      public double ribApex = 0.0;
      public double ribDensity = 0.0;
   }
}
