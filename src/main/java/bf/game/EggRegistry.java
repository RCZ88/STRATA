package bf.game;

import java.util.HashMap;
import java.util.Map;

/**
 * PHASE 4.2: DEBUG SPAWN EGGS - tactile in-world inspection tools for every
 * mob, boss and structure.
 *
 *  - obtained via `/give egg mob <id>` / `/give egg boss <id>` /
 *    `/give egg structure <id>` (plus the Creative/Debug palette);
 *  - right-clicking a surface with a MOB or BOSS egg spawns that exact entity
 *    facing the player;
 *  - a STRUCTURE egg selects the structure as the live ghost preview (the
 *    wireframe bounding box + facing arrow at the cursor) - R rotates,
 *    right-click stamps, /undo reverts.
 *
 * Eggs are virtual items registered into the ItemRegistry at load time (the
 * atlas bakes their icons with the rest of the items). Every egg key is
 * `egg_<kind>_<id>`; the icon checkerboard paint tints per target.
 */
public final class EggRegistry {

    /** What an egg spawns. */
    public enum Kind { MOB, BOSS, STRUCTURE }

    /** One egg: target kind + id (mob/boss id or structure key). */
    public static final class Egg {
        public final Kind kind;
        public final String target;
        public final int itemId;

        Egg(Kind kind, String target, int itemId) {
            this.kind = kind;
            this.target = target;
            this.itemId = itemId;
        }
    }

    /** itemId -> egg. */
    private static final Map<Integer, Egg> BY_ITEM = new HashMap<>();
    /** egg key ("egg_mob_husk") -> egg. */
    private static final Map<String, Egg> BY_KEY = new HashMap<>();
    /** Next virtual item id (egg space starts clear of items.json). */
    private static int nextId = 2000;

    private static boolean registered;

    /** The landmark structures the STRUCTURE eggs cover (StructureLoader's
     *  packaged set + the template built-ins). */
    public static final String[] LANDMARK_KEYS = {
            "blast_hall_04", "habitat_theta_7", "outpost_field_workshop",
            "security_gatehouse_bunker", "industrial_kiln_foundry", "perimeter_watchtower",
            "raider_camp_outpost", "ruined_gloom_vault", "hydro_substation"
    };

    /** Registers every egg item into the ItemRegistry (idempotent). Called at
     *  ItemRegistry.load time so the atlas bake paints the icons. */
    public static synchronized void registerEggs() {
        if (registered) return;
        registered = true;
        ItemRegistry reg = ItemRegistry.get();
        for (String mob : mobEggIds()) register(reg, Kind.MOB, mob, mobColor(mob));
        for (String boss : bf.entity.MobManager.bossIds()) register(reg, Kind.BOSS, boss, bossColor(boss));
        for (String structure : structureEggIds()) register(reg, Kind.STRUCTURE, structure, "#7a7466");
    }

    /** The mob ids that carry eggs (Kind names; husk_king rides the boss set). */
    public static java.util.List<String> mobEggIds() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (bf.entity.Mob.Kind k : bf.entity.Mob.Kind.values()) {
            if (k == bf.entity.Mob.Kind.HUSK_KING) continue;   // boss egg
            out.add(k.name().toLowerCase());
        }
        return out;
    }

    /** Structure ids that carry eggs (landmarks + template built-ins). */
    public static java.util.List<String> structureEggIds() {
        java.util.List<String> out = new java.util.ArrayList<>(java.util.Arrays.asList(LANDMARK_KEYS));
        try {
            for (bf.world.TemplateManager.Template t : bf.world.TemplateManager.get().all())
                if (t.builtin) out.add(t.key);
        } catch (Throwable ignored) { }
        return out;
    }

    private static void register(ItemRegistry reg, Kind kind, String target, String color) {
        String key = "egg_" + kind.name().toLowerCase() + "_" + target;
        String name = switch (kind) {
            case MOB -> target.toUpperCase() + " SPAWN EGG";
            case BOSS -> target.toUpperCase() + " BOSS EGG";
            case STRUCTURE -> target.toUpperCase() + " BLUEPRINT EGG";
        };
        int id = nextId++;
        boolean ok = reg.registerRuntime(new ItemRegistry.ItemDef(id, key, name,
                ItemRegistry.Category.CONSUMABLE, 16, 0, null, null, null, null,
                color, "#e8e6df"));
        if (!ok) return;
        Egg egg = new Egg(kind, target, id);
        BY_ITEM.put(id, egg);
        BY_KEY.put(key, egg);
    }

    /** The egg an inventory item id holds, or null. */
    public static Egg eggFor(int itemId) {
        return BY_ITEM.get(itemId);
    }

    /** The egg by its item key ("egg_boss_ophir"), or null. */
    public static Egg eggByKey(String key) {
        return BY_KEY.get(key == null ? "" : key.toLowerCase());
    }

    /** Egg item key for a kind + target. */
    public static String eggKey(Kind kind, String target) {
        return "egg_" + kind.name().toLowerCase() + "_" + target;
    }

    /** Total registered eggs (telemetry/tests). */
    public static int count() { return BY_ITEM.size(); }

    /** Thematic egg color per mob family. */
    static String mobColor(String mob) {
        return switch (mob) {
            case "husk" -> "#c9a86b";
            case "grazer" -> "#8fbf6f";
            case "cinder" -> "#e86520";
            case "stalker" -> "#5a5f66";
            case "gloom_stalker" -> "#3d4a55";
            case "iron_colossus" -> "#8a8f96";
            case "feral_automaton" -> "#b0653c";
            case "critter_45a1" -> "#d9c9a8";
            case "moss_stalker" -> "#6f8f4f";
            case "gloom_lurker" -> "#2e3a42";
            case "slag_hound" -> "#a3552e";
            case "kiln_warden" -> "#9c6b3f";
            case "valkor_iron_colossus", "valkor" -> "#c9a86b";
            case "ophir_abyssal_leviathan", "ophir" -> "#71c6d8";
            case "solis_zero_broken_relay", "solis_zero" -> "#ffd9a0";
            default -> "#9aa3ad";
        };
    }

    static String bossColor(String boss) { return mobColor(boss); }

    private EggRegistry() { }

    /** G5.5: an ItemRegistry reload (F6 / late tests) replaces the instance -
     *  re-arm the runtime registration so the live maps repopulate. */
    public static synchronized void resetForReload() {
        registered = false;
        BY_ITEM.clear();
        BY_KEY.clear();
    }
}
