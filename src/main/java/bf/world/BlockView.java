package bf.world;

import bf.game.Blocks;

/**
 * STRATA Phase 2A: the read-only block/light view the meshers consume.
 * Implemented by World (live, render-thread path) and by MeshSnapshot
 * (immutable 3x3-chunk copy, worker-thread path). Splitting the interface
 * out lets Mesher run OFF the render thread without ever
 * touching shared mutable state.
 */
public interface BlockView {
    int getBlock(int x, int y, int z);
    int getSky(int x, int y, int z);
    int getBlk(int x, int y, int z);
    int getFlowAt(int x, int y, int z);

    /** Phase 9: non-cube shape/orientation of the cell (0 = plain full cube;
     *  bits 0..5 form 1..12, bits 6..11 orientation). -1 = unknown chunk. */
    default int shapeAt(int x, int y, int z) { return 0; }

    /** Phase 3A: cached structural stress ratio 0..1 for the visor heatmap + strain cracks. */
    default float stressAt(int x, int y, int z) { return 0f; }

    /** Phase 4: cached electrical load ratio 0..1 for the current visor + machine glow. */
    default float powerAt(int x, int y, int z) { return 0f; }

    /** Physics-style solidity: unloaded columns count as solid (matches World). */
    default boolean isSolidAt(int x, int y, int z) {
        if (y < 0) return true;
        if (y >= Chunk.SY) return false;
        int b = getBlock(x, y, z);
        if (b < 0) return true;      // unloaded
        return b > 0 && Blocks.solid(b);
    }

    /** Wave 1 (nonflat terrain): fractional column height of the cell in 1/8 m
     *  steps (1..8). 8 = full cell (the legacy default; also for air/liquid/
     *  untagged cells and unknown chunks). Implementations that carry the
     *  fracHeight sidecar override this. */
    default int fracStepsAt(int x, int y, int z) { return 8; }

    /** Wave 1: canonical top surface of a solid cell in world Y units
     *  (y + steps/8). For full cells this is y + 1.0f. */
    default float surfaceTopAt(int x, int y, int z) {
        return y + fracStepsAt(x, y, z) / 8.0f;
    }

    /** Convenience default matching World semantics for unloaded columns. */
    static boolean loadedSolid(BlockView v, int x, int y, int z) {
        int b = v.getBlock(x, y, z);
        return b > 0 && Blocks.solid(b);
    }
}
