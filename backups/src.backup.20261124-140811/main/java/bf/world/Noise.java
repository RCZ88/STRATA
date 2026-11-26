package bf.world;

import java.util.Random;

/** Seeded improved Perlin noise (2D/3D) + fBm + deterministic column hashing. */
public final class Noise {
    private final int[] p = new int[512];

    public Noise(long seed) {
        Random r = new Random(seed);
        int[] t = new int[256];
        for (int i = 0; i < 256; i++) t[i] = i;
        for (int i = 255; i > 0; i--) { int j = r.nextInt(i + 1); int tmp = t[i]; t[i] = t[j]; t[j] = tmp; }
        for (int i = 0; i < 512; i++) p[i] = t[i & 255];
    }

    private static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    private static double g2(int h, double x, double y) {
        return switch (h & 7) {
            case 0 -> x + y; case 1 -> -x + y; case 2 -> x - y; case 3 -> -x - y;
            case 4 -> x; case 5 -> -x; case 6 -> y; default -> -y;
        };
    }

    private static double g3(int h, double x, double y, double z) {
        int hh = h & 15;
        double u = hh < 8 ? x : y;
        double v = hh < 4 ? y : (hh == 12 || hh == 14 ? x : z);
        return ((hh & 1) == 0 ? u : -u) + ((hh & 2) == 0 ? v : -v);
    }

    public double n2(double x, double y) {
        int X = (int) Math.floor(x) & 255, Y = (int) Math.floor(y) & 255;
        x -= Math.floor(x); y -= Math.floor(y);
        double u = fade(x), v = fade(y);
        int A = p[X] + Y, B = p[X + 1] + Y;
        return lerp(lerp(g2(p[A], x, y), g2(p[B], x - 1, y), u),
                lerp(g2(p[A + 1], x, y - 1), g2(p[B + 1], x - 1, y - 1), u), v);
    }

    public double n3(double x, double y, double z) {
        int X = (int) Math.floor(x) & 255, Y = (int) Math.floor(y) & 255, Z = (int) Math.floor(z) & 255;
        x -= Math.floor(x); y -= Math.floor(y); z -= Math.floor(z);
        double u = fade(x), v = fade(y), w = fade(z);
        int A = p[X] + Y, AA = p[A] + Z, AB = p[A + 1] + Z;
        int B = p[X + 1] + Y, BA = p[B] + Z, BB = p[B + 1] + Z;
        return lerp(
                lerp(lerp(g3(p[AA], x, y, z), g3(p[BA], x - 1, y, z), u),
                        lerp(g3(p[AB], x, y - 1, z), g3(p[BB], x - 1, y - 1, z), u), v),
                lerp(lerp(g3(p[AA + 1], x, y, z - 1), g3(p[BA + 1], x - 1, y, z - 1), u),
                        lerp(g3(p[AB + 1], x, y - 1, z - 1), g3(p[BB + 1], x - 1, y - 1, z - 1), u), v), w);
    }

    public double fbm2(double x, double y, int octaves) {
        double sum = 0, amp = 1, freq = 1, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amp * n2(x * freq, y * freq);
            norm += amp; amp *= 0.5; freq *= 2;
        }
        return sum / norm;
    }

    /** Deterministic per-column hash in [0,1). Used for trees/bedrock so features are chunk-independent. */
    public static double hash01(long seed, long x, long z, long salt) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL
                + z * 0x165667B19E3779F9L + salt * 0xD6E8FEB86659FD93L;
        h ^= h >>> 30; h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 27; h *= 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * (1.0 / 9007199254740992.0);
    }
}