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

    public static void smoothChecks(World world) {
        // smooth raycast should hit ground under the player
        int[] r = world.raycastSmooth(0.5, 200, 0.5, 0, -1, 0, 300);
        PhysicsProbe.check("smooth raycast finds terrain from sky", r != null);
    }

    public static void run(Renderer renderer, Hud hud, Inventory inv, int width, int height) {
        // one smoke frame was already drawn by the main loop
        PhysicsProbe.check("atlas baked with layers", renderer.atlas.layers() > 60);
        System.out.println("=== SELFTEST OK ===");
    }
}
