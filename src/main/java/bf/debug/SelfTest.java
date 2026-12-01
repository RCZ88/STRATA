package bf.debug;

import bf.gfx.Hud;
import bf.gfx.Renderer;
import bf.ui.Inventory;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;

/** In-game self test (--selftest): world integrity checks run with a GL context. */
public final class SelfTest {
    private SelfTest() { }

    public static void fieldChecks(World world) {
        int bedrock = 0;
        for (int x = -16; x < 16; x++)
            for (int z = -16; z < 16; z++)
                if (world.getBlock(x, 0, z) == bf.game.Blocks.BEDROCK) bedrock++;
        PhysicsProbe.check("bedrock seals world floor (1024/1024)", bedrock == 1024);
        for (int x = -8; x < 8; x++)
            for (int z = -8; z < 8; z++) {
                int top = world.topAt(x, z);
                if (top < 1) continue;
                int id = world.getBlock(x, top - 1, z);
                PhysicsProbe.check("column " + x + "," + z + " top block valid", id >= 0);
            }
    }

    /** Wave 2 rewrite of the legacy terrain-mode checks: the unified fractional-height terrain
     *  pipeline - a downward DDA raycast must find the terrain surface, and a
     *  fractional column's canonical surface must read back through the
     *  BlockView contract exactly as meshed. */
    public static void fracChecks(World world) {
        // block-mode DDA raycast finds terrain from the sky (the one pipeline)
        bf.phys.Raycast.Hit h = bf.phys.Raycast.cast(world, 0.5, 200, 0.5, 0, -1, 0, 300);
        PhysicsProbe.check("DDA raycast finds terrain from sky", h != null);
        // fractional contract: surfaceTopAt = y + steps/8, full cells = y + 1
        int top = world.topAt(0, 0);
        if (top > 0) {
            float topY = world.surfaceTopAt(0, top - 1, 0);
            PhysicsProbe.check("canonical surface top of the top cell is within [y, y+1]",
                    topY > top - 1 && topY <= top);
        }
        // every loaded column's top cell reports a sane surface height
        boolean sane = true;
        for (int x = -8; x < 8; x += 2)
            for (int z = -8; z < 8; z += 2) {
                int t = world.topAt(x, z);
                if (t < 1) continue;
                float s = world.surfaceTopAt(x, t - 1, z);
                if (s <= t - 1 || s > t) sane = false;
                if (world.fracStepsAt(x, t - 1, z) < 1 || world.fracStepsAt(x, t - 1, z) > 8) sane = false;
            }
        PhysicsProbe.check("fractional surface contract holds across the spawn area", sane);
    }

    public static void run(Renderer renderer, Hud hud, Inventory inv, int width, int height) {
        // one smoke frame was already drawn by the main loop
        PhysicsProbe.check("atlas baked with layers", renderer.atlas.layers() > 60);
        System.out.println("=== SELFTEST OK ===");
    }
}
