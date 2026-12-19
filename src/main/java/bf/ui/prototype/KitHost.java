package bf.ui.prototype;

import bf.gfx.Shader;
import bf.ui.kit.KitDocument;
import bf.ui.kit.KitDraw;
import bf.ui.kit.KitElement;
import bf.ui.kit.KitFont;
import bf.ui.kit.KitLayout;
import bf.ui.kit.KitStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * R13 UI PROTOTYPE B - the Java-native retained-mode candidate ("UiKit").
 *
 * The SAME ten screens as the RmlUi candidate, same content, same actions,
 * driven by JSON documents + JSON styles + a view-model registry - running
 * on the existing hud shader contract, zero native dependencies beyond the
 * game's own LWJGL.
 *
 * This candidate is also the production direction if the measurements pick
 * it (see docs/STRATA_UI_TECHNOLOGY_COMPARISON.md).
 */
public final class KitHost {
    public static final String[] SCREENS = {
        "main_menu", "pause_menu", "graphics", "display", "audio",
        "inventory", "armor", "confirm", "tooltip", "keybind",
    };

    private static boolean booted;
    private static boolean failed;
    private static KitFont font;
    private static KitDraw draw;
    private static KitLayout layout;
    private static final List<KitDocument> docs = new ArrayList<>();
    private static String current = "main_menu";
    private static int fbW = 1280, fbH = 720;
    private static float uiScale = 1.0F;

    // interaction state
    private static float mouseX = -1000, mouseY = -1000;
    private static KitElement hover;
    private static KitElement pressedOn;
    private static KitElement focusEl;
    private static float tooltipDelay;
    private static final List<TooltipBox> visibleTooltips = new ArrayList<>();

    private static final class TooltipBox {
        final String title, body;
        final String[][] facts;
        final float x, y;
        final long at;

        TooltipBox(KitElement src) {
            this.title = src.tooltip.title;
            this.body = src.tooltip.body;
            this.facts = src.tooltip.facts;
            this.x = Math.min(src.x + src.w * 0.5F, fbW - 260);
            this.y = src.y + src.h + 8;
            this.at = System.nanoTime();
        }
    }

    // ---- measurements --------------------------------------------------------
    public static long initNanos;
    public static long layoutNanos;
    public static long lastRenderNanos;
    public static double emaRenderNanos = Double.NaN;

    private KitHost() {
    }

    public static boolean booted() {
        return booted;
    }

    public static boolean failed() {
        return failed;
    }

    public static void boot(int width, int height, float dpiRatio) {
        if (booted || failed) {
            return;
        }
        long t0 = System.nanoTime();
        fbW = width;
        fbH = height;
        uiScale = Math.max(1.0F, dpiRatio);
        try {
            font = new KitFont();
            draw = new KitDraw(new Shader("hud"));
            layout = new KitLayout(font, uiScale);
            for (String s : SCREENS) {
                try (var in = KitHost.class.getResourceAsStream("/ui_documents/" + s + ".json")) {
                    if (in == null) throw new IllegalStateException("missing ui_documents/" + s + ".json");
                    docs.add(new KitDocument(s, in));
                }
            }
            // seed the live view-model with REAL values from the game
            KitDocument.MODEL.set("preset", bf.gfx.Settings.get().presetName);
            KitDocument.MODEL.set("renderScale", (int)bf.gfx.Settings.get().scalePct());
            KitDocument.MODEL.set("shadows", bf.gfx.Settings.get().bool("shadows"));
            KitDocument.MODEL.set("masterVolume", Math.round(bf.gfx.Settings.get().num("masterGain", 0.5) * 100));
            KitDocument.MODEL.set("fpsLabel", "60 FPS");
            booted = true;
        } catch (Throwable t) {
            failed = true;
            System.err.println("[ui-proto-kit] BOOT FAILED (prototype disabled): " + t);
            Throwable c = t;
            while (c != null) {
                c.printStackTrace();
                c = c.getCause();
            }
        } finally {
            initNanos = System.nanoTime() - t0;
        }
    }

    public static void show(String screen) {
        current = screen;
        hover = null;
        focusEl = null;
        visibleTooltips.clear();
        relayout();
    }

    private static KitDocument doc() {
        for (KitDocument d : docs) {
            if (d.name.equals(current)) return d;
        }
        return docs.isEmpty() ? null : docs.get(0);
    }

    private static void relayout() {
        KitDocument d = doc();
        if (d == null) return;
        d.applyBindings();
        long t0 = System.nanoTime();
        layout.layout(d.root, fbW, fbH);
        layoutNanos = System.nanoTime() - t0;
    }

    public static void update(float dt) {
        // hover tweens respect the theme motion tokens (easeMsMin/Max 80/110)
        KitDocument d = doc();
        if (d == null) return;
        float speed = Math.max(1.0F, dt * 1000.0F / 95.0F);
        d.root.forEach(el -> {
            float target = el.hovered ? 1.0F : 0.0F;
            el.hoverAmount += (target - el.hoverAmount) * Math.min(1.0F, 0.35F * speed);
        });
        if (tooltipDelay > 0) {
            tooltipDelay -= dt;
        }
    }

    public static void render() {
        if (!booted) return;
        KitDocument d = doc();
        if (d == null) return;
        long t0 = System.nanoTime();
        d.applyBindings();
        draw.begin(fbW, fbH);
        draw.setFontTexture(font.texture(KitFont.REGULAR));
        paintTree(d.root);
        draw.end();
        lastRenderNanos = System.nanoTime() - t0;
        if (Double.isNaN(emaRenderNanos)) emaRenderNanos = lastRenderNanos;
        else emaRenderNanos = emaRenderNanos * 0.992 + lastRenderNanos * 0.008;
    }

    private static void paintTree(KitElement el) {
        if (!el.visible) return;
        KitStyle s = el.style;
        float x = el.x, y = el.y, w = el.w, h = el.h;
        float ha = el.hoverAmount;

        switch (el.type) {
            case "text" -> {
                // multi-line aware: the layout pass wraps into el.lines
                java.util.List<String> linesOut = el.lines.isEmpty()
                    ? java.util.List.of(textOf(el)) : el.lines;
                float fs = s.fontSize * uiScale;
                float lineH = font.lineHeight(fs);
                float blockH = linesOut.size() * lineH;
                float ty = y + (h - blockH) * 0.5F;
                float[] col = KitStyle.rgba(colorOf(el));
                int page = KitStyle.pageOf(s.fontWeight);
                for (String ln : linesOut) {
                    float tw = font.advance(page, ln) * (fs / KitFont.unit());
                    if (s.letterSpacing > 0) tw += s.letterSpacing * uiScale * Math.max(0, ln.length() - 1);
                    float tx = x;
                    if ("center".equals(s.align)) tx = x + (w - tw) * 0.5F;
                    else if ("right".equals(s.align)) tx = x + w - tw;
                    draw.text(font, page, ln, tx, ty, fs, col[0], col[1], col[2], col[3]);
                    ty += lineH;
                }
            }
            case "button" -> {
                float[] bg = KitStyle.rgba(hoverBg(el));
                float[] bc = KitStyle.rgba(hoverBorder(el));
                float cham = Math.max(s.chamfer, 3) * uiScale;
                draw.chamferRect(x, y, w, h, cham, bg[0], bg[1], bg[2], bg[3]);
                draw.border(x, y, w, h, bc[0], bc[1], bc[2], bc[3] * (0.55F + 0.45F * ha));
                // accent bar: brass normally, voltage amber when hovered
                draw.rect(x + 1, y + 2, 3 * uiScale, h - 4, 0xC7 / 255.0F + (1 - 0xC7 / 255.0F) * 0.55F * ha,
                    0x9A / 255.0F, 0x4B / 255.0F, 0.9F);
                if (el.focused) {
                    draw.border(x + 1, y + 1, w - 2, h - 2, 0.22F, 0.741F, 0.973F, 0.9F);
                }
                String t = textOf(el);
                float fs = s.fontSize * uiScale;
                float tw = layout.textWidth(el);
                draw.text(font, KitStyle.pageOf(s.fontWeight), t, x + (w - tw) * 0.5F,
                    y + (h - font.lineHeight(fs)) * 0.5F, fs, textCol(el)[0], textCol(el)[1], textCol(el)[2], textCol(el)[3]);
            }
            case "toggle" -> {
                float[] bg = KitStyle.rgba(hoverBg(el));
                float[] bc = KitStyle.rgba(hoverBorder(el));
                draw.chamferRect(x, y, w, h, 4 * uiScale, bg[0], bg[1], bg[2], bg[3]);
                draw.border(x, y, w, h, bc[0], bc[1], bc[2], bc[3]);
                float knobW = w * 0.5F - 3 * uiScale;
                if (el.on) {
                    float[] v = KitStyle.rgba("#FFB830");
                    draw.rect(x + 2, y + 2, w - 4, h - 4, v[0] * 0.14F, v[1] * 0.14F, v[2] * 0.14F, 0.75F);
                    draw.rect(x + w - knobW - 2, y + 2, knobW, h - 4, v[0], v[1], v[2], 0.95F);
                } else {
                    draw.rect(x + 2, y + 2, knobW, h - 4, 0.32F, 0.33F, 0.36F, 0.9F);
                }
            }
            case "slider" -> {
                float trackY = y + h * 0.5F - 5 * uiScale;
                draw.chamferRect(x, trackY, w, 10 * uiScale, 3 * uiScale, 0.055F, 0.071F, 0.09F, 0.95F);
                draw.border(x, trackY, w, 10 * uiScale, 0.17F, 0.21F, 0.27F, 0.9F);
                float frac = Math.max(0, Math.min(1, (el.value - el.min) / Math.max(1, el.max - el.min)));
                float[] v = KitStyle.rgba("#FFB830");
                draw.rect(x + 1, trackY + 1, Math.max(0, (w - 2) * frac), 10 * uiScale - 2, v[0] * 0.9F, v[1] * 0.9F, v[2] * 0.9F, 0.95F);
                draw.rect(x + 1 + (w - 2) * frac - 2, trackY - 2, 4, 14 * uiScale, 1.0F, 0.85F, 0.5F, 1.0F);
            }
            case "option" -> {
                for (int i = 0; i < el.options.size(); i++) {
                    float bx = x + i * (74 * uiScale + 4);
                    float bw = 74 * uiScale;
                    boolean sel = i == el.selected;
                    float[] bg = sel ? KitStyle.rgba("#2A3340") : KitStyle.rgba("#1E2631");
                    float[] bc = sel ? KitStyle.rgba("#FFB830") : KitStyle.rgba("#47586E");
                    draw.chamferRect(bx, y, bw, h, 3 * uiScale, bg[0], bg[1], bg[2], bg[3]);
                    draw.border(bx, y, bw, h, bc[0], bc[1], bc[2], bc[3]);
                    String t = el.options.get(i);
                    float fs = 12 * uiScale;
                    float tw = layout.textWidth(of(t, fs));
                    draw.text(font, KitFont.REGULAR, t, bx + (bw - tw) * 0.5F, y + (h - font.lineHeight(fs)) * 0.5F,
                        fs, sel ? 1 : 0.7F, sel ? 0.95F : 0.76F, sel ? 1 : 0.83F, 1);
                }
            }
            case "slot" -> {
                float[] bg = KitStyle.rgba(hoverBg(el));
                float[] bc = KitStyle.rgba(hoverBorder(el));
                draw.rect(x, y, w, h, bg[0], bg[1], bg[2], bg[3]);
                draw.border(x, y, w, h, bc[0], bc[1], bc[2], bc[3]);
                String t = textOf(el);
                if (!t.isEmpty()) {
                    float fs = 11 * uiScale;
                    float tw = layout.textWidth(of(t, fs));
                    draw.text(font, KitFont.REGULAR, t, x + (w - tw) * 0.5F, y + (h - font.lineHeight(fs)) * 0.5F,
                        fs, 0.65F, 0.73F, 0.83F, 0.95F);
                }
            }
            case "tab" -> {
                float[] bg = el.classes.contains("tab-selected") ? KitStyle.rgba("#1E2631") : KitStyle.rgba("#161C24");
                draw.rect(x, y, w, h, bg[0], bg[1], bg[2], bg[3]);
                draw.border(x, y, w, h, 0.16F, 0.18F, 0.23F, 0.9F);
                if (el.classes.contains("tab-selected")) {
                    draw.rect(x + 2, y + h - 2, w - 4, 2, 1.0F, 0.72F, 0.19F, 0.95F);
                }
                String t = textOf(el);
                float fs = 13 * uiScale;
                float tw = layout.textWidth(of(t, fs));
                draw.text(font, KitFont.REGULAR, t, x + (w - tw) * 0.5F, y + (h - font.lineHeight(fs)) * 0.5F,
                    fs, 0.85F, 0.9F, 0.94F, 1);
            }
            case "bar" -> {
                draw.chamferRect(x, y, w, h, 2 * uiScale, 0.07F, 0.09F, 0.12F, 1);
                float frac = Math.max(0, Math.min(1, (el.value - el.min) / Math.max(1, el.max - el.min)));
                draw.rect(x + 1, y + 1, Math.max(0, (w - 2) * frac), h - 2, 0.78F, 0.6F, 0.29F, 0.95F);
            }
            case "divider" -> draw.rect(x, y, w, Math.max(1, 1 * uiScale), 0.17F, 0.21F, 0.27F, 0.9F);
            case "spacer" -> { }
            default -> {
                // panel / column / row / slotgrid / screen
                if (!"transparent".equals(s.bg)) {
                    float[] bg = KitStyle.rgba(s.bg);
                    if (s.chamfer > 0) {
                        draw.chamferRect(x, y, w, h, s.chamfer * uiScale, bg[0], bg[1], bg[2], bg[3]);
                    } else if (s.radius > 0) {
                        draw.chamferRect(x, y, w, h, s.radius * uiScale, bg[0], bg[1], bg[2], bg[3]);
                    } else {
                        draw.rect(x, y, w, h, bg[0], bg[1], bg[2], bg[3]);
                    }
                }
                if (!"none".equals(s.border)) {
                    float[] bc = KitStyle.rgba(s.borderColorToken.startsWith("token:")
                        ? s.borderColorToken : "token:" + s.borderColorToken);
                    draw.border(x, y, w, h, bc[0], bc[1], bc[2], s.borderAlpha);
                }
            }
        }

        for (KitElement c : el.children) {
            paintTree(c);
        }
    }

    /** tiny helper to measure one-off strings (allocation-free enough for UI) */
    private static KitElement of(String t, float fs) {
        KitElement e = new KitElement("text", "", List.of(), KitStyle.resolve("text", List.of(), null));
        e.text = t;
        e.style.fontSize = fs / Math.max(0.01F, uiScale);
        return e;
    }

    private static String textOf(KitElement el) {
        return el.text == null ? "" : el.text;
    }

    private static String colorOf(KitElement el) {
        String c = el.style.colorToken;
        if (c == null) c = "textPrimary";
        if (c.startsWith("#")) return c;
        return "token:" + c;
    }

    private static String hoverBg(KitElement el) {
        if (el.pressed && el.style.activeBg != null) return el.style.activeBg;
        if (el.hovered && el.style.hoverBg != null) return el.style.hoverBg;
        return el.style.bg;
    }

    private static String hoverBorder(KitElement el) {
        if (el.focused && el.style.focusBorder != null) return el.style.focusBorder;
        if (el.hovered && el.style.hoverBorder != null) return el.style.hoverBorder;
        String c = el.style.borderColorToken;
        return c.startsWith("#") || c.startsWith("token:") ? c : "token:" + c;
    }

    private static float[] textCol(KitElement el) {
        String c = colorOf(el);
        if (el.hovered && el.style.hoverColor != null) c = el.style.hoverColor.startsWith("#")
            ? el.style.hoverColor : "token:" + el.style.hoverColor;
        if (el.pressed && el.style.activeColor != null) c = el.style.activeColor.startsWith("#")
            ? el.style.activeColor : "token:" + el.style.activeColor;
        return KitStyle.rgba(c);
    }

    // ------------------------------------------------------------------ input
    public static void mouseMove(float mx, float my) {
        mouseX = mx;
        mouseY = my;
        KitDocument d = doc();
        if (d == null) return;
        KitElement hit = d.root.pick(mx, my);
        if (hover != null) hover.hovered = false;
        hover = hit;
        if (hover != null) {
            hover.hovered = true;
            if (hover.tooltip != null) tooltipDelay = 0.35F;
        }
    }

    public static void mouseDown(int button) {
        if (hover != null) {
            hover.pressed = true;
            pressedOn = hover;
        }
    }

    public static void mouseUp(int button) {
        KitDocument d = doc();
        if (pressedOn != null) {
            pressedOn.pressed = false;
            if (pressedOn.hitTest(mouseX, mouseY) && d != null) {
                activate(pressedOn, d);
            }
            pressedOn = null;
        }
    }

    private static void activate(KitElement el, KitDocument d) {
        // control interactions
        switch (el.type) {
            case "toggle" -> {
                el.on = !el.on;
                if (el.bindValue != null) KitDocument.MODEL.set(el.bindValue, el.on);
            }
            case "option" -> {
                int idx = (int)((mouseX - el.x) / (74 * uiScale + 4));
                if (idx >= 0 && idx < el.options.size()) {
                    el.selected = idx;
                    if (el.bindValue != null) KitDocument.MODEL.set(el.bindValue, el.options.get(idx));
                }
            }
            case "slider" -> {
                float frac = Math.max(0, Math.min(1, (mouseX - el.x) / Math.max(1, el.w)));
                el.value = el.min + frac * (el.max - el.min);
                if (el.bindValue != null) KitDocument.MODEL.set(el.bindValue, Math.round(el.value));
            }
        }
        if (el.id != null && !el.id.isEmpty()) {
            UiProto.onAction(d.name, el.id, System.nanoTime());
        } else if (el.action != null) {
            UiProto.onAction(d.name, "btn-" + el.action, System.nanoTime());
        }
    }

    public static void scroll(int delta) {
        KitDocument d = doc();
        if (d == null) return;
        d.root.forEach(el -> {
            if ("scroll-area".equals(el.type) && el.hitTest(mouseX, mouseY)) {
                el.scrollY = Math.max(0, el.scrollY - delta * 18 * uiScale);
            }
        });
    }

    /** keyboard/controller navigation: arrows + tab + enter/space + gamepad. */
    public static boolean key(int glfwKey, int mods) {
        KitDocument d = doc();
        if (d == null) return false;
        switch (glfwKey) {
            case 258 -> { // TAB: cycle focus
                List<KitElement> ring = new ArrayList<>();
                d.root.forEach(el -> { if (el.focusable()) ring.add(el); });
                if (!ring.isEmpty()) {
                    int next = focusEl == null ? 0 : (ring.indexOf(focusEl) + 1) % ring.size();
                    focusEl = ring.get(next);
                }
                return true;
            }
            case 262, 265, 264, 263 -> { // arrows: directional focus
                List<KitElement> ring = new ArrayList<>();
                d.root.forEach(el -> { if (el.focusable()) ring.add(el); });
                if (ring.isEmpty()) return true;
                if (focusEl == null) {
                    focusEl = ring.get(0);
                    return true;
                }
                KitElement best = null;
                float bestScore = Float.MAX_VALUE;
                for (KitElement cand : ring) {
                    float dx = cand.centerX() - focusEl.centerX();
                    float dy = cand.centerY() - focusEl.centerY();
                    boolean dirOK = switch (glfwKey) {
                        case 262 -> dx > 4;   // right
                        case 263 -> dx < -4;  // left
                        case 265 -> dy < -4;  // up
                        default -> dy > 4;     // down
                    };
                    if (!dirOK) continue;
                    float score = Math.abs(dx) + Math.abs(dy);
                    if (score < bestScore) {
                        bestScore = score;
                        best = cand;
                    }
                }
                if (best != null) focusEl = best;
                return true;
            }
            case 32, 257 -> { // space/enter: activate focused
                if (focusEl != null) {
                    activate(focusEl, d);
                    return true;
                }
                return false;
            }
            case 261 -> { // keypad enter on sliders etc.
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    public static void text(int codepoint) {
        // no text input fields in the prototype screens; documented
    }

    public static void resize(int w, int h) {
        fbW = w;
        fbH = h;
        relayout();
    }

    public static void setPreset(String v) {
        KitDocument.MODEL.set("preset", v);
    }

    public static void shutdown() {
        booted = false;
    }

    // ---- harness helpers -----------------------------------------------------
    public static void clickById(String doc, String id) {
        for (KitDocument d : docs) {
            if (d.name.equals(doc)) {
                KitElement el = d.root.byId(id);
                if (el != null) {
                    activate(el, d);
                }
            }
        }
    }

    public static float[] elementBox(String doc, String id) {
        for (KitDocument d : docs) {
            if (d.name.equals(doc)) {
                KitElement el = d.root.byId(id);
                if (el != null) return new float[]{el.x, el.y, el.w, el.h};
            }
        }
        return null;
    }

    public static String report() {
        return String.format(Locale.ROOT,
            "kit: init=%.1fms layout=%.2fms render-ema=%.3fms last=%.3fms fb=%dx%d scale=%.2f",
            initNanos / 1e6, layoutNanos / 1e6, emaRenderNanos / 1e6, lastRenderNanos / 1e6, fbW, fbH, uiScale);
    }
}
