package bf.world;

import bf.field.DensityField;
import bf.game.Blocks;
import bf.gfx.Buf;

/**
 * Naive Surface Nets. Vertices for cells [0,16] INCLUSIVE (the +1 ring) so border
 * quads have all four endpoints locally. Edges emitted only when this chunk owns
 * the lowest-coordinate adjacent cell -> every edge meshed exactly once globally.
 */
public final class SurfaceNets {

    public record Result(float[] verts, int[] indices) {}

    private static final int CX = 17, CY = 256, CZ = 17;
    private static int ci(int x, int y, int z) { return (y * CZ + z) * CX + x; }

    private static final int[][] EDGE = {
            {0,1},{2,3},{4,5},{6,7}, {0,2},{1,3},{4,6},{5,7}, {0,4},{1,5},{2,6},{3,7}
    };
    private static final float[] AO_R = {0.5f, 1.0f, 2.0f, 3.5f};

    private final int[] vertOf = new int[CX * CY * CZ];
    private final Buf verts = new Buf();
    private final IntBuf idx = new IntBuf();
    private final float[] g = new float[3];
    private DensityField F;
    private int ox, oz;

    private static final class IntBuf {
        int[] a = new int[8192]; int n;
        void add(int v) { if (n == a.length) a = java.util.Arrays.copyOf(a, a.length * 2); a[n++] = v; }
        int[] trim() { return java.util.Arrays.copyOf(a, n); }
    }

    public static Result mesh(WorldGen gen, Chunk c, DensityField f) { return new SurfaceNets().run(c, f); }

    private float cw(int x, int y, int z) { return F.cornerWorld(ox + x, y, oz + z); }

    private Result run(Chunk c, DensityField f) {
        F = f; ox = c.cx * 16; oz = c.cz * 16;
        java.util.Arrays.fill(vertOf, -1);
        float[] cv = new float[8];

        // ---------- PASS 1: vertices, cells [0,16] inclusive ----------
        for (int y = 0; y < CY; y++)
            for (int z = 0; z <= 16; z++)
                for (int x = 0; x <= 16; x++) {
                    int mask = 0;
                    for (int k = 0; k < 8; k++) {
                        float d = cw(x + (k & 1), y + ((k >> 1) & 1), z + ((k >> 2) & 1));
                        cv[k] = d;
                        if (d < 0f) mask |= 1 << k;
                    }
                    if (mask == 0 || mask == 0xFF) continue;

                    float sx = 0, sy = 0, sz = 0; int n = 0;
                    for (int[] e : EDGE) {
                        float da = cv[e[0]], db = cv[e[1]];
                        if ((da < 0f) == (db < 0f)) continue;
                        float t = da / (da - db);
                        int a = e[0], b = e[1];
                        sx += (a & 1) + t * ((b & 1) - (a & 1));
                        sy += ((a >> 1) & 1) + t * (((b >> 1) & 1) - ((a >> 1) & 1));
                        sz += ((a >> 2) & 1) + t * (((b >> 2) & 1) - ((a >> 2) & 1));
                        n++;
                    }
                    if (n == 0) continue;
                    float vx = x + sx / n, vy = y + sy / n, vz = z + sz / n;

                    grad(vx, vy, vz, g);
                    float nx = g[0], ny = g[1], nz = g[2];

                    // MATERIAL: sample the SOLID side, not the air cell the vertex sits in.
                    int mx = clampI((int) Math.floor(vx - nx * 0.6f), 0, 15);
                    int mz = clampI((int) Math.floor(vz - nz * 0.6f), 0, 15);
                    int my = clampI((int) Math.floor(vy - ny * 0.6f), 0, 255);
                    int id = c.blocks[Chunk.idx(mx, my, mz)] & 0xFF;
                    for (int k = 0; k < 5 && (id == Blocks.AIR || Blocks.cross(id)); k++) {
                        my = Math.max(0, my - 1);
                        id = c.blocks[Chunk.idx(mx, my, mz)] & 0xFF;
                    }
                    if (id == Blocks.AIR || Blocks.cross(id)) id = Blocks.STONE;
                    int[] t = Blocks.tiles(id);
                    int layer = ny > 0.7f ? t[1] : ny < -0.7f ? t[0] : t[2];

                    float ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
                    float u, v;
                    if (ay >= ax && ay >= az) { u = vx; v = vz; }
                    else if (ax >= az)        { u = vz; v = vy; }
                    else                      { u = vx; v = vy; }
                    u -= (float) Math.floor(u); v -= (float) Math.floor(v);

                    float hemi = 0.55f + 0.45f * (ny * 0.5f + 0.5f);
                    float ao = 1f;
                    for (float r : AO_R) {
                        float d = samp(vx + nx * r, vy + ny * r, vz + nz * r);
                        ao -= 0.45f * Math.max(0f, Math.min(1f, -d / r)) * 0.25f;
                    }
                    float shade = hemi * Math.max(0.35f, ao);

                    // LIGHT: sample the AIR side.
                    float sky = light(c, vx + nx * 0.6f, vy + ny * 0.6f, vz + nz * 0.6f, true);
                    float blk = light(c, vx + nx * 0.6f, vy + ny * 0.6f, vz + nz * 0.6f, false);

                    vertOf[ci(x, y, z)] = verts.n / 9;
                    verts.add(vx); verts.add(vy); verts.add(vz);
                    verts.add(u); verts.add(v);
                    verts.add(layer); verts.add(shade); verts.add(sky); verts.add(blk);
                }

        // ---------- PASS 2: owned crossing edges ----------
        for (int j = 1; j < 256; j++)
            for (int k = 1; k <= 16; k++)
                for (int i = 0; i < 16; i++)
                    edge(i, j, k, 0, ci(i, j-1, k-1), ci(i, j, k-1), ci(i, j, k), ci(i, j-1, k));

        for (int j = 1; j < 256; j++)
            for (int k = 0; k < 16; k++)
                for (int i = 1; i <= 16; i++)
                    edge(i, j, k, 2, ci(i-1, j-1, k), ci(i, j-1, k), ci(i, j, k), ci(i-1, j, k));

        for (int j = 0; j < 256; j++)
            for (int k = 1; k <= 16; k++)
                for (int i = 1; i <= 16; i++)
                    edge(i, j, k, 1, ci(i-1, j, k-1), ci(i-1, j, k), ci(i, j, k), ci(i, j, k-1));

        return new Result(verts.trim(), idx.trim());
    }

    private void edge(int i, int j, int k, int axis, int c0, int c1, int c2, int c3) {
        float da = cw(i, j, k);
        float db = axis == 0 ? cw(i+1, j, k) : axis == 1 ? cw(i, j+1, k) : cw(i, j, k+1);
        if ((da < 0f) == (db < 0f)) return;
        int v0 = vertOf[c0], v1 = vertOf[c1], v2 = vertOf[c2], v3 = vertOf[c3];
        if (v0 < 0 || v1 < 0 || v2 < 0 || v3 < 0) return;

        float[] a = va(v0), b = va(v1), cc = va(v2);
        float e1x = b[0]-a[0], e1y = b[1]-a[1], e1z = b[2]-a[2];
        float e2x = cc[0]-a[0], e2y = cc[1]-a[1], e2z = cc[2]-a[2];
        float cxn = e1y*e2z - e1z*e2y, cyn = e1z*e2x - e1x*e2z, czn = e1x*e2y - e1y*e2x;
        float want = da < 0f ? 1f : -1f;
        float dot = axis == 0 ? cxn*want : axis == 1 ? cyn*want : czn*want;
        if (dot < 0f) { idx.add(v0); idx.add(v3); idx.add(v2); idx.add(v0); idx.add(v2); idx.add(v1); }
        else          { idx.add(v0); idx.add(v1); idx.add(v2); idx.add(v0); idx.add(v2); idx.add(v3); }
    }

    private float[] va(int vi) {
        int o = vi * 9;
        return new float[]{ verts.a[o], verts.a[o+1], verts.a[o+2] };
    }

    private static int clampI(int v, int a, int b) { return v < a ? a : (v > b ? b : v); }

    private float samp(double x, double y, double z) {
        float fx = (float)(x - Math.floor(x)), fy = (float)(y - Math.floor(y)), fz = (float)(z - Math.floor(z));
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        float a = F.cornerWorld(ox+x0, clampI(y0,0,256), oz+z0)   + (F.cornerWorld(ox+x0+1, clampI(y0,0,256), oz+z0)   - F.cornerWorld(ox+x0, clampI(y0,0,256), oz+z0))*fx;
        float b = F.cornerWorld(ox+x0, clampI(y0+1,0,256), oz+z0) + (F.cornerWorld(ox+x0+1, clampI(y0+1,0,256), oz+z0) - F.cornerWorld(ox+x0, clampI(y0+1,0,256), oz+z0))*fx;
        float c = F.cornerWorld(ox+x0, clampI(y0,0,256), oz+z0+1) + (F.cornerWorld(ox+x0+1, clampI(y0,0,256), oz+z0+1) - F.cornerWorld(ox+x0, clampI(y0,0,256), oz+z0+1))*fx;
        float d = F.cornerWorld(ox+x0, clampI(y0+1,0,256), oz+z0+1) + (F.cornerWorld(ox+x0+1, clampI(y0+1,0,256), oz+z0+1) - F.cornerWorld(ox+x0, clampI(y0+1,0,256), oz+z0+1))*fx;
        float u = a+(b-a)*fy, v = c+(d-c)*fy;
        return u+(v-u)*fz;
    }

    private void grad(float x, float y, float z, float[] out) {
        final float e = 0.5f;
        float gx = samp(x+e,y,z) - samp(x-e,y,z);
        float gy = samp(x,y+e,z) - samp(x,y-e,z);
        float gz = samp(x,y,z+e) - samp(x,y,z-e);
        float l = (float) Math.sqrt(gx*gx + gy*gy + gz*gz);
        if (l < 1e-6f) { out[0]=0; out[1]=1; out[2]=0; return; }
        out[0]=gx/l; out[1]=gy/l; out[2]=gz/l;
    }

    private static float light(Chunk c, float vx, float vy, float vz, boolean skyCh) {
        double fx = Math.max(0, Math.min(15, vx - 0.5));
        double fy = Math.max(0, Math.min(255, vy - 0.5));
        double fz = Math.max(0, Math.min(15, vz - 0.5));
        int x0=(int)fx, y0=(int)fy, z0=(int)fz;
        int x1=Math.min(15,x0+1), y1=Math.min(255,y0+1), z1=Math.min(15,z0+1);
        float tx=(float)(fx-x0), ty=(float)(fy-y0), tz=(float)(fz-z0);
        byte[] L = skyCh ? c.sky : c.blk;
        float a = L[Chunk.idx(x0,y0,z0)] + (L[Chunk.idx(x1,y0,z0)] - L[Chunk.idx(x0,y0,z0)])*tx;
        float b = L[Chunk.idx(x0,y1,z0)] + (L[Chunk.idx(x1,y1,z0)] - L[Chunk.idx(x0,y1,z0)])*tx;
        float cc= L[Chunk.idx(x0,y0,z1)] + (L[Chunk.idx(x1,y0,z1)] - L[Chunk.idx(x0,y0,z1)])*tx;
        float d = L[Chunk.idx(x0,y1,z1)] + (L[Chunk.idx(x1,y1,z1)] - L[Chunk.idx(x0,y1,z1)])*tx;
        float e = a+(b-a)*ty, f2 = cc+(d-cc)*ty;
        return (e + (f2-e)*tz) / 15f;
    }

    private SurfaceNets() {}
}