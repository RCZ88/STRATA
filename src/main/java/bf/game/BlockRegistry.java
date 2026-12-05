package bf.game;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class BlockRegistry {
   public static final int CRACK_STAGES = 10;
   private static volatile int crackBaseLayer = -1;
   private static BlockRegistry instance;
   private final List<Def> defs = new ArrayList<>();
   private final Map<String, Integer> ids = new HashMap<>();

   public static int crackBase() {
      return crackBaseLayer;
   }

   public static void setCrackBase(int var0) {
      crackBaseLayer = var0;
   }

   public int tiles(int var1) {
      return this.defs.get(var1).layerSide >= 0 ? this.defs.get(var1).layerSide : this.defs.get(var1).layerTop;
   }

   public static BlockRegistry get() {
      if (instance == null) {
         instance = new BlockRegistry();
      }

      return instance;
   }

   public static void load() throws Exception {
      // v5.6.1: prefer a local blocks.json (in-game editor output), but if it is
      // missing, unreadable or corrupt, fall back to the packaged resource instead
      // of crashing the boot. The broken local file is backed up once for inspection.
      Path var1 = Path.of("blocks.json");
      String var0 = null;
      if (Files.exists(var1)) {
         try {
            var0 = Files.readString(var1);
            new BlockRegistry().parse(var0);
         } catch (Exception var5) {
            Path var6 = Path.of("blocks.json.broken.bak");
            try {
               Files.copy(var1, var6, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
            }
            System.out.println("[registry] local blocks.json is corrupt (" + var5.getMessage()
               + ") - backed up to blocks.json.broken.bak, using the packaged copy");
            var0 = null;
         }
      }
      if (var0 == null) {
         try (InputStream var2 = BlockRegistry.class.getResourceAsStream("/blocks.json")) {
            if (var2 == null) {
               throw new IllegalStateException("blocks.json not found");
            }

            var0 = new String(var2.readAllBytes(), StandardCharsets.UTF_8);
         }
      }

      instance = new BlockRegistry();
      instance.parse(var0);

      try {
         AssetManifest.loadAndValidate();
      } catch (Exception var6) {
         System.out.println("[manifest] validator failed: " + var6);
      }
   }

   private void parse(String var1) {
      JsonObject var2 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);
      JsonArray var3 = var2.getAsJsonArray("blocks");
      int var4 = 0;

      for (JsonElement var6 : var3) {
         Def var7 = new Def(var6.getAsJsonObject());
         if (var7.id != var4) {
            throw new IllegalStateException("blocks.json: id gap at " + var7.id + " (expected " + var4 + ")");
         }

         var4++;
         this.defs.add(var7);
         this.ids.put(var7.key, var7.id);
         repairTextures(var7);
      }

      if (this.defs.size() != 225) {
         throw new IllegalStateException("blocks.json has " + this.defs.size() + " blocks but Blocks.java has 225");
      } else if (this.defs.size() > 255) {
         throw new IllegalStateException("blocks.json carries " + this.defs.size() + " blocks - the byte-id ceiling is 255 (append headroom exhausted)");
      }
   }

   public static void reload() throws Exception {
      load();
   }

   public Def def(int var1) {
      return this.defs.get(var1);
   }

   public int id(String var1) {
      Integer var2 = this.ids.get(var1);
      return var2 == null ? 0 : var2;
   }

   public int count() {
      return this.defs.size();
   }

   public List<Def> all() {
      return this.defs;
   }

   public String save() throws Exception {
      StringBuilder var1 = new StringBuilder();
      var1.append("{\n  \"format\": 1,\n  \"tileSize\": 16,\n  \"blocks\": [\n");

      for (int var2 = 0; var2 < this.defs.size(); var2++) {
         Def var3 = this.defs.get(var2);
         var1.append("    { \"id\": ")
            .append(var3.id)
            .append(", \"key\": \"")
            .append(var3.key)
            .append("\", \"name\": \"")
            .append(var3.name)
            .append("\", \"solid\": ")
            .append(var3.solid)
            .append(", \"opaque\": ")
            .append(var3.opaque)
            .append(", \"opacity\": ")
            .append(var3.opacity)
            .append(", \"light\": ")
            .append(var3.light)
            .append(", \"category\": \"")
            .append(var3.category)
            .append("\", \"hardness\": ")
            .append(var3.hardness)
            .append(" }")
            .append(var2 < this.defs.size() - 1 ? "," : "")
            .append('\n');
      }

      var1.append("  ]\n}\n");
      Path var4 = Path.of("blocks.json");
      Files.writeString(var4, var1.toString());
      return var4.toAbsolutePath().toString();
   }

   private static void repairTextures(Def var0) {
      // v5.6.1: a def with no/missing texture faces used to crash Atlas.bake
      // ("Cannot read field \"paint\" because \"var8.top\" is null") on every boot
      // whenever a local blocks.json in the working dir contained an incomplete
      // def. Cross-fill from sibling faces; ultimate fallback is a loud magenta
      // debug tile so a data problem is VISIBLE, never a boot crash.
      if (var0.top == null && var0.side != null) var0.top = var0.side;
      if (var0.bottom == null && var0.top != null) var0.bottom = var0.top;
      if (var0.side == null && var0.top != null) var0.side = var0.top;
      if (var0.top == null) {
         System.out.println("[registry] REPAIRED block id " + var0.id + " ('" + var0.key
            + "'): no texture faces in blocks.json - substituting debug tile");
         JsonObject var1 = new JsonObject();
         var1.addProperty("paint", "speckle");
         var1.addProperty("base", 16711935);   // loud magenta - visible data bug
         var1.addProperty("accent", 65280);    // green speckle so it can never be mistaken for art
         var1.addProperty("spread", 90);
         Tex var2 = new Tex(var1);
         var0.top = var0.bottom = var0.side = var2;
      }
   }

   public static final class Def {
      public final int id;
      public final String key;
      public final String name;
      public final String category;
      public final String support;
      public final boolean solid;
      public final boolean opaque;
      public final boolean cutout;
      public final boolean translucent;
      public final boolean liquid;
      public final boolean cross;
      public final boolean replaceable;
      public final boolean emissive;
      public final int renderType;
      public final int shapeLayers;
      public final String terrainClass;
      public final int light;
      public final int opacity;
      public final int flowTicks;
      public final float hardness;
      public final float roughness;
      public final float metallic;
      public final float mass;
      public final float compressiveStrength;
      public final int maxHorizontalSupport;
      public final String dropId;
      public final int dropCount;
      public Tex top;
      public Tex bottom;
      public Tex side;
      public int layerTop = -1;
      public int layerBottom = -1;
      public int layerSide = -1;

      public boolean solid() {
         return this.solid;
      }

      public boolean opaque() {
         return this.opaque;
      }

      public boolean cross() {
         return this.cross;
      }

      public boolean cutout() {
         return this.cutout;
      }

      public boolean translucent() {
         return this.translucent;
      }

      public boolean liquid() {
         return this.liquid;
      }

      public boolean replaceable() {
         return this.replaceable;
      }

      public boolean emissive() {
         return this.emissive;
      }

      public int light() {
         return this.light;
      }

      public int opacity() {
         return this.opacity;
      }

      public float hardness() {
         return this.hardness;
      }

      public float roughness() {
         return this.roughness;
      }

      public float metallic() {
         return this.metallic;
      }

      public int flowTicks() {
         return this.flowTicks;
      }

      public String name() {
         return this.name;
      }

      public String key() {
         return this.key;
      }

      public String category() {
         return this.category;
      }

      public String support() {
         return this.support;
      }

      public String terrainClass() {
         return this.terrainClass;
      }

      public int renderType() {
         return this.renderType;
      }

      public int shapeLayers() {
         return this.shapeLayers;
      }

      public float mass() {
         return this.mass;
      }

      public float compressiveStrength() {
         return this.compressiveStrength;
      }

      public int maxHorizontalSupport() {
         return this.maxHorizontalSupport;
      }

      public String dropId() {
         return this.dropId;
      }

      public int dropCount() {
         return this.dropCount;
      }

      Def(JsonObject var1) {
         this.id = var1.get("id").getAsInt();
         this.key = var1.get("key").getAsString();
         this.name = var1.has("name") ? var1.get("name").getAsString() : this.key;
         this.category = var1.has("category") ? var1.get("category").getAsString() : "none";
         this.solid = var1.has("solid") && var1.get("solid").getAsBoolean();
         this.opaque = var1.has("opaque") && var1.get("opaque").getAsBoolean();
         this.cutout = var1.has("cutout") && var1.get("cutout").getAsBoolean();
         this.translucent = var1.has("translucent") && var1.get("translucent").getAsBoolean();
         this.liquid = var1.has("liquid") && var1.get("liquid").getAsBoolean();
         this.cross = var1.has("cross") && var1.get("cross").getAsBoolean();
         this.replaceable = var1.has("replaceable") && var1.get("replaceable").getAsBoolean();
         this.emissive = var1.has("emissive") && var1.get("emissive").getAsBoolean();
         this.renderType = var1.has("renderType") ? var1.get("renderType").getAsInt() : (this.cross ? 1 : 0);
         this.shapeLayers = var1.has("shapeLayers") ? var1.get("shapeLayers").getAsInt() : 1;
         String var2 = var1.has("terrainClass") ? var1.get("terrainClass").getAsString() : "R";
         this.terrainClass = !var2.equals("N") && !var2.equals("S") ? "R" : var2;
         this.light = var1.has("light") ? var1.get("light").getAsInt() : 0;
         this.opacity = var1.has("opacity") ? var1.get("opacity").getAsInt() : (this.opaque ? 15 : 0);
         this.flowTicks = var1.has("flowTicks") ? var1.get("flowTicks").getAsInt() : 5;
         this.hardness = var1.has("hardness") ? var1.get("hardness").getAsFloat() : 1.0F;
         this.roughness = var1.has("roughness") ? var1.get("roughness").getAsFloat() : 0.9F;
         this.metallic = var1.has("metallic") ? var1.get("metallic").getAsFloat() : 0.0F;
         this.support = var1.has("support") ? var1.get("support").getAsString() : "none";
         this.mass = var1.has("mass") ? var1.get("mass").getAsFloat() : 0.0F;
         this.compressiveStrength = var1.has("compressiveStrength") ? var1.get("compressiveStrength").getAsFloat() : 0.0F;
         this.maxHorizontalSupport = var1.has("maxHorizontalSupport") ? var1.get("maxHorizontalSupport").getAsInt() : 0;
         this.dropId = var1.has("dropId") ? var1.get("dropId").getAsString() : null;
         this.dropCount = var1.has("dropCount") ? var1.get("dropCount").getAsInt() : 1;
         JsonObject var3 = var1.has("textures") && var1.get("textures").isJsonObject() ? var1.getAsJsonObject("textures") : new JsonObject();
         if (var3.has("all")) {
            Tex var4 = new Tex(var3.getAsJsonObject("all"));
            this.top = this.bottom = this.side = var4;
         } else {
            this.top = var3.has("top") ? new Tex(var3.getAsJsonObject("top")) : null;
            this.bottom = var3.has("bottom") ? new Tex(var3.getAsJsonObject("bottom")) : null;
            this.side = var3.has("side") ? new Tex(var3.getAsJsonObject("side")) : null;
         }
      }
   }

   public static final class Tex {
      public final String paint;
      public final int base;
      public final int accent;
      public final int alpha;
      public final int spread;
      public final int seed;
      public final String png;
      public final List<Layer> layers = new ArrayList<>();

      Tex(JsonObject var1) {
         this.paint = var1.has("paint") ? var1.get("paint").getAsString() : "speckle";
         this.base = color(var1, "base", 8355711);
         this.accent = color(var1, "accent", 4868682);
         this.alpha = var1.has("alpha") ? var1.get("alpha").getAsInt() : 255;
         this.spread = var1.has("spread") ? var1.get("spread").getAsInt() : 10;
         this.seed = var1.has("seed") ? var1.get("seed").getAsInt() : 0;
         this.png = var1.has("texture") && this.paint.equals("png") ? var1.get("texture").getAsString() : null;
         if (this.paint.equals("layers") && var1.has("layers")) {
            for (JsonElement var3 : var1.getAsJsonArray("layers")) {
               JsonObject var4 = var3.getAsJsonObject();
               Layer var5 = new Layer();
               var5.kind = var4.has("kind") ? var4.get("kind").getAsString() : "fill";
               var5.color = color(var4, "color", 8355711);
               var5.colorAlpha = colorAlpha(var4, "color");
               var5.dark = color(var4, "dark", 1710620);
               var5.darkAlpha = colorAlpha(var4, "dark");
               var5.light = color(var4, "light", 15394527);
               var5.lightAlpha = colorAlpha(var4, "light");
               var5.from = color(var4, "from", 8355711);
               var5.fromAlpha = colorAlpha(var4, "from");
               var5.to = color(var4, "to", 4868682);
               var5.toAlpha = colorAlpha(var4, "to");
               var5.mortar = color(var4, "mortar", 2237738);
               var5.w = var4.has("w") ? var4.get("w").getAsInt() : 8;
               var5.h = var4.has("h") ? var4.get("h").getAsInt() : 8;
               var5.line = var4.has("line") ? var4.get("line").getAsInt() : 1;
               var5.jitter = var4.has("jitter") ? var4.get("jitter").getAsFloat() : 0.0F;
               var5.scale = var4.has("scale") ? var4.get("scale").getAsInt() : 3;
               var5.amount = var4.has("amount") ? var4.get("amount").getAsFloat() : 0.5F;
               var5.size = var4.has("size") ? var4.get("size").getAsInt() : 1;
               var5.width = var4.has("width") ? var4.get("width").getAsInt() : 1;
               var5.seed = var4.has("seed") ? var4.get("seed").getAsInt() : 0;
               var5.dir = var4.has("dir") ? var4.get("dir").getAsString() : "v";
               this.layers.add(var5);
            }
         }
      }

      private static float colorAlpha(JsonObject var0, String var1) {
         if (!var0.has(var1)) {
            return 1.0F;
         } else {
            String var2 = var0.get(var1).getAsString();
            if (var2.startsWith("#")) {
               var2 = var2.substring(1);
            }

            if (var2.length() != 8) {
               return 1.0F;
            } else {
               try {
                  return (float)Integer.parseInt(var2.substring(6, 8), 16) / 255.0F;
               } catch (NumberFormatException var4) {
                  return 1.0F;
               }
            }
         }
      }

      private static int color(JsonObject var0, String var1, int var2) {
         if (!var0.has(var1)) {
            return var2;
         } else {
            String var3 = var0.get(var1).getAsString();
            if (var3.startsWith("#")) {
               var3 = var3.substring(1);
            }

            try {
               return 0xFF000000 | (int)Long.parseLong(var3, 16);
            } catch (NumberFormatException var5) {
               return var2;
            }
         }
      }

      public static final class Layer {
         public String kind;
         public int color;
         public int dark;
         public int light;
         public int from;
         public int to;
         public int mortar;
         public float colorAlpha = 1.0F;
         public float darkAlpha = 1.0F;
         public float lightAlpha = 1.0F;
         public float fromAlpha = 1.0F;
         public float toAlpha = 1.0F;
         public int w;
         public int h;
         public int line;
         public int scale;
         public int size;
         public int width;
         public int seed;
         public float jitter;
         public float amount;
         public String dir = "v";
      }
   }
}
