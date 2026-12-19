package bf.entity;

import bf.gfx.DesignBridge;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class KilnWarden extends BoxmodelMob {
   /** V5.9: forge defeat key when this canon S2 garrison warden holds a blast
    * hall (registered by Main's kilnWardenDeathHook). */
   public long forgeKey = -1L;
   public static final String WEAKPOINT_SOCKET = "weakpoint_drum";
   public static final double WEAKPOINT_RADIUS = 0.65;
   public static final float WEAKPOINT_MULT = bf.entity.Combat.MULT_DRUM;
   public int heaviesSinceVent;
   public int ventTicks;
   public static final float RENDER_SCALE = 0.9F;
   private volatile double[] weakpointWorld;
   private int slamWindup;
   public boolean slammedThisTick;

   public KilnWarden(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.KILN_WARDEN, var1, var3, var5, var7);
   }

   @Override
   public String modelKey() {
      return "kiln_warden";
   }

   @Override
   public float renderScale() {
      return 0.9F;
   }

   @Override
   public float emisMult() {
      return this.slamWindup > 0 ? 2.6F : 1.3F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      if (this.wetTicks > 0 && this.ventTicks <= 0 && this.slamWindup <= 0) {
         this.ventTicks = 60;
      }

      if (this.ventTicks > 0) {
         this.ventTicks--;
         this.staggerTicks = Math.max(this.staggerTicks, 2);
         this.vx *= 0.7;
         this.vz *= 0.7;
      }

      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      if (this.staggerTicks <= 0 && this.ventTicks <= 0 && this.playerVulnerable) {
         if (var13 > 5.76) {
            this.yaw = (float)Math.atan2(var9, -var11);
            this.vx = this.vx + (Math.sin((double)this.yaw) * (double)this.moveSpeed - this.vx) * 0.15;
            this.vz = this.vz + (-Math.cos((double)this.yaw) * (double)this.moveSpeed - this.vz) * 0.15;
         } else if (this.attackCd <= 0) {
            this.attackCd = 34;
            this.slamWindup = 14;
            this.slammedThisTick = false;
         }
      }

      boolean var15 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.3), (int)Math.floor(this.z)) == 75;
      if (!var15) {
         this.vy = Math.max(this.vy - 0.08, -3.6);
      } else {
         this.vy = Math.max(this.vy, 0.03);
         this.vx *= 0.88;
         this.vz *= 0.88;
      }

      Physics.MoveResult var16 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, true, true);
      this.x = var16.x;
      this.y = var16.y;
      this.z = var16.z;
      this.unstickTick(var1);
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
      if (this.slamWindup > 0) {
         this.slamWindup--;
         this.slammedThisTick = this.slamWindup == 0;
         if (this.slammedThisTick) {
            this.heaviesSinceVent++;
            if (this.heaviesSinceVent >= 3) {
               this.heaviesSinceVent = 0;
               this.ventTicks = 60;
            }
         }
      } else {
         this.slammedThisTick = false;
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

      if (this.staggerTicks > 0) {
         this.staggerTicks--;
      }

      double var17 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var17 > 0.005) {
         this.walkAnim += var17 * 4.0;
      }

      if (this.y < -4.0) {
         this.dead = true;
      }

      if (var9 * var9 + var11 * var11 > 12100.0) {
         this.dead = true;
      }

      this.alive = !this.dead;
   }

   /** R15 (S8): the slam windup is visible to the telegraph-decal layer. */
   public boolean telegraphing() {
      return this.slamWindup > 0;
   }

   public int slamDamage() {
      return Math.round((float)this.damage * 1.75F);
   }

   public double[] weakpointWorld(DesignBridge var1) {
      if (var1 != null && var1.model("kiln_warden") != null) {
         double[] var2 = var1.socketWorld(
            "kiln_warden", "weakpoint_drum", this.x, this.y, this.z, (float)Math.toDegrees((double)(-this.yaw)), this.livePose, 0.9F
         );
         if (var2 != null) {
            this.weakpointWorld = var2;
            return var2;
         }
      }

      return this.weakpointWorld != null ? this.weakpointWorld : new double[]{this.x, this.y + 1.4, this.z};
   }

   public float weakpointMultiplier(DesignBridge var1, double var2, double var4, double var6) {
      double[] var8 = this.weakpointWorld(var1);
      double var9 = Math.sqrt((var2 - var8[0]) * (var2 - var8[0]) + (var4 - var8[1]) * (var4 - var8[1]) + (var6 - var8[2]) * (var6 - var8[2]));
      return var9 <= 0.65 ? 2.5F : 1.0F;
   }

   @Override
   protected String primaryClip() {
      if (this.slamWindup > 0) {
         return "overhead_slam";
      } else if (this.hurtFlash > 8) {
         return "hit";
      } else if (this.staggerTicks > 0) {
         return "stagger";
      } else if (this.attackCd > 24) {
         return "shield_bash";
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? "walk" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      if (this.slamWindup > 0) {
         return 1.4F;
      } else {
         boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         return var1 ? 0.9F : 0.3F;
      }
   }
}
