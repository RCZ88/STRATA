package bf.game;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ArmorRegistry {
   public static final int ARMOR_BASE = 3000;
   private static final List<ArmorRegistry.Piece> PIECES = new ArrayList<>();
   private static boolean registered;
   private static final String[] SHIPPED = new String[]{
      "armor_bathysphere_mk1_boots",
      "armor_bathysphere_mk1_chest",
      "armor_bathysphere_mk1_head",
      "armor_bathysphere_mk1_legs",
      "armor_bathysphere_mk2_boots",
      "armor_bathysphere_mk2_chest",
      "armor_bathysphere_mk2_head",
      "armor_bathysphere_mk2_legs",
      "armor_bathysphere_mk3_chest",   // ROUND 12: re-shipped (was broken, no model file)
      "armor_bathysphere_mk3_boots",
      "armor_bathysphere_mk3_head",
      "armor_bathysphere_mk3_legs",
      "armor_charter_shift_mk1_chest",   // ROUND 12: re-shipped
      "armor_charter_shift_mk1_boots",
      "armor_charter_shift_mk1_head",
      "armor_charter_shift_mk1_legs",
      "armor_charter_shift_mk2_chest",   // ROUND 12: re-shipped
      "armor_charter_shift_mk2_boots",
      "armor_charter_shift_mk2_head",   // ROUND 12: re-shipped
      "armor_charter_shift_mk2_legs",
      "armor_charter_shift_mk3",
      "armor_charter_shift_mk3_boots",
      "armor_charter_shift_mk3_chest",
      "armor_charter_shift_mk3_head",
      "armor_charter_shift_mk3_legs",
      "armor_kiln_breaker_bulwark",
      "armor_kiln_breaker_bulwark_preview",
      "armor_kiln_breaker_mk1_boots",
      "armor_kiln_breaker_mk1_chest",
      "armor_kiln_breaker_mk1_head",
      "armor_kiln_breaker_mk1_legs",
      "armor_kiln_breaker_mk2_boots",
      "armor_kiln_breaker_mk2_chest",
      "armor_kiln_breaker_mk2_head",
      "armor_kiln_breaker_mk2_legs",
      "armor_kiln_breaker_mk3_boots",
      "armor_kiln_breaker_mk3_chest",
      "armor_kiln_breaker_mk3_head",
      "armor_kiln_breaker_mk3_legs",
      "armor_solis_loom_mk1_boots",
      "armor_solis_loom_mk1_chest",
      "armor_solis_loom_mk1_head",
      "armor_solis_loom_mk1_legs",
      "armor_solis_loom_mk2_boots",
      "armor_solis_loom_mk2_chest",
      "armor_solis_loom_mk2_head",
      "armor_solis_loom_mk2_legs",
      "armor_solis_loom_mk3_boots",
      "armor_solis_loom_mk3_chest",
      "armor_solis_loom_mk3_head",
      "armor_solis_loom_mk3_legs",
      "armor_vanguard_sluice_mk1_chest",   // ROUND 12: re-shipped
      "armor_vanguard_sluice_mk1_boots",
      "armor_vanguard_sluice_mk1_head",
      "armor_vanguard_sluice_mk1_legs",
      "armor_vanguard_sluice_mk2_boots",
      "armor_vanguard_sluice_mk2_chest",
      "armor_vanguard_sluice_mk2_head",
      "armor_vanguard_sluice_mk2_legs",
      "armor_vanguard_sluice_mk3_boots",
      "armor_vanguard_sluice_mk3_chest",
      "armor_vanguard_sluice_mk3_head",
      "armor_vanguard_sluice_mk3_legs"
   };

   private ArmorRegistry() {
   }

   public static String setTag(String var0) {
      return switch (var0) {
         case "bathysphere" -> "S3 ABYSSAL TRENCH";
         case "kiln_breaker" -> "S2 ASHEN FOUNDRY";
         case "solis_loom" -> "S4 CLOUD SPIRE";
         case "charter_shift" -> "GENERAL CHARTER";
         default -> "S1 SPILLWAY SHELF";
      };
   }

   /** v5.9.1 PHASE 3: armor.json stats overlay (dr / poiseResist / hazardResist
    * / broken) - loaded once, keyed by piece key. */
   private static final Map<String, JsonObject> STATS = new HashMap<>();
   private static final List<String> BROKEN_KEYS = new ArrayList<>();
   private static boolean statsLoaded;

   private static synchronized void loadStats() {
      if (!statsLoaded) {
         statsLoaded = true;
         String var0 = null;

         try (InputStream var1 = ArmorRegistry.class.getResourceAsStream("/armor.json")) {
            if (var1 != null) {
               var0 = new String(var1.readAllBytes(), StandardCharsets.UTF_8);
            }
         } catch (Exception var10) {
         }

         if (var0 != null) {
            try {
               JsonObject var2 = (JsonObject)new Gson().fromJson(var0, JsonObject.class);
               if (var2.has("pieces")) {
                  for (JsonElement var3 : var2.getAsJsonArray("pieces")) {
                     JsonObject var4 = var3.getAsJsonObject();
                     if (var4.has("key")) {
                        STATS.put(var4.get("key").getAsString(), var4);
                     }
                  }
               }

               if (var2.has("broken")) {
                  for (JsonElement var5 : var2.getAsJsonArray("broken")) {
                     BROKEN_KEYS.add(var5.getAsString());
                  }
               }
            } catch (Exception var9) {
               System.err.println("[armor] armor.json parse failed: " + var9);
            }
         }

         System.out.println("[armor] armor.json overlay: " + STATS.size() + " pieces, " + BROKEN_KEYS.size() + " broken keys");
      }
   }

   /** v5.9.1: is this piece key one of the 10 failed DesignBridge exports? */
   public static boolean isBrokenKey(String var0) {
      loadStats();
      JsonObject var1 = STATS.get(var0);
      return BROKEN_KEYS.contains(var0) || var1 != null && var1.has("broken") && var1.get("broken").getAsBoolean();
   }

   public static synchronized void registerArmor() {
      if (!registered) {
         registered = true;
         ItemRegistry var0 = ItemRegistry.get();
         int var1 = 3000;

         loadStats();
         for (String var3 : scanKeys()) {
            // v5.9.1 PHASE 3: broken DesignBridge exports are hidden from
            // registration entirely (no loot, no crafting, no equipping).
            if (isBrokenKey(var3.toLowerCase(Locale.ROOT))) {
               continue;
            }

            Matcher var4 = Pattern.compile("^armor_(.+)_mk([123])_(head|chest|legs|boots)$").matcher(var3.toLowerCase(Locale.ROOT));
            if (var4.matches()) {
               String var5 = var4.group(1);
               String var6 = var4.group(3);
               int var7 = Integer.parseInt(var4.group(2));
               int var9 = var1++;
               boolean var10 = var0.registerRuntime(
                  new ItemRegistry.ItemDef(
                     var9,
                     var3,
                     var5.toUpperCase() + " " + var6.toUpperCase() + " MK" + var7 + " (DEF " + var7 + ")",
                     ItemRegistry.Category.MATERIAL,
                     1,
                     0,
                     null,
                     null,
                     null,
                     null,
                     setTint(var5, var7),
                     "#e8e6df"
                  )
               );
               if (var10) {
                  PIECES.add(new ArmorRegistry.Piece(var3, var9, var5, var6, var7, var7));
               }
            }
         }

         System.out.println("[armor] " + PIECES.size() + " armor pieces registered (DesignBridge 2026-12-02 batch)");
      }
   }

   private static String setTint(String var0, int var1) {
      String var2 = switch (var0) {
         case "bathysphere" -> "#3c5a74";
         case "kiln_breaker" -> "#7a4a30";
         case "solis_loom" -> "#c0b878";
         case "charter_shift" -> "#5a7a4c";
         default -> "#6a7a84";
      };
      return var1 >= 3 ? var2 : (var1 == 2 ? "#8a8a8a" : "#9a9a9a");
   }

   private static List<String> scanKeys() {
      ArrayList var0 = new ArrayList();

      for (String var4 : new String[]{"boxmodels", "src/main/resources/boxmodels"}) {
         try (DirectoryStream<Path> var5 = Files.newDirectoryStream(Path.of(var4), "armor_*.json")) {
            for (Path var7 : var5) {
               var0.add(var7.getFileName().toString().replace(".json", ""));
            }
         } catch (IOException var10) {
         }
      }

      if (var0.isEmpty()) {
         for (String var14 : SHIPPED) {
            var0.add(var14);
         }
      }

      // STRATA-1.0.1 UI FIX round: DirectoryStream order is filesystem-defined
      // (hash order on Linux ext4, alphabetical on Windows NTFS) - unsorted
      // registration made runtime item ids differ per machine and even made
      // same-slot pieces replace each other in tests. Sort for a stable,
      // cross-platform registration order (matches the NTFS order saves were
      // created with).
      java.util.Collections.sort(var0);
      return var0;
   }

   public static ArmorRegistry.Piece pieceFor(int var0) {
      for (ArmorRegistry.Piece var2 : PIECES) {
         if (var2.itemId == var0) {
            return var2;
         }
      }

      return null;
   }

   public static List<ArmorRegistry.Piece> all() {
      return PIECES;
   }

   public static synchronized void resetForReload() {
      registered = false;
      PIECES.clear();
   }

   public static final class Piece {
      public final String key;
      public final int itemId;
      public final String set;
      public final String slot;
      public final int mk;
      public final int defense;
      /** v5.9.1 PHASE 3: armor.json overlay figures. */
      public final float dr;
      public final float poiseResist;
      public final Map<String, Float> hazardResist = new HashMap<>();
      public final boolean broken;

      Piece(String var1, int var2, String var3, String var4, int var5, int var6) {
         this.key = var1;
         this.itemId = var2;
         this.set = var3;
         this.slot = var4;
         this.mk = var5;
         this.defense = var6;
         JsonObject var7 = STATS.get(var1);
         this.dr = var7 != null && var7.has("dr") ? var7.get("dr").getAsFloat() : 0.0F;
         this.poiseResist = var7 != null && var7.has("poiseResist") ? var7.get("poiseResist").getAsFloat() : 0.0F;
         this.broken = var7 != null && var7.has("broken") && var7.get("broken").getAsBoolean();
         if (var7 != null && var7.has("hazardResist")) {
            for (Map.Entry<String, JsonElement> var8 : var7.getAsJsonObject("hazardResist").entrySet()) {
               this.hazardResist.put(var8.getKey(), var8.getValue().getAsFloat());
            }
         }
      }
   }
}
