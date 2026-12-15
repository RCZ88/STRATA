import bf.game.BlockRegistry;
import bf.gfx.Atlas;
import bf.gfx.DesignBridge;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

/**
 * ROUND 4 FIX 1 battery: exact model-key lookup first, then explicit
 * MODEL_ALIASES fallback at the shared machine/kit render resolution path
 * + clear warning for unresolved keys.
 *
 * Scratch CWD layout (this dir is prepared by run_fix1_battery.sh):
 *   boxmodels/floodlight_pylon.json        = FIXTURE A bytes (legacy regression
 *                                             fixture, sha 3587dccb...) - the
 *                                             exact shipped deployment: block
 *                                             mach_floodlight_pylon (id 206)
 *                                             aliases onto this rig.
 *   textures/materials.txt, textures/*.png = not needed (classpath art)
 *
 * Boot sequence identical to the game (Main.java:178/463).
 */
public final class Fix1Battery {

   static int pass = 0, fail = 0;

   static void check(String name, boolean ok, String detail) {
      System.out.println((ok ? "PASS  " : "FAIL  ") + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
      if (ok) pass++; else fail++;
   }

   public static void main(String[] args) throws Exception {
      System.out.println("== ROUND 4 FIX 1 BATTERY (alias fallback at the render path) ==");
      System.out.println("user.dir = " + System.getProperty("user.dir"));

      // ---- exact input provenance ----
      Path modelPath = Path.of("boxmodels", "floodlight_pylon.json");
      System.out.println("model    " + modelPath.toAbsolutePath() + "  sha256=" + sha256(modelPath)
         + "  bytes=" + Files.size(modelPath));
      check("FIXTURE A bytes intact (legacy regression fixture)",
         sha256(modelPath).equals("3587dccbc6a0b430c93f6233f7d0aa2f0b6c36d3abe3e219c4fc6cd11e8f4f33"),
         "3587dccbc6a0b430c93f6233f7d0aa2f0b6c36d3abe3e219c4fc6cd11e8f4f33");

      // ---- boot: the real game sequence ----
      BlockRegistry.load();
      Atlas atlas = new Atlas();
      atlas.bake(BlockRegistry.get());
      DesignBridge db = new DesignBridge();
      db.loadAll();

      System.out.println();
      System.out.println("== FIXTURE A REGRESSION (must be unchanged by FIX 1) ==");
      DesignBridge.Model fa = db.model("floodlight_pylon");
      check("Fixture A loaded", fa != null, "");
      check("Fixture A cuboids=24 bones=6 clips=3",
         fa != null && fa.cuboids.size() == 24 && fa.bones.size() == 6 && fa.clips.size() == 3,
         "cuboids=" + fa.cuboids.size() + " bones=" + fa.bones.size() + " clips=" + fa.clips.size());
      double[] mn = {1e9, 1e9, 1e9}, mx = {-1e9, -1e9, -1e9};
      for (DesignBridge.Cuboid c : fa.cuboids)
         for (int k = 0; k < 3; k++) {
            mn[k] = Math.min(mn[k], Math.min(c.rFrom[k], c.rTo[k]));
            mx[k] = Math.max(mx[k], Math.max(c.rFrom[k], c.rTo[k]));
         }
      check("Fixture A bounds 2.000 x 7.000 x 2.000",
         Math.abs((mx[0] - mn[0]) - 2.0) < 1e-9 && Math.abs((mx[1] - mn[1]) - 7.0) < 1e-9 && Math.abs((mx[2] - mn[2]) - 2.0) < 1e-9,
         String.format("%.3f x %.3f x %.3f", mx[0] - mn[0], mx[1] - mn[1], mx[2] - mn[2]));

      FloatBuffer buf = ByteBuffer.allocateDirect(1 << 22).order(ByteOrder.nativeOrder()).asFloatBuffer();
      int faVerts = db.appendModel(buf, "floodlight_pylon", 100f, 64f, 100f, 1.0f, 0.9f, 0.4f, 0.0f, null, 1.0f);
      int faFloats = buf.position();
      check("Fixture A appendModel 696 verts / 9048 floats / 13.0 per vertex / 116 faces",
         faVerts == 696 && faFloats == 9048 && (faFloats / (double) faVerts) == 13.0 && faVerts / 6 == 116,
         "verts=" + faVerts + " floats=" + faFloats + " stride=" + (faFloats / (double) faVerts) + " faces=" + (faVerts / 6));
      // ROUND 9 UPDATE: this check used to assert the KNOWN GAP that v1
      // sockets objects were dropped by the engine ("still dropped, unchanged
      // by FIX 1"). ROUND 9 COMMIT B fixed exactly that gap - the adapter now
      // reads the schema's sockets objects - so the expectation flips to the
      // correct contract behaviour: the Fixture A sockets RESOLVE, and the
      // geometry (bounds/verts/faces above) is unchanged by it.
      check("Fixture A sockets RESOLVE (ROUND 9: v1 sockets objects are read)",
         fa.sockets.size() == 4
            && fa.sockets.containsKey("power_in")
            && fa.sockets.containsKey("interact_breaker")
            && fa.sockets.containsKey("light_target")
            && fa.sockets.containsKey("light_origin"),
         "sockets=" + fa.sockets.keySet());

      System.out.println();
      System.out.println("== FIX 1: ALIAS RESOLUTION AT THE RENDER PATH ==");
      // 1. mach_floodlight_pylon (block id 206) must now render the Fixture A rig.
      buf.clear();
      int pylonVerts = db.appendModel(buf, "mach_floodlight_pylon", 100f, 64f, 100f, 1.0f, 0.9f, 0.4f, 0.0f, null, 1.0f);
      check("FIX1-A appendModel('mach_floodlight_pylon') > 0 verts (was 0 before FIX 1)",
         pylonVerts > 0, "verts=" + pylonVerts);
      check("FIX1-A2 aliased render == exact-key render of the same rig (Fixture A, 696 verts)",
         pylonVerts == faVerts, pylonVerts + " vs " + faVerts);
      check("FIX1-A3 modelForRender('mach_floodlight_pylon') == model('floodlight_pylon') (exact key wins, alias only fallback)",
         db.modelForRender("mach_floodlight_pylon") == fa, "");

      // 2. mach_hv_relay_transformer (block id 205) must now render untitled_model_f942.
      DesignBridge.Model tr = db.model("untitled_model_f942");
      check("shipped rig 'untitled_model_f942' present", tr != null,
         "cuboids=" + (tr != null ? tr.cuboids.size() : -1));
      buf.clear();
      int trVerts = db.appendModel(buf, "mach_hv_relay_transformer", 100f, 64f, 100f, 1.0f, 0.9f, 0.4f, 0.0f, null, 1.0f);
      check("FIX1-B appendModel('mach_hv_relay_transformer') > 0 verts (was 0 before FIX 1)",
         trVerts > 0, "verts=" + trVerts);
      check("FIX1-B2 modelForRender('mach_hv_relay_transformer') == model('untitled_model_f942')",
         db.modelForRender("mach_hv_relay_transformer") == tr, "");
      int trNeed = tr != null ? tr.cuboids.size() * 36 * 13 : -1;
      check("FIX1-B3 capacity pre-check parity: modelForRender need (cuboids*36*13) >= floats written",
         tr != null && trNeed >= trVerts * 13, "need=" + trNeed + " floats, wrote=" + (trVerts * 13));

      // 3. block id level: Blocks.key(206/205) feed the machine path directly.
      int idPylon = BlockRegistry.get().id("mach_floodlight_pylon");
      int idTr = BlockRegistry.get().id("mach_hv_relay_transformer");
      check("block ids resolve (206/205 as shipped)", idPylon == 206 && idTr == 205,
         "mach_floodlight_pylon=" + idPylon + " mach_hv_relay_transformer=" + idTr);
      buf.clear();
      String blockKey = bf.game.Blocks.key(idPylon);
      int byBlockKey = db.appendModel(buf, blockKey, 0f, 0f, 0f, 1.0f, 1.0f, 1.0f, 0.0f, null, 1.0f);
      check("FIX1-C machine path key (Blocks.key(206)='" + blockKey + "') renders through the alias",
         byBlockKey == faVerts, "verts=" + byBlockKey);

      System.out.println();
      System.out.println("== FIX 1: UNRESOLVED-KEY WARNING (warn once, clearly) ==");
      PrintStream realErr = System.err;
      ByteArrayOutputStream cap1 = new ByteArrayOutputStream();
      System.setErr(new PrintStream(cap1, true));
      buf.clear();
      int bogusVerts = db.appendModel(buf, "no_such_model_anywhere", 0f, 0f, 0f, 1.0f, 1.0f, 1.0f, 0.0f, null, 1.0f);
      int bogusVerts2 = db.appendModel(buf, "no_such_model_anywhere", 0f, 0f, 0f, 1.0f, 1.0f, 1.0f, 0.0f, null, 1.0f);
      System.setErr(realErr);
      String cap = cap1.toString();
      long warnCount = cap.lines().count();
      check("FIX1-D unresolved key renders 0 verts", bogusVerts == 0 && bogusVerts2 == 0, "verts=" + bogusVerts);
      check("FIX1-D2 exactly ONE warning for the unresolved key (warn-once, no per-frame spam)",
         warnCount == 1, "stderr lines=" + warnCount + " :: " + cap.replace("\n", " | ").trim());
      check("FIX1-D3 warning names the key and says it renders nothing",
         cap.contains("no_such_model_anywhere") && cap.contains("renders NOTHING"), "");

      System.out.println();
      System.out.println("== BASELINE REGRESSION: MODEL COUNT + PLACEHOLDER BEHAVIOR UNCHANGED ==");
      // NOTE: this scratch has ONE CWD model (floodlight_pylon.json, replacing
      // the classpath key); the round-3 loader_run scratch had two (canary_vpm32
      // added +1 -> 262 there). For THIS layout the expected total was 261
      // through ROUND 10; ROUND 11 COMMIT 3 added the ten newly-authored
      // ground-stage props (manifest 248 -> 258), so the pinned total is now
      // 271 (270 classpath keys + the CWD floodlight_pylon override).
      check("models loaded total = 271 (270 classpath keys + CWD floodlight_pylon override; 261 pre-R11 + the 10 authored stage props)",
         db.models().size() == 271, "total=" + db.models().size());
      // The 13 placeholder machines keep their placeholder rigs (exact keys) - no new warnings from them.
      DesignBridge.Model ph = db.model("mach_rotary_drill");
      check("placeholder rigs still assigned by exact key (mach_rotary_drill)",
         ph != null && ph.name.contains("PLACEHOLDER"), "name=" + (ph != null ? ph.name : "null"));

      System.out.println();
      System.out.println("== FIX 1 BATTERY: " + pass + " passed, " + fail + " failed ==");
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
