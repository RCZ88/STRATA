package bf.ui.a7;

/**
 * Per-effect toggles, reduce-motion mode (zeroes ALL ambient effects while
 * preserving directional damage), greyscale verification toggle, and adapter
 * hook to the engine's EXISTING Protanopia/Deuteranopia/Tritanopia remapper.
 */
public final class HudAccessibility {

    // CVD mode constants matching engine remapper
    public static final int CVD_NONE = 0;
    public static final int CVD_PROTAN = 1;
    public static final int CVD_DEUTAN = 2;
    public static final int CVD_TRITAN = 3;

    // Individual enable bits — every single A7 effect is independently disableable
    public static final long FLAG_WATER_O2_ARC            = 1L << 0;
    public static final long FLAG_WATER_DEPTH             = 1L << 1;
    public static final long FLAG_WATER_CURRENT_COMPASS   = 1L << 2;
    public static final long FLAG_WATER_PRESSURE_VIGNETTE = 1L << 3;
    public static final long FLAG_DIRECTIONAL_DAMAGE      = 1L << 4;
    public static final long FLAG_SURFACE_RIPPLE          = 1L << 5;
    public static final long FLAG_SURFACE_AUDIO_DUCK      = 1L << 6;
    public static final long FLAG_BREATH_FOG              = 1L << 7;
    public static final long FLAG_EXHALATION_BUBBLES      = 1L << 8;
    public static final long FLAG_LENS_DROPLETS           = 1L << 9;
    public static final long FLAG_HEARTBEAT_VIGNETTE      = 1L << 10;
    public static final long FLAG_STATUS_GLYPHS           = 1L << 11;
    public static final long FLAG_LIGHT_LAW_INDICATOR     = 1L << 12;

    public static final long DEFAULT_ALL_ENABLED = (1L << 13) - 1L;

    /**
     * Adapter hook onto the repo's EXISTING Protanopia/Deuteranopia/Tritanopia remapper.
     * Do NOT duplicate CVD matrices in A7; pass the engine remapper instance at startup.
     */
    public interface HudColorRemapper {
        int remapArgb(int argb, int cvdMode);
    }

    public static final HudColorRemapper IDENTITY_REMAPPER = new HudColorRemapper() {
        @Override
        public int remapArgb(int argb, int cvdMode) {
            return argb;
        }
    };

    private long effectFlags = DEFAULT_ALL_ENABLED;
    private boolean reduceMotion;
    private boolean greyscalePreview;
    private int cvdMode = CVD_NONE;
    private HudColorRemapper remapper = IDENTITY_REMAPPER;
    private long settingsVersion = 1L;

    public long getEffectFlags() {
        return effectFlags;
    }

    public boolean isEnabled(long flag) {
        return (effectFlags & flag) != 0L;
    }

    public void setEffectEnabled(long flag, boolean enabled) {
        long next = enabled ? (effectFlags | flag) : (effectFlags & ~flag);
        if (next != effectFlags) {
            effectFlags = next;
            settingsVersion++;
        }
    }

    public void setAllEffectFlags(long flags) {
        if (flags != effectFlags) {
            effectFlags = flags;
            settingsVersion++;
        }
    }

    public boolean isReduceMotion() {
        return reduceMotion;
    }

    /**
     * When true, ALL ambient/immersion motion effects drop to exactly zero.
     * Directional damage (a gameplay signal) ALWAYS remains controlled solely by
     * FLAG_DIRECTIONAL_DAMAGE.
     */
    public void setReduceMotion(boolean reduceMotion) {
        if (this.reduceMotion != reduceMotion) {
            this.reduceMotion = reduceMotion;
            settingsVersion++;
        }
    }

    public boolean isGreyscalePreview() {
        return greyscalePreview;
    }

    public void setGreyscalePreview(boolean greyscalePreview) {
        if (this.greyscalePreview != greyscalePreview) {
            this.greyscalePreview = greyscalePreview;
            settingsVersion++;
        }
    }

    public int getCvdMode() {
        return cvdMode;
    }

    public void setCvdMode(int cvdMode) {
        int clamped = (cvdMode >= CVD_NONE && cvdMode <= CVD_TRITAN) ? cvdMode : CVD_NONE;
        if (this.cvdMode != clamped) {
            this.cvdMode = clamped;
            settingsVersion++;
        }
    }

    public void setColorRemapper(HudColorRemapper remapper) {
        this.remapper = (remapper != null) ? remapper : IDENTITY_REMAPPER;
        settingsVersion++;
    }

    public long getSettingsVersion() {
        return settingsVersion;
    }

    /** Zero-allocation ARGB color remap + optional greyscale luminance collapse. */
    public int mapColor(int argb) {
        int mapped = remapper.remapArgb(argb, cvdMode);
        if (!greyscalePreview) {
            return mapped;
        }
        int a = (mapped >>> 24) & 0xFF;
        int r = (mapped >>> 16) & 0xFF;
        int g = (mapped >>> 8) & 0xFF;
        int b = mapped & 0xFF;
        int y = (int) (0.2126f * r + 0.7152f * g + 0.0722f * b + 0.5f);
        if (y > 255) y = 255;
        return (a << 24) | (y << 16) | (y << 8) | y;
    }

    public static int withAlpha01(int rgbOrArgb, float alpha01) {
        float c = (alpha01 <= 0.0f) ? 0.0f : (alpha01 >= 1.0f ? 1.0f : alpha01);
        int a = (int) (c * 255.0f + 0.5f);
        return (a << 24) | (rgbOrArgb & 0x00FFFFFF);
    }

    /** Additive-safe 1.0 config/save loader: missing keys keep canon defaults. */
    public void loadAdditive(
            boolean hasFlags, long savedFlags,
            boolean hasReduceMotion, boolean savedReduceMotion,
            boolean hasCvdMode, int savedCvdMode) {
        this.effectFlags = hasFlags ? savedFlags : DEFAULT_ALL_ENABLED;
        this.reduceMotion = hasReduceMotion && savedReduceMotion;
        this.cvdMode = (hasCvdMode && savedCvdMode >= CVD_NONE && savedCvdMode <= CVD_TRITAN)
                ? savedCvdMode : CVD_NONE;
        settingsVersion++;
    }
}
