package bf.game;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public final class AssetManifest {
   public static final List<AssetManifest.Entry> ENTRIES = new ArrayList<>();
   public static final List<String> DIAGNOSTICS = new ArrayList<>();
   public static boolean valid;

   private AssetManifest() {
   }

   public static synchronized void loadAndValidate() {
      ENTRIES.clear();
      DIAGNOSTICS.clear();

      try {
         Path var1 = Path.of("assets/strata_manifest.json");
         String var0;
         if (Files.exists(var1)) {
            var0 = Files.readString(var1);
         } else {
            try (InputStream var2 = AssetManifest.class.getResourceAsStream("/assets/strata_manifest.json")) {
               var0 = var2 == null ? null : new String(var2.readAllBytes(), StandardCharsets.UTF_8);
            }
         }

         if (var0 == null) {
            DIAGNOSTICS.add("manifest: no assets/strata_manifest.json (optional)");
            valid = true;
            return;
         }

         JsonObject var10 = JsonParser.parseString(var0).getAsJsonObject();

         for (JsonElement var4 : var10.getAsJsonArray("blocks")) {
            JsonObject var5 = var4.getAsJsonObject();
            AssetManifest.Entry var6 = new AssetManifest.Entry();
            var6.key = var5.has("key") ? var5.get("key").getAsString() : "";
            var6.track = var5.has("track") ? var5.get("track").getAsString() : "block";
            var6.stratum = var5.has("stratum") ? var5.get("stratum").getAsString() : "ALL";
            var6.model = var5.has("model") && !var5.get("model").isJsonNull() ? var5.get("model").getAsString() : null;
            var6.renderType3 = var5.has("renderType") && var5.get("renderType").getAsInt() == 3;
            if (var5.has("id")) {
               var6.id = var5.get("id").getAsInt();
            }

            ENTRIES.add(var6);
         }

         validate();
      } catch (Exception var9) {
         DIAGNOSTICS.add("manifest: parse failed - " + var9);
         valid = false;
      }
   }

   private static void validate() {
      HashSet var0 = new HashSet();
      HashSet var1 = new HashSet();

      for (AssetManifest.Entry var3 : ENTRIES) {
         if (var3.key != null && !var3.key.isBlank()) {
            if (!var0.add(var3.key)) {
               DIAGNOSTICS.add("manifest: DUPLICATE key " + var3.key);
            }

            int var4 = BlockRegistry.get().id(var3.key);
            if (var4 <= 0) {
               DIAGNOSTICS.add("manifest: block NOT REGISTERED in blocks.json - " + var3.key);
            } else {
               if (var3.id > 0 && var3.id != var4) {
                  DIAGNOSTICS.add("manifest: ID DRIFT - " + var3.key + " manifest=" + var3.id + " actual=" + var4);
               }

               if (!var1.add(var4)) {
                  DIAGNOSTICS.add("manifest: DUPLICATE id " + var4 + " (" + var3.key + ")");
               }

               if (var3.id > 255) {
                  DIAGNOSTICS.add("manifest: id > 255 hard ceiling - " + var3.key);
               }

               if (var3.renderType3) {
                  String var5 = var3.model != null ? var3.model : var3.key;
                  if (!boxmodelExists(var5)) {
                     DIAGNOSTICS.add("manifest: renderType-3 block MISSING boxmodel - " + var5);
                  }
               }

               try {
                  BlockRegistry.Def var11 = BlockRegistry.get().def(var4);
                  if (var11 != null && var11.top != null) {
                     for (BlockRegistry.Tex var9 : new BlockRegistry.Tex[]{var11.top, var11.bottom, var11.side}) {
                        if (var9 != null && var9.png != null && !textureExists(var9.png)) {
                           DIAGNOSTICS.add("manifest: texture NOT FOUND - textures/" + var9.png + ".png (block " + var3.key + ")");
                        }
                     }
                  }
               } catch (Exception var10) {
               }
            }
         } else {
            DIAGNOSTICS.add("manifest: blank key entry");
         }
      }

      valid = DIAGNOSTICS.stream().noneMatch(var0x -> !var0x.startsWith("manifest: no"));
      if (!DIAGNOSTICS.isEmpty()) {
         System.out.println("[manifest] " + DIAGNOSTICS.size() + " diagnostic(s):\n  " + String.join("\n  ", DIAGNOSTICS));
      }
   }

   private static boolean boxmodelExists(String var0) {
      if (Files.exists(Path.of("boxmodels/" + var0 + ".json"))) {
         return true;
      } else {
         try {
            boolean var2;
            try (InputStream var1 = AssetManifest.class.getResourceAsStream("/boxmodels/" + var0 + ".json")) {
               var2 = var1 != null;
            }

            return var2;
         } catch (Exception var6) {
            return false;
         }
      }
   }

   private static boolean textureExists(String var0) {
      if (Files.exists(Path.of("textures/" + var0 + ".png"))) {
         return true;
      } else {
         try {
            boolean var2;
            try (InputStream var1 = AssetManifest.class.getResourceAsStream("/textures/" + var0 + ".png")) {
               var2 = var1 != null;
            }

            return var2;
         } catch (Exception var6) {
            return false;
         }
      }
   }

   public static final class Entry {
      public String key;
      public String track;
      public String stratum;
      public String model;
      public int id = -1;
      public boolean renderType3;
   }
}
