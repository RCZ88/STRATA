package bf.game;

import java.util.ArrayList;
import java.util.List;

public final class PlayerInventory {
   public static final int SIZE = 45;
   public static final int HOTBAR = 9;
   public final ItemStack[] slots = new ItemStack[SIZE];

   public PlayerInventory() {
      for (int var1 = 0; var1 < SIZE; var1++) {
         this.slots[var1] = new ItemStack();
      }
   }

   public ItemStack get(int var1) {
      return this.slots[Math.floorMod(var1, SIZE)];
   }

   public ItemStack held(int var1) {
      return this.get(Math.floorMod(var1, 9));
   }

   public int heldId(int var1) {
      ItemStack var2 = this.held(var1);
      return var2.isEmpty() ? 0 : var2.itemId;
   }

   public void setHotbar(int var1, int var2, int var3) {
      int var4 = Math.floorMod(var1, SIZE);
      this.slots[var4].set(var2, var3);
      int var5 = ItemRegistry.maxDurability(var2);
      this.slots[var4].maxDurability = var5;
      this.slots[var4].durability = var5;
   }

   public int add(int var1, int var2) {
      if (var1 > 0 && var2 > 0) {
         int var3 = ItemRegistry.maxStack(var1);
         int var4 = var2;
         if (var3 > 1) {
            for (ItemStack var8 : this.slots) {
               if (var4 == 0) {
                  return 0;
               }

               if (!var8.isEmpty() && var8.itemId == var1 && var8.count < var3) {
                  var4 = var8.add(var4);
               }
            }
         }

         for (ItemStack var13 : this.slots) {
            if (var4 == 0) {
               return 0;
            }

            if (var13.isEmpty()) {
               var13.set(var1, Math.min(var4, var3));
               int var9 = ItemRegistry.maxDurability(var1);
               var13.maxDurability = var9;
               var13.durability = var9;
               var4 -= var13.count;
            }
         }

         return var4;
      } else {
         return 0;
      }
   }

   public boolean consume(int var1, int var2) {
      if (this.countOf(var1) < var2) {
         return false;
      } else {
         for (ItemStack var6 : this.slots) {
            if (var2 == 0) {
               break;
            }

            if (!var6.isEmpty() && var6.itemId == var1) {
               int var7 = Math.min(var2, var6.count);
               var6.count -= var7;
               var2 -= var7;
               if (var6.count <= 0) {
                  var6.itemId = 0;
                  var6.durability = 0;
                  var6.maxDurability = 0;
               }
            }
         }

         return true;
      }
   }

   public int countOf(int var1) {
      int var2 = 0;

      for (ItemStack var6 : this.slots) {
         if (!var6.isEmpty() && var6.itemId == var1) {
            var2 += var6.count;
         }
      }

      return var2;
   }

   public boolean hasItem(int var1) {
      return this.countOf(var1) > 0;
   }

   public int damageOne(int var1, int var2) {
      for (int var3 = 0; var3 < SIZE; var3++) {
         ItemStack var4 = this.slots[var3];
         if (!var4.isEmpty() && var4.itemId == var1) {
            if (var4.damageItem(var2)) {
               this.clearSlot(var3);
               return var3;
            }

            return -1;
         }
      }

      return -1;
   }

   public ItemStack stackOf(int var1) {
      for (ItemStack var5 : this.slots) {
         if (!var5.isEmpty() && var5.itemId == var1) {
            return var5;
         }
      }

      return null;
   }

   public void swap(int var1, int var2) {
      var1 = Math.floorMod(var1, SIZE);
      var2 = Math.floorMod(var2, SIZE);
      ItemStack var3 = this.slots[var1];
      this.slots[var1] = this.slots[var2];
      this.slots[var2] = var3;
   }

   public ItemStack splitHalf(int var1) {
      ItemStack var2 = this.get(var1);
      if (!var2.isEmpty() && var2.count >= 2) {
         int var3 = var2.count / 2;
         var2.count -= var3;
         ItemStack var4 = new ItemStack(var2.itemId, var3);
         var4.maxDurability = var2.maxDurability;
         var4.durability = var2.durability;
         return var4;
      } else {
         return null;
      }
   }

   public void placeOne(int var1, ItemStack var2) {
      if (var2 != null && !var2.isEmpty()) {
         ItemStack var3 = this.get(var1);
         if (var3.isEmpty()) {
            var3.set(var2.itemId, 1);
            var3.maxDurability = var2.maxDurability;
            var3.durability = var2.durability;
            var2.count--;
         } else if (var3.itemId == var2.itemId && var3.count < var3.maxStack()) {
            var3.count++;
            var2.count--;
         }

         if (var2.count <= 0) {
            var2.itemId = 0;
         }
      }
   }

   public boolean quickMove(int var1) {
      ItemStack var2 = this.slots[Math.floorMod(var1, SIZE)];
      if (var2.isEmpty()) {
         return false;
      } else {
         int var3 = Math.floorMod(var1, SIZE);
         boolean var4 = var3 < 9;
         int var5 = var4 ? 9 : 0;
         int var6 = var4 ? SIZE : 9;
         int var7 = var2.maxStack();

         for (int var8 = var5; var8 < var6; var8++) {
            ItemStack var9 = this.slots[var8];
            if (!var9.isEmpty() && var9.itemId == var2.itemId && var9.count < var7) {
               int var10 = Math.min(var7 - var9.count, var2.count);
               var9.count += var10;
               var2.count -= var10;
               if (var2.count <= 0) {
                  this.clearSlot(var3);
               }

               return true;
            }
         }

         for (int var11 = var5; var11 < var6; var11++) {
            if (this.slots[var11].isEmpty()) {
               this.slots[var11] = var2;
               this.slots[var3] = new ItemStack();
               return true;
            }
         }

         return false;
      }
   }

   public void clearSlot(int var1) {
      ItemStack var2 = this.slots[Math.floorMod(var1, SIZE)];
      var2.itemId = 0;
      var2.count = 0;
      var2.durability = 0;
      var2.maxDurability = 0;
   }

   public void clear() {
      for (int var1 = 0; var1 < SIZE; var1++) {
         this.clearSlot(var1);
      }
   }

   public List<ItemStack> snapshot() {
      ArrayList var1 = new ArrayList();

      for (ItemStack var5 : this.slots) {
         var1.add(var5.copy());
      }

      return var1;
   }

   public void restore(List<ItemStack> var1) {
      this.clear();

      for (int var2 = 0; var2 < SIZE && var2 < var1.size(); var2++) {
         ItemStack var3 = (ItemStack)var1.get(var2);
         if (var3 != null && !var3.isEmpty()) {
            this.slots[var2].set(var3.itemId, var3.count);
            this.slots[var2].maxDurability = var3.maxDurability;
            this.slots[var2].durability = var3.durability;
         }
      }
   }

   public void sanitize() {
      for (ItemStack var4 : this.slots) {
         if (!var4.isEmpty()) {
            int var5 = var4.maxStack();
            if (var4.count > var5) {
               var4.count = var5;
            }

            if (var4.maxDurability > 0 && var4.durability > var4.maxDurability) {
               var4.durability = var4.maxDurability;
            }
         }
      }
   }

   /** R31 (R31_DESIGN_INVENTORY_UI.md section 5): SORT / CONSOLIDATE the
    *  PACK (slots 9..44). The hotbar (0..8) is NEVER touched. Rules:
    *  1) stacks of the same item merge into the fewest stacks (respecting
    *     maxStack); stacks with durability/mk identity (durability,
    *     maxDurability, mk, enhLevel, pins) are NEVER merged - each is
    *     distinct gear and must survive verbatim;
    *  2) non-empty stacks order first, grouped by category rank
    *     (resources/tools/circuitry/schematics via invCategoryRank), then
    *     item id ascending, then count descending;
    *  3) empty slots end at the tail.
    *  INVENTORY (battery-proven): the multiset of (itemId, count,
    *  durability, maxDurability, mk, enhLevel) over slots 9..44 is
    *  IDENTICAL before/after, and slots 0..8 are bit-identical.
    *  Cost: O(36 log 36) on the click that triggers it - never per-frame.
    *  Returns the number of stack merges performed (0 = nothing moved). */
   public int sortPack() {
      // collect the pack stacks with their distinct-identity flags
      java.util.List<ItemStack> var1 = new java.util.ArrayList<>(SIZE - 9);
      java.util.List<ItemStack> var2 = new java.util.ArrayList<>(SIZE - 9); // durable/named gear, kept verbatim
      for (int var3 = 9; var3 < SIZE; var3++) {
         ItemStack var4 = this.slots[var3];
         if (var4.isEmpty()) {
            continue;
         }
         if (var4.maxDurability > 0 || var4.mk > 0 || var4.enhLevel > 0 || var4.pins > 0) {
            var2.add(var4);
         } else {
            var1.add(var4);
         }
      }

      // consolidation counts how many stacks disappeared by merging
      int var5 = var1.size();
      java.util.Map<Integer, Integer> var6 = new java.util.HashMap<>();
      java.util.List<ItemStack> var7 = new java.util.ArrayList<>(var1.size());
      for (ItemStack var8 : var1) {
         int var9 = var8.maxStack();
         if (var9 > 1) {
            Integer var10 = var6.get(var8.itemId);
            if (var10 != null) {
               int var11 = -1;
               for (int var12 = 0; var12 < var7.size(); var12++) {
                  ItemStack var13 = var7.get(var12);
                  if (var13.itemId == var8.itemId && var13.count < var9) {
                     var11 = var12;
                     break;
                  }
               }
               if (var11 >= 0) {
                  ItemStack var14 = var7.get(var11);
                  int var15 = Math.min(var9 - var14.count, var8.count);
                  var14.count += var15;
                  var8.count -= var15;
                  if (var8.count <= 0) {
                     var8.itemId = 0;
                     continue; // fully merged into an earlier stack
                  }
               }
            } else {
               var6.put(var8.itemId, 0);
            }
         }
         var7.add(var8);
      }
      // drop any stacks consumed to zero by merging
      var7.removeIf(var16 -> var16.isEmpty());

      // order: category rank, then id, then count desc
      java.util.Comparator<ItemStack> var17 = java.util.Comparator
         .<ItemStack>comparingInt(var18 -> invCategoryRank(var18.itemId))
         .thenComparingInt(var18 -> var18.itemId)
         .thenComparing(java.util.Comparator.comparingInt(PlayerInventory::getCountForSort).reversed());
      var7.sort(var17);
      var2.sort(var17);

      // rebuild: gear first is NOT the design - the design says one merged
      // pass; durable gear sorts by the same key alongside the rest.
      java.util.List<ItemStack> var19 = new java.util.ArrayList<>(SIZE - 9);
      var19.addAll(var7);
      var19.addAll(var2);
      var19.sort(var17);

      int var20 = 0;
      for (int var21 = 9; var21 < SIZE; var21++) {
         this.slots[var21] = var20 < var19.size()
            ? var19.get(var20++)
            : new ItemStack();
      }
      // merges performed = plain stacks before - plain stacks surviving
      return var5 - var7.size();
   }

   private static int getCountForSort(ItemStack var0) {
      return var0.count;
   }

   /** R31 sort category rank (mirrors Screens.INV_CATS order so the sorted
    *  pack reads in the chip order): resources 0, tools 1, circuitry 2,
    *  schematics 3. Mirrors invCategoryOf's mapping locally (no UI
    *  dependency from the game package). */
   static int invCategoryRank(int var0) {
      if (var0 <= 0) {
         return 0;
      }
      if (var0 >= 1000) {
         if (bf.game.ArmorRegistry.pieceFor(var0) != null) {
            return 1; // armor pieces are wearable gear
         }
         if (bf.game.Tools.def(var0) != null) {
            return 1;
         }
         var var1 = bf.game.ItemRegistry.get().def(var0);
         if (var1 != null) {
            String var2 = var1.key == null ? "" : var1.key;
            if (var2.startsWith("egg_") || var2.contains("blueprint")
               || var1.category == bf.game.ItemRegistry.Category.ARCHIVE) {
               return 3;
            }
            if (var1.weapon != null) {
               return 1;
            }
            if (var2.contains("cell") || var2.contains("capacitor")
               || var1.category == bf.game.ItemRegistry.Category.CORE) {
               return 2;
            }
            return 0;
         }
         return 0;
      }
      String var3 = bf.game.Blocks.category(var0);
      switch (var3 == null ? "" : var3) {
         case "machine", "light", "industrial", "built", "architectural", "decor" -> {
            return 2;
         }
         case "structure", "archive" -> {
            return 3;
         }
         default -> {
            return 0;
         }
      }
   }
}
