package bf.game;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * STRATA Stage B: the CANONICAL ASSET ID MANIFEST, loaded from
 * /worldgen/asset_registry.json - the one translation layer between
 * Region-Bible lore names (cast_concrete_brut, Moss-Stag, The Great Sluice
 * Dam) and the file/block keys that actually exist on disk
 * (poured_concrete, boxmodels/moss_stalker.json, ...).
 *
 * Worldgen, prefab loaders and spawners resolve assets ONLY through role
 * tags here - never hardcoded lore names - so the naming drift between the
 * Region Bible and the generated DesignBridge exports can never break
 * spawning again. The registry also carries the texture-stem alias map the
 * structure loader uses to resolve Studio export texture fields to engine
 * block keys, and the explicit BACKLOG list (assets that are known-planned
 * but do not exist yet - code must fall back gracefully when one is
 * requested, and the validator never requires them).
 */
public final class AssetRegistry {

    /** One registry entry (any section). */
    public static final class Entry {
        public String role = "", bible = "", status = "shipped";
        public String block = "", boxmodel = "", file = "", entity = "";
    }

    private final Map<String, String> textureAliases = new LinkedHashMap<>();
    private final List<Entry> materials = new ArrayList<>();
    private final List<Entry> mobs = new ArrayList<>();
    private final List<Entry> structures = new ArrayList<>();
    private final List<Entry> textures = new ArrayList<>();
    private final List<Entry> electrical = new ArrayList<>();

    private static AssetRegistry instance;

    // ------------------------------------------------------------------ loading

    /** Loads (once) and returns the shared registry. */
    public static AssetRegistry get() {
        if (instance == null) instance = load();
        return instance;
    }

    public static AssetRegistry load() {
        AssetRegistry reg = new AssetRegistry();
        try (InputStream in = AssetRegistry.class.getResourceAsStream("/worldgen/asset_registry.json")) {
            if (in == null) throw new IllegalStateException("asset_registry.json missing from classpath");
            JsonObject root = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("texture_aliases").entrySet())
                reg.textureAliases.put(e.getKey(), e.getValue().getAsString());
            readEntries(root, "materials", reg.materials);
            readEntries(root, "mobs", reg.mobs);
            readEntries(root, "structures", reg.structures);
            readEntries(root, "textures", reg.textures);
            readEntries(root, "electrical", reg.electrical);
        } catch (Exception e) {
            System.err.println("[asset-registry] load failed: " + e);
        }
        return reg;
    }

    private static void readEntries(JsonObject root, String section, List<Entry> out) {
        if (!root.has(section)) return;
        for (JsonElement el : root.getAsJsonArray(section)) {
            JsonObject o = el.getAsJsonObject();
            Entry e = new Entry();
            e.role = o.has("role") ? o.get("role").getAsString() : "";
            e.bible = o.has("bible") ? o.get("bible").getAsString() : "";
            e.status = o.has("status") ? o.get("status").getAsString() : "shipped";
            e.block = o.has("block") ? o.get("block").getAsString() : "";
            e.boxmodel = o.has("boxmodel") ? o.get("boxmodel").getAsString() : "";
            e.file = o.has("file") ? o.get("file").getAsString() : "";
            e.entity = o.has("entity") ? o.get("entity").getAsString() : "";
            out.add(e);
        }
    }

    // ------------------------------------------------------------------ queries

    /** Texture stem -> canonical block key (identity when the stem IS a block key). */
    public String blockKeyForTexture(String stem) {
        if (stem == null || stem.isBlank()) return "";
        return textureAliases.getOrDefault(stem, stem);
    }

    /** Texture stem -> resolved block id (0 = no mapping; callers fall back). */
    public int blockForTexture(String stem) {
        String key = blockKeyForTexture(stem);
        int id = BlockRegistry.get().id(key);
        return id;
    }

    public Map<String, String> textureAliases() { return textureAliases; }
    public List<Entry> materials() { return materials; }
    public List<Entry> mobs() { return mobs; }
    public List<Entry> structures() { return structures; }
    public List<Entry> textures() { return textures; }
    public List<Entry> electrical() { return electrical; }
    public int textureAliasCount() { return textureAliases.size(); }

    /** Entries with status "backlog" in a section. */
    public List<Entry> backlog(List<Entry> section) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : section) if (e.status.equals("backlog")) out.add(e);
        return out;
    }

    /** Look up one entry by role tag. */
    public Entry byRole(List<Entry> section, String role) {
        for (Entry e : section) if (e.role.equals(role)) return e;
        return null;
    }

    // ------------------------------------------------------------------ validation

    /**
     * Exhaustive validation used by HeadlessTest: every shipped entry must
     * resolve against the real game - block keys via the registry, boxmodel
     * and structure files via the classpath. Backlog entries are skipped by
     * design. Returns the list of problems (empty = healthy).
     */
    public List<String> validate() {
        List<String> problems = new ArrayList<>();
        // texture aliases: every mapped key must be a real block
        for (Map.Entry<String, String> e : textureAliases.entrySet()) {
            int id = BlockRegistry.get().id(e.getValue());
            if (id <= 0) problems.add("texture alias " + e.getKey() + " -> " + e.getValue() + " is not a block");
        }
        // materials + electrical: block keys must resolve
        for (Entry e : materials) if (e.status.equals("shipped")) {
            int id = BlockRegistry.get().id(e.block);
            if (id <= 0) problems.add("material " + e.role + " -> " + e.block + " is not a block");
        }
        for (Entry e : electrical) if (e.status.equals("shipped")) {
            int id = BlockRegistry.get().id(e.block);
            if (id <= 0) problems.add("fixture " + e.role + " -> " + e.block + " is not a block");
        }
        // mobs: shipped boxmodel files must exist on the classpath
        for (Entry e : mobs) if (e.status.equals("shipped") && !e.boxmodel.isBlank()) {
            if (AssetRegistry.class.getResourceAsStream("/" + e.boxmodel) == null)
                problems.add("mob " + e.role + " -> " + e.boxmodel + " missing");
        }
        // structures: shipped files must exist on the classpath (Stage C
        // procedural prefabs - "procedural: <class>#<site>" - are stamped from
        // code and carry no classpath file)
        for (Entry e : structures) if (e.status.equals("shipped") && !e.file.isBlank()
                && !e.file.startsWith("procedural:")) {
            if (AssetRegistry.class.getResourceAsStream("/" + e.file) == null)
                problems.add("structure " + e.role + " -> " + e.file + " missing");
        }
        // backlog entries must be clearly marked, never silently required
        for (Entry e : structures) if (!e.status.equals("backlog") && e.file.startsWith("(backlog"))
            problems.add("structure " + e.role + " uses a backlog file but status says " + e.status);
        // Stage C: a texture marked shipped must name a real block stem - either
        // an authored PNG tile on the classpath ("textures/<stem>.png") or a
        // blocks.json layer recipe ("procedural: blocks.json layer recipe -> <stem>")
        for (Entry e : textures) if (e.status.equals("shipped")) {
            if (e.file.startsWith("textures/")) {
                if (AssetRegistry.class.getResourceAsStream("/" + e.file) == null)
                    problems.add("texture " + e.role + " -> " + e.file + " missing");
            } else if (e.file.startsWith("procedural: blocks.json layer recipe -> ")) {
                String stem = e.file.substring(e.file.lastIndexOf(" -> ") + 4);
                if (BlockRegistry.get().id(stem) <= 0)
                    problems.add("texture " + e.role + " -> " + stem + " is not a block");
            }
        }
        return problems;
    }
}
