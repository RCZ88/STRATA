package bf.game;

import bf.gfx.Settings;

/**
 * GROUP 5 (G5.1) — the single settings choke point.
 *
 * Every settings widget click, every /gamemode command and every boot-time
 * restore funnels through {@link #setAndApply}, which does the three things
 * the playtest demanded in ONE call, in the SAME frame:
 *
 *   1. mutates the backing value (the live session objects, via {@link Live});
 *   2. persists it to settings.json (typed keys, survives restart);
 *   3. refreshes the widget's on-screen display label (the Settings panel
 *      rebuilds its rows from live state every frame, so the label follows
 *      the moment the live value flips).
 *
 * Before G5.1 FOV / exposure / sensitivity / master volume / view distance /
 * game mode / time / autosave / invert-Y / step-assist were SESSION-ONLY —
 * a restart threw every "applied" setting away. They all persist now.
 */
public final class GameSettings {
    private GameSettings() { }

    /** The live-session mutation surface (Main wires the real objects at boot). */
    public interface Live {
        float fov();                 void fov(float v);
        float exposure();            void exposure(float v);
        float sensitivity();         void sensitivity(float v);
        float masterGain();          void masterGain(float v);
        int radius();                void radius(int v);
        boolean creative();          void creative(boolean v);
        boolean invertY();           void invertY(boolean v);
        boolean stepAssist();        void stepAssist(boolean v);
        int autosaveSec();           void autosaveSec(int v);
        double timeOfDay();          void timeOfDay(double v);
    }

    /** Default live target: a plain POJO (used by headless tests and as a boot fallback). */
    public static final class SimpleLive implements Live {
        public float fov = 70, exposure = 1.0f, sensitivity = 1.0f, masterGain = 1.0f;
        public int radius = 8, autosaveSec = 60;
        public boolean creative, invertY, stepAssist = true;
        public double timeOfDay;
        @Override public float fov() { return fov; }                 @Override public void fov(float v) { fov = v; }
        @Override public float exposure() { return exposure; }        @Override public void exposure(float v) { exposure = v; }
        @Override public float sensitivity() { return sensitivity; }  @Override public void sensitivity(float v) { sensitivity = v; }
        @Override public float masterGain() { return masterGain; }   @Override public void masterGain(float v) { masterGain = v; }
        @Override public int radius() { return radius; }              @Override public void radius(int v) { radius = v; }
        @Override public boolean creative() { return creative; }     @Override public void creative(boolean v) { creative = v; }
        @Override public boolean invertY() { return invertY; }        @Override public void invertY(boolean v) { invertY = v; }
        @Override public boolean stepAssist() { return stepAssist; } @Override public void stepAssist(boolean v) { stepAssist = v; }
        @Override public int autosaveSec() { return autosaveSec; }   @Override public void autosaveSec(int v) { autosaveSec = v; }
        @Override public double timeOfDay() { return timeOfDay; }    @Override public void timeOfDay(double v) { timeOfDay = v; }
    }

    private static volatile Live live = new SimpleLive();

    /** Main binds the real object graph once at boot (before the first frame). */
    public static void bind(Live l) { live = l == null ? new SimpleLive() : l; }

    public static Live live() { return live; }

    // -------------------------------------------------------------- the choke point

    /**
     * Applies + persists one typed setting. Returns true when the key is known.
     * Values are clamped to the same ranges the UI sliders enforce.
     */
    public static boolean setAndApply(String key, Object value) {
        switch (key) {
            case "fov" -> {
                float v = clampf(toDouble(value), 55, 110);
                live.fov(v); Settings.get().setNum("fov", v);
            }
            case "exposure" -> {
                float v = (float) Math.round(clampf(toDouble(value), 0.30f, 3.00f) * 100) / 100f;
                live.exposure(v); Settings.get().setNum("exposure", v);
            }
            case "sens" -> {
                float v = (float) Math.round(clampf(toDouble(value), 0.25f, 3.00f) * 100) / 100f;
                live.sensitivity(v); Settings.get().setNum("sens", v);
            }
            case "masterGain" -> {
                float v = clampf(toDouble(value), 0, 1);
                live.masterGain(v); Settings.get().setNum("masterGain", v);
            }
            case "radius" -> {
                int v = (int) Math.round(clampf(toDouble(value), 2, 16));
                live.radius(v); Settings.get().setNum("radius", v);
            }
            case "gamemode" -> {
                boolean v = toBoolean(value);
                live.creative(v); Settings.get().setBool("gamemode", v);
            }
            case "invertY" -> {
                boolean v = toBoolean(value);
                live.invertY(v); Settings.get().setBool("invertY", v);
            }
            case "stepAssist" -> {
                boolean v = toBoolean(value);
                live.stepAssist(v); Settings.get().setBool("stepAssist", v);
            }
            case "autosave" -> {
                int v = (int) Math.round(toDouble(value));
                live.autosaveSec(v); Settings.get().setNum("autosave", v);
            }
            case "timeOfDay" -> {
                double v = clampd(toDouble(value), 0, 1);
                live.timeOfDay(v); Settings.get().setNum("timeOfDay", v);
            }
            default -> { return false; }
        }
        return true;
    }

    /** Boot restore: pushes every persisted value through the live surface. */
    public static void loadAndApply() {
        Settings s = Settings.get();
        if (s.hasNum("fov")) setAndApply("fov", s.num("fov", 70));
        if (s.hasNum("exposure")) setAndApply("exposure", s.num("exposure", 1));
        if (s.hasNum("sens")) setAndApply("sens", s.num("sens", 1));
        if (s.hasNum("masterGain")) setAndApply("masterGain", s.num("masterGain", 1));
        // radius/gamemode/autosave restore WITHOUT forcing them over a loaded
        // save (a save's world radius + mode win); timeOfDay restores only if no save.
        if (s.hasBool("invertY")) setAndApply("invertY", s.bool("invertY") ? Boolean.TRUE : Boolean.FALSE);
        if (s.hasBool("stepAssist")) setAndApply("stepAssist", s.bool("stepAssist") ? Boolean.TRUE : Boolean.FALSE);
    }

    // ------------------------------------------------------------------ helpers

    private static double toDouble(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof Boolean b) return b ? 1 : 0;
        try { return Double.parseDouble(String.valueOf(v)); } catch (Exception e) { return 0; }
    }

    private static boolean toBoolean(Object v) {
        if (v instanceof Boolean b) return b;
        if (v instanceof Number n) return n.doubleValue() != 0;
        return Boolean.parseBoolean(String.valueOf(v));
    }

    private static float clampf(double v, float lo, float hi) { return Math.max(lo, Math.min(hi, (float) v)); }
    private static double clampd(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
