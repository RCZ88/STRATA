package bf.game;

/**
 * STRATA Phase 2B: one stack of items in an inventory slot.
 * itemId is the unified item id space:
 *   0            = empty
 *   1..108       = block items (auto-bridged from blocks.json, id == block id)
 *   >= 1000      = tools/weapons (Tools registry) + data items (ItemRegistry)
 * maxDurability 0 = indestructible (blocks, materials). Tools/weapons carry
 * real durability consumed by mining and combat.
 */
public final class ItemStack {
    public int itemId;
    public int count;
    public int durability;
    public int maxDurability;

    public ItemStack() { }

    public ItemStack(int itemId, int count) {
        set(itemId, count);
    }

    public ItemStack(int itemId, int count, int maxDurability) {
        set(itemId, count);
        this.maxDurability = maxDurability;
        this.durability = maxDurability;
    }

    /** Re-points this stack at new contents (inventory move ops reuse objects). */
    public void set(int itemId, int count) {
        this.itemId = itemId;
        this.count = Math.max(0, count);
        if (itemId > 0) {
            int md = ItemRegistry.maxDurability(itemId);
            if (this.maxDurability <= 0) this.maxDurability = md;
            if (md > 0 && this.durability <= 0) this.durability = md;
            if (this.durability > this.maxDurability) this.durability = maxDurability;
        }
    }

    public static ItemStack of(int itemId, int count) { return new ItemStack(itemId, count); }

    public boolean isEmpty() { return itemId <= 0 || count <= 0; }

    public ItemStack copy() {
        ItemStack s = new ItemStack();
        s.itemId = itemId; s.count = count;
        s.durability = durability; s.maxDurability = maxDurability;
        return s;
    }

    /** True when two stacks can merge (same item, both not durability-bound). */
    public boolean sameItem(ItemStack o) {
        return o != null && o.itemId == itemId && itemId > 0;
    }

    public int maxStack() { return ItemRegistry.maxStack(itemId); }

    /** Adds up to `n` items; returns the number that did NOT fit. */
    public int add(int n) {
        int cap = maxStack();
        int space = cap - count;
        int moved = Math.min(space, n);
        count += moved;
        return n - moved;
    }

    /** Consumes durability from a tool/weapon stack. Returns true when the item broke. */
    public boolean damageItem(int amount) {
        if (maxDurability <= 0 || amount <= 0) return false;
        durability -= amount;
        if (durability <= 0) {   // item broke
            itemId = 0; count = 0; durability = 0; maxDurability = 0;
            return true;
        }
        return false;
    }
}
