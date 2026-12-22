package bf.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Tools {
   public static final int BASE = 1000;
   private static final List<Tools.Def> ALL = new ArrayList<>();
   private static final List<Tools.Def> ALL_VIEW = Collections.unmodifiableList(ALL);

   private static void add(String var0, String var1, Tools.Kind var2, Tools.Tier var3, float var4, int var5) {
      ALL.add(new Tools.Def(1000 + ALL.size(), var0, var1, var2, var3, var4, var5));
   }

   private Tools() {
   }

   public static boolean isTool(int var0) {
      return var0 >= 1000 && var0 - 1000 < ALL.size();
   }

   public static Tools.Def def(int var0) {
      return isTool(var0) ? ALL.get(var0 - 1000) : null;
   }

   public static String name(int var0) {
      Tools.Def var1 = def(var0);
      return var1 != null ? var1.name : "?";
   }

   public static List<Tools.Def> all() {
      return ALL_VIEW;
   }

   public static float miningSpeed(int var0, int var1) {
      Tools.Def var2 = def(var0);
      if (var2 != null && var1 > 0) {
         String var3 = Blocks.category(var1);

         boolean var4 = switch (var2.kind) {
            case PICKAXE -> var3.equals("stone") || var3.equals("ore");
            case AXE -> var3.equals("wood");
            case SHOVEL -> var3.equals("natural");
            case SWORD -> false;
            case CHISEL -> false;
            default -> false;
         };
         return var4 ? var2.speed : 1.0F;
      } else {
         return 1.0F;
      }
   }

   public static int attackBonus(int var0) {
      Tools.Def var1 = def(var0);
      return var1 != null ? var1.attack : 0;
   }

   public static int idOfKey(String var0) {
      String var1 = var0.toLowerCase();

      for (Tools.Def var3 : ALL) {
         if (var3.key.equals(var1)) {
            return var3.id;
         }
      }

      if (var1.endsWith("pickaxe") || var1.endsWith("axe") || var1.endsWith("shovel") || var1.endsWith("sword")) {
         for (Tools.Def var6 : ALL) {
            if (var6.key.equals("stone_" + var1)) {
               return var6.id;
            }
         }

         for (Tools.Def var7 : ALL) {
            if (var7.key.endsWith(var1)) {
               return var7.id;
            }
         }
      }

      return -1;
   }

   static {
      add("wooden_pickaxe", "Salvaged Seam Pick", Tools.Kind.PICKAXE, Tools.Tier.WOOD, 2.0F, 2);
      add("wooden_axe", "Salvaged Trench Axe", Tools.Kind.AXE, Tools.Tier.WOOD, 2.0F, 3);
      add("wooden_shovel", "Salvaged Drift Spade", Tools.Kind.SHOVEL, Tools.Tier.WOOD, 2.0F, 2);
      add("wooden_sword", "Salvaged Cleaver", Tools.Kind.SWORD, Tools.Tier.WOOD, 1.0F, 5);
      add("stone_pickaxe", "Basalt Seam Pick", Tools.Kind.PICKAXE, Tools.Tier.STONE, 4.0F, 3);
      add("stone_axe", "Basalt Trench Axe", Tools.Kind.AXE, Tools.Tier.STONE, 4.0F, 4);
      add("stone_shovel", "Basalt Drift Spade", Tools.Kind.SHOVEL, Tools.Tier.STONE, 4.0F, 2);
      add("stone_sword", "Forged Basalt Blade", Tools.Kind.SWORD, Tools.Tier.STONE, 1.0F, 6);
      add("iron_pickaxe", "Riveted Seam Pick", Tools.Kind.PICKAXE, Tools.Tier.IRON, 6.0F, 4);
      add("iron_axe", "Riveted Trench Axe", Tools.Kind.AXE, Tools.Tier.IRON, 6.0F, 5);
      add("iron_shovel", "Riveted Drift Spade", Tools.Kind.SHOVEL, Tools.Tier.IRON, 6.0F, 3);
      add("iron_sword", "Riveted Iron Falchion", Tools.Kind.SWORD, Tools.Tier.IRON, 1.0F, 7);
      add("diamond_pickaxe", "Resonance Seam Pick", Tools.Kind.PICKAXE, Tools.Tier.DIAMOND, 9.0F, 5);
      add("diamond_axe", "Resonance Trench Axe", Tools.Kind.AXE, Tools.Tier.DIAMOND, 9.0F, 6);
      add("diamond_shovel", "Resonance Drift Spade", Tools.Kind.SHOVEL, Tools.Tier.DIAMOND, 9.0F, 4);
      add("diamond_sword", "Vanguard Resonance Lance", Tools.Kind.SWORD, Tools.Tier.DIAMOND, 1.0F, 8);
      add("copper_pickaxe", "Brass-Arc Seam Pick", Tools.Kind.PICKAXE, Tools.Tier.COPPER, 5.0F, 3);
      add("copper_axe", "Brass-Arc Trench Axe", Tools.Kind.AXE, Tools.Tier.COPPER, 5.0F, 4);
      add("copper_shovel", "Brass-Arc Drift Spade", Tools.Kind.SHOVEL, Tools.Tier.COPPER, 5.0F, 2);
      add("copper_sword", "Brass-Arc Cutter", Tools.Kind.SWORD, Tools.Tier.COPPER, 1.0F, 6);
      add("reshape_chisel", "Reshape Chisel", Tools.Kind.CHISEL, Tools.Tier.IRON, 1.0F, 2);
   }

   public static final class Def {
      public final int id;
      public final String key;
      public final String name;
      public final Tools.Kind kind;
      public final Tools.Tier tier;
      public final float speed;
      public final int attack;
      public int layer = -1;

      Def(int var1, String var2, String var3, Tools.Kind var4, Tools.Tier var5, float var6, int var7) {
         this.id = var1;
         this.key = var2;
         this.name = var3;
         this.kind = var4;
         this.tier = var5;
         this.speed = var6;
         this.attack = var7;
      }
   }

   public static enum Kind {
      PICKAXE,
      AXE,
      SHOVEL,
      SWORD,
      CHISEL,
      NONE;
   }

   public static enum Tier {
      WOOD,
      STONE,
      COPPER,
      IRON,
      DIAMOND;
   }
}
