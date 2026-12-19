package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class IronColossus extends BoxmodelMob {
   private static final int PATROL = 0;
   private static final int TELEGRAPH = 1;
   private static final int SLAM = 2;
   private static final int RECOVER = 3;
   public static final float RENDER_SCALE = 0.32F;
   public long slamSeq;
   public boolean slammedThisTick;
   public long forgeKey = -1L;
   public boolean lootDropped;
   private int actionState = 0;
   private int actionTimer;
   private int slamCd = 120;
   private int overdriveTicks;
   private final Rng bossRng;

   public IronColossus(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.IRON_COLOSSUS, var1, var3, var5, var7);
      this.bossRng = new Rng(3222296037L ^ (long)Double.hashCode(var1) ^ (long)Double.hashCode(var5));
   }

   @Override
   public String modelKey() {
      return "iron_colossus";
   }

   @Override
   public float renderScale() {
      return 0.32F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.age++;
      this.alive = !this.dead;
      this.snapshotPose();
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

      if (this.poise < this.maxPoise) {
         this.poise = Math.min(this.maxPoise, this.poise + 0.2F);
      }

      if (this.overdriveTicks > 0) {
         this.overdriveTicks--;
      }

      this.slammedThisTick = false;
      if (this.dead) {
         this.alive = false;
      } else {
         double var9 = var2 - this.x;
         double var11 = var6 - this.z;
         double var13 = var9 * var9 + var11 * var11;
         double var15 = 0.0;
         if (this.staggerTicks <= 0) {
            switch (this.actionState) {
               case 1:
                  if (--this.actionTimer <= 0) {
                     this.actionState = 2;
                     this.actionTimer = 24;
                     this.yaw = (float)Math.atan2(var9, -var11);
                  }
                  break;
               case 2:
                  var15 = (double)this.moveSpeed * 2.2;
                  if (var13 < 12.25) {
                     this.actionTimer = 0;
                  } else if (--this.actionTimer > 0) {
                     break;
                  }

                  if (var13 < 25.0) {
                     this.slammedThisTick = true;
                     this.slamSeq++;
                  }

                  this.actionState = 3;
                  this.actionTimer = 30;
                  this.slamCd = 140 + this.bossRng.nextInt(60);
                  break;
               case 3:
                  if (--this.actionTimer <= 0) {
                     this.actionState = 0;
                  }
                  break;
               default:
                  if (this.playerVulnerable && var13 > 6.25) {
                     this.yaw = (float)Math.atan2(var9, -var11);
                     var15 = (double)this.moveSpeed;
                  }

                  if (this.playerVulnerable && --this.slamCd <= 0 && var13 < 784.0) {
                     this.actionState = 1;
                     this.actionTimer = 36;
                  }

                  if (this.bossRng.chance(0.006)) {
                     var15 = 0.0;
                  }
            }
         }

         double var17 = Math.sin((double)this.yaw);
         double var19 = Math.cos((double)this.yaw);
         this.vx = this.vx + (var17 * var15 - this.vx) * 0.25;
         this.vz = this.vz + (-var19 * var15 - this.vz) * 0.25;
         this.vy = Math.max(this.vy - 0.08, -3.6);
         boolean var21 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
         if (var21 && this.onGround) {
            int var22 = (int)Math.floor(this.x + Math.signum(this.vx) * 0.9);
            int var23 = (int)Math.floor(this.z + Math.signum(this.vz) * 0.9);
            int var24 = (int)Math.floor(this.y);
            if ((var1.isSolidAt(var22, var24, var23) || var1.isSolidAt(var22, var24 + 1, var23)) && !var1.isSolidAt(var22, var24 + 3, var23)) {
               this.vy = 0.42;
            }
         }

         Physics.MoveResult var25 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
         this.x = var25.x;
         this.y = var25.y;
         this.z = var25.z;
         if (var25.hitX) {
            this.vx = 0.0;
         }

         if (var25.hitZ) {
            this.vz = 0.0;
         }

         if (var25.hitY) {
            this.vy = 0.0;
         }

         this.onGround = var25.onGround;
         // v5.8 UNSTICK: self-heal embedded spawns (rate-limited by (age & 7))
         this.unstickTick(var1);
         double var26 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
         if (var26 > 0.005) {
            this.walkAnim += var26 * 5.0;
         }

         if (this.y < -4.0) {
            this.dead = true;
         }

         this.alive = !this.dead;
      }
   }

   @Override
   public void hurt(double var1, double var3, double var5, double var7) {
      if (var1 > 6.0) {
         this.overdriveTicks = 80;
      }

      if (this.staggerTicks > 0) {
         var1 *= 1.35;
      }

      super.hurt(var1, var3, var5, var7);
   }

   @Override
   public int tryAttack(double var1, double var3, double var5) {
      return this.staggerTicks > 0 ? 0 : super.tryAttack(var1, var3, var5);
   }

   @Override
   public float emisMult() {
      if (this.staggerTicks > 0) {
         return 0.3F;
      } else if (this.overdriveTicks > 0) {
         return 2.2F;
      } else {
         return this.actionState == 1 ? 1.2F : 0.5F;
      }
   }

   @Override
   protected String primaryClip() {
      if (this.staggerTicks > 0) {
         return "stagger_kneel";
      } else if (this.actionState == 1 || this.actionState == 2) {
         return "seismic_slam";
      } else {
         return this.overdriveTicks > 0 ? "thermal_overdrive" : "idle";
      }
   }

   @Override
   protected float clipSpeed() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      if (this.actionState == 2) {
         return 1.8F;
      } else {
         return var1 ? 1.0F : 0.25F;
      }
   }
}
