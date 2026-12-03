package bf.gfx;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * STRATA Phase 9: GRAPHICS QUALITY PRESETS + persistent toggles.
 *
 * Playtest fix ("frame rate tanked severely in Phase 8"): every heavy feature
 * (RTGI, POM, SSR, shadows, render scale, render distance) is now a data
 * driven toggle bundled into LOW / MEDIUM / HIGH / ULTRA presets, persisted to
 * settings.json and applied instantly through the Renderer.Rtx seam.
 *
 * The Renderer polls this object once per frame (cheap field reads); preset
 * changes write through apply() into the live Rtx so nothing else changes.
 */
public final class Settings {
    private static final Path FILE = Path.of("settings.json");
    private static final Settings INSTANCE = new Settings();

    public static Settings get() { return INSTANCE; }

    public static final String[] PRESETS = {"low", "medium", "high", "ultra"};

    /** feature -> enabled. The preset only seeds these; individual toggles win. */
    final Map<String, Boolean> flags = new HashMap<>();
    /** G5.1: typed gameplay values (fov, exposure, sens, masterGain, radius, autosave,
     *  timeOfDay, ...) persisted beside the graphics flags. */
    final Map<String, Double> nums = new HashMap<>();
    /** render scale percent (50/67/77/100). */
    int scalePct = 100;

    private Settings() {
        loadedFromFile = Files.exists(FILE);
        load();
    }

    /** True when a settings.json was found on disk at construction. */
    public final boolean loadedFromFile;

    public boolean bool(String key) { return flags.getOrDefault(key, true); }

    public void set(String key, boolean v) {
        flags.put(key, v);
        markDirty();
        save();
    }

    public void set(String key, String v) {
        if ("scale".equals(key)) {
            try { scalePct = Math.max(50, Math.min(100, Integer.parseInt(v))); } catch (NumberFormatException ignored) { }
        }
        markDirty();
        save();
    }

    // ---- G5.1: typed gameplay persistence (all through GameSettings.setAndApply) ----

    public double num(String key, double def) { return nums.getOrDefault(key, def); }
    public boolean hasNum(String key) { return nums.containsKey(key); }
    public void setNum(String key, double v) { nums.put(key, v); markDirty(); save(); }
    public boolean hasBool(String key) { return flags.containsKey(key); }
    public void setBool(String key, boolean v) { flags.put(key, v); markDirty(); save(); }

    public int scalePct() { return scalePct; }

    public int presetIdx() {
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i].equals(presetName)) return i;
        return 1;   // default MEDIUM
    }

    // LAG FIX (Stage E): fresh installs default to MEDIUM (SSR+CSM+bloom at
    // 67% scale, NO ray-traced GI, NO POM). "high" turned RTGI+POM+SSR on for
    // every out-of-the-box boot - on integrated/mid GPUs that alone is a
    // 4-8 FPS experience. Users opt back up through the settings menu.
    public String presetName = "medium";

    /** True when no settings.json exists yet (fresh install defaults apply). */
    public boolean freshInstall() { return !loadedFromFile; }

    /** Next preset DOWN the ladder ("low" has nowhere to go: null). */
    public String stepDownName() {
        int i = presetIdx();
        return i > 0 ? PRESETS[i - 1] : null;
    }

    /** Cycles LOW -> MEDIUM -> HIGH -> ULTRA and applies. */
    public void cyclePreset() {
        int i = presetIdx();
        presetName = PRESETS[(i + 1) % PRESETS.length];
        applyPreset(presetName);
        markDirty();
        save();
    }

    /** Applies a named preset to the individual flags (software GL stays degraded). */
    public void applyPreset(String name) {
        presetName = name;
        markDirty();
        switch (name) {
            case "low" -> {
                flags.put("rtgi", false); flags.put("pom", false); flags.put("ssr", false);
                flags.put("shadows", false); flags.put("denoise", true); flags.put("bloom", false);
                scalePct = 50;
            }
            case "medium" -> {
                flags.put("rtgi", false); flags.put("pom", false); flags.put("ssr", true);
                flags.put("shadows", true); flags.put("denoise", true); flags.put("bloom", true);
                scalePct = 67;
            }
            case "high" -> {
                flags.put("rtgi", true); flags.put("pom", true); flags.put("ssr", true);
                flags.put("shadows", true); flags.put("denoise", true); flags.put("bloom", true);
                scalePct = 77;
            }
            default -> {   // ultra
                flags.put("rtgi", true); flags.put("pom", true); flags.put("ssr", true);
                flags.put("shadows", true); flags.put("denoise", true); flags.put("bloom", true);
                scalePct = 100;
            }
        }
    }

    /** Pushes the current flags into the live renderer settings. Returns true
     *  when the render scale changed (caller requests a resize). */
    public boolean apply(Renderer r) {
        Renderer.Rtx rtx = r.rtx;
        rtx.gi = bool("rtgi") ? (presetName.equals("ultra") ? 2 : 1) : 0;
        // software GL caps the voxel RT pass off entirely (playability)
        if (r.softwareGL) rtx.gi = 0;
        rtx.ssr = bool("ssr") && !r.softwareGL;
        rtx.shadows = bool("shadows");
        rtx.denoise = bool("denoise");
        rtx.bloom = bool("bloom");
        r.pom = bool("pom");
        boolean scaleChanged = rtx.renderScale != scalePct;
        rtx.renderScale = r.softwareGL ? 50 : scalePct;
        if (scaleChanged) r.requestResize();
        return scaleChanged;
    }

    /** True when a flag/preset changed since the last poll (Renderer picks it up). */
    public boolean dirty;

    private void markDirty() { dirty = true; }

    /** Per-frame hook from Renderer.render: applies pending changes instantly. */
    public void poll(Renderer r) {
        if (!dirty) return;
        dirty = false;
        apply(r);
    }

    // ------------------------------------------------------------------ persistence

    private void load() {
        try {
            if (Files.exists(FILE)) {
                JsonObject o = new Gson().fromJson(Files.readString(FILE), JsonObject.class);
                if (o != null) {
                    for (var e : o.entrySet()) {
                        if (e.getValue().isJsonPrimitive()) {
                            var p = e.getValue().getAsJsonPrimitive();
                            if (p.isBoolean()) flags.put(e.getKey(), p.getAsBoolean());
                            else if (p.isNumber()) {
                                if ("scalePct".equals(e.getKey())) scalePct = p.getAsInt();
                                else if ("renderDistance".equals(e.getKey())) flags.put("renderDistanceRd", p.getAsInt() > 0);
                                else nums.put(e.getKey(), p.getAsDouble());   // G5.1 gameplay values
                            } else if (p.isString() && "preset".equals(e.getKey())) presetName = p.getAsString();
                        }
                    }
                }
            }
        } catch (Exception ignored) { }
    }

    private void save() {
        try {
            JsonObject o = new JsonObject();
            for (var e : flags.entrySet()) o.addProperty(e.getKey(), e.getValue());
            for (var e : nums.entrySet()) o.addProperty(e.getKey(), e.getValue());   // G5.1
            o.addProperty("preset", presetName);
            o.addProperty("scalePct", scalePct);
            Files.writeString(FILE, new Gson().toJson(o));
        } catch (Exception ignored) { }
    }
}
