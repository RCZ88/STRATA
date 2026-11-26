package bf.phys;

import bf.game.Blocks;
import bf.world.World;

/** Amanatides & Woo voxel DDA. Returns hit voxel + entered face normal. */
public final class Raycast {
    public record Hit(int x, int y, int z, int nx, int ny, int nz, int id) {}

    public static Hit cast(World w, double ox, double oy, double oz,
                           double dx, double dy, double dz, double maxDist) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tdx = Math.abs(1 / dx), tdy = Math.abs(1 / dy), tdz = Math.abs(1 / dz);
        double tmx = dx == 0 ? Double.POSITIVE_INFINITY : (sx > 0 ? (x + 1 - ox) : (ox - x)) * tdx;
        double tmy = dy == 0 ? Double.POSITIVE_INFINITY : (sy > 0 ? (y + 1 - oy) : (oy - y)) * tdy;
        double tmz = dz == 0 ? Double.POSITIVE_INFINITY : (sz > 0 ? (z + 1 - oz) : (oz - z)) * tdz;
        int nx = 0, ny = 0, nz = 0;
        double t = 0;

        for (int i = 0; i < 256; i++) {
            int b = w.getBlock(x, y, z);
            if (b == -1) return null;
            if (b != Blocks.AIR && !Blocks.liquid(b)) return new Hit(x, y, z, nx, ny, nz, b);
            if (tmx < tmy && tmx < tmz) { x += sx; t = tmx; tmx += tdx; nx = -sx; ny = 0; nz = 0; }
            else if (tmy < tmz)         { y += sy; t = tmy; tmy += tdy; nx = 0; ny = -sy; nz = 0; }
            else                        { z += sz; t = tmz; tmz += tdz; nx = 0; ny = 0; nz = -sz; }
            if (t > maxDist) return null;
        }
        return null;
    }
    private Raycast() {}
}