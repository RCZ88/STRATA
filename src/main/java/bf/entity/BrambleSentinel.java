package bf.entity;

import bf.util.Rng;
import bf.world.World;

public final class BrambleSentinel extends BoxmodelMob {
   /** v5.8 SIZE FIX: native rig is 4.5x6 m; the spec sentinel is ~9 m tall.
   * 1.5 renders 6.75x9 m (was 1.0 x worldScale 9.47 -> a 42x57 m giant). */
   public static final float RENDER_SCALE = 1.5F;
   public static final float WORLD_SCALE = 9.473684F;
   private static final int[][] TETHER_OFFSETS = new int[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}};
   public boolean shielded;
   public int liveTethers;
   private int tetherScanCd;

   public BrambleSentinel(double var1, double var3, double var5, Rng var7) {
      super(Kind.BRAMBLE_SENTINEL, var1, var3, var5, var7);
      // STRATA 1.0 PHASE 6: 5 vine plates + the lamp-eye weakpoint
      BossSubPart.attach(this, "bramble_sentinel");
   }

   @Override
   public String modelKey() {
      // v5.7: dedicated 18-bone bramble rig (was: moss_stalker stand-in)
      return "bramble_sentinel";
   }

   @Override
   public float renderScale() {
      return 1.5F;
   }

   @Override
   public float worldScale() {
      // v5.8: was 9.473684 (10.4x9.0 collision box - fatter than the visible
      // body and the substation room it lives in). 7.0 -> 7.7x6.65 box.
      return 7.0F;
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
         return "vine_break";
      } else if (this.hurtFlash > 0) {
         return "vine_break";
      } else if (this.shielded) {
         return "sluice_slam";
      } else {
         return var1 ? "walk" : "idle";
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
