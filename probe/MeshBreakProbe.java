import bf.world.Chunk;
import bf.world.World;
import bf.world.Mesher;

/** Probe: does Mesher.buildBlock throw after breaking a block? Reproduces the
 *  "chunk goes invisible when I break something" report. */
public final class MeshBreakProbe {
   public static void main(String[] args) throws Exception {
      bf.game.BlockRegistry.load();
      World w = new World(7L);
      for (int cx = -1; cx <= 1; cx++) {
         for (int cz = -1; cz <= 1; cz++) {
            Chunk c = new Chunk(cx, cz);
            w.gen.generateTerrain(c);
            w.map.put(Chunk.key(cx, cz), c);
         }
      }
      for (int cx = -1; cx <= 1; cx++) {
         for (int cz = -1; cz <= 1; cz++) {
            Chunk c = w.chunk(cx, cz);
            if (c.stage == Chunk.Stage.TERRAIN) {
               w.gen.decorate(c);
               w.initLight(c);
            }
         }
      }
      Chunk center = w.chunk(0, 0);
      center.stage = Chunk.Stage.LIT;
      System.out.println("center stage=" + center.stage);

      // baseline mesh
      try {
         Mesher.Buf[] b0 = Mesher.buildBlock(bf.world.MeshSnapshot.of(w, center), center);
         System.out.println("baseline mesh OK, opaque indices=" + b0[0].in);
      } catch (Throwable t) {
         System.out.println("BASELINE MESH FAILED: " + t);
         t.printStackTrace();
         return;
      }

      // find a solid surface block near spawn and break it
      int surfaceY = w.topAt(8, 8);
      int id = w.getBlock(8, surfaceY, 8);
      System.out.println("breaking id=" + id + " at 8," + surfaceY + ",8");
      w.setBlock(8, surfaceY, 8, 0, false);
      w.processRelights(512);

      try {
         Mesher.Buf[] b1 = Mesher.buildBlock(bf.world.MeshSnapshot.of(w, center), center);
         System.out.println("post-break mesh OK, opaque indices=" + b1[0].in);
      } catch (Throwable t) {
         System.out.println("POST-BREAK MESH FAILED: " + t);
         t.printStackTrace();
      }

      // break EVERY solid block in the top 24 layers of the center chunk
      int specialBroken = 0, failures = 0;
      outer:
      for (int y = 90; y >= 60; y--) {
         for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
               int under = w.getBlock(x, y, z);
               if (under == 0 || !bf.game.Blocks.solid(under)) continue;
               w.setBlock(x, y, z, 0, false);
               w.processRelights(2048);
               try {
                  Mesher.Buf[] bb = Mesher.buildBlock(bf.world.MeshSnapshot.of(w, center), center);
                  if (bb[0].in == 0 && bb[1].in == 0 && bb[2].in == 0 && bb[3].in == 0) {
                     failures++;
                     System.out.println("MESH EMPTY (all bufs zero) after breaking id=" + under + " at " + x + "," + y + "," + z);
                     if (failures >= 5) break outer;
                  } else {
                     specialBroken++;
                  }
               } catch (Throwable t) {
                  failures++;
                  System.out.println("MESH FAILED after breaking id=" + under + " at " + x + "," + y + "," + z + ": " + t);
                  t.printStackTrace();
                  if (failures >= 5) break outer;
               }
               w.setBlock(x, y, z, under, false);
               w.processRelights(2048);
            }
         }
      }
      System.out.println("sweep: " + specialBroken + " ok, " + failures + " failures");
   }
}
