package bf.entity;

import bf.game.Blocks;
import bf.util.Rng;
import bf.world.World;

/**
 * G5.2b: BRAMBLE SENTINEL - the S1 Anchor Boss of the hydro_substation /
 * spillway basin arena (the moss_stalker rig at monumental scale, ~9 m tall).
 *
 * Anchored tether fight: the sentinel spawns SHIELDED while any of the four
 * floodlight pylons ringing its arena still stands (the ElectricalSystem
 * tethers) - destroy the pylons to drop the invulnerability shield, then the
 * boss takes damage. Tether blocks are re-scanned every 10 ticks.
 *
 * Clips bound from the shipped moss_stalker JSON: idle / run /
 * lunge_attack / hit / death, plus the G5.2a procedural stride fallback and
 * the clamped head look-at from the shared BoxmodelMob animator.
 */
public final class BrambleSentinel extends BoxmodelMob {

    /** Authored rig scale (moss_stalker silhouette ~0.95 m body). */
    public static final float RENDER_SCALE = 1.0f;

    /** G5.2b worldScale: the ~9 m monumental anchor-boss proportion. */
    public static final float WORLD_SCALE = 9.0f / 0.95f;

    /** Tether pylon ring (dx, dz) around the arena center, in blocks (the
     *  hydro pad is 13x13, so the four corners sit at +-5 from center). */
    private static final int[][] TETHER_OFFSETS = {{-5, -5}, {5, -5}, {-5, 5}, {5, 5}};

    /** True while at least one tether pylon still stands (invulnerability). */
    public boolean shielded;
    public int liveTethers;

    private int tetherScanCd;

    public BrambleSentinel(double x, double y, double z, Rng rng) {
        super(Kind.BRAMBLE_SENTINEL, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "moss_stalker"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    @Override
    public float worldScale() { return WORLD_SCALE; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        // ---- G5.2b tether shield: live re-scan of the pylon ring ----
        if (--tetherScanCd <= 0) {
            tetherScanCd = 10;
            liveTethers = 0;
            for (int[] o : TETHER_OFFSETS) {
                int tx = (int) Math.floor(x) + o[0], tz = (int) Math.floor(z) + o[1];
                for (int ty = (int) Math.floor(y) - 2; ty <= (int) Math.floor(y) + 16; ty++) {
                    int id = w.getBlock(tx, ty, tz);
                    if (id == Blocks.FLOODLIGHT_TOWER || id == Blocks.RELAY_PYLON) { liveTethers++; break; }
                }
            }
            shielded = liveTethers > 0;
        }
        // the shared quadruped locomotion (chase + wander + step-up)
        super.mobTick(w, plX, plY, plZ, day);
    }

    @Override
    protected String primaryClip() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.05;
        if (dead) return "death";
        if (hurtFlash > 0) return "hit";
        if (moving) return "run";
        return "idle";
    }

    /** G5.2b: the invulnerability shield - no damage while tethered. */
    @Override
    public void hurt(double dmg, double fromX, double fromZ, double poiseDmg) {
        if (shielded && !dead) {
            hurtFlash = 6;   // flash the shield read-out without taking damage
            return;
        }
        super.hurt(dmg, fromX, fromZ, poiseDmg);
    }
}
