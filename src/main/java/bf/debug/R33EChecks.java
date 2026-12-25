package bf.debug;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R33E battery - the SETTINGS-APPLY law (design doc section 4).
 *
 * The operator directive: "ALL BUTTONS AND SLIDERS WORK AND APPLY THE
 * SETTING." Made executable: EVERY row in the settings registry must carry
 * proof of a live consumer - either an apply case in the registry's apply
 * switch (stage -> apply -> persistence key + subsystem) or a verified
 * live-read needle in the consuming subsystem. A row without either is a
 * FAIL, not a warning.
 *
 *   E1: the 45-row consumer law (apply case OR verified live read).
 *   E2: a live end-to-end apply probe (stage camera.feelRoll=75 ->
 *       apply -> the Settings store holds feelRollScale 0.75).
 *   E3: the NVIDIA/PRIME configuration surface (the display.gpuMode row,
 *       the GpuPrefs vendor-ID preflight + nvidia-smi probe + PRIME env
 *       injection, the integrated-adapter warning in Main).
 */
public final class R33EChecks {
   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name, ok, detail);
   }

   private static String src(String rel) {
      try {
         return Files.readString(Path.of(rel));
      } catch (Throwable t) {
         return "";
      }
   }

   /** Verified live-read needles: row id -> {file, needle}. */
   private static final String[][] LIVE_READS = {
       {"graphics.ssr", "src/main/java/bf/gfx/Settings.java", "this.bool(\"ssr\")"},
       {"graphics.gtao", "src/main/java/bf/gfx/Settings.java", "this.bool(\"gtao\")"},
       {"graphics.taa", "src/main/java/bf/gfx/Settings.java", "this.bool(\"taa\")"},
       {"graphics.pom", "src/main/java/bf/gfx/Settings.java", "this.bool(\"pom\", false)"},
       {"graphics.fog", "src/main/java/bf/gfx/Settings.java", "this.bool(\"fog\")"},
       {"graphics.vignette", "src/main/java/bf/gfx/Settings.java", "this.bool(\"vignette\")"},
       {"graphics.waterWaves", "src/main/java/bf/gfx/Renderer.java", "bool(\"waterWaves\")"},
       {"graphics.rainWetness", "src/main/java/bf/gfx/Renderer.java", "bool(\"rainWetness\", true)"},
       {"graphics.rainWetness#2", "src/main/java/bf/world/WetnessSystem.java", "bool(\"rainWetness\", true)"},
       {"display.mode", "src/main/java/bf/ui/kit/DisplayService.java", "byId(\"display.mode\")"},
       {"display.resolution", "src/main/java/bf/ui/kit/DisplayService.java", "byId(\"display.resolution\")"},
       {"display.refresh", "src/main/java/bf/ui/kit/DisplayService.java", "byId(\"display.refresh\")"},
       {"display.monitor", "src/main/java/bf/ui/kit/DisplayService.java", "byId(\"display.monitor\")"},
   };

   public static void run() {
      String registry = src("src/main/java/bf/gfx/SettingsRegistry.java");

      // =====================================================================
      // E1: the 45-row consumer law
      // =====================================================================
      var all = bf.gfx.SettingsRegistry.all();
      int covered = 0;
      StringBuilder missing = new StringBuilder();
      for (var st : all) {
         boolean ok = registry.contains("case \"" + st.id + "\"");
         if (!ok) {
            for (String[] needle : LIVE_READS) {
               if (needle[0].equals(st.id)
                   && src(needle[1]).contains(needle[2])) {
                  ok = true;
                  break;
               }
            }
         }
         if (ok) {
            covered++;
         } else {
            missing.append(st.id).append("; ");
         }
      }
      check("r33e settings E1: EVERY registry row (" + all.size() + "/"
            + all.size() + ") carries a proven live consumer - an apply case "
            + "in the registry switch OR a verified live-read in the "
            + "consuming subsystem (the operator's 'all buttons and sliders "
            + "work and apply' demand, executable)",
          covered == all.size() && all.size() == 45,
          covered == all.size() ? "45/45 rows apply" : "NO CONSUMER: " + missing);

      // =====================================================================
      // E2: a live end-to-end apply probe (stage -> apply -> store)
      // =====================================================================
      try {
         double before = bf.gfx.Settings.get().num("feelRollScale", -999.0);
         boolean staged = bf.gfx.SettingsRegistry.stage("camera.feelRoll", 75);
         bf.gfx.SettingsRegistry.apply();
         double after = bf.gfx.Settings.get().num("feelRollScale", -999.0);
         boolean restored = false;
         if (before != -999.0 && before != 75.0 / 100.0) {
            // restore the pre-probe value through the same plumbing
            bf.gfx.SettingsRegistry.stage(
                "camera.feelRoll", (int) Math.round(before * 100.0));
            bf.gfx.SettingsRegistry.apply();
            restored = true;
         }
         check("r33e settings E2: the apply plumbing works end to end - "
             + "stage(camera.feelRoll, 75) -> applyStaged() -> the store "
             + "reads feelRollScale " + after + " (the slider law, live)",
             staged && Math.abs(after - 0.75) < 1.0E-9,
             "staged=" + staged + " after=" + after + " restored=" + restored);
      } catch (Throwable t) {
         check("r33e settings E2: apply probe", false, "threw " + t);
      }

      // =====================================================================
      // E3: the NVIDIA / PRIME configuration surface
      // =====================================================================
      String main = src("src/main/java/bf/Main.java");
      String gpuPrefs = src("src/main/java/bf/gfx/GpuPrefs.java");
      boolean e3 = registry.contains("case \"display.gpuMode\"")
          && main.contains("GpuPrefs.looksIntegrated")
          && main.contains("NVIDIA_OFFLOAD")
          && gpuPrefs.contains("0x10de")
          && gpuPrefs.contains("nvidiaDriverAvailable")
          && gpuPrefs.contains("__NV_PRIME_RENDER_OFFLOAD")
          && gpuPrefs.contains("DRI_PRIME");
      check("r33e settings E3: the NVIDIA configuration surface is real - "
          + "the display.gpuMode row applies through GpuPrefs (vendor-ID "
          + "0x10de preflight, nvidia-smi driver probe, PRIME offload env "
          + "injection on restart, DRI_PRIME Mesa fallback) and Main warns "
          + "on integrated adapters with the Settings > Graphics pointer",
          e3, e3 ? "preflight surface complete" : "SURFACE PIN MISSING");

      System.out.println("=== R33EChecks complete (settings-apply law) ===");
   }
}
