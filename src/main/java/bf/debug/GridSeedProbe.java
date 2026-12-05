package bf.debug;

import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.game.Crafting;
import bf.world.World;
import bf.world.Chunk;

/** Replicates GLGate machine placement: why did only 1 of 6 machines register in knownCells? */
public final class GridSeedProbe {
    public static void main(String[] args) throws Exception {
        BlockRegistry.load();
        ItemRegistry.load();
        Crafting.load();
        World w = new World(1337L);
        w.electrical.loadDefs();
        // generate terrain 2x2 chunks at 0,0
        for (int cx = 0; cx < 2; cx++) for (int cz = 0; cz < 2; cz++) {
            Chunk c = new Chunk(cx, cz);
            w.gen.generateTerrain(c);
            w.map.put(Chunk.key(cx, cz), c);
        }
        String[] keys = {"ore_crusher", "thermal_smelter", "blast_furnace", "waterwheel_generator", "capacitor_bank", "catenary_power_pylon"};
        int placed = 0;
        for (int i = 0; i < keys.length; i++) {
            int id = BlockRegistry.get().id(keys[i]);
            int bx = 4 + (i - 3) * 3;
            int bz = 4;
            int ground = w.topAt(bx, bz);
            System.out.println("place " + keys[i] + " id=" + id + " at " + bx + "," + ground + "," + bz + " (topAt=" + ground + ")");
            w.setBlock(bx, ground, bz, id, true);
            w.electrical.enqueueSeed(bx, ground, bz);
            placed++;
        }
        System.out.println("placed=" + placed);
        for (int t = 0; t < 6; t++) {
            w.electrical.tick();
            System.out.println("tick " + t + ": knownCells=" + w.electrical.knownCells.size() + " pendingSeeds drained");
        }
        int visible = w.electrical.visibleMachines(4, 4, 160.0).size();
        System.out.println("visibleMachines(4,4,160)=" + visible);
    }
}
