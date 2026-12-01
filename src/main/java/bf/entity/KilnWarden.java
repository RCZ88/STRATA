package bf.entity;

import bf.util.Rng;
import bf.world.World;

/**
 * STRATA Stage A (Sprint 2A): KILN WARDEN - the heavy armored industrial
 * guardian (boxmodel "kiln_warden", DesignBridge v5 export v3).
 *
 * High poise threshold, heavy kinetic OVERHEAD SLAM (poise-breaking AOE),
 * and the WEAKPOINT DRUM: the exported model carries a `weakpoint_drum`
 * socket bone at the rear furnace drum. Hitting within
 * {@link #WEAKPOINT_RADIUS} m of the socket's live world-space position
 * applies {@link #WEAKPOINT_MULT} (2.2x) poise AND HP damage.
 *
 * Clips bound from the shipped JSON: idle / walk / shield_bash /
 * overhead_slam / stagger / death.
 */
public final class KilnWarden extends BoxmodelMob {

    /** Weakpoint socket name inside kiln_warden.boxmodel.json. */
    public static final String WEAKPOINT_SOCKET = "weakpoint_drum";
    /** Hit window around the socket world position (m). */
    public static final double WEAKPOINT_RADIUS = 0.65;
    /** Damage multiplier when the weakpoint is struck (Combat.md canon: 2.5x). */
    public static final float WEAKPOINT_MULT = 2.5f;

    /** PHASE 10: VENT STATE - after 3 heavies (or a wet forced vent) the drum
     *  opens for 3 s: the warden stands down and the weakpoint is exposed
     *  without needing the windup (canon "forcedVentOn: [wet, coolant_cut]"). */
    public int heaviesSinceVent;
    public int ventTicks;

    public static final float RENDER_SCALE = 0.9f;

    /** Live world-space weakpoint position (null until a DesignBridge instance resolves it). */
    private volatile double[] weakpointWorld;

    /** Slam windup ticks; the AOE lands when it hits zero. */
    private int slamWindup;

    public KilnWarden(double x, double y, double z, Rng rng) {
        super(Kind.KILN_WARDEN, x, y, z, rng);
    }

    @Override
    public String modelKey() { return "kiln_warden"; }

    @Override
    public float renderScale() { return RENDER_SCALE; }

    /** Furnace-drum thermal emissive breathes with the slam windup. */
    @Override
    public float emisMult() {
        return slamWindup > 0 ? 2.6f : 1.3f;
    }

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        snapshotPose();
        // PHASE 10 BUG FIX: the old top-of-tick decrement DOUBLE-burned the
        // windup (top + fire block), so it expired without ever crossing the
        // fire check - the overhead slam AOE literally never landed in game.
        // The single decrement now lives in the fire block below.
        // PHASE 10: forced vent - standing in water (a cut coolant line is a
        // sluice away) pops the drum open immediately
        if (wetTicks > 0 && ventTicks <= 0 && slamWindup <= 0) ventTicks = 60;
        if (ventTicks > 0) {
            ventTicks--;
            staggerTicks = Math.max(staggerTicks, 2);   // the warden stands down while venting
            vx *= 0.7; vz *= 0.7;
        }
        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;

        if (staggerTicks <= 0 && ventTicks <= 0 && playerVulnerable) {   // G2.4: creative never engaged
            if (distSq > 2.4 * 2.4) {
                yaw = (float) Math.atan2(dx, -dz);
                vx += (Math.sin(yaw) * moveSpeed - vx) * 0.15;
                vz += (-Math.cos(yaw) * moveSpeed - vz) * 0.15;
            } else if (attackCd <= 0) {
                // heavy kinetic slam: long windup, poise-breaking AOE on landing
                attackCd = 34;
                slamWindup = 14;
                slammedThisTick = false;
            }
        }

        boolean inLava = w.getBlock((int) Math.floor(x), (int) Math.floor(y + 0.3), (int) Math.floor(z)) == bf.game.Blocks.LAVA;
        if (!inLava) vy = Math.max(vy - bf.phys.Physics.GRAVITY, -bf.phys.Physics.TERMINAL);
        else { vy = Math.max(vy, 0.03); vx *= 0.88; vz *= 0.88; }

        bf.phys.Physics.MoveResult r = bf.phys.Physics.move(w, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) vy = 0;
        onGround = r.onGround;

        // the slam fires on the exact tick the windup reaches zero (one-shot consumer)
        if (slamWindup > 0) {
            slamWindup--;
            slammedThisTick = slamWindup == 0;
            // PHASE 10: the canon heat gauge - after the 3rd heavy the drum
            // vents open for 3 s (the fight answer: count three, then strike
            // the drum at 2.5x)
            if (slammedThisTick) {
                heaviesSinceVent++;
                if (heaviesSinceVent >= 3) { heaviesSinceVent = 0; ventTicks = 60; }
            }
        } else {
            slammedThisTick = false;
        }

        age++;
        alive = !dead;
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
        if (staggerTicks > 0) staggerTicks--;
        double hs = Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz));
        if (hs > 0.005) walkAnim += hs * 4.0;
        if (y < -4) dead = true;
        if (dx * dx + dz * dz > 110 * 110) dead = true;
        alive = !dead;
    }

    /** True on the exact tick the overhead slam lands (one-shot consumer). */
    public boolean slammedThisTick;

    /** Slam AOE damage (heavy kinetic hit, scales with the damage stat). */
    public int slamDamage() { return Math.round(damage * 1.75f); }

    /**
     * Live world-space weakpoint drum position. Resolves the socket through
     * the bound DesignBridge model + the live blended pose; null when the
     * model is not bound (headless fallback: body center, y+1.4).
     */
    public double[] weakpointWorld(bf.gfx.DesignBridge bridge) {
        if (bridge != null && bridge.model("kiln_warden") != null) {
            double[] p = bridge.socketWorld("kiln_warden", WEAKPOINT_SOCKET,
                    x, y, z, (float) Math.toDegrees(-yaw), livePose, RENDER_SCALE);
            if (p != null) {
                weakpointWorld = p;
                return p;
            }
        }
        return weakpointWorld != null ? weakpointWorld : new double[]{x, y + 1.4, z};
    }

    /**
     * Weakpoint multiplier for a hit at (hx,hy,hz): 2.2 when the strike
     * lands within {@link #WEAKPOINT_RADIUS} of the live drum position,
     * otherwise 1.0 (normal hit).
     */
    public float weakpointMultiplier(bf.gfx.DesignBridge bridge, double hx, double hy, double hz) {
        double[] p = weakpointWorld(bridge);
        double d = Math.sqrt((hx - p[0]) * (hx - p[0])
                + (hy - p[1]) * (hy - p[1])
                + (hz - p[2]) * (hz - p[2]));
        return d <= WEAKPOINT_RADIUS ? WEAKPOINT_MULT : 1.0f;
    }

    @Override
    protected String primaryClip() {
        if (slamWindup > 0) return "overhead_slam";
        if (hurtFlash > 8) return "hit";
        if (staggerTicks > 0) return "stagger";
        if (attackCd > 24) return "shield_bash";
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? "walk" : "idle";
    }

    @Override
    protected float clipSpeed() {
        if (slamWindup > 0) return 1.4f;
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 0.9f : 0.3f;
    }
}
