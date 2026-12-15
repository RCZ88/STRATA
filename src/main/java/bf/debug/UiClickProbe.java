package bf.debug;

import bf.ui.prototype.RmlHost;
import bf.ui.prototype.UiProto;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;

/**
 * R13 fast UI probe: boots ONLY the window/context + a UI candidate (no
 * world) and drives the exact input sequence the GLGate ui phase uses.
 * Purpose: verify click forwarding + latency measurement in seconds instead
 * of full gate minutes. Also usable as a settings-persistence smoke test
 * later (see UiSettingsBattery).
 */
public final class UiClickProbe {
    public static void main(String[] args) throws Exception {
        String kind = "rml";
        for (String a : args) {
            if (a.startsWith("--ui-prototype=")) kind = a.substring(a.indexOf('=') + 1);
        }
        UiProto.parseArgs(new String[]{"--ui-prototype=" + kind});
        if (!GLFW.glfwInit()) throw new IllegalStateException("glfw init failed");
        GLFW.glfwWindowHint(139266, 4);
        GLFW.glfwWindowHint(139267, 5);
        GLFW.glfwWindowHint(139272, 204801);
        long win = GLFW.glfwCreateWindow(1280, 720, "ui-click-probe", 0L, 0L);
        if (win == 0) throw new IllegalStateException("window failed");
        GLFW.glfwMakeContextCurrent(win);
        GL.createCapabilities();
        // clear + swap once so the context is live
        GL45C.glClearColor(0.1F, 0.1F, 0.1F, 1.0F);
        GL45C.glClear(16640);
        GLFW.glfwSwapBuffers(win);

        long t0 = System.nanoTime();
        UiProto.boot(1280, 720);
        System.out.println("PROBE boot=" + (System.nanoTime() - t0) / 1e6 + "ms active=" + UiProto.active());

        // render + update a few frames so layout stabilizes
        for (int i = 0; i < 5; i++) {
            UiProto.showScreen("graphics");
            UiProto.update(1 / 60F);
            UiProto.render();
            GLFW.glfwSwapBuffers(win);
        }
        // capture the current frame for pixel analysis
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocateDirect(1280 * 720 * 4).order(java.nio.ByteOrder.nativeOrder());
        GL45C.glReadPixels(0, 0, 1280, 720, GL45C.GL_RGBA, GL45C.GL_UNSIGNED_BYTE, buf);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(1280, 720, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 720; y++) {
            for (int x = 0; x < 1280; x++) {
                int i = ((719 - y) * 1280 + x) * 4;
                int r = buf.get(i) & 255, g = buf.get(i + 1) & 255, b = buf.get(i + 2) & 255;
                img.setRGB(x, y, r << 16 | g << 8 | b);
            }
        }
        javax.imageio.ImageIO.write(img, "png", new java.io.File("/tmp/uiclick_probe_" + kind + ".png"));
        System.out.println("PROBE captured /tmp/uiclick_probe_" + kind + ".png");

        float[] box = UiProto.mode() == UiProto.Mode.RML
            ? RmlHost.elementBox("graphics", "tier-medium")
            : bf.ui.prototype.KitHost.elementBox("graphics", "tier-medium");
        System.out.println("PROBE tier-medium box=" + (box == null ? "NULL" : box[0] + "," + box[1] + "," + box[2] + "," + box[3]));
        if (box != null) {
            float cx = box[0] + box[2] / 2;
            float cy = box[1] + box[3] / 2;
            UiProto.mouseMove(cx, cy);
            UiProto.update(1 / 60F);
            UiProto.mouseDown(0);
            UiProto.update(1 / 60F);
            UiProto.mouseUp(0);
            UiProto.update(1 / 60F);
            double lat = UiProto.lastInputLatencyMicros();
            System.out.println("PROBE latency_us=" + lat);
            System.out.println("PROBE lastAction=" + UiProto.lastActionNanos + " lastDown=" + UiProto.lastDownNanos);
            System.out.println("PROBE RESULT=" + (lat > 0 && lat < 5000 ? "PASS" : "FAIL"));
        } else {
            System.out.println("PROBE RESULT=FAIL_NO_BOX");
        }
        System.exit(0);
    }
}
