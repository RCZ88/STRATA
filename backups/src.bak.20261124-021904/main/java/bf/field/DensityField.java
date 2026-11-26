package bf.field;

import bf.world.WorldGen;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-chunk corner-lattice SDF. d < 0 = solid.
 * Base = pure WorldGen. Edits = cell overrides replicated to the 1-ring,
 * so both chunks compute identical border vertices (watertight).
 */
public final class DensityField {

    public static final int LX = 17, LY = 257, LZ = 17;
    public static final int SAMPLES = LX * LY * LZ;
    public static final float CLAMP = 4.0f;

    public final int cx, cz;
    private final short[] d = new short[SAMPLES];
    /** WORLD cell key -> solid. Shared with neighbours so seams agree. */
    private final Map<Long, Boolean> overrides = new HashMap<>();
    private WorldGen gen;
    private volatile int version;

    public DensityField(int cx, int cz) { this.cx = cx; this.cz = cz; }

    public static int idx(int x, int y, int z) { return (y * LZ + z) * LX + x; }
    private static float clamp(float v) { return v < -CLAMP ? -CLAMP : (v > CLAMP ? CLAMP : v); }
    private static long ck(int x, int y, int z) { return ((long) x << 40) ^ ((long) z << 12) ^ (y & 0xFFFL); }

    public int version() { return version; }
    public void bump() { version++; }
    public int countEdits() { return overrides.size(); }
    public short[] raw() { return d; }

    public void setOverride(int wx, int wy, int wz, boolean solid) {
        overrides.put(ck(wx, wy, wz), solid);
        version++;
    }

    public void setCorner(int x, int y, int z, float v) { d[idx(x, y, z)] = Float.floatToFloat16(clamp(v)); }

    public float sample(int x, int y, int z) {
        if (x < 0) x = 0; else if (x > LX - 1) x = LX - 1;
        if (y < 0) y = 0; else if (y > LY - 1) y = LY - 1;
        if (z < 0) z = 0; else if (z > LZ - 1) z = LZ - 1;
        return Float.float16ToFloat(d[idx(x, y, z)]);
    }

    /** Corner sample in WORLD coords, valid beyond the lattice. Quantised identically everywhere. */
    public float cornerWorld(int wx, int wy, int wz) {
        if (wy < 0) return -CLAMP;
        if (wy >= LY) return CLAMP;
        if (!overrides.isEmpty()) {
            boolean any = false, solid = false;
            for (int ox = -1; ox <= 0; ox++)
                for (int oy = -1; oy <= 0; oy++)
                    for (int oz = -1; oz <= 0; oz++) {
                        Boolean b = overrides.get(ck(wx + ox, wy + oy, wz + oz));
                        if (b != null) { any = true; solid |= b; }
                    }
            if (any) return solid ? -1f : 1f;
        }
        int lx = wx - cx * 16, lz = wz - cz * 16;
        if (lx >= 0 && lx < LX && lz >= 0 && lz < LZ) return Float.float16ToFloat(d[idx(lx, wy, lz)]);
        if (gen == null) return CLAMP;
        return Float.float16ToFloat(Float.floatToFloat16(clamp(gen.cornerDensity(wx, wy, wz))));
    }

    public float sampleTrilin(double wx, double wy, double wz) {
        double fx = wx - cx * 16.0, fy = wy, fz = wz - cz * 16.0;
        fx = Math.max(0, Math.min(LX - 1 - 1e-6, fx));
        fy = Math.max(0, Math.min(LY - 1 - 1e-6, fy));
        fz = Math.max(0, Math.min(LZ - 1 - 1e-6, fz));
        int x0 = (int) fx, y0 = (int) fy, z0 = (int) fz;
        float tx = (float) (fx - x0), ty = (float) (fy - y0), tz = (float) (fz - z0);
        float a = sample(x0, y0, z0)     + (sample(x0 + 1, y0, z0)     - sample(x0, y0, z0)) * tx;
        float b = sample(x0, y0 + 1, z0) + (sample(x0 + 1, y0 + 1, z0) - sample(x0, y0 + 1, z0)) * tx;
        float c = sample(x0, y0, z0 + 1) + (sample(x0 + 1, y0, z0 + 1) - sample(x0, y0, z0 + 1)) * tx;
        float e = sample(x0, y0 + 1, z0 + 1) + (sample(x0 + 1, y0 + 1, z0 + 1) - sample(x0, y0 + 1, z0 + 1)) * tx;
        float u = a + (b - a) * ty, v = c + (e - c) * ty;
        return u + (v - u) * tz;
    }

    public void gradient(double wx, double wy, double wz, float[] out) {
        final double e = 0.25;
        float gx = (float) (sampleTrilin(wx + e, wy, wz) - sampleTrilin(wx - e, wy, wz));
        float gy = (float) (sampleTrilin(wx, wy + e, wz) - sampleTrilin(wx, wy - e, wz));
        float gz = (float) (sampleTrilin(wx, wy, wz + e) - sampleTrilin(wx, wy, wz - e));
        float l = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (l < 1e-6f) { out[0] = 0; out[1] = 1; out[2] = 0; return; }
        out[0] = gx / l; out[1] = gy / l; out[2] = gz / l;
    }

    public long hash() {
        long h = 0xcbf29ce484222325L;
        for (short s : d) { h ^= (s & 0xFF); h *= 0x100000001b3L; h ^= ((s >> 8) & 0xFF); h *= 0x100000001b3L; }
        return h;
    }

    public static DensityField generate(WorldGen gen, int cx, int cz) {
        DensityField f = new DensityField(cx, cz);
        int[] hs = new int[LX * LZ];
        for (int z = 0; z < LZ; z++)
            for (int x = 0; x < LX; x++)
                hs[z * LX + x] = gen.heightAt(cx * 16 + x, cz * 16 + z);
        for (int z = 0; z < LZ; z++)
            for (int x = 0; x < LX; x++) {
                int h = hs[z * LX + x], wx = cx * 16 + x, wz = cz * 16 + z;
                for (int y = 0; y < LY; y++)
                    f.d[idx(x, y, z)] = Float.floatToFloat16(clamp(gen.cornerDensity(wx, y, wz, h)));
            }
        f.gen = gen;
        f.bump();
        return f;
    }
}