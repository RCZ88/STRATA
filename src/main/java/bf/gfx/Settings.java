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
    * the first save on. */
   private static final Path USER_FILE = Path.of("user_settings.json");
   private static final Settings INSTANCE = new Settings();
   public static final String[] PRESETS = new String[]{"low", "medium", "high", "ultra", "custom"};
   final Map<String, Boolean> flags = new HashMap<>();
   final Map<String, Double> nums = new HashMap<>();
   int scalePct = 100;
   public final boolean loadedFromFile;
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
      this.loadedFromFile = Files.exists(USER_FILE) || Files.exists(FILE);
      this.load();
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
      return !this.loadedFromFile;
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
      // R37: user_settings.json (the file the game writes) wins over the
      // shipped/default settings.json; the shipped file only seeds a
      // pre-R37 install that has never saved.
      Path src = Files.exists(USER_FILE) ? USER_FILE : FILE;
      try {
         if (Files.exists(src)) {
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
         // R29 FIX (promised recovery): a settings file that fails to parse
         // used to be silently swallowed (empty catch) while the class docs
         // claimed a quarantine path existed - nothing ever called it. The
         // corrupt copy is now moved aside VISIBLY so the player's file is
         // recoverable by hand and the next save() writes a clean file.
         try {
            if (java.nio.file.Files.exists(src)) {
               java.nio.file.Files.move(src, java.nio.file.Path.of(src + ".corrupt"),
                  java.nio.file.StandardCopyOption.REPLACE_EXISTING);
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

   private void save() {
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
         // R31 ATOMIC WRITE (R31_DESIGN_DATABASE.md section 8): the old
         // Files.writeString(FILE, ...) truncated first - a kill mid-write
         // (the R30 boot-interrupt hazard, lived during the uiScale battery)
         // left a torn settings.json. The whole payload is serialized to a
         // string FIRST, written to a sibling temp file, then swapped in
         // with an atomic POSIX rename: a crash leaves either the complete
         // old file or the complete new file, never a torn one.
         // R37: the write target is USER_FILE (user_settings.json) - the
         // import-proof live file. The shipped settings.json is NEVER
         // written by the game again, so an update unzip can no longer
         // stomp the player's tuned state.
         String var8 = new Gson().toJson(var1);
         Path var9 = Path.of("user_settings.json.tmp");
         Files.writeString(var9, var8);

         try {
            Files.move(var9, USER_FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (java.nio.file.AtomicMoveNotSupportedException var10) {
            // exotic filesystem: still land the complete file, just not
            // atomically - strictly better than the old truncate+write.
            Files.move(var9, USER_FILE, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (Exception var4) {
      }
   }
}
