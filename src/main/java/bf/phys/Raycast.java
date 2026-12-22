package bf.phys;

import bf.game.Blocks;
import bf.world.ShapeMesher;
import bf.world.World;
import java.util.List;

public final class Raycast {
   private Raycast() {
   }

   // ------------------------------------------------------------------
   // R2/T1 (G-A3.4): swept-SPHERE collision for the camera boom.
   //
   // cast() is a zero-thickness DDA RAY: the camera boom followed it, so a
   // wall stopped the boom AT THE SURFACE and the near-plane + boom pivot
   // still clipped through corners. sphereSweep marches a radius-r sphere
   // along the segment, honors partial/natural slabs and shape boxes with
   // the SAME solidity grammar as cast() (block>0, non-liquid, fracSteps>=8
   // or non-natural = full cube, else the partial slab; shapes through
   // ShapeMesher.worldBoxes), refines the contact boundary, and reports the
   // distance that keeps the whole sphere out of geometry.
   //
   // LAW 7: ZERO allocation. The result is CALLER-OWNED (float[>=5]); the
   // only scratch is the static voxel latch below (render thread only,
   // same pattern as DesignBridge.SOCKET_POS_SCRATCH).
   // ------------------------------------------------------------------
   public static final int SWEEP_DIST    = 0; // safe travel distance (m, <= maxDist)
   public static final int SWEEP_BLOCKED = 1; // 1.0 if geometry stopped the sweep
   public static final int SWEEP_X       = 2; // blocking voxel x (float)
   public static final int SWEEP_Y       = 3;
   public static final int SWEEP_Z       = 4;
   public static final int SWEEP_LEN     = 5;

   private static final int[] SWEEP_VOX = new int[3];

   /**
    * @param out caller-owned float[>=SWEEP_LEN]; always written (unblocked:
    *            dist=maxDist, blocked=0)
    * @param radius sphere radius in metres (camera contract: 0.28)
    */
   public static void sphereSweep(World var0, double var1, double var3, double var5,
                                  double var7, double var9, double var11, double var13,
                                  double var15, float[] var17) {
      if (var17 == null || var17.length < SWEEP_LEN) {
         return;
      }
      var17[SWEEP_DIST] = (float)var13;
      var17[SWEEP_BLOCKED] = 0.0F;
      var17[SWEEP_X] = 0.0F;
      var17[SWEEP_Y] = 0.0F;
      var17[SWEEP_Z] = 0.0F;
      double var19 = Math.sqrt(var7 * var7 + var9 * var9 + var11 * var11);
      if (var19 < 1.0E-9D || var13 <= 0.0D || var15 <= 0.0D) {
         return;
      }
      double var23 = var7 / var19;
      double var25 = var9 / var19;
      double var27 = var11 / var19;
      double var29 = Math.max(0.02D, var15 * 0.5D);
      double var31 = 0.0D;
      double var33 = var1;
      double var35 = var3;
      double var37 = var5;
      double var39 = var13 + var15;
      while (var31 <= var39) {
         if (sphereBlocked(var0, var33, var35, var37, var15)) {
            // boundary refine: the contact sits between the last clear
            // sample and this one (4 halvings -> <= stride/16 error)
            double var41 = Math.max(0.0D, var31 - var29);
            double var43 = var31;
            for (int var45 = 0; var45 < 4; var45++) {
               double var47 = (var41 + var43) * 0.5D;
               if (sphereBlocked(var0, var1 + var23 * var47, var3 + var25 * var47, var5 + var27 * var47, var15)) {
                  var43 = var47;
               } else {
                  var41 = var47;
               }
            }

            // keep the SPHERE (not its center) clear of the contact
            double var49 = Math.max(0.0D, var43 - var15 * 0.5D);
            var17[SWEEP_DIST] = (float)Math.min(var13, var49);
            var17[SWEEP_BLOCKED] = 1.0F;
            var17[SWEEP_X] = SWEEP_VOX[0];
            var17[SWEEP_Y] = SWEEP_VOX[1];
            var17[SWEEP_Z] = SWEEP_VOX[2];
            return;
         }

         var31 += var29;
         var33 = var1 + var23 * var31;
         var35 = var3 + var25 * var31;
         var37 = var5 + var27 * var31;
         if (var35 < -2.0D || var35 > 258.0D) {
            return;
         }
      }
   }

   /** true when the sphere at (x,y,z) overlaps ANY solid geometry; the
    * blocking voxel lands in the static latch (single render thread). */
   private static boolean sphereBlocked(World var0, double var1, double var3, double var5, double var7) {
      int var9 = (int)Math.floor(var1 - var7);
      int var11 = (int)Math.floor(var1 + var7);
      int var13 = (int)Math.floor(var3 - var7);
      int var15 = (int)Math.floor(var3 + var7);
      int var17 = (int)Math.floor(var5 - var7);
      int var19 = (int)Math.floor(var5 + var7);

      for (int var21 = var9; var21 <= var11; var21++) {
         for (int var23 = var13; var23 <= var15; var23++) {
            for (int var25 = var17; var25 <= var19; var25++) {
               int var27 = var0.getBlock(var21, var23, var25);
               if (var27 <= 0 || Blocks.liquid(var27)) {
                  continue;
               }

               int var29 = var0.shapeAt(var21, var23, var25);
               if (var29 == 0) {
                  int var31 = var0.fracStepsAt(var21, var23, var25);
                  double var33;
                  double var35 = (double)(var23 + 1);
                  if (var31 >= 8 || !Blocks.isNatural(var27)) {
                     var33 = (double)var23;
                  } else {
                     var33 = (double)var23;
                     var35 = (double)var23 + (double)((float)var31 / 8.0F);
                  }

                  if (sphereHitsBox(var1, var3, var5, var7, (double)var21, var33, (double)var25, (double)(var21 + 1), var35, (double)(var25 + 1))) {
                     SWEEP_VOX[0] = var21;
                     SWEEP_VOX[1] = var23;
                     SWEEP_VOX[2] = var25;
                     return true;
                  }
               } else {
                  // cheap gate first: the unit cube, then the shape boxes
                  if (!sphereHitsBox(var1, var3, var5, var7, (double)var21, (double)var23, (double)var25, (double)(var21 + 1), (double)(var23 + 1), (double)(var25 + 1))) {
                     continue;
                  }

                  List<Aabb> var37 = ShapeMesher.worldBoxes(var21, var23, var25, var29);
                  for (int var39 = 0; var39 < var37.size(); var39++) {
                     Aabb var41 = var37.get(var39);
                     if (sphereHitsBox(var1, var3, var5, var7, var41.x1, var41.y1, var41.z1, var41.x2, var41.y2, var41.z2)) {
                        SWEEP_VOX[0] = var21;
                        SWEEP_VOX[1] = var23;
                        SWEEP_VOX[2] = var25;
                        return true;
                     }
                  }
               }
            }
         }
      }

      return false;
   }

   /** sphere-vs-AABB overlap: closest point on the box to the center. */
   private static boolean sphereHitsBox(double var0, double var2, double var4, double var6,
                                        double var8, double var10, double var12,
                                        double var14, double var16, double var18) {
      double var20 = var0 < var8 ? var8 : (var0 > var14 ? var14 : var0);
      double var22 = var2 < var10 ? var10 : (var2 > var16 ? var16 : var2);
      double var24 = var4 < var12 ? var12 : (var4 > var18 ? var18 : var4);
      double var26 = var20 - var0;
      double var28 = var22 - var2;
      double var30 = var24 - var4;
      return var26 * var26 + var28 * var28 + var30 * var30 < var6 * var6;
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
