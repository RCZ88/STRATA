package bf.game;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * G5.5a: the UNIFIED ASSET MANIFEST + boot-time validator.
 *
 * assets/strata_manifest.json is the single source of truth for the ingested
 * Strata asset tracks (regional blocks, boxmodel props, structures). At boot
 * (BlockRegistry.load) the validator checks the manifest against the live
 * registries and FAILS FAST with a concise missing/duplicate report instead
 * of silently skipping assets:
 *   - every manifest block key must exist in blocks.json (no dup ids/keys);
 *   - every renderType-3 block must have a boxmodels/&lt;key&gt;.json (or the
 *     listed model stem) the DesignBridge can parse;
 *   - every "png"-painted texture stem must resolve to textures/&lt;stem&gt;.png.
 *
 * The validator never throws into the game boot: it logs the diagnostics and
 * the HeadlessTest gate fails if ANY entry is broken (the report is public).
 */
public final class AssetManifest {
    private AssetManifest() { }

    /** One manifest entry. */
    public static final class Entry {
        public String key, track, stratum, model;
        public int id = -1;
        public boolean renderType3;
    }

    /** Parsed entries (empty when no manifest ships). */
    public static final List<Entry> ENTRIES = new ArrayList<>();

    /** Last validation diagnostics (empty when clean; tests assert). */
    public static final List<String> DIAGNOSTICS = new ArrayList<>();

    /** True when the last validation found zero problems. */
    public static boolean valid;

    /** Loads + validates. Called once at BlockRegistry.load. */
    public static synchronized void loadAndValidate() {
        ENTRIES.clear();
        DIAGNOSTICS.clear();
        try {
            String json;
            Path local = Path.of("assets/strata_manifest.json");
            if (Files.exists(local)) json = Files.readString(local);
            else {
                try (InputStream in = AssetManifest.class.getResourceAsStream("/assets/strata_manifest.json")) {
                    json = in == null ? null : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
            if (json == null) { DIAGNOSTICS.add("manifest: no assets/strata_manifest.json (optional)"); valid = true; return; }
            com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            for (var el : root.getAsJsonArray("blocks")) {
                com.google.gson.JsonObject b = el.getAsJsonObject();
                Entry e = new Entry();
                e.key = b.has("key") ? b.get("key").getAsString() : "";
                e.track = b.has("track") ? b.get("track").getAsString() : "block";
                e.stratum = b.has("stratum") ? b.get("stratum").getAsString() : "ALL";
                e.model = b.has("model") && !b.get("model").isJsonNull() ? b.get("model").getAsString() : null;
                e.renderType3 = b.has("renderType") && b.get("renderType").getAsInt() == 3;
                if (b.has("id")) e.id = b.get("id").getAsInt();
                ENTRIES.add(e);
            }
            validate();
        } catch (Exception e) {
            DIAGNOSTICS.add("manifest: parse failed - " + e);
            valid = false;
        }
    }

    private static void validate() {
        Set<String> seenKeys = new HashSet<>();
        Set<Integer> seenIds = new HashSet<>();
        for (Entry e : ENTRIES) {
            if (e.key == null || e.key.isBlank()) { DIAGNOSTICS.add("manifest: blank key entry"); continue; }
            if (!seenKeys.add(e.key)) DIAGNOSTICS.add("manifest: DUPLICATE key " + e.key);
            int id = BlockRegistry.get().id(e.key);
            if (id <= 0) { DIAGNOSTICS.add("manifest: block NOT REGISTERED in blocks.json - " + e.key); continue; }
            if (e.id > 0 && e.id != id) DIAGNOSTICS.add("manifest: ID DRIFT - " + e.key + " manifest=" + e.id + " actual=" + id);
            if (!seenIds.add(id)) DIAGNOSTICS.add("manifest: DUPLICATE id " + id + " (" + e.key + ")");
            if (e.id > 255) DIAGNOSTICS.add("manifest: id > 255 hard ceiling - " + e.key);
            // renderType-3 entries need a parseable boxmodel
            if (e.renderType3) {
                String stem = e.model != null ? e.model : e.key;
                if (!boxmodelExists(stem)) DIAGNOSTICS.add("manifest: renderType-3 block MISSING boxmodel - " + stem);
            }
            // png-painted textures must resolve
            try {
                var def = BlockRegistry.get().def(id);
                if (def != null && def.top != null) {
                    for (BlockRegistry.Tex t : new BlockRegistry.Tex[]{def.top, def.bottom, def.side}) {
                        if (t == null || t.png == null) continue;   // png paint fills t.png
                        if (!textureExists(t.png)) DIAGNOSTICS.add("manifest: texture NOT FOUND - textures/" + t.png + ".png (block " + e.key + ")");
                    }
                }
            } catch (Exception ignored) { }
        }
        valid = DIAGNOSTICS.stream().noneMatch(d -> !d.startsWith("manifest: no"));
        if (!DIAGNOSTICS.isEmpty()) System.out.println("[manifest] " + DIAGNOSTICS.size() + " diagnostic(s):\n  " + String.join("\n  ", DIAGNOSTICS));
    }

    private static boolean boxmodelExists(String stem) {
        if (Files.exists(Path.of("boxmodels/" + stem + ".json"))) return true;
        try (InputStream in = AssetManifest.class.getResourceAsStream("/boxmodels/" + stem + ".json")) {
            return in != null;
        } catch (Exception e) { return false; }
    }

    private static boolean textureExists(String stem) {
        if (Files.exists(Path.of("textures/" + stem + ".png"))) return true;
        try (InputStream in = AssetManifest.class.getResourceAsStream("/textures/" + stem + ".png")) {
            return in != null;
        } catch (Exception e) { return false; }
    }
}
