package bf.world;

import bf.game.BlockRegistry;

public final class DensityField {
   private final WorldGen gen;

   public DensityField(WorldGen var1) {
      this.gen = var1;
   }

   public DensityField() {
      this.gen = null;
   }

   public float cornerDensity(int var1, int var2, int var3) {
      if (this.gen == null) {
         return var2 <= 62 ? 1.0F : 0.0F;
      } else {
         return this.gen.cornerDensity(var1, var2, var3);
      }
   }

   public float cornerDensity(int var1, int var2, int var3, int var4) {
      if (this.gen == null) {
         return var2 <= var4 ? 1.0F : 0.0F;
      } else {
         return this.gen.cornerDensity(var1, var2, var3, var4);
      }
   }

   public static float cornerDensity(WorldGen var0, int var1, int var2, int var3) {
      return var0 == null ? (var2 <= 62 ? 1.0F : 0.0F) : var0.cornerDensity(var1, var2, var3);
   }

   public static float cornerDensity(WorldGen var0, int var1, int var2, int var3, int var4) {
      return var0 == null ? (var2 <= var4 ? 1.0F : 0.0F) : var0.cornerDensity(var1, var2, var3, var4);
   }

   private static double cornerSolidity(BlockView var0, int var1, int var2, int var3) {
      if (var2 < 0) {
         return 1.0;
      } else if (var2 >= 256) {
         return -1.0;
      } else {
         int var4 = var0.getBlock(var1, var2, var3);
         if (var4 <= 0) {
            return -1.0;
         } else {
            BlockRegistry.Def var5 = BlockRegistry.get().def(var4);
            if (!var5.solid || var5.cutout || var5.translucent) {
               return -1.0;
            } else if (var5.renderType == 3) {
               return -1.0;
            } else if (var0.shapeAt(var1, var2, var3) != 0) {
               return -1.0;
            } else {
               int var6 = var0.fracStepsAt(var1, var2, var3);
               return var6 >= 8 ? 1.0 : Math.clamp(2.0 * ((double)var6 / 8.0) - 1.0, -1.0, 1.0);
            }
         }
      }
   }

   public static double density(BlockView var0, double var1, double var3, double var5) {
      int var7 = (int)Math.floor(var1);
      int var8 = (int)Math.floor(var3);
      int var9 = (int)Math.floor(var5);
      double var10 = var1 - (double)var7;
      double var12 = var3 - (double)var8;
      double var14 = var5 - (double)var9;
      double var16 = 0.0;

      for (int var18 = 0; var18 <= 1; var18++) {
         for (int var19 = 0; var19 <= 1; var19++) {
            for (int var20 = 0; var20 <= 1; var20++) {
               double var21 = (var18 == 0 ? 1.0 - var10 : var10) * (var19 == 0 ? 1.0 - var12 : var12) * (var20 == 0 ? 1.0 - var14 : var14);
               if (var21 != 0.0) {
                  var16 += cornerSolidity(var0, var7 + var18, var8 + var19, var9 + var20) * var21;
               }
            }
         }
      }

      return var16;
   }

   public static double[] grad(BlockView var0, double var1, double var3, double var5) {
      double var7 = 0.45;
      double var9 = density(var0, var1 + var7, var3, var5) - density(var0, var1 - var7, var3, var5);
      double var11 = density(var0, var1, var3 + var7, var5) - density(var0, var1, var3 - var7, var5);
      double var13 = density(var0, var1, var3, var5 + var7) - density(var0, var1, var3, var5 - var7);
      double var15 = Math.sqrt(var9 * var9 + var11 * var11 + var13 * var13);
      return var15 < 1.0E-6 ? new double[]{0.0, 1.0, 0.0} : new double[]{-var9 / var15, -var11 / var15, -var13 / var15};
   }

   public static boolean densitySolid(BlockView var0, int var1, int var2, int var3) {
      if (var2 < 0) {
         return true;
      } else if (var2 >= 256) {
         return false;
      } else {
         int var4 = var0.getBlock(var1, var2, var3);
         if (var4 <= 0) {
            return false;
         } else {
            BlockRegistry.Def var5 = BlockRegistry.get().def(var4);
            return var5.solid && !var5.cutout && !var5.translucent;
         }
      }
   }
}
