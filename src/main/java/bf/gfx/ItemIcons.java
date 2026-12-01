package bf.gfx;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * STRATA GROUP 6 (UX & GEAR): the item icon plan, made real.
 *
 * Before G6 every inventory/hotbar/recipe icon routed through the ONE generic
 * isometric block-cube swatch (Ui2D.icon) or a flat atlas tile - so a 30-voxel
 * machine and a lump of dirt looked IDENTICAL in the inventory. That was the
 * "why are machines represented by a block" complaint. The G6 icon plan:
 *
 *   MODEL  - machine blocks (category "machine", renderType 3) get a MINIATURE
 *           PROJECTION of their own .boxmodel.json: every bone cube is
 *           projected isometrically, depth-sorted painter-style, and drawn as
 *           three shaded faces with the model's own colors. The machine's icon
 *           IS its model - zero art assets needed, always in sync.
 *   GLYPH  - tools/materials get hand-authored vector glyphs (pickaxe heads,
 *           sword blades, chisels, billets, capacitors, cores) painted from
 *           each item's paintBase/paintAccent + tool tier palette.
 *   CUBE   - plain build blocks keep the classic iso cube (correct there).
 *
 * The icon geometry itself is fully headless-testable: specOf() resolves the
 * IconSpec for any item id, and geometry() returns the drawn quad list with
 * colors so tests can assert coverage, distinctness and NO machine routing to
 * the plain-cube path. No GL call happens outside draw().
 */
public final class ItemIcons {

    public enum Kind { CUBE, MODEL, GLYPH }

    /** One resolved icon: what to draw and where the data came from. */
    public static final class IconSpec {
        public final int itemId;
        public final Kind kind;
        public final String modelKey;      // MODEL: boxmodels/<modelKey>.json
        public final String glyphKey;      // GLYPH: glyph family
        IconSpec(int itemId, Kind kind, String modelKey, String glyphKey) {
            this.itemId = itemId; this.kind = kind; this.modelKey = modelKey; this.glyphKey = glyphKey;
        }
    }

    /** One drawable quad (screen-space polygon + color) - the testable geometry. */
    public static final class IconQuad {
        public final float[] xy = new float[8];   // 4 corner pairs
        public final float r, g, b, a;
        IconQuad(float[] xy, float r, float g, float b, float a) {
            System.arraycopy(xy, 0, this.xy, 0, 8);
            this.r = r; this.g = g; this.b = b; this.a = a;
        }
    }

    // ---------------------------------------------------------------- cache

    private static final Map<Integer, IconSpec> SPECS = new HashMap<>();
    private static final Map<String, List<Cube>> MODELS = new HashMap<>();
    private static final Map<String, List<IconQuad>> GEOMETRY = new HashMap<>();

    private static final class Cube {
        final float x0, y0, z0, x1, y1, z1;
        final float r, g, b;
        Cube(float[] o, float[] s, int color) {
            x0 = o[0]; y0 = o[1]; z0 = o[2];
            x1 = o[0] + s[0]; y1 = o[1] + s[1]; z1 = o[2] + s[2];
            r = ((color >> 16) & 0xFF) / 255f;
            g = ((color >> 8) & 0xFF) / 255f;
            b = (color & 0xFF) / 255f;
        }
    }

    // ---------------------------------------------------------------- public API

    /** Resolves (and caches) the icon spec for an item id. Never null. */
    public static IconSpec specOf(int itemId) {
        IconSpec s = SPECS.get(itemId);
        if (s == null) { s = resolve(itemId); SPECS.put(itemId, s); }
        return s;
    }

    /** The drawable quad list for a spec's icon (MODEL: projected cubes,
     *  GLYPH: authored glyph quads). Cached; pure math - no GL. */
    public static List<IconQuad> geometry(int itemId) {
        IconSpec spec = specOf(itemId);
        if (spec.kind == Kind.CUBE) return List.of();           // legacy cube path
        String key = spec.kind == Kind.MODEL ? "M:" + spec.modelKey : "G:" + spec.glyphKey + ":" + itemId;
        List<IconQuad> q = GEOMETRY.get(key);
        if (q == null) {
            q = spec.kind == Kind.MODEL ? projectModel(spec.modelKey) : glyph(itemId, spec.glyphKey);
            GEOMETRY.put(key, q);
        }
        return q;
    }

    /** The single routing point every icon draw site must call. CUBE falls
     *  back to the legacy Ui2D cube swatch; MODEL/GLYPH draw real geometry
     *  (unit-space [0..1] quads scaled into the x,y,s box). */
    public static void draw(Ui2D ui, float x, float y, float s, int itemId,
                            int layerTop, int layerSide, int layerFlat) {
        IconSpec spec = specOf(itemId);
        if (spec.kind == Kind.CUBE) {
            // legacy: blocks keep the iso cube / flat tile
            if (layerFlat >= 0 && layerTop < 0 && layerSide < 0) ui.iconFlat(x, y, s, layerFlat);
            else ui.icon(x, y, s, layerTop, layerSide);
            return;
        }
        for (IconQuad q : geometry(itemId)) {
            float[] xy = new float[8];
            for (int i = 0; i < 4; i++) {
                xy[i * 2] = x + q.xy[i * 2] * s;
                xy[i * 2 + 1] = y + q.xy[i * 2 + 1] * s;
            }
            ui.quadCorners(xy, new float[]{0, 0, 1, 0, 1, 1, 0, 1}, Ui2D.LAYER_SOLID, q.r, q.g, q.b, q.a);
        }
    }

    // ---------------------------------------------------------------- resolution

    private static IconSpec resolve(int itemId) {
        if (itemId >= bf.game.Tools.BASE) {
            bf.game.Tools.Def t = bf.game.Tools.def(itemId);
            if (t != null) return new IconSpec(itemId, Kind.GLYPH, null, glyphKeyForTool(t));
            bf.game.ItemRegistry.ItemDef d = bf.game.ItemRegistry.get().def(itemId);
            if (d != null) return new IconSpec(itemId, Kind.GLYPH, null, glyphKeyForItem(d.key, d.category));
            return new IconSpec(itemId, Kind.CUBE, null, null);
        }
        // block items: machine category -> MODEL of its own boxmodel
        String key = bf.game.Blocks.key(itemId);
        String cat = bf.game.Blocks.category(itemId);
        if ("machine".equals(cat)) {
            String mk = key != null && !key.isEmpty() ? key : null;
            if (mk != null && loadModel(mk) != null) return new IconSpec(itemId, Kind.MODEL, mk, null);
        }
        return new IconSpec(itemId, Kind.CUBE, null, null);
    }

    private static String glyphKeyForTool(bf.game.Tools.Def t) {
        if (t.kind == bf.game.Tools.Kind.CHISEL) return "chisel";
        if (t.kind == bf.game.Tools.Kind.SWORD) return "sword";
        if (t.kind == bf.game.Tools.Kind.PICKAXE) return "pickaxe";
        if (t.kind == bf.game.Tools.Kind.AXE) return "axe";
        if (t.kind == bf.game.Tools.Kind.SHOVEL) return "shovel";
        return "rod";
    }

    private static String glyphKeyForItem(String key, bf.game.ItemRegistry.Category cat) {
        if (key.contains("pickaxe") || key.contains("pick")) return "pickaxe";
        if (key.contains("sword") || key.contains("blade") || key.contains("pike") || key.contains("maul")) return "sword";
        if (key.contains("chisel")) return "chisel";
        if (key.contains("billet") || key.contains("ingot")) return "billet";
        if (key.contains("stick") || key.contains("rod")) return "rod";
        if (key.contains("potion")) return "potion";
        if (key.contains("cell") || key.contains("capacitor") || key.contains("core") && cat == bf.game.ItemRegistry.Category.CORE) return "cell";
        if (cat == bf.game.ItemRegistry.Category.CORE) return "core";
        if (cat == bf.game.ItemRegistry.Category.CONSUMABLE) return "potion";
        if (cat == bf.game.ItemRegistry.Category.MATERIAL) return "billet";
        return "rod";
    }

    // ---------------------------------------------------------------- boxmodel load

    private static List<Cube> loadModel(String modelKey) {
        List<Cube> cached = MODELS.get(modelKey);
        if (cached != null) return cached;
        String json = null;
        try {
            Path local = Path.of("boxmodels/" + modelKey + ".json");
            if (Files.exists(local)) json = Files.readString(local);
            else {
                try (InputStream in = ItemIcons.class.getResourceAsStream("/boxmodels/" + modelKey + ".json")) {
                    if (in != null) json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ignored) { }
        if (json == null) return null;
        List<Cube> cubes = new ArrayList<>();
        try {
            JsonObject root = new Gson().fromJson(json, JsonObject.class);
            JsonArray bones = root.has("bones") ? root.getAsJsonArray("bones") : new JsonArray();
            for (JsonElement be : bones) {
                JsonObject bone = be.getAsJsonObject();
                if (!bone.has("cubes")) continue;
                for (JsonElement ce : bone.getAsJsonArray("cubes")) {
                    JsonObject c = ce.getAsJsonObject();
                    if (!c.has("origin") || !c.has("size")) continue;
                    int color = 0x3A3F45;
                    if (c.has("color")) {
                        String cs = c.get("color").getAsString();
                        if (cs.startsWith("#")) cs = cs.substring(1);
                        try { color = 0xFF000000 | (int) Long.parseLong(cs, 16); } catch (NumberFormatException ignored) { }
                    }
                    cubes.add(new Cube(arr(c.getAsJsonArray("origin")), arr(c.getAsJsonArray("size")), color));
                }
            }
        } catch (Exception e) { return null; }
        if (cubes.isEmpty()) return null;
        MODELS.put(modelKey, cubes);
        return cubes;
    }

    private static float[] arr(JsonArray a) {
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    // ---------------------------------------------------------------- MODEL projection

    /** Isometric painter's projection of the model's cubes into s x s.
     *  Pure math; returns the quad list (tests + the GL draw share it). */
    private static List<IconQuad> projectModel(String modelKey) {
        List<Cube> cubes = loadModel(modelKey);
        List<IconQuad> out = new ArrayList<>();
        if (cubes == null || cubes.isEmpty()) return out;
        // model bounds
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (Cube c : cubes) {
            minX = Math.min(minX, c.x0); minY = Math.min(minY, c.y0); minZ = Math.min(minZ, c.z0);
            maxX = Math.max(maxX, c.x1); maxY = Math.max(maxY, c.y1); maxZ = Math.max(maxZ, c.z1);
        }
        float spanX = maxX - minX, spanY = maxY - minY, spanZ = maxZ - minZ;
        // iso extent: screen x range = (spanX + spanZ) * 0.866, y range = (spanX+spanZ)*0.5 + spanY
        float extX = (spanX + spanZ) * 0.8660254f;
        float extY = (spanX + spanZ) * 0.5f + spanY;
        float scale = 1.0f / Math.max(Math.max(extX, extY), 1e-4f);   // normalize into unit box
        // depth sort: draw far cubes first (back-to-front by x+z+y)
        List<Cube> sorted = new ArrayList<>(cubes);
        sorted.sort((a, b) -> Float.compare(a.x0 + a.z0 + a.y0, b.x0 + b.z0 + b.y0));
        // project into [0..1] then flip to screen space (y down) in draw()
        for (Cube c : sorted) {
            // 8 corners in model space -> centered iso space
            float[][] p = new float[8][];
            int i = 0;
            for (float vy : new float[]{c.y0, c.y1}) {
                for (float[] xz : new float[][]{{c.x0, c.z0}, {c.x1, c.z0}, {c.x1, c.z1}, {c.x0, c.z1}}) {
                    float mx = xz[0] - (minX + maxX) / 2, mz = xz[1] - (minZ + maxZ) / 2, my = vy - (minY + maxY) / 2;
                    p[i++] = new float[]{
                            (mx - mz) * 0.8660254f * scale,
                            ((mx + mz) * 0.5f - my) * scale,   // +y up in model = up here
                            (mx + mz) * 0.5f + my * 0.0f        // depth scratch
                    };
                }
            }
            // p: [0..3] bottom ring (y0), [4..7] top ring (y1)
            // corners: 0=(x0,z0) 1=(x1,z0) 2=(x1,z1) 3=(x0,z1)
            // visible faces for this projection: top (4,5,6,7), left/front-lower (0,3,7,4) z0 face,
            // right face (1,2,6,5) x1 side
            // top face (light 1.15)
            out.add(new IconQuad(quad(p[4], p[5], p[6], p[7]), c.r * 1.15f + 0.03f, c.g * 1.15f + 0.03f, c.b * 1.15f + 0.03f, 1f));
            // front-left face (z = z0 side, 0.62 shade)
            out.add(new IconQuad(quad(p[0], p[4], p[7], p[3]), c.r * 0.62f, c.g * 0.62f, c.b * 0.62f, 1f));
            // front-right face (x = x1 side, 0.40 shade)
            out.add(new IconQuad(quad(p[1], p[2], p[6], p[5]), c.r * 0.40f, c.g * 0.40f, c.b * 0.40f, 1f));
        }
        return out;
    }

    private static float[] quad(float[] a, float[] b, float[] c, float[] d) {
        // to unit icon space [0,1]: x as-is, y flipped (icon y down), centered
        return new float[]{
                a[0] + 0.5f, -a[1] + 0.5f,
                b[0] + 0.5f, -b[1] + 0.5f,
                c[0] + 0.5f, -c[1] + 0.5f,
                d[0] + 0.5f, -d[1] + 0.5f
        };
    }

    // ---------------------------------------------------------------- GLYPH authoring

    /** Vector glyphs painted with the item's own palette. All coordinates in
     *  [0..1] unit space (y down); draw() scales to x,y,s. */
    private static List<IconQuad> glyph(int itemId, String glyphKey) {
        float[] base = {0.55f, 0.55f, 0.58f}, accent = {0.78f, 0.60f, 0.29f};
        int tierIdx = -1;
        if (itemId >= bf.game.Tools.BASE) {
            bf.game.Tools.Def t = bf.game.Tools.def(itemId);
            if (t != null) { tierIdx = t.tier.ordinal(); }
        }
        bf.game.ItemRegistry.ItemDef d = itemId >= bf.game.Tools.BASE ? bf.game.ItemRegistry.get().def(itemId) : null;
        String pb = d != null ? d.paintBase : null, pa = d != null ? d.paintAccent : null;
        if (pb != null) base = hex(pb);
        if (pa != null) accent = hex(pa);
        // tool tier overrides when no explicit paints
        if (tierIdx >= 0 && (pb == null)) {
            float[][] tiers = {
                    {0.48f, 0.35f, 0.22f},  // wood  salvaged
                    {0.42f, 0.42f, 0.46f},  // stone basalt
                    {0.72f, 0.47f, 0.29f},  // copper brass-arc
                    {0.58f, 0.58f, 0.62f},  // iron riveted
                    {0.62f, 0.88f, 1.00f}   // diamond resonance
            };
            base = tiers[Math.min(tierIdx, tiers.length - 1)];
            accent = new float[]{Math.min(1, base[0] + 0.2f), Math.min(1, base[1] + 0.2f), Math.min(1, base[2] + 0.2f)};
        }
        List<IconQuad> out = new ArrayList<>();
        switch (glyphKey) {
            case "pickaxe" -> {
                handle(out, accent);                                   // diagonal handle
                box(out, 0.10f, 0.16f, 0.80f, 0.13f, base);            // head bar
                box(out, 0.16f, 0.05f, 0.10f, 0.16f, base);             // left pick
                box(out, 0.74f, 0.05f, 0.10f, 0.16f, base);            // right pick
            }
            case "axe" -> {
                handle(out, accent);
                box(out, 0.52f, 0.06f, 0.30f, 0.26f, base);            // axe head
                box(out, 0.56f, 0.10f, 0.10f, 0.18f, accent);
            }
            case "shovel" -> {
                handle(out, accent);
                box(out, 0.38f, 0.04f, 0.24f, 0.30f, base);            // spade blade
                box(out, 0.42f, 0.34f, 0.16f, 0.06f, accent);
            }
            case "sword" -> {
                box(out, 0.42f, 0.04f, 0.16f, 0.62f, base);            // blade
                box(out, 0.30f, 0.62f, 0.40f, 0.07f, accent);          // crossguard
                box(out, 0.46f, 0.68f, 0.08f, 0.26f, accent);          // grip
                box(out, 0.44f, 0.02f, 0.12f, 0.06f, accent);          // tip
            }
            case "chisel" -> {
                handle(out, accent);
                box(out, 0.52f, 0.10f, 0.18f, 0.30f, base);            // hardened shaft
                box(out, 0.56f, 0.04f, 0.10f, 0.08f, accent);          // bright tip
                box(out, 0.48f, 0.38f, 0.26f, 0.05f, base);            // strike cap
            }
            case "billet" -> {
                ingot(out, 0.10f, 0.30f, base, accent);
                ingot(out, 0.42f, 0.30f, base, accent);
                ingot(out, 0.26f, 0.10f, base, accent);
            }
            case "rod" -> {
                box(out, 0.18f, 0.08f, 0.64f, 0.09f, base);
                box(out, 0.22f, 0.08f, 0.08f, 0.09f, accent);
                box(out, 0.70f, 0.08f, 0.12f, 0.09f, accent);
            }
            case "cell" -> {
                box(out, 0.22f, 0.10f, 0.56f, 0.52f, base);            // canister
                box(out, 0.30f, 0.18f, 0.40f, 0.22f, accent);          // window
                box(out, 0.40f, 0.34f, 0.20f, 0.20f, cyan());          // charge core
            }
            case "core" -> {
                diamond(out, 0.5f, 0.5f, 0.42f, accent);
                diamond(out, 0.5f, 0.5f, 0.24f, cyan());
                diamond(out, 0.5f, 0.5f, 0.10f, new float[]{1f, 1f, 1f});
            }
            case "potion" -> {
                box(out, 0.36f, 0.10f, 0.28f, 0.46f, base);            // flask
                box(out, 0.42f, 0.30f, 0.16f, 0.24f, accent);          // fill
                box(out, 0.44f, 0.02f, 0.12f, 0.10f, new float[]{0.8f, 0.8f, 0.85f}); // cork
            }
            default -> box(out, 0.2f, 0.2f, 0.6f, 0.6f, base);
        }
        return out;
    }

    private static void handle(List<IconQuad> out, float[] col) {
        // diagonal rod from bottom-left to top-right
        for (int i = 0; i < 6; i++) {
            float t0 = i / 6f, t1 = (i + 1) / 6f;
            box(out, 0.14f + t0 * 0.60f, 0.86f - t0 * 0.66f - 0.045f,
                    0.14f + t1 * 0.60f - (0.14f + t0 * 0.60f) + 0.06f, 0.07f, col);
        }
    }

    private static void box(List<IconQuad> out, float x, float y, float w, float h, float[] c) {
        out.add(new IconQuad(new float[]{x, y, x + w, y, x + w, y + h, x, y + h}, c[0], c[1], c[2], 1f));
        // 1px darker bottom-right shade for a machined read
        out.add(new IconQuad(new float[]{x, y + h - 0.03f, x + w, y + h - 0.03f, x + w, y + h, x, y + h},
                c[0] * 0.55f, c[1] * 0.55f, c[2] * 0.55f, 1f));
    }

    private static void ingot(List<IconQuad> out, float x, float y, float[] base, float[] accent) {
        // trapezoid billet: top face lighter, front face base
        out.add(new IconQuad(new float[]{x + 0.05f, y + 0.07f, x + 0.25f, y + 0.07f, x + 0.25f, y + 0.18f, x + 0.05f, y + 0.18f},
                accent[0], accent[1], accent[2], 1f));
        out.add(new IconQuad(new float[]{x + 0.05f, y + 0.07f, x, y + 0.18f, x + 0.20f, y + 0.30f, x + 0.25f, y + 0.18f},
                base[0], base[1], base[2], 1f));
        out.add(new IconQuad(new float[]{x + 0.05f, y + 0.18f, x, y + 0.18f, x, y + 0.30f, x + 0.05f, y + 0.30f},
                base[0] * 0.6f, base[1] * 0.6f, base[2] * 0.6f, 1f));
        out.add(new IconQuad(new float[]{x + 0.25f, y + 0.18f, x + 0.20f, y + 0.30f, x + 0.05f, y + 0.30f, x + 0.05f, y + 0.18f},
                base[0] * 0.75f, base[1] * 0.75f, base[2] * 0.75f, 1f));
    }

    private static void diamond(List<IconQuad> out, float cx, float cy, float r, float[] c) {
        out.add(new IconQuad(new float[]{cx - r, cy, cx, cy - r, cx + r, cy, cx, cy + r}, c[0], c[1], c[2], 1f));
    }

    private static float[] cyan() { return new float[]{0.20f, 0.90f, 1.00f}; }

    private static float[] hex(String h) {
        try {
            String s = h.startsWith("#") ? h.substring(1) : h;
            int v = (int) Long.parseLong(s, 16);
            return new float[]{((v >> 16) & 0xFF) / 255f, ((v >> 8) & 0xFF) / 255f, (v & 0xFF) / 255f};
        } catch (Exception e) { return new float[]{0.55f, 0.55f, 0.58f}; }
    }

    private ItemIcons() { }
}
