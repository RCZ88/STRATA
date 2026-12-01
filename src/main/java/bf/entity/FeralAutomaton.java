package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Phase 8: FERAL AUTOMATON (boxmodel "feral_automaton", Wave 3 export).
 *
 * A scrapped maintenance unit gone feral - half bulkhead-teal chassis, half
 * welder rig. Ships with the clips:
 *  - idle_twitch: sparking idle loop,
 *  - walk_limp: dragging gait with a bad leg servo,
 *  - arc_jab: non-loop welder-arm strike (the #FF6A1A thermal cubes on
 *    arm_welder_r flash during the jab; #FFB830 voltage cubes always hum).
 *
 * Authored geometry ~0.5 x 1.45 x 0.6 blocks (RENDER_SCALE 1.0). Ambushes
 * from dark machine areas, moderately poise-staggerable.
 */
public final class FeralAutomaton extends BoxmodelMob {

    public static final float RENDER_SCALE = 1.0f;

    public FeralAutomaton(double x, double y, double z, Rng rng) {
        super(Kind.FERAL_AUTOMATON, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "feral_automaton"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    @Override
    public float emisMult() {
        // voltage/thermal emissives pulse with the jab wind-up
        return attackCd > 0 && attackCd > 12 ? 2.4f : 0.9f;
    }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();   // Sprint 1: moved to the TOP of the tick so pyaw captures the previous heading
        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;
        boolean aggro = distSq < 16 * 16;
        if (aggro) {
            if (distSq > 1.4 * 1.4) {
                yaw = (float) Math.atan2(dx, -dz);
                vx += (Math.sin(yaw) * moveSpeed - vx) * 0.25;
                vz += (-Math.cos(yaw) * moveSpeed - vz) * 0.25;
            }
            // arc_jab: a short lunge burst when in reach
            if (distSq < 2.4 * 2.4 && distSq > 1.0 * 1.0 && attackCd <= 0) {
                vx += Math.sin(yaw) * 0.20;
                vz += -Math.cos(yaw) * 0.20;
            }
        } else {
            // idle wander with the limping gait
            if (--wanderCd <= 0) {
                wanderCd = 60 + (int) (Math.random() * 80);
                wanderYaw = Math.random() * Math.PI * 2;
            }
            vx += (Math.sin(wanderYaw) * moveSpeed * 0.4 - vx) * 0.1;
            vz += (-Math.cos(wanderYaw) * moveSpeed * 0.4 - vz) * 0.1;
        }
        vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        bf.phys.Physics.MoveResult r = bf.phys.Physics.move(w, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) vy = 0;
        onGround = r.onGround;
        double hs = Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz));
        if (hs > 0.005) walkAnim += hs * 5.0;
        
        age++;
        alive = !dead;
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
        if (y < -4) dead = true;
    }

    @Override
    protected String primaryClip() {
        if (attackCd > 0 && attackCd > 14) return "arc_jab";
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? "walk_limp" : "idle_twitch";
    }

    @Override
    protected float clipSpeed() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 1.15f : 0.6f;
    }
}
