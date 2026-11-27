import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.gfx.HandRenderer;
import bf.gfx.Renderer;
import bf.gfx.MobRenderer;
import bf.world.*;

/** Phase 7 isolation harness: renders frames with toggleable new passes. */
public class GLTest7 {
    public static void main(String[] a) throws Exception {
        System.setProperty("java.awt.headless", "true");
        org.lwjgl.glfw.GLFW.glfwInit();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE, 0);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE, org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_FORWARD_COMPAT, 1);
        long win = org.lwjgl.glfw.GLFW.glfwCreateWindow(320, 180, "t7", 0L, 0L);
        org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        org.lwjgl.opengl.GL43.glDebugMessageControl(org.lwjgl.opengl.GL11.GL_DONT_CARE,
                org.lwjgl.opengl.GL11.GL_DONT_CARE, org.lwjgl.opengl.GL43.GL_DEBUG_SEVERITY_NOTIFICATION, 0, false);
        int[] errs = {0};
        org.lwjgl.opengl.GL43.glDebugMessageCallback(
                org.lwjgl.opengl.GLDebugMessageCallback.create((s, t, id, sev, len, msg, u) -> {
                    errs[0]++;
                    System.err.println("[GL-ERR] " + org.lwjgl.opengl.GLDebugMessageCallback.getMessage(len, msg));
                }), 0);

        BlockRegistry.load();
        bf.game.ItemRegistry.load();
        bf.game.Crafting.load();
        Renderer r = new Renderer();
        r.init();
        r.designBridge.loadAll();
        World w = new World(1337L);
        w.electrical.loadDefs();
        w.dayTime = 0.30;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Chunk c = new Chunk(dx, dz);
                w.gen.generateTerrain(c);
                w.map.put(Chunk.key(dx, dz), c);
            }
        for (Chunk c : w.map.values()) if (c.stage != Chunk.Stage.LIT) w.initLight(c);
        for (Chunk c : w.map.values()) r.uploadChunk(c, w);
        Player p = new Player(w);
        p.mode = Player.Mode.CREATIVE;
        p.setPosition(8.5, Math.max(w.topAt(8, 8), 40) + 2, 8.5);
        HandRenderer hand = new HandRenderer(r);
        System.out.println("toggle: " + java.util.Arrays.toString(a));
        if (a.length > 0 && a[0].equals("adaptonly")) { r.rtx.shadows = false; r.rtx.gtao = false; r.rtx.taa = false; }
        if (a.length > 0 && a[0].equals("noshadow")) r.rtx.shadows = false;
        if (a.length > 0 && a[0].equals("nohistread")) { r.rtx.shadows = false; r.rtx.gtao = false; r.rtx.taa = false; System.setProperty("strata.nohistread","1"); }
        if (a.length > 0 && a[0].equals("nogtao")) { r.rtx.shadows = false; r.rtx.gtao = false; }
        if (a.length > 0 && a[0].equals("notaa")) { r.rtx.shadows = false; r.rtx.gtao = false; r.rtx.taa = false; }
        if (a.length > 0 && a[0].equals("noadapt")) { r.rtx.shadows = false; r.rtx.gtao = false; r.rtx.taa = false; r.rtx.eyeAdapt = false; }
        if (a.length > 0 && a[0].equals("none")) { r.rtx.shadows = false; r.rtx.gtao = false; r.rtx.taa = false; r.rtx.eyeAdapt = false; r.rtx.sharpen = false; r.rtx.bloom = false; }
        for (int f = 0; f < 5; f++)
            r.render(w, p, 0f, w.dayTime, 320, 180, null, 3, 0, false, new MobRenderer(), java.util.List.of(), null, java.util.List.of(), hand);
        System.out.println("frames done, GL errors: " + errs[0]);
        System.exit(0);
    }
}
