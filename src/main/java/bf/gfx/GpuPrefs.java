package bf.gfx;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class GpuPrefs {
   public static final String REG_KEY = "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences";
   private static final Path FILE = Path.of("gpu_prefs.json");
   private static volatile Pref cached;

   public static int gpuPreference(Pref var0) {
      return switch (var0) {
         case SYSTEM_DEFAULT -> 0;
         case POWER_SAVING -> 1;
         case HIGH_PERFORMANCE -> 2;
      };
   }

   public static String label(Pref var0) {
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

   public static boolean showIntegratedBanner(String var0, Pref var1) {
      return looksIntegrated(var0) && var1 != Pref.HIGH_PERFORMANCE;
   }

   public static String bannerText(String var0) {
      return "GPU CHECK: THE GAME IS RUNNING ON "
         + (var0 == null ? "AN UNKNOWN" : var0.toUpperCase())
         + " - AN INTEGRATED ADAPTER. SET PREFERRED GPU = HIGH PERFORMANCE AND PRESS SAVE + RESTART TO APPLY, OR USE THE STRATA LAUNCHER (NVIDIA/AMD EXPORT STUB).";
   }

   public static List<String> registryCommand(String var0, Pref var1) {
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

   public static String applyToRegistry(String var0, Pref var1) {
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
      String var1 = currentJavaExe();
      if (var1 == null) {
         return false;
      } else {
         ArrayList var2 = new ArrayList();
         var2.add(var1);
         var2.addAll(var0);

         try {
            new ProcessBuilder(var2).inheritIO().start();
            return true;
         } catch (IOException var4) {
            return false;
         }
      }
   }

   public static Pref load() {
      if (cached != null) {
         return cached;
      } else {
         Pref var0 = Pref.SYSTEM_DEFAULT;

         try {
            if (Files.exists(FILE)) {
               String var1 = Files.readString(FILE).trim();

               for (Pref var5 : Pref.values()) {
                  if (var5.name().equalsIgnoreCase(var1)) {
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

   public static void save(Pref var0) {
      cached = var0;

      try {
         Files.writeString(FILE, var0.name());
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
}
