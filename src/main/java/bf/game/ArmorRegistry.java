package bf.game;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ArmorRegistry {
   public static final int ARMOR_BASE = 3000;
   private static final List<Piece> PIECES = new ArrayList<>();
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
      "armor_bathysphere_mk3_boots",
      "armor_bathysphere_mk3_head",
      "armor_bathysphere_mk3_legs",
      "armor_charter_shift_mk1_boots",
      "armor_charter_shift_mk1_head",
      "armor_charter_shift_mk1_legs",
      "armor_charter_shift_mk2_boots",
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
         default -> "S1 SPILLWAY SHELF";
      };
   }

   public static synchronized void registerArmor() {
      if (!registered) {
         registered = true;
         ItemRegistry var0 = ItemRegistry.get();
         int var1 = 3000;

         for (String var3 : scanKeys()) {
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
                  PIECES.add(new Piece(var3, var9, var5, var6, var7, var7));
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

      return var0;
   }

   public static Piece pieceFor(int var0) {
      for (Piece var2 : PIECES) {
         if (var2.itemId == var0) {
            return var2;
         }
      }

      return null;
   }

   public static List<Piece> all() {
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

      Piece(String var1, int var2, String var3, String var4, int var5, int var6) {
         this.key = var1;
         this.itemId = var2;
         this.set = var3;
         this.slot = var4;
         this.mk = var5;
         this.defense = var6;
      }
   }
}
