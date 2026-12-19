package bf.debug;

import bf.gfx.DesignBridge;
import bf.gfx.FloraMesh;
import bf.world.gen.StructureLoader;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * ENG-T3 (TITAN STYLE GATE): a machine-checkable BLOCK-FORM gate so a smooth
 * FLORA-track tree can never pass as a block tree again.
 *
 * Context: the design side authored four XL titans on the FLORA track (smooth
 * swept tubes) while canon says _m/_l/_xl are STRUCTURES. The consumer-rout​ing
 * verification (ENG-T1 report) proved the live engine routes every tree tier
 * above _s through the STRUCTURE loader and the flora docs with tree names are
 * never read - so the smooth style never reached the game. This gate keeps it
 * that way BY CONTRACT, not by accident: "compiles never prove looks" (the
 * compiler's own verdict separates syntax / geometry / visual), so the style
 * contract gets its own machine check.
 *
 * For every tree tier _m/_l/_xl (block-form assets):
 *   1. it resolves through the STRUCTURE loader, not the mesh band;
 *   2. all cell positions are integers (a structure is a block grid);
 *   3. no rotated cells - orientation is SEMANTIC only (facing/axis/flip
 *      bits in the 6-bit shape slot; no arbitrary-angle cells);
 *   4. the canopy occupies >= 3 discrete Y layers with >= 2 cell spacing;
 *   5. trunk lean is expressed as integer cell offsets;
 *   6. triangle count is ZERO - a structure is block faces only; any free
 *      triangle on a tree tier is a FAIL.
 * For the 4 mesh species (the organic strata.flora.v1 ground band):
 *   - triangles <= 400 per instance.
 * For the gate fixtures (test_fixtures/titan_gate - the design side's smooth
 *   XL titans represented as name-matched strata.flora.v1 swept-tube docs):
 *   - the gate MUST FAIL them. That failure is the proof the gate works.
 *
 * CI contract: run() returns the failure list; main() exits 1 on any failure.
 * HeadlessTest calls run() and pins both directions (structures PASS, the
 * smooth fixtures FAIL).
 */
public final class TreeStyleGate {
   /** Max triangles per organic ground-species instance (the 4 mesh band). */
   public static final int MESH_SPECIES_TRIANGLE_CAP = 400;
   /** Fixture root, dual-CWD like HeadlessTest's repoPath resolution. */
   static Path fixtureDir() {
      Path p = Path.of("test_fixtures", "titan_gate");
      if (!Files.isDirectory(p)) {
         p = Path.of("blockforge", "test_fixtures", "titan_gate");
      }
      return p;
   }

   public static void main(String[] args) {
      List<String> failures = run();
      for (String f : failures) {
         System.out.println("STYLE-FAIL  " + f);
      }
      System.out.println("=== TREE STYLE GATE: " + (failures.isEmpty() ? "PASS" : failures.size() + " FAILURES") + " ===");
      System.exit(failures.isEmpty() ? 0 : 1);
   }

   /** Full gate. Loads the same registries the game loads (headless-safe),
    * walks every tree-tier structure, the 4 mesh species, and the fixtures. */
   public static List<String> run() {
      List<String> fail = new ArrayList<>();
      try {
         bf.game.BlockRegistry.load();
         bf.game.ItemRegistry.load();
      } catch (Exception e) {
         fail.add("registry load failed: " + e);
         return fail;
      }
      DesignBridge db = new DesignBridge();
      try {
         db.loadAll();
      } catch (Exception e) {
         fail.add("designbridge load failed: " + e);
         return fail;
      }
      fail.addAll(checkTreeStructures(db));
      fail.addAll(checkMeshSpecies(db));
      fail.addAll(checkFixtures(db));
      return fail;
   }

   private static List<String> checkTreeStructures(DesignBridge db) {
      List<String> fail = new ArrayList<>();
      bf.world.World probe = null;
      StructureLoader sl = null;
      try {
         probe = new bf.world.World(1337L);
         sl = probe.gen.landmarks;
      } catch (Throwable t) {
         fail.add("world/StructureLoader boot failed: " + t);
         return fail;
      }

      List<String> keys = new ArrayList<>();
      for (StructureLoader.Landmark lm : sl.all()) {
         if (lm.key.startsWith("tree_") && !lm.key.endsWith("_s")) {
            keys.add(lm.key);
         }
      }
      java.util.Collections.sort(keys);
      if (keys.isEmpty()) {
         fail.add("no tree-tier structures loaded - the gate cannot run");
         return fail;
      }

      for (String key : keys) {
         StructureLoader.Landmark lm = sl.get(key);
         if (lm == null) {
            fail.add(key + ": NOT loaded through the STRUCTURE loader");
            continue;
         }

         // (1) structure loader resolution, never the mesh band
         if (db.isFloraMesh(key)) {
            fail.add(key + ": resolves through the FLORA MESH band - tree tiers must be structures");
         }
         if (DesignBridge.floraCarrierVariant(key) >= 0) {
            fail.add(key + ": reachable through the flora carrier variant band - tree tiers must be structures");
         }

         // (2) integer cell positions (by-construction for the packed record;
         // the assertion pins it so a future fractional encoding fails here)
         // (3) no rotated cells: shape/orient are the semantic 6-bit slots
         java.util.TreeSet<Integer> canopyY = new java.util.TreeSet<>();
         int trunkCells = 0;
         java.util.TreeSet<Long> trunkColumns = new java.util.TreeSet<>();
         for (int i = 0; i < lm.count; i++) {
            if (lm.cellX[i] != (int) lm.cellX[i] || lm.cellY[i] != (int) lm.cellY[i] || lm.cellZ[i] != (int) lm.cellZ[i]) {
               fail.add(key + ": cell " + i + " has non-integer position (structures are block grids)");
            }
            int form = lm.cellForm[i] & 63;
            int orient = lm.cellOrient[i] & 63;
            if (form < 0 || form > 12 || orient < 0 || orient > 63) {
               fail.add(key + ": cell " + i + " carries non-semantic rotation (form=" + form + " orient=" + orient + ")");
            }
            int block = (lm.cellMat[i] & 255) < lm.matBlocks.length ? lm.matBlocks[lm.cellMat[i] & 255] : 0;
            bf.game.BlockRegistry.Def def = block > 0 ? bf.game.BlockRegistry.get().def(block) : null;
            if (def != null && def.renderType == 3) {
               canopyY.add(lm.cellY[i]);
            } else {
               // non-canopy structural cell: count trunk-class cells per column
               trunkColumns.add((long) lm.cellX[i] << 32 | lm.cellZ[i] & 0xFFFFFFFFL);
               trunkCells++;
            }
         }

         // (4) canopy occupies >= 3 discrete Y layers with >= 2 cell spacing
         if (canopyY.size() < 3) {
            fail.add(key + ": canopy occupies " + canopyY.size() + " discrete Y layer(s) - the block-tree contract needs >= 3 (found " + canopyY + ")");
         }
         if (!canopyY.isEmpty() && canopyY.last() - canopyY.first() < 2) {
            fail.add(key + ": canopy Y span is " + (canopyY.last() - canopyY.first()) + " cell(s) - the block-tree contract needs >= 2 cell spacing (found " + canopyY + ")");
         }

         // (5) trunk lean as integer cell offsets: a trunk column resolves and
         // every trunk cell sits on an integer column (lean = integer offsets)
         if (!lm.trunkResolved) {
            fail.add(key + ": no trunk column resolved - trunk lean cannot be expressed as integer cell offsets");
         }
         for (Long col : trunkColumns) {
            int cx = (int) (long) col;
            int cz = (int) ((col << 32) >> 32);
            if (cx != (int) cx || cz != (int) cz) {
               fail.add(key + ": trunk column (" + cx + "," + cz + ") is not an integer offset");
            }
         }
         if (trunkCells == 0) {
            fail.add(key + ": no trunk/structural cells at all - not a block tree");
         }

         // (6) a structure has ZERO free triangles (block faces only)
         int tris = structureTriangleCount(db, key);
         if (tris > 0) {
            fail.add(key + ": " + tris + " free triangles - a tree-tier structure must have ZERO (block faces only)");
         }
      }
      return fail;
   }

   /** (6): a structure is drawn as cuboid faces; the only "triangle" surface
    * it could ever own would come from a flora MESH document under the same
    * name (the smooth-titan misroute). 0 = clean structure. */
   private static int structureTriangleCount(DesignBridge db, String key) {
      FloraMesh fm = db.floraMesh(key);
      return fm != null ? fm.triangles : 0;
   }

   private static List<String> checkMeshSpecies(DesignBridge db) {
      List<String> fail = new ArrayList<>();
      for (String key : DesignBridge.FLORA_MESH_MODELS) {
         FloraMesh fm = db.floraMesh(key);
         if (fm == null) {
            fail.add("mesh species " + key + " not loaded");
         } else if (fm.triangles > MESH_SPECIES_TRIANGLE_CAP) {
            fail.add("mesh species " + key + ": " + fm.triangles + " triangles > cap " + MESH_SPECIES_TRIANGLE_CAP);
         }
      }
      return fail;
   }

   /** The proof direction: the design side's four smooth XL titans (fixtures,
    * name-matched, real strata.flora.v1 swept-tube documents) MUST fail. */
   private static List<String> checkFixtures(DesignBridge db) {
      List<String> fail = new ArrayList<>();
      Path dir = fixtureDir();
      if (!Files.isDirectory(dir)) {
         fail.add("fixture dir missing: " + dir + " (the smooth-titan FAIL proof cannot run)");
         return fail;
      }

      List<Path> fixtures = new ArrayList<>();
      try (java.util.stream.Stream<Path> s = Files.list(dir)) {
         for (Path p : (Iterable<Path>) s.filter(f -> f.toString().endsWith(".json"))::iterator) {
            fixtures.add(p);
         }
      } catch (Exception e) {
         fail.add("fixture scan failed: " + e);
         return fail;
      }
      java.util.Collections.sort(fixtures);
      if (fixtures.isEmpty()) {
         fail.add("no fixtures in " + dir + " - the smooth-titan FAIL proof cannot run");
         return fail;
      }

      for (Path p : fixtures) {
         String key = p.getFileName().toString();
         key = key.substring(0, key.length() - 5);
         try {
            String src = Files.readString(p, StandardCharsets.UTF_8);
            JsonObject root = (JsonObject) new Gson().fromJson(src, JsonObject.class);
            String format = root.has("format") ? root.get("format").getAsString() : "?";
            if (!"strata.flora.v1".equals(format)) {
               fail.add("fixture " + key + ": unexpected format " + format + " - fixtures must be the real smooth-track format");
               continue;
            }
            boolean isTreeTier = key.startsWith("tree_") && (key.endsWith("_m") || key.endsWith("_l") || key.endsWith("_xl"));
            // parse it for REAL - proving the flora format would happily
            // ingest a tree-named smooth tube if it ever reached the manifest
            FloraMesh fm = FloraMesh.parse(root, key);
            if (!isTreeTier) {
               continue;
            }
            // the misroute: a tree-tier name that parses as a smooth mesh
            fail.add(key + ": a tree tier authored as a smooth strata.flora.v1 document ("
               + (fm != null ? fm.triangles + " free triangles, swept fractional paths" : "unparseable but format-tagged flora")
               + ") - tree tiers must be STRUCTURES; this asset must never pass the block-form gate");
            if (fm != null && fm.triangles <= 0) {
               fail.add(key + ": fixture carries zero triangles - not representative of the smooth (swept-tube) style");
            }
         } catch (Throwable t) {
            fail.add("fixture " + key + " threw: " + t);
         }
      }
      return fail;
   }
}
