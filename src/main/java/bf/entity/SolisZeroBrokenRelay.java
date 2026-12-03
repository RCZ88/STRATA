package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * PART 1 (Design Bridge batch 2026-11-29): SOLIS ZERO, THE BROKEN RELAY - the
 * Act IV apex (boxmodel "solis_zero_broken_relay", 17 bones / 95 cubes; clips
 * idle / sun_split / overload).
 *
 * A shattered heliostat mind: it anchors at distance and SUN-SPLITS - a
 * split-beam burn line through the player position - and OVERLOADS in an
 * arcing burst when pressed in melee. The brighter the sky, the faster it
 * cycles (the Light Law's bite: day is its ally, night its weakness).
 */
public final class SolisZeroBrokenRelay extends BoxmodelMob {

    public static final float RENDER_SCALE = 0.6f;

    /** 1 = sun split coming; 2 = overload burst coming. */
    public int attackState;
    private int attackT;
    /** True on the exact tick the attack lands (one-shot consumer). */
    public boolean attackLanded;

    public SolisZeroBrokenRelay(double x, double y, double z, Rng rng) {
        super(Kind.SOLIS_ZERO, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "solis_zero_broken_relay"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    /** G5.2b worldScale: the ~6.5 m anchor-boss proportion (the spec's
     *  monumental target; authored AABB height is 0.6f x 10.0 = 6.0 m,
     *  so the multiplier is the ratio). Scales AABB, hitbox, render + HUD gate. */
    @Override
    public float worldScale() { return 1.0833f; }


    @Override
    public float emisMult() { return attackState > 0 ? 4.0f : 1.1f; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;
        // The Light Law coupling: daylight sky charges the relay's cycles.
        int sky = w.getSky((int) Math.floor(x), (int) Math.floor(y + 1.5), (int) Math.floor(z));
        int cycleBase = day && sky >= 12 ? 38 : 62;

        if (attackT > 0) {
            attackT--;
            if (attackT == 0) attackLanded = true;
        } else if (staggerTicks <= 0 && attackCd <= 0 && playerVulnerable) {   // G2.4: creative never engaged
            if (distSq < 2.6 * 2.6) {          // pressed in melee: the overload burst
                attackState = 2;
                attackT = 8;
                attackCd = cycleBase - 12;
            } else if (distSq < 16 * 16) {      // at range: the sun split
                attackState = 1;
                attackT = 18;
                attackCd = cycleBase;
            }
            attackLanded = false;
        }

        // it hovers a stable distance off the player, drifting to keep LOS
        if (staggerTicks <= 0 && attackT <= 0) {
            yaw = (float) Math.atan2(dx, -dz);
            double want = 7.5;
            double dist = Math.sqrt(distSq);
            double dir = dist > want + 1.5 ? 1 : dist < want - 1.5 ? -1 : 0;
            if (dir != 0) {
                vx += (Math.sin(yaw) * moveSpeed * dir - vx) * 0.14;
                vz += (-Math.cos(yaw) * moveSpeed * dir - vz) * 0.14;
            } else {
                // strafing drift
                vx += (Math.cos(yaw) * moveSpeed * 0.4 - vx) * 0.06;
                vz += (Math.sin(yaw) * moveSpeed * 0.4 - vz) * 0.06;
            }
        } else {
            vx *= 0.88;
            vz *= 0.88;
        }
        // broken relay: a slow hover instead of gravity
        vy += ((plY + 1.5 - y) * 0.05 - vy) * 0.10;
        vy = Math.clamp(vy, -0.24, 0.24);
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
        if (hs > 0.005) walkAnim += hs * 3.0;
        if (y < -4) dead = true;
        if (dx * dx + dz * dz > 130 * 130) dead = true;
    }

    /** Sun-split beam damage (the burn line). */
    public int splitDamage() { return Math.round(damage); }

    /** Overload burst damage (the point-blank arc). */
    public int overloadDamage() { return Math.round(damage * 1.4f); }

    @Override
    protected String primaryClip() {
        if (attackState == 1 && attackT > 0) return "sun_split";
        if (attackState == 2 && attackT > 0) return "overload";
        return "idle";
    }

    @Override
    protected float clipSpeed() {
        return attackState > 0 ? 1.1f : 0.25f;
    }
}
