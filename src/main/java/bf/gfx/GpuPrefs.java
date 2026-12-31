package bf.gfx;

import java.io.BufferedReader;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * R41b GPU preference engine - "NEVER THE INTEGRATED ADAPTER".
 *
 * DROP-IN REPLACEMENT, API SUPERSET. This file keeps EVERY symbol the tree
 * uses (R39 bundle surface + the R40 additions the first R41 drop-in missed,
 * which caused the 29 compile errors):
 *
 *   Pref, LinuxGpu { SYSTEM_DEFAULT | DRI_PRIME_1 | NVIDIA_OFFLOAD },
 *   load(), save(Pref), saveLinux(LinuxGpu), loadLinux(), LinuxGpu.env(),
 *   label(), label(Pref), label(LinuxGpu), bannerText(String),
 *   gpuPreference(Pref), showIntegratedBanner(String, Pref),
 *   registryCommand(String, Pref), noteGlAdapter(String, String),
 *   nvidiaDriverAvailable(), nvidiaAvailable(), activeInCurrentProcess(),
 *   savedModeActive(), looksIntegrated(String), looksDiscrete(String),
 *   isWindows(), applyToRegistry(String, Pref), queryRegistry(String),
 *   currentJavaExe(), restartProcess(List, Map), enumerateAdapters(),
 *   savedModeLabel(), nvidiaDriverLabel().
 *
 * WHY THE RTX STILL FELL BACK TO INTEL (all fixed here):
 *
 *  1. env() was missing the Wayland/EGL lane. GLX only steers X11; on an
 *     EGL-first context the process kept the Mesa Intel driver because no
 *     __EGL_VENDOR_LIBRARY_FILENAMES was set. env() now carries BOTH lanes
 *     (EGL vendor JSON only when it exists on disk, so a missing ICD can
 *     never blank the context) + the Vulkan lane.
 *
 *  2. A stale desktop-session DRI_PRIME outranked the offload variables
 *     (Mesa wins before the NVIDIA loader is consulted). restartProcess()
 *     now REMOVES every GPU-steering variable first, then applies the
 *     requested mode - the child can never inherit a contradictory Intel
 *     steering from the parent.
 *
 *  3. The restart lost the classpath/java.library.path whenever the OS did
 *     not expose the original argv. The child now inherits java.class.path
 *     and, when the native bridge lives there, java.library.path.
 *
 *  4. user_gpu_prefs.json now persists BOTH the Pref and the explicit Linux
 *     mode ({"pref":"HIGH_PERFORMANCE","linux":"NVIDIA_OFFLOAD"}), written
 *     atomically, self-healing on corrupt content.
 *
 * BOOT LAW: GPU env cannot be changed for a RUNNING process - it must exist
 * before GLFW initializes. The two application paths:
 *   - in-game  : Settings > Graphics > PREFERRED GPU = HIGH PERFORMANCE,
 *               APPLY, then DISPLAY > RESTART GPU NOW (re-execs through
 *               restartProcess with the complete env), and
 *   - direct   : PLAY_LINUX.sh (reads this same file and exports the env
 *               before the JVM starts).
 * Main's boot verify ([gpu] VERIFY OK/FAILED) stays the truth meter.
 */
public final class GpuPrefs {

    public enum Pref { SYSTEM_DEFAULT, POWER_SAVING, HIGH_PERFORMANCE }

    /** the Linux steering modes (the names the tree switches on). */
    public enum LinuxGpu {
        /** no steering - the OS default adapter (the laptop iGPU) */
        SYSTEM_DEFAULT,
        /** classic Mesa DRI_PRIME=1 (the "integrated (dri prime)" mode) */
        DRI_PRIME_1,
        /** NVIDIA PRIME render offload: __NV_PRIME_RENDER_OFFLOAD + GLX + EGL + VK lanes */
        NVIDIA_OFFLOAD;

        public Map<String, String> env() {
            return envFor(this);
        }

        public String label() {
            return switch (this) {
                case SYSTEM_DEFAULT -> "SYSTEM DEFAULT";
                case DRI_PRIME_1 -> "DRI_PRIME=1 (HYBRID / MESA)";
                case NVIDIA_OFFLOAD -> "NVIDIA PRIME OFFLOAD (RTX)";
            };
        }

        /** True when the CURRENT process already runs with this mode's env.
         *  SYSTEM_DEFAULT never claims a steered process (it is the passive
         *  OS default), mirroring the R40 contract. */
        public boolean activeInCurrentProcess() {
            if (this == SYSTEM_DEFAULT) return false;
            if (this == DRI_PRIME_1) {
                return "1".equals(System.getenv("DRI_PRIME"));
            }
            return "1".equals(System.getenv("__NV_PRIME_RENDER_OFFLOAD"))
                && "nvidia".equals(System.getenv("__GLX_VENDOR_LIBRARY_NAME"));
        }
    }

    /** every environment variable this engine ever steers. restartProcess
     *  clears ALL of them from the child before applying the requested mode,
     *  so a desktop-session DRI_PRIME=1 can never outrank the NVIDIA
     *  offload (the R40 defect: saved NVIDIA, restarted, still Intel). */
    private static final String[] STEER_VARS = {
        "__NV_PRIME_RENDER_OFFLOAD",
        "__NV_PRIME_RENDER_OFFLOAD_PROVIDER",
        "__GLX_VENDOR_LIBRARY_NAME",
        "__VK_LAYER_NV_optimus",
        "__EGL_VENDOR_LIBRARY_FILENAMES",
        "__EGL_VENDOR_LIBRARY_DIRS",
        "DRI_PRIME",
    };

    private static final String PREF_FILE = "user_gpu_prefs.json";
    private static volatile Pref cachedPref;
    private static volatile LinuxGpu cachedLinux;
    private static volatile Boolean nvidiaPresent;
    private static volatile Boolean nvidiaProbeCache;
    private static volatile long nvidiaProbeAt;
    private static final long NVIDIA_PROBE_TTL_MS = 30_000L;
    private static volatile String driverLabel;
    private static volatile List<String> adapters;
    /** the live GL context facts, noted by Main at boot (noteGlAdapter). */
    private static volatile String notedVendor;
    private static volatile String notedRenderer;

    private GpuPrefs() {
    }

    // ------------------------------------------------------------------
    // platform basics
    // ------------------------------------------------------------------

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    /** true when the string names an integrated/software adapter (the wrong
     *  GPU for this game). Intel iGPUs, Iris, UHD and software rasterizers
     *  all count - on this project's hybrid laptops "intel" IS the iGPU. */
    public static boolean looksIntegrated(String gpuName) {
        if (gpuName == null) return false;
        String s = gpuName.toLowerCase(Locale.ROOT);
        if (s.contains("nvidia") || s.contains("geforce") || s.contains("rtx") || s.contains("quadro")) {
            return false;
        }
        return s.contains("intel")
            && (s.contains("iris") || s.contains("uhd") || s.contains("arc")
                || s.contains("hd graphics") || s.contains("graphics"));
    }

    public static boolean looksDiscrete(String gpuName) {
        if (gpuName == null || looksIntegrated(gpuName)) return false;
        String s = gpuName.toLowerCase(Locale.ROOT);
        return s.contains("nvidia") || s.contains("geforce") || s.contains("rtx")
            || s.contains("quadro") || s.contains("radeon rx")
            || s.contains("amd radeon") || s.contains("rx ");
    }

    // ------------------------------------------------------------------
    // persistence (user_gpu_prefs.json, CWD - the keybinds.json convention)
    // ------------------------------------------------------------------

    /** the saved preference (SYSTEM_DEFAULT when no/invalid file - never an
     *  exception; a corrupt file self-heals with one warn line). */
    public static Pref load() {
        Pref c = cachedPref;
        if (c != null) return c;
        String[] both = readState();
        cachedPref = both[0] == null ? Pref.SYSTEM_DEFAULT : parsePref(both[0]);
        return cachedPref;
    }

    /** the saved LINUX mode: the explicit "linux" field when present, else
     *  derived from the Pref (HIGH_PERFORMANCE -> NVIDIA_OFFLOAD whenever
     *  the driver exists, else DRI_PRIME_1; others -> SYSTEM_DEFAULT). */
    public static LinuxGpu loadLinux() {
        LinuxGpu c = cachedLinux;
        if (c != null) return c;
        String[] both = readState();
        LinuxGpu m = null;
        if (both[1] != null) {
            m = parseLinux(both[1]);
        }
        if (m == null) {
            m = deriveLinux(parsePref(both[0]));
        }
        cachedLinux = m;
        return m;
    }

    private static LinuxGpu deriveLinux(Pref p) {
        if (p == Pref.HIGH_PERFORMANCE) {
            return nvidiaAvailable() ? LinuxGpu.NVIDIA_OFFLOAD : LinuxGpu.DRI_PRIME_1;
        }
        return LinuxGpu.SYSTEM_DEFAULT;
    }

    private static Pref derivePref(LinuxGpu m) {
        if (m == LinuxGpu.NVIDIA_OFFLOAD || m == LinuxGpu.DRI_PRIME_1) {
            return Pref.HIGH_PERFORMANCE;
        }
        return Pref.SYSTEM_DEFAULT;
    }

    /** persist the preference atomically (write temp + move); pairs it with
     *  the derived Linux mode so the file never holds a contradictory pair. */
    public static void save(Pref pref) {
        LinuxGpu mode = deriveLinux(pref);
        writeState(pref, mode);
        cachedPref = pref;
        cachedLinux = mode;
        System.out.println("[gpu] preference saved -> " + new File(PREF_FILE).getAbsolutePath()
            + " (" + pref.name() + (isWindows() ? "" : ", linux " + mode.name()) + ")");
    }

    /** R40 API (SettingsRegistry's Linux GPU row): persist the explicit
     *  Linux steering mode. The Pref side stays untouched when the file
     *  already has a non-default one; selecting SYSTEM_DEFAULT resets the
     *  whole preference (steering fully off). */
    public static void saveLinux(LinuxGpu mode) {
        Pref p;
        String[] both = readState();
        p = (both[0] != null && mode != LinuxGpu.SYSTEM_DEFAULT)
            ? parsePref(both[0]) : derivePref(mode);
        writeState(p, mode);
        cachedPref = p;
        cachedLinux = mode;
        System.out.println("[gpu] linux mode saved -> " + new File(PREF_FILE).getAbsolutePath()
            + " (" + mode.name() + ", pref " + p.name() + ")");
    }

    /** read {"pref": "...", "linux": "..."} -> [pref|null, linux|null]; any
     *  read problem self-heals to a fresh install (null, null) + one warn. */
    private static String[] readState() {
        try {
            Path f = Paths.get(PREF_FILE);
            if (Files.exists(f)) {
                String txt = Files.readString(f, StandardCharsets.UTF_8);
                return new String[]{valueOf(txt, "pref"), valueOf(txt, "linux")};
            }
        } catch (Exception e) {
            System.err.println("[gpu] " + PREF_FILE + " unreadable (" + e + ") - treating as fresh install");
        }
        return new String[]{null, null};
    }

    private static void writeState(Pref pref, LinuxGpu mode) {
        try {
            Path tmp = Paths.get(PREF_FILE + ".tmp");
            Files.writeString(tmp,
                "{\n  \"pref\": \"" + pref.name() + "\",\n  \"linux\": \"" + mode.name() + "\"\n}\n",
                StandardCharsets.UTF_8);
            try {
                Files.move(tmp, Paths.get(PREF_FILE), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomic) {
                Files.move(tmp, Paths.get(PREF_FILE), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            System.err.println("[gpu] could not write " + PREF_FILE + ": " + e);
        }
    }

    /** '"pref" : "HIGH_PERFORMANCE"' -> the token (null when absent). */
    private static String valueOf(String txt, String key) {
        int i = txt.indexOf("\"" + key + "\"");
        if (i < 0) return null;
        int a = txt.indexOf('"', txt.indexOf(':', i) + 1);
        int b = a >= 0 ? txt.indexOf('"', a + 1) : -1;
        return (a >= 0 && b > a) ? txt.substring(a + 1, b).trim() : null;
    }

    private static Pref parsePref(String v) {
        if (v != null) {
            String t = v.toUpperCase(Locale.ROOT);
            for (Pref e : Pref.values()) {
                if (e.name().equals(t)) return e;
            }
        }
        return Pref.SYSTEM_DEFAULT;
    }

    private static LinuxGpu parseLinux(String v) {
        if (v != null) {
            String t = v.toUpperCase(Locale.ROOT);
            for (LinuxGpu e : LinuxGpu.values()) {
                if (e.name().equals(t)) return e;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // the env maps (the actual RTX lock)
    // ------------------------------------------------------------------

    /** NVIDIA EGL vendor JSON locations in priority order; only set when one
     *  exists, so a missing ICD never blanks the context (Wayland/EGL lane). */
    private static final String[] EGL_ICD_CANDIDATES = {
        "/usr/share/glvnd/egl_vendor.d/10_nvidia.json",
        "/etc/glvnd/egl_vendor.d/10_nvidia.json",
    };

    private static Map<String, String> envFor(LinuxGpu mode) {
        Map<String, String> m = new LinkedHashMap<>();
        if (mode == LinuxGpu.NVIDIA_OFFLOAD) {
            // X11/GLX lane
            m.put("__NV_PRIME_RENDER_OFFLOAD", "1");
            m.put("__GLX_VENDOR_LIBRARY_NAME", "nvidia");
            // Wayland/EGL lane - only when the ICD actually exists on disk
            for (String icd : EGL_ICD_CANDIDATES) {
                if (new File(icd).exists()) {
                    m.put("__EGL_VENDOR_LIBRARY_FILENAMES", icd);
                    break;
                }
            }
            // Vulkan lane (harmless when unused)
            m.put("__VK_LAYER_NV_optimus", "NVIDIA_only");
        } else if (mode == LinuxGpu.DRI_PRIME_1) {
            m.put("DRI_PRIME", "1");
        }
        return m;
    }

    /** re-exec the game with a deterministic GPU environment: every steering
     *  variable is cleared first, then the requested env is applied - a
     *  desktop-session DRI_PRIME can no longer leak into the child and pin
     *  it to the Intel adapter. Classpath and (when the native bridge lives
     *  there) java.library.path are inherited when the OS argv was not
     *  exposed, so the restart can never drop the game onto a bare JVM. */
    public static boolean restartProcess(List<String> args, Map<String, String> env) {
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(currentJavaExe());
            boolean hasCp = false;
            boolean hasLib = false;
            if (args != null) {
                for (String a : args) {
                    if (a == null) continue;
                    if (a.startsWith("-cp") || a.startsWith("-classpath") || a.startsWith("--class-path")) {
                        hasCp = true;
                    }
                    if (a.startsWith("-Djava.library.path")) {
                        hasLib = true;
                    }
                }
            }
            if (!hasCp) {
                String cp = System.getProperty("java.class.path");
                if (cp != null && !cp.isBlank()) {
                    cmd.add("-cp");
                    cmd.add(cp);
                }
            }
            if (!hasLib) {
                String lp = System.getProperty("java.library.path");
                if (lp != null && !lp.isBlank() && new File(lp, "libstrata_rml.so").exists()) {
                    cmd.add("-Djava.library.path=" + lp);
                }
            }
            if (args != null) {
                for (String a : args) {
                    if (a != null) cmd.add(a);
                }
            }
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(new File("").getAbsoluteFile());
            Map<String, String> childEnv = pb.environment();
            for (String k : STEER_VARS) {
                childEnv.remove(k);
            }
            if (env != null) {
                childEnv.putAll(env);
            }
            pb.inheritIO();
            pb.start();
            System.out.println("[gpu] restart: " + String.join(" ", cmd)
                + (env != null && !env.isEmpty() ? "  env=" + env : ""));
            return true;
        } catch (Throwable t) {
            System.err.println("[gpu] restart failed: " + t);
            return false;
        }
    }

    // ------------------------------------------------------------------
    // R40 API - the settings/menu/headless surface
    // ------------------------------------------------------------------

    /** Windows UserGpuPreferences value for a preference (0/1/2). */
    public static int gpuPreference(Pref pref) {
        if (pref == null) return 0;
        return switch (pref) {
            case SYSTEM_DEFAULT -> 0;
            case POWER_SAVING -> 1;
            case HIGH_PERFORMANCE -> 2;
        };
    }

    /** true when the wrong-adapter warning should be shown: an integrated
     *  adapter is active and the saved preference is not HIGH_PERFORMANCE. */
    public static boolean showIntegratedBanner(String gpuName, Pref pref) {
        return looksIntegrated(gpuName) && pref != Pref.HIGH_PERFORMANCE;
    }

    /** the full `reg add` command for the per-exe GPU preference (headless
     *  and applyToRegistry share this exact argv). */
    public static List<String> registryCommand(String exe, Pref pref) {
        List<String> cmd = new ArrayList<>();
        cmd.add("reg");
        cmd.add("add");
        cmd.add("HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences");
        cmd.add("/v");
        cmd.add(exe != null && !exe.isEmpty() ? exe : "<java.exe>");
        cmd.add("/t");
        cmd.add("REG_SZ");
        cmd.add("/d");
        cmd.add("GpuPreference=" + gpuPreference(pref) + ";");
        cmd.add("/f");
        return cmd;
    }

    /** Main notes the live GL context's vendor/renderer here at boot (after
     *  the context is up) so activeInCurrentProcess()/savedModeActive() can
     *  judge the SAVED mode against the REAL adapter without reflection. */
    public static void noteGlAdapter(String vendor, String renderer) {
        notedVendor = vendor;
        notedRenderer = renderer;
        System.out.println("[gpu] live context: vendor=" + vendor + " renderer=" + renderer);
    }

    // ------------------------------------------------------------------
    // Windows registry lane (unchanged behavior; Linux returns info text)
    // ------------------------------------------------------------------

    public static String applyToRegistry(String exe, Pref pref) {
        if (!isWindows()) {
            return "linux: no per-exe registry - the preference lives in "
                + new File(PREF_FILE).getAbsolutePath()
                + "; engage it with RESTART GPU NOW (in-game) or launch through PLAY_LINUX.sh";
        }
        try {
            if (exe == null || exe.isBlank()) {
                return "registry skipped: current java executable path unavailable";
            }
            String data;
            if (pref == Pref.HIGH_PERFORMANCE) {
                data = "GpuPreference=2;";
            } else if (pref == Pref.POWER_SAVING) {
                data = "GpuPreference=1;";
            } else {
                // SYSTEM_DEFAULT: drop the per-exe override
                new ProcessBuilder("reg", "delete",
                    "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences",
                    "/v", exe, "/f").inheritIO().start().waitFor();
                return "registry override removed for " + exe + " (system default)";
            }
            new ProcessBuilder("reg", "add",
                "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences",
                "/v", exe, "/t", "REG_SZ", "/d", data, "/f").inheritIO().start().waitFor();
            return "registry GpuPreference set for " + exe + " (" + data + ")";
        } catch (Exception e) {
            return "registry write failed: " + e;
        }
    }

    public static String queryRegistry(String exe) {
        if (!isWindows() || exe == null || exe.isBlank()) {
            return null;
        }
        try {
            Process p = new ProcessBuilder("reg", "query",
                "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences",
                "/v", exe).redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = p.inputReader()) {
                String line;
                while ((line = r.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            p.waitFor();
            return sb.toString().contains("GpuPreference") ? sb.toString().trim() : null;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // labels + live-state facts for the UI
    // ------------------------------------------------------------------

    public static String label(Pref pref) {
        if (pref == Pref.HIGH_PERFORMANCE) return "HIGH PERFORMANCE (DISCRETE / RTX)";
        if (pref == Pref.POWER_SAVING) return "POWER SAVING (INTEGRATED)";
        return "SYSTEM DEFAULT (OS DECIDES)";
    }

    /** per-mode label (SettingsRegistry's row wording). */
    public static String label(LinuxGpu mode) {
        if (mode == LinuxGpu.NVIDIA_OFFLOAD) return "nvidia offload (rtx)";
        if (mode == LinuxGpu.DRI_PRIME_1) return "integrated (dri prime)";
        return "system default";
    }

    /** one-line summary of the SAVED state (the menu line). */
    public static String label() {
        if (isWindows()) {
            return label(load());
        }
        return label(load()) + " / " + label(loadLinux());
    }

    /** the action line printed when the integrated adapter is the active one. */
    public static String bannerText(String gpuName) {
        return "INTEGRATED ADAPTER ACTIVE (" + gpuName + ") - SWITCH: SETTINGS > GRAPHICS > "
            + "PREFERRED GPU = HIGH PERFORMANCE + APPLY, THEN RESTART GPU NOW "
            + "(OR LAUNCH THROUGH PLAY_LINUX.sh) TO ENGAGE THE RTX";
    }

    public static String savedModeLabel() {
        Pref p = load();
        if (isWindows()) {
            return "SAVED: " + label(p) + " (WINDOWS REGISTRY)";
        }
        return "SAVED: " + label(p) + "  |  LINUX MODE: " + loadLinux();
    }

    /** true when `nvidia-smi` runs and exits 0 (proprietary driver working).
     *  Always false on Windows (that path uses the OS GPU preference instead)
     *  and when the probe cannot run - the caller treats false as "not
     *  available", never as a silent success. Negative results are cached
     *  briefly so the per-frame display bind pass never spawns a process
     *  storm. */
    public static boolean nvidiaDriverAvailable() {
        if (isWindows()) return false;
        Boolean c = nvidiaProbeCache;
        long now = System.currentTimeMillis();
        if (c != null && now - nvidiaProbeAt < NVIDIA_PROBE_TTL_MS) {
            return c;
        }
        boolean ok;
        try {
            Process p = new ProcessBuilder("nvidia-smi").start();
            if (p.waitFor(4, java.util.concurrent.TimeUnit.SECONDS) && p.exitValue() == 0) {
                ok = true;
            } else {
                p.destroyForcibly();
                ok = false;
            }
        } catch (Throwable t) {
            ok = false;
        }
        nvidiaProbeCache = ok;
        nvidiaProbeAt = now;
        return ok;
    }

    /** same, under the R39 name (kept so every existing call site resolves). */
    public static boolean nvidiaAvailable() {
        Boolean c = nvidiaPresent;
        if (c != null) return c;
        boolean ok = new File("/proc/driver/nvidia/version").exists()
            || new File("/dev/nvidia0").exists();
        if (!ok) {
            try {
                Process p = new ProcessBuilder("nvidia-smi", "-L")
                    .redirectErrorStream(true).start();
                p.getInputStream().readAllBytes();
                ok = p.waitFor() == 0;
            } catch (Exception ignore) {
                ok = false;
            }
        }
        nvidiaPresent = ok;
        return ok;
    }

    /** the driver fact for the Settings display tab ("the nvidia-smi
     *  precondition gates the offload" line). The probe result and the
     *  label are kept in lockstep (honesty law: AVAILABLE only when the
     *  nvidia-smi probe actually succeeded). */
    public static String nvidiaDriverLabel() {
        if (isWindows()) {
            return "NVIDIA DRIVER: OS GPU PREFERENCE PATH (NO PRIME PROBE)";
        }
        if (!nvidiaDriverAvailable()) {
            return "NVIDIA DRIVER: NOT AVAILABLE - OFFLOAD STAYS LOCKED TO AUTO";
        }
        String c = driverLabel;
        if (c != null) return c;
        String detail = "";
        try {
            Path f = Paths.get("/proc/driver/nvidia/version");
            if (Files.exists(f)) {
                String line;
                try (BufferedReader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    line = r.readLine();
                }
                if (line != null) {
                    int k = line.indexOf("Kernel Module");
                    String v = k >= 0 ? line.substring(k + "Kernel Module".length()).trim() : line.trim();
                    if (v.length() > 64) v = v.substring(0, 64) + "...";
                    detail = v;
                }
            }
        } catch (Exception ignore) {
        }
        if (detail.isEmpty()) {
            try {
                Process p = new ProcessBuilder("nvidia-smi", "--query-gpu=driver_version",
                    "--format=csv,noheader").redirectErrorStream(true).start();
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = p.inputReader()) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        sb.append(line).append(' ');
                    }
                }
                p.waitFor();
                String v = sb.toString().trim();
                if (!v.isEmpty() && p.exitValue() == 0) {
                    detail = v;
                }
            } catch (Exception ignore) {
            }
        }
        String lab = "NVIDIA DRIVER: AVAILABLE (nvidia-smi OK)"
            + (detail.isEmpty() ? "" : " - " + detail);
        driverLabel = lab;
        return lab;
    }

    /** friendly adapter names for the Settings display tab: nvidia-smi -L
     *  first (full marketing names), then the sysfs DRM cards (vendor
     *  0x10de NVIDIA / 0x8086 Intel / 0x1002 AMD) so hybrid laptops list
     *  BOTH adapters even when only one driver exposes a CLI. */
    public static List<String> enumerateAdapters() {
        List<String> c = adapters;
        if (c != null) return c;
        List<String> out = new ArrayList<>();
        try {
            if (nvidiaAvailable()) {
                Process p = new ProcessBuilder("nvidia-smi", "-L")
                    .redirectErrorStream(true).start();
                try (BufferedReader r = p.inputReader()) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        line = line.trim();
                        if (line.startsWith("GPU ")) {
                            String name = line;
                            int pfx = name.indexOf(':');
                            if (pfx > 0) name = name.substring(pfx + 1).trim();
                            int uuid = name.indexOf(" (UUID");
                            if (uuid > 0) name = name.substring(0, uuid).trim();
                            if (!name.isEmpty() && !out.contains(name)) {
                                out.add(name);
                            }
                        }
                    }
                }
                p.waitFor();
            }
        } catch (Exception ignore) {
        }
        try {
            Path drm = Paths.get("/sys/class/drm");
            if (Files.isDirectory(drm)) {
                try (DirectoryStream<Path> ds = Files.newDirectoryStream(drm, "card[0-9]*")) {
                    for (Path card : ds) {
                        String brand = null;
                        try {
                            Path v = card.resolve("device/vendor");
                            if (Files.exists(v)) {
                                String id = Files.readString(v).trim();
                                if ("0x10de".equalsIgnoreCase(id)) brand = "NVIDIA";
                                else if ("0x8086".equalsIgnoreCase(id)) brand = "Intel";
                                else if ("0x1002".equalsIgnoreCase(id) || "0x1022".equalsIgnoreCase(id)) brand = "AMD";
                            }
                        } catch (Exception ignore) {
                        }
                        if (brand != null) {
                            String friendly = brand + " adapter (" + card.getFileName() + ")";
                            if (!out.contains(friendly)) {
                                out.add(friendly);
                            }
                        }
                    }
                }
            }
        } catch (Exception ignore) {
        }
        if (out.isEmpty()) {
            out.add("ADAPTER ENUMERATION UNAVAILABLE (nvidia-smi and /sys/class/drm)");
        }
        adapters = out;
        return out;
    }

    /** R40 API (Menu/HeadlessTest): is the SAVED GPU mode the one this
     *  process actually runs on? Alias of savedModeActive(). */
    public static boolean activeInCurrentProcess() {
        return savedModeActive();
    }

    /** true when the saved GPU preference is the one this process actually
     *  runs on - the RESTART GPU NOW button appears exactly when it is not.
     *  HIGH_PERFORMANCE requires the live renderer to BE the NVIDIA (or at
     *  least a discrete) adapter; anything else counts as not-active. */
    public static boolean savedModeActive() {
        Pref p = load();
        if (p != Pref.HIGH_PERFORMANCE) {
            return true;
        }
        String name = liveGpuName();
        if (name != null && !name.isEmpty()) {
            return looksDiscrete(name) && !looksIntegrated(name);
        }
        // renderer not up yet: best effort on this process's own env
        return "1".equals(System.getenv("__NV_PRIME_RENDER_OFFLOAD"))
            && "nvidia".equalsIgnoreCase(System.getenv("__GLX_VENDOR_LIBRARY_NAME"));
    }

    /** the live renderer name: the adapter Main noted at boot first, then
     *  bf.gfx.SettingsRegistry.currentRenderer() (reflection: no compile-time
     *  coupling, no crash when the UI layer is not up). */
    private static String liveGpuName() {
        String r = notedRenderer;
        if (r != null && !r.isEmpty()) {
            return r;
        }
        String v = notedVendor;
        if (v != null && !v.isEmpty()) {
            return v;
        }
        try {
            Class<?> c = Class.forName("bf.gfx.SettingsRegistry");
            Object rt = c.getMethod("currentRenderer").invoke(null);
            if (rt != null) {
                Object n = rt.getClass().getField("gpuName").get(rt);
                return n == null ? null : n.toString();
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    /** the running JVM's own executable (ProcessHandle, "java" fallback). */
    public static String currentJavaExe() {
        try {
            String cmd = ProcessHandle.current().info().command().orElse(null);
            if (cmd != null && !cmd.isBlank()) {
                return cmd;
            }
        } catch (Exception ignore) {
        }
        return "java";
    }
}
