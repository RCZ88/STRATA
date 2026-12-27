package bf.debug;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R37 battery - the operator's live defect ledger (2026-12-26):
 *
 *   A. CONSOLE VISIBILITY - "'/' shortcut shows NOTHING": the production
 *      RmlUi host bailed on render() with an EMPTY screen stack (gameplay),
 *      and Main only called Ui.render() while a modal was active - the
 *      console opened, accepted blind typing and executed commands but
 *      never painted. Plus: the 250 ms post-open char swallow ate fast
 *      typists' 2nd/3rd keystroke, and a click while the console was open
 *      re-captured the cursor and then ATTACKED.
 *   B. GRASS SWAY - "some of the grass textures are GLITCHING AGAIN":
 *      every SINGLE-CELL plant cube (tall_grass, fern, seagrass, flowers,
 *      wheat, kelp, mushrooms) swayed with a PER-VERTEX phase - the cube's
 *      24 corners each followed their own curve, so every plant deformed
 *      and tore open see-through slits along its own edges. Two-band law:
 *      leaf canopies keep the continuous per-vertex phase; plants sway as
 *      ONE rigid body (phase baked per block into the AO marker); torches
 *      never sway; cross tufts pin at the ground.
 *   C. IMPORT-PROOF USER STATE - "settings change every time I import your
 *      project": the ZIP ships settings.json/controls.json/gpu_prefs.json
 *      at the install root, so every update unzip OVERWROTE the operator's
 *      tuned state. The game now WRITES user_settings.json /
 *      user_controls.json / user_gpu_prefs.json (names no ZIP carries);
 *      the shipped files remain read-only fallbacks for pre-R37 installs.
 *   D. SHAKE - "the SHAKING PROBLEM is still there": mob boxmodel clips
 *      author "camera" trauma events on LOOPING patrol/chase clips (one
 *      per footstep, strength ~0.3) - the R36 distance falloff kept FULL
 *      weight inside 4 m, exactly melee range. Camera trauma is now a
 *      ONE-SHOT impact channel: looping clips never queue it.
 *   E. WETNESS - "the wet system makes everything transparent like
 *      spectator mode": (1) the CPU tie-law puddled EVERY flat column at
 *      full depth, (2) the shader's fake Fresnel gave 55% SKY at nadir -
 *      every wet up-facing surface replaced itself with sky. R37 law:
 *      strict basins pool; impermeable ties sheet at half depth; natural
 *      ground infiltrates; the mirror is the REAL water Fresnel term.
 *      (Pinned live by the updated R33CChecks W2/W4 + the research doc.)
 *   F. WAVES - "the wave is non-existent and not realistic": the shipped
 *      settings.json carried waterWaves=false and was re-shipped with
 *      every import (one-time migration to the registry default TRUE
 *      now), and the 8-wave spectrum spread directions around the FULL
 *      circle - opposing waves cancelled into confused mush with no
 *      coherent swell. The R37 spectrum rides a seeded wind cone.
 */
public final class R37Checks {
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

   public static void run() {
      System.out.println("\n=== R37Checks (live defect ledger) ===");

      // =========================================================================
      // A. CONSOLE VISIBILITY
      // =========================================================================
      String rmlUi = src("src/main/java/bf/ui/rml/RmlUi.java");
      String main = src("src/main/java/bf/Main.java");
      String input = src("src/main/java/bf/game/InputController.java");
      check("r37 a1 console: the RmlUi host renders with an EMPTY screen stack "
          + "while the console overlay is shown (was: '/' typed blind in gameplay)",
          rmlUi.contains("if (!booted || (stack.isEmpty() && !consoleShown)) return;"),
          "");
      check("r37 a2 console: Main drives the prod host render when the console "
          + "is open over gameplay, and never renders the host twice in a frame",
          main.contains("} else if (!bf.ui.Ui.active()) {")
              && main.contains("bf.ui.Ui.render();"),
          "");
      check("r37 a3 console: the post-open char swallow window is 50 ms (was "
          + "250 ms - it ate the 2nd/3rd keystroke of fast typists)",
          input.contains("this.state.uiOpenedAt < 0.05"),
          "");
      check("r37 a4 console: mouse clicks are dead while the console owns the "
          + "keyboard (was: a click re-captured the cursor mid-type and the next "
          + "click ATTACKED)",
          input.contains("if (this.console.open) {\n               return;\n            }"),
          "");

      // =========================================================================
      // B. GRASS SWAY (the two-band law)
      // =========================================================================
      String mesher = src("src/main/java/bf/world/Mesher.java");
      String chunkVert = res("/shaders/chunk.vert");
      String prepassVert = res("/shaders/prepass.vert");
      String shadowVert = res("/shaders/shadow.vert");
      check("r37 b1 sway: single-cell plants take the RIGID band (per-block hash "
          + "baked into the AO marker, all corners share the phase)",
          mesher.contains("var28 = 2.5F + hash(var2 * 17 + var3 * 3, var4 * 29 + var3) * 0.5F;"),
          "");
      check("r37 b2 sway: fixtures (torch, wall_sconce) never sway",
          mesher.contains("r37Fixture") && mesher.contains("\"torch\""),
          "");
      check("r37 b3 sway: cross tufts pin at the ground (base AO 1.0, top sways)",
          mesher.contains("float r37ao = var25[var28 * 3 + 1] >= var15 ? r37Marker : 1.0F;"),
          "");
      check("r37 b4 sway: all three sway shaders carry the SAME two-band law "
          + "(leaf band < 2.5 per-vertex, rigid band >= 2.5 phase from the marker)",
          chunkVert.contains("if (aAO >= 2.5)")
              && chunkVert.contains("aAO * 17.31")
              && prepassVert.contains("if (aAO >= 2.5)")
              && prepassVert.contains("aAO * 17.31")
              && shadowVert.contains("if (aAO >= 2.5)")
              && shadowVert.contains("aAO * 17.31"),
          "");

      // B5-B7: live mesh pins - the markers actually land in the vertex data.
      // The fixture sits at y=150, far above any generated terrain/tree (the
      // first attempt at y=100 collided with a natural canopy vertex in the
      // opaque buffer and the probe read the wrong block).
      try {
         bf.world.World w = new bf.world.World(37L);
         HeadlessTest.generate(w, 0, 0, 1, 1, true);
         // a grass field cell, a leaf cell, a torch cell, on open ground
         w.setBlock(4, 150, 4, 40, false);    // tall_grass (non-solid cutout plant)
         w.setBlock(6, 150, 6, 7, false);     // leaves (solid canopy)
         w.setBlock(8, 150, 8, 103, false);   // torch (fixture)
         bf.world.Chunk c = w.chunk(0, 0);
         c.markDirty();
         bf.world.Mesher.Buf[] bufs = bf.world.Mesher.buildBlock(w, c);
         // tall_grass meshes as a CROSS tuft: the TOP pair (y = block+1)
         // carries the rigid-band marker; the base pair is PINNED at 1.0
         // (the R37 ground-pin law itself).
         float grassTopAo = markerOf(bufs, 4, 151, 4, 0.3F);
         float grassBaseAo = markerOf(bufs, 4, 150, 4, 0.05F);
         float leafAo = markerOf(bufs, 6, 150, 6);
         float torchAo = markerOf(bufs, 8, 150, 8);
         check("r37 b5 sway: the tall_grass CROSS tuft sways rigid on top "
             + String.format(java.util.Locale.ROOT, "(top %.3f in [2.5, 3.0])", grassTopAo)
             + " and is PINNED at the ground (base " + grassBaseAo + " = 1.0)",
             grassTopAo >= 2.5F && grassTopAo <= 3.0F && grassBaseAo == 1.0F, "");
         check("r37 b6 sway: leaves keep the continuous canopy marker (2.0)",
             leafAo == 2.0F, "");
         check("r37 b7 sway: the torch is rigid (real AO, no sway band)",
             torchAo < 1.5F, "");
         // determinism of the per-block hash
         w.setBlock(10, 150, 10, 40, false);
         c.markDirty();
         bf.world.Mesher.Buf[] bufs2 = bf.world.Mesher.buildBlock(w, c);
         float g1 = markerOf(bufs, 4, 151, 4, 0.3F);
         float g2 = markerOf(bufs2, 4, 151, 4, 0.3F);
         check("r37 b8 sway: the rigid-band hash is deterministic per block cell",
             g1 == g2, "g1=" + g1 + " g2=" + g2);
      } catch (Throwable t) {
         check("r37 b5-b8 sway: live mesh probe threw: " + t, false, "");
      }

      // =========================================================================
      // C. IMPORT-PROOF USER STATE
      // =========================================================================
      String settings = src("src/main/java/bf/gfx/Settings.java");
      String keybinds = src("src/main/java/bf/game/Keybinds.java");
      String gpuPrefs = src("src/main/java/bf/gfx/GpuPrefs.java");
      check("r37 c1 settings: the game WRITES user_settings.json (the import-proof "
          + "live file) and reads it with priority over the shipped settings.json",
          settings.contains("USER_FILE = Path.of(\"user_settings.json\")")
              && settings.contains("Path src = Files.exists(USER_FILE) ? USER_FILE : FILE;")
              && settings.contains("Files.move(var9, USER_FILE,"),
          "");
      check("r37 c2 binds: keybinds load user_controls.json -> controls.json -> "
          + "keybinds.json and SAVE writes the user file",
          keybinds.contains("FILE = Path.of(\"user_controls.json\")")
              && keybinds.contains("LIVE_LEGACY_FILE = Path.of(\"controls.json\")"),
          "");
      check("r37 c3 gpu: the GPU preference round-trips through "
          + "user_gpu_prefs.json with the shipped file as fallback",
          gpuPrefs.contains("USER_FILE = Path.of(\"user_gpu_prefs.json\")")
              && gpuPrefs.contains("Files.writeString(USER_FILE,"),
          "");
      check("r37 c4 release: the R37 project ZIP stops shipping the root "
          + "settings/controls/gpu files (an update unzip can no longer "
          + "clobber live player state)",
          releaseExcludesUserState(),
          "");

      // =========================================================================
      // D. SHAKE (looping clips never queue camera trauma)
      // =========================================================================
      String boxmodel = src("src/main/java/bf/entity/BoxmodelMob.java");
      check("r37 d1 shake: camera trauma is a ONE-SHOT channel - looping clips "
          + "(patrol/chase footsteps) never forward it",
          boxmodel.contains("} else if (\"camera\".equals(e.type)) {")
              && boxmodel.contains("if (!clip.loop) {\n               float strength"),
          "");
      try {
         bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
         db.loadAll();
         bf.gfx.DesignBridge.Model crusher = db.model("crusher_juggernaut");
         bf.gfx.DesignBridge.Model boss = db.model("valkor_boss");
         boolean patrolLoop = crusher != null && crusher.clips.containsKey("Move_Patrol")
             && crusher.clips.get("Move_Patrol").loop;
         boolean patrolCam = crusher != null && crusher.clips.get("Move_Patrol").events.stream()
             .anyMatch(e -> "camera".equals(e.type));
         boolean slamOneshot = boss != null && boss.clips.containsKey("gantry_slam_active")
             && !boss.clips.get("gantry_slam_active").loop;
         check("r37 d2 shake: the corpus law holds - crusher Move_Patrol is a LOOP "
             + "with camera events (dead by d1) and the boss slam is a ONE-SHOT "
             + "(its impact stays)",
             patrolLoop && patrolCam && slamOneshot, "");
      } catch (Throwable t) {
         check("r37 d2 shake: corpus probe threw: " + t, false, "");
      }

      // =========================================================================
      // E. WETNESS (source pins; the live laws are pinned by R33CChecks W2/W4)
      // =========================================================================
      String chunkFrag = res("/shaders/chunk.frag");
      check("r37 e1 wet: the puddle mirror uses the REAL water Fresnel term "
          + "(F0 0.06, exponent 5 - 6% at nadir, up to 85% at grazing; was a "
          + "55%-sky-at-nadir fake that turned the world into the sky)",
          chunkFrag.contains("float fres = 0.06 + 0.94 * pow(1.0 - max(dot(ripN, V), 0.0), 5.0);"),
          "");
      check("r37 e2 wet: the research doc ships with the build (the operator's "
          + "'research it properly BEFORE implementing' directive)",
          Files.exists(Path.of("docs/R37_WETNESS_RESEARCH.md"))
              || Files.exists(Path.of("blockforge/docs/R37_WETNESS_RESEARCH.md")),
          "");
      check("r37 e3 wet: darkening saturates sublinearly and the sheen keeps a "
          + "per-material floor (no more mirror-world)",
          chunkFrag.contains("float wk = 1.0 - pow(1.0 - clamp(wetness, 0.0, 1.0), 2.2);")
              && chunkFrag.contains("max(0.09, roughness * 0.25)"),
          "");

      // =========================================================================
      // F. WAVES
      // =========================================================================
      check("r37 f1 waves: the one-time wave-ON migration exists (the pre-R37 "
          + "shipped settings.json carried waterWaves=false into every import)",
          settings.contains("wavesMigrated")
              && settings.contains("this.flags.put(\"waterWaves\", Boolean.TRUE);"),
          "");
      // f2: the migration flips a stale pre-R37 file ON once, and a deliberate
      // post-migration OFF choice persists (replayed through the test hooks;
      // the flags map is package-private in bf.gfx, so the reset goes through
      // the same reflection the R36 F-group uses for private state).
      try {
         bf.gfx.Settings s = bf.gfx.Settings.get();
         boolean wasWaves = s.bool("waterWaves", false);
         java.lang.reflect.Field flagsMap = bf.gfx.Settings.class.getDeclaredField("flags");
         flagsMap.setAccessible(true);
         @SuppressWarnings("unchecked")
         java.util.Map<String, Boolean> flags = (java.util.Map<String, Boolean>) flagsMap.get(s);
         flags.remove("waterWaves");         // simulate the stale pre-R37 file
         s.resetTiersForTest();
         s.migrateTiersForTest();
         boolean migratedOn = s.bool("waterWaves", false);
         s.setBool("waterWaves", false);      // deliberate choice
         s.migrateTiersForTest();             // marker exists -> untouched
         boolean deliberateOffHeld = !s.bool("waterWaves", true);
         s.setBool("waterWaves", wasWaves);
         check("r37 f2 waves: a pre-R37 file migrates waterWaves ON once "
             + "(migrated=" + migratedOn + "), and a deliberate OFF choice "
             + "after migration PERSISTS (held=" + deliberateOffHeld + ")",
             migratedOn && deliberateOffHeld, "");
      } catch (Throwable t) {
         check("r37 f2 waves: migration probe threw: " + t, false, "");
      }
      // f3: the directional spreading law - all 8 wave trains inside the
      // wind cone (max pairwise angle <= ~110 deg + numerical margin; the
      // R26 full-circle spread gave ~180 deg opposing pairs).
      try {
         bf.water.WaveField wf = new bf.water.WaveField(1337L);
         bf.water.WaveField.UploadSet us = wf.uploadSet(12.5);
         double worstPair = 0.0;
         for (int i = 0; i < bf.water.WaveField.N; i++) {
            for (int j = i + 1; j < bf.water.WaveField.N; j++) {
               double dx1 = us.dirXZ[2 * i], dz1 = us.dirXZ[2 * i + 1];
               double dx2 = us.dirXZ[2 * j], dz2 = us.dirXZ[2 * j + 1];
               double dot = dx1 * dx2 + dz1 * dz2;
               double ang = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
               worstPair = Math.max(worstPair, ang);
            }
         }
         check("r37 f3 waves: the 8-wave spectrum rides one wind cone (worst "
             + "pairwise angle " + String.format(java.util.Locale.ROOT, "%.1f", worstPair)
             + " deg <= 111; was ~180 deg opposing pairs = confused mush)",
             worstPair <= 111.0, "");
      } catch (Throwable t) {
         check("r37 f3 waves: spreading probe threw: " + t, false, "");
      }

      // =========================================================================
      // G. THE HERO KITS (the operator's strata_hero_kits_final bundle) -
      //    three new selectables + the three signature weapon models, the
      //    rebindable C-key, the character-select rows and the import-proof
      //    selection persistence.
      // =========================================================================
      try {
         bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
         db.loadAll();
         // G1: the three hero operatives parse with the full clip grammar
         //    + the grip socket (the retarget + held-item contracts).
         int heroClipLaw = 0;
         String heroDetail = "";
         for (String k : new String[]{"core_knight", "horizon_vane", "vein_walker_v9"}) {
            bf.gfx.DesignBridge.Model m = db.model(k);
            boolean ok = m != null && m.clips.size() == 27
                && m.sockets.containsKey("grip_r") && !m.cuboids.isEmpty();
            heroClipLaw += ok ? 1 : 0;
            heroDetail += k + "=" + (m == null ? "null" : m.clips.size() + "c/"
                + m.sockets.size() + "s/" + m.cuboids.size() + "q") + " ";
         }
         check("r37 g1 heroes: core_knight, horizon_vane and vein_walker_v9 all "
             + "parse with the 27-clip vocabulary + grip_r + sockets (" + heroDetail.trim() + ")",
             heroClipLaw == 3, "");
         // G2: the three signature weapon models parse (the TP held-item lane)
         int wpnLaw = 0;
         for (String k : new String[]{"wpn_shatter_claymore_v3", "wpn_solarc_halberd_v4",
                 "wpn_veinbore_lance_v3"}) {
            bf.gfx.DesignBridge.Model m = db.model(k);
            if (m != null && !m.cuboids.isEmpty()) {
               wpnLaw++;
            }
         }
         check("r37 g2 weapons: the three signature weapon models parse "
             + "(shatter claymore / solarc halberd / veinbore lance)",
             wpnLaw == 3, "wpns=" + wpnLaw);
         // G3: the roster + the frame laws + the armor-anchor truth
         // R38 truth update: core_knight/horizon_vane frameVox corrected to
         // the AUTHORED JSON extents (34.2 / 33.6 - the registry under-declared
         // 34.0 / 32.0, rendering knight+vane 0.6-1.6 vox over the 28-vox
         // frame law and floating their armor overlays; see R38Checks c3).
         boolean g3 = bf.gfx.CharacterRigs.count() == 7
             && bf.gfx.CharacterRigs.entryFor("core_knight") != null
             && bf.gfx.CharacterRigs.entryFor("horizon_vane") != null
             && bf.gfx.CharacterRigs.entryFor("vein_walker_v9") != null
             && Math.abs(bf.gfx.CharacterRigs.scaleFor("core_knight") - 28.0F / 34.2F) < 1e-4F
             && Math.abs(bf.gfx.CharacterRigs.scaleFor("horizon_vane") - 28.0F / 33.6F) < 1e-4F
             && Math.abs(bf.gfx.CharacterRigs.scaleFor("vein_walker_v9") - 28.0F / 36.0F) < 1e-4F
             && bf.gfx.CharacterRigs.armorAnchorsOn("core_knight")
             && bf.gfx.CharacterRigs.armorAnchorsOn("horizon_vane")
             && !bf.gfx.CharacterRigs.armorAnchorsOn("vein_walker_v9")
             && bf.gfx.CharacterRigs.selectedKey(db).equals(
                bf.gfx.CharacterRigs.selectable().get(
                   Math.min(bf.gfx.CharacterRigs.selected(), 6)).key());
         check("r37 g3 heroes: the roster holds 7 operatives, the hero frames "
             + "follow the 28/vox law (34.2/33.6/36 - R38 authored-extent truth) "
             + "and the armor-anchor truth (knight+vane anchored, v9 skipped)",
             g3, "");
         // G4: the C-key bind - a registered, rebindable InputAction that the
         //    controls screen lists + the live Keybinds.is() poll honors.
         int defaultC = bf.game.Keybinds.key(bf.game.Keybinds.InputAction.CHAR_MODEL);
         boolean g4 = bf.game.Keybinds.all().containsKey("CHAR_MODEL")
             && bf.game.Keybinds.is(bf.game.Keybinds.InputAction.CHAR_MODEL, defaultC);
         boolean remapHeld = false;
         if (g4) {
            bf.game.Keybinds.remap("CHAR_MODEL", "H");
            remapHeld = bf.game.Keybinds.is(bf.game.Keybinds.InputAction.CHAR_MODEL, 72)
                && !bf.game.Keybinds.is(bf.game.Keybinds.InputAction.CHAR_MODEL, defaultC);
            bf.game.Keybinds.remap("CHAR_MODEL", bf.game.Keybinds.keyName(defaultC));
         }
         check("r37 g4 keybind: CHAR_MODEL is a registered InputAction (default "
             + bf.game.Keybinds.keyName(defaultC) + ") the controls screen "
             + "lists; the live remap to H held and restored",
             g4 && remapHeld, "");
         // G5: the selection persists through the R37 IMPORT-PROOF user file -
         //    select a hero, read user_settings.json off the DISK, restore.
         boolean g5 = false;
         String g5Detail = "";
         int wasSel = bf.gfx.CharacterRigs.selected();
         bf.gfx.CharacterRigs.select(3);   // CORE KNIGHT
         Path userFile = Path.of("user_settings.json");
         if (Files.exists(userFile)) {
            String raw = Files.readString(userFile);
            g5 = raw.contains("\"playerRigIdx\":3");
            g5Detail = "disk=" + raw.contains("\"playerRigIdx\":3");
         } else {
            g5Detail = "user_settings.json not written";
         }
         bf.gfx.CharacterRigs.select(wasSel);
         check("r37 g5 save: selecting CORE KNIGHT persists playerRigIdx "
             + "through user_settings.json on disk (the import-proof live "
             + "file - survives every project import)", g5, g5Detail);
         // G6: the character-select rows derive from the registry (the hero
         //    cards appear without any UI-side change) + the save/autosave
         //    workspace law (the autosave row + the DB-backed save system).
         String screens = src("src/main/java/bf/ui/prod/Screens.java");
         boolean g6 = screens.contains("CharacterRigs.selectable()")
             && screens.contains("case \"charsel.pick\"")
             && screens.contains("bf.gfx.CharacterRigs.select(itemIndex)");
         check("r37 g6 ui: the character-select rows + the DEPLOY action route "
             + "through the registry (the hero cards list themselves)", g6, "");
         bf.gfx.SettingsRegistry.Setting auto =
             bf.gfx.SettingsRegistry.byId("sim.autosaveSec");
         boolean autoRow = auto != null;
         check("r37 g7 workspace: the autosave row stays registered (the "
             + "DB-backed 60 s workspace autosave - the g7.1 round-trip "
             + "battery pins the save/restore itself)", autoRow,
             autoRow ? "autosave=" + auto.applied : "ROW MISSING");
      } catch (Throwable t) {
         check("r37 g1-g7 heroes: live probe threw: " + t, false, "");
      }

      System.out.println("=== R37Checks complete ===");
   }

   /** the release script (if present in the repo) excludes the root user-state
    * files from the project ZIP; fresh installs default through the registry. */
   private static boolean releaseExcludesUserState() {
      try {
         Path p = Path.of("scripts/r37/make_r37_release.py");
         if (!Files.exists(p)) {
            // the release script is written after the battery in the round
            // flow; its absence is only tolerated until the release step -
            // the pin demands it exist.
            return false;
         }
         String s = Files.readString(p);
         return s.contains("\"settings.json\"") && s.contains("\"controls.json\"")
             && s.contains("\"gpu_prefs.json\"") && s.contains("EXCLUDE");
      } catch (Throwable t) {
         return false;
      }
   }

   /** the AO-slot sway marker of the first vertex found at a block cell.
    * yTolerance lets the caller target a cube face (loose) or a cross
    * tuft's TOP pair specifically (tight - the cross base vertices are
    * PINNED at AO 1.0 by the R37 law, so a loose window would read the
    * pin and mistake it for a missing marker). */
   private static float markerOf(bf.world.Mesher.Buf[] bufs, int x, int y, int z) {
      return markerOf(bufs, x, y, z, 1.5F);
   }

   private static float markerOf(bf.world.Mesher.Buf[] bufs, int x, int y, int z, float yTol) {
      for (bf.world.Mesher.Buf b : bufs) {
         if (b == null) {
            continue;
         }
         // scan EVERY index (not just each quad's first corner) - the cross
         // tuft's TOP vertices sit at quad corners 2/3 and a first-corner
         // step would never see them.
         for (int vi = 0; vi < b.in; vi++) {
            int base = b.i[vi] * b.vertFloats;
            if (base + 12 < b.v.length
                && Math.abs(b.v[base] - (float) x) < 0.75F
                && Math.abs(b.v[base + 1] - (float) y) < yTol
                && Math.abs(b.v[base + 2] - (float) z) < 0.75F) {
               return b.v[base + 11];
            }
         }
      }
      return Float.NaN;
   }

   private static String res(String path) {
      try (var in = R37Checks.class.getResourceAsStream(path)) {
         return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      } catch (Throwable t) {
         return "";
      }
   }
}
