package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public class SlagHound extends BoxmodelMob {
   public static final float PACK_RUSH_MULT = 1.28F;
   public static final float RENDER_SCALE = 1.0F;
   public boolean packRush;

   public SlagHound(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.SLAG_HOUND, var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      return "slag_hound";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public float emisMult() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      return var1 ? 2.2F : 1.1F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      boolean varWanted = false;
      if (this.staggerTicks <= 0 && this.playerVulnerable && this.shockedTicks <= 0 && this.overloadShutdownTicks <= 0) {
         double var15 = (double)(this.moveSpeed * (this.packRush ? 1.28F : 1.0F));
         // v5.9 UNFREEZE: the SLAG_HOUND brain def (band 3-5, strafes,
         // ember-spit telegraphs) shipped as dead data - the override never
         // called drive. Wire the data controller in front of the bespoke
         // chase exactly like base Mob does; the pack-rush multiplier, the
         // contact pounce and the molten buoyancy below stay untouched.
         double varR15 = EnemyBrain.drive(this, var1, var2, var6, this.playerVulnerable, this.mobRng());
         if (varR15 >= 0.0) {
            var15 = varR15 * (double)(this.packRush ? 1.28F : 1.0F);
            varWanted = varR15 > 0.0;
            if (varWanted) {
               this.vx = this.vx + (Math.sin((double)this.yaw) * var15 - this.vx) * 0.3;
               this.vz = this.vz + (-Math.cos((double)this.yaw) * var15 - this.vz) * 0.3;
            }
         } else {
            if (var13 > 2.5600000000000005) {
               this.yaw = (float)Math.atan2(var9, -var11);
               this.vx = this.vx + (Math.sin((double)this.yaw) * var15 - this.vx) * 0.3;
               this.vz = this.vz + (-Math.cos((double)this.yaw) * var15 - this.vz) * 0.3;
               varWanted = true;
            }

            if (var13 < 10.240000000000002 && var13 > 1.44 && this.attackCd <= 0) {
               this.vx = this.vx + Math.sin((double)this.yaw) * 0.18;
               this.vz = this.vz + -Math.cos((double)this.yaw) * 0.18;
            }
         }
      }

      boolean var21 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.3), (int)Math.floor(this.z)) == 75;
      if (var21) {
         this.vy = Math.max(this.vy, 0.04);
         this.vx *= 0.86;
         this.vz *= 0.86;
      } else {
         this.vy = Math.max(this.vy - 0.08, -3.6);
      }

      Physics.MoveResult var16 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var16.x;
      this.y = var16.y;
      this.z = var16.z;
      if (var16.hitX) {
         this.vx = 0.0;
      }

      if (var16.hitZ) {
         this.vz = 0.0;
      }

      if (var16.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var16.onGround;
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

      double var17 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var17 > 0.005) {
         this.walkAnim += var17 * 6.5;
      }

      this.trackStuck(varWanted, var17);
      if (this.y < -4.0) {
         this.dead = true;
      }

      double var19 = 72.0;
      if (var13 > var19 * var19) {
         this.dead = true;
      }

      this.alive = !this.dead;
   }

   @Override
   protected String primaryClip() {
      if (this.hurtFlash > 8) {
         return "hit";
      } else if (this.attackCd > 16) {
         return "bite_charge";
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? "run" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      return var1 ? 1.5F : 0.4F;
   }
}
