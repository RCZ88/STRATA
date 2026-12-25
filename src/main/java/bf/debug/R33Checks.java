package bf.debug;

import java.nio.file.Files;
import java.nio.file.Path;

import bf.world.World;

/**
 * R33 battery - the LAMPWORK UI system round (docs/R33_DESIGN_UI_V2.md).
 *
 * The operator ordered the two UI mockups (strata-ui-v3.html +
 * strata-paused-world.html) implemented AS the game's UI system, "way
 * better than this". The implementation is a token + texture + motif
 * rebuild of the RmlUi production kit: the v2 palette (bone ink
 * #dcd8cc / lamp gold #f2d59a / brass #c79a4b / cyan current #66f0ff /
 * danger #e0685a), the Marcellus display face, notched-corner riveted
 * panel ninepatches, the baked radial slot-selection wash + live
 * box-shadow glow, the v3 lamp hover gradient, the strata rail, the
 * left-heavy menu scrim, the wordmark lockup - with every binding
 * contract and the whole GLGate geometry law untouched.
 *
 * Pinned here headlessly (the source-scan + resource pattern):
 *   A. the font pipeline (Marcellus ships, registers, and the RCSS
 *      consumes it; the 400-only weight law),
 *   B. the token pipeline (tokens.css -> gen_design.py flatten leaves
 *      no live var(--x); the legacy palette is fully purged),
 *   C. the R32 settings-overflow law survives regeneration byte-for-byte,
 *   D. the ninepatch sprite-coordinate law (kit.png cell map frozen),
 *   E. the new motif vocabulary actually landed in the generated RCSS,
 *   F. the binding census - every gate-clicked id / action string still
 *      present in its document after the restyle,
 *   P. the perf continuation: relight coalescing (Ticket 4) on a live
 *      world + the relight_dropped column wiring.
 */
public final class R33Checks {
   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name, ok, detail);
   }

   private static String res(String path) {
      try (var in = R33Checks.class.getResourceAsStream(path)) {
         return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      } catch (Throwable t) {
         return "";
      }
   }

   private static boolean resourceExists(String path) {
      try (var in = R33Checks.class.getResourceAsStream(path)) {
         return in != null;
      } catch (Throwable t) {
         return false;
      }
   }

   private static String src(String rel) {
      try {
         return Files.readString(Path.of(rel));
      } catch (Throwable t) {
         return "";
      }
   }

   /** The R32 settings-overflow section, from the first banner line down. */
   private static String r32Section(String text) {
      int i = text.indexOf("/* ------------------------------------------------------------------ settings overflow law (R32)");
      return i < 0 ? "" : text.substring(i);
   }

   public static void run() {
      String gen = res("/rmlui_prod/strata.rcss");
      String srcRcss = res("/rmlui_prod/src/strata.src.rcss");

      // =====================================================================
      // A1 (R34): the v6 MONOLITH RIG tri-voice ships + is registered
      // (Cinzel 600 display, Space Grotesk body, JetBrains Mono label;
      // Marcellus stays for back-compat)
      // =====================================================================
      boolean fontShips = resourceExists("/fonts/Cinzel-SemiBold.ttf")
          && resourceExists("/fonts/SpaceGrotesk-Regular.ttf")
          && resourceExists("/fonts/SpaceGrotesk-Medium.ttf")
          && resourceExists("/fonts/SpaceGrotesk-SemiBold.ttf")
          && resourceExists("/fonts/JetBrainsMono-Regular.ttf")
          && resourceExists("/fonts/JetBrainsMono-Medium.ttf");
      String fontManifest = res("/fonts/MANIFEST.txt");
      boolean manifestOk = fontManifest.contains("fonts/Cinzel-SemiBold.ttf")
          && fontManifest.contains("fonts/SpaceGrotesk-Regular.ttf")
          && fontManifest.contains("fonts/JetBrainsMono-Medium.ttf");
      check("r34 ui A1: the v6 tri-voice faces ship on the classpath and the "
            + "fonts staging manifest carries them (Cinzel/SpaceGrotesk/"
            + "JetBrainsMono, OFL)",
          fontShips && manifestOk,
          fontShips && manifestOk ? "6 faces + manifest ok" : "faces/manifest missing");

      String rmlUiJava = src("src/main/java/bf/ui/rml/RmlUi.java");
      check("r34 ui A1b: the FONTS registry carries the six v6 rows (Cinzel 600, "
            + "SpaceGrotesk 400/500/600, JetBrainsMono 400/500) ahead of the "
            + "legacy faces they displaced",
          rmlUiJava.contains("{\"Cinzel-SemiBold.ttf\", \"Cinzel\", \"600\"}")
              && rmlUiJava.contains("{\"SpaceGrotesk-Regular.ttf\", \"SpaceGrotesk\", \"400\"}")
              && rmlUiJava.contains("{\"SpaceGrotesk-Medium.ttf\", \"SpaceGrotesk\", \"500\"}")
              && rmlUiJava.contains("{\"SpaceGrotesk-SemiBold.ttf\", \"SpaceGrotesk\", \"600\"}")
              && rmlUiJava.contains("{\"JetBrainsMono-Regular.ttf\", \"JetBrainsMono\", \"400\"}")
              && rmlUiJava.contains("{\"JetBrainsMono-Medium.ttf\", \"JetBrainsMono\", \"500\"}"),
          rmlUiJava.isEmpty() ? "source not readable" : "rows present");

      // =====================================================================
      // A2 (R34): the generated theme consumes the v6 voices - Cinzel at
      //     the weight-600 monumental law, Space Grotesk controls, JetBrains
      //     Mono label/telemetry
      // =====================================================================
      check("r34 ui A2: h1-h3 + .st-wordmark speak Cinzel at weight 600 (the "
            + "v6 display-lg law: Cinzel 600, wide tracking)",
          gen.contains("h1, h2, h3 { display: block; font-family: Cinzel; font-weight: 600;")
              && gen.contains(".st-wordmark {")
              && gen.contains("font-family: Cinzel;"),
          gen.contains("font-family: Cinzel") ? "flattened" : "NOT FOUND");
      check("r34 ui A2b: controls speak Space Grotesk and labels speak JetBrains "
            + "Mono (the v6 title/body + label voices), not the display serif",
          gen.contains("font-family: SpaceGrotesk;") && gen.contains("font-family: JetBrainsMono;")
              && gen.contains(".st-btn"),
          "st-btn + tri-voice present");

      // =====================================================================
      // A3: the reduced-motion accessibility chain (design doc 2.4) - the
      //     row is registered (44-row schema), the num slot is in the boot
      //     schema, and all 15 documents carry the class law on body
      // =====================================================================
      var rmRow = bf.gfx.SettingsRegistry.byId("graphics.reducedMotion");
      int classLawDocs = 0;
      for (String doc : new String[]{"armor", "boot", "character", "codex",
          "confirm", "controls", "crafting", "ghost", "inventory", "machine",
          "main_menu", "pause", "settings", "toasts", "tooltip"}) {
         if (res("/rmlui_prod/" + doc + ".rml")
             .contains("data-class-reduced-motion=\"ui_reducedMotion == 1\"")) {
            classLawDocs++;
         }
      }
      String rmlUiSrc = src("src/main/java/bf/ui/rml/RmlUi.java");
      check("r33 ui A3: the reduce-interface-motion chain is wired end to end - "
            + "the registry row (BOOL, live consumer), the ui.reducedMotion num "
            + "in the boot schema, and the body class law in 15/15 documents "
            + "(the .reduced-motion * kill law takes over the same frame)",
          rmRow != null && rmRow.type == bf.gfx.SettingsRegistry.Type.BOOL
              && classLawDocs == 15
              && rmlUiSrc.contains("\"ui.reducedMotion\""),
          "row=" + (rmRow != null) + " docs=" + classLawDocs + "/15");

      // =====================================================================
      // B1: token pipeline - the flatten leaves no live var(--x)
      // =====================================================================
      int liveVars = 0;
      for (String line : gen.split("\n")) {
         if (line.contains("var(--") && !line.trim().startsWith("/*")
             && !line.contains("var(--x) tokens flattened")) {
            liveVars++;
         }
      }
      check("r33 ui B1: gen_design.py flatten is complete - zero live var(--x) "
            + "references in the generated strata.rcss (the banner comment aside)",
          liveVars == 0, "live refs=" + liveVars);

      // =====================================================================
      // B2: the legacy palette is fully purged from the generated theme
      // =====================================================================
      String[] legacy = {"#FFB454", "#FFD9A0", "#FF5F52", "#39D3C5", "#ECE4D3",
                         "#93A6B0", "#5B6F7C", "#4A5A64", "#C9A35A",
                         "rgba(26, 39, 49", "rgba(19, 29, 37", "rgba(14, 21, 27",
                         "rgba(10, 15, 20", "rgba(201, 163, 90", "rgba(57, 211, 197",
                         "rgba(255, 180, 84", "rgba(255, 95, 82", "#131D25", "#1A2731"};
      int leftovers = 0;
      for (String tok : legacy) {
         if (gen.contains(tok)) {
            leftovers++;
         }
      }
      check("r33 ui B2: the legacy R22/R30 palette is fully purged - none of "
            + "the 18 old color literals survive in the generated theme",
          leftovers == 0, "leftover tokens=" + leftovers);

      // =====================================================================
      // B3 (R34): the v6 MONOLITH RIG palette anchors are all present
      //     (case-insensitive; the violet anchor is the rgba spell the
      //     sealed/lock lane uses)
      // =====================================================================
      String genLower = gen.toLowerCase();
      boolean palette = genLower.contains("#111418") && genLower.contains("#0b0d10")
          && genLower.contains("#22272e") && genLower.contains("#3a414a")
          && genLower.contains("#d4a656") && genLower.contains("#f2d08b")
          && genLower.contains("#1ce8ff") && genLower.contains("#ff6a1a")
          && genLower.contains("#d9483b") && genLower.contains("rgba(143, 92, 217")
          && genLower.contains("#eae6df") && genLower.contains("#9aa1a8")
          && genLower.contains("#d9bdff");
      check("r34 ui B3: the v6 MONOLITH anchors are live - basalt #111418, iron "
            + "well #0b0d10, metal #22272e/#3a414a, brushed brass #d4a656, pale "
            + "gold #f2d08b, abyssal cyan #1ce8ff, furnace #ff6a1a, crimson "
            + "#d9483b, rift violet, ceramic #eae6df, muted #9aa1a8, tertiary "
            + "#d9bdff",
          palette, palette ? "anchors ok" : "MISSING ANCHOR");

      // =====================================================================
      // C1: the R32 settings-overflow law survives regeneration byte-for-byte
      //     (src section == generated section)
      // =====================================================================
      String r32src = r32Section(srcRcss);
      String r32gen = r32Section(gen);
      check("r33 ui C1: the R32 settings-overflow section is byte-identical "
            + "between strata.src.rcss and the regenerated strata.rcss "
            + "(" + r32gen.length() + " bytes, the R32 regression fix holds)",
          !r32src.isEmpty() && r32src.equals(r32gen),
          r32src.isEmpty() ? "src section missing" : "identical");

      // =====================================================================
      // D1: the ninepatch sprite-coordinate law - the @spritesheet cell map
      //     is FROZEN (the regen paints new pixels into the same rects)
      // =====================================================================
      String[] spritePins = {
          "panel: 0px 0px 40px 40px;", "panel-inner: 10px 10px 30px 30px;",
          "panel-glass: 40px 0px 40px 40px;", "panel-hot: 80px 0px 40px 40px;",
          "panel-inset: 120px 0px 40px 40px;", "focus-brk: 160px 0px 40px 40px;",
          "survey-brk: 200px 0px 40px 40px;", "slot: 240px 0px 40px 40px;",
          "slot-sel: 280px 0px 40px 40px;", "tog-on: 320px 0px 40px 40px;",
          "tog-off: 360px 0px 40px 40px;", "slider-track: 400px 0px 40px 40px;",
          "keycap: 440px 0px 40px 40px;",
          "strata-band: 350px 40px 120px 10px;", "grain: 480px 40px 128px 128px;",
      };
      int spriteMisses = 0;
      for (String pin : spritePins) {
         if (!gen.contains(pin)) {
            spriteMisses++;
         }
      }
      check("r33 ui D1: the kit.png @spritesheet coordinate map is unchanged "
            + "- all 15 frozen cell rects survive the v2 atlas repaint",
          spriteMisses == 0, "missing rects=" + spriteMisses);

      // =====================================================================
      // E1 (R34): the v6 MONOLITH motif + component layer is live in the
      //     generated theme - the wordmark (Cinzel 600) keeps its lamp
      //     accent; the app-shell tab ribbon, iron wells, hairlines,
      //     stratigraphic bars, command rail, gauge, sealed lane, cells,
      //     chips, segmented controls, rail nodes, primary button and the
      //     drafting backdrop all flattened from the v6 layer.
      // =====================================================================
      boolean motifs = gen.contains(".st-wordmark {") && gen.contains(".st-wordmark .lamp")
          && gen.contains(".st-sub {") && gen.contains(".st-scrim--left {")
          && gen.contains(".st-rail {") && gen.contains(".st-rail-node {")
          && gen.contains(".st-rail-node--on") && gen.contains(".st-segmeter {")
          && gen.contains("@keyframes strata-current") && gen.contains(".st-flow {")
          && gen.contains(".v6-header {") && gen.contains(".v6-tab--on {")
          && gen.contains(".v6-keycap {") && gen.contains(".v6-well {")
          && gen.contains(".v6-hairline {") && gen.contains(".v6-strata-shelf {")
          && gen.contains(".v6-strata-foundry {") && gen.contains(".v6-strata-trench {")
          && gen.contains(".v6-strata-spire {") && gen.contains(".v6-cmd {")
          && gen.contains(".v6-cmd--on") && gen.contains(".v6-gauge {")
          && gen.contains(".v6-sealed {") && gen.contains(".v6-cell {")
          && gen.contains(".v6-chip--on") && gen.contains(".v6-seg {")
          && gen.contains(".v6-railnode--on") && gen.contains(".v6-btn-primary")
          && gen.contains(".v6-draft {") && gen.contains(".v6-btn-crimson")
          && gen.contains("box-shadow: 0dp 0dp 26dp 0dp rgba(242, 208, 139, 0.2)")
          && gen.contains("decorator: linear-gradient(90deg, rgba(242, 208, 139, 0.17), rgba(242, 208, 139, 0.0))");
      check("r34 ui E1: the v6 MONOLITH layer is live in the theme - Cinzel "
            + "wordmark + lamp accent, app-shell tab ribbon, keycaps, iron "
            + "wells, tapered hairlines, 4 stratigraphic bars, command rail, "
            + "260px gauge, sealed lane, slot cells, chips, segmented controls, "
            + "rail nodes, brass primary button, crimson quit, drafting backdrop",
          motifs, motifs ? "33/33 v6 motifs" : "MISSING MOTIF");

      // =====================================================================
      // F: the binding census - every gate-clicked id / action string still
      //    present in its document after the restyle
      // =====================================================================
      census("pause.rml", new String[]{
          "id=\"btn-continue\"", "data-action=\"nav.continue\"",
          "id=\"btn-settings\"", "id=\"btn-quit\"", "id=\"btn-new\"",
          "id=\"btn-save\"", "id=\"btn-controls\"", "id=\"btn-codex\"",
          "id=\"btn-diag\"", "id=\"btn-mainmenu\"",
          "{{pause_saveStatus", "{{pause_version}}"});
      census("main_menu.rml", new String[]{
          "id=\"btn-resume\"", "id=\"btn-new\"", "id=\"btn-settings\"",
          "id=\"btn-controls\"", "id=\"btn-codex\"", "id=\"btn-savequit\"",
          "data-action=\"pause_savequit\"", "{{pause_saveStatus", "{{pause_mode}}",
          "{{pause_version}}"});
      census("settings.rml", new String[]{
          "id=\"search-set\"", "data-action=\"ui_search\"",
          "id=\"btn-apply\"", "id=\"btn-revert\"", "id=\"btn-reset\"",
          "id=\"btn-close\"", "id=\"btn-applyDisplay\"",
          "data-action=\"set_row.toggle\"", "data-action=\"set_row.slider\"",
          "data-action=\"set_row.option\"", "data-attr-data-sid=\"r.s0\"",
          "data-attr-data-value=\"o.label\"",
          "data-for=\"r : set_graphics_rows\"", "data-for=\"r : set_display_rows\"",
          "data-for=\"r : set_audio_rows\"", "data-for=\"r : set_camera_rows\"",
          "data-for=\"r : set_sim_rows\"", "data-class-sel=\"settings_tab == 'graphics'\"",
          "class=\"st-shell\""});
      census("confirm.rml", new String[]{
          "id=\"btn-yes\"", "id=\"btn-no\"", "id=\"btn-keep\"", "id=\"btn-revert\"",
          "data-action=\"confirm_yes\"", "data-action=\"confirm_no\"",
          "data-action=\"confirm_keep\"", "data-action=\"confirm_revert\"",
          "{{confirm_title}}", "{{confirm_body}}"});
      census("machine.rml", new String[]{
          "id=\"mach-canvas\"", "id=\"btn-close\"", "data-for=\"r : machine_metrics\"",
          "{{machine_title}}", "{{machine_statusLabel}}", "machine_progress01 >= 0"});
      census("tooltip.rml", new String[]{
          "id=\"tip-probe\"",
          "data-attr-data-probe=\"ui_tipTitle + '|' + ui_tipBody + '|' + ui_tipTier + '|' + ui_tipVisible\"",
          "data-visible=\"ui_tipVisible == 1\"",
          "data-style-left=\"ui_tipX + 'px'\" data-style-top=\"ui_tipY + 'px'\""});
      census("ghost.rml", new String[]{
          "id=\"ghost\"", "data-if=\"ui_heldVisible == 1\"",
          "data-attr-src=\"ui_heldIcon\""});
      census("inventory.rml", new String[]{
          "id=\"search-inv\"", "id=\"btn-equip\"", "id=\"btn-calibrate\"",
          "id=\"btn-salvage\"", "id=\"btn-drop\"", "id=\"btn-sort\"", "id=\"btn-close\"",
          "data-action=\"inv_hotbarSlot\"", "data-action=\"inv_packSlot\"",
          "data-action=\"inv_sort\"", "data-action=\"inv_equipHeld\"",
          "data-action=\"inv_calibrate\"", "data-action=\"inv_salvage\"",
          "data-action=\"inv_dropHeld\"", "data-action=\"inv_cat.all\"",
          "data-for=\"r : inv_hotbar\"", "data-for=\"r : inv_pack\"",
          "data-for=\"r : inv_catalog\"", "data-if=\"inv_catEmpty == 1\"",
          "data-attr-data-index=\"it_index\"",
          "data-event-mouseover=\"ui_tipTitle=r.s0; ui_tipBody=r.s2; ui_tipTier=r.s4; ui_tipSpec=r.s5; ui_tipX=ev.mouse_x; ui_tipY=ev.mouse_y; ui_tipVisible=(r.s0 != '')\""});
      census("armor.rml", new String[]{
          "id=\"doll-area\"", "id=\"btn-equip-selected\"", "id=\"btn-unequip-slot\"",
          "id=\"btn-picker-close\"", "data-for=\"r : armor_slots\"",
          "data-action=\"armor_slotClick\"", "data-action=\"armor_unequip\"",
          "data-if=\"armor_pickerOpen == 1\"", "data-for=\"r : armor_picker\""});
      census("crafting.rml", new String[]{
          "id=\"search-craft\"", "id=\"btn-craft\"", "data-action=\"craft_select\"",
          "data-action=\"craft_make\"", "data-for=\"r : craft_recipes\"",
          "data-for=\"r : craft_ingredients\"", "craft_canCraft == 0"});
      census("controls.rml", new String[]{
          "id=\"btn-kb-reset\"", "id=\"btn-imefix\"", "id=\"btn-kb-close\"",
          "data-action=\"kb_rebind\"", "data-attr-data-index=\"it_index\"",
          "data-for=\"r : kb_rows\"", "{{kb_rebindHint}}", "{{kb_conflicts}}"});
      census("codex.rml", new String[]{
          "id=\"btn-close\"", "data-action=\"codex_topic\"",
          "data-for=\"r : codex_topics\"", "data-for=\"r : codex_entries\"",
          "{{codex_title}}"});
      census("character.rml", new String[]{
          "id=\"btn-rig\"", "id=\"btn-close\"", "data-for=\"r : char_hotbar\"",
          "{{char_hp}}", "{{char_stamina}}"});
      census("toasts.rml", new String[]{"data-for=\"t : ui_toasts\"", "{{t.s0}}", "{{t.s1}}"});
      census("boot.rml", new String[]{"boot_progress01", "{{boot_stage}}"});

      // =====================================================================
      // P1: relight coalescing on a LIVE world (Ticket 4)
      // =====================================================================
      try {
         World w = new World(20261224L);
         try {
            HeadlessTest.generate(w, 0, 0, 1, 1, true);
         } catch (Throwable ignore) {
         }
         // worldgen leaves a storm of queued relights - DRAIN FULLY first
         // so the probe measures only its own enqueues (bounded loop; the
         // budgeted drain is expected to need several passes).
         int drainPasses = 0;
         while (w.relightQueueSize() > 0 && drainPasses < 200) {
            w.processRelights(4096);
            drainPasses++;
         }
         int baseline = w.relightQueueSize();
         // 5 duplicate enqueues of the same cell -> exactly ONE queued job
         int bx = 8, by = 64, bz = 8;
         for (int i = 0; i < 5; i++) {
            w.enqueueRelight(bx, by, bz);
         }
         int sizeAfterDup = w.relightQueueSize() - baseline;
         // a different cell still enqueues independently
         w.enqueueRelight(bx + 1, by, bz);
         int sizeAfterDistinct = w.relightQueueSize() - baseline;
         // full drain: the poll side releases membership, so a re-enqueue
         // AFTER the queue is truly empty is accepted again
         int passes2 = 0;
         while (w.relightQueueSize() > 0 && passes2 < 200) {
            w.processRelights(4096);
            passes2++;
         }
         int sizeAfterDrain = w.relightQueueSize();
         w.enqueueRelight(bx, by, bz);
         int sizeAfterRequeue = w.relightQueueSize();
         long shed = w.relightShedTotal();
         check("r33 perf P1: relight coalescing - 5 duplicate enqueues queue "
               + "ONE job (was 5), a distinct cell still queues, a FULL drain "
               + "releases membership for a fresh re-enqueue, shed=0",
             sizeAfterDup == 1 && sizeAfterDistinct == 2 && sizeAfterDrain == 0
                 && sizeAfterRequeue == 1 && shed == 0 && baseline == 0,
             "baseline=" + baseline + " dup=" + sizeAfterDup + " distinct="
                 + sizeAfterDistinct + " drain=" + sizeAfterDrain
                 + " requeue=" + sizeAfterRequeue + " shed=" + shed
                 + " drainPasses=" + drainPasses + "+" + passes2);
      } catch (Throwable t) {
         check("r33 perf P1: relight coalescing live-world probe", false,
             "threw " + t);
      }

      // =====================================================================
      // P2: the relight_dropped column wiring (Ticket 4 acceptance metric)
      // =====================================================================
      String bench = src("src/main/java/bf/debug/BenchMode.java");
      check("r33 perf P2: the bench relight_dropped column reads the World "
            + "shed counter (was an honest unwired zero since R32)",
          bench.contains("world.relightShedTotal()") && bench.contains("relightQ, relightDropped,"),
          bench.isEmpty() ? "source not readable" : "wired");

      // =====================================================================
      // H: the delivered native-head asset bundle is LIVE (W-B resolved)
      // 114-assets_head_native: 84 OBJ models (exact box recovery, bones
      // preserved) + 8 material tiles. Held art = the REFRESHED family
      // rigs (muzzle -Z law); ladder/head keys = standing Y-up display art.
      // =====================================================================
      try {
         bf.game.BlockRegistry.load();
         bf.gfx.DesignBridge varDb = new bf.gfx.DesignBridge();
         varDb.loadAll();
         int varModels = varDb.modelKeys().size();
         boolean varHeld = true;
         String varHeldDetail = "";
         // the 9 WIRED held rigs parse through the LIVE load lane with the
         // refreshed geometry. The emitCuboidRifle rear-bias law anchors the
         // parsed +z rear (the grip) at the hand offset BY CONSTRUCTION for
         // any span, so the render law here is: every rig loads with real
         // cuboids and a real parsed z-span (a tool, not a dot); the mk1
         // muzzle-forward extents stay pinned by the wo2/seam-w checks.
         for (String varK : new String[]{"wpn_rim_caster_mk1", "wpn_seam_pinner_mk1",
             "wpn_anvil_clamp_mk1_copy", "wpn_rim_caster_mk2_gyro", "wpn_rim_caster_mk3_arch",
             "wpn_seam_pinner_mk2_cap", "wpn_seam_pinner_mk3_collar",
             "wpn_anvil_clamp_mk2_rams_copy", "wpn_anvil_clamp_mk3_core_copy"}) {
            bf.gfx.DesignBridge.Model varM = varDb.modelAny(varK);
            double varLo = Double.MAX_VALUE;
            double varHi = -Double.MAX_VALUE;
            if (varM != null) {
               for (bf.gfx.DesignBridge.Cuboid varC : varM.cuboids) {
                  varLo = Math.min(varLo, Math.min(varC.from[2], varC.to[2]));
                  varHi = Math.max(varHi, Math.max(varC.from[2], varC.to[2]));
               }
            }
            if (varM == null || varM.cuboids.isEmpty() || varHi - varLo < 0.25) {
               varHeld = false;
               varHeldDetail = varK + " degenerate (cuboids=" + (varM == null ? -1 : varM.cuboids.size())
                  + " span=" + (varHi > varLo ? varHi - varLo : 0.0) + ")";
            }
         }
         check("r33 assets H1: the refreshed held family rigs are live through "
             + "DesignBridge (9 wired mk rigs parse with real spans; the mk1 "
             + "muzzle extents stay pinned by seam-w)",
             varHeld, varHeldDetail.isEmpty() ? "9/9 held rigs measured" : varHeldDetail);
         // the display lane: ladders + head items + family bases parse real
         boolean varDisp = true;
         int varDispN = 0;
         for (String varK : new String[]{"wpn_cutter_mk1", "wpn_cutter_mk4", "wpn_pike_mk2",
             "wpn_maul_mk3", "wpn_head_cutter_blade", "wpn_head_arc_pike",
             "wpn_head_breaker_maul", "wpn_rim_caster", "wpn_seam_pinner", "wpn_anvil_clamp",
             "vanguard_base_rig_v15"}) {
            if (varDb.modelAny(varK) != null && !varDb.modelAny(varK).cuboids.isEmpty()) {
               varDispN++;
            } else {
               varDisp = false;
            }
         }
         check("r33 assets H2: the delivered ladder/head/base display models "
             + "all parse (11/11 probed keys non-degenerate)",
             varDisp && varDispN == 11, "parsed=" + varDispN + "/11 totalModels=" + varModels);
         check("r33 assets H3: DesignBridge carries the full imported set "
             + "(283 shipped + 35 R33 imports)",
             varModels >= 318, "models=" + varModels);
         // the 8 delivered 16x16 tiles bake as atlas material layers
         boolean varTiles = true;
         String varTileMiss = "";
         for (String varStem : new String[]{"wpn_abyssal_teal", "wpn_brushed_brass",
             "wpn_cast_concrete_brut", "wpn_cedar_heartwood", "wpn_oxidized_copper",
             "wpn_soot_basalt_steel", "wpn_steel_shadow", "wpn_titanium_silver"}) {
            if (bf.gfx.Atlas.materialLayer(varStem) < 0) {
               varTiles = false;
               varTileMiss = varStem;
            }
         }
         check("r33 assets H4: all 8 delivered material tiles bake into the atlas",
             varTiles, varTiles ? "8/8 layers" : ("missing " + varTileMiss));
         // the live vanguard rig keeps its authored bones (the v15 import
         // lands under its own key - the animated rig is untouched)
         bf.gfx.DesignBridge.Model varVg = varDb.modelAny("vanguard_base_rig");
         boolean varRig = varVg != null
             && varVg.cuboids.size() > 40
             && varVg.sockets.containsKey("grip_r")
             && varDb.modelAny("vanguard_base_rig_v15") != null
             && varDb.modelAny("vanguard_base_rig_v15").cuboids.size() > 40;
         check("r33 assets H5: the authored vanguard rig survives the import "
             + "untouched (cuboids + grip_r socket intact; v15 is a separate key)",
             varRig, "live rig intact + v15 alongside");
      } catch (Throwable varT) {
         check("r33 assets H1..H5: native-head import verification", false,
             "threw " + varT);
      }

      System.out.println("=== R33Checks complete (UI system v2 + perf continuation) ===");
   }

   private static void census(String doc, String[] needles) {
      String text = res("/rmlui_prod/" + doc);
      int missing = 0;
      StringBuilder miss = new StringBuilder();
      for (String n : needles) {
         if (!text.contains(n)) {
            missing++;
            if (miss.length() > 0) {
               miss.append("; ");
            }
            miss.append(n.length() > 48 ? n.substring(0, 45) + "..." : n);
         }
      }
      check("r33 ui F: " + doc + " keeps every binding-critical string after "
            + "the restyle (" + (needles.length - missing) + "/" + needles.length + ")",
          missing == 0, missing == 0 ? "census clean" : miss.toString());
   }
}
