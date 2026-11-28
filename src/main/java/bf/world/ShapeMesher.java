package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;

import java.util.ArrayList;
import java.util.List;

/**
 * STRATA Phase 9: NON-CUBE SHAPE MESHER + shape geometry library.
 *
 * Phase 8 decoded the 12 authored structure forms but stamped full cubes
 * (documented deviation). This class implements the REAL geometry for every
 * authored form across all orientations (yaw 0/90/180/270 + vertical flip +
 * mirror), used by:
 *  - Mesher/ShapeMesher mesh emission (true boxes + wedge surfaces),
 *  - Physics collision (stair/slope walk-up boxes),
 *  - Raycast selection (shape-fitted AABBs),
 *  - HandRenderer (held 3D shapes).
 *
 * Contracts:
 *  - Non-cube cells NEVER cull adjacent full-cube faces (no void holes).
 *  - Faces carry proper normals + atlas UVs + light from the air side.
 *  - Wedge forms (slope_45/slope_corner) render TRUE ramp surfaces and
 *    collide as quarter-height steps (walk-up without jumping).
 *
 * Form ids follow the structure decode (bits 0..5 of the shape word):
 *  0 cube, 1 slab_half, 2 plate_quarter, 3 stair, 4 slope_45, 5 slope_corner,
 *  6 chamfer_edge, 7 column, 8 girder, 9 corbel_arch, 10 channel_trough,
 *  11 trim_edge.
 * Orientation (bits 6..11): quarter 0..3 (yaw 0/90/180/270), bit2 vertical
 * flip, bit3 mirror.
 */
public final class ShapeMesher {

    // ------------------------------------------------------------------ geometry library

    /** A collision/render box in cell-local coordinates. */
    public static final class Box {
        public final double x0, y0, z0, x1, y1, z1;
        public Box(double x0, double y0, double z0, double x1, double y1, double z1) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.x1 = x1; this.y1 = y1; this.z1 = z1;
        }
        public boolean flush(int face) {
            return switch (face) {
                case 0 -> x1 >= 1.0; case 1 -> x0 <= 0.0;
                case 2 -> y1 >= 1.0; case 3 -> y0 <= 0.0;
                case 4 -> z1 >= 1.0; default -> z0 <= 0.0;
            };
        }
    }

    /** Base (unrotated) collision boxes for a form. */
    private static void baseBoxes(int form, List<Box> out) {
        switch (form) {
            case 1 -> out.add(new Box(0, 0, 0, 1, 0.5, 1));                                  // slab (bottom)
            case 2 -> out.add(new Box(0, 0, 0, 1, 0.25, 1));                                   // quarter plate
            case 3 -> { out.add(new Box(0, 0, 0, 1, 0.5, 1)); out.add(new Box(0, 0.5, 0.5, 1, 1, 1)); } // stair rising toward +Z
            case 4 -> {   // slope 45: quarter-height steps rising toward +Z (walk-up collision)
                out.add(new Box(0, 0, 0, 1, 0.25, 0.25));
                out.add(new Box(0, 0, 0.25, 1, 0.5, 0.5));
                out.add(new Box(0, 0, 0.5, 1, 0.75, 0.75));
                out.add(new Box(0, 0, 0.75, 1, 1, 1));
            }
            case 5 -> {   // slope corner: rises toward +X and +Z diagonally
                out.add(new Box(0, 0, 0, 0.5, 0.25, 0.5));
                out.add(new Box(0.25, 0, 0.25, 0.75, 0.5, 0.75));
                out.add(new Box(0.5, 0, 0.5, 1, 0.75, 1));
                out.add(new Box(0.5, 0, 0.5, 1, 1, 1));
                out.add(new Box(0, 0, 0.5, 0.5, 0.5, 1));
                out.add(new Box(0.5, 0, 0, 1, 0.5, 0.5));
            }
            case 6 -> { out.add(new Box(0, 0, 0, 1, 0.75, 1)); out.add(new Box(0, 0.75, 0, 1, 1, 0.5)); } // chamfer
            case 7 -> out.add(new Box(0.25, 0, 0.25, 0.75, 1, 0.75));                          // column
            case 8 -> out.add(new Box(0, 0.375, 0.375, 1, 0.625, 0.625));                      // girder (X beam)
            case 9 -> {   // corbel arch: crown + side brackets
                out.add(new Box(0, 0.5, 0, 1, 1, 1));
                out.add(new Box(0, 0.25, 0, 0.25, 0.5, 1));
                out.add(new Box(0.75, 0.25, 0, 1, 0.5, 1));
            }
            case 10 -> {  // channel trough: slab with a center groove
                out.add(new Box(0, 0, 0, 1, 0.5, 0.25));
                out.add(new Box(0, 0, 0.75, 1, 0.5, 1));
                out.add(new Box(0, 0, 0.25, 0.25, 0.5, 0.75));
                out.add(new Box(0.75, 0, 0.25, 1, 0.5, 0.75));
            }
            case 11 -> { out.add(new Box(0, 0, 0, 1, 0.125, 1)); out.add(new Box(0, 0, 0, 0.125, 0.5, 1)); } // trim L
            default -> out.add(new Box(0, 0, 0, 1, 1, 1));                                     // full cube
        }
    }

    /** Rotates a local coordinate in the XZ plane around the cell center by quarter turns. */
    private static double[] rotXZ(double x, double z, int quarter) {
        return switch (quarter & 3) {
            case 1 -> new double[]{z, 1 - x};
            case 2 -> new double[]{1 - x, 1 - z};
            case 3 -> new double[]{1 - z, x};
            default -> new double[]{x, z};
        };
    }

    /** Collision boxes for a shape word, orientation applied. Cell-local coords. */
    public static List<Box> boxes(int shapeWord) {
        int form = shapeWord & 0x3F;
        int orient = (shapeWord >> 6) & 0x3F;
        return boxes(form, orient);
    }

    /** Collision boxes for form + orientation. */
    public static List<Box> boxes(int form, int orient) {
        List<Box> base = new ArrayList<>(6);
        baseBoxes(form, base);
        int quarter = orient & 3;
        boolean flipY = (orient & 4) != 0;
        boolean mirror = (orient & 8) != 0;
        if (form == 0 || (quarter == 0 && !flipY && !mirror)) return base;
        List<Box> out = new ArrayList<>(base.size());
        for (Box b : base) {
            double x0 = b.x0, x1 = b.x1, z0 = b.z0, z1 = b.z1;
            if (mirror) { double t = 1 - x0; x0 = 1 - x1; x1 = t; }
            // rotate the 4 XZ corners and take the new AABB
            double[] c0 = rotXZ(x0, z0, quarter), c1 = rotXZ(x1, z0, quarter),
                    c2 = rotXZ(x1, z1, quarter), c3 = rotXZ(x0, z1, quarter);
            double nx0 = Math.min(Math.min(c0[0], c1[0]), Math.min(c2[0], c3[0]));
            double nx1 = Math.max(Math.max(c0[0], c1[0]), Math.max(c2[0], c3[0]));
            double nz0 = Math.min(Math.min(c0[1], c1[1]), Math.min(c2[1], c3[1]));
            double nz1 = Math.max(Math.max(c0[1], c1[1]), Math.max(c2[1], c3[1]));
            double y0 = b.y0, y1 = b.y1;
            if (flipY && form != 4 && form != 5) { double t = 1 - y0; y0 = 1 - y1; y1 = t; }
            out.add(new Box(nx0, y0, nz0, nx1, y1, nz1));
        }
        return out;
    }

    // ------------------------------------------------------------------ mesh emission

    /** True when a cell is a full-cube FACE OCCLUDER (a shaped cell never is). */
    public static boolean fullOccluderAt(BlockView w, int x, int y, int z) {
        int id = w.getBlock(x, y, z);
        if (id <= 0) return false;
        return Blocks.occluder(id) && w.shapeAt(x, y, z) == 0;
    }

    /** Emits the shape mesh for one cell into `b` (13-float chunk layout). */
    public static void emitShape(BlockView w, Mesher.Buf b, int x, int y, int z, BlockRegistry.Def def, int shapeWord) {
        int form = shapeWord & 0x3F;
        int orient = (shapeWord >> 6) & 0x3F;
        List<Box> boxes = boxes(form, orient);
        boolean wedge = form == 4 || form == 5;
        int layerSide = def.layerSide >= 0 ? def.layerSide : def.layerTop;
        int layerTop = def.layerTop >= 0 ? def.layerTop : layerSide;
        int layerBottom = def.layerBottom >= 0 ? def.layerBottom : layerSide;
        float emis = def.emissive ? 1f : 0f;

        // light: sample the cell above (air side) like the cross renderer
        int sky = w.getSky(x, y + 1, z), blk = w.getBlk(x, y + 1, z);
        float skyF = Math.max(sky / 15f, w.getSky(x, y, z) / 15f * 0.8f);
        float blkF = Math.max(blk / 15f, w.getBlk(x, y, z) / 15f * 0.8f);

        for (int bi = 0; bi < boxes.size(); bi++) {
            Box box = boxes.get(bi);
            for (int f = 0; f < 6; f++) {
                if (!faceVisible(w, x, y, z, box, f, boxes, bi, wedge)) continue;
                int layer = f == 2 ? layerTop : f == 3 ? layerBottom : layerSide;
                emitBoxFace(b, x, y, z, box, f, layer, skyF, blkF, emis);
            }
        }
        // wedge forms: the true ramp surface replaces the stair-top look
        if (wedge) emitWedgeSurface(b, x, y, z, form, orient, layerTop, skyF, blkF, emis);
    }

    /** Face visibility: culled only against full-cube occluder neighbors flush
     *  to the cell boundary, or an identical coplanar sibling box. */
    private static boolean faceVisible(BlockView w, int x, int y, int z, Box box, int face, List<Box> boxes, int self, boolean wedge) {
        if (!box.flush(face)) return true;   // interior faces of this shape are hidden anyway
        int[] n = Mesher.FACE_N[face];
        int nx = x + n[0], ny = y + n[1], nz = z + n[2];
        int nb = w.getBlock(nx, ny, nz);
        if (nb == -1) return false;          // never mesh against unloaded space
        if (fullOccluderAt(w, nx, ny, nz)) return false;
        // coplanar sibling box in the same shape (e.g. stair step seams)
        for (int i = 0; i < boxes.size(); i++) {
            if (i == self) continue;
            Box o = boxes.get(i);
            switch (face) {
                case 0 -> { if (box.x1 >= 1.0 && o.x0 >= box.x1 - 1e-6 && o.x1 > box.x1 && coversY(o, box) && coversZ(o, box)) return false; }
                case 1 -> { if (box.x0 <= 0.0 && o.x1 <= box.x0 + 1e-6 && o.x0 < box.x0 && coversY(o, box) && coversZ(o, box)) return false; }
                case 4 -> { if (box.z1 >= 1.0 && o.z0 >= box.z1 - 1e-6 && o.z1 > box.z1 && coversY(o, box) && coversX(o, box)) return false; }
                case 5 -> { if (box.z0 <= 0.0 && o.z1 <= box.z0 + 1e-6 && o.z0 < box.z0 && coversY(o, box) && coversX(o, box)) return false; }
                case 2 -> { if (box.y1 >= 1.0 && o.y0 >= box.y1 - 1e-6 && o.y1 > box.y1 && coversX(o, box) && coversZ(o, box)) return false; }
                case 3 -> { if (box.y0 <= 0.0 && o.y1 <= box.y0 + 1e-6 && o.y0 < box.y0 && coversX(o, box) && coversZ(o, box)) return false; }
            }
        }
        return true;
    }

    private static boolean coversX(Box a, Box b) { return a.x0 <= b.x0 + 1e-6 && a.x1 >= b.x1 - 1e-6; }
    private static boolean coversY(Box a, Box b) { return a.y0 <= b.y0 + 1e-6 && a.y1 >= b.y1 - 1e-6; }
    private static boolean coversZ(Box a, Box b) { return a.z0 <= b.z0 + 1e-6 && a.z1 >= b.z1 - 1e-6; }

    private static void emitBoxFace(Mesher.Buf b, int x, int y, int z, Box box, int face, int layer,
                                     float sky, float blk, float emis) {
        double x0 = x + box.x0, x1 = x + box.x1, y0 = y + box.y0, y1 = y + box.y1, z0 = z + box.z0, z1 = z + box.z1;
        double nx = 0, ny = 0, nz = 0;
        double[][] p;
        switch (face) {
            case 0 -> { nx = 1; p = new double[][]{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}}; }
            case 1 -> { nx = -1; p = new double[][]{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}}; }
            case 2 -> { ny = 1; p = new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}}; }
            case 3 -> { ny = -1; p = new double[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}}; }
            case 4 -> { nz = 1; p = new double[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}}; }
            default -> { nz = -1; p = new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}}; }
        }
        int vi = b.vn / b.vertFloats;
        float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
        for (int k = 0; k < 4; k++)
            b.vert((float) p[k][0], (float) p[k][1], (float) p[k][2],
                    us[k], vs[k], layer, (float) nx, (float) ny, (float) nz,
                    sky, blk, 1.0f, emis);
        b.quad(vi, vi + 1, vi + 2, vi + 3);
    }

    /** The true 45-degree ramp triangle pair on top of the stepped collision boxes. */
    private static void emitWedgeSurface(Mesher.Buf b, int x, int y, int z, int form, int orient,
                                          int layer, float sky, float blk, float emis) {
        int quarter = orient & 3;
        boolean flipY = (orient & 4) != 0;
        boolean mirror = (orient & 8) != 0;
        // slope_45: quad (0,0,*)..(1,1,*) rising toward +Z before rotation
        double[][] base = form == 4
                ? new double[][]{{0, 0, 0}, {1, 0, 0}, {1, 1, 1}, {0, 1, 1}}
                : new double[][]{{0, 0, 0}, {1, 0, 0}, {1, 1, 1}, {0, 0, 1}};
        double[] xy = new double[2];
        double[][] pts = new double[4][3];
        for (int k = 0; k < 4; k++) {
            double lx = base[k][0], ly = base[k][1], lz = base[k][2];
            if (mirror) lx = 1 - lx;
            if (flipY && form == 4) ly = 1 - ly;
            xy = rotXZ(lx, lz, quarter);
            pts[k][0] = x + xy[0];
            pts[k][1] = y + ly;
            pts[k][2] = z + xy[1];
        }
        // face normal: cross(v1-v0, v2-v0) oriented upward/outward
        double ux = pts[1][0] - pts[0][0], uy = pts[1][1] - pts[0][1], uz = pts[1][2] - pts[0][2];
        double vx = pts[3][0] - pts[0][0], vy = pts[3][1] - pts[0][1], vz = pts[3][2] - pts[0][2];
        double cx = uy * vz - uz * vy, cy = uz * vx - ux * vz, cz = ux * vy - uy * vx;
        double len = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (len < 1e-9) return;
        if (cy < 0) { cx = -cx; cy = -cy; cz = -cz; }   // keep the ramp face lit from above
        cx /= len; cy /= len; cz /= len;
        int vi = b.vn / b.vertFloats;
        float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
        for (int k = 0; k < 4; k++)
            b.vert((float) pts[k][0], (float) pts[k][1], (float) pts[k][2],
                    us[k], vs[k], layer, (float) cx, (float) cy, (float) cz,
                    sky, blk, 1.0f, emis);
        b.quad(vi, vi + 1, vi + 2, vi + 3);
    }

    // ------------------------------------------------------------------ collision / raycast helpers

    /** World-space AABBs for a shaped cell (Physics + raycast). */
    public static List<bf.phys.Aabb> worldBoxes(int x, int y, int z, int shapeWord) {
        List<Box> boxes = boxes(shapeWord);
        List<bf.phys.Aabb> out = new ArrayList<>(boxes.size());
        for (Box b : boxes)
            out.add(new bf.phys.Aabb(x + b.x0, y + b.y0, z + b.z0, x + b.x1, y + b.y1, z + b.z1));
        return out;
    }

    /** Human-readable form name (Codex + toasts). */
    public static String formName(int form) {
        return switch (form) {
            case 1 -> "HALF SLAB"; case 2 -> "QUARTER PLATE"; case 3 -> "STAIR";
            case 4 -> "SLOPE 45"; case 5 -> "SLOPE CORNER"; case 6 -> "CHAMFER";
            case 7 -> "COLUMN"; case 8 -> "GIRDER"; case 9 -> "CORBEL ARCH";
            case 10 -> "CHANNEL TROUGH"; case 11 -> "TRIM EDGE";
            default -> "FULL CUBE";
        };
    }

    public static final int FORMS = 12;
}
