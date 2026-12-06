package bf.entity;

import bf.util.Rng;

/** S1 skin variant of the slag hound (same pack AI + stats family, the
 * artist's weld_hound rig). When the canon slag_hound rig is present this
 * class renders it through the fallback chain unchanged. */
public final class WeldHound extends SlagHound {
   public WeldHound(double var1, double var3, double var5, Rng var7) {
      super(var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      return "weld_hound";
   }

   @Override
   protected String primaryClip() {
      if (this.hurtFlash > 8) {
         return "light_flinch";
      } else {
         return this.attackCd > 16 ? "lunge_slash" : (Math.abs(this.vx) + Math.abs(this.vz) > 0.02 ? "run" : "idle");
      }
   }
}
