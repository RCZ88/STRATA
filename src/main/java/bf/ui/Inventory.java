package bf.ui;

import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.game.Crafting;
import bf.game.GameState;
import bf.game.ItemRegistry;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.game.Tools;
import bf.gfx.Hud;
import bf.gfx.ItemIcons;
import bf.gfx.Ui2D;
import bf.world.World;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class Inventory {
   public boolean open;
   private final Hud hud;
   private boolean survivalMode = true;
   private String search = "";
   private int category = 0;
   private int scroll = 0;
   private int hoverId = -1;
   private String recipeSearch = "";
   private int recipeCat = 0;
   private int recipeScroll = 0;
   private boolean craftableOnly = false;
   private List<Crafting.Recipe> shownRecipes = List.of();
   private boolean benchNear = false;
   private int recipeHover = -1;
   private double mx;
   private double my;
   private int w;
   private int h;
   private List<Integer> shown = List.of();
   private static final String[] CATS = new String[]{
      "all",
      "tools",
      "weapons",
      "machine",
      "natural",
      "stone",
      "wood",
      "built",
      "decor",
      "flora",
      "light",
      "ore",
      "liquid",
      "metal",
      "glass",
      "structure",
      "architectural",
      "industrial",
      "archive"
   };
   private static final String[] RECIPE_CATS = new String[]{"all", "basics", "tools", "light", "grid", "machines", "special"};
   private final Map<Integer, Integer> catCounts = new HashMap<>();
   private ItemStack cursor = new ItemStack();
   private static final float PANEL_W = 620.0F;
   private static final float PANEL_H = 420.0F;
   private static final float CELL = 38.0F;
   private static final float COLS = 12.0F;
   private static final float MAX_ROWS = 7.0F;
   private static final float TAB_W = 62.0F;
   private static final float TAB_H = 18.0F;
   private static final float PAD = 12.0F;
   private static final float S_W = 640.0F;
   private static final float S_H = 432.0F;
   private static final float S_CELL = 32.0F;
   private static final float S_COLS = 9.0F;
   private static final float ROW_H = 34.0F;
   private static final float ROW_GAP = 4.0F;
   private PlayerInventory state_inventory;

   private Inventory.Grid grid(int var1, int var2) {
      float var3 = (float)var1 / 2.0F - 310.0F;
      float var4 = (float)var2 / 2.0F - 210.0F;
      return new Inventory.Grid(var3, var4, var3 + 160.0F, var4 + 34.0F);
   }

   private Inventory.Grid sgrid(int var1, int var2) {
      float var3 = (float)var1 / 2.0F - 320.0F;
      float var4 = (float)var2 / 2.0F - 216.0F;
      // v5.8: grid shifted down - a WEAPON RACK strip now lives above it.
      return new Inventory.Grid(var3, var4, var3 + 16.0F, var4 + 88.0F);
   }

   /** v5.8 WEAPON RACK geometry (survival inventory). */
   private Inventory.Grid weaponRack(Inventory.Grid var0) {
      return new Inventory.Grid(var0.px + 16.0F, var0.py + 34.0F, var0.px + 16.0F, var0.py + 34.0F);
   }

   private int rackCellAt(Inventory.Grid var0, double var1, double var3) {
      if (var3 >= (double)var0.py && var3 <= (double)(var0.py + 44.0F) && var1 >= (double)(var0.px + 16.0F)) {
         int var5 = (int)((var1 - (double)(var0.px + 16.0F)) / 46.0);
         return var5 >= 0 && var5 < 8 ? var5 : -1;
      } else {
         return -1;
      }
   }

   private static int drawerX(Inventory.Grid var0) {
      return (int)(var0.gx + 306.0F + 14.0F);
   }

   private static float drawerWidth(Inventory.Grid var0) {
      return var0.px + 640.0F - (float)drawerX(var0) - 14.0F;
   }

   private static float drawerTop(Inventory.Grid var0) {
      return var0.py + 58.0F;
   }

   public Inventory(Hud var1) {
      this.hud = var1;
   }

   public void toggle(Player var1) {
      this.open = !this.open;
      this.survivalMode = var1 == null || var1.isSurvival();
      if (!this.open) {
         this.search = "";
         this.cursor.itemId = 0;
         this.cursor.count = 0;
      }
   }

   public boolean searchActive() {
      return this.survivalMode ? !this.recipeSearch.isEmpty() : !this.search.isEmpty();
   }

   public void type(int var1) {
      if (this.survivalMode) {
         if (var1 == 8) {
            if (!this.recipeSearch.isEmpty()) {
               this.recipeSearch = this.recipeSearch.substring(0, this.recipeSearch.length() - 1);
            }
         } else if (var1 >= 32 && var1 < 127) {
            this.recipeSearch = this.recipeSearch + Character.toUpperCase((char)var1);
         }

         this.recipeScroll = 0;
         this.updateRecipes();
      } else {
         if (var1 == 8) {
            if (!this.search.isEmpty()) {
               this.search = this.search.substring(0, this.search.length() - 1);
            }
         } else if (var1 >= 32 && var1 < 127) {
            this.search = this.search + Character.toUpperCase((char)var1);
         }

         this.scroll = 0;
      }
   }

   public void mouseMove(double var1, double var3, int var5, int var6) {
      this.mx = var1;
      this.my = var3;
      this.w = var5;
      this.h = var6;
      this.updateHover();
   }

   public void scroll(double var1) {
      if (this.survivalMode) {
         this.recipeScroll = Math.max(0, this.recipeScroll + (int)(-var1));
         this.updateRecipes();
      } else {
         this.scroll = Math.max(0, this.scroll + (int)(-var1));
         this.updateShown();
      }

      this.updateHover();
   }

   private int cellAt(Inventory.Grid var1, double var2, double var4) {
      int var6 = this.scroll * 12;
      byte var7 = 84;

      for (int var8 = var6; var8 < this.shown.size() && var8 - var6 < var7; var8++) {
         int var9 = (var8 - var6) % 12;
         int var10 = (var8 - var6) / 12;
         float var11 = var1.gx + (float)var9 * 38.0F;
         float var12 = var1.gy + (float)var10 * 38.0F;
         if (var2 >= (double)var11 && var2 <= (double)(var11 + 38.0F - 2.0F) && var4 >= (double)var12 && var4 <= (double)(var12 + 38.0F - 2.0F)) {
            return var8;
         }
      }

      return -1;
   }

   public void click(double var1, double var3, int var5, int var6, boolean var7, int var8, GameState var9, Player var10) {
      this.w = var5;
      this.h = var6;
      this.mx = var1;
      this.my = var3;
      if (this.survivalMode) {
         this.clickSurvival(var1, var3, var5, var6, var7, var8, var9, var10);
      } else {
         Inventory.Grid var11 = this.grid(var5, var6);

         for (int var12 = 0; var12 < CATS.length; var12++) {
            float var13 = var11.px + 12.0F + (float)(var12 % 2) * 68.0F;
            float var14 = var11.py + 34.0F + (float)(var12 / 2) * 22.0F;
            if (var1 >= (double)var13 && var1 <= (double)(var13 + 62.0F) && var3 >= (double)var14 && var3 <= (double)(var14 + 18.0F)) {
               this.category = var12;
               this.scroll = 0;
               this.updateShown();
               return;
            }
         }

         this.updateShown();
         int var19 = this.cellAt(var11, var1, var3);
         if (var19 >= 0) {
            int var20 = this.shown.get(var19);
            if (var7 && var8 == 0) {
               int var22 = this.firstOpenSlot(var9);
               if (var22 >= 0) {
                  var9.inventory.setHotbar(var22, var20, maxStack(var20));
               } else {
                  var9.toast("Hotbar full");
               }
            } else {
               this.cursor.itemId = var20;
               this.cursor.count = maxStack(var20);
               this.cursor.durability = 0;
               this.cursor.maxDurability = 0;
            }
         } else {
            int var21 = this.creativeHotbarAt(var11, var1, var3);
            if (var21 >= 0) {
               if (!this.cursor.isEmpty()) {
                  ItemStack var23 = var9.inventory.get(var21);
                  if (var23.isEmpty()) {
                     var23.set(this.cursor.itemId, this.cursor.count);
                     var23.maxDurability = this.cursor.maxDurability;
                     var23.durability = this.cursor.durability;
                     this.cursor.itemId = 0;
                     this.cursor.count = 0;
                  } else if (var23.itemId == this.cursor.itemId) {
                     int var15 = var23.add(this.cursor.count);
                     this.cursor.count = var15;
                     if (var15 <= 0) {
                        this.cursor.itemId = 0;
                     }
                  } else {
                     int var25 = this.cursor.itemId;
                     int var16 = this.cursor.count;
                     int var17 = this.cursor.maxDurability;
                     int var18 = this.cursor.durability;
                     this.cursor.set(var23.itemId, var23.count);
                     this.cursor.maxDurability = var23.maxDurability;
                     this.cursor.durability = var23.durability;
                     var23.set(var25, var16);
                     var23.maxDurability = var17;
                     var23.durability = var18;
                  }
               } else if (!var9.inventory.get(var21).isEmpty()) {
                  ItemStack var24 = var9.inventory.get(var21);
                  this.cursor.set(var24.itemId, var24.count);
                  this.cursor.maxDurability = var24.maxDurability;
                  this.cursor.durability = var24.durability;
                  var9.inventory.clearSlot(var21);
               }
            } else if (!this.cursor.isEmpty()) {
               this.cursor.itemId = 0;
               this.cursor.count = 0;
            }
         }
      }
   }

   private int creativeHotbarAt(Inventory.Grid var1, double var2, double var4) {
      for (int var6 = 0; var6 < 9; var6++) {
         float var7 = var1.gx + (float)var6 * 40.0F;
         float var8 = var1.py + 420.0F - 90.0F;
         if (var2 >= (double)var7 && var2 <= (double)(var7 + 38.0F - 2.0F) && var4 >= (double)var8 && var4 <= (double)(var8 + 38.0F - 2.0F)) {
            return var6;
         }
      }

      return -1;
   }

   private static int maxStack(int var0) {
      ItemRegistry.ItemDef var1 = ItemRegistry.get().def(var0);
      return var1 != null ? var1.maxStack : 64;
   }

   private int firstOpenSlot(GameState var1) {
      for (int var2 = 0; var2 < 9; var2++) {
         if (var1.inventory.get(var2).isEmpty()) {
            return var2;
         }
      }

      return -1;
   }

   public void hoverKey(int var1, GameState var2) {
      if (this.survivalMode) {
         Inventory.Grid var3 = this.sgrid(this.w, this.h);
         int var4 = this.survivalSlotAt(var3, this.mx, this.my);
         if (var4 >= 0) {
            var2.inventory.swap(var4, var1 - 1);
         }
      }
   }

   private int survivalSlotAt(Inventory.Grid var1, double var2, double var4) {
      // S6: 4 pack rows (slots 9..44) + the hotbar row 4 (slots 0..8)
      for (int var6 = 0; var6 < 5; var6++) {
         for (int var7 = 0; var7 < 9; var7++) {
            float var8 = var1.gx + (float)var7 * 34.0F;
            float var9 = var1.gy + (float)var6 * 34.0F;
            if (var2 >= (double)var8 && var2 <= (double)(var8 + 32.0F) && var4 >= (double)var9 && var4 <= (double)(var9 + 32.0F)) {
               return var6 == 4 ? var7 : 9 + var6 * 9 + var7;
            }
         }
      }

      return -1;
   }

   public static double[] survivalSlotCenter(int var0, int var1, int var2) {
      float var3 = (float)var0 / 2.0F - 320.0F;
      float var4 = (float)var1 / 2.0F - 216.0F;
      float var5 = var3 + 16.0F;
      float var6 = var4 + 88.0F;
      int var7;
      int var8;
      if (var2 < 9) {
         var7 = 4; // S6: the hotbar moved to grid row 4 (4 pack rows above it)
         var8 = var2;
      } else {
         var7 = (var2 - 9) / 9;
         var8 = (var2 - 9) % 9;
      }

      return new double[]{(double)(var5 + (float)var8 * 34.0F) + 16.0, (double)(var6 + (float)var7 * 34.0F) + 16.0};
   }

   public static double[] creativeHotbarSlotCenter(int var0, int var1, int var2) {
      float var3 = (float)var0 / 2.0F - 310.0F;
      float var4 = (float)var1 / 2.0F - 210.0F;
      float var5 = var3 + 160.0F;
      return new double[]{(double)(var5 + (float)var2 * 40.0F) + 18.0, (double)(var4 + 420.0F - 90.0F) + 18.0};
   }

   public static double[] catalogCellCenter(int var0, int var1, int var2) {
      float var3 = (float)var0 / 2.0F - 310.0F;
      float var4 = (float)var1 / 2.0F - 210.0F;
      float var5 = var3 + 160.0F;
      float var6 = var4 + 34.0F;
      byte var7 = 0;
      int var8 = var2 - var7;
      int var9 = var8 % 12;
      int var10 = var8 / 12;
      return new double[]{(double)(var5 + (float)var9 * 38.0F) + 19.0 - 1.0, (double)(var6 + (float)var10 * 38.0F) + 19.0 - 1.0};
   }

   public boolean cursorHolds(int var1, int var2) {
      return this.cursor.itemId == var1 && this.cursor.count == var2;
   }

   public boolean cursorEmptyForTest() {
      return this.cursor.isEmpty();
   }

   public int cursorCountForTest() {
      return this.cursor.count;
   }

   public static boolean outsideSurvivalPanel(int var0, int var1, double var2, double var4) {
      float var6 = (float)var0 / 2.0F - 320.0F;
      float var7 = (float)var1 / 2.0F - 216.0F;
      return var2 < (double)var6 || var2 > (double)(var6 + 640.0F) || var4 < (double)var7 || var4 > (double)(var7 + 432.0F);
   }

   private boolean nearWorkbench(Player var1) {
      if (var1 == null) {
         return false;
      } else {
         World var2 = var1.world();
         if (var2 == null) {
            return false;
         } else {
            int var3 = (int)Math.floor(var1.x);
            int var4 = (int)Math.floor(var1.y);
            int var5 = (int)Math.floor(var1.z);

            for (int var6 = -2; var6 <= 2; var6++) {
               for (int var7 = -4; var7 <= 4; var7++) {
                  for (int var8 = -4; var8 <= 4; var8++) {
                     if (var2.getBlock(var3 + var8, var4 + var6, var5 + var7) == 108) {
                        return true;
                     }
                  }
               }
            }

            return false;
         }
      }
   }

   private void clickSurvival(double var1, double var3, int var5, int var6, boolean var7, int var8, GameState var9, Player var10) {
      Inventory.Grid var11 = this.sgrid(var5, var6);
      PlayerInventory var12 = var9.inventory;
      // v5.8 WEAPON RACK click: swap the clicked weapon with the selected
      // hotbar slot - one click to arm a weapon.
      int var14r = this.rackCellAt(var11, var1, var3);
      if (var14r >= 0) {
         int var15r = 0;
         int var16r = -1;

         for (int var17r = 0; var17r < PlayerInventory.SIZE && var15r <= var14r; var17r++) {
            ItemStack var18r = var12.get(var17r);
            if (var18r != null && !var18r.isEmpty() && ItemRegistry.get().category(var18r.itemId) == ItemRegistry.Category.WEAPON) {
               if (var15r == var14r) {
                  var16r = var17r;
                  break;
               }

               var15r++;
            }
         }

         if (var16r >= 0 && var16r != var9.slot) {
            ItemStack var19r = var12.get(var16r);
            ItemStack var20r = var12.get(var9.slot);
            var12.slots[var9.slot] = var19r;
            var12.slots[var16r] = var20r;
            var9.toast("Equipped " + ItemRegistry.get().name(var19r.itemId));
         }

         return;
      }

      int var13 = this.survivalSlotAt(var11, var1, var3);
      if (var13 < 0) {
         this.updateRecipes();
         float var14 = (float)drawerX(var11);
         float var15 = drawerWidth(var11);
         float var16 = var11.py + 40.0F;
         float var17 = 14.0F;
         float var18 = var15 / (float)RECIPE_CATS.length;
         if (var3 >= (double)var16 && var3 <= (double)(var16 + var17) && var1 >= (double)var14 && var1 <= (double)(var14 + var15)) {
            int var32 = (int)((var1 - (double)var14) / (double)var18);
            if (var32 >= 0 && var32 < RECIPE_CATS.length) {
               this.recipeCat = var32;
               this.recipeScroll = 0;
               this.updateRecipes();
               var9.toast("Recipes: " + RECIPE_CATS[this.recipeCat].toUpperCase());
            }
         } else {
            float var19 = var11.py + 432.0F - 26.0F;
            if (var3 >= (double)var19 && var3 <= (double)(var19 + 16.0F) && var1 >= (double)var14 && var1 <= (double)(var14 + 118.0F)) {
               this.craftableOnly = !this.craftableOnly;
               this.recipeScroll = 0;
               this.updateRecipes();
            } else {
               int var20 = this.drawerRows(var11);
               int var21 = (int)((var3 - (double)drawerTop(var11)) / 38.0);
               if (var21 >= 0 && var21 < var20) {
                  int var22 = this.recipeScroll + var21;
                  if (var22 < this.shownRecipes.size()) {
                     Crafting.Recipe var23 = this.shownRecipes.get(var22);
                     String var24 = Crafting.lockedReason(var12, var23, this.benchNear);
                     if (var24 == null) {
                        if (Crafting.craft(var12, var23)) {
                           var9.toast("Crafted " + ItemRegistry.get().name(var23.outId) + (var23.outCount > 1 ? " x" + var23.outCount : ""));
                        } else {
                           var9.toast("INVENTORY FULL - clear space to craft " + ItemRegistry.get().name(var23.outId));
                        }
                     } else {
                        var9.toast(var24 + "  (" + ItemRegistry.get().name(var23.outId) + ")");
                     }

                     this.updateRecipes();
                     return;
                  }
               }

               if (!this.cursor.isEmpty()) {
                  int var33 = var12.add(this.cursor.itemId, this.cursor.count);
                  this.cursor.itemId = 0;
                  this.cursor.count = 0;
                  if (var33 > 0) {
                     var9.toast("Inventory full");
                  }
               }
            }
         }
      } else if (var7 && var8 == 0) {
         var12.quickMove(var13);
      } else if (var8 == 2) {
         if (this.cursor.isEmpty()) {
            ItemStack var25 = var12.splitHalf(var13);
            if (var25 != null) {
               this.cursor.itemId = var25.itemId;
               this.cursor.count = var25.count;
               this.cursor.maxDurability = var25.maxDurability;
               this.cursor.durability = var25.durability;
            }
         } else {
            var12.placeOne(var13, this.cursor);
         }
      } else {
         ItemStack var26 = var12.get(var13);
         if (this.cursor.isEmpty()) {
            if (!var26.isEmpty()) {
               this.cursor.set(var26.itemId, var26.count);
               this.cursor.maxDurability = var26.maxDurability;
               this.cursor.durability = var26.durability;
               var12.clearSlot(var13);
            }
         } else if (var26.isEmpty()) {
            var12.get(var13).set(this.cursor.itemId, this.cursor.count);
            var12.get(var13).maxDurability = this.cursor.maxDurability;
            var12.get(var13).durability = this.cursor.durability;
            this.cursor.itemId = 0;
            this.cursor.count = 0;
         } else if (var26.itemId == this.cursor.itemId && var26.maxStack() > 1) {
            int var28 = var26.add(this.cursor.count);
            this.cursor.count = var28;
            if (var28 <= 0) {
               this.cursor.itemId = 0;
            }
         } else {
            int var27 = this.cursor.itemId;
            int var29 = this.cursor.count;
            int var30 = this.cursor.maxDurability;
            int var31 = this.cursor.durability;
            this.cursor.set(var26.itemId, var26.count);
            this.cursor.maxDurability = var26.maxDurability;
            this.cursor.durability = var26.durability;
            var26.set(var27, var29);
            var26.maxDurability = var30;
            var26.durability = var31;
         }
      }
   }

   private int drawerRows(Inventory.Grid var1) {
      return Math.max(1, (int)((var1.py + 432.0F - 30.0F - drawerTop(var1)) / 38.0F));
   }

   private void updateRecipes() {
      ArrayList var1 = new ArrayList();
      String var2 = RECIPE_CATS[Math.max(0, this.recipeCat) % RECIPE_CATS.length];
      String var3 = this.recipeSearch.trim().toUpperCase();

      for (Crafting.Recipe var5 : Crafting.all()) {
         if ((var2.equals("all") || var5.tag.equals(var2)) && (!this.craftableOnly || Crafting.canCraftAt(this.state_inventory, var5, this.benchNear))) {
            if (!var3.isEmpty()) {
               String var6 = ItemRegistry.get().name(var5.outId).toUpperCase();
               if (!var6.contains(var3) && !var5.outKey.toUpperCase().contains(var3) && (var5.desc == null || !var5.desc.toUpperCase().contains(var3))) {
                  continue;
               }
            }

            var1.add(var5);
         }
      }

      this.shownRecipes = var1;
      int var7 = Math.max(0, this.shownRecipes.size() - this.drawerRows(this.sgrid(this.w, this.h)));
      if (this.recipeScroll > var7) {
         this.recipeScroll = var7;
      }
   }

   private void updateShown() {
      ArrayList var1 = new ArrayList();
      String var2 = CATS[Math.max(0, this.category) % CATS.length];
      if (var2.equals("tools")) {
         for (Tools.Def var4 : Tools.all()) {
            if (this.search.isEmpty() || var4.name.toUpperCase().contains(this.search) || var4.key.toUpperCase().contains(this.search)) {
               var1.add(var4.id);
            }
         }
      } else if (var2.equals("weapons")) {
         // v5.8 WEAPON SECTION: weapons had NO category of their own - they only
         // ever appeared mixed into the "all" tab. Every sword/tool-weapon and
         // all 10 STRATA weapons (weapons.json, Category.WEAPON) list here now.
         for (Tools.Def var4 : Tools.all()) {
            if (var4.kind == Tools.Kind.SWORD && (this.search.isEmpty() || var4.name.toUpperCase().contains(this.search) || var4.key.toUpperCase().contains(this.search))) {
               var1.add(var4.id);
            }
         }

         for (ItemRegistry.ItemDef var11 : ItemRegistry.get().explicitItems()) {
            if (ItemRegistry.get().category(var11.id) == ItemRegistry.Category.WEAPON
               && (this.search.isEmpty() || var11.name.toUpperCase().contains(this.search) || var11.key.toUpperCase().contains(this.search))) {
               var1.add(var11.id);
            }
         }
      } else {
         for (BlockRegistry.Def var9 : BlockRegistry.get().all()) {
            if (var9.id != 0
               && (this.category == 0 || var9.category().equals(var2))
               && (this.search.isEmpty() || var9.name().toUpperCase().contains(this.search) || var9.key.toUpperCase().contains(this.search))) {
               var1.add(var9.id);
            }
         }

         if (this.category == 0) {
            for (Tools.Def var10 : Tools.all()) {
               if (this.search.isEmpty() || var10.name.toUpperCase().contains(this.search) || var10.key.toUpperCase().contains(this.search)) {
                  var1.add(var10.id);
               }
            }

            for (ItemRegistry.ItemDef var11 : ItemRegistry.get().explicitItems()) {
               if (this.search.isEmpty() || var11.name.toUpperCase().contains(this.search) || var11.key.toUpperCase().contains(this.search)) {
                  var1.add(var11.id);
               }
            }
         }
      }

      this.shown = var1;
      int var8 = Math.max(0, (this.shown.size() - 1) / 12 - 7 + 1);
      if (this.scroll > var8) {
         this.scroll = var8;
      }
   }

   private void updateHover() {
      this.hoverId = -1;
      this.recipeHover = -1;
      if (this.open) {
         if (this.survivalMode) {
            this.updateRecipes();
            Inventory.Grid var1 = this.sgrid(this.w, this.h);
            if (this.survivalSlotAt(var1, this.mx, this.my) < 0) {
               float var2 = drawerTop(var1);
               int var3 = (int)((this.my - (double)var2) / 38.0);
               if (var3 >= 0
                  && var3 < this.drawerRows(var1)
                  && this.mx >= (double)drawerX(var1)
                  && this.mx <= (double)((float)drawerX(var1) + drawerWidth(var1))
                  && this.my >= (double)var2) {
                  int var4 = this.recipeScroll + var3;
                  if (var4 < this.shownRecipes.size()) {
                     this.recipeHover = var4;
                  }
               }
            }
         } else {
            Inventory.Grid var5 = this.grid(this.w, this.h);
            int var6 = this.cellAt(var5, this.mx, this.my);
            if (var6 >= 0) {
               this.hoverId = this.shown.get(var6);
            }
         }
      }
   }

   public void render(int var1, int var2, GameState var3, Player var4) {
      this.state_inventory = var3.inventory;
      if (this.survivalMode) {
         this.renderSurvival(var1, var2, var3, var4);
      } else {
         this.renderCreative(var1, var2, var3);
      }
   }

   private void renderCreative(int var1, int var2, GameState var3) {
      this.updateShown();
      Inventory.Grid var4 = this.grid(var1, var2);
      Hud var5 = this.hud;
      var5.ui.begin(var1, var2);
      float var6 = Math.max(1.2F, (float)var2 / 620.0F);
      var5.ui.plate(var4.px, var4.py, 620.0F, 420.0F, 7.0F);
      var5.ui.text(var4.px + 12.0F, var4.py + 10.0F, "BLOCK & TOOL CATALOG", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var6);
      var5.ui.rect(var4.px + 12.0F, var4.py + 24.0F, 130.0F, 1.0F, Ui2D.BRASS[0] * 0.6F, Ui2D.BRASS[1] * 0.6F, Ui2D.BRASS[2] * 0.6F, 0.8F);
      var5.ui.text(var4.px + 620.0F - 210.0F, var4.py + 10.0F, "SEARCH: ", Ui2D.BRASS[0], Ui2D.BRASS[1], Ui2D.BRASS[2], 1.0F, var6);
      var5.ui.text(var4.px + 620.0F - 210.0F + 48.0F * var6, var4.py + 10.0F, this.search + "_", Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 1.0F, var6);

      for (int var7 = 0; var7 < CATS.length; var7++) {
         float var8 = var4.px + 12.0F + (float)(var7 % 2) * 68.0F;
         float var9 = var4.py + 34.0F + (float)(var7 / 2) * 22.0F;
         boolean var10 = var7 == this.category;
         var5.ui.plate(var8, var9, 62.0F, 18.0F, 3.0F);
         if (var10) {
            var5.ui.voltageRail(var8 + 2.0F, var9 + 3.0F, 12.0F);
         }

         var5.ui
            .text(
               var8 + 6.0F,
               var9 + 5.0F,
               CATS[var7].toUpperCase(),
               var10 ? 1.0F : 0.58F,
               var10 ? 1.0F : 0.6F,
               var10 ? 1.0F : 0.66F,
               var10 ? 1.0F : 0.8F,
               var6 * 0.9F
            );
      }

      int var19 = this.scroll * 12;
      byte var20 = 84;
      int var21 = 0;

      for (int var22 = var19; var22 < this.shown.size() && var22 - var19 < var20; var22++) {
         int var11 = this.shown.get(var22);
         int var12 = var21 % 12;
         int var13 = var21 / 12;
         float var14 = var4.gx + (float)var12 * 38.0F;
         float var15 = var4.gy + (float)var13 * 38.0F;
         var5.ui.rect(var14, var15, 36.0F, 36.0F, 0.085F, 0.095F, 0.115F, 0.92F);
         var5.ui.rect(var14, var15, 36.0F, 1.0F, 0.18F, 0.19F, 0.22F, 0.9F);
         var5.ui.rect(var14, var15, 1.0F, 36.0F, 0.15F, 0.16F, 0.19F, 0.85F);
         if (var11 >= 1000) {
            Tools.Def var16 = Tools.def(var11);
            ItemRegistry.ItemDef var17 = ItemRegistry.get().def(var11);
            int var18 = var16 != null ? var16.layer : (var17 != null ? var17.layer : -1);
            ItemIcons.draw(var5.ui, var14 + 1.0F, var15, 33.0F, var11, -1, -1, var18);
         } else {
            BlockRegistry.Def var31 = BlockRegistry.get().def(var11);
            ItemIcons.draw(var5.ui, var14 + 1.0F, var15, 33.0F, var11, var31.layerTop, var31.layerSide, -1);
         }

         var21++;
      }

      var5.ui
         .text(
            var4.px + 12.0F,
            var4.py + 420.0F - 34.0F,
            "CLICK = PICK UP STACK   SHIFT+CLICK = INSERT IN OPEN SLOT   WHEEL = SCROLL   ESC = CLOSE",
            0.85F,
            0.9F,
            1.0F,
            0.9F,
            var6
         );
      var5.ui.text(var4.px + 12.0F, var4.py + 420.0F - 52.0F, this.shown.size() + " ITEMS", 0.7F, 0.8F, 0.9F, 0.9F, var6);

      for (int var23 = 0; var23 < 9; var23++) {
         float var25 = var4.gx + (float)var23 * 40.0F;
         float var27 = var4.py + 420.0F - 90.0F;
         var5.ui.rect(var25, var27, 36.0F, 36.0F, 0.1F, 0.105F, 0.125F, 0.92F);
         var5.ui.rect(var25, var27, 36.0F, 1.0F, 0.19F, 0.2F, 0.23F, 0.9F);
         var5.ui.rect(var25, var27 + 38.0F - 3.0F, 36.0F, 1.0F, Ui2D.VOLTAGE[0] * 0.75F, Ui2D.VOLTAGE[1] * 0.75F, Ui2D.VOLTAGE[2] * 0.75F, 0.5F);
         this.drawStack(var5, var3.inventory.get(var23), var25, var27, 38.0F, var6);
      }

      if (!this.cursor.isEmpty()) {
         this.drawStack(var5, this.cursor, (float)this.mx - 19.0F, (float)this.my - 19.0F, 38.0F, var6);
      }

      this.updateHover();
      int var24 = -1;

      for (int var26 = 0; var26 < 9; var26++) {
         float var28 = var4.gx + (float)var26 * 40.0F;
         float var29 = var4.py + 420.0F - 90.0F;
         if (this.mx >= (double)var28 && this.mx <= (double)(var28 + 38.0F - 2.0F) && this.my >= (double)var29 && this.my <= (double)(var29 + 38.0F - 2.0F)) {
            ItemStack var30 = var3.inventory.get(var26);
            if (var30 != null && !var30.isEmpty()) {
               var24 = var30.itemId;
            }
         }
      }

      if (this.hoverId > 0) {
         this.renderStatCard(this.hoverId, var6);
      } else if (var24 > 0) {
         this.renderStatCard(var24, var6);
      }

      this.renderHudHotbarCard(var3, var6, var4.px, var4.py, 620.0F, 420.0F);
      var5.ui.end();
   }

   private void renderHudHotbarCard(GameState var1, float var2, float var3, float var4, float var5, float var6) {
      float var7 = 30.0F * Math.max(1.0F, (float)this.h / 540.0F);
      float var8 = var7 * 9.0F + 16.0F;
      float var9 = (float)this.w / 2.0F - var8 / 2.0F;
      float var10 = (float)this.h - var7 - 8.0F;
      if (!(this.mx >= (double)var3) || !(this.mx <= (double)(var3 + var5)) || !(this.my >= (double)var4) || !(this.my <= (double)(var4 + var6))) {
         for (int var11 = 0; var11 < 9; var11++) {
            float var12 = var9 + (float)var11 * (var7 + 2.0F);
            if (this.mx >= (double)var12 && this.mx <= (double)(var12 + var7) && this.my >= (double)var10 && this.my <= (double)(var10 + var7)) {
               ItemStack var13 = var1.inventory.get(var11);
               if (var13 != null && !var13.isEmpty()) {
                  this.renderStatCard(var13.itemId, var2);
               }

               return;
            }
         }
      }
   }

   private void renderStatCard(int var1, float var2) {
      ItemRegistry var3 = ItemRegistry.get();
      String var4 = var3.name(var1);
      ArrayList<String> var5 = new ArrayList();
      ItemRegistry.ItemDef var6 = var3.def(var1);
      ItemRegistry.Weapon var7 = ItemRegistry.weapon(var1);
      if (var7 != null) {
         var5.add(String.format("DMG %.1f   POISE %.0f   REACH %.1f", var7.damage, var7.poiseDamage, var7.reach));
         var5.add(String.format("CRIT %.0f%%   CRIT DMG +%.0f%%", var7.critRate * 100.0F, var7.critDmg * 100.0F));
         var5.add(String.format("STAMINA %.0f PER SWING", var7.staminaCost));
      }

      if (var6 != null && var6.potion != null) {
         ItemRegistry.Potion var8 = var6.potion;
         var5.add(String.format("HEAL +%.0f   STAMINA +%.0f", var8.heal, var8.stamina));
         var5.add(String.format("POTENCY %.0f%%   REGEN %.0fs", var8.potency * 100.0F, (float)var8.durationTicks / 20.0F));
      }

      if (var1 > 0 && var1 < bf.game.Blocks.COUNT) {
         BlockRegistry.Def var16 = BlockRegistry.get().def(var1);
         var5.add(String.format("HARDNESS %.1f   LIGHT %d", var16.hardness(), var16.light()));
         var5.add("MASS " + var16.mass() + "   CATEGORY " + var16.category().toUpperCase());
         if (var16.compressiveStrength() > 0.0F) {
            var5.add(String.format("SIGMA-C %.0f   SPAN %d BLOCKS", var16.compressiveStrength(), var16.maxHorizontalSupport()));
         }

         var5.add(var16.shapeLayers() != 1 ? "SHAPES: FULL CORE-12 KIT (NEEDS CHISEL)" : "SHAPES: CUBE ONLY");
         if ("machine".equals(var16.category())) {
            var5.add("GRID MACHINE - WIRE TO A GENERATOR");
         }
      } else if (var6 != null && var6.category == ItemRegistry.Category.TOOL) {
         int var15 = var6.maxDurability;
         if (var15 > 0) {
            var5.add("DURABILITY " + var15);
         }

         var5.add("STACK " + var6.maxStack);
      } else if (var6 != null) {
         var5.add("STACK " + var6.maxStack + "   " + var6.category);
      }

      float var17 = (float)(this.hud.ui.textWidth(var4, var2) + 16);

      for (String var10 : var5) {
         var17 = Math.max(var17, (float)(this.hud.ui.textWidth(var10, var2 * 0.72F) + 16));
      }

      float var18 = (float)this.mx + 10.0F;
      float var19 = (float)this.my - 8.0F;
      if (var18 + var17 > (float)(this.w - 8)) {
         var18 = (float)this.w - var17 - 8.0F;
      }

      float var11 = 24.0F + (float)(var5.size() * 13) * var2 * 0.8F;
      this.hud.ui.screenPanel(var18, var19, var17, var11);
      this.hud.ui.text(var18 + 8.0F, var19 + 8.0F, var4, Ui2D.CERAMIC[0], Ui2D.CERAMIC[1], Ui2D.CERAMIC[2], 1.0F, var2);
      float var12 = var19 + 24.0F;

      for (String var14 : var5) {
         this.hud.ui.text(var18 + 8.0F, var12, var14, Ui2D.CYAN[0] * 0.85F, Ui2D.CYAN[1] * 0.85F, Ui2D.CYAN[2] * 0.85F, 1.0F, var2 * 0.72F);
         var12 += 13.0F * var2 * 0.8F;
      }

      this.hud.ui.voltageRail(var18, var19 + 2.0F, 6.0F);
   }

   private void renderSurvival(int var1, int var2, GameState var3, Player var4) {
      Inventory.Grid var5 = this.sgrid(var1, var2);
      Hud var6 = this.hud;
      PlayerInventory var7 = var3.inventory;
      this.benchNear = this.nearWorkbench(var4);
      this.updateRecipes();
      var6.ui.begin(var1, var2);
      float var8 = Math.max(1.2F, (float)var2 / 640.0F);
      var6.ui.plate(var5.px, var5.py, 640.0F, 432.0F, 7.0F);
      var6.ui.text(var5.px + 16.0F, var5.py + 10.0F, "SURVIVAL INVENTORY", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var8);
      var6.ui.rect(var5.px + 16.0F, var5.py + 24.0F, 130.0F, 1.0F, Ui2D.BRASS[0] * 0.6F, Ui2D.BRASS[1] * 0.6F, Ui2D.BRASS[2] * 0.6F, 0.8F);
      var6.ui.text(var5.px + 16.0F, var5.py + 20.0F, "L-CLICK PICK/SWAP  R-CLICK SPLIT  SHIFT-CLICK QUICK-MOVE", 0.5F, 0.54F, 0.6F, 0.9F, var8 * 0.7F);

      // v5.8 WEAPON RACK: the dedicated weapon section the game was missing.
      // Every weapon in the inventory gets a large cell with its MK grade;
      // clicking a rack cell swings that weapon into the selected hotbar slot.
      var6.ui.text(var5.px + 16.0F, var5.py + 34.0F, "WEAPON RACK", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var8 * 0.85F);
      var6.ui.rect(var5.px + 16.0F, var5.py + 46.0F, 110.0F, 1.0F, Ui2D.BRASS[0] * 0.6F, Ui2D.BRASS[1] * 0.6F, Ui2D.BRASS[2] * 0.6F, 0.8F);
      var6.ui.text(var5.px + 132.0F, var5.py + 34.0F, "CLICK = EQUIP TO HOTBAR", 0.5F, 0.54F, 0.6F, 0.8F, var8 * 0.65F);
      int var45r = 0;

      for (int var46r = 0; var46r < PlayerInventory.SIZE && var45r < 8; var46r++) {
         ItemStack var47r = var7.get(var46r);
         if (var47r != null && !var47r.isEmpty() && ItemRegistry.get().category(var47r.itemId) == ItemRegistry.Category.WEAPON) {
            float var48r = var5.px + 16.0F + (float)var45r * 46.0F;
            boolean var49r = var46r == var3.slot;
            var6.ui.rect(var48r, var5.py + 52.0F, 44.0F, 34.0F, 0.085F, 0.095F, 0.115F, 0.92F);
            if (var49r) {
               var6.ui.rect(var48r, var5.py + 52.0F, 44.0F, 2.0F, Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 0.9F);
            }

            this.drawStack(var6, var47r, var48r + 1.0F, var5.py + 53.0F, 32.0F, var8);
            if (var47r.mk > 0) {
               var6.ui
                  .textC(
                     var48r + 22.0F,
                     var5.py + 82.0F,
                     "MK" + (var47r.mk + 1),
                     Ui2D.VOLTAGE[0],
                     Ui2D.VOLTAGE[1],
                     Ui2D.VOLTAGE[2],
                     0.95F,
                     var8 * 0.6F
                  );
            }

            var45r++;
         }
      }

      if (var45r == 0) {
         var6.ui.text(var5.px + 16.0F, var5.py + 60.0F, "NO WEAPONS - CRAFT A BLADE OR /GIVE ONE", 0.45F, 0.48F, 0.55F, 0.8F, var8 * 0.7F);
      }

      // v5.9.1 PHASE 3 LOADOUT PANEL: the 4 equipment slots with the paper
      // doll rig + live DR / poise / hazard totals (armor.json driven).
      var6.ui.text(var5.px + 16.0F, var5.py + 92.0F, "LOADOUT", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var8 * 0.85F);
      var6.ui.rect(var5.px + 16.0F, var5.py + 104.0F, 90.0F, 1.0F, Ui2D.BRASS[0] * 0.6F, Ui2D.BRASS[1] * 0.6F, Ui2D.BRASS[2] * 0.6F, 0.8F);
      String[] varSlotNames = new String[]{"HEAD", "CHEST", "LEGS", "FEET"};

      for (int varSlotI = 0; varSlotI < 4; varSlotI++) {
         float varSlotX = var5.px + 16.0F + (float)varSlotI * 78.0F;
         int varSlotItem = var4.equipment.slot(varSlotI);
         var6.ui.rect(varSlotX, var5.py + 110.0F, 74.0F, 40.0F, 0.085F, 0.095F, 0.115F, 0.92F);
         var6.ui.text(varSlotX + 4.0F, var5.py + 113.0F, varSlotNames[varSlotI], 0.5F, 0.54F, 0.6F, 0.9F, var8 * 0.62F);
         if (varSlotItem != 0) {
            bf.game.ArmorRegistry.Piece varSlotPiece = bf.game.ArmorRegistry.pieceFor(varSlotItem);
            if (varSlotPiece != null) {
               var6.ui.text(varSlotX + 4.0F, var5.py + 123.0F, varSlotPiece.set.toUpperCase().substring(0, Math.min(10, varSlotPiece.set.length())), 0.85F, 0.88F, 0.95F, 1.0F, var8 * 0.62F);
               var6.ui.text(varSlotX + 4.0F, var5.py + 134.0F, "MK" + varSlotPiece.mk + " DR" + Math.round(varSlotPiece.dr * 100.0F) + "%", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 0.95F, var8 * 0.62F);
            }
         } else {
            var6.ui.text(varSlotX + 4.0F, var5.py + 128.0F, "-", 0.4F, 0.44F, 0.5F, 0.8F, var8 * 0.7F);
         }
      }

      // ROUND 10: the paper doll itself. The v5.9.1 PaperDollRenderer existed
      // but was never wired to a panel - the LOADOUT slots were text-only
      // cards. The mannequin + every equipped armor mesh now draw beside the
      // stats, through the LIVE renderer bridge (same loaded model set).
      bf.gfx.DesignBridge varDollBridge = this.hud.designBridge();
      if (varDollBridge != null) {
         var6.ui.rect(var5.px + 546.0F, var5.py + 92.0F, 90.0F, 70.0F, 0.06F, 0.07F, 0.09F, 0.85F);
         bf.gfx.PaperDollRenderer.render(varDollBridge, var6.ui, var5.px + 591.0F, var5.py + 158.0F, 2.2F, var4.equipment);
         var6.ui.textC(var5.px + 591.0F, var5.py + 95.0F, "DOLL", 0.5F, 0.54F, 0.6F, 0.8F, var8 * 0.55F);
      }

      if (!var4.equipment.isEmpty()) {
         var6.ui.text(
            var5.px + 336.0F,
            var5.py + 110.0F,
            // R4 (W1 Task 3): Poise is a FLAT ADDITIVE attribute (points on the
            // 100-point bar), never a percentage - the legacy "%" here was the
            // last trailing-% poise in the tree (Screens.java went flat in 1.0.2).
            "TOTAL DR " + Math.round(var4.equipment.drTotal() * 100.0F) + "% (CAP 75)   POISE " + Math.round(var4.equipment.poiseResist() * 100.0F) + " PTS   SET " + (var4.equipment.dominantSet() == null ? "-" : var4.equipment.dominantSet().toUpperCase()),
            0.6F,
            0.65F,
            0.72F,
            0.95F,
            var8 * 0.62F
         );
         var6.ui.text(
            var5.px + 336.0F,
            var5.py + 122.0F,
            "THIN AIR " + Math.round(var4.equipment.hazardResist("thin_air") * 100.0F) + "%   PRESSURE " + Math.round(var4.equipment.hazardResist("pressure") * 100.0F) + "%   THERMAL " + Math.round(var4.equipment.hazardResist("thermal") * 100.0F) + "%",
            0.55F,
            0.6F,
            0.68F,
            0.9F,
            var8 * 0.62F
         );
         var6.ui.text(
            var5.px + 336.0F,
            var5.py + 134.0F,
            "R-CLICK AN ARMOR PIECE IN THE GRID TO EQUIP IT",
            0.45F,
            0.48F,
            0.55F,
            0.85F,
            var8 * 0.6F
         );
      }

      for (int var9 = 0; var9 < 5; var9++) {
         for (int var10 = 0; var10 < 9; var10++) {
            int var11 = var9 == 4 ? var10 : 9 + var9 * 9 + var10;
            float var12 = var5.gx + (float)var10 * 34.0F;
            float var13 = var5.gy + (float)var9 * 34.0F;
            boolean var14 = var9 == 4;
            var6.ui.rect(var12, var13, 32.0F, 32.0F, var14 ? 0.115F : 0.09F, var14 ? 0.12F : 0.095F, var14 ? 0.135F : 0.11F, 0.92F);
            var6.ui.rect(var12, var13, 32.0F, 1.0F, var14 ? 0.22F : 0.17F, var14 ? 0.23F : 0.18F, var14 ? 0.26F : 0.2F, 0.9F);
            if (var14) {
               var6.ui.rect(var12, var13 + 32.0F - 2.0F, 32.0F, 2.0F, Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 0.6F);
            }

            this.drawStack(var6, var7.get(var11), var12, var13, 32.0F, var8);
         }
      }

      int var40 = -1;

      for (int var41 = 0; var41 < 5 && var40 < 0; var41++) {
         for (int var44 = 0; var44 < 9; var44++) {
            float var46 = var5.gx + (float)var44 * 34.0F;
            float var48 = var5.gy + (float)var41 * 34.0F;
            if (this.mx >= (double)var46 && this.mx <= (double)(var46 + 32.0F) && this.my >= (double)var48 && this.my <= (double)(var48 + 32.0F)) {
               var40 = var41 == 4 ? var44 : 9 + var41 * 9 + var44;
               break;
            }
         }
      }

      if (var40 >= 0) {
         ItemStack var42 = var7.get(var40);
         if (var42 != null && !var42.isEmpty()) {
            this.renderStatCard(var42.itemId, var8);
         }
      }

      float var43 = (float)drawerX(var5);
      float var45 = drawerWidth(var5);
      var6.ui.text(var43, var5.py + 12.0F, "RECIPE BOOK", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var8);
      var6.ui.rect(var43, var5.py + 26.0F, 90.0F, 1.0F, Ui2D.BRASS[0] * 0.6F, Ui2D.BRASS[1] * 0.6F, Ui2D.BRASS[2] * 0.6F, 0.8F);
      if (!this.recipeSearch.isEmpty()) {
         var6.ui
            .text(
               var43 + var45 - (float)var6.ui.textWidth("FIND: " + this.recipeSearch + "_", var8 * 0.75F) - 4.0F,
               var5.py + 12.0F,
               "FIND: " + this.recipeSearch + "_",
               Ui2D.CYAN[0],
               Ui2D.CYAN[1],
               Ui2D.CYAN[2],
               1.0F,
               var8 * 0.75F
            );
      }

      float var47 = var5.py + 40.0F;
      float var49 = 14.0F;
      float var50 = var45 / (float)RECIPE_CATS.length;

      for (int var15 = 0; var15 < RECIPE_CATS.length; var15++) {
         float var16 = var43 + (float)var15 * var50;
         boolean var17 = var15 == this.recipeCat;
         var6.ui.rect(var16 + 1.0F, var47, var50 - 2.0F, var49, var17 ? 0.14F : 0.075F, var17 ? 0.145F : 0.075F, var17 ? 0.17F : 0.09F, 0.9F);
         if (var17) {
            var6.ui.voltageRail(var16 + 1.0F, var47 + 2.0F, var49 - 4.0F);
         }

         String var18 = RECIPE_CATS[var15].toUpperCase();
         float var19 = (float)var6.ui.textWidth(var18, var8 * 0.66F);
         var6.ui
            .text(
               var16 + (var50 - var19) / 2.0F,
               var47 + 3.0F,
               var18,
               var17 ? 1.0F : 0.6F,
               var17 ? 1.0F : 0.62F,
               var17 ? 1.0F : 0.68F,
               var17 ? 1.0F : 0.8F,
               var8 * 0.66F
            );
      }

      int var51 = this.drawerRows(var5);
      this.updateHover();
      int var52 = 0;

      for (int var53 = this.recipeScroll; var53 < this.shownRecipes.size() && var53 - this.recipeScroll < var51; var53++) {
         Crafting.Recipe var55 = this.shownRecipes.get(var53);
         float var58 = var43;
         float var20 = drawerTop(var5) + (float)var52 * 38.0F;
         var52++;
         boolean var21 = var53 == this.recipeHover;
         boolean var22 = Crafting.canCraft(var7, var55);
         boolean var23 = var55.station != Crafting.Station.WORKBENCH || this.benchNear;
         boolean var24 = Crafting.eraUnlocked(var55);
         boolean var25 = var22 && var23 && var24;
         if (var21) {
            var6.ui.rect(var43, var20, var45, 34.0F, 0.16F, 0.15F, 0.11F, 0.97F);
         }

         var6.ui
            .rect(var43, var20, var45, 34.0F, var25 ? 0.13F : 0.065F, var25 ? 0.135F : 0.065F, var25 ? 0.16F : 0.075F, var21 ? 0.75F : (var25 ? 0.96F : 0.6F));
         var6.ui.rect(var43, var20, var45, 1.0F, var25 ? 0.26F : 0.13F, var25 ? 0.27F : 0.13F, var25 ? 0.3F : 0.15F, var25 ? 0.95F : 0.7F);
         if (var25) {
            var6.ui.voltageRail(var43, var20 + 2.0F, 30.0F);
         }

         int var26 = var55.outId;
         if (var26 >= 1000) {
            Tools.Def var27 = Tools.def(var26);
            ItemRegistry.ItemDef var28 = ItemRegistry.get().def(var26);
            int var29 = var27 != null ? var27.layer : (var28 != null ? var28.layer : -1);
            ItemIcons.draw(var6.ui, var43 + 4.0F, var20 + 4.0F, 26.0F, var26, -1, -1, var29);
         } else {
            BlockRegistry.Def var60 = BlockRegistry.get().def(var26);
            ItemIcons.draw(var6.ui, var43 + 4.0F, var20 + 4.0F, 26.0F, var26, var60.layerTop, var60.layerSide, -1);
         }

         String var61 = ItemRegistry.get().name(var26) + (var55.outCount > 1 ? " x" + var55.outCount : "");
         float[] var62 = var25 ? Ui2D.CERAMIC : (var24 && var23 ? Ui2D.VOLTAGE : new float[]{0.62F, 0.64F, 0.7F});
         var6.ui.text(var43 + 34.0F + 6.0F, var20 + 4.0F, var61, var62[0], var62[1], var62[2], var25 ? 1.0F : 0.85F, var8 * 0.85F);
         float var63 = var43 + 34.0F + 6.0F;
         float var30 = var20 + 6.0F + 11.0F * var8 * 0.8F;
         float var31 = var43 + var45 - 8.0F;
         boolean var32 = true;

         for (Entry var34 : var55.inputs.entrySet()) {
            int var35 = var7.countOf((Integer)var34.getKey());
            int var36 = (Integer)var34.getValue();
            String var37 = (var32 ? "" : "  ") + var36 + "x " + ItemRegistry.get().name((Integer)var34.getKey()) + " (" + var35 + ")";
            float var38 = (float)var6.ui.textWidth(var37, var8 * 0.72F);
            if (!var32 && var63 + var38 > var31) {
               var63 = var58 + 34.0F + 6.0F;
               var30 += 10.0F * var8 * 0.8F;
               var37 = var36 + "x " + ItemRegistry.get().name((Integer)var34.getKey()) + " (" + var35 + ")";
               var38 = (float)var6.ui.textWidth(var37, var8 * 0.72F);
            }

            boolean var39 = var35 >= var36;
            var6.ui.text(var63, var30, var37, var39 ? 0.42F : 0.92F, var39 ? 0.82F : 0.34F, var39 ? 0.46F : 0.3F, var25 ? 1.0F : 0.9F, var8 * 0.72F);
            var63 += var38;
            var32 = false;
         }

         String var64 = !var24 ? Crafting.eraLabel(var55) : (!var23 ? "NEEDS WORKBENCH" : null);
         if (var64 != null) {
            float var65 = (float)var6.ui.textWidth(var64, var8 * 0.62F);
            var6.ui.text(var58 + var45 - var65 - 6.0F, var20 + 4.0F, var64, 0.85F, 0.62F, 0.3F, 0.9F, var8 * 0.62F);
         }
      }

      int var54 = Math.max(0, this.shownRecipes.size() - var51);
      if (var54 > 0) {
         String var56 = this.recipeScroll > 0 ? (this.recipeScroll < var54 ? "^ MORE ABOVE   MORE BELOW v" : "^ MORE ABOVE") : "MORE BELOW v";
         var6.ui
            .text(var43 + var45 - (float)var6.ui.textWidth(var56, var8 * 0.7F) - 4.0F, drawerTop(var5) - 5.0F, var56, 0.55F, 0.58F, 0.64F, 0.8F, var8 * 0.7F);
      }

      float var57 = var5.py + 432.0F - 26.0F;
      var6.ui.toggleSwitch(var43, var57 + 2.0F, 12.0F, 12.0F, this.craftableOnly);
      var6.ui
         .text(
            var43 + 16.0F,
            var57 + 3.0F,
            "CRAFTABLE ONLY",
            this.craftableOnly ? 0.9F : 0.55F,
            this.craftableOnly ? 0.72F : 0.58F,
            this.craftableOnly ? 0.35F : 0.64F,
            0.9F,
            var8 * 0.66F
         );
      String var59 = this.shownRecipes.size() + " RECIPES" + (Crafting.unlockedEra() > 0 ? "   ERA " + Crafting.unlockedEra() : "");
      var6.ui.text(var43 + 118.0F, var57 + 3.0F, var59, 0.55F, 0.6F, 0.66F, 0.8F, var8 * 0.66F);
      var6.ui.text(var43, var5.py + 432.0F - 12.0F, "TYPE = SEARCH   CLICK = CRAFT   WHEEL = SCROLL   ESC = CLOSE", 0.5F, 0.54F, 0.6F, 0.85F, var8 * 0.62F);
      if (this.recipeHover >= 0 && this.recipeHover < this.shownRecipes.size() && this.survivalSlotAt(var5, this.mx, this.my) < 0) {
         this.renderRecipeCard(this.shownRecipes.get(this.recipeHover), var7, var8);
      }

      if (!this.cursor.isEmpty()) {
         this.drawStack(var6, this.cursor, (float)this.mx - 16.0F, (float)this.my - 16.0F, 32.0F, var8);
      }

      this.renderHudHotbarCard(var3, var8, var5.px, var5.py, 640.0F, 432.0F);
      var6.ui.end();
   }

   private void renderRecipeCard(Crafting.Recipe var1, PlayerInventory var2, float var3) {
      Hud var4 = this.hud;
      ArrayList<String[]> var5 = new ArrayList();
      if (var1.desc != null && !var1.desc.isEmpty()) {
         var5.add(new String[]{var1.desc, "cyan"});
      }

      for (Entry var7 : var1.inputs.entrySet()) {
         int var8 = var2.countOf((Integer)var7.getKey());
         int var9 = (Integer)var7.getValue();
         String[] var10 = new String[]{var9 + "x " + ItemRegistry.get().name((Integer)var7.getKey()) + " - have " + var8, var8 >= var9 ? "ok" : "short"};
         var5.add(var10);
      }

      if (var1.station == Crafting.Station.WORKBENCH) {
         var5.add(new String[]{"STATION: WORKBENCH", "amber"});
      }

      if (var1.era > 0) {
         var5.add(new String[]{"UNLOCK: " + Crafting.eraLabel(var1), "amber"});
      }

      var5.add(new String[]{"CLICK ROW TO CRAFT", "grey"});
      float var18 = 8.0F;
      float var20 = (float)var4.ui.textWidth(ItemRegistry.get().name(var1.outId), var3);
      var18 = Math.max(var18, var20 + 16.0F);

      for (String[] var23 : var5) {
         var18 = Math.max(var18, (float)(var4.ui.textWidth(var23[0], var3 * 0.72F) + 16));
      }

      float var22 = (float)this.mx + 10.0F;
      float var24 = (float)this.my - 8.0F;
      if (var22 + var18 > (float)(this.w - 8)) {
         var22 = (float)this.mx - var18 - 10.0F;
      }

      if (var22 < 8.0F) {
         var22 = 8.0F;
      }

      float var25 = 24.0F + (float)(var5.size() * 13) * var3 * 0.8F;
      var4.ui.screenPanel(var22, var24, var18, var25);
      var4.ui.text(var22 + 8.0F, var24 + 8.0F, ItemRegistry.get().name(var1.outId), Ui2D.CERAMIC[0], Ui2D.CERAMIC[1], Ui2D.CERAMIC[2], 1.0F, var3);
      float var11 = var24 + 24.0F;

      for (String[] var13 : var5) {
         String var14 = var13[1];

         float[] var15 = switch (var14) {
            case "cyan" -> Ui2D.CYAN;
            case "ok" -> new float[]{0.42F, 0.82F, 0.46F};
            case "short" -> new float[]{0.92F, 0.34F, 0.3F};
            case "amber" -> Ui2D.VOLTAGE;
            default -> new float[]{0.6F, 0.62F, 0.68F};
         };
         var4.ui.text(var22 + 8.0F, var11, var13[0], var15[0], var15[1], var15[2], 1.0F, var3 * 0.72F);
         var11 += 13.0F * var3 * 0.8F;
      }

      var4.ui.voltageRail(var22, var24 + 2.0F, 6.0F);
   }

   private void drawStack(Hud var1, ItemStack var2, float var3, float var4, float var5, float var6) {
      if (!var2.isEmpty()) {
         int var7 = var2.itemId;
         if (var7 >= 1000) {
            Tools.Def var8 = Tools.def(var7);
            ItemRegistry.ItemDef var9 = ItemRegistry.get().def(var7);
            int var10 = var8 != null ? var8.layer : (var9 != null ? var9.layer : -1);
            ItemIcons.draw(var1.ui, var3 + 3.0F, var4 + 3.0F, var5 - 8.0F, var7, -1, -1, var10);
         } else {
            BlockRegistry.Def var11 = BlockRegistry.get().def(var7);
            ItemIcons.draw(var1.ui, var3 + 3.0F, var4 + 3.0F, var5 - 8.0F, var7, var11.layerTop, var11.layerSide, -1);
         }

         if (var7 >= 1000 && var2.enhLevel > 0) {
            var1.ui.textC(var3 + var5 - 9.0F, var4 + 6.0F, "+" + var2.enhLevel, Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 0.95F, var6 * 0.7F);
         }

         if (var2.mk > 0) {
            var1.ui.textC(var3 + 9.0F, var4 + 6.0F, "MK" + (var2.mk + 1), 0.98F, 0.72F, 0.2F, 0.95F, var6 * 0.65F);
         }

         if (var2.count > 1) {
            var1.ui.textC(var3 + var5 - 9.0F, var4 + var5 - 10.0F, String.valueOf(var2.count), 1.0F, 1.0F, 1.0F, 0.95F, var6 * 0.8F);
         }

         if (var2.maxDurability > 0 && var2.durability < var2.maxDurability) {
            float var12 = (float)var2.durability / (float)var2.maxDurability;
            float var13 = 1.0F - var12;
            float var14 = 0.25F + var12 * 0.7F;
            var1.ui.rect(var3 + 3.0F, var4 + var5 - 5.0F, var5 - 8.0F, 2.0F, 0.1F, 0.1F, 0.1F, 0.9F);
            var1.ui.rect(var3 + 3.0F, var4 + var5 - 5.0F, (var5 - 8.0F) * var12, 2.0F, var13, var14, 0.1F, 0.95F);
         }
      }
   }

   private static record Grid(float px, float py, float gx, float gy) {
   }
}
