package bf.game;

import java.util.ArrayList;
import java.util.List;

/**
 * STRATA Phase 2B: the 36-slot survival inventory (9 hotbar + 27 backpack).
 * Creative mode keeps its own free catalog UI but still reads/writes the same
 * slots so mode switches never lose items.
 */
public final class PlayerInventory {
    public static final int SIZE = 36;          // 9 hotbar + 27 backpack
    public static final int HOTBAR = 9;

    public final ItemStack[] slots = new ItemStack[SIZE];

    public PlayerInventory() {
        for (int i = 0; i < SIZE; i++) slots[i] = new ItemStack();
    }

    // ------------------------------------------------------------------ access

    public ItemStack get(int i) { return slots[Math.floorMod(i, SIZE)]; }

    public ItemStack held(int selectedSlot) { return get(Math.floorMod(selectedSlot, HOTBAR)); }

    /** Unified int view of the held id (0 = empty hand) - keeps the old
     *  int-based hotbar call sites readable. */
    public int heldId(int selectedSlot) {
        ItemStack s = held(selectedSlot);
        return s.isEmpty() ? 0 : s.itemId;
    }

    /** Direct write used by the creative catalog and MMB pick-block.
     *  G2.1 FIX: this addresses the WHOLE 36-slot inventory - the catalog
     *  click path passes backpack indices (9..35) and the old floorMod(slot,
     *  HOTBAR) silently redirected every backpack write into hotbar slot
     *  slot%9 ("creative items land in the wrong slot"). Hotbar writes
     *  (0..8) behave exactly as before. */
    public void setHotbar(int slot, int itemId, int count) {
        int i = Math.floorMod(slot, SIZE);
        slots[i].set(itemId, count);
        int md = ItemRegistry.maxDurability(itemId);
        slots[i].maxDurability = md;
        slots[i].durability = md;
    }

    // ------------------------------------------------------------------ adding items

    /** Adds items (merging into matching stacks first, then empty slots,
     *  hotbar first). Returns the number that did NOT fit. */
    public int add(int itemId, int count) {
        if (itemId <= 0 || count <= 0) return 0;
        int max = ItemRegistry.maxStack(itemId);
        int left = count;
        if (max > 1) {
            for (ItemStack s : slots) {
                if (left == 0) return 0;
                if (!s.isEmpty() && s.itemId == itemId && s.count < max)
                    left = s.add(left);
            }
        }
        for (ItemStack s : slots) {
            if (left == 0) return 0;
            if (s.isEmpty()) {
                s.set(itemId, Math.min(left, max));
                int md = ItemRegistry.maxDurability(itemId);
                s.maxDurability = md;
                s.durability = md;
                left -= s.count;
            }
        }
        return left;
    }

    /** Consumes `n` of one item type across the inventory; returns true when it had them. */
    public boolean consume(int itemId, int n) {
        if (countOf(itemId) < n) return false;
        for (ItemStack s : slots) {
            if (n == 0) break;
            if (!s.isEmpty() && s.itemId == itemId) {
                int take = Math.min(n, s.count);
                s.count -= take;
                n -= take;
                if (s.count <= 0) { s.itemId = 0; s.durability = 0; s.maxDurability = 0; }
            }
        }
        return true;
    }

    public int countOf(int itemId) {
        int n = 0;
        for (ItemStack s : slots) if (!s.isEmpty() && s.itemId == itemId) n += s.count;
        return n;
    }

    /** GROUP 6: true when at least one of the item is carried. */
    public boolean hasItem(int itemId) { return countOf(itemId) > 0; }

    /** GROUP 6: wears ONE stack of the item by `amount` durability (the
     *  Reshape Chisel wear path). Returns the slot index whose stack BROKE,
     *  or -1 when nothing broke. */
    public int damageOne(int itemId, int amount) {
        for (int i = 0; i < SIZE; i++) {
            ItemStack s = slots[i];
            if (!s.isEmpty() && s.itemId == itemId) {
                if (s.damageItem(amount)) {
                    clearSlot(i);
                    return i;
                }
                return -1;
            }
        }
        return -1;
    }

    /** GROUP 6: the first live stack of the item (gear forge target), or null. */
    public ItemStack stackOf(int itemId) {
        for (ItemStack s : slots) if (!s.isEmpty() && s.itemId == itemId) return s;
        return null;
    }

    // ------------------------------------------------------------------ move ops (UI)

    /** Click-swap: exchanges the stacks of two slots (null-safe, object reuse). */
    public void swap(int a, int b) {
        a = Math.floorMod(a, SIZE); b = Math.floorMod(b, SIZE);
        ItemStack tmp = slots[a];
        slots[a] = slots[b];
        slots[b] = tmp;
    }

    /** Splits half of a stack onto the cursor stack; returns the cursor stack (or null). */
    public ItemStack splitHalf(int slot) {
        ItemStack s = get(slot);
        if (s.isEmpty() || s.count < 2) return null;
        int half = s.count / 2;
        s.count -= half;
        ItemStack cur = new ItemStack(s.itemId, half);
        cur.maxDurability = s.maxDurability;
        cur.durability = s.durability;
        return cur;
    }

    /** Places one item from the cursor stack into a slot (right-click place). */
    public void placeOne(int slot, ItemStack cursor) {
        if (cursor == null || cursor.isEmpty()) return;
        ItemStack s = get(slot);
        if (s.isEmpty()) {
            s.set(cursor.itemId, 1);
            s.maxDurability = cursor.maxDurability;
            s.durability = cursor.durability;
            cursor.count--;
        } else if (s.itemId == cursor.itemId && s.count < s.maxStack()) {
            s.count++;
            cursor.count--;
        }
        if (cursor.count <= 0) cursor.itemId = 0;
    }

    /** Quick-move (shift-click): hotbar <-> backpack. Returns true when moved. */
    public boolean quickMove(int slot) {
        ItemStack s = slots[Math.floorMod(slot, SIZE)];
        if (s.isEmpty()) return false;
        int from = Math.floorMod(slot, SIZE);
        boolean hotbar = from < HOTBAR;
        int lo = hotbar ? HOTBAR : 0, hi = hotbar ? SIZE : HOTBAR;
        int max = s.maxStack();
        for (int i = lo; i < hi; i++) {
            ItemStack d = slots[i];
            if (!d.isEmpty() && d.itemId == s.itemId && d.count < max) {
                int moved = Math.min(max - d.count, s.count);
                d.count += moved;
                s.count -= moved;
                if (s.count <= 0) clearSlot(from);
                return true;
            }
        }
        for (int i = lo; i < hi; i++) {
            if (slots[i].isEmpty()) {
                slots[i] = s;
                slots[from] = new ItemStack();
                return true;
            }
        }
        return false;
    }

    public void clearSlot(int i) {
        ItemStack s = slots[Math.floorMod(i, SIZE)];
        s.itemId = 0; s.count = 0; s.durability = 0; s.maxDurability = 0;
    }

    public void clear() { for (int i = 0; i < SIZE; i++) clearSlot(i); }

    /** Snapshot for saving. */
    public List<ItemStack> snapshot() {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : slots) out.add(s.copy());
        return out;
    }

    /** Restores from a save snapshot (missing slots cleared). */
    public void restore(List<ItemStack> saved) {
        clear();
        for (int i = 0; i < SIZE && i < saved.size(); i++) {
            ItemStack s = saved.get(i);
            if (s != null && !s.isEmpty()) {
                slots[i].set(s.itemId, s.count);
                slots[i].maxDurability = s.maxDurability;
                slots[i].durability = s.durability;
            }
        }
    }

    /** Round 4 defensive clamp: legacy saves may carry over-stacked tools/weapons
     *  (count > maxStack). Clamps every slot to its live maxStack - tools and
     *  weapons never stack, materials cap at 64. */
    public void sanitize() {
        for (ItemStack s : slots) {
            if (s.isEmpty()) continue;
            int max = s.maxStack();
            if (s.count > max) s.count = max;
            if (s.maxDurability > 0 && s.durability > s.maxDurability) s.durability = s.maxDurability;
        }
    }
}
