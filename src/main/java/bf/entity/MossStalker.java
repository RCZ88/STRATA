package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Stage A (Sprint 2A): MOSS STALKER - the ambush forest/ruin stalker
 * (boxmodel "moss_stalker", DesignBridge v5 export v3).
 *
 * Low-profile quadruped that closes distance in a stealth crouch, then
 * LUNGES: the lunge carries poise impact - a landed lunge steals a chunk of
 * the player's poise bar (combat synergy: dodge (Q) sidesteps the charge).
 *
 * Clips bound from the shipped JSON: idle / run / lunge_attack / hit / death.
 * Rendered as a posed entity-anchored boxmodel (feet anchor, local-origin yaw).
 */
public final class MossStalker extends BoxmodelMob {

    /** Ticks between lunges after the stealth approach closes to range. */
    public static final int LUNGE_COOLDOWN = 34;
    /** Range band where the crouch turns into a lunge (blocks). */
    public static final double LUNGE_RANGE = 4.2;

    public static final float RENDER_SCALE = 1.0f;

    private int lungeCd;
    private boolean lunging;

    public MossStalker(double x, double y, double z, Rng rng) {
        super(Kind.MOSS_STALKER, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "moss_stalker"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        if (lungeCd > 0) lungeCd--;
        lunging = lungeCd > LUNGE_COOLDOWN - 8;      // the burst window at the end of cooldown

        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;

        if (staggerTicks <= 0 && playerVulnerable) {   // G2.4: creative never stalked
            // stealth approach: slower than run speed until inside lunge range
            double approach = distSq < LUNGE_RANGE * LUNGE_RANGE ? 0.10 : moveSpeed * 0.62;
            yaw = (float) Math.atan2(dx, -dz);
            vx += (Math.sin(yaw) * approach - vx) * 0.22;
            vz += (-Math.cos(yaw) * approach - vz) * 0.22;
            // LUNGE: burst toward the player once the crouch closes the gap
            if (distSq < LUNGE_RANGE * LUNGE_RANGE && distSq > 1.4 * 1.4 && lungeCd <= 0 && attackCd <= 0) {
                lungeCd = LUNGE_COOLDOWN;
                lunging = true;
                vx += Math.sin(yaw) * 0.42;
                vz += -Math.cos(yaw) * 0.42;
                vy = Math.max(vy, 0.16);
            }
        }

        vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        bf.phys.Physics.MoveResult r = bf.phys.Physics.move(w, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) vy = 0;
        onGround = r.onGround;

        age++;
        alive = !dead;
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
        if (staggerTicks > 0) staggerTicks--;
        double hs = Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz));
        if (hs > 0.005) walkAnim += hs * 5.0;
        if (y < -4) dead = true;
        double despawnR = boss ? 110 : 72;
        if (distSq > despawnR * despawnR) dead = true;
        alive = !dead;
    }

    /** True inside the active lunge burst (extra contact damage + poise steal). */
    public boolean lunging() { return lunging; }

    @Override
    protected String primaryClip() {
        if (hurtFlash > 8) return "hit";
        if (lunging) return "lunge_attack";
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? "run" : "idle";
    }

    @Override
    protected float clipSpeed() {
        if (lunging) return 1.8f;
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 1.2f : 0.35f;
    }
}
