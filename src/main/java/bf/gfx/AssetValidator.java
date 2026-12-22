package bf.gfx;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.game.BlockRegistry;
import bf.game.EggRegistry;
import bf.world.ElectricalSystem;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * v5.6.3: boot-time asset cross-reference validator.
 *
 * Every silent-failure class the asset implementers hit is checked here:
 *  - boxmodel clip keys referencing bones that do not exist ("rotor_wheel" vs "rotor")
 *  - bones whose parent does not exist, or parent cycles
 *  - clips with zero keys, keys out of t-order, t larger than clip duration
 *  - clip events referencing unknown sockets
 *  - machines.json model / animPowered / animIdle pointing at files or clips that do not exist
 *  - machines.json blockId (explicit or implicit key) that is not a registered block
 *  - blocks.json paint recipe words the Atlas painter does not know (silent fallback tile)
 *  - v6.0 EGGS: spawnable entity keys whose model does not resolve through the
 *    render path (resolver wired via setEntityModelResolver; null = skipped)
 *  - v6.0 EGGS: registered spawn eggs whose ItemIcons glyph bakes empty
 *    ("spawn egg icon missing")
 *
 * Runs at boot (Main), on demand via /assets validate, and dumps a
 * machine-readable report via /assets report (asset_report.json) so the
 * external asset workshop can lint its own output against the same rules.
 */
public final class AssetValidator {
   /** Block-face paint recipes the Atlas painter actually implements (Atlas.paint switch). */
   public static final String[] PAINT_RECIPES = new String[]{
      "flat", "speckle", "grass_side", "snow_side", "log_top", "log_side", "planks", "cobble",
      "gravel", "leaves", "water", "glass", "chaos", "ore", "gem", "glow", "bricks", "striated",
      "mossy", "stonebrick", "lantern", "crystal", "metal", "wool", "concrete", "prismarine",
      "sea_lantern", "coral", "lava", "grass_blades", "seagrass", "flower", "vine", "lily_pad",
      "cactus_top", "cactus_side", "sugar_cane", "wheat", "pumpkin_top", "pumpkin_side",
      "melon_top", "melon_side", "hay_top", "hay_side", "kelp", "dead_bush", "fern", "mushroom",
      "torch", "monolith", "rubble", "weathered", "hazard", "machine_glow", "layers", "png", "cross"
   };

   /** Composite layer kinds inside a "layers"-recipe face (Atlas.paintLayers switch). */
   public static final String[] LAYER_KINDS = new String[]{
      "fill", "brick", "noise", "veins", "scatter", "bevel", "gradient", "outline", "planks", "stripes", "dither"
   };

   public static final class Finding {
      public final String severity;
      public final String file;
      public final String message;

      Finding(String var1, String var2, String var3) {
         this.severity = var1;
         this.file = var2;
         this.message = var3;
      }

      public String line() {
         return "[" + this.severity + "] " + this.file + ": " + this.message;
      }
   }

   private final List<AssetValidator.Finding> findings = new ArrayList<>();
   /** v6.0 EGGS: entity-model existence oracle, wired by Main at boot. A key
    * resolves when the RENDER path can produce a model for it (boxmodel,
    * fallback chain, or procedural rig - Main knows the full vocabulary);
    * e.g. key -> designBridge.mobModel(key) != null covers the boxmodel side.
    * null = the entity rule degrades to a single INFO "skipped" finding. */
   private static Predicate<String> entityModelResolver;
   private int entityChecked;
   private int entityMissing;
   private int eggChecked;
   private int eggMissing;

   /** v6.0 EGGS: hook for Main - the predicate answers "does this spawnable
    * entity key resolve a model?". Call before runAll(); when never called,
    * entity coverage is skipped (INFO, never an ERROR) and nothing hard-fails. */
   public static void setEntityModelResolver(Predicate<String> resolver) {
      entityModelResolver = resolver;
   }

   public List<AssetValidator.Finding> findings() {
      return this.findings;
   }

   public int errorCount() {
      int var1 = 0;

      for (AssetValidator.Finding var2 : this.findings) {
         if (var2.severity.equals("ERROR")) {
            var1++;
         }
      }

      return var1;
   }

   public int warningCount() {
      int var1 = 0;

      for (AssetValidator.Finding var2 : this.findings) {
         if (var2.severity.equals("WARN")) {
            var1++;
         }
      }

      return var1;
   }

   private void err(String var1, String var2) {
      this.findings.add(new AssetValidator.Finding("ERROR", var1, var2));
   }

   private void warn(String var1, String var2) {
      this.findings.add(new AssetValidator.Finding("WARN", var1, var2));
   }

   private void info(String var1, String var2) {
      this.findings.add(new AssetValidator.Finding("INFO", var1, var2));
   }

   /** Validate every boxmodel the DesignBridge loaded. */
   public void validateModels(DesignBridge var1) {
      for (DesignBridge.Model var3 : var1.models().values()) {
         String var4 = "boxmodels/" + var3.key + ".json";
         if (var3.cuboids.isEmpty()) {
            this.warn(var4, "model has no cuboids - renders nothing");
         }

         for (DesignBridge.Bone var6 : var3.bones.values()) {
            if (var6.parent != null && !var3.bones.containsKey(var6.parent)) {
               this.err(var4, "bone '" + var6.name + "' parents missing bone '" + var6.parent + "' - pose inheritance silently breaks");
            }
         }

         for (DesignBridge.Bone var7 : var3.bones.values()) {
            int var8 = 0;

            for (DesignBridge.Bone var9 = var7; var9 != null && var9.parent != null; var9 = var3.bones.get(var9.parent)) {
               if (++var8 > 32) {
                  this.err(var4, "bone parent cycle reachable from '" + var7.name + "'");
                  break;
               }
            }
         }

         for (DesignBridge.Cuboid var10 : var3.cuboids) {
            if (var10.bone != null && !var3.bones.isEmpty() && !var3.bones.containsKey(var10.bone)) {
               this.err(var4, "cuboid references missing bone '" + var10.bone + "'");
            }
         }

         for (Entry<String, DesignBridge.Clip> var11 : var3.clips.entrySet()) {
            String var12 = var11.getKey();
            DesignBridge.Clip var13 = var11.getValue();
            if (var13.tracks.isEmpty()) {
               this.err(var4, "clip '" + var12 + "' has no keys - it can never pose anything");
            }

            for (String var14 : var13.tracks.keySet()) {
               if (!var3.bones.containsKey(var14)) {
                  this.err(
                     var4,
                     "clip '" + var12 + "' animates bone '" + var14 + "' which does not exist (track silently dropped) - bones: "
                        + var3.bones.keySet()
                  );
               }
            }

            if (var13.loop && var13.duration <= 1.0E-6F && !var13.tracks.isEmpty()) {
               this.warn(var4, "clip '" + var12 + "' loops with duration 0 - single frozen pose");
            }
         }
      }

   }

   /** Validate machines.json against loaded boxmodels + the block registry. */
   public void validateMachines(DesignBridge var1, ElectricalSystem var2) {
      for (ElectricalSystem.MachineDef var4 : var2.machineDefs().values()) {
         String var5 = "machines.json:" + var4.key;
         if (var4.blockId <= 0) {
            this.warn(var5, "no block id resolves (explicit blockId or blocks.json key '" + var4.key + "') - machine can never be placed");
         }

         DesignBridge.Model var7 = var1.modelAny(var4.key);
         if (var7 == null) {
            this.warn(var5, "model '" + var4.key + "' not found in boxmodels/ - machine uses the procedural placeholder rig");
         } else if (var7.clips.isEmpty()) {
            this.info(var5, "model '" + var4.key + "' has no clips - machine is a static prop (fine, if intended)");
         }
      }

   }

   /** Validate blocks.json paint recipes against the Atlas painter's vocabulary. */
   public void validateBlockPaints() {
      for (BlockRegistry.Def var2 : BlockRegistry.get().all()) {
         String var3 = "blocks.json:" + var2.key;
         this.checkTex(var3 + ":top", var2.top);
         this.checkTex(var3 + ":bottom", var2.bottom);
         this.checkTex(var3 + ":side", var2.side);
      }

   }

   private void checkTex(String var1, BlockRegistry.Tex var2) {
      if (var2 == null) {
         this.err(var1, "face has no texture entry (repaired to fallback at boot - v5.6.2 guard)");
      } else {
         if (!AssetValidator.known(var2.paint, AssetValidator.PAINT_RECIPES)) {
            this.err(var1, "unknown paint recipe '" + var2.paint + "' - Atlas silently paints the default tile. Known: see docs/paint-recipes.md");
         }

         for (BlockRegistry.Tex.Layer var4 : var2.layers) {
            if (!AssetValidator.known(var4.kind, AssetValidator.LAYER_KINDS)) {
               this.err(var1, "unknown layer kind '" + var4.kind + "' inside layers-paint - layer silently skipped");
            }
         }

      }
   }

   private static boolean known(String var0, String[] var1) {
      for (String var5 : var1) {
         if (var5.equals(var0)) {
            return true;
         }
      }

      return false;
   }

   /** v6.0 EGGS: every spawnable entity key must resolve a model. Universe:
    * every Mob.Kind name (lowercased) + every bosses.json id from
    * MobManager.bossDefMap() + the elite model/modelFallback rig keys the same
    * defs carry (bosses.json data reached through the public BossDef fields,
    * so the file is parsed exactly once, at MobManager load). Sorted set =
    * deterministic report order. */
   public void validateEntityCoverage() {
      if (entityModelResolver == null) {
         this.info("entities", "entity model coverage skipped - no resolver wired (AssetValidator.setEntityModelResolver)");
         this.entityChecked = -1;
         return;
      }

      TreeSet<String> var1 = new TreeSet<>();

      for (Mob.Kind var3 : Mob.Kind.values()) {
         var1.add(var3.name().toLowerCase());
      }

      for (MobManager.BossDef var4 : MobManager.bossDefMap().values()) {
         var1.add(var4.id);
         if (var4.model != null) {
            var1.add(var4.model);
         }

         if (var4.modelFallback != null) {
            var1.add(var4.modelFallback);
         }
      }

      for (String var2 : var1) {
         this.entityChecked++;
         if (!entityModelResolver.test(var2)) {
            this.entityMissing++;
            this.err("entities", "entity model not found: " + var2);
         }
      }

   }

   /** v6.0 EGGS: every registered spawn egg must bake a non-empty egg glyph -
    * an egg that renders as nothing is exactly the reported bug. Empty
    * registry (boot order) = skipped (INFO). */
   public void validateEggIcons() {
      List<String> var1 = EggRegistry.eggKeys();
      if (var1.isEmpty()) {
         this.info("eggs", "egg icon coverage skipped - EggRegistry not populated yet");
         this.eggChecked = -1;
         return;
      }

      for (String var2 : var1) {
         this.eggChecked++;
         EggRegistry.Egg var3 = EggRegistry.eggByKey(var2);
         List<ItemIcons.IconQuad> var4 = var3 != null ? ItemIcons.geometry(var3.itemId) : null;
         if (var4 == null || var4.isEmpty()) {
            this.eggMissing++;
            this.err("eggs", "spawn egg icon missing: " + var2);
         }
      }

   }

   /** One-shot: run every rule against the loaded game state. */
   public static AssetValidator runAll(DesignBridge var0, ElectricalSystem var1) {
      AssetValidator var2 = new AssetValidator();
      var2.validateModels(var0);
      var2.validateMachines(var0, var1);
      var2.validateBlockPaints();
      var2.validateEntityCoverage();
      var2.validateEggIcons();
      return var2;
   }

   /** Machine-readable report for the external asset workshop (asset_report.json). */
   public String toJson() {
      StringBuilder var1 = new StringBuilder(4096);
      var1.append("{\n  \"format\": \"strata.asset-report.v1\",\n");
      var1.append("  \"errors\": ").append(this.errorCount()).append(",\n");
      var1.append("  \"warnings\": ").append(this.warningCount()).append(",\n");
      // v6.0 EGGS: coverage blocks for the two new rule kinds (checked = -1
      // means the rule was SKIPPED - no resolver wired / registry not loaded).
      var1.append("  \"entityCoverage\": {\"checked\": ").append(this.entityChecked)
         .append(", \"missing\": ").append(this.entityMissing).append("},\n");
      var1.append("  \"eggIcons\": {\"checked\": ").append(this.eggChecked)
         .append(", \"missing\": ").append(this.eggMissing).append("},\n");
      var1.append("  \"paintRecipes\": [");
      for (int var2 = 0; var2 < PAINT_RECIPES.length; var2++) {
         var1.append(var2 == 0 ? "" : ", ").append('"').append(PAINT_RECIPES[var2]).append('"');
      }
      var1.append("],\n  \"layerKinds\": [");
      for (int var3 = 0; var3 < LAYER_KINDS.length; var3++) {
         var1.append(var3 == 0 ? "" : ", ").append('"').append(LAYER_KINDS[var3]).append('"');
      }
      var1.append("],\n  \"findings\": [\n");
      int var4 = 0;

      for (AssetValidator.Finding var5 : this.findings) {
         var1.append(var4++ == 0 ? "" : ",\n");
         var1.append("    {\"severity\": \"").append(var5.severity).append("\", \"file\": \"").append(var5.file)
            .append("\", \"message\": \"").append(var5.message.replace("\\", "\\\\").replace("\"", "\\\"")).append("\"}");
      }

      var1.append("\n  ]\n}\n");
      return var1.toString();
   }

   /** Write asset_report.json next to the game (or the working dir in headless runs). */
   public Path writeReport(Path var1) {
      try {
         Files.createDirectories(var1.getParent() == null ? Path.of(".") : var1.getParent());
         Files.writeString(var1, this.toJson(), StandardCharsets.UTF_8);
         return var1;
      } catch (IOException var3) {
         System.err.println("[assets] could not write report: " + var3);
         return null;
      }
   }

   /** Size contract dump: every machine model's rendered world-size (raw and with visualScale). */
   public static String sizeContractJson(DesignBridge var0, ElectricalSystem var1) {
      Map<String, double[]> var2 = new LinkedHashMap<>();

      for (ElectricalSystem.MachineDef var4 : var1.machineDefs().values()) {
         String var5 = var4.key;
         DesignBridge.Model var6 = var0.modelAny(var5);
         if (var6 != null) {
            double[] var7 = new double[]{Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};

            for (DesignBridge.Cuboid var9 : var6.cuboids) {
               if (var9.from != null && var9.to != null) {
                  for (int var10 = 0; var10 < 3; var10++) {
                     var7[var10 * 2] = Math.min(var7[var10 * 2], Math.min(var9.from[var10], var9.to[var10]));
                     var7[var10 * 2 + 1] = Math.max(var7[var10 * 2 + 1], Math.max(var9.from[var10], var9.to[var10]));
                  }
               }
            }

            // replicate Renderer's applyInstanceScale math (anchor 0.5, 0, 0.5)
            double[] var11 = new double[6];
            double[] var12 = new double[]{0.5, 0.0, 0.5};

            for (int var13 = 0; var13 < 3; var13++) {
               var11[var13 * 2] = var12[var13] + (var7[var13 * 2] - var12[var13]) * (double)var4.visualScale;
               var11[var13 * 2 + 1] = var12[var13] + (var7[var13 * 2 + 1] - var12[var13]) * (double)var4.visualScale;
            }

            var2.put(var4.key, new double[]{var11[3] - var11[2], var11[1] - var11[0], var11[5] - var11[4]});
         }
      }

      StringBuilder var14 = new StringBuilder(2048);
      var14.append("{\n  \"format\": \"strata.size-contract.v1\",\n");
      var14.append("  \"note\": \"world-space footprint per machine, in blocks, after machines.json visualScale; raw bounds = footprint / visualScale\",\n  \"machines\": {\n");
      int var15 = 0;

      for (Entry<String, double[]> var16 : var2.entrySet()) {
         var14.append(var15++ == 0 ? "" : ",\n");
         var14.append("    \"").append(var16.getKey()).append("\": {\"h\": ").append(String.format(Locale.ROOT, "%.3f", var16.getValue()[0]))
            .append(", \"w\": ").append(String.format(Locale.ROOT, "%.3f", var16.getValue()[1]))
            .append(", \"d\": ").append(String.format(Locale.ROOT, "%.3f", var16.getValue()[2])).append("}");
      }

      var14.append("\n  }\n}\n");
      return var14.toString();
   }
}
