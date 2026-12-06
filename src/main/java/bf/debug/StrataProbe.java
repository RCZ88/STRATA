package bf.debug;

import bf.game.BlockRegistry;
import bf.world.Chunk;
import bf.world.World;

/** V5.9 verification: confirm each stratum actually spawns its canonical flora
 * (structure canopies + flora_prop ground species) in a live worldgen pass. */
public final class StrataProbe {
   public static void main(String[] var0) throws Exception {
      BlockRegistry.load();
      // S1 shelf, S2 foundry ring, S3 trench wedge (60 deg sector), S4 spires
      int[][] var1 = new int[][]{{400, 400, 1}, {1500, 100, 2}, {900, 1558, 3}, {-1700, 1700, 4}};

      for (int[] var2 : var1) {
         World var3 = new World(1337L);
         int var4 = Math.floorDiv(var2[0], 16) - 2;
         int var5 = Math.floorDiv(var2[0], 16) + 2;
         int var6 = Math.floorDiv(var2[1], 16) - 2;
         int var7 = Math.floorDiv(var2[1], 16) + 2;

         for (int var8 = var4; var8 <= var5; var8++) {
            for (int var9 = var6; var9 <= var7; var9++) {
               Chunk var10 = new Chunk(var8, var9);
               var3.gen.generateTerrain(var10);
               var3.map.put(Chunk.key(var8, var9), var10);
            }
         }

         for (int var8 = var4; var8 <= var5; var8++) {
            for (int var9 = var6; var9 <= var7; var9++) {
               var3.gen.decorate(var3.chunk(var8, var9));
            }
         }

         int var11 = var3.gen.getStratumAt(var2[0], var2[1]);
         int var12 = 0;
         int[] var13 = new int[64];

         for (int var8 = var4; var8 <= var5; var8++) {
            for (int var9 = var6; var9 <= var7; var9++) {
               Chunk var14 = var3.chunk(var8, var9);

               for (int var15 = 0; var15 < 16; var15++) {
                  for (int var16 = 0; var16 < 16; var16++) {
                     for (int var17 = 1; var17 < 240; var17++) {
                        int var18 = var14.getBlock(var15, var17, var16);
                        if (var18 == 241) {
                           var12++;
                           int var19 = var14.getShape(var15, var17, var16) >> 6 & 63;
                           if (var19 >= 0 && var19 < 64) {
                              var13[var19]++;
                           }
                        }
                     }
                  }
               }
            }
         }

         StringBuilder var20 = new StringBuilder();

         for (int var21 = 0; var21 < bf.gfx.DesignBridge.FLORA_PROP_MODELS.length; var21++) {
            if (var13[var21] > 0) {
               var20.append(bf.gfx.DesignBridge.FLORA_PROP_MODELS[var21]).append('x').append(var13[var21]).append(' ');
            }
         }

         System.out.println(
            "probe r=" + (int)Math.sqrt((double)(var2[0] * var2[0] + var2[1] * var2[1])) + " stratum=" + var11
               + " (want " + var2[2] + ") flora_prop=" + var12 + " props=[" + var20 + "] structures="
               + var3.gen.regionFlora.stamped());
      }
   }
}
