package bf.game;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AssetRegistry {
   private final Map<String, String> textureAliases = new LinkedHashMap<>();
   private final List<AssetRegistry.Entry> materials = new ArrayList<>();
   private final List<AssetRegistry.Entry> mobs = new ArrayList<>();
   private final List<AssetRegistry.Entry> structures = new ArrayList<>();
   private final List<AssetRegistry.Entry> textures = new ArrayList<>();
   private final List<AssetRegistry.Entry> electrical = new ArrayList<>();
   private static AssetRegistry instance;

   public static AssetRegistry get() {
      if (instance == null) {
         instance = load();
      }

      return instance;
   }

   public static AssetRegistry load() {
      AssetRegistry var0 = new AssetRegistry();

      try (InputStream var1 = AssetRegistry.class.getResourceAsStream("/worldgen/asset_registry.json")) {
         if (var1 == null) {
            throw new IllegalStateException("asset_registry.json missing from classpath");
         }

         JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

         for (Map.Entry var4 : var2.getAsJsonObject("texture_aliases").entrySet()) {
            var0.textureAliases.put((String)var4.getKey(), ((JsonElement)var4.getValue()).getAsString());
         }

         readEntries(var2, "materials", var0.materials);
         readEntries(var2, "mobs", var0.mobs);
         readEntries(var2, "structures", var0.structures);
         readEntries(var2, "textures", var0.textures);
         readEntries(var2, "electrical", var0.electrical);
      } catch (Exception var7) {
         System.err.println("[asset-registry] load failed: " + var7);
      }

      return var0;
   }

   private static void readEntries(JsonObject var0, String var1, List<AssetRegistry.Entry> var2) {
      if (var0.has(var1)) {
         for (JsonElement var4 : var0.getAsJsonArray(var1)) {
            JsonObject var5 = var4.getAsJsonObject();
            AssetRegistry.Entry var6 = new AssetRegistry.Entry();
            var6.role = var5.has("role") ? var5.get("role").getAsString() : "";
            var6.bible = var5.has("bible") ? var5.get("bible").getAsString() : "";
            var6.status = var5.has("status") ? var5.get("status").getAsString() : "shipped";
            var6.block = var5.has("block") ? var5.get("block").getAsString() : "";
            var6.boxmodel = var5.has("boxmodel") ? var5.get("boxmodel").getAsString() : "";
            var6.file = var5.has("file") ? var5.get("file").getAsString() : "";
            var6.entity = var5.has("entity") ? var5.get("entity").getAsString() : "";
            var2.add(var6);
         }
      }
   }

   public String blockKeyForTexture(String var1) {
      return var1 != null && !var1.isBlank() ? this.textureAliases.getOrDefault(var1, var1) : "";
   }

   public int blockForTexture(String var1) {
      String var2 = this.blockKeyForTexture(var1);
      return BlockRegistry.get().id(var2);
   }

   public Map<String, String> textureAliases() {
      return this.textureAliases;
   }

   public List<AssetRegistry.Entry> materials() {
      return this.materials;
   }

   public List<AssetRegistry.Entry> mobs() {
      return this.mobs;
   }

   public List<AssetRegistry.Entry> structures() {
      return this.structures;
   }

   public List<AssetRegistry.Entry> textures() {
      return this.textures;
   }

   public List<AssetRegistry.Entry> electrical() {
      return this.electrical;
   }

   public int textureAliasCount() {
      return this.textureAliases.size();
   }

   public List<AssetRegistry.Entry> backlog(List<AssetRegistry.Entry> var1) {
      ArrayList var2 = new ArrayList();

      for (AssetRegistry.Entry var4 : var1) {
         if (var4.status.equals("backlog")) {
            var2.add(var4);
         }
      }

      return var2;
   }

   public AssetRegistry.Entry byRole(List<AssetRegistry.Entry> var1, String var2) {
      for (AssetRegistry.Entry var4 : var1) {
         if (var4.role.equals(var2)) {
            return var4;
         }
      }

      return null;
   }

   public List<String> validate() {
      ArrayList var1 = new ArrayList();

      for (Map.Entry var3 : this.textureAliases.entrySet()) {
         int var4 = BlockRegistry.get().id((String)var3.getValue());
         if (var4 <= 0) {
            var1.add("texture alias " + (String)var3.getKey() + " -> " + (String)var3.getValue() + " is not a block");
         }
      }

      for (AssetRegistry.Entry var11 : this.materials) {
         if (var11.status.equals("shipped")) {
            int var17 = BlockRegistry.get().id(var11.block);
            if (var17 <= 0) {
               var1.add("material " + var11.role + " -> " + var11.block + " is not a block");
            }
         }
      }

      for (AssetRegistry.Entry var12 : this.electrical) {
         if (var12.status.equals("shipped")) {
            int var18 = BlockRegistry.get().id(var12.block);
            if (var18 <= 0) {
               var1.add("fixture " + var12.role + " -> " + var12.block + " is not a block");
            }
         }
      }

      for (AssetRegistry.Entry var13 : this.mobs) {
         if (var13.status.equals("shipped") && !var13.boxmodel.isBlank() && AssetRegistry.class.getResourceAsStream("/" + var13.boxmodel) == null) {
            var1.add("mob " + var13.role + " -> " + var13.boxmodel + " missing");
         }
      }

      for (AssetRegistry.Entry var14 : this.structures) {
         if (var14.status.equals("shipped")
            && !var14.file.isBlank()
            && !var14.file.startsWith("procedural:")
            && AssetRegistry.class.getResourceAsStream("/" + var14.file) == null) {
            var1.add("structure " + var14.role + " -> " + var14.file + " missing");
         }
      }

      for (AssetRegistry.Entry var15 : this.structures) {
         if (!var15.status.equals("backlog") && var15.file.startsWith("(backlog")) {
            var1.add("structure " + var15.role + " uses a backlog file but status says " + var15.status);
         }
      }

      for (AssetRegistry.Entry var16 : this.textures) {
         if (var16.status.equals("shipped")) {
            if (var16.file.startsWith("textures/")) {
               if (AssetRegistry.class.getResourceAsStream("/" + var16.file) == null) {
                  var1.add("texture " + var16.role + " -> " + var16.file + " missing");
               }
            } else if (var16.file.startsWith("procedural: blocks.json layer recipe -> ")) {
               String var19 = var16.file.substring(var16.file.lastIndexOf(" -> ") + 4);
               if (BlockRegistry.get().id(var19) <= 0) {
                  var1.add("texture " + var16.role + " -> " + var19 + " is not a block");
               }
            }
         }
      }

      return var1;
   }

   public static final class Entry {
      public String role = "";
      public String bible = "";
      public String status = "shipped";
      public String block = "";
      public String boxmodel = "";
      public String file = "";
      public String entity = "";
   }
}
