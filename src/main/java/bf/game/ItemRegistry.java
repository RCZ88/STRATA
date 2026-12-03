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
 * STRATA Phase 2B: the single data-driven item facade.
 *
 * Unified item id space (one int everywhere - hotbar, inventory, drops, saves):
 *   0            empty hand
 *   1..Blocks    block items, auto-bridged 1:1 from blocks.json (BlockRegistry
 *                stays the source of truth for block properties)
 *   1000+        tools/weapons, defined by bf.game.Tools (procedural icon +
 *                mining speed), extended with the COPPER tier in Phase 2
 *   1100+        pure data items (MATERIAL / CORE) from items.json
 *
 * items.json supplies item categories, stack sizes, tool durability and
 * weapon stats. Block and tool entries are bridged automatically, so the
 * file only lists the explicit non-block items plus any overrides.
 */
public final class ItemRegistry {

    public static final int ITEM_BASE = 1100;

    public enum Category { BLOCK, TOOL, WEAPON, MATERIAL, CORE, ARCHIVE, CONSUMABLE }

    /** Weapon stats (swords + explicit WEAPON entries). */
    public static final class Weapon {
        public final float damage, poiseDamage, staminaCost, reach;
        /** GROUP 6: crit rate / crit damage shares (defaults 5% / +50%). */
        public final float critRate, critDmg;
        Weapon(float d, float p, float s, float r, float cr, float cd) {
            damage = d; poiseDamage = p; staminaCost = s; reach = r;
            critRate = cr; critDmg = cd;
        }
    }

    /** Phase 8: enhanced potion tier (consumable). */
    public static final class Potion {
        public final float heal, stamina, potency;
        public final int durationTicks;      // secondary regen window
        Potion(float heal, float stamina, float potency, int durationTicks) {
            this.heal = heal; this.stamina = stamina; this.potency = potency; this.durationTicks = durationTicks;
        }
    }

    /** PHASE 10: a capacitor converts 30% of the weapon's damage into one
     *  element (Combat.md canon) for 0.5 rig charge per elemental hit. */
    public static final class Capacitor {
        public final Combat.Element element;
        public final float share;
        Capacitor(Combat.Element e, float s) { element = e; share = s; }
    }

    public static final class ItemDef {
        public final int id;
        public final String key, name;
        public final Category category;
        public final int maxStack, maxDurability;
        public final Weapon weapon;          // null for non-weapons
        public final Potion potion;          // null for non-potions
        public final Capacitor capacitor;    // null for non-capacitors
        public final String relic;           // null for non-relics
        public final String paintBase, paintAccent;
        public int layer = -1;               // atlas layer assigned by Atlas.bake (non-block items)

        ItemDef(int id, String key, String name, Category cat, int maxStack, int maxDur,
                Weapon w, Potion po, Capacitor cap, String relic, String paintBase, String paintAccent) {
            this.id = id; this.key = key; this.name = name;
            this.category = cat; this.maxStack = maxStack; this.maxDurability = maxDur;
            this.weapon = w; this.potion = po; this.capacitor = cap; this.relic = relic;
            this.paintBase = paintBase; this.paintAccent = paintAccent;
        }
    }

    private static volatile ItemRegistry instance;
    private final Map<String, Integer> idsByKey = new HashMap<>();
    private final Map<Integer, ItemDef> defs = new HashMap<>();
    private final List<ItemDef> explicit = new ArrayList<>();
    /** Durability overrides for tool keys (tools themselves live in Tools.java). */
    private final Map<String, Integer> toolDurability = new HashMap<>();

    public static ItemRegistry get() {
        if (instance == null) {
            synchronized (ItemRegistry.class) {
                if (instance == null) load();
            }
        }
        return instance;
    }

    /** Loads (or re-loads) items.json. Never throws: a broken file degrades to
     *  safe defaults so the game still boots. */
    public static void load() {
        ItemRegistry r = new ItemRegistry();
        String json = null;
        try {
            Path local = Path.of("items.json");
            if (Files.exists(local)) {
                json = Files.readString(local);
            } else {
                try (InputStream in = ItemRegistry.class.getResourceAsStream("/items.json")) {
                    if (in != null) json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ignored) { }
        if (json != null) {
            try { r.parse(json); }
            catch (Exception e) { System.err.println("[items] items.json parse failed, defaults only: " + e); }
        }
        instance = r;
        // G5.5: a load() replaces the instance - re-arm BOTH runtime registries
        // so eggs + armor repopulate the FRESH idsByKey map (idempotent)
        try { EggRegistry.resetForReload(); } catch (Throwable ignored) { }
        try { ArmorRegistry.resetForReload(); } catch (Throwable ignored) { }
        // PHASE 4: the debug spawn eggs exist before the atlas bake so their
        // icons paint with the item set
        try { EggRegistry.registerEggs(); }
        catch (Throwable t) { System.err.println("[items] egg registration failed: " + t); }
        // G5.5c: the 2026-12-02 armor batch
        try { ArmorRegistry.registerArmor(); }
        catch (Throwable t) { System.err.println("[items] armor registration failed: " + t); }
    }

    private void parse(String json) {
        JsonObject root = new Gson().fromJson(json, JsonObject.class);
        JsonArray arr = root.getAsJsonArray("items");
        int next = ITEM_BASE;
        for (JsonElement el : arr) {
            JsonObject o = el.getAsJsonObject();
            String key = o.get("key").getAsString();
            String name = o.has("name") ? o.get("name").getAsString() : key;
            Category cat = Category.valueOf(o.has("category") ? o.get("category").getAsString() : "MATERIAL");
            int stack = o.has("stack") ? o.get("stack").getAsInt() : (cat == Category.TOOL || cat == Category.WEAPON ? 1 : 64);
            int dur = o.has("maxDurability") ? o.get("maxDurability").getAsInt() : 0;
            Weapon w = null;
            if (o.has("weapon") && o.get("weapon").isJsonObject()) {
                JsonObject wo = o.getAsJsonObject("weapon");
                w = new Weapon(wo.get("damage").getAsFloat(), wo.get("poiseDamage").getAsFloat(),
                        wo.get("staminaCost").getAsFloat(), wo.has("reach") ? wo.get("reach").getAsFloat() : 3.4f,
                        wo.has("critRate") ? wo.get("critRate").getAsFloat() : 0.05f,
                        wo.has("critDmg") ? wo.get("critDmg").getAsFloat() : 0.50f);
            }
            Potion po = null;
            if (o.has("potion") && o.get("potion").isJsonObject()) {
                JsonObject pot = o.getAsJsonObject("potion");
                po = new Potion(pot.get("heal").getAsFloat(),
                        pot.has("stamina") ? pot.get("stamina").getAsFloat() : 0f,
                        pot.get("potency").getAsFloat(),
                        pot.has("durationSeconds") ? (int) (pot.get("durationSeconds").getAsFloat() * 20f) : 0);
            }
            // PHASE 10: capacitor + relic entries
            Capacitor cap = null;
            if (o.has("capacitor") && o.get("capacitor").isJsonObject()) {
                JsonObject co = o.getAsJsonObject("capacitor");
                cap = new Capacitor(Combat.Element.valueOf(co.get("element").getAsString().toUpperCase()),
                        co.has("share") ? co.get("share").getAsFloat() : 0.3f);
            }
            String relic = o.has("relic") && o.get("relic").isJsonPrimitive() ? o.get("relic").getAsString() : null;
            String pb = o.has("paintBase") ? o.get("paintBase").getAsString() : "#8a8a8a";
            String pa = o.has("paintAccent") ? o.get("paintAccent").getAsString() : "#5a5a5a";
            if (o.has("toolDurability") && o.get("toolDurability").isJsonObject()) {
                JsonObject td = o.getAsJsonObject("toolDurability");
                for (Map.Entry<String, JsonElement> e2 : td.entrySet())
                    toolDurability.put(e2.getKey(), e2.getValue().getAsInt());
            }
            // tools/weapons keep their Tools ids when the key matches an existing tool
            int toolId = Tools.idOfKey(key);
            int id = toolId > 0 ? toolId : next++;
            if (toolId > 0 && dur > 0) toolDurability.put(key, dur);
            ItemDef d = new ItemDef(id, key, name, cat, stack, dur, w, po, cap, relic, pb, pa);
            defs.put(id, d);
            idsByKey.put(key, id);
            if (toolId <= 0) explicit.add(d);
        }
    }

    // ------------------------------------------------------------------ runtime registration (PHASE 4: spawn eggs)

    /** PHASE 4: registers a runtime item (the egg registry) into the live maps.
     *  Returns false when the key already exists. */
    public boolean registerRuntime(ItemDef d) {
        if (idsByKey.containsKey(d.key)) return false;
        defs.put(d.id, d);
        idsByKey.put(d.key, d.id);
        explicit.add(d);
        return true;
    }

    // ------------------------------------------------------------------ queries

    /** Resolves "stone_pickaxe" / "cobblestone" / "stick" to a unified id, or 0. */
    public int resolve(String key) {
        String k = key.toLowerCase();
        Integer i = idsByKey.get(k);
        if (i != null) return i;
        int t = Tools.idOfKey(k);
        if (t > 0) return t;
        int b = BlockRegistry.get().id(k);
        return b;
    }

    /** Reverse lookup: registry key for an id ("" for hand / unknown). */
    public String key(int id) {
        if (id <= 0) return "";
        ItemDef d = defs.get(id);
        if (d != null) return d.key;
        if (id >= Tools.BASE) {
            Tools.Def t = Tools.def(id);
            if (t != null) return t.key;
        } else {
            return Blocks.key(id);
        }
        return "";
    }

    public String name(int id) {
        if (id <= 0) return "Hand";
        if (id >= Tools.BASE) {
            ItemDef d = defs.get(id);
            if (d != null) return d.name;
            return Tools.name(id);
        }
        return Blocks.name(id);
    }

    public Category category(int id) {
        if (id <= 0) return Category.BLOCK;
        if (id >= Tools.BASE) {
            ItemDef d = defs.get(id);
            if (d != null) return d.category;
            Tools.Def t = Tools.def(id);
            if (t != null) return t.kind == Tools.Kind.SWORD ? Category.WEAPON : Category.TOOL;
            return Category.MATERIAL;
        }
        return Category.BLOCK;
    }

    public static int maxStack(int id) {
        if (id <= 0) return 0;
        if (id >= Tools.BASE) {
            ItemDef d = get().defs.get(id);
            if (d != null) return d.maxStack;
            return 1;   // tools never stack
        }
        return 64;
    }

    public static int maxDurability(int id) {
        if (id < Tools.BASE) return 0;   // blocks/materials never wear out
        ItemDef d = get().defs.get(id);
        if (d != null && d.maxDurability > 0) return d.maxDurability;
        Tools.Def t = Tools.def(id);
        if (t == null) return 0;
        Integer ov = get().toolDurability.get(t.key);
        if (ov != null) return ov;
        return switch (t.tier) {
            case WOOD -> 60;
            case STONE -> 130;
            case COPPER -> 180;
            case IRON -> 250;
            case DIAMOND -> 800;
        };
    }

    public static Weapon weapon(int id) {
        ItemDef d = get().defs.get(id);
        if (d != null && d.weapon != null) return d.weapon;
        if (id >= Tools.BASE) {
            Tools.Def t = Tools.def(id);
            if (t != null && t.kind == Tools.Kind.SWORD) {
                float dmg = 3 + t.attack;
                return new Weapon(dmg, dmg * 2.2f, 10f, 3.4f, 0.05f, 0.50f);
            }
        }
        return null;
    }

    /** PHASE 10: the capacitor attached to an item id, or null. */
    public static Capacitor capacitor(int id) {
        ItemDef d = get().defs.get(id);
        return d != null ? d.capacitor : null;
    }

    /** PHASE 10: the relic key attached to an item id, or null. */
    public static String relic(int id) {
        ItemDef d = get().defs.get(id);
        return d != null ? d.relic : null;
    }

    /** Attack bonus for melee math (tool attack + weapon damage base). */
    public static float meleeDamage(int id) {
        Weapon w = weapon(id);
        if (w != null) return w.damage;
        Tools.Def t = Tools.def(id);
        return t != null ? 2 + t.attack * 0.5f : 1.5f;   // fists / blunt tools
    }

    public static float poiseDamage(int id) {
        Weapon w = weapon(id);
        if (w != null) return w.poiseDamage;
        return meleeDamage(id) * 1.2f;
    }

    /** Non-block item definitions (for icon baking + the creative catalog). */
    public List<ItemDef> explicitItems() { return explicit; }

    public ItemDef def(int id) { return defs.get(id); }

    /** All catalog ids: blocks (id>0), tools, explicit items. */
    public List<Integer> catalog() {
        List<Integer> out = new ArrayList<>();
        for (int i = 1; i < Blocks.COUNT; i++) out.add(i);
        for (Tools.Def t : Tools.all()) out.add(t.id);
        for (ItemDef d : explicit) out.add(d.id);
        return out;
    }
}
