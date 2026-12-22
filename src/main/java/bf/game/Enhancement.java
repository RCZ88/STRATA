package bf.game;

import java.util.random.RandomGenerator;

public final class Enhancement {
   public static final float WATTS_MIN = 150.0F;
   public static final float WATTS_T2 = 450.0F;
   public static final float WATTS_T3 = 1200.0F;
   public static final double SURGE_MULT = 2.5;
   public static final int SURGE_TICKS = 60;

   public static Enhancement.LatheTier tierFor(float var0) {
      if (var0 < 150.0F) {
         return Enhancement.LatheTier.LOCKED;
      } else if (var0 < 450.0F) {
         return Enhancement.LatheTier.LOW;
      } else {
         return var0 < 1200.0F ? Enhancement.LatheTier.MEDIUM : Enhancement.LatheTier.HIGH;
      }
   }

   public static int enhanceCap(Enhancement.LatheTier var0) {
      return switch (var0) {
         case LOCKED -> 0;
         case LOW -> 8;
         case MEDIUM -> 12;
         case HIGH -> 20;
      };
   }

   public static int pinCap(Enhancement.LatheTier var0) {
      return switch (var0) {
         case LOCKED, LOW -> 0;
         case MEDIUM -> 1;
         case HIGH -> 2;
      };
   }

   public static int slotsAt(int var0) {
      int var1 = 0;
      if (var0 >= 4) {
         var1++;
      }

      if (var0 >= 8) {
         var1++;
      }

      if (var0 >= 12) {
         var1++;
      }

      if (var0 >= 16) {
         var1++;
      }

      return var1;
   }

   public static String catalystFor(int var0) {
      if (var0 < 8) {
         return "coal";
      } else if (var0 < 12) {
         return "ferric_billet";
      } else {
         return var0 < 16 ? "cupric_billet" : "strata_core";
      }
   }

   public static float substatValue(ItemStack var0, Enhancement.Stat var1) {
      if (var0 == null) {
         return 0.0F;
      } else {
         float var2 = 0.0F;

         for (int var3 = 0; var3 < 4; var3++) {
            if (var0.subKind[var3] == var1.ordinal() + 1) {
               var2 += var0.subVal[var3];
            }
         }

         return var2;
      }
   }

   public static boolean pinned(ItemStack var0, int var1) {
      return var0 != null && var1 >= 0 && var1 < 4 && (var0.pins & 1 << var1) != 0;
   }

   public static Enhancement.OpResult enhance(ItemStack var0, Enhancement.LatheTier var1, boolean var2, RandomGenerator var3) {
      if (var0 == null || var0.itemId <= 0) {
         return new Enhancement.OpResult(false, "NO WEAPON", 0);
      } else if (var1 == Enhancement.LatheTier.LOCKED) {
         return new Enhancement.OpResult(false, "NO GRID CURRENT - WIRE TO GENERATOR", var0.enhLevel);
      } else {
         int var4 = enhanceCap(var1);
         if (var0.enhLevel >= var4) {
            return var0.enhLevel >= 20
               ? new Enhancement.OpResult(false, "MAX +20 CALIBRATION", 20)
               : new Enhancement.OpResult(
                  false, "GRID TOO WEAK FOR +" + (var0.enhLevel + 1) + " (NEEDS " + (var0.enhLevel >= 12 ? 1200.0F : 450.0F) + " W GRID)", var0.enhLevel
               );
         } else if (!var2) {
            return new Enhancement.OpResult(false, "NEEDS CATALYST: " + catalystFor(var0.enhLevel).toUpperCase(), var0.enhLevel);
         } else {
            var0.enhLevel++;
            int var5 = slotsAt(var0.enhLevel);
            if (var5 > 0 && var5 <= 4) {
               int var6 = var5 - 1;
               if (var0.subKind[var6] == 0) {
                  rollSlot(var0, var6, 0.7F, null, var3);
               }
            }

            return new Enhancement.OpResult(true, null, var0.enhLevel);
         }
      }
   }

   static void rollSlot(ItemStack var0, int var1, float var2, Integer var3, RandomGenerator var4) {
      Enhancement.Stat var6 = var3 != null ? Enhancement.Stat.values()[Math.min(var3, 7)] : null;
      if (var6 == null) {
         boolean[] var7 = new boolean[Enhancement.Stat.values().length];

         for (int var8 = 0; var8 < 4; var8++) {
            if (var0.subKind[var8] > 0) {
               var7[var0.subKind[var8] - 1] = true;
            }
         }

         int var11 = 0;

         do {
            var6 = Enhancement.Stat.values()[var4.nextInt(Enhancement.Stat.values().length)];
         } while (var7[var6.ordinal()] && ++var11 < 32);
      }

      double var9 = (double)var2 + (1.0 - (double)var2) * var4.nextDouble();
      var9 = (double)Math.round(var9 * 10.0) / 10.0;
      if (var9 < (double)var2) {
         var9 = (double)var2;
      }

      if (var9 > 1.0) {
         var9 = 1.0;
      }

      var0.subKind[var1] = var6.ordinal() + 1;
      var0.subVal[var1] = var6.min + (var6.max - var6.min) * (float)var9;
   }

   public static ItemStack reforge(ItemStack var0, Enhancement.LatheTier var1, Integer var2, float var3, RandomGenerator var4) {
      if (var0 != null && var0.itemId > 0) {
         ItemStack var5 = var0.copyGear();
         int var6 = Math.min(slotsAt(var0.enhLevel), 4);
         boolean var7 = var0.pity >= 9;

         for (int var8 = 0; var8 < var6; var8++) {
            if (!pinned(var0, var8)) {
               if (var7) {
                  Enhancement.Stat var9 = var2 != null
                     ? Enhancement.Stat.values()[Math.min(var2, 7)]
                     : Enhancement.Stat.values()[var0.subKind[var8] > 0 ? var0.subKind[var8] - 1 : var4.nextInt(8)];
                  var0.subKind[var8] = var9.ordinal() + 1;
                  var0.subVal[var8] = var9.max;
               } else {
                  rollSlot(var0, var8, var3, var2, var4);
               }
            }
         }

         var0.pity = var7 ? 0 : (var0.pity + 1) % 10;
         return var5;
      } else {
         return null;
      }
   }

   public static void revert(ItemStack var0, ItemStack var1) {
      if (var0 != null && var1 != null) {
         var0.subKind[0] = var1.subKind[0];
         var0.subKind[1] = var1.subKind[1];
         var0.subKind[2] = var1.subKind[2];
         var0.subKind[3] = var1.subKind[3];
         System.arraycopy(var1.subVal, 0, var0.subVal, 0, 4);
         var0.pity = var1.pity;
      }
   }

   /** v5.9.1 PHASE 2: the arc calibration lathe's canon FORGE SURGE - while a
    * forge runs the lathe draws 60 kW on top of its 240 W base for the canon
    * 60-tick hold (ElectricalSystem.requestSurge). */
   public static final float LATHE_FORGE_SURGE_W = 60000.0F;

   /** Requests the 60 kW forge surge on the grid. Returns false (and trips the
    * breaker) when the grid cannot take the surge - the caller refuses the forge. */
   public static boolean forgeSurge(bf.world.ElectricalSystem var0) {
      return var0 == null || var0.requestSurge(LATHE_FORGE_SURGE_W);
   }

   public static boolean surge(float var0, float var1, Enhancement.GridTrip var2) {
      float var3 = (float)((double)var0 * 2.5);
      if (var1 < var3) {
         if (var2 != null) {
            var2.trip();
         }

         return false;
      } else {
         return true;
      }
   }

   private Enhancement() {
   }

   public interface GridTrip {
      void trip();
   }

   public static enum LatheTier {
      LOCKED,
      LOW,
      MEDIUM,
      HIGH;
   }

   public static final class OpResult {
      public final boolean ok;
      public final String reason;
      public final int level;

      OpResult(boolean var1, String var2, int var3) {
         this.ok = var1;
         this.reason = var2;
         this.level = var3;
      }
   }

   public static enum Stat {
      CRIT_RATE(0.027F, 0.039F, "Crit Rate"),
      CRIT_DMG(0.054F, 0.078F, "Crit Damage"),
      POISE_BREAK(0.042F, 0.06F, "Poise Break"),
      ATTACK_SPEED(0.025F, 0.036F, "Attack Speed"),
      CONDUCTIVE(0.045F, 0.065F, "Conductive"),
      ARMOR_SHRED(0.035F, 0.05F, "Armor Shred"),
      BATTERY_GAIN(0.04F, 0.06F, "Battery Gain"),
      STAMINA_EFF(0.03F, 0.045F, "Stamina Efficiency");

      public final float min;
      public final float max;
      public final String label;

      private Stat(float nullxx, float nullxxx, String nullxxxx) {
         this.min = nullxx;
         this.max = nullxxx;
         this.label = nullxxxx;
      }
   }
}
