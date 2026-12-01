package bf.game;

import java.util.ArrayList;
import java.util.List;

/**
 * Tool items. They live in a separate id space (>= 1000) so the hotbar int[]
 * and the inventory can hold either a block id (< 108) or a tool id (>= 1000).
 * 100% procedural: Atlas.bake() paints every icon; nothing external.
 *
 * Round 4 naming pass: original Vanguard terminology (keys/ids/saves untouched).
 * Tier language: WOOD=Salvaged, STONE=Basalt, COPPER=Brass-Arc, IRON=Riveted,
 * DIAMOND=Resonance.
 * Kinds: PICKAXE (stone/ore), AXE (wood), SHOVEL (natural dirt/sand/gravel),
 * SWORD (combat damage). Tiers: WOOD, STONE, IRON, DIAMOND.
 */
public final class Tools {
    public static final int BASE = 1000;

    public enum Kind { PICKAXE, AXE, SHOVEL, SWORD, CHISEL, NONE }
    public enum Tier { WOOD, STONE, COPPER, IRON, DIAMOND }

    /** One tool definition. id = BASE + index into ALL. */
    public static final class Def {
        public final int id;
        public final String key, name;
        public final Kind kind;
        public final Tier tier;
        public final float speed;      // mining speed multiplier with the right block
        public final int attack;       // added melee damage (half-hearts vs mobs)
        public int layer = -1;         // atlas layer assigned during bake

        Def(int id, String key, String name, Kind kind, Tier tier, float speed, int attack) {
            this.id = id; this.key = key; this.name = name;
            this.kind = kind; this.tier = tier; this.speed = speed; this.attack = attack;
        }
    }

    private static final List<Def> ALL = new ArrayList<>();
    private static final List<Def> ALL_VIEW = java.util.Collections.unmodifiableList(ALL);

    private static void add(String key, String name, Kind k, Tier t, float speed, int attack) {
        ALL.add(new Def(BASE + ALL.size(), key, name, k, t, speed, attack));
    }

    static {
        //                          key                        display name                 kind      tier       speed  atk
        add("wooden_pickaxe",      "Salvaged Seam Pick",      Kind.PICKAXE, Tier.WOOD,    2.0f, 2);
        add("wooden_axe",          "Salvaged Trench Axe",          Kind.AXE,     Tier.WOOD,    2.0f, 3);
        add("wooden_shovel",       "Salvaged Drift Spade",       Kind.SHOVEL,  Tier.WOOD,    2.0f, 2);
        add("wooden_sword",        "Salvaged Cleaver",        Kind.SWORD,   Tier.WOOD,    1.0f, 5);
        add("stone_pickaxe",       "Basalt Seam Pick",       Kind.PICKAXE, Tier.STONE,   4.0f, 3);
        add("stone_axe",           "Basalt Trench Axe",           Kind.AXE,     Tier.STONE,   4.0f, 4);
        add("stone_shovel",        "Basalt Drift Spade",        Kind.SHOVEL,  Tier.STONE,   4.0f, 2);
        add("stone_sword",         "Forged Basalt Blade",         Kind.SWORD,   Tier.STONE,   1.0f, 6);
        add("iron_pickaxe",        "Riveted Seam Pick",        Kind.PICKAXE, Tier.IRON,    6.0f, 4);
        add("iron_axe",            "Riveted Trench Axe",            Kind.AXE,     Tier.IRON,    6.0f, 5);
        add("iron_shovel",         "Riveted Drift Spade",         Kind.SHOVEL,  Tier.IRON,    6.0f, 3);
        add("iron_sword",          "Riveted Iron Falchion",          Kind.SWORD,   Tier.IRON,    1.0f, 7);
        add("diamond_pickaxe",     "Resonance Seam Pick",     Kind.PICKAXE, Tier.DIAMOND, 9.0f, 5);
        add("diamond_axe",         "Resonance Trench Axe",         Kind.AXE,     Tier.DIAMOND, 9.0f, 6);
        add("diamond_shovel",      "Resonance Drift Spade",      Kind.SHOVEL,  Tier.DIAMOND, 9.0f, 4);
        add("diamond_sword",       "Vanguard Resonance Lance",       Kind.SWORD,   Tier.DIAMOND, 1.0f, 8);
        // Phase 2B copper tier: appended AFTER diamond so existing tool ids
        // (saves, hotbar defaults) never shift.
        add("copper_pickaxe",      "Brass-Arc Seam Pick",      Kind.PICKAXE, Tier.COPPER,  5.0f, 3);
        add("copper_axe",          "Brass-Arc Trench Axe",          Kind.AXE,     Tier.COPPER,  5.0f, 4);
        add("copper_shovel",       "Brass-Arc Drift Spade",       Kind.SHOVEL,  Tier.COPPER,  5.0f, 2);
        add("copper_sword",        "Brass-Arc Cutter",        Kind.SWORD,   Tier.COPPER,  1.0f, 6);
        // GROUP 6: the Reshape Chisel - the tool REQUIRED to place non-cube
        // shape forms (G3's Core-12) in survival. Each shaped placement wears
        // it 1 durability. Appended LAST so no existing tool id shifts.
        add("reshape_chisel",        "Reshape Chisel",          Kind.CHISEL,   Tier.IRON,    1.0f, 2);
    }

    private Tools() { }

    public static boolean isTool(int id) { return id >= BASE && id - BASE < ALL.size(); }

    /** Never returns null for a valid tool id; invalid ids return null. */
    public static Def def(int id) { return isTool(id) ? ALL.get(id - BASE) : null; }

    public static String name(int id) {
        Def d = def(id);
        return d != null ? d.name : "?";
    }

    public static List<Def> all() { return ALL_VIEW; }

    /** Mining speed multiplier the held tool gives for the target block id. */
    public static float miningSpeed(int heldId, int blockId) {
        Def d = def(heldId);
        if (d == null || blockId <= 0) return 1.0f;
        String cat = Blocks.category(blockId);
        boolean right = switch (d.kind) {
            case PICKAXE -> cat.equals("stone") || cat.equals("ore");
            case AXE     -> cat.equals("wood");
            case SHOVEL  -> cat.equals("natural");
            case SWORD   -> false;
            case CHISEL  -> false;
            default      -> false;
        };
        return right ? d.speed : 1.0f;
    }

    /** Melee damage bonus for the held id (swords hit hardest). */
    public static int attackBonus(int heldId) {
        Def d = def(heldId);
        return d != null ? d.attack : 0;
    }

    /** Resolve a registry key like "iron_pickaxe" (also accepts bare "pickaxe" -> stone). */
    public static int idOfKey(String key) {
        String k = key.toLowerCase();
        for (Def d : ALL) if (d.key.equals(k)) return d.id;
        // loose fallbacks: "pickaxe" -> stone tier
        if (k.endsWith("pickaxe") || k.endsWith("axe") || k.endsWith("shovel") || k.endsWith("sword")) {
            for (Def d : ALL) if (d.key.equals("stone_" + k)) return d.id;
            for (Def d : ALL) if (d.key.endsWith(k)) return d.id;
        }
        return -1;
    }
}
