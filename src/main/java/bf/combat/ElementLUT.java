package bf.combat;

import java.util.Locale;
import java.util.Map;

/**
 * R25 / R24 W-E — THE ELEMENT IDENTITY LUT (handoff §6).
 *
 * SPEC / hard rule: "Do not per-weapon vary these. Consistency across every
 * enemy and every weapon is what makes the combat readable."
 *
 * THIS CLASS IS THE SINGLE SOURCE. There are no per-weapon color overrides
 * anywhere else in the tree (acceptance #13 is a grep on that law: search for
 * the hexes outside this file and you find none). The two palette
 * substitutions the handoff documents are RESOLVED here: the engine owns the
 * exact spec hexes (#FFD34D thermal hit, #FFE9B8 lumen hit); the player FX
 * bank's authored substitutes (#FFB03A / #F4F8FF) stay untouched in the bank
 * data - runtime tinting goes through THIS table.
 *
 * Capacitor conversion (§5 Axis 3): grade 0 none, I 15%, II 30%, III 45%
 * physical -> elemental. Grade stat data mirrors the §5 A3 table so the
 * combat/codex readouts never restate it by hand.
 */
public final class ElementLUT {

    public static final int THERMAL = 0;
    public static final int ARC = 1;
    public static final int KINETIC = 2;
    public static final int WET = 3;   // Wet / Abyssal
    public static final int LUMEN = 4;
    public static final int RIFT = 5;

    public static final int COUNT = 6;

    private ElementLUT() {
    }

    /** one row per element: {name, telegraphHex, hitHex} - §6 exactly. */
    private static final String[][] ROWS = {
        {"thermal",  "#FF6A1A", "#FFD34D"},
        {"arc",      "#1CE8FF", "#FFB03A"},
        {"kinetic",  "#FFF6E0", "#C9D4DE"},
        {"wet",      "#66F0FF", "#1ED4B8"},
        {"lumen",    "#F4F8FF", "#FFE9B8"},
        {"rift",     "#9D6BFF", "#F4F8FF"},
    };

    public static String name(int elementId) {
        return ROWS[Math.floorMod(elementId, COUNT)][0];
    }

    /** the pre-hit telegraph color (CSS-style hex, uppercase). */
    public static String telegraphHex(int elementId) {
        return ROWS[Math.floorMod(elementId, COUNT)][1].toUpperCase(Locale.ROOT);
    }

    /** the on-hit color (CSS-style hex, uppercase). */
    public static String hitHex(int elementId) {
        return ROWS[Math.floorMod(elementId, COUNT)][2].toUpperCase(Locale.ROOT);
    }

    /** parse "#RRGGBB" -> 0xRRGGBB (battery + renderer convenience). */
    public static int rgb(String hex) {
        return Integer.parseInt(hex.substring(1), 16);
    }

    public static int telegraphRgb(int elementId) {
        return rgb(telegraphHex(elementId));
    }

    public static int hitRgb(int elementId) {
        return rgb(hitHex(elementId));
    }

    /**
     * Resolve the element id from an item/capacitor key (first family token
     * wins; unknown keys are KINETIC 0-damage-neutral: the physical baseline,
     * never a fabricated element).
     */
    public static int elementId(String key) {
        if (key == null) return KINETIC;
        String k = key.toLowerCase(Locale.ROOT);
        if (k.contains("thermal")) return THERMAL;
        if (k.contains("arc")) return ARC;
        if (k.contains("lumen")) return LUMEN;
        if (k.contains("rift")) return RIFT;
        if (k.contains("wet") || k.contains("abyssal")) return WET;
        return KINETIC;
    }

    // ---- §5 Axis 3: the capacitor conversion + grade stat data --------------

    /** physical -> elemental conversion by grade: none 0, I 15%, II 30%, III 45%. */
    public static final float[] CAPACITOR_CONVERSION = {0.0F, 0.15F, 0.30F, 0.45F};

    public static float conversionFor(int grade) {
        return CAPACITOR_CONVERSION[Math.min(3, Math.max(0, grade))];
    }

    /** §5 A3 per-grade status buildup (flat, added to the weapon's base). */
    public static final int[] CAPACITOR_BUILDUP = {0, 18, 35, 55};

    public static int buildupFor(int grade) {
        return CAPACITOR_BUILDUP[Math.min(3, Math.max(0, grade))];
    }

    /** The full per-grade identity row (name + telegraph + hit + conversion +
     *  buildup) for the codex / crafting readouts - one authority, restated
     *  nowhere. */
    public static String describe(int elementId, int grade) {
        int g = Math.min(3, Math.max(0, grade));
        return String.format(Locale.ROOT,
            "%s GRADE %d: CONVERSION %.0f%%, +%,d STATUS BUILDUP, TELEGRAPH %s, HIT %s",
            name(elementId).toUpperCase(Locale.ROOT), g,
            conversionFor(g) * 100.0F, buildupFor(g),
            telegraphHex(elementId), hitHex(elementId));
    }

    /** the authored identity table (battery pin: byte-exact vs §6). */
    public static Map<Integer, String[]> table() {
        java.util.LinkedHashMap<Integer, String[]> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i < COUNT; i++) {
            out.put(i, ROWS[i].clone());
        }
        return out;
    }
}
