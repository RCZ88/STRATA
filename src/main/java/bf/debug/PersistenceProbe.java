package bf.debug;

import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.gfx.FeelSettings;
import bf.gfx.Settings;
import bf.gfx.SettingsRegistry;
import bf.gfx.SettingsRegistry.Setting;
import bf.world.Chunk;
import bf.world.World;
import bf.world.save.SaveManager;
import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * R29 PERSISTENCE PROBE - settings.json + saves/strata.db round-trip evidence.
 *
 * Modes (all run with the process CWD inside an EMPTY temp directory so the
 * repo's real save/settings are never touched):
 *
 *   settings_child_dump  - child: fresh JVM Settings load + registry dump.
 *   settings_roundtrip   - parent: stage non-default values on EVERY registry
 *                          row, apply(), inspect settings.json, then spawn a
 *                          fresh child JVM and diff every row. Includes the
 *                          R29 uiScale ratio asserts (1.25 on disk, NOT 125.0;
 *                          child row 125%, NOT 200%) and legacy-percent
 *                          healing (hand-written "uiScale":125.0 -> 125%).
 *   corrupt_quarantine   - literal garbage file -> settings.json.corrupt +
 *                          stderr quarantine line; wrong-typed JSON -> boots
 *                          with defaults, no crash.
 *   world_roundtrip      - full headless save flow mirroring Main.saveSession
 *                          (Main.java:2789: save.saveAll(world, player,
 *                          state.inventory, state.slot, state.ledger)) through
 *                          SaveManager.open() (saves/strata.db), reopen, block/
 *                          position/inventory asserts, second-seed isolation
 *                          (chunks keyed seed,cx,cz) and WAL evidence.
 *   writer_drain         - enableAsyncWriter + submitAutosave + awaitWriter
 *                          bounded-drain proof.
 *
 * The probe only ADDs evidence; it never edits game source or the user's save.
 */
public final class PersistenceProbe {
   private static int passed = 0;
   private static int failed = 0;

   public static void main(String[] args) throws Exception {
      String mode = args.length > 0 ? args[0] : "";
      System.out.println("[probe] mode=" + mode + " cwd=" + Path.of("").toAbsolutePath()
         + " java=" + System.getProperty("java.version"));
      try {
         switch (mode) {
            case "settings_child_dump" -> childDump();
            case "settings_roundtrip" -> settingsRoundtrip();
            case "corrupt_quarantine" -> corruptQuarantine();
            case "world_roundtrip" -> worldRoundtrip();
            case "writer_drain" -> writerDrain();
            default -> {
               System.err.println("usage: PersistenceProbe <settings_child_dump|settings_roundtrip"
                  + "|corrupt_quarantine|world_roundtrip|writer_drain>");
               System.exit(2);
            }
         }
      } catch (Throwable t) {
         failed++;
         System.out.println("CHECK FAIL mode threw | " + t);
         t.printStackTrace();
      }
      System.out.println("SUMMARY mode=" + mode + " passed=" + passed + " failed=" + failed);
      System.out.flush();
      System.err.flush();
      System.exit(failed == 0 ? 0 : 1);
   }

   // ---- helpers -------------------------------------------------------------
   private static void check(String label, boolean ok, String detail) {
      if (ok) {
         passed++;
         System.out.println("CHECK PASS " + label + " | " + detail);
      } else {
         failed++;
         System.out.println("CHECK FAIL " + label + " | " + detail);
      }
   }

   private static void note(String s) {
      System.out.println("[probe] NOTE " + s);
   }

   /** refuse to run anywhere that could be the repo root or hold a real save */
   private static void guardFreshCwd(String mode, boolean expectNoSaves) {
      if (Files.exists(Path.of("src/main/java/bf/Main.java"))) {
         System.out.println("CHECK FAIL cwd guard | refusing to run " + mode + " in the repo root");
         System.out.println("SUMMARY mode=" + mode + " passed=0 failed=1");
         System.exit(1);
      }
      if (Files.exists(Path.of("settings.json")) || Files.exists(Path.of("user_settings.json"))) {
         System.out.println("CHECK FAIL cwd guard | settings file already present - not an empty temp dir");
         System.out.println("SUMMARY mode=" + mode + " passed=0 failed=1");
         System.exit(1);
      }
      if (expectNoSaves && Files.exists(Path.of("saves"))) {
         System.out.println("CHECK FAIL cwd guard | saves/ already present - not an empty temp dir");
         System.out.println("SUMMARY mode=" + mode + " passed=0 failed=1");
         System.exit(1);
      }
   }

   private static final class Child {
      final int exit;
      final String out;
      final String err;
      Child(int exit, String out, String err) {
         this.exit = exit;
         this.out = out;
         this.err = err;
      }
   }

   private static String childClasspath() {
      String cp = System.getProperty("strata.probe.cp", "");
      if (cp.isBlank()) {
         cp = System.getProperty("java.class.path", "");
      }
      StringBuilder sb = new StringBuilder();
      for (String e : cp.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
         if (e.isBlank()) {
            continue;
         }
         if (sb.length() > 0) {
            sb.append(File.pathSeparatorChar);
         }
         sb.append(Path.of(e).toAbsolutePath());
      }
      return sb.toString();
   }

   private static Child runChild(String mode, Path dir) throws Exception {
      String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
      List<String> cmd = new ArrayList<>(List.of(javaBin, "-Xmx1024m", "-cp", childClasspath(),
         "bf.debug.PersistenceProbe", mode));
      System.out.println("[probe] spawning child JVM: " + String.join(" ", cmd) + "  (cwd=" + dir + ")");
      Process p = new ProcessBuilder(cmd).directory(dir.toFile()).start();
      StringBuilder out = new StringBuilder();
      StringBuilder err = new StringBuilder();
      Thread t1 = new Thread(() -> pump(p.getInputStream(), out));
      Thread t2 = new Thread(() -> pump(p.getErrorStream(), err));
      t1.setDaemon(true);
      t2.setDaemon(true);
      t1.start();
      t2.start();
      boolean done = p.waitFor(150, TimeUnit.SECONDS);
      t1.join(5000);
      t2.join(5000);
      if (!done) {
         p.destroyForcibly();
         return new Child(-1, out.toString(), err.toString() + "\n<probe: child timed out>");
      }
      Child c = new Child(p.exitValue(), out.toString(), err.toString());
      for (String l : c.out.split("\n", -1)) {
         System.out.println("CHILD_OUT | " + l);
      }
      for (String l : c.err.split("\n", -1)) {
         if (!l.isBlank()) {
            System.out.println("CHILD_ERR | " + l);
         }
      }
      return c;
   }

   private static void pump(java.io.InputStream in, StringBuilder sink) {
      try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
         String line;
         while ((line = r.readLine()) != null) {
            sink.append(line).append('\n');
         }
      } catch (Exception ignore) {
      }
   }

   private static Map<String, String> parseRows(String childOut) {
      Map<String, String> rows = new LinkedHashMap<>();
      for (String line : childOut.split("\n")) {
         if (line.startsWith("ROW ")) {
            int i = line.indexOf(" applied=");
            if (i > 4) {
               rows.put(line.substring(4, i), line.substring(i + " applied=".length()));
            }
         }
      }
      return rows;
   }

   private static String readSettingsRaw() throws Exception {
      // R37: Settings.save() writes user_settings.json (the import-proof
      // live file); settings.json is only the pre-R37 fallback a fresh
      // install seeds from.
      Path user = Path.of("user_settings.json");
      return Files.readString(Files.exists(user) ? user : Path.of("settings.json"));
   }

   /** gson-serialized value of one key ("1.25", "false", "\"low\"") or <missing> */
   private static String jsonValue(String raw, String key) {
      try {
         JsonObject o = (JsonObject) new Gson().fromJson(raw, JsonObject.class);
         JsonElement e = o == null ? null : o.get(key);
         return e == null ? "<missing>" : new Gson().toJson(e);
      } catch (Exception ex) {
         return "<unparseable:" + ex + ">";
      }
   }

   // ---- value pickers (non-default staging per row) -------------------------
   private static Double snap(double raw, double step) {
      double s = step > 0 ? step : 1.0;
      long n = Math.round(raw / s);
      return BigDecimal.valueOf(n).multiply(BigDecimal.valueOf(s)).doubleValue();
   }

   private static Double pickNumber(Setting st) {
      double min = (Double) st.min;
      double max = (Double) st.max;
      double def = ((Number) st.defaultValue).doubleValue();
      double[] cands = {snap((min + max) / 2.0, st.step), snap(min + st.step, st.step),
         snap(min, st.step), snap(max - st.step, st.step), snap(max, st.step)};
      for (double c : cands) {
         if (c >= min - 1e-9 && c <= max + 1e-9 && Math.abs(c - def) > 1e-9) {
            return c;
         }
      }
      return null;
   }

   private static String pickOption(Setting st) {
      int[] order = {1, 2, 0, 3, 4};
      String def = String.valueOf(st.defaultValue);
      for (int i : order) {
         if (i < st.options.size()) {
            String o = st.options.get(i);
            if (!o.equals(def)) {
               return o;
            }
         }
      }
      return null;
   }

   private static Object pickNonDefault(Setting st) {
      switch (st.type) {
         case BOOL:
            return !((Boolean) st.defaultValue);
         case NUMBER:
            return pickNumber(st);
         case OPTION:
            return pickOption(st);
         default:
            return null;
      }
   }

   // =========================================================================
   // MODE A: settings_child_dump (the fresh-JVM verifier)
   // =========================================================================
   private static void childDump() throws Exception {
      // R37: dump the file the game actually READS: user_settings.json
      // first, the shipped settings.json only when no user file exists
      // (fresh install / legacy healing scenarios).
      Path f = Files.exists(Path.of("user_settings.json"))
         ? Path.of("user_settings.json") : Path.of("settings.json");
      System.out.println("CHILD_CWD " + Path.of("").toAbsolutePath());
      if (Files.exists(f)) {
         try {
            for (String line : Files.readAllLines(f)) {
               System.out.println("CHILD_SETTINGS_JSON " + line);
            }
         } catch (Exception ex) {
            System.out.println("CHILD_SETTINGS_JSON <unreadable: " + ex + ">");
         }
      } else {
         System.out.println("CHILD_SETTINGS_JSON <absent>");
      }
      // touching Settings.get() in this fresh JVM performs the load (and the
      // R29 quarantine if the file is corrupt)
      Settings s = Settings.get();
      System.out.println("CHILD loadedFromFile=" + s.loadedFromFile);
      List<Setting> rows = SettingsRegistry.all();
      for (Setting st : rows) {
         System.out.println("ROW " + st.id + " applied=" + String.valueOf(st.applied));
      }
      System.out.println("DUMP_OK " + rows.size());
   }

   // =========================================================================
   // MODE B: settings_roundtrip (parent; CWD must be an empty temp dir)
   // =========================================================================
   private static void settingsRoundtrip() throws Exception {
      guardFreshCwd("settings_roundtrip", false);
      Path here = Path.of("").toAbsolutePath();
      System.out.println("[probe] settings file under test: " + here.resolve("user_settings.json"));

      List<Setting> rows = SettingsRegistry.all(); // registerAll + fresh Settings load
      check("registry exposes rows", rows.size() >= 40, "rows=" + rows.size());

      // (1a) REAL preset flow first (the Screens profile-row path):
      //     stagePreset("low") + apply must land the coherent LOW flat state.
      SettingsRegistry.stagePreset("low");
      List<String> presetFailures = SettingsRegistry.apply();
      check("preset apply (stagePreset low) returns zero failures",
         presetFailures.isEmpty(), String.valueOf(presetFailures));
      String rawLow = readSettingsRaw();
      check("preset path: LOW flat state persisted (ssr=false, gi/shadow/bloom idx=0.0)",
         rawLow.contains("\"ssr\":false") && rawLow.contains("\"giQualityIdx\":0.0")
            && rawLow.contains("\"shadowQualityIdx\":0.0")
            && rawLow.contains("\"bloomQualityIdx\":0.0"),
         "ssr=" + jsonValue(rawLow, "ssr") + " gi=" + jsonValue(rawLow, "giQualityIdx")
            + " shadow=" + jsonValue(rawLow, "shadowQualityIdx")
            + " bloom=" + jsonValue(rawLow, "bloomQualityIdx"));

      // (1b) stage a non-default value on every row via the real stage() path
      //      (qualityTier is left alone: the registry recomputes it from the
      //      flat state via detectPreset - the documented truth law)
      for (Setting st : rows) {
         if ("graphics.qualityTier".equals(st.id)) {
            continue;
         }
         Object v = "display.uiScale".equals(st.id) ? "100%" : pickNonDefault(st);
         if (v == null) {
            note("row not staged (only options == default): " + st.id + " (" + st.applied + ")");
            continue;
         }
         check("stage " + st.id + " = " + v, SettingsRegistry.stage(st.id, v), "");
      }

      // (2) apply through the registry (the Screens.onSettingValue -> APPLY path)
      List<String> failures = SettingsRegistry.apply();
      check("apply() returns zero failures", failures.isEmpty(), String.valueOf(failures));

      // (3) the display-mode family persists through its own real KEEP path
      SettingsRegistry.applyDisplayFamily();
      String rawFamily = readSettingsRaw();
      check("BUG-PROBE display family: applyDisplayFamily persists the KEEP choice"
            + " (display.modeIdx must be 1.0 for borderless)",
         rawFamily.contains("\"display.modeIdx\":1.0"),
         "display.modeIdx=" + jsonValue(rawFamily, "display.modeIdx"));

      // (4) uiScale ratio dance: 150% -> 1.5 on disk, then 125% -> 1.25 (R29)
      check("stage display.uiScale 150%", SettingsRegistry.stage("display.uiScale", "150%"), "");
      SettingsRegistry.apply();
      String snap150 = readSettingsRaw();
      System.out.println("[probe] uiScale raw disk value after 150% apply: "
         + jsonValue(snap150, "uiScale"));
      check("uiScale on disk is RATIO 1.5 after staging 150% (not percent 150.0)",
         snap150.contains("\"uiScale\":1.5") && !snap150.contains("\"uiScale\":150"),
         "raw=" + jsonValue(snap150, "uiScale"));

      check("stage display.uiScale 125%", SettingsRegistry.stage("display.uiScale", "125%"), "");
      SettingsRegistry.apply();
      String raw = readSettingsRaw();
      String uiDisk = jsonValue(raw, "uiScale");
      System.out.println("[probe] uiScale raw disk line: \"uiScale\":" + uiDisk);
      check("R29 uiScale: settings.json holds \"uiScale\":1.25 (RATIO), NOT 125.0/200%",
         raw.contains("\"uiScale\":1.25") && !raw.contains("\"uiScale\":125.0")
            && !raw.contains("\"uiScale\":150") && !raw.contains("\"uiScale\":125,"),
         "raw uiScale=" + uiDisk);

      // (5) print the resulting settings.json (one key per line)
      System.out.println("[probe] settings.json content after applies:");
      JsonObject o = (JsonObject) new Gson().fromJson(raw, JsonObject.class);
      for (Map.Entry<String, JsonElement> e : o.entrySet()) {
         System.out.println("SETTINGS_JSON " + e.getKey() + "=" + new Gson().toJson(e.getValue()));
      }

      // (6) special-key asserts (explicit, per the R29 verification brief)
      check("special key taa persists as boolean \"taa\":false",
         raw.contains("\"taa\":false"), "raw=" + jsonValue(raw, "taa"));
      check("special key exposure persists as number 1.65",
         raw.contains("\"exposure\":1.65"), "raw=" + jsonValue(raw, "exposure"));
      check("special key shadowQualityIdx persists as index 1.0",
         raw.contains("\"shadowQualityIdx\":1.0"), "raw=" + jsonValue(raw, "shadowQualityIdx"));
      check("special key preset persists as string \"low\"",
         raw.contains("\"preset\":\"low\""), "raw=" + jsonValue(raw, "preset"));

      // (7) in-session consumer-unit evidence (same class of bug R29 fixed for
      //     uiScale: persist() vs applyOne() unit disagreement)
      double shakeRow = ((Number) SettingsRegistry.byId("camera.feelShake").applied).doubleValue();
      double wantShake = shakeRow / 100.0;
      check("BUG-PROBE feel consumer: FeelSettings.shakeScale == row/100 ("
            + wantShake + ")", Math.abs(FeelSettings.shakeScale - wantShake) < 1e-6,
         "actual=" + FeelSettings.shakeScale + " (FeelSettings law: 1.0 = canon, range 0..1.5)");
      double flashRow = ((Number) SettingsRegistry.byId("camera.feelFlash").applied).doubleValue();
      double wantFlash = flashRow / 100.0;
      check("BUG-PROBE photosensitivity consumer: FeelSettings.flashClamp == row/100 ("
            + wantFlash + ")", Math.abs(FeelSettings.flashClamp - wantFlash) < 1e-6,
         "actual=" + FeelSettings.flashClamp + " (flashClamp law: 0..1)");
      double bloomRow = ((Number) SettingsRegistry.byId("graphics.bloomIntensity").applied).doubleValue();
      check("BUG-PROBE bloom consumer: Settings.bloomIntensity() == row/100 ("
            + bloomRow / 100.0 + ")",
         Math.abs(Settings.get().bloomIntensity() - bloomRow / 100.0) < 1e-6,
         "actual=" + Settings.get().bloomIntensity() + " (Settings.bloomIntensity clamps 0..2)");
      double tpRow = ((Number) SettingsRegistry.byId("camera.tpDistance").applied).doubleValue();
      check("control: tpDistance consumer is raw meters (unit-consistent row)",
         Math.abs(FeelSettings.tpDistance - tpRow) < 1e-6,
         "actual=" + FeelSettings.tpDistance + " row=" + tpRow);

      // (8) spawn a FRESH child JVM in the SAME temp cwd and diff every row
      Child c = runChild("settings_child_dump", here);
      check("child dump exited 0", c.exit == 0, "exit=" + c.exit);
      Map<String, String> childRows = parseRows(c.out);
      check("child dumped all " + rows.size() + " rows", childRows.size() == rows.size(),
         "childRows=" + childRows.size());
      String expectedQuality = Settings.get().detectPreset();
      System.out.println("[probe] qualityTier expected (Settings.detectPreset of the persisted"
         + " flat state, the registry truth law) = " + expectedQuality
         + " ; detectStagedPreset() = " + SettingsRegistry.detectStagedPreset());
      for (Setting st : SettingsRegistry.all()) {
         String expected = st.id.equals("graphics.qualityTier")
            ? expectedQuality : String.valueOf(st.applied);
         String actual = childRows.get(st.id);
         check("row " + st.id + " child==parent", expected.equals(actual),
            "expected=" + expected + " actual=" + actual);
      }
      String uiChild = childRows.get("display.uiScale");
      check("R29 uiScale child row reads 125% and NOT 200%", "125%".equals(uiChild),
         "child=" + uiChild);

      // (9) legacy-percent healing: the OLD buggy "uiScale":125.0 file shape
      Path legacy = Files.createTempDirectory("strata_persist_legacy");
      Files.writeString(legacy.resolve("settings.json"),
         "{\"uiScale\":125.0,\"preset\":\"medium\",\"taa\":true}");
      System.out.println("[probe] legacy healing dir: " + legacy);
      Child lc = runChild("settings_child_dump", legacy);
      check("legacy child exited 0", lc.exit == 0, "exit=" + lc.exit);
      Map<String, String> legacyRows = parseRows(lc.out);
      String legacyUi = legacyRows.get("display.uiScale");
      check("legacy healing: raw uiScale 125.0 resolves to 125% (NOT 200%)",
         "125%".equals(legacyUi), "child row=" + legacyUi);
   }

   // =========================================================================
   // MODE C: corrupt_quarantine
   // =========================================================================
   private static void corruptQuarantine() throws Exception {
      guardFreshCwd("corrupt_quarantine", false);

      // shape 1: literal garbage (not JSON)
      Path d1 = Files.createTempDirectory("strata_persist_corrupt_garbage");
      String garbage = "THIS IS NOT JSON{{{{";
      Files.writeString(d1.resolve("settings.json"), garbage);
      System.out.println("[probe] garbage corruption dir: " + d1);
      Child c1 = runChild("settings_child_dump", d1);
      check("garbage: child JVM exited 0 (boot survived)", c1.exit == 0, "exit=" + c1.exit);
      check("garbage: child stderr carries the quarantine line",
         c1.err.contains("[settings] settings.json failed to parse"), "stderr=" + c1.err.trim());
      check("garbage: settings.json.corrupt exists", Files.exists(d1.resolve("settings.json.corrupt")),
         "path=" + d1.resolve("settings.json.corrupt"));
      check("garbage: settings.json was moved aside (absent, not left in place)",
         !Files.exists(d1.resolve("settings.json")), "dir=" + d1);
      check("garbage: quarantine preserved the original bytes",
         garbage.equals(Files.readString(d1.resolve("settings.json.corrupt"))),
         "corrupt copy=" + Files.readString(d1.resolve("settings.json.corrupt")));
      Map<String, String> rows1 = parseRows(c1.out);
      check("garbage: child booted with DEFAULTS (graphics.taa=true)",
         "true".equals(rows1.get("graphics.taa")), "child taa=" + rows1.get("graphics.taa"));

      // shape 2: valid JSON, wrong value types
      Path d2 = Files.createTempDirectory("strata_persist_corrupt_types");
      Files.writeString(d2.resolve("settings.json"), "{\"taa\":\"banana\",\"exposure\":\"fast\"}");
      System.out.println("[probe] wrong-types corruption dir: " + d2);
      Child c2 = runChild("settings_child_dump", d2);
      check("wrong types: child JVM exited 0 (no crash)", c2.exit == 0, "exit=" + c2.exit);
      check("wrong types: no quarantine fired (valid JSON, mistyped keys skipped)",
         !Files.exists(d2.resolve("settings.json.corrupt"))
            && !c2.err.contains("failed to parse"), "stderr=" + c2.err.trim());
      Map<String, String> rows2 = parseRows(c2.out);
      check("wrong types: defaults stand (graphics.taa=true, camera.exposure=1.0)",
         "true".equals(rows2.get("graphics.taa")) && "1.0".equals(rows2.get("camera.exposure")),
         "taa=" + rows2.get("graphics.taa") + " exposure=" + rows2.get("camera.exposure"));
   }

   // =========================================================================
   // MODE D: world_roundtrip (CWD must be an empty temp dir; DB = saves/strata.db)
   // =========================================================================
   private static void worldRoundtrip() throws Exception {
      guardFreshCwd("world_roundtrip", true);
      long seed1 = 20260101L;
      long seed2 = 20260303L;

      // same registry init HeadlessTest.main performs before its save checks -
      // World.setBlock -> Blocks.liquid() consults BlockRegistry
      BlockRegistry.load();
      SaveManager save = SaveManager.open();
      check("SaveManager.open() available (saves/strata.db)", save.available(),
         "lastError=" + save.lastError);

      // ---- build the world exactly like HeadlessTest.saveChecks ----
      World w1 = new World(seed1);
      Chunk c1 = new Chunk(3, -7);
      c1.worldSeed = w1.seed;
      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            for (int y = 0; y <= 30; y++) {
               c1.setBlockRaw(x, y, z, 3);
            }
         }
      }
      c1.stage = Chunk.Stage.TERRAIN;
      w1.map.put(Chunk.key(3, -7), c1);
      // the REAL edit path: World.setBlock finds the chunk in world.map
      w1.setBlock(56, 40, -105, 23, false);
      check("in-memory edit via World.setBlock (block 23 at local 8,40,7)",
         c1.getBlock(8, 40, 7) == 23, "block=" + c1.getBlock(8, 40, 7));
      check("chunk marked modified by the edit", c1.modified, "modified=" + c1.modified);

      Player p1 = new Player(w1);
      p1.setPosition(12.5, 40.25, -3.75);
      p1.yaw = 1.23F;
      p1.pitch = -0.2F;
      p1.health = 13;
      p1.xp = 7;
      p1.level = 2;
      p1.setMode(Player.Mode.CREATIVE);
      PlayerInventory inv1 = new PlayerInventory();
      inv1.setHotbar(0, 3, 32);
      inv1.get(40).set(1016, 7);
      WorldStateLedger ledger1 = new WorldStateLedger();
      ledger1.setInt("probe.key", 42);
      w1.dayTime = 0.61;

      System.out.println("[probe] mirroring Main.saveSession (Main.java:2789):"
         + " save.saveAll(world, player, state.inventory, state.slot, state.ledger)");
      int written = save.saveAll(w1, p1, inv1, 5, ledger1);
      check("saveAll wrote the 1 modified chunk", written == 1, "written=" + written);

      // ---- WAL evidence (while the connection is live) ----
      check("saves/strata.db-wal sidecar exists after save (WAL)",
         Files.exists(Path.of("saves/strata.db-wal")),
         "wal=" + Path.of("saves/strata.db-wal").toAbsolutePath());
      String journalMode = "<query failed>";
      try (Connection cn = java.sql.DriverManager.getConnection("jdbc:sqlite:saves/strata.db");
           Statement st = cn.createStatement();
           ResultSet rs = st.executeQuery("PRAGMA journal_mode")) {
         if (rs.next()) {
            journalMode = rs.getString(1);
         }
      } catch (Exception ex) {
         journalMode = "<query failed: " + ex + ">";
      }
      check("PRAGMA journal_mode == wal", "wal".equalsIgnoreCase(journalMode),
         "journal_mode=" + journalMode);

      save.close();

      // ---- reopen and verify the round trip ----
      SaveManager reopen = SaveManager.open();
      check("reopened db available", reopen.available(), "lastError=" + reopen.lastError);
      check("reopened db has a save (meta rows)", reopen.hasSave(), "");
      Map<Long, byte[]> chunks1 = reopen.loadChunks(seed1);
      check("seed1 chunk image present (3,-7)", chunks1.containsKey(Chunk.key(3, -7)),
         "count=" + chunks1.size());
      byte[] img1 = chunks1.get(Chunk.key(3, -7));
      boolean blockOk = img1 != null && img1[Chunk.idx(8, 40, 7)] == 23
         && img1[Chunk.idx(8, 30, 7)] == 3;
      check("block edit survived deflate roundtrip (23 at 8,40,7; ground 3 at 8,30,7)",
         blockOk, "img[8,40,7]=" + (img1 == null ? "?" : img1[Chunk.idx(8, 40, 7)])
            + " img[8,30,7]=" + (img1 == null ? "?" : img1[Chunk.idx(8, 30, 7)]));
      Map<String, String> meta1 = reopen.readMeta();
      check("player meta: seed/position/health/gamemode/level roundtrip",
         Long.toString(seed1).equals(meta1.get("seed")) && "12.5".equals(meta1.get("px"))
            && "40.25".equals(meta1.get("py")) && "-3.75".equals(meta1.get("pz"))
            && "13".equals(meta1.get("health")) && "creative".equals(meta1.get("gamemode"))
            && "2".equals(meta1.get("level")),
         "seed=" + meta1.get("seed") + " px=" + meta1.get("px") + " py=" + meta1.get("py")
            + " pz=" + meta1.get("pz") + " health=" + meta1.get("health")
            + " mode=" + meta1.get("gamemode") + " level=" + meta1.get("level"));
      check("selected slot roundtrips", reopen.readSelectedSlot() == 5,
         "slot=" + reopen.readSelectedSlot());
      List<ItemStack> invBack = reopen.readInventory();
      boolean invOk = invBack != null && invBack.size() == PlayerInventory.SIZE
         && invBack.get(0).itemId == 3 && invBack.get(0).count == 32
         && invBack.get(40).itemId == 1016 && invBack.get(40).count == 7
         && invBack.get(44).isEmpty();
      check("inventory roundtrips (45 slots; hotbar0=3x32; slot40=1016x7; 44 empty)",
         invOk, "size=" + (invBack == null ? "?" : invBack.size())
            + " slot0=" + (invBack == null ? "?" : invBack.get(0).itemId + "x" + invBack.get(0).count)
            + " slot40=" + (invBack == null ? "?" : invBack.get(40).itemId + "x" + invBack.get(40).count));
      boolean led1Ok = false;
      String led1Txt = "";
      for (String[] row : reopen.readLedger(seed1)) {
         if ("probe.key".equals(row[0])) {
            led1Ok = row[1] != null && row[2] != null && Math.abs(Double.parseDouble(row[2]) - 42.0) < 1e-9;
            led1Txt = java.util.Arrays.toString(row);
         }
      }
      check("seed1 ledger row roundtrips (probe.key=42)", led1Ok, "row=" + led1Txt);

      // ---- second seed in the SAME db: isolation of (seed,cx,cz) rows ----
      World w2 = new World(seed2);
      Chunk c2 = new Chunk(3, -7);
      c2.worldSeed = w2.seed;
      c2.setBlockRaw(8, 40, 7, 99);
      c2.setBlockRaw(8, 30, 7, 99);
      c2.stage = Chunk.Stage.TERRAIN;
      w2.map.put(Chunk.key(3, -7), c2);
      Player p2 = new Player(w2);
      p2.setPosition(100.5, 50.0, 100.5);
      p2.health = 9;
      PlayerInventory inv2 = new PlayerInventory();
      inv2.setHotbar(2, 5, 3);
      WorldStateLedger ledger2 = new WorldStateLedger();
      ledger2.setInt("probe.key", 77);
      int written2 = reopen.saveAll(w2, p2, inv2, 2, ledger2);
      check("saveAll wrote seed2's 1 modified chunk", written2 == 1, "written=" + written2);

      check("chunk rows are seed-keyed (1 per seed)",
         reopen.savedChunkCount(seed1) == 1 && reopen.savedChunkCount(seed2) == 1,
         "seed1=" + reopen.savedChunkCount(seed1) + " seed2=" + reopen.savedChunkCount(seed2));
      byte[] img1b = reopen.loadChunks(seed1).get(Chunk.key(3, -7));
      byte[] img2 = reopen.loadChunks(seed2).get(Chunk.key(3, -7));
      check("SEED ISOLATION: seed1 block still 23 after seed2 wrote 99 at same (3,-7)",
         img1b != null && img1b[Chunk.idx(8, 40, 7)] == 23,
         "seed1[8,40,7]=" + (img1b == null ? "?" : img1b[Chunk.idx(8, 40, 7)]));
      check("seed2 block is 99 (same chunk key, different seed row)",
         img2 != null && img2[Chunk.idx(8, 40, 7)] == 99,
         "seed2[8,40,7]=" + (img2 == null ? "?" : img2[Chunk.idx(8, 40, 7)]));
      boolean led1Still = false;
      String led1StillTxt = "";
      for (String[] row : reopen.readLedger(seed1)) {
         if ("probe.key".equals(row[0])) {
            led1Still = Math.abs(Double.parseDouble(row[2]) - 42.0) < 1e-9;
            led1StillTxt = java.util.Arrays.toString(row);
         }
      }
      check("SEED ISOLATION: seed1 ledger still 42 (seed2 wrote 77 under its own seed)",
         led1Still, "row=" + led1StillTxt);
      boolean led2Ok = false;
      for (String[] row : reopen.readLedger(seed2)) {
         if ("probe.key".equals(row[0])) {
            led2Ok = Math.abs(Double.parseDouble(row[2]) - 77.0) < 1e-9;
         }
      }
      check("seed2 ledger row present (77)", led2Ok, "");
      Map<String, String> meta2 = reopen.readMeta();
      // ---- R30: PLAYER-PROFILE SEED ISOLATION (the R29 report 7.8 fix) ----
      // savePlayer + the async batch now dual-write every player key
      // (global legacy + "p<seed>." scoped); readPlayerMeta(seed) serves the
      // world being booted. Proven here on the SAME db with two saved seeds.
      Map<String, String> prof1 = reopen.readPlayerMeta(seed1);
      Map<String, String> prof2 = reopen.readPlayerMeta(seed2);
      check("R30 player-profile isolation: seed1 keeps its position/health/inventory",
         "12.5".equals(prof1.get("px")) && "13".equals(prof1.get("health"))
            && prof1.containsKey("inv_0") && "32".equals(prof1.get("inv_0").split(",")[1]),
         "px=" + prof1.get("px") + " health=" + prof1.get("health")
            + " inv0=" + prof1.get("inv_0"));
      check("R30 player-profile isolation: seed2 keeps its own position/health",
         "100.5".equals(prof2.get("px")) && "9".equals(prof2.get("health")),
         "px=" + prof2.get("px") + " health=" + prof2.get("health"));
      check("R30 player-profile isolation: per-world selected slots (seed1=5, seed2=2)",
         reopen.readSelectedSlot(seed1) == 5 && reopen.readSelectedSlot(seed2) == 2,
         "s1=" + reopen.readSelectedSlot(seed1) + " s2=" + reopen.readSelectedSlot(seed2));
      check("R30 legacy law intact: the no-arg readers still read the LAST-saved world",
         reopen.readSelectedSlot() == 2 && "100.5".equals(meta2.get("px")),
         "slot=" + reopen.readSelectedSlot() + " px=" + meta2.get("px"));
      check("R30 fresh-world law: a NEVER-saved seed boots with an EMPTY profile",
         reopen.readPlayerMeta(987654L).isEmpty(),
         "size=" + reopen.readPlayerMeta(987654L).size());
      note("R30: meta stays a single GLOBAL k/v table by design (last-played UX,"
         + " old readers untouched); the player PROFILE is additionally seed-scoped"
         + " (p<seed>.<key> twins) and the boot reads the scoped profile for the"
         + " world being restored. meta seed=" + meta2.get("seed")
         + " px=" + meta2.get("px") + ".");
      note("SaveManager.dropSeed (SaveManager.java) has zero production callers -"
         + " old-seed chunk rows accumulate in strata.db when a new world is created.");
      reopen.close();
   }

   // =========================================================================
   // MODE E: writer_drain
   // =========================================================================
   private static void writerDrain() throws Exception {
      guardFreshCwd("writer_drain", true);
      long seed = 555000L;
      SaveManager save = SaveManager.open();
      check("SaveManager.open() available", save.available(), "lastError=" + save.lastError);
      save.enableAsyncWriter();
      check("async writer is live after enableAsyncWriter()", save.asyncWriterLive(), "");

      World w = new World(seed);
      Chunk c = new Chunk(1, 1);
      c.worldSeed = w.seed;
      c.setBlockRaw(8, 40, 8, 7);
      c.stage = Chunk.Stage.TERRAIN;
      w.map.put(Chunk.key(1, 1), c);
      Player p = new Player(w);
      p.setPosition(5.5, 42.5, 21.5);
      PlayerInventory inv = new PlayerInventory();
      inv.setHotbar(0, 3, 4);
      WorldStateLedger ledger = new WorldStateLedger();
      int n = save.submitAutosave(w, p, inv, 3, ledger);
      check("submitAutosave snapshotted the 1 modified chunk", n == 1, "n=" + n);

      long t0 = System.nanoTime();
      save.awaitWriter(5000L);
      long ms = (System.nanoTime() - t0) / 1_000_000L;
      check("awaitWriter(5000) returned and is bounded (<6000ms)", ms < 6000L, "elapsedMs=" + ms);
      check("awaitWriter shut the writer down", !save.asyncWriterLive(), "");
      save.close();

      SaveManager verify = SaveManager.open();
      Map<Long, byte[]> chunks = verify.loadChunks(seed);
      byte[] img = chunks.get(Chunk.key(1, 1));
      check("async batch committed the chunk (block 7 at 8,40,8)",
         img != null && img[Chunk.idx(8, 40, 8)] == 7,
         "img=" + (img == null ? "missing" : String.valueOf(img[Chunk.idx(8, 40, 8)])));
      check("async batch committed player meta (slot=3, inv hotbar0=3x4)",
         verify.readSelectedSlot() == 3 && verify.readInventory() != null
            && verify.readInventory().get(0).itemId == 3,
         "slot=" + verify.readSelectedSlot());
      verify.close();
   }
}
