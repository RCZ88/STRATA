package bf.ui;

import bf.gfx.Hud;
import bf.gfx.Renderer;

import java.util.function.Consumer;

/**
 * Escape menu: SETTINGS (every RTX feature with a description of what it does),
 * CONTROLS, and the seed UI (type a seed, apply, regenerate the world).
 */
public final class Menu {
    public boolean open;
    public enum Page { MAIN, SETTINGS, CONTROLS }
    private Page page = Page.MAIN;
    private final Hud hud;
    private final Renderer renderer;
    private final Host host;
    private double mx, my;
    private int w, h;
    private String seedInput = "";
    private boolean seedFocus = false;
    private final Runnable onClose;

    public interface Host {
        int radius();
        void setRadius(int r);
        void setSmooth(boolean s);
        boolean smooth();
        void setTime(double t);
        void regenerate(long seed);
        void quit();
        /** STRATA Phase 1B: survival/creative toggle from the settings menu. */
        boolean creativeMode();
        void setGameMode(boolean creative);
    }

    public Menu(Hud hud, Renderer renderer, Host host, Runnable onClose) {
        this.hud = hud;
        this.renderer = renderer;
        this.host = host;
        this.onClose = onClose;
    }

    public void toggle() { open = !open; page = Page.MAIN; seedFocus = false; if (!open) onClose.run(); }
    public void close() { open = false; seedFocus = false; onClose.run(); }

    private record Row(int y, float x, float w, float h, String label) { }

    public void mouseMove(double x, double y, int w, int h) { mx = x; my = y; this.w = w; this.h = h; }
    public void type(int cp) {
        if (!seedFocus) return;
        if (cp == 8) { if (!seedInput.isEmpty()) seedInput = seedInput.substring(0, seedInput.length() - 1); }
        else if ((cp >= '0' && cp <= '9') || cp == '-' || (cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z')) {
            if (seedInput.length() < 18) seedInput += (char) cp;
        }
    }

    private boolean in(float x, float y, float bw, float bh) { return mx >= x && mx <= x + bw && my >= y && my <= y + bh; }

    // ---- settings geometry (26px rows, 17 rows, then seed field, hint, BACK) ----
    private static final int SETTING_ROWS = 17;
    private float rowY(int row) { return h / 2f - 170 + row * 26; }
    private float seedY() { return h / 2f - 170 + SETTING_ROWS * 26 + 8; }
    private float hintY() { return seedY() + 30; }
    private float backY() { return seedY() + 52; }
    private float panelTop() { return h / 2f - 184; }
    private float panelBottom() { return backY() + 38; }

    public void click(double x, double y, int w, int h) {
        this.w = w; this.h = h;
        mx = x; my = y;
        float cx = w / 2f;
        if (page == Page.MAIN) {
            if (in(cx - 110, cy(0), 220, 30)) close();
            else if (in(cx - 110, cy(1), 220, 30)) page = Page.SETTINGS;
            else if (in(cx - 110, cy(2), 220, 30)) page = Page.CONTROLS;
            else if (in(cx - 110, cy(3), 220, 30)) host.quit();
        } else if (page == Page.CONTROLS) {
            if (in(cx - 110, cy(7), 220, 30)) page = Page.MAIN;
        } else {
            if (in(cx - 110, backY(), 220, 30)) { page = Page.MAIN; return; }   // back button first
            handleSettingsClicks(cx);
        }
    }

    private float cy(int row) { return h / 2f - 90 + row * 40; }

    private void handleSettingsClicks(float cx) {
        Renderer.Rtx r = renderer.rtx;
        float px = cx - 260;
        int row = 0;
        if (clickCycle(px, row++, () -> host.setGameMode(!host.creativeMode()))) return;
        if (clickCycle(px, row++, () -> r.shadows = !r.shadows)) return;
        if (clickCycle(px, row++, () -> r.gi = (r.gi + 1) % 3)) return;
        if (clickCycle(px, row++, () -> { // render scale: 50 / 67 / 77 / 100 %
            int[] scales = {50, 67, 77, 100};
            int i = 0;
            for (int k = 0; k < scales.length; k++) if (scales[k] == Math.max(50, Math.min(100, r.renderScale))) i = k;
            r.renderScale = scales[(i + 1) % scales.length];
            renderer.requestResize();
        })) return;
        if (clickToggle(px, row++, () -> r.denoise = !r.denoise)) return;
        if (clickToggle(px, row++, () -> r.sharpen = !r.sharpen)) return;
        if (clickCycle(px, row++, () -> r.ssr = !r.ssr)) return;
        if (clickToggle(px, row++, () -> r.bloom = !r.bloom)) return;
        if (clickToggle(px, row++, () -> r.fog = !r.fog)) return;
        if (clickToggle(px, row++, () -> r.vignette = !r.vignette)) return;
        if (clickToggle(px, row++, () -> r.darkOut = !r.darkOut)) return;
        if (clickRange(px, row++, -1, 1, v -> host.setRadius(host.radius() + v))) return;
        if (clickRange(px, row++, -1, 1, v -> r.fov = Math.clamp(r.fov + v * 5, 55, 110))) return;
        if (clickRange(px, row++, -1, 1, v -> r.sensMult = Math.round(Math.clamp(r.sensMult + v * 0.25f, 0.25f, 3.0f) * 100f) / 100f)) return;
        if (clickRange(px, row++, -1, 1, v -> r.exposure = Math.round(Math.clamp(r.exposure + v * 0.10f, 0.30f, 3.00f) * 100f) / 100f)) return;
        if (clickToggle(px, row++, () -> host.setSmooth(!host.smooth()))) return;
        if (clickCycle(px, row++, () -> {
            double[] times = {0.0, 0.25, 0.5, 0.75};
            timeIdx = (timeIdx + 1) % 4;
            host.setTime(times[timeIdx]);
        })) return;
        // seed field + apply button
        if (in(px, seedY(), 300, 26)) { seedFocus = true; return; }
        if (in(px, seedY() + 34, 300, 26)) { seedFocus = false; return; }
        seedFocus = false;
        if (in(px + 310, seedY(), 120, 26)) {
            try {
                long s = seedInput.isEmpty() ? new java.util.Random().nextLong() : Long.parseLong(seedInput, 36);
                seedInput = "";
                host.regenerate(s);
            } catch (NumberFormatException ignored) { }
        }
    }

    private int timeIdx = 1;

    private static int renderScaleIdx(int scale) {
        int[] scales = {50, 67, 77, 100};
        for (int i = 0; i < scales.length; i++) if (scales[i] == scale) return i;
        return 3;
    }

    private boolean clickToggle(float x, int row, Runnable action) {
        if (in(x + 330, rowY(row), 70, 24)) { action.run(); return true; }
        return false;
    }

    private boolean clickCycle(float x, int row, Runnable action) {
        if (in(x + 330, rowY(row), 70, 24)) { action.run(); return true; }
        return false;
    }

    private boolean clickRange(float x, int row, int a, int b, Consumer<Integer> action) {
        // Round 5 FIX: the "+" hitbox was 30px to the LEFT of the drawn button
        // (x+370 vs drawn at x+400) - the glyph had NO clickable area at all,
        // so EXPOSURE/FOV/SENSITIVITY/DISTANCE could never be raised by mouse.
        // Hitboxes now match the drawn rects exactly (rowBase x+330..360 "-",
        // x+400..430 "+"), value text x+360..400 is inert.
        if (in(x + 330, rowY(row), 30, 24)) { action.accept(a); return true; }
        if (in(x + 400, rowY(row), 30, 24)) { action.accept(b); return true; }
        return false;
    }

    public void key(int key) {
        if (key == 259) type(8); // backspace
    }

    public void render(int width, int height) {
        this.w = width; this.h = height;
        Hud hud = this.hud;
        hud.ui.begin(width, height);
        float sc = Math.max(1.2f, height / 620f);
        hud.ui.rect(0, 0, width, height, 0.02f, 0.03f, 0.06f, 0.55f);
        float cx = width / 2f;
        hud.ui.textC(cx, height / 2f - 232, "STRATA", 1, 0.85f, 0.45f, 1, sc * 2.0f);
        hud.ui.textC(cx, height / 2f - 208, "ENGINE DEV - PHASE 2", 0.8f, 0.85f, 0.95f, 0.9f, sc);

        if (page == Page.MAIN) {
            button(cx, 0, "RESUME", in(cx - 110, cy(0), 220, 30), sc);
            button(cx, 1, "SETTINGS", in(cx - 110, cy(1), 220, 30), sc);
            button(cx, 2, "CONTROLS", in(cx - 110, cy(2), 220, 30), sc);
            button(cx, 3, "QUIT", in(cx - 110, cy(3), 220, 30), sc);
        } else if (page == Page.CONTROLS) {
            panel(cx - 240, height / 2f - 190, 480, 360, sc);
            String[] lines = {
                    "WASD MOVE  |  SPACE JUMP (1.27 BLOCKS)",
                    "CTRL SPRINT  |  SHIFT SNEAK  |  F FLY",
                    "G STEP ASSIST  |  E INVENTORY",
                    "LMB MINE / ATTACK MOBS",
                    "RMB PLACE  |  MMB PICK",
                    "1-9 / WHEEL SELECT SLOT",
                    "F10 BLOCK/SMOOTH TERRAIN",
                    "F4 DEBUG VIEW  |  F5 BACKFACE CULL",
                    "F3 DEBUG INFO  |  F1 HIDE HUD",
                    "F2 SCREENSHOT  |  F11 FULLSCREEN",
                    "Z (HOLD) REWIND TIME (CHRONOSHARD)",
                    "T OR / CONSOLE  |  C CONTROLS",
                    "",
                    "NIGHTS SPAWN HUSKS - SLAY THEM FOR XP",
                    "QUESTS TOP RIGHT - XP LEVELS HEAL YOU",
                    "ESC THIS MENU",
            };
            float ty = height / 2f - 178;
            for (String s : lines) {
                hud.ui.text(cx - 228, ty, s, 0.9f, 0.93f, 1, 1, sc);
                ty += 12 * sc;
            }
            button(cx, 7, "BACK", in(cx - 110, cy(7), 220, 30), sc);
        } else {
            // settings panel sized to fit all 16 rows + seed + hint + BACK
            panel(cx - 270, panelTop(), 540, panelBottom() - panelTop(), sc);
            Renderer.Rtx r = renderer.rtx;
            float px = cx - 260;
            int row = 0;
            cycleRow(px, row++, "GAME MODE", new String[]{"SURVIVAL", "CREATIVE"}, host.creativeMode() ? 1 : 0,
                    "Survival: hearts + timed mining. Creative: fly + instant break", sc);
            toggleRow(px, row++, "RT SHADOWS", r.shadows, "Ray-traced soft sun shadows (voxel DDA rays)", sc);
            cycleRow(px, row++, "RT GI", new String[]{"OFF", "LOW", "HIGH"}, r.gi, "One-bounce global illumination (indirect light)", sc);
            cycleRow(px, row++, "RENDER SCALE", new String[]{"50%", "67%", "77%", "100%"}, renderScaleIdx(r.renderScale),
                    "Internal resolution, FSR1-upscaled to the window", sc);
            toggleRow(px, row++, "RT DENOISER", r.denoise, "Edge-aware spatial filter smoothing the GI", sc);
            toggleRow(px, row++, "RCAS SHARPEN", r.sharpen, "Contrast-adaptive sharpening after upscale", sc);
            toggleRow(px, row++, "SSR", r.ssr, "Screen-space reflections on water", sc);
            toggleRow(px, row++, "BLOOM", r.bloom, "Glow around emissive/lit surfaces", sc);
            toggleRow(px, row++, "FOG", r.fog, "Distance + underwater fog", sc);
            toggleRow(px, row++, "VIGNETTE", r.vignette, "Subtle screen edge darkening", sc);
            toggleRow(px, row++, "DARK-OUT BLIND", r.darkOut, "Accessibility: blind flash dims instead of a white flash", sc);
            rangeRow(px, row++, "RENDER DISTANCE", String.valueOf(host.radius()), "Chunks generated around you", sc);
            rangeRow(px, row++, "FOV", String.valueOf(r.fov), "Field of view in degrees", sc);
            rangeRow(px, row++, "SENSITIVITY", String.format("%.2fX", r.sensMult), "Mouse look speed", sc);
            rangeRow(px, row++, "EXPOSURE", String.format("%.2f EV", r.exposure), "HDR exposure before tone mapping", sc);
            toggleRow(px, row++, "SMOOTH TERRAIN", host.smooth(), "Surface-Nets smooth terrain (vs blocky)", sc);
            cycleRow(px, row++, "TIME OF DAY", new String[]{"DAWN", "NOON", "DUSK", "NIGHT"}, timeIdx, "Sets the sun position", sc);
            // seed field
            boolean sf = seedFocus;
            hud.ui.rect(px, seedY(), 300, 26, sf ? 0.2f : 0.1f, sf ? 0.3f : 0.12f, sf ? 0.45f : 0.16f, 0.9f);
            hud.ui.text(px + 8, seedY() + 8, "SEED: " + seedInput + (sf ? "_" : ""), 1, 1, 1, 1, sc);
            hud.ui.rect(px + 310, seedY(), 120, 26, 0.16f, 0.4f, 0.2f, 0.95f);
            hud.ui.text(px + 330, seedY() + 8, "APPLY", 1, 1, 1, 1, sc);
            hud.ui.text(px, hintY(), "NUMBER = FIXED SEED  |  EMPTY = RANDOM", 0.75f, 0.8f, 0.9f, 0.85f, sc * 0.85f);
            // BACK below everything - no longer overlapping the seed UI
            float bx = cx - 110, by = backY();
            boolean hover = in(bx, by, 220, 30);
            hud.ui.rect(bx, by, 220, 30, hover ? 0.2f : 0.12f, hover ? 0.35f : 0.14f, hover ? 0.5f : 0.2f, 0.92f);
            hud.ui.textC(cx, by + 9, "BACK", 1, 1, 1, 1, sc);
        }
        hud.ui.end();
    }

    private void panel(float x, float y, float w, float h, float sc) {
        hud.ui.panel(x, y, w, h, 0.05f, 0.06f, 0.1f, 0.85f);
    }

    private void button(float cx, int row, String label, boolean hover, float sc) {
        float x = cx - 110, y = cy(row);
        hud.ui.rect(x, y, 220, 30, hover ? 0.2f : 0.12f, hover ? 0.35f : 0.14f, hover ? 0.5f : 0.2f, 0.92f);
        hud.ui.textC(cx, y + 9, label, 1, 1, 1, 1, sc);
    }

    private void toggleRow(float x, int row, String label, boolean on, String desc, float sc) {
        rowBase(x, row, label, desc, sc);
        float bx = x + 330, by = rowY(row);
        hud.ui.rect(bx, by, 70, 24, on ? 0.15f : 0.35f, on ? 0.5f : 0.16f, on ? 0.25f : 0.2f, 0.95f);
        hud.ui.textC(bx + 35, by + 7, on ? "ON" : "OFF", 1, 1, 1, 1, sc);
    }

    private void cycleRow(float x, int row, String label, String[] vals, int idx, String desc, float sc) {
        rowBase(x, row, label, desc, sc);
        float bx = x + 330, by = rowY(row);
        hud.ui.rect(bx, by, 70, 24, 0.1f, 0.25f, 0.5f, 0.95f);
        hud.ui.textC(bx + 35, by + 7, vals[Math.floorMod(idx, vals.length)], 1, 1, 1, 1, sc);
    }

    private void rangeRow(float x, int row, String label, String val, String desc, float sc) {
        rowBase(x, row, label, desc, sc);
        float bx = x + 330, by = rowY(row);
        // hover feedback so the steppers read as buttons (mx/my updated by mouseMove)
        boolean hoverMinus = in(bx, by, 30, 24);
        boolean hoverPlus = in(bx + 70, by, 30, 24);
        hud.ui.rect(bx, by, 30, 24, hoverMinus ? 0.32f : 0.2f, hoverMinus ? 0.32f : 0.2f, hoverMinus ? 0.38f : 0.25f, 0.95f);
        hud.ui.textC(bx + 15, by + 7, "-", 1, 1, 1, 1, sc);
        hud.ui.rect(bx + 70, by, 30, 24, hoverPlus ? 0.32f : 0.2f, hoverPlus ? 0.32f : 0.2f, hoverPlus ? 0.38f : 0.25f, 0.95f);
        hud.ui.textC(bx + 85, by + 7, "+", 1, 1, 1, 1, sc);
        hud.ui.textC(bx + 50, by + 7, val, 1, 1, 0.8f, 1, sc);
    }

    private void rowBase(float x, int row, String label, String desc, float sc) {
        hud.ui.text(x, rowY(row) + 7, label, 1, 1, 0.95f, 1, sc);
        hud.ui.text(x + 140, rowY(row) + 10, desc, 0.6f, 0.65f, 0.75f, 0.85f, sc * 0.72f);
    }
}
