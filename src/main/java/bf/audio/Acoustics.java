package bf.audio;

import bf.game.Blocks;
import bf.world.World;
import java.util.ArrayList;
import java.util.List;

public final class Acoustics {
   private static final Acoustics.Mat STONE = new Acoustics.Mat(0.85F, 1.0F);
   private static final Acoustics.Mat METAL = new Acoustics.Mat(0.9F, 0.95F);
   private static final Acoustics.Mat GLASS = new Acoustics.Mat(0.8F, 0.65F);
   private static final Acoustics.Mat WOOD = new Acoustics.Mat(0.45F, 0.55F);
   private static final Acoustics.Mat DIRT = new Acoustics.Mat(0.25F, 0.75F);
   private static final Acoustics.Mat FOLIAGE = new Acoustics.Mat(0.1F, 0.35F);
   private static final Acoustics.Mat OPEN = new Acoustics.Mat(0.0F, 0.05F);

   public static Acoustics.Mat acousticAt(int var0) {
      if (var0 <= 0) {
         return OPEN;
      } else {
         String var1 = Blocks.category(var0);

         return switch (var1) {
            case "metal", "machine" -> METAL;
            case "decor" -> GLASS;
            case "natural" -> DIRT;
            case "flora" -> FOLIAGE;
            default -> STONE;
         };
      }
   }

   public static float directOcclusion(World var0, double var1, double var3, double var5, double var7, double var9, double var11) {
      double var13 = var7 - var1;
      double var15 = var9 - var3;
      double var17 = var11 - var5;
      double var19 = Math.sqrt(var13 * var13 + var15 * var15 + var17 * var17);
      if (var19 < 1.0E-4) {
         return 0.0F;
      } else {
         double var21 = var13 / var19;
         double var23 = var15 / var19;
         double var25 = var17 / var19;
         double var27 = intbound(var1, var21);
         double var29 = intbound(var3, var23);
         double var31 = intbound(var5, var25);
         double var33 = Math.abs(1.0 / var21);
         double var35 = Math.abs(1.0 / var23);
         double var37 = Math.abs(1.0 / var25);
         int var39 = var21 > 0.0 ? 1 : -1;
         int var40 = var23 > 0.0 ? 1 : -1;
         int var41 = var25 > 0.0 ? 1 : -1;
         int var42 = (int)Math.floor(var1);
         int var43 = (int)Math.floor(var3);
         int var44 = (int)Math.floor(var5);
         double var45 = 0.0;
         float var47 = 0.0F;
         int var48 = 0;

         while (var45 <= var19 && var48++ < 128) {
            int var49 = var0.getBlock(var42, var43, var44);
            if (var49 > 0 && Blocks.solid(var49) && !Blocks.liquid(var49)) {
               var47 += acousticAt(var49).occlusion;
            }

            if (var27 < var29 && var27 < var31) {
               var45 = var27;
               var27 += var33;
               var42 += var39;
            } else if (var29 < var31) {
               var45 = var29;
               var29 += var35;
               var43 += var40;
            } else {
               var45 = var31;
               var31 += var37;
               var44 += var41;
            }
         }

         return var47;
      }
   }

   private static double intbound(double var0, double var2) {
      if (var2 == 0.0) {
         return Double.MAX_VALUE;
      } else {
         return var2 > 0.0 ? (Math.floor(var0) + 1.0 - var0) / var2 : (var0 - Math.floor(var0)) / -var2;
      }
   }

   public static Acoustics.ReverbProbe probe(World var0, double var1, double var3, double var5, double var7, double var9, double var11) {
      Acoustics.ReverbProbe var13 = new Acoustics.ReverbProbe();
      var13.directOcclusion = directOcclusion(var0, var1, var3, var5, var7, var9, var11);
      var13.directBlocked = var13.directOcclusion > 1.8F;
      double var14 = 0.0;
      double var16 = 0.0;
      double var18 = 0.0;
      double var20 = 0.0;

      for (int var22 = 0; var22 < 16; var22++) {
         double var23 = 1.0 - 2.0 * ((double)var22 + 0.5) / 16.0;
         double var25 = Math.sqrt(Math.max(0.0, 1.0 - var23 * var23));
         double var27 = (double)var22 * 2.39996323;
         double var29 = Math.cos(var27) * var25;
         double var31 = var23;
         double var33 = Math.sin(var27) * var25;
         double var35 = 1.0;
         double var37 = var1;
         double var39 = var3;
         double var41 = var5;

         for (int var43 = 0; var43 < 2; var43++) {
            double[] var44 = marchToSolid(var0, var37, var39, var41, var29, var31, var33, 40.0);
            if (var44 == null) {
               break;
            }

            var37 = var44[0];
            var39 = var44[1];
            var41 = var44[2];
            int var45 = var0.getBlock((int)Math.floor(var37), (int)Math.floor(var39), (int)Math.floor(var41));
            var35 *= (double)acousticAt(var45).reflectivity;
            if (var35 < 0.02) {
               break;
            }

            if ((double)directOcclusion(var0, var37, var39, var41, var7, var9, var11) < 0.8) {
               double var46 = Math.sqrt((var7 - var37) * (var7 - var37) + (var9 - var39) * (var9 - var39) + (var11 - var41) * (var11 - var41));
               double var48 = var35 / (1.0 + var46 * 0.06);
               var14 += var37 * var48;
               var16 += var39 * var48;
               var18 += var41 * var48;
               var20 += var48;
            }

            if (var44[3] == 0.0) {
               var29 = -var29;
            } else if (var44[3] == 1.0) {
               var31 = -var31;
            } else {
               var33 = -var33;
            }
         }

         var13.energy = (float)((double)var13.energy + var35 * 0.5);
      }

      var13.energy = Math.min(1.0F, var13.energy);
      var13.slot = (double)var13.energy < 0.12 ? 0 : ((double)var13.energy < 0.35 ? 1 : ((double)var13.energy < 0.65 ? 2 : 3));
      if (var20 > 1.0E-6) {
         var13.centroidX = var14 / var20;
         var13.centroidY = var16 / var20;
         var13.centroidZ = var18 / var20;
      } else {
         var13.centroidX = var1;
         var13.centroidY = var3;
         var13.centroidZ = var5;
      }

      return var13;
   }

   private static double[] marchToSolid(World var0, double var1, double var3, double var5, double var7, double var9, double var11, double var13) {
      for (double var15 = 0.0; var15 < var13; var15++) {
         double var17 = var1 + var7 * var15;
         double var19 = var3 + var9 * var15;
         double var21 = var5 + var11 * var15;
         int var23 = var0.getBlock((int)Math.floor(var17), (int)Math.floor(var19), (int)Math.floor(var21));
         if (var23 > 0 && Blocks.solid(var23) && !Blocks.liquid(var23)) {
            byte var24 = 0;
            if (Math.abs(var9) > Math.abs(var7) && Math.abs(var9) > Math.abs(var11)) {
               var24 = 1;
            } else if (Math.abs(var11) > Math.abs(var7)) {
               var24 = 2;
            }

            return new double[]{var17, var19, var21, (double)var24};
         }
      }

      return null;
   }

   public static List<String> debugReport(World var0, double var1, double var3, double var5) {
      ArrayList var7 = new ArrayList();
      int var8 = (int)Math.floor(var1);
      int var9 = (int)Math.floor(var3);
      int var10 = (int)Math.floor(var5);
      int var11 = var0.getBlock(var8, var9, var10);
      Acoustics.Mat var12 = acousticAt(var11 <= 0 ? -1 : var11);
      var7.add("acoustics @ " + var8 + "," + var9 + "," + var10);
      var7.add("  listener cell occl=" + String.format("%.2f", var12.occlusion) + " reflect=" + String.format("%.2f", var12.reflectivity));
      Acoustics.ReverbProbe var13 = probe(var0, var1, var3 + 0.2, var5, var1, var3, var5);
      var7.add("  room slot=" + var13.slot + " energy=" + String.format("%.2f", var13.energy) + " directOccl=" + String.format("%.2f", var13.directOcclusion));
      var7.add("  reverb slots: 0=tight 1=hall 2=cavern 3=chasm");
      return var7;
   }

   public static final class Mat {
      public final float reflectivity;
      public final float occlusion;

      Mat(float var1, float var2) {
         this.reflectivity = var1;
         this.occlusion = var2;
      }
   }

   public static final class ReverbProbe {
      public float energy;
      public int slot;
      public double centroidX;
      public double centroidY;
      public double centroidZ;
      public boolean directBlocked;
      public float directOcclusion;
   }
}
