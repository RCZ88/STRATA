package bf.gfx;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GpuPrefs {
   public static final String REG_KEY = "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences";
   /** R37 IMPORT-PROOF USER STATE: the game writes user_gpu_prefs.json (a
    * name no project ZIP ships); the shipped gpu_prefs.json is read only as
    * the pre-R37 fallback so an update unzip can never reset the GPU choice. */
   private static final Path FILE = Path.of("gpu_prefs.json");
   private static volatile GpuPrefs.Pref cached;
   private static volatile GpuPrefs.LinuxGpu cachedLinux;
   private static Path gpuPrefsFile() {
      Path d = Path.of("").toAbsolutePath();
      for (Path p = d; p != null; p = p.getParent())
         if (Files.exists(p.resolve("src/main/java/bf/Main.java")) || Files.exists(p.resolve("build.gradle"))) return p.resolve("user_gpu_prefs.json");
      Path old = d.resolve("user_gpu_prefs.json");
      if (Files.exists(old)) return old;
      return Path.of(System.getenv().getOrDefault("XDG_STATE_HOME", System.getProperty("user.home") + "/.local/state"), "strata", "user_gpu_prefs.json");
   }

   public static int gpuPreference(GpuPrefs.Pref var0) {
      return switch (var0) {
         case SYSTEM_DEFAULT -> 0;
         case POWER_SAVING -> 1;
         case HIGH_PERFORMANCE -> 2;
      };
   }

   public static String label(GpuPrefs.Pref var0) {
      return switch (var0) {
         case SYSTEM_DEFAULT -> "SYSTEM DEFAULT";
         case POWER_SAVING -> "POWER SAVING (INTEGRATED)";
         case HIGH_PERFORMANCE -> "HIGH PERFORMANCE (DEDICATED / RTX)";
      };
   }

   public static boolean looksIntegrated(String var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = var0.toLowerCase();
         return var1.contains("intel")
            && (var1.contains("iris") || var1.contains("uhd") || var1.contains("arc") || var1.contains("hd graphics") || var1.contains("graphics"));
      }
   }

   public static boolean looksDiscrete(String var0) {
      if (var0 == null) {
         return false;
      } else if (looksIntegrated(var0)) {
         return false;
      } else {
         String var1 = var0.toLowerCase();
         return var1.contains("nvidia")
            || var1.contains("geforce")
            || var1.contains("rtx")
            || var1.contains("quadro")
            || var1.contains("radeon rx")
            || var1.contains("amd radeon")
            || var1.contains("rx ");
      }
   }

   public static boolean showIntegratedBanner(String var0, GpuPrefs.Pref var1) {
      return looksIntegrated(var0) && var1 != GpuPrefs.Pref.HIGH_PERFORMANCE;
   }

   public static String bannerText(String var0) {
      return "GPU CHECK: THE GAME IS RUNNING ON "
         + (var0 == null ? "AN UNKNOWN" : var0.toUpperCase())
         + " - AN INTEGRATED ADAPTER. SET PREFERRED GPU = HIGH PERFORMANCE AND PRESS SAVE + RESTART TO APPLY, OR USE THE STRATA LAUNCHER (NVIDIA/AMD EXPORT STUB).";
   }

   public static List<String> registryCommand(String var0, GpuPrefs.Pref var1) {
      ArrayList var2 = new ArrayList();
      var2.add("reg");
      var2.add("add");
      var2.add("HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences");
      var2.add("/v");
      var2.add(var0 != null && !var0.isEmpty() ? var0 : "<java.exe>");
      var2.add("/t");
      var2.add("REG_SZ");
      var2.add("/d");
      var2.add("GpuPreference=" + gpuPreference(var1) + ";");
      var2.add("/f");
      return var2;
   }

   public static boolean isWindows() {
      return System.getProperty("os.name", "").toLowerCase().contains("win");
   }

   /** Reads back the UserGpuPreferences registry value for the given exe (Windows only). */
   public static String queryRegistry(String var0) {
      if (!isWindows() || var0 == null || var0.isEmpty()) {
         return null;
      }
      try {
         List<String> var1 = List.of("reg", "query", REG_KEY, "/v", var0);
         Process var2 = new ProcessBuilder(var1).redirectErrorStream(true).start();
         byte[] var3 = var2.getInputStream().readAllBytes();
         int var4 = var2.waitFor();
         String var5 = new String(var3).trim();
         if (var4 == 0 && var5.contains("GpuPreference=")) {
            int var6 = var5.indexOf("GpuPreference=");
            int var7 = Math.min(var5.length(), var5.indexOf(';', var6) > 0 ? var5.indexOf(';', var6) : var5.length());
            return var5.substring(var6, var7) + " (set for " + var0 + ")";
         }
         return null;
      } catch (Exception var8) {
         return null;
      }
   }

   public static String applyToRegistry(String var0, GpuPrefs.Pref var1) {
      if (!isWindows()) {
         return "GPU preference is a Windows feature - this machine (" + System.getProperty("os.name") + ") keeps the system default.";
      } else {
         List var2 = registryCommand(var0, var1);

         try {
            Process var3 = new ProcessBuilder(var2).redirectErrorStream(true).start();
            byte[] var4 = var3.getInputStream().readAllBytes();
            int var5 = var3.waitFor();
            return var5 == 0
               ? "GPU preference saved: " + label(var1) + " for " + var0
               : "reg.exe refused the write (exit " + var5 + "): " + new String(var4).trim();
         } catch (InterruptedException | IOException var6) {
            if (var6 instanceof InterruptedException) {
               Thread.currentThread().interrupt();
            }

            return "GPU preference write failed: " + var6.getMessage();
         }
      }
   }

   public static String currentJavaExe() {
      try {
         return ProcessHandle.current().info().command().orElse(null);
      } catch (Exception var1) {
         return null;
      }
   }

   public static boolean restartProcess(List<String> var0) {
      return restartProcess(var0, Map.of());
   }

   /** ROUND 10: restart WITH environment injection. On Linux hybrid laptops
    * the GL driver is picked from the environment BEFORE the JVM loads -
    * DRI_PRIME / __NV_PRIME_RENDER_OFFLOAD must be set on the CHILD process
    * (env vars are captured at process creation), which the old no-env
    * restart could never do. */
   public static boolean restartProcess(List<String> var0, Map<String, String> var1) {
      String var2 = currentJavaExe();
      if (var2 == null) {
         return false;
      } else {
         ArrayList var3 = new ArrayList();
         var3.add(var2);
         var3.addAll(var0);

         try {
            ProcessBuilder var4 = new ProcessBuilder(var3).inheritIO();
            if (var1 != null && !var1.isEmpty()) {
               for (Map.Entry<String, String> e : var1.entrySet()) {
                  if (e.getValue() == null) {
                     var4.environment().remove(e.getKey()); // R40: explicit removal marker
                  } else {
                     var4.environment().put(e.getKey(), e.getValue()); // overlay, never replace
                  }
               }
            }

            System.out.println("[gpu] restart argv: " + String.join(" ", var3));
            var4.start();
            return true;
         } catch (IOException var5) {
            return false;
         }
      }
   }

   public static GpuPrefs.Pref load() {
      if (cached != null) {
         return cached;
      } else {
         GpuPrefs.Pref var0 = GpuPrefs.Pref.SYSTEM_DEFAULT;

         try {
            // R37: the user file wins; gpu_prefs.json only seeds a pre-R37
            // install that never saved.
            Path user = gpuPrefsFile(); Path src = Files.exists(user) ? user : FILE;
            if (Files.exists(src)) {
               String var1 = Files.readString(src).trim();
               // ROUND 10: the file now carries the Linux GPU mode on its
               // second line; the Windows pref stays the first line.
               String var2 = var1.split("\n")[0].trim();

               for (GpuPrefs.Pref var5 : GpuPrefs.Pref.values()) {
                  if (var5.name().equalsIgnoreCase(var2)) {
                     var0 = var5;
                  }
               }
            }
         } catch (Exception var6) {
         }

         cached = var0;
         return var0;
      }
   }

   /** R14B P0: best-effort adapter ENUMERATION for the settings screen's
    *  "DETECTED ADAPTERS" row (separate from the live GL renderer, which is
    *  reported from the actual context). Linux reads /sys/class/drm; Windows
    *  shells wmic. Returns a human list; empty = enumeration unavailable. */
   public static java.util.List<String> enumerateAdapters() {
      java.util.ArrayList<String> out = new java.util.ArrayList<>();
      if (!isWindows()) {
         try {
            java.nio.file.Path drm = java.nio.file.Path.of("/sys/class/drm");
            if (Files.isDirectory(drm)) {
               try (java.util.stream.Stream<java.nio.file.Path> cards = Files.list(drm)) {
                  for (java.nio.file.Path card : (Iterable<java.nio.file.Path>) cards.filter(p -> {
                     String n = p.getFileName().toString();
                     return n.startsWith("card") && !n.contains("-");
                  })::iterator) {
                     try {
                        String vendor = Files.readString(card.resolve("device/vendor")).trim();
                        String product = Files.readString(card.resolve("device/product")).trim();
                        String brand = switch (vendor) {
                           case "0x8086" -> "INTEL";
                           case "0x10de" -> "NVIDIA";
                           case "0x1002", "0x1022" -> "AMD";
                           default -> vendor;
                        };
                        String label = brand + " [" + product + "]";
                        if (!out.contains(label)) out.add(label);
                     } catch (Exception ignore) { }
                  }
               }
            }
         } catch (Exception ignore) { }
      } else {
         try {
            Process p = new ProcessBuilder("wmic", "path", "win32_VideoController", "get", "name")
               .redirectErrorStream(true).start();
            String outText = new String(p.getInputStream().readAllBytes()).trim();
            p.waitFor();
            for (String line : outText.split("\n")) {
               String t = line.trim();
               if (!t.isEmpty() && !t.equalsIgnoreCase("name")) out.add(t.toUpperCase());
            }
         } catch (Exception ignore) { }
      }
      return out;
   }

   /** R14B P0: the current SAVED preference as a display label (the settings
    *  row shows it separately from the ACTIVE renderer so a not-yet-applied
    *  preference can never masquerade as the running adapter). */
   public static String savedModeLabel() {
      if (isWindows()) {
         return "SAVED: " + label(load());
      } else {
         return "SAVED: " + loadLinux().label();
      }
   }

   /** R14B P0: true when the SAVED gpu mode is already the one this process
    *  booted with (Linux: the env vars match; Windows: assumed true until the
    *  registry pref changes). False = a restart is still pending. */
   public static boolean savedModeActive() {
      if (isWindows()) {
         return true;
      } else {
         GpuPrefs.LinuxGpu mode = loadLinux();
         if (mode == GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD) return (glVendor + " " + glRenderer).toLowerCase().contains("nvidia");
         return mode == GpuPrefs.LinuxGpu.SYSTEM_DEFAULT || mode.activeInCurrentProcess();
      }
   }

   // ---- UI INTEGRATION HANDOFF section 3: the NVIDIA driver precondition ----
   // PRIME render offload only works when the proprietary driver is actually
   // installed and loadable (RPM Fusion akmod built; Secure Boot needs the MOK
   // enrolled). Probing with nvidia-smi (4 s timeout) is the honest check the
   // handoff demands: when it fails the settings screen must SAY the driver
   // is unavailable and the apply must refuse instead of offering a restart
   // that boots on the iGPU again. Negative results are cached briefly so the
   // per-frame display bind pass never spawns a process storm.
   private static volatile Boolean nvidiaProbeCache;
   private static volatile long nvidiaProbeAt;
   private static final long NVIDIA_PROBE_TTL_MS = 30_000L;

   /** true when `nvidia-smi` runs and exits 0 (proprietary driver working).
    *  Always false on Windows (that path uses the OS GPU preference instead)
    *  and when the probe cannot run - the caller treats false as "not
    *  available", never as a silent success. */
   public static boolean nvidiaDriverAvailable() {
      if (isWindows()) {
         return false;
      }
      Boolean cachedProbe = nvidiaProbeCache;
      long now = System.currentTimeMillis();
      if (cachedProbe != null && now - nvidiaProbeAt < NVIDIA_PROBE_TTL_MS) {
         return cachedProbe;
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

   /** display-screen label for the driver precondition row (three-facts law:
    *  this is the DRIVER fact, distinct from saved preference / detected
    *  adapters / active renderer). */
   public static String nvidiaDriverLabel() {
      if (isWindows()) {
         return "NVIDIA DRIVER: OS GPU PREFERENCE PATH (NO PRIME PROBE)";
      }
      return nvidiaDriverAvailable()
         ? "NVIDIA DRIVER: AVAILABLE (nvidia-smi OK) - OFFLOAD OFFERABLE"
         : "NVIDIA DRIVER: NOT AVAILABLE - OFFLOAD STAYS LOCKED TO AUTO";
   }

   private static volatile String glVendor = "", glRenderer = "";
   public static void noteGlAdapter(String vendor, String renderer) { glVendor = vendor == null ? "" : vendor; glRenderer = renderer == null ? "" : renderer; }
   public static void save(GpuPrefs.Pref var0) {
      cached = var0;

      try {
         Path f = gpuPrefsFile(); Files.createDirectories(f.toAbsolutePath().getParent()); Files.writeString(f, var0.name() + "\n" + loadLinux().name());
      } catch (Exception var2) {
      }
   }

   /** ROUND 10: the Linux/hybrid GPU selection (in-game toggle). The chosen
    * mode's env vars are injected into the restart child process. */
   public static GpuPrefs.LinuxGpu loadLinux() {
      if (cachedLinux != null) {
         return cachedLinux;
      } else {
         GpuPrefs.LinuxGpu var0 = GpuPrefs.LinuxGpu.SYSTEM_DEFAULT;

         try {
            Path user = gpuPrefsFile(); Path src = Files.exists(user) ? user : FILE;
            if (Files.exists(src)) {
               String[] var1 = Files.readString(src).trim().split("\n");
               if (var1.length >= 2) {
                  for (GpuPrefs.LinuxGpu var5 : GpuPrefs.LinuxGpu.values()) {
                     if (var5.name().equalsIgnoreCase(var1[1].trim())) {
                        var0 = var5;
                     }
                  }
               }
            }
         } catch (Exception var6) {
         }

         cachedLinux = var0;
         return var0;
      }
   }

   public static void saveLinux(GpuPrefs.LinuxGpu var0) {
      cachedLinux = var0;

      try {
         Path f = gpuPrefsFile(); Files.createDirectories(f.toAbsolutePath().getParent()); Files.writeString(f, load().name() + "\n" + var0.name());
      } catch (Exception var2) {
      }
   }

   private GpuPrefs() {
   }

   public static enum Pref {
      SYSTEM_DEFAULT,
      POWER_SAVING,
      HIGH_PERFORMANCE;
   }

   /** ROUND 10: Linux/hybrid GPU modes. These become CHILD-PROCESS env vars
    * at restart time - the only moment the GL driver can be re-picked
    * (DRI_PRIME / __NV_PRIME_RENDER_OFFLOAD are read by the driver loader
    * before the JVM starts; a live process cannot switch adapters). */
   public static enum LinuxGpu {
      SYSTEM_DEFAULT,
      DRI_PRIME_1,
      NVIDIA_OFFLOAD;

      public String label() {
         return switch (this) {
            case SYSTEM_DEFAULT -> "SYSTEM DEFAULT";
            case DRI_PRIME_1 -> "DRI_PRIME=1 (HYBRID / MESA)";
            case NVIDIA_OFFLOAD -> "NVIDIA PRIME OFFLOAD (RTX)";
         };
      }

      public Map<String, String> env() {
         LinkedHashMap var1 = new LinkedHashMap();
         switch (this) {
            case DRI_PRIME_1:
               var1.put("DRI_PRIME", "1");
               break;
            case NVIDIA_OFFLOAD:
               // R40: PRIME offload needs the NVIDIA GLX pair + the Optimus
               // Vulkan layer selector; DRI_PRIME is Mesa-to-Mesa only and was
               // why a restart could still land on the Intel iGPU.
               var1.put("__NV_PRIME_RENDER_OFFLOAD", "1");
               var1.put("__GLX_VENDOR_LIBRARY_NAME", "nvidia");
               var1.put("__VK_LAYER_NV_optimus", "NVIDIA_only");
               String egl = "/usr/share/glvnd/egl_vendor.d/10_nvidia.json";
               if (new java.io.File(egl).isFile()) var1.put("__EGL_VENDOR_LIBRARY_FILENAMES", egl);
               var1.put("DRI_PRIME", null);
               var1.put("WAYLAND_DISPLAY", null);
         }

         return var1;
      }

      /** True when the CURRENT process already runs with this mode's env. */
      public boolean activeInCurrentProcess() {
         Map<String, String> var1 = this.env();
         if (var1.isEmpty()) {
            return false;
         } else {
            for (String var3 : var1.keySet()) {
               String want = var1.get(var3);
               if (want == null) {
                  // explicit env removal marker (e.g. DRI_PRIME for NVIDIA)
                  if (System.getenv(var3) != null && !System.getenv(var3).isEmpty()) {
                     return false;
                  }
               } else if (!want.equals(System.getenv(var3))) {
                  return false;
               }
            }

            return true;
         }
      }
   }
}
