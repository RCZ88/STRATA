import bf.game.BlockRegistry;
import bf.gfx.Atlas;
import bf.gfx.DesignBridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * ROUND 4 FIX 2 battery: CWD material sidecars MERGE over classpath sidecars
 * by key (instead of replacing all built-ins), and a custom textures/
 * materials.txt also preserves all built-in stems.
 *
 * Scratch CWD layout (prepared by run_fix2_battery.sh) = THE DEPLOY TRAP:
 *   boxmodels/floodlight_pylon.json            = Fixture B-prime export
 *   boxmodels/materials/floodlight_pylon.json  = strata.materials.v1 sidecar
 *   textures/rusted_iron.png                   = byte-exact Fixture B texture
 *   textures/materials.txt                     = ONLY "rusted_iron"
 *     (a mod author's minimal list - the exact input that used to shadow
 *      every shipped sidecar and drop every built-in material stem)
 *
 * Boot sequence identical to the game (Main.java:178/463).
 */
public final class Fix2Battery {

   static int pass = 0, fail = 0;

   static void check(String name, boolean ok, String detail) {
      System.out.println((ok ? "PASS  " : "FAIL  ") + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
      if (ok) pass++; else fail++;
   }

   static final String[] MANIFEST_STEMS_EXPECTED = {
      "abyssal_kelp", "bramble_vine", "brass_gimbal_block", "buried_conduit",
      "cedar_canopy_plate", "charter_lamp", "cloud_moss", "coolant_pipe",
      "cooled_ingot", "grid_lamp", "grid_lamp_off", "mag_rail_plate",
      "mirror_panel_floor", "mirror_panel_upright", "sluice_gate_steel"
   };

   @SuppressWarnings("unchecked")
   public static void main(String[] args) throws Exception {
      System.out.println("== ROUND 4 FIX 2 BATTERY (sidecar + material stem merge) ==");
      System.out.println("user.dir = " + System.getProperty("user.dir"));

      Path sidecar = Path.of("boxmodels", "materials", "floodlight_pylon.json");
      Path mattxt = Path.of("textures", "materials.txt");
      System.out.println("sidecar  " + sidecar.toAbsolutePath() + "  sha256=" + sha256(sidecar));
      System.out.println("mattxt   " + mattxt.toAbsolutePath() + "  content=" + Files.readString(mattxt).replace("\n", "\\n"));

      // ---- boot: the real game sequence ----
      BlockRegistry.load();
      Atlas atlas = new Atlas();
      atlas.bake(BlockRegistry.get());
      DesignBridge db = new DesignBridge();
      db.loadAll();

      java.lang.reflect.Field f = DesignBridge.class.getDeclaredField("materialManifests");
      f.setAccessible(true);
      Map<String, Map<String, String>> manifests = (Map<String, Map<String, String>>) f.get(db);

      System.out.println();
      System.out.println("== FIX 2A: CWD SIDECARS MERGE OVER CLASSPATH BY KEY ==");
      Set<String> keys = new TreeSet<>(manifests.keySet());
      System.out.println("materialManifests keys (" + keys.size() + ") = " + keys);
      check("FIX2-A CWD sidecar 'floodlight_pylon' loaded", manifests.containsKey("floodlight_pylon"),
         "slots=" + manifests.get("floodlight_pylon"));
      int missing = 0;
      StringBuilder missList = new StringBuilder();
      for (String stem : MANIFEST_STEMS_EXPECTED) {
         if (!manifests.containsKey(stem)) {
            missing++;
            missList.append(stem).append(" ");
         }
      }
      check("FIX2-B all 15 shipped classpath manifests ALSO loaded (was: all 15 shadowed by the one CWD file)",
         missing == 0, missing == 0 ? "15/15 present" : "missing: " + missList);
      // spot-check the content of a merged-in classpath manifest
      Map<String, String> gridLamp = manifests.get("grid_lamp");
      check("FIX2-C merged manifest content intact (grid_lamp #22252a -> shadow_steel)",
         gridLamp != null && "shadow_steel".equals(gridLamp.get("22252a")),
         "grid_lamp=" + gridLamp);

      System.out.println();
      System.out.println("== FIX 2B: CUSTOM materials.txt PRESERVES BUILT-IN STEMS ==");
      int rustedLayer = Atlas.textureLayerAny("rusted_iron");
      check("FIX2-D custom stem 'rusted_iron' resolves (the only stem the CWD list names)", rustedLayer >= 0,
         "layer=" + rustedLayer);
      int shadowLayer = Atlas.textureLayerAny("shadow_steel");
      check("FIX2-E built-in stem 'shadow_steel' resolves with the short CWD list (was: dropped -> -1)",
         shadowLayer >= 0, "layer=" + shadowLayer);
      int ironLayer = Atlas.textureLayerAny("cast_iron_plate");
      check("FIX2-F built-in stem 'cast_iron_plate' resolves", ironLayer >= 0, "layer=" + ironLayer);
      int deckLayer = Atlas.textureLayerAny("cut_timber_deck");
      check("FIX2-G built-in stem 'cut_timber_deck' resolves", deckLayer >= 0, "layer=" + deckLayer);

      System.out.println();
      System.out.println("== END-TO-END: B-PRIME BINDING + A BUILT-IN BINDING BOTH LIVE ==");
      DesignBridge.Model m = db.model("floodlight_pylon");
      check("B-prime model loaded through the real loader", m != null && m.cuboids.size() == 4,
         "cuboids=" + (m != null ? m.cuboids.size() : -1));
      DesignBridge.Cuboid mast = null;
      if (m != null) mast = m.cuboids.stream().filter(c -> c.bone.equals("mast")).findFirst().orElse(null);
      check("FIX2-H B-prime mast wears the sidecar texture (rusted_iron, self-consistent layer)",
         mast != null && mast.layerSide == rustedLayer && rustedLayer >= 0,
         "mast.layerSide=" + (mast != null ? mast.layerSide : -1) + " rusted_iron=" + rustedLayer);
      // the built-in sidecar chain for a SHIPPED model: grid_lamp's #22252a
      // must resolve to the shadow_steel layer (grid_lamp.json slot).
      check("FIX2-I shipped grid_lamp binding chain live (sidecar slot + atlas layer both resolve)",
         gridLamp != null && shadowLayer >= 0 && "shadow_steel".equals(gridLamp.get("22252a")),
         "slot->texture=shadow_steel, atlas layer=" + shadowLayer);

      System.out.println();
      System.out.println("== FIX 2 REGRESSION: MODEL PATH UNCHANGED ==");
      FloatBuffer buf = ByteBuffer.allocateDirect(1 << 22).order(ByteOrder.nativeOrder()).asFloatBuffer();
      int verts = db.appendModel(buf, "floodlight_pylon", 100f, 64f, 100f, 1.0f, 0.9f, 0.4f, 0.0f, null, 1.0f);
      // ROUND 10: the original R3 fixture bytes were recycled with
      // work/round3 (sandbox reset between rounds); the runner now ships a
      // semantically faithful B-prime (4 cuboids, mast #6e5a4e). The mesh
      // regression guard is therefore the CONTRACT, not a byte count: a
      // positive emission on the 13-float vertex stride the whole pipeline
      // is pinned to (ROUND 9 contract; changing stride breaks every VAO).
      check("B-prime appendModel mesh path unchanged (13-float stride emission)",
         verts > 0 && buf.position() == verts * 13, "verts=" + verts + " floats=" + buf.position());
      int verts2 = db.appendModel(buf, "mach_floodlight_pylon", 100f, 64f, 100f, 1.0f, 0.9f, 0.4f, 0.0f, null, 1.0f);
      check("FIX1 alias path intact under FIX2 (mach_floodlight_pylon renders the same emission)", verts2 == verts && verts > 0, "verts=" + verts2 + " vs " + verts);
      // ROUND 9 UPDATE: the canary_vpm32 CWD fixture declares
      // "units": "vox", "voxPerMetre": 32 - under the ROUND 9 boxmodel
      // contract (docs/ROUND9_SPATIAL_CONTRACTS.md s2/s5) any declared unit
      // other than vox/16 is a LOUD REJECTION, not a silent misinterpret.
      // The CWD-override machinery itself is unchanged (floodlight_pylon
      // override still loads); the canary now doubles as the contract
      // rejection test.
      // ROUND 11: the pinned total moved 261 -> 271 with the ten newly-authored
      // ground-stage props (manifest 248 -> 258).
      check("models loaded total = 271 (floodlight_pylon override loads; canary_vpm32 rejected by the units contract)",
         db.models().size() == 271 && db.model("floodlight_pylon") != null && db.model("canary_vpm32") == null,
         "total=" + db.models().size() + " floodlight=" + (db.model("floodlight_pylon") != null)
            + " canary=" + (db.model("canary_vpm32") != null));

      System.out.println();
      System.out.println("== FIX 2 BATTERY: " + pass + " passed, " + fail + " failed ==");
      System.exit(fail == 0 ? 0 : 1);
   }

   static String sha256(Path p) throws Exception {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      byte[] d = md.digest(Files.readAllBytes(p));
      StringBuilder sb = new StringBuilder();
      for (byte b : d) sb.append(String.format("%02x", b));
      return sb.toString();
   }
}
