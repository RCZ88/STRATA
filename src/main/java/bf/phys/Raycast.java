package bf.phys;

import bf.game.Blocks;
import bf.world.ShapeMesher;
import bf.world.World;

import java.util.List;

/** DDA voxel raycast. Targets breakable blocks; skips air and liquids.
 *  Phase 9: shaped cells raycast against their ACTUAL sub-block AABBs - the
 *  selection box fits the form (click through the empty half of a stair). */
public final class Raycast {

    public static final class Hit {
        private final int x, y, z;
        private final double nx, ny, nz;
        private final int bid;

        public Hit(int x, int y, int z, double nx, double ny, double nz, int bid) {
            this.x = x; this.y = y; this.z = z;
            this.nx = nx; this.ny = ny; this.nz = nz;
            this.bid = bid;
        }

        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }
        public int nx() { return (int) nx; }
        public int ny() { return (int) ny; }
        public int nz() { return (int) nz; }
        public double ndx() { return nx; }
        public double ndy() { return ny; }
        public double ndz() { return nz; }
        public int id() { return bid; }
    }

    private Raycast() { }

    public static Hit cast(World w, double ox, double oy, double oz,
                           double dx, double dy, double dz, double maxDist) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) return null;
        dx /= len; dy /= len; dz /= len;

        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        double stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        double tDeltaX = Math.abs(dx) < 1e-9 ? Double.MAX_VALUE : Math.abs(1.0 / dx);
        double tDeltaY = Math.abs(dy) < 1e-9 ? Double.MAX_VALUE : Math.abs(1.0 / dy);
        double tDeltaZ = Math.abs(dz) < 1e-9 ? Double.MAX_VALUE : Math.abs(1.0 / dz);
        double tMaxX = tDeltaX * (dx > 0 ? (x + 1 - ox) : (ox - x));
        double tMaxY = tDeltaY * (dy > 0 ? (y + 1 - oy) : (oy - y));
        double tMaxZ = tDeltaZ * (dz > 0 ? (z + 1 - oz) : (oz - z));
        if (Double.isNaN(tMaxX)) tMaxX = Double.MAX_VALUE;
        if (Double.isNaN(tMaxY)) tMaxY = Double.MAX_VALUE;
        if (Double.isNaN(tMaxZ)) tMaxZ = Double.MAX_VALUE;

        double t = 0;
        double nx = 0, ny = 0, nz = 0;
        while (t <= maxDist) {
            int id = w.getBlock(x, y, z);
            if (id > 0 && !Blocks.liquid(id)) {
                int shape = w.shapeAt(x, y, z);
                if (shape == 0) {
                    // Wave 3: fractional natural cells - exact slab test against
                    // the squat [y, y+steps/8] box; a ray through the air above a
                    // 2/8 surface passes on to the next DDA cell instead of
                    // stopping on the ghost full cube.
                    int steps = w.fracStepsAt(x, y, z);
                    if (steps < 8 && Blocks.isNatural(id)) {
                        float h = steps / 8.0f;
                        double hitT = slabHit(new Aabb(x, y, z, x + 1, y + h, z + 1),
                                ox, oy, oz, dx, dy, dz, maxDist);
                        if (hitT >= 0)
                            return new Hit(x, y, z, nx, ny, nz, id);
                        // missed the squat box -> continue the DDA through the gap
                    } else {
                        return new Hit(x, y, z, nx, ny, nz, id);
                    }
                } else {
                    // Phase 9: partial block - hit only if the ray crosses one of
                    // its sub-block AABBs; otherwise the ray passes through the gap
                    double hitT = shapeHit(w, x, y, z, shape, ox, oy, oz, dx, dy, dz, maxDist);
                    if (hitT >= 0)
                        return new Hit(x, y, z, nx, ny, nz, id);
                }
            }
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                x += (int) stepX; t = tMaxX; tMaxX += tDeltaX; nx = -stepX; ny = 0; nz = 0;
            } else if (tMaxY < tMaxZ) {
                y += (int) stepY; t = tMaxY; tMaxY += tDeltaY; nx = 0; ny = -stepY; nz = 0;
            } else {
                z += (int) stepZ; t = tMaxZ; tMaxZ += tDeltaZ; nx = 0; ny = 0; nz = -stepZ;
            }
            if (y < -2 || y > bf.world.Chunk.SY + 2) break;
        }
        return null;
    }

    /** Ray-vs-shape-boxes slab test; returns entry t or -1 when the ray misses
     *  every box of the form (the empty part of the cell). */
    private static double shapeHit(World w, int x, int y, int z, int shape,
                                   double ox, double oy, double oz,
                                   double dx, double dy, double dz, double maxDist) {
        List<Aabb> boxes = ShapeMesher.worldBoxes(x, y, z, shape);
        double best = Double.MAX_VALUE;
        for (Aabb b : boxes) {
            double t0 = slabHit(b, ox, oy, oz, dx, dy, dz, maxDist);
            if (t0 >= 0 && t0 < best) best = t0;
        }
        return best == Double.MAX_VALUE ? -1 : best;
    }

    /** Ray-vs-AABB slab test; returns the entry t or -1 on miss. Wave 3: also
     *  serves the fractional natural cells' squat box. */
    private static double slabHit(Aabb b, double ox, double oy, double oz,
                                  double dx, double dy, double dz, double maxDist) {
        double t0 = 0, t1 = maxDist;
        // X slab
        if (Math.abs(dx) < 1e-9) { if (ox < b.x1 || ox > b.x2) return -1; }
        else {
            double ta = (b.x1 - ox) / dx, tb = (b.x2 - ox) / dx;
            if (ta > tb) { double tmp = ta; ta = tb; tb = tmp; }
            t0 = Math.max(t0, ta); t1 = Math.min(t1, tb);
            if (t0 > t1) return -1;
        }
        // Y slab
        if (Math.abs(dy) < 1e-9) { if (oy < b.y1 || oy > b.y2) return -1; }
        else {
            double ta = (b.y1 - oy) / dy, tb = (b.y2 - oy) / dy;
            if (ta > tb) { double tmp = ta; ta = tb; tb = tmp; }
            t0 = Math.max(t0, ta); t1 = Math.min(t1, tb);
            if (t0 > t1) return -1;
        }
        // Z slab
        if (Math.abs(dz) < 1e-9) { if (oz < b.z1 || oz > b.z2) return -1; }
        else {
            double ta = (b.z1 - oz) / dz, tb = (b.z2 - oz) / dz;
            if (ta > tb) { double tmp = ta; ta = tb; tb = tmp; }
            t0 = Math.max(t0, ta); t1 = Math.min(t1, tb);
            if (t0 > t1) return -1;
        }
        return t0;
    }
}
