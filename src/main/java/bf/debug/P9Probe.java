package bf.debug;

import bf.world.World;
import bf.world.Chunk;
import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.game.Crafting;
import bf.world.Mesher;

/** Reproduce the p9 shape-check AIOOBE with a stack trace. */
public final class P9Probe {
    public static void main(String[] args) throws Exception {
        BlockRegistry.load();
        ItemRegistry.load();
        Crafting.load();
        long seed = 1337L + 92L;
        World w = new World(seed);
        // generate 2x2 chunks at 0,0
        for (int cx = 0; cx < 2; cx++) for (int cz = 0; cz < 2; cz++) {
            Chunk c = new Chunk(cx, cz);
            w.gen.generateTerrain(c);
            w.map.put(Chunk.key(cx, cz), c);
        }
        int y = 70;
        try {
            for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
                Chunk c = w.chunkAt(x, z);
                c.setBlockRaw(x & 15, y - 1, z & 15, 3);
            }
            for (int s = 1; s <= 12; s++) {
                int x = 2 + (s - 1) * 2;
                int z = 4;
                w.setBlock(x, y, z, 35, true);
                w.setShape(x, y, z, s | 128);
            }
            w.setBlock(15, y, 10, 35, true);
            w.setShape(15, y, 10, 1);
            w.setBlock(16, y, 10, 35, true);
            w.setShape(16, y, 10, 1);
            Mesher.Buf[] bufs = Mesher.buildBlock(w, w.chunk(0, 0));
            System.out.println("[p9probe] meshed ok, vn=" + bufs[0].vn);
            // part 2: countFaces section
            int y2 = 110;
            for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
                w.chunkAt(x, z).setBlockRaw(x & 15, y2 - 1, z & 15, 3);
            }
            w.setBlock(30, y2, 20, 3, true);
            w.setBlock(31, y2, 20, 3, true);
            w.setShape(31, y2, 20, 1);
            Mesher.Buf[] bufs2 = Mesher.buildBlock(w, w.chunkAt(30, 20));
            System.out.println("[p9probe] part2 meshed ok");
            // part 3: raycast section
            w.setBlock(2, y, 10, 35, true);
            w.setShape(2, y, 10, 1);
            w.setBlock(5, y, 10, 3, true);
            Object h1 = null, h2 = null;
            try {
                Class<?> rc = Class.forName("bf.phys.Raycast");
                java.lang.reflect.Method cast = rc.getMethod("cast", World.class, double.class, double.class, double.class, double.class, double.class, double.class, double.class);
                h1 = cast.invoke(null, w, 0.5, (double)y + 0.75, 10.5, 1.0, 0.0, 0.0, 6.0);
                h2 = cast.invoke(null, w, 0.5, (double)y + 0.25, 10.5, 1.0, 0.0, 0.0, 6.0);
                System.out.println("[p9probe] raycasts ok: " + h1 + " / " + h2);
            } catch (Throwable t) {
                System.out.println("[p9probe] raycast threw:");
                t.printStackTrace();
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }
}
