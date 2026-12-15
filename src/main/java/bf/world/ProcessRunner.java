package bf.world;

import bf.game.Blocks;

/**
 * v5.9.1 PHASE 1 - PROCESS RUNNER.
 *
 * The per-tick recipe loop for every machine entity. ZERO-ALLOCATION contract:
 * every method is static, takes primitives/object refs it is handed, and never
 * allocates (no iterators, no boxing, no string builds on the steady path).
 *
 * Canon behaviors:
 *  - CRUSHERS (jaw crusher 195 / legacy 120) yield 2x dust per recipe cycle.
 *  - BLAST FURNACES (196 / legacy 121+135) run 20..1400 C; crossing 1400 C
 *    slams an overheat shutdown that cools the furnace before it restarts.
 *  - ARC machines (arc calibration lathe 198 and arc-brazed rigs) trip a
 *    60-tick overload shutdown when their grid cell surges.
 *  - Overclock (25..200%) scales progress; tiers (Mk I..IV) multiply it.
 */
public final class ProcessRunner {
   public static final double FURNACE_TEMP_MIN = 20.0;
   public static final double FURNACE_TEMP_MAX = 1400.0;
   public static final int ARC_OVERLOAD_TICKS = 60;
   public static final int FURNACE_OVERHEAT_TICKS = 1200;
   private static final String CRUSHER_CANON = "mach_jaw_crusher";
   private static final String CRUSHER_LEGACY = "ore_crusher";
   private static final String FURNACE_CANON = "mach_blast_furnace";
   private static final String FURNACE_LEGACY = "blast_furnace";
   private static final String SMELTER_LEGACY = "thermal_smelter";

   public static boolean isCrusher(String var0) {
      return CRUSHER_CANON.equals(var0) || CRUSHER_LEGACY.equals(var0);
   }

   public static boolean isFurnace(String var0) {
      return FURNACE_CANON.equals(var0) || FURNACE_LEGACY.equals(var0) || SMELTER_LEGACY.equals(var0);
   }

   public static boolean isArc(int var0) {
      return var0 == 198 || var0 == 132;
   }

   /** One steady-state tick for one machine. Returns the number of completed
    * recipe cycles this tick (0 or 1). Allocates nothing. */
   public static int advance(MachineEntity var0, ElectricalSystem.MachineState var1, int var2) {
      var0.tickCold();
      float var3 = var0.rateMul();
      boolean var4 = var3 > 0.0F;
      // FURNACE THERMALS: the 20..1400 C window runs whether or not a recipe
      // is active - crossing 1400 C slams the overheat shutdown.
      if (isFurnace(var0.key)) {
         if (var4) {
            var0.tempC = furnaceTempStep(var0.tempC, true, var0.overclockPct);
            if (var0.tempC >= FURNACE_TEMP_MAX) {
               var0.tempC = FURNACE_TEMP_MAX;
               var0.overheatTicks = FURNACE_OVERHEAT_TICKS;
               if (var1 != null) {
                  var1.active = null;
                  var1.progress = 0;
               }

               return 0;
            }
         } else {
            var0.tempC = Math.max(FURNACE_TEMP_MIN, var0.tempC - 0.5);
         }
      }

      // ARC OVERLOAD: a power-14+ surge on an arc machine trips the canon
      // 60-tick shutdown - even between recipes.
      if (isArc(var0.blockId) && var4 && var2 >= 14) {
         var0.overloadTicks = ARC_OVERLOAD_TICKS;
         if (var1 != null) {
            var1.active = null;
            var1.progress = 0;
         }

         return 0;
      }

      if (var1 == null || !var4 || var1.active == null) {
         return 0;
      } else {
         // Integer step (progress is an int buffer): += float would truncate
         // the fraction away EVERY tick (1.75 -> 1). Round the scaled rate
         // instead - identical pacing to the pre-Phase-1 loop at OC 100.
         int var5 = Math.max(1, Math.round((float)var2 / 8.0F * var3));
         var1.progress += var5;
         if (var1.progress >= var1.active.ticks) {
            // machines.json already encodes the canon crusher 2x dust in the
            // recipe's outCount - no extra doubling here.
            var1.outKey = var1.active.outKey;
            var1.outCount += var1.active.outCount;
            var1.inCount -= var1.active.inCount;
            if (var1.inCount <= 0) {
               var1.inKey = "";
            }

            var1.active = null;
            var1.progress = 0;
            return 1;
         } else {
            return 0;
         }
      }
   }

   /** Furnace thermal model: powered heats toward 1400 C (faster overclocked),
    * unpowered cools toward 20 C. Pure function - no allocation. */
   public static double furnaceTempStep(double var0, boolean var2, int var3) {
      if (var2) {
         double var4 = 0.6 + (double)Math.max(25, Math.min(200, var3)) * 0.006;
         return Math.min(FURNACE_TEMP_MAX, var0 + var4);
      } else {
         return Math.max(FURNACE_TEMP_MIN, var0 - 0.5);
      }
   }

   /** The canon 20..1400 C window as a fraction for UI heat bars. */
   public static float furnaceHeatFraction(MachineEntity var0) {
      return (float)Math.clamp((var0.tempC - FURNACE_TEMP_MIN) / (FURNACE_TEMP_MAX - FURNACE_TEMP_MIN), 0.0, 1.0);
   }

   private ProcessRunner() {
   }
}
