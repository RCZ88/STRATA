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
