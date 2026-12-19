package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class MossStalker extends BoxmodelMob {
   public static final int LUNGE_COOLDOWN = 34;
   public static final double LUNGE_RANGE = 4.2;
   public static final float RENDER_SCALE = 1.0F;
   private int lungeCd;
   private boolean lunging;

   public MossStalker(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.MOSS_STALKER, var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      // STRATA 1.0 PHASE 4: the artist's moss_stalker_d7f2 skin rig (clips
      // idle/run/lunge_attack/hit/death match 1:1); falls back to the
      // moss_stalker rig through DesignBridge.MOB_MODEL_FALLBACK.
      return "moss_stalker_d7f2";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      if (this.lungeCd > 0) {
         this.lungeCd--;
      }

      this.lunging = this.lungeCd > 26;
      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      if (this.staggerTicks <= 0 && this.playerVulnerable) {
         double var15 = var13 < 17.64 ? 0.1 : (double)this.moveSpeed * 0.62;
         this.yaw = (float)Math.atan2(var9, -var11);
         this.vx = this.vx + (Math.sin((double)this.yaw) * var15 - this.vx) * 0.22;
         this.vz = this.vz + (-Math.cos((double)this.yaw) * var15 - this.vz) * 0.22;
         if (var13 < 17.64 && var13 > 1.9599999999999997 && this.lungeCd <= 0 && this.attackCd <= 0) {
            this.lungeCd = 34;
            this.lunging = true;
            this.vx = this.vx + Math.sin((double)this.yaw) * 0.42;
            this.vz = this.vz + -Math.cos((double)this.yaw) * 0.42;
            this.vy = Math.max(this.vy, 0.16);
         }
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      Physics.MoveResult var20 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var20.x;
      this.y = var20.y;
      this.z = var20.z;
      if (var20.hitX) {
         this.vx = 0.0;
      }

      if (var20.hitZ) {
         this.vz = 0.0;
      }

      if (var20.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var20.onGround;
      // v5.8 UNSTICK: self-heal embedded spawns (rate-limited by (age & 7))
      this.unstickTick(var1);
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

      if (this.staggerTicks > 0) {
         this.staggerTicks--;
      }

      double var16 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var16 > 0.005) {
         this.walkAnim += var16 * 5.0;
      }

      if (this.y < -4.0) {
         this.dead = true;
      }

      double var18 = this.boss ? 110.0 : 72.0;
      if (var13 > var18 * var18) {
         this.dead = true;
      }

      this.alive = !this.dead;
   }

   public boolean lunging() {
      return this.lunging;
   }

   @Override
   protected String primaryClip() {
      if (this.hurtFlash > 8) {
         return "hit";
      } else if (this.lunging) {
         return "lunge_attack";
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? "run" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      if (this.lunging) {
         return 1.8F;
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? 1.2F : 0.35F;
      }
   }
}
