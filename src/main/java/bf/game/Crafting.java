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
import bf.world.save.WorldStateLedger;

/**
 * STRATA Phase 2B: the Field Crafting Drawer data.
 *
 * PHASE 10 OVERHAUL - the recipes.json contract grew from "one flat list"
 * into the real progression ladder:
 *
 *   DRAWER (always, everywhere)  ->  basics: planks, sticks, torches,
 *                                   stone/copper tool heads, workbench.
 *   WORKBENCH (stand near one)   ->  the machine era: pylons, stakes,
 *                                   floodlights, crushers, smelters...
 *   ERA UNLOCKS (campaign)       ->  era1 = restore the Substation Shrine,
 *                                   era2 = the turbine-hall grid,
 *                                   era3 = HV line after Valkor.
 *
 * So the path to a powered factory is explicit: salvage pods and surface
 * scrap -> drawer basics -> craft a workbench -> power the shrine (era 1)
 * -> craft the first grid machines -> restore the turbine (era 2) -> build
 * the ore chain (crusher -> smelter -> billets -> better tools).
 *
 * Every recipe carries: a UI tag (drawer category), a station requirement,
 * an era gate and a one-line description the recipe book shows as a tooltip.
 * recipes.json drives everything; every input/output key resolves through
 * ItemRegistry (blocks, tools, data items - one key namespace).
 */
public final class Crafting {

    public enum Station { DRAWER, WORKBENCH }

    public static final class Recipe {
        public final int outId, outCount;
        public final Map<Integer, Integer> inputs = new LinkedHashMap<>();   // itemId -> count
        public final String outKey;
        /** Recipe-book tag ("basics" / "tools" / "light" / "grid" / "machines" / "special"). */
        public final String tag;
        /** Where this recipe can be executed. */
        public final Station station;
        /** Era gate: 0 = always, 1..3 = recipe.unlocked.eraN must be set. */
        public final int era;
        /** One-line tooltip description (how it is used). */
        public final String desc;

        Recipe(String outKey, int outId, int outCount, String tag, Station station, int era, String desc) {
            this.outKey = outKey;
            this.outId = outId;
            this.outCount = outCount;
            this.tag = tag;
            this.station = station;
            this.era = era;
            this.desc = desc;
        }
    }

    private static List<Recipe> recipes = new ArrayList<>();
    /** Highest unlocked era (0..3). Raised by campaign milestones, refreshed from the ledger at boot. */
    private static int unlockedEra = 0;
    /** Registered ledger-mutation callback so a live unlock instantly re-filters the recipe book. */
    public interface EraListener { void onEraUnlocked(int era); }
    private static volatile EraListener eraListener;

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
                String tag = o.has("tag") ? o.get("tag").getAsString() : "basics";
                Station station = o.has("station") && "workbench".equalsIgnoreCase(o.get("station").getAsString())
                        ? Station.WORKBENCH : Station.DRAWER;
                int era = o.has("era") ? o.get("era").getAsInt() : 0;
                String desc = o.has("desc") ? o.get("desc").getAsString() : "";
                Recipe r = new Recipe(outKey, outId, count, tag, station, era, desc);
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

    // ---------------------------------------------------------------- era gates

    /** Sets the live unlocked era (0..3). */
    public static void setUnlockedEra(int era) {
        if (era > unlockedEra) {
            unlockedEra = Math.min(3, era);
            EraListener l = eraListener;
            if (l != null) l.onEraUnlocked(unlockedEra);
        }
    }

    public static int unlockedEra() { return unlockedEra; }

    public static void setEraListener(EraListener l) { eraListener = l; }

    /** Refreshes the unlocked era from the campaign ledger (boot restore). */
    public static void refreshEra(WorldStateLedger led) {
        if (led == null) return;
        if (led.getBool("recipe.unlocked.era3_hv_10kv")) setUnlockedEra(3);
        else if (led.getBool("recipe.unlocked.era2_grid")) setUnlockedEra(2);
        else if (led.getBool("recipe.unlocked.era1_12v_24v")) setUnlockedEra(1);
    }

    /** True when the era gate is satisfied. */
    public static boolean eraUnlocked(Recipe r) { return r.era <= 0 || r.era <= unlockedEra; }

    /** Human phrase for the era gate (recipe-book badge + toast). */
    public static String eraLabel(Recipe r) {
        return switch (r.era) {
            case 1 -> "ERA 1 - POWER THE SUBSTATION SHRINE";
            case 2 -> "ERA 2 - RESTORE THE TURBINE HALL";
            case 3 -> "ERA 3 - HV LINE (AFTER VALKOR)";
            default -> null;
        };
    }

    // ---------------------------------------------------------------- crafting rules

    /** True when the inventory holds every ingredient. */
    public static boolean canCraft(PlayerInventory inv, Recipe r) {
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet())
            if (inv.countOf(e.getKey()) < e.getValue()) return false;
        return true;
    }

    /** True when this recipe may be crafted here and now. */
    public static boolean canCraftAt(PlayerInventory inv, Recipe r, boolean nearWorkbench) {
        if (!eraUnlocked(r)) return false;
        if (r.station == Station.WORKBENCH && !nearWorkbench) return false;
        return canCraft(inv, r);
    }

    /** Why the recipe cannot be crafted right now, or null when it can. */
    public static String lockedReason(PlayerInventory inv, Recipe r, boolean nearWorkbench) {
        if (!eraUnlocked(r)) return "LOCKED - " + eraLabel(r);
        if (r.station == Station.WORKBENCH && !nearWorkbench) return "NEEDS A WORKBENCH NEARBY";
        if (!canCraft(inv, r)) return "MISSING INGREDIENTS";
        return null;
    }

    /**
     * Crafts: consumes ingredients, adds the output. Returns false when
     * ingredients are missing or the output does not fit.
     *
     * PHASE 10 FIX: the old version consumed first and then discovered the
     * output did not fit - ingredients were destroyed with no refund. Now the
     * craft runs against a snapshot and rolls back cleanly on failure.
     */
    public static boolean craft(PlayerInventory inv, Recipe r) {
        if (!canCraft(inv, r)) return false;
        List<ItemStack> snap = inv.snapshot();
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) inv.consume(e.getKey(), e.getValue());
        int left = inv.add(r.outId, r.outCount);
        if (left > 0) {
            inv.restore(snap);   // full refund - nothing lost, nothing half-crafted
            return false;
        }
        return true;
    }
}
