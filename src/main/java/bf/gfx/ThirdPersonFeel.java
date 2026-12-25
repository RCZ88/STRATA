package bf.gfx;

/**
 * R27 — BRIEF E: THE THIRD-PERSON FEEL CONTRACT (named config + pure math).
 *
 * The engine law stays untouched: the 20 TPS sim NEVER reads this class.
 * Everything here is PRESENTATION-ONLY state math for the third-person
 * camera slice the camera brief calls for:
 *
 *   free orbit        - RMB-hold decouples the camera from player.yaw by a
 *                       render-side orbit offset that re-centers (exp decay)
 *                       on release, so the view swings back behind the player
 *                       without turning the player;
 *   camera-relative
 *   movement + body
 *   autonomy         - WASD stays player.yaw-relative (the camera yaw), but
 *                       the BODY now faces its own velocity (or the camera
 *                       while attacking/blocking) instead of snapping to the
 *                       camera yaw - the character walks where it is going
 *                       while the player looks around it;
 *   spring-arm
 *   collision        - the swept-sphere boom probes THREE parallel rays
 *                       (center + two lateral whiskers) so the 0.28 m camera
 *                       sphere cannot clip a wall it slides past sideways;
 *   wheel zoom        - the scroll wheel owns the boom distance in third
 *                       person (hotbar keeps its 1..9 keys).
 *
 * Every numeric value is a STARTING VALUE pinned by the battery
 * (bf.debug.R27Checks); tuning ranges are recorded in
 * docs/KING_TIDE_TUNING.md. Zero-alloc law: all functions return primitives
 * or write caller-owned arrays - nothing here allocates.
 */
public final class ThirdPersonFeel {

    private ThirdPersonFeel() {
    }

    // ==========================================================================
    // free orbit (RMB hold) - the render-only yaw/pitch offset
    // ==========================================================================
    /** exp decay rate (1/s) of the orbit offset after release (re-center). */
    public static final float ORBIT_RECENTER_RATE = 4.5F;
    /** the orbit pitch offset clamps inside the same band as player.pitch. */
    public static final float ORBIT_PITCH_CLAMP = 1.55F;

    /** exp recenter toward 0 - NEVER overshoots, keeps the offset's sign. */
    public static float orbitRecenter(float offset, float dt) {
        if (offset == 0.0F || dt <= 0.0F) {
            return offset;
        }
        float decayed = offset * (float) Math.exp((double) (-ORBIT_RECENTER_RATE * dt));
        // a decaying exponential never crosses zero - the sign flip guard
        // below is pure float hygiene for absurdly small residuals.
        return (offset > 0.0F) == (decayed > 0.0F) ? decayed : 0.0F;
    }

    // ==========================================================================
    // wheel zoom - the boom distance law
    // ==========================================================================
    /** zoom step per wheel notch (m). */
    public static final float ZOOM_STEP_M = 0.4F;
    /** hard boom floor (m) - R28 W5: 1.6 -> 3.0 so wheel zoom matches the
     *  tpDistance row's min (the old 1.6 let the wheel undercut the row). */
    public static final float ZOOM_MIN_M = 3.0F;
    /** hard boom ceiling (m) - R28 W5: 6.5 -> 8.0 (the row's max). */
    public static final float ZOOM_MAX_M = 8.0F;
    /** the spring-arm's own minimum (m) - the near-clip safety floor.
     *  R28 W5: 0.5 -> 1.2: 0.5 m from the EYE anchor sits inside the
     *  character's head/shoulder volume; 1.2 m keeps the 0.28 m camera
     *  sphere + 0.06 near plane outside it, so the camera can never clip
     *  into the player at close range. */
    public static final float ARM_MIN_M = 1.2F;
    /** combat zoom multiplier (boom * this while in an owned attack state). */
    public static final float COMBAT_ZOOM_MULT = 0.75F;

    /** the absolute clamp law: base + delta stays inside [ZOOM_MIN_M, ZOOM_MAX_M]. */
    public static float zoomClampMeters(float distanceM) {
        return Math.max(ZOOM_MIN_M, Math.min(ZOOM_MAX_M, distanceM));
    }

    /** wheel step: applies `steps` notches to the current delta and returns
     *  the new CLAMPED delta (so base + delta is always inside the law). */
    public static float zoomDeltaAfter(float baseM, float curDeltaM, int steps) {
        if (steps == 0) {
            return curDeltaM;
        }
        float target = zoomClampMeters(baseM + curDeltaM + (float) steps * ZOOM_STEP_M);
        return target - baseM;
    }

    // ==========================================================================
    // spring arm - the whisker probes
    // ==========================================================================
    /** lateral offset (m) of the two whisker probes from the boom axis. */
    public static final float WHISKER_LATERAL_M = 0.14F;
    /** boom easing rates (1/s): retract fast (never clip), extend slow. */
    public static final float BOOM_RETRACT_RATE = 28.0F;
    public static final float BOOM_EXTEND_RATE = 12.0F;

    /** the camera's ground right axis for a yaw (engine convention:
     *  forward = (sin(yaw), -cos(yaw)) -> right = (cos(yaw), sin(yaw))).
     *  Writes caller-owned out[2] = {rightX, rightZ}. Zero alloc. */
    public static void cameraRightXZ(float yawRad, float[] out2) {
        out2[0] = (float) Math.cos((double) yawRad);
        out2[1] = (float) Math.sin((double) yawRad);
    }

    // ==========================================================================
    // body-yaw autonomy - the body faces its velocity, not the camera
    // ==========================================================================
    /** exp turn rate (1/s) of the body toward its facing target. */
    public static final float BODY_YAW_RATE = 10.0F;
    /** |delta| above this (deg) snaps in ONE frame (a turn-in-place, not a spin). */
    public static final float BODY_YAW_SNAP_DEG = 120.0F;
    /** horizontal speed (m/s) above which the body re-faces its velocity. */
    public static final float BODY_YAW_MOVE_ANCHOR_MS = 1.2F;

    /** shortest-arc wrap to [-PI, PI]. */
    public static float wrapPi(float a) {
        while (a > (float) Math.PI) {
            a -= (float) (2.0 * Math.PI);
        }
        while (a < -(float) Math.PI) {
            a += (float) (2.0 * Math.PI);
        }
        return a;
    }

    /** the engine yaw of a velocity vector (blocks/tick or m/s - only the
     *  RATIO matters): forward at yaw y is (sin y, -cos y), so the heading
     *  of (vx, vz) is atan2(vx, -vz). */
    public static float velocityHeadingYaw(double vx, double vz) {
        return (float) Math.atan2(vx, -vz);
    }

    /**
     * One render-frame step of the body facing (presentation-only).
     *
     * Target priority (the camera brief's "camera-relative movement with an
     * alive body"): while attacking/blocking the body anchors to the CAMERA
     * yaw (attacks must visually fire where the player aims); while moving
     * faster than BODY_YAW_MOVE_ANCHOR_MS it faces its VELOCITY; while slow
     * it HOLDS its last facing (no idle spin from camera orbiting).
     * Easing is exponential on the SHORTEST ARC; a delta above
     * BODY_YAW_SNAP_DEG lands in one frame.
     *
     * @param vx/vz  the player's live velocity (blocks/tick, like Entity.vx)
     */
    public static float bodyYawStep(float curYaw, boolean combatAnchor,
                                    boolean blocking, double vx, double vz,
                                    float camYaw, float dt) {
        if (combatAnchor || blocking) {
            // face where the player aims (camera yaw) - readable attack arcs
        } else {
            double speedMs = Math.sqrt(vx * vx + vz * vz) * 20.0;
            if (speedMs <= (double) BODY_YAW_MOVE_ANCHOR_MS) {
                return curYaw;   // idle/slow: hold the facing
            }
        }
        float target = combatAnchor || blocking ? camYaw : velocityHeadingYaw(vx, vz);
        float delta = wrapPi(target - curYaw);
        if (Math.abs(Math.toDegrees((double) delta)) >= (double) BODY_YAW_SNAP_DEG) {
            return wrapPi(curYaw + delta);   // snap turn-in-place
        }
        if (dt <= 0.0F) {
            return curYaw;
        }
        float a = 1.0F - (float) Math.exp((double) (-BODY_YAW_RATE * dt));
        return wrapPi(curYaw + delta * a);
    }
}
