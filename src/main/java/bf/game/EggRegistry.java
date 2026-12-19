package bf.game;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.world.TemplateManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class EggRegistry {
   private static final Map<Integer, EggRegistry.Egg> BY_ITEM = new HashMap<>();
   private static final Map<String, EggRegistry.Egg> BY_KEY = new HashMap<>();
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
   /** v6.0 EGGS: bone-cream accent every unlisted kind keeps (historical
    * paintAccent - do not regress unrelated eggs). */
   private static final String DEFAULT_ACCENT = "#e8e6df";
   /** v6.0 EGGS: third signature color for three-color eggs, keyed by TARGET
    * id (mob kind / boss id) - bramble_sentinel is the moss-and-bark egg with
    * the glowing hv_arc_amber eye. Unlisted -> null -> the egg glyph's
    * speckle dots fall back to paintAccent. */
   private static final Map<String, String> EGG_SPOT = Map.of("bramble_sentinel", "#ffb830");

   public static synchronized void registerEggs() {
      if (!registered) {
         registered = true;
         ItemRegistry var0 = ItemRegistry.get();

         for (String var2 : mobEggIds()) {
            register(var0, EggRegistry.Kind.MOB, var2, mobColor(var2), mobAccent(var2));
         }

         for (String var5 : MobManager.bossIds()) {
            register(var0, EggRegistry.Kind.BOSS, var5, bossColor(var5), bossAccent(var5));
         }

         for (String var6 : structureEggIds()) {
            register(var0, EggRegistry.Kind.STRUCTURE, var6, "#7a7466", DEFAULT_ACCENT);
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

   private static void register(ItemRegistry var0, EggRegistry.Kind var1, String var2, String var3, String var5) {
      String var4 = "egg_" + var1.name().toLowerCase() + "_" + var2;

      String var6 = switch (var1) {
         case MOB -> var2.toUpperCase() + " SPAWN EGG";
         case BOSS -> var2.toUpperCase() + " BOSS EGG";
         case STRUCTURE -> var2.toUpperCase() + " BLUEPRINT EGG";
      };
      int var7 = nextId++;
      boolean var8 = var0.registerRuntime(
         new ItemRegistry.ItemDef(var7, var4, var6, ItemRegistry.Category.CONSUMABLE, 16, 0, null, null, null, null, var3, var5)
      );
      if (var8) {
         EggRegistry.Egg var9 = new EggRegistry.Egg(var1, var2, var7);
         BY_ITEM.put(var7, var9);
         BY_KEY.put(var4, var9);
      }
   }

   public static EggRegistry.Egg eggFor(int var0) {
      return BY_ITEM.get(var0);
   }

   public static EggRegistry.Egg eggByKey(String var0) {
      return BY_KEY.get(var0 == null ? "" : var0.toLowerCase());
   }

   public static String eggKey(EggRegistry.Kind var0, String var1) {
      return "egg_" + var0.name().toLowerCase() + "_" + var1;
   }

   public static int count() {
      return BY_ITEM.size();
   }

   static String mobColor(String var0) {
      return switch (var0) {
         // v6.0 EGGS: body colors follow the DesignBridge 12-LUT law. Kinds that
         // already read well keep their authored hex (no regression).
         case "husk" -> "#c9a86b";
         case "grazer" -> "#8fbf6f";
         case "cinder" -> "#e86520";
         case "stalker" -> "#5a5f66";
         case "gloom_stalker" -> "#301e40";            // gloom_violet
         case "iron_colossus" -> "#8a8f96";
         case "feral_automaton" -> "#b0653c";
         case "critter_45a1" -> "#d9c9a8";
         case "moss_stalker" -> "#3f602f";             // overgrown_moss
         case "gloom_lurker" -> "#301e40";              // gloom_violet
         case "slag_hound" -> "#ff6a1a";                // thermal_slag_orange
         case "weld_hound" -> "#2f3338";                // titanium_silver
         case "kiln_warden" -> "#9c6b3f";                // kept - reads well
         case "wildlife_cinder_beetle" -> "#22252a";    // soot_basalt_steel shell
         case "rusted_scuttler" -> "#4e7d70";            // oxidized_copper rust
         case "conduit_eel" -> "#32e6ff";               // abyssal_teal current
         case "pressure_crab" -> "#2f3338";              // titanium pressure hull
         case "prism_wraith" -> "#301e40";               // gloom_violet wraith
         case "loom_knight" -> "#6b5436";                // cedar_heartwood loom frame
         case "moss_stag" -> "#3f602f";                  // overgrown_moss coat
         case "lantern_ray" -> "#32e6ff";                // abyssal_teal glider
         case "cloud_glider" -> "#eae6df";               // lumen_white vapor
         case "npc" -> "#8c8982";                         // cast_concrete_brut
         case "furnace_foreman_k9" -> "#2f3338";         // titanium_silver
         case "bathysphere_warden" -> "#4e7d70";         // oxidized_copper verdigris
         case "twin_relay_wardens", "twin_relay_warden" -> "#301e40"; // gloom_violet rig (Mob.Kind is singular)
         case "valkor", "valkor_boss", "valkor_iron_colossus" -> "#22252a"; // soot_basalt_steel
         case "ophir", "ophir_leviathan", "ophir_abyssal_leviathan" -> "#32e6ff"; // abyssal_teal body
         case "solis_zero", "solis_zero_broken_relay" -> "#eae6df"; // lumen_white ceramic
         case "bramble_sentinel" -> "#3f602f";           // overgrown_moss body
         default -> "#9aa3ad";
      };
   }

   /** v6.0 EGGS: per-kind speckle/trim accent (the egg glyph's dots). LUT law;
   * unlisted kinds keep the historical bone-cream so their eggs do not
   * regress. */
   static String mobAccent(String var0) {
      return switch (var0) {
         case "critter_45a1" -> "#22252a";               // soot speckles on pale shell
         case "gloom_stalker" -> "#8c8982";              // concrete glints
         case "gloom_lurker" -> "#4e7d70";               // oxidized patina
         case "moss_stalker" -> "#8c8982";               // stone claws
         case "slag_hound" -> "#22252a";                 // soot crust
         case "weld_hound" -> "#ffb830";                // hv_arc_amber welding arc
         case "kiln_warden" -> "#ff6a1a";                // thermal firebox
         case "wildlife_cinder_beetle" -> "#ffb830";     // hv_arc_amber ember glow (orange #ff6a1a is Valkor's molten signature)
         case "rusted_scuttler" -> "#c79a4b";            // brass fittings
         case "conduit_eel" -> "#22252a";                // soot insulation
         case "pressure_crab" -> "#32e6ff";              // abyssal_teal glass dome (orange #ff6a1a is the foreman's furnace glow)
         case "prism_wraith" -> "#32e6ff";               // prismatic glass
         case "loom_knight" -> "#c79a4b";                // brushed_brass hinges
         case "moss_stag" -> "#6b5436";                  // cedar antlers
         case "lantern_ray" -> "#ffb830";                // lantern amber
         case "cloud_glider" -> "#2f3338";               // titanium frame
         case "npc" -> "#c79a4b";                          // brushed_brass badge
         case "furnace_foreman_k9" -> "#ff6a1a";         // furnace glow
         case "bathysphere_warden" -> "#32e6ff";         // abyssal glass
         case "twin_relay_wardens", "twin_relay_warden" -> "#ffb830"; // relay amber (Mob.Kind is singular)
         case "valkor", "valkor_boss", "valkor_iron_colossus" -> "#ff6a1a"; // molten core
         case "ophir", "ophir_leviathan", "ophir_abyssal_leviathan" -> "#c79a4b"; // brass trim
         case "solis_zero", "solis_zero_broken_relay" -> "#32e6ff"; // prismatic glass
         case "bramble_sentinel" -> "#6b5436";           // cedar bark hide
         default -> DEFAULT_ACCENT;
      };
   }

   static String bossColor(String var0) {
      return mobColor(var0);
   }

   static String bossAccent(String var0) {
      return mobAccent(var0);
   }

   /** v6.0 EGGS: the egg's third signature color, looked up by EGG ITEM key
    * ("egg_mob_x" / "egg_boss_x" / "egg_structure_x" -> target id) or raw
    * target id. null = no signature -> the glyph falls back to paintAccent. */
   public static String spotColorFor(String var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = var0.toLowerCase();
         if (var1.startsWith("egg_mob_")) {
            return EGG_SPOT.get(var1.substring(8));
         } else if (var1.startsWith("egg_boss_")) {
            return EGG_SPOT.get(var1.substring(9));
         } else {
            return var1.startsWith("egg_structure_") ? EGG_SPOT.get(var1.substring(14)) : EGG_SPOT.get(var1);
         }
      }
   }

   /** v6.0: the full registered egg universe, sorted for stable validator
    * reports. AssetValidator's egg-icon coverage rule iterates this. */
   public static List<String> eggKeys() {
      ArrayList<String> var0 = new ArrayList<>(BY_KEY.keySet());
      Collections.sort(var0);
      return var0;
   }

   private EggRegistry() {
   }

   public static synchronized void resetForReload() {
      registered = false;
      BY_ITEM.clear();
      BY_KEY.clear();
   }

   public static final class Egg {
      public final EggRegistry.Kind kind;
      public final String target;
      public final int itemId;

      Egg(EggRegistry.Kind var1, String var2, int var3) {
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
