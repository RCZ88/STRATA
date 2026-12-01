package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Phase 7: GLOOM STALKER - the lit-cone-hating shadow predator
 * (boxmodel "gloom_stalker", exported from weld_hound_2-1).
 *
 * Clips (bound from the shipped JSON):
 *  - idle: prowl gait loop (moves with the mob),
 *  - lunge_slash: non-loop lunge when in melee range,
 *  - light_flinch: LIGHT-FLINCH coupling - entering a lit floodlight cone
 *    (or any high-illuminance area from the dynamic light system) triggers
 *    the flinch + a brief stagger/retreat. Gloom stalkers hate the light.
 *
 * Rendered as a posed boxmodel entity (entity-anchored, RENDER_SCALE 1.0:
 * authored 1.0 x 1.6 x 2.1 blocks) with MobRenderer clip blending.
 */
public final class GloomStalker extends BoxmodelMob {

    /** Light level that triggers the flinch (floodlight cone at ~5 blocks). */
    public static final float LIGHT_FLINCH_THRESHOLD = 0.55f;

    /** Live illumination estimate (set by the renderer's dynamic light list). */
    public volatile float illuminated = 0f;
    /** Flinch lockout (ticks) - no re-trigger spam while retreating. */
    private int flinchCd;
    /** Retreat vector while flinching (away from the light). */
    private double retreatX, retreatZ;

    public GloomStalker(double x, double y, double z, Rng rng) {
        super(Kind.GLOOM_STALKER, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "gloom_stalker"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    /** Authored body is 1.0 x 1.6 x 2.1 blocks - fits the stalker silhouette. */
    public static final float RENDER_SCALE = 1.0f;

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();   // Sprint 1: moved to the TOP of the tick so pyaw captures the previous heading
        if (flinchCd > 0) flinchCd--;
        boolean flinching = flinchCd > 0;

        // target the player unless flinching away from the light
        double dx = plX - x, dz = plZ - z;
        if (flinching) {
            // retreat along the stored escape vector + play the flinch
            yaw = (float) Math.atan2(retreatX, -retreatZ);
            vx += (retreatX * 0.9 - vx) * 0.2;
            vz += (retreatZ * 0.9 - vz) * 0.2;
            staggerTicks = 10;          // vulnerable while it shields its eyes
        } else if (playerVulnerable) {   // G2.4: never stalks a creative player
            double distSq = dx * dx + dz * dz;
            if (distSq > 1.8 * 1.8) {
                yaw = (float) Math.atan2(dx, -dz);
                vx += (Math.sin(yaw) * moveSpeed - vx) * 0.25;
                vz += (-Math.cos(yaw) * moveSpeed - vz) * 0.25;
            }
            // lunge when close: burst toward the player
            if (distSq < 2.6 * 2.6 && distSq > 1.1 * 1.1 && attackCd <= 0) {
                vx += Math.sin(yaw) * 0.22;
                vz += -Math.cos(yaw) * 0.22;
            }
        }
        // shared gravity + ground solve (same pattern as Mob.mobTick)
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

    /**
     * Called by the renderer each frame with the live dynamic-light
     * illumination estimate: crossing the threshold arms the flinch +
     * retreat (gameplay coupling between the lighting system and the mob).
     */
    public void updateLightExposure(float illumination, double lightX, double lightZ) {
        illuminated = illumination;
        if (illumination > LIGHT_FLINCH_THRESHOLD && flinchCd <= 0 && staggerTicks <= 0) {
            flinchCd = 60;                       // 3 s retreat window
            staggerTicks = 10;                   // vulnerable while shielding its eyes
            double len = Math.max(0.01, Math.sqrt(x - lightX) * 0 + 1); // direction set below
            retreatX = x - lightX;
            retreatZ = z - lightZ;
            double l2 = Math.sqrt(retreatX * retreatX + retreatZ * retreatZ);
            if (l2 < 0.01) { retreatX = 1; retreatZ = 0; l2 = 1; }
            retreatX /= l2;
            retreatZ /= l2;
        }
    }

    public boolean flinching() { return flinchCd > 0; }

    @Override
    protected String primaryClip() {
        if (flinchCd > 0) return "light_flinch";
        if (attackCd > 0 && attackCd > 18) return "lunge_slash";   // swing window
        return "idle";
    }

    @Override
    protected float clipSpeed() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        if (flinchCd > 0) return 1.6f;            // frantic scramble
        return moving ? 1.2f : 0.35f;
    }
}
