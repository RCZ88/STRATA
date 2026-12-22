package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class GloomLurker extends BoxmodelMob {
   public static final float LIGHT_FLINCH_THRESHOLD = 10.0F;
   public static final int DARK_LIGHT_CAP = 10;
   public static final float WEAKNESS_MULT = 0.55F;
   public static final float RENDER_SCALE = 0.85F;
   public volatile float illuminated = 0.0F;
   private int flinchCd;
   private double retreatX;
   private double retreatZ;

   public GloomLurker(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.GLOOM_LURKER, var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      // STRATA 1.0 PHASE 4: the artist's gloom_lurker_299f skin rig (clips
      // idle/walk/slash_attack/hit/death match 1:1); falls back to the
      // gloom_lurker rig through DesignBridge.MOB_MODEL_FALLBACK.
      return "gloom_lurker_299f";
   }

   @Override
   public float renderScale() {
      return 0.85F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      if (this.flinchCd > 0) {
         this.flinchCd--;
      }

      int var9 = (int)Math.floor(this.x);
      int var10 = (int)Math.floor(this.y + 0.8);
      int var11 = (int)Math.floor(this.z);
      int var12 = var1.getBlk(var9, var10, var11);
      float var13 = (float)var1.getSky(var9, var10, var11) / 15.0F * (var8 ? 1.0F : 0.15F);
      float var14 = Math.max((float)var12, var13 * 15.0F);
      if (var14 > 10.0F && this.flinchCd <= 0 && this.staggerTicks <= 0) {
         this.armFlinch(var14, this.x + 0.01, this.z + 0.01);
      }

      double var15 = var2 - this.x;
      double var17 = var6 - this.z;
      if (this.flinchCd > 0) {
         this.yaw = (float)Math.atan2(this.retreatX, -this.retreatZ);
         this.vx = this.vx + (this.retreatX * 0.75 - this.vx) * 0.2;
         this.vz = this.vz + (this.retreatZ * 0.75 - this.vz) * 0.2;
         this.staggerTicks = Math.max(this.staggerTicks, 8);
      } else if (this.playerVulnerable) {
         double var19 = var15 * var15 + var17 * var17;
         if (var19 > 3.61) {
            this.yaw = (float)Math.atan2(var15, -var17);
            this.vx = this.vx + (Math.sin((double)this.yaw) * (double)this.moveSpeed - this.vx) * 0.25;
            this.vz = this.vz + (-Math.cos((double)this.yaw) * (double)this.moveSpeed - this.vz) * 0.25;
         }
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      Physics.MoveResult var24 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var24.x;
      this.y = var24.y;
      this.z = var24.z;
      if (var24.hitX) {
         this.vx = 0.0;
      }

      if (var24.hitZ) {
         this.vz = 0.0;
      }

      if (var24.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var24.onGround;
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

      double var20 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var20 > 0.005) {
         this.walkAnim += var20 * 5.0;
      }

      if (this.y < -4.0) {
         this.dead = true;
      }

      double var22 = 72.0;
      if (var15 * var15 + var17 * var17 > var22 * var22) {
         this.dead = true;
      }

      this.alive = !this.dead;
   }

   public void updateLightExposure(float var1, double var2, double var4) {
      this.illuminated = var1;
      if (var1 + this.maxVoxelLight() > 10.0F && this.flinchCd <= 0 && this.staggerTicks <= 0) {
         this.armFlinch(var1, var2, var4);
      }
   }

   private float maxVoxelLight() {
      return this.illuminated;
   }

   private void armFlinch(float var1, double var2, double var4) {
      this.flinchCd = 70;
      this.staggerTicks = 12;
      this.retreatX = this.x - var2;
      this.retreatZ = this.z - var4;
      double var6 = Math.sqrt(this.retreatX * this.retreatX + this.retreatZ * this.retreatZ);
      if (var6 < 0.01) {
         this.retreatX = 1.0;
         this.retreatZ = 0.0;
         var6 = 1.0;
      }

      this.retreatX /= var6;
      this.retreatZ /= var6;
   }

   public boolean flinching() {
      return this.flinchCd > 0;
   }

   public float potency() {
      return this.flinchCd > 0 ? 0.55F : 1.0F;
   }

   @Override
   protected String primaryClip() {
      if (this.flinchCd > 0 || this.hurtFlash > 8) {
         return "hit";
      } else if (this.attackCd > 16) {
         return "slash_attack";
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? "walk" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      if (this.flinchCd > 0) {
         return 1.6F;
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? 1.15F : 0.35F;
      }
   }
}
