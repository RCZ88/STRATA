package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

/** V5.9 CANON WILDLIFE (Content Bible v6.0 Part 1): ambient fauna that flees
 * the Gloom Tide - it despawns 10 s before the wave (MobManager drives the
 * flee window) and returns 30 s after the tide ends. The cinder beetle
 * (Stratum 2, 25 HP) is the shipped rig; TODO(bible): moss_stag (S1, 40 HP),
 * lantern_ray (S3, 35 HP, light 6) and cloud_glider (S4, 30 HP) rigs are
 * missing on disk. Rendered through the 12-LUT flat colors - zero PNG
 * textures (No-Mob-Texture Law). */
public final class Wildlife extends BoxmodelMob {
   private final String modelKey;

   public Wildlife(double var1, double var3, double var5, Rng var7) {
      this("wildlife_cinder_beetle", var1, var3, var5, var7);
   }

   public Wildlife(String var1, double var2, double var4, double var6, Rng var8) {
      super(Mob.Kind.WILDLIFE_CINDER_BEETLE, var2, var4, var6, var8);
      this.modelKey = var1;
   }

   @Override
   public String modelKey() {
      return this.modelKey;
   }

   @Override
   public float renderScale() {
      return 0.8F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      double var9 = this.x - var2;
      double var11 = this.z - var6;
      double var13 = var9 * var9 + var11 * var11;
      if (var13 < 25.0) {
         // shy: skitters away from anything that walks up on it
         double var15 = Math.max(0.01, Math.sqrt(var13));
         this.yaw = (float)Math.atan2(var9, -var11);
         this.vx = this.vx + (var9 / var15 * (double)this.moveSpeed * 1.6 - this.vx) * 0.2;
         this.vz = this.vz + (var11 / var15 * (double)this.moveSpeed * 1.6 - this.vz) * 0.2;
      } else if (--this.wanderCd <= 0) {
         this.wanderCd = 80 + (int)(Math.random() * 120.0);
         this.wanderYaw = Math.random() * Math.PI * 2;
      } else {
         this.vx = this.vx + (Math.sin(this.wanderYaw) * (double)this.moveSpeed * 0.35 - this.vx) * 0.08;
         this.vz = this.vz + (-Math.cos(this.wanderYaw) * (double)this.moveSpeed * 0.35 - this.vz) * 0.08;
      }

      this.vy = Math.max(this.vy - 0.08, -3.6);
      Physics.MoveResult var18 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var18.x;
      this.y = var18.y;
      this.z = var18.z;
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
      // v5.8 UNSTICK: self-heal embedded spawns (rate-limited by (age & 7))
      this.unstickTick(var1);
      double var16 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var16 > 0.005) {
         this.walkAnim += var16 * 6.0;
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

      if (this.y < -4.0) {
         this.dead = true;
      }
   }

   @Override
   protected String primaryClip() {
      return "";
   }

   @Override
   protected float clipSpeed() {
      return 0.0F;
   }
}
