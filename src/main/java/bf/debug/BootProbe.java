package bf.debug;

import bf.game.BlockRegistry;
import bf.gfx.Atlas;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * v5.6.3 BootProbe - the launch-time integrity gate behind the self-healing
 * launcher (play-linux-mac.sh / PLAY_WINDOWS.bat).
 *
 * WHY THIS EXISTS: the player installs updates by unzipping a delivery over an
 * existing game directory. A partial or interrupted copy-paste leaves
 * build/classes in a MIXED state (some files new, some old, some missing) - which
 * is exactly how "NoClassDefFoundError: bf/debug/StallWatchdog$QueueDepths"
 * happened, and how rendering bugs that exist in NO shipped build can appear on
 * one machine. The launcher now probes the class set BEFORE starting the game
 * and, when the probe fails, performs a clean rebuild from the shipped sources.
 *
 * Modes (first argument):
 *   integrity       - load + link every *.class under the running code source.
 *                     Exit 0 = healthy, 42 = broken (broken classes listed),
 *                     2 = classes dir could not be located.
 *   stamp           - print the BUILD_STAMP this probe was compiled with. The
 *                     launcher compares it with build/classes/.build-stamp to
 *                     detect a stale or partially-updated install.
 *   atlas <file.png>- headless-bake the block atlas (packaged + local registry
 *                     rules, exactly like a real boot) and write it as a PNG
 *                     contact sheet. Prints a color audit: distinct colors and
 *                     whether any tile is the flat debug/magenta "missing art"
 *                     tile. This is the direct, runnable answer to "are the
 *                     textures even loading?".
 *   selftest        - run integrity + atlas summary in one go, always exit 0
 *                     (used by HeadlessTest, which asserts on the console text
 *                     separately through verifyOwnClassesDir()).
 */
public final class BootProbe {
   /** Must match the stamp the build scripts write into build/classes/.build-stamp. */
   public static final String BUILD_STAMP = "v5.6.3";

   private BootProbe() {
   }

   public static void main(String[] args) {
      String mode = args.length > 0 ? args[0] : "integrity";
      switch (mode) {
         case "stamp":
            System.out.println(BUILD_STAMP);
            break;
         case "atlas":
            dumpAtlas(args.length > 1 ? args[1] : "atlas_dump.png");
            break;
         case "integrity": {
            List<String> broken = verifyOwnClassesDir();
            if (broken == null) {
               System.out.println("[probe] could not locate the classes directory");
               System.exit(2);
            } else if (!broken.isEmpty()) {
               System.out.println("[probe] " + broken.size() + " broken class file(s) in this install:");
               int shown = 0;
               for (String b : broken) {
                  System.out.println("   " + b);
                  if (++shown >= 20) {
                     System.out.println("   ... and " + (broken.size() - shown) + " more");
                     break;
                  }
               }
               System.exit(42);
            } else {
               System.out.println("[probe] class set integrity OK (" + countOwnClassFiles() + " classes checked)");
            }
            break;
         }
         case "selftest": {
            List<String> broken = verifyOwnClassesDir();
            System.out.println("[probe] selftest: broken=" + (broken == null ? "?" : broken.size())
               + " classes=" + countOwnClassFiles() + " stamp=" + BUILD_STAMP);
            break;
         }
         case "verify": {
            int rc = verifyManifest(args.length > 1 ? args[1] : "packaging/manifest-sha256.txt");
            System.exit(rc);
            break;
         }
         default:
            System.out.println("usage: bf.debug.BootProbe [integrity|stamp|atlas <file.png>|verify <manifest>|selftest]");
            System.exit(64);
      }
   }

   /** Resolves build/classes from THIS class's own code source, so the probe
    * works no matter which directory the JVM was launched from. */
   public static Path ownClassesDir() {
      try {
         java.net.URL var0 = BootProbe.class.getProtectionDomain().getCodeSource().getLocation();
         if (var0 != null) {
            Path var1 = Path.of(var0.toURI());
            if (Files.isDirectory(var1)) {
               return var1;
            }
         }
      } catch (Exception var3) {
      }

      return Path.of("build/classes");
   }

   /**
    * Loads and links (no static init) every .class file under the running code
    * source. A partially copied build - e.g. a new StallWatchdog.class whose
    * StallWatchdog$QueueDepths.class never arrived - fails here instead of at
    * the player's next save. Returns the broken class names (empty = healthy),
    * or null when the classes dir cannot be resolved.
    */
   public static List<String> verifyOwnClassesDir() {
      return verifyClassesDir(ownClassesDir());
   }

   public static List<String> verifyClassesDir(Path var0) {
      if (var0 == null || !Files.isDirectory(var0)) {
         return null;
      }

      List<String> var1 = new ArrayList<>();
      List<Path> var2 = new ArrayList<>();

      try {
         collectClassFiles(var0, var2);
      } catch (IOException var7) {
         return null;
      }

      ClassLoader var3 = BootProbe.class.getClassLoader();

      for (Path var5 : var2) {
         String var6 = classNameFor(var0, var5);

         try {
            Class.forName(var6, false, var3);
         } catch (Throwable var8) {
            var1.add(var6 + "  <-  " + var8);
         }
      }

      return var1;
   }

   public static int countOwnClassFiles() {
      try {
         List<Path> var0 = new ArrayList<>();
         collectClassFiles(ownClassesDir(), var0);
         return var0.size();
      } catch (Exception var2) {
         return -1;
      }
   }

   private static void collectClassFiles(Path var0, List<Path> var1) throws IOException {
      try (var var2 = Files.walk(var0)) {
         var2.filter(var1x -> var1x.toString().endsWith(".class") && !var1x.getFileName().toString().startsWith("."))
            .forEach(var1::add);
      }
   }

   private static String classNameFor(Path var0, Path var1) {
      String var2 = var0.relativize(var1).toString().replace('\\', '/');
      var2 = var2.substring(0, var2.length() - ".class".length());
      return var2.replace('/', '.');
   }

   /** Checks every file listed in the sha256 manifest (lines of
    * "<64-hex>  <relative/path>"). Returns 0 when the install is complete and
    * byte-identical to the shipped build, 5 otherwise. This is how a partial
    * copy-paste update gets diagnosed precisely. */
   public static int verifyManifest(String var0) {
      Path var1 = Path.of(var0);
      if (!Files.isRegularFile(var1)) {
         System.out.println("[verify] manifest not found: " + var1);
         return 5;
      }

      int var2 = 0;
      int var3 = 0;
      int var4 = 0;
      List<String> var5 = new ArrayList<>();

      try {
         for (String var7 : Files.readAllLines(var1)) {
            if (var7.isBlank()) {
               continue;
            }

            String var8 = var7.substring(0, 64).toLowerCase();
            String var9 = var7.substring(64).trim();
            if (var9.startsWith("*")) {
               var9 = var9.substring(1);
            }

            var2++;
            Path var10 = Path.of(var9);
            if (!Files.isRegularFile(var10)) {
               var3++;
               var5.add("MISSING  " + var9);
            } else {
               String var11 = sha256File(var10);
               if (var11 == null || !var11.equals(var8)) {
                  var4++;
                  var5.add("CHANGED  " + var9);
               }
            }
         }
      } catch (Exception var12) {
         System.out.println("[verify] manifest read failed: " + var12);
         return 5;
      }

      for (int var13 = 0; var13 < var5.size() && var13 < 40; var13++) {
         System.out.println("   " + var5.get(var13));
      }

      if (var5.size() > 40) {
         System.out.println("   ... and " + (var5.size() - 40) + " more");
      }

      System.out.println("[verify] " + (var2 - var3 - var4) + " files OK, " + var3 + " missing, " + var4 + " changed (of " + var2 + ")");
      if (var3 == 0 && var4 == 0) {
         System.out.println("[verify] install is complete and byte-identical to the shipped build");
         return 0;
      }

      System.out.println("[verify] FIX: re-extract the FULL zip over this folder so every listed file is present, then run again.");
      return 5;
   }

   private static String sha256File(Path var0) {
      try {
         java.security.MessageDigest var1 = java.security.MessageDigest.getInstance("SHA-256");
         try (var var2 = Files.newInputStream(var0)) {
            byte[] var3 = new byte[65536];

            int var4;
            while ((var4 = var2.read(var3)) > 0) {
               var1.update(var3, 0, var4);
            }
         }

         StringBuilder var5 = new StringBuilder();
         for (byte var6 : var1.digest()) {
            var5.append(String.format("%02x", var6));
         }

         return var5.toString();
      } catch (Exception var7) {
         return null;
      }
   }

   /** Bakes the real atlas (same code path as boot) and audits its colors.
    * Prints PASS/FAIL lines and writes a PNG contact sheet for eyeballing. */
   public static void dumpAtlas(String var0) {
      try {
         BlockRegistry.load();
         Atlas var1 = new Atlas();
         var1.bake(BlockRegistry.get());
         int[] var2 = var1.debugAlbedo();
         int var3 = var1.layers();
         Map<Integer, Integer> var4 = new HashMap<>();
         int var5 = 0;
         int var6 = 0;

         for (int var7 = 0; var7 < var3; var7++) {
            int var8 = 0;
            boolean var9 = true;
            int var10 = var2[var7 * 256] & 0xFFFFFF;

            for (int var11 = 0; var11 < 256; var11++) {
               int var12 = var2[var7 * 256 + var11];
               int var13 = var12 & 0xFFFFFF;
               var4.merge(var13, 1, Integer::sum);
               if (var12 >>> 24 != 0) {
                  var8++;
                  if (var13 != var10) {
                     var9 = false;
                  }
               }
            }

            if (var9 && var8 == 256 && var10 == 0xFF00FF) {
               var5++;
            }

            if (var8 == 0) {
               var6++;
            }
         }

         int var14 = 32;
         int var15 = (var3 + var14 - 1) / var14;
         BufferedImage var16 = new BufferedImage(var14 * 16, var15 * 16, 2);

         for (int var17 = 0; var17 < var3; var17++) {
            int var18 = var17 / var14 * 16;
            int var19 = var17 % var14 * 16;

            for (int var20 = 0; var20 < 16; var20++) {
               for (int var21 = 0; var21 < 16; var21++) {
                  var16.setRGB(var19 + var21, var18 + var20, var2[var17 * 256 + var20 * 16 + var21]);
               }
            }
         }

         File var22 = new File(var0);
         ImageIO.write(var16, "png", var22);
         System.out.println("[probe] atlas bake: " + var3 + " layers, " + var4.size() + " distinct colors, "
            + var5 + " magenta debug tiles, " + var6 + " empty layers");
         System.out.println("[probe] atlas dump written: " + var22.getAbsolutePath());
         System.out.println("[probe] textures load " + (var5 == 0 && var4.size() > 500 ? "CORRECTLY" : "WITH DATA PROBLEMS")
            + " (expect 0 debug tiles and hundreds of distinct colors)");
      } catch (Throwable var23) {
         var23.printStackTrace();
         System.exit(3);
      }
   }
}
