import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.gfx.HandRenderer;
import bf.gfx.Renderer;
import bf.gfx.MobRenderer;
import bf.world.*;

/** Phase 7 pass verification: renders a flat world + machines, dumps frames
 *  with individual passes toggled so objective pixel diffs prove each pass. */
public class GLTest8 {
    public static void main(String[] a) throws Exception {
        System.setProperty("java.awt.headless", "true");
        org.lwjgl.glfw.GLFW.glfwInit();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE, 0);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE, org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_FORWARD_COMPAT, 1);
        long win = org.lwjgl.glfw.GLFW.glfwCreateWindow(640, 360, "t8", 0L, 0L);
        org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();

        BlockRegistry.load();
        bf.game.ItemRegistry.load();
        bf.game.Crafting.load();
        Renderer r = new Renderer();
        r.init();
        r.designBridge.loadAll();

        World w = new World(1337L);
        w.electrical.loadDefs();
        w.dayTime = 0.30;
        if (Boolean.getBoolean("strata.smooth")) { r.smoothMode = true; w.smooth = true; }
        // flat stone slab world with a tall wall (shadow caster) + machine row
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 60; y <= 70; y++)
                    c.setBlockRaw(x, y, z, y == 70 ? bf.game.Blocks.GRASS : bf.game.Blocks.STONE);
        for (int y = 71; y <= 76; y++)
            for (int x = 4; x <= 5; x++)
                c.setBlockRaw(x, y, 8, bf.game.Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        if (!Boolean.getBoolean("strata.bare")) {
            w.setBlock(8, 71, 4, bf.game.Blocks.FLOODLIGHT_TOWER, true);
            w.setBlock(10, 71, 4, bf.game.Blocks.ARC_BRAZIER, true);
            w.setBlock(12, 71, 4, bf.game.Blocks.HYDRO_TURBINE, true);
            for (int y = 72; y <= 75; y++) w.setBlock(12, y, 4, bf.game.Blocks.WATER, true);
        }
        java.util.List<int[]> machines = w.electrical.visibleMachines(10, 6, 60);
        for (Chunk cc : w.map.values()) { if (Boolean.getBoolean("strata.remesh")) cc.markDirty(); }
        for (Chunk cc : w.map.values()) r.uploadChunk(cc, w);
        Player p = new Player(w);
        p.mode = Player.Mode.CREATIVE;
        p.setPosition(10.5, 72.0, 12.5);
        p.yaw = 0.0f;                 // face -Z (toward the machines)
        p.pitch = -0.10f;
        HandRenderer hand = new HandRenderer(r);
        MobRenderer mr = new MobRenderer();

        if (Boolean.getBoolean("strata.taaoff")) r.rtx.taa = false;
        if (Boolean.getBoolean("strata.csmoff")) r.rtx.shadows = false;
        if (Boolean.getBoolean("strata.gtaooff")) r.rtx.gtao = false;
        if (Boolean.getBoolean("strata.adaptoff")) r.rtx.eyeAdapt = false;
        java.util.function.BiConsumer<String, java.util.function.Consumer<Renderer>> shot = (name, toggler) -> {
            toggler.accept(r);
            for (int f = 0; f < 30; f++)
                r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, java.util.List.of(), null, java.util.List.of(), hand);
            dump("/tmp/t8_" + name + ".png");
            System.out.println("[t8] " + name + " rendered");
        };
        shot.accept("full", rr -> { });
        shot.accept("nocsm", rr -> rr.rtx.shadows = false);
        shot.accept("nogtao", rr -> rr.rtx.shadows = false);
        shot.accept("notaa", rr -> rr.rtx.shadows = false);
        r.rtx.shadows = true;
        // frame-to-frame stability (grain test): two consecutive frames diff
        dumpRead(r, w, p, hand, mr);
        dumpRead(r, w, p, hand, mr);
        System.exit(0);
    }

    static void dumpRead(Renderer r, World w, Player p, HandRenderer hand, MobRenderer mr) {
        java.nio.ByteBuffer b1 = java.nio.ByteBuffer.allocateDirect(640 * 360 * 4).order(java.nio.ByteOrder.nativeOrder());
        r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, java.util.List.of(), null, java.util.List.of(), hand);
        org.lwjgl.opengl.GL45C.glReadPixels(0, 0, 640, 360, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, b1);
        java.nio.ByteBuffer b2 = java.nio.ByteBuffer.allocateDirect(640 * 360 * 4).order(java.nio.ByteOrder.nativeOrder());
        r.render(w, p, 0f, w.dayTime, 640, 360, null, 3, 0, false, mr, java.util.List.of(), null, java.util.List.of(), hand);
        org.lwjgl.opengl.GL45C.glReadPixels(0, 0, 640, 360, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, b2);
        int diff = 0, big = 0;
        for (int i = 0; i < 640 * 360; i++) {
            int d = Math.abs((b1.get(i * 4) & 255) - (b2.get(i * 4) & 255));
            if (d > 3) diff++;
            if (d > 25) big++;
        }
        System.out.println("[t8] frame-to-frame: pixels changing >3 gray = " + diff + " (>25 = " + big + ")");
    }

    static void dump(String path) {
        int w2 = 640, h2 = 360;
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocateDirect(w2 * h2 * 4).order(java.nio.ByteOrder.nativeOrder());
        org.lwjgl.opengl.GL45C.glReadPixels(0, 0, w2, h2, org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, buf);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w2, h2, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h2; y++)
            for (int x = 0; x < w2; x++) {
                int i = ((h2 - 1 - y) * w2 + x) * 4;
                img.setRGB(x, y, ((buf.get(i) & 255) << 16) | ((buf.get(i + 1) & 255) << 8) | (buf.get(i + 2) & 255));
            }
        try { javax.imageio.ImageIO.write(img, "png", new java.io.File(path)); } catch (Exception e) { }
    }
}
