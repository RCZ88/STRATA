package bf.world;

/**
 * STRATA Phase 2A: an immutable deep copy of the 3x3 chunk neighborhood a
 * mesher job needs (center + 8 neighbors: blocks, flow, sky/block light).
 * The worker thread reads ONLY this - no shared mutable chunk arrays - so
 * async meshing is deterministic and race-free by construction.
 *
 * World coordinate -> neighborhood mapping: the center chunk covers
 * [minX, minX+16) x [minZ, minZ+16); coordinates outside the 3x3 area map to
 * air (meshers never reach beyond +/-1 block from the center chunk).
 */
public final class MeshSnapshot implements BlockView {
    private static final int SY = Chunk.SY;

    public long worldSeed;
    public int centerX, centerZ;                 // chunk coords of the center chunk
    private int minX, minZ;                      // min world block coord of the 3x3 area
    private final byte[][] blocks = new byte[9][];
    private final byte[][] flow = new byte[9][];
    private final byte[][] sky = new byte[9][];
    private final byte[][] blk = new byte[9][];
    private final byte[][] stress = new byte[9][];     // Phase 3A structural cache

    private MeshSnapshot(long worldSeed, int cx, int cz) {
        this.worldSeed = worldSeed;
        this.centerX = cx;
        this.centerZ = cz;
        this.minX = cx * 16 - 16;
        this.minZ = cz * 16 - 16;
    }

    /** Copies the 3x3 neighborhood of chunk (cx, cz) from the world map. */
    public static MeshSnapshot of(World w, Chunk center) {
        MeshSnapshot s = new MeshSnapshot(center.worldSeed != 0 ? center.worldSeed : w.seed, center.cx, center.cz);
        s.copy(w, center);
        return s;
    }

    /** Pool path (Phase 3D): reuses this snapshot's arrays for a new chunk.
     *  Only valid when the snapshot is NOT currently leased to a worker. */
    public MeshSnapshot refill(World w, Chunk center) {
        worldSeed = center.worldSeed != 0 ? center.worldSeed : w.seed;
        centerX = center.cx;
        centerZ = center.cz;
        minX = centerX * 16 - 16;
        minZ = centerZ * 16 - 16;
        copy(w, center);
        return this;
    }

    private void copy(World w, Chunk center) {
        int i = 0;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                Chunk c = w.chunk(center.cx + dx, center.cz + dz);
                s_copy(blocks, i, c != null ? c.blocks : null);
                s_copy(flow, i, c != null ? c.flow : null);
                s_copy(sky, i, c != null ? c.skyLight : null);
                s_copy(blk, i, c != null ? c.blockLight : null);
                s_copy(stress, i, c != null ? c.stress : null);
                i++;
            }
    }

    private static void s_copy(byte[][] slot, int i, byte[] src) {
        if (slot[i] == null) slot[i] = new byte[Chunk.SIZE];
        if (src != null) System.arraycopy(src, 0, slot[i], 0, Math.min(src.length, Chunk.SIZE));
        else java.util.Arrays.fill(slot[i], (byte) 0);
    }

    private int slot(int cx, int cz) {
        return (cz - centerZ + 1) * 3 + (cx - centerX + 1);
    }

    @Override
    public int getBlock(int x, int y, int z) {
        if (y < 0) return bf.game.Blocks.BEDROCK;   // matches World semantics (solid floor)
        if (y >= SY) return 0;
        int cx = Math.floorDiv(x, 16), cz = Math.floorDiv(z, 16);
        if (Math.abs(cx - centerX) > 1 || Math.abs(cz - centerZ) > 1) return 0;
        byte[] b = blocks[slot(cx, cz)];
        if (b == null) return 0;
        return b[Chunk.idx(x & 15, y, z & 15)] & 0xFF;
    }

    @Override
    public int getSky(int x, int y, int z) {
        if (y < 0) return 0;
        if (y >= SY) return 15;
        int cx = Math.floorDiv(x, 16), cz = Math.floorDiv(z, 16);
        if (Math.abs(cx - centerX) > 1 || Math.abs(cz - centerZ) > 1) return 15;
        byte[] b = sky[slot(cx, cz)];
        if (b == null) return 15;
        return b[Chunk.idx(x & 15, y, z & 15)] & 0xFF;
    }

    @Override
    public int getBlk(int x, int y, int z) {
        if (y < 0 || y >= SY) return 0;
        int cx = Math.floorDiv(x, 16), cz = Math.floorDiv(z, 16);
        if (Math.abs(cx - centerX) > 1 || Math.abs(cz - centerZ) > 1) return 0;
        byte[] b = blk[slot(cx, cz)];
        if (b == null) return 0;
        return b[Chunk.idx(x & 15, y, z & 15)] & 0xFF;
    }

    @Override
    public int getFlowAt(int x, int y, int z) {
        if (y < 0 || y >= SY) return 0;
        int cx = Math.floorDiv(x, 16), cz = Math.floorDiv(z, 16);
        if (Math.abs(cx - centerX) > 1 || Math.abs(cz - centerZ) > 1) return 0;
        byte[] f = flow[slot(cx, cz)];
        if (f == null) return 0;
        return f[Chunk.idx(x & 15, y, z & 15)] & 0xFF;
    }

    @Override
    public float stressAt(int x, int y, int z) {
        if (y < 0 || y >= SY) return 0f;
        int cx = Math.floorDiv(x, 16), cz = Math.floorDiv(z, 16);
        if (Math.abs(cx - centerX) > 1 || Math.abs(cz - centerZ) > 1) return 0f;
        byte[] s2 = stress[slot(cx, cz)];
        if (s2 == null) return 0f;
        return (s2[Chunk.idx(x & 15, y, z & 15)] & 0xFF) / 255f;
    }

    /** A detached deep copy of the center chunk for the worker thread: the
     *  mesher reads its interior straight from this object instead of the
     *  live (main-thread-mutable) chunk. */
    public Chunk centerChunk() {
        Chunk c = new Chunk(centerX, centerZ);
        System.arraycopy(blocks[4], 0, c.blocks, 0, Chunk.SIZE);
        System.arraycopy(flow[4], 0, c.flow, 0, Chunk.SIZE);
        System.arraycopy(sky[4], 0, c.skyLight, 0, Chunk.SIZE);
        System.arraycopy(blk[4], 0, c.blockLight, 0, Chunk.SIZE);
        System.arraycopy(stress[4], 0, c.stress, 0, Chunk.SIZE);
        c.worldSeed = worldSeed;
        c.stage = Chunk.Stage.LIT;
        return c;
    }

    /** Approximate byte cost (for diagnostics). */
    public long bytes() {
        return 9L * 4L * Chunk.SIZE;
    }
}
