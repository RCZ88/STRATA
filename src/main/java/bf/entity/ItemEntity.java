package bf.entity;

import bf.game.ItemStack;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Phase 2B: a physically dropped item stack.
 * Pops out of the broken block with a small toss, falls with gravity, rests
 * on the ground, bobs + spins, magnetizes toward the player when close and
 * merges with nearby stacks of the same item. Despawns after 5 minutes.
 *
 * The World + magnet target are injected by EntityManager each tick (they are
 * shared, mutable context - not per-entity identity, so they are not fields
 * of the base class).
 */
public final class ItemEntity extends Entity {
    public ItemStack stack;
    public double spin;            // radians (visual)
    public double bobPhase;
    public int pickupDelay = 12;   // ticks before the player can vacuum it
    public int despawnTicks = 6000;
    /** Phase 8: lore text this carried item read on pickup (archived tablets). */
    public String loreTag;
    private final Rng rng;

    World world;
    Player magnetTo;

    public ItemEntity(ItemStack stack, double x, double y, double z, double tossX, double tossY, double tossZ, Rng rng) {
        this.stack = stack;
        this.x = px = x;
        this.y = py = y;
        this.z = pz = z;
        this.vx = tossX;
        this.vy = tossY;
        this.vz = tossZ;
        this.rng = rng;
        this.bobPhase = rng.nextDouble() * Math.PI * 2;
        this.spin = rng.nextDouble() * Math.PI * 2;
    }

    @Override
    public Aabb aabb() {
        return new Aabb(x - 0.14, y, z - 0.14, x + 0.14, y + 0.28, z + 0.14);
    }

    @Override
    public void tick() {
        age++;
        px = x; py = y; pz = z;
        if (pickupDelay > 0) pickupDelay--;
        if (--despawnTicks <= 0) { alive = false; return; }

        boolean inWater = world != null
                && world.getBlock((int) Math.floor(x), (int) Math.floor(y + 0.1), (int) Math.floor(z)) == bf.game.Blocks.WATER;
        if (inWater) {
            vy = Math.min(vy + 0.055, 0.09);     // float up gently
            vx *= 0.86; vz *= 0.86;
        } else {
            vy = Math.max(vy - Physics.GRAVITY * 0.9, -0.24);
        }

        // magnetize: accelerate toward the player within ~2.4 blocks
        if (pickupDelay <= 0 && magnetTo != null) {
            double dx = magnetTo.x - x, dy = (magnetTo.y + 0.8) - y, dz = magnetTo.z - z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 2.4 && d > 1e-4) {
                double pull = 0.085 * (1.0 - d / 2.4);
                vx += dx / d * pull;
                vy += dy / d * pull + 0.01;
                vz += dz / d * pull;
            }
        }

        Physics.MoveResult r = Physics.move(world, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) {
            if (vy < 0) vy = 0;
            vx *= 0.72; vz *= 0.72;             // ground friction
            if (Math.abs(vx) < 0.005) vx = 0;
            if (Math.abs(vz) < 0.005) vz = 0;
        }
        spin += 0.06;
        bobPhase += 0.09;
    }

    /** Visual bob offset for the renderer. */
    public double bobY() { return Math.sin(bobPhase) * 0.045; }

    /** Tools / data items render as a flat sprite; blocks as a mini cube. */
    public boolean isFlatItem() { return stack.itemId >= bf.game.Tools.BASE; }

    /** Attempt to add this stack to the player's inventory; returns true when fully picked up. */
    public boolean tryPickup(bf.game.PlayerInventory inv) {
        if (stack.isEmpty() || pickupDelay > 0) return false;
        int left = inv.add(stack.itemId, stack.count);
        if (left <= 0) return true;
        stack.count = left;
        return false;
    }
}
