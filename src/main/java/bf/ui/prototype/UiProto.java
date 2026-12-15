package bf.ui.prototype;

import bf.gfx.Shader;
import bf.gfx.Ui2D;

/**
 * R13 UI PROTOTYPE COORDINATOR.
 *
 * Mounts either UI candidate (rml | kit) inside the ACTUAL game loop:
 *  - boots after the renderer/hud exist (GL context current);
 *  - owns the modal role the pause menu normally owns (cursor free,
 *    gameplay input suspended);
 *  - routes InputController events to the active candidate;
 *  - renders the candidate on top of the live frame;
 *  - records the cross-candidate measurements (directive 2.2).
 *
 * The SAME ten screens must exist on both candidates:
 *   main_menu, pause_menu, graphics, display, audio, inventory, armor,
 *   confirm, tooltip, keybind.
 *
 * This class deliberately contains ZERO visual styling of its own: the
 * candidates own their documents and styles; UiProto only draws the dim
 * veil behind the active screen (the game world stays visible underneath).
 */
public final class UiProto {
    public enum Mode {
        OFF, RML, KIT, PRODUCTION
    }

    public static final String[] SCREENS = {
        "main_menu", "pause_menu", "graphics", "display", "audio",
        "inventory", "armor", "confirm", "tooltip", "keybind",
    };

    private static Mode mode = Mode.OFF;
    private static boolean active;
    private static Ui2D veil;
    private static int fbW = 1280, fbH = 720;

    // ---- cross-candidate measurements --------------------------------------
    public static volatile long lastDownNanos;    // set on mouseDown dispatch
    public static volatile long lastActionNanos;  // set when a candidate action fired

    private UiProto() {
    }

    /** CLI:
     *   --ui-prototype=rml|kit : the R13 comparison harness mode (screens use
     *                            demo bindings; captured by GLGate uiproto).
     *   --legacy-ui            : ROLLBACK - the pre-R13 Menu UI (Menu.java).
     *   (default)              : PRODUCTION - the UiKit screens wired to the
     *                            SettingsRegistry and live game services. */
    public static void parseArgs(String[] args) {
        mode = Mode.PRODUCTION;
        for (String a : args) {
            if (a != null && a.startsWith("--ui-prototype=")) {
                String v = a.substring(a.indexOf('=') + 1).trim().toLowerCase(java.util.Locale.ROOT);
                if ("rml".equals(v)) {
                    mode = Mode.RML;
                } else if ("kit".equals(v)) {
                    mode = Mode.KIT;
                }
            }
            if ("--legacy-ui".equals(a)) {
                mode = Mode.OFF;
            }
        }
    }

    /** Extra control for the deterministic capture harness. */
    public static void setMode(Mode m) {
        mode = m;
    }

    public static Mode mode() {
        return mode;
    }

    public static boolean enabled() {
        return mode != Mode.OFF;
    }

    public static boolean active() {
        return enabled() && active;
    }

    public static void boot(int width, int height) {
        if (!enabled()) {
            return;
        }
        fbW = width;
        fbH = height;
        if (mode == Mode.RML) {
            RmlHost.boot(width, height, 1.0F);
            active = RmlHost.booted();
        } else {
            KitHost.boot(width, height, 1.0F);
            active = KitHost.booted();
        }
        if (active && mode == Mode.PRODUCTION) {
            // production boots into the pause menu role (the game starts
            // straight into the world; ESC opens this)
            showScreen("pause_menu");
        } else if (active) {
            showScreen("main_menu");
        }
    }

    public static void showScreen(String screen) {
        if (mode == Mode.RML) {
            RmlHost.show(screen);
        } else {
            KitHost.show(screen);
        }
    }

    public static void close() {
        active = false;
    }

    public static void open() {
        if (!enabled()) {
            return;
        }
        active = true;
        showScreen("pause_menu");
    }

    public static void update(float dt) {
        if (mode == Mode.RML) {
            RmlHost.update(dt);
        } else {
            KitHost.update(dt);
        }
    }

    /** Draws the veil behind the screen, then the screen itself. */
    public static void render() {
        if (!active) {
            return;
        }
        try {
            if (veil == null) {
                veil = new Ui2D(new Shader("hud"));
            }
            veil.begin(fbW, fbH);
            // darkened live world behind the menu (matches Menu's veil)
            veil.rect(0.0F, 0.0F, (float)fbW, (float)fbH, 0.012F, 0.016F, 0.023F, 0.62F);
            veil.end();
        } catch (Throwable t) {
            System.err.println("[ui-proto] veil render failed: " + t);
        }
        if (mode == Mode.RML) {
            RmlHost.render();
        } else {
            KitHost.render();
        }
    }

    public static void resize(int w, int h) {
        fbW = w;
        fbH = h;
        if (mode == Mode.RML) {
            RmlHost.resize(w, h);
        } else {
            KitHost.resize(w, h);
        }
    }

    public static void shutdown() {
        if (mode == Mode.RML) {
            RmlHost.shutdown();
        } else {
            KitHost.shutdown();
        }
        active = false;
    }

    // ---- input dispatch (every call from the game input thread == main) ----
    public static boolean mouseMove(float x, float y) {
        if (!active) {
            return false;
        }
        if (mode == Mode.RML) {
            RmlHost.mouseMove((int)x, (int)y);
        } else {
            KitHost.mouseMove(x, y);
        }
        return true;
    }

    public static boolean mouseDown(int button) {
        if (!active) {
            return false;
        }
        lastDownNanos = System.nanoTime();
        if (mode == Mode.RML) {
            RmlHost.mouseDown(button);
        } else {
            KitHost.mouseDown(button);
        }
        return true;
    }

    public static boolean mouseUp(int button) {
        if (!active) {
            return false;
        }
        if (mode == Mode.RML) {
            RmlHost.mouseUp(button);
        } else {
            KitHost.mouseUp(button);
        }
        return true;
    }

    public static boolean scroll(int delta) {
        if (!active) {
            return false;
        }
        if (mode == Mode.RML) {
            RmlHost.scroll(delta);
        } else {
            KitHost.scroll(delta);
        }
        return true;
    }

    public static boolean key(int glfwKey, int mods) {
        if (!active) {
            return false;
        }
        if (mode == Mode.RML) {
            return RmlHost.key(glfwKey, mods);
        }
        return KitHost.key(glfwKey, mods);
    }

    public static boolean text(int codepoint) {
        if (!active) {
            return false;
        }
        if (mode == Mode.RML) {
            RmlHost.text(String.valueOf(Character.toChars(codepoint)));
        } else {
            KitHost.text(codepoint);
        }
        return true;
    }

    // ---- action dispatch ------------------------------------------------------
    // Production: every id routes to a REAL consumer (SettingsRegistry staging,
    // SettingsRegistry.apply, the live Renderer, or the legacy Menu pages).
    // Prototype modes keep the identical id set so the comparison screenshots
    // and the production flows are one system, not two.
    public static void onAction(String doc, String id, long tNanos) {
        lastActionNanos = tNanos;
        String action = id.startsWith("btn-") ? id.substring(4) : id;

        if (mode == Mode.PRODUCTION) {
            switch (action) {
                case "continue", "resume" -> {
                    guardPendingChanges(() -> active = false);
                }
                case "new" -> {
                    if (host != null) {
                        host.regenerate(System.currentTimeMillis());
                    }
                    active = false;
                }
                case "settings", "psettings" -> showScreen("graphics");
                case "codex" -> openLegacy(bf.ui.Menu.Page.GUIDE);
                case "keybinds" -> openLegacy(bf.ui.Menu.Page.CONTROLS);
                case "quit", "savequit" -> showScreen("confirm");
                case "confirm-cancel" -> showScreen("pause_menu");
                case "confirm-discard" -> {
                    bf.gfx.SettingsRegistry.revert();
                    active = false;
                }
                case "tier-low" -> stageTier("low");
                case "tier-medium" -> stageTier("medium");
                case "tier-high" -> stageTier("high");
                case "tier-ultra" -> stageTier("ultra");
                case "tier-custom" -> {
                    // the tier selector shows CUSTOM once an individual row
                    // diverges from a named preset (the old manualPreset law)
                }
                case "reset-defaults" -> bf.gfx.SettingsRegistry.resetCategory("graphics.");
                case "apply-graphics", "apply-display", "apply-audio" -> {
                    java.util.List<String> failures = bf.gfx.SettingsRegistry.apply();
                    if (host != null) {
                        host.toastMsg(failures.isEmpty() ? "SETTINGS APPLIED"
                            : "APPLY FAILED: " + failures.get(0) + " (ROLLED BACK)");
                    }
                }
                case "cancel-display", "cancel-audio" -> {
                    bf.gfx.SettingsRegistry.revert();
                    showScreen("pause_menu");
                }
                case "reset-audio" -> bf.gfx.SettingsRegistry.resetCategory("audio.");
                default -> stageElement(action);
            }
            syncModelFromRegistry();
            return;
        }

        // comparison-harness demo semantics (unchanged behaviour parity)
        switch (action) {
            case "continue", "resume" -> {
                active = false;
            }
            case "new" -> showScreen("pause_menu");
            case "settings", "psettings" -> showScreen("graphics");
            case "codex" -> showScreen("tooltip");
            case "keybinds" -> showScreen("keybind");
            case "quit", "savequit" -> showScreen("confirm");
            case "confirm-cancel", "confirm-discard" -> showScreen("main_menu");
            case "tier-low", "tier-medium", "tier-high", "tier-ultra" -> {
                String tier = action.replace("tier-", "");
                setTier(tier);
            }
            case "tier-custom" -> setTier("custom");
            case "kb-forward", "kb-jump", "kb-sprint", "kb-inventory", "kb-pause", "kb-view" ->
                reboundKeyStub(doc, id);
            default -> {
                // harness/demo actions: no-op, recorded
            }
        }
    }

    private static void stageTier(String tier) {
        bf.gfx.SettingsRegistry.stage("graphics.qualityTier", tier);
        // presets stage coherently but apply immediately (live-safe path)
        bf.gfx.SettingsRegistry.apply();
    }

    /** settings-row element ids ("tog-shadows", "opt-qualityTier", ...) stage
     *  their setting; live-safe rows apply immediately, restart rows stay
     *  staged until APPLY (row help text says so). */
    private static void stageElement(String action) {
        // the KitHost activates the control and updates the MODEL; the model
        // write IS the staging input - registry reads it back in sync below
        String settingId = MODEL_TO_SETTING.get(action);
        if (settingId != null) {
            Object v = bf.ui.kit.KitDocument.MODEL.get(action);
            if (v != null && bf.gfx.SettingsRegistry.stage(settingId, v)) {
                bf.gfx.SettingsRegistry.apply(); // live-safe: immediate, with rollback
            }
        }
    }

    /** model path -> settings-registry id (the docs' binding names). */
    private static final java.util.Map<String, String> MODEL_TO_SETTING = java.util.Map.of(
        "renderScale", "graphics.renderScale",
        "shadows", "graphics.shadows",
        "masterVolume", "audio.masterGain",
        "preset", "graphics.qualityTier");

    private static void syncModelFromRegistry() {
        for (java.util.Map.Entry<String, String> e : MODEL_TO_SETTING.entrySet()) {
            bf.gfx.SettingsRegistry.Setting st = bf.gfx.SettingsRegistry.byId(e.getValue());
            if (st == null || st.applied == null) continue;
            Object v = st.applied;
            if (e.getValue().equals("audio.masterGain")) {
                v = Math.round(((Number)st.applied).doubleValue() * 100);
            }
            bf.ui.kit.KitDocument.MODEL.set(e.getKey(), v);
        }
    }

    private static void guardPendingChanges(Runnable close) {
        if (bf.gfx.SettingsRegistry.hasPendingChanges()) {
            showScreen("confirm");
        } else {
            close.run();
        }
    }

    private static void openLegacy(bf.ui.Menu.Page page) {
        // transition architecture: CODEX and CONTROLS keep their mature
        // hand-rolled screens; the production UI closes and hands the modal
        // role back (register: UiKit migration step for these two pages).
        active = false;
        if (menuBridge != null) {
            menuBridge.open();
            menuBridge.gotoPage(page);
        }
    }

    public interface LegacyMenuBridge {
        void open();

        void gotoPage(bf.ui.Menu.Page page);
    }

    private static LegacyMenuBridge menuBridge;

    public static void attachLegacyMenu(LegacyMenuBridge bridge) {
        menuBridge = bridge;
    }

    public interface ProdHost {
        void regenerate(long seed);

        void toastMsg(String msg);
    }

    private static ProdHost host;

    public static void attachHost(ProdHost h) {
        host = h;
    }

    private static void setTier(String tier) {
        // live two-way binding demonstration: the value flows into BOTH the
        // candidate's data model AND the real Settings object
        bf.gfx.Settings.get().applyPreset(tier.equals("custom") ? "high" : tier);
        RmlHost.setPreset(tier);
        KitHost.setPreset(tier);
    }

    private static void reboundKeyStub(String doc, String id) {
        System.out.println("[ui-proto] rebind request: " + doc + "#" + id + " (recorded, no remap in prototype)");
    }

    /** Microseconds from mouseDown to the candidate's action callback. */
    public static double lastInputLatencyMicros() {
        return (lastActionNanos - lastDownNanos) / 1000.0;
    }

    public static String report() {
        return mode == Mode.RML ? RmlHost.report() : KitHost.report();
    }
}
