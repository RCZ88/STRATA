package bf.debug;

import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.gfx.Atlas;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
 *   integrity       - load + link every *.class under the running code source
 *                     AND resolve every class each one references (constant-
 *                     pool scan, no static init ever runs). Catches the
 *                     "World.class new but World$LightScratch.class never
 *                     copied" mixed-install failure that a plain load pass
 *                     passes. Exit 0 = healthy, 42 = broken (listed),
 *                     2 = classes dir could not be located.
 *   lwjgl           - verify lib/ holds ONE consistent LWJGL version family
 *                     (core == every binding == every natives jar). Exit 0
 *                     = consistent, 42 = broken (details printed).
 *   lwjglfix        - same scan, but MOVES offending duplicate/foreign-version
 *                     jars into lib/stale/ (never deletes) so an unzip-over-
 *                     install stops printing "[LWJGL] Incompatible Java and
 *                     native library versions". Exit 0 = clean now.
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
   public static final String BUILD_STAMP = "STRATA-1.0.2";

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
         case "icons":
            dumpIcons(args.length > 1 ? args[1] : "icons_dump.png");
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
         case "lwjgl": {
            List<String> problems = lwjglConsistency(false);
            if (problems.isEmpty()) {
               System.out.println("[probe] LWJGL jar set consistent (" + lwjglJarCount() + " lwjgl jars)");
            } else {
               for (String p : problems) System.out.println("[probe] " + p);
               System.out.println("[probe] FIX: delete the listed jars (or move them to lib/stale/) and re-extract the release zip over lib/");
            }
            System.exit(problems.isEmpty() ? 0 : 42);
            break;
         }
         case "lwjglfix": {
            List<String> problems = lwjglConsistency(true);
            for (String p : problems) System.out.println("[probe] " + p);
            System.out.println("[probe] lwjglfix: " + (problems.isEmpty()
               ? "lib/ is consistent now (" + lwjglJarCount() + " lwjgl jars)"
               : "PROBLEMS REMAIN after automatic repair - manual cleanup required"));
            System.exit(problems.isEmpty() ? 0 : 42);
            break;
         }
         default:
            System.out.println("usage: bf.debug.BootProbe [integrity|stamp|atlas <file.png>|icons <file.png>|verify <manifest>|selftest|lwjgl|lwjglfix]");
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

      // STRATA-1.0.1 RESOLUTION PASS: a plain load pass PASSES a mixed install
      // where World.class arrived but the nested World$LightScratch.class it
      // references never did - the game then dies at World.<clinit> with
      // NoClassDefFoundError exactly like the operator's Fedora log. Scanning
      // each constant pool and resolving every referenced type (still without
      // running any static initializer) closes that gap for good.
      Set<String> knownGood = new HashSet<>();
      Set<String> knownMissing = new HashSet<>();

      for (Path var5 : var2) {
         String var6 = classNameFor(var0, var5);
         Set<String> refs;

         try {
            refs = referencedClasses(var5);
         } catch (Throwable var9) {
            var1.add(var6 + "  <-  unreadable class file (" + var9 + ")");
            continue;
         }

         for (String ref : refs) {
            if (knownGood.contains(ref) || isJvmOrJdkName(ref)) {
               continue;
            }
            if (knownMissing.contains(ref)) {
               var1.add(var6 + "  ->  " + ref + " (missing)");
               break;
            }

            try {
               Class.forName(ref, false, var3);
               knownGood.add(ref);
            } catch (ClassNotFoundException | NoClassDefFoundError var10) {
               knownMissing.add(ref);
               var1.add(var6 + "  ->  " + ref + " (missing)");
               break;
            } catch (Throwable var11) {
               // present but restricted/unusual (e.g. non-exported JDK module):
               // the class exists - not a mixed-install defect.
               knownGood.add(ref);
            }
         }
      }

      return var1;
   }

   private static boolean isJvmOrJdkName(String var0) {
      return var0.startsWith("java.") || var0.startsWith("javax.") || var0.startsWith("jdk.")
         || var0.startsWith("sun.") || var0.startsWith("com.sun.") || var0.isEmpty();
   }

   /** Parses one .class file's constant pool and returns the binary names of
    * every class it references (CONSTANT_Class entries + every type inside
    * field/method descriptors). Pure data walk: no verification, no <clinit>. */
   static Set<String> referencedClasses(Path var0) throws IOException {
      byte[] var1 = Files.readAllBytes(var0);
      if (var1.length < 10 || (var1[0] & 255) != 202 || (var1[1] & 255) != 254 || (var1[2] & 255) != 186 || (var1[3] & 255) != 190) {
         throw new IOException("not a class file (bad magic)");
      }

      int var2 = u2(var1, 8);
      String[] var3 = new String[var2];
      int[] var4 = new int[var2];
      int var5 = 10;

      int var6;
      for (var6 = 1; var6 < var2; var6++) {
         int var7 = var1[var5++] & 255;
         switch (var7) {
            case 1:
               int var8 = u2(var1, var5);
               var5 += 2;
               var3[var6] = new String(var1, var5, var8, java.nio.charset.StandardCharsets.ISO_8859_1);
               var5 += var8;
               break;
            case 3:
            case 4:
               var5 += 4;
               break;
            case 5:
            case 6:
               var5 += 8;
               var6++;
               break;
            case 7:
               var4[var6] = u2(var1, var5);
               var5 += 2;
               break;
            case 8:
            case 16:
            case 19:
            case 20:
               var5 += 2;
               break;
            case 9:
            case 10:
            case 11:
            case 12:
            case 17:
            case 18:
               var5 += 4;
               break;
            case 15:
               var5 += 3;
               break;
            default:
               throw new IOException("unknown constant pool tag " + var7 + " at index " + var6);
         }
      }

      Set<String> var9 = new HashSet<>();

      for (var6 = 1; var6 < var2; var6++) {
         String var10 = var3[var6];
         if (var10 == null) {
            continue;
         }

         if (var4[var6] > 0) {
            addBinaryName(var9, var3[var4[var6]]);
         } else if (var10.startsWith("(") || var10.length() > 2 && var10.charAt(0) == 'L' && var10.endsWith(";")) {
            // field/method descriptors: pull every L<name>; out
            for (int var11 = var10.indexOf(76); var11 >= 0; ) {
               int var12 = var10.indexOf(59, var11);
               if (var12 < 0) {
                  break;
               }

               addName(var9, var10.substring(var11 + 1, var12));
               var11 = var10.indexOf(76, var12);
            }
         }
      }

      return var9;
   }

   private static int u2(byte[] var0, int var1) {
      return (var0[var1] & 255) << 8 | var0[var1 + 1] & 255;
   }

   private static void addBinaryName(Set<String> var0, String var1) {
      if (var1 == null) {
         return;
      }
      // array descriptors like "[Lbf/util/LongRing;" or "[[I"
      while (var1.startsWith("[")) {
         var1 = var1.substring(1);
      }

      if (var1.startsWith("L") && var1.endsWith(";")) {
         var1 = var1.substring(1, var1.length() - 1);
      }

      addName(var0, var1);
   }

   private static void addName(Set<String> var0, String var1) {
      if (var1.isEmpty()) {
         return;
      }
      // Generic SIGNATURE strings (e.g. "Lbf/util/LongObjMap<Lbf/entity/Mob;>;")
      // produce nested garbage like "LongObjMap<Lbf.entity.Mob" in the naive
      // L..; scan - reject anything that is not a plain binary name so the
      // probe never reports false "missing" classes.
      for (int var2 = 0; var2 < var1.length(); var2++) {
         char var3 = var1.charAt(var2);
         if (!Character.isJavaIdentifierPart(var3) && var3 != '/') {
            return;
         }
      }
      var0.add(var1.replace('/', '.'));
   }

   // ---- LWJGL jar-set consistency (STRATA-1.0.1) -----------------------------
   /** "lwjgl(-binding)?-VERSION(-natives-platform)?.jar" */
   private static final Pattern LWJGL_JAR = Pattern
      .compile("^(lwjgl(?:-[a-z0-9]+)?)-(\\d+\\.\\d+(?:\\.\\d+)?)(?:-natives-[\\w-]+)?\\.jar$");

   /** parses a jar file name into {artifact, version}; null when the name is
    * not a LWJGL jar (tests + the consistency scan share this one parser). */
   public static String[] parseLwjglJar(String name) {
      Matcher m = LWJGL_JAR.matcher(name);
      return m.matches() ? new String[]{m.group(1), m.group(2)} : null;
   }

   /** lib/ dir next to build/classes (that is how the game ships). */
   static Path libDir() {
      Path var0 = ownClassesDir();
      if (var0 != null && Files.isDirectory(var0)) {
         Path var1 = var0.getParent();
         if (var1 != null) {
            Path var2 = var1.resolve("lib");
            if (Files.isDirectory(var2)) {
               return var2;
            }
         }
      }

      Path var3 = Path.of("lib");
      return Files.isDirectory(var3) ? var3 : null;
   }

   static int lwjglJarCount() {
      Path var0 = libDir();
      if (var0 == null) {
         return 0;
      }

      int var1 = 0;

      try (var var2 = Files.list(var0)) {
         for (Path var3 : var2.filter(var1x -> var1x.getFileName().toString().startsWith("lwjgl")
            && var1x.getFileName().toString().endsWith(".jar")).toList()) {
            if (LWJGL_JAR.matcher(var3.getFileName().toString()).matches()) {
               var1++;
            }
         }
      } catch (Exception var5) {
         return 0;
      }

      return var1;
   }

   /**
    * One consistent LWJGL version family: the core lwjgl jar's version must be
    * the version of EVERY lwjgl jar in lib/. An install updated by unzipping a
    * release over an older one accumulates e.g. lwjgl-3.3.2 next to 3.3.3 -
    * the exact cause of the operator's
    * "[LWJGL] Incompatible Java and native library versions detected".
    *
    * fix=false: report problems only. fix=true: MOVE offenders to lib/stale/
    * (kept, never deleted) and report what remains.
    */
   static List<String> lwjglConsistency(boolean fix) {
      Path var0 = libDir();
      if (var0 == null) {
         return List.of("lib/ not found next to build/classes - cannot check LWJGL versions");
      }

      record JarInfo(String artifact, String version, Path file) {}
      List<JarInfo> var1 = new ArrayList<>();

      try (var var2 = Files.list(var0)) {
         for (Path var3 : var2.filter(var1x -> var1x.getFileName().toString().endsWith(".jar")).toList()) {
            String var4 = var3.getFileName().toString();
            Matcher var5 = LWJGL_JAR.matcher(var4);
            if (var5.matches()) {
               var1.add(new JarInfo(var5.group(1), var5.group(2), var3));
            }
         }
      } catch (Exception var13) {
         return List.of("lib/ unreadable: " + var13);
      }

      List<String> var6 = new ArrayList<>();
      String var7 = null;
      long var8 = -1;

      for (JarInfo var10 : var1) {
         if ("lwjgl".equals(var10.artifact())) {
            long var11 = versionKey(var10.version());
            if (var11 > var8) {
               var8 = var11;
               var7 = var10.version();
            }
         }
      }

      if (var7 == null) {
         if (!var1.isEmpty()) {
            var6.add("lwjgl bindings found but NO core lwjgl-<version>.jar in lib/");
         }
         return var6;
      }

      try {
         for (JarInfo var10 : var1) {
            if (!var10.version().equals(var7)) {
               if (fix) {
                  Path var12 = var0.resolve("stale");
                  Files.createDirectories(var12);
                  Path var14 = var12.resolve(var10.file().getFileName());
                  int var15 = 1;
                  while (Files.exists(var14)) {
                     var14 = var12.resolve(var10.file().getFileName() + "." + var15++);
                  }
                  Files.move(var10.file(), var14);
                  // an ACTION, not a problem - printed, but not a failure
                  System.out.println("[probe] moved stale " + var10.file().getFileName()
                     + " (v" + var10.version() + " != core v" + var7 + ") -> lib/stale/");
               } else {
                  var6.add("lib/" + var10.file().getFileName() + " is v" + var10.version()
                     + " but the core is v" + var7 + " - versions must match");
               }
            }
         }
      } catch (Exception var16) {
         var6.add("could not repair lib/: " + var16);
      }

      return var6;
   }

   /** "3.3.3" -> 3_003_003 as a comparable long. */
   static long versionKey(String var0) {
      String[] var1 = var0.split("\\.");
      long var2 = 0;

      for (int var4 = 0; var4 < 3; var4++) {
         int var5 = var4 < var1.length ? Integer.parseInt(var1[var4]) : 0;
         var2 = var2 * 1000 + var5;
      }

      return var2;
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

   /** UI INTEGRATION HANDOFF section 4 evidence: a contact sheet of the REAL
    *  runtime icon quads. ItemIcons projects the actual boxmodel JSONs (the
    *  same geometry() lists the production UI draws with zero per-frame
    *  model rendering), so this sheet proves atlas/model parity without a
    *  second baker: armor pieces, weapons and machines rendered at the
    *  Minecraft-style 45-degree yaw, painter-sorted, fit-to-frame. */
   private static void dumpIcons(String var0) {
      try {
         BlockRegistry.load();
         ItemRegistry.load(); // registers armor pieces + weapons + runtime items

         // collect every registry item that resolves to a real MODEL (the
         // boxmodel pipeline): armor pieces, weapons, machine blocks.
         java.util.List<String> labels = new ArrayList<>();
         java.util.List<Integer> ids = new ArrayList<>();
         int glyphItems = 0;
         int cubeItems = 0;
         for (bf.game.ArmorRegistry.Piece var1 : bf.game.ArmorRegistry.all()) {
            if (var1.broken) continue;
            ids.add(var1.itemId);
            labels.add(var1.key);
         }
         for (bf.game.WeaponMk.Def var1 : bf.game.WeaponMk.all()) {
            if (var1.itemId <= 0) continue;
            ids.add(var1.itemId);
            labels.add(var1.key);
         }
         for (int var1 = 1; var1 <= bf.game.Blocks.COUNT; var1++) {
            bf.gfx.ItemIcons.IconSpec var2 = bf.gfx.ItemIcons.specOf(var1);
            if (var2.kind == bf.gfx.ItemIcons.Kind.MODEL) {
                ids.add(var1);
                labels.add(bf.game.Blocks.key(var1));
            } else if (var2.kind == bf.gfx.ItemIcons.Kind.CUBE) {
                cubeItems++;
            }
         }
         // item-space (>=1100) non-armor/non-weapon items resolve to glyphs
         for (bf.game.ItemRegistry.ItemDef var1 : bf.game.ItemRegistry.get().explicitItems()) {
            bf.gfx.ItemIcons.IconSpec var2 = bf.gfx.ItemIcons.specOf(var1.id);
            if (var2.kind == bf.gfx.ItemIcons.Kind.GLYPH) glyphItems++;
         }

         final int CELL = 96;
         final int LABEL = 14;
         final int COLS = 8;
         int rows = (ids.size() + COLS - 1) / COLS;
         BufferedImage img = new BufferedImage(COLS * CELL, Math.max(1, rows) * (CELL + LABEL),
            BufferedImage.TYPE_INT_ARGB);
         Graphics2D g = img.createGraphics();
         g.setColor(new Color(0x0B1219));
         g.fillRect(0, 0, img.getWidth(), img.getHeight());
         g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
         int drawn = 0;
         for (int i = 0; i < ids.size(); i++) {
            int cx = (i % COLS) * CELL;
            int cy = (i / COLS) * (CELL + LABEL);
            java.util.List<bf.gfx.ItemIcons.IconQuad> quads =
                bf.gfx.ItemIcons.geometryRotated(ids.get(i), (float) Math.toRadians(45.0),
                    new ArrayList<>());
            if (quads == null || quads.isEmpty()) continue;
            // fit the projected AABB into the cell with the 8% margin
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (bf.gfx.ItemIcons.IconQuad q : quads) {
                for (int k = 0; k < 8; k += 2) {
                    minX = Math.min(minX, q.xy[k]);
                    maxX = Math.max(maxX, q.xy[k]);
                    minY = Math.min(minY, q.xy[k + 1]);
                    maxY = Math.max(maxY, q.xy[k + 1]);
                }
            }
            float w = Math.max(1e-5f, maxX - minX);
            float h = Math.max(1e-5f, maxY - minY);
            float scale = (CELL * 0.84f) / Math.max(w, h);
            float ox = cx + (CELL - w * scale) * 0.5f - minX * scale;
            float oy = cy + (CELL - h * scale) * 0.5f - minY * scale;
            for (bf.gfx.ItemIcons.IconQuad q : quads) {
                int[] xs = new int[4];
                int[] ys = new int[4];
                for (int k = 0; k < 4; k++) {
                    xs[k] = Math.round(q.xy[k * 2] * scale + ox);
                    ys[k] = Math.round(q.xy[k * 2 + 1] * scale + oy);
                }
                g.setColor(new Color(
                    Math.max(0f, Math.min(1f, q.r)),
                    Math.max(0f, Math.min(1f, q.g)),
                    Math.max(0f, Math.min(1f, q.b)),
                    Math.max(0f, Math.min(1f, q.a))));
                g.fillPolygon(xs, ys, 4);
            }
            g.setColor(new Color(0x5F7482));
            g.setFont(g.getFont().deriveFont(9.0f));
            String lab = labels.get(i);
            if (lab.length() > 20) lab = lab.substring(0, 20);
            g.drawString(lab, cx + 2, cy + CELL + 11);
            drawn++;
         }
         g.dispose();
         File out = new File(var0);
         ImageIO.write(img, "png", out);
         System.out.println("[probe] icon sheet: " + drawn + " model-projected icons (armor+weapon+machine), "
            + cubeItems + " atlas-cube blocks, " + glyphItems + " glyph items");
         System.out.println("[probe] icon dump written: " + out.getAbsolutePath()
            + " (" + img.getWidth() + "x" + img.getHeight() + ")");
      } catch (Throwable t) {
         t.printStackTrace();
         System.exit(3);
      }
   }
}
