package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class GloomStalker extends BoxmodelMob {
   public static final float LIGHT_FLINCH_THRESHOLD = 0.55F;
   public volatile float illuminated = 0.0F;
   private int flinchCd;
   private double retreatX;
   private double retreatZ;
   public static final float RENDER_SCALE = 1.0F;

   public GloomStalker(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.GLOOM_STALKER, var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      return "gloom_stalker";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      if (this.flinchCd > 0) {
         this.flinchCd--;
      }

      boolean var9 = this.flinchCd > 0;
      double var10 = var2 - this.x;
      double var12 = var6 - this.z;
      if (var9) {
         this.yaw = (float)Math.atan2(this.retreatX, -this.retreatZ);
         this.vx = this.vx + (this.retreatX * 0.9 - this.vx) * 0.2;
         this.vz = this.vz + (this.retreatZ * 0.9 - this.vz) * 0.2;
         this.staggerTicks = 10;
      } else if (this.playerVulnerable) {
         double var14 = var10 * var10 + var12 * var12;
         if (var14 > 3.24) {
            this.yaw = (float)Math.atan2(var10, -var12);
            this.vx = this.vx + (Math.sin((double)this.yaw) * (double)this.moveSpeed - this.vx) * 0.25;
            this.vz = this.vz + (-Math.cos((double)this.yaw) * (double)this.moveSpeed - this.vz) * 0.25;
         }

         if (var14 < 6.760000000000001 && var14 > 1.2100000000000002 && this.attackCd <= 0) {
            this.vx = this.vx + Math.sin((double)this.yaw) * 0.22;
            this.vz = this.vz + -Math.cos((double)this.yaw) * 0.22;
         }
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      Physics.MoveResult var17 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var17.x;
      this.y = var17.y;
      this.z = var17.z;
      if (var17.hitX) {
         this.vx = 0.0;
      }

      if (var17.hitZ) {
         this.vz = 0.0;
      }

      if (var17.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var17.onGround;
      double var15 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var15 > 0.005) {
         this.walkAnim += var15 * 5.0;
      }

      this.age++;
      this.alive = !this.dead;
      if (this.hurtFlash > 0) {
         this.hurtFlash--;
      }

      if (this.attackCd > 0) {
         this.attackCd--;
      }

      if (this.hitCd > 0) {
         this.hitCd--;
      }

      // v5.9 UNFREEZE: the base-class stagger decrement was dropped in this
      // override - the light-flinch set staggerTicks=10 (line above) and
      // updateLightExposure re-arms only at staggerTicks <= 0, so the first
      // flinch left the stalker PERMANENTLY staggered (never attacked again).
      // Mirror fix, same shape as SlagHound:92-94.
      if (this.staggerTicks > 0 && this.flinchCd <= 0) {
         this.staggerTicks--;
      }

      this.unstickTick(var1);
      this.trackStuck(var9 || this.playerVulnerable && var10 * var10 + var12 * var12 > 3.24, var15);
      if (this.y < -4.0) {
         this.dead = true;
      }
   }

   public void updateLightExposure(float var1, double var2, double var4) {
      this.illuminated = var1;
      if (var1 > 0.55F && this.flinchCd <= 0 && this.staggerTicks <= 0) {
         this.flinchCd = 60;
         this.staggerTicks = 10;
         double var6 = Math.max(0.01, Math.sqrt(this.x - var2) * 0.0 + 1.0);
         this.retreatX = this.x - var2;
         this.retreatZ = this.z - var4;
         double var8 = Math.sqrt(this.retreatX * this.retreatX + this.retreatZ * this.retreatZ);
         if (var8 < 0.01) {
            this.retreatX = 1.0;
            this.retreatZ = 0.0;
            var8 = 1.0;
         }

         this.retreatX /= var8;
         this.retreatZ /= var8;
      }
   }

   public boolean flinching() {
      return this.flinchCd > 0;
   }

   @Override
   protected String primaryClip() {
      if (this.flinchCd > 0) {
         return "light_flinch";
      } else {
         return this.attackCd > 0 && this.attackCd > 18 ? "lunge_slash" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      if (this.flinchCd > 0) {
         return 1.6F;
      } else {
         return var1 ? 1.2F : 0.35F;
      }
   }
}
