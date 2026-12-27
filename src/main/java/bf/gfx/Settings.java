package bf.gfx;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;

public final class Settings {
   private static final Path FILE = Path.of("settings.json");
   /** R37 IMPORT-PROOF USER STATE: the project ZIP ships a default
    * settings.json at the install root, so unzipping an update OVER an
    * existing install OVERWROTE the operator's tuned settings with the
    * shipped defaults every single import (the "settings change every
    * time I import your project" report). The file the game now WRITES is
    * user_settings.json - a name the ZIP never carries, so an import can
    * never clobber live player state again. settings.json stays readable
    * as the pre-R37 fallback: an old install's tuned settings.json is
    * picked up on the first boot and survives in user_settings.json from
    * the first save on.
    *
    * R40 (single authoritative path): the path is resolved ONCE to an
    * absolute Path at construction and every read/write uses it (no
    * CWD-relative drift between launchers, no mystery second file):
    *   1. -Dstrata.settings=<path> (explicit override)
    *   2. existing CWD user_settings.json (the R37+ live file)
    *   3. existing ~/.config/strata/user_settings.json
    *   4. CWD user_settings.json when a legacy settings.json sits here
    *   5. ~/.config/strata/user_settings.json for a fresh install
    */
   private static final Path USER_FILE = Path.of("user_settings.json");
   private static final Settings INSTANCE = new Settings();
   public static final String[] PRESETS = new String[]{"low", "medium", "high", "ultra", "custom"};
   final Map<String, Boolean> flags = new HashMap<>();
   final Map<String, Double> nums = new HashMap<>();
   int scalePct = 100;
   public final boolean loadedFromFile;
   /** R40: resolved absolute file this instance reads and writes. */
   private final Path sourcePath;
   /** R40: true ONLY when the authoritative file was absent at load. A load
    * failure never counts as a fresh install (protects against the RC-3
    * applyPreset("high") clobber over a broken file). */
   private boolean freshInstallFlag;
   /** R40: set when the file existed but failed to parse. */
   private boolean loadFailed;
   /** R40: legacy settings.json was read and should be retired after the
    * first successful authoritative save. */
   private boolean legacyMigratedPending;
   private Path legacySourcePath;
   // v5.6.1: first-run default is MEDIUM (GI off) - on mid GPUs voxel GI re-uploads
   // made water/relight frames crawl (~4 fps reports). Players can still pick HIGH/ULTRA.
   public String presetName = "medium";
   public boolean manualPreset;
   public boolean dirty;

   // =========================================================================
   // STRATA-1.0.1 GRAPHICS QUALITY TIERS - the single authority for presets,
   // CUSTOM detection and per-effect tiers. Persisted flat keys (old files
   // migrate on load):
   //   shadowQualityIdx  0=OFF 1=LOW(1024) 2=HIGH(2048) 3=ULTRA(4096)
   //   giQualityIdx     0=OFF 1=STANDARD 2=HIGH          (rtx.gi)
   //   bloomQualityIdx  0=OFF 1=STANDARD 2=HIGH          (rtx.bloom/bloomHigh)
   // The tier indexes are also the registry row option indexes, so the UI,
   // the flat file and the renderer can never disagree.
   // =========================================================================
   public static final String[] SHADOW_QUALITY = {"OFF", "LOW", "HIGH", "ULTRA"};
   public static final int[] SHADOW_SIZE = {0, 1024, 2048, 4096};
   public static final String[] GI_QUALITY = {"OFF", "STANDARD", "HIGH"};
   public static final String[] BLOOM_QUALITY = {"OFF", "STANDARD", "HIGH"};

   /** preset -> flat-key -> value. LOW/MEDIUM/HIGH/ULTRA set every
    * preset-controlled key coherently; CUSTOM owns none (user-made mix).
    * User-taste keys (renderScale, bloomIntensity, sharpenStrength, fov,
    * exposure) are NEVER preset-controlled. */
   public static final Map<String, Map<String, Object>> GRAPHIC_PRESETS = Map.of(
      "low", Map.ofEntries(
         Map.entry("ssr", false), Map.entry("pom", false), Map.entry("denoise", (Object) true),
         Map.entry("taa", true), Map.entry("sharpen", true), Map.entry("gtao", false),
         Map.entry("fog", true), Map.entry("vignette", true),
         Map.entry("shadowQualityIdx", 0), Map.entry("giQualityIdx", 0), Map.entry("bloomQualityIdx", 0)),
      "medium", Map.ofEntries(
         Map.entry("ssr", true), Map.entry("pom", false), Map.entry("denoise", (Object) true),
         Map.entry("taa", true), Map.entry("sharpen", true), Map.entry("gtao", true),
         Map.entry("fog", true), Map.entry("vignette", true),
         Map.entry("shadowQualityIdx", 1), Map.entry("giQualityIdx", 0), Map.entry("bloomQualityIdx", 1)),
      "high", Map.ofEntries(
         Map.entry("ssr", true), Map.entry("pom", true), Map.entry("denoise", (Object) true),
         Map.entry("taa", true), Map.entry("sharpen", true), Map.entry("gtao", true),
         Map.entry("fog", true), Map.entry("vignette", true),
         Map.entry("shadowQualityIdx", 2), Map.entry("giQualityIdx", 1), Map.entry("bloomQualityIdx", 2)),
      "ultra", Map.ofEntries(
         Map.entry("ssr", true), Map.entry("pom", true), Map.entry("denoise", (Object) true),
         Map.entry("taa", true), Map.entry("sharpen", true), Map.entry("gtao", true),
         Map.entry("fog", true), Map.entry("vignette", true),
         Map.entry("shadowQualityIdx", 3), Map.entry("giQualityIdx", 2), Map.entry("bloomQualityIdx", 2))
   );

   // ---- tier accessors (flat keys, migration-aware) ------------------------
   public int shadowTier() {
      int var1 = (int) this.num("shadowQualityIdx", 2.0);
      return Math.max(0, Math.min(3, var1));
   }

   public int giTier() {
      return Math.max(0, Math.min(2, (int) this.num("giQualityIdx", 0.0)));
   }

   public int bloomTier() {
      return Math.max(0, Math.min(2, (int) this.num("bloomQualityIdx", 1.0)));
   }

   public float bloomIntensity() {
      return (float) Math.max(0.0, Math.min(2.0, this.num("bloomIntensity", 1.0)));
   }

   public float sharpenStrength() {
      return (float) Math.max(0.0, Math.min(2.0, this.num("sharpenStrength", 1.0)));
   }

   public static Settings get() {
      return INSTANCE;
   }

   private Settings() {
      this.sourcePath = resolveSourcePath();
      Path legacy = Path.of("settings.json").toAbsolutePath().normalize();
      boolean selectedExists = Files.exists(sourcePath);
      boolean legacyExists = !legacy.equals(sourcePath) && Files.exists(legacy);
      boolean loadedAtStart = selectedExists || legacyExists;
      this.loadFailed = false;
      this.load();
      // R40: a quarantined .corrupt sibling from a previous boot proves this
      // install already had user state; never let it count as a fresh install
      // (the RC-3 applyPreset("high") clobber) and never overwrite it silently.
      boolean corruptSibling = false;
      try {
         corruptSibling = Files.exists(Path.of(this.sourcePath + ".corrupt"));
         if (corruptSibling) {
            this.loadFailed = true;
         }
      } catch (Throwable ignore) {
      }
      this.loadedFromFile = loadedAtStart || corruptSibling;
      this.freshInstallFlag = !this.loadedFromFile && !this.loadFailed;
      this.legacyMigratedPending = !selectedExists && legacyExists && !this.loadFailed;
      this.legacySourcePath = legacy;
   }

   private static Path resolveSourcePath() {
      try {
         String prop = System.getProperty("strata.settings", "");
         if (prop != null && !prop.isBlank()) {
            return Path.of(prop.trim()).toAbsolutePath().normalize();
         }
      } catch (Throwable ignore) {
      }
      Path cwdUser = Path.of("user_settings.json").toAbsolutePath().normalize();
      Path homeUser = Path.of(System.getProperty("user.home", "."), ".config", "strata", "user_settings.json")
         .toAbsolutePath().normalize();
      if (Files.exists(cwdUser)) return cwdUser;
      if (Files.exists(homeUser)) return homeUser;
      if (Files.exists(Path.of("settings.json").toAbsolutePath().normalize())) return cwdUser;
      return homeUser;
   }

   /** R40: the authoritative absolute path (for probes + truth lines). */
   public Path sourcePath() {
      return this.sourcePath;
   }

   public boolean bool(String var1) {
      return this.flags.getOrDefault(var1, true);
   }

   /** R32: explicit-default read. Keys whose registry row default is FALSE
    * (POM is the shipped case) must not inherit the legacy missing-key TRUE
    * default - on a fresh install the engine ran POM ON while the settings
    * row honestly showed OFF, and the first APPLY flipped it "by itself".
    * The row default and the engine default now agree bit-for-bit. */
   public boolean bool(String var1, boolean var2) {
      return this.flags.getOrDefault(var1, var2);
   }

   public void set(String var1, boolean var2) {
      this.flags.put(var1, var2);
      this.markDirty();
      this.save();
   }

   public void set(String var1, String var2) {
      if ("scale".equals(var1)) {
         try {
            this.scalePct = Math.max(50, Math.min(100, Integer.parseInt(var2)));
         } catch (NumberFormatException var4) {
         }
      }

      this.markDirty();
      this.save();
   }

   public double num(String var1, double var2) {
      return this.nums.getOrDefault(var1, var2);
   }

   public boolean hasNum(String var1) {
      return this.nums.containsKey(var1);
   }

   public void setNum(String var1, double var2) {
      this.nums.put(var1, var2);
      this.markDirty();
      this.save();
   }

   public boolean hasBool(String var1) {
      return this.flags.containsKey(var1);
   }

   public void setBool(String var1, boolean var2) {
      this.flags.put(var1, var2);
      this.markDirty();
      this.save();
   }

   public int scalePct() {
      return this.scalePct;
   }

   public int presetIdx() {
      for (int var1 = 0; var1 < PRESETS.length; var1++) {
         if (PRESETS[var1].equals(this.presetName)) {
            return var1;
         }
      }

      return 1;
   }

   public boolean freshInstall() {
      return this.freshInstallFlag && !this.loadFailed;
   }

   /** R40: one-line persistence truth (path + size + sha256 prefix + load). */
   public String truthLine() {
      String size = "<absent>";
      String hash = "<absent>";
      try {
         if (Files.exists(this.sourcePath)) {
            byte[] body = Files.readAllBytes(this.sourcePath);
            size = String.valueOf(body.length);
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(body);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(8, d.length); i++) sb.append(String.format("%02x", d[i]));
            hash = sb.toString();
         }
      } catch (Throwable t) {
         hash = "<" + t.getClass().getSimpleName() + ">";
      }
      return "authoritative=" + this.sourcePath.toAbsolutePath()
         + " size=" + size + " hash=" + hash
         + " fresh=" + this.freshInstall()
         + " storedPreset=" + this.presetName
         + " load=" + (this.loadFailed ? "FAIL" : "ok");
   }

   /** R40: exit-path settings flush (every setter already saves atomically;
    * this catches any direct map edits made by the registry). */
   public void flushOnExit() {
      if (this.dirty) {
         this.dirty = false;
         boolean ok = this.save();
         System.out.println("[settings] exit flush: pending apply -> save " + (ok ? "ok" : "FAIL"));
      } else {
         System.out.println("[settings] exit flush: in sync (0 writes)");
      }
   }

   public String stepDownName() {
      int var1 = this.presetIdx();
      return var1 > 0 ? PRESETS[var1 - 1] : null;
   }

   public void cyclePreset() {
      int var1 = this.presetIdx();
      this.presetName = PRESETS[(var1 + 1) % PRESETS.length];
      this.applyPreset(this.presetName);
      this.markUserPreset();
   }

   public void markUserPreset() {
      this.manualPreset = true;
      this.flags.put("manualPreset", true);
      this.markDirty();
      this.save();
   }

   public void setScalePct(int var1) {
      this.scalePct = Math.max(50, Math.min(100, var1));
      this.markDirty();
      this.save();
   }

   public void applyPreset(String var1) {
      this.presetName = var1;
      this.markDirty();
      // STRATA-1.0.1: presets are the GRAPHIC_PRESETS table - the SAME table the
      // registry uses for CUSTOM detection, so a preset can never drift from
      // what the rows show.
      Map<String, Object> var2 = GRAPHIC_PRESETS.get(var1);
      if (var2 != null) {
         for (Entry<String, Object> var3 : var2.entrySet()) {
            if (var3.getValue() instanceof Boolean var4) {
               this.flags.put(var3.getKey(), var4);
            } else if (var3.getValue() instanceof Number var5) {
               this.nums.put(var3.getKey(), var5.doubleValue());
            }
         }
      }
      // keep the legacy booleans in sync so old code paths + the R14 tests
      // that read them see coherent values
      this.flags.put("shadows", this.shadowTier() > 0);
      this.flags.put("rtgi", this.giTier() > 0);
      this.flags.put("bloom", this.bloomTier() > 0);
      this.flags.put("bloomHigh", this.bloomTier() >= 2);
      // v5.6.1: presets NO LONGER touch renderScale - graphics quality and
      // resolution are two separate settings (user request). scalePct stays
      // exactly what the user set in the RENDER SCALE row.
      // R40: applyPreset mutates flags/nums directly - it must PERSIST too
      // (the console /preset command called only this method, so the preset
      // applied live and silently reset at the next boot).
      this.save();
   }

   /** STRATA-1.0.1: which preset the CURRENT flat state matches, or "custom".
    * The registry's quality-tier row displays exactly this. */
   public String detectPreset() {
      for (String var1 : new String[]{"low", "medium", "high", "ultra"}) {
         Map<String, Object> var2 = GRAPHIC_PRESETS.get(var1);
         boolean var3 = true;

         for (Entry<String, Object> var4 : var2.entrySet()) {
            if (var4.getValue() instanceof Boolean var5) {
               if (this.flags.getOrDefault(var4.getKey(), false) != var5) {
                  var3 = false;
                  break;
               }
            } else if (var4.getValue() instanceof Number var6) {
               if ((int) this.num(var4.getKey(), -1.0) != var6.intValue()) {
                  var3 = false;
                  break;
               }
            }
         }

         if (var3) {
            return var1;
         }
      }

      return "custom";
   }

   public boolean apply(Renderer var1) {
      Renderer.Rtx var2 = var1.rtx;
      // STRATA-1.0.1: quality TIERS replace the flat booleans for the tiered
      // effects (voxel GI, shadows, bloom). The flat booleans stay in sync
      // for shader branches that only need on/off.
      var2.gi = this.giTier();
      var2.ssr = this.bool("ssr");
      var2.shadows = this.shadowTier() > 0;
      var1.setShadowSize(SHADOW_SIZE[this.shadowTier()]);
      var2.denoise = this.bool("denoise");
      var2.bloom = this.bloomTier() > 0;
      // STRATA 1.0: a MISSING key must not default bloom to HIGH - the tier
      // migration (load) handles old files; fresh installs read idx default 1.
      var2.bloomHigh = this.bloomTier() >= 2;
      var2.bloomIntensity = this.bloomIntensity();
      var2.sharpenStrength = this.sharpenStrength();
      var1.pom = this.bool("pom", false);   // R32: matches the graphics.pom row default (was the missing-key TRUE)
      // v5.9.1: the v5.8 live-only toggles are persisted settings now.
      var2.taa = this.bool("taa");
      var2.sharpen = this.bool("sharpen");
      var2.gtao = this.bool("gtao");
      // v5.9.1: fog/vignette/dark-out were live-only and silently reverted
      // every boot; they persist now too.
      var2.fog = this.bool("fog");
      var2.vignette = this.bool("vignette");
      var2.darkOut = this.bool("darkOut");
      // v5.9.1: softwareGL (llvmpipe) no longer LOCKS the render scale to 50%.
      // The user's RENDER SCALE row is honored on every driver; software
      // rendering only warns. The old lock made every scale/resolution setting
      // look completely dead on Linux fallback GL.
      boolean var3 = var2.renderScale != this.scalePct;
      var2.renderScale = this.scalePct;
      if (var3) {
         var1.requestResize();
      }

      return var3;
   }

   private void markDirty() {
      this.dirty = true;
   }

   public void poll(Renderer var1) {
      if (this.dirty) {
         this.dirty = false;
         this.apply(var1);
      }
   }

   private void load() {
      // R40: read the resolved authoritative path; the shipped/pre-R37
      // settings.json is ONLY the fallback when the user file does not exist.
      Path legacy = Path.of("settings.json").toAbsolutePath().normalize();
      Path src = null;
      if (Files.exists(this.sourcePath)) {
         src = this.sourcePath;
      } else if (!legacy.equals(this.sourcePath) && Files.exists(legacy)) {
         src = legacy;
      }
      try {
         if (src != null) {
            JsonObject var1 = (JsonObject)new Gson().fromJson(Files.readString(src), JsonObject.class);
            if (var1 != null) {
               for (Entry var3 : var1.entrySet()) {
                  if (((JsonElement)var3.getValue()).isJsonPrimitive()) {
                     JsonPrimitive var4 = ((JsonElement)var3.getValue()).getAsJsonPrimitive();
                     if (var4.isBoolean()) {
                        this.flags.put((String)var3.getKey(), var4.getAsBoolean());
                        if ("manualPreset".equals(var3.getKey())) {
                           this.manualPreset = var4.getAsBoolean();
                        }
                     } else if (var4.isNumber()) {
                        if ("scalePct".equals(var3.getKey())) {
                           this.scalePct = var4.getAsInt();
                        } else if ("renderDistance".equals(var3.getKey())) {
                           // R21: render distance is a real NUMBER now (chunks
                           // radius 4..24). The old load mapped it to a dead
                           // boolean flag ("renderDistanceRd") that nothing
                           // read - the row never persisted and every boot
                           // reset to the hardcoded default.
                           int rd = Math.max(4, Math.min(24, var4.getAsInt()));
                           this.nums.put("renderDistance", (double)rd);
                        } else {
                           this.nums.put((String)var3.getKey(), var4.getAsDouble());
                        }
                     } else if (var4.isString() && "preset".equals(var3.getKey())) {
                        this.presetName = var4.getAsString();
                     }
                  }
               }
            }
         }
      } catch (Exception var5) {
         // R40: a corrupt file is NEVER treated as a fresh install (the old
         // loadedFromFile=false path let Main applyPreset("high") over the
         // user's configuration). Keep the corrupt bytes under .corrupt and
         // mark the load failed loudly.
         this.loadFailed = true;
         this.freshInstallFlag = false;
         System.err.println("[settings] load path=" + this.sourcePath.toAbsolutePath()
            + " result=FAIL (corrupt json) - defaults active, file NOT overwritten, freshInstall=false");
         String base = src == null ? "settings.json" : src.getFileName().toString();
         System.err.println("[settings] " + base + " failed to parse: " + var5);
         try {
            if (src != null && Files.exists(src)) {
               Files.move(src, Path.of(src + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
               System.err.println("[settings] " + src + " failed to parse - moved to " + src + ".corrupt, defaults restored");
            }
         } catch (Exception quarantineError) {
            System.err.println("[settings] " + src + " failed to parse AND quarantine failed: " + quarantineError);
         }
      }

      this.migrateQualityTiers();
   }

   /** STRATA-1.0.1 one-time schema migration r13.1 -> r13.2: derive the tier
    * indexes from the legacy booleans so an old settings.json boots with
    * EXACTLY the look it had before (shadows on = HIGH 2048, bloom on with
    * bloomHigh = HIGH, rtgi on = STANDARD GI; ULTRA-preset GI users get HIGH).
    * The legacy booleans stay authoritative for every code path that still
    * reads them; the tier keys are what the new rows render. */
   private void migrateQualityTiers() {
      // R36 TRUTH LAW (vsync): a missing key fell to the legacy TRUE default,
      // so a fresh install booted with glfwSwapInterval(1) while the settings
      // row displayed OFF. The engine default now agrees bit-for-bit with the
      // registry row default (false); a persisted choice is untouched.
      if (!this.flags.containsKey("vsync")) {
         this.flags.put("vsync", Boolean.FALSE);
      }
      // R36 TEXTURE-TIER MIGRATION (the 'blocks still blurry' report): files
      // persisted before R28 carry textureQualityIdx 1/2 = TRILINEAR/ULTRA =
      // LINEAR magnification on 16px pixel art. One-time reset to CRISP (0,
      // NEAREST mag - the shipped default); texTierMigrated records it so a
      // deliberate post-migration choice is never touched again.
      if (!this.nums.containsKey("texTierMigrated")) {
         if (this.nums.containsKey("textureQualityIdx")) {
            this.nums.put("textureQualityIdx", 0.0);
         }
         this.nums.put("texTierMigrated", 1.0);
      }

      // R37 WAVE-ON MIGRATION (the "the wave is also NON-EXISTENT" report):
      // the pre-R37 shipped settings.json carried waterWaves=false (a
      // probe-era value) and that file was re-shipped with every import, so
      // the living Gerstner surface could never survive an update even when
      // the operator turned it on. ONE-TIME flip to the registry default
      // (TRUE) for any settings file that predates R37; wavesMigrated
      // records it; a deliberate post-migration OFF choice persists forever
      // (the graphics.waterWaves row keeps working).
      if (!this.nums.containsKey("wavesMigrated")) {
         this.flags.put("waterWaves", Boolean.TRUE);
         this.nums.put("wavesMigrated", 1.0);
      }

      if (!this.nums.containsKey("shadowQualityIdx")) {
         this.nums.put("shadowQualityIdx", this.bool("shadows") ? 2.0 : 0.0);
      }

      if (!this.nums.containsKey("giQualityIdx")) {
         int var1 = 0;
         if (this.bool("rtgi")) {
            var1 = "ultra".equals(this.presetName) ? 2 : 1;
         }
         this.nums.put("giQualityIdx", (double)var1);
      }

      if (!this.nums.containsKey("bloomQualityIdx")) {
         int var2 = 0;
         if (this.bool("bloom")) {
            var2 = this.flags.getOrDefault("bloomHigh", false) ? 2 : 1;
         }
         this.nums.put("bloomQualityIdx", (double)var2);
      }
   }

   /** test hook: the load-time migration, callable on demand (R17 checks). */
   public void migrateTiersForTest() {
      this.migrateQualityTiers();
   }

   /** test hook: forget the tier keys so the r13.1->r13.2 migration can be
    * replayed against a simulated OLD settings state (R17 checks). */
   public void resetTiersForTest() {
      this.nums.remove("shadowQualityIdx");
      this.nums.remove("giQualityIdx");
      this.nums.remove("bloomQualityIdx");
      // R36 test hook: forget the texture-tier migration marker so the
      // pre-R28 stale-file migration can be replayed (R36Checks F).
      this.nums.remove("texTierMigrated");
      // R37 test hook: forget the wave-ON migration marker so the pre-R37
      // stale-file migration can be replayed (R37Checks).
      this.nums.remove("wavesMigrated");
   }

   /** R40: atomic, LOUD save to the single authoritative absolute path.
    * Returns true on success (callers may ignore the value; silence is no
    * longer possible - the old empty catch lost every write invisibly). */
   public boolean save() {
      long t0 = System.nanoTime();
      // R40: if the last load failed (or a .corrupt sibling exists), the user's
      // bytes stay untouched until they fix/remove the file - the first set*
      // call must NOT write defaults over the broken configuration.
      if (this.loadFailed) {
         System.err.println("[settings] save path=" + this.sourcePath.toAbsolutePath()
            + " result=SKIPPED (load failed; refusing to overwrite corrupt file)");
         return false;
      }
      try {
         JsonObject var1 = new JsonObject();

         for (Entry var3 : this.flags.entrySet()) {
            var1.addProperty((String)var3.getKey(), (Boolean)var3.getValue());
         }

         for (Entry var6 : this.nums.entrySet()) {
            var1.addProperty((String)var6.getKey(), (Number)var6.getValue());
         }

         var1.addProperty("preset", this.presetName);
         var1.addProperty("scalePct", this.scalePct);
         // R31 ATOMIC WRITE + R40 loud path: serialize first, write a sibling
         // temp with SYNC, then atomic rename onto the absolute sourcePath.
         byte[] body = new Gson().toJson(var1).getBytes(java.nio.charset.StandardCharsets.UTF_8);
         Path parent = this.sourcePath.getParent();
         if (parent != null) {
            Files.createDirectories(parent);
         }
         Path tmp = this.sourcePath.resolveSibling(this.sourcePath.getFileName() + ".tmp");
         Files.write(tmp, body,
            java.nio.file.StandardOpenOption.CREATE,
            java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
            java.nio.file.StandardOpenOption.WRITE,
            java.nio.file.StandardOpenOption.SYNC);
         try {
            Files.move(tmp, this.sourcePath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (java.nio.file.AtomicMoveNotSupportedException var10) {
            Files.move(tmp, this.sourcePath, StandardCopyOption.REPLACE_EXISTING);
         }
         if (this.legacyMigratedPending && this.legacySourcePath != null
            && !this.legacySourcePath.equals(this.sourcePath) && Files.exists(this.legacySourcePath)) {
            try {
               Path retired = this.legacySourcePath.resolveSibling("settings.json.retired");
               Files.move(this.legacySourcePath, retired, StandardCopyOption.REPLACE_EXISTING);
               System.out.println("[settings] migrated settings.json -> " + this.sourcePath.toAbsolutePath()
                  + " (legacy copy kept at " + retired.getFileName() + ")");
            } catch (Exception retireErr) {
               System.err.println("[settings] legacy settings.json retire failed: " + retireErr);
            }
            this.legacyMigratedPending = false;
         }
         long ms = (System.nanoTime() - t0) / 1000000L;
         System.out.println("[settings] save path=" + this.sourcePath.toAbsolutePath()
            + " result=ok bytes=" + body.length + " ms=" + ms);
         return true;
      } catch (Exception var4) {
         System.err.println("[settings] save path=" + this.sourcePath.toAbsolutePath()
            + " result=FAIL err=" + var4);
         return false;
      }
   }
}
