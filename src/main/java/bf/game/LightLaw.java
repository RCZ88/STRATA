package bf.game;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.world.World;

/**
 * STRATA Stage D1: THE LIGHT LAW - "Fire lets you see. Current keeps you
 * safe. Every watt you draw is borrowed from the dark."
 *
 * The v5.2 second threshold (docs/STRATA_V5_2_CONTRACT.md §3.1):
 * <b>powered light >= 12 OR an active {@code field_tether_stake} aura strips
 * armor and applies periodic burn damage to Gloom-tagged entities.</b>
 * Placing a floodlight mid-fight is an attack, not a toggle.
 *
 * The first threshold lives in the world's light BFS: unpowered player lights
 * are authored {@code <= 7} in blocks.json (torch / lantern / wall_sconce /
 * ceiling_lamp) and provide visibility ONLY - they never suppress
 * {@code gloom_lurker} spawns (spawn rule: voxel light <= 7 in unreclaimed
 * country). Grid-fed lamps (floodlight_tower 15 / arc_brazier 13) are gated
 * by {@code ElectricalSystem} - full 12-15 while energized, 0 while dark -
 * through {@link World#emission}. Structure emitters (IDs 153-163) are
 * unchanged by decree.
 */
public final class LightLaw {

    /** The second threshold: voxel blocklight at/above this strips + burns. */
    public static final int BURN_LIGHT_THRESHOLD = 12;

    /** Radius of a powered field_tether_stake's protective aura (blocks). */
    public static final double STAKE_AURA_RADIUS = 8.0;

    /** Periodic burn damage applied to Gloom-tagged entities in a burn zone. */
    public static final float BURN_DAMAGE = 1.0f;
    /** Ticks between burn ticks (20 TPS -> one burn hit per second). */
    public static final int BURN_PERIOD_TICKS = 20;

    /** Gloom-shroud armor granted to the dark-zone predators. */
    public static final float LURKER_SHROUD = 3.0f;
    public static final float STALKER_SHROUD = 2.0f;

    private LightLaw() { }

    /** True when the position sits in a burn zone: powered voxel light
     * {@code >= 12} at the body cell, or inside an active tether-stake aura
     * (any powered {@code field_tether_stake} cell within the aura radius). */
    public static boolean burnZone(World w, double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y + 0.8), bz = (int) Math.floor(z);
        if (w.getBlk(bx, by, bz) >= BURN_LIGHT_THRESHOLD) return true;
        return stakeAura(w, x, y, z);
    }

    /** True when a POWERED field_tether_stake cell covers this position. */
    public static boolean stakeAura(World w, double x, double y, double z) {
        if (w.electrical == null) return false;
        for (int[] c : w.electrical.knownCells.values()) {
            if (w.getBlock(c[0], c[1], c[2]) != Blocks.FIELD_TETHER_STAKE) continue;
            if (!w.electrical.isCellEnergized(c[0], c[1], c[2])) continue;   // dark stake: no aura
            double dx = c[0] + 0.5 - x, dy = c[1] + 1.5 - y, dz = c[2] + 0.5 - z;
            if (dx * dx + dy * dy + dz * dz <= STAKE_AURA_RADIUS * STAKE_AURA_RADIUS) return true;
        }
        return false;
    }

    /** The per-tick Gloom burn pass (called from {@link MobManager#update}
     *  after every mobTick): strips Gloom-shroud armor and applies periodic
     *  burn damage while the entity stands in a burn zone. The shroud never
     *  grows back; leaving the light is the only cure. */
    public static void applyGloomBurn(World w, Mob m) {
        if (m.dead || !m.gloomTagged) return;
        if (!burnZone(w, m.x, m.y, m.z)) return;
        if (!m.armorStripped) {
            m.armor = 0;             // powered light >= 12 strips the shroud
            m.armorStripped = true;
        }
        if (--m.gloomBurnCd > 0) return;
        m.gloomBurnCd = BURN_PERIOD_TICKS;
        m.hurt(BURN_DAMAGE, m.x + 0.01, m.z, 0);
        m.hurtFlash = 8;
    }

    /** Boot-time tagging: the Gloom family carries Gloom-shroud armor. */
    public static void tag(Mob m) {
        m.gloomTagged = true;
        m.armor = m.kind == Mob.Kind.GLOOM_LURKER ? LURKER_SHROUD : STALKER_SHROUD;
    }
}
