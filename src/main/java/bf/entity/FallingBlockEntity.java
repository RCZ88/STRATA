package bf.entity;

import bf.game.Blocks;
import bf.phys.Aabb;
import bf.world.World;

/**
 * STRATA Phase 3A: a block detached by structural failure, falling as a
 * physical entity. Falls straight down with gravity, deals impact damage to
 * entities underneath (wired by Main through ImpactHandler), and solidifies on
 * landing: into the original block, or into RUBBLE when the fall was long
 * enough to shatter it. Replaceable flora at the landing cell is destroyed.
 */
public final class FallingBlockEntity extends Entity {
    /** Damage per block fallen (halved at shallow falls, capped). */
    public static final double IMPACT_DMG_PER_BLOCK = 1.6;
    /** Falls longer than this shatter the block into rubble on landing. */
    public static final double SHATTER_FALL_BLOCKS = 9.0;

    public interface ImpactHandler {
        /** Called once when the block lands at (bx,by,bz) with fallDistance in blocks. */
        void onImpact(FallingBlockEntity e, int bx, int by, int bz, double fallBlocks);
    }

    public final int blockId;
    private final World world;
    private ImpactHandler impactHandler;
    private double startY;
    private int settleTicks;
    private boolean landed;

    public FallingBlockEntity(World world, int blockId, double x, double y, double z, ImpactHandler handler) {
        this.world = world;
        this.blockId = blockId;
        this.x = this.px = x;
        this.y = this.py = y;
        this.z = this.pz = z;
        this.startY = y;
        this.impactHandler = handler;
        this.vx = 0; this.vy = -0.02; this.vz = 0;
    }

    public double fallBlocks() { return Math.max(0, startY - y); }
    public boolean hasLanded() { return landed; }

    @Override
    public Aabb aabb() { return new Aabb(x, y, z, x + 1, y + 1, z + 1); }

    @Override
    public void tick() {
        px = x; py = y; pz = z;
        age++;
        if (landed) return;

        // despawn safety: out of world or stuck far too long
        if (y < -4 || age > 400) { alive = false; return; }

        vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        double ny = y + vy;

        // cell-by-cell descent: land when the cell below the current position is solid
        int bx = (int) Math.floor(x + 0.5), bz = (int) Math.floor(z + 0.5);
        if (vy < 0) {
            int floorCell = (int) Math.floor(ny);
            boolean blocked = world.isSolidAt(bx, floorCell, bz);
            boolean liquid = Blocks.liquid(world.getBlock(bx, floorCell, bz));
            if (blocked || (liquid && age > 4)) {   // splash-settle in liquid after a beat
                land(bx, floorCell + 1, bz);
                return;
            }
        } else {
            int headCell = (int) Math.floor(ny + 1);
            if (world.isSolidAt(bx, headCell, bz)) { vy = 0; ny = y; }
        }
        y = ny;
        if (settleTicks > 0 && --settleTicks == 0) alive = false;
    }

    private void land(int bx, int by, int bz) {
        landed = true;
        double fallen = fallBlocks();
        // destroy replaceable flora at the landing cell, then solidify
        int at = world.getBlock(bx, by, bz);
        if (at != 0 && !Blocks.replaceable(at) && !Blocks.liquid(at)) {
            // landing cell occupied by a solid body: settle one above or die
            int above = world.getBlock(bx, by + 1, bz);
            if (above == 0 || Blocks.replaceable(above) || Blocks.liquid(above)) by = by + 1;
            else { alive = false; return; }
        }
        boolean shatter = fallen > SHATTER_FALL_BLOCKS && Blocks.hardness(blockId) >= 0;
        int solidify = shatter ? Blocks.RUBBLE : blockId;
        world.setBlock(bx, by, bz, solidify, true);
        // keep the "was player-placed" provenance of the ORIGINAL block
        bf.world.Chunk c = world.chunkAt(bx, bz);
        if (c != null) c.setPlayerPlaced(bx & 15, by, bz & 15, placedByPlayer);
        alive = false;
        if (impactHandler != null) impactHandler.onImpact(this, bx, by, bz, fallen);
    }

    /** Provenance carried from the collapse (keeps ghost tracking correct). */
    public boolean placedByPlayer;
}
