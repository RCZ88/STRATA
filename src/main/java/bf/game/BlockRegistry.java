package bf.game;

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
 * Loads blocks.json, exposes immutable Defs, and round-trips edits (F7).
 * Rendering-side paint recipes are kept here so Atlas can bake from them.
 */
public final class BlockRegistry {
    public static final class Tex {
        public final String paint;
        public final int base, accent, alpha;
        public final int spread, seed;
        /** Phase 8: paint kind "png" - texture stem inside resources/textures/. */
        public final String png;
        /** Phase 7: authored DesignBridge Studio texture recipe (paint kind
         *  "layers") - fill/brick/noise/veins/scatter/bevel/gradient/outline
         *  layer list, painted by Atlas in order. */
        public final List<Layer> layers = new ArrayList<>();
        Tex(JsonObject o) {
            paint = o.has("paint") ? o.get("paint").getAsString() : "speckle";
            base = color(o, "base", 0x7F7F7F);
            accent = color(o, "accent", 0x4A4A4A);
            alpha = o.has("alpha") ? o.get("alpha").getAsInt() : 255;
            spread = o.has("spread") ? o.get("spread").getAsInt() : 10;
            seed = o.has("seed") ? o.get("seed").getAsInt() : 0;
            png = o.has("texture") && paint.equals("png") ? o.get("texture").getAsString() : null;
            if (paint.equals("layers") && o.has("layers")) {
                for (var le : o.getAsJsonArray("layers")) {
                    JsonObject lo = le.getAsJsonObject();
                    Layer l = new Layer();
                    l.kind = lo.has("kind") ? lo.get("kind").getAsString() : "fill";
                    l.color = color(lo, "color", 0x7F7F7F);
                    l.colorAlpha = colorAlpha(lo, "color");
                    l.dark = color(lo, "dark", 0x1A1A1C);
                    l.darkAlpha = colorAlpha(lo, "dark");
                    l.light = color(lo, "light", 0xEAE6DF);
                    l.lightAlpha = colorAlpha(lo, "light");
                    l.from = color(lo, "from", 0x7F7F7F);
                    l.fromAlpha = colorAlpha(lo, "from");
                    l.to = color(lo, "to", 0x4A4A4A);
                    l.toAlpha = colorAlpha(lo, "to");
                    l.mortar = color(lo, "mortar", 0x22252A);
                    l.w = lo.has("w") ? lo.get("w").getAsInt() : 8;
                    l.h = lo.has("h") ? lo.get("h").getAsInt() : 8;
                    l.line = lo.has("line") ? lo.get("line").getAsInt() : 1;
                    l.jitter = lo.has("jitter") ? lo.get("jitter").getAsFloat() : 0f;
                    l.scale = lo.has("scale") ? lo.get("scale").getAsInt() : 3;
                    l.amount = lo.has("amount") ? lo.get("amount").getAsFloat() : 0.5f;
                    l.size = lo.has("size") ? lo.get("size").getAsInt() : 1;
                    l.width = lo.has("width") ? lo.get("width").getAsInt() : 1;
                    l.seed = lo.has("seed") ? lo.get("seed").getAsInt() : 0;
                    l.dir = lo.has("dir") ? lo.get("dir").getAsString() : "v";
                    layers.add(l);
                }
            }
        }
        /** Alpha nibble of an 8-digit #RRGGBBAA color (blend weight), 0..1. */
        private static float colorAlpha(JsonObject o, String k) {
            if (!o.has(k)) return 1f;
            String s = o.get(k).getAsString();
            if (s.startsWith("#")) s = s.substring(1);
            if (s.length() != 8) return 1f;
            try { return (Integer.parseInt(s.substring(6, 8), 16)) / 255f; } catch (NumberFormatException e) { return 1f; }
        }
        /** One authored paint layer (DesignBridge recipe export). */
        public static final class Layer {
            public String kind;
            public int color, dark, light, from, to, mortar;
            public float colorAlpha = 1f, darkAlpha = 1f, lightAlpha = 1f, fromAlpha = 1f, toAlpha = 1f;
            public int w, h, line, scale, size, width, seed;
            public float jitter, amount;
            public String dir = "v";
        }
        private static int color(JsonObject o, String k, int def) {
            if (!o.has(k)) return def;
            String s = o.get(k).getAsString();
            if (s.startsWith("#")) s = s.substring(1);
            // Round 4 Issue B ROOT CAUSE: 6-digit hex parsed WITHOUT the alpha
            // nibble produced 0x00242424-style colors; any paint branch that
            // assigns `c = accent` raw then wrote TRANSPARENT pixels into
            // opaque ore/lantern/brick tiles (see-through holes in "solid"
            // blocks). Force full alpha at the loader: a texture base/accent
            // color is always opaque; per-tile alpha is applied by Atlas.
            try { return 0xFF000000 | (int) Long.parseLong(s, 16); } catch (NumberFormatException e) { return def; }
        }
    }

    public static final class Def {
        public final int id;
        public final String key, name, category, support;
        public final boolean solid, opaque, cutout, translucent, liquid, cross, replaceable, emissive;
        /** 0 = full cube, 1 = X cross (flora), 2 = flat ground quad (lily pad). */
        public final int renderType;
        /** GROUP 6: shape-kit bitmask (bit0=CUBE only, 1=full Core-12 kit).
         *  Blocks whose material cannot hold chiseled forms (soil, flora,
         *  ore, machines, liquids) declare 1; build materials (stone, wood,
         *  built, metal, glass, structure, industrial) declare 15. */
        public final int shapeLayers;
        /** Wave 1 Two-World terrain class: "N" natural (fractional-height
         *  terrain), "S" surface-attached (flora/decor anchored to the
         *  fractional ground), "R" rigid (default; industrial/machines/ores).
         *  Omitted in blocks.json -> "R". */
        public final String terrainClass;
        public final int light, opacity, flowTicks;
        public final float hardness, roughness, metallic;
        // ---- Phase 3A structural properties (blocks.json) ----
        public final float mass, compressiveStrength;
        /** Cantilever span in blocks; -1 = infinite anchor (bedrock/monolith). */
        public final int maxHorizontalSupport;
        /** Optional drop table: null = drop itself, "none" = drop nothing. */
        public final String dropId;
        public final int dropCount;
        public final Tex top, bottom, side;
        /** Atlas layer indices, assigned by Atlas.bake(). -1 = not baked yet. */
        public int layerTop = -1, layerBottom = -1, layerSide = -1;

        // accessors used by generated Blocks.java and callers
        public boolean solid() { return solid; }
        public boolean opaque() { return opaque; }
        public boolean cross() { return cross; }
        public boolean cutout() { return cutout; }
        public boolean translucent() { return translucent; }
        public boolean liquid() { return liquid; }
        public boolean replaceable() { return replaceable; }
        public boolean emissive() { return emissive; }
        public int light() { return light; }
        public int opacity() { return opacity; }
        public float hardness() { return hardness; }
        public float roughness() { return roughness; }
        public float metallic() { return metallic; }
        public int flowTicks() { return flowTicks; }
        public String name() { return name; }
        public String key() { return key; }
        public String category() { return category; }
        public String support() { return support; }
        public String terrainClass() { return terrainClass; }
        public int renderType() { return renderType; }
        public int shapeLayers() { return shapeLayers; }
        public float mass() { return mass; }
        public float compressiveStrength() { return compressiveStrength; }
        public int maxHorizontalSupport() { return maxHorizontalSupport; }
        public String dropId() { return dropId; }
        public int dropCount() { return dropCount; }
        Def(JsonObject o) {
            id = o.get("id").getAsInt();
            key = o.get("key").getAsString();
            name = o.has("name") ? o.get("name").getAsString() : key;
            category = o.has("category") ? o.get("category").getAsString() : "none";
            solid = o.has("solid") && o.get("solid").getAsBoolean();
            opaque = o.has("opaque") && o.get("opaque").getAsBoolean();
            cutout = o.has("cutout") && o.get("cutout").getAsBoolean();
            translucent = o.has("translucent") && o.get("translucent").getAsBoolean();
            liquid = o.has("liquid") && o.get("liquid").getAsBoolean();
            cross = o.has("cross") && o.get("cross").getAsBoolean();
            replaceable = o.has("replaceable") && o.get("replaceable").getAsBoolean();
            emissive = o.has("emissive") && o.get("emissive").getAsBoolean();
            renderType = o.has("renderType") ? o.get("renderType").getAsInt() : (cross ? 1 : 0);
            shapeLayers = o.has("shapeLayers") ? o.get("shapeLayers").getAsInt() : 1;
            String tc = o.has("terrainClass") ? o.get("terrainClass").getAsString() : "R";
            terrainClass = tc.equals("N") || tc.equals("S") ? tc : "R";
            light = o.has("light") ? o.get("light").getAsInt() : 0;
            opacity = o.has("opacity") ? o.get("opacity").getAsInt() : (opaque ? 15 : 0);
            flowTicks = o.has("flowTicks") ? o.get("flowTicks").getAsInt() : 5;
            hardness = o.has("hardness") ? o.get("hardness").getAsFloat() : 1f;
            roughness = o.has("roughness") ? o.get("roughness").getAsFloat() : 0.9f;
            metallic = o.has("metallic") ? o.get("metallic").getAsFloat() : 0f;
            support = o.has("support") ? o.get("support").getAsString() : "none";
            mass = o.has("mass") ? o.get("mass").getAsFloat() : 0f;
            compressiveStrength = o.has("compressiveStrength") ? o.get("compressiveStrength").getAsFloat() : 0f;
            maxHorizontalSupport = o.has("maxHorizontalSupport") ? o.get("maxHorizontalSupport").getAsInt() : 0;
            dropId = o.has("dropId") ? o.get("dropId").getAsString() : null;
            dropCount = o.has("dropCount") ? o.get("dropCount").getAsInt() : 1;
            JsonObject tx = o.has("textures") && o.get("textures").isJsonObject() ? o.getAsJsonObject("textures") : new JsonObject();
            if (tx.has("all")) {
                Tex all = new Tex(tx.getAsJsonObject("all"));
                top = bottom = side = all;
            } else {
                top = tx.has("top") ? new Tex(tx.getAsJsonObject("top")) : null;
                bottom = tx.has("bottom") ? new Tex(tx.getAsJsonObject("bottom")) : null;
                side = tx.has("side") ? new Tex(tx.getAsJsonObject("side")) : null;
            }
        }
    }

    /** Number of break-stage crack overlay tiles baked after all block tiles. */
    public static final int CRACK_STAGES = 10;
    private static volatile int crackBaseLayer = -1;

    /** First atlas layer of the crack overlay strip (-1 until Atlas.bake runs). */
    public static int crackBase() { return crackBaseLayer; }

    /** Internal: Atlas publishes the crack strip position here during bake. */
    public static void setCrackBase(int base) { crackBaseLayer = base; }

    /** Compat alias: atlas layer for a block's side tile. */
    public int tiles(int id) { return defs.get(id).layerSide >= 0 ? defs.get(id).layerSide : defs.get(id).layerTop; }

    private static BlockRegistry instance;
    private final List<Def> defs = new ArrayList<>();
    private final Map<String, Integer> ids = new HashMap<>();

    public static BlockRegistry get() {
        if (instance == null) instance = new BlockRegistry();
        return instance;
    }

    public static void load() throws Exception {
        instance = new BlockRegistry();
        String json;
        Path local = Path.of("blocks.json");
        if (Files.exists(local)) {
            json = Files.readString(local);
        } else {
            try (InputStream in = BlockRegistry.class.getResourceAsStream("/blocks.json")) {
                if (in == null) throw new IllegalStateException("blocks.json not found");
                json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        instance.parse(json);
        // G5.5a: validate the unified asset manifest against the live registry
        try { AssetManifest.loadAndValidate(); } catch (Exception am) { System.out.println("[manifest] validator failed: " + am); }
    }

    private void parse(String json) {
        JsonObject root = new Gson().fromJson(json, JsonObject.class);
        JsonArray arr = root.getAsJsonArray("blocks");
        int expected = 0;
        for (JsonElement e : arr) {
            Def d = new Def(e.getAsJsonObject());
            if (d.id != expected)
                throw new IllegalStateException("blocks.json: id gap at " + d.id + " (expected " + expected + ")");
            expected++;
            defs.add(d);
            ids.put(d.key, d.id);
        }
        if (defs.size() != Blocks.COUNT)
            throw new IllegalStateException("blocks.json has " + defs.size() + " blocks but Blocks.java has " + Blocks.COUNT);
        // Sprint 1 block-append headroom: chunk storage is a byte[] (unsigned),
        // so the id space is capped. Appends only ever go UP from 153 - the
        // 0..152 range is frozen - and the ceiling is 255.
        if (defs.size() > 255)
            throw new IllegalStateException("blocks.json carries " + defs.size()
                    + " blocks - the byte-id ceiling is 255 (append headroom exhausted)");
    }

    /** Re-reads blocks.json from disk (F6). */
    public static void reload() throws Exception {
        load();
    }

    public Def def(int id) { return defs.get(id); }
    public int id(String key) { Integer i = ids.get(key); return i == null ? 0 : i; }
    public int count() { return defs.size(); }
    public List<Def> all() { return defs; }

    /** Saves the registry back out (F7). Returns the path written. */
    public String save() throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"format\": 1,\n  \"tileSize\": 16,\n  \"blocks\": [\n");
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            sb.append("    { \"id\": ").append(d.id)
              .append(", \"key\": \"").append(d.key)
              .append("\", \"name\": \"").append(d.name)
              .append("\", \"solid\": ").append(d.solid)
              .append(", \"opaque\": ").append(d.opaque)
              .append(", \"opacity\": ").append(d.opacity)
              .append(", \"light\": ").append(d.light)
              .append(", \"category\": \"").append(d.category)
              .append("\", \"hardness\": ").append(d.hardness)
              .append(" }").append(i < defs.size() - 1 ? "," : "").append('\n');
        }
        sb.append("  ]\n}\n");
        Path out = Path.of("blocks.json");
        Files.writeString(out, sb.toString());
        return out.toAbsolutePath().toString();
    }
}
