package bf.debug;

import bf.entity.Player;
import bf.phys.Physics;
import bf.world.World;

public final class PhysicsProbe {
   private PhysicsProbe() {
   }

   public static void run(World var0, double var1, double var3, double var5) {
      System.out.println("=== PHYSICS PROBE ===");
      Player var7 = new Player(var0);
      var7.setPosition(var1, var3 + 0.02, var5);

      for (int var8 = 0; var8 < 40; var8++) {
         var7.tick();
      }

      boolean var14 = var7.onGround;
      var7.jump = true;
      var7.tick();
      var7.jump = false;
      double var9 = var7.y;
      int var11 = 0;

      while (var11++ < 100) {
         var7.tick();
         var9 = Math.max(var9, var7.y);
         if (var7.onGround && var11 > 5) {
            break;
         }
      }

      double var12 = var9 - (var3 + 0.02);
      System.out.printf("jump apex: %.3f blocks (need >= 1.24)%n", var12);
      check("jump clears 1.25-block ledge", var12 >= 1.24 && var12 <= 1.42);
      check("player grounded before/after", var14 && var7.onGround);
      check("player not in solid", !Physics.collides(var0, var7.aabb(), false, null));
      System.out.println("=== PHYSICS PROBE DONE ===");
   }

   static void check(String var0, boolean var1) {
      System.out.println((var1 ? "PASS  " : "FAIL  ") + var0);
      if (!var1) {
         throw new AssertionError(var0);
      }
   }
}
