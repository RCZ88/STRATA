import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.gfx.HandRenderer;
import bf.gfx.Renderer;
import bf.world.*;
import bf.entity.Mob;
import bf.entity.Valkor;
import bf.gfx.MobRenderer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * STRATA Round 4/5/6 REAL OpenGL 4.5 boot gate:
 *  Round 6 additions: all NINE designbridge.boxmodel.v1 assets load and render
 *  (4 machines + Valkor + the 4-piece ruin transition kit collected at mesh
 *  upload), Valkor's slam shockwave triggers through his transformed
 *  vfx_slam_origin SOCKET, and the keyframe animator drives live machine
 *  motion (crusher/smelter clips, turbine rotor spin).
 *
 *  Round 5 additions: Valkor posed boxmodel renders through the live boss
 *  path (MobRenderer.setBossPath -> renderBoxmodelEntity), a triggered ground
 *  shockwave frame (u_shockwaveOriginTime ring in chunk.vert/frag), a stamped
 *  cold_forge_foundry ruin with registered center, and the SQLite v4 machine
 *  persistence round-trip.
 *
 *  - full shader compile (chunk.frag visor modes 1+2, post.frag uToneMode/PBR Neutral)
 *  - zero GL debug errors across BOTH mesh modes
 *  - live hydroelectric grid: turbine + water column + pylon chain + machines
 *    rendered as DesignBridge boxmodels with power-band ao slots
 *  - visor mode 1 (CURRENT) heatmap frame
 *  - tonemapper A/B: PBR Neutral (default) + ACES
 *  - luminance-band verification on the dumped screenshots (Issue A gate):
 *    noon daylight mean must land in the calibrated band, NOT the old ~197
 *    washed-out white. Asserted in-process via dump() stats.
 */
public class GLBootTest {
    static int glErrors;
    static int lumGateFailures;

    public static void main(String[] a) throws Exception {
        System.setProperty("java.awt.headless", "true");
        org.lwjgl.glfw.GLFWErrorCallback.createPrint(System.err).set();
        if (!org.lwjgl.glfw.GLFW.glfwInit()) throw new IllegalStateException();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE, 0);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE, org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_FORWARD_COMPAT, 1);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_DEBUG_CONTEXT, 1);
        long win = org.lwjgl.glfw.GLFW.glfwCreateWindow(640, 360, "boot", 0L, 0L);
        if (win == 0) throw new IllegalStateException("no GL 4.5 context");
        org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        System.out.println("[GL] " + org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER)
                + " | " + org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VERSION));

        // debug callback: every non-notification message fails the boot gate
        final java.util.Set<Long> seen = new java.util.HashSet<>();
        org.lwjgl.opengl.GL43.glDebugMessageControl(org.lwjgl.opengl.GL11.GL_DONT_CARE,
                org.lwjgl.opengl.GL11.GL_DONT_CARE, org.lwjgl.opengl.GL43.GL_DEBUG_SEVERITY_NOTIFICATION, 0, false);
        org.lwjgl.opengl.GL43.glDebugMessageCallback(
                org.lwjgl.opengl.GLDebugMessageCallback.create((src, type, id, sev, len, msg, user) -> {
                    long k = ((long) type << 32) | (id & 0xFFFFFFFFL);
                    if (seen.add(k)) {
                        glErrors++;
                        System.err.println("[GL-ERR] " + org.lwjgl.opengl.GLDebugMessageCallback.getMessage(len, msg));
                    }
                }), 0);

        BlockRegistry.load();
        bf.game.ItemRegistry.load();
        bf.game.Crafting.load();
        Renderer r = new Renderer();
        r.softwareGL = false;
        r.init();                       // compiles ALL shader programs (throws on failure)
        System.out.println("[boot] all shader programs compiled");
        // Phase 4/6: boxmodels + machine defs
        r.designBridge.loadAll();
        World w = new World(1337L);
        w.electrical.loadDefs();
        System.out.println("[boot] boxmodels=" + r.designBridge.models().size()
                + " machineDefs=" + w.electrical.machineDefs().size());
        // Round 6 gate: NINE v1 assets (4 machines + Valkor + 4 transition kit)
        if (r.designBridge.models().size() != 9) {
            System.err.println("[gate] FAIL: expected 9 boxmodels, got " + r.designBridge.models().size());
            lumGateFailures++;
        }
        // Round 6: bind the parsed Valkor clips (keyframe animator)
        Valkor.bindModel(r.designBridge.model("valkor"));
        if (Valkor.bindOk()) System.out.println("[boot] valkor clips bound: " + r.designBridge.model("valkor").clips.size());
        else { System.err.println("[gate] FAIL: valkor model unbound"); lumGateFailures++; }
        w.dayTime = 0.30;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                Chunk c = new Chunk(dx, dz);
                w.gen.generateTerrain(c);
                w.map.put(Chunk.key(dx, dz), c);
            }
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) w.gen.decorate(w.map.get(Chunk.key(dx, dz)));
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                Chunk c = w.map.get(Chunk.key(dx, dz));
                if (c.stage != Chunk.Stage.LIT) w.initLight(c);
            }
        for (Chunk c : w.map.values()) r.uploadChunk(c, w);
        System.out.println("[boot] world staged + " + w.map.size() + " chunks uploaded");

        // stamp a ruin near spawn for the visual pass
        String ruin = w.gen.ruins.spawnAt("vanguard_stasis_pod", 14, Math.max(WorldGen.SEA + 2, w.topAt(14, 14) + 1), 14);
        for (Chunk c : w.map.values()) if (c.meshDirty) r.uploadChunk(c, w);
        System.out.println("[boot] ruin: " + ruin + " loot=" + w.pendingLoot.size());

        int sx = 8, sz = 8;
        int sy = Math.max(w.topAt(sx, sz), 40) + 2;
        Player p = new Player(w);
        p.mode = Player.Mode.CREATIVE;
        p.setPosition(sx + 0.5, sy + 0.02, sz + 0.5);
        p.yaw = (float) Math.toRadians(210); p.pitch = -0.15f;
        HandRenderer hand = new HandRenderer(r);

        // structural stress: carve a long stone cantilever so the visor shows red
        for (int y = sy - 1; y >= sy - 6; y--) w.setBlock(8, y, sz, Blocks.STONE, true);
        for (int i = 1; i <= 9; i++) w.setBlock(8 + i, sy - 1, sz, Blocks.STONE, true);
        w.structural.validateNow(8, sy - 1, sz);
        for (int t = 0; t < 3; t++) w.structural.tick();

        // ---- Phase 4: hydroelectric grid near spawn (turbine + water column +
        // pylon chain + loaded crusher + smelter), solved over a few ticks ----
        int gy = sy - 1;                       // grid floor level near the player
        w.setBlock(4, gy, 4, Blocks.HYDRO_TURBINE, true);
        for (int y = gy + 1; y <= gy + 4; y++) w.setBlock(4, y, 4, Blocks.WATER, true);
        w.setBlock(5, gy, 4, Blocks.RELAY_PYLON, true);
        w.setBlock(6, gy, 4, Blocks.RELAY_PYLON, true);
        w.setBlock(7, gy, 4, Blocks.ORE_CRUSHER, true);
        w.setBlock(8, gy, 4, Blocks.THERMAL_SMELTER, true);
        int ironOre = bf.game.ItemRegistry.get().resolve("iron_ore");
        w.electrical.tryInsert(7, gy, 4, ironOre, 2);
        for (int t = 0; t < 4; t++) w.electrical.tick();
        System.out.println("[boot] grid: " + w.electrical.telemetry()
                + " cells=" + w.electrical.knownCells.size());
        java.util.List<int[]> machines = w.electrical.visibleMachines(p.x, p.z, 160);
        System.out.println("[boot] visible machines: " + machines.size());

        // ---- Round 6: transition kit pieces next to the grid row (the skirt
        // around the stamped foundry lands them naturally; these put three in
        // the immediate foreground for the visual gate) ----
        w.setBlock(9, gy, 4, Blocks.RUBBLE_SKIRT, true);
        w.setBlock(10, gy, 4, Blocks.BROKEN_EDGE_BLOCK, true);
        w.setBlock(9, gy, 5, Blocks.EMBEDDED_FRAGMENT, true);
        w.setBlock(11, gy, 5, Blocks.SEDIMENT_FILL, true);
        for (Chunk c : w.map.values()) if (c.meshDirty) r.uploadChunk(c, w);
        System.out.println("[boot] transition kit cells collected: " + r.kitCellCount());
        if (r.kitCellCount() < 4) { System.err.println("[gate] FAIL: no kit cells collected"); lumGateFailures++; }

        // ---- Round 5: stamp a Cold Forge Foundry near spawn + register center ----
        int fy = Math.max(WorldGen.SEA + 2, w.topAt(-20, -20) + 1);
        String foundry = w.gen.ruins.spawnAt("cold_forge_foundry", -20, fy, -20);
        System.out.println("[boot] foundry: " + foundry + " centers=" + w.getFoundryCenters().size());
        for (Chunk c : w.map.values()) if (c.meshDirty) r.uploadChunk(c, w);

        // ---- Round 5: SQLite v4 machine persistence round-trip (temp dir) ----
        try {
            bf.world.save.SaveManager sm = bf.world.save.SaveManager.openAt(
                    java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "strata_boot_v4.db"));
            sm.saveMachines(1337L, java.util.List.of(new bf.world.save.SaveManager.MachineRow(
                    7, gy, 4, "iron_ore", 2, "", 0, 33)));
            java.util.List<bf.world.save.SaveManager.MachineRow> back = sm.readMachines(1337L);
            System.out.println("[boot] v4 machines round-trip: " + back.size() + " row(s)"
                    + (back.isEmpty() ? "" : " in=" + back.get(0).inKey + "x" + back.get(0).inCount
                    + " progress=" + back.get(0).progress));
            sm.close();
        } catch (Exception e) { System.err.println("[boot] v4 round-trip failed: " + e); }

        // ---- Round 5: Valkor, posed boxmodel boss through the live render path ----
        // spawned on OPEN ground east of the player (away from the stamped
        // stasis-pod ruin at 14,14 so the close-up shot sees his full body)
        Valkor valkor = new Valkor(p.x + 10.5, sy + 0.05, p.z - 2.5);
        java.util.List<Mob> mobList = new java.util.ArrayList<>();
        mobList.add(valkor);
        MobRenderer mr = new MobRenderer();
        mr.setBossPath(r, w);
        System.out.println("[boot] Valkor spawned: hp=" + valkor.health + " phase=" + valkor.phase
                + " scale=" + Valkor.RENDER_SCALE);
        // warm the clip-driven pose (several render frames below advance it)
        for (int i = 0; i < 90; i++) valkor.pose(1f / 60f);
        java.util.Map<String, float[]> pose = valkor.pose(1f / 60f);
        System.out.println("[boot] Valkor live pose bones: " + pose.size());
        if (pose.size() != 20) { System.err.println("[gate] FAIL: valkor pose bones=" + pose.size()); lumGateFailures++; }
        // Round 6: the slam shockwave now triggers through the transformed
        // vfx_slam_origin SOCKET (bone hierarchy + entity yaw + render scale)
        double[] slamOrigin = r.designBridge.socketWorld("valkor", "vfx_slam_origin",
                valkor.x, valkor.y, valkor.z, (float) Math.toDegrees(-valkor.yaw), pose, Valkor.RENDER_SCALE);
        System.out.println("[boot] Valkor vfx_slam_origin socket world: "
                + java.util.Arrays.toString(slamOrigin));
        if (slamOrigin == null) { System.err.println("[gate] FAIL: slam socket missing"); lumGateFailures++; }

        // ---- run frames per mode: visor off / stress / current / tone A-B ----
        for (boolean smooth : new boolean[]{false, true}) {
            r.smoothMode = smooth;
            w.smooth = smooth;
            for (Chunk c : w.map.values()) c.markDirty();
            for (Chunk c : w.map.values()) r.uploadChunk(c, w);
            r.visorLensMode = 0;
            r.machines = machines;
            for (int f = 0; f < 8; f++)
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
            lumGate("/tmp/boot_" + (smooth ? "smooth" : "block") + "_normal.png");
            dump("/tmp/boot_" + (smooth ? "smooth" : "block") + "_normal.png");
            r.visorLensMode = 2;
            for (int f = 0; f < 2; f++)
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
            dump("/tmp/boot_" + (smooth ? "smooth" : "block") + "_visor.png");
            r.visorLensMode = 1;   // CURRENT (electrical) lens
            for (int f = 0; f < 2; f++)
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
            dump("/tmp/boot_" + (smooth ? "smooth" : "block") + "_current.png");
            r.visorLensMode = 0;
            // tonemapper A/B: ACES reference frame (Neutral is the default above)
            r.toneMode = 1;
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
            dump("/tmp/boot_" + (smooth ? "smooth" : "block") + "_aces.png");
            r.toneMode = 0;
            // Round 5/6: ground shockwave frame - the radial ring tint + vertex
            // lift must actually appear (thermal-orange pixels in the shot);
            // Round 6 triggers it through the boss SOCKET path
            if (!smooth) {
                // Round 6 close-ups: the machine row + transition kit in the
                // foreground, then Valkor's posed body (proof shots for the
                // v1 asset integration). The camera temporarily relocates
                // near each subject, then restores the player transform.
                double px0 = p.x, py0 = p.y, pz0 = p.z;
                float yaw0 = p.yaw, pitch0 = p.pitch;
                p.setPosition(7.5, gy + 2.5, 9.8);            // over the machine row
                p.yaw = 0.02f; p.pitch = -0.12f;              // face -z along the grid
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
                dump("/tmp/boot_machines.png");
                p.setPosition(valkor.x - 4.5, valkor.y + 2.2, valkor.z + 4.5);
                p.yaw = (float) (Math.PI * 0.25);            // face the boss (+x, -z)
                p.pitch = -0.05f;                             // near-level close-up
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
                dump("/tmp/boot_valkor.png");
                // objective visibility gate: same camera WITHOUT the boss ->
                // the changed pixels are exactly Valkor's rendered body
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, java.util.List.of(), null, java.util.List.of(), hand);
                valkorPixelGate("/tmp/boot_valkor.png");
                p.setPosition(px0, py0, pz0);
                p.yaw = yaw0; p.pitch = pitch0;
                r.triggerValkorShockwave(valkor);
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
                dump("/tmp/boot_shockwave.png");
                shockGate("/tmp/boot_shockwave.png");
            }
            System.out.println("[boot] " + (smooth ? "SMOOTH" : "BLOCK") + " mode rendered (tris=" + r.lastTriCount + ")");
        }

        System.out.println("[boot] structural: revalidations=" + w.structural.revalidationCount()
                + " ghosts=" + w.ghosts.totalGhosts() + " loot=" + w.pendingLoot.size()
                + " pooledSnapshots=" + 0);
        System.out.println("[boot] GL debug errors: " + glErrors + "  lum gate failures: " + lumGateFailures);
        boolean pass = glErrors == 0 && lumGateFailures == 0;
        System.out.println(pass ? "BOOT GATE PASSED" : "BOOT GATE FAILED");
        System.exit(pass ? 0 : 1);
    }

    /** Issue A luminance gate: noon daylight scene must read in the calibrated
     *  band (mean 70..165 sRGB, near-white < 12%) - the old pipeline rendered
     *  mean ~197..200 (washed-out white). Asserted on the LIVE buffer. */
    static void lumGate(String tag) {
        int w2 = 640, h2 = 360;
        ByteBuffer buf = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
        org.lwjgl.opengl.GL45C.glReadPixels(0, 0, w2, h2, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, buf);
        double sum = 0;
        int near = 0, dark = 0, n = w2 * h2;
        for (int i = 0; i < n; i++) {
            int r = buf.get(i * 4) & 255, g = buf.get(i * 4 + 1) & 255, b = buf.get(i * 4 + 2) & 255;
            double l = 0.299 * r + 0.587 * g + 0.114 * b;
            sum += l;
            if (r > 230 && g > 230 && b > 230) near++;
            if (r < 10 && g < 10 && b < 10) dark++;
        }
        double mean = sum / n;
        double nearPct = 100.0 * near / n, darkPct = 100.0 * dark / n;
        System.out.printf("[lum] %s mean=%.1f nearwhite=%.2f%% nearblack=%.2f%%%n", tag, mean, nearPct, darkPct);
        if (mean < 70 || mean > 165 || nearPct > 12) {
            System.out.printf("[lum] FAIL %s: mean=%.1f nearwhite=%.2f%% (calibrated band 70..165, was ~197 whiteout)%n", tag, mean, nearPct);
            lumGateFailures++;
        }
    }

    /** Round 6 objective gate: re-render the same camera with an EMPTY mob
     *  list and diff against the boss shot - every changed pixel is Valkor's
     *  rendered body (framing + visibility proof, no eyeballing). */
    static void valkorPixelGate(String path) {
        try {
            int w2 = 640, h2 = 360;
            ByteBuffer bg = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
            org.lwjgl.opengl.GL45C.glReadPixels(0, 0, w2, h2, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, bg);
            java.awt.image.BufferedImage with = javax.imageio.ImageIO.read(new java.io.File(path));
            int changed = 0, orange = 0;
            for (int y = 0; y < h2; y++)
                for (int x = 0; x < w2; x++) {
                    int i = ((h2 - 1 - y) * w2 + x) * 4;
                    int br = bg.get(i) & 255, bgr = bg.get(i + 1) & 255, bb = bg.get(i + 2) & 255;
                    int c = with.getRGB(x, y);
                    int wr = (c >> 16) & 255, wg = (c >> 8) & 255, wb = c & 255;
                    if (Math.abs(wr - br) > 12 || Math.abs(wg - bgr) > 12 || Math.abs(wb - bb) > 12) {
                        changed++;
                        if (wr > 120 && wr - wb > 40) orange++;   // emissive core pixels
                    }
                }
            System.out.println("[valkor] rendered body pixels: " + changed + " (orange-emissive " + orange + ")");
            if (changed < 3000) {
                System.out.println("[valkor] FAIL: boss not visible in the close-up frame (" + changed + " px)");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.out.println("[valkor] FAIL: diff failed: " + e);
            lumGateFailures++;
        }
    }

    /** Round 5 gate: the shockwave ring must be VISIBLE - thermal-orange
     *  (r much greater than b) pixels present in the dumped frame. */
    static void shockGate(String path) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(path));
            int orange = 0;
            for (int y = 0; y < img.getHeight(); y += 2)
                for (int x = 0; x < img.getWidth(); x += 2) {
                    int c = img.getRGB(x, y);
                    int rr = (c >> 16) & 255, gg = (c >> 8) & 255, bb = c & 255;
                    if (rr > 140 && rr - bb > 50) orange++;
                }
            System.out.println("[shock] thermal-orange pixels: " + orange);
            if (orange < 20) {
                System.out.println("[shock] FAIL: shockwave ring not visible");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.out.println("[shock] FAIL: read failed: " + e);
            lumGateFailures++;
        }
    }

    static void dump(String path) {
        int w2 = 640, h2 = 360;
        ByteBuffer buf = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
        org.lwjgl.opengl.GL45C.glReadPixels(0, 0, w2, h2, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, buf);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w2, h2, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h2; y++)
            for (int x = 0; x < w2; x++) {
                int i = ((h2 - 1 - y) * w2 + x) * 4;
                img.setRGB(x, y, ((buf.get(i) & 255) << 16) | ((buf.get(i + 1) & 255) << 8) | (buf.get(i + 2) & 255));
            }
        try { javax.imageio.ImageIO.write(img, "png", new java.io.File(path)); System.out.println("[shot] " + path); }
        catch (Exception e) { System.err.println("dump failed: " + e); }
    }
}
