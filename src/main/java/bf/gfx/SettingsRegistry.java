package bf.gfx;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R13 SETTINGS REGISTRY - "settings that actually work" (directive section 4).
 *
 * Typed registry: Setting ID -> type -> default -> min/max/options ->
 * persistence key -> runtime consumer -> restart requirement -> validation.
 *
 * Design law:
 *   - a setting EXISTS here or it does not exist in the UI (no orphan rows);
 *   - every registered consumer is a live subsystem call (Renderer.Rtx,
 *     AudioBus, GLFW window, UI scale) - a saved label is never the product;
 *   - apply failures roll back to the previous value and are reported;
 *   - migrations: a "version" field moves old flat keys forward;
 *   - a corrupted settings.json is quarantined and defaults restored.
 *
 * The old Settings flat map is preserved underneath (save compatibility);
 * this registry OWNS the schema that reads/writes it.
 */
public final class SettingsRegistry {
    public static final String SCHEMA_VERSION = "r13.2";

    public enum Type {
        BOOL, NUMBER, OPTION, ACTION
    }

    public static final class Setting {
        public final String id;
        public final String label;
        public final Type type;
        public final Object defaultValue;
        public final Object min;      // NUMBER only
        public final Object max;      // NUMBER only
        public final double step;     // NUMBER only; R25: honest slider snap
        public final List<String> options; // OPTION only
        public final String help;     // shown in the UI row
        public final String persistenceKey;
        public final boolean restartRequired;
        public Object pending;   // staged value (until apply)
        public Object applied; // live value (read by the UI for display)
        public String lastError;

        /** snap a raw slider value to this row's step grid (R25: replaces the
         *  Math.round-everything quantizer that destroyed fractional rows). */
        public double snapToStep(double raw) {
            double s = step > 0 ? step : 1.0;
            return Math.round(raw / s) * s;
        }

        Setting(String id, String label, Type type, Object def, Object min, Object max,
                List<String> options, String help, String persistenceKey, boolean restart) {
            this(id, label, type, def, min, max, 1.0, options, help, persistenceKey, restart);
        }

        Setting(String id, String label, Type type, Object def, Object min, Object max, double step,
                List<String> options, String help, String persistenceKey, boolean restart) {
            this.step = step;
            this.id = id;
            this.label = label;
            this.type = type;
            this.defaultValue = def;
            this.min = min;
            this.max = max;
            this.options = options;
            this.help = help;
            this.persistenceKey = persistenceKey;
            this.restartRequired = restart;
            this.pending = def;
            this.applied = def;
        }
    }

    private static final Map<String, Setting> BY_ID = new LinkedHashMap<>();
    private static final List<String> ORDER = new ArrayList<>();

    /** R14 B3: the live AudioBus (Main attaches; consumers write faders). */
    private static volatile bf.audio.AudioBus audioBus;

    /** R21: the live render-distance consumer (Main attaches the
     * ChunkManager setRadius at boot). The registry can then live-apply the
     * display.renderDistance row without reaching across packages. */
    private static volatile java.util.function.IntConsumer chunkRadiusConsumer;

    public static void attachChunkRadius(java.util.function.IntConsumer c) {
        chunkRadiusConsumer = c;
    }

    public static void attachAudioBus(bf.audio.AudioBus bus) {
        audioBus = bus;
        pushAudioToBus();
    }

    /** boot-time consumer push (persisted faders reach the real bus). */
    public static void pushAudioToBus() {
        bf.audio.AudioBus bus = audioBus;
        if (bus == null) return;
        bus.masterGain = clamp01(numApplied("audio.masterGain") / 100.0);
        bus.sfxGain = clamp01(numApplied("audio.sfxGain") / 100.0);
        bus.ambientGain = clamp01(numApplied("audio.ambientGain") / 100.0);
        bus.uiGain = clamp01(numApplied("audio.uiGain") / 100.0);
    }

    private static double numApplied(String id) {
        Setting st = byId(id);
        if (st != null && st.applied instanceof Number n) return n.doubleValue();
        return 100.0;
    }

    private static float clamp01(double v) {
        return (float) Math.max(0.0, Math.min(1.0, v));
    }

    // ---- registration (once, at boot; the schema is code-reviewed) ---------
    public static synchronized void registerAll() {
        if (!BY_ID.isEmpty()) return;

        reg("graphics.qualityTier", "Master graphics profile", Type.OPTION, "medium",
            List.of("low", "medium", "high", "ultra", "custom"),
            "One-click preset: sets every graphics setting coherently. Shows CUSTOM "
                + "the moment you change any single row - exactly like the big engines.",
            "preset", false);
        reg("graphics.renderScale", "Render scale", Type.NUMBER, 100.0, 50.0, 100.0,
            "Renders the 3D scene at this fraction and upscales. Lower it for stable frame time.",
            "scalePct", false);
        reg("graphics.shadowQuality", "Shadow quality", Type.OPTION, "HIGH",
            List.of(Settings.SHADOW_QUALITY),
            "Cascaded shadow-map resolution: OFF / LOW 1024 / HIGH 2048 / ULTRA 4096.",
            "shadowQualityIdx", false);
        reg("graphics.voxelGiQuality", "Voxel GI quality", Type.OPTION, "OFF",
            List.of(Settings.GI_QUALITY),
            "Indirect light re-uploads: STANDARD or HIGH (2x rays). Strongest on discrete GPUs.",
            "giQualityIdx", false);
        reg("graphics.bloomQuality", "Bloom quality", Type.OPTION, "STANDARD",
            List.of(Settings.BLOOM_QUALITY),
            "Emissive glow pass: OFF / STANDARD / HIGH (wider, brighter).", "bloomQualityIdx", false);
        reg("graphics.bloomIntensity", "Bloom intensity", Type.NUMBER, 100.0, 0.0, 200.0,
            "0-200% scaling of the bloom tier's base amount. 100 = engine default.",
            "bloomIntensity", false);
        reg("graphics.ssr", "Screen-space reflections", Type.BOOL, Boolean.TRUE,
            "Water and metal reflect the scene. Heavy at ULTRA.",
            "ssr", false);
        reg("graphics.gtao", "Ambient occlusion", Type.BOOL, Boolean.TRUE,
            "Contact shadowing in corners and under props.",
            "gtao", false);
        reg("graphics.taa", "TAA + Sharpen", Type.BOOL, Boolean.TRUE,
            "Smooths voxel edges. Test OFF if pixel art softens.",
            "taa", false);
        reg("graphics.sharpenStrength", "Sharpen strength", Type.NUMBER, 100.0, 0.0, 200.0,
            "0-200% RCAS sharpening. 100 = engine default.",
            "sharpenStrength", false);
        reg("graphics.pom", "Parallax (POM)", Type.BOOL, Boolean.FALSE,
            "Depth on 16x16 tiles. Requires a world reload.",
            "pom", true);
        reg("graphics.fog", "Volumetric fog", Type.BOOL, Boolean.TRUE,
            "Atmospheric depth and weather haze.",
            "fog", false);

        // ---- R21: the owner-mandated rows ----
        // WATER WAVES: the three-octave living surface (water.vert). The
        // consumer is the uWaveAmp uniform the water pass reads every frame;
        // BF_WATER_WAVES_OFF=1 remains the probe kill-switch.
        reg("graphics.waterWaves", "Water waves", Type.BOOL, Boolean.TRUE,
            "Moving swells and chop on every water surface. OFF = the flat legacy water.",
            "waterWaves", false);
        // R33C: RAIN WETNESS - the world's RESPONSE to rain (WetnessSystem +
        // the uWetTex region store): surfaces darken and gloss, runoff
        // puddles form in the low ground with sky-mirror reflections + rain
        // ripples, open water takes rain chop. Live consumers read the row
        // every frame (the chunk + water passes and the wetness gate);
        // BF_WET_OFF=1 remains the kill switch.
        reg("graphics.rainWetness", "Rain wetness & puddles", Type.BOOL, Boolean.TRUE,
            "Rain darkens and glosses surfaces, forms reflective runoff puddles, "
                + "and ripples open water. OFF = the dry legacy look.",
            "rainWetness", false);
        // TEXTURE QUALITY: the sampling tier of the baked atlas arrays
        // (16x16 tiles). CRISP = retro nearest, TRILINEAR = the v5.6 default,
        // ULTRA ANISO = maximum anisotropic filtering for grazing angles.
        reg("graphics.textureQuality", "Texture quality", Type.OPTION, "CRISP",
            List.of("CRISP", "TRILINEAR", "ULTRA ANISO"),
            "How the atlas is sampled: CRISP nearest-neighbour, TRILINEAR mipmapped, "
                + "ULTRA ANISO adds maximum anisotropy for distant surfaces.",
            "textureQualityIdx", false);
        reg("graphics.vignette", "Vignette", Type.BOOL, Boolean.TRUE,
            "Subtle screen-edge darkening.",
            "vignette", false);
        // R33 (design doc 2.4): the motion accessibility row. The live
        // consumer is the RmlUi data model push (ui.reducedMotion) - every
        // document body carries data-class-reduced-motion so the whole
        // interface's @keyframes/transitions obey the .reduced-motion law
        // the same frame the row flips (the flow pulse, hover fades).
        reg("graphics.reducedMotion", "Reduce interface motion", Type.BOOL, Boolean.FALSE,
            "Stops UI flow pulses and hover transitions (motion accessibility).",
            "reducedMotion", false);

        // STRATA-1.0.1 CAMERA: the operator-demanded FOV + exposure rows. The
        // persistence keys "fov"/"exposure" are the SAME keys GameSettings has
        // round-tripped since v5.x, and the live consumers are the real camera
        // projection (Renderer.rtx.fov, consumed every frame) and the tone-map
        // exposure uniform.
        reg("camera.fov", "Field of view", Type.NUMBER, 85.0, 55.0, 110.0, 1.0,
            "Camera FOV in degrees. Live: the projection updates the same frame.",
            "fov", false);
        reg("camera.exposure", "Exposure", Type.NUMBER, 1.0, 0.3, 3.0, 0.05,
            "Scene brightness for the tone map. 1.0 = default.",
            "exposure", false);

        // ---- R18 W4: THE FEEL SETTINGS (accessibility-first combat motion).
        // Every value syncs through FeelSettings at APPLY time (and boot).
        // THE PHOTOSENSITIVITY CONTRACT: the flash clamp caps ONLY roll +
        // flashes — never the translational shake (it carries combat info).
        // R25 FIX: this block was registered TWICE (a copy-paste of the whole
        // feel set sat duplicated below). BY_ID kept one Setting per id, but
        // ORDER accumulated both copies, so all() yielded the nine feel/tp
        // rows TWICE - the settings screen rendered every camera row double
        // (the operator's "settings UI is overloaded" report) and the R21
        // round pinned the inflated count (52 with 20 camera) as if it were
        // honest. The duplicate block is deleted; the honest camera count is
        // 11 rows (fov + exposure + 9 feel/tp) for a 43-row schema.
        // R25: fractional rows now carry a real STEP (onSettingValue used to
        // Math.round every slider to integers - exposure/tpDistance/tpShoulder
        // could never hold their authored fractional values).
        reg("camera.feelShake", "Combat shake amplitude", Type.NUMBER, 100.0, 0.0, 150.0, 1.0,
            "Camera shake strength. 0% for motion sickness, 100% canon, 150% heavy.",
            "feelShakeScale", false);
        reg("camera.feelRoll", "Camera roll", Type.NUMBER, 100.0, 0.0, 150.0, 1.0,
            "Roll channel strength (the banking/sway of impacts).", "feelRollScale", false);
        reg("camera.feelFovKick", "FOV punch", Type.NUMBER, 100.0, 0.0, 150.0, 1.0,
            "The field-of-view punch on heavy hits and ripostes.", "feelFovKickScale", false);
        reg("camera.feelBob", "Walk bob", Type.NUMBER, 100.0, 0.0, 150.0, 1.0,
            "The walk-cycle head bob amplitude.", "feelBobScale", false);
        reg("camera.feelHitstop", "Hit-stop", Type.NUMBER, 100.0, 0.0, 150.0, 1.0,
            "The freeze-frame on heavy impacts. 0% disables it.", "feelHitstopScale", false);
        reg("camera.feelFlash", "Flash safety (photosensitivity)", Type.NUMBER, 100.0, 0.0, 100.0, 1.0,
            "Caps ONLY flashes + roll (strobe safety). Never reduces positional shake.",
            "feelFlashClamp", false);
        reg("camera.tpDistance", "Third-person distance", Type.NUMBER, 5.0, 3.0, 8.0, 0.1,
            "The F5 third-person boom length (meters).", "tpDistance", false);
        reg("camera.tpShoulder", "Third-person shoulder", Type.NUMBER, 0.32, 0.0, 0.6, 0.02,
            "Right-shoulder offset (meters) so the crosshair owns the screen.", "tpShoulder", false);
        reg("camera.tpCombatZoom", "Third-person combat zoom", Type.BOOL, true,
            "Pull the boom in 25% while you are attacking for readable arcs.", "tpCombatZoom", false);

        reg("display.uiScale", "UI scale", Type.OPTION, "125%",
            List.of("100%", "125%", "150%", "175%", "200%"),
            "High-DPI laptops: keep 125% or larger for readable text. 200% for TV.",
            "uiScale", false);
        // R21: render distance as a FIRST-CLASS row (4..24 chunks, default 12).
        // The consumer is the live ChunkManager radius (Main.manager), the
        // same object the in-game menu row drives; this row persists.
        reg("display.renderDistance", "Render distance", Type.NUMBER, 12.0, 4.0, 24.0,
            "Chunk radius kept loaded and meshed. Higher = farther view, more VRAM.",
            "renderDistance", false);
        reg("display.frameCap", "Frame rate cap", Type.NUMBER, 0.0, 0.0, 360.0,
            "0 = UNCAPPED (max FPS). 30-360 caps pacing; prefer this over vsync for low latency.",
            "frameCap", false);
        reg("display.vsync", "VSync", Type.BOOL, Boolean.FALSE,
            "Applies live. Prefer the frame cap for sub-refresh latency.",
            "vsync", false);
        // R14 B1: display mode family - NEVER live-applied; the 12-second
        // confirm flow (DisplayService) owns the actual GLFW mode change.
        // NOTE: pass the list as the OPTIONS arg (the 8-arg overload) - the
        // 7-arg overload resolved the list into the DEFAULT slot in the first
        // build (options=NULL, default=[1280x720]) - caught by the GLGate run.
        List<String> resOptions = displayResolutions();
        reg("display.mode", "Window mode", Type.OPTION, "windowed",
            List.of("windowed", "borderless", "fullscreen"),
            "Applied through the 12-second confirmation flow.",
            "display.modeIdx", false);
        reg("display.resolution", "Resolution", Type.OPTION,
            resOptions.isEmpty() ? "1280x720" : resOptions.get(0), resOptions,
            "Applied through the 12-second confirmation flow.",
            "display.resIdx", false);
        List<String> hzOptions = displayRefresh();
        reg("display.refresh", "Refresh rate", Type.OPTION,
            hzOptions.isEmpty() ? "60 Hz" : hzOptions.get(0), hzOptions,
            "Applied through the 12-second confirmation flow (fullscreen).",
            "display.refreshIdx", false);
        List<String> monOptions = displayMonitors();
        reg("display.monitor", "Display", Type.OPTION,
            monOptions.isEmpty() ? "DISPLAY 1" : monOptions.get(0), monOptions,
            "Which monitor owns fullscreen.",
            "display.monitorIdx", false);
        // R14B P0: the REAL preferred-GPU selector. The saved mode is the
        // registry default so the row always shows the truth; applying writes
        // gpu_prefs.json and the restart injects the driver env into the child
        // process (the only moment the GL adapter can be re-picked).
        List<String> gpuOptions = bf.gfx.GpuPrefs.isWindows()
            ? List.of("system default", "power saving (integrated)", "high performance (discrete)")
            : List.of("auto", "integrated (dri prime)", "nvidia (prime offload)");
        reg("display.gpuMode", "Preferred GPU", Type.OPTION,
            savedGpuModeOption(), gpuOptions,
            "Hybrid laptops: which adapter runs the game. The driver is chosen"
                + " before the game starts - APPLY, then SAVE + RESTART.",
            "gpuMode", true);

        reg("audio.masterGain", "Master volume", Type.NUMBER, 50.0, 0.0, 100.0,
            "The AudioBus master fader, applied live.",
            "masterGain", false);
        reg("audio.sfxGain", "SFX volume", Type.NUMBER, 100.0, 0.0, 100.0,
            "Block, combat and world event fader, applied live.",
            "audio.sfxGain", false);
        reg("audio.ambientGain", "Ambient volume", Type.NUMBER, 80.0, 0.0, 100.0,
            "Weather loop and ambient channels, applied live.",
            "audio.ambientGain", false);
        reg("audio.uiGain", "UI volume", Type.NUMBER, 70.0, 0.0, 100.0,
            "Menu clicks and UI ticks, applied live.",
            "audio.uiGain", false);
        reg("audio.uiTicks", "UI ticks", Type.BOOL, Boolean.TRUE,
            "Soft relay click on every menu action.",
            "uiTicks", false);

        // S7 TACTICAL OVERHAUL: the SIMULATION category - real state in
        // bf.game.SimSettings (Main-side consumption wired at integration).
        reg("sim.timeScale", "World time scale", Type.OPTION, "100%",
            List.of("50%", "75%", "100%", "150%", "200%"),
            "World tick multiplier - the sim step scales by this factor.",
            "simTimeScaleIdx", false);
        reg("sim.freezeTime", "Freeze world clock", Type.BOOL, Boolean.FALSE,
            "World clock, mob brains and machines idle; the player stays live.",
            "simFreezeTime", false);
        reg("sim.autosaveSec", "Autosave cadence", Type.NUMBER, 60.0, 30.0, 300.0,
            "Seconds between autosaves (30..300). Use '/autosave off' to disable.",
            "simAutosaveSec", false);

        // load persisted values into pending+applied
        Settings s = Settings.get();
        for (Setting st : BY_ID.values()) {
            Object v = readPersisted(st, s);
            if (v != null) {
                st.pending = v;
                st.applied = v;
            }
        }
        // STRATA-1.0.1: the master profile row shows the TRUTH of the flat
        // state, not a stale saved label - preset rows that no longer match
        // their settings read CUSTOM the moment the screen opens.
        Setting qt = byId("graphics.qualityTier");
        if (qt != null) {
            String detected = s.detectPreset();
            qt.pending = detected;
            qt.applied = detected;
        }
        // S7: push the persisted sim values into the live SimSettings state
        // (mirrors the pushAudioToBus boot-time consumer push).
        pushSimToState();
    }

    /** S7: registry -> bf.game.SimSettings consumer (the SIMULATION category).
    *  Called at boot and after apply() so the state always matches the
    *  applied registry values. */
    public static void pushSimToState() {
        Setting ts = byId("sim.timeScale");
        if (ts != null && ts.applied instanceof String opt) {
            try {
                bf.game.SimSettings.setTimeScale(
                    Float.parseFloat(opt.replace("%", "")) / 100.0F);
            } catch (NumberFormatException ignore) {
            }
        }
        Setting ft = byId("sim.freezeTime");
        if (ft != null) {
            bf.game.SimSettings.setFreezeTime(Boolean.TRUE.equals(ft.applied));
        }
        Setting as = byId("sim.autosaveSec");
        if (as != null && as.applied instanceof Number n) {
            bf.game.SimSettings.setAutosaveSec((int) Math.round(n.doubleValue()));
        }
    }

    // ---- display discovery helpers (headless-safe: GLFW may be uninit) ----
    private static List<String> displayResolutions() {
        try {
            java.util.List<String> r = bf.ui.kit.DisplayService.get().resolutions(0);
            return r.isEmpty() ? List.of("1280x720") : r;
        } catch (Throwable t) {
            return List.of("1280x720");
        }
    }

    private static List<String> displayRefresh() {
        try {
            java.util.List<String> r = bf.ui.kit.DisplayService.get().refreshRates(0, 1280, 720);
            return r.isEmpty() ? List.of("60 Hz") : r;
        } catch (Throwable t) {
            return List.of("60 Hz");
        }
    }

    private static List<String> displayMonitors() {
        try {
            int n = bf.ui.kit.DisplayService.get().monitorCount();
            java.util.List<String> out = new ArrayList<>();
            for (int i = 0; i < Math.max(1, n); i++) out.add("DISPLAY " + (i + 1));
            return out;
        } catch (Throwable t) {
            return List.of("DISPLAY 1");
        }
    }

    private static void reg(String id, String label, Type type, Object def, List<String> options,
                            String help, String key, boolean restart) {
        Setting st = new Setting(id, label, type, def, null, null, options, help, key, restart);
        regUnique(id, st);
    }

    private static void reg(String id, String label, Type type, Object def, String help, String key, boolean restart) {
        // BOOL rows: no range/options
        Setting st = new Setting(id, label, type, def, null, null, null, help, key, restart);
        regUnique(id, st);
    }

    private static void reg(String id, String label, Type type, Object def, Double min, Double max,
                            String help, String key, boolean restart) {
        reg(id, label, type, def, min, max, 1.0, help, key, restart);
    }

    private static void reg(String id, String label, Type type, Object def, Double min, Double max,
                            double step, String help, String key, boolean restart) {
        Setting st = new Setting(id, label, type, def, min, max, step, null, help, key, restart);
        regUnique(id, st);
    }

    /** R25: guard against the copy-paste class of bug that doubled the camera
     *  tab - registering the same id twice is now a loud boot-time error
     *  instead of a silently duplicated settings row. */
    private static void regUnique(String id, Setting st) {
        if (BY_ID.put(id, st) != null) {
            throw new IllegalStateException("settings registry: duplicate row id " + id);
        }
        ORDER.add(id);
    }

    // ---- accessors -----------------------------------------------------------
    public static List<Setting> all() {
        registerAll();
        List<Setting> out = new ArrayList<>();
        for (String id : ORDER) out.add(BY_ID.get(id));
        return out;
    }

    public static Setting byId(String id) {
        registerAll();
        return BY_ID.get(id);
    }

    public static Object pending(String id) {
        Setting st = byId(id);
        return st == null ? null : st.pending;
    }

    /** stage a change (no subsystem touched yet). Validates range/options. */
    public static boolean stage(String id, Object value) {
        Setting st = byId(id);
        if (st == null) {
            return false;
        }
        String err = validate(st, value);
        if (err != null) {
            st.lastError = err;
            return false;
        }
        st.pending = coerce(st, value);
        st.lastError = null;
        return true;
    }

    private static String validate(Setting st, Object value) {
        switch (st.type) {
            case BOOL:
                if (!(value instanceof Boolean)) return "expected true/false";
                return null;
            case NUMBER: {
                double d;
                if (value instanceof Number n) d = n.doubleValue();
                else {
                    try {
                        d = Double.parseDouble(String.valueOf(value));
                    } catch (NumberFormatException e) {
                        return "not a number";
                    }
                }
                if (st.min instanceof Double mn && d < mn) return "min " + mn;
                if (st.max instanceof Double mx && d > mx) return "max " + mx;
                return null;
            }
            case OPTION:
                return st.options.contains(String.valueOf(value)) ? null : "unknown option " + value;
            default:
                return null;
        }
    }

    private static Object coerce(Setting st, Object value) {
        if (st.type == Type.NUMBER) {
            if (value instanceof Number n) return n.doubleValue();
            return Double.parseDouble(String.valueOf(value));
        }
        return value;
    }

    /** STRATA-1.0.1: stage EVERY graphics setting a preset owns, so the rows
     * flip visibly the moment the user picks LOW/MEDIUM/HIGH/ULTRA (APPLY
     * then persists the whole coherent set). Stages the profile row last so
     * apply() reaches rows in registration order without churn. */
    public static void stagePreset(String name) {
        registerAll();
        Map<String, Object> table = Settings.GRAPHIC_PRESETS.get(name);
        if (table == null) return;

        for (Setting st : BY_ID.values()) {
            if (!st.id.startsWith("graphics.") || st.id.equals("graphics.qualityTier")) continue;
            Object want = table.get(st.persistenceKey);
            if (want == null) continue;

            Object v = want instanceof Boolean b ? b : st.options.get(((Number) want).intValue());
            stage(st.id, v);
        }
        stage("graphics.qualityTier", name);
    }

    /** STRATA-1.0.1: which profile the STAGED (not yet applied) graphics rows
     * currently match - "custom" when the user hand-edited anything. Screens
     * calls this after every graphics stage so the profile row never lies. */
    public static String detectStagedPreset() {
        registerAll();

        for (String name : new String[]{"low", "medium", "high", "ultra"}) {
            Map<String, Object> table = Settings.GRAPHIC_PRESETS.get(name);
            boolean match = true;

            for (Setting st : BY_ID.values()) {
                if (!st.id.startsWith("graphics.") || st.id.equals("graphics.qualityTier")) continue;
                Object want = table.get(st.persistenceKey);
                if (want == null) continue;

                Object have = st.pending;
                if (want instanceof Boolean b) {
                    if (!b.equals(have)) { match = false; break; }
                } else {
                    int idx = st.options.indexOf(String.valueOf(have));
                    if (idx != ((Number) want).intValue()) { match = false; break; }
                }
            }
            if (match) return name;
        }
        return "custom";
    }

    private static Object readPersisted(Setting st, Settings s) {
        switch (st.type) {
            case BOOL:
                if (s.hasBool(st.persistenceKey)) return s.bool(st.persistenceKey);
                return null;
            case NUMBER:
                if (s.hasNum(st.persistenceKey)) {
                    double v = s.num(st.persistenceKey, ((Double)st.defaultValue));
                    // UNIT MIGRATION + R29 FIX (fraction-unit keys): applyOne()
                    // persists the CONSUMER FRACTIONS for the percent-scaled
                    // rows (masterGain, bloom/sharpen, camera.feel* - all
                    // /100, see their applyOne cases) but the ROW unit is
                    // percent, so convert on read. Values ABOVE the fraction
                    // ceiling are raw percent scalars written by the pre-R29
                    // persist() poison - kept as-is (one re-set heals them).
                    Double fracCeil = FRACTION_CEILINGS.get(st.persistenceKey);
                    if (fracCeil != null && v >= 0.0 && v <= fracCeil) {
                        v *= 100.0;
                    }
                    return v;
                }
                if ("scalePct".equals(st.persistenceKey) || "frameCap".equals(st.persistenceKey)) {
                    return (double) s.scalePct();
                }
                return null;
            case OPTION:
                if ("preset".equals(st.persistenceKey)) return s.presetName;
                if ("uiScale".equals(st.persistenceKey)) {
                    // R13 BUG FIX (R14 B2): the key stores a raw ratio (1.25),
                    // not an index; map it to the nearest percentage option or
                    // the row silently showed 100% every boot.
                    // R29 FIX (unit healing): files written by the old persist()
                    // hold the PERCENT scalar (125.0) because the OPTION branch
                    // parsed "125%" straight into nums; readPersisted then
                    // multiplied by 100 and one APPLY poisoned the next boot to
                    // 200%. Ratios are <= 5 here - anything bigger is a legacy
                    // percent, normalized once instead of clamped.
                    if (s.hasNum("uiScale")) {
                        double raw = s.num("uiScale", 1.25);
                        double pct = raw <= 5.0 ? Math.round(raw * 100.0) : Math.round(raw);
                        int best = 0;
                        double bestD = Double.MAX_VALUE;
                        for (int i = 0; i < st.options.size(); i++) {
                            try {
                                double v = Double.parseDouble(st.options.get(i).replace("%", ""));
                                double d = Math.abs(v - pct);
                                if (d < bestD) {
                                    bestD = d;
                                    best = i;
                                }
                            } catch (NumberFormatException ignore) {
                            }
                        }
                        return st.options.get(best);
                    }
                    return null;
                }
                if (st.persistenceKey.endsWith("Idx")) {
                    // display family: persisted as an options index (B1)
                    if (s.hasNum(st.persistenceKey)) {
                        int i = (int) s.num(st.persistenceKey, 0);
                        return i >= 0 && i < st.options.size() ? st.options.get(i) : null;
                    }
                    return null;
                }
                return null;
            default:
                return null;
        }
    }

    /** the display mode family never live-applies (12-second confirm flow
   *  owns the real GLFW change; applyDisplayFamily() runs on KEEP). */
    public static boolean isDisplayModeFamily(String id) {
        return id.startsWith("display.mode") || id.startsWith("display.resolution")
            || id.startsWith("display.refresh") || id.startsWith("display.monitor");
    }

    /** runs ONLY when the user keeps the candidate mode (B1 law). R25: this
     *  method existed since R14B but had ZERO production callers - the
     *  display-mode family could never apply or persist in ANY host. The
     *  RML/Kit APPLY flow now routes here through Ui.finishDisplayConfirm. */
    public static void applyDisplayFamily() {
        registerAll();
        Settings s = Settings.get();
        for (Setting st : BY_ID.values()) {
            if (isDisplayModeFamily(st.id)) {
                // R29 FIX (probe-proven): persist() serializes st.applied, so
                // applied must move to the KEPT pending BEFORE the write - the
                // old order persisted the PRE-KEEP value and a KEEP'd
                // borderless mode booted as windowed after every restart.
                st.applied = st.pending;
                persist(st, s);
            }
        }
        // force a real write through the public setter (private save() path)
        s.setBool("manualPreset", s.manualPreset);
    }

    /** R25: the honest dirty test for the display-mode family (the APPLY
     *  button offers the confirm transaction only when this is true). */
    public static boolean displayFamilyPendingChanges() {
        registerAll();
        for (Setting st : BY_ID.values()) {
            if (isDisplayModeFamily(st.id) && !st.pending.equals(st.applied)) return true;
        }
        return false;
    }

    /** R25: a timeout/revert of the 12-second confirm also restores the four
     *  staged rows (previously they stayed "PENDING" forever after a revert,
     *  so the dirty chip lied and the next APPLY re-asked about a dead
     *  candidate). */
    public static void revertDisplayFamily() {
        registerAll();
        for (Setting st : BY_ID.values()) {
            if (isDisplayModeFamily(st.id)) st.pending = st.applied;
        }
    }

    // ---- apply ---------------------------------------------------------------
    /** Applies ALL staged settings to their live consumers. Returns failures. */
    public static List<String> apply() {
        registerAll();
        List<String> failures = new ArrayList<>();
        Settings s = Settings.get();
        Renderer renderer = currentRenderer;

        int appliedRows = 0;
        for (Setting st : BY_ID.values()) {
            if (isDisplayModeFamily(st.id)) {
                continue; // the confirm flow owns these (B1)
            }
            Object prev = st.applied;
            if (!st.pending.equals(prev)) {
                try {
                    applyOne(st, s, renderer);
                    st.applied = st.pending;
                    persist(st, s);
                    appliedRows++;
                } catch (Throwable t) {
                    // roll back: the subsystem keeps its previous working state
                    st.pending = prev;
                    st.lastError = t.toString();
                    failures.add(st.id + ": " + t);
                }
            }
        }
        // R40: one loud line per apply so a silent row-apply failure or a
        // "pressed APPLY but nothing persisted" report is diagnosable.
        System.out.println("[settings] applied " + appliedRows + " row(s)"
            + (failures.isEmpty() ? "" : " failures=" + failures));
        pushAudioToBus();
        // R18 W4: every successful apply re-syncs the live feel knobs
        FeelSettings.syncFromSettings();
        pushSimToState(); // S7: SIMULATION rows reach bf.game.SimSettings
        // B2: the uiScale consumer - the whole Kit layout re-scales live.
        // R25: BOTH hosts consume the row now (the RmlUi production host
        // previously ignored display.uiScale completely - its density came
        // from the OS dpi ratio only, so the row did nothing in the live UI).
        if (byId("display.uiScale") != null) {
            float v = (float) uiScaleValue(String.valueOf(byId("display.uiScale").pending));
            bf.ui.kit.KitApp.applyUiScale(v);
            bf.ui.rml.RmlUi.applyUiScale(v);
        }
        // force one real write through the public setter so the file persists
        s.setBool("manualPreset", s.manualPreset);
        return failures;
    }

    private static void applyOne(Setting st, Settings s, Renderer renderer) {
        switch (st.id) {
            case "graphics.qualityTier" -> {
                // "custom" is a DISPLAY state: the user made a mix; the flat
                // keys already hold it, so only the label is persisted.
                if (!"custom".equals(st.pending)) {
                    s.applyPreset(String.valueOf(st.pending));
                }
            }
            case "graphics.shadowQuality" -> {
                int idx = st.options.indexOf(String.valueOf(st.pending));
                s.nums.put("shadowQualityIdx", (double) idx);
                s.setBool("shadows", idx > 0);
            }
            case "graphics.voxelGiQuality" -> {
                int idx = st.options.indexOf(String.valueOf(st.pending));
                s.nums.put("giQualityIdx", (double) idx);
                s.setBool("rtgi", idx > 0);
            }
            case "graphics.bloomQuality" -> {
                int idx = st.options.indexOf(String.valueOf(st.pending));
                s.nums.put("bloomQualityIdx", (double) idx);
                s.setBool("bloom", idx > 0);
                s.setBool("bloomHigh", idx >= 2);
            }
            case "graphics.bloomIntensity" -> s.setNum("bloomIntensity", ((Number) st.pending).doubleValue() / 100.0);
            case "graphics.sharpenStrength" -> s.setNum("sharpenStrength", ((Number) st.pending).doubleValue() / 100.0);
            case "camera.fov" -> {
                if (renderer != null) {
                    renderer.rtx.fov = (int) Math.round(((Number) st.pending).doubleValue());
                }
            }
            case "camera.exposure" -> {
                if (renderer != null) {
                    renderer.rtx.exposure = (float) ((Number) st.pending).doubleValue();
                }
            }
            // R18 W4: the feel rows persist as fractions + sync the live knobs
            case "camera.feelShake" -> s.setNum("feelShakeScale", ((Number) st.pending).doubleValue() / 100.0);
            case "camera.feelRoll" -> s.setNum("feelRollScale", ((Number) st.pending).doubleValue() / 100.0);
            case "camera.feelFovKick" -> s.setNum("feelFovKickScale", ((Number) st.pending).doubleValue() / 100.0);
            case "camera.feelBob" -> s.setNum("feelBobScale", ((Number) st.pending).doubleValue() / 100.0);
            case "camera.feelHitstop" -> s.setNum("feelHitstopScale", ((Number) st.pending).doubleValue() / 100.0);
            case "camera.feelFlash" -> s.setNum("feelFlashClamp", ((Number) st.pending).doubleValue() / 100.0);
            case "camera.tpDistance" -> s.setNum("tpDistance", ((Number) st.pending).doubleValue());
            case "camera.tpShoulder" -> s.setNum("tpShoulder", ((Number) st.pending).doubleValue());
            case "camera.tpCombatZoom" -> s.setBool("tpCombatZoom", (Boolean) st.pending);
            case "graphics.renderScale" -> s.setScalePct((int)Math.round((Double)st.pending));
            // R33: persists through the standard settings.json write; the
            // live consumer is the RmlUi per-frame model push (the class law).
            case "graphics.reducedMotion" -> s.setBool("reducedMotion", (Boolean) st.pending);
            case "audio.masterGain" -> s.setNum("masterGain", ((Number)st.pending).doubleValue() / 100.0);
            case "audio.sfxGain" -> s.setNum("audio.sfxGain", ((Number)st.pending).doubleValue());
            case "audio.ambientGain" -> s.setNum("audio.ambientGain", ((Number)st.pending).doubleValue());
            case "audio.uiGain" -> s.setNum("audio.uiGain", ((Number)st.pending).doubleValue());
            case "audio.uiTicks" -> s.setBool("uiTicks", (Boolean)st.pending);
            // S7: the SIMULATION consumers - typed state in bf.game.SimSettings
            case "sim.timeScale" -> {
                String opt = String.valueOf(st.pending).replace("%", "");
                bf.game.SimSettings.setTimeScale(Float.parseFloat(opt) / 100.0F);
            }
            case "sim.freezeTime" -> bf.game.SimSettings.setFreezeTime(Boolean.TRUE.equals(st.pending));
            case "sim.autosaveSec" -> bf.game.SimSettings.setAutosaveSec(
                (int) Math.round(((Number) st.pending).doubleValue()));
            case "display.gpuMode" -> {
                String opt = String.valueOf(st.pending).toLowerCase();
                if (bf.gfx.GpuPrefs.isWindows()) {
                    bf.gfx.GpuPrefs.Pref pref = opt.contains("power") ? bf.gfx.GpuPrefs.Pref.POWER_SAVING
                        : opt.contains("high") ? bf.gfx.GpuPrefs.Pref.HIGH_PERFORMANCE
                        : bf.gfx.GpuPrefs.Pref.SYSTEM_DEFAULT;
                    bf.gfx.GpuPrefs.save(pref);
                } else {
                    bf.gfx.GpuPrefs.LinuxGpu m = opt.startsWith("integrated") ? bf.gfx.GpuPrefs.LinuxGpu.DRI_PRIME_1
                        : opt.startsWith("nvidia") ? bf.gfx.GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD
                        : bf.gfx.GpuPrefs.LinuxGpu.SYSTEM_DEFAULT;
                    // HANDOFF SECTION 3 PRECONDITION: NVIDIA PRIME offload is
                    // only offerable when the proprietary driver actually runs
                    // (nvidia-smi exit 0). A missing/broken driver (akmod not
                    // built, Secure Boot MOK missing) must REFUSE here and keep
                    // Auto - the rollback path below reverts the staged value
                    // and reports the reason - instead of offering a restart
                    // that silently boots on the iGPU again.
                    if (m == bf.gfx.GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD
                        && !bf.gfx.GpuPrefs.nvidiaDriverAvailable()) {
                        throw new IllegalStateException(
                            "NVIDIA driver not available (nvidia-smi failed) - keeping AUTO");
                    }
                    bf.gfx.GpuPrefs.saveLinux(m);
                }
            }
            case "display.vsync" -> s.setBool("vsync", (Boolean)st.pending);
            case "display.frameCap" -> s.setNum("frameCap", (Double)st.pending);
            // ---- R21 rows ----
            case "display.renderDistance" -> {
                int rd = (int) Math.max(4.0, Math.min(24.0, ((Number)st.pending).doubleValue()));
                s.setNum("renderDistance", (double) rd);
                java.util.function.IntConsumer rc = chunkRadiusConsumer;
                if (rc != null) {
                    rc.accept(rd);
                }
            }
            case "graphics.textureQuality" -> {
                int idx = st.options.indexOf(String.valueOf(st.pending));
                s.setNum("textureQualityIdx", (double) idx);
                bf.gfx.Atlas.applyTextureQualityLive(idx);
            }
            case "display.uiScale" -> s.setNum("uiScale", uiScaleValue((String)st.pending));
            default -> {
                if (st.id.startsWith("graphics.")) {
                    s.setBool(st.persistenceKey, (Boolean)st.pending);
                }
            }
        }
        if (renderer != null) {
            // live-apply the renderer state (the existing, verified path)
            s.apply(renderer);
        }
    }

    /** R14B P0: the saved gpu_prefs.json mode as the registry option string,
     *  so the Preferred GPU row opens on the persisted truth. */
    private static String savedGpuModeOption() {
        if (bf.gfx.GpuPrefs.isWindows()) {
            return switch (bf.gfx.GpuPrefs.load()) {
                case POWER_SAVING -> "power saving (integrated)";
                case HIGH_PERFORMANCE -> "high performance (discrete)";
                default -> "system default";
            };
        } else {
            return switch (bf.gfx.GpuPrefs.loadLinux()) {
                case DRI_PRIME_1 -> "integrated (dri prime)";
                case NVIDIA_OFFLOAD -> "nvidia (prime offload)";
                default -> "auto";
            };
        }
    }

    private static double uiScaleValue(String opt) {
        try {
            return Double.parseDouble(opt.replace("%", "")) / 100.0;
        } catch (NumberFormatException e) {
            return 1.25;
        }
    }

    /** R29 FIX (unit poisoning - probe-proven): applyOne() persists these
     *  keys in CONSUMER units (/100 fractions) via setNum, but the registry
     *  row unit is percent. persist() used to overwrite each key with the
     *  raw row value afterwards: a 75% camera-shake staged 75.0 into
     *  feelShakeScale where FeelSettings expects 0..1.5 (7.5x canon - the
     *  in-session poison), a 1% master booted as 100%, and bloom 1% clamped
     *  to 2.0. readPersisted converts fraction->percent up to the ceiling
     *  (max legal fraction per row); persist() skips these keys entirely. */
    private static final Map<String, Double> FRACTION_CEILINGS = Map.of(
        "masterGain", 1.0,
        "bloomIntensity", 2.0,
        "sharpenStrength", 2.0,
        "feelShakeScale", 1.5,
        "feelRollScale", 1.5,
        "feelFovKickScale", 1.5,
        "feelBobScale", 1.5,
        "feelHitstopScale", 1.5,
        "feelFlashClamp", 1.0);

    private static void persist(Setting st, Settings s) {
        switch (st.type) {
            case BOOL -> s.flags.put(st.persistenceKey, (Boolean)st.applied);
            case NUMBER -> {
                if (FRACTION_CEILINGS.containsKey(st.persistenceKey)) {
                    // R29 FIX: applyOne() already persisted the consumer
                    // fraction through setNum (which saved); the raw row
                    // percent here would poison the key (FRACTION_CEILINGS).
                } else {
                    s.nums.put(st.persistenceKey, ((Number)st.applied).doubleValue());
                }
            }
            case OPTION -> {
                if ("preset".equals(st.persistenceKey)) {
                    s.presetName = String.valueOf(st.applied);
                } else if ("uiScale".equals(st.persistenceKey)) {
                    // R29 FIX: persist the RATIO (1.25) - the same unit
                    // applyOne writes and readPersisted expects. The old
                    // fall-through parsed "125%" to 125.0, the next load
                    // multiplied by 100 and the row booted at 200%.
                    s.nums.put(st.persistenceKey, uiScaleValue(String.valueOf(st.applied)));
                } else if (st.persistenceKey.endsWith("Idx")) {
                    s.nums.put(st.persistenceKey, (double) st.options.indexOf(String.valueOf(st.applied)));
                } else {
                    try {
                        s.nums.put(st.persistenceKey,
                            Double.parseDouble(String.valueOf(st.applied).replace("%", "")));
                    } catch (NumberFormatException e) {
                        s.nums.put(st.persistenceKey, (double) st.options.indexOf(String.valueOf(st.applied)));
                    }
                }
            }
            default -> {
            }
        }
    }

    /** discards staged changes back to the live values. */
    public static void revert() {
        registerAll();
        for (Setting st : BY_ID.values()) st.pending = st.applied;
    }

    /** resets one category (graphics/display/audio) to defaults. */
    public static void resetCategory(String prefix) {
        registerAll();
        for (Setting st : BY_ID.values()) {
            if (st.id.startsWith(prefix)) st.pending = st.defaultValue;
        }
    }

    public static boolean hasPendingChanges() {
        registerAll();
        for (Setting st : BY_ID.values()) {
            if (!st.pending.equals(st.applied)) return true;
        }
        return false;
    }

    // ---- live consumer hooks (Main registers them) ---------------------------
    private static Renderer currentRenderer;

    /** R14B P0: the live renderer (GL renderer/vendor strings) for the
     *  settings screen's ACTIVE-adapter report. */
    public static Renderer currentRenderer() {
        return currentRenderer;
    }

    public static void attachRenderer(Renderer r) {
        currentRenderer = r;
    }

    /** R14 test hook: clears the registered schema so the next all() re-reads
     *  persisted values (the round-trip audits need a fresh load; mirrors the
     *  ArmorRegistry.resetForReload pattern). */
    public static synchronized void resetForTest() {
        BY_ID.clear();
        ORDER.clear();
    }

    // ---- corrupted-file recovery ----------------------------------------------
    /** backs up a corrupt settings.json and restores defaults (returns true if
     *  a recovery happened; called at boot BEFORE Settings loads). */
    public static boolean recoverCorruptFile(Path file) {
        try {
            if (Files.exists(file)) {
                String content = Files.readString(file);
                if (content.trim().startsWith("{") && content.contains("version")) {
                    return false; // new-schema file, fine
                }
                if (!content.trim().isEmpty() && !content.trim().startsWith("{")) {
                    // definitely not our JSON - quarantine it
                    Files.move(file, Path.of(file + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
                    return true;
                }
            }
        } catch (IOException e) {
            // unreadable: quarantine as well
            try {
                if (Files.exists(file)) Files.move(file, Path.of(file + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
                return true;
            } catch (IOException e2) {
                return false;
            }
        }
        return false;
    }
}
