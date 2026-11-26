package bf.util;

/** SplitMix64 RNG - deterministic per-seed streams for world features. */
public final class Rng {
    private long s;

    public Rng(long seed) { this.s = seed; }

    public static Rng seed2(long worldSeed, int salt, int x, int z) {
        long h = worldSeed;
        h ^= (long) x * 0x9E3779B97F4A7C15L;
        h ^= (long) z * 0xC2B2AE3D27D4EB4FL;
        h ^= (long) salt * 0x165667B19E3779F9L;
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33;
        return new Rng(h);
    }

    public long nextLong() {
        s += 0x9E3779B97F4A7C15L;
        long z = s;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public int nextInt() { return (int) (nextLong() >>> 32); }

    public int nextInt(int bound) {
        if (bound <= 0) return 0;
        return Math.floorMod(nextLong(), bound);
    }

    public double nextDouble() { return (nextLong() >>> 11) * 0x1.0p-53; }

    public float nextFloat() { return (float) nextDouble(); }

    public boolean chance(double p) { return nextDouble() < p; }
}
