package bf.entity;

import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

/** STRATA 1.0 Phase 6 elites. Data comes from the bosses.json elite entries:
 * FURNACE FOREMAN K9 (600 HP, the shipped foundry_furnace_lord rig), the
 * BATHYSPHERE WARDEN (450 HP, pressure-crab form at 1.25x) and the TWIN RELAY
 * WARDENS (2x 380 HP - when one dies the survivor spends a 10 s charge-up then
 * enrages: 1.5x speed and damage for the rest of the fight). */
public class EliteMob extends BoxmodelMob {
   public final String eliteId;
   private final String modelKey;
   private final float scale;
   /** shared twin circuit: when one twin dies, the survivor charges for 10 s
    * then enrages (1.5x speed/damage) for the rest of the fight */
   public static final class TwinLink {
      public EliteMob a;
      public EliteMob b;
      public EliteMob survivor;
      public int enrageTicks = -1;
      public boolean enraged;
   }

   public TwinLink twin;
   public boolean enraged;
   /** R18 W3: THE ELITE ATTACK MACHINE — before this round elites chased
    * but could NEVER attack (no windup, no damage, no sound). Mirrors the
    * anchor-boss contract: windup -> telegraph decal + own-voice roar ->
    * attackLanded (MobManager resolves damage through playerHit).
    *   state 1: the RANGED signature (mortar lob / pressure vent / beam pulse)
    *   state 2: the CLOSE signature (poker ram / chain-anchor sweep / linked lunge) */
   public int attackState;
   public int attackT;
   public boolean attackLanded;
   public boolean telegraphActive;

   public String decalAttackId() {
      return switch (this.eliteId) {
         case "furnace_foreman_k9" -> this.attackState == 1 ? "foreman_mortar_lob" : "foreman_poker_ram";
         case "bathysphere_warden" -> this.attackState == 1 ? "kiln_warden_vent_burst" : "warden_chain_anchor_sweep";
         default -> this.attackState == 1 ? "warden_beam_pulse" : "warden_linked_lunge";
      };
   }

   public double rangedReach() {
      return switch (this.eliteId) {
         case "furnace_foreman_k9" -> 6.0;
         case "bathysphere_warden" -> 4.5;
         default -> 10.0;
      };
   }

   public double closeReach() {
      return switch (this.eliteId) {
         case "furnace_foreman_k9" -> 4.0;
         case "bathysphere_warden" -> 4.5;
         default -> 5.0;
      };
   }

   public String eliteRoarCue() {
      return switch (this.eliteId) {
         case "furnace_foreman_k9" -> "foundry_furnace_lord_roar";
         case "bathysphere_warden" -> "boss_roar_ophir";
         default -> "boss_roar_solis";
      };
   }

   public String eliteCloseMsg() {
      return switch (this.eliteId) {
         case "furnace_foreman_k9" -> "Rammed by the Foreman's poker";
         case "bathysphere_warden" -> "Swept by the Warden's chain anchors";
         default -> "Pierced by the linked lunge";
      };
   }

   public String eliteRangedMsg() {
      return switch (this.eliteId) {
         case "furnace_foreman_k9" -> "Slagged by the Foreman's mortar lob";
         case "bathysphere_warden" -> "Pressure-vented by the Bathysphere Warden";
         default -> "Pulsed by the twin tether beam";
      };
   }

   public EliteMob(String eliteId, String modelKey, float scale, double x, double y, double z, Rng rng) {
      super(kindFor(eliteId), x, y, z, rng);
      this.eliteId = eliteId;
      this.modelKey = modelKey;
      this.scale = scale;
   }

   public static Mob.Kind kindFor(String var0) {
      return switch (var0) {
         case "furnace_foreman_k9" -> Mob.Kind.FURNACE_FOREMAN_K9;
         case "bathysphere_warden" -> Mob.Kind.BATHYSPHERE_WARDEN;
         default -> Mob.Kind.TWIN_RELAY_WARDEN;
      };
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
   public float emisMult() {
      return this.enraged ? 3.0F : 1.2F;
   }

   public float damageMult() {
      return this.enraged ? 1.5F : 1.0F;
   }

   @Override
   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.snapshotPose();
      if (this.twin != null && !this.twin.enraged) {
         if (this.twin.a != null && this.twin.a.dead && this.twin.enrageTicks < 0) {
            this.twin.survivor = this.twin.b;
            this.twin.enrageTicks = 200;
         }

         if (this.twin.b != null && this.twin.b.dead && this.twin.enrageTicks < 0) {
            this.twin.survivor = this.twin.a;
            this.twin.enrageTicks = 200;
         }

         if (this.twin.enrageTicks > 0 && --this.twin.enrageTicks == 0 && this.twin.survivor != null && !this.twin.survivor.dead) {
            this.twin.survivor.enraged = true;
            this.twin.enraged = true;
         }
      }

      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      float var15 = this.moveSpeed * (this.enraged ? 1.5F : 1.0F);

      // R18 W3: the bespoke windup/land machine (ranged first at its band,
      // close signature inside the melee ring). Enrage tightens cooldowns by 1/3.
      if (this.attackT > 0) {
         this.attackT--;
         this.telegraphActive = this.attackT > 4;
         if (this.attackT == 0) {
            this.attackLanded = true;
            this.telegraphActive = false;
         }
      } else if (this.staggerTicks <= 0 && this.attackCd <= 0 && var8) {
         double closeR = this.closeReach();
         double rangedR = this.rangedReach();
         int rageDiv = this.enraged ? 3 : 2;
         if (var13 < closeR * closeR) {
            this.attackState = 2;
            this.attackT = 10;
            this.attackCd = 26 * rageDiv / 2;
         } else if (var13 < rangedR * rangedR * 2.5) {
            this.attackState = 1;
            this.attackT = 16;
            this.attackCd = 36 * rageDiv / 2;
         }

         if (this.attackT > 0) {
            this.attackLanded = false;
            this.telegraphActive = true;
            this.queueCue(this.eliteRoarCue(), 0.9F);
         }
      }

      if (this.staggerTicks <= 0 && this.playerVulnerable) {
         if (var13 > 6.25) {
            this.yaw = (float)Math.atan2(var9, -var11);
            this.vx = this.vx + (Math.sin(this.yaw) * var15 - this.vx) * 0.2;
            this.vz = this.vz + (-Math.cos(this.yaw) * var15 - this.vz) * 0.2;
         } else {
            this.vx *= 0.85;
            this.vz *= 0.85;
         }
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
      // v5.8 UNSTICK: self-heal embedded spawns (rate-limited by (age & 7))
      this.unstickTick(var1);
      double var17 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var17 > 0.005) {
         this.walkAnim += var17 * 6.0;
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
   }

   @Override
   protected String primaryClip() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      if ("furnace_foreman_k9".equals(this.eliteId)) {
         if (this.hurtFlash > 8) {
            return "Hit_Flinch";
         } else if (this.staggerTicks > 0) {
            return "Overheat_Transition";
         } else if (this.attackT > 4) {
            return "Telegraph_Only";
         } else if (this.attackState == 1 && this.attackT > 0) {
            return "Attack_Molten_Chain_Whip";
         } else if (this.attackState == 2 && this.attackT > 0) {
            return "Attack_Jaw_Crusher_Clap";
         } else {
            return var1 ? "Move_Chase" : "Idle_Ambient";
         }
      } else if (this.attackT > 0) {
         // R18 W3: the fallback-rig elites get a legible windup (brace) then
         // their one attack clip instead of standing inert while armed.
         return this.attackT > 4 ? (var1 ? "walk" : "idle") : "slash_attack";
      } else {
         return this.hurtFlash > 8 ? "hit" : (var1 ? "walk" : "idle");
      }
   }
}
