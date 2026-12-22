package bf.combat;

/**
 * R25 / R24 W-C — THE THREE-AXIS WEAPON PROGRESSION INSTANCE (handoff §5).
 *
 * One weapon slot is ONE 32-bit word (a value type, Law 2: no id bloat;
 * Law 7: no heap). The three axes:
 *
 *   Axis 1  mkTier        Mk.I→IV structural calibration (Era-gated rebuilds;
 *                         the tier table lives in WeaponMk.MK_MULT -
 *                         migrated to the §5 law {1.00, 1.30, 1.60, 1.90}).
 *   Axis 2  refineRank    +0→+3 micro-refinement per tier (lathe temper bands;
 *                         +5% DMG / +6% Poise / +8% Status per rank).
 *   Axis 3  capacitor     elemental infusion (id 0..7, grade 0=none I..III;
 *                         conversion 15/30/45% physical→elemental, §5 A3).
 *
 * field set is the contract; bit widths per the handoff sketch:
 *   weaponTypeId 6 | mkTier 2 | refineRank 2 | branchId 1 | capacitorId 3 |
 *   capacitorGrade 2 | relicId 6 | pad 10  = 32.
 *
 * THE MATH (§5, implemented exactly):
 *   finalDMG    = baseDMG  × mkMult × (1 + 0.05 × refineRank)
 *   finalPoise  = basePoise× mkPoise × (1 + 0.06 × refineRank)
 *   finalStatus = baseStatus × (1 + 0.08 × refineRank)
 *
 * PROMOTION LAW: a tier promotion resets the rank to +0 and must never feel
 * like a loss - Mk.I+3 (1.15x) < Mk.II+0 (1.30x), proven by the battery.
 *
 * Live-object bridge: the +0..+20 calibration ladder an ItemStack already
 * carries (Enhancement, lathe-driven) maps onto the four rank bands in fives:
 *   +0..4 = rank 0, +5..9 = rank 1, +10..14 = rank 2, +15..20 = rank 3.
 * The branch/capacitor/relic axes resolve from the WeaponLoadout sockets
 * (HEAD / CAPACITOR / RELIC); a socket with no authored capacitor item
 * leaves grade 0 (none) - never fabricated.
 */
public final class WeaponInstance {

    // ---- bitfield layout (field set is the contract) ------------------------
    private static final int W_TYPE = 6;    // weapon family id   [ 0 ..  5]
    private static final int W_MK = 2;      // mk tier            [ 0 ..  1]
    private static final int W_REFINE = 2;  // temper rank        [ 2 ..  3]
    private static final int W_BRANCH = 1;   // Mk.IV branch A/B   [ 4]
    private static final int W_CAP = 3;     // capacitor element  [ 5 ..  7]
    private static final int W_GRADE = 2;    // capacitor grade    [ 8 ..  9]
    private static final int W_RELIC = 6;    // boss relic id      [10 .. 15]

    public static final int MAX_REFINE = 3;

    public final int packed;

    private WeaponInstance(int packed) {
        this.packed = packed;
    }

    public static WeaponInstance ofPacked(int packed) {
        return new WeaponInstance(packed);
    }

    // ---- field accessors (pure bit math, zero allocation) --------------------
    public int weaponTypeId() { return (packed) & 0x3F; }
    public int mkTier() { return (packed >>> W_TYPE) & 0x3; }
    public int refineRank() { return (packed >>> (W_TYPE + W_MK)) & 0x3; }
    public int branchId() { return (packed >>> (W_TYPE + W_MK + W_REFINE)) & 0x1; }
    public int capacitorId() { return (packed >>> (W_TYPE + W_MK + W_REFINE + W_BRANCH)) & 0x7; }
    public int capacitorGrade() { return (packed >>> (W_TYPE + W_MK + W_REFINE + W_BRANCH + W_CAP)) & 0x3; }
    public int relicId() { return (packed >>> (W_TYPE + W_MK + W_REFINE + W_BRANCH + W_CAP + W_GRADE)) & 0x3F; }

    /** pack exactly per the §5 sketch (static, round-trip-provable). */
    public static int pack(int weaponTypeId, int mkTier, int refineRank, int branchId,
                           int capacitorId, int capacitorGrade, int relicId) {
        return (weaponTypeId & 0x3F)
            | ((mkTier & 0x3) << W_TYPE)
            | ((refineRank & 0x3) << (W_TYPE + W_MK))
            | ((branchId & 0x1) << (W_TYPE + W_MK + W_REFINE))
            | ((capacitorId & 0x7) << (W_TYPE + W_MK + W_REFINE + W_BRANCH))
            | ((capacitorGrade & 0x3) << (W_TYPE + W_MK + W_REFINE + W_BRANCH + W_CAP))
            | ((relicId & 0x3F) << (W_TYPE + W_MK + W_REFINE + W_BRANCH + W_CAP + W_GRADE));
    }

    public WeaponInstance withMk(int mkTier) {
        return ofPacked(pack(weaponTypeId(), mkTier, refineRank(), branchId(),
            capacitorId(), capacitorGrade(), relicId()));
    }

    /** The PROMOTION LAW: tier up, rank resets to +0 (never a loss - the
     *  battery proves Mk.I+3 1.15x < Mk.II+0 1.30x for every family). */
    public WeaponInstance promoted() {
        return ofPacked(pack(weaponTypeId(), Math.min(3, mkTier() + 1), 0, branchId(),
            capacitorId(), capacitorGrade(), relicId()));
    }

    // ---- the §5 math (exact) --------------------------------------------------
    /** mk damage multiplier table access (WeaponMk.MK_MULT owns the values). */
    public static float mkMult(int mkTier) {
        return bf.game.WeaponMk.mkMult(mkTier);
    }

    public static float finalDMG(float baseDMG, int mkTier, int refineRank) {
        return baseDMG * mkMult(mkTier) * (1.0F + 0.05F * Math.min(MAX_REFINE, Math.max(0, refineRank)));
    }

    public static float finalPoise(float basePoise, int mkTier, int refineRank) {
        // §5 Axis-1 poise ladder: 1.00 / 1.15 / 1.35 / 1.55
        float mkPoise = switch (Math.min(3, Math.max(0, mkTier))) {
            case 1 -> 1.15F;
            case 2 -> 1.35F;
            case 3 -> 1.55F;
            default -> 1.00F;
        };
        return basePoise * mkPoise * (1.0F + 0.06F * Math.min(MAX_REFINE, Math.max(0, refineRank)));
    }

    public static float finalStatus(float baseStatus, int refineRank) {
        return baseStatus * (1.0F + 0.08F * Math.min(MAX_REFINE, Math.max(0, refineRank)));
    }

    /** The live combat's one multiplier: mk tier x refinement band, for the
     *  InputController melee sites (the plan's consumer routing). */
    public static float damageMultiplier(int mkTier, int refineRank) {
        return mkMult(mkTier) * (1.0F + 0.05F * Math.min(MAX_REFINE, Math.max(0, refineRank)));
    }

    /** refinement glow uniform (§5 Axis 2): 0.00 / 0.33 / 0.66 / 1.00. */
    public static float refinementGlow(int refineRank) {
        return switch (Math.min(MAX_REFINE, Math.max(0, refineRank))) {
            case 1 -> 0.33F;
            case 2 -> 0.66F;
            case 3 -> 1.00F;
            default -> 0.00F;
        };
    }

    /** parry-chime playback-rate law (§5 Axis 2 / §8): 1 + 0.04 x rank. */
    public static float parryChimeRate(int refineRank) {
        return 1.0F + 0.04F * Math.min(MAX_REFINE, Math.max(0, refineRank));
    }

    // ---- the live-object bridge ----------------------------------------------
    /** The +0..+20 lathe calibration ladder folded onto the four temper
     *  bands in fives (declared mapping, battery-pinned). */
    public static int refineRankOf(bf.game.ItemStack st) {
        if (st == null) return 0;
        return Math.min(MAX_REFINE, Math.max(0, st.enhLevel) / 5);
    }

    /** The live damage multiplier for a held stack (mk x temper band). */
    public static float damageMultiplier(bf.game.ItemStack st) {
        if (st == null) return 1.0F;
        return damageMultiplier(st.mk, refineRankOf(st));
    }

    /**
     * Build the full instance word from the live objects: family from the
     * weapons catalog order (stable index), tier from the stack, temper from
     * the calibration band, capacitor/relic from the loadout sockets.
     * Save/load contract: the returned word round-trips through the field
     * accessors bit-exactly (battery-pinned).
     */
    public static WeaponInstance of(bf.game.ItemStack st, bf.item.WeaponLoadout loadout) {
        int weaponTypeId = 0;
        int idx = 0;
        for (var def : bf.game.WeaponMk.all()) {
            if (def.itemId == (st == null ? -1 : st.itemId)) {
                weaponTypeId = idx;
                break;
            }
            idx++;
        }
        int mkTier = st == null ? 0 : Math.min(3, Math.max(0, st.mk));
        int refine = refineRankOf(st);
        int branch = 0; // Mk.IV branch reforge: post-1.0 field, reserved at 0
        int capId = 0, capGrade = 0;
        if (loadout != null) {
            int capItem = loadout.socket(1); // CAPACITOR // ARC CORE
            if (capItem > 0) {
                String key = String.valueOf(bf.game.ItemRegistry.get().key(capItem));
                capId = bf.combat.ElementLUT.elementId(key);
                capGrade = capGradeOf(key);
            }
        }
        int relic = loadout == null ? 0 : loadout.socket(2); // RELIC // WARDEN'S LAMP
        return ofPacked(pack(weaponTypeId, mkTier, refine, branch, capId, capGrade, relic));
    }

    /** capacitor grade from the item key (grade markers ii/2/iii/3 or mk). */
    static int capGradeOf(String key) {
        String k = key.toLowerCase(java.util.Locale.ROOT);
        if (k.contains("gradeiii") || k.contains("grade_3") || k.contains("grade3")) return 3;
        if (k.contains("gradeii") || k.contains("grade_2") || k.contains("grade2")) return 2;
        if (k.contains("gradei") || k.contains("grade_1") || k.contains("grade1")) return 1;
        return 1; // a socketed capacitor without an explicit grade is Grade I
    }
}
