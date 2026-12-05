package bf.game;

public final class ItemStack {
   public int itemId;
   public int count;
   public int durability;
   public int maxDurability;
   public int enhLevel;
   public final int[] subKind = new int[4];
   public final float[] subVal = new float[4];
   public int pins;
   public int pity;
   public int mk;

   public ItemStack() {
   }

   public ItemStack(int var1, int var2) {
      this.set(var1, var2);
   }

   public ItemStack(int var1, int var2, int var3) {
      this.set(var1, var2);
      this.maxDurability = var3;
      this.durability = var3;
   }

   public void set(int var1, int var2) {
      this.itemId = var1;
      this.count = Math.max(0, var2);
      if (var1 > 0) {
         int var3 = ItemRegistry.maxDurability(var1);
         if (this.maxDurability <= 0) {
            this.maxDurability = var3;
         }

         if (var3 > 0 && this.durability <= 0) {
            this.durability = var3;
         }

         if (this.durability > this.maxDurability) {
            this.durability = this.maxDurability;
         }
      }
   }

   public static ItemStack of(int var0, int var1) {
      return new ItemStack(var0, var1);
   }

   public boolean isEmpty() {
      return this.itemId <= 0 || this.count <= 0;
   }

   public ItemStack copy() {
      ItemStack var1 = new ItemStack();
      var1.itemId = this.itemId;
      var1.count = this.count;
      var1.durability = this.durability;
      var1.maxDurability = this.maxDurability;
      return var1;
   }

   public ItemStack copyGear() {
      ItemStack var1 = this.copy();
      var1.enhLevel = this.enhLevel;
      System.arraycopy(this.subKind, 0, var1.subKind, 0, 4);
      System.arraycopy(this.subVal, 0, var1.subVal, 0, 4);
      var1.pins = this.pins;
      var1.pity = this.pity;
      return var1;
   }

   public boolean sameItem(ItemStack var1) {
      return var1 != null && var1.itemId == this.itemId && this.itemId > 0;
   }

   public int maxStack() {
      return ItemRegistry.maxStack(this.itemId);
   }

   public int add(int var1) {
      int var2 = this.maxStack();
      int var3 = var2 - this.count;
      int var4 = Math.min(var3, var1);
      this.count += var4;
      return var1 - var4;
   }

   public boolean damageItem(int var1) {
      if (this.maxDurability > 0 && var1 > 0) {
         this.durability -= var1;
         if (this.durability <= 0) {
            this.itemId = 0;
            this.count = 0;
            this.durability = 0;
            this.maxDurability = 0;
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }
}
