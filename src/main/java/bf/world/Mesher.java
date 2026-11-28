package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;

/**
 * Block-mode mesher. Three buffers per chunk: opaque, cutout, translucent.
 *
 * Water gap fixes:
 *  - no faces between two liquid cells (the old checkerboard z-fight source)
 *  - side faces take their top edge from averaged corner heights, so adjacent
 *    cells of different levels remain watertight
 *  - top faces use 4-corner height averaging for a smooth flowing surface
 *  - translucent cubes (glass/ice) suppress adjacent liquid faces (no coplanar pairs)
 */
public final class Mesher {

    public static final class Buf {
        public float[] v = new float[4096];
        public int vn = 0;
        public int[] i = new int[2048];
        public int in = 0;

        void ensureV(int n) {
            if (vn + n > v.length) {
                float[] nv = new float[Math.max(v.length * 2, vn + n)];
                System.arraycopy(v, 0, nv, 0, vn);
                v = nv;
            }
        }
        void ensureI(int n) {
            if (in + n > i.length) {
                int[] ni = new int[Math.max(i.length * 2, in + n)];
                System.arraycopy(i, 0, ni, 0, in);
                i = ni;
            }
        }
        public void quad(int a, int b, int c, int d) {
            ensureI(6);
            i[in++] = a; i[in++] = b; i[in++] = c;
            i[in++] = a; i[in++] = c; i[in++] = d;
        }
        public int vert(float... f) {
            int idx = vn / vertFloats;
            ensureV(f.length);
            for (float x : f) v[vn++] = x;
            return idx;
        }
        public final int vertFloats;
        public int base;

        public Buf(int vertFloats) { this.vertFloats = vertFloats; }
        public void clear() { vn = 0; in = 0; }
    }

    // face tables: +Y, -Y, -Z, +Z, -X, +X
    public static final int[][] FACE_N = {
            {0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    public static final float[][] FACE_V = {
            {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0},
            {0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1},
            {1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0},
            {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1},
            {0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0},
            {1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1}};
    public static final float[][] FACE_UV = {
            {0, 0, 0, 1, 1, 1, 1, 0},
            {0, 0, 1, 0, 1, 1, 0, 1},
            {0, 0, 1, 0, 1, 1, 0, 1},
            {0, 0, 1, 0, 1, 1, 0, 1},
            {0, 0, 1, 0, 1, 1, 0, 1},
            {0, 0, 1, 0, 1, 1, 0, 1}};

    /** layer for face: 0=top(+Y),1=bottom(-Y),2..5=side */
    private static int layerOf(BlockRegistry.Def def, int face) {
        if (face == 0) return def.layerTop >= 0 ? def.layerTop : def.layerSide;
        if (face == 1) return def.layerBottom >= 0 ? def.layerBottom : def.layerSide;
        return def.layerSide >= 0 ? def.layerSide : def.layerTop;
    }

    // ------------------------------------------------------------------ block mode

    public static Buf[] buildBlock(BlockView w, Chunk c) {
        // vertex layouts come from ONE place (bf.gfx.VertexFormat): 13-float
        // terrain (pos3 uv2 layer1 normal3 sky1 blk1 ao1 emis1) and 7-float liquid
        Buf opaque = new Buf(bf.gfx.VertexFormat.CHUNK_FLOATS),
            cutout = new Buf(bf.gfx.VertexFormat.CHUNK_FLOATS),
            trans = new Buf(bf.gfx.VertexFormat.CHUNK_FLOATS),
            liquid = new Buf(bf.gfx.VertexFormat.LIQUID_FLOATS);
        int bx = c.cx * 16, bz = c.cz * 16;

        for (int ly = 0; ly < Chunk.SY; ly++) {
            for (int lz = 0; lz < 16; lz++) {
                for (int lx = 0; lx < 16; lx++) {
                    int id = c.getBlock(lx, ly, lz);
                    if (id == 0) continue;
                    int wx = bx + lx, wy = ly, wz = bz + lz;
                    BlockRegistry.Def def = BlockRegistry.get().def(id);

                    if (def.liquid) { liquidCells(w, liquid, wx, wy, wz, id); continue; }
                    if (def.renderType == 1) { cross(w, cutout, wx, wy, wz, def); continue; }
                    if (def.renderType == 2) { flatQuad(w, cutout, wx, wy, wz, def); continue; }
                    // renderType 3 (machines): no chunk geometry at all - the
                    // DesignBridge boxmodel renders through the dynamic mesh
                    // path; the CELL itself stays solid+opaque so neighbor face
                    // culling and physics stay exact (never any air gap).
                    if (def.renderType == 3) continue;

                    // Phase 9: non-cube shapes mesh their TRUE geometry
                    int shape = w.shapeAt(wx, wy, wz);
                    if (shape != 0 && def.solid) {
                        ShapeMesher.emitShape(w, opaque, wx, wy, wz, def, shape);
                        continue;
                    }

                    if (def.translucent && !def.cutout) {
                        cube(w, trans, wx, wy, wz, def);
                    } else if (def.cutout && def.renderType == 0) {
                        // cutout full cubes (leaves): routed to the CUTOUT buffer
                        // (drawn with culling off + alpha discard) instead of the
                        // opaque buffer - holes in the tile no longer read as
                        // see-through air inside an "opaque" block
                        cube(w, cutout, wx, wy, wz, def);
                    } else {
                        cube(w, opaque, wx, wy, wz, def);
                    }
                }
            }
        }
        return new Buf[]{opaque, cutout, trans, liquid};
    }

    private static boolean faceVisible(BlockView w, int nx, int ny, int nz, int selfId, BlockRegistry.Def self) {
        int nb = w.getBlock(nx, ny, nz);
        if (nb == -1) return false;                    // never mesh against unloaded space
        // merge same blocks (leaves/glass/water) - EXCEPT cutout full cubes
        // AND EXCEPT shaped cells (Phase 9): a slab next to a same-material full
        // cube must never swallow the cube's face ("non-cube cells must never
        // cull adjacent full-cube faces")
        boolean cutoutCube = self.cutout && self.renderType == 0;
        if (nb == selfId && !cutoutCube && w.shapeAt(nx, ny, nz) == 0) return false;
        // Round 5 P0 + Phase 9: only FULL-CUBE opaque blocks occlude. Machine
        // cells (renderType 3) render as narrower boxmodels and SHAPED cells
        // (slabs/stairs/slopes) render partial geometry - neither may cull a
        // neighbor face or void seams appear behind them.
        if (Blocks.occluder(nb) && w.shapeAt(nx, ny, nz) == 0) return false;
        if (self.liquid && Blocks.translucent(nb) && !Blocks.cross(nb) && nb != 0) return false; // no coplanar pairs with glass
        if (Blocks.liquid(nb) && !self.liquid && !self.cutout && !self.translucent) return true; // solid vs water: draw
        return true;
    }

    private static void cube(BlockView w, Buf b, int x, int y, int z, BlockRegistry.Def def) {
        for (int f = 0; f < 6; f++) {
            int[] n = FACE_N[f];
            if (!faceVisible(w, x + n[0], y + n[1], z + n[2], def.id, def)) continue;
            int layer = layerOf(def, f);
            int tx = x + n[0], ty = y + n[1], tz = z + n[2];
            int sky = w.getSky(tx, ty, tz), blk = w.getBlk(tx, ty, tz);
            float emis = def.emissive ? 1f : 0f;
            int vi = b.vn / b.vertFloats;
            float[] verts = FACE_V[f];
            float[] uvs = FACE_UV[f];
            int[] occl = new int[3];
            for (int k = 0; k < 4; k++) {
                float ox = verts[k * 3], oy = verts[k * 3 + 1], oz = verts[k * 3 + 2];
                float ao = vertexAO(w, x, y, z, f, k, occl);
                // sway marker encoded in the ao slot: 2 = gentle leaf sway;
                // stress bands (8..23) ride the same slot for strained cells;
                // electrical load bands (8..23) for powered machine/conduit
                // cells - stress has priority when both are present
                float aoSlot = def.cutout && def.renderType == 0 ? 2.0f
                        : encodeAO(ao, Math.max(w.stressAt(x, y, z), w.powerAt(x, y, z)));
                b.vert(x + ox, y + oy, z + oz,
                        uvs[k * 2], uvs[k * 2 + 1], layer,
                        n[0], n[1], n[2],
                        sky / 15f, blk / 15f, aoSlot, emis);
            }
            b.quad(vi, vi + 1, vi + 2, vi + 3);
        }
    }

    private static float vertexAO(BlockView w, int x, int y, int z, int f, int k, int[] occl) {
        int[] n = FACE_N[f];
        int ax = x + n[0], ay = y + n[1], az = z + n[2];
        // tangent axes
        int tx, ty, tz, bx2, by2, bz2;
        if (n[1] != 0) { tx = 1; ty = 0; tz = 0; bx2 = 0; by2 = 0; bz2 = 1; }
        else if (n[0] != 0) { tx = 0; ty = 1; tz = 0; bx2 = 0; by2 = 0; bz2 = 1; }
        else { tx = 1; ty = 0; tz = 0; bx2 = 0; by2 = 1; bz2 = 0; }
        // corner sign from vertex offsets
        float[] verts = FACE_V[f];
        float ox = verts[k * 3], oy = verts[k * 3 + 1], oz = verts[k * 3 + 2];
        int s1 = (dot(ox, oy, oz, tx, ty, tz) > 0.5f) ? 1 : -1;
        int s2 = (dot(ox, oy, oz, bx2, by2, bz2) > 0.5f) ? 1 : -1;
        boolean side1 = ShapeMesher.fullOccluderAt(w, ax + tx * s1, ay + ty * s1, az + tz * s1);
        boolean side2 = ShapeMesher.fullOccluderAt(w, ax + bx2 * s2, ay + by2 * s2, az + bz2 * s2);
        boolean corner = ShapeMesher.fullOccluderAt(w, ax + tx * s1 + bx2 * s2, ay + ty * s1 + by2 * s2, az + tz * s1 + bz2 * s2);
        occl[0] = side1 ? 1 : 0;
        if (side1 && side2) return 0.45f;
        int sum = (side1 ? 1 : 0) + (side2 ? 1 : 0) + (corner ? 1 : 0);
        return 1f - 0.17f * sum;
    }

    private static float dot(float x, float y, float z, int a, int b, int c) {
        return x * a + y * b + z * c;
    }

    static void cross(BlockView w, Buf b, int x, int y, int z, BlockRegistry.Def def) {        int layer = def.layerSide >= 0 ? def.layerSide : def.layerTop;
        float jx = (hash(x, z) - 0.5f) * 0.24f, jz = (hash(x * 7 + 3, z * 5 + 1) - 0.5f) * 0.24f;
        int tx = x, ty = y + 1, tz = z;
        int sky = w.getSky(tx, ty, tz), blk = w.getBlk(tx, ty, tz);
        float emis = def.emissive ? 1f : 0f;
        float h = def.renderType == 1 ? 1f : 1f;
        float x0 = 0.15f + jx, x1 = 0.85f + jx, z0 = 0.15f + jz, z1 = 0.85f + jz;
        float[][] quads = {
                {x0, 0, z0, x1, 0, z1, x1, h, z1, x0, h, z0},
                {x0, 0, z1, x1, 0, z0, x1, h, z0, x0, h, z1}};

        for (float[] q : quads) {
            int vi = b.vn / b.vertFloats;
            float[][] uvs = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (int k = 0; k < 4; k++) {
                b.vert(x + q[k * 3], y + q[k * 3 + 1], z + q[k * 3 + 2],
                        uvs[k][0], uvs[k][1], layer,
                        0, 1, 0, sky / 15f, blk / 15f, 3f, emis);
            }
            b.quad(vi, vi + 1, vi + 2, vi + 3);
        }
    }

    static void flatQuad(BlockView w, Buf b, int x, int y, int z, BlockRegistry.Def def) {
        int layer = def.layerTop >= 0 ? def.layerTop : def.layerSide;
        int sky = w.getSky(x, y, z), blk = w.getBlk(x, y, z);
        int vi = b.vn / b.vertFloats;
        float[][] pts = {{0.05f, 0.08f, 0.05f}, {0.95f, 0.08f, 0.05f}, {0.95f, 0.08f, 0.95f}, {0.05f, 0.08f, 0.95f}};
        float[][] uvs = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int k = 0; k < 4; k++)
            b.vert(x + pts[k][0], y + pts[k][1], z + pts[k][2],
                    uvs[k][0], uvs[k][1], layer, 0, 1, 0, sky / 15f, blk / 15f, 1f, 0f);
        b.quad(vi, vi + 1, vi + 2, vi + 3);
    }

    private static float hash(int a, int b) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33;
        return ((h >>> 40) & 0xFFFFFF) / 16777215f;
    }

    // ------------------------------------------------------------------ liquids

    /** Liquid surface height by flow level: thin trickles sit at 0.12, full
     *  sources at 0.94 (Phase 3B: was 0.875 - dams and river gradients now read
     *  as visible level differences instead of a uniform slab). */
    private static float heightOf(int lvl) {
        if (lvl >= 8) return 0.94f;
        return 0.12f + 0.82f * (lvl - 1) / 7f;
    }

    static void liquidCells(BlockView w, Buf b, int x, int y, int z, int id) {
        int lvl = w.getFlowAt(x, y, z);
        if (lvl <= 0) lvl = 8;
        float lvlF = lvl / 8f;
        float ownH = heightOf(lvl);
        float emis = id == Blocks.LAVA ? 1f : 0f;
        int skyA = w.getSky(x, y + 1, z), blkA = w.getBlk(x, y + 1, z);
        if (skyA == 0 && w.getBlock(x, y + 1, z) != 0) { skyA = w.getSky(x, y, z); blkA = w.getBlk(x, y, z); }

        // Phase 8: dominant OUTFLOW direction from the live CA level gradient
        // (empty/permeable neighbors read level 0 - water visibly races toward
        // open spill edges). Normalized to <=1 for the dual-scroll normal maps.
        float fx = neighborLevel(w, x - 1, y, z, id, lvl) - neighborLevel(w, x + 1, y, z, id, lvl);
        float fz = neighborLevel(w, x, y, z - 1, id, lvl) - neighborLevel(w, x, y, z + 1, id, lvl);
        float fl = (float) Math.sqrt(fx * fx + fz * fz);
        if (fl > 1f) { fx /= fl; fz /= fl; }

        int above = w.getBlock(x, y + 1, z);
        boolean topOpen = above != id && !Blocks.occluder(above);
        if (topOpen) {
            float h00 = cornerH(w, x, y, z, 0, 0, id, ownH);
            float h10 = cornerH(w, x, y, z, 1, 0, id, ownH);
            float h11 = cornerH(w, x, y, z, 1, 1, id, ownH);
            float h01 = cornerH(w, x, y, z, 0, 1, id, ownH);
            int vi = b.vn / b.vertFloats;
            // +Y quad, CCW from above (9 floats: pos3, sky, blk, emis, lvl, flowX, flowZ)
            b.vert(x, y + h00, z, skyA / 15f, blkA / 15f, emis, lvlF, fx, fz);
            b.vert(x, y + h01, z + 1, skyA / 15f, blkA / 15f, emis, lvlF, fx, fz);
            b.vert(x + 1, y + h11, z + 1, skyA / 15f, blkA / 15f, emis, lvlF, fx, fz);
            b.vert(x + 1, y + h10, z, skyA / 15f, blkA / 15f, emis, lvlF, fx, fz);
            b.quad(vi, vi + 1, vi + 2, vi + 3);
        }
        // side faces
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int nx = x + d[0], nz = z + d[1];
            int nb = w.getBlock(nx, y, nz);
            if (nb == id) continue;
            if (Blocks.occluder(nb)) continue;
            if (Blocks.translucent(nb) && !Blocks.cross(nb) && nb != 0 && !Blocks.liquid(nb)) continue;
            if (nb == -1) continue;
            // top edge = shared corner heights
            float ha, hb;
            if (d[0] == 1) { ha = cornerH(w, x, y, z, 1, 0, id, ownH); hb = cornerH(w, x, y, z, 1, 1, id, ownH); }
            else if (d[0] == -1) { ha = cornerH(w, x, y, z, 0, 1, id, ownH); hb = cornerH(w, x, y, z, 0, 0, id, ownH); }
            else if (d[1] == 1) { ha = cornerH(w, x, y, z, 0, 1, id, ownH); hb = cornerH(w, x, y, z, 1, 1, id, ownH); }
            else { ha = cornerH(w, x, y, z, 1, 0, id, ownH); hb = cornerH(w, x, y, z, 0, 0, id, ownH); }
            int sky = w.getSky(nx, y, nz), blk = w.getBlk(nx, y, nz);
            if (sky == 0 && Blocks.occluder(w.getBlock(nx, y, nz))) { sky = skyA; blk = blkA; }
            float px = d[0] == 1 ? x + 1 : x;
            float pz = d[1] == 1 ? z + 1 : z;
            // build quad facing outward
            int vi = b.vn / b.vertFloats;
            if (d[0] != 0) {
                boolean plus = d[0] == 1;
                // corners along z: (px, y, z) and (px, y, z+1); winding for +X: (px,hb? ...)
                float zA = plus ? z : z + 1;
                float zB = plus ? z + 1 : z;
                b.vert(px, y, zA, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
                b.vert(px, y, zB, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
                b.vert(px, y + hb, zB, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
                b.vert(px, y + ha, zA, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            } else {
                boolean plus = d[1] == 1;
                float xA = plus ? x : x + 1;
                float xB = plus ? x + 1 : x;
                b.vert(xA, y, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
                b.vert(xB, y, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
                b.vert(xB, y + hb, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
                b.vert(xA, y + ha, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            }
            b.quad(vi, vi + 1, vi + 2, vi + 3);
        }
        // bottom face (waterfall undersides)
        int below = w.getBlock(x, y - 1, z);
        if (below != id && !Blocks.occluder(below) && below != -1) {
            int sky = w.getSky(x, y - 1, z), blk = w.getBlk(x, y - 1, z);
            int vi = b.vn / b.vertFloats;
            b.vert(x, y, z, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(x + 1, y, z, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(x + 1, y, z + 1, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(x, y, z + 1, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.quad(vi, vi + 1, vi + 2, vi + 3);
        }
    }

    /** Phase 8: neighbor CA level for the outflow gradient (0 when the
     *  neighbor is open/permeable so water races toward spill edges; a
     *  blocked or foreign cell reads as a wall = same level = no pull). */
    private static float neighborLevel(BlockView w, int x, int y, int z, int id, int ownLvl) {
        int nb = w.getBlock(x, y, z);
        if (nb == id) {
            int l = w.getFlowAt(x, y, z);
            return l <= 0 ? 8f : l;
        }
        if (nb == 0 || (Blocks.replaceable(nb) && !Blocks.liquid(nb))) return 0f;   // open spill
        return ownLvl;  // wall: same level, no gradient
    }

    /** Corner height with 4-cell averaging (the "flowing" look). A corner
     *  shared with a liquid cell that has liquid ABOVE it reads as a full
     *  column: waterfalls and submerged surfaces stay visually watertight. */
    private static float cornerH(BlockView w, int x, int y, int z, int cx, int cz, int id, float ownH) {
        int X = x + cx, Z = z + cz;
        float sum = 0; int n = 0;
        int[][] cells = {{X, Z}, {X - 1, Z}, {X, Z - 1}, {X - 1, Z - 1}};
        for (int[] cell : cells) {
            int b = w.getBlock(cell[0], y, cell[1]);
            if (b == id) {
                if (w.getBlock(cell[0], y + 1, cell[1]) == id) {
                    sum += 0.94f;   // submerged: column continues above
                } else {
                    sum += heightOf(Math.max(1, w.getFlowAt(cell[0], y, cell[1])));
                }
                n++;
            }
        }
        if (n == 0) return ownH;
        return Math.min(0.94f, sum / n);
    }

    /** Phase 3A: packs vertex AO + structural stress into the ao slot.
     *  0..1 = plain AO (legacy), 2/3 = sway/cross markers, 8..23 = stress
     * /power band ((v-8)/15); the shader decodes both without extra vertex
     * floats. encodeAO merges stress+power via max() at the call site. */
    public static float encodeAO(float ao, float band) {
        int lvl = Math.round(band * 15f);
        if (lvl <= 0) return ao;
        return 8f + Math.min(15, lvl);
    }

    /** Opaque cell test for density fields: solid, not cutout/translucent. */
    public static boolean densitySolid(BlockView w, int x, int y, int z) {
        int id = w.getBlock(x, y, z);
        if (id <= 0) return false;
        BlockRegistry.Def def = BlockRegistry.get().def(id);
        return def.solid && !def.cutout && !def.translucent;
    }

    /** Round 5 P0 helper (mesher test): does cell (x,y,z) count as a full-cube
     *  face occluder for its neighbors? Machine boxmodel cells (renderType 3)
     *  never do - their visible body is narrower than the cell. */
    public static boolean occluderAt(BlockView w, int x, int y, int z) {
        return Blocks.occluder(w.getBlock(x, y, z));
    }
}
