package bf.debug;

import bf.world.World;
import bf.world.Chunk;
import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.game.Crafting;

/** Times worldGen phases to find the true bottleneck. */
public final class PhaseTimer {
    public static void main(String[] args) throws Exception {
        long seed = 1337L;
        BlockRegistry.load();
        ItemRegistry.load();
        Crafting.load();
        World w = new World(seed);
        long t0, t1;
        System.out.println("[timer] generating 25 chunks (-2..2)");
        for (int cx = -2; cx < 3; cx++) {
            for (int cz = -2; cz < 3; cz++) {
                Chunk c = new Chunk(cx, cz);
                t0 = System.nanoTime();
                w.gen.generateTerrain(c);
                t1 = System.nanoTime();
                System.out.printf("[timer] terrain %d,%d: %.1f ms%n", cx, cz, (t1 - t0) / 1e6);
                w.map.put(Chunk.key(cx, cz), c);
            }
        }
        for (int cx = -2; cx < 3; cx++) {
            for (int cz = -2; cz < 3; cz++) {
                Chunk c = w.chunk(cx, cz);
                if (c.stage != Chunk.Stage.TERRAIN) continue;
                t0 = System.nanoTime();
                w.gen.decorate(c);
                t1 = System.nanoTime();
                System.out.printf("[timer] decorate %d,%d: %.1f ms%n", cx, cz, (t1 - t0) / 1e6);
            }
        }
        for (int cx = -2; cx < 3; cx++) {
            for (int cz = -2; cz < 3; cz++) {
                Chunk c = w.chunk(cx, cz);
                t0 = System.nanoTime();
                w.initLight(c);
                t1 = System.nanoTime();
                System.out.printf("[timer] initLight %d,%d: %.1f ms (relightQ=%d)%n", cx, cz, (t1 - t0) / 1e6, w.relightQueueSize());
            }
        }
        System.out.println("[timer] DONE");
    }
}
