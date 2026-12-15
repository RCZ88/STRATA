package bf.debug;

import bf.game.Blocks;
import bf.world.Chunk;
import bf.world.World;
import java.util.TreeMap;

/** ROUND 11: scans generated chunks for flora_prop carrier variants. */
public final class FloraScanProbe {
   public static void main(String[] args) throws Exception {
      bf.game.BlockRegistry.load();
      int cx = Integer.parseInt(args[0]);
      int cz = Integer.parseInt(args[1]);
      int w = Integer.parseInt(args[2]);
      long seed = args.length > 3 ? Long.parseLong(args[3]) : 90210L;
      World world = new World(seed);
      for (int i = cx; i < cx + w; i++) {
         for (int j = cz; j < cz + w; j++) {
            Chunk c = new Chunk(i, j);
            world.gen.generateTerrain(c);
            world.map.put(bf.world.Chunk.key(i, j), c);
         }
      }
      for (int i = cx; i < cx + w; i++) {
         for (int j = cz; j < cz + w; j++) {
            Chunk c = world.chunk(i, j);
            if (c.stage == bf.world.Chunk.Stage.TERRAIN) {
               world.gen.decorate(c);
            }
         }
      }
      TreeMap<Integer, Integer> variants = new TreeMap<>();
      int total241 = 0;
      for (int i = cx; i < cx + w; i++) {
         for (int j = cz; j < cz + w; j++) {
            Chunk c = world.chunk(i, j);
            for (int x = 0; x < 16; x++) {
               for (int y = 1; y < 250; y++) {
                  for (int z = 0; z < 16; z++) {
                     if (c.getBlock(x, y, z) == Blocks.FLORA_PROP) {
                        total241++;
                        int v = world.shapeAt(i * 16 + x, y, j * 16 + z) >> 6 & 63;
                        variants.merge(v, 1, Integer::sum);
                     }
                  }
               }
            }
         }
      }
      System.out.println("chunks " + cx + "," + cz + " " + w + "x" + w + " seed " + seed
         + " stratum@centre " + world.gen.getStratumAt(cx * 16 + 8 + w * 8, cz * 16 + 8)
         + ": total flora_prop=" + total241 + " variants=" + variants);
   }
}
