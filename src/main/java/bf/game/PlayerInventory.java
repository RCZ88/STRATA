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
}
