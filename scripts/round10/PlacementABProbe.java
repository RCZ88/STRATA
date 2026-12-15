import bf.game.BlockRegistry;
import bf.world.Chunk;
import bf.world.World;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * POST-R10 A/B PROOF: authored placement (strata.placement.v1, emitted by the
 * real DesignBridge structurebridge compiler) must change NOTHING about the
 * generated world relative to the legacy fallback JSONs - the authored
 * anchor IS the trunk column the runtime already inferred, and the authored
 * contact columns ARE the band-footprint the footing already used.
 *
 * Run this probe TWICE with the same seed, once on a classpath where a
 * shadow directory supplies the legacy (pre-placement) structure JSONs and
 * once on the real (authored) resources. It decorates a fixed 9x9 chunk
 * window through the real gen.decorate path and SHA-256-fingerprints every
 * non-air cell (position + block + shape). Identical hashes = the authored
 * metadata is proven to be information-only, worldgen behaviour identical.
 *
 * Headless, in-memory world - never touches saves.
 */
public class PlacementABProbe {
   public static void main(String[] args) throws Exception {
      long seed = args.length > 0 ? Long.parseLong(args[0]) : 1337L;
      BlockRegistry.load();
      World w = new World(seed);
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      ByteArrayOutputStream buf = new ByteArrayOutputStream(1 << 20);
      int decorated = 0;
      int nonAir = 0;

      // Fixed window: spawn region + surroundings (covers flora passes and
      // every structure-stamping path that the deterministic seed triggers).
      // Terrain first for the whole window (multi-chunk assets can span
      // seams), then decorate - the same discipline HeadlessTest.generate()
      // uses.
      for (int cx = -4; cx <= 4; cx++) {
         for (int cz = -4; cz <= 4; cz++) {
            Chunk c = new Chunk(cx, cz);
            w.gen.generateTerrain(c);
            w.map.put(Chunk.key(cx, cz), c);
         }
      }
      for (int cx = -4; cx <= 4; cx++) {
         for (int cz = -4; cz <= 4; cz++) {
            Chunk c = w.chunk(cx, cz);
            if (c.stage != Chunk.Stage.DECORATED) {
               w.gen.decorate(c);
            }
            decorated++;
            for (int lx = 0; lx < 16; lx++) {
               for (int lz = 0; lz < 16; lz++) {
                  for (int y = 0; y < 256; y++) {
                     int b = c.getBlock(lx, y, lz);
                     if (b != 0) {
                        nonAir++;
                        buf.write(("" + (cx * 16 + lx) + "," + y + "," + (cz * 16 + lz)
                                   + "," + b + "," + c.getShape(lx, y, lz) + ";").getBytes(StandardCharsets.UTF_8));
                     }
                  }
               }
            }
         }
      }

      byte[] digest = md.digest(buf.toByteArray());
      StringBuilder hex = new StringBuilder();
      for (byte b : digest) {
         hex.append(String.format("%02x", b));
      }
      System.out.println("[placement-ab] seed=" + seed + " decorated=" + decorated
                         + " nonAir=" + nonAir + " sha256=" + hex);
   }
}
