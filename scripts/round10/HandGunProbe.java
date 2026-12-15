package bf.debug;

import bf.entity.Player;
import bf.game.ItemRegistry;
import bf.gfx.DesignBridge;
import bf.gfx.HandRenderer;
import bf.world.World;

/** ROUND 10 diagnostic: dump the held-weapon viewmodel geometry exactly as
 * HeadlessTest's g2.3 hand block draws it (same setCamera, same item). */
public final class HandGunProbe {
   public static void main(String[] var0) throws Exception {
      bf.game.BlockRegistry.load();
      ItemRegistry.get();
      DesignBridge var1 = new DesignBridge();
      var1.loadAll();
      HandRenderer var2 = new HandRenderer(null);
      var2.testBridge = var1;
      Player var3 = new Player(null);
      var3.bob = 1.0F;
      var2.bobPhase = 1.0F;
      int var4 = ItemRegistry.get().resolve("cutter_blade");
      System.out.println("item id=" + var4 + " cat=" + ItemRegistry.get().category(var4));
      var2.setCamera(0.0, 70.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, -1.0, 15, 0);
      var2.testVerts = 0L;
      var2.renderHand(null, var3, var4, 0);
      System.out.println("verts=" + var2.testVerts + " minFwd=" + var2.debugMinFwd + " maxFwd=" + var2.debugMaxFwd);
      DesignBridge.Model var5 = var1.modelAny("wpn_rim_caster_mk1");
      double[] var6 = HandRenderer.rigCentre(var5);
      double[] var7 = HandRenderer.rigExtent(var5);
      System.out.println(
         "rigCentre=" + var6[0] + "," + var6[1] + "," + var6[2] + " extent=" + var7[0] + "," + var7[1] + "," + var7[2]
      );
      double var8 = -0.17 - var7[2] / 2.0 * 0.6;
      System.out.println("expected rear hand-z=" + var8 + " -> fwd=" + -var8);
   }
}
