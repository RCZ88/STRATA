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

    /**
     * R2/T2 (A7 checklist): the bridge that carries the repo's EXISTING CVD
     * remap - bf.ui.UiTheme's ok/warn pair swap (ui_theme.json
     * colorblind.protanopia.okReplace/warnReplace, live for every mode) -
     * into the A7 color lane through setColorRemapper. No second CVD
     * matrix exists here: the bridge reads the theme's own remapped pair
     * (UiTheme.argb("runningOk"/"warnFull") already honors the active
     * ColorblindMode) and swaps ONLY the A7 semantic anchors:
     *   COL_NOMINAL_TEAL   -> theme "runningOk"  (the ok signal)
     *   COL_CAUTION_AMBER
     *   COL_CRITICAL_ORANGE -> theme "warnFull"  (the warn signals)
     * COL_URGENT_RED stays untouched (the damage arc keeps its distinct
     * urgent read - the never-color-only pairing rule carries the shape).
     * The UiTheme mode is re-read per call so a live settings APPLY takes
     * effect without re-binding.
     */
    public static final HudColorRemapper THEME_CVD_REMAPPER = new HudColorRemapper() {
        private int lastSeenModeOrdinal = -1;
        private int cachedOk = 0xFF66F0FF;
        private int cachedWarn = 0xFFFFB830;

        @Override
        public int remapArgb(int argb, int cvdMode) {
            bf.ui.UiTheme.ColorblindMode mode = bf.ui.UiTheme.colorblindMode();
            if (mode.ordinal() != lastSeenModeOrdinal) {
                lastSeenModeOrdinal = mode.ordinal();
                cachedOk = bf.ui.UiTheme.argb("runningOk");
                cachedWarn = bf.ui.UiTheme.argb("warnFull");
            }
            if (mode == bf.ui.UiTheme.ColorblindMode.OFF) {
                return argb;
            }
            int rgbOnly = argb & 0x00FFFFFF;
            if (rgbOnly == (HudA7Controller.COL_NOMINAL_TEAL & 0x00FFFFFF)) {
                return (argb & 0xFF000000) | (cachedOk & 0x00FFFFFF);
            }
            if (rgbOnly == (HudA7Controller.COL_CAUTION_AMBER & 0x00FFFFFF)
                    || rgbOnly == (HudA7Controller.COL_CRITICAL_ORANGE & 0x00FFFFFF)) {
                return (argb & 0xFF000000) | (cachedWarn & 0x00FFFFFF);
            }
            return argb;
        }
    };

    /** R2/T2: the UiTheme mode -> the A7 cvdMode index (for setCvdMode). */
    public static int cvdModeOfTheme() {
        switch (bf.ui.UiTheme.colorblindMode()) {
            case PROTANOPIA: return CVD_PROTAN;
            case DEUTERANOPIA: return CVD_DEUTAN;
            case TRITANOPIA: return CVD_TRITAN;
            default: return CVD_NONE;
        }
    }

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
