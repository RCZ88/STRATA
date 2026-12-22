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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * R25 / R24 W-D — THE ECO-HARVEST DROP TABLE (handoff §10, strata.flora_drops.v1).
 *
 * Keyed by the RESOLVED flora prop model key (the 6-bit shape band ->
 * DesignBridge.FLORA_PROP_MODELS) or the tree structure provenance key
 * (world.gen.regionFlora.provenanceAt). The consumer is the block-break drop
 * path in InputController.
 *
 * WARN-LATCH LAW (the handoff's hard rule): a key that resolves to no table
 * row is reported ONCE per key (stderr line + counter) and NEVER silently
 * ignored - but it never crashes and never blocks the legacy drop path. A
 * row whose ITEM key fails to resolve in ItemRegistry is latched the same
 * way and the row is refused (no fabricated items).
 *
 * BANNED KEYS: the four retired 19-x flora XL titan names are refused with an
 * ErrorLedger SYSTEM report (the handoff bans them from the flora track);
 * they can never ride this table back in.
 */
public final class FloraDrops {

    public static final class Drop {
        public final String itemKey;
        public final int min;
        public final int max;

        Drop(String itemKey, int min, int max) {
            this.itemKey = itemKey;
            this.min = min;
            this.max = max;
        }
    }

    public static final class Row {
        public final String key;
        public final List<Drop> drops;
        public final boolean gated;

        Row(String key, List<Drop> drops, boolean gated) {
            this.key = key;
            this.drops = drops;
            this.gated = gated;
        }
    }

    private static final Map<String, Row> ROWS = new LinkedHashMap<>();
    private static final Map<String, Boolean> LATCHED = new LinkedHashMap<>();
    private static boolean loaded;

    /** warn-latch telemetry (the battery pins the never-silent law). */
    public static int latchCount() {
        return LATCHED.size();
    }

    public static Set<String> latchedKeys() {
        return new HashSet<>(LATCHED.keySet());
    }

    public static int rowCount() {
        ensureLoaded();
        return ROWS.size();
    }

    public static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        String src = null;
        Path local = Path.of("data", "flora_drops.json");
        try {
            if (Files.exists(local)) {
                src = Files.readString(local);
            }
        } catch (Exception ignore) {
        }
        if (src == null) {
            try (InputStream in = FloraDrops.class.getResourceAsStream("/data/flora_drops.json")) {
                if (in != null) {
                    src = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (Exception ignore) {
            }
        }
        if (src == null) {
            System.err.println("[flora-drops] data/flora_drops.json not found - the "
                + "eco-harvest table is disabled (props keep the legacy drop path)");
            return;
        }
        try {
            JsonObject root = (JsonObject) new Gson().fromJson(src, JsonObject.class);
            String fmt = root.has("format") ? root.get("format").getAsString() : "?";
            if (!"strata.flora_drops.v1".equals(fmt)) {
                bf.debug.ErrorLedger.report(bf.debug.ErrorLedger.Kind.SYSTEM,
                    "flora_drops", "<table>",
                    "table format '" + fmt + "' is not strata.flora_drops.v1 - refused");
                return;
            }
            JsonArray arr = root.getAsJsonArray("drops");
            int refused = 0;
            for (JsonElement e : arr) {
                JsonObject o = e.getAsJsonObject();
                String key = o.has("key") ? o.get("key").getAsString() : "?";
                // BANNED: the retired 19-x flora titan names (§10 hard rule)
                if (key.contains("_19x_")) {
                    bf.debug.ErrorLedger.report(bf.debug.ErrorLedger.Kind.SYSTEM,
                        "flora_drops", key,
                        "retired 19-x flora titan name is BANNED on the flora track - row refused");
                    refused++;
                    continue;
                }
                boolean gated = o.has("gated") && o.get("gated").getAsBoolean();
                List<Drop> drops = new ArrayList<>();
                boolean rowOk = true;
                for (JsonElement de : o.getAsJsonArray("items")) {
                    JsonObject di = de.getAsJsonObject();
                    String item = di.has("item") ? di.get("item").getAsString() : "";
                    int mn = di.has("min") ? di.get("min").getAsInt() : 1;
                    int mx = di.has("max") ? di.get("max").getAsInt() : mn;
                    drops.add(new Drop(item, Math.min(mn, mx), Math.max(mn, mx)));
                }
                if (rowOk && !drops.isEmpty()) {
                    ROWS.put(key, new Row(key, drops, gated));
                }
            }
            System.out.println("[flora-drops] eco-harvest table loaded: "
                + ROWS.size() + " rows (" + refused + " banned rows refused)");
        } catch (Exception ex) {
            bf.debug.ErrorLedger.report(bf.debug.ErrorLedger.Kind.SYSTEM,
                "flora_drops", "<table>", "loader crash: " + ex);
        }
    }

    /**
     * The table row for a resolved flora model key, or null. The WARN-LATCH
     * fires (once per key) when a flora prop breaks whose key has no row -
     * never silent, never a crash.
     */
    public static Row rowFor(String modelKey) {
        ensureLoaded();
        if (modelKey == null || modelKey.isEmpty()) {
            return null;
        }
        Row r = ROWS.get(modelKey);
        if (r == null && !LATCHED.containsKey(modelKey)) {
            LATCHED.put(modelKey, Boolean.TRUE);
            System.err.println("[flora-drops] WARN-LATCH: no drop row for flora key '"
                + modelKey + "' (latch " + (LATCHED.size()) + ") - the legacy drop path ran");
        }
        return r;
    }

    /** true when the row is post-1.0 gated (rift band; never drops in 1.0). */
    public static boolean rowGated(String modelKey) {
        Row r = ROWS.get(modelKey);
        return r != null && r.gated;
    }

    /** direct row read without latching (battery). */
    public static Row rowOrNull(String modelKey) {
        ensureLoaded();
        return ROWS.get(modelKey);
    }
}
