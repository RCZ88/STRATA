package bf.gfx;

/**
 * R27 — BRIEF F: THE CHARACTER "ALIVE" LAYER (named config + pure math).
 *
 * The brief: the third-person body must never read as a frozen mannequin.
 * Four additive procedural channels, all PRESENTATION-ONLY, all stepped on
 * the PRESENTATION clock (PresentClock.poseDt - frozen through a camera
 * hit-stop exactly like the clip pose), all written additively ON TOP of
 * the evaluated clip pose (the clip always wins the silhouette; this layer
 * only breathes on top):
 *
 *   procedural idle   - a two-phase breath (chest pitch + a phase-shifted
 *                       counter-roll) so even a stock still pose reads alive;
 *   head look-at      - the head tracks the CAMERA aim inside the natural
 *                       neck limits (±55° yaw / ±30° pitch, gain-scaled),
 *                       the same clamps BoxmodelMob.applyLookAt pins for mobs;
 *   weight shift      - the chest/hips LEAN into the camera-body yaw error
 *                       and the strafe input (a body that is turning or
 *                       side-stepping visibly carries its weight);
 *   weapon sway       - the hand chain LAGS view rotation through a
 *                       critically damped spring (secondary motion: the
 *                       weapon trails a fast look, then settles).
 *
 * Zero-alloc law: every function returns primitives or writes caller-owned
 * arrays; the Renderer pools its per-bone offset arrays (steady state =
 * zero heap per frame). Determinism: pure functions of (t, inputs) - the
 * battery pins byte-identical two-run behavior.
 */
public final class PlayerFeel {

    private PlayerFeel() {
    }

    // ==========================================================================
    // the procedural idle (breathing)
    // ==========================================================================
    /** breaths per second at rest (0.22 Hz ~= 13/min; combat reads calmer). */
    public static final float BREATH_HZ = 0.22F;
    /** chest pitch amplitude (deg) - the visible ribcage rise. */
    public static final float BREATH_CHEST_PITCH_DEG = 1.10F;
    /** chest roll counter-amplitude (deg), 90-deg phase-shifted (asymmetry). */
    public static final float BREATH_CHEST_ROLL_DEG = 0.35F;

    /** the chest pitch angle of the breath at time t (deg). Pure. */
    public static float breathPitchDeg(float tSec) {
        return (float) Math.sin((double) (2.0F * (float) Math.PI * BREATH_HZ * tSec))
            * BREATH_CHEST_PITCH_DEG;
    }

    /** the phase-shifted chest roll of the breath at time t (deg). Pure. */
    public static float breathRollDeg(float tSec) {
        return (float) Math.sin((double) (2.0F * (float) Math.PI * BREATH_HZ * tSec)
            + (double) ((float) Math.PI / 2.0F)) * BREATH_CHEST_ROLL_DEG;
    }

    // ==========================================================================
    // head look-at (the camera aim, inside the neck limits)
    // ==========================================================================
    public static final float HEAD_YAW_LIMIT_DEG = 55.0F;
    public static final float HEAD_PITCH_LIMIT_DEG = 30.0F;
    /** the fraction of the camera-body yaw error the head leads with. */
    public static final float HEAD_FOLLOW_GAIN = 0.85F;

    /**
     * The additive head offsets (deg) that keep the head tracking the camera
     * aim while the body holds its own facing. Writes caller-owned out[2]:
     * out[0] = pitch deg (positive = look up, the BoxmodelMob.applyLookAt
     * sign law), out[1] = yaw deg.
     *
     * @param yawErrRad the SHORTEST-ARC camera-minus-body yaw error
     * @param camPitch  the live camera pitch (rad, player.pitch band)
     */
    public static void headLookDeg(float yawErrRad, float camPitchRad, float[] out2) {
        float yawDeg = (float) Math.toDegrees((double) yawErrRad) * HEAD_FOLLOW_GAIN;
        if (yawDeg > HEAD_YAW_LIMIT_DEG) {
            yawDeg = HEAD_YAW_LIMIT_DEG;
        } else if (yawDeg < -HEAD_YAW_LIMIT_DEG) {
            yawDeg = -HEAD_YAW_LIMIT_DEG;
        }
        float pitchDeg = (float) Math.toDegrees((double) camPitchRad) * HEAD_FOLLOW_GAIN;
        if (pitchDeg > HEAD_PITCH_LIMIT_DEG) {
            pitchDeg = HEAD_PITCH_LIMIT_DEG;
        } else if (pitchDeg < -HEAD_PITCH_LIMIT_DEG) {
            pitchDeg = -HEAD_PITCH_LIMIT_DEG;
        }
        out2[0] = pitchDeg;
        out2[1] = yawDeg;
    }

    // ==========================================================================
    // weight shift (the carried lean)
    // ==========================================================================
    public static final float WEIGHT_LEAN_MAX_DEG = 6.0F;
    /** lean per degree of camera-body yaw error (the turning carry). */
    public static final float WEIGHT_LEAN_PER_ERR_DEG = 0.10F;
    /** the strafe side-step lean (deg at full strafe). */
    public static final float STRAFE_LEAN_DEG = 2.5F;

    /**
     * The additive chest/hips roll lean (deg): the body carries into its
     * turn (camera-body yaw error) and its side-step (strafe sign: +1 right).
     * Clamped inside ±WEIGHT_LEAN_MAX_DEG.
     */
    public static float weightLeanDeg(float yawErrRad, float strafeSign) {
        float lean = (float) Math.toDegrees((double) yawErrRad) * WEIGHT_LEAN_PER_ERR_DEG
            + strafeSign * STRAFE_LEAN_DEG;
        if (lean > WEIGHT_LEAN_MAX_DEG) {
            lean = WEIGHT_LEAN_MAX_DEG;
        } else if (lean < -WEIGHT_LEAN_MAX_DEG) {
            lean = -WEIGHT_LEAN_MAX_DEG;
        }
        return lean;
    }

    // ==========================================================================
    // weapon sway (secondary motion - the hand chain lags the view)
    // ==========================================================================
    /** the lag amplitude per rad/s of view rotation (deg per rad/s). */
    public static final float SWAY_GAIN_DEG_PER_RAD_S = 0.90F;
    /** the sway spring natural rate (1/s) - critically damped return. */
    public static final float SWAY_SPRING_RATE = 14.0F;
    /** the hard sway clamp (deg) on both axes. */
    public static final float SWAY_MAX_DEG = 4.5F;

    /**
     * One critically damped spring step of the weapon sway. state4 is the
     * caller-owned spring state [yawOff, yawVel, pitchOff, pitchVel] (deg,
     * deg/s); out2 receives the new clamped [yawOff, pitchOff] (deg).
     * The spring TARGET is -gain x view velocity, so the weapon trails a
     * fast look and settles when the view stops (the acc = -k x - 2z x'
     * critically damped law, semi-implicit Euler - stable for dt <= 0.1).
     */
    public static void swayStep(float yawVelRadS, float pitchVelRadS, float dt,
                                float[] state4, float[] out2) {
        float k = SWAY_SPRING_RATE * SWAY_SPRING_RATE;
        float c = 2.0F * SWAY_SPRING_RATE;
        float yawTarget = clampDeg(-yawVelRadS * SWAY_GAIN_DEG_PER_RAD_S, SWAY_MAX_DEG);
        float pitchTarget = clampDeg(-pitchVelRadS * SWAY_GAIN_DEG_PER_RAD_S, SWAY_MAX_DEG);
        if (dt <= 0.0F) {
            out2[0] = clampDeg(state4[0], SWAY_MAX_DEG);
            out2[1] = clampDeg(state4[2], SWAY_MAX_DEG);
            return;
        }
        float yawAcc = -k * (state4[0] - yawTarget) - c * state4[1];
        state4[1] += yawAcc * dt;
        state4[0] += state4[1] * dt;
        float pitchAcc = -k * (state4[2] - pitchTarget) - c * state4[3];
        state4[3] += pitchAcc * dt;
        state4[2] += state4[3] * dt;
        state4[0] = clampDeg(state4[0], SWAY_MAX_DEG);
        state4[2] = clampDeg(state4[2], SWAY_MAX_DEG);
        out2[0] = state4[0];
        out2[1] = state4[2];
    }

    private static float clampDeg(float v, float limit) {
        return v > limit ? limit : (v < -limit ? -limit : v);
    }
}
