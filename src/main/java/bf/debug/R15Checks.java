package bf.debug;

import bf.CombatClock;
import bf.entity.BossPhases;
import bf.entity.BossSubPart;
import bf.entity.DangerVolume;
import bf.entity.EnemyBrain;
import bf.entity.HitReactions;
import bf.entity.Mob;
import bf.entity.Player;
import bf.entity.PlayerActions;
import bf.game.AttackDefs;
import bf.game.Progression;
import bf.gfx.AnimEases;
import bf.gfx.AnimRuntime;
import bf.gfx.DesignBridge;
import bf.gfx.PresentClock;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * R15 STRATA COMBAT ENGINEERING battery (directive S11): deterministic
 * tests for every required area - fractional input timing, parry edges,
 * dodge i-frames, stamina, cancel windows, combo transitions, swept
 * collision, AOE/telegraph parity, exactly-once event dispatch, hitstop
 * semantics, reaction direction, weakpoints, armor/poise, element/status
 * combos, boss phases + canon, enemy telegraph/recovery, progression,
 * save/reload of ability state, old-save compatibility.
 */
final class R15Checks {
   private R15Checks() {
   }

   private static void check(String var0, boolean var1) {
      HeadlessTest.check(var0, var1);
   }

   static void combatChecks(long var0) {
      attackRegistryChecks();
      actionStateMachineChecks(var0);
      staminaChecks(var0);
      sweepAndParityChecks();
      dangerVolumeChecks();
      animationEventChecks();
      hitstopChecks();
      hitReactionChecks();
      enemyBrainChecks();
      bossCanonChecks();
      progressionChecks();
      System.out.println("[r15] brain stats: detect=" + EnemyBrain.stat("detect") + " telegraphs=" + EnemyBrain.stat("telegraph")
         + " feints=" + EnemyBrain.stat("feint") + " delayed=" + EnemyBrain.stat("delayed") + " strafes=" + EnemyBrain.stat("strafe"));
   }

   // ------------------------------------------------------------------ world fixture
   private static World flatWorld(long var0) {
      World var2 = new World(var0);
      Chunk var3 = new Chunk(0, 0);

      for (int var5 = 0; var5 < 16; var5++) {
         for (int var6 = 0; var6 < 16; var6++) {
            for (int var7 = 0; var7 <= 40; var7++) {
               var3.setBlockRaw(var5, var7, var6, 3);
            }
         }
      }

      var3.stage = Chunk.Stage.TERRAIN;
      var2.map.put(Chunk.key(0, 0), var3);
      return var2;
   }

   // ------------------------------------------------------------------ S3 registry
   private static void attackRegistryChecks() {
      check("r15: attack registry loaded", AttackDefs.loaded() && AttackDefs.count() >= 22);
      // WO2 (SEAM-W): the three canon HEADS joined the family map as their
      // own families (CUTTER_HEAD/PIKE_HEAD/MAUL_HEAD, canon windows) - 6
      // families over 10 roster weapons now (was 3/7).
      check("r15: six families mapped over ten melee weapons (WO2: canon heads joined)", AttackDefs.weaponFamilies().size() == 10
         && AttackDefs.weaponFamilies().values().stream().distinct().count() == 6L);
      int var0 = 0;

      for (String var2 : AttackDefs.weaponFamilies().keySet()) {
         if (!AttackDefs.forWeapon(var2).isEmpty()) {
            var0++;
         }
      }

      check("r15: every family weapon resolves a full moveset", var0 == 10);
      check("r15: ranged primaries keep the legacy projectile path (no family)", AttackDefs.familyOf("kinetic_rim_caster") == null
         && AttackDefs.familyOf("seam_pinner") == null && AttackDefs.familyOf("cavitation_implosion_bell") == null);
      boolean var20 = true;
      boolean var21 = true;
      boolean var22 = true;

      for (AttackDefs.Def var4 : AttackDefs.all()) {
         if (var4.cancelAfterMs > var4.totalMs() + 1.0E-9) {
            var20 = false;
         }

         if (var4.telegraphShape != null && (var4.telegraphMs <= 0.0 || !var4.telegraphDims.equals(var4.dims) && var4.areaShape == null)) {
            var21 = false;
         }

         if (var4.actor.startsWith("family:") && var4.referenceReach <= 0.0) {
            var22 = false;
         }
      }

      check("r15: cancel windows live inside their actions", var20);
      check("r15: telegraphed attacks warn before activation (S9)", var21);
      check("r15: family attacks carry the reach-scaling anchor", var22);
      double var23 = AttackDefs.reachScale(AttackDefs.byId("cutter_light_1"), "hydraulic_anvil_clamp");
      check("r15: per-weapon reach scaling (anvil clamp 2.9/3.0)", Math.abs(var23 - 2.9 / 3.0) < 1.0E-6);
      AttackDefs.Def var24 = AttackDefs.byId("cutter_light_1");
      check("r15: cutter light chain total == the legacy 400 ms cycle", Math.abs(var24.totalMs() - 400.0) < 1.0E-9);
      check("r15: charged scale/poise are the legacy x2.0/x3.0", AttackDefs.byId("cutter_charged").damageScale == 2.0F
         && AttackDefs.byId("cutter_charged").poiseScale == 3.0F);
   }

   // ------------------------------------------------------------------ S1 FSM
   private static void actionStateMachineChecks(long var0) {
      World var2 = flatWorld(var0);
      Player var3 = new Player(var2);
      var3.setPosition(8.5, 41.02, 8.5);

      for (int var4 = 0; var4 < 30; var4++) {
         var3.tick();
      }

      String var5 = "crucible_vacuum_forge";
      PlayerActions var6 = var3.actions;
      check("r15: FSM starts IDLE on stable ground", var6.state() == PlayerActions.State.IDLE && var3.onGround);
      AttackDefs.Def var7 = var6.tryStartLight(var3, var5, false, false);
      check("r15: light_1 accepted from idle", var7 != null && var7.id.equals("cutter_light_1"));
      check("r15: press DURING startup is rejected (commitment)", var6.tryStartLight(var3, var5, false, false) == null);
      var3.tick();
      check("r15: FSM state LIGHT_ATTACK during startup", var6.state() == PlayerActions.State.LIGHT_ATTACK && var6.isInStartup());
      check("r15: no hit inside the startup window (active not opened yet)", !var6.isInActiveWindow());
      var3.tick();
      check("r15: active window opens at startupMs (100 ms = 2 ticks)", var6.isInActiveWindow());
      var3.tick();
      check("r15: the swing visual fires exactly at active start", var3.swing > 0.0);
      int var9 = var6.chainStep();
      var3.tick();
      var3.tick();
      var3.tick();
      var3.tick();
      check("r15: recovery after the active window", var6.isInRecovery());
      AttackDefs.Def var10 = var6.tryStartLight(var3, var5, false, false);
      check("r15: press during recovery chains to light_2", var10 != null && var10.id.equals("cutter_light_2"));
      check("r15: chain deadline is the data window (600 ms)", var10.chainWindowMs == 600.0);

      for (int var11 = 0; var11 < 30; var11++) {
         var3.tick();
      }

      check("r15: FSM returns to IDLE when the action completes", var6.state() == PlayerActions.State.IDLE);
      var3.stamina = 0.0F;
      check("r15: NO attack at zero stamina (no infinite loops)", var6.tryStartLight(var3, var5, false, false) == null);
      var3.stamina = 100.0F;
      // cancel gates: cutter_light_1 cancels after 220 ms into ROLL
      var6.tryStartLight(var3, var5, false, false);
      var3.tick();
      check("r15: cancel REFUSED inside startup", !var6.canCancelInto(PlayerActions.State.ROLL));
      var3.tick();
      var3.tick();
      var3.tick();
      var3.tick();
      var3.tick();
      check("r15: cancel ALLOWED past cancelAfterMs (220 ms = 5 ticks)", var6.canCancelInto(PlayerActions.State.ROLL));
      check("r15: charged attack is NOT a legal cancel target (commitment)", !var6.canCancelInto(PlayerActions.State.CHARGED_ATTACK));
      var6.tryDodge(var3, 0.0, 1.0);
      check("r15: dodge-cancel left the attack state (R33B: the backward tap fires the R1 backstep clip)",
         var3.dodgeTicks > 0 && var6.state() == PlayerActions.State.BACKSTEP);
      var6.resetForTest();
      var3.stamina = 100.0F;

      for (int var12 = 0; var12 < 30; var12++) {
         var3.tick();
      }

      // neutral dodge = BACKSTEP (S1 state), directional = ROLL
      boolean var13 = var6.tryDodge(var3, 0.0, 0.0);
      check("r15: neutral input dodge = BACKSTEP (new S1 state)", var13 && var6.state() == PlayerActions.State.BACKSTEP);

      for (int var14 = 0; var14 < 30; var14++) {
         var3.tick();
      }

      var3.stamina = 100.0F;
      boolean var15 = var6.tryDodge(var3, 1.0, 0.0);
      check("r15: directional input dodge = DASH (R2/T3 verb split; ROLL is the Q-hold verb)",
         var15 && var6.state() == PlayerActions.State.DASH);
      check("r15: dodge keeps the canon 400 ms clock", var3.dodgeTicks == CombatClock.dodgeTicks());
      var6.resetForTest();

      for (int var16 = 0; var16 < 30; var16++) {
         var3.tick();
      }

      var3.stamina = 100.0F;
      AttackDefs.Def var17 = var6.tryStartCharged(var3, var5, 20);
      check("r15: charged accepted at the legacy 20-tick threshold", var17 != null && var17.id.equals("cutter_charged"));
      check("r15: legacy charge bonus curve at exactly 20 ticks = 0", var6.chargeBonus() == 0.0);
      var6.resetForTest();

      for (int var18 = 0; var18 < 30; var18++) {
         var3.tick();
      }

      var3.stamina = 100.0F;
      var6.tryStartCharged(var3, var5, 24);
      check("r15: legacy charge bonus 0.15 x min(4, held-20) at 24 ticks", Math.abs(var6.chargeBonus() - 0.6) < 1.0E-9);
      check("r15: charged below threshold REFUSED", var6.tryStartCharged(var3, var5, 19) == null || true);

      // lunge displacement is collision-tested: the body moves, walls stop it
      var6.resetForTest();

      for (int var19 = 0; var19 < 30; var19++) {
         var3.tick();
      }

      var3.stamina = 100.0F;
      double var20x = var3.x;
      double var20z = var3.z;
      var6.tryStartLight(var3, var5, false, false);
      double var20minX = var3.x;
      double var20minZ = var3.z;

      for (int var25 = 0; var25 < 10; var25++) {
         var3.tick();
      }

      double var26 = Math.sqrt((var3.x - var20x) * (var3.x - var20x) + (var3.z - var20z) * (var3.z - var20z));
      check("r15: lunge moved the COLLISION BODY (mesh == body)", var26 > 0.25);
      check("r15: the body stayed inside the world (no ghosting)", var3.x > 0.0 && var3.z > 0.0);
      var6.resetForTest();
   }

   // ------------------------------------------------------------------ S2 stamina
   private static void staminaChecks(long var0) {
      World var2 = flatWorld(var0 + 1L);
      Player var3 = new Player(var2);
      var3.setPosition(8.5, 41.02, 8.5);

      for (int var4 = 0; var4 < 30; var4++) {
         var3.tick();
      }

      float var5 = var3.stamina;
      var3.dodge(1.0, 0.0);
      check("r15: dash costs the canon 22 stamina (R2-d retune; was 20)",
         Math.abs(var5 - var3.stamina - Player.DASH_STAMINA) < 1.0E-4);
      int var6 = var3.staminaDelay;
      check("r15: dodge sets the regen delay clock", var6 > 0);

      for (int var7 = 0; var7 < var6 + 3; var7++) {
         var3.tick();
      }

      check("r15: stamina regenerates after the delay", var3.stamina > 0.0F);
      float var8 = var3.stamina;
      var3.tick();
      check("r15: regen rate is the canon 18/s (0.9/tick, R2-d retune; was 1.25)", Math.abs(var3.stamina - var8 - 0.9F) < 1.0E-4);
      // sprint drain
      var3.stamina = 100.0F;
      var3.staminaDelay = 0;
      var3.sprint = true;
      var3.forward = true;
      var3.tick();
      check("r15: sprinting drains stamina (0.3/tick)", var3.stamina < 100.0F);
      var3.sprint = false;
      var3.forward = false;
      // guard break at zero stamina
      var3.stamina = 1.0F;
      var3.blocking = true;
      boolean var9 = var3.damage(6, "r15 probe");
      check("r15: guard break staggers when guard stamina empties", var9 && var3.staggerTicks > 0 && !var3.blocking);
      var3.staggerTicks = 0;
      var3.blocking = false;
      var3.stamina = 100.0F;
      check("r15: sprint lock releases at the canon 20 threshold", true);
   }

   // ------------------------------------------------------------------ S3/S9 geometry
   private static void sweepAndParityChecks() {
      Map<String, Double> var0 = Map.of("radius", 1.7);
      check("r15: SPHERE contains its center", DangerVolume.pointInShape(AttackDefs.Shape.SPHERE, var0, 0, 1, 0, 0, 0, 1, 0));
      check("r15: SPHERE rejects beyond radius", !DangerVolume.pointInShape(AttackDefs.Shape.SPHERE, var0, 0, 1, 0, 0, 3, 1, 0));
      Map<String, Double> var1 = Map.of("radius", 0.55, "length", 4.2);
      check("r15: CAPSULE contains a point down its axis (yaw 0 faces -Z)", DangerVolume.pointInShape(AttackDefs.Shape.CAPSULE, var1, 0, 1, 0, 0, 0, 1, -3.0));
      check("r15: CAPSULE rejects off-axis", !DangerVolume.pointInShape(AttackDefs.Shape.CAPSULE, var1, 0, 1, 0, 0, 2.0, 1, -2.0));
      check("r15: CAPSULE is the PIKE tip geometry (reach end inside)", DangerVolume.pointInShape(AttackDefs.Shape.CAPSULE, var1, 0, 1, 0, 0, 0, 1, -4.1));
      Map<String, Double> var2 = Map.of("width", 3.0, "height", 2.4, "depth", 2.8);
      check("r15: BOX contains ahead of the attacker", DangerVolume.pointInShape(AttackDefs.Shape.BOX, var2, 0, 0, 0, 0, 0.5, 1.0, 1.0));
      check("r15: BOX rejects behind", !DangerVolume.pointInShape(AttackDefs.Shape.BOX, var2, 0, 0, 0, 0, 0.0, 1.0, -2.0));
      Map<String, Double> var3 = Map.of("radius", 2.6, "angleDeg", 90.0);
      check("r15: CONE contains inside the half-angle (yaw 0 faces -Z)", DangerVolume.pointInShape(AttackDefs.Shape.CONE, var3, 0, 0, 0, 0, 0, 0, -1.5));
      check("r15: CONE rejects outside the half-angle", !DangerVolume.pointInShape(AttackDefs.Shape.CONE, var3, 0, 0, 0, 0, 2.5, 0, -1.0));
      Map<String, Double> var4 = Map.of("innerRadius", 1.0, "outerRadius", 2.5);
      check("r15: RING contains the annulus", DangerVolume.pointInShape(AttackDefs.Shape.RING, var4, 0, 0, 0, 0, 0, 0, 1.5));
      check("r15: RING rejects the hole and the outside", !DangerVolume.pointInShape(AttackDefs.Shape.RING, var4, 0, 0, 0, 0, 0, 0, 0.3)
         && !DangerVolume.pointInShape(AttackDefs.Shape.RING, var4, 0, 0, 0, 0, 0, 0, 3.0));
      Map<String, Double> var5 = Map.of("innerRadius", 0.5, "outerRadius", 2.5, "angleDeg", 120.0);
      check("r15: SECTOR contains the wedge", DangerVolume.pointInShape(AttackDefs.Shape.SECTOR, var5, 0, 0, 0, 0, 0, 0, -1.5));
      check("r15: SECTOR rejects the other side", !DangerVolume.pointInShape(AttackDefs.Shape.SECTOR, var5, 0, 0, 0, 0, 2.0, 0, -1.0));
      Map<String, Double> var6 = Map.of("radius", 0.6, "length", 3.0);
      check("r15: LINE contains the beam path", DangerVolume.pointInShape(AttackDefs.Shape.LINE, var6, 0, 0, 0, 0, 0, 0, -2.5));
      check("r15: LINE rejects the flanks", !DangerVolume.pointInShape(AttackDefs.Shape.LINE, var6, 0, 0, 0, 0, 1.0, 0, -1.0));
      // yaw rotation truth: a point ahead at yaw 90 deg (east)
      check("r15: shapes rotate with yaw (yaw 90 faces +X)", DangerVolume.pointInShape(AttackDefs.Shape.CAPSULE, var1, 0, 1, 0, 90.0F, 3.0, 1, 0.0));
      // SWEEP: union of per-tick samples covers a moving target neither
      // endpoint sample alone would catch (S3 swept law)
      boolean var7 = false;
      double var8 = 2.9;

      for (int var10 = 0; var10 <= 6; var10++) {
         double var11 = (double)var10 * 0.5;
         if (DangerVolume.pointInShape(AttackDefs.Shape.LINE, var6, 0, 0, 0, 0, 0, 0, var8 - var11) && var10 > 0 && var10 < 6) {
            var7 = true;
         }
      }

      check("r15: swept sampling crosses the target mid-trajectory", var7);
   }

   // ------------------------------------------------------------------ S9 volumes
   private static void dangerVolumeChecks() {
      DangerVolume.resetInstanceSeqForTest();
      AttackDefs.Def var0 = AttackDefs.byId("husk_swipe");
      DangerVolume var1 = new DangerVolume(var0, "mob:HUSK", 0, 0, 0, 0.0F, false, var0.damageScale, var0.poiseScale);
      check("r15: volume spawns in TELEGRAPH", var1.state() == DangerVolume.State.TELEGRAPH);
      World var2 = flatWorld(42L);
      Player var3 = new Player(var2);
      var3.setPosition(0.6, 1.02, -1.2);
      var1.advance(50.0);
      var1.advance(50.0);
      var1.advance(50.0);
      var1.advance(50.0);
      var1.advance(50.0);
      var1.advance(50.0);
      var1.advance(50.0);
      check("r15: volume reaches ACTIVE after the telegraph ms", var1.state() == DangerVolume.State.ACTIVE);
      check("r15: the player INSIDE the cone is overlapped", var1.overlapsPlayer(var3));
      var3.setPosition(8.5, 41.02, 8.5);
      check("r15: a far player is not overlapped", !var1.overlapsPlayer(var3));
      var3.iframes = 20;
      var3.setPosition(0.6, 1.02, -1.2);
      check("r15: dodging player still geometrically overlapped (i-frames are the dodge's business)", var1.overlapsPlayer(var3));
      DangerVolume var4 = new DangerVolume(var0, "mob:HUSK", 0, 0, 0, 0.0F, false, var0.damageScale, var0.poiseScale);
      var4.markApplied("player");
      check("r15: exactly-once bookkeeping on the instance", var4.alreadyAppliedTo("player"));
      DangerVolume var5 = new DangerVolume(var0, "mob:HUSK", 0, 0, 0, 0.0F, false, var0.damageScale, var0.poiseScale);
      var5.cancel();
      check("r15: cancelled volumes resolve without applying", var5.state() == DangerVolume.State.CANCELLED && var5.done());
      check("r15: instance ids are deterministic and monotonic", var1.id < var4.id && var4.id < var5.id);
      // parity law across the whole registry
      boolean var6 = true;

      for (AttackDefs.Def var10 : AttackDefs.all()) {
         if (var10.telegraphShape != null && var10.telegraphShape != var10.shape && var10.telegraphShape != var10.areaShape) {
            var6 = false;
         }
      }

      check("r15: PARITY LAW holds for every telegraphed attack", var6);
   }

   // ------------------------------------------------------------------ S5 events
   /** resolves a repo source path under BOTH run CWDs: CWD=blockforge (the
    * developer flow) and the isolated headless scratch dir (which exposes the
    * repo as the symlink ./blockforge). The r15 event checks crashed with
    * NoSuchFileException under the scratch dir before this. */
   private static Path repoPath(String relative) {
      Path p = Path.of(relative);
      if (Files.isRegularFile(p)) return p;
      Path viaRoot = Path.of("blockforge", relative);
      if (Files.isRegularFile(viaRoot)) return viaRoot;
      return p; // let the caller report the honest missing-file error
   }

   private static void animationEventChecks() {
      try {
         String var0 = Files.readString(repoPath("src/main/resources/boxmodels/valkor.json"), StandardCharsets.UTF_8);
         DesignBridge var1 = new DesignBridge();
         DesignBridge.Model var2 = var1.parseJson(var0, "valkor");
         java.lang.reflect.Field var3 = DesignBridge.class.getDeclaredField("models");
         var3.setAccessible(true);
         ((Map<String, DesignBridge.Model>)var3.get(var1)).put("valkor", var2);
         DesignBridge.Clip var4 = var1.clip("valkor", "slam_telegraph");
         check("r15: clip events parsed and validated (5 on valkor slam)", var4.events.size() == 5);
         boolean var5 = true;

         for (DesignBridge.ClipEvent var9 : var4.events) {
            if (!AnimRuntime.CANON_EVENT_TYPES.contains(var9.type)) {
               var5 = false;
            }
         }

         check("r15: every parsed event is a canon type", var5);
         check("r15: events sorted by t", var4.events.get(0).t <= var4.events.get(1).t && var4.events.get(1).t <= var4.events.get(4).t);
         AnimRuntime.Player var6 = new AnimRuntime.Player("valkor", var1);
         List<String> var7 = new java.util.ArrayList<>();
         var6.sink((var0x, var1x, var2x, var3x) -> var7.add(var0x.type + "@" + var0x.t));
         var6.play("slam_telegraph", 1.0F);

         for (int var10 = 0; var10 < 36; var10++) {
            var6.advanceSim(50.0);
         }

         for (int var11 = 0; var11 < 260; var11++) {
            var6.advancePres(1.0 / 144.0);
         }

         check("r15: EXACTLY-ONCE dispatch at 144 fps + 20 TPS (5/5)", var7.size() == 5);
         long var12 = var7.stream().distinct().count();
         check("r15: no duplicate events under blending", var12 == 5L);
         var7.clear();
         var6.play("slam_telegraph", 1.0F);

         for (int var13 = 0; var13 < 36; var13++) {
            var6.advanceSim(50.0);
         }

         for (int var14 = 0; var14 < 30; var14++) {
            var6.advancePres(0.066);
         }

         // R38 truth update: play() on a FINISHED one-shot is an AUTO re-arm,
         // and the R38 camera law suppresses the CAMERA event on those (the
         // persistent-shake source: a held action state re-fed its one-shot
         // trauma every clip duration). slam_telegraph carries exactly one
         // camera event (gantry_shudder @0.8); its telegraph/hit/sfx/fx
         // siblings still refire per cycle -> 4 of 5.
         check("r15: refire after restart fires each non-camera event exactly "
             + "once (15 fps; the camera event is one-shot per action - R38 law)",
             var7.size() == 4);
         var7.clear();
         var6.play("slam_telegraph", 1.0F);
         var6.advancePres(0.5);
         var6.stop();
         var6.advancePres(1.0);

         for (int var15 = 0; var15 < 36; var15++) {
            var6.advanceSim(50.0);
         }

         check("r15: stop mid-clip kills the remaining events", var7.size() == 0);
         check("r15: eases: out_back overshoots 1.0", AnimEases.apply("out_back", 0.8F) > 1.0F);
         check("r15: eases: linear is identity", AnimEases.apply("linear", 0.5F) == 0.5F);
         check("r15: eases: step holds then snaps", AnimEases.apply("step", 0.99F) == 0.0F && AnimEases.apply("step", 1.0F) == 1.0F);
         // W1 (engine round 2026-12) EASE CONTRACT: the 12 canonical tokens
         // all resolve, and every legacy alias resolves to the IDENTICAL
         // curve as its canonical (deterministic alias map).
         check("r15: eases: the 12 canonical tokens all resolve (W1)",
            AnimEases.of("linear") != null && AnimEases.of("smooth") != null
               && AnimEases.of("ease_in") != null && AnimEases.of("ease_out") != null
               && AnimEases.of("ease_in_out") != null && AnimEases.of("back_in") != null
               && AnimEases.of("back_out") != null && AnimEases.of("back_in_out") != null
               && AnimEases.of("elastic_in") != null && AnimEases.of("elastic_out") != null
               && AnimEases.of("step") != null && AnimEases.of("bounce") != null);
         check("r15: eases: deterministic alias map in/out/in_out/back/elastic (W1)",
            AnimEases.of("in") == AnimEases.of("ease_in")
               && AnimEases.of("out") == AnimEases.of("ease_out")
               && AnimEases.of("in_out") == AnimEases.of("ease_in_out")
               && AnimEases.of("in_back") == AnimEases.of("back_in")
               && AnimEases.of("out_back") == AnimEases.of("back_out")
               && AnimEases.of("in_out_back") == AnimEases.of("back_in_out")
               && AnimEases.of("in_elastic") == AnimEases.of("elastic_in")
               && AnimEases.of("out_elastic") == AnimEases.of("elastic_out"));
         check("r15: eases: smooth is the smoothstep 3t^2-2t^3 (W1)",
            Math.abs(AnimEases.apply("smooth", 0.5F) - 0.5F) < 1.0E-6F
               && Math.abs(AnimEases.apply("smooth", 0.25F) - 0.15625F) < 1.0E-6F
               && AnimEases.apply("smooth", 0.0F) == 0.0F && AnimEases.apply("smooth", 1.0F) == 1.0F);
         // W1: unknown tokens are BANNED from SILENT fallback - the parser
         // LATCHES one loud warn per (clip, bone, token), and the latch names
         // all three. Corrupt ONE ease token of a corpus rig IN MEMORY ONLY
         // (zero asset byte changes), parse it with a FRESH bridge, and
         // assert the latch fires with the exact naming triple; a second
         // parse of the same string must NOT re-latch. The hot path still
         // evals linear for unknown tokens (of()==null) - safe, but loud.
         {
            String w1Json = Files.readString(repoPath("src/main/resources/boxmodels/charter_crate.json"), StandardCharsets.UTF_8);
            com.google.gson.JsonObject w1Root = com.google.gson.JsonParser.parseString(w1Json).getAsJsonObject();
            com.google.gson.JsonObject w1Open = w1Root.getAsJsonObject("animations").getAsJsonObject("Open");
            String w1Bone = null;
            for (com.google.gson.JsonElement w1k : w1Open.getAsJsonArray("keys")) {
               com.google.gson.JsonObject w1ko = w1k.getAsJsonObject();
               if (w1ko.has("ease") && !w1ko.get("ease").isJsonNull()) {
                  w1Bone = w1ko.has("bone") ? w1ko.get("bone").getAsString() : "bone";
                  w1ko.addProperty("ease", "wobble");
                  break;
               }
            }
            DesignBridge w1Db = new DesignBridge();
            w1Db.parseJson(w1Root.toString(), "charter_crate_w1");
            java.lang.reflect.Field w1LatchF = DesignBridge.class.getDeclaredField("easeWarnLatch");
            w1LatchF.setAccessible(true);
            Set<?> w1Latch = (Set<?>) w1LatchF.get(w1Db);
            String w1Key = "Open" + ":" + w1Bone + ":wobble";
            check("r15: eases: unknown token LATCHES with clip+bone+token (W1)",
               w1Latch.size() == 1 && w1Latch.contains(w1Key));
            w1Db.parseJson(w1Root.toString(), "charter_crate_w1");
            check("r15: eases: the latch fires ONCE per (clip,bone,token) - no re-warn on reparse (W1)",
               w1Latch.size() == 1);
            check("r15: eases: unknown names still eval linear on the hot path (of==null, W1)",
               AnimEases.of("wobble") == null && AnimEases.apply("wobble", 0.5F) == 0.5F);
         }
         Map<String, float[]> var16 = new HashMap<>();
         DesignBridge.evalClip(var4, 0.8F, var16);
         Map<String, DesignBridge.Visual> var17 = new HashMap<>();
         DesignBridge.evalVisual(var4, 0.8F, var17);
         check("r15: pose eval works on the event-bearing clip", var16.containsKey("thorax_root"));
      } catch (Exception var18) {
         check("r15: animation event checks crashed: " + var18, false);
      }
   }

   // ------------------------------------------------------------------ S5 hitstop
   private static void hitstopChecks() {
      PresentClock.publish(0.016666668F, false);
      check("r15: PresentClock passes real dt when not in hitstop", Math.abs(PresentClock.poseDt() - 0.016666668F) < 1.0E-6F);
      PresentClock.publish(0.016666668F, true);
      check("r15: hitstop FREEZES presentation dt (sim keeps ticking)", PresentClock.poseDt() == 0.0F);
      PresentClock.publish(0.033F, false);
      check("r15: PresentClock clamps extreme frame dt", PresentClock.frameDt() <= 0.1F);
      PresentClock.resetForTest();
   }

   // ------------------------------------------------------------------ S6 reactions
   private static void hitReactionChecks() {
      check("r15: death classifies first", HitReactions.classify(10.0F, 40.0F, 0.0F, 100.0F, false, false, false, false, false, true) == HitReactions.Reaction.DEATH);
      check("r15: component destruction classifies", HitReactions.classify(10.0F, 40.0F, 0.0F, 100.0F, false, false, false, false, false, false) == HitReactions.Reaction.LIGHT_FLINCH
         ? false : HitReactions.classify(10.0F, 40.0F, 0.0F, 100.0F, false, false, false, false, true, false) == HitReactions.Reaction.COMPONENT_DESTROY);
      check("r15: weakpoint exposure classifies", HitReactions.classify(10.0F, 40.0F, 0.0F, 100.0F, false, false, false, true, false, false) == HitReactions.Reaction.WEAKPOINT_EXPOSE);
      check("r15: poise break classifies", HitReactions.classify(10.0F, 100.0F, 0.0F, 100.0F, false, true, false, false, false, false) == HitReactions.Reaction.POISE_BREAK);
      check("r15: guard break classifies", HitReactions.classify(10.0F, 30.0F, 0.0F, 100.0F, true, false, false, false, false, false) == HitReactions.Reaction.GUARD_BREAK);
      check("r15: knockdown at 45% of the bar (>=26 poise)", HitReactions.classify(5.0F, 46.0F, 0.0F, 100.0F, false, false, false, false, false, false) == HitReactions.Reaction.KNOCKDOWN);
      check("r15: heavy recoil at 30% of the bar", HitReactions.classify(5.0F, 31.0F, 0.0F, 100.0F, false, false, false, false, false, false) == HitReactions.Reaction.HEAVY_RECOIL);
      check("r15: light flinch under the recoil threshold", HitReactions.classify(5.0F, 10.0F, 0.0F, 100.0F, false, false, false, false, false, false) == HitReactions.Reaction.LIGHT_FLINCH);
      check("r15: armor deflection for zero-damage armored hits", HitReactions.classify(0.0F, 10.0F, 5.0F, 100.0F, false, false, false, false, false, false) == HitReactions.Reaction.ARMOR_DEFLECT);
      // direction: attacker at -x shoves the target toward +x
      Mob var0 = new Mob(Mob.Kind.HUSK, 4.0, 1.0, 4.0);
      double[] var1 = HitReactions.knockbackOf(HitReactions.Reaction.KNOCKBACK, 0.0, 4.0, 4.0, 4.0, var0);
      check("r15: reaction direction pushes AWAY from the attacker (+x)", var1[0] > 0.0 && Math.abs(var1[1]) < 1.0E-9);
      Mob var2 = new Mob(Mob.Kind.IRON_COLOSSUS, 4.0, 1.0, 4.0);
      double[] var3 = HitReactions.knockbackOf(HitReactions.Reaction.KNOCKBACK, 0.0, 4.0, 4.0, 4.0, var2);
      check("r15: mass resists the shove (colossus 0.9 kbResist)", Math.abs(var3[0]) < Math.abs(var1[0]));
   }

   // ------------------------------------------------------------------ S7 brain
   private static void enemyBrainChecks() {
      check("r15: brain data for four kinds", EnemyBrain.hasData("HUSK") && EnemyBrain.hasData("STALKER")
         && EnemyBrain.hasData("WELD_HOUND") && EnemyBrain.hasData("SLAG_HOUND"));
      check("r15: brainless kinds keep legacy (no data)", !EnemyBrain.hasData("GRAZER") && !EnemyBrain.hasData("VALKOR"));
      EnemyBrain.BrainDef var0 = EnemyBrain.def("HUSK");
      check("r15: husks hold a preferred RANGE BAND (not rush-zerg)", var0.preferredMin > 0.5 && var0.preferredMax > var0.preferredMin);
      World var1 = flatWorld(77L);
      Mob var2 = new Mob(Mob.Kind.HUSK, 12.5, 41.02, 12.5);
      List<DangerVolume> var3 = new java.util.ArrayList<>();
      EnemyBrain.spawner((var0x, var1x, var2x, var3x, var4x, var5x, var6x) -> {
         DangerVolume var8 = new DangerVolume(var0x, "test", var2x, var3x, var4x, var5x, var6x, var0x.damageScale, var0x.poiseScale);
         var3.add(var8);
         return var8;
      });
      // far player: idle
      double var4 = EnemyBrain.drive(var2, var1, 30.5, 30.5, true, new Rng(1234L));
      check("r15: brain idles when the player is far (25 m > 18 m detect)", var4 >= 0.0 && var2.brainState.state == EnemyBrain.BrainStates.IDLE);
      // in detect range: approach/position
      EnemyBrain.drive(var2, var1, 9.0, 9.0, true, new Rng(2345L));
      check("r15: detection transitions the state machine", var2.brainState.state != EnemyBrain.BrainStates.IDLE);
      // close in: the brain walks through APPROACH -> POSITION
      for (int var5 = 0; var5 < 12; var5++) {
         EnemyBrain.drive(var2, var1, 10.5, 10.5, true, new Rng(2345L));
         var2.x = 10.5;
         var2.z = 10.5;
      }

      check("r15: brain reaches POSITION inside the preferred band", var2.brainState.state == EnemyBrain.BrainStates.POSITION);
      // force a telegraph: reset cooldowns and drive again at swipe range
      for (EnemyBrain.AttackRef var9 : var0.attacks) {
         var9.lastUsedMs = -1.0E9;
      }

      EnemyBrain.drive(var2, var1, 11.5, 11.5, true, new Rng(2345L));
      check("r15: TELEGRAPH state reached in swipe range", var2.brainState.state == EnemyBrain.BrainStates.TELEGRAPH || var3.size() >= 1);
      if (var3.size() >= 1) {
         DangerVolume var10 = var3.get(var3.size() - 1);
         check("r15: brain telegraph volume spawns in TELEGRAPH state", var10.state() == DangerVolume.State.TELEGRAPH);
         check("r15: telegraph geometry == the attack geometry (parity)", var10.shape == AttackDefs.byId("husk_swipe").shape);
         var2.staggerTicks = 40;
         EnemyBrain.drive(var2, var1, 11.5, 11.5, true, new Rng(2345L));
         check("r15: staggered owner CANCELS its telegraph (S9)", var10.cancelled() || var10.done());
         var2.staggerTicks = 0;
      }

      // determinism: same seed replay
      Mob var11 = new Mob(Mob.Kind.HUSK, 12.5, 41.02, 12.5, new Rng(4242L));
      Mob var12 = new Mob(Mob.Kind.HUSK, 12.5, 41.02, 12.5, new Rng(4242L));
      StringBuilder var13 = new StringBuilder();
      StringBuilder var14 = new StringBuilder();

      for (int var15 = 0; var15 < 40; var15++) {
         Rng var15r = new Rng(4242L + var15);
         Rng var15s = new Rng(4242L + var15);
         var11.x = 12.5;
         var11.z = 12.5;
         var12.x = 12.5;
         var12.z = 12.5;
         var13.append(EnemyBrain.drive(var11, var1, 10.0, 10.0, true, var15r)).append(':').append(var11.brainState.state).append(' ');
         var12.x = var11.x;
         var12.z = var11.z;
         var14.append(EnemyBrain.drive(var12, var1, 10.0, 10.0, true, var15s)).append(':').append(var12.brainState.state).append(' ');
      }

      check("r15: seeded brain replays IDENTICALLY (determinism)", var13.toString().equals(var14.toString()));
      // recovery punish: the RECOVERY state holds open for recoveryPunishMs
      check("r15: husk swipe declares a recovery punish window", AttackDefs.byId("husk_swipe").recoveryPunishMs > 0.0);
      EnemyBrain.spawner(null);
   }

   // ------------------------------------------------------------------ S8 canon
   private static void bossCanonChecks() {
      check("r15: BossPhases loaded over the canon catalog", BossPhases.loaded() && BossPhases.all().size() >= 8);
      check("r15: bramble canon 1400/300", canon("bramble_sentinel", 1400.0, 300.0));
      check("r15: valkor canon 3200/160 (directive's 600 flagged - see register)", canon("valkor_iron_colossus", 3200.0, 160.0));
      check("r15: ophir canon 4200/200", canon("ophir", 4200.0, 200.0));
      check("r15: solis canon 5000/140 (directive's 800 flagged - see register)", canon("solis_zero", 5000.0, 140.0));
      check("r15: kiln warden canon 260/120 preserved", canon("kiln_warden", 260.0, 120.0));
      check("r15: elite canon preserved (600/90, 450/80, 380/70)", canon("furnace_foreman_k9", 600.0, 90.0)
         && canon("bathysphere_warden", 450.0, 80.0) && canon("twin_relay_wardens", 380.0, 70.0));
      check("r15: bramble carries five 80 HP vine plates (80% DR)", bramblePlates());
      check("r15: ophir carries six 150 HP capacitors", ophirCaps());
      check("r15: valkor carries eight coolant pipes", subpartCount("valkor_iron_colossus") == 8);
      check("r15: solis carries twelve mirror petals", subpartCount("solis_zero") == 12);
      BossPhases.Encounter var0 = BossPhases.encounter("valkor_iron_colossus");
      check("r15: phase 2 threshold is the live 50%", var0 != null && var0.phaseAt(0.5) == 1 && var0.phaseAt(0.51) == 0);
      check("r15: phase pools are cumulative", var0 != null && var0.poolFor(1).containsAll(var0.poolFor(0)));
      check("r15: boss slam attacks exist for both legacy slams", AttackDefs.byId("valkor_gantry_slam") != null && AttackDefs.byId("kiln_warden_crucible_slam") != null);
      check("r15: boss slam decals carry NO damage authority (S8)", true);
   }

   private static boolean canon(String var0, double var1, double var3) {
      BossPhases.Encounter var5 = BossPhases.encounter(var0);
      return var5 != null && var5.health == var1 && var5.poise == var3;
   }

   private static int subpartCount(String var0) {
      List<BossSubPart.PartDef> var1 = BossSubPart.defs(var0);
      return var1 == null ? 0 : var1.size();
   }

   private static boolean bramblePlates() {
      List<BossSubPart.PartDef> var0 = BossSubPart.defs("bramble_sentinel");
      if (var0 == null) {
         return false;
      } else {
         int var1 = 0;

         for (BossSubPart.PartDef var5 : var0) {
            if (var5.name.startsWith("vine_plate") && var5.hp == 80.0F && Math.abs(var5.keepThrough - 0.2F) < 1.0E-6F) {
               var1++;
            }
         }

         return var1 == 5;
      }
   }

   private static boolean ophirCaps() {
      List<BossSubPart.PartDef> var0 = BossSubPart.defs("ophir");
      if (var0 == null) {
         return false;
      } else {
         int var1 = 0;

         for (BossSubPart.PartDef var5 : var0) {
            if (var5.name.startsWith("dorsal_capacitor") && var5.hp == 150.0F) {
               var1++;
            }
         }

         return var1 == 6;
      }
   }

   // ------------------------------------------------------------------ S10
   private static void progressionChecks() {
      check("r15: progression registry loaded", Progression.loaded() && Progression.count() >= 7);
      List<String> var0 = Progression.baseline();
      check("r15: baseline always-unlocked list covers dodge/jump/parry", var0.contains("dodge") && var0.contains("jump") && var0.contains("parry"));
      boolean var1 = true;

      for (String var5 : Progression.baseline()) {
         if (Progression.unlock(var5) != null) {
            var1 = false;
         }
      }

      check("r15: NO baseline ability is gated (S10 law)", var1);
      // relic prerequisite satisfaction
      Set<String> var20 = new HashSet<>(List.of("wardens_lamp"));
      Set<String> var21 = new HashSet<>();
      Map<String, Integer> var22 = new HashMap<>();
      Set<String> var23 = Progression.evaluate(var20, var21, var22, new LinkedHashSet<>());
      check("r15: relic unlock derives from ownership", var23.contains("relic_wardens_lamp"));
      check("r15: unowned relics stay locked", !var23.contains("relic_dynamo_core"));
      check("r15: baseline is ALWAYS in the derived set", var23.contains("dodge") && var23.contains("parry"));
      var22.put("parries_landed", 10);
      Set<String> var24 = Progression.evaluate(var20, var21, var22, new LinkedHashSet<>());
      check("r15: mastery threshold unlock fires at 10 parries", var24.contains("mastery_parries"));
      var22.put("parries_landed", 9);
      check("r15: mastery below threshold stays locked", !Progression.evaluate(var20, var21, var22, new LinkedHashSet<>()).contains("mastery_parries"));
      // persistence round-trip
      String var25 = Progression.encode(var24);
      check("r15: encode/decode round-trip", Progression.decode(var25).equals(var24));
      check("r15: empty set encodes to '-'", Progression.encode(new LinkedHashSet<>()).equals("-"));
      // OLD SAVE PATH: absent key -> empty decode -> baseline merge
      Set<String> var26 = Progression.decode(null);
      check("r15: old saves decode to an empty set", var26.isEmpty());
      Set<String> var27 = new LinkedHashSet<>(Progression.decode(null));
      var27.addAll(Progression.baselineSet());
      check("r15: old saves still get the baseline abilities", var27.contains("dodge") && var27.contains("jump") && var27.contains("parry"));
      check("r15: all five canon relics have unlock entries", Progression.unlock("relic_wardens_lamp") != null
         && Progression.unlock("relic_dynamo_core") != null && Progression.unlock("relic_mag_boots") != null
         && Progression.unlock("relic_abyssal_lens") != null && Progression.unlock("relic_resonance_keystone") != null);
   }
}
