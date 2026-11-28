package bf.entity;

import bf.game.GameState;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.util.Rng;
import bf.world.World;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * STRATA Phase 2B: owns ItemEntities (physical drops) and Projectiles.
 * Responsibilities: toss spawning, tick physics, stack merging (nearby same-item
 * stacks combine), magnetized pickup into the player inventory, and cleanup.
 */
public final class EntityManager {
    public final List<ItemEntity> items = new ArrayList<>();
    public final List<Projectile> projectiles = new ArrayList<>();
    /** Phase 3A: structural collapse debris falling as physical blocks. */
    public final List<FallingBlockEntity> falling = new ArrayList<>();
    private final Rng rng;
    private final World world;

    public EntityManager(World world, long seed) {
        this.world = world;
        this.rng = new Rng(seed ^ 0x49454DL);   // "ITEM" salted with the world seed
    }

    public int itemCount() { return items.size(); }

    /** Phase 3A: spawns a structural collapse block. The handler receives impact events. */
    public FallingBlockEntity spawnFalling(int x, int y, int z, int blockId,
                                           boolean placedByPlayer, FallingBlockEntity.ImpactHandler handler) {
        FallingBlockEntity e = new FallingBlockEntity(world, blockId, x + 0.5, y, z + 0.5, handler);
        e.placedByPlayer = placedByPlayer;
        falling.add(e);
        return e;
    }

    /** Spawns a tossed stack (block break drops, boss loot, mob loot). */
    public ItemEntity spawnItem(double x, double y, double z, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        double tx = (rng.nextDouble() - 0.5) * 0.10;
        double tz = (rng.nextDouble() - 0.5) * 0.10;
        double ty = 0.12 + rng.nextDouble() * 0.08;
        ItemEntity e = new ItemEntity(stack, x, y, z, tx, ty, tz, rng);
        items.add(e);
        return e;
    }

    /** Convenience: n separate small stacks (nicer visual spread than one big stack). */
    public void spawnDrop(double x, double y, double z, int itemId, int count) {
        if (count <= 0) return;
        ItemStack s = new ItemStack(itemId, count);
        spawnItem(x, y, z, s);
    }

    /** Phase 8: lore-aware drop (archived tablets carrying landmark vignettes).
     *  Returns the created entity (or null when the count is zero). */
    public ItemEntity spawnDropLore(double x, double y, double z, int itemId, int count, String lore) {
        if (count <= 0 || itemId <= 0) return null;
        ItemStack s = new ItemStack(itemId, count);
        ItemEntity e = spawnItem(x, y, z, s);
        if (e != null) e.loreTag = lore;
        return e;
    }

    public void update(Player player, PlayerInventory inv, GameState state) {
        // tick + pickup
        for (Iterator<ItemEntity> it = items.iterator(); it.hasNext(); ) {
            ItemEntity e = it.next();
            e.world = world;
            e.magnetTo = player;
            e.tick();
            if (!e.alive) { it.remove(); continue; }
            if (player != null && inv != null
                    && player.aabb().grow(0.55, 0.35, 0.55).intersects(e.aabb())
                    && e.tryPickup(inv)) {
                // Phase 8: picking up a lore-tagged tablet records its vignette
                if (e.loreTag != null && state != null) state.lastTabletLore = e.loreTag;
                it.remove();
            }
        }

        // merge nearby same-item stacks (cheap O(n^2), item counts are tiny)
        for (int i = 0; i < items.size(); i++) {
            ItemEntity a = items.get(i);
            if (!a.alive || a.pickupDelay > 0) continue;
            for (int j = i + 1; j < items.size(); j++) {
                ItemEntity b = items.get(j);
                if (!b.alive || b.pickupDelay > 0 || !b.stack.sameItem(a.stack)) continue;
                double dx = a.x - b.x, dy = a.y - b.y, dz = a.z - b.z;
                if (dx * dx + dy * dy + dz * dz > 1.5) continue;
                int cap = b.stack.maxStack();
                int space = cap - b.stack.count;
                if (space <= 0) continue;
                int moved = Math.min(space, a.stack.count);
                b.stack.count += moved;
                a.stack.count -= moved;
                if (a.stack.count <= 0) { a.alive = false; break; }
            }
        }
        items.removeIf(e -> !e.alive);

        for (Iterator<Projectile> it = projectiles.iterator(); it.hasNext(); ) {
            Projectile p = it.next();
            p.tick();
            if (!p.alive) it.remove();
        }

        // Phase 3A: falling structural blocks tick here too
        for (Iterator<FallingBlockEntity> it = falling.iterator(); it.hasNext(); ) {
            FallingBlockEntity f = it.next();
            f.tick();
            if (!f.alive) it.remove();
        }
    }

    public void clear() {
        items.clear();
        projectiles.clear();
        falling.clear();
    }
}
