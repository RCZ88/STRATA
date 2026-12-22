package bf.entity;

import bf.util.Rng;
import bf.world.World;

/** STRATA 1.0 Phase 5 story NPC. Non-hostile, unkillable (the player can hit
 * them for a flinch flash at most - griefing an NPC never breaks a campaign),
 * wanders a small circuit around its home anchor and looks at the player.
 * Rigs resolve through the DesignBridge fallback chain, so the four
 * TODO(bible) NPCs render their canon stand-ins until their rigs land. */
public class NpcEntity extends BoxmodelMob {
   public final String npcId;
   public final String displayName;
   private final String modelKey;
   private final float scale;
   public double homeX;
   public double homeY;
   public double homeZ;
   public int homeYaw;
   private int talkCd;
   private int wanderPause;

   public NpcEntity(String npcId, String displayName, String modelKey, float scale, double x, double y, double z, int yaw, Rng rng) {
      super(Mob.Kind.NPC, x, y, z, rng);
      this.npcId = npcId;
      this.displayName = displayName;
      this.modelKey = modelKey;
      this.scale = scale;
      this.homeX = x;
      this.homeY = y;
      this.homeZ = z;
      this.homeYaw = yaw;
      this.yaw = (float)Math.toRadians(yaw);
      this.pyaw = this.yaw;
   }

   @Override
   public String modelKey() {
      return this.modelKey;
   }

   @Override
   public float renderScale() {
      return this.scale;
   }

   @Override
   public void hurt(double var1, double var3, double var5) {
      this.hurt(var1, var3, var5, var1 * 1.6);
   }

   @Override
   public void hurt(double var1, double var3, double var5, double var7) {
      // story NPCs flinch but never die
      this.hurtFlash = 8;
   }

   public boolean talking() {
      return this.talkCd > 0;
   }

   public void markTalked() {
      this.talkCd = 40;
   }

   /** idle wander circuit around the home anchor; frozen when its chunk is out. */
   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      if (var1.chunkAt((int)Math.floor(this.x), (int)Math.floor(this.z)) == null) {
         return;
      }

      if (this.talkCd > 0) {
         this.talkCd--;
      }

      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      if (var13 < 100.0 && var13 > 2.25) {
         this.yaw = (float)Math.atan2(var9, -var11);
      }

      double var15 = this.x - this.homeX;
      double var17 = this.z - this.homeZ;
      double var19 = var15 * var15 + var17 * var17;
      if (var19 > 36.0) {
         this.yaw = (float)Math.atan2(-var15, var17);
         this.vx = this.vx + (Math.sin(this.yaw) * 0.04 - this.vx) * 0.15;
         this.vz = this.vz + (-Math.cos(this.yaw) * 0.04 - this.vz) * 0.15;
      } else if (this.wanderPause > 0) {
         this.wanderPause--;
         this.vx *= 0.8;
         this.vz *= 0.8;
      } else if (--this.wanderCd <= 0) {
         this.wanderCd = 120 + (int)(Math.random() * 200.0);
         if (Math.random() < 0.6) {
            this.wanderPause = 60 + (int)(Math.random() * 120.0);
         } else {
            this.wanderYaw = Math.random() * Math.PI * 2.0;
         }
      } else {
         this.vx = this.vx + (Math.sin(this.wanderYaw) * 0.03 - this.vx) * 0.06;
         this.vz = this.vz + (-Math.cos(this.wanderYaw) * 0.03 - this.vz) * 0.06;
      }

      this.vy = Math.max(this.vy - 0.08, -3.0);
      bf.phys.Physics.MoveResult var21 = bf.phys.Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
      this.x = var21.x;
      this.y = var21.y;
      this.z = var21.z;
      if (var21.hitX) {
         this.vx = 0.0;
      }

      if (var21.hitZ) {
         this.vz = 0.0;
      }

      if (var21.hitY) {
         this.vy = 0.0;
      }

      this.onGround = var21.onGround;
      double var22 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var22 > 0.005) {
         this.walkAnim += var22 * 6.0;
      }

      this.age++;
      this.alive = !this.dead;
      if (this.hurtFlash > 0) {
         this.hurtFlash--;
      }
   }

   @Override
   protected String primaryClip() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      if (this.hurtFlash > 4) {
         return "hit";
      } else if (this.talkCd > 20) {
         return "TALK_GESTURE";
      } else {
         return var1 ? "WALK" : "IDLE_BASE";
      }
   }
}
