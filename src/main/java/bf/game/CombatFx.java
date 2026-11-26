package bf.game;

import java.util.function.DoubleSupplier;

import static org.lwjgl.glfw.GLFW.glfwGetTime;

/**
 * STRATA Phase 2A: decaying sensory-combat state that drives post.frag
 * through the GameplayStateUBO (u_combatFeedback = damage, stun, blind,
 * damageAngle + u_gloomDensity) and the camera (recoil kick / stun sway).
 *
 * All intensities live in 0..1 and decay exponentially; the 120 ms chromatic
 * aberration pulse rides on top of the damage value. Gloom is NOT decayed
 * here - the renderer feeds it from the player's local light each frame.
 */
public final class CombatFx {
    public float damage;          // crimson vignette + pulse
    public float damageAngle;     // world-space attack direction (atan2, radians)
    public float stun;            // radial blur + desaturation + camera sway
    public float blind;           // HDR exposure spike (or dark-out when toggled)
    public float gloom;           // smoothed 0..1 (render thread feeds target)
    public float recoilPitch;     // damped spring camera kick
    public float swayYaw, swayPitch;

    private double damageHitAt = -10;   // seconds, for the 120 ms pulse
    private double stunHitAt = -10;
    private double blindAt = -10;
    private DoubleSupplier clock = () -> glfwGetTime();

    public void setClock(DoubleSupplier seconds) { clock = seconds; }

    /** The player was just hit from (srcX, srcZ): feeds vignette direction + kick. */
    public void onDamaged(double srcX, double srcZ, double px, double pz) {
        float add = Math.min(0.9f, damage + 0.42f);
        damage = add;
        damageAngle = (float) Math.atan2(srcX - px, -(srcZ - pz));
        recoilPitch += 0.035f + 0.02f * damage;
        if (recoilPitch > 0.09f) recoilPitch = 0.09f;
        damageHitAt = clock.getAsDouble();
    }

    /** Poise break / heavy stagger. */
    public void applyStun(float intensity) {
        stun = Math.min(1f, stun + intensity);
        stunHitAt = clock.getAsDouble();
    }

    /** HDR flash exposure (bright) - e.g. cinder bursts, /fx blind. */
    public void applyBlind(float intensity) {
        blind = Math.min(1f, blind + intensity);
        blindAt = clock.getAsDouble();
    }

    /** Advances all decays + camera springs. dt in seconds (clamped inside). */
    public void update(float dt) {
        float k = (float) Math.exp(-dt / 0.45f);          // ~450 ms half-life
        damage *= k;
        stun *= (float) Math.exp(-dt / 1.1f);
        blind *= (float) Math.exp(-dt / 0.8f);
        // recoil: spring back to zero
        recoilPitch += (0 - recoilPitch) * Math.min(1f, dt * 9f);
        // stun sway: decaying oscillation while staggered
        double now = clock.getAsDouble();
        float swayAmp = stun * (float) Math.exp(-Math.max(0, now - stunHitAt) * 2.2);
        swayYaw = (float) Math.sin(now * 14.0) * 0.012f * swayAmp;
        swayPitch = (float) Math.cos(now * 11.0) * 0.010f * swayAmp;
        if (damage < 0.003f) damage = 0;
        if (stun < 0.003f) stun = 0;
        if (blind < 0.003f) blind = 0;
    }

    /** 1 -> 0 over ~120 ms after the last hit (chromatic aberration pulse). */
    public float aberrPulse() {
        double t = clock.getAsDouble() - damageHitAt;
        if (t < 0 || t > 0.120) return 0;
        return damage * (1.0f - (float) (t / 0.120));
    }

    /** Seconds since the last blind flash (for the eye-adaptation curve). */
    public double blindAge() { return clock.getAsDouble() - blindAt; }
}
