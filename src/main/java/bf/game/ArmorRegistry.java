package bf.game;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * G5.5c: ARMOR SETS from the DesignBridge studio export (2026-12-02 batch).
 *
 * 58 grounded boxmodel pieces across the five Strata sets:
 *   bathysphere (S3), charter_shift, vanguard_sluice (S1), kiln_breaker (S2),
 *   solis_loom (S4) - each in mk1/mk2/mk3 grades x head/chest/legs/boots.
 *
 * The pieces are virtual runtime items (the EggRegistry pattern): obtained
 * via /give armor <key>, right-clicked to EQUIP (the worn set stacks a flat
 * defense reduction into Player.damage), and each boxmodel renders through
 * the DesignBridge so future third-person/armor display work has the rigs.
 */
public final class ArmorRegistry {
    private ArmorRegistry() { }

    /** Item id space for armor pieces (clear of items.json + eggs). */
    public static final int ARMOR_BASE = 3000;

    /** One armor piece. */
    public static final class Piece {
        public final String key;      // armor_bathysphere_mk2_chest
        public final int itemId;
        public final String set;      // bathysphere
        public final String slot;     // head/chest/legs/boots
        public final int mk;          // 1..3
        public final int defense;     // flat damage reduction when worn
        Piece(String key, int itemId, String set, String slot, int mk, int defense) {
            this.key = key; this.itemId = itemId; this.set = set; this.slot = slot;
            this.mk = mk; this.defense = defense;
        }
    }

    private static final List<Piece> PIECES = new ArrayList<>();
    private static boolean registered;

    /** Set key -> stratum display tag. */
    public static String setTag(String set) {
        return switch (set) {
            case "bathysphere" -> "S3 ABYSSAL TRENCH";
            case "kiln_breaker" -> "S2 ASHEN FOUNDRY";
            case "solis_loom" -> "S4 CLOUD SPIRE";
            default -> "S1 SPILLWAY SHELF";
        };
    }

    /** Registers every armor_* boxmodel as an equippable item (idempotent). */
    public static synchronized void registerArmor() {
        if (registered) return;
        registered = true;
        ItemRegistry reg = ItemRegistry.get();
        int next = ARMOR_BASE;
        for (String key : scanKeys()) {
            // armor_<set...>_mk<n>_<slot>  (set may itself contain _mk or _vanguard)
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^armor_(.+)_mk([123])_(head|chest|legs|boots)$").matcher(key.toLowerCase(Locale.ROOT));
            if (!m.matches()) continue;
            String set = m.group(1);
            String slot = m.group(3);
            int mk = Integer.parseInt(m.group(2));
            int defense = mk;   // mk1 = -1 dmg, mk2 = -2, mk3 = -3 per piece
            int id = next++;
            boolean ok = reg.registerRuntime(new ItemRegistry.ItemDef(id, key, set.toUpperCase() + " " + slot.toUpperCase()
                    + " MK" + mk + " (DEF " + defense + ")", ItemRegistry.Category.MATERIAL, 1, 0,
                    null, null, null, null, setTint(set, mk), "#e8e6df"));
            if (!ok) continue;
            PIECES.add(new Piece(key, id, set, slot, mk, defense));
        }
        System.out.println("[armor] " + PIECES.size() + " armor pieces registered (DesignBridge 2026-12-02 batch)");
    }

    private static String setTint(String set, int mk) {
        String base = switch (set) {
            case "bathysphere" -> "#3c5a74";
            case "kiln_breaker" -> "#7a4a30";
            case "solis_loom" -> "#c0b878";
            case "charter_shift" -> "#5a7a4c";
            default -> "#6a7a84";
        };
        return mk >= 3 ? base : (mk == 2 ? "#8a8a8a" : "#9a9a9a");
    }

    /** The armor boxmodel keys on disk/classpath (armor_* stems). */
    private static List<String> scanKeys() {
        List<String> keys = new ArrayList<>();
        for (String dir : new String[]{"boxmodels", "src/main/resources/boxmodels"}) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(Path.of(dir), "armor_*.json")) {
                for (Path p : ds) keys.add(p.getFileName().toString().replace(".json", ""));
            } catch (IOException ignored) { }
        }
        if (keys.isEmpty()) {
            // classpath fallback: the imported set is fixed, list the shipped stems
            for (String k : SHIPPED) keys.add(k);
        }
        return keys;
    }

    private static final String[] SHIPPED = {
            "armor_bathysphere_mk1_boots",
            "armor_bathysphere_mk1_chest",
            "armor_bathysphere_mk1_head",
            "armor_bathysphere_mk1_legs",
            "armor_bathysphere_mk2_boots",
            "armor_bathysphere_mk2_chest",
            "armor_bathysphere_mk2_head",
            "armor_bathysphere_mk2_legs",
            "armor_bathysphere_mk3_boots",
            "armor_bathysphere_mk3_head",
            "armor_bathysphere_mk3_legs",
            "armor_charter_shift_mk1_boots",
            "armor_charter_shift_mk1_head",
            "armor_charter_shift_mk1_legs",
            "armor_charter_shift_mk2_boots",
            "armor_charter_shift_mk2_legs",
            "armor_charter_shift_mk3",
            "armor_charter_shift_mk3_boots",
            "armor_charter_shift_mk3_chest",
            "armor_charter_shift_mk3_head",
            "armor_charter_shift_mk3_legs",
            "armor_kiln_breaker_bulwark",
            "armor_kiln_breaker_bulwark_preview",
            "armor_kiln_breaker_mk1_boots",
            "armor_kiln_breaker_mk1_chest",
            "armor_kiln_breaker_mk1_head",
            "armor_kiln_breaker_mk1_legs",
            "armor_kiln_breaker_mk2_boots",
            "armor_kiln_breaker_mk2_chest",
            "armor_kiln_breaker_mk2_head",
            "armor_kiln_breaker_mk2_legs",
            "armor_kiln_breaker_mk3_boots",
            "armor_kiln_breaker_mk3_chest",
            "armor_kiln_breaker_mk3_head",
            "armor_kiln_breaker_mk3_legs",
            "armor_solis_loom_mk1_boots",
            "armor_solis_loom_mk1_chest",
            "armor_solis_loom_mk1_head",
            "armor_solis_loom_mk1_legs",
            "armor_solis_loom_mk2_boots",
            "armor_solis_loom_mk2_chest",
            "armor_solis_loom_mk2_head",
            "armor_solis_loom_mk2_legs",
            "armor_solis_loom_mk3_boots",
            "armor_solis_loom_mk3_chest",
            "armor_solis_loom_mk3_head",
            "armor_solis_loom_mk3_legs",
            "armor_vanguard_sluice_mk1_boots",
            "armor_vanguard_sluice_mk1_head",
            "armor_vanguard_sluice_mk1_legs",
            "armor_vanguard_sluice_mk2_boots",
            "armor_vanguard_sluice_mk2_chest",
            "armor_vanguard_sluice_mk2_head",
            "armor_vanguard_sluice_mk2_legs",
            "armor_vanguard_sluice_mk3_boots",
            "armor_vanguard_sluice_mk3_chest",
            "armor_vanguard_sluice_mk3_head",
            "armor_vanguard_sluice_mk3_legs"
    };


    /** The piece an inventory item id holds, or null. */
    public static Piece pieceFor(int itemId) {
        for (Piece p : PIECES) if (p.itemId == itemId) return p;
        return null;
    }

    public static List<Piece> all() { return PIECES; }

    /** G5.5: re-arm after an ItemRegistry reload (instance replaced). */
    public static synchronized void resetForReload() {
        registered = false;
        PIECES.clear();
    }
}
