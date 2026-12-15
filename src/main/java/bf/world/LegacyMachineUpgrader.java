package bf.world;

import bf.game.Blocks;

/**
 * v5.9.1 PHASE 1 - LEGACY MACHINE UPGRADER.
 *
 * Deterministic legacy-block -> canon-block alias map. On chunk load every
 * legacy machine that duplicates a canon machine (blocks 193-208) is swapped
 * to its canon ID AT MK I with its recipe buffers carried over - no duplicate
 * IDs are ever created (the 242-block registry law) and existing grids keep
 * solving because every canon target is itself a conductive source/consumer.
 */
public final class LegacyMachineUpgrader {
   /** Legacy block id -> canon block id. Deterministic, no invented IDs. */
   public static int canonFor(int var0) {
      return switch (var0) {
         case 118, 137, 150 -> Blocks.MACH_WATERWHEEL_GEN;
         case 120 -> Blocks.MACH_JAW_CRUSHER;
         case 121, 135 -> Blocks.MACH_BLAST_FURNACE;
         case 228 -> Blocks.MACH_HV_RELAY_TRANSFORMER;
         default -> 0;
      };
   }

   public static boolean isLegacyMachine(int var0) {
      return canonFor(var0) != 0;
   }

   /** Upgrade every legacy machine cell in the chunk to its canon ID at Mk I.
    * Recipe buffers keyed by position are position-stable, so nothing moves. */
   public static int upgradeChunk(Chunk var0, ElectricalSystem var1) {
      int var2 = 0;

      for (int var3 = 0; var3 < 65536; var3++) {
         int var4 = var0.blocks[var3] & 255;
         int var5 = canonFor(var4);
         if (var5 != 0) {
            int var6 = var3 & 15;
            int var7 = var3 >> 4 & 15;
            int var8 = var3 >> 8;
            int var9 = var0.cx * 16 + var6;
            int var10 = var0.cz * 16 + var7;
            var0.blocks[var3] = (byte)var5;
            var0.modified = true;
            var0.editVersion++;
            var2++;
            if (var1 != null) {
               MachineEntity var11 = var1.machineEntityAt(var9, var8, var10);
               var11.blockId = var5;
               var11.tier = 1;
               var11.powerOn = true;
               var11.setOverclock(100);
               var1.enqueueSeed(var9, var8, var10);
            }
         }
      }

      return var2;
   }

   private LegacyMachineUpgrader() {
   }
}
