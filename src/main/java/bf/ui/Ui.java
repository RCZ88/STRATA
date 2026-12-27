package bf.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

import bf.ui.kit.KitApp;

/**
 * R22 UI HOST FACADE - the one entry point the game (InputController, Main,
 * Screens) talks to. The production presentation is RmlUi 6
 * ({@link bf.ui.rml.RmlUi}); the previous KitApp host stays available as the
 * {@code --legacy-kit} rollback and is fully functional behind this same
 * facade. The shared controller layer ({@link bf.ui.prod.Screens}) NEVER
 * branches on the host: it writes view-model paths and calls this facade, so
 * there is exactly ONE source of truth for actions and bound data.
 *
 * Cursor-held item state, the notification (toast) feed and the display
 * confirm transaction live HERE (host-agnostic), because they are controller
 * state, not presentation state.
 */
public final class Ui {
    private Ui() {
    }

    public interface Host {
        boolean booted();

        boolean failed();

        String failure();

        boolean active();

        String current();

        int stackDepth();

        void show(String screen);

        void push(String screen);

        void pop();

        void close();

        void escape();

        void openPauseOrClose();

        void update(float dt);

        void render();

        void renderVeil();

        void clearTransientPointer();

        void mouseMove(float x, float y);

        void mouseDown(int button, int mods);

        void mouseUp(int button);

        boolean key(int glfwKey, int mods);

        void text(int codepoint);

        void scroll(int delta);

        void gamepadFocus(int dirKey);

        void gamepadActivate();

        void gamepadCancel();

        void gamepadTab(boolean forward);

        void gamepadTabGroup(int dir);

        void gamepadScroll(float dy);

        void onGamepad(boolean connected, String name);

        void resize(int w, int h);

        void setDpiRatio(float r);

        void beginDisplayConfirm();

        void finishDisplayConfirm(boolean keep);

        float[] elementBox(String doc, String id);

        void forceRelayout();
    }

    // ---- host selection ---------------------------------------------------------
    private static Host host;
    private static boolean legacyKitRequested;

    /** CLI: --legacy-kit rolls the presentation back to the Kit host. */
    public static void parseUiArgs(String[] args) {
        for (String a : args) {
            if ("--legacy-kit".equals(a)) {
                legacyKitRequested = true;
            }
        }
    }

    public static boolean legacyKit() {
        return legacyKitRequested;
    }

    /**
     * R22 boot dispatcher: the RmlUi production host first (the FIELD
     * SURVEY // LIVING GRID package); the Kit host is the explicit rollback.
     * Both share the SAME services bridge and the SAME controller layer.
     */
    public static void boot(KitApp.Services services, long window, int w, int h) {
        attachServices(services);
        if (!legacyKitRequested) {
            bf.ui.rml.RmlUi ui = bf.ui.rml.RmlUi.boot(w, h, 1.0f);
            if (ui.booted()) {
                return;
            }
            System.err.println("[r22] RmlUi boot failed (" + ui.failure() + ") - falling back to the Kit host");
        }
        KitApp.boot(services, window, w, h);
    }

    /** The RmlUi production host registers itself at boot. */
    public static void select(Host h) {
        host = h;
    }

    /** True when the RmlUi production host owns the presentation. */
    public static boolean rml() {
        return host instanceof bf.ui.rml.RmlUi;
    }

    // ---- R36: console routing (production console.rml vs the legacy panel) --
    /** Called by Main every frame the console is open: when the production
     * RmlUi host is live it shows console.rml (non-exclusive overlay) and
     * returns true; the RmlUi update loop then drives the bindings. False =
     * legacy/fallback host -> the caller renders the legacy Hud panel. */
    public static boolean showConsoleToProd() {
        if (rml()) {
            ((bf.ui.rml.RmlUi) host).showConsole();
            return true;
        }
        return false;
    }

    /** Console closed edge - hides console.rml when the prod host is live. */
    public static void hideConsoleInProd() {
        if (rml()) {
            ((bf.ui.rml.RmlUi) host).hideConsole();
        }
    }

    /** R39: whether the production console.rml overlay is currently shown -
     * used by the render-only decision in Main (the show/hide edge now runs
     * BEFORE Ui.update for first-frame visibility; this accessor tells the
     * render block which host actually owns the console). */
    public static boolean consoleShownInProd() {
        return rml() && ((bf.ui.rml.RmlUi) host).consoleShown();
    }

    private static Host hostOrNull() {
        if (host != null && host.booted()) return host;
        if (KitApp.booted()) return KIT_BRIDGE;
        return null;
    }

    private static Host activeHost() {
        Host h = hostOrNull();
        return h != null ? h : EMPTY;
    }

    /** Adapter that keeps the legacy KitApp host working behind the facade. */
    private static final Host KIT_BRIDGE = new Host() {
        @Override public boolean booted() { return KitApp.booted(); }
        @Override public boolean failed() { return KitApp.failed(); }
        @Override public String failure() { return KitApp.failure(); }
        @Override public boolean active() { return KitApp.active(); }
        @Override public String current() { return KitApp.current(); }
        @Override public int stackDepth() { return KitApp.stackDepth(); }
        @Override public void show(String s) { KitApp.show(s); }
        @Override public void push(String s) { KitApp.push(s); }
        @Override public void pop() { KitApp.pop(); }
        @Override public void close() { KitApp.close(); }
        @Override public void escape() { KitApp.escape(); }
        @Override public void openPauseOrClose() { KitApp.openPauseOrClose(); }
        @Override public void update(float dt) { KitApp.update(dt); }
        @Override public void render() { KitApp.render(); }
        @Override public void renderVeil() { KitApp.renderVeil(); }
        @Override public void clearTransientPointer() { KitApp.clearTransientPointer(); }
        @Override public void mouseMove(float x, float y) { KitApp.mouseMove(x, y); }
        @Override public void mouseDown(int b, int m) { KitApp.mouseDown(b, m); }
        @Override public void mouseUp(int b) { KitApp.mouseUp(b); }
        @Override public boolean key(int k, int m) { return KitApp.key(k, m); }
        @Override public void text(int cp) { KitApp.text(cp); }
        @Override public void scroll(int d) { KitApp.scroll(d); }
        @Override public void gamepadFocus(int d) { KitApp.gamepadFocus(d); }
        @Override public void gamepadActivate() { KitApp.gamepadActivate(); }
        @Override public void gamepadCancel() { KitApp.gamepadCancel(); }
        @Override public void gamepadTab(boolean f) { KitApp.gamepadTab(f); }
        @Override public void gamepadTabGroup(int d) { KitApp.gamepadTabGroup(d); }
        @Override public void gamepadScroll(float dy) { KitApp.gamepadScroll(dy); }
        @Override public void onGamepad(boolean c, String n) { KitApp.onGamepad(c, n); }
        @Override public void resize(int w, int h) { KitApp.resize(w, h); }
        @Override public void setDpiRatio(float r) { KitApp.setDpiRatio(r); }
        @Override public void beginDisplayConfirm() { KitApp.beginDisplayConfirm(); }
        @Override public void finishDisplayConfirm(boolean keep) { KitApp.finishDisplayConfirm(keep); }
        @Override public float[] elementBox(String d, String i) { return KitApp.elementBox(d, i); }
        @Override public void forceRelayout() { KitApp.forceRelayout(); }
    };

    private static final Host EMPTY = new Host() {
        @Override public boolean booted() { return false; }
        @Override public boolean failed() { return false; }
        @Override public String failure() { return "no ui host"; }
        @Override public boolean active() { return false; }
        @Override public String current() { return null; }
        @Override public int stackDepth() { return 0; }
        @Override public void show(String s) { }
        @Override public void push(String s) { }
        @Override public void pop() { }
        @Override public void close() { }
        @Override public void escape() { }
        @Override public void openPauseOrClose() { }
        @Override public void update(float dt) { }
        @Override public void render() { }
        @Override public void renderVeil() { }
        @Override public void clearTransientPointer() { }
        @Override public void mouseMove(float x, float y) { }
        @Override public void mouseDown(int b, int m) { }
        @Override public void mouseUp(int b) { }
        @Override public boolean key(int k, int m) { return false; }
        @Override public void text(int cp) { }
        @Override public void scroll(int d) { }
        @Override public void gamepadFocus(int d) { }
        @Override public void gamepadActivate() { }
        @Override public void gamepadCancel() { }
        @Override public void gamepadTab(boolean f) { }
        @Override public void gamepadTabGroup(int d) { }
        @Override public void gamepadScroll(float dy) { }
        @Override public void onGamepad(boolean c, String n) { }
        @Override public void resize(int w, int h) { }
        @Override public void setDpiRatio(float r) { }
        @Override public void beginDisplayConfirm() { }
        @Override public void finishDisplayConfirm(boolean keep) { }
        @Override public float[] elementBox(String d, String i) { return null; }
        @Override public void forceRelayout() { }
    };

    // ---- facade surface (the static API InputController/Main/Screens call) ----

    public static boolean booted() {
        Host h = hostOrNull();
        return h != null && h.booted();
    }

    public static boolean failed() {
        return activeHost().failed();
    }

    public static String failure() {
        return activeHost().failure();
    }

    public static boolean active() {
        return activeHost().active();
    }

    public static String current() {
        return activeHost().current();
    }

    public static int stackDepth() {
        return activeHost().stackDepth();
    }

    public static void show(String screen) {
        activeHost().show(screen);
    }

    public static void push(String screen) {
        activeHost().push(screen);
    }

    public static void pop() {
        activeHost().pop();
    }

    public static void close() {
        activeHost().close();
    }

    public static void escape() {
        activeHost().escape();
    }

    public static void openPauseOrClose() {
        activeHost().openPauseOrClose();
    }

    public static void update(float dt) {
        activeHost().update(dt);
    }

    public static void render() {
        activeHost().render();
    }

    public static void renderVeil() {
        activeHost().renderVeil();
    }

    public static void clearTransientPointer() {
        activeHost().clearTransientPointer();
    }

    public static void mouseMove(float x, float y) {
        activeHost().mouseMove(x, y);
    }

    public static void mouseDown(int button, int mods) {
        activeHost().mouseDown(button, mods);
    }

    public static void mouseUp(int button) {
        activeHost().mouseUp(button);
    }

    public static boolean key(int glfwKey, int mods) {
        return activeHost().key(glfwKey, mods);
    }

    public static void text(int codepoint) {
        activeHost().text(codepoint);
    }

    public static void scroll(int delta) {
        activeHost().scroll(delta);
    }

    public static void gamepadFocus(int dirKey) {
        activeHost().gamepadFocus(dirKey);
    }

    public static void gamepadActivate() {
        activeHost().gamepadActivate();
    }

    public static void gamepadCancel() {
        activeHost().gamepadCancel();
    }

    public static void gamepadTab(boolean forward) {
        activeHost().gamepadTab(forward);
    }

    public static void gamepadTabGroup(int dir) {
        activeHost().gamepadTabGroup(dir);
    }

    public static void gamepadScroll(float dy) {
        activeHost().gamepadScroll(dy);
    }

    public static void onGamepad(boolean connected, String name) {
        activeHost().onGamepad(connected, name);
    }

    public static void resize(int w, int h) {
        activeHost().resize(w, h);
    }

    public static void setDpiRatio(float r) {
        activeHost().setDpiRatio(r);
    }

    public static void beginDisplayConfirm() {
        // R25: the confirm transaction ALWAYS starts from the four staged
        // registry rows. Previously NOTHING in production connected the
        // display.mode/resolution/refresh/monitor rows to DisplayService's
        // candidate - beginDisplayConfirm applied whatever stale candidate
        // happened to sit there (initially WINDOWED 1280x720), so display
        // changes could never reach the window from the settings screens.
        bf.ui.kit.DisplayService.get().stageFromRegistry();
        activeHost().beginDisplayConfirm();
    }

    public static void finishDisplayConfirm(boolean keep) {
        // R25: the registry half of the transaction. KEEP commits the four
        // display rows (persist + applied=pending - applyDisplayFamily()
        // had ZERO production callers since R14B); REVERT also resets the
        // staged rows so the dirty chip stops lying after a restore.
        if (keep) {
            try {
                bf.gfx.SettingsRegistry.applyDisplayFamily();
            } catch (Throwable t) {
                System.err.println("[ui] applyDisplayFamily failed: " + t);
            }
        } else {
            try {
                bf.gfx.SettingsRegistry.revertDisplayFamily();
            } catch (Throwable t) {
                System.err.println("[ui] revertDisplayFamily failed: " + t);
            }
        }
        activeHost().finishDisplayConfirm(keep);
    }

    public static float[] elementBox(String doc, String id) {
        return activeHost().elementBox(doc, id);
    }

    public static void forceRelayout() {
        activeHost().forceRelayout();
    }

    /**
     * R25: clean native teardown for whichever UI hosts are live. Must be
     * called on the MAIN (GL) thread before the window/GLFW is destroyed -
     * the RmlUi bridge releases its documents and runs Rml::Shutdown(),
     * which frees every element through the live GL context. Without this,
     * the ~2200 live elements outlived the process: at .so static-destruction
     * time the RmlUi element pool walked their freed parent chains and
     * printed the leaked-element flood (one [rml-bridge][WARN] line per
     * element) right before the documented SIGSEGV. Safe to call twice; a
     * no-op when nothing booted.
     */
    public static void shutdown() {
        try {
            bf.ui.rml.RmlUi.shutdown();
        } catch (Throwable t) {
            System.err.println("[ui] rmlui shutdown: " + t);
        }
        try {
            bf.ui.prototype.RmlHost.shutdown();
        } catch (Throwable t) {
            System.err.println("[ui] rmlhost shutdown: " + t);
        }
    }

    // ---- host-agnostic controller state ----------------------------------------

    private static KitApp.Services svc;

    public static void attachServices(KitApp.Services services) {
        svc = services;
    }

    public static KitApp.Services services() {
        return svc;
    }

    // ---- cursor-held stack (drag & drop) - never lost across hosts -------------
    private static bf.game.ItemStack held;
    private static int heldFromSlot = -1;

    public static bf.game.ItemStack heldStack() {
        return held;
    }

    public static void setHeld(bf.game.ItemStack stack, int fromSlot) {
        held = stack;
        heldFromSlot = fromSlot;
    }

    public static int heldFromSlot() {
        return heldFromSlot;
    }

    public static void updateHeld(UnaryOperator<bf.game.ItemStack> op) {
        held = op.apply(held);
    }

    /** never lose a stack when a screen closes mid-drag. */
    public static void returnHeldToInventory() {
        if (held == null || held.isEmpty()) return;
        if (svc != null) {
            int remainder = svc.inventory().add(held.itemId, held.count);
            if (remainder > 0) {
                bf.game.ItemStack drop = new bf.game.ItemStack(held.itemId, remainder);
                drop.maxDurability = held.maxDurability;
                drop.durability = held.durability;
                svc.dropStack(drop);
            }
        }
        held = null;
        heldFromSlot = -1;
    }

    // ---- notification (toast) feed - host-agnostic -------------------------------
    public static final class Toast {
        public final String title;
        public String body;
        public double age;

        Toast(String title, String body) {
            this.title = title;
            this.body = body;
        }
    }

    /** Design law: stack max 5, TTL 4.0s, deduped per feed. */
    private static final List<Toast> toasts = new ArrayList<>();
    private static final float TOAST_TTL = 4.0f;
    private static final int TOAST_MAX = 5;

    public static void notify(String title, String body) {
        // dedupe: one card per feed
        for (Toast t : toasts) {
            if (t.title.equals(title)) {
                t.body = body;
                t.age = 0.0;
                return;
            }
        }
        if (toasts.size() >= TOAST_MAX) {
            toasts.remove(0);
        }
        toasts.add(new Toast(title, body));
    }

    public static List<Toast> toastSnapshot() {
        return toasts;
    }

    /** Per-frame aging + expiry (the RmlUi host reads the list each frame). */
    public static void ageToasts(float dt) {
        if (toasts.isEmpty()) return;
        var it = toasts.iterator();
        while (it.hasNext()) {
            Toast t = it.next();
            t.age += dt;
            if (t.age >= TOAST_TTL) {
                it.remove();
            }
        }
    }

    public static int toastCount() {
        return toasts.size();
    }

    /** Display-confirm transaction state (either host's). */
    public static boolean displayConfirmVisible() {
        if (rml()) {
            bf.ui.rml.RmlUi ui = bf.ui.rml.RmlUi.get();
            return ui != null && ui.displayConfirmVisible();
        }
        return bf.ui.kit.DisplayService.get().phase() == bf.ui.kit.DisplayService.Phase.CONFIRMING;
    }

    // ---- misc -------------------------------------------------------------------
    public static int fbW() {
        return rml() ? bf.ui.rml.RmlUi.fbW() : KitApp.fbW();
    }

    public static int fbH() {
        return rml() ? bf.ui.rml.RmlUi.fbH() : KitApp.fbH();
    }

    public static String report() {
        return rml() ? bf.ui.rml.RmlUi.report() : KitApp.report();
    }
}
