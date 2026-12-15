import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.gfx.DesignBridge;
import bf.world.Chunk;
import bf.world.World;
import bf.world.gen.StructureLoader;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * ROUND 9 END-TO-END PRODUCTION VERIFICATION (task s8).
 * Headless, disposable in-memory world - never touches saves.
 *
 * 1. Production tree cell-exact: the real shipped tree_sluice_cedar_l (307
 *    cells) stamped through the real stampFlora path onto synthetic flat
 *    terrain; every world cell must equal the JSON cell (block id + form +
 *    orientation), empty bbox cells must stay air, base contacts must sit on
 *    solid terrain.
 * 2. Anchor displacement before/after: per shipped tree, old origin
 *    (anchor - w/2,d/2) vs new origin (anchor - authored/trunk): the world
 *    shift this round's anchor correction applies.
 * 3. Production boxmodel: wpn_rim_caster_mk1 JSON cuboids vs parsed model
 *    space (to = origin+size, vox*0.0625, +0.5 X/Z shift, Y unshifted).
 * 4. Fixture E FK: runtime bone chain vs an independent implementation of
 *    the editor's Three.js scene-graph composition, on exact coordinates.
 * 5. Sockets: authored v1 socket (armor footstep) resolves to bone pivot +
 *    offset*0.0625; the SOCKET_BONE_FALLBACK path still resolves.
 */
public class Round9E2E {

   public static void main(String[] args) throws Exception {
      String out = args.length > 0 ? args[0] : ".";
      Files.createDirectories(Paths.get(out));
      BlockRegistry.load();
      Map<String, Object> report = new LinkedHashMap<>();
      int failures = 0;
      failures += treeCellExact(report);
      failures += anchorDisplacement(report);
      failures += weaponBoxmodel(report);
      failures += fixtureE(report);
      failures += sockets(report);
      report.put("failures", failures);
      Files.write(Paths.get(out, "round9_e2e.json"),
         new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(report).getBytes());
      System.out.println("[r9-e2e] FAILURES=" + failures + " -> " + out + "/round9_e2e.json");
      if (failures > 0) {
         System.exit(1);
      }
   }

   // ----------------------------------------------------------- 1: tree E2E
   static int treeCellExact(Map<String, Object> report) throws Exception {
      World w = new World(1337L);
      StructureLoader sl = w.gen.landmarks;
      StructureLoader.Landmark lm = sl.get("tree_sluice_cedar_l");
      Chunk stamped = new Chunk(0, 0);
      int stone = Blocks.idOf("stone");
      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            for (int y = 0; y <= 63; y++) {
               stamped.setBlockRaw(x, y, z, stone);
            }
         }
      }
      w.map.put(Chunk.key(0, 0), stamped);
      // the new placement rule: origin = anchorCell - anchorLocal; anchor cell (2,2);
      // anchor local = trunk column (4,5) -> origin (2-4, 2-5) = (-2,-3); footprint
      // 12x11 -> x -2..9, z -3..7 all inside chunk (0,0).
      int[] trunk = lm.trunkColumn();
      int ax = 2 - trunk[0];
      int az = 2 - trunk[1];
      int ay = 64;   // flat terrain top 63, ground plane y=0 -> 63+1
      sl.stampFlora(lm, stamped, ax, ay, az);

      // JSON source of truth straight from the classpath asset
      String json = classpathText("/structures/tree_sluice_cedar_l.json");
      JsonObject root = new Gson().fromJson(json, JsonObject.class);
      JsonArray cells = root.getAsJsonArray("cells");

      // footing model: columns in the contact band extend their OWN bottom
      // material down through empty cells to the first solid block (R8/C2B
      // behaviour, depth-capped 12). Predict the extension against the
      // terrain-only control chunk, so the world diff must equal
      // JSON cells + predicted footing cells EXACTLY.
      Chunk control = new Chunk(0, 0);
      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            for (int y = 0; y <= 63; y++) {
               control.setBlockRaw(x, y, z, stone);
            }
         }
      }
      Set<Long> expected = new HashSet<>();
      Map<Long, int[]> expectedDef = new HashMap<>();   // WORLD packed key -> {block, shape}
      for (int i = 0; i < cells.size(); i++) {
         JsonObject c = cells.get(i).getAsJsonObject();
         JsonArray at = c.getAsJsonArray("at");
         int lx = at.get(0).getAsInt(), ly = at.get(1).getAsInt(), lz = at.get(2).getAsInt();
         long packed = c.get("packed").getAsLong();
         int mat = (int) (packed & 0xFFFFL);
         int form = (int) ((packed >> 16) & 63L);
         int orient = (int) ((packed >> 22) & 255L);
         int block = lm.matBlocks[mat];
         int wx = ax + lx, wy = ay + ly, wz = az + lz;
         if (wx < 0 || wx > 15 || wz < 0 || wz > 15) continue;
         long k = ((long) wx << 40) | ((long) wy << 20) | (long) wz;
         expected.add(k);
         expectedDef.put(k, new int[]{block, form > 0 && form <= 12 ? (form | (orient & 63) << 6) : 0});
      }
      Map<Integer, Integer> colBottom = new HashMap<>();
      Map<Integer, Integer> colBlock = new HashMap<>();
      int minY = Integer.MAX_VALUE;
      for (int i = 0; i < lm.count; i++) {
         int col = lm.cellX[i] * lm.d + lm.cellZ[i];
         int b = lm.matBlocks[lm.cellMat[i] & 255];
         minY = Math.min(minY, lm.cellY[i]);
         if (!colBottom.containsKey(col) || lm.cellY[i] < colBottom.get(col)) {
            colBottom.put(col, lm.cellY[i]);
            colBlock.put(col, b);
         }
      }
      for (Map.Entry<Integer, Integer> e : colBottom.entrySet()) {
         int col = e.getKey();
         int lx = col / lm.d, lz = col % lm.d;
         int bottomLy = e.getValue();
         int bandLo = lm.hasGroundPlane ? lm.groundPlaneY : minY;
         if (bottomLy < bandLo || bottomLy > bandLo + 3) continue;
         if (lm.hasContact) {
            boolean inC = false;
            for (int ci = 0; ci < lm.contactXZ.length; ci += 2) {
               if (lm.contactXZ[ci] == lx && lm.contactXZ[ci + 1] == lz) { inC = true; break; }
            }
            if (!inC) continue;
         }
         int b = colBlock.get(col);
         for (int depth = 0; depth < 12; depth++) {
            int wy = ay + bottomLy - 1 - depth;
            if (wy <= 0) break;
            int wx = ax + lx, wz = az + lz;
            if (wx < 0 || wx > 15 || wz < 0 || wz > 15) break;
            int cb = control.getBlock(wx, wy, wz);
            if (cb != 0 && Blocks.solid(cb) && !Blocks.liquid(cb)) break;
            long k = ((long) wx << 40) | ((long) wy << 20) | (long) wz;
            if (!expected.contains(k)) {
               expected.add(k);
               expectedDef.put(k, new int[]{b, 0});
            }
         }
      }

      // world must equal expected EXACTLY: every expected cell present with
      // the right block+shape, and NO other non-air cell anywhere in the
      // chunk above terrain (empty bbox space stays empty, no stray writes).
      int wrongId = 0, wrongShape = 0, missing = 0, extra = 0;
      List<String> wrongDetail = new ArrayList<>();
      Set<Long> seen = new HashSet<>();
      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 256; y++) {
               int gotBlock = stamped.getBlock(x, y, z);
               int ctrl = control.getBlock(x, y, z);
               long k = ((long) x << 40) | ((long) y << 20) | (long) z;
               if (gotBlock == ctrl) continue;   // unchanged terrain
               int[] def = expectedDef.get(k);
               if (def == null) {
                  extra++;
                  if (wrongDetail.size() < 8) wrongDetail.add("EXTRA cell x" + x + " y" + y + " z" + z + " id " + gotBlock);
                  continue;
               }
               seen.add(k);
               if (gotBlock != def[0]) {
                  wrongId++;
                  if (wrongDetail.size() < 8) wrongDetail.add("id cell x" + x + " y" + y + " z" + z + " want " + def[0] + " got " + gotBlock);
               } else if (stamped.getShape(x, y, z) != def[1]) {
                  wrongShape++;
                  if (wrongDetail.size() < 8) wrongDetail.add("shape cell x" + x + " y" + y + " z" + z + " want " + def[1] + " got " + stamped.getShape(x, y, z));
               }
            }
         }
      }
      for (Long k : expectedDef.keySet()) {
         if (!seen.contains(k)) {
            missing++;
            if (wrongDetail.size() < 8) wrongDetail.add("MISSING cell " + (k >> 40) + "," + ((k >> 20) & 0xFFFFF) + "," + (k & 0xFFFFF));
         }
      }
      int jsonWorldCells = 0;
      for (Long k : expectedDef.keySet()) {
         if ((int) ((k >> 20) & 0xFFFFF) >= ay) jsonWorldCells++;
      }
      report.put("json_world_cells_in_chunk", jsonWorldCells);

      // grounding: CONTACT-BAND columns only (canopy/branch columns may
      // legitimately overhang - the contract grounds the base band). For each
      // contact column the block below its lowest cell (after footing) must
      // be solid terrain in the control chunk.
      int floatingContacts = 0;
      Map<Integer, Integer> colLowestWorld = new HashMap<>();   // wx*16+wz -> lowest world y
      for (Map.Entry<Integer, Integer> e2 : colBottom.entrySet()) {
         int lx = e2.getKey() / lm.d, lz = e2.getKey() % lm.d;
         int bottomLy = e2.getValue();
         int bandLo = lm.hasGroundPlane ? lm.groundPlaneY : minY;
         if (bottomLy < bandLo || bottomLy > bandLo + 3) continue;
         if (lm.hasContact) {
            boolean inC = false;
            for (int ci = 0; ci < lm.contactXZ.length; ci += 2) {
               if (lm.contactXZ[ci] == lx && lm.contactXZ[ci + 1] == lz) { inC = true; break; }
            }
            if (!inC) continue;
         }
         int wx = ax + lx, wz = az + lz;
         if (wx < 0 || wx > 15 || wz < 0 || wz > 15) continue;
         // lowest in-chunk expected cell of this column
         int lowest = Integer.MAX_VALUE;
         for (Long k : expected) {
            if ((int) (k >> 40) == wx && (int) (k & 0xFFFFF) == wz) lowest = Math.min(lowest, (int) ((k >> 20) & 0xFFFFF));
         }
         if (lowest == Integer.MAX_VALUE) continue;
         int cb = control.getBlock(wx, lowest - 1, wz);
         if (!(cb != 0 && Blocks.solid(cb) && !Blocks.liquid(cb))) floatingContacts++;
      }

      Map<String, Object> m = new LinkedHashMap<>();
      m.put("structure", "tree_sluice_cedar_l");
      m.put("json_cells", cells.size());
      m.put("expected_world_cells", expectedDef.size());
      m.put("wrong_id", wrongId);
      m.put("wrong_shape", wrongShape);
      m.put("missing", missing);
      m.put("extra", extra);
      m.put("floating_contacts", floatingContacts);
      m.put("origin", ax + "," + ay + "," + az);
      m.put("anchor_local", trunk[0] + "," + trunk[1]);
      m.put("anchor_world_cell", (ax + trunk[0]) + "," + (az + trunk[1]));
      m.put("detail", wrongDetail);
      report.put("tree_cell_exact", m);
      System.out.println("[r9-e2e] tree cell-exact: expected " + expectedDef.size() + " (json " + cells.size()
         + " + footing) wrongId=" + wrongId + " wrongShape=" + wrongShape + " missing=" + missing
         + " extra=" + extra + " floatingContacts=" + floatingContacts);
      return wrongId + wrongShape + missing + extra + floatingContacts + wrongDetail.size();
   }

   // -------------------------------------------------- 2: anchor displacement
   static int anchorDisplacement(Map<String, Object> report) {
      World w = new World(1337L);
      StructureLoader sl = w.gen.landmarks;
      List<Map<String, Object>> rows = new ArrayList<>();
      int maxDisp = 0;
      for (StructureLoader.Landmark lm : sl.all()) {
         if (!lm.key.startsWith("tree_")) continue;
         int[] trunk = lm.trunkColumn();
         int dx = trunk[0] - lm.w / 2;
         int dz = trunk[1] - lm.d / 2;
         maxDisp = Math.max(maxDisp, Math.abs(dx) + Math.abs(dz));
         Map<String, Object> r = new LinkedHashMap<>();
         r.put("key", lm.key);
         r.put("size", lm.w + "x" + lm.d);
         r.put("trunk", trunk[0] + "," + trunk[1]);
         r.put("old_origin_offset", (-lm.w / 2) + "," + (-lm.d / 2));
         r.put("new_origin_offset", (-trunk[0]) + "," + (-trunk[1]));
         r.put("shift_blocks", dx + "," + dz);
         rows.add(r);
         System.out.printf("[r9-e2e] anchor %s size=%dx%d trunk=(%d,%d) shift=(%+d,%+d)%n",
            lm.key, lm.w, lm.d, trunk[0], trunk[1], dx, dz);
      }
      report.put("anchor_displacement", rows);
      report.put("anchor_max_manhattan_shift", maxDisp);
      return 0;
   }

   // ----------------------------------------------------- 3: weapon boxmodel
   static int weaponBoxmodel(Map<String, Object> report) throws Exception {
      DesignBridge db = new DesignBridge();
      db.loadAll();
      String key = "wpn_rim_caster_mk1";
      DesignBridge.Model m = db.model(key);
      if (m == null) {
         report.put("weapon_boxmodel", "MODEL MISSING");
         return 1;
      }
      JsonObject root = new Gson().fromJson(classpathText("/boxmodels/" + key + ".json"), JsonObject.class);
      int checked = 0, bad = 0;
      List<String> badDetail = new ArrayList<>();
      List<String> shown = new ArrayList<>();
      for (DesignBridge.Cuboid c : m.cuboids) {
         // find its JSON cube (same order: bones in order, cubes in order)
         break;
      }
      // iterate JSON in the same order the parser produced cuboids
      List<double[]> sizes = new ArrayList<>();
      List<double[]> origins = new ArrayList<>();
      for (var be : root.getAsJsonArray("bones")) {
         JsonObject b = be.getAsJsonObject();
         for (var ce : b.getAsJsonArray("cubes")) {
            JsonObject c = ce.getAsJsonObject();
            double[] o = arr(c.getAsJsonArray("origin"));
            double[] s = arr(c.getAsJsonArray("size"));
            origins.add(o);
            sizes.add(s);
         }
      }
      if (sizes.size() != m.cuboids.size()) {
         report.put("weapon_boxmodel", "CUBE COUNT MISMATCH json=" + sizes.size() + " parsed=" + m.cuboids.size());
         return 1;
      }
      double shift = m.entityAnchored ? 0.0 : 0.5;
      for (int i = 0; i < sizes.size(); i++) {
         DesignBridge.Cuboid c = m.cuboids.get(i);
         double[] o = origins.get(i), s = sizes.get(i);
         boolean ok = true;
         for (int a = 0; a < 3; a++) {
            double wantFrom = o[a] * 0.0625 + (a == 1 ? 0.0 : shift);
            double wantTo = (o[a] + s[a]) * 0.0625 + (a == 1 ? 0.0 : shift);
            if (Math.abs(c.from[a] - wantFrom) > 1e-9 || Math.abs(c.to[a] - wantTo) > 1e-9) ok = false;
         }
         if (shown.size() < 3) {
            shown.add("cube" + i + " origin=" + Arrays.toString(o) + " size=" + Arrays.toString(s)
               + " -> from=" + Arrays.toString(c.from) + " to=" + Arrays.toString(c.to));
         }
         if (!ok) {
            bad++;
            if (badDetail.size() < 6) badDetail.add("cube " + i + " from=" + Arrays.toString(c.from) + " to=" + Arrays.toString(c.to));
         }
         checked++;
      }
      Map<String, Object> r = new LinkedHashMap<>();
      r.put("model", key);
      r.put("cuboids_checked", checked);
      r.put("violations", bad);
      r.put("samples", shown);
      r.put("detail", badDetail);
      r.put("entity_anchored", m.entityAnchored);
      report.put("weapon_boxmodel", r);
      System.out.println("[r9-e2e] weapon boxmodel: " + checked + " cuboids checked, " + bad + " violations");
      return bad;
   }

   // --------------------------------------------------------- 4: Fixture E
   static int fixtureE(Map<String, Object> report) {
      DesignBridge db = new DesignBridge();
      String json = "{ \"format\": \"designbridge.boxmodel.v1\", \"name\": \"r9_fixture_e\",\n"
         + "  \"bones\": [\n"
         + "    { \"name\": \"root\", \"parent\": null, \"pivot\": [8, 0, 0], \"cubes\": [\n"
         + "        { \"origin\": [4, 0, -2], \"size\": [8, 4, 4], \"color\": \"#8C8982\" } ] },\n"
         + "    { \"name\": \"arm\", \"parent\": \"root\", \"pivot\": [16, 4, 0], \"cubes\": [\n"
         + "        { \"origin\": [14, 2, -1], \"size\": [4, 2, 2], \"color\": \"#41e0ff\" } ] }\n"
         + "  ],\n"
         + "  \"animations\": { \"idle\": { \"loop\": true, \"keys\": [\n"
         + "      { \"t\": 0, \"bone\": \"root\", \"rot\": [0, 90, 0], \"pos\": [0, 0, 0] },\n"
         + "      { \"t\": 0, \"bone\": \"arm\", \"rot\": [0, 0, 45], \"pos\": [1, 0, 0] }\n"
         + "  ] } } }";
      DesignBridge.Model m = db.parseJson(json, "r9_fixture_e");
      Map<String, float[]> pose = new HashMap<>();
      Map<String, float[]> ev = DesignBridge.evalClip(m.clips.get("idle"), 0.0F, pose);
      // probe point: the arm cube's min corner (14,2,-1) vox -> model-space blocks
      double[] pModel = {14 * 0.0625 + 0.5, 2 * 0.0625, -1 * 0.0625 + 0.5};
      double[] got = db.debugBoneChainPoint(m, "arm", pModel.clone(), ev);

      // independent EDITOR reference: Three.js scene-graph composition.
      // geometry translated by -pivot; bone group at (pivot - parentPivot);
      // rotations about the bone's own origin (its pivot), parent applied outside.
      double pvRootX = 8 * 0.0625 + 0.5, pvRootY = 0.0, pvRootZ = 0.5;
      double pvArmX = 16 * 0.0625 + 0.5, pvArmY = 4 * 0.0625, pvArmZ = 0.5;
      double px = pModel[0], py = pModel[1], pz = pModel[2];
      // 1) child frame: rotate p - pvArm by arm rot (z=45 deg), then place in
      //    root frame at (pvArm - pvRoot), then add arm pos (in root frame).
      double[] a1 = rotZ(px - pvArmX, py - pvArmY, pz - pvArmZ, 45);
      a1[0] += pvArmX - pvRootX + 1 * 0.0625;
      a1[1] += pvArmY - pvRootY;
      a1[2] += pvArmZ - pvRootZ;
      // 2) root frame: rotate by root rot (y=90), then translate to world by pvRoot.
      double[] a2 = rotY(a1[0], a1[1], a1[2], 90);
      a2[0] += pvRootX;
      a2[1] += pvRootY;
      a2[2] += pvRootZ;

      double maxDiff = Math.max(Math.abs(got[0] - a2[0]), Math.max(Math.abs(got[1] - a2[1]), Math.abs(got[2] - a2[2])));

      // ALSO the unposed probe (no pose -> static): parser-space corner.
      double[] gotStatic = db.debugBoneChainPoint(m, "arm", pModel.clone(), new HashMap<>());

      // multi-axis key check: give the arm a rot with all three axes and
      // compare against the EDITOR convention (three.js Euler 'XYZ' =
      // Rx.Ry.Rz applied to the point) implemented independently here.
      double[] gotMulti = db.debugBoneChainPoint(m, "arm", pModel.clone(), new HashMap<>() {
         {
            put("arm", new float[]{30, 45, 60, 0, 0, 0});   // rot X=30, Y=45, Z=60 degrees
         }
      });
      // editor: p' = Rx(30).Ry(45).Rz(60) . (p - pvArm) + pvArm (no parent pose)
      double[] q = rotZ(pModel[0] - pvArmX, pModel[1] - pvArmY, pModel[2] - pvArmZ, 60);
      q = rotY(q[0], q[1], q[2], 45);
      q = rotX(q[0], q[1], q[2], 30);
      double[] wantMulti = {q[0] + pvArmX, q[1] + pvArmY, q[2] + pvArmZ};
      double multiDiff = Math.max(Math.abs(gotMulti[0] - wantMulti[0]),
         Math.max(Math.abs(gotMulti[1] - wantMulti[1]), Math.abs(gotMulti[2] - wantMulti[2])));

      Map<String, Object> r = new LinkedHashMap<>();
      r.put("probe_point_modelspace", Arrays.toString(pModel));
      r.put("runtime_fk", Arrays.toString(got));
      r.put("editor_reference_fk", Arrays.toString(a2));
      r.put("max_abs_diff", maxDiff);
      r.put("static_fk", Arrays.toString(gotStatic));
      r.put("multi_axis_runtime", Arrays.toString(gotMulti));
      r.put("multi_axis_editor_XYZ", Arrays.toString(wantMulti));
      r.put("multi_axis_max_diff", multiDiff);
      r.put("tolerance", 1e-9);
      report.put("fixture_e_hierarchical_fk", r);
      System.out.println("[r9-e2e] fixture E: runtime " + Arrays.toString(got) + " editor " + Arrays.toString(a2) + " maxDiff=" + maxDiff);
      System.out.println("[r9-e2e] fixture E multi-axis: runtime " + Arrays.toString(gotMulti) + " editor " + Arrays.toString(wantMulti) + " maxDiff=" + multiDiff);
      return (maxDiff <= 1e-9 && multiDiff <= 1e-9) ? 0 : 1;
   }

   static double[] rotX(double x, double y, double z, double deg) {
      double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
      return new double[]{x, y * c - z * s, y * s + z * c};
   }

   static double[] rotZ(double x, double y, double z, double deg) {
      double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
      return new double[]{x * c - y * s, x * s + y * c, z};
   }

   static double[] rotY(double x, double y, double z, double deg) {
      double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
      return new double[]{x * c + z * s, y, -x * s + z * c};
   }

   // ------------------------------------------------------------ 5: sockets
   static int sockets(Map<String, Object> report) throws Exception {
      DesignBridge db = new DesignBridge();
      db.loadAll();
      int fails = 0;
      // authored v1 socket: armor_bathysphere_mk2_boots foot_step_l = boot_l_anchor + offset [0,0,-5]
      String key = "armor_bathysphere_mk2_boots";
      DesignBridge.Model m = db.model(key);
      JsonObject root = new Gson().fromJson(classpathText("/boxmodels/" + key + ".json"), JsonObject.class);
      JsonObject sock = root.getAsJsonObject("sockets").getAsJsonObject("foot_step_l");
      double[] off = arr(sock.getAsJsonArray("offset"));
      String bone = sock.get("bone").getAsString();
      double[] bonePivot = null;
      for (var be : root.getAsJsonArray("bones")) {
         JsonObject b = be.getAsJsonObject();
         if (b.get("name").getAsString().equals(bone)) {
            double[] pv = arr(b.getAsJsonArray("pivot"));
            // ROUND 12: armor_* rigs were reclassified entity-anchored (they
            // are rendered at entity positions; the +0.5 block-space shift
            // made every armor piece render 0.5 m off its entity). The
            // authored-socket expectation follows the corrected semantics:
            // entity rigs parse pivots WITHOUT the block-space +0.5.
            boolean varEnt = "armor_bathysphere_mk2_boots".startsWith("armor_");
            double varShift = varEnt ? 0.0 : 0.5;
            bonePivot = new double[]{pv[0] * 0.0625 + varShift, pv[1] * 0.0625, pv[2] * 0.0625 + varShift};
         }
      }
      double[] want = bonePivot == null ? null
         : new double[]{bonePivot[0] + off[0] * 0.0625, bonePivot[1] + off[1] * 0.0625, bonePivot[2] + off[2] * 0.0625};
      double[] got = m.sockets.get("foot_step_l");
      boolean sockOk = want != null && got != null
         && Math.abs(got[0] - want[0]) < 1e-9 && Math.abs(got[1] - want[1]) < 1e-9 && Math.abs(got[2] - want[2]) < 1e-9;
      Map<String, Object> r1 = new LinkedHashMap<>();
      r1.put("socket", key + ":foot_step_l");
      r1.put("bone", bone);
      r1.put("expected", want == null ? null : Arrays.toString(want));
      r1.put("parsed", got == null ? null : Arrays.toString(got));
      r1.put("ok", sockOk);
      report.put("authored_socket", r1);
      if (!sockOk) fails++;
      System.out.println("[r9-e2e] authored socket: expected " + Arrays.toString(want) + " parsed " + Arrays.toString(got));

      // SOCKET_BONE_FALLBACK path (kiln_warden weakpoint_drum) unchanged
      boolean fbOk = db.socketResolves("kiln_warden", "weakpoint_drum");
      report.put("socket_bone_fallback_resolves", fbOk);
      if (!fbOk) fails++;
      return fails;
   }

   static double[] arr(JsonArray a) {
      return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
   }

   static String classpathText(String path) throws Exception {
      try (InputStream in = Round9E2E.class.getResourceAsStream(path)) {
         return new String(in.readAllBytes(), StandardCharsets.UTF_8);
      }
   }
}
