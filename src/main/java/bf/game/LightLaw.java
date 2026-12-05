package bf.game;

import bf.entity.Mob;
import bf.world.World;

public final class LightLaw {
   public static final int BURN_LIGHT_THRESHOLD = 12;
   public static final double STAKE_AURA_RADIUS = 8.0;
   public static final float BURN_DAMAGE = 1.0F;
   public static final int BURN_PERIOD_TICKS = 20;
   public static final float LURKER_SHROUD = 3.0F;
   public static final float STALKER_SHROUD = 2.0F;

   private LightLaw() {
   }

   public static boolean burnZone(World var0, double var1, double var3, double var5) {
      int var7 = (int)Math.floor(var1);
      int var8 = (int)Math.floor(var3 + 0.8);
      int var9 = (int)Math.floor(var5);
      return var0.getBlk(var7, var8, var9) >= 12 ? true : stakeAura(var0, var1, var3, var5);
   }

   public static boolean stakeAura(World var0, double var1, double var3, double var5) {
      if (var0.electrical == null) {
         return false;
      } else {
         for (int[] var8 : var0.electrical.knownCells.values()) {
            if (var0.getBlock(var8[0], var8[1], var8[2]) == 164 && var0.electrical.isCellEnergized(var8[0], var8[1], var8[2])) {
               double var9 = (double)var8[0] + 0.5 - var1;
               double var11 = (double)var8[1] + 1.5 - var3;
               double var13 = (double)var8[2] + 0.5 - var5;
               if (var9 * var9 + var11 * var11 + var13 * var13 <= 64.0) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   public static void applyGloomBurn(World var0, Mob var1) {
      if (!var1.dead && var1.gloomTagged) {
         if (burnZone(var0, var1.x, var1.y, var1.z)) {
            if (!var1.armorStripped) {
               var1.armor = 0.0F;
               var1.armorStripped = true;
            }

            if (--var1.gloomBurnCd <= 0) {
               var1.gloomBurnCd = 20;
               var1.hurt(1.0, var1.x + 0.01, var1.z, 0.0);
               var1.hurtFlash = 8;
            }
         }
      }
   }

   public static void tag(Mob var0) {
      var0.gloomTagged = true;
      var0.armor = var0.kind == Mob.Kind.GLOOM_LURKER ? 3.0F : 2.0F;
   }
}
