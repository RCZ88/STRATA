package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class ValkorIronColossus extends BoxmodelMob {
   /** V5.9: foundry defeat key when this canon Valkor rises at a Cold-Forge
    * foundry center (registered by Main's bossDeathHook). */
   public long foundryKey = -1L;
   /** v5.8 SIZE FIX: valkor_boss.json is authored at its intended 14 m height.
   * The old 0.55 was a fudge on top of a DOUBLE scale bug (render used to
   * multiply worldScale AGAIN -> 16.3 m tall visual). Render scale 1.0 = the
   * authored size; worldScale keeps the 8.4x14 collision box proportional. */
   public static final float RENDER_SCALE = 1.0F;
   public int attackState;
   private int attackT;
   public boolean attackLanded;

   public ValkorIronColossus(double var1, double var3, double var5, Rng var7) {
      super(Mob.Kind.VALKOR_IRON_COLOSSUS, var1, var3, var5, var7);
      // STRATA 1.0 PHASE 6: 8 coolant pipes (drum weakpoints)
      BossSubPart.attach(this, "valkor_iron_colossus");
   }

   @Override
   public String modelKey() {
      // v5.7: dedicated 20-bone Valkor boss rig (was: valkor_iron_colossus)
      return "valkor_boss";
   }

   @Override
   public float renderScale() {
      return 1.0F;
   }

   @Override
   public float worldScale() {
      return 2.1212F;
   }

   @Override
   public float emisMult() {
      return this.attackState > 0 ? 3.2F : 1.4F;
   }

   public boolean enraged() {
      return this.health <= this.maxHealth * 0.5F;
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
         if (var13 < 10.240000000000002) {
            this.attackState = 1;
            this.attackT = 12;
            this.attackCd = this.enraged() ? 24 : 40;
            // R18 W3: his OWN voice at the windup (was silent)
            this.queueCue("boss_roar_valkor", 1.0F);
         } else if (var13 < 144.0) {
            this.attackState = 2;
            this.attackT = 20;
            this.attackCd = this.enraged() ? 34 : 60;
            this.queueCue("telegraph_hum", 0.9F);
         }

         this.attackLanded = false;
      }

      if (this.staggerTicks <= 0 && this.attackT <= 0 && var13 > 5.76) {
         this.yaw = (float)Math.atan2(var9, -var11);
         this.vx = this.vx + (Math.sin((double)this.yaw) * (double)this.moveSpeed - this.vx) * 0.12;
         this.vz = this.vz + (-Math.cos((double)this.yaw) * (double)this.moveSpeed - this.vz) * 0.12;
      } else {
         this.vx *= 0.85;
         this.vz *= 0.85;
      }

      boolean var15 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.3), (int)Math.floor(this.z)) == 75;
      if (!var15) {
         this.vy = Math.max(this.vy - 0.08, -3.6);
      } else {
         this.vy = Math.max(this.vy, 0.03);
         this.vx *= 0.9;
         this.vz *= 0.9;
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
         this.walkAnim += var17 * 3.5;
      }

      if (this.y < -4.0) {
         this.dead = true;
      }

      if (var9 * var9 + var11 * var11 > 16900.0) {
         this.dead = true;
      }
   }

   public int sweepDamage() {
      return Math.round((float)this.damage);
   }

   public int pourDamage() {
      return Math.round((float)this.damage * 0.8F);
   }

   @Override
   protected String primaryClip() {
      if (this.attackState == 1 && this.attackT > 0) {
         // R18 W3: the windup holds the telegraph pose; the last stretch
         // plays the real gantry-slam ACTIVE clip (sfx+camera events ride it)
         return this.attackT > 5 ? "slam_telegraph" : "gantry_slam_active";
      } else if (this.attackState == 2 && this.attackT > 0) {
         return this.attackT > 8 ? "ingot_hurl" : "phase2_overdrive";
      } else if (this.staggerTicks > 0) {
         return "thermal_stun";
      } else {
         // the dedicated rig's locomotion clip doubles as idle (clipSpeed scales it)
         return "prowl_stride";
      }
   }

   @Override
   protected float clipSpeed() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      return var1 ? 0.9F : 0.3F;
   }
}
