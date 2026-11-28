package bf.game;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * STRATA Phase 8/9: keybind CONFIGURATION LAYER (Linux Ctrl+Space fix).
 *
 * Problem (playtest report): on Linux desktops with an IME (IBus/Fcitx on
 * Fedora), Ctrl+Space is a reserved OS-level input-method switch - the keypress
 * is stolen from the game and kicks the player out.
 *
 * PHASE 9 ROOT FIX: sprint's default was STILL LEFT_CONTROL, so every
 * sprint+jump chord pressed Ctrl+Space - the exact OS steal. ALL Control
 * chords are now purged from the defaults entirely:
 *   sprint  = LEFT_SHIFT (secondary LEFT_ALT / double-tap W)
 *   sneak  = C
 *   jump   = SPACE (jumpLatch armed for IME-swallowed releases)
 * Nothing gameplay-facing defaults to Ctrl, so no default chord can collide
 * with IBus/anything the OS owns. Remapping stays available through
 * /keybind + the ESC menu REBIND page.
 */
public final class Keybinds {

    /** Named action -> GLFW keycode (GLFW names, editable). */
    private static final Map<String, Integer> BINDS = new HashMap<>();

    static {
        setDefault("jump", org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE);
        setDefault("sneak", org.lwjgl.glfw.GLFW.GLFW_KEY_C);            // Phase 9: C (Shift stays free)
        setDefault("sprint", org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT);  // Phase 9: NEVER Ctrl by default
        setDefault("sprintAlt", org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT); // Linux-safe sprint alt
        setDefault("dodge", org.lwjgl.glfw.GLFW.GLFW_KEY_Q);
        setDefault("lantern", org.lwjgl.glfw.GLFW.GLFW_KEY_L);
        setDefault("rotate", org.lwjgl.glfw.GLFW.GLFW_KEY_R);           // Phase 9: rotate held shape
        setDefault("shape", org.lwjgl.glfw.GLFW.GLFW_KEY_G);            // Phase 9: cycle shape form
        setDefault("stepAssist", org.lwjgl.glfw.GLFW.GLFW_KEY_X);       // Phase 9: moved off G
        load();
        // Phase 9 hard scrub: a legacy keybinds.json on disk can still carry the
        // old Ctrl sprint default - refuse ANY Control key as a movement default
        for (String act : new String[]{"sprint", "sprintAlt", "sneak", "jump", "dodge"}) {
            int k = BINDS.getOrDefault(act, 0);
            if (k == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL || k == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL) {
                BINDS.put(act, act.equals("sneak") ? org.lwjgl.glfw.GLFW.GLFW_KEY_C
                        : act.equals("sprint") ? org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT
                        : act.equals("sprintAlt") ? org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT
                        : org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE);
            }
        }
    }

    private static void setDefault(String action, int key) {
        BINDS.putIfAbsent(action, key);
    }

    /** Live keycode for an action (GLFW_KEY_UNKNOWN when unset). */
    public static int key(String action) {
        return BINDS.getOrDefault(action, org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN);
    }

    /** Linux-safe sprint test: primary OR alternate sprint key. */
    public static boolean sprintHeld(long window) {
        return org.lwjgl.glfw.GLFW.glfwGetKey(window, key("sprint")) == org.lwjgl.glfw.GLFW.GLFW_PRESS
                || org.lwjgl.glfw.GLFW.glfwGetKey(window, key("sprintAlt")) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
    }

    public static boolean jumpHeld(long window) {
        return org.lwjgl.glfw.GLFW.glfwGetKey(window, key("jump")) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
    }

    public static boolean sneakHeld(long window) {
        return org.lwjgl.glfw.GLFW.glfwGetKey(window, key("sneak")) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
    }

    /** Remaps an action; returns false for unknown action or key name. */
    public static boolean remap(String action, String glfwKeyName) {
        if (!BINDS.containsKey(action)) return false;
        int code = glfwKeyCode(glfwKeyName);
        if (code == org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN) return false;
        BINDS.put(action, code);
        save();
        return true;
    }

    public static Map<String, Integer> all() { return BINDS; }

    /** Human-readable key name for a bind value. */
    public static String keyName(int glfwCode) {
        String n = org.lwjgl.glfw.GLFW.glfwGetKeyName(glfwCode, 0);
        if (n != null) return n.toUpperCase();
        String f = null;
        try {
            for (var fld : org.lwjgl.glfw.GLFW.class.getFields()) {
                if (fld.getName().startsWith("GLFW_KEY_") && fld.getType() == int.class && fld.getInt(null) == glfwCode) {
                    f = fld.getName().substring(9);
                    break;
                }
            }
        } catch (Exception ignored) { }
        return f != null ? f : ("#" + glfwCode);
    }

    /** Human-readable key name for a bind value. */
    public static String nameOf(int glfwCode) { return keyName(glfwCode); }

    /** Resolves "SPACE", "LEFT_ALT", "R"... to a GLFW keycode. */
    public static int glfwKeyCode(String name) {
        String n = name.trim().toUpperCase();
        String prefixed = "GLFW_KEY_" + n;
        try {
            for (var f : org.lwjgl.glfw.GLFW.class.getFields()) {
                if (f.getName().equals(prefixed) && f.getType() == int.class)
                    return f.getInt(null);
            }
        } catch (Exception ignored) { }
        return org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN;
    }

    // ------------------------------------------------------------------ persistence

    private static final Path FILE = Path.of("keybinds.json");

    /** Loads keybinds.json (disk) if present - merged over the defaults. */
    static void load() {
        try {
            if (Files.exists(FILE)) {
                String json = Files.readString(FILE);
                com.google.gson.JsonObject o = new com.google.gson.Gson().fromJson(json, com.google.gson.JsonObject.class);
                if (o != null)
                    for (var e : o.entrySet())
                        if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber())
                            BINDS.put(e.getKey(), e.getValue().getAsInt());
            }
        } catch (Exception ignored) { /* defaults stay */ }
    }

    /** Persists the current binds to keybinds.json. */
    public static void save() {
        try {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            for (var e : BINDS.entrySet()) o.addProperty(e.getKey(), e.getValue());
            Files.writeString(FILE, new com.google.gson.Gson().toJson(o));
        } catch (Exception ignored) { }
    }
}
