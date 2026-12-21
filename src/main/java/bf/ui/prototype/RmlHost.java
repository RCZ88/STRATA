package bf.ui.prototype;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * R13 UI PROTOTYPE A - the RmlUi candidate, mounted INSIDE the running game.
 *
 * All natives are called from the render thread (the thread that owns the GL
 * context), exactly like every other renderer subsystem. The bridge never
 * creates a window or a second context: it renders into the game's context.
 *
 * Measurements this class records for the comparison report:
 *   - initNanos: boot() cost (resource staging + RmlUi init + document load)
 *   - lastRenderNanos / emaRenderNanos: nRender() frame cost (EMA)
 *   - inputLagFrames: click -> state-change round trip, measured by the
 *     deterministic harness (GLGate ui phase).
 */
public final class RmlHost {
    public static final String[] SCREENS = {
        "main_menu", "pause_menu", "graphics", "display", "audio",
        "inventory", "armor", "confirm", "tooltip", "keybind",
    };

    private static boolean booted;
    private static boolean failed;
    private static Path stageDir;
    private static int fbW = 1280, fbH = 720;

    // ---- measurements (reported by the harness) -----------------------------
    public static long initNanos;
    public static long lastRenderNanos;
    public static double emaRenderNanos = Double.NaN;

    private RmlHost() {
    }

    public static boolean booted() {
        return booted;
    }

    public static boolean failed() {
        return failed;
    }

    /** Screens that must exist on BOTH candidates (directive 2.2). */
    public static void boot(int width, int height, float dpRatio) {
        if (booted || failed) {
            return;
        }
        fbW = width;
        fbH = height;
        long t0 = System.nanoTime();
        try {
            // STAGE-2 FIX (HeadlessTest SIGSEGV gate): the R13 comparison host
            // loads the same libstrata_rml.so - refuse to do that unless a live
            // GL context is current (windowed game / GLGate). In a headless
            // process the bridge would half-initialize and any later tick
            // walks freed elements; the guard makes the failure honest and
            // the .so never loads.
            try {
                if (org.lwjgl.opengl.GL.getCapabilities() == null) {
                    throw new IllegalStateException("no live GL capabilities");
                }
            } catch (Throwable t) {
                throw new IllegalStateException(
                    "headless guard: no live GL context - the RmlUi prototype host "
                    + "is disabled in headless processes", t);
            }
            Path libPath = Path.of("lib/native/libstrata_rml.so");
            if (Files.exists(libPath)) {
                System.load(libPath.toAbsolutePath().toString());
            } else {
                // classpath fallback (packaged builds)
                Path tmp = Files.createTempFile("libstrata_rml", ".so");
                try (InputStream in = RmlHost.class.getResourceAsStream("/native/libstrata_rml.so")) {
                    if (in == null) {
                        throw new IllegalStateException("libstrata_rml.so not found");
                    }
                    Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                System.load(tmp.toAbsolutePath().toString());
            }

            stageDir = Files.createTempDirectory("strata_rml_ui");
            stageResource("rmlui/theme.rcss");
            stageResource("fonts/DejaVuSans.ttf");
            stageResource("fonts/DejaVuSans-Bold.ttf");
            for (String s : SCREENS) {
                stageResource("rmlui/" + s + ".rml");
            }

            long r = nInit(width, height, dpRatio, stageDir.toString());
            if (r <= 0) {
                throw new IllegalStateException("rml init failed code " + r);
            }
            for (String s : SCREENS) {
                long dr = nLoadDocument(s, stageDir + "/rmlui/" + s + ".rml");
                if (dr <= 0) {
                    throw new IllegalStateException("rml document load failed: " + s);
                }
            }
            booted = true;
        } catch (Throwable t) {
            failed = true;
            System.err.println("[ui-proto-rml] BOOT FAILED (prototype disabled): " + t);
        } finally {
            initNanos = System.nanoTime() - t0;
        }
    }

    private static void stageResource(String rel) throws IOException {
        Path target = stageDir.resolve(rel);
        Files.createDirectories(target.getParent());
        try (InputStream in = RmlHost.class.getResourceAsStream("/" + rel)) {
            if (in == null) {
                throw new IOException("missing resource " + rel);
            }
            Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void show(String screen) {
        if (booted) {
            nShowDocument(screen);
        }
    }

    public static void update(float dt) {
        if (booted) {
            nUpdate(dt);
        }
    }

    public static void render() {
        if (!booted) {
            return;
        }
        long t0 = System.nanoTime();
        nRender();
        lastRenderNanos = System.nanoTime() - t0;
        if (Double.isNaN(emaRenderNanos)) {
            emaRenderNanos = lastRenderNanos;
        } else {
            emaRenderNanos = emaRenderNanos * 0.992 + lastRenderNanos * 0.008;
        }
    }

    public static void mouseMove(int x, int y) {
        if (booted) {
            nMouseMoved(x, y);
        }
    }

    public static void mouseDown(int button) {
        if (booted) {
            nMouseButtonDown(button);
        }
    }

    public static void mouseUp(int button) {
        if (booted) {
            nMouseButtonUp(button);
        }
    }

    public static void scroll(int delta) {
        if (booted) {
            nScroll(delta);
        }
    }

    /** @return true when the key was consumed by the UI. */
    public static boolean key(int glfwKey, int mods) {
        return booted && nKeyDown(glfwKey, mods);
    }

    public static void text(String s) {
        if (booted) {
            nTextInput(s);
        }
    }

    public static void resize(int w, int h) {
        fbW = w;
        fbH = h;
        if (booted) {
            nResize(w, h);
        }
    }

    public static void shutdown() {
        if (booted) {
            nShutdown();
            booted = false;
        }
    }

    /**
     * Called from the native click-forward listener (the same render
     * thread). Signature must match the C++ GetStaticMethodID lookup:
     * (Ljava/lang/String;Ljava/lang/String;)V
     */
    public static void onElementClicked(String doc, String id) {
        UiProto.onAction(doc, id, System.nanoTime());
    }

    // ---- live data setters (the measured Java -> RML two-way binding path) --
    public static void setPreset(String v) {
        if (booted) {
            nSetPreset(v);
        }
    }

    public static void setRenderScale(float v) {
        if (booted) {
            nSetRenderScale(v);
        }
    }

    public static void setShadows(int v) {
        if (booted) {
            nSetShadows(v);
        }
    }

    public static void setMasterVolume(float v) {
        if (booted) {
            nSetMasterVolume(v);
        }
    }

    // ---- harness helpers (deterministic captures, box queries) -------------
    public static float[] elementBox(String doc, String id) {
        if (!booted) {
            return null;
        }
        float[] out = new float[4];
        return nGetElementBox(doc, id, out) ? out : null;
    }

    public static void clickById(String doc, String id) {
        if (booted) {
            nClickElementById(doc, id);
        }
    }

    public static void setElementText(String doc, String id, String text) {
        if (booted) {
            nSetElementText(doc, id, text);
        }
    }

    public static String report() {
        return String.format(Locale.ROOT,
            "rml: init=%.1fms render-ema=%.3fms last=%.3fms fb=%dx%d",
            initNanos / 1e6, emaRenderNanos / 1e6, lastRenderNanos / 1e6, fbW, fbH);
    }

    // ---- natives (see native/rmlui_bridge.cpp) ------------------------------
    private static native long nInit(int width, int height, float dpRatio, String dataDir);

    private static native long nLoadDocument(String name, String path);

    private static native void nShowDocument(String name);

    private static native void nUpdate(float dt);

    private static native void nRender();

    private static native void nMouseMoved(int x, int y);

    private static native void nMouseButtonDown(int button);

    private static native void nMouseButtonUp(int button);

    private static native void nMouseLeave();

    private static native void nScroll(int delta);

    private static native boolean nKeyDown(int glfwKey, int mods);

    private static native void nTextInput(String text);

    private static native void nSetPreset(String v);

    private static native void nSetRenderScale(float v);

    private static native void nSetShadows(int v);

    private static native void nSetMasterVolume(float v);

    private static native boolean nGetElementBox(String doc, String id, float[] out);

    private static native void nSetElementText(String doc, String id, String text);

    private static native void nClickElementById(String doc, String id);

    private static native void nResize(int w, int h);

    private static native void nShutdown();
}
