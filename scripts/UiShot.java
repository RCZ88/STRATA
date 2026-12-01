import bf.game.*;
import bf.entity.Player;
import bf.gfx.*;
import bf.ui.*;
import bf.world.*;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.lwjgl.opengl.GL45C.*;

/** Stage D1 UI verification shots: menu pages + inventory screens under the
 *  new industrial design system (chamfered plates, voltage rails, screens). */
public class UiShot {
    static int glErrors;
    public static void main(String[] a) throws Exception {
        System.setProperty("java.awt.headless", "true");
        org.lwjgl.glfw.GLFWErrorCallback.createPrint(System.err).set();
        if (!org.lwjgl.glfw.GLFW.glfwInit()) throw new IllegalStateException();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE, 0);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE, org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE);
        long win = org.lwjgl.glfw.GLFW.glfwCreateWindow(1280, 720, "ui", 0L, 0L);
        org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        if (org.lwjgl.opengl.GL.getCapabilities().OpenGL43) {
            glEnable(GL_DEBUG_OUTPUT);
            final java.util.HashSet<Long> seen = new java.util.HashSet<>();
            glDebugMessageCallback(org.lwjgl.opengl.GLDebugMessageCallback.create((src, type, id, sev, len, msg, user) -> {
                if (sev != org.lwjgl.opengl.GL45C.GL_DEBUG_SEVERITY_NOTIFICATION && sev != org.lwjgl.opengl.GL45C.GL_DEBUG_SEVERITY_LOW
                        && seen.add(((long) type << 32) | (id & 0xFFFFFFFFL))) { glErrors++; System.err.println("[GL] " + org.lwjgl.opengl.GLDebugMessageCallback.getMessage(len, msg)); }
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
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 63; y++) c.setBlockRaw(x, y, z, y <= 60 ? Blocks.STONE : 0);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        GameState st = new GameState();
        Player p = new Player(w);
        p.setPosition(8.5, 62, 8.5);
        Hud hud = new Hud(r);
        hud.init();
        Menu menu = new Menu(hud, r, new Menu.Host() {
            public int radius() { return 6; } public void setRadius(int v) { }
            public void setSmooth(boolean s) { } public boolean smooth() { return false; }
            public void setTime(double t) { } public void regenerate(long s) { } public void quit() { }
            public boolean creativeMode() { return false; } public void setGameMode(boolean c) { }
        }, () -> { });
        Inventory inv = new Inventory(hud);
        Field page = Menu.class.getDeclaredField("page");
        page.setAccessible(true);
        int W = 1280, H = 720;
        menu.mouseMove(W / 2f, H / 2f - 90 + 30, W, H);   // hover SETTINGS row

        // 1. MAIN page with hover
        menu.open = true;
        menu.render(W, H);
        dump("/tmp/ui_main.png");
        // 2. SETTINGS
        page.set(menu, Menu.Page.SETTINGS);
        menu.render(W, H);
        dump("/tmp/ui_settings.png");
        // 3. survival inventory + recipe book
        page.set(menu, Menu.Page.MAIN);
        menu.open = false;
        inv.open = true;
        inv.render(W, H, st, p);
        dump("/tmp/ui_inventory.png");
        // 4. creative catalog
        Field sm = Inventory.class.getDeclaredField("survivalMode");
        sm.setAccessible(true); sm.setBoolean(inv, false);
        inv.render(W, H, st, p);
        dump("/tmp/ui_creative.png");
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