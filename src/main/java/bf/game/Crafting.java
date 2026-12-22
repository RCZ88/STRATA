package bf.game;

import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class Crafting {
   private static List<Crafting.Recipe> recipes = new ArrayList<>();
   private static int unlockedEra = 0;
   private static volatile Crafting.EraListener eraListener;

   public static void load() {
      ArrayList var0 = new ArrayList();

      try {
         Path var2 = Path.of("recipes.json");
         String var1;
         if (Files.exists(var2)) {
            var1 = Files.readString(var2);
         } else {
            try (InputStream var3 = Crafting.class.getResourceAsStream("/recipes.json")) {
               if (var3 == null) {
                  throw new IllegalStateException("recipes.json not found");
               }

               var1 = new String(var3.readAllBytes(), StandardCharsets.UTF_8);
            }
         }

         JsonObject var24 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);

         for (JsonElement var6 : var24.getAsJsonArray("recipes")) {
            JsonObject var7 = var6.getAsJsonObject();
            String var8 = var7.get("out").getAsString();
            int var9 = ItemRegistry.get().resolve(var8);
            if (var9 <= 0) {
               System.err.println("[recipes] unknown output key: " + var8 + " - skipped");
            } else {
               int var10 = var7.has("count") ? var7.get("count").getAsInt() : 1;
               String var11 = var7.has("tag") ? var7.get("tag").getAsString() : "basics";
               Crafting.Station var12 = var7.has("station") && "workbench".equalsIgnoreCase(var7.get("station").getAsString())
                  ? Crafting.Station.WORKBENCH
                  : Crafting.Station.DRAWER;
               int var13 = var7.has("era") ? var7.get("era").getAsInt() : 0;
               String var14 = var7.has("desc") ? var7.get("desc").getAsString() : "";
               Crafting.Recipe var15 = new Crafting.Recipe(var8, var9, var10, var11, var12, var13, var14);
               boolean var16 = true;
               JsonObject var17 = var7.getAsJsonObject("in");
               Iterator var18 = var17.entrySet().iterator();

               while (true) {
                  if (var18.hasNext()) {
                     Entry var19 = (Entry)var18.next();
                     int var20 = ItemRegistry.get().resolve((String)var19.getKey());
                     if (var20 > 0) {
                        var15.inputs.put(var20, ((JsonElement)var19.getValue()).getAsInt());
                        continue;
                     }

                     var16 = false;
                     System.err.println("[recipes] unknown input key: " + (String)var19.getKey());
                  }

                  if (var16 && !var15.inputs.isEmpty()) {
                     var0.add(var15);
                  }
                  break;
               }
            }
         }
      } catch (Exception var23) {
         System.err.println("[recipes] recipes.json load failed: " + var23);
      }

      recipes = var0;
   }

   public static List<Crafting.Recipe> all() {
      return recipes;
   }

   public static int count() {
      return recipes.size();
   }

   public static void setUnlockedEra(int var0) {
      if (var0 > unlockedEra) {
         unlockedEra = Math.min(3, var0);
         Crafting.EraListener var1 = eraListener;
         if (var1 != null) {
            var1.onEraUnlocked(unlockedEra);
         }
      }
   }

   public static int unlockedEra() {
      return unlockedEra;
   }

   public static void setEraListener(Crafting.EraListener var0) {
      eraListener = var0;
   }

   public static void refreshEra(WorldStateLedger var0) {
      if (var0 != null) {
         if (var0.getBool("recipe.unlocked.era3_hv_10kv")) {
            setUnlockedEra(3);
         } else if (var0.getBool("recipe.unlocked.era2_grid")) {
            setUnlockedEra(2);
         } else if (var0.getBool("recipe.unlocked.era1_12v_24v")) {
            setUnlockedEra(1);
         }
      }
   }

   public static boolean eraUnlocked(Crafting.Recipe var0) {
      return var0.era <= 0 || var0.era <= unlockedEra;
   }

   public static String eraLabel(Crafting.Recipe var0) {
      return switch (var0.era) {
         case 1 -> "ERA 1 - POWER THE SUBSTATION SHRINE";
         case 2 -> "ERA 2 - RESTORE THE TURBINE HALL";
         case 3 -> "ERA 3 - HV LINE (AFTER VALKOR)";
         // v6: era 0 = ungated schematic - an honest label instead of 'null'
         default -> "OPEN ACCESS - NO MILESTONE NEEDED";
      };
   }

   public static boolean canCraft(PlayerInventory var0, Crafting.Recipe var1) {
      for (Entry var3 : var1.inputs.entrySet()) {
         if (var0.countOf((Integer)var3.getKey()) < (Integer)var3.getValue()) {
            return false;
         }
      }

      return true;
   }

   public static boolean canCraftAt(PlayerInventory var0, Crafting.Recipe var1, boolean var2) {
      if (!eraUnlocked(var1)) {
         return false;
      } else {
         return var1.station == Crafting.Station.WORKBENCH && !var2 ? false : canCraft(var0, var1);
      }
   }

   public static String lockedReason(PlayerInventory var0, Crafting.Recipe var1, boolean var2) {
      if (!eraUnlocked(var1)) {
         return "LOCKED - " + eraLabel(var1);
      } else if (var1.station == Crafting.Station.WORKBENCH && !var2) {
         return "NEEDS A WORKBENCH NEARBY";
      } else {
         return !canCraft(var0, var1) ? "MISSING INGREDIENTS" : null;
      }
   }

   public static boolean craft(PlayerInventory var0, Crafting.Recipe var1) {
      if (!canCraft(var0, var1)) {
         return false;
      } else {
         List var2 = var0.snapshot();

         for (Entry var4 : var1.inputs.entrySet()) {
            var0.consume((Integer)var4.getKey(), (Integer)var4.getValue());
         }

         int var5 = var0.add(var1.outId, var1.outCount);
         if (var5 > 0) {
            var0.restore(var2);
            return false;
         } else {
            return true;
         }
      }
   }

   public interface EraListener {
      void onEraUnlocked(int var1);
   }

   public static final class Recipe {
      public final int outId;
      public final int outCount;
      public final Map<Integer, Integer> inputs = new LinkedHashMap<>();
      public final String outKey;
      public final String tag;
      public final Crafting.Station station;
      public final int era;
      public final String desc;

      Recipe(String var1, int var2, int var3, String var4, Crafting.Station var5, int var6, String var7) {
         this.outKey = var1;
         this.outId = var2;
         this.outCount = var3;
         this.tag = var4;
         this.station = var5;
         this.era = var6;
         this.desc = var7;
      }
   }

   public static enum Station {
      DRAWER,
      WORKBENCH;
   }
}
