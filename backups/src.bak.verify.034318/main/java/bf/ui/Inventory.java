package bf.ui;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.gfx.Buf;
import bf.gfx.Shader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;

/** Creative inventory: categories, live search, scroll, click-to-hotbar, stats panel. */
public final class Inventory {
    public boolean open;
    public boolean suppressNextChar;
    public Shader shader;
    private int vao, vbo, fontTex, atlas;
    private final Buf flat = new Buf(), icons = new Buf(), text = new Buf();
    private final List<String> cats = new ArrayList<>();
    private String cat = "all";
    private String query = "";
    private int scroll, hover = -1;
    private List<BlockRegistry.Def> shown = new ArrayList<>();
    private int cols = 9, cellPx = 46;
    private int gx, gy, gw, gh, rowsVisible;
    private long window;

    public void init(long window, int fontTex, int atlas) {
        this.window = window; this.fontTex = fontTex; this.atlas = atlas;
        shader = new Shader(Shader.HUD_VS, Shader.HUD_FS);
        shader.require("uFont", GL_SAMPLER_2D);
        shader.require("uAtlas", GL_SAMPLER_2D_ARRAY);
        cats.add("all");
        cats.addAll(BlockRegistry.get().categories());
        vao = glGenVertexArrays(); vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, 1 << 20, GL_DYNAMIC_DRAW);
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 36, 0);
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 2, GL_FLOAT, false, 36, 8);
        glEnableVertexAttribArray(2); glVertexAttribPointer(2, 4, GL_FLOAT, false, 36, 16);
        glEnableVertexAttribArray(3); glVertexAttribPointer(3, 1, GL_FLOAT, false, 36, 32);
        glBindVertexArray(0);
        refilter();
    }

    public void toggle() { open = !open; if (open) { scroll = 0; refilter(); } }

    public void type(int codepoint) {
        if (suppressNextChar) { suppressNextChar = false; return; }
        if (!open) return;
        if (codepoint == 8) { if (!query.isEmpty()) query = query.substring(0, query.length() - 1); }
        else if (codepoint >= 32 && codepoint < 127 && query.length() < 24) query += (char) codepoint;
        else return;
        scroll = 0; refilter();
    }

    public void scroll(double dy) {
        if (!open) return;
        int rows = (shown.size() + cols - 1) / cols;
        scroll = Math.max(0, Math.min(Math.max(0, rows - rowsVisible), scroll - (int) Math.signum(dy)));
    }

    private void refilter() {
        shown.clear();
        String q = query.toLowerCase(Locale.ROOT);
        for (BlockRegistry.Def d : BlockRegistry.get().all()) {
            if ("none".equals(d.category())) continue;
            if (!cat.equals("all") && !cat.equals(d.category())) continue;
            if (!q.isEmpty() && !d.name().toLowerCase(Locale.ROOT).contains(q)
                    && !d.key().contains(q)) continue;
            shown.add(d);
        }
    }

    /** Returns block id to place into the active hotbar slot, or -1. */
    public int click(double mx, double my, int w, int h, boolean shift, int[] hotbar, int slot) {
        if (!open) return -1;
        layout(w, h);
        for (int i = 0; i < cats.size(); i++) {
            float tx = gx + i * 86f, ty = gy - 40f;
            if (mx >= tx && mx < tx + 82 && my >= ty && my < ty + 26) {
                cat = cats.get(i); scroll = 0; refilter(); return -1;
            }
        }
        int idx = indexAt(mx, my);
        if (idx >= 0 && idx < shown.size()) {
            int id = shown.get(idx).id();
            if (shift) { for (int i = 0; i < hotbar.length; i++) hotbar[i] = id; }
            else hotbar[slot] = id;
            return id;
        }
        return -1;
    }

    private int indexAt(double mx, double my) {
        if (mx < gx || my < gy || mx >= gx + gw || my >= gy + gh) return -1;
        int cx = (int) ((mx - gx) / cellPx), cy = (int) ((my - gy) / cellPx);
        if (cx >= cols) return -1;
        return (cy + scroll) * cols + cx;
    }

    public void mouseMove(double mx, double my, int w, int h) {
        if (!open) { hover = -1; return; }
        layout(w, h);
        int i = indexAt(mx, my);
        hover = (i >= 0 && i < shown.size()) ? i : -1;
    }

    private void layout(int w, int h) {
        cols = Math.max(4, Math.min(12, (w - 120) / cellPx));
        gw = cols * cellPx;
        gh = Math.min(h - 200, 6 * cellPx);
        rowsVisible = gh / cellPx;
        gx = (w - gw) / 2;
        gy = 110;
    }

    private static void v(Buf b, float x, float y, float u, float vv, float r, float g, float bl, float a, float layer) {
        b.add(x); b.add(y); b.add(u); b.add(vv); b.add(r); b.add(g); b.add(bl); b.add(a); b.add(layer);
    }
    private static void rect(Buf b, float x, float y, float w, float h, float r, float g, float bl, float a) {
        v(b,x,y,0,0,r,g,bl,a,0); v(b,x+w,y,0,0,r,g,bl,a,0); v(b,x+w,y+h,0,0,r,g,bl,a,0);
        v(b,x,y,0,0,r,g,bl,a,0); v(b,x+w,y+h,0,0,r,g,bl,a,0); v(b,x,y+h,0,0,r,g,bl,a,0);
    }
    private static void tex(Buf b, float x, float y, float w, float h, float u0, float v0, float u1, float v1,
                            float r, float g, float bl, float a, float layer) {
        v(b,x,y,u0,v0,r,g,bl,a,layer); v(b,x+w,y,u1,v0,r,g,bl,a,layer); v(b,x+w,y+h,u1,v1,r,g,bl,a,layer);
        v(b,x,y,u0,v0,r,g,bl,a,layer); v(b,x+w,y+h,u1,v1,r,g,bl,a,layer); v(b,x,y+h,u0,v1,r,g,bl,a,layer);
    }
    private void glyph(char ch, float x, float y, float r, float g, float bl, float a) {
        if (ch < 32 || ch > 126) ch = '?';
        int cell = ch - 32;
        float u0 = (cell % 16) * 16 / 256f, v0 = (cell / 16) * 16 / 256f;
        tex(text, x, y, 16, 16, u0, v0, u0 + 16 / 256f, v0 + 16 / 256f, r, g, bl, a, 0);
    }
    private void str(String s, float x, float y, float r, float g, float bl) {
        for (int i = 0; i < s.length(); i++) glyph(s.charAt(i), x + i * 8 + 1, y + 1, 0.05f, 0.06f, 0.08f, 0.9f);
        for (int i = 0; i < s.length(); i++) glyph(s.charAt(i), x + i * 8, y, r, g, bl, 1);
    }
    private void flush(Buf b, int mode) {
        if (b.n == 0) return;
        shader.set1i("uMode", mode);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0, b.trim());
        glDrawArrays(GL_TRIANGLES, 0, b.n / 9);
    }

    public void render(int w, int h, int[] hotbar, int slot) {
        if (!open) return;
        layout(w, h);
        flat.reset(); icons.reset(); text.reset();

        rect(flat, 0, 0, w, h, 0.03f, 0.04f, 0.07f, 0.72f);
        rect(flat, gx - 18, gy - 62, gw + 36, gh + 130, 0.07f, 0.09f, 0.13f, 0.95f);
        rect(flat, gx - 18, gy - 62, gw + 36, 3, 0.36f, 0.85f, 0.55f, 1f);

        for (int i = 0; i < cats.size(); i++) {
            float tx = gx + i * 86f, ty = gy - 40f;
            boolean on = cats.get(i).equals(cat);
            rect(flat, tx, ty, 82, 26, on ? 0.18f : 0.11f, on ? 0.34f : 0.14f, on ? 0.24f : 0.19f, 1f);
            if (on) rect(flat, tx, ty + 24, 82, 2, 0.42f, 0.95f, 0.62f, 1f);
            str(cats.get(i), tx + 8, ty + 6, on ? 0.85f : 0.62f, 1f, on ? 0.9f : 0.72f);
        }

        rect(flat, gx, gy - 10, gw, 2, 0.2f, 0.26f, 0.34f, 1f);
        str("search: " + query + "_", gx + 4, gy - 30, 0.75f, 0.92f, 1f);

        for (int i = 0; i < shown.size(); i++) {
            int row = i / cols - scroll, col = i % cols;
            if (row < 0 || row >= rowsVisible) continue;
            float x = gx + col * cellPx, y = gy + row * cellPx;
            boolean hv = i == hover;
            rect(flat, x + 2, y + 2, cellPx - 4, cellPx - 4,
                    hv ? 0.24f : 0.13f, hv ? 0.36f : 0.16f, hv ? 0.28f : 0.21f, 1f);
            if (hv) {
                rect(flat, x + 2, y + 2, cellPx - 4, 2, 0.45f, 0.95f, 0.65f, 1f);
                rect(flat, x + 2, y + cellPx - 4, cellPx - 4, 2, 0.45f, 0.95f, 0.65f, 1f);
            }
            int L = shown.get(i).layers()[2];
            tex(icons, x + 9, y + 9, cellPx - 18, cellPx - 18, 0, 0, 1, 1, 1, 1, 1, 1, L);
        }

        int rows = (shown.size() + cols - 1) / cols;
        if (rows > rowsVisible) {
            float trackX = gx + gw + 6, trackH = gh;
            rect(flat, trackX, gy, 6, trackH, 0.10f, 0.13f, 0.17f, 1f);
            float thumbH = Math.max(24, trackH * rowsVisible / rows);
            float thumbY = gy + (trackH - thumbH) * (scroll / (float) Math.max(1, rows - rowsVisible));
            rect(flat, trackX, thumbY, 6, thumbH, 0.38f, 0.82f, 0.56f, 1f);
        }

        float py = gy + gh + 12;
        if (hover >= 0 && hover < shown.size()) {
            BlockRegistry.Def d = shown.get(hover);
            rect(flat, gx, py, gw, 52, 0.10f, 0.13f, 0.18f, 1f);
            str(d.name(), gx + 10, py + 6, 0.95f, 1f, 0.85f);
            str(String.format("key=%s  hardness=%.2f  opacity=%d  light=%d  %s%s",
                            d.key(), d.hardness(), d.opacity(), d.light(),
                            d.solid() ? "solid" : "passable", d.translucent() ? " translucent" : ""),
                    gx + 10, py + 24, 0.62f, 0.74f, 0.86f);
            str("click -> hotbar slot " + (slot + 1) + "   shift+click -> fill all 9", gx + 10, py + 38, 0.45f, 0.85f, 0.62f);
        } else {
            str(shown.size() + " blocks   |   E / Esc close   |   type to search   |   wheel to scroll",
                    gx + 4, py + 8, 0.55f, 0.68f, 0.8f);
        }

        float bx = (w - 220) / 2f, by = h - 34;
        rect(flat, bx, by, 220, 28, 0.06f, 0.08f, 0.11f, 0.95f);
        for (int i = 0; i < 9; i++) {
            float ix = bx + 2 + i * 24, iy = by + 2;
            if (i == slot) rect(flat, ix - 1, iy - 1, 26, 26, 0.45f, 0.95f, 0.65f, 1f);
            rect(flat, ix, iy, 24, 24, 0.12f, 0.15f, 0.2f, 1f);
            tex(icons, ix + 2, iy + 2, 20, 20, 0, 0, 1, 1, 1, 1, 1, 1, Blocks.tiles(hotbar[i])[2]);
        }

        glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        shader.use();
        shader.set2f("uScreen", w, h);
        shader.set1i("uFont", 0); shader.set1i("uAtlas", 1);
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, fontTex);
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D_ARRAY, atlas);
        glBindVertexArray(vao);
        flush(flat, 0); flush(icons, 2); flush(text, 1);
        glBindVertexArray(0);
        glDisable(GL_BLEND);
        glActiveTexture(GL_TEXTURE0);
    }
}