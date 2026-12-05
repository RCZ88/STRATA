package bf.debug;

import bf.gfx.Hud;
import bf.gfx.Renderer;
import bf.phys.Raycast;
import bf.ui.Inventory;
import bf.world.World;

public final class SelfTest {
   private SelfTest() {
   }

   public static void fieldChecks(World var0) {
      int var1 = 0;

      for (int var2 = -16; var2 < 16; var2++) {
         for (int var3 = -16; var3 < 16; var3++) {
            if (var0.getBlock(var2, 0, var3) == 11) {
               var1++;
            }
         }
      }

      PhysicsProbe.check("bedrock seals world floor (1024/1024)", var1 == 1024);

      for (int var6 = -8; var6 < 8; var6++) {
         for (int var7 = -8; var7 < 8; var7++) {
            int var4 = var0.topAt(var6, var7);
            if (var4 >= 1) {
               int var5 = var0.getBlock(var6, var4 - 1, var7);
               PhysicsProbe.check("column " + var6 + "," + var7 + " top block valid", var5 >= 0);
            }
         }
      }
   }

   public static void fracChecks(World var0) {
      Raycast.Hit var1 = Raycast.cast(var0, 0.5, 200.0, 0.5, 0.0, -1.0, 0.0, 300.0);
      PhysicsProbe.check("DDA raycast finds terrain from sky", var1 != null);
      int var2 = var0.topAt(0, 0);
      if (var2 > 0) {
         float var3 = var0.surfaceTopAt(0, var2 - 1, 0);
         PhysicsProbe.check("canonical surface top of the top cell is within [y, y+1]", var3 > (float)(var2 - 1) && var3 <= (float)var2);
      }

      boolean var8 = true;

      for (byte var4 = -8; var4 < 8; var4 += 2) {
         for (byte var5 = -8; var5 < 8; var5 += 2) {
            int var6 = var0.topAt(var4, var5);
            if (var6 >= 1) {
               float var7 = var0.surfaceTopAt(var4, var6 - 1, var5);
               if (var7 <= (float)(var6 - 1) || var7 > (float)var6) {
                  var8 = false;
               }

               if (var0.fracStepsAt(var4, var6 - 1, var5) < 1 || var0.fracStepsAt(var4, var6 - 1, var5) > 8) {
                  var8 = false;
               }
            }
         }
      }

      PhysicsProbe.check("fractional surface contract holds across the spawn area", var8);
   }

   public static void run(Renderer var0, Hud var1, Inventory var2, int var3, int var4) {
      PhysicsProbe.check("atlas baked with layers", var0.atlas.layers() > 60);
      System.out.println("=== SELFTEST OK ===");
   }
}
