package bf.game;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * STRATA PHASE 10: THE ELEMENTAL COMBAT PIPELINE.
 *
 * Combat.md canon: every damage source carries exactly one element - the
 * three North Stars Load / Current / Light, plus Heat. Elements are not
 * cosmetic: they carry the status layer and the four signature combos.
 *
 *   Kinetic (Load)    - impact. On a Shocked target poise damage x2.
 *   Arc (Current)     - electricity. Chains to every Wet target within 4 m.
 *                       Machines build an Overload bar (50% of max poise)
 *                       and shut down 3 s when it fills.
 *   Thermal (Heat)    - fire. Ignites Burning; on a Wet target the water
 *                       flashes to a staggering Steam burst.
 *   Lumen (Light)     - powered light. Harmless to machines and to the
 *                       player; strips Gloomed armor and burns the Gloomed.
 *
 * The player wields elements through CAPACITORS (30% of weapon damage
 * converted, 0.5 Rig Charge per elemental hit - offence ties back to the
 * grid: fight near your light, or fight plain).
 */
public final class Combat {

    public enum Element { KINETIC, ARC, THERMAL, LUMEN }

    // ---- canon constants (Combat.md) ----
    public static final double ARC_CHAIN_RADIUS = 4.0;    // m
    public static final double ARC_CHAIN_SHARE  = 0.5;    // chained hits carry half damage
    public static final float  STEAM_BURST_RADIUS = 2.5f; // m
    public static final float  STEAM_BURST_DAMAGE = 8f;
    public static final int    STEAM_STAGGER_TICKS = 50;  // 2.5 s
    public static final int    BURNING_TICKS  = 80;     // 4 s
    public static final float  BURNING_DPS = 5f;          // 0.25 dmg / tick
    public static final int    SHOCKED_TICKS = 30;       // 1.5 s
    public static final int    WET_TICKS    = 160;       // 8 s after leaving water
    public static final float  OVERLOAD_CAPACITY_SHARE = 0.5f; // bar = 50% of max poise
    public static final int    OVERLOAD_SHUTDOWN_TICKS = 60;  // 3 s
    public static final float  RIG_COST_PER_ELEMENTAL_HIT = 0.5f;

    /** Stagger windows (poise break): 2.5 s mobs, 4 s bosses (canon). */
    public static final int STAGGER_TICKS = 50;
    public static final int STAGGER_TICKS_BOSS = 80;

    /** Machine-family kinds: Arc Overload applies to these. */
    public static boolean isMachine(Mob m) {
        return switch (m.kind) {
            case KILN_WARDEN, FERAL_AUTOMATON, IRON_COLOSSUS,
                 VALKOR_IRON_COLOSSUS, SOLIS_ZERO -> true;
            default -> false;
        };
    }

    /** Element tint (particles / HUD). */
    public static float[] color(Element e) {
        return switch (e) {
            case KINETIC -> new float[]{0.85f, 0.82f, 0.72f};   // pale impact dust
            case ARC     -> bf.gfx.Ui2D.CYAN;                   // cyan crackle
            case THERMAL -> new float[]{1.0f, 0.45f, 0.15f};    // furnace orange
            case LUMEN   -> bf.gfx.Ui2D.VOLTAGE;                // amber light
        };
    }

    /**
     * Applies one elemental hit to a mob: status layer + signature combos.
     * Call AFTER the raw damage has landed (the combo damage here is on top).
     *
     * @param dmg      the elemental share of the hit (already multiplied out)
     * @param poiseDmg the poise share (pre-combo)
     * @return the combo bonus damage actually applied (for damage numbers)
     */
    public static double applyElementalHit(World w, MobManager mobs, Mob target, Element e, double dmg, double poiseDmg, long frame) {
        if (target == null || target.dead || e == null) return 0;
        double bonus = 0;
        switch (e) {
            case KINETIC -> {
                if (target.shockedTicks > 0) {   // Kinetic on Shocked: poise x2
                    target.addPoise(poiseDmg * 2);
                }
            }
            case ARC -> {
                target.shockedTicks = Math.max(target.shockedTicks, SHOCKED_TICKS);
                if (target.wetTicks > 0 && mobs != null) {   // Arc on Wet: chain to every Wet target in 4 m
                    for (Mob other : mobsInRadius(mobs, target.x, target.y, target.z, ARC_CHAIN_RADIUS)) {
                        if (other == target || other.wetTicks <= 0 || other.dead) continue;
                        other.hurt(dmg * ARC_CHAIN_SHARE, target.x + 0.01, target.z, poiseDmg * ARC_CHAIN_SHARE);
                        other.shockedTicks = Math.max(other.shockedTicks, SHOCKED_TICKS);
                        burst(w, other, Element.ARC);
                    }
                }
                if (isMachine(target)) {     // Machine Overload: hidden bar, 3 s shutdown
                    target.overload += (float) Math.max(1.0, poiseDmg);
                    if (target.overload >= target.maxPoise * OVERLOAD_CAPACITY_SHARE
                            && target.overloadShutdownTicks <= 0) {
                        target.overload = 0;
                        target.overloadShutdownTicks = OVERLOAD_SHUTDOWN_TICKS;
                    }
                }
            }
            case THERMAL -> {
                if (target.wetTicks > 0 && mobs != null) {   // Thermal on Wet: STEAM BURST
                    target.wetTicks = 0;
                    for (Mob other : mobsInRadius(mobs, target.x, target.y, target.z, STEAM_BURST_RADIUS)) {
                        if (other.dead) continue;
                        other.hurt(STEAM_BURST_DAMAGE, target.x + 0.01, target.z, 0);
                        other.staggerTicks = Math.max(other.staggerTicks, STEAM_STAGGER_TICKS);
                        burst(w, other, Element.THERMAL);
                    }
                } else {
                    target.burningTicks = Math.max(target.burningTicks, BURNING_TICKS);
                }
            }
            case LUMEN -> {
                if (target.gloomTagged) {    // Lumen strips Gloomed armor on hit
                    target.armor = 0;
                    target.armorStripped = true;
                    bonus = dmg * 0.5;      // and bites harder into the Gloom
                    target.hurt(bonus, target.x + 0.01, target.z, 0);
                }
                // Lumen is harmless to machines and to the player - by design.
            }
        }
        burst(w, target, e);
        return bonus;
    }

    /** Wet status accessor: mobs standing in water count as Wet. */
    public static void tickStatuses(World w, Mob m) {
        if (m.dead) return;
        // Wet: submerged = permanent wet; after leaving water it dries in 8 s.
        boolean submerged = w.getBlock((int) Math.floor(m.x), (int) Math.floor(m.y + 0.3), (int) Math.floor(m.z)) == Blocks.WATER;
        if (submerged) m.wetTicks = WET_TICKS;
        else if (m.wetTicks > 0) m.wetTicks--;
        // Burning: 5 dmg/s, ticking 0.25 per tick; water douses it.
        if (m.burningTicks > 0) {
            m.burningTicks--;
            if (m.wetTicks > 0) m.burningTicks = 0;   // water extinguishes
            else {
                m.health -= BURNING_DPS / 20f;
                if (m.health <= 0) { m.dead = true; m.alive = false; }
            }
        }
        if (m.shockedTicks > 0) m.shockedTicks--;
        if (m.overloadShutdownTicks > 0) m.overloadShutdownTicks--;
    }

    /** True when a mob cannot act this tick (staggered / shocked / overloaded). */
    public static boolean incapacitated(Mob m) {
        return m.staggerTicks > 0 || m.shockedTicks > 0 || m.overloadShutdownTicks > 0;
    }

    private static List<Mob> mobsInRadius(MobManager mobs, double x, double y, double z, double r) {
        return mobs.mobsInRadius(x, y, z, r);
    }

    /** Particle sugar: the render side injects one hook (Main wires it to
     *  renderer.particles with an element-material block); headless tests run
     *  with no hook and no particles. */
    public interface Fx { void burst(World w, double x, double y, double z, Element e); }
    public static volatile Fx fx;

    private static void burst(World w, Mob m, Element e) {
        Fx f = fx;
        if (f != null) {
            try { f.burst(w, m.x, m.y + 0.8, m.z, e); }
            catch (Throwable ignored) { /* particles are render-side sugar */ }
        }
    }

    private Combat() { }
}
