package bf.game;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.gfx.Ui2D;
import bf.world.World;
import java.util.List;

public final class Combat {
   public static final double ARC_CHAIN_RADIUS = 4.0;
   public static final double ARC_CHAIN_SHARE = 0.5;
   public static final float STEAM_BURST_RADIUS = 2.5F;
   public static final float STEAM_BURST_DAMAGE = 8.0F;
   public static final int STEAM_STAGGER_TICKS = 50;
   public static final int BURNING_TICKS = 80;
   public static final float BURNING_DPS = 5.0F;
   public static final int SHOCKED_TICKS = 30;
   public static final int WET_TICKS = 160;
   public static final float OVERLOAD_CAPACITY_SHARE = 0.5F;
   public static final int OVERLOAD_SHUTDOWN_TICKS = 60;
   public static final float RIG_COST_PER_ELEMENTAL_HIT = 0.5F;
   public static final int STAGGER_TICKS = 50;
   public static final int STAGGER_TICKS_BOSS = 80;
   public static volatile Combat.Fx fx;

   public static boolean isMachine(Mob var0) {
      return switch (var0.kind) {
         case KILN_WARDEN, FERAL_AUTOMATON, IRON_COLOSSUS, VALKOR_IRON_COLOSSUS, SOLIS_ZERO -> true;
         default -> false;
      };
   }

   public static float[] color(Combat.Element var0) {
      return switch (var0) {
         case KINETIC -> new float[]{0.85F, 0.82F, 0.72F};
         case ARC -> Ui2D.CYAN;
         case THERMAL -> new float[]{1.0F, 0.45F, 0.15F};
         case LUMEN -> Ui2D.VOLTAGE;
      };
   }

   public static double applyElementalHit(World var0, MobManager var1, Mob var2, Combat.Element var3, double var4, double var6, long var8) {
      if (var2 != null && !var2.dead && var3 != null) {
         double var10 = 0.0;
         switch (var3) {
            case KINETIC:
               if (var2.shockedTicks > 0) {
                  var2.addPoise(var6 * 2.0);
               }
               break;
            case ARC:
               var2.shockedTicks = Math.max(var2.shockedTicks, 30);
               if (var2.wetTicks > 0 && var1 != null) {
                  for (Mob var15 : mobsInRadius(var1, var2.x, var2.y, var2.z, 4.0)) {
                     if (var15 != var2 && var15.wetTicks > 0 && !var15.dead) {
                        var15.hurt(var4 * 0.5, var2.x + 0.01, var2.z, var6 * 0.5);
                        var15.shockedTicks = Math.max(var15.shockedTicks, 30);
                        burst(var0, var15, Combat.Element.ARC);
                     }
                  }
               }

               if (isMachine(var2)) {
                  var2.overload = var2.overload + (float)Math.max(1.0, var6);
                  if (var2.overload >= var2.maxPoise * 0.5F && var2.overloadShutdownTicks <= 0) {
                     var2.overload = 0.0F;
                     var2.overloadShutdownTicks = 60;
                  }
               }
               break;
            case THERMAL:
               if (var2.wetTicks > 0 && var1 != null) {
                  var2.wetTicks = 0;

                  for (Mob var13 : mobsInRadius(var1, var2.x, var2.y, var2.z, 2.5)) {
                     if (!var13.dead) {
                        var13.hurt(8.0, var2.x + 0.01, var2.z, 0.0);
                        var13.staggerTicks = Math.max(var13.staggerTicks, 50);
                        burst(var0, var13, Combat.Element.THERMAL);
                     }
                  }
               } else {
                  var2.burningTicks = Math.max(var2.burningTicks, 80);
               }
               break;
            case LUMEN:
               if (var2.gloomTagged) {
                  var2.armor = 0.0F;
                  var2.armorStripped = true;
                  var10 = var4 * 0.5;
                  var2.hurt(var10, var2.x + 0.01, var2.z, 0.0);
                  // W4 LUMEN (engine round 2026-12): TARGET-SIDE DIMMED ON
                  // STRIP - the Lumen hit that strips the Gloom shroud also
                  // Dims the target for the canon 6.0 s (the "6 Lumen-s" of
                  // law L1; the same window the player-side grant uses), and
                  // tickStatuses burns it at 6 damage/s while it lasts.
                  var2.dimmedTicks = bf.entity.Combat.DIMMED_TICKS;
               }
         }

         burst(var0, var2, var3);
         return var10;
      } else {
         return 0.0;
      }
   }

   public static void tickStatuses(World var0, Mob var1) {
      if (!var1.dead) {
         boolean var2 = var0.getBlock((int)Math.floor(var1.x), (int)Math.floor(var1.y + 0.3), (int)Math.floor(var1.z)) == 9;
         if (var2) {
            var1.wetTicks = 160;
         } else if (var1.wetTicks > 0) {
            var1.wetTicks--;
         }

         if (var1.burningTicks > 0) {
            var1.burningTicks--;
            if (var1.wetTicks > 0) {
               var1.burningTicks = 0;
            } else {
               var1.health -= 0.25F;
               if (var1.health <= 0.0F) {
                  var1.dead = true;
                  var1.alive = false;
               }
            }
         }

         if (var1.shockedTicks > 0) {
            var1.shockedTicks--;
         }

         // W4 LUMEN: the Dimmed burn - 6 damage/s (0.3 health per sim tick
         // at 20 TPS) while the target-side Dimmed window lasts. Death
         // handling mirrors the burning block above.
         if (var1.dimmedTicks > 0) {
            var1.dimmedTicks--;
            var1.health -= bf.entity.Combat.DIMMED_BURN_PER_TICK;
            if (var1.health <= 0.0F) {
               var1.dead = true;
               var1.alive = false;
            }
         }

         if (var1.overloadShutdownTicks > 0) {
            var1.overloadShutdownTicks--;
         }
      }
   }

   public static boolean incapacitated(Mob var0) {
      return var0.staggerTicks > 0 || var0.shockedTicks > 0 || var0.overloadShutdownTicks > 0;
   }

   private static List<Mob> mobsInRadius(MobManager var0, double var1, double var3, double var5, double var7) {
      return var0.mobsInRadius(var1, var3, var5, var7);
   }

   private static void burst(World var0, Mob var1, Combat.Element var2) {
      Combat.Fx var3 = fx;
      if (var3 != null) {
         try {
            var3.burst(var0, var1.x, var1.y + 0.8, var1.z, var2);
         } catch (Throwable var5) {
         }
      }
   }

   private Combat() {
   }

   public static enum Element {
      KINETIC,
      ARC,
      THERMAL,
      LUMEN;
   }

   public interface Fx {
      void burst(World var1, double var2, double var4, double var6, Combat.Element var8);
   }
}
