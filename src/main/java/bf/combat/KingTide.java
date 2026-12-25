package bf.combat;

import java.util.Locale;

/**
 * OPERATION KING TIDE (R26) — THE COMBAT FEEL PARAMETER MASTER SHEET.
 *
 * R1 hard rule honored: the engine already ships a 20 TPS fixed-tick sim
 * (CombatClock.TICK_MS = 50), a presentation-only hitstop (R15/R19 law), the
 * R15 attack state machine (attacks.json: startup/active/recovery windows,
 * cancel graphs, chains, sweeps), the A4 dodge verbs (dash [100,300) ms +
 * Q-roll [120,360) ms i-frames), parry (150 ms window) and the poise/stagger
 * system (Mob poise pools, stagger 2.5 s mob / 4.0 s boss, riposte 3.0x via
 * bf.entity.Combat). THIS CLASS adds the KING TIDE deltas that were missing,
 * as pure functions pinned by the battery:
 *
 *   1.1  HITSTOP effective_ms law - authored x weapon-weight x tier factor,
 *        clamped 25..130 ms, converted to ticks ONCE; multi-target sweeps:
 *        primary full, secondaries 0.6x and never extend the primary hold.
 *   1.2  The FINISHER tier (the 3rd chain hit / charged finisher) - hitstop
 *        105 ms authored + trauma 0.55 (the light/heavy tiers already live
 *        in CameraFeedback: 0.18 / 0.34).
 *   1.6  POISE refinement - +6% poise damage per micro-refinement rank (the
 *        R25/W-C axis-2 law, now applied on the live hit path).
 *   1.4  The R1-brief dodge table as pinned data (tick windows are the
 *        existing A4 canon; the table records both spellings so the
 *        engine contract and the brief can be diffed honestly).
 *   1.5  PARRY/RIPOSTE data - active 0.04-0.20 s, whiff recovery 300 ms,
 *        riposte window 0.20-0.50 s at 3.0x, just-guard first 60 ms.
 *
 * Every numeric value is a STARTING VALUE with its tuning range recorded in
 * TUNING.md (R8); the battery pins each table so a tuning change is always
 * a deliberate, visible edit.
 */
public final class KingTide {

    private KingTide() {
    }

    // ==========================================================================
    // 1.1 HITSTOP — authored table + weight/tier factors + the 25..130 clamp
    // ==========================================================================
    /** authored hit-stop, ms: light connect / heavy connect / finisher. */
    public static final float HITSTOP_LIGHT_MS = 40.0F;
    public static final float HITSTOP_HEAVY_MS = 85.0F;
    public static final float HITSTOP_FINISHER_MS = 105.0F;
    public static final float HITSTOP_MIN_MS = 25.0F;
    public static final float HITSTOP_MAX_MS = 130.0F;

    /** weapon weight classes (§1.1): fast cleaver / standard pike / heavy maul. */
    public enum WeaponWeight {
        FAST(0.85F), STANDARD(1.00F), HEAVY(1.15F), FINISHER(1.30F);

        public final float factor;

        WeaponWeight(float factor) {
            this.factor = factor;
        }
    }

    /**
     * The §1.1 law: effective_ms = clamp(authored * weight_factor * tier_factor,
     * 25, 130). tier_factor is 1.10 for the FINISHER weight ONLY when the
     * authored value is low-end (< 100 ms) — the spec's exact conditional.
     */
    public static float effectiveHitstopMs(float authoredMs, WeaponWeight weight) {
        float w = weight.factor;
        float tierFactor = (weight == WeaponWeight.FINISHER && authoredMs < 100.0F) ? 1.10F : 1.00F;
        float eff = authoredMs * w * tierFactor;
        return Math.max(HITSTOP_MIN_MS, Math.min(HITSTOP_MAX_MS, eff));
    }

    /** tick conversion ONCE per resolution (20 TPS; CombatClock.ticksOf law). */
    public static int effectiveHitstopTicks(float authoredMs, WeaponWeight weight) {
        return bf.CombatClock.ticksOf(effectiveHitstopMs(authoredMs, weight));
    }

    /** §1.1 sweep law: secondaries hold at 0.6x and NEVER extend the primary. */
    public static final float SWEEP_SECONDARY_FACTOR = 0.6F;

    /** §1.1 sweep law, honest form: a SECONDARY target's hold is
     *  ceil(0.6 x the primary's hold) - the PRIMARY's hold is never raised
     *  by a secondary connecting (no extension), and a connecting secondary
     *  still reads (>= 1 tick). */
    public static int secondaryHitstopTicks(float authoredMs, WeaponWeight weight) {
        int hold = effectiveHitstopTicks(authoredMs, weight);
        return Math.max(1, (int) Math.ceil(hold * SWEEP_SECONDARY_FACTOR));
    }

    // ==========================================================================
    // 1.2 TRAUMA — the finisher tier (light 0.18 / heavy 0.34 live in CameraFeedback)
    // ==========================================================================
    public static final float TRAUMA_LIGHT = 0.18F;
    public static final float TRAUMA_HEAVY = 0.34F;
    public static final float TRAUMA_FINISHER = 0.55F;
    public static final float TRAUMA_DECAY_PER_SEC = 1.0F; // tuning start (live: 1.55)

    // ==========================================================================
    // 1.6 POISE — base poise damage + the refinement law (+6% per rank)
    // ==========================================================================
    public static final float POISE_DMG_LIGHT = 8.0F;
    public static final float POISE_DMG_MEDIUM = 14.0F;
    public static final float POISE_DMG_MAUL = 28.0F;
    public static final float POISE_DECAY_PER_SEC = 10.0F;
    public static final float POISE_DECAY_DELAY_SEC = 3.0F;
    /** §1.6: +6% poise damage per micro-refinement rank (R25/W-C axis 2). */
    public static float poiseRefinementMultiplier(int refineRank) {
        return 1.0F + 0.06F * Math.min(WeaponInstance.MAX_REFINE, Math.max(0, refineRank));
    }

    /** pools: player / light / medium / elite / boss. */
    public static final float[] POISE_POOLS = {100.0F, 60.0F, 120.0F, 180.0F, 300.0F};

    // ==========================================================================
    // 1.4 DODGE — the R1-brief table, pinned. R33B: the table is promoted
    // from recorded data to the LIVE evasion authority (docs/R33B_ENGINE_ROUND_DESIGN.md
    // section 2) - PlayerActions routes every dodge-family input to one of
    // these clips, and Player.dodgeClip executes the per-clip duration,
    // absolute i-frame window, stamina cost and ease-curve displacement.
    // The legacy R2-d executors (Player.dodge/roll/airDash) stay as the
    // pinned compat surface their batteries encode.
    // ==========================================================================
    /** R33B: stable clip indices for the live router (PlayerActions).
     * BACKSTEP = the no-input/back evade, DODGE_L/R = strafe, ROLL_FWD =
     * the forward roll, SLIDE = the sprint-forward slide evade. */
    public static final int CLIP_BACKSTEP = 0;
    public static final int CLIP_DODGE_LEFT = 1;
    public static final int CLIP_DODGE_RIGHT = 2;
    public static final int CLIP_ROLL_FWD = 3;
    public static final int CLIP_SLIDE = 4;

    public static final class DodgeClip {
        public final String name;
        public final int durationTicks;
        public final int iframeStartTick;   // inclusive
        public final int iframeEndTick;     // exclusive
        public final int perfectStart, perfectEnd; // optional mastery window
        public final float distanceM;
        public final int staminaCost;

        DodgeClip(String name, int dur, int is, int ie, int ps, int pe, float dist, int cost) {
            this.name = name;
            this.durationTicks = dur;
            this.iframeStartTick = is;
            this.iframeEndTick = ie;
            this.perfectStart = ps;
            this.perfectEnd = pe;
            this.distanceM = dist;
            this.staminaCost = cost;
        }

        /** §1.3: the window is ABSOLUTE ticks - never scaled by playback. */
        public boolean invulnerableAt(int tick) {
            return tick >= iframeStartTick && tick < iframeEndTick;
        }

        /** R33B (design doc section 2): the clip's normalized displacement
         * ease d(u), u in [0,1] - d(0)=0, d(1)=1, monotone. Integrating the
         * per-tick deltas D*(d(u)-d(u_prev)) reproduces the clip's authored
         * distance EXACTLY (no drift, no rounding accumulation).
         *  - backstep / dodge_l / dodge_r / roll_forward: the R1 curves
         *    (ease-out quadratic / smoothstep / ease-out cubic);
         *  - slide: piecewise sqrt(0..0.3) -> linear(0.3..0.8) ->
         *    ease-out(0.8..1) with C1-continuous slopes (c = 1.25*sqrt(0.3)
         *    solves the 2*(1-v2) == m continuity system exactly). */
        public float ease(float u) {
            if (u <= 0.0F) {
                return 0.0F;
            }
            if (u >= 1.0F) {
                return 1.0F;
            }
            switch (this.name) {
                case "backstep":
                    return 1.0F - (1.0F - u) * (1.0F - u);
                case "dodge_left":
                case "dodge_right":
                    return u * u * (3.0F - 2.0F * u);
                case "roll_forward":
                    float e = 1.0F - u;
                    return 1.0F - e * e * e;
                case "slide": {
                    final float a = 0.3F, b = 0.8F;
                    // C1 continuity at BOTH knots: sqrt slope c/(2*sqrt(a))
                    // == linear slope m, and m == 2*(1-v2)/(1-b) at b (the
                    // 1/(1-b) chain-rule term) - solving gives
                    // c = 10*sqrt(a)/(3 + 10*a) = 5*sqrt(0.3)/3 exactly.
                    final float c = 5.0F * (float) Math.sqrt(a) / 3.0F;
                    final float s = (float) Math.sqrt(a);
                    if (u < a) {
                        return c * (float) Math.sqrt(u);
                    }
                    final float v1 = c * s;
                    final float m = c / (2.0F * s);
                    if (u < b) {
                        return v1 + m * (u - a);
                    }
                    final float v2 = v1 + m * (b - a);
                    final float w = (u - b) / (1.0F - b);
                    return v2 + (1.0F - v2) * (1.0F - (1.0F - w) * (1.0F - w));
                }
                default:
                    return u;
            }
        }
    }

    public static final DodgeClip[] DODGE_TABLE = {
        new DodgeClip("backstep", 6, 0, 4, 2, 3, 0.9F, 10),
        new DodgeClip("dodge_left", 8, 0, 6, 3, 4, 1.4F, 14),
        new DodgeClip("dodge_right", 8, 0, 6, 3, 4, 1.4F, 14),
        new DodgeClip("roll_forward", 12, 1, 10, 5, 7, 2.6F, 18),
        new DodgeClip("slide", 12, 2, 9, 5, 6, 3.2F, 20),
    };

    public static final int INPUT_BUFFER_TICKS = 3;

    // ==========================================================================
    // 1.5 PARRY / RIPOSTE — pinned data (the live window is CombatClock 150 ms)
    // ==========================================================================
    public static final float PARRY_ACTIVE_START_SEC = 0.04F;
    public static final float PARRY_ACTIVE_END_SEC = 0.20F;
    public static final float PARRY_WHIFF_RECOVERY_SEC = 0.30F;
    public static final float RIPOSTE_WINDOW_START_SEC = 0.20F;
    public static final float RIPOSTE_WINDOW_END_SEC = 0.50F;
    public static final float RIPOSTE_DAMAGE_MULT = 3.0F;
    public static final float JUST_GUARD_SEC = 0.06F;   // perfect-block sub-window
    public static final float BOSS_PARRY_POSTURE_MULT = 1.5F; // posture-only on bosses

    // ==========================================================================
    // GAIT (§2.3) — speed matching constants for the stride-warp read
    // ==========================================================================
    public static final float GAIT_WALK_MS = 1.06F;
    public static final float GAIT_RUN_MS = 2.46F;
    public static final float GAIT_SPRINT_MS = 4.0F;

    // ==========================================================================
    // weapon weight resolution — the live family -> §1.1 weight class
    // ==========================================================================
    /** family key (weapons.json / WeaponMk) -> weight class. Pike carries the
     *  standard weight; the ranged families default to standard. */
    public static WeaponWeight weightOfFamily(String familyKey) {
        if (familyKey == null) {
            return WeaponWeight.STANDARD;
        }
        String k = familyKey.toLowerCase(Locale.ROOT);
        if (k.contains("cutter") || k.contains("rim_caster")) {
            return WeaponWeight.FAST;     // cleaver: fast, cancels earliest
        }
        if (k.contains("anvil_clamp") || k.contains("maul")) {
            return WeaponWeight.HEAVY;    // maul: heavy, +4 surcharge canon
        }
        return WeaponWeight.STANDARD;    // pike (seam_pinner) and the rest
    }

    /** the held stack's weight class through the live WeaponMk resolver. */
    public static WeaponWeight weightOfHeld(bf.game.ItemStack held) {
        if (held == null) {
            return WeaponWeight.STANDARD;
        }
        var def = bf.game.WeaponMk.forItem(held.itemId);
        return def != null ? weightOfFamily(def.key) : WeaponWeight.STANDARD;
    }

    /** weapon-weight recovery cancel gate (§2.4 / R25 canon): ticks after
     *  recovery start a dodge-out is accepted + the stamina surcharge. */
    public static int recoveryCancelOpenTicks(WeaponWeight w) {
        return switch (w) {
            case FAST -> 1;
            case HEAVY -> 5;
            default -> 3;   // pike: standard
        };
    }

    public static int dodgeSurcharge(WeaponWeight w) {
        return switch (w) {
            case FAST -> 0;
            case HEAVY -> 4;
            default -> 2;   // pike
        };
    }
}
