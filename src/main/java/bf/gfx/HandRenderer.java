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

    // ---- G2.3 headless test seams (renderer == null => geometry-only mode) ----
    /** Headless tests inject a loaded DesignBridge here so the weapon rig and
     *  lantern rigs resolve their boxmodels without a GL Renderer. */
    public DesignBridge testBridge;
    /** Accumulated vertex count of every flush() while in geometry-only mode
     *  (renderer == null). GLBootTest keeps its own real draw-call gate. */
    public long testVerts;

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

    // Phase 8: the three Wave-2 prop models assembled into the modular
    // first-person weapon rig + the off-hand lantern model (loaded once).
    private DesignBridge.Model bladeModel, guardModel, gripModel, lanternModel;

    private void ensureProps() {
        if (bladeModel == null) {
            DesignBridge db = renderer != null ? renderer.designBridge : testBridge;
            if (db == null) return;
            bladeModel  = db.model("blade_foundry_cleaver");
            guardModel  = db.model("guard_ribbed_collar");
            gripModel   = db.model("handle_copper_capacitor");
            lanternModel = db.model("lantern");
        }
    }

    // scratch transform state (zero-GC viewmodel path)
    private double tA, tB, tC, nA, nB, nC;

    /** Rotates basis point (a,b,c) around the anchor (ax,ay,az) by yawDeg in
     *  the A-C plane then pitchDeg in the B-C plane (scratch fields). */
    private void rotBasis(double a, double b, double c, double ax, double ay, double az,
                          double yawDeg, double pitchDeg) {
        double ya = Math.toRadians(yawDeg), pa = Math.toRadians(pitchDeg);
        double cy = Math.cos(ya), sy = Math.sin(ya);
        double da = a - ax, dc = c - az;
        double rA = ax + da * cy - dc * sy;
        double rC = az + da * sy + dc * cy;
        double cp = Math.cos(pa), sp = Math.sin(pa);
        double db = b - ay;
        tA = rA;
        tB = ay + db * cp - rC * sp;   // rotate (b,c) around the anchor X-axis
        tC = az + db * sp + rC * cp;   // (az reused as the pivot z)
    }

    /** Same rotation applied to a direction (no translation). */
    private void rotDir(double a, double b, double c, double yawDeg, double pitchDeg) {
        double ya = Math.toRadians(yawDeg), pa = Math.toRadians(pitchDeg);
        double cy = Math.cos(ya), sy = Math.sin(ya);
        double rA = a * cy - c * sy;
        double rC = a * sy + c * cy;
        double cp = Math.cos(pa), sp = Math.sin(pa);
        nA = rA;
        nB = b * cp - rC * sp;
        nC = b * sp + rC * cp;
    }

    /** Emits one boxmodel cuboid with the FORWARD weapon mapping (local +Y
     *  blade -> basis -C, +X edge -> +A, +Z -> +B), rotated around the anchor
     *  by the swing yaw/pitch. Emissive cubes carry the strike pulse. */
    private int emitCuboidForward(DesignBridge.Cuboid cub,
                                  double ax, double ay, double az, double s,
                                  double yawDeg, double pitchDeg, float emisPulse) {
        double[] f = cub.from, t = cub.to;
        int layerTop = cub.layerTop, layerSide = cub.layerSide, layerBottom = cub.layerBottom;
        float emis = cub.emissive ? Math.min(6f, emisPulse) : 0f;
        int verts = 0;
        for (int face = 0; face < 6; face++) {
            int layer = (face == 2) ? layerTop : (face == 3) ? layerBottom : layerSide;
            if (layer < 0) layer = layerSide;
            // FACE_N order: 0=+X,1=-X,2=+Y,3=-Y,4=+Z,5=-Z (matches DesignBridge)
            double nx = face == 0 ? 1 : face == 1 ? -1 : 0;
            double ny = face == 2 ? 1 : face == 3 ? -1 : 0;
            double nz = face == 4 ? 1 : face == 5 ? -1 : 0;
            // 4 corners of this face in cuboid-local coords
            double x0 = f[0], x1 = t[0], y0 = f[1], y1 = t[1], z0 = f[2], z1 = t[2];
            double[][] p = switch (face) {
                case 0 -> new double[][]{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};
                case 1 -> new double[][]{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
                case 2 -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}};
                case 3 -> new double[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
                case 4 -> new double[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
                default -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};
            };
            // normal: local -> basis direction (x, y, z) -> (A, B, C) = (x, z, -y)
            rotDir(nx, nz, -ny, yawDeg, pitchDeg);
            float na = (float) nA, nb = (float) nB, nc = (float) nC;
            float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
            int[] order = {0, 1, 2, 0, 2, 3};
            for (int i : order) {
                // basis coords before rotation: (ax + x*s, ay + z*s, az - y*s)
                double a = ax + p[i][0] * s, b = ay + p[i][2] * s, c = az - p[i][1] * s;
                rotBasis(a, b, c, ax, ay, az, yawDeg, pitchDeg);
                vertB(tA, tB, tC, us[i], vs[i], layer, na, nb, nc, emis);
            }
            verts += 6;
        }
        return verts;
    }

    /** Emits one cuboid UPRIGHT (local axes -> basis axes 1:1) for the
     *  off-hand lantern, with a gentle pendulum sway. */
    private int emitCuboidUpright(DesignBridge.Cuboid cub,
                                  double ax, double ay, double az, double s,
                                  double yawDeg, float emisPulse) {
        double[] f = cub.from, t = cub.to;
        int layerTop = cub.layerTop, layerSide = cub.layerSide, layerBottom = cub.layerBottom;
        float emis = cub.emissive ? Math.min(6f, emisPulse) : 0f;
        int verts = 0;
        for (int face = 0; face < 6; face++) {
            int layer = (face == 2) ? layerTop : (face == 3) ? layerBottom : layerSide;
            if (layer < 0) layer = layerSide;
            double nx = face == 0 ? 1 : face == 1 ? -1 : 0;
            double ny = face == 2 ? 1 : face == 3 ? -1 : 0;
            double nz = face == 4 ? 1 : face == 5 ? -1 : 0;
            double x0 = f[0], x1 = t[0], y0 = f[1], y1 = t[1], z0 = f[2], z1 = t[2];
            double[][] p = switch (face) {
                case 0 -> new double[][]{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};
                case 1 -> new double[][]{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
                case 2 -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}};
                case 3 -> new double[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
                case 4 -> new double[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
                default -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};
            };
            rotDir(nx, ny, nz, yawDeg, 0);
            float na = (float) nA, nb = (float) nB, nc = (float) nC;
            float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
            int[] order = {0, 1, 2, 0, 2, 3};
            for (int i : order) {
                double a = ax + p[i][0] * s, b = ay + p[i][1] * s, c = az + p[i][2] * s;
                rotBasis(a, b, c, ax, ay, az, yawDeg, 0);
                vertB(tA, tB, tC, us[i], vs[i], layer, na, nb, nc, emis);
            }
            verts += 6;
        }
        return verts;
    }

    /** Phase 8: the modular first-person WEAPON RIG - the three Wave-2 prop
     *  boxmodels (blade_foundry_cleaver + guard_ribbed_collar +
     *  handle_copper_capacitor, all authored on one shared vertical axis)
     *  assembled into one cleaver with walk-bob, idle sway, a melee swing arc
     *  and a strike emissive pulse on the thermal fuller + copper capacitor. */
    private int renderWeaponRig(Player player) {
        ensureProps();
        if (bladeModel == null || guardModel == null || gripModel == null) return 0;
        double bob = Math.sin(player.bob * 1.35) * 0.022;
        double bobSide = Math.cos(player.bob * 0.675) * 0.014;
        float swing = (float) player.swing;
        double arc = swing > 0 ? Math.sin((1.0 - swing) * Math.PI) : 0;
        // grip anchor (right-low, in front of the camera)
        double ax = 0.40 + bobSide, ay = -0.36 + bob - arc * 0.06, az = -0.46;
        // swing rotation: canted carry pose + the slash arc
        double yawDeg  = 16.0 - arc * 52.0 + Math.sin(player.bob * 0.675) * 1.5;
        double pitchDeg = -8.0 - arc * 34.0 + Math.cos(player.bob * 1.35) * 1.2;
        double s = 0.028;                       // voxel -> view units
        float pulse = 0.55f + (float) arc * 3.2f;   // strike emissive pulse
        int total = 0;
        for (DesignBridge.Cuboid c : bladeModel.cuboids)
            total += emitCuboidForward(c, ax, ay, az, s, yawDeg, pitchDeg, pulse);
        for (DesignBridge.Cuboid c : guardModel.cuboids)
            total += emitCuboidForward(c, ax, ay, az, s, yawDeg, pitchDeg, pulse);
        for (DesignBridge.Cuboid c : gripModel.cuboids)
            total += emitCuboidForward(c, ax, ay, az, s, yawDeg, pitchDeg, pulse);
        return total;
    }

    /** Phase 8: the off-hand LANTERN rig (upright lantern boxmodel with a
     *  breathing mantle pulse) rendered while player.lanternOn. */
    private int renderLanternRig(Player player, double time) {
        ensureProps();
        if (lanternModel == null) return 0;
        double bob = Math.sin(player.bob * 1.35) * 0.018;
        double ax = -0.44, ay = -0.36 + bob, az = -0.52;
        double sway = Math.sin(player.bob * 0.675) * 4.0;
        double s = 0.052;
        // mantle breathing: a slow warm pulse
        float pulse = 1.15f + 0.35f * (float) Math.sin(time * 2.1);
        int total = 0;
        for (DesignBridge.Cuboid c : lanternModel.cuboids)
            total += emitCuboidUpright(c, ax, ay, az, s, sway, pulse);
        return total;
    }

    /** Phase 9: the shape word of the CHISELED form currently in the hand
     *  (set by Main from the player's R/G selection; 0 = plain cube). */
    public int heldShape;

    /** Renders the currently held item (or the empty hand) into the scene FBO. */
    public void renderHand(World world, Player player, int heldId) {
        renderHand(world, player, heldId, heldShape);
    }

    /** Renders the currently held item (or the empty hand) into the scene FBO.
     *  Phase 9 OVERHAUL: an EMPTY slot renders a clean first-person HAND (not
     *  the weapon rig); the modular cleaver rig shows ONLY for equipped weapons;
     *  held blocks render as real 3D cubes, held NON-CUBE SHAPES render their
     *  true geometry, tools/potions carry distinct use-angle poses. */
    public void renderHand(World world, Player player, int heldId, int heldShape) {
        // walk bob
        double bob = Math.sin(player.bob * 1.35) * 0.022;
        double bobSide = Math.cos(player.bob * 0.675) * 0.014;
        // swing arc: Player.swing decays 1 -> 0
        float swing = (float) player.swing;
        double arc = swing > 0 ? Math.sin((1.0 - swing) * Math.PI) : 0;

        // base anchor: right-low, in front of the camera (basis coords)
        double ax = 0.36 + bobSide, ay = -0.40 + bob - arc * 0.17, az = -0.64 - arc * 0.10;

        boolean weaponHeld = false;
        if (heldId >= ItemRegistry.ITEM_BASE) {
            weaponHeld = ItemRegistry.get().category(heldId) == ItemRegistry.Category.WEAPON;
        }

        if (weaponHeld) {
            // Phase 9: the modular weapon rig ONLY for equipped weapons
            int verts = renderWeaponRig(player);
            if (verts > 0) flush(verts);
        } else if (heldId > 0 && heldId < Tools.BASE && heldShape != 0) {
            // Phase 9: held NON-CUBE SHAPE - its true geometry in hand
            int verts = renderHeldShape(heldId, heldShape, ax, ay, az, arc);
            if (verts > 0) flush(verts);
        } else if (heldId > 0 && heldId < Tools.BASE) {
            // held BLOCK: real 3D scaled cube (unchanged)
            int[] tiles = bf.game.Blocks.tiles(heldId);
            cubeB(ax, ay, az, 0.14, 0.14, 0.14, tiles[0], tiles[2], tiles[1],
                    bf.game.Blocks.emissive(heldId) ? 0.85f : 0f);
            flush(36);
        } else if (heldId >= Tools.BASE) {
            Tools.Def td = Tools.def(heldId);
            if (td != null && td.layer >= 0) {
                // Phase 9: tools cant at a distinct reading angle + swing dip
                double ty = ay + 0.06 - arc * 0.10;
                spriteB(td.layer, ax, ty, az + 0.08 - arc * 0.12, 0.23);
                flush(6);
            }
        } else if (heldId > 0) {
            // Phase 9: potion/tablet/data items - tilted flat card + drink lift
            ItemRegistry.ItemDef idf = ItemRegistry.get().def(heldId);
            int layer = idf != null ? idf.layer : -1;
            if (layer >= 0) {
                spriteB(layer, ax + 0.02, ay + 0.02 - arc * 0.06, az, 0.21);
                flush(6);
            }
        } else {
            // Phase 9: EMPTY HAND - a clean first-person forearm + fist built
            // from boxes (never the weapon rig; that was the Phase 8 bug)
            renderEmptyHand(player, ax, ay, az, arc);
        }

        // Phase 8: the off-hand lantern renders whenever it is lit
        if (player.lanternOn) {
            int lv = renderLanternRig(player, world != null ? (float) world.dayTime * 60f + System.nanoTime() * 1e-9f : 0f);
            if (lv > 0) flush(lv);
        }
    }

    /** Phase 9: the first-person EMPTY HAND - a tapered forearm + fist from 4
     *  boxes (skin-tinted from the atlas hand layer, normal per-face). */
    private void renderEmptyHand(Player player, double ax, double ay, double az, double arc) {
        int layer = renderer != null ? renderer.atlas.handLayer() : 0;
        int skin = layer >= 0 ? layer : 0;
        double sway = Math.sin(player.bob * 0.675) * 0.008;
        double hx = ax + 0.02 + sway, hy = ay - 0.02 - arc * 0.08, hz = az;
        // forearm (wrist -> elbow, receding down-right)
        cubeBAt(hx + 0.10, hy - 0.05, hz + 0.18, 0.075, 0.075, 0.28, skin, skin, skin, 0);
        // wrist
        cubeBAt(hx, hy, hz, 0.085, 0.085, 0.10, skin, skin, skin, 0);
        // palm (knuckles)
        cubeBAt(hx, hy + 0.01, hz - 0.09, 0.095, 0.075, 0.095, skin, skin, skin, 0);
        // thumb block
        cubeBAt(hx - 0.09, hy + 0.005, hz - 0.05, 0.035, 0.045, 0.055, skin, skin, skin, 0);
        flush(36 * 4);
    }

    /** Emits a basis-space box (subset of cubeB with a single layer). */
    private void cubeBAt(double cx, double cy, double cz, double hx, double hy, double hz,
                          int layer, int topL, int botL, float emis) {
        cubeB(cx, cy, cz, hx, hy, hz, topL, layer, botL, emis);
    }

    /** Phase 9: the held NON-CUBE SHAPE rendered as its true geometry in the
     *  hand (the same ShapeMesher box set the world mesher emits). */
    private int renderHeldShape(int blockId, int shapeWord, double ax, double ay, double az, double arc) {
        List<bf.world.ShapeMesher.Box> boxes = bf.world.ShapeMesher.boxes(shapeWord);
        int[] tiles = bf.game.Blocks.tiles(blockId);
        int topL = tiles[0], sideL = tiles[2], botL = tiles[1];
        float emis = bf.game.Blocks.emissive(blockId) ? 0.85f : 0f;
        double s = 0.30;   // cell -> view units (chunky read of the form)
        double cx = ax, cy = ay + 0.02 - arc * 0.10, cz = az;
        int verts = 0;
        for (bf.world.ShapeMesher.Box b : boxes) {
            verts += emitShapeBoxInHand(b, cx, cy, cz, s, topL, sideL, botL, emis);
        }
        return verts;
    }

    /** One shape box centered at the hand anchor, camera-basis oriented. */
    private int emitShapeBoxInHand(bf.world.ShapeMesher.Box b, double cx, double cy, double cz,
                                   double s, int topL, int sideL, int botL, float emis) {
        double x0 = cx + (b.x0 - 0.5) * s, x1 = cx + (b.x1 - 0.5) * s;
        double y0 = cy + (b.y0 - 0.5) * s, y1 = cy + (b.y1 - 0.5) * s;
        double z0 = cz + (b.z0 - 0.5) * s, z1 = cz + (b.z1 - 0.5) * s;
        int[] layers = {sideL, sideL, topL, botL, sideL, sideL};
        double[][] normals = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        int verts = 0;
        for (int face = 0; face < 6; face++) {
            double nx = normals[face][0], ny = normals[face][1], nz = normals[face][2];
            double[][] p = switch (face) {
                case 0 -> new double[][]{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};
                case 1 -> new double[][]{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
                case 2 -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}};
                case 3 -> new double[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
                case 4 -> new double[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
                default -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};
            };
            quadB(layers[face], p[0][0], p[0][1], p[0][2], p[1][0], p[1][1], p[1][2],
                    p[2][0], p[2][1], p[2][2], p[3][0], p[3][1], p[3][2], nx, ny, nz, emis);
            verts += 6;
        }
        return verts;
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
        if (renderer == null) {   // G2.3 geometry-only headless mode: count, don't upload
            testVerts += vertexCount;
            fb.clear();
            return;
        }
        fb.flip();
        renderer.drawDynamicChunkMesh(fb, vertexCount);
        fb.clear();
    }
}
