import bf.game.*;
import bf.audio.AudioBus;
import bf.entity.Player;
import bf.gfx.*;
import bf.ui.*;
import bf.world.*;
import bf.debug.PerfTrace;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.lwjgl.opengl.GL45C.*;

/**
 * Stage E evidence shots (PART 4): the new tabbed two-column SETTINGS panel
 * (GRAPHICS/AUDIO/CONTROLS/WORLD) at 1280x720 + 1920x1080, and the F3/F4
 * profiler overlay with all three graphs (frame-time stack, GPU passes,
 * heap/CPU) fed by 120 synthetic frames with a hitch + GC marks.
 */
public class StageEShots {
    static int glErrors;

    public static void main(String[] a) throws Exception {
        System.setProperty("java.awt.headless", "true");
        org.lwjgl.glfw.GLFWErrorCallback.createPrint(System.err).set();
        if (!org.lwjgl.glfw.GLFW.glfwInit()) throw new IllegalStateException();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE, 0);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE, org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE);
        long win = org.lwjgl.glfw.GLFW.glfwCreateWindow(1280, 720, "stageE", 0L, 0L);
        org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        if (org.lwjgl.opengl.GL.getCapabilities().OpenGL43) {
            glEnable(GL_DEBUG_OUTPUT);
            final java.util.HashSet<Long> seen = new java.util.HashSet<>();
            glDebugMessageCallback(org.lwjgl.opengl.GLDebugMessageCallback.create((src, type, id, sev, len, msg, user) -> {
                if (sev != GL_DEBUG_SEVERITY_NOTIFICATION && sev != GL_DEBUG_SEVERITY_LOW
                        && seen.add(((long) type << 32) | (id & 0xFFFFFFFFL))) {
                    glErrors++;
                    System.err.println("[GL] " + org.lwjgl.opengl.GLDebugMessageCallback.getMessage(len, msg));
                }
            }), 0);
        }
        BlockRegistry.load();
        ItemRegistry.load();
        Crafting.load();
        Renderer r = new Renderer();
        r.init();
        r.designBridge.loadAll();
        World w = new World(7);
        Chunk c = new Chunk(0, 0);
        c.worldSeed = w.seed;
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 63; y++)
                    c.setBlockRaw(x, y, z, y <= 60 ? Blocks.STONE : 0);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        GameState st = new GameState();
        Player p = new Player(w);
        p.setPosition(8.5, 62, 8.5);
        final AudioBus audio = new AudioBus();
        Hud hud = new Hud(r);
        hud.init();
        Menu menu = new Menu(hud, r, new Menu.Host() {
            public int radius() { return 8; } public void setRadius(int v) { }
            public void setTime(double t) { } public void regenerate(long s) { } public void quit() { }
            public boolean creativeMode() { return false; } public void setGameMode(boolean cr) { }
            public void setVsync(boolean on) { }
            public boolean invertY() { return false; } public void setInvertY(boolean v) { }
            public boolean stepAssist() { return true; } public void setStepAssist(boolean v) { }
            public int autosaveSec() { return 60; } public void setAutosaveSec(int s) { }
            public AudioBus audioBus() { return audio; }
            public void toastMsg(String m) { }
        }, () -> { });
        Journal journal = new Journal(w);
        Quests quests = new Quests(new Quests.Hooks() {
            public void grantXp(int amount) { } public void toast(String message) { }
            public String biomeName() { return "overgrown_shelf"; } public double playerY() { return 62; }
        });

        // ---- feed the profiler ring: 120 frames, mostly 16.7ms, one 190ms
        // hitch in SIM_TICK, a couple GC frames, GPU busy ~55% ----
        bf.debug.PerfLogger lg = new bf.debug.PerfLogger();
        lg.logDir = Files.createTempDirectory("stageE-shots").resolve("logs");
        lg.init(r.glVendor, r.gpuName, r.glVersion, "medium", 77, 8, 3);
        bf.debug.StallWatchdog wd = new bf.debug.StallWatchdog(lg, PerfTrace.I);
        hud.watchdog = wd;
        for (int i = 0; i < 120; i++) {
            boolean hitch = i == 84;
            // realistic phase durations so the stacked graph carries real data
            spinNs(PerfTrace.CHUNK_GEN, 2_200_000);        // ~2.2 ms gen
            spinNs(PerfTrace.LIGHTING, 500_000);           // ~0.5 ms light
            spinNs(PerfTrace.SIM_TICK, hitch ? 185_000_000L : 3_400_000L);
            spinNs(PerfTrace.MESH_SNAPSHOT, 300_000);
            spinNs(PerfTrace.VBO_UPLOAD, 1_800_000);
            spinNs(PerfTrace.RENDER_SUBMIT, hitch ? 0 : 6_400_000);
            spinNs(PerfTrace.GLFW_SWAP, 1_100_000);
            PerfTrace.I.frameEnd(1.2f, hitch ? 40 : 7.4f, 0.3f, 6.1f, hitch ? 47 : 15,
                    38, 1_200_000, 0, 0, 2, 289);
        }
        lg.countHitch();
        PerfTrace.I.flagLastFrame();
        int W = 1280, H = 720;

        java.lang.reflect.Field page = Menu.class.getDeclaredField("page");
        page.setAccessible(true);
        java.lang.reflect.Field tab = Menu.class.getDeclaredField("settingsTab");
        tab.setAccessible(true);

        // 1. SETTINGS -> GRAPHICS @1280x720
        menu.open = true;
        page.set(menu, Menu.Page.SETTINGS);
        tab.setInt(menu, 0);
        menu.render(W, H);
        dump("/tmp/e_settings_graphics_720.png", W, H);

        // 2. AUDIO / CONTROLS / WORLD tabs
        for (int t = 1; t <= 3; t++) {
            tab.setInt(menu, t);
            menu.render(W, H);
            dump("/tmp/e_settings_tab" + t + "_720.png", W, H);
        }

        // 3. F3 + ALL three profiler graphs live
        tab.setInt(menu, 0);
        menu.open = false;
        hud.setStats(r);
        hud.profiler.page = bf.gfx.ProfilerOverlay.PAGE_ALL;
        hud.render(W, H, p, 1.0f, 58, true, false, w, st, journal, false, 0, 0, "", quests, 0, null);
        dump("/tmp/e_profiler_all_720.png", W, H);

        // 4. 1920x1080 settings GRAPHICS (multi-resolution evidence)
        W = 1920; H = 1080;
        menu.open = true;
        menu.render(W, H);
        dump("/tmp/e_settings_graphics_1080.png", W, H);

        // 5. 1920x1080 F3 + profiler graphs
        menu.open = false;
        hud.setStats(r);
        hud.profiler.page = bf.gfx.ProfilerOverlay.PAGE_GPU;
        hud.render(W, H, p, 1.0f, 58, true, false, w, st, journal, false, 0, 0, "", quests, 0, null);
        dump("/tmp/e_profiler_gpu_1080.png", W, H);

        lg.close();
        System.out.println("[stageE] GL errors: " + glErrors);
        org.lwjgl.glfw.GLFW.glfwDestroyWindow(win);
        org.lwjgl.glfw.GLFW.glfwTerminate();
    }

    /** Burns ~ns nanoseconds inside a marked phase so the ring gets real durations. */
    static void spinNs(int phase, long ns) {
        PerfTrace.enter(phase);
        long t0 = System.nanoTime();
        while (System.nanoTime() - t0 < ns) { }
        PerfTrace.exit(phase);
    }

    static void dump(String path, int w2, int h2) throws Exception {
        ByteBuffer buf = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
        glReadPixels(0, 0, w2, h2, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w2, h2, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h2; y++)
            for (int x = 0; x < w2; x++) {
                int i = ((h2 - 1 - y) * w2 + x) * 4;
                img.setRGB(x, y, ((buf.get(i) & 255) << 16) | ((buf.get(i + 1) & 255) << 8) | (buf.get(i + 2) & 255));
            }
        javax.imageio.ImageIO.write(img, "png", Path.of(path).toFile());
        System.out.println("[shot] " + path);
    }
}
