package bf.gfx;

import bf.entity.ItemEntity;
import bf.entity.Player;
import bf.game.ItemRegistry;
import bf.game.Tools;
import bf.world.World;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * STRATA Phase 2A: first-person viewmodel + dropped-item rendering.
 *
 * All meshes use the 13-float terrain layout and draw through the regular
 * chunk shader - world-space normals keep sun/RT lighting and fog math
 * exactly consistent with terrain, and no extra shader program is needed.
 *
 * Two coordinate paths:
 *  - HAND: authored in the camera basis (right/up/forward), anchored to the
 *    camera, so the viewmodel is screen-stable and inherits walk bob.
 *  - DROPS: authored in plain world space (mini cubes spin around world Y).
 */
public final class HandRenderer {

    private final Renderer renderer;
    private final FloatBuffer fb = ByteBuffer.allocateDirect(1 << 17).order(ByteOrder.nativeOrder()).asFloatBuffer();

    public HandRenderer(Renderer renderer) { this.renderer = renderer; }

    // camera basis (set by Renderer.render before each hand pass)
    private double camX, camY, camZ, rx, ry, rz, ux, uy, uz, fx, fy, fz;
    private float skyL = 1f, blkL = 0f;

    public void setCamera(double cx, double cy, double cz,
                          double rX, double rY, double rZ,
                          double uX, double uY, double uZ,
                          double fX, double fY, double fZ,
                          int skyLight, int blockLight) {
        camX = cx; camY = cy; camZ = cz;
        rx = rX; ry = rY; rz = rZ;
        ux = uX; uy = uY; uz = uZ;
        fx = fX; fy = fY; fz = fZ;
        skyL = Math.min(1f, skyLight / 15f + 0.08f);
        blkL = Math.min(1f, blockLight / 15f);
    }

    // ---------------- basis-space vertex writers (hand viewmodel) ----------------

    private double bx(double a, double b, double c) { return camX + rx * a + ux * b + fx * c; }
    private double by(double a, double b, double c) { return camY + ry * a + uy * b + fy * c; }
    private double bz(double a, double b, double c) { return camZ + rz * a + uz * b + fz * c; }

    private void vertB(double a, double b, double c, float u, float v, float layer,
                       double na, double nb, double nc, float emis) {
        fb.put((float) bx(a, b, c)).put((float) by(a, b, c)).put((float) bz(a, b, c));
        fb.put(u).put(v).put(layer);
        // normal rotated from basis space into world space
        fb.put((float) (rx * na + ux * nb + fx * nc));
        fb.put((float) (ry * na + uy * nb + fy * nc));
        fb.put((float) (rz * na + uz * nb + fz * nc));
        fb.put(skyL).put(blkL).put(1.0f).put(emis);
    }

    private void quadB(int layer,
                       double ax, double ay, double az, double bx, double by, double bz,
                       double cx, double cy, double cz, double dx, double dy, double dz,
                       double na, double nb, double nc, float emis) {
        float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
        double[][] p = {{ax, ay, az}, {bx, by, bz}, {cx, cy, cz}, {dx, dy, dz}};
        int[] order = {0, 1, 2, 0, 2, 3};
        for (int i : order) vertB(p[i][0], p[i][1], p[i][2], us[i], vs[i], layer, na, nb, nc, emis);
    }

    /** Cube centered at basis coords (cx,cy,cz), axes aligned to the camera basis. */
    private int cubeB(double cx, double cy, double cz, double hx, double hy, double hz,
                      int topLayer, int sideLayer, int bottomLayer, float emis) {
        double x0 = cx - hx, x1 = cx + hx, y0 = cy - hy, y1 = cy + hy, z0 = cz - hz, z1 = cz + hz;
        quadB(topLayer,    x0, y1, z0,  x1, y1, z0,  x1, y1, z1,  x0, y1, z1,  0, 1, 0, emis);
        quadB(bottomLayer, x0, y0, z1,  x1, y0, z1,  x1, y0, z0,  x0, y0, z0,  0, -1, 0, emis);
        quadB(sideLayer,   x1, y0, z0,  x0, y0, z0,  x0, y1, z0,  x1, y1, z0,  0, 0, -1, emis);
        quadB(sideLayer,   x0, y0, z1,  x1, y0, z1,  x1, y1, z1,  x0, y1, z1,  0, 0, 1, emis);
        quadB(sideLayer,   x0, y0, z0,  x0, y0, z1,  x0, y1, z1,  x0, y1, z0,  -1, 0, 0, emis);
        quadB(sideLayer,   x1, y0, z1,  x1, y0, z0,  x1, y1, z0,  x1, y1, z1,  1, 0, 0, emis);
        return 36;
    }

    /** Screen-facing sprite quad in basis space (held tool / empty hand). */
    private void spriteB(int layer, double cx, double cy, double cz, double half) {
        quadB(layer, cx - half, cy - half, cz, cx + half, cy - half, cz,
                cx + half, cy + half, cz, cx - half, cy + half, cz, 0, 0, -1, 0);
    }

    // ---------------- world-space vertex writers (dropped items) ----------------

    private void vertW(double x, double y, double z, float u, float v, float layer,
                       double nx, double ny, double nz, float emis, float sky, float blk) {
        fb.put((float) x).put((float) y).put((float) z);
        fb.put(u).put(v).put(layer);
        fb.put((float) nx).put((float) ny).put((float) nz);
        fb.put(sky).put(blk).put(1.0f).put(emis);
    }

    /** World-space cube at (cx,cy,cz) spun around world Y by `spin`. */
    private void cubeW(double cx, double cy, double cz, double h,
                       int topLayer, int sideLayer, int bottomLayer, float emis,
                       float sky, float blk, double spin) {
        double s = Math.sin(spin), c = Math.cos(spin);
        // rotated XZ axes
        double ax = c, az = s;          // world "local X" direction
        double bx2 = -s, bz2 = c;       // world "local Z" direction
        double x0 = -h, x1 = h, y0 = -h, y1 = h, z0 = -h, z1 = h;
        // helper: corner = center + ax*lx + bx2*lz (Y straight up)
        quadW(topLayer,    cx + ax*x0 + bx2*z0, cy+y1, cz + az*x0 + bz2*z0,
                          cx + ax*x1 + bx2*z0, cy+y1, cz + az*x1 + bz2*z0,
                          cx + ax*x1 + bx2*z1, cy+y1, cz + az*x1 + bz2*z1,
                          cx + ax*x0 + bx2*z1, cy+y1, cz + az*x0 + bz2*z1,
                0, 1, 0, emis, sky, blk);
        quadW(bottomLayer, cx + ax*x0 + bx2*z1, cy+y0, cz + az*x0 + bz2*z1,
                          cx + ax*x1 + bx2*z1, cy+y0, cz + az*x1 + bz2*z1,
                          cx + ax*x1 + bx2*z0, cy+y0, cz + az*x1 + bz2*z0,
                          cx + ax*x0 + bx2*z0, cy+y0, cz + az*x0 + bz2*z0,
                0, -1, 0, emis, sky, blk);
        quadW(sideLayer,   cx + ax*x1 + bx2*z0, cy+y0, cz + az*x1 + bz2*z0,
                          cx + ax*x0 + bx2*z0, cy+y0, cz + az*x0 + bz2*z0,
                          cx + ax*x0 + bx2*z0, cy+y1, cz + az*x0 + bz2*z0,
                          cx + ax*x1 + bx2*z0, cy+y1, cz + az*x1 + bz2*z0,
                az, 0, -az, emis, sky, blk);   // approx normal (fine for tiny cubes)
        quadW(sideLayer,   cx + ax*x0 + bx2*z1, cy+y0, cz + az*x0 + bz2*z1,
                          cx + ax*x1 + bx2*z1, cy+y0, cz + az*x1 + bz2*z1,
                          cx + ax*x1 + bx2*z1, cy+y1, cz + az*x1 + bz2*z1,
                          cx + ax*x0 + bx2*z1, cy+y1, cz + az*x0 + bz2*z1,
                -az, 0, az, emis, sky, blk);
        quadW(sideLayer,   cx + ax*x0 + bx2*z0, cy+y0, cz + az*x0 + bz2*z0,
                          cx + ax*x0 + bx2*z1, cy+y0, cz + az*x0 + bz2*z1,
                          cx + ax*x0 + bx2*z1, cy+y1, cz + az*x0 + bz2*z1,
                          cx + ax*x0 + bx2*z0, cy+y1, cz + az*x0 + bz2*z0,
                -ax, 0, -az, emis, sky, blk);
        quadW(sideLayer,   cx + ax*x1 + bx2*z1, cy+y0, cz + az*x1 + bz2*z1,
                          cx + ax*x1 + bx2*z0, cy+y0, cz + az*x1 + bz2*z0,
                          cx + ax*x1 + bx2*z0, cy+y1, cz + az*x1 + bz2*z0,
                          cx + ax*x1 + bx2*z1, cy+y1, cz + az*x1 + bz2*z1,
                ax, 0, az, emis, sky, blk);
    }

    private void quadW(int layer,
                       double ax, double ay, double az, double bx, double by, double bz,
                       double cx, double cy, double cz, double dx, double dy, double dz,
                       double nx, double ny, double nz, float emis, float sky, float blk) {
        float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
        double[][] p = {{ax, ay, az}, {bx, by, bz}, {cx, cy, cz}, {dx, dy, dz}};
        int[] order = {0, 1, 2, 0, 2, 3};
        for (int i : order) vertW(p[i][0], p[i][1], p[i][2], us[i], vs[i], layer, nx, ny, nz, emis, sky, blk);
    }

    /** World-space sprite quad (dropped tools/data items). */
    private void spriteW(int layer, double cx, double cy, double cz, double half,
                         double spin, float sky, float blk) {
        double nx = Math.cos(spin), nz = Math.sin(spin);
        double tx = nx * half, tz = nz * half;
        quadW(layer, cx - tx, cy - half, cz - tz, cx + tx, cy - half, cz + tz,
                cx + tx, cy + half, cz + tz, cx - tx, cy + half, cz - tz,
                -nx, 0, -nz, 0, sky, blk);
    }

    // ------------------------------------------------------------------ first-person viewmodel

    /** Renders the currently held item (or the empty hand) into the scene FBO. */
    public void renderHand(World world, Player player, int heldId) {
        // walk bob
        double bob = Math.sin(player.bob * 1.35) * 0.022;
        double bobSide = Math.cos(player.bob * 0.675) * 0.014;
        // swing arc: Player.swing decays 1 -> 0
        float swing = (float) player.swing;
        double arc = swing > 0 ? Math.sin((1.0 - swing) * Math.PI) : 0;

        // base anchor: right-low, in front of the camera (basis coords)
        double ax = 0.36 + bobSide, ay = -0.40 + bob - arc * 0.17, az = -0.64 - arc * 0.10;

        if (heldId > 0 && heldId < Tools.BASE) {
            int[] tiles = bf.game.Blocks.tiles(heldId);
            cubeB(ax, ay, az, 0.14, 0.14, 0.14, tiles[0], tiles[2], tiles[1],
                    bf.game.Blocks.emissive(heldId) ? 0.85f : 0f);
            flush(36);
        } else if (heldId >= Tools.BASE) {
            Tools.Def td = Tools.def(heldId);
            if (td != null && td.layer >= 0) {
                spriteB(td.layer, ax, ay, az, 0.23);
                flush(6);
            }
        } else {
            int layer = renderer.atlas.handLayer();
            if (layer >= 0) {
                spriteB(layer, ax + 0.03, ay - 0.04, az, 0.27);
                flush(6);
            }
        }
    }

    // ------------------------------------------------------------------ dropped items

    /** Renders all ItemEntities as bobbing/spinning mini cubes or sprites. */
    public void renderDrops(World world, List<ItemEntity> items, float alpha) {
        if (items == null || items.isEmpty()) return;
        int total = 0;
        fb.clear();
        for (ItemEntity e : items) {
            if (!e.alive) continue;
            double ix = e.px + (e.x - e.px) * alpha;
            double iy = e.py + (e.y - e.py) * alpha + 0.22 + e.bobY();
            double iz = e.pz + (e.z - e.pz) * alpha;
            int bx = (int) Math.floor(ix), by = (int) Math.floor(iy), bz = (int) Math.floor(iz);
            float sky = Math.min(1f, world.getSky(bx, by, bz) / 15f + 0.06f);
            float blk = Math.min(1f, world.getBlk(bx, by, bz) / 15f);
            int id = e.stack.itemId;
            if (id > 0 && id < Tools.BASE) {
                int[] tiles = bf.game.Blocks.tiles(id);
                cubeW(ix, iy, iz, 0.125, tiles[0], tiles[2], tiles[1],
                        bf.game.Blocks.emissive(id) ? 0.85f : 0f, sky, blk, e.spin);
                total += 36;
            } else if (id >= Tools.BASE) {
                int layer = -1;
                Tools.Def td = Tools.def(id);
                ItemRegistry.ItemDef item = ItemRegistry.get().def(id);
                if (td != null) layer = td.layer;
                else if (item != null) layer = item.layer;
                if (layer >= 0) {
                    spriteW(layer, ix, iy, iz, 0.19, e.spin, sky, blk);
                    total += 6;
                }
            }
        }
        if (total == 0) return;
        flush(total);
    }

    // ------------------------------------------------------------------ falling structural blocks

    /** Phase 3A: renders FallingBlockEntities as full-size world cubes. */
    public void renderFalling(World world, List<bf.entity.FallingBlockEntity> blocks, float alpha) {
        if (blocks == null || blocks.isEmpty()) return;
        int total = 0;
        fb.clear();
        for (bf.entity.FallingBlockEntity e : blocks) {
            if (!e.alive) continue;
            double ix = e.px + (e.x - e.px) * alpha;
            double iy = e.py + (e.y - e.py) * alpha;
            double iz = e.pz + (e.z - e.pz) * alpha;
            int bx = (int) Math.floor(ix), by = (int) Math.floor(iy), bz = (int) Math.floor(iz);
            float sky = Math.min(1f, world.getSky(bx, by, bz) / 15f + 0.06f);
            float blk = Math.min(1f, world.getBlk(bx, by, bz) / 15f);
            int[] tiles = bf.game.Blocks.tiles(e.blockId);
            cubeW(ix, iy + 0.5, iz, 0.5, tiles[0], tiles[2], tiles[1],
                    bf.game.Blocks.emissive(e.blockId) ? 0.85f : 0f, sky, blk, 0);
            total += 36;
            if (total >= fb.capacity() / VertexFormat.CHUNK_FLOATS - 36) break;
        }
        if (total == 0) return;
        flush(total);
    }

    private void flush(int vertexCount) {
        fb.flip();
        renderer.drawDynamicChunkMesh(fb, vertexCount);
        fb.clear();
    }
}
