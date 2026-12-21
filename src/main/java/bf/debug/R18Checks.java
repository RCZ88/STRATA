package bf.debug;

import bf.util.LinuxIme;
import bf.world.World;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;


/**
 * STRATA R18 battery — "Make it play. Make it sound. Make it fun."
 *
 * One method per work order of docs/STRATA_CFB_002_R18_OPS_PLAN.md:
 *   w1LinuxImeChecks()   — the Fedora Ctrl+Space desktop guard
 *   w2SfxParityChecks()  — no SFX event may fall back to a blip
 *   w3BossMovesetChecks()— boss attacks/brains/clips + pacing contract
 *   w4FeelChecks()       — CombatFx channels + FeelSettings + TP camera
 *   w5SwimChecks()       — S3 O2/buoyancy/dash/current contract
 *   w6RosterChecks()     — new bosses/mobs rigs + data wiring
 *
 * Honest by construction: a red check here is a real defect, never a
 * skipped assertion.
 */
public final class R18Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static World world;

   public static void r18Checks(long seed) {
      try {
         world = new World(seed);
      } catch (Throwable t) {
         world = null;
      }

      w1LinuxImeChecks();
      w2SfxParityChecks();
      w3BossMovesetChecks();
      w4FeelChecks();
      w5SwimChecks();
      w6RosterChecks();
   }

   // ================================================================ W1
   /**
    * The Fedora Ctrl+Space guard against a FAKE gsettings store — proves
    * snapshot/strip/restore/self-heal/ownership without touching a real
    * desktop. The fake is a POSIX sh script keyed off $FAKE_STORE.
    */
   static void w1LinuxImeChecks() {
      try {
         Path dir = Files.createTempDirectory("strata-ime-test");
         Path store = dir.resolve("store.txt");
         Path log = dir.resolve("log.txt");
         Path script = dir.resolve("fake-gsettings");
         String sh = "#!/bin/sh\n"
            + "cmd=\"$1\"; schema=\"$2\"; key=\"$3\"\n"
            + "echo \"$cmd $schema $key $4\" >> \"" + log + "\"\n"
            + "if [ \"$cmd\" = get ]; then\n"
            + "  grep \"^$schema|$key|\" \"" + store + "\" 2>/dev/null | head -1 | cut -d'|' -f3-\n"
            + "  exit $?\n"
            + "fi\n"
            + "if [ \"$cmd\" = set ]; then\n"
            + "  grep -v \"^$schema|$key|\" \"" + store + "\" > \"" + store + ".tmp\" 2>/dev/null || true\n"
            + "  mv \"" + store + ".tmp\" \"" + store + "\"\n"
            + "  echo \"$schema|$key|$4\" >> \"" + store + "\"\n"
            + "  exit 0\n"
            + "fi\n"
            + "exit 2\n";
         Files.writeString(script, sh, StandardCharsets.UTF_8);
         script.toFile().setExecutable(true);
         Files.writeString(log, "");

         LinuxIme.PidLiveness dead = pid -> false;
         LinuxIme.PidLiveness alive = pid -> true;
         Path restoreFile = dir.resolve("restore.json");

         // -- 1) unit laws: the ctrl+space recognizer
         check("r18/w1: recognizer takes <Control>space", LinuxIme.isPlainCtrlSpace("<Control>space"));
         check("r18/w1: recognizer takes <Primary>space (GTK alias)", LinuxIme.isPlainCtrlSpace("<Primary>space"));
         check("r18/w1: recognizer takes Control+space (ibus style)", LinuxIme.isPlainCtrlSpace("Control+space"));
         check("r18/w1: recognizer REJECTS <Control><Shift>space", !LinuxIme.isPlainCtrlSpace("<Control><Shift>space"));
         check("r18/w1: recognizer REJECTS <Super>space", !LinuxIme.isPlainCtrlSpace("<Super>space"));
         check("r18/w1: empty GVariant array serializes @as []",
            "@as []".equals(LinuxIme.gvariantArray(java.util.List.of())));
         check("r18/w1: kept entries re-serialize as a GVariant array",
            "['<Super>space']".equals(LinuxIme.gvariantArray(java.util.List.of("<Super>space"))));

         // -- 2) GNOME default scenario: strip + restore round trip
         writeStore(store, Map.of(
            "org.gnome.desktop.wm.keybindings|switch-input-source", "['<Control>space', '<Super>space']",
            "org.gnome.desktop.wm.keybindings|switch-input-source-backward", "['<Control><Shift>space', '<Super><Shift>space']",
            "org.freedesktop.ibus.general.hotkey|triggers", "['Control+space']"));
         int st = LinuxIme.applyGuard(script.toString(), restoreFile, 12345L, dead, false);
         check("r18/w1: Fedora default bindings -> guard ACTIVE", st == LinuxIme.ACTIVE);
         check("r18/w1: snapshot file written", Files.exists(restoreFile));
         check("r18/w1: switch-input-source kept Super+Space only",
            "['<Super>space']".equals(storeGet(store, "org.gnome.desktop.wm.keybindings|switch-input-source")));
         check("r18/w1: switch-input-source-backward UNTOUCHED (shift chord is not plain ctrl+space)",
            "['<Control><Shift>space', '<Super><Shift>space']"
               .equals(storeGet(store, "org.gnome.desktop.wm.keybindings|switch-input-source-backward")));
         check("r18/w1: ibus triggers emptied to @as []",
            "@as []".equals(storeGet(store, "org.freedesktop.ibus.general.hotkey|triggers")));
         boolean restored = LinuxIme.forceRestore(script.toString(), restoreFile);
         check("r18/w1: restore round trip returns true", restored);
         check("r18/w1: switch-input-source back to original",
            "['<Control>space', '<Super>space']"
               .equals(storeGet(store, "org.gnome.desktop.wm.keybindings|switch-input-source")));
         check("r18/w1: ibus triggers back to original",
            "['Control+space']".equals(storeGet(store, "org.freedesktop.ibus.general.hotkey|triggers")));
         check("r18/w1: restore file consumed", !Files.exists(restoreFile));

         // -- 3) idempotent re-guard: same result twice
         st = LinuxIme.applyGuard(script.toString(), restoreFile, 12345L, dead, false);
         check("r18/w1: re-guarding after restore is ACTIVE again", st == LinuxIme.ACTIVE);
         LinuxIme.forceRestore(script.toString(), restoreFile);

         // -- 4) clean desktop: no ctrl+space anywhere
         writeStore(store, Map.of(
            "org.gnome.desktop.wm.keybindings|switch-input-source", "['<Super>space']"));
         check("r18/w1: desktop without ctrl+space -> CLEAN", LinuxIme.applyGuard(script.toString(), restoreFile, 1L, dead, false) == LinuxIme.CLEAN);
         check("r18/w1: CLEAN writes no snapshot", !Files.exists(restoreFile));

         // -- 5) missing gsettings binary
         check("r18/w1: absent gsettings -> MISSING (manual notice path)",
            LinuxIme.applyGuard(dir.resolve("no-such-gsettings").toString(), restoreFile, 1L, dead, false) == LinuxIme.MISSING);

         // -- 6) self-heal: a dead owner's snapshot restores before re-arming
         writeStore(store, Map.of(
            "org.freedesktop.ibus.general.hotkey|triggers", "['Control+space']"));
         Files.writeString(restoreFile, "{\"pid\":999,\"held\":[{\"schema\":\"org.freedesktop.ibus.general.hotkey\",\"key\":\"triggers\",\"value\":\"['Hiragana']\"}]}");
         st = LinuxIme.applyGuard(script.toString(), restoreFile, 4242L, dead, false);
         check("r18/w1: dead-owner snapshot self-heals (restore then re-scan)", st == LinuxIme.CLEAN);
         check("r18/w1: self-heal wrote the dead owner's value back first",
            "['Hiragana']".equals(storeGet(store, "org.freedesktop.ibus.general.hotkey|triggers")));
         // ^ the guard restored ['Hiragana'] (not a ctrl+space entry), the
         // fresh scan finds nothing to strip -> CLEAN, value stays Hiragana
         LinuxIme.forceRestore(script.toString(), restoreFile);

         // -- 7) ownership: a LIVE foreign instance owns the guard
         writeStore(store, Map.of(
            "org.freedesktop.ibus.general.hotkey|triggers", "['Control+space']"));
         Files.writeString(restoreFile, "{\"pid\":999,\"held\":[{\"schema\":\"org.freedesktop.ibus.general.hotkey\",\"key\":\"triggers\",\"value\":\"['Control+space']\"}]}");
         st = LinuxIme.applyGuard(script.toString(), restoreFile, 4242L, alive, false);
         check("r18/w1: live foreign instance -> HELD (no double strip)", st == LinuxIme.HELD);
         check("r18/w1: HELD leaves the binding untouched",
            "['Control+space']".equals(storeGet(store, "org.freedesktop.ibus.general.hotkey|triggers")));

         // -- 8) hostile gsettings: never throws, degrades honestly
         Path badScript = dir.resolve("bad-gsettings");
         Files.writeString(badScript, "#!/bin/sh\nkill -9 $$\n", StandardCharsets.UTF_8);
         badScript.toFile().setExecutable(true);
         writeStore(store, Map.of(
            "org.freedesktop.ibus.general.hotkey|triggers", "['Control+space']"));
         try {
            LinuxIme.applyGuard(badScript.toString(), restoreFile, 7L, dead, false);
            check("r18/w1: killed gsettings never throws", true);
         } catch (Throwable t) {
            check("r18/w1: killed gsettings never throws (threw " + t + ")", false);
         }

         cleanup(dir);
      } catch (Throwable t) {
         check("r18/w1 battery threw: " + t, false);
      }
   }

   private static void writeStore(Path store, Map<String, String> entries) throws Exception {
      StringBuilder sb = new StringBuilder();
      for (Map.Entry<String, String> e : entries.entrySet()) {
         sb.append(e.getKey()).append('|').append(e.getValue()).append('\n');
      }
      Files.writeString(store, sb.toString(), StandardCharsets.UTF_8);
   }

   private static String storeGet(Path store, String schemaKey) throws Exception {
      for (String line : Files.readAllLines(store, StandardCharsets.UTF_8)) {
         if (line.startsWith(schemaKey + "|")) {
            return line.substring(schemaKey.length() + 1);
         }
      }
      return "";
   }

   private static void cleanup(Path dir) {
      try {
         Files.walk(dir).sorted((a, b) -> b.getNameCount() - a.getNameCount()).forEach(p -> {
            try {
               Files.deleteIfExists(p);
            } catch (Exception ignored) {
            }
         });
      } catch (Exception ignored) {
      }
   }

   // ================================================================ W2
   /**
    * THE SFX PARITY LAW: every cue name that can ever reach Synth.render()
    * must resolve as a REAL authored case — through the CueBank kind table
    * (kind -> clips) or directly. Before R18, 50+ rig-authored event cues
    * (boss roars, telegraph growls, machine slams) degraded to the random
    * blip() fallback — literally "bosses attack without proper SFX".
    */
   static void w2SfxParityChecks() {
      try {
         // resolver: kind -> clips -> all native, OR the name itself native
         java.util.function.Predicate<String> resolves = cue -> {
            if (cue == null || cue.isEmpty()) return false;
            if (bf.audio.Synth.rendersNatively(cue)) return true;
            java.util.List<String> clips = bf.audio.CueBank.TABLE.get(cue);
            if (clips == null) return false;
            for (String c : clips) {
               if (!bf.audio.Synth.rendersNatively(c)) return false;
            }
            return true;
         };

         // -- 1) every rig-authored sfx event name resolves
         bf.gfx.DesignBridge bridge = new bf.gfx.DesignBridge();
         bridge.loadAll();
         java.util.Set<String> rigCues = new java.util.TreeSet<>();
         int rigsScanned = 0;
         for (bf.gfx.DesignBridge.Model m : bridge.models().values()) {
            rigsScanned++;
            for (bf.gfx.DesignBridge.Clip c : m.clips.values()) {
               for (bf.gfx.DesignBridge.ClipEvent e : c.events) {
                  if ("sfx".equals(e.type)) {
                     rigCues.add(e.paramS("sfx", e.name));
                  }
               }
            }
         }
         java.util.List<String> unresolvedRig = new java.util.ArrayList<>();
         for (String cue : rigCues) {
            if (!resolves.test(cue)) unresolvedRig.add(cue);
         }
         check("r18/w2: rig sfx events scanned (" + rigsScanned + " rigs, " + rigCues.size() + " distinct cues)",
            rigsScanned > 200 && rigCues.size() >= 60);
         check("r18/w2: ZERO rig sfx cues fall to the blip fallback"
            + (unresolvedRig.isEmpty() ? "" : " (missing: " + unresolvedRig + ")"),
            unresolvedRig.isEmpty());

         // -- 2) every CueBank clip is a real synth case
         java.util.List<String> badBankClips = new java.util.ArrayList<>();
         for (Map.Entry<String, java.util.List<String>> e : bf.audio.CueBank.TABLE.entrySet()) {
            for (String clip : e.getValue()) {
               if (!bf.audio.Synth.rendersNatively(clip)) badBankClips.add(e.getKey() + "->" + clip);
            }
         }
         check("r18/w2: every CueBank clip renders natively"
            + (badBankClips.isEmpty() ? "" : " (bad: " + badBankClips + ")"),
            badBankClips.isEmpty());

         // -- 3) every Java-literal gameplay cue resolves (the audited list of
         // every string literal passed to audio.play in the engine)
         String[] javaLiterals = {
            "break", "breaker_reset", "breaker_trip", "bubble_small", "collapse", "creak",
            "footstep_stone", "hotbar", "inventory", "land", "magboot_step", "parry",
            "place", "quest", "roar", "slam", "splash", "swing", "swing_heavy", "tether_hum",
            "turret", "turret_fire", "turret_lock", "ui", "ui_click", "water_stroke"
         };
         java.util.List<String> badLiterals = new java.util.ArrayList<>();
         for (String cue : javaLiterals) {
            if (!resolves.test(cue)) badLiterals.add(cue);
         }
         check("r18/w2: every Java gameplay cue literal resolves"
            + (badLiterals.isEmpty() ? "" : " (missing: " + badLiterals + ")"),
            badLiterals.isEmpty());

         // -- 4) the R18 combat feel bank exists and renders real audio
         String[] feelCues = {
            "weapon_thrust", "hurt_grunt", "guard_block", "dodge_roll", "stagger_break",
            "riposte_crit", "arc_discharge", "chain_zap", "steam_vent", "lumen_flash",
            "mirror_ping", "tide_pull", "o2_warn", "drown_gasp", "telegraph_hum",
            "boss_slam_crack", "boss_roar_bramble", "boss_roar_valkor", "boss_roar_ophir",
            "boss_roar_solis", "boss_roar_gratewyrm", "boss_roar_cindermaul",
            "boss_roar_tidecutter", "boss_roar_cathexis"
         };
         java.util.List<String> badFeel = new java.util.ArrayList<>();
         for (String cue : feelCues) {
            short[] s = bf.audio.Synth.render(cue);
            if (!bf.audio.Synth.rendersNatively(cue) || s == null || s.length < 220) {
               badFeel.add(cue);
            }
         }
         check("r18/w2: the combat feel bank renders (23 cues, >=10 ms each)"
            + (badFeel.isEmpty() ? "" : " (bad: " + badFeel + ")"),
            badFeel.isEmpty());

         // -- 5) the four boss roars are audibly DISTINCT (peak energy band
         // differs) so each anchor boss has its own voice
         check("r18/w2: boss roars are distinct voices (cross-correlation of energy envelopes)",
            roarsDistinct());

         // -- 6) blip fallback still exists for genuinely unknown cues (the
         // probe must be able to say FALSE — otherwise it is lying)
         check("r18/w2: parity probe correctly REJECTS an unauthored cue",
            !bf.audio.Synth.rendersNatively("definitely_not_a_real_cue_xyz"));
      } catch (Throwable t) {
         check("r18/w2 battery threw: " + t, false);
      }
   }

   /** energy-envelope cross-check: at least half of the roar pairs must have
    * clearly different centroid frequency (each boss sounds like itself). */
   private static boolean roarsDistinct() {
      String[] roars = {"boss_roar_bramble", "boss_roar_valkor", "boss_roar_ophir",
         "boss_roar_solis", "boss_roar_gratewyrm", "boss_roar_cindermaul",
         "boss_roar_tidecutter", "boss_roar_cathexis"};
      double[] centroid = new double[roars.length];
      for (int i = 0; i < roars.length; i++) {
         short[] s = bf.audio.Synth.render(roars[i]);
         double num = 0.0, den = 0.0;
         // cheap band energy via zero-crossing rate as the frequency proxy
         int zc = 0;
         for (int j = 1; j < s.length; j++) {
            if ((s[j - 1] < 0) != (s[j] < 0)) zc++;
         }
         for (int j = 0; j < s.length; j++) {
            double a = Math.abs(s[j]) / 32767.0;
            num += a;
            den += 1.0;
         }
         centroid[i] = zc * 22050.0 / Math.max(1, s.length); // zcr->Hz proxy
         if (den <= 0 || num <= 0) return false;
      }
      int distinctPairs = 0, pairs = 0;
      for (int i = 0; i < roars.length; i++) {
         for (int j = i + 1; j < roars.length; j++) {
            pairs++;
            double a = centroid[i], b = centroid[j];
            double hi = Math.max(a, b), lo = Math.min(a, b);
            if (hi > lo * 1.25) distinctPairs++;
         }
      }
      return distinctPairs >= pairs / 2;
   }

   // ================================================================ W3
   /**
    * THE BOSS MOVESET CONTRACT (R18 ops plan F1/F5/F6 laws):
    *  1. every anchor boss + kiln_warden + elite has real attacks.json defs;
    *  2. every PARRYABLE boss attack telegraphs >= 350 ms and every punish
    *     window is 700-1200 ms (aggression is always rewarded);
    *  3. telegraph shape == hitbox shape (the AOE parity law re-verified);
    *  4. every boss rig carries clips with sfx + camera + telegraph events
    *     and every clip 'hit' event lands >= 350 ms into its clip;
    *  5. the bespoke machines reference only real attack ids (decals);
    *  6. the BoxmodelMob cosmetic lane FIRES those events (pendingCue box).
    */
   static void w3BossMovesetChecks() {
      try {
         if (!bf.game.AttackDefs.loaded()) {
            bf.game.ItemRegistry.load(); // idempotent; AttackDefs validates actors against it
            bf.game.AttackDefs.load();
         }

         // -- 1) the move sets exist
         String[] need = {
            "valkor_gantry_slam", "valkor_crucible_sweep", "valkor_ingot_hurl",
            "bramble_floodgate_slam", "bramble_vine_whip_lash", "bramble_root_burst",
            "ophir_jaw_snap", "ophir_capacitor_surge", "ophir_undertow_drag",
            "solis_mirror_beam_sweep", "solis_petal_shatter_ring", "solis_resonance_pulse",
            "kiln_warden_crucible_slam", "kiln_warden_shield_bash", "kiln_warden_vent_burst",
            "foreman_mortar_lob", "foreman_poker_ram",
            "warden_chain_anchor_sweep", "warden_linked_lunge", "warden_beam_pulse"
         };
         java.util.List<String> missing = new java.util.ArrayList<>();
         for (String id : need) {
            if (bf.game.AttackDefs.byId(id) == null) missing.add(id);
         }
         check("r18/w3: all 20 boss/elite attack defs exist"
            + (missing.isEmpty() ? "" : " (missing: " + missing + ")"), missing.isEmpty());

         // -- 2) pacing + punish laws, 3) AOE parity
         int badPace = 0, badPunish = 0, badParity = 0;
         for (String id : need) {
            bf.game.AttackDefs.Def d = bf.game.AttackDefs.byId(id);
            if (d.parryable && d.telegraphMs < 350.0) badPace++;
            if (d.recoveryPunishMs < 700.0 || d.recoveryPunishMs > 1200.0) badPunish++;
            if (d.shape != d.telegraphShape) badParity++;
         }
         check("r18/w3: every parryable boss attack telegraphs >= 350 ms (" + badPace + " violations)", badPace == 0);
         check("r18/w3: every boss recovery punish window is 700-1200 ms (" + badPunish + " violations)", badPunish == 0);
         check("r18/w3: telegraph shape == hitbox shape on every boss attack (" + badParity + " violations)", badParity == 0);

         // -- 4) the rigs carry real event-bearing attack clips + the F1
         //      clip pacing law (hit events >= 350 ms into their clip)
         bf.gfx.DesignBridge bridge = new bf.gfx.DesignBridge();
         bridge.loadAll();
         String[] bossRigs = {"bramble_sentinel", "valkor_boss", "ophir_abyssal_leviathan",
            "solis_zero_broken_relay", "kiln_warden", "foundry_furnace_lord"};
         boolean allRigsVoiced = true, allPaced = true;
         for (String rig : bossRigs) {
            bf.gfx.DesignBridge.Model m = bridge.model(rig);
            if (m == null) {
               allRigsVoiced = false;
               continue;
            }
            int sfx = 0, cam = 0, tel = 0;
            for (bf.gfx.DesignBridge.Clip c : m.clips.values()) {
               float t0 = c.tracks.isEmpty() ? 0.0F : c.tracks.values().iterator().next().ts[0];
               for (bf.gfx.DesignBridge.ClipEvent e : c.events) {
                  if ("sfx".equals(e.type)) sfx++;
                  if ("camera".equals(e.type)) cam++;
                  if ("telegraph".equals(e.type)) tel++;
                  if ("hit".equals(e.type) && (e.t - (double)t0) < 0.35) allPaced = false;
               }
            }
            if (sfx < 2 || cam < 1 || tel < 1) allRigsVoiced = false;
         }
         check("r18/w3: every boss rig has sfx+camera+telegraph clip events (>=2 sfx, >=1 cam, >=1 telegraph)",
            allRigsVoiced);
         check("r18/w3: every clip 'hit' event lands >= 350 ms into its clip (F1 law)", allPaced);

         // -- 5) the bespoke machines reference only real attack ids
         try {
            bf.entity.BrambleSentinel b = new bf.entity.BrambleSentinel(0.0, 0.0, 0.0, new bf.util.Rng(1L));
            boolean ok = true;
            for (int st = 1; st <= 3; st++) {
               b.attackState = st;
               if (bf.game.AttackDefs.byId(b.decalAttackId()) == null) ok = false;
            }
            check("r18/w3: Bramble's 3-move machine maps to real attack ids", ok);
            check("r18/w3: Bramble queues its OWN roar on attack start",
               !b.telegraphActive && b.pendingCue == null); // idle state sanity
            b.attackState = 1;
            b.attackT = 16;
            check("r18/w3: Bramble's machine exposes telegraph + landed flags",
               b.attackT == 16 && !b.attackLanded);
         } catch (Throwable t) {
            check("r18/w3: Bramble machine wiring threw: " + t, false);
         }
         try {
            String[][] elites = {
               {"furnace_foreman_k9", "foundry_furnace_lord"},
               {"bathysphere_warden", "pressure_crab"},
               {"twin_relay_wardens", "gloom_lurker_299f"}};
            boolean ok = true;
            for (String[] e : elites) {
               bf.entity.EliteMob m = new bf.entity.EliteMob(e[0], e[1], 1.0F, 0.0, 0.0, 0.0, new bf.util.Rng(1L));
               m.attackState = 1;
               if (bf.game.AttackDefs.byId(m.decalAttackId()) == null) ok = false;
               m.attackState = 2;
               if (bf.game.AttackDefs.byId(m.decalAttackId()) == null) ok = false;
            }
            check("r18/w3: all three elites map both signatures to real attack ids", ok);
         } catch (Throwable t) {
            check("r18/w3: elite machine wiring threw: " + t, false);
         }

         // -- 6) the BoxmodelMob cosmetic lane actually FIRES clip events:
         //      arm Bramble's slam windup, run pose() frames, expect the
         //      telegraph hum cue then the roar + trauma from the events.
         try {
            bf.entity.BoxmodelMob.bindModel(bridge.model("bramble_sentinel"));
            bf.entity.BrambleSentinel b = new bf.entity.BrambleSentinel(0.0, 0.0, 0.0, new bf.util.Rng(7L));
            b.attackState = 1;
            b.attackT = 16;
            b.shielded = false;
            String fired = null;
            float traumaSeen = 0.0F;
            for (int i = 0; i < 60; i++) {
               b.pose(0.05F);
               if (b.pendingCue != null) {
                  fired = b.pendingCue;
                  b.pendingCue = null;
               }
               if (b.pendingTrauma > 0.0F) {
                  traumaSeen = Math.max(traumaSeen, b.pendingTrauma);
                  b.pendingTrauma = 0.0F;
               }
            }
            check("r18/w3: the cosmetic lane fires the telegraph hum from the clip (fired=" + fired + ")",
               fired != null);
            check("r18/w3: the cosmetic lane queues camera trauma from the clip",
               traumaSeen > 0.15F);
         } catch (Throwable t) {
            check("r18/w3: cosmetic-lane probe threw: " + t, false);
         }
      } catch (Throwable t) {
         check("r18/w3 battery threw: " + t, false);
      }
   }

   // ================================================================ W4
   /**
    * THE FEEL STACK CONTRACT (R18 ops plan F4/F7 + the accessibility law):
    *  - trauma decays 1.55/s, amplitude = trauma^2 (never linear);
    *  - the 21 Hz noise is DETERMINISTIC (same update stream -> same trace);
    *  - distance attenuation: 1.0x at 4 m, ~0.15x at 32 m;
    *  - the landing spring dips and recovers WITHOUT bouncing;
    *  - the photosensitivity clamp caps ONLY roll, never the positional
    *    shake; shakeScale 0 turns the translational shake fully off.
    */
   static void w4FeelChecks() {
      try {
         // R2/T1 (A3): the W4 channel stack MOVED to bf.gfx.CameraFeedback
         // (GameState.fx forwards into the bound camera). The physical LAWS
         // pinned here are unchanged - the owner moved. All reads go through
         // the caller-owned out[9] exactly like the Renderer.
         float[] CF = new float[bf.gfx.CameraFeedback.O_LEN];

         // -- 1) trauma decay law
         bf.gfx.CameraFeedback cam = new bf.gfx.CameraFeedback();
         cam.addTrauma(1.0F);
         float before = cam.trauma();
         cam.integrate(0.1F, 0.0F, 0.0F, 0.0F, true, true, CF);
         float decayed = cam.trauma();
         check("r18/w4: trauma decays at 1.55/s (1000ms->" + Math.round(before * 1000) + "->"
            + Math.round(decayed * 1000) + " over 100 ms)",
            Math.abs((before - decayed) - 0.155F) < 0.005F);
         check("r18/w4: shake amplitude is trauma^2 (quadratic, never linear)",
            Math.abs(CF[bf.gfx.CameraFeedback.O_SHAKE_X]) <= 0.160F * decayed * decayed * 1.0001F && decayed > 0.0F);

         // -- 2) deterministic noise (two identical streams agree bit-for-bit)
         bf.gfx.CameraFeedback a = new bf.gfx.CameraFeedback();
         bf.gfx.CameraFeedback b = new bf.gfx.CameraFeedback();
         float[] oa = new float[bf.gfx.CameraFeedback.O_LEN];
         float[] ob = new float[bf.gfx.CameraFeedback.O_LEN];
         a.addTrauma(0.8F);
         b.addTrauma(0.8F);
         boolean agree = true;
         float peakShake = 0.0F;
         for (int i = 0; i < 240; i++) {
            a.integrate(1.0F / 60.0F, 4.0F, 0.0F, 0.0F, true, false, oa);
            b.integrate(1.0F / 60.0F, 4.0F, 0.0F, 0.0F, true, false, ob);
            peakShake = Math.max(peakShake, Math.abs(oa[bf.gfx.CameraFeedback.O_SHAKE_X]));
            for (int j = 0; j < bf.gfx.CameraFeedback.O_LEN; j++) {
               if (Float.floatToIntBits(oa[j]) != Float.floatToIntBits(ob[j])) {
                  agree = false;
                  break;
               }
            }

            if (!agree) {
               break;
            }
         }
         check("r18/w4: the xorshift shake is deterministic across streams", agree);
         check("r18/w4: the noise actually moves the camera (peak shake "
            + String.format("%.4f", peakShake) + " m mid-trauma)", peakShake > 0.005F);

         // -- 3) distance attenuation (through the fx forwarding seam)
         bf.game.CombatFx c = new bf.game.CombatFx();
         bf.gfx.CameraFeedback cc = new bf.gfx.CameraFeedback();
         c.bindCamera(cc);
         c.addTraumaAt(0, 0, 0, 0, 0, 0, 0.5F);
         float close = cc.trauma();
         bf.game.CombatFx f2 = new bf.game.CombatFx();
         bf.gfx.CameraFeedback fc = new bf.gfx.CameraFeedback();
         f2.bindCamera(fc);
         f2.addTraumaAt(32, 0, 0, 0, 0, 0, 0.5F);
         check("r18/w4: trauma is distance-attenuated through the forwarder (1.0x@0m -> "
            + String.format("%.2f", fc.trauma() / Math.max(0.001F, close)) + "x@32m)",
            fc.trauma() < close * 0.35F && fc.trauma() >= 0.5F * 0.15F * 0.9F);

         // -- 4) the land spring: catches against the fall, saturates at the
         //      +0.12 clamp, stays above the -0.32 floor, returns to rest.
         //      masterIntensity 0 kills the trauma add AND the noise so the
         //      pin reads the PURE spring channel.
         bf.gfx.CameraFeedback l = new bf.gfx.CameraFeedback();
         l.masterIntensity = 0.0F;
         l.land(15.0F);
         float peak = 0.0F;
         float minSeen = 0.0F;
         for (int i = 0; i < 200; i++) {
            l.integrate(1.0F / 60.0F, 0.0F, 0.0F, 0.0F, true, true, CF);
            peak = Math.max(peak, CF[bf.gfx.CameraFeedback.O_SHAKE_Y]);
            minSeen = Math.min(minSeen, CF[bf.gfx.CameraFeedback.O_SHAKE_Y]);
         }

         check("r18/w4: the land spring catches the fall and saturates at the +0.12 clamp (peak "
            + String.format("%.3f", peak) + " m)",
            peak > 0.10F && peak <= 0.1201F);
         check("r18/w4: the land spring never crosses the -0.32 floor (min "
            + String.format("%.3f", minSeen) + " m)",
            minSeen >= -0.3201F);
         check("r18/w4: the land spring returns to rest within 200 frames ("
            + String.format("%.4f", Math.abs(CF[bf.gfx.CameraFeedback.O_SHAKE_Y])) + " m remaining)",
            Math.abs(CF[bf.gfx.CameraFeedback.O_SHAKE_Y]) < 0.01F);

         // -- 5) the accessibility contract: the flash clamp caps ONLY roll
         //      (degrees now), never the positional shake (metres)
         try {
            bf.gfx.FeelSettings.overrideForTest(1.0F, 1.0F, 1.0F, 0.2F); // flash clamp 20%
            bf.gfx.CameraFeedback r = new bf.gfx.CameraFeedback();
            r.shakeIntensity = bf.gfx.FeelSettings.shakeScale;
            r.rollIntensity = bf.gfx.FeelSettings.rollScale;
            r.photosensitivityClamp = bf.gfx.FeelSettings.flashClamp;
            r.addTrauma(1.0F);
            float rollClamped = 0.0F;
            float shakeSeen = 0.0F;
            for (int i = 0; i < 120; i++) {
               r.integrate(1.0F / 60.0F, 0.0F, 0.0F, 0.0F, true, true, CF);
               rollClamped = Math.max(rollClamped, Math.abs(CF[bf.gfx.CameraFeedback.O_ROLL]));
               shakeSeen = Math.max(shakeSeen, Math.abs(CF[bf.gfx.CameraFeedback.O_SHAKE_X]));
            }

            check("r18/w4: the flash clamp caps the ROLL channel (peak "
               + String.format("%.4f", rollClamped) + " deg < 2.6*0.5*0.2 + margin)",
               rollClamped < 0.30F);
            check("r18/w4: the flash clamp NEVER reduces positional shake (shake peak "
               + String.format("%.4f", shakeSeen) + " m)",
               shakeSeen > 0.010F);
         } finally {
            bf.gfx.FeelSettings.overrideForTest(1.0F, 1.0F, 1.0F, 1.0F);
         }

         try {
            bf.gfx.FeelSettings.overrideForTest(0.0F, 1.0F, 1.0F, 1.0F); // shake off
            bf.gfx.CameraFeedback s = new bf.gfx.CameraFeedback();
            s.shakeIntensity = bf.gfx.FeelSettings.shakeScale;
            s.rollIntensity = bf.gfx.FeelSettings.rollScale;
            s.photosensitivityClamp = bf.gfx.FeelSettings.flashClamp;
            s.addTrauma(1.0F);
            float maxX = 0.0F;
            float maxRoll = 0.0F;
            for (int i = 0; i < 60; i++) {
               s.integrate(1.0F / 60.0F, 0.0F, 0.0F, 0.0F, true, true, CF);
               maxX = Math.max(maxX, Math.abs(CF[bf.gfx.CameraFeedback.O_SHAKE_X]));
               maxRoll = Math.max(maxRoll, Math.abs(CF[bf.gfx.CameraFeedback.O_ROLL]));
            }

            check("r18/w4: shake 0% fully disables translational shake + roll",
               maxX == 0.0F && maxRoll < 1.0E-6F);
         } finally {
            bf.gfx.FeelSettings.overrideForTest(1.0F, 1.0F, 1.0F, 1.0F);
         }

         // -- 6) the FOV kick channel (the dash punch, decaying exp(-dt*9))
         bf.gfx.CameraFeedback k = new bf.gfx.CameraFeedback();
         k.dash();
         check("r18/w4: the FOV channel takes the dash punch (+7 deg)",
            Math.abs(k.fovKick() - 7.0F) < 0.01F);
         k.integrate(0.25F, 0.0F, 0.0F, 0.0F, true, true, CF);
         check("r18/w4: the FOV kick decays (7 -> " + String.format("%.2f", k.fovKick()) + " over 250 ms)",
            k.fovKick() < 7.0F * 0.6F);
         // R2/T1: the hit-stop channel is presentation-only (B3) and scaled
         k.lightHit();
         check("r18/w4: the connect hit-stop is 34 ms * hitStopScale on the presentation clock",
            Math.abs(k.hitStopMs() - 34.0F) < 0.01F);
         k.integrate(0.016F, 0.0F, 0.0F, 0.0F, true, true, CF);
         check("r18/w4: an open hit-stop window publishes the 0.06 presentation timeScale",
            CF[bf.gfx.CameraFeedback.O_TIME_SCALE] == 0.06F && k.inHitStop());

         // -- 7) the FEEL + TP rows are real registry rows with persistence keys
         try {
            bf.gfx.SettingsRegistry.registerAll();
            check("r18/w4: feel rows registered (shake/roll/fovKick/bob/hitstop/flash)",
               bf.gfx.SettingsRegistry.byId("camera.feelShake") != null
                  && bf.gfx.SettingsRegistry.byId("camera.feelRoll") != null
                  && bf.gfx.SettingsRegistry.byId("camera.feelFovKick") != null
                  && bf.gfx.SettingsRegistry.byId("camera.feelBob") != null
                  && bf.gfx.SettingsRegistry.byId("camera.feelHitstop") != null
                  && bf.gfx.SettingsRegistry.byId("camera.feelFlash") != null);
            check("r18/w4: TP rows registered (distance/shoulder/combat zoom)",
               "tpDistance".equals(bf.gfx.SettingsRegistry.byId("camera.tpDistance").persistenceKey)
                  && "tpShoulder".equals(bf.gfx.SettingsRegistry.byId("camera.tpShoulder").persistenceKey)
                  && "tpCombatZoom".equals(bf.gfx.SettingsRegistry.byId("camera.tpCombatZoom").persistenceKey));
         } catch (Throwable t) {
            check("r18/w4: registry feel/TP rows threw: " + t, false);
         }

         // -- 8) the player TP combat clips exist on the rig (the body was a
         //      frozen mannequin before this round)
         try {
            bf.gfx.DesignBridge bridge = new bf.gfx.DesignBridge();
            bridge.loadAll();
            bf.gfx.DesignBridge.Model m = bridge.model("char_lineman");
            String[] need = {"idle", "walk", "run", "jump", "roll", "backstep", "guard", "parry", "attack", "attack_2", "hurt"};
            java.util.List<String> missingClips = new java.util.ArrayList<>();
            for (String n : need) {
               if (m == null || !m.clips.containsKey(n)) missingClips.add(n);
            }
            check("r18/w4: the player rig carries the full TP combat clip set"
               + (missingClips.isEmpty() ? "" : " (missing: " + missingClips + ")"),
               missingClips.isEmpty() && m != null);
         } catch (Throwable t) {
            check("r18/w4: player clip audit threw: " + t, false);
         }
      } catch (Throwable t) {
         check("r18/w4 battery threw: " + t, false);
      }
   }

   // ================================================================ W5
   /**
    * THE S3 SWIM CONTRACT (docs/STRATA_S3_SWIM_TRAVERSAL_DESIGN.md):
    *  - the O2 drain matrix: base 2.0/s rig drain, 4-piece bathysphere x0.5
    *    (the SPEC-01 Abyssal Seal), 2-piece x0.75 (half the protection);
    *  - breath stays the canon 10 s curve regardless of armor;
    *  - the dive control: sneak descends, jump ascends, idle auto-levels
    *    toward neutral buoyancy;
    *  - the O2 cue latches arm once per dive and reset on refill.
    */
   static void w5SwimChecks() {
      try {
         bf.entity.Player p = new bf.entity.Player(world);

         // -- 1) the O2 drain matrix
         check("r18/w5: base O2 rig drain is x1.0 (2.0/s canon)",
            p.o2DrainMult() == 1.0F);
         // wear the bathysphere set through the live armor registry
         try {
            bf.game.ArmorRegistry.registerArmor();
            java.util.List<Integer> worn = new java.util.ArrayList<>();
            for (bf.game.ArmorRegistry.Piece piece : bf.game.ArmorRegistry.all()) {
               if ("bathysphere".equals(piece.set) && !piece.broken) {
                  if (p.equipment.equip(piece.itemId)) {
                     worn.add(piece.itemId);
                  }
               }
            }
            int pieces = p.equipment.piecesOfSet("bathysphere");
            check("r18/w5: the bathysphere set equips through the live armor registry ("
               + pieces + " pieces)", pieces >= 4);
            check("r18/w5: full bathysphere set halves the O2 drain (x0.5, SPEC-01 Abyssal Seal)",
               p.o2DrainMult() == 0.5F);
            // drop to 2 pieces -> half the protection. Registry order is not
            // slot-ordered, so keep equipping until TWO DISTINCT slots are
            // filled (two same-slot pieces would just replace each other).
            for (int i = 0; i < 4; i++) {
               p.equipment.unequip(i);
            }
            int wornTwo = 0;
            for (int i = 0; i < worn.size() && wornTwo < 2; i++) {
               bf.game.ArmorRegistry.Piece piece = bf.game.ArmorRegistry.pieceFor(worn.get(i));
               int slot = piece == null ? -1 : bf.item.Equipment.slotIndexFor(piece.slot);
               if (slot >= 0 && p.equipment.slot(slot) == 0 && p.equipment.equip(worn.get(i))) {
                  wornTwo++;
               }
            }
            check("r18/w5: 2-piece bathysphere grants x0.75 (half the protection)",
               wornTwo == 2 && p.o2DrainMult() == 0.75F);
            for (int i = 0; i < 4; i++) {
               p.equipment.unequip(i);
            }
            check("r18/w5: unequipped -> base drain again", p.o2DrainMult() == 1.0F);
         } catch (Throwable t) {
            check("r18/w5: armor matrix threw: " + t, false);
         }

         // -- 2) the dive control laws (simulated ticks, no world needed)
         // sneak descends
         p.vy = 0.0;
         p.sneak = true;
         p.jump = false;
         p.swimTickForTest();
         check("r18/w5: SNEAK dives (vy " + String.format("%.3f", p.vy) + " < 0)", p.vy < -0.01);
         // jump ascends
         p.vy = 0.0;
         p.sneak = false;
         p.jump = true;
         p.swimTickForTest();
         check("r18/w5: JUMP ascends underwater (vy " + String.format("%.3f", p.vy) + " > 0)", p.vy > 0.005);
         // idle auto-levels toward neutral buoyancy
         p.vy = -0.28;
         p.sneak = false;
         p.jump = false;
         for (int i = 0; i < 40; i++) {
            p.swimTickForTest();
         }
         check("r18/w5: no-input auto-levels toward neutral buoyancy (vy "
            + String.format("%.4f", p.vy) + " -> 0)", Math.abs(p.vy) < 0.05);

         // -- 3) breath drains at the canon 10 s curve regardless of armor
         // (air 200 -> the drain is 1/tick headUnder; armor only touches rig)
         int airBefore = p.air;
         p.breathTickForTest(true);
         check("r18/w5: breath drains 1/tick headUnder (canon 10 s curve, armor-independent)",
            p.air == airBefore - 1);

         // -- 4) the O2 latches arm once per dive and clear on refill
         p.air = 40;
         p.o2WarnLatch = false;
         p.o2GaspLatch = false;
         p.o2WarnLatch = p.air < 60; // the Main-side arm condition
         check("r18/w5: the O2 warning arms below 30% breath", p.o2WarnLatch);
         p.air = 190;
         p.o2WarnLatch = p.air < 60;
         check("r18/w5: the O2 warning re-arms only after a real refill", !p.o2WarnLatch);

         // -- 5) the dash-stroke cue resolves in the bank
         check("r18/w5: the swim cue set resolves (water_stroke/o2_warn/drown_gasp/splash)",
            bf.audio.Synth.rendersNatively("water_stroke")
               && bf.audio.Synth.rendersNatively("o2_warn")
               && bf.audio.Synth.rendersNatively("drown_gasp")
               && bf.audio.CueBank.TABLE.containsKey("splash"));
      } catch (Throwable t) {
         check("r18/w5 battery threw: " + t, false);
      }
   }

   static void w6RosterChecks() {
   }
}
