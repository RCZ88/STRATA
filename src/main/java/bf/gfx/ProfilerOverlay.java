package bf.gfx;

import bf.debug.PerfTrace;
import bf.debug.StallWatchdog;

import java.util.ArrayList;
import java.util.List;

/**
 * PART 1 (Stage E lag investigation): the F3/F4 in-game profiler graphs, drawn
 * with the existing immediate-mode 2D quad renderer ({@link Ui2D}) - no new GL
 * objects, one extra translucent panel per graph.
 *
 *  - F3 (text debug overlay) additionally shows graph 1: the last 180 frames
 *    as a STACKED frame-time chart with 16.6 / 33.3 / 50 ms reference lines
 *    (green / yellow / red), smooth auto-scaling once the window max exceeds
 *    60 ms, per-phase coloring, and watchdog-flagged frames marked red with
 *    the name of the phase that dominated them.
 *  - F4 cycles the pages: GPU / SYSTEM / ALL. GPU graph uses the Renderer's
 *    existing GL_TIME_ELAPSED double-buffered query ring (values are always
 *    one-to-two frames old; no glFinish, no pipeline stalls) and shows GPU
 *    Busy% = gpuTotalMs / frameMs * 100, VRAM via NVX/ATI (or N/A), draw
 *    calls + triangle count. SYSTEM graph shows rolling Heap% and process
 *    CPU% lines with GC marks and the mesher/upload/dirty queue depths, plus
 *    the watchdog stall counters; the footer always names the log file
 *    (logs/latest_perf.log).
 *
 * Headless: never constructed unless Hud.render runs (real GL only).
 */
public final class ProfilerOverlay {

    /** F4 page: 0 = off, 1 = GPU, 2 = SYSTEM, 3 = ALL. */
    public int page;
    /** Set by Main when the PerfLogger is live so the footer can name the file. */
    public boolean logLive = true;

    public static final int PAGE_OFF = 0, PAGE_GPU = 1, PAGE_SYS = 2, PAGE_ALL = 3;
    public static final String[] PAGE_NAMES = {"OFF", "GPU", "SYSTEM", "ALL"};

    private static final int RING = PerfTrace.RING;

    // graph geometry (px, before sc)
    private static final float GW = 368f;
    private static final float G1_H = 150f, G2_H = 130f, G3_H = 130f, GAP = 10f;

    // colors
    private static final float[] C_TICK = {0.20f, 0.55f, 0.95f};     // sim tick - blue
    private static final float[] C_GEN = {0.98f, 0.56f, 0.10f};      // chunk gen + light - orange
    private static final float[] C_MESH = {0.72f, 0.40f, 0.95f};      // mesh upload - purple
    private static final float[] C_SAVE = {0.95f, 0.22f, 0.28f};      // save + I/O - red
    private static final float[] C_REND = {0.25f, 0.85f, 0.45f};      // render + gpu wait - green
    private static final float[] C_OTH = {0.92f, 0.82f, 0.30f};       // other + GC - yellow
    private static final float[] C_REF_OK = {0.30f, 0.85f, 0.40f};
    private static final float[] C_REF_WARN = {0.95f, 0.75f, 0.25f};
    private static final float[] C_REF_BAD = {0.95f, 0.30f, 0.30f};
    private static final float[] C_WHITE = {0.95f, 0.97f, 1.0f};
    private static final float[] C_DIM = {0.5f, 0.55f, 0.62f};
    private static final float[] C_PANEL = {0.039f, 0.055f, 0.086f};

    // smoothed y-max for the auto-scale (spec: >60ms frames grow the scale)
    private float frameScaleMs = 50f, gpuScaleMs = 40f;

    private final List<PerfTrace.Stats> frames = new ArrayList<>(RING);
    /** Injected per-frame by the Hud (stall counters for the SYSTEM graph). */
    public StallWatchdog watchdog;

    public ProfilerOverlay() { }

    /** Called from Hud.render inside its Ui2D begin/end block. */
    public void draw(Ui2D ui, int width, int height, boolean f3on, Renderer rt) {
        boolean g1 = f3on;
        boolean g2 = page == PAGE_GPU || page == PAGE_ALL;
        boolean g3 = page == PAGE_SYS || page == PAGE_ALL;
        if (!g1 && !g2 && !g3) return;

        frames.clear();
        PerfTrace.I.snapshot(RING, frames);
        if (frames.isEmpty()) return;

        float sc = Math.max(1.0f, height / 720f);
        float x = width - GW * sc - 8 * sc;
        float y = 8 * sc;
        if (g1) { drawFrameTimeGraph(ui, x, y, sc); y += (G1_H + GAP) * sc; }
        if (g2) { drawGpuGraph(ui, x, y, sc, rt); y += (G2_H + GAP) * sc; }
        if (g3) { drawSystemGraph(ui, x, y, sc, rt); }
    }

    // ------------------------------------------------------------------ graph 1: stacked frame time

    private void drawFrameTimeGraph(Ui2D ui, float x, float y, float sc) {
        float w = GW * sc, h = G1_H * sc;
        panel(ui, x, y, w, h);

        // smooth auto-scale: 50ms window normally; grows once the smoothed max > 60ms
        float maxMs = 0;
        for (PerfTrace.Stats s : frames) maxMs = Math.max(maxMs, s.frameMs);
        frameScaleMs = frameScaleMs * 0.92f + Math.max(50f, maxMs) * 0.08f;
        float scaleMs = Math.max(50f, frameScaleMs * 1.08f);

        float gx = x + 4 * sc, gy = y + 16 * sc, gw = w - 8 * sc, gh = h - 22 * sc;
        float colW = gw / RING;
        for (int i = 0; i < frames.size(); i++) {
            PerfTrace.Stats s = frames.get(i);
            float px = gx + i * colW;
            float px2 = px + Math.max(1f, colW * 0.9f);
            if (px2 > gx + gw) px2 = gx + gw;
            stack(ui, s, px, gy, px2, gy + gh, scaleMs, s.hitch);
        }
        // reference lines: 16.6 green, 33.3 yellow, 50 red (only when in view)
        refLine(ui, gx, gy, gw, gh, 16.6f, scaleMs, C_REF_OK, "60FPS");
        refLine(ui, gx, gy, gw, gh, 33.3f, scaleMs, C_REF_WARN, "30FPS");
        refLine(ui, gx, gy, gw, gh, 50.0f, scaleMs, C_REF_BAD, "20FPS");

        ui.text(x + 8 * sc, y + 3 * sc, "FRAME TIME " + (int) scaleMs + "MS SCALE", 0.85f, 0.88f, 0.95f, 0.95f, 0.75f * sc);
        legend(ui, x + 8 * sc, y + h - 9 * sc, sc,
                new float[][]{C_TICK, C_GEN, C_MESH, C_SAVE, C_REND, C_OTH},
                new String[]{"TICK", "GEN+LIGHT", "MESHUP", "SAVE", "RENDER", "OTHER"});
    }

    private void stack(Ui2D ui, PerfTrace.Stats s, float x1, float yTop, float x2, float yBottom, float scaleMs, boolean hitch) {
        float pxPerMs = (yBottom - yTop) / scaleMs;
        float[] segs = {
                s.tickMs, s.chunkGenMs + s.lightMs, s.meshSnapMs + s.uploadMs,
                s.saveMs, s.renderMs + s.swapMs + s.shaderMs,
                s.pollMs + Math.max(0, s.frameMs - (s.tickMs + s.chunkGenMs + s.lightMs
                        + s.meshSnapMs + s.uploadMs + s.saveMs + s.renderMs + s.swapMs + s.shaderMs))
        };
        float[][] cols = {C_TICK, C_GEN, C_MESH, C_SAVE, C_REND, C_OTH};
        float cy = yBottom;
        for (int k = 0; k < segs.length; k++) {
            float sh = segs[k] * pxPerMs;
            if (sh > 0 && cy - sh >= yTop - 0.5f) {
                float y1 = Math.max(yTop, cy - sh);
                ui.rect(x1, y1, x2 - x1, cy - y1, cols[k][0], cols[k][1], cols[k][2], 0.78f);
                cy = y1;
            }
            if (cy <= yTop) break;
        }
        if (hitch) {   // watchdog spike: red marker through the full column
            ui.rect(x1, yTop, Math.max(1f, x2 - x1) * 0.5f, yBottom - yTop, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.5f);
        }
    }

    // ------------------------------------------------------------------ graph 2: GPU passes

    private void drawGpuGraph(Ui2D ui, float x, float y, float sc, Renderer rt) {
        float w = GW * sc, h = G2_H * sc;
        panel(ui, x, y, w, h);
        float maxMs = 0;
        for (PerfTrace.Stats s : frames) maxMs = Math.max(maxMs, s.gpuTotalMs);
        gpuScaleMs = gpuScaleMs * 0.92f + Math.max(16.7f, maxMs) * 0.08f;
        float scaleMs = Math.max(16.7f, gpuScaleMs * 1.08f);

        float gx = x + 4 * sc, gy = y + 16 * sc, gw = w - 8 * sc, gh = h - 24 * sc;
        float colW = gw / RING;
        for (int i = 0; i < frames.size(); i++) {
            PerfTrace.Stats s = frames.get(i);
            float px = gx + i * colW;
            float px2 = Math.min(px + Math.max(1f, colW * 0.9f), gx + gw);
            float pxPerMs = gh / scaleMs;
            float cy = gy + gh;
            // stacked: post (bottom), water, terrain, sky
            float[] segs = {s.gpuPostMs, s.gpuWaterMs, s.gpuTerrainMs, s.gpuSkyMs};
            float[][] cols = {{0.55f, 0.35f, 0.95f}, {0.25f, 0.60f, 0.95f}, {0.20f, 0.50f, 0.35f}, {0.60f, 0.75f, 0.95f}};
            for (int k = 0; k < segs.length; k++) {
                float sh = segs[k] * pxPerMs;
                if (sh > 0) {
                    float y1 = Math.max(gy, cy - sh);
                    ui.rect(px, y1, px2 - px, cy - y1, cols[k][0], cols[k][1], cols[k][2], 0.8f);
                    cy = y1;
                }
            }
            if (s.hitch) ui.rect(px, gy, Math.max(1f, px2 - px) * 0.5f, gh, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.5f);
        }
        refLine(ui, gx, gy, gw, gh, 16.6f, scaleMs, C_REF_OK, "60HZ");
        refLine(ui, gx, gy, gw, gh, 33.3f, scaleMs, C_REF_WARN, "30HZ");

        PerfTrace.Stats last = frames.get(frames.size() - 1);
        float busy = last.frameMs > 0.01f ? Math.min(999f, last.gpuTotalMs / last.frameMs * 100f) : 0;
        String vram = rt.vramTotalMb > 0 ? rt.vramUsedMb + "/" + rt.vramTotalMb + "MB" : "N/A";
        ui.text(x + 8 * sc, y + 3 * sc, "GPU PASSES  SCALE " + (int) scaleMs + "MS", 0.85f, 0.88f, 0.95f, 0.95f, 0.75f * sc);
        ui.text(x + 8 * sc, y + h - 9 * sc, String.format(java.util.Locale.ROOT,
                        "BUSY %d%%   VRAM %s   DRAWS %d   TRIS %d",
                        (int) busy, vram, last.drawCalls, last.tris),
                0.8f, 0.85f, 0.92f, 0.95f, 0.75f * sc);
    }

    // ------------------------------------------------------------------ graph 3: heap / CPU / queues

    private void drawSystemGraph(Ui2D ui, float x, float y, float sc, Renderer rt) {
        float w = GW * sc, h = G3_H * sc;
        panel(ui, x, y, w, h);
        float gx = x + 4 * sc, gy = y + 16 * sc, gw = w - 8 * sc, gh = h - 24 * sc;
        int n = frames.size();

        // grid: 50% / 100%
        ui.rect(gx, gy + gh * 0.5f, gw, 1, C_DIM[0], C_DIM[1], C_DIM[2], 0.35f);
        ui.rect(gx, gy, gw, 1, C_DIM[0], C_DIM[1], C_DIM[2], 0.5f);

        float colW = gw / Math.max(1, n - 1);
        for (int i = 0; i < n; i++) {
            PerfTrace.Stats s = frames.get(i);
            float px = gx + i * colW;
            if (i > 0) {
                PerfTrace.Stats p = frames.get(i - 1);
                // heap % line (cyan)
                line(ui, px - colW, yOf(p.heapUsedMb, p.heapMaxMb, gy, gh), px, yOf(s.heapUsedMb, s.heapMaxMb, gy, gh),
                        0.30f, 0.85f, 0.92f);
                // cpu % line (amber) when available
                if (p.cpuPct >= 0 && s.cpuPct >= 0)
                    line(ui, px - colW, yOf((int) p.cpuPct, 100, gy, gh), px, yOf((int) s.cpuPct, 100, gy, gh),
                            0.95f, 0.70f, 0.25f);
            }
            if (s.gcCount > 0 || s.hitch) {   // GC / stall marks: short top ticks,
                // not full-height bars (full-height bars buried the rolling lines)
                ui.rect(px, gy, Math.max(1f, colW * 0.4f), 4f * sc, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.85f);
                ui.rect(px, gy + gh - 2f * sc, Math.max(1f, colW * 0.4f), 2f * sc, C_REF_BAD[0], C_REF_BAD[1], C_REF_BAD[2], 0.6f);
            }
        }
        PerfTrace.Stats last = frames.get(n - 1);
        String q = "MESHERQ " + last.mesherQ + "  UPLOADQ " + last.uploadQ
                + "  DIRTY " + last.dirtyChunks + "  LOADED " + last.loadedChunks;
        if (watchdog != null)
            q += "  STALLS " + (watchdog.hitches() + watchdog.freezes())
                    + " (H" + watchdog.hitches() + "/F" + watchdog.freezes() + ")";
        ui.text(x + 8 * sc, y + 3 * sc, "HEAP % + CPU %", 0.85f, 0.88f, 0.95f, 0.95f, 0.75f * sc);
        ui.text(x + 8 * sc, y + h - 18 * sc, q.toUpperCase(), 0.8f, 0.85f, 0.92f, 0.95f, 0.75f * sc);
        ui.text(x + 8 * sc, y + h - 9 * sc,
                logLive ? "LOG: LOGS/LATEST_PERF.LOG" : "LOG: OFF",
                C_DIM[0], C_DIM[1], C_DIM[2], 0.95f, 0.75f * sc);
    }

    private float yOf(int used, int max, float gy, float gh) {
        float pct = max > 0 ? Math.clamp(used / (float) max, 0f, 1f) : 0;
        return gy + gh * (1f - pct);
    }

    // ------------------------------------------------------------------ primitives

    private void panel(Ui2D ui, float x, float y, float w, float h) {
        ui.rect(x, y, w, h, C_PANEL[0], C_PANEL[1], C_PANEL[2], 0.66f);
        ui.rect(x, y, w, 1, 0.55f, 0.60f, 0.68f, 0.85f);
        ui.rect(x, y + h - 1, w, 1, 0.3f, 0.33f, 0.38f, 0.7f);
    }

    private void refLine(Ui2D ui, float gx, float gy, float gw, float gh, float ms, float scaleMs,
                         float[] col, String label) {
        if (ms > scaleMs) return;
        float yy = gy + gh * (1f - ms / scaleMs);
        ui.rect(gx, yy, gw, 1, col[0], col[1], col[2], 0.55f);
        ui.text(gx + gw - ui.textWidth(label, 0.6f) - 2, yy - 6 * 0.6f - 1, label, col[0], col[1], col[2], 0.85f, 0.6f);
    }

    private void legend(Ui2D ui, float x, float y, float sc, float[][] cols, String[] names) {
        float cx = x;
        float sz = 4 * sc;
        for (int i = 0; i < names.length; i++) {
            ui.rect(cx, y, sz, sz, cols[i][0], cols[i][1], cols[i][2], 0.9f);
            ui.text(cx + sz + 3, y - 1.5f, names[i], C_WHITE[0], C_WHITE[1], C_WHITE[2], 0.7f, 0.62f * sc);
            cx += sz + ui.textWidth(names[i], 0.62f * sc) + 12;
        }
    }

    /** 1px line as a thin quad. */
    private static void line(Ui2D ui, float x1, float y1, float x2, float y2, float r, float g, float b) {
        float len = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        if (len < 0.5f) { ui.rect(x1, y1, 1, 1, r, g, b, 0.9f); return; }
        float t = 1f;   // thickness
        if (Math.abs(x2 - x1) >= Math.abs(y2 - y1))
            ui.rect(Math.min(x1, x2), Math.min(y1, y2), Math.max(1f, Math.abs(x2 - x1)), t, r, g, b, 0.9f);
        else
            ui.rect(Math.min(x1, x2), Math.min(y1, y2), t, Math.max(1f, Math.abs(y2 - y1)), r, g, b, 0.9f);
    }
}
