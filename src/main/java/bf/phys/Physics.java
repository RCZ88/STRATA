package bf.phys;

import bf.game.Blocks;
import bf.world.ShapeMesher;
import bf.world.World;

public final class Physics {
   public static final double GRAVITY = 0.08;
   public static final double JUMP_V = 0.42;
   public static final double TERMINAL = 3.6;
   public static final double STEP_HEIGHT = 1.05;
   // v6 GC pass: move() runs ~10-40 Aabb offsets + a MoveResult + an int[1] per
   // entity per tick. All of it now comes from a per-thread scratch context
   // (entities tick on the main thread; ThreadLocal keeps it safe even if a
   // probe thread ever calls move). Boxes are never reused WITHIN one move()
   // call, so aliasing semantics are identical to the old fresh allocations.
   // The returned MoveResult is the same instance every call: every caller
   // (audited: all entity tick paths + Player) consumes its fields immediately,
   // except Player.tick which hoists its late reads before its second move().
   private static final ThreadLocal<Physics.Scratch> SCRATCH = ThreadLocal.withInitial(Physics.Scratch::new);

   static final class Scratch {
      final Physics.MoveResult result = new Physics.MoveResult();
      final int[] boxes = new int[1];
      Aabb[] pool = new Aabb[16];
      int used;
      Aabb stepped;

      void reset() {
         this.used = 0;
         this.boxes[0] = 0;
         this.stepped = null;
         Physics.MoveResult var1 = this.result;
         var1.x = 0.0;
         var1.y = 0.0;
         var1.z = 0.0;
         var1.hitX = false;
         var1.hitY = false;
         var1.hitZ = false;
         var1.onGround = false;
         var1.boxesChecked = 0;
         var1.stepped = false;
      }

      Aabb next() {
         if (this.used == this.pool.length) {
            Aabb[] var1 = new Aabb[this.pool.length * 2];
            System.arraycopy(this.pool, 0, var1, 0, this.pool.length);
            this.pool = var1;
         }

         Aabb var1x = this.pool[this.used];
         if (var1x == null) {
            var1x = new Aabb(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
            this.pool[this.used] = var1x;
         }

         this.used++;
         return var1x;
      }
   }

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

   public static Physics.MoveResult move(World var0, Aabb var1, double var2, double var4, double var6, boolean var8, boolean var9) {
      Physics.Scratch sc = SCRATCH.get();
      sc.reset();
      Physics.MoveResult var10 = sc.result;
      int[] var11 = sc.boxes;
      int var12 = Math.max(1, (int)Math.ceil(Math.max(Math.abs(var2), Math.max(Math.abs(var4), Math.abs(var6))) / 0.25));
      double var13 = var2 / (double)var12;
      double var15 = var4 / (double)var12;
      double var17 = var6 / (double)var12;
      Aabb var19 = var1;
      Aabb var20 = null;

      for (int var21 = 0; var21 < var12; var21++) {
         if (var13 != 0.0) {
            Aabb var22 = var19.offsetInto(var13, 0.0, 0.0, sc.next());
            if (!collides(var0, var22, var8, var11)) {
               var19 = var22;
            } else if (var9 && tryStep(var0, var19, var22, sc)) {
               var19 = sc.stepped;
               var20 = sc.stepped;
            } else {
               var10.hitX = true;
               var19 = refine(var0, var19, var13, 0.0, 0.0, var8, var11, sc);
            }
         }

         if (var17 != 0.0) {
            Aabb var24 = var19.offsetInto(0.0, 0.0, var17, sc.next());
            if (!collides(var0, var24, var8, var11)) {
               var19 = var24;
            } else if (var9 && tryStep(var0, var19, var24, sc)) {
               var19 = sc.stepped;
               var20 = sc.stepped;
            } else {
               var10.hitZ = true;
               var19 = refine(var0, var19, 0.0, 0.0, var17, var8, var11, sc);
            }
         }

         if (var15 != 0.0) {
            Aabb var25 = var19.offsetInto(0.0, var15, 0.0, sc.next());
            if (!collides(var0, var25, var8, var11)) {
               var19 = var25;
            } else {
               var10.hitY = true;
               var19 = refine(var0, var19, 0.0, var15, 0.0, var8, var11, sc);
            }
         }
      }

      var10.x = var19.centerX();
      var10.y = var19.y1;
      var10.z = var19.centerZ();
      var10.boxesChecked = var11[0];
      var10.stepped = var20 != null;
      Aabb var23 = var19.offsetInto(0.0, -0.02, 0.0, sc.next());
      var10.onGround = collides(var0, var23, var8, var11);
      // Grounding used to be a binary 0.02 m overlap test. At seams between
      // slabs, plates and rotated kit shapes, floating-point placement could
      // leave the feet a few centimetres above the next valid top for one
      // tick, then touching it on the next tick. Player.onGround toggled and
      // Main treated every toggle as a landing, repeatedly feeding the camera
      // landing spring (the reported permanent shake).
      //
      // Snap only while moving down/stationary and only when a nearby surface
      // is actually within 0.08 m. This is a grounding tolerance, not a
      // teleport or a step: the same collision refinement places the AABB at
      // the exact non-penetrating contact point.
      if (!var10.onGround && var15 <= 0.0) {
         Aabb var24 = var19.offsetInto(0.0, -0.08, 0.0, sc.next());
         if (collides(var0, var24, var8, var11)) {
            var19 = refine(var0, var19, 0.0, -0.08, 0.0, var8, var11, sc);
            var10.y = var19.y1;
            var10.onGround = true;
         }
      }
      return var10;
   }

   private static Aabb refine(World var0, Aabb var1, double var2, double var4, double var6, boolean var8, int[] var9, Physics.Scratch sc) {
      double var10 = 0.0;
      double var12 = 1.0;

      for (int var14 = 0; var14 < 6; var14++) {
         double var15 = (var10 + var12) * 0.5;
         if (!collides(var0, var1.offsetInto(var2 * var15, var4 * var15, var6 * var15, sc.next()), var8, var9)) {
            var10 = var15;
         } else {
            var12 = var15;
         }
      }

      return var10 < 1.0E-5 ? var1 : var1.offsetInto(var2 * var10, var4 * var10, var6 * var10, sc.next());
   }

   private static boolean tryStep(World var0, Aabb var1, Aabb var2, Physics.Scratch sc) {
      double var4 = var1.y1;
      double var6 = obstacleTop(var0, var2.growInto(0.002, 0.0, 0.002, sc.next()), var4 + 1.05 + 0.6);
      if (var6 < 0.0) {
         return false;
      } else {
         double var8 = var6 - var4;
         if (!(var8 <= 0.01) && !(var8 > 1.05)) {
            Aabb var10 = var2.offsetInto(0.0, var8 + 0.002, 0.0, sc.next());
            if (collides(var0, var10, false, null)) {
               return false;
            } else if (collides(var0, var1.offsetInto(0.0, var8 + 0.002, 0.0, sc.next()), false, null)) {
               return false;
            } else {
               sc.stepped = var10;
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
