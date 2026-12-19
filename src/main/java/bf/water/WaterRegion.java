package bf.water;

/**
 * Shared canon constants and traversal tier definitions for water regions.
 * No block IDs are added (Law 2). Zero hot-path allocation (Law 7).
 */
public final class WaterRegion {

    public static final int TIER_0_SHALLOWS = 0;   // depth <= 2.0 m
    public static final int TIER_1_SUBMERGED = 1;  // 2.0 m < depth <= 20.0 m
    public static final int TIER_2_ABYSSAL = 2;    // depth > 20.0 m

    public static final float SHALLOW_MAX_DEPTH_M = 2.0f;
    public static final float SUBMERGED_MAX_DEPTH_M = 20.0f;

    // Stratum 3 canon defaults (SHARED ENGINE CONTEXT)
    public static final int S3_FOG_RGB = 0x061626;
    public static final float S3_FOG_DENSITY_MULT = 2.2f;
    public static final int S3_CAUSTIC_NEAR_RGB = 0x66F0FF;
    public static final int S3_CAUSTIC_FAR_RGB = 0x061626;
    public static final double S3_INNER_RADIUS_M = 1200.0;
    public static final double S3_OUTER_RADIUS_M = 2600.0;
    public static final double S3_MIN_Y = 4.0;
    public static final double S3_MAX_Y = 62.0;

    // Anchorable seabed / rail block IDs from canon (Law 2 — read-only IDs)
    public static final int BLOCK_RIVETED_HULL_PLATE = 180;
    public static final int BLOCK_MAG_RAIL_PLATE = 188;

    // Default ID / audio bus refs (cached once, zero alloc)
    public static final String DEFAULT_SHALLOWS_ID = "default_shallows";
    public static final String S3_AUDIO_DARK = "pressure_sonar_dark";
    public static final String S3_AUDIO_RECLAIMED = "pump_lamp_reclaimed";
    public static final String SHALLOWS_AUDIO_DARK = "shallows_wash_dark";
    public static final String SHALLOWS_AUDIO_RECLAIMED = "shallows_pump_reclaimed";

    public static final float DEFAULT_BASE_O2_DRAIN_PER_SEC = 2.0f;
    public static final float DEFAULT_TIER2_BASE_DRAIN_MULT = 2.0f;

    // Non-canon tunable defaults (overrideable via water_regions.json)
    public static final float DEFAULT_PRESSURE_DRAIN_SLOPE_PER_M = 0.02f;
    public static final float DEFAULT_PRESSURE_STAMINA_SLOPE_PER_M = 0.015f;
    public static final float DEFAULT_MAX_STRESS_DEPTH_SPAN_M = 40.0f;
    public static final float DEFAULT_CURL_AMP_MS = 0.05f;
    public static final float DEFAULT_CURL_WAVE_LEN_M = 48.0f;
    public static final float DEFAULT_CURL_FREQ_HZ = 0.06f;

    private WaterRegion() {
    }

    public static int tierFromDepth(float depthM) {
        if (depthM <= SHALLOW_MAX_DEPTH_M) {
            return TIER_0_SHALLOWS;
        }
        if (depthM <= SUBMERGED_MAX_DEPTH_M) {
            return TIER_1_SUBMERGED;
        }
        return TIER_2_ABYSSAL;
    }

    public static int effectiveTier(int maxAllowedTier, float depthM) {
        int t = tierFromDepth(depthM);
        return (t < maxAllowedTier) ? t : maxAllowedTier;
    }
}
