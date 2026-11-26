package bf.world;

/** 16x256x16 column. All mutation happens on the main thread (workers get private snapshots). */
public final class Chunk {
    public static final int SX = 16, SY = 256, SZ = 16;

    public final int cx, cz;
    public final byte[] blocks = new byte[SX * SY * SZ];
    public final byte[] sky = new byte[SX * SY * SZ];
    public final byte[] blk = new byte[SX * SY * SZ];
    public final int[] height = new int[SX * SZ];
    public final byte[] flow = new byte[SX * SY * SZ]; // highest motion-blocking block per column

    public boolean hasData, stitched, meshed, meshDirty = true, meshPending;
    public long version, lightVersion;
    // ---- U2: smooth-mode geometry (block handles above are untouched) ----
    public bf.field.DensityField field;
    public int vaoS, vboS, eboS, cntS;
    public boolean smoothPending, smoothDirty = true;

    // GL objects (main thread only)
    public int vaoO, vboO, cntO, vaoW, vboW, cntW;
    public int vaoF, vboF, cntF;
    public int vaoF, vboF, cntF;

    public Chunk(int cx, int cz) { this.cx = cx; this.cz = cz; }

    public static int idx(int x, int y, int z) { return (y << 8) | (z << 4) | x; }
    public static long key(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL); }
}