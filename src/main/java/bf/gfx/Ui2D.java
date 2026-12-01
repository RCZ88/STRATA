package bf.gfx;

import org.lwjgl.opengl.GL45C;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL45C.*;

/** Immediate-mode 2D drawing for HUD, inventory, menus. Layer codes: -1 solid, >=0 atlas, 100000 font glyph. */
public final class Ui2D {
    public static final int LAYER_SOLID = -1;
    public static final int LAYER_FONT = 100000;

    private final Shader shader;
    private final int vao, vbo;
    private final ByteBuffer buf = ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.nativeOrder());
    private int quads;
    private int fontTex, atlasTex;
    private final int[] fontCells = new int[128]; // packed u,v per char
    private int resW, resH;
    private float scale = 2.0f;

    public Ui2D(Shader shader) {
        this.shader = shader;
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 36, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 36, 8);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, 36, 16);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 4, GL_FLOAT, false, 36, 20);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    public void setFont(int tex, int[] cells) { fontTex = tex; fontCells(cells); }
    private void fontCells(int[] c) { System.arraycopy(c, 0, fontCells, 0, Math.min(c.length, fontCells.length)); }
    public void setAtlas(int tex) { atlasTex = tex; }
    public int fontTexture() { return fontTex; }
    public float textScale() { return scale; }
    public void setTextScale(float s) { scale = s; }

    public void begin(int w, int h) {
        resW = w; resH = h;
        quads = 0;
        buf.clear();
        shader.bind();
        shader.set("uRes", (float) w, (float) h);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, fontTex);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D_ARRAY, atlasTex);
        shader.set("uFont", 0);
        shader.set("uAtlas", 1);
        glDisable(GL_DEPTH_TEST);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDisable(GL_CULL_FACE);
        glBindVertexArray(vao);
    }

    private void vert(float x, float y, float u, float v, float layer, float r, float g, float b, float a) {
        buf.putFloat(x).putFloat(y).putFloat(u).putFloat(v).putFloat(layer)
                .putFloat(r).putFloat(g).putFloat(b).putFloat(a);
    }

    public void quadRaw(float x1, float y1, float x2, float y2,
                        float u1, float v1, float u2, float v2, int layer, float r, float g, float b, float a) {
        if (quads * 36 + 36 > buf.capacity()) flush();
        vert(x1, y1, u1, v1, layer, r, g, b, a);
        vert(x2, y1, u2, v1, layer, r, g, b, a);
        vert(x2, y2, u2, v2, layer, r, g, b, a);
        vert(x1, y1, u1, v1, layer, r, g, b, a);
        vert(x2, y2, u2, v2, layer, r, g, b, a);
        vert(x1, y2, u1, v2, layer, r, g, b, a);
        quads += 6;
    }

    public void rect(float x, float y, float w, float h, float r, float g, float b, float a) {
        quadRaw(x, y, x + w, y + h, 0, 0, 1, 1, LAYER_SOLID, r, g, b, a);
    }

    /** Bordered panel: translucent fill + 1px frame. */
    public void panel(float x, float y, float w, float h, float r, float g, float b, float bgA) {
        rect(x, y, w, h, r, g, b, bgA);
        rect(x, y, w, 1, r * 1.6f, g * 1.6f, b * 1.6f, 0.9f);
        rect(x, y + h - 1, w, 1, r * 0.5f, g * 0.5f, b * 0.5f, 0.9f);
        rect(x, y, 1, h, r * 1.4f, g * 1.4f, b * 1.4f, 0.9f);
        rect(x + w - 1, y, 1, h, r * 0.5f, g * 0.5f, b * 0.5f, 0.9f);
    }

    public int textWidth(String s, float scale) {
        return (int) (s.length() * 6 * scale);
    }

    public void text(float x, float y, String s, float r, float g, float b, float a) {
        text(x, y, s, r, g, b, a, scale);
    }

    public void text(float x, float y, String s, float r, float g, float b, float a, float sc) {
        float cx = x;
        for (int i = 0; i < s.length(); i++) {
            char ch = Character.toUpperCase(s.charAt(i));
            if (ch >= 128) ch = '?';
            int cell = fontCells[ch];
            float u0 = (cell & 0xFFFF) / 96f;
            float v0 = ((cell >> 16) & 0xFFFF) / 32f;
            quadRaw(cx, y, cx + 5 * sc, y + 7 * sc, u0, v0, u0 + 5f / 96f, v0 + 7f / 32f, LAYER_FONT, r, g, b, a);
            cx += 6 * sc;
        }
    }

    public void textC(float cx, float y, String s, float r, float g, float b, float a) {
        text(cx - textWidth(s, scale) * 0.5f, y, s, r, g, b, a);
    }

    public void textC(float cx, float y, String s, float r, float g, float b, float a, float sc) {
        text(cx - textWidth(s, sc) * 0.5f, y, s, r, g, b, a, sc);
    }

    /** Solid triangle (3 xy pairs) - chamfer corner cuts. */
    public void triangle(float x0, float y0, float x1, float y1, float x2, float y2,
                         float r, float g, float b, float a) {
        if (quads * 36 + 36 > buf.capacity()) flush();
        vert(x0, y0, 0, 0, LAYER_SOLID, r, g, b, a);
        vert(x1, y1, 0, 0, LAYER_SOLID, r, g, b, a);
        vert(x2, y2, 0, 0, LAYER_SOLID, r, g, b, a);
        quads += 3;
    }

    /** Arbitrary-corner quad (for iso icons). xy/uv are 8-float corner lists: v0,v1,v2,v3. */
    public void quadCorners(float[] xy, float[] uv, int layer, float r, float g, float b, float a) {
        int[] order = {0, 1, 2, 0, 2, 3};
        for (int k : order) {
            vert(xy[k * 2], xy[k * 2 + 1], uv[k * 2], uv[k * 2 + 1], layer, r, g, b, a);
        }
        quads += 6;
    }

    /** Isometric block icon from atlas tiles. */
    public void icon(float x, float y, float s, int topLayer, int sideLayer) {
        int side = sideLayer >= 0 ? sideLayer : topLayer;
        int top = topLayer >= 0 ? topLayer : side;
        if (side < 0 || top < 0) {
            rect(x, y, s, s, 0.8f, 0.2f, 0.2f, 1.0f);
            return;
        }
        float hw = s * 0.5f, q = s * 0.25f, hh = s * 0.5f;
        // top diamond
        quadCorners(
                new float[]{x + hw, y, x + s, y + q, x + hw, y + q * 2, x, y + q},
                new float[]{0.5f, 0.5f, 1.0f, 0.0f, 0.5f, 0.5f, 0.0f, 0.0f},
                top, 1.05f, 1.05f, 1.05f, 1.0f);
        // left face
        quadCorners(
                new float[]{x, y + q, x + hw, y + q * 2, x + hw, y + q * 2 + hh, x, y + q + hh},
                new float[]{0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.0f},
                side, 0.74f, 0.74f, 0.74f, 1.0f);
        // right face
        quadCorners(
                new float[]{x + hw, y + q * 2, x + s, y + q, x + s, y + q + hh, x + hw, y + q * 2 + hh},
                new float[]{0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f},
                side, 0.52f, 0.52f, 0.52f, 1.0f);
    }

    /** Flat sprite icon (tools etc.): single atlas tile drawn edge to edge. */
    public void iconFlat(float x, float y, float s, int layer) {
        if (layer < 0) { rect(x, y, s, s, 0.8f, 0.2f, 0.2f, 1.0f); return; }
        quadRaw(x, y, x + s, y + s, 0, 0, 1, 1, layer, 1f, 1f, 1f, 1f);
    }

    // ------------------------------------------------------------------ STRATA industrial design system (Stage D1)
    // The shared visual language for every menu/screen: poured-concrete plates
    // with chamfered corners, brass hairline frames, amber VOLTAGE rails on
    // selection, hazard-enamel warning trims and oscilloscope-screen panels.
    // Palette mirrors the DesignBridge HEX_PALETTE the world itself uses
    // (#22252a soot steel, #c79a4b brass, #ffb830 voltage, #e8a020 hazard,
    // #eae6df spire ceramic, #32e6ff optic cyan).

    /** Soot-steel panel background (0x22252a family). */
    public static final float[] SOOT = {0.055f, 0.060f, 0.075f};
    /** Poured-concrete mid tone. */
    public static final float[] CONCRETE = {0.30f, 0.31f, 0.33f};
    /** Brushed brass accent (0xc79a4b). */
    public static final float[] BRASS = {0.78f, 0.60f, 0.29f};
    /** Voltage amber (0xffb830) - the selection/energy accent. */
    public static final float[] VOLTAGE = {1.00f, 0.72f, 0.29f};
    /** Hazard enamel (0xe8a020) - warning trims. */
    public static final float[] HAZARD = {0.91f, 0.63f, 0.13f};
    /** Spire ceramic (0xeae6df) - headline text. */
    public static final float[] CERAMIC = {0.92f, 0.90f, 0.87f};
    /** Optic cyan (0x32e6ff) - data/console text. */
    public static final float[] CYAN = {0.20f, 0.90f, 1.00f};

    /** An industrial PLATE: dark fill, chamfered corners (cut = corner cut in
     *  px), a top-left brass hairline highlight and a bottom-right shadow.
     *  The chamfer reads as cast/machined metal, not a rounded web card. */
    public void plate(float x, float y, float w, float h, float cut) {
        float[] c = SOOT;
        float a = 0.94f;
        // central band + two side rects (the hexagonal silhouette)
        rect(x + cut, y, w - cut * 2, h, c[0], c[1], c[2], a);
        rect(x, y + cut, cut, h - cut * 2, c[0], c[1], c[2], a);
        rect(x + w - cut, y + cut, cut, h - cut * 2, c[0], c[1], c[2], a);
        // the four corner cuts (right triangles)
        triangle(x, y + cut, x + cut, y, x + cut, y + cut, c[0], c[1], c[2], a);
        triangle(x + w - cut, y, x + w, y + cut, x + w - cut, y + cut, c[0], c[1], c[2], a);
        triangle(x, y + h - cut, x + cut, y + h - cut, x + cut, y + h, c[0], c[1], c[2], a);
        triangle(x + w - cut, y + h - cut, x + w, y + h - cut, x + w - cut, y + h, c[0], c[1], c[2], a);
        // machined edge: top-left hairline light + bottom-right shadow
        rect(x + cut, y, w - cut * 2, 1, c[0] * 3.2f + 0.12f, c[1] * 3.2f + 0.12f, c[2] * 3.2f + 0.13f, 0.85f);
        rect(x, y + cut, 1, h - cut * 2, c[0] * 2.4f + 0.08f, c[1] * 2.4f + 0.08f, c[2] * 2.4f + 0.09f, 0.8f);
        rect(x + cut, y + h - 1, w - cut * 2, 1, 0f, 0f, 0f, 0.6f);
        rect(x + w - 1, y + cut, 1, h - cut * 2, 0f, 0f, 0f, 0.5f);
    }

    /** A screen/console panel: near-black glass with a cyan scanline field -
     *  every readout (stat cards, telemetry, the console log) uses this. */
    public void screenPanel(float x, float y, float w, float h) {
        rect(x, y, w, h, 0.012f, 0.02f, 0.032f, 0.93f);
        // scanlines every 4px
        for (float ly = y + 3; ly < y + h - 2; ly += 4)
            rect(x + 2, ly, w - 4, 1, 0.06f, 0.10f, 0.13f, 0.55f);
        // brass bezel
        rect(x, y, w, 1, BRASS[0] * 0.5f, BRASS[1] * 0.5f, BRASS[2] * 0.5f, 0.8f);
        rect(x, y + h - 1, w, 1, BRASS[0] * 0.3f, BRASS[1] * 0.3f, BRASS[2] * 0.3f, 0.7f);
        rect(x, y, 1, h, BRASS[0] * 0.4f, BRASS[1] * 0.4f, BRASS[2] * 0.4f, 0.75f);
        rect(x + w - 1, y, 1, h, BRASS[0] * 0.3f, BRASS[1] * 0.3f, BRASS[2] * 0.3f, 0.7f);
    }

    /** The amber VOLTAGE rail: a selection marker strip on the left edge. */
    public void voltageRail(float x, float y, float h) {
        rect(x, y, 3, h, VOLTAGE[0], VOLTAGE[1], VOLTAGE[2], 0.95f);
        rect(x + 3, y, 1, h, VOLTAGE[0] * 0.5f, VOLTAGE[1] * 0.5f, VOLTAGE[2] * 0.5f, 0.55f);
    }

    /** Hazard-enamel diagonal warning stripes (header trims, warnings). */
    public void hazardStripes(float x, float y, float w, float h) {
        rect(x, y, w, h, 0.09f, 0.08f, 0.06f, 0.95f);
        // clipped parallelogram stripes via two triangles each: rising edge
        // h px, flat top h px (the classic hazard-enamel band)
        for (float sx = x - h; sx < x + w; sx += h * 2.4f) {
            float blX = Math.max(sx, x);
            float tlX = Math.min(Math.max(sx + h, x), x + w);
            float trX = Math.min(sx + 2 * h, x + w);
            float brX = Math.max(Math.min(sx + h, x + w), x);
            if (trX <= blX) continue;
            float r = HAZARD[0], g = HAZARD[1], b = HAZARD[2];
            // lower triangle (bl, br, mid) + upper triangle (tl, mid, tr)
            triangle(blX, y + h, brX, y + h, Math.max(blX, Math.min(brX, (blX + brX) / 2)), y, r, g, b, 0.85f);
            triangle(tlX, y, trX, y, Math.max(tlX, Math.min(trX, (tlX + trX) / 2)), y + h, r, g, b, 0.85f);
        }
    }

    /** A machined toggle switch (industrial breaker style). */
    public void toggleSwitch(float x, float y, float w, float h, boolean on) {
        // housing
        rect(x, y, w, h, 0.10f, 0.11f, 0.13f, 0.95f);
        rect(x, y, w, 1, 0.22f, 0.23f, 0.26f, 0.9f);
        rect(x, y + h - 1, w, 1, 0f, 0f, 0f, 0.6f);
        // the lever track + knob
        float knobW = w * 0.52f;
        rect(x + 2, y + 2, w - 4, h - 4, 0.045f, 0.05f, 0.065f, 1f);
        if (on) {
            rect(x + 2, y + 2, w - 4, h - 4, VOLTAGE[0] * 0.16f, VOLTAGE[1] * 0.16f, VOLTAGE[2] * 0.16f, 0.75f);
            rect(x + w - knobW - 2, y + 2, knobW, h - 4, VOLTAGE[0], VOLTAGE[1], VOLTAGE[2], 0.95f);
            rect(x + w - knobW - 2, y + 2, knobW, 1, 1f, 0.85f, 0.5f, 1f);
        } else {
            rect(x + 2, y + 2, knobW, h - 4, 0.34f, 0.35f, 0.38f, 0.9f);
        }
    }

    /** A value meter bar (range rows): soot track + amber fill + brass endcaps. */
    public void meter(float x, float y, float w, float h, float frac, float[] fill) {
        rect(x, y, w, h, 0.07f, 0.075f, 0.09f, 0.95f);
        rect(x, y, w, 1, 0.16f, 0.17f, 0.19f, 0.85f);
        float fw = Math.max(0f, Math.min(1f, frac)) * (w - 2);
        if (fw > 0) rect(x + 1, y + 1, fw, h - 2, fill[0], fill[1], fill[2], 0.92f);
        // brass endcaps
        rect(x, y, 1, h, BRASS[0] * 0.5f, BRASS[1] * 0.5f, BRASS[2] * 0.5f, 0.8f);
        rect(x + w - 1, y, 1, h, BRASS[0] * 0.5f, BRASS[1] * 0.5f, BRASS[2] * 0.5f, 0.8f);
    }

    /** A hazard-tick notched meter (the night-debt readout style). */
    public void hazardTicks(float x, float y, float w, float h, int ticks, float[] lit, int litCount) {
        float tw = (w - (ticks - 1) * 2) / ticks;
        for (int i = 0; i < ticks; i++) {
            float tx = x + i * (tw + 2);
            boolean on = i < litCount;
            rect(tx, y, tw, h, on ? lit[0] : 0.13f, on ? lit[1] : 0.13f, on ? lit[2] : 0.14f, on ? 0.95f : 0.8f);
        }
    }

    public void flush() {
        if (quads == 0) return;
        buf.flip();
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, buf, GL_STREAM_DRAW);
        glDrawArrays(GL_TRIANGLES, 0, quads);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        quads = 0;
        buf.clear();
    }

    public void end() {
        flush();
        glBindVertexArray(0);
        glDisable(GL_BLEND);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
    }
}
