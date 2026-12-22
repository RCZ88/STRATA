package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class FeralAutomaton extends BoxmodelMob {
   public static final float RENDER_SCALE = 1.0F;

   public FeralAutomaton(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.FERAL_AUTOMATON, var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      return "feral_automaton";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public float emisMult() {
      return this.attackCd > 0 && this.attackCd > 12 ? 2.4F : 0.9F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      boolean var15 = var13 < 256.0;
      if (var15) {
         if (var13 > 1.9599999999999997) {
            this.yaw = (float)Math.atan2(var9, -var11);
            this.vx = this.vx + (Math.sin((double)this.yaw) * (double)this.moveSpeed - this.vx) * 0.25;
            this.vz = this.vz + (-Math.cos((double)this.yaw) * (double)this.moveSpeed - this.vz) * 0.25;
         }

         if (var13 < 5.76 && var13 > 1.0 && this.attackCd <= 0) {
            this.vx = this.vx + Math.sin((double)this.yaw) * 0.2;
            this.vz = this.vz + -Math.cos((double)this.yaw) * 0.2;
         }
      } else {
         if (--this.wanderCd <= 0) {
            this.wanderCd = 60 + (int)(Math.random() * 80.0);
            this.wanderYaw = Math.random() * Math.PI * 2.0;
         }

         this.vx = this.vx + (Math.sin(this.wanderYaw) * (double)this.moveSpeed * 0.4 - this.vx) * 0.1;
         this.vz = this.vz + (-Math.cos(this.wanderYaw) * (double)this.moveSpeed * 0.4 - this.vz) * 0.1;
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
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
      double var17 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var17 > 0.005) {
         this.walkAnim += var17 * 5.0;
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
      // override too - a poise break set staggerTicks=50 and it NEVER counted
      // down, leaving the automaton permanently staggered. Mirror fix,
      // same shape as SlagHound:92-94.
      if (this.staggerTicks > 0) {
         this.staggerTicks--;
      }

      this.unstickTick(var1);
      this.trackStuck(var15 && var13 > 1.9599999999999997, var17);
      if (this.y < -4.0) {
         this.dead = true;
      }
   }

   @Override
   protected String primaryClip() {
      if (this.attackCd > 0 && this.attackCd > 14) {
         return "arc_jab";
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? "walk_limp" : "idle_twitch";
      }
   }

   @Override
   protected float clipSpeed() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      return var1 ? 1.15F : 0.6F;
   }
}
