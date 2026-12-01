package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Phase 8: STUDIO CRITTER (boxmodel "untitled_45a1", Wave 3 export).
 *
 * Small two-bone ambient critter (body + head, ~0.9 blocks tall, grays
 * #9AA0AC / #C8CCD4) shipped without any clips - it renders in the neutral
 * rest pose and bobs on the shared walk cycle. Passive: flees the player when
 * approached, never attacks. Gives the biomes small ambient life.
 */
public final class Critter45a1 extends BoxmodelMob {

    public static final float RENDER_SCALE = 1.0f;

    public Critter45a1(double x, double y, double z, Rng rng) {
        super(Kind.CRITTER_45A1, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "untitled_45a1"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();   // Sprint 1: moved to the TOP of the tick so pyaw captures the previous heading
        double dx = x - plX, dz = z - plZ;
        double distSq = dx * dx + dz * dz;
        if (distSq < 6 * 6) {
            // flee the player
            double l = Math.max(0.01, Math.sqrt(distSq));
            yaw = (float) Math.atan2(dx, -dz);
            vx += (dx / l * moveSpeed - vx) * 0.2;
            vz += (dz / l * moveSpeed - vz) * 0.2;
        } else if (--wanderCd <= 0) {
            wanderCd = 80 + (int) (Math.random() * 120);
            wanderYaw = Math.random() * Math.PI * 2;
        } else {
            vx += (Math.sin(wanderYaw) * moveSpeed * 0.35 - vx) * 0.08;
            vz += (-Math.cos(wanderYaw) * moveSpeed * 0.35 - vz) * 0.08;
        }
        vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        bf.phys.Physics.MoveResult r = bf.phys.Physics.move(w, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) vy = 0;
        onGround = r.onGround;
        double hs = Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz));
        if (hs > 0.005) walkAnim += hs * 6.0;
        
        age++;
        alive = !dead;
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
        if (y < -4) dead = true;
    }

    @Override
    protected String primaryClip() { return ""; }

    @Override
    protected float clipSpeed() { return 0f; }
}
