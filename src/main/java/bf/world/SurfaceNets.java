package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.world.Mesher.Buf;

/**
 * Surface Nets over the smoothed density field (trilinear solidness + noise
 * handled by World.DensityField). Edge-centric quad emission works across chunk
 * borders: cell vertices are computed statelessly from world samples, so smooth
 * terrain never seams and never leaves holes.
 */
public final class SurfaceNets {

    private final BlockView w;
    private final java.util.HashMap<Long, int[]> cellVerts = new java.util.HashMap<>(); // cell -> {vertIndex or -1, bufIndex}
    private final Buf opaque;
    private final Buf cutout;
    private final int cx, cz;

    private SurfaceNets(BlockView w, Chunk c, Buf opaque, Buf cutout) {
        this.w = w;
        this.opaque = opaque;
        this.cutout = cutout;
        this.cx = c.cx;
        this.cz = c.cz;
    }

    /** Returns {opaque, cutout, translucent, liquid} buffers for the chunk. */
    public static Buf[] build(BlockView w, Chunk c) {
        // vertex layout constants come from ONE place (bf.gfx.VertexFormat)
        Buf opaque = new Buf(bf.gfx.VertexFormat.CHUNK_FLOATS), cutout = new Buf(bf.gfx.VertexFormat.CHUNK_FLOATS),
                trans = new Buf(bf.gfx.VertexFormat.CHUNK_FLOATS), liquid = new Buf(bf.gfx.VertexFormat.LIQUID_FLOATS);
        SurfaceNets sn = new SurfaceNets(w, c, opaque, cutout);
        sn.emit(opaque);
        MesherExtras.addCutoutCubesAndLiquids(w, c, opaque, cutout, trans, liquid);
        return new Buf[]{opaque, cutout, trans, liquid};
    }

    private static boolean solid(BlockView w, int x, int y, int z) {
        // Phase 6: renderType 3 cells (machines + the ruin transition kit)
        // render ONLY as DesignBridge boxmodels - keep them out of the smooth
        // density mesh (the old behavior double-rendered a full-cell blobby
        // mound under/around every model). Physics, light and the RT voxel
        // tracer still see them solid+opaque; only the smooth MESH excludes
        // them, and smooth-mode picking raycastSmooth keeps its own density
        // source (World.isSolidAt), so machines stay clickable in smooth mode.
        // Phase 9: shaped cells (slabs/stairs/slopes) follow the same rule -
        // ShapeMesher renders their true geometry; the density field must not
        // swallow them in a blobby mound.
        int id = w.getBlock(x, y, z);
        if (id > 0 && BlockRegistry.get().def(id).renderType == 3) return false;
        if (id > 0 && w.shapeAt(x, y, z) != 0) return false;
        return Mesher.densitySolid(w, x, y, z);
    }

    private void emit(Buf buf) {
        int bx = cx * 16, bz = cz * 16;
        // x-aligned edges: lattice corners (i..i+1, j, k)
        for (int i = 0; i < 16; i++)
            for (int j = 0; j < 256; j++)
                for (int k = 0; k < 16; k++) {
                    int x0 = bx + i, y0 = j, z0 = bz + k;
                    boolean a = solid(w, x0, y0, z0), b = solid(w, x0 + 1, y0, z0);
                    if (a == b) continue;
                    quadForEdge(buf, x0, y0, z0, x0 + 1, y0, z0, a, b, 0);
                }
        for (int i = 0; i < 16; i++)
            for (int j = 0; j < 255; j++)
                for (int k = 0; k < 16; k++) {
                    int x0 = bx + i, y0 = j, z0 = bz + k;
                    boolean a = solid(w, x0, y0, z0), b = solid(w, x0, y0 + 1, z0);
                    if (a == b) continue;
                    quadForEdge(buf, x0, y0, z0, x0, y0 + 1, z0, a, b, 1);
                }
        for (int i = 0; i < 16; i++)
            for (int j = 0; j < 256; j++)
                for (int k = 0; k < 16; k++) {
                    // Phase 8 watertight fix: k < 15 skipped the z-edge whose
                    // low corner sits at local z=15 (crossing into the +Z
                    // neighbor) - and NO chunk ever emitted it, leaving a
                    // permanent open seam along every +Z chunk border in
                    // smooth mode ("see straight through the world"). The
                    // x-loop already ran to 16 for exactly this reason.
                    int x0 = bx + i, y0 = j, z0 = bz + k;
                    boolean a = solid(w, x0, y0, z0), b = solid(w, x0, y0, z0 + 1);
                    if (a == b) continue;
                    quadForEdge(buf, x0, y0, z0, x0, y0, z0 + 1, a, b, 2);
                }
    }

    /**
     * Emits the quad formed by the 4 cells around a sign-changing edge.
     * Cells may live in neighboring chunks - computed statelessly.
     */
    private void quadForEdge(Buf buf, int ex0, int ey0, int ez0, int ex1, int ey1, int ez1, boolean solidLow, boolean solidHigh, int axis) {
        // perpendicular unit axes around the edge
        int px, py, pz, qx, qy, qz;
        if (axis == 0) { px = 0; py = 1; pz = 0; qx = 0; qy = 0; qz = 1; }
        else if (axis == 1) { px = 1; py = 0; pz = 0; qx = 0; qy = 0; qz = 1; }
        else { px = 1; py = 0; pz = 0; qx = 0; qy = 1; qz = 0; }

        int[] cA = cellVertex(ex0 - px, ey0 - py, ez0 - pz);
        int[] cB = cellVertex(ex0 - qx, ey0 - qy, ez0 - qz);
        int[] cC = cellVertex(ex0 - px - qx, ey0 - py - qy, ez0 - pz - qz);
        int[] cD = cellVertex(ex0, ey0, ez0);
        if (cA == null || cB == null || cC == null || cD == null) return;

        int bufA = bufIdx(cA), bufB = bufIdx(cB), bufC = bufIdx(cC), bufD = bufIdx(cD);
        if (bufA < 0 || bufB < 0 || bufC < 0 || bufD < 0) return;

        // orient so the computed quad normal matches the field normal (solid -> air)
        double[] n = normalAt(buf, bufA);
        if (n == null) return;
        float ax = opaque.v[bufA * 13], ay = opaque.v[bufA * 13 + 1], az = opaque.v[bufA * 13 + 2];
        float bx2 = opaque.v[bufB * 13], by2 = opaque.v[bufB * 13 + 1], bz2 = opaque.v[bufB * 13 + 2];
        float cx2 = opaque.v[bufC * 13], cy2 = opaque.v[bufC * 13 + 1], cz2 = opaque.v[bufC * 13 + 2];
        double ux = bx2 - ax, uy = by2 - ay, uz = bz2 - az;
        double vx = cx2 - ax, vy = cy2 - ay, vz = cz2 - az;
        double qnx = uy * vz - uz * vy, qny = uz * vx - ux * vz, qnz = ux * vy - uy * vx;
        double dot = qnx * n[0] + qny * n[1] + qnz * n[2];
        if (dot > 0) buf.quad(bufA, bufB, bufC, bufD); else buf.quad(bufA, bufD, bufC, bufB);
    }

    private int bufIdx(int[] cv) { return cv[0]; }

    /**
     * Vertex for the cell with min-corner (x,y,z). Returns {vertIndex, bufTag} or null
     * if the cell has no sign change. vertIndex indexes the buffer that owns it.
     */
    private int[] cellVertex(int x, int y, int z) {
        long key = ((long) (x & 0xFFFF) << 48) ^ ((long) (z & 0xFFFF) << 16) ^ y;
        int[] cached = cellVerts.get(key);
        if (cached != null) return cached;

        boolean[] s = new boolean[8];
        int count = 0;
        for (int i = 0; i < 8; i++) {
            s[i] = solid(w, x + (i & 1), y + ((i >> 1) & 1), z + ((i >> 2) & 1));
            if (s[i]) count++;
        }
        if (count == 0 || count == 8) {
            int[] none = {-1, -1};
            cellVerts.put(key, none);
            return none;
        }

        // average all edge crossings
        double sx = 0, sy = 0, sz = 0;
        int crossings = 0;
        int[][] edges = {
                {0, 1}, {2, 3}, {4, 5}, {6, 7}, // x edges
                {0, 2}, {1, 3}, {4, 6}, {5, 7}, // y edges
                {0, 4}, {1, 5}, {2, 6}, {3, 7}  // z edges
        };
        for (int[] e : edges) {
            boolean a = s[e[0]], b = s[e[1]];
            if (a == b) continue;
            int ax = x + (e[0] & 1), ay = y + ((e[0] >> 1) & 1), az = z + ((e[0] >> 2) & 1);
            int bx2 = x + (e[1] & 1), by2 = y + ((e[1] >> 1) & 1), bz2 = z + ((e[1] >> 2) & 1);
            double t = 0.5;
            sx += ax + (bx2 - ax) * t;
            sy += ay + (by2 - ay) * t;
            sz += az + (bz2 - az) * t;
            crossings++;
        }
        if (crossings == 0) {
            int[] none = {-1, -1};
            cellVerts.put(key, none);
            return none;
        }
        double px = sx / crossings, py = sy / crossings, pz = sz / crossings;

        double[] n = World.DensityField.grad(w, px, py, pz); // points from solid to air
        float ao = (float) (1.0 - Math.min(0.45, Math.abs(World.DensityField.density(w, px, py, pz)) * 0.5));

        // dominant block id for texturing (sample the solid side)
        int[] domCell = {
                (int) Math.floor(px + n[0] * 0.7),
                (int) Math.floor(py + n[1] * 0.7),
                (int) Math.floor(pz + n[2] * 0.7)};
        int domId = w.getBlock(domCell[0], domCell[1], domCell[2]);
        if (domId <= 0 || !Blocks.solid(domId)) {
            domId = w.getBlock((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz));
            if (domId <= 0) domId = Blocks.STONE;
        }
        // Phase 3A: stressed surface cells ride the ao slot (visor heatmap)
        float aoSlot = Mesher.encodeAO(ao, w.stressAt(domCell[0], domCell[1], domCell[2]));
        BlockRegistry.Def def = BlockRegistry.get().def(domId);
        int layer = def.layerTop >= 0 ? def.layerTop : def.layerSide >= 0 ? def.layerSide : 0;

        // light from the air side
        int[] airCell = {
                (int) Math.floor(px - n[0] * 0.7),
                (int) Math.floor(py - n[1] * 0.7),
                (int) Math.floor(pz - n[2] * 0.7)};
        int sky = w.getSky(airCell[0], airCell[1], airCell[2]);
        int blk = w.getBlk(airCell[0], airCell[1], airCell[2]);

        float emis = def.emissive ? 1f : 0f;
        int vi = opaque.vert(
                (float) px, (float) py, (float) pz,
                0f, 0f, layer,
                (float) n[0], (float) n[1], (float) n[2],
                sky / 15f, blk / 15f, aoSlot, emis);
        int[] rec = {vi, 0};
        cellVerts.put(key, rec);
        return rec;
    }

    private double[] normalAt(Buf buf, int vertIndex) {
        int base = vertIndex * 13;
        if (base + 8 >= opaque.vn) return null;
        float nx = opaque.v[base + 6], ny = opaque.v[base + 7], nz = opaque.v[base + 8];
        double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l < 1e-6) return null;
        return new double[]{nx / l, ny / l, nz / l};
    }

    /** Extra features that keep their block look even in smooth mode. */
    static final class MesherExtras {
        static void addCutoutCubesAndLiquids(BlockView w, Chunk c, Buf opaque, Buf cutout, Buf trans, Buf liquid) {
            int bx = c.cx * 16, bz = c.cz * 16;
            for (int ly = 0; ly < Chunk.SY; ly++)
                for (int lz = 0; lz < 16; lz++)
                    for (int lx = 0; lx < 16; lx++) {
                        int id = c.getBlock(lx, ly, lz);
                        if (id == 0) continue;
                        BlockRegistry.Def def = BlockRegistry.get().def(id);
                        int wx = bx + lx, wy = ly, wz = bz + lz;
                        if (def.liquid) {
                            Mesher.liquidCells(w, liquid, wx, wy, wz, id);
                        } else if (def.renderType == 1) {
                            Mesher.cross(w, cutout, wx, wy, wz, def);
                        } else if (def.renderType == 2) {
                            Mesher.flatQuad(w, cutout, wx, wy, wz, def);
                        } else if (w.shapeAt(wx, wy, wz) != 0 && def.solid) {
                            // Phase 9: shaped cells keep their true geometry in smooth mode
                            ShapeMesher.emitShape(w, opaque, wx, wy, wz, def, w.shapeAt(wx, wy, wz));
                        } else if (def.cutout && def.solid) {
                            cubeNoCullSame(w, cutout, wx, wy, wz, def);
                        } else if (def.translucent && !def.cutout && def.solid) {
                            cubeNoCullSame(w, trans, wx, wy, wz, def);
                        }
                        // solid opaque terrain is handled by SurfaceNets
                    }
        }

        /** Cutout/translucent cubes (leaves, glass) drawn as cubes even in smooth mode. */
        private static void cubeNoCullSame(BlockView w, Buf b, int x, int y, int z, BlockRegistry.Def def) {
            for (int f = 0; f < 6; f++) {
                int[] n = Mesher.FACE_N[f];
                int nb = w.getBlock(x + n[0], y + n[1], z + n[2]);
                if (nb == -1) continue;
                if (nb == def.id) continue;
                if (Blocks.opaque(nb) && !Blocks.cutout(nb)) continue;
                int layer = def.layerTop >= 0 && f == 0 ? def.layerTop : def.layerSide >= 0 ? def.layerSide : def.layerTop;
                int sky = w.getSky(x + n[0], y + n[1], z + n[2]), blk = w.getBlk(x + n[0], y + n[1], z + n[2]);
                float emis = def.emissive ? 1f : 0f;
                int vi = b.vn / b.vertFloats;
                float[] verts = Mesher.FACE_V[f];
                float[] uvs = Mesher.FACE_UV[f];
                for (int k = 0; k < 4; k++)
                    b.vert(x + verts[k * 3], y + verts[k * 3 + 1], z + verts[k * 3 + 2],
                            uvs[k * 2], uvs[k * 2 + 1], layer, n[0], n[1], n[2],
                            sky / 15f, blk / 15f, def.cutout ? 2f : 1f, emis);
                b.quad(vi, vi + 1, vi + 2, vi + 3);
            }
        }
    }

    private static final class MesherHeight {
        static float heightOf(int lvl) {
            if (lvl >= 8) return 0.875f;
            return 0.12f + 0.72f * (lvl - 1) / 7f;
        }
    }
}
