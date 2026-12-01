package bf.phys;

import bf.game.Blocks;
import bf.world.Chunk;
import bf.world.ShapeMesher;
import bf.world.World;

import java.util.List;

/**
 * Sub-stepped, axis-separated collision (block mode: full cubes, shaped
 * sub-block AABBs and Wave-3 fractional terrain tops). Includes
 * surefooted step-assist.
 *
 * Movement constants (20 TPS):
 *   GRAVITY = 0.08 blocks/tick^2
 *   JUMP_V  = 0.42 blocks/tick  ->  discrete apex = 1.32 blocks (MC clears 1.25)
 * The old 0.52 velocity paired with unknown gravity peaked at ~0.96 blocks -
 * the "can't jump onto a ledge" bug. 0.42 clears a full block with margin.
 *
 * Wave 2: the smooth-mode density sampler is gone - collides() always uses
 * the exact block-path (the `smooth` flag is kept in the move signature for
 * API stability until the Wave 3 physics rework and is ignored).
 */
public final class Physics {
    public static final double GRAVITY = 0.08;
    public static final double JUMP_V = 0.42;
    public static final double TERMINAL = 3.6;
    public static final double STEP_HEIGHT = 1.05;

    public static final class MoveResult {
        public double x, y, z;
        public boolean hitX, hitY, hitZ;
        public boolean onGround;
        public int boxesChecked;
        public boolean stepped;
    }

    private Physics() { }

    /** Block-mode collision test against solid cells. Phase 9: shaped cells
     *  collide as their ACTUAL sub-block AABBs (slabs stop you at half height,
     *  stairs/slopes become walkable steps) instead of full cubes. */
    public static boolean collidesBlocks(World w, Aabb box, int[] counter) {
        int x0 = (int) Math.floor(box.x1), x1 = (int) Math.floor(box.x2);
        int y0 = (int) Math.floor(box.y1), y1 = (int) Math.floor(box.y2);
        int z0 = (int) Math.floor(box.z1), z1 = (int) Math.floor(box.z2);
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) {
                    if (counter != null) counter[0]++;
                    if (y < 0) return true;
                    if (cellSolid(w, x, y, z, box)) return true;
                }
        return false;
    }

    /** Wave 2: the exact block-path collider (the smooth-mode density sampler
     *  was deleted with SurfaceNets; the legacy `smooth` flag is ignored). */
    public static boolean collides(World w, Aabb box, boolean smooth, int[] counter) {
        return collidesBlocks(w, box, counter);
    }

    /** Phase 9: one cell's collision against a box - full cube OR shape AABBs.
     *  Wave 3: a natural (N-class) cell with fractional height steps < 8 only
     *  blocks the squat box [y, y+steps/8] - the air above it inside the cell
     *  is walk-through, so 1/8..7/8 terrain ledges collide exactly where the
     *  mesher draws them. */
    private static boolean cellSolid(World w, int x, int y, int z, Aabb box) {
        int id = w.getBlock(x, y, z);
        if (id <= 0 || !Blocks.solid(id)) return false;
        int shape = w.shapeAt(x, y, z);
        if (shape == 0) {
            int steps = w.fracStepsAt(x, y, z);
            if (steps < 8 && Blocks.isNatural(id)) {
                float h = steps / 8.0f;
                return box.y1 < y + h && box.y2 > y;   // x/z overlap already proven
            }
            return true;   // the cell test already proved overlap
        }
        for (Aabb cb : ShapeMesher.worldBoxes(x, y, z, shape))
            if (cb.intersects(box)) return true;
        return false;
    }

    /** Wave 3: exact top surface of one cell in world Y - full cube, shape
     *  boxes' highest top, or the fractional natural top. Public for the mob
     *  jump probe and diagnostics. */
    public static double topAt(World w, int x, int y, int z) {
        int id = w.getBlock(x, y, z);
        if (id <= 0 || !Blocks.solid(id)) return -1;
        int shape = w.shapeAt(x, y, z);
        if (shape == 0) {
            int steps = w.fracStepsAt(x, y, z);
            if (steps < 8 && Blocks.isNatural(id)) return y + steps / 8.0;
            return y + 1;
        }
        double top = -1;
        for (Aabb cb : ShapeMesher.worldBoxes(x, y, z, shape))
            top = Math.max(top, cb.y2);
        return top;
    }

    /** Highest solid top within the box footprint up to yTop (for step assist).
     *  Phase 9: shaped cells contribute their actual box tops. */
    private static double obstacleTop(World w, Aabb box, double yTop) {
        int x0 = (int) Math.floor(box.x1), x1 = (int) Math.floor(box.x2);
        int y0 = Math.max(0, (int) Math.floor(box.y1));
        int y1 = Math.min(Chunk.SY - 1, (int) Math.floor(yTop));
        int z0 = (int) Math.floor(box.z1), z1 = (int) Math.floor(box.z2);
        double top = -1;
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++)
                for (int y = y0; y <= y1; y++) {
                    int id = w.getBlock(x, y, z);
                    if (id <= 0 || !Blocks.solid(id)) continue;
                    int shape = w.shapeAt(x, y, z);
                    if (shape == 0) {
                        // Wave 3: fractional natural tops lift only steps/8
                        int steps = w.fracStepsAt(x, y, z);
                        if (steps < 8 && Blocks.isNatural(id)) top = Math.max(top, y + steps / 8.0);
                        else top = Math.max(top, y + 1);
                        continue;
                    }
                    for (Aabb cb : ShapeMesher.worldBoxes(x, y, z, shape))
                        top = Math.max(top, cb.y2);
                }
        return top;
    }

    private static Aabb steppedBox;

    /**
     * Moves the box with collision. Substeps at <= 0.25 per axis to avoid
     * tunneling at high fall speeds.
     */
    public static MoveResult move(World w, Aabb box, double dx, double dy, double dz,
                                  boolean smooth, boolean allowStep) {
        MoveResult r = new MoveResult();
        int[] counter = new int[1];
        int sub = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) / 0.25));
        double sdx = dx / sub, sdy = dy / sub, sdz = dz / sub;
        Aabb cur = box;
        Aabb stepped = null;

        for (int i = 0; i < sub; i++) {
            if (sdx != 0) {
                Aabb test = cur.offset(sdx, 0, 0);
                if (!collides(w, test, smooth, counter)) cur = test;
                else if (allowStep && tryStep(w, cur, test, r)) { cur = steppedBox; stepped = steppedBox; }
                else { r.hitX = true; cur = refine(w, cur, sdx, 0, 0, smooth, counter); }
            }
            if (sdz != 0) {
                Aabb test = cur.offset(0, 0, sdz);
                if (!collides(w, test, smooth, counter)) cur = test;
                else if (allowStep && tryStep(w, cur, test, r)) { cur = steppedBox; stepped = steppedBox; }
                else { r.hitZ = true; cur = refine(w, cur, 0, 0, sdz, smooth, counter); }
            }
            if (sdy != 0) {
                Aabb test = cur.offset(0, sdy, 0);
                if (!collides(w, test, smooth, counter)) cur = test;
                else { r.hitY = true; cur = refine(w, cur, 0, sdy, 0, smooth, counter); }
            }
        }

        r.x = cur.centerX(); r.y = cur.y1; r.z = cur.centerZ();
        r.boxesChecked = counter[0];
        r.stepped = stepped != null;
        Aabb probe = cur.offset(0, -0.02, 0);
        r.onGround = collides(w, probe, smooth, counter);
        return r;
    }

    /** Binary-refines a blocked axis move so the box rests ~0.001 from the surface. */
    private static Aabb refine(World w, Aabb cur, double dx, double dy, double dz, boolean smooth, int[] counter) {
        double lo = 0, hi = 1;
        for (int k = 0; k < 6; k++) {
            double mid = (lo + hi) * 0.5;
            if (!collides(w, cur.offset(dx * mid, dy * mid, dz * mid), smooth, counter)) lo = mid;
            else hi = mid;
        }
        if (lo < 1e-5) return cur;
        return cur.offset(dx * lo, dy * lo, dz * lo);
    }

    private static boolean tryStep(World w, Aabb cur, Aabb blocked, MoveResult r) {
        double feet = cur.y1;
        double top = obstacleTop(w, blocked.grow(0.002, 0, 0.002), feet + STEP_HEIGHT + 0.6);
        if (top < 0) return false;
        double lift = top - feet;
        if (lift <= 0.01 || lift > STEP_HEIGHT) return false;
        Aabb lifted = blocked.offset(0, lift + 0.002, 0);
        if (collides(w, lifted, false, null)) return false;
        if (collides(w, cur.offset(0, lift + 0.002, 0), false, null)) return false;
        steppedBox = lifted;
        return true;
    }
}
