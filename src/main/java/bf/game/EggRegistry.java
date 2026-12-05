package bf.game;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.world.TemplateManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class EggRegistry {
   private static final Map<Integer, Egg> BY_ITEM = new HashMap<>();
   private static final Map<String, Egg> BY_KEY = new HashMap<>();
   private static int nextId = 2000;
   private static boolean registered;
   public static final String[] LANDMARK_KEYS = new String[]{
      "blast_hall_04",
      "habitat_theta_7",
      "outpost_field_workshop",
      "security_gatehouse_bunker",
      "industrial_kiln_foundry",
      "perimeter_watchtower",
      "raider_camp_outpost",
      "ruined_gloom_vault",
      "hydro_substation"
   };

   public static synchronized void registerEggs() {
      if (!registered) {
         registered = true;
         ItemRegistry var0 = ItemRegistry.get();

         for (String var2 : mobEggIds()) {
            register(var0, Kind.MOB, var2, mobColor(var2));
         }

         for (String var5 : MobManager.bossIds()) {
            register(var0, Kind.BOSS, var5, bossColor(var5));
         }

         for (String var6 : structureEggIds()) {
            register(var0, Kind.STRUCTURE, var6, "#7a7466");
         }
      }
   }

   public static List<String> mobEggIds() {
      ArrayList var0 = new ArrayList();

      for (Mob.Kind var4 : Mob.Kind.values()) {
         if (var4 != Mob.Kind.HUSK_KING) {
            var0.add(var4.name().toLowerCase());
         }
      }

      return var0;
   }

   public static List<String> structureEggIds() {
      ArrayList var0 = new ArrayList<>(Arrays.asList(LANDMARK_KEYS));

      try {
         for (TemplateManager.Template var2 : TemplateManager.get().all()) {
            if (var2.builtin) {
               var0.add(var2.key);
            }
         }
      } catch (Throwable var3) {
      }

      return var0;
   }

   private static void register(ItemRegistry var0, Kind var1, String var2, String var3) {
      String var4 = "egg_" + var1.name().toLowerCase() + "_" + var2;

      String var5 = switch (var1) {
         case MOB -> var2.toUpperCase() + " SPAWN EGG";
         case BOSS -> var2.toUpperCase() + " BOSS EGG";
         case STRUCTURE -> var2.toUpperCase() + " BLUEPRINT EGG";
      };
      int var6 = nextId++;
      boolean var7 = var0.registerRuntime(
         new ItemRegistry.ItemDef(var6, var4, var5, ItemRegistry.Category.CONSUMABLE, 16, 0, null, null, null, null, var3, "#e8e6df")
      );
      if (var7) {
         Egg var8 = new Egg(var1, var2, var6);
         BY_ITEM.put(var6, var8);
         BY_KEY.put(var4, var8);
      }
   }

   public static Egg eggFor(int var0) {
      return BY_ITEM.get(var0);
   }

   public static Egg eggByKey(String var0) {
      return BY_KEY.get(var0 == null ? "" : var0.toLowerCase());
   }

   public static String eggKey(Kind var0, String var1) {
      return "egg_" + var0.name().toLowerCase() + "_" + var1;
   }

   public static int count() {
      return BY_ITEM.size();
   }

   static String mobColor(String var0) {
      return switch (var0) {
         case "husk" -> "#c9a86b";
         case "grazer" -> "#8fbf6f";
         case "cinder" -> "#e86520";
         case "stalker" -> "#5a5f66";
         case "gloom_stalker" -> "#3d4a55";
         case "iron_colossus" -> "#8a8f96";
         case "feral_automaton" -> "#b0653c";
         case "critter_45a1" -> "#d9c9a8";
         case "moss_stalker" -> "#6f8f4f";
         case "gloom_lurker" -> "#2e3a42";
         case "slag_hound" -> "#a3552e";
         case "kiln_warden" -> "#9c6b3f";
         case "valkor_iron_colossus", "valkor" -> "#c9a86b";
         case "ophir_abyssal_leviathan", "ophir" -> "#71c6d8";
         case "solis_zero_broken_relay", "solis_zero" -> "#ffd9a0";
         default -> "#9aa3ad";
      };
   }

   static String bossColor(String var0) {
      return mobColor(var0);
   }

   private EggRegistry() {
   }

   public static synchronized void resetForReload() {
      registered = false;
      BY_ITEM.clear();
      BY_KEY.clear();
   }

   public static final class Egg {
      public final Kind kind;
      public final String target;
      public final int itemId;

      Egg(Kind var1, String var2, int var3) {
         this.kind = var1;
         this.target = var2;
         this.itemId = var3;
      }
   }

   public static enum Kind {
      MOB,
      BOSS,
      STRUCTURE;
   }
}
