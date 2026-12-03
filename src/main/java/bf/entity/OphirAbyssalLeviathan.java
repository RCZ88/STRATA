package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * PART 1 (Design Bridge batch 2026-11-29): OPHIR, THE ABYSSAL LEVIATHAN - the
 * Act III apex (boxmodel "ophir_abyssal_leviathan", 16 bones / 116 cubes;
 * clips idle / swim / capacitor_surge / jaw_snap).
 *
 * A pressure-depth predator: swims fast (double speed through water), JAW
 * SNAPS when the player is inside the bite cone, and fires CAPACITOR SURGES -
 * a charged dash that briefly arcs through the water column. Out of water it
 * drags itself at a third of its speed (the classic leviathan beaching).
 */
public final class OphirAbyssalLeviathan extends BoxmodelMob {

    public static final float RENDER_SCALE = 0.62f;

    /** 1 = jaw snap coming; 2 = surge dash coming. */
    public int attackState;
    private int attackT;
    /** True on the exact tick the attack lands (one-shot consumer). */
    public boolean attackLanded;

    public OphirAbyssalLeviathan(double x, double y, double z, Rng rng) {
        super(Kind.OPHIR_LEVIATHAN, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "ophir_abyssal_leviathan"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    /** G5.2b worldScale: the ~24.0 m anchor-boss proportion (the spec's
     *  monumental target; authored AABB height is 0.62f x 8.5 = 5.27 m,
     *  so the multiplier is the ratio). Scales AABB, hitbox, render + HUD gate. */
    @Override
    public float worldScale() { return 4.5541f; }


    @Override
    public float emisMult() { return attackState == 2 ? 3.0f : 1.2f; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;

        if (attackT > 0) {
            attackT--;
            if (attackT == 0) attackLanded = true;
        } else if (staggerTicks <= 0 && attackCd <= 0 && playerVulnerable) {   // G2.4: creative never engaged
            if (distSq < 3.0 * 3.0) {          // the bite cone
                attackState = 1;
                attackT = 10;
                attackCd = 30;
            } else if (distSq < 14 * 14) {      // the charged surge dash
                attackState = 2;
                attackT = 16;
                attackCd = 46;
            }
            attackLanded = false;
        }

        boolean inWater = w.getBlock((int) Math.floor(x), (int) Math.floor(y + 0.3), (int) Math.floor(z)) == bf.game.Blocks.WATER;
        double speed = moveSpeed * (inWater ? 2.0 : 0.34);

        if (staggerTicks <= 0 && attackT <= 0) {
            yaw = (float) Math.atan2(dx, -dz);
            if (distSq > 2.2 * 2.2) {
                vx += (Math.sin(yaw) * speed - vx) * 0.18;
                vz += (-Math.cos(yaw) * speed - vz) * 0.18;
            } else {
                vx *= 0.8;
                vz *= 0.8;
            }
        } else if (attackState == 2) {
            // the surge dash: committed lunge toward the target
            yaw = (float) Math.atan2(dx, -dz);
            vx = Math.sin(yaw) * speed * 2.4;
            vz = -Math.cos(yaw) * speed * 2.4;
        } else {
            vx *= 0.86;
            vz *= 0.86;
        }

        if (inWater) {
            // swims toward the target's depth (leviathan trim)
            vy += ((plY - y) * 0.06 - vy) * 0.12;
            vy = Math.clamp(vy, -0.32, 0.32);
        } else {
            vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        }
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
        if (hs > 0.005) walkAnim += hs * 4.5;
        if (y < -4) dead = true;
        if (dx * dx + dz * dz > 130 * 130) dead = true;
    }

    /** Jaw snap damage (the bite cone). */
    public int snapDamage() { return Math.round(damage); }

    /** Surge dash contact damage. */
    public int surgeDamage() { return Math.round(damage * 0.7f); }

    @Override
    protected String primaryClip() {
        if (attackState == 1 && attackT > 0) return "jaw_snap";
        if (attackState == 2 && attackT > 0) return "capacitor_surge";
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? "swim" : "idle";
    }

    @Override
    protected float clipSpeed() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 1.0f : 0.3f;
    }
}
