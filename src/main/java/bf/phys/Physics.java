package bf.phys;

import bf.game.Blocks;
import bf.world.ShapeMesher;
import bf.world.World;

public final class Physics {
   public static final double GRAVITY = 0.08;
   public static final double JUMP_V = 0.42;
   public static final double TERMINAL = 3.6;
   public static final double STEP_HEIGHT = 1.05;
   private static Aabb steppedBox;

   private Physics() {
   }

   public static boolean collidesBlocks(World var0, Aabb var1, int[] var2) {
      int var3 = (int)Math.floor(var1.x1);
      int var4 = (int)Math.floor(var1.x2);
      int var5 = (int)Math.floor(var1.y1);
      int var6 = (int)Math.floor(var1.y2);
      int var7 = (int)Math.floor(var1.z1);
      int var8 = (int)Math.floor(var1.z2);

      for (int var9 = var3; var9 <= var4; var9++) {
         for (int var10 = var5; var10 <= var6; var10++) {
            for (int var11 = var7; var11 <= var8; var11++) {
               if (var2 != null) {
                  var2[0]++;
               }

               if (var10 < 0) {
                  return true;
               }

               if (cellSolid(var0, var9, var10, var11, var1)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public static boolean collides(World var0, Aabb var1, boolean var2, int[] var3) {
      return collidesBlocks(var0, var1, var3);
   }

   private static boolean cellSolid(World var0, int var1, int var2, int var3, Aabb var4) {
      int var5 = var0.getBlock(var1, var2, var3);
      if (var5 > 0 && Blocks.solid(var5)) {
         int var6 = var0.shapeAt(var1, var2, var3);
         if (var6 != 0) {
            for (Aabb var10 : ShapeMesher.worldBoxes(var1, var2, var3, var6)) {
               if (var10.intersects(var4)) {
                  return true;
               }
            }

            return false;
         } else {
            int var7 = var0.fracStepsAt(var1, var2, var3);
            if (var7 < 8 && Blocks.isNatural(var5)) {
               float var8 = (float)var7 / 8.0F;
               return var4.y1 < (double)((float)var2 + var8) && var4.y2 > (double)var2;
            } else {
               return true;
            }
         }
      } else {
         return false;
      }
   }

   public static double topAt(World var0, int var1, int var2, int var3) {
      int var4 = var0.getBlock(var1, var2, var3);
      if (var4 > 0 && Blocks.solid(var4)) {
         int var5 = var0.shapeAt(var1, var2, var3);
         if (var5 == 0) {
            int var10 = var0.fracStepsAt(var1, var2, var3);
            return var10 < 8 && Blocks.isNatural(var4) ? (double)var2 + (double)var10 / 8.0 : (double)(var2 + 1);
         } else {
            double var6 = -1.0;

            for (Aabb var9 : ShapeMesher.worldBoxes(var1, var2, var3, var5)) {
               var6 = Math.max(var6, var9.y2);
            }

            return var6;
         }
      } else {
         return -1.0;
      }
   }

   private static double obstacleTop(World var0, Aabb var1, double var2) {
      int var4 = (int)Math.floor(var1.x1);
      int var5 = (int)Math.floor(var1.x2);
      int var6 = Math.max(0, (int)Math.floor(var1.y1));
      int var7 = Math.min(255, (int)Math.floor(var2));
      int var8 = (int)Math.floor(var1.z1);
      int var9 = (int)Math.floor(var1.z2);
      double var10 = -1.0;

      for (int var12 = var4; var12 <= var5; var12++) {
         for (int var13 = var8; var13 <= var9; var13++) {
            for (int var14 = var6; var14 <= var7; var14++) {
               int var15 = var0.getBlock(var12, var14, var13);
               if (var15 > 0 && Blocks.solid(var15)) {
                  int var16 = var0.shapeAt(var12, var14, var13);
                  if (var16 == 0) {
                     int var19 = var0.fracStepsAt(var12, var14, var13);
                     if (var19 < 8 && Blocks.isNatural(var15)) {
                        var10 = Math.max(var10, (double)var14 + (double)var19 / 8.0);
                     } else {
                        var10 = Math.max(var10, (double)(var14 + 1));
                     }
                  } else {
                     for (Aabb var18 : ShapeMesher.worldBoxes(var12, var14, var13, var16)) {
                        var10 = Math.max(var10, var18.y2);
                     }
                  }
               }
            }
         }
      }

      return var10;
   }

   public static MoveResult move(World var0, Aabb var1, double var2, double var4, double var6, boolean var8, boolean var9) {
      MoveResult var10 = new MoveResult();
      int[] var11 = new int[1];
      int var12 = Math.max(1, (int)Math.ceil(Math.max(Math.abs(var2), Math.max(Math.abs(var4), Math.abs(var6))) / 0.25));
      double var13 = var2 / (double)var12;
      double var15 = var4 / (double)var12;
      double var17 = var6 / (double)var12;
      Aabb var19 = var1;
      Aabb var20 = null;

      for (int var21 = 0; var21 < var12; var21++) {
         if (var13 != 0.0) {
            Aabb var22 = var19.offset(var13, 0.0, 0.0);
            if (!collides(var0, var22, var8, var11)) {
               var19 = var22;
            } else if (var9 && tryStep(var0, var19, var22, var10)) {
               var19 = steppedBox;
               var20 = steppedBox;
            } else {
               var10.hitX = true;
               var19 = refine(var0, var19, var13, 0.0, 0.0, var8, var11);
            }
         }

         if (var17 != 0.0) {
            Aabb var24 = var19.offset(0.0, 0.0, var17);
            if (!collides(var0, var24, var8, var11)) {
               var19 = var24;
            } else if (var9 && tryStep(var0, var19, var24, var10)) {
               var19 = steppedBox;
               var20 = steppedBox;
            } else {
               var10.hitZ = true;
               var19 = refine(var0, var19, 0.0, 0.0, var17, var8, var11);
            }
         }

         if (var15 != 0.0) {
            Aabb var25 = var19.offset(0.0, var15, 0.0);
            if (!collides(var0, var25, var8, var11)) {
               var19 = var25;
            } else {
               var10.hitY = true;
               var19 = refine(var0, var19, 0.0, var15, 0.0, var8, var11);
            }
         }
      }

      var10.x = var19.centerX();
      var10.y = var19.y1;
      var10.z = var19.centerZ();
      var10.boxesChecked = var11[0];
      var10.stepped = var20 != null;
      Aabb var23 = var19.offset(0.0, -0.02, 0.0);
      var10.onGround = collides(var0, var23, var8, var11);
      return var10;
   }

   private static Aabb refine(World var0, Aabb var1, double var2, double var4, double var6, boolean var8, int[] var9) {
      double var10 = 0.0;
      double var12 = 1.0;

      for (int var14 = 0; var14 < 6; var14++) {
         double var15 = (var10 + var12) * 0.5;
         if (!collides(var0, var1.offset(var2 * var15, var4 * var15, var6 * var15), var8, var9)) {
            var10 = var15;
         } else {
            var12 = var15;
         }
      }

      return var10 < 1.0E-5 ? var1 : var1.offset(var2 * var10, var4 * var10, var6 * var10);
   }

   private static boolean tryStep(World var0, Aabb var1, Aabb var2, MoveResult var3) {
      double var4 = var1.y1;
      double var6 = obstacleTop(var0, var2.grow(0.002, 0.0, 0.002), var4 + 1.05 + 0.6);
      if (var6 < 0.0) {
         return false;
      } else {
         double var8 = var6 - var4;
         if (!(var8 <= 0.01) && !(var8 > 1.05)) {
            Aabb var10 = var2.offset(0.0, var8 + 0.002, 0.0);
            if (collides(var0, var10, false, null)) {
               return false;
            } else if (collides(var0, var1.offset(0.0, var8 + 0.002, 0.0), false, null)) {
               return false;
            } else {
               steppedBox = var10;
               return true;
            }
         } else {
            return false;
         }
      }
   }

   public static final class MoveResult {
      public double x;
      public double y;
      public double z;
      public boolean hitX;
      public boolean hitY;
      public boolean hitZ;
      public boolean onGround;
      public int boxesChecked;
      public boolean stepped;
   }
}
