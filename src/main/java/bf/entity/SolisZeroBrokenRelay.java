package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class SolisZeroBrokenRelay extends BoxmodelMob {
   /** v5.8 SIZE FIX: model authored at its intended 6.5 m - render native. */
   public static final float RENDER_SCALE = 1.0F;
   public int attackState;
   public int attackT;
   public boolean attackLanded;

   public SolisZeroBrokenRelay(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.SOLIS_ZERO, var1, var3, var5, var7);
      // STRATA 1.0 PHASE 6: 12 mirror petals, broken only by reflected light
      BossSubPart.attach(this, "solis_zero");
   }

   @Override
   public String modelKey() {
      return "solis_zero_broken_relay";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public float worldScale() {
      return 1.0833F;
   }

   @Override
   public float emisMult() {
      return this.attackState > 0 ? 4.0F : 1.1F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      int var15 = var1.getSky((int)Math.floor(this.x), (int)Math.floor(this.y + 1.5), (int)Math.floor(this.z));
      int var16 = var8 && var15 >= 12 ? 38 : 62;
      if (this.attackT > 0) {
         this.attackT--;
         if (this.attackT == 0) {
            this.attackLanded = true;
         }
      } else if (this.staggerTicks <= 0 && this.attackCd <= 0 && this.playerVulnerable) {
         if (var13 < 6.760000000000001) {
            this.attackState = 2;
            this.attackT = 8;
            this.attackCd = var16 - 12;
            // R18 W3: her OWN voice at the windup (was silent)
            this.queueCue("boss_roar_solis", 0.9F);
         } else if (var13 < 256.0) {
            this.attackState = 1;
            this.attackT = 18;
            this.attackCd = var16;
            this.queueCue("mirror_ping", 0.9F);
         }

         this.attackLanded = false;
      }

      if (this.staggerTicks <= 0 && this.attackT <= 0) {
         this.yaw = (float)Math.atan2(var9, -var11);
         double var17 = 7.5;
         double var19 = Math.sqrt(var13);
         double var21 = var19 > var17 + 1.5 ? 1.0 : (var19 < var17 - 1.5 ? -1.0 : 0.0);
         if (var21 != 0.0) {
            this.vx = this.vx + (Math.sin((double)this.yaw) * (double)this.moveSpeed * var21 - this.vx) * 0.14;
            this.vz = this.vz + (-Math.cos((double)this.yaw) * (double)this.moveSpeed * var21 - this.vz) * 0.14;
         } else {
            this.vx = this.vx + (Math.cos((double)this.yaw) * (double)this.moveSpeed * 0.4 - this.vx) * 0.06;
            this.vz = this.vz + (Math.sin((double)this.yaw) * (double)this.moveSpeed * 0.4 - this.vz) * 0.06;
         }
      } else {
         this.vx *= 0.88;
         this.vz *= 0.88;
      }

      this.vy = this.vy + ((var4 + 1.5 - this.y) * 0.05 - this.vy) * 0.1;
      this.vy = Math.clamp(this.vy, -0.24, 0.24);
      Physics.MoveResult var23 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, true, true);
      this.x = var23.x;
      this.y = var23.y;
      this.z = var23.z;
      this.unstickTick(var1);
      if (var23.hitX) {
         this.vx = 0.0;
      }

      if (var23.hitZ) {
         this.vz = 0.0;
      }

      if (var23.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var23.onGround;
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

      double var18 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var18 > 0.005) {
         this.walkAnim += var18 * 3.0;
      }

      if (this.y < -4.0) {
         this.dead = true;
      }

      if (var9 * var9 + var11 * var11 > 16900.0) {
         this.dead = true;
      }
   }

   public int splitDamage() {
      return Math.round((float)this.damage);
   }

   public int overloadDamage() {
      return Math.round((float)this.damage * 1.4F);
   }

   @Override
   protected String primaryClip() {
      if (this.attackState == 1 && this.attackT > 0) {
         return "sun_split";
      } else {
         return this.attackState == 2 && this.attackT > 0 ? "overload" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      return this.attackState > 0 ? 1.1F : 0.25F;
   }
}
