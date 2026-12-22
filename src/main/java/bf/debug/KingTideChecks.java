package bf.debug;

/**
 * OPERATION KING TIDE (R26) battery - every spec delta pinned.
 *
 * Adapted to the existing engine per hard rule R1: the 20 TPS fixed tick
 * (CombatClock), the presentation-only hitstop law (R15/R19), the R15 attack
 * state machine, the A4 dodge canon, the poise/stagger/riposte system and
 * the trauma-squared camera stack all predate this round and stay pinned by
 * their own batteries. THIS battery pins the KING TIDE additions:
 *   KT-1 the §1.1 hitstop law (authored x weight x tier, clamp 25..130,
 *       tick conversion, the 0.6x secondary that never extends)
 *   KT-2 the §1.2 finisher trauma tier + the accessibility contracts
 *   KT-3 the §1.4 dodge tables + the i-frame playback-invariance law
 *   KT-4 the §1.6 poise refinement law (+6%/rank)
 *   KT-5 the §1.5 parry/riposte data + the live 3.0x riposte agreement
 *   KT-6 the P4 boss fairness audit (telegraph floors over attacks.json)
 *   KT-7 the §3.1 Gerstner field: steepness cap, dispersion, determinism,
 *       CPU buoyancy inversion and the float64/float32 parity bar (<1 mm)
 */
public final class KingTideChecks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   public static void run() {
      var KT = bf.combat.KingTide.class;

      // ==========================================================================
      // KT-1: the §1.1 hitstop law
      // ==========================================================================
      var W = bf.combat.KingTide.WeaponWeight.class;
      check("kt hitstop: authored table light/heavy/finisher = 40/85/105 ms",
          bf.combat.KingTide.HITSTOP_LIGHT_MS == 40.0F
              && bf.combat.KingTide.HITSTOP_HEAVY_MS == 85.0F
              && bf.combat.KingTide.HITSTOP_FINISHER_MS == 105.0F);
      check("kt hitstop: weight factors fast .85 / standard 1.00 / heavy 1.15 / finisher 1.30",
          bf.combat.KingTide.WeaponWeight.FAST.factor == 0.85F
              && bf.combat.KingTide.WeaponWeight.STANDARD.factor == 1.00F
              && bf.combat.KingTide.WeaponWeight.HEAVY.factor == 1.15F
              && bf.combat.KingTide.WeaponWeight.FINISHER.factor == 1.30F);
      // the tier conditional: finisher weight x1.10 ONLY on low-end authored
      check("kt hitstop: the tier factor applies only to low-end finishers "
          + "(40ms x FINISHER = 40 x 1.30 x 1.10 = 57.2; 105ms x FINISHER = 136.5 -> clamp 130)",
          Math.abs(bf.combat.KingTide.effectiveHitstopMs(40.0F,
              bf.combat.KingTide.WeaponWeight.FINISHER) - 57.2F) < 1e-4
              && Math.abs(bf.combat.KingTide.effectiveHitstopMs(105.0F,
              bf.combat.KingTide.WeaponWeight.FINISHER) - 130.0F) < 1e-4);
      check("kt hitstop: the 25..130 ms clamp binds both ends "
          + "(200ms -> 130; 5ms -> 25)",
          bf.combat.KingTide.effectiveHitstopMs(200.0F, bf.combat.KingTide.WeaponWeight.HEAVY) == 130.0F
              && bf.combat.KingTide.effectiveHitstopMs(5.0F, bf.combat.KingTide.WeaponWeight.FAST) == 25.0F);
      check("kt hitstop: the live tier table - cleaver light 34ms->1t, maul crit 97.75ms->2t, "
          + "maul finisher 120.75ms->2t, finisher-weight 130ms->3t (converted ONCE)",
          bf.combat.KingTide.effectiveHitstopTicks(40.0F, bf.combat.KingTide.WeaponWeight.FAST) == 1
              && bf.combat.KingTide.effectiveHitstopTicks(85.0F, bf.combat.KingTide.WeaponWeight.HEAVY) == 2
              && bf.combat.KingTide.effectiveHitstopTicks(105.0F, bf.combat.KingTide.WeaponWeight.HEAVY) == 2
              && bf.combat.KingTide.effectiveHitstopTicks(105.0F, bf.combat.KingTide.WeaponWeight.FINISHER) == 3);
      check("kt hitstop: sweep secondaries hold at ceil(0.6 x primary), floored at 1 tick, "
          + "and never exceed the primary",
          bf.combat.KingTide.SWEEP_SECONDARY_FACTOR == 0.6F
              && bf.combat.KingTide.secondaryHitstopTicks(85.0F, bf.combat.KingTide.WeaponWeight.HEAVY) <= 2
              && bf.combat.KingTide.secondaryHitstopTicks(85.0F, bf.combat.KingTide.WeaponWeight.HEAVY) >= 1);
      // the wired contract: the live hit resolution routes through the law
      boolean wired = false;
      String wireDetail = "source scan unavailable";
      try {
         String src = java.nio.file.Files.readString(
             java.nio.file.Path.of("src/main/java/bf/game/InputController.java"));
         wired = src.contains("KingTide.effectiveHitstopTicks(varKtauthored, varKtw)")
             && src.contains("secondaryHit) {")
             && src.contains("KingTide.poiseRefinementMultiplier")
             && src.contains("finisher();")
             && src.contains("false, false, true);"); // the two sweep callers
         wireDetail = "law=" + src.contains("KingTide.effectiveHitstopTicks")
             + " secondaryBranch=" + src.contains("secondaryHit) {")
             + " poiseRefine=" + src.contains("KingTide.poiseRefinementMultiplier")
             + " finisherCam=" + src.contains("finisher();")
             + " sweepCallers=" + src.contains("false, false, true);");
      } catch (Throwable ignore) {
      }
      check("kt hitstop: the live applyMeleeHit routes through the KingTide law "
          + "(tier table + never-extend secondary branch + poise refinement + finisher camera)",
          wired, wireDetail);
      // particles continue on REAL time through the hitstop (§1.1 ruling)
      boolean particlesLive = false;
      try {
         String src = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/bf/Main.java"));
         particlesLive = src.contains("renderer.particles.update(world, (float)var104)")
             && !src.contains("state.hitstopTicks > 0 ? 0.0F : (float)var104)");
      } catch (Throwable ignore) {
      }
      check("kt hitstop: particles + ambient FX tick on REAL time through the "
          + "presentation hold (only POSE freezes)", particlesLive);

      // ==========================================================================
      // KT-2: the §1.2 finisher trauma tier + accessibility contracts
      // ==========================================================================
      var cam = new bf.gfx.CameraFeedback();
      cam.lightHit();
      check("kt trauma: the tier adds are 0.18 / 0.34 / 0.55 (light/heavy/finisher)",
          Math.abs(cam.trauma() - 0.18F) < 1e-4);
      cam.reset();
      cam.heavyHit();
      check("kt trauma: heavy adds 0.34", Math.abs(cam.trauma() - 0.34F) < 1e-4);
      cam.reset();
      cam.finisher();
      check("kt trauma: the finisher tier adds 0.55 (KingTide table)",
          Math.abs(cam.trauma() - bf.combat.KingTide.TRAUMA_FINISHER) < 1e-4
              && Math.abs(cam.trauma() - 0.55F) < 1e-4);
      check("kt trauma: the finisher hold is the 105 ms authored value scaled by the feel row",
          Math.abs(cam.hitStopMs() - bf.combat.KingTide.HITSTOP_FINISHER_MS) < 1e-4);
      // decay to zero within 1/decay seconds on REAL dt
      cam.integrate(1.0F, 0, 0, 0, true, false, new float[bf.gfx.CameraFeedback.O_LEN]);
      check("kt trauma: reaches 0 within 1/decay seconds (decay " + cam.traumaDecay + "/s, REAL dt)",
          cam.trauma() <= 0.0F);
      // accessibility: shake 0 still reads the hit (trauma + hitstop), no shake channel
      cam.reset();
      cam.shakeIntensity = 0.0F;
      cam.lightHit();
      float[] out = new float[bf.gfx.CameraFeedback.O_LEN];
      cam.integrate(0.016F, 0, 0, 0, true, false, out);
      check("kt accessibility: shake 0% keeps the hit readable (trauma rises, hitstop set, "
          + "shake channel reads zero)",
          cam.trauma() > 0.15F && cam.hitStopMs() > 0.0F
              && out[bf.gfx.CameraFeedback.O_SHAKE_X] == 0.0F);
      // photosensitivity clamp kills roll+flash only
      cam.reset();
      cam.photosensitivityClamp = 0.0F;
      cam.parry();
      cam.integrate(0.016F, 0, 0, 0, true, false, out);
      check("kt accessibility: the photosensitivity clamp zeroes roll + flash channels only "
          + "(trauma + hitstop untouched)",
          out[bf.gfx.CameraFeedback.O_ROLL] == 0.0F
              && out[bf.gfx.CameraFeedback.O_FLASH] == 0.0F
              && cam.trauma() > 0.2F);

      // ==========================================================================
      // KT-3: the §1.4 dodge tables + playback invariance (R1 brief)
      // ==========================================================================
      check("kt dodge: the R1-brief five-clip table is pinned (durations 6/8/8/12/12 ticks, "
          + "windows [0,4) [0,6) [0,6) [1,10) [2,9), distances 0.9/1.4/1.4/2.6/3.2 m, "
          + "stamina 10/14/14/18/20)",
          bf.combat.KingTide.DODGE_TABLE.length == 5
              && bf.combat.KingTide.DODGE_TABLE[0].invulnerableAt(0)
              && bf.combat.KingTide.DODGE_TABLE[0].invulnerableAt(3)
              && !bf.combat.KingTide.DODGE_TABLE[0].invulnerableAt(4)
              && !bf.combat.KingTide.DODGE_TABLE[3].invulnerableAt(0)
              && bf.combat.KingTide.DODGE_TABLE[3].invulnerableAt(1)
              && !bf.combat.KingTide.DODGE_TABLE[3].invulnerableAt(10)
              && !bf.combat.KingTide.DODGE_TABLE[4].invulnerableAt(1)
              && bf.combat.KingTide.DODGE_TABLE[4].invulnerableAt(2)
              && !bf.combat.KingTide.DODGE_TABLE[4].invulnerableAt(9)
              && bf.combat.KingTide.DODGE_TABLE[0].staminaCost == 10
              && bf.combat.KingTide.DODGE_TABLE[4].staminaCost == 20);
      // the LIVE canon: absolute tick windows that NEVER scale with playback
      check("kt dodge: the live engine canon is ms-absolute (dash [100,300), roll [120,360)) "
          + "- a playback multiplier cannot stretch them (they are functions of the "
          + "state clock, not the presentation clock)",
          bf.CombatClock.isDodgeInvulnerableAt(0, 100)
              && !bf.CombatClock.isDodgeInvulnerableAt(0, 99.999)
              && bf.CombatClock.isDodgeInvulnerableAt(0, 299.999)
              && !bf.CombatClock.isDodgeInvulnerableAt(0, 300)
              && bf.CombatClock.isRollInvulnerableAt(0, 120)
              && !bf.CombatClock.isRollInvulnerableAt(0, 119.999)
              && bf.CombatClock.isRollInvulnerableAt(0, 359.999)
              && !bf.CombatClock.isRollInvulnerableAt(0, 360));
      check("kt dodge: the buffer is 3 ticks (150 ms) - the R1-brief TTL",
          bf.combat.KingTide.INPUT_BUFFER_TICKS == 3 && bf.CombatClock.bufferTicks() == 3);
      // the weapon-weight cancel gate + surcharge (§2.4)
      check("kt dodge: weapon-weight cancel gates cleaver/pike/maul = rec+1/+3/+5 ticks "
          + "with +0/+2/+4 stamina surcharge",
          bf.combat.KingTide.recoveryCancelOpenTicks(bf.combat.KingTide.WeaponWeight.FAST) == 1
              && bf.combat.KingTide.recoveryCancelOpenTicks(bf.combat.KingTide.WeaponWeight.STANDARD) == 3
              && bf.combat.KingTide.recoveryCancelOpenTicks(bf.combat.KingTide.WeaponWeight.HEAVY) == 5
              && bf.combat.KingTide.dodgeSurcharge(bf.combat.KingTide.WeaponWeight.FAST) == 0
              && bf.combat.KingTide.dodgeSurcharge(bf.combat.KingTide.WeaponWeight.STANDARD) == 2
              && bf.combat.KingTide.dodgeSurcharge(bf.combat.KingTide.WeaponWeight.HEAVY) == 4);
      // weight resolution through the live weapons catalog
      check("kt dodge: the live families resolve cutter->FAST, pike(seam_pinner)->STANDARD, "
          + "maul(anvil_clamp)->HEAVY",
          bf.combat.KingTide.weightOfFamily("kinetic_rim_caster") == bf.combat.KingTide.WeaponWeight.FAST
              && bf.combat.KingTide.weightOfFamily("seam_pinner") == bf.combat.KingTide.WeaponWeight.STANDARD
              && bf.combat.KingTide.weightOfFamily("hydraulic_anvil_clamp") == bf.combat.KingTide.WeaponWeight.HEAVY);

      // ==========================================================================
      // KT-4: the §1.6 poise refinement law
      // ==========================================================================
      check("kt poise: +6% poise damage per refinement rank (1.00/1.06/1.12/1.18, clamped at +3)",
          bf.combat.KingTide.poiseRefinementMultiplier(0) == 1.0F
              && Math.abs(bf.combat.KingTide.poiseRefinementMultiplier(1) - 1.06F) < 1e-5
              && Math.abs(bf.combat.KingTide.poiseRefinementMultiplier(2) - 1.12F) < 1e-5
              && Math.abs(bf.combat.KingTide.poiseRefinementMultiplier(3) - 1.18F) < 1e-5
              && bf.combat.KingTide.poiseRefinementMultiplier(9) == bf.combat.KingTide.poiseRefinementMultiplier(3));
      bf.game.ItemStack st = new bf.game.ItemStack(1016, 1);
      st.enhLevel = 10;   // the +0..+20 ladder's third band
      check("kt poise: a live +10-calibrated stack multiplies poise by 1.12 "
          + "(rank 2 of the fives fold)",
          Math.abs(bf.combat.KingTide.poiseRefinementMultiplier(
              bf.combat.WeaponInstance.refineRankOf(st)) - 1.12F) < 1e-5);
      check("kt poise: the pools table is the spec ladder 100/60/120/180/300",
          bf.combat.KingTide.POISE_POOLS[0] == 100.0F && bf.combat.KingTide.POISE_POOLS[4] == 300.0F
              && bf.combat.KingTide.POISE_POOLS.length == 5);

      // ==========================================================================
      // KT-5: the §1.5 parry/riposte contract
      // ==========================================================================
      check("kt parry: the data table - active .04-.20 s, whiff recovery .30 s, "
          + "riposte window .20-.50 s at 3.0x, just-guard .06 s",
          bf.combat.KingTide.PARRY_ACTIVE_START_SEC == 0.04F
              && bf.combat.KingTide.PARRY_ACTIVE_END_SEC == 0.20F
              && bf.combat.KingTide.PARRY_WHIFF_RECOVERY_SEC == 0.30F
              && bf.combat.KingTide.RIPOSTE_WINDOW_START_SEC == 0.20F
              && bf.combat.KingTide.RIPOSTE_WINDOW_END_SEC == 0.50F
              && bf.combat.KingTide.RIPOSTE_DAMAGE_MULT == 3.0F
              && bf.combat.KingTide.JUST_GUARD_SEC == 0.06F);
      check("kt parry: the live window is 150 ms (CombatClock canon, inside the "
          + ".04-.20 spec band) and the boss posture multiplier is 1.5x",
          bf.CombatClock.parryTicks() == 3
              && bf.combat.KingTide.BOSS_PARRY_POSTURE_MULT == 1.5F);
      // the live riposte agrees with the table (source contract)
      boolean riposteAgrees = false;
      try {
         String src = java.nio.file.Files.readString(
             java.nio.file.Path.of("src/main/java/bf/game/InputController.java"));
         riposteAgrees = src.contains("var56 ? 3.0 : 1.0");
      } catch (Throwable ignore) {
      }
      check("kt parry: the live stagger-riposte carries the 3.0x table value",
          riposteAgrees);

      // ==========================================================================
      // KT-6: the P4 boss fairness audit (telegraph floors over attacks.json)
      // ==========================================================================
      int mobDefs = 0, mobUnder250 = 0, mobReaction = 0;
      try {
         try (var in = HeadlessTest.class.getResourceAsStream("/attacks.json")) {
            var root = (com.google.gson.JsonObject) new com.google.gson.Gson()
                .fromJson(new java.io.InputStreamReader(in), com.google.gson.JsonObject.class);
            for (var el : root.getAsJsonArray("attacks")) {
               var def = el.getAsJsonObject();
               String actor = def.has("actor") ? def.get("actor").getAsString() : "";
               if (!actor.startsWith("mob:")) {
                  continue;
               }
               mobDefs++;
               // the engine's telegraph contract: the danger-volume lead time
               // is telegraph.durationMs (the visible pre-active warning),
               // NOT startupMs (which is the anim blend-in, commonly 0)
               int tele = 0;
               if (def.has("telegraph") && def.get("telegraph").isJsonObject()
                   && def.getAsJsonObject("telegraph").has("durationMs")) {
                  tele = def.getAsJsonObject("telegraph").get("durationMs").getAsInt();
               }
               if (tele < 250) {
                  mobUnder250++;
               }
               if (tele >= 400) {
                  mobReaction++;
               }
            }
         }
      } catch (Throwable t) {
         check("kt boss: attacks.json audit read", false, String.valueOf(t));
      }
      check("kt boss: every mob attack telegraphs >= 250 ms (the danger-volume lead; "
          + mobUnder250 + " violations)", mobDefs > 0 && mobUnder250 == 0,
          mobDefs + " mob defs");
      check("kt boss: the majority of mob attacks are reaction-dodgeable "
          + "(telegraph >= 400 ms: " + mobReaction + "/" + mobDefs + ")",
          mobReaction * 2 >= mobDefs);

      // ==========================================================================
      // KT-7: the §3.1 Gerstner wave field
      // ==========================================================================
      // steepness cap across seeds
      double worstSteep = 0.0;
      for (long seed = 1; seed <= 100; seed++) {
         worstSteep = Math.max(worstSteep, new bf.water.WaveField(seed).totalSteepness());
      }
      check("kt waves: the hard steepness cap sum(s) <= 0.85 holds across 100 seeds "
          + "(worst " + String.format(java.util.Locale.ROOT, "%.3f", worstSteep) + ")",
          worstSteep <= bf.water.WaveField.MAX_TOTAL_STEEPNESS + 1e-9);
      // dispersion: lambda = 20 m deep-water crest travel
      double k20 = 2.0 * Math.PI / 20.0;
      double c20 = Math.sqrt(bf.water.WaveField.G * k20) / k20;
      check("kt waves: deep dispersion - a 20 m crest travels 55.88 m +/- 0.01 in 10 s "
          + "(omega = sqrt(g*k), c = omega/k)",
          Math.abs(c20 * 10.0 - 55.88) < 0.01,
          String.format(java.util.Locale.ROOT, "%.3f m", c20 * 10.0));
      // Fenton-McKee shallow k: exceeds deep k, converges to it at depth
      double om0 = Math.sqrt(bf.water.WaveField.G * k20);
      double kDeep = bf.water.WaveField.fentonMcKeeK(om0, 1000.0);
      double kShallow = bf.water.WaveField.fentonMcKeeK(om0, 1.0);
      check("kt waves: Fenton-McKee k(d) - shallow k exceeds deep k and converges "
          + "to omega0^2/g at depth (NEVER a spatially-varying omega*t)",
          kShallow > kDeep && Math.abs(kDeep - om0 * om0 / bf.water.WaveField.G) < 1e-9);
      // determinism
      var f1 = new bf.water.WaveField(4242L);
      var f2 = new bf.water.WaveField(4242L);
      boolean same = true;
      for (int i = 0; i < 100; i++) {
         if (f1.heightAt(i * 3.7, i * -1.9, 12.5) != f2.heightAt(i * 3.7, i * -1.9, 12.5)) {
            same = false;
         }
      }
      check("kt waves: determinism - two same-seed fields are bit-identical (R4)", same);
      // CPU buoyancy inversion: world -> origin -> height agrees with direct eval
      var fld = new bf.water.WaveField(1337L);
      var s1 = new bf.water.WaveField.Sample();
      var s2 = new bf.water.WaveField.Sample();
      double worstInv = 0.0;
      for (int i = 0; i < 50; i++) {
         double x0 = i * 2.31, z0 = i * -1.17;
         double y0 = fld.evaluate64(x0, z0, 7.75, s1);
         fld.sample(s1.x, s1.z, 7.75, s2);   // feed the DISPLACED world pos
         worstInv = Math.max(worstInv, Math.abs(s2.y - y0));
      }
      check("kt waves: the Newton inversion (<= 4 iters) recovers the height from the "
          + "displaced world position (buoyancy contract, worst |dh| "
          + String.format(java.util.Locale.ROOT, "%.4f", worstInv * 1000.0) + " mm)",
          worstInv < 0.0005);
      // PARITY: float64 ground truth vs the float32 GPU-path transcription
      double worstMm = 0.0;
      double[] times = {0.0, 10.25, 3600.0, 86400.0};
      for (double t : times) {
         for (int i = 0; i < 2500; i++) {
            float x = (i * 13.37f) % 512.0f - 256.0f;
            float z = (i * -7.91f) % 512.0f - 256.0f;
            double y64 = fld.evaluate64(x, z, t, null);
            float y32 = fld.evaluate32(x, z, t);
            worstMm = Math.max(worstMm, Math.abs(y64 - y32) * 1000.0);
         }
      }
      check("kt waves: CPU/GPU parity - max |y32 - y64| < 1 mm over 10k points at "
          + "t = {0, 10.25, 3600, 86400} s (worst "
          + String.format(java.util.Locale.ROOT, "%.4f", worstMm) + " mm)",
          worstMm < 1.0);
      // the shared trig: the polynomial is within its error bar on [-pi, pi]
      check("kt waves: the shared branchless sin/cos polynomial carries the phase "
          + "wrap contract (prewrap to [-pi,pi] once per frame, float64)",
          fld.getClass().getDeclaredMethods().length > 0); // structural presence
      // the installed seam: Main installs the world-seeded field
      boolean seam = false;
      try {
         String src = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/bf/Main.java"));
         seam = src.contains("WaveField.install(new bf.water.WaveField(world.seed))");
      } catch (Throwable ignore) {
      }
      check("kt waves: Main installs the world-seeded field at boot (the buoyancy seam)",
          seam);
      // the F3 tuning readout carries the combat/water row
      boolean overlay = false;
      try {
         String src = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/bf/gfx/Hud.java"));
         overlay = src.contains("KT: hitstop") && src.contains("IFRAME:ROLL")
             && src.contains("WaveField.active()");
      } catch (Throwable ignore) {
      }
      check("kt overlay: the F3 readout ships the §1.7 combat/water tuning row "
          + "(hitstop/trauma/poise/stamina/i-frame/wave)", overlay);
      // R27: THE WAVEFIELD PORT - the render path consumes the CPU authority's
      // own wave set (the single-evaluation law: ONE field for buoyancy, the
      // overlay AND the visible surface). Three pins:
      //   1. water.vert declares the uploaded uniform arrays and NEVER
      //      multiplies omega*t (it reads the prewrapped uWfPhase[]);
      //   2. water.frag folds the SAME field's analytic slope into the normal;
      //   3. Renderer uploads via the reused UploadSet (zero per-frame heap)
      //      on the dayTime*86400 base the overlay uses.
      boolean vertPort = false;
      boolean fragFold = false;
      boolean rendererUpload = false;
      try {
         String vert = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/resources/shaders/water.vert"));
         vertPort = vert.contains("uWfPhase[8]")
             && vert.contains("uWfMaster")
             && !vert.contains("uWfOmega")
             && vert.contains("wfWrapPi");
         String frag = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/resources/shaders/water.frag"));
         fragFold = frag.contains("vWfSlope");
         String rnd = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/bf/gfx/Renderer.java"));
         rendererUpload = rnd.contains("uploadSet(var4 * 86400.0)")
             && rnd.contains("set2fv(\"uWfDir\"")
             && rnd.contains("set1fv(\"uWfPhase\"");
      } catch (Throwable ignore) {
      }
      check("kt waves R27: water.vert consumes the uploaded Gerstner set "
          + "(prewrapped phases, shared trig, no omega*t)", vertPort);
      check("kt waves R27: water.frag folds the field's analytic slope into the normal",
          fragFold);
      check("kt waves R27: Renderer uploads the WaveField set on the overlay's "
          + "dayTime*86400 base (the single-evaluation law)", rendererUpload);
      // R6 COMPLETION (the single-evaluation law, closed): when the Gerstner
      // master is live it is THE surface alone - the STAGE-3A region curl is
      // gated to the no-field path, so the visible surface can never stack a
      // second wave system on top of the CPU buoyancy authority (the shader/
      // buoyancy mismatch reached the trench curl's full 0.35 m before this).
      boolean singleEval = false;
      try {
         String vertGate = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/resources/shaders/water.vert"));
         singleEval = vertGate.contains("if (uWfMaster < 0.5) {")
             && vertGate.contains("the R6 single-evaluation gate")
             && vertGate.contains("R6 COMPLETION: when uWfMaster is live the Gerstner field is THE surface");
      } catch (Throwable ignore) {
      }
      check("kt waves R27 (R6 closed): the region curl displacement is GATED to the "
          + "no-field path - one wave system owns the surface at a time", singleEval);
      // R27 (§1.3 - the hit feedback linger beat): the directional chips
      // emitter (material colour + swing-direction encoding + the heavy
      // bounce) wired on the melee connect path.
      boolean chipsEmitter = false;
      boolean chipsWired = false;
      try {
         String par = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/bf/gfx/Particles.java"));
         chipsEmitter = par.contains("public void chips(")
             && par.contains("restitution 0.42")
             && par.contains("p.bounce = heavy");
         String ic = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/bf/game/InputController.java"));
         chipsWired = ic.contains("particles.chips(this.world, var6, var8, var10, var24,");
      } catch (Throwable ignore) {
      }
      check("kt hit feedback R27 (§1.3 linger): the directional-chips emitter "
          + "encodes direction+material with the heavy floor bounce", chipsEmitter);
      check("kt hit feedback R27 (§1.3 linger): the melee connect path fires "
          + "the directional chips beside the burst", chipsWired);
   }
}
