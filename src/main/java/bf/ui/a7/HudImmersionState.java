package bf.ui.a7;

import bf.water.WaterPhysics;

/**
 * Strictly event-driven immersion & directional-damage state (zero ambient loops, Law 7).
 * - Surface crossing ripple + single-owner audio-duck handoff (default owner = A2).
 * - Breath fog & exhalation bubbles tied directly to authoritative o2DrainPerSec.
 * - Lens droplets decay over exactly 600 ms after surfacing.
 * - Low-HP heartbeat vignette active only below LOW_HP_THRESHOLD.
 * - Directional damage arcs decay over exactly 400 ms; NEVER suppressed by reduceMotion.
 */
public final class HudImmersionState {

    // Prompt / canon fixed durations
    public static final float DAMAGE_ARC_DURATION_MS = 400.0f;
    public static final float LENS_DROPLET_DURATION_MS = 600.0f;

    // Non-canon tunable defaults
    public static final float SURFACE_RIPPLE_DURATION_MS = 450.0f;
    public static final float SURFACE_DUCK_DURATION_MS = 500.0f;
    public static final float SURFACE_DUCK_AMOUNT_01 = 0.55f;
    public static final float LOW_HP_THRESHOLD_01 = 0.30f;
    public static final float BASE_BREATH_HZ = 0.33f;          // at 2.0/s drain
    public static final float BASE_BUBBLE_INTERVAL_MS = 1800.0f; // at 2.0/s drain
    public static final float DAMAGE_MIN_INTENSITY_FLOOR = 0.25f;

    // Single-owner audio-duck coordination with A2
    public static final int AUDIO_DUCK_OWNER_A2 = 0; // default: A7 signals, A2 executes
    public static final int AUDIO_DUCK_OWNER_A7 = 1; // fallback if A2 absent

    public static final int MAX_DAMAGE_ARCS = 16;
    private static final int PENDING_DMG_SIZE = 16;
    private static final int PENDING_DMG_MASK = PENDING_DMG_SIZE - 1;
    public static final int MAX_BUBBLES = 16;
    public static final int DROPLET_COUNT = 10;

    // Static deterministic lens droplet layout (zero RNG, Law 7)
    public static final float[] DROPLET_X  = { 0.14f, 0.24f, 0.36f, 0.48f, 0.62f, 0.74f, 0.86f, 0.19f, 0.79f, 0.53f };
    public static final float[] DROPLET_Y  = { 0.18f, 0.62f, 0.24f, 0.78f, 0.20f, 0.68f, 0.28f, 0.82f, 0.42f, 0.14f };
    public static final float[] DROPLET_RX = { 0.012f, 0.016f, 0.010f, 0.014f, 0.011f, 0.015f, 0.013f, 0.012f, 0.011f, 0.009f };
    public static final float[] DROPLET_RY = { 0.018f, 0.024f, 0.015f, 0.022f, 0.017f, 0.023f, 0.020f, 0.019f, 0.017f, 0.014f };

    // Pending damage ring (sim pushes hits; frame update drains)
    private final double[] pSrcX = new double[PENDING_DMG_SIZE];
    private final double[] pSrcZ = new double[PENDING_DMG_SIZE];
    private final double[] pVicX = new double[PENDING_DMG_SIZE];
    private final double[] pVicZ = new double[PENDING_DMG_SIZE];
    private final float[] pDmgLost = new float[PENDING_DMG_SIZE];
    private final float[] pMaxHp = new float[PENDING_DMG_SIZE];
    private volatile int pWriteIdx;
    private int pReadIdx;
    public int droppedDamageEvents;

    // Active decaying directional damage arcs (400 ms)
    public final double[] damageSrcX = new double[MAX_DAMAGE_ARCS];
    public final double[] damageSrcZ = new double[MAX_DAMAGE_ARCS];
    public final double[] damageVicX = new double[MAX_DAMAGE_ARCS];
    public final double[] damageVicZ = new double[MAX_DAMAGE_ARCS];
    public final float[] damageRemainingMs = new float[MAX_DAMAGE_ARCS];
    public final float[] damageIntensity01 = new float[MAX_DAMAGE_ARCS];
    public int damageCount;

    // Active exhalation bubble events emitted this frame (zero-alloc ring)
    public final float[] bubbleX = new float[MAX_BUBBLES];
    public final float[] bubbleY = new float[MAX_BUBBLES];
    public final float[] bubbleSize = new float[MAX_BUBBLES];
    public int bubbleEmitCount;
    private int bubbleSeedIdx;
    private float bubbleCooldownMs;

    // Edge-detection & finite decay states
    private boolean prevInitialized;
    private boolean prevHeadSubmerged;

    public float rippleRemainingMs;
    public float rippleAlpha01;
    public float rippleRadiusNorm;

    public float dropletsRemainingMs;
    public float dropletAlpha01;

    private float breathPhase01;
    public float breathFogAlpha01;

    private float heartbeatPhase01;
    public float heartbeatAlpha01;

    // One-owner audio duck request for A2 coordination
    public int audioDuckOwner = AUDIO_DUCK_OWNER_A2;
    private boolean pendingAudioDuckEvent;
    private float pendingAudioDuckAmount01;
    private float pendingAudioDuckDurationMs;

    /** Called by sim/combat lane when damage lands. Zero heap allocation. */
    public void recordDamageHit(
            double srcX, double srcZ,
            double victimX, double victimZ,
            float damageLost, float maxHp) {
        if (damageLost <= 0.0f || maxHp <= 0.0f || !Float.isFinite(damageLost) || !Float.isFinite(maxHp)) {
            return;
        }
        double dx = srcX - victimX;
        double dz = srcZ - victimZ;
        if (dx * dx + dz * dz < 1e-6) {
            return; // no meaningful compass direction (e.g. self/suffocation)
        }
        int w = pWriteIdx;
        if (w - pReadIdx >= PENDING_DMG_SIZE) {
            pReadIdx++;
            droppedDamageEvents++;
        }
        int slot = w & PENDING_DMG_MASK;
        pSrcX[slot] = srcX;
        pSrcZ[slot] = srcZ;
        pVicX[slot] = victimX;
        pVicZ[slot] = victimZ;
        pDmgLost[slot] = damageLost;
        pMaxHp[slot] = maxHp;
        pWriteIdx = w + 1;
    }

    /** A2 calls once per frame to claim the single-owner surface-crossing audio duck. */
    public boolean consumeAudioDuckRequest(float[] outAmountAndDurationMs) {
        if (!pendingAudioDuckEvent) {
            return false;
        }
        pendingAudioDuckEvent = false;
        if (outAmountAndDurationMs != null && outAmountAndDurationMs.length >= 2) {
            outAmountAndDurationMs[0] = pendingAudioDuckAmount01;
            outAmountAndDurationMs[1] = pendingAudioDuckDurationMs;
        }
        return true;
    }

    public boolean hasPendingAudioDuck() {
        return pendingAudioDuckEvent;
    }

    /** Advances finite event-driven effects and damage arcs. Zero heap allocation. */
    public void update(HudSnapshot snap, HudAccessibility access, float dtMs) {
        float dt = (dtMs > 0.0f && Float.isFinite(dtMs)) ? dtMs : 0.0f;

        // 1. Directional damage arcs (400 ms) — ALWAYS survive reduceMotion
        drainPendingDamage(access.isEnabled(HudAccessibility.FLAG_DIRECTIONAL_DAMAGE));
        tickDamageArcs(dt, access.isEnabled(HudAccessibility.FLAG_DIRECTIONAL_DAMAGE));

        // 2. Surface crossing edge detection (skip on first frame to avoid spawn artifacts)
        boolean crossed = false;
        boolean surfaced = false;
        if (!prevInitialized) {
            prevInitialized = true;
            prevHeadSubmerged = snap.headSubmerged;
        } else if (snap.headSubmerged != prevHeadSubmerged) {
            crossed = true;
            surfaced = prevHeadSubmerged && !snap.headSubmerged;
            prevHeadSubmerged = snap.headSubmerged;
        }

        if (crossed && access.isEnabled(HudAccessibility.FLAG_SURFACE_AUDIO_DUCK)) {
            pendingAudioDuckEvent = true;
            pendingAudioDuckAmount01 = SURFACE_DUCK_AMOUNT_01;
            pendingAudioDuckDurationMs = SURFACE_DUCK_DURATION_MS;
        }

        // 3. Reduce-motion STRICT invariant: ALL ambient/immersion motion outputs == 0
        if (access.isReduceMotion()) {
            zeroAllAmbientEffects();
            return;
        }

        // 4. Surface crossing ripple (finite decay, never ambient)
        if (crossed && access.isEnabled(HudAccessibility.FLAG_SURFACE_RIPPLE)) {
            rippleRemainingMs = SURFACE_RIPPLE_DURATION_MS;
        }
        if (rippleRemainingMs > 0.0f && access.isEnabled(HudAccessibility.FLAG_SURFACE_RIPPLE)) {
            rippleRemainingMs -= dt;
            if (rippleRemainingMs <= 0.0f) {
                rippleRemainingMs = 0.0f;
                rippleAlpha01 = 0.0f;
                rippleRadiusNorm = 0.0f;
            } else {
                float p = 1.0f - (rippleRemainingMs / SURFACE_RIPPLE_DURATION_MS);
                rippleRadiusNorm = 0.08f + p * 0.44f;
                rippleAlpha01 = (1.0f - p) * (1.0f - p) * 0.65f;
            }
        } else {
            rippleRemainingMs = 0.0f;
            rippleAlpha01 = 0.0f;
            rippleRadiusNorm = 0.0f;
        }

        // 5. Water droplets on lens for EXACTLY 600 ms after surfacing
        if (surfaced && access.isEnabled(HudAccessibility.FLAG_LENS_DROPLETS)) {
            dropletsRemainingMs = LENS_DROPLET_DURATION_MS;
        }
        if (dropletsRemainingMs > 0.0f && access.isEnabled(HudAccessibility.FLAG_LENS_DROPLETS)) {
            dropletsRemainingMs -= dt;
            if (dropletsRemainingMs <= 0.0f) {
                dropletsRemainingMs = 0.0f;
                dropletAlpha01 = 0.0f;
            } else {
                dropletAlpha01 = dropletsRemainingMs / LENS_DROPLET_DURATION_MS;
            }
        } else {
            dropletsRemainingMs = 0.0f;
            dropletAlpha01 = 0.0f;
        }

        // 6. Breath fog on helmet at low O2 (cadence tied directly to authoritative o2DrainPerSec)
        float o2Frac = (snap.maxO2Units > 0.0f) ? clamp01(snap.o2Units / snap.maxO2Units) : 1.0f;
        boolean fogActive = snap.headSubmerged && snap.o2Draining && snap.o2DrainPerSec > 0.0f
                && o2Frac <= 0.50f && access.isEnabled(HudAccessibility.FLAG_BREATH_FOG);
        if (fogActive) {
            float rateScale = clamp(snap.o2DrainPerSec / 2.0f, 0.5f, 4.0f);
            breathPhase01 += (dt / 1000.0f) * BASE_BREATH_HZ * rateScale;
            if (breathPhase01 >= 1.0f) breathPhase01 -= (float) Math.floor(breathPhase01);
            // Smooth inhale/exhale puff — zero abrupt flash
            float wave = 0.5f - 0.5f * WaterPhysics.cosLut(breathPhase01 * Math.PI * 2.0);
            float urgency = 1.0f - (o2Frac / 0.50f);
            breathFogAlpha01 = wave * (0.18f + 0.42f * urgency);
        } else {
            breathFogAlpha01 = 0.0f;
            breathPhase01 = 0.0f;
        }

        // 7. Exhalation bubbles (cadence tied directly to authoritative o2DrainPerSec, bounded on slow frames)
        bubbleEmitCount = 0;
        boolean bubblesActive = snap.headSubmerged && snap.o2Draining && snap.o2DrainPerSec > 0.0f
                && access.isEnabled(HudAccessibility.FLAG_EXHALATION_BUBBLES);
        if (bubblesActive) {
            float rateScale = clamp(snap.o2DrainPerSec / 2.0f, 0.5f, 4.0f);
            float intervalMs = clamp(BASE_BUBBLE_INTERVAL_MS / rateScale, 300.0f, 2400.0f);
            bubbleCooldownMs -= dt;
            if (bubbleCooldownMs <= 0.0f) {
                int burst = 3; // deterministic puff of 3 bubbles per breath cycle
                for (int i = 0; i < burst && bubbleEmitCount < MAX_BUBBLES; i++) {
                    int s = (bubbleSeedIdx++) & 7;
                    bubbleX[bubbleEmitCount] = 0.44f + (s * 0.017f);
                    bubbleY[bubbleEmitCount] = 0.86f - (i * 0.045f);
                    bubbleSize[bubbleEmitCount] = 0.005f + (s & 3) * 0.002f;
                    bubbleEmitCount++;
                }
                bubbleCooldownMs = intervalMs;
            }
        } else {
            bubbleCooldownMs = 0.0f;
        }

        // 8. Low-health heartbeat vignette (stops cleanly above LOW_HP_THRESHOLD_01)
        float hpFrac = (snap.maxHp > 0.0f) ? clamp01(snap.hp / snap.maxHp) : 1.0f;
        boolean hbActive = hpFrac > 0.0f && hpFrac <= LOW_HP_THRESHOLD_01
                && access.isEnabled(HudAccessibility.FLAG_HEARTBEAT_VIGNETTE);
        if (hbActive) {
            float severity = 1.0f - (hpFrac / LOW_HP_THRESHOLD_01);
            float bpm = 72.0f + severity * 88.0f; // 72..160 BPM
            heartbeatPhase01 += (dt / 1000.0f) * (bpm / 60.0f);
            if (heartbeatPhase01 >= 1.0f) heartbeatPhase01 -= (float) Math.floor(heartbeatPhase01);
            // Finite lub-dub double pulse
            float p = heartbeatPhase01;
            float lub = pulseWindow(p, 0.00f, 0.16f);
            float dub = 0.65f * pulseWindow(p, 0.20f, 0.34f);
            float env = (lub > dub) ? lub : dub;
            heartbeatAlpha01 = env * (0.20f + 0.45f * severity);
        } else {
            heartbeatAlpha01 = 0.0f;
            heartbeatPhase01 = 0.0f;
        }
    }

    private void drainPendingDamage(boolean enabled) {
        int target = pWriteIdx;
        while (pReadIdx != target) {
            int slot = pReadIdx & PENDING_DMG_MASK;
            pReadIdx++;
            if (!enabled) continue;

            float frac = clamp01(pDmgLost[slot] / pMaxHp[slot]);
            float intensity = clamp01(DAMAGE_MIN_INTENSITY_FLOOR + (1.0f - DAMAGE_MIN_INTENSITY_FLOOR) * frac);

            int dst;
            if (damageCount < MAX_DAMAGE_ARCS) {
                dst = damageCount++;
            } else {
                // Evict oldest arc deterministically
                dst = 0;
                float minRem = damageRemainingMs[0];
                for (int i = 1; i < MAX_DAMAGE_ARCS; i++) {
                    if (damageRemainingMs[i] < minRem) {
                        minRem = damageRemainingMs[i];
                        dst = i;
                    }
                }
            }
            damageSrcX[dst] = pSrcX[slot];
            damageSrcZ[dst] = pSrcZ[slot];
            damageVicX[dst] = pVicX[slot];
            damageVicZ[dst] = pVicZ[slot];
            damageRemainingMs[dst] = DAMAGE_ARC_DURATION_MS;
            damageIntensity01[dst] = intensity;
        }
    }

    private void tickDamageArcs(float dtMs, boolean enabled) {
        if (!enabled) {
            damageCount = 0;
            return;
        }
        int i = 0;
        while (i < damageCount) {
            damageRemainingMs[i] -= dtMs;
            if (damageRemainingMs[i] <= 0.0f) {
                int last = --damageCount;
                damageRemainingMs[i] = damageRemainingMs[last];
                damageSrcX[i] = damageSrcX[last];
                damageSrcZ[i] = damageSrcZ[last];
                damageVicX[i] = damageVicX[last];
                damageVicZ[i] = damageVicZ[last];
                damageIntensity01[i] = damageIntensity01[last];
            } else {
                i++;
            }
        }
    }

    private void zeroAllAmbientEffects() {
        rippleRemainingMs = 0.0f;
        rippleAlpha01 = 0.0f;
        rippleRadiusNorm = 0.0f;
        dropletsRemainingMs = 0.0f;
        dropletAlpha01 = 0.0f;
        breathFogAlpha01 = 0.0f;
        breathPhase01 = 0.0f;
        heartbeatAlpha01 = 0.0f;
        heartbeatPhase01 = 0.0f;
        bubbleEmitCount = 0;
        bubbleCooldownMs = 0.0f;
    }

    private static float pulseWindow(float phase, float start, float end) {
        if (phase < start || phase > end) return 0.0f;
        float t = (phase - start) / (end - start);
        return WaterPhysics.sinLut(t * Math.PI);
    }

    private static float clamp01(float v) {
        return (v <= 0.0f) ? 0.0f : (v >= 1.0f ? 1.0f : v);
    }

    private static float clamp(float v, float lo, float hi) {
        return (v <= lo) ? lo : (v >= hi ? hi : v);
    }
}
