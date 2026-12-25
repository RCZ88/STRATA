package bf.world.gen;

import bf.game.AssetRegistry;
import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public final class StructureLoader {
   public static final int REGION = 11;
   /** v5.8: every shipped structure template key (loaded from the classpath
   * when no ./structures directory exists - see loadAll). */
   private static final String[] ALL_STRUCTURE_KEYS = new String[]{
      "blast_hall_04",
      "habitat_theta_7",
      "outpost_field_workshop",
      "security_gatehouse_bunker",
      "industrial_kiln_foundry",
      "perimeter_watchtower",
      "raider_camp_outpost",
      "ruined_gloom_vault",
      "tree_sluice_cedar_m",
      "tree_sluice_cedar_l",
      "tree_sluice_cedar_xl",
      "tree_spire_cypress_m",
      "tree_spire_cypress_l",
      "tree_spire_cypress_xl",
      "tree_cinder_banyan_m",
      "tree_cinder_banyan_l",
      "tree_cinder_banyan_xl",
      "tree_abyssal_mangrove_m",
      "tree_abyssal_mangrove_l",
      "tree_abyssal_mangrove_xl",
      "tree_conduit_strangler_m",
      "tree_conduit_strangler_l",
      "tree_conduit_strangler_xl",
      "tree_rift_helix_banyan_m",
      "tree_rift_helix_banyan_l",
      "tree_rift_helix_banyan_xl",
      "flora_conduit_mycelium_column",
      "flora_rebar_weeping_cedar",
      "flora_wind_iron_pine",
      "litho_resonant_tuning_spire",
      "litho_siphon_glass_chimney",
      "litho_slag_dendrite_spire",
      "anomaly_prism_lattice_arbor"
   };
   static final int MAX_SLOPE_DELTA = 22;
   // ------------------------------------------------------------------------
   // STAGE-3A: the per-stratum landmark scope. regionPlacement used to roll
   // from the FLAT global landmark list (any landmark could land in any
   // stratum); each key now declares the strata that own it - the SAME canon
   // region_flora.json drives per-stratum species (S1 cedar / S2 banyan +
   // slag / S3 mangrove + siphon / S4 cypress + tuning spires / S5 helix),
   // the campSockets structures declare the built set (S1: habitat /
   // watchtower / raider outpost / workshop; S2: kiln foundry / gatehouse
   // bunker / gloom vault), and the Under-Shelf band (surface Y+1 < 55, the
   // exact activePool() law of RegionFlora) owns the conduit strangler /
   // mycelium column cohort - plus blast_hall_04, which the Stage-3A brief
   // pins to the Under-Shelf as the deep boss arena.
   //
   // Scope grammar per value: "1".."5" = a surface stratum id;
   // "under" = the Under-Shelf band of S1/S2 (placement median Y+1 < 55) -
   // Under-Shelf keys never roll on shelf/surface/basin/spire ground, and
   // surface keys never roll under the shelf.
   // ------------------------------------------------------------------------
   private static final Map<String, String> STRATUM_SCOPE = Map.ofEntries(
      Map.entry("habitat_theta_7", "1"),
      Map.entry("perimeter_watchtower", "1"),
      Map.entry("raider_camp_outpost", "1"),
      Map.entry("outpost_field_workshop", "1"),
      Map.entry("industrial_kiln_foundry", "2"),
      Map.entry("security_gatehouse_bunker", "2"),
      Map.entry("ruined_gloom_vault", "2"),
      Map.entry("blast_hall_04", "under"),
      Map.entry("tree_sluice_cedar_m", "1"),
      Map.entry("tree_sluice_cedar_l", "1"),
      Map.entry("tree_sluice_cedar_xl", "1"),
      Map.entry("tree_cinder_banyan_m", "2"),
      Map.entry("tree_cinder_banyan_l", "2"),
      Map.entry("tree_cinder_banyan_xl", "2"),
      Map.entry("tree_abyssal_mangrove_m", "3"),
      Map.entry("tree_abyssal_mangrove_l", "3"),
      Map.entry("tree_abyssal_mangrove_xl", "3"),
      Map.entry("tree_spire_cypress_m", "4"),
      Map.entry("tree_spire_cypress_l", "4"),
      Map.entry("tree_spire_cypress_xl", "4"),
      Map.entry("tree_rift_helix_banyan_m", "5"),
      Map.entry("tree_rift_helix_banyan_l", "5"),
      Map.entry("tree_rift_helix_banyan_xl", "5"),
      Map.entry("tree_conduit_strangler_m", "under"),
      Map.entry("tree_conduit_strangler_l", "under"),
      Map.entry("tree_conduit_strangler_xl", "under"),
      Map.entry("flora_conduit_mycelium_column", "under"),
      Map.entry("flora_rebar_weeping_cedar", "2"),
      Map.entry("flora_wind_iron_pine", "3"),
      Map.entry("litho_resonant_tuning_spire", "4"),
      Map.entry("litho_siphon_glass_chimney", "3"),
      Map.entry("litho_slag_dendrite_spire", "2"),
      Map.entry("anomaly_prism_lattice_arbor", "4")
   );
   /** STAGE-3A: the Under-Shelf band law - the exact RegionFlora.activePool
   * window (surface + 1 < underShelfY 55). */
   public static final int UNDER_SHELF_Y = 55;

   /** STAGE-3A: is this landmark legal at (stratum, medianSurfaceY)? A null
   * scope (a custom ./structures import with no authored row) stays legal
   * everywhere - the legacy fallback, never a hard refusal. */
   public static boolean landmarkAllowedIn(String key, int stratum, int medianY) {
      String scope = STRATUM_SCOPE.get(key);
      if (scope == null) {
         return true;
      }
      if ("under".equals(scope)) {
         return (stratum == 1 || stratum == 2) && medianY + 1 < UNDER_SHELF_Y;
      }
      return scope.equals(Integer.toString(stratum));
   }

   /** STAGE-3A gate/debug accessor: the authored scope row of a key (null =
   * unscoped custom import). */
   public static String stratumScopeOf(String key) {
      return STRATUM_SCOPE.get(key);
   }
   /** R20.2 (2026.12.19-2 routing law): the retired 19-1 FLORA-track XL titans
   * (13,884..20,638 tris) must NEVER import or register under landmark names.
   * This is the intake blacklist for BOTH tracks: a structure template or a
   * flora manifest stem matching one of these keys that arrives as the WRONG
   * TRACK (a smooth flora doc wearing a landmark name) is refused loudly
   * (SYSTEM error, never a silent skip). The keys themselves stay legitimate
   * as BLOCK-FORM structures - the guard fires on the flora side (FloraMesh
   * manifest) and on the structure side only for flora-format payloads. */
   public static final java.util.Set<String> RETIRED_FLORA_TITANS = java.util.Set.of(
      "tree_sluice_cedar_xl", "tree_cinder_banyan_xl", "tree_abyssal_mangrove_xl",
      "tree_spire_cypress_xl", "tree_conduit_strangler_xl", "tree_rift_helix_banyan_xl"
   );
   private final WorldGen gen;
   private final World world;
   private final List<StructureLoader.Landmark> landmarks = new ArrayList<>();
   private long stampCount;
   private long foundationCells;
   private long carvedCells;
   private static final Map<String, String> ALIAS_MAP = Map.of(
      "basalt",
      "monolith_plating",
      "debris",
      "rubble",
      "steel",
      "foundry_riveted_steel",
      "pipes",
      "rusted_pipes",
      "bus",
      "conduit_trim",
      "timber",
      "worn_timber_beam",
      "ceramic",
      "spire_ceramic",
      "bulkhead",
      "cushioned_bulkhead",
      "copper",
      "oxidized_copper_plate"
   );

   public World world() {
      return this.world;
   }

   public StructureLoader(World var1, WorldGen var2) {
      this.world = var1;
      this.gen = var2;
      this.loadAll();
   }

   public void loadAll() {
      this.landmarks.clear();
      Gson var1 = new Gson();
      ArrayList<String> var2 = new ArrayList();
      java.util.HashSet<String> loadedKeys = new java.util.HashSet<>();

      try {
         Path var3 = Path.of("structures");
         if (Files.isDirectory(var3)) {
            try (Stream<Path> var4 = Files.list(var3)) {
               var4.filter(var0 -> var0.toString().endsWith(".json")).forEach(var1x -> {
                  try {
                     var2.add(Files.readString(var1x));
                     String var5k = var1x.getFileName().toString();
                     loadedKeys.add(var5k.substring(0, var5k.length() - 5));
                  } catch (Exception var3x) {
                  }
               });
            }
         }
      } catch (Exception var16) {
      }

      // v5.8 CRITICAL FIX: this classpath fallback used to list only the 8
      // ORIGINAL buildings. The 24 newer templates (6 tree families x3 sizes,
      // 3 litho formations, macro flora, prism lattice arbor...) live in
      // resources/structures/ and are NEVER found by the Files.list("structures")
      // branch when the game runs from its own folder - so they silently never
      // loaded and NO region ever got its spec'd flora ("all the trees are the
      // same throughout all the regions"). Every shipped key is listed here now.
      for (String var6 : ALL_STRUCTURE_KEYS) {
         if (loadedKeys.contains(var6)) {
            continue;
         }

         try (InputStream var7 = StructureLoader.class.getResourceAsStream("/structures/" + var6 + ".json")) {
            if (var7 != null) {
               var2.add(new String(var7.readAllBytes(), StandardCharsets.UTF_8));
               loadedKeys.add(var6);
            }
         } catch (Exception var14) {
            System.err.println("[structures] " + var6 + " failed: " + var14);
         }
      }

      // ROUND 9: every template goes through the strict strata.structure.v1
      // adapter; rejections carry a reason instead of vanishing.
      int r9rejected = 0;

      for (String var21 : var2) {
         StringBuilder r9err = new StringBuilder();

         try {
            StructureLoader.Landmark var23 = this.parse((JsonObject)var1.fromJson(var21, JsonObject.class), r9err);
            if (var23 != null && var23.count > 0) {
               this.landmarks.add(var23);
            } else if (r9err.length() > 0) {
               r9rejected++;
               // R20.2 error taxonomy (2026.12.19-4): an unresolved material is
               // an ASSET error (the art side names a texture stem that maps to
               // no block id - the engine boots WITHOUT the template); anything
               // else is a corrupt stamp / loader-level SYSTEM error.
               String r20reason = r9err.toString();
               boolean r20asset = r20reason.contains("resolves to no canonical block");
               bf.debug.ErrorLedger.report(
                  r20asset ? bf.debug.ErrorLedger.Kind.ASSET : bf.debug.ErrorLedger.Kind.SYSTEM,
                  "structures", "template", r20reason);
               System.err.println("[structures] REJECTED template: " + r9err);
            }
         } catch (Exception var10) {
            r9rejected++;
            bf.debug.ErrorLedger.report(bf.debug.ErrorLedger.Kind.SYSTEM, "structures", "template",
               "loader crash while parsing a template: " + var10);
            System.err.println("[structures] REJECTED template (exception): " + var10);
         }
      }

      if (r9rejected > 0) {
         System.err.println("[structures] " + r9rejected + " template(s) rejected by the strata.structure.v1 contract (see above)");
      }

      this.landmarks.add(this.buildHydroSubstation());
      // ROUND 9 (COMMIT B): make the legacy-placement fallback state
      // observable - assets without authored placement metadata keep the
      // documented fallback behaviour, but the count is reported at load.
      int r9authored = 0;

      for (StructureLoader.Landmark r9lm : this.landmarks) {
         if (r9lm.hasAuthoredPlacement()) {
            r9authored++;
         }
      }

      if (r9authored < this.landmarks.size()) {
         System.out.println(
            "[structures] authored placement metadata: "
               + r9authored
               + "/"
               + this.landmarks.size()
               + " - the rest use the documented legacy fallback (trunk-column anchor, y=0 ground plane, contact band minY..minY+3)"
         );
      }

      // ROUND 10: the structure light channel (packed bits 51-54, authored
      // per material by the studio `material ... light=N` statement) is now
      // extracted. Observable at load so the not-yet-applied state can never
      // hide again (the light engine seeds from block ids only - see the
      // ROUND 10 report's limitations).
      int r10litCells = 0;

      for (StructureLoader.Landmark r10lm : this.landmarks) {
         for (int r10i = 0; r10i < r10lm.count; r10i++) {
            if (r10lm.cellLight[r10i] > 0) {
               r10litCells++;
            }
         }
      }

      if (r10litCells > 0) {
         System.out.println("[structures] authored light channel: " + r10litCells + " cells carry light 1-15 (extracted; /spatial shows the per-structure count)");
      }

      // R23 W8 (STUDIO-EXPORT INTAKE, read-only): per-titan provenance report.
      // Every tree_*_xl landmark prints its authored seed + cell count +
      // provenance verdict so the Round-4 drop-in swap is VERIFIABLE: the
      // studio blockform exports (seeds 11/21/4711) replace the engine
      // stand-ins (1104/3304/3307/6604 - R20.2 spec; 2204/4404 - mesh-species
      // conversion) under the SAME key, and this line flips to STUDIO EXPORT.
      for (StructureLoader.Landmark w8lm : this.landmarks) {
         if (!w8lm.key.startsWith("tree_") || !w8lm.key.endsWith("_xl")) {
            continue;
         }
         String w8prov;
         if (!w8lm.hasSeed) {
            w8prov = "UNKNOWN SEED (authoring gap)";
         } else if (w8lm.seed == 1104L || w8lm.seed == 3304L || w8lm.seed == 3307L
             || w8lm.seed == 6604L) {
            w8prov = "ENGINE STAND-IN (R20.2 2026.12.19-2 spec)";
         } else if (w8lm.seed == 2204L || w8lm.seed == 4404L) {
            w8prov = "ENGINE STAND-IN (mesh-species conversion)";
         } else {
            w8prov = "STUDIO EXPORT (drop-in swap in effect)";
         }
         System.out.println("[structures] W8 provenance: " + w8lm.key + " seed="
            + (w8lm.hasSeed ? String.valueOf(w8lm.seed) : "?") + " cells=" + w8lm.count
            + " provenance=" + w8prov);
      }

      ArrayList var19 = new ArrayList();

      for (StructureLoader.Landmark var24 : this.landmarks) {
         var19.add(var24.key);
      }

      System.out.println("[structures] " + this.landmarks.size() + " landmarks loaded: " + var19);
   }

   /** ROUND 9 strict integer read for the structure contract: the element
    * must be a JSON number that is finite AND integral. Gson's getAsInt
    * silently truncates 3.7 -> 3 and maps NaN -> 0; this rejects both so a
    * malformed asset is never silently reinterpreted. Returns
    * Integer.MIN_VALUE as a sentinel and appends a reason to varErr. */
   private static int strictInt(JsonElement var0, String varField, StringBuilder varErr, String varKey) {
      if (var0 == null || !var0.isJsonPrimitive() || var0.getAsJsonPrimitive().isString() || var0.getAsJsonPrimitive().isBoolean()) {
         varErr.append(varKey).append(": field '").append(varField).append("' must be an integer number; ");
         return Integer.MIN_VALUE;
      }

      double var1;

      try {
         var1 = var0.getAsDouble();
      } catch (NumberFormatException var3x) {
         varErr.append(varKey).append(": field '").append(varField).append("' is not a finite number; ");
         return Integer.MIN_VALUE;
      }

      if (!Double.isFinite(var1) || var1 != Math.floor(var1) || Math.abs(var1) >= 9.007199254740992E15) {
         varErr.append(varKey).append(": field '").append(varField).append("' must be a finite integer, got ").append(var1).append("; ");
         return Integer.MIN_VALUE;
      }

      return (int)var1;
   }

   /** ROUND 9: the strata.structure.v1 adapter is now the ONLY entry point
    * and it enforces the spatial contract (docs/ROUND9_SPATIAL_CONTRACTS.md §1/§5):
    *  - the file must declare format == "strata.structure.v1";
    *  - size/cells/materials are validated (bounds, integrality, finiteness);
    *  - a cell outside the declared size is a CONTRACT VIOLATION -> reject;
    *  - the OCCUPIED bounding box is computed from the actual cells (the
    *    declared size is only a bounding box: shipped structures fill 4.8-43 %
    *    of it - the empty space is part of the asset and must survive parsing);
    *  - an unresolved alias/texture is a CONTRACT VIOLATION -> REJECT with
    *    the structure key, the material id, the alias and the texture in the
    *    reason, plus the fix (Rule 19: never default, never block-35).
    * Returns null with a reason in varErr on any violation. */
   public StructureLoader.Landmark parse(JsonObject var1, StringBuilder varErr) {
      String varFmt = var1.has("format") && var1.get("format").isJsonPrimitive() && !var1.get("format").isJsonNull()
         ? var1.get("format").getAsString() : null;
      if (!"strata.structure.v1".equals(varFmt)) {
         varErr.append("format must be \"strata.structure.v1\", got: ")
            .append(varFmt == null ? "<missing>" : varFmt)
            .append(" (name: ")
            .append(var1.has("name") && !var1.get("name").isJsonNull() ? var1.get("name").getAsString() : "<missing>")
            .append(")");
         return null;
      }

      StructureLoader.Landmark var2 = new StructureLoader.Landmark();
      var2.key = var1.has("name") ? var1.get("name").getAsString() : "structure";
      var2.name = var2.key;
      var2.schemaVersion = varFmt;
      // R23 W8 (studio-export intake, read-only): the authored seed is part of
      // the titan provenance contract (studio exports carry seeds 11/21/4711;
      // engine stand-ins carry 1104/3304/3307/6604/2204/4404). Captured at parse
      // so the boot provenance report can verify the Round-4 drop-in swap.
      if (var1.has("seed") && var1.get("seed").isJsonPrimitive() && !var1.get("seed").isJsonNull()) {
         try {
            var2.seed = var1.get("seed").getAsLong();
            var2.hasSeed = true;
         } catch (NumberFormatException varSeedNf) {
            var2.hasSeed = false;
         }
      }
      if (!var1.has("size") || !var1.get("size").isJsonArray()) {
         varErr.append(var2.key).append(": missing or malformed \"size\" array");
         return null;
      }

      JsonArray var3 = var1.getAsJsonArray("size");
      if (var3.size() != 3) {
         varErr.append(var2.key).append(": \"size\" must have 3 components, got ").append(var3.size());
         return null;
      }

      // ROUND 9: strict numeric reads - reject fractional, non-finite or
      // non-integer values instead of silently truncating (getAsInt on 3.7/NaN).
      int[] r9size = new int[3];

      for (int r9i = 0; r9i < 3; r9i++) {
         r9size[r9i] = strictInt(var3.get(r9i), "size[" + r9i + "]", varErr, var2.key);
         if (r9size[r9i] == Integer.MIN_VALUE) {
            return null;
         }
      }

      if (r9size[0] < 1 || r9size[1] < 1 || r9size[2] < 1 || r9size[0] > 256 || r9size[1] > 256 || r9size[2] > 256) {
         varErr.append(var2.key).append(": \"size\" out of contract range 1..256: ")
            .append(r9size[0]).append('x').append(r9size[1]).append('x').append(r9size[2]);
         return null;
      }

      var2.w = r9size[0];
      var2.h = r9size[1];
      var2.d = r9size[2];

      if (!var1.has("materials") || !var1.get("materials").isJsonArray()) {
         varErr.append(var2.key).append(": missing or malformed \"materials\" array");
         return null;
      }

      // (W1-H3: the old r9matWarns warn-latch is gone - unresolved materials
      // are hard rejects now, so there is no count to summarize.)

      for (JsonElement var5 : var1.getAsJsonArray("materials")) {
         JsonObject var6 = var5.getAsJsonObject();
         int var7 = strictInt(var6.get("id"), "materials.id", varErr, var2.key);
         if (var7 == Integer.MIN_VALUE) {
            return null;
         }

         if (var7 >= 0 && var7 < 32) {
            String var8 = var6.has("alias") ? var6.get("alias").getAsString() : "";
            String var9 = var6.has("texture") ? var6.get("texture").getAsString() : "";
            int var10 = 0;
            String var11 = AssetRegistry.get().blockKeyForTexture(var9);
            if (!var11.isEmpty()) {
               var10 = Blocks.idOf(var11);
            }

            if (var10 <= 0) {
               String var12 = ALIAS_MAP.get(var8);
               if (var12 != null) {
                  var10 = Blocks.idOf(var12);
               }
            }

            if (var10 <= 0) {
               var10 = Blocks.idOf(var9);
            }

            if (var10 <= 0) {
               // H3 second half / Rule 19: an unresolved alias/texture is a
               // CONTRACT VIOLATION, not a block-35 default. REJECT the whole
               // template with the full diagnosis + the fix in the message -
               // the caller prints it as
               // "[structures] REJECTED template: <reason>" and the world
               // boots without it. The author fixes the named field; nothing
               // is ever silently substituted with a foreign block.
               varErr.append(var2.key)
                  .append(": material id ").append(var7)
                  .append(" (alias '").append(var8)
                  .append("', texture '").append(var9)
                  .append("') resolves to no canonical block - FIX: set the material's \"texture\" to a registered block texture stem (AssetRegistry blockKeyForTexture), or its \"alias\" to one of ")
                  .append(ALIAS_MAP.keySet())
                  .append(", or name a canonical block key directly. The block-35 default is disabled (Rule 19: fail loudly, never default)");
               return null;
            }

            var2.matBlocks[var7] = var10;
            var2.matAlias[var7] = var8;
         } else {
            varErr.append(var2.key).append(": material id ").append(var7).append(" outside contract range 0..31");
            return null;
         }
      }

      if (!var1.has("cells") || !var1.get("cells").isJsonArray()) {
         varErr.append(var2.key).append(": missing or malformed \"cells\" array");
         return null;
      }

      JsonArray var13 = var1.getAsJsonArray("cells");
      int var14 = var13.size();
      var2.count = var14;
      var2.cellX = new int[var14];
      var2.cellY = new int[var14];
      var2.cellZ = new int[var14];
      var2.cellMat = new byte[var14];
      var2.cellForm = new byte[var14];
      var2.cellOrient = new byte[var14];
      var2.cellDamage = new byte[var14];
      var2.cellLight = new byte[var14];
      // DesignBridge natural_column stores its fractional top (H/16) in
      // packed bits 55..58. Keep it separate from the legacy 8-bit
      // orientation channel so the renderer can consume the export exactly.
      var2.cellTopSixteenths = new byte[var14];
      // ROUND 9: occupied-space bookkeeping - the declared size is a bounding
      // box, NOT the occupied space. Track the real extents of the cells.
      int r9occMinX = Integer.MAX_VALUE, r9occMinY = Integer.MAX_VALUE, r9occMinZ = Integer.MAX_VALUE;
      int r9occMaxX = Integer.MIN_VALUE, r9occMaxY = Integer.MIN_VALUE, r9occMaxZ = Integer.MIN_VALUE;
      int r9defects = 0;

      for (int var15 = 0; var15 < var14; var15++) {
         JsonObject var16 = var13.get(var15).getAsJsonObject();
         if (!var16.has("at") || !var16.get("at").isJsonArray() || var16.getAsJsonArray("at").size() != 3) {
            if (r9defects < 3) {
               varErr.append(var2.key).append(": cell #").append(var15).append(" missing/malformed \"at\" array; ");
            }

            r9defects++;
            continue;
         }

         JsonArray var17 = var16.getAsJsonArray("at");
         int r9cx = strictInt(var17.get(0), "cells[" + var15 + "].at[0]", varErr, var2.key);
         int r9cy = strictInt(var17.get(1), "cells[" + var15 + "].at[1]", varErr, var2.key);
         int r9cz = strictInt(var17.get(2), "cells[" + var15 + "].at[2]", varErr, var2.key);
         if (r9cx == Integer.MIN_VALUE || r9cy == Integer.MIN_VALUE || r9cz == Integer.MIN_VALUE) {
            return null;
         }

         if (!var16.has("packed") || !var16.get("packed").isJsonPrimitive()) {
            if (r9defects < 3) {
               varErr.append(var2.key).append(": cell #").append(var15).append(" missing \"packed\"; ");
            }

            r9defects++;
            continue;
         }

         long var18 = var16.get("packed").getAsLong();
         int r9matId = (int)(var18 & 65535L);
         // ROUND 9: cells must live inside the DECLARED volume (exclusive
         // maximum) and their material id must address the 32-slot table.
         if (r9cx < 0 || r9cx >= var2.w || r9cy < 0 || r9cy >= var2.h || r9cz < 0 || r9cz >= var2.d) {
            if (r9defects < 3) {
               varErr.append(var2.key).append(": cell #").append(var15).append(" at [")
                  .append(r9cx).append(',').append(r9cy).append(',').append(r9cz)
                  .append("] outside declared size ")
                  .append(var2.w).append('x').append(var2.h).append('x').append(var2.d).append("; ");
            }

            r9defects++;
            continue;
         }

         if (r9matId > 31) {
            if (r9defects < 3) {
               varErr.append(var2.key).append(": cell #").append(var15).append(" material id ").append(r9matId)
                  .append(" outside contract range 0..31; ");
            }

            r9defects++;
            continue;
         }

         var2.cellX[var15] = r9cx;
         var2.cellY[var15] = r9cy;
         var2.cellZ[var15] = r9cz;
         var2.cellMat[var15] = (byte)((int)(var18 & 65535L));
         var2.cellForm[var15] = (byte)((int)(var18 >> 16 & 63L));
         var2.cellOrient[var15] = (byte)((int)(var18 >> 22 & 255L));
         var2.cellTopSixteenths[var15] = (byte)((int)(var18 >> 55 & 15L));
         // ROUND 10 FIX (caught by the Studio-parity check): the old read
         // `packed >> 48 & 255` mixed CLADMASK bit 48, CRACK bits 49-50 AND
         // the LIGHT bits 51-54 into one byte (cells read "damage 40/48/64"
         // where the studio authored crack 0-3). The structurebridge packed
         // layout is: crack:49-50, light:51-54. Both fields are now read
         // separately per contract; the light channel is counted in the load
         // summary and exposed in /spatial + the parity dump.
         var2.cellDamage[var15] = (byte)((int)(var18 >> 49 & 3L));
         var2.cellLight[var15] = (byte)((int)(var18 >> 51 & 15L));
         r9occMinX = Math.min(r9occMinX, r9cx);
         r9occMinY = Math.min(r9occMinY, r9cy);
         r9occMinZ = Math.min(r9occMinZ, r9cz);
         r9occMaxX = Math.max(r9occMaxX, r9cx);
         r9occMaxY = Math.max(r9occMaxY, r9cy);
         r9occMaxZ = Math.max(r9occMaxZ, r9cz);
      }

      if (r9defects > 0) {
         varErr.insert(0, var2.key + ": " + r9defects + " contract violation(s) - ")
            .append(r9defects > 3 ? "... (total " + r9defects + ")" : "");
         return null;
      }

      if (var14 == 0) {
         varErr.append(var2.key).append(": structure declares zero cells");
         return null;
      }

      var2.occMinX = r9occMinX;
      var2.occMinY = r9occMinY;
      var2.occMinZ = r9occMinZ;
      var2.occMaxX = r9occMaxX;
      var2.occMaxY = r9occMaxY;
      var2.occMaxZ = r9occMaxZ;

      // ROUND 9 (COMMIT B): the OPTIONAL authored placement metadata
      // (strata.placement.v1, docs/ROUND9_SPATIAL_CONTRACTS.md s4). Present =
      // the asset states its own placement origin / ground plane / contact
      // columns; the runtime uses them AS AUTHORED. Present-but-invalid =
      // rejection (no silent partial reads). Absent = the documented legacy
      // fallback applies (trunk-column anchor, y=0 ground plane, contact
      // band minY..minY+3) and the load summary reports the fallback count.
      if (var1.has("placement") && !var1.get("placement").isJsonNull()) {
         if (!var1.get("placement").isJsonObject()) {
            varErr.append(var2.key).append(": \"placement\" must be an object");
            return null;
         }

         JsonObject r9pl = var1.getAsJsonObject("placement");
         String r9ps = r9pl.has("schema") && r9pl.get("schema").isJsonPrimitive() ? r9pl.get("schema").getAsString() : null;
         if (!"strata.placement.v1".equals(r9ps)) {
            varErr.append(var2.key).append(": placement.schema must be \"strata.placement.v1\", got ")
               .append(r9ps == null ? "<missing>" : r9ps);
            return null;
         }

         if (r9pl.has("anchor")) {
            if (!r9pl.get("anchor").isJsonArray() || r9pl.getAsJsonArray("anchor").size() != 3) {
               varErr.append(var2.key).append(": placement.anchor must be [x,y,z]");
               return null;
            }

            int r9ax = strictInt(r9pl.getAsJsonArray("anchor").get(0), "placement.anchor[0]", varErr, var2.key);
            int r9ay = strictInt(r9pl.getAsJsonArray("anchor").get(1), "placement.anchor[1]", varErr, var2.key);
            int r9az = strictInt(r9pl.getAsJsonArray("anchor").get(2), "placement.anchor[2]", varErr, var2.key);
            if (r9ax == Integer.MIN_VALUE || r9ay == Integer.MIN_VALUE || r9az == Integer.MIN_VALUE) {
               return null;
            }

            if (r9ax < 0 || r9ax >= var2.w || r9ay < 0 || r9ay >= var2.h || r9az < 0 || r9az >= var2.d) {
               varErr.append(var2.key).append(": placement.anchor [").append(r9ax).append(',').append(r9ay).append(',')
                  .append(r9az).append("] outside declared size");
               return null;
            }

            var2.anchorX = r9ax;
            var2.anchorY = r9ay;
            var2.anchorZ = r9az;
            var2.hasAnchor = true;
         }

         if (r9pl.has("groundPlaneY")) {
            int r9g = strictInt(r9pl.get("groundPlaneY"), "placement.groundPlaneY", varErr, var2.key);
            if (r9g == Integer.MIN_VALUE) {
               return null;
            }

            if (r9g < 0 || r9g >= var2.h) {
               varErr.append(var2.key).append(": placement.groundPlaneY ").append(r9g).append(" outside 0..").append(var2.h - 1);
               return null;
            }

            var2.groundPlaneY = r9g;
            var2.hasGroundPlane = true;
         }

         // R20.2 (S2 open-water anchoring, 2026.12.19-2): the authored
         // waterline plane - the LOCAL Y that must sit at the world water
         // surface. Validated against the asset's height like groundPlaneY;
         // absent = legacy dry-ground placement, bit-identical to before.
         if (r9pl.has("waterline")) {
            int r20wl = strictInt(r9pl.get("waterline"), "placement.waterline", varErr, var2.key);
            if (r20wl == Integer.MIN_VALUE) {
               return null;
            }

            if (r20wl < 1 || r20wl >= var2.h) {
               varErr.append(var2.key).append(": placement.waterline ").append(r20wl).append(" outside 1..").append(var2.h - 1);
               return null;
            }

            var2.waterline = r20wl;
            var2.hasWaterline = true;
         }

         if (r9pl.has("contact")) {
            if (!r9pl.get("contact").isJsonArray()) {
               varErr.append(var2.key).append(": placement.contact must be an array of [x,z] columns");
               return null;
            }

            JsonArray r9ct = r9pl.getAsJsonArray("contact");
            ArrayList<Integer> r9cols = new ArrayList<>();

            for (JsonElement r9ce : r9ct) {
               if (!r9ce.isJsonArray() || r9ce.getAsJsonArray().size() != 2) {
                  varErr.append(var2.key).append(": placement.contact entries must be [x,z]");
                  return null;
               }

               int r9cx = strictInt(r9ce.getAsJsonArray().get(0), "placement.contact[x]", varErr, var2.key);
               int r9cz = strictInt(r9ce.getAsJsonArray().get(1), "placement.contact[z]", varErr, var2.key);
               if (r9cx == Integer.MIN_VALUE || r9cz == Integer.MIN_VALUE) {
                  return null;
               }

               if (r9cx < 0 || r9cx >= var2.w || r9cz < 0 || r9cz >= var2.d) {
                  varErr.append(var2.key).append(": placement.contact column [").append(r9cx).append(',').append(r9cz)
                     .append("] outside declared size");
                  return null;
               }

               r9cols.add(r9cx);
               r9cols.add(r9cz);
            }

            var2.contactXZ = new int[r9cols.size()];

            for (int r9i = 0; r9i < r9cols.size(); r9i++) {
               var2.contactXZ[r9i] = r9cols.get(r9i);
            }

            var2.hasContact = true;
         }

         var2.placementSchema = r9ps;
      }

      // ROUND 8 FIX (COMMIT 2B): resolve the trunk column (most cells per
      // (x,z) column, deterministic tie-break) for the placement anchor.
      int[] r8colCount = new int[var2.w * var2.d];

      for (int r8i = 0; r8i < var14; r8i++) {
         int r8col = var2.cellX[r8i] * var2.d + var2.cellZ[r8i];
         if (r8col >= 0 && r8col < r8colCount.length) {
            r8colCount[r8col]++;
         }
      }

      int r8bestCol = -1;
      int r8bestCount = 0;

      for (int r8i = 0; r8i < r8colCount.length; r8i++) {
         if (r8colCount[r8i] > r8bestCount) {
            r8bestCount = r8colCount[r8i];
            r8bestCol = r8i;
         }
      }

      if (r8bestCol >= 0) {
         var2.trunkX = r8bestCol / var2.d;
         var2.trunkZ = r8bestCol % var2.d;
         var2.trunkResolved = true;
      }

      return var2;
   }

   public List<StructureLoader.Landmark> all() {
      return this.landmarks;
   }

   public StructureLoader.Landmark get(String var1) {
      for (StructureLoader.Landmark var3 : this.landmarks) {
         if (var3.key.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public int[] locateNear(String var1, int var2, int var3) {
      StructureLoader.Placement var4 = this.regionPlacement(var2, var3);
      return var4 != null && var4.landmark.key.equals(var1) ? new int[]{var4.ax, var4.ay, var4.az} : null;
   }

   public int[] spawnAnchor() {
      StructureLoader.Placement var1 = this.regionPlacement(0, 0);
      return var1 == null ? null : new int[]{var1.ax, var1.ay, var1.az, var1.landmark != null ? 1 : 0};
   }

   public long stampCount() {
      return this.stampCount;
   }

   public long foundationCells() {
      return this.foundationCells;
   }

   public long carvedCells() {
      return this.carvedCells;
   }

   /** v5.9.1: public provenance accessor - the placement for a region (primary
   * landmark, falling back to the secondary waypost), used by the debug hover
   * tags (GenProvenance). */
   public StructureLoader.Placement placementForRegion(int var1, int var2) {
      StructureLoader.Placement var3 = this.regionPlacement(var1, var2);
      return var3 != null ? var3 : this.regionPlacementSecondary(var1, var2);
   }

   /** v5.9.1 DEBUG PROVENANCE: which region landmark (if any) covers world
    * cell (x,y,z)? Deterministically recomputes the primary + secondary
    * placements for the 3x3 region neighborhood around (x,z) - the same
    * regionPlacement math decorate uses - and returns the landmark key. */
   public String landmarkProvenanceAt(int var1, int var2, int var3) {
      int var4 = Math.floorDiv(var1, 176);
      int var5 = Math.floorDiv(var3, 176);

      for (int var6 = -1; var6 <= 1; var6++) {
         for (int var7 = -1; var7 <= 1; var7++) {
            StructureLoader.Placement var8 = this.regionPlacement(var4 + var6, var5 + var7);
            if (var8 == null) {
               var8 = this.regionPlacementSecondary(var4 + var6, var5 + var7);
            }

            if (var8 != null && this.placementCovers(var8, var1, var2, var3)) {
               return var8.landmark.key;
            }
         }
      }

      return null;
   }

   private boolean placementCovers(StructureLoader.Placement var1, int var2, int var3, int var4) {
      return var2 >= var1.ax
         && var2 < var1.ax + var1.landmark.w
         && var4 >= var1.az
         && var4 < var1.az + var1.landmark.d
         && var3 >= var1.ay - 34
         && var3 <= var1.ay + var1.landmark.h + 2;
   }

   private StructureLoader.Placement regionPlacement(int var1, int var2) {
      Rng var3 = Rng.seed2(this.world.seed, 22471, var1, var2);
      boolean var4 = var1 == 0 && var2 == 0;
      // v5.8: 0.85 -> 0.95 - every 176 m region now almost always gets its
      // primary landmark (plus a 40% secondary waypost, see stampForChunk).
      if (!var4 && !var3.chance(0.95)) {
         return null;
      } else {
         StructureLoader.Landmark var5 = this.landmarks.get(Math.floorMod(var3.nextInt(), this.landmarks.size()));
         if (var4) {
            int var6 = Math.floorMod(var3.nextInt(), this.landmarks.size());
            var5 = this.landmarks.get(var6);
         }

         int var18 = Math.max(var5.w, var5.d);
         int var7 = var1 * 11 * 16 + 32 + var3.nextInt(112 - var18);
         int var8 = var2 * 11 * 16 + 32 + var3.nextInt(112 - var18);
         if (var4) {
            double var9 = Math.abs(var3.nextDouble()) * Math.PI * 2.0;
            double var11 = 150.0 + Math.abs(var3.nextDouble()) * 100.0;
            var7 = (int)Math.round(Math.cos(var9) * var11);
            var8 = (int)Math.round(Math.sin(var9) * var11);
         }

         if (this.gen.macroSites != null) {
            for (int var19 = 0; var19 < 6 && this.gen.macroSites.reservedNear(var7, var8, var18); var19++) {
               if (var4) {
                  double var10 = Math.abs(var3.nextDouble()) * Math.PI * 2.0;
                  double var12 = 150.0 + Math.abs(var3.nextDouble()) * 100.0;
                  var7 = (int)Math.round(Math.cos(var10) * var12);
                  var8 = (int)Math.round(Math.sin(var10) * var12);
               } else {
                  var7 = var1 * 11 * 16 + 32 + var3.nextInt(112 - var18);
                  var8 = var2 * 11 * 16 + 32 + var3.nextInt(112 - var18);
               }
            }

            if (this.gen.macroSites.reservedNear(var7, var8, var18)) {
               return null;
            }
         }

         int var20 = Integer.MAX_VALUE;
         int var21 = Integer.MIN_VALUE;
         int var22 = 0;
         int[][] var23 = new int[][]{
            {var7, var8}, {var7 + var5.w - 1, var8}, {var7, var8 + var5.d - 1}, {var7 + var5.w - 1, var8 + var5.d - 1}, {var7 + var5.w / 2, var8 + var5.d / 2}
         };

         for (int[] var16 : var23) {
            int var17 = this.gen.heightAt(var16[0], var16[1]);
            var20 = Math.min(var20, var17);
            var21 = Math.max(var21, var17);
            var22 += var17;
         }

         if (var21 - var20 > 22) {
            return null;
         } else {
            int var24 = var22 / var23.length;
            // ------------------------------------------------------------
            // STAGE-3A: the stratum-scoped pick. The first roll keeps the
            // legacy rng stream; if (and only if) that landmark is OUT OF
            // SCOPE at the anchor (wrong stratum, or an Under-Shelf key on
            // surface ground / a surface key under the shelf), the pick is
            // re-rolled from the SCOPED pool for this anchor - the flat
            // 34-landmark global list no longer decides what spawns where.
            // blast_hall_04 is pinned to the Under-Shelf band (median+1 < 55)
            // by its scope row, so the deep boss arena never surfaces.
            // ------------------------------------------------------------
            int varSt = this.gen.getStratumAt(var7 + var5.w / 2, var8 + var5.d / 2);
            if (!landmarkAllowedIn(var5.key, varSt, var24)) {
               java.util.ArrayList<StructureLoader.Landmark> varScoped = new java.util.ArrayList<>();

               for (StructureLoader.Landmark varLm : this.landmarks) {
                  if (landmarkAllowedIn(varLm.key, varSt, var24)) {
                     varScoped.add(varLm);
                  }
               }

               if (varScoped.isEmpty()) {
                  return null;
               }

               var5 = varScoped.get(Math.floorMod(var3.nextInt(), varScoped.size()));
               // the re-picked footprint re-validates against the SAME
               // ground: corners, slope, and the scope law at the FINAL
               // footprint's own center + median (a boundary-straddling
               // re-pick is refused, never guessed).
               var20 = Integer.MAX_VALUE;
               var21 = Integer.MIN_VALUE;
               var22 = 0;
               var23 = new int[][]{
                  {var7, var8}, {var7 + var5.w - 1, var8}, {var7, var8 + var5.d - 1}, {var7 + var5.w - 1, var8 + var5.d - 1}, {var7 + var5.w / 2, var8 + var5.d / 2}
               };

               for (int[] var16 : var23) {
                  int var17 = this.gen.heightAt(var16[0], var16[1]);
                  var20 = Math.min(var20, var17);
                  var21 = Math.max(var21, var17);
                  var22 += var17;
               }

               if (var21 - var20 > 22) {
                  return null;
               }

               var24 = var22 / var23.length;
               varSt = this.gen.getStratumAt(var7 + var5.w / 2, var8 + var5.d / 2);
               if (!landmarkAllowedIn(var5.key, varSt, var24)) {
                  return null;
               }
            }

            int var25 = Math.max(64, Math.min(256 - var5.h - 2, var24 + 1));
            if (var25 + var5.h + 2 >= 256) {
               return null;
            } else {
               StructureLoader.Placement var26 = new StructureLoader.Placement();
               var26.landmark = var5;
               var26.ax = var7;
               var26.ay = var25;
               var26.az = var8;
               var26.medianY = var24;
               return var26;
            }
         }
      }
   }

   public void stampForChunk(Chunk var1, Rng var2) {
      int var3 = var1.cx * 16;
      int var4 = var1.cz * 16;
      int var5 = Math.floorDiv(var3, 176);
      int var6 = Math.floorDiv(var4, 176);

      for (int var7 = -1; var7 <= 1; var7++) {
         for (int var8 = -1; var8 <= 1; var8++) {
            StructureLoader.Placement var9 = this.regionPlacement(var5 + var7, var6 + var8);
            if (var9 != null && this.intersectsChunk(var9, var3, var4)) {
               this.stampIntersection(var9, var1);
            }

            // v5.8 SECONDARY WAYPOST: 40% of regions also stamp a SMALL landmark
            // (footprint <= 24) at an independent offset - the world felt empty
            // with exactly one landmark per 176 m region ("there's so little
            // landmark").
            // R20.2 FIX (a real bug the stratum-3 sweep exposed): in the ~5 %
            // of regions whose PRIMARY roll is null, this condition dereferenced
            // the null primary placement (intersectsChunk(var9)) and NPE'd the
            // whole decorate() pass - any chunk decorating inside such a region
            // crashed. Null primary = nothing stamped = no overlap with it, so
            // the secondary waypost is allowed through unchanged.
            StructureLoader.Placement var10 = this.regionPlacementSecondary(var5 + var7, var6 + var8);
            if (var10 != null && this.intersectsChunk(var10, var3, var4) && (var9 == null || !this.intersectsChunk(var9, var3, var4))) {
               this.stampIntersection(var10, var1);
            }
         }
      }
   }

   private StructureLoader.Placement regionPlacementSecondary(int var1, int var2) {
      Rng var3 = Rng.seed2(this.world.seed, 22473, var1, var2);
      if (var3.chance(0.4)) {
         // STAGE-3A: the waypost anchor is rolled FIRST (fixed <= 24 spread,
         // the waypost size law), then the pick comes from the SCOPED pool
         // for that anchor - small landmarks obey the same stratum law as
         // the primaries, they just keep their own footprint cap.
         int var7 = var1 * 11 * 16 + 16 + var3.nextInt(160 - 24);
         int var8 = var2 * 11 * 16 + 16 + var3.nextInt(160 - 24);
         if (this.gen.macroSites != null && this.gen.macroSites.reservedNear(var7, var8, 24)) {
            return null;
         } else {
            int var9 = Integer.MAX_VALUE;
            int var10 = Integer.MIN_VALUE;
            int var11 = 0;
            int[][] var12 = new int[][]{{var7, var8}, {var7 + 23, var8}, {var7, var8 + 23}, {var7 + 23, var8 + 23}, {var7 + 12, var8 + 12}};

            for (int[] var13 : var12) {
               int var14 = this.gen.heightAt(var13[0], var13[1]);
               var9 = Math.min(var9, var14);
               var10 = Math.max(var10, var14);
               var11 += var14;
            }

            if (var10 - var9 > 22) {
               return null;
            } else {
               int var15 = var11 / var12.length;
               int varSt = this.gen.getStratumAt(var7 + 12, var8 + 12);
               java.util.ArrayList<StructureLoader.Landmark> varScoped = new java.util.ArrayList<>();

               for (StructureLoader.Landmark varLm : this.landmarks) {
                  if (varLm.w <= 24 && varLm.d <= 24 && landmarkAllowedIn(varLm.key, varSt, var15)) {
                     varScoped.add(varLm);
                  }
               }

               if (varScoped.isEmpty()) {
                  return null;
               } else {
                  StructureLoader.Landmark var4 = varScoped.get(Math.floorMod(var3.nextInt(), varScoped.size()));
                  // the final waypost re-grounds on its own footprint
                  var9 = Integer.MAX_VALUE;
                  var10 = Integer.MIN_VALUE;
                  var11 = 0;
                  var12 = new int[][]{{var7, var8}, {var7 + var4.w - 1, var8 + var4.d - 1}, {var7 + var4.w / 2, var8 + var4.d / 2}};

                  for (int[] var13 : var12) {
                     int var14 = this.gen.heightAt(var13[0], var13[1]);
                     var9 = Math.min(var9, var14);
                     var10 = Math.max(var10, var14);
                     var11 += var14;
                  }

                  if (var10 - var9 > 22) {
                     return null;
                  } else {
                     var15 = var11 / var12.length;
                     varSt = this.gen.getStratumAt(var7 + var4.w / 2, var8 + var4.d / 2);
                     if (!landmarkAllowedIn(var4.key, varSt, var15)) {
                        return null;
                     } else {
                        int var16 = Math.max(64, Math.min(256 - var4.h - 2, var15 + 1));
                        if (var16 + var4.h + 2 >= 256) {
                           return null;
                        } else {
                           StructureLoader.Placement var17 = new StructureLoader.Placement();
                           var17.landmark = var4;
                           var17.ax = var7;
                           var17.ay = var16;
                           var17.az = var8;
                           var17.medianY = var15;
                           return var17;
                        }
                     }
                  }
               }
            }
         }
      } else {
         return null;
      }
   }

   /** v5.8 REGION FLORA: stamp a flora template (tree family / litho formation)
   * anchored at world (var3, var4, var5) into the given chunk. Cells outside
   * the chunk are skipped - call this once per chunk the footprint touches.
   * Rides the full structure path (volume clear + foundation pillars + terrain
   * fusing) so region flora never floats. */
   public boolean stampFlora(StructureLoader.Landmark var1, Chunk var2, int var3, int var4, int var5) {
      if (var1 != null && var2 != null) {
         StructureLoader.Placement var6 = new StructureLoader.Placement();
         var6.landmark = var1;
         var6.ax = var3;
         var6.ay = var4;
         var6.az = var5;
         var6.medianY = var4 - 1;
         this.stampIntersection(var6, var2, true);
         return true;
      } else {
         return false;
      }
   }

   private boolean intersectsChunk(StructureLoader.Placement var1, int var2, int var3) {
      return var1.ax < var2 + 16 && var1.ax + var1.landmark.w > var2 && var1.az < var3 + 16 && var1.az + var1.landmark.d > var3;
   }

   public String spawnAt(String var1, int var2, int var3, int var4) {
      StructureLoader.Landmark var5 = this.get(var1);
      if (var5 == null) {
         return "unknown structure (try /stamp list)";
      } else {
         int var6 = var2 - var5.w / 2;
         int var7 = var4 - var5.d / 2;
         int var8 = 0;

         for (int var9 = Math.floorDiv(var6, 16); var9 <= Math.floorDiv(var6 + var5.w - 1, 16); var9++) {
            for (int var10 = Math.floorDiv(var7, 16); var10 <= Math.floorDiv(var7 + var5.d - 1, 16); var10++) {
               Chunk var11 = this.world.chunk(var9, var10);
               if (var11 != null) {
                  StructureLoader.Placement var12 = new StructureLoader.Placement();
                  var12.landmark = var5;
                  var12.ax = var6;
                  var12.ay = var3;
                  var12.az = var7;
                  var12.medianY = var3 - 1;
                  this.stampIntersection(var12, var11);
                  var8++;
               }
            }
         }

         return var8 == 0 ? "chunk not loaded" : "stamped " + var5.name + " at " + var2 + "," + var3 + "," + var4 + " (" + var8 + " chunks)";
      }
   }

   /** R20.2 (Nature Showcase): stamp a landmark by its AUTHORED anchor - the
    * trunk lands exactly at (anchorX, anchorZ) at the given world Y - the
    * same authored-anchor math RegionFlora.stampOne uses. The showcase's S2
    * mangrove stamps here with an explicit waterline-derived Y. */
   public String spawnAtAnchored(String var1, int var2, int var3, int var4) {
      StructureLoader.Landmark var5 = this.get(var1);
      if (var5 == null) {
         return "unknown structure: " + var1;
      } else {
         int var6 = var2 - (var5.hasAnchor ? var5.anchorX : var5.w / 2);
         int var7 = var4 - (var5.hasAnchor ? var5.anchorZ : var5.d / 2);
         int var8 = 0;

         for (int var9 = Math.floorDiv(var6, 16); var9 <= Math.floorDiv(var6 + var5.w - 1, 16); var9++) {
            for (int var10 = Math.floorDiv(var7, 16); var10 <= Math.floorDiv(var7 + var5.d - 1, 16); var10++) {
               Chunk var11 = this.world.chunk(var9, var10);
               if (var11 != null) {
                  StructureLoader.Placement var12 = new StructureLoader.Placement();
                  var12.landmark = var5;
                  var12.ax = var6;
                  var12.ay = var3;
                  var12.az = var7;
                  var12.medianY = var3 - 1;
                  // TREES stamp as FLORA: no building support columns (the
                  // v5.9.1 terrain law + the R8 contact rooting own them),
                  // exactly like RegionFlora.stampFlora - a waterline-anchored
                  // stilt must reach into water, never 91-fill under itself.
                  this.stampIntersection(var12, var11, true);
                  var8++;
               }
            }
         }

         return var8 == 0 ? "chunk not loaded" : "stamped " + var5.name + " anchored at " + var2 + "," + var3 + "," + var4 + " (" + var8 + " chunks)";
      }
   }

   private void stampIntersection(StructureLoader.Landmark var1, Chunk var2, int var3, int var4, int var5) {
      boolean var6 = false;

      for (int[] var8 : this.world.landmarkBoxes) {
         if (var8[0] == var3 && var8[1] == var5) {
            var6 = true;
            break;
         }
      }

      if (!var6) {
         this.world.landmarkBoxes.add(new int[]{var3 - 6, var5 - 6, var3 + var1.w + 6, var5 + var1.d + 6});
      }

      StructureLoader.Placement var9 = new StructureLoader.Placement();
      var9.landmark = var1;
      var9.ax = var3;
      var9.ay = var4;
      var9.az = var5;
      var9.medianY = var4 - 1;
      this.stampIntersection(var9, var2);
   }

   private void stampIntersection(StructureLoader.Placement var1, Chunk var2) {
      this.stampIntersection(var1, var2, false);
   }

   /** STAGE-3A (CampSpawner honoring campSockets.structures): stamp the
    * socket's chosen building where it intersects this chunk - the SAME
    * building-mode path regionPlacement landmarks ride (the template's own
    * support columns adapt down, the terrain is never modified) - and return
    * how many template cells THIS chunk actually wrote (0 = no intersection
    * here), for the headless battery's full-footprint accounting. */
   public long stampCampSocket(StructureLoader.Placement var1, Chunk var2) {
      return this.stampIntersection(var1, var2, false);
   }

   /** v5.9.1 TERRAIN LAW INVERSION: structures ADAPT to the ground - the ground
    * is NEVER modified for a structure. Removed from this method:
    *  - the building pad (rubblestone fill-to-padY + carve-above-pad) that
    *    leveled natural terrain under every landmark,
    *  - the bounding-volume clear that deleted hillsides inside tree boxes,
    *  - the smooth-stone foundation pillars under TREES (floraMode),
    *  - the surface frac-height pin that rewrote the natural ground block.
    * Buildings still extend their OWN support columns down to the first solid
    * block (the structure adapting down, not the terrain changing).
    * STAGE-3A: returns the number of template cells this chunk wrote (0
    * when the footprint misses the chunk) - void callers ignore it. */
   private long stampIntersection(StructureLoader.Placement var1, Chunk var2, boolean floraMode) {
      StructureLoader.Landmark var3 = var1.landmark;
      int var4 = var1.ax;
      int var5 = var1.ay;
      int var6 = var1.az;
      this.stampCount++;
      long varWritten = 0L;
      int var7 = var2.cx * 16;
      int var8 = var2.cz * 16;
      int var9 = Math.max(var4, var7);
      int var10 = Math.min(var4 + var3.w - 1, var7 + 15);
      int var11 = Math.max(var6, var8);
      int var12 = Math.min(var6 + var3.d - 1, var8 + 15);
      if (var9 <= var10 && var11 <= var12) {
         int[] var26 = new int[var3.w * var3.d];
         Arrays.fill(var26, Integer.MAX_VALUE);

         for (int var28 = 0; var28 < var3.count; var28++) {
            int var33 = var3.cellX[var28] * var3.d + var3.cellZ[var28];
            if (var33 >= 0 && var33 < var26.length) {
               var26[var33] = Math.min(var26[var33], var3.cellY[var28]);
            }
         }

         if (!floraMode) {
            for (int var29 = var9; var29 <= var10; var29++) {
               for (int var34 = var11; var34 <= var12; var34++) {
                  int var38 = var29 - var7;
                  int var41 = var34 - var8;
                  int var44 = (var29 - var4) * var3.d + (var34 - var6);
                  if (var44 >= 0 && var44 < var26.length && var26[var44] != Integer.MAX_VALUE) {
                     // v5.9.1: BUILDING support columns - the structure extends
                     // its own footing down to the first solid block (max 32
                     // deep) so it can sit on ANY natural terrain without the
                     // terrain being leveled first. No frac-height pinning: the
                     // natural surface block keeps its partial height.
                     int var22 = Math.max(1, var5 + var26[var44] - 1);

                     for (int var24 = 0; var24 < 32 && var22 - var24 > 0; var24++) {
                        int var23 = var2.getBlock(var38, var22 - var24, var41);
                        if (var23 != 0 && Blocks.solid(var23) && !Blocks.liquid(var23)) {
                           break;
                        }

                        var2.setBlockRaw(var38, var22 - var24, var41, 91);
                        this.foundationCells++;
                     }
                  }
               }
            }
         }

         for (int var30 = 0; var30 < var3.count; var30++) {
            int var35 = var4 + var3.cellX[var30];
            int var39 = var5 + var3.cellY[var30];
            int var42 = var6 + var3.cellZ[var30];
            int var45 = var35 - var7;
            int var46 = var42 - var8;
            if (var45 >= 0 && var45 <= 15 && var46 >= 0 && var46 <= 15 && var39 > 0 && var39 < 256) {
               int var47 = var3.cellMat[var30] & 255;
               if (var47 != 0) {
                  int var48 = var47 < var3.matBlocks.length ? var3.matBlocks[var47] : 35;
                  // ROUND 10: cellDamage now holds the authored crack 0-3
                  // (was a cladmask|crack|light mix where only crack bit 0
                  // landed where the old `& 2` test looked, by accident).
                  // Any authored crack swaps stone/dirt/gravel to the worn
                  // variant 110 - the structurebridge `damage`/`rubble`
                  // statements author exactly that intent.
                  if (var3.cellDamage[var30] != 0 && (var47 == 3 || var47 == 1 || var47 == 8)) {
                     var48 = 110;
                  }

                  if (var48 != 0) {
                     var2.setBlockRaw(var45, var39, var46, var48);
                     varWritten++;
                     int var49 = var3.cellForm[var30] & 63;
                     if (var49 > 0 && var49 <= 14 && var48 != 110) {
                        int var24 = var3.cellOrient[var30] & 63;
                        int var25 = var3.cellTopSixteenths[var30] & 15;
                        // 0x10000 marks a structure-export shape. It keeps
                        // legacy runtime shapes with the same form IDs intact
                        // while allowing rows 12..14 to use DesignBridge's
                        // locked geometry and natural-column top metadata.
                        var2.setShape(var45, var39, var46, var49 | var24 << 6 | var25 << 12 | 0x10000);
                     }
                  }
               }
            }
         }

         if (!floraMode) {
            this.placeFixtures(var3, var2, var4, var5, var6);
         }

         if (floraMode) {
            // ROUND 8 FIX (COMMIT 2B): root/contact-aware footing for trees.
            // The v5.9.1 terrain law is kept (terrain is NEVER modified) and
            // the removed smooth-stone pillars are NOT reintroduced. For
            // every structure column that carries a cell in the structure's
            // bottom band (its own ground-contact layer: trunk base, buttress
            // legs, pads - defined as global-min cellY .. +3), the structure's
            // OWN bottom-cell material is extended straight down through
            // empty cells (air/water/ground-cover) until it meets solid
            // terrain. Partial-height surface blocks count as solid, so the
            // 1/8-block height grid is respected; solids are never
            // overwritten; depth is capped at 12 (the placement slope gate).
            int[] r8colY = new int[var3.w * var3.d];
            int[] r8colBlock = new int[var3.w * var3.d];
            Arrays.fill(r8colY, Integer.MAX_VALUE);
            int r8minY = Integer.MAX_VALUE;

            for (int r8i = 0; r8i < var3.count; r8i++) {
               r8minY = Math.min(r8minY, var3.cellY[r8i]);
               int r8col = var3.cellX[r8i] * var3.d + var3.cellZ[r8i];
               if (r8col >= 0 && r8col < r8colY.length) {
                  int r8mat = var3.cellMat[r8i] & 255;
                  int r8block = r8mat < var3.matBlocks.length ? var3.matBlocks[r8mat] : 0;
                  if (r8block > 0 && var3.cellY[r8i] < r8colY[r8col]) {
                     r8colY[r8col] = var3.cellY[r8i];
                     r8colBlock[r8col] = r8block;
                  }
               }
            }

            for (int r8x = var9; r8x <= var10; r8x++) {
               for (int r8z = var11; r8z <= var12; r8z++) {
                  int r8col = (r8x - var4) * var3.d + (r8z - var6);
                  if (r8col < 0 || r8col >= r8colY.length || r8colBlock[r8col] <= 0) {
                     continue;
                  }

                  // only the designated contact layer: columns whose bottom
                  // cell sits in the structure's base band. ROUND 9: the band
                  // is AUTHORED when the asset carries placement metadata
                  // (groundPlaneY..groundPlaneY+3, optionally restricted to
                  // the authored contact columns); legacy assets keep the R8
                  // band (global minY..minY+3). Canopy/branch overhangs must
                  // never grow pillars.
                  int r9bandLo = var3.hasGroundPlane ? var3.groundPlaneY : r8minY;
                  if (r8colY[r8col] < r9bandLo || r8colY[r8col] > r9bandLo + 3) {
                     continue;
                  }

                  if (var3.hasContact) {
                     boolean r9inContact = false;

                     for (int r9ci = 0; r9ci < var3.contactXZ.length; r9ci += 2) {
                        if (var3.contactXZ[r9ci] == r8x - var4 && var3.contactXZ[r9ci + 1] == r8z - var6) {
                           r9inContact = true;
                           break;
                        }
                     }

                     if (!r9inContact) {
                        continue;
                     }
                  }

                  int r8bottomY = var5 + r8colY[r8col] - 1;
                  int r8lx = r8x - var7;
                  int r8lz = r8z - var8;

                  for (int r8depth = 0; r8depth < 12; r8depth++) {
                     int r8y = r8bottomY - r8depth;
                     if (r8y <= 0) {
                        break;
                     }

                     int r8b = var2.getBlock(r8lx, r8y, r8lz);
                     if (r8b != 0 && Blocks.solid(r8b) && !Blocks.liquid(r8b)) {
                        break;
                     }

                     var2.setBlockRaw(r8lx, r8y, r8lz, r8colBlock[r8col]);
                  }
               }
            }
         }

         for (int var31 = Math.max(0, var9 - var7); var31 <= Math.min(15, var10 - var7); var31++) {
            for (int var36 = Math.max(0, var11 - var8); var36 <= Math.min(15, var12 - var8); var36++) {
               var2.markNoFeature(var31, var36);
            }
         }

         this.preBakeValidation(var3, var2, var4, var5, var6);
      }

      return varWritten;
   }

   private void placeFixtures(StructureLoader.Landmark var1, Chunk var2, int var3, int var4, int var5) {
      int var6 = var1.w;
      int var7 = var1.d;
      String var8 = var1.key;
      switch (var8) {
         case "blast_hall_04":
            int var16 = var3 + var6 / 2;
            int var17 = var5 + var7 / 2;
            this.clearPad(var2, var16, var4 + 1, var17, 2, 5);
            if (this.ownsCell(var2, var16, var17)) {
               boolean var18 = false;

               for (int[] var20 : this.world.forgeCenters) {
                  if (var20[0] == var16 && var20[2] == var17) {
                     var18 = true;
                     break;
                  }
               }

               if (!var18) {
                  this.world.forgeCenters.add(new int[]{var16, var4 + 1, var17});
               }
            }

            this.stampCell(var2, var3 + 6, var4 + 1, var5 + 6, 135);
            this.stampCell(var2, var3 + var6 - 7, var4 + 1, var5 + var7 - 7, 135);
            this.stampCell(var2, var3 + var6 / 2, var4 + 1, var5 + 3, 132);
            this.stampCell(var2, var3 + var6 / 2, var4 + 1, var5 + var7 - 4, 132);
            this.stampCell(var2, var3 + 3, var4 + 1, var5 + var7 / 2, 131);
            this.stampCell(var2, var3 + var6 - 4, var4 + 1, var5 + var7 / 2, 131);
            this.registerLoot(
               var16, var4 + 2, var17, "COLD FORGE BLAST HALL: 'THE OVENS KEPT BURNING LONG AFTER THE KEEPERS LEFT. SOMETHING STILL STOKES THEM.'"
            );
            break;
         case "habitat_theta_7":
            int var10 = var3 + var6 / 2;
            int var11 = var5 + var7 / 2;
            this.stampCell(var2, var10, var4 + 1, var11, 136);
            this.stampCell(var2, var3 + 4, var4 + 1, var5 + 4, 131);
            this.stampCell(var2, var3 + var6 - 5, var4 + 1, var5 + var7 - 5, 131);
            int var12 = Math.max(4, var6 / 5);

            for (int var13 = 0; var13 < 24; var13++) {
               double var14 = (double)var13 * Math.PI * 2.0 / 24.0;
               this.stampCell(
                  var2, var10 + (int)Math.round(Math.cos(var14) * (double)var12), var4 + 1, var11 + (int)Math.round(Math.sin(var14) * (double)var12), 130
               );
            }

            this.registerLoot(var10 + 2, var4 + 2, var11, "BATHYAL DOME: 'WE SURVEYED THE DEEP STRATA FROM HERE. THE DYNAMO STILL REMEMBERS THE TIDE.'");
            this.registerBossArena(var2, "solis_zero", var10, var4 + 1, var11);
            break;
         case "ruined_gloom_vault":
            this.registerBossArena(var2, "ophir", var3 + var6 / 2, var4 + 1, var5 + var7 / 2);
            break;
         case "industrial_kiln_foundry":
            this.registerBossArena(var2, "valkor_iron_colossus", var3 + var6 / 2, var4 + 1, var5 + var7 / 2);
            break;
         case "hydro_substation":
            this.placeHydroFixtures(var2, var3, var4, var5);
      }

      this.placeArchitecturalLighting(var1, var2, var3, var4, var5);
   }

   private void placeArchitecturalLighting(StructureLoader.Landmark var1, Chunk var2, int var3, int var4, int var5) {
      int var6 = var1.w;
      int var7 = var1.d;
      this.stampCellIfAir(var2, var3 + var6 / 2, var4 + 1, var5 + 1, 103);
      this.stampCellIfAir(var2, var3 + var6 / 2, var4 + 1, var5 + var7 - 2, 103);

      for (int var8 = 4; var8 < var6 - 3; var8 += 9) {
         this.stampCellIfAir(var2, var3 + var8, var4 + 3, var5 + 1, 103);
         this.stampCellIfAir(var2, var3 + var8, var4 + 3, var5 + var7 - 2, 103);
      }

      for (int var10 = 4; var10 < var7 - 3; var10 += 9) {
         this.stampCellIfAir(var2, var3 + 1, var4 + 3, var5 + var10, 103);
         this.stampCellIfAir(var2, var3 + var6 - 2, var4 + 3, var5 + var10, 103);
      }

      for (int var11 = 5; var11 < var6 - 4; var11 += 10) {
         for (int var9 = 5; var9 < var7 - 4; var9 += 10) {
            this.stampCellIfAir(var2, var3 + var11, var4 + 2, var5 + var9, 22);
         }
      }
   }

   private void stampCellIfAir(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 256) {
         if (var1.getBlock(var6, var3, var7) == 0) {
            var1.setBlockRaw(var6, var3, var7, var5);
         }
      }
   }

   private void registerBossArena(Chunk var1, String var2, int var3, int var4, int var5) {
      if (this.ownsCell(var1, var3, var5)) {
         for (int[] var7 : this.world.bossArenas) {
            if (var7[1] == var3 && var7[3] == var5) {
               return;
            }
         }

         this.world.bossArenas.add(new int[]{var2.hashCode(), var3, var4, var5});
         this.world.bossArenaIds.put(var2.hashCode(), var2);
      }
   }

   private void clearPad(Chunk var1, int var2, int var3, int var4, int var5, int var6) {
      for (int var7 = var2 - var5; var7 <= var2 + var5; var7++) {
         for (int var8 = var4 - var5; var8 <= var4 + var5; var8++) {
            for (int var9 = var3; var9 < var3 + var6; var9++) {
               this.stampCell(var1, var7, var9, var8, 0);
            }
         }
      }
   }

   private boolean ownsCell(Chunk var1, int var2, int var3) {
      int var4 = var2 - var1.cx * 16;
      int var5 = var3 - var1.cz * 16;
      return var4 >= 0 && var4 <= 15 && var5 >= 0 && var5 <= 15;
   }

   private void stampCell(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 256) {
         var1.setBlockRaw(var6, var3, var7, var5);
      }
   }

   private void registerLoot(int var1, int var2, int var3, String var4) {
      ItemRegistry var5 = ItemRegistry.get();
      int var6 = var5.resolve("archive_tablet");
      if (var6 > 0) {
         this.world.pendingLoot.add(new long[]{(long)var1, (long)var2, (long)var3, (long)var6, 1L, 0L});
      }

      int var7 = var5.resolve("lantern");
      if (var7 > 0) {
         this.world.pendingLoot.add(new long[]{(long)var1, (long)(var2 + 1), (long)var3, (long)var7, 1L, 0L});
      }

      this.world.pendingLootLore.put(posKey((long)var1, (long)var2, (long)var3), var4);
   }

   public static String posKey(long var0, long var2, long var4) {
      return var0 + "," + var2 + "," + var4;
   }

   private StructureLoader.Landmark buildHydroSubstation() {
      StructureLoader.Landmark var1 = new StructureLoader.Landmark();
      var1.key = "hydro_substation";
      var1.name = "Hydro Substation";
      var1.w = 13;
      var1.h = 9;
      var1.d = 13;
      var1.procedural = true;
      var1.lore = "HYDRO SUBSTATION: 'HEAD PRESSURE IS PATIENCE. THE VAULT LEARNS IT FASTER THAN WE DID.'";
      ArrayList var2 = new ArrayList();
      ArrayList var3 = new ArrayList();
      byte var4 = 13;
      byte var5 = 13;
      byte var6 = 9;

      for (int var7 = 0; var7 < var4; var7++) {
         for (int var8 = 0; var8 < var5; var8++) {
            boolean var9 = var7 == 0 || var7 == var4 - 1 || var8 == 0 || var8 == var5 - 1;
            var2.add(new int[]{var7, 0, var8});
            var3.add(1);
            if (var9) {
               for (int var10 = 1; var10 < var6; var10++) {
                  var2.add(new int[]{var7, var10, var8});
                  var3.add(3);
               }
            } else if ((var7 + var8) % 2 == 0 && var7 > 1 && var7 < var4 - 2 && var8 > 1 && var8 < var5 - 2 && (var7 < 4 || var7 > 8 || var8 < 4 || var8 > 8)) {
               var2.add(new int[]{var7, 1, var8});
               var3.add(5);
            }
         }
      }

      for (int var11 = 4; var11 <= 8; var11++) {
         for (int var13 = 4; var13 <= 8; var13++) {
            boolean var15 = var11 == 4 || var11 == 8 || var13 == 4 || var13 == 8;

            for (int var16 = 1; var16 <= 6; var16++) {
               if (var15) {
                  var2.add(new int[]{var11, var16, var13});
                  var3.add(3);
               }
            }
         }
      }

      var1.count = var2.size();
      var1.schemaVersion = "strata.structure.v1 (procedural)";
      var1.cellX = new int[var1.count];
      var1.cellY = new int[var1.count];
      var1.cellZ = new int[var1.count];
      var1.cellMat = new byte[var1.count];
      var1.cellForm = new byte[var1.count];
      var1.cellOrient = new byte[var1.count];
      var1.cellDamage = new byte[var1.count];
      var1.cellLight = new byte[var1.count];

      for (int var12 = 0; var12 < var1.count; var12++) {
         int[] var14 = (int[])var2.get(var12);
         var1.cellX[var12] = var14[0];
         var1.cellY[var12] = var14[1];
         var1.cellZ[var12] = var14[2];
         var1.cellMat[var12] = (byte)((Integer)var3.get(var12) & 0xFF);
      }

      var1.matBlocks[1] = 109;
      var1.matAlias[1] = "basalt";
      var1.matBlocks[3] = 138;
      var1.matAlias[3] = "steel";
      var1.matBlocks[5] = 140;
      var1.matAlias[5] = "bus";
      // ROUND 9 / POST-R10 FIX: the procedural landmark's OCCUPIED bounds
      // are computed from its ACTUAL cells (the spatial contract: the
      // declared size is a bounding box only). The previous hardcoded
      // occMaxY=6 understated the perimeter walls, which reach y=8 - the
      // parity gate's procedural reference computes the same value from
      // the same cells and now catches any drift.
      var1.occMinX = Integer.MAX_VALUE;
      var1.occMinY = Integer.MAX_VALUE;
      var1.occMinZ = Integer.MAX_VALUE;
      var1.occMaxX = Integer.MIN_VALUE;
      var1.occMaxY = Integer.MIN_VALUE;
      var1.occMaxZ = Integer.MIN_VALUE;

      for (int var12 = 0; var12 < var1.count; var12++) {
         var1.occMinX = Math.min(var1.occMinX, var1.cellX[var12]);
         var1.occMinY = Math.min(var1.occMinY, var1.cellY[var12]);
         var1.occMinZ = Math.min(var1.occMinZ, var1.cellZ[var12]);
         var1.occMaxX = Math.max(var1.occMaxX, var1.cellX[var12]);
         var1.occMaxY = Math.max(var1.occMaxY, var1.cellY[var12]);
         var1.occMaxZ = Math.max(var1.occMaxZ, var1.cellZ[var12]);
      }

      return var1;
   }

   private void placeHydroFixtures(Chunk var1, int var2, int var3, int var4) {
      this.stampCell(var1, var2 + 6, var3 + 1, var4 + 6, 150);
      this.stampCell(var1, var2 + 2, var3 + 1, var4 + 6, 134);
      this.stampCell(var1, var2 + 10, var3 + 1, var4 + 6, 119);
      this.stampCell(var1, var2 + 1, var3 + 1, var4 + 1, 131);
      this.stampCell(var1, var2 + 11, var3 + 1, var4 + 1, 131);
      this.stampCell(var1, var2 + 1, var3 + 1, var4 + 11, 131);
      this.stampCell(var1, var2 + 11, var3 + 1, var4 + 11, 131);

      for (int var5 = 5; var5 <= 7; var5++) {
         for (int var6 = 5; var6 <= 7; var6++) {
            int var7 = var2 + var5 - var1.cx * 16;
            int var8 = var4 + var6 - var1.cz * 16;
            if (var7 >= 0 && var7 <= 15 && var8 >= 0 && var8 <= 15) {
               for (int var9 = 2; var9 <= 6; var9++) {
                  var1.setBlockRaw(var7, var3 + var9, var8, 9);
                  var1.setFlow(var7, var3 + var9, var8, 8);
               }
            }
         }
      }

      this.registerLoot(var2 + 6, var3 + 2, var4 + 8, "HYDRO SUBSTATION: 'HEAD PRESSURE IS PATIENCE. THE VAULT LEARNS IT FASTER THAN WE DID.'");
      this.registerBossArena(var1, "bramble_sentinel", var2 + 6, var3 + 1, var4 + 6);
   }

   private void preBakeValidation(StructureLoader.Landmark var1, Chunk var2, int var3, int var4, int var5) {
      int var6 = var2.cx * 16 + 8;
      int var7 = var2.cz * 16 + 8;
      this.world.structural.validateNow(var6, var4 + var1.h / 2, var7);
      int var8 = var2.cx * 16;
      int var9 = var2.cz * 16;

      for (int var10 = 0; var10 < var1.d; var10++) {
         for (int var11 = 0; var11 < var1.w; var11++) {
            int var12 = var3 - var8 + var11;
            int var13 = var5 - var9 + var10;
            if (var12 >= 0 && var12 <= 15 && var13 >= 0 && var13 <= 15) {
               for (int var14 = 1; var14 < var1.h + 4; var14++) {
                  int var15 = var4 + var14;
                  if (var15 < 0 || var15 >= 256) {
                     break;
                  }

                  int var16 = var2.getBlock(var12, var15, var13);
                  if (var16 > 0 && Blocks.structural(var16)) {
                     float var17 = this.world.stressAt(var8 + var12, var15, var9 + var13);
                     if (var17 >= 1.0F) {
                        var2.setBlockRaw(var12, var15, var13, 110);
                        var2.stress[Chunk.idx(var12, var15, var13)] = 0;
                     }
                  }
               }
            }
         }
      }

      this.world.structural.validateNow(var6, var4 + var1.h / 2, var7);
   }

   public static final class Landmark {
      public String key;
      public String name;
      public int w;
      public int h;
      public int d;
      public int count;
      public boolean procedural;
      // ROUND 9: schema version actually enforced at parse time.
      public String schemaVersion;
      // ROUND 9: OCCUPIED bounds of the actual cells - the declared size is
      // a bounding box only (shipped structures fill 4.8-43 % of it). Empty
      // space inside the bbox is part of the asset and is preserved by the
      // parser (no filling, no assumption occ == size).
      public int occMinX;
      public int occMinY;
      public int occMinZ;
      public int occMaxX;
      public int occMaxY;
      public int occMaxZ;
      // ROUND 9 (COMMIT B): OPTIONAL authored placement metadata
      // (strata.placement.v1). Null/absent flags = documented legacy fallback.
      public String placementSchema;
      public int anchorX;
      public int anchorY;
      public int anchorZ;
      public boolean hasAnchor;
      public int groundPlaneY;
      public boolean hasGroundPlane;
      // R20.2 (S2 open-water contract): authored waterline plane - the local Y
      // that must sit AT the water surface (mangrove stilt arches over water,
      // never flat on dry ground). Absent = legacy dry-ground placement.
      public int waterline;
      public boolean hasWaterline;
      // R23 W8: authored seed (provenance contract, see parse).
      public long seed;
      public boolean hasSeed;
      public int[] contactXZ;
      public boolean hasContact;

      public boolean hasAuthoredPlacement() {
         return this.placementSchema != null;
      }

      public String placementSummary() {
         if (!this.hasAuthoredPlacement()) {
            return "none - legacy fallback in use";
         } else {
            StringBuilder var1 = new StringBuilder("strata.placement.v1:");
            if (this.hasAnchor) {
               var1.append(" anchor=").append(this.anchorX).append(',').append(this.anchorY).append(',').append(this.anchorZ);
            }

            if (this.hasGroundPlane) {
               var1.append(" groundPlaneY=").append(this.groundPlaneY);
            }

            if (this.hasContact) {
               var1.append(" contact=").append(this.contactXZ.length / 2).append(" columns");
            }

            return var1.toString();
         }
      }

      public int[] matBlocks = new int[32];
      public String[] matAlias = new String[32];
      public int[] cellX;
      public int[] cellY;
      public int[] cellZ;
      public byte[] cellMat;
      public byte[] cellForm;
      public byte[] cellOrient;
      public byte[] cellDamage;
      /** ROUND 10: the packed record's light bits 51-54 (studio
       * `material ... light=N`), extracted per cell. 0 = no authored light. */
      public byte[] cellLight;
      public byte[] cellTopSixteenths;
      public String lore = "";
      // ROUND 8 FIX (COMMIT 2B): the structure's own trunk column - the (x,z)
      // column carrying the most cells (ties: smallest x, then z), computed
      // once at parse time. RegionFlora anchors the structure on THIS
      // column's terrain so the trunk grounds on its own ground instead of
      // floating when the footprint spans a slope.
      public int trunkX;
      public int trunkZ;
      public boolean trunkResolved;

      public int[] trunkColumn() {
         return this.trunkResolved ? new int[]{this.trunkX, this.trunkZ} : new int[]{this.w / 2, this.d / 2};
      }
   }

   /** The resolved region placement (public since Stage-3A: the headless
   * battery walks placementForRegion's results across strata, and a public
   * method returning a package-private type was a latent API bug anyway). */
   public static final class Placement {
      public StructureLoader.Landmark landmark;
      public int ax;
      public int ay;
      public int az;
      public int medianY;
   }
}
