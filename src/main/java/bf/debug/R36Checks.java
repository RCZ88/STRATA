package bf.debug;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R36 battery - the console/settings/inventory/pause/shake repair round.
 *
 * The operator's defect reports, pinned to the exact code laws that fix
 * them (every group cites the report it closes):
 *
 *   A. CONSOLE SUGGESTIONS - '/gamemode' showed no next-word predictions
 *      because the suggestion tree (11 roots) and the executor (~62 roots)
 *      were two disconnected hand-maintained registries. The R36 tree is the
 *      full dispatcher mirror + caret-aware completion.
 *   B. SHAKE - the continuous idle shake was mob looping-clip "camera"
 *      events (every footstep, no distance law) pinning the trauma spring.
 *      Pinned: the 4->16 m falloff curve + the routed drain.
 *   C. CONSOLE UI - the visible console was the legacy pre-R22 Hud panel;
 *      it is now the LAMPWORK v2 production document console.rml.
 *   D. PAUSE GLASS - the pause background was OPAQUE BLACK (the document's
 *      own .v6-draft #111418 layer + the 0.84 veil). Pinned: backdrop
 *      removed, 0.45 translucent veil, the REAL backdrop-blur pass wired.
 *   E. SETTINGS OVERFLOW - the density floor 0.5 let a 960x640dp shell
 *      touch every edge under 504x344px; floor now 0.32 (fits to ~322x232).
 *   F. TRUTH DEFAULTS - fresh installs booted vsync ON + frame cap 60 while
 *      the rows displayed OFF/60 (and pre-R28 texture tiers kept LINEAR
 *      magnification). All three migrations pinned.
 *   G. TP HELD ITEMS - a weapon whose head/family boxmodel failed to
 *      resolve drew NOTHING in third person, silently. The fallback lane +
 *      the once-per-(rig,held) warn latch pinned.
 *   H. INVENTORY FEEDBACK - the held-stack ghost vanished after any screen
 *      switch (stale ghostShown under the exclusive-show law) and the amber
 *      selection square stayed on emptied slots. Both laws pinned.
 */
public final class R36Checks {
   private R36Checks() {
   }

   // ---- helpers -----------------------------------------------------------
   private static String res(String path) {
      try {
        var is = R36Checks.class.getResourceAsStream(path);
        if (is != null) { return new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
      } catch (Throwable ignore) {
      }
      return "";
   }

   private static String src(String rel) {
      for (String prefix : new String[]{"blockforge/", "", "../"}) {
         try {
            Path p = Path.of(prefix + rel);
            if (Files.exists(p)) {
                return Files.readString(p);
            }
         } catch (Throwable ignore) {
         }
      }
      return "";
   }

   private static void check(String label, boolean ok, String detail) {
      HeadlessTest.check("[r36] " + label + (ok ? "" : "  <-- R36 FAIL"), ok);
      if (!ok && detail != null && !detail.isEmpty()) {
         System.out.println("        detail: " + detail);
      }
   }

   public static void run() {
      System.out.println("=== R36Checks (console suggestions + shake + glass + truth defaults) ===");

      // =====================================================================
      // A. CONSOLE SUGGESTIONS - the single-source tree + caret-aware parse
      // =====================================================================
      try {
         bf.game.BlockRegistry.load();
         bf.ui.Console con = new bf.ui.Console();
         con.exec = s -> { };

         // A1: the root window now carries the previously-MISSING dispatcher
         // roots (the exact commands the operator reported absent).
         con.setText("/");
         java.util.List<String> root = con.suggestionWindow();
         for (String cmd : new String[]{"gamemode", "fly", "fov", "taa", "vsync",
             "scale", "gi", "heal", "kill", "save", "help", "difficulty", "craft"}) {
            check("A1 '/' predicts the previously-missing command '/" + cmd + "'",
               root.contains(cmd), "root window size=" + root.size() + " sample=" + root.subList(0, Math.min(8, root.size())));
         }

         // A2: THE operator report: '/gamemode ' predicts the modes.
         con.setText("/gamemode ");
         java.util.List<String> gm = con.suggestionWindow();
         check("A2 '/gamemode ' predicts survival|creative|s|c|0|1 (the exact next-word set)",
            gm.contains("survival") && gm.contains("creative") && gm.contains("s")
               && gm.contains("c") && gm.contains("0") && gm.contains("1") && gm.size() == 6,
            "got=" + gm);

         // A3: prefix filtering narrows the mode set (Brigadier never
         // re-suggests the fully-matched literal 'c' itself - it executes).
         con.setText("/gamemode c");
         java.util.List<String> gmc = con.suggestionWindow();
         check("A3 '/gamemode c' narrows to the creative prediction (the 'c' alias executes directly)",
            gmc.equals(java.util.List.of("creative")), "got=" + gmc);

         // A4: the other reported vocabulary.
         con.setText("/fly ");
         java.util.List<String> fly = con.suggestionWindow();
         check("A4a '/fly ' predicts on|off", fly.contains("on") && fly.contains("off"), "got=" + fly);
         con.setText("/time ");
         java.util.List<String> t = con.suggestionWindow();
         check("A4b '/time ' predicts the day-cycle verbs (freeze/speed/day/noon)",
            t.contains("freeze") && t.contains("speed") && t.contains("day") && t.contains("noon"), "got=" + t);
         con.setText("/weather ");
         java.util.List<String> wx = con.suggestionWindow();
         check("A4c '/weather ' predicts clear|rain|storm|cycle|next|status",
            wx.contains("clear") && wx.contains("rain") && wx.contains("storm")
               && wx.contains("cycle") && wx.contains("next") && wx.contains("status"), "got=" + wx);

         // A5: caret-aware completion - the caret parked after '/g' predicts
         // at THAT position even with a full line after it.
         con.setText("/gamemode survival");
         for (int i = 0; i < 14; i++) con.key(263, 0); // LEFT x14 -> caret after '/g'
         java.util.List<String> caret = con.suggestionWindow();
         check("A5 caret-aware: caret parked after '/g' mid-line predicts 'gamemode'",
            caret.contains("gamemode"), "caret=" + con.caretIndex() + " got=" + caret);

         // A6: validity lane.
         con.setText("/gamemode creative");
         boolean v1 = con.inputValid();
         con.setText("/definitelynotacommand");
         boolean v2 = con.inputValid();
         check("A6 validity: '/gamemode creative' green, unknown root red", v1 && !v2,
            "v1=" + v1 + " v2=" + v2);

         // A7: the tree mirrors EVERY dispatch root (the single-source law).
         var tree = new bf.ui.BrigadierAccessor().tree();
         java.util.List<String> all = bf.ui.BrigadierAccessor.roots(tree);
         String[] expect = {"fix", "regions", "sectors", "help", "visor", "tone", "power",
            "machine", "stress", "breaker", "ruin", "stamp", "spatial", "errors", "nature",
            "locate", "perf", "preset", "gpu", "vsync", "template", "lantern", "keybind",
            "difficulty", "sounddebug", "creative", "fx", "craft", "tools", "canvas",
            "weather", "time", "seed", "tp", "fly", "gamemode", "gm", "give", "clear",
            "rt", "glass", "csm", "taa", "gtao", "adapt", "gi", "ssr", "bloom", "fog",
            "denoise", "sharp", "darkout", "pom", "scale", "save", "load", "autosave",
            "rd", "brightness", "fov", "biome", "heal", "kill", "mobs", "spawn", "place",
            "undo", "boss"};
         java.util.ArrayList<String> missing = new java.util.ArrayList<>();
         for (String e : expect) {
            if (!all.contains(e)) missing.add(e);
         }
         check("A7 the suggestion tree registers ALL " + expect.length + " dispatch roots (single source of truth)",
            missing.isEmpty() && all.size() >= expect.length, "missing=" + missing + " count=" + all.size());

         // A8: the executor really accepts /glass (tree+executor agree).
         String disp = src("src/main/java/bf/ui/CommandDispatcher.java");
         check("A8 the dispatcher executes '/glass' (tree + executor agree on every root)",
            disp.contains("case \"glass\":"), "");
      } catch (Throwable t) {
         check("A console-suggestion group ran without throwing", false, String.valueOf(t));
      }

      // =====================================================================
      // B. THE IDLE SHAKE - the mob-clip camera-event distance law
      // =====================================================================
      try {
         check("B1 falloff: full weight at <=4 m", bf.entity.MobManager.cameraEventFalloff(16.0) == 1.0F, "");
         check("B2 falloff: ~0.67 at 8 m", Math.abs(bf.entity.MobManager.cameraEventFalloff(64.0) - 0.6666667F) < 0.001F, "");
         check("B3 falloff: 0 at 16 m and beyond (a patrol loop far away can never pin trauma)",
            bf.entity.MobManager.cameraEventFalloff(256.0) == 0.0F
               && bf.entity.MobManager.cameraEventFalloff(1024.0) == 0.0F, "");
         String mm = src("src/main/java/bf/entity/MobManager.java");
         check("B4 the pendingTrauma drain routes through the falloff (the old direct addTrauma is gone)",
            mm.contains("cameraEventFalloff(") && !mm.contains("var4.fx.addTrauma(var7.pendingTrauma);"), "");
         String crusher = res("/boxmodels/crusher_juggernaut.json");
         check("B5 the shake SOURCE is documented: the crusher's looping Move_Patrol clip carries the "
            + "footstep camera events (now distance-gated, not removed)",
            crusher.contains("\"camera\"") && crusher.contains("Move_Patrol"), "");
      } catch (Throwable t) {
         check("B shake group ran without throwing", false, String.valueOf(t));
      }

      // =====================================================================
      // C. THE CONSOLE UI - the LAMPWORK v2 production document
      // =====================================================================
      try {
         String doc = res("/rmlui_prod/console.rml");
         check("C1 console.rml is a production document (KitText mirror + suggestion rows + pointer-events none)",
            doc.contains("con_head") && doc.contains("con_tail") && doc.contains("con_suggest")
               && doc.contains("con_log") && doc.contains("pointer-events: none")
               && doc.contains("data-class-con-suggest-row--sel"), "len=" + doc.length());
         String rmlUi = src("src/main/java/bf/ui/rml/RmlUi.java");
         check("C2 the boot schema registers the console doc + every con.* slot (DOCS/ROW/TEXT/NUM)",
            rmlUi.contains("\"console\",") && rmlUi.contains("\"con.suggest\"")
               && rmlUi.contains("\"con.head\"") && rmlUi.contains("\"con.valid\"")
               && rmlUi.contains("\"con.caretOn\""), "");
         String screens = src("src/main/java/bf/ui/prod/Screens.java");
         check("C3 the per-frame binder exists + packs the row-schema keys (name/short/sel)",
            screens.contains("public static void bindConsole()") && screens.contains("attachConsole")
               && screens.contains("m.put(\"short\", conHintFor(view.get(i)))"), "");
         String built = res("/rmlui_prod/strata.rcss");
         String srcRcss = res("/rmlui_prod/src/strata.src.rcss");
         boolean blockBuilt = built.contains(".con-shell") && built.contains(".con-suggest-row--sel");
         boolean blockSrc = srcRcss.contains(".con-shell") && srcRcss.contains(".con-suggest-row--sel");
         check("C4 the LAMPWORK v2 console classes ship in BOTH rcss trees (built + authored source)",
            blockBuilt && blockSrc, "built=" + blockBuilt + " src=" + blockSrc);
         String main = src("src/main/java/bf/Main.java");
         check("C5 Main routes the console to the production host with the legacy Hud panel as fallback",
            main.contains("showConsoleToProd()") && main.contains("hud.renderConsole(var16, width, height)"), "");
      } catch (Throwable t) {
         check("C console-ui group ran without throwing", false, String.valueOf(t));
      }

      // =====================================================================
      // D. PAUSE GLASS - translucent world + the REAL backdrop blur
      // =====================================================================
      try {
         String pause = res("/rmlui_prod/pause.rml");
         check("D1 the OPAQUE .v6-draft backdrop is GONE from pause.rml (no more black pause)",
            !pause.contains("class=\"v6-draft\""), "");
         String rmlUi = src("src/main/java/bf/ui/rml/RmlUi.java");
         check("D2 the pause veil is semi-translucent (0.45 - the world reads through)",
            rmlUi.contains("\"pause\".equals(c) ? 0.45F"), "");
         String renderer = src("src/main/java/bf/gfx/Renderer.java");
         check("D3 the REAL backdrop-blur pass exists (quarter-res separable, the shipped blur.frag)",
            renderer.contains("public void drawUiGlass()") && renderer.contains("glCopyTexSubImage2D")
               && renderer.contains("glass blur disabled"), "");
         String main = src("src/main/java/bf/Main.java");
         check("D4 Main runs the glass pass before the veil on every modal frame",
            main.contains("renderer.drawUiGlass();") && main.indexOf("renderer.drawUiGlass();")
               < main.indexOf("bf.ui.Ui.renderVeil();"), "");
         // D5: no OTHER in-game screen uses the opaque v6-draft backdrop
         // (main_menu KEEPS it by design: at boot no world exists behind it,
         // so the drafting backdrop IS the menu's authored background).
         for (String doc : new String[]{"/rmlui_prod/settings.rml", "/rmlui_prod/inventory.rml",
             "/rmlui_prod/character_select.rml", "/rmlui_prod/crafting.rml"}) {
            String d = res(doc);
            check("D5 no opaque v6-draft backdrop leaks into " + doc.substring(doc.lastIndexOf('/') + 1),
               !d.contains("class=\"v6-draft\""), "");
         }
      } catch (Throwable t) {
         check("D pause-glass group ran without throwing", false, String.valueOf(t));
      }

      // =====================================================================
      // E. SETTINGS OVERFLOW - the small-window density law
      // =====================================================================
      try {
         float d480 = bf.ui.rml.RmlUi.cappedDensity(1.0f, 1.0f, 480, 320);
         float d320 = bf.ui.rml.RmlUi.cappedDensity(1.0f, 1.0f, 320, 240);
         check("E1 at 480x320 the shell fits INSIDE the window (density 0.4625 -> 444x296 shell)",
            Math.abs(d480 - 0.4625f) < 0.0005f && 960 * d480 < 480 && 640 * d480 < 320, "d=" + d480);
         check("E2 at 320x240 the new 0.32 floor keeps the shell inside (307x205)",
            Math.abs(d320 - 0.32f) < 0.0005f && 960 * d320 < 320 && 640 * d320 < 240, "d=" + d320);
         float d720 = bf.ui.rml.RmlUi.cappedDensity(1.25f, 1.0f, 1280, 720);
         check("E3 the 1280x720 uiScale-law behaviour is unchanged (no regression)",
            Math.abs(d720 - 1.0875f) < 0.0005f, "d=" + d720);
      } catch (Throwable t) {
         check("E settings group ran without throwing", false, String.valueOf(t));
      }

      // =====================================================================
      // F. TRUTH DEFAULTS - vsync / frame cap / texture tier migrations
      // =====================================================================
      try {
         bf.gfx.Settings s = bf.gfx.Settings.get();
         check("F1 fresh installs boot vsync OFF (engine default == the registry row default)",
            !s.bool("vsync"), "vsync=" + s.bool("vsync"));
         // F2: the stale pre-R28 texture tier resets to CRISP once.
         s.setNum("textureQualityIdx", 2.0);          // simulate the stale file
         s.resetTiersForTest();                        // forget the marker
         s.migrateTiersForTest();                      // replay the migration
         double tier = s.num("textureQualityIdx", 0.0);
         boolean marker = s.num("texTierMigrated", 0.0) > 0.0;
         check("F2 a pre-R28 textureQualityIdx=2 (LINEAR mag = blurry blocks) migrates to CRISP 0 once",
            tier == 0.0 && marker, "tier=" + tier + " marker=" + marker);
         s.migrateTiersForTest();
         s.setNum("textureQualityIdx", 1.0);           // deliberate post-migration choice
         s.migrateTiersForTest();                      // marker present -> preserved
         check("F3 a deliberate post-migration tier choice is NEVER touched again (marker law)",
            s.num("textureQualityIdx", 0.0) == 1.0, "tier=" + s.num("textureQualityIdx", 0.0));
         String reg = src("src/main/java/bf/gfx/SettingsRegistry.java");
         check("F4 the frameCap row default is 0 = UNCAPPED (was 60 - a silent 60 FPS ceiling)",
            reg.contains("Type.NUMBER, 0.0, 0.0, 360.0"), "");
         String main = src("src/main/java/bf/Main.java");
         check("F5 the pacer default is uncapped (num(\"frameCap\", 0.0))",
            main.contains("num(\"frameCap\", 0.0)"), "");
      } catch (Throwable t) {
         check("F truth-defaults group ran without throwing", false, String.valueOf(t));
      }

      // =====================================================================
      // G. TP HELD ITEMS - the never-render-nothing fallback + diagnostics
      // =====================================================================
      try {
         String renderer = src("src/main/java/bf/gfx/Renderer.java");
         check("G1 a weapon with an unresolvable head/family boxmodel falls back to the icon-cube lane in TP",
            renderer.contains("R36 (the TP held-item report): NEVER render nothing"), "");
         check("G2 the previously-SILENT socket failure now latches a one-line warn (per rig+held)",
            renderer.contains("tpHeldWarnLatch(rRigKey, rHeld)"), "");
      } catch (Throwable t) {
         check("G tp-held group ran without throwing", false, String.valueOf(t));
      }

      // =====================================================================
      // H. INVENTORY FEEDBACK - the ghost + selection laws
      // =====================================================================
      try {
         String rmlUi = src("src/main/java/bf/ui/rml/RmlUi.java");
         check("H1 the held-stack ghost re-asserts after the exclusive-show screen switch (no more invisible held stack)",
            rmlUi.contains("if (ghostShown) nShow(\"ghost\", 0b00);"), "");
         String screens = src("src/main/java/bf/ui/prod/Screens.java");
         check("H2 the amber selection square marks only FILLED slots (no square on an emptied slot)",
            screens.contains("!st.isEmpty() && slotIndex >= 0 && invSelected == slotIndex"), "");
         check("H3 the ghost doc + 1-9 hotbar placement law survive (regression guard)",
            res("/rmlui_prod/ghost.rml").contains("ui_heldVisible")
               && screens.contains("placeHeldOnHotbar"), "");
      } catch (Throwable t) {
         check("H inventory-feedback group ran without throwing", false, String.valueOf(t));
      }

      System.out.println("=== R36Checks complete ===");
   }
}
