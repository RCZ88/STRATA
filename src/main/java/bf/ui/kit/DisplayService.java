package bf.ui.kit;

import java.util.ArrayList;
import java.util.List;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

/**
 * R14 B1 - DISPLAY MODE SERVICE (the 12-second confirmation flow).
 *
 * Law: a display change is a CANDIDATE until the user confirms it.
 *   1. applyCandidate()   - snapshot the previous mode, apply the candidate
 *   2. state = CONFIRMING - the countdown runs (12 s, register-mandated)
 *   3. confirm()          - keep the mode; persist it
 *   4. timeout / cancel / apply failure -> restore() the previous mode
 *   5. invalid monitor/resolution combos fail safe back to a guaranteed
 *      windowed 1280x720 - the user is never left on a black screen.
 *
 * The state machine is deliberately observable (state(), secondsLeft(),
 * lastError) so the GLGate regression can verify every transition without
 * trusting a settings.json label.
 */
public final class DisplayService {
    public enum Mode { WINDOWED, BORDERLESS, FULLSCREEN }
    public enum Phase { IDLE, CONFIRMING, KEPT, RESTORED, FAILED }

    public static final double CONFIRM_SECONDS = 12.0;

    private long window = -1;
    private Phase phase = Phase.IDLE;
    private double confirmStartedAt;
    private String lastError = "";
    private boolean confirmConsumed;

    // the applied mode (persisted contract)
    private Mode mode = Mode.WINDOWED;
    private int width = 1280, height = 720, refresh = 60;
    private int monitorIndex = 0;

    // candidate + snapshot
    private Mode candMode = Mode.WINDOWED;
    private int candW = 1280, candH = 720, candRefresh = 60, candMonitor = 0;
    private Mode prevMode = Mode.WINDOWED;
    private int prevX, prevY, prevW, prevH;

    private static DisplayService instance;

    public static synchronized DisplayService get() {
        if (instance == null) instance = new DisplayService();
        return instance;
    }

    public void attach(long glfwWindow) {
        this.window = glfwWindow;
        // adopt the CURRENT window state as the applied contract
        int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
        GLFW.glfwGetWindowPos(glfwWindow, x, y);
        GLFW.glfwGetWindowSize(glfwWindow, w, h);
        prevX = x[0]; prevY = y[0]; prevW = w[0]; prevH = h[0];
        long mon = GLFW.glfwGetWindowMonitor(glfwWindow);
        mode = mon != 0 ? Mode.FULLSCREEN : Mode.WINDOWED;
        candMode = mode;
        this.width = prevW = w[0];
        this.height = prevH = h[0];
    }

    // ---- discovery ------------------------------------------------------------

    /** unique resolutions of the primary monitor, largest first. */
    public List<String> resolutions(int monitorIdx) {
        List<String> out = new ArrayList<>();
        long mon = monitor(monitorIdx);
        if (mon == 0) {
            GLFWVidMode dm = GLFW.glfwGetVideoMode(GLFW.glfwGetPrimaryMonitor());
            if (dm != null) out.add(dm.width() + "x" + dm.height());
            return out;
        }
        GLFWVidMode.Buffer modes = GLFW.glfwGetVideoModes(mon);
        if (modes == null) return out;
        List<int[]> seen = new ArrayList<>();
        for (GLFWVidMode m : modes) {
            int[] r = { m.width(), m.height() };
            boolean dup = false;
            for (int[] s : seen) {
                if (s[0] == r[0] && s[1] == r[1]) { dup = true; break; }
            }
            if (!dup) seen.add(r);
        }
        seen.sort((a, b) -> b[0] * b[1] - a[0] * a[1]);
        for (int[] r : seen) out.add(r[0] + "x" + r[1]);
        return out;
    }

    /** refresh rates for one resolution (Hz, ascending). */
    public List<String> refreshRates(int monitorIdx, int w, int h) {
        List<String> out = new ArrayList<>();
        long mon = monitor(monitorIdx);
        if (mon == 0) return out;
        GLFWVidMode.Buffer modes = GLFW.glfwGetVideoModes(mon);
        if (modes == null) return out;
        List<Integer> seen = new ArrayList<>();
        for (GLFWVidMode m : modes) {
            if (m.width() == w && m.height() == h && !seen.contains(m.refreshRate())) {
                seen.add(m.refreshRate());
            }
        }
        seen.sort(null);
        for (int r : seen) out.add(r + " Hz");
        return out;
    }

    public int monitorCount() {
        try {
            var buf = GLFW.glfwGetMonitors();
            return buf == null || buf.limit() == 0 ? 1 : buf.limit();
        } catch (Throwable t) {
            return 1;
        }
    }

    public long monitor(int idx) {
        try {
            var buf = GLFW.glfwGetMonitors();
            if (buf == null || buf.limit() == 0) return idx == 0 ? GLFW.glfwGetPrimaryMonitor() : 0;
            return buf.get(Math.max(0, Math.min(idx, buf.limit() - 1)));
        } catch (Throwable t) {
            return GLFW.glfwGetPrimaryMonitor();
        }
    }

    // ---- candidate + confirm ---------------------------------------------------

    /**
     * R25 (the display-apply missing link): stage this service's candidate from
     * the FOUR staged SettingsRegistry rows (display.mode / resolution /
     * refresh / monitor). Until now nothing in production ever connected the
     * registry rows to this service - the RML/Kit APPLY button called
     * SettingsRegistry.apply(), which explicitly SKIPS the display family, so
     * fullscreen/resolution/refresh/monitor changes silently never happened.
     * Called by Ui.beginDisplayConfirm() right before the host applies the
     * candidate. Returns the candidate label, or null when staging failed.
     */
    public String stageFromRegistry() {
        try {
            var modeRow = bf.gfx.SettingsRegistry.byId("display.mode");
            var resRow = bf.gfx.SettingsRegistry.byId("display.resolution");
            var hzRow = bf.gfx.SettingsRegistry.byId("display.refresh");
            var monRow = bf.gfx.SettingsRegistry.byId("display.monitor");
            if (modeRow == null || resRow == null || hzRow == null || monRow == null) {
                lastError = "display rows missing from the registry";
                return null;
            }
            String modeOpt = String.valueOf(modeRow.pending);
            Mode m = "fullscreen".equals(modeOpt) ? Mode.FULLSCREEN
                : "borderless".equals(modeOpt) ? Mode.BORDERLESS : Mode.WINDOWED;
            int[] wh = parseRes(String.valueOf(resRow.pending));
            int hz = parseHz(String.valueOf(hzRow.pending));
            int mon = monRow.options == null ? 0
                : Math.max(0, monRow.options.indexOf(String.valueOf(monRow.pending)));
            candidate(m, wh[0], wh[1], hz, mon);
            return candidateLabel();
        } catch (Throwable t) {
            lastError = String.valueOf(t);
            return null;
        }
    }

    private static int parseHz(String s) {
        try {
            return Integer.parseInt(s.replace("Hz", "").replace(" ", "").trim());
        } catch (Exception e) {
            return 60;
        }
    }

    /** stage a candidate (no GLFW calls yet). */
    public void candidate(Mode m, int w, int h, int refreshHz, int monIdx) {
        candMode = m;
        candW = w;
        candH = h;
        candRefresh = refreshHz;
        candMonitor = monIdx;
    }

    public Mode candidateMode() { return candMode; }
    public String candidateLabel() {
        return candMode + " " + candW + "x" + candH + (candRefresh > 0 ? "@" + candRefresh : "");
    }

    /** R28 W1/W4: boot-time re-application of a persisted NON-WINDOWED mode.
     * The persisted choice was already confirmed when it was saved - the 12 s
     * confirm transaction guards RUNTIME changes, not boot. Previously boot
     * always dropped the window back to windowed winW x winH, so a saved
     * borderless/fullscreen setup silently lowered the effective pixel
     * density at every launch (a quiet contributor to the "everything looks
     * softer than the old build" report). No-op for windowed (the boot window
     * already honors the persisted winW/winH) and under the GL gate harness
     * (the caller guards that). */
    public boolean applyPersistedAtBoot() {
        if (window < 0) return false;
        try {
            if (candMode == Mode.WINDOWED) return false;
            applyMode(candMode, candW, candH, candRefresh, candMonitor);
            mode = candMode;
            phase = Phase.KEPT;
            lastError = "";
            return true;
        } catch (Throwable t) {
            lastError = String.valueOf(t);
            phase = Phase.FAILED;
            safeFallback();
            return false;
        }
    }

    /** 1. apply the candidate + start the countdown. False = never applied. */
    public boolean applyCandidate() {
        if (window < 0) return false;
        confirmConsumed = false;
        snapshot();
        try {
            applyMode(candMode, candW, candH, candRefresh, candMonitor);
            phase = Phase.CONFIRMING;
            confirmStartedAt = GLFW.glfwGetTime();
            lastError = "";
            return true;
        } catch (Throwable t) {
            lastError = String.valueOf(t);
            phase = Phase.FAILED;
            safeFallback();
            return false;
        }
    }

    private void snapshot() {
        int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
        GLFW.glfwGetWindowPos(window, x, y);
        GLFW.glfwGetWindowSize(window, w, h);
        prevX = x[0]; prevY = y[0]; prevW = w[0]; prevH = h[0];
        prevMode = mode;
    }

    private void applyMode(Mode m, int w, int h, int refresh, int monIdx) {
        if (m == Mode.WINDOWED) {
            GLFW.glfwSetWindowMonitor(window, 0, prevX, prevY, w, h, -1);
        } else {
            long mon = monitor(monIdx);
            GLFWVidMode vm = m == Mode.FULLSCREEN
                ? findBest(mon, w, h, refresh)
                : GLFW.glfwGetVideoMode(mon); // borderless = the desktop mode
            if (vm == null) throw new IllegalStateException("no matching video mode " + w + "x" + h);
            GLFW.glfwSetWindowMonitor(window, mon, 0, 0, vm.width(), vm.height(),
                m == Mode.FULLSCREEN ? vm.refreshRate() : -1);
        }
        this.mode = m;
        this.width = w;
        this.height = h;
        this.refresh = refresh;
        this.monitorIndex = monIdx;
    }

    private GLFWVidMode findBest(long mon, int w, int h, int refresh) {
        if (mon == 0) return null;
        GLFWVidMode.Buffer modes = GLFW.glfwGetVideoModes(mon);
        if (modes == null) return null;
        GLFWVidMode best = null;
        for (GLFWVidMode m : modes) {
            if (m.width() == w && m.height() == h) {
                if (refresh <= 0 || m.refreshRate() == refresh) return m;
                if (best == null) best = m;
            }
        }
        return best;
    }

    /** 3. explicit keep. */
    public void confirm() {
        if (phase == Phase.CONFIRMING) {
            phase = Phase.KEPT;
            confirmConsumed = true;
        }
    }

    /** 4. restore the previous mode (timeout, cancel, or apply failure). */
    public void restore() {
        if (window < 0) return;
        try {
            GLFW.glfwSetWindowMonitor(window, 0, prevX, prevY, prevW, prevH, -1);
            if (prevMode != Mode.WINDOWED) {
                long mon = GLFW.glfwGetPrimaryMonitor();
                GLFWVidMode vm = GLFW.glfwGetVideoMode(mon);
                if (vm != null) {
                    GLFW.glfwSetWindowMonitor(window, mon, 0, 0, vm.width(), vm.height(), -1);
                }
            }
            mode = prevMode;
            phase = Phase.RESTORED;
        } catch (Throwable t) {
            lastError = String.valueOf(t);
            phase = Phase.FAILED;
            safeFallback();
        }
    }

    /** v6 F11 FIX: the quick toggle path (InputController.toggleFullscreen)
     * reports here so the settings display screen's CURRENT line can never
     * disagree with the real window state, and an in-flight 12-second
     * candidate confirm is cancelled by the manual toggle (it owns the
     * window again). Safe when never attached - mirror-only fields. */
    public void noteQuickToggle(boolean fullscreen) {
        if (phase == Phase.CONFIRMING) {
            // the quick toggle wins: the pending confirm no longer owns the window
            phase = fullscreen ? Phase.KEPT : Phase.RESTORED;
        }
        mode = fullscreen ? Mode.FULLSCREEN : Mode.WINDOWED;
    }

    /** 5. never leave the user with a black screen: guaranteed windowed fallback. */
    private void safeFallback() {
        try {
            GLFW.glfwSetWindowMonitor(window, 0, 80, 80, 1280, 720, -1);
            mode = Mode.WINDOWED;
            width = 1280;
            height = 720;
        } catch (Throwable ignore) {
        }
    }

    /** drive the countdown from the host update; true fires the auto-restore. */
    public boolean tickConfirm() {
        if (phase != Phase.CONFIRMING) return false;
        if (GLFW.glfwGetTime() - confirmStartedAt >= CONFIRM_SECONDS) {
            restore();
            return true;
        }
        return false;
    }

    public Phase phase() { return phase; }
    public double secondsLeft() {
        if (phase != Phase.CONFIRMING) return 0;
        return Math.max(0, CONFIRM_SECONDS - (GLFW.glfwGetTime() - confirmStartedAt));
    }
    public String lastError() { return lastError; }
    public boolean confirmConsumed() { return confirmConsumed; }

    public Mode mode() { return mode; }
    public int windowWidth() { return width; }
    public int windowHeight() { return height; }
    public int refresh() { return refresh; }

    /** parsed "1920x1080" -> [w,h] (test convenience). */
    public static int[] parseRes(String s) {
        try {
            int i = s.indexOf('x');
            return new int[] { Integer.parseInt(s.substring(0, i).trim()),
                Integer.parseInt(s.substring(i + 1).replace(" Hz", "").split("@")[0].trim()) };
        } catch (Exception e) {
            return new int[] { 1280, 720 };
        }
    }
}
