package bf.ui.kit;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.opengl.GL45C;

/**
 * R13/R14 UiKit FONT ENGINE.
 *
 * Replaces the shipped 5x7 uppercase-only bitmap grid with a real TTF
 * glyph atlas: full lowercase, full Latin-1 + Latin Extended-A, tabular
 * figures, antialiased coverage - the precondition for the localization-
 * ready UI the master directive demands (section 2.3).
 *
 * R14 C3 - CJK SUBSETTING BY USAGE: the shipped Noto Sans SC source is
 * NOT pre-rasterized. A third atlas page starts EMPTY and grows only with
 * glyphs the UI actually renders (a Codex page touches tens, not 30k+).
 * The atlas is bounded by the on-demand grow cursor; a missing CJK font
 * degrades to the '?' fallback instead of failing boot.
 *
 * Rasterization uses headless-safe AWT (verified: java.awt.headless=true
 * still rasterizes BufferedImage text), so this works in every environment
 * the game already runs in - including the headless test gates (construct
 * with headless=true to skip the GL uploads).
 */
public final class KitFont {
    /** Glyph metrics + atlas placement. */
    static final class Glyph {
        final float u0, v0, u1, v1;   // atlas UVs
        final float w, h;             // pixel size of the ink box
        final float yoff;              // pen-relative ink origin (baseline math)
        final float advance;           // pen advance px

        Glyph(float u0, float v0, float u1, float v1, float w, float h, float yoff, float adv) {
            this.u0 = u0; this.v0 = v0; this.u1 = u1; this.v1 = v1;
            this.w = w; this.h = h; this.yoff = yoff; this.advance = adv;
        }
    }

    public static final int REGULAR = 0;
    public static final int BOLD = 1;
    public static final int CJK = 2;       // on-demand fallback page
    private static final int PAGES = 3;
    private static final int ATLAS_SIZE = 1024;
    private static final float PX = 32.0F; // rasterization size = 1 font unit

    private final Font[] fonts = new Font[PAGES];
    private final Map<Integer, Glyph>[] glyphs = new HashMap[PAGES];
    private final int[] atlasTex = new int[PAGES];
    private float lineHeightMul = 1.32F;
    private final boolean headless;

    // CJK page grow cursor (subset-by-usage; also the metric for tests)
    private int cjkCursorX = 2, cjkCursorY = 2, cjkRowH = 44;
    private int cjkGlyphCount;

    @SuppressWarnings("unchecked")
    public KitFont() {
        this(false);
    }

    @SuppressWarnings("unchecked")
    public KitFont(boolean headlessMode) {
        this.headless = headlessMode;
        for (int i = 0; i < PAGES; i++) {
            glyphs[i] = new HashMap<>();
        }
        try {
            fonts[REGULAR] = loadFont("/fonts/DejaVuSans.ttf");
            fonts[BOLD] = loadFont("/fonts/DejaVuSans-Bold.ttf");
        } catch (Exception e) {
            throw new IllegalStateException("UiKit font resources missing: " + e, e);
        }
        fonts[CJK] = tryLoadFont("/fonts/NotoSansSC-Regular.ttf");
        // Rasterize the common set up-front so the first screens have zero
        // lazy stalls: ASCII + Latin-1 + Latin Extended-A + arrows/punct.
        for (int page = 0; page <= BOLD; page++) {
            rasterizePage(page);
        }
        if (!headless) {
            // empty CJK atlas (alpha-masked like the other pages)
            upload(CJK, new BufferedImage(ATLAS_SIZE, ATLAS_SIZE, BufferedImage.TYPE_BYTE_GRAY));
        }
    }

    private Font tryLoadFont(String resource) {
        try {
            return loadFont(resource);
        } catch (Exception e) {
            System.err.println("[uikit-font] optional font missing, fallback in use: " + resource);
            return null;
        }
    }

    private static Font loadFont(String resource) throws IOException, FontFormatException {
        Path staged = null;
        try (InputStream in = KitFont.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("missing " + resource);
            }
            staged = Files.createTempFile("strata_uikit_font", ".ttf");
            Files.copy(in, staged, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return Font.createFont(Font.TRUETYPE_FONT, staged.toFile());
        }
    }

    private static final int[] INITIAL_SET = buildInitialSet();

    private static int[] buildInitialSet() {
        // ASCII printable + Latin-1 + Latin Extended-A (covers en/de/fr/es/
        // pt/it/nordics/baltic) + directional arrows + common symbols.
        int[] out = new int[0x17F - 0x21 + 1 + 8];
        int i = 0;
        for (int c = 0x21; c <= 0x17F; c++) out[i++] = c;
        out[i++] = 0x2190; // left arrow
        out[i++] = 0x2191; // up
        out[i++] = 0x2192; // right
        out[i++] = 0x2193; // down
        out[i++] = 0x2196; // nw
        out[i++] = 0x2198; // se
        out[i++] = 0x25CF; // bullet
        out[i++] = 0x00B7; // middle dot
        return out;
    }

    /** Rasterizes one weight page. */
    private synchronized void rasterizePage(int page) {
        Font font = fonts[page].deriveFont(PX);
        BufferedImage img = new BufferedImage(ATLAS_SIZE, ATLAS_SIZE, BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.WHITE);
        g.setFont(font);
        java.awt.FontMetrics fm = g.getFontMetrics();
        glyphs[page].clear();
        int cursorX = 2, cursorY = 2;
        int rowH = fm.getAscent() + fm.getDescent() + 4;
        for (int cp : INITIAL_SET) {
            if (!Character.isValidCodePoint(cp) || !font.canDisplay(cp)) continue;
            String s = new String(Character.toChars(cp));
            int adv = fm.stringWidth(s);
            int w = Math.max(1, adv);
            int h = fm.getAscent() + fm.getDescent();
            if (cursorX + w + 3 > ATLAS_SIZE) {
                cursorX = 2;
                cursorY += rowH + 2;
            }
            if (cursorY + rowH > ATLAS_SIZE) {
                break; // out of atlas: glyph resolves to fallback '?'
            }
            g.drawString(s, cursorX, cursorY + fm.getAscent());
            Glyph gl = new Glyph(
                cursorX / (float)ATLAS_SIZE, cursorY / (float)ATLAS_SIZE,
                (cursorX + w) / (float)ATLAS_SIZE, (cursorY + h) / (float)ATLAS_SIZE,
                w, h, -fm.getAscent(), adv);
            glyphs[page].put(cp, gl);
            cursorX += w + 3;
        }
        g.dispose();
        if (!headless) {
            upload(page, img);
        }
    }

    private void upload(int page, BufferedImage img) {
        byte[] px = ((DataBufferByte)img.getRaster().getDataBuffer()).getData();
        // The shared hud.fsh samples the font's RED channel
        // (float a = texture(uFont, vUV).r) - the shipped bitmap font carries
        // its mask in R. The TTF atlas must use the same packing or every
        // glyph renders as a solid box.
        ByteBuffer buf = ByteBuffer.allocateDirect(px.length * 4).order(ByteOrder.nativeOrder());
        for (byte b : px) {
            buf.put(b).put((byte)0).put((byte)0).put((byte)255);
        }
        buf.flip();
        if (atlasTex[page] == 0) {
            atlasTex[page] = GL45C.glGenTextures();
            GL45C.glBindTexture(3553, atlasTex[page]);
            GL45C.glTexParameteri(3553, 10241, 9729);   // MIN linear
            GL45C.glTexParameteri(3553, 10240, 9729);   // MAG linear
            GL45C.glTexParameteri(3553, 10242, 33071);  // CLAMP_TO_EDGE
            GL45C.glTexParameteri(3553, 10243, 33071);
            GL45C.glTexImage2D(3553, 0, 6408, ATLAS_SIZE, ATLAS_SIZE, 0, 6408, 5121, buf);
        } else {
            GL45C.glBindTexture(3553, atlasTex[page]);
            GL45C.glTexSubImage2D(3553, 0, 0, 0, ATLAS_SIZE, ATLAS_SIZE, 6408, 5121, buf);
        }
        GL45C.glBindTexture(3553, 0);
    }

    public int texture(int page) {
        return atlasTex[page];
    }

    /** is a glyph present on the primary pages (test hook for coverage). */
    public boolean hasGlyph(int page, int codepoint) {
        return glyphs[page].get(codepoint) != null;
    }

    /** how many CJK glyphs the on-demand subset has rasterized so far. */
    public int cjkGlyphCount() {
        return cjkGlyphCount;
    }

    /** true when the CJK source font shipped (localization readiness). */
    public boolean cjkAvailable() {
        return fonts[CJK] != null;
    }

    /** R14: rasterize ONE missing glyph into the on-demand CJK atlas page.
     *  Called from glyph()/advance() on the render thread; bounded by the
     *  grow cursor (subset-by-usage, never a full-table load). */
    private synchronized Glyph rasterizeOnDemand(int cp) {
        Font font = fonts[CJK];
        if (font == null) return null;
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.setFont(font.deriveFont(PX));
        java.awt.FontMetrics fm = g.getFontMetrics();
        String s = new String(Character.toChars(cp));
        int adv = fm.stringWidth(s);
        int w = Math.max(1, adv);
        int h = fm.getAscent() + fm.getDescent();
        g.drawString(s, 4, 4 + fm.getAscent());
        g.dispose();
        if (cjkCursorX + w + 3 > ATLAS_SIZE) {
            cjkCursorX = 2;
            cjkCursorY += cjkRowH + 2;
        }
        if (cjkCursorY + cjkRowH > ATLAS_SIZE) {
            return null; // subset atlas full: degrade to '?'
        }
        Glyph gl = new Glyph(
            cjkCursorX / (float)ATLAS_SIZE, cjkCursorY / (float)ATLAS_SIZE,
            (cjkCursorX + w) / (float)ATLAS_SIZE, (cjkCursorY + h) / (float)ATLAS_SIZE,
            w, h, -fm.getAscent(), adv);
        // upload just the 64x64 cell into the live atlas
        if (!headless) {
            byte[] cell = new byte[64 * 64];
            byte[] src = ((DataBufferByte)img.getRaster().getDataBuffer()).getData();
            for (int y = 0; y < 64; y++) {
                System.arraycopy(src, y * 64, cell, y * 64, 64);
            }
            ByteBuffer buf = ByteBuffer.allocateDirect(64 * 64 * 4).order(ByteOrder.nativeOrder());
            for (byte b : cell) buf.put(b).put((byte)0).put((byte)0).put((byte)255);
            buf.flip();
            GL45C.glBindTexture(3553, atlasTex[CJK]);
            GL45C.glPixelStorei(3314, 64); // UNPACK_ROW_LENGTH
            GL45C.glTexSubImage2D(3553, 0, cjkCursorX, cjkCursorY, 64, 64, 6408, 5121, buf);
            GL45C.glPixelStorei(3314, 0);
            GL45C.glBindTexture(3553, 0);
        }
        glyphs[CJK].put(cp, gl);
        cjkCursorX += w + 3;
        cjkGlyphCount++;
        return gl;
    }

    /** glyph with the primary -> on-demand CJK -> '?' fallback chain. */
    public Glyph glyph(int page, int codepoint) {
        Glyph gl = glyphs[page].get(codepoint);
        if (gl != null) return gl;
        if (isCjkCodepoint(codepoint)) {
            gl = glyphs[CJK].get(codepoint);
            if (gl == null) gl = rasterizeOnDemand(codepoint);
            if (gl != null) return gl;
        }
        return glyphs[page].get((int)'?');
    }

    /** CJK coverage predicate (Han + kana + hangul + compat + fullwidth). */
    static boolean isCjkCodepoint(int cp) {
        return (cp >= 0x2E80 && cp <= 0x9FFF)
            || (cp >= 0xAC00 && cp <= 0xD7AF)
            || (cp >= 0xF900 && cp <= 0xFAFF)
            || (cp >= 0xFF00 && cp <= 0xFF60);
    }

    /** measure a run's advance in font units (32px page scale), with the
     *  same fallback chain as rendering (so measurement never lies). */
    public float advance(int page, String text) {
        float w = 0;
        for (int i = 0; i < text.length(); i++) {
            int cp = text.charAt(i);
            Glyph gl = glyphs[page].get(cp);
            if (gl == null && isCjkCodepoint(cp)) {
                gl = glyphs[CJK].get(cp);
                if (gl == null) gl = rasterizeOnDemand(cp);
            }
            if (gl == null) gl = glyphs[page].get((int)'?');
            w += gl != null ? gl.advance : 10;
        }
        return w;
    }

    /** lineHeight in px for a requested text size (px). */
    public float lineHeight(float sizePx) {
        return sizePx * lineHeightMul;
    }

    /** the rasterization size = 1 font unit. */
    public static float unit() {
        return PX;
    }
}
