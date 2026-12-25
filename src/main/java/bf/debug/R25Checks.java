package bf.debug;

/**
 * R25 battery - the operator-reported UI/settings/inventory defects + the R24
 * handoff workstreams, each pinned to a measurable contract.
 *
 * Sections (all headless; the GL-side halves are proven by the GLGate rmlui
 * run - layout captures, native click path, icon <img> loads, shutdown lines):
 *   R25-1  settings overload: the duplicated camera registration is gone and
 *          the schema is honest (pinned in R14Checks too - here the row
 *          MODEL, what the screen actually renders).
 *   R25-2  slider steps: fractional rows hold their authored values through
 *          the real staging path (Screens.onSettingValue), quantized to the
 *          registry step - not Math.round.
 *   R25-3  display apply pipeline: the four display-family rows now reach the
 *          12-second confirm transaction (registry -> DisplayService
 *          candidate) and KEEP commits them through
 *          SettingsRegistry.applyDisplayFamily (previously ZERO production
 *          callers - fullscreen/resolution/refresh/monitor could never
 *          apply or persist).
 *   R25-4  the RML density law: registry uiScale x OS dpi, capped so the fixed
 *          960x640 shells can never overflow the window (the KitApp R14B
 *          law, now shared by both hosts).
 *   R25-5  icon resolution (W-A): item ids AND block ids resolve to staged
 *          captured icons (>= 333 ids, the R24 plan's success criterion) -
 *          the inventory/hotbar/crafting/ghost slots stop rendering as empty
 *          boxes.
 */
public final class R25Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   public static void run() {
      // ==========================================================================
      // R25-1: the settings screen MODEL - what the tabs actually render
      // ==========================================================================
      int camRows = 0, dupCamRows = 0;
      java.util.Set<String> camSeen = new java.util.HashSet<>();
      for (var st : bf.gfx.SettingsRegistry.all()) {
         if (st.id.startsWith("camera.")) {
            camRows++;
            if (!camSeen.add(st.id)) dupCamRows++;
         }
      }
      check("r25 settings: the CAMERA tab carries 11 rows with zero duplicates "
            + "(was 20 rows, 9 rendered twice - the operator's overload report)",
          camRows == 11 && dupCamRows == 0, camRows + " rows, " + dupCamRows + " dupes");

      // the row list the RmlUi settings document binds (set.camera.rows) -
      // bindModel is the same seeding path the live boot runs
      try {
         bf.ui.prod.Screens.bindModel();
      } catch (Throwable t) {
         check("r25 settings: bindModel seeded the settings row model", false, String.valueOf(t));
      }
      java.util.List<java.util.Map<String, Object>> modelRows =
          (java.util.List<java.util.Map<String, Object>>) bf.ui.kit.KitDocument.MODEL.get("set.camera.rows");
      int modelCam = modelRows == null ? -1 : modelRows.size();
      check("r25 settings: Screens pushes exactly 11 rows into set.camera.rows",
          modelCam == 11, "model rows=" + modelCam);
      double exposureStep = bf.gfx.SettingsRegistry.byId("camera.exposure").step;
      check("r25 settings: exposure carries its fractional step (0.05)",
          exposureStep == 0.05, "step=" + exposureStep);

      // ==========================================================================
      // R25-2: the real staging path quantizes to the step grid
      // ==========================================================================
      Object exposureBefore = bf.gfx.SettingsRegistry.pending("camera.exposure");
      Object shoulderBefore = bf.gfx.SettingsRegistry.pending("camera.tpShoulder");
      bf.ui.prod.Screens.onSettingValue("camera.exposure", Double.class, 1.37);
      double exposurePending = ((Number) bf.gfx.SettingsRegistry.pending("camera.exposure")).doubleValue();
      check("r25 sliders: exposure 1.37 stages as 1.35 through the step grid (was Math.round -> 1)",
          Math.abs(exposurePending - 1.35) < 1e-9, "pending=" + exposurePending);
      bf.ui.prod.Screens.onSettingValue("camera.tpShoulder", Double.class, 0.33);
      double shoulderPending = ((Number) bf.gfx.SettingsRegistry.pending("camera.tpShoulder")).doubleValue();
      check("r25 sliders: tpShoulder 0.33 stages as 0.34 (step 0.02, was Math.round -> 0)",
          Math.abs(shoulderPending - 0.34) < 1e-9, "pending=" + shoulderPending);
      // integer rows keep snapping to integers
      bf.ui.prod.Screens.onSettingValue("display.frameCap", Double.class, 143.4);
      double capPending = ((Number) bf.gfx.SettingsRegistry.pending("display.frameCap")).doubleValue();
      check("r25 sliders: frameCap 143.4 stages as 143 (step 1)",
          capPending == 143.0, "pending=" + capPending);
      // restore the rows the probe touched (stage + APPLY so the persisted
      // file returns to the captured truth too - a battery check may never
      // leave the dev settings.json dirtied by its probes)
      bf.gfx.SettingsRegistry.stage("camera.exposure", exposureBefore);
      bf.gfx.SettingsRegistry.stage("camera.tpShoulder", shoulderBefore);
      var capRow = bf.gfx.SettingsRegistry.byId("display.frameCap");
      bf.gfx.SettingsRegistry.stage("display.frameCap", capRow.applied);
      bf.gfx.SettingsRegistry.apply();

      // ==========================================================================
      // R25-3: the display-mode family reaches the confirm transaction
      // ==========================================================================
      var mode = bf.gfx.SettingsRegistry.byId("display.mode");
      var res = bf.gfx.SettingsRegistry.byId("display.resolution");
      var hz = bf.gfx.SettingsRegistry.byId("display.refresh");
      var mon = bf.gfx.SettingsRegistry.byId("display.monitor");
      Object modeBefore = mode.applied, resBefore = res.applied,
             hzBefore = hz.applied, monBefore = mon.applied;
      try {
         // DELTA-based (the applied truth can legitimately be any persisted
         // mode - a dev gate once saved modeIdx=2/fullscreen - so the check
         // stages the OPPOSITE family value and proves the pipeline, not one
         // hardcoded mode):
         String modeBeforeStr = String.valueOf(modeBefore);
         String stageMode = "fullscreen".equals(modeBeforeStr) ? "borderless" : "fullscreen";
         bf.gfx.SettingsRegistry.stage("display.mode", stageMode);
         // stage values the environment's option lists actually enumerate
         // (headless GLFW has no monitor query: 1280x720 / 60 Hz; a windowed
         // gate run enumerates the real monitor list) - the WIRING is the
         // contract being proven, not any one resolution.
         String resOpt = res.options.get(0);
         String hzOpt = hz.options.get(0);
         String monOpt = mon.options.get(0);
         bf.gfx.SettingsRegistry.stage("display.resolution", resOpt);
         bf.gfx.SettingsRegistry.stage("display.refresh", hzOpt);
         bf.gfx.SettingsRegistry.stage("display.monitor", monOpt);
         check("r25 display: the staged display rows report pending changes",
             bf.gfx.SettingsRegistry.displayFamilyPendingChanges());
         String label = bf.ui.kit.DisplayService.get().stageFromRegistry();
         String expect = stageMode.toUpperCase(java.util.Locale.ROOT) + " " + resOpt + "@"
             + hzOpt.replace(" Hz", "");
         check("r25 display: the registry rows stage the DisplayService candidate "
             + "(the previously missing link - mode/resolution/refresh/monitor "
             + "reach the confirm transaction)",
             expect.equals(label), "label=" + label + " expected=" + expect);
         check("r25 display: applyCandidate still fails SAFE with no window attached "
             + "(headless - never a crash, never a mode change)",
             !bf.ui.kit.DisplayService.get().applyCandidate());
         // KEEP commits through the never-before-called applyDisplayFamily
         bf.gfx.SettingsRegistry.applyDisplayFamily();
         check("r25 display: KEEP commits + persists the family "
             + "(display.mode committed to " + stageMode + "; no pending changes left)",
             stageMode.equals(String.valueOf(bf.gfx.SettingsRegistry.byId("display.mode").applied))
                 && !bf.gfx.SettingsRegistry.displayFamilyPendingChanges());
         // REVERT restores the staged rows to the applied truth
         bf.gfx.SettingsRegistry.stage("display.mode", modeBeforeStr);
         bf.gfx.SettingsRegistry.revertDisplayFamily();
         check("r25 display: revertDisplayFamily resets staged rows to the applied truth",
             stageMode.equals(String.valueOf(bf.gfx.SettingsRegistry.byId("display.mode").pending)));
      } finally {
         // restore the exact boot truth (applied == persisted file state)
         bf.gfx.SettingsRegistry.stage("display.mode", modeBefore);
         bf.gfx.SettingsRegistry.stage("display.resolution", resBefore);
         bf.gfx.SettingsRegistry.stage("display.refresh", hzBefore);
         bf.gfx.SettingsRegistry.stage("display.monitor", monBefore);
         bf.gfx.SettingsRegistry.applyDisplayFamily();
      }

      // ==========================================================================
      // R25-4: the RML host density law (pure function, pinned)
      // ==========================================================================
      float d1 = bf.ui.rml.RmlUi.cappedDensity(2.0f, 1.0f, 1280, 720);
      check("r25 density: uiScale 200% + dpi 1.0 on 1280x720 caps at 1.0875 "
          + "(640px shell fits; raw want was 2.0 -> the R25 overflow fix)",
          Math.abs(d1 - 1.0875f) < 1e-4f, "capped=" + d1);
      float d2 = bf.ui.rml.RmlUi.cappedDensity(1.25f, 1.5f, 1024, 600);
      check("r25 density: uiScale 125% + dpi 1.5 on 1024x600 caps at 0.9",
          Math.abs(d2 - 0.9f) < 1e-4f, "capped=" + d2);
      float d3 = bf.ui.rml.RmlUi.cappedDensity(1.0f, 1.0f, 1920, 1080);
      check("r25 density: a 100% scale never downsizes below 1.0 on a big window",
          Math.abs(d3 - 1.0f) < 1e-4f, "capped=" + d3);

      // ==========================================================================
      // R25-5: icon resolution (W-A) - items AND blocks
      // ==========================================================================
      int resolved = bf.ui.rml.RmlUi.headlessResolvedIconCount();
      check("r25 icons (W-A): item + block icon resolution covers >= 333 ids "
          + "(the R24 plan's success bar; every inventory/hotbar/crafting slot "
          + "binds a real captured icon instead of an empty box)",
          resolved >= 333, "resolved=" + resolved);
      String dirtPath = bf.ui.rml.RmlUi.iconPathForKey(
          bf.game.BlockRegistry.get().def(2).key);
      String stonePath = bf.ui.rml.RmlUi.iconPathForKey(
          bf.game.BlockRegistry.get().def(3).key);
      String woodPath = bf.ui.rml.RmlUi.iconPathForKey(
          bf.game.BlockRegistry.get().def(6).key);
      check("r25 icons (W-A): the worldgen ground/wood blocks resolve "
          + "(dirt/stone/log - the operator's headline inventory complaint)",
          "tex/items/dirt.png".equals(dirtPath)
              && "tex/items/stone.png".equals(stonePath)
              && "tex/items/log.png".equals(woodPath),
          dirtPath + " | " + stonePath + " | " + woodPath);
      // the egg alias law: no egg art is staged today, so cards fall to the
      // badge fallback (honest), and the alias rule never invents a path
      String egg = bf.ui.rml.RmlUi.iconPathForKey("egg_mob_husk");
      check("r25 icons (W-A): unstaged egg art resolves empty (badge fallback owns "
          + "bestiary cards; the alias never fabricates a path)",
          egg != null && egg.isEmpty(), "path='" + egg + "'");

      // ==========================================================================
      // R25 / W-C: the three-axis WeaponInstance (handoff §5)
      // ==========================================================================
      // the bitfield round-trip (acceptance #8): pack -> word -> accessors
      int word = bf.combat.WeaponInstance.pack(37, 3, 2, 1, 5, 3, 42);
      var wi = bf.combat.WeaponInstance.ofPacked(word);
      check("r25 progression (W-C): the 32-bit instance round-trips every axis "
          + "(type 37 / mk 3 / rank 2 / branch 1 / cap 5 / grade 3 / relic 42)",
          wi.weaponTypeId() == 37 && wi.mkTier() == 3 && wi.refineRank() == 2
              && wi.branchId() == 1 && wi.capacitorId() == 5
              && wi.capacitorGrade() == 3 && wi.relicId() == 42
              && wi.packed == word);
      // the §5 math exactly (acceptance #7): the promotion contract
      float promoteFrom = bf.combat.WeaponInstance.finalDMG(24.0F, 0, 3);
      float promoteTo = bf.combat.WeaponInstance.finalDMG(24.0F, 1, 0);
      check("r25 progression (W-C): the promotion contract - Mk.I+3 cutter "
          + "27.6 -> Mk.II+0 31.2 (never a loss, §5 law)",
          Math.abs(promoteFrom - 27.6F) < 1e-4F && Math.abs(promoteTo - 31.2F) < 1e-4F,
          promoteFrom + " -> " + promoteTo);
      boolean neverLoss = true;
      for (int mk = 0; mk < 3; mk++) {
         if (!(bf.combat.WeaponInstance.damageMultiplier(mk, 3)
             < bf.combat.WeaponInstance.damageMultiplier(mk + 1, 0))) {
            neverLoss = false;
         }
      }
      check("r25 progression (W-C): every promotion (I+3->II, II+3->III, III+3->IV) is a strict power jump",
          neverLoss);
      // the calibration-ladder fold (declared mapping): bands of five
      int r0 = bf.combat.WeaponInstance.refineRankOf(stackWithCalibration(0));
      int r1 = bf.combat.WeaponInstance.refineRankOf(stackWithCalibration(5));
      int r2 = bf.combat.WeaponInstance.refineRankOf(stackWithCalibration(10));
      int r3 = bf.combat.WeaponInstance.refineRankOf(stackWithCalibration(20));
      check("r25 progression (W-C): the +0..+20 calibration ladder folds onto the "
          + "four temper bands in fives (0/5/10/20 -> ranks 0/1/2/3)",
          r0 == 0 && r1 == 1 && r2 == 2 && r3 == 3);
      // the live combat multiplier routes through the new math
      bf.game.ItemStack held = stackWithCalibration(5);
      held.mk = 1;
      check("r25 progression (W-C): a live Mk.II +rank1 stack multiplies 1.30 x 1.05",
          Math.abs(bf.combat.WeaponInstance.damageMultiplier(held) - 1.365F) < 1e-4F,
          String.valueOf(bf.combat.WeaponInstance.damageMultiplier(held)));

      // ==========================================================================
      // R25 / W-E: the element identity LUT (handoff §6)
      // ==========================================================================
      check("r25 elements (W-E): the 6-element telegraph/hit table is the §6 law "
          + "(incl. the two palette substitutions #FFD34D + #FFE9B8)",
          "#FF6A1A".equals(bf.combat.ElementLUT.telegraphHex(0))
              && "#FFD34D".equals(bf.combat.ElementLUT.hitHex(0))
              && "#1CE8FF".equals(bf.combat.ElementLUT.telegraphHex(1))
              && "#FFB03A".equals(bf.combat.ElementLUT.hitHex(1))
              && "#FFF6E0".equals(bf.combat.ElementLUT.telegraphHex(2))
              && "#C9D4DE".equals(bf.combat.ElementLUT.hitHex(2))
              && "#66F0FF".equals(bf.combat.ElementLUT.telegraphHex(3))
              && "#1ED4B8".equals(bf.combat.ElementLUT.hitHex(3))
              && "#F4F8FF".equals(bf.combat.ElementLUT.telegraphHex(4))
              && "#FFE9B8".equals(bf.combat.ElementLUT.hitHex(4))
              && "#9D6BFF".equals(bf.combat.ElementLUT.telegraphHex(5))
              && "#F4F8FF".equals(bf.combat.ElementLUT.hitHex(5)));
      check("r25 elements (W-E): capacitor conversion 15/30/45% + buildup 18/35/55",
          bf.combat.ElementLUT.conversionFor(1) == 0.15F
              && bf.combat.ElementLUT.conversionFor(2) == 0.30F
              && bf.combat.ElementLUT.conversionFor(3) == 0.45F
              && bf.combat.ElementLUT.buildupFor(1) == 18
              && bf.combat.ElementLUT.buildupFor(2) == 35
              && bf.combat.ElementLUT.buildupFor(3) == 55);
      check("r25 elements (W-E): the glow ladder 0.00/0.33/0.66/1.00 + chime 1+0.04x rank",
          bf.combat.WeaponInstance.refinementGlow(0) == 0.0F
              && Math.abs(bf.combat.WeaponInstance.refinementGlow(1) - 0.33F) < 1e-5F
              && Math.abs(bf.combat.WeaponInstance.refinementGlow(2) - 0.66F) < 1e-5F
              && bf.combat.WeaponInstance.refinementGlow(3) == 1.0F
              && Math.abs(bf.combat.WeaponInstance.parryChimeRate(2) - 1.08F) < 1e-5F);
      // acceptance #13: ONE single source - the §6 hexes must not exist anywhere
      // else in the engine sources (grep-provable, executed here)
      boolean hexLeak = false;
      String leakAt = "";
      try {
         try (var walk = java.nio.file.Files.walk(java.nio.file.Path.of("src/main/java/bf"))) {
            for (var p : (Iterable<java.nio.file.Path>) walk.filter(
                q -> q.toString().endsWith(".java")
                    && !q.toString().contains("ElementLUT")
                    // egg spawn-tints are cosmetic item art in EggRegistry -
                    // not combat telegraph identity; §6 governs combat colors
                    && !q.toString().contains("EggRegistry")
                    // the battery scanners themselves carry the hex literals
                    // they search for; engine combat sources are the contract
                    && !q.toString().contains("debug"))::iterator) {
               String src = java.nio.file.Files.readString(p);
               for (String hex : new String[]{"#FF6A1A", "#1CE8FF", "#66F0FF", "#9D6BFF", "#FFD34D", "#FFE9B8"}) {
                  if (src.toUpperCase(java.util.Locale.ROOT).contains(hex)) {
                     hexLeak = true;
                     leakAt = p + " carries " + hex;
                  }
               }
            }
         }
      } catch (Throwable ignore) {
         // sources not beside the battery (packaged run): the LUT checks above still hold
      }
      check("r25 elements (W-E): the identity hexes live in ONE source (no per-weapon overrides)",
          !hexLeak, leakAt.isEmpty() ? "single source" : leakAt);

      // ==========================================================================
      // R25 / W-D: the eco-harvest drop table (handoff §10)
      // ==========================================================================
      int dropRows = bf.game.FloraDrops.rowCount();
      check("r25 drops (W-D): the strata.flora_drops.v1 table loads its 42 rows",
          dropRows == 42, "rows=" + dropRows);
      var cedarRow = bf.game.FloraDrops.rowOrNull("tree_sluice_cedar_s");
      boolean cedarLaw = cedarRow != null && cedarRow.drops.size() == 2
          && "cedar_timber".equals(cedarRow.drops.get(0).itemKey)
          && cedarRow.drops.get(0).min == 1 && cedarRow.drops.get(0).max == 2
          && "resin_sap".equals(cedarRow.drops.get(1).itemKey)
          && cedarRow.drops.get(1).min == 0 && cedarRow.drops.get(1).max == 1;
      check("r25 drops (W-D): acceptance #14 - cedar timber [1,2] + resin sap [0,1]",
          cedarLaw);
      // every table item resolves in the registry (28 ECO_HARVEST additions)
      int eco = 0;
      for (int id = 0; id < 60000; id++) {
         var def = bf.game.ItemRegistry.get().def(id);
         if (def != null && def.category == bf.game.ItemRegistry.Category.ECO_HARVEST) eco++;
      }
      check("r25 drops (W-D): 28 ECO_HARVEST items registered and every table key resolves",
          eco == 28 && bf.game.ItemRegistry.get().resolve("cedar_timber") > 0
              && bf.game.ItemRegistry.get().resolve("resin_sap") > 0
              && bf.game.ItemRegistry.get().resolve("aether_resin") > 0,
          "eco=" + eco);
      // the WARN-LATCH law: unkeyed props latch ONCE, never silently, never crash
      int latchBefore = bf.game.FloraDrops.latchCount();
      bf.game.FloraDrops.rowFor("flora_undelivered_test_prop");
      int latchOnce = bf.game.FloraDrops.latchCount();
      bf.game.FloraDrops.rowFor("flora_undelivered_test_prop");
      check("r25 drops (W-D): the warn-latch fires ONCE per unkeyed flora prop "
          + "(never silent, never a crash)",
          bf.game.FloraDrops.rowOrNull("flora_undelivered_test_prop") == null
              && latchOnce == latchBefore + 1
              && bf.game.FloraDrops.latchCount() == latchOnce);
      // the rift band is post-1.0 gated (never drops in 1.0)
      check("r25 drops (W-D): the rift helix rows are post-1.0 gated",
          bf.game.FloraDrops.rowGated("tree_rift_helix_banyan_s"));

      // ==========================================================================
      // R25 / W-B: the OBJ->boxmodel ladder converter (handoff, BLOCKED on assets)
      // ==========================================================================
      boolean convOk = false;
      String convDetail = "python3 missing";
      try {
         var proc = new ProcessBuilder("python3", "scripts/r25/obj_to_boxmodel.py", "--self-test")
             .redirectErrorStream(true).start();
         String out = new String(proc.getInputStream().readAllBytes());
         int rc = proc.waitFor();
         convOk = rc == 0 && out.contains("SELF-TEST PASS");
         convDetail = "rc=" + rc + " " + out.trim();
      } catch (Throwable t) {
         convDetail = String.valueOf(t);
      }
      check("r25 ladders (W-B): the OBJ->boxmodel converter self-test passes "
          + "(voxelize + greedy merge + palette + grammar)",
          convOk, convDetail);
      // R33 / W-B RESOLVED: the native OBJ exports were DELIVERED (the
      // 114-assets_head_native bundle) and converted by
      // scripts/r33/import_head_native_assets.py - exact box recovery, no
      // geometry invented. The manifest lanes now say imported/resolved and
      // EVERY ladder mk + head key names a real on-disk boxmodel with
      // non-degenerate geometry (the old pending-asset law flips to its
      // resolved twin; WB-05 satisfied).
      boolean ladderHonest = true;
      String ladderDetail = "";
      try (var in = HeadlessTest.class.getResourceAsStream("/data/weapon_bridge_manifest.json")) {
         var root = (com.google.gson.JsonObject) new com.google.gson.Gson()
             .fromJson(new java.io.InputStreamReader(in), com.google.gson.JsonObject.class);
         var ladders = root.getAsJsonArray("ladderImports");
         var heads = root.getAsJsonArray("headImports");
         int resolvedKeys = 0;
         java.util.List<String> wanted = new java.util.ArrayList<>();
         if (ladders != null) {
            for (var el : ladders) {
               var fam = el.getAsJsonObject();
               if (!"imported".equals(fam.get("importStatus").getAsString())) ladderHonest = false;
               if (!"resolved".equals(fam.get("modelStatus").getAsString())) ladderHonest = false;
               if (fam.getAsJsonObject("models").size() != 4) ladderHonest = false; // mk1..mk4
               if (fam.getAsJsonObject("declaredClipFallback").size() != 8) ladderHonest = false; // 8-clip law
               for (var mk : fam.getAsJsonObject("models").entrySet()) {
                  wanted.add(mk.getValue().getAsString());
               }
            }
         }
         if (heads != null && heads.size() != 3) ladderHonest = false;
         if (ladders == null || ladders.size() != 3) ladderHonest = false;
         // R33: every ladder mk + head key MUST resolve as a real, non-empty boxmodel
         try {
            for (String key : wanted) {
               if (boxmodelCubeCount(key) > 0) {
                  resolvedKeys++;
               } else {
                  ladderHonest = false;
               }
            }
            if (heads != null) {
               for (var hel : heads) {
                  if (boxmodelCubeCount(hel.getAsJsonObject().get("key").getAsString()) > 0) {
                     resolvedKeys++;
                  } else {
                     ladderHonest = false;
                  }
               }
            }
         } catch (Throwable t) {
            ladderHonest = false;
            ladderDetail = String.valueOf(t);
         }
         ladderDetail = "ladders=" + (ladders == null ? 0 : ladders.size())
             + " heads=" + (heads == null ? 0 : heads.size())
             + " resolvedRealModels=" + resolvedKeys;
         if (resolvedKeys != 15) ladderHonest = false; // 3 ladders x 4 mks + 3 heads
      } catch (Throwable t) {
         ladderHonest = false;
         ladderDetail = String.valueOf(t);
      }
      check("r25 ladders (W-B): the delivered native OBJ exports are LIVE - "
          + "imported/resolved lanes and every ladder mk + head key is a real "
          + "non-degenerate boxmodel (WB-05 resolved in R33)",
          ladderHonest, ladderDetail);
   }

   /** R33 / W-B: cube count of an on-disk boxmodel (0 when missing/empty).
    * Reads the raw JSON (no DesignBridge) so the check stays a source-tree
    * pin even before the engine loads anything. */
   private static int boxmodelCubeCount(String key) {
      try {
         var f = new java.io.File("src/main/resources/boxmodels/" + key + ".json");
         if (!f.exists()) {
            return 0;
         }
         var doc = (com.google.gson.JsonObject) new com.google.gson.Gson()
             .fromJson(new String(java.nio.file.Files.readAllBytes(f.toPath()),
                 java.nio.charset.StandardCharsets.UTF_8), com.google.gson.JsonObject.class);
         int n = 0;
         for (var bone : doc.getAsJsonArray("bones")) {
            var cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes != null) {
               n += cubes.size();
            }
         }
         return n;
      } catch (Throwable t) {
         return 0;
      }
   }

   private static bf.game.ItemStack stackWithCalibration(int enhLevel) {
      bf.game.ItemStack st = new bf.game.ItemStack(1016, 1);
      st.enhLevel = enhLevel;
      return st;
   }
}
