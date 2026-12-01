import bf.game.*;
import bf.entity.Player;
import bf.gfx.*;
import bf.world.*;
import bf.ui.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.lwjgl.opengl.GL45C.*;

/** PHASE 10 UI verification: the rebuilt recipe book (survival drawer with
 *  search/chips/era badges/colored ingredients) + the combat HUD cluster
 *  (rig bar, heal charges, status line). Headless GL harness. */
public class Phase10Shot {
    static int glErrors;
    public static void main(String[] a) throws Exception {
        System.setProperty("java.awt.headless", "true");
        org.lwjgl.glfw.GLFWErrorCallback.createPrint(System.err).set();
        if (!org.lwjgl.glfw.GLFW.glfwInit()) throw new IllegalStateException();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE, 0);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE, org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE);
        long win = org.lwjgl.glfw.GLFW.glfwCreateWindow(1280, 720, "p10", 0L, 0L);
        org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        if (org.lwjgl.opengl.GL.getCapabilities().OpenGL43) {
            glEnable(GL_DEBUG_OUTPUT);
            final java.util.HashSet<Long> seen = new java.util.HashSet<>();
            glDebugMessageCallback(org.lwjgl.opengl.GLDebugMessageCallback.create((src, type, id, sev, len, msg, user) -> {
                if (sev != GL_DEBUG_SEVERITY_NOTIFICATION && sev != GL_DEBUG_SEVERITY_LOW
                        && seen.add(((long) type << 32) | (id & 0xFFFFFFFFL))) { glErrors++; System.err.println("[GL] " + org.lwjgl.opengl.GLDebugMessageCallback.getMessage(len, msg)); }
            }), 0);
        }
        BlockRegistry.load();
        ItemRegistry.load();
        Crafting.load();
        bf.game.EggRegistry.registerEggs();
        Renderer r = new Renderer();
        r.init();
        r.designBridge.loadAll();
        World w = new World(7);
        Chunk c = new Chunk(0, 0);
        c.worldSeed = w.seed;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 63; y++) c.setBlockRaw(x, y, z, y <= 60 ? Blocks.STONE : 0);
        c.setBlockRaw(10, 61, 8, Blocks.WORKBENCH);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        w.initLight(c);
        GameState st = new GameState();
        Player p = new Player(w);
        p.setPosition(8.5, 61.5, 8.5);
        // a starter kit: some recipes green, some amber, some era-locked
        p.stamina = 62; p.poise = 88; p.rig = 73; p.healCharges = 2;
        st.inventory.add(ItemRegistry.get().resolve("log"), 12);
        st.inventory.add(ItemRegistry.get().resolve("cobblestone"), 9);
        st.inventory.add(ItemRegistry.get().resolve("coal"), 5);
        st.inventory.add(ItemRegistry.get().resolve("sand"), 4);
        st.inventory.add(ItemRegistry.get().resolve("copper_ore"), 3);
        st.inventory.add(ItemRegistry.get().resolve("stick"), 8);
        st.inventory.add(ItemRegistry.get().resolve("torch"), 6);
        st.inventory.add(ItemRegistry.get().resolve("iron_ore"), 2);
        Crafting.setUnlockedEra(1);   // era-1 rows unlock, era-2 rows badge LOCKED
        Hud hud = new Hud(r);
        hud.init();
        Inventory inv = new Inventory(hud);
        int W = 1280, H = 720;
        inv.open = true;
        inv.render(W, H, st, p);
        dump("/tmp/render/p10_inventory.png");
        // recipe search + craftable-only filter states
        inv.type('O'); inv.type('R'); inv.type('E');
        inv.render(W, H, st, p);
        dump("/tmp/render/p10_inventory_search.png");
        inv.type((int) (char) 8); inv.type((int) (char) 8); inv.type((int) (char) 8);
        // the combat HUD cluster (rig bar / charges / statuses)
        inv.open = false;
        st.hudOn = true;
        // HUD cluster: full render signature (rig bar, charges, status line)
        try {
            java.lang.reflect.Method m = Hud.class.getMethod("render", int.class, int.class, Player.class,
                    float.class, int.class, boolean.class, boolean.class, World.class, GameState.class,
                    bf.game.Journal.class, boolean.class, float.class, int.class, String.class,
                    Quests.class, int.class, bf.entity.Mob.class);
            m.invoke(hud, W, H, p, 1.0f, 144, false, true, w, st, new bf.game.Journal(w),
                    false, 0f, 0, "Mouse pointer freed - press ALT or click to recapture",
                    null, 3, null);
            dump("/tmp/render/p10_hud.png");
        } catch (Exception e) {
            System.out.println("[shot] Hud.render mismatch: " + e);
        }
        System.out.println("[ui] GL errors: " + glErrors);
        org.lwjgl.glfw.GLFW.glfwDestroyWindow(win);
        org.lwjgl.glfw.GLFW.glfwTerminate();
    }

    static void dump(String path) throws Exception {
        int w2 = 1280, h2 = 720;
        ByteBuffer buf = ByteBuffer.allocateDirect(w2 * h2 * 4).order(ByteOrder.nativeOrder());
        glReadPixels(0, 0, w2, h2, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w2, h2, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h2; y++)
            for (int x = 0; x < w2; x++) {
                int i = ((h2 - 1 - y) * w2 + x) * 4;
                img.setRGB(x, y, ((buf.get(i) & 255) << 16) | ((buf.get(i + 1) & 255) << 8) | (buf.get(i + 2) & 255));
            }
        javax.imageio.ImageIO.write(img, "png", java.nio.file.Path.of(path).toFile());
        System.out.println("[shot] " + path);
    }
}
