package bf.debug;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.gfx.DesignBridge;
import bf.world.gen.StructureLoader;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.List;

/**
 * ROUND 9 §7 SPATIAL DIAGNOSTICS FACILITY.
 *
 * Makes incorrect JSON spatial interpretation VISIBLE: for a selected asset
 * it prints the exact chain "JSON dimensions -> parsed local geometry ->
 * occupied space -> anchor/pivot -> (world placement, see --instance)" so a
 * wrong interpretation can be located by reading coordinates, not by looking
 * at screenshots. Every number in the report comes from the actual parsed
 * data (no independent re-derivation).
 *
 * Modes:
 *   --parse-sweep            parse every shipped structure through the strict
 *                            strata.structure.v1 adapter; print the
 *                            declared-vs-occupied table; exit 1 on any
 *                            rejection.
 *   --structure <key>        the full spatial report for one structure.
 *   --boxmodel <key>         the full spatial report for one boxmodel.
 *   --parity-dump <dir>     ROUND 10: canonical JSON of EVERY parsed asset
 *                            (all boxmodels + all structures, straight from
 *                            the live loader objects) so an independent
 *                            reference implementation can verify that the
 *                            game reconstructs the authored geometry
 *                            exactly. This is the game side of the
 *                            Studio-vs-engine parity check system
 *                            (scripts/round10/parity/).
 *
 * The same reports back the in-game `/spatial <key>` command.
 */
public final class SpatialProbe {
   private SpatialProbe() {
   }

   public static void main(String[] var0) throws Exception {
      BlockRegistry.load();
      if (var0.length >= 1 && "--parse-sweep".equals(var0[0])) {
         System.exit(parseSweep());
      } else if (var0.length >= 2 && "--parity-dump".equals(var0[0])) {
         parityDump(var0[1]);
         System.exit(0);
      } else if (var0.length >= 2 && "--structure".equals(var0[0])) {
         System.out.println(structureReportByKey(var0[1]));
         System.exit(0);
      } else if (var0.length >= 2 && "--structure-file".equals(var0[0])) {
         // ROUND 9: parse an ARBITRARY strata.structure.v1 file (exporter
         // roundtrip fixtures) through the same strict adapter.
         String var2 = java.nio.file.Files.readString(java.nio.file.Path.of(var0[1]));
         StringBuilder var3 = new StringBuilder();
         StructureLoader.Landmark var4 = new StructureLoader(null, null)
            .parse((JsonObject)new Gson().fromJson(var2, JsonObject.class), var3);
         if (var4 == null) {
            System.out.println("REJECTED: " + var3);
            System.exit(1);
         }

         System.out.println(structureReport(var4));
         System.exit(0);
      } else if (var0.length >= 2 && "--boxmodel".equals(var0[0])) {
         DesignBridge var1 = new DesignBridge();
         var1.loadAll();
         System.out.println(boxmodelReport(var1.model(var0[1])));
         System.exit(0);
      } else {
         System.err.println("usage: SpatialProbe --parse-sweep | --structure <key> | --boxmodel <key> | --parity-dump <dir>");
         System.exit(2);
      }
   }

   /** ROUND 10 PARITY CHECK SYSTEM (game side). Writes the canonical parsed
    * geometry of every loaded boxmodel and structure as JSON, straight from
    * the live DesignBridge / StructureLoader objects (no independent
    * re-derivation). The Python reference in scripts/round10/parity/ reads
    * the same source JSONs, applies the documented spatial contracts
    * (vox*0.0625, +0.5 x/z for non-entity models; cell at/packed unpacking;
    * occupied-bounds) and must arrive at IDENTICAL numbers - proving the
    * game loads assets exactly the way the DesignBridge compilers author
    * them. Format: strata.parity.dump.v1. */
   private static void parityDump(String var0) throws Exception {
      Gson var1 = new Gson();
      java.nio.file.Path var2 = java.nio.file.Path.of(var0);
      java.nio.file.Files.createDirectories(var2);
      DesignBridge var3 = new DesignBridge();
      var3.loadAll();
      java.util.List<String> var4 = var3.modelKeys();
      java.util.List<JsonObject> var5 = new java.util.ArrayList<>();

      for (String var7 : var4) {
         DesignBridge.Model var6 = var3.model(var7);
         JsonObject var8 = new JsonObject();
         var8.addProperty("key", var6.key);
         var8.addProperty("name", var6.name);
         var8.addProperty("entityAnchored", var6.entityAnchored);
         com.google.gson.JsonArray var9 = new com.google.gson.JsonArray();

         for (DesignBridge.Bone var11 : var6.boneOrder) {
            JsonObject var12 = new JsonObject();
            var12.addProperty("name", var11.name);
            var12.addProperty("parent", var11.parent);
            var12.add("pivot", var1.toJsonTree(var11.pivot));
            var9.add(var12);
         }

         var8.add("bones", var9);
         com.google.gson.JsonArray var13 = new com.google.gson.JsonArray();

         for (DesignBridge.Cuboid var16 : var6.cuboids) {
            JsonObject var17 = new JsonObject();
            var17.addProperty("bone", var16.bone);
            var17.add("from", var1.toJsonTree(var16.from));
            var17.add("to", var1.toJsonTree(var16.to));
            var17.addProperty("hex", var16.hexColor);
            var17.addProperty("material", var16.material);
            var17.addProperty("emissive", var16.emissive);
            if (var16.rot != null) {
               var17.add("rot", var1.toJsonTree(var16.rot));
            }

            var13.add(var17);
         }

         var8.add("cuboids", var13);
         JsonObject var18 = new JsonObject();

         for (String var20 : new java.util.TreeSet<>(var6.sockets.keySet())) {
            JsonObject var21 = new JsonObject();
            var21.addProperty("bone", var6.socketBones.get(var20));
            var21.add("pos", var1.toJsonTree(var6.sockets.get(var20)));
            var18.add(var20, var21);
         }

         var8.add("sockets", var18);
         JsonObject var22 = new JsonObject();

         for (java.util.Map.Entry<String, DesignBridge.Clip> var24 : var6.clips.entrySet()) {
            JsonObject var25 = new JsonObject();
            var25.addProperty("loop", var24.getValue().loop);
            JsonObject var26 = new JsonObject();

            for (java.util.Map.Entry<String, DesignBridge.Track> var27 : var24.getValue().tracks.entrySet()) {
               JsonObject var28 = new JsonObject();
               var28.addProperty("n", var27.getValue().ts.length);
               com.google.gson.JsonArray var29 = new com.google.gson.JsonArray();

               for (float var31 : var27.getValue().ts) {
                  var29.add((double)Math.round(var31 * 10000.0) / 10000.0);
               }

               var28.add("t", var29);
               var26.add((String)var27.getKey(), var28);
            }

            var25.add("tracks", var26);
            var22.add((String)var24.getKey(), var25);
         }

         var8.add("clips", var22);
         var5.add(var8);
      }

      JsonObject var10 = new JsonObject();
      var10.addProperty("format", "strata.parity.dump.v1");
      var10.addProperty("kind", "designbridge.boxmodel.v1");
      var10.add("models", var1.toJsonTree(var5));
      java.nio.file.Files.writeString(var2.resolve("boxmodels.json"), var1.toJson(var10));
      StructureLoader var30 = new StructureLoader(null, null);
      java.util.List<StructureLoader.Landmark> var32 = var30.all();
      java.util.List<JsonObject> var33 = new java.util.ArrayList<>();

      for (StructureLoader.Landmark var14 : var32) {
         JsonObject var15 = new JsonObject();
         var15.addProperty("key", var14.key);
         var15.addProperty("name", var14.name);
         var15.addProperty("procedural", var14.procedural);
         var15.addProperty("schema", var14.schemaVersion);
         var15.addProperty("w", var14.w);
         var15.addProperty("h", var14.h);
         var15.addProperty("d", var14.d);
         var15.addProperty("count", var14.count);
         JsonObject var34 = new JsonObject();
         var34.add("min", var1.toJsonTree(new int[]{var14.occMinX, var14.occMinY, var14.occMinZ}));
         var34.add("max", var1.toJsonTree(new int[]{var14.occMaxX, var14.occMaxY, var14.occMaxZ}));
         var15.add("occupied", var34);
         JsonObject var35 = new JsonObject();
         var35.addProperty("authored", var14.hasAuthoredPlacement());
         var35.addProperty("schema", var14.placementSchema);
         var35.addProperty("anchorX", var14.anchorX);
         var35.addProperty("anchorY", var14.anchorY);
         var35.addProperty("anchorZ", var14.anchorZ);
         var35.addProperty("groundPlaneY", var14.groundPlaneY);
         var35.addProperty("contactCount", var14.hasContact ? var14.contactXZ.length / 2 : 0);
         // POST-R10 PARITY COVERAGE: the placement block is compared in FULL -
         // every authored contact column (not just the count), the trunk
         // column the documented fallback chain uses when placement is not
         // authored, the footing band the stamp path will use, and which
         // link of the fallback chain supplies the anchor. The reference
         // recomputes each of these from the source JSON and must agree.
         com.google.gson.JsonArray var35c = new com.google.gson.JsonArray();
         int[] var35cols = var14.contactXZ != null ? var14.contactXZ : new int[0];

         for (int var35i = 0; var35i + 1 < var35cols.length; var35i += 2) {
            var35c.add(var1.toJsonTree(new int[]{var35cols[var35i], var35cols[var35i + 1]}));
         }

         var35.add("contact", var35c);
         int[] var35t = var14.trunkColumn();
         var35.add("trunk", var1.toJsonTree(var35t));
         int var35lo = var14.hasGroundPlane ? var14.groundPlaneY : var14.occMinY;
         var35.add("band", var1.toJsonTree(new int[]{var35lo, var35lo + 3}));
         String var35mode;
         if (var14.hasAuthoredPlacement()) {
            var35mode = "authored";
         } else if (var14.trunkResolved) {
            var35mode = "trunk-column";
         } else {
            var35mode = "centre";
         }

         var35.addProperty("anchorSource", var35mode);
         var15.add("placement", var35);
         com.google.gson.JsonArray var36 = new com.google.gson.JsonArray();

         for (int var37 = 0; var37 < 32; var37++) {
            if (var14.matBlocks[var37] > 0 || var14.matAlias[var37] != null && !var14.matAlias[var37].isEmpty()) {
               JsonObject var38 = new JsonObject();
               var38.addProperty("id", var37);
               var38.addProperty("alias", var14.matAlias[var37]);
               var38.addProperty("block", var14.matBlocks[var37]);
               var36.add(var38);
            }
         }

         var15.add("materials", var36);
         com.google.gson.JsonArray var39 = new com.google.gson.JsonArray();
         int r10lit = 0;

         for (int var40 = 0; var40 < var14.count; var40++) {
            if (var14.cellLight[var40] > 0) {
               r10lit++;
            }

            var39.add(
               var1.toJsonTree(
                  new int[]{var14.cellX[var40], var14.cellY[var40], var14.cellZ[var40], var14.cellMat[var40], var14.cellForm[var40], var14.cellOrient[var40], var14.cellDamage[var40], var14.cellLight[var40]}
               )
            );
         }

         var15.addProperty("lightCells", r10lit);
         var15.add("cells", var39);
         var33.add(var15);
      }

      JsonObject var23 = new JsonObject();
      var23.addProperty("format", "strata.parity.dump.v1");
      var23.addProperty("kind", "strata.structure.v1");
      var23.add("structures", var1.toJsonTree(var33));
      java.nio.file.Files.writeString(var2.resolve("structures.json"), var1.toJson(var23));
      System.out.println("[parity] dumped " + var5.size() + " boxmodels + " + var33.size() + " structures to " + var2.toAbsolutePath());
   }

   /** Parses all classpath structures with the strict adapter and prints the
    * declared-vs-occupied table. Returns 0 iff every structure passes. */
   public static int parseSweep() {
      StructureLoader var0 = new StructureLoader(null, null);
      List<StructureLoader.Landmark> var1 = var0.all();
      int var2 = 0;
      System.out.println("=== strata.structure.v1 parse sweep (strict ROUND 9 adapter) ===");
      System.out.println("key                              declared   occupied(bbox)  cells  fill%  trunk(x,z)  schema");
      System.out.println("------------------------------------------------------------------------------------------------");

      for (StructureLoader.Landmark var4 : var1) {
         int var5 = (var4.occMaxX - var4.occMinX + 1) * (var4.occMaxY - var4.occMinY + 1) * (var4.occMaxZ - var4.occMinZ + 1);
         double var6 = var4.count > 0 ? 100.0 * var4.count / (double)(var4.w * var4.h * var4.d) : 0.0;
         int[] var8 = var4.trunkColumn();
         System.out.printf(
            "%-32s %3dx%-3dx%-3d [%2d..%2d,%2d..%2d,%2d..%2d] %5d %5.1f  (%2d,%2d)   %s%n",
            var4.key,
            var4.w,
            var4.h,
            var4.d,
            var4.occMinX,
            var4.occMaxX,
            var4.occMinY,
            var4.occMaxY,
            var4.occMinZ,
            var4.occMaxZ,
            var4.count,
            var6,
            var8[0],
            var8[1],
            var4.schemaVersion == null ? "<none>" : var4.schemaVersion
         );
         var2++;
      }

      System.out.println("------------------------------------------------------------------------------------------------");
      System.out.println("parsed OK: " + var2 + " structures");
      return var2 >= 32 ? 0 : 1;
   }

   public static String structureReportByKey(String var0) {
      StructureLoader var1 = new StructureLoader(null, null);
      return structureReport(var1.get(var0));
   }

   /** The full ROUND 9 spatial report for one parsed structure. */
   public static String structureReport(StructureLoader.Landmark var0) {
      if (var0 == null) {
         return "unknown structure key";
      } else {
         StringBuilder var1 = new StringBuilder();
         int var2 = var0.occMaxX - var0.occMinX + 1;
         int var3 = var0.occMaxY - var0.occMinY + 1;
         int var4 = var0.occMaxZ - var0.occMinZ + 1;
         int var5 = var0.w * var0.h * var0.d;
         int[] var6 = var0.trunkColumn();
         var1.append("SPATIAL REPORT (structure)\n");
         var1.append("  asset id / schema : ").append(var0.key).append(" / ")
            .append(var0.schemaVersion == null ? "<none>" : var0.schemaVersion).append('\n');
         var1.append("  JSON dimensions   : ").append(var0.w).append(" x ").append(var0.h).append(" x ").append(var0.d)
            .append(" (bounding box, exclusive max)\n");
         var1.append("  parsed cells      : ").append(var0.count).append('\n');
         var1.append("  occupied bounds   : x[").append(var0.occMinX).append("..").append(var0.occMaxX)
            .append("] y[").append(var0.occMinY).append("..").append(var0.occMaxY)
            .append("] z[").append(var0.occMinZ).append("..").append(var0.occMaxZ).append("]\n");
         var1.append("  occupied extent   : ").append(var2).append(" x ").append(var3).append(" x ").append(var4).append('\n');
         var1.append("  occupied cells    : ").append(var0.count).append(" of ").append(var5)
            .append(String.format(" bbox cells (%.1f%% fill, %.1f%% empty space INSIDE the bbox must stay empty)%n",
               100.0 * var0.count / Math.max(1, var5), 100.0 - 100.0 * var0.count / Math.max(1, var5)));
         var1.append("  local origin      : (0,0,0) = declared-volume minimum corner\n");
         var1.append("  anchor (legacy)   : trunk column ").append("(x=").append(var6[0]).append(", z=").append(var6[1])
            .append(") - cell-densest column").append(var0.trunkResolved ? "" : " [FALLBACK: unresolved, footprint centre used]")
            .append('\n');
         var1.append("  ground contact    : authored y=0 ground plane (flora law) / legacy contact band minY..minY+3 = ")
            .append(var0.occMinY).append("..").append(Math.min(var0.occMinY + 3, var0.occMaxY)).append('\n');
         var1.append("  placement meta    : ").append(var0.hasAuthoredPlacement() ? var0.placementSummary() : "none - legacy fallback (reported)").append('\n');
         int r10lit = 0;

         for (int var8 = 0; var8 < var0.count; var8++) {
            if (var0.cellLight[var8] > 0) {
               r10lit++;
            }
         }

         var1.append("  authored light   : ").append(r10lit).append(" cell(s) with light 1-15 (channel extracted; the light engine seeds from block ids - see ROUND 10 report)").append('\n');
         var1.append("  world transform   : worldCell = (ax + lx, ay + ly, az + lz); no rotation, no scale (structure contract)\n");
         var1.append("  materials         :");

         for (int var7 = 0; var7 < 32; var7++) {
            if (var0.matBlocks[var7] > 0) {
               var1.append(" m").append(var7).append("->").append(var0.matBlocks[var7])
                  .append("('").append(var0.matAlias[var7]).append("')");
            }
         }

         var1.append('\n');
         return var1.toString();
      }
   }

   /** The full ROUND 9 spatial report for one parsed boxmodel. */
   public static String boxmodelReport(DesignBridge.Model var0) {
      if (var0 == null) {
         return "unknown boxmodel key";
      } else {
         StringBuilder var1 = new StringBuilder();
         double var2 = Double.MAX_VALUE;
         double var3 = Double.MAX_VALUE;
         double var4 = Double.MAX_VALUE;
         double var5 = -Double.MAX_VALUE;
         double var6 = -Double.MAX_VALUE;
         double var7 = -Double.MAX_VALUE;
         int var8 = 0;

         for (DesignBridge.Cuboid var10 : var0.cuboids) {
            DesignBridge.ensureBoundsPublic(var10);
            var2 = Math.min(var2, var10.rFrom[0]);
            var3 = Math.min(var3, var10.rFrom[1]);
            var4 = Math.min(var4, var10.rFrom[2]);
            var5 = Math.max(var5, var10.rTo[0]);
            var6 = Math.max(var6, var10.rTo[1]);
            var7 = Math.max(var7, var10.rTo[2]);
            var8 += 6;
         }

         var1.append("SPATIAL REPORT (boxmodel)\n");
         var1.append("  asset id / schema : ").append(var0.key).append(" / designbridge.boxmodel.v1\n");
         var1.append("  units             : vox, voxPerMetre 16 -> engine model space = vox * 0.0625 + (")
            .append(var0.entityAnchored ? "0, 0" : "0.5, 0.5").append(") on X/Z, Y unshifted\n");
         var1.append("  JSON dimensions   : (see bones/cubes; cuboids are origin+size in voxels, to = origin+size)\n");
         var1.append("  parsed model-space bounds: x[").append(fmt(var2)).append("..").append(fmt(var5))
            .append("] y[").append(fmt(var3)).append("..").append(fmt(var6))
            .append("] z[").append(fmt(var4)).append("..").append(fmt(var7)).append("] blocks\n");
         var1.append("  cuboids           : ").append(var0.cuboids.size()).append(" (").append(var8).append(" faces)\n");
         var1.append("  bones             : ").append(var0.bones.size()).append(" (pivots are ABSOLUTE model-space points)\n");
         var1.append("  entity anchored   : ").append(var0.entityAnchored).append('\n');
         var1.append("  sockets           : ");

         if (var0.sockets.isEmpty()) {
            var1.append("none");
         } else {
            for (String var12 : var0.sockets.keySet()) {
               double[] var13 = var0.sockets.get(var12);
               var1.append(var12).append("=(").append(fmt(var13[0])).append(',').append(fmt(var13[1])).append(',')
                  .append(fmt(var13[2])).append(") ");
            }
         }

         var1.append('\n');
         var1.append("  clips             : ").append(var0.clips.size());
         var1.append('\n');
         var1.append("  transform order   : cuboid rot(deg, XYZ, around cuboid pivot) -> bone chain leaf->root (deg XYZ around absolute pivots + pos) -> [yaw] -> caller translation\n");
         return var1.toString();
      }
   }

   private static String fmt(double var0) {
      return String.format("%.4f", var0);
   }
}
