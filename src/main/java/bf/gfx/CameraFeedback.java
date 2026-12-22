package bf.gfx;

/**
 * STRATA camera feedback stack. Law 7: zero heap allocation per frame.
 * Caller-owned output buffer, xorshift noise on a long field, all state primitive.
 * Engine law B3: hit-stop is PRESENTATION-ONLY. This class integrates on RENDER dt
 * and reports a timeScale the presentation clock may consume; the sim never scales.
 * Amplitude is trauma SQUARED. Nothing lerps to zero: every channel is an
 * exponential relaxation or a critically damped spring.
 * Integration rule (A3 audit): GameState.fx remains the single trauma authority.
 * fx.addTrauma forwards here; this class owns channel math, not ownership.
 *
 * R2-a NOTE (engine round 2, the only deviations from the attached file, none
 * touching channel math): addTrauma is PUBLIC so bf.game.CombatFx can forward
 * into it (the attachment had it private with no other entry point); fovKick()
 * and hitStopMs() are additive read accessors for the observe harness and the
 * battery pins, mirroring the existing trauma() accessor.
 */
public final class CameraFeedback {

    // tunables (FeelSettings exposes these; A3 owns the tuning pass)
    public float masterIntensity       = 1f;
    public float shakeIntensity      = 1f;
    public float rollIntensity         = 1f;
    public float fovKickIntensity      = 1f;
    public float bobIntensity          = 1f;
    public float hitStopScale          = 1f;
    public float photosensitivityClamp = 1f;   // scales ROLL AND FLASH ONLY

    public float traumaDecay    = 1.55f;
    public float maxShakeMetres = 0.16f;
    public float maxRollDeg     = 2.6f;
    public float bobAmplitude   = 0.045f;
    public float bobFrequency   = 1.65f;
    public float landSpringK    = 190f;
    public float landSpringD    = 19f;
    public float strafeTiltDeg  = 1.2f;

    private float trauma, kick, fovKick, roll, tiltX, tiltY;
    private float bobPhase, landDip, landVel, hitStopMs, accelFov, flash;
    private long  seed = 0x2545F4914F6CDD1DL;

    public static final int O_SHAKE_X=0, O_SHAKE_Y=1, O_KICK=2, O_ROLL=3, O_FOV=4,
                            O_TILT_X=5, O_TILT_Y=6, O_TIME_SCALE=7, O_FLASH=8, O_LEN=9;

    private float noise() {
        seed ^= seed << 13; seed ^= seed >>> 7; seed ^= seed << 17;
        return ((seed >>> 40) / 8388608f) - 1f;
    }

    public void addTrauma(float a) { trauma = Math.min(1f, trauma + a * masterIntensity); }

    public void lightHit()   { addTrauma(0.18f); kick += 0.028f; hitStopMs = Math.max(hitStopMs, 34f  * hitStopScale); }
    public void heavyHit()   { addTrauma(0.34f); kick += 0.055f; hitStopMs = Math.max(hitStopMs, 62f  * hitStopScale); }
    /**
     * KING TIDE §1.2 (R26): the FINISHER tier - the 3rd chain hit / charged
     * finisher connect. Trauma 0.55 (KingTide.TRAUMA_FINISHER), the §1.1
     * authored 105 ms hold (scaled by the feel row), a deeper FOV pull and
     * a fuller flash than the parry beat.
     */
    public void finisher()   { addTrauma(bf.combat.KingTide.TRAUMA_FINISHER); kick += 0.070f;
                               fovKick -= 6.0f; hitStopMs = Math.max(hitStopMs, bf.combat.KingTide.HITSTOP_FINISHER_MS * hitStopScale);
                               flash = Math.max(flash, 0.95f); }
    public void parry()      { addTrauma(0.26f); fovKick -= 4.5f; hitStopMs = Math.max(hitStopMs, 88f * hitStopScale); flash = Math.max(flash, 0.85f); }
    public void poiseBreak() { addTrauma(0.62f); fovKick -= 9.0f; hitStopMs = Math.max(hitStopMs, 150f* hitStopScale); flash = Math.max(flash, 1.0f); }
    public void dash()       { addTrauma(0.10f); kick += 0.050f; fovKick += 7.0f; }
    public void airDash()    { addTrauma(0.08f); kick += 0.040f; fovKick += 9.0f; }
    public void waterLunge() { addTrauma(0.07f); kick += 0.035f; fovKick += 5.0f; }
    public void roll(float dir){ roll += dir * 7.5f; addTrauma(0.14f); }
    public void slide(float dir){ landVel += 1.1f; roll += dir * 1.2f; addTrauma(0.06f); }
    public void jump()       { landVel -= 0.9f; addTrauma(0.05f); }
    public void land(float v){ landVel += Math.min(4.5f, v * 0.42f); addTrauma(Math.min(0.28f, v * 0.026f)); }
    public void hurt(float hpFracLost) { addTrauma(0.30f + hpFracLost * 0.45f); roll += (noise() > 0 ? 1f : -1f) * 1.8f; }
    public void hurtFrom(float hpFracLost, float yawDeltaDeg) {
        hurt(hpFracLost);
        kick -= 0.10f;                                   // pushed away from source
        roll += (float) Math.sin(Math.toRadians(yawDeltaDeg)) * 1.8f;
    }
    public void attackSwing(float side) { kick += 0.030f; roll += side * 0.6f; addTrauma(0.04f); }
    public void death()      { addTrauma(0.80f); fovKick -= 14.0f; roll += 6.0f; hitStopMs = Math.max(hitStopMs, 400f * hitStopScale); }

    /**
     * @param dt RENDER delta seconds (never sim delta)
     * @param accel signed horizontal acceleration m/s^2 (drives the early dash read)
     * @param firstPerson halves roll - the largest nausea mitigation
     */
    public void integrate(float dt, float speed, float accel, float strafe,
                          boolean grounded, boolean firstPerson, float[] out) {
        trauma = Math.max(0f, trauma - traumaDecay * dt);
        final float amp = trauma * trauma;
        final float sg  = amp * shakeIntensity * masterIntensity;
        float sx = noise() * sg * maxShakeMetres;
        float sy = noise() * sg * maxShakeMetres;
        float sr = noise() * sg * maxRollDeg * photosensitivityClamp;

        if (grounded && speed > 0.2f) bobPhase += dt * bobFrequency * speed;
        float bob = grounded ? (float) Math.sin(bobPhase) * bobAmplitude
                             * Math.min(1f, speed / 4.3f) * bobIntensity : 0f;

        float a = -landSpringK * landDip - landSpringD * landVel;
        landVel += a * dt; landDip += landVel * dt;
        if (landDip < -0.32f) landDip = -0.32f;
        if (landDip >  0.12f) landDip =  0.12f;

        float accelTarget = Math.max(-4f, Math.min(4f, accel * 0.35f));
        accelFov += (accelTarget - accelFov) * (1f - (float) Math.exp(-dt * 6f));

        final float r9 = (float) Math.exp(-dt * 9f);
        final float r7 = (float) Math.exp(-dt * 7f);
        kick *= r9; fovKick *= r9; roll *= r7;
        flash *= (float) Math.exp(-dt * 11f);

        tiltY += (strafe * strafeTiltDeg - tiltY) * (1f - (float) Math.exp(-dt * 6f));
        tiltX  = tiltX * r9 + sx * 0.35f;

        hitStopMs = Math.max(0f, hitStopMs - dt * 1000f);

        final float rollGain  = (firstPerson ? 0.5f : 1.0f) * rollIntensity;
        final float shakeMul  = firstPerson ? 1.0f : 0.7f;
        final float bobMul    = firstPerson ? 1.0f : 0.4f;

        out[O_SHAKE_X]    = sx * shakeMul;
        out[O_SHAKE_Y]    = (sy + bob * bobMul + landDip) * shakeMul;
        out[O_KICK]       = kick;
        out[O_ROLL]       = (sr + roll) * rollGain * photosensitivityClamp;
        out[O_FOV]        = (fovKick + accelFov) * fovKickIntensity;
        out[O_TILT_X]     = tiltX;
        out[O_TILT_Y]     = tiltY;
        out[O_TIME_SCALE] = hitStopMs > 0f ? 0.06f : 1f;   // presentation only
        out[O_FLASH]      = flash * photosensitivityClamp * 0.25f; // reduce-flash cap
    }

    public boolean inHitStop() { return hitStopMs > 0f; }
    public float trauma()      { return trauma; }
    /** R2 additive observability accessor (observe harness + pins). */
    public float fovKick()    { return fovKick; }
    /** R2 additive observability accessor (observe harness + pins). */
    public float hitStopMs() { return hitStopMs; }

    public void reset() {
        trauma = kick = fovKick = roll = tiltX = tiltY = 0f;
        bobPhase = landDip = landVel = hitStopMs = accelFov = flash = 0f;
        seed = 0x2545F4914F6CDD1DL;
    }
}
