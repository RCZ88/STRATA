package bf.util;

/** Deterministic gradient/value noise + fbm. All world gen flows through here. */
public final class Noise {
    private final long seed;

    public Noise(long seed) { this.seed = seed; }

    private static long mix(long a) {
        a ^= a >>> 33; a *= 0xff51afd7ed558ccdL;
        a ^= a >>> 33; a *= 0xc4ceb9fe1a85ec53L;
        a ^= a >>> 33; return a;
    }

    private static long hcomb(long s, long x, long y, long z, int salt) {
        return mix(s ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL)
                ^ (z * 0x165667B19E3779F9L) ^ ((long) salt * 0x27D4EB2F165667C5L));
    }

    private long h2(int xi, int yi, int salt) { return hcomb(seed, xi, yi, 0, salt); }
    private long h3(int xi, int yi, int zi, int salt) { return hcomb(seed, xi, yi, zi, salt); }

    private static double f01(long h) { return (double) ((h >>> 40) & 0xFFFFFF) / 16777215.0; }
    private static double s(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    /** Smooth value noise in [-1,1]. */
    public double value2(double x, double y, int salt) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = s(x - x0), fy = s(y - y0);
        double a = f01(h2(x0, y0, salt)) * 2 - 1,     b = f01(h2(x0 + 1, y0, salt)) * 2 - 1;
        double c = f01(h2(x0, y0 + 1, salt)) * 2 - 1, d = f01(h2(x0 + 1, y0 + 1, salt)) * 2 - 1;
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fy);
    }

    /** Smooth value noise in [-1,1]. */
    public double value3(double x, double y, double z, int salt) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double fx = s(x - x0), fy = s(y - y0), fz = s(z - z0);
        double n000 = f01(h3(x0, y0, z0, salt)) * 2 - 1,         n100 = f01(h3(x0 + 1, y0, z0, salt)) * 2 - 1;
        double n010 = f01(h3(x0, y0 + 1, z0, salt)) * 2 - 1,     n110 = f01(h3(x0 + 1, y0 + 1, z0, salt)) * 2 - 1;
        double n001 = f01(h3(x0, y0, z0 + 1, salt)) * 2 - 1,     n101 = f01(h3(x0 + 1, y0, z0 + 1, salt)) * 2 - 1;
        double n011 = f01(h3(x0, y0 + 1, z0 + 1, salt)) * 2 - 1, n111 = f01(h3(x0 + 1, y0 + 1, z0 + 1, salt)) * 2 - 1;
        return lerp(
            lerp(lerp(n000, n100, fx), lerp(n010, n110, fx), fy),
            lerp(lerp(n001, n101, fx), lerp(n011, n111, fx), fy), fz);
    }

    private static double g2(long h, double dx, double dy) {
        int g = (int) ((h >>> 8) & 15);
        double u = (g & 1) == 0 ? dx : dy;
        double v = (g & 2) == 0 ? dy : dx;
        return (u + ((g & 4) != 0 ? -v : v)) * 0.70710678;
    }

    // classic Perlin 12 edge gradients, scaled so fbm spans ~[-1,1]
    // (the old g3 produced ~0.1 amplitude -> 42% of all cells matched the
    //  cave-tunnel condition and the whole world generated hollow)
    private static final double G3 = 2.5;
    private static double g3(long h, double dx, double dy, double dz) {
        int g = (int) ((h >>> 8) & 31) % 12;
        double d;
        switch (g) {
            case 0 -> d = dx + dy;
            case 1 -> d = -dx + dy;
            case 2 -> d = dx - dy;
            case 3 -> d = -dx - dy;
            case 4 -> d = dx + dz;
            case 5 -> d = -dx + dz;
            case 6 -> d = dx - dz;
            case 7 -> d = -dx - dz;
            case 8 -> d = dy + dz;
            case 9 -> d = -dy + dz;
            case 10 -> d = dy - dz;
            default -> d = -dy - dz;
        }
        return d * G3;
    }

    /** Perlin-style gradient noise in [-1,1]. */
    public double grad2(double x, double y, int salt) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = x - x0, fy = y - y0;
        double u = s(fx), v = s(fy);
        double a = g2(h2(x0, y0, salt), fx, fy),         b = g2(h2(x0 + 1, y0, salt), fx - 1, fy);
        double c = g2(h2(x0, y0 + 1, salt), fx, fy - 1), d = g2(h2(x0 + 1, y0 + 1, salt), fx - 1, fy - 1);
        return lerp(lerp(a, b, u), lerp(c, d, u), v) * 1.6;
    }

    /** Perlin-style gradient noise in [-1,1]. */
    public double grad3(double x, double y, double z, int salt) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double fx = x - x0, fy = y - y0, fz = z - z0;
        double u = s(fx), v = s(fy), w = s(fz);
        double n000 = g3(h3(x0, y0, z0, salt), fx, fy, fz);
        double n100 = g3(h3(x0 + 1, y0, z0, salt), fx - 1, fy, fz);
        double n010 = g3(h3(x0, y0 + 1, z0, salt), fx, fy - 1, fz);
        double n110 = g3(h3(x0 + 1, y0 + 1, z0, salt), fx - 1, fy - 1, fz);
        double n001 = g3(h3(x0, y0, z0 + 1, salt), fx, fy, fz - 1);
        double n101 = g3(h3(x0 + 1, y0, z0 + 1, salt), fx - 1, fy, fz - 1);
        double n011 = g3(h3(x0, y0 + 1, z0 + 1, salt), fx, fy - 1, fz - 1);
        double n111 = g3(h3(x0 + 1, y0 + 1, z0 + 1, salt), fx - 1, fy - 1, fz - 1);
        return lerp(
            lerp(lerp(n000, n100, u), lerp(n010, n110, u), v),
            lerp(lerp(n001, n101, u), lerp(n011, n111, u), v), w) * 0.9;
    }

    public double fbm2(double x, double y, int salt, int oct) { return fbm2(x, y, salt, oct, 2.0, 0.5); }
    public double fbm2(double x, double y, int salt, int oct, double lac, double gain) {
        double amp = 1, freq = 1, sum = 0, norm = 0;
        for (int i = 0; i < oct; i++) {
            sum += grad2(x * freq, y * freq, salt + i * 17) * amp;
            norm += amp; amp *= gain; freq *= lac;
        }
        return sum / norm;
    }

    public double fbm3(double x, double y, double z, int salt, int oct) {
        double amp = 1, freq = 1, sum = 0, norm = 0;
        for (int i = 0; i < oct; i++) {
            sum += grad3(x * freq, y * freq, z * freq, salt + i * 17) * amp;
            norm += amp; amp *= 0.5; freq *= 2.0;
        }
        return sum / norm;
    }

    /** Ridged multifractal in [0,1] - sharp mountain crests. */
    public double ridged2(double x, double y, int salt, int oct) {
        double amp = 1, freq = 1, sum = 0, norm = 0;
        for (int i = 0; i < oct; i++) {
            double n = 1.0 - Math.abs(grad2(x * freq, y * freq, salt + i * 17));
            sum += n * n * amp; norm += amp; amp *= 0.5; freq *= 2.0;
        }
        return sum / norm;
    }

    /** One-dimensional value noise (rivers etc.). */
    public double value1(double x, int salt) {
        int x0 = (int) Math.floor(x);
        double fx = s(x - x0);
        double a = f01(h2(x0, 0, salt)) * 2 - 1, b = f01(h2(x0 + 1, 0, salt)) * 2 - 1;
        return lerp(a, b, fx);
    }
}
