package bf.world;

import bf.game.Blocks;

import java.util.Arrays;
import java.util.Random;

/** Pure terrain generation: no world/map access, safe on worker threads. */
public final class WorldGen {
    public static final int SEA = 62;
    private static final String[] BIOMES = {"Plains", "Forest", "Desert", "Snowy Plains", "Mountains", "Swamp", "Savanna", "Taiga", "Mesa", "Ocean"};

    private final long seed;
    private final Noise n;

    public WorldGen(long seed) { this.seed = seed; this.n = new Noise(seed); }

    private static double smoothstep(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    public int heightAt(int x, int z) {
        double cont = n.fbm2(x * 0.0016, z * 0.0016, 4);
        double hills = n.fbm2(x * 0.009 + 100, z * 0.009 - 100, 3);
        double mask = smoothstep(0.25, 0.7, n.fbm2(x * 0.0022 + 900, z * 0.0022 + 900, 3));
        double ridge = 1 - Math.abs(n.n2(x * 0.0052 - 400, z * 0.0052 + 400));
        ridge *= ridge;
        double h = 66 + cont * 20 + hills * 8 + mask * ridge * 95;
        return Math.max(5, Math.min(250, (int) h));
    }

    public int biomeAt(int x, int z, int h) {
        if (h >= 124) return 4; // Mountains
        if (h <= 58) return 9; // Ocean
        double temp = n.fbm2(x * 0.0013 + 3000, z * 0.0013 + 3000, 2);
        double humid = n.fbm2(x * 0.0017 - 3000, z * 0.0017 - 3000, 2);
        double weird = n.fbm2(x * 0.0009 + 5000, z * 0.0009 + 5000, 2);
        
        if (temp > 0.35 && humid < 0.05) return 2; // Desert
        if (temp < -0.4) return 3; // Snowy Plains
        if (humid > 0.35 && temp > 0.1) return 5; // Swamp
        if (temp > 0.3 && humid < 0.2) return 6; // Savanna
        if (temp < -0.1 && humid > 0.15) return 7; // Taiga
        if (weird > 0.4 && temp > 0.2) return 8; // Mesa
        if (humid > 0.2) return 1; // Forest
        return 0; // Plains
    }

    public String biomeName(int x, int z) { return BIOMES[biomeAt(x, z, heightAt(x, z))]; }

    public void generate(Chunk c) {
        byte[] b = c.blocks;
        int[] hs = new int[256], bio = new int[256];
        int bx = c.cx * 16, bz = c.cz * 16;

        for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
            int wx = bx + lx, wz = bz + lz;
            int h = heightAt(wx, wz);
            int biome = biomeAt(wx, wz, h);
            hs[lz * 16 + lx] = h; bio[lz * 16 + lx] = biome;

            int top, sub;
            switch (biome) {
                case 2 -> { top = Blocks.SAND; sub = Blocks.SAND; }
                case 3 -> { top = Blocks.SNOW_GRASS; sub = Blocks.DIRT; }
                case 4 -> { top = h >= 138 ? Blocks.SNOW_GRASS : Blocks.STONE; sub = Blocks.STONE; }
                case 5 -> { top = Blocks.GRASS; sub = Blocks.DIRT; } // Swamp
                case 6 -> { top = Blocks.GRASS; sub = Blocks.DIRT; } // Savanna
                case 7 -> { top = Blocks.DIRT; sub = Blocks.DIRT; } // Taiga
                case 8 -> { top = Blocks.RED_SAND; sub = Blocks.SANDSTONE; } // Mesa
                case 9 -> { top = Blocks.SAND; sub = Blocks.SAND; } // Ocean
                default -> { top = Blocks.GRASS; sub = Blocks.DIRT; }
            }
            if (h <= SEA + 1 && biome != 4) { top = Blocks.SAND; sub = Blocks.SAND; }

            for (int y = 0; y < 256; y++) {
                int id = Blocks.AIR;
                if (y == 0 || (y <= 2 && Noise.hash01(seed, wx, wz * 31 + y, 41) < 0.5)) id = Blocks.BEDROCK;
                else if (y < h - 3) id = Blocks.STONE;
                else if (y < h) id = sub;
                else if (y == h) id = top;
                else if (y <= SEA) id = Blocks.WATER;

                // Caves: spaghetti tunnels (two 3D noises near zero) + deep caverns
                if (id != Blocks.AIR && id != Blocks.BEDROCK && id != Blocks.WATER && y >= 5 && y <= h) {
                    double t1 = n.n3(wx * 0.016, y * 0.024, wz * 0.016);
                    double t2 = n.n3(wx * 0.016 + 555.5, y * 0.024 + 555.5, wz * 0.016 - 555.5);
                    boolean carve = t1 * t1 + t2 * t2 < 0.012;
                    if (!carve && y < 48) carve = n.n3(wx * 0.008 + 900.1, y * 0.016, wz * 0.008 - 900.1) > 0.62;
                    if (carve) id = Blocks.AIR;
                }
                b[Chunk.idx(lx, y, lz)] = (byte) id;
            }
        }

        // Ore veins (deterministic per chunk)
        Random r = new Random(seed ^ (Chunk.key(c.cx, c.cz) * 0x9E3779B97F4A7C15L));
        vein(b, r, Blocks.COAL_ORE, 18, 8, 120, 12);
        vein(b, r, Blocks.IRON_ORE, 10, 6, 64, 8);
        vein(b, r, Blocks.GOLD_ORE, 2, 6, 32, 7);
        vein(b, r, Blocks.DIAMOND_ORE, 1, 4, 16, 6);
        vein(b, r, Blocks.REDSTONE_ORE, 4, 4, 16, 7);
        vein(b, r, Blocks.LAPIS_ORE, 1, 8, 32, 6);
        vein(b, r, Blocks.GRAVEL, 6, 10, 80, 22);

        // Trees: decide per-column over a margin so canopies cross chunk borders seamlessly
        for (int tz = -3; tz < 19; tz++) for (int tx = -3; tx < 19; tx++) {
            int wx = bx + tx, wz = bz + tz;
            // Only place trees when trunk base is within this chunk
            if (tx < 0 || tx >= 16 || tz < 0 || tz >= 16) continue;
            if (Noise.hash01(seed, wx, wz, 777) >= 0.02) continue;
            int h = heightAt(wx, wz);
            if (h <= SEA + 1) continue;
            int biome = biomeAt(wx, wz, h);
            double density = biome == 1 ? 0.02 : biome == 0 ? 0.002 : 0;
            if (Noise.hash01(seed, wx, wz, 777) >= density) continue;
            int trunk = 4 + (int) (Noise.hash01(seed, wx, wz, 778) * 3);
            setLocal(b, tx, h, tz, Blocks.DIRT);
            for (int dy = trunk - 2; dy <= trunk + 1; dy++) {
                int rad = dy >= trunk ? 1 : 2;
                for (int ox = -rad; ox <= rad; ox++) for (int oz = -rad; oz <= rad; oz++) {
                    boolean corner = Math.abs(ox) == rad && Math.abs(oz) == rad;
                    if (corner && (dy >= trunk || Noise.hash01(seed, wx + ox, wz + oz, 779 + dy) < 0.5)) continue;
                    int yy = h + 1 + dy;
                    if (getLocal(b, tx + ox, yy, tz + oz) == Blocks.AIR)
                        setLocal(b, tx + ox, yy, tz + oz, Blocks.LEAVES);
                }
            }
            for (int dy = 0; dy < trunk; dy++) setLocal(b, tx, h + 1 + dy, tz, Blocks.LOG);
        }

        // Heightmap
        for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
            int top = 0;
            for (int y = 255; y >= 0; y--) {
                if (Blocks.solid(b[Chunk.idx(lx, y, lz)] & 0xFF)) { top = y; break; }
            }
            c.height[lz * 16 + lx] = top;
        }

        // Local skylight: vertical beams, then intra-chunk BFS (border equalization happens on main thread)
        int[] q = new int[1 << 16];
        int head = 0, tail = 0;
        for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
            int l = 15;
            for (int y = 255; y >= 0; y--) {
                int i = Chunk.idx(lx, y, lz);
                int op = Blocks.opacity(b[i] & 0xFF);
                if (op >= 15) l = 0; else l = Math.max(0, l - op);
                c.sky[i] = (byte) l;
                if (l > 1) { if (tail == q.length) q = Arrays.copyOf(q, q.length * 2); q[tail++] = i; }
            }
        }
        while (head < tail) {
            int i = q[head++];
            int l = c.sky[i];
            if (l <= 1) continue;
            int x = i & 15, z = (i >> 4) & 15, y = i >> 8;
            for (int d = 0; d < 6; d++) {
                int nx = x + DX[d], ny = y + DY[d], nz = z + DZ[d];
                if (nx < 0 || nx > 15 || nz < 0 || nz > 15 || ny < 0 || ny > 255) continue;
                int ni = Chunk.idx(nx, ny, nz);
                int op = Blocks.opacity(b[ni] & 0xFF);
                if (op >= 15) continue;
                int nl = l - Math.max(1, op);
                if (nl > c.sky[ni]) {
                    c.sky[ni] = (byte) nl;
                    if (tail == q.length) q = Arrays.copyOf(q, q.length * 2);
                    q[tail++] = ni;
                }
            }
        }
    }

    // ================= U1 / M3.1 — pure SDF corner sampler (additive) =================
    // Block-emission path above is UNTOUCHED (D3: block grid stays authoritative).

    /** Surface warp amplitude in blocks. 0 = pure heightfield, higher = overhangs/arches. */
    public static float WARP_AMP = 1.5f;
    /** Vertical band around the surface where warp is evaluated (cost guard). */
    public static final float WARP_BAND = 6.0f;
    /** Conservative Lipschitz scale — under-stepping is safe for sphere tracing. */
    public static final float LIPSCHITZ = 0.5f;
    /** Matches the block generator's spaghetti-cave threshold exactly (coherence). */
    private static final double CAVE_R = Math.sqrt(0.012);

    /** Standalone form — computes the column height itself. */
    public float cornerDensity(int wx, int wy, int wz) {
        return cornerDensity(wx, wy, wz, heightAt(wx, wz));
    }

    /** Height-cached form — used by DensityField.generate. d < 0 = solid. */
    public float cornerDensity(int wx, int wy, int wz, int h) {
        // Cell y spans corners [y, y+1]. Highest solid cell is h, so the
        // surface (its TOP) is at h+1 — not h. Block grid stays authoritative.
        double surface = h + 1.0;
        double d = wy - surface;

        double dy = Math.abs(wy - surface);
        if (dy <= WARP_BAND) {
            double fall = 1.0 - smoothstep(0.0, WARP_BAND, dy);
            d -= fbm3(wx * 0.030, wy * 0.050, wz * 0.030, 2) * WARP_AMP * fall;
        }

        if (d < 0.0 && wy >= 5) {
            double t1 = n.n3(wx * 0.016, wy * 0.024, wz * 0.016);
            double t2 = n.n3(wx * 0.016 + 555.5, wy * 0.024 + 555.5, wz * 0.016 - 555.5);
            double cave = (Math.sqrt(t1 * t1 + t2 * t2) - CAVE_R) * 40.0;
            if (wy < 48) {
                double cav = n.n3(wx * 0.008 + 900.1, wy * 0.016, wz * 0.008 - 900.1);
                cave = Math.min(cave, (0.62 - cav) * 40.0);
            }
            d = Math.max(d, -cave);   // CSG subtract the cave union
        }

        return (float) (d * LIPSCHITZ);
    }

    private double fbm3(double x, double y, double z, int octaves) {
        double sum = 0, amp = 1, freq = 1, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amp * n.n3(x * freq, y * freq, z * freq);
            norm += amp; amp *= 0.5; freq *= 2;
        }
        return sum / norm;
    }
    // ============================== end U1 block ==============================
    private static final int[] DX = {1, -1, 0, 0, 0, 0}, DY = {0, 0, 1, -1, 0, 0}, DZ = {0, 0, 0, 0, 1, -1};

    private static void vein(byte[] b, Random r, int id, int tries, int minY, int maxY, int size) {
        for (int t = 0; t < tries; t++) {
            int x = r.nextInt(16), y = minY + r.nextInt(maxY - minY), z = r.nextInt(16);
            for (int i = 0; i < size; i++) {
                if (x >= 0 && x < 16 && z >= 0 && z < 16 && y >= 0 && y < 256) {
                    int idx = Chunk.idx(x, y, z);
                    if ((b[idx] & 0xFF) == Blocks.STONE) b[idx] = (byte) id;
                }
                x += r.nextInt(3) - 1; y += r.nextInt(3) - 1; z += r.nextInt(3) - 1;
            }
        }
    }

    private static int getLocal(byte[] b, int x, int y, int z) {
        if (x < 0 || x > 15 || z < 0 || z > 15 || y < 0 || y > 255) return Blocks.AIR;
        return b[Chunk.idx(x, y, z)] & 0xFF;
    }

    private static void setLocal(byte[] b, int x, int y, int z, int id) {
        if (x < 0 || x > 15 || z < 0 || z > 15 || y < 0 || y > 255) return;
        b[Chunk.idx(x, y, z)] = (byte) id;
    }
}