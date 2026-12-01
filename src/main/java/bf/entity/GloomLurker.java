package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Stage A (Sprint 2A): GLOOM LURKER - the dark-zone predator
 * (boxmodel "gloom_lurker", DesignBridge v5 export v3).
 *
 * Spawns/hunts preferentially in light level <= 7 (gloom_vein_stone /
 * smolder_slag_vent zones) and FLINCHES - recoil + weakness - when the live
 * illumination at its position exceeds {@link #LIGHT_FLINCH_THRESHOLD} (10):
 * voxel light (block + sky*day) drives the headless path, the renderer's
 * dynamic-light list adds the floodlight-cone coupling (same contract as
 * GloomStalker).
 *
 * Clips bound from the shipped JSON: idle / walk / slash_attack / hit / death.
 */
public final class GloomLurker extends BoxmodelMob {

    /** Illumination level that triggers the flinch/recoil (spec: threshold 10). */
    public static final float LIGHT_FLINCH_THRESHOLD = 10f;
    /** Weaken multiplier while recoiling under light. */
    public static final float WEAKNESS_MULT = 0.55f;

    public static final float RENDER_SCALE = 0.85f;

    /** Live illumination estimate (voxel light + dynamic-light coupling). */
    public volatile float illuminated = 0f;
    private int flinchCd;
    private double retreatX, retreatZ;

    public GloomLurker(double x, double y, double z, Rng rng) {
        super(Kind.GLOOM_LURKER, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "gloom_lurker"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        if (flinchCd > 0) flinchCd--;

        // headless light path: voxel blocklight + day-scaled skylight at the body
        int bx = (int) Math.floor(x), by = (int) Math.floor(y + 0.8), bz = (int) Math.floor(z);
        int blk = w.getBlk(bx, by, bz);
        float skyTerm = (w.getSky(bx, by, bz) / 15f) * (day ? 1f : 0.15f);
        float voxelLight = Math.max(blk, skyTerm * 15f);
        if (voxelLight > LIGHT_FLINCH_THRESHOLD && flinchCd <= 0 && staggerTicks <= 0)
            armFlinch(voxelLight, x + 0.01, z + 0.01);

        double dx = plX - x, dz = plZ - z;
        if (flinchCd > 0) {
            // recoil away from the light source + weakened scramble
            yaw = (float) Math.atan2(retreatX, -retreatZ);
            vx += (retreatX * 0.75 - vx) * 0.2;
            vz += (retreatZ * 0.75 - vz) * 0.2;
            staggerTicks = Math.max(staggerTicks, 8);
        } else if (playerVulnerable) {   // G2.4: creative never hunted
            double distSq = dx * dx + dz * dz;
            if (distSq > 1.9 * 1.9) {
                yaw = (float) Math.atan2(dx, -dz);
                vx += (Math.sin(yaw) * moveSpeed - vx) * 0.25;
                vz += (-Math.cos(yaw) * moveSpeed - vz) * 0.25;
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
        double despawnR = 72;
        if (dx * dx + dz * dz > despawnR * despawnR) dead = true;
        alive = !dead;
    }

    /**
     * Renderer/gameplay coupling: entering a lit floodlight cone arms the
     * flinch + retreat (the dynamic-light path - same contract as GloomStalker).
     */
    public void updateLightExposure(float illumination, double lightX, double lightZ) {
        illuminated = illumination;
        if (illumination + maxVoxelLight() > LIGHT_FLINCH_THRESHOLD
                && flinchCd <= 0 && staggerTicks <= 0)
            armFlinch(illumination, lightX, lightZ);
    }

    private float maxVoxelLight() { return illuminated; }

    private void armFlinch(float level, double lightX, double lightZ) {
        flinchCd = 70;                     // 3.5 s recoil window
        staggerTicks = 12;
        retreatX = x - lightX;
        retreatZ = z - lightZ;
        double l2 = Math.sqrt(retreatX * retreatX + retreatZ * retreatZ);
        if (l2 < 0.01) { retreatX = 1; retreatZ = 0; l2 = 1; }
        retreatX /= l2;
        retreatZ /= l2;
    }

    public boolean flinching() { return flinchCd > 0; }

    /** Attack/poise potency multiplier: weakened while recoiling under light. */
    public float potency() { return flinchCd > 0 ? WEAKNESS_MULT : 1f; }

    @Override
    protected String primaryClip() {
        if (flinchCd > 0 || hurtFlash > 8) return "hit";
        if (attackCd > 16) return "slash_attack";
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? "walk" : "idle";
    }

    @Override
    protected float clipSpeed() {
        if (flinchCd > 0) return 1.6f;
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 1.15f : 0.35f;
    }
}
