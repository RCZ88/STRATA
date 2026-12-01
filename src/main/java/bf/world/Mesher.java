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

                    // (Wave 2) fractional natural columns fall through to
                    // cube() with their height: the unified watertight path
                    // emits top faces at y+h, side faces with skirts and
                    // world-Y V coordinates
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

    /** Wave 2 watertight fractional cube emission. One code path for full
     *  and fractional cells:
     *  - the top (+Y) face sits at y + steps/8 (fractional tops are NEVER
     *    culled - the air gap above cannot be covered);
     *  - the bottom (-Y) face at y is culled only by a neighbor below whose
     *    top actually reaches the plane (full cells only);
     *  - side faces span [y + cover/8, y + steps/8] where cover is the
     *    neighbor's own height in 1/8 steps - a taller cell emits its exposed
     *    step over a shorter neighbor (the watertight skirt, zero cracks at
     *    cliffs, chunk borders and prefab edges);
     *  - side-face V coordinates are world-Y anchored (cell-relative =
     *    world-Y mod 1 for integer cells) so brick/soil courses align
     *    seamlessly across 3/8, 5/8 and 8/8 neighbors without stretching
     *    texels or distorting POM. */
    private static void cube(BlockView w, Buf b, int x, int y, int z, BlockRegistry.Def def) {
        // fractional heights apply to Class N natural cells only; every other
        // cell is a full cube regardless of stale sidecar data
        int steps = def.solid && def.renderType == 0 && Blocks.isNatural(def.id)
                ? w.fracStepsAt(x, y, z) : 8;
        float h = steps / 8.0f;
        for (int f = 0; f < 6; f++) {
            int[] n = FACE_N[f];
            if (n[1] > 0) {
                // top face at y + h
                if (steps == 8 && coveredByNeighbor(w, x, y + 1, z, def)) continue;
                emitCubeFace(w, b, x, y, z, def, 0, y + h, y + h);
            } else if (n[1] < 0) {
                // bottom face at y: a fractional neighbor below never
                // reaches the plane, so it can never cull this face
                if (w.fracStepsAt(x, y - 1, z) == 8 && coveredByNeighbor(w, x, y - 1, z, def)) continue;
                emitCubeFace(w, b, x, y, z, def, 1, y, y);
            } else {
                // side face spanning [y + cover/8, y + steps/8]
                int cover = sideCover(w, x + n[0], y, z + n[2], def);
                if (cover >= steps) continue;
                emitCubeFace(w, b, x, y, z, def, f, y + cover / 8.0f, y + h);
            }
        }
    }

    /** Wave 2: does the cell at (nx, ny, nz) cover a flush ±Y boundary plane
     *  of a FULL self cell? Unloaded space counts as covered (the legacy
     *  "never mesh against unloaded" rule). */
    private static boolean coveredByNeighbor(BlockView w, int nx, int ny, int nz, BlockRegistry.Def self) {
        int nb = w.getBlock(nx, ny, nz);
        if (nb == -1) return true;
        boolean cutoutCube = self.cutout && self.renderType == 0;
        if (Blocks.occluder(nb) && w.shapeAt(nx, ny, nz) == 0) return true;
        return nb == self.id && !cutoutCube && w.shapeAt(nx, ny, nz) == 0;
    }

    /** Wave 2: vertical coverage (1/8 steps) a same-level side neighbor
     *  provides against self's side face spanning [y, y + steps/8].
     *  0 = no coverage; 8 = fully covered (legacy full-cube cull). */
    private static int sideCover(BlockView w, int nx, int y, int nz, BlockRegistry.Def self) {
        int nb = w.getBlock(nx, y, nz);
        if (nb == -1) return 8;   // never mesh against unloaded space
        if (w.shapeAt(nx, y, nz) != 0) return 0;
        boolean cutoutCube = self.cutout && self.renderType == 0;
        if (Blocks.occluder(nb) || (nb == self.id && !cutoutCube))
            return w.fracStepsAt(nx, y, nz);
        return 0;
    }

    /** Emits one (possibly partial-span) cube face between world-Y heights
     *  yLo..yHi. Side faces get world-Y anchored V coordinates (the vertex's
     *  world Y relative to the cell base - identical to the legacy 0..1 for
     *  full cells, a correct sub-span for fractional cells). */
    private static void emitCubeFace(BlockView w, Buf b, int x, int y, int z, BlockRegistry.Def def,
                                      int f, float yLo, float yHi) {
        int[] n = FACE_N[f];
        int layer = layerOf(def, f);
        int tx = x + n[0], ty = y + n[1], tz = z + n[2];
        int sky = w.getSky(tx, ty, tz), blk = w.getBlk(tx, ty, tz);
        float emis = def.emissive ? 1f : 0f;
        int vi = b.vn / b.vertFloats;
        float[] verts = FACE_V[f];
        float[] uvs = FACE_UV[f];
        boolean side = n[1] == 0;
        int[] occl = new int[3];
        for (int k = 0; k < 4; k++) {
            float ox = verts[k * 3], oy = verts[k * 3 + 1], oz = verts[k * 3 + 2];
            float vy = oy == 0f ? yLo : yHi;
            float ao = vertexAO(w, x, y, z, f, k, occl);
            // sway marker encoded in the ao slot: 2 = gentle leaf sway;
            // stress bands (8..23) ride the same slot for strained cells;
            // electrical load bands (8..23) for powered machine/conduit
            // cells - stress has priority when both are present
            float aoSlot = def.cutout && def.renderType == 0 ? 2.0f
                    : encodeAO(ao, Math.max(w.stressAt(x, y, z), w.powerAt(x, y, z)));
            // world-Y side V: vertex world height minus the cell's integer
            // base = world-Y mod 1 for integer cells (legacy full faces are
            // bit-identical; fractional faces get the correct sub-span)
            float u = uvs[k * 2];
            float v = side ? (vy - y) : uvs[k * 2 + 1];
            b.vert(x + ox, vy, z + oz,
                    u, v, layer,
                    n[0], n[1], n[2],
                    sky / 15f, blk / 15f, aoSlot, emis);
        }
        b.quad(vi, vi + 1, vi + 2, vi + 3);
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
        // Wave 2 Class S ground anchoring: flora/decor sits flush on the
        // fractional terrain surface (offset -(1 - hBelow) when the cell
        // below is solid but shorter than a full block)
        float dy = groundDrop(w, x, y, z);
        float x0 = 0.15f + jx, x1 = 0.85f + jx, z0 = 0.15f + jz, z1 = 0.85f + jz;
        float[][] quads = {
                {x0, 0, z0, x1, 0, z1, x1, h, z1, x0, h, z0},
                {x0, 0, z1, x1, 0, z0, x1, h, z0, x0, h, z1}};

        for (float[] q : quads) {
            int vi = b.vn / b.vertFloats;
            float[][] uvs = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (int k = 0; k < 4; k++) {
                b.vert(x + q[k * 3], y + q[k * 3 + 1] + dy, z + q[k * 3 + 2],
                        uvs[k][0], uvs[k][1], layer,
                        0, 1, 0, sky / 15f, blk / 15f, 3f, emis);
            }
            b.quad(vi, vi + 1, vi + 2, vi + 3);
        }
    }

    /** Wave 2 Class S ground anchoring: the vertical drop that puts flora
     *  flush on a fractional surface; 0 on full/solid ground, liquids and
     *  world-floor columns. */
    static float groundDrop(BlockView w, int x, int y, int z) {
        if (y <= 0) return 0f;
        int below = w.getBlock(x, y - 1, z);
        if (below <= 0 || !Blocks.solid(below) || Blocks.liquid(below)) return 0f;
        int steps = w.fracStepsAt(x, y - 1, z);
        if (steps >= 8) return 0f;
        return -(1.0f - steps / 8.0f);
    }

    static void flatQuad(BlockView w, Buf b, int x, int y, int z, BlockRegistry.Def def) {
        int layer = def.layerTop >= 0 ? def.layerTop : def.layerSide;
        int sky = w.getSky(x, y, z), blk = w.getBlk(x, y, z);
        int vi = b.vn / b.vertFloats;
        float[][] pts = {{0.05f, 0.08f, 0.05f}, {0.95f, 0.08f, 0.05f}, {0.95f, 0.08f, 0.95f}, {0.05f, 0.08f, 0.95f}};
        // Wave 2 Class S ground anchoring (flat ground quads too)
        float dy = groundDrop(w, x, y, z);
        float[][] uvs = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int k = 0; k < 4; k++)
            b.vert(x + pts[k][0], y + pts[k][1] + dy, z + pts[k][2],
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

        // Wave 2 liquid shoreline coupling: when the liquid sits above a
        // submerged fractional bed (hBelow < 1), the liquid floor sinks to
        // y - (1 - hBelow) so water hugs fractional riverbeds, shorelines
        // and drained basins with ZERO air gap
        float yFloor = y;
        {
            int belowId = w.getBlock(x, y - 1, z);
            if (belowId > 0 && Blocks.solid(belowId) && !Blocks.liquid(belowId)) {
                int bs = w.fracStepsAt(x, y - 1, z);
                if (bs < 8) yFloor = y - (1f - bs / 8f);
            }
        }

        // Phase 8: dominant OUTFLOW direction from the live CA level gradient
        // (empty/permeable neighbors read level 0 - water visibly races toward
        // open spill edges). Normalized to <=1 for the dual-scroll normal maps.
        float fx = neighborLevel(w, x - 1, y, z, id, lvl) - neighborLevel(w, x + 1, y, z, id, lvl);
        float fz = neighborLevel(w, x, y, z - 1, id, lvl) - neighborLevel(w, x, y, z + 1, id, lvl);
        float fl = (float) Math.sqrt(fx * fx + fz * fz);
        if (fl > 1f) { fx /= fl; fz /= fl; }

        int above = w.getBlock(x, y + 1, z);
        boolean topOpen = above != id && !Blocks.occluder(above);
        // G1.4 VERTICAL WATER CURTAINS: when the liquid column continues above
        // this cell, every side face spans the FULL cell height [y, y+1] - the
        // band's top edge is exactly the cell above's band bottom edge, so a
        // waterfall renders as ONE continuous curtain from top to bottom
        // instead of 0.94-high slices with 0.06 air gaps between them.
        boolean columnAbove = above == id;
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
        // side faces: height-aware coverage against fractional neighbors
        // (their own height) and fractional neighbor beds, so the liquid
        // wraps the shoreline with no air gap and no hidden water
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int nx = x + d[0], nz = z + d[1];
            int nb = w.getBlock(nx, y, nz);
            if (nb == -1) continue;
            if (Blocks.translucent(nb) && !Blocks.cross(nb) && nb != 0 && !Blocks.liquid(nb)) continue;
            // top edge = shared corner heights (or the full cell when a column
            // continues above - the watertight waterfall curtain)
            float ha, hb;
            if (d[0] == 1) { ha = cornerH(w, x, y, z, 1, 0, id, ownH); hb = cornerH(w, x, y, z, 1, 1, id, ownH); }
            else if (d[0] == -1) { ha = cornerH(w, x, y, z, 0, 1, id, ownH); hb = cornerH(w, x, y, z, 0, 0, id, ownH); }
            else if (d[1] == 1) { ha = cornerH(w, x, y, z, 0, 1, id, ownH); hb = cornerH(w, x, y, z, 1, 1, id, ownH); }
            else { ha = cornerH(w, x, y, z, 1, 0, id, ownH); hb = cornerH(w, x, y, z, 0, 0, id, ownH); }
            float topEdge;
            if (columnAbove) { topEdge = 1f; ha = 1f; hb = 1f; }
            else topEdge = Math.max(ha, hb);
            // G1.4 ROOT-CAUSE NOTE: topEdge/ha/hb are CELL-RELATIVE heights
            // (0..1 above the cell base). The old code compared them against
            // the ABSOLUTE world-Y neighbor top (nbTop = y..) so the upper
            // side band NEVER emitted after the Wave-2 refactor - water read as
            // thin floating sheets with no vertical faces at all. Every
            // comparison below now uses relative units.
            // ---- G1.4 same-liquid neighbor with a LOWER surface: emit the
            // exposed band (stepped drops / gradient surfaces stay visually
            // connected instead of a hidden step edge). Fully covered (the
            // column continues above the neighbor, or its surface reaches our
            // top edge) -> no face, the classic no-faces-between-liquid rule.
            if (nb == id) {
                if (w.getBlock(nx, y + 1, nz) == id) continue;   // column continues there
                int nbLvl = w.getFlowAt(nx, y, nz);
                if (nbLvl <= 0) nbLvl = 8;
                float nbSurfRel = heightOf(nbLvl);            // relative 0..0.94
                if (nbSurfRel >= topEdge - 1e-4f) continue;
                int skyN = w.getSky(nx, y + 1, nz), blkN = w.getBlk(nx, y + 1, nz);
                if (skyN == 0) { skyN = skyA; blkN = blkA; }
                // lower edge: the sunk floor skirt, clamped into the band
                float skirtRel = Math.max(yFloor, bedTopAt(w, nx, y, nz)) - y;
                float loRel = Math.min(Math.max(nbSurfRel, skirtRel), topEdge);
                if (loRel < topEdge - 1e-4f)
                    liquidSideBand(b, x, y, z, d, y + loRel, ha, hb, skyN, blkN, emis, lvlF, fx, fz);
                continue;
            }
            // neighbor cover at this level (RELATIVE 0..1): full-cube occluders
            // cover up to their fractional top; everything else covers nothing
            float nbCover = 0f;
            if (Blocks.occluder(nb) && w.shapeAt(nx, y, nz) == 0)
                nbCover = w.fracStepsAt(nx, y, nz) / 8f;
            // the neighbor's bed covers the plane from below (shoreline)
            float bedTopN = bedTopAt(w, nx, y, nz);
            int sky = w.getSky(nx, y, nz), blk = w.getBlk(nx, y, nz);
            if (sky == 0 && Blocks.occluder(w.getBlock(nx, y, nz))) { sky = skyA; blk = blkA; }
            // lower band: the sunk floor skirt [max(yFloor, bedTopN), y]
            float skirtBottom = Math.max(yFloor, bedTopN);
            if (skirtBottom < y - 1e-4f)
                liquidSideBand(b, x, y, z, d, skirtBottom, 0f, 0f, sky, blk, emis, lvlF, fx, fz);
            // upper band: exposed water above a shorter neighbor
            // [y + nbCover, y + corner heights]
            if (nbCover < topEdge - 1e-4f)
                liquidSideBand(b, x, y, z, d, y + nbCover, ha, hb, sky, blk, emis, lvlF, fx, fz);
        }
        // bottom face (waterfall undersides) - at the sunk floor when the
        // bed below is fractional
        int below = w.getBlock(x, y - 1, z);
        if (below != id && !Blocks.occluder(below) && below != -1) {
            int sky = w.getSky(x, y - 1, z), blk = w.getBlk(x, y - 1, z);
            int vi = b.vn / b.vertFloats;
            b.vert(x, yFloor, z, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(x + 1, yFloor, z, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(x + 1, yFloor, z + 1, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(x, yFloor, z + 1, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.quad(vi, vi + 1, vi + 2, vi + 3);
        }
    }

    /** The top of the solid bed below a liquid cell (fractional beds sink the
     *  skirt accordingly); y-1 when there is no covering bed. G1.4: shared by
     *  the same-liquid lower-surface band and the classic side-face path. */
    private static float bedTopAt(BlockView w, int nx, int y, int nz) {
        if (y <= 0) return y - 1f;
        int bedNb = w.getBlock(nx, y - 1, nz);
        if (bedNb != -1 && Blocks.occluder(bedNb) && w.shapeAt(nx, y - 1, nz) == 0)
            return (y - 1f) + w.fracStepsAt(nx, y - 1, nz) / 8f;
        return y - 1f;
    }

    /** One liquid side-face band: bottom edge at yb, top edge at y + ha / y + hb
     *  (ha = hb = 0 gives the flat-topped shoreline skirt band). */
    private static void liquidSideBand(Buf b, int x, int y, int z, int[] d,
                                       float yb, float ha, float hb,
                                       int sky, int blk, float emis, float lvlF, float fx, float fz) {
        float px = d[0] == 1 ? x + 1 : x;
        float pz = d[1] == 1 ? z + 1 : z;
        int vi = b.vn / b.vertFloats;
        if (d[0] != 0) {
            boolean plus = d[0] == 1;
            float zA = plus ? z : z + 1;
            float zB = plus ? z + 1 : z;
            b.vert(px, yb, zA, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(px, yb, zB, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(px, y + hb, zB, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(px, y + ha, zA, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
        } else {
            boolean plus = d[1] == 1;
            float xA = plus ? x : x + 1;
            float xB = plus ? x + 1 : x;
            b.vert(xA, yb, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(xB, yb, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(xB, y + hb, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
            b.vert(xA, y + ha, pz, sky / 15f, blk / 15f, emis, lvlF, fx, fz);
        }
        b.quad(vi, vi + 1, vi + 2, vi + 3);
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

    /** Smooth-mode opaque cell test over any BlockView (delegates to the
     *  DensityField; kept here because SurfaceNets calls it as
     *  Mesher.densitySolid(view, x, y, z)). */
    public static boolean densitySolid(BlockView w, int x, int y, int z) {
        return DensityField.densitySolid(w, x, y, z);
    }

}
