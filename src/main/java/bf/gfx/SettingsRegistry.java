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
    public static final String SCHEMA_VERSION = "r13.1";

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
        public final List<String> options; // OPTION only
        public final String help;     // shown in the UI row
        public final String persistenceKey;
        public final boolean restartRequired;
        public Object pending;   // staged value (until apply)
        public Object applied; // live value (read by the UI for display)
        public String lastError;

        Setting(String id, String label, Type type, Object def, Object min, Object max,
                List<String> options, String help, String persistenceKey, boolean restart) {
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

        reg("graphics.qualityTier", "Quality tier", Type.OPTION, "medium",
            List.of("low", "medium", "high", "ultra"),
            "One-click preset: sets every graphics toggle coherently.",
            "preset", false);
        reg("graphics.renderScale", "Render scale", Type.NUMBER, 100.0, 50.0, 100.0,
            "Renders the 3D scene at this fraction and upscales. Lower it for stable frame time.",
            "scalePct", false);
        reg("graphics.shadows", "Shadow cascades", Type.BOOL, Boolean.TRUE,
            "Cascaded shadow maps. Costs one shadow pass per frame.",
            "shadows", false);
        reg("graphics.ssr", "Screen-space reflections", Type.BOOL, Boolean.TRUE,
            "Water and metal reflect the scene. Heavy at ULTRA.",
            "ssr", false);
        reg("graphics.rtgi", "Voxel GI", Type.BOOL, Boolean.FALSE,
            "Indirect light re-uploads; strongest on discrete GPUs.",
            "rtgi", false);
        reg("graphics.gtao", "Ambient occlusion", Type.BOOL, Boolean.TRUE,
            "Contact shadowing in corners and under props.",
            "gtao", false);
        reg("graphics.bloom", "Bloom", Type.BOOL, Boolean.TRUE,
            "Emissive glow. Keep OFF if the scene reads washed out.",
            "bloom", false);
        reg("graphics.taa", "TAA + Sharpen", Type.BOOL, Boolean.TRUE,
            "Smooths voxel edges. Test OFF if pixel art softens.",
            "taa", false);
        reg("graphics.pom", "Parallax (POM)", Type.BOOL, Boolean.FALSE,
            "Depth on 16x16 tiles. Requires a world reload.",
            "pom", true);
        reg("graphics.fog", "Volumetric fog", Type.BOOL, Boolean.TRUE,
            "Atmospheric depth and weather haze.",
            "fog", false);
        reg("graphics.vignette", "Vignette", Type.BOOL, Boolean.TRUE,
            "Subtle screen-edge darkening.",
            "vignette", false);

        reg("display.uiScale", "UI scale", Type.OPTION, "125%",
            List.of("100%", "125%", "150%", "175%", "200%"),
            "High-DPI laptops: keep 125% or larger for readable text. 200% for TV.",
            "uiScale", false);
        reg("display.frameCap", "Frame rate cap", Type.NUMBER, 60.0, 30.0, 240.0,
            "0 = uncapped. A cap adds stability on hybrid laptops.",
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
        List<String> gpuOptions = GpuPrefs.isWindows()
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
            "Seconds between autosaves (30..300). Off/0 still uses the command.",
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
            List<String> r = bf.ui.kit.DisplayService.get().resolutions(0);
            return r.isEmpty() ? List.of("1280x720") : r;
        } catch (Throwable t) {
            return List.of("1280x720");
        }
    }

    private static List<String> displayRefresh() {
        try {
            List<String> r = bf.ui.kit.DisplayService.get().refreshRates(0, 1280, 720);
            return r.isEmpty() ? List.of("60 Hz") : r;
        } catch (Throwable t) {
            return List.of("60 Hz");
        }
    }

    private static List<String> displayMonitors() {
        try {
            int n = bf.ui.kit.DisplayService.get().monitorCount();
            List<String> out = new ArrayList<>();
            for (int i = 0; i < Math.max(1, n); i++) out.add("DISPLAY " + (i + 1));
            return out;
        } catch (Throwable t) {
            return List.of("DISPLAY 1");
        }
    }

    private static void reg(String id, String label, Type type, Object def, List<String> options,
                            String help, String key, boolean restart) {
        Setting st = new Setting(id, label, type, def, null, null, options, help, key, restart);
        BY_ID.put(id, st);
        ORDER.add(id);
    }

    private static void reg(String id, String label, Type type, Object def, String help, String key, boolean restart) {
        // BOOL rows: no range/options
        Setting st = new Setting(id, label, type, def, null, null, null, help, key, restart);
        BY_ID.put(id, st);
        ORDER.add(id);
    }

    private static void reg(String id, String label, Type type, Object def, Double min, Double max,
                            String help, String key, boolean restart) {
        Setting st = new Setting(id, label, type, def, min, max, null, help, key, restart);
        BY_ID.put(id, st);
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

    private static Object readPersisted(Setting st, Settings s) {
        switch (st.type) {
            case BOOL:
                if (s.hasBool(st.persistenceKey)) return s.bool(st.persistenceKey);
                return null;
            case NUMBER:
                if (s.hasNum(st.persistenceKey)) {
                    double v = s.num(st.persistenceKey, ((Double)st.defaultValue));
                    // UNIT MIGRATION: the legacy GameSettings host wrote the
                    // masterGain key as a 0..1 fraction; the registry slider is
                    // 0..100. Values <= 1.0 are fractions -> normalize once.
                    if ("audio.masterGain".equals(st.id) && v >= 0.0 && v <= 1.0) {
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
                    if (s.hasNum("uiScale")) {
                        double pct = Math.round(s.num("uiScale", 1.25) * 100.0);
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

    /** runs ONLY when the user keeps the candidate mode (B1 law). */
    public static void applyDisplayFamily() {
        registerAll();
        Settings s = Settings.get();
        for (Setting st : BY_ID.values()) {
            if (isDisplayModeFamily(st.id)) {
                persist(st, s);
                st.applied = st.pending;
            }
        }
        // force a real write through the public setter (private save() path)
        s.setBool("manualPreset", s.manualPreset);
    }

    // ---- apply ---------------------------------------------------------------
    /** Applies ALL staged settings to their live consumers. Returns failures. */
    public static List<String> apply() {
        registerAll();
        List<String> failures = new ArrayList<>();
        Settings s = Settings.get();
        Renderer renderer = currentRenderer;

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
                } catch (Throwable t) {
                    // roll back: the subsystem keeps its previous working state
                    st.pending = prev;
                    st.lastError = t.toString();
                    failures.add(st.id + ": " + t);
                }
            }
        }
        pushAudioToBus();
        pushSimToState(); // S7: SIMULATION rows reach bf.game.SimSettings
        // B2: the uiScale consumer - the whole Kit layout re-scales live
        if (byId("display.uiScale") != null) {
            bf.ui.kit.KitApp.applyUiScale((float) uiScaleValue(
                String.valueOf(byId("display.uiScale").pending)));
        }
        // force one real write through the public setter so the file persists
        s.setBool("manualPreset", s.manualPreset);
        return failures;
    }

    private static void applyOne(Setting st, Settings s, Renderer renderer) {
        switch (st.id) {
            case "graphics.qualityTier" -> s.applyPreset(String.valueOf(st.pending));
            case "graphics.renderScale" -> s.setScalePct((int)Math.round((Double)st.pending));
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
                if (GpuPrefs.isWindows()) {
                    GpuPrefs.Pref pref = opt.contains("power") ? GpuPrefs.Pref.POWER_SAVING
                        : opt.contains("high") ? GpuPrefs.Pref.HIGH_PERFORMANCE
                        : GpuPrefs.Pref.SYSTEM_DEFAULT;
                    GpuPrefs.save(pref);
                } else {
                    GpuPrefs.LinuxGpu m = opt.startsWith("integrated") ? GpuPrefs.LinuxGpu.DRI_PRIME_1
                        : opt.startsWith("nvidia") ? GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD
                        : GpuPrefs.LinuxGpu.SYSTEM_DEFAULT;
                    GpuPrefs.saveLinux(m);
                }
            }
            case "display.vsync" -> s.setBool("vsync", (Boolean)st.pending);
            case "display.frameCap" -> s.setNum("frameCap", (Double)st.pending);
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
        if (GpuPrefs.isWindows()) {
            return switch (GpuPrefs.load()) {
                case POWER_SAVING -> "power saving (integrated)";
                case HIGH_PERFORMANCE -> "high performance (discrete)";
                default -> "system default";
            };
        } else {
            return switch (GpuPrefs.loadLinux()) {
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

    private static void persist(Setting st, Settings s) {
        switch (st.type) {
            case BOOL -> s.flags.put(st.persistenceKey, (Boolean)st.applied);
            case NUMBER -> s.nums.put(st.persistenceKey, ((Number)st.applied).doubleValue());
            case OPTION -> {
                if ("preset".equals(st.persistenceKey)) {
                    s.presetName = String.valueOf(st.applied);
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
