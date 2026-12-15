package bf.debug;

import bf.ui.kit.KitDocument;
import bf.ui.kit.KitElement;

/** R13: dumps the UiKit layout rects of a screen (layout debug). */
public final class UiLayoutDump {
    public static void main(String[] args) throws Exception {
        org.lwjgl.glfw.GLFW.glfwInit();
        org.lwjgl.glfw.GLFW.glfwWindowHint(139266, 4);
        org.lwjgl.glfw.GLFW.glfwWindowHint(139267, 5);
        org.lwjgl.glfw.GLFW.glfwWindowHint(139272, 204801);
        long win = org.lwjgl.glfw.GLFW.glfwCreateWindow(1280, 720, "layout-dump", 0L, 0L);
        org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        bf.ui.prototype.KitHost.boot(1280, 720, 1.0F);
        String screen = args.length > 0 ? args[0] : "graphics";
        bf.ui.prototype.UiProto.setMode(bf.ui.prototype.UiProto.Mode.KIT);
        bf.ui.prototype.KitHost.show(screen);
        try (var in = UiLayoutDump.class.getResourceAsStream("/ui_documents/" + screen + ".json")) {
            KitDocument doc = new KitDocument("dump", in);
            doc.applyBindings();
            new bf.ui.kit.KitLayout(new bf.ui.kit.KitFont(), 1.0F).layout(doc.root, 1280, 720);
            dump(doc.root, 0);
        }
        System.exit(0);
    }

    private static void dump(KitElement el, int depth) {
        System.out.printf("%s%-12s id=%-16s x=%7.1f y=%7.1f w=%7.1f h=%7.1f dir=%s basis=%.0f grow=%.0f%n",
            "  ".repeat(depth), el.type, el.id, el.x, el.y, el.w, el.h, el.style.dir, el.style.basis, el.style.grow);
        for (KitElement c : el.children) dump(c, depth + 1);
    }
}
