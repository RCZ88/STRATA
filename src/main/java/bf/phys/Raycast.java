package bf.phys;

import bf.game.Blocks;
import bf.world.World;

/** DDA voxel raycast. Targets breakable blocks; skips air and liquids. */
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
                return new Hit(x, y, z, nx, ny, nz, id);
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
}
