package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * PART 1 (Design Bridge batch 2026-11-29): VALKOR, THE IRON COLOSSUS - the
 * Act II apex (boxmodel "valkor_iron_colossus", 14 bones / 106 cubes; clips
 * idle / stomp_walk / ladle_pour / hook_sweep).
 *
 * A walking foundry: closes to melee and HOOK SWEEPS in a wide cone, or plants
 * and LADLE-POURS molten slag at range (a scalding AOE burst at the target
 * ground). Phase 2 at half health: the pour cadence doubles.
 */
public final class ValkorIronColossus extends BoxmodelMob {

    public static final float RENDER_SCALE = 0.55f;

    /** Attack state machine: 0 close-in / 1 sweep / 2 pour. */
    public int attackState;
    /** Ticks left in the current attack (windup + land). */
    private int attackT;
    /** True on the exact tick the attack lands (one-shot consumer). */
    public boolean attackLanded;

    public ValkorIronColossus(double x, double y, double z, Rng rng) {
        super(Kind.VALKOR_IRON_COLOSSUS, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "valkor_iron_colossus"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    /** G5.2b worldScale: the ~14.0 m anchor-boss proportion (the spec's
     *  monumental target; authored AABB height is 0.55f x 12.0 = 6.6 m,
     *  so the multiplier is the ratio). Scales AABB, hitbox, render + HUD gate. */
    @Override
    public float worldScale() { return 2.1212f; }


    @Override
    public float emisMult() { return attackState > 0 ? 3.2f : 1.4f; }

    /** True once past half health (the pour cadence doubles). */
    public boolean enraged() { return health <= maxHealth * 0.5f; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;

        if (attackT > 0) {
            attackT--;
            if (attackT == 0) attackLanded = true;
        } else if (staggerTicks <= 0 && attackCd <= 0 && playerVulnerable) {   // G2.4: creative never engaged
            if (distSq < 3.2 * 3.2) {          // melee: the hook sweep
                attackState = 1;
                attackT = 12;
                attackCd = enraged() ? 24 : 40;
            } else if (distSq < 12 * 12) {      // ranged: the molten ladle pour
                attackState = 2;
                attackT = 20;
                attackCd = enraged() ? 34 : 60;
            }
            attackLanded = false;
        }

        // movement: close in while not committed to an attack
        if (staggerTicks <= 0 && attackT <= 0 && distSq > 2.4 * 2.4) {
            yaw = (float) Math.atan2(dx, -dz);
            vx += (Math.sin(yaw) * moveSpeed - vx) * 0.12;
            vz += (-Math.cos(yaw) * moveSpeed - vz) * 0.12;
        } else {
            vx *= 0.85;
            vz *= 0.85;
        }

        boolean inLava = w.getBlock((int) Math.floor(x), (int) Math.floor(y + 0.3), (int) Math.floor(z)) == bf.game.Blocks.LAVA;
        if (!inLava) vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        else { vy = Math.max(vy, 0.03); vx *= 0.9; vz *= 0.9; }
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
        if (hs > 0.005) walkAnim += hs * 3.5;
        if (y < -4) dead = true;
        if (dx * dx + dz * dz > 130 * 130) dead = true;
    }

    /** Sweep melee damage (the wide hook arc). */
    public int sweepDamage() { return Math.round(damage); }

    /** Molten pour damage (scalding AOE at the target ground). */
    public int pourDamage() { return Math.round(damage * 0.8f); }

    @Override
    protected String primaryClip() {
        if (attackState == 1 && attackT > 0) return "hook_sweep";
        if (attackState == 2 && attackT > 0) return "ladle_pour";
        if (staggerTicks > 0) return "idle";
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? "stomp_walk" : "idle";
    }

    @Override
    protected float clipSpeed() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 0.9f : 0.3f;
    }
}
