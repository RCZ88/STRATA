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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * STRATA Phase 2B: the Field Crafting Drawer data.
 * recipes.json drives everything; every input/output key resolves through
 * ItemRegistry (blocks, tools, data items - one key namespace). Starter
 * recipes are always craftable from the survival inventory drawer - no
 * workbench gating, no nested menus.
 */
public final class Crafting {

    public static final class Recipe {
        public final int outId, outCount;
        public final Map<Integer, Integer> inputs = new LinkedHashMap<>();   // itemId -> count
        public final String outKey;

        Recipe(String outKey, int outId, int outCount) { this.outKey = outKey; this.outId = outId; this.outCount = outCount; }
    }

    private static List<Recipe> recipes = new ArrayList<>();

    /** Loads recipes.json. Never throws - a broken file leaves zero recipes. */
    public static void load() {
        List<Recipe> out = new ArrayList<>();
        try {
            String json;
            Path local = Path.of("recipes.json");
            if (Files.exists(local)) json = Files.readString(local);
            else {
                try (InputStream in = Crafting.class.getResourceAsStream("/recipes.json")) {
                    if (in == null) throw new IllegalStateException("recipes.json not found");
                    json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            JsonObject root = new Gson().fromJson(json, JsonObject.class);
            JsonArray arr = root.getAsJsonArray("recipes");
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                String outKey = o.get("out").getAsString();
                int outId = ItemRegistry.get().resolve(outKey);
                if (outId <= 0) {
                    System.err.println("[recipes] unknown output key: " + outKey + " - skipped");
                    continue;
                }
                int count = o.has("count") ? o.get("count").getAsInt() : 1;
                Recipe r = new Recipe(outKey, outId, count);
                boolean ok = true;
                JsonObject in = o.getAsJsonObject("in");
                for (Map.Entry<String, JsonElement> e : in.entrySet()) {
                    int id = ItemRegistry.get().resolve(e.getKey());
                    if (id <= 0) { ok = false; System.err.println("[recipes] unknown input key: " + e.getKey()); break; }
                    r.inputs.put(id, e.getValue().getAsInt());
                }
                if (ok && !r.inputs.isEmpty()) out.add(r);
            }
        } catch (Exception e) {
            System.err.println("[recipes] recipes.json load failed: " + e);
        }
        recipes = out;
    }

    public static List<Recipe> all() { return recipes; }

    public static int count() { return recipes.size(); }

    /** True when the inventory holds every ingredient. */
    public static boolean canCraft(PlayerInventory inv, Recipe r) {
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet())
            if (inv.countOf(e.getKey()) < e.getValue()) return false;
        return true;
    }

    /** Crafts: consumes ingredients, adds the output. Returns false when
     *  ingredients are missing or the output does not fit. */
    public static boolean craft(PlayerInventory inv, Recipe r) {
        if (!canCraft(inv, r)) return false;
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) inv.consume(e.getKey(), e.getValue());
        int left = inv.add(r.outId, r.outCount);
        if (left > 0) {
            // inventory full: refund what fit is kept, drop the rest on the floor
            return false;
        }
        return true;
    }
}
