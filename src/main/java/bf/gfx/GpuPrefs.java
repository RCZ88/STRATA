package bf.gfx;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * PHASE 1.1: GPU PREFERENCE (the "game launches on the Intel Arc iGPU instead
 * of the RTX" fix).
 *
 * OpenGL binds its context to ONE adapter for the whole process lifetime - a
 * live adapter switch is impossible. The only correct levers on hybrid Windows
 * systems are:
 *
 *  1. the process-level export tables (NvOptimusEnablement /
 *     AmdPowerXpressRequestHighPerformance) read by the driver when the
 *     process STARTS - exported by the native launcher stub (packaging/) and
 *     documented on the Graphics tab;
 *  2. HKCU\Software\Microsoft\DirectX\UserGpuPreferences - the per-executable
 *     GpuPreference=2 (High Performance / discrete) | 1 (Power Saving /
 *     integrated) | 0 (System Default) key Windows honors for the NEXT launch;
 *  3. picking the discrete context up front: GLFW honors the
 *     GLFW_ANGLE_PLATFORM_TYPE hints but on Windows hybrid systems the
 *     practical route is the registry key + restart.
 *
 * This class is PURE where it matters (encoding, command generation, banner
 * decision) so HeadlessTest verifies it without a GPU; the registry write +
 * relaunch only ever run on Windows.
 */
public final class GpuPrefs {

    /** User-facing preference tiers (Settings -> Graphics). */
    public enum Pref { SYSTEM_DEFAULT, POWER_SAVING, HIGH_PERFORMANCE }

    /** GpuPreference DWORD per tier (Windows semantics). */
    public static int gpuPreference(Pref p) {
        return switch (p) {
            case SYSTEM_DEFAULT -> 0;
            case POWER_SAVING -> 1;
            case HIGH_PERFORMANCE -> 2;
        };
    }

    public static String label(Pref p) {
        return switch (p) {
            case SYSTEM_DEFAULT -> "SYSTEM DEFAULT";
            case POWER_SAVING -> "POWER SAVING (INTEGRATED)";
            case HIGH_PERFORMANCE -> "HIGH PERFORMANCE (DEDICATED / RTX)";
        };
    }

    // ------------------------------------------------------------------ detection

    /**
     * True when the ACTIVE renderer string looks like an Intel integrated GPU.
     * Drivers report "Intel(R) Arc/Iris/UHD Graphics" for iGPU contexts.
     */
    public static boolean looksIntegrated(String renderer) {
        if (renderer == null) return false;
        String r = renderer.toLowerCase();
        return r.contains("intel") && (r.contains("iris") || r.contains("uhd")
                || r.contains("arc") || r.contains("hd graphics") || r.contains("graphics"));
    }

    /** True when the active renderer is a discrete NVIDIA/AMD part. */
    public static boolean looksDiscrete(String renderer) {
        if (renderer == null) return false;
        String r = renderer.toLowerCase();
        return r.contains("nvidia") || r.contains("geforce") || r.contains("rtx")
                || r.contains("quadro") || r.contains("radeon rx") || r.contains("amd radeon")
                || r.contains("rx ");
    }

    /**
     * Non-blocking banner decision: show it when the game runs on what looks
     * like an Intel iGPU (the classic hybrid-laptop mis-pick) while a discrete
     * preference has not been applied yet.
     */
    public static boolean showIntegratedBanner(String renderer, Pref applied) {
        return looksIntegrated(renderer) && applied != Pref.HIGH_PERFORMANCE;
    }

    /**
     * The exact banner the Graphics tab renders (plain text so the wording is
     * testable + translatable once the font grows lowercase).
     */
    public static String bannerText(String renderer) {
        return "GPU CHECK: THE GAME IS RUNNING ON " + (renderer == null ? "AN UNKNOWN" : renderer.toUpperCase())
                + " - AN INTEGRATED ADAPTER. SET PREFERRED GPU = HIGH PERFORMANCE AND PRESS "
                + "SAVE + RESTART TO APPLY, OR USE THE STRATA LAUNCHER (NVIDIA/AMD EXPORT STUB).";
    }

    // ------------------------------------------------------------------ registry mapping (Windows)

    /** Registry root the UserGpuPreferences keys live under. */
    public static final String REG_KEY = "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences";

    /**
     * The exact `reg add` command that writes this executable's preference
     * (the value carries a trailing ';' exactly like Windows writes it).
     * Returned as an argument list for ProcessBuilder (no shell string).
     */
    public static List<String> registryCommand(String exePath, Pref pref) {
        List<String> cmd = new ArrayList<>();
        cmd.add("reg");
        cmd.add("add");
        cmd.add(REG_KEY);
        cmd.add("/v");
        cmd.add(exePath == null || exePath.isEmpty() ? "<java.exe>" : exePath);
        cmd.add("/t");
        cmd.add("REG_SZ");
        cmd.add("/d");
        cmd.add("GpuPreference=" + gpuPreference(pref) + ";");
        cmd.add("/f");
        return cmd;
    }

    /** True only on Windows (the reg.exe write is guarded by this). */
    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    /**
     * Writes the preference for the CURRENT JVM executable into
     * UserGpuPreferences. Returns a human-readable result line; never throws
     * (a failed write must never take the game down). No-ops off-Windows
     * with a clear message.
     */
    public static String applyToRegistry(String exePath, Pref pref) {
        if (!isWindows())
            return "GPU preference is a Windows feature - this machine (" + System.getProperty("os.name") + ") keeps the system default.";
        List<String> cmd = registryCommand(exePath, pref);
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            byte[] out = p.getInputStream().readAllBytes();
            int rc = p.waitFor();
            return rc == 0 ? "GPU preference saved: " + label(pref) + " for " + exePath
                    : "reg.exe refused the write (exit " + rc + "): " + new String(out).trim();
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return "GPU preference write failed: " + e.getMessage();
        }
    }

    /** Path of the currently running JVM executable (null when not exposed). */
    public static String currentJavaExe() {
        try {
            return ProcessHandle.current().info().command().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Relaunches the game in a NEW process with the same main class + args and
     * terminates this one. Guarded by Main's shutdown path (save -> relaunch),
     * so nothing is lost. Returns false when the command line cannot be
     * reconstructed (callers tell the user to restart manually).
     */
    public static boolean restartProcess(List<String> mainArgs) {
        String exe = currentJavaExe();
        if (exe == null) return false;
        List<String> cmd = new ArrayList<>();
        cmd.add(exe);
        cmd.addAll(mainArgs);
        try {
            new ProcessBuilder(cmd).inheritIO().start();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ persistence (settings.json sidecar)

    private static final Path FILE = Path.of("gpu_prefs.json");
    private static volatile Pref cached;

    /** Loads (and caches) the persisted preference; SYSTEM_DEFAULT when absent. */
    public static Pref load() {
        if (cached != null) return cached;
        Pref p = Pref.SYSTEM_DEFAULT;
        try {
            if (Files.exists(FILE)) {
                String s = Files.readString(FILE).trim();
                for (Pref v : Pref.values())
                    if (v.name().equalsIgnoreCase(s)) p = v;
            }
        } catch (Exception ignored) { }
        cached = p;
        return p;
    }

    public static void save(Pref p) {
        cached = p;
        try { Files.writeString(FILE, p.name()); } catch (Exception ignored) { }
    }

    private GpuPrefs() { }
}
