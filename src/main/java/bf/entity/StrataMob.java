package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;
import java.util.List;

/** Data-driven strata mob (STRATA 1.0 Phase 4). One class carries every mob
 * whose rig is still a fallback: conduit_eel (6-segment swim + arc discharge),
 * pressure_crab (frontal kinetic plate), prism_wraith (75% phase DR in light
 * <= 7), loom_knight (parry duelist), rusted_scuttler (cable gnawer) and the
 * wildlife (moss_stag / lantern_ray / cloud_glider). Stats come from the
 * Mob.Kind canon case; the flags come from worldgen/spawns.json. */
public class StrataMob extends BoxmodelMob {
   public final String spawnId;
   public final SpawnTables.Def def;
   public World world;
   private int gnawCd;
   private int chewTicks;
   private int chewX = Integer.MIN_VALUE;
   private int chewY;
   private int chewZ;
   /** guard window (loom_knight parry) - public for the headless test rig */
   public int guardCd;
   private int arcCd;
   private float glidePhase;
   private int fleeTicks;
   private double wanderT;
   public int lightEmit;

   public StrataMob(SpawnTables.Def var1, double var2, double var4, double var6, Rng var8) {
      super(var1.kind, var2, var4, var6, var8);
      this.spawnId = var1.id;
      this.def = var1;
      this.lightEmit = var1.lightEmit;
      this.glidePhase = var8.nextFloat() * (float) Math.PI * 2.0F;
   }

   @Override
   public String modelKey() {
      return this.def.model;
   }

   @Override
   public float renderScale() {
      return switch (this.spawnId) {
         case "pressure_crab" -> 1.15F;
         case "loom_knight" -> 1.25F;
         case "moss_stag" -> 1.0F;
         case "rusted_scuttler" -> 0.8F;
         case "lantern_ray", "cloud_glider" -> 0.9F;
         default -> 1.0F;
      };
   }

   @Override
   public float emisMult() {
      return switch (this.spawnId) {
         case "prism_wraith" -> 1.6F;
         case "conduit_eel" -> this.arcCd > 12 ? 3.0F : 1.4F;
         case "lantern_ray" -> 2.0F;
         default -> 1.0F;
      };
   }

   /** pressure_crab: the frontal plate eats 60% of kinetic damage; the exposed
    * back takes it all. prism_wraith: 75% phase-DR while local light <= 7.
    * loom_knight: an active guard parries the hit entirely. */
   @Override
   public void hurt(double var1, double var3, double var5) {
      this.hurt(var1, var3, var5, var1 * 1.6);
   }

   @Override
   public void hurt(double var1, double var3, double var5, double var7) {
      if (this.dead || this.hitCd > 0) {
         return;
      }

      if (this.def.flag("parry_duelist") && this.guardCd > 0) {
         this.guardCd = 0;
         this.attackCd = 18;
         this.hurtFlash = 6;
         return;
      }

      if (this.def.flag("frontal_resist")) {
         double var9 = var3 - this.x;
         double var11 = var5 - this.z;
         // mob forward is (sin yaw, -cos yaw); attacker IN FRONT plates the hit
         double var13 = Math.sin(this.yaw) * var9 - Math.cos(this.yaw) * var11;
         if (var13 > 0.0) {
            var1 *= 0.4;
            var7 *= 0.4;
         }
      }

      if (this.def.flag("phase_dr")) {
         World var15 = this.world;
         if (var15 != null) {
            int var16 = (int)Math.floor(this.x);
            int var17 = (int)Math.floor(this.y + 0.8);
            int var18 = (int)Math.floor(this.z);
            if (Math.max(var15.getBlk(var16, var17, var18), var15.getSky(var16, var17, var18)) <= 7) {
               var1 *= 0.25;
               var7 *= 0.25;
            }
         }
      }

      super.hurt(var1, var3, var5, var7);
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      this.world = var1;
      if (this.guardCd > 0) {
         this.guardCd--;
      }

      if (this.arcCd > 0) {
         this.arcCd--;
      }

      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      switch (this.spawnId) {
         case "conduit_eel":
            this.tickEel(var1, var2, var4, var6, var9, var11, var13);
            break;
         case "rusted_scuttler":
            this.tickScuttler(var1, var2, var6, var9, var11, var13);
            break;
         case "loom_knight":
            this.tickKnight(var1, var2, var6, var9, var11, var13);
            break;
         case "moss_stag":
            this.tickStag(var1, var9, var11, var13);
            break;
         case "lantern_ray":
            this.tickRay(var1, var9, var11, var13);
            break;
         case "cloud_glider":
            this.tickGlider(var1, var9, var11, var13);
            break;
         default:
            this.tickGround(var1, var2, var6, var9, var11, var13);
      }

      double var15 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var15 > 0.005) {
         this.walkAnim += var15 * 6.0;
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

      if (this.y < -4.0) {
         this.dead = true;
      }

      if (var13 > 5184.0 && !this.boss) {
         this.dead = true;
      }

      this.alive = !this.dead;
   }

   private void tickGround(World var1, double var2, double var6, double var9, double var11, double var13) {
      if (this.staggerTicks <= 0 && this.playerVulnerable && this.hostile) {
         if (var13 > 4.0) {
            this.yaw = (float)Math.atan2(var9, -var11);
            this.vx = this.vx + (Math.sin(this.yaw) * this.moveSpeed - this.vx) * 0.25;
            this.vz = this.vz + (-Math.cos(this.yaw) * this.moveSpeed - this.vz) * 0.25;
         }
      } else if (--this.wanderCd <= 0) {
         this.wanderCd = 60 + (int)(Math.random() * 100.0);
         this.wanderYaw = Math.random() * Math.PI * 2.0;
      } else {
         this.vx = this.vx + (Math.sin(this.wanderYaw) * this.moveSpeed * 0.3 - this.vx) * 0.08;
         this.vz = this.vz + (-Math.cos(this.wanderYaw) * this.moveSpeed * 0.3 - this.vz) * 0.08;
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      this.move(var1);
   }

   /** conduit_eel: stays in water (2x speed), swims a lazy spline toward the
    * player, and discharges arc damage (+shock) into anything sharing its pool. */
   private void tickEel(World var1, double var2, double var4, double var6, double var9, double var11, double var13) {
      boolean var15 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.3), (int)Math.floor(this.z)) == 9;
      this.wanderT += 0.11;
      float var16 = var15 ? 2.0F : 0.35F;
      if (this.staggerTicks <= 0 && this.playerVulnerable && var13 > 6.25) {
         this.yaw = (float)Math.atan2(var9, -var11);
      }

      double var17 = Math.sin(this.yaw) * this.moveSpeed * var16 + Math.sin(this.wanderT * 1.7) * 0.03;
      double var19 = -Math.cos(this.yaw) * this.moveSpeed * var16 + Math.cos(this.wanderT * 1.3) * 0.03;
      this.vx += (var17 - this.vx) * 0.2;
      this.vz += (var19 - this.vz) * 0.2;
      if (var15) {
         this.vy += (Math.sin(this.wanderT) * 0.035 - this.vy) * 0.2;
      } else {
         this.vy = Math.max(this.vy - 0.08, -3.0);
      }

      this.move(var1);
      if (this.arcCd <= 0 && var15 && var13 < 16.0 && var1.getBlock((int)Math.floor(var2), (int)Math.floor(var4 + 0.3), (int)Math.floor(var6)) == 9) {
         this.arcCd = 60;
         this.attackCd = 16;
         this.pendingArc = 5.0F;
      }
   }

   /** rusted_scuttler: hunts the nearest severable surface cable (relay pylon,
    * conduit trim - the buried conduit backbone is chew-immune by law) and
    * gnaws through it - a live threat to the player grid. */
   private void tickScuttler(World var1, double var2, double var6, double var9, double var11, double var13) {
      if (this.chewX != Integer.MIN_VALUE) {
         this.vx *= 0.6;
         this.vz *= 0.6;
         if (--this.chewTicks <= 0) {
            int var15 = this.chewX;
            int var16 = this.chewY;
            int var17 = this.chewZ;
            this.chewX = Integer.MIN_VALUE;
            int var18 = var1.getBlock(var15, var16, var17);
            if (var18 != 0 && !bf.world.ElectricalSystem.chewImmune(var18)) {
               var1.setBlock(var15, var16, var17, 0, true);
               this.gnawCd = 200;
            }
         }
      } else if (--this.gnawCd <= 0) {
         int[] var15 = findCable(var1, (int)Math.floor(this.x), (int)Math.floor(this.y), (int)Math.floor(this.z), 14);
         if (var15 != null) {
            this.chewX = var15[0];
            this.chewY = var15[1];
            this.chewZ = var15[2];
            this.chewTicks = 30;
            this.yaw = (float)Math.atan2(var15[0] + 0.5 - this.x, -(var15[2] + 0.5 - this.z));
         }
      } else if (this.staggerTicks <= 0 && this.playerVulnerable && var13 < 64.0 && var13 > 4.0) {
         this.yaw = (float)Math.atan2(var9, -var11);
         this.vx = this.vx + (Math.sin(this.yaw) * this.moveSpeed - this.vx) * 0.25;
         this.vz = this.vz + (-Math.cos(this.yaw) * this.moveSpeed - this.vz) * 0.25;
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      this.move(var1);
   }

   /** loom_knight: a duelist - closes to 4 m, raises a parry guard for 40 ticks
   * every ~3 s, and punishes the guard-break window with heavy counters. */
   private void tickKnight(World var1, double var2, double var6, double var9, double var11, double var13) {
      if (this.staggerTicks <= 0 && this.playerVulnerable) {
         if (var13 > 16.0) {
            this.yaw = (float)Math.atan2(var9, -var11);
            this.vx = this.vx + (Math.sin(this.yaw) * this.moveSpeed - this.vx) * 0.22;
            this.vz = this.vz + (-Math.cos(this.yaw) * this.moveSpeed - this.vz) * 0.22;
         } else if (var13 < 9.0) {
            this.vx *= 0.8;
            this.vz *= 0.8;
            this.yaw = (float)Math.atan2(var9, -var11);
         }

         if (--this.wanderCd <= 0) {
            this.wanderCd = 60;
            this.guardCd = 40;
         }
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      this.move(var1);
   }

   /** moss_stag: shy grazer that bolts 15 s BEFORE the gloom tide (the earliest
    * warning in the game - use it as your tide clock). */
   private void tickStag(World var1, double var9, double var11, double var13) {
      boolean var5 = var1.nightDebt != null && var1.nightDebt.tidePhase == 1 && var1.nightDebt.tideRemaining <= 300;
      if (var5) {
         this.fleeTicks = 200;
      }

      if (this.fleeTicks > 0) {
         this.fleeTicks--;
         this.yaw = (float)Math.atan2(-var9, var11);
         this.vx = this.vx + (Math.sin(this.yaw) * this.moveSpeed * 1.8 - this.vx) * 0.2;
         this.vz = this.vz + (-Math.cos(this.yaw) * this.moveSpeed * 1.8 - this.vz) * 0.2;
      } else if (var13 < 36.0) {
         this.yaw = (float)Math.atan2(-var9, var11);
         this.vx = this.vx + (Math.sin(this.yaw) * this.moveSpeed * 1.4 - this.vx) * 0.15;
         this.vz = this.vz + (-Math.cos(this.yaw) * this.moveSpeed * 1.4 - this.vz) * 0.15;
      } else if (--this.wanderCd <= 0) {
         this.wanderCd = 100 + (int)(Math.random() * 140.0);
         this.wanderYaw = Math.random() * Math.PI * 2.0;
      } else {
         this.vx = this.vx + (Math.sin(this.wanderYaw) * this.moveSpeed * 0.3 - this.vx) * 0.06;
         this.vz = this.vz + (-Math.cos(this.wanderYaw) * this.moveSpeed * 0.3 - this.vz) * 0.06;
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      this.move(var1);
   }

   /** lantern_ray: drifts a slow circuit and carries a light-6 safe zone - the
    * Gloom and its spawns cannot take root near it. */
   private void tickRay(World var1, double var9, double var11, double var13) {
      this.wanderT += 0.05;
      if (var13 < 16.0) {
         this.yaw = (float)Math.atan2(-var9, var11);
      } else if (--this.wanderCd <= 0) {
         this.wanderCd = 160;
         this.wanderYaw = Math.random() * Math.PI * 2.0;
      }

      double var15 = Math.sin(this.wanderYaw) * this.moveSpeed + Math.sin(this.wanderT) * 0.05;
      double var17 = -Math.cos(this.wanderYaw) * this.moveSpeed + Math.cos(this.wanderT * 0.8) * 0.05;
      this.vx += (var15 - this.vx) * 0.1;
      this.vz += (var17 - this.vz) * 0.1;
      if (var13 < 16.0) {
         this.vx += Math.sin(this.yaw) * 0.02;
         this.vz += -Math.cos(this.yaw) * 0.02;
      }

      int var19 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.2), (int)Math.floor(this.z));
      if (var19 == 9) {
         this.vy += (0.05 - this.vy) * 0.2;
      } else {
         this.vy = Math.max(this.vy - 0.04, -0.6);
      }

      this.move(var1);
   }

   /** cloud_glider: rides the S4 thermals - holds ~6 m above the terrain on a
    * wide sinusoidal soar, never lands, never fights. */
   private void tickGlider(World var1, double var9, double var11, double var13) {
      this.wanderT += 0.045;
      this.glidePhase += 0.045;
      double var15 = this.moveSpeed * 1.4;
      double var17 = Math.sin(this.wanderT * 0.6) * var15;
      double var19 = Math.cos(this.wanderT * 0.45) * var15;
      this.vx += (var17 - this.vx) * 0.06;
      this.vz += (var19 - this.vz) * 0.06;
      double var21 = Math.sin(this.glidePhase) * 1.2;
      double var23 = this.targetAltitude(var1) + var21 - this.y;
      this.vy += (var23 * 0.06 - this.vy) * 0.08;
      Physics.MoveResult var25 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var25.x;
      this.y = var25.y;
      this.z = var25.z;
      this.onGround = false;
      if (this.y < -4.0) {
         this.dead = true;
      }
   }

   private double targetAltitude(World var1) {
      int var2 = (int)Math.floor(this.x);
      int var3 = (int)Math.floor(this.z);

      for (int var4 = (int)Math.min(250.0, this.y + 30.0); var4 > 4; var4--) {
         if (var1.getBlock(var2, var4, var3) != 0) {
            return var4 + 6.0;
         }
      }

      return this.y;
   }

   private void move(World var1) {
      Physics.MoveResult var3 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var3.x;
      this.y = var3.y;
      this.z = var3.z;
      if (var3.hitX) {
         this.vx = 0.0;
      }

      if (var3.hitZ) {
         this.vz = 0.0;
      }

      if (var3.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var3.onGround;
      // v5.8 UNSTICK: self-heal embedded spawns (rate-limited by (age & 7))
      this.unstickTick(var1);
      if (this.onGround && this.staggerTicks <= 0) {
         int var4 = var1.getBlock((int)Math.floor(this.x + Math.sin(this.yaw) * 0.7), (int)Math.floor(this.y), (int)Math.floor(this.z - Math.cos(this.yaw) * 0.7));
         if (var4 != 0 && var4 != 9) {
            this.vy = 0.24;
         }
      }
   }

   private void worldPhysics() {
      if (this.world != null) {
         this.move(this.world);
      }
   }

   public static int[] findCable(World var0, int var1, int var2, int var3, int var4) {
      for (int var5 = 2; var5 <= var4; var5 += 2) {
         for (int var6 = -var5; var6 <= var5; var6 += Math.max(1, var5 / 2)) {
            for (int var7 = -var5; var7 <= var5; var7 += Math.max(1, var5 / 2)) {
               for (int var8 = -3; var8 <= 3; var8++) {
                  int var9 = var0.getBlock(var1 + var6, var2 + var8, var3 + var7);
                  if (var9 != 0 && !bf.world.ElectricalSystem.chewImmune(var9) && (var9 == 119 || var9 == 140)) {
                     return new int[]{var1 + var6, var2 + var8, var3 + var7};
                  }
               }
            }
         }
      }

      return null;
   }

   /** queued arc damage (resolved by MobManager against the player) */
   public float pendingArc;

   @Override
   protected String primaryClip() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      return switch (this.spawnId) {
         case "conduit_eel" -> this.arcCd > 40 ? "bite_charge" : (var1 ? "run" : "idle");
         case "loom_knight", "prism_wraith" -> this.hurtFlash > 8
            ? "hit"
            : (this.guardCd > 0 || this.attackCd > 16 ? "slash_attack" : (var1 ? "walk" : "idle"));
         default -> this.hurtFlash > 8 ? "hit" : (var1 ? "run" : "idle");
      };
   }
}
