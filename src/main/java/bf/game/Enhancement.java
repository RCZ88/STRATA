package bf.game;

import java.util.random.RandomGenerator;

/**
 * STRATA GROUP 6: THE GEAR FORGE (Enhancement +0..+20, substat rolling,
 * Magnetic Pins, Resonance Pity, Keep-or-Discard reforge).
 *
 * Anti-brick canon, all enforced here:
 *  - Enhancing NEVER breaks or downgrades a weapon (zero-destruction).
 *  - Substat slots unlock at +4 / +8 / +12 / +16 (capstone at +20).
 *  - Reforge shows BEFORE vs AFTER; REVERT restores the exact prior roll.
 *  - Magnetic Pins lock substats (1 at tier-2 gear, 2 at tier-3/4).
 *  - Deterministic Resonance Pity: +1 Calibration Charge per reforge; at
 *    10/10 the next reforge forces MAX-TIER (100%) rolls on all unlocked
 *    substats and lets the player bias one stat family.
 *
 * The Arc Calibration Lathe (a real ElectricalSystem grid machine) gates the
 * tiers by REAL grid wattage (tierFor) and the Overclock Surge (2.5x wattage
 * spike, 3 s) trips the grid Auto-Breaker when the grid lacks headroom.
 */
public final class Enhancement {

    // ---- the 8 substat families (min = 70% roll, max = 100% roll) ----
    public enum Stat {
        CRIT_RATE    (0.027f, 0.039f, "Crit Rate"),
        CRIT_DMG     (0.054f, 0.078f, "Crit Damage"),
        POISE_BREAK  (0.042f, 0.060f, "Poise Break"),
        ATTACK_SPEED (0.025f, 0.036f, "Attack Speed"),
        CONDUCTIVE   (0.045f, 0.065f, "Conductive"),
        ARMOR_SHRED  (0.035f, 0.050f, "Armor Shred"),
        BATTERY_GAIN (0.040f, 0.060f, "Battery Gain"),
        STAMINA_EFF  (0.030f, 0.045f, "Stamina Efficiency");

        public final float min, max;
        public final String label;
        Stat(float min, float max, String label) { this.min = min; this.max = max; this.label = label; }
    }

    // ---- grid-power tiers (the lathe's real ElectricalSystem coupling) ----
    public static final float WATTS_MIN = 150f;    // below: LOCKED (no grid current)
    public static final float WATTS_T2 = 450f;     // era-2 foundry grid
    public static final float WATTS_T3 = 1200f;    // era-3/4 HV grid

    public enum LatheTier { LOCKED, LOW, MEDIUM, HIGH }

    public static LatheTier tierFor(float gridWatts) {
        if (gridWatts < WATTS_MIN) return LatheTier.LOCKED;
        if (gridWatts < WATTS_T2) return LatheTier.LOW;       // +0..+8,  2 slots, no pins
        if (gridWatts < WATTS_T3) return LatheTier.MEDIUM;     // +9..+12, 3 slots, 1 pin
        return LatheTier.HIGH;                                  // +13..+20, 4 slots, 2 pins
    }

    /** Max enhancement level reachable at this lathe tier. */
    public static int enhanceCap(LatheTier t) {
        return switch (t) { case LOCKED -> 0; case LOW -> 8; case MEDIUM -> 12; case HIGH -> 20; };
    }

    /** Magnetic pins allowed at this lathe tier. */
    public static int pinCap(LatheTier t) {
        return switch (t) { case LOCKED, LOW -> 0; case MEDIUM -> 1; case HIGH -> 2; };
    }

    /** Substat slots unlocked at enhancement level (+4/+8/+12/+16). */
    public static int slotsAt(int enhLevel) {
        int n = 0;
        if (enhLevel >= 4) n++;
        if (enhLevel >= 8) n++;
        if (enhLevel >= 12) n++;
        if (enhLevel >= 16) n++;
        return n;
    }

    /** Catalyst ore required for one enhance step at this level (tier ladder). */
    public static String catalystFor(int enhLevel) {
        if (enhLevel < 8) return "coal";            // T1: foundry coke
        if (enhLevel < 12) return "ferric_billet";  // T2: refined slag-steel
        if (enhLevel < 16) return "cupric_billet";  // T3: pressure alloy
        return "strata_core";                       // T4: spire conductor
    }

    // ---------------------------------------------------------------- substats on a stack

    /** The rolled value of one stat family across all unlocked substat slots. */
    public static float substatValue(ItemStack s, Stat st) {
        if (s == null) return 0f;
        float v = 0f;
        for (int i = 0; i < 4; i++) {
            if (s.subKind[i] == st.ordinal() + 1) v += s.subVal[i];
        }
        return v;
    }

    /** True when slot i is pinned (magnetic pin) on this stack. */
    public static boolean pinned(ItemStack s, int slot) {
        return s != null && slot >= 0 && slot < 4 && (s.pins & (1 << slot)) != 0;
    }

    // ---------------------------------------------------------------- enhancement (+1 step)

    public static final class OpResult {
        public final boolean ok;
        public final String reason;    // null when ok
        public final int level;        // resulting level
        OpResult(boolean ok, String reason, int level) { this.ok = ok; this.reason = reason; this.level = level; }
    }

    /**
     * One +1 enhance step. Zero-destruction: never fails destructively; the
     * only refusals are gating (grid tier / catalyst / max level).
     *
     * @param tier        the lathe's tier (from real grid watts)
     * @param haveCatalyst does the player hold 1 catalyst for this level
     */
    public static OpResult enhance(ItemStack weapon, LatheTier tier, boolean haveCatalyst, RandomGenerator rng) {
        if (weapon == null || weapon.itemId <= 0) return new OpResult(false, "NO WEAPON", 0);
        if (tier == LatheTier.LOCKED) return new OpResult(false, "NO GRID CURRENT - WIRE TO GENERATOR", weapon.enhLevel);
        int cap = enhanceCap(tier);
        if (weapon.enhLevel >= cap) {
            if (weapon.enhLevel >= 20) return new OpResult(false, "MAX +20 CALIBRATION", 20);
            return new OpResult(false, "GRID TOO WEAK FOR +" + (weapon.enhLevel + 1) + " (NEEDS "
                    + (weapon.enhLevel >= 12 ? WATTS_T3 : WATTS_T2) + " W GRID)", weapon.enhLevel);
        }
        if (!haveCatalyst) return new OpResult(false, "NEEDS CATALYST: " + catalystFor(weapon.enhLevel).toUpperCase(), weapon.enhLevel);
        weapon.enhLevel++;
        // milestone unlocks roll a fresh substat into the next slot
        int slots = slotsAt(weapon.enhLevel);
        if (slots > 0 && slots <= 4) {
            int slot = slots - 1;
            if (weapon.subKind[slot] == 0) rollSlot(weapon, slot, 0.70f, null, rng);
        }
        return new OpResult(true, null, weapon.enhLevel);
    }

    // ---------------------------------------------------------------- reforge

    /** One reforge roll for a substat slot: 4 discrete quality tiers
     *  (70 / 80 / 90 / 100 percent of the max roll). */
    static void rollSlot(ItemStack w, int slot, float minRollFloor, Integer forcedStat, RandomGenerator rng) {
        float minFactor = minRollFloor;   // 0.70 default; overclock surge raises to 0.85
        Stat st = forcedStat != null ? Stat.values()[Math.min(forcedStat, 7)] : null;
        if (st == null) {
            // pick a family not already present in another slot
            boolean[] used = new boolean[Stat.values().length];
            for (int i = 0; i < 4; i++) if (w.subKind[i] > 0) used[w.subKind[i] - 1] = true;
            int tries = 0;
            do { st = Stat.values()[rng.nextInt(Stat.values().length)]; tries++; }
            while (used[st.ordinal()] && tries < 32);
        }
        double q = minFactor + (1.0 - minFactor) * rng.nextDouble();
        // snap to the 4 discrete quality tiers (70/80/90/100%)
        q = Math.round(q * 10) / 10.0;
        if (q < minFactor) q = minFactor;
        if (q > 1.0) q = 1.0;
        w.subKind[slot] = st.ordinal() + 1;
        w.subVal[slot] = st.min + (st.max - st.min) * (float) q;
    }

    /**
     * A full reforge: snapshot first (KEEP or REVERT later), reroll every
     * UNLOCKED, UNPINNED substat slot; pinned slots never move; the pity
     * counter advances; at 10/10 the roll is forced MAX (100%) on all rolled
     * slots and may bias one stat family.
     *
     * @param biasStat   1-based Stat ordinal + 1 to force one family, or null
     * @param minRollFloor 0.70, or 0.85 while an Overclock Surge is active
     * @return the snapshot to REVERT to (the before-state)
     */
    public static ItemStack reforge(ItemStack weapon, LatheTier tier, Integer biasStat,
                                    float minRollFloor, RandomGenerator rng) {
        if (weapon == null || weapon.itemId <= 0) return null;
        ItemStack before = weapon.copyGear();
        int slots = Math.min(slotsAt(weapon.enhLevel), 4);
        boolean pity = weapon.pity >= 9;           // this roll is the 10th
        for (int i = 0; i < slots; i++) {
            if (pinned(weapon, i)) continue;        // magnetic pins hold
            if (pity) {
                // forced MAX-TIER roll
                Stat st = biasStat != null ? Stat.values()[Math.min(biasStat, 7)]
                        : Stat.values()[weapon.subKind[i] > 0 ? weapon.subKind[i] - 1 : rng.nextInt(8)];
                weapon.subKind[i] = st.ordinal() + 1;
                weapon.subVal[i] = st.max;
            } else {
                rollSlot(weapon, i, minRollFloor, biasStat, rng);
            }
        }
        weapon.pity = pity ? 0 : (weapon.pity + 1) % 10;
        return before;
    }

    /** REVERT OLD: restore the exact pre-roll snapshot into the live stack. */
    public static void revert(ItemStack weapon, ItemStack before) {
        if (weapon == null || before == null) return;
        weapon.subKind[0] = before.subKind[0]; weapon.subKind[1] = before.subKind[1];
        weapon.subKind[2] = before.subKind[2]; weapon.subKind[3] = before.subKind[3];
        System.arraycopy(before.subVal, 0, weapon.subVal, 0, 4);
        weapon.pity = before.pity;
    }

    // ---------------------------------------------------------------- surge / breaker

    /**
     * Overclock Surge: the lathe draws a 2.5x wattage spike for 3 s. When the
     * grid has no headroom the spike is refused and (per canon) the physical
     * Auto-Breaker trips - the caller passes the grid's live supply and a
     * trip hook wired to the real ElectricalSystem.
     */
    public static final double SURGE_MULT = 2.5;
    public static final int SURGE_TICKS = 60;       // 3 s at 20 TPS

    public interface GridTrip { void trip(); }

    public static boolean surge(float baseWatts, float gridSupplyW, GridTrip breaker) {
        float demanded = (float) (baseWatts * SURGE_MULT);
        if (gridSupplyW < demanded) {
            if (breaker != null) breaker.trip();    // loud solenoid THUNK
            return false;
        }
        return true;
    }

    private Enhancement() { }
}
