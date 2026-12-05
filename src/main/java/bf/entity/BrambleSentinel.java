package bf.entity;

import bf.util.Rng;
import bf.world.World;

public final class BrambleSentinel extends BoxmodelMob {
   public static final float RENDER_SCALE = 1.0F;
   public static final float WORLD_SCALE = 9.473684F;
   private static final int[][] TETHER_OFFSETS = new int[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}};
   public boolean shielded;
   public int liveTethers;
   private int tetherScanCd;

   public BrambleSentinel(double var1, double var3, double var5, Rng var7) {
      super(Kind.BRAMBLE_SENTINEL, var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      return "moss_stalker";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public float worldScale() {
      return 9.473684F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      if (--this.tetherScanCd <= 0) {
         this.tetherScanCd = 10;
         this.liveTethers = 0;

         for (int[] var12 : TETHER_OFFSETS) {
            int var13 = (int)Math.floor(this.x) + var12[0];
            int var14 = (int)Math.floor(this.z) + var12[1];

            for (int var15 = (int)Math.floor(this.y) - 2; var15 <= (int)Math.floor(this.y) + 16; var15++) {
               int var16 = var1.getBlock(var13, var15, var14);
               if (var16 == 131 || var16 == 119) {
                  this.liveTethers++;
                  break;
               }
            }
         }

         this.shielded = this.liveTethers > 0;
      }

      super.mobTick(var1, var2, var4, var6, var8);
   }

   @Override
   protected String primaryClip() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.05;
      if (this.dead) {
         return "death";
      } else if (this.hurtFlash > 0) {
         return "hit";
      } else {
         return var1 ? "run" : "idle";
      }
   }

   @Override
   public void hurt(double var1, double var3, double var5, double var7) {
      if (this.shielded && !this.dead) {
         this.hurtFlash = 6;
      } else {
         super.hurt(var1, var3, var5, var7);
      }
   }
}
