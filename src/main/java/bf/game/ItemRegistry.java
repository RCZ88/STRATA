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
import java.util.Map.Entry;

public final class ItemRegistry {
   public static final int ITEM_BASE = 1100;
   private static volatile ItemRegistry instance;
   private final Map<String, Integer> idsByKey = new HashMap<>();
   private final Map<Integer, ItemRegistry.ItemDef> defs = new HashMap<>();
   private final List<ItemRegistry.ItemDef> explicit = new ArrayList<>();
   private final Map<String, Integer> toolDurability = new HashMap<>();

   public static ItemRegistry get() {
      if (instance == null) {
         synchronized (ItemRegistry.class) {
            if (instance == null) {
               load();
            }
         }
      }

      return instance;
   }

   public static void load() {
      ItemRegistry var0 = new ItemRegistry();
      String var1 = null;

      try {
         Path var2 = Path.of("items.json");
         if (Files.exists(var2)) {
            var1 = Files.readString(var2);
         } else {
            try (InputStream var3 = ItemRegistry.class.getResourceAsStream("/items.json")) {
               if (var3 != null) {
                  var1 = new String(var3.readAllBytes(), StandardCharsets.UTF_8);
               }
            }
         }
      } catch (Exception var14) {
      }

      if (var1 != null) {
         try {
            var0.parse(var1);
         } catch (Exception var11) {
            System.err.println("[items] items.json parse failed, defaults only: " + var11);
         }
      }

      instance = var0;

      try {
         EggRegistry.resetForReload();
      } catch (Throwable var10) {
      }

      try {
         ArmorRegistry.resetForReload();
      } catch (Throwable var9) {
      }

      try {
         EggRegistry.registerEggs();
      } catch (Throwable var8) {
         System.err.println("[items] egg registration failed: " + var8);
      }

      try {
         ArmorRegistry.registerArmor();
      } catch (Throwable var7) {
         System.err.println("[items] armor registration failed: " + var7);
      }

      try {
         var0.registerStrataWeapons();
      } catch (Throwable var6) {
         System.err.println("[items] weapon registration failed: " + var6);
      }
   }

   private void registerStrataWeapons() {
      WeaponMk.ensureLoaded();
      int var1 = 5000;

      for (WeaponMk.Def var3 : WeaponMk.all()) {
         Integer var4 = this.idsByKey.get(var3.key);
         if (var4 != null) {
            var3.itemId = var4;
         } else {
            while (this.defs.containsKey(var1)) {
               var1++;
            }

            ItemRegistry.Weapon var5 = new ItemRegistry.Weapon(var3.damage, var3.poiseDamage, var3.staminaCost, var3.reach, var3.critRate, var3.critDmg);
            ItemRegistry.ItemDef var6 = new ItemRegistry.ItemDef(
               var1, var3.key, var3.name, ItemRegistry.Category.WEAPON, 1, var3.maxDurability, var5, null, null, null, var3.paintBase, var3.paintAccent
            );
            this.defs.put(var6.id, var6);
            this.idsByKey.put(var6.key, var6.id);
            this.explicit.add(var6);
            var3.itemId = var6.id;
            var1++;
         }
      }
   }

   private void parse(String var1) {
      JsonObject var2 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);
      JsonArray var3 = var2.getAsJsonArray("items");
      int var4 = 1100;

      for (JsonElement var6 : var3) {
         JsonObject var7 = var6.getAsJsonObject();
         String var8 = var7.get("key").getAsString();
         String var9 = var7.has("name") ? var7.get("name").getAsString() : var8;
         ItemRegistry.Category var10 = ItemRegistry.Category.valueOf(var7.has("category") ? var7.get("category").getAsString() : "MATERIAL");
         int var11 = var7.has("stack") ? var7.get("stack").getAsInt() : (var10 != ItemRegistry.Category.TOOL && var10 != ItemRegistry.Category.WEAPON ? 64 : 1);
         int var12 = var7.has("maxDurability") ? var7.get("maxDurability").getAsInt() : 0;
         ItemRegistry.Weapon var13 = null;
         if (var7.has("weapon") && var7.get("weapon").isJsonObject()) {
            JsonObject var14 = var7.getAsJsonObject("weapon");
            var13 = new ItemRegistry.Weapon(
               var14.get("damage").getAsFloat(),
               var14.get("poiseDamage").getAsFloat(),
               var14.get("staminaCost").getAsFloat(),
               var14.has("reach") ? var14.get("reach").getAsFloat() : 3.4F,
               var14.has("critRate") ? var14.get("critRate").getAsFloat() : 0.05F,
               var14.has("critDmg") ? var14.get("critDmg").getAsFloat() : 0.5F
            );
         }

         ItemRegistry.Potion var22 = null;
         if (var7.has("potion") && var7.get("potion").isJsonObject()) {
            JsonObject var15 = var7.getAsJsonObject("potion");
            var22 = new ItemRegistry.Potion(
               var15.get("heal").getAsFloat(),
               var15.has("stamina") ? var15.get("stamina").getAsFloat() : 0.0F,
               var15.get("potency").getAsFloat(),
               var15.has("durationSeconds") ? (int)(var15.get("durationSeconds").getAsFloat() * 20.0F) : 0
            );
         }

         ItemRegistry.Capacitor var23 = null;
         if (var7.has("capacitor") && var7.get("capacitor").isJsonObject()) {
            JsonObject var16 = var7.getAsJsonObject("capacitor");
            var23 = new ItemRegistry.Capacitor(
               Combat.Element.valueOf(var16.get("element").getAsString().toUpperCase()), var16.has("share") ? var16.get("share").getAsFloat() : 0.3F
            );
         }

         String var24 = var7.has("relic") && var7.get("relic").isJsonPrimitive() ? var7.get("relic").getAsString() : null;
         String var17 = var7.has("paintBase") ? var7.get("paintBase").getAsString() : "#8a8a8a";
         String var18 = var7.has("paintAccent") ? var7.get("paintAccent").getAsString() : "#5a5a5a";
         if (var7.has("toolDurability") && var7.get("toolDurability").isJsonObject()) {
            JsonObject var19 = var7.getAsJsonObject("toolDurability");

            for (Entry var21 : var19.entrySet()) {
               this.toolDurability.put((String)var21.getKey(), ((JsonElement)var21.getValue()).getAsInt());
            }
         }

         int var25 = Tools.idOfKey(var8);
         int var26 = var25 > 0 ? var25 : var4++;
         if (var25 > 0 && var12 > 0) {
            this.toolDurability.put(var8, var12);
         }

         ItemRegistry.ItemDef var27 = new ItemRegistry.ItemDef(var26, var8, var9, var10, var11, var12, var13, var22, var23, var24, var17, var18);
         this.defs.put(var26, var27);
         this.idsByKey.put(var8, var26);
         if (var25 <= 0) {
            this.explicit.add(var27);
         }
      }
   }

   public boolean registerRuntime(ItemRegistry.ItemDef var1) {
      if (this.idsByKey.containsKey(var1.key)) {
         return false;
      } else {
         this.defs.put(var1.id, var1);
         this.idsByKey.put(var1.key, var1.id);
         this.explicit.add(var1);
         return true;
      }
   }

   public int resolve(String var1) {
      String var2 = var1.toLowerCase();
      Integer var3 = this.idsByKey.get(var2);
      if (var3 != null) {
         return var3;
      } else {
         int var4 = Tools.idOfKey(var2);
         return var4 > 0 ? var4 : BlockRegistry.get().id(var2);
      }
   }

   public String key(int var1) {
      if (var1 <= 0) {
         return "";
      } else {
         ItemRegistry.ItemDef var2 = this.defs.get(var1);
         if (var2 != null) {
            return var2.key;
         } else if (var1 >= 1000) {
            Tools.Def var3 = Tools.def(var1);
            return var3 != null ? var3.key : "";
         } else {
            return Blocks.key(var1);
         }
      }
   }

   public String name(int var1) {
      if (var1 <= 0) {
         return "Hand";
      } else if (var1 >= 1000) {
         ItemRegistry.ItemDef var2 = this.defs.get(var1);
         return var2 != null ? var2.name : Tools.name(var1);
      } else {
         return Blocks.name(var1);
      }
   }

   public ItemRegistry.Category category(int var1) {
      if (var1 <= 0) {
         return ItemRegistry.Category.BLOCK;
      } else if (var1 >= 1000) {
         ItemRegistry.ItemDef var2 = this.defs.get(var1);
         if (var2 != null) {
            return var2.category;
         } else {
            Tools.Def var3 = Tools.def(var1);
            if (var3 != null) {
               return var3.kind == Tools.Kind.SWORD ? ItemRegistry.Category.WEAPON : ItemRegistry.Category.TOOL;
            } else {
               return ItemRegistry.Category.MATERIAL;
            }
         }
      } else {
         return ItemRegistry.Category.BLOCK;
      }
   }

   public static int maxStack(int var0) {
      if (var0 <= 0) {
         return 0;
      } else if (var0 >= 1000) {
         ItemRegistry.ItemDef var1 = get().defs.get(var0);
         return var1 != null ? var1.maxStack : 1;
      } else {
         return 64;
      }
   }

   public static int maxDurability(int var0) {
      if (var0 < 1000) {
         return 0;
      } else {
         ItemRegistry.ItemDef var1 = get().defs.get(var0);
         if (var1 != null && var1.maxDurability > 0) {
            return var1.maxDurability;
         } else {
            Tools.Def var2 = Tools.def(var0);
            if (var2 == null) {
               return 0;
            } else {
               Integer var3 = get().toolDurability.get(var2.key);
               if (var3 != null) {
                  return var3;
               } else {
                  return switch (var2.tier) {
                     case WOOD -> 60;
                     case STONE -> 130;
                     case COPPER -> 180;
                     case IRON -> 250;
                     case DIAMOND -> 800;
                  };
               }
            }
         }
      }
   }

   public static ItemRegistry.Weapon weapon(int var0) {
      ItemRegistry.ItemDef var1 = get().defs.get(var0);
      if (var1 != null && var1.weapon != null) {
         return var1.weapon;
      } else {
         if (var0 >= 1000) {
            Tools.Def var2 = Tools.def(var0);
            if (var2 != null && var2.kind == Tools.Kind.SWORD) {
               float var3 = (float)(3 + var2.attack);
               return new ItemRegistry.Weapon(var3, var3 * 2.2F, 10.0F, 3.4F, 0.05F, 0.5F);
            }
         }

         return null;
      }
   }

   public static ItemRegistry.Capacitor capacitor(int var0) {
      ItemRegistry.ItemDef var1 = get().defs.get(var0);
      return var1 != null ? var1.capacitor : null;
   }

   public static String relic(int var0) {
      ItemRegistry.ItemDef var1 = get().defs.get(var0);
      return var1 != null ? var1.relic : null;
   }

   public static float meleeDamage(int var0) {
      ItemRegistry.Weapon var1 = weapon(var0);
      if (var1 != null) {
         return var1.damage;
      } else {
         Tools.Def var2 = Tools.def(var0);
         return var2 != null ? 2.0F + (float)var2.attack * 0.5F : 1.5F;
      }
   }

   public static float poiseDamage(int var0) {
      ItemRegistry.Weapon var1 = weapon(var0);
      return var1 != null ? var1.poiseDamage : meleeDamage(var0) * 1.2F;
   }

   public List<ItemRegistry.ItemDef> explicitItems() {
      return this.explicit;
   }

   public ItemRegistry.ItemDef def(int var1) {
      return this.defs.get(var1);
   }

   public List<Integer> catalog() {
      ArrayList var1 = new ArrayList();

      for (int var2 = 1; var2 < Blocks.COUNT; var2++) {
         var1.add(var2);
      }

      for (Tools.Def var3 : Tools.all()) {
         var1.add(var3.id);
      }

      for (ItemRegistry.ItemDef var6 : this.explicit) {
         var1.add(var6.id);
      }

      return var1;
   }

   public static final class Capacitor {
      public final Combat.Element element;
      public final float share;

      Capacitor(Combat.Element var1, float var2) {
         this.element = var1;
         this.share = var2;
      }
   }

   public static enum Category {
      BLOCK,
      TOOL,
      WEAPON,
      MATERIAL,
      CORE,
      ARCHIVE,
      CONSUMABLE,
      /** R25 (R24 W-D, handoff §10): the eco-harvest family - the flora/tree
       * drop outputs (timber, resins, spore gels, mineral shards). */
      ECO_HARVEST;
   }

   public static final class ItemDef {
      public final int id;
      public final String key;
      public final String name;
      public final ItemRegistry.Category category;
      public final int maxStack;
      public final int maxDurability;
      public final ItemRegistry.Weapon weapon;
      public final ItemRegistry.Potion potion;
      public final ItemRegistry.Capacitor capacitor;
      public final String relic;
      public final String paintBase;
      public final String paintAccent;
      public int layer = -1;

      ItemDef(
         int var1,
         String var2,
         String var3,
         ItemRegistry.Category var4,
         int var5,
         int var6,
         ItemRegistry.Weapon var7,
         ItemRegistry.Potion var8,
         ItemRegistry.Capacitor var9,
         String var10,
         String var11,
         String var12
      ) {
         this.id = var1;
         this.key = var2;
         this.name = var3;
         this.category = var4;
         this.maxStack = var5;
         this.maxDurability = var6;
         this.weapon = var7;
         this.potion = var8;
         this.capacitor = var9;
         this.relic = var10;
         this.paintBase = var11;
         this.paintAccent = var12;
      }
   }

   public static final class Potion {
      public final float heal;
      public final float stamina;
      public final float potency;
      public final int durationTicks;

      Potion(float var1, float var2, float var3, int var4) {
         this.heal = var1;
         this.stamina = var2;
         this.potency = var3;
         this.durationTicks = var4;
      }
   }

   public static final class Weapon {
      public final float damage;
      public final float poiseDamage;
      public final float staminaCost;
      public final float reach;
      public final float critRate;
      public final float critDmg;

      Weapon(float var1, float var2, float var3, float var4, float var5, float var6) {
         this.damage = var1;
         this.poiseDamage = var2;
         this.staminaCost = var3;
         this.reach = var4;
         this.critRate = var5;
         this.critDmg = var6;
      }
   }
}
