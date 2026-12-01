package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Phase 7: IRON COLOSSUS - the ruin-guard heavy construct
 * (boxmodel "iron_colossus", exported from untitled_model_2ce3_3-1).
 *
 * A towering thermal automaton patrolling ruins: authored 7.1 x 14 x 4.75
 * blocks, rendered at RENDER_SCALE 0.32 (2.3 x 4.5 x 1.5 - the Husk King
 * silhouette class). Clips (bound from the shipped JSON):
 *  - idle: walking patrol loop,
 *  - seismic_slam: non-loop ground slam with a renderer shockwave,
 *  - thermal_overdrive: additive-looking flare when hurt badly,
 *  - stagger_kneel: long stagger (riposte window) after a poise break.
 *
 * The thermal vents/eyes are #FF6A1A emissive cubes - the emisMult drive:
 * 0.5 patrol -> 1.2 slam wind-up -> 2.2 overdrive -> 0.3 staggered.
 */
public final class IronColossus extends BoxmodelMob {

    /** In-phase action ladder. */
    private static final int PATROL = 0, TELEGRAPH = 1, SLAM = 2, RECOVER = 3;

    /** Authored 7.1 x 14 x 4.75 blocks -> gameplay 2.3 x 4.5 x 1.5 silhouette. */
    public static final float RENDER_SCALE = 0.32f;

    /** Increments per slam (shockwave trigger edge, read by the renderer). */
    public long slamSeq;
    public boolean slammedThisTick;
    /** Phase 8: packed home-forge center (blast hall defeat tracking). */
    public long forgeKey = -1;
    /** Phase 8: one-shot kill hook guard. */
    public boolean lootDropped;

    private int actionState = PATROL, actionTimer, slamCd = 120;
    private int overdriveTicks;      // brief flare after taking heavy damage
    private final Rng bossRng;

    public IronColossus(double x, double y, double z, Rng rng) {
        super(Kind.IRON_COLOSSUS, x, y, z, rng);
        bossRng = new Rng(0xC01055E5L ^ Double.hashCode(x) ^ Double.hashCode(z));
    }

    @Override
    public String modelKey() { return "iron_colossus"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        age++;
        alive = !dead;
        snapshotPose();   // Sprint 1: previous-tick pose + yaw for render interpolation
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
        if (staggerTicks > 0) staggerTicks--;
        if (poise < maxPoise) poise = Math.min(maxPoise, poise + 0.2f);
        if (overdriveTicks > 0) overdriveTicks--;
        slammedThisTick = false;

        if (dead) { alive = false; return; }

        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;
        double speed = 0;

        if (staggerTicks > 0) {
            // stagger_kneel: knelt, exposed (1.35x damage taken via hurt())
        } else switch (actionState) {
            case TELEGRAPH -> {
                if (--actionTimer <= 0) {
                    actionState = SLAM;
                    actionTimer = 24;
                    yaw = (float) Math.atan2(dx, -dz);
                }
            }
            case SLAM -> {
                speed = moveSpeed * 2.2;
                if (distSq < 3.5 * 3.5) actionTimer = 0;
                else if (--actionTimer > 0) break;
                // slam: shockwave + structural rattle (Valkor's path)
                if (distSq < 5 * 5) {
                    slammedThisTick = true;
                    slamSeq++;
                }
                actionState = RECOVER;
                actionTimer = 30;
                slamCd = 140 + bossRng.nextInt(60);
            }
            case RECOVER -> {
                if (--actionTimer <= 0) actionState = PATROL;
            }
            default -> {    // PATROL
                if (playerVulnerable && distSq > 2.5 * 2.5) {   // G2.4: creative never engaged
                    yaw = (float) Math.atan2(dx, -dz);
                    speed = moveSpeed;
                }
                if (playerVulnerable && --slamCd <= 0 && distSq < 28 * 28) {
                    actionState = TELEGRAPH;
                    actionTimer = 36;
                }
                if (bossRng.chance(0.006)) speed = 0;   // patrol pauses
            }
        }

        // heavy frame: same movement physics as Valkor (no float)
        double sy = Math.sin(yaw), cy = Math.cos(yaw);
        vx += (sy * speed - vx) * 0.25;
        vz += (-cy * speed - vz) * 0.25;
        vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        if (moving && onGround) {
            int fx = (int) Math.floor(x + Math.signum(vx) * 0.9), fz = (int) Math.floor(z + Math.signum(vz) * 0.9);
            int fy = (int) Math.floor(y);
            if ((w.isSolidAt(fx, fy, fz) || w.isSolidAt(fx, fy + 1, fz)) && !w.isSolidAt(fx, fy + 3, fz))
                vy = bf.phys.Physics.JUMP_V;
        }
        bf.phys.Physics.MoveResult r = bf.phys.Physics.move(w, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) vy = 0;
        onGround = r.onGround;
        double hs = Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz));
        if (hs > 0.005) walkAnim += hs * 5.0;
        if (y < -4) dead = true;
        alive = !dead;
    }

    /** Heavy hits push the colossus into a brief overdrive flare. */
    @Override
    public void hurt(double dmg, double fromX, double fromZ, double poiseDmg) {
        if (dmg > 6) overdriveTicks = 80;
        if (staggerTicks > 0) dmg *= 1.35;      // stagger_kneel: exposed core
        super.hurt(dmg, fromX, fromZ, poiseDmg);
    }

    @Override
    public int tryAttack(double plX, double plY, double plZ) {
        if (staggerTicks > 0) return 0;
        return super.tryAttack(plX, plY, plZ);
    }

    @Override
    public float emisMult() {
        if (staggerTicks > 0) return 0.3f;
        if (overdriveTicks > 0) return 2.2f;
        if (actionState == TELEGRAPH) return 1.2f;
        return 0.5f;
    }

    @Override
    protected String primaryClip() {
        if (staggerTicks > 0) return "stagger_kneel";
        if (actionState == TELEGRAPH || actionState == SLAM) return "seismic_slam";
        if (overdriveTicks > 0) return "thermal_overdrive";
        return "idle";
    }

    @Override
    protected float clipSpeed() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        if (actionState == SLAM) return 1.8f;
        return moving ? 1f : 0.25f;
    }
}
