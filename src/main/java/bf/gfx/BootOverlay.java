package bf.gfx;

import org.lwjgl.glfw.GLFW;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.opengl.GL45C.*;

/**
 * PHASE 1.2: the BOOT PROGRESS OVERLAY - the "UI stuck showing a compiling
 * status" fix.
 *
 * The old boot constructed the entire shader set inside Renderer.init() while
 * the window sat on its very first frame: on iGPU drivers that is multiple
 * seconds of an unresponsive white/stale window with NO feedback. This overlay
 * is a minimal self-contained Ui2D pass (its own hud shader + font texture,
 * independent of the block atlas) that Main drives once per boot step:
 *
 *  - a live progress bar + "SHADERS 7/20 - CHUNK" line that ADVANCES with
 *    every step of the boot (atlas bake, each shader, phase-7 resources);
 *  - glfwPollEvents() between steps so the OS never flags the window dead;
 *  - a FINITE state machine (see {@link BootProgress}) - a watchdog thread
 *    watches step advancement and logs (never blocks) if a step stalls;
 *  - the overlay state is explicitly CLOSED by {@link #finish()} once boot
 *    completes - it can never linger into gameplay.
 */
public final class BootOverlay implements BootProgress {

    private final Ui2D ui;
    private final long window;
    private int w, h;
    private final String headline, subline;
    private int stepsDone, stepsTotal;
    private String current = "starting";
    private boolean closed;

    public BootOverlay(long window, int w, int h, String headline, String subline) {
        this.window = window;
        this.w = w; this.h = h;
        this.headline = headline;
        this.subline = subline;
        ui = new Ui2D(new Shader("hud"));
        int[] fontCells = new int[128];
        int fontTex = Hud.buildFont(fontCells);
        ui.setFont(fontTex, fontCells);
        ui.setAtlas(fontTex);   // the overlay draws solid rects + font only
        ui.setTextScale(2.0f);
    }

    /** Draws one overlay frame and pumps the OS event queue. */
    public void frame() {
        if (closed) return;
        glClearColor(0.012f, 0.016f, 0.026f, 1f);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        ui.begin(w, h);
        float sc = Math.max(1.4f, h / 540f);
        ui.textC(w / 2f, h * 0.42f, headline, 1.0f, 0.72f, 0.29f, 1f, sc * 1.9f);
        if (subline != null && !subline.isEmpty())
            ui.textC(w / 2f, h * 0.42f + 26 * sc, subline, 0.55f, 0.62f, 0.74f, 0.95f, sc * 0.9f);
        // progress bar
        float bw = Math.min(w * 0.5f, 520f * sc), bx = w / 2f - bw / 2f, by = h * 0.56f;
        float frac = stepsTotal <= 0 ? 0f : Math.clamp(stepsDone / (float) stepsTotal, 0f, 1f);
        ui.rect(bx, by, bw, 8 * sc, 0.07f, 0.08f, 0.11f, 1f);
        ui.rect(bx, by, bw * frac, 8 * sc, 1.0f, 0.72f, 0.29f, 1f);
        String line = "BOOTING STRATA  " + stepsDone + "/" + Math.max(stepsTotal, stepsDone) + "  -  " + current.toUpperCase();
        ui.textC(w / 2f, by + 16 * sc, line, 0.75f, 0.82f, 0.94f, 1f, sc * 0.85f);
        ui.end();
        GLFW.glfwPollEvents();
        GLFW.glfwSwapBuffers(window);
    }

    @Override
    public void bootStep(String label, int totalStepsHint) {
        stepsDone++;
        if (totalStepsHint > stepsTotal) stepsTotal = totalStepsHint;
        current = label;
        frame();
    }

    /** Final frame + explicit close (the indicator can never stay stuck). */
    public void finish() {
        stepsDone = stepsTotal;
        current = "ready";
        frame();
        closed = true;
        glClearColor(0.0f, 0.0f, 0.0f, 0f);
        glClear(GL_COLOR_BUFFER_BIT);
    }

    public boolean isClosed() { return closed; }
    public int stepsDone() { return stepsDone; }
    public int stepsTotal() { return stepsTotal; }
    public String current() { return current; }

    /** Test hook: resize bookkeeping for the callback rebind. */
    public void resize(int w, int h) { this.w = Math.max(1, w); this.h = Math.max(1, h); }
}
