package bf.phys;

import bf.game.Blocks;
import bf.world.World;

import java.util.ArrayList;
import java.util.List;

/** Substepped swept AABB with depenetration. Cannot tunnel, sink, or fall out of the world. */
public final class Physics {
    public static final double SKIN = 1.0e-3;
    private static final double MAX_STEP = 0.2;
    private static final double GROUND_EPS = 0.02;
    private static final double VOID_Y = -8.0;

    public static final class Result {
        public double x, y, z, vx, vy, vz;
        public boolean hitY;
        public double depDelta;
        public boolean grounded, hitX, hitZ, stepped, rescued;
    }

    public static Result move(World w, Aabb start, double vx, double vy, double vz, boolean stepAssist) {
        Result r = new Result();
        Aabb box = start;
        final double width = box.maxX - box.minX, height = box.maxY - box.minY, depth = box.maxZ - box.minZ;
        double cx = box.minX + width / 2, cz = box.minZ + depth / 2;

        // Never simulate inside a chunk that has no data yet - freeze instead of falling.
        if (w.getBlock((int) Math.floor(cx), 100, (int) Math.floor(cz)) == -1) {
            r.x = cx; r.y = box.minY; r.z = cz;
            r.vx = r.vy = r.vz = 0;
            r.grounded = true; r.rescued = true;
            return r;
        }

        if (box.minY < VOID_Y) {
            double ry = rescueY(w, cx, cz, 120);
            box = new Aabb(box.minX, ry, box.minZ, box.minX + width, ry + height, box.minZ + depth);
            vy = 0; r.rescued = true;
        }

        Aabb dep = depenetrate(w, box);
        r.depDelta = dep.minY - box.minY;
        if (dep.minY != box.minY) r.rescued = true;
        box = dep;

        int steps = (int) Math.ceil(Math.max(Math.abs(vx), Math.max(Math.abs(vy), Math.abs(vz))) / MAX_STEP);
        steps = Math.max(1, Math.min(64, steps));
        double sx = vx / steps, sy = vy / steps, sz = vz / steps;
        boolean hitX = false, hitZ = false, hitY = false;

        for (int s = 0; s < steps; s++) {
            double dx = sx, dy = sy, dz = sz;
            List<Aabb> boxes = gather(w, box, dx, dy, dz);

            for (Aabb b : boxes) dy = b.clipY(box, dy);
            box = box.move(0, dy, 0);
            if (dy != sy) hitY = true;

            for (Aabb b : boxes) dx = b.clipX(box, dx);
            Aabb afterX = box.move(dx, 0, 0);
            for (Aabb b : boxes) dz = b.clipZ(afterX, dz);
            Aabb afterZ = afterX.move(0, 0, dz);

            boolean blockedX = dx != sx, blockedZ = dz != sz;
            if (stepAssist && (blockedX || blockedZ) && isGrounded(w, box)) {
                Aabb lifted = tryStep(w, box, sx, sz);
                if (lifted != null) { afterZ = lifted; blockedX = false; blockedZ = false; r.stepped = true; }
            }
            if (blockedX) hitX = true;
            if (blockedZ) hitZ = true;
            box = afterZ;
            if (hitY && sy < 0) sy = 0;
        }

        box = depenetrate(w, box);

        r.x = box.minX + width / 2;
        r.y = box.minY;
        r.z = box.minZ + depth / 2;
        r.vx = hitX ? 0 : vx;
        r.vz = hitZ ? 0 : vz;
        r.vy = hitY ? 0 : vy;
        r.hitX = hitX; r.hitZ = hitZ;

        double top = supportTop(w, box);
        if (!Double.isNaN(top) && r.vy <= 0 && box.minY - top <= GROUND_EPS) {
            r.y = top; r.vy = 0; r.grounded = true;
        } else {
            r.grounded = isGrounded(w, box);
            if (r.grounded && r.vy <= 0) r.vy = 0;
        }
        r.hitY = hitY;
        return r;
    }

    /**
     * Push the box out of any solid it overlaps, preferring upward. Monotonic so it terminates.
     * Unloaded chunks are ignored here (they act as movement barriers, not as depenetration sources).
     */
    public static Aabb depenetrate(World w, Aabb b) {
        final double width = b.maxX - b.minX, height = b.maxY - b.minY, depth = b.maxZ - b.minZ;
        for (int iter = 0; iter < 6; iter++) {
            int x0 = (int) Math.floor(b.minX + SKIN), x1 = (int) Math.floor(b.maxX - SKIN);
            int y0 = (int) Math.floor(b.minY + SKIN), y1 = (int) Math.floor(b.maxY - SKIN);
            int z0 = (int) Math.floor(b.minZ + SKIN), z1 = (int) Math.floor(b.maxZ - SKIN);
            double up = Double.NaN;
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                int id = w.getBlock(x, y, z);
                if (id == -1 || !Blocks.solid(id)) continue;
                double d = (y + 1.0) - b.minY;
                if (d > 0 && (Double.isNaN(up) || d > up)) up = d;
            }
            if (Double.isNaN(up)) return b;
            if (up > height + 1.0) break;
            b = b.move(0, up + SKIN, 0);
        }
        double ry = rescueY(w, b.minX + width / 2, b.minZ + depth / 2, b.minY);
        return new Aabb(b.minX, ry, b.minZ, b.minX + width, ry + height, b.minZ + depth);
    }

    /** First standable 2-block-tall gap at or above fromY. */
    public static double rescueY(World w, double x, double z, double fromY) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (w.getBlock(bx, 100, bz) == -1) return Math.max(fromY, 100);
        int startY = Math.max(1, Math.min(250, (int) Math.floor(fromY)));
        for (int y = startY; y < 252; y++)
            if (w.isSolid(bx, y - 1, bz) && !w.isSolid(bx, y, bz) && !w.isSolid(bx, y + 1, bz)) return y;
        for (int y = 251; y >= 1; y--) if (w.isSolid(bx, y, bz)) return y + 1.0;
        return 120;
    }

    private static Aabb tryStep(World w, Aabb box, double sx, double sz) {
        for (double lift = 0.1; lift <= 1.05; lift += 0.1) {
            Aabb up = box.move(0, lift, 0);
            if (!clear(w, up)) continue;
            Aabb moved = up.move(sx, 0, sz);
            if (!clear(w, moved)) continue;
            double top = supportTop(w, moved);
            if (Double.isNaN(top)) continue;
            if (up.minY - top > 1.05) continue;
            return new Aabb(moved.minX, top, moved.minZ,
                    moved.minX + (box.maxX - box.minX), top + (box.maxY - box.minY),
                    moved.minZ + (box.maxZ - box.minZ));
        }
        return null;
    }

    private static boolean clear(World w, Aabb b) {
        int x0 = (int) Math.floor(b.minX + SKIN), x1 = (int) Math.floor(b.maxX - SKIN);
        int y0 = (int) Math.floor(b.minY + SKIN), y1 = (int) Math.floor(b.maxY - SKIN);
        int z0 = (int) Math.floor(b.minZ + SKIN), z1 = (int) Math.floor(b.maxZ - SKIN);
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++)
            if (w.isSolid(x, y, z)) return false;
        return true;
    }

    private static List<Aabb> gather(World w, Aabb b, double dx, double dy, double dz) {
        int x0 = (int) Math.floor(b.minX + Math.min(dx, 0) - SKIN);
        int x1 = (int) Math.floor(b.maxX + Math.max(dx, 0) + SKIN);
        int y0 = (int) Math.floor(b.minY + Math.min(dy, 0) - SKIN);
        int y1 = (int) Math.floor(b.maxY + Math.max(dy, 0) + SKIN);
        int z0 = (int) Math.floor(b.minZ + Math.min(dz, 0) - SKIN);
        int z1 = (int) Math.floor(b.maxZ + Math.max(dz, 0) + SKIN);
        List<Aabb> out = new ArrayList<>(24);
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++)
            if (w.isSolid(x, y, z)) out.add(Aabb.block(x, y, z));
        return out;
    }

    public static double supportTop(World w, Aabb b) {
        int y = (int) Math.floor(b.minY - GROUND_EPS);
        int x0 = (int) Math.floor(b.minX + SKIN), x1 = (int) Math.floor(b.maxX - SKIN);
        int z0 = (int) Math.floor(b.minZ + SKIN), z1 = (int) Math.floor(b.maxZ - SKIN);
        double best = Double.NaN;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            for (int yy = y; yy >= y - 1; yy--) {
                if (w.isSolid(x, yy, z)) {
                    double top = yy + 1.0;
                    if (top <= b.minY + GROUND_EPS && (Double.isNaN(best) || top > best)) best = top;
                    break;
                }
            }
        }
        return best;
    }

    public static boolean isGrounded(World w, Aabb b) {
        double top = supportTop(w, b);
        return !Double.isNaN(top) && Math.abs(b.minY - top) <= GROUND_EPS;
    }

    private Physics() {}
}