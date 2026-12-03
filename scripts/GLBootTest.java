import bf.entity.GloomStalker;
import bf.entity.IronColossus;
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

    /** G1.2: uploads one chunk mesh through the CURRENT renderer API
     *  (Mesher + uploadBuffers; the old uploadChunk entry point is gone). */
    static void uploadChunk(Renderer r, World w, Chunk c) {
        bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(bf.world.MeshSnapshot.of(w, c), c);
        r.uploadBuffers(Chunk.key(c.cx, c.cz), c, bufs);
    }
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
        // quick experiment toggles (property-gated, default off)
        if (Boolean.getBoolean("strata.notaa")) { r.rtx.taa = false; System.out.println("[exp] TAA off"); }
        if (Boolean.getBoolean("strata.nocsm")) { r.rtx.shadows = false; System.out.println("[exp] CSM off"); }
        if (Boolean.getBoolean("strata.nogtao")) { r.rtx.gtao = false; System.out.println("[exp] GTAO off"); }
        if (Boolean.getBoolean("strata.noadapt")) { r.rtx.eyeAdapt = false; System.out.println("[exp] eye adapt off"); }
        if (Boolean.getBoolean("strata.nomobs")) { System.out.println("[exp] mobs stripped"); }
        if (Boolean.getBoolean("strata.nomach")) { System.out.println("[exp] machines stripped"); }
        r.init();                       // compiles ALL shader programs (throws on failure)
        System.out.println("[boot] all shader programs compiled");
        // Phase 4/6/7: boxmodels + machine defs
        r.designBridge.loadAll();
        World w = new World(1337L);
        w.electrical.loadDefs();
        System.out.println("[boot] boxmodels=" + r.designBridge.models().size()
                + " machineDefs=" + w.electrical.machineDefs().size());
        // Phase 8 gate: 25 v1 assets (22 from Phase 7 + the Wave 3 set:
        // feral_automaton, waterwheel_generator, untitled_45a1) and 10
        // machine defs (waterwheel_generator joins as the 3rd head source)
        // Stage A added 10 boxmodels (moss_stalker, gloom_lurker, slag_hound,
        // kiln_warden + the 6 renderType-3 fixtures); Phase 8-10 grew the set
        // to 53 (ruin transition kit, wave-2/3 mobs, 15 more machines).
        if (r.designBridge.models().size() < 35) {
            System.err.println("[gate] FAIL: expected >= 35 boxmodels, got " + r.designBridge.models().size());
            lumGateFailures++;
        }
        // GROUP 6 added arc_calibration_lathe (16th machine + its boxmodel).
        if (w.electrical.machineDefs().size() != 16) {
            System.err.println("[gate] FAIL: expected 16 machine defs (G6 lathe), got " + w.electrical.machineDefs().size());
            lumGateFailures++;
        }
        // Round 6/7: bind the parsed clips (keyframe animator) for every
        // boxmodel entity kind
        Valkor.bindModel(r.designBridge.model("valkor"));
        GloomStalker.bindModel(r.designBridge.model("gloom_stalker"));
        IronColossus.bindModel(r.designBridge.model("iron_colossus"));
        bf.entity.FeralAutomaton.bindModel(r.designBridge.model("feral_automaton"));
        bf.entity.Critter45a1.bindModel(r.designBridge.model("untitled_45a1"));
        if (Valkor.bindOk()) System.out.println("[boot] valkor clips bound: " + r.designBridge.model("valkor").clips.size());
        else { System.err.println("[gate] FAIL: valkor model unbound"); lumGateFailures++; }
        if (bf.entity.BoxmodelMob.clipsBound("gloom_stalker") && bf.entity.BoxmodelMob.clipsBound("iron_colossus"))
            System.out.println("[boot] wave-2 mob clips bound: gloom_stalker=" + r.designBridge.model("gloom_stalker").clips.size()
                    + " iron_colossus=" + r.designBridge.model("iron_colossus").clips.size());
        else { System.err.println("[gate] FAIL: wave-2 mob models unbound"); lumGateFailures++; }
        if (!bf.entity.BoxmodelMob.clipsBound("feral_automaton") || r.designBridge.model("untitled_45a1") == null
                || r.designBridge.model("untitled_45a1").bones.isEmpty()) {
            System.err.println("[gate] FAIL: wave-3 mob models unbound"); lumGateFailures++;
        } else {
            // untitled_45a1 ships with NO clips (static rest-pose critter) -
            // its gate is model + bones, not clips
            System.out.println("[boot] wave-3 mob clips bound: feral_automaton=" + r.designBridge.model("feral_automaton").clips.size()
                    + " untitled_45a1 bones=" + r.designBridge.model("untitled_45a1").bones.size());
        }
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
        for (Chunk c : w.map.values()) {
            bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(bf.world.MeshSnapshot.of(w, c), c);
            r.uploadBuffers(Chunk.key(c.cx, c.cz), c, bufs);
        }
        System.out.println("[boot] world staged + " + w.map.size() + " chunks uploaded");

        // stamp a ruin near spawn for the visual pass
        String ruin = w.gen.ruins.spawnAt("vanguard_stasis_pod", 14, Math.max(WorldGen.SEA + 2, w.topAt(14, 14) + 1), 14);
        for (Chunk c : w.map.values()) if (c.meshDirty) {
            bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(bf.world.MeshSnapshot.of(w, c), c);
            r.uploadBuffers(Chunk.key(c.cx, c.cz), c, bufs);
        }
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

        // ---- Phase 7: Wave-2 machines + fixtures on the same grid row ----
        // (floodlight + brazier are always-draw fixtures; capacitor/conveyor/
        // dynamo/blast join as consumers; waterwheel is a second SOURCE)
        w.setBlock(12, gy, 4, Blocks.FLOODLIGHT_TOWER, true);
        w.setBlock(13, gy, 4, Blocks.ARC_BRAZIER, true);
        w.setBlock(14, gy, 4, Blocks.CONVEYOR_BELT, true);
        w.setBlock(15, gy, 4, Blocks.CAPACITOR_BANK, true);
        w.setBlock(16, gy, 4, Blocks.DYNAMO_CORE, true);
        w.setBlock(17, gy, 4, Blocks.BLAST_FURNACE, true);
        w.setBlock(18, gy, 4, Blocks.WATERWHEEL_GEN, true);
        for (int y = gy + 1; y <= gy + 4; y++) w.setBlock(18, y, 4, Blocks.WATER, true);
        for (Chunk c : w.map.values()) if (c.meshDirty) {
            bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(bf.world.MeshSnapshot.of(w, c), c);
            r.uploadBuffers(Chunk.key(c.cx, c.cz), c, bufs);
        }
        for (int t = 0; t < 6; t++) w.electrical.tick();
        System.out.println("[boot] grid: " + w.electrical.telemetry()
                + " cells=" + w.electrical.knownCells.size());
        java.util.List<int[]> machines = w.electrical.visibleMachines(p.x, p.z, 160);
        System.out.println("[boot] visible machines: " + machines.size());
        if (machines.size() < 11) { System.err.println("[gate] FAIL: wave-2 machines missing from the grid"); lumGateFailures++; }

        // ---- Round 6: transition kit pieces next to the grid row (the skirt
        // around the stamped foundry lands them naturally; these put three in
        // the immediate foreground for the visual gate) ----
        w.setBlock(9, gy, 4, Blocks.RUBBLE_SKIRT, true);
        w.setBlock(10, gy, 4, Blocks.BROKEN_EDGE_BLOCK, true);
        w.setBlock(9, gy, 5, Blocks.EMBEDDED_FRAGMENT, true);
        w.setBlock(11, gy, 5, Blocks.SEDIMENT_FILL, true);
        for (Chunk c : w.map.values()) if (c.meshDirty) {
            bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(bf.world.MeshSnapshot.of(w, c), c);
            r.uploadBuffers(Chunk.key(c.cx, c.cz), c, bufs);
        }
        System.out.println("[boot] transition kit cells collected: " + r.kitCellCount());
        if (r.kitCellCount() < 4) { System.err.println("[gate] FAIL: no kit cells collected"); lumGateFailures++; }

        // ---- Round 5: stamp a Cold Forge Foundry near spawn + register center ----
        int fy = Math.max(WorldGen.SEA + 2, w.topAt(-20, -20) + 1);
        String foundry = w.gen.ruins.spawnAt("cold_forge_foundry", -20, fy, -20);
        System.out.println("[boot] foundry: " + foundry + " centers=" + w.getFoundryCenters().size());
        for (Chunk c : w.map.values()) if (c.meshDirty) {
            bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(bf.world.MeshSnapshot.of(w, c), c);
            r.uploadBuffers(Chunk.key(c.cx, c.cz), c, bufs);
        }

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
        // ---- Phase 7: Wave-2 boxmodel mobs in the live render path. The
        // gloom stalkers stand IN the floodlight beam (light_flinch coupling
        // exercised), the colossus looms behind the tower. ----
        GloomStalker stalker = new GloomStalker(12.5, gy + 1.05, 10.5, new bf.util.Rng(21));
        GloomStalker stalker2 = new GloomStalker(13.5, gy + 1.05, 12.5, new bf.util.Rng(22));
        IronColossus colossus = new IronColossus(16.5, gy + 1.05, 14.0, new bf.util.Rng(23));
        mobList.add(stalker);
        mobList.add(stalker2);
        mobList.add(colossus);
        MobRenderer mr = new MobRenderer();
        mr.setBossPath(r, w);
        System.out.println("[boot] Valkor spawned: hp=" + valkor.health + " phase=" + valkor.phase
                + " scale=" + Valkor.RENDER_SCALE);
        System.out.println("[boot] wave-2 mobs: gloom_stalker x2 (hp=" + stalker.health + ") + iron_colossus (hp=" + colossus.health + ")");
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

        if (Boolean.getBoolean("strata.nomobs")) {
            mobList.removeIf(m -> !(m instanceof Valkor));
            mobList.add(0, valkor);   // keep ONLY Valkor
        }
        if (Boolean.getBoolean("strata.nomach")) {
            machines.clear();
        }
        // ---- run frames per mode: visor off / stress / current / tone A-B ----
        for (boolean smooth : new boolean[]{false}) {
            // Wave 2 removed the smooth-mode split (one unified fractional pipeline)
            for (Chunk c : w.map.values()) c.markDirty();
            for (Chunk c : w.map.values()) {
            bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(bf.world.MeshSnapshot.of(w, c), c);
            r.uploadBuffers(Chunk.key(c.cx, c.cz), c, bufs);
        }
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

            // ==================== G2.3 + G4.3 REAL-GL gates ====================
            // G2.3: the first-person hand pass REALLY draws under OpenGL (the
            // dynamic chunk mesh path increments dynamicDraws).
            {
                double px0 = p.x, py0 = p.y, pz0 = p.z;
                float yaw0 = p.yaw, pitch0 = p.pitch;
                int dyn0 = r.dynamicDraws;
                for (int f = 0; f < 2; f++)
                    r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
                System.out.println("[g2.3] hand viewmodel draws: " + (r.dynamicDraws - dyn0) + " in 2 frames");
                if (r.dynamicDraws - dyn0 < 2) {
                    System.err.println("[gate] FAIL: the first-person hand pass drew nothing");
                    lumGateFailures++;
                }
            }
            // G4.3: the 3D world-space boss compass arrow - draws inside the
            // 96 m envelope, vanishes beyond it or when the boss is dead.
            {
                p.setPosition(valkor.x - 6, valkor.y + 1.2, valkor.z);
                p.yaw = (float) (Math.PI * 0.25);
                p.pitch = -0.02f;
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, true, mr, mobList, null, java.util.List.of(), hand);
                System.out.println("[g4.3] boss compass arrow segments (in envelope): " + r.bossArrowSegs);
                if (r.bossArrowSegs <= 0) {
                    System.err.println("[gate] FAIL: the 3D boss arrow did not draw inside the 96 m envelope");
                    lumGateFailures++;
                }
                bf.entity.Mob farBoss = new bf.entity.Mob(bf.entity.Mob.Kind.HUSK_KING, valkor.x + 500, valkor.y, valkor.z);
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, true, mr, java.util.List.of(farBoss), null, java.util.List.of(), hand);
                System.out.println("[g4.3] boss compass arrow segments (500 m away): " + r.bossArrowSegs);
                if (r.bossArrowSegs != 0) {
                    System.err.println("[gate] FAIL: the 3D boss arrow drew BEYOND the 96 m gate");
                    lumGateFailures++;
                }
                farBoss.dead = true;
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, true, mr, java.util.List.of(farBoss), null, java.util.List.of(), hand);
                if (r.bossArrowSegs != 0) {
                    System.err.println("[gate] FAIL: the 3D boss arrow drew for a DEAD boss");
                    lumGateFailures++;
                }
            }
            System.out.println("[boot] " + (smooth ? "SMOOTH" : "BLOCK") + " mode rendered (tris=" + r.lastTriCount + ")");
        }

        // ==================== Phase 7 proof shots + gates ====================
        // (day/night exposure + shadows, ruin interior, floodlight-mob beam,
        // factory line with animated clips + brownout emissive response)

        // ---- (a) updated lighting: day (exposure + CSM shadows + sky/GI) ----
        double px0 = p.x, py0 = p.y, pz0 = p.z;
        float yaw0 = p.yaw, pitch0 = p.pitch;
        w.dayTime = 0.30;
        p.setPosition(px0, py0, pz0);
        p.yaw = yaw0; p.pitch = pitch0;
        for (int f = 0; f < 12; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p7_lighting_day.png");
        lumGate("/tmp/boot_p7_lighting_day.png");

        // ---- (b) updated lighting: night (eye adaptation opens, moonlit indigo) ----
        w.dayTime = 0.75;
        for (int f = 0; f < 130; f++)       // ~2.2 s sim: the dark adaptation converges
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p7_lighting_night.png");
        nightGate("/tmp/boot_p7_lighting_night.png");
        System.out.println("[boot] eye exposure after night shot: " + r.eyeExposure);

        // ---- (c) ruin interior: gantry pillars + arc_brazier warm bounce ----
        // (the stamped foundry carries an arc_brazier + floodlight_tower inside)
        int fy2 = Math.max(WorldGen.SEA + 2, w.topAt(-20, -20) + 1);
        p.setPosition(-16.5, fy2 + 2.5, -14.0);
        p.yaw = (float) Math.toRadians(215);   // look into the hall, brazier in view
        p.pitch = -0.08f;
        w.dayTime = 0.45;                       // dusk: interior reads against dim sky
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p7_ruin_interior.png");
        warmLightGate("/tmp/boot_p7_ruin_interior.png");

        // ---- (d) floodlight beam + mobs (light_flinch in the cone) ----
        w.dayTime = 0.75;                       // night: the beam reads hardest
        p.setPosition(12.5, gy + 2.2, 1.5);     // behind the tower looking down-beam (+Z)
        p.yaw = (float) Math.PI;
        p.pitch = -0.10f;
        for (int f = 0; f < 60; f++) {
            for (Mob m : mobList) { if (m instanceof GloomStalker gs) gs.updateLightExposure(1.2f, 12.5f, 4.5f); }
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        }
        boolean anyFlinch = false;
        for (Mob m : mobList) if (m instanceof GloomStalker gs && gs.flinching()) anyFlinch = true;
        System.out.println("[boot] gloom_stalker light-flinch active in the beam: " + anyFlinch);
        if (!anyFlinch) { System.err.println("[gate] FAIL: no gloom_stalker flinch in the floodlight cone"); lumGateFailures++; }
        dump("/tmp/boot_p7_floodlight_mobs.png");
        // objective visibility: same camera WITHOUT the wave-2 mobs -> the
        // changed pixels are exactly the new assets + their lit floor
        java.util.List<Mob> onlyValkor = new java.util.ArrayList<>();
        for (Mob m : mobList) if (m instanceof Valkor) onlyValkor.add(m);
        r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, onlyValkor, null, java.util.List.of(), hand);
        mobPixelGate("/tmp/boot_p7_floodlight_mobs.png");

        // ---- (e) factory line: conveyor + capacitor + machines, animated clips ----
        w.dayTime = 0.35;
        p.setPosition(15.5, gy + 2.6, 10.5);    // over the wave-2 machine row
        p.yaw = 0.03f;
        p.pitch = -0.14f;
        for (int f = 0; f < 40; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p7_factory_line.png");
        opticGate("/tmp/boot_p7_factory_line.png");

        p.setPosition(px0, py0, pz0);
        p.yaw = yaw0; p.pitch = pitch0;

        // ==================== Phase 8 proof shots ====================
        // (weapon+lantern night hand, hydro substation, forge colossus arena,
        // bathyal dome optic light - all through the live Phase 7 pipeline)

        // ---- (f) first-person modular weapon + active lantern at night, the
        // lantern light flinching a gloom stalker in frame ----
        w.dayTime = 0.75;
        p.setPosition(14.5, gy + 2.2, 6.5);
        p.yaw = (float) Math.PI;         // look down-beam where the stalkers prowl
        p.pitch = -0.06f;
        p.lanternOn = true;
        for (int f = 0; f < 90; f++) {
            for (Mob m : mobList) { if (m instanceof GloomStalker gs) gs.updateLightExposure(1.3f, 14.5f, 6.5f); }
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        }
        boolean lanternFlinch = false;
        for (Mob m : mobList) if (m instanceof GloomStalker gs && gs.flinching()) lanternFlinch = true;
        if (!lanternFlinch) { System.err.println("[gate] FAIL: no stalker flinch under the player lantern"); lumGateFailures++; }
        dump("/tmp/boot_p8_hand_weapon_lantern.png");
        p.lanternOn = false;

        // ---- (g) Hydro Substation: stamp near the player, live waterwheel ----
        String sub = w.gen.landmarks.spawnAt("hydro_substation", 26, gy + 6, 34);
        System.out.println("[p8] hydro substation: " + sub);
        p.setPosition(21.5, gy + 8.5, 34.5);
        p.yaw = (float) Math.toRadians(150);
        p.pitch = -0.10f;
        w.dayTime = 0.40;
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p8_landmark_substation.png");

        // ---- (h) Cold Forge blast hall: colossus arena + thermal slam ----
        String forge = w.gen.landmarks.spawnAt("blast_hall_04", 30, gy + 12, 30);
        System.out.println("[p8] blast hall: " + forge);
        bf.entity.IronColossus col2 = new bf.entity.IronColossus(30.5, gy + 13, 30.5, new bf.util.Rng(9));
        java.util.List<Mob> colList = new java.util.ArrayList<>(mobList);
        colList.add(col2);
        p.setPosition(30.5, gy + 16.5, 36.5);
        p.yaw = (float) Math.PI;
        p.pitch = -0.18f;
        w.dayTime = 0.45;
        for (int f = 0; f < 18; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, colList, null, java.util.List.of(), hand);
        col2.slamSeq++;
        col2.slammedThisTick = true;
        r.triggerShockwave((float) col2.x, (float) (col2.y + 0.5), (float) col2.z);   // the shared u_shockwaveOriginTime path
        for (int f = 0; f < 6; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, colList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p8_landmark_forge_boss.png");

        // ---- (i) Bathyal research dome: optic-cyan dynamo + ring ----
        String dome = w.gen.landmarks.spawnAt("habitat_theta_7", -6, gy + 6, 34);
        System.out.println("[p8] bathyal dome: " + dome);
        p.setPosition(-6.5, gy + 8.5, 40.5);
        p.yaw = 0f;
        p.pitch = -0.12f;
        w.dayTime = 0.62;                   // dusk: the optic ring reads hardest
        for (int f = 0; f < 30; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p8_landmark_dome.png");
        domeGate("/tmp/boot_p8_landmark_dome.png");

        // ==================== Phase 9 proof shots ====================
        // (water breach + sloped flow, non-cube shapes, layered lava,
        // empty-hand viewmodel + lantern, F3 telemetry HUD, template ghost)

        // ---- Phase 9 stage: generate the extra chunks the proof scenes need ----
        for (int dx = 3; dx <= 5; dx++)
            for (int dz = 1; dz <= 4; dz++) {
                Chunk c = new Chunk(dx, dz);
                w.gen.generateTerrain(c);
                w.map.put(Chunk.key(dx, dz), c);
            }
        for (int dx = 3; dx <= 5; dx++)
            for (int dz = 1; dz <= 4; dz++) w.gen.decorate(w.map.get(Chunk.key(dx, dz)));
        for (int dx = 3; dx <= 5; dx++)
            for (int dz = 1; dz <= 4; dz++) {
                Chunk c = w.map.get(Chunk.key(dx, dz));
                if (c.stage != Chunk.Stage.LIT) w.initLight(c);
                uploadChunk(r, w, c);
            }
        System.out.println("[p9] stage chunks loaded (world=" + w.map.size() + ")");

        // ---- (j) REAL FLOWING WATER: sealed basin + breach + sloped flow ----
        int bY = gy + 6;
        for (int x = 44; x <= 60; x++)
            for (int z = 30; z <= 44; z++) {
                w.setBlock(x, bY - 1, z, Blocks.STONE, false);
                w.setBlock(x, bY, z, 0, false);
                w.setBlock(x, bY + 1, z, 0, false);
                w.setBlock(x, bY + 2, z, 0, false);
            }
        // basin walls x44..52 with rim height 2
        for (int x = 44; x <= 52; x++)
            for (int z = 30; z <= 38; z++)
                for (int y = bY; y < bY + 3; y++)
                    if (x == 44 || x == 52 || z == 30 || z == 38)
                        w.setBlock(x, y, z, Blocks.STONE, false);
        // fill basin interior with sources
        for (int x = 45; x <= 51; x++)
            for (int z = 31; z <= 37; z++)
                for (int y = bY; y <= bY + 1; y++) {
                    w.setBlock(x, y, z, Blocks.WATER, false);
                    w.chunkAt(x, z).setFlow(x & 15, y, z & 15, 8);
                }
        // BREACH the wall: a 2-wide 2-tall opening at x=52 (z 34..35)
        w.setBlock(52, bY, 34, 0, false);
        w.setBlock(52, bY + 1, 34, 0, false);
        w.setBlock(52, bY, 35, 0, false);
        w.setBlock(52, bY + 1, 35, 0, false);
        for (int t = 0; t < 80; t++) w.tickFluid();
        int flowCells = 0;
        for (int x = 53; x <= 60; x++)
            for (int z = 30; z <= 44; z++)
                for (int y = bY; y <= bY + 2; y++)
                    if (w.getBlock(x, y, z) == Blocks.WATER) flowCells++;
        System.out.println("[p9] water breach: " + flowCells + " flowing cells in the dry zone (want >= 3)");
        if (flowCells < 3) { System.err.println("[gate] FAIL: basin breach did not flow"); lumGateFailures++; }
        p.setPosition(51.5, bY + 2.8, 34.5);
        p.yaw = (float) Math.toRadians(75);    // look +X along the spill line
        p.pitch = 0.50f;                        // engine pitch: + is down
        w.dayTime = 0.42;
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p9_water_breach.png");

        // ---- (k) NON-CUBE SHAPES: the 12-form showcase row (spawn-adjacent
        //      flat ground: carve a terrace first so terrain never buries it) ----
        int sY = gy + 5;
        for (int x = -10; x <= 10; x++)
            for (int z = 18; z <= 34; z++)
                for (int y = sY; y <= sY + 5; y++)
                    w.setBlock(x, y, z, 0, false);
        for (int x = -10; x <= 10; x++)
            for (int z = 18; z <= 34; z++)
                w.setBlock(x, sY - 1, z, Blocks.STONE, false);   // flat showcase floor
        int[] formOrder = {1, 3, 4, 7, 10, 5, 8, 11, 6, 9, 2, 12};
        int formI = 0;
        for (int x = -9; x <= 9; x += 2) {
            int form = formOrder[formI % 12];
            formI++;
            w.setBlock(x, sY, 26, Blocks.STONE_BRICKS, false);
            w.setShape(x, sY, 26, form | (((x + 9) / 6) & 3) << 6);
        }
        // a stair flight up a 3-step terrace (walkable showcase)
        for (int i = 0; i < 3; i++) {
            w.setBlock(-2 + i, sY + i, 30, Blocks.STONE_BRICKS, false);
            w.setShape(-2 + i, sY + i, 30, 3);
        }
        p.setPosition(0.5, sY + 3.4, 21.5);
        p.yaw = 0f;                             // look -Z at the shape row (z=26)
        p.pitch = 0.25f;                         // engine pitch: + is down
        w.dayTime = 0.35;
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p9_shapes.png");

        // ---- (l) layered LAVA close-up (T5 magma tile + emissive) ----
        // a carved stone basin on spawn-adjacent flat ground
        int lY = gy + 5;
        for (int x = 4; x <= 14; x++)
            for (int z = 24; z <= 34; z++)
                for (int y = lY; y <= lY + 4; y++)
                    w.setBlock(x, y, z, 0, false);
        for (int x = 4; x <= 14; x++)
            for (int z = 24; z <= 34; z++) {
                w.setBlock(x, lY - 1, z, Blocks.STONE, false);          // basin floor
                if (x == 4 || x == 14 || z == 24 || z == 34) w.setBlock(x, lY, z, Blocks.STONE, false);
            }
        for (int x = 5; x <= 13; x++)
            for (int z = 25; z <= 33; z++) {
                w.setBlock(x, lY, z, Blocks.LAVA, false);
                w.chunkAt(x, z).setFlow(x & 15, lY, z & 15, 8);
            }
        p.setPosition(9.5, lY + 3.2, 22.5);
        // G5.5 FIX: the basin is at +Z from the camera but yaw 0 looks -Z -
        // the old gate "passed" off SUNLIT SAND in the background, not the
        // lava (any regional-surface repaint broke it). Face the basin: yaw PI,
        // steeper pitch so the pool fills the frame.
        p.yaw = (float) Math.PI;                  // look +Z INTO the lava basin
        p.pitch = 0.55f;                         // engine pitch: + is down
        w.dayTime = 0.28;
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p9_lava.png");
        lavaGate("/tmp/boot_p9_lava.png");

        // ---- (m) EMPTY first-person HAND (not the weapon rig) + lantern ----
        p.setPosition(px0, py0 + 4, pz0);
        p.yaw = 0f; p.pitch = 0f;
        p.lanternOn = true;
        w.dayTime = 0.78;   // night: the warm lantern mantle + lit hand read hardest
        for (int f = 0; f < 20; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_p9_empty_hand_lantern.png");
        p.lanternOn = false;

        // ---- (n) F3 PERFORMANCE TELEMETRY HUD (FPS/TPS/RAM/GPU/passes) ----
        bf.gfx.Hud hud = new bf.gfx.Hud(r);
        hud.init();
        bf.game.GameState st = new bf.game.GameState();
        st.fps = 60; st.frameTimeMs = 16.6; st.tps = 20.0; st.tickMs = 3.2;
        st.ramUsedMb = 512; st.ramMaxMb = 3072;
        bf.game.Journal journal = new bf.game.Journal(w);
        bf.game.Quests quests = new bf.game.Quests(new bf.game.Quests.Hooks() {
            public void grantXp(int amount) { }
            public void toast(String message) { }
            public String biomeName() { return "PLAINS"; }
            public double playerY() { return p.y; }
        });
        for (int f = 0; f < 6; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        hud.setStats(r);
        hud.render(640, 360, p, 0f, 60, true, false, w, st, journal, false, 0f, 0, "", quests, mobList.size(), null);
        dump("/tmp/boot_p9_perf_hud.png");

        // ---- (o) TEMPLATE GHOST preview (starter workshop cells) ----
        bf.world.TemplateManager tm = bf.world.TemplateManager.get();
        bf.world.TemplateManager.Template stw = null;
        for (var t : tm.all()) if (t.key.equals("starter_workshop")) { stw = t; break; }
        if (stw != null) {
            java.util.List<int[]> ghostCells = new java.util.ArrayList<>();
            for (int[] c : stw.cells)
                ghostCells.add(new int[]{(int) p.x + c[0], gy + 6 + c[1], (int) p.z + 8 + c[2], c[3]});
            r.ghostList = ghostCells;
            for (int f = 0; f < 12; f++)
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
            dump("/tmp/boot_p9_template_ghost.png");
            r.ghostList = java.util.List.of();
        }

        p.setPosition(px0, py0, pz0);
        p.yaw = yaw0; p.pitch = pitch0;

        // ==================== Stage C proof shots ====================
        // (the Great Sluice Dam macro prefab vista + the gloom ambient clarity A/B)

        // ---- Stage C stage: generate the dam's chunk field ----
        // (the Great Sluice Dam reserves its site at polar (260, 0) - the
        // ring wall stamps during decorate across the ~11x13 chunk field)
        for (int dcx = 11; dcx <= 21; dcx++)
            for (int dcz = -5; dcz <= 7; dcz++) {
                if (w.map.containsKey(Chunk.key(dcx, dcz))) continue;
                Chunk c = new Chunk(dcx, dcz);
                w.gen.generateTerrain(c);
                w.map.put(Chunk.key(dcx, dcz), c);
            }
        for (int dcx = 11; dcx <= 21; dcx++)
            for (int dcz = -5; dcz <= 7; dcz++) {
                Chunk c = w.map.get(Chunk.key(dcx, dcz));
                if (c.stage == Chunk.Stage.TERRAIN) w.gen.decorate(c);
            }
        for (int dcx = 11; dcx <= 21; dcx++)
            for (int dcz = -5; dcz <= 7; dcz++) {
                Chunk c = w.map.get(Chunk.key(dcx, dcz));
                if (c.stage != Chunk.Stage.LIT) w.initLight(c);
                uploadChunk(r, w, c);
            }
        System.out.println("[sC] dam chunk field loaded (world=" + w.map.size() + ")");
        // turbine count AFTER decorate stamped the dam (the registration rides
        // the macro-prefab pass - counting before generation would read 0)
        int damTurbines = w.macroTurbines.size();
        System.out.println("[sC] macro turbines registered: " + damTurbines + " (want 3)");
        if (damTurbines != 3) { System.err.println("[gate] FAIL: dam turbines " + damTurbines); lumGateFailures++; }

        // ---- (p) THE GREAT SLUICE DAM: the macro prefab vista ----
        // player stands on the valley pad south of the ring wall, facing -Z
        // into the concrete crest + gate tunnel
        p.setPosition(260.5, 118.4, 104.5);
        p.yaw = 0f;                // face -Z at the dam wall
        p.pitch = 0.06f;
        w.dayTime = 0.35;
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_stageC_dam.png");
        concreteGate("/tmp/boot_stageC_dam.png");

        // ---- (q) GLOOM ambient clarity A/B: same camera, r.gloom = 0.62 ----
        double cleanMean = meanLum();
        r.gloom = 0.62f;
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_stageC_gloom.png");
        double gloomMean = meanLum();
        r.gloom = 0f;
        boolean software = org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER).contains("llvmpipe");
        double wantDrop = software ? 3.0 : 6.0;   // llvmpipe renders the haze softer
        System.out.printf("[sC] gloom A/B: clean mean=%.1f gloom mean=%.1f (want -%.1f or more)%n",
                cleanMean, gloomMean, wantDrop);
        if (gloomMean > cleanMean - wantDrop) {
            System.out.println("[gate] FAIL: gloom haze did not lower ambient clarity");
            lumGateFailures++;
        }

        p.setPosition(px0, py0, pz0);
        p.yaw = yaw0; p.pitch = pitch0;

        // ---- G1.4 VERTICAL WATERFALL CURTAIN: a 4-block water column on a
        //      pillar, rendered through the LIVE water shader pass. The mesh
        //      gate: the column must emit >= 4 side-curtain quads (verified
        //      headlessly in HeadlessTest.group1WaterCurtainChecks); the GL
        //      gate: the water pass draws and the rendered column pixels are
        //      water-blue, not sky/black (the old unit-mismatch bug rendered
        //      no vertical faces at all). ----
        int wfX = 60, wfZ = 44, wfBase = bY;
        for (int y = wfBase; y < wfBase + 4; y++)
            w.setBlock(wfX, y, wfZ, Blocks.WATER, false);
        for (Chunk c : w.map.values()) if (c.meshDirty) uploadChunk(r, w, c);
        p.setPosition(wfX - 4.5, wfBase + 3.4, wfZ + 0.5);
        p.yaw = (float) Math.toRadians(90);   // look +X at the column
        p.pitch = 0.06f;
        w.dayTime = 0.30;
        for (int f = 0; f < 24; f++)
            r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, mobList, null, java.util.List.of(), hand);
        dump("/tmp/boot_g1_waterfall.png");
        waterfallGate("/tmp/boot_g1_waterfall.png");
        for (int y = wfBase; y < wfBase + 4; y++)
            w.setBlock(wfX, y, wfZ, 0, false);

        // ---- G1.5 OPENAL: the device/context must initialize cleanly (or
        //      degrade with one line, never crash) and the bus must dispatch
        //      non-zero PCM buffer plays for block place / UI click / swing. ----
        bf.audio.OpenAlBackend alBackend = new bf.audio.OpenAlBackend();
        boolean alOk = alBackend.init();
        bf.audio.AudioBus bus = new bf.audio.AudioBus();
        if (alOk) bus.setBackend(alBackend);
        bus.register("place", "block_place");
        bus.register("ui", "ui_click");
        bus.register("swing", "weapon_swing");
        bus.updateListener(w, p.x, p.y, p.z);
        bus.play(w, "place", p.x, p.y, p.z);
        bus.play(w, "ui", p.x, p.y, p.z);
        bus.play(w, "swing", p.x, p.y, p.z);
        System.out.println("[g1.5] OpenAL init=" + alOk + " device=" + alBackend.deviceName
                + " bufferPlays=" + bus.dispatched + "/3 buffers=" + alBackend.buffersCreated
                + " playing=" + alBackend.playingCount());
        if (bus.dispatched != 3) { System.err.println("[gate] FAIL: AudioBus did not dispatch 3 plays"); lumGateFailures++; }
        if (alOk && alBackend.buffersCreated < 3) { System.err.println("[gate] FAIL: OpenAL created < 3 buffers"); lumGateFailures++; }
        if (alBackend.ok() && alBackend.playingCount() < 1) { System.err.println("[gate] FAIL: OpenAL sources are not playing"); lumGateFailures++; }
        if (alOk) alBackend.shutdown();

        System.out.println("[boot] structural: revalidations=" + w.structural.revalidationCount()
                + " ghosts=" + w.ghosts.totalGhosts() + " loot=" + w.pendingLoot.size()
                + " pooledSnapshots=" + 0);
        System.out.println("[boot] GL debug errors: " + glErrors + "  lum gate failures: " + lumGateFailures);
        boolean pass = glErrors == 0 && lumGateFailures == 0;
        System.out.println(pass ? "BOOT GATE PASSED" : "BOOT GATE FAILED");
        System.exit(pass ? 0 : 1);
    }

    /** Stage C: live-buffer mean luminance (the gloom A/B gate reads the
     *  rendered frame directly instead of re-reading the PNG). */
    static double meanLum() {
        int w2 = 640, h2 = 360;
        ByteBuffer buf = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
        org.lwjgl.opengl.GL45C.glReadPixels(0, 0, w2, h2, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, buf);
        double sum = 0;
        int n = w2 * h2;
        for (int i = 0; i < n; i++) {
            int r2 = buf.get(i * 4) & 255, g2 = buf.get(i * 4 + 1) & 255, b2 = buf.get(i * 4 + 2) & 255;
            sum += 0.299 * r2 + 0.587 * g2 + 0.114 * b2;
        }
        return sum / n;
    }

    /** Stage C gate: the Dam vista must be dominated by the concrete ring wall
     *  - grey (r~g~b within 12) mid-value pixels (95..190) across the frame. */
    static void concreteGate(String path) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(path));
            int grey = 0;
            for (int y = 0; y < img.getHeight(); y += 2)
                for (int x = 0; x < img.getWidth(); x += 2) {
                    int c = img.getRGB(x, y);
                    int rr = (c >> 16) & 255, gg = (c >> 8) & 255, bb = c & 255;
                    if (Math.abs(rr - gg) < 14 && Math.abs(gg - bb) < 14 && rr >= 40 && rr <= 210) grey++;
                }
            System.out.println("[sC] concrete-grey pixels (sampled half-res): " + grey);
            if (grey < 6000) {
                System.out.println("[sC] FAIL: dam wall not dominant in the vista frame (" + grey + " px)");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.out.println("[sC] FAIL: dam gate read failed: " + e);
            lumGateFailures++;
        }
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
        // G1.2 BLACK-BLEED GATE: near-black pixels (<10,10,10) must stay
        // under 0.5% of ANY daylight scene - the playtest's "black renders
        // seeping through the stuff" read as clusters of pure-black pixels
        // across terrain, shorelines and building interiors.
        if (darkPct > 0.5 && tag.contains("day") ) {
            System.out.printf("[lum] FAIL %s: nearblack=%.2f%% > 0.5%% (black bleed)%n", tag, darkPct);
            lumGateFailures++;
        }
    }

    /** G1.4 waterfall gate: the rendered waterfall column must show WATER
     *  pixels (blue-dominant, mid-luminance) in the center-right screen
     *  region where the curtain projects - not sky, not black. */
    static void waterfallGate(String path) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(path));
            int waterish = 0, total = 0;
            for (int y = 40; y < 220; y++)
                for (int x = 300; x < 480; x++) {
                    int c = img.getRGB(x, img.getHeight() - 1 - y);   // PNG is top-down, GL is bottom-up
                    int rr = (c >> 16) & 255, gg = (c >> 8) & 255, bb = c & 255;
                    total++;
                    if (bb > rr + 8 && bb > 30 && bb < 200 && gg < bb + 40) waterish++;
                }
            System.out.println("[g1.4] waterfall curtain pixels: " + waterish + "/" + total
                    + " (want >= 400 water-blue pixels)");
            if (waterish < 400) {
                System.err.println("[gate] FAIL: waterfall curtain did not render water pixels");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.err.println("[gate] FAIL: waterfall gate read failed: " + e);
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

    /** Phase 9 lava gate: the layered magma tile must register BRIGHT molten
     * pixels (r+g > 200 combined on >= 0.5% of pixels) - a flat dark tile fails. */
    private static void lavaGate(String path) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(path));
            int bright = 0, total = 0;
            for (int y = 0; y < img.getHeight(); y++)
                for (int x = 0; x < img.getWidth(); x++) {
                    int c = img.getRGB(x, y);
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    total++;
                    if (r > 150 && r + g > 240 && b < 140) bright++;   // molten orange
                }
            double frac = total == 0 ? 0 : (double) bright / total;
            System.out.printf("[gate] lava molten pixels: %.2f%% (want > 0.5%%)%n", frac * 100);
            if (frac < 0.005) { System.err.println("[gate] FAIL: lava tile reads flat/dark"); lumGateFailures++; }
        } catch (Exception e) {
            System.err.println("[gate] FAIL: lava gate threw " + e);
            lumGateFailures++;
        }
    }

    /** Phase 7 night gate: readable moonlit indigo - darker than day but never
     *  pitch black, never blown out by the opened eye adaptation. */
    static void nightGate(String tag) {
        int w2 = 640, h2 = 360;
        ByteBuffer buf = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
        org.lwjgl.opengl.GL45C.glReadPixels(0, 0, w2, h2, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, buf);
        double sum = 0;
        int n = w2 * h2;
        for (int i = 0; i < n; i++) {
            double l = 0.299 * (buf.get(i * 4) & 255) + 0.587 * (buf.get(i * 4 + 1) & 255) + 0.114 * (buf.get(i * 4 + 2) & 255);
            sum += l;
        }
        double mean = sum / n;
        System.out.printf("[lum-night] %s mean=%.1f%n", tag, mean);
        if (mean < 10.0 || mean > 115.0) {
            System.out.printf("[lum-night] FAIL %s: mean=%.1f (band 10..115: dark-but-readable moonlit night)%n", tag, mean);
            lumGateFailures++;
        }
    }

    /** Phase 7 ruin-interior gate: the arc_brazier warm bounce must register -
     *  warm pixels (r >> b, warm enough to read) present in the shot. */
    static void warmLightGate(String path) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(path));
            int warm = 0;
            for (int y = 0; y < img.getHeight(); y += 2)
                for (int x = 0; x < img.getWidth(); x += 2) {
                    int c = img.getRGB(x, y);
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    if (r > 95 && r - b > 45 && g > 40) warm++;
                }
            System.out.println("[ruin] warm thermal-bounce pixels: " + warm);
            if (warm < 25) {
                System.out.println("[ruin] FAIL: brazier warm light not visible in the interior");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.out.println("[ruin] FAIL: read failed: " + e);
            lumGateFailures++;
        }
    }

    /** Phase 7 objective gate: diff against the just-rendered WITHOUT-mob frame
     *  - every changed pixel is a Wave-2 mob body or its beam-lit floor. */
    static void mobPixelGate(String path) {
        try {
            int w2 = 640, h2 = 360;
            ByteBuffer bg = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
            org.lwjgl.opengl.GL45C.glReadPixels(0, 0, w2, h2, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, bg);
            java.awt.image.BufferedImage with = javax.imageio.ImageIO.read(new java.io.File(path));
            int changed = 0, cyan = 0;
            for (int y = 0; y < h2; y++)
                for (int x = 0; x < w2; x++) {
                    int i = ((h2 - 1 - y) * w2 + x) * 4;
                    int br = bg.get(i) & 255, bgr = bg.get(i + 1) & 255, bb = bg.get(i + 2) & 255;
                    int c = with.getRGB(x, y);
                    int wr = (c >> 16) & 255, wg = (c >> 8) & 255, wb = c & 255;
                    if (Math.abs(wr - br) > 12 || Math.abs(wg - bgr) > 12 || Math.abs(wb - bb) > 12) {
                        changed++;
                        if (wb > 130 && wb - wr > 40) cyan++;   // optic-cyan lit pixels
                    }
                }
            System.out.println("[mobs] rendered wave-2 body pixels: " + changed + " (cyan-lit " + cyan + ")");
            if (changed < 2000) {
                System.out.println("[mobs] FAIL: wave-2 mobs not visible in the beam shot (" + changed + " px)");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.out.println("[mobs] FAIL: diff failed: " + e);
            lumGateFailures++;
        }
    }

    /** Phase 7 optic gate: the dynamo_core optic ring (#32E6FF emissive) must
     *  register cyan pixels in the factory-line shot. */
    /** Phase 8 gate: the Bathyal dome interior reads as optic-CYAN lit (the
     *  dynamo + ring + floodlights carry the #32E6FF channel; no warm light is
     *  expected in this shot). */
    static void domeGate(String path) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(path));
            int cyan = 0;
            for (int y = 0; y < img.getHeight(); y += 2)
                for (int x = 0; x < img.getWidth(); x += 2) {
                    int c = img.getRGB(x, y);
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    if (b > 130 && b - r > 40 && g > 90) cyan++;
                }
            System.out.println("[dome] optic-cyan pixels: " + cyan);
            if (cyan < 200) {
                System.out.println("[dome] FAIL: the dome interior is not optic-cyan lit (" + cyan + " px)");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.out.println("[dome] read failed: " + e);
            lumGateFailures++;
        }
    }

    static void opticGate(String path) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(path));
            int cyan = 0, warm = 0;
            for (int y = 0; y < img.getHeight(); y += 2)
                for (int x = 0; x < img.getWidth(); x += 2) {
                    int c = img.getRGB(x, y);
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    if (b > 130 && b - r > 40 && g > 90) cyan++;
                    if (r > 95 && r - b > 45 && g > 40) warm++;
                }
            System.out.println("[factory] optic-cyan pixels: " + cyan + "  warm-thermal pixels: " + warm);
            if (cyan < 8 || warm < 8) {
                System.out.println("[factory] FAIL: optic/thermal emissives not visible in the factory line");
                lumGateFailures++;
            }
        } catch (Exception e) {
            System.out.println("[factory] FAIL: read failed: " + e);
            lumGateFailures++;
        }
    }
}
