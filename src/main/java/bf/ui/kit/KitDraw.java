package bf.ui.kit;

import bf.gfx.Shader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL45C;

/**
 * R13 UiKit BATCHED 2D RENDERER.
 *
 * Uses the EXISTING hud.vert/hud.frag contract (aPos2/aUV2/aLayer/aColor4)
 * so the Kit renders inside the game's frame with zero new GL programs:
 *   layer -1         solid quad
 *   layer 100000     glyph quad (uFont sampler, alpha from .r)
 *   layer >= 0       atlas tile (uAtlas 2D array) - reserved for icons
 *
 * Owns a scissor stack for scrollable containers and clipped tooltips.
 * The buffer grows on demand; per-frame cost is one upload + one draw call
 * (measured in KitHost.renderReport()).
 */
public final class KitDraw {
    private final Shader shader;
    private final int vao;
    private final int vbo;
    private ByteBuffer buf;
    private int verts;
    private int resW;
    private int resH;
    private int fontTex;
    private final int[] scissor = new int[16];
    private int scissorDepth;

    private static final int FLOATS_PER_VERT = 9;
    private static final int BYTES_PER_VERT = 36;

    public KitDraw(Shader shader) {
        this.shader = shader;
        this.buf = ByteBuffer.allocateDirect(1 << 19).order(ByteOrder.nativeOrder());
        this.vao = GL45C.glGenVertexArrays();
        this.vbo = GL45C.glGenBuffers();
        GL45C.glBindVertexArray(this.vao);
        GL45C.glBindBuffer(34962, this.vbo);
        GL45C.glEnableVertexAttribArray(0);
        GL45C.glVertexAttribPointer(0, 2, 5126, false, BYTES_PER_VERT, 0L);
        GL45C.glEnableVertexAttribArray(1);
        GL45C.glVertexAttribPointer(1, 2, 5126, false, BYTES_PER_VERT, 8L);
        GL45C.glEnableVertexAttribArray(2);
        GL45C.glVertexAttribPointer(2, 1, 5126, false, BYTES_PER_VERT, 16L);
        GL45C.glEnableVertexAttribArray(3);
        GL45C.glVertexAttribPointer(3, 4, 5126, false, BYTES_PER_VERT, 20L);
        GL45C.glBindBuffer(34962, 0);
        GL45C.glBindVertexArray(0);
    }

    public void setFontTexture(int tex) {
        this.fontTex = tex;
    }

    /** R14: the REAL tile atlas (renderer's albedo array texture). Icons draw
    *  through the layer>=0 hud-shader path; without this the dummy 1x1 was
    *  bound and every atlas-tile icon rendered invisible (VLM-caught). */
    public void setAtlasTexture(int tex) {
        this.realAtlas = tex;
    }

    private int dummyAtlas = -1;
    private int realAtlas = -1;

    private void bindDummyAtlas() {
        // The shared hud.fsh samples uAtlas (sampler2DArray) even for solid
        // quads (the layer branch is vertex-input driven); llvmpipe rejects
        // the draw if unit 1 has no valid array texture bound. Kit never
        // draws atlas tiles, so a 1x1 dummy keeps the draw call legal.
        if (this.dummyAtlas < 0) {
            this.dummyAtlas = GL45C.glGenTextures();
            GL45C.glBindTexture(35866, this.dummyAtlas);
            GL45C.glTexImage3D(35866, 0, 32856, 1, 1, 1, 0, 6408, 5121, (float[])null);
            GL45C.glTexParameteri(35866, 10241, 9729);
            GL45C.glTexParameteri(35866, 10240, 9729);
        } else {
            GL45C.glBindTexture(35866, this.dummyAtlas);
        }
    }

    public void begin(int w, int h) {
        this.resW = w;
        this.resH = h;
        this.verts = 0;
        this.scissorDepth = 0;
        this.buf.clear();
        this.shader.bind();
        this.shader.set("uRes", (float)w, (float)h);
        GL45C.glActiveTexture(33984);
        GL45C.glBindTexture(3553, this.fontTex);
        this.boundFontTex = this.fontTex;
        this.shader.set("uFont", 0);
        GL45C.glActiveTexture(33985);
        if (this.realAtlas > 0) {
            GL45C.glBindTexture(35866, this.realAtlas);
        } else {
            bindDummyAtlas();
        }
        this.shader.set("uAtlas", 1);
        GL45C.glActiveTexture(33984);
        GL45C.glDisable(2929);
        GL45C.glEnable(3042);
        GL45C.glBlendFunc(770, 771);
        GL45C.glDisable(2884);
        GL45C.glBindVertexArray(this.vao);
    }

    private void ensure(int extraVerts) {
        if ((this.verts + extraVerts) * BYTES_PER_VERT > this.buf.capacity()) {
            int newCap = Math.max(this.buf.capacity() * 2, (this.verts + extraVerts) * BYTES_PER_VERT * 2);
            ByteBuffer bigger = ByteBuffer.allocateDirect(newCap).order(ByteOrder.nativeOrder());
            this.buf.flip();
            bigger.put(this.buf);
            this.buf = bigger;
        }
    }

    private void vert(float x, float y, float u, float v, float layer, float r, float g, float b, float a) {
        this.buf.putFloat(x).putFloat(y).putFloat(u).putFloat(v).putFloat(layer)
            .putFloat(r).putFloat(g).putFloat(b).putFloat(a);
        this.verts++;
    }

    /** Solid rectangle. Colors are straight (non-premultiplied) RGBA. */
    public void rect(float x, float y, float w, float h, float r, float g, float b, float a) {
        if (w <= 0 || h <= 0) return;
        this.ensure(6);
        vert(x, y, 0, 0, -1, r, g, b, a);
        vert(x + w, y, 0, 0, -1, r, g, b, a);
        vert(x + w, y + h, 0, 0, -1, r, g, b, a);
        vert(x, y, 0, 0, -1, r, g, b, a);
        vert(x + w, y + h, 0, 0, -1, r, g, b, a);
        vert(x, y + h, 0, 0, -1, r, g, b, a);
    }

    /** Axis-aligned triangle (accents, corners). */
    public void tri(float ax, float ay, float bx, float by, float cx, float cy, float r, float g, float b, float a) {
        this.ensure(3);
        vert(ax, ay, 0, 0, -1, r, g, b, a);
        vert(bx, by, 0, 0, -1, r, g, b, a);
        vert(cx, cy, 0, 0, -1, r, g, b, a);
    }

    /** Chamfered corner cut: top-left + bottom-right notches (theme token chamferPx). */
    public void chamferRect(float x, float y, float w, float h, float ch, float r, float g, float b, float a) {
        if (w <= 0 || h <= 0) return;
        float c = Math.min(ch, Math.min(w, h) * 0.49F);
        // body minus two corner triangles, drawn as one hexagon + 2 tris
        this.rect(x, y + c, w, h - c, r, g, b, a);
        this.rect(x + c, y, w - c, c, r, g, b, a);
        this.tri(x, y + c, x + c, y, x + c, y + c, r, g, b, a);
        this.tri(x + w - c, y + h - c, x + w, y + h - c, x + w - c, y + h, r, g, b, a);
    }

    /** 1px border rectangle (top-lit: brighter on top/left like Ui2D.panel). */
    public void border(float x, float y, float w, float h, float br, float bg, float bb, float ba) {
        this.rect(x, y, w, 1, br, bg, bb, ba);
        this.rect(x, y + h - 1, w, 1, br * 0.72F, bg * 0.72F, bb * 0.72F, ba * 0.85F);
        this.rect(x, y, 1, h, br * 0.9F, bg * 0.9F, bb * 0.9F, ba * 0.95F);
        this.rect(x + w - 1, y, 1, h, br * 0.72F, bg * 0.72F, bb * 0.72F, ba * 0.9F);
    }

    // ---- S1 TACTILE INDUSTRIAL CHROME PRIMITIVES (quad-batched, zero-alloc) ---

    /** Chamfered plate body + 1px mechanical bevel: bevelHi on top/left,
    *  bevelLo on bottom/right (milled-edge illusion). 5 primitive calls. */
    public void bevelPanel(float x, float y, float w, float h, float ch,
                           float r, float g, float b, float a,
                           float hr, float hg, float hb,
                           float lr, float lg, float lb) {
        if (w <= 0 || h <= 0) return;
        chamferRect(x, y, w, h, ch, r, g, b, a);
        float c = Math.min(ch, Math.min(w, h) * 0.49F);
        // top + left highlight (inside the chamfer notches)
        this.rect(x + c, y, w - 2 * c, 1, hr, hg, hb, 0.85F);
        this.rect(x, y + c, 1, h - 2 * c, hr * 0.8F, hg * 0.8F, hb * 0.8F, 0.75F);
        // bottom + right shadow
        this.rect(x + c, y + h - 1, w - 2 * c, 1, lr, lg, lb, 0.95F);
        this.rect(x + w - 1, y + c, 1, h - 2 * c, lr, lg, lb, 0.9F);
    }

    /** Four 3px rivets inset 4px at the corners, each with a 1px dark
    *  under-shadow first (8 quads total). Brass tone passed by the caller. */
    public void rivets(float x, float y, float w, float h,
                       float br, float bg, float bb, float ba,
                       float dr, float dg, float db) {
        float inset = 4;
        float s = 3;
        for (int i = 0; i < 4; i++) {
            float rx = (i & 1) == 0 ? x + inset : x + w - inset - s;
            float ry = (i & 2) == 0 ? y + inset : y + h - inset - s;
            this.rect(rx + 1, ry + 1, s, s, dr, dg, db, 0.9F); // under-shadow
            this.rect(rx, ry, s, s, br, bg, bb, ba);            // brass head
        }
    }

    /** L-shaped corner brackets: two 2px-thick 8px-long strips per corner
    *  (16 quads). The machined clamp frame for detail panels. */
    public void brackets(float x, float y, float w, float h,
                         float r, float g, float b, float a) {
        float len = 8;
        float th = 2;
        // top-left
        this.rect(x, y, len, th, r, g, b, a);
        this.rect(x, y, th, len, r, g, b, a);
        // top-right
        this.rect(x + w - len, y, len, th, r, g, b, a);
        this.rect(x + w - th, y, th, len, r, g, b, a);
        // bottom-left
        this.rect(x, y + h - th, len, th, r, g, b, a);
        this.rect(x, y + h - len, th, len, r, g, b, a);
        // bottom-right
        this.rect(x + w - len, y + h - th, len, th, r, g, b, a);
        this.rect(x + w - th, y + h - len, th, len, r, g, b, a);
    }

    /** Horizontal 1px scanlines every step px at low alpha - the CRT shop-floor
    *  telemetry texture. Static per frame, batched, ~h/step quads (<= 300). */
    public void scanlines(float x, float y, float w, float h,
                          float r, float g, float b, float alpha, float step) {
        if (w <= 0 || h <= 0 || step < 2) return;
        for (float ly = y + 2; ly + 1 <= y + h - 2; ly += step) {
            this.rect(x + 2, ly, w - 4, 1, r, g, b, alpha);
        }
    }

    /** Slot backing: machined groove texture - 1px horizontal grooves every
    *  4px + a darker inner top edge (the recessed tray look). Cheap: ~h/4+1
    *  quads per slot; 45 slots stay far under the frame budget. */
    public void hatch(float x, float y, float w, float h,
                      float r, float g, float b, float a,
                      float er, float eg, float eb) {
        if (w <= 0 || h <= 0) return;
        this.rect(x, y, w, 2, er, eg, eb, 0.9F); // darker inner top edge
        for (float ly = y + 4; ly + 1 <= y + h - 2; ly += 4) {
            this.rect(x + 2, ly, w - 4, 1, r, g, b, a);
        }
    }

    /** S10/paperdoll: restore the batch state after a side-channel draw ran
    *  between our begin/end (the TRUE 3D paperdoll viewport ends with the
    *  "line" program, its own VAO and depth+cull enabled - the old Ui2D
    *  side-channel re-bound the hud program itself, the 3D path does NOT).
    *  Re-asserts exactly what begin() set up, INCLUDING the program binding
    *  (STRATA-1.0.1 UI FIX: a missing shader.bind() made every UI quad after
    *  the doll draw with the doll's program), and forgets the cached font
    *  binding. */
    public void resumeAfterExternalDraw() {
        this.shader.bind();
        this.boundFontTex = this.fontTex;
        GL45C.glDisable(2929);
        GL45C.glEnable(3042);
        GL45C.glBlendFunc(770, 771);
        GL45C.glDisable(2884);
        GL45C.glBindVertexArray(this.vao);
        GL45C.glActiveTexture(33985);
        if (this.realAtlas > 0) {
            GL45C.glBindTexture(35866, this.realAtlas);
        } else {
            bindDummyAtlas();
        }
        GL45C.glActiveTexture(33984);
        GL45C.glBindTexture(3553, this.fontTex);
        applyClip();
    }

    /** Text run. size = requested pixel height; scale = size / 32. */
    private int boundFontTex;

    /** R14: full atlas tile (layer >= 0 through the shared hud shader path). */
    public void tile(float x, float y, float w, float h, int layer, float r, float g, float b, float a) {
        if (w <= 0 || h <= 0 || layer < 0) return;
        this.ensure(6);
        vert(x, y, 0, 0, layer, r, g, b, a);
        vert(x + w, y, 1, 0, layer, r, g, b, a);
        vert(x + w, y + h, 1, 1, layer, r, g, b, a);
        vert(x, y, 0, 0, layer, r, g, b, a);
        vert(x + w, y + h, 1, 1, layer, r, g, b, a);
        vert(x, y + h, 0, 1, layer, r, g, b, a);
    }

    /** R14: arbitrary 4-corner solid quad (flat model/glyph icon geometry). */
    public void quadRaw(float x0, float y0, float x1, float y1, float x2, float y2,
                        float x3, float y3, float r, float g, float b, float a) {
        this.ensure(6);
        vert(x0, y0, 0, 0, -1, r, g, b, a);
        vert(x1, y1, 0, 0, -1, r, g, b, a);
        vert(x2, y2, 0, 0, -1, r, g, b, a);
        vert(x0, y0, 0, 0, -1, r, g, b, a);
        vert(x2, y2, 0, 0, -1, r, g, b, a);
        vert(x3, y3, 0, 0, -1, r, g, b, a);
    }

    /** R14: 1px caret line (textinput caret). */
    public void caret(float x, float y, float h, float r, float g, float b, float a) {
        rect(x, y, Math.max(1, 1), h, r, g, b, a);
    }

    public void text(KitFont font, int page, String s, float x, float y, float size,
                     float r, float g, float b, float a) {
        if (s == null || s.isEmpty()) return;
        // weight pages live in separate atlas textures: switch (and flush)
        // only when the weight actually changes
        int tex = font.texture(page);
        if (tex != boundFontTex) {
            flush();
            GL45C.glActiveTexture(33984);
            GL45C.glBindTexture(3553, tex);
            boundFontTex = tex;
        }
        float scale = size / KitFont.unit();
        float penX = x;
        float penY = y; // y = TOP of the line box
        for (int i = 0; i < s.length(); i++) {
            KitFont.Glyph gl = font.glyph(page, s.charAt(i));
            if (gl == null || s.charAt(i) == ' ') {
                penX += 9 * scale; // space advance (approx from DejaVu)
                continue;
            }
            float gx = penX; // glyph ink starts at pen (advance-only metrics)
            float gy = penY + gl.yoff * scale + size * 0.86F; // baseline
            this.ensure(6);
            float u0 = gl.u0, v0 = gl.v0, u1 = gl.u1, v1 = gl.v1;
            float gw = gl.w * scale;
            float gh = gl.h * scale;
            vert(gx, gy, u0, v0, 100000, r, g, b, a);
            vert(gx + gw, gy, u1, v0, 100000, r, g, b, a);
            vert(gx + gw, gy + gh, u1, v1, 100000, r, g, b, a);
            vert(gx, gy, u0, v0, 100000, r, g, b, a);
            vert(gx + gw, gy + gh, u1, v1, 100000, r, g, b, a);
            vert(gx, gy + gh, u0, v1, 100000, r, g, b, a);
            penX += gl.advance * scale;
        }
    }

    public float textWidth(KitFont font, int page, String s, float size) {
        return font.advance(page, s) * (size / KitFont.unit());
    }

    // ---- scissor stack -------------------------------------------------------
    public void pushClip(float x, float y, float w, float h) {
        // R14 FIX (the crafting tag-button defect): the batch is DEFERRED - a
        // clip change is RASTERIZATION state, so every quad already emitted
        // under the OLD (unclipped) state must draw BEFORE the scissor changes.
        // Without this flush, any batch that spans a clip boundary (e.g. the
        // tag buttons + status row emitted above a scroll-area, flushed only
        // when a font page switches inside the scroll content) gets clipped
        // by a scissor rect that was never meant for them - whole UI rows
        // silently vanish (GLGate uiprod caught it as 0 text pixels).
        flush();
        float nx = Math.max(x, 0), ny = Math.max(y, 0);
        float nr = Math.min(x + w, resW), nb = Math.min(y + h, resH);
        // STRATA-1.0.1 UI FIX (nested scroll clipping): a clip pushed while
        // another clip is active INTERSECTS with the stack top instead of
        // replacing it - a scroll-area inside a scroll-area must never widen
        // the visible region, and a hidden (zero-area) parent clip hides the
        // child content too.
        if (scissorDepth > 0) {
            int p = (scissorDepth - 1) * 4;
            if (scissor[p + 2] <= 0) {
                nr = 0; nx = 0; // parent hides everything: child stays hidden
            } else {
                float pl = scissor[p], pt = scissor[p + 1];
                float pr = pl + scissor[p + 2], pbb = pt + scissor[p + 3];
                nx = Math.max(nx, pl);
                ny = Math.max(ny, pt);
                nr = Math.min(nr, pr);
                nb = Math.min(nb, pbb);
            }
        }
        if (nr <= nx || nb <= ny) {
            scissor[scissorDepth * 4] = 0; scissor[scissorDepth * 4 + 1] = 0;
            scissor[scissorDepth * 4 + 2] = 0; scissor[scissorDepth * 4 + 3] = 0;
        } else {
            scissor[scissorDepth * 4] = (int)nx;
            scissor[scissorDepth * 4 + 1] = (int)ny;
            scissor[scissorDepth * 4 + 2] = (int)(nr - nx);
            scissor[scissorDepth * 4 + 3] = (int)(nb - ny);
        }
        scissorDepth = Math.min(scissorDepth + 1, scissor.length / 4 - 1);
        applyClip();
    }

    public void popClip() {
        // R14 FIX: same boundary rule - the clipped content completes under
        // the clip BEFORE it is released (its quads were emitted under it).
        flush();
        if (scissorDepth > 0) scissorDepth--;
        applyClip();
    }

    /** STRATA-1.0.1 UI FIX: the active clip rect (screen space, y-down) for
    *  external sub-viewport draws (the TRUE 3D paperdoll) that must INTERSECT
    *  the KitDraw clip stack instead of replacing it - the doll element lives
    *  inside a scroll-area, so its own GL scissor can never be wider than the
    *  scroll viewport. Returns false when no clip is active. Fills the
    *  CALLER-OWNED scratch; zero allocation. Do not modify the values. */
    boolean activeClip(float[] out4) {
        if (scissorDepth <= 0) return false;
        int i = (scissorDepth - 1) * 4;
        if (scissor[i + 2] <= 0) return false;
        out4[0] = scissor[i];
        out4[1] = scissor[i + 1];
        out4[2] = scissor[i + 2];
        out4[3] = scissor[i + 3];
        return true;
    }

    private void applyClip() {
        if (scissorDepth == 0 || scissor[(scissorDepth - 1) * 4 + 2] <= 0) {
            GL11.glDisable(3089);
        } else {
            int i = (scissorDepth - 1) * 4;
            int x = scissor[i], y = scissor[i + 1], w = scissor[i + 2], h = scissor[i + 3];
            GL11.glEnable(3089);
            GL11.glScissor(x, resH - (y + h), w, h);
        }
    }

    public void flush() {
        if (this.verts == 0) return;
        this.buf.flip();
        GL45C.glBindBuffer(34962, this.vbo);
        GL45C.glBufferData(34962, this.buf, 35040);
        GL45C.glDrawArrays(4, 0, this.verts);
        bf.debug.Observe.countDraw();
        GL45C.glBindBuffer(34962, 0);
        this.verts = 0;
        this.buf.clear();
    }

    public void end() {
        flush();
        GL45C.glBindVertexArray(0);
        GL11.glDisable(3089);
        GL45C.glDisable(3042);
        GL45C.glEnable(2929);
        GL45C.glEnable(2884);
    }

    public int vertCount() {
        return this.verts;
    }
}
