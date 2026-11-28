package bf.world;

/** Column chunk: 16 x 256 x 16. Flat arrays, flat indexing, no per-cell objects. */
public final class Chunk {
    public static final int SX = 16, SY = 256, SZ = 16;
    public static final int SIZE = SX * SY * SZ;

    public enum Stage { EMPTY, TERRAIN, DECORATED, LIT, MESHED }

    public final int cx, cz;
    /** Seed this chunk's terrain came from (save-database grouping key). */
    public long worldSeed;
    /** True after any player/physics edit since the last save (SaveManager). */
    public boolean modified;
    public final byte[] blocks = new byte[SIZE];
    /** Liquid level: 0 none, 1..7 flowing, 8 source. Valid only in liquid cells. */
    public final byte[] flow = new byte[SIZE];
    public final byte[] skyLight = new byte[SIZE];
    public final byte[] blockLight = new byte[SIZE];
    // ---- Phase 3A structural integrity cache ----
    /** Normalized stress ratio 0..255 (StructuralSystem). 0 = safe, >=191 strained, >=255 failing. */
    public final byte[] stress = new byte[SIZE];
    /** Carried mass per cell as raw float bits (F3 telemetry + /stress). */
    public final int[] stressLoad = new int[SIZE];
    // ---- Phase 4 electrical grid cache ----
    /** Electrical load ratio 0..255 (ElectricalSystem). 0 = dead, 255 = saturated.
     * Rides the same ao-slot band (8..23) the stress cache uses. */
    public final byte[] power = new byte[SIZE];
    // ---- Phase 3A blueprint reconstruction ghosts ----
    /** Bit i set = the player placed block at local index i (persists in the save DB). */
    public final java.util.BitSet playerPlaced = new java.util.BitSet(SIZE);
    /** Active reconstruction ghosts in this chunk: {lx, ly, lz, blockId}. */
    public final java.util.ArrayList<int[]> ghosts = new java.util.ArrayList<>();
    // ---- Phase 9: non-cube shape sidecar ----
    /** Lazily allocated per-chunk shape/orientation store: bits 0..5 form
     *  (0 = cube, 1..12 authored forms), bits 6..11 orientation (yaw quarter
     *  0..3 + vertical/flip flags). Only allocated when a chunk actually
     *  carries non-cube cells, so cube-only worlds pay nothing. Persisted in
     *  the SQLite save (schema v5). */
    public short[] shapeData;
    public final int[] height = new int[SX * SZ];      // top non-air y+1 (heightmap for sky light)
    public final byte[] biome = new byte[SX * SZ];
    public final boolean[] noFeature = new boolean[SX * SZ]; // structures stamp here

    public Stage stage = Stage.EMPTY;
    public volatile boolean meshDirty = true;
    public volatile boolean smoothDirty = true;
    public boolean lightDirty = true;
    public long lastTouch;
    /** Opaque handle owned by the Renderer (VAO ids etc.), or null. */
    public Object gpu;
    public int triCount;

    public Chunk(int cx, int cz) { this.cx = cx; this.cz = cz; }

    public static long key(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL); }

    public static int idx(int lx, int ly, int lz) { return (ly << 8) | (lz << 4) | lx; }

    public int getBlock(int lx, int ly, int lz) {
        if (ly < 0 || ly >= SY) return 0;
        return blocks[idx(lx, ly, lz)] & 0xFF;
    }

    public void setBlockRaw(int lx, int ly, int lz, int id) {
        if (ly < 0 || ly >= SY) return;
        blocks[idx(lx, ly, lz)] = (byte) id;
        // save-dirty tracking: every post-generation write (player edits, fluid
        // flow, gravity, decay) flows through here. WorldGen resets the flag at
        // the end of generateTerrain()/decorate(), so pristine chunks stay cheap.
        modified = true;
    }

    public int getFlow(int lx, int ly, int lz) {
        if (ly < 0 || ly >= SY) return 0;
        return flow[idx(lx, ly, lz)] & 0xFF;
    }

    // ------------------------------------------------------------------ Phase 9 shapes

    /** Reads the packed shape/orientation word (0 = plain cube). */
    public int getShape(int lx, int ly, int lz) {
        if (ly < 0 || ly >= SY || shapeData == null) return 0;
        return shapeData[idx(lx, ly, lz)] & 0xFFFF;
    }

    /** Writes the packed shape/orientation word (0 clears it back to a cube). */
    public void setShape(int lx, int ly, int lz, int shape) {
        if (ly < 0 || ly >= SY) return;
        if (shape == 0) {
            if (shapeData != null) shapeData[idx(lx, ly, lz)] = 0;
            return;
        }
        if (shapeData == null) shapeData = new short[SIZE];
        shapeData[idx(lx, ly, lz)] = (short) (shape & 0xFFFF);
        modified = true;
    }

    /** True when this chunk carries at least one non-cube cell. */
    public boolean hasShapes() { return shapeData != null; }

    public void setFlow(int lx, int ly, int lz, int lvl) {
        if (ly < 0 || ly >= SY) return;
        flow[idx(lx, ly, lz)] = (byte) lvl;
    }

    public int getSky(int lx, int ly, int lz) {
        if (ly < 0) return 0;
        if (ly >= SY) return 15;
        return skyLight[idx(lx, ly, lz)] & 0xFF;
    }

    public void setSky(int lx, int ly, int lz, int v) {
        if (ly < 0 || ly >= SY) return;
        skyLight[idx(lx, ly, lz)] = (byte) v;
    }

    public int getBlk(int lx, int ly, int lz) {
        if (ly < 0 || ly >= SY) return 0;
        return blockLight[idx(lx, ly, lz)] & 0xFF;
    }

    public void setBlk(int lx, int ly, int lz, int v) {
        if (ly < 0 || ly >= SY) return;
        blockLight[idx(lx, ly, lz)] = (byte) v;
    }

    public int biomeAt(int lx, int lz) { return biome[(lz << 4) | lx] & 0xFF; }
    public void setBiome(int lx, int lz, int b) { biome[(lz << 4) | lx] = (byte) b; }

    /** Recomputes the heightmap column (top non-air y + 1). */
    public int computeHeight(int lx, int lz) {
        for (int y = SY - 1; y >= 0; y--) {
            if (blocks[idx(lx, y, lz)] != 0) { height[(lz << 4) | lx] = y + 1; return y + 1; }
        }
        height[(lz << 4) | lx] = 0;
        return 0;
    }

    public int heightAt(int lx, int lz) { return height[(lz << 4) | lx]; }

    public boolean noFeatureAt(int lx, int lz) { return noFeature[(lz << 4) | lx]; }
    public void markNoFeature(int lx, int lz) { noFeature[(lz << 4) | lx] = true; }

    public void markDirty() {
        meshDirty = true;
        smoothDirty = true;
    }

    // ------------------------------------------------------------------ Phase 3A ghost + placement bookkeeping

    /** Marks a local cell as player-placed (or clears it). */
    public void setPlayerPlaced(int lx, int ly, int lz, boolean placed) {
        if (ly < 0 || ly >= SY) return;
        int i = idx(lx, ly, lz);
        if (placed) playerPlaced.set(i); else playerPlaced.clear(i);
    }

    public boolean isPlayerPlaced(int lx, int ly, int lz) {
        if (ly < 0 || ly >= SY) return false;
        return playerPlaced.get(idx(lx, ly, lz));
    }

    /** Adds a reconstruction ghost; returns false if one already exists there. */
    public boolean addGhost(int lx, int ly, int lz, int blockId) {
        for (int[] g : ghosts)
            if (g[0] == lx && g[1] == ly && g[2] == lz) return false;
        ghosts.add(new int[]{lx, ly, lz, blockId});
        return true;
    }

    /** Removes the ghost at the cell; returns its blockId or -1 when absent. */
    public int takeGhost(int lx, int ly, int lz) {
        for (java.util.Iterator<int[]> it = ghosts.iterator(); it.hasNext(); ) {
            int[] g = it.next();
            if (g[0] == lx && g[1] == ly && g[2] == lz) {
                it.remove();
                return g[3];
            }
        }
        return -1;
    }

    public int ghostAt(int lx, int ly, int lz) {
        for (int[] g : ghosts)
            if (g[0] == lx && g[1] == ly && g[2] == lz) return g[3];
        return -1;
    }

    // ------------------------------------------------------------------ Phase 4 power cache

    /** Quantized electrical load 0..15 for the mesher/visor/machine glow (0 = dead). */
    public int powerLevel(int lx, int ly, int lz) {
        if (ly < 0 || ly >= SY) return 0;
        return power[idx(lx, ly, lz)] & 0x0F;
    }

    /** Writes the quantized electrical load 0..15. */
    public void setPowerLevel(int lx, int ly, int lz, int level) {
        if (ly < 0 || ly >= SY) return;
        power[idx(lx, ly, lz)] = (byte) (Math.min(15, Math.max(0, level)) & 0x0F);
    }
}
