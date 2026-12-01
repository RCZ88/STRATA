package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;

/**
 * STRATA: the smoothed density field consumed by the Surface Nets mesher and
 * the smooth-mode physics probe.
 *
 * Two halves:
 *  1. WORLDGEN TERRAIN FIELD — {@link #cornerDensity(int,int,int)} /
 *     {@link #cornerDensity(int,int,int,int)} delegate to the generator's
 *     continuous height + detail noise + cave carve (the API the generator
 *     exposes since the smooth-field rewrite); bound to a {@link WorldGen}
 *     through the instance constructor.
 *  2. LIVE WORLD FIELD — static {@link #density(BlockView,double,double,double)}
 *     / {@link #grad(BlockView,double,double,double)} / {@link #densitySolid(BlockView,int,int,int)}
 *     evaluate a trilinear-smoothed signed solidity over any {@link BlockView}
 *     (the live World on the render thread, an immutable MeshSnapshot on a
 *     mesher worker). Corner solidity is fractional-height aware: a cell whose
 *     column carries fracSteps f contributes +1 when f = 8 and a signed
 *     fraction below that, so the zero crossing of the smoothed field lands on
 *     the 1/8 m terrain surface instead of snapping to integer Y.
 *
 * The class is stateless apart from the optional generator binding, so worker
 * threads may call the static half concurrently without synchronization.
 */
public final class DensityField {

    /** The generator this field's cornerDensity reads (null = flat-world fallback). */
    private final WorldGen gen;

    public DensityField(WorldGen gen) { this.gen = gen; }

    public DensityField() { this.gen = null; }

    // ------------------------------------------------------------------ worldgen terrain field

    /** Corner density at a lattice point, in [0, 1] (>= 0.5 solid side). */
    public float cornerDensity(int x, int y, int z) {
        if (gen == null) return y <= WorldGen.SEA ? 1f : 0f;
        return gen.cornerDensity(x, y, z);
    }

    /** Corner density reusing a precomputed terrain height h. */
    public float cornerDensity(int x, int y, int z, int h) {
        if (gen == null) return y <= h ? 1f : 0f;
        return gen.cornerDensity(x, y, z, h);
    }

    /** Static form: corner density through an explicit generator. */
    public static float cornerDensity(WorldGen gen, int x, int y, int z) {
        return gen == null ? (y <= WorldGen.SEA ? 1f : 0f) : gen.cornerDensity(x, y, z);
    }

    /** Static form: corner density with a precomputed terrain height. */
    public static float cornerDensity(WorldGen gen, int x, int y, int z, int h) {
        return gen == null ? (y <= h ? 1f : 0f) : gen.cornerDensity(x, y, z, h);
    }

    // ------------------------------------------------------------------ live world field

    /**
     * Signed solidity of ONE lattice corner, in [-1, 1]: +1 deep inside solid
     * ground, -1 open air, fractional near a fractional (1/8 m) column top.
     * renderType-3 machine cells and shaped cells read as air for the smooth
     * field (their true geometry is meshed by DesignBridge/ShapeMesher).
     */
    private static double cornerSolidity(BlockView v, int x, int y, int z) {
        if (y < 0) return 1;
        if (y >= Chunk.SY) return -1;
        int id = v.getBlock(x, y, z);
        if (id <= 0) return -1;
        BlockRegistry.Def def = BlockRegistry.get().def(id);
        if (!def.solid || def.cutout || def.translucent) return -1;
        if (def.renderType == 3) return -1;              // boxmodel machines
        if (v.shapeAt(x, y, z) != 0) return -1;          // shaped slab/stair cells
        int f = v.fracStepsAt(x, y, z);
        if (f >= 8) return 1;
        // fractional top: signed distance of the corner from the column's top
        return Math.clamp(2 * (f / 8.0) - 1, -1, 1);
    }

    /** Trilinear smoothed density in [-1, 1]: > 0 is the solid side. */
    public static double density(BlockView v, double x, double y, double z) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double fx = x - x0, fy = y - y0, fz = z - z0;
        double d = 0;
        for (int cx = 0; cx <= 1; cx++)
            for (int cy = 0; cy <= 1; cy++)
                for (int cz = 0; cz <= 1; cz++) {
                    double wt = (cx == 0 ? 1 - fx : fx) * (cy == 0 ? 1 - fy : fy) * (cz == 0 ? 1 - fz : fz);
                    if (wt == 0) continue;
                    d += cornerSolidity(v, x0 + cx, y0 + cy, z0 + cz) * wt;
                }
        return d;
    }

    /** Gradient of the smoothed field, normalized, pointing from solid to air. */
    public static double[] grad(BlockView v, double x, double y, double z) {
        double e = 0.45;
        double gx = density(v, x + e, y, z) - density(v, x - e, y, z);
        double gy = density(v, x, y + e, z) - density(v, x, y - e, z);
        double gz = density(v, x, y, z + e) - density(v, x, y, z - e);
        double len = Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (len < 1e-6) return new double[]{0, 1, 0};
        return new double[]{-gx / len, -gy / len, -gz / len};
    }

    /**
     * Boolean lattice solidity for the Surface Nets edge walk: the cell is a
     * meshable opaque solid (fractional-top cells count as solid; their
     * sub-surface is resolved by the interpolated field).
     */
    public static boolean densitySolid(BlockView v, int x, int y, int z) {
        if (y < 0) return true;
        if (y >= Chunk.SY) return false;
        int id = v.getBlock(x, y, z);
        if (id <= 0) return false;
        BlockRegistry.Def def = BlockRegistry.get().def(id);
        return def.solid && !def.cutout && !def.translucent;
    }
}
