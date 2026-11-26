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

    private static boolean isBuried(World w, Aabb b) {
        double mx = (b.minX + b.maxX) * 0.5, my = (b.minY + b.maxY) * 0.5, mz = (b.minZ + b.maxZ) * 0.5;
        double[][] pts = {
            {b.minX, b.minY, b.minZ}, {b.maxX, b.minY, b.minZ},
            {b.minX, b.minY, b.maxZ}, {b.maxX, b.minY, b.maxZ},
            {b.minX, b.maxY, b.minZ}, {b.maxX, b.maxY, b.minZ},
            {b.minX, b.maxY, b.maxZ}, {b.maxX, b.maxY, b.maxZ}, {mx, my, mz}};
        for (double[] q : pts)
            if (!w.isSolid((int) Math.floor(q[0]), (int) Math.floor(q[1]), (int) Math.floor(q[2]))) return false;
        return true;
    }

    public static Result move(World w, Aabb start, double vx, double vy, double vz, boolean stepAssist) {
        if (w.smooth) return moveSmooth(w, start, vx, vy, vz, stepAssist);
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

        if (isBuried(w, box)) {
            Aabb dep = depenetrate(w, box);
            r.depDelta = dep.minY - box.minY;
            if (dep.minY != box.minY) r.rescued = true;
            box = dep;
        }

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

    private static final double[][] SOFF = {
        {0,0,0},{1,0,0},{0,0,1},{1,0,1},{0,1,0},{1,1,0},{0,1,1},{1,1,1},
        {0.5,0,0.5},{0.5,0.5,0.5},{0.5,1,0.5},{0.5,0.25,0.5},{0.5,0.75,0.5}
    };
    private static boolean hits(World w, Aabb b) {
        double bw = b.maxX - b.minX, bh = b.maxY - b.minY, bd = b.maxZ - b.minZ;
        for (double[] o : SOFF)
            if (w.fieldAt(b.minX + o[0]*bw, b.minY + o[1]*bh, b.minZ + o[2]*bd) < 0f) return true;
        return false;
    }
    private static double safeFrac(World w, Aabb b, double dx, double dy, double dz) {
        double lo = 0, hi = 1;
        for (int i = 0; i < 10; i++) {
            double mid = (lo + hi) * 0.5;
            if (hits(w, b.move(dx*mid, dy*mid, dz*mid))) hi = mid; else lo = mid;
        }
        return lo;
    }
    public static Result moveSmooth(World w, Aabb start, double vx, double vy, double vz, boolean stepAssist) {
        Result r = new Result();
        Aabb box = start;
        final double bw = box.maxX-box.minX, bh = box.maxY-box.minY, bd = box.maxZ-box.minZ;
        double cx = box.minX+bw/2, cz = box.minZ+bd/2;
        if (w.getBlock((int)Math.floor(cx), 100, (int)Math.floor(cz)) == -1) {
            r.x=cx; r.y=box.minY; r.z=cz; r.grounded=true; r.rescued=true; return r;
        }
        if (box.minY < VOID_Y) {
            double ry = rescueY(w, cx, cz, 120);
            box = new Aabb(box.minX, ry, box.minZ, box.minX+bw, ry+bh, box.minZ+bd);
            vy = 0; r.rescued = true;
        }
        if (hits(w, box)) {
            for (double up = 0.1; up < 8; up += 0.1)
                if (!hits(w, box.move(0, up, 0))) { box = box.move(0, up, 0); r.rescued = true; break; }
        }
        int steps = Math.max(1, Math.min(32,
            (int) Math.ceil(Math.max(Math.abs(vx), Math.max(Math.abs(vy), Math.abs(vz))) / MAX_STEP)));
        double sx=vx/steps, sy=vy/steps, sz=vz/steps;
        boolean hitX=false, hitY=false, hitZ=false;
        for (int s = 0; s < steps; s++) {
            if (sy != 0) {
                double f = hits(w, box.move(0,sy,0)) ? safeFrac(w,box,0,sy,0) : 1.0;
                if (f < 1.0) hitY = true;
                box = box.move(0, sy * Math.max(0, f - 0.02), 0);
            }
            if (sx != 0) {
                double f = hits(w, box.move(sx,0,0)) ? safeFrac(w,box,sx,0,0) : 1.0;
                if (f < 1.0) hitX = true;
                box = box.move(sx * Math.max(0, f - 0.02), 0, 0);
            }
            if (sz != 0) {
                double f = hits(w, box.move(0,0,sz)) ? safeFrac(w,box,0,0,sz) : 1.0;
                if (f < 1.0) hitZ = true;
                box = box.move(0, 0, sz * Math.max(0, f - 0.02));
            }
            if (hitY && sy < 0) sy = 0;
        }
        r.x=box.minX+bw/2; r.y=box.minY; r.z=box.minZ+bd/2;
        r.vx=hitX?0:vx; r.vy=hitY?0:vy; r.vz=hitZ?0:vz;
        r.hitX=hitX; r.hitY=hitY; r.hitZ=hitZ;
        r.grounded = hits(w, box.move(0, -(GROUND_EPS + 0.04), 0));
        if (r.grounded && r.vy <= 0) r.vy = 0;
        return r;
    }

    private Physics() {}
}