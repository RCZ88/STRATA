package bf.ui.a7;

import bf.gfx.Ui2D;

/**
 * Zero-alloc consumer: rasterizes the HudCommandRing through the engine's
 * Ui2D batcher. Coordinates in the ring are normalized (0..1); positions map
 * per-axis to the screen (x*width, y*height) while radii/strokes use a
 * uniform scale min(width,height) so circles stay round.
 *
 * <p>Every command in the ring is LAYER_L0_HUD by construction (see
 * HudCommandRing.reserve), so one linear pass in push order is the authored
 * z-order. Unknown opcodes are skipped silently (defensive).
 *
 * <p>Law 7 note: render() allocates NOTHING per call after the first frames.
 * The ONLY lazily allocated structure is the 128-entry {@link #CHAR_CACHE}
 * for CMD_TABULAR_CHAR (filled on first sight of each ascii code, immortal
 * afterwards); every other path is pure primitive math feeding Ui2D's
 * pre-allocated vertex ByteBuffer. No arrays, no boxing, no concatenation.
 */
public final class HudRingUi2D {

    /** Singleton utility — Hud holds this and calls it just before ui.end(). */
    public static final HudRingUi2D INSTANCE = new HudRingUi2D();

    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float INV_255 = 1.0F / 255.0F;

    /** CMD_CIRCLE_FILL triangle-fan segment count. */
    private static final int CIRCLE_FILL_SEGMENTS = 16;
    /** CMD_CIRCLE_STROKE / CMD_RIPPLE_RING quad segment count. */
    private static final int CIRCLE_STROKE_SEGMENTS = 24;
    /** CMD_DROPLET ellipse fan segment count. */
    private static final int DROPLET_SEGMENTS = 10;
    /** CMD_ARC_STROKE target angular step (~15 deg) for the segment count. */
    private static final float ARC_STEP_RAD = 0.26F;

    /**
     * CMD_TABULAR_CHAR string cache: 128 lazily-created single-char Strings
     * (the push side masks ascii with 0x7F, so 128 covers every code). This
     * is the ONLY lazily-allocated structure in this class - zero allocation
     * after warmup.
     */
    private static final String[] CHAR_CACHE = new String[128];

    // Scratch decode channels for the current command's 0xAARRGGBB color.
    // Static fields are safe: render() runs once per frame on the render
    // thread from a single caller (Hud.render) - no re-entrancy exists.
    private static float colR;
    private static float colG;
    private static float colB;
    private static float colA;

    private HudRingUi2D() {
    }

    /** Rasterizes the whole ring in push order through the Ui2D batcher. */
    public void render(Ui2D ui, HudCommandRing ring, int screenWidth, int screenHeight) {
        if (ui == null || ring == null) {
            return;
        }
        final float w = (float) screenWidth;
        final float h = (float) screenHeight;
        if (w <= 0.0F || h <= 0.0F || ring.count <= 0) {
            return;
        }
        final float minDim = Math.min(w, h);

        for (int i = 0; i < ring.count; i++) {
            decode(ring.argb[i]);
            switch (ring.opcode[i]) {
                case HudCommandRing.CMD_LINE: {
                    // f0..f3 endpoints (per-axis), f4 stroke (uniform scale).
                    quadBetween(ui,
                            ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * w, ring.f3[i] * h,
                            ring.f4[i] * minDim,
                            colR, colG, colB, colA);
                    break;
                }
                case HudCommandRing.CMD_RECT_FILL: {
                    // Normalized w/h map per-axis (w -> width, h -> height).
                    ui.rect(ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * w, ring.f3[i] * h,
                            colR, colG, colB, colA);
                    break;
                }
                case HudCommandRing.CMD_TRI_FILL: {
                    ui.triangle(ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * w, ring.f3[i] * h,
                            ring.f4[i] * w, ring.f5[i] * h,
                            colR, colG, colB, colA);
                    break;
                }
                case HudCommandRing.CMD_CIRCLE_FILL: {
                    circleFill(ui, ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * minDim);
                    break;
                }
                case HudCommandRing.CMD_CIRCLE_STROKE: {
                    // Full circle = a closed arc swept over 2*PI, 24 quads.
                    arcStroke(ui, ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * minDim, 0.0F, TWO_PI,
                            ring.f3[i] * minDim, CIRCLE_STROKE_SEGMENTS);
                    break;
                }
                case HudCommandRing.CMD_ARC_STROKE: {
                    float sweep = ring.f4[i];
                    int segs = (int) Math.ceil(Math.abs(sweep) / ARC_STEP_RAD);
                    if (segs < 6) {
                        segs = 6;
                    }
                    arcStroke(ui, ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * minDim, ring.f3[i], sweep,
                            ring.f5[i] * minDim, segs);
                    break;
                }
                case HudCommandRing.CMD_VIGNETTE_FRAME: {
                    vignetteFrame(ui, w, h, minDim, ring.f0[i], ring.f1[i], ring.f2[i]);
                    break;
                }
                case HudCommandRing.CMD_DROPLET: {
                    droplet(ui, ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * minDim, ring.f3[i] * minDim);
                    break;
                }
                case HudCommandRing.CMD_RIPPLE_RING: {
                    // Like a circle stroke, with alpha scaled by f4.
                    arcStroke(ui, ring.f0[i] * w, ring.f1[i] * h,
                            ring.f2[i] * minDim, 0.0F, TWO_PI,
                            ring.f3[i] * minDim, CIRCLE_STROKE_SEGMENTS,
                            colR, colG, colB, colA * ring.f4[i]);
                    break;
                }
                case HudCommandRing.CMD_TABULAR_CHAR: {
                    tabularChar(ui, ring, i, w, h);
                    break;
                }
                case HudCommandRing.CMD_STATIC_LABEL: {
                    staticLabel(ui, ring, i, w, h);
                    break;
                }
                default:
                    // Unknown opcode: skip silently (defensive).
                    break;
            }
        }
    }

    /** 0xAARRGGBB -> the colR/colG/colB/colA scratch channels (0..1 floats). */
    private static void decode(int argb) {
        colA = (float) ((argb >>> 24) & 0xFF) * INV_255;
        colR = (float) ((argb >>> 16) & 0xFF) * INV_255;
        colG = (float) ((argb >>> 8) & 0xFF) * INV_255;
        colB = (float) (argb & 0xFF) * INV_255;
    }

    /**
     * A thin rectangle of the given thickness centered on the segment
     * (x0,y0)-(x1,y1), emitted as two triangles with a perpendicular
     * offset - handles arbitrary diagonals, no vertex arrays.
     */
    public static void quadBetween(Ui2D ui, float x0, float y0, float x1, float y1,
                                   float thickness, float r, float g, float b, float a) {
        if (a <= 0.0F) {
            return;
        }
        float dx = x1 - x0;
        float dy = y1 - y0;
        float lenSq = dx * dx + dy * dy;
        if (lenSq < 1.0E-12F || thickness <= 0.0F) {
            return; // degenerate segment - nothing to rasterize
        }
        float invLen = 1.0F / (float) Math.sqrt(lenSq);
        float half = thickness * 0.5F;
        if (half < 0.25F) {
            half = 0.25F; // keep sub-pixel strokes faintly visible
        }
        float nx = -dy * invLen * half;
        float ny = dx * invLen * half;
        ui.triangle(x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, r, g, b, a);
        ui.triangle(x0 + nx, y0 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny, r, g, b, a);
    }

    /** CMD_CIRCLE_FILL: 16-segment triangle fan (center, p_i, p_i+1). */
    private static void circleFill(Ui2D ui, float cx, float cy, float radius) {
        if (radius <= 0.0F || colA <= 0.0F) {
            return;
        }
        float step = TWO_PI / CIRCLE_FILL_SEGMENTS;
        float ax = cx;              // angle 0 -> top of the circle
        float ay = cy - radius;
        for (int k = 1; k <= CIRCLE_FILL_SEGMENTS; k++) {
            float ang = step * k;
            float bx = cx + (float) Math.sin(ang) * radius;
            float by = cy - (float) Math.cos(ang) * radius;
            ui.triangle(cx, cy, ax, ay, bx, by, colR, colG, colB, colA);
            ax = bx;
            ay = by;
        }
    }

    /**
     * Shared stroke rasterizer for CMD_CIRCLE_STROKE / CMD_RIPPLE_RING /
     * CMD_ARC_STROKE: `segments` short quadBetween links along the arc from
     * startRad to startRad+sweepRad (polar convention: 0 = top, +PI/2 =
     * right). A 2*PI sweep closes the ring on itself.
     */
    private static void arcStroke(Ui2D ui, float cx, float cy, float radius,
                                 float startRad, float sweepRad, float thickness, int segments) {
        arcStroke(ui, cx, cy, radius, startRad, sweepRad, thickness, segments,
                colR, colG, colB, colA);
    }

    private static void arcStroke(Ui2D ui, float cx, float cy, float radius,
                                 float startRad, float sweepRad, float thickness, int segments,
                                 float r, float g, float b, float a) {
        if (radius <= 0.0F || thickness <= 0.0F || a <= 0.0F || segments < 1) {
            return;
        }
        if (sweepRad == 0.0F) {
            return; // zero sweep: every sample point collapses to the start
        }
        float step = sweepRad / segments;
        float ax = cx + (float) Math.sin(startRad) * radius;
        float ay = cy - (float) Math.cos(startRad) * radius;
        for (int k = 1; k <= segments; k++) {
            float ang = startRad + step * k;
            float bx = cx + (float) Math.sin(ang) * radius;
            float by = cy - (float) Math.cos(ang) * radius;
            quadBetween(ui, ax, ay, bx, by, thickness, r, g, b, a);
            ax = bx;
            ay = by;
        }
    }

    /**
     * CMD_VIGNETTE_FRAME approximation: 4 translucent solid edge rects
     * (top/bottom/left/right) of thickness edgeWidth*minDim, whose inner
     * boundary sits (1 - innerPad)*minDim from each screen edge - the
     * controller's push values make innerPad+edgeWidth ~= 1.0, so the
     * pressure bezel floats slightly in from the edge while heartbeat /
     * breath-fog flush to it. Corners overlap (double-blend) - acceptable
     * for a subtle veil. NOTE: the A7 greyscale tests cover the RING
     * SEMANTICS (pushVignetteFrame fields), not this GL rasterization.
     */
    private static void vignetteFrame(Ui2D ui, float w, float h, float minDim,
                                      float intensity01, float innerPad, float edgeWidth) {
        float thickness = edgeWidth * minDim;
        if (thickness <= 0.0F || colA <= 0.0F) {
            return;
        }
        float inset = (1.0F - innerPad) * minDim;
        if (inset < 0.0F) {
            inset = 0.0F;
        }
        float a = colA * (0.35F + 0.65F * intensity01);
        if (a <= 0.0F) {
            return;
        }
        ui.rect(0.0F, inset - thickness, w, thickness, colR, colG, colB, a);   // top
        ui.rect(0.0F, h - inset, w, thickness, colR, colG, colB, a);            // bottom
        ui.rect(inset - thickness, 0.0F, thickness, h, colR, colG, colB, a);    // left
        ui.rect(w - inset, 0.0F, thickness, h, colR, colG, colB, a);           // right
    }

    /** CMD_DROPLET: 10-segment triangle-fan ellipse (radii use uniform scale). */
    private static void droplet(Ui2D ui, float cx, float cy, float rx, float ry) {
        if (rx <= 0.0F || ry <= 0.0F || colA <= 0.0F) {
            return;
        }
        float step = TWO_PI / DROPLET_SEGMENTS;
        float ax = cx;              // angle 0 -> top of the ellipse
        float ay = cy - ry;
        for (int k = 1; k <= DROPLET_SEGMENTS; k++) {
            float ang = step * k;
            float bx = cx + (float) Math.sin(ang) * rx;
            float by = cy - (float) Math.cos(ang) * ry;
            ui.triangle(cx, cy, ax, ay, bx, by, colR, colG, colB, colA);
            ax = bx;
            ay = by;
        }
    }

    /**
     * CMD_TABULAR_CHAR: one glyph from the 128-entry cache, centered on the
     * cell center (f0,f1) using the font's own 5x7 metrics at Ui2D's current
     * text scale. f2 (cellW) / f3 (cellH) are the controller's fixed-advance
     * layout hints - already baked into cx by the tabular emitter - so the
     * rasterizer only needs the glyph box. Color alpha is used as-is.
     */
    private static void tabularChar(Ui2D ui, HudCommandRing ring, int i, float w, float h) {
        int ch = ring.auxInt[i] & 0x7F;
        String s = CHAR_CACHE[ch];
        if (s == null) {
            s = String.valueOf((char) ch);
            CHAR_CACHE[ch] = s;
        }
        float scale = ui.textScale();
        ui.text(ring.f0[i] * w - 2.5F * scale, ring.f1[i] * h - 3.5F * scale,
                s, colR, colG, colB, colA);
    }

    /**
     * CMD_STATIC_LABEL: pre-cached constant String via the ui.text SCALE
     * overload. The ring's f2 is a RELATIVE label scale (~0.7..0.9), mapped
     * onto the engine's responsive text law (Hud.render's max(1.6, H/480)
     * base) so labels track the rest of the HUD across resolutions. The
     * label is centered on (f0,f1). labelId is guarded (the push side also
     * clamps - this is the defensive net).
     */
    private static void staticLabel(Ui2D ui, HudCommandRing ring, int i, float w, float h) {
        int labelId = ring.auxInt[i];
        if (labelId < 0 || labelId >= HudCommandRing.STATIC_LABELS.length) {
            return;
        }
        String label = HudCommandRing.STATIC_LABELS[labelId];
        float scale = ring.f2[i] * Math.max(1.6F, h * (1.0F / 480.0F));
        float tw = (float) ui.textWidth(label, scale);
        ui.text(ring.f0[i] * w - tw * 0.5F, ring.f1[i] * h - 3.5F * scale,
                label, colR, colG, colB, colA, scale);
    }
}
