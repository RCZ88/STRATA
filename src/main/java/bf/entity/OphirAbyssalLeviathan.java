package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class OphirAbyssalLeviathan extends BoxmodelMob {
   /** v5.8 SIZE FIX: model is authored at its intended 24 m length - render at
   * native scale (was 0.62 on top of a double-scale bug -> 67.8 m serpent). */
   public static final float RENDER_SCALE = 1.0F;
   public int attackState;
   public int attackT;
   public boolean attackLanded;

   public OphirAbyssalLeviathan(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.OPHIR_LEVIATHAN, var1, var3, var5, var7);
      // STRATA 1.0 PHASE 6: 6 dorsal capacitors, each live one halves Arc
      BossSubPart.attach(this, "ophir");
   }

   @Override
   public String modelKey() {
      return "ophir_abyssal_leviathan";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public float worldScale() {
      // v5.8: was 4.5541 (23.7x24 collision box - taller than its own vault,
      // which is exactly why it wedged stuck). 1.6 gives an 8.3x8.4 box that
      // matches the visible serpent body.
      return 1.6F;
   }

   @Override
   public float emisMult() {
      return this.attackState == 2 ? 3.0F : 1.2F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      if (this.attackT > 0) {
         this.attackT--;
         if (this.attackT == 0) {
            this.attackLanded = true;
         }
      } else if (this.staggerTicks <= 0 && this.attackCd <= 0 && this.playerVulnerable) {
         if (var13 < 9.0) {
            this.attackState = 1;
            this.attackT = 10;
            this.attackCd = 30;
            // R18 W3: his OWN voice at the windup (was silent)
            this.queueCue("boss_roar_ophir", 1.0F);
         } else if (var13 < 196.0) {
            this.attackState = 2;
            this.attackT = 16;
            this.attackCd = 46;
         }

         this.attackLanded = false;
      }

      boolean var15 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.3), (int)Math.floor(this.z)) == 9;
      double var16 = (double)this.moveSpeed * (var15 ? 2.0 : 0.34);
      if (this.staggerTicks <= 0 && this.attackT <= 0) {
         this.yaw = (float)Math.atan2(var9, -var11);
         if (var13 > 4.840000000000001) {
            this.vx = this.vx + (Math.sin((double)this.yaw) * var16 - this.vx) * 0.18;
            this.vz = this.vz + (-Math.cos((double)this.yaw) * var16 - this.vz) * 0.18;
         } else {
            this.vx *= 0.8;
            this.vz *= 0.8;
         }
      } else if (this.attackState == 2) {
         this.yaw = (float)Math.atan2(var9, -var11);
         this.vx = Math.sin((double)this.yaw) * var16 * 2.4;
         this.vz = -Math.cos((double)this.yaw) * var16 * 2.4;
      } else {
         this.vx *= 0.86;
         this.vz *= 0.86;
      }

      if (var15) {
         this.vy = this.vy + ((var4 - this.y) * 0.06 - this.vy) * 0.12;
         this.vy = Math.clamp(this.vy, -0.32, 0.32);
      } else {
         this.vy = Math.max(this.vy - 0.08, -3.6);
      }

      Physics.MoveResult var18 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, true, true);
      this.x = var18.x;
      this.y = var18.y;
      this.z = var18.z;
      this.unstickTick(var1);
      if (var18.hitX) {
         this.vx = 0.0;
      }

      if (var18.hitZ) {
         this.vz = 0.0;
      }

      if (var18.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var18.onGround;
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

      double var19 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var19 > 0.005) {
         this.walkAnim += var19 * 4.5;
      }

      if (this.y < -4.0) {
         this.dead = true;
      }

      if (var9 * var9 + var11 * var11 > 16900.0) {
         this.dead = true;
      }
   }

   public int snapDamage() {
      return Math.round((float)this.damage);
   }

   public int surgeDamage() {
      return Math.round((float)this.damage * 0.7F);
   }

   @Override
   protected String primaryClip() {
      if (this.attackState == 1 && this.attackT > 0) {
         return "jaw_snap";
      } else if (this.attackState == 2 && this.attackT > 0) {
         return "capacitor_surge";
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? "swim" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      return var1 ? 1.0F : 0.3F;
   }
}
