package bf.game;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * STRATA PHASE 2: the KEYBIND MANAGER - every player input in one place.
 *
 * PHASE 2 (rebindable controls architecture): a logical {@link InputAction}
 * enum maps onto GLFW key/mouse codes, persisted to controls.json (the legacy
 * keybinds.json still loads), with duplicate-conflict detection, reset-to-
 * defaults and Linux-safe defaults (no Ctrl chords anywhere - Ctrl+Space is
 * the IBus/Fcitx IME steal). Gameplay code queries {@link #key(InputAction)}
 * / the held() helpers - ZERO hardcoded GLFW key checks remain in gameplay
 * code (the pre-Phase-9 fix history is kept below).
 */
public final class Keybinds {

    /**
     * Every logical player input. MOUSE actions carry GLFW mouse-button codes;
     * everything else GLFW_KEY_* codes (both stored in one map - GLFW code
     * space keeps them disjoint).
     */
    public enum InputAction {
        // movement
        FORWARD("W"), BACK("S"), LEFT("A"), RIGHT("D"),
        JUMP("SPACE"), SNEAK("C"), SPRINT("LEFT_SHIFT"), SPRINT_ALT("RIGHT_SHIFT"),
        DODGE("Q"), STEP_ASSIST("O"),   // G5.3: step-assist moved X -> O (X is now EXIT-BUILD-MODE)
        // interaction
        ATTACK("MOUSE_LEFT"), USE("MOUSE_RIGHT"), PICK("MOUSE_MIDDLE"),
        INVENTORY("E"), CONSOLE("T"), PAUSE("ESC"),
        // PHASE 10 combat kit: parry/block (tap vs hold the same key) + the
        // field heal channel
        BLOCK("B"), HEAL("N"),
        // gear / modes
        // G2.5 + G3.1: the shape workflow is EXPLICIT - V (or G) cycles the
        // chisel form, R rotates it. The old LEFT_ALT sprint alias overlapped
        // the ALT pointer-toggle (tap-alt frees the cursor) - sprint-alt now
        // lives on RIGHT_SHIFT. VISOR moved V -> K to free V for shapes.
        LANTERN("L"), ROTATE("R"), SHAPE("G"), SHAPE_ALT("V"), FLY("F"), GAMEMODE("M"), VISOR("K"),
        REWIND("Z"),
        // G5.3: explicit build/shape-mode EXIT (resets to CUBE + clears height offset)
        SHAPE_EXIT("X"), HEIGHT_STEP("Y"),
        // hotbar
        SLOT_1("1"), SLOT_2("2"), SLOT_3("3"), SLOT_4("4"), SLOT_5("5"),
        SLOT_6("6"), SLOT_7("7"), SLOT_8("8"), SLOT_9("9"),
        // debug / UI toggles
        DEBUG_OVERLAY("F3"), PROFILER("F4"), PERF_DUMP("F9"), DEBUG_VIEW("F10"),
        CULL("F5"), HIDE_HUD("F1"), SCREENSHOT("F2"), FULLSCREEN("F11"),
        TRACE("F8"), REGISTRY_RELOAD("F6"), REGISTRY_SAVE("F7");

        /** Display name (defaults to the enum name). */
        public final String display;
        /** Default key name (resolved to a GLFW code at boot). */
        public final String defaultKeyName;

        InputAction(String def) {
            this.display = name().replace('_', ' ');
            this.defaultKeyName = def;
        }
    }

    /** Legacy action aliases used by the pre-Phase-2 keybinds.json. */
    private static final Map<String, String> LEGACY_ALIASES = Map.of(
            "jump", "JUMP", "sneak", "SNEAK", "sprint", "SPRINT", "sprintAlt", "SPRINT_ALT",
            "dodge", "DODGE", "lantern", "LANTERN", "rotate", "ROTATE", "shape", "SHAPE",
            "stepAssist", "STEP_ASSIST");

    // ---------------------------------------------------------------- GLFW code table (natives-free)

    /** GLFW key codes as pure literals - referencing GLFW fields reflects the
     *  GLFW class and triggers its native library load; the table keeps this
     *  class loadable on headless JVMs without LWJGL natives (tests, tools). */
    private static final java.util.LinkedHashMap<String, Integer> GLFW_CODES = new java.util.LinkedHashMap<>();

    private static void put(String name, int code) { GLFW_CODES.put(name, code); }

    static {
        put("SPACE", 32); put("APOSTROPHE", 39); put("COMMA", 44); put("MINUS", 45);
        put("PERIOD", 46); put("SLASH", 47);
        for (int i = 0; i <= 9; i++) put("" + i, 48 + i);
        for (char c = 'A'; c <= 'Z'; c++) put("" + c, 65 + c - 'A');
        put("LEFT_BRACKET", 91); put("BACKSLASH", 92); put("RIGHT_BRACKET", 93); put("GRAVE_ACCENT", 96);
        // PHASE 10 input repair: GLFW control keys are 256+, NOT their ASCII
        // codes (an old build wrote ESC=27 / TAB=259 / BACKSPACE=258 - ESC was
        // bound to a dead value so the menu never opened and the mouse pointer
        // could never be released). These are the real GLFW codes:
        put("ESCAPE", 256); put("ESC", 256); put("ENTER", 257); put("TAB", 258); put("BACKSPACE", 259);
        put("INSERT", 260); put("DELETE", 261); put("RIGHT", 262); put("LEFT", 263);
        put("DOWN", 264); put("UP", 265); put("PAGE_UP", 266); put("PAGE_DOWN", 267);
        put("HOME", 268); put("END", 269);
        put("CAPS_LOCK", 280); put("SCROLL_LOCK", 281); put("NUM_LOCK", 282);
        put("PRINT_SCREEN", 283); put("PAUSE", 284);
        for (int i = 1; i <= 12; i++) put("F" + i, 289 + i);
        for (int i = 0; i <= 9; i++) put("KP_" + i, 320 + i);
        put("KP_DECIMAL", 330); put("KP_DIVIDE", 331); put("KP_MULTIPLY", 332);
        put("KP_SUBTRACT", 333); put("KP_ADD", 334); put("KP_ENTER", 335); put("KP_EQUAL", 336);
        put("LEFT_SHIFT", 340); put("LEFT_CONTROL", 341); put("LEFT_ALT", 342); put("LEFT_SUPER", 343);
        put("RIGHT_SHIFT", 344); put("RIGHT_CONTROL", 345); put("RIGHT_ALT", 346); put("RIGHT_SUPER", 347);
        put("SEMICOLON", 59); put("EQUAL", 61); put("MOUSE_LEFT", 0); put("MOUSE_RIGHT", 1); put("MOUSE_MIDDLE", 2);
    }

    /** InputAction name -> GLFW keycode. */
    private static final Map<String, Integer> BINDS = new TreeMap<>();
    /** File the binds persist to (PHASE 2: controls.json). */
    private static final Path FILE = Path.of("controls.json");
    private static final Path LEGACY_FILE = Path.of("keybinds.json");

    static {
        for (InputAction a : InputAction.values())
            setDefault(a);
        load();
        // PHASE 10 scrub A: a controls.json written by a pre-fix build carries
        // ESC as ASCII 27. 27 is not a valid GLFW key code at all (GLFW keys
        // are 32..96 for printables and 256+ for control keys), so ANY bind
        // holding 27 is the dead ESC - remap it to the real Escape (256). This
        // is what restores "ESC opens the menu and frees the mouse pointer"
        // for every existing save without touching the file by hand.
        for (var e : BINDS.entrySet())
            if (e.getValue() == 27) e.setValue(256);
        // G2.5 scrub: a legacy controls.json can carry the old LEFT_ALT
        // sprint-alt (342) - it collides with the ALT pointer-toggle. Move it
        // to RIGHT_SHIFT (344). Same pass: a legacy VISOR on V (86) moves to
        // K (75) so V stays the explicit shape-cycle key.
        if (BINDS.getOrDefault("SPRINT_ALT", 0) == 342) BINDS.put("SPRINT_ALT", 344);
        if (BINDS.getOrDefault("VISOR", 0) == 86) BINDS.put("VISOR", 75);
        // G5.3 scrub: a legacy controls.json carries STEP_ASSIST on the old X
        // (88) - X is now the explicit EXIT-BUILD-MODE key. Move legacy X to
        // the new O default; also drop any legacy STEP_ASSIST/O collision.
        if (BINDS.getOrDefault("STEP_ASSIST", 0) == 88) BINDS.put("STEP_ASSIST", 79);
        if (BINDS.getOrDefault("STEP_ASSIST", 0) == 79 && BINDS.getOrDefault("HEIGHT_STEP", 0) == 79)
            BINDS.put("HEIGHT_STEP", 89);   // Y (89) wins if both would land on O
        // Phase 9 hard scrub (kept): a legacy keybinds.json can still carry the
        // old Ctrl sprint default - refuse ANY Control key as a movement default
        for (String act : new String[]{"SPRINT", "SPRINT_ALT", "SNEAK", "JUMP", "DODGE"}) {
            int k = BINDS.getOrDefault(act, 0);
            if (k == 341 || k == 345) {
                BINDS.put(act, act.equals("SNEAK") ? 67
                        : act.equals("SPRINT") ? 340
                        : act.equals("SPRINT_ALT") ? 342
                        : 32);
            }
        }
    }

    private static void setDefault(InputAction a) {
        int code = glfwKeyCode(a.defaultKeyName);
        BINDS.putIfAbsent(a.name(), code != -1
                ? code : -1);
    }

    // ---------------------------------------------------------------- queries (gameplay-facing API)

    /** GLFW keycode bound to a logical action. */
    public static int key(InputAction action) {
        return BINDS.getOrDefault(action.name(), -1);
    }

    /** Legacy string-name lookup ("sprint", "SPRINT" both resolve). */
    public static int key(String action) {
        String canon = LEGACY_ALIASES.getOrDefault(action.toLowerCase(), action.toUpperCase());
        return BINDS.getOrDefault(canon, -1);
    }

    /** Live key state for an action (keyboard or mouse - the same GLFW space). */
    public static boolean held(long window, InputAction action) {
        int k = key(action);
        if (k == -1) return false;
        if (k == 0 || k == 1 || k == 2)   // GLFW mouse buttons
            return org.lwjgl.glfw.GLFW.glfwGetMouseButton(window, k) == 1;   // GLFW_PRESS
        return org.lwjgl.glfw.GLFW.glfwGetKey(window, k) == 1;   // GLFW_PRESS
    }

    /** True when this GLFW event key is the bound key for the action. */
    public static boolean is(InputAction action, int eventKey) {
        return key(action) == eventKey;
    }

    /** Linux-safe sprint test: primary OR alternate sprint key. */
    public static boolean sprintHeld(long window) {
        return held(window, InputAction.SPRINT) || held(window, InputAction.SPRINT_ALT);
    }

    public static boolean jumpHeld(long window) { return held(window, InputAction.JUMP); }
    public static boolean sneakHeld(long window) { return held(window, InputAction.SNEAK); }

    // ---------------------------------------------------------------- rebinding

    /** Remaps an action; returns false for unknown action/key. */
    public static boolean remap(String action, String glfwKeyName) {
        String canon = LEGACY_ALIASES.getOrDefault(action.toLowerCase(), action.toUpperCase());
        if (!BINDS.containsKey(canon)) return false;
        int code = glfwKeyCode(glfwKeyName);
        if (code == -1) return false;
        BINDS.put(canon, code);
        save();
        return true;
    }

    /** Remaps an InputAction (the REBIND page path). */
    public static boolean remap(InputAction action, int glfwCode) {
        BINDS.put(action.name(), glfwCode);
        save();
        return true;
    }

    /** Reset every action to its default (the "RESET TO DEFAULTS" button). */
    public static void resetDefaults() {
        BINDS.clear();
        for (InputAction a : InputAction.values())
            BINDS.put(a.name(), glfwKeyCode(a.defaultKeyName));
        save();
    }

    /** All actions with their current keycodes (rebind page + /keybind list). */
    public static Map<String, Integer> all() { return BINDS; }

    /**
     * Duplicate-conflict detection for the REBIND page: every action whose
     * current key is bound to ANOTHER action too (two actions on one key is
     * allowed by GLFW but almost never intended - the UI flags them).
     */
    public static List<InputAction> conflicts() {
        List<InputAction> out = new ArrayList<>();
        Map<Integer, Integer> byKey = new HashMap<>();
        for (InputAction a : InputAction.values()) {
            int k = key(a);
            if (k == -1) continue;
            byKey.merge(k, 1, Integer::sum);
        }
        for (InputAction a : InputAction.values()) {
            int k = key(a);
            if (k != -1 && byKey.getOrDefault(k, 0) > 1)
                out.add(a);
        }
        return out;
    }

    /** Human-readable key name for a bind value (table-driven, natives-free). */
    public static String keyName(int glfwCode) {
        if (glfwCode == 0) return "MOUSE LEFT";
        if (glfwCode == 1) return "MOUSE RIGHT";
        if (glfwCode == 2) return "MOUSE MIDDLE";
        for (var e : GLFW_CODES.entrySet())
            if (e.getValue() == glfwCode) {
                String n = e.getKey();
                if (n.startsWith("LEFT_") || n.startsWith("RIGHT_")) return n.replace('_', ' ');
                return n;
            }
        return "#" + glfwCode;
    }

    /** Human-readable key name for a bind value. */
    public static String nameOf(int glfwCode) { return keyName(glfwCode); }

    /** Resolves "SPACE", "LEFT_ALT", "R", "MOUSE_LEFT"... to a GLFW keycode. */
    public static int glfwKeyCode(String name) {
        if (name == null) return -1;
        String n = name.trim().toUpperCase();
        if (n.equals("MOUSE_LEFT") || n.equals("LMB")) return 0;
        if (n.equals("MOUSE_RIGHT") || n.equals("RMB")) return 1;
        if (n.equals("MOUSE_MIDDLE") || n.equals("MMB")) return 2;
        Integer c = GLFW_CODES.get(n);
        return c != null ? c : -1;
    }

    // ---------------------------------------------------------------- persistence

    /** Loads controls.json (PHASE 2), then the legacy keybinds.json, over defaults. */
    static void load() {
        try {
            if (Files.exists(FILE)) {
                String json = Files.readString(FILE);
                com.google.gson.JsonObject o = new com.google.gson.Gson().fromJson(json, com.google.gson.JsonObject.class);
                if (o != null)
                    for (var e : o.entrySet())
                        if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber())
                            BINDS.put(e.getKey(), e.getValue().getAsInt());
            } else if (Files.exists(LEGACY_FILE)) {
                String json = Files.readString(LEGACY_FILE);
                com.google.gson.JsonObject o = new com.google.gson.Gson().fromJson(json, com.google.gson.JsonObject.class);
                if (o != null)
                    for (var e : o.entrySet()) {
                        if (!e.getValue().isJsonPrimitive() || !e.getValue().getAsJsonPrimitive().isNumber()) continue;
                        String canon = LEGACY_ALIASES.getOrDefault(e.getKey(), e.getKey().toUpperCase());
                        if (BINDS.containsKey(canon)) BINDS.put(canon, e.getValue().getAsInt());
                    }
            }
        } catch (Exception ignored) { /* defaults stay */ }
    }

    /** Persists the current binds to controls.json. */
    public static void save() {
        try {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            for (var e : BINDS.entrySet()) o.addProperty(e.getKey(), e.getValue());
            Files.writeString(FILE, new com.google.gson.Gson().toJson(o));
        } catch (Exception ignored) { }
    }

    private Keybinds() { }
}
