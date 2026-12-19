package bf.water;

/**
 * Allocation-free simulation kernels for:
 *  - Archimedean buoyancy (neutral ~0.85 submerged, 0.06 m @ 0.4 Hz surface bob)
 *  - Current field (waterVx/Vz with 0.20 m/s drift floor, divergence-free curl, undertow vy < -0.6)
 *  - Hydrostatic pressure below 20 m (O2 mult, stamina mult, A7 stress cue, heavy_water_cell buffer)
 * All outputs write into caller-owned mutable result structs (Law 7).
 */
public final class WaterPhysics {

    public static final float GRAVITY = 9.81f;
    public static final float DEFAULT_CAPSULE_HEIGHT_M = 1.80f;
    public static final float NEUTRAL_SUBMERGED_FRAC = 0.85f;
    public static final float SURFACE_BOB_AMPLITUDE_M = 0.06f;
    public static final float SURFACE_BOB_FREQ_HZ = 0.40f;

    // Canon current/fluid constants
    public static final float MIN_DRIFT_FLOOR_MS = 0.20f;
    public static final float MIN_DRIFT_FLOOR_SQ = MIN_DRIFT_FLOOR_MS * MIN_DRIFT_FLOOR_MS;
    public static final float UNDERTOW_VY_THRESHOLD_MS = -0.6f;

    // Canon armour bonus: vanguard_sluice 4pc only (partial sets give 0 bonus)
    public static final float VANGUARD_SLUICE_HYDRO_TRACTION = 0.40f;

    // Fluid state ordinals (GAP: confirm exact enum/byte constants against live fluid sidecar)
    public static final int STATE_STATIC_POOL = 0;
    public static final int STATE_SPREADING_SHEET = 1;
    public static final int STATE_ADVECTIVE_CURRENT = 2;
    public static final int STATE_DRAINING_FALL = 3;

    // Deterministic trig LUT (zero allocation, cross-JVM identical)
    private static final int LUT_SIZE = 1024;
    private static final int LUT_MASK = LUT_SIZE - 1;
    private static final double TWO_PI = Math.PI * 2.0;
    private static final double RAD_TO_IDX = LUT_SIZE / TWO_PI;
    private static final float[] SIN_LUT = new float[LUT_SIZE];

    // Precomputed damping & drive-compensation for 0.06 m steady-state bob at 0.40 Hz
    // For H=1.80, f_n=0.85: k/m = 9.81/1.53 = 6.4118, omega_n = 2.5321 rad/s
    // At zeta = 0.90: c = 2 * 0.90 * 2.5321 = 4.5579 s^-1
    private static final float BUOYANCY_DAMPING_PER_SEC = computeBuoyancyDamping(DEFAULT_CAPSULE_HEIGHT_M, 0.90);
    private static final float BOB_DRIVE_AMP_M = computeBobDriveAmplitude(
            DEFAULT_CAPSULE_HEIGHT_M, BUOYANCY_DAMPING_PER_SEC, SURFACE_BOB_AMPLITUDE_M, SURFACE_BOB_FREQ_HZ);

    static {
        for (int i = 0; i < LUT_SIZE; i++) {
            SIN_LUT[i] = (float) Math.sin((i * TWO_PI) / LUT_SIZE);
        }
    }

    private WaterPhysics() {
    }

    public static float sinLut(double radians) {
        int idx = (int) (((long) Math.floor(radians * RAD_TO_IDX)) & LUT_MASK);
        return SIN_LUT[idx];
    }

    public static float cosLut(double radians) {
        return sinLut(radians + (Math.PI * 0.5));
    }

    private static float computeBuoyancyDamping(double capsuleH, double zeta) {
        double omegaN = Math.sqrt(GRAVITY / (NEUTRAL_SUBMERGED_FRAC * capsuleH));
        return (float) (2.0 * zeta * omegaN);
    }

    private static float computeBobDriveAmplitude(double capsuleH, double damping, double targetAmp, double freqHz) {
        double kOverM = GRAVITY / (NEUTRAL_SUBMERGED_FRAC * capsuleH);
        double omegaN = Math.sqrt(kOverM);
        double omega = TWO_PI * freqHz;
        double r = omega / omegaN;
        double zeta = damping / (2.0 * omegaN);
        double denom = Math.sqrt((1.0 - r * r) * (1.0 - r * r) + (2.0 * zeta * r) * (2.0 * zeta * r));
        return (float) (targetAmp * denom);
    }

    /** Caller-owned mutable buoyancy result (zero alloc). */
    public static final class BuoyancyResult {
        public float submergedFraction;
        public float accelY;
        public float surfaceBobOffsetM;
    }

    /**
     * Archimedean vertical acceleration on submerged capsule fraction.
     * Neutral equilibrium at ~0.85 submerged; surface bob 0.06 m at 0.4 Hz.
     *
     * @param surfaceY       unperturbed water surface height (m)
     * @param feetY          player capsule bottom Y (m)
     * @param velY           player vertical velocity (m/s)
     * @param capsuleHeightM player capsule height (m), pass DEFAULT_CAPSULE_HEIGHT_M if unknown
     * @param simTimeSec     monotonic simulation clock (s)
     * @param swimThrustY    optional vertical swim acceleration from dive/ascend input (m/s^2)
     * @param out            caller-owned output struct
     */
    public static void computeBuoyancy(
            float surfaceY, float feetY, float velY, float capsuleHeightM,
            double simTimeSec, float swimThrustY, BuoyancyResult out) {

        float h = (capsuleHeightM > 0.1f) ? capsuleHeightM : DEFAULT_CAPSULE_HEIGHT_M;
        float rawFrac = (surfaceY - feetY) / h;
        if (rawFrac <= 0.0f) {
            out.submergedFraction = 0.0f;
            out.surfaceBobOffsetM = 0.0f;
            out.accelY = -GRAVITY;
            return;
        }

        // Apply surface wave bob near the waterline; fade cleanly when deeply submerged
        float clampedRaw = (rawFrac < 1.0f) ? rawFrac : 1.0f;
        float surfaceProximity = (clampedRaw < 0.92f) ? 1.0f : clamp01((1.0f - clampedRaw) / 0.08f);
        float bobDrive = BOB_DRIVE_AMP_M * sinLut(TWO_PI * SURFACE_BOB_FREQ_HZ * simTimeSec) * surfaceProximity;

        float effSurfaceY = surfaceY + bobDrive;
        float frac = clamp01((effSurfaceY - feetY) / h);

        float buoyantAccel = GRAVITY * (frac / NEUTRAL_SUBMERGED_FRAC);
        float damping = (BUOYANCY_DAMPING_PER_SEC * frac) * velY;

        out.submergedFraction = clampedRaw;
        out.surfaceBobOffsetM = bobDrive;
        out.accelY = buoyantAccel - GRAVITY - damping + swimThrustY;
    }

    /** Caller-owned mutable current sample result (zero alloc). */
    public static final class CurrentResult {
        public float velX;
        public float velY;
        public float velZ;
        public float horizontalSpeedMs;
        public boolean undertowActive;
        public boolean zeroedByMagBoot;
    }

    /**
     * Combines fluid sidecar waterVx/Vz (0.20 m/s minimum drift floor) with a
     * divergence-free region-scale curl field, undertow detection (vy < -0.6 m/s),
     * Hydro-Traction scaling (vanguard_sluice 4pc), and Mag-Boot anchor zeroing.
     */
    public static void computeCurrentField(
            WaterRegionRegistry registry, int regionIdx,
            int fluidState, int azimuth,
            float waterVx, float waterVy, float waterVz,
            double x, double z, double simTimeSec,
            int vanguardSluicePieces, boolean magBootAnchored,
            CurrentResult out) {

        boolean undertow = waterVy < UNDERTOW_VY_THRESHOLD_MS;
        out.undertowActive = undertow;

        if (magBootAnchored) {
            out.velX = 0.0f;
            out.velY = 0.0f;
            out.velZ = 0.0f;
            out.horizontalSpeedMs = 0.0f;
            out.zeroedByMagBoot = true;
            return;
        }
        out.zeroedByMagBoot = false;

        float bx = waterVx;
        float bz = waterVz;
        double magSq = (double) bx * bx + (double) bz * bz;
        boolean flowingState = (fluidState == STATE_SPREADING_SHEET || fluidState == STATE_ADVECTIVE_CURRENT);

        if (magSq > 0.0 || flowingState) {
            if (magSq < MIN_DRIFT_FLOOR_SQ) {
                if (magSq > 1e-10) {
                    float scale = (float) (MIN_DRIFT_FLOOR_MS / Math.sqrt(magSq));
                    bx *= scale;
                    bz *= scale;
                } else {
                    // GAP: verify azimuth cardinal convention against live fluid sidecar
                    int az = azimuth & 3;
                    if (az == 0) { bx = 0.0f; bz = MIN_DRIFT_FLOOR_MS; }
                    else if (az == 1) { bx = MIN_DRIFT_FLOOR_MS; bz = 0.0f; }
                    else if (az == 2) { bx = 0.0f; bz = -MIN_DRIFT_FLOOR_MS; }
                    else { bx = -MIN_DRIFT_FLOOR_MS; bz = 0.0f; }
                }
            }
        }

        // Divergence-free 2D curl gyre keyed to region descriptor
        float amp = registry.curlAmpMs[regionIdx];
        if (amp > 0.0f) {
            double k = TWO_PI / registry.curlWaveLenM[regionIdx];
            double omegaT = TWO_PI * registry.curlFreqHz[regionIdx] * simTimeSec;
            double argX = x * k + omegaT;
            double argZ = z * k - 0.7 * omegaT;
            bx += amp * sinLut(argX) * sinLut(argZ);
            bz += amp * cosLut(argX) * cosLut(argZ);
        }

        // Partial armour sets grant NO set bonus (canon)
        float hydroTraction = (vanguardSluicePieces >= 4) ? VANGUARD_SLUICE_HYDRO_TRACTION : 0.0f;
        float mult = 1.0f - hydroTraction;

        out.velX = bx * mult;
        out.velZ = bz * mult;
        out.velY = undertow ? (waterVy * mult) : 0.0f;
        out.horizontalSpeedMs = (float) Math.sqrt((double) out.velX * out.velX + (double) out.velZ * out.velZ);
    }

    /** Caller-owned mutable pressure result (zero alloc). Stress cue routes to A7. */
    public static final class PressureResult {
        public float excessDepthM;
        public float effectiveExcessDepthM;
        public float o2DrainMult;
        public float staminaCostMult;
        public float helmetStressCue01; // route to A7 vignette / audio groan
    }

    /**
     * Linear hydrostatic pressure below 20 m. Heavy Water Cell buffers excess depth
     * and suppresses the Tier 2 step penalty while active.
     */
    public static void computePressure(
            WaterRegionRegistry registry, int regionIdx,
            float depthM, float heavyWaterBufferDepthM, boolean heavyWaterSuppressesTier2Step,
            PressureResult out) {

        if (depthM <= WaterRegion.SUBMERGED_MAX_DEPTH_M) {
            out.excessDepthM = 0.0f;
            out.effectiveExcessDepthM = 0.0f;
            out.o2DrainMult = 1.0f;
            out.staminaCostMult = 1.0f;
            out.helmetStressCue01 = 0.0f;
            return;
        }

        float excess = depthM - WaterRegion.SUBMERGED_MAX_DEPTH_M;
        float buf = Math.max(0.0f, heavyWaterBufferDepthM);
        float effExcess = Math.max(0.0f, excess - buf);
        boolean buffered = buf > 0.0f;

        float baseStep = (buffered && heavyWaterSuppressesTier2Step)
                ? 1.0f
                : registry.tier2BaseDrainMult[regionIdx];

        out.excessDepthM = excess;
        out.effectiveExcessDepthM = effExcess;
        out.o2DrainMult = baseStep + effExcess * registry.pressureDrainSlopePerM[regionIdx];
        out.staminaCostMult = 1.0f + effExcess * registry.pressureStaminaSlopePerM[regionIdx];
        out.helmetStressCue01 = clamp01(effExcess / registry.maxStressDepthSpanM[regionIdx]);
    }

    public static float clamp01(float v) {
        if (v <= 0.0f) return 0.0f;
        if (v >= 1.0f) return 1.0f;
        return v;
    }
}
