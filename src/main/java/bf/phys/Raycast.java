package bf.phys;

import bf.game.Blocks;
import bf.world.ShapeMesher;
import bf.world.World;
import java.util.List;

public final class Raycast {
   private Raycast() {
   }

   public static Raycast.Hit cast(World var0, double var1, double var3, double var5, double var7, double var9, double var11, double var13) {
      double var15 = Math.sqrt(var7 * var7 + var9 * var9 + var11 * var11);
      if (var15 < 1.0E-9) {
         return null;
      } else {
         var7 /= var15;
         var9 /= var15;
         var11 /= var15;
         int var17 = (int)Math.floor(var1);
         int var18 = (int)Math.floor(var3);
         int var19 = (int)Math.floor(var5);
         double var20 = var7 > 0.0 ? 1.0 : -1.0;
         double var22 = var9 > 0.0 ? 1.0 : -1.0;
         double var24 = var11 > 0.0 ? 1.0 : -1.0;
         double var26 = Math.abs(var7) < 1.0E-9 ? Double.MAX_VALUE : Math.abs(1.0 / var7);
         double var28 = Math.abs(var9) < 1.0E-9 ? Double.MAX_VALUE : Math.abs(1.0 / var9);
         double var30 = Math.abs(var11) < 1.0E-9 ? Double.MAX_VALUE : Math.abs(1.0 / var11);
         double var32 = var26 * (var7 > 0.0 ? (double)(var17 + 1) - var1 : var1 - (double)var17);
         double var34 = var28 * (var9 > 0.0 ? (double)(var18 + 1) - var3 : var3 - (double)var18);
         double var36 = var30 * (var11 > 0.0 ? (double)(var19 + 1) - var5 : var5 - (double)var19);
         if (Double.isNaN(var32)) {
            var32 = Double.MAX_VALUE;
         }

         if (Double.isNaN(var34)) {
            var34 = Double.MAX_VALUE;
         }

         if (Double.isNaN(var36)) {
            var36 = Double.MAX_VALUE;
         }

         double var38 = 0.0;
         double var40 = 0.0;
         double var42 = 0.0;
         double var44 = 0.0;

         while (var38 <= var13) {
            int var46 = var0.getBlock(var17, var18, var19);
            if (var46 > 0 && !Blocks.liquid(var46)) {
               int var47 = var0.shapeAt(var17, var18, var19);
               if (var47 == 0) {
                  int var48 = var0.fracStepsAt(var17, var18, var19);
                  if (var48 >= 8 || !Blocks.isNatural(var46)) {
                     return new Raycast.Hit(var17, var18, var19, var40, var42, var44, var46);
                  }

                  float var49 = (float)var48 / 8.0F;
                  double var50 = slabHit(
                     new Aabb((double)var17, (double)var18, (double)var19, (double)(var17 + 1), (double)((float)var18 + var49), (double)(var19 + 1)),
                     var1,
                     var3,
                     var5,
                     var7,
                     var9,
                     var11,
                     var13
                  );
                  if (var50 >= 0.0) {
                     return new Raycast.Hit(var17, var18, var19, var40, var42, var44, var46);
                  }
               } else {
                  double var55 = shapeHit(var0, var17, var18, var19, var47, var1, var3, var5, var7, var9, var11, var13);
                  if (var55 >= 0.0) {
                     return new Raycast.Hit(var17, var18, var19, var40, var42, var44, var46);
                  }
               }
            }

            if (var32 < var34 && var32 < var36) {
               var17 += (int)var20;
               var38 = var32;
               var32 += var26;
               var40 = -var20;
               var42 = 0.0;
               var44 = 0.0;
            } else if (var34 < var36) {
               var18 += (int)var22;
               var38 = var34;
               var34 += var28;
               var40 = 0.0;
               var42 = -var22;
               var44 = 0.0;
            } else {
               var19 += (int)var24;
               var38 = var36;
               var36 += var30;
               var40 = 0.0;
               var42 = 0.0;
               var44 = -var24;
            }

            if (var18 < -2 || var18 > 258) {
               break;
            }
         }

         return null;
      }
   }

   private static double shapeHit(
      World var0, int var1, int var2, int var3, int var4, double var5, double var7, double var9, double var11, double var13, double var15, double var17
   ) {
      List<Aabb> var19 = ShapeMesher.worldBoxes(var1, var2, var3, var4);
      double var20 = Double.MAX_VALUE;

      for (Aabb var23 : var19) {
         double var24 = slabHit(var23, var5, var7, var9, var11, var13, var15, var17);
         if (var24 >= 0.0 && var24 < var20) {
            var20 = var24;
         }
      }

      return var20 == Double.MAX_VALUE ? -1.0 : var20;
   }

   private static double slabHit(Aabb var0, double var1, double var3, double var5, double var7, double var9, double var11, double var13) {
      double var15 = 0.0;
      double var17 = var13;
      if (Math.abs(var7) < 1.0E-9) {
         if (var1 < var0.x1 || var1 > var0.x2) {
            return -1.0;
         }
      } else {
         double var19 = (var0.x1 - var1) / var7;
         double var21 = (var0.x2 - var1) / var7;
         if (var19 > var21) {
            double var23 = var19;
            var19 = var21;
            var21 = var23;
         }

         var15 = Math.max(var15, var19);
         var17 = Math.min(var13, var21);
         if (var15 > var17) {
            return -1.0;
         }
      }

      if (Math.abs(var9) < 1.0E-9) {
         if (var3 < var0.y1 || var3 > var0.y2) {
            return -1.0;
         }
      } else {
         double var26 = (var0.y1 - var3) / var9;
         double var28 = (var0.y2 - var3) / var9;
         if (var26 > var28) {
            double var30 = var26;
            var26 = var28;
            var28 = var30;
         }

         var15 = Math.max(var15, var26);
         var17 = Math.min(var17, var28);
         if (var15 > var17) {
            return -1.0;
         }
      }

      if (Math.abs(var11) < 1.0E-9) {
         if (var5 < var0.z1 || var5 > var0.z2) {
            return -1.0;
         }
      } else {
         double var27 = (var0.z1 - var5) / var11;
         double var29 = (var0.z2 - var5) / var11;
         if (var27 > var29) {
            double var31 = var27;
            var27 = var29;
            var29 = var31;
         }

         var15 = Math.max(var15, var27);
         var17 = Math.min(var17, var29);
         if (var15 > var17) {
            return -1.0;
         }
      }

      return var15;
   }

   public static final class Hit {
      private final int x;
      private final int y;
      private final int z;
      private final double nx;
      private final double ny;
      private final double nz;
      private final int bid;

      public Hit(int var1, int var2, int var3, double var4, double var6, double var8, int var10) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.nx = var4;
         this.ny = var6;
         this.nz = var8;
         this.bid = var10;
      }

      public int x() {
         return this.x;
      }

      public int y() {
         return this.y;
      }

      public int z() {
         return this.z;
      }

      public int nx() {
         return (int)this.nx;
      }

      public int ny() {
         return (int)this.ny;
      }

      public int nz() {
         return (int)this.nz;
      }

      public double ndx() {
         return this.nx;
      }

      public double ndy() {
         return this.ny;
      }

      public double ndz() {
         return this.nz;
      }

      public int id() {
         return this.bid;
      }
   }
}
