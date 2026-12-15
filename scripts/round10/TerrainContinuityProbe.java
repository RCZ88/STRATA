package bf.debug;

import bf.world.World;

/** R10 diagnostic: find the adjacent-column pairs whose terrainHeight delta
 * exceeds the 8 m continuity guard inside S1. */
public final class TerrainContinuityProbe {
   public static void main(String[] var0) {
      long var1 = 1337L;
      World var2 = new World(var1);

      for (int var3 = -64; var3 < 64; var3++) {
         for (int var4 = -64; var4 < 64; var4 += 4) {
            double var5 = var2.gen.terrainHeight(var3, var4);
            double var6 = var2.gen.terrainHeight(var3 + 1, var4);
            double var7 = var2.gen.terrainHeight(var3, var4 + 1);
            if (Math.abs(var5 - var6) > 8.0) {
               System.out.printf("X-jump at (%d,%d): %.3f -> %.3f (d=%.3f)%n", var3, var4, var5, var6, var6 - var5);
            }

            if (Math.abs(var5 - var7) > 8.0) {
               System.out.printf("Z-jump at (%d,%d): %.3f -> %.3f (d=%.3f)%n", var3, var4, var5, var7, var7 - var5);
            }
         }
      }

      System.out.println("done");
   }
}
