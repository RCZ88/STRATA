package bf.gfx;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ROUND 11: the strata.flora.v1 runtime consumer.
 *
 * The flora track authored in DesignBridge Studio (florabridge.py) exports
 * ORGANIC meshes - swept tubes and noise-displaced blobs, real triangles, not
 * grid cells. The exported strata.flora.v1 JSON is the GRAMMAR (parts with
 * their authored params + seed), not a vertex dump: the compiler rebuilds the
 * same mesh deterministically from that grammar, and this class rebuilds the
 * SAME mesh in Java, function-for-function identical to florabridge.py
 * (including its documented quirks, so geometry parity is exact):
 *
 *   hash01/vnoise3/fbm3  - md5-seeded value noise, same "i,j,k,seed" digest
 *   catmull              - centripetal Catmull-Rom through every point
 *   tube                 - parallel-transported swept tube (lobes/wobble/
 *                          thickening), quad-bridged rings + caps
 *   blob                 - fbm-displaced ellipsoid lobes (canopy/moss/float)
 *   stations_from_path   - control points -> (point, radius) stations
 *   build                - the per-kind part dispatch: trunk/root/branch/
 *                          canopy/moss/vine/shelf/needles/frond/float
 *
 * Ported quirks kept INTENTIONALLY (geometry parity beats tidiness):
 *   - float parts with a header free tuple (at_tup) fail to build exactly
 *     like Python's "'float' object is not subscriptable";
 *   - an indented at= on a float is parsed but ignored (Python ignores it);
 *   - unbound moss/vine/shelf/needles/frond all build in the moss-green
 *     fallback (build() never consults the parse-time per-kind default);
 *   - canopy lobe shading darkens deeper lobes (max(0.55, 1-0.12*index)).
 *
 * COORDINATES: +Y up, ground y=0, origin at the base-centre of the declared
 * volume, units are model pixels with 16 px = 1 m (the locked engine texel
 * law). The renderer transform is: block centre + (localPx - footprint/2)/16,
 * so the mesh centres on its carrier block and stands on its surface.
 *
 * VERDICT GATE: an exported asset whose recorded verdicts say syntax FAIL or
 * geometry FAIL is refused at load - the game never renders an asset the
 * compiler itself rejected.
 */
public final class FloraMesh {
   /** 16 model pixels = 1 metre - the authoritative scale (florabridge). */
   public static final float PX_PER_M = 16.0F;
   /** florabridge GROUND_TOL: y <= this counts as reaching the ground. */
   public static final double GROUND_TOL = 0.6;

   public final String key;
   public final String name;
   public final int w, h, d;              // declared size_px
   public final int seed;
   public final int authoredTriangles;    // the "triangles" field of the export
   public final String[] partKinds;
   public final String[] partIds;
   public final String[] partMaterials;   // alias per part ("" when unbound)
   public final String[] partTextures;    // bound texture name ("" when none)
   public final int[] partTriStart;       // per part, into the triangle soup
   public final int[] partTriCount;
   public final float[] minP = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
   public final float[] maxP = {Float.MIN_VALUE, Float.MIN_VALUE, Float.MIN_VALUE};
   public final String[] notes;
   public final List<String> loadErrors = new ArrayList<>();

   /** Rebuilt geometry (px): triangles * 9 positions / 9 normals / 6 uvs. */
   public final float[] pos;
   public final float[] nrm;
   public final float[] uv;               // static dominant-axis planar law /16
   public final float[] triColor;         // 3 floats rgb per triangle
   public final int[] triPart;            // triangle -> part index
   public final String[] triTexture;      // texture name per triangle (may be "")
   public final int triangles;
   /** Atlas layer per triangle; -1 until resolveLayers() runs. */
   public final int[] layer;

   private FloraMesh(String var1, String var2, int var3, int var4, int var5, int var6, Builder var7) {
      this.key = var1;
      this.name = var2;
      this.w = var3;
      this.h = var4;
      this.d = var5;
      this.seed = var6;
      this.authoredTriangles = var7.authoredTriangles;
      this.partKinds = var7.kinds.toArray(new String[0]);
      this.partIds = var7.ids.toArray(new String[0]);
      this.partMaterials = var7.materialsList.toArray(new String[0]);
      this.partTextures = var7.texturesList.toArray(new String[0]);
      this.partTriStart = var7.triStart.stream().mapToInt(Integer::intValue).toArray();
      this.partTriCount = var7.triCount.stream().mapToInt(Integer::intValue).toArray();
      this.notes = var7.notes.toArray(new String[0]);
      this.triangles = var7.outPos.size() / 9;
      this.pos = toFloat(var7.outPos);
      this.nrm = toFloat(var7.outNrm);
      this.uv = toFloat(var7.outUv);
      this.triColor = toFloat(var7.outCol);
      this.triPart = var7.outPart.stream().mapToInt(Integer::intValue).toArray();
      this.triTexture = var7.outTexture.toArray(new String[0]);
      this.layer = new int[this.triangles];
      java.util.Arrays.fill(this.layer, -1);
      this.loadErrors.addAll(var7.errors);

      for (int var8 = 0; var8 < this.pos.length; var8 += 3) {
         this.minP[0] = Math.min(this.minP[0], this.pos[var8]);
         this.maxP[0] = Math.max(this.maxP[0], this.pos[var8]);
         this.minP[1] = Math.min(this.minP[1], this.pos[var8 + 1]);
         this.maxP[1] = Math.max(this.maxP[1], this.pos[var8 + 1]);
         this.minP[2] = Math.min(this.minP[2], this.pos[var8 + 2]);
         this.maxP[2] = Math.max(this.maxP[2], this.pos[var8 + 2]);
      }

      if (this.triangles == 0) {
         this.minP[0] = this.minP[1] = this.minP[2] = 0.0F;
         this.maxP[0] = this.maxP[1] = this.maxP[2] = 0.0F;
      }
   }

   private static float[] toFloat(List<Double> var0) {
      float[] var1 = new float[var0.size()];

      for (int var2 = 0; var2 < var1.length; var2++) {
         var1[var2] = (float)((Double)var0.get(var2)).doubleValue();
      }

      return var1;
   }

   /** True when some non-float geometry reaches the ground plane band. */
   public boolean grounded() {
      return this.minP[1] <= (float)GROUND_TOL + 1.0E-4F;
   }

   /** Render capacity need: exactly what append() writes (13 floats/vertex). */
   public int floatNeed() {
      return this.triangles * 3 * 13;
   }

   /** Resolve every triangle's atlas layer. Call once, after Atlas/BlockRegistry are up.
    * stoneLayers: the fallback def(3) layers [top, side, bottom]; textureLayer:
    * Atlas.textureLayerAny by texture name. */
   public void resolveLayers(int[] var1, java.util.function.ToIntFunction<String> var2) {
      for (int var3 = 0; var3 < this.triangles; var3++) {
         int var4 = -1;
         String var5 = this.triTexture[var3];
         if (var5 != null && !var5.isEmpty()) {
            var4 = var2.applyAsInt(var5);
         }

         if (var4 < 0) {
            var4 = nearestFloraLayer((int)this.triColor[var3 * 3], (int)this.triColor[var3 * 3 + 1],
               (int)this.triColor[var3 * 3 + 2]);
         }

         if (var4 < 0) {
            var4 = var1[1];
         }

         this.layer[var3] = var4;
      }
   }

   /**
    * Nearest NON-EMISSIVE palette flat tile for a flora colour. Flora is
    * organic decoration - snapping a pale lobe onto an emissive channel tile
    * (lumen_white/optic, thermal, arc) would make plants glow, so the four
    * emissive palette entries are excluded from the scan.
    */
   private static int nearestFloraLayer(int var0, int var1, int var2) {
      String[] var3 = new String[]{"soot_basalt_steel", "titanium_silver", "brushed_brass", "overgrown_moss", "abyssal_teal", "oxidized_copper", "cast_concrete_brut", "cedar_heartwood"};
      long var4 = Long.MAX_VALUE;
      String var9 = null;

      for (String var10 : var3) {
         int[] var11 = paletteRgb(var10);
         if (var11 == null) {
            continue;
         }

         long var12 = 0L;

         for (int var14 = 0; var14 < 3; var14++) {
            long var15 = (long)(var14 == 0 ? var0 - var11[0] : (var14 == 1 ? var1 - var11[1] : var2 - var11[2]));
            var12 += var15 * var15;
         }

         if (var12 < var4) {
            var4 = var12;
            var9 = var10;
         }
      }

      return var9 == null ? -1 : Atlas.solidFlatLayer(var9);
   }

   private static int[] paletteRgb(String var0) {
      Object[][] var1 = DesignBridge.HEX_PALETTE;

      for (Object[] var5 : var1) {
         if (var5[4].equals(var0)) {
            return new int[]{(Integer)var5[1], (Integer)var5[2], (Integer)var5[3]};
         }
      }

      return null;
   }

   /**
    * Append this mesh into a chunk-kit FloatBuffer, same vertex contract as
    * DesignBridge.appendModel: 13 floats per vertex
    * (xyz, u, v, layer, normal xyz, sky, blk, shade, emissive). UVs are the
    * STATIC dominant-axis planar law (pre-computed at load) so kit yaw never
    * swims them, exactly like appendFace. Returns vertices written.
    */
   public int append(java.nio.FloatBuffer var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      if (this.triangles == 0) {
         return 0;
      } else {
         double var8 = Math.toRadians((double)var7);
         float var10 = (float)Math.sin(var8);
         float var11 = (float)Math.cos(var8);
         float var12 = (float)this.w * 0.5F;
         float var13 = (float)this.d * 0.5F;

         for (int var14 = 0; var14 < this.triangles; var14++) {
            float var15 = (float)this.layer[var14];

            for (int var16 = 0; var16 < 3; var16++) {
               int var17 = var14 * 9 + var16 * 3;
               double var18 = (double)(this.pos[var17] - var12) / 16.0;
               double var20 = (double)this.pos[var17 + 1] / 16.0;
               double var22 = (double)(this.pos[var17 + 2] - var13) / 16.0;
               float var24 = var2 + 0.5F;
               float var25 = var4 + 0.5F;
               float var26 = (float)((double)var24 + var18);
               float var27 = var3 + (float)var20;
               float var28 = (float)((double)var25 + var22);
               if (var7 != 0.0F) {
                  double var29 = (double)(var26 - var24);
                  double var31 = (double)(var28 - var25);
                  var26 = (float)((double)var24 + var29 * (double)var11 + var31 * (double)var10);
                  var28 = (float)((double)var25 - var29 * (double)var10 + var31 * (double)var11);
               }

               var1.put(var26).put(var27).put(var28);
               var1.put(this.uv[var14 * 6 + var16 * 2]).put(this.uv[var14 * 6 + var16 * 2 + 1]).put(var15);
               float var33 = this.nrm[var17];
               float var34 = this.nrm[var17 + 1];
               float var35 = this.nrm[var17 + 2];
               if (var7 != 0.0F) {
                  float var36 = var33;
                  var33 = var33 * var11 + var35 * var10;
                  var35 = -var36 * var10 + var35 * var11;
               }

               var1.put(var33).put(var34).put(var35);
               var1.put(var5).put(var6).put(1.0F).put(0.0F);
            }
         }

         return this.triangles * 3;
      }
   }

   // ====================================================================
   // LOADER: strata.flora.v1 JSON -> FloraMesh (via the deterministic build)
   // ====================================================================
   /** R20.2 (2026.12.19-4 budget law): the FLORA_MESH instance cap. An
    * organic mesh species over this cap is an ASSET error - it must be
    * converted to a boxmodel prop or a block structure, NEVER decimated
    * down to the cap. The float form follows the render layout exactly:
    * 13 floats/vertex x 3 verts = 39 floats per triangle. */
   public static final int INSTANCE_TRIANGLE_CAP = 400;
   public static final int INSTANCE_FLOAT_CAP = 400 * 3 * 13; // 15,600

   /** R20.2: budget verdict for a parsed mesh - null when within cap, else
    * the actionable ASSET-error reason. Public for the battery: the gate
    * must provably fire on an over-cap fixture and provably pass an
    * under-cap one. */
   public static String budgetVerdict(FloraMesh var0) {
      if (var0 == null) {
         return null;
      } else if (var0.triangles > INSTANCE_TRIANGLE_CAP) {
         return var0.triangles + " triangles > cap " + INSTANCE_TRIANGLE_CAP
            + " (" + var0.floatNeed() + " floats > " + INSTANCE_FLOAT_CAP
            + ") - convert to a boxmodel prop or a block structure; do NOT decimate";
      } else {
         return null;
      }
   }

   public static LinkedHashMap<String, FloraMesh> loadAll() {
      LinkedHashMap<String, FloraMesh> var0 = new LinkedHashMap<>();
      Gson var1 = new Gson();
      String var2 = null;

      try {
         Path var3 = Path.of("flora", "_manifest.txt");
         if (Files.exists(var3)) {
            var2 = Files.readString(var3);
         }
      } catch (Exception var16) {
      }

      if (var2 == null) {
         try (InputStream var17 = FloraMesh.class.getResourceAsStream("/flora/_manifest.txt")) {
            if (var17 != null) {
               var2 = new String(var17.readAllBytes(), StandardCharsets.UTF_8);
            }
         } catch (Exception var15) {
         }
      }

      if (var2 == null) {
         return var0;
      } else {
         for (String var4 : var2.split("\n")) {
            String var5 = var4.trim();
            if (var5.isEmpty() || var5.startsWith("#") || var0.containsKey(var5)) {
               continue;
            }

            String var6 = null;

            try {
               Path var7 = Path.of("flora", var5 + ".json");
               if (Files.exists(var7)) {
                  var6 = Files.readString(var7);
               }
            } catch (Exception var14) {
            }

            if (var6 == null) {
               try (InputStream var18 = FloraMesh.class.getResourceAsStream("/flora/" + var5 + ".json")) {
                  if (var18 != null) {
                     var6 = new String(var18.readAllBytes(), StandardCharsets.UTF_8);
                  }
               } catch (Exception var13) {
               }
            }

            if (var6 != null) {
               // R20.2 routing law: a retired 19-1 flora titan (or ANY landmark
               // name) may never register on the flora track - SYSTEM error.
               if (bf.world.gen.StructureLoader.RETIRED_FLORA_TITANS.contains(var5)) {
                  bf.debug.ErrorLedger.report(bf.debug.ErrorLedger.Kind.SYSTEM, "flora", var5,
                     "a landmark name registered on the flora mesh track - retired 19-1 titan / routing-law violation; refused");
                  continue;
               }

               try {
                  FloraMesh var8 = parse((JsonObject)var1.fromJson(var6, JsonObject.class), var5);
                  if (var8 != null) {
                     // R20.2 budget gate: over-cap organics are refused with a
                     // categorized ASSET error (the engine keeps running; the
                     // species renders nothing until converted).
                     String r20budget = budgetVerdict(var8);
                     if (r20budget != null) {
                        bf.debug.ErrorLedger.report(bf.debug.ErrorLedger.Kind.ASSET, "flora", var5, r20budget);
                     } else {
                        var0.put(var5, var8);
                     }
                  }
               } catch (Exception var12) {
                  bf.debug.ErrorLedger.report(bf.debug.ErrorLedger.Kind.SYSTEM, "flora", var5,
                     "loader crash while parsing the mesh: " + var12);
                  System.err.println("[flora] skipping bad mesh " + var5 + ": " + var12);
               }
            }
         }

         return var0;
      }
   }

   /** ROUND 11: public for the HeadlessTest refusal gates only (wrong
    * format / FAIL verdicts / px_per_m break / triangle-count parity break
    * must be provably refused). A pure function: JSON in, mesh-or-null out;
    * every strict check inside is unchanged. */
   public static FloraMesh parse(JsonObject var0, String var1) {
      if (var0 == null || !var0.has("format") || !"strata.flora.v1".equals(var0.get("format").getAsString())) {
         System.err.println("[flora] refusing '" + var1 + "': not a strata.flora.v1 document");
         return null;
      } else {
         double var2 = var0.has("px_per_m") ? var0.get("px_per_m").getAsDouble() : 16.0;
         if (Math.abs(var2 - 16.0) > 1.0E-9) {
            System.err.println("[flora] refusing '" + var1 + "': px_per_m " + var2 + " (the locked engine law is 16)");
            return null;
         } else {
            JsonObject var4 = var0.has("verdicts") ? var0.getAsJsonObject("verdicts") : null;
            String var5 = var4 != null && var4.has("syntax") ? var4.get("syntax").getAsString() : "PASS";
            String var6 = var4 != null && var4.has("geometry") ? var4.get("geometry").getAsString() : "PASS";
            if (!"PASS".equals(var5)) {
               System.err.println("[flora] refusing '" + var1 + "': authored verdicts say syntax " + var5);
               return null;
            }

            if ("FAIL".equals(var6)) {
               System.err.println("[flora] refusing '" + var1 + "': authored verdicts say geometry FAIL - " + jsonReasons(var4));
               return null;
            }

            Builder var7 = new Builder(var0, var1);
            FloraMesh var8 = var7.build();
            if (var8.triangles == 0) {
               System.err.println("[flora] refusing '" + var1 + "': the deterministic rebuild produced no geometry");
               return null;
            } else if (var8.authoredTriangles > 0 && var8.triangles != var8.authoredTriangles) {
               System.err.println(
                  "[flora] refusing '" + var1 + "': rebuilt " + var8.triangles + " triangles but the export says "
                     + var8.authoredTriangles + " (deterministic parity broken)");
               return null;
            } else {
               if (!var8.grounded()) {
                  System.err.println(
                     "[flora] WARNING: '" + var1 + "' min y=" + var8.minP[1] + " never reaches the ground band (y<="
                        + GROUND_TOL + ")");
               }

               return var8;
            }
         }
      }
   }

   private static String jsonReasons(JsonObject var0) {
      if (var0 != null && var0.has("geometry_reasons")) {
         StringBuilder var1 = new StringBuilder();

         for (JsonElement var3 : var0.getAsJsonArray("geometry_reasons")) {
            if (var1.length() > 0) {
               var1.append("; ");
            }

            var1.append(var3.getAsString());
         }

         return var1.toString();
      } else {
         return "";
      }
   }

   // ====================================================================
   // THE BUILD - a faithful port of florabridge.py's builders
   // ====================================================================
   private static final class Builder {
      final JsonObject root;
      final String key;
      final int w, h, d;
      final int seed;
      final int authoredTriangles;
      final LinkedHashMap<String, double[]> materials = new LinkedHashMap<>();   // alias -> rgba
      final LinkedHashMap<String, String> materialTexture = new LinkedHashMap<>();
      final List<FPart> parts = new ArrayList<>();
      final List<String> notes = new ArrayList<>();
      final List<String> errors = new ArrayList<>();
      final List<Double> outPos = new ArrayList<>();
      final List<Double> outNrm = new ArrayList<>();
      final List<Double> outUv = new ArrayList<>();
      final List<Double> outCol = new ArrayList<>();
      final List<Integer> outPart = new ArrayList<>();
      final List<String> outTexture = new ArrayList<>();
      final List<String> kinds = new ArrayList<>();
      final List<String> ids = new ArrayList<>();
      final List<String> materialsList = new ArrayList<>();
      final List<String> texturesList = new ArrayList<>();
      final List<Integer> triStart = new ArrayList<>();
      final List<Integer> triCount = new ArrayList<>();
      final float[] uvU = new float[4];
      final float[] uvV = new float[4];

      Builder(JsonObject var1, String var2) {
         this.root = var1;
         this.key = var2;
         JsonArray var3 = var1.getAsJsonArray("size_px");
         this.w = var3.get(0).getAsInt();
         this.h = var3.get(1).getAsInt();
         this.d = var3.get(2).getAsInt();
         this.seed = var1.has("seed") ? var1.get("seed").getAsInt() : 1;
         this.authoredTriangles = var1.has("triangles") ? var1.get("triangles").getAsInt() : 0;
         if (var1.has("materials")) {
            for (Map.Entry<String, JsonElement> var5 : var1.getAsJsonObject("materials").entrySet()) {
               JsonObject var6 = var5.getValue().getAsJsonObject();
               double[] var7 = parseHexColor(var6.has("color") ? var6.get("color").getAsString() : "#6B4A2A");
               this.materials.put(var5.getKey(), var7);
               this.materialTexture.put(var5.getKey(), var6.has("texture") ? var6.get("texture").getAsString() : "");
            }
         }

         if (var1.has("notes")) {
            for (JsonElement var8 : var1.getAsJsonArray("notes")) {
               this.notes.add(var8.getAsString());
            }
         }

         if (var1.has("parts")) {
            for (JsonElement var9 : var1.getAsJsonArray("parts")) {
               JsonObject var10 = var9.getAsJsonObject();
               String var11 = var10.has("kind") ? var10.get("kind").getAsString() : "trunk";
               String var12 = var10.has("id") ? var10.get("id").getAsString() : "part_" + this.parts.size();
               JsonObject var13 = var10.has("params") ? var10.getAsJsonObject("params") : new JsonObject();
               FPart var14 = new FPart(var11, var12, var13);
               String var15 = var13.has("material") ? var13.get("material").getAsString() : "";
               var14.mat = var15;
               this.parts.add(var14);
            }
         }
      }

      FloraMesh build() {
         for (int var1 = 0; var1 < this.parts.size(); var1++) {
            FPart var2 = this.parts.get(var1);
            this.kinds.add(var2.kind);
            this.ids.add(var2.pid);
            this.materialsList.add(var2.mat);
            this.texturesList.add(var2.mat.isEmpty() ? "" : this.materialTexture.getOrDefault(var2.mat, ""));
            this.triStart.add(this.outPos.size() / 9);
            if (var2.kind.equals("trunk")) {
               this.buildTrunk(var2);
            } else if (var2.kind.equals("root")) {
               this.buildRoot(var2);
            } else if (var2.kind.equals("branch")) {
               this.buildBranch(var2);
            } else if (var2.kind.equals("canopy")) {
               this.buildCanopy(var2);
            } else if (var2.kind.equals("moss")) {
               this.buildMoss(var2);
            } else if (var2.kind.equals("vine")) {
               this.buildVine(var2);
            } else if (var2.kind.equals("shelf")) {
               this.buildShelf(var2);
            } else if (var2.kind.equals("needles")) {
               this.buildNeedles(var2);
            } else if (var2.kind.equals("frond")) {
               this.buildFrond(var2);
            } else if (var2.kind.equals("float")) {
               this.buildFloat(var2);
            }

            this.triCount.add(this.outPos.size() / 9 - this.triStart.get(var1));
         }

         return new FloraMesh(this.key, this.root.has("name") ? this.root.get("name").getAsString() : this.key,
            this.w, this.h, this.d, this.seed, this);
      }

      // ---------- helpers (mirror florabridge's parse/build utilities) ----------
      double[] matColor(FPart var1, double[] var2) {
         double[] var3 = (double[])this.materials.get(var1.mat);
         return var3 != null ? var3 : var2;
      }

      FPart host(String var1) {
         for (FPart var5 : this.parts) {
            if (var5.pid.equals(var1)) {
               return var5;
            }
         }

         return null;
      }

      double[] norm(double[] var1) {
         double var2 = Math.sqrt(var1[0] * var1[0] + var1[1] * var1[1] + var1[2] * var1[2]);
         if (var2 == 0.0) {
            var2 = 1.0;
         }

         return new double[]{var1[0] / var2, var1[1] / var2, var1[2] / var2};
      }

      double[] cross(double[] var1, double[] var2) {
         return new double[]{var1[1] * var2[2] - var1[2] * var2[1], var1[2] * var2[0] - var1[0] * var2[2],
            var1[0] * var2[1] - var1[1] * var2[0]};
      }

      // ---------- triangle emit ----------
      void emit(double[] var1, double[] var2, double[] var3, double[] var4, FPart var5) {
         double[] var6 = this.norm(this.cross(new double[]{var2[0] - var1[0], var2[1] - var1[1], var2[2] - var1[2]},
            new double[]{var3[0] - var1[0], var3[1] - var1[1], var3[2] - var1[2]}));
         double[][] var7 = new double[][]{var1, var2, var3};
         double var8 = Math.abs(var6[0]);
         double var10 = Math.abs(var6[1]);
         double var12 = Math.abs(var6[2]);

         for (int var14 = 0; var14 < 3; var14++) {
            double var15;
            double var17;
            if (var8 >= var10 && var8 >= var12) {
               var15 = var7[var14][2];
               var17 = var7[var14][1];
            } else if (var10 >= var8 && var10 >= var12) {
               var15 = var7[var14][0];
               var17 = var7[var14][2];
            } else {
               var15 = var7[var14][0];
               var17 = var7[var14][1];
            }

            this.outPos.add(var7[var14][0]);
            this.outPos.add(var7[var14][1]);
            this.outPos.add(var7[var14][2]);
            this.outNrm.add(var6[0]);
            this.outNrm.add(var6[1]);
            this.outNrm.add(var6[2]);
            this.outUv.add(var15 / 16.0);
            this.outUv.add(var17 / 16.0);
         }

         for (int var19 = 0; var19 < 3; var19++) {
            this.outCol.add(var4[0]);
            this.outCol.add(var4[1]);
            this.outCol.add(var4[2]);
         }

         this.outPart.add(this.parts.indexOf(var5));
         String var20 = var5.mat.isEmpty() ? "" : this.materialTexture.getOrDefault(var5.mat, "");
         this.outTexture.add(var20);
      }

      // ---------- part builders ----------
      void buildTrunk(FPart var1) {
         List<double[]> var2 = pathOf(var1.params, "path");
         if (var2.size() < 2) {
            this.errors.add("trunk '" + var1.pid + "' needs a path of at least two points");
         } else {
            double var3 = num(var1.params, "radius", 2.5);
            double var5 = num(var1.params, "taper", 0.45);
            String var7 = str(var1.params, "bend", "smooth");
            int var8 = (int)num(var1.params, "steps", 6.0);
            List<St> var9 = stationsFromPath(var2, var3, var3 * var5, var7, var8);
            int var10 = (int)num(var1.params, "lobes", 4.0);
            double var11 = num(var1.params, "wobble", 0.8);
            int var13 = (int)num(var1.params, "segments", 10.0);
            this.tube(var9, var10, var11, this.seed, var13, this.matColor(var1, TRUNK_C), 0.0, var1);

            for (St var15 : var9) {
               var1.points.add(new double[]{var15.x, var15.y, var15.z});
            }

            surfacePoints(var9, var1.surf);
         }
      }

      void buildRoot(FPart var1) {
         String var2 = str(var1.params, "on", "");
         String var3 = str(var1.params, "from", "");
         FPart var4 = this.host(var2.isEmpty() ? var3 : var2);
         if (var4 == null) {
            for (FPart var6 : this.parts) {
               if (var6.kind.equals("trunk")) {
                  var4 = var6;
                  break;
               }
            }
         }

         if (var4 == null || var4.points.isEmpty()) {
            this.errors.add("root '" + var1.pid + "' has no trunk to grow from");
         } else {
            int var24 = (int)num(var1.params, "count", 4.0);
            double var25 = num(var1.params, "reach", 5.0);
            double var27 = num(var1.params, "drop", 3.0);
            double var29 = num(var1.params, "embed", 1.2);
            String var31 = str(var1.params, "style", "buttress");
            double var32 = num(var1.params, "thickening", 2.0);
            double var34 = num(var1.params, "radius", 0.9);
            int var36 = Math.min(var4.points.size() - 1, Math.max(0, (int)(num(var1.params, "at", 0.05) * (double)(var4.points.size() - 1))));
            double[] var37 = var4.points.get(var36);

            for (int var9 = 0; var9 < var24; var9++) {
               double var10 = 6.283185307179586 * (double)var9 / (double)var24 + 0.35 * (double)this.seed;
               double[] var12;
               double[] var13;
               if (var31.equals("stilt")) {
                  var12 = new double[]{var37[0] + Math.cos(var10) * var25 * 0.7, var37[1] - var27 * 0.4,
                     var37[2] + Math.sin(var10) * var25 * 0.7};
                  var13 = new double[]{var37[0] + Math.cos(var10) * var25, -var29, var37[2] + Math.sin(var10) * var25};
               } else if (var31.equals("flare")) {
                  var13 = new double[]{var37[0] + Math.cos(var10) * var25 * 0.55, -var29,
                     var37[2] + Math.sin(var10) * var25 * 0.55};
                  var12 = new double[]{(var37[0] + var13[0]) / 2.0, var37[1] * 0.5, (var37[2] + var13[2]) / 2.0};
               } else {
                  var13 = new double[]{var37[0] + Math.cos(var10) * var25, -var29, var37[2] + Math.sin(var10) * var25};
                  var12 = new double[]{var37[0] + Math.cos(var10) * var25 * 0.5, var37[1] * 0.45,
                     var37[2] + Math.sin(var10) * var25 * 0.5};
               }

               List<St> var14 = stationsFromPath(java.util.Arrays.asList(var37, var12, var13), var34, var34 * 0.5, "smooth", 4);
               this.tube(var14, 3, 0.5, this.seed + var9, 8, this.matColor(var1, ROOT_C), var32, var1);

               for (St var16 : var14) {
                  var1.points.add(new double[]{var16.x, var16.y, var16.z});
               }

               surfacePoints(var14, var1.surf);
            }
         }
      }

      void buildBranch(FPart var1) {
         String var2 = str(var1.params, "on", "");
         String var3 = str(var1.params, "from", "");
         FPart var4 = this.host(var2.isEmpty() ? var3 : var2);
         if (var4 == null || var4.points.isEmpty()) {
            this.errors.add("branch '" + var1.pid + "' attaches to '" + (var2.isEmpty() ? var3 : var2)
               + "', which is not a declared part (or has no geometry)");
         } else {
            double[] var26 = tup(var1.params, "direction");
            if (var26 == null || var26.length != 3) {
               this.errors.add("branch '" + var1.pid + "' needs direction=(dx,dy,dz)");
            } else {
               double var5 = num(var1.params, "at", 0.5);
               int var28 = Math.min(var4.points.size() - 1, Math.max(0, (int)(var5 * (double)(var4.points.size() - 1))));
               double[] var29 = var4.points.get(var28);
               double[] var7 = this.norm(var26);
               double var8 = num(var1.params, "length", 6.0);
               double var10 = num(var1.params, "radius", 1.0);
               double var12 = var10 * num(var1.params, "taper", 0.5);
               double var14 = num(var1.params, "curve", 0.0);
               double[] var16 = new double[]{var29[0] + var7[0] * var8 * 0.55, var29[1] + var7[1] * var8 * 0.55 + var14 * 0.4,
                  var29[2] + var7[2] * var8 * 0.55};
               double[] var18 = new double[]{var29[0] + var7[0] * var8, var29[1] + var7[1] * var8 + var14,
                  var29[2] + var7[2] * var8};
               List<St> var20 = stationsFromPath(java.util.Arrays.asList(var29, var16, var18), var10, var12, "smooth", 5);
               this.tube(var20, 3, 0.5, this.seed, 8, this.matColor(var1, BRANCH_C), 0.0, var1);
               var1.points.clear();

               for (St var22 : var20) {
                  var1.points.add(new double[]{var22.x, var22.y, var22.z});
               }

               surfacePoints(var20, var1.surf);
               int var23 = (int)num(var1.params, "sub", 0.0);

               for (int var24 = 0; var24 < var23; var24++) {
                  double var25 = 0.55 + 0.3 * (double)var24;
                  int var27 = Math.min(var20.size() - 1, (int)(var25 * (double)(var20.size() - 1)));
                  St var30 = var20.get(var27);
                  double var31 = var24 % 2 == 0 ? 1.0 : -1.0;
                  double[] var32 = this.norm(new double[]{var7[2] * var31, 0.6, -var7[0] * var31});
                  double var33 = var8 * 0.45;
                  double[] var35 = new double[]{var30.x, var30.y, var30.z};
                  double[] var36 = new double[]{var30.x + var32[0] * var33 * 0.5, var30.y + var33 * 0.35,
                     var30.z + var32[2] * var33 * 0.5};
                  double[] var37 = new double[]{var30.x + var32[0] * var33, var30.y + var33 * 0.6,
                     var30.z + var32[2] * var33};
                  List<St> var38 = stationsFromPath(java.util.Arrays.asList(var35, var36, var37), var10 * 0.6, var12 * 0.6,
                     "smooth", 3);
                  this.tube(var38, 3, 0.4, this.seed + 10 + var24, 8, this.matColor(var1, BRANCH_C), 0.0, var1);

                  for (St var39 : var38) {
                     var1.points.add(new double[]{var39.x, var39.y, var39.z});
                  }
               }
            }
         }
      }

      void buildCanopy(FPart var1) {
         String var2 = str(var1.params, "on", "");
         FPart var3 = this.host(var2);
         if (var3 == null || var3.points.isEmpty()) {
            this.errors.add("canopy '" + var1.pid + "' sits on '" + var2 + "', which is not a declared part");
         } else {
            double var4 = var1.params.has("at2") ? num(var1.params, "at2", 0.0)
               : (var1.params.has("frac") ? num(var1.params, "frac", 0.0) : 0.8);
            int var6 = Math.min(var3.points.size() - 1, Math.max(0, (int)(var4 * (double)(var3.points.size() - 1))));
            double[] var7 = var3.points.get(var6);
            double[] var8 = tupOr(var1.params, "offset", new double[]{0.0, 0.0, 0.0});
            double[] var9 = new double[]{var7[0] + var8[0], var7[1] + var8[1], var7[2] + var8[2]};
            List<JsonObject> var10 = lobesOf(var1.params);
            if (var10.isEmpty()) {
               var10 = new ArrayList<>();
               JsonObject var11 = new JsonObject();
               JsonArray var12 = new JsonArray();
               var12.add(Math.max(4.0, (double)this.w * 0.25));
               var12.add(Math.max(3.0, (double)this.h * 0.14));
               var12.add(Math.max(4.0, (double)this.d * 0.25));
               var11.add("r", var12);
               var11.add("at", new JsonArray());
               var11.addProperty("density", 0.8);
               var11.addProperty("noise", 1.4);
               var10.add(var11);
            }

            for (int var13 = 0; var13 < var10.size(); var13++) {
               JsonObject var14 = var10.get(var13);
               double[] var15 = tupOr(var14, "r", new double[]{5.0, 4.0, 5.0});
               double[] var16 = tupOr(var14, "at", new double[]{0.0, 0.0, 0.0});
               double var17 = var14.has("density") ? var14.get("density").getAsDouble() : 0.8;
               double var19 = var14.has("noise") ? var14.get("noise").getAsDouble() : 1.4;
               double[] var21 = this.matColor(var1, CANOPY_C);
               double var22 = Math.max(0.55, 1.0 - 0.12 * (double)var13);
               double[] var24 = new double[]{var21[0] * var22, var21[1] * var22, var21[2] * var22, 255.0};
               double[] var25 = new double[]{var9[0] + var16[0], var9[1] + var16[1], var9[2] + var16[2]};
               this.blob(var25, var15, this.seed + var13 * 17, var19, 12, 8, var24, var17, var1);
               var1.points.add(var25);
               int var26 = 0;

               for (int var27 = 0; var27 < 8; var27++) {
                  double var28 = 6.283185307179586 * (double)var27 / 8.0;
                  var1.points.add(new double[]{var25[0] + var15[0] * 0.5 * Math.cos(var28),
                     var25[1] + var15[1] * 0.5 * Math.sin(var28) * 0.7, var25[2] + var15[2] * 0.5 * Math.sin(var28)});
               }

               List<double[]> var31 = this.blobVerts(var25, var15, this.seed + var13 * 17, var19, 12, 8, var17);

               for (int var32 = 0; var32 < var31.size(); var32 += 3) {
                  var1.points.add(var31.get(var32));
               }
            }
         }
      }

      void buildMoss(FPart var1) {
         FPart var2 = this.hostOf(var1);
         if (var2 == null) {
            this.errors.add("moss '" + var1.pid + "' needs on=<part id>");
         } else {
            int var3 = this.atIndex(var2, atOrFromAt(var1.params));
            double[] var4 = var2.points.get(var3);
            double[] var5 = this.matColor(var1, MOSS_C);
            double var6 = num(var1.params, "coverage", 0.6);
            int var8 = (int)(6.0 + var6 * 8.0);
            double var9 = num(var1.params, "r", 1.2);

            for (int var11 = 0; var11 < var8; var11++) {
               double var12 = 6.283185307179586 * (double)var11 / (double)var8;
               double[] var14 = new double[]{var4[0] + Math.cos(var12) * var9, var4[1] + 0.3,
                  var4[2] + Math.sin(var12) * var9};
               this.blob(var14, new double[]{var9 * 0.6, 0.5, var9 * 0.6}, this.seed + var11, 0.9, 8, 5, var5, 1.0, var1);
               var1.points.add(new double[]{var4[0] + Math.cos(var12) * var9, var4[1], var4[2] + Math.sin(var12) * var9});
            }
         }
      }

      void buildVine(FPart var1) {
         FPart var2 = this.hostOf(var1);
         if (var2 == null) {
            this.errors.add("vine '" + var1.pid + "' needs on=<part id>");
         } else {
            int var3 = this.atIndex(var2, atOrFromAt(var1.params));
            double[] var4 = var2.points.get(var3);
            double var5 = num(var1.params, "length", 5.0);
            double var7 = num(var1.params, "sway", 1.5);
            ArrayList<double[]> var9 = new ArrayList<>();

            for (int var10 = 0; var10 < 6; var10++) {
               var9.add(new double[]{var4[0] + Math.sin(0.8 + (double)var10) * var7, var4[1] - var5 * (double)var10 / 5.0,
                  var4[2] + Math.cos(0.9 + (double)var10 * 1.3) * var7});
            }

            List<St> var11 = stationsFromPath(var9, num(var1.params, "r", 0.35), 0.1, "smooth", 4);
            this.tube(var11, 0, 0.3, this.seed, 6, this.matColor(var1, MOSS_C), 0.0, var1);
            var1.points.clear();

            for (St var12 : var11) {
               var1.points.add(new double[]{var12.x, var12.y, var12.z});
            }
         }
      }

      void buildShelf(FPart var1) {
         FPart var2 = this.hostOf(var1);
         if (var2 == null) {
            this.errors.add("shelf '" + var1.pid + "' needs on=<part id>");
         } else {
            int var3 = this.atIndex(var2, atOrFromAt(var1.params));
            double[] var4 = var2.points.get(var3);
            double var5 = num(var1.params, "r", 1.5);
            int var7 = (int)num(var1.params, "stack", 1.0);

            for (int var8 = 0; var8 < var7; var8++) {
               double[] var9 = new double[]{var4[0], var4[1] - 0.4 * (double)var8, var4[2] + var5 * 0.8};
               this.blob(var9, new double[]{var5, 0.35, var5 * 0.5}, this.seed + var8, 0.5, 10, 4,
                  this.matColor(var1, MOSS_C), 0.95, var1);
               var1.points.add(var9);
            }
         }
      }

      void buildNeedles(FPart var1) {
         FPart var2 = this.hostOf(var1);
         if (var2 == null) {
            this.errors.add("needles '" + var1.pid + "' needs on=<part id>");
         } else {
            double var3 = num(var1.params, "every", 2.0);
            double var5 = num(var1.params, "r", 0.8);
            int var7 = Math.max(1, (int)var3);

            for (int var8 = 0; var8 < var2.points.size(); var8 += var7) {
               double[] var9 = var2.points.get(var8);
               this.blob(var9, new double[]{var5, var5 * 1.5, var5}, this.seed + var8, 1.2, 7, 4,
                  this.matColor(var1, MOSS_C), 1.0, var1);
               var1.points.add(var9);
            }
         }
      }

      void buildFrond(FPart var1) {
         FPart var2 = this.hostOf(var1);
         if (var2 == null) {
            this.errors.add("frond '" + var1.pid + "' needs on=<part id>");
         } else {
            int var3 = this.atIndex(var2, num(var1.params, "at", 0.4));
            double[] var4 = var2.points.get(var3);
            int var5 = (int)num(var1.params, "count", 4.0);
            double var6 = num(var1.params, "length", 4.0);

            for (int var8 = 0; var8 < var5; var8++) {
               double var9 = 6.283185307179586 * (double)var8 / (double)var5;
               double[] var11 = new double[]{Math.cos(var9), -0.8, Math.sin(var9)};
               ArrayList<double[]> var12 = new ArrayList<>();

               for (int var13 = 0; var13 < 5; var13++) {
                  var12.add(new double[]{var4[0] + var11[0] * var6 * (double)var13 / 4.0,
                     var4[1] + var11[1] * var6 * (double)var13 / 4.0 + 0.4 * Math.sin((double)var13),
                     var4[2] + var11[2] * var6 * (double)var13 / 4.0});
               }

               List<St> var14 = stationsFromPath(var12, 0.25, 0.05, "smooth", 3);
               this.tube(var14, 0, 0.2, this.seed + var8, 5, this.matColor(var1, MOSS_C), 0.0, var1);

               for (St var15 : var14) {
                  var1.points.add(new double[]{var15.x, var15.y, var15.z});
               }
            }
         }
      }

      void buildFloat(FPart var1) {
         double[] var2;
         if (var1.params.has("at_tup")) {
            // Python: anchor = (at_tup)[0] -> a SCALAR, then anchor[0] raises
            // "'float' object is not subscriptable" and the part fails to
            // build. Ported bug-for-bug: the part contributes no geometry.
            this.errors.add("float '" + var1.pid + "' failed to build: 'float' object is not subscriptable");
            return;
         }

         var2 = new double[]{(double)this.w / 2.0, (double)this.h * 0.6, (double)this.d / 2.0};
         double[] var3 = tupOr(var1.params, "offset", new double[]{0.0, 0.0, 0.0});
         double[] var4 = new double[]{var2[0] + var3[0], var2[1] + var3[1], var2[2] + var3[2]};
         List<JsonObject> var5 = lobesOf(var1.params);
         if (var5.isEmpty()) {
            JsonObject var6 = new JsonObject();
            JsonArray var7 = new JsonArray();
            var7.add(1.2);
            var7.add(1.2);
            var7.add(1.2);
            var6.add("r", var7);
            var6.add("at", new JsonArray());
            var6.addProperty("density", 0.4);
            var5.add(var6);
         }

         for (int var8 = 0; var8 < var5.size(); var8++) {
            JsonObject var9 = var5.get(var8);
            double[] var10 = tupOr(var9, "r", new double[]{1.2, 1.2, 1.2});
            double[] var11 = tupOr(var9, "at", new double[]{0.0, 0.0, 0.0});
            double var12 = var9.has("density") ? var9.get("density").getAsDouble() : 0.4;
            double[] var14 = new double[]{var4[0] + var11[0], var4[1] + var11[1], var4[2] + var11[2]};
            this.blob(var14, var10, this.seed + 40 + var8, 1.2, 9, 6, this.matColor(var1, FLOAT_C), var12, var1);
            var1.points.add(var14);
         }
      }

      // ---------- shared host/at helpers ----------
      FPart hostOf(FPart var1) {
         String var2 = str(var1.params, "on", "");
         String var3 = str(var1.params, "from", "");
         String var5 = var2.isEmpty() ? var3 : var2;
         if (var5.isEmpty()) {
            return null;
         } else {
            FPart var6 = this.host(var5);
            return var6 != null && !var6.points.isEmpty() ? var6 : null;
         }
      }

      int atIndex(FPart var1, double var2) {
         return Math.min(var1.points.size() - 1, Math.max(0, (int)(var2 * (double)(var1.points.size() - 1))));
      }

      /** florabridge's secondary-vegetation anchor fraction:
       * kw.get("at", kw.get("from_at", 0.4)). */
      static double atOrFromAt(JsonObject var0) {
         return var0.has("at") ? num(var0, "at", 0.4) : num(var0, "from_at", 0.4);
      }

      // ---------- stations / tube / blob (florabridge ports) ----------
      List<St> stationsFromPath(List<double[]> var1, double var2, double var3, String var5, int var6) {
         ArrayList<double[]> var7 = new ArrayList<>();
         boolean var8 = var5.equals("smooth") || var5.equals("catmull") || var5.equals("curved");
         if (var8 && var1.size() > 2) {
            var7 = catmull(var1, Math.max(3, var6));
         }

         if (var7.isEmpty()) {
            if (var5.equals("straight") || var1.size() < 3) {
               double[] var9 = var1.get(0);
               double[] var10 = var1.get(var1.size() - 1);
               int var11 = Math.max(2, var6 * (var1.size() - 1));

               for (int var12 = 0; var12 <= var11; var12++) {
                  double var13 = (double)var12 / (double)var11;
                  var7.add(new double[]{var9[0] + (var10[0] - var9[0]) * var13, var9[1] + (var10[1] - var9[1]) * var13,
                     var9[2] + (var10[2] - var9[2]) * var13});
               }
            } else {
               var7.addAll(var1);
            }
         }

         ArrayList<St> var19 = new ArrayList<>();
         int var13 = var7.size();

         for (int var14 = 0; var14 < var13; var14++) {
            double var15 = var13 > 1 ? (double)var14 / (double)(var13 - 1) : 0.0;
            double var17 = var2 + (var3 - var2) * var15;
            double[] var19x = var7.get(var14);
            var19.add(new St(var19x[0], var19x[1], var19x[2], Math.max(0.05, var17)));
         }

         return var19;
      }

      ArrayList<double[]> catmull(List<double[]> var1, int var2) {
         ArrayList<double[]> var3 = new ArrayList<>();
         ArrayList<double[]> var4 = new ArrayList<>();
         var4.add(var1.get(0));
         var4.addAll(var1);
         var4.add(var1.get(var1.size() - 1));

         for (int var5 = 1; var5 < var4.size() - 2; var5++) {
            double[] var6 = var4.get(var5 - 1);
            double[] var7 = var4.get(var5);
            double[] var8 = var4.get(var5 + 1);
            double[] var9 = var4.get(var5 + 2);

            for (int var10 = 0; var10 < var2; var10++) {
               double var11 = (double)var10 / (double)var2;
               double var13 = var11 * var11;
               double var15 = var11 * var11 * var11;
               double[] var17 = new double[3];

               for (int var19 = 0; var19 < 3; var19++) {
                  double var20 = var6[var19];
                  double var22 = var7[var19];
                  double var24 = var8[var19];
                  double var26 = var9[var19];
                  var17[var19] = 0.5 * (2.0 * var22 + (-var20 + var24) * var11
                     + (2.0 * var20 - 5.0 * var22 + 4.0 * var24 - var26) * var13
                     + (-var20 + 3.0 * var22 - 3.0 * var24 + var26) * var15);
               }

               var3.add(var17);
            }
         }

         var3.add(var1.get(var1.size() - 1));
         return var3;
      }

      /** The swept tube: parallel-transported rings, quad-bridged + caps. */
      void tube(List<St> var1, int var2, double var3, int var5, int var6, double[] var7, double var8, FPart var10) {
         int var11 = var1.size();
         if (var11 < 2) {
            return;
         }

         double[][] var13 = new double[var11][];

         for (int var14 = 0; var14 < var11; var14++) {
            double[] var15;
            double[] var16;
            if (var14 == 0) {
               var15 = var1.get(1).pt();
               var16 = var1.get(0).pt();
            } else if (var14 == var11 - 1) {
               var15 = var1.get(var11 - 1).pt();
               var16 = var1.get(var11 - 2).pt();
            } else {
               var15 = var1.get(var14 + 1).pt();
               var16 = var1.get(var14 - 1).pt();
            }

            var13[var14] = this.norm(new double[]{var15[0] - var16[0], var15[1] - var16[1], var15[2] - var16[2]});
         }

         double[] var29 = new double[]{1.0, 0.0, 0.0};
         if (Math.abs(var13[0][0]) > 0.9) {
            var29 = new double[]{0.0, 0.0, 1.0};
         }

         double[] var17 = this.norm(this.cross(var29, var13[0]));
         double[] var18 = this.cross(var13[0], var17);
         double[][][] var19 = new double[var11][][];

         for (int var20 = 0; var20 < var11; var20++) {
            if (var20 > 0) {
               double[] var21 = var13[var20 - 1];
               double[] var22 = var13[var20];
               double var23 = Math.max(-1.0, Math.min(1.0, var21[0] * var22[0] + var21[1] * var22[1] + var21[2] * var22[2]));
               double[] var25 = this.cross(var21, var22);
               double var26 = Math.sqrt(var25[0] * var25[0] + var25[1] * var25[1] + var25[2] * var25[2]);
               if (var26 > 1.0E-6) {
                  double var28 = Math.acos(var23);
                  double var30 = Math.cos(var28);
                  double var32 = Math.sin(var28);
                  double var34 = var25[0] / var26;
                  double var36 = var25[1] / var26;
                  double var38 = var25[2] / var26;
                  double var40 = 1.0 - var30;
                  var17 = rotAround(var17, var34, var36, var38, var40, var30, var32);
                  var18 = rotAround(var18, var34, var36, var38, var40, var30, var32);
               }
            }

            double[] var42 = var1.get(var20).pt();
            double var43 = var1.get(var20).r;
            if (var8 != 0.0 && var11 > 1) {
               var43 *= 1.0 + var8 * (1.0 - (double)var20 / (double)(var11 - 1));
            }

            double var45 = var3 * (fbm3(var42[0], var42[1], var42[2], var5, 4.0, 3) - 0.5) * 2.0;
            double[][] var47 = new double[var6][];

            for (int var48 = 0; var48 < var6; var48++) {
               double var49 = 6.283185307179586 * (double)var48 / (double)var6;
               double var51 = Math.cos(var49);
               double var53 = Math.sin(var49);
               double var55 = 1.0;
               if (var2 > 0) {
                  var55 = 1.0 + 0.16 * (double)var2 / 5.0 * Math.sin((double)var2 * var49 + (double)var5);
                  var55 += 0.1 * (fbm3(var42[0] + 9.0 * var51, var42[2] + 9.0 * var53, var42[1], var5 + 7, 2.5, 3) - 0.5);
               }

               double var57 = Math.max(0.05, var43 * var55);
               // florabridge's ring construction, verbatim: the offset mixes
               // the transported frame (u*cos + v*sin)*r, and the wobble then
               // drifts x by u, y by v, z by v.
               var47[var48] = new double[]{
                  var42[0] + var17[0] * var51 * var57 + var18[0] * var53 * var57 + var17[0] * var45,
                  var42[1] + var17[1] * var51 * var57 + var18[1] * var53 * var57 + var18[1] * var45,
                  var42[2] + var17[2] * var51 * var57 + var18[2] * var53 * var57 + var18[2] * var45};
            }

            var19[var20] = var47;
         }

         for (int var58 = 0; var58 < var11 - 1; var58++) {
            for (int var59 = 0; var59 < var6; var59++) {
               double[] var60 = var19[var58][var59];
               double[] var61 = var19[var58][(var59 + 1) % var6];
               double[] var62 = var19[var58 + 1][(var59 + 1) % var6];
               double[] var63 = var19[var58 + 1][var59];
               this.emit(var60, var61, var62, var7, var10);
               this.emit(var60, var62, var63, var7, var10);
            }
         }

         double[][][] var64 = new double[][][]{var19[0], var19[var11 - 1]};
         double[][] var65 = new double[][]{var1.get(0).pt(), var1.get(var11 - 1).pt()};
         double[][] var66 = new double[][]{var13[0], var13[var11 - 1]};

         for (int var67 = 0; var67 < 2; var67++) {
            for (int var68 = 0; var68 < var6; var68++) {
               if (var66[var67][1] >= 0.0) {
                  this.emit(var65[var67], var64[var67][(var68 + 1) % var6], var64[var67][var68], var7, var10);
               } else {
                  this.emit(var65[var67], var64[var67][var68], var64[var67][(var68 + 1) % var6], var7, var10);
               }
            }
         }
      }

      static double[] rotAround(double[] var0, double var1, double var3, double var5, double var7, double var9, double var11) {
         // ROUND 11 FIX: var7 arrives AS florabridge's c1 = 1-c. The first
         // draft re-inverted it (1 - c1 = c), turning the rotation matrix
         // non-orthonormal - transported frames grew ~2x per rotation and
         // later rings exploded ~1000px off (caught by the _reference
         // vertex-parity gate, which is exactly what it is for).
         double var13 = var7;
         return new double[]{
            var0[0] * (var13 * var1 * var1 + var9) + var0[1] * (var13 * var1 * var3 - var11 * var5)
               + var0[2] * (var13 * var1 * var5 + var11 * var3),
            var0[0] * (var13 * var1 * var3 + var11 * var5) + var0[1] * (var13 * var3 * var3 + var9)
               + var0[2] * (var13 * var3 * var5 - var11 * var1),
            var0[0] * (var13 * var1 * var5 - var11 * var3) + var0[1] * (var13 * var3 * var5 + var11 * var1)
               + var0[2] * (var13 * var5 * var5 + var9)};
      }

      /** One organic foliage lobe (florabridge blob). */
      void blob(double[] var1, double[] var2, int var3, double var4, int var5, int var6, double[] var7, double var8,
                FPart var10) {
         double[][] var11 = new double[var6 + 1][];
         int var12 = 0;

         for (int var13 = 0; var13 <= var6; var13++) {
            double var14 = 3.141592653589793 * (double)var13 / (double)var6;
            double[] var16 = new double[var5 * 3];

            for (int var17 = 0; var17 < var5; var17++) {
               double var18 = 6.283185307179586 * (double)var17 / (double)var5;
               double var20 = Math.sin(var14) * Math.cos(var18);
               double var22 = Math.cos(var14);
               double var24 = Math.sin(var14) * Math.sin(var18);
               double var26 = fbm3(var1[0] + var20 * 5.0, var1[1] + var22 * 5.0, var1[2] + var24 * 5.0, var3, 3.0, 3);
               double var28 = 1.0 + (var26 - 0.5) * 2.0 * var4 * 0.35;
               var28 *= (0.75 + 0.25 * var8) * (0.85 + 0.3 * var26 * var8);
               var16[var17 * 3] = var1[0] + var20 * var2[0] * var28;
               var16[var17 * 3 + 1] = var1[1] + var22 * var2[1] * var28;
               var16[var17 * 3 + 2] = var1[2] + var24 * var2[2] * var28;
               var12++;
            }

            var11[var13] = var16;
         }

         for (int var30 = 0; var30 < var6; var30++) {
            for (int var31 = 0; var31 < var5; var31++) {
               double[] var32 = vAt(var11, var30, var31);
               double[] var33 = vAt(var11, var30, (var31 + 1) % var5);
               double[] var34 = vAt(var11, var30 + 1, var31);
               double[] var35 = vAt(var11, var30 + 1, (var31 + 1) % var5);
               this.emit(var32, var33, var34, var7, var10);
               this.emit(var33, var35, var34, var7, var10);
            }
         }
      }

      /** The blob surface vertices ROUNDED to 3 decimals (florabridge's
       * want_verts path - only the canopy point samples use this). */
      List<double[]> blobVerts(double[] var1, double[] var2, int var3, double var4, int var5, int var6, double var7) {
         ArrayList<double[]> var8 = new ArrayList<>();

         for (int var9 = 0; var9 <= var6; var9++) {
            double var10 = 3.141592653589793 * (double)var9 / (double)var6;

            for (int var12 = 0; var12 < var5; var12++) {
               double var13 = 6.283185307179586 * (double)var12 / (double)var5;
               double var15 = Math.sin(var10) * Math.cos(var13);
               double var17 = Math.cos(var10);
               double var19 = Math.sin(var10) * Math.sin(var13);
               double var21 = fbm3(var1[0] + var15 * 5.0, var1[1] + var17 * 5.0, var1[2] + var19 * 5.0, var3, 3.0, 3);
               double var23 = 1.0 + (var21 - 0.5) * 2.0 * var4 * 0.35;
               var23 *= (0.75 + 0.25 * var7) * (0.85 + 0.3 * var21 * var7);
               var8.add(new double[]{round3(var1[0] + var15 * var2[0] * var23), round3(var1[1] + var17 * var2[1] * var23),
                  round3(var1[2] + var19 * var2[2] * var23)});
            }
         }

         return var8;
      }

      static double round3(double var0) {
         return (double)Math.round(var0 * 1000.0) / 1000.0;
      }

      static double[] vAt(double[][] var0, int var1, int var2) {
         double[] var3 = var0[var1];
         int var4 = var2 * 3;
         return new double[]{var3[var4], var3[var4 + 1], var3[var4 + 2]};
      }

      static void surfacePoints(List<St> var0, List<double[]> var1) {
         for (int var2 = 0; var2 < var0.size(); var2++) {
            St var3 = var0.get(var2);
            if (var3.r <= 0.3 || var2 == 0 || var2 == var0.size() - 1) {
               var1.add(new double[]{var3.x, var3.y, var3.z});
            } else {
               for (int var4 = 0; var4 < 4; var4++) {
                  double var5 = 6.283185307179586 * (double)var4 / 4.0 + 0.4;
                  var1.add(new double[]{var3.x + var3.r * Math.cos(var5), var3.y, var3.z + var3.r * Math.sin(var5)});
               }
            }
         }
      }

      // ---------- param readers (mirror _kv/json shapes) ----------
      static double num(JsonObject var0, String var1, double var2) {
         if (var0 != null && var0.has(var1)) {
            JsonElement var4 = var0.get(var1);
            return var4.isJsonPrimitive() ? var4.getAsJsonPrimitive().getAsDouble() : var2;
         } else {
            return var2;
         }
      }

      static String str(JsonObject var0, String var1, String var2) {
         if (var0 != null && var0.has(var1)) {
            JsonElement var3 = var0.get(var1);
            return var3.isJsonPrimitive() ? var3.getAsString() : var2;
         } else {
            return var2;
         }
      }

      static double[] tup(JsonObject var0, String var1) {
         if (var0 != null && var0.has(var1) && var0.get(var1).isJsonArray()) {
            JsonArray var2 = var0.getAsJsonArray(var1);
            double[] var3 = new double[var2.size()];

            for (int var4 = 0; var4 < var2.size(); var4++) {
               var3[var4] = var2.get(var4).getAsDouble();
            }

            return var3;
         } else {
            return null;
         }
      }

      static double[] tupOr(JsonObject var0, String var1, double[] var2) {
         double[] var3 = tup(var0, var1);
         if (var3 == null || var3.length == 0) {
            return var2;
         } else if (var3.length == 3) {
            return var3;
         } else if (var3.length < 3) {
            double[] var4 = new double[]{0.0, 0.0, 0.0};
            System.arraycopy(var3, 0, var4, 0, var3.length);
            return var4;
         } else {
            return new double[]{var3[0], var3[1], var3[2]};
         }
      }

      static List<double[]> pathOf(JsonObject var0, String var1) {
         ArrayList<double[]> var2 = new ArrayList<>();
         if (var0 != null && var0.has(var1) && var0.get(var1).isJsonArray()) {
            for (JsonElement var4 : var0.getAsJsonArray(var1)) {
               if (var4.isJsonArray()) {
                  JsonArray var5 = var4.getAsJsonArray();
                  if (var5.size() >= 3) {
                     var2.add(new double[]{var5.get(0).getAsDouble(), var5.get(1).getAsDouble(), var5.get(2).getAsDouble()});
                  }
               }
            }
         }

         return var2;
      }

      static List<JsonObject> lobesOf(JsonObject var0) {
         ArrayList<JsonObject> var1 = new ArrayList<>();
         if (var0 != null && var0.has("lobe") && var0.get("lobe").isJsonArray()) {
            for (JsonElement var3 : var0.getAsJsonArray("lobe")) {
               if (var3.isJsonObject()) {
                  var1.add(var3.getAsJsonObject());
               }
            }
         }

         return var1;
      }
   }

   static double[] parseHexColor(String var0) {
      String var1 = var0 == null ? "" : var0.trim();
      if (var1.startsWith("#")) {
         var1 = var1.substring(1);
      }

      if (var1.length() == 6) {
         try {
            return new double[]{(double)Integer.parseInt(var1.substring(0, 2), 16),
               (double)Integer.parseInt(var1.substring(2, 4), 16), (double)Integer.parseInt(var1.substring(4, 6), 16), 255.0};
         } catch (NumberFormatException var3) {
         }
      }

      return new double[]{107.0, 74.0, 42.0, 255.0};
   }

   // florabridge's per-kind BUILD fallback colours (build(), not parse()).
   static final double[] TRUNK_C = new double[]{107.0, 74.0, 42.0, 255.0};
   static final double[] ROOT_C = new double[]{92.0, 62.0, 36.0, 255.0};
   static final double[] BRANCH_C = new double[]{107.0, 74.0, 42.0, 255.0};
   static final double[] CANOPY_C = new double[]{58.0, 107.0, 58.0, 255.0};
   static final double[] MOSS_C = new double[]{74.0, 122.0, 74.0, 255.0};
   static final double[] FLOAT_C = new double[]{140.0, 150.0, 90.0, 255.0};

   /** One tube station: a point plus its radius. */
   static final class St {
      final double x, y, z, r;

      St(double var1, double var3, double var5, double var7) {
         this.x = var1;
         this.y = var3;
         this.z = var5;
         this.r = var7;
      }

      double[] pt() {
         return new double[]{this.x, this.y, this.z};
      }
   }

   /** One authored part being rebuilt. */
   static final class FPart {
      final String kind;
      final String pid;
      final JsonObject params;
      String mat = "";
      final List<double[]> points = new ArrayList<>();
      final List<double[]> surf = new ArrayList<>();

      FPart(String var1, String var2, JsonObject var3) {
         this.kind = var1;
         this.pid = var2;
         this.params = var3;
      }
   }

   // ====================================================================
   // NOISE - md5-seeded value noise, byte-exact with florabridge's hash01
   // ====================================================================
   static double hash01(long var0, long var1, long var2, long var3) {
      try {
         MessageDigest var5 = MessageDigest.getInstance("MD5");
         String var6 = var0 + "," + var1 + "," + var2 + "," + var3;
         byte[] var7 = var5.digest(var6.getBytes(StandardCharsets.UTF_8));
         long var8 = (long)(var7[0] & 255) << 24 | (long)(var7[1] & 255) << 16 | (long)(var7[2] & 255) << 8
            | (long)(var7[3] & 255);
         return (double)var8 / 4294967295.0;
      } catch (Exception var10) {
         return 0.0;
      }
   }

   static double vnoise3(double var0, double var2, double var4, long var6, double var8) {
      double var10 = var0 / var8;
      double var12 = var2 / var8;
      double var14 = var4 / var8;
      long var16 = (long)Math.floor(var10);
      long var18 = (long)Math.floor(var12);
      long var20 = (long)Math.floor(var14);
      double var22 = var10 - (double)var16;
      double var24 = var12 - (double)var18;
      double var26 = var14 - (double)var20;
      double var28 = var22 * var22 * (3.0 - 2.0 * var22);
      double var30 = var24 * var24 * (3.0 - 2.0 * var24);
      double var32 = var26 * var26 * (3.0 - 2.0 * var26);
      double var34 = hash01(var16, var18, var20, var6);
      double var36 = hash01(var16 + 1L, var18, var20, var6);
      double var38 = hash01(var16, var18 + 1L, var20, var6);
      double var40 = hash01(var16 + 1L, var18 + 1L, var20, var6);
      double var42 = hash01(var16, var18, var20 + 1L, var6);
      double var44 = hash01(var16 + 1L, var18, var20 + 1L, var6);
      double var46 = hash01(var16, var18 + 1L, var20 + 1L, var6);
      double var48 = hash01(var16 + 1L, var18 + 1L, var20 + 1L, var6);
      double var50 = var34 + var28 * (var36 - var34);
      double var52 = var38 + var28 * (var40 - var38);
      double var54 = var42 + var28 * (var44 - var42);
      double var56 = var46 + var28 * (var48 - var46);
      double var58 = var50 + var30 * (var52 - var50);
      double var60 = var54 + var30 * (var56 - var54);
      return var58 + var32 * (var60 - var58);
   }

   static double fbm3(double var0, double var2, double var4, long var6, double var8, int var10) {
      double var11 = 0.0;
      double var13 = 1.0;
      double var15 = 0.0;
      double var17 = var8;

      for (int var19 = 0; var19 < var10; var19++) {
         var11 += var13 * vnoise3(var0, var2, var4, var6 + (long)(var19 * 131), var17);
         var15 += var13;
         var13 *= 0.5;
         var17 *= 0.5;
      }

      return var11 / var15;
   }
}
