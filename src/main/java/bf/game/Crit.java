package bf.game;

import java.util.random.RandomGenerator;

/**
 * STRATA GROUP 6: THE TIERED CRIT PIPELINE (crit rate / crit damage / overcrit).
 *
 * Baseline (canon): Crit Rate 5%, Crit Damage +50% (1.50x total). Every strike
 * resolves ONE crit roll from the layered rate:
 *
 *   C_eff = base(weapon) + substat Crit Rate + weakpoint bonus (+35% flat,
 *   boss architectural sockets) + parry buff; a Riposte or a falling/sprint
 *   strike forces C_eff to 1.0 (guaranteed crit).
 *
 *   C_eff <= 1.0 : crit with probability C_eff, multiplier 1 + C_d
 *   C_eff >  1.0 : GUARANTEED crit, plus probability (C_eff - 1.0) of an
 *                  OVER-CRIT ("arc surge") at multiplier 1 + 1.75 * C_d
 *
 * The legacy falling/sprint execution keeps its canon 1.75x feel through the
 * legacyBonus floor (a guaranteed crit with zero substats multiplies as
 * 1 + max(C_d, 0.75) = 1.75) - zero regression on the shipped feel, while
 * substat-driven crits use the pure 1 + C_d math.
 */
public final class Crit {

    public static final float BASE_RATE = 0.05f;
    public static final float BASE_CRIT_DMG = 0.50f;
    /** Weakpoint socket strikes add a flat +35% crit rate for that strike. */
    public static final float WEAKPOINT_BONUS = 0.35f;
    /** Over-crit damage coefficient (1 + 1.75 * C_d). */
    public static final float OVERCRIT_COEFF = 1.75f;
    /** Legacy guaranteed-crit floor (sprint/fall strikes keep the 1.75x feel). */
    public static final float LEGACY_CRIT_FLOOR = 0.75f;

    public enum Tier { NONE, CRIT, OVERCRIT }

    public static final class Result {
        public final Tier tier;
        public final float multiplier;
        public final float rate;        // the effective rate that rolled
        public final float critDmg;     // the crit damage share used
        public Result(Tier t, float m, float r, float cd) { tier = t; multiplier = m; rate = r; critDmg = cd; }
        public boolean crit() { return tier != Tier.NONE; }
        public boolean over() { return tier == Tier.OVERCRIT; }
    }

    /** The weapon's effective crit rate: base + substats from the gear stack. */
    public static float critRate(ItemRegistry.Weapon w, ItemStack stack) {
        float r = w != null ? w.critRate : BASE_RATE;
        if (stack != null) r += Enhancement.substatValue(stack, Enhancement.Stat.CRIT_RATE);
        return r;
    }

    /** The weapon's effective crit damage share: base + substats. */
    public static float critDmg(ItemRegistry.Weapon w, ItemStack stack) {
        float d = w != null ? w.critDmg : BASE_CRIT_DMG;
        if (stack != null) d += Enhancement.substatValue(stack, Enhancement.Stat.CRIT_DMG);
        return d;
    }

    /**
     * One deterministic crit roll.
     *
     * @param rate         effective crit rate (may exceed 1.0 for overcrit builds)
     * @param critDmg      crit damage share (0.50 = 1.5x)
     * @param legacyFloor  guaranteed-crit floor for canon strikes (sprint/fall
     *                     pass 0.75 so a zero-substat weapon still hits 1.75x;
     *                     ordinary hits pass 0)
     * @param rng          the deterministic source
     */
    public static Result roll(float rate, float critDmg, float legacyFloor, RandomGenerator rng) {
        if (rate <= 0f || rng == null) return new Result(Tier.NONE, 1f, rate, critDmg);
        boolean over = false, crit = false;
        if (rate > 1f) {
            crit = true;                                   // guaranteed
            over = rng.nextDouble() < (rate - 1f);         // overflow -> over-crit
        } else {
            crit = rng.nextDouble() < rate;
        }
        if (!crit) return new Result(Tier.NONE, 1f, rate, critDmg);
        if (over) return new Result(Tier.OVERCRIT, 1f + OVERCRIT_COEFF * critDmg, rate, critDmg);
        float share = Math.max(critDmg, legacyFloor);
        return new Result(Tier.CRIT, 1f + share, rate, critDmg);
    }

    /**
     * The final damage pipeline:
     *   D_final = D_base * M_move * M_crit * mitigation * (1 + B_elem)
     */
    public static double damage(double base, double moveMult, Result crit,
                                double def, double armorPen, double elemBonus) {
        double mitigation = 100.0 / (100.0 + def * (1.0 - clamp(armorPen, 0, 0.75)));
        return base * moveMult * crit.multiplier * mitigation * (1.0 + elemBonus);
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private Crit() { }
}
