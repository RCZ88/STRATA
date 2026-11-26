package bf.world;

import bf.game.Blocks;
import bf.gfx.Buf;

/** Instance-based (no shared static state). Emits texture-array layers, smooth light, vertex AO, cross quads. */
public final class Mesher {
    public record MeshResult(float[] opaque, float[] water, float[] flora) {}
    public static final int FLOATS = 9;

    private static final int[] NX = {0, 0, 0, 0, -1, 1}, NY = {-1, 1, 0, 0, 0, 0}, NZ = {0, 0, -1, 1, 0, 0};
    private static final float[] SHADE = {0.5f, 1.0f, 0.8f, 0.8f, 0.6f, 0.6f};
    private static final float[] AO_F = {0.45f, 0.62f, 0.8f, 1.0f};
    private static final int[] ORD_A = {0, 1, 2, 0, 2, 3}, ORD_B = {1, 2, 3, 1, 3, 0};
    private static final int[][][] CORNERS = {
            {{0,0,0},{1,0,0},{1,0,1},{0,0,1}}, {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},
            {{1,0,0},{0,0,0},{0,1,0},{1,1,0}}, {{0,0,1},{1,0,1},{1,1,1},{0,1,1}},
            {{0,0,0},{0,0,1},{0,1,1},{0,1,0}}, {{1,0,1},{1,0,0},{1,1,0},{1,1,1}}};
    private static final int[][][] UVS = {
            {{0,0},{1,0},{1,1},{0,1}}, {{0,0},{0,1},{1,1},{1,0}},
            {{0,1},{1,1},{1,0},{0,0}}, {{0,1},{1,1},{1,0},{0,0}},
            {{0,1},{1,1},{1,0},{0,0}}, {{0,1},{1,1},{1,0},{0,0}}};

    private final Chunk[] view;
    public Mesher(Chunk[] neighbors) { this.view = neighbors; }

    private Chunk at(int x, int z) {
        int dx = x < 0 ? -1 : x > 15 ? 1 : 0, dz = z < 0 ? -1 : z > 15 ? 1 : 0;
        return view[(dz + 1) * 3 + (dx + 1)];
    }
    private int blockAt(int x, int y, int z) {
        if (y < 0) return Blocks.BEDROCK;
        if (y > 255) return Blocks.AIR;
        return at(x, z).blocks[Chunk.idx(x & 15, y, z & 15)] & 0xFF;
    }
    private int lightAt(int x, int y, int z, boolean sky) {
        if (y > 255) return sky ? 15 : 0;
        if (y < 0) return 0;
        Chunk c = at(x, z);
        int i = Chunk.idx(x & 15, y, z & 15);
        return sky ? c.sky[i] : c.blk[i];
    }

    public MeshResult mesh() {
        Chunk c = view[4];
        Buf opaque = new Buf(), water = new Buf(), flora = new Buf();
        int[] ao = new int[4];
        float[] sv = new float[4], bv = new float[4];

        for (int y = 0; y < 256; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int id = c.blocks[Chunk.idx(x, y, z)] & 0xFF;
            if (id == Blocks.AIR) continue;
            int[] layers = Blocks.tiles(id);
            Buf target = Blocks.translucent(id) ? water
                : (id == Blocks.LOG || id == Blocks.LEAVES || Blocks.cross(id)) ? flora : opaque;

            if (Blocks.cross(id)) {
                float s = lightAt(x, y, z, true) / 15f, bl = lightAt(x, y, z, false) / 15f;
                float[][][] planes = {
                        {{0.15f,0,0.15f},{0.85f,0,0.85f},{0.85f,1,0.85f},{0.15f,1,0.15f}},
                        {{0.85f,0,0.15f},{0.15f,0,0.85f},{0.15f,1,0.85f},{0.85f,1,0.15f}}};
                for (float[][] p : planes) {
                    for (int side = 0; side < 2; side++) {
                        int[] ord = side == 0 ? ORD_A : ORD_B;
                        for (int k = 0; k < 6; k++) {
                            int v = ord[k];
                            emit(target, x + p[v][0], y + p[v][1], z + p[v][2],
                                    (v == 0 || v == 3) ? 0f : 1f, v < 2 ? 1f : 0f,
                                    layers[2], 1.0f, s, bl);
                        }
                    }
                }
                continue;
            }

            float wh = 1f;
            if (id == Blocks.WATER) {
                if (blockAt(x, y + 1, z) == Blocks.WATER) wh = 1f;
                else {
                    int lv = view[4].flow[Chunk.idx(x, y, z)] & 0xFF;
                    if (lv < 1) lv = 8;
                    wh = 0.125f + (lv / 8f) * 0.75f;
                }
            }
            for (int f = 0; f < 6; f++) {
                int nx = x + NX[f], ny = y + NY[f], nz = z + NZ[f];
                int nid = blockAt(nx, ny, nz);
                if (nid == id || Blocks.opaque(nid)) continue;
                if (Blocks.cross(nid)) { /* flora never hides a face */ }
                int cs = lightAt(nx, ny, nz, true), cb = lightAt(nx, ny, nz, false);
                int na = f < 2 ? 1 : f < 4 ? 2 : 0, t1 = (na + 1) % 3, t2 = (na + 2) % 3;

                for (int v = 0; v < 4; v++) {
                    int[] cor = CORNERS[f][v];
                    int d1 = cor[t1] == 0 ? -1 : 1, d2 = cor[t2] == 0 ? -1 : 1;
                    int ax1 = t1 == 0 ? d1 : 0, ay1 = t1 == 1 ? d1 : 0, az1 = t1 == 2 ? d1 : 0;
                    int ax2 = t2 == 0 ? d2 : 0, ay2 = t2 == 1 ? d2 : 0, az2 = t2 == 2 ? d2 : 0;
                    int c1x = nx + ax1, c1y = ny + ay1, c1z = nz + az1;
                    int c2x = nx + ax2, c2y = ny + ay2, c2z = nz + az2;
                    int c3x = nx + ax1 + ax2, c3y = ny + ay1 + ay2, c3z = nz + az1 + az2;
                    boolean s1 = Blocks.opaque(blockAt(c1x, c1y, c1z));
                    boolean s2 = Blocks.opaque(blockAt(c2x, c2y, c2z));
                    boolean cr = Blocks.opaque(blockAt(c3x, c3y, c3z));
                    ao[v] = (s1 && s2) ? 0 : 3 - ((s1 ? 1 : 0) + (s2 ? 1 : 0) + (cr ? 1 : 0));
                    int l1s = s1 ? cs : lightAt(c1x, c1y, c1z, true), l1b = s1 ? cb : lightAt(c1x, c1y, c1z, false);
                    int l2s = s2 ? cs : lightAt(c2x, c2y, c2z, true), l2b = s2 ? cb : lightAt(c2x, c2y, c2z, false);
                    int l3s = cr ? cs : lightAt(c3x, c3y, c3z, true), l3b = cr ? cb : lightAt(c3x, c3y, c3z, false);
                    sv[v] = (cs + l1s + l2s + l3s) / 60f;
                    bv[v] = (cb + l1b + l2b + l3b) / 60f;
                }
                int[] ord = (ao[0] + ao[2] > ao[1] + ao[3]) ? ORD_B : ORD_A;
                for (int k = 0; k < 6; k++) {
                    int v = ord[k];
                    int[] cor = CORNERS[f][v], uv = UVS[f][v];
                    float vy = y + (cor[1] == 1 ? wh : 0f);
                    emit(target, x + cor[0], vy, z + cor[2], uv[0], uv[1],
                            layers[f], SHADE[f] * AO_F[ao[v]], sv[v], bv[v]);
                }
            }
        }
        return new MeshResult(opaque.trim(), water.trim(), flora.trim());
    }

    private static void emit(Buf b, float x, float y, float z, float u, float v,
                             int layer, float shade, float sky, float blk) {
        b.add(x); b.add(y); b.add(z); b.add(u); b.add(v);
        b.add(layer); b.add(shade); b.add(sky); b.add(blk);
    }
}