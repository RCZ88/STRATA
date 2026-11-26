package bf.game;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.nio.channels.FileChannel;

/** JSON is the single source of truth for blocks. Validated, hot-reloadable, atomically savable. */
public final class BlockRegistry {

    public record Tex(String paint, int base, int accent, int spread, int alpha, long seed) {
        String key() { return paint + "|" + base + "|" + accent + "|" + spread + "|" + alpha + "|" + seed; }
    }

    public record Def(int id, String key, String name, boolean solid, boolean opaque, boolean liquid,
                      boolean translucent, boolean cutout, boolean cross, int opacity, int light,
                      String category, double hardness, int[] layers) {}

    public static final int CRACK_STAGES = 10;
    public static final int TILE = 16;

    private static BlockRegistry instance;

    private final List<Def> defs = new ArrayList<>();
    private final Map<String, Integer> byKey = new HashMap<>();
    private final List<Tex> layers = new ArrayList<>();
    private final Map<String, Integer> layerIndex = new LinkedHashMap<>();
    private int crackBase;
    private String source = "builtin";

    public static synchronized BlockRegistry get() {
        if (instance == null) instance = load();
        return instance;
    }

    public static synchronized void reload() {
        BlockRegistry fresh = load();
        instance = fresh;
    }

    public static Path externalPath() {
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win")) {
            String app = System.getenv("APPDATA");
            return Paths.get(app == null ? System.getProperty("user.home") : app, "Blockforge", "blocks.json");
        }
        String xdg = System.getenv("XDG_DATA_HOME");
        return Paths.get(xdg != null ? xdg : System.getProperty("user.home") + "/.local/share", "blockforge", "blocks.json");
    }

    private static BlockRegistry load() {
        BlockRegistry r = new BlockRegistry();
        JsonObject root = null;
        Path ext = externalPath();
        if (Files.isReadable(ext)) {
            try (Reader rd = Files.newBufferedReader(ext, StandardCharsets.UTF_8)) {
                root = JsonParser.parseReader(rd).getAsJsonObject();
                r.source = ext.toString();
            } catch (Exception e) {
                System.err.println("[registry] external blocks.json invalid, falling back: " + e.getMessage());
                root = null;
            }
        }
        if (root == null) {
            try (InputStream in = BlockRegistry.class.getResourceAsStream("/blocks.json")) {
                if (in == null) throw new IllegalStateException("classpath:/blocks.json missing");
                root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                r.source = "builtin";
            } catch (Exception e) {
                throw new IllegalStateException("cannot load blocks.json", e);
            }
        }
        r.parse(root);
        return r;
    }

    private void parse(JsonObject root) {
        JsonArray arr = root.getAsJsonArray("blocks");
        if (arr == null || arr.isEmpty()) throw new IllegalStateException("blocks[] empty");
        List<JsonObject> rows = new ArrayList<>();
        for (JsonElement e : arr) rows.add(e.getAsJsonObject());
        rows.sort(Comparator.comparingInt(o -> o.get("id").getAsInt()));

        for (int i = 0; i < rows.size(); i++) {
            JsonObject o = rows.get(i);
            int id = o.get("id").getAsInt();
            if (id != i) throw new IllegalStateException("block ids must be contiguous from 0; expected " + i + " got " + id);
            String key = str(o, "key", "block_" + id);
            if (byKey.containsKey(key)) throw new IllegalStateException("duplicate key: " + key);
            String name = str(o, "name", key);
            boolean solid = bool(o, "solid", true), opaque = bool(o, "opaque", true);
            boolean liquid = bool(o, "liquid", false), trans = bool(o, "translucent", false);
            boolean cutout = bool(o, "cutout", false), cross = bool(o, "cross", false);
            int opacity = clampI(intOf(o, "opacity", 15), 0, 15);
            int light = clampI(intOf(o, "light", 0), 0, 15);
            String cat = str(o, "category", "misc");
            double hard = o.has("hardness") ? o.get("hardness").getAsDouble() : 1.0;

            JsonObject tx = o.getAsJsonObject("textures");
            if (tx == null) throw new IllegalStateException(key + ": missing textures");
            JsonObject all = tx.has("all") ? tx.getAsJsonObject("all") : null;
            int top = layer(face(tx, "top", all, key));
            int bottom = layer(face(tx, "bottom", all, key));
            int side = layer(face(tx, "side", all, key));
            int[] L = {bottom, top, side, side, side, side};

            defs.add(new Def(id, key, name, solid, opaque, liquid, trans, cutout, cross, opacity, light, cat, hard, L));
            byKey.put(key, id);
        }
        crackBase = layers.size();
        for (int s = 0; s < CRACK_STAGES; s++)
            layers.add(new Tex("crack", 0x000000, 0x1a1a1a, s, 255, 900 + s));
        System.out.println("[registry] " + defs.size() + " blocks, " + layers.size() + " texture layers, source=" + source);
    }

    private JsonObject face(JsonObject tx, String which, JsonObject all, String key) {
        if (tx.has(which)) return tx.getAsJsonObject(which);
        if (all != null) return all;
        if (tx.has("side")) return tx.getAsJsonObject("side");
        throw new IllegalStateException(key + ": textures." + which + " (or .all) required");
    }

    private int layer(JsonObject t) {
        Tex spec = new Tex(str(t, "paint", "speckle"), color(t, "base", 0x7f7f7f),
                color(t, "accent", 0x5a5a5a), intOf(t, "spread", 12),
                clampI(intOf(t, "alpha", 255), 0, 255), t.has("seed") ? t.get("seed").getAsLong() : 1);
        Integer idx = layerIndex.get(spec.key());
        if (idx != null) return idx;
        int n = layers.size();
        layers.add(spec);
        layerIndex.put(spec.key(), n);
        return n;
    }

    private static int color(JsonObject o, String k, int fallback) {
        if (!o.has(k)) return fallback;
        String s = o.get(k).getAsString().replace("#", "").replaceAll("\\s", "");
        if (s.length() != 6) return fallback;
        try { return Integer.parseInt(s, 16); } catch (NumberFormatException e) { return fallback; }
    }
    private static String str(JsonObject o, String k, String d) { return o.has(k) ? o.get(k).getAsString() : d; }
    private static boolean bool(JsonObject o, String k, boolean d) { return o.has(k) && o.get(k).getAsBoolean(); }
    private static int intOf(JsonObject o, String k, int d) { return o.has(k) ? o.get(k).getAsInt() : d; }
    private static int clampI(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }

    public int count() { return defs.size(); }
    public Def def(int id) { return defs.get(id < 0 || id >= defs.size() ? 0 : id); }
    public int id(String key) {
        Integer i = byKey.get(key);
        if (i == null) throw new IllegalStateException("unknown block key in blocks.json: " + key);
        return i;
    }
    public List<Def> all() { return Collections.unmodifiableList(defs); }
    public List<Tex> layers() { return Collections.unmodifiableList(layers); }
    public int crackBase() { return crackBase; }
    public String source() { return source; }

    public List<String> categories() {
        LinkedHashSet<String> s = new LinkedHashSet<>();
        for (Def d : defs) if (!"none".equals(d.category())) s.add(d.category());
        return new ArrayList<>(s);
    }

    /** Atomic save: temp -> fsync -> backup -> rename. Never truncates the live file. */
    public synchronized Path save() throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("format", 1);
        root.addProperty("tileSize", TILE);
        JsonArray arr = new JsonArray();
        for (Def d : defs) {
            JsonObject o = new JsonObject();
            o.addProperty("id", d.id()); o.addProperty("key", d.key()); o.addProperty("name", d.name());
            o.addProperty("solid", d.solid()); o.addProperty("opaque", d.opaque());
            o.addProperty("opacity", d.opacity()); o.addProperty("light", d.light());
            if (d.liquid()) o.addProperty("liquid", true);
            if (d.translucent()) o.addProperty("translucent", true);
            if (d.cutout()) o.addProperty("cutout", true);
            if (d.cross()) o.addProperty("cross", true);
            o.addProperty("category", d.category()); o.addProperty("hardness", d.hardness());
            JsonObject tx = new JsonObject();
            tx.add("top", texJson(layers.get(d.layers()[1])));
            tx.add("bottom", texJson(layers.get(d.layers()[0])));
            tx.add("side", texJson(layers.get(d.layers()[2])));
            o.add("textures", tx);
            arr.add(o);
        }
        root.add("blocks", arr);
        Path out = externalPath();
        Files.createDirectories(out.getParent());
        Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
        try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root, w);
            w.flush();
        }
        try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.WRITE)) { ch.force(true); }
        if (Files.exists(out)) Files.copy(out, out.resolveSibling(out.getFileName() + ".bak"),
                StandardCopyOption.REPLACE_EXISTING);
        Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        source = out.toString();
        return out;
    }

    private static JsonObject texJson(Tex t) {
        JsonObject o = new JsonObject();
        o.addProperty("paint", t.paint());
        o.addProperty("base", String.format("#%06x", t.base() & 0xFFFFFF));
        o.addProperty("accent", String.format("#%06x", t.accent() & 0xFFFFFF));
        o.addProperty("spread", t.spread());
        if (t.alpha() != 255) o.addProperty("alpha", t.alpha());
        o.addProperty("seed", t.seed());
        return o;
    }
}