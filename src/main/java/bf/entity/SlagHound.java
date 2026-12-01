package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Stage A (Sprint 2A): SLAG HOUND - the fast forge/kiln pack predator
 * (boxmodel "slag_hound", DesignBridge v5 export v4).
 *
 * Heat-resistant sprinter with molten emissive accents (dorsal_vents +
 * neck_collar ride the thermal emissive channel). Packs coordinate loosely:
 * each hound speeds up when another hound is already engaged on the player
 * (pack rush). Immune to lava country - it spawns and hunts around
 * forge/kiln structures and near-lava zones.
 *
 * Clips bound from the shipped JSON: idle / run / bite_charge / hit / death.
 */
public final class SlagHound extends BoxmodelMob {

    /** Pack-rush speed bonus while another hound is engaged (sprint multiplier). */
    public static final float PACK_RUSH_MULT = 1.28f;

    public static final float RENDER_SCALE = 1.0f;

    /** Live pack flag (set by MobManager when >= 2 hounds target the player). */
    public boolean packRush;

    public SlagHound(double x, double y, double z, Rng rng) {
        super(Kind.SLAG_HOUND, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "slag_hound"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    /** Molten emissive accents breathe while running (thermal channel). */
    @Override
    public float emisMult() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 2.2f : 1.1f;
    }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;

        if (staggerTicks <= 0 && playerVulnerable) {   // G2.4: creative never hunted
            double spd = moveSpeed * (packRush ? PACK_RUSH_MULT : 1f);
            if (distSq > 1.6 * 1.6) {
                yaw = (float) Math.atan2(dx, -dz);
                vx += (Math.sin(yaw) * spd - vx) * 0.3;
                vz += (-Math.cos(yaw) * spd - vz) * 0.3;
            }
            // bite charge: a short burst when closing in
            if (distSq < 3.2 * 3.2 && distSq > 1.2 * 1.2 && attackCd <= 0) {
                vx += Math.sin(yaw) * 0.18;
                vz += -Math.cos(yaw) * 0.18;
            }
        }

        boolean inLava = w.getBlock((int) Math.floor(x), (int) Math.floor(y + 0.3), (int) Math.floor(z)) == bf.game.Blocks.LAVA;
        if (inLava) {
            vy = Math.max(vy, 0.04);      // heat-resistant: lava buoyancy, no burn
            vx *= 0.86;
            vz *= 0.86;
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
        if (hs > 0.005) walkAnim += hs * 6.5;
        if (y < -4) dead = true;
        double despawnR = 72;
        if (distSq > despawnR * despawnR) dead = true;
        alive = !dead;
    }

    @Override
    protected String primaryClip() {
        if (hurtFlash > 8) return "hit";
        if (attackCd > 16) return "bite_charge";
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? "run" : "idle";
    }

    @Override
    protected float clipSpeed() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 1.5f : 0.4f;
    }
}
