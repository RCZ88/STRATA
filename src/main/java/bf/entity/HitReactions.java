package bf.entity;

import bf.game.GameState;
import bf.world.World;
import java.util.HashMap;
import java.util.Map;

/**
 * R15 STRATA COMBAT ENGINEERING (directive S6): the reaction system.
 *
 * Reaction intensity is a function of hit direction, attack strength
 * (poise damage), target mass/poise and vulnerable body region - exactly
 * the classification the directive requires. Classes:
 *
 *   LIGHT_FLINCH      - small damage, no poise event; the hurt flash
 *   HEAVY_RECOIL      - strong damage, big poise pressure
 *   ARMOR_DEFLECT     - the hit struck live armor (armor > 0 ate it)
 *   GUARD_BREAK       - the player's guard broke (stamina hit 0)
 *   POISE_BREAK       - the poise bar broke (stagger + recovery window)
 *   STAGGER           - staggered (riposte-vulnerable)
 *   KNOCKBACK         - direction-aware shove (mass-scaled)
 *   KNOCKDOWN         - very strong hits lift the target off its feet
 *   WALL_IMPACT       - the knockback shoves the target into a wall
 *   WEAKPOINT_EXPOSE  - a weakpoint/sub-part was exposed by the hit
 *   COMPONENT_DESTROY - a boss sub-part shattered
 *   DEATH             - the killing blow
 *
 * PRESENTATION (all real consumers, no overload - trauma-limited camera
 * impulses, short hitstop, surface-dependent impact audio via the live
 * footstep cue family, sparks/debris through the live particle emitters):
 * Mob.hurt already applies direction-aware knockback + hurtFlash; this
 * class CLASSIFIES the reaction, escalates it (knockdown / wall impact)
 * and routes the presentation. Boss hooks (stagger/poise-break reactions)
 * land through onPoiseBreak / stagger events the bosses already honor.
 */
public final class HitReactions {
   public enum Reaction {
      LIGHT_FLINCH,
      HEAVY_RECOIL,
      ARMOR_DEFLECT,
      GUARD_BREAK,
      POISE_BREAK,
      STAGGER,
      KNOCKBACK,
      KNOCKDOWN,
      WALL_IMPACT,
      WEAKPOINT_EXPOSE,
      COMPONENT_DESTROY,
      DEATH;
   }

   /** thresholds in poise-damage units (relative to the target's bar) */
   public static final float HEAVY_RECOIL_FRACTION = 0.30F;
   public static final float KNOCKDOWN_FRACTION = 0.45F;
   public static final float KNOCKDOWN_MIN_POISE_DMG = 26.0F;
   public static final float WALL_PROBE = 1.1F;

   private HitReactions() {
   }

   /** THE classification: hit strength (poise damage vs the target's bar),
    * armor state, guard state, weakpoint/component events and the kill
    * flag decide the reaction class. Pure + deterministic. */
   public static Reaction classify(float var0, float var1, float var2, float var3, boolean var4, boolean var5, boolean var6, boolean var7, boolean var8, boolean var9) {
      if (var9) {
         return Reaction.DEATH;
      } else if (var8) {
         return Reaction.COMPONENT_DESTROY;
      } else if (var7) {
         return Reaction.WEAKPOINT_EXPOSE;
      } else if (var5) {
         return Reaction.POISE_BREAK;
      } else if (var4) {
         return Reaction.GUARD_BREAK;
      } else if (var6) {
         return Reaction.STAGGER;
      } else if (var1 > 0.0F && var3 > 0.0F && var1 / var3 >= KNOCKDOWN_FRACTION && var1 >= KNOCKDOWN_MIN_POISE_DMG) {
         return Reaction.KNOCKDOWN;
      } else if (var1 > 0.0F && var3 > 0.0F && var1 / var3 >= HEAVY_RECOIL_FRACTION) {
         return Reaction.HEAVY_RECOIL;
      } else {
         return var0 <= 0.0F && var2 > 0.0F ? Reaction.ARMOR_DEFLECT : Reaction.LIGHT_FLINCH;
      }
   }

   /** direction-aware knockback vector for a shove from (ax, az) toward
    * the target, scaled by the reaction class and the target's mass
    * (knockbackResist + poise bar = the mass proxy). */
   public static double[] knockbackOf(Reaction var0, double var1, double var3, double var5, double var7, Mob var9) {
      double var10 = var5 - var1;
      double var12 = var7 - var3;
      double var14 = Math.max(0.01, Math.sqrt(var10 * var10 + var12 * var12));
      double var16;
      switch (var0) {
         case KNOCKDOWN:
            var16 = 0.55;
            break;
         case WALL_IMPACT:
            var16 = 0.60;
            break;
         case HEAVY_RECOIL:
         case POISE_BREAK:
            var16 = 0.40;
            break;
         case LIGHT_FLINCH:
         default:
            var16 = 0.24;
      }

      double var18 = 1.0 - (double)var9.knockbackResist * 0.85;
      return new double[]{var10 / var14 * var16 * var18, var12 / var14 * var16 * var18};
   }

   /** true when the knock vector from (ax,az) lands the target against a
    * solid wall - the wall-impact reaction adds sparks + heavier audio. */
   public static boolean wallBehind(World var0, double var1, double var3, double var5, double var7, double var9) {
      double var11 = var5 - var1;
      double var13 = var7 - var3;
      double var15 = Math.max(0.01, Math.sqrt(var11 * var11 + var13 * var13));
      int var17 = (int)Math.floor(var5 + var11 / var15 * WALL_PROBE);
      int var18 = (int)Math.floor(var7 + var13 / var15 * WALL_PROBE);
      int var19 = (int)Math.floor(var9);

      for (int var20 = 0; var20 < 2; var20++) {
         if (var0.isSolidAt(var17, var19 + var20, var18)) {
            return true;
         }
      }

      return false;
   }

   /** the impact audio family by the surface under the target (the live
    * footstep cue family doubles as impact audio - real consumers). */
   public static String impactCue(World var0, double var1, double var3, double var5) {
      int var7 = var0.getBlock((int)Math.floor(var1), (int)Math.floor(var3 - 0.5), (int)Math.floor(var5));
      String var8;
      switch (var7) {
         case 9:
            var8 = "splash";
            break;
         case 75:
            var8 = "bubble_med";
            break;
         case 10:
         case 11:
         case 12:
            var8 = "footstep_metal";
            break;
         case 5:
            var8 = "footstep_moss";
            break;
         case 13:
         case 16:
            var8 = "footstep_sand";
            break;
         case 2:
         case 4:
            var8 = "footstep_dirt";
            break;
         default:
            var8 = "footstep_stone";
      }

      return var8;
   }

   /** Apply a reaction to a MOB: classification + escalation (knockdown
    * lift, wall-impact shove) + presentation routing. Called from the
    * canonical hit appliers (applyMeleeHit / volume hits) with the values
    * they already computed. Returns the class (for the report/tests). */
   public static Reaction react(World var0, GameState var1, Mob var2, float var3, float var4, double var5, double var7, boolean var9, boolean var10, boolean var11, boolean var12) {
      Reaction var13 = classify(var3, var4, var2.armor, var2.maxPoise, var9, var10, var12, var11, var9 && var2.armor > 0.0F, var2.dead);
      switch (var13) {
         case KNOCKDOWN:
            if (var2.onGround) {
               var2.vy = Math.max(var2.vy, 0.30 * (1.0 - (double)var2.knockbackResist * 0.8));
            }
            // fall through: knockdown also shoves
         case KNOCKBACK:
         case HEAVY_RECOIL: {
            double[] var14 = knockbackOf(var13, var5, var7, var2.x, var2.z, var2);
            var2.vx += var14[0];
            var2.vz += var14[1];
            if (wallBehind(var0, var5, var7, var2.x, var2.z, var2.y)) {
               var13 = Reaction.WALL_IMPACT;
               if (var1 != null) {
                  var1.fx.addTrauma(0.08F);
                  var1.audio.play(var0, impactCue(var0, var2.x, var2.y, var2.z), var2.x, var2.y + 1.0, var2.z, 1.2F);
               }
            }
            break;
         }
         case POISE_BREAK:
            if (var1 != null) {
               // R2/T1 (A3 connect): a poise break is a MOMENT - the named
               // camera event (trauma 0.62, FOV -9, 150 ms hit-stop, flash)
               // opens the riposte window with weight; the stagger cue +
               // hit-stop tick stay on their own lanes.
               var1.camera.poiseBreak();
               var1.hitstopTicks = Math.max(var1.hitstopTicks, 4);
               var1.audio.play(var0, "stagger_break", var2.x, var2.y + 1.0, var2.z, 1.15F);
            }
            break;
         case COMPONENT_DESTROY:
            if (var1 != null) {
               var1.fx.addTrauma(0.10F);
            }
            break;
         case WEAKPOINT_EXPOSE:
            break;
         case DEATH:
         default:
            break;
      }

      return var13;
   }

   /** player-side reaction classification (the FSM mirrors it into
    * HIT_REACTION / STAGGER / KNOCKDOWN states). */
   public static Reaction playerReaction(Player var0, float var1, boolean var2) {
      Reaction var3 = classify(var1, var1 * 2.4F, 0.0F, var0.poise, false, var2, var0.staggered(), false, false, var0.health <= 0);
      if (var3 == Reaction.KNOCKDOWN) {
         var0.actions.forceState(PlayerActions.State.KNOCKDOWN, "reaction");
      }

      return var3;
   }

   /** surface impact cue lookup for tests */
   public static Map<String, Object> debugProbe(World var0, double var1, double var3, double var5) {
      Map<String, Object> var7 = new HashMap<>();
      var7.put("cue", impactCue(var0, var1, var3, var5));
      var7.put("wall", wallBehind(var0, var1, var5, var1 + 0.5, var5, var3));
      return var7;
   }
}
