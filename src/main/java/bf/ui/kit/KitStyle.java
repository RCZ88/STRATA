package bf.ui.kit;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * R13 UiKit STYLE SYSTEM.
 *
 * Cascade: type defaults -> class styles (ui_kit_styles.json) -> inline
 * document styles -> state modifiers (hover/active/focus/disabled).
 *
 * Every colour resolves through the shipped UiTheme token table
 * ("token:layer1Panel", "token:powerArc", raw "#RRGGBB[AA]" also allowed),
 * so re-skinning the game means editing ui_theme.json + ui_kit_styles.json -
 * zero Java changes (the master directive's "all UI styles editable
 * independently of game logic").
 */
public final class KitStyle {
    public static final String FORMAT = "strata.ui.style.v1";

    // -- resolved values -----------------------------------------------------
    public String bg = "transparent";
    public String border = "none";
    public float radius = 0;
    public float chamfer = 0;
    public String borderColorToken = "borderStrong";
    public float borderAlpha = 0.95F;
    // S1 tactile-industrial chrome: which machined-plate treatment the host
    // paints for container elements (bevel / rivets / scanlines).
    public String chrome = "none";
    // S1: thin brass rule under a text element (section headers).
    public String rule = "none";
    // UI V2 survey signature: "amber" paints corner brackets on the focused
    // or selected element ("none" = off).
    public String brackets = "none";

    // typography
    public float fontSize = 14;
    public String fontWeight = "normal";
    // prototype typography families: "auto" (default), "body" (Barlow),
    // "display" (Chakra Petch), "mono" (IBM Plex Mono). The page resolver
    // treats display + bold weight as the BOLD atlas page.
    public String font = "auto";
    public String colorToken = "textPrimary";
    public float letterSpacing = 0; // px between glyphs (approximation)
    public String align = "left";   // left|center|right (text)
    public boolean valignCenter = false;

    // flexbox
    public String dir = "column";  // column|row
    public String justify = "start"; // start|center|end|between
    public String alignCross = "start"; // start|center|end|stretch
    public float grow = 0;
    public float shrink = 1;
    public float basis = -1;
    public float crossSize = -1;   // fixed cross-axis size (px)
    public float w = -1, h = -1;   // absolute size
    public float padL, padR, padT, padB;
    public float gap = 0;
    public int cols = 0;           // R14: slotgrid columns (0 = single row)

    // state modifiers
    public String hoverBg = null, hoverBorder = null, hoverColor = null;
    public String activeBg = null, activeColor = null;
    public String focusBorder = null;

    private static final Map<String, Map<String, JsonElement>> CLASSES = new HashMap<>();
    private static boolean loaded;

    static synchronized void loadStyles() {
        if (loaded) return;
        try (InputStream in = KitStyle.class.getResourceAsStream("/ui_kit_styles.json")) {
            if (in == null) throw new IllegalStateException("ui_kit_styles.json missing");
            JsonObject root = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                .getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                if (e.getValue().isJsonObject()) {
                    CLASSES.put(e.getKey(), flatten(e.getValue().getAsJsonObject()));
                }
            }
            loaded = true;
        } catch (Exception e) {
            System.err.println("[uikit-styles] load failed: " + e);
        }
    }

    private static Map<String, JsonElement> flatten(JsonObject o) {
        Map<String, JsonElement> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    /** resolve(type, classes..., inlineProps) -> materialized style */
    public static KitStyle resolve(String type, List<String> classes, JsonObject inline) {
        loadStyles();
        KitStyle s = new KitStyle();
        applyDefaults(s, type);
        for (String c : classes) {
            Map<String, JsonElement> spec = CLASSES.get(c);
            if (spec != null) apply(s, spec);
        }
        if (inline != null) {
            Map<String, JsonElement> spec = flatten(inline);
            apply(s, spec);
        }
        return s;
    }

    private static void applyDefaults(KitStyle s, String type) {
        switch (type) {
            case "row" -> s.dir = "row"; // the element TYPE implies the axis
            case "button" -> { s.fontSize = 13; s.colorToken = "textSecondary"; }
            case "text" -> { s.fontSize = 14; }
            case "slider" -> { s.h = 22; }
            case "toggle" -> { s.h = 22; s.w = 48; }
            // S2: tabs auto-size to their label (the F-key workspace tabs are
            // long); the class table can still pin w explicitly.
            case "tab" -> { s.w = -1; s.h = 32; }
            case "slot" -> { s.w = 56; s.h = 56; }
            case "slotgrid" -> { s.dir = "row"; s.gap = 5; s.cols = 9; }
            case "tabs" -> { s.dir = "row"; s.gap = 2; }
            case "textinput" -> { s.h = 32; s.w = 240; s.fontSize = 13; s.padL = 10; s.padR = 10; }
            case "scroll-area" -> { s.grow = 1; }
            case "bar" -> { s.h = 10; }
            // S3: the rotating item-analysis preview (120x120 default).
            case "preview" -> { s.w = 120; s.h = 120; s.fontSize = 11; }
            // S4: the live paper-doll viewport (painted through the design
            // bridge handle). v6 FIX: an explicit w is REQUIRED - without it
            // the intrinsic width measured ~16px and the doll drew at
            // scale=min(w,h)*0.88 ~= 15px (an invisible sliver).
            case "paperdoll" -> { s.w = 240; s.h = 260; s.grow = 1; }
        }
    }

    private static void apply(KitStyle s, Map<String, JsonElement> spec) {
        for (Map.Entry<String, JsonElement> e : spec.entrySet()) {
            JsonElement v = e.getValue();
            switch (e.getKey()) {
                case "bg" -> s.bg = v.getAsString();
                case "border" -> s.border = v.getAsString();
                case "borderColor" -> s.borderColorToken = colorSpec(v);
                case "borderAlpha" -> s.borderAlpha = v.getAsFloat();
                case "radius" -> s.radius = v.getAsFloat();
                case "chamfer" -> s.chamfer = v.getAsFloat();
                case "chrome" -> s.chrome = v.getAsString();
                case "rule" -> s.rule = v.getAsString();
                case "brackets" -> s.brackets = v.getAsString();
                case "fontSize" -> s.fontSize = v.getAsFloat();
                case "fontWeight" -> s.fontWeight = v.getAsString();
                case "font" -> s.font = v.getAsString();
                case "color" -> s.colorToken = colorSpec(v);
                case "letterSpacing" -> s.letterSpacing = v.getAsFloat();
                case "align" -> s.align = v.getAsString();
                case "valignCenter" -> s.valignCenter = v.getAsBoolean();
                case "dir" -> s.dir = v.getAsString();
                case "justify" -> s.justify = v.getAsString();
                case "alignCross" -> s.alignCross = v.getAsString();
                case "grow" -> s.grow = v.getAsFloat();
                case "shrink" -> s.shrink = v.getAsFloat();
                case "basis" -> s.basis = v.getAsFloat();
                case "crossSize" -> s.crossSize = v.getAsFloat();
                case "w" -> s.w = v.getAsFloat();
                case "h" -> s.h = v.getAsFloat();
                case "gap" -> s.gap = v.getAsFloat();
                case "cols" -> s.cols = v.getAsInt();
                case "pad" -> {
                    if (v.isJsonArray()) {
                        float[] p = floats(v);
                        if (p.length == 1) { s.padL = s.padR = s.padT = s.padB = p[0]; }
                        else if (p.length == 2) { s.padL = s.padR = p[0]; s.padT = s.padB = p[1]; }
                        else if (p.length == 4) { s.padL = p[0]; s.padT = p[1]; s.padR = p[2]; s.padB = p[3]; }
                    } else {
                        float p = v.getAsFloat();
                        s.padL = s.padR = s.padT = s.padB = p;
                    }
                }
                case "hoverBg" -> s.hoverBg = v.getAsString();
                case "hoverBorder" -> s.hoverBorder = v.getAsString();
                case "hoverColor" -> s.hoverColor = colorSpec(v);
                case "activeBg" -> s.activeBg = v.getAsString();
                case "activeColor" -> s.activeColor = colorSpec(v);
                case "focusBorder" -> s.focusBorder = v.getAsString();
            }
        }
    }

    private static String colorSpec(JsonElement v) {
        if (v.isJsonObject() && v.getAsJsonObject().has("token")) {
            return "token:" + v.getAsJsonObject().get("token").getAsString();
        }
        return v.getAsString();
    }

    private static float[] floats(JsonElement v) {
        List<Float> out = new ArrayList<>();
        for (JsonElement e : v.getAsJsonArray()) out.add(e.getAsFloat());
        float[] a = new float[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    // -- colour resolution through the shipped theme --------------------------
    /** STRATA-1.0.1 UI FIX: fully transparent, returned for "transparent" /
    *  "none" specs. A SHARED immutable instance - callers on the render path
    *  only ever read [0..3]; never write into it. */
    public static final float[] CLEAR = { 0, 0, 0, 0 };

    public static float[] rgba(String spec) {
        if (spec == null) return CLEAR;
        // STRATA-1.0.1 UI FIX (magenta elimination): "transparent"/"none"
        // previously fell through to the {1,0,1,1} debug sentinel and painted
        // magenta plates/borders everywhere a style said "no fill". These
        // names are an explicit "paint nothing" contract - the sentinel only
        // stays for genuinely malformed specs.
        if ("transparent".equals(spec) || "none".equals(spec)) return CLEAR;
        float alpha = 1.0F;
        String hex = spec;
        if (spec.startsWith("token:")) {
            int argb = bf.ui.UiTheme.argb(spec.substring(6));
            float[] f = bf.ui.UiTheme.rgba(spec.substring(6));
            if (spec.length() == 8 && spec.matches("token:[0-9A-Fa-f]{8}")) {
                // token names never carry alpha; handled by hex path only
            }
            return f;
        }
        if (hex.length() == 9 && hex.startsWith("#")) {
            alpha = Integer.parseInt(hex.substring(7, 9), 16) / 255.0F;
            hex = hex.substring(0, 7);
        }
        if (hex.length() == 7 && hex.startsWith("#")) {
            int rgb = Integer.parseInt(hex.substring(1), 16);
            return new float[]{ ((rgb >> 16) & 255) / 255.0F, ((rgb >> 8) & 255) / 255.0F,
                (rgb & 255) / 255.0F, alpha };
        }
        return new float[]{ 1, 0, 1, 1 };
    }

    public static int pageOf(String weight) {
        return "bold".equalsIgnoreCase(weight) ? KitFont.BOLD : KitFont.REGULAR;
    }

    /** style-aware font page: explicit family wins (mono/display/body), then
     *  the weight. Unknown family names degrade to the classic weight rule so
     *  a typo in a document can never crash the paint pass. */
    public static int pageOf(KitStyle s) {
        if (s != null && s.font != null) {
            switch (s.font.toLowerCase(java.util.Locale.ROOT)) {
                case "mono": return KitFont.MONO;
                case "display": return KitFont.BOLD;
                case "body": return KitFont.REGULAR;
                default: { } // "auto" and unknowns fall through to the weight rule
            }
        }
        return pageOf(s != null ? s.fontWeight : "normal");
    }

    /** parse helper for documents. */
    public static JsonObject parse(InputStream in) {
        return JsonParser.parseString(new String(readAll(in), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static byte[] readAll(InputStream in) {
        try (java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unused")
    private static Gson gson() { return new Gson(); }
}
