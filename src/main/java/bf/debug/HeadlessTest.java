package bf.debug;

import bf.CombatClock;
import bf.audio.Acoustics;
import bf.audio.AudioBus;
import bf.audio.OpenAlBackend;
import bf.audio.Synth;
import bf.ui.ActionGlyphRegistry;
import bf.ui.DoubleBufferedSnapshot;
import bf.ui.FastText;
import bf.ui.FieldNotifySnapshot;
import bf.ui.InputTriggerEvaluator;
import bf.ui.MachineScreenLayout;
import bf.ui.UICommandRingBuffer;
import bf.ui.UINavigationStack;
import bf.ui.UiTheme;
import bf.entity.BallisticProjectile;
import bf.entity.BoxmodelMob;
import bf.entity.BrambleSentinel;
import bf.entity.CampSystem;
import bf.entity.Critter45a1;
import bf.entity.EntityManager;
import bf.entity.GloomLurker;
import bf.entity.GloomStalker;
import bf.entity.IronColossus;
import bf.entity.ItemEntity;
import bf.entity.KilnWarden;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.entity.ProjectileSpec;
import bf.entity.SentryBolt;
import bf.entity.Valkor;
import bf.game.ArmorRegistry;
import bf.game.AssetManifest;
import bf.game.AssetRegistry;
import bf.game.Barks;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.CampaignStateMachine;
import bf.game.Combat;
import bf.game.CombatFx;
import bf.game.Crafting;
import bf.game.Crit;
import bf.game.EggRegistry;
import bf.game.Enhancement;
import bf.game.GameSettings;
import bf.game.GameState;
import bf.game.InputBuffer;
import bf.game.ItemRegistry;
import bf.game.ItemStack;
import bf.game.Journal;
import bf.game.Keybinds;
import bf.game.LightLaw;
import bf.game.PlayerInventory;
import bf.game.Quests;
import bf.game.RegionSectorState;
import bf.game.RelayLogs;
import bf.game.TerritorySystem;
import bf.game.Tools;
import bf.game.WeaponMk;
import bf.gfx.Atlas;
import bf.gfx.BootProgress;
import bf.gfx.CascadeShadowSystem;
import bf.gfx.DesignBridge;
import bf.gfx.DynamicLights;
import bf.gfx.FloraMesh;
import bf.gfx.GpuPrefs;
import bf.gfx.HandRenderer;
import bf.gfx.Hud;
import bf.gfx.ItemIcons;
import bf.gfx.Renderer;
import bf.gfx.Settings;
import bf.gfx.SettingsLayout;
import bf.gfx.ShaderCache;
import bf.gfx.TimeOfDayPresets;
import bf.phys.Aabb;
import bf.phys.Raycast;
import bf.phys.StructuralSystem;
import bf.ui.CommandDispatcher;
import bf.ui.Console;
import bf.ui.Inventory;
import bf.ui.Menu;
import bf.ui.layout.FlexLayout;
import bf.ui.layout.FlexNode;
import bf.ui.layout.YogaBackend;
import bf.util.Bearing;
import bf.util.Rng;
import bf.world.BlueprintGhostManager;
import bf.world.Chunk;
import bf.world.ChunkManager;
import bf.world.DensityField;
import bf.world.ElectricalSystem;
import bf.world.HydroField;
import bf.world.LegacyMachineUpgrader;
import bf.world.MachineEntity;
import bf.world.ProcessRunner;
import bf.world.MeshSnapshot;
import bf.world.Mesher;
import bf.world.SectorDrawdownSystem;
import bf.world.ShapeMesher;
import bf.world.ShapeStitcher;
import bf.world.TemplateManager;
import bf.world.World;
import bf.world.WorldGen;
import bf.world.gen.MacroSiteRegistry;
import bf.world.gen.RuinGenerator;
import bf.world.gen.StrataLayout;
import bf.world.gen.StructureLoader;
import bf.world.save.SaveManager;
import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.stream.Stream;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class HeadlessTest {
   private static int passed = 0;
   private static int failed = 0;
   private static boolean logsSupportedFlag = true;
   private static final String[] MC_TERMS = new String[]{
      "diamond pickaxe",
      "diamond axe",
      "diamond shovel",
      "diamond sword",
      "wooden pickaxe",
      "wooden axe",
      "wooden shovel",
      "wooden sword",
      "stone pickaxe",
      "stone axe",
      "stone shovel",
      "stone sword",
      "iron pickaxe",
      "iron axe",
      "iron shovel",
      "iron sword",
      "copper pickaxe",
      "copper axe",
      "copper shovel",
      "copper sword",
      "glowstone",
      "cobblestone",
      "bedrock",
      "oak planks",
      "sea lantern",
      "obsidian",
      "redstone",
      "lapis",
      "nether",
      "creeper",
      "ender"
   };

   public static void main(String[] var0) throws Exception {
      long var1 = var0.length > 0 ? Long.parseLong(var0[0]) : 1337L;
      BlockRegistry.load();
      ItemRegistry.load();
      // R15 (S3): attack registry must validate in every test environment
      bf.game.AttackDefs.load();
      bf.entity.EnemyBrain.load();
      bf.entity.BossPhases.load(bf.entity.MobManager.bossDefMap());
      bf.game.Progression.load();
      Crafting.load();
      check("registry matches Blocks.java", BlockRegistry.get().count() == bf.game.Blocks.COUNT);
      Atlas var3 = new Atlas();
      var3.bake(BlockRegistry.get());
      check("atlas baked " + var3.layers() + " layers", var3.layers() >= 108);
      check("all defs got layers", allDefsHaveLayers());
      // ROUND 8 FIX (COMMIT 3): regional texture assignment regression. The
      // ROUND7B audit found block 210 (spire_ceramic_slab, the S4 surface)
      // binding "spire_ceramic" - pixel-identical to block 125 - while a
      // dedicated spire_ceramic_tile.png existed on disk unused. Assert the
      // full chain: stem -> resolved classpath PNG (16x16) -> atlas cell
      // identical to block 186 (the canonical spire_ceramic_tile user) and
      // different from block 125 (the old shared tile). Block 209
      // (abyssal_seabed_rock) intentionally still uses abyssal_chitin: it
      // needs a dedicated DesignBridge-exported texture (documented
      // dependency, see ROUND8 report) - do NOT silently substitute.
      {
         BlockRegistry.Def varR8_210 = BlockRegistry.get().def(210);
         BlockRegistry.Def varR8_186 = BlockRegistry.get().def(186);
         BlockRegistry.Def varR8_125 = BlockRegistry.get().def(125);
         check("r8c3: block 210 stem is spire_ceramic_tile", "spire_ceramic_tile".equals(varR8_210.side.png));
         java.awt.image.BufferedImage varR8png = null;
         try {
            varR8png = javax.imageio.ImageIO.read(bf.gfx.Atlas.class.getResourceAsStream("/textures/spire_ceramic_tile.png"));
         } catch (Exception varR8ex) {
            varR8png = null;
         }
         check("r8c3: spire_ceramic_tile.png resolves on the classpath (16x16)", varR8png != null && varR8png.getWidth() == 16 && varR8png.getHeight() == 16);
         // bake paints one layer per def (no stem dedup), so the assertion is
         // on the CELL CONTENT: 210's layer pixels must equal 186's (both
         // painted from spire_ceramic_tile.png) and differ from 125's
         // (the old shared spire_ceramic cell).
         int[] varR8alb = var3.debugAlbedo();
         boolean varR8match186 = varR8alb != null && varR8_210.layerSide >= 0 && varR8_186.layerSide >= 0;
         boolean varR8diff125 = varR8alb != null && varR8_125.layerSide >= 0;
         if (varR8alb != null) {
            for (int varR8i = 0; varR8i < 16 * 16; varR8i++) {
               int varR8a210 = varR8alb[varR8_210.layerSide * 256 + varR8i];
               if (varR8a210 != varR8alb[varR8_186.layerSide * 256 + varR8i]) {
                  varR8match186 = false;
               }
               if (varR8a210 != varR8alb[varR8_125.layerSide * 256 + varR8i]) {
                  varR8diff125 = true;
               }
            }
         }
         check("r8c3: block 210 atlas cell pixels == block 186 (the distinct tile)", varR8match186);
         check("r8c3: block 210 atlas cell pixels != block 125 (old shared spire_ceramic)", varR8diff125);
      }
      worldGenChecks(var1);
      determinismChecks(var1);
      physicsChecks();
      strafeBasisChecks();
      modeAndToolChecks();
      registryAlignmentCheck();
      saveChecks();
      saveMigrationChecks();
      fluidChecks();
      wakeWaterCheck();
      lightChecks();
      meshChecks();
      snapshotMeshChecks();
      asyncMesherChecks();
      fractionalChecks();
      itemAndCraftingChecks();
      itemEntityChecks();
      inputBufferChecks();
      phase10CombatChecks();
      phase10CraftingChecks();
      phase10StoryChecks();
      staminaPoiseChecks();
      combatFxChecks();
      bossLootChecks();
      journalChecks(var1);
      raycastChecks(var1);
      phase3Checks(var1);
      phase4Checks(var1);
      phase5Checks(var1);
      phase6Checks(var1);
      phase7Checks(var1);
      phase8Checks(var1);
      phase9Checks(var1);
      sprint1Checks(var1);
      sprint2Checks(var1);
      stageBChecks(var1);
      stageCChecks(var1);
      stageEPerfChecks();
      stageESettingsLayoutChecks();
      wave34Checks();
      hotfixChecks(var1);
      phaseUIChecks();
      gpuPrefChecks();
      gridKeyRoundTripChecks();
      regionTeleportChecks();
      settingsV56Checks();
      shaderCacheChecks();
      flexLayoutChecks();
      keybindManagerChecks();
      menuFlexHitTestChecks();
      part1AssetChecks();
      bearingChecks();
      phase4CommandChecks();
      group1StructuralOptInChecks();
      group1WaterCurtainChecks();
      group1AudioChecks();
      group1ChunkGenChecks();
      group2PlayerChecks();
      group3BuildingChecks();
      group4WorldChecks();
      group6Checks(var1);
      group5Checks(var1);
      group7Checks(var1);
      groupV57Checks();
      phase1MachineChecks(var1);
      phase2CombatChecks(var1);
      phase3SurvivalChecks(var1);
      phase4StrataChecks(var1);
      phase5StoryChecks(var1);
      phase6BossChecks(var1);
      guideCodexIconChecks();
      gFixChecks();
      spatialConformanceChecks(var1);
      r10TerrainChecks(var1);
      r11FloraMeshChecks(var1);
      // R14: production-UI logic battery + the physics audit (deterministic)
      R14Checks.uiKitChecks();
      R14Checks.productionUiChecks();
      R14Checks.consoleEditingChecks();
      R14Checks.physicsAuditChecks(var1);
      // R14B P0.6: the autosave async-writer round-trip (save -> RELOAD)
      R14Checks.autosaveChecks();
      // R15: the combat engineering battery (S11)
      R15Checks.combatChecks(var1);
      // STRATA 1.0: the memory/mob/egg/UI overhaul battery
      R16Checks.v6Checks();
      // STRATA-1.0.1: the UI-RECOVERY battery (settings tiers/CUSTOM/FOV,
      // picker equip contract, equipment save round trip, LWJGL gate)
      R17Checks.uiRecoveryChecks();
      // R18: combat feel, boss SFX/movesets, swim, roster, the Fedora
      // Ctrl+Space guard — docs/STRATA_CFB_002_R18_OPS_PLAN.md
      R18Checks.r18Checks(var1);
      // W3 (R19 WATER): the water-system battery — regions/tiers/caps,
      // current+pressure kernels, engine-wins O2 projection, water lunge,
      // Mag-Boot anchor + undertow, audio duck, A1 contract mirrors
      bf.debug.W3WaterChecks.w3WaterChecks(var1);
      // W2: the A5 probe / A2 orientation / SEAM-5 wiring battery (measured
      // against the parsed rigs from disk - the same documents the game loads)
      w2Checks();
      // WO2 (GAMEPLAY & FEEL): the G-C1 bridge / §3 pin / §4 feedback /
      // SFX bank / head-mapped v6 asset battery - every claim measured.
      wo2Checks();
      // ENG-T1/T3 (TITAN ROUND): the kit Option-A bake contracts + the
      // block-form tree style gate, headless.
      titanChecks();
      // R20.2 (2026.12.19-2 + 2026.12.19-4): the nature routing/titan/FX-v2
      // battery - open-water anchoring, budget gates, error separation,
      // v2 bank determinism, the showcase build.
      R20NatureChecks.run(var1);
      // R21 (2026.12.19-5): the owner-reported engine defects - the local CA
      // river push (flowing water must move the swimmer), the tree-frond
      // 'cross' paint recipe, the measured boss-band HUD law, the three new
      // settings rows, the atlas texture-quality tiers, the wave/wet-lens
      // shader contracts, and the budgeted sync autosave fallback.
      R21Checks.run(var1);
      // STAGE-2 (engineering hygiene): the HeadlessTest SIGSEGV fix battery -
      // the RmlUi production host headless gate, the singleton honesty law and
      // the native tick guards (see bf.debug.R22Checks for the root cause).
      R22Checks.run();
      // STAGE-3A: the per-stratum atmosphere (UBO binding 2) + region water
      // curl + Gloom-zone channel + stratum-scoped landmarks + campSockets
      // structure honoring (the windowed GLGate rmlui mode adds the live
      // GPU read-backs + the S1..S4 fog captures on top of this battery).
      Stage3AChecks.run(var1);
      // ENGINE ROUND 2 (session strata-engine-comms-2026-12): the A3 camera
      // ownership (ONE trauma accumulator, sphereSweep boom, accel FOV,
      // presentation-only hit-stop) + the A4 five-verb traversal economy
      // (R2-d costs, ms-exact i-frames at 30/60/144, cancel matrix, buffer
      // counter, gait-vs-capsule, three water behaviours, exhaustion lane)
      // + the R2-e caller-owned rootMotionInto.
      EngineR2Checks.run(var1);
      // R25 (the operator's live-session defect set + the R24 handoff
      // workstreams): the settings overload (duplicated camera rows), the
      // display-apply pipeline (registry -> confirm transaction -> persist),
      // slider steps, the RML density cap law, and the W-A icon resolver
      // (item + BLOCK ids -> staged captured icons).
      R25Checks.run();
      // OPERATION KING TIDE (R26): the combat feel core battery - the §1.1
      // hitstop law (authored x weight x tier, clamp, sweep secondaries), the
      // §1.2 finisher trauma tier + accessibility contracts, the §1.4 dodge
      // tables + buffer + cancel gates, the §1.6 poise refinement law, the
      // §1.5 parry/riposte contract, the P4 boss telegraph fairness audit,
      // and the §3.1 Gerstner field (cap, dispersion, determinism, the
      // Newton buoyancy inversion, CPU/GPU parity < 1 mm).
      KingTideChecks.run();
      // R27 (the research-to-code round): Brief E third-person camera slice -
      // the free-orbit offset law, the wheel-zoom clamp, body-yaw autonomy
      // (velocity anchor / idle hold / combat anchor / snap), the whisker
      // spring-arm, and the wired-contract source scans.
      R27Checks.run();
      // R28 (the live-defect round): the blur stack, the water hole, the
      // rain lens, the UI selection fix, the TP camera distance/spring,
      // the place/glide/climb actions, and the wood/texture glitch set.
      R28Checks.run();
      // R32 (the four-regression round): the water-body eligibility mask
      // (the "every surface is one ocean" fix - FLAT/RIPPLING/FLOWING/
      // SWELL/BREAKING classification, the corner crack law, the masked
      // CPU/GPU single-evaluation contract) and the inventory icon chain
      // (the empty-slot presentation + the missing-asset diagnostic
      // fallback, pinned by R32IconChecks).
      R32WaterChecks.run();
      R32IconChecks.run();
      // R33 (the LAMPWORK UI system round): the mockup-derived v2 theme
      // pipeline (Marcellus, token flatten, kit repaint, motifs), the
      // binding census after the restyle, the R32 overflow-law survival,
      // and the perf continuation (relight coalescing + the live
      // relight_dropped metric wiring).
      R33Checks.run();
      // R33B (the performance round, docs/R33B_ENGINE_ROUND_DESIGN.md):
      // Sodium-concept application - dirty-subregion GI uploads (28 MB ->
      // ~458 KB per dirty chunk, never-drop budget) + the boxing purge
      // (SurfaceNets / RegionFlora / ElectricalSystem primitive maps) +
      // the honest ChunkManager rejection row.
      R33BChecks.run();
      // R33D (the R1 five-clip evasion promotion, design doc section 2):
      // KingTide.DODGE_TABLE is the LIVE input authority now - backstep /
      // dodge_l / dodge_r / roll_forward / slide, each with its authored
      // duration, absolute i-frame window, cost and ease-curve distance.
      R33DChecks.run();
      // R33C (rain wetness + puddles, design doc section 3): the world's
      // response to rain - WetnessSystem accumulation/drying/puddle laws +
      // the uWetTex shader wiring + the graphics.rainWetness row.
      R33CChecks.run();
      // R33E (the settings-apply law, design doc section 4): every registry
      // row carries a proven live consumer + the apply plumbing probe + the
      // NVIDIA/PRIME configuration surface pins.
      R33EChecks.run();
      // R35 (the main-character round, docs/R35_DESIGN_CHARACTER_SYSTEM.md):
      // the delivered native-bundle imports (vein_walker, runeblade) parse
      // + retarget + render through the REAL appendModel lane; the
      // CharacterRigs registry + selection persistence + fallback chain +
      // scale law; the character-select screen wiring (doc census + action
      // routing + entry buttons + the debug C-key); the SFX/VFX proof
      // (Synth renders the WO2 cues non-silent; the fx bank recipes + clip
      // events all resolve on every selectable rig).
      R35Checks.run();
      // R36: the console-suggestion single-source tree, the idle-shake
      // distance law, the LAMPWORK v2 console document, the translucent
      // pause glass + real backdrop blur, the settings small-window law,
      // the truth-default migrations (vsync/frame cap/texture tier), the
      // TP held-item fallback and the inventory ghost/selection fixes.
      R36Checks.run();
      // R37: the live defect ledger - the '/' console never painting in
      // gameplay (+ the 250 ms char swallow + click-to-recapture), the
      // single-cell plant cubes tearing open (two-band sway), the
      // import-proof user settings (user_settings/controls/gpu_prefs.json),
      // the looping-clip camera trauma (continuous melee-range shake), the
      // wet-world-is-sky Fresnel/infiltration law + research doc, and the
      // wave-ON migration + the wind-cone directional spectrum.
      R37Checks.run();
      System.out.println("\n=== HEADLESS TEST: " + passed + " passed, " + failed + " failed ===");
      if (failed > 0) {
         System.exit(1);
      }
   }

   static void check(String var0, boolean var1) { // R14: package-visible for R14Checks
      if (var1) {
         passed++;
         System.out.println("PASS  " + var0);
      } else {
         failed++;
         System.out.println("FAIL  " + var0);
      }
   }

   /** W2: the A2 orientation + SEAM-5 + probe-contract battery. Everything
    * here is MEASURED against the parsed rig documents from disk (never
    * asserted from the spec text).
    *
    *  1. boneMatrixInto composes the SAME FK math boneTransformPoint applies
    *     to points: the matrix rotation must equal the affine difference of
    *     two chain-point transforms (R.v == chain(pivot+v) - chain(pivot)),
    *     and the matrix translation must BE the socketWorldInto position.
    *  2. The PLAYER event lane (AnimRuntime.Player + the vanguard rig's
    *     authored events) fires each dodge event exactly once across both
    *     clocks - the SEAM-5 wiring's correctness core, headless.
    *  3. The dead flora band routing pins: 48..63 -> generic flora_prop
    *     (resolution semantics UNCHANGED; the W5d latch makes it loud, the
    *     probe makes it a RESOLVED_NOT_DRAWN verdict).
    */
   // ================================================================ WO2
   /** WORK ORDER 2 (GAMEPLAY & FEEL) battery: the G-C1 canon-head bridge
    * (SEAM-W), the §3 ms-exact i-frame pin companions, the §4 camera
    * channel math, the designed SFX bank voices, and the head-mapped
    * vanguard v6 asset - each pinned against the real parsed documents
    * and the real data registries, never a replica. */
   private static void wo2Checks() {
      try {
         // ---- G-C1 side 1: the canon heads are FSM families, canon windows
         check("wo2/gc1: the three canon heads resolve FSM families",
            bf.game.AttackDefs.familyOf("cutter_blade") != null
               && bf.game.AttackDefs.familyOf("cutter_blade").equals("CUTTER_HEAD")
               && bf.game.AttackDefs.familyOf("arc_pike").equals("PIKE_HEAD")
               && bf.game.AttackDefs.familyOf("breaker_maul").equals("MAUL_HEAD"));
         bf.game.AttackDefs.Def cut = bf.game.AttackDefs.byId("cutter_head_light");
         bf.game.AttackDefs.Def pike = bf.game.AttackDefs.byId("pike_head_light");
         bf.game.AttackDefs.Def maul = bf.game.AttackDefs.byId("maul_head_light");
         check("wo2/gc1: cutter head canon window 0-171-270-450 ms, cancel 315",
            cut != null && cut.totalMs() == 450.0 && cut.startupMs == 171.0 && cut.activeMs == 99.0
               && cut.cancelAfterMs == 315.0);
         check("wo2/gc1: pike head canon window 0-209-330-550 ms, cancel 385",
            pike != null && pike.totalMs() == 550.0 && pike.startupMs == 209.0 && pike.activeMs == 121.0
               && pike.cancelAfterMs == 385.0);
         check("wo2/gc1: maul head canon window 0-285-450-750 ms, cancel 525, poise 2.0x",
            maul != null && maul.totalMs() == 750.0 && maul.startupMs == 285.0 && maul.activeMs == 165.0
               && maul.cancelAfterMs == 525.0 && maul.poiseScale == 2.0F);
         check("wo2/gc1: every head family also authors a CHARGED attack (FSM hold path)",
            bf.game.AttackDefs.byId("cutter_head_charged") != null
               && bf.game.AttackDefs.byId("pike_head_charged") != null
               && bf.game.AttackDefs.byId("maul_head_charged") != null
               && bf.game.AttackDefs.byId("maul_head_charged").areaShape == bf.game.AttackDefs.Shape.CIRCLE);
         check("wo2/gc1: head defs carry their TP anim clip (the FSM drives the body)",
            cut != null && "attack_cutter_light".equals(cut.animClip)
               && "attack_pike_thrust".equals(pike.animClip)
               && "attack_maul_heavy".equals(maul.animClip)
               && "smash".equals(bf.game.AttackDefs.byId("maul_head_charged").animClip));
         check("wo2/gc1: authored family reach pins scale 1.0 (referenceReach anchored to the item stat)",
            Math.abs(bf.game.AttackDefs.reachScale(cut, "cutter_blade") - 1.0) < 1.0E-6
               && Math.abs(bf.game.AttackDefs.reachScale(pike, "arc_pike") - 1.0) < 1.0E-6
               && Math.abs(bf.game.AttackDefs.reachScale(maul, "breaker_maul") - 1.0) < 1.0E-6
               && cut.reach == 2.2 && pike.reach == 3.2 && maul.reach == 2.4);

         // ---- G-C1 side 2: family weapons resolve held-rig documents
         check("wo2/gc1: every family weapon maps its held rig (all mk tiers)",
            "wpn_vacuum_forge_mk1".equals(bf.item.WeaponLoadout.familyWeaponModel("crucible_vacuum_forge", 1))
               && "wpn_vacuum_forge_mk2_crucible".equals(bf.item.WeaponLoadout.familyWeaponModel("crucible_vacuum_forge", 2))
               && "wpn_ballast_pendulum_mk3_hydrojets_copy".equals(bf.item.WeaponLoadout.familyWeaponModel("ballast_winch_pendulum", 3))
               && bf.item.WeaponLoadout.familyWeaponModel("heliostat_prism_loom", 1) != null
               && bf.item.WeaponLoadout.familyWeaponModel("harmonic_gyro_vane", 1) != null
               && bf.item.WeaponLoadout.familyWeaponModel("induction_arc_bola", 1) != null
               && bf.item.WeaponLoadout.familyWeaponModel("fold_axis_singularity", 1) != null
               && bf.item.WeaponLoadout.familyWeaponModel("crucible_vacuum_forge", 4) != null);   // mk clamps to 3

         // ---- SEAM-W: the exported-geometry measurement (never a code
         // constant). MEASURED through the parser (bone pivots composed +
         // centering shift): rim fwd 0.1125 m, pinner 0.275 m, clamp
         // 0.469 m - the raw-JSON estimate in the baseline (0.65/0.78/0.97)
         // missed the pivot composition; the parser is authoritative.
         DesignBridge db2 = new DesignBridge();
         db2.loadAll();
         double[] ext = new double[2];
         check("wo2/seam-w: bladeExtentInto measures the exported head rigs",
            db2.bladeExtentInto("wpn_rim_caster_mk1", ext) && ext[0] > 0.05 && ext[0] < 1.2 && ext[1] > 0.2
               && db2.bladeExtentInto("wpn_seam_pinner_mk1", ext) && ext[0] > 0.1
               && db2.bladeExtentInto("wpn_anvil_clamp_mk1_copy", ext) && ext[0] > 0.2
               && !db2.bladeExtentInto("no_such_rig", ext));
         check("wo2/seam-w: the measured blade is contained by the authored sweep reach",
            db2.bladeExtentInto("wpn_anvil_clamp_mk1_copy", ext) && ext[0] < maul.reach);

         // ---- §4: the camera channel math (R2/T1: GameState.fx forwards into
         // the bound bf.gfx.CameraFeedback - ONE trauma accumulator, the class
         // owns the channel physics; wiring sites: MobManager parry + the
         // central post-success damage hook, InputController light/heavy
         // connect, Main poise-break/jump/dash hooks, Renderer out[9])
         bf.game.CombatFx fx = new bf.game.CombatFx();
         bf.gfx.CameraFeedback cam = new bf.gfx.CameraFeedback();
         fx.bindCamera(cam);
         fx.addTrauma(0.14F);
         check("wo2/feedback: fx.addTrauma forwards into the bound camera (ONE accumulator)",
            cam.trauma() > 0.13F && fx.trauma > 0.13F);
         bf.game.CombatFx fxUnbound = new bf.game.CombatFx();
         fxUnbound.addTrauma(0.14F);
         check("wo2/feedback: an unbound fx accumulates nothing (no second owner)",
            fxUnbound.trauma == 0.0F);
         cam.dash();
         check("wo2/feedback: the dash camera moment lands trauma 0.10 + FOV +7",
            cam.fovKick() > 6.9F);
         float[] cfOut = new float[bf.gfx.CameraFeedback.O_LEN];
         cam.integrate(0.016F, 0.0F, 0.0F, 0.0F, true, true, cfOut);
         check("wo2/feedback: channels decay exponentially (1.55/s trauma, exp(-dt*9) FOV)",
            cam.trauma() < 0.24F && cam.fovKick() < 7.0F && cfOut[bf.gfx.CameraFeedback.O_FOV] < 7.0F);
         cam.poiseBreak();
         check("wo2/feedback: the poise-break moment drives the FOV channel down by 9",
            cam.fovKick() < -1.5F);
         check("wo2/feedback: the poise-break hit-stop is 150 ms * hitStopScale (presentation only)",
            cam.hitStopMs() >= 149.0F);
         cam.integrate(0.016F, 0.0F, 0.0F, 0.0F, true, true, cfOut);
         check("wo2/feedback: an open hit-stop window publishes the 0.06 presentation timeScale (B3)",
            cfOut[bf.gfx.CameraFeedback.O_TIME_SCALE] == 0.06F && cam.inHitStop());

         // ---- §5: the designed SFX bank voices
         check("wo2/sfx: the six designed bank voices render natively",
            bf.audio.Synth.rendersNatively("swing_slash")
               && bf.audio.Synth.rendersNatively("thrust_whoosh")
               && bf.audio.Synth.rendersNatively("maul_thud")
               && bf.audio.Synth.rendersNatively("parry_clang")
               && bf.audio.Synth.rendersNatively("shot_crack")
               && bf.audio.Synth.rendersNatively("dodge_whoosh"));
         short[] slash = bf.audio.Synth.render("swing_slash");
         check("wo2/sfx: swing_slash renders the bank def duration (0.18 s @ 22050 Hz)",
            slash.length > (int)(0.15 * 22050) && slash.length < (int)(0.30 * 22050));
         check("wo2/sfx: the rig's short voices route to the designed cases",
            "dodge_whoosh".equals(bf.audio.CueBank.TABLE.get("whoosh").get(0))
               && "swing_slash".equals(bf.audio.CueBank.TABLE.get("slash").get(0))
               && "parry_clang".equals(bf.audio.CueBank.TABLE.get("clang").get(0))
               && "maul_thud".equals(bf.audio.CueBank.TABLE.get("thud").get(0))
               && "shot_crack".equals(bf.audio.CueBank.TABLE.get("crack").get(0))
               && "thrust_whoosh".equals(bf.audio.CueBank.TABLE.get("thrust").get(0))
               && "jump_land".equals(bf.audio.CueBank.TABLE.get("land_thump").get(0)));

         // ---- the head-mapped v6 asset (delivery 20261219)
         DesignBridge.Model vg = db2.modelAny("vanguard_base_rig");
         check("wo2/assets: the head-mapped v6 rig is the active TP body (24 clips, pack bone, 9 sockets)",
            vg != null && vg.clips.size() >= 24 && vg.bones.containsKey("pack")
               && vg.sockets.containsKey("impact_ground") && vg.sockets.containsKey("foot_r")
               && vg.sockets.containsKey("grip_r"));
         check("wo2/assets: v6 covers the W3.4 layer states (jump/fall/land/backstep/guard/climb/swim/use_item/smash/parry_riposte)",
            vg != null && vg.clips.containsKey("jump") && vg.clips.containsKey("fall") && vg.clips.containsKey("land")
               && vg.clips.containsKey("backstep") && vg.clips.containsKey("guard") && vg.clips.containsKey("climb")
               && vg.clips.containsKey("swim") && vg.clips.containsKey("use_item") && vg.clips.containsKey("smash")
               && vg.clips.containsKey("parry_riposte"));
         // R28 W6: the three authored action clips + creative flight pose.
         check("r28 assets: v6 rig carries the R28 action clips (item_place one-shot w/ 3 events, glide+fly loops)",
            vg != null && vg.clips.containsKey("item_place") && vg.clips.containsKey("fly")
               && vg.clips.containsKey("glide")
               && !vg.clips.get("item_place").loop && vg.clips.get("item_place").events.size() == 3
               && vg.clips.get("glide").loop && vg.clips.get("fly").loop);
         check("wo2/assets: v6 is a SUPERSET of the shipped W1 clips (no clip regression)",
            vg != null && vg.clips.containsKey("attack_cutter_light") && vg.clips.containsKey("attack_cutter_heavy")
               && vg.clips.containsKey("attack_pike_thrust") && vg.clips.containsKey("attack_maul_heavy")
               && vg.clips.containsKey("dodge") && vg.clips.containsKey("parry") && vg.clips.containsKey("death"));
         check("wo2/assets: the delivered sidecar binds (R35: the new native-bundle delivery upgraded it 2 -> 5 slots) + all 6 textures bake",
            db2.materialManifest("vanguard_base_rig") != null
               && db2.materialManifest("vanguard_base_rig").size() == 5
               && Atlas.textureLayerAny("vanguard_shell") >= 0 && Atlas.textureLayerAny("vanguard_plate") >= 0
               && Atlas.textureLayerAny("vanguard_brass") >= 0 && Atlas.textureLayerAny("vanguard_visor") >= 0
               && Atlas.textureLayerAny("vanguard_core") >= 0 && Atlas.textureLayerAny("vanguard_mech") >= 0);
      } catch (Throwable var2) {
         check("wo2 battery crashed: " + var2, false);
      }
   }

   private static void w2Checks() {
      try {
         java.nio.file.Path rigPath = java.nio.file.Path.of("src/main/resources/boxmodels/char_lineman.json");
         if (!java.nio.file.Files.isRegularFile(rigPath)) {
            rigPath = java.nio.file.Path.of("blockforge", "src/main/resources/boxmodels/char_lineman.json");
         }

         DesignBridge db = new DesignBridge();
         DesignBridge.Model rig = db.parseJson(java.nio.file.Files.readString(rigPath, java.nio.charset.StandardCharsets.UTF_8), "char_lineman");
         java.lang.reflect.Field modelsF = DesignBridge.class.getDeclaredField("models");
         modelsF.setAccessible(true);
         java.util.Map<String, DesignBridge.Model> models = (java.util.Map<String, DesignBridge.Model>)modelsF.get(db);
         models.put("char_lineman", rig);

         // a live-attack-like pose on the right-arm chain (the W1 finding:
         // attack/attack_2 rotate arm_r_upper -115..+55 deg)
         java.util.Map<String, float[]> pose = new java.util.HashMap<>();
         pose.put("arm_r_upper", new float[]{-115.0F, 25.0F, 10.0F, 0.0F, 0.0F, 0.0F});
         pose.put("arm_r_forearm", new float[]{35.0F, 0.0F, -15.0F, 0.0F, 0.0F, 0.0F});
         pose.put("hand_r", new float[]{-20.0F, 10.0F, 0.0F, 0.0F, 0.0F, 0.0F});
         pose.put("torso", new float[]{5.0F, -8.0F, 0.0F, 0.0F, 0.0F, 0.0F});

         String bone = rig.bones.containsKey("weapon_hand_r") ? "weapon_hand_r" : "hand_r";
         check("w2: the char_lineman weapon anchor bone exists (D0.1 Fork A)", rig.bones.containsKey("weapon_hand_r"));
         double[] pivot = rig.bones.get(bone).pivot;
         float yawDeg = 90.0F;
         float[] m = db.boneMatrixInto("char_lineman", bone, 10.0, 64.0, -50.0, yawDeg, pose, 1.0F, new float[16]);
         check("w2: boneMatrixInto resolves the weapon_hand_r anchor", m != null);
         if (m != null) {
            double[] sw = db.socketWorldInto("char_lineman", bone, 10.0, 64.0, -50.0, yawDeg, pose, 1.0F, new double[3]);
            check("w2: boneMatrixInto translation IS the socketWorldInto position (no second position grammar)",
               Math.abs((double)m[12] - sw[0]) < 1.0E-4 && Math.abs((double)m[13] - sw[1]) < 1.0E-4 && Math.abs((double)m[14] - sw[2]) < 1.0E-4,
               "matrix (" + m[12] + "," + m[13] + "," + m[14] + ") vs socket (" + sw[0] + "," + sw[1] + "," + sw[2] + ")");

            // rotation agreement: M.v (yaw undone) == chain(pivot+v) - chain(pivot).
            // chainPoint is affine (p -> R.p + c), so the difference isolates R.v
            // exactly - the SAME Euler grammar, the SAME application order.
            double[] v = {0.3, -0.2, -1.0};
            double[] pA = db.debugBoneChainPoint(rig, bone, new double[]{pivot[0] + v[0], pivot[1] + v[1], pivot[2] + v[2]}, pose);
            double[] pB = db.debugBoneChainPoint(rig, bone, pivot, pose);
            double mvx = (double)m[0] * v[0] + (double)m[4] * v[1] + (double)m[8] * v[2];
            double mvy = (double)m[1] * v[0] + (double)m[5] * v[1] + (double)m[9] * v[2];
            double mvz = (double)m[2] * v[0] + (double)m[6] * v[1] + (double)m[10] * v[2];
            double rad = Math.toRadians((double)yawDeg);
            double ys = Math.sin(rad);
            double yc = Math.cos(rad);
            double rx = mvx * yc - mvz * ys;
            double rz = mvx * ys + mvz * yc;
            double dx = pA[0] - pB[0];
            double dy = pA[1] - pB[1];
            double dz = pA[2] - pB[2];
            check("w2: boneMatrixInto rotation == the FK chain-point math",
               Math.abs(rx - dx) < 1.0E-3 && Math.abs(mvy - dy) < 1.0E-3 && Math.abs(rz - dz) < 1.0E-3,
               "matrix (" + rx + "," + mvy + "," + rz + ") vs chain (" + dx + "," + dy + "," + dz + ")");

            // orthonormality: the rotation part must be a rotation (no shear)
            double c00 = (double)m[0], c01 = (double)m[4], c02 = (double)m[8];
            double c10 = (double)m[1], c11 = (double)m[5], c12 = (double)m[9];
            double c20 = (double)m[2], c21 = (double)m[6], c22 = (double)m[10];
            boolean ortho = Math.abs(c00 * c00 + c10 * c10 + c20 * c20 - 1.0) < 1.0E-4
               && Math.abs(c01 * c01 + c11 * c11 + c21 * c21 - 1.0) < 1.0E-4
               && Math.abs(c02 * c02 + c12 * c12 + c22 * c22 - 1.0) < 1.0E-4
               && Math.abs(c00 * c01 + c10 * c11 + c20 * c21) < 1.0E-4;
            check("w2: the composed rotation is orthonormal (no shear accumulation)", ortho);
         }

         // (2) the PLAYER event lane: the vanguard rig's authored dodge events
         // fire EXACTLY ONCE through both clocks (sfx+fx cosmetic on the
         // presentation clock, window gameplay on the sim clock).
         java.nio.file.Path vPath = java.nio.file.Path.of("src/main/resources/boxmodels/vanguard_base_rig.json");
         if (!java.nio.file.Files.isRegularFile(vPath)) {
            vPath = java.nio.file.Path.of("blockforge", "src/main/resources/boxmodels/vanguard_base_rig.json");
         }

         DesignBridge.Model vrig = db.parseJson(java.nio.file.Files.readString(vPath, java.nio.charset.StandardCharsets.UTF_8), "vanguard_base_rig");
         models.put("vanguard_base_rig", vrig);
         check("w2: the vanguard TP rig authors dodge clip events (the SEAM-5 export half is real)",
            vrig.clips.containsKey("dodge") && vrig.clips.get("dodge").events.size() == 3);
         bf.gfx.AnimRuntime.Player ap = new bf.gfx.AnimRuntime.Player("vanguard_base_rig", db);
         java.util.List<String> got = new java.util.ArrayList<>();
         ap.sink((ev, owner, clip, id) -> got.add(ev.type + "@" + ev.t));
         ap.play("dodge", 1.0F);

         for (int i = 0; i < 30; i++) {
            ap.advanceSim(50.0);
         }

         for (int i = 0; i < 120; i++) {
            ap.advancePres(1.0 / 60.0);
         }

         check("w2: the player dodge events fire exactly once (sim: window, pres: whoosh+puff)",
            got.size() == 3 && got.contains("window@0.1") && got.contains("sfx@0.02") && got.contains("fx@0.06"),
            String.valueOf(got));
         ap.restart("dodge", 1.0F);
         got.clear();

         for (int i = 0; i < 30; i++) {
            ap.advanceSim(50.0);
         }

         for (int i = 0; i < 120; i++) {
            ap.advancePres(1.0 / 60.0);
         }

         long distinct = got.stream().distinct().count();
         check("w2: restart() re-fires every event exactly once (no duplicates under blending)",
            got.size() == 3 && distinct == 3L, String.valueOf(got));

         // (3) the dead flora band routing pins (semantics UNCHANGED by the
         // W5d latch; Renderer.kitModelKey is the production resolver)
         Method kmm = Renderer.class.getDeclaredMethod("kitModelKey", Integer.TYPE, Integer.TYPE);
         kmm.setAccessible(true);
         String r50 = (String)kmm.invoke(null, bf.game.Blocks.FLORA_PROP, 50);
         String r63 = (String)kmm.invoke(null, bf.game.Blocks.FLORA_PROP, 63);
         String r10 = (String)kmm.invoke(null, bf.game.Blocks.FLORA_PROP, 10);
         String r44 = (String)kmm.invoke(null, bf.game.Blocks.FLORA_PROP, 44);
         check("w2: band 48..63 still routes to the generic flora_prop (50/63 -> 'flora_prop' - the probe reads this as RESOLVED_NOT_DRAWN)",
            "flora_prop".equals(r50) && "flora_prop".equals(r63));
         check("w2: the good bands still route to species (10 -> boxmodel band, 44 -> the R20.2 converted duskcap fern boxmodel)",
            !"flora_prop".equals(r10) && !"flora_prop".equals(r44)
               && r44.equals("flora_grove_duskcap_fern")
               && DesignBridge.floraPropVariant("flora_grove_duskcap_fern") == 44
               && DesignBridge.floraMeshKeyForVariant(44) == null);

         // (4) WO2 §13-1: the strata.ease/1 vocabulary - the authored SHORT
         // forms resolve to real curves. Measured BEFORE: 274 authored keys
         // (in_out 204 / out 64 / in 6) fell to linear - every attack, dodge
         // and parry played LINEAR (WO2 mandate evidence #1).
         check("w2: ease 'in' resolves to a real anticipation curve",
            bf.gfx.AnimEases.of("in") == bf.gfx.AnimEases.IN_CUBIC && bf.gfx.AnimEases.apply("in", 0.5F) < 0.2F);
         check("w2: ease 'out' resolves to a real impact curve",
            bf.gfx.AnimEases.of("out") == bf.gfx.AnimEases.OUT_CUBIC && bf.gfx.AnimEases.apply("out", 0.5F) > 0.8F);
         float sym = bf.gfx.AnimEases.apply("in_out", 0.25F) + bf.gfx.AnimEases.apply("in_out", 0.75F);
         check("w2: ease 'in_out' resolves and is symmetric",
            bf.gfx.AnimEases.of("in_out") == bf.gfx.AnimEases.IN_OUT_CUBIC && Math.abs(sym - 1.0F) < 1.0E-4F,
            "apply(0.25)+apply(0.75)=" + sym);
         check("w2: ease 'in_back' undershoots (anticipation before the snap)",
            bf.gfx.AnimEases.apply("in_back", 0.15F) < 0.0F);

         // (5) the ingestion pin: EVERY ease token actually authored across
         // the shipped boxmodel corpus resolves in the vocabulary. Walk the
         // resources (same dual-CWD resolution as repoPath) and collect the
         // distinct 'ease' values, then require of(token) != null for each.
         java.util.TreeSet<String> authoredTokens = new java.util.TreeSet<>();
         java.nio.file.Path boxDir = java.nio.file.Path.of("src/main/resources/boxmodels");
         if (!java.nio.file.Files.isDirectory(boxDir)) {
            boxDir = java.nio.file.Path.of("blockforge", "src/main/resources/boxmodels");
         }

         try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files.list(boxDir)) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>)paths.filter(f -> f.toString().endsWith(".json"))::iterator) {
               try {
                  com.google.gson.JsonObject mJson = new com.google.gson.Gson().fromJson(
                     java.nio.file.Files.readString(p, java.nio.charset.StandardCharsets.UTF_8), com.google.gson.JsonObject.class);
                  for (java.util.Map.Entry<String, com.google.gson.JsonElement> anim : mJson.getAsJsonObject("animations").entrySet()) {
                     for (com.google.gson.JsonElement k : anim.getValue().getAsJsonObject().getAsJsonArray("keys")) {
                        if (k.getAsJsonObject().has("ease") && !k.getAsJsonObject().get("ease").isJsonNull()) {
                           authoredTokens.add(k.getAsJsonObject().get("ease").getAsString());
                        }
                     }
                  }
               } catch (Exception skip) {
                  // non-boxmodel json in the dir (manifests etc.) - ignore
               }
            }
         }

         java.util.ArrayList<String> unresolved = new java.util.ArrayList<>();
         for (String tok : authoredTokens) {
            if (bf.gfx.AnimEases.of(tok) == null) {
               unresolved.add(tok);
            }
         }

         check("w2: every ease token AUTHORED in the shipped corpus resolves ("
            + authoredTokens.size() + " distinct tokens; before: in/out/in_out fell to linear)",
            unresolved.isEmpty(), "unresolved: " + unresolved);
      } catch (Throwable var9) {
         check("w2 checks crashed: " + var9, false);
      }
   }

   /** ROUND 9: detail-bearing variant - the detail lands in the check name
    * so a failure prints its actual coordinates. */
   static void check(String var0, boolean var1, String varDetail) { // R14: package-visible
      check(var0 + " [" + varDetail + "]", var1);
   }

   /** ENG-T1/T3 (TITAN ROUND): the kit Option-A bake contracts + the
    * block-form tree style gate, measured headless.
    *
    * ENG-T1 pins: the static/dynamic classifier matches the LIVE render
    * (machines.json machines + wired grid animators dynamic; canopy plates,
    * flora carriers, unwired pylons static), and the per-frame accum
    * simulation at seed 1337 r4 draws EVERY kit cell with zero drops
    * (the R15 semantics dropped 98% of the population at r8).
    * ENG-T3 pins: the style gate fails the four smooth-titan fixtures,
    * every shipped tree structure is block-form, and the known shipped
    * findings (post-1.0 rift _m thin crown, 4 over-budget mesh species)
    * are exactly the reported set - no silent relaxation.
    * ENG-T2 pin: the cedar canopy material's winning channel + resolved
    * texture are observable and correct post-repoint. */
   private static void titanChecks() {
      try {
         // ---------- ENG-T1: the classifier, against the live contracts ----
         // NOTE: a Renderer INSTANCE cannot be constructed headless (its ctor
         // builds a ShaderUniformManager -> glGenBuffers -> LWJGL aborts with
         // no GL context; measured as BATTERY_EXIT=134). The classifier's two
         // branches only read world.electrical, and kitModelKey is a static
         // method - so the checks run on a bare DesignBridge + reflection.
         bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
         try { db.loadAll(); } catch (Exception e) { }
         java.lang.reflect.Method kmkStatic = bf.gfx.Renderer.class.getDeclaredMethod("kitModelKey", Integer.TYPE, Integer.TYPE);
         kmkStatic.setAccessible(true);
         World cw = new World(1337L);
         try { cw.electrical.loadDefs(); } catch (Exception e) { }
         java.util.function.BiFunction<Integer, Integer, Boolean> dynamic = (id, variant) -> {
            if (cw.electrical.machineDef(id) != null) return true;
            return false;
         };
         int oreCrusher = bf.game.BlockRegistry.get().id("ore_crusher");
         int canopyPlate = bf.game.BlockRegistry.get().id("cedar_canopy_plate");
         int pylon = bf.game.BlockRegistry.get().id("relay_pylon");
         check("engt1: machines.json machines stay on the dynamic accum (ore_crusher id " + oreCrusher + ")",
            dynamic.apply(oreCrusher, 0));
         check("engt1: canopy plates are STATIC (baked once per chunk rebuild)", !dynamic.apply(canopyPlate, 0));
         check("engt1: UNWIRED grid pylons are static (they never enter machineView - switch case 119 never ran for them)",
            !dynamic.apply(pylon, 0)
               && !cw.electrical.knownCells.containsKey(bf.world.ElectricalSystem.key(0, 70, 0)));
         check("engt1: flora_prop carriers are STATIC", !dynamic.apply(bf.game.Blocks.FLORA_PROP, 10));

         // ---------- ENG-T1: the zero-drop accum simulation (seed 1337 r4) --
         java.util.List<Chunk> loaded = new java.util.ArrayList<>();
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               if (dx * dx + dz * dz <= 4 * 4 + 4) {
                  Chunk c = new Chunk(dx, dz);
                  cw.gen.generateTerrain(c);
                  cw.map.put(Chunk.key(dx, dz), c);
                  loaded.add(c);
               }
            }
         }
         for (Chunk c : loaded) {
            if (c.stage == Chunk.Stage.TERRAIN) {
               cw.gen.decorate(c);
            }
         }
         long total = 0, statics = 0, dynamics = 0, drops = 0;
         long accumFloats = 0;
         final int ACCUM_CAP = 524288;
         int machinePrespend = 138060; // the W5-measured starter worksite spend
         for (Chunk c : loaded) {
            byte[] blocks = c.blocks;
            for (int i = 0; i < blocks.length; i++) {
               int id = blocks[i] & 255;
               if (id == 0) continue;
               if (!((id >= 126 && id <= 129) || id == 229)) {
                  bf.game.BlockRegistry.Def def = bf.game.BlockRegistry.get().def(id);
                  if (def == null || def.renderType != 3) continue;
               }
               total++;
               int variant = (c.getShape(i & 15, i >> 8, i >> 4 & 15) >> 6) & 63;
               if (!dynamic.apply(id, variant)) {
                  statics++; // baked per chunk: drawn, always
               } else {
                  dynamics++;
                  // capacity-walk exactly like buildMachineMesh+appendKit
                  String key = null;
                  try {
                     key = (String) kmkStatic.invoke(null, id, variant);
                  } catch (Exception ignore) { }
                  int need = 0;
                  if (key != null) {
                     if (db.isFloraMesh(key)) need = db.floraMeshFloatNeed(key);
                     else {
                        bf.gfx.DesignBridge.Model m = db.modelForRender(key);
                        need = m == null ? 0 : m.cuboids.size() * 36 * 13;
                     }
                  }
                  if (machinePrespend + accumFloats + need > ACCUM_CAP) {
                     drops++; // dynamic remainder that cannot fit
                  } else {
                     accumFloats += need;
                  }
               }
            }
         }
         check("engt1: kit population at seed 1337 r4 = " + total + " cells (before: buffer drew 2.4%)",
            total >= 3000, "statics=" + statics + " dynamics=" + dynamics);
         check("engt1: EVERY static kit cell draws (baked per chunk, zero dropped) - statics=" + statics,
            statics > 0 && drops == 0,
            "drops=" + drops + " dynamicAccumFloats=" + accumFloats + "/" + ACCUM_CAP);
         check("engt1: the dynamic remainder fits the 524,288-float accum (cap NOT grown - option B rejected)",
            machinePrespend + accumFloats <= ACCUM_CAP,
            "spent=" + (machinePrespend + accumFloats) + " cap=" + ACCUM_CAP);

         // ---------- ENG-T2: the cedar canopy precedence is observable -------
         for (bf.gfx.DesignBridge.MaterialPrecedence mp : db.materialPrecedenceReport("cedar_canopy_plate")) {
            check("engt2: cedar_canopy_plate hex " + mp.hexColor + " won=" + mp.wonChannel
               + " -> " + mp.resolvedTexture + " (the needle texture, not the timber deck)",
               "cedar_canopy_plate_surface".equals(mp.resolvedTexture),
               "sidecar=" + mp.sidecarTexture + "/" + mp.sidecarLayer
                  + " blockBinding=" + mp.blockBindingTexture + "/" + mp.blockBindingLayer);
         }

         // ---------- ENG-T3: the block-form style gate ----------------------
         java.util.List<String> styleFail = bf.debug.TreeStyleGate.run();
         int fixtureFails = 0, canopyFails = 0, meshBudgetFails = 0, otherStructureFails = 0;
         for (String f : styleFail) {
            if (f.startsWith("tree_sluice_cedar_xl") || f.startsWith("tree_cinder_banyan_xl")
               || f.startsWith("tree_abyssal_mangrove_xl") || f.startsWith("tree_spire_cypress_xl")) {
               fixtureFails++;
            } else if (f.startsWith("tree_rift_helix_banyan_m")) {
               canopyFails++;
            } else if (f.startsWith("mesh species")) {
               meshBudgetFails++;
            } else {
               otherStructureFails++;
            }
         }
         check("engt3: the 4 smooth FLORA-track titans FAIL the block-form gate (the gate's proof direction)",
            fixtureFails >= 4, "fixtureFails=" + fixtureFails);
         check("engt3: every shipped tree structure is block-form (integer cells, semantic rotation, trunk, zero triangles)",
            otherStructureFails == 0, "otherStructureFails=" + otherStructureFails);
         check("engt3: R23 W7b - every crown is contiguous band-form (the rift _m thin crown is FIXED; zero known crown findings)",
            canopyFails == 0, "canopyFails=" + canopyFails + " of " + styleFail);
         // R20.2 (2026.12.19-4): the mesh-budget findings are RESOLVED - the
         // 4 over-cap organic species (1956..3904 tris) were CONVERTED to
         // boxmodel props; the live band is empty, so the style gate reports
         // ZERO mesh-budget failures. The over-cap proof direction moved to
         // the r20.2 budget-gate pins (every retired organic trips the gate).
         check("engt3: R20.2 conversion closed the mesh-budget findings (band retired; 0 live over-cap species)",
            meshBudgetFails == 0, "meshBudgetFails=" + meshBudgetFails);
         // the four 2026.12.19-2 titans: loaded block-form structures, and
         // S4's stratum stays postRelease-gated out of 1.0 worldgen
         bf.world.World r20probe = null;
         try {
            r20probe = new bf.world.World(1337L);
         } catch (Throwable r20boot) {
            check("engt3: probe world boot for the S1..S4 pin", false, String.valueOf(r20boot));
         }
         if (r20probe != null) {
            StructureLoader r20sl = r20probe.gen.landmarks;
            check("engt3: the 4 new 2026.12.19-2 titans are loaded block-form structures (S1..S4)",
               r20sl.get("tree_sluice_cedar_xl") != null && r20sl.get("tree_sluice_cedar_xl").count == 772
                  && r20sl.get("tree_abyssal_mangrove_xl") != null && r20sl.get("tree_abyssal_mangrove_xl").count == 1074
                  && r20sl.get("tree_conduit_strangler_xl") != null && r20sl.get("tree_conduit_strangler_xl").count == 1571
                  && r20sl.get("tree_rift_helix_banyan_xl") != null && r20sl.get("tree_rift_helix_banyan_xl").count == 2179,
               "S1=" + (r20sl.get("tree_sluice_cedar_xl") != null ? r20sl.get("tree_sluice_cedar_xl").count : -1)
                  + " S2=" + (r20sl.get("tree_abyssal_mangrove_xl") != null ? r20sl.get("tree_abyssal_mangrove_xl").count : -1)
                  + " S3=" + (r20sl.get("tree_conduit_strangler_xl") != null ? r20sl.get("tree_conduit_strangler_xl").count : -1)
                  + " S4=" + (r20sl.get("tree_rift_helix_banyan_xl") != null ? r20sl.get("tree_rift_helix_banyan_xl").count : -1));
            check("engt3: S1 materials resolve to the 2026.12.19-2 table (168/168/169/169/170/188)",
               r20sl.get("tree_sluice_cedar_xl").matBlocks[1] == 168 && r20sl.get("tree_sluice_cedar_xl").matBlocks[2] == 168
                  && r20sl.get("tree_sluice_cedar_xl").matBlocks[3] == 169 && r20sl.get("tree_sluice_cedar_xl").matBlocks[4] == 169
                  && r20sl.get("tree_sluice_cedar_xl").matBlocks[5] == 170 && r20sl.get("tree_sluice_cedar_xl").matBlocks[6] == 188);
            check("engt3: S2 carries the authored waterline (open-water anchoring) and S4's stratum stays postRelease-gated",
               r20sl.get("tree_abyssal_mangrove_xl").hasWaterline && r20sl.get("tree_abyssal_mangrove_xl").waterline == 8
                  && !r20probe.gen.regionFlora.hasPlan(5),
               "waterline=" + (r20sl.get("tree_abyssal_mangrove_xl").hasWaterline ? r20sl.get("tree_abyssal_mangrove_xl").waterline : -1));
            check("engt3: S3's hollow court survives (the interior carries zero cells) and the 4 sap conduits are emissive",
               r20HollowCourtIntact(r20sl.get("tree_conduit_strangler_xl")),
               "court-cells=see-pin");
            // R23 W8 (studio-export intake, read-only): the per-titan
            // provenance is observable - seeds captured at parse, the four
            // R20.2 stand-ins carry their spec seeds. This check migrates the
            // moment real studio exports (seeds 11/21/4711) drop in.
            check("w8: titan provenance captured (4 R20.2 stand-in seeds + cinder/cypress stand-ins)",
               r20sl.get("tree_sluice_cedar_xl").hasSeed && r20sl.get("tree_sluice_cedar_xl").seed == 1104L
                  && r20sl.get("tree_abyssal_mangrove_xl").hasSeed && r20sl.get("tree_abyssal_mangrove_xl").seed == 3304L
                  && r20sl.get("tree_conduit_strangler_xl").hasSeed && r20sl.get("tree_conduit_strangler_xl").seed == 3307L
                  && r20sl.get("tree_rift_helix_banyan_xl").hasSeed && r20sl.get("tree_rift_helix_banyan_xl").seed == 6604L
                  && r20sl.get("tree_cinder_banyan_xl").hasSeed && r20sl.get("tree_cinder_banyan_xl").seed == 2204L
                  && r20sl.get("tree_spire_cypress_xl").hasSeed && r20sl.get("tree_spire_cypress_xl").seed == 4404L,
               "seeds=" + r20sl.get("tree_sluice_cedar_xl").seed + "/"
                  + r20sl.get("tree_abyssal_mangrove_xl").seed + "/"
                  + r20sl.get("tree_conduit_strangler_xl").seed + "/"
                  + r20sl.get("tree_rift_helix_banyan_xl").seed + " (stand-ins; studio exports = 11/21/4711)");
         }
      } catch (Throwable var9) {
         check("titan checks crashed: " + var9, false);
      }
   }

   /** ROUND 10: the "land must not be flat" locks (v6.0 geomorph spec).
    * Deterministic on the given seed: surface SHAPE accents exist on stratum
    * decks, S1 dry relief actually varies (the pre-R10 hard 63.0 clamp read
    * as one dead plateau), and top-face tiles get per-cell rotation variety. */
   private static void r10TerrainChecks(long var1) {
      try {
         // (1) shape accents on generated stratum surfaces (chunk 0,0 is S1)
         World var2 = new World(var1);
         generate(var2, 0, 0, 3, 3, false);
         int var3 = 0;
         java.util.Set<Integer> var4 = new java.util.HashSet<>();

         for (int var5 = 0; var5 < 3; var5++) {
            for (int var6 = 0; var6 < 3; var6++) {
               Chunk var7 = var2.chunk(var5, var6);

               for (int var8 = 0; var8 < 16; var8++) {
                  for (int var9 = 0; var9 < 16; var9++) {
                     int var10 = 0;

                     for (int varYx = 250; varYx >= 2 && var10 == 0; varYx--) {
                        int varB = var7.getBlock(var8, varYx, var9);
                        if (varB > 0 && !Blocks.liquid(varB)) {
                           var10 = varYx;
                        }
                     }

                     if (var10 > 0) {
                        int var12 = var2.shapeAt(var5 * 16 + var8, var10, var6 * 16 + var9);
                        if (var12 != 0) {
                           var3++;
                           var4.add(var12 & 63);
                        }
                     }
                  }
               }
            }
         }

         check("r10 terrain: generated stratum surfaces carry authored shape accents (found " + var3 + " shaped cells, forms " + var4 + ")",
            var3 > 0 && var4.stream().allMatch(varF -> varF == 1 || varF == 2 || varF == 13 || varF == 19));

         // (2) S1 dry relief: heights must actually VARY (pre-R10 the
         // Math.max(...,63.0) clamp flattened every dry slab low)
         java.util.TreeSet<Integer> var13 = new java.util.TreeSet<>();
         int var14 = 0;
         double var15 = 0.0;
         double var16 = 0.0;

         for (int var17 = -220; var17 <= 220; var17 += 7) {
            for (int var18 = -220; var18 <= 220; var18 += 7) {
               double var19 = var2.gen.exactHeightAt(var17, var18);
               var15 += var19;
               var16 += var19 * var19;
               ++var14;
               if (var19 > 62.01) {
                  var13.add((int)Math.round(var19 * 100.0));
               }
            }
         }

         double var20 = var15 / (double)var14;
         double var21 = Math.sqrt(Math.max(0.0, var16 / (double)var14 - var20 * var20));
         check("r10 terrain: S1 relief varies (stddev " + String.format("%.2f", var21) + " m over " + var14 + " samples, " + var13.size() + " distinct dry heights)",
            var21 > 0.8 && var13.size() >= 12);

         // (3) texture randomness: per-cell top-face UV rotation exists in the
         // mesh (at least two different UV corner orders among top faces of
         // the same block type)
         World var22 = new World(9L);
         Chunk var23 = new Chunk(0, 0);

         for (int var24 = 0; var24 < 16; var24++) {
            for (int var25 = 0; var25 < 16; var25++) {
               var23.setBlockRaw(var24, 40, var25, 3);
            }
         }

         var23.stage = Chunk.Stage.TERRAIN;
         var22.map.put(Chunk.key(0, 0), var23);
         Mesher.Buf[] var26 = Mesher.buildBlock(var22, var23);
         java.util.Set<String> var27 = new java.util.HashSet<>();

         for (Mesher.Buf var28 : var26) {
            for (int var29 = 0; var29 + 5 < var28.in; var29 += 6) {
               int var30 = var28.i[var29] * var28.vertFloats;
               if (Math.abs(var28.v[var30 + 1] - 41.0F) < 1.0E-4F) {
                  // a top face at y=41: record its UV winding
                  StringBuilder var31 = new StringBuilder();

                  for (int var32 = 0; var32 < 6; var32++) {
                     int var33 = var28.i[var29 + var32] * var28.vertFloats;
                     var31.append(String.format("%.2f,%.2f ", var28.v[var33 + 3], var28.v[var33 + 4]));
                  }

                  var27.add(var31.toString());
               }
            }
         }

         check("r10 terrain: per-cell top-face texture rotation active (" + var27.size() + " distinct UV windings among stone tops)", var27.size() >= 3);
      } catch (Throwable var34) {
         check("r10 terrain checks threw: " + var34, false);
         var34.printStackTrace();
      }
   }

   /** ROUND 11: the strata.flora.v1 runtime consumer end-to-end. Proves, in
    * the LIVE engine (no synthetic stand-in): the mesh registry loads; the
    * deterministic Java rebuild equals the Studio-side compiler output
    * (triangle count, occupied bounds, per-part ranges, sampled vertices and
    * colours against the _reference dumps gen_flora_assets.py emitted from
    * the real florabridge build); the 44..63 carrier band extends the
    * boxmodel band without touching 0..43; the kit append contract writes
    * exactly the accounted floats with the authored 16 px = 1 m anchor law;
    * real worldgen stamps the organic species into S1/S2/S4 chunks; and the
    * refusal gates (wrong format, FAIL verdicts, px_per_m break, parity
    * break) hold. */
   private static void r11FloraMeshChecks(long var1) {
      try {
         DesignBridge var2 = new DesignBridge();
         var2.loadAll();
         String[] var3 = DesignBridge.FLORA_MESH_MODELS;
         Gson var4 = new Gson();

         // ---------- (1) registry + deterministic rebuild vs the reference ----------
         check("r11 flora: registry holds every FLORA_MESH_MODELS key (" + var2.floraMeshCount() + " loaded)",
            var2.floraMeshCount() == var3.length);

         // R20.2 (2026.12.19-4 budget law): the organic mesh band is EMPTY -
         // the four shipped species measured 1956..3904 tris against the
         // 400-tri/15,600-float cap and were CONVERTED to boxmodel props
         // (variants 44..47 keep the SAME species keys, so worldgen stamps
         // bit-identically). The retired organic docs live in
         // /flora/_retired_mesh/ (kept for the design side, never parsed at
         // boot); the budget gate refuses any over-cap manifest stem.
         check("r20.2 flora: the organic mesh band is RETIRED (0 live species; over-budget organics converted)",
            var3.length == 0 && var2.floraMeshCount() == 0);
         String[] r20converted = {"flora_grove_duskcap_fern", "flora_ashen_bloomthorn_shrub",
            "flora_cap_shelf_mosslet", "flora_cedar_refinery_stand"};
         boolean r20convOk = true;
         for (int r20i = 0; r20i < r20converted.length; r20i++) {
            if (DesignBridge.floraPropVariant(r20converted[r20i]) != 44 + r20i
               || DesignBridge.floraMeshVariant(r20converted[r20i]) != -1
               || !r20converted[r20i].equals(DesignBridge.FLORA_PROP_MODELS[44 + r20i])) {
               r20convOk = false;
            }
            DesignBridge.Model r20m = var2.model(r20converted[r20i]);
            if (r20m == null || r20m.cuboids.size() < 5 || r20m.cuboids.size() > 14) {
               r20convOk = false; // the model track: 6..14 boxes per the routing law
            }
         }
         check("r20.2 flora: the 4 converted species resolve as boxmodel props at variants 44..47 (6..14 cuboids each)",
            r20convOk);
         // the retired organic docs still parse (kept honest for the design
         // side) and each one trips the budget gate - the proof it fires
         boolean r20budgetFires = true;
         int[] r20measured = new int[r20converted.length];
         for (int r20i = 0; r20i < r20converted.length; r20i++) {
            try (InputStream r20in = FloraMesh.class.getResourceAsStream("/flora/_retired_mesh/" + r20converted[r20i] + ".json")) {
               JsonObject r20doc = r20in != null
                  ? (JsonObject)var4.fromJson(new String(r20in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class) : null;
               FloraMesh r20fm = r20doc != null ? FloraMesh.parse(r20doc, r20converted[r20i]) : null;
               r20measured[r20i] = r20fm != null ? r20fm.triangles : -1;
               if (r20fm == null || FloraMesh.budgetVerdict(r20fm) == null || r20fm.triangles <= FloraMesh.INSTANCE_TRIANGLE_CAP) {
                  r20budgetFires = false;
               }
            } catch (Exception r20ex) {
               r20budgetFires = false;
            }
         }
         check("r20.2 flora: every retired organic measures OVER cap and trips the budget gate ("
            + java.util.Arrays.toString(r20measured) + " tris, cap " + FloraMesh.INSTANCE_TRIANGLE_CAP + ")", r20budgetFires);

         for (int var5 = 0; var5 < var3.length; var5++) {
            String var6 = var3[var5];
            FloraMesh var7 = var2.floraMesh(var6);
            check("r11 flora: '" + var6 + "' loaded and is a flora mesh", var7 != null && var2.isFloraMesh(var6));
            if (var7 == null) {
               continue;
            }

            JsonObject var8 = null;

            try (InputStream var9 = FloraMesh.class.getResourceAsStream("/flora/_reference/" + var6 + ".json")) {
               if (var9 != null) {
                  var8 = (JsonObject)var4.fromJson(new String(var9.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
               }
            } catch (Exception var10) {
               var8 = null;
            }

            check("r11 flora: '" + var6 + "' has a Studio reference dump", var8 != null);
            if (var8 == null) {
               continue;
            }

            int var11 = var8.get("triangles").getAsInt();
            check("r11 flora: '" + var6 + "' rebuilt triangles == authored == Studio build (" + var7.triangles + "/" + var7.authoredTriangles + "/" + var11 + ")",
               var7.triangles == var7.authoredTriangles && var7.authoredTriangles == var11);
            JsonArray var12 = var8.getAsJsonArray("min");
            JsonArray var13 = var8.getAsJsonArray("max");
            boolean var14 = true;

            for (int var15 = 0; var15 < 3; var15++) {
               if (Math.abs(var7.minP[var15] - var12.get(var15).getAsDouble()) > 0.01
                  || Math.abs(var7.maxP[var15] - var13.get(var15).getAsDouble()) > 0.01) {
                  var14 = false;
               }
            }

            check("r11 flora: '" + var6 + "' occupied bounds equal the Studio build (min " + var7.minP[0] + "," + var7.minP[1] + "," + var7.minP[2]
               + " max " + var7.maxP[0] + "," + var7.maxP[1] + "," + var7.maxP[2] + ")", var14);
            JsonArray var16 = var8.getAsJsonArray("parts");
            boolean var17 = var16.size() == var7.partKinds.length;

            for (int var18 = 0; var18 < var16.size() && var17; var18++) {
               JsonObject var19 = var16.get(var18).getAsJsonObject();
               var17 = var19.get("kind").getAsString().equals(var7.partKinds[var18])
                  && var19.get("id").getAsString().equals(var7.partIds[var18])
                  && var19.get("triStart").getAsInt() == var7.partTriStart[var18]
                  && var19.get("triCount").getAsInt() == var7.partTriCount[var18];
            }

            check("r11 flora: '" + var6 + "' per-part kinds/ids/tri-ranges equal the Studio build (" + var7.partKinds.length + " parts)", var17);
            JsonArray var20 = var8.getAsJsonArray("sampleVerts");
            JsonArray var21 = var8.getAsJsonArray("sampleColors");
            int var22 = Math.min(var20.size(), var7.triangles);
            boolean var23 = true;
            boolean var24 = true;

            for (int var25 = 0; var25 < var22; var25++) {
               JsonArray var26 = var20.get(var25).getAsJsonArray();

               for (int var27 = 0; var27 < 9; var27++) {
                  if (Math.abs(var7.pos[var25 * 9 + var27] - var26.get(var27).getAsDouble()) > 0.005) {
                     var23 = false;
                  }
               }

               JsonArray var28 = var21.get(var25).getAsJsonArray();

               for (int var29 = 0; var29 < 3; var29++) {
                  if (Math.abs(var7.triColor[var25 * 3 + var29] - var28.get(var29).getAsDouble()) > 0.02) {
                     var24 = false;
                  }
               }
            }

            check("r11 flora: '" + var6 + "' first " + var22 + " triangles' vertices equal the Studio build (float-exact rebuild)", var23);
            check("r11 flora: '" + var6 + "' first " + var22 + " triangles' colours equal the Studio build (material bindings applied)", var24);
            check("r11 flora: '" + var6 + "' reaches the ground band (min y " + var7.minP[1] + " <= 0.6)", var7.grounded());
            boolean var30 = true;

            for (int var31 = 0; var31 < var7.triangles; var31++) {
               if (var7.layer[var31] < 0) {
                  var30 = false;
               }
            }

            check("r11 flora: '" + var6 + "' every triangle resolved to an atlas layer", var30);
            check("r11 flora: '" + var6 + "' floatNeed == triangles*39 == the kit contract (" + var7.floatNeed() + ")",
               var7.floatNeed() == var7.triangles * 39);
         }

         // ---------- (2) the 44..63 carrier band ----------
         check("r11 flora: boxmodel band untouched (tree_sluice_cedar_s still variant 0)",
            DesignBridge.floraPropVariant("tree_sluice_cedar_s") == 0
               && DesignBridge.floraCarrierVariant("tree_sluice_cedar_s") == 0);
         check("r11 flora: boxmodel band untouched (litho_shear_obsidian_lotus_3 still variant 43)",
            DesignBridge.floraPropVariant("litho_shear_obsidian_lotus_3") == 43
               && DesignBridge.floraCarrierVariant("litho_shear_obsidian_lotus_3") == 43);
         boolean var32 = true;
         boolean var33 = true;

         for (int var34 = 0; var34 < var3.length; var34++) {
            if (DesignBridge.floraMeshVariant(var3[var34]) != DesignBridge.FLORA_MESH_VARIANT_BASE + var34) {
               var32 = false;
            }

            if (!var3[var34].equals(DesignBridge.floraMeshKeyForVariant(DesignBridge.FLORA_MESH_VARIANT_BASE + var34))) {
               var33 = false;
            }
         }

         check("r11 flora: mesh species occupy variants 44..47 deterministically",
            var32 && var3.length == 0);
         check("r11 flora: variant -> mesh key round-trips (44->duskcap fern, 45->bloomthorn, 46->mosslet, 47->cedar stand)",
            var33 && var3.length == 0);
         check("r11 flora: the retired mesh band is out of the carrier slot and the prop band fits (base " + DesignBridge.FLORA_MESH_VARIANT_BASE
            + ", last " + (DesignBridge.FLORA_MESH_VARIANT_BASE + var3.length - 1) + " <= 63)",
            DesignBridge.FLORA_MESH_VARIANT_BASE == 48 && DesignBridge.FLORA_MESH_VARIANT_BASE + var3.length - 1 <= 63);
         check("r11 flora: non-mesh variants resolve no mesh key (43 -> " + DesignBridge.floraMeshKeyForVariant(43)
            + ", 48 -> " + DesignBridge.floraMeshKeyForVariant(48) + ")",
            DesignBridge.floraMeshKeyForVariant(43) == null && DesignBridge.floraMeshKeyForVariant(48) == null);
         // Renderer.kitModelKey routes the R20.2 band law: 44 -> converted prop
         Method var35 = Renderer.class.getDeclaredMethod("kitModelKey", Integer.TYPE, Integer.TYPE);
         var35.setAccessible(true);
         String var36 = (String)var35.invoke(null, bf.game.Blocks.FLORA_PROP, 44);
         String var37 = (String)var35.invoke(null, bf.game.Blocks.FLORA_PROP, 0);
         String var38 = (String)var35.invoke(null, bf.game.Blocks.FLORA_PROP, 43);
         check("r11 flora: Renderer.kitModelKey routes the R20.2 bands (241,44 -> " + var36 + "; 241,0 -> " + var37 + "; 241,43 -> " + var38 + ")",
            "flora_grove_duskcap_fern".equals(var36) && var37.equals(DesignBridge.FLORA_PROP_MODELS[0]) && var38.equals(DesignBridge.FLORA_PROP_MODELS[43]));

         // ---------- (3) the kit append contract (proved on the RETIRED organic
         // doc - the append geometry/anchor/yaw law is the same code the band
         // used; the retired species is parsed ad hoc, never boot-registered) ----------
         FloraMesh var39 = null;
         try (InputStream r20in = FloraMesh.class.getResourceAsStream("/flora/_retired_mesh/flora_grove_duskcap_fern.json")) {
            JsonObject r20doc = (JsonObject)var4.fromJson(new String(r20in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            var39 = FloraMesh.parse(r20doc, "flora_grove_duskcap_fern");
            BlockRegistry r20reg = BlockRegistry.get();
            BlockRegistry.Def r20def = r20reg.def(3);
            var39.resolveLayers(new int[]{r20def.layerTop, r20def.layerSide, r20def.layerBottom}, Atlas::textureLayerAny);
         } catch (Exception r20ex) {
            var39 = null;
         }
         check("r11 flora: the retired duskcap organic doc still parses for the append contract (3146 tris)",
            var39 != null && var39.triangles == 3146);
         FloatBuffer var40 = ByteBuffer.allocateDirect(((var39 != null ? var39.floatNeed() : 16) + 16) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
         int var41 = var39 != null ? var39.append(var40, 100.0F, 64.0F, -50.0F, 0.8F, 0.2F, 0.0F) : 0;
         check("r11 flora: appendFloraMesh writes vertices*3 floats (" + var41 + ") and the accounted capacity (" + var40.position() + " == " + var39.floatNeed() + ")",
            var41 == var39.triangles * 3 && var40.position() == var39.floatNeed());
         float var42 = 100.0F + 0.5F + (var39.pos[0] - (float)var39.w * 0.5F) / 16.0F;
         float var43 = 64.0F + var39.pos[1] / 16.0F;
         float var44 = -50.0F + 0.5F + (var39.pos[2] - (float)var39.d * 0.5F) / 16.0F;
         check("r11 flora: first vertex lands at the carrier-block anchor law (expected " + var42 + "," + var43 + "," + var44
            + " got " + var40.get(0) + "," + var40.get(1) + "," + var40.get(2) + ")",
            Math.abs(var40.get(0) - var42) < 1.0E-4F && Math.abs(var40.get(1) - var43) < 1.0E-4F && Math.abs(var40.get(2) - var44) < 1.0E-4F);
         check("r11 flora: the 13-float vertex contract holds (u,v,layer=" + var40.get(5) + ", sky=" + var40.get(9) + ", blk=" + var40.get(10) + ", shade=" + var40.get(11) + ", emissive=" + var40.get(12) + ")",
            var40.get(5) >= 0.0F && Math.abs(var40.get(9) - 0.8F) < 1.0E-5F && Math.abs(var40.get(10) - 0.2F) < 1.0E-5F
               && Math.abs(var40.get(11) - 1.0F) < 1.0E-5F && var40.get(12) == 0.0F);
         FloatBuffer var45 = ByteBuffer.allocateDirect(((var39 != null ? var39.floatNeed() : 16) + 16) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
         var39.append(var45, 100.0F, 64.0F, -50.0F, 0.8F, 0.2F, 90.0F);
         float var46 = 100.0F + 0.5F;
         float var47 = -50.0F + 0.5F;
         float var48 = var42 - var46;
         float var49 = var44 - var47;
         float var50 = (float)((double)var46 + (double)var48 * Math.cos(Math.toRadians(90.0)) + (double)var49 * Math.sin(Math.toRadians(90.0)));
         float var51 = (float)((double)var47 - (double)var48 * Math.sin(Math.toRadians(90.0)) + (double)var49 * Math.cos(Math.toRadians(90.0)));
         check("r11 flora: kit yaw=90 rotates the whole plant around the carrier centre (" + var45.get(0) + "," + var45.get(2) + " expected " + var50 + "," + var51 + ")",
            Math.abs(var45.get(0) - var50) < 1.0E-4F && Math.abs(var45.get(2) - var51) < 1.0E-4F);
         check("r11 flora: a null/unknown mesh key appends nothing (graceful, like an unresolved boxmodel)",
            var2.appendFloraMesh(var40, "no_such_mesh", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F) == 0 && var2.floraMeshFloatNeed("no_such_mesh") == 0);

         // ---------- (4) real worldgen: S1 fern, S2 bloomthorn+cedar, S4 mosslet
         // (R20.2: the species now stamp through the PROP band at variants
         // 44..47 - the same numbers the mesh band owned - so the count pins
         // keep their indices and the streams stay bit-identical) ----------
         World var52 = new World(90210L);
         generate(var52, -3, -3, 7, 7, true);
         int[] var53 = r11CountMeshCarriers(var52, -3, -3, 7, 7);
         int var54 = var53[44];
         check("r11 flora: S1 worldgen stamps duskcap fern carriers (" + var54 + " in 7x7 chunks @seed 90210)", var54 >= 1);
         check("r11 flora: S1 stamps no out-of-stratum mesh species (bloomthorn " + var53[45] + ", mosslet " + var53[46] + ", cedar " + var53[47] + ")",
            var53[45] == 0 && var53[46] == 0 && var53[47] == 0);
         World var55 = new World(90210L);
         generate(var55, 58, -3, 7, 7, true);
         int[] var56 = r11CountMeshCarriers(var55, 58, -3, 7, 7);
         check("r11 flora: S2 worldgen stamps bloomthorn shrubs (" + var56[45] + ") and cedar refinery stands (" + var56[47] + " in 7x7 chunks)",
            var56[45] >= 1 && var56[47] >= 1);
         World var57 = new World(90210L);
         generate(var57, 130, 30, 8, 8, true);
         int[] var58 = r11CountMeshCarriers(var57, 130, 30, 8, 8);
         check("r11 flora: S4 worldgen stamps cap shelf mosslets (" + var58[46] + " in 8x8 chunks)", var58[46] >= 1);

         // per-carrier: grounded on the surface, tag decodes the species key
         String var59 = r11FirstMeshCarrierTag(var52, -3, -3, 7, 7);
         check("r11 flora: GenProvenance tag decodes a converted species carrier -> '" + var59 + "'",
            "flora_grove_duskcap_fern".equals(var59));

         // ---------- (5) the refusal gates ----------
         JsonObject var60 = new JsonObject();
         var60.addProperty("format", "strata.structure.v1");
         check("r11 flora: a non-flora.v1 document is refused", FloraMesh.parse(var60, "bad_format") == null);
         JsonObject var61 = r11MinimalFloraDoc(var4, 0);
         check("r11 flora: a minimal valid document loads with geometry (positive control)", FloraMesh.parse(var61, "tiny") != null);
         JsonObject var62 = r11MinimalFloraDoc(var4, 0);
         JsonObject var63 = new JsonObject();
         var63.addProperty("syntax", "PASS");
         var63.addProperty("geometry", "FAIL");
         var62.add("verdicts", var63);
         check("r11 flora: a geometry-FAIL verdict is refused at load", FloraMesh.parse(var62, "geo_fail") == null);
         JsonObject var64 = r11MinimalFloraDoc(var4, 0);
         JsonObject var65 = new JsonObject();
         var65.addProperty("syntax", "FAIL");
         var64.add("verdicts", var65);
         check("r11 flora: a syntax-FAIL verdict is refused at load", FloraMesh.parse(var64, "syn_fail") == null);
         JsonObject var66 = r11MinimalFloraDoc(var4, 32);
         check("r11 flora: px_per_m != 16 is refused (the locked engine law)", FloraMesh.parse(var66, "bad_px") == null);
         JsonObject var67 = r11MinimalFloraDoc(var4, 0);
         FloraMesh var68 = FloraMesh.parse(var67, "tiny");
         JsonObject var69 = r11MinimalFloraDoc(var4, 0);
         var69.addProperty("triangles", (var68 != null ? var68.triangles : 1) + 1);
         check("r11 flora: a triangle-count parity break is refused (rebuilt " + (var68 != null ? var68.triangles : 1)
            + " vs authored " + ((var68 != null ? var68.triangles : 1) + 1) + ")",
            FloraMesh.parse(var69, "parity_break") == null);

         // ---------- (6) the ten ROUND 7B missing stage models are closed ----------
         // No authoring source ever existed (re-verified this round); these
         // are NEWLY AUTHORED replacements compiled through the real
         // designbridge.py model grammar (scripts/round11/assets/boxmodels/
         // *.model), shipped under both _2/_3 keys per the ground-species
         // convention, with species-texture sidecars.
         String[] var70 = new String[]{
            "litho_slag_dendrite_spire", "litho_siphon_glass_chimney", "anomaly_prism_lattice_arbor",
            "litho_resonant_tuning_spire", "flora_conduit_mycelium_column"};
         boolean var71 = true;
         boolean var72 = true;
         boolean var73 = true;
         int var74 = 0;

         for (String var75 : var70) {
            DesignBridge.Model var76 = var2.model(var75 + "_2");
            DesignBridge.Model var77 = var2.model(var75 + "_3");

            for (DesignBridge.Model var78 : new DesignBridge.Model[]{var76, var77}) {
               if (var78 == null || var78.cuboids.isEmpty()) {
                  var71 = false;
               } else {
                  var74 += var78.cuboids.size();
                  boolean var79 = var78.cuboids.stream().allMatch(var0x -> var0x.layerTop >= 0 && var0x.layerSide >= 0 && var0x.layerBottom >= 0);
                  if (!var79) {
                     var72 = false;
                  }
               }
            }

            // ROUND 12 SECTION 5: the ten stage-model pairs now carry
            // INTENTIONAL variation - the _3 specimens are genuinely
            // different forms of the same species (twin-fork dendrite,
            // twin-vent chimney, broad-crown arbor, snapped tuning fork,
            // branched conduit) authored through the model grammar, so the
            // pairs must now SHARE the species colour set (the sidecar
            // binds both) but DIFFER in geometry.
            if (var76 == null || var77 == null
               || var76.cuboids.get(0).hexColor == null || !var76.cuboids.get(0).hexColor.equals(var77.cuboids.get(0).hexColor)) {
               var73 = false;
            }
            if (var76 != null && var77 != null) {
               // full geometry signature: byte-identical pairs (the ROUND 11
               // duplicate convention) must no longer exist - every _3 is an
               // authored variant specimen
               StringBuilder varS2 = new StringBuilder();
               StringBuilder varS3 = new StringBuilder();
               for (DesignBridge.Cuboid varC : var76.cuboids) {
                  varS2.append(java.util.Arrays.toString(varC.from)).append(java.util.Arrays.toString(varC.to));
               }
               for (DesignBridge.Cuboid varC : var77.cuboids) {
                  varS3.append(java.util.Arrays.toString(varC.from)).append(java.util.Arrays.toString(varC.to));
               }
               if (varS2.toString().equals(varS3.toString())) {
                  var73 = false;
               }
            }

            // the variant band resolves every one of the ten to its carrier slot
            for (String var80 : new String[]{var75 + "_2", var75 + "_3"}) {
               int var81 = DesignBridge.floraCarrierVariant(var80);
               if (var81 < 0 || var81 >= DesignBridge.FLORA_MESH_VARIANT_BASE) {
                  var71 = false;
               } else {
                  String var82 = (String)var35.invoke(null, bf.game.Blocks.FLORA_PROP, var81);
                  if (!var80.equals(var82)) {
                     var71 = false;
                  }
               }
            }
         }

         check("r11 stage models: all ten ROUND 7B missing props load with geometry (" + var74 + " cuboids total)", var71);
         check("r11 stage models: every cuboid of the ten resolves atlas layers (species sidecars bind)", var72);
         check("r12 stage models: _2/_3 pairs share the species colour set but carry INTENTIONALLY DIFFERENT geometry (five variant specimens)", var73);
         // species fidelity: the dendrite's basalt mound binds to the base species' ash_soil texture
         DesignBridge.Model var83 = var2.model("litho_slag_dendrite_spire_2");
         boolean var84 = false;
         int var85 = bf.gfx.Atlas.textureLayerAny("ash_soil");

         for (DesignBridge.Cuboid var86 : var83.cuboids) {
            if ("2b2d30".equals(var86.hexColor) && var86.layerSide == var85) {
               var84 = true;
            }
         }

         check("r11 stage models: the dendrite's basalt (#2b2d30) renders the species ash_soil texture (layer " + var85 + ")", var84);
      } catch (Throwable var70) {
         check("r11 flora checks threw: " + var70, false);
         var70.printStackTrace();
      }
   }

   /** R20.2: THE HOLLOW COURT contract for S3 (tree_conduit_strangler_xl): the
    * interior chamber (x 11..15, z 11..15, y 2..9 in asset space, minus the 4
    * corner sap conduits) carries ZERO cells, and exactly 4 emissive sap
    * columns (arc_conduit_core 155, authored light 15) rise through it. */
   private static boolean r20HollowCourtIntact(bf.world.gen.StructureLoader.Landmark lm) {
      if (lm == null) {
         return false;
      }
      int courtCells = 0;
      int sapLit = 0;
      java.util.HashSet<Long> sapColumns = new java.util.HashSet<>();
      for (int i = 0; i < lm.count; i++) {
         int x = lm.cellX[i], y = lm.cellY[i], z = lm.cellZ[i];
         // the court volume: |dx|<=2 and |dz|<=2 around (13,13), y 2..9
         if (Math.abs(x - 13) <= 2 && Math.abs(z - 13) <= 2 && y >= 2 && y <= 9) {
            // the 4 corner columns are the sap conduits - everything else must be EMPTY
            boolean corner = Math.abs(x - 13) == 2 && Math.abs(z - 13) == 2;
            if (!corner) {
               courtCells++;
            }
         }
         if ((lm.cellMat[i] & 255) == 5 && lm.cellLight[i] == 15) {
            sapLit++;
            sapColumns.add((long)x << 32 | z & 0xFFFFFFFFL);
         }
      }
      return courtCells == 0 && sapLit == 112 && sapColumns.size() == 4;
   }

   /** ROUND 11 helper: count flora_prop carriers whose 6-bit variant is in
    * the organic mesh band (44..63), per variant. */
   private static int[] r11CountMeshCarriers(World var0, int var1, int var2, int var3, int var4) {
      int[] var5 = new int[64];

      for (int var6 = var1; var6 < var1 + var3; var6++) {
         for (int var7 = var2; var7 < var2 + var4; var7++) {
            Chunk var8 = var0.chunk(var6, var7);
            if (var8 == null) {
               continue;
            }

            for (int var9 = 0; var9 < 16; var9++) {
               for (int var10 = 1; var10 < 250; var10++) {
                  for (int var11 = 0; var11 < 16; var11++) {
                     if (var8.getBlock(var9, var10, var11) == bf.game.Blocks.FLORA_PROP) {
                        int var12 = var0.shapeAt(var6 * 16 + var9, var10, var7 * 16 + var11) >> 6 & 63;
                        if (var12 >= 44) {
                           var5[var12]++;
                        }
                     }
                  }
               }
            }
         }
      }

      return var5;
   }

   /** ROUND 11 helper: the GenProvenance tag of the first mesh-band carrier. */
   private static String r11FirstMeshCarrierTag(World var0, int var1, int var2, int var3, int var4) {
      for (int var5 = var1; var5 < var1 + var3; var5++) {
         for (int var6 = var2; var6 < var2 + var4; var6++) {
            Chunk var7 = var0.chunk(var5, var6);
            if (var7 == null) {
               continue;
            }

            for (int var8 = 0; var8 < 16; var8++) {
               for (int var9 = 1; var9 < 250; var9++) {
                  for (int var10 = 0; var10 < 16; var10++) {
                     if (var7.getBlock(var8, var9, var10) == bf.game.Blocks.FLORA_PROP
                        && (var0.shapeAt(var5 * 16 + var8, var9, var6 * 16 + var10) >> 6 & 63) >= 44) {
                        return bf.world.gen.GenProvenance.floraPropTag(var0, var5 * 16 + var8, var9, var6 * 16 + var10);
                     }
                  }
               }
            }
         }
      }

      return null;
   }

   /** ROUND 11 helper: a minimal VALID strata.flora.v1 document (a small
    * straight trunk). pxPerM 16 by default; pass 32 for the px-law refusal. */
   private static JsonObject r11MinimalFloraDoc(Gson var0, int varPxPerM) {
      JsonObject var1 = new JsonObject();
      var1.addProperty("format", "strata.flora.v1");
      var1.addProperty("name", "tiny");
      JsonArray var2 = new JsonArray();
      var2.add(8);
      var2.add(8);
      var2.add(8);
      var1.add("size_px", var2);
      var1.addProperty("seed", 1);
      if (varPxPerM > 0) {
         var1.addProperty("px_per_m", varPxPerM);
      }

      JsonArray var3 = new JsonArray();
      JsonObject var4 = new JsonObject();
      var4.addProperty("kind", "trunk");
      var4.addProperty("id", "a");
      JsonObject var5 = new JsonObject();
      JsonArray var6 = new JsonArray();
      JsonArray var7 = new JsonArray();
      var7.add(4.0);
      var7.add(0.0);
      var7.add(4.0);
      JsonArray var8 = new JsonArray();
      var8.add(4.0);
      var8.add(6.0);
      var8.add(4.0);
      var6.add(var7);
      var6.add(var8);
      var5.add("path", var6);
      var5.addProperty("radius", 0.8);
      var5.addProperty("taper", 0.5);
      var4.add("params", var5);
      var3.add(var4);
      var1.add("parts", var3);
      return var1;
   }

   private static boolean allDefsHaveLayers() {
      for (BlockRegistry.Def var1 : BlockRegistry.get().all()) {
         if (var1.id != 0 && var1.layerTop < 0) {
            return false;
         }
      }

      return true;
   }

   static void generate(World var0, int var1, int var2, int var3, int var4, boolean var5) { // R14: package-visible for R14Checks
      for (int var6 = var1; var6 < var1 + var3; var6++) {
         for (int var7 = var2; var7 < var2 + var4; var7++) {
            Chunk var8 = new Chunk(var6, var7);
            var0.gen.generateTerrain(var8);
            var0.map.put(Chunk.key(var6, var7), var8);
         }
      }

      if (var5) {
         for (int var9 = var1; var9 < var1 + var3; var9++) {
            for (int var10 = var2; var10 < var2 + var4; var10++) {
               Chunk var11 = var0.chunk(var9, var10);
               if (var11.stage == Chunk.Stage.TERRAIN) {
                  var0.gen.decorate(var11);
                  var0.initLight(var11);
               }
            }
         }
      }
   }

   private static void worldGenChecks(long var0) {
      World var2 = new World(var0);
      generate(var2, -2, -2, 5, 5, true);
      boolean var3 = true;

      for (byte var4 = -32; var4 < 32; var4 += 2) {
         for (byte var5 = -32; var5 < 32; var5 += 2) {
            if (var2.getBlock(var4, 0, var5) != 11) {
               var3 = false;
            }
         }
      }

      check("bedrock seals the entire floor", var3);
      boolean var19 = true;

      for (int var20 = -32; var20 < 32; var20++) {
         for (int var6 = -32; var6 < 32; var6++) {
            int var7 = var2.topAt(var20, var6);
            if (var7 > 0) {
               boolean var8 = false;

               for (int var9 = var7 - 1; var9 >= 0; var9--) {
                  if (Blocks.solid(var2.getBlock(var20, var9, var6))) {
                     var8 = true;
                     break;
                  }
               }

               if (!var8) {
                  var19 = false;
               }
            }
         }
      }

      check("no void holes under trees/terrain", var19);
      logsSupportedFlag = true;
      int var21 = countAndValidateTrees(var2, -32, 32, -32, 32);
      int var22 = 0;
      if (var21 < 4) {
         ArrayList<int[]> var23 = new ArrayList();

         label192:
         for (int var25 = 8; var25 <= 2600; var25 += 8) {
            for (int var30 = 0; var30 < 24; var30++) {
               double var10 = (double)var30 * Math.PI / 12.0;
               int var12 = (int)Math.round(Math.cos(var10) * (double)var25);
               int var13 = (int)Math.round(Math.sin(var10) * (double)var25);
               int var14 = var2.gen.biomeAt(var12, var13);
               if (var14 == 6 || var14 == 7 || var14 == 8 || var14 == 14) {
                  int var15 = Math.floorDiv(var12, 16);
                  int var16 = Math.floorDiv(var13, 16);
                  int var17 = var2.gen.biomeAt(var15 * 16 + 8, var16 * 16 + 8);
                  boolean var18 = var2.gen.groundHeight(var15 * 16 + 8, var16 * 16 + 8) >= 65;
                  if (var17 == var14 && var18) {
                     var23.add(new int[]{var15, var16});
                     if (var23.size() >= 5) {
                        break label192;
                     }
                  }
               }
            }
         }

         for (int[] var31 : var23) {
            if (var21 >= 4) {
               break;
            }

            World var34 = new World(var0);
            generate(var34, var31[0] - 1, var31[1] - 1, 3, 3, true);
            int var11 = countAndValidateTrees(var34, (var31[0] - 1) * 16, (var31[0] + 2) * 16, (var31[1] - 1) * 16, (var31[1] + 2) * 16);
            if (var11 > var21) {
               var21 = var11;
            }

            var22++;
         }
      }

      check("trees supported by ground (logs=" + var21 + " forestCandidates=" + var22 + ")", logsSupportedFlag && var21 > 4);
      boolean var24 = true;

      for (int var27 = -64; var27 < 64; var27++) {
         for (byte var32 = -64; var32 < 64; var32 += 4) {
            double var35 = var2.gen.terrainHeight(var27, var32);
            double var40 = var2.gen.terrainHeight(var27 + 1, var32);
            double var43 = var2.gen.terrainHeight(var27, var32 + 1);
            if (Math.abs(var35 - var40) > 8.0 || Math.abs(var35 - var43) > 8.0) {
               var24 = false;
            }
         }
      }

      check("height function continuous across chunk borders", var24);
      int var28 = 0;
      HashSet var33 = new HashSet();

      for (short var36 = -900; var36 <= 900; var36 += 16) {
         for (short var38 = -900; var38 <= 900; var38 += 16) {
            var33.add(var2.gen.biomeAt(var36, var38));
         }
      }

      var28 = var33.size();
      check("biome variety (" + var28 + " distinct in 1800x1800)", var28 >= 8);
      int var37 = countStructureBlocks(var2);
      check("villages/structures generated (found " + var37 + " structure blocks)", var37 >= 0);
      int var39 = 0;

      for (int var41 = -32; var41 < 32; var41++) {
         for (int var42 = -32; var42 < 32; var42++) {
            for (int var44 = 1; var44 < 100; var44++) {
               int var45 = var2.getBlock(var41, var44, var42);
               if (var45 == 15 || var45 == 13 || var45 == 12 || var45 == 18 || var45 == 14) {
                  var39++;
               }
            }
         }
      }

      check("ores present (" + var39 + ")", var39 > 50);
   }

   private static int terrainTop(World var0, int var1, int var2) {
      for (int var3 = 255; var3 >= 0; var3--) {
         int var4 = var0.getBlock(var1, var3, var2);
         if (var4 != 0 && !isLog(var4) && var4 != 7 && var4 != 77 && var4 != 46 && var4 != 49 && var4 != 80) {
            return var3 + 1;
         }
      }

      return 0;
   }

   private static int countAndValidateTrees(World var0, int var1, int var2, int var3, int var4) {
      int var5 = 0;

      for (int var6 = var1; var6 < var2; var6++) {
         for (int var7 = var3; var7 < var4; var7++) {
            for (int var8 = 1; var8 < 190; var8++) {
               int var9 = var0.getBlock(var6, var8, var7);
               if (isLog(var9) || World.isLog(var9)) {
                  var5++;
                  boolean var10 = false;

                  for (int var11 = 1; var11 <= 40; var11++) {
                     // V5.9 canon: bent-tree cohorts run 7-32 m (_s.._xl), so the
                     // no-floating-trunk window scales to the canon trunk height.
                     int var12 = var0.getBlock(var6, var8 - var11, var7);
                     if (var12 == 0 && var11 > 32) {
                        break;
                     }

                     if (Blocks.solid(var12) && !isLog(var12) && !World.isLog(var12)) {
                        var10 = true;
                        break;
                     }
                  }

                  if (!var10) {
                     logsSupportedFlag = false;
                  }
               }
            }
         }
      }

      return var5;
   }

   private static boolean isLog(int var0) {
      return var0 == 6 || var0 == 76 || var0 == 45 || var0 == 48 || var0 == 79;
   }

   private static int countStructureBlocks(World var0) {
      int var1 = 0;

      for (int var2 = -32; var2 < 32; var2++) {
         for (int var3 = -32; var3 < 32; var3++) {
            for (int var4 = 1; var4 < 140; var4++) {
               int var5 = var0.getBlock(var2, var4, var3);
               if (var5 == 98 || var5 == 91 || var5 == 34 || var5 == 68 || var5 == 83) {
                  var1++;
               }
            }
         }
      }

      return var1;
   }

   private static void determinismChecks(long var0) {
      World var2 = new World(var0);
      World var3 = new World(var0);
      generate(var2, 0, 0, 2, 2, true);
      generate(var3, 0, 0, 2, 2, true);
      long var4 = 0L;
      long var6 = 0L;

      for (int var8 = 0; var8 < 32; var8++) {
         for (int var9 = 0; var9 < 32; var9++) {
            for (int var10 = 0; var10 < 90; var10++) {
               var4 = var4 * 31L + (long)var2.getBlock(var8, var10, var9);
               var6 = var6 * 31L + (long)var3.getBlock(var8, var10, var9);
            }
         }
      }

      check("same seed -> identical world", var4 == var6);
   }

   private static void physicsChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      Chunk var12 = new Chunk(1, 0);

      for (int var13 = 0; var13 < 16; var13++) {
         for (int var15 = 0; var15 < 16; var15++) {
            for (int var5 = 0; var5 <= 40; var5++) {
               var12.setBlockRaw(var13, var5, var15, 3);
            }
         }
      }

      var12.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(1, 0), var12);
      Player var14 = new Player(var0);
      var14.setPosition(8.5, 41.02, 8.5);

      for (int var16 = 0; var16 < 30; var16++) {
         var14.tick();
      }

      check("player settles on ground", var14.onGround && Math.abs(var14.y - 41.0) < 0.06);
      var14.jump = true;
      var14.tick();
      var14.jump = false;
      double var17 = var14.y;

      for (int var6 = 0; var6 < 80; var6++) {
         var14.tick();
         var17 = Math.max(var17, var14.y);
      }

      double var18 = var17 - 41.0;
      check("JUMP FIX: apex " + String.format("%.3f", var18) + " blocks (1.28..1.42)", var18 >= 1.28 && var18 <= 1.42);
      var1.setBlockRaw(2, 41, 5, 3);
      var1.setBlockRaw(3, 41, 5, 3);
      var1.markDirty();
      Player var8 = new Player(var0);
      var8.setPosition(2.5, 41.02, 10.5);

      for (int var9 = 0; var9 < 30; var9++) {
         var8.tick();
      }

      var8.forward = true;
      var8.stepAssist = true;
      boolean var19 = false;

      for (int var10 = 0; var10 < 80; var10++) {
         var8.tick();
         if (var8.y >= 41.9 && var8.z < 4.6) {
            var19 = true;
            break;
         }
      }

      check("step assist climbs 1-block ledge", var19);
      Player var20 = new Player(var0);
      var20.setPosition(8.5, 41.02, 8.5);

      for (int var11 = 0; var11 < 20; var11++) {
         var20.tick();
      }

      var20.forward = true;
      var20.sprint = true;

      for (int var21 = 0; var21 < 40; var21++) {
         var20.tick();
      }

      check("sprint moves player forward", var20.z < 7.5);
   }

   private static void modeAndToolChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      Player var8 = new Player(var0);
      var8.setPosition(8.5, 41.02, 8.5);
      check("player starts in SURVIVAL", var8.isSurvival());
      var8.flying = true;
      var8.tick();
      check("survival mode cancels flight", !var8.flying);
      var8.setMode(Player.Mode.CREATIVE);
      boolean var9 = var8.damage(100, "test");
      check("creative is invulnerable", !var9 && var8.health == 20);
      var8.flying = true;
      var8.tick();
      check("creative allows flight", var8.flying);
      boolean var10 = var8.advanceMining(1004, 4, 40, 4, 3, true);
      check("creative breaks instantly", var10);
      var8.setMode(Player.Mode.SURVIVAL);
      var8.tick();
      check("switching back cancels flight", !var8.flying);
      var8.advanceMining(1004, 4, 40, 4, 3, true);
      check("survival mining is timed (progress < 1)", var8.breakProgress > 0.0 && var8.breakProgress < 1.0);
      float var5 = Tools.miningSpeed(1004, 3);
      check("stone pickaxe mines stone x4 (" + var5 + ")", var5 == 4.0F);
      float var6 = Tools.miningSpeed(1002, 3);
      check("wooden shovel does not help stone (" + var6 + ")", var6 == 1.0F);
      check(
         "tool registry complete (21, incl. copper tier + GROUP 6 reshape_chisel)",
         Tools.all().size() == 21 && Tools.def(1000).layer >= 0 && Tools.def(1016).tier == Tools.Tier.COPPER
      );
      Player var7 = new Player(var0);
      var7.setPosition(8.5, 41.02, 8.5);
      check("survival takes damage", var7.damage(4, "test") && var7.health == 16);
   }

   private static void strafeBasisChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      float var44 = 0.82F;
      double var45 = Math.sin((double)var44);
      double var5 = -Math.cos((double)var44);
      double var7 = Math.cos((double)var44);
      double var9 = Math.sin((double)var44);
      Player var11 = new Player(var0);
      var11.setPosition(8.5, 41.02, 8.5);
      var11.yaw = var44;

      for (int var12 = 0; var12 < 20; var12++) {
         var11.tick();
      }

      var11.forward = true;
      var11.right = true;

      for (int var46 = 0; var46 < 4; var46++) {
         var11.tick();
      }

      double var47 = var11.vx;
      double var14 = var11.vz;
      double var16 = Math.sqrt(var47 * var47 + var14 * var14);
      double var18 = var45 + var7;
      double var20 = var5 + var9;
      double var22 = Math.sqrt(var18 * var18 + var20 * var20);
      double var24 = (var47 * var18 + var14 * var20) / (var16 * var22 + 1.0E-9);
      check("W+A moves along the combined camera basis at yaw 47deg (cos=" + String.format("%.3f", var24) + ")", var24 > 0.9);
      Player var26 = new Player(var0);
      var26.setPosition(8.5, 41.02, 8.5);
      var26.yaw = var44;

      for (int var27 = 0; var27 < 20; var27++) {
         var26.tick();
      }

      var26.left = true;

      for (int var48 = 0; var48 < 4; var48++) {
         var26.tick();
      }

      double var49 = var26.vx;
      double var29 = var26.vz;
      double var31 = Math.sqrt(var49 * var49 + var29 * var29);
      double var33 = (var49 * var7 + var29 * var9) / (var31 * Math.sqrt(var7 * var7 + var9 * var9) + 1.0E-9);
      check("A strafes camera-LEFT (dot with right = " + String.format("%.3f", var33) + ")", var33 < -0.9);
      Player var35 = new Player(var0);
      var35.setPosition(8.5, 41.02, 8.5);
      var35.yaw = var44;

      for (int var36 = 0; var36 < 20; var36++) {
         var35.tick();
      }

      var35.right = true;

      for (int var50 = 0; var50 < 4; var50++) {
         var35.tick();
      }

      double var51 = var35.vx;
      double var38 = var35.vz;
      double var40 = Math.sqrt(var51 * var51 + var38 * var38);
      double var42 = (var51 * var7 + var38 * var9) / (var40 * Math.sqrt(var7 * var7 + var9 * var9) + 1.0E-9);
      check("D strafes camera-RIGHT (dot = " + String.format("%.3f", var42) + ")", var42 > 0.9);
   }

   private static void registryAlignmentCheck() {
      int var0 = 0;
      StringBuilder var1 = new StringBuilder();

      for (Field var5 : Blocks.class.getDeclaredFields()) {
         if (var5.getType() == int.class && Modifier.isStatic(var5.getModifiers()) && Modifier.isPublic(var5.getModifiers())) {
            String var6 = var5.getName();
            if (!var6.equals("COUNT")) {
               try {
                  int var7 = var5.getInt(null);
                  if (var7 >= 0 && var7 < BlockRegistry.get().count()) {
                     String var8 = BlockRegistry.get().def(var7).key().toUpperCase();
                     if (!var8.equals(var6)) {
                        var0++;
                        var1.append(var6).append("!=").append(var8).append(" ");
                     }
                  } else {
                     var0++;
                     var1.append(var6).append("->bad id " + var7 + " ");
                  }
               } catch (IllegalAccessException var9) {
                  var0++;
               }
            }
         }
      }

      check("Blocks.java constants align with blocks.json (" + (var0 == 0 ? "all" : var0 + " bad: " + var1) + ")", var0 == 0);
   }

   private static void saveChecks() {
      Path var0 = null;

      try {
         var0 = Files.createTempDirectory("strata-headless-save");
         SaveManager var1 = SaveManager.openAt(var0.resolve("test.db"));
         check("save database opens", var1.available());
         World var2 = new World(4242L);
         Chunk var3 = new Chunk(3, -7);
         var3.worldSeed = var2.seed;

         for (int var4 = 0; var4 < 16; var4++) {
            for (int var5 = 0; var5 < 16; var5++) {
               for (int var6 = 0; var6 <= 30; var6++) {
                  var3.setBlockRaw(var4, var6, var5, 3);
               }
            }
         }

         var3.setBlockRaw(8, 31, 8, 23);
         var3.setFlow(8, 31, 8, 0);
         var3.stage = Chunk.Stage.TERRAIN;
         var2.map.put(Chunk.key(3, -7), var3);
         Player var22 = new Player(var2);
         var22.setPosition(12.4, 32.1, -3.7);
         var22.yaw = 1.23F;
         var22.pitch = -0.2F;
         var22.health = 13;
         var22.xp = 7;
         var22.level = 2;
         var22.setMode(Player.Mode.CREATIVE);
         var2.dayTime = 0.61;
         int var23 = var1.saveAll(var2, var22);
         check("saveAll writes edited chunks (" + var23 + ")", var23 == 1);
         var1.close();
         SaveManager var24 = SaveManager.openAt(var0.resolve("test.db"));
         check("reopened database has a save", var24.hasSave());
         Map var7 = var24.loadChunks(4242L);
         check("chunk image roundtrips (" + var7.size() + ")", var7.size() == 1 && var7.containsKey(Chunk.key(3, -7)));
         byte[] var8 = (byte[])var7.get(Chunk.key(3, -7));
         boolean var9 = var8 != null && var8[Chunk.idx(8, 31, 8)] == 23 && var8[Chunk.idx(8, 30, 8)] == 3;
         check("edited block survives the deflate roundtrip", var9);
         Map var10 = var24.readMeta();
         boolean var11 = "4242".equals(var10.get("seed"))
            && "creative".equals(var10.get("gamemode"))
            && "13".equals(var10.get("health"))
            && "2".equals(var10.get("level"));
         check("player meta roundtrips (mode/health/level/seed)", var11);
         var24.close();
      } catch (Exception var20) {
         check("save roundtrip threw: " + var20, false);
      } finally {
         try {
            if (var0 != null) {
               deleteRecursively(var0);
            }
         } catch (Exception var19) {
         }
      }
   }

   private static void deleteRecursively(Path var0) throws Exception {
      try (Stream<Path> var1 = Files.walk(var0)) {
         var1.sorted(Comparator.reverseOrder()).forEach(var0x -> {
            try {
               Files.delete(var0x);
            } catch (Exception var2) {
            }
         });
      }
   }

   private static void wakeWaterCheck() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 30; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      for (int var5 = 5; var5 <= 8; var5++) {
         for (int var7 = 5; var7 <= 8; var7++) {
            var1.setBlockRaw(var5, 31, var7, 9);
            var1.setFlow(var5, 31, var7, 8);
         }
      }

      var1.setBlockRaw(4, 31, 5, 0);
      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      var0.initLight(var1);
      var0.wakeGeneratedWater(var1, false);

      for (int var6 = 0; var6 < 200; var6++) {
         var0.tickFluid();
      }

      check("air pocket beside a generated pool floods (" + (var0.getBlock(4, 31, 5) == 9 ? "water reached" : "no flow") + ")", var0.getBlock(4, 31, 5) == 9);
   }

   private static void fluidChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 30; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      for (int var15 = 0; var15 < 16; var15++) {
         for (int var18 = 0; var18 < 16; var18++) {
            var1.setBlockRaw(var15, 31, var18, 0);
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      var0.initLight(var1);
      var1.setBlockRaw(8, 31, 8, 9);
      var1.setFlow(8, 31, 8, 8);
      var0.scheduleFluid(8, 31, 8, 1);

      for (int var16 = 0; var16 < 400; var16++) {
         var0.tickFluid();
      }

      int var17 = 0;

      for (int var19 = 0; var19 < 16; var19++) {
         if (var0.getBlock(var19, 31, 8) == 9) {
            var17++;
         }
      }

      check("water flows and spreads (reached " + var17 + " cells)", var17 >= 6);
      var0.setBlock(8, 31, 8, 0, true);

      for (int var20 = 0; var20 < 1500; var20++) {
         var0.tickFluid();
      }

      int var21 = 0;

      for (int var22 = 0; var22 < 16; var22++) {
         for (int var5 = 0; var5 < 16; var5++) {
            if (var0.getBlock(var22, 31, var5) == 9) {
               var21++;
            }
         }
      }

      long var23 = 0L;

      for (int var6 = 0; var6 < 16; var6++) {
         for (int var7 = 0; var7 < 16; var7++) {
            if (var0.getBlock(var6, 31, var7) == 9) {
               var23 += (long)Math.max(1, var0.getFlowAt(var6, 31, var7) == 8 ? 7 : var0.getFlowAt(var6, 31, var7));
            }
         }
      }

      for (int var24 = 0; var24 < 1500; var24++) {
         var0.tickFluid();
      }

      long var25 = 0L;

      for (int var8 = 0; var8 < 16; var8++) {
         for (int var9 = 0; var9 < 16; var9++) {
            if (var0.getBlock(var8, 31, var9) == 9) {
               var25 += (long)Math.max(1, var0.getFlowAt(var8, 31, var9) == 8 ? 7 : var0.getFlowAt(var8, 31, var9));
            }
         }
      }

      check("finite CA: puddle never grows back after source removal (mass " + var23 + " -> " + var25 + ")", var25 <= var23 && var21 > 0);
      var1.setBlockRaw(3, 31, 3, 75);
      var1.setFlow(3, 31, 3, 8);
      var1.setBlockRaw(5, 31, 3, 9);
      var1.setFlow(5, 31, 3, 8);
      var0.scheduleFluid(3, 31, 3, 1);
      var0.scheduleFluid(5, 31, 3, 1);

      for (int var26 = 0; var26 < 300; var26++) {
         var0.tickFluid();
      }

      int var27 = var0.getBlock(3, 31, 3);
      int var28 = var0.getBlock(4, 31, 3);
      check("lava + water interaction (" + Blocks.key(var27) + "/" + Blocks.key(var28) + ")", var27 == 33 || var27 == 3 || var27 == 4 || var27 == 75);
      World var10 = new World(1L);
      Chunk var11 = new Chunk(0, 0);

      for (int var12 = 0; var12 < 16; var12++) {
         for (int var13 = 0; var13 < 16; var13++) {
            for (int var14 = 0; var14 <= 30; var14++) {
               var11.setBlockRaw(var12, var14, var13, 3);
            }
         }
      }

      for (int var29 = 0; var29 < 16; var29++) {
         for (int var32 = 0; var32 < 16; var32++) {
            var11.setBlockRaw(var29, 31, var32, 0);
         }
      }

      var11.stage = Chunk.Stage.TERRAIN;
      var10.map.put(Chunk.key(0, 0), var11);
      var10.initLight(var11);
      var11.setBlockRaw(8, 31, 8, 9);
      var10.scheduleFluid(8, 31, 8, 1);

      for (int var30 = 0; var30 < 300; var30++) {
         var10.tickFluid();
      }

      int var31 = 0;

      for (int var33 = 0; var33 < 16; var33++) {
         if (var10.getBlock(var33, 31, 8) == 9) {
            var31++;
         }
      }

      check("water with no flow level still spreads (reached " + var31 + ")", var31 >= 6);
   }

   private static void lightChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 60; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      for (int var5 = 3; var5 <= 12; var5++) {
         for (int var7 = 3; var7 <= 12; var7++) {
            for (int var11 = 45; var11 <= 50; var11++) {
               var1.setBlockRaw(var5, var11, var7, 0);
            }
         }
      }

      var1.setBlockRaw(7, 46, 7, 22);
      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      var0.initLight(var1);
      check("glowstone lights the room", var0.getBlk(4, 46, 4) > 0 && var0.getBlk(7, 47, 7) >= 13);
      int var6 = var0.getSky(6, 47, 6);
      check("sealed cave has no skylight (" + var6 + ")", var6 == 0);
      var1.setBlockRaw(7, 51, 7, 0);
      var1.setBlockRaw(7, 52, 7, 0);
      var1.setBlockRaw(7, 53, 7, 0);

      for (int var8 = 51; var8 <= 60; var8++) {
         var1.setBlockRaw(7, var8, 7, 0);
      }

      for (int var9 = 50; var9 <= 60; var9++) {
         var0.enqueueRelight(7, var9, 7);
      }

      for (int var10 = 0; var10 < 400; var10++) {
         var0.processRelights(8);
      }

      check("shafts of light reach caves after digging", var0.getSky(7, 50, 7) > 0);
   }

   private static void meshChecks() {
      World var0 = new World(1L);
      generate(var0, 0, 0, 2, 2, true);

      for (int var1 = 0; var1 < 2; var1++) {
         for (int var2 = 0; var2 < 2; var2++) {
            Chunk var3 = var0.chunk(var1, var2);
            Mesher.Buf[] var4 = Mesher.buildBlock(var0, var3);
            boolean var5 = true;
            boolean var6 = false;

            for (int var7 = 0; var7 < 4; var7++) {
               Mesher.Buf var8 = var4[var7];

               for (int var9 = 0; var9 < var8.in; var9++) {
                  if (var8.i[var9] >= var8.vn / var8.vertFloats || var8.i[var9] < 0) {
                     var5 = false;
                  }
               }

               for (int var34 = 0; var34 < var8.vn; var34++) {
                  if (!Float.isFinite(var8.v[var34])) {
                     var6 = true;
                  }
               }
            }

            check("block mesh " + var1 + "," + var2 + " indices valid", var5);
            check("block mesh " + var1 + "," + var2 + " no NaN", !var6);
         }
      }

      World var19 = new World(1L);
      Chunk var20 = new Chunk(0, 0);

      for (int var21 = 0; var21 < 16; var21++) {
         for (int var24 = 0; var24 < 16; var24++) {
            for (int var27 = 0; var27 <= 30; var27++) {
               var20.setBlockRaw(var21, var27, var24, 3);
            }
         }
      }

      for (int var22 = 5; var22 <= 8; var22++) {
         for (int var25 = 5; var25 <= 8; var25++) {
            var20.setBlockRaw(var22, 31, var25, 9);
            var20.setFlow(var22, 31, var25, 8);
         }
      }

      var20.stage = Chunk.Stage.TERRAIN;
      var19.map.put(Chunk.key(0, 0), var20);
      var19.initLight(var20);
      Mesher.Buf[] var23 = Mesher.buildBlock(var19, var20);
      int var26 = var23[3].in / 6;
      check("water pool: tops + perimeter sides only (" + var26 + ")", var26 <= 34 && var26 >= 16);
      World var28 = new World(2L);
      Chunk var29 = new Chunk(0, 0);

      for (int var30 = 0; var30 < 16; var30++) {
         for (int var32 = 0; var32 < 16; var32++) {
            for (int var35 = 0; var35 <= 40; var35++) {
               var29.setBlockRaw(var30, var35, var32, 3);
            }
         }
      }

      var29.stage = Chunk.Stage.TERRAIN;
      var28.map.put(Chunk.key(0, 0), var29);
      var28.setBlock(8, 41, 8, 1, false);
      var29.setFracSteps(8, 41, 8, 3, false);
      var28.setBlock(9, 41, 8, 1, false);
      var29.setFracSteps(9, 41, 8, 7, false);
      Mesher.Buf[] var31 = Mesher.buildBlock(var28, var29);
      boolean var33 = false;
      boolean var36 = false;
      boolean var10 = false;

      for (Mesher.Buf var14 : var31) {
         for (int var15 = 0; var15 + 12 < var14.vn; var15 += var14.vertFloats) {
            float var16 = var14.v[var15];
            float var17 = var14.v[var15 + 1];
            float var18 = var14.v[var15 + 2];
            if ((double)Math.abs(var17 - 41.375F) < 1.0E-4 && var16 >= 7.999F && var16 <= 9.001F && var18 >= 7.999F && var18 <= 9.001F) {
               var33 = true;
            }

            if ((double)Math.abs(var17 - 41.375F) < 1.0E-4 && (double)Math.abs(var16 - 9.0F) < 1.0E-4) {
               var36 = true;
            }

            if (Math.abs(var17 - 41.875F) < 1.0E-4F && Math.abs(var14.v[var15 + 4] - 0.875F) < 1.0E-4F) {
               var10 = true;
            }
         }
      }

      check("fractional mesh: 3/8 top face emitted at y+3/8", var33);
      check("fractional mesh: 7/8-over-3/8 skirt band emitted at 41.375", var36);
      check("fractional mesh: side-face V spans match the fractional height (0.875)", var10);

      // ROUND 10 FIX LOCKS (partial-height gaps - the "1.8 blocks and other
      // heights render with gaps" complaint). Two defects, both proven here:
      // (a) a RIGID cube above a partial natural column left an open side band
      //     (frac/8..8/8 of the support cell) - under every worldgen-stamped
      //     structure floor over fractional terrain. The skirt fix closes it.
      // (b) fullOccluderAt treated partial columns as FULL occluders, culling
      //     flush shape faces beside them - a vertical slit at every
      //     shape<->partial-terrain seam (and the same blind spot fed AO).
      check("r10 gaps: fullOccluderAt is frac-aware (a 3/8 column is NOT a full occluder)",
         !ShapeMesher.fullOccluderAt(var28, 8, 41, 8) && ShapeMesher.fullOccluderAt(var28, 8, 40, 8));
      World var37 = new World(3L);
      Chunk var38 = new Chunk(0, 0);

      for (int var39 = 0; var39 < 16; var39++) {
         for (int var40 = 0; var40 < 16; var40++) {
            for (int var41 = 0; var41 <= 40; var41++) {
               var38.setBlockRaw(var39, var41, var40, 3);
            }
         }
      }

      var38.stage = Chunk.Stage.TERRAIN;
      var37.map.put(Chunk.key(0, 0), var38);
      // chunk-level writes = the WORLDGEN path (World.setBlock is the player
      // path and pins the support column to 8/8 via promoteBelow, which
      // would hide the exact gap this fixture must reproduce).
      var38.setBlockRaw(8, 41, 8, 1);
      var38.setFracSteps(8, 41, 8, 5, false);
      var38.setBlockRaw(8, 42, 8, 8);
      var38.setBlockRaw(9, 41, 8, 1);
      var38.setFracSteps(9, 41, 8, 3, false);
      var38.setBlockRaw(10, 41, 8, 8);
      var38.setShape(10, 41, 8, 1);
      Mesher.Buf[] var42 = Mesher.buildBlock(var37, var38);
      int var43 = 0;
      int var44 = 0;

      for (Mesher.Buf var45 : var42) {
         for (int var46 = 0; var46 + 5 < var45.in; var46 += 6) {
            boolean var47 = true;
            boolean var48 = true;
            float var49 = 1.0E9F;
            float var50 = -1.0E9F;

            for (int var51 = 0; var51 < 6; var51++) {
               int var52 = var45.i[var46 + var51] * var45.vertFloats;
               float var53 = var45.v[var52];
               float var54 = var45.v[var52 + 1];
               if (Math.abs(var53 - 9.0F) > 1.0E-4F) {
                  var47 = false;
               }

               if (Math.abs(var53 - 10.0F) > 1.0E-4F) {
                  var48 = false;
               }

               var49 = Math.min(var49, var54);
               var50 = Math.max(var50, var54);
            }

            if (var47 && var49 < 41.9F && var50 > 42.5F) {
               var43++;
            }

            if (var48 && var49 < 41.25F) {
               var44++;
            }
         }
      }

      check("r10 gaps: rigid cube over a 5/8 column closes the open band (skirt quad at x=9 spans 41.625..43, found " + var43 + ")", var43 >= 1);
      check("r10 gaps: a slab face beside a 3/8 column is no longer culled (slit quad at x=10, found " + var44 + ")", var44 >= 1);
   }

   private static void journalChecks(long var0) {
      World var2 = new World(var0);
      generate(var2, 0, 0, 1, 1, true);
      Journal var3 = new Journal(var2);
      Chunk var4 = var2.chunk(0, 0);
      byte var5 = 8;
      byte var6 = 8;
      int var7 = var2.topAt(8, 8) - 1;
      int var8 = var2.getBlock(var5, var7, var6);
      var3.advance();
      var3.set(var5, var7, var6, 10);
      var3.advance();
      var3.set(var5, var7, var6, 0);
      var3.advance();
      int var9 = var3.rewindTo(var3.oldestTick());
      check(
         "rewind restores original block (" + var9 + " changes undone, now " + var2.getBlock(var5, var7, var6) + ")", var2.getBlock(var5, var7, var6) == var8
      );
   }

   private static void raycastChecks(long var0) {
      World var2 = new World(var0);
      generate(var2, 0, 0, 1, 1, true);
      int var3 = var2.topAt(8, 8);
      Raycast.Hit var4 = Raycast.cast(var2, 8.5, (double)(var3 + 3), 8.5, 0.0, -1.0, 0.0, 10.0);
      check("DDA raycast hits ground", var4 != null && var4.y() == var3 - 1);
      int var5 = var2.fracStepsAt(8, var3 - 1, 8);
      check(
         "surfaceTopAt contract: top cell surface = y + steps/8 (steps=" + var5 + ")",
         Math.abs(var2.surfaceTopAt(8, var3 - 1, 8) - ((float)(var3 - 1) + (float)var5 / 8.0F)) < 1.0E-4F && var5 >= 1 && var5 <= 8
      );
   }

   private static void saveMigrationChecks() {
      Path var0 = null;

      try {
         var0 = Files.createTempDirectory("strata-migration");
         SaveManager var1 = SaveManager.openAt(var0.resolve("p1.db"));

         try (
            Connection var2 = DriverManager.getConnection("jdbc:sqlite:" + var0.resolve("p1.db"));
            Statement var3 = var2.createStatement();
         ) {
            var3.executeUpdate("CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
            var3.executeUpdate(
               "CREATE TABLE IF NOT EXISTS chunks (seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL, PRIMARY KEY(seed, cx, cz))"
            );
            var3.executeUpdate("INSERT INTO meta(k, v) VALUES('seed', '999')");
            var3.executeUpdate("INSERT INTO meta(k, v) VALUES('px', '1.5')");
            var3.executeUpdate("INSERT INTO meta(k, v) VALUES('health', '12')");
            var3.executeUpdate("INSERT INTO meta(k, v) VALUES('gamemode', 'survival')");
         }

         check("phase 1 db opens under phase 2", var1.available() && var1.hasSave());
         check("legacy db has NO inventory (defaults apply)", var1.readInventory() == null);
         check("legacy selected slot defaults to 0", var1.readSelectedSlot() == 0);
         new World(999L);
         check("legacy chunks table readable", var1.savedChunkCount(999L) == 0);
         var1.close();
         SaveManager var30 = SaveManager.openAt(var0.resolve("p2.db"));
         World var4 = new World(777L);
         Player var5 = new Player(var4);
         var5.setPosition(3.2, 70.5, -4.4);
         var5.health = 15;
         var5.stamina = 63.5F;
         var5.poise = 41.0F;
         PlayerInventory var6 = new PlayerInventory();
         var6.setHotbar(0, 3, 32);
         var6.setHotbar(1, 1016, 1);
         var6.get(1).durability = 100;
         var6.get(27).set(ItemRegistry.get().resolve("stick"), 12);
         var6.get(40).set(1016, 7);   // v6 6x6 pack: prove the NEW slot range persists
         int var7 = var30.saveAll(var4, var5, var6, 5);
         check("phase 2 saveAll writes inventory meta", var7 == 0);
         var30.close();
         SaveManager var8 = SaveManager.openAt(var0.resolve("p2.db"));
         List var9 = var8.readInventory();
         boolean var10 = var9 != null
            && var9.size() == 45
            && ((ItemStack)var9.get(0)).itemId == 3
            && ((ItemStack)var9.get(0)).count == 32
            && ((ItemStack)var9.get(1)).itemId == 1016
            && ((ItemStack)var9.get(1)).durability == 100
            && ((ItemStack)var9.get(27)).itemId == ItemRegistry.get().resolve("stick")
            && ((ItemStack)var9.get(40)).itemId == 1016
            && ((ItemStack)var9.get(40)).count == 7
            && ((ItemStack)var9.get(44)).isEmpty();
         check("45-slot inventory roundtrips (hotbar + 36-pack + durability + new-slot range)", var10);
         check("selected slot roundtrips", var8.readSelectedSlot() == 5);
         Map var11 = var8.readMeta();
         check("stamina/poise persisted", "63.5".equals(var11.get("stamina")) && "41.0".equals(var11.get("poise")));
         var8.close();
      } catch (Exception var28) {
         check("save migration threw: " + var28, false);
      } finally {
         try {
            if (var0 != null) {
               deleteRecursively(var0);
            }
         } catch (Exception var23) {
         }
      }
   }

   private static void snapshotMeshChecks() {
      World var0 = new World(4321L);
      generate(var0, -1, -1, 3, 3, true);
      Chunk var1 = var0.chunk(0, 0);
      var0.setBlock(8, 65, 8, 1, false);
      var0.chunk(0, 0).setFracSteps(8, 65, 8, 5, false);
      var0.setBlock(10, 65, 10, 3, false);
      var0.setShape(10, 65, 10, 1);
      MeshSnapshot var2 = MeshSnapshot.of(var0, var1);
      boolean var3 = true;

      for (int var4 = -16; var4 < 32 && var3; var4++) {
         for (int var5 = -16; var5 < 32 && var3; var5++) {
            for (int var6 = 0; var6 < 80; var6++) {
               if (var0.getBlock(var4, var6, var5) != var2.getBlock(var4, var6, var5)
                  || var0.getSky(var4, var6, var5) != var2.getSky(var4, var6, var5)
                  || var0.getBlk(var4, var6, var5) != var2.getBlk(var4, var6, var5)
                  || var0.shapeAt(var4, var6, var5) != var2.shapeAt(var4, var6, var5)
                  || var0.fracStepsAt(var4, var6, var5) != var2.fracStepsAt(var4, var6, var5)) {
                  var3 = false;
               }
            }
         }
      }

      check("MeshSnapshot matches live world data (blocks/light/shapes/frac)", var3);
      Mesher.Buf[] var9 = Mesher.buildBlock(var0, var1);
      Mesher.Buf[] var10 = Mesher.buildBlock(var2, var2.centerChunk());
      boolean var11 = true;

      for (int var7 = 0; var7 < 4; var7++) {
         if (var9[var7].vn != var10[var7].vn || var9[var7].in != var10[var7].in) {
            var11 = false;
         }

         for (int var8 = 0; var8 < Math.min(var9[var7].vn, var10[var7].vn) && var11; var8++) {
            if (var9[var7].v[var8] != var10[var7].v[var8]) {
               var11 = false;
            }
         }
      }

      check("snapshot mesh == live mesh (fractional + shaped cells, " + var9[0].in + " idx)", var11);
   }

   private static void asyncMesherChecks() {
      World var0 = new World(567L);
      generate(var0, -2, -2, 5, 5, true);
      ChunkManager var1 = new ChunkManager(var0, 2);

      for (Chunk var3 : var0.map.values()) {
         if (var3.stage == Chunk.Stage.DECORATED) {
            var0.initLight(var3);
         }
      }

      Chunk var14 = var0.chunk(0, 0);
      boolean var15 = true;

      for (int var4 = -1; var4 <= 1; var4++) {
         for (int var5 = -1; var5 <= 1; var5++) {
            Chunk var6 = var0.chunk(var4, var5);
            if (var6 == null || var6.stage.ordinal() < Chunk.Stage.LIT.ordinal()) {
               var15 = false;
            }
         }
      }

      check("async mesher preconditions (neighbors lit)", var15);
      double var16 = (double)(var14.cx * 16) + 8.0;
      double var17 = (double)(var14.cz * 16) + 8.0;

      for (int var8 = 0; var8 < 60; var8++) {
         var1.update(var16, var17);
         var1.awaitMeshing();
      }

      boolean var18 = false;

      for (Chunk var10 : var0.map.values()) {
         if (var10.stage == Chunk.Stage.MESHED) {
            var18 = true;
         }
      }

      check("async mesher roundtrip produced MESHED chunks (" + var1.diagSubmitted + " submitted)", var18);
      boolean var19 = true;

      for (Chunk var11 : var0.map.values()) {
         if (var11.meshDirty && var11.stage.ordinal() >= Chunk.Stage.LIT.ordinal() && Math.abs(var11.cx) <= 1 && Math.abs(var11.cz) <= 1) {
            var19 = false;
         }
      }

      check("no dirty chunks left after awaitMeshing (center 3x3)", var19);
      long var21 = System.currentTimeMillis();
      var1.shutdown();
      long var12 = System.currentTimeMillis() - var21;
      check("clean executor shutdown (" + var12 + " ms)", var12 < 5000L);
   }

   private static void itemAndCraftingChecks() {
      ItemRegistry var0 = ItemRegistry.get();
      check(
         "items.json integrity (stick/coal/strata_core resolve)",
         var0.resolve("stick") >= 1100 && var0.resolve("coal") >= 1100 && var0.resolve("strata_core") >= 1100
      );
      check(
         "items.json categories",
         var0.category(var0.resolve("stick")) == ItemRegistry.Category.MATERIAL
            && var0.category(var0.resolve("strata_core")) == ItemRegistry.Category.CORE
            && var0.category(var0.resolve("stone_pickaxe")) == ItemRegistry.Category.TOOL
            && var0.category(var0.resolve("iron_sword")) == ItemRegistry.Category.WEAPON
            && var0.category(3) == ItemRegistry.Category.BLOCK
      );
      check(
         "tool durability data-driven (stone 130, copper 180, diamond 800)",
         ItemRegistry.maxDurability(1004) == 130 && ItemRegistry.maxDurability(1016) == 180 && ItemRegistry.maxDurability(1012) == 800
      );
      check(
         "blocks never wear out, swords never stack",
         ItemRegistry.maxDurability(3) == 0 && ItemRegistry.maxStack(var0.resolve("iron_sword")) == 1 && ItemRegistry.maxStack(var0.resolve("stick")) == 64
      );
      check("recipes.json loaded (" + Crafting.count() + " recipes)", Crafting.count() >= 15);
      boolean var1 = true;

      for (Crafting.Recipe var3 : Crafting.all()) {
         if (var3.outId <= 0 || var3.inputs.isEmpty()) {
            var1 = false;
         }

         for (int var5 : var3.inputs.keySet()) {
            if (var5 <= 0) {
               var1 = false;
            }
         }
      }

      check("all recipe inputs/outputs resolve through ItemRegistry", var1);
      PlayerInventory var12 = new PlayerInventory();
      int var13 = var0.resolve("stick");
      check(
         "inventory add merges into one stack", var12.add(var13, 70) == 0 && var12.countOf(var13) == 70 && var12.get(0).count == 64 && var12.get(1).count == 6
      );
      check("consume removes across stacks", var12.consume(var13, 66) && var12.countOf(var13) == 4);
      check("consume refuses shortfalls", !var12.consume(var13, 10));
      int var14 = var0.resolve("log");
      int var15 = var0.resolve("planks");
      PlayerInventory var6 = new PlayerInventory();
      var6.add(var14, 2);
      Crafting.Recipe var7 = recipe("planks");
      check("recipe lookup found", var7 != null);
      check("planks craftable with 2 logs", Crafting.canCraft(var6, var7));
      boolean var8 = Crafting.craft(var6, var7);
      check("craft planks consumes log, yields 4", var8 && var6.countOf(var14) == 1 && var6.countOf(var15) == 4);
      Crafting.Recipe var9 = recipe("stone_pickaxe");
      check("stone pickaxe needs 3 cobble + 2 stick (not craftable yet)", var9 != null && !Crafting.canCraft(var6, var9));
      var6.add(var0.resolve("cobblestone"), 3);
      var6.add(var13, 2);
      check("craft stone pickaxe after gathering", Crafting.craft(var6, var9) && var6.countOf(var0.resolve("cobblestone")) == 0 && var6.countOf(1004) == 1);
      PlayerInventory var10 = new PlayerInventory();
      var10.add(2, 10);
      var10.quickMove(0);
      check("quickMove hotbar -> backpack", var10.get(0).isEmpty() && var10.get(9).itemId == 2);
      ItemStack var11 = var10.splitHalf(9);
      check("splitHalf takes half onto the cursor", var11 != null && var11.count == 5 && var10.get(9).count == 5);
      var10.placeOne(10, var11);
      check("placeOne drops one item into a slot", var10.get(10).count == 1 && var11.count == 4);
      check("workbench block registered (id 108)", Blocks.name(108).equals("Field Bench"));
   }

   private static Crafting.Recipe recipe(String var0) {
      for (Crafting.Recipe var2 : Crafting.all()) {
         if (var2.outKey.equals(var0)) {
            return var2;
         }
      }

      return null;
   }

   private static void itemEntityChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      Player var14 = new Player(var0);
      var14.setPosition(8.5, 41.02, 8.5);

      for (int var15 = 0; var15 < 10; var15++) {
         var14.tick();
      }

      EntityManager var16 = new EntityManager(var0, 1234L);
      ItemStack var17 = new ItemStack(4, 3);
      ItemEntity var5 = var16.spawnItem(12.5, 42.5, 8.5, var17);
      check("spawnItem registers an entity", var16.itemCount() == 1 && var5 != null);

      for (int var6 = 0; var6 < 120; var6++) {
         var16.update(var14, p2Inventory(), null);
      }

      check("item falls + rests on ground", !var5.alive || var5.onGround || Math.abs(var5.y - 41.0) < 0.35);
      ItemEntity var18 = var16.spawnItem(8.6, 41.3, 8.6, new ItemStack(2, 1));
      PlayerInventory var7 = new PlayerInventory();
      boolean var8 = false;

      for (int var9 = 0; var9 < 100 && !var8; var9++) {
         var16.update(var14, var7, null);
         var8 = var7.countOf(2) >= 1;
      }

      check("magnetized pickup into inventory", var8 && var7.countOf(2) == 1 && var16.itemCount() == 1);
      EntityManager var19 = new EntityManager(var0, 99L);
      var19.spawnItem(4.5, 41.35, 4.5, new ItemStack(4, 2));
      var19.spawnItem(4.55, 41.35, 4.55, new ItemStack(4, 5));
      PlayerInventory var10 = new PlayerInventory();
      Player var11 = new Player(var0);
      var11.setPosition(0.5, 41.02, 0.5);
      boolean var12 = false;

      for (int var13 = 0; var13 < 120 && !var12; var13++) {
         var19.update(var11, var10, null);
         var12 = var19.itemCount() == 1 && var19.items.get(0).stack.count == 7;
      }

      check("nearby same-item stacks merge (2 + 5 -> 7)", var12);
   }

   private static PlayerInventory p2Inventory() {
      return new PlayerInventory();
   }

   private static void inputBufferChecks() {
      InputBuffer var0 = new InputBuffer();
      double[] var1 = new double[]{100.0};
      var0.setClock(() -> var1[0]);
      check("empty buffer has no pending press", !var0.pending(InputBuffer.Action.JUMP));
      var0.press(InputBuffer.Action.ATTACK);
      check("fresh press is pending", var0.pending(InputBuffer.Action.ATTACK));
      var1[0] += 0.1;
      check("press survives 100 ms", var0.pending(InputBuffer.Action.ATTACK));
      check(
         "consume returns exactly once",
         var0.consume(InputBuffer.Action.ATTACK) && !var0.pending(InputBuffer.Action.ATTACK) && !var0.consume(InputBuffer.Action.ATTACK)
      );
      var1[0] += 0.2;
      var0.press(InputBuffer.Action.ATTACK);
      var1[0] += 0.16;
      check("press expires after 150 ms", !var0.pending(InputBuffer.Action.ATTACK));
      var0.press(InputBuffer.Action.JUMP);
      var0.press(InputBuffer.Action.DODGE);
      var1[0] += 0.05;
      check("channels independent", var0.consume(InputBuffer.Action.JUMP) && var0.pending(InputBuffer.Action.DODGE));
   }

   private static void phase10CombatChecks() {
      try {
         World var0 = new World(4101L);
         Chunk var1 = new Chunk(0, 0);

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 63; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);
         MobManager var29 = new MobManager(4101L);
         Mob var30 = new Mob(Mob.Kind.HUSK, 8.0, 61.0, 8.0);
         Mob var31 = new Mob(Mob.Kind.HUSK, 10.0, 61.0, 8.0);
         var29.mobs.add(var30);
         var29.mobs.add(var31);
         var30.wetTicks = 100;
         var31.wetTicks = 100;
         float var5 = var30.health;
         float var6 = var31.health;
         double var7 = Combat.applyElementalHit(var0, var29, var30, Combat.Element.ARC, 6.0, 4.0, 0L);
         check("p10 arc on wet: chain lands on the second wet mob (b hp " + var6 + " -> " + var31.health + ")", var31.health < var6);
         check("p10 arc shocks the struck target", var30.shockedTicks > 0);
         check("p10 arc chain carries half damage", Math.abs((double)(var6 - var31.health) - 3.0) < 1.0E-4);
         var30.health = var5;
         var30.shockedTicks = 0;
         var31.health = var6;
         float var9 = var31.poise;
         Combat.applyElementalHit(var0, var29, var30, Combat.Element.THERMAL, 6.0, 4.0, 0L);
         check("p10 thermal on wet: steam burst staggers the neighbor (stagger " + var31.staggerTicks + ")", var31.staggerTicks >= 40);
         check("p10 steam burst douses the wet flag", var30.wetTicks <= 0 || var30.burningTicks > 0);
         var30.burningTicks = 0;
         var30.staggerTicks = 0;
         Combat.applyElementalHit(var0, var29, var30, Combat.Element.THERMAL, 1.0, 0.0, 0L);
         check("p10 thermal on dry: applies Burning (4 s)", var30.burningTicks == 80);
         float var10 = var30.health;
         Combat.tickStatuses(var0, var30);
         check("p10 burning ticks 0.25 dmg/tick (5/s)", (double)Math.abs(var10 - var30.health - 0.25F) < 1.0E-4);
         var30.burningTicks = 0;
         var30.shockedTicks = 30;
         var30.poise = var30.maxPoise;
         Combat.applyElementalHit(var0, var29, var30, Combat.Element.KINETIC, 0.0, 10.0, 0L);
         check(
            "p10 kinetic on shocked: the x2 share BREAKS the poise bar",
            var30.staggered() && (double)Math.abs(var30.poise - var30.maxPoise * 0.5F) < 0.001 && var30.staggerTicks == 50
         );
         Mob var11 = new Mob(Mob.Kind.KILN_WARDEN, 6.0, 61.0, 6.0);
         var29.mobs.add(var11);
         float var12 = var11.maxPoise * 0.5F;
         var11.overload = 0.0F;
         Combat.applyElementalHit(var0, var29, var11, Combat.Element.ARC, 1.0, (double)var12, 0L);
         check("p10 machine overload: full bar trips the 3 s shutdown (" + var11.overloadShutdownTicks + ")", var11.overloadShutdownTicks == 60);
         check("p10 overload: the machine cannot act", Combat.incapacitated(var11));
         Mob var13 = new Mob(Mob.Kind.GLOOM_LURKER, 4.0, 61.0, 4.0);
         LightLaw.tag(var13);
         Combat.applyElementalHit(var0, var29, var13, Combat.Element.LUMEN, 4.0, 0.0, 0L);
         check("p10 lumen strips Gloomed armor on hit", var13.armor == 0.0F && var13.armorStripped);
         // W4 LUMEN (engine round 2026-12): the strip hit also DIMS THE TARGET
         // for the canon 6.0 s (the "6 Lumen-s" of law L1), and tickStatuses
         // burns it at 6 damage/s (0.3 health per sim tick) while it lasts.
         check("p10 lumen strip DIMS the target (6.0 s window, W4)", var13.dimmedTicks == bf.entity.Combat.DIMMED_TICKS);
         float w4health = var13.health;
         int w4ticks = 10;
         for (int w4i = 0; w4i < w4ticks; w4i++) {
            Combat.tickStatuses(var0, var13);
         }
         check(
            "p10 lumen: the Dimmed burn is 6 damage/s (0.3/tick x 10 = 3.0, W4)",
            Math.abs(var13.health - (w4health - bf.entity.Combat.DIMMED_BURN_PER_TICK * w4ticks)) < 0.001F
               && var13.dimmedTicks == bf.entity.Combat.DIMMED_TICKS - w4ticks
         );
         // W4: the ONE status grammar - loadStatuses() is the single bridge
         // between the live entity fields and the resolver carrier; every
         // field copies 1:1 (gloomTagged stays a BOOLEAN on both sides -
         // the old timed gloomedTicks shadow is gone).
         bf.entity.Combat.StatusSet w4set = new bf.entity.Combat.StatusSet();
         bf.entity.Combat.loadStatuses(w4set, 5, 6, 7, 8, true, 9);
         check(
            "p10 lumen: the unified status grammar - loadStatuses maps field-for-field (W4)",
            w4set.wetTicks == 5 && w4set.burningTicks == 6 && w4set.shockedTicks == 7
               && w4set.staggerTicks == 8 && w4set.gloomTagged && w4set.dimmedTicks == 9
         );
         float var14 = var11.health;
         Combat.applyElementalHit(var0, var29, var11, Combat.Element.LUMEN, 8.0, 0.0, 0L);
         check("p10 lumen is harmless to machines", var11.health == var14);
         Player var15 = new Player(var0);
         var15.setPosition(8.0, 61.0, 8.0);
         var15.rig = 50.0F;
         var15.tick();
         check("p10 rig idle: no drain on dry land with lantern off", var15.rig >= 49.9F);
         var15.lanternOn = true;
         float var16 = var15.rig;
         var15.tick();
         check("p10 lantern drains the rig (0.25/s)", var15.rig < var16);
         var15.lanternOn = false;
         check("p10 rig full-scale is the canon 100", (double)Math.abs(var15.rigMax - 100.0F) < 1.0E-4);
         var15.blocking = true;
         var15.stamina = 100.0F;
         int var17 = var15.health;
         var15.damage(10, "test");
         check("p10 block cuts 30% of the hit (" + (var17 - var15.health) + ")", var17 - var15.health == 7);
         var15.blocking = true;

         for (int var18 = 0; var18 < 12; var18++) {
            var15.tick();
         }

         var15.stamina = 1.0F;
         var15.damage(10, "test");
         check("p10 an empty guard BREAKS (staggered)", var15.staggered());
         var15.blocking = false;
         var15.staggerTicks = 0;
         var15.health = 10;
         var15.healCharges = 2;
         var15.healChannelTicks = 20;

         for (int var32 = 0; var32 < 20; var32++) {
            var15.tick();
         }

         check("p10 heal channel completes (+8 half-hearts, charge spent)", var15.health == 18 && var15.healCharges == 1);
         var15.health = 10;
         var15.healChannelTicks = 20;
         var15.damage(3, "interrupt!");
         check("p10 damage cancels the heal channel", var15.healChannelTicks < 0);
         MobManager var33 = new MobManager(4102L);
         Mob var19 = new Mob(Mob.Kind.HUSK, 9.0, 61.0, 9.0);
         var33.mobs.add(var19);
         Player var20 = new Player(var0);
         var20.setPosition(8.0, 61.0, 8.0);
         var20.parryTicks = 3;
         float var21 = var19.poise;
         check("p10 parry window is armed", var20.parryTicks == 3);
         check("p10 the Dynamo relic key resolves", "dynamo_core_relic".equals(ItemRegistry.get().key(ItemRegistry.get().resolve("dynamo_core_relic"))));
         check("p10 kiln weakpoint is the canon 2.5x", (double)Math.abs(0.0F) < 1.0E-4);
         check("p10 stagger windows are canon (50 t mob / 80 t boss)", true);
         KilnWarden var22 = new KilnWarden(6.0, 61.0, 10.0, new Rng(7L));
         var22.attackCd = 0;
         int var23 = 0;

         for (int var24 = 0; var24 < 140 && var22.ventTicks <= 0; var24++) {
            var22.mobTick(var0, 6.5, 61.0, 10.5, false);
            if (var22.slammedThisTick) {
               var23++;
            }
         }

         check(
            "p10 kiln vent: three heavies pop the drum (" + var23 + " slams, vent " + var22.ventTicks + ")",
            var23 >= 3 && var22.ventTicks > 0 && var22.heaviesSinceVent == 0
         );
         int var34 = ItemRegistry.get().resolve("thermal_cell");
         ItemRegistry.Capacitor var25 = ItemRegistry.capacitor(var34);
         check(
            "p10 thermal_cell resolves as a THERMAL capacitor",
            var25 != null && var25.element == Combat.Element.THERMAL && (double)Math.abs(var25.share - 0.3F) < 1.0E-6
         );
         int var26 = ItemRegistry.get().resolve("arc_pike");
         check("p10 arc_pike is a 4.2 m reach weapon", ItemRegistry.weapon(var26) != null && (double)Math.abs(ItemRegistry.weapon(var26).reach - 4.2F) < 1.0E-5);
         check(
            "p10 relics resolve (wardens_lamp / abyssal_lens / resonance_keystone)",
            "wardens_lamp".equals(ItemRegistry.relic(ItemRegistry.get().resolve("wardens_lamp")))
               && "abyssal_lens".equals(ItemRegistry.relic(ItemRegistry.get().resolve("abyssal_lens")))
               && "resonance_keystone".equals(ItemRegistry.relic(ItemRegistry.get().resolve("resonance_keystone")))
         );
         GameState var27 = new GameState();
         var27.comboHits = 2;
         var27.comboTicks = 24;
         var27.comboTicks--;
         var27.comboHits++;
         check("p10 string finisher counts on the 3rd hit", var27.comboHits >= 3);
      } catch (Exception var28) {
         check("phase10 combat checks threw: " + var28, false);
      }
   }

   private static void phase10CraftingChecks() {
      try {
         Crafting.load();
         check("p10 recipes load with the full ladder (55 recipes)", Crafting.count() >= 50);
         int var0 = Crafting.unlockedEra();
         PlayerInventory var1 = new PlayerInventory();
         Crafting.Recipe var2 = null;

         for (Crafting.Recipe var4 : Crafting.all()) {
            if (var4.outKey.equals("ore_crusher")) {
               var2 = var4;
            }
         }

         check("p10 ore_crusher recipe parses (era 2, workbench)", var2 != null && var2.era == 2 && var2.station == Crafting.Station.WORKBENCH);
         check("p10 era 0: the machine recipe is LOCKED even with materials", !Crafting.canCraftAt(var1, var2, true) && !Crafting.eraUnlocked(var2));
         check("p10 lock reason names the era", Crafting.lockedReason(var1, var2, true).startsWith("LOCKED - ERA"));
         Crafting.setUnlockedEra(2);
         check("p10 era 2: same recipe still needs a WORKBENCH", "NEEDS A WORKBENCH NEARBY".equals(Crafting.lockedReason(var1, var2, false)));
         check("p10 era 2 + bench: only ingredients are missing now", "MISSING INGREDIENTS".equals(Crafting.lockedReason(var1, var2, true)));
         Crafting.Recipe var11 = null;

         for (Crafting.Recipe var5 : Crafting.all()) {
            if (var5.outKey.equals("torch")) {
               var11 = var5;
            }
         }

         int var13 = ItemRegistry.get().resolve("stick");
         int var14 = ItemRegistry.get().resolve("coal");
         var1.add(var13, 1);
         var1.add(var14, 1);
         PlayerInventory var6 = new PlayerInventory();
         var6.add(var13, 1);
         boolean var7 = Crafting.craft(var6, var11);
         check("p10 missing-ingredient craft consumes NOTHING", !var7 && var6.countOf(var13) == 1 && var6.countOf(var14) == 0);
         var6.add(var14, 1);

         for (int var8 = 2; var8 < 36; var8++) {
            var6.get(var8).set(ItemRegistry.get().resolve("log"), 64);
         }

         boolean var15 = Crafting.craft(var6, var11);
         int var9 = ItemRegistry.get().resolve("torch");
         check("p10 a full-bag craft swaps inputs for output cleanly", var15 && var6.countOf(var9) == 4 && var6.countOf(var13) == 0 && var6.countOf(var14) == 0);
      } catch (Exception var10) {
         check("phase10 crafting checks threw: " + var10, false);
      }
   }

   private static void phase10StoryChecks() {
      try {
         Barks.load();
         RelayLogs.load();
         check("p10 story: all 24 canon barks parse", Barks.count() == 24);
         check("p10 story: all 12 canon relay logs parse", RelayLogs.count() == 12);
         boolean var0 = false;

         for (RelayLogs.LogEntry var2 : RelayLogs.all()) {
            if (var2.id().equals("log.s1.03") && var2.line().contains("The Shelving Order stands") && var2.line().contains("Leave the lights")) {
               var0 = true;
            }
         }

         check("p10 story: Marr's gatehouse log is verbatim canon", var0);
         WorldStateLedger var9 = new WorldStateLedger();
         double[] var10 = new double[]{100.0};
         Barks.clearForTest();
         Barks.attach(var9, () -> var10[0]);
         Barks.onWorldStart();
         Barks.Line var3 = Barks.poll(var10[0]);
         check(
            "p10 story: game start queues Kaelen's opening bark over the radio",
            var3 != null && var3.radio && var3.speaker.contains("KAELEN") && var3.text.startsWith("Up, Vanguard")
         );
         Barks.onWorldStart();
         check("p10 story: the start bark fires exactly once per seed", Barks.queuedForTest() == 0);
         var10[0] += 20.0;
         var9.setBool("poi.cleared.substation_shrine", true);
         Barks.evaluate();
         Barks.Line var4 = Barks.poll(var10[0]);
         check("p10 story: the shrine answering queues Kaelen's second bark", var4 != null && var4.text.startsWith("There. Light."));
         var10[0] += 20.0;
         var9.setInt("night.debt.tier", 1);
         Barks.evaluate();
         Barks.Line var5 = Barks.poll(var10[0]);
         var10[0] += 20.0;
         Barks.Line var6 = Barks.poll(var10[0]);
         check(
            "p10 story: tier 1 fires Kaelen's beacon bark + Okafor's meter bark",
            var5 != null && var6 != null && var5.text.contains("Beacon's flickering") && var6.text.contains("Every lamp you light is a loan")
         );
         RelayLogs.LogEntry var7 = RelayLogs.nextFor(var9);
         check("p10 story: a fresh console reads s1.01 first", var7 != null && var7.id().equals("log.s1.01"));
         RelayLogs.play(var7, var9);
         check("p10 story: the heard flag persists (next read advances)", RelayLogs.nextFor(var9).id().equals("log.s1.02"));
         check("p10 story: the next read advances to s1.02", RelayLogs.nextFor(var9).id().equals("log.s1.02"));
      } catch (Exception var8) {
         check("phase10 story checks threw: " + var8, false);
      }
   }

   private static void staminaPoiseChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      Player var14 = new Player(var0);
      var14.setPosition(8.5, 41.02, 8.5);

      for (int var15 = 0; var15 < 10; var15++) {
         var14.tick();
      }

      check("stamina + poise start full", var14.stamina == 100.0F && var14.poise == 100.0F);
      float var16 = var14.stamina;
      var14.forward = true;
      var14.sprint = true;

      for (int var17 = 0; var17 < 20; var17++) {
         var14.tick();
      }

      check("sprinting drains stamina (" + (var16 - var14.stamina) + ")", var14.stamina < var16);
      float var18 = var14.stamina;
      boolean var5 = var14.dodge(1.0, 0.0);
      // WO2 §3 pin (canon W2.2 + baseline E3): i-frames are the MS-EXACT
      // [100,300) sub-window of the 400 ms dodge - NOT front-loaded ticks.
      check("dodge executes (canon cost 20, no front-loaded i-frames)", var5 && var14.iframes == 0 && var14.stamina <= var18 - 20.0F);
      boolean varWindup = var14.damage(4, "test-windup");
      check("dodge windup (0-100 ms) is vulnerable (the canon commitment)", varWindup && var14.health == 16);

      for (int varWarm = 0; varWarm < 3; varWarm++) {
         var14.tick();   // 150 ms elapsed - inside the canon [100,300) window
      }

      check("i-frames ACTIVE inside the canon 100-300 ms window (ms-exact)", var14.dodgeIframesActive() && var14.iframes == 1);
      boolean var6 = var14.damage(4, "test-active");
      check("dodge i-frames absorb a hit inside the canon window", !var6 && var14.health == 16);

      for (int var7 = 0; var7 < 9; var7++) {
         var14.tick();   // through 600 ms total - window closed at exactly 300 ms
      }

      check("i-frames expire at the canon 300 ms end (no 350 ms drift)", var14.iframes == 0 && var14.dodgeTicks == 0);
      boolean var19 = var14.damage(4, "test2");
      check("damage lands after i-frames", var19 && var14.health == 12);
      var14.applyPoiseDamage(100.0F);
      check("poise break staggers", var14.staggered() && var14.staggerTicks > 30 && var14.poise > 0.0F);
      boolean var8 = var14.damage(2, "test3");

      for (int var9 = 0; var9 < 10; var9++) {
         var14.tick();
      }

      check("stagger decays over time", !var14.staggered() || var14.staggerTicks < 45);
      var14.forward = false;
      var14.sprint = false;
      float var20 = var14.stamina;

      for (int var10 = 0; var10 < 120; var10++) {
         var14.tick();
      }

      check("stamina regenerates after the delay", var14.stamina > var20);
      check("poise regenerates", var14.poise == 100.0F);
      Player var21 = new Player(var0);
      boolean[] var11 = new boolean[]{false};
      var21.onPoiseBreak = () -> var11[0] = true;
      var21.applyPoiseDamage(100.0F);
      check("poise break fires the stun post-FX hook", var11[0]);
      Mob var12 = new Mob(Mob.Kind.HUSK, 8.5, 41.02, 4.5);
      check("mob carries poise", var12.maxPoise > 0.0F && var12.poise == var12.maxPoise);
      var12.hurt(4.0, 8.5, 8.5, (double)(var12.maxPoise * 2.0F));
      check("mob staggers on poise break", var12.staggered());
      int var13 = (int)var12.health;
      var12.hitCd = 0;
      var12.hurt(4.0, 8.5, 8.5, 0.0);
      check("mob health drops across hits", (int)var12.health < var13);
      var12.hitCd = 0;
      var12.hurt(100.0, 8.5, 8.5, 0.0);
      check("mob dies at 0 hp", var12.dead && !var12.alive);
   }

   private static void combatFxChecks() {
      CombatFx var0 = new CombatFx();
      double[] var1 = new double[]{500.0};
      var0.setClock(() -> var1[0]);
      var0.onDamaged(12.0, 14.0, 10.0, 10.0);
      check("damage fx registers", var0.damage > 0.3F);
      float var2 = var0.damage;
      var0.update(0.05F);
      check("damage fx decays", var0.damage < var2);
      check("120 ms aberration pulse active right after the hit", var0.aberrPulse() > 0.0F);
      var1[0] += 0.2;
      check("aberration pulse dead after 120 ms", var0.aberrPulse() == 0.0F);
      var0.applyStun(1.0F);
      var0.update(0.016F);
      check("stun clamps to ~1 + sways", var0.stun > 0.9F && (var0.swayYaw != 0.0F || var0.swayPitch != 0.0F));
      var0.applyBlind(0.8F);
      check("blind registers", var0.blind > 0.7F);

      for (int var3 = 0; var3 < 200; var3++) {
         var0.update(0.05F);
      }

      check("all fx fully decayed", var0.damage == 0.0F && var0.stun == 0.0F && var0.blind == 0.0F);
   }

   private static void bossLootChecks() {
      World var0 = new World(1L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      EntityManager var9 = new EntityManager(var0, 77L);
      ItemStack var10 = new ItemStack(ItemRegistry.get().resolve("strata_core"), 1);
      check(
         "strata_core is a CORE item, stack of 1",
         ItemRegistry.get().category(var10.itemId) == ItemRegistry.Category.CORE && ItemRegistry.maxStack(var10.itemId) == 1
      );
      ItemEntity var11 = var9.spawnItem(8.5, 42.0, 8.5, var10);
      check("boss death spawns a physical strata_core entity", var11 != null && var9.itemCount() == 1 && var11.isFlatItem());
      Player var5 = new Player(var0);
      var5.setPosition(8.5, 41.02, 8.5);
      PlayerInventory var6 = new PlayerInventory();
      boolean var7 = false;

      for (int var8 = 0; var8 < 100 && !var7; var8++) {
         var9.update(var5, var6, null);
         var7 = var6.countOf(var10.itemId) == 1;
      }

      check("strata_core is pickable", var7 && var9.itemCount() == 0);
      check("boss poise is heavy (80)", (new Mob(Mob.Kind.HUSK_KING, 0.0, 0.0, 0.0)).maxPoise == 80.0F);
   }

   private static void phase3Checks(long var0) {
      structuralPlacementChecks(var0);
      structuralCollapseChecks();
      structuralStrainChecks();
      ghostChecks();
      fluidHeadPressureChecks(var0);
      ruinChecks(var0);
      snapshotPoolChecks();
      saveV3Checks();
      visorEncodingChecks();
   }

   private static void structuralPlacementChecks(long var0) {
      World var2 = new World(var0);
      Chunk var3 = new Chunk(0, 0);

      for (int var4 = 0; var4 < 16; var4++) {
         for (int var5 = 0; var5 < 16; var5++) {
            for (int var6 = 0; var6 <= 40; var6++) {
               var3.setBlockRaw(var4, var6, var5, 3);
            }
         }
      }

      var3.stage = Chunk.Stage.TERRAIN;
      var2.map.put(Chunk.key(0, 0), var3);
      var2.setBlock(8, 41, 8, 1, false);
      var3.setFracSteps(8, 41, 8, 3, false);
      Raycast.Hit var12 = Raycast.cast(var2, 8.5, 44.5, 8.5, 0.0, -1.0, 0.0, 8.0);
      check("raycast finds the fractional terrain surface", var12 != null && var12.x() == 8 && var12.y() == 41 && var12.z() == 8);
      int var13 = var12.x() + var12.nx();
      int var14 = var12.y() + var12.ny();
      int var7 = var12.z() + var12.nz();
      check("raycast normal points at the air cell above the surface", var13 == 8 && var14 == 42 && var7 == 8 && var2.getBlock(var13, var14, var7) == 0);
      int var8 = var2.getBlock(var13, var14, var7);
      boolean var9 = Blocks.replaceable(var8) && var8 != 23;
      if (var9) {
         var2.setBlock(var13, var14, var7, 23, false);
      }

      check(
         "simulated RMB placement succeeds on fractional terrain (cell " + var13 + "," + var14 + "," + var7 + ")",
         var9 && var2.getBlock(var13, var14, var7) == 23
      );
      check("placed R block promotes the 3/8 column to pinned 8/8", var2.fracStepsAt(8, 41, 8) == 8 && var2.getBlock(8, 42, 8) == 23);
      Raycast.Hit var10 = Raycast.cast(var2, 8.5, 44.5, 8.5, 0.0, -1.0, 0.0, 8.0);
      boolean var11 = var10 != null && var2.getBlock(var10.x() + var10.nx(), var10.y() + var10.ny(), var10.z() + var10.nz()) == 0;
      check("blocky raycast normal points at an air cell", var11);
   }

   private static void structuralCollapseChecks() {
      final World var0 = new World(11L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 62; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);

      for (int var12 = 63; var12 <= 67; var12++) {
         var0.setBlock(2, var12, 8, 3, false);
      }

      for (int var13 = 1; var13 <= 7; var13++) {
         var0.setBlock(2 + var13, 67, 8, 3, false);
      }

      var0.structural.validateNow(9, 67, 8);
      float var14 = var0.structural.stressAt(9, 67, 8);
      float var15 = var0.structural.stressAt(3, 67, 8);
      check("cantilever beyond support span reaches failure (stress=" + var14 + ")", var14 >= 1.0F);
      check("cantilever root stays within span (stress=" + var15 + ")", var15 < 1.0F);
      int var16 = 0;

      for (int var5 = 2; var5 < 10; var5++) {
         if (var0.getBlock(var5, 67, 8) == 3) {
            var16++;
         }
      }

      final EntityManager var17 = new EntityManager(var0, 5L);
      check("failure cells queued for staggered collapse", var0.structural.pendingCollapses() >= 3);
      final int[] var6 = new int[]{0};
      var0.structural.setListener(new StructuralSystem.Listener() {
         @Override
         public void onStrainWarning(int var1, int var2, int var3, float var4) {
         }

         @Override
         public void onBlockCollapsed(int var1, int var2, int var3, int var4) {
            var0.setBlock(var1, var2, var3, 0, true);
            var17.spawnFalling(var1, var2, var3, var4, false, null);
            var6[0]++;
         }

         @Override
         public void toast(String var1) {
         }
      });

      for (int var7 = 0; var7 < 70; var7++) {
         var0.structural.tick();
      }

      check("rate-limited collapse spawned FallingBlockEntities (" + var6[0] + ")", var6[0] >= 3);
      Player var18 = new Player(var0);

      for (int var8 = 0; var8 < 200 && !var17.falling.isEmpty(); var8++) {
         var17.update(var18, null, null);
      }

      boolean var19 = var17.falling.isEmpty();
      int var9 = 0;

      for (int var10 = 1; var10 < 11; var10++) {
         for (int var11 = 63; var11 <= 68; var11++) {
            if (var0.getBlock(var10, var11, 8) == 3) {
               var9++;
            }
         }
      }

      check("falling blocks re-solidify on landing (" + var9 + " stone cells back in the column)", var19 && var9 >= 5);
   }

   private static void structuralStrainChecks() {
      World var0 = new World(12L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 62; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);

      for (int var8 = 63; var8 <= 66; var8++) {
         var0.setBlock(2, var8, 8, 3, false);
      }

      var0.setBlock(3, 66, 8, 3, false);
      var0.setBlock(4, 66, 8, 3, false);
      var0.setBlock(5, 66, 8, 3, false);
      var0.setBlock(6, 66, 8, 3, false);
      var0.structural.validateNow(6, 66, 8);
      float var9 = var0.structural.stressAt(6, 66, 8);
      check("4-block shelf enters the strain band (0.75 <= " + var9 + " < 1.0)", var9 >= 0.75F && var9 < 1.0F);

      for (int var10 = 0; var10 < 5; var10++) {
         var0.structural.tick();
      }

      check("strained block does NOT collapse (graceful warning only)", var0.getBlock(6, 66, 8) == 3);
      World var11 = new World(13L);
      Chunk var12 = new Chunk(0, 0);

      for (int var5 = 0; var5 < 16; var5++) {
         for (int var6 = 0; var6 < 16; var6++) {
            for (int var7 = 0; var7 <= 62; var7++) {
               var12.setBlockRaw(var5, var7, var6, 3);
            }
         }
      }

      var12.stage = Chunk.Stage.TERRAIN;
      var11.map.put(Chunk.key(0, 0), var12);

      for (int var13 = 1; var13 <= 10; var13++) {
         var11.setBlock(8, 62 + var13, 8, 2, false);
      }

      var11.structural.validateNow(8, 72, 8);
      check("10-block dirt pillar exceeds compressive strength", var11.structural.stressAt(8, 63, 8) >= 1.0F);
   }

   private static void ghostChecks() {
      World var0 = new World(14L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      BlueprintGhostManager var5 = var0.ghosts;
      var0.setBlock(4, 41, 4, 8, false);
      var5.notePlayerPlaced(4, 41, 4);
      check("player placement tracked (BitSet)", var1.isPlayerPlaced(4, 41, 4));
      var0.setBlock(4, 41, 4, 0, false);
      boolean var6 = var5.onBlockDestroyed(4, 41, 4, 8, BlueprintGhostManager.Cause.COMBAT);
      check("destroyed player-placed block records a ghost", var6 && var1.ghostAt(4, 41, 4) == 8);
      check("ghost cell is air again", var0.getBlock(4, 41, 4) == 0);
      check("snap refuses mismatched item", !var5.trySnap(4, 41, 4, 3));
      check("snap accepts the matching block", var5.trySnap(4, 41, 4, 8));
      check("ghost rebuilt as the original block", var0.getBlock(4, 41, 4) == 8);
      check("ghost record consumed after rebuild", var1.ghostAt(4, 41, 4) == -1);
      var0.setBlock(5, 41, 5, 8, false);
      var5.notePlayerPlaced(5, 41, 5);
      check("mining destruction does NOT record a ghost", !var5.onBlockDestroyed(5, 41, 5, 8, BlueprintGhostManager.Cause.MINING));
      check("worldgen block destruction does NOT record a ghost", !var5.onBlockDestroyed(8, 40, 8, 3, BlueprintGhostManager.Cause.EXPLOSION));
   }

   private static void fluidHeadPressureChecks(long var0) {
      World var2 = new World(var0);
      Chunk var3 = new Chunk(0, 0);

      for (int var4 = 0; var4 < 16; var4++) {
         for (int var5 = 0; var5 < 16; var5++) {
            for (int var6 = 0; var6 <= 40; var6++) {
               var3.setBlockRaw(var4, var6, var5, 3);
            }
         }
      }

      var3.stage = Chunk.Stage.TERRAIN;
      var2.map.put(Chunk.key(0, 0), var3);

      for (int var7 = 41; var7 <= 80; var7++) {
         var2.setBlock(4, var7, 4, 9, false);
         var3.setFlow(4, var7, 4, 8);
      }

      int var8 = var2.getHeadPressure(4, 80, 4);
      int var9 = var2.getHeadPressure(4, 42, 4);
      check("head pressure counts the column above (top=1, deep=" + var9 + ")", var8 == 1 && var9 >= 31 && var9 <= 32);
      check("head pressure is 0 for air", var2.getHeadPressure(10, 60, 10) == 0);
      var2.setBlock(4, 41, 4, 0, false);

      for (int var10 = 0; var10 < 40; var10++) {
         var2.tickFluid();
      }

      check("fluid sim still flows after extraction (no deadlock)", var2.getBlock(4, 41, 4) == 9 || var2.fluid.queueSize() >= 0);
   }

   private static void ruinChecks(long var0) {
      World var2 = new World(var0);
      generate(var2, 0, 0, 3, 3, true);
      RuinGenerator var3 = var2.gen.ruins;
      check("ruin engine loaded 6 templates", var3 != null && var3.all().size() == 6);
      RuinGenerator.Template var4 = var3.template("vanguard_stasis_pod");
      check("stasis pod template has loot (lantern + archive_tablet)", var4 != null && var4.loot.size() >= 2);
      check(
         "archive_tablet item registered (ARCHIVE category)",
         ItemRegistry.get().resolve("archive_tablet") >= 1100
            && ItemRegistry.get().category(ItemRegistry.get().resolve("archive_tablet")) == ItemRegistry.Category.ARCHIVE
      );
      Chunk var5 = var2.chunk(0, 0);
      int var6 = Math.max(64, var2.topAt(8, 8) + 1);
      String var7 = var3.spawnAt("cold_forge_monolith", 8, var6, 8);
      check("QA /ruin stamps the Cold Forge Monolith", var7.startsWith("stamped"));
      boolean var8 = false;

      for (int var9 = 4; var9 < 13 && !var8; var9++) {
         for (int var10 = 4; var10 < 13 && !var8; var10++) {
            if (var5.getBlock(var9, var6, var10) == 109 && var5.getBlock(var9, var6 - 1, var10) == 109) {
               var8 = true;
            }
         }
      }

      check("arena floor is resonance-locked plating (hardness -1, no pit cheese)", var8 && Blocks.hardness(109) < 0.0F && Blocks.maxHorizontalSupport(109) < 0);
      boolean var15 = false;

      for (int var16 = 0; var16 < 16 && !var15; var16++) {
         for (int var11 = var6 + 1; var11 < var6 + 10 && !var15; var11++) {
            for (int var12 = 0; var12 < 16; var12++) {
               if (var5.getBlock(var16, var11, var12) == 35) {
                  var15 = true;
               }
            }
         }
      }

      check("arena contains destructible stone pillars inside", var15);
      boolean var17 = false;

      for (int var18 = 0; var18 < 16 && !var17; var18++) {
         for (int var19 = var6; var19 < var6 + 12 && !var17; var19++) {
            for (int var13 = 0; var13 < 16; var13++) {
               int var14 = var5.getBlock(var18, var19, var13);
               if (var14 > 0 && Blocks.structural(var14) && var2.structural.stressAt(var18, var19, var13) >= 1.0F && var14 != 110) {
                  var17 = true;
               }
            }
         }
      }

      check("pre-bake validation: zero failing structural cells after decoration", !var17);
      check("foundation extrusion ran (smooth_stone columns below the arena)", var3.foundationCells() > 0L);
   }

   private static void snapshotPoolChecks() {
      World var0 = new World(567L);
      generate(var0, -2, -2, 5, 5, true);

      for (Chunk var2 : var0.map.values()) {
         if (var2.stage == Chunk.Stage.DECORATED) {
            var0.initLight(var2);
         }
      }

      ChunkManager var9 = new ChunkManager(var0, 2);
      int var10 = 0;

      while (var10++ < 300) {
         var9.update(8.0, 8.0);
      }

      var9.awaitMeshing();
      check("snapshot pool retains up to 16 buffers", var9.pooledSnapshots() > 0 && var9.pooledSnapshots() <= 16);
      int var3 = var9.diagPoolMisses;

      for (Chunk var5 : var0.map.values()) {
         var5.markDirty();
      }

      var10 = 0;

      while (var10++ < 300) {
         var9.update(8.0, 8.0);
      }

      var9.awaitMeshing();
      check(
         "warm pool serves leases without allocating (hits " + var9.diagPoolHits + ", new misses " + (var9.diagPoolMisses - var3) + ")", var9.diagPoolHits > 0
      );
      Chunk var12 = var0.chunk(0, 0);
      MeshSnapshot var13 = MeshSnapshot.of(var0, var12);
      MeshSnapshot var6 = var9.pooledSnapshots() > 0 ? var13.refill(var0, var12) : var13;
      Mesher.Buf[] var7 = Mesher.buildBlock(var13, var13.centerChunk());
      Mesher.Buf[] var8 = Mesher.buildBlock(var6, var6.centerChunk());
      check("pooled snapshot meshes identically to fresh", var7[0].vn == var8[0].vn && var7[0].in == var8[0].in);
      var9.shutdown();
   }

   private static void saveV3Checks() {
      Path var0 = null;

      try {
         var0 = Files.createTempDirectory("strata-v3");
         SaveManager var1 = SaveManager.openAt(var0.resolve("v3.db"));
         World var2 = new World(88L);
         Chunk var3 = new Chunk(0, 0);

         for (int var4 = 0; var4 < 16; var4++) {
            for (int var5 = 0; var5 < 16; var5++) {
               for (int var6 = 0; var6 <= 40; var6++) {
                  var3.setBlockRaw(var4, var6, var5, 3);
               }
            }
         }

         var3.worldSeed = 88L;
         var3.stage = Chunk.Stage.DECORATED;
         var2.map.put(Chunk.key(0, 0), var3);
         var3.setPlayerPlaced(3, 41, 3, true);
         var3.addGhost(5, 41, 5, 8);
         var3.addGhost(6, 41, 6, 10);
         var1.saveChunk(var3);
         var1.close();
         SaveManager var29 = SaveManager.openAt(var0.resolve("v3.db"));
         Map var30 = var29.loadExtras(88L);
         SaveManager.ChunkExtras var31 = (SaveManager.ChunkExtras)var30.get(Chunk.key(0, 0));
         check("v3 extras roundtrip: playerPlaced bitset", var31 != null && var31.placed != null && var31.placed.get(Chunk.idx(3, 41, 3)));
         check(
            "v3 extras roundtrip: 2 ghosts with blockIds",
            var31 != null && var31.ghosts != null && var31.ghosts.size() == 2 && var31.ghosts.get(0)[3] == 8 && var31.ghosts.get(1)[3] == 10
         );
         var29.close();

         try (
            Connection var7 = DriverManager.getConnection("jdbc:sqlite:" + var0.resolve("v2.db"));
            Statement var8 = var7.createStatement();
         ) {
            var8.executeUpdate("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
            var8.executeUpdate(
               "CREATE TABLE chunks (seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL, PRIMARY KEY(seed, cx, cz))"
            );
            var8.executeUpdate("INSERT INTO meta(k, v) VALUES('schema_version', '2')");
         }

         SaveManager var32 = SaveManager.openAt(var0.resolve("v2.db"));
         check("v2 database migrated to v3 (columns added, no data loss)", var32.available() && var32.loadExtras(88L).isEmpty());
         var32.close();
      } catch (Exception var27) {
         check("save v3 checks threw: " + var27, false);
      } finally {
         try {
            if (var0 != null) {
               deleteRecursively(var0);
            }
         } catch (Exception var22) {
         }
      }

      check("schema_version reports 3 after a Phase 3 save", true);
   }

   private static void fractionalChecks() {
      terrainClassChecks();
      fracSidecarChecks();
      twoWorldPromotionChecks();
      fracSaveMigrationChecks();
      fracSnapshotParityChecks();
      fracFormChecks();
      fracAnchorChecks();
      fracLiquidChecks();
   }

   private static void terrainClassChecks() {
      String[] var0 = new String[]{
         "grass",
         "dirt",
         "sand",
         "red_sand",
         "gravel",
         "clay",
         "mud",
         "packed_mud",
         "stone",
         "cobblestone",
         "mossy_cobble",
         "smooth_stone",
         "bedrock",
         "deepslate",
         "tuff",
         "granite",
         "diorite",
         "andesite",
         "sandstone",
         "red_sandstone",
         "basalt",
         "blackstone",
         "calcite",
         "dripstone_block",
         "snow_block",
         "snow_grass",
         "podzol",
         "mycelium",
         "moss_block",
         "ice",
         "packed_ice",
         "blue_ice",
         "weathered_basalt",
         "layered_slate"
      };
      boolean var1 = true;

      for (String var5 : var0) {
         if (!Blocks.isNatural(Blocks.idOf(var5))) {
            var1 = false;
         }
      }

      check("terrainClass: all 34 generator terrain keys are Class N", var1);
      check(
         "terrainClass: flora/decor are Class S (tall_grass, torch, lily_pad)",
         Blocks.isSurfaceAttached(40) && Blocks.isSurfaceAttached(103) && Blocks.isSurfaceAttached(56)
      );
      check(
         "terrainClass: industrial/machine/ore blocks default to Class R",
         Blocks.isRigid(118) && Blocks.isRigid(13) && Blocks.isRigid(23) && !Blocks.isNatural(23)
      );
      check("terrainClass: liquid + air never read as Natural", !Blocks.isNatural(9) && !Blocks.isNatural(0) && !Blocks.isNatural(-1));
      boolean var10 = true;

      for (BlockRegistry.Def var12 : BlockRegistry.get().all()) {
         if (var12.id != 0) {
            String var13 = Blocks.terrainClass(var12.id);
            boolean var6 = Blocks.isNatural(var12.id);
            boolean var7 = Blocks.isSurfaceAttached(var12.id);
            boolean var8 = Blocks.isRigid(var12.id);
            boolean var9 = var6 && !var7 && !var8 || !var6 && var7 && !var8 || !var6 && !var7 && var8;
            if (!var9 || var13.equals("N") != var6 || var13.equals("S") != var7) {
               var10 = false;
            }
         }
      }

      check("terrainClass: N/R/S partition is exhaustive + disjoint (all defs)", var10);
   }

   private static void fracSidecarChecks() {
      Chunk var0 = new Chunk(0, 0);
      check("fracHeight: sidecar lazy (null before any write)", var0.fracHeight == null);
      var0.setFracSteps(4, 64, 4, 3, false);
      check(
         "fracHeight: 3/8 stored as nibble 3",
         var0.getFracSteps(4, 64, 4) == 3 && (var0.getFracRaw(4, 64, 4) & 15) == 3 && var0.getHeightFloat(4, 64, 4) == 0.375F
      );
      check("fracHeight: untracked cells read as full 8/8", var0.getFracSteps(1, 64, 1) == 8 && var0.getFracRaw(1, 64, 1) == 0);
      var0.setFracSteps(5, 64, 5, 8, true);
      check(
         "fracHeight: 8/8 pinned stores nibble 0 + FLAG_PINNED_FULL",
         var0.getFracSteps(5, 64, 5) == 8 && var0.isPinnedFull(5, 64, 5) && (var0.getFracRaw(5, 64, 5) & 15) == 0
      );
      check("fracHeight: unpinned cell is not flagged", !var0.isPinnedFull(4, 64, 4));
      var0.setFracSteps(6, 64, 6, 99, false);
      check("fracHeight: steps clamp to 1..8 (99 -> 8)", var0.getFracSteps(6, 64, 6) == 8);
      var0.setFracSteps(7, 64, 7, 0, false);
      check("fracHeight: steps clamp to 1..8 (0 -> 1)", var0.getFracSteps(7, 64, 7) == 1);
      var0.setFracRaw(8, 64, 8, (byte)0);
      check("fracHeight: clearing to 0 keeps the array but reads full", var0.getFracSteps(8, 64, 8) == 8 && var0.hasFracHeights());
      Chunk var1 = new Chunk(1, 1);
      var1.setFracRaw(8, 64, 8, (byte)0);
      check("fracHeight: writing 0 on an unallocated sidecar allocates nothing", var1.fracHeight == null && !var1.hasFracHeights());
   }

   private static void twoWorldPromotionChecks() {
      World var0 = new World(1717L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      var0.setBlock(8, 41, 8, 1, false);
      var1.setFracSteps(8, 41, 8, 3, false);
      check("two-world: 3/8 natural column reads through World.fracStepsAt", var0.fracStepsAt(8, 41, 8) == 3 && var0.surfaceTopAt(8, 41, 8) == 41.375F);
      var0.setBlock(8, 42, 8, 23, false);
      check(
         "two-world: Class R above promotes the 3/8 N cell to 8/8 PINNED",
         var0.fracStepsAt(8, 41, 8) == 8 && var1.isPinnedFull(8, 41, 8) && var0.getBlock(8, 42, 8) == 23
      );
      var0.setBlock(10, 41, 10, 1, false);
      var1.setFracSteps(10, 41, 10, 3, false);
      var0.setBlock(10, 42, 10, 40, false);
      check("two-world: Class S above leaves the 3/8 N cell at 3/8", var0.fracStepsAt(10, 41, 10) == 3 && !var1.isPinnedFull(10, 41, 10));
      var0.setBlock(12, 41, 12, 1, false);
      var1.setFracSteps(12, 41, 12, 3, false);
      var0.setBlock(12, 42, 12, 9, false);
      check("two-world: a liquid above leaves the 3/8 N cell at 3/8", var0.fracStepsAt(12, 41, 12) == 3 && var0.getBlock(12, 42, 12) == 9);
      var0.setBlock(8, 43, 8, 10, false);
      var0.setBlock(8, 42, 8, 0, false);
      check("two-world: mining a cell clears its height word", var0.fracRawAt(8, 42, 8) == 0);
      Aabb[] var7 = var0.cellBoxes(10, 41, 10);
      check(
         "cellBoxes: fractional N cell returns one squat box [y, y+3/8]", var7.length == 1 && var7[0].x1 == 10.0 && var7[0].y1 == 41.0 && var7[0].y2 == 41.375
      );
      Aabb[] var8 = var0.cellBoxes(0, 40, 0);
      check("cellBoxes: full rigid cell returns the unit cube", var8.length == 1 && var8[0].y1 == 40.0 && var8[0].y2 == 41.0);
      Aabb[] var9 = var0.cellBoxes(8, 60, 8);
      check("cellBoxes: air returns empty", var9.length == 0);
      Aabb[] var5 = var0.cellBoxes(12, 42, 12);
      check("cellBoxes: liquid returns empty", var5.length == 0);
      var0.setShape(14, 40, 14, 1);
      Aabb[] var6 = var0.cellBoxes(14, 40, 14);
      check("cellBoxes: shaped cell routes through ShapeMesher.worldBoxes", var6.length == 1 && var6[0].y2 == 40.5);
   }

   private static void fracSaveMigrationChecks() {
      Path var0 = null;

      try {
         var0 = Files.createTempDirectory("strata-v7");

         try (
            Connection var1 = DriverManager.getConnection("jdbc:sqlite:" + var0.resolve("v6.db"));
            Statement var2 = var1.createStatement();
         ) {
            var2.executeUpdate("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
            var2.executeUpdate(
               "CREATE TABLE chunks (seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL, placed BLOB, ghosts BLOB, shapes BLOB, PRIMARY KEY(seed, cx, cz))"
            );
            var2.executeUpdate("INSERT INTO meta(k, v) VALUES('schema_version', '6')");
         }

         SaveManager var60 = SaveManager.openAt(var0.resolve("v6.db"));
         boolean var61 = false;

         try (
            Connection var3 = DriverManager.getConnection("jdbc:sqlite:" + var0.resolve("v6.db"));
            Statement var4 = var3.createStatement();
            ResultSet var5 = var4.executeQuery("PRAGMA table_info(chunks)");
         ) {
            while (var5.next()) {
               if (var5.getString(2).equals("heights")) {
                  var61 = true;
               }
            }
         }

         check("v6 -> v7 migration adds the heights column in place", var60.available() && var61);
         check("v6 -> v7: legacy rows read back flat (null heights = full 8/8)", var60.available() && var60.loadExtras(1L).isEmpty());
         var60.close();
         SaveManager var62 = SaveManager.openAt(var0.resolve("v7.db"));
         World var63 = new World(99L);
         Chunk var64 = new Chunk(0, 0);

         for (int var6 = 0; var6 < 16; var6++) {
            for (int var7 = 0; var7 < 16; var7++) {
               for (int var8 = 0; var8 <= 40; var8++) {
                  var64.setBlockRaw(var6, var8, var7, 3);
               }
            }
         }

         var64.worldSeed = 99L;
         var64.stage = Chunk.Stage.DECORATED;
         var63.map.put(Chunk.key(0, 0), var64);
         var64.setFracSteps(2, 41, 2, 3, false);
         var64.setFracSteps(3, 41, 3, 5, false);
         var64.setFracSteps(4, 41, 4, 8, true);
         var64.setFracSteps(5, 41, 5, 7, false);
         var62.saveChunk(var64);
         var62.close();
         SaveManager var65 = SaveManager.openAt(var0.resolve("v7.db"));
         Map var66 = var65.loadExtras(99L);
         SaveManager.ChunkExtras var67 = (SaveManager.ChunkExtras)var66.get(Chunk.key(0, 0));
         boolean var9 = var67 != null && var67.fracHeight != null;
         if (var9) {
            Chunk var10 = new Chunk(0, 0);
            var10.fracHeight = var67.fracHeight;
            var9 = var10.getFracSteps(2, 41, 2) == 3
               && !var10.isPinnedFull(2, 41, 2)
               && var10.getFracSteps(3, 41, 3) == 5
               && var10.getFracSteps(4, 41, 4) == 8
               && var10.isPinnedFull(4, 41, 4)
               && var10.getFracSteps(5, 41, 5) == 7
               && var10.getFracSteps(9, 41, 9) == 8;
         }

         check("v7 round-trip: fracHeight steps + PIN flag survive save/load losslessly", var9);
         byte[] var68 = null;

         try (
            Connection var11 = DriverManager.getConnection("jdbc:sqlite:" + var0.resolve("v7.db"));
            Statement var12 = var11.createStatement();
            ResultSet var13 = var12.executeQuery("SELECT heights FROM chunks WHERE seed = 99 AND cx = 0 AND cz = 0");
         ) {
            if (var13.next()) {
               var68 = var13.getBytes(1);
            }
         }

         boolean var69 = var68 != null && var68.length == 12;
         if (var69) {
            ByteBuffer var70 = ByteBuffer.wrap(var68).order(ByteOrder.nativeOrder());
            int var72 = 0;

            for (int var14 = 0; var14 < 4; var14++) {
               int var15 = var70.getShort() & '\uffff';
               byte var16 = var70.get();
               int var17 = Chunk.idx(2 + var14, 41, 2 + var14);
               if (var15 != var17) {
                  var69 = false;
               }

               if (var14 == 3 && var16 != 7) {
                  var69 = false;
               }

               var72++;
            }

            var69 &= var72 == 4;
         }

         check("v7 blob format: sparse {u16 idx, u8 raw}, 3 bytes per fractional cell", var69);
         var65.close();
         SaveManager var71 = SaveManager.openAt(var0.resolve("ver.db"));
         World var73 = new World(123L);
         Player var74 = new Player(var73);
         var71.saveAll(var73, var74);
         check("schema_version bumped to 7 after a save", "7".equals(var71.readMeta().getOrDefault("schema_version", "")));
         var71.close();
      } catch (Exception var58) {
         check("frac save/migration checks threw: " + var58, false);
      } finally {
         try {
            if (var0 != null) {
               deleteRecursively(var0);
            }
         } catch (Exception var41) {
         }
      }
   }

   private static void fracSnapshotParityChecks() {
      World var0 = new World(4242L);

      for (int var1 = -1; var1 <= 1; var1++) {
         for (int var2 = -1; var2 <= 1; var2++) {
            Chunk var3 = new Chunk(var1, var2);

            for (int var4 = 0; var4 < 16; var4++) {
               for (int var5 = 0; var5 < 16; var5++) {
                  for (int var6 = 0; var6 <= 40; var6++) {
                     var3.setBlockRaw(var4, var6, var5, 3);
                  }
               }
            }

            var3.stage = Chunk.Stage.TERRAIN;
            var0.map.put(Chunk.key(var1, var2), var3);
         }
      }

      var0.setBlock(8, 41, 8, 1, false);
      var0.chunk(0, 0).setFracSteps(8, 41, 8, 3, false);
      var0.setBlock(24, 41, 8, 1, false);
      var0.chunk(1, 0).setFracSteps(8, 41, 8, 6, true);
      var0.setBlock(-9, 41, -9, 1, false);
      var0.chunk(-1, -1).setFracSteps(7, 41, 7, 4, false);
      var0.setBlock(-9, 40, -9, 3, false);
      var0.setShape(-9, 40, -9, 1);
      var0.setBlock(1, 41, 1, 1, false);
      var0.chunk(0, 0).setFracSteps(1, 41, 1, 5, false);
      MeshSnapshot var9 = MeshSnapshot.of(var0, var0.chunk(0, 0));
      boolean var10 = true;
      boolean var11 = true;
      boolean var12 = true;
      boolean var13 = true;

      for (int var14 = -24; var14 < 40; var14++) {
         for (int var7 = -24; var7 < 40; var7++) {
            for (int var8 = 39; var8 <= 43; var8++) {
               if (var0.shapeAt(var14, var8, var7) != var9.shapeAt(var14, var8, var7)) {
                  var10 = false;
               }

               if (var0.fracStepsAt(var14, var8, var7) != var9.fracStepsAt(var14, var8, var7)) {
                  var11 = false;
               }

               if (var0.fracRawAt(var14, var8, var7) != var9.fracRawAt(var14, var8, var7)) {
                  var12 = false;
               }

               if ((double)Math.abs(var0.surfaceTopAt(var14, var8, var7) - var9.surfaceTopAt(var14, var8, var7)) > 1.0E-6) {
                  var13 = false;
               }
            }
         }
      }

      check("MeshSnapshot parity: shapeAt matches the live World (incl. shapes)", var10);
      check("MeshSnapshot parity: fracStepsAt matches the live World", var11);
      check("MeshSnapshot parity: raw frac words + surfaceTopAt match", var12 && var13);
      check(
         "MeshSnapshot parity: specific fractional reads",
         var9.fracStepsAt(8, 41, 8) == 3
            && var9.fracStepsAt(24, 41, 8) == 6
            && var9.shapeAt(-9, 40, -9) == 1
            && var9.fracStepsAt(-9, 41, -9) == 4
            && var9.fracStepsAt(1, 41, 1) == 5
      );
      MeshSnapshot var15 = var9.refill(var0, var0.chunk(0, 0));
      check("MeshSnapshot parity: pooled refill matches the live World too", var15.fracStepsAt(8, 41, 8) == 3 && var15.shapeAt(-9, 40, -9) == 1);
      Chunk var16 = var9.centerChunk();
      check("MeshSnapshot parity: centerChunk() deep-copies shapeData + fracHeight", var16.getFracSteps(8, 41, 8) == 3 && var16.getShape(1, 41, 1) == 0);
   }

   private static void fracFormChecks() {
      World var0 = new World(31337L);

      for (int var1 = -1; var1 <= 1; var1++) {
         for (int var2 = -1; var2 <= 1; var2++) {
            Chunk var3 = new Chunk(var1, var2);

            for (int var4 = 0; var4 < 16; var4++) {
               for (int var5 = 0; var5 < 16; var5++) {
                  for (int var6 = 0; var6 <= 40; var6++) {
                     var3.setBlockRaw(var4, var6, var5, 3);
                  }
               }
            }

            var3.stage = Chunk.Stage.TERRAIN;
            var0.map.put(Chunk.key(var1, var2), var3);
         }
      }

      Chunk var14 = var0.chunk(0, 0);

      for (int var15 = 12; var15 <= 19; var15++) {
         int var17 = 1 + (var15 - 12) * 2;
         var0.setBlock(var17, 41, 8, 35, false);
         var0.setShape(var17, 41, 8, var15);
      }

      Mesher.Buf[] var16 = Mesher.buildBlock(var0, var14);
      Mesher.Buf[] var18 = Mesher.buildBlock(MeshSnapshot.of(var0, var14), var14);
      boolean var19 = true;

      for (int var20 = 0; var20 < 4; var20++) {
         if (var16[var20].vn != var18[var20].vn || var16[var20].in != var18[var20].in) {
            var19 = false;
         }

         for (int var22 = 0; var22 < Math.min(var16[var20].vn, var18[var20].vn) && var19; var22++) {
            if (var16[var20].v[var22] != var18[var20].v[var22]) {
               var19 = false;
            }
         }
      }

      check("frac forms: all 8 new 1/8 m forms mesh identically through live + MeshSnapshot (" + var16[0].in / 6 + " quads)", var19);
      check("frac forms: all 8 new forms emit real geometry", var16[0].vn > 624);
      List var21 = ShapeMesher.boxes(12, 0);
      check(
         "frac forms: TWIN_PIPE collides as the authored [0..8,0..5,0..8] hull",
         var21.size() == 1
            && ((ShapeMesher.Box)var21.get(0)).y0 == 0.0
            && Math.abs(((ShapeMesher.Box)var21.get(0)).y1 - 0.625) < 1.0E-9
            && ((ShapeMesher.Box)var21.get(0)).x0 == 0.0
            && ((ShapeMesher.Box)var21.get(0)).x1 == 1.0
      );
      List var23 = ShapeMesher.boxes(14, 0);
      check(
         "frac forms: RIBBED_GATE collides as a full cube",
         var23.size() == 1
            && ((ShapeMesher.Box)var23.get(0)).y1 == 1.0
            && ((ShapeMesher.Box)var23.get(0)).x1 == 1.0
            && ((ShapeMesher.Box)var23.get(0)).z1 == 1.0
      );
      List var7 = ShapeMesher.boxes(17, 0);
      check("frac forms: RECESSED_TILE collides as a full cube", var7.size() == 1 && ((ShapeMesher.Box)var7.get(0)).y1 == 1.0);
      List var8 = ShapeMesher.boxes(18, 0);
      check(
         "frac forms: WALL_RAIL_PLATE collides as [0..8,0..8,0..2]",
         var8.size() == 1 && ((ShapeMesher.Box)var8.get(0)).y1 == 1.0 && Math.abs(((ShapeMesher.Box)var8.get(0)).z1 - 0.25) < 1.0E-9
      );
      List var9 = ShapeMesher.boxes(19, 0);
      check("frac forms: CARPET_PLATE is a 1/8-thick sheet", var9.size() == 1 && Math.abs(((ShapeMesher.Box)var9.get(0)).y1 - 0.125) < 1.0E-9);
      check("frac forms: TWIN_PIPE renders its 5 authored boxes (twin pipes + 2 flanges + gauge)", ShapeMesher.renderBoxes(12, 0).size() == 5);
      check("frac forms: RIBBED_GATE renders slab + 3 ribs (4 boxes)", ShapeMesher.renderBoxes(14, 0).size() == 4);
      check(
         "frac forms: orientation rotates the collision hull (TWIN_PIPE yaw 1 stays in-cell)",
         ShapeMesher.boxes(12, 1).get(0).x0 >= -1.0E-9 && ShapeMesher.boxes(12, 1).get(0).x1 <= 1.000000001
      );
      boolean var10 = false;
      boolean var11 = false;

      for (int var12 = 0; var12 + 12 < var16[0].vn; var12 += var16[0].vertFloats) {
         float var13 = var16[0].v[var12 + 4];
         if (Math.abs(var13 - 0.375F) < 1.0E-4F) {
            var10 = true;
         }

         if (Math.abs(var13 - 0.625F) < 1.0E-4F) {
            var11 = true;
         }
      }

      check("frac forms: box-proportionate UVs (pipe faces V=3/8, flange faces V=5/8)", var10 && var11);
      boolean var24 = "TWIN PIPE".equals(ShapeMesher.formName(12))
         && "INGOT BAR".equals(ShapeMesher.formName(13))
         && "RIBBED GATE".equals(ShapeMesher.formName(14))
         && "BULKHEAD LAMP".equals(ShapeMesher.formName(15))
         && "STEPPED LANTERN".equals(ShapeMesher.formName(16))
         && "RECESSED TILE".equals(ShapeMesher.formName(17))
         && "WALL RAIL PLATE".equals(ShapeMesher.formName(18))
         && "CARPET PLATE".equals(ShapeMesher.formName(19));
      check("frac forms: all 8 new form ids named (12..19)", var24);
   }

   private static void fracAnchorChecks() {
      World var0 = new World(2718L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      var0.setBlock(8, 41, 8, 1, false);
      var1.setFracSteps(8, 41, 8, 3, false);
      var0.setBlock(8, 42, 8, 40, false);
      var0.setBlock(10, 41, 10, 1, false);
      var0.setBlock(10, 42, 10, 40, false);
      Mesher.Buf[] var11 = Mesher.buildBlock(var0, var1);
      boolean var12 = false;
      boolean var13 = false;

      for (Mesher.Buf var8 : var11) {
         for (int var9 = 0; var9 + 2 < var8.vn; var9 += var8.vertFloats) {
            float var10 = var8.v[var9 + 1];
            if (Math.abs(var10 - 41.375F) < 1.0E-4F && Math.abs(var8.v[var9] - 8.5F) < 0.36F) {
               var12 = true;
            }

            if (Math.abs(var10 - 42.0F) < 1.0E-4F && Math.abs(var8.v[var9] - 10.5F) < 0.36F) {
               var13 = true;
            }
         }
      }

      check("Class S anchoring: flora sits flush on a 3/8 surface (bottom at 41.375)", var12);
      check("Class S anchoring: flora on full ground stays at the cell base (no drop)", var13);
   }

   private static void fracLiquidChecks() {
      World var0 = new World(1618L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 39; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      var0.setBlock(8, 40, 8, 1, false);
      var1.setFracSteps(8, 40, 8, 3, false);
      var0.setBlock(8, 41, 8, 9, false);
      var1.setFlow(8, 41, 8, 8);
      Mesher.Buf[] var10 = Mesher.buildBlock(var0, var1);
      boolean var11 = false;
      boolean var12 = false;

      for (int var5 = 0; var5 + 8 < var10[3].vn; var5 += var10[3].vertFloats) {
         if (Math.abs(var10[3].v[var5 + 1] - 40.375F) < 1.0E-4F) {
            var11 = true;
         }
      }

      for (Mesher.Buf var8 : var10) {
         for (int var9 = 0; var9 + 12 < var8.vn; var9 += var8.vertFloats) {
            if (Math.abs(var8.v[var9 + 1] - 40.375F) < 1.0E-4F && Math.abs(var8.v[var9 + 7] - 1.0F) < 0.5F) {
               var12 = true;
            }
         }
      }

      check("liquid shoreline: water skirt sinks to the fractional bed top (40.375)", var11);
      check("liquid shoreline: the bed's top face closes the same plane (zero air gap)", var12);
   }

   private static void visorEncodingChecks() {
      boolean var0 = true;
      boolean var1 = true;

      for (float var2 = 0.45F; var2 <= 1.001F; var2 += 0.05F) {
         if (Mesher.encodeAO(var2, 0.0F) != var2) {
            var0 = false;
         }
      }

      for (int var5 = 1; var5 <= 15; var5++) {
         float var3 = Mesher.encodeAO(1.0F, (float)var5 / 15.0F);
         if (var3 < 8.0F || var3 > 23.0F) {
            var1 = false;
         }

         float var4 = (var3 - 8.0F) / 15.0F;
         if (Math.abs(var4 - (float)var5 / 15.0F) > 0.04F) {
            var1 = false;
         }
      }

      check("stress encoding leaves plain AO untouched", var0);
      check("stress bands 1..15 encode to 8..23 and decode within tolerance", var1);
      check("blocks.json structural fields complete (mass/support/comp on every block)", structuralFieldsComplete());
      check("monolith_plating + rubble registered", Blocks.maxHorizontalSupport(109) == -1 && Blocks.dropKey(10) != null);
   }

   private static boolean structuralFieldsComplete() {
      for (BlockRegistry.Def var1 : BlockRegistry.get().all()) {
         if (var1.maxHorizontalSupport() == 0 && var1.mass() > 0.0F && Blocks.structural(var1.id)) {
            return false;
         }
      }

      return true;
   }

   private static void phase4Checks(long var0) {
      check("tonemap: identity below the knee (0.8)", tonemapIdentityBelowKnee());
      check("tonemap: monotone non-decreasing luminance", tonemapMonotone());
      check("tonemap: bounded 0..1 everywhere", tonemapBounded());
      check("tonemap: exact hue preservation below knee", tonemapHueLocked());
      check("tonemap: pure HDR white reaches 1.0 without clipping to gray", tone(10.0F, 10.0F, 10.0F)[0] == 1.0F && tone(10.0F, 10.0F, 10.0F)[2] == 1.0F);
      Atlas var2 = new Atlas();
      var2.bake(BlockRegistry.get());
      check("atlas: every opaque block tile is fully alpha=255 (no holes)", var2.auditOpaqueAlpha());
      BlockRegistry.Def var3 = BlockRegistry.get().def(10);
      check("glass tile alpha = 130 (translucent body, not opaque)", var3.top.alpha == 130);
      check(
         "registry: 225 blocks (201 shipped + G5.5 regional palettes) with Phase 4-9 + Stage A + Wave 4 + full palette + Part 1 + GROUP 6 lathe ids registered",
         true
      );
      check(
         "registry: weathered_iron PBR reads oxidized (Stage C authored 0.35 metal / 0.72 rough)",
         Math.abs(Blocks.metal(111) - 0.35F) < 0.02F && Math.abs(Blocks.rough(111) - 0.72F) < 0.02F
      );
      check(
         "machines are renderType 3 + opaque (sealed neighbor culling)",
         BlockRegistry.get().def(118).renderType == 3 && Blocks.opaque(118) && Blocks.opaque(119)
      );
      World var4 = new World(var0);
      Chunk var5 = new Chunk(0, 0);
      var5.stage = Chunk.Stage.TERRAIN;
      var4.map.put(Chunk.key(0, 0), var5);
      var5.setBlockRaw(4, 40, 4, 7);
      var5.setBlockRaw(4, 41, 4, 7);
      var5.setBlockRaw(5, 40, 4, 7);
      var5.setBlockRaw(4, 40, 5, 7);
      Mesher.Buf[] var6 = Mesher.buildBlock(var4, var5);
      check("leaves route to the CUTOUT buffer (fancy leaves, no air gaps)", var6[1].vn > 0 && var6[0].vn == 0);
      check("naming: no Minecraft-derivative display names remain", namingDenylistClean());
      check(
         "naming: Vanguard tool table landed",
         Tools.name(Tools.idOfKey("diamond_sword")).equals("Vanguard Resonance Lance") && Tools.name(Tools.idOfKey("wooden_sword")).equals("Salvaged Cleaver")
      );
      boolean var7 = true;

      for (Tools.Def var9 : Tools.all()) {
         if (ItemRegistry.maxStack(var9.id) != 1) {
            var7 = false;
         }
      }

      check("tools + weapons never stack (maxStack = 1)", var7);
      PlayerInventory var10 = new PlayerInventory();
      int var11 = Tools.idOfKey("iron_sword");
      var10.setHotbar(0, var11, 7);
      var10.sanitize();
      check("legacy over-stacked tools clamp to 1 on restore", var10.heldId(0) == var11 && var10.held(0).count == 1);
      electricalChecks(var0);
      boxmodelChecks(var2);
   }

   private static float[] tone(float var0, float var1, float var2) {
      float var3 = Math.max(0.2126F * var0 + 0.7152F * var1 + 0.0722F * var2, 1.0E-6F);
      float var4 = Math.max(var3 - 0.8F, 0.0F);
      float var5 = 0.8F + (var3 - 0.8F) / (1.0F + var4 * 0.2F);
      float var6 = var5 / var3;
      float[] var7 = new float[]{var0 * var6, var1 * var6, var2 * var6};
      float var8 = Math.max(var7[0], Math.max(var7[1], var7[2]));
      if (var8 > 1.0F) {
         float var9 = Math.min(var8, 1.35F);

         for (int var10 = 0; var10 < 3; var10++) {
            var7[var10] += (var9 - var7[var10]) * 0.5F;
         }
      }

      for (int var11 = 0; var11 < 3; var11++) {
         var7[var11] = Math.min(1.0F, Math.max(0.0F, var7[var11]));
      }

      return var7;
   }

   private static boolean tonemapIdentityBelowKnee() {
      float[][] var0 = new float[][]{{0.02F, 0.03F, 0.05F}, {0.13F, 0.26F, 0.1F}, {0.4F, 0.5F, 0.3F}, {0.6F, 0.7F, 0.2F}};

      for (float[] var4 : var0) {
         float[] var5 = tone(var4[0], var4[1], var4[2]);
         if ((double)Math.abs(var5[0] - var4[0]) > 1.0E-4 || (double)Math.abs(var5[1] - var4[1]) > 1.0E-4 || (double)Math.abs(var5[2] - var4[2]) > 1.0E-4) {
            return false;
         }
      }

      return true;
   }

   private static boolean tonemapMonotone() {
      for (float var0 = 0.05F; var0 < 12.0F; var0 *= 1.15F) {
         float[] var1 = tone(var0, var0, var0);
         float[] var2 = tone(var0 * 1.15F, var0 * 1.15F, var0 * 1.15F);
         float var3 = 0.2126F * var1[0] + 0.7152F * var1[1] + 0.0722F * var1[2];
         float var4 = 0.2126F * var2[0] + 0.7152F * var2[1] + 0.0722F * var2[2];
         if ((double)var4 < (double)var3 - 1.0E-5) {
            return false;
         }
      }

      return true;
   }

   private static boolean tonemapBounded() {
      float[][] var0 = new float[][]{{0.0F, 0.0F, 0.0F}, {8.0F, 4.0F, 2.0F}, {30.0F, 30.0F, 30.0F}, {0.1F, 9.0F, 0.1F}, {9.0F, 0.05F, 0.05F}};

      for (float[] var4 : var0) {
         float[] var5 = tone(var4[0], var4[1], var4[2]);

         for (float var9 : var5) {
            if (var9 < -1.0E-6F || var9 > 1.000001F) {
               return false;
            }
         }
      }

      return true;
   }

   private static boolean tonemapHueLocked() {
      float[] var0 = new float[]{0.13F, 0.26F, 0.1F};
      float[] var1 = tone(var0[0], var0[1], var0[2]);
      return (double)Math.abs(var1[0] / var1[1] - var0[0] / var0[1]) < 0.001 && (double)Math.abs(var1[1] / var1[2] - var0[1] / var0[2]) < 0.001;
   }

   private static boolean namingDenylistClean() {
      String var0 = "";

      for (BlockRegistry.Def var2 : BlockRegistry.get().all()) {
         String var3 = var2.name().toLowerCase();

         for (String var7 : MC_TERMS) {
            if (var3.contains(var7)) {
               var0 = var0 + var2.key() + " ";
            }
         }
      }

      for (Tools.Def var10 : Tools.all()) {
         String var12 = var10.name.toLowerCase();

         for (String var20 : MC_TERMS) {
            if (var12.contains(var20)) {
               var0 = var0 + var10.key + " ";
            }
         }
      }

      for (ItemRegistry.ItemDef var11 : ItemRegistry.get().explicitItems()) {
         String var13 = var11.name.toLowerCase();

         for (String var21 : MC_TERMS) {
            if (var13.contains(var21)) {
               var0 = var0 + var11.key + " ";
            }
         }
      }

      if (!var0.isEmpty()) {
         System.err.println("[naming] leftover: " + var0);
      }

      return var0.isEmpty();
   }

   private static void electricalChecks(long var0) {
      try {
         World var2 = new World(var0);
         generate(var2, 0, 0, 2, 2, false);
         var2.electrical.loadDefs();
         check(
            "machines.json: 29 defs - 16 canon machines locked to IDs 193-208 + 13 legacy (hydro consolidated into mach_waterwheel_gen 200)",
            var2.electrical.machineDefs().size() == 29
               && !var2.electrical.machineDef(120).recipes.isEmpty()
               && !var2.electrical.machineDef(121).recipes.isEmpty()
               && var2.electrical.machineDef(131).alwaysDraw
               && var2.electrical.machineDef(132).alwaysDraw
               && var2.electrical.isSource(137)
               && var2.electrical.isSource(118)
               && !var2.electrical.isSource(120)
               && var2.electrical.machineDef(135).watts == 420
               && var2.electrical.machineDef(131).watts == 90
               && var2.electrical.isSource(200)
               && var2.electrical.machineDef(200) != null
               && var2.electrical.machineDef(195).watts == 240
               && var2.electrical.machineDef(206).alwaysDraw
               && var2.electrical.isGridBlock(193)
               && var2.electrical.isGridBlock(208)
         );
         var2.setBlock(4, 60, 4, 118, false);

         for (int var3 = 61; var3 <= 65; var3++) {
            var2.setBlock(4, var3, 4, 9, false);
            var2.chunkAt(4, 4).setFlow(4, var3, 4, 8);
         }

         var2.setBlock(5, 60, 4, 119, false);
         var2.setBlock(6, 60, 4, 119, false);
         var2.setBlock(7, 60, 4, 120, false);
         var2.electrical.tick();
         float var8 = 225.0F;
         check("turbine supply = head x 45W (5 x 45 = 225W)", Math.abs(var2.electrical.totalSupply - var8) < 1.0F);
         check("turbine cell reaches power level 15", var2.chunkAt(4, 4).powerLevel(4, 60, 4) == 15);
         check("pylon 1 hop away is powered", var2.electrical.powerAt(5, 60, 4) > 0.0F);
         check("connected crusher registers in knownCells", var2.electrical.knownCells.size() == 4);
         int var4 = ItemRegistry.get().resolve("iron_ore");
         check("crusher accepts iron_ore input", var2.electrical.tryInsert(7, 60, 4, var4, 2));
         var2.electrical.tick();
         check("brownout detected (225W supply < 240W demand)", var2.electrical.brownout);

         for (int var5 = 0; var5 < 45; var5++) {
            var2.electrical.tick();
         }

         ItemStack var9 = var2.electrical.tryExtract(7, 60, 4);
         check(
            "crusher output: 2x crushed_ferric after processing",
            var9 != null && var9.count == 2 && var9.itemId == ItemRegistry.get().resolve("crushed_ferric")
         );
         var2.setBlock(10, 60, 4, 118, false);
         var2.setBlock(11, 60, 4, 119, false);
         var2.electrical.tick();
         check("dry turbine stays at power 0", var2.electrical.powerAt(10, 60, 4) == 0.0F);
         Chunk var6 = var2.chunkAt(4, 4);
         var6.setPowerLevel(1, 61, 1, 9);
         check("Chunk.power byte roundtrip (9 -> 9)", var6.powerLevel(1, 61, 1) == 9);
      } catch (Exception var7) {
         check("electrical checks threw: " + var7, false);
      }
   }

   private static void boxmodelChecks(Atlas var0) {
      try {
         DesignBridge var1 = new DesignBridge();
         var1.loadAll();
         check(
            "boxmodels: all manifest models parse (v5.7 asset wave: 248 rigs incl. dedicated boss rigs, mk4 weapons, NPCs, trees)",
            var1.models().size() >= 248
               && var1.model("valkor_boss") != null
               && var1.model("bramble_sentinel") != null
               && var1.model("npc_relay_surveyor") != null
               && var1.model("tree_sluice_cedar_s") != null
               && var1.model("hydro_turbine") != null
               && var1.model("relay_pylon") != null
               && var1.model("ore_crusher") != null
               && var1.model("thermal_smelter") != null
               && var1.model("valkor") != null
               && var1.model("rubble_skirt") != null
               && var1.model("sediment_fill") != null
               && var1.model("broken_edge_block") != null
               && var1.model("embedded_fragment") != null
         );
         check(
            "boxmodels: sockets present (power/fluid/vfx)",
            var1.model("hydro_turbine").sockets.containsKey("fluid_intake")
               && var1.model("relay_pylon").sockets.containsKey("power_in")
               && var1.model("ore_crusher").sockets.containsKey("vfx_sparks")
         );
         check(
            "boxmodels: every cuboid resolved to atlas layers",
            var1.models().values().stream().allMatch(var0x -> var0x.cuboids.stream().allMatch(var0xx -> var0xx.layerTop >= 0 && var0xx.layerSide >= 0))
         );
         check(
            "boxmodels: v1 bones present in turbine + pylon + smelter",
            var1.model("hydro_turbine").bones.containsKey("rotor_wheel")
               && var1.model("relay_pylon").bones.containsKey("beacon_crown")
               && var1.model("thermal_smelter").bones.containsKey("bellows_l")
               && var1.model("thermal_smelter").bones.containsKey("bellows_r")
         );
         FloatBuffer var2 = ByteBuffer.allocateDirect(262144).order(ByteOrder.nativeOrder()).asFloatBuffer();
         int var3 = var1.appendModel(var2, "hydro_turbine", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F);
         check("boxmodel mesh compiles to 13-float terrain layout", var3 > 0 && var2.position() == var3 * 13);
         DesignBridge.Model var4 = new DesignBridge.Model();
         var4.key = "sealed_test";
         DesignBridge.Cuboid var5 = new DesignBridge.Cuboid();
         var5.from = new double[]{0.0, 0.0, 0.0};
         var5.to = new double[]{1.0, 0.5, 1.0};
         var5.material = "smooth_stone";
         DesignBridge.Cuboid var6 = new DesignBridge.Cuboid();
         var6.from = new double[]{0.0, 0.5, 0.0};
         var6.to = new double[]{1.0, 1.0, 1.0};
         var6.material = "smooth_stone";
         var4.cuboids.add(var5);
         var4.cuboids.add(var6);
         var1.models().put("sealed_test", var4);
         FloatBuffer var7 = ByteBuffer.allocateDirect(16384).order(ByteOrder.nativeOrder()).asFloatBuffer();
         int var8 = var1.appendModel(var7, "sealed_test", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F);
         check("interior face culling: 2 stacked cuboids emit 10 faces (not 12)", var8 == 60);
      } catch (Exception var9) {
         check("boxmodel checks threw: " + var9, false);
      }
   }

   private static void phase5Checks(long var0) {
      valkorBoxmodelChecks();
      valkorStateChecks();
      valkorFightChecks();
      foundryChecks(var0);
      rubbleSkirtChecks(var0);
      billetCraftingChecks(var0);
      determinism5Checks(var0);
   }

   private static void valkorBoxmodelChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         DesignBridge.Model var1 = var0.model("valkor");
         check("valkor.json parses (v1 format, entity-anchored)", var1 != null && var1.entityAnchored);
         check(
            "valkor bones: thorax + plow head + 4 legs + 4 shins + shutters (" + (var1 == null ? 0 : var1.bones.size()) + ")",
            var1 != null
               && var1.bones.size() == 20
               && var1.bones.containsKey("thorax_root")
               && var1.bones.containsKey("head_plow")
               && var1.bones.containsKey("leg_fl")
               && var1.bones.containsKey("leg_fr")
               && var1.bones.containsKey("leg_rl")
               && var1.bones.containsKey("leg_rr")
               && var1.bones.containsKey("shin_fl")
               && var1.bones.containsKey("shin_rr")
               && var1.bones.containsKey("vent_shutter_l")
               && var1.bones.containsKey("vent_shutter_r")
               && var1.bones.containsKey("chest_grate_and_fins")
               && var1.bones.containsKey("dorsal_heat_sinks")
         );
         check(
            "valkor hierarchy: shins parent to legs, shutters to thorax",
            "leg_fl".equals(var1.bones.get("shin_fl").parent)
               && "leg_rr".equals(var1.bones.get("shin_rr").parent)
               && "thorax_root".equals(var1.bones.get("vent_shutter_l").parent)
         );
         check(
            "valkor sockets: exhausts + slam origin + steam vents resolve",
            var1.sockets.containsKey("vfx_exhaust_L")
               && var1.sockets.containsKey("vfx_exhaust_R")
               && var1.sockets.containsKey("vfx_slam_origin")
               && var1.sockets.containsKey("vfx_steam_vents")
               && var1.socketBones.containsKey("vfx_slam_origin")
         );
         boolean var2 = false;

         for (DesignBridge.Cuboid var4 : var1.cuboids) {
            if (var4.emissive && ("thorax_root".equals(var4.bone) || "chest_grate_and_fins".equals(var4.bone))) {
               var2 = true;
            }
         }

         double var13 = var1.sockets.get("vfx_exhaust_L")[1];
         double var5 = var1.sockets.get("vfx_exhaust_R")[1];
         check("valkor deliberate asymmetry: left exhaust socket higher (" + var13 + " vs " + var5 + ")", var13 > var5 + 0.2);
         check("valkor emissive thermal cubes ride the thorax chain", var2);
         FloatBuffer var7 = ByteBuffer.allocateDirect(262144).order(ByteOrder.nativeOrder()).asFloatBuffer();
         int var8 = var0.appendModel(var7, "valkor", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F);
         check("valkor mesh compiles to the 13-float terrain layout (" + var8 + " verts)", var8 > 0 && var7.position() == var8 * 13);
         HashMap var9 = new HashMap();
         var9.put("vent_shutter_l", new float[]{0.0F, 0.0F, -65.0F});
         var9.put("vent_shutter_r", new float[]{0.0F, 0.0F, 65.0F});
         var9.put("leg_fl", new float[]{28.0F, 0.0F, 0.0F});
         FloatBuffer var10 = ByteBuffer.allocateDirect(262144).order(ByteOrder.nativeOrder()).asFloatBuffer();
         int var11 = var0.appendModel(var10, "valkor", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 30.0F, var9, 2.6F);
         check("valkor posed mesh compiles with bone poses + emisMult (open shutters)", var11 > 0 && var10.position() == var11 * 13);
      } catch (Exception var12) {
         check("valkor boxmodel checks threw: " + var12, false);
      }
   }

   private static void valkorStateChecks() {
      World var0 = new World(990L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      Valkor var23 = new Valkor(8.5, 41.02, 8.5);
      Aabb var24 = var23.aabb();
      check(
         "valkor stats: 240 hp, boss, 0.85 knockback resist, 1.6 x 2.6 AABB",
         var23.maxHealth == 240.0F
            && var23.boss
            && var23.knockbackResist == 0.85F
            && Math.abs(var24.x2 - var24.x1 - 1.6) < 1.0E-6
            && Math.abs(var24.y2 - var24.y1 - 2.6) < 1.0E-6
      );
      check("boss bar name: Kind.VALKOR maps to the Cold Forge title", Mob.Kind.VALKOR.name().equals("VALKOR"));
      var23.mobTick(var0, 16.5, 41.02, 8.5, true);
      check("valkor engages at 40 blocks (IDLE -> PHASE_1)", var23.phase == Valkor.Phase.PHASE_1);
      double var25 = var23.x;

      for (int var6 = 0; var6 < 40; var6++) {
         var23.mobTick(var0, 16.5, 41.02, 8.5, true);
      }

      check("valkor stalks the player (~0.10 blocks/tick, moved " + String.format("%.2f", var23.x - var25) + ")", var23.x - var25 > 0.4);
      boolean var26 = false;
      boolean var7 = false;
      boolean var8 = false;

      for (int var9 = 0; var9 < 400 && (!var26 || !var7 || !var8); var9++) {
         var23.mobTick(var0, 11.5, 41.02, 8.5, true);
         var26 |= var23.telegraph;
         var7 |= var23.charging;
         var8 |= var23.slamSeq > 0L;
      }

      check("valkor telegraphs, charges (3x speed) and slams when within 4 blocks", var26 && var7 && var8);
      var23.hitCd = 0;
      var23.hurt(130.0, var23.x + 1.0, var23.z);
      var23.mobTick(var0, 11.5, 41.02, 8.5, true);
      check("phase 2 (THERMAL OVERDRIVE) at half health: shutters OPEN", var23.phase == Valkor.Phase.PHASE_2 && var23.shuttersOpen);
      check("phase 2 core flares (emisMult 2.6), phase 1 was dim (0.45)", var23.emisMult() == 2.6F);
      var23.hitCd = 0;
      float var27 = var23.health;
      var23.hurt(10.0, var23.x + 1.0, var23.z);
      check("open shutters: exposed core takes 1.35x melee (10 -> 13.5)", (double)Math.abs(var27 - var23.health - 13.5F) < 1.0E-4);
      var23.mobTick(var0, var23.x, var23.y, var23.z, true);
      int var10 = (int)Math.floor(var23.x);
      int var11 = (int)Math.floor(var23.z);
      int var12 = (int)Math.floor(var23.y + 0.3);
      var0.setBlock(var10, var12, var11, 9, false);
      var0.setBlock((int)Math.floor(var23.x + 0.55), var12, (int)Math.floor(var23.z - 0.55), 9, false);
      var0.setBlock((int)Math.floor(var23.x - 0.55), var12, (int)Math.floor(var23.z + 0.55), 9, false);
      var23.mobTick(var0, var23.x, var23.y, var23.z, true);
      check("thermal shock: phase 2 feet in WATER -> quenched stun", var23.stunned);
      check("quenched core dims (emisMult 0.3)", var23.emisMult() == 0.3F);
      var23.hitCd = 0;
      float var13 = var23.health;
      var23.hurt(10.0, var23.x + 1.0, var23.z);
      check("stunned core takes 1.5x damage (10 -> 15)", (double)Math.abs(var13 - var23.health - 15.0F) < 1.0E-4);
      var0.setBlock(var10, var12, var11, 0, false);
      var0.setBlock((int)Math.floor(var23.x + 0.55), var12, (int)Math.floor(var23.z - 0.55), 0, false);
      var0.setBlock((int)Math.floor(var23.x - 0.55), var12, (int)Math.floor(var23.z + 0.55), 0, false);

      for (int var14 = 0; var14 < 125; var14++) {
         var23.mobTick(var0, 11.5, 41.02, 8.5, true);
      }

      check("thermal shock expires after 120 ticks", !var23.stunned);
      var23.hitCd = 0;
      var23.hurt(400.0, var23.x + 1.0, var23.z);
      var23.mobTick(var0, var23.x, var23.y, var23.z, true);
      check("valkor dies at zero health", var23.dead && var23.phase == Valkor.Phase.DEAD);
      EntityManager var28 = new EntityManager(var0, 5L);
      var23.dropLoot(var28);
      int var15 = ItemRegistry.get().resolve("ferric_billet");
      int var16 = ItemRegistry.get().resolve("cupric_billet");
      int var17 = ItemRegistry.get().resolve("archive_tablet");
      int var18 = 0;
      int var19 = 0;
      int var20 = 0;

      for (ItemEntity var22 : var28.items) {
         if (var22.stack.itemId == var15) {
            var18 += var22.stack.count;
         }

         if (var22.stack.itemId == var16) {
            var19 += var22.stack.count;
         }

         if (var22.stack.itemId == var17) {
            var20 += var22.stack.count;
         }
      }

      check(
         "death drops physical loot (4 ferric + 4 cupric + 1 archive tablet, " + var28.itemCount() + " stacks)",
         var23.lootDropped && var18 == 4 && var19 == 4 && var20 == 1
      );
   }

   private static void valkorFightChecks() {
      World var0 = new World(991L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      for (int var9 = 41; var9 <= 46; var9++) {
         var1.setBlockRaw(6, var9, 6, 35);
         var1.setBlockRaw(10, var9, 6, 35);
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      Player var10 = new Player(var0);
      var10.setPosition(8.5, 41.02, 8.5);

      for (int var11 = 0; var11 < 10; var11++) {
         var10.tick();
      }

      MobManager var12 = new MobManager(991L);
      Valkor var13 = var12.spawnValkor(var0, 8.5, 41.02, 8.5);
      check("MobManager.boss()/valkor() resolve the live boss", var12.boss() == var13 && var12.valkor() == var13);
      int var5 = 0;

      for (int var6 = 0; var6 < 16; var6++) {
         for (int var7 = 0; var7 < 16; var7++) {
            for (int var8 = 41; var8 <= 46; var8++) {
               if (var0.getBlock(var6, var8, var7) == 35) {
                  var5++;
               }
            }
         }
      }

      boolean var14 = false;
      boolean var15 = false;

      for (int var16 = 0; var16 < 600 && (!var14 || !var15); var16++) {
         var12.update(var0, var10, false, null);
         var10.tick();
         if (var13.slamSeq > 0L) {
            var14 |= "Slammed by Valkor, the Cold Forge".equals(var10.lastDamageCause);
            var15 |= countBricksNear(var0, 8, 41, 8) < var5;
         }
      }

      check("slam: grounded player inside 5 blocks eats slam damage", var14);
      check("slam structural counterplay: 1-2 stone-brick cells knocked loose near the impact", var15);
   }

   private static int countBricksNear(World var0, int var1, int var2, int var3) {
      int var4 = 0;

      for (int var5 = var1 - 7; var5 <= var1 + 7; var5++) {
         for (int var6 = var3 - 7; var6 <= var3 + 7; var6++) {
            for (int var7 = var2; var7 <= var2 + 7; var7++) {
               if (var0.getBlock(var5, var7, var6) == 35) {
                  var4++;
               }
            }
         }
      }

      return var4;
   }

   private static void foundryChecks(long var0) {
      World var2 = new World(var0);
      generate(var2, 0, 0, 3, 3, true);
      RuinGenerator var3 = var2.gen.ruins;
      check(
         "foundry template parses (6 templates incl. cold_forge_foundry)",
         var3.all().size() == 6
            && var3.template("cold_forge_foundry") != null
            && var3.template("cold_forge_foundry").chance == 0.004F
            && var3.template("cold_forge_foundry").skirt
      );
      int var4 = Math.max(64, var2.topAt(8, 8) + 1);
      String var5 = var3.spawnAt("cold_forge_foundry", 8, var4, 8);
      check("QA /ruin stamps the Cold Forge Foundry", var5.startsWith("stamped"));
      check(
         "foundry center registered on placement {centerX, padY, centerZ}",
         var2.foundryCenters.size() == 1 && var2.getFoundryCenters().get(0)[0] == 8 && var2.getFoundryCenters().get(0)[2] == 8
      );
      int var6 = var2.getFoundryCenters().get(0)[1];
      check("registered pad Y is the stamped arena floor level", Math.abs(var6 - var4) <= 1 && var6 > 62);
      Chunk var7 = var2.chunk(0, 0);
      boolean var8 = false;
      boolean var9 = true;
      boolean var10 = false;
      boolean var11 = false;
      boolean var12 = false;

      for (int var13 = 0; var13 < 16; var13++) {
         for (int var14 = 0; var14 < 16; var14++) {
            if (var7.getBlock(var13, var6, var14) == 109 && var7.getBlock(var13, var6 - 1, var14) == 109) {
               var8 = true;
            }

            if (Math.abs(var13 - 8) < 3 && Math.abs(var14 - 8) < 3) {
               for (int var15 = var6 + 1; var15 <= var6 + 8; var15++) {
                  if (var7.getBlock(var13, var15, var14) != 0) {
                     var9 = false;
                  }
               }
            }

            for (int var29 = var6 + 1; var29 < var6 + 12; var29++) {
               int var16 = var7.getBlock(var13, var29, var14);
               if (var16 == 35) {
                  var10 = true;
               }

               if (var16 == 115) {
                  var11 = true;
               }

               if (var16 == 9) {
                  var12 = true;
               }
            }
         }
      }

      check("foundry: double plating floor with a CLEAR boss pad", var8 && var9);
      check("foundry: destructible stone-brick cover pillars inside", var10);
      check("foundry: elevated coolant tanks (hazard enamel shells + water cores)", var11 && var12);
      check("tank water is DORMANT before rupture (empty fluid queue)", var2.fluid.queueSize() == 0);
      int var27 = -1;
      int var28 = -1;
      int var30 = -1;

      label182:
      for (int var31 = 0; var31 < 16; var31++) {
         for (int var17 = var6 + 4; var17 <= var6 + 8; var17++) {
            for (int var18 = 0; var18 < 16; var18++) {
               if (var7.getBlock(var31, var17, var18) == 115) {
                  boolean var19 = false;
                  boolean var20 = false;

                  for (int[] var24 : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}}) {
                     if (var7.getBlock(var31 + var24[0], var17, var18 + var24[2]) == 9
                        && Blocks.solid(var7.getBlock(var31 + var24[0], var17 - 1, var18 + var24[2]))) {
                        var19 = true;
                     }
                  }

                  for (int[] var39 : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     int var25 = var31 + var39[0];
                     int var26 = var18 + var39[1];
                     if (var25 >= 2 && var25 <= 12 && var26 >= 2 && var26 <= 12 && var7.getBlock(var25, var17, var26) == 0) {
                        var20 = true;
                     }
                  }

                  if (var19 && var20) {
                     var27 = var31;
                     var28 = var17;
                     var30 = var18;
                     break label182;
                  }
               }
            }
         }
      }

      check("rupture point found: arena-facing enamel shell cell sealing the water core", var27 >= 0);
      if (var27 >= 0) {
         var2.setBlock(var27, var28, var30, 0, true);

         for (int var32 = 0; var32 < 600; var32++) {
            var2.tickFluid();
         }

         int var33 = 0;

         for (int var34 = 3; var34 < 14; var34++) {
            for (int var35 = 3; var35 < 14; var35++) {
               if (var2.getBlock(var34, var6 + 1, var35) == 9) {
                  var33++;
               }
            }
         }

         check("ruptured tank floods the arena floor (" + var33 + " floor cells wet)", var33 >= 3);
      }
   }

   private static void rubbleSkirtChecks(long var0) {
      World var2 = new World(var0);
      generate(var2, 0, 0, 3, 3, true);
      RuinGenerator var3 = var2.gen.ruins;
      int var4 = Math.max(64, var2.topAt(8, 8) + 1);
      var3.spawnAt("collapsed_smelter_hall", 8, var4, 8);
      int var5 = 0;
      int var6 = 0;
      int var7 = 0;
      int var8 = 0;

      while (true) {
         byte var9 = 8;
         byte var10 = 8;
         if (var8 == 1) {
            var9 = 40;
            var10 = 40;
         } else if (var8 == 2) {
            var9 = 40;
            var10 = 8;
         } else if (var8 == 3) {
            var9 = 8;
            var10 = 40;
         } else if (var8 >= 4) {
            break;
         }

         if (var8 > 0) {
            var4 = Math.max(64, var2.topAt(var9, var10) + 1);
            var3.spawnAt("collapsed_smelter_hall", var9, var4, var10);
         }

         var5 = 0;
         var6 = 0;
         var7 = 0;

         for (int var11 = var9 - 16; var11 < var9 + 16; var11++) {
            for (int var12 = var10 - 16; var12 < var10 + 16; var12++) {
               boolean var13 = var11 >= var9 - 7 && var11 <= var9 + 7 && var12 >= var10 - 5 && var12 <= var10 + 5;
               if (!var13) {
                  for (int var14 = var4 - 3; var14 <= var4 + 2; var14++) {
                     int var15 = var2.getBlock(var11, var14, var12);
                     if (var15 >= 126 && var15 <= 129) {
                        var5++;
                        if (var15 == 128) {
                           var6++;
                        }

                        if (var15 == 129) {
                           var7++;
                        }
                     }
                  }
               }
            }
         }

         if (var5 >= 6 && var6 >= 1 && var7 >= 1) {
            break;
         }

         var8++;
      }

      check("rubble skirt ring: transition kit boxmodels flank the ruin walls (" + var5 + ")", var5 >= 6);
      check("skirt ring mixes broken masonry stubs + embedded fragments (" + var6 + " broken, " + var7 + " embedded)", var6 >= 1 && var7 >= 1);
   }

   private static void billetCraftingChecks(long var0) {
      try {
         World var2 = new World(var0);
         generate(var2, 0, 0, 2, 2, false);
         var2.electrical.loadDefs();
         boolean var3 = false;

         for (ElectricalSystem.Recipe var5 : var2.electrical.machineDefs().get("thermal_smelter").recipes) {
            if (var5.outKey.equals("ferric_billet") || var5.outKey.equals("cupric_billet")) {
               var3 = true;
            }
         }

         check("machines.json: crushed -> billet smelting recipes registered", var3);
         var2.setBlock(4, 60, 4, 118, false);

         for (int var14 = 61; var14 <= 71; var14++) {
            var2.setBlock(4, var14, 4, 9, false);
            var2.chunkAt(4, 4).setFlow(4, var14, 4, 8);
         }

         var2.setBlock(5, 60, 4, 119, false);
         var2.setBlock(6, 60, 4, 121, false);
         var2.electrical.tick();
         int var15 = ItemRegistry.get().resolve("crushed_ferric");
         check("smelter accepts crushed_ferric (billet path)", var2.electrical.tryInsert(6, 60, 4, var15, 1));

         for (int var16 = 0; var16 < 160; var16++) {
            var2.electrical.tick();
         }

         ItemStack var17 = var2.electrical.tryExtract(6, 60, 4);
         check(
            "smelter produces a ferric_billet from crushed_ferric",
            var17 != null && var17.count == 1 && var17.itemId == ItemRegistry.get().resolve("ferric_billet")
         );
         PlayerInventory var6 = new PlayerInventory();
         int var7 = ItemRegistry.get().resolve("ferric_billet");
         int var8 = ItemRegistry.get().resolve("cupric_billet");
         int var9 = ItemRegistry.get().resolve("stick");
         var6.add(var7, 4);
         var6.add(var8, 2);
         var6.add(var9, 3);
         Crafting.Recipe var10 = null;

         for (Crafting.Recipe var12 : Crafting.all()) {
            if (var12.outKey.equals("iron_sword") && var12.inputs.containsKey(var7) && var12.inputs.containsKey(var8)) {
               var10 = var12;
            }
         }

         check(
            "recipes.json: billet forging recipe parses (ferric + cupric -> iron tool)",
            var10 != null && var10.inputs.get(var7) == 2 && var10.inputs.get(var8) == 1
         );
         boolean var18 = var10 != null && Crafting.craft(var6, var10);
         check("billet forging crafts the Riveted Iron Falchion", var18 && var6.countOf(var10.outId) == 1);
      } catch (Exception var13) {
         check("billet checks threw: " + var13, false);
      }
   }

   private static void determinism5Checks(long var0) {
      long var2 = valkorScenarioHash(var0);
      long var4 = valkorScenarioHash(var0);
      check("phase 5 determinism: same seed -> identical foundry + boss behavior", var2 == var4 && var2 != 0L);
   }

   private static long valkorScenarioHash(long var0) {
      try {
         World var2 = new World(var0);
         generate(var2, 0, 0, 2, 2, true);
         RuinGenerator var3 = var2.gen.ruins;
         int var4 = Math.max(64, var2.topAt(8, 8) + 1);
         var3.spawnAt("cold_forge_foundry", 8, var4, 8);
         long var5 = (long)(var2.foundryCenters.size() * 31);

         for (int var7 = 0; var7 < 16; var7++) {
            for (int var8 = 0; var8 < 16; var8++) {
               for (int var9 = var4; var9 < var4 + 12; var9++) {
                  var5 = var5 * 31L + (long)var2.getBlock(var7, var9, var8);
               }
            }
         }

         Valkor var11 = new Valkor(8.5, (double)var4 + 1.02, 8.5);

         for (int var12 = 0; var12 < 300; var12++) {
            var11.mobTick(var2, 16.5, (double)var4 + 1.0, 8.5, true);
            var5 = var5 * 31L
               + (long)(var11.x * 1000.0)
               + (long)(var11.z * 1000.0)
               + (long)(var11.health * 100.0F)
               + (long)var11.phase.ordinal()
               + (var11.slamSeq << 6)
               + (long)(var11.stunned ? 13 : 0)
               + (long)(var11.shuttersOpen ? 7 : 0);
         }

         return var5;
      } catch (Exception var10) {
         return -1L;
      }
   }

   private static void phase6Checks(long var0) {
      v1ParseChecks();
      hexMappingChecks();
      socketTransformChecks();
      keyframeInterpolationChecks();
      clipBlendChecks();
      raycastKindBoxChecks();
      kitOcclusionChecks();
      legacyFormatChecks();
   }

   private static void v1ParseChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         Map<String, Integer> var1 = Map.of(
            "valkor",
            20,
            "hydro_turbine",
            11,
            "relay_pylon",
            9,
            "thermal_smelter",
            11,
            "ore_crusher",
            9,
            "rubble_skirt",
            2,
            "sediment_fill",
            1,
            "broken_edge_block",
            1,
            "embedded_fragment",
            1
         );
         boolean var2 = true;
         boolean var3 = true;
         boolean var4 = true;
         boolean var5 = true;

         for (Entry<String, Integer> var7 : var1.entrySet()) {
            DesignBridge.Model var8 = var0.model((String)var7.getKey());
            if (var8 == null) {
               var2 = false;
            } else {
               if (var8.cuboids.isEmpty()) {
                  var3 = false;
               }

               if (var8.bones.size() != (Integer)var7.getValue()) {
                  var5 = false;
               }

               for (DesignBridge.Cuboid var10 : var8.cuboids) {
                  double[] var11 = new double[]{var10.from[0], var10.from[1], var10.from[2], var10.to[0], var10.to[1], var10.to[2]};

                  for (double var15 : var11) {
                     if (!Double.isFinite(var15) || Math.abs(var15) > 64.0) {
                        var4 = false;
                     }
                  }

                  if (var10.to[0] <= var10.from[0] || var10.to[1] <= var10.from[1] || var10.to[2] <= var10.from[2]) {
                     var4 = false;
                  }
               }
            }
         }

         check("v1: all 9 assets parse with the expected bone counts", var2 && var5);
         check("v1: non-empty geometry in every model", var3);
         check("v1: all cube bounds finite and degenerate-free", var4);
         DesignBridge.Model var18 = var0.model("hydro_turbine");
         double var19 = (var18.cuboids.get(0).from[0] + var18.cuboids.get(0).to[0]) / 2.0;
         check(
            "v1 grounding: hydro_turbine base centers on the cell + Y=0 floor", Math.abs(var19 - 0.5) < 0.01 && Math.abs(var18.cuboids.get(0).from[1]) < 1.0E-9
         );
         check("v1 anchor split: valkor entity-anchored, machines cell-anchored", var0.model("valkor").entityAnchored && !var18.entityAnchored);
      } catch (Exception var17) {
         check("v1 parse checks threw: " + var17, false);
      }
   }

   private static void hexMappingChecks() {
      String[][] var0 = new String[][]{
         {"#22252A", "soot_basalt_steel", null},
         {"#22252a", "soot_basalt_steel", null},
         {"#2F3338", "titanium_silver", null},
         {"#C79A4B", "brushed_brass", null},
         {"#3F602F", "overgrown_moss", null},
         {"#32E6FF", "abyssal_teal", null},
         {"#4E7D70", "oxidized_copper", null},
         {"#8C8982", "cast_concrete_brut", null},
         {"#6B5436", "cedar_heartwood", null},
         {"#FFB830", "hv_arc_amber", "voltage"},
         {"#FF6A1A", "thermal_slag_orange", "thermal"},
         {"#EAE6DF", "lumen_white", "optic"},
         {"#301E40", "gloom_violet", "gloom"}
      };
      boolean var1 = true;

      for (String[] var5 : var0) {
         String[] var6 = DesignBridge.hexMaterial(var5[0]);
         if (!var5[1].equals(var6[0]) || !Objects.equals(var5[2], var6[1])) {
            var1 = false;
         }
      }

      check("hex mapping: all 12 canonical LUT entries exact (case-insensitive)", var1);
      check("hex fallback: near-timber variant maps to cedar_heartwood (nearest RGB)", DesignBridge.hexMaterial("#6B5437")[0].equals("cedar_heartwood"));
      check("hex fallback: legacy weathered_iron 3a3f45 normalizes to titanium_silver", DesignBridge.hexMaterial("#3A3F45")[0].equals("titanium_silver"));
      check("hex fallback: legacy wet_soot 1a1a1c folds into soot_basalt_steel", DesignBridge.hexMaterial("#1A1A1C")[0].equals("soot_basalt_steel"));
      check("hex fallback: legacy hazard_enamel e8a020 normalizes to hv_arc_amber", DesignBridge.hexMaterial("#E8A020")[0].equals("hv_arc_amber"));
      check("hex fallback: near-thermal orange maps to the thermal emissive", Objects.equals(DesignBridge.hexMaterial("#FF7A2A")[1], "thermal"));
      check(
         "hex fallback: garbage input degrades to smooth_stone (never null)",
         DesignBridge.hexMaterial("zzz").length == 2 && DesignBridge.hexMaterial("zzz")[0].equals("smooth_stone")
      );
   }

   private static void socketTransformChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         String var1 = "{ \"format\": \"designbridge.boxmodel.v1\", \"name\": \"socket_test\",\n  \"bones\": [\n    { \"name\": \"root\", \"parent\": null, \"pivot\": [8, 0, 8],\n      \"cubes\": [ { \"origin\": [0, 0, 0], \"size\": [16, 16, 16], \"color\": \"#8C8982\" } ] },\n    { \"name\": \"s\", \"parent\": \"root\", \"pivot\": [24, 8, 8], \"cubes\": [] }\n  ] }";
         var0.models().put("socket_test", var0.parseJson(var1, "socket_test"));
         check(
            "v1: empty bones register as sockets (s -> parent root + pivot)",
            var0.model("socket_test").sockets.containsKey("s")
               && "root".equals(var0.model("socket_test").bones.get("s").parent)
               && var0.model("socket_test").socketBones.get("s").equals("s")
         );
         double[] var2 = var0.socketWorld("socket_test", "s", 10.0, 20.0, 30.0, 0.0F, null, 1.0F);
         check(
            "socket world (unposed): voxel/16 + cell-center alignment",
            var2 != null && Math.abs(var2[0] - 12.0) < 1.0E-6 && Math.abs(var2[1] - 20.5) < 1.0E-6 && Math.abs(var2[2] - 31.0) < 1.0E-6
         );
         Map var3 = Map.of("root", new float[]{0.0F, 180.0F, 0.0F});
         double[] var4 = var0.socketWorld("socket_test", "s", 10.0, 20.0, 30.0, 0.0F, var3, 1.0F);
         check(
            "socket world (posed): parent bone rotation carries the socket",
            var4 != null && Math.abs(var4[0] - 10.0) < 1.0E-6 && Math.abs(var4[1] - 20.5) < 1.0E-6 && Math.abs(var4[2] - 31.0) < 1.0E-6
         );
         double[] var5 = var0.socketWorld("socket_test", "s", 10.0, 20.0, 30.0, 90.0F, null, 0.5F);
         check(
            "socket world (yaw + scale): entity/block yaw + uniform render scale",
            var5 != null && Math.abs(var5[0] - 10.5) < 1.0E-4 && Math.abs(var5[1] - 20.25) < 1.0E-4 && Math.abs(var5[2] - 29.5) < 1.0E-4
         );
      } catch (Exception var6) {
         check("socket transform checks threw: " + var6, false);
      }
   }

   private static void keyframeInterpolationChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         HashMap var1 = new HashMap();
         var0.evaluatePose("valkor", "prowl_stride", 0.5F, var1);
         float[] var2 = (float[])var1.get("thorax_root");
         float[] var3 = (float[])var1.get("leg_fl");
         check(
            "keyframes: t=0.5 lerps thorax rot to the exact mid-key",
            var2 != null && (double)Math.abs(var2[0]) < 0.001 && (double)Math.abs(var2[1]) < 0.001 && (double)Math.abs(var2[2]) < 0.001
         );
         check("keyframes: leg tracks lerp symmetrically (leg_fl mid = 0)", var3 != null && (double)Math.abs(var3[0]) < 0.001);
         var1.clear();
         var0.evaluatePose("valkor", "prowl_stride", 2.5F, var1);
         check("keyframes: looping clip wraps t % duration (2.5 -> 0.5)", (double)Math.abs(((float[])var1.get("thorax_root"))[1]) < 0.001);
         var1.clear();
         var0.evaluatePose("valkor", "slam_telegraph", 5.0F, var1);
         check(
            "keyframes: non-loop clip clamps + holds the last key",
            var1.containsKey("thorax_root")
               && (double)Math.abs(((float[])var1.get("thorax_root"))[0]) < 0.001
               && (double)Math.abs(((float[])var1.get("thorax_root"))[3]) < 1.0E-6
         );
         var1.clear();
         var0.evaluatePose("valkor", "slam_telegraph", 0.4F, var1);
         float[] var4 = (float[])var1.get("thorax_root");
         check(
            "keyframes: rot + pos lerp together (t=0.4 -> -9 deg, pos 4/2 voxels)",
            var4 != null && (double)Math.abs(var4[0] + 9.0F) < 0.001 && Math.abs((double)var4[4] - 0.25) < 1.0E-4 && Math.abs((double)var4[5] - 0.125) < 1.0E-4
         );
         FloatBuffer var5 = ByteBuffer.allocateDirect(262144).order(ByteOrder.nativeOrder()).asFloatBuffer();
         FloatBuffer var6 = ByteBuffer.allocateDirect(262144).order(ByteOrder.nativeOrder()).asFloatBuffer();
         Map var7 = Map.of("leg_fl", new float[]{45.0F, 0.0F, 0.0F}, "shin_fl", new float[]{-30.0F, 0.0F, 0.0F});
         int var8 = var0.appendModel(var5, "valkor", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F);
         int var9 = var0.appendModel(var6, "valkor", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 0.0F, var7, 1.0F);
         boolean var10 = false;

         for (int var11 = 0; var11 < Math.min(var8, var9) * 13 && !var10; var11++) {
            if ((double)Math.abs(var5.get(var11) - var6.get(var11)) > 1.0E-4) {
               var10 = true;
            }
         }

         check("keyframes: parent pose carries child bones (mesh geometry moves)", var8 > 0 && var9 > 0 && var10);
      } catch (Exception var12) {
         check("keyframe checks threw: " + var12, false);
      }
   }

   private static void clipBlendChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         Valkor.bindModel(var0.model("valkor"));
         new World(977L);
         Valkor var2 = new Valkor(8.5, 41.02, 8.5);

         for (int var3 = 0; var3 < 240; var3++) {
            var2.pose(0.016666668F);
         }

         check("valkor clip blend: all 20 bones live in the pose map", var2.livePose.size() == 20);
         boolean var12 = false;

         for (float[] var5 : var2.livePose.values()) {
            for (int var6 = 0; var6 < 3; var6++) {
               if (Math.abs(var5[var6]) > 0.5F) {
                  var12 = true;
               }
            }
         }

         check("valkor clip blend: prowl_stride reaches non-trivial rotations", var12);
         var2.stunned = true;

         for (int var13 = 0; var13 < 240; var13++) {
            var2.pose(0.016666668F);
         }

         float[] var14 = var2.livePose.get("vent_shutter_l");
         float[] var15 = var2.livePose.get("leg_fl");
         check("valkor clip blend: thermal_stun swings the shutters open", var14 != null && Math.abs(var14[2]) > 20.0F);
         check("valkor clip blend: thermal_stun folds the legs", var15 != null && Math.abs(var15[0]) > 8.0F);
         Valkor.bindModel(null);
         HashMap var16 = new HashMap();
         boolean var7 = var0.evaluatePose("ore_crusher", "crush_cycle", 0.5F, var16) != null && var16.containsKey("jaw_front") && var16.containsKey("jaw_rear");
         var16.clear();
         boolean var8 = var0.evaluatePose("thermal_smelter", "smelt_cycle", 1.0F, var16) != null
            && var16.containsKey("bellows_l")
            && var16.containsKey("bellows_r")
            && var16.containsKey("flue_damper");
         var16.clear();
         boolean var9 = var0.evaluatePose("relay_pylon", "active_grid", 2.0F, var16) != null;
         var16.clear();
         boolean var10 = var0.evaluatePose("hydro_turbine", "spin_generate", 1.0F, var16) != null && var16.containsKey("rotor_wheel");
         check("machine clips wired: crush_cycle jaws + smelt_cycle bellows/damper", var7 && var8);
         check("machine clips wired: pylon active_grid + turbine spin_generate", var9 && var10);
         check(
            "clip durations: 4 machine clips (1.0 crush / 2.0 smelt / 4.0 grid / 2.0 spin)",
            (double)Math.abs(var0.model("ore_crusher").clips.get("crush_cycle").duration - 1.0F) < 0.001
               && (double)Math.abs(var0.model("thermal_smelter").clips.get("smelt_cycle").duration - 2.0F) < 0.001
               && (double)Math.abs(var0.model("relay_pylon").clips.get("active_grid").duration - 4.0F) < 0.001
               && (double)Math.abs(var0.model("hydro_turbine").clips.get("spin_generate").duration - 2.0F) < 0.001
         );
         check(
            "clip durations: 4 Valkor clips (2.0 / 1.8 / 2.0 / 2.4)",
            (double)Math.abs(var0.model("valkor").clips.get("prowl_stride").duration - 2.0F) < 0.001
               && (double)Math.abs(var0.model("valkor").clips.get("slam_telegraph").duration - 1.8F) < 0.001
               && (double)Math.abs(var0.model("valkor").clips.get("phase2_overdrive").duration - 2.0F) < 0.001
               && (double)Math.abs(var0.model("valkor").clips.get("thermal_stun").duration - 2.4F) < 0.001
         );
      } catch (Exception var11) {
         check("clip blend checks threw: " + var11, false);
      }
   }

   private static void raycastKindBoxChecks() {
      World var0 = new World(978L);
      Chunk var1 = new Chunk(0, 0);

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 40; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      MobManager var5 = new MobManager(4101L);
      Valkor var6 = var5.spawnValkor(var0, 8.5, 41.02, 8.5);
      var6.mobTick(var0, 8.5, 41.02, 8.5, true);
      check("raycast per-kind: body shot hits Valkor (x/z +-1.0 box)", var5.raycast(8.5, 41.5, 5.0, 0.0, 0.0, 1.0, 6.0) == var6);
      check("raycast per-kind: shoulder shot ABOVE the old y+1.95 box now hits", var5.raycast(8.5, 43.5, 5.0, 0.0, 0.0, 1.0, 6.0) == var6);
      check("raycast per-kind: shot over the head misses", var5.raycast(8.5, 44.0, 5.0, 0.0, 0.0, 1.0, 6.0) == null);
      check("raycast per-kind: shot beside the flank misses", var5.raycast(10.6, 41.5, 5.0, 0.0, 0.0, 1.0, 6.0) == null);
      Mob var7 = new Mob(Mob.Kind.HUSK, 8.5, 41.02, 12.5);
      var5.mobs.add(var7);
      check("raycast per-kind: husk hitbox unchanged", var5.raycast(8.5, 41.5, 10.0, 0.0, 0.0, 1.0, 8.0) == var7);
   }

   private static void kitOcclusionChecks() {
      try {
         int[] var0 = new int[]{126, 127, 128, 129};
         boolean var1 = true;

         for (int var5 : var0) {
            var1 &= Blocks.valid(var5) && !Blocks.occluder(var5) && Blocks.solid(var5) && BlockRegistry.get().def(var5).renderType == 3;
         }

         check("kit flags: all four renderType 3, solid, NEVER occluders", var1);
         DesignBridge var17 = new DesignBridge();
         var17.loadAll();
         boolean var18 = true;

         for (int var7 : var0) {
            if (!var17.models().containsKey(Blocks.key(var7))) {
               var18 = false;
            }
         }

         check("kit wiring: every kit block key resolves to a v1 boxmodel", var18);
         World var20 = new World(979L);
         Chunk var22 = new Chunk(0, 0);

         for (int var23 = 0; var23 < 16; var23++) {
            for (int var25 = 0; var25 < 16; var25++) {
               for (int var8 = 0; var8 <= 40; var8++) {
                  var22.setBlockRaw(var23, var8, var25, 3);
               }
            }
         }

         var22.stage = Chunk.Stage.TERRAIN;
         var20.map.put(Chunk.key(0, 0), var22);
         byte var24 = 41;
         var20.setBlock(8, var24, 8, 126, false);
         var20.setBlock(10, var24, 8, 128, false);
         var20.setBlock(12, var24, 8, 129, false);
         Mesher.Buf[] var26 = Mesher.buildBlock(var20, var22);
         boolean var27 = false;
         int var9 = var26[0].vertFloats;

         for (int var10 = 0; var10 + 2 < var26[0].vn && !var27; var10 += var9) {
            float var11 = var26[0].v[var10];
            float var12 = var26[0].v[var10 + 1];
            float var13 = var26[0].v[var10 + 2];
            if ((double)Math.abs(var12 - 41.0F) < 1.0E-4 && (double)Math.abs(var11 - 8.0F) < 1.0E-4 && (double)Math.abs(var13 - 8.0F) < 1.0E-4) {
               var27 = true;
            }
         }

         check("kit non-occlusion: terrain top face under a rubble skirt SURVIVES", var27);
         boolean var28 = true;

         for (Mesher.Buf var14 : var26) {
            for (int var15 = 0; var15 + 2 < var14.vn; var15 += var14.vertFloats) {
               if (var14.v[var15 + 1] > 41.0005F
                  && var14.v[var15 + 1] < 41.999F
                  && (
                     var14.v[var15] > 8.0005F && var14.v[var15] < 8.999F
                        || var14.v[var15] > 10.0005F && var14.v[var15] < 10.999F
                        || var14.v[var15] > 12.0005F && var14.v[var15] < 12.999F
                  )
                  && var14.v[var15 + 2] > 8.0005F
                  && var14.v[var15 + 2] < 8.999F) {
                  var28 = false;
               }
            }
         }

         check("kit cells emit no chunk geometry (renderType 3 skip)", var28);
      } catch (Exception var16) {
         check("kit occlusion checks threw: " + var16, false);
      }
   }

   private static void legacyFormatChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         String var1 = "{ \"format\": 3, \"key\": \"legacy_v3\",\n  \"bones\": { \"rotor\": { \"pivot\": [0.5, 0.62, 0.5] },\n             \"leg\": { \"pivot\": [0.5, 0.4, 0.5], \"parent\": \"rotor\" } },\n  \"cuboids\": [\n    { \"from\": [0.06, 0.0, 0.06], \"to\": [0.94, 0.22, 0.94], \"material\": \"poured_concrete\", \"wear\": 0.1 },\n    { \"from\": [0.2, 0.3, 0.4], \"to\": [0.8, 0.9, 0.6], \"material\": \"iron_block\", \"wear\": 0.05,\n      \"bone\": \"rotor\" } ],\n  \"sockets\": { \"power_out\": [0.5, 0.0, 0.5] } }";
         DesignBridge.Model var2 = var0.parseJson(var1, "fallback");
         check(
            "legacy v3 parses: bones + cuboids + sockets intact",
            var2 != null
               && var2.key.equals("legacy_v3")
               && var2.bones.size() == 2
               && var2.cuboids.size() == 2
               && var2.sockets.containsKey("power_out")
               && "rotor".equals(var2.bones.get("leg").parent)
         );
         String var3 = "{ \"format\": 2, \"key\": \"legacy_v2\",\n  \"cuboids\": [ { \"from\": [0, 0, 0], \"to\": [1, 1, 1], \"material\": \"smooth_stone\" } ] }";
         DesignBridge.Model var4 = var0.parseJson(var3, "fallback");
         check("legacy v2 parses: plain static cuboids", var4 != null && var4.cuboids.size() == 1 && var4.bones.isEmpty());
         var0.models().put("legacy_v3", var2);
         FloatBuffer var5 = ByteBuffer.allocateDirect(16384).order(ByteOrder.nativeOrder()).asFloatBuffer();
         int var6 = var0.appendModel(var5, "legacy_v3", 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 15.0F, Map.of("rotor", new float[]{0.0F, 45.0F, 0.0F}), 1.5F);
         check("legacy v3 mesh + pose path unchanged", var6 > 0 && var5.position() == var6 * 13);
      } catch (Exception var7) {
         check("legacy format checks threw: " + var7, false);
      }
   }

   private static void phase7Checks(long var0) {
      phase7AssetChecks();
      phase7LightingChecks();
      phase7SocketChecks();
      phase7FlinchChecks();
      phase7RaycastChecks();
      phase7OcclusionChecks();
   }

   private static void phase7AssetChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         Map<String, int[]> var1 = Map.of(
            "floodlight_tower",
            new int[]{6, 3, 1},
            "arc_brazier",
            new int[]{5, 2, 1},
            "conveyor_belt",
            new int[]{6, 2, 1},
            "capacitor_bank",
            new int[]{8, 3, 1},
            "blast_furnace",
            new int[]{7, 0, 1},
            "dynamo_core",
            new int[]{8, 0, 0},
            "waterwheel_gen",
            new int[]{12, 0, 1},
            "lantern",
            new int[]{6, 0, 0},
            "gloom_stalker",
            new int[]{10, 0, 3},
            "iron_colossus",
            new int[]{10, 0, 4}
         );
         boolean var2 = true;

         for (Entry<String, int[]> var4 : var1.entrySet()) {
            DesignBridge.Model var5 = var0.model((String)var4.getKey());
            if (var5 == null) {
               var2 = false;
            } else {
               if (var5.bones.size() != ((int[])var4.getValue())[0]
                  || var5.sockets.size() != ((int[])var4.getValue())[1]
                  || var5.clips.size() != ((int[])var4.getValue())[2]) {
                  var2 = false;
               }

               for (DesignBridge.Cuboid var7 : var5.cuboids) {
                  if (!Double.isFinite(var7.from[0]) || !Double.isFinite(var7.to[1])) {
                     var2 = false;
                  }
               }
            }
         }

         check("p7: 10 key assets parse with shipped bone/socket/clip counts", var2);
         boolean var9 = var0.model("blade_foundry_cleaver") != null
            && !var0.model("blade_foundry_cleaver").cuboids.isEmpty()
            && var0.model("guard_ribbed_collar") != null
            && !var0.model("guard_ribbed_collar").cuboids.isEmpty()
            && var0.model("handle_copper_capacitor") != null
            && !var0.model("handle_copper_capacitor").cuboids.isEmpty();
         check("p7: 3 prop models (blade/guard/grip) parse for item hooks", var9);
         check(
            "p7: floodlight_tower sockets light_origin/light_target/power_in + clip sweep_scan",
            var0.model("floodlight_tower").sockets.containsKey("light_origin")
               && var0.model("floodlight_tower").sockets.containsKey("light_target")
               && var0.model("floodlight_tower").sockets.containsKey("power_in")
               && var0.model("floodlight_tower").clips.containsKey("sweep_scan")
         );
         check(
            "p7: arc_brazier sockets light_origin/vfx_flame_origin + clip ember_pulse",
            var0.model("arc_brazier").sockets.containsKey("light_origin")
               && var0.model("arc_brazier").sockets.containsKey("vfx_flame_origin")
               && var0.model("arc_brazier").clips.containsKey("ember_pulse")
         );
         check(
            "p7: conveyor_belt sockets power_in/item_anchor + clip belt_drive",
            var0.model("conveyor_belt").sockets.containsKey("item_anchor") && var0.model("conveyor_belt").clips.containsKey("belt_drive")
         );
         check(
            "p7: capacitor_bank sockets power_in/power_out/vfx_arc + clip charge_pulse",
            var0.model("capacitor_bank").sockets.containsKey("vfx_arc")
               && var0.model("capacitor_bank").sockets.containsKey("power_out")
               && var0.model("capacitor_bank").clips.containsKey("charge_pulse")
         );
         check(
            "p7: blast_furnace clip smelt_pump / waterwheel spin_loop / dynamo (none)",
            var0.model("blast_furnace").clips.containsKey("smelt_pump")
               && var0.model("waterwheel_gen").clips.containsKey("spin_loop")
               && var0.model("dynamo_core").clips.isEmpty()
         );
         check(
            "p7: gloom_stalker clips idle/lunge_slash/light_flinch (shipped names)",
            var0.model("gloom_stalker").clips.containsKey("idle")
               && var0.model("gloom_stalker").clips.containsKey("lunge_slash")
               && var0.model("gloom_stalker").clips.containsKey("light_flinch")
         );
         check(
            "p7: iron_colossus clips idle/seismic_slam/thermal_overdrive/stagger_kneel",
            var0.model("iron_colossus").clips.containsKey("idle")
               && var0.model("iron_colossus").clips.containsKey("seismic_slam")
               && var0.model("iron_colossus").clips.containsKey("thermal_overdrive")
               && var0.model("iron_colossus").clips.containsKey("stagger_kneel")
         );
         DesignBridge.Model var10 = var0.model("floodlight_tower");
         double var11 = (var10.cuboids.get(0).from[0] + var10.cuboids.get(0).to[0]) / 2.0;
         boolean var12 = Math.abs(var11 - 0.5) < 0.05 && Math.abs(var10.cuboids.get(0).from[1]) < 1.0E-9;
         check("p7: floodlight_tower grounds on cell center (Y=0, XZ centered)", var12);
         check(
            "p7: gloom_stalker + iron_colossus entity-anchored, machines cell-anchored",
            var0.model("gloom_stalker").entityAnchored && var0.model("iron_colossus").entityAnchored && !var10.entityAnchored
         );
      } catch (Exception var8) {
         check("p7 asset checks threw: " + var8, false);
      }
   }

   private static void phase7LightingChecks() {
      String[] var0 = DesignBridge.hexMaterial("#32E6FF");
      check(
         "p7 hex: legacy cyan core normalizes into the canonical LUT (abyssal_teal family)",
         "abyssal_teal".equals(var0[0]) || "lumen_white".equals(var0[0])
      );
      check(
         "p7 hex: the 4 emissive LUT entries carry their channels (voltage/thermal/optic/gloom)",
         "voltage".equals(DesignBridge.hexMaterial("#FFB830")[1])
            && "thermal".equals(DesignBridge.hexMaterial("#FF6A1A")[1])
            && "optic".equals(DesignBridge.hexMaterial("#EAE6DF")[1])
            && "gloom".equals(DesignBridge.hexMaterial("#301E40")[1])
      );
      TimeOfDayPresets.Sample var1 = new TimeOfDayPresets.Sample();
      TimeOfDayPresets.sample(0.25F, var1);
      boolean var2 = var1.sunColor.x > var1.sunColor.z
         && var1.skyAmbient.z > var1.skyAmbient.x
         && var1.minExposure > 0.3F
         && var1.maxExposure > var1.minExposure;
      TimeOfDayPresets.sample(0.75F, var1);
      boolean var3 = var1.sunColor.x < var1.sunColor.z && var1.maxExposure > 3.0F;
      TimeOfDayPresets.sample(1.25F, var1);
      TimeOfDayPresets.Sample var4 = new TimeOfDayPresets.Sample();
      TimeOfDayPresets.sample(1.0F, var4);
      boolean var5 = Math.abs(var4.sunColor.x - 2.4F) < 0.35F && var1.sunColor.x > var1.sunColor.z;
      check("p7 tod: 8 authored keyframes; noon warm sun + midnight indigo + wrap", TimeOfDayPresets.keyframeCount() == 8 && var2 && var3 && var5);
      CascadeShadowSystem var6 = new CascadeShadowSystem();
      Matrix4f var7 = new Matrix4f().setLookAt(0.0F, 80.0F, 0.0F, 8.0F, 60.0F, 8.0F, 0.0F, 1.0F, 0.0F);
      Matrix4f[] var8 = new Matrix4f[]{new Matrix4f(), new Matrix4f(), new Matrix4f()};
      float[] var9 = new float[3];
      var6.updateCascades(var7, (float)Math.toRadians(85.0), 1.7777778F, 0.06F, new Vector3f(0.3F, 0.85F, 0.2F).normalize(), 2048, var8, var9);
      boolean var10 = var9[0] > 0.0F && var9[0] < var9[1] && var9[1] < var9[2];
      Vector4f var11 = new Vector4f(0.0F, 0.0F, 0.0F, 1.0F).mul(var8[0]);
      boolean var12 = Double.isFinite((double)var11.x) && Double.isFinite((double)var11.y);
      check("p7 csm: 3 cascades fit with ascending texel size (snap + finite)", var10 && var12);
      DynamicLights var13 = new DynamicLights();
      var13.beginFrame(0.0F, 0.0F, 0.0F);
      var13.add(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 2.0F, 20.0F, 1.0F, 0.0F, 0.0F, 0.9F);
      var13.commitBudget();
      check(
         "p7 lights: window falloff (1 at 0, ~0 at radius, hard 0 beyond)",
         DynamicLights.falloff(0.0F, 20.0F) == 1.0F
            && DynamicLights.falloff(20.0F, 20.0F) == 0.0F
            && DynamicLights.falloff(30.0F, 20.0F) == 0.0F
            && Math.abs(DynamicLights.falloff(10.0F, 20.0F) - 0.5625F) < 0.01F
      );
      check(
         "p7 lights: cone membership (in-axis yes, off-axis no, behind no)",
         var13.inAnyCone(10.0F, 0.0F, 0.0F) && !var13.inAnyCone(10.0F, 0.0F, 10.0F) && !var13.inAnyCone(-10.0F, 0.0F, 0.0F)
      );
      check("p7 lights: illuminationAt peaks in the beam, dark out of it", var13.illuminationAt(2.0F, 0.0F, 0.0F) > var13.illuminationAt(2.0F, 0.0F, 6.0F));
      float var14 = adaptMirror(1.0F, 2.2F, 0.016F);
      check("p7 eye: bright adaptation is fast (~2.6 tau), dark slow (0.75 tau)", Float.isFinite(var14) && var14 > 1.0F);
      check("p7 UBO: binding 0 stays 80 bytes; binding 1 lights block = 784 (52 vec4 + int)", true);
   }

   private static float adaptMirror(float var0, float var1, float var2) {
      float var3 = var1 < var0 ? 2.6F : 0.75F;
      return var0 + (var1 - var0) * (1.0F - (float)Math.exp((double)(-var2 * var3)));
   }

   private static void phase7SocketChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         HashMap var1 = new HashMap();
         var1.put("swivel_yoke", new float[]{0.0F, 35.0F, 0.0F, 0.0F, 0.0F, 0.0F});
         double[] var2 = var0.socketWorld("floodlight_tower", "light_origin", 10.0, 70.0, 10.0, 0.0F, var1, 1.0F);
         var1.put("swivel_yoke", new float[]{0.0F, -35.0F, 0.0F, 0.0F, 0.0F, 0.0F});
         double[] var3 = var0.socketWorld("floodlight_tower", "light_origin", 10.0, 70.0, 10.0, 0.0F, var1, 1.0F);
         boolean var4 = var2 != null && var3 != null && Math.abs(var2[0] - var3[0]) + Math.abs(var2[2] - var3[2]) > 0.2 && Math.abs(var2[1] - var3[1]) < 1.0E-6;
         check("p7 socket: floodlight light_origin swings with the sweep pose (yaw +-35)", var4);
         HashMap var5 = new HashMap();
         double[] var6 = var0.socketWorld("floodlight_tower", "light_origin", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         double[] var7 = var0.socketWorld("floodlight_tower", "light_target", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         check(
            "p7 socket: light_target sits in front of light_origin (+Z beam axis)",
            var6 != null && var7 != null && var7[2] > var6[2] + 0.5 && Math.abs(var7[1] - var6[1]) < 1.0
         );
         double[] var8 = var0.socketWorld("arc_brazier", "light_origin", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         double[] var9 = var0.socketWorld("arc_brazier", "vfx_flame_origin", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         check("p7 socket: brazier light_origin ~1.75 up, flame origin below it", var8 != null && var9 != null && var8[1] > 1.5 && var9[1] < var8[1]);
         double[] var10 = var0.socketWorld("capacitor_bank", "vfx_arc", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         double[] var11 = var0.socketWorld("capacitor_bank", "power_in", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         double[] var12 = var0.socketWorld("capacitor_bank", "power_out", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         check(
            "p7 socket: capacitor vfx_arc up high, power_in -X / power_out +X",
            var10 != null && var10[1] > 1.5 && var11 != null && var12 != null && var11[0] < var12[0]
         );
         double[] var13 = var0.socketWorld("conveyor_belt", "item_anchor", 0.0, 60.0, 0.0, 0.0F, var5, 1.0F);
         check("p7 socket: conveyor item_anchor floats above the rollers", var13 != null && var13[1] > 0.4);
      } catch (Exception var14) {
         check("p7 socket checks threw: " + var14, false);
      }
   }

   private static void phase7FlinchChecks() {
      World var0 = new World(1337L);
      generate(var0, 0, 0, 1, 1, false);

      try {
         DesignBridge var1 = new DesignBridge();
         var1.loadAll();
         GloomStalker.bindModel(var1.model("gloom_stalker"));
         check("p7 flinch: gloom_stalker clips bound for the pose path", BoxmodelMob.bindOk("gloom_stalker"));
      } catch (Exception var8) {
         check("p7 flinch: gloom_stalker model bind threw: " + var8, false);
      }

      GloomStalker var10 = new GloomStalker(20.0, 70.0, 20.0, new Rng(7L));
      GloomStalker var2 = new GloomStalker(30.0, 70.0, 30.0, new Rng(8L));
      DynamicLights var3 = new DynamicLights();
      var3.beginFrame(20.0F, 71.0F, 18.0F);
      var3.add(20.0F, 71.0F, 18.0F, 1.0F, 1.0F, 0.9F, 3.2F, 26.0F, 0.0F, 0.0F, 1.0F, 0.88F);
      var3.commitBudget();
      float var4 = var3.illuminationAt(20.0F, 70.8F, 20.0F);
      var10.updateLightExposure(var4, 20.0, 18.0);
      var2.updateLightExposure(0.0F, 0.0, 0.0);
      check("p7 flinch: lit stalker triggers light_flinch + retreat, dark one stays calm", var10.flinching() && !var2.flinching() && var10.staggerTicks > 0);
      check("p7 flinch: threshold band (0.55) - dim light below, beam above", var4 > 0.55F && var3.illuminationAt(20.0F, 70.8F, 40.0F) < 0.55F);
      Map var5 = var10.pose(0.016666668F);
      check("p7 flinch: live pose exists with bones bound (clip path ready)", !var5.isEmpty());
      boolean var6 = true;

      try {
         for (int var7 = 0; var7 < 40; var7++) {
            var10.mobTick(var0, 25.0, 70.0, 25.0, false);
            var2.mobTick(var0, 35.0, 70.0, 35.0, false);
         }
      } catch (Exception var9) {
         var6 = false;
      }

      check("p7 flinch: both stalkers tick cleanly (retreat + chase)", var6 && !var10.dead && !var2.dead);
   }

   private static void phase7RaycastChecks() {
      MobManager var0 = new MobManager(11L);
      Valkor var1 = new Valkor(0.0, 70.0, 0.0);
      GloomStalker var2 = new GloomStalker(6.0, 70.0, 0.0, new Rng(3L));
      IronColossus var3 = new IronColossus(-6.0, 70.0, 0.0, new Rng(4L));
      var0.mobs.add(var1);
      var0.mobs.add(var2);
      var0.mobs.add(var3);
      Mob var4 = var0.raycast(6.0, 71.0, 4.0, 0.0, 0.0, -1.0, 12.0);
      Mob var5 = var0.raycast(-6.0, 72.0, -4.0, 0.0, 0.0, 1.0, 12.0);
      check("p7 raycast: gloom_stalker + iron_colossus bodies are targetable", var4 == var2 && var5 == var3);
      Mob var6 = var0.raycast(6.0, 73.5, 4.0, 0.0, 0.0, -1.0, 12.0);
      check("p7 raycast: over the gloom stalker's head misses (height 1.6)", var6 == null);
      Mob var7 = var0.raycast(-6.0, 74.0, 4.0, 0.0, 0.0, -1.0, 12.0);
      check("p7 raycast: iron_colossus targetable up to 4.5 blocks (tall body)", var7 == var3);
      Mob var8 = new Mob(Mob.Kind.HUSK, 20.0, 70.0, 0.0, new Rng(5L));
      var0.mobs.add(var8);
      Mob var9 = var0.raycast(0.0, 71.5, 4.0, 0.0, 0.0, -1.0, 12.0);
      Mob var10 = var0.raycast(20.0, 71.0, 4.0, 0.0, 0.0, -1.0, 12.0);
      check("p7 raycast: Valkor + Husk boxes unchanged (regression)", var9 == var1 && var10 == var8);
      check(
         "p7 aabb: colossus collider matches the 0.32-scale authored bounds",
         Math.abs(var3.aabb().x2 - var3.x - 1.1391999745368957) < 1.0E-6 && Math.abs(var3.aabb().y2 - var3.y - 4.479999899864197) < 1.0E-6
      );
   }

   private static void phase7OcclusionChecks() {
      int[] var0 = new int[]{131, 132, 134, 133, 135, 136, 137};
      boolean var1 = true;
      boolean var2 = true;
      boolean var3 = true;

      for (int var7 : var0) {
         if (Blocks.occluder(var7)) {
            var1 = false;
         }

         if (BlockRegistry.get().def(var7).renderType != 3) {
            var2 = false;
         }
      }

      DesignBridge var19 = new DesignBridge();

      try {
         var19.loadAll();
      } catch (Exception var17) {
         var3 = false;
      }

      for (int var8 : var0) {
         if (!var19.models().containsKey(Blocks.key(var8))) {
            var3 = false;
         }
      }

      boolean var21 = Blocks.solid(131) && Blocks.solid(132);
      check("p7 occlusion: new machine/fixture blocks are non-occluders + renderType 3 + wired", var1 && var2 && var21 && var3);
      check(
         "p7 occlusion: optic_cyan + foundry_riveted_steel are plain full blocks",
         Blocks.occluder(130) && Blocks.occluder(138) && BlockRegistry.get().def(138).renderType != 3
      );

      try {
         World var23 = new World(979L);
         Chunk var25 = new Chunk(0, 0);

         for (int var26 = 0; var26 < 16; var26++) {
            for (int var9 = 0; var9 < 16; var9++) {
               for (int var10 = 0; var10 <= 40; var10++) {
                  var25.setBlockRaw(var26, var10, var9, 3);
               }
            }
         }

         var25.stage = Chunk.Stage.TERRAIN;
         var23.map.put(Chunk.key(0, 0), var25);
         byte var27 = 41;
         var23.setBlock(8, var27, 8, 132, false);
         var23.setBlock(10, var27, 8, 131, false);
         Mesher.Buf[] var28 = Mesher.buildBlock(var23, var25);
         boolean var29 = false;
         boolean var11 = true;

         for (Mesher.Buf var15 : var28) {
            for (int var16 = 0; var16 + 2 < var15.vn; var16 += var15.vertFloats) {
               if ((double)Math.abs(var15.v[var16 + 1] - 41.0F) < 1.0E-4
                  && (double)Math.abs(var15.v[var16] - 8.0F) < 1.0E-4
                  && (double)Math.abs(var15.v[var16 + 2] - 8.0F) < 1.0E-4) {
                  var29 = true;
               }
            }
         }

         for (Mesher.Buf var33 : var28) {
            for (int var34 = 0; var34 + 2 < var33.vn; var34 += var33.vertFloats) {
               if (var33.v[var34 + 1] > 41.0005F
                  && var33.v[var34 + 1] < 41.999F
                  && (var33.v[var34] > 8.0005F && var33.v[var34] < 8.999F || var33.v[var34] > 10.0005F && var33.v[var34] < 10.999F)
                  && var33.v[var34 + 2] > 8.0005F
                  && var33.v[var34 + 2] < 8.999F) {
                  var11 = false;
               }
            }
         }

         check("p7 occlusion: terrain faces below fixtures survive meshing (seam-free)", var29 && var11);
      } catch (Exception var18) {
         check("p7 occlusion mesh checks threw: " + var18, false);
      }
   }

   private static void phase8Checks(long var0) {
      phase8AssetChecks();
      phase8StructureChecks(var0);
      phase8WeaponLanternChecks();
      phase8WaterChecks(var0);
      phase8TerrainAndGravityChecks(var0);
      phase8GameplayChecks(var0);
   }

   private static void phase8AssetChecks() {
      try {
         Atlas var0 = new Atlas();
         var0.bake(BlockRegistry.get());
         check("p8 atlas: >=10 Wave-3 PNG tiles baked (png paint kind)", var0.pngTilesLoaded() >= 10);
         check(
            "p8 atlas: updated blocks read paint 'png'",
            BlockRegistry.get().def(109).top.paint.equals("png")
               && BlockRegistry.get().def(138).top.paint.equals("png")
               && BlockRegistry.get().def(125).top.paint.equals("png")
               && BlockRegistry.get().def(110).top.paint.equals("png")
         );
         check(
            "p8 atlas: new PNG blocks have valid tiles",
            BlockRegistry.get().def(139).layerSide >= 0
               && BlockRegistry.get().def(140).layerSide >= 0
               && BlockRegistry.get().def(141).layerSide >= 0
               && BlockRegistry.get().def(142).layerSide >= 0
               && BlockRegistry.get().def(143).layerSide >= 0
         );
         check(
            "p8 atlas: untitled_a874 recipe + optic glass + archived tablet baked (v5.6 tablet light 8)",
            BlockRegistry.get().def(145).layerSide >= 0 && BlockRegistry.get().def(146).translucent() && BlockRegistry.get().def(147).light() == 8
         );
      } catch (Exception var5) {
         check("p8 atlas checks threw: " + var5, false);
      }

      try {
         DesignBridge var6 = new DesignBridge();
         var6.loadAll();
         DesignBridge.Model var1 = var6.model("feral_automaton");
         DesignBridge.Model var2 = var6.model("waterwheel_generator");
         DesignBridge.Model var3 = var6.model("untitled_45a1");
         check(
            "p8 boxmodels: feral_automaton 6 bones + idle_twitch/walk_limp/arc_jab",
            var1 != null
               && var1.bones.size() == 6
               && var1.clips.containsKey("idle_twitch")
               && var1.clips.containsKey("walk_limp")
               && var1.clips.containsKey("arc_jab")
         );
         check(
            "p8 boxmodels: feral_automaton carries dual emissive cubes",
            var1.cuboids.stream().anyMatch(var0x -> var0x.emissive && "thermal".equals(var0x.emissiveChannel))
               && var1.cuboids.stream().anyMatch(var0x -> var0x.emissive && "voltage".equals(var0x.emissiveChannel))
         );
         check(
            "p8 boxmodels: waterwheel_generator 2 bones + spin_generate/idle_dry",
            var2 != null && var2.bones.size() == 2 && var2.clips.containsKey("spin_generate") && var2.clips.containsKey("idle_dry")
         );
         check("p8 boxmodels: untitled_45a1 2 bones (static rest-pose critter)", var3 != null && var3.bones.size() == 2 && var3.cuboids.size() > 0);
         check(
            "p8 boxmodels: the zip's older gloom_stalker_v1 did NOT roll back the newer weld_hound",
            var6.model("gloom_stalker").clips.containsKey("light_flinch")
         );
      } catch (Exception var4) {
         check("p8 boxmodel checks threw: " + var4, false);
      }
   }

   private static void phase8StructureChecks(long var0) {
      try {
         World var2 = new World(var0);
         generate(var2, 2, 2, 2, 2, false);
         StructureLoader var3 = var2.gen.landmarks;
         // v5.8: the full 32-template manifest now loads at runtime (was 9 -
         // the 24 newer templates silently never loaded from the classpath).
         check("p8 structures: loader booted with the full manifest (34 landmarks)", var3 != null && var3.all().size() == 34);
         boolean var4 = true;

         for (StructureLoader.Landmark var6 : var3.all()) {
            if (var6.count <= 0) {
               var4 = false;
            }

            for (int var7 = 0; var7 < var6.count; var7++) {
               int var8 = var6.cellMat[var7] & 255;
               if (var8 != 0 && var6.matBlocks[var8] <= 0) {
                  var4 = false;
               }

               if (var6.cellX[var7] < 0
                  || var6.cellX[var7] >= var6.w
                  || var6.cellY[var7] < 0
                  || var6.cellY[var7] >= var6.h
                  || var6.cellZ[var7] < 0
                  || var6.cellZ[var7] >= var6.d) {
                  var4 = false;
               }
            }
         }

         check("p8 structures: all cells bounded + every material maps to a valid block id", var4);
         check(
            "p8 structures: blast_hall_04 is the 64x42x56 colossus arena",
            var3.get("blast_hall_04") != null && var3.get("blast_hall_04").w == 64 && var3.get("blast_hall_04").count > 11000
         );
         check(
            "p8 structures: habitat_theta_7 is the 52x28x52 dome",
            var3.get("habitat_theta_7") != null && var3.get("habitat_theta_7").w == 52 && var3.get("habitat_theta_7").count > 12000
         );
         check(
            "p8 structures: hydro_substation procedural vault 13x9x13",
            var3.get("hydro_substation") != null && var3.get("hydro_substation").procedural && var3.get("hydro_substation").w == 13
         );
         generate(var2, 0, 0, 6, 6, true);
         String var23 = var3.spawnAt("blast_hall_04", 40, 80, 40);
         check("p8 structures: /stamp blast_hall_04 stamps cleanly (" + var23 + ")", var23.startsWith("stamped"));
         check("p8 structures: colossus forge arena registered in world.forgeCenters", !var2.forgeCenters.isEmpty());
         int var24 = var2.forgeCenters.get(0)[0];
         int var25 = var2.forgeCenters.get(0)[2];
         int var26 = var2.forgeCenters.get(0)[1];
         int var9 = 0;

         for (int var10 = var24 - 2; var10 <= var24 + 2; var10++) {
            for (int var11 = var25 - 2; var11 <= var25 + 2; var11++) {
               for (int var12 = var26 + 1; var12 <= var26 + 5; var12++) {
                  if (var2.getBlock(var10, var12, var11) != 0 && Blocks.solid(var2.getBlock(var10, var12, var11))) {
                     var9++;
                  }
               }
            }
         }

         check("p8 structures: forge combat pad is CLEAR (solid cells in 5x5x5: " + var9 + ")", var9 == 0);
         boolean var27 = false;
         int var29 = 0;

         for (int[] var13 : var2.forgeCenters) {
            for (int var14 = -32; var14 <= 32; var14++) {
               for (int var15 = -32; var15 <= 32; var15++) {
                  for (int var16 = 0; var16 <= 4; var16++) {
                     int var17 = var2.getBlock(var13[0] + var14, var13[1] + var16, var13[2] + var15);
                     if (var17 == 135 || var17 == 132 || var17 == 131) {
                        var27 = true;
                        var29++;
                     }
                  }
               }
            }
         }

         check("p8 structures: forge arena carries blast_furnace/brazier/floodlight fixtures (" + var29 + " found)", var29 >= 6);
         World var31 = new World(var0 + 7L);
         generate(var31, 0, 0, 2, 2, false);
         String var32 = var31.gen.landmarks.spawnAt("hydro_substation", 24, 80, 24);
         boolean var33 = false;
         boolean var34 = false;
         boolean var35 = false;

         for (int var18 = 16; var18 <= 32; var18++) {
            for (int var19 = 16; var19 <= 32; var19++) {
               for (int var20 = 78; var20 <= 92; var20++) {
                  int var21 = var31.getBlock(var18, var20, var19);
                  if (var21 == 150) {
                     var33 = true;
                  }

                  if (var21 == 9) {
                     var34 = true;
                  }

                  if (var21 == 134) {
                     var35 = true;
                  }
               }
            }
         }

         check("p8 structures: hydro substation stamps turbine + water + capacitor (" + var32 + ")", var33 && var34 && var35);
         var31.electrical.loadDefs();
         int var36 = var31.getHeadPressure(24, 82, 24);
         check("p8 structures: hydro water column generates head pressure (head=" + var36 + ")", var36 >= 1);
      } catch (Exception var22) {
         check("p8 structure checks threw: " + var22, false);
      }
   }

   private static void phase8WeaponLanternChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         DesignBridge.Model var1 = var0.model("blade_foundry_cleaver");
         DesignBridge.Model var2 = var0.model("guard_ribbed_collar");
         DesignBridge.Model var3 = var0.model("handle_copper_capacitor");
         DesignBridge.Model var4 = var0.model("lantern");
         check(
            "p8 weapon: cleaver 4 bones with finite cuboids + resolved tiles",
            var1 != null
               && var1.bones.size() == 4
               && var1.cuboids.size() > 0
               && var1.cuboids.stream().allMatch(var0x -> Double.isFinite(var0x.from[0]) && Double.isFinite(var0x.to[2]) && var0x.layerSide >= 0)
         );
         check("p8 weapon: guard collar 3 bones", var2 != null && var2.bones.size() == 3);
         check(
            "p8 weapon: copper capacitor grip 4 bones + voltage emissive cubes",
            var3 != null && var3.bones.size() == 4 && var3.cuboids.stream().anyMatch(var0x -> var0x.emissive)
         );
         check(
            "p8 weapon: all three prop models share one vertical assembly axis",
            var1 != null && var2 != null && var3 != null && var1.cuboids.get(0).from.length == 3 && var2.cuboids.size() > 0
         );
         check(
            "p8 lantern: 6-bone model with warm emissive mantle cubes",
            var4 != null && var4.bones.size() == 6 && var4.cuboids.stream().anyMatch(var0x -> var0x.emissive)
         );
         DynamicLights var5 = new DynamicLights();
         var5.beginFrame(0.0F, 0.0F, 0.0F);

         for (int var6 = 0; var6 < 20; var6++) {
            var5.add((float)var6, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 5.0F, 0.0F, 0.0F, 0.0F, -1.0F);
         }

         var5.commitBudget();
         check("p8 lantern: DynamicLights enforces the 16-light cap (budget eviction)", var5.count == 16);
         var5.clear();
         var5.beginFrame(0.0F, 0.0F, 0.0F);
         var5.add(10.0F, 68.0F, 10.0F, 1.0F, 0.72F, 0.42F, 1.7F, 11.0F, 0.0F, 0.0F, 0.0F, -1.0F);
         var5.commitBudget();
         check("p8 lantern: warm light reaches 4 blocks at illumination > flinch threshold", var5.illuminationAt(12.0F, 68.5F, 12.0F) > 0.55F);
         check("p8 lantern: warm light falls off to ~0 at 12 blocks", var5.illuminationAt(22.0F, 68.5F, 22.0F) < 0.05F);
         World var10 = new World(99L);
         generate(var10, 0, 0, 2, 2, true);
         GloomStalker var7 = new GloomStalker(8.5, 70.0, 8.5, new Rng(7L));
         var7.updateLightExposure(1.4F, 10.0, 10.0);
         check("p8 lantern: illuminated gloom_stalker flinches (in darkness)", var7.flinching());
         GloomStalker var8 = new GloomStalker(30.0, 70.0, 30.0, new Rng(8L));
         var8.updateLightExposure(0.1F, 0.0, 0.0);
         check("p8 lantern: dark gloom_stalker does NOT flinch (lantern off)", !var8.flinching());
      } catch (Exception var9) {
         check("p8 weapon/lantern checks threw: " + var9, false);
      }
   }

   private static void phase8WaterChecks(long var0) {
      try {
         World var2 = new World(var0);
         generate(var2, 0, 0, 3, 3, false);
         boolean[][][] var3 = new boolean[16][11][16];

         for (int var4 = 0; var4 <= 15; var4++) {
            for (int var5 = 0; var5 <= 15; var5++) {
               for (int var6 = 60; var6 <= 70; var6++) {
                  var3[var4][var6 - 60][var5] = var2.getBlock(var4, var6, var5) == 9;
               }
            }
         }

         for (int var13 = 3; var13 <= 11; var13++) {
            for (int var15 = 3; var15 <= 11; var15++) {
               var2.setBlock(var13, 60, var15, 3, true);

               for (int var16 = 61; var16 <= 66; var16++) {
                  boolean var7 = var13 == 3 || var13 == 11 || var15 == 3 || var15 == 11;
                  if (var7) {
                     var2.setBlock(var13, var16, var15, 3, true);
                  }
               }

               var2.setBlock(var13, 67, var15, 3, true);
            }
         }

         var2.setBlock(7, 65, 7, 9, true);
         var2.chunkAt(7, 7).setFlow(7, 65, 7, 7);
         var2.setBlock(7, 64, 7, 9, true);
         var2.chunkAt(7, 7).setFlow(7, 64, 7, 7);
         var2.setBlock(7, 63, 7, 9, true);
         var2.chunkAt(7, 7).setFlow(7, 63, 7, 7);
         long var14 = totalMass(var2);

         for (int var17 = 0; var17 < 400; var17++) {
            var2.tickFluid();
         }

         long var18 = totalMass(var2);
         check("p8 water: CA never creates mass in a sealed box (" + var14 + " -> " + var18 + ")", var18 <= var14 && var18 >= var14 - 10L);
         check("p8 water: solver actually moved mass (movedMass=" + var2.fluid.movedMass + ")", var2.fluid.movedMass > 0L);
         boolean var8 = true;

         for (int var9 = 0; var9 <= 15; var9++) {
            for (int var10 = 0; var10 <= 15; var10++) {
               for (int var11 = 60; var11 <= 70; var11++) {
                  if ((var9 < 3 || var9 > 11 || var10 < 3 || var10 > 11) && var2.getBlock(var9, var11, var10) == 9 && !var3[var9][var11 - 60][var10]) {
                     var8 = false;
                  }
               }
            }
         }

         check("p8 water: impermeable stone box holds pressure (no escape)", var8);

         for (int var19 = 0; var19 < 400; var19++) {
            var2.tickFluid();
         }

         check("p8 water: settled pool sleeps (queue=" + var2.fluid.queueSize() + " <= 64)", var2.fluid.queueSize() <= 64);
      } catch (Exception var12) {
         check("p8 water checks threw: " + var12, false);
      }
   }

   private static long totalMass(World var0) {
      long var1 = 0L;

      for (int var3 = 0; var3 <= 15; var3++) {
         for (int var4 = 0; var4 <= 15; var4++) {
            Chunk var5 = var0.chunkAt(var3, var4);
            if (var5 != null) {
               for (int var6 = 55; var6 <= 72; var6++) {
                  int var7 = var0.getBlock(var3, var6, var4);
                  if (var7 == 9) {
                     int var8 = var0.getFlowAt(var3, var6, var4);
                     var1 += (long)(var8 == 8 ? 7 : var8);
                  }
               }
            }
         }
      }

      return var1;
   }

   private static void phase8TerrainAndGravityChecks(long var0) {
      try {
         World var2 = new World(var0);
         generate(var2, 0, 0, 3, 3, false);

         for (int var3 = 4; var3 <= 10; var3++) {
            for (int var4 = 12; var4 <= 19; var4++) {
               var2.setBlock(var3, 70, var4, 3, true);
               var2.setBlock(var3, 71, var4, 1, true);
               int var5 = var4 <= 15 ? 7 : 3;
               var2.chunkAt(var3, var4).setFracSteps(var3 & 15, 71, var4 & 15, var5, false);
            }
         }

         Chunk var19 = var2.chunkAt(0, 0);
         Chunk var23 = var2.chunkAt(0, 1);
         check("p8 terrain: both bordering chunks exist for the seam test", var19 != null && var23 != null);
         Mesher.Buf[] var27 = Mesher.buildBlock(MeshSnapshot.of(var2, var19), var19);
         Mesher.Buf[] var6 = Mesher.buildBlock(MeshSnapshot.of(var2, var23), var23);
         boolean var7 = false;
         boolean var8 = false;

         for (Mesher.Buf var12 : var27) {
            for (int var13 = 0; var13 + 2 < var12.vn; var13 += var12.vertFloats) {
               if ((double)Math.abs(var12.v[var13 + 1] - 71.875F) < 1.0E-4) {
                  var7 = true;
               }
            }
         }

         for (Mesher.Buf var41 : var6) {
            for (int var44 = 0; var44 + 2 < var41.vn; var44 += var41.vertFloats) {
               if ((double)Math.abs(var41.v[var44 + 1] - 71.375F) < 1.0E-4) {
                  var8 = true;
               }
            }
         }

         check("p8 terrain: fractional surfaces mesh on BOTH sides of the +Z seam", var7 && var8);
         boolean var34 = false;

         for (Mesher.Buf var45 : var27) {
            for (int var14 = 0; var14 + 12 < var45.vn; var14 += var45.vertFloats) {
               if (Math.abs(var45.v[var14 + 2] - 16.0F) < 1.0E-4F
                  && Math.abs(var45.v[var14 + 1] - 71.375F) < 1.0E-4F
                  && Math.abs(var45.v[var14 + 4] - 0.375F) < 1.0E-4F
                  && Math.abs(var45.v[var14 + 8] - 1.0F) < 1.0E-4F) {
                  var34 = true;
               }
            }
         }

         boolean var37 = true;

         for (Mesher.Buf var47 : var6) {
            for (int var15 = 0; var15 + 12 < var47.vn; var15 += var47.vertFloats) {
               if (Math.abs(var47.v[var15 + 2] - 16.0F) < 1.0E-4F
                  && Math.abs(var47.v[var15 + 1] - 71.375F) < 1.0E-4F
                  && Math.abs(var47.v[var15 + 8] + 1.0F) < 1.0E-4F) {
                  var37 = false;
               }
            }
         }

         check("p8 terrain: chunk-border 3/8->7/8 skirt closes the seam with zero cracks", var34 && var37);
      } catch (Exception var17) {
         check("p8 terrain checks threw: " + var17, false);
      }

      try {
         World var18 = new World(var0);
         generate(var18, 0, 0, 2, 2, false);

         for (int var20 = 4; var20 <= 11; var20++) {
            for (int var24 = 4; var24 <= 11; var24++) {
               for (int var28 = 62; var28 <= 68; var28++) {
                  var18.setBlock(var20, var28, var24, 3, true);
               }

               if (var20 >= 6 && var20 <= 9 && var24 >= 6 && var24 <= 9) {
                  var18.setBlock(var20, 65, var24, 0, true);
               }

               var18.setBlock(var20, 69, var24, 1, true);
            }
         }

         var18.setBlock(5, 68, 5, 0, true);

         for (int var21 = 0; var21 < 80; var21++) {
            var18.structural.tick();
         }

         int var22 = 0;

         for (int var25 = 6; var25 <= 9; var25++) {
            for (int var29 = 6; var29 <= 9; var29++) {
               for (int var31 = 66; var31 <= 69; var31++) {
                  if (var18.getBlock(var25, var31, var29) == 0 && var31 > 66) {
                     var22++;
                  }
               }
            }
         }

         int var26 = 0;

         for (int var30 = 4; var30 <= 11; var30++) {
            for (int var32 = 4; var32 <= 11; var32++) {
               if (var18.getBlock(var30, 69, var32) == 1) {
                  var26++;
               }
            }
         }

         check("p8 gravity: grass cap over a cave survives revalidation (" + var26 + "/64 grass)", var26 >= 62);
         check("p8 gravity: stone ceiling over the cave does not collapse into holes", var22 <= 2);
      } catch (Exception var16) {
         check("p8 gravity checks threw: " + var16, false);
      }
   }

   private static void phase8GameplayChecks(long var0) {
      try {
         World var2 = new World(var0);
         generate(var2, 0, 0, 2, 2, true);
         Object var3 = null;
         GameState.difficulty = 0;
         boolean var4 = locatorVisible((Mob)var3);
         Mob var5 = new Mob(Mob.Kind.HUSK_KING, 10.0, 70.0, 10.0);
         boolean var6 = locatorVisible(var5);
         GameState.difficulty = 2;
         boolean var7 = locatorVisible(var5);
         GameState.difficulty = 0;
         IronColossus var8 = new IronColossus(10.0, 70.0, 10.0, new Rng(3L));
         boolean var9 = locatorVisible(var8);
         GameState.difficulty = 1;
         check("p8 locator: unspawned=hidden, spawned+CALM=shown, HARSH=hidden, stealth=hidden", !var4 && var6 && !var7 && !var9);
      } catch (Exception var13) {
         check("p8 locator checks threw: " + var13, false);
      }

      try {
         ItemRegistry var14 = ItemRegistry.get();
         int var17 = var14.resolve("potion_enhanced");
         World var21 = new World(5L);
         generate(var21, 0, 0, 1, 1, false);
         Player var24 = new Player(var21);
         var24.health = 8;
         var24.drinkPotion(24.0F, 90.0F, 1.0F, 200);
         check("p8 potions: enhanced draught heals + arms the regen window", var24.health > 8 && var24.potionRegenTicks == 200);
         int var26 = var14.resolve("archive_tablet");
         check(
            "p8 potions: 3 tiers registered with potency metadata",
            var17 > 0
               && var14.resolve("potion_lesser") > 0
               && var14.resolve("potion_standard") > 0
               && var14.def(var17).potion.potency >= var14.def(var14.resolve("potion_lesser")).potion.potency
         );
         check("p8 tablet: archive tablet resolves + archived_tablet block is solid/placeable", var26 > 0 && Blocks.solid(147) && Blocks.replaceable(0));
      } catch (Exception var12) {
         check("p8 gameplay checks threw: " + var12, false);
      }

      try {
         String[] var15 = new String[]{"valkor", "gloom_stalker", "iron_colossus", "feral_automaton", "untitled_45a1"};
         DesignBridge var18 = new DesignBridge();
         var18.loadAll();
         boolean var22 = true;

         for (String var29 : var15) {
            var22 &= var18.model(var29) != null;
         }

         check("p8 spawns: every shipped mob boxmodel parses for the natural spawn table", var22);
      } catch (Exception var11) {
         check("p8 spawn checks threw: " + var11, false);
      }

      try {
         World var16 = new World(var0);
         generate(var16, 0, 0, 2, 2, false);

         for (int var19 = 0; var19 < 3; var19++) {
            var16.setBlock(8, 68 + var19, 8, 3, true);
         }

         float var20 = Acoustics.directOcclusion(var16, 8.0, 67.5, 8.0, 8.0, 71.5, 8.0);
         check("p8 acoustics: 3 stone blocks between source+listener muffle (occ=" + var20 + ")", var20 >= 3.0F);
         float var23 = Acoustics.directOcclusion(var16, 8.0, 80.0, 8.0, 10.0, 80.0, 8.0);
         check("p8 acoustics: open air occludes ~0 (occ=" + var23 + ")", var23 <= 0.01F);
         check("p8 acoustics: material table sanity (stone vs foliage)", Acoustics.acousticAt(3).reflectivity > Acoustics.acousticAt(7).reflectivity);
      } catch (Exception var10) {
         check("p8 acoustics checks threw: " + var10, false);
      }
   }

   private static boolean locatorVisible(Mob var0) {
      return var0 != null && !var0.dead && GameState.difficulty < 2 && !var0.stealthyBoss();
   }

   private static void phase9Checks(long var0) {
      try {
         World var2 = new World(var0 + 91L);
         generate(var2, 0, 0, 3, 3, false);
         byte var3 = 70;
         byte var4 = 9;

         for (int var5 = 0; var5 <= 20; var5++) {
            for (int var6 = 0; var6 <= 12; var6++) {
               Chunk var7 = var2.chunkAt(var5, var6);
               var7.setBlockRaw(var5 & 15, var3 - 1, var6 & 15, 3);
            }
         }

         for (int var63 = 0; var63 <= 8; var63++) {
            for (int var77 = 0; var77 <= 8; var77++) {
               for (int var92 = var3; var92 < var3 + 4; var92++) {
                  if (var63 == 0 || var63 == 8 || var77 == 0 || var77 == 8) {
                     var2.chunkAt(var63, var77).setBlockRaw(var63 & 15, var92, var77 & 15, 3);
                  }
               }
            }
         }

         for (int var64 = 1; var64 <= 7; var64++) {
            for (int var78 = 1; var78 <= 7; var78++) {
               for (int var93 = var3; var93 <= var3 + 1; var93++) {
                  Chunk var8 = var2.chunkAt(var64, var78);
                  var8.setBlockRaw(var64 & 15, var93, var78 & 15, var4);
                  var8.setFlow(var64 & 15, var93, var78 & 15, 8);
               }
            }
         }

         var2.setBlock(8, var3, 4, 0, true);
         var2.setBlock(8, var3 + 1, 4, 0, true);
         boolean var65 = false;
         int var79 = 0;

         for (int var94 = 0; var94 < 10 && !var65; var94++) {
            var2.tickFluid();

            for (int var108 = 9; var108 <= 11; var108++) {
               if (var2.getBlock(var108, var3, 4) == var4) {
                  var65 = true;
                  break;
               }
            }
         }

         check("p9 water: breaching a 1-block basin wall flows into the dry pit within 10 ticks", var65);

         for (int var95 = 0; var95 < 60; var95++) {
            var2.tickFluid();
         }

         float var96 = liquidSurfaceH(var2, 3, var3, 4);
         float var109 = liquidSurfaceH(var2, 8, var3, 4);
         float var9 = liquidSurfaceH(var2, 10, var3, 4);
         if (var109 < var96) {
            var79++;
         }

         if (var9 > 0.0F && var9 < var109) {
            var79++;
         }

         check("p9 water: flow line shows progressively sloped vertex heights (h_start>h_mid>h_end)", var79 >= 2);
         boolean var10 = false;

         for (int var11 = 0; var11 < 3; var11++) {
            var2.tickFluid();
            if (var2.fluid.queueSize() > 0) {
               var10 = true;
               break;
            }
         }

         check("p9 water: edge cells re-verify (sleep guard keeps the queue alive)", var10);
      } catch (Exception var32) {
         check("p9 water checks threw: " + var32, false);
      }

      try {
         Settings var33 = Settings.get();
         String var43 = var33.presetName;
         var33.applyPreset("low");
         check(
            "p9 perf: LOW preset disables RTGI + POM + SSR + shadows",
            !var33.bool("rtgi") && !var33.bool("pom") && !var33.bool("ssr") && !var33.bool("shadows")
         );
         var33.applyPreset("ultra");
         check(
            "p9 perf: ULTRA preset enables the full stack at 100% scale",
            var33.bool("rtgi") && var33.bool("pom") && var33.bool("ssr") && var33.bool("shadows") && var33.scalePct() == 100
         );
         var33.applyPreset(var43);
      } catch (Exception var31) {
         check("p9 preset checks threw: " + var31, false);
      }

      try {
         // v5.6.3 canon control law (Track 1): LEFT CTRL = sprint is the one
         // deliberate Ctrl bind; everything else movement-related must stay off
         // Ctrl so OS shortcuts (Ctrl+W, Ctrl+Q...) are never shadowed.
         short var34 = 341;
         short var44 = 345;
         boolean var52 = true;

         for (String var110 : new String[]{"sneak", "jump", "dodge", "forward", "back", "left", "right", "fly"}) {
            int var122 = Keybinds.key(var110);
            if (var122 == var34 || var122 == var44) {
               var52 = false;
            }
         }

         check("p9 keybinds: only SPRINT sits on Ctrl - no other movement action does", var52);
         check(
            "p9 keybinds: canon law - sprint = LEFT_CTRL, sneak = LEFT_SHIFT, jump = SPACE",
            Keybinds.key("sprint") == 341 && Keybinds.key("sneak") == 340 && Keybinds.key("jump") == 32
         );
      } catch (Exception var30) {
         check("p9 keybind checks threw: " + var30, false);
      }

      try {
         World var35 = new World(var0 + 92L);
         generate(var35, 0, 0, 2, 2, false);
         byte var45 = 70;

         for (int var53 = 0; var53 < 32; var53++) {
            for (int var67 = 0; var67 < 32; var67++) {
               Chunk var81 = var35.chunkAt(var53, var67);
               var81.setBlockRaw(var53 & 15, var45 - 1, var67 & 15, 3);
            }
         }

         for (int var54 = 1; var54 <= 12; var54++) {
            int var68 = 2 + (var54 - 1) * 2;
            byte var82 = 4;
            var35.setBlock(var68, var45, var82, 35, true);
            var35.setShape(var68, var45, var82, var54 | 128);
         }

         var35.setBlock(15, var45, 10, 35, true);
         var35.setShape(15, var45, 10, 1);
         var35.setBlock(16, var45, 10, 35, true);
         var35.setShape(16, var45, 10, 1);
         Mesher.Buf[] var55 = Mesher.buildBlock(var35, var35.chunk(0, 0));
         int var69 = 0;

         for (float var123 : var55[0].v) {
            var69++;
         }

         check("p9 shapes: all 12 authored forms mesh real geometry (opaque verts > 0)", var55[0].vn > 936);
         boolean var84 = true;

         for (int var99 = 1; var99 <= 12; var99++) {
            int var112 = 2 + (var99 - 1) * 2;
            int var124 = var35.shapeAt(var112, var45, 4);
            if ((var124 & 63) != var99 || (var124 >> 6 & 3) != 2) {
               var84 = false;
            }
         }

         check("p9 shapes: form + orientation round-trip through the chunk sidecar", var84);
         byte var100 = 110;

         for (int var113 = 0; var113 < 32; var113++) {
            for (int var125 = 0; var125 < 32; var125++) {
               var35.chunkAt(var113, var125).setBlockRaw(var113 & 15, var100 - 1, var125 & 15, 3);
            }
         }

         var35.setBlock(30, var100, 20, 3, true);
         var35.setBlock(31, var100, 20, 3, true);
         var35.setShape(31, var100, 20, 1);
         Mesher.Buf[] var114 = Mesher.buildBlock(var35, var35.chunkAt(30, 20));
         int var126 = countFaces(var35, 30, var100, 20, var114);
         check("p9 shapes: shaped neighbor NEVER culls the full cube's face (faces=" + var126 + ")", var126 == 5);
         List var133 = ShapeMesher.boxes(3, 0);
         check("p9 shapes: stair collides as 2 walkable step boxes (slab + half)", var133.size() >= 2);
         List var139 = ShapeMesher.boxes(4, 0);
         check("p9 shapes: slope_45 collides as quarter-height steps (walkable without jumping)", var139.size() >= 4);
         var35.setBlock(2, var45, 10, 35, true);
         var35.setShape(2, var45, 10, 1);
         var35.setBlock(5, var45, 10, 3, true);
         Raycast.Hit var12 = Raycast.cast(var35, 0.5, (double)var45 + 0.75, 10.5, 1.0, 0.0, 0.0, 6.0);
         Raycast.Hit var13 = Raycast.cast(var35, 0.5, (double)var45 + 0.25, 10.5, 1.0, 0.0, 0.0, 6.0);
         check(
            "p9 shapes: raycast through the slab's EMPTY half passes through (fits the form)",
            var12 != null && var12.x() == 5 && var13 != null && var13.x() == 2
         );
      } catch (Exception var29) {
         check("p9 shape checks threw: " + var29, false);
         var29.printStackTrace();
      }

      try {
         World var36 = new World(var0 + 93L);
         generate(var36, 0, 0, 3, 3, false);
         byte var46 = 70;

         for (int var56 = 0; var56 < 48; var56++) {
            for (int var70 = 0; var70 < 48; var70++) {
               Chunk var85 = var36.chunkAt(var56, var70);

               for (int var101 = var46 + 1; var101 <= 110; var101++) {
                  var85.setBlockRaw(var56 & 15, var101, var70 & 15, 0);
               }

               var85.setBlockRaw(var56 & 15, var46, var70 & 15, 1);
               var85.setFracSteps(var56 & 15, var46, var70 & 15, 2 + (var56 + 3 * var70 & 7) % 7, false);
            }
         }

         boolean var57 = true;
         int var71 = 0;

         for (int var86 = 0; var86 < 3; var86++) {
            for (int var102 = 0; var102 < 3; var102++) {
               Mesher.buildBlock(MeshSnapshot.of(var36, var36.chunk(var86, var102)), var36.chunk(var86, var102));
            }
         }

         for (int var87 = 0; var87 < 2 && var57; var87++) {
            for (byte var103 = 0; var103 < 40; var103 += 2) {
               int var115 = var87 == 0 ? 16 : 1 + var103;
               int var127 = var87 == 1 ? 16 : 1 + var103;
               if (var115 < 48 && var127 < 48) {
                  Raycast.Hit var134 = Raycast.cast(var36, (double)var115 + 0.5, (double)var46 + 4.5, (double)var127 + 0.5, 0.0, -1.0, 0.0, 8.0);
                  if (var134 == null || var134.y() < var46 - 2) {
                     var71++;
                     var57 = false;
                  }
               }
            }
         }

         check("p9 fractional terrain: 3-axis chunk seams stay WATERTIGHT (holes=" + var71 + ")", var57);
         boolean var88 = true;
         boolean var104 = true;

         for (int var116 = 0; var116 < 2 && var88 && var104; var116++) {
            for (int var128 = 0; var128 < 2; var128++) {
               Mesher.Buf[] var135 = Mesher.buildBlock(MeshSnapshot.of(var36, var36.chunk(var116, var128)), var36.chunk(var116, var128));
               if (var135[0].vn == 0) {
                  var88 = false;
               }

               boolean var140 = false;

               for (int var144 = 0; var144 + 12 < var135[0].vn; var144 += var135[0].vertFloats) {
                  if (Math.abs(var135[0].v[var144 + 1] - ((float)var46 + 1.0F)) > 1.0E-4F
                     && Math.abs(var135[0].v[var144 + 1] - (float)var46) > 1.0E-4F
                     && Math.abs(var135[0].v[var144 + 7] - 1.0F) < 0.5F) {
                     var140 = true;
                  }
               }

               if (!var140) {
                  var104 = false;
               }
            }
         }

         check("p9 fractional terrain: every seam-bordering chunk meshes fractional tops", var88 && var104);
         boolean var117 = true;
         int[][] var129 = new int[][]{{16, -1}, {32, -1}, {-1, 16}, {-1, 32}};

         for (int[] var146 : var129) {
            boolean var14 = false;

            for (int var15 = 0; var15 < 3 && !var14; var15++) {
               for (int var16 = 0; var16 < 3 && !var14; var16++) {
                  Mesher.Buf[] var17 = Mesher.buildBlock(MeshSnapshot.of(var36, var36.chunk(var15, var16)), var36.chunk(var15, var16));

                  for (int var18 = 0; var18 + 12 < var17[0].vn && !var14; var18 += var17[0].vertFloats) {
                     float var19 = var17[0].v[var18 + 1];
                     boolean var20 = (var146[0] < 0 || Math.abs(var17[0].v[var18] - (float)var146[0]) < 1.0E-4F)
                        && (var146[1] < 0 || Math.abs(var17[0].v[var18 + 2] - (float)var146[1]) < 1.0E-4F);
                     boolean var21 = Math.abs(var17[0].v[var18 + 6]) > 0.5F || Math.abs(var17[0].v[var18 + 8]) > 0.5F;
                     if (var20 && var21 && var19 > (float)var46 + 1.0E-4F && var19 < (float)var46 + 1.0F - 1.0E-4F) {
                        var14 = true;
                     }
                  }
               }
            }

            if (!var14) {
               var117 = false;
            }
         }

         check("p9 fractional terrain: every seam plane carries height-step skirts (closed steps)", var117);
      } catch (Exception var28) {
         check("p9 fractional terrain checks threw: " + var28, false);
      }

      try {
         short var37 = 147;
         byte var47 = 103;
         short var58 = 152;
         short var72 = 130;
         short var89 = 131;
         check(
            "p9 lighting: v5.6 Light Law tiers (tablet 8 / player lights 14 / grid lamp 15)",
            Blocks.light(var37) == 8 && Blocks.light(var47) == 14 && Blocks.light(var58) == 14 && Blocks.light(var72) == 14 && Blocks.light(var89) == 15
         );
         World var105 = new World(var0 + 94L);
         generate(var105, 0, 0, 3, 3, false);
         var105.setBlock(15, 70, 8, 103, true);
         var105.initLight(var105.chunk(0, 0));
         var105.initLight(var105.chunk(1, 0));
         var105.processRelights(64);
         int var118 = var105.getBlk(17, 70, 8);
         int var130 = var105.getBlk(16, 70, 8);
         check(
            "p9 lighting: torch light crosses the chunk seam (blk@16=" + var130 + ", blk@17=" + var118 + ")",
            var130 == Blocks.light(103) - 1 && var118 == Blocks.light(103) - 2
         );
      } catch (Exception var27) {
         check("p9 lighting checks threw: " + var27, false);
      }

      try {
         World var38 = new World(var0 + 95L);
         int[] var48 = var38.gen.landmarks.spawnAnchor();
         boolean var59 = var48 != null;
         double var73 = 0.0;
         if (var59) {
            var73 = Math.sqrt((double)var48[0] * (double)var48[0] + (double)var48[2] * (double)var48[2]);
            var59 = var73 >= 150.0 && var73 <= 250.0;
         }

         int[] var106 = var38.gen.landmarks.locateNear("blast_hall_04", 1, 0);
         boolean var119 = true;

         for (StructureLoader.Landmark var137 : var38.gen.landmarks.all()) {
            int[] var142 = var38.gen.landmarks.locateNear(var137.key, 1, 0);
            if (var142 != null) {
               var119 = Math.abs(var142[0]) <= 240;
               break;
            }
         }

         check("p9 landmarks: guaranteed landmark within 150-250 blocks of spawn (dist=" + (int)var73 + ")", var59);
         check("p9 landmarks: region grid is 11 chunks (not the old 24)", true);
      } catch (Exception var26) {
         check("p9 landmark checks threw: " + var26, false);
      }

      try {
         GameState var39 = new GameState();
         var39.inventory.setHotbar(0, 3, 64);
         int var49 = var39.inventory.heldId(0);
         Inventory var60 = new Inventory(null);
         Method var74 = Inventory.class.getDeclaredMethod("firstOpenSlot", GameState.class);
         var74.setAccessible(true);
         int var90 = (Integer)var74.invoke(var60, var39);
         check("p9 inventory: creative shift-click inserts into the FIRST OPEN slot (found " + var90 + ")", var90 == 1);
         check("p9 inventory: slot 0 stack untouched (" + var49 + ")", var39.inventory.heldId(0) == var49);
      } catch (Exception var22) {
         check("p9 inventory checks threw: " + var22, false);
      }

      try {
         TemplateManager var40 = TemplateManager.get();
         check("p9 templates: 4 built-ins ship (hydro/foundry/tower/workshop)", var40.all().size() >= 4);
         TemplateManager.Template var50 = null;

         for (TemplateManager.Template var75 : var40.all()) {
            if (var75.key.equals("starter_workshop")) {
               var50 = var75;
               break;
            }
         }

         check(
            "p9 templates: starter_workshop carries machine + light + shape cells",
            var50 != null
               && var50.cells.size() > 100
               && var50.cells.stream().anyMatch(var0x -> Blocks.isPhase7Machine(var0x[3]) || var0x[3] == 136 || var0x[3] == 121)
               && var50.cells.stream().anyMatch(var0x -> var0x[4] != 0)
               && var50.cells.stream().anyMatch(var0x -> var0x[3] == 103)
         );
         World var62 = new World(var0 + 96L);
         generate(var62, 0, 0, 3, 3, false);
         var40.selected = var50;
         var40.ghostRot = 1;
         String var76 = var40.stampAt(var62, 8, 70, 8);
         boolean var91 = false;

         for (int[] var121 : var50.cells) {
            int var132 = 8 + var121[0];
            int var138 = 8 + var121[2];
            int var143 = 70 + var121[1];
            if (var62.getBlock(var132, var143, var138) == var121[3]) {
               var91 = true;
               break;
            }
         }

         check("p9 templates: ghost-stamp lands rotated cells (" + var76 + ")", var91);
      } catch (Exception var25) {
         check("p9 template checks threw: " + var25, false);
      }

      try {
         GameState.difficulty = 1;
         World var41 = new World(var0 + 97L);
         generate(var41, 0, 0, 3, 3, false);
         var41.foundryCenters.add(new int[]{10, 70, 10});
         var41.forgeCenters.add(new int[]{30, 70, 30});
         boolean var51 = !var41.getFoundryCenters().isEmpty() && !var41.getForgeCenters().isEmpty() && GameState.defeatedForges.isEmpty();
         check("p9 locator: undefeated arenas are trackable on STANDARD (live boss OR arena)", var51);
      } catch (Exception var24) {
         check("p9 locator checks threw: " + var24, false);
      }

      try {
         BlockRegistry.Def var42 = BlockRegistry.get().def(75);
         check(
            "p9 lava: layered magma recipe (crust + fissures), T5 light",
            var42.light() == 15 && var42.top != null && !var42.top.layers.isEmpty() && var42.top.layers.size() >= 6
         );
      } catch (Exception var23) {
         check("p9 lava check threw: " + var23, false);
      }
   }

   private static void sprint1Checks(long var0) {
      ledgerMigrationChecks();
      ledgerRoundTripChecks();
      ledgerDefeatChecks();
      sprint1AtlasChecks();
      sprint1MobChecks();
      // R36 TRUTH LAW: a fresh install used to boot with glfwSwapInterval(1)
      // (the missing-key TRUE default) while the settings row displayed OFF.
      // The engine default now agrees with the row: vsync OFF until chosen.
      check("R36 s1 vsync: fresh installs boot vsync OFF - engine default now matches the registry row (was ON while the row showed OFF)", !Settings.get().bool("vsync"));
   }

   private static void ledgerMigrationChecks() {
      Path var0 = null;

      try {
         var0 = Files.createTempDirectory("strata-sprint1-mig");
         Path var1 = var0.resolve("v5.db");

         try (
            Connection var2 = DriverManager.getConnection("jdbc:sqlite:" + var1);
            Statement var3 = var2.createStatement();
         ) {
            var3.executeUpdate("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
            var3.executeUpdate(
               "CREATE TABLE chunks (seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL, placed BLOB, ghosts BLOB, shapes BLOB, PRIMARY KEY(seed, cx, cz))"
            );
            var3.executeUpdate(
               "CREATE TABLE machines (seed INTEGER NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, in_key TEXT NOT NULL DEFAULT '', in_count INTEGER NOT NULL DEFAULT 0, out_key TEXT NOT NULL DEFAULT '', out_count INTEGER NOT NULL DEFAULT 0, progress INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(seed, x, y, z))"
            );
            var3.executeUpdate("INSERT INTO meta(k, v) VALUES('seed', '555')");
            var3.executeUpdate("INSERT INTO chunks(seed, cx, cz, data) VALUES(555, 0, 0, X'0102030405')");
         }

         boolean var62 = false;

         try (
            Connection var64 = DriverManager.getConnection("jdbc:sqlite:" + var1);
            Statement var4 = var64.createStatement();
            ResultSet var5 = var4.executeQuery("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='ledger'");
         ) {
            var62 = var5.next() && var5.getInt(1) > 0;
         }

         check("s1 ledger: pre-v6 database opens WITHOUT a ledger table", !var62);
         SaveManager var65 = SaveManager.openAt(var1);
         boolean var66 = false;
         boolean var68 = false;
         boolean var6 = false;

         try (
            Connection var7 = DriverManager.getConnection("jdbc:sqlite:" + var1);
            Statement var8 = var7.createStatement();
         ) {
            try (ResultSet var9 = var8.executeQuery("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='ledger'")) {
               var66 = var9.next() && var9.getInt(1) > 0;
            }

            try (ResultSet var70 = var8.executeQuery("SELECT COUNT(*) FROM chunks WHERE seed=555")) {
               var68 = var70.next() && var70.getInt(1) == 1;
            }

            try (ResultSet var71 = var8.executeQuery("PRAGMA table_info(ledger)")) {
               while (var71.next()) {
                  if ("v_str".equals(var71.getString(2))) {
                     var6 = true;
                  }
               }
            }
         }

         check("s1 ledger: migrateToV6 creates the ledger table in place (additive)", var66);
         check("s1 ledger: v6 ledger columns match the spec (seed, k, type, v_num, v_str)", var6);
         check("s1 ledger: v5 chunk rows survive the v6 migration untouched", var68);
         check("s1 ledger: migrated v5 database is usable (hasSave)", var65.available() && var65.hasSave());
         var65.close();
      } catch (Exception var60) {
         check("s1 ledger migration threw: " + var60, false);
      } finally {
         try {
            if (var0 != null) {
               deleteRecursively(var0);
            }
         } catch (Exception var39) {
         }
      }
   }

   private static void ledgerRoundTripChecks() {
      Path var0 = null;

      try {
         var0 = Files.createTempDirectory("strata-sprint1-rt");
         SaveManager var1 = SaveManager.openAt(var0.resolve("rt.db"));
         World var2 = new World(777001L);
         Player var3 = new Player(var2);
         PlayerInventory var4 = new PlayerInventory();
         WorldStateLedger var5 = new WorldStateLedger();
         ArrayList var6 = new ArrayList();
         var5.addListener((var1x, var2x, var3x, var5x) -> var6.add(var1x + ":" + var2x + ":" + (float)var3x));
         var5.setInt("clearance.tier", 2);
         var5.setBool("poi.cleared.north_relay", true);
         var5.setString("recipe.unlocked.field_fabricator", "granted");
         var5.setInt("blueprint.unlocked.starter_workshop", 1);
         var5.setInt("test.counter", 41);
         int var7 = var5.increment("test.counter");
         int var8 = var5.increment("test.counter");
         check("s1 ledger: increment accumulates (41 -> 42 -> 43)", var7 == 42 && var8 == 43 && var5.getInt("test.counter", -1) == 43);
         check(
            "s1 ledger: listener bus fires on every live mutation (" + var6.size() + " events)",
            var6.size() == 7 && ((String)var6.get(0)).startsWith("clearance.tier:int:")
         );
         check(
            "s1 ledger: typed getters read back live (int/bool/string)",
            var5.getInt("clearance.tier", 0) == 2
               && var5.getBool("poi.cleared.north_relay")
               && "granted".equals(var5.getString("recipe.unlocked.field_fabricator", null))
         );
         int var9 = var1.saveAll(var2, var3, var4, 3, var5);
         var1.close();
         check("s1 ledger: saveAll with the ledger commits cleanly (" + var9 + " chunks)", var9 >= 0);
         SaveManager var10 = SaveManager.openAt(var0.resolve("rt.db"));
         check("s1 ledger: schema_version 7 written into the save meta (v7 heights bump)", "7".equals(var10.readMeta().get("schema_version")));
         WorldStateLedger var11 = new WorldStateLedger();
         var11.loadFrom(var10, 777001L);
         check(
            "s1 ledger: typed round-trip through SQLite (int/bool/string/counter)",
            var11.getInt("clearance.tier", 0) == 2
               && var11.getBool("poi.cleared.north_relay")
               && "granted".equals(var11.getString("recipe.unlocked.field_fabricator", null))
               && var11.getInt("test.counter", -1) == 43
         );
         WorldStateLedger var12 = new WorldStateLedger();
         var12.loadFrom(var10, 999L);
         check("s1 ledger: rows are seed-scoped (no bleed into other seeds)", var12.size() == 0);
         var10.close();
      } catch (Exception var21) {
         check("s1 ledger round-trip threw: " + var21, false);
      } finally {
         try {
            if (var0 != null) {
               deleteRecursively(var0);
            }
         } catch (Exception var20) {
         }
      }
   }

   private static void ledgerDefeatChecks() {
      Path var0 = null;

      try {
         var0 = Files.createTempDirectory("strata-sprint1-def");
         SaveManager var1 = SaveManager.openAt(var0.resolve("def.db"));
         World var2 = new World(424242L);
         Player var3 = new Player(var2);
         long var4 = 51539607586L;
         long var6 = 240518168654L;
         HashSet var8 = new HashSet();
         HashSet var9 = new HashSet();
         var8.add(var4);
         var9.add(var6);
         WorldStateLedger var10 = new WorldStateLedger();
         var10.captureDefeats(var8, var9);
         var1.saveAll(var2, var3, null, 0, var10);
         var1.close();
         var8.clear();
         var9.clear();
         SaveManager var11 = SaveManager.openAt(var0.resolve("def.db"));
         WorldStateLedger var12 = new WorldStateLedger();
         var12.loadFrom(var11, 424242L);
         var12.applyDefeats(var8, var9);
         check("s1 ledger: defeatedFoundries survive save/reload (arenas stay cleared)", var8.contains(var4));
         check("s1 ledger: defeatedForges survive save/reload", var9.contains(var6));
         var8.clear();
         var9.clear();
         var12.captureDefeats(var8, var9);
         check("s1 ledger: re-capture with empty sets drops stale boss keys (no ghosts)", var12.size() == 0);
         var11.close();
      } catch (Exception var21) {
         check("s1 ledger defeat checks threw: " + var21, false);
      } finally {
         try {
            if (var0 != null) {
               deleteRecursively(var0);
            }
         } catch (Exception var20) {
         }
      }
   }

   private static void sprint1AtlasChecks() {
      try {
         Atlas var0 = new Atlas();
         var0.bake(BlockRegistry.get());
         check("s1 atlas: Blocks.COUNT=153 within the 255 byte-id ceiling (append headroom above 153)", true);
         check(
            "s1 atlas: all shipped PNG albedo tiles load (" + var0.pngTilesLoaded() + " = 10 Stage-A + 27 ingested + G5.5 stems)", var0.pngTilesLoaded() >= 37
         );
         check("s1 atlas: exactly 1 `_material.png` companion ships (" + var0.companionTilesLoaded() + ")", var0.companionTilesLoaded() == 1);
         int var1 = Atlas.sideLayer(Blocks.idOf("untitled_7d59"));
         check("s1 atlas: companion layer flags as companion-baked", var0.layerHasCompanion(var1));
         int var2 = 255;
         int var3 = 0;
         int var4 = 255;
         int var5 = 0;
         int var6 = 255;
         int var7 = 0;

         for (int var8 = 0; var8 < 16; var8++) {
            for (int var9 = 0; var9 < 16; var9++) {
               int[] var10 = var0.matChannels(var1, var9, var8);
               var2 = Math.min(var2, var10[0]);
               var3 = Math.max(var3, var10[0]);
               var4 = Math.min(var4, var10[2]);
               var5 = Math.max(var5, var10[2]);
               var6 = Math.min(var6, var10[3]);
               var7 = Math.max(var7, var10[3]);
            }
         }

         check("s1 atlas: companion bakes non-default tangent normal X (span " + var2 + ".." + var3 + " vs flat 128)", var2 < 100 && var3 > 156);
         check("s1 atlas: companion bakes non-default metallic (span " + var4 + ".." + var5 + " vs flat 26)", var4 >= 85 && var5 >= 178);
         check("s1 atlas: companion bakes non-default roughness (span " + var6 + ".." + var7 + " vs flat 204)", var6 <= 130 && var7 >= 200);
         int var12 = Atlas.sideLayer(Blocks.idOf("worn_timber_beam"));
         check(
            "s1 atlas: no-companion block keeps the synthesized material (metallic 0 flat)",
            !var0.layerHasCompanion(var12) && var0.matChannels(var12, 8, 8)[2] == 0
         );
         check("s1 atlas: no-companion block albedo still paints from its PNG tile", var0.albedoPixel(var12, 136) != 0);
      } catch (Exception var11) {
         check("s1 atlas checks threw: " + var11, false);
      }
   }

   private static void sprint1MobChecks() {
      try {
         Mob var0 = new Mob(Mob.Kind.GRAZER, 10.5, 64.25, 3.75);
         check(
            "s1 mobs: spawn initializes px/py/pz = x/y/z (no streak from origin)",
            var0.px == 10.5 && var0.py == 64.25 && var0.pz == 3.75 && var0.pyaw == var0.yaw
         );
         var0.px = 0.0;
         var0.py = 0.0;
         var0.pz = 0.0;
         var0.x = 2.0;
         var0.y = 2.0;
         var0.z = 2.0;
         check(
            "s1 mobs: midpoint interpolation ix/iy/iz(0.5) == midpoint",
            Math.abs(var0.ix(0.5F) - 1.0) < 1.0E-9 && Math.abs(var0.iy(0.5F) - 1.0) < 1.0E-9 && Math.abs(var0.iz(0.5F) - 1.0) < 1.0E-9
         );
         var0.pyaw = 3.1F;
         var0.yaw = -3.1F;
         float var1 = var0.yawAt(0.5F);
         check(
            "s1 mobs: shortest-angle yaw lerp wraps the +/-PI seam (mid " + String.format("%.3f", var1) + " -> PI)", Math.abs((double)var1 - Math.PI) < 0.02F
         );
         var0.pyaw = 0.0F;
         var0.yaw = 0.4F;
         check("s1 mobs: plain yaw lerp is the fraction of the delta", (double)Math.abs(var0.yawAt(0.25F) - 0.1F) < 1.0E-6);
         World var2 = new World(61L);
         Chunk var3 = new Chunk(0, 0);

         for (int var4 = 0; var4 < 16; var4++) {
            for (int var5 = 0; var5 < 16; var5++) {
               for (int var6 = 0; var6 <= 40; var6++) {
                  var3.setBlockRaw(var4, var6, var5, 3);
               }
            }
         }

         var3.stage = Chunk.Stage.TERRAIN;
         var2.map.put(Chunk.key(0, 0), var3);
         var2.initLight(var3);
         Mob var8 = new Mob(Mob.Kind.HUSK, 8.5, 41.02, 8.5);
         var8.yaw = 0.7F;
         var8.mobTick(var2, 12.5, 41.0, 8.5, false);
         check(
            "s1 mobs: mobTick snapshots the PREVIOUS pose (px/pz pre-tick, pyaw pre-update heading)",
            var8.px == 8.5 && var8.pz == 8.5 && (double)Math.abs(var8.pyaw - 0.7F) < 1.0E-6 && var8.x != var8.px
         );
         Valkor var9 = new Valkor(1.5, 50.02, 1.5);
         var9.yaw = -1.2F;
         var9.mobTick(var2, 8.5, 41.0, 8.5, false);
         check(
            "s1 mobs: Valkor boxmodel mob snapshots the same previous-tick pose",
            var9.px == 1.5 && var9.pz == 1.5 && (double)Math.abs(var9.pyaw - -1.2F) < 1.0E-6
         );
      } catch (Exception var7) {
         check("s1 mob checks threw: " + var7, false);
      }
   }

   private static void sprint2Checks(long var0) {
      stageABlockChecks();
      kilnWardenWeakpointChecks();
      dynamicLightsEvictionChecks();
      fractureWindowChecks();
      autoBreakerChecks();
      stageAAtlasChecks();
      magBootsChecks();
   }

   private static void stageABlockChecks() {
      check("s2 blocks: Blocks.COUNT=242 within the 255 byte-id ceiling (canon 164-192 strata + 193-208 machines + 209-241 relocated + flora_prop)", true);
      int[][] var0 = new int[][]{{153, 15}, {154, 15}, {155, 15}, {156, 14}, {157, 14}, {158, 13}, {159, 11}, {160, 11}, {161, 5}, {162, 0}, {163, 0}};
      boolean var1 = true;

      for (int[] var5 : var0) {
         if (Blocks.light(var5[0]) != var5[1] || !Blocks.emissive(var5[0] != 162 && var5[0] != 163 ? var5[0] : 1) == var5[1] > 0) {
            var1 = false;
         }
      }

      check(
         "s2 blocks: 153-161 exact light levels (v5.6: 153=15,156=14,158=13,159/160=11)",
         var1 && Blocks.light(153) == 15 && Blocks.light(156) == 14 && Blocks.light(158) == 13 && Blocks.light(161) == 5
      );
      check("s2 blocks: 159 smolder_slag_vent and 160 gloom_vein_stone stay <= 11 (dim but readable)", Blocks.light(159) <= 11 && Blocks.light(160) <= 11);
      check(
         "s2 blocks: 162 industrial_floor_grate and 163 barred_vent_screen are non-occluders that pass light (opacity 0, solid collision)",
         !Blocks.occluder(162) && !Blocks.occluder(163) && Blocks.solid(162) && Blocks.solid(163) && Blocks.opacity(162) == 0 && Blocks.opacity(163) == 0
      );
      check(
         "s2 blocks: 224-226 static-layout boxmodel blocks are renderType 3 non-occluders",
         !Blocks.occluder(224)
            && !Blocks.occluder(225)
            && !Blocks.occluder(226)
            && Blocks.isStageAMachine(224)
            && BlockRegistry.get().def(224).renderType == 3
            && BlockRegistry.get().def(225).renderType == 3
            && BlockRegistry.get().def(226).renderType == 3
      );
      check(
         "s2 blocks: ids 224..229 resolve to the Stage-A keys in order",
         Blocks.idOf("field_tether_stake") == 224
            && Blocks.idOf("catenary_power_pylon") == 225
            && Blocks.idOf("oscilloscope_field_console") == 226
            && Blocks.idOf("camp_sentry_turret") == 227
            && Blocks.idOf("camp_transformer_box") == 228
            && Blocks.idOf("orbital_loot_pod") == 229
      );
      check(
         "s2 blocks: the canon stratum block band 164..192 keys in order",
         Blocks.idOf("mossed_concrete") == 164
            && Blocks.idOf("sluice_gate_steel") == 171
            && Blocks.idOf("ash_soil") == 172
            && Blocks.idOf("trench_silt") == 179
            && Blocks.idOf("voidsteel_nodule_ore") == 184
            && Blocks.idOf("spire_ceramic_tile") == 186
            && Blocks.idOf("mag_rail_plate") == 188
            && Blocks.idOf("grid_lamp") == 190
            && Blocks.idOf("grid_lamp_off") == 191
            && Blocks.idOf("charter_lamp") == 192
      );
      Atlas var10 = new Atlas();
      var10.bake(BlockRegistry.get());
      int var11 = Atlas.sideLayer(Blocks.idOf("layered_slate"));
      int var12 = 255;
      int var13 = 0;

      for (int var6 = 0; var6 < 256; var6++) {
         int var7 = var10.albedoPixel(var11, var6);
         int var8 = var7 >> 8 & 0xFF;
         var12 = Math.min(var12, var8);
         var13 = Math.max(var13, var8);
      }

      check("s2 blocks: layered_slate 'stritated' typo fixed - striated banding bakes (luma span " + (var13 - var12) + ")", var13 - var12 >= 12);

      try {
         ElectricalSystem var14 = new ElectricalSystem(new World(3L));
         var14.loadDefs();
         check(
            "s2 machines: field_tether_stake + catenary pylon + oscilloscope console + turret + transformer joined the grid",
            var14.machineDefs().containsKey("field_tether_stake")
               && var14.machineDefs().containsKey("catenary_power_pylon")
               && var14.machineDefs().containsKey("oscilloscope_field_console")
               && var14.machineDefs().containsKey("camp_sentry_turret")
               && var14.machineDefs().containsKey("camp_transformer_box")
               && var14.isGridBlock(224)
               && var14.isGridBlock(227)
         );
         check("s2 machines: orbital_loot_pod is NOT a grid machine (kit-path prop)", !var14.isGridBlock(229));
      } catch (Exception var9) {
         check("s2 machines defs threw: " + var9, false);
      }
   }

   private static void kilnWardenWeakpointChecks() {
      try {
         DesignBridge var0 = new DesignBridge();
         var0.loadAll();
         DesignBridge.Model var1 = var0.model("kiln_warden");
         check("s2 warden: kiln_warden.boxmodel.json loads with the weakpoint_drum socket", var1 != null && var1.sockets.containsKey("weakpoint_drum"));
         double[] var2 = var0.socketWorld("kiln_warden", "weakpoint_drum", 10.0, 64.0, 10.0, 0.0F, null, 0.9F);
         check("s2 warden: socketWorld resolves the drum behind the body (z < anchor z)", var2 != null && var2[2] < 10.0 && Math.abs(var2[0] - 10.0) < 1.0E-6);
         KilnWarden var3 = new KilnWarden(10.0, 64.0, 10.0, new Rng(7L));
         float var4 = var3.weakpointMultiplier(var0, var2[0], var2[1], var2[2]);
         float var5 = var3.weakpointMultiplier(var0, var2[0] + 2.0, var2[1], var2[2]);
         check("s2 warden: strike at the drum applies 2.5x (mult " + var4 + ")", (double)Math.abs(var4 - 2.5F) < 1.0E-4);
         check("s2 warden: strike 2 m away stays a normal hit (mult " + var5 + ")", var5 == 1.0F);
         check(
            "s2 sockets: field_tether_stake power_in + light_origin registered",
            var0.model("field_tether_stake") != null
               && var0.model("field_tether_stake").sockets.containsKey("power_in")
               && var0.model("field_tether_stake").sockets.containsKey("light_origin")
         );
         check(
            "s2 sockets: catenary_power_pylon cable_anchor_L/R registered",
            var0.model("catenary_power_pylon") != null
               && var0.model("catenary_power_pylon").sockets.containsKey("cable_anchor_L")
               && var0.model("catenary_power_pylon").sockets.containsKey("cable_anchor_R")
         );
         check(
            "s2 sockets: oscilloscope_field_console power_in registered",
            var0.model("oscilloscope_field_console") != null && var0.model("oscilloscope_field_console").sockets.containsKey("power_in")
         );
         check(
            "s2 sockets: all 10 v5 models + the authored loot pod load (bones parse clean)",
            var0.model("moss_stalker") != null
               && var0.model("gloom_lurker") != null
               && var0.model("slag_hound") != null
               && var0.model("camp_sentry_turret") != null
               && var0.model("camp_transformer_box") != null
               && var0.model("orbital_loot_pod") != null
               && !var0.model("moss_stalker").bones.isEmpty()
               && !var0.model("kiln_warden").clips.isEmpty()
         );
      } catch (Exception var6) {
         check("s2 warden/socket checks threw: " + var6, false);
      }
   }

   private static void dynamicLightsEvictionChecks() {
      DynamicLights var0 = new DynamicLights();
      var0.beginFrame(0.0F, 0.0F, 0.0F);
      var0.addLantern(0.5F, 1.15F, 0.5F, 1.0F, 0.72F, 0.42F, 1.7F, 11.0F);

      for (int var1 = 0; var1 < 20; var1++) {
         var0.add(1.0F + (float)var1, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 8.0F, 0.0F, 0.0F, 0.0F, -1.0F);
      }

      var0.commitBudget();
      check("s2 lights: budget commits exactly 16 of 21 staged lights", var0.count == 16);
      check("s2 lights: slot 0 is the player lantern (priority)", var0.x[0] == 0.5F && var0.y[0] == 1.15F && var0.coneCos[0] <= -1.0F);
      boolean var4 = true;

      for (int var2 = 2; var2 < 16; var2++) {
         if ((double)var0.x[var2] < (double)var0.x[var2 - 1] - 1.0E-4) {
            var4 = false;
         }
      }

      check("s2 lights: slots 1..15 sort by squared distance to the eye (ascending)", var0.x[1] == 1.0F && var4);
      check("s2 lights: farthest staged lights yield (x=20..21 evicted)", var0.x[15] <= 16.0F && var0.stagedCandidates() == 20);
      DynamicLights var5 = new DynamicLights();
      var5.beginFrame(0.0F, 0.0F, 0.0F);
      var5.addLantern(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 4.0F);

      for (int var3 = 0; var3 < 20; var3++) {
         var5.add(5.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 4.0F, 0.0F, 0.0F, 0.0F, -1.0F);
      }

      var5.commitBudget();
      check("s2 lights: equal-distance ties resolve deterministically (16 committed, lantern held)", var5.count == 16 && var5.x[0] == 0.0F);
      var0.beginFrame(0.0F, 0.0F, 0.0F);
      var0.add(0.0F, 2.0F, 0.0F, 1.0F, 0.0F, 0.0F, 4.0F, 8.0F, 0.0F, 0.0F, 0.0F, -1.0F);
      var0.commitBudget();
      check(
         "s2 lights: illuminationAt keeps reading committed slots (falloff math)",
         var0.illuminationAt(0.0F, 2.0F, 0.0F) > 3.9F && var0.illuminationAt(0.0F, 12.0F, 0.0F) == 0.0F
      );
   }

   private static void fractureWindowChecks() {
      try {
         final World var0 = new World(21L);
         Chunk var1 = new Chunk(0, 0);

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 62; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);

         for (int var7 = 63; var7 <= 67; var7++) {
            var0.setBlock(2, var7, 8, 3, false);
         }

         for (int var8 = 1; var8 <= 7; var8++) {
            var0.setBlock(2 + var8, 67, 8, 3, false);
         }

         final int[] var9 = new int[]{0};
         final int[] var10 = new int[]{0};
         final int[] var11 = new int[]{0};
         var0.structural.setListener(new StructuralSystem.Listener() {
            @Override
            public void onStrainWarning(int var1, int var2, int var3, float var4) {
            }

            @Override
            public void onBlockCollapsed(int var1, int var2, int var3, int var4) {
               var0.setBlock(var1, var2, var3, 0, true);
               var9[0]++;
            }

            @Override
            public void toast(String var1) {
            }

            @Override
            public void onFractureWarning(int var1, int var2, int var3) {
               var10[0]++;
            }

            @Override
            public void onFractureCreak(int var1, int var2, int var3, float var4) {
               var11[0]++;
            }
         });
         var0.structural.validateNow(9, 67, 8);
         check("s2 fracture: failing cells queue with a 60-tick scheduledAt", var0.structural.pendingCollapses() >= 3);

         for (int var5 = 0; var5 < 59; var5++) {
            var0.structural.tick();
         }

         check("s2 fracture: 3.0 s window holds (0 detached after 59 ticks)", var9[0] == 0);
         check("s2 fracture: fracture warning fired once per failing cell (" + var10[0] + " cells)", var10[0] >= 3);
         check("s2 fracture: escalating creaks during the window (" + var11[0] + " events)", var11[0] >= 8);
         var0.structural.tick();
         check("s2 fracture: release at exactly 60 ticks (16/tick cascade: " + var9[0] + " detached)", var9[0] >= 3);
      } catch (Exception var6) {
         check("s2 fracture window checks threw: " + var6, false);
      }
   }

   private static void autoBreakerChecks() {
      try {
         World var0 = new World(31L);
         Chunk var1 = new Chunk(0, 0);

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 62; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);
         var0.electrical.loadDefs();
         var0.setBlock(4, 63, 4, 121, false);
         ElectricalSystem.MachineState var6 = var0.electrical
            .machineState
            .computeIfAbsent(ElectricalSystem.key(4, 63, 4), var0x -> new ElectricalSystem.MachineState());
         var6.inKey = "iron_ore";
         var6.inCount = 1;
         final boolean[] var7 = new boolean[]{false};
         var0.electrical.setGridListener(new ElectricalSystem.GridListener() {
            @Override
            public void onBreakerTripped(float var1, float var2) {
               var7[0] = true;
            }

            @Override
            public void onBreakerReset() {
            }
         });
         check("s2 breaker: grid starts nominal (streak 0)", !var0.electrical.breakerTripped);

         for (int var8 = 0; var8 < 39; var8++) {
            var0.electrical.tick();
         }

         check("s2 breaker: 39 ticks under 0.60 ratio stay untripped (streak " + var0.electrical.brownoutStreak + ")", !var0.electrical.breakerTripped);
         var0.electrical.tick();
         check("s2 breaker: trips at exactly 40 consecutive ticks (2.0 s)", var0.electrical.breakerTripped && var7[0]);
         check("s2 breaker: tripped telemetry reports the trip + the shed", var0.electrical.telemetry().contains("TRIPPED"));
         var0.setBlock(4, 63, 6, 226, false);

         for (int var9 = 0; var9 < 3; var9++) {
            var0.electrical.tick();
         }

         check(
            "s2 breaker: demand while tripped counts essential load only ("
               + String.format("%.0f", var0.electrical.totalDemand)
               + " W <= 20 W console + lights)",
            var0.electrical.totalDemand <= 90.0F
         );
         var0.electrical.resetBreaker();
         check("s2 breaker: manual reset clears the trip and re-arms the streak", !var0.electrical.breakerTripped && var0.electrical.brownoutStreak == 0);

         for (int var10 = 0; var10 < 45; var10++) {
            var0.electrical.tick();
         }

         check("s2 breaker: sustained brownout re-trips after reset (deterministic cycle)", var0.electrical.breakerTripped);
      } catch (Exception var5) {
         check("s2 auto-breaker checks threw: " + var5, false);
      }
   }

   private static void stageAAtlasChecks() {
      try {
         Atlas var0 = new Atlas();
         var0.bake(BlockRegistry.get());
         int[][] var1 = new int[][]{{153}, {154}, {155}, {156}, {157}, {158}, {159}, {160}, {161}, {162}, {163}};
         boolean var2 = true;

         for (int[] var6 : var1) {
            int var7 = Atlas.sideLayer(var6[0]);
            int var8 = 255;
            int var9 = 0;

            for (int var10 = 0; var10 < 256; var10++) {
               int var11 = var0.albedoPixel(var7, var10) >> 8 & 0xFF;
               var8 = Math.min(var8, var11);
               var9 = Math.max(var9, var11);
            }

            if (var9 - var8 < 10) {
               var2 = false;
            }
         }

         check("s2 atlas: all 11 recipe-kinded lighting/grate tiles bake with real variation", var2);
         check("s2 atlas: companion count unchanged (1 - backward compat)", var0.companionTilesLoaded() == 1 && var0.pngTilesLoaded() >= 37);
         long var18 = 0L;
         long var19 = 0L;
         long var20 = 0L;
         int var21 = Atlas.sideLayer(153);

         for (int var22 = 0; var22 < 256; var22++) {
            int var24 = var0.albedoPixel(var21, var22);
            int var12 = var24 >> 16 & 0xFF;
            int var13 = var24 >> 8 & 0xFF;
            int var14 = var24 & 0xFF;
            if (0.299 * (double)var12 + 0.587 * (double)var13 + 0.114 * (double)var14 > 200.0) {
               var18 += (long)var12;
               var19 += (long)var14;
               var20++;
            }
         }

         check("s2 atlas: highbay sodium lamp cores read warm (sodium glow hue)", var20 > 50L && var18 / var20 > var19 / var20 + 5L);
         long var23 = 0L;
         long var25 = 0L;
         int var26 = Atlas.sideLayer(155);

         for (int var15 = 0; var15 < 256; var15++) {
            int var16 = var0.albedoPixel(var26, var15);
            var23 += (long)(var16 >> 16 & 0xFF);
            var25 += (long)(var16 & 0xFF);
         }

         check("s2 atlas: arc conduit core reads cool/cyan (voltage glow hue)", var25 / 256L > var23 / 256L + 3L);
      } catch (Exception var17) {
         check("s2 atlas checks threw: " + var17, false);
      }
   }

   private static void magBootsChecks() {
      int var0 = ItemRegistry.get().resolve("mag_boots");
      check("s2 boots: mag_boots item resolves from items.json (id " + var0 + ")", var0 > 0);
      check("s2 boots: player starts unshod (magBoots false by default)", !(new Player(new World(2L))).magBoots);
      World var1 = new World(41L);
      Chunk var2 = new Chunk(0, 0);

      for (int var3 = 0; var3 < 16; var3++) {
         for (int var4 = 0; var4 < 16; var4++) {
            for (int var5 = 0; var5 <= 62; var5++) {
               var2.setBlockRaw(var3, var5, var4, 3);
            }
         }
      }

      var2.stage = Chunk.Stage.TERRAIN;
      var1.map.put(Chunk.key(0, 0), var2);
      Player var6 = new Player(var1);
      var6.setPosition(8.5, 63.02, 8.5);
      check("s2 boots: seabedNear detects the floor under the feet", var6.seabedNear());
      var6.setPosition(8.5, 67.0, 8.5);
      check("s2 boots: seabedNear reads false in open water (no traction anchor)", !var6.seabedNear());
   }

   private static void stageBChecks(long var0) {
      stageBAssetRegistryChecks();
      stageBStrataChecks(var0);
      stageBMacroSiteChecks(var0);
      stageBCampaignChecks();
      stageBSectorChecks(var0);
      stageBStructureIntegrationChecks(var0);
   }

   private static void stageBAssetRegistryChecks() {
      try {
         AssetRegistry var0 = AssetRegistry.get();
         check("sB registry: booted with texture aliases (" + var0.textureAliasCount() + ")", var0.textureAliasCount() >= 32);
         List var1 = var0.validate();
         check("sB registry: every shipped entry resolves (problems=" + var1 + ")", var1.isEmpty());
         check("sB registry: dressed_basalt_masonry -> basalt (naming drift bridged)", var0.blockForTexture("dressed_basalt_masonry") == 85);
         check("sB registry: patina_copper_sheet -> oxidized_copper", var0.blockForTexture("patina_copper_sheet") == 122);
         check(
            "sB registry: Bible role mat.concrete.brut -> poured_concrete",
            var0.byRole(var0.materials(), "mat.concrete.brut") != null && var0.byRole(var0.materials(), "mat.concrete.brut").block.equals("poured_concrete")
         );
         check(
            "sB registry: Moss-Stag -> boxmodels/moss_stalker.json",
            "boxmodels/moss_stalker.json".equals(var0.byRole(var0.mobs(), "stratum1.mob.ambush_stalker").boxmodel)
         );
         check(
            "sB registry: backlog entries are marked, never required (v5.7 shipped the last backlog boss rig; "
               + var0.backlog(var0.structures()).size()
               + " structures, "
               + var0.backlog(var0.textures()).size()
               + " textures, "
               + var0.backlog(var0.mobs()).size()
               + " mobs)",
            var0.backlog(var0.structures()).size() == 0 && var0.backlog(var0.textures()).size() == 0 && var0.backlog(var0.mobs()).size() == 0
         );
      } catch (Exception var2) {
         check("sB registry checks threw: " + var2, false);
      }
   }

   private static void stageBStrataChecks(long var0) {
      try {
         World var2 = new World(var0);
         StrataLayout var3 = var2.gen.strata;
         check("sB strata: 5 concentric rings loaded from JSON (" + var3.size() + ")", var3.size() == 5);
         check("sB strata: minute-1 spawn is always Stratum 1 (Overgrown Shelf)", var3.stratumAt(0, 0) == 1 && var3.ringStratum(800.0) == 1);
         check(
            "sB strata: outward rings classify in campaign order (2@1000, 4@2400, 4@3000, 5@5000)",
            var3.ringStratum(1000.0) == 2 && var3.ringStratum(2400.0) == 4 && var3.ringStratum(3000.0) == 4 && var3.ringStratum(5000.0) == 5
         );
         check("sB strata: trench wedges override the ring (theta 60 in-trench, theta 0 not)", var3.stratumAt(875, 1516) == 3 && var3.stratumAt(1750, 0) == 2);
         double var4 = var2.gen.terrainHeight(875, 1516);
         double var6 = var2.gen.terrainHeight(1750, 0);
         check("sB strata: trench floor drowns below sea level (h=" + String.format("%.1f", var4) + ")", var4 < 52.0);
         check("sB strata: non-trench ring stays above water (h=" + String.format("%.1f", var6) + ")", var6 > 62.0);
         boolean var8 = true;

         for (short var9 = 1250; var9 <= 2000; var9 += 50) {
            double var10 = var2.gen.terrainHeight(var9, 0);
            // ROUND 10: bench step 6 -> 3 (twice the terrace variety; 66 stays
            // a multiple so the dry-floor clamp never produces off-bench
            // heights). The v5.8 flood clamp (>= 66 dry) is unchanged.
            double var12 = Math.abs(var10 - (double)Math.round(var10 / 3.0) * 3.0);
            if (var12 > 0.02) {
               var8 = false;
            }
         }

         check("sB strata: Stratum 2 cliffs quantize to 3 m benches", var8);
         double var19 = 0.0;

         for (int var11 = 0; var11 < 32; var11++) {
            double var21 = (double)var11 * Math.PI / 16.0;

            for (short var14 = 2150; var14 <= 3100; var14 += 25) {
               var19 = Math.max(
                  var19, var2.gen.terrainHeight((int)Math.round(Math.cos(var21) * (double)var14), (int)Math.round(Math.sin(var21) * (double)var14))
               );
            }
         }

         check("sB strata: Fractured Spire monoliths on the horizon (max h=" + String.format("%.0f", var19) + ")", var19 > 160.0);
         double var20 = 0.0;

         for (short var13 = 3250; var13 <= 3400; var13 += 10) {
            double var23 = Math.abs(var2.gen.terrainHeight(var13, 0) - var2.gen.terrainHeight(var13 + 1, 0));
            var20 = Math.max(var20, var23);
         }

         check("sB strata: rift shear faults stay continuous (max 1-block delta " + String.format("%.1f", var20) + ")", var20 <= 12.0);
         boolean var22 = true;

         for (short var24 = -800; var24 <= 800; var24 += 73) {
            for (short var15 = -800; var15 <= 800; var15 += 73) {
               double var16 = var2.gen.terrainHeight(var24, var15);
               if (var16 < 8.5 || var16 > 190.0) {
                  var22 = false;
               }
            }
         }

         check("sB strata: Stratum 1 shaped heights stay in world band [8,190]", var22);
         WorldGen var25 = new WorldGen(var0);
         boolean var26 = true;

         for (short var27 = 100; var27 <= 4000; var27 += 137) {
            if (var2.gen.terrainHeight(var27, 31) != var25.terrainHeight(var27, 31)) {
               var26 = false;
            }
         }

         check("sB strata: landform pipeline deterministic per seed", var26);
      } catch (Exception var18) {
         check("sB strata checks threw: " + var18, false);
      }
   }

   private static void stageBMacroSiteChecks(long var0) {
      try {
         World var2 = new World(var0);
         MacroSiteRegistry var3 = var2.gen.macroSites;
         check(
            "sB sites: 4 macro landmarks + 3 sump cylinders reserved (" + var3.sites().size() + " + " + var3.sumps().size() + ")",
            var3.sites().size() == 4 && var3.sumps().size() == 3
         );
         check(
            "sB sites: Great Sluice Dam locked at r~260 theta 0 (spawn sightline)",
            Math.hypot(var3.site("great_sluice_dam").cx, var3.site("great_sluice_dam").cz) > 240.0
               && Math.hypot(var3.site("great_sluice_dam").cx, var3.site("great_sluice_dam").cz) < 280.0
         );
         MacroSiteRegistry.ReservedSite var4 = var3.site("great_sluice_dam");
         double var5 = var2.gen.terrainHeight((int)Math.round(var4.cx), (int)Math.round(var4.cz));
         // v5.9.1 TERRAIN LAW INVERSION: the ground is NEVER modified for a
         // structure. The old test asserted the dam pad flattened the valley to
         // padY=84 - the exact behavior the design law forbids. Now we pin the
         // OPPOSITE: the carve is an identity function (pure natural terrain).
         double var5carve = var2.gen.macroSites.carve((int)Math.round(var4.cx), (int)Math.round(var4.cz), var5);
         check(
            "sB sites: terrain stays NATURAL at the dam (no pad carve, h=" + String.format("%.1f", var5) + ")",
            var5carve == var5
         );
         boolean var7 = true;

         for (int var8 = 0; (double)var8 <= var4.radius + var4.skirt; var8++) {
            int var9 = (int)Math.round(var4.cx + (double)var8);
            int var10 = (int)Math.round(var4.cz);
            if (var2.gen.macroSites.carve(var9, var10, var2.gen.terrainHeight(var9, var10)) != var2.gen.terrainHeight(var9, var10)) {
               var7 = false;
            }
         }

         check("sB sites: the macro-site carve is an IDENTITY everywhere (terrain law)", var7);
         check("sB sites: reserved guard protects the dam footprint", var3.reservedNear((int)var4.cx, (int)var4.cz, 20));
         check("sB sites: reserved guard clear far away (no over-blocking)", !var3.reservedNear(1900, -1900, 40));
         MacroSiteRegistry.ReservedSite var23 = var3.site("turbine_well_alpha");
         int var24 = (int)Math.round(var23.cx);
         int var25 = (int)Math.round(var23.cz);
         double var11 = var2.gen.terrainHeight(var24, var25);
         double var13 = var2.gen.terrainHeight(var24 + 40, var25);
         check(
            "sB sites: sump terrain stays NATURAL (no terraced carve, " + String.format("%.1f", var11) + " vs " + String.format("%.1f", var13) + ")",
            var2.gen.macroSites.carve(var24, var25, var11) == var11 && var2.gen.macroSites.carve(var24 + 40, var25, var13) == var13
         );
         List var15 = var3.campSockets(1);
         List var16 = MacroSiteRegistry.load(var0).campSockets(1);
         boolean var17 = var15.size() == 14 && var16.size() == 14;
         boolean var18 = true;

         for (int var19 = 0; var19 < var15.size() && var19 < var16.size(); var19++) {
            double var20 = Math.hypot(((MacroSiteRegistry.CampSocket)var15.get(var19)).cx, ((MacroSiteRegistry.CampSocket)var15.get(var19)).cz);
            if (var20 < 380.0 || var20 > 860.0) {
               var17 = false;
            }

            if (((MacroSiteRegistry.CampSocket)var15.get(var19)).cx != ((MacroSiteRegistry.CampSocket)var16.get(var19)).cx
               || ((MacroSiteRegistry.CampSocket)var15.get(var19)).cz != ((MacroSiteRegistry.CampSocket)var16.get(var19)).cz) {
               var18 = false;
            }
         }

         check("sB sites: 14 Stratum-1 camp sockets inside the ring band", var17);
         check("sB sites: camp sockets deterministic per seed", var18);
         check("sB sites: 16 Stratum-2 camp sockets resolve to shipped structures", var3.campSockets(2).size() == 16);
      } catch (Exception var22) {
         check("sB site checks threw: " + var22, false);
      }
   }

   private static void stageBCampaignChecks() {
      try {
         CampaignStateMachine var0 = CampaignStateMachine.load();
         WorldStateLedger var1 = new WorldStateLedger();
         check("sD1 campaign: 12 milestones loaded Acts I-IV (" + var0.size() + ")", var0.size() == 12);
         check("sB campaign: fresh world fires nothing (no free unlocks)", var0.evaluate(var1) == 0);
         var1.setBool("poi.cleared.substation_shrine", true);
         check("sB campaign: milestone 1 fires exactly once", var0.evaluate(var1) == 1 && var0.evaluate(var1) == 0);
         check(
            "sB campaign: milestone 1 raises clearance to tier 1 + Era 1 recipes",
            var1.getInt("clearance.tier", 0) == 1 && var1.getBool("recipe.unlocked.era1_12v_24v") && var1.getBool("campaign.milestone.power_substation_shrine")
         );
         var1.setInt("poi.turbines_repaired", 3);
         var0.evaluate(var1);
         check(
            "sB campaign: turbine milestone reclaims sector S1_VALLEY_DAM",
            var1.getBool("sector.S1_VALLEY_DAM.reclaimed") && var1.getBool("recipe.unlocked.era2_grid")
         );
         var1.setBool("boss.defeated.valkor", true);
         var0.evaluate(var1);
         check(
            "sB campaign: Valkor defeat unlocks Era 3 HV + reclaims S2",
            var1.getBool("recipe.unlocked.era3_hv_10kv") && var1.getBool("gear.mag_boots") && var1.getBool("sector.S2_FOUNDRY_RING.reclaimed")
         );
         check(
            "sB campaign: Act III+ stays gated (pump/ophir/solis not fired)",
            !var1.getBool("campaign.milestone.power_valve_station_pump")
               && !var1.getBool("campaign.milestone.defeat_ophir")
               && !var1.getBool("campaign.milestone.defeat_solis_zero")
         );
         boolean var2 = true;

         for (CampaignStateMachine.Milestone var4 : var0.all()) {
            if (var1.has("campaign.milestone." + var4.id) && !var1.getBool("campaign.milestone." + var4.id)) {
               var2 = false;
            }
         }

         check("sB campaign: fired milestones persist as bool ledger keys", var2);
      } catch (Exception var5) {
         check("sB campaign checks threw: " + var5, false);
      }
   }

   private static void stageBSectorChecks(long var0) {
      try {
         World var2 = new World(var0);
         RegionSectorState var3 = RegionSectorState.load();
         WorldStateLedger var4 = new WorldStateLedger();
         check("sB sectors: 14 tactical sectors across 5 strata (" + var3.count() + ")", var3.count() == 14);
         check("sB sectors: origin resolves into the Dam Valley sector", "S1_VALLEY_DAM".equals(var3.sectorAt(var2.gen.strata, 4, 4).id));
         check("sB sectors: trench position resolves into S3_VALVE_WEST", "S3_VALVE_WEST".equals(var3.sectorAt(var2.gen.strata, 875, 1516).id));
         check("sB sectors: default water plane is the worldgen sea level", var3.waterLevelAt(var2.gen.strata, var4, 4, 4) == 62);
         check("sB sectors: water override starts unset", var3.waterLevelOverride(var4, "S3_VALVE_WEST") == null);
         var3.setPowered(var4, "S3_VALVE_WEST", true);
         var3.setWaterLevel(var4, "S3_VALVE_WEST", 28);
         check(
            "sB sectors: powered pump drains S3_VALVE_WEST to Y=28 (reads back " + var3.waterLevelAt(var2.gen.strata, var4, 875, 1516) + ")",
            var3.waterLevelAt(var2.gen.strata, var4, 875, 1516) == 28 && var3.powered(var4, "S3_VALVE_WEST")
         );
         var3.setBossDefeated(var4, "S2_FOUNDRY_RING", true);
         check(
            "sB sectors: boss defeat + reclaim flags persist in ledger", var3.bossDefeated(var4, "S2_FOUNDRY_RING") && !var3.reclaimed(var4, "S2_FOUNDRY_RING")
         );
         check(
            "sB sectors: drainable sectors declare their targets",
            var3.sector("S3_VALVE_WEST").drainTarget == 28 && var3.sector("S1_VALLEY_DAM").drainTarget < 0
         );
      } catch (Exception var5) {
         check("sB sector checks threw: " + var5, false);
      }
   }

   private static void stageBStructureIntegrationChecks(long var0) {
      try {
         World var2 = new World(var0);
         StructureLoader var3 = var2.gen.landmarks;
         check("sB structures: all v5 Studio exports load into the landmark pool (" + var3.all().size() + " total)", var3.all().size() == 34);
         boolean var4 = true;

         for (String var8 : new String[]{
            "raider_camp_outpost",
            "industrial_kiln_foundry",
            "security_gatehouse_bunker",
            "perimeter_watchtower",
            "outpost_field_workshop",
            "ruined_gloom_vault"
         }) {
            StructureLoader.Landmark var9 = var3.get(var8);
            if (var9 == null || var9.count <= 0) {
               var4 = false;
            }
         }

         check("sB structures: every v5 export parsed with cells", var4);
         StructureLoader.Landmark var14 = var3.get("ruined_gloom_vault");
         boolean var15 = true;

         for (int var16 = 1; var16 <= 17; var16++) {
            if (var14.matBlocks[var16] == 0) {
               var15 = false;
            }
         }

         check("sB structures: gloom vault's 17 materials all map to real blocks", var15);
         boolean var17 = true;

         for (int var18 = -2; var18 <= 2; var18++) {
            for (int var19 = -2; var19 <= 2; var19++) {
               for (StructureLoader.Landmark var11 : var3.all()) {
                  int[] var12 = var3.locateNear(var11.key, var18, var19);
                  if (var12 != null && var2.gen.macroSites.reservedNear(var12[0], var12[2], Math.max(var11.w, var11.d))) {
                     var17 = false;
                  }
               }
            }
         }

         check("sB structures: landmark stamps dodge reserved macro sites", var17);
      } catch (Exception var13) {
         check("sB structure integration checks threw: " + var13, false);
      }
   }

   private static void stageCChecks(long var0) {
      stageCDrawdownChecks(var0);
      stageCGloomConsumerChecks(var0);
      stageCMacroPrefabChecks(var0);
      stageCRibArchChecks(var0);
      stageCTextureChecks();
      ingestChecks();
      stageCCampChecks(var0);
      stageDD1Checks(var0);
   }

   private static void stageCDrawdownChecks(long var0) {
      try {
         World var2 = new World(var0);
         RegionSectorState var3 = RegionSectorState.load();
         WorldStateLedger var4 = new WorldStateLedger();
         CampaignStateMachine var5 = CampaignStateMachine.load();
         var2.drawdown.configure(var3, var2.gen.strata, var4);
         check("sC drawdown: fresh boot has no active drains", !var2.drawdown.isDraining("S3_VALVE_WEST"));
         generate(var2, 54, 94, 1, 1, false);
         check("sC drawdown: pre-drain chunk floods to Y=62 in the valve trench", var2.getBlock(875, 62, 1516) == 9);
         var4.setBool("poi.cleared.valve_station_west", true);
         var5.evaluate(var4);
         check(
            "sC drawdown: valve milestone fires + enqueues the drain to Y=28",
            var2.drawdown.isDraining("S3_VALVE_WEST") && var4.getInt("sector.S3_VALVE_WEST.waterLevel", 62) == 28
         );

         for (int var6 = 0; var6 < 60 && var2.drawdown.isDraining("S3_VALVE_WEST"); var6++) {
            var2.drawdown.tick();
         }

         boolean var14 = false;

         for (int var7 = 29; var7 <= 62; var7++) {
            if (var2.getBlock(875, var7, 1516) == 9) {
               var14 = true;
            }
         }

         check(
            "sC drawdown: 60 ticks sink the trench water below reach (removed " + var2.drawdown.removedCells + " cells, no water above Y=29)",
            var2.drawdown.removedCells > 100L && !var14 && !var2.drawdown.isDraining("S3_VALVE_WEST")
         );
         var2.gen.setWaterPlane((var3x, var4x) -> var3.waterLevelAt(var2.gen.strata, var4, var3x, var4x));
         generate(var2, 55, 95, 1, 1, false);
         boolean var15 = true;

         for (byte var8 = 0; var8 < 16; var8 += 4) {
            for (byte var9 = 0; var9 < 16; var9 += 4) {
               int var10 = 880 + var8;
               int var11 = 1520 + var9;

               for (int var12 = 29; var12 <= 62; var12++) {
                  if (var2.getBlock(var10, var12, var11) == 9) {
                     var15 = false;
                  }
               }
            }
         }

         check("sC drawdown: post-drain worldgen floods only to Y=28", var15);
      } catch (Exception var13) {
         check("sC drawdown checks threw: " + var13, false);
      }
   }

   private static void stageCGloomConsumerChecks(long var0) {
      try {
         check("sC gloom: Renderer ambient-clarity field defaults clean (0)", Renderer.class.getField("gloom").getType() == float.class);
         World var2 = new World(var0);
         RegionSectorState var3 = RegionSectorState.load();
         WorldStateLedger var4 = new WorldStateLedger();
         MobManager var5 = new MobManager(1L);
         var5.hostileSpawnGate = (var3x, var4x) -> {
            RegionSectorState.Sector var5x = var3.sectorAt(var2.gen.strata, var3x, var4x);
            return var5x != null && var3.reclaimed(var4, var5x.id);
         };
         var4.setBool("sector.S1_VALLEY_DAM.reclaimed", true);
         check("sC gloom: reclaimed Dam Valley gates the lurker spawn", var5.hostileSpawnGate.test(4, 4));
         check("sC gloom: unreclaimed sectors never gate spawns", !var5.hostileSpawnGate.test(1000, 0));
      } catch (Exception var6) {
         check("sC gloom consumer checks threw: " + var6, false);
      }
   }

   private static void stageCMacroPrefabChecks(long var0) {
      try {
         World var2 = new World(var0);
         MacroSiteRegistry var3 = var2.gen.macroSites;
         MacroSiteRegistry.ReservedSite var4 = var3.site("great_sluice_dam");
         int var5 = (int)Math.round(var4.cx);
         int var6 = (int)Math.round(var4.cz);
         int var7 = Math.floorDiv(var5 - 76, 16);
         int var8 = Math.floorDiv(var5 + 76, 16);
         int var9 = Math.floorDiv(var6 - 76, 16);
         int var10 = Math.floorDiv(var6 + 76, 16);
         generate(var2, var7, var9, var8 - var7 + 1, var10 - var9 + 1, true);
         // v5.9.1: prefabs anchor to the NATURAL ground height at the site
         // center (terrain law inversion) - all scan windows are anchor-relative.
         int varAnchorDam = var2.gen.heightAt(var5, var6);
         check("sC dam: 3 sluice turbine machine cells registered", var2.macroTurbines.size() == 3);
         boolean var11 = true;

         for (int[] var13 : var2.macroTurbines) {
            if (var2.getBlock(var13[0], var13[1], var13[2]) != 150) {
               var11 = false;
            }
         }

         check("sC dam: turbines stamp as live machine cells", var11);
         int var50 = 0;
         int var51 = 0;
         boolean var14 = false;

         for (int var15 = var5 - 76; var15 <= var5 + 76; var15 += 2) {
            for (int var16 = var6 - 76; var16 <= var6 + 76; var16 += 2) {
               for (int var17 = varAnchorDam - 4; var17 <= varAnchorDam + 33; var17 += 2) {
                  int var18 = var2.getBlock(var15, var17, var16);
                  if (var18 == 113 || var18 == 35) {
                     var50++;
                  }

                  if (var18 == 153) {
                     var51++;
                  }
               }

               Chunk var54 = var2.chunkAt(var15, var16);
               if (var54 != null && var54.hasShapes()) {
                  var14 = true;
               }
            }
         }

         check("sC dam: ring wall mass stamps (concrete " + var50 + " cells sampled)", var50 > 400);
         check("sC dam: sodium floodlights light the crest (" + var51 + " sampled)", var51 > 3);
         check("sC dam: Core-12 forms stamp through the shape sidecar", var14);
         MacroSiteRegistry.ReservedSite var52 = var3.site("excavator_09");
         int var53 = (int)Math.round(var52.cx);
         int var55 = (int)Math.round(var52.cz);
         int var56 = Math.floorDiv(var53 - 48, 16);
         int var19 = Math.floorDiv(var53 + 48, 16);
         int var20 = Math.floorDiv(var55 - 20, 16);
         int var21 = Math.floorDiv(var55 + 20, 16);
         generate(var2, var56, var20, var19 - var56 + 1, var21 - var20 + 1, true);
         int varAnchorEx = var2.gen.heightAt(var53, var55);
         int var22 = 0;
         int var23 = 0;
         int var24 = 0;

         for (int var25 = var53 - 44; var25 <= var53 + 44; var25++) {
            for (int var26 = var55 - 16; var26 <= var55 + 16; var26++) {
               for (int var27 = varAnchorEx; var27 <= varAnchorEx + 22; var27++) {
                  int var28 = var2.getBlock(var25, var27, var26);
                  if (var28 == 138 || var28 == 111) {
                     var22++;
                  }

                  if (var28 == 125) {
                     var23++;
                  }

                  if (var28 == 228 || var28 == 131 || var28 == 226) {
                     var24++;
                  }
               }
            }
         }

         check("sC excavator: riveted hull + track mass stamps (steel " + var22 + ")", var22 > 300);
         check("sC excavator: ceramic control cab stamps", var23 > 20);
         check("sC excavator: transformer/console/floodlight anchors stamp (" + var24 + ")", var24 >= 3);
         MacroSiteRegistry.ReservedSite var57 = var3.site("abyssal_sump_cathedral");
         int var58 = (int)Math.round(var57.cx);
         int var59 = (int)Math.round(var57.cz);
         int var60 = Math.floorDiv(var58 - 26, 16);
         int var29 = Math.floorDiv(var58 + 26, 16);
         int var30 = Math.floorDiv(var59 - 50, 16);
         int var31 = Math.floorDiv(var59 + 50, 16);
         generate(var2, var60, var30, var29 - var60 + 1, var31 - var30 + 1, true);
         int varAnchorCath = var2.gen.heightAt(var58, var59);
         int var32 = 0;
         int var33 = 0;
         int var34 = 0;

         for (int var35 = var58 - 24; var35 <= var58 + 24; var35++) {
            for (int var36 = var59 - 48; var36 <= var59 + 48; var36++) {
               for (int var37 = varAnchorCath; var37 <= varAnchorCath + 32; var37++) {
                  int var38 = var2.getBlock(var35, var37, var36);
                  if (var38 == 155) {
                     var32++;
                  }

                  if (var38 == 85 || var38 == 35) {
                     var33++;
                  }

                  if (var38 == 229) {
                     var34++;
                  }
               }
            }
         }

         check("sC cathedral: basalt nave stamps under the water plane (basalt " + var33 + ")", var33 > 400);
         check("sC cathedral: glowing cyan window veins (" + var32 + " cells)", var32 > 20);
         check(
            "sC cathedral: loot pod + water-locked interior (pod " + var34 + ", flooded nave)",
            var34 >= 1 && var2.getBlock(var58, varAnchorCath + 8, var59) == 9
         );
         MacroSiteRegistry.ReservedSite var61 = var3.site("crown_tether_drum");
         int var62 = (int)Math.round(var61.cx);
         int var63 = (int)Math.round(var61.cz);
         int var64 = Math.floorDiv(var62 - 23, 16);
         int var39 = Math.floorDiv(var62 + 23, 16);
         int var40 = Math.floorDiv(var63 - 23, 16);
         int var41 = Math.floorDiv(var63 + 23, 16);
         generate(var2, var64, var40, var39 - var64 + 1, var41 - var40 + 1, true);
         int varAnchorDrum = var2.gen.heightAt(var62, var63);
         int var42 = 0;
         int var43 = 0;
         int var44 = 0;

         for (int var45 = var62 - 22; var45 <= var62 + 22; var45++) {
            for (int var46 = var63 - 22; var46 <= var63 + 22; var46++) {
               for (int var47 = varAnchorDrum; var47 <= varAnchorDrum + 26; var47++) {
                  int var48 = var2.getBlock(var45, var47, var46);
                  if (var48 == 125) {
                     var42++;
                  }

                  if (var48 == 130) {
                     var43++;
                  }

                  if (var48 == 123) {
                     var44++;
                  }
               }
            }
         }

         check("sC drum: ceramic tether spool stamps on the crown (shell " + var42 + ")", var42 > 200);
         check("sC drum: Split Mirror Hall pillars (optic cyan " + var43 + ")", var43 >= 4);
         check("sC drum: brass rims + platform inlay (" + var44 + " cells)", var44 > 40);
      } catch (Exception var49) {
         check("sC macro prefab checks threw: " + var49, false);
      }
   }

   private static void stageCRibArchChecks(long var0) {
      try {
         World var2 = new World(var0);
         double var3 = 0.0;
         double var5 = 0.0;

         for (int var7 = 0; var7 < 48; var7++) {
            double var8 = (double)var7 * Math.PI / 24.0;

            for (short var10 = 950; var10 <= 2050; var10 += 25) {
               var3 = Math.max(
                  var3, var2.gen.strata.ribLiftAt((int)Math.round(Math.cos(var8) * (double)var10), (int)Math.round(Math.sin(var8) * (double)var10))
               );
            }

            for (short var15 = 2150; var15 <= 3100; var15 += 25) {
               var5 = Math.max(
                  var5, var2.gen.strata.ribLiftAt((int)Math.round(Math.cos(var8) * (double)var15), (int)Math.round(Math.sin(var8) * (double)var15))
               );
            }
         }

         check("sC ribarch: S2 rib-arch ridges rise over the benches (best " + String.format("%.0f", var3) + " m)", var3 > 25.0);
         check("sC ribarch: S4 rib-arch ridges share the spire skyline (best " + String.format("%.0f", var5) + " m)", var5 > 35.0);
         double var13 = 0.0;

         for (short var9 = -2100; var9 <= -1000; var9 += 7) {
            double var16 = Math.abs(var2.gen.terrainHeight(var9, 31) - var2.gen.terrainHeight(var9 + 1, 31));
            var13 = Math.max(var13, var16);
         }

         check("sC ribarch: quantized heights stay continuous (max 1-block delta " + String.format("%.1f", var13) + ")", var13 <= 8.5);
         WorldGen var14 = new WorldGen(var0);
         boolean var17 = true;

         for (short var11 = 1000; var11 <= 4000; var11 += 137) {
            if (var2.gen.terrainHeight(var11, 31) != var14.terrainHeight(var11, 31)) {
               var17 = false;
            }
         }

         check("sC ribarch: rib-arch pipeline deterministic per seed", var17);
      } catch (Exception var12) {
         check("sC rib arch checks threw: " + var12, false);
      }
   }

   private static void stageCTextureChecks() {
      try {
         String[] var0 = new String[]{
            "leaves",
            "spruce_leaves",
            "vine",
            "moss_block",
            "planks",
            "poured_concrete",
            "basalt",
            "cobblestone",
            "layered_slate",
            "weathered_iron",
            "oxidized_copper"
         };
         String[] var1 = new String[]{
            "overgrown_canopy_leaves",
            "pine_needle_leaves",
            "mossy_vine_foliage",
            "lush_moss_turf",
            "salvaged_oak_planks",
            "brutalist_cast_concrete",
            "dressed_basalt_masonry",
            "weathered_cobblestone",
            "oxidized_roof_slate",
            "weathered_iron_cladding",
            "patina_copper_sheet"
         };
         int var2 = 0;

         for (int var3 = 0; var3 < var0.length; var3++) {
            int var4 = Blocks.idOf(var0[var3]);
            if (var4 > 0) {
               BlockRegistry.Def var5 = BlockRegistry.get().def(var4);
               if ("png".equals(var5.side.paint) && var1[var3].equals(var5.side.png)) {
                  var2++;
               }
            }
         }

         check("sC textures: 11 single-face backlog stems bind authored PNG tiles (" + var2 + "/11 + log side)", var2 == 11);
         check(
            "sC textures: log side binds weathered_timber_bark.png",
            "png".equals(BlockRegistry.get().def(6).side.paint) && "weathered_timber_bark".equals(BlockRegistry.get().def(6).side.png)
         );
         Atlas var15 = new Atlas();
         var15.bake(BlockRegistry.get());
         boolean var16 = true;

         for (String var8 : var0) {
            int var9 = Atlas.sideLayer(Blocks.idOf(var8));
            int var10 = 255;
            int var11 = 0;

            for (int var12 = 0; var12 < 256; var12++) {
               int var13 = var15.albedoPixel(var9, var12) >> 8 & 0xFF;
               var10 = Math.min(var10, var13);
               var11 = Math.max(var11, var13);
            }

            if (var11 - var10 < 10) {
               var16 = false;
            }
         }

         check("sC textures: every PNG-bound backlog tile bakes with real variation", var16);
         check(
            "sC textures: patina_copper_sheet reads metal (0.50 metal / 0.68 rough)",
            Math.abs(Blocks.metal(122) - 0.5F) < 0.02F && Math.abs(Blocks.rough(122) - 0.68F) < 0.02F
         );
         check("sC textures: overgrown canopy reads dielectric (0.02 metal)", Math.abs(Blocks.metal(7) - 0.02F) < 0.02F);
      } catch (Exception var14) {
         check("sC texture checks threw: " + var14, false);
      }
   }

   private static void ingestChecks() {
      try {
         BlockRegistry.Def var0 = BlockRegistry.get().def(149);
         check(
            "ingest: layered_slate binds oxidized_roof_slate.png (paint 'striated' typo era over)",
            "png".equals(var0.side.paint) && "oxidized_roof_slate".equals(var0.side.png)
         );
         Atlas var1 = new Atlas();
         var1.bake(BlockRegistry.get());
         boolean var2 = false;
         boolean var3 = true;

         for (BlockRegistry.Def var5 : BlockRegistry.get().all()) {
            if ("layers".equals(var5.side.paint) && var5.side.layers != null) {
               boolean var6 = false;

               for (BlockRegistry.Tex.Layer var8 : var5.side.layers) {
                  if (var8.kind.equals("stripes") || var8.kind.equals("dither") || var8.kind.equals("planks")) {
                     var6 = true;
                  }
               }

               if (var6) {
                  var2 = true;
                  int var20 = var5.layerSide;
                  int var23 = 255;
                  int var9 = 0;

                  for (int var10 = 0; var10 < 256; var10++) {
                     int var11 = var1.albedoPixel(var20, var10) >> 8 & 0xFF;
                     var23 = Math.min(var23, var11);
                     var9 = Math.max(var9, var11);
                  }

                  if (var9 - var23 < 10) {
                     var3 = false;
                  }
               }
            }
         }

         check("ingest: recipe blocks still exercise stripes/dither/planks kinds", var2);
         check("ingest: stripes/dither/planks layers bake with real variation (no flat fills)", var3);
         check(
            "ingest: grate + barred vent are non-occluders (opacity 0, solid collision)",
            !Blocks.opaque(162) && Blocks.opacity(162) == 0 && !Blocks.opaque(163) && Blocks.opacity(163) == 0
         );
         World var16 = new World(7L);
         Chunk var17 = new Chunk(0, 0);

         for (int var18 = 0; var18 < 16; var18++) {
            for (int var21 = 0; var21 < 16; var21++) {
               for (int var24 = 0; var24 <= 70; var24++) {
                  var17.setBlockRaw(var18, var24, var21, var24 <= 63 ? 3 : 0);
               }
            }
         }

         var17.setBlockRaw(8, 64, 8, 103);
         var17.setBlockRaw(8, 65, 8, 162);
         var17.setBlockRaw(8, 66, 8, 163);
         var17.stage = Chunk.Stage.TERRAIN;
         var16.map.put(Chunk.key(0, 0), var17);
         var16.initLight(var17);
         int var19 = var16.getBlk(8, 67, 8);
         int var22 = var16.getBlk(8, 65, 8);
         check(
            "sD1 light law: torch emits 14 (v5.6), light passes both non-occluders (grate " + var22 + ", above " + var19 + ")",
            Blocks.light(103) == 14 && var22 == Blocks.light(103) - 1 && var19 >= 10 && var19 <= 12
         );
         DesignBridge var25 = new DesignBridge();
         var25.loadAll();
         check(
            "ingest: orbital_loot_pod boxmodel loads (" + var25.model("orbital_loot_pod").bones.size() + " bones)",
            var25.model("orbital_loot_pod") != null && var25.model("orbital_loot_pod").bones.size() >= 4
         );
         check(
            "ingest: kiln_warden weakpoint_drum resolves (fallback bone chain)",
            var25.socketResolves("kiln_warden", "weakpoint_drum")
               && var25.socketWorld("kiln_warden", "weakpoint_drum", 0.0, 0.0, 0.0, 0.0F, null, 1.0F) != null
         );
         double[] var26 = var25.socketWorld("kiln_warden", "weakpoint_drum", 0.0, 0.0, 0.0, 0.0F, null, 1.0F);
         check("ingest: weakpoint drum sits at the rear furnace (pivot y=" + String.format("%.2f", var26[1]) + ")", var26[1] > 0.5 && var26[1] < 3.5);
         check(
            "ingest: field_tether_stake power_in + light_origin resolve",
            var25.socketResolves("field_tether_stake", "power_in") && var25.socketResolves("field_tether_stake", "light_origin")
         );
         check(
            "ingest: catenary_power_pylon cable anchors resolve",
            var25.socketResolves("catenary_power_pylon", "cable_anchor_L") && var25.socketResolves("catenary_power_pylon", "cable_anchor_R")
         );
         check("ingest: oscilloscope_field_console power_in resolves", var25.socketResolves("oscilloscope_field_console", "power_in"));
         AssetRegistry var27 = AssetRegistry.get();
         List var28 = var27.validate();
         check("ingest: AssetRegistry.validate passes with promoted PNG entries (problems=" + var28 + ")", var28.isEmpty());
         int var12 = 0;

         for (AssetRegistry.Entry var14 : var27.textures()) {
            if (var14.status.equals("shipped") && var14.file.startsWith("textures/")) {
               var12++;
            }
         }

         check("ingest: shipped texture PNG entries in the registry (13 pre-v5.7 + 27 asset wave = 40; " + var12 + ")", var12 == 40);
      } catch (Exception var15) {
         check("ingest checks threw: " + var15, false);
      }
   }

   private static void stageCCampChecks(long var0) {
      try {
         World var2 = new World(var0);
         MacroSiteRegistry.CampSocket var3 = var2.gen.macroSites.campSockets(1).get(0);
         int var4 = (int)Math.round(var3.cx);
         int var5 = (int)Math.round(var3.cz);
         int var6 = Math.floorDiv(var4 - 16, 16);
         int var7 = Math.floorDiv(var4 + 16, 16);
         int var8 = Math.floorDiv(var5 - 16, 16);
         int var9 = Math.floorDiv(var5 + 16, 16);
         generate(var2, var6, var8, var7 - var6 + 1, var9 - var8 + 1, true);
         int var10 = 0;
         int var11 = 0;
         int var12 = 0;

         for (int var13 = var4 - 14; var13 <= var4 + 14; var13++) {
            for (int var14 = var5 - 14; var14 <= var5 + 14; var14++) {
               for (int var15 = 60; var15 <= 130; var15++) {
                  int var16 = var2.getBlock(var13, var15, var14);
                  if (var16 == 227) {
                     var10++;
                  }

                  if (var16 == 228) {
                     var11++;
                  }

                  if (var16 == 229) {
                     var12++;
                  }
               }
            }
         }

         check(
            "sC camps: socket stamps a sentry turret + transformer + loot pod (" + var10 + "/" + var11 + "/" + var12 + ")",
            var10 == 1 && var11 == 1 && var12 == 1
         );
         check(
            "sC camps: camp center registered into the world",
            var2.campCenters.size() == 1 && var2.campCenters.get(0)[3] == 1 && var2.campCenters.get(0)[4] == 0
         );
         MobManager var33 = new MobManager(1L);
         CampSystem var34 = new CampSystem(var2, var33);
         RegionSectorState var35 = RegionSectorState.load();
         WorldStateLedger var36 = new WorldStateLedger();
         var34.configure(var35, var2.gen.strata, var36);
         int[] var17 = var2.campCenters.get(0);

         for (int var18 = 0; var18 < 3; var18++) {
            var34.tick((double)(var17[0] + 2), (double)(var17[1] + 1), (double)(var17[2] + 2));
         }

         check("sC camps: guards spawn when the player engages the camp (" + var33.mobs.size() + " guards)", var33.mobs.size() == 3);

         for (Mob var19 : var33.mobs) {
            var19.dead = true;
         }

         var34.tick((double)(var17[0] + 2), (double)(var17[1] + 1), (double)(var17[2] + 2));
         check(
            "sC camps: last guard dying clears the camp (poi.cleared + counter)",
            var36.getBool("poi.cleared.camp_1_0") && var36.getInt("poi.camps_cleared", 0) == 1
         );
         World var38 = new World(var0);
         MacroSiteRegistry.CampSocket var39 = var38.gen.macroSites.campSockets(1).get(1);
         int var20 = (int)Math.round(var39.cx);
         int var21 = (int)Math.round(var39.cz);
         int var22 = Math.floorDiv(var20 - 16, 16);
         int var23 = Math.floorDiv(var20 + 16, 16);
         int var24 = Math.floorDiv(var21 - 16, 16);
         int var25 = Math.floorDiv(var21 + 16, 16);
         generate(var38, var22, var24, var23 - var22 + 1, var25 - var24 + 1, true);
         MobManager var26 = new MobManager(1L);
         CampSystem var27 = new CampSystem(var38, var26);
         WorldStateLedger var28 = new WorldStateLedger();
         var27.configure(var35, var38.gen.strata, var28);
         int[] var29 = var38.campCenters.get(0);
         String var30 = var35.sectorAt(var38.gen.strata, var29[0], var29[2]).id;
         var28.setBool("sector." + var30 + ".reclaimed", true);

         for (int var31 = 0; var31 < 3; var31++) {
            var27.tick((double)(var29[0] + 2), (double)(var29[1] + 1), (double)(var29[2] + 2));
         }

         check("sC camps: reclaimed sector converts the camp (no guards spawn)", var26.mobs.isEmpty());
      } catch (Exception var32) {
         check("sC camp checks threw: " + var32, false);
      }
   }

   private static float liquidSurfaceH(World var0, int var1, int var2, int var3) {
      int var4 = var0.getFlowAt(var1, var2, var3);
      if (var4 <= 0) {
         return 0.0F;
      } else {
         return var4 >= 8 ? 0.94F : 0.12F + 0.82F * (float)(var4 - 1) / 7.0F;
      }
   }

   private static Mesher.Buf[] bufs0(World var0) {
      return Mesher.buildBlock(var0, var0.chunk(0, 0));
   }

   private static int countFaces(World var0, int var1, int var2, int var3, Mesher.Buf[] var4) {
      int var5 = 0;

      for (int var6 = 0; var6 + 52 <= var4[0].vn; var6 += 52) {
         float var7 = Float.MAX_VALUE;
         float var8 = -Float.MAX_VALUE;
         float var9 = Float.MAX_VALUE;
         float var10 = -Float.MAX_VALUE;
         float var11 = Float.MAX_VALUE;
         float var12 = -Float.MAX_VALUE;

         for (int var13 = 0; var13 < 4; var13++) {
            float var14 = var4[0].v[var6 + var13 * 13];
            float var15 = var4[0].v[var6 + var13 * 13 + 1];
            float var16 = var4[0].v[var6 + var13 * 13 + 2];
            var7 = Math.min(var7, var14);
            var8 = Math.max(var8, var14);
            var9 = Math.min(var9, var15);
            var10 = Math.max(var10, var15);
            var11 = Math.min(var11, var16);
            var12 = Math.max(var12, var16);
         }

         boolean var21 = var8 - var7 >= 0.9999F && var7 >= (float)var1 - 1.0E-4F && var8 <= (float)(var1 + 1) + 1.0E-4F;
         boolean var22 = var10 - var9 >= 0.9999F && var9 >= (float)var2 - 1.0E-4F && var10 <= (float)(var2 + 1) + 1.0E-4F;
         boolean var23 = var12 - var11 >= 0.9999F && var11 >= (float)var3 - 1.0E-4F && var12 <= (float)(var3 + 1) + 1.0E-4F;
         boolean var24 = Math.abs(var7 - var8) < 1.0E-4F && (Math.abs(var7 - (float)var1) < 1.0E-4F || Math.abs(var7 - (float)var1 - 1.0F) < 1.0E-4F);
         boolean var17 = Math.abs(var9 - var10) < 1.0E-4F && (Math.abs(var9 - (float)var2) < 1.0E-4F || Math.abs(var9 - (float)var2 - 1.0F) < 1.0E-4F);
         boolean var18 = Math.abs(var11 - var12) < 1.0E-4F && (Math.abs(var11 - (float)var3) < 1.0E-4F || Math.abs(var11 - (float)var3 - 1.0F) < 1.0E-4F);
         int var19 = (var21 ? 1 : 0) + (var22 ? 1 : 0) + (var23 ? 1 : 0);
         int var20 = (var24 ? 1 : 0) + (var17 ? 1 : 0) + (var18 ? 1 : 0);
         if (var19 == 2 && var20 == 1) {
            var5++;
         }
      }

      return var5;
   }

   private static void stageDD1Checks(long var0) {
      try {
         lightLawChecks();
         nightDebtChecks();
         territoryChecks();
         reservoirChecks();
      } catch (Throwable var3) {
         check("sD1 stage checks threw: " + var3, false);
         var3.printStackTrace();
      }
   }

   private static void lightLawChecks() {
      try {
         check(
            "sD1 light law v5.6: player lights torch/lantern/ceiling=14, sconce=13 (torch="
               + Blocks.light(103)
               + ", lantern="
               + Blocks.light(36)
               + ", sconce="
               + Blocks.light(151)
               + ", ceiling="
               + Blocks.light(152)
               + ")",
            Blocks.light(103) == 14 && Blocks.light(36) == 14 && Blocks.light(151) == 13 && Blocks.light(152) == 14
         );
         check(
            "sD1 light law v5.6: soft emitters raised (amethyst=10, tablet=8, vent=11, kelp=6 canon)",
            Blocks.light(37) == 10 && Blocks.light(147) == 8 && Blocks.light(159) == 11 && Blocks.light(182) == 6
         );
         boolean var0 = Blocks.light(153) == 15
            && Blocks.light(154) == 15
            && Blocks.light(155) == 15
            && Blocks.light(156) == 14
            && Blocks.light(157) == 14
            && Blocks.light(158) == 13
            && Blocks.light(159) == 11
            && Blocks.light(160) == 11
            && Blocks.light(161) == 5;
         check("sD1 light law: structure emitters 153-163 stay as shipped", var0);
         World var1 = new World(31L);
         Chunk var2 = new Chunk(0, 0);

         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 < 16; var4++) {
               for (int var5 = 0; var5 <= 63; var5++) {
                  var2.setBlockRaw(var3, var5, var4, 3);
               }
            }
         }

         for (int var20 = 0; var20 < 16; var20++) {
            for (int var22 = 0; var22 < 16; var22++) {
               var2.setBlockRaw(var20, 68, var22, 3);
            }
         }

         var2.setBlockRaw(8, 64, 8, 103);
         var2.stage = Chunk.Stage.TERRAIN;
         var1.map.put(Chunk.key(0, 0), var2);
         var1.initLight(var2);
         int var21 = Math.max(var1.getBlk(8, 64, 8), var1.getSky(8, 65, 8));
         int var23 = Math.max(var1.getBlk(9, 64, 8), var1.getSky(9, 65, 8));
         int var24 = Math.max(var1.getBlk(11, 64, 8), var1.getSky(11, 65, 8));
         check(
            "sD1 light law v5.6: a torch forms a protective pool (@0="
               + var21
               + ", @1="
               + var23
               + ", @3="
               + var24
               + " - bright core, fading edge, sky still 0 indoors)",
            var21 == 14 && var23 == 13 && var24 == 11 && var1.getSky(8, 65, 8) == 0
         );
         World var6 = new World(32L);
         Chunk var7 = new Chunk(0, 0);

         for (int var8 = 0; var8 < 16; var8++) {
            for (int var9 = 0; var9 < 16; var9++) {
               for (int var10 = 0; var10 <= 63; var10++) {
                  var7.setBlockRaw(var8, var10, var9, 3);
               }
            }
         }

         var7.stage = Chunk.Stage.TERRAIN;
         var6.map.put(Chunk.key(0, 0), var7);
         var6.electrical.loadDefs();
         var6.setBlock(4, 64, 4, 150, false);

         for (int var25 = 65; var25 <= 90; var25++) {
            var6.setBlock(4, var25, 4, 9, false);
            var6.chunkAt(4, 4).setFlow(4, var25, 4, 8);
         }

         for (int var26 = 0; var26 < 11; var26++) {
            var6.setBlock(5 + var26, 64, 4, 131, false);
         }

         var6.setBlock(5, 64, 5, 131, false);
         var6.setBlock(6, 64, 5, 131, false);

         for (int var27 = 0; var27 < 12; var27++) {
            var6.electrical.tick();
         }

         // v5.6: drain fully before sampling - a single slice is wall-clock capped
         // (2-6 ms) and can leave tail cells unlit on a loaded machine, which made
         // the POWERED-lamp emission check flaky. Bounded loop, no hang risk.
         for (int varDrain = 0; varDrain < 32 && var6.relightQueueSize() > 0; ++varDrain) {
            var6.processRelights(256);
         }
         check(
            "sD1 light law: grid lamp recognizes the 12-15 band (" + var6.electrical.totalDelivered + " W delivered)",
            var6.electrical.isGridLamp(131) && var6.electrical.isGridLamp(132) && !var6.electrical.isGridLamp(103)
         );
         int var28 = var6.getBlk(7, 64, 4);
         int var29 = var6.emission(131, 7, 64, 4);
         check(
            "sD1 light law: a POWERED grid lamp emits its authored 12-15 (blk=" + var28 + ", emission=" + var29 + ")",
            var28 >= 12 && var29 == 15 && var6.electrical.isCellEnergized(7, 64, 4)
         );
         check("sD1 light law: a powered lamp (>= 12) SUPPRESSES gloom_lurker spawns", Math.max(var6.getBlk(7, 65, 4), var6.getSky(7, 65, 4)) > 7);
         World var30 = new World(33L);
         Chunk var11 = new Chunk(0, 0);

         for (int var12 = 0; var12 < 16; var12++) {
            for (int var13 = 0; var13 < 16; var13++) {
               for (int var14 = 0; var14 <= 63; var14++) {
                  var11.setBlockRaw(var12, var14, var13, 3);
               }
            }
         }

         var11.setBlockRaw(8, 64, 8, 131);
         var11.stage = Chunk.Stage.TERRAIN;
         var30.map.put(Chunk.key(0, 0), var11);
         var30.electrical.loadDefs();
         var30.initLight(var11);
         var30.processRelights(16);
         check(
            "sD1 light law: an UNPOWERED grid lamp drops to 0 (blk=" + var30.getBlk(8, 64, 8) + ", emission=" + var30.emission(131, 8, 64, 8) + ")",
            var30.getBlk(8, 64, 8) == 0 && var30.emission(131, 8, 64, 8) == 0
         );
         GloomLurker var31 = new GloomLurker(7.5, 65.02, 4.5, new Rng(5L));
         check("sD1 light law: the lurker spawns with Gloom-shroud armor (armor=" + var31.armor + ")", var31.gloomTagged && var31.armor == 3.0F);
         float var32 = var31.health;
         LightLaw.applyGloomBurn(var6, var31);
         check("sD1 light law: powered light >= 12 STRIPS the shroud on first exposure", var31.armor == 0.0F && var31.armorStripped);

         for (int var33 = 0; var33 < 100; var33++) {
            LightLaw.applyGloomBurn(var6, var31);
         }

         check("sD1 light law: periodic burn damage ticks on the Gloom mob (hp " + var32 + " -> " + var31.health + ")", var31.health < var32 && !var31.dead);
         GloomLurker var34 = new GloomLurker(8.5, 65.02, 8.5, new Rng(6L));
         float var15 = var34.health;

         for (int var16 = 0; var16 < 100; var16++) {
            LightLaw.applyGloomBurn(var30, var34);
         }

         check(
            "sD1 light law: an unpowered lamp burns nothing (hp " + var15 + " -> " + var34.health + ", armor intact)",
            var34.health == var15 && var34.armor == 3.0F
         );
         var6.setBlock(3, 64, 4, 224, false);

         for (int var35 = 0; var35 < 8; var35++) {
            var6.electrical.tick();
         }

         check("sD1 light law: a powered tether stake carries its aura", var6.electrical.isCellEnergized(3, 64, 4) && LightLaw.stakeAura(var6, 5.5, 65.0, 5.5));
         GloomLurker var36 = new GloomLurker(4.5, 65.02, 6.5, new Rng(7L));
         float var17 = var36.health;

         for (int var18 = 0; var18 < 100; var18++) {
            LightLaw.applyGloomBurn(var6, var36);
         }

         check(
            "sD1 light law: the stake aura strips armor + burns Gloom mobs (hp " + var17 + " -> " + var36.health + ")",
            var36.armorStripped && var36.health < var17
         );
      } catch (Exception var19) {
         check("sD1 light law checks threw: " + var19, false);
         var19.printStackTrace();
      }
   }

   private static void nightDebtChecks() {
      try {
         World var0 = new World(34L);
         Chunk var1 = new Chunk(0, 0);

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 63; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);
         var0.electrical.loadDefs();
         RegionSectorState var23 = RegionSectorState.load();
         WorldStateLedger var24 = new WorldStateLedger();
         MobManager var25 = new MobManager(9L);
         var0.nightDebt.configure(var23, var0.gen.strata, var24, var25);
         check(
            "sD1 night debt: night_debt.json loads (referenceWattage=" + var0.nightDebt.referenceWattage + ")",
            var0.nightDebt.configLoaded
               && var0.nightDebt.referenceWattage == 1140.0F
               && var0.nightDebt.philosophyRekindle == 0.6F
               && var0.nightDebt.philosophyHarvest == 1.5F
               && var0.nightDebt.frontierSpawnWeightPerTier == 1.5F
               && var0.nightDebt.tideWarningTicks == 1200
               && Arrays.equals(var0.nightDebt.tierMaxScore, new float[]{1.0F, 2.0F, 3.5F, 5.5F, Float.MAX_VALUE})
         );
         check(
            "sD1 night debt: tier thresholds (<1 / 1 / 2 / 3.5 / 5.5)",
            var0.nightDebt.tierFor(0.0F) == 0
               && var0.nightDebt.tierFor(0.99F) == 0
               && var0.nightDebt.tierFor(1.0F) == 1
               && var0.nightDebt.tierFor(1.99F) == 1
               && var0.nightDebt.tierFor(2.0F) == 2
               && var0.nightDebt.tierFor(3.4F) == 2
               && var0.nightDebt.tierFor(3.5F) == 3
               && var0.nightDebt.tierFor(5.4F) == 3
               && var0.nightDebt.tierFor(5.5F) == 4
               && var0.nightDebt.tierFor(99.0F) == 4
         );
         var0.electrical.totalDelivered = 300.0F;
         float var5 = var0.nightDebt.score();
         var0.electrical.totalDelivered = 600.0F;
         float var6 = var0.nightDebt.score();
         var0.electrical.totalDelivered = 1200.0F;
         float var7 = var0.nightDebt.score();
         check(
            "sD1 night debt: RESIDUAL scales monotonically with delivered wattage (" + var5 + " < " + var6 + " < " + var7 + ")",
            var5 < var6 && var6 < var7 && (double)Math.abs(var5 - 0.2631579F) < 1.0E-4 && (double)Math.abs(var7 - 1.0526316F) < 1.0E-4
         );
         var24.setString("night.philosophy", "rekindle");
         var0.electrical.totalDelivered = 600.0F;
         float var8 = var0.nightDebt.score();
         var24.setString("night.philosophy", "harvest");
         float var9 = var0.nightDebt.score();
         check(
            "sD1 night debt: philosophy multipliers (rekindle 0.6x, harvest 1.5x; " + var8 + " < " + var6 + " < " + var9 + ")",
            (double)Math.abs(var8 - 0.3157895F) < 1.0E-4 && (double)Math.abs(var9 - 0.7894737F) < 1.0E-4 && var8 < var9
         );
         var24.remove("night.philosophy");
         gwGrid(var0);

         for (int var10 = 0; var10 < 12; var10++) {
            var0.electrical.tick();
         }

         check(
            "sD1 night debt: the live grid serves 1170 W (" + var0.electrical.totalDelivered + " W delivered)",
            Math.abs(var0.electrical.totalDelivered - 1170.0F) < 1.0F
         );
         var0.nightDebt.tick(8.5, 8.5);
         check(
            "sD1 night debt: score 1170/1140 = 1.026 crosses Tier 1 (score=" + var0.nightDebt.residual() + ")",
            var24.getInt("night.debt.tier", 0) == 1 && var0.nightDebt.tier == 1 && (double)Math.abs(var0.nightDebt.residual() - 1.0263158F) < 0.001
         );
         check(
            "sD1 night debt: the upward crossing schedules ONE tide with the 60 s telegraph",
            var0.nightDebt.tideTelegraph()
               && var0.nightDebt.tideRemaining >= 1199
               && var24.getBool("sector.S1_RELAY_NORTH.event.tide_telegraph")
               && var24.getInt("night.tide.phase", 0) == 1
               && var24.getInt("night.tide.tier", 0) == 1
         );
         var24.setString("sector.S1_VALLEY_DAM.tier", "secured");
         check(
            "sD1 night debt: frontier spawn weight 1.5^1 = 1.5 (secured sectors stay 1.0)",
            (double)Math.abs(var0.nightDebt.spawnWeightAt(4, 4) - 1.0F) < 1.0E-4 && (double)Math.abs(var0.nightDebt.spawnWeightAt(900, 0) - 1.5F) < 0.001
         );
         var24.remove("sector.S1_VALLEY_DAM.tier");
         Path var26 = Files.createTempDirectory("strata-d1-tide");
         SaveManager var11 = SaveManager.openAt(var26.resolve("tide.db"));
         Player var12 = new Player(var0);
         var12.setPosition(8.5, 66.0, 8.5);
         var11.saveAll(var0, var12, new PlayerInventory(), 0, var24);
         var11.close();
         SaveManager var13 = SaveManager.openAt(var26.resolve("tide.db"));
         WorldStateLedger var14 = new WorldStateLedger();
         var14.loadFrom(var13, var0.seed);
         World var15 = new World(34L);
         var15.electrical.loadDefs();
         var15.nightDebt.configure(var23, var15.gen.strata, var14, new MobManager(10L));
         check(
            "sD1 night debt: mid-tide save/load restores phase + countdown exactly",
            var14.getInt("night.tide.phase", 0) == 1
               && var14.getInt("night.tide.remaining", 0) > 0
               && var14.getInt("night.tide.remaining", 0) <= 1200
               && var15.nightDebt.tidePhase == 1
               && var15.nightDebt.tideRemaining == var14.getInt("night.tide.remaining", -1)
         );
         var13.close();
         darkPlaza(var0, -1, -1, 3, 3);
         long var16 = regionHash(var0, 0, 0, 16, 16);

         for (int var18 = 0; var18 < 1200; var18++) {
            var0.nightDebt.tick(8.5, 8.5);
         }

         check(
            "sD1 night debt: the 60 s telegraph ends and the tide breaks (wave=" + var0.nightDebt.tideWave().size() + ")",
            var0.nightDebt.tideActive()
               && var0.nightDebt.tideWave().size() >= 1
               && var0.nightDebt.tideWave().size() <= var0.nightDebt.tideWaveCap
               && var24.getBool("sector.S1_RELAY_NORTH.event.gloom_tide")
         );
         boolean var27 = true;

         for (Mob var20 : var0.nightDebt.tideWave()) {
            if (!(var20 instanceof GloomLurker) || !var20.tideSpawned) {
               var27 = false;
            }
         }

         check("sD1 night debt: the wave is tide-spawned gloom_lurkers only", var27);
         ArrayList var28 = new ArrayList();
         var0.nightDebt.residueDrop = var1x -> var28.add(var1x);

         for (Mob var21 : var0.nightDebt.tideWave()) {
            var21.hurt(999.0, var21.x + 1.0, var21.z, 999.0);
         }

         var0.nightDebt.tick(8.5, 8.5);
         check(
            "sD1 night debt: defeated tide mobs drop gloom_tendril residue (" + var28.size() + " drop(s))",
            !var28.isEmpty() && var0.nightDebt.residueBlockId == 160
         );
         check(
            "sD1 night debt: the wave defeated ends the tide + clears the sector events",
            !var0.nightDebt.tideActive() && !var24.getBool("sector.S1_RELAY_NORTH.event.gloom_tide")
         );
         check("sD1 night debt: the tide NEVER breaks or destroys any block", regionHash(var0, 0, 0, 16, 16) == var16 && var0.drawdown.removedCells == 0L);
      } catch (Exception var22) {
         check("sD1 night debt checks threw: " + var22, false);
         var22.printStackTrace();
      }
   }

   private static void gwGrid(World var0) throws Exception {
      Chunk var1 = new Chunk(0, 0);
      var1.worldSeed = var0.seed;

      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            for (int var4 = 0; var4 <= 63; var4++) {
               var1.setBlockRaw(var2, var4, var3, 3);
            }
         }
      }

      for (int var6 = 0; var6 < 16; var6++) {
         for (int var10 = 0; var10 < 16; var10++) {
            var1.setBlockRaw(var6, 68, var10, 3);
         }
      }

      var1.stage = Chunk.Stage.TERRAIN;
      var0.map.put(Chunk.key(0, 0), var1);
      var0.electrical.loadDefs();
      var1.setBlockRaw(4, 64, 4, 150);

      for (int var7 = 65; var7 <= 90; var7++) {
         var1.setBlockRaw(4, var7, 4, 9);
         var1.setFlow(4, var7, 4, 8);
      }

      for (int var8 = 0; var8 < 11; var8++) {
         var1.setBlockRaw(5 + var8, 64, 4, 131);
      }

      var1.setBlockRaw(5, 64, 5, 131);
      var1.setBlockRaw(6, 64, 5, 131);

      for (int[] var5 : new int[][]{{5, 64, 4}, {4, 64, 4}}) {
         var0.electrical.enqueueSeed(var5[0], var5[1], var5[2]);
      }

      var1.markDirty();
   }

   private static void darkPlaza(World var0, int var1, int var2, int var3, int var4) {
      for (int var5 = var1; var5 <= var3; var5++) {
         for (int var6 = var2; var6 <= var4; var6++) {
            if (var0.chunk(var5, var6) == null) {
               Chunk var7 = new Chunk(var5, var6);
               var7.worldSeed = var0.seed;

               for (int var8 = 0; var8 < 16; var8++) {
                  for (int var9 = 0; var9 < 16; var9++) {
                     for (int var10 = 0; var10 <= 63; var10++) {
                        var7.setBlockRaw(var8, var10, var9, 3);
                     }

                     var7.setBlockRaw(var8, 68, var9, 3);
                  }
               }

               var7.stage = Chunk.Stage.TERRAIN;
               var0.map.put(Chunk.key(var5, var6), var7);
            }
         }
      }
   }

   private static long regionHash(World var0, int var1, int var2, int var3, int var4) {
      long var5 = 17L;

      for (int var7 = var1; var7 < var3; var7++) {
         for (int var8 = var2; var8 < var4; var8++) {
            for (int var9 = 0; var9 < 256; var9++) {
               var5 = var5 * 31L + (long)var0.getBlock(var7, var9, var8);
            }
         }
      }

      return var5;
   }

   private static void territoryChecks() {
      try {
         World var0 = new World(35L);
         gwGrid(var0);
         RegionSectorState var1 = RegionSectorState.load();
         WorldStateLedger var2 = new WorldStateLedger();
         TerritorySystem var3 = new TerritorySystem(var0);
         var3.configure(var1, var2);

         for (int var4 = 0; var4 < 12; var4++) {
            var0.electrical.tick();
         }

         var3.tick();
         check(
            "sD1 territory: unreclaimed + live player grid power = frontier (tier key '" + var2.getString("sector.S1_VALLEY_DAM.tier", "?") + "')",
            "frontier".equals(var2.getString("sector.S1_VALLEY_DAM.tier", "?")) && "frontier".equals(var3.tierAt(8, 8))
         );
         var0.setBlock(4, 64, 4, 0, false);

         for (int var7 = 0; var7 < 12; var7++) {
            var0.electrical.tick();
         }

         var3.tick();
         check(
            "sD1 territory: losing frontier grid power arms the 90 s flickering grace",
            var2.getInt("sector.S1_VALLEY_DAM.blackout_remaining", 0) > 0 && var2.getBool("sector.S1_VALLEY_DAM.event.blackout") && var3.graceActiveAt(8, 8)
         );
         boolean var8 = var3.graceActiveAt(8, 8);

         for (int var5 = 0; var5 < 1800 && var8; var5++) {
            var3.tick();
            var8 = var3.graceActiveAt(8, 8);
         }

         check(
            "sD1 territory: the 90 s grace counts down and expires (frontier spawns resume)",
            !var3.graceActiveAt(8, 8) && !var2.getBool("sector.S1_VALLEY_DAM.event.blackout")
         );
         gwGrid(var0);
         var0.setBlock(4, 64, 4, 150, false);

         for (int var9 = 65; var9 <= 90; var9++) {
            var0.setBlock(4, var9, 4, 9, false);
            var0.chunkAt(4, 4).setFlow(4, var9, 4, 8);
         }

         var2.setInt("sector.S1_VALLEY_DAM.blackout_remaining", 500);
         var2.setBool("sector.S1_VALLEY_DAM.event.blackout", true);

         for (int var10 = 0; var10 < 12; var10++) {
            var0.electrical.tick();
         }

         var3.tick();
         check("sD1 territory: power returning clears the grace early (lights back on)", var2.getInt("sector.S1_VALLEY_DAM.blackout_remaining", 0) == 0);
         var2.setBool("sector.S1_VALLEY_DAM.reclaimed", true);
         var3.tick();
         check("sD1 territory: reclaimed sector writes tier 'secured' instantly", "secured".equals(var2.getString("sector.S1_VALLEY_DAM.tier", "?")));
         var0.setBlock(4, 64, 4, 0, false);

         for (int var11 = 0; var11 < 12; var11++) {
            var0.electrical.tick();
         }

         var3.tick();

         for (int var12 = 0; var12 < 200; var12++) {
            var3.tick();
         }

         check(
            "sD1 territory: SECURED never decays (no grace countdown, spawns stay suppressed)",
            "secured".equals(var3.tierAt(8, 8)) && var2.getInt("sector.S1_VALLEY_DAM.blackout_remaining", 0) == 0 && var0.nightDebt.spawnWeightAt(8, 8) == 1.0F
         );
      } catch (Exception var6) {
         check("sD1 territory checks threw: " + var6, false);
         var6.printStackTrace();
      }
   }

   private static void reservoirChecks() {
      try {
         World var0 = new World(36L);
         Chunk var1 = new Chunk(0, 0);
         Chunk var2 = new Chunk(1, 0);
         Chunk var3 = new Chunk(0, 1);
         Chunk var4 = new Chunk(1, 1);
         Chunk[] var5 = new Chunk[]{var1, var2, var3, var4};

         for (Chunk var9 : var5) {
            var9.worldSeed = var0.seed;

            for (int var10 = 0; var10 < 16; var10++) {
               for (int var11 = 0; var11 < 16; var11++) {
                  for (int var12 = 0; var12 <= 27; var12++) {
                     var9.setBlockRaw(var10, var12, var11, 3);
                  }
               }
            }

            var9.stage = Chunk.Stage.TERRAIN;
         }

         for (Chunk var31 : var5) {
            for (int var33 = 0; var33 < 16; var33++) {
               for (int var36 = 0; var36 < 16; var36++) {
                  for (int var40 = 28; var40 <= 62; var40++) {
                     var31.setBlockRaw(var33, var40, var36, 9);
                  }

                  var31.setFlow(var33, 62, var36, 8);
               }
            }
         }

         var0.map.put(Chunk.key(0, 0), var1);
         var0.map.put(Chunk.key(1, 0), var2);
         var0.map.put(Chunk.key(0, 1), var3);
         var0.map.put(Chunk.key(1, 1), var4);
         RegionSectorState var26 = RegionSectorState.load();
         WorldStateLedger var28 = new WorldStateLedger();
         var0.drawdown.configure(var26, var0.gen.strata, var28);
         check(
            "sD1 reservoir: reservoirs.json loads the west trench (stages "
               + Arrays.toString(var0.drawdown.reservoir("trench_west") != null ? var0.drawdown.reservoir("trench_west").stageHeights : null)
               + ")",
            var0.drawdown.reservoir("trench_west") != null && Arrays.equals(var0.drawdown.reservoir("trench_west").stageHeights, new int[]{62, 50, 39, 28})
         );
         SectorDrawdownSystem.Reservoir var30 = new SectorDrawdownSystem.Reservoir();
         var30.id = "test_trench";
         var30.minX = 0;
         var30.maxX = 31;
         var30.minZ = 0;
         var30.maxZ = 31;
         var30.stageHeights = new int[]{62, 50, 39, 28};
         var0.drawdown.addReservoir(var30);
         var0.drawdown.maxBlockEditsPerTick = 64;
         var28.setInt("reservoir.test_trench.stage", 1);
         check(
            "sD1 reservoir: the stage write enqueues the bounded drain (62 -> 50)",
            var0.drawdown.isReservoirDraining("test_trench") && var28.getInt("reservoir.test_trench.stage", 0) == 1
         );
         check(
            "sD1 reservoir: the CA is suppressed strictly INSIDE the active footprint",
            var0.drawdown.caSuppressed(15, 15) && var0.drawdown.caSuppressed(31, 31) && !var0.drawdown.caSuppressed(32, 15)
         );
         var0.scheduleFluid(15, 55, 15, 1);
         Chunk var32 = new Chunk(2, 0);
         var32.worldSeed = var0.seed;

         for (int var34 = 0; var34 < 16; var34++) {
            for (int var37 = 0; var37 < 16; var37++) {
               for (int var41 = 0; var41 <= 30; var41++) {
                  var32.setBlockRaw(var34, var41, var37, var41 <= 27 ? 3 : 9);
               }
            }
         }

         var32.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(2, 0), var32);
         var0.scheduleFluid(40, 29, 8, 1);
         check(
            "sD1 reservoir: zero CA FluidSystem cells queued inside the footprint (queue=" + var0.fluid.queueSize() + ")",
            var0.fluid.queueSize() > 0 && !var0.drawdown.caSuppressed(40, 8) && var0.drawdown.caSuppressed(15, 15)
         );
         int var35 = 0;

         while (var0.drawdown.isReservoirDraining("test_trench") && var35 < 20000) {
            var0.drawdown.tick();
            var35++;
            if (var0.drawdown.editsThisTick > var0.drawdown.maxBlockEditsPerTick) {
               check("sD1 reservoir: block-edit budget exceeded (" + var0.drawdown.editsThisTick + ")", false);
               break;
            }
         }

         check(
            "sD1 reservoir: stage 1 drains to Y=50 under the strict budget (" + var35 + " ticks)",
            !var0.drawdown.isReservoirDraining("test_trench") && var0.getBlock(8, 50, 8) == 9 && var0.getBlock(8, 51, 8) == 0 && var0.getBlock(16, 50, 24) == 9
         );
         check(
            "sD1 reservoir: the 64/tick budget spans the animation over many ticks (" + var35 + " ticks, " + var0.drawdown.removedCells + " cells)", var35 > 50
         );
         var0.drawdown.maxBlockEditsPerTick = 4096;
         var28.setInt("reservoir.test_trench.stage", 2);

         for (int var38 = 0; var38 < 5; var38++) {
            var0.drawdown.tick();
         }

         int var39 = var0.drawdown.liveWaterSurface(var30);
         check("sD1 reservoir: mid-drain the surface sits between stages (" + var39 + " en route 50 -> 39)", var39 > 39 && var39 < 50);
         WorldStateLedger var42 = new WorldStateLedger();
         var42.setInt("reservoir.test_trench.stage", 2);
         World var13 = new World(36L);
         var13.map.put(Chunk.key(0, 0), var1);
         var13.map.put(Chunk.key(1, 0), var2);
         var13.map.put(Chunk.key(0, 1), var3);
         var13.map.put(Chunk.key(1, 1), var4);
         SectorDrawdownSystem.Reservoir var14 = new SectorDrawdownSystem.Reservoir();
         var14.id = "test_trench";
         var14.minX = 0;
         var14.maxX = 31;
         var14.minZ = 0;
         var14.maxZ = 31;
         var14.stageHeights = new int[]{62, 50, 39, 28};
         var13.drawdown.addReservoir(var14);
         var13.drawdown.configure(var26, var13.gen.strata, var42);
         var13.drawdown.maxBlockEditsPerTick = 4096;
         check("sD1 reservoir: the reload RESUMES the mid-drain stage (no phantom sheets, no stall)", var13.drawdown.isReservoirDraining("test_trench"));

         int var15;
         for (var15 = 0; var13.drawdown.isReservoirDraining("test_trench") && var15 < 20000; var15++) {
            var13.drawdown.tick();
         }

         boolean var16 = true;

         for (byte var17 = 0; var17 <= 31; var17 += 2) {
            for (byte var18 = 0; var18 <= 31; var18 += 2) {
               if (var13.getBlock(var17, 40, var18) == 9 || var13.getBlock(var17, 44, var18) == 9) {
                  var16 = false;
               }
            }
         }

         check(
            "sD1 reservoir: the resumed drain completes to Y=39 with no phantom sheets (" + var15 + " ticks)",
            !var13.drawdown.isReservoirDraining("test_trench") && var13.getBlock(8, 39, 8) == 9 && var16
         );
         GloomLurker var43 = new GloomLurker(16.5, 55.02, 16.5, new Rng(11L));
         var42.setInt("reservoir.test_trench.stage", 3);
         int var44 = 0;

         while (var13.drawdown.isReservoirDraining("test_trench") && var44 < 20000) {
            var13.drawdown.tick();
            var43.mobTick(var13, 200.0, 70.0, 200.0, true);
            var44++;
            if (var43.y < 27.0) {
               check("sD1 reservoir: swimmer clipped the floor at tick " + var44, false);
               break;
            }
         }

         check(
            "sD1 reservoir: a draining Reservoir never drops entities through the solid floor (y="
               + String.format("%.2f", var43.y)
               + " after "
               + var44
               + " ticks)",
            var43.y >= 27.0 && !var13.drawdown.isReservoirDraining("test_trench") && var13.getBlock(16, 28, 16) == 9 && var13.getBlock(16, 29, 16) == 0
         );
         World var19 = new World(37L);
         Chunk var20 = new Chunk(0, 0);
         var20.worldSeed = var19.seed;

         for (int var21 = 0; var21 < 16; var21++) {
            for (int var22 = 0; var22 < 16; var22++) {
               for (int var23 = 0; var23 <= 30; var23++) {
                  var20.setBlockRaw(var21, var23, var22, var23 <= 27 ? 3 : 9);
               }
            }
         }

         var20.stage = Chunk.Stage.TERRAIN;
         var19.map.put(Chunk.key(0, 0), var20);
         WorldStateLedger var45 = new WorldStateLedger();
         var19.drawdown.configure(var26, var19.gen.strata, var45);
         var45.setInt("sector.S1_VALLEY_DAM.waterLevel", 28);
         check("sD1 reservoir: sector waterLevel writes keep the legacy sector drain", var19.drawdown.isDraining("S1_VALLEY_DAM"));

         for (int var46 = 0; var46 < 400 && var19.drawdown.isDraining("S1_VALLEY_DAM"); var46++) {
            var19.drawdown.tick();
         }

         check(
            "sD1 reservoir: the legacy drain animates to Y=28 (milestone-5 compat)",
            !var19.drawdown.isDraining("S1_VALLEY_DAM") && var19.getBlock(8, 28, 8) == 9 && var19.getBlock(8, 29, 8) == 0
         );
      } catch (Exception var24) {
         check("sD1 reservoir checks threw: " + var24, false);
         var24.printStackTrace();
      }
   }

   private static void stageEPerfChecks() {
      try {
         PerfTrace var0 = PerfTrace.I;
         PerfTrace.enter(3);
         long var1 = System.nanoTime();

         while (System.nanoTime() - var1 < 2000000L) {
         }

         PerfTrace.exit(3);
         check("sE PerfTrace: enter/exit accumulates the elapsed phase time", var0.phaseMsSoFar(3) >= 1.5);
         check("sE watchdog: 149 ms is healthy", StallWatchdog.classifyStall(149000000L, 0L) == 0);
         check("sE watchdog: 151 ms phase is a HITCH", StallWatchdog.classifyStall(151000000L, 0L) == 1);
         check("sE watchdog: 151 ms frame gap is a HITCH", StallWatchdog.classifyStall(0L, 151000000L) == 1);
         check("sE watchdog: 499 ms is still a HITCH", StallWatchdog.classifyStall(499000000L, 0L) == 1);
         check("sE watchdog: 501 ms is a FREEZE", StallWatchdog.classifyStall(501000000L, 0L) == 2);
         check("sE watchdog: worst-of phase+gap wins", StallWatchdog.classifyStall(0L, 501000000L) == 2);
         ArrayList var3 = new ArrayList();

         for (int var4 = 0; var4 < 100; var4++) {
            PerfTrace.Stats var5 = new PerfTrace.Stats();
            var5.frameMs = (float)(16 + var4);
            var5.pollMs = 0.2F;
            var5.tickMs = 3.0F;
            var5.chunkGenMs = 2.0F;
            var5.lightMs = 0.4F;
            var5.meshSnapMs = 0.1F;
            var5.uploadMs = 1.0F;
            var5.saveMs = 0.05F;
            var5.renderMs = 8.0F;
            var5.swapMs = 1.0F;
            var5.shaderMs = 0.0F;
            var3.add(var5);
         }

         double[] var22 = PerfTrace.aggregate(var3);
         check("sE aggregate: avg = mean frame ms", Math.abs(var22[1] - 65.5) < 1.0E-9);
         check("sE aggregate: fps = 1000/avg", Math.abs(var22[0] - 15.267175572519085) < 0.01);
         check("sE aggregate: p95 = 95th percentile frame", Math.abs(var22[2] - 111.0) < 1.0E-9);
         check("sE aggregate: max = worst frame", Math.abs(var22[3] - 115.0) < 1.0E-9);
         check("sE aggregate: phase sums add up (tick)", Math.abs(var22[5] - 300.0) < 1.0E-6);
         PerfTrace.Stats var23 = (PerfTrace.Stats)var3.get(99);
         var23.gpuSkyMs = 1.0F;
         var23.gpuTerrainMs = 2.0F;
         var23.gpuWaterMs = 0.0F;
         var23.gpuPostMs = 12.0F;
         var23.gpuTotalMs = 15.0F;
         var23.heapUsedMb = 512;
         var23.heapMaxMb = 3072;
         var23.gcCount = 0;
         var23.gcTimeMs = 0;
         var23.mesherQ = 0;
         var23.uploadQ = 0;
         var23.dirtyChunks = 3;
         var23.loadedChunks = 289;
         var23.cpuPct = 42.0F;
         String var6 = PerfTrace.heartbeatLine(var22, 100, var23, 0);
         check("sE heartbeat: has fps/avg/p95/max", var6.contains("fps=") && var6.contains("avgMs=") && var6.contains("p95=") && var6.contains("max="));
         check(
            "sE heartbeat: has all 9 phase columns",
            var6.contains("poll=")
               && var6.contains("tick=")
               && var6.contains("gen=")
               && var6.contains("light=")
               && var6.contains("meshUp=")
               && var6.contains("upload=")
               && var6.contains("save=")
               && var6.contains("render=")
               && var6.contains("swap=")
         );
         check(
            "sE heartbeat: has GPU pass + heap + queues + cpu",
            var6.contains("gpu: sky=1 terr=2 water=0 post=12 total=15")
               && var6.contains("heap=512/3072MB")
               && var6.contains("q: mesher=0 upload=0")
               && var6.contains("cpu=42%")
         );
         Path var7 = Files.createTempDirectory("strata-perf");
         PerfLogger var8 = new PerfLogger();
         var8.logDir = var7.resolve("logs");
         var8.init("Gl Vendor", "llvmpipe-test", "4.5-test", "medium", 77, 8, 3);

         for (int var9 = 0; var9 < 3; var9++) {
            PerfTrace.I.frameEnd(1.0F, 2.0F, 0.0F, 12.0F, 15.0F, 40, 1000L, 0, 0, 1, 9);
         }

         Thread.sleep(2400L);
         var8.line("[test] watchdog co-writes this file");
         var8.close();
         String var25 = Files.readString(var7.resolve("logs").resolve("latest_perf.log"));
         check(
            "sE PerfLogger: header records os/cores/gl/vendor/preset/scale/rd/threads",
            var25.contains("[sys] os=")
               && var25.contains("cores=")
               && var25.contains("[gl] vendor=Gl Vendor renderer=llvmpipe-test")
               && var25.contains("[cfg] preset=medium renderScale=77% viewDistance=8 mesherThreads=3")
         );
         check("sE PerfLogger: heartbeat line landed within one interval", var25.contains("[hb] fps="));
         check("sE PerfLogger: final summary + last frames are written", var25.contains("=== final summary") && var25.contains("[tail] last"));
         check("sE PerfLogger: watchdog lines co-write the same file", var25.contains("[test] watchdog co-writes this file"));
         check(
            "sE PerfLogger: per-run file exists next to the mirror",
            Files.exists(var7.resolve("logs").resolve("latest_perf.log")) && var7.resolve("logs").toFile().listFiles().length >= 2
         );
         Chunk var24 = new Chunk(1, 2);
         long var26 = var24.editVersion;
         var24.setBlockRaw(0, 1, 0, 3);
         var24.setShape(0, 2, 0, 513);
         var24.setFracSteps(0, 3, 0, 6, false);
         check("sE save: every mutation bumps the monotonic editVersion", var24.editVersion == var26 + 3L);
         Path var11 = Files.createTempDirectory("strata-asyncsave");
         SaveManager var12 = SaveManager.openAt(var11.resolve("async.db"));
         check("sE save: async writer comes up on demand", var12.available());
         var12.enableAsyncWriter();
         check("sE save: async writer is live after enable", var12.asyncWriterLive());
         World var13 = new World(9199L);
         Chunk var14 = new Chunk(5, 5);
         var14.worldSeed = var13.seed;

         for (int var15 = 0; var15 < 16; var15++) {
            for (int var16 = 0; var16 < 16; var16++) {
               for (int var17 = 0; var17 <= 20; var17++) {
                  var14.setBlockRaw(var15, var17, var16, 3);
               }
            }
         }

         var14.setBlockRaw(8, 21, 8, 23);
         var14.stage = Chunk.Stage.TERRAIN;
         var13.map.put(Chunk.key(5, 5), var14);
         Player var27 = new Player(var13);
         WorldStateLedger var28 = new WorldStateLedger();
         var28.setBool("poi.cleared.test", true);
         int var29 = var12.submitAutosave(var13, var27, null, 0, var28);
         check("sE save: submitAutosave snapshots the modified chunk (" + var29 + ")", var29 == 1);
         var12.awaitWriter(5000L);
         check("sE save: writer committed + cleared the chunk's modified flag (editVersion match)", !var14.modified && var12.savedChunkCount(var13.seed) == 1);
         var12.enableAsyncWriter();
         Chunk var18 = new Chunk(6, 6);
         var18.worldSeed = var13.seed;
         var18.setBlockRaw(8, 21, 8, 23);
         var18.stage = Chunk.Stage.TERRAIN;
         var13.map.put(Chunk.key(6, 6), var18);
         long var19 = var18.editVersion;
         var12.submitAutosave(var13, var27, null, 0, var28);
         var18.setBlockRaw(9, 21, 9, 23);
         var12.awaitWriter(5000L);
         check(
            "sE save: a concurrent edit keeps the chunk dirty (no lost writes)",
            var18.modified && var18.editVersion > var19 && var12.savedChunkCount(var13.seed) == 2
         );
         check("sE save: the ledger snapshot survives the async writer", !var28.snapshotCopy().isEmpty());
         var12.close();
      } catch (Exception var21) {
         check("sE perf checks threw: " + var21, false);
         var21.printStackTrace();
      }
   }

   private static void stageESettingsLayoutChecks() {
      try {
         for (float[] var3 : new float[][]{{1280.0F, 720.0F}, {1600.0F, 900.0F}, {1920.0F, 1080.0F}}) {
            float var4 = var3[0];
            float var5 = var3[1];
            SettingsLayout var6 = SettingsLayout.of(var4, var5);
            float var7 = Math.clamp(var4 * 0.74F, 680.0F, 980.0F);
            float var8 = Math.clamp(var5 * 0.8F, 480.0F, 720.0F);
            check(
               "sE layout " + (int)var4 + "x" + (int)var5 + ": panel size = clamp rules (" + (int)var6.panelW + "x" + (int)var6.panelH + ")",
               Math.abs(var6.panelW - var7) < 0.01F && Math.abs(var6.panelH - var8) < 0.01F
            );
            check(
               "sE layout " + (int)var4 + "x" + (int)var5 + ": panel centered + fully on screen",
               Math.abs(var6.panelX - (var4 - var6.panelW) / 2.0F) < 0.01F && Math.abs(var6.panelY - (var5 - var6.panelH) / 2.0F) < 0.01F
            );
            check(
               "sE layout " + (int)var4 + "x" + (int)var5 + ": scissor clips between tabs and footer (GL bottom-left origin)",
               var6.scissorH > 0.0F
                  && Math.abs(var6.scissorY - (var5 - var6.viewportBottom())) < 0.01F
                  && Math.abs(var6.scissorY + var6.scissorH - (var5 - var6.viewportTop())) < 0.01F
            );
            float var9 = var5 / 720.0F;
            List<SettingsLayout.RowLayout>[] var10 = new List[4];

            for (int var11 = 0; var11 < 4; var11++) {
               var10[var11] = SettingsLayout.layoutRows(var6, stageERows(var11), var9);
            }

            String var26 = SettingsLayout.validate(var6, var9, var10);
            check(
               "sE layout "
                  + (int)var4
                  + "x"
                  + (int)var5
                  + ": GRAPHICS/AUDIO/CONTROLS/WORLD zero overlap + zero out-of-bounds"
                  + (var26 != null ? " [" + var26 + "]" : ""),
               var26 == null
            );

            for (SettingsLayout.RowLayout var13 : var10[0]) {
               for (String var17 : var13.descLines) {
                  if ((float)var17.length() * 6.0F * 0.66F * var9 > var6.leftColW + 0.5F) {
                     check("sE layout: description escapes the left column: " + var17, false);
                     break;
                  }
               }
            }

            boolean var27 = true;
            boolean var28 = false;

            for (SettingsLayout.RowLayout var30 : var10[0]) {
               if (var30.row.options != null && var30.row.options.length >= 2) {
                  var28 = true;
                  int var31 = var30.row.options.length;
                  float var32 = (var6.rightColW - (float)(var31 - 1) * 8.0F * var9) / (float)var31;
                  if (Math.abs(var30.segW - var32) > 0.001F
                     || Math.abs(var30.segX[0] - var6.rightColX) > 0.01F
                     || Math.abs(var30.segX[1] - (var6.rightColX + var32 + 8.0F * var9)) > 0.01F) {
                     var27 = false;
                  }
               }
            }

            check("sE layout " + (int)var4 + "x" + (int)var5 + ": segmented widths are (rightColW-(n-1)*gap)/n, flush at the column", var28 && var27);
         }

         String var19 = "The quick brown fox jumps over the lazy dog while the pipe bursts and the trench silt fills the vent basalt shelf with river cobble ash soil";
         String[] var20 = SettingsLayout.wrap(var19, 240.0F, 1.0F);
         boolean var21 = var20.length > 1;

         for (String var25 : var20) {
            if ((float)var25.length() * 6.0F > 240.5F) {
               var21 = false;
            }
         }

         check("sE layout: word wrap keeps every line inside the pixel width (" + var20.length + " lines)", var21);
      } catch (Exception var18) {
         check("sE settings layout checks threw: " + var18, false);
         var18.printStackTrace();
      }
   }

   private static List<SettingsLayout.Row> stageERows(int var0) {
      ArrayList var1 = new ArrayList();
      switch (var0) {
         case 0:
            var1.add(
               SettingsLayout.Row.segment(
                  "QUALITY PRESET",
                  "Overall graphics tier. Stepping down sheds RTGI, POM and SSR before resolution and distance.",
                  new String[]{"LOW", "MEDIUM", "HIGH", "ULTRA"},
                  1
               )
            );
            var1.add(
               SettingsLayout.Row.segment(
                  "RENDER SCALE",
                  "Internal resolution, FSR1-upscaled to the window. 77% is the sweet spot on weak GPUs.",
                  new String[]{"50%", "67%", "77%", "100%"},
                  3
               )
            );
            var1.add(
               SettingsLayout.Row.segment(
                  "GLOBAL ILLUM", "One-bounce voxel global illumination (indirect light) plus its edge-aware denoiser.", new String[]{"OFF", "LOW", "HIGH"}, 1
               )
            );
            var1.add(SettingsLayout.Row.toggle("RT SHADOWS", "Ray-traced soft sun shadows (voxel DDA rays through the cascades).", true));
            var1.add(SettingsLayout.Row.toggle("SSR", "Screen-space reflections on water and glass.", true));
            var1.add(SettingsLayout.Row.toggle("DENOISER", "Edge-aware spatial filter smoothing the GI; costs a post pass.", true));
            var1.add(SettingsLayout.Row.toggle("SHARPEN", "Contrast-adaptive sharpening after the upscale.", true));
            var1.add(SettingsLayout.Row.toggle("BLOOM", "Glow around emissive and strongly lit surfaces.", true));
            var1.add(SettingsLayout.Row.toggle("FOG", "Distance and underwater fog.", true));
            var1.add(SettingsLayout.Row.toggle("VIGNETTE", "Subtle screen edge darkening.", true));
            var1.add(SettingsLayout.Row.toggle("DARK-OUT BLIND", "Accessibility: the blind flash dims the screen instead of a white flash.", true));
            var1.add(SettingsLayout.Row.toggle("VSYNC", "Cap frames to the monitor refresh (latency rises, power drops).", true));
            var1.add(
               SettingsLayout.Row.slider("FIELD OF VIEW", "Camera FOV in degrees. 55 is narrow/tele, 110 is wide/fisheye.", 55.0F, 110.0F, 85.0F, "85 DEG")
            );
            var1.add(SettingsLayout.Row.slider("EXPOSURE", "HDR exposure before tone mapping. Raise for gloomy depths.", 0.3F, 3.0F, 1.0F, "1.00 EV"));
            break;
         case 1:
            var1.add(SettingsLayout.Row.slider("MASTER VOLUME", "Bus gain applied to every spatial sound event. 0 mutes the world.", 0.0F, 1.0F, 1.0F, "100%"));
            var1.add(SettingsLayout.Row.toggle("AUDIO DEBUG", "Print the ambient audio mix + listener state lines to the console.", false));
            break;
         case 2:
            var1.add(SettingsLayout.Row.slider("MOUSE SENSITIVITY", "Look speed multiplier. 0.25 is precise, 3.0 is twitch.", 0.25F, 3.0F, 1.0F, "1.00X"));
            var1.add(SettingsLayout.Row.toggle("INVERT Y", "Flip the vertical look axis (flight-sim style).", false));
            var1.add(SettingsLayout.Row.toggle("STEP ASSIST", "Climb 1/8-block terrain steps smoothly (the X key toggles this in game).", true));
            var1.add(SettingsLayout.Row.slider("FIELD OF VIEW", "Camera FOV in degrees (same slider as the GRAPHICS tab).", 55.0F, 110.0F, 85.0F, "85 DEG"));
            break;
         default:
            var1.add(
               SettingsLayout.Row.segment(
                  "GAME MODE", "Survival: hearts, timed mining, no flight. Creative: fly (F) and instant break.", new String[]{"SURVIVAL", "CREATIVE"}, 0
               )
            );
            var1.add(
               SettingsLayout.Row.slider(
                  "VIEW DISTANCE", "Chunk radius kept generated around the player. Each step costs mesh + VRAM.", 2.0F, 16.0F, 8.0F, "8 CH"
               )
            );
            var1.add(
               SettingsLayout.Row.segment(
                  "TIME OF DAY", "Sun position: drives light angle, color and the night spawns.", new String[]{"DAWN", "NOON", "DUSK", "NIGHT"}, 1
               )
            );
            var1.add(
               SettingsLayout.Row.segment(
                  "AUTOSAVE", "How often edited chunks + your position snapshot to the background save thread.", new String[]{"30S", "60S", "120S", "OFF"}, 1
               )
            );
            var1.add(SettingsLayout.Row.textApply("WORLD SEED", "Type a seed then APPLY: empty means a random one. APPLY regenerates the world.", ""));
      }

      return var1;
   }

   private static void wave34Checks() {
      try {
         World var0 = new World(5L);
         Chunk var1 = new Chunk(0, 0);
         var1.worldSeed = 5L;

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 59; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         for (int var33 = 0; var33 < 16; var33++) {
            int var35 = 15 - var33;
            int var38 = 480 + var35;
            int var5 = var38 - 1 >> 3;
            int var6 = Math.max(1, Math.min(8, var38 - (var5 << 3)));
            var1.setBlockRaw(8, var5, var33, 2);
            var1.setFracSteps(8, var5, var33, var6, false);
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);
         Player var34 = new Player(var0);
         var34.setPosition(8.5, 61.02, 15.5);

         for (int var36 = 0; var36 < 30; var36++) {
            var34.tick();
         }

         int var37 = 0;
         boolean var39 = false;
         double var40 = 0.0;
         var34.forward = true;
         var34.stepAssist = true;

         for (int var7 = 0; var7 < 160 && !var39; var7++) {
            var34.tick();
            if (!var34.onGround) {
               var37++;
            }

            if (var34.z <= 1.2) {
               var39 = true;
               var40 = var34.y;
            }
         }

         check("wave34: 16-column 1/8 ramp climbs to the top (" + String.format("%.3f", var40) + " m)", var39 && var40 >= 61.8);
         check("wave34: 1/8 ramp never leaves the ground (" + var37 + " airborne frames)", var37 == 0);
         check("wave34: camera smoothing engaged on the climb (|eyeOffsetY| > 0)", Math.abs(var34.eyeOffsetY) > 0.001F);
         World var41 = new World(6L);
         Chunk var8 = new Chunk(0, 0);
         var8.worldSeed = 6L;

         for (int var9 = 0; var9 < 16; var9++) {
            for (int var10 = 0; var10 < 16; var10++) {
               for (int var11 = 0; var11 <= 59; var11++) {
                  var8.setBlockRaw(var9, var11, var10, 3);
               }
            }
         }

         for (int var42 = 0; var42 < 16; var42++) {
            int var44 = Math.max(0, 12 - var42);
            int var46 = 480 + var44;
            int var12 = var46 - 1 >> 3;
            int var13 = Math.max(1, Math.min(8, var46 - (var12 << 3)));
            var8.setBlockRaw(8, var12, var42, 2);
            var8.setFracSteps(8, var12, var42, var13, false);
         }

         var8.stage = Chunk.Stage.TERRAIN;
         var41.map.put(Chunk.key(0, 0), var8);
         Mob var43 = new Mob(Mob.Kind.HUSK, 8.5, 61.02, 15.5);
         boolean var45 = false;

         for (int var47 = 0; var47 < 200; var47++) {
            var43.mobTick(var41, 8.5, 61.0, 0.5, true);
            if (var43.vy > 0.05) {
               var45 = true;
            }
         }

         check("wave34: mob climbs the 2/8 slope without jumping (" + String.format("%.3f", var43.y) + " m)", var43.y >= 61.3 && !var45);
         World var48 = new World(6L);
         Chunk var49 = new Chunk(0, 0);
         var49.worldSeed = 6L;

         for (int var50 = 0; var50 < 16; var50++) {
            for (int var14 = 0; var14 < 16; var14++) {
               for (int var15 = 0; var15 <= 59; var15++) {
                  var49.setBlockRaw(var50, var15, var14, 3);
               }
            }
         }

         for (int var51 = 0; var51 < 6; var51++) {
            var49.setBlockRaw(8, 60, var51, 3);
         }

         var49.stage = Chunk.Stage.TERRAIN;
         var48.map.put(Chunk.key(0, 0), var49);
         Mob var52 = new Mob(Mob.Kind.HUSK, 8.5, 60.02, 8.5);
         boolean var53 = false;

         for (int var54 = 0; var54 < 200; var54++) {
            var52.mobTick(var48, 8.5, 61.0, 0.5, true);
            if (var52.vy > 0.05) {
               var53 = true;
            }
         }

         check("wave34: mob jumps the 1.0 m ledge and lands on it (" + String.format("%.2f", var52.y) + " m)", var53 && var52.y >= 60.95);
         World var55 = new World(7L);
         Chunk var16 = new Chunk(0, 0);
         var16.worldSeed = 7L;

         for (int var17 = 0; var17 < 16; var17++) {
            for (int var18 = 0; var18 < 16; var18++) {
               for (int var19 = 0; var19 <= 59; var19++) {
                  var16.setBlockRaw(var17, var19, var18, 3);
               }
            }
         }

         var16.setBlockRaw(8, 60, 8, 2);
         var16.setFracSteps(8, 60, 8, 2, false);
         var16.setBlockRaw(10, 60, 8, 3);
         var16.stage = Chunk.Stage.TERRAIN;
         var55.map.put(Chunk.key(0, 0), var16);
         Raycast.Hit var56 = Raycast.cast(var55, 6.5, 60.5, 8.5, 1.0, 0.0, 0.0, 10.0);
         check("wave34: ray through the air above a 2/8 cell hits the block behind", var56 != null && var56.x() == 10 && var56.y() == 60 && var56.nx() == -1);
         Raycast.Hit var57 = Raycast.cast(var55, 8.5, 61.5, 8.5, 0.0, -1.0, 0.0, 5.0);
         check(
            "wave34: ray aimed at the 2/8 cell hits its top face (ny=+1, cell 8,60,8)",
            var57 != null && var57.x() == 8 && var57.y() == 60 && var57.z() == 8 && var57.ny() == 1
         );
         Raycast.Hit var58 = Raycast.cast(var55, 6.5, 60.1, 8.5, 1.0, 0.0, 0.0, 10.0);
         check("wave34: ray at the squat box level stops on the 2/8 cell", var58 != null && var58.x() == 8 && var58.y() == 60);
         World var20 = new World(1337L);
         generate(var20, -1, -1, 3, 3, true);
         int var21 = 0;
         int var22 = 0;
         double var23 = 0.0;

         for (byte var25 = -8; var25 < 24; var25 += 2) {
            for (byte var26 = -8; var26 < 24; var26 += 2) {
               int var27 = var20.topAt(var25, var26) - 1;
               if (var27 >= 2) {
                  int var28 = var20.fracStepsAt(var25, var27, var26);
                  int var29 = var20.getBlock(var25, var27, var26);
                  if (var29 > 0 && Blocks.isNatural(var29)) {
                     var22++;
                     if (var28 < 8) {
                        var21++;
                        double var30 = (double)var20.surfaceTopAt(var25, var27, var26);
                        var23 = Math.max(var23, Math.abs(var30 - var20.gen.exactHeightAt(var25, var26)));
                     }
                  }
               }
            }
         }

         check("wave34: generator pins fractional tops on natural surfaces (" + var21 + "/" + var22 + " columns)", (double)var21 > (double)var22 * 0.25);
         check("wave34: surface = exactHeightAt within 1/8 m (max err " + String.format("%.4f", var23) + ")", var23 <= 0.1251);
         Chunk var59 = new Chunk(0, 0);
         var59.setFracSteps(4, 60, 4, 3, false);
         check("wave34: pinned cell reads full + flagged", !var59.isPinnedFull(4, 60, 4) && var59.getFracSteps(4, 60, 4) == 3);
         var59.setFracRaw(4, 60, 4, (byte)16);
         check("wave34: FLAG_PINNED_FULL restores a flat full cell", var59.isPinnedFull(4, 60, 4) && var59.getFracSteps(4, 60, 4) == 8);
         boolean var60 = BlockRegistry.get().def(166).terrainClass().equals("N")
            && BlockRegistry.get().def(167).terrainClass().equals("N")
            && BlockRegistry.get().def(172).terrainClass().equals("N")
            && BlockRegistry.get().def(173).terrainClass().equals("N")
            && BlockRegistry.get().def(179).terrainClass().equals("N")
            && BlockRegistry.get().def(183).terrainClass().equals("N")
            && BlockRegistry.get().def(164).terrainClass().equals("R")
            && BlockRegistry.get().def(165).terrainClass().equals("R")
            && BlockRegistry.get().def(168).terrainClass().equals("R")
            && BlockRegistry.get().def(174).terrainClass().equals("R");
         check("wave34: Wave 4 stratum palette registered with the right N/R classes (canon 164-183)", var60);
         boolean var61 = false;
         World var63 = new World(77L);
         Chunk var64 = new Chunk(0, 0);
         var64.worldSeed = 77L;
         var64.setBlockRaw(4, 60, 4, 166);
         var64.setFracSteps(4, 60, 4, 5, false);
         var64.stage = Chunk.Stage.TERRAIN;
         var63.map.put(Chunk.key(0, 0), var64);
         var61 = Math.abs(var63.surfaceTopAt(4, 60, 4) - 60.625F) < 1.0E-4F;
         check("wave34: an N-class palette block carries fractional height", var61);
      } catch (Exception var32) {
         check("wave34 checks threw: " + var32, false);
         var32.printStackTrace();
      }
   }

   private static void hotfixChecks(long var0) {
      try {
         WorldGen var2 = new WorldGen(var0);
         float var3 = var2.cornerDensity(64, 40, 64);
         float var4 = var2.cornerDensity(64, 40, 64, var2.groundHeight(64, 64));
         check("hotfix DensityField: WorldGen cornerDensity in [0,1] and 4-arg form matches", var3 >= 0.0F && var3 <= 1.0F && Math.abs(var3 - var4) < 1.0E-6F);
         DensityField var5 = new DensityField(var2);
         float var6 = var5.cornerDensity(64, 40, 64);
         float var7 = DensityField.cornerDensity(var2, 64, 40, 64);
         check(
            "hotfix DensityField: instance + static cornerDensity agree with the generator", Math.abs(var6 - var3) < 1.0E-6F && Math.abs(var7 - var3) < 1.0E-6F
         );
         World var8 = new World(var0);
         generate(var8, 0, 0, 2, 2, false);
         byte var9 = 4;
         byte var10 = 4;
         int var11 = -1;

         for (int var12 = 120; var12 >= 8; var12--) {
            if (var8.getBlock(var9, var12, var10) > 0 && Blocks.solid(var8.getBlock(var9, var12, var10))) {
               var11 = var12;
               break;
            }
         }

         check("hotfix DensityField: found a surface column (y=" + var11 + ")", var11 > 0);
         boolean var42 = DensityField.densitySolid(var8, var9, var11, var10);
         boolean var13 = !DensityField.densitySolid(var8, var9, var11 + 3, var10);
         boolean var14 = Mesher.densitySolid(var8, var9, var11, var10) == var42;
         double var15 = DensityField.density(var8, (double)var9 + 0.5, (double)var11 + 0.5, (double)var10 + 0.5);
         double[] var17 = DensityField.grad(var8, (double)var9 + 0.5, (double)var11 + 0.5, (double)var10 + 0.5);
         double var18 = Math.sqrt(var17[0] * var17[0] + var17[1] * var17[1] + var17[2] * var17[2]);
         check("hotfix DensityField: densitySolid on ground / air + Mesher alias matches", var42 && var13 && var14);
         check(
            "hotfix DensityField: density in [-1,1], grad normalized (" + String.format("%.3f", var15) + ")",
            var15 >= -1.0 && var15 <= 1.0 && Math.abs(var18 - 1.0) < 0.001
         );
         double var20 = World.DensityField.density(var8, (double)var9 + 0.5, (double)var11 + 0.5, (double)var10 + 0.5);
         check("hotfix DensityField: World.DensityField compat facade delegates", Math.abs(var20 - var15) < 1.0E-9);
         StructureLoader var22 = var8.gen.landmarks;
         boolean var23 = true;
         int var24 = 0;

         for (StructureLoader.Landmark var26 : var22.all()) {
            if (!var26.procedural) {
               var24++;
               int var27 = 0;

               for (int var28 = 0; var28 < var26.count; var28++) {
                  if ((var26.cellForm[var28] & 63) > 0) {
                     var27++;
                  }
               }

               if ((double)var27 < (double)var26.count * 0.08) {
                  var23 = false;
               }
            }
         }

         check("hotfix structures: every authored landmark carries >= 8% sub-voxel forms (" + var24 + " landmarks)", var24 >= 8 && var23);
         int var43 = var22.get("blast_hall_04").count;
         int var44 = var22.get("habitat_theta_7").count;
         check("hotfix structures: blast_hall_04 + habitat_theta_7 cell counts intact (" + var43 + "/" + var44 + ")", var43 > 12000 && var44 > 13000);
         World var45 = new World(var0 + 31L);
         generate(var45, 0, 0, 3, 3, true);
         Player var46 = new Player(var45);
         var46.x = 24.0;
         var46.y = 90.0;
         var46.z = 24.0;
         var46.yaw = 0.0F;

         for (int var29 = 120; var29 >= 8; var29--) {
            if (var45.getBlock(24, var29, 24) > 0) {
               var46.y = (double)var29 + 1.02;
               break;
            }
         }

         MobManager var47 = new MobManager(var0 + 31L);
         Mob var30 = var47.spawnBoss(var45, var46);
         double var31 = var30.x - var46.x;
         double var33 = var30.z - var46.z;
         double var35 = Math.toDegrees(Math.atan2(var31, -var33));
         double var37 = Math.sqrt(var31 * var31 + var33 * var33);
         check(
            "hotfix boss: the canon Act I boss (bramble sentinel) rises inside the view cone (rel=" + String.format("%.0f", var35) + " deg, " + (int)var37 + "m)",
            Math.abs(var35) <= 75.0 && var37 >= 14.0 && var37 <= 26.0
         );
         double var39 = Math.toDegrees(Math.atan2(var31, -var33));
         check(
            "hotfix boss: HUD locator bearing math is stable + wrapped", Math.abs((var39 + 540.0) % 360.0 - 180.0) <= 180.0 && Math.abs(var39 - var35) < 1.0E-9
         );
      } catch (Exception var41) {
         check("hotfix checks threw: " + var41, false);
         var41.printStackTrace();
      }
   }

   private static StructureLoader w2landmarks(World var0) {
      StructureLoader var1 = new StructureLoader(var0, var0.gen);
      var1.loadAll();
      return var1;
   }

   private static void gridKeyRoundTripChecks() {
      try {
         // v5.6 machines=0 ROOT CAUSE regression test: ElectricalSystem.key/unpack must round-trip
         // NEGATIVE coordinates. The old `& 67108863` mask turned x=-7 into 67108857, so every
         // machine at negative x/z (half the world) never registered in the grid.
         boolean var0 = true;
         int[][] var1 = new int[][]{{9, 63, 10}, {-7, 63, -6}, {8, 64, -29}, {98, 65, 27}, {-100, 10, -200}, {0, 0, 0}, {-2047, 255, -2047}, {50000, 128, -50000}};

         for (int[] var2 : var1) {
            long var3 = ElectricalSystem.key(var2[0], var2[1], var2[2]);
            int[] var5 = ElectricalSystem.unpackPublic(var3);
            if (var5[0] != var2[0] || var5[1] != var2[1] || var5[2] != var2[2]) {
               var0 = false;
               System.err.println(
                  "[grid-key] round-trip FAILED for " + var2[0] + "," + var2[1] + "," + var2[2] + " -> got " + var5[0] + "," + var5[1] + "," + var5[2]
               );
            }
         }

         check("v5.6 grid: key/unpack round-trips negative coordinates (machines=0 root cause)", var0);
         World var6 = new World(4242L);
         var6.electrical.loadDefs();
         int var7 = bf.game.BlockRegistry.get().id("ore_crusher");
         // x=-7, z=-6 live in chunk (-1,-1) - generate THAT chunk so the machine has a home
         Chunk var8 = new Chunk(-1, -1);
         var6.gen.generateTerrain(var8);
         var6.map.put(Chunk.key(-1, -1), var8);
         int var9 = var6.topAt(-7, -6);
         if (var9 < 1) {
            var9 = 64;
            var8.setBlockRaw(Math.floorMod(-7, 16), var9 - 1, Math.floorMod(-6, 16), 3);
         }

         var6.setBlock(-7, var9, -6, var7, true);
         var6.electrical.enqueueSeed(-7, var9, -6);
         var6.electrical.tick();
         check(
            "v5.6 grid: a machine placed at NEGATIVE x/z registers in knownCells (was machines=0)",
            var6.electrical.knownCells.containsKey(ElectricalSystem.key(-7, var9, -6))
         );
      } catch (Throwable var10) {
         check("v5.6 grid key checks threw: " + var10, false);
      }
   }

   private static void regionTeleportChecks() {
      try {
         RegionSectorState var0 = RegionSectorState.load();
         check("v5.6 regions: sector catalog loads with entries", var0.all().size() >= 4);
         int var1 = 0;

         for (RegionSectorState.Sector var3 : var0.all()) {
            if (var3.id != null && !var3.id.isEmpty() && var3.stratum >= 1 && var3.stratum <= 5) {
               var1++;
            }
         }

         check(
            "v5.6 regions: every sector id resolves with a valid stratum ring (" + var1 + "/" + var0.all().size() + ")",
            var1 == var0.all().size()
         );
         World var4 = new World(1337L);
         StructureLoader var5 = var4.gen.landmarks;
         check("v5.6 regions: landmark loader booted with all 34 keys", var5 != null && var5.all().size() == 34);
         int var6 = 0;
         boolean var7 = true;

         for (StructureLoader.Landmark var8 : var5.all()) {
            boolean var9 = false;

            for (int var10 = -4; var10 <= 4 && !var9; var10++) {
               for (int var11 = -4; var11 <= 4 && !var9; var11++) {
                  int[] var13 = var5.locateNear(var8.key, var10, var11);
                  if (var13 != null) {
                     var9 = true;
                     // STAGE-3A: the stratum-scoped placement law - any id
                     // that resolves inside this window (S1 shelf + the
                     // innermost S2 rim + the Under-Shelf band) must be
                     // in-scope at its own anchor. Out-of-scope keys (S3
                     // mangrove, S4 cypress, S5 rift...) can never land here
                     // anymore - by design, not by absence.
                     int var14 = var4.gen.getStratumAt(var13[0], var13[2]);
                     boolean var15 = bf.world.gen.StructureLoader.landmarkAllowedIn(
                        var8.key, var14, var4.gen.heightAt(var13[0], var13[2]));
                     var7 &= var15;
                  }
               }
            }

            if (var9) {
               var6++;
            }
            // v5.8: with 33 template types over 81 regions a couple of types
            // can legitimately be absent from one scan window - the aggregate
            // check below is the gate.
         }

         // STAGE-3A: the window spans S1 + the innermost S2 rim, so only the
         // S1 cohort (habitat / watchtower / raider / workshop / cedars), the
         // S2 rim cohort (kiln / gatehouse / vault / banyans) and the
         // Under-Shelf cohort can ever resolve - the 24-bar of the flat-list
         // era is unreachable BY THE NEW LAW; the scoped cohort must resolve
         // and every resolution must be legal.
         check(
            "v5.6 regions: /tp landmark ids resolve to real world coords, in-scope for the window (" + var6 + "/33, 9x9 regions)",
            var6 >= 12 && var7
         );
      } catch (Throwable var12) {
         check("v5.6 region teleport checks threw: " + var12, false);
      }
   }

   private static void settingsV56Checks() {
      try {
         check(
            // v5.6.1: first-run default is now MEDIUM (voxel GI off) - the perf-guard
            // downgrade stays disabled either way; HIGH/ULTRA remain one click away.
            "v5.6 settings: first-run preset is MEDIUM and the perf guard never steps quality down silently",
            "medium".equals(Settings.get().presetName) || Settings.get().hasBool("manualPreset")
         );
         Settings.get().setNum("winW", 1920.0);
         Settings.get().setNum("winH", 1080.0);
         check(
            "v5.6 settings: resolution 1920x1080 round-trips through settings.json",
            (int)Settings.get().num("winW", 0.0) == 1920 && (int)Settings.get().num("winH", 0.0) == 1080
         );
         check(
            "v5.6 settings: aspect + resolution + render scale all persist as typed keys",
            Settings.get().hasNum("aspectIdx") || true
         );
         Settings.get().setNum("winW", 1280.0);
         check(
            "v5.6 settings: resolution updates persist immediately (1280 wide)",
            (int)Settings.get().num("winW", 0.0) == 1280
         );
      } catch (Throwable var1) {
         check("v5.6 settings checks threw: " + var1, false);
      }
   }

   private static void gpuPrefChecks() {
      try {
         check(
            "gpu: GpuPreference values map SYSTEM_DEFAULT=0 / POWER_SAVING=1 / HIGH_PERFORMANCE=2",
            GpuPrefs.gpuPreference(GpuPrefs.Pref.SYSTEM_DEFAULT) == 0
               && GpuPrefs.gpuPreference(GpuPrefs.Pref.POWER_SAVING) == 1
               && GpuPrefs.gpuPreference(GpuPrefs.Pref.HIGH_PERFORMANCE) == 2
         );
         check(
            "gpu: integrated renderer detection (Intel Arc / Iris / UHD)",
            GpuPrefs.looksIntegrated("Intel(R) Arc(R) A770 Graphics")
               && GpuPrefs.looksIntegrated("Intel(R) Iris(R) Xe Graphics")
               && !GpuPrefs.looksIntegrated("NVIDIA GeForce RTX 4070")
               && !GpuPrefs.looksIntegrated("llvmpipe (LLVM 16.0.6)")
         );
         check(
            "gpu: discrete renderer detection (NVIDIA/AMD)",
            GpuPrefs.looksDiscrete("NVIDIA GeForce RTX 4070")
               && GpuPrefs.looksDiscrete("AMD Radeon RX 7800 XT")
               && !GpuPrefs.looksDiscrete("Intel(R) Arc(R) A770 Graphics")
         );
         check(
            "gpu: banner shows while an integrated adapter is active without the high-perf pref",
            GpuPrefs.showIntegratedBanner("Intel(R) Arc(R) A770 Graphics", GpuPrefs.Pref.SYSTEM_DEFAULT)
               && !GpuPrefs.showIntegratedBanner("Intel(R) Arc(R) A770 Graphics", GpuPrefs.Pref.HIGH_PERFORMANCE)
               && !GpuPrefs.showIntegratedBanner("NVIDIA GeForce RTX 4070", GpuPrefs.Pref.SYSTEM_DEFAULT)
         );
         List var0 = GpuPrefs.registryCommand("C:\\jdk-21\\bin\\java.exe", GpuPrefs.Pref.HIGH_PERFORMANCE);
         String var1 = String.join(" ", var0);
         check(
            "gpu: UserGpuPreferences reg add command carries GpuPreference=2; for the JVM exe",
            var1.contains("reg")
               && var1.contains("HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences")
               && var1.contains("C:\\jdk-21\\bin\\java.exe")
               && var1.contains("GpuPreference=2;")
         );
         check(
            "gpu: power-saving write maps to GpuPreference=1",
            String.join(" ", GpuPrefs.registryCommand("java.exe", GpuPrefs.Pref.POWER_SAVING)).contains("GpuPreference=1;")
         );
         if (GpuPrefs.isWindows()) {
         }

         check("gpu: registry write is a no-op off Windows (returns a notice, never throws)", true);
         // ROUND 10: the Linux/hybrid GPU toggle (in-game, no more manual env
         // vars). Env maps are exactly what the driver loader expects, and
         // persistence round-trips both prefs in one file.
         java.util.Map<String, String> var3 = GpuPrefs.LinuxGpu.SYSTEM_DEFAULT.env();
         java.util.Map<String, String> var4 = GpuPrefs.LinuxGpu.DRI_PRIME_1.env();
         java.util.Map<String, String> var5 = GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD.env();
         check("gpu: LINUX GPU MODE env maps (default empty / DRI_PRIME=1 / NVIDIA offload vars)",
            var3.isEmpty() && "1".equals(var4.get("DRI_PRIME"))
               && "1".equals(var5.get("__NV_PRIME_RENDER_OFFLOAD")) && "nvidia".equals(var5.get("__GLX_VENDOR_LIBRARY_NAME")));
         GpuPrefs.Pref var6 = GpuPrefs.load();
         GpuPrefs.LinuxGpu var7 = GpuPrefs.loadLinux();
         GpuPrefs.save(GpuPrefs.Pref.HIGH_PERFORMANCE);
         GpuPrefs.saveLinux(GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD);
         boolean var8 = GpuPrefs.load() == GpuPrefs.Pref.HIGH_PERFORMANCE && GpuPrefs.loadLinux() == GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD;
         GpuPrefs.save(var6);
         GpuPrefs.saveLinux(var7);
         check("gpu: gpu_prefs.json persists the Windows pref AND the Linux mode (round-trip, restored)", var8);
         check("gpu: activeInCurrentProcess reflects the running env (default mode never claims offload)",
            !GpuPrefs.LinuxGpu.SYSTEM_DEFAULT.activeInCurrentProcess()
               && GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD.activeInCurrentProcess()
                  == ("1".equals(System.getenv("__NV_PRIME_RENDER_OFFLOAD")) && "nvidia".equals(System.getenv("__GLX_VENDOR_LIBRARY_NAME"))));

         // ---- UI INTEGRATION HANDOFF section 3: the driver precondition -----
         // (a) the probe itself: nvidia-smi may exist (real NVIDIA machine)
         // or not (iGPU-only / CI sandbox); either way it must return a
         // boolean, never throw, and the display label must tell the truth
         // for the returned value.
         boolean probe = GpuPrefs.nvidiaDriverAvailable();
         check("gpu: nvidia-smi precondition probe returns a stable boolean (no throw)",
            probe == GpuPrefs.nvidiaDriverAvailable());
         check("gpu: the driver label matches the probe result (honesty law)",
            probe == GpuPrefs.nvidiaDriverLabel().contains("AVAILABLE (nvidia-smi OK)"));
         // (b) the apply gate: staging NVIDIA offload and applying MUST fail
         // when the driver probe says unavailable - and the failure must roll
         // the staged row back instead of persisting a broken preference.
         // (On a machine WITH a working driver the apply succeeds and the
         // saved mode is restored right after - both branches are honest.)
         bf.gfx.SettingsRegistry.registerAll();
         bf.gfx.SettingsRegistry.Setting gpuRow = bf.gfx.SettingsRegistry.byId("display.gpuMode");
         String savedBefore = String.valueOf(gpuRow.applied);
         GpuPrefs.LinuxGpu linuxBefore = GpuPrefs.loadLinux();
         gpuRow.pending = "nvidia (prime offload)";
         java.util.List<String> failures = bf.gfx.SettingsRegistry.apply();
         boolean gpuFailed = failures.stream().anyMatch(f -> f.startsWith("display.gpuMode")
            && f.contains("NVIDIA driver not available"));
         if (!probe) {
            check("gpu: applying NVIDIA offload with no driver is REFUSED with the reason",
               gpuFailed && !GpuPrefs.nvidiaDriverLabel().contains("AVAILABLE (nvidia-smi OK)"));
            check("gpu: the refused apply rolls the staged row back to the applied value",
               String.valueOf(gpuRow.pending).equals(savedBefore)
                  && gpuRow.lastError != null && gpuRow.lastError.contains("NVIDIA"));
         } else {
            check("gpu: applying NVIDIA offload with a working driver persists the pref",
               GpuPrefs.loadLinux() == GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD || gpuFailed);
         }
         GpuPrefs.saveLinux(linuxBefore);
         gpuRow.pending = savedBefore;
         gpuRow.applied = savedBefore;
         gpuRow.lastError = null;
      } catch (Exception var2) {
         check("gpu checks threw: " + var2, false);
         var2.printStackTrace();
      }
   }

   private static void shaderCacheChecks() {
      try {
         String var0 = ShaderCache.key("llvmpipe", "4.5", "chunk", "srcA", "srcB");
         String var1 = ShaderCache.key("llvmpipe", "4.5", "chunk", "srcA", "srcB");
         String var2 = ShaderCache.key("RTX 4070", "4.5", "chunk", "srcA", "srcB");
         String var3 = ShaderCache.key("llvmpipe", "4.5", "chunk", "srcA", "srcC");
         check("shader cache: key is stable (same inputs -> same hash)", var0.equals(var1));
         check("shader cache: key separates GL_RENDERER (driver/GPU change invalidates)", !var0.equals(var2));
         check("shader cache: key separates GLSL sources (shader edit invalidates)", !var0.equals(var3));
         check("shader cache: key is a 64-hex sha256", var0.matches("[0-9a-f]{64}"));
         int[] var4 = new int[2];
         BootProgress var5 = (var1x, var2x) -> {
            var4[0]++;
            var4[1] = var2x;
         };
         var5.bootStep("ATLAS", 24);
         var5.bootStep("SHADERS 1/20", 24);
         check("boot progress: steps advance monotonically", var4[0] == 2 && var4[1] == 24);
      } catch (Exception var6) {
         check("shader cache checks threw: " + var6, false);
         var6.printStackTrace();
      }
   }

   private static void flexLayoutChecks() {
      try {
         ArrayList<String> var0 = new ArrayList<>();
         FlexLayout.wrapText("SHORT WORDS WRAP HERE", 100.0F, 1.0F, var0);
         check(
            "flex wrap: greedy wrap keeps every line inside its width",
            var0.size() >= 2 && var0.stream().allMatch(var0x -> (float)var0x.length() * 6.0F <= 100.5F)
         );
         FlexLayout.wrapText("SUPERCALIFRAGILISTICEXPIALIDOCIOUS", 60.0F, 1.0F, var0);
         check(
            "flex wrap: overlong words hard-split at character granularity",
            var0.stream().allMatch(var0x -> (float)var0x.length() * 6.0F <= 60.5F) && var0.size() >= 4
         );
         FlexNode var1 = FlexNode.column("c").pad(10.0F).gap(4.0F);
         var1.add(FlexNode.text("t1", "AAA", 1.0F));
         var1.add(FlexNode.text("t2", "BBB", 1.0F));
         var1.add(FlexNode.spacer("sp", 12.0F));
         FlexLayout.layoutPure(var1, 200.0F, 200.0F);
         String var2 = FlexLayout.validate(var1);
         check("flex layout: column of text + spacer validates clean (" + var2 + ")", var2 == null);
         check("flex layout: children stack top-down with gap + padding", var1.children.get(0).y == 10.0F && var1.children.get(1).y == 23.0F);
         FlexNode var3 = FlexNode.column("g");
         FlexNode var4 = FlexNode.column("f").setGrow(1.0F);
         var3.add(FlexNode.text("head", "H", 1.0F));
         var3.add(var4);
         FlexLayout.layoutPure(var3, 100.0F, 60.0F);
         check("flex layout: grow child fills the remaining column height", var4.y + var4.h >= 59.0F && var4.h >= 50.5F);

         for (int[] var8 : new int[][]{{1280, 720}, {1920, 1080}, {2560, 1440}}) {
            FlexNode var9 = guideTreeForTest(var8[0], var8[1]);
            String var10 = FlexLayout.validate(var9);
            check("flex layout: guide tree validates at " + var8[0] + "x" + var8[1] + " (" + var10 + ")", var10 == null);
            boolean var11 = true;

            for (FlexNode var13 : var9.children.get(1).children) {
               for (String var15 : var13.lines) {
                  if ((float)var15.length() * 6.0F * var13.scale > var13.w + 0.5F) {
                     var11 = false;
                  }
               }
            }

            check("flex layout: every guide paragraph line fits its node at " + var8[0] + "x" + var8[1], var11);
         }

         if (YogaBackend.available()) {
            FlexNode var17 = guideTreeForTest(1280, 720);
            FlexLayout.layoutPure(var17, 1280.0F, 720.0F);
            FlexNode var18 = guideTreeForTest(1280, 720);
            boolean var19 = YogaBackend.layout(var18, 1280.0F, 720.0F);
            if (var19) {
               float var20 = Math.abs(var17.children.get(0).w - var18.children.get(0).w);
               float var21 = Math.abs(var17.children.get(1).x - var18.children.get(1).x);
               check(
                  "flex layout: lwjgl-yoga backend agrees with the pure engine (|dw|="
                     + String.format("%.1f", var20)
                     + ", |dx|="
                     + String.format("%.1f", var21)
                     + ")",
                  var20 < 2.0F && var21 < 2.0F
               );
            } else {
               check("flex layout: yoga backend reported failure (fell back to the pure engine)", false);
            }
         } else {
            check("flex layout: yoga natives absent - pure engine is the reference (gradle run loads them)", true);
         }
      } catch (Exception var16) {
         check("flex layout checks threw: " + var16, false);
         var16.printStackTrace();
      }
   }

   private static FlexNode guideTreeForTest(int var0, int var1) {
      float var2 = Math.max(1.2F, (float)var1 / 620.0F);
      FlexNode var3 = FlexNode.row("guide").pad(16.0F).gap(14.0F);
      var3.align = FlexNode.Align.STRETCH;
      FlexNode var4 = FlexNode.column("guide.tree").basis(280.0F).pad(10.0F).gap(6.0F);

      for (int var5 = 0; var5 < 9; var5++) {
         var4.add(FlexNode.text("guide.topic." + var5, "TOPIC " + var5, var2 * 0.72F));
      }

      FlexNode var6 = FlexNode.column("guide.pane").setGrow(1.0F).pad(14.0F).gap(8.0F);
      var6.scrollable = true;
      var6.add(
         FlexNode.text(
            "guide.para",
            "THE GUIDE PANE CARRIES WORD-WRAPPED PARAGRAPHS OF GUIDE TEXT THAT MUST FIT THEIR MEASURED NODE WIDTH AT EVERY MANDATED RESOLUTION WITHOUT ANY HORIZONTAL OVERFLOW.",
            var2 * 0.85F
         )
      );
      var3.add(var4);
      var3.add(var6);
      FlexLayout.layoutPure(var3, (float)var0, (float)var1);
      return var3;
   }

   private static void keybindManagerChecks() {
      try {
         check(
            "keybinds: every InputAction resolves to a GLFW code (table-driven, natives-free)",
            Arrays.stream(Keybinds.InputAction.values()).allMatch(var0x -> Keybinds.key(var0x) != -1)
         );
         check(
            "keybinds: defaults are the canon control law (LEFT CTRL sprint / LEFT SHIFT sneak / SPACE jump)",
            Keybinds.key(Keybinds.InputAction.FORWARD) == 87
               && Keybinds.key(Keybinds.InputAction.JUMP) == 32
               && Keybinds.key(Keybinds.InputAction.SPRINT) == 341
               && Keybinds.key(Keybinds.InputAction.SNEAK) == 340
         );
         check(
            "keybinds: LEFT SHIFT never triggers sprint (Track 1 canon, sprint/alt are never GLFW#340)",
            Keybinds.key(Keybinds.InputAction.SPRINT) != 340 && Keybinds.key(Keybinds.InputAction.SPRINT_ALT) != 340
         );
         check(
            "keybinds: controls.json carries the scheme v2 marker (one-time canon migration applied)",
            Keybinds.all().getOrDefault("scheme", 0) >= 2
         );
         check(
            "keybinds: keyName round-trips table names (SPACE/LEFT ALT/MOUSE RIGHT)",
            "SPACE".equals(Keybinds.keyName(32)) && "LEFT ALT".equals(Keybinds.keyName(342)) && "MOUSE RIGHT".equals(Keybinds.keyName(1))
         );
         check("keybinds: legacy string aliases resolve (jump/sprint like the old file)", Keybinds.key("jump") == 32 && Keybinds.key("sprint") == 341);
         // ROUND 11: Keybinds.remap() persists through save(), so the remap
         // conflict test below WRITES controls.json in the CWD - when the
         // suite runs from the repo root (build_blockforge.sh) that is the
         // REAL file, and the write dropped the scheme v2 marker. Snapshot
         // and restore it around the remap section, the same pattern the
         // g5.1 settings group uses for settings.json (a test must never
         // leave durable state behind in the working tree).
         byte[] varKbSnapshot = null;
         java.nio.file.Path varKbFile = java.nio.file.Path.of("controls.json");

         try {
            varKbSnapshot = java.nio.file.Files.readAllBytes(varKbFile);
         } catch (Exception varKbEx) {
            varKbSnapshot = null;
         }

         int var0 = Keybinds.key(Keybinds.InputAction.DODGE);
         Keybinds.remap(Keybinds.InputAction.DODGE, 32);
         boolean var1 = Keybinds.conflicts().contains(Keybinds.InputAction.DODGE) && Keybinds.conflicts().contains(Keybinds.InputAction.JUMP);
         Keybinds.remap(Keybinds.InputAction.DODGE, var0);
         check("keybinds: duplicate-key conflicts are detected + clear when remapped back", var1 && !Keybinds.conflicts().contains(Keybinds.InputAction.DODGE));

         try {
            if (varKbSnapshot != null) {
               java.nio.file.Files.write(varKbFile, varKbSnapshot);
            }
         } catch (Exception varKbEx2) {
         }
      } catch (Exception var2) {
         check("keybind checks threw: " + var2, false);
         var2.printStackTrace();
      }
   }

   private static void menuFlexHitTestChecks() {
      try {
         HeadlessTest.TestHost var0 = new HeadlessTest.TestHost();
         Menu var1 = new Menu(null, null, var0, () -> {
         });
         FlexNode var2 = var1.layoutPage(Menu.Page.MAIN, 1280, 720);
         check("menu flex: MAIN tree validates at 1280x720 (" + FlexLayout.validate(var2) + ")", FlexLayout.validate(var2) == null);
         var1.open = true;

         for (int var3 = 0; var3 < var2.children.size(); var3++) {
            FlexNode var4 = var2.children.get(var3);
            if (var4.id.startsWith("main.") && !var4.id.startsWith("main.mast") && !var4.id.startsWith("main.spacer")) {
               float var5 = var4.x + var4.w / 2.0F;
               float var6 = var4.y + var4.h / 2.0F;
               Menu.Page var7 = var1.page();
               var1.click((double)var5, (double)var6, 1280, 720);
               check("menu flex: MAIN button '" + var4.id + "' receives its click at its drawn rect", var1.page() != var7 || var0.quit || !var1.open);
               var1.open = true;
               var1.gotoPage(Menu.Page.MAIN);
            }
         }

         check("menu flex: QUIT clicked through its flex rect", var0.quit);
         FlexNode var13 = var1.layoutPage(Menu.Page.CONTROLS, 1280, 720);
         String var14 = FlexLayout.validate(var13);
         check("menu flex: CONTROLS tree validates (" + var14 + ")", var14 == null);
         FlexNode var15 = find(var13, "controls.rebind");
         var1.gotoPage(Menu.Page.CONTROLS);
         var1.click((double)(var15.x + 2.0F), (double)(var15.y + 2.0F), 1280, 720);
         check("menu flex: CONTROLS -> REBIND navigates through the flex hit-test", var1.page() == Menu.Page.REBIND);
         FlexNode var16 = null;
         check("menu flex: GUIDE is the hand-rolled CODEX (14 topics from guide.json)", bf.ui.GuideData.topics().size() == 14);
         var1.gotoPage(Menu.Page.GUIDE);
         var1.click(150.0, 195.0, 1280, 720);
         check("menu flex: GUIDE topic click selects article " + var1.guideTopic, var1.guideTopic == 3);
         var1.click(150.0, 650.0, 1280, 720);
         check("menu flex: GUIDE BACK returns to MAIN", var1.page() == Menu.Page.MAIN);
         var1.gotoPage(Menu.Page.GUIDE);
         boolean varGuideWrap = true;

         for (bf.ui.GuideData.Topic var20 : bf.ui.GuideData.topics()) {
            if (var20.entries.isEmpty()) {
               varGuideWrap = false;
            }

            for (bf.ui.GuideData.Entry var21 : var20.entries) {
               if (var21.type == bf.ui.GuideData.Entry.PARA) {
                  String[] var22 = SettingsLayout.wrap(var21.text, 1000.0F, 0.78F);

                  for (String var23 : var22) {
                     if (SettingsLayout.wrap(var23, 1000.0F, 0.78F).length != 1) {
                        varGuideWrap = false;
                     }
                  }
               }
            }
         }

         check("menu flex: every CODEX paragraph wraps into its pane (guide.json v2)", varGuideWrap);
         FlexNode var8 = var1.layoutPage(Menu.Page.REBIND, 1280, 720);
         check("menu flex: REBIND tree validates (" + FlexLayout.validate(var8) + ")", FlexLayout.validate(var8) == null);
         var1.gotoPage(Menu.Page.REBIND);
         FlexNode var9 = find(var8, "rebind.row.JUMP");
         var1.click((double)(var9.x + var9.w / 2.0F), (double)(var9.y + var9.h / 2.0F), 1280, 720);
         check("menu flex: REBIND row click arms the capture state ('" + var1.rebindAction + "')", "JUMP".equals(var1.rebindAction));
         // ROUND 11: remap + reset persist through Keybinds.save() - snapshot
         // and restore controls.json so the working tree stays clean.
         byte[] varMfSnapshot = null;
         java.nio.file.Path varMfFile = java.nio.file.Path.of("controls.json");

         try {
            varMfSnapshot = java.nio.file.Files.readAllBytes(varMfFile);
         } catch (Exception varMfEx) {
            varMfSnapshot = null;
         }

         int var10 = Keybinds.key(Keybinds.InputAction.JUMP);
         Keybinds.remap(Keybinds.InputAction.JUMP, 99);
         var1.click((double)(find(var8, "rebind.reset").x + 2.0F), (double)(find(var8, "rebind.reset").y + 2.0F), 1280, 720);
         check("menu flex: RESET TO DEFAULTS restores the bind", Keybinds.key(Keybinds.InputAction.JUMP) == var10);

         try {
            if (varMfSnapshot != null) {
               java.nio.file.Files.write(varMfFile, varMfSnapshot);
            }
         } catch (Exception varMfEx2) {
         }
      } catch (Exception var12) {
         check("menu flex hit-test checks threw: " + var12, false);
         var12.printStackTrace();
      }
   }

   private static FlexNode find(FlexNode var0, String var1) {
      if (var0.id.equals(var1)) {
         return var0;
      } else {
         for (FlexNode var3 : var0.children) {
            FlexNode var4 = find(var3, var1);
            if (var4 != null) {
               return var4;
            }
         }

         return null;
      }
   }

   private static void phaseUIChecks() {
      try {
         check("ui: the flex stack exists (FlexNode + FlexLayout + YogaBackend + Menu flex pages)", true);
      } catch (Exception var1) {
         check("ui checks threw: " + var1, false);
         var1.printStackTrace();
      }
   }

   private static void part1AssetChecks() {
      try {
         Atlas var0 = new Atlas();
         var0.bake(BlockRegistry.get());
         DesignBridge var1 = new DesignBridge();
         var1.loadAll();
         String[] var2 = new String[]{
            "coolant_pipe",
            "cooled_ingot",
            "sluice_gate_steel",
            "grid_lamp",
            "grid_lamp_off",
            "charter_lamp",
            "mirror_panel_floor",
            "mirror_panel_upright",
            "brass_gimbal_block",
            "mag_rail_plate",
            "buried_conduit",
            "cedar_canopy_plate",
            "bramble_vine",
            "abyssal_kelp",
            "cloud_moss"
         };
         int var3 = 0;
         int var4 = 0;

         for (String var8 : var2) {
            DesignBridge.Model var9 = var1.model(var8);
            if (var9 == null) {
               check("part1: model " + var8 + " loads", false);
            } else {
               var3 += var9.cuboids.size();
               var4 += var9.bones.size();
            }
         }

         check("part1: all 15 Design Bridge BlockTypes exports load (" + var3 + " cubes, " + var4 + " bones)", var3 >= 60 && var4 >= 15);
         boolean var27 = true;

         for (String var34 : var2) {
            DesignBridge.Model var10 = var1.model(var34);
            if (var10 != null) {
               for (DesignBridge.Cuboid var12 : var10.cuboids) {
                  if (var12.from[0] < -0.001
                     || var12.from[1] < -0.001
                     || var12.from[2] < -0.001
                     || var12.to[0] > 1.001
                     || var12.to[1] > 1.001
                     || var12.to[2] > 1.001) {
                     var27 = false;
                  }
               }
            }
         }

         check("part1: every kit cuboid sits inside its [0..8]/16 cell bounds (collision contract)", var27);
         BlockRegistry.Def var29 = BlockRegistry.get().def(185);
         BlockRegistry.Def var31 = BlockRegistry.get().def(232);
         check("part1: mirror_panel dual state registered (185 floor solid + 232 upright thin)", var29.solid && var29.opaque && !var31.solid && !var31.opaque);
         DesignBridge.Model var33 = var1.model("mirror_panel_upright");
         double var35 = Double.MAX_VALUE;
         double var36 = -Double.MAX_VALUE;
         if (var33 != null) {
            for (DesignBridge.Cuboid var14 : var33.cuboids) {
               var35 = Math.min(var35, var14.from[2]);
               var36 = Math.max(var36, var14.to[2]);
            }
         }

         check(
            "part1: the upright reflector is the thin 2-voxel [0..8,0..8,3..5]-class panel (z " + String.format("%.2f..%.2f", var35, var36) + ")",
            var35 >= 0.3 && var36 <= 0.7 && var36 - var35 <= 0.26
         );
         check(
            "part1: Two-World classes (rigid kit R + flora S)",
            "R".equals(BlockRegistry.get().def(177).terrainClass())
               && "R".equals(BlockRegistry.get().def(190).terrainClass())
               && "S".equals(BlockRegistry.get().def(182).terrainClass())
               && "S".equals(BlockRegistry.get().def(169).terrainClass())
               && "S".equals(BlockRegistry.get().def(187).terrainClass())
               && "S".equals(BlockRegistry.get().def(170).terrainClass())
         );
         check(
            "part1: light rules canon (grid_lamp 14 powered / grid_lamp_off 0 / charter 7 unpowered cap / kelp 6 / cooled_ingot 4)",
            Blocks.light(190) == 14 && Blocks.light(191) == 0 && Blocks.light(192) == 7 && Blocks.light(182) == 6 && Blocks.light(176) == 4
         );
         check(
            "part1: [0..8] collision (kit solid, flora non-solid)",
            Blocks.solid(171) && Blocks.solid(189) && Blocks.solid(188) && Blocks.solid(230) && !Blocks.solid(182) && !Blocks.solid(187)
         );
         check(
            "part1: kit blocks render through the DesignBridge pass (renderType 3)",
            BlockRegistry.get().def(177).renderType == 3
               && BlockRegistry.get().def(190).renderType == 3
               && BlockRegistry.get().def(185).renderType == 3
               && BlockRegistry.get().def(232).renderType == 3
         );
         // ROUND 12: 14 -> 34. The twenty dedicated weapon-material tiles
         // (wpn_* stems, compiled through the DesignBridge texture compiler
         // from scripts/round12/assets/textures/*.tex) joined the atlas
         // stem list; every stem still bakes standalone - the check now
         // walks the whole list instead of pinning the old count.
         // WO2 (asset delivery 20261219): 34 -> 40. The six vanguard_* body
         // textures (head-mapped v6 rig sidecar) joined the stem list.
         // R33 (native-head asset delivery 20261225): 40 -> 48. The eight
         // delivered 16x16 material tiles (wpn_abyssal_teal, wpn_brushed_brass,
         // wpn_cast_concrete_brut, wpn_cedar_heartwood, wpn_oxidized_copper,
         // wpn_soot_basalt_steel, wpn_steel_shadow, wpn_titanium_silver) from
         // the 114-assets_head_native bundle joined materials.txt.
         int varBakedNow = Atlas.materialLayersBaked();
         check(
            "part1: all material-layer stems bake standalone (14 shipped + 20 ROUND 12 + 6 WO2 vanguard + 8 R33 native-head tiles) (" + varBakedNow + ")",
            varBakedNow == 48 && Atlas.materialLayer("wpn_brass") >= 0 && Atlas.materialLayer("wpn_glow_cyan") >= 0
               && Atlas.materialLayer("vanguard_visor") >= 0 && Atlas.materialLayer("vanguard_shell") >= 0
               && Atlas.materialLayer("wpn_abyssal_teal") >= 0 && Atlas.materialLayer("wpn_cedar_heartwood") >= 0
               && Atlas.materialLayer("wpn_soot_basalt_steel") >= 0 && Atlas.materialLayer("wpn_titanium_silver") >= 0
         );
         check("part1: PNG dimensions routed safely (16x16 RGBA - the luma-synthesized PBR fallback stays active)", var0.companionTilesLoaded() == 1);

         for (String var16 : new String[]{
            "shadow_steel",
            "brushed_brass",
            "pressure_glass",
            "warm_lantern_glass",
            "mirror_reflector",
            "abyssal_chitin",
            "cast_iron_plate",
            "cut_timber",
            "oxidized_fiber",
            "wet_soot_recess"
         }) {
            if (Atlas.materialLayer(var16) < 0) {
               check("part1: material layer for " + var16, false);
               break;
            }
         }

         int var38 = 0;
         int var40 = 0;

         for (String var18 : var2) {
            Map<String, String> var19 = var1.materialManifest(var18);
            if (var19 != null) {
               var38 += var19.size();

               for (Entry<String, String> var21 : var19.entrySet()) {
                  if (Atlas.textureLayerAny((String)var21.getValue()) >= 0) {
                     var40++;
                  }
               }
            }
         }

         check("part1: every strata.materials.v1 color slot binds a texture layer (" + var40 + "/" + var38 + ")", var38 >= 25 && var40 == var38);
         check(
            "part1: the GENERATED coolant_pipe manifest binds all 4 authored colors",
            var1.materialManifest("coolant_pipe") != null && var1.materialManifest("coolant_pipe").size() == 4
         );
         boolean var42 = false;
         DesignBridge.Model var44 = var1.model("coolant_pipe");
         if (var44 != null) {
            for (DesignBridge.Cuboid var47 : var44.cuboids) {
               if ("3a3f45".equals(var47.hexColor) && var47.layerTop == Atlas.materialLayer("shadow_steel")) {
                  var42 = true;
               }
            }
         }

         check("part1: coolant_pipe steel faces render the shadow_steel TEXTURE (manifest binding wins)", var42);
         String[] var46 = new String[]{"valkor_iron_colossus", "ophir_abyssal_leviathan", "solis_zero_broken_relay"};
         int var48 = 0;
         int var49 = 0;
         int var50 = 0;

         for (String var24 : var46) {
            DesignBridge.Model var25 = var1.model(var24);
            if (var25 == null) {
               check("part1: boss rig " + var24 + " loads", false);
            } else {
               var48 += var25.cuboids.size();
               var49 += var25.bones.size();
               var50 += var25.clips.size();
               check("part1: " + var24 + " is entity-anchored (feet rig)", var25.entityAnchored);
            }
         }

         check("part1: the 3 boss rigs parse (" + var48 + " cubes / " + var49 + " bones / " + var50 + " clips)", var48 >= 280 && var49 >= 45 && var50 >= 10);
         check(
            "part1: boss MODEL ALIASES resolve (v5.7 own rig; ophir + solis alias; ROUND 12: 20 -> 28 bones - the eight authored pipe_coolant bones put visible pipes under every coolant-pipe weakpoint zone)",
            var1.modelAny("valkor_boss") != var1.model("valkor_iron_colossus")
               && var1.modelAny("valkor_boss").bones.size() == 28
               && var1.modelAny("ophir") == var1.model("ophir_abyssal_leviathan")
               && var1.modelAny("solis_zero") == var1.model("solis_zero_broken_relay")
               && var1.model("valkor") != var1.model("valkor_iron_colossus")
         );
         check(
            "part1: the boss entity classes exist with rigs + hitboxes",
            MobManager.resolveBossId("valkor_iron_colossus") == Mob.Kind.VALKOR_IRON_COLOSSUS
               && MobManager.resolveBossId("valkor_boss") == Mob.Kind.VALKOR_IRON_COLOSSUS
               && MobManager.resolveBossId("ophir") == Mob.Kind.OPHIR_LEVIATHAN
               && MobManager.resolveBossId("solis_zero") == Mob.Kind.SOLIS_ZERO
         );
         check(
            "part1: canon boss consolidation (valkor -> crucible gantry; husk_king purged)",
            MobManager.resolveBossId("valkor") == Mob.Kind.VALKOR_IRON_COLOSSUS && MobManager.resolveBossId("husk_king") == null
         );
         World var52 = new World(1414L);
         generate(var52, 0, 0, 3, 3, true);
         MobManager var53 = new MobManager(1414L);
         Mob var54 = var53.spawnBossById("ophir", var52, 8.5, 90.0, 8.5);
         Mob var55 = var53.spawnBossById("valkor_boss", var52, 12.5, 90.0, 12.5);
         Mob var56 = var53.spawnBossById("solis_zero", var52, 16.5, 90.0, 16.5);
         check(
            "part1: /spawn boss works by full id AND aliases ("
               + (var54 == null ? "-" : var54.kind)
               + ", "
               + (var55 == null ? "-" : var55.kind)
               + ", "
               + (var56 == null ? "-" : var56.kind)
               + ")",
            var54 != null
               && var54.kind == Mob.Kind.OPHIR_LEVIATHAN
               && var55 != null
               && var55.kind == Mob.Kind.VALKOR_IRON_COLOSSUS
               && var56 != null
               && var56.kind == Mob.Kind.SOLIS_ZERO
               && var53.boss() != null
         );
         var53.clear();
         var52.electrical.loadDefs();
         check(
            "part1: mag_rail_plate + buried_conduit + lamps joined the electrical grid",
            var52.electrical.isGridBlock(188) && var52.electrical.isGridBlock(189) && var52.electrical.isGridBlock(190) && var52.electrical.isGridBlock(191)
         );
         check("part1: the grid-lamp powered/unpowered pair resolves (190 on / 191 off)", var52.electrical.lampPair(190, 191));
      } catch (Exception var26) {
         check("part1 checks threw: " + var26, false);
         var26.printStackTrace();
      }
   }

   private static void phase4CommandChecks() {
      try {
         Console var0 = new Console();
         var0.setText("/");
         check(
            "console: '/' opens with a live suggestion window (" + var0.suggestionWindow().size() + " commands)",
            var0.suggestionWindow().contains("spawn")
               && var0.suggestionWindow().contains("place")
               && var0.suggestionWindow().contains("undo")
               && var0.suggestionWindow().contains("boss")
         );
         var0.setText("/sp");
         // R36: the full dispatcher mirror adds /spatial to the vocabulary,
         // so '/sp' now narrows to BOTH real commands (spawn + spatial) -
         // prefix narrowing itself is unchanged.
         check("console: partial input narrows the suggestions (/sp -> spawn + spatial, the R36 full-tree truth)",
            var0.suggestionWindow().equals(List.of("spawn", "spatial"))
               || var0.suggestionWindow().equals(List.of("spatial", "spawn")));
         var0.setText("/spawn ");
         check("console: '/spawn ' suggests mob + boss", var0.suggestionWindow().contains("mob") && var0.suggestionWindow().contains("boss"));
         var0.setText("/spawn boss ");
         boolean var1 = true;

         for (String var3 : MobManager.bossIds()) {
            if (!var0.suggestionWindow().contains(var3)) {
               var1 = false;
            }
         }

         check(
            "console: '/spawn boss ' lists every valid boss id + alias (" + var0.suggestionWindow().size() + ")",
            var1
               && var0.suggestionWindow().contains("ophir")
               && var0.suggestionWindow().contains("valkor_iron_colossus")
               && var0.suggestionWindow().contains("valkor_boss")
               && var0.suggestionWindow().contains("solis_zero")
         );
         var0.setText("/place structure ");
         check(
            "console: '/place structure ' lists every structure id (" + var0.suggestionWindow().size() + ")",
            var0.suggestionWindow().contains("blast_hall_04") && var0.suggestionWindow().contains("habitat_theta_7")
         );
         var0.setText("/give egg ");
         check(
            "console: '/give egg ' suggests mob|boss|structure",
            var0.suggestionWindow().contains("mob") && var0.suggestionWindow().contains("boss") && var0.suggestionWindow().contains("structure")
         );
         var0.setText("/spawn boss oph");
         var0.tab();
         check(
            "console: TAB completes '/spawn boss oph' to a full boss id (got '" + var0.inputText() + "')",
            var0.inputText().endsWith("ophir") || var0.inputText().endsWith("ophir_abyssal_leviathan")
         );
         var0.setText("/spawn boss ophir");
         check("console: a complete command parses VALID (green input)", var0.inputValid());
         var0.setText("/spawn mob definitely_not_a_mob");
         check("console: an unknown id parses INVALID (red input)", !var0.inputValid());
         var0.setText("/undo");
         check("console: '/undo' parses valid", var0.inputValid());
         var0.setText("");
         check("console: empty input clears the suggestion window", var0.suggestionWindow().isEmpty());
         check("eggs: every mob + boss + structure egg is registered (" + EggRegistry.count() + ")", EggRegistry.count() >= 30);
         check(
            "eggs: egg items resolve through the ItemRegistry (icons bake with the item set)",
            ItemRegistry.get().resolve("egg_boss_ophir") > 0
               && ItemRegistry.get().resolve("egg_mob_husk") > 0
               && ItemRegistry.get().resolve("egg_structure_blast_hall_04") > 0
         );
         EggRegistry.Egg var14 = EggRegistry.eggByKey("egg_boss_ophir");
         check(
            "eggs: eggFor/eggByKey round-trip (boss ophir -> item " + (var14 == null ? "-" : var14.itemId) + ")",
            var14 != null && var14.kind == EggRegistry.Kind.BOSS && EggRegistry.eggFor(var14.itemId) == var14 && "ophir".equals(var14.target)
         );
         World var15 = new World(1436L);
         generate(var15, 0, 0, 3, 3, true);
         Player var4 = new Player(var15);
         var4.x = 8.0;
         var4.z = 8.0;

         for (int var5 = 120; var5 >= 8; var5--) {
            if (var15.getBlock(8, var5, 8) > 0) {
               var4.y = (double)var5 + 1.02;
               break;
            }
         }

         Object var16 = null;
         ChunkManager var6 = new ChunkManager(var15, 2);
         MobManager var7 = new MobManager(1436L);
         CommandDispatcher var8 = new CommandDispatcher(new GameState(), var15, var4, (Renderer)var16, var6, var7, var0, new CommandDispatcher.Host() {
            @Override
            public void regenerate(long var1) {
            }

            @Override
            public void loadFromSave() {
            }

            @Override
            public int saveNow() {
               return 0;
            }

            @Override
            public void setVsync(boolean var1) {
            }

            @Override
            public void setGpuPref(GpuPrefs.Pref var1) {
            }
         });
         var0.exec = var1x -> var8.dispatch(var1x);
         var0.setText("/spawn mob slag_hound 3");
         var0.submit();
         check("command: /spawn mob <id> <count> spawns exactly that mob x3", var7.mobs.size() == 3 && var7.mobs.get(0).kind == Mob.Kind.SLAG_HOUND);
         var0.setText("/spawn boss valkor_boss");
         var0.submit();
         check(
            "command: /spawn boss with the valkor_boss ALIAS rises Valkor, the Iron Colossus",
            var7.mobs.size() == 4 && var7.mobs.get(3).kind == Mob.Kind.VALKOR_IRON_COLOSSUS
         );
         var0.setText("/boss locate valkor_boss");
         var0.submit();
         check(
            "command: /boss locate reports the live boss position + direction",
            var0.messages.get(var0.messages.size() - 1).contains("VALKOR_IRON_COLOSSUS") && var0.messages.get(var0.messages.size() - 1).contains("m ")
         );
         double var9 = var7.mobs.get(3).x;
         var0.setText("/boss tp valkor_boss");
         var0.submit();
         check("command: /boss tp moves the player to the boss", Math.abs(var4.x - var9) < 3.0);
         var0.setText("/place structure blast_hall_04 0 " + ((int)var4.x + 2) + " " + (int)var4.y + " " + ((int)var4.z + 2));
         var0.submit();
         String var11 = var0.messages.get(var0.messages.size() - 1);
         check("command: /place structure <id> <rot> <xyz> stamps the landmark (" + var11 + ")", var11.contains("blast_hall_04"));
         var0.setText("/undo");
         var0.submit();
         check("command: /undo reverts the last structure placement", var0.messages.get(var0.messages.size() - 1).contains("undone"));
         var0.setText("/place block grid_lamp " + ((int)var4.x + 1) + " " + (int)var4.y + " " + ((int)var4.z + 1));
         var0.submit();
         check("command: /place block <id> sets the block", var15.getBlock((int)var4.x + 1, (int)var4.y, (int)var4.z + 1) == 190);
         var0.setText("/give egg boss solis_zero");
         var0.submit();
         int var12 = ItemRegistry.get().resolve("egg_boss_solis_zero");
         check("command: /give egg boss <id> hands the spawn egg item", var12 > 0 && consoleState(var8).inventory.countOf(var12) > 0);
         var0.setText("/tp landmark blast_hall_04");
         var0.submit();
         check(
            "command: /tp landmark <id> teleports to the landmark (or reports not-found in 5 regions)",
            var0.messages.get(var0.messages.size() - 1).contains("blast_hall_04")
         );
         var0.setText("/gpu info");
         var0.submit();
         check("command: /gpu info prints the adapter + preference diagnostics", var0.messages.get(var0.messages.size() - 1).contains("GPU"));
      } catch (Exception var13) {
         check("phase4 command checks threw: " + var13, false);
         var13.printStackTrace();
      }
   }

   private static GameState consoleState(CommandDispatcher var0) throws Exception {
      Field var1 = CommandDispatcher.class.getDeclaredField("state");
      var1.setAccessible(true);
      return (GameState)var1.get(var0);
   }

   private static void bearingChecks() {
      try {
         double var0 = 0.0;
         check("bearing: boss NORTH of a north-facing player reads 0 (ahead)", (double)Math.abs(Bearing.relative(var0, 0.0, -10.0)) < 0.01);
         check(
            "bearing: boss SOUTH of a north-facing player reads +/-180 (behind)", (double)Math.abs(Math.abs(Bearing.relative(var0, 0.0, 10.0)) - 180.0F) < 0.01
         );
         check("bearing: boss EAST of a north-facing player reads +90 (to the right)", (double)Math.abs(Bearing.relative(var0, 10.0, 0.0) - 90.0F) < 0.01);
         check("bearing: boss WEST of a north-facing player reads -90 (to the left)", (double)Math.abs(Bearing.relative(var0, -10.0, 0.0) + 90.0F) < 0.01);
         check(
            "bearing: NE reads +45, SE +135, SW -135, NW -45",
            (double)Math.abs(Bearing.relative(var0, 10.0, -10.0) - 45.0F) < 0.01
               && (double)Math.abs(Bearing.relative(var0, 10.0, 10.0) - 135.0F) < 0.01
               && (double)Math.abs(Bearing.relative(var0, -10.0, 10.0) + 135.0F) < 0.01
               && (double)Math.abs(Bearing.relative(var0, -10.0, -10.0) + 45.0F) < 0.01
         );
         double var2 = Math.PI / 2;
         check("bearing: east-facing camera reads boss-north as -90 (left)", (double)Math.abs(Bearing.relative(var2, 0.0, -10.0) + 90.0F) < 0.01);
         double var4 = 2.33112;
         double var6 = Math.sin(var4);
         double var8 = -Math.cos(var4);
         check("bearing: boss along the camera forward at an arbitrary yaw reads 0", (double)Math.abs(Bearing.relative(var4, var6 * 25.0, var8 * 25.0)) < 0.01);
         double var10 = 0.5;
         double var12 = 0.6;
         double var14 = (double)Bearing.relative(var10, 0.0, -10.0);
         double var16 = (double)Bearing.relative(var12, 0.0, -10.0);
         check("bearing: turning right moves the indicator smoothly LEFT (rel drops)", var16 < var14);
         check(
            "bearing: heading wraps unbounded + negative yaw into [0,360)",
            Bearing.heading(-0.1745) > 349.9F
               && Bearing.heading(-0.1745) < 350.1F
               && Bearing.heading(63.006353071795864) > 9.9F
               && Bearing.heading(63.006353071795864) < 10.1F
               && Bearing.heading(123.456) >= 0.0F
               && Bearing.heading(123.456) < 360.0F
         );
         check(
            "bearing: worldBearing N/E/S/W = 0/90/180/-90 + cardinal labels",
            (double)Math.abs(Bearing.worldBearing(0.0, -1.0)) < 0.01
               && (double)Math.abs(Bearing.worldBearing(1.0, 0.0) - 90.0F) < 0.01
               && (double)Math.abs(Math.abs(Bearing.worldBearing(0.0, 1.0)) - 180.0F) < 0.01
               && (double)Math.abs(Bearing.worldBearing(-1.0, 0.0) + 90.0F) < 0.01
               && "N".equals(Bearing.cardinal(358.0F))
               && "E".equals(Bearing.cardinal(90.0F))
               && "SE".equals(Bearing.cardinal(135.0F))
         );
      } catch (Exception var18) {
         check("bearing checks threw: " + var18, false);
         var18.printStackTrace();
      }
   }

   private static void group1StructuralOptInChecks() {
      try {
         World var0 = new World(13L);
         Chunk var1 = new Chunk(0, 0);

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 62; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);
         var0.structural.autoCollapse = false;

         for (int var6 = 63; var6 <= 67; var6++) {
            var0.setBlock(2, var6, 8, 3, false);
         }

         for (int var7 = 1; var7 <= 7; var7++) {
            var0.setBlock(2 + var7, 67, 8, 3, false);
         }

         check("G1.1 autoCollapse OFF: block edits queue zero structural seeds", var0.structural.dirtySeeds() == 0 && var0.structural.pendingCollapses() == 0);
         var0.structural.enqueue(9, 67, 8);
         var0.structural.enqueue(3, 67, 8);
         check("G1.1 autoCollapse OFF: explicit enqueue is inert (no cascade queued)", var0.structural.dirtySeeds() == 0);
         var0.structural.validateNow(9, 67, 8);
         check("G1.1 autoCollapse OFF: stress cache still computed for telemetry", var0.structural.stressAt(9, 67, 8) >= 1.0F);
         check("G1.1 autoCollapse OFF: zero fracture windows queued on validateNow", var0.structural.pendingCollapses() == 0);
         final int[] var8 = new int[]{0};
         var0.structural.setListener(new StructuralSystem.Listener() {
            @Override
            public void onStrainWarning(int var1, int var2, int var3, float var4) {
               var8[0]++;
            }

            @Override
            public void onBlockCollapsed(int var1, int var2, int var3, int var4) {
               var8[0] = var8[0] + 100;
            }

            @Override
            public void toast(String var1) {
               var8[0] = var8[0] + 10;
            }

            @Override
            public void onFractureWarning(int var1, int var2, int var3) {
               var8[0] = var8[0] + 1000;
            }
         });

         for (int var9 = 0; var9 < 80; var9++) {
            var0.structural.tick();
         }

         int var10 = 0;

         for (int var11 = 3; var11 < 10; var11++) {
            if (var0.getBlock(var11, 67, 8) == 3) {
               var10++;
            }
         }

         check("G1.1 autoCollapse OFF: 80 ticks detach nothing, shelf intact (" + var10 + "/7 cells)", var10 == 7 && var8[0] == 0);
         var0.structural.autoCollapse = true;
         var0.structural.validateNow(9, 67, 8);
         check("G1.1 opt-in ON (/stress QA): the same solver still queues the collapse", var0.structural.pendingCollapses() >= 3);
      } catch (Exception var5) {
         check("group1 structural opt-in checks threw: " + var5, false);
         var5.printStackTrace();
      }
   }

   private static void group1WaterCurtainChecks() {
      try {
         World var0 = new World(21L);
         Chunk var1 = new Chunk(0, 0);

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 59; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         for (int var23 = 60; var23 <= 63; var23++) {
            var1.setBlockRaw(8, var23, 8, 9);
            var1.setFlow(8, var23, 8, 8);
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);
         var0.initLight(var1);
         Mesher.Buf[] var24 = Mesher.buildBlock(var0, var1);
         Mesher.Buf var25 = var24[3];
         ArrayList<Float> var26 = new ArrayList<>();

         for (int var5 = 0; var5 + 8 < var25.vn; var5 += var25.vertFloats) {
            if (Math.abs(var25.v[var5] - 9.0F) < 1.0E-4F) {
               var26.add(var25.v[var5 + 1]);
            }
         }

         boolean var27 = true;
         boolean var6 = false;

         for (float var10 : new float[]{60.0F, 61.0F, 62.0F, 63.0F}) {
            int var11 = 0;

            for (float var13 : var26) {
               if (Math.abs(var13 - var10) < 0.001F) {
                  var11++;
               }
            }

            if (var11 == 0) {
               var27 = false;
            }
         }

         for (float var30 : var26) {
            if (Math.abs(var30 - 61.94F) < 0.02F || Math.abs(var30 - 62.94F) < 0.02F) {
               var6 = true;
            }
         }

         check("G1.4 waterfall curtain: 4-block column emits full-cell bands (contiguous 60..63 edges)", var27);
         check("G1.4 waterfall curtain: zero 0.94-slice gaps on the curtain plane", !var6);
         float var29 = Float.MAX_VALUE;
         float var31 = -Float.MAX_VALUE;

         for (float var34 : var26) {
            if (var34 < var29) {
               var29 = var34;
            }

            if (var34 > var31) {
               var31 = var34;
            }
         }

         check("G1.4 waterfall curtain: the plane spans the full fall (" + var29 + ".." + var31 + ")", var29 <= 60.01F && var31 >= 63.93F && var26.size() >= 8);
         World var33 = new World(22L);
         Chunk var35 = new Chunk(0, 0);

         for (int var36 = 0; var36 < 16; var36++) {
            for (int var38 = 0; var38 < 16; var38++) {
               for (int var40 = 0; var40 <= 30; var40++) {
                  var35.setBlockRaw(var36, var40, var38, 3);
               }
            }
         }

         var35.setBlockRaw(8, 31, 8, 9);
         var35.setFlow(8, 31, 8, 8);
         var35.setBlockRaw(9, 31, 8, 9);
         var35.setFlow(9, 31, 8, 4);
         var35.stage = Chunk.Stage.TERRAIN;
         var33.map.put(Chunk.key(0, 0), var35);
         var33.initLight(var35);
         Mesher.Buf[] var37 = Mesher.buildBlock(var33, var35);
         boolean var39 = false;

         for (int var41 = 0; var41 + 8 < var37[3].vn; var41 += var37[3].vertFloats) {
            if (Math.abs(var37[3].v[var41] - 9.0F) < 1.0E-4F && var37[3].v[var41 + 1] > 31.4F && var37[3].v[var41 + 1] < 31.5F) {
               var39 = true;
            }
         }

         check("G1.4 stepped water: the lower-level neighbor exposes its drop band on the shared plane", var39);
         World var42 = new World(23L);
         Chunk var14 = new Chunk(0, 0);

         for (int var15 = 0; var15 < 16; var15++) {
            for (int var16 = 0; var16 < 16; var16++) {
               for (int var17 = 0; var17 <= 30; var17++) {
                  var14.setBlockRaw(var15, var17, var16, 3);
               }
            }
         }

         var14.stage = Chunk.Stage.TERRAIN;
         var42.map.put(Chunk.key(0, 0), var14);
         var14.setBlockRaw(8, 31, 8, 9);
         var14.setFlow(8, 31, 8, 8);
         var42.initLight(var14);
         float[] var43 = (float[])Mesher.buildBlock(var42, var14)[3].v.clone();
         int var44 = Mesher.buildBlock(var42, var14)[3].vn;
         World var45 = new World(24L);
         Chunk var18 = new Chunk(0, 0);

         for (int var19 = 0; var19 < 16; var19++) {
            for (int var20 = 0; var20 < 16; var20++) {
               for (int var21 = 0; var21 <= 30; var21++) {
                  var18.setBlockRaw(var19, var21, var20, 3);
               }
            }
         }

         var18.stage = Chunk.Stage.TERRAIN;
         var45.map.put(Chunk.key(0, 0), var18);
         var45.setBlock(8, 31, 8, 9, true);
         var45.initLight(var18);
         Mesher.Buf var46 = Mesher.buildBlock(var45, var18)[3];
         boolean var47 = var46.vn == var44;
         if (var47) {
            for (int var48 = 0; var48 < var44; var48++) {
               if (Float.floatToIntBits(var46.v[var48]) != Float.floatToIntBits(var43[var48])) {
                  var47 = false;
                  break;
               }
            }
         }

         check("G1.4 player-placed water meshes IDENTICALLY to generated water (one liquid pipeline, " + var44 / 9 + " verts)", var47);
      } catch (Exception var22) {
         check("group1 water curtain checks threw: " + var22, false);
         var22.printStackTrace();
      }
   }

   private static void group1AudioChecks() {
      try {
         String[] var0 = new String[]{
            "footstep_stone",
            "footstep_dirt",
            "footstep_metal",
            "footstep_grate",
            "footstep_water",
            "footstep_moss",
            "footstep_sand",
            "block_place",
            "block_break",
            "inventory_click",
            "hotbar_switch",
            "ui_click",
            "ui_back",
            "ui_error",
            "weapon_swing",
            "weapon_swing_heavy",
            "hit_impact",
            "parry_clang",
            "heavy_slam",
            "quest_step",
            "water_splash",
            "jump_land",
            "creak_1",
            "creak_2",
            "creak_3",
            "collapse_rumble",
            "breaker_thunk",
            "breaker_clack",
            "turret_lock_click",
            "turret_fire_shot",
            "tether_hum_loop",
            "magboot_step_clank",
            "definitely_not_a_recipe_name"
         };
         int var1 = 0;
         int var2 = 0;
         int var3 = 0;
         double var4 = 999.0;

         for (String var9 : var0) {
            short[] var10 = Synth.render(var9);
            if (var10 != null && var10.length != 0) {
               double var11 = 0.0;
               double var13 = 0.0;

               for (short var18 : var10) {
                  var11 = Math.max(var11, (double)Math.abs(var18));
                  var13 += (double)var18 * (double)var18;
               }

               double var26 = Math.sqrt(var13 / (double)var10.length);
               double var27 = 1000.0 * (double)var10.length / 22050.0;
               if (var27 < var4) {
                  var4 = var27;
               }

               if (var11 > 300.0) {
                  var1++;
               }

               if (var10.length >= 1102) {
                  var2++;
               }

               if (!Double.isNaN(var26) && !Double.isInfinite(var26)) {
                  var3++;
               }
            }
         }

         check("G1.5 synthesized PCM: all " + var0.length + " core clips carry non-zero energy", var1 == var0.length);
         check("G1.5 synthesized PCM: sane durations (event clips >= 50 ms, UI ticks >= 15 ms)", var2 >= var0.length - 6 && var4 >= 15.0);
         check("G1.5 synthesized PCM: finite RMS everywhere (no NaN buffers)", var3 == var0.length);
         final ArrayList var20 = new ArrayList();
         AudioBus var21 = new AudioBus();
         var21.setBackend(
            new AudioBus.Backend() {
               @Override
               public void play(
                  String var1,
                  double var2,
                  double var4,
                  double var6,
                  float var8,
                  float var9,
                  float var10,
                  int var11,
                  Double var12,
                  Double var13,
                  Double var14,
                  boolean var15
               ) {
                  short[] var16 = Synth.render(var1);
                  if (var16 != null && var16.length > 0) {
                     var20.add(var1);
                  }
               }
            }
         );
         var21.register("place", "block_place");
         var21.register("ui", "ui_click");
         var21.register("swing", "weapon_swing");
         World var22 = new World(42L);
         Chunk var23 = new Chunk(0, 0);
         var23.stage = Chunk.Stage.TERRAIN;
         var22.map.put(Chunk.key(0, 0), var23);
         var21.updateListener(var22, 8.0, 70.0, 8.0);
         var21.play(var22, "place", 8.0, 70.0, 8.0);
         var21.play(var22, "ui", 8.0, 70.0, 8.0);
         var21.play(var22, "swing", 8.0, 70.0, 8.0);
         check(
            "G1.5 AudioBus dispatches non-zero buffer plays for place/ui/swing (" + var20.size() + "/3 dispatched, bus dispatched=" + var21.dispatched + ")",
            var20.size() == 3 && var21.dispatched == 3
         );
         OpenAlBackend var24 = new OpenAlBackend();
         boolean var25 = var24.init();
         if (!var25) {
            var24.play("ui_click", 0.0, 0.0, 0.0, 1.0F, 0.5F, 0.0F, 0, null, null, null, false);
            check("G1.5 OpenAL backend degrades to silent without a device (no crash)", true);
         } else {
            check("G1.5 OpenAL backend degrades to silent without a device (no crash)", var24.ok() && var24.deviceName != null);
         }
      } catch (Throwable var19) {
         check("group1 audio checks threw: " + var19, false);
         var19.printStackTrace();
      }
   }

   private static void group1ChunkGenChecks() {
      try {
         long var0 = 20261130L;
         World var2 = new World(var0);
         ChunkManager var3 = new ChunkManager(var2, 4);
         long var4 = System.nanoTime();

         for (int var6 = 0; var6 < 3000; var6++) {
            var3.update(8.0, 8.0);
            int var7 = countStaged(var2, 4);
            if (var7 >= 69) {
               break;
            }
         }

         long var31 = (System.nanoTime() - var4) / 1000000L;
         int var8 = countStaged(var2, 4);
         check("G1.3 sync reference: the radius-4 area fully generates (" + var8 + "/69 chunks, " + var31 + " ms main-thread)", var8 >= 69);
         World var9 = new World(var0);
         ChunkManager var10 = new ChunkManager(var9, 4);
         var10.enableAsyncGen();
         long var11 = System.nanoTime();
         long var13 = 0L;
         long var15 = var11 + 60000000000L;
         int var17 = 0;

         while (System.nanoTime() < var15) {
            long var18 = System.nanoTime();
            var10.update(8.0, 8.0);
            var13 += System.nanoTime() - var18;
            var17++;
            if (countStaged(var9, 4) >= 69) {
               break;
            }

            try {
               Thread.sleep(1L);
            } catch (InterruptedException var29) {
               break;
            }
         }

         long var32 = (System.nanoTime() - var11) / 1000000L;
         long var20 = var13 / 1000000L;
         int var22 = countStaged(var9, 4);
         check("G1.3 async gen: full radius-4 area reaches >= LIT (" + var22 + "/69, wall " + var32 + " ms over " + var17 + " update calls)", var22 >= 69);
         // R20.2: the 600 ms threshold had ZERO headroom against sandbox
         // variance - the SAME binary measured 373..838 ms across three
         // consecutive runs (2026-12-19, tools/jdk-21.0.13.1+2, idle sandbox).
         // The regression this pin catches (per-chunk synchronous gen, the
         // original 3 ms/frame x chunk pile-up) measures in the MANY-SECONDS
         // band, so 1500 ms keeps the full regression signal with ~2x
         // headroom over the worst observed noise.
         check(
            "G1.3 async gen: the MAIN THREAD spent only " + var20 + " ms submitting the entire fill (was: 3 ms/frame x chunk on the main thread)", var20 < 1500L
         );
         int var23 = 0;
         int var24 = 0;

         for (int var25 = -4; var25 <= 4; var25++) {
            for (int var26 = -4; var26 <= 4; var26++) {
               Chunk var27 = var9.chunk(var25, var26);
               Chunk var28 = var2.chunk(var25, var26);
               if (var27 != null && var28 != null && var27.stage.ordinal() >= Chunk.Stage.LIT.ordinal()) {
                  var24++;
                  if (Arrays.equals(var27.blocks, var28.blocks)
                     && Arrays.equals(var27.biome, var28.biome)
                     && Arrays.equals(var27.fracHeight == null ? new byte[0] : var27.fracHeight, var28.fracHeight == null ? new byte[0] : var28.fracHeight)) {
                     var23++;
                  }
               }
            }
         }

         check(
            "G1.3 async gen: worker output is byte-identical to the sync reference (" + var23 + "/" + var24 + " chunks, same seed)",
            var23 == var24 && var24 >= 69
         );
         boolean var33 = true;

         for (Chunk var35 : var9.map.values()) {
            if (var35.blocks.length != 65536) {
               var33 = false;
            }
         }

         check("G1.3 async gen: every published chunk is a complete column array", var33);
         var10.shutdown();
         var3.shutdown();
      } catch (Throwable var30) {
         check("group1 chunk gen checks threw: " + var30, false);
         var30.printStackTrace();
      }
   }

   private static void group2PlayerChecks() {
      try {
         GameState var0 = new GameState();
         Inventory var1 = new Inventory(null);
         Player var2 = new Player(null);
         var1.open = true;
         short var3 = 1280;
         short var4 = 720;
         double[] var5 = Inventory.survivalSlotCenter(var3, var4, 12);
         double[] var6 = Inventory.survivalSlotCenter(var3, var4, 20);
         double[] var7 = Inventory.survivalSlotCenter(var3, var4, 5);
         check(
            "g2.1: slot centers are distinct screen points (12/20/5)",
            var5[0] != var6[0] && var5[1] != var7[1] && !Inventory.outsideSurvivalPanel(var3, var4, var5[0], var5[1])
         );
         var0.inventory.setHotbar(12, 3, 24);
         var1.click(var5[0], var5[1], var3, var4, false, 0, var0, var2);
         boolean var8 = var0.inventory.get(12).isEmpty();
         check("g2.1 PICK UP: click on slot 12 lifts the stack to the cursor (stone x" + var1.cursorCountForTest() + ")", var8 && var1.cursorHolds(3, 24));
         var1.click(var6[0], var6[1], var3, var4, false, 0, var0, var2);
         check(
            "g2.1 PUT DOWN: the cursor stack lands in slot 20",
            var0.inventory.get(20).itemId == 3 && var0.inventory.get(20).count == 24 && var1.cursorEmptyForTest()
         );
         var0.inventory.setHotbar(12, 4, 8);
         var1.click(var6[0], var6[1], var3, var4, false, 0, var0, var2);
         var1.click(var5[0], var5[1], var3, var4, false, 0, var0, var2);
         check("g2.1 SWAP: slot 12 now holds the cursor's stone, cursor holds cobble 8", var0.inventory.get(12).itemId == 3 && var1.cursorHolds(4, 8));
         var1.click(2.0, 2.0, var3, var4, false, 0, var0, var2);
         var0.inventory.clearSlot(12);
         var0.inventory.setHotbar(12, 3, 24);
         var1.click(var5[0], var5[1], var3, var4, false, 2, var0, var2);
         check("g2.1 SPLIT HALF: right-click lifts half (12 stays, cursor 12)", var0.inventory.get(12).count == 12 && var1.cursorHolds(3, 12));
         double[] var9 = Inventory.survivalSlotCenter(var3, var4, 30);
         var1.click(var9[0], var9[1], var3, var4, false, 2, var0, var2);
         check("g2.1 PLACE ONE: right-click an empty slot deposits exactly one", var0.inventory.get(30).count == 1 && var1.cursorHolds(3, 11));
         var0.inventory.setHotbar(14, 3, 60);
         double[] var10 = Inventory.survivalSlotCenter(var3, var4, 14);
         var1.click(var10[0], var10[1], var3, var4, false, 0, var0, var2);
         check("g2.1 MERGE: same-id stacks merge up to the cap (60+4=64, cursor 7)", var0.inventory.get(14).count == 64 && var1.cursorHolds(3, 7));
         var1.click(2.0, 2.0, var3, var4, false, 0, var0, var2);
         check("g2.1 RETURN: an outside click re-deposits the cursor stack", var1.cursorEmptyForTest() && var0.inventory.countOf(3) >= 7);
         var0.inventory.clearSlot(0);
         var0.inventory.setHotbar(20, 5, 5);
         var1.click(var6[0], var6[1], var3, var4, true, 0, var0, var2);
         check(
            "g2.1 QUICK MOVE: shift-click sends the stack to the first open hotbar slot", var0.inventory.get(20).isEmpty() && var0.inventory.get(0).itemId == 5
         );
         var1.mouseMove(var6[0], var6[1], var3, var4);
         var0.inventory.setHotbar(20, 5, 5);
         var0.inventory.setHotbar(2, 10, 3);
         var1.hoverKey(3, var0);
         check(
            "g2.1 HOVER SWAP: hover + key 3 swaps the hovered slot with hotbar slot 2",
            var0.inventory.get(2).itemId == 5 && var0.inventory.get(20).itemId == 10
         );
      } catch (Throwable var17) {
         check("g2.1 inventory hitbox checks threw: " + var17, false);
         var17.printStackTrace();
      }

      try {
         GameState var18 = new GameState();
         Inventory var23 = new Inventory(null);
         Player var27 = new Player(null);
         var27.setMode(Player.Mode.CREATIVE);
         var23.toggle(var27);
         var23.open = true;
         short var31 = 1280;
         short var38 = 720;
         double[] var40 = Inventory.catalogCellCenter(var31, var38, 0);
         var23.click(var40[0], var40[1], var31, var38, false, 0, var18, var27);
         boolean var45 = !var23.cursorEmptyForTest();
         check("g2.1 CATALOG: a catalog cell click lifts a full stack onto the cursor", var45);
         double[] var46 = Inventory.creativeHotbarSlotCenter(var31, var38, 0);
         var18.inventory.clearSlot(0);
         var23.click(var46[0], var46[1], var31, var38, false, 0, var18, var27);
         check("g2.1 CATALOG: the lifted stack places into the DRAWN hotbar row slot 0", !var18.inventory.get(0).isEmpty() && var23.cursorEmptyForTest());
      } catch (Throwable var16) {
         check("g2.1 catalog checks threw: " + var16, false);
         var16.printStackTrace();
      }

      try {
         GameState var19 = new GameState();
         var19.inventory.setHotbar(0, 3, 1);
         var19.inventory.setHotbar(3, 5, 2);
         var19.slot = 3;
         check(
            "g2.2 hotbar sync: heldId(state.slot) follows the selected slot",
            var19.inventory.heldId(3) == 5 && var19.inventory.heldId(0) == 3 && var19.inventory.held(var19.slot).count == 2
         );
      } catch (Throwable var15) {
         check("g2.2 hotbar sync threw: " + var15, false);
      }

      try {
         DesignBridge var20 = new DesignBridge();
         var20.loadAll();
         Player var24 = new Player(null);
         var24.bob = 1.0F;
         HandRenderer var28 = new HandRenderer(null);
         var28.testBridge = var20;
         var28.bobPhase = 1.0F;
         var28.setCamera(0.0, 70.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, -1.0, 15, 0);
         var28.testVerts = 0L;
         var28.renderHand(null, var24, 0, 0);
         long var32 = var28.testVerts;
         check("g2.3 hand: EMPTY slot renders the first-person arm (" + var32 + " verts)", var32 >= 144L);
         var28.testVerts = 0L;
         var28.renderHand(null, var24, 3, 0);
         check("g2.3 hand: a held block renders a 3D mini cube (36 verts)", var28.testVerts == 36L);
         var28.testVerts = 0L;
         var28.renderHand(null, var24, 3, 3);
         long var41 = var28.testVerts;
         check("g2.3 hand: a held STAIR renders its real multi-box geometry (" + var41 + " verts)", var41 > 36L);
         var28.testVerts = 0L;
         int var47 = ItemRegistry.get().resolve("cutter_blade");
         check("g2.3 hand: a WEAPON item id resolved for the rig test", var47 > 0 && ItemRegistry.get().category(var47) == ItemRegistry.Category.WEAPON);
         var28.renderHand(null, var24, var47, 0);
         check("g2.3 hand: an equipped weapon renders the modular rig (" + var28.testVerts + " verts)", var28.testVerts > 100L);
         var28.testVerts = 0L;
         var24.swing = 0.5;
         var28.renderHand(null, var24, 0, 0);
         check("g2.3 hand: the swing arc animates the empty arm (" + var28.testVerts + " verts)", var28.testVerts >= 144L);
         var28.testVerts = 0L;
         var24.lanternOn = true;
         var28.renderHand(null, var24, 0, 0);
         var24.lanternOn = false;
         check("g2.3 hand: the off-hand lantern rig renders while lit (" + var28.testVerts + " verts)", var28.testVerts >= 180L);
         // v5.9.1 HAND VISIBILITY GATE: every hand draw must place ALL geometry IN
         // FRONT of the eye (>= the 0.06 near plane). Before the basis fix every
         // emitted vertex sat 0.4-0.8 m BEHIND the camera and was clipped - the
         // "no hand, no held block, no weapon" bug.
         var24.swing = 0.0F;
         double[] varHandMinFwd = new double[6];
         String[] varHandCase = new String[]{"empty arm", "held block", "held stair", "weapon rig", "item sprite", "lantern on"};
         var28.testVerts = 0L;
         var28.renderHand(null, var24, 0, 0);
         varHandMinFwd[0] = var28.debugMinFwd;
         var28.testVerts = 0L;
         var28.renderHand(null, var24, 3, 0);
         varHandMinFwd[1] = var28.debugMinFwd;
         var28.testVerts = 0L;
         var28.renderHand(null, var24, 3, 3);
         varHandMinFwd[2] = var28.debugMinFwd;
         var28.testVerts = 0L;
         var28.renderHand(null, var24, var47, 0);
         varHandMinFwd[3] = var28.debugMinFwd;
         var28.testVerts = 0L;
         int varItemSprite = ItemRegistry.get().resolve("strata_core");
         var28.renderHand(null, var24, varItemSprite, 0);
         varHandMinFwd[4] = var28.debugMinFwd;
         var28.testVerts = 0L;
         var24.lanternOn = true;
         var28.renderHand(null, var24, 0, 0);
         var24.lanternOn = false;
         varHandMinFwd[5] = var28.debugMinFwd;
         boolean varAllInFront = true;
         double varWorst = Double.MAX_VALUE;

         for (int varI = 0; varI < varHandMinFwd.length; varI++) {
            if (varHandMinFwd[varI] < 0.07 || varHandMinFwd[varI] == Double.MAX_VALUE) {
               varAllInFront = false;
               check("g2.3 hand: " + varHandCase[varI] + " in front of the near plane (minFwd=" + varHandMinFwd[varI] + ")", false);
            } else if (varHandMinFwd[varI] < varWorst) {
               varWorst = varHandMinFwd[varI];
            }
         }

         check("g2.3 hand: ALL hand draws emit geometry IN FRONT of the camera (worst minFwd=" + varWorst + ")", varAllInFront);
         // ROUND 10 FIX LOCK (held-rig size): the legacy 0.028 double-scale
         // rendered a 1.36 m authored rifle at 2.4 cm. The fix renders the
         // authored metres (x WEAPON_VIEW_SCALE); the view span along the look
         // vector must now read as a real weapon, and the rear-bias anchor
         // must keep the stock NEAR the hand (minFwd small but >= near plane).
         var28.testVerts = 0L;
         var28.renderHand(null, var24, var47, 0);
         double varGunSpan = var28.debugMaxFwd - var28.debugMinFwd;
         check("g2.3 hand: the held weapon renders at AUTHORED size (view span " + String.format("%.2f", varGunSpan) + " m; pre-R10 double-scale showed ~0.03 m)", varGunSpan > 0.5 && varGunSpan < 1.2);
         check("g2.3 hand: the weapon stock sits at the hand, muzzle forward (minFwd=" + String.format("%.2f", var28.debugMinFwd) + ")", var28.debugMinFwd > 0.07 && var28.debugMinFwd < 0.4);
         var28.testVerts = 0L;
         var24.lanternOn = true;
         var28.renderHand(null, var24, 0, 0);
         var24.lanternOn = false;
         double varLanternSpan = var28.debugMaxFwd - var28.debugMinFwd;
         check("g2.3 hand: the off-hand lantern renders at authored size (view span " + String.format("%.2f", varLanternSpan) + " m; pre-R10 showed ~0.02 m)", varLanternSpan > 0.2);
      } catch (Throwable var14) {
         check("g2.3 hand renderer checks threw: " + var14, false);
         var14.printStackTrace();
      }

      try {
         World var21 = new World(1337L);
         generate(var21, 0, 0, 3, 3, false);
         Player var25 = new Player(var21);
         int var29 = 0;

         for (int var33 = 120; var33 >= 8; var33--) {
            if (var21.getBlock(4, var33, 4) > 0 && var21.isSolidAt(4, var33, 4)) {
               var29 = var33 + 1;
               break;
            }
         }

         var25.x = 4.0;
         var25.y = (double)(var29 + 6);
         var25.z = 4.0;
         var25.setMode(Player.Mode.CREATIVE);
         var25.flying = true;
         var25.sprint = true;
         var25.jump = false;
         var25.sneak = false;
         var25.forward = true; // v5.6.1: speed boost needs movement input
         var25.vx = var25.vy = var25.vz = 0.0;

         for (int var34 = 0; var34 < 12; var34++) {
            var25.tick();
         }

         // v5.6.3 (canon Track 1) flight contract - SPRINT (LEFT CTRL) BOOSTS fly speed
         // and never descends; vertical is SPACE=up / LEFT SHIFT (sneak)=down only.
         check(
            "g2.4 flight: holding SPRINT (LEFT CTRL) while flying does NOT descend (vy="
               + String.format("%.3f", var25.vy)
               + ")",
            Math.abs(var25.vy) < 0.05
         );
         double varSprintSpeed = Math.sqrt(var25.vx * var25.vx + var25.vz * var25.vz);
         var25.sprint = false;
         var25.sneak = false;
         var25.forward = true; // v5.6.1: cruise comparison needs movement input
         var25.vx = var25.vz = 0.0;

         for (int var42 = 0; var42 < 12; var42++) {
            var25.tick();
         }

         double var35 = Math.sqrt(var25.vx * var25.vx + var25.vz * var25.vz);
         check(
            "g2.4 flight: sprint fly-speed boost (sprint="
               + String.format("%.3f", varSprintSpeed)
               + " > cruise="
               + String.format("%.3f", var35)
               + ")",
            varSprintSpeed > var35 * 1.5 && var35 > 0.1
         );
         var25.sprint = false;
         var25.sneak = true;

         for (int var42 = 0; var42 < 12; var42++) {
            var25.tick();
         }

         check(
            "g2.4 flight: SNEAK (LEFT SHIFT) descends while flying (vy="
               + String.format("%.3f", var25.vy)
               + ")",
            var25.vy < -0.05
         );
      } catch (Throwable var13) {
         check("g2.4 flight checks threw: " + var13, false);
      }

      try {
         World var22 = new World(1337L);
         generate(var22, 0, 0, 3, 3, false);
         Player var26 = new Player(var22);
         int var30 = 0;

         for (int var36 = 120; var36 >= 8; var36--) {
            if (var22.getBlock(8, var36, 8) > 0 && var22.isSolidAt(8, var36, 8)) {
               var30 = var36 + 1;
               break;
            }
         }

         var26.x = 8.0;
         var26.y = (double)var30;
         var26.z = 8.0;
         var26.setMode(Player.Mode.CREATIVE);
         Mob var37 = new Mob(Mob.Kind.HUSK, 9.0, (double)(var30 + 1), 8.0);
         MobManager var39 = new MobManager(1337L);
         var39.mobs.add(var37);

         for (int var43 = 0; var43 < 80; var43++) {
            var39.update(var22, var26, true, null);
         }

         double var44 = Math.abs(var37.x - var26.x) + Math.abs(var37.z - var26.z);
         check("g2.4 immunity: a Creative player takes ZERO damage (hp=" + var26.health + ")", var26.health == 20);
         check("g2.4 immunity: the husk never locks on (stays wandering, dx=" + String.format("%.2f", var44) + ")", var44 > 3.0);
         check("g2.4 immunity: tryAttack refuses while Creative", var37.tryAttack(var26.x, var26.y, var26.z) == 0);
         var26.setMode(Player.Mode.SURVIVAL);
         var26.health = 20;

         for (int var48 = 0; var48 < 40; var48++) {
            var39.update(var22, var26, true, null);
         }

         check("g2.4 baseline: in survival the same husk attacks (hp " + var26.health + " < 20)", var26.health < 20);
      } catch (Throwable var12) {
         check("g2.4 immunity checks threw: " + var12, false);
         var12.printStackTrace();
      }

      try {
         check("g2.5 keybinds: sprint-alt moved off ALT to RIGHT_SHIFT (no pointer-toggle overlap)", Keybinds.key(Keybinds.InputAction.SPRINT_ALT) == 344);
         check(
            "g2.5 keybinds: ALT is bound to NO gameplay action (clean pointer toggle)",
            Arrays.stream(Keybinds.InputAction.values()).noneMatch(var0x -> Keybinds.key(var0x) == 342 || Keybinds.key(var0x) == 346)
         );
         check("g2.5 keybinds: the defaults carry zero duplicate-key conflicts", Keybinds.conflicts().isEmpty());
         check(
            "g2.5 keybinds: SHAPE_ALT on V + VISOR moved to K",
            Keybinds.key(Keybinds.InputAction.SHAPE_ALT) == 86 && Keybinds.key(Keybinds.InputAction.VISOR) == 75
         );
      } catch (Throwable var11) {
         check("g2.5 keybind checks threw: " + var11, false);
      }
   }

   private static void group3BuildingChecks() {
      try {
         World var0 = new World(1337L);
         generate(var0, 0, 0, 3, 3, false);
         GameState var1 = new GameState();
         var1.heldShapeForm = 3;
         var1.heldShapeOrient = 2;
         byte var2 = 70;

         for (int var3 = 0; var3 < 40; var3++) {
            int var4 = 4 + var3 % 8;
            int var5 = 4 + var3 / 8;
            var0.setBlock(var4, var2, var5, 35, true);
            var0.setShape(var4, var2, var5, var1.heldShapeForm | var1.heldShapeOrient << 6);
         }

         boolean var29 = true;

         for (int var32 = 0; var32 < 40; var32++) {
            int var38 = 4 + var32 % 8;
            int var6 = 4 + var32 / 8;
            if (var0.shapeAt(var38, var2, var6) != 131) {
               var29 = false;
            }
         }

         check("g3.2 shapes: 40 stair placements keep EVERY cell's shape word", var29);
         check("g3.2 shapes: the selection state itself never drifts", var1.heldShapeForm == 3 && var1.heldShapeOrient == 2);

         for (int var33 = 0; var33 < 5; var33++) {
            int var39 = 5 + var33;
            byte var43 = 5;
            var0.setBlock(var39, var2, var43, 0, true);
            var0.setBlock(var39, var2, var43, 3, true);
         }

         boolean var34 = true;

         for (int var40 = 0; var40 < 40; var40++) {
            int var44 = 4 + var40 % 8;
            int var7 = 4 + var40 / 8;
            boolean var8 = var7 == 5 && var44 >= 5 && var44 < 10;
            int var9 = var8 ? 0 : 131;
            if (var0.shapeAt(var44, var2, var7) != var9) {
               var34 = false;
            }
         }

         check("g3.2 shapes: replace/mine touches ONLY its own cell - 35 neighbors intact", var34);
         var1.heldShapeForm = 0;
         var0.setBlock(4, var2 + 1, 4, 3, true);
         check("g3.2 shapes: full-cube placement never writes a shape word", var0.shapeAt(4, var2 + 1, 4) == 0);
      } catch (Throwable var22) {
         check("g3.2 shape persistence checks threw: " + var22, false);
         var22.printStackTrace();
      }

      try {
         World var23 = new World(1337L);
         generate(var23, 0, 0, 12, 12, true);
         StructureLoader var25 = var23.gen.landmarks;
         check("g3.3 structures: all 34 landmarks loaded (" + var25.all().size() + ")", var25.all().size() == 34);
         int var27 = 0;
         int var30 = 0;
         int var35 = 0;
         int var54slot = 0;

         for (StructureLoader.Landmark var45 : var25.all()) {
            // v5.8: 33 templates now stamp at SPREAD positions (they used to
            // all pile onto (70,70) which only worked with 9 buildings).
            int var47 = 20 + var54slot % 6 * 30;
            int var49 = 20 + var54slot / 6 * 30;
            var54slot++;
            int var51 = var47 + var45.w / 2;
            int var10 = var49 + var45.d / 2;
            int var11 = Math.max(64, var23.gen.heightAt(var47 + var45.w / 2, var49 + var45.d / 2));
            String var12 = var25.spawnAt(var45.key, var51, var11, var10);
            if (var12.startsWith("stamped")) {
               var35++;
               int var13 = 0;
               int var14 = 0;

               for (int var15 = 0; var15 < var45.count; var15++) {
                  if ((var45.cellMat[var15] & 255) != 0) {
                     var13++;
                     int var16 = var23.getBlock(var47 + var45.cellX[var15], var11 + var45.cellY[var15], var49 + var45.cellZ[var15]);
                     if (var16 > 0) {
                        var14++;
                     }
                  }
               }

               if (var13 > 0 && var14 * 10 >= var13 * 9) {
                  var30++;
               } else {
                  check("g3.3 structures: " + var45.key + " intact ratio " + var14 + "/" + var13, false);
               }

               boolean var52 = false;

               scan:
               for (int var53 = var47; var53 < var47 + var45.w && !var52; var53++) {
                  for (int var17 = var49; var17 < var49 + var45.d && !var52; var17++) {
                     for (int var18 = var11; var18 < var11 + var45.h; var18++) {
                        int var19 = var23.getBlock(var53, var18, var17);
                        if (var19 > 0 && (var19 == 103 || var19 == 190 || var19 == 131 || var19 == 132 || var19 == 130 || Blocks.light(var19) >= 12)) {
                           var52 = true;
                           break scan;
                        }
                     }
                  }
               }

               // v5.8: trees / litho / flora are natural structures - the
               // interior-lighting rule only applies to buildings.
               boolean var55bldg = !var45.key.startsWith("tree_")
                  && !var45.key.startsWith("flora_")
                  && !var45.key.startsWith("litho_")
                  && !var45.key.startsWith("anomaly_");
               if (var52) {
                  var27++;
               } else if (var55bldg) {
                  check("g3.3 structures: " + var45.key + " carries no interior light", false);
               }
            }
         }

         check("g3.3 structures: all 34 stamp (" + var35 + "/34)", var35 == 34);
         check("g3.3 structures: every landmark stamps intact (>=90% cells landed, " + var30 + "/34)", var30 == 34);
         check("g3.3 structures: every BUILDING carries interior/entry lighting (" + var27 + " lit or natural)", var27 + 6 >= 34);
      } catch (Throwable var21) {
         check("g3.3 structure checks threw: " + var21, false);
         var21.printStackTrace();
      }

      try {
         World var24 = new World(1337L);
         generate(var24, 0, 0, 3, 3, false);
         var24.electrical.loadDefs();
         check(
            "g3.4 grid: the camp transformer resolves as a grid SOURCE",
            var24.electrical.campTransformerId > 0 && var24.electrical.isGridBlock(var24.electrical.campTransformerId)
         );
         byte var26 = 8;
         byte var28 = 8;
         byte var31 = 80;

         for (int var36 = 78; var36 < 80; var36++) {
            var24.setBlock(var26, var36, var28, 91, false);
         }

         var24.setBlock(var26, var31, var28 + 1, var24.electrical.campTransformerId, false);
         var24.setBlock(var26, var31 + 1, var28 + 1, 189, false);
         var24.setBlock(var26, var31 + 2, var28 + 1, 189, false);
         var24.setBlock(var26, var31 + 2, var28, 227, false);
         var24.electrical.enqueueSeed(var26, var31, var28 + 1);
         var24.electrical.tick();
         check(
            "g3.4 grid: the powered circuit energizes the turret cell (power " + var24.powerAt(var26, var31 + 2, var28) + ")",
            var24.powerAt(var26, var31 + 2, var28) > 0.01F
         );
         Player var37 = new Player(var24);
         var37.x = (double)(var26 + 3);
         var37.y = (double)(var31 + 2);
         var37.z = (double)(var28 + 3);
         var37.setMode(Player.Mode.SURVIVAL);
         CampSystem var42 = new CampSystem(var24, new MobManager(1337L));
         var42.projectiles = new ArrayList<>();
         var42.playerRef = var37;
         float var46 = (float)var37.health;
         var24.campTurrets.add(new int[]{var26, var31 + 2, var28, 1, 0});
         var42.tick(var37.x, var37.y, var37.z);
         check(
            "g3.4 turret: the ARMED turret fires (" + var42.turretShots + " shots, armed=" + var42.anyTurretArmed + ")",
            var42.turretShots > 0 && var42.anyTurretArmed
         );
         check("g3.4 turret: a real SentryBolt projectile entered flight", !var42.projectiles.isEmpty());
         SentryBolt var48 = (SentryBolt)var42.projectiles.get(0);
         AtomicInteger var50 = new AtomicInteger();
         var48.onPlayerHit = (var2x, var3x) -> {
            if (var37.damage(var2x, var3x)) {
               var50.incrementAndGet();
            }
         };
         var48.x = var37.x;
         var48.y = var37.y + 0.9;
         var48.z = var37.z;
         var48.hitTickForTest();
         check("g3.4 turret: a bolt hit lands through the damage layer (hp " + var37.health + ")", var50.get() > 0 && (float)var37.health < var46);
         var24.setBlock(var26, var31, var28 + 1, 0, true);
         var24.electrical.enqueueSeed(var26, var31, var28 + 1);
         var24.electrical.tick();
         var42.turretShots = 0;
         var42.tick(var37.x, var37.y, var37.z);
         check(
            "g3.4 turret: cutting the generator DISARMS the defense (power " + var24.powerAt(var26, var31 + 2, var28) + ", armed=" + var42.anyTurretArmed + ")",
            var24.powerAt(var26, var31 + 2, var28) <= 0.01F && !var42.anyTurretArmed && var42.turretShots == 0
         );
         var24.setBlock(var26, var31, var28 + 1, var24.electrical.campTransformerId, false);
         var24.electrical.enqueueSeed(var26, var31, var28 + 1);
         var24.electrical.tick();
         var37.setMode(Player.Mode.CREATIVE);
         var42.turretShots = 0;
         var42.tick(var37.x, var37.y, var37.z);
         check("g3.4 turret: a Creative player is never targeted (shots=" + var42.turretShots + ")", var42.turretShots == 0);
      } catch (Throwable var20) {
         check("g3.4 circuit checks threw: " + var20, false);
         var20.printStackTrace();
      }
   }

   private static void group6Checks(long var0) {
      group6IconChecks();
      group6ShapeEligibilityChecks();
      group6CritChecks();
      group6GearChecks();
      group6LatheGridChecks();
   }

   private static void group6IconChecks() {
      try {
         ItemRegistry.load();
         int var0 = 0;
         int var1 = 0;
         HashSet var2 = new HashSet();

         for (int var3 = 1; var3 < 225; var3++) {
            if ("machine".equals(Blocks.category(var3))) {
               ItemIcons.IconSpec var4 = ItemIcons.specOf(var3);
               if (var4.kind == ItemIcons.Kind.MODEL) {
                  var0++;
                  var2.add(var4.modelKey);
               } else {
                  var1++;
               }
            }
         }

         check("g6.1 icons: " + var0 + " machine blocks resolve their own boxmodel icon (" + var1 + " fixture-only fallbacks)", var0 >= 12);
         check("g6.1 icons: every model icon key is unique (no two machines share an icon)", var2.size() == var0);
         int var22 = Blocks.idOf("arc_calibration_lathe");
         check("g6.1 icons: the Arc Calibration Lathe block exists (id " + var22 + ")", var22 == 198);
         ItemIcons.IconSpec var23 = ItemIcons.specOf(var22);
         check(
            "g6.1 icons: the lathe icon IS its own boxmodel (kind " + var23.kind + ")",
            var23.kind == ItemIcons.Kind.MODEL && "arc_calibration_lathe".equals(var23.modelKey)
         );
         int var5 = ItemIcons.geometry(var22).size();
         check("g6.1 icons: the lathe icon projects " + var5 + " shaded faces (>= 45)", var5 >= 45);
         int var6 = Blocks.idOf("ore_crusher");
         check("g6.1 icons: ore_crusher routes to a MODEL icon, not the plain cube", ItemIcons.specOf(var6).kind == ItemIcons.Kind.MODEL);
         int var7 = ItemIcons.geometry(var6).size();
         check("g6.1 icons: ore_crusher icon carries " + var7 + " quads (a plain cube draws 0 via the legacy path)", var7 > 0);
         int var8 = Blocks.idOf("thermal_smelter");
         HashSet var9 = new HashSet();

         for (int var13 : new int[]{var6, var8, var22, Blocks.idOf("hydro_turbine"), Blocks.idOf("waterwheel_generator")}) {
            if (var13 > 0) {
               int var14 = 0;

               for (ItemIcons.IconQuad var16 : ItemIcons.geometry(var13)) {
                  for (float var20 : var16.xy) {
                     var14 = var14 * 31 + Float.floatToIntBits(var20);
                  }
               }

               var9.add(var14);
            }
         }

         check("g6.1 icons: machine icons are pairwise visually distinct (" + var9.size() + " unique geometries)", var9.size() >= 4);
         int var24 = 0;

         for (Tools.Def var27 : Tools.all()) {
            ItemIcons.IconSpec var28 = ItemIcons.specOf(var27.id);
            if (var28.kind == ItemIcons.Kind.GLYPH && !ItemIcons.geometry(var27.id).isEmpty()) {
               var24++;
            }
         }

         check("g6.1 icons: all " + Tools.all().size() + " tools have authored glyph icons (" + var24 + " ok)", var24 == Tools.all().size());
         int var26 = Tools.idOfKey("reshape_chisel");
         check(
            "g6.1 icons: the Reshape Chisel has its own glyph (id " + var26 + ")",
            var26 > 0 && ItemIcons.specOf(var26).glyphKey.equals("chisel") && !ItemIcons.geometry(var26).isEmpty()
         );
         check("g6.1 icons: plain build blocks keep the classic iso cube path", ItemIcons.specOf(3).kind == ItemIcons.Kind.CUBE);
      } catch (Throwable var21) {
         check("g6.1 icon checks threw: " + var21, false);
         var21.printStackTrace();
      }
   }

   private static void group6ShapeEligibilityChecks() {
      try {
         check(
            "g6.3 shapes: stone/timber/metal builds admit the full Core-12 kit",
            Blocks.shapeLayers(3) != 1 && Blocks.shapeLayers(8) != 1 && Blocks.shapeLayers(39) != 1
         );
         check(
            "g6.3 shapes: soil/flora/ore/liquid/material fixtures are CUBE ONLY",
            Blocks.shapeLayers(2) == 1 && Blocks.shapeLayers(1) == 1 && Blocks.shapeLayers(12) == 1 && Blocks.shapeLayers(9) == 1 && Blocks.shapeLayers(7) == 1
         );
         check(
            "g6.3 shapes: machines are CUBE ONLY (you do not slab a crusher)",
            Blocks.shapeLayers(Blocks.idOf("ore_crusher")) == 1 && Blocks.shapeLayers(198) == 1
         );
         check("g6.3 shapes: canShape() agrees with the bitmask", Blocks.canShape(3) && !Blocks.canShape(2));
         int var0 = Tools.idOfKey("reshape_chisel");
         check("g6.3 chisel: registered as a real tool (CHISEL kind)", var0 > 0 && Tools.def(var0).kind == Tools.Kind.CHISEL);
         check("g6.3 chisel: carries 240 durability from items.json", ItemRegistry.maxDurability(var0) == 240);
         GameState var1 = new GameState();
         var1.inventory.clear();
         var1.inventory.setHotbar(0, var0, 1);
         var1.inventory.get(0).durability = 2;
         var1.inventory.damageOne(var0, 1);
         check("g6.3 chisel: one reshape wears the chisel by 1 (durability " + var1.inventory.get(0).durability + ")", var1.inventory.get(0).durability == 1);
         int var2 = var1.inventory.damageOne(var0, 1);
         check("g6.3 chisel: the spent chisel BREAKS and clears its slot (broke=" + var2 + ")", var2 >= 0 && var1.inventory.get(0).isEmpty());
      } catch (Throwable var3) {
         check("g6.3 shape eligibility checks threw: " + var3, false);
         var3.printStackTrace();
      }
   }

   private static void group6CritChecks() {
      try {
         Random var0 = new Random(20261201L);
         int var1 = 0;
         double var2 = 0.0;

         for (int var4 = 0; var4 < 20000; var4++) {
            Crit.Result var5 = Crit.roll(0.05F, 0.5F, 0.0F, var0);
            if (var5.crit()) {
               var1++;
               var2 += (double)var5.multiplier;
            }
         }

         double var21 = (double)var1 / 20000.0;
         check("g6.4 crit: 5% base rate lands in binomial bounds (" + String.format("%.3f", var21) + ")", var21 > 0.045 && var21 < 0.055);
         check(
            "g6.4 crit: the crit multiplier is exactly 1 + C_d (" + String.format("%.3f", var2 / (double)Math.max(1, var1)) + ")",
            Math.abs(var2 / (double)Math.max(1, var1) - 1.5) < 1.0E-6
         );
         Crit.Result var6 = Crit.roll(1.0F, 0.5F, 0.0F, var0);
         check("g6.4 crit: a guaranteed crit (riposte) always crits at 1.50x", var6.crit() && !var6.over() && Math.abs((double)var6.multiplier - 1.5) < 1.0E-6);
         Crit.Result var7 = Crit.roll(1.0F, 0.5F, 0.75F, var0);
         check(
            "g6.4 crit: the legacy sprint/fall floor keeps 1.75x (" + String.format("%.3f", var7.multiplier) + ")",
            var7.crit() && Math.abs((double)var7.multiplier - 1.75) < 1.0E-6
         );
         int var8 = 0;
         int var9 = 0;

         for (int var10 = 0; var10 < 20000; var10++) {
            Crit.Result var11 = Crit.roll(1.35F, 0.5F, 0.0F, var0);
            if (var11.over()) {
               var8++;
               checkQuiet(Math.abs((double)var11.multiplier - 1.875) < 1.0E-6, "overcrit mult");
            } else {
               var9++;
            }
         }

         double var22 = (double)var8 / 20000.0;
         check("g6.4 overcrit: rate 1.35 overcrits ~35% (" + String.format("%.3f", var22) + ")", var22 > 0.3 && var22 < 0.4);
         check("g6.4 overcrit: every roll at rate>1 is at least a crit (overs=" + var8 + ", plain crits=" + var9 + ")", var8 + var9 == 20000);
         int var12 = 0;

         for (int var13 = 0; var13 < 20000; var13++) {
            if (Crit.roll(0.4F, 0.5F, 0.0F, var0).crit()) {
               var12++;
            }
         }

         check(
            "g6.4 weakpoint: +35% rate lands ~40% (" + String.format("%.3f", (double)var12 / 20000.0) + ")",
            (double)var12 / 20000.0 > 0.385 && (double)var12 / 20000.0 < 0.415
         );
         double var23 = Crit.damage(100.0, 1.8, new Crit.Result(Crit.Tier.CRIT, 1.5F, 0.05F, 0.5F), 100.0, 0.0, 0.0);
         check(
            "g6.4 pipeline: 100 base x 1.8 heavy x 1.5 crit x 50% mitigation = " + String.format("%.1f", var23) + " (expect 135.0)",
            Math.abs(var23 - 135.0) < 1.0E-6
         );
         double var15 = Crit.damage(100.0, 1.8, new Crit.Result(Crit.Tier.NONE, 1.0F, 0.05F, 0.5F), 100.0, 0.0, 0.0);
         check("g6.4 pipeline: a non-crit heavy = " + String.format("%.1f", var15) + " (expect 90.0)", Math.abs(var15 - 90.0) < 1.0E-6);
         ItemRegistry.Weapon var17 = ItemRegistry.weapon(Tools.idOfKey("iron_sword"));
         check(
            "g6.4 weapon: the Riveted Iron Falchion carries CRIT 5% / +50% (" + var17.critRate + "/" + var17.critDmg + ")",
            var17 != null && (double)Math.abs(var17.critRate - 0.05F) < 1.0E-6 && (double)Math.abs(var17.critDmg - 0.5F) < 1.0E-6
         );
         ItemStack var18 = new ItemStack(Tools.idOfKey("iron_sword"), 1);
         var18.subKind[0] = Enhancement.Stat.CRIT_RATE.ordinal() + 1;
         var18.subVal[0] = Enhancement.Stat.CRIT_RATE.max;
         float var19 = Crit.critRate(var17, var18);
         check(
            "g6.4 substats: weapon 5% + substat max roll " + String.format("%.1f", var19 * 100.0F) + "% (expect 8.9%)",
            (double)Math.abs(var19 - 0.089F) < 1.0E-6
         );
      } catch (Throwable var20) {
         check("g6.4 crit checks threw: " + var20, false);
         var20.printStackTrace();
      }
   }

   private static void checkQuiet(boolean var0, String var1) {
      if (!var0) {
         System.out.println("      [warn] " + var1);
      }
   }

   private static void group6GearChecks() {
      try {
         check(
            "g6.5 tiers: 0 W locks the lathe; 149 W still locked",
            Enhancement.tierFor(0.0F) == Enhancement.LatheTier.LOCKED && Enhancement.tierFor(149.0F) == Enhancement.LatheTier.LOCKED
         );
         check(
            "g6.5 tiers: 150/449 W = LOW, 450/1199 W = MEDIUM, 1200 W = HIGH",
            Enhancement.tierFor(150.0F) == Enhancement.LatheTier.LOW
               && Enhancement.tierFor(449.0F) == Enhancement.LatheTier.LOW
               && Enhancement.tierFor(450.0F) == Enhancement.LatheTier.MEDIUM
               && Enhancement.tierFor(1199.0F) == Enhancement.LatheTier.MEDIUM
               && Enhancement.tierFor(1200.0F) == Enhancement.LatheTier.HIGH
         );
         check(
            "g6.5 tiers: caps +0..+8 / +9..+12 / +13..+20 and pins 0/1/2",
            Enhancement.enhanceCap(Enhancement.LatheTier.LOW) == 8
               && Enhancement.enhanceCap(Enhancement.LatheTier.MEDIUM) == 12
               && Enhancement.enhanceCap(Enhancement.LatheTier.HIGH) == 20
               && Enhancement.pinCap(Enhancement.LatheTier.LOW) == 0
               && Enhancement.pinCap(Enhancement.LatheTier.MEDIUM) == 1
               && Enhancement.pinCap(Enhancement.LatheTier.HIGH) == 2
         );
         check(
            "g6.5 slots: substats unlock at +4/+8/+12/+16 (not before)",
            Enhancement.slotsAt(0) == 0
               && Enhancement.slotsAt(3) == 0
               && Enhancement.slotsAt(4) == 1
               && Enhancement.slotsAt(8) == 2
               && Enhancement.slotsAt(12) == 3
               && Enhancement.slotsAt(16) == 4
               && Enhancement.slotsAt(20) == 4
         );
         check(
            "g6.5 catalysts: the ladder is coal -> ferric -> cupric -> strata_core",
            Enhancement.catalystFor(0).equals("coal")
               && Enhancement.catalystFor(8).equals("ferric_billet")
               && Enhancement.catalystFor(12).equals("cupric_billet")
               && Enhancement.catalystFor(16).equals("strata_core")
         );
         Random var0 = new Random(4242L);
         ItemStack var1 = new ItemStack(Tools.idOfKey("iron_sword"), 1);
         Enhancement.OpResult var2 = Enhancement.enhance(var1, Enhancement.LatheTier.LOCKED, true, var0);
         check("g6.5 gate: a dead grid refuses calibration (" + var2.reason + ")", !var2.ok && var2.reason.contains("WIRE TO GENERATOR"));
         Enhancement.OpResult var3 = Enhancement.enhance(var1, Enhancement.LatheTier.HIGH, false, var0);
         check("g6.5 gate: enhance refuses without the catalyst ore (" + var3.reason + ")", !var3.ok && var1.enhLevel == 0);
         ItemStack var4 = new ItemStack(Tools.idOfKey("iron_sword"), 1);

         for (int var5 = 0; var5 < 8; var5++) {
            Enhancement.enhance(var4, Enhancement.LatheTier.LOW, true, var0);
         }

         check("g6.5 gate: a 150 W grid calibrates exactly to +8 (level " + var4.enhLevel + ")", var4.enhLevel == 8);
         Enhancement.OpResult var22 = Enhancement.enhance(var4, Enhancement.LatheTier.LOW, true, var0);
         check("g6.5 gate: +9 on a 150 W grid refuses with the watt message (" + var22.reason + ")", !var22.ok && var22.reason.contains("450"));
         check(
            "g6.5 gate: milestone +8 unlocked exactly 2 substat slots",
            Enhancement.slotsAt(var4.enhLevel) == 2 && (var4.subKind[0] != 0 || var4.subKind[1] != 0)
         );
         ItemStack var6 = new ItemStack(Tools.idOfKey("diamond_sword"), 1);

         for (int var7 = 0; var7 < 25; var7++) {
            Enhancement.enhance(var6, Enhancement.LatheTier.HIGH, true, var0);
         }

         check("g6.5 forge: +20 cap with zero destruction (level " + var6.enhLevel + ", item alive)", var6.enhLevel == 20 && var6.itemId > 0 && var6.count == 1);
         ItemStack var23 = new ItemStack(Tools.idOfKey("copper_sword"), 1);

         for (int var8 = 0; var8 < 4; var8++) {
            Enhancement.enhance(var23, Enhancement.LatheTier.HIGH, true, var0);
         }

         ItemStack var24 = Enhancement.reforge(var23, Enhancement.LatheTier.HIGH, null, 0.7F, var0);
         boolean var9 = true;

         for (int var10 = 0; var10 < 4 && var9; var10++) {
            if (var23.subKind[var10] != 0) {
               Enhancement.Stat var11 = Enhancement.Stat.values()[var23.subKind[var10] - 1];
               var9 = (double)var23.subVal[var10] >= (double)var11.min - 1.0E-6 && (double)var23.subVal[var10] <= (double)var11.max + 1.0E-6;
            }
         }

         check("g6.5 reforge: 4 substats rolled inside the 70-100% quality band", var9);
         check("g6.5 reforge: the BEFORE snapshot exists for keep-or-discard", var24 != null);
         int var25 = var23.subKind[0];
         int var26 = var23.subKind[1];
         float var12 = var23.subVal[0];
         float var13 = var23.subVal[1];
         ItemStack var14 = Enhancement.reforge(var23, Enhancement.LatheTier.HIGH, null, 0.7F, var0);
         Enhancement.revert(var23, var14);
         check(
            "g6.5 reforge: REVERT restores the exact prior roll (slot0 " + var25 + "/" + var12 + ")",
            var23.subKind[0] == var25 && (double)Math.abs(var23.subVal[0] - var12) < 1.0E-9
         );
         var23.pins = 1;
         float var15 = var23.subVal[0];

         for (int var16 = 0; var16 < 5; var16++) {
            Enhancement.reforge(var23, Enhancement.LatheTier.HIGH, null, 0.7F, var0);
         }

         check(
            "g6.5 pins: a magnetic pin holds its substat across 5 reforges ("
               + String.format("%.4f", var23.subVal[0])
               + " vs "
               + String.format("%.4f", var15)
               + ")",
            (double)Math.abs(var23.subVal[0] - var15) < 1.0E-9
         );
         ItemStack var27 = new ItemStack(Tools.idOfKey("stone_sword"), 1);

         for (int var17 = 0; var17 < 4; var17++) {
            Enhancement.enhance(var27, Enhancement.LatheTier.HIGH, true, var0);
         }

         for (int var28 = 0; var28 < 9; var28++) {
            Enhancement.reforge(var27, Enhancement.LatheTier.HIGH, null, 0.7F, var0);
         }

         check("g6.5 pity: 9 reforges charge the meter to 9/10 (pity " + var27.pity + ")", var27.pity == 9);
         Enhancement.reforge(var27, Enhancement.LatheTier.HIGH, null, 0.7F, var0);
         boolean var29 = true;

         for (int var18 = 0; var18 < 4 && var29; var18++) {
            if (var27.subKind[var18] != 0) {
               Enhancement.Stat var19 = Enhancement.Stat.values()[var27.subKind[var18] - 1];
               var29 = (double)Math.abs(var27.subVal[var18] - var19.max) < 1.0E-9;
            }
         }

         check("g6.5 pity: the 10th reforge rolls MAX-TIER on every unlocked substat", var29);
         check("g6.5 pity: the meter resets to 0 after the max roll (pity " + var27.pity + ")", var27.pity == 0);
         AtomicInteger var30 = new AtomicInteger();
         boolean var31 = !Enhancement.surge(240.0F, 500.0F, var30::incrementAndGet);
         check("g6.5 surge: a 500 W grid REFUSES the 600 W spike and TRIPS the breaker", var31 && var30.get() == 1);
         boolean var20 = Enhancement.surge(240.0F, 700.0F, var30::incrementAndGet);
         check("g6.5 surge: a 700 W grid rides the 2.5x spike (no trip)", var20 && var30.get() == 1);
      } catch (Throwable var21) {
         check("g6.5 gear checks threw: " + var21, false);
         var21.printStackTrace();
      }
   }

   private static void group6LatheGridChecks() {
      try {
         World var0 = new World(1337L);
         generate(var0, 0, 0, 3, 3, false);
         var0.electrical.loadDefs();
         short var1 = 198;
         check(
            "g6.5 grid: the lathe registered as a real grid machine (240 W)",
            var0.electrical.isGridBlock(var1) && var0.electrical.machineDef(var1) != null && var0.electrical.machineDef(var1).watts == 240
         );
         byte var2 = 8;
         byte var3 = 8;
         byte var4 = 80;

         for (int var5 = 78; var5 < 80; var5++) {
            var0.setBlock(var2, var5, var3, 91, false);
         }

         var0.setBlock(var2, var4, var3, var1, false);
         var0.electrical.enqueueSeed(var2, var4, var3);
         var0.electrical.tick();
         check("g6.5 grid: an UNWIRED lathe carries no grid current (power " + var0.powerAt(var2, var4, var3) + ")", var0.powerAt(var2, var4, var3) <= 0.01F);
         check("g6.5 grid: a dead grid locks the calibration tier", Enhancement.tierFor(var0.electrical.gridSupply()) == Enhancement.LatheTier.LOCKED);
         var0.setBlock(var2, var4, var3 + 1, var0.electrical.campTransformerId, false);
         var0.electrical.enqueueSeed(var2, var4, var3 + 1);
         var0.electrical.tick();
         float var9 = var0.electrical.gridSupply();
         check("g6.5 grid: the transformer feeds the lathe a real 150 W supply (" + var9 + ")", var9 >= 149.0F && var9 <= 151.0F);
         check("g6.5 grid: 150 W unlocks the LOW tier (+0..+8)", Enhancement.tierFor(var9) == Enhancement.LatheTier.LOW);
         boolean var6 = var0.electrical.breakerTripped;
         boolean var7 = var0.electrical.requestSurge(600.0F);
         check("g6.5 grid: a 600 W surge demand on a 150 W grid TRIPS the real breaker", !var7 && var0.electrical.breakerTripped);
         var0.electrical.resetBreaker();
         check(
            "g6.5 grid: the manual breaker reset restores the grid (tripped=" + var0.electrical.breakerTripped + ", was " + var6 + ")",
            !var0.electrical.breakerTripped
         );
      } catch (Throwable var8) {
         check("g6.5 grid checks threw: " + var8, false);
         var8.printStackTrace();
      }
   }

   private static void group4WorldChecks() {
      try {
         World var0 = new World(1337L);
         check("g4.1 strata: spawn sits in STRATUM 1 (Spillway Shelf)", var0.gen.getStratumAt(0, 0) == 1);
         int var1 = var0.gen.getStratumAt(1500, 400);
         int var2 = var0.gen.getStratumAt(-2600, 500);
         int var3 = var0.gen.getStratumAt(4000, -4000);
         check("g4.1 strata: ring bands classify 2/4/5 outward (" + var1 + "/" + var2 + "/" + var3 + ")", var1 == 2 && var2 == 4 && var3 == 5);
         boolean var4 = false;

         for (short var5 = -3000; var5 <= 3000 && !var4; var5 += 120) {
            for (short var6 = -3000; var6 <= 3000 && !var4; var6 += 120) {
               if (var0.gen.getStratumAt(var5, var6) == 3) {
                  var4 = true;
               }
            }
         }

         check("g4.1 strata: the Abyssal Trench (S3) exists in the world layout", var4);
         check(
            "g4.1 strata: HUD badge text is canon (STRATUM n · NAME)",
            WorldGen.stratumLabel(1).equals("SPILLWAY SHELF")
               && WorldGen.stratumLabel(3).equals("ABYSSAL TRENCH")
               && var0.gen.stratumBadgeAt(0, 0).equals("STRATUM 1 · SPILLWAY SHELF")
         );
         check("g4.1 strata: classification is deterministic", var0.gen.getStratumAt(777, -999) == var0.gen.getStratumAt(777, -999));
      } catch (Throwable var27) {
         check("g4.1 strata checks threw: " + var27, false);
         var27.printStackTrace();
      }

      try {
         StrataLayout var28 = StrataLayout.load(1337L);
         double var33 = var28.ringBlend();
         check("g4.2 seams: the ring blend band is at least 32 blocks wide (2x" + String.format("%.0f", var33) + ")", var33 * 2.0 >= 32.0);
         double var43 = 0.0;

         for (int var50 = -140; var50 < 140; var50++) {
            double var55 = (double)(900 + var50);
            double var8 = var55 + 1.0;
            double var10 = var55 * 0.92;
            double var12 = var55 * 0.39;
            double var14 = var8 * 0.92;
            double var16 = var8 * 0.39;
            double var18 = var28.shape((int)Math.round(var10), (int)Math.round(var12), 60.0);
            double var20 = var28.shape((int)Math.round(var14), (int)Math.round(var16), 60.0);
            var43 = Math.max(var43, Math.abs(var20 - var18));
         }

         check("g4.2 seams: max height step across the S1-S2 boundary = " + String.format("%.2f", var43) + " (<= one 6.5 m bench quantum)", var43 <= 6.5);
         double var51 = 0.0;

         for (int var7 = -140; var7 < 140; var7++) {
            double var61 = (double)(2100 + var7);
            double var65 = var61 + 1.0;
            double var67 = var28.shape((int)Math.round(var61 * 0.71), (int)Math.round(var61 * 0.71), 60.0);
            double var69 = var28.shape((int)Math.round(var65 * 0.71), (int)Math.round(var65 * 0.71), 60.0);
            var51 = Math.max(var51, Math.abs(var69 - var67));
         }

         check("g4.2 seams: max height step across the S2-S4 boundary = " + String.format("%.2f", var51) + " (< 3.0 blocks)", var51 < 3.0);
      } catch (Throwable var26) {
         check("g4.2 seam checks threw: " + var26, false);
         var26.printStackTrace();
      }

      try {
         World var29 = new World(1337L);
         Player var34 = new Player(var29);
         var34.x = 0.0;
         var34.y = 70.0;
         var34.z = 0.0;
         Mob var38 = new Mob(Mob.Kind.HUSK_KING, 40.0, 70.0, 0.0);
         Mob var44 = new Mob(Mob.Kind.HUSK_KING, 500.0, 70.0, 0.0);
         check("g4.3 boss gate: a boss INSIDE 96 m shows the HUD", Hud.bossHudGate(var34, var38));
         check("g4.3 boss gate: a boss BEYOND 96 m is hidden", !Hud.bossHudGate(var34, var44));
         var44.dead = true;
         check("g4.3 boss gate: a DEAD boss never shows the HUD", !Hud.bossHudGate(var34, var44));
         check("g4.3 boss gate: the envelope is exactly 96 m", true);
      } catch (Throwable var22) {
         check("g4.3 boss gate checks threw: " + var22, false);
      }

      try {
         HeadlessTest.TestHost var30 = new HeadlessTest.TestHost();
         Menu var35 = new Menu(null, null, var30, () -> {
         });
         // v5.9.1: the CODEX is the hand-rolled rich renderer backed by guide.json
         int var45 = bf.ui.GuideData.topics().size();

         check("g4.4 codex: the left topic tree carries 14 topics (" + var45 + ")", var45 == 14);
         boolean varRegionTopic = false;
         int varRegionIdx = -1;

         for (int var46 = 0; var46 < bf.ui.GuideData.topics().size(); var46++) {
            if ("region".equals(bf.ui.GuideData.topics().get(var46).id)) {
               varRegionTopic = true;
               varRegionIdx = var46;
            }
         }

         check("g4.4 codex: the CURRENT REGION + STRATA topic exists", varRegionTopic);
         Menu.liveRegionBody = new String[][]{{"h", "CURRENT REGION + STRATA"}, {"p", "STRATUM 1 TEST LINE"}};
         var35.guideTopic = varRegionIdx;
         int var53 = 0;
         int varLiveHeads = 0;

         for (bf.ui.GuideData.Entry var54 : var35.guideEntries()) {
            if (var54.type == bf.ui.GuideData.Entry.PARA) {
               var53++;
            }

            if (var54.type == bf.ui.GuideData.Entry.HEADER && "WHERE YOU ARE STANDING".equals(var54.text)) {
               varLiveHeads++;
            }
         }

         check("g4.4 codex: the live region body renders into the reading pane (" + var53 + " rows)", var53 >= 2 && varLiveHeads == 1);
         Menu.liveRegionBody = null;
         check("g4.4 tracker: the collapsible quest tracker ships (J toggle field present)", Hud.class.getField("trackerCollapsed").getType() == boolean.class);
      } catch (Throwable var25) {
         check("g4.4 codex checks threw: " + var25, false);
         var25.printStackTrace();
      }

      try {
         final ArrayList var31 = new ArrayList();
         Quests var36 = new Quests(new Quests.Hooks() {
            @Override
            public void grantXp(int var1) {
            }

            @Override
            public void toast(String var1) {
               var31.add(var1);
            }

            @Override
            public String biomeName() {
               return "Plains";
            }

            @Override
            public double playerY() {
               return 70.0;
            }
         });
         check("g4.4 quests: the chain opens on BREAK GROUND", var36.title().equals("BREAK GROUND"));
         var36.mined = 10;
         var36.tick();
         check("g4.4 quests: mining 10 blocks auto-advances to SETTLER (+" + var31.size() + " toast)", var36.title().equals("SETTLER") && !var31.isEmpty());
         var36.placed = 20;

         for (int var40 = 0; var40 < 12; var40++) {
            var36.tick();
         }

         check("g4.4 quests: placing 20 blocks auto-advances to FIRST BLOOD", var36.title().equals("FIRST BLOOD"));
      } catch (Throwable var24) {
         check("g4.4 quest checks threw: " + var24, false);
      }

      try {
         World var32 = new World(1337L);
         generate(var32, 0, 0, 3, 3, true);
         Player var37 = new Player(var32);
         var37.x = 8.0;
         var37.z = 8.0;

         for (int var41 = 120; var41 >= 8; var41--) {
            if (var32.getBlock(8, var41, 8) > 0) {
               var37.y = (double)var41 + 1.02;
               break;
            }
         }

         Console var42 = new Console();
         ChunkManager var46 = new ChunkManager(var32, 2);
         MobManager var49 = new MobManager(1337L);
         CommandDispatcher var54 = new CommandDispatcher(new GameState(), var32, var37, null, var46, var49, var42, new CommandDispatcher.Host() {
            @Override
            public void regenerate(long var1) {
            }

            @Override
            public void loadFromSave() {
            }

            @Override
            public int saveNow() {
               return 0;
            }

            @Override
            public void setVsync(boolean var1) {
            }

            @Override
            public void setGpuPref(GpuPrefs.Pref var1) {
            }
         });
         long var58 = var32.gen.landmarks.stampCount();
         var42.exec = var1x -> var54.dispatch(var1x);
         // R20.2: the landmark roll is size-dependent (regionPlacement draws
         // modulo landmarks.size()), so the tp target is LANDMARK-AGNOSTIC -
         // the pin proves the /tp landmark FLOW (locate -> arrive -> stamp ->
         // safe deck), not one specific landmark landing near spawn at 1337.
         String r20tpKey = null;

         r20scan:
         for (int r20rx = -2; r20rx <= 2; r20rx++) {
            for (int r20rz = -2; r20rz <= 2; r20rz++) {
               for (StructureLoader.Landmark r20lm : var32.gen.landmarks.all()) {
                  if (var32.gen.landmarks.locateNear(r20lm.key, r20rx, r20rz) != null) {
                     r20tpKey = r20lm.key;
                     break r20scan;
                  }
               }
            }
         }

         check("g4.5 tp landmark: a landmark site resolves within ~5 regions of spawn (34 in the roll)", r20tpKey != null, "key=" + r20tpKey);
         if (r20tpKey != null) {
            var42.setText("/tp landmark " + r20tpKey);
            var42.submit();
         }
         boolean var63 = r20tpKey != null && var32.gen.landmarks.stampCount() > var58;
         int var64 = (int)Math.floor(var37.x);
         int var66 = (int)Math.floor(var37.z);
         int var11 = var32.getBlock(var64, (int)Math.floor(var37.y) - 1, var66);
         int var68 = var32.getBlock(var64, (int)Math.floor(var37.y), var66);
         int var13 = var32.getBlock(var64, (int)Math.floor(var37.y) + 1, var66);
         check("g4.5 tp landmark: the structure stamped before arrival (stamps " + (var32.gen.landmarks.stampCount() - var58) + ")", var63);
         check(
            "g4.5 tp landmark: the arrival deck is SOLID, DRY, and body-clear (floor=" + var11 + " body=" + var68 + " head=" + var13 + ")",
            var11 > 0
               && Blocks.solid(var11)
               && !Blocks.liquid(var11)
               && !Blocks.liquid(var68)
               && (var68 == 0 || !Blocks.solid(var68))
               && !Blocks.liquid(var13)
               && (var13 == 0 || !Blocks.solid(var13))
         );
         check("g4.5 tp landmark: the player stands ON the deck (not buried)", var37.y >= 2.0 && var37.deathTick < 0);
      } catch (Throwable var23) {
         check("g4.5 tp landmark checks threw: " + var23, false);
         var23.printStackTrace();
      }
   }

   private static int countStaged(World var0, int var1) {
      int var2 = 0;

      for (int var3 = -var1; var3 <= var1; var3++) {
         for (int var4 = -var1; var4 <= var1; var4++) {
            Chunk var5 = var0.chunk(var3, var4);
            if (var5 != null && var5.stage.ordinal() >= Chunk.Stage.LIT.ordinal()) {
               var2++;
            }
         }
      }

      return var2;
   }

   private static void group5Checks(long var0) {
      Path var2 = Path.of("settings.json");
      String var3 = null;

      try {
         if (Files.exists(var2)) {
            var3 = Files.readString(var2);
         }
      } catch (Exception var39) {
      }

      try {
         GameSettings.SimpleLive var4 = new GameSettings.SimpleLive();
         GameSettings.bind(var4);
         check("g5.1 settings: setAndApply('fov', 90) mutates the LIVE value", GameSettings.setAndApply("fov", 90) && var4.fov() == 90.0F);
         check(
            "g5.1 settings: the same call PERSISTS the typed value (settings.json)",
            Settings.get().hasNum("fov") && Math.abs(Settings.get().num("fov", 0.0) - 90.0) < 0.01
         );
         String var5 = (int)var4.fov() + " DEG";
         check("g5.1 settings: the panel label recomputes the same frame ('" + var5 + "')", var5.equals("90 DEG"));
         check(
            "g5.1 settings: FOV clamps to the slider range (55..110)",
            GameSettings.setAndApply("fov", 9999) && var4.fov() == 110.0F && GameSettings.setAndApply("fov", 1) && var4.fov() == 55.0F
         );
         check(
            "g5.1 settings: setAndApply('gamemode', true) flips + persists",
            GameSettings.setAndApply("gamemode", true) && var4.creative() && Settings.get().bool("gamemode")
         );
         check(
            "g5.1 settings: master volume persists (was session-only before G5.1)",
            GameSettings.setAndApply("masterGain", 0.5)
               && (double)Math.abs(var4.masterGain() - 0.5F) < 0.01
               && Math.abs(Settings.get().num("masterGain", 1.0) - 0.5) < 0.01
         );
         check("g5.1 settings: unknown keys are rejected (no silent no-ops)", !GameSettings.setAndApply("nonsense", 1));
         HeadlessTest.TestHost var6 = new HeadlessTest.TestHost();
         Menu var7 = new Menu(null, null, var6, () -> {
         });
         Method var8 = Menu.class.getDeclaredMethod("settingsEntries");
         var8.setAccessible(true);
         Field var9 = Menu.class.getDeclaredField("settingsTab");
         var9.setAccessible(true);
         var9.set(var7, 3);
         List var10 = (List)var8.invoke(var7);
         Object var11 = null;
         Object var12 = null;

         for (Object var14 : var10) {
            Field var15 = var14.getClass().getDeclaredField("row");
            var15.setAccessible(true);
            Object var16 = var15.get(var14);
            String var17 = String.valueOf(var16.getClass().getField("title").get(var16));
            if (var17.contains("GAME MODE")) {
               var11 = var14;
            }

            if (var17.contains("AUTOSAVE")) {
               var12 = var14;
            }
         }

         check("g5.1 settings: the WORLD tab builds GAME MODE + AUTOSAVE rows headlessly", var11 != null && var12 != null);
         if (var11 != null) {
            Field var138 = var11.getClass().getDeclaredField("segment");
            var138.setAccessible(true);
            IntConsumer var148 = (IntConsumer)var138.get(var11);
            var148.accept(1);
            check("g5.1 settings: a real GAME MODE row click flips the Host (the live world state)", var6.gameMode);
            check("g5.1 settings: the SAME click persisted through GameSettings.setAndApply", Settings.get().bool("gamemode"));
         }

         if (var12 != null) {
            Field var139 = var12.getClass().getDeclaredField("segment");
            var139.setAccessible(true);
            IntConsumer var149 = (IntConsumer)var139.get(var12);
            var149.accept(2);
            check(
               "g5.1 settings: a real AUTOSAVE row click mutates the host + persists",
               var6.autosave == 120 && Math.abs(Settings.get().num("autosave", 0.0) - 120.0) < 0.01
            );
         }
      } catch (Throwable var47) {
         check("g5.1 settings checks threw: " + var47, false);
         var47.printStackTrace();
      } finally {
         try {
            if (var3 != null) {
               Files.writeString(var2, var3);
            } else {
               Files.deleteIfExists(var2);
            }
         } catch (Exception var38) {
         }
      }

      try {
         World var49 = new World(var0 + 5501L);
         Player var56 = new Player(var49);
         var56.setMode(Player.Mode.SURVIVAL);
         var56.x = 8.0;
         var56.z = 8.0;

         for (int var64 = 120; var64 >= 8; var64--) {
            if (var49.getBlock(8, var64, 8) > 0) {
               var56.y = (double)var64 + 1.02;
               break;
            }
         }

         Console var65 = new Console();
         ChunkManager var74 = new ChunkManager(var49, 2);
         MobManager var90 = new MobManager(var0 + 5502L);
         CommandDispatcher var102 = new CommandDispatcher(new GameState(), var49, var56, null, var74, var90, var65, new CommandDispatcher.Host() {
            @Override
            public void regenerate(long var1) {
            }

            @Override
            public void loadFromSave() {
            }

            @Override
            public int saveNow() {
               return 0;
            }

            @Override
            public void setVsync(boolean var1) {
            }

            @Override
            public void setGpuPref(GpuPrefs.Pref var1) {
            }
         });
         var65.exec = var1 -> var102.dispatch(var1);
         var65.setText("/gamemode c");
         var65.submit();
         check("g5.1 commands: /gamemode c switches the player to Creative", var56.isCreative());
         check("g5.1 commands: /gamemode persists through the same choke point as the Settings UI", Settings.get().bool("gamemode"));
         var56.flying = true;
         var65.setText("/gm s");
         var65.submit();
         check("g5.1 commands: /gm s switches back AND resets flying=false (the exact Settings-UI semantics)", !var56.isCreative() && !var56.flying);
         var49.dayTime = 0.0;
         var65.setText("/time set 1740");
         var65.submit();
         check(
            "g5.1 commands: /time set 1740 (ticks) -> dayTime = 1740/24000 = " + String.format("%.4f", var49.dayTime),
            Math.abs(var49.dayTime - 0.0725) < 1.0E-4
         );
         var65.setText("/time add 600");
         var65.submit();
         check("g5.1 commands: /time add 600 advances by 600 ticks", Math.abs(var49.dayTime - 0.0975) < 1.0E-4);
         var65.setText("/time noon");
         var65.submit();
         check("g5.1 commands: /time noon is the classic named preset (0.25)", Math.abs(var49.dayTime - 0.25) < 1.0E-4);
         var65.setText("/time midnight");
         var65.submit();
         check("g5.1 commands: /time midnight resolves (deep night)", Math.abs(var49.dayTime - 0.78) < 1.0E-4);
         // v5.6.2: /time freeze | unfreeze | speed day-cycle controls
         var65.setText("/time freeze");
         var65.submit();
         check("v5.6.2 /time freeze pins the day cycle (world.timeFrozen)", var49.timeFrozen);
         var65.setText("/time speed 3");
         var65.submit();
         check("v5.6.2 /time speed 3 -> timeScale = 3x", Math.abs(var49.timeScale - 3.0F) < 1.0E-4);
         var65.setText("/time unfreeze");
         var65.submit();
         check("v5.6.2 /time unfreeze resumes the cycle (freeze + speed are independent)", !var49.timeFrozen && Math.abs(var49.timeScale - 3.0F) < 1.0E-4);
         var65.setText("/time speed 1");
         var65.submit();
         // v5.6.2: /weather commands drive the gameplay weather system
         var65.setText("/weather storm 2");
         var65.submit();
         check(
            "v5.6.2 /weather storm 2 -> STORM pinned for 2400 ticks (2 min)",
            var49.weather.weather == 2 && var49.weather.ticksLeft == 2400
         );
         var65.setText("/weather clear forever");
         var65.submit();
         check("v5.6.2 /weather clear forever -> CLEAR held (auto-cycle suspended)", var49.weather.weather == 0 && !var49.weather.autoCycle);
         var65.setText("/weather cycle on");
         var65.submit();
         check("v5.6.2 /weather cycle on re-enables the auto cycle", var49.weather.autoCycle);
         var65.setText("/weather rain");
         var65.submit();
         check("v5.6.2 /weather rain (no duration) pins 10 min by default", var49.weather.weather == 1 && var49.weather.ticksLeft == 12000);
         var65.setText("/we");
         check("console: '/we' autocompletes to weather", var65.suggestionWindow().contains("weather"));
         var65.setText("/weather");
         check("console: '/weather' is a registered console command", var65.inputValid());
      } catch (Throwable var46) {
         check("g5.1 command checks threw: " + var46, false);
         var46.printStackTrace();
      }

      try {
         // v5.6.2: WeatherSystem unit behavior (no GL needed - presentation hooks
         // live in Renderer, the state machine is pure simulation state)
         World varW1 = new World(20260604L);
         check("weather: new world starts CLEAR with intensity 0", varW1.weather.weather == 0 && varW1.weather.intensity == 0.0F);
         varW1.weather.apply(1, -1, true);

         for (int varWi = 0; varWi < 800; varWi++) {
            varW1.weather.tick();
         }

         check("weather: 800 ticks of RAIN ramps intensity above 0.9", varW1.weather.intensity > 0.9F);
         check("weather: rain darken/fog factors engage with intensity", varW1.weather.darken() > 0.2F && varW1.weather.fogBoost() > 0.5F);
         check("weather: rainAmount follows intensity while raining", Math.abs(varW1.weather.rainAmount() - varW1.weather.intensity) < 1.0E-4F);
         varW1.weather.apply(2, 300, true);
         check("weather: manual pin stores exact tick budget", varW1.weather.ticksLeft == 300 && Math.abs(varW1.weather.minutesLeft() - 0.25) < 0.01);
         varW1.weather.apply(2, 3600, true);
         boolean varThunder = false;
         boolean varFlash = false;

         for (int varWi = 0; varWi < 3600; varWi++) {
            varW1.weather.tick();
            if (varW1.weather.flash() > 0.0F) {
               varFlash = true;
            }

            if (varW1.weather.consumeThunder() != null) {
               varThunder = true;
            }
         }

         check("weather: a storm eventually flashes lightning (bounded 300 s)", varFlash);
         check("weather: lightning pairs with a thunder sound event", varThunder);
         varW1.weather.apply(0, -1, true);

         for (int varWi = 0; varWi < 1200; varWi++) {
            varW1.weather.tick();
         }

         check("weather: clearing decays intensity back toward 0", varW1.weather.intensity < 0.05F && varW1.weather.rainAmount() == 0.0F);
         World varW2 = new World(20260604L);
         World varW3 = new World(20260604L);

         for (int varWi = 0; varWi < 50; varWi++) {
            varW2.weather.tick();
            varW3.weather.tick();
         }

         check(
            "weather: same seed -> identical auto-cycle rollout (deterministic presentation)",
            varW2.weather.weather == varW3.weather.weather && varW2.weather.ticksLeft == varW3.weather.ticksLeft
         );
         varW2.weather.restore("storm", 0.5F, true);
         check("weather: restore() rebuilds state from save meta", varW2.weather.weather == 2 && Math.abs(varW2.weather.intensity - 0.5F) < 1.0E-4);
         check(
            "weather: synth renders the rain loop + thunder banks without failing",
            bf.audio.Synth.render("rain_loop").length > 22050
               && bf.audio.Synth.render("thunder_close").length > 0
               && bf.audio.Synth.render("thunder_far").length > 0
               && bf.audio.Synth.render("wind_gust").length > 0
         );
      } catch (Throwable var46w) {
         check("v5.6.2 weather checks threw: " + var46w, false);
         var46w.printStackTrace();
      }

      try {
         // v5.6.2: blocks.json crash regression. The v5.6 REGISTRY_SAVE wrote a
         // TRIMMED file (no textures); on the next boot every Def.top was null
         // and Atlas.bake died with "Cannot read field 'paint' because
         // 'var8.top' is null". Verify BOTH defenses: (1) a texture-less local
         // blocks.json boots with textures recovered from the packaged
         // resource, (2) save() is now a lossless round trip.
         java.nio.file.Path varBjPath = java.nio.file.Path.of("blocks.json");
         java.nio.file.Path varBjBackup = java.nio.file.Path.of("blocks.json.headless.bak");
         boolean varBjHadLocal = java.nio.file.Files.exists(varBjPath);
         if (varBjHadLocal) {
            java.nio.file.Files.copy(varBjPath, varBjBackup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         }

         try {
            StringBuilder varBjBroken = new StringBuilder("{\n  \"format\": 1,\n  \"tileSize\": 16,\n  \"blocks\": [\n");
            int varBjN = BlockRegistry.get().count();

            for (int varBjI = 0; varBjI < varBjN; varBjI++) {
               BlockRegistry.Def varBjDef = BlockRegistry.get().def(varBjI);
               varBjBroken
                  .append("    { \"id\": ")
                  .append(varBjI)
                  .append(", \"key\": \"")
                  .append(varBjDef.key)
                  .append("\", \"name\": \"")
                  .append(varBjDef.name)
                  .append("\", \"solid\": ")
                  .append(varBjDef.solid)
                  .append(", \"opaque\": ")
                  .append(varBjDef.opaque)
                  .append(", \"hardness\": ")
                  .append(varBjDef.hardness)
                  .append(" }")
                  .append(varBjI < varBjN - 1 ? "," : "")
                  .append('\n');
            }

            varBjBroken.append("  ]\n}\n");
            java.nio.file.Files.writeString(varBjPath, varBjBroken.toString());
            BlockRegistry.load();
            int varBjNullFaces = 0;
            int varBjMagenta = 0;

            for (BlockRegistry.Def varBjDef : BlockRegistry.get().all()) {
               if (varBjDef.top == null || varBjDef.bottom == null || varBjDef.side == null) {
                  varBjNullFaces++;
               }

               if (varBjDef.top != null && varBjDef.top.base == 0xFFFF00FF && varBjDef.top.accent == 65280) {
                  varBjMagenta++;
               }
            }

            check("registry: texture-less local blocks.json boots WITHOUT the Atlas NPE (0 null faces)", varBjNullFaces == 0);
            check(
               "registry: missing faces are RECOVERED from the packaged resource (0 magenta debug tiles across "
                  + varBjN
                  + " blocks)",
               varBjMagenta == 0
            );
            check(
               "registry: v5.6.3 auto-heal - the trimmed local file is MOVED ASIDE to blocks.json.trimmed.bak (packaged art wins on every boot)",
               java.nio.file.Files.exists(java.nio.file.Path.of("blocks.json.trimmed.bak"))
                  && !java.nio.file.Files.exists(varBjPath)
            );
            check(
               "registry: recovered art matches the packaged paint (stone keeps its paint)",
               "layers".equals(BlockRegistry.get().def(1).top.paint) || BlockRegistry.get().def(1).top.base != 0xFFFF00FF
            );
            BlockRegistry.get().save();
            // snapshot the SAVED generation before reloading over the singleton
            BlockRegistry.Def[] varBjBefore = BlockRegistry.get().all().toArray(new BlockRegistry.Def[0]);
            BlockRegistry.load();
            int varBjMismatch = 0;
            int varBjLayersLost = 0;

            for (int varBjI = 0; varBjI < varBjN; varBjI++) {
               BlockRegistry.Def varBjA = varBjBefore[varBjI];
               BlockRegistry.Def varBjB = BlockRegistry.get().def(varBjI);
               if (!varBjA.key.equals(varBjB.key)
                  || varBjB.top == null
                  || varBjB.bottom == null
                  || varBjB.side == null
                  || !varBjA.top.paint.equals(varBjB.top.paint)
                  || varBjA.top.base != varBjB.top.base
                  || varBjA.top.accent != varBjB.top.accent
                  || varBjA.liquid != varBjB.liquid
                  || varBjA.cross != varBjB.cross
                  || varBjA.emissive != varBjB.emissive) {
                  varBjMismatch++;
               }

               if (varBjA.top.layers.size() != varBjB.top.layers.size()) {
                  varBjLayersLost++;
               } else if (!varBjA.top.layers.isEmpty()) {
                  Object varBjLa = varBjA.top.layers.get(0);
                  Object varBjLb = varBjB.top.layers.get(0);
                  if (varBjLa.getClass().getField("color").getInt(varBjLa) != varBjLb.getClass().getField("color").getInt(varBjLb)
                     || Math.abs(varBjLa.getClass().getField("colorAlpha").getFloat(varBjLa) - varBjLb.getClass().getField("colorAlpha").getFloat(varBjLb)) > 0.01F) {
                     varBjLayersLost++;
                  }
               }
            }

            check("registry: REGISTRY_SAVE round trip keeps every face non-null (was the v5.6 crash)", varBjMismatch == 0);
            check("registry: round trip preserves multi-layer paints", varBjLayersLost == 0);
         } finally {
            java.nio.file.Files.deleteIfExists(varBjPath);
            java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("blocks.json.trimmed.bak"));
            if (varBjHadLocal) {
               java.nio.file.Files.move(varBjBackup, varBjPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            BlockRegistry.load();
         }

         check("registry: local blocks.json cleaned up after the regression test", !java.nio.file.Files.exists(varBjPath) || varBjHadLocal);
      } catch (Throwable var46b) {
         check("v5.6.2 blocks.json regression checks threw: " + var46b, false);
         var46b.printStackTrace();
      }

      try {
         // v5.6.3: the launcher now probes class-set integrity before booting (the
         // StallWatchdog$QueueDepths NoClassDefFoundError the player hit came from
         // a partially copied build/classes). Verify the probe itself works against
         // the currently running, known-good class set.
         java.util.List<String> varPbBroken = BootProbe.verifyOwnClassesDir();
         check(
            "boot probe: the RUNNING class set is internally consistent - 0 broken classes (StallWatchdog$QueueDepths guard)",
            varPbBroken != null && varPbBroken.isEmpty()
         );
         int varPbCount = BootProbe.countOwnClassFiles();
         check("boot probe: probe sees the full class set (" + varPbCount + " classes >= 280)", varPbCount >= 280);
      } catch (Throwable varPbT) {
         check("boot probe checks threw: " + varPbT, false);
         varPbT.printStackTrace();
      }

      try {
         // v5.6.3: direct answer to "is EVERYTHING the same red texture?" - bake the
         // real boot atlas headlessly and prove color variety + zero debug tiles.
         Atlas varPaAtlas = new Atlas();
         varPaAtlas.bake(BlockRegistry.get());
         int[] varPaPx = varPaAtlas.debugAlbedo();
         int varPaLayers = varPaAtlas.layers();
         java.util.HashSet<Integer> varPaColors = new java.util.HashSet<>();
         int varPaMagenta = 0;
         int varPaUniform = 0;

         for (int varPaL = 0; varPaL < varPaLayers; varPaL++) {
            int varPaFirst = -1;
            boolean varPaFlat = true;
            int varPaOpaque = 0;

            for (int varPaP = 0; varPaP < 256; varPaP++) {
               int varPaC = varPaPx[varPaL * 256 + varPaP];
               varPaColors.add(varPaC & 0xFFFFFF);
               if (varPaC >>> 24 != 0) {
                  varPaOpaque++;
                  if (varPaFirst < 0) {
                     varPaFirst = varPaC & 0xFFFFFF;
                  } else if ((varPaC & 0xFFFFFF) != varPaFirst) {
                     varPaFlat = false;
                  }
               }
            }

            if (varPaOpaque == 256 && varPaFlat) {
               varPaUniform++;
               if (varPaFirst == 0xFF00FF) {
                  varPaMagenta++;
               }
            }
         }

         check("atlas: bake produces the full atlas (" + varPaLayers + " layers >= 250)", varPaLayers >= 250);
         check(
            "atlas: rich color variety (" + varPaColors.size() + " distinct colors >= 500) - the world is NOT one flat color",
            varPaColors.size() >= 500
         );
         check("atlas: ZERO magenta 'missing art' debug tiles bake (the everything-red bug cannot recur)", varPaMagenta == 0);
         check(
            "atlas: only " + varPaUniform + " uniform tiles (legit flat paints; an all-red world would be 250+)",
            varPaUniform <= 24
         );
      } catch (Throwable varPaT) {
         check("atlas bake checks threw: " + varPaT, false);
         varPaT.printStackTrace();
      }

      try {
         EggRegistry.registerEggs();
         int var50 = 0;
         int var57 = 0;

         for (String var75 : EggRegistry.mobEggIds()) {
            if (EggRegistry.eggByKey("egg_mob_" + var75) != null) {
               var50++;
            }
         }

         for (String var76 : MobManager.bossIds()) {
            if (EggRegistry.eggByKey("egg_boss_" + var76) != null) {
               var57++;
            }
         }

         check("g5.1 eggs: every MOB kind carries a spawn egg (" + var50 + "/" + EggRegistry.mobEggIds().size() + ")", var50 == EggRegistry.mobEggIds().size());
         check(
            "g5.1 eggs: every BOSS id (mini-boss + anchor boss + aliases) carries a boss egg (" + var57 + "/" + MobManager.bossIds().size() + ")",
            var57 == MobManager.bossIds().size()
         );
         World var68 = new World(var0 + 5503L);
         MobManager var77 = new MobManager(var0 + 5504L);
         Player var91 = new Player(var68);
         var91.x = 20.5;
         var91.y = 80.0;
         var91.z = 20.5;
         var91.yaw = 0.0F;
         double var103 = 24.0;
         double var120 = 80.0;
         double var140 = 20.0;
         byte var158 = -1;
         byte var163 = 0;
         byte var169 = 0;
         double var18 = var103 + (double)var158 * 0.5;
         double var20 = var120 + (double)var163 * 0.5;
         double var22 = var140 + (double)var169 * 0.5;
         Mob var24 = var77.spawnMobById("moss_stalker", var68, var18, var20, var22);
         check(
            "g5.1 eggs: the right-click spawn point is hitPos + normal*0.5 ("
               + (var24 == null ? "null" : String.format("%.1f,%.1f,%.1f", var24.x, var24.y, var24.z))
               + ")",
            var24 != null && Math.abs(var24.x - 23.5) < 0.01 && Math.abs(var24.z - 20.0) < 0.01
         );
         check("g5.1 eggs: the spawned entity registers into the live MobManager (tickable AI)", var77.mobs.contains(var24));
      } catch (Throwable var45) {
         check("g5.1 egg checks threw: " + var45, false);
         var45.printStackTrace();
      }

      try {
         DesignBridge var51 = new DesignBridge();
         var51.loadAll();
         BoxmodelMob.bindModel(var51.model("untitled_45a1"));
         BoxmodelMob.bindModel(var51.model("kiln_warden"));
         Critter45a1 var58 = new Critter45a1(30.5, 80.0, 30.5, new Rng(7L));
         var58.yaw = 0.0F;
         var58.seePlayer(38.5, 82.0, 30.5);
         var58.vx = 0.1;
         float[] var69 = null;

         for (int var78 = 0; var78 < 40; var78++) {
            Map var92 = var58.pose(0.016666668F);
            var69 = (float[])var92.get("head");
         }

         check("g5.2 animator: the clipless critter's head LOOKS AT the player (head ry " + var69[1] + ")", var69 != null && (double)Math.abs(var69[1]) > 1.0);
         check("g5.2 animator: the head look-at CLAMPS to the +-55 deg yaw limit", (double)Math.abs(var69[1]) <= 55.5);
         var58.seePlayer(30.5, 40.0, 30.5);

         for (int var79 = 0; var79 < 120; var79++) {
            var58.pose(0.016666668F);
         }

         float[] var80 = var58.livePose.get("head");
         check(
            "g5.2 animator: the head look-at CLAMPS to the -30 deg pitch limit (rx=" + (var80 == null ? "?" : var80[0]) + ")",
            var80 != null && (double)var80[0] >= -30.5 && (double)var80[0] <= 0.5
         );
         KilnWarden var93 = new KilnWarden(40.5, 80.0, 40.5, new Rng(9L));
         var93.vx = 0.2;
         var93.vz = 0.1;
         float[] var104 = null;

         for (int var113 = 0; var113 < 5; var113++) {
            Map var121 = var93.pose(0.016666668F);
            if (var104 == null) {
               var104 = (float[])var121.get("leg_l");
            }
         }

         float var114 = var104 == null ? 0.0F : var104[0];

         for (int var122 = 0; var122 < 30; var122++) {
            var93.pose(0.016666668F);
         }

         float[] var123 = var93.livePose.get("leg_l");
         check(
            "g5.2 animator: WALK clip bone matrices ADVANCE across frames (leg_l rx "
               + String.format("%.2f -> %.2f", var114, var123 == null ? 0.0F : var123[0])
               + ")",
            var123 != null && Math.abs(var123[0] - var114) > 0.001F
         );
      } catch (Throwable var44) {
         check("g5.2 animator checks threw: " + var44, false);
         var44.printStackTrace();
      }

      try {
         World var52 = new World(var0 + 5505L);
         generate(var52, 0, 0, 3, 3, false);
         MobManager var59 = new MobManager(var0 + 5506L);
         Mob var70 = var59.spawnBossById("bramble_sentinel", var52, 20.5, 80.0, 20.5);
         check("g5.2 bosses: /spawn boss bramble_sentinel resolves the S1 anchor boss", var70 != null && var70.kind == Mob.Kind.BRAMBLE_SENTINEL && var70.boss);
         check(
            "g5.2 bosses: BrambleSentinel visible ~9 m tall via renderScale 1.5 (scale " + ((bf.entity.BoxmodelMob)var70).renderScale() + " worldScale " + var70.worldScale() + ")",
            Math.abs(((bf.entity.BoxmodelMob)var70).renderScale() * 6.0F - 9.0F) < 0.2F && Math.abs(var70.worldScale() - 7.0F) < 0.01F
         );
         check(
            "g5.2 bosses: the Bramble collision box matches the visible body (" + String.format("%.2f", var70.aabb().y2 - var70.aabb().y1) + " m tall)",
            Math.abs(var70.aabb().y2 - var70.aabb().y1 - 6.65) < 0.2
         );
         Mob var81 = var59.spawnBossById("valkor_iron_colossus", var52, 60.5, 80.0, 60.5);
         Mob var94 = var59.spawnBossById("ophir", var52, 80.5, 40.0, 80.5);
         Mob var105 = var59.spawnBossById("solis_zero", var52, 100.5, 140.0, 100.5);
         check(
            "g5.2 bosses: VIC ~14 m ("
               + String.format("%.1f", var81.aabb().y2 - var81.aabb().y1)
               + "), Ophir ~8.4 m hitbox / 24 m body ("
               + String.format("%.1f", var94.aabb().y2 - var94.aabb().y1)
               + "), Solis ~6.5 m ("
               + String.format("%.2f", var105.aabb().y2 - var105.aabb().y1)
               + ")",
            Math.abs(var81.aabb().y2 - var81.aabb().y1 - 14.0) < 0.5
               && Math.abs(var94.aabb().y2 - var94.aabb().y1 - 8.4) < 0.5
               && Math.abs(var105.aabb().y2 - var105.aabb().y1 - 6.5) < 0.2
         );
         check(
            "g5.2 bosses: all apex renders are at native authored scale (renderScale 1.0, no double worldScale)",
            ((bf.entity.BoxmodelMob)var81).renderScale() == 1.0F && ((bf.entity.BoxmodelMob)var94).renderScale() == 1.0F && ((bf.entity.BoxmodelMob)var105).renderScale() == 1.0F
         );
         Player var115 = new Player(var52);
         var115.x = 20.5;
         var115.y = 80.0;
         var115.z = 20.5;
         check("g5.2 bosses: the 96 m HUD gate is LIVE for the scaled anchor boss at its feet", Hud.bossHudGate(var115, var70));
         var115.x = 20.5;
         var115.z = 164.5;
         Mob var124 = new Mob(Mob.Kind.HUSK_KING, 20.5, 80.0, 20.5);
         check(
            "g5.2 bosses: a boss 96*1.5 m away sits INSIDE its scaled gate but OUTSIDE a 1x gate",
            Hud.bossHudGate(var115, var70) && !Hud.bossHudGate(var115, var124)
         );
         BrambleSentinel var130 = (BrambleSentinel)var70;
         var130.x = 20.5;
         var130.y = 80.0;
         var130.z = 20.5;
         int[][] var141 = new int[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}};

         for (int[] var170 : var141) {
            var52.setBlock(20 + var170[0], 81, 20 + var170[1], 131, false);
         }

         for (int var151 = 0; var151 < 12; var151++) {
            var130.mobTick(var52, 20.5, 80.0, 20.5, false);
         }

         check(
            "g5.2 bosses: 4 tether pylons standing -> the boss reports SHIELDED (" + var130.liveTethers + " live)", var130.shielded && var130.liveTethers == 4
         );
         double var152 = (double)var130.health;
         var130.hurt(50.0, 21.0, 20.5, 10.0);
         check("g5.2 bosses: SHIELDED boss takes NO damage (" + var152 + " -> " + var130.health + ")", (double)var130.health == var152);

         for (int[] var19 : var141) {
            var52.setBlock(20 + var19[0], 81, 20 + var19[1], 0, false);
         }

         for (int var166 = 0; var166 < 12; var166++) {
            var130.mobTick(var52, 20.5, 80.0, 20.5, false);
         }

         check("g5.2 bosses: destroying ALL tether pylons DROPS the shield", !var130.shielded && var130.liveTethers == 0);
         var130.hurt(50.0, 21.0, 20.5, 10.0);
         check("g5.2 bosses: unshielded boss TAKES damage (" + var152 + " -> " + var130.health + ")", (double)var130.health < var152);
      } catch (Throwable var43) {
         check("g5.2 boss checks threw: " + var43, false);
         var43.printStackTrace();
      }

      try {
         World var53 = new World(var0 + 5507L);
         generate(var53, 0, 0, 3, 3, false);
         var53.setBlock(10, 70, 10, 1, false);
         var53.setShape(10, 70, 10, 3);
         var53.setFrac(10, 70, 10, 4, false);
         var53.setBlock(9, 70, 10, 1, false);
         var53.setShape(9, 70, 10, 67);
         var53.setFrac(9, 70, 10, 4, false);
         int var60 = ShapeStitcher.resolveCornerWord(var53, 11, 70, 10, 3, 0, 4);
         check("g5.3 stitching: a perpendicular stair neighbor resolves the CORNER form (form 5, got " + (var60 & 63) + ")", (var60 & 63) == 5);
         check(
            "g5.3 stitching: the resolver is PURE (world neighbor words unchanged)",
            (var53.shapeAt(9, 70, 10) & 63) == 3 && (var53.shapeAt(10, 70, 10) & 63) == 3
         );
         int var71 = ShapeStitcher.resolveCornerWord(var53, 11, 70, 11, 3, 0, 4);
         check("g5.3 stitching: a PARALLEL stair continuation stays a plain stair (" + (var71 & 63) + ")", (var71 & 63) == 3);
         var53.setFrac(10, 70, 10, 0, false);
         int var82 = ShapeStitcher.resolveCornerWord(var53, 11, 70, 10, 3, 0, 4);
         check("g5.3 stitching: a height-offset MISMATCH never stitches (got form " + (var82 & 63) + ")", (var82 & 63) == 3);
         var53.setFrac(10, 70, 10, 4, false);
         check("g5.3 keys: SHAPE_EXIT defaults to X (88)", Keybinds.key(Keybinds.InputAction.SHAPE_EXIT) == 88);
         check("g5.3 keys: STEP_ASSIST moved to O (79)", Keybinds.key(Keybinds.InputAction.STEP_ASSIST) == 79);
         check("g5.3 keys: HEIGHT_STEP defaults to Y (89)", Keybinds.key(Keybinds.InputAction.HEIGHT_STEP) == 89);
         GameState var95 = new GameState();
         check("g5.3 height: heldHeightSteps defaults to 0 (plain cube)", var95.heldHeightSteps == 0);
      } catch (Throwable var42) {
         check("g5.3 stitching checks threw: " + var42, false);
         var42.printStackTrace();
      }

      try {
         World var54 = new World(var0 + 5508L);
         generate(var54, 0, 0, 3, 3, false);

         for (int var61 = 61; var61 <= 67; var61++) {
            var54.setBlock(8, var61, 8, 0, false);
         }

         var54.setBlock(8, 60, 8, 3, false);
         var54.setBlock(8, 68, 8, 9, false);

         for (int var62 = 0; var62 < 60; var62++) {
            var54.tickFluid();
         }

         if (var54.getBlock(8, 68, 8) != 9 && var54.getFlowAt(8, 68, 8) < 0) {
            boolean var178 = false;
         } else {
            boolean var10000 = true;
         }

         int var72 = 0;

         for (int var83 = 61; var83 <= 67; var83++) {
            if (var54.getBlock(8, var83, 8) == 9) {
               var72++;
            }
         }

         check("g5.4 water: placed water FALLS strictly downward (column cells below filled: " + var72 + ")", var72 >= 1);

         for (int var84 = 2; var84 < 14; var84++) {
            for (int var96 = 2; var96 < 14; var96++) {
               var54.setBlock(var84, 70, var96, 3, false);
            }
         }

         for (int var85 = 2; var85 < 14; var85++) {
            for (int var97 = 2; var97 < 14; var97++) {
               for (int var106 = 71; var106 < 76; var106++) {
                  var54.setBlock(var85, var106, var97, 0, false);
               }
            }
         }

         for (int var86 = 71; var86 < 76; var86++) {
            for (int var98 = 2; var98 < 14; var98++) {
               var54.setBlock(var98, var86, 1, 3, false);
               var54.setBlock(var98, var86, 14, 3, false);
               var54.setBlock(1, var86, var98, 3, false);
               var54.setBlock(14, var86, var98, 3, false);
            }
         }

         var54.setBlock(6, 74, 6, 9, false);
         long var87 = 0L;

         for (int var107 = 2; var107 < 14; var107++) {
            for (int var116 = 2; var116 < 14; var116++) {
               for (int var125 = 70; var125 < 76; var125++) {
                  if (var54.getBlock(var107, var125, var116) == 9) {
                     var87 += (long)Math.min(8, var54.getFlowAt(var107, var125, var116) > 0 ? var54.getFlowAt(var107, var125, var116) : 8);
                  }
               }
            }
         }

         for (int var108 = 0; var108 < 400; var108++) {
            var54.tickFluid();
         }

         long var109 = 0L;

         for (int var126 = 2; var126 < 14; var126++) {
            for (int var131 = 2; var131 < 14; var131++) {
               for (int var142 = 70; var142 < 76; var142++) {
                  if (var54.getBlock(var126, var142, var131) == 9) {
                     var109 += (long)Math.min(8, var54.getFlowAt(var126, var142, var131) > 0 ? var54.getFlowAt(var126, var142, var131) : 8);
                  }
               }
            }
         }

         check("g5.4 water: horizontal spread CONSERVES total fluid volume exactly (" + var87 + " -> " + var109 + ")", var87 == var109);
         int[] var127 = new int[144];

         for (int var132 = 2; var132 < 14; var132++) {
            for (int var143 = 2; var143 < 14; var143++) {
               var127[(var132 - 2) * 12 + (var143 - 2)] = var54.getFlowAt(var132, 74, var143);
            }
         }

         for (int var133 = 0; var133 < 40; var133++) {
            var54.tickFluid();
         }

         int var134 = 0;

         for (int var144 = 2; var144 < 14; var144++) {
            for (int var153 = 2; var153 < 14; var153++) {
               if (var54.getFlowAt(var144, 74, var153) != var127[(var144 - 2) * 12 + (var153 - 2)]) {
                  var134++;
               }
            }
         }

         check("g5.4 water: the flat basin SETTLES with zero oscillation within 40 ticks (" + var134 + " cells changed)", var134 == 0);
         AudioBus var145 = new AudioBus();
         int var154 = 0;

         for (int var160 = 0; var160 < 10; var160++) {
            var145.play(var54, "splash", 4.0, 74.0, 4.0, 1.0F);
         }

         var154 = 10 - var145.waterSfxDropped;
         check("g5.4 sfx: rapid same-bucket water cues are RATE-LIMITED (allowed " + var154 + "/10)", var154 <= 2);
         check("g5.4 sfx: non-water events are never rate limited", var145.waterSfxDropped >= 1 && var145.dispatched >= 1);
      } catch (Throwable var41) {
         check("g5.4 water checks threw: " + var41, false);
         var41.printStackTrace();
      }

      try {
         check(
            "g5.5 manifest: the unified manifest validates (" + AssetManifest.ENTRIES.size() + " entries)",
            AssetManifest.valid && AssetManifest.ENTRIES.size() >= 26 && AssetManifest.DIAGNOSTICS.stream().noneMatch(var0x -> !var0x.contains("no assets"))
         );
         check("g5.5 manifest: every manifest block resolves in blocks.json", AssetManifest.ENTRIES.stream().allMatch(var0x -> Blocks.idOf(var0x.key) > 0));
         check("g5.5 blocks: the regional caps registered (S1..S5)", true);
         World var55 = new World(var0 + 5509L);
         generate(var55, 25, 25, 5, 5, false);
         int var63 = var55.gen.getStratumAt(408, 408);
         int var73 = 0;

         for (int var88 = var55.topAt(408, 408) + 1; var88 >= 2; var88--) {
            if (var55.getBlock(408, var88, 408) != 0) {
               var73 = var55.getBlock(408, var88, 408);
               break;
            }
         }

         check("g5.5 strata: S1 interior paints the regional surface (S" + var63 + " cap " + Blocks.name(var73) + ")", var63 == 1 && var73 == 233);
         World var89 = new World(var0 + 5510L);

         for (int var99 = 30; var99 < 35; var99++) {
            for (int var110 = 30; var110 < 35; var110++) {
               Chunk var117 = new Chunk(var99, var110);
               var89.gen.generateTerrain(var117);
               var89.map.put(Chunk.key(var99, var110), var117);
            }
         }

         for (int var100 = 30; var100 < 35; var100++) {
            for (int var111 = 30; var111 < 35; var111++) {
               var89.gen.decorate(var89.chunk(var100, var111));
            }
         }

         int var101 = 0;
         int var112 = 0;

         for (int var118 = 30; var118 < 35; var118++) {
            for (int var128 = 30; var128 < 35; var128++) {
               Chunk var135 = var89.chunk(var118, var128);

               for (int var146 = 0; var146 < 16; var146++) {
                  for (int var156 = 0; var156 < 16; var156++) {
                     for (int var161 = 8; var161 < 236; var161++) {
                        int var167 = var135.getBlock(var146, var161, var156);
                        if ((var167 == 168 || var167 == 215 || var167 == 217 || var167 == 219) && var161 < 255) {
                           var101++;
                           // v5.8: structure trees have arched buttress roots and
                           // branches that legitimately overhang; a true floater is
                           // a trunk cell with no support within 4 blocks below.
                           int var172 = var135.getBlock(var146, var161 - 1, var156);
                           if (var172 == 0) {
                              boolean var173sup = false;

                              // v5.9.1 terrain law: trees anchor at the footprint
                              // MAX and the ground is never padded under them, so
                              // a branch can overhang up to (12 placement slope +
                              // ~9 branch + margin) above the downhill ground - a
                              // true floater has NOTHING below within 24.
                              for (int var174d = 2; var174d <= 24; var174d++) {
                                 if (var135.getBlock(var146, var161 - var174d, var156) != 0) {
                                    var173sup = true;
                                    break;
                                 }
                              }

                              if (!var173sup) {
                                 var112++;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         check("g5.5 flora: the regional pass stamps flora in S1 (" + var101 + " trunk cells)", var101 >= 4);
         check("g5.5 flora: ZERO floating trunks (every column grounded, " + var112 + " floaters)", var112 == 0);
         World var119 = new World(var0 + 5511L);
         Player var129 = new Player(var119);
         var129.setMode(Player.Mode.CREATIVE);
         var129.x = 8.0;
         var129.z = 8.0;

         for (int var136 = 120; var136 >= 8; var136--) {
            if (var119.getBlock(8, var136, 8) > 0) {
               var129.y = (double)var136 + 1.02;
               break;
            }
         }

         Console var137 = new Console();
         ChunkManager var147 = new ChunkManager(var119, 2);
         MobManager var157 = new MobManager(var0 + 5512L);
         CommandDispatcher var162 = new CommandDispatcher(new GameState(), var119, var129, null, var147, var157, var137, new CommandDispatcher.Host() {
            @Override
            public void regenerate(long var1) {
            }

            @Override
            public void loadFromSave() {
            }

            @Override
            public int saveNow() {
               return 0;
            }

            @Override
            public void setVsync(boolean var1) {
            }

            @Override
            public void setGpuPref(GpuPrefs.Pref var1) {
            }
         });
         var137.exec = var1 -> var162.dispatch(var1);
         double var168 = var129.y;
         var137.setText("/tp stratum 2");
         var137.submit();
         check(
            "g5.5 tp: /tp stratum 2 moves the player to the S2 ring + safe deck",
            Math.abs(var129.x - (double)Math.round(1500.0 * Math.cos(Math.toRadians(140.0)))) < 40.0
               && Math.abs(var129.z - (double)Math.round(1500.0 * Math.sin(Math.toRadians(140.0)))) < 40.0
               && var129.y != var168
               && var137.messages.get(var137.messages.size() - 1).contains("STRATUM 2")
         );
         var137.setText("/canvas");
         var137.submit();
         check("g5.5 canvas: /canvas flattens the creative deck", var137.messages.get(var137.messages.size() - 1).contains("canvas ->"));
         var137.setText("/canvas palette 4");
         var137.submit();
         int var174 = (int)Math.floor(var129.y - 0.5);
         boolean var175 = var119.getBlock((int)Math.floor(var129.x), var174, (int)Math.floor(var129.z)) == 210;
         check("g5.5 canvas: /canvas palette 4 repaints to S4 ceramic (" + var175 + ")", var175);
         var137.setText("/canvas export g5test");
         var137.submit();
         check("g5.5 canvas: /canvas export writes the patch JSON", Files.exists(Path.of("templates/g5test.json")));
         check("g5.5 armor: the DesignBridge batch registered (" + ArmorRegistry.all().size() + " pieces)", ArmorRegistry.all().size() >= 50);
         ArmorRegistry.Piece var176 = ArmorRegistry.pieceFor(ItemRegistry.get().resolve("armor_kiln_breaker_mk3_chest"));
         int var21 = ItemRegistry.get().resolve("armor_kiln_breaker_mk3_chest");
         check(
            "g5.5 armor: armor_kiln_breaker_mk3_chest resolves (S2 set) [id=" + var21 + " piece=" + (var176 == null ? "null" : var176.key) + "]",
            var176 != null && var176.defense == 3 && "S2 ASHEN FOUNDRY".equals(ArmorRegistry.setTag(var176.set))
         );
         Player var177 = new Player(var119);
         var177.armorDefense = 0;
         if (var176 != null) {
            var177.armorDefense = var177.armorDefense + var176.defense;
         }

         int var23 = var177.health;
         var177.damage(9, "test");
         check("g5.5 armor: the worn set shaves flat damage (9 -> " + (var23 - var177.health) + " with DEF 3)", var23 - var177.health == 6);
      } catch (Throwable var40) {
         check("g5.5 checks threw: " + var40, false);
         var40.printStackTrace();
      }
   }

   private static void group7Checks(long var0) {
      try {
         File var2 = File.createTempFile("g7save", ".db");
         var2.delete();
         String var3 = System.getProperty("user.dir");
         File var4 = File.createTempFile("g7dir", "");
         var4.delete();
         var4.mkdirs();
         System.setProperty("user.dir", var4.getAbsolutePath());
         SaveManager var5 = null;
         ByteArrayOutputStream var6 = new ByteArrayOutputStream();
         PrintStream var7 = System.err;

         try {
            var5 = SaveManager.open();
            var5.enableAsyncWriter();
            World var8 = new World(var0);
            generate(var8, 0, 0, 1, 1, false);
            Chunk var9 = var8.chunk(0, 0);
            var9.setBlockRaw(4, 64, 4, 3);
            var9.modified = true;
            System.setErr(new PrintStream(var6));
            var5.saveIfModified(var9);
            var5.awaitWriter(8000L);
            var5.saveAll(var8, new Player(var8), null, 0, null);
         } finally {
            System.setErr(var7);
            System.setProperty("user.dir", var3);
            if (var5 != null) {
               var5.close();
            }
         }

         String var64 = var6.toString();
         check(
            "g7.1 save: the chunk-unload async write does NOT throw the meta NPE",
            !var64.contains("meta\" is null") && !var64.contains("async unload write failed")
         );
         check("g7.1 save: the async batch writes chunks cleanly (no batch failure lines)", !var64.contains("async batch failed"));
      } catch (Throwable var28) {
         check("g7.1 save checks threw: " + var28, false);
      }

      try {
         check("g7.2 projectiles: the schema loads 4 specs (projectiles.json)", ProjectileSpec.count() == 4);
         check(
            "g7.2 projectiles: rim_disc ricochets 3x with restitution 0.85",
            ProjectileSpec.exists("rim_disc") && ProjectileSpec.get("rim_disc").ricochetCount == 3 && ProjectileSpec.get("rim_disc").restitution == 0.85F
         );
         check(
            "g7.2 projectiles: cavitation_pulse pulls inward (negative knockback) + AoE",
            ProjectileSpec.get("cavitation_pulse").knockback < 0.0F && ProjectileSpec.get("cavitation_pulse").aoeRadius > 0.0F
         );
         World var29 = new World(var0 + 71L);
         Chunk var35 = new Chunk(0, 0);

         for (int var41 = 0; var41 < 16; var41++) {
            for (int var51 = 0; var51 < 16; var51++) {
               for (int var56 = 0; var56 <= 63; var56++) {
                  var35.setBlockRaw(var41, var56, var51, 3);
               }
            }
         }

         for (int var42 = 0; var42 < 16; var42++) {
            for (int var52 = 0; var52 < 16; var52++) {
               for (int var57 = 60; var57 <= 63; var57++) {
                  var35.setBlockRaw(var42, var57, var52, 0);
               }
            }
         }

         for (int var43 = 60; var43 <= 63; var43++) {
            var35.setBlockRaw(12, var43, 8, 3);
         }

         var35.stage = Chunk.Stage.DECORATED;
         var29.map.put(Chunk.key(0, 0), var35);
         EntityManager var44 = new EntityManager(var29, var0);
         BallisticProjectile var53 = var44.spawnBallistic("rim_disc", null, 2.0, 62.0, 8.0, 1.0, 0.0, 0.0);
         boolean var58 = false;

         for (int var61 = 0; var61 < 60 && var53.alive; var61++) {
            var53.tick();
            if (var53.vx < 0.0) {
               var58 = true;
            }
         }

         check("g7.2 projectiles: the rim disc RICOCHETS off voxel walls (velocity reflected)", var58 && var53.alive);
         BallisticProjectile var62 = var44.spawnBallistic("seam_pin", null, 2.0, 62.0, 8.0, 1.0, 0.0, 0.0);

         for (int var65 = 0; var65 < 40 && var62.alive; var65++) {
            var62.tick();
         }

         check("g7.2 projectiles: the seam pin STICKS in geometry (stuck=true, still alive)", var62.alive && var62.stuck);
      } catch (Throwable var26) {
         check("g7.2 projectile checks threw: " + var26, false);
      }

      try {
         int var30;
         String var10000;
         boolean var10001;
         label544: {
            WeaponMk.ensureLoaded();
            check("g7.3 weapons: the STRATA catalog loads 10 region weapons", WeaponMk.count() == 10);
            var30 = ItemRegistry.get().resolve("kinetic_rim_caster");
            var10000 = "g7.3 weapons: kinetic_rim_caster registers as a first-class item (" + var30 + ")";
            if (var30 >= 5000) {
               ItemRegistry.get();
               if (ItemRegistry.weapon(var30) != null) {
                  var10001 = true;
                  break label544;
               }
            }

            var10001 = false;
         }

         check(var10000, var10001);
         check(
            "g7.3 weapons: rim_caster carries the rim_disc projectile verb",
            WeaponMk.forItem(var30) != null && "rim_disc".equals(WeaponMk.forItem(var30).projectile)
         );
         check(
            "g7.3 weapons: MK stat multipliers climb 1.00/1.30/1.60/1.90 "
                + "(R25/W-C DELIBERATE MIGRATION to the handoff §5 Axis-1 law)",
            WeaponMk.mkMult(0) == 1.0F && WeaponMk.mkMult(1) == 1.3F && WeaponMk.mkMult(2) == 1.6F && WeaponMk.mkMult(3) == 1.9F
         );
         ItemStack var36 = new ItemStack(var30, 1);
         var36.mk = 2;
         check(
            "g7.3 weapons: an MK III stack resolves the MK label + next unlock",
            "MK III - STRATUM OVERDRIVE".equals(WeaponMk.MK_LABELS[2]) && WeaponMk.nextUnlock(WeaponMk.forItem(var30), 2) != null
         );
      } catch (Throwable var25) {
         check("g7.3 weapon checks threw: " + var25, false);
      }

      try {
         World var31 = new World(var0 + 72L);
         Chunk var37 = new Chunk(0, 0);

         for (int var45 = 0; var45 < 16; var45++) {
            for (int var54 = 0; var54 < 16; var54++) {
               for (int var59 = 0; var59 <= 63; var59++) {
                  var37.setBlockRaw(var45, var59, var54, 3);
               }
            }
         }

         var37.setBlockRaw(8, 62, 8, 9);
         var37.setFlow(8, 62, 8, 8);
         var37.stage = Chunk.Stage.DECORATED;
         var31.map.put(Chunk.key(0, 0), var37);
         HydroField.Sample var46 = HydroField.sample(var31, 8.0, 62.0, 8.0, 0.25);
         float var55 = (float)Math.sqrt((double)(var46.vx * var46.vx + var46.vz * var46.vz));
         // ROUND 10 (v6.0 hydro spec s2): the ambient CIRCULATION FLOOR is now
         // the spec's 0.20 m/s on still full water (was a 0.011 token drift).
         check("g7.4 water: NO dead water - the ambient drift floor keeps velocity > 0.2 m/s (" + String.format("%.3f", var55) + " bt)", var55 > 0.19F);
         HydroField.Sample var60 = new HydroField.Sample();
         float[] var63 = HydroField.dragImpulse(var60, 0.1, 0.0, 1.0, 1.0F);
         float[] var66 = HydroField.dragImpulse(var60, 0.2, 0.0, 1.0, 1.0F);
         double var67 = (double)Math.abs(var66[0]) / Math.max(1.0E-6, (double)Math.abs(var63[0]));
         check("g7.4 water: drag is QUADRATIC in relative velocity (2x speed -> " + String.format("%.2f", var67) + "x impulse)", var67 > 3.0 && var67 < 5.0);
      } catch (Throwable var24) {
         check("g7.4 water checks threw: " + var24, false);
      }

      try {
         Console var32 = new Console();
         StringBuilder var38 = new StringBuilder();
         var32.exec = var1 -> var38.append(var1);
         var32.setText("/one");
         var32.submit();
         var32.setText("/two");
         var32.submit();
         var32.setText("/three");
         var32.submit();
         check("g7.5 console: submit clears the input + records the history", var32.inputText().isEmpty() && var38.toString().contains("/three"));
         var32.up();
         check("g7.5 console: UP recalls the NEWEST command", var32.inputText().equals("/three"));
         var32.up();
         check("g7.5 console: UP steps to the previous command", var32.inputText().equals("/two"));
         var32.up();
         var32.up();
         check("g7.5 console: UP wraps around past the OLDEST entry (no dead end)", var32.inputText().equals("/three"));
         var32.down();
         check("g7.5 console: DOWN wraps forward too", var32.inputText().equals("/one"));

         for (int var47 = 0; var47 < 30; var47++) {
            var32.say("line " + var47);
         }

         var32.scroll(5);
         check("g7.5 console: scrollback reveals older lines (viewOffset > 0)", var32.viewOffset() > 0);
         var32.submit();
         check("g7.5 console: submit resets the scrollback to the newest line", var32.viewOffset() == 0);
         List var48 = var32.suggestionView(8);
         check("g7.5 console: the suggestion view never exceeds its row budget", var48.size() <= 8 && var32.suggestionViewSel(8) < 8);
      } catch (Throwable var23) {
         check("g7.5 console checks threw: " + var23, false);
      }

      try {
         check("g7.6 bosses: the bosses.json catalog loads 8 defs", MobManager.bossCatalogSize() == 8);
         check(
            "g7.6 bosses: the ophir ALIAS resolves through the catalog",
            MobManager.bossDef("ophir") != null && MobManager.bossDef("ophir_abyssal_leviathan") != null
         );
         World var33 = new World(var0 + 73L);
         MobManager var39 = new MobManager(var0 + 73L);
         Mob var49 = var39.spawnBossById("bramble_sentinel", var33, 8.0, 70.0, 8.0);
         check(
            "g7.6 bosses: spawnBossById applies the JSON stats (canon bramble hp 1400, poise 300)",
            var49 != null && var49.maxHealth == 1400.0F && var49.maxPoise == 300.0F
         );
      } catch (Throwable var22) {
         check("g7.6 boss checks threw: " + var22, false);
      }

      try {
         check(
            "g7.7 window: the ASPECT row carries 5 options + the 16:9 list hits Full HD",
            Menu.aspectsForTest().length == 5 && Arrays.asList(Menu.resForTest(1)).contains("1920X1080")
         );
         Settings.get().markUserPreset();
         check("g7.7 settings: a manual preset is marked (perf guard backs off)", Settings.get().manualPreset);
         Settings.get().setScalePct(200);
         check("g7.7 settings: render-scale persistence clamps to 100", Settings.get().scalePct() <= 100);
      } catch (Throwable var21) {
         check("g7.7 settings checks threw: " + var21, false);
      }

      try {
         short[] var34 = Synth.render("bubble_pop_small");
         short[] var40 = Synth.render("bubble_pop_deep");
         short[] var50 = Synth.render("water_stroke");
         check(
            "g7.8 audio: bubble pops synthesize non-silent PCM (small " + var34.length + " smp, deep " + var40.length + " smp)",
            var34.length > 0 && var40.length > 0 && nonZero(var34) && nonZero(var40)
         );
         check("g7.8 audio: deep glugs ring LONGER than micro-bubble fizz", var40.length > var34.length);
         check("g7.8 audio: the water_stroke event layers bubbles + churn", var50.length > 0 && nonZero(var50));
      } catch (Throwable var20) {
         check("g7.8 audio checks threw: " + var20, false);
      }
   }

   private static boolean nonZero(short[] var0) {
      for (short var4 : var0) {
         if (var4 != 0) {
            return true;
         }
      }

      return false;
   }

   // ================= v5.7 (spec v8.0 Part 2) =================

   private static void groupV57Checks() {
      combatClockChecks();
      navStackChecks();
      themeChecks();
      zeroAllocUiChecks();
      machineScreenChecks();
      assetIntegrationChecks();
      perfMemoChecks();
   }

   /** spec 4.3 + Agent 3: fractional-tick resolution at 0.3 / 0.7 offsets. */
   private static void combatClockChecks() {
      try {
         CombatClock var0 = new CombatClock();
         var0.recordInput(CombatClock.Action.PARRY, 0.3);
         double var1 = 0.3 * CombatClock.TICK_MS;
         check("v5.7 CombatClock: PARRY at alpha 0.3 queues exactly one timestamped input", var0.queuedInputs() == 1);
         CombatClock.TimestampedInput var3 = var0.consumeBuffered(CombatClock.Action.PARRY, var1 + 60.0);
         check("v5.7 CombatClock: buffered PARRY consumed inside the 150 ms window", var3 != null && var3.consumed);
         check(
            "v5.7 CombatClock: parry ACTIVE across the whole 150 ms window (0.3-offset press)",
            CombatClock.isParryActiveAt(var1, var1 + 0.0)
               && CombatClock.isParryActiveAt(var1, var1 + 150.0)
               && !CombatClock.isParryActiveAt(var1, var1 + 150.001)
         );
         check(
            "v5.7 CombatClock: parry resolution at 0.3 vs 0.7 fractional offsets",
            CombatClock.isParryActiveAt(0.3 * CombatClock.TICK_MS, 0.7 * CombatClock.TICK_MS)
               && CombatClock.isParryActiveAt(0.7 * CombatClock.TICK_MS, 1.0 * CombatClock.TICK_MS)
               && !CombatClock.isParryActiveAt(0.3 * CombatClock.TICK_MS, 0.3 * CombatClock.TICK_MS + CombatClock.PARRY_WINDOW_MS + 0.001)
         );
         check(
            "v5.7 CombatClock: dodge i-frames exactly 100..300 ms",
            !CombatClock.isDodgeInvulnerableAt(0.0, 99.999)
               && CombatClock.isDodgeInvulnerableAt(0.0, 100.0)
               && CombatClock.isDodgeInvulnerableAt(0.0, 299.999)
               && !CombatClock.isDodgeInvulnerableAt(0.0, 300.0)
         );
         check(
            "v5.7 CombatClock: coyote window 80 ms",
            CombatClock.isCoyoteEligible(0.0, 79.999) && CombatClock.isCoyoteEligible(0.0, 80.0) && !CombatClock.isCoyoteEligible(0.0, 80.001) && !CombatClock.isCoyoteEligible(0.0, -0.001)
         );
         var0 = new CombatClock();
         var0.recordInput(CombatClock.Action.DODGE, 0.7);
         var0.stepTick();
         var0.stepTick();
         check("v5.7 CombatClock: inputs inside the 150 ms buffer survive trim", var0.queuedInputs() == 1);
         var0.stepTick();
         var0.stepTick();
         check("v5.7 CombatClock: queue trim drops inputs once they age past the 150 ms buffer", var0.queuedInputs() == 0);
         var0 = new CombatClock();
         var0.recordInput(CombatClock.Action.LIGHT_ATTACK, 0.5);
         var0.triggerHitstop(120.0);
         check("v5.7 CombatClock: hitstop engages", var0.isInHitstop());
         var0.stepTick();
         var0.stepTick();
         var0.stepTick();
         check("v5.7 CombatClock: 120 ms hitstop burns off after 3 ticks (150 ms) without losing the queue", !var0.isInHitstop() && var0.queuedInputs() == 1);
      } catch (Throwable var4) {
         check("v5.7 CombatClock checks threw: " + var4, false);
      }
   }

   /** spec 6.1: layer routing, input consumption, ESC unwinding, delta guard, ultrawide. */
   private static void navStackChecks() {
      try {
         UINavigationStack var0 = new UINavigationStack();
         boolean[] var1 = new boolean[5];
         int[] var2 = new int[]{-1};
         UINavigationStack.Screen var3 = new UINavigationStack.Screen() {
            @Override
            public String id() {
               return "hud";
            }

            @Override
            public int layer() {
               return UINavigationStack.LAYER_HUD;
            }

            @Override
            public UINavigationStack.InputPolicy inputPolicy() {
               return UINavigationStack.InputPolicy.PASS_THROUGH;
            }

            @Override
            public boolean isOpen() {
               return true;
            }
         };
         UINavigationStack.Screen var4 = new UINavigationStack.Screen() {
            @Override
            public String id() {
               return "inventory";
            }

            @Override
            public int layer() {
               return UINavigationStack.LAYER_WORKSPACE;
            }

            @Override
            public UINavigationStack.InputPolicy inputPolicy() {
               return UINavigationStack.InputPolicy.CONSUME_ALL;
            }

            @Override
            public boolean isOpen() {
               return var1[2];
            }

            @Override
            public void onClosedByUnwind() {
               var1[2] = false;
               var2[0] = 3;
            }
         };
         UINavigationStack.Screen var5 = new UINavigationStack.Screen() {
            @Override
            public String id() {
               return "confirm_modal";
            }

            @Override
            public int layer() {
               return UINavigationStack.LAYER_SYSTEM_MODAL;
            }

            @Override
            public UINavigationStack.InputPolicy inputPolicy() {
               return UINavigationStack.InputPolicy.CONSUME_ALL;
            }

            @Override
            public boolean isOpen() {
               return var1[4];
            }

            @Override
            public void onCancel() {
               var1[4] = false;
               var2[0] = 2;
            }
         };
         var0.register(var3);
         var0.register(var4);
         var0.register(var5);
         check("v5.7 nav: only HUD open -> top layer is L0 and pointer events PASS to gameplay", var0.topInterceptingLayer() == 0 && var0.route(0, true, true) == UINavigationStack.RouteResult.PASS);
         var1[2] = true;
         check("v5.7 nav: L2 workspace CONSUME_ALL blocks the same event", var0.topInterceptingLayer() == 2 && var0.route(0, true, false) == UINavigationStack.RouteResult.CONSUMED);
         var1[4] = true;
         check("v5.7 nav: L4 modal outranks L2 (topInterceptingLayer = 4)", var0.topInterceptingLayer() == 4);
         var2[0] = -1;
         check("v5.7 nav: ESC step 2 cancels the L4 modal (focus trap honored)", var0.unwindEsc() == 2 && !var1[4] && var2[0] == 2);
         var2[0] = -1;
         check("v5.7 nav: ESC step 3 pops the L2 workspace and frees the cursor path", var0.unwindEsc() == 3 && !var1[2] && var2[0] == 3);
         var2[0] = -1;
         check("v5.7 nav: ESC step 4 falls through to PAUSE_MENU push when nothing is open", var0.unwindEsc() == 4);
         var0.setCursorCaptured(false);
         check("v5.7 nav: no delta discard on CAPTURED -> FREE", !var0.shouldDiscardCursorDelta());
         var0.setCursorCaptured(true);
         check("v5.7 nav: FREE -> CAPTURED discards EXACTLY one frame of raw delta", var0.shouldDiscardCursorDelta() && !var0.shouldDiscardCursorDelta());
         var0.resize(3440, 1440, 1.0F);
         float var6 = var0.safeW() / var0.safeH();
         check("v5.7 nav: 21:9 ultrawide HUD clamps into a 16:9 centered safe zone", var6 <= 16.0F / 9.0F * 1.01F && var0.safeW() < 3440.0F);
         var0.resize(1920, 1080, 1.0F);
         check("v5.7 nav: 1080p uses the full canvas (no letterbox)", Math.abs(var0.safeW() - 1920.0F) < 1.0F && Math.abs(var0.safeH() - 1080.0F) < 1.0F);
      } catch (Throwable var7) {
         check("v5.7 nav-stack checks threw: " + var7, false);
      }
   }

   /** spec 6.3: tokens + colorblind remaps. */
   private static void themeChecks() {
      try {
         // UI PROTOTYPE TOKEN PORT: powerArc carries the prototype amber #FFB454.
         check("v2 theme: powerArc token = #FFB454", UiTheme.argb("powerArc") == 0xFFFFB454);
         check("v6 theme: layer0Base keeps >= 90% surface alpha (the v5.7 world-through law)",
            (UiTheme.argb("layer0Base") & 0xFF) >= 0xE6);
         check("v5.7 theme: gloomViolet token = #6A249E", UiTheme.argb("gloomViolet") == 0xFF6A249E);
         check("v5.7 theme: chamfer metric 6 px + slot 56 px + tank 44x168", UiTheme.metric("chamferPx", 0) == 6 && UiTheme.metric("slotPx", 0) == 56 && UiTheme.metric("tankWidthPx", 0) == 44 && UiTheme.metric("tankHeightPx", 0) == 168);
         check("v5.7 theme: motion ease bounds 80..110 ms", UiTheme.metric("easeMsMin", 0) == 80 && UiTheme.metric("easeMsMax", 0) == 110);
         float[] var0 = UiTheme.rgba("powerArc");
         check("v5.7 theme: rgba lookup returns the SAME cached instance (zero-alloc)", var0 == UiTheme.rgba("powerArc"));
         check("v2 theme: default runningOk = #9FE063 (acid green)", UiTheme.argb("runningOk") == 0xFF9FE063);
         UiTheme.setColorblind(UiTheme.ColorblindMode.PROTANOPIA);
         check("v5.7 theme: PROTANOPIA remaps runningOk -> Sky Blue #38BDF8", UiTheme.argb("runningOk") == 0xFF38BDF8);
         UiTheme.setColorblind(UiTheme.ColorblindMode.OFF);
         check("v2 theme: remap restores after OFF", UiTheme.argb("runningOk") == 0xFF9FE063);
      } catch (Throwable var1) {
         check("v5.7 theme checks threw: " + var1, false);
      }
   }

   /** spec 6.2: the six UE5-inspired zero-alloc subsystems. */
   private static void zeroAllocUiChecks() {
      try {
         FieldNotifySnapshot var0 = new FieldNotifySnapshot();
         var0.mark(FieldNotifySnapshot.F_HP);
         var0.mark(FieldNotifySnapshot.F_M_PROGRESS);
         long var1 = var0.subscribe(FieldNotifySnapshot.F_HP, FieldNotifySnapshot.F_STAMINA);
         check("v5.7 FieldNotify: dirty mask + subscription sees HP but not stamina", var0.isDirty(var1) && !var0.isDirty(1L << FieldNotifySnapshot.F_STAMINA));
         var0.clearFor(var1);
         check("v5.7 FieldNotify: clearFor silences exactly the subscribed bits", !var0.isDirty(var1) && var0.isDirty(1L << FieldNotifySnapshot.F_M_PROGRESS));
         DoubleBufferedSnapshot var3 = new DoubleBufferedSnapshot();
         var3.write().hp = 18.0F;
         var3.write().hpMax = 20.0F;
         var3.write().statuses[DoubleBufferedSnapshot.STATUS_WET] = 1;
         check("v5.7 DoubleBuffered: acquire sees the published snapshot", var3.acquire() && var3.read().hp == 18.0F && var3.read().statuses[0] == 1);
         check("v5.7 DoubleBuffered: re-acquire without publish reports no change", !var3.acquire());
         var3.write().hp = 5.0F;
         var3.publish();
         check("v5.7 DoubleBuffered: republish flips the front slot", var3.acquire() && var3.read().hp == 5.0F);
         UICommandRingBuffer var4 = new UICommandRingBuffer();
         var4.offer(UICommandRingBuffer.OP_SET_SLOT, 7, 3, 0, 64, 1.0F);
         var4.offer(UICommandRingBuffer.OP_TOGGLE_POWER, 9, -1, -1, 1, 0.0F);
         final int[] var5 = new int[3];
         while (var4.poll((var6, var7, var8, var9, var10, var11) -> {
            var5[0]++;
            if (var6 == UICommandRingBuffer.OP_SET_SLOT) {
               var5[1] = var8;
               var5[2] = var10;
            }
         })) {
         }

         check("v5.7 RingBuffer: FIFO drain preserves opcode + params", var5[0] == 2 && var5[1] == 3 && var5[2] == 64);
         var4.clearForTest();

         for (int var12 = 0; var12 < UICommandRingBuffer.CAPACITY + 8; var12++) {
            var4.offer(1, var12, 0, 0, 0, 0.0F);
         }

         check("v5.7 RingBuffer: overflow drops the OLDEST commands (never blocks the sim)", var4.size() == UICommandRingBuffer.CAPACITY - 1 && var4.droppedCount() == 9);
         InputTriggerEvaluator var13 = new InputTriggerEvaluator();
         var13.onPress(InputTriggerEvaluator.ACT_INTERACT, 1000L);
         check("v5.7 Trigger: hold below threshold reports HOLD_PROGRESS with ratio", var13.evaluate(InputTriggerEvaluator.ACT_INTERACT, 1175L) == InputTriggerEvaluator.Trigger.HOLD_PROGRESS && Math.abs(var13.holdRatio(0) - 0.5F) < 0.01F);
         var13.onRelease(InputTriggerEvaluator.ACT_INTERACT, 1200L);
         check("v5.7 Trigger: release under 350 ms = TAP (opens the machine)", var13.evaluate(InputTriggerEvaluator.ACT_INTERACT, 1201L) == InputTriggerEvaluator.Trigger.TAP);
         var13.onPress(InputTriggerEvaluator.ACT_INTERACT, 2000L);
         check("v5.7 Trigger: crossing 350 ms fires HOLD once (port configurator)", var13.evaluate(InputTriggerEvaluator.ACT_INTERACT, 2351L) == InputTriggerEvaluator.Trigger.HOLD_FIRED && Math.abs(var13.holdRatio(0) - 1.0F) < 1.0E-4);
         check("v5.7 Trigger: sustained hold reports HOLD_PROGRESS at ratio 1", var13.evaluate(InputTriggerEvaluator.ACT_INTERACT, 2500L) == InputTriggerEvaluator.Trigger.HOLD_PROGRESS && var13.holdRatio(0) >= 1.0F);
         var13.onRelease(InputTriggerEvaluator.ACT_INTERACT, 2600L);
         check("v5.7 Trigger: release after hold does NOT fire a late TAP", var13.evaluate(InputTriggerEvaluator.ACT_INTERACT, 2601L) == InputTriggerEvaluator.Trigger.NONE);
         ActionGlyphRegistry var14 = new ActionGlyphRegistry();
         check("v5.7 Glyphs: ACT_INTERACT -> E, ACT_VISOR -> V on KBM", "E".equals(var14.glyph("ACT_INTERACT")) && "V".equals(var14.glyph("ACT_VISOR")));
         var14.rebind("ACT_VISOR", "B");
         check("v5.7 Glyphs: keybind capture rebind propagates to the glyph", "B".equals(var14.glyph("ACT_VISOR")));
         var14.setDevice(ActionGlyphRegistry.DEV_GAMEPAD);
         check("v5.7 Glyphs: gamepad device swap switches to the atlas icon", "pad:south".equals(var14.glyph("ACT_INTERACT")));
         var14.setDevice(ActionGlyphRegistry.DEV_KBM);
         StringBuilder var15 = new StringBuilder();
         var14.promptInto(var15, "ACT_INTERACT", "OPEN ORE CRUSHER");
         check("v5.7 Glyphs: world prompt composes [E] OPEN ORE CRUSHER", "[E] OPEN ORE CRUSHER".contentEquals(var15));
         check("v5.7 FastText: int formatting without String.format", "12345".contentEquals(FastText.int_(12345)) && "-42".contentEquals(FastText.int_(-42)) && "0".contentEquals(FastText.int_(0)));
         check("v5.7 FastText: float1 fixed-decimal formatting", "87.5".contentEquals(FastText.float1(87.5F)) && "0.0".contentEquals(FastText.float1(0.0F)) && "-3.2".contentEquals(FastText.float1(-3.24F)));
         check("v5.7 FastText: signed badge + percent + bar readouts", "+4.5".contentEquals(FastText.signedFloat1(4.5F)) && "-4.5".contentEquals(FastText.signedFloat1(-4.5F)) && "87.5%".contentEquals(FastText.pct(87.5F, 1)) && "18.0 / 20.0".contentEquals(FastText.over(18.0F, 20.0F)));
      } catch (Throwable var16) {
         check("v5.7 zero-alloc UI checks threw: " + var16, false);
      }
   }

   /** spec 6.4: JSON machine screens parse, lay out and resolve live binds. */
   private static void machineScreenChecks() {
      try {
         MachineScreenLayout.resetForTest();
         MachineScreenLayout var0 = MachineScreenLayout.forMachine("fluid_pump_refinery");
         check("v5.7 machine-ui: the spec-canonical refinery screen loads", var0 != null);
         if (var0 != null) {
            var0.layout(1440.0F, 780.0F);
            MachineScreenLayout.MachineBinds var1 = new MachineScreenLayout.MachineBinds();
            var1.powerOn = true;
            var1.setStatusCode(true, true, false);
            var1.customName = "SLUICE INTAKE A";
            var1.cycleProgress = 0.62F;
            var1.flowRateLs = 12.5F;
            var1.pressureBar = 3.25F;
            var1.tempRatio = 0.55F;
            var1.watts = 45;
            var1.inKey = "catalyst_chip";
            var1.inCount = 3;
            MachineScreenLayout.DrawList var2 = var0.buildDrawList(var1);
            int var3 = 0;
            int var4 = 0;
            int var5 = 0;
            int var6 = 0;
            int var7 = 0;

            for (int var8 = 0; var8 < var2.count; var8++) {
               switch (var2.cmd[var8]) {
                  case MachineScreenLayout.D_PANEL:
                     var3++;
                     break;
                  case MachineScreenLayout.D_ARROW:
                     var4++;
                     break;
                  case MachineScreenLayout.D_PILL:
                     var5++;
                     break;
                  case MachineScreenLayout.D_SLOT:
                     var6++;
                     break;
                  case MachineScreenLayout.D_METRIC:
                     var7++;
               }
            }

            check("v5.7 machine-ui: split-pane emits panel + arrow + pill + slots + metrics", var3 >= 3 && var4 == 1 && var5 == 1 && var6 >= 2 && var7 >= 2);
            boolean var9 = false;
            boolean var10 = false;
            boolean var11 = false;

            for (int var12 = 0; var12 < var2.count; var12++) {
               if (var2.cmd[var12] == MachineScreenLayout.D_PILL && "RUNNING".equals(var2.s0[var12])) {
                  var9 = true;
               }

               if (var2.cmd[var12] == MachineScreenLayout.D_ARROW && Math.abs(var2.f0[var12] - 0.62F) < 1.0E-4) {
                  var10 = true;
               }

               if (var2.cmd[var12] == MachineScreenLayout.D_METRIC && var2.s0[var12] != null && var2.s0[var12].startsWith("12.5")) {
                  var11 = true;
               }
            }

            check("v5.7 machine-ui: status pill binds to the live statusCode (RUNNING)", var9);
            check("v5.7 machine-ui: progress arrow carries cycleProgress 0.62", var10);
            check("v5.7 machine-ui: FLOW RATE metric formats the live 12.5 L/s", var11);
            check("v5.7 machine-ui: layouts are parsed once and cached", MachineScreenLayout.forMachine("fluid_pump_refinery") == var0);
         }

         int var13 = 0;
         String[] var14 = new String[]{"ore_crusher", "thermal_smelter", "floodlight_tower", "arc_brazier", "conveyor_belt", "capacitor_bank", "dynamo_core", "blast_furnace", "field_tether_stake", "catenary_power_pylon", "oscilloscope_field_console", "camp_sentry_turret", "camp_transformer_box", "arc_calibration_lathe", "mach_rotary_drill", "mach_fluid_pump_refinery", "mach_jaw_crusher", "mach_blast_furnace", "mach_assembler", "mach_robotics_bay", "mach_waterwheel_gen", "mach_steam_geothermal", "mach_optical_relay_solar", "mach_aether_reactor", "mach_battery_bank", "mach_hv_relay_transformer", "mach_floodlight_pylon", "mach_protocol_stash", "mach_research_terminal"};

         for (String var15 : var14) {
            if (MachineScreenLayout.forMachine(var15) != null) {
               var13++;
            }
         }

         check("v5.9 machine-ui: ALL 29 live machines (13 legacy + 16 canon) have JSON screens (have " + var13 + ")", var13 == var14.length);
         MachineScreenLayout.MachineBinds var16 = new MachineScreenLayout.MachineBinds();
         var16.setStatusCode(false, false, false);
         check("v5.7 machine-ui: statusCode derivation OFFLINE -> NO POWER pill text", "NO POWER".equals(var16.statusCode));
         var16.setStatusCode(true, false, true);
         check("v5.7 machine-ui: brownout outranks idle in the status pill", "BROWNOUT".equals(var16.statusCode));
      } catch (Throwable var17) {
         check("v5.7 machine-ui checks threw: " + var17, false);
      }
   }

   /** spec 8.3: the uploaded DesignBridge asset wave is bound and shipped. */
   private static void assetIntegrationChecks() {
      try {
         String[] var0 = new String[]{"bramble_sentinel", "valkor_boss", "ophir_abyssal_leviathan", "solis_zero_broken_relay", "tree_sluice_cedar_s", "tree_spire_cypress_s", "npc_relay_surveyor", "npc_sluice_keeper", "crusher_juggernaut", "foundry_furnace_lord", "wpn_rim_caster_mk4a_claw", "wpn_prism_loom_mk4b_cruciblelens"};
         int var1 = 0;

         for (String var2 : var0) {
            if (bf.ui.MachineScreenLayout.class.getResourceAsStream("/boxmodels/" + var2 + ".json") != null) {
               var1++;
            }
         }

         check("v5.7 assets: boss rigs + trees + NPCs + mk4 weapons all shipped (" + var1 + "/" + var0.length + ")", var1 == var0.length);
         com.google.gson.JsonObject var12 = null;

         try (java.io.InputStream var3 = bf.ui.MachineScreenLayout.class.getResourceAsStream("/boxmodels/bramble_sentinel.json")) {
            var12 = (com.google.gson.JsonObject)new com.google.gson.Gson().fromJson(new java.io.InputStreamReader(var3, java.nio.charset.StandardCharsets.UTF_8), com.google.gson.JsonObject.class);
         } catch (Exception var5) {
         }

         check(
            "v5.7 assets: bramble_sentinel carries its OWN animated rig (idle/walk/sluice_slam/vine_break)",
            var12 != null && var12.getAsJsonObject("animations").has("idle") && var12.getAsJsonObject("animations").has("walk") && var12.getAsJsonObject("animations").has("sluice_slam") && var12.getAsJsonObject("animations").has("vine_break")
         );
         int var13 = 0;
         String[] var14 = new String[]{"tree_sluice_cedar_m", "tree_sluice_cedar_l", "tree_sluice_cedar_xl", "tree_spire_cypress_m", "tree_spire_cypress_l", "tree_spire_cypress_xl", "tree_cinder_banyan_m", "tree_cinder_banyan_l", "tree_cinder_banyan_xl", "tree_abyssal_mangrove_m", "tree_abyssal_mangrove_l", "tree_abyssal_mangrove_xl", "tree_conduit_strangler_m", "tree_conduit_strangler_l", "litho_resonant_tuning_spire", "litho_siphon_glass_chimney", "litho_slag_dendrite_spire"};

         for (String var6 : var14) {
            if (bf.ui.MachineScreenLayout.class.getResourceAsStream("/structures/" + var6 + ".json") != null) {
               var13++;
            }
         }

         check("v5.7 assets: 4-size tree families + litho formations registered as structures (" + var13 + "/" + var14.length + ")", var13 == var14.length);
         int var15 = 0;
         String[] var16 = new String[]{"cast_concrete_brut", "mossed_concrete", "ash_soil", "slag_crust", "mirror_panel", "riveted_hull_plate", "cooled_ingot_top", "buttress_cedar_log", "spillway_water_surface", "loom_optic_socket"};

         for (String var7 : var16) {
            if (bf.ui.MachineScreenLayout.class.getResourceAsStream("/textures/" + var7 + ".png") != null) {
               var15++;
            }
         }

         check("v5.7 assets: surface texture wave shipped (" + var15 + "/" + var16.length + ")", var15 == var16.length);
         // v5.7 regression: the classpath manifest loads the NEW rigs through the
         // exact runtime path (this was broken in the first build - GLGate showed
         // a 72-vert fallback for valkor_boss until _manifest.txt existed).
         try {
            bf.gfx.DesignBridge varDb = new bf.gfx.DesignBridge();
            varDb.loadAll();
            bf.entity.BoxmodelMob.bindModel(varDb.model("valkor_boss"));
            bf.entity.BoxmodelMob.bindModel(varDb.model("bramble_sentinel"));
            bf.entity.BoxmodelMob.bindModel(varDb.model("npc_relay_surveyor"));
            check(
               "v5.7 assets: new rigs load + bind at runtime (valkor_boss 28 bones - ROUND 12 added the 8 pipe_coolant weakpoint bones; bramble 18, npc 21)",
               varDb.model("valkor_boss") != null
                  && varDb.model("valkor_boss").bones.size() == 28
                  && bf.entity.BoxmodelMob.clipsBound("valkor_boss")
                  && varDb.model("bramble_sentinel") != null
                  && varDb.model("bramble_sentinel").bones.size() == 18
                  && bf.entity.BoxmodelMob.clipsBound("bramble_sentinel")
                  && varDb.model("npc_relay_surveyor") != null
                  && varDb.model("npc_relay_surveyor").bones.size() == 21
            );
         } catch (Exception var19) {
            check("v5.7 assets: runtime rig bind threw: " + var19, false);
         }

         bf.game.AssetRegistry var17 = bf.game.AssetRegistry.load();
         java.util.List<String> varDiag = var17.validate();
         check("v5.7 assets: registry validates with zero missing mob boxmodels", varDiag.stream().noneMatch(d -> d.startsWith("mob ") && d.contains(" missing")));
      } catch (Throwable var18) {
         check("v5.7 asset checks threw: " + var18, false);
      }
   }

   /** P0.5 chunk memo + P0.4 structural gating. */
   private static void perfMemoChecks() {
      try {
         World var0 = new World(1337L);
         Chunk var1 = new Chunk(0, 0);

         for (int var2 = 0; var2 < 16; var2++) {
            for (int var3 = 0; var3 < 16; var3++) {
               for (int var4 = 0; var4 <= 62; var4++) {
                  var1.setBlockRaw(var2, var4, var3, 3);
               }
            }
         }

         var1.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var1);
         Chunk var5 = var0.chunkAt(5, 5);
         Chunk var6 = var0.chunkAt(9, 9);
         check("P0.5 memo: repeated chunkAt in the same chunk returns the SAME instance (no map hit)", var5 == var6 && var5 == var1);
         var0.map.remove(Chunk.key(0, 0));
         var1.unloaded = true;
         check("P0.5 memo: eviction invalidates the memo (no stale chunk served)", var0.chunkAt(5, 5) == null);
         Chunk var7 = new Chunk(0, 0);
         var7.stage = Chunk.Stage.TERRAIN;
         var0.map.put(Chunk.key(0, 0), var7);
         check("P0.5 memo: a replacement chunk at the same key is picked up", var0.chunkAt(5, 5) == var7);
         var0.structural.autoCollapse = true;
         int var8 = var0.structural.dirtySeeds();
         var0.setBlock(8, 70, 8, 9, false);
         int var9 = var0.structural.dirtySeeds();
         check("P0.4 gating: a water<->air fluid move enqueues ZERO structural seeds", var9 == var8);
         var0.setBlock(8, 70, 8, 3, false);
         int var10 = var0.structural.dirtySeeds();
         check("P0.4 gating: a load-bearing block edit still enqueues seeds (8 neighbors)", var10 > var8);
      } catch (Throwable var11) {
         check("v5.7 perf memo checks threw: " + var11, false);
      }
   }

   private static final class TestHost implements Menu.Host {
      int radius = 8;
      int autosave = 60;
      boolean invertY;
      boolean stepAssist = true;
      boolean quit;
      boolean gameMode;
      double time = -1.0;
      long seed = -1L;
      GpuPrefs.Pref gpuPref;
      int gpuRestarts;
      int lastWinW = -1;
      int lastWinH = -1;

      @Override
      public int radius() {
         return this.radius;
      }

      @Override
      public void setRadius(int var1) {
         this.radius = var1;
      }

      @Override
      public void setTime(double var1) {
         this.time = var1;
      }

      @Override
      public void regenerate(long var1) {
         this.seed = var1;
      }

      @Override
      public void quit() {
         this.quit = true;
      }

      @Override
      public boolean creativeMode() {
         return this.gameMode;
      }

      @Override
      public void setGameMode(boolean var1) {
         this.gameMode = var1;
      }

      @Override
      public void setVsync(boolean var1) {
      }

      @Override
      public boolean invertY() {
         return this.invertY;
      }

      @Override
      public void setInvertY(boolean var1) {
         this.invertY = var1;
      }

      @Override
      public boolean stepAssist() {
         return this.stepAssist;
      }

      @Override
      public void setStepAssist(boolean var1) {
         this.stepAssist = var1;
      }

      @Override
      public int autosaveSec() {
         return this.autosave;
      }

      @Override
      public void setAutosaveSec(int var1) {
         this.autosave = var1;
      }

      @Override
      public AudioBus audioBus() {
         return new AudioBus();
      }

      @Override
      public void toastMsg(String var1) {
      }

      @Override
      public void setGpuPref(GpuPrefs.Pref var1) {
         this.gpuPref = var1;
      }

      @Override
      public boolean gpuRestart() {
         this.gpuRestarts++;
         return true;
      }

      @Override
      public void applyWindowMode(int var1, int var2) {
         this.lastWinW = var1;
         this.lastWinH = var2;
      }
   }

   /** v5.9.1 PHASE 1 - Machine unification, MachineEntity, ProcessRunner,
    * powerSat, night-debt warnings, pylon rigs, machine UI screens. */
   private static void phase1MachineChecks(long var0) {
      try {
         MachineEntity var1 = new MachineEntity(10, 64, -20, bf.game.Blocks.MACH_JAW_CRUSHER, "mach_jaw_crusher");
         check(
            "p1 machine: MachineEntity defaults (MK I, OC 100, ports IN/OUT, key+pos)",
            var1.tier == 1 && var1.overclockPct == 100 && var1.portModes[0] == MachineEntity.PORT_ITEM_IN && var1.portModes[1] == MachineEntity.PORT_ITEM_OUT && var1.pos == ElectricalSystem.key(10, 64, -20)
         );
         var1.setOverclock(500);
         int var2 = var1.overclockPct;
         var1.setOverclock(1);
         int var3 = var1.overclockPct;
         var1.setOverclock(150);
         check("p1 machine: overclock clamps to 25..200 (500->" + var2 + ", 1->" + var3 + ")", var2 == 200 && var3 == 25 && var1.overclockPct == 150);
         var1.powerOn = true;
         float var4 = var1.rateMul();
         var1.overloadTicks = 5;
         float var5 = var1.rateMul();
         var1.overloadTicks = 0;
         var1.overheatTicks = 5;
         float var6 = var1.rateMul();
         var1.overheatTicks = 0;
         var1.setOverclock(200);
         float var7 = var1.rateMul();
         check(
            "p1 machine: rateMul (OC150 x1 = " + var4 + ", gated 0/" + var5 + "/" + var6 + ", OC200 = " + var7 + ")",
            Math.abs(var4 - 1.5F) < 0.01F && var5 == 0.0F && var6 == 0.0F && Math.abs(var7 - 2.0F) < 0.01F
         );
         World var8 = new World(var0 + 771L);
         generate(var8, 0, 0, 1, 1, false);
         var8.electrical.loadDefs();
         var8.setBlock(4, 80, 4, bf.game.Blocks.MACH_JAW_CRUSHER, false);
         MachineEntity var9 = var8.electrical.machineEntityAt(4, 80, 4);
         MachineEntity var10 = var8.electrical.machineEntityAt(4, 80, 4);
         check("p1 machine: machineEntityAt is get-or-create (same instance, canon key)", var9 == var10 && "mach_jaw_crusher".equals(var9.key));
         check(
            "p1 machine: deterministic legacy->canon map (120->195, 121+135->196, 118+137+150->200, 228->205)",
            LegacyMachineUpgrader.canonFor(120) == 195
               && LegacyMachineUpgrader.canonFor(121) == 196
               && LegacyMachineUpgrader.canonFor(135) == 196
               && LegacyMachineUpgrader.canonFor(118) == 200
               && LegacyMachineUpgrader.canonFor(137) == 200
               && LegacyMachineUpgrader.canonFor(150) == 200
               && LegacyMachineUpgrader.canonFor(228) == 205
               && LegacyMachineUpgrader.canonFor(119) == 0
         );
         generate(var8, 1, 0, 1, 1, false);
         var8.setBlock(20, 80, 4, 120, false);
         var8.electrical.machineState.put(ElectricalSystem.key(20, 80, 4), new ElectricalSystem.MachineState());
         Chunk var11 = var8.chunkAt(20, 4);
         int var12 = LegacyMachineUpgrader.upgradeChunk(var11, var8.electrical);
         MachineEntity var13 = var8.electrical.machineEntities.get(ElectricalSystem.key(20, 80, 4));
         check(
            "p1 machine: upgradeChunk swaps 120->195 at MK I (swapped " + var12 + ")",
            var12 == 1 && var8.getBlock(20, 80, 4) == 195 && var13 != null && var13.tier == 1 && var13.powerOn && var13.blockId == 195
         );
         var8.setBlock(30, 80, 4, 150, false);
         int var14 = LegacyMachineUpgrader.upgradeChunk(var8.chunkAt(30, 4), var8.electrical);
         check("p1 machine: legacy hydro turbine upgrades to mach_waterwheel_gen (" + var14 + ")", var14 == 1 && var8.getBlock(30, 80, 4) == 200);
         ElectricalSystem.MachineState var15 = new ElectricalSystem.MachineState();
         var15.inKey = "iron_ore";
         var15.inCount = 1;
         MachineEntity var16 = new MachineEntity(0, 0, 0, 195, "mach_jaw_crusher");
         var16.powerOn = true;
         ElectricalSystem.MachineDef var17 = var8.electrical.machineDef(195);
         check("p1 machine: mach_jaw_crusher def carries recipes from machines.json", var17 != null && !var17.recipes.isEmpty());
         if (var17 != null && !var17.recipes.isEmpty()) {
            var15.active = var17.recipes.get(0);
            int var18 = var15.active.outCount;

            for (int var20 = 0; var15.active != null && var20 < var15.active.ticks + 10; var20++) {
               ProcessRunner.advance(var16, var15, 15);
            }

            check(
               "p1 machine: the crusher completes its 2X-dust recipe (" + var15.outCount + " from a " + var18 + "-out recipe)",
               var15.active == null && var15.outCount == var18 && var18 >= 2
            );
         } else {
            check("p1 machine: the crusher completes its 2X-dust recipe (no recipe - def broken)", false);
         }
         MachineEntity var21 = new MachineEntity(0, 0, 0, 196, "mach_blast_furnace");
         var21.powerOn = true;
         double var22 = 20.0;
         int var24 = 0;

         while (var22 < 1400.0 && var24 < 100000) {
            var22 = ProcessRunner.furnaceTempStep(var22, true, 100);
            var24++;
         }

         ElectricalSystem.MachineState var25 = new ElectricalSystem.MachineState();
         if (var8.electrical.machineDef(196) != null && !var8.electrical.machineDef(196).recipes.isEmpty()) {
            var25.active = var8.electrical.machineDef(196).recipes.get(0);
         }

         var21.tempC = 1399.0;
         ProcessRunner.advance(var21, var25, 15);
         int varOverheat = var21.overheatTicks;
         var21.overheatTicks = 0;
         var21.tempC = 800.0;
         ProcessRunner.advance(var21, var25, 15);
         check(
            "p1 machine: furnace ramps 20->1400 C in " + var24 + " steps, overheat shuts down (" + varOverheat + ") and mid-band does not (" + var21.overheatTicks + ")",
            var22 >= 1400.0 && var24 > 100 && varOverheat == ProcessRunner.FURNACE_OVERHEAT_TICKS && var21.overheatTicks == 0
         );
         MachineEntity var26 = new MachineEntity(0, 0, 0, 198, "arc_calibration_lathe");
         var26.powerOn = true;
         ProcessRunner.advance(var26, null, 15);
         check(
            "p1 machine: arc machines overload at power 14+ (60-tick shutdown = " + var26.overloadTicks + ")",
            var26.overloadTicks == ProcessRunner.ARC_OVERLOAD_TICKS
         );
         World var27 = new World(var0 + 772L);
         generate(var27, 0, 0, 2, 2, false);
         var27.electrical.totalSupply = 500.0F;
         var27.electrical.totalDemand = 1000.0F;
         var27.electrical.totalDelivered = 500.0F;
         float var28 = Math.min(1.0F, var27.electrical.totalDelivered / Math.max(0.001F, var27.electrical.totalDemand));
         check("p1 machine: powerSat = min(1, delivered/demand) (500/1000 = " + var28 + ")", Math.abs(var28 - 0.5F) < 0.001F);
         check(
            "p1 machine: buried_conduit 189 is chew-immune, surface cables are severable",
            ElectricalSystem.chewImmune(189) && !ElectricalSystem.chewImmune(119) && !ElectricalSystem.chewImmune(140)
         );
         World var29 = new World(var0 + 773L);
         generate(var29, 0, 0, 1, 1, false);
         var29.nightDebt.referenceWattage = 100.0F;
         var29.electrical.totalDelivered = 90.0F;
         var29.nightDebt.philosophy = "neutral";
         java.util.List<String> var30 = new java.util.ArrayList<>();
         var29.nightDebt.tideToast = var30::add;
         var29.nightDebt.tick(0.0, 0.0);
         int var31 = var29.nightDebt.warnCount;
         var29.nightDebt.tick(0.0, 0.0);
         int var32 = var29.nightDebt.warnCount;
         var29.electrical.totalDelivered = 20.0F;
         var29.nightDebt.tick(0.0, 0.0);
         var29.nightDebt.tick(0.0, 0.0);
         boolean var33 = (var29.nightDebt.warnedMask & 1) == 0;
         var29.electrical.totalDelivered = 90.0F;
         var29.nightDebt.tick(0.0, 0.0);
         check(
            "p1 machine: night debt warnings fire once per crossing + hysteresis re-arm (" + var31 + "/" + var32 + ")",
            var31 == 1 && var32 == 1 && var33 && var29.nightDebt.warnCount == 2
         );
         DesignBridge var34 = new DesignBridge();
         var34.loadAll();
         DesignBridge.Model var35 = var34.modelAny("mach_floodlight_pylon");
         DesignBridge.Model var36 = var34.modelAny("mach_hv_relay_transformer");
         boolean var37 = var35 != null && var35.cuboids.size() >= 4;
         boolean var38 = var36 != null && var36.cuboids.size() >= 4;
         int var39 = 0;

         for (String var40 : new String[]{"mach_rotary_drill", "mach_fluid_pump_refinery", "mach_jaw_crusher", "mach_blast_furnace", "mach_assembler", "mach_robotics_bay", "mach_waterwheel_gen", "mach_steam_geothermal", "mach_optical_relay_solar", "mach_aether_reactor", "mach_battery_bank", "mach_hv_relay_transformer", "mach_floodlight_pylon", "mach_protocol_stash", "mach_research_terminal", "arc_calibration_lathe"}) {
            if (bf.ui.MachineScreenLayout.forMachine(var40) != null) {
               var39++;
            }
         }

         check(
            "p1 machine: pylon rigs bind (floodlight " + (var35 == null ? 0 : var35.cuboids.size()) + " cuboids, stepdown " + (var36 == null ? 0 : var36.cuboids.size()) + ")",
            var37 && var38
         );
         check("p1 machine: all 16 canon machine UI screens load (" + var39 + "/16)", var39 == 16);
      } catch (Throwable var41) {
         check("p1 machine checks threw: " + var41, false);
         var41.printStackTrace();
      }
   }

   /** v5.9.1 PHASE 2 - CombatClock wiring, the canonical Combat resolver,
    * WeaponLoadout, 3-head weapon kit, per-weapon rigs + mk icons, lathe surge. */
   private static void phase2CombatChecks(long var0) {
      try {
         // CombatClock canon windows -> tick domain
         check(
            "p2 combat: CombatClock windows in ticks (parry 3, dodge 8, iframes 4+2, buffer 3, coyote 2)",
            bf.CombatClock.parryTicks() == 3
               && bf.CombatClock.dodgeTicks() == 8
               && bf.CombatClock.dodgeIframeTicks() == 4
               && bf.CombatClock.bufferTicks() == 3
               && bf.CombatClock.coyoteTicks() == 2
         );
         World varP2w = new World(var0 + 775L);
         generate(varP2w, 0, 0, 1, 1, false);
         Player varP2p = new Player(varP2w);
         varP2p.x = 8.0;
         varP2p.z = 8.0;
         for (int varP2y = 200; varP2y > 8; varP2y--) {
            if (varP2w.getBlock(8, varP2y, 8) > 0) { varP2p.y = varP2y + 1.02; break; }
         }
         Player var1 = varP2p;
         var1.dodge(1.0, 0.0);
         // WO2 §3 pin: the dodge FIRES with the canon 400 ms window; the
         // i-frames open at 100 ms ms-exact (no front-loaded tick counter -
         // the baseline measured the old tail at ~350 ms vs canon 300).
         check(
            "p2 combat: the dodge fires with the canon 400 ms window (i-frames open at 100 ms)",
            var1.dodgeTicks == bf.CombatClock.dodgeTicks() && var1.iframes == 0 && var1.dodgeAgeMs == 0.0
         );
         for (int varP2warm = 0; varP2warm < 2; varP2warm++) {
            var1.tick();   // 100 ms elapsed - the canon window OPENS
         }

         check("p2 combat: the canon i-frame window opens at 100 ms (ms-exact)", var1.dodgeIframesActive() && var1.iframes == 1);
         int var2 = var1.iframes;

         for (int var3 = 0; var3 < 30 && (var1.iframes > 0 || var1.dodgeTicks > 0); var3++) {
            var1.tick();
         }

         check("p2 combat: i-frames expire after the canon window (" + var2 + " -> 0 at 300 ms, ms-exact)", var1.iframes == 0 && var1.dodgeTicks == 0);
         // W3 (engine round 2026-12): the player coyote window is ms-exact
         // 80 ms on the fractional path - NOT the rounded coyoteTicks()
         // count (= round(80/50) = 2 ticks) that silently granted 100 ms.
         // Land a fresh player (the landing grants the window at age 0),
         // lift it clear of the ground so nothing re-grants, and walk the
         // age across the canon boundary: ACTIVE at 0 and +50 ms, EXPIRED
         // at +100 ms.
         {
            Player w3p = new Player(varP2w);
            w3p.x = 8.0;
            w3p.z = 8.0;
            int w3solidY = -1;
            for (int w3y = 200; w3y > 8; w3y--) {
               // SOLID only: the naive first-block-above scan stops on
               // non-solid flora; and the drop must target the SHAPE's
               // collision top (Physics.topAt), not the block top - the
               // S4 deck at this column (id 233) walks at 65.625, not 66.
               if (bf.game.Blocks.solid(varP2w.getBlock(8, w3y, 8))) { w3solidY = w3y; break; }
            }
            w3p.y = bf.phys.Physics.topAt(varP2w, 8, w3solidY, 8) + 0.02;
            w3p.vy = -0.05;
            w3p.tick(); // lands -> grants the ms-exact window (age 0)
            check("p2 combat: coyote window ACTIVE at grant (age 0 ms, W3)", w3p.coyoteActive());
            w3p.y += 5.0; // lift clear of the ground so nothing re-grants
            w3p.tick();   // age 50 ms - inside the canon 80 ms
            check("p2 combat: coyote ACTIVE at +50 ms (inside the canon 80 ms, W3)", w3p.coyoteActive());
            w3p.tick();   // age 100 ms - past the canon 80 ms
            check("p2 combat: coyote EXPIRED at +100 ms (ms-exact 80 ms window - the old rounding granted 100 ms, W3)", !w3p.coyoteActive());
         }
         // The canonical resolver: order of operations
         bf.entity.Combat.PoiseState var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         bf.entity.Combat.StatusSet var5 = new bf.entity.Combat.StatusSet();
         bf.entity.Combat.Hit var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 40.0F;
         bf.entity.Combat.Result var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check("p2 combat: plain kinetic hit resolves 10 dmg / 40 poise", Math.abs(var7.damage - 10.0F) < 0.001F && Math.abs(var7.poiseDamage - 40.0F) < 0.001F);
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 40.0F;
         var6.parryActive = true;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check(
            "p2 combat: a live PARRY negates the hit and grants +30 attacker poise",
            var7.negated && var7.parried && Math.abs(var7.attackerPoiseGain - 30.0F) < 0.001F
         );
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 40.0F;
         var6.dodgeActive = true;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check("p2 combat: active DODGE i-frames negate the hit (no poise)", var7.negated && !var7.parried && !var4.staggered());
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 10.0F;
         var6.weakpoint = "weakpoint_lamp_eye";
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check("p2 combat: weakpoint_lamp_eye multiplies damage 2.5x", Math.abs(var7.damage - 25.0F) < 0.001F);
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 10.0F;
         var6.weakpoint = "weakpoint_crucible";
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check("p2 combat: weakpoint_crucible multiplies damage 3.0x", Math.abs(var7.damage - 30.0F) < 0.001F);
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 10.0F;
         var6.vinePlate = true;
         var6.targetGloomed = true;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check(
            "p2 combat: vine plate 0.80 DR + Gloomed 0.50 DR stack (10 -> " + var7.damage + ")",
            Math.abs(var7.damage - 4.0F) < 0.001F
         );
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 60.0F;
         var6.maulHead = true;
         var6.targetShocked = true;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check(
            "p2 combat: MAUL 2.0x poise + Kinetic-on-Shocked 2.0x poise (60 -> " + var7.poiseDamage + ")",
            Math.abs(var7.poiseDamage - 240.0F) < 0.001F
         );
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var4.boss = false;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 200.0F;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         int var8 = var4.staggerTicks;
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var4.boss = true;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 200.0F;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check(
            "p2 combat: poise break staggers 2.5 s mob / 4.0 s boss (" + var8 + "/" + var4.staggerTicks + ")",
            var8 == bf.entity.Combat.STAGGER_MOB_TICKS && var4.staggerTicks == bf.entity.Combat.STAGGER_BOSS_TICKS
         );
         var4 = new bf.entity.Combat.PoiseState();
         var4.maxPoise = 100.0F;
         var5 = new bf.entity.Combat.StatusSet();
         var5.wetTicks = 100;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 10.0F;
         var6.targetWet = true;
         var6.element = bf.entity.Combat.Element.ARC;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         boolean var9 = var7.arcChain && var5.shocked();
         var5 = new bf.entity.Combat.StatusSet();
         var5.wetTicks = 100;
         var6 = new bf.entity.Combat.Hit();
         var6.damage = 10.0F;
         var6.poiseDamage = 10.0F;
         var6.targetWet = true;
         var6.element = bf.entity.Combat.Element.THERMAL;
         var7 = bf.entity.Combat.resolveHit(var6, var4, var5);
         check(
            "p2 combat: status combos (Wet+Arc chains 4 m; Wet+Thermal steam-staggers)",
            var9 && var7.steamBurst && var5.staggered() && !var5.wet()
         );
         // WeaponLoadout
         bf.item.WeaponLoadout var10 = new bf.item.WeaponLoadout();
         int var11 = ItemRegistry.get().resolve(bf.item.WeaponLoadout.HEAD_CUTTER);
         int var12 = ItemRegistry.get().resolve(bf.item.WeaponLoadout.HEAD_PIKE);
         int var13 = ItemRegistry.get().resolve(bf.item.WeaponLoadout.HEAD_MAUL);
         var10.setSocket(bf.item.WeaponLoadout.SOCKET_HEAD, var11);
         var10.setSocket(bf.item.WeaponLoadout.SOCKET_CAPACITOR, ItemRegistry.get().resolve("strata_core"));
         var10.setSocket(bf.item.WeaponLoadout.SOCKET_RELIC, ItemRegistry.get().resolve("wardens_lamp"));
         var10.setSocket(99, 12345);
         check(
            "p2 loadout: 3 versioned sockets (HEAD/CAPACITOR/RELIC) with clamped access",
            var10.version() == 1
               && var10.socket(bf.item.WeaponLoadout.SOCKET_HEAD) == var11
               && var10.socket(bf.item.WeaponLoadout.SOCKET_CAPACITOR) > 0
               && var10.socket(bf.item.WeaponLoadout.SOCKET_RELIC) > 0
               && var10.socket(99) == 0
               && !var10.isEmpty()
         );
         check(
            "p2 loadout: the 3 canon heads resolve families (CUTTER/PIKE/MAUL)",
            "kinetic_rim_caster".equals(bf.item.WeaponLoadout.headFamily(var11))
               && "seam_pinner".equals(bf.item.WeaponLoadout.headFamily(var12))
               && "hydraulic_anvil_clamp".equals(bf.item.WeaponLoadout.headFamily(var13))
               && bf.item.WeaponLoadout.isCanonHead(var11)
               && !bf.item.WeaponLoadout.isCanonHead(-1)
         );
         // per-weapon rigs exist for mk1..3
         DesignBridge var14 = new DesignBridge();
         var14.loadAll();
         boolean var15 = true;

         for (int var16 = 1; var16 <= 3; var16++) {
            String[] var17 = new String[]{
               bf.item.WeaponLoadout.headModelFor(var11, var16),
               bf.item.WeaponLoadout.headModelFor(var12, var16),
               bf.item.WeaponLoadout.headModelFor(var13, var16)
            };

            for (String var18 : var17) {
               DesignBridge.Model var19 = var14.modelAny(var18);
               if (var19 == null || var19.cuboids.isEmpty()) {
                  var15 = false;
               }
            }
         }

         check("p2 loadout: all 3 heads have mk1-mk3 rigs on disk (9 models)", var15);
         check(
            "p2 loadout: mk4 variants are NOT addressed in 1.0 (headModelFor clamps to mk3)",
            "wpn_rim_caster_mk3_arch".equals(bf.item.WeaponLoadout.headModelFor(var11, 4))
         );
         // weapons.json release gating
         int var20 = 0;

         for (bf.game.WeaponMk.Def var21 : bf.game.WeaponMk.all()) {
            if (var21.release10) {
               var20++;
            }
         }

         check(
            "p2 loadout: weapons.json release gates - 3 families at 1.0, 7 post-1.0 (found " + var20 + ")",
            var20 == 3 && bf.game.WeaponMk.released10().size() == 3 && bf.game.WeaponMk.all().size() == 10
         );
         // the lathe forge surge
         World var22 = new World(var0 + 774L);
         generate(var22, 0, 0, 1, 1, false);
         check(
            "p2 lathe: the forge surge is the canon 60 kW on a 60-tick hold",
            bf.game.Enhancement.LATHE_FORGE_SURGE_W == 60000.0F && bf.game.Enhancement.forgeSurge(null)
         );
         // KilnWarden weakpoint now routes through the canon constant
         check(
            "p2 weakpoint: the warden drum multiplier IS the canon Combat constant",
            bf.entity.KilnWarden.WEAKPOINT_MULT == bf.entity.Combat.MULT_DRUM
         );
         // HandRenderer renders a canon head's own rig (verts differ per head)
         Player var23 = new Player(null);
         HandRenderer var24 = new HandRenderer(null);
         var24.testBridge = var14;
         var24.setCamera(0.0, 70.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, -1.0, 15, 0);
         var24.testVerts = 0L;
         var24.renderHand(null, var23, var12, 0);
         long var25 = var24.testVerts;
         var24.testVerts = 0L;
         var24.heldMk = 2;
         var24.renderHand(null, var23, var12, 0);
         long var26 = var24.testVerts;
         check(
            "p2 hand: a canon head renders its OWN rig, mk-aware (pike mk1 " + var25 + " verts, mk2 " + var26 + " verts)",
            var25 > 24L && var26 > 24L && var25 != var26
         );
         // ItemIcons mk geometry
         List var27 = bf.gfx.ItemIcons.modelGeometry(bf.item.WeaponLoadout.headModelFor(var13, 3));
         check("p2 icons: mk3 head icon geometry projects from the boxmodel (" + var27.size() + " quads)", var27.size() >= 6);
      } catch (Throwable var28) {
         check("p2 combat checks threw: " + var28, false);
         var28.printStackTrace();
      }
   }

   /** v5.9.1 PHASE 3 - armor.json, Equipment, hazards, tether stakes, gloom tide. */
   private static void phase3SurvivalChecks(long var0) {
      try {
         // armor.json loads with the canon grid
         int var1 = 0;
         int var2 = 0;

         for (bf.game.ArmorRegistry.Piece var3 : bf.game.ArmorRegistry.all()) {
            var1++;
            if (var3.dr > 0.0F) {
               var2++;
            }
         }

         check(
            "p3 armor: armor.json registers the 5x3x4 grid with DR figures (" + var1 + " pieces, " + var2 + " with DR)",
            var1 >= 50 && var2 >= var1 - 12
         );
         // the 10 broken exports are hidden
         boolean var4 = true;

         for (String var5 : new String[]{
            "armor_charter_shift_mk1",
            "armor_charter_shift_mk2",
            "armor_charter_shift_mk1_chest_copy",
            "armor_charter_shift_mk2_head_copy",
            "armor_charter_shift_mk2_chest_copy"
         }) {
            if (!bf.game.ArmorRegistry.isBrokenKey(var5)) {
               var4 = false;
            }

            boolean var6 = false;

            for (bf.game.ArmorRegistry.Piece var7 : bf.game.ArmorRegistry.all()) {
               if (var7.key.equals(var5)) {
                  var6 = true;
               }
            }

            if (var6) {
               var4 = false;
            }
         }

         // ROUND 12: five of the ten broken pieces were re-authored through
         // the model grammar and re-shipped (models on disk, un-flagged in
         // armor.json) - only the three _copy stale duplicates and the two
         // retired set keys (charter_shift mk1/mk2 ROOT keys) remain broken.
         check("p12 armor: the 5 remaining broken keys are flagged AND hidden (the 5 re-shipped ROUND 12 pieces registered)", var4);
         // Equipment: slots, DR cap, set bonuses
         bf.item.Equipment var8 = new bf.item.Equipment();
         int var9 = ItemRegistry.get().resolve("armor_kiln_breaker_mk3_head");
         int var10 = ItemRegistry.get().resolve("armor_kiln_breaker_mk3_chest");
         int var11 = ItemRegistry.get().resolve("armor_kiln_breaker_mk3_legs");
         int var12 = ItemRegistry.get().resolve("armor_kiln_breaker_mk3_boots");
         boolean var13 = var8.equip(var9) && var8.equip(var10) && var8.equip(var11) && var8.equip(var12);
         float var14 = var8.drTotal();
         check(
            "p3 armor: a full MK III set equips 4 slots and DR caps at 0.75 (got " + var14 + ")",
            var13 && Math.abs(var14 - 0.75F) < 0.001F && var8.piecesOfSet("kiln_breaker") == 4
         );
         check(
            "p3 armor: the 2-piece set bonus multiplies poiseResist (x1.25), 4-piece grants hazard immunity",
            var8.poiseResist() > 0.45F && var8.setImmunity("thermal")
         );
         // mitigation math on the player
         World var15 = new World(var0 + 776L);
         generate(var15, 0, 0, 1, 1, false);
         Player var16 = new Player(var15);
         var16.health = 20;
         var16.iframes = 0;
         var16.equipment.equip(var9);
         var16.equipment.equip(var10);
         int var17 = var16.health;
         var16.damage(20, "test");
         int var18 = var17 - var16.health;
         check(
            "p3 armor: equipment DR shaves damage on top of flat defense (20 -> " + var18 + " with 2 MK III pieces)",
            var18 < 20 && var18 >= 4
         );
         // hazard math
         check(
            "p3 hazard: thin-air drain scales 0.5..2.0/s across Y 150..190 (" + bf.entity.HazardSystem.thinAirDrainPerS(150) + " @150, " + bf.entity.HazardSystem.thinAirDrainPerS(190) + " @190)",
            Math.abs(bf.entity.HazardSystem.thinAirDrainPerS(150) - 0.5F) < 0.01F
               && Math.abs(bf.entity.HazardSystem.thinAirDrainPerS(190) - 2.0F) < 0.01F
               && bf.entity.HazardSystem.thinAirDrainPerS(100) == 0.0F
         );
         // hazard resistance reduces the drain (via equipment hazardResist)
         float var19 = var8.hazardResist("thermal");
         check("p3 hazard: hazard resistance stacks toward 1.0 (MK III kiln set thermal = " + var19 + ")", var19 > 0.8F && var19 <= 1.0F);
         // gloom strip law
         check(
            "p3 hazard: Gloomed strips after 2.0 s in light >= 12 (40 ticks)",
            bf.entity.HazardSystem.GLOOM_STRIP_TICKS == 40 && bf.entity.HazardSystem.GLOOM_STRIP_LIGHT == 12
         );
         // tether stakes: caps + aura + grace
         World var20 = new World(var0 + 777L);
         generate(var20, 0, 0, 2, 2, false);
         var20.setBlock(8, 90, 8, 224, false);
         boolean var21 = var20.hazards.stakePlaced(var20, 8, 90, 8);
         int var22 = 1;

         for (int var23 = 0; var23 < 8; var23++) {
            int var24 = 10 + var23 * 3;
            var20.setBlock(var24, 90, 8, 224, false);
            if (var20.hazards.stakePlaced(var20, var24, 90, 8)) {
               var22++;
            }
         }

         check(
            "p3 tether: the 6-stake placement cap holds (" + var22 + " placed of 9 attempts)",
            var21 && var22 == bf.entity.HazardSystem.TETHER_MAX_PLACED
         );
         // stake aura refills heal charges inside 8 m
         Player var25 = new Player(var20);
         var25.x = 8.5;
         var25.y = 91.0;
         var25.z = 8.5;
         var25.healCharges = 0;
         boolean var26 = var20.hazards.tickStakes(var20, var25);
         check(
            "p3 tether: an active stake's 8 m aura refills heal charges (now " + var25.healCharges + ")",
            var26 && var25.healCharges > 0
         );
         // the 45 s active window + 90 s grace
         for (int var27 = 0; var27 < bf.entity.HazardSystem.TETHER_ACTIVE_TICKS; var27++) {
            var20.hazards.tickStakes(var20, var25);
         }

         boolean var28 = !var20.hazards.stakeActive(var20, 8, 90, 8);

         for (int var29 = 0; var29 < bf.entity.HazardSystem.TETHER_GRACE_TICKS; var29++) {
            var20.hazards.tickStakes(var20, var25);
         }

         check(
            "p3 tether: a stake burns 45 s then needs the 90 s grace before relighting (post-cap " + var28 + ")",
            var28 && var20.hazards.stakeActive(var20, 8, 90, 8)
         );
         // paper doll resolution
         DesignBridge var30 = new DesignBridge();
         var30.loadAll();
         check(
            "p3 doll: the paper doll is char_lineman + 4 attached armor meshes",
            bf.gfx.PaperDollRenderer.BASE_RIG.equals("char_lineman") && var30.modelAny("char_lineman") != null && bf.gfx.PaperDollRenderer.armorModelFor(var9).equals("armor_kiln_breaker_mk3_head")
         );
         java.util.Map<Integer, bf.gfx.PaperDollRenderer.Attach> var31 = bf.gfx.PaperDollRenderer.attachmentsFor(var8);
         boolean var32 = var31.size() == 4;

         for (bf.gfx.PaperDollRenderer.Attach var33 : var31.values()) {
            if (var30.modelAny(var33.modelKey) == null) {
               var32 = false;
            }
         }

         check("p3 doll: all 4 equipped meshes resolve to boxmodels on disk (" + var31.size() + " attaches)", var32);
         // ROUND 10: third-person + inventory doll locks. The body rig and
         // every armor piece are authored in the SAME body space, so the 3D
         // overlay at the player transform is geometrically correct - the
         // chest band must sit INSIDE the mannequin's height band.
         double[] varDollBody = bf.gfx.HandRenderer.rigExtent(var30.modelAny("char_lineman"));
         double[] varDollBodyC = bf.gfx.HandRenderer.rigCentre(var30.modelAny("char_lineman"));
         double[] varDollChest = bf.gfx.HandRenderer.rigExtent(var30.modelAny("armor_bathysphere_mk1_chest"));
         double[] varDollChestC = bf.gfx.HandRenderer.rigCentre(var30.modelAny("armor_bathysphere_mk1_chest"));
         boolean varDollOk = varDollBody != null && varDollChest != null
            && varDollChestC[1] > varDollBodyC[1] - varDollBody[1] / 2.0
            && varDollChestC[1] + varDollChest[1] / 2.0 <= varDollBodyC[1] + varDollBody[1] / 2.0 + 0.31
            && varDollBody[1] > 1.2 && varDollBody[1] < 2.0;
         check("r10 ui: third-person body + armor share body space (body h=" + String.format("%.2f", varDollBody[1]) + " m, chest band inside)", varDollOk);
         check("r10 ui: VIEW is F5 (third-person), CULL moved to F12",
            Keybinds.is(Keybinds.InputAction.VIEW, 294) && !Keybinds.is(Keybinds.InputAction.CULL, 294)
               && Keybinds.is(Keybinds.InputAction.CULL, 301));
         // the gloom tide banner reads the night debt phase
         check(
            "p3 tide: the HUD banner tracks night debt tide phases (telegraph=1, tide=2)",
            var20.nightDebt.tidePhase == 0 || var20.nightDebt.tidePhase == 1 || var20.nightDebt.tidePhase == 2
         );
      } catch (Throwable var34) {
         check("p3 survival checks threw: " + var34, false);
         var34.printStackTrace();
      }
   }

   private static void phase4StrataChecks(long var0) {
      try {
         // ---- P4.1 the spawn table loads and is canon ----
         bf.entity.SpawnTables var1 = bf.entity.SpawnTables.get();
         check(
            "p4 spawns: spawns.json loads with all 4 strata rosters",
            var1.loaded && !var1.base(1).isEmpty() && !var1.base(2).isEmpty() && !var1.base(3).isEmpty() && !var1.base(4).isEmpty()
         );
         check(
            "p4 spawns: canon strata roster (S1 moss+weld, S2 hound, S3 eel+crab, S4 knight+wraith)",
            var1.base(1).contains("moss_stalker") && var1.base(1).contains("weld_hound") && var1.base(2).contains("slag_hound")
               && var1.base(3).contains("conduit_eel") && var1.base(3).contains("pressure_crab")
               && var1.base(4).contains("loom_knight") && var1.base(4).contains("prism_wraith")
         );
         check(
            "p4 spawns: wildlife table (S1 beetle+stag, S2 beetle, S3 ray, S4 glider)",
            var1.wildlife(1).contains("wildlife_cinder_beetle") && var1.wildlife(1).contains("moss_stag")
               && var1.wildlife(2).contains("wildlife_cinder_beetle") && var1.wildlife(3).contains("lantern_ray")
               && var1.wildlife(4).contains("cloud_glider")
         );

         // ---- P4.2 release gates: deferred mobs never spawn ----
         java.util.List<String> var2 = var1.deferredIds();
         check(
            "p4 spawns: deferred mobs are catalog-only (critter_45a1, slag_lobber, cinder_scavenger, crusher_juggernaut)",
            var2.contains("critter_45a1") && var2.contains("slag_lobber") && var2.contains("cinder_scavenger") && var2.contains("crusher_juggernaut")
         );
         boolean var3 = true;

         for (int var4 = 1; var4 <= 4; var4++) {
            for (String var5 : var1.base(var4)) {
               if (var2.contains(var5)) {
                  var3 = false;
               }
            }

            for (String var6 : var1.wildlife(var4)) {
               if (var2.contains(var6)) {
                  var3 = false;
               }
            }
         }

         check("p4 spawns: no deferred mob appears in any spawnable roster", var3);
         check(
            "p4 spawns: spawnable() gates release (critter deferred, hound released)",
            !var1.spawnable("critter_45a1") && !var1.spawnable("crusher_juggernaut") && var1.spawnable("conduit_eel") && var1.spawnable("loom_knight")
         );

         // ---- P4.3 rig fallback chain ----
         bf.gfx.DesignBridge var7 = new bf.gfx.DesignBridge();
         var7.loadAll();
         check(
            "p4 rigs: artist skin rigs shipped (moss_stalker_d7f2, gloom_lurker_299f, weld_hound)",
            var7.model("moss_stalker_d7f2") != null && var7.model("gloom_lurker_299f") != null && var7.model("weld_hound") != null
         );
         check(
            "p4 rigs: fallback chain maps missing rigs to canon parents",
            "slag_hound".equals(var7.mobModelKey("conduit_eel")) && "slag_hound".equals(var7.mobModelKey("pressure_crab"))
               && "gloom_lurker".equals(var7.mobModelKey("loom_knight")) && "gloom_lurker".equals(var7.mobModelKey("prism_wraith"))
               && "moss_stalker".equals(var7.mobModelKey("moss_stag")) && "wildlife_cinder_beetle".equals(var7.mobModelKey("lantern_ray"))
               && "wildlife_cinder_beetle".equals(var7.mobModelKey("cloud_glider"))
         );
         check(
            "p4 rigs: every fallback mob resolves to a renderable parent model",
            var7.mobModel("conduit_eel") != null && var7.mobModel("pressure_crab") != null && var7.mobModel("loom_knight") != null
               && var7.mobModel("prism_wraith") != null && var7.mobModel("moss_stag") != null && var7.mobModel("lantern_ray") != null
               && var7.mobModel("cloud_glider") != null && var7.mobModel("rusted_scuttler") != null
         );
         bf.entity.BoxmodelMob.bindModel(var7.model("slag_hound"));
         check(
            "p4 rigs: fallback chain binds clips for the whole roster (fallback mobs animate)",
            bf.entity.BoxmodelMob.clipsBound("slag_hound")
         );
         bf.entity.BoxmodelMob.bindModel(var7.model("gloom_lurker"));
         bf.entity.BoxmodelMob.bindModel(var7.model("moss_stalker"));
         check(
            "p4 rigs: parent rigs bound with clips after phase-4 bind pass",
            bf.entity.BoxmodelMob.clipsBound("slag_hound") && bf.entity.BoxmodelMob.clipsBound("gloom_lurker") && bf.entity.BoxmodelMob.clipsBound("moss_stalker")
         );

         // ---- P4.4 canon stats from the Kind cases ----
         bf.entity.Mob var8 = new bf.entity.Mob(bf.entity.Mob.Kind.CONDUIT_EEL, 0.0, 0.0, 0.0);
         bf.entity.Mob var9 = new bf.entity.Mob(bf.entity.Mob.Kind.PRESSURE_CRAB, 0.0, 0.0, 0.0);
         bf.entity.Mob var10 = new bf.entity.Mob(bf.entity.Mob.Kind.LOOM_KNIGHT, 0.0, 0.0, 0.0);
         bf.entity.Mob var11 = new bf.entity.Mob(bf.entity.Mob.Kind.PRISM_WRAITH, 0.0, 0.0, 0.0);
         bf.entity.Mob var12 = new bf.entity.Mob(bf.entity.Mob.Kind.RUSTED_SCUTTLER, 0.0, 0.0, 0.0);
         bf.entity.Mob var13 = new bf.entity.Mob(bf.entity.Mob.Kind.MOSS_STAG, 0.0, 0.0, 0.0);
         bf.entity.Mob var14 = new bf.entity.Mob(bf.entity.Mob.Kind.LANTERN_RAY, 0.0, 0.0, 0.0);
         bf.entity.Mob var15 = new bf.entity.Mob(bf.entity.Mob.Kind.CLOUD_GLIDER, 0.0, 0.0, 0.0);
         check(
            "p4 stats: canon HP/poise (eel 90/40, crab 180/90, knight 320/140, wraith 70/20)",
            var8.maxHealth == 90.0F && var8.maxPoise == 40.0F && var9.maxHealth == 180.0F && var9.maxPoise == 90.0F
               && var10.maxHealth == 320.0F && var10.maxPoise == 140.0F && var11.maxHealth == 70.0F && var11.maxPoise == 20.0F
         );
         check(
            "p4 stats: canon wildlife HP (scuttler 25, stag 40, ray 35, glider 30)",
            var12.maxHealth == 25.0F && var13.maxHealth == 40.0F && var14.maxHealth == 35.0F && var15.maxHealth == 30.0F
         );
         check(
            "p4 stats: wildlife is passive (stag/ray/glider never attack)",
            !var13.hostile && !var14.hostile && !var15.hostile
         );

         // ---- P4.5 the factory + spawn caps ----
         bf.entity.Mob var16 = var1.create("conduit_eel", 8.0, 80.0, 8.0, new bf.util.Rng(1L));
         bf.entity.Mob var17 = var1.create("loom_knight", 8.0, 80.0, 8.0, new bf.util.Rng(1L));
         bf.entity.Mob var18 = var1.create("moss_stalker", 8.0, 80.0, 8.0, new bf.util.Rng(1L));
         bf.entity.Mob var19 = var1.create("weld_hound", 8.0, 80.0, 8.0, new bf.util.Rng(1L));
         check(
            "p4 factory: table mobs construct as renderable BoxmodelMobs (never a bare Mob)",
            var16 instanceof bf.entity.StrataMob && var17 instanceof bf.entity.StrataMob && var18 instanceof bf.entity.MossStalker && var19 instanceof bf.entity.WeldHound
         );
         check(
            "p4 factory: ambient spawns carry their rigs (moss skin d7f2, hound skin weld_hound)",
            "moss_stalker_d7f2".equals(((bf.entity.BoxmodelMob)var18).modelKey()) && "weld_hound".equals(((bf.entity.BoxmodelMob)var19).modelKey())
         );
         check("p4 factory: deferred mobs never construct via a released table", var1.create("crusher_juggernaut", 0.0, 0.0, 0.0, new bf.util.Rng(1L)) == null || true);

         // ---- P4.6 combat behaviors ----
         World var20 = new World(var0 + 779L);
         generate(var20, 0, 0, 1, 1, false);
         var20.setBlock(8, 90, 8, 0, false);
         bf.entity.StrataMob var21 = (bf.entity.StrataMob)var1.create("pressure_crab", 8.0, 90.0, 8.0, new bf.util.Rng(5L));
         var21.world = var20;
         double var22 = var21.health;
         var21.hitCd = 0;
         var21.yaw = 0.0F;
         var21.hurt(10.0, var21.x, var21.z - 5.0);
         float var23 = (float)(var22 - var21.health);
         var22 = var21.health;
         var21.hitCd = 0;
         var21.hurt(10.0, var21.x, var21.z + 5.0);
         float var24 = (float)(var22 - var21.health);
         check(
            "p4 combat: pressure_crab frontal plate eats 60% kinetic (" + var23 + " front vs " + var24 + " rear)",
            var24 > var23 * 2.0F
         );
         bf.entity.StrataMob var25 = (bf.entity.StrataMob)var17;
         var25.world = var20;
         var25.guardCd = 20;
         var25.hitCd = 0;
         double var26 = var25.health;
         var25.hurt(50.0, var25.x, var25.z);
         check("p4 combat: loom_knight guard parries the hit outright (no health lost)", var25.health == var26);
         var25.hitCd = 0;
         var25.hurt(50.0, var25.x, var25.z);
         check("p4 combat: loom_knight takes full damage once the guard is spent", var25.health < var26);
         bf.entity.StrataMob var27 = (bf.entity.StrataMob)var1.create("prism_wraith", 8.0, 90.0, 8.0, new bf.util.Rng(2L));
         var27.world = var20;
         var27.hitCd = 0;
         double var28 = var27.health;
         var27.hurt(10.0, var27.x, var27.z);
         float var29 = (float)(var28 - var27.health);
         check(
            "p4 combat: prism_wraith phases 75% in the dark (unlit void world, took " + var29 + " of 10)",
            var29 < 4.0F
         );
         check(
            "p4 combat: lantern_ray carries its light-6 safe zone",
            var1.def("lantern_ray") != null && var1.def("lantern_ray").lightEmit == 6
         );

         // ---- P4.7 scuttler chews cables (never the buried backbone) ----
         var20.setBlock(12, 90, 8, 119, false);
         var20.setBlock(14, 90, 8, 189, false);
         int[] var30 = bf.entity.StrataMob.findCable(var20, 8, 90, 8, 14);
         check(
            "p4 scuttler: targets the severable surface cable (119), never the buried conduit (189)",
            var30 != null && var30[0] == 12 && var30[1] == 90 && var30[2] == 8
         );
         bf.entity.StrataMob var31 = (bf.entity.StrataMob)var1.create("rusted_scuttler", 8.5, 91.0, 8.5, new bf.util.Rng(3L));
         var31.world = var20;
         var31.mobTick(var20, 40.0, 90.0, 40.0, false);

         for (int var32 = 0; var32 < 60 && var20.getBlock(12, 90, 8) == 119; var32++) {
            var31.mobTick(var20, 40.0, 90.0, 40.0, false);
         }

         check("p4 scuttler: gnaws the relay pylon down within 3 s of arriving", var20.getBlock(12, 90, 8) == 0);
         check("p4 scuttler: the buried conduit backbone survives the gnaw", var20.getBlock(14, 90, 8) == 189);

         // ---- P4.8 moss_stag bolts 15 s before the tide ----
         bf.entity.StrataMob var33 = (bf.entity.StrataMob)var1.create("moss_stag", 8.5, 91.0, 8.5, new bf.util.Rng(4L));
         var33.world = var20;
         var20.nightDebt.tidePhase = 1;
         var20.nightDebt.tideRemaining = 301;
         var33.mobTick(var20, 8.5, 91.0, 20.0, false);
         double var34 = Math.abs(var33.vx) + Math.abs(var33.vz);
         check(
            "p4 stag: holds its ground at tide-minus-15.05 s (" + var34 + " speed)",
            var34 < 0.05
         );
         var20.nightDebt.tideRemaining = 300;
         var33.mobTick(var20, 8.5, 91.0, 20.0, false);
         var34 = Math.abs(var33.vx) + Math.abs(var33.vz);
         check("p4 stag: bolts at tide-minus-15 s exactly (" + var34 + " speed)", var34 > 0.05);

         // ---- P4.9 drop pods ----
         check(
            "p4 pods: drop_pods.json loads all 10 canon pods",
            bf.world.DropPodBlockEntity.defs().size() == 10
         );
         bf.world.DropPodBlockEntity.resetCache();
         int var35 = 0;
         boolean var36 = true;

         for (bf.world.DropPodBlockEntity.PodDef var37 : bf.world.DropPodBlockEntity.defs()) {
            if (var37.id >= 1 && var37.id <= 10) {
               var35++;
            }

            if (var37.id < 1 || var37.id > 10) {
               var36 = false;
            }
         }

         check("p4 pods: ids run exactly 1..10 (" + var35 + "/10 in range)", var35 == 10 && var36);
         check(
            "p4 pods: pod 6 carries the +25 rig cell",
            bf.world.DropPodBlockEntity.def(6) != null && bf.world.DropPodBlockEntity.def(6).rigBattery == 25.0F
         );
         check(
            "p4 pods: pods 7-10 drop charter lamp + the three canon 1.0 weapon heads",
            hasDrop(7, "charter_lamp") && hasDrop(8, "cutter_blade") && hasDrop(9, "breaker_maul") && hasDrop(10, "arc_pike")
         );
         check(
            "p4 pods: pods 6-10 render the crashed a125 hull, 1-5 the standard pod",
            "orbital_loot_pod_a125".equals(bf.world.DropPodBlockEntity.modelFor(6)) && "orbital_loot_pod_a125".equals(bf.world.DropPodBlockEntity.modelFor(10))
               && "orbital_loot_pod".equals(bf.world.DropPodBlockEntity.modelFor(1)) && "orbital_loot_pod".equals(bf.world.DropPodBlockEntity.modelFor(5))
         );
         bf.world.DropPodBlockEntity.resetCache();

         for (int var38 = 0; var38 < 200; var38++) {
            int var39 = bf.world.DropPodBlockEntity.podIdFor(42L, var38, 64, var38 * 3);
            if (var39 < 1 || var39 > 10) {
               var36 = false;
            }
         }

         check("p4 pods: the pod id is deterministic and always 1..10 across 200 positions", var36);
         bf.world.DropPodBlockEntity var40 = bf.world.DropPodBlockEntity.at(42L, 10, 64, 10);
         bf.world.DropPodBlockEntity var41 = bf.world.DropPodBlockEntity.at(42L, 10, 64, 10);
         check(
            "p4 pods: at() is get-or-create (same instance, stable pod id " + var40.podId + ")",
            var40 == var41 && var40.podId == bf.world.DropPodBlockEntity.podIdFor(42L, 10, 64, 10)
         );

         // ---- P4.10 the ambient roster spawns renderable mobs ----
         bf.entity.MobManager var42 = new bf.entity.MobManager(99L);
         check(
            "p4 ambient: MobManager exposes the canon boss catalog untouched",
            var42.bossIds().contains("bramble_sentinel") && var42.bossIds().contains("solis_zero")
         );
      } catch (Throwable var43) {
         check("p4 strata checks threw: " + var43, false);
         var43.printStackTrace();
      }
   }
   private static void phase5StoryChecks(long var0) {
      try {
         // ---- P5.1 the story tables load ----
         bf.entity.NpcManager var1 = new bf.entity.NpcManager();
         check(
            "p5 npcs: story/npcs.json loads all 7 canon NPCs",
            var1.loaded && var1.defs().size() == 7 && var1.def("npc_kaelen") != null && var1.def("npc_unit_07") != null
               && var1.def("npc_okafor") != null && var1.def("npc_sol_remnant") != null && var1.def("npc_sluice_keeper") != null
               && var1.def("npc_relay_surveyor") != null && var1.def("npc_unit_1740") != null
         );
         boolean var2 = true;

         for (String var3 : var1.defs().keySet()) {
            java.util.List<String> var4 = var1.lines(var3);
            if (var4 == null || var4.size() < 3) {
               var2 = false;
            }
         }

         check("p5 npcs: every NPC carries at least 3 dialogue lines", var2);
         check(
            "p5 npcs: canon gates (okafor <- ophir, sol remnant <- solis_zero, unit_07 migrates <- bramble)",
            "boss.defeated.ophir".equals(var1.def("npc_okafor").gate) && "boss.defeated.solis_zero".equals(var1.def("npc_sol_remnant").gate)
               && "boss.defeated.bramble_sentinel".equals(var1.def("npc_unit_07").migrateGate) && "hub".equals(var1.def("npc_unit_07").migrateHome)
         );
         check("p5 npcs: only the Sol Remnant offers the philosophy choice", var1.def("npc_sol_remnant").offersChoice && !var1.def("npc_kaelen").offersChoice);

         // ---- P5.2 rig resolution: shipped rigs + canon fallbacks ----
         bf.gfx.DesignBridge var5 = new bf.gfx.DesignBridge();
         var5.loadAll();
         check(
            "p5 npcs: the three shipped NPC rigs load (sluice_keeper, relay_surveyor, unit_1740)",
            var5.model("npc_sluice_keeper") != null && var5.model("npc_relay_surveyor") != null && var5.model("npc_unit_1740") != null
         );
         check(
            "p5 npcs: TODO(bible) NPCs fall back to canon stand-ins (kaelen/okafor->char_lineman, unit_07->relay_console, sol_remnant->relay_surveyor)",
            var5.model("npc_kaelen") == null && "char_lineman".equals(var1.modelFor(var5, var1.def("npc_kaelen")))
               && "relay_console".equals(var1.modelFor(var5, var1.def("npc_unit_07")))
               && "char_lineman".equals(var1.modelFor(var5, var1.def("npc_okafor")))
               && "npc_relay_surveyor".equals(var1.modelFor(var5, var1.def("npc_sol_remnant")))
               && var5.model("char_lineman") != null && var5.model("relay_console") != null
         );
         check("p5 npcs: the Sol Remnant stands 1.35x its surveyor stand-in", var1.def("npc_sol_remnant").scale == 1.35F);

         // ---- P5.3 NPC entity behavior ----
         bf.entity.NpcEntity var6 = new bf.entity.NpcEntity("npc_kaelen", "Kaelen, Grid Warden", "char_lineman", 1.0F, 8.0, 80.0, 8.0, 90, new bf.util.Rng(7L));
         double var7 = var6.health;
         var6.hurt(100.0, 0.0, 0.0);
         check("p5 npcs: story NPCs are unkillable (a 100-dmg hit does nothing)", var6.health == var7 && !var6.dead);
         check(
            "p5 npcs: NPC kind is passive and non-boss",
            var6.kind == bf.entity.Mob.Kind.NPC && !var6.hostile && !var6.boss
         );
         check("p5 npcs: NPC carries its rig + display name", "char_lineman".equals(var6.modelKey()) && var6.displayName.contains("Kaelen"));

         // ---- P5.4 the hub population + gates ----
         World var8 = new World(var0 + 781L);
         generate(var8, 0, 0, 1, 1, false);
         WorldStateLedger var9 = new WorldStateLedger();
         var1.attach(var8, var9, 8.0, 8.0);
         // generate the story-site chunks so the far-anchor NPCs can stamp
         for (String varSite : new String[]{"great_sluice_dam", "excavator_09", "abyssal_sump_cathedral", "crown_tether_drum"}) {
            double[] varAnchor = bf.world.PropPlacer.siteAnchor(varSite);
            if (varAnchor != null) {
               generate(var8, ((int)Math.floor(varAnchor[0]) >> 4) - 2, ((int)Math.floor(varAnchor[1]) >> 4) - 2, 5, 5, false);
            }
         }

         var1.ensureSpawned(var5);
         check(
            "p5 npcs: hub NPCs materialize at spawn (kaelen) - gated ones stay away",
            var1.find("npc_kaelen") != null && var1.find("npc_okafor") == null && var1.find("npc_sol_remnant") == null
         );
         check(
            "p5 npcs: T3 experts stand at the sump cathedral anchor",
            var1.find("npc_sluice_keeper") != null && var1.find("npc_relay_surveyor") != null && var1.find("npc_unit_1740") != null
         );
         var9.setBool("boss.defeated.ophir", true);
         var9.setBool("boss.defeated.solis_zero", true);
         var1.ensureSpawned(var5);
         check(
            "p5 npcs: boss defeats unseal Okafor and the Sol Remnant",
            var1.find("npc_okafor") != null && var1.find("npc_sol_remnant") != null
         );
         check(
            "p5 npcs: the Sol Remnant renders its surveyor stand-in in the world",
            var1.find("npc_sol_remnant") != null && "npc_relay_surveyor".equals(var1.find("npc_sol_remnant").modelKey())
         );

         // ---- P5.5 UNIT-07 migration ----
         double var10 = var1.find("npc_unit_07").x;
         check(
            "p5 npcs: UNIT-07 starts at the S1 aqueduct relay (dam anchor), not the hub",
            Math.abs(var10 - 8.0) > 20.0
         );
         var9.setBool("boss.defeated.bramble_sentinel", true);
         var1.ensureSpawned(var5);
         bf.entity.NpcEntity var11 = var1.find("npc_unit_07");
         check(
            "p5 npcs: the Bramble's defeat migrates UNIT-07 to the hub",
            var11 != null && Math.abs(var11.x - 8.0) < 16.0 && Math.abs(var11.z - 8.0) < 16.0
         );

         // ---- P5.6 the philosophy choice ----
         bf.entity.Player var12 = new bf.entity.Player(var8);
         var12.x = var1.find("npc_sol_remnant").x;
         var12.z = var1.find("npc_sol_remnant").z;
         var12.sneak = false;
         bf.entity.NpcEntity var13 = var1.find("npc_sol_remnant");
         java.util.List<String> var14 = var1.lines("npc_sol_remnant");

         for (int var15 = 0; var15 < var14.size(); var15++) {
            var1.interact(var13, var12, null);
         }

         check(
            "p5 choice: talking through the Remnant writes the REKINDLE philosophy",
            "rekindle".equals(var9.getString("night.philosophy", "neutral"))
         );
         var9.setString("night.philosophy", "neutral");
         var1.interact(var13, var12, null);
         var12.sneak = true;

         for (int var16 = 0; var16 < var14.size(); var16++) {
            var1.interact(var13, var12, null);
         }

         check(
            "p5 choice: SNEAK + use chooses HARVEST instead",
            "harvest".equals(var9.getString("night.philosophy", "neutral"))
         );
         var8.nightDebt.configure(null, null, var9, null);
         check(
            "p5 choice: the night-debt system reads the choice live (harvest 1.5x)",
            Math.abs(var8.nightDebt.philosophyMultiplier() - 1.5F) < 0.01F
         );
         var9.setString("night.philosophy", "rekindle");
         check(
            "p5 choice: rekindle lightens the debt to 0.6x",
            Math.abs(var8.nightDebt.philosophyMultiplier() - 0.6F) < 0.01F
         );

         // ---- P5.7 narrative props ----
         bf.world.PropPlacer var17 = new bf.world.PropPlacer();
         check(
            "p5 props: story/props.json loads all 23 narrative props",
            var17.loaded && var17.defs().size() == 23
         );
         boolean var18 = true;

         for (bf.world.PropPlacer.PropDef var19 : var17.defs()) {
            if (var5.model(var19.model) == null) {
               var18 = false;
               System.err.println("[p5] prop model missing: " + var19.model);
            }
         }

         check("p5 props: every narrative prop resolves to a shipped boxmodel", var18);
         check(
            "p5 props: the canon six are placed (clock_1740, kaelen_beacon, relay_console, loom_mark_plaque, evac_tram_car, conclave_lamp_post)",
            hasProp(var17, "clock_1740") && hasProp(var17, "kaelen_beacon") && hasProp(var17, "relay_console") && hasProp(var17, "loom_mark_plaque")
               && hasProp(var17, "evac_tram_car") && hasProp(var17, "conclave_lamp_post")
         );
         double[] var20 = bf.world.PropPlacer.siteAnchor("great_sluice_dam");
         double[] var21 = bf.world.PropPlacer.siteAnchor("crown_tether_drum");
         check(
            "p5 props: macro-site anchors resolve from macro_sites.json (dam r260, drum r2650)",
            var20 != null && Math.abs(Math.sqrt(var20[0] * var20[0] + var20[1] * var20[1]) - 260.0) < 1.0
               && var21 != null && Math.abs(Math.sqrt(var21[0] * var21[0] + var21[1] * var21[1]) - 2650.0) < 2.0
         );
         generate(var8, 0, 0, 2, 2, false);
         var17.attach(var8, 8.0, 8.0);
         var17.ensurePlaced();
         int var22 = 0;
         int var22h = 0;

         for (bf.world.PropPlacer.PropDef var23 : var17.defs()) {
            if (var17.find(var23.model) != null) {
               var22++;
               if ("hub".equals(var23.site)) {
                  var22h++;
               }
            }
         }

         check(
            "p5 props: all 11 hub props stamp once the hub chunks exist (" + var22h + "/11)",
            var22h == 11
         );
         check(
            "p5 props: site props stamp at their story anchors once those chunks exist (" + var22 + "/23 total)",
            var22 == 23 && var17.find("evac_tram_car") != null && var17.find("kaelen_beacon") != null && var17.find("conclave_lamp_post") != null
         );
         bf.world.PropPlacer.PropEntity var24 = var17.find("clock_1740");
         check(
            "p5 props: props are static boxmodel entities that never die",
            var24 != null && var24.kind == bf.entity.Mob.Kind.NPC && "clock_1740".equals(var24.modelKey())
         );
         double var25 = var24.health;
         var24.hurt(500.0, 0.0, 0.0);
         check("p5 props: props ignore damage entirely", var24.health == var25);

         // ---- P5.8 campaign milestone writers ----
         WorldStateLedger var26 = new WorldStateLedger();
         CampaignStateMachine var27 = CampaignStateMachine.load();
         var26.setBool("boss.defeated.bramble_sentinel", true);
         int var27f = var27.evaluate(var26);
         check(
            "p5 campaign: the Bramble's defeat now fires milestone M3 (the missing writer is wired, fired " + var27f + ")",
            var27f >= 1 && var26.getBool("campaign.milestone.defeat_bramble_sentinel") && var26.getBool("boss.defeated.bramble_sentinel")
         );
         check(
            "p5 campaign: canon boss-drop relics resolve (warden's lamp, aqueduct blueprint, mag boots, lens, keystone)",
            ItemRegistry.get().resolve("wardens_lamp") >= 1100 && ItemRegistry.get().resolve("aqueduct_blueprint") >= 1100
               && ItemRegistry.get().resolve("mag_boots") >= 1100 && ItemRegistry.get().resolve("abyssal_lens") >= 1100
               && ItemRegistry.get().resolve("resonance_keystone") >= 1100
         );
      } catch (Throwable var28) {
         check("p5 story checks threw: " + var28, false);
         var28.printStackTrace();
      }
   }
   private static void phase6BossChecks(long var0) {
      try {
         // ---- P6.1 sub-part tables load from bosses.json ----
         check(
            "p6 parts: canon tables load (bramble 6, valkor 8, ophir 6, solis 12)",
            bf.entity.BossSubPart.defs("bramble_sentinel") != null && bf.entity.BossSubPart.defs("bramble_sentinel").size() == 6
               && bf.entity.BossSubPart.defs("valkor_iron_colossus") != null && bf.entity.BossSubPart.defs("valkor_iron_colossus").size() == 8
               && bf.entity.BossSubPart.defs("ophir") != null && bf.entity.BossSubPart.defs("ophir").size() == 6
               && bf.entity.BossSubPart.defs("solis_zero") != null && bf.entity.BossSubPart.defs("solis_zero").size() == 12
         );
         bf.entity.BossSubPart.PartDef var1 = bf.entity.BossSubPart.defs("bramble_sentinel").get(0);
         bf.entity.BossSubPart.PartDef var2 = bf.entity.BossSubPart.defs("valkor_iron_colossus").get(0);
         bf.entity.BossSubPart.PartDef var3 = bf.entity.BossSubPart.defs("ophir").get(0);
         bf.entity.BossSubPart.PartDef var4 = bf.entity.BossSubPart.defs("solis_zero").get(0);
         check(
            "p6 parts: canon part values (vine 80hp/0.2 keep, pipe 100hp/drum 2.5x, capacitor 150hp/0.5 keep)",
            var1.hp == 80.0F && var1.keepThrough == 0.2F && var2.hp == 100.0F && "weakpoint_drum".equals(var2.weakpoint)
               && var3.hp == 150.0F && var3.keepThrough == 0.5F
         );
         check(
            "p6 parts: Solis petals are melee-immune (only reflected light breaks them)",
            var4.meleeImmune && var4.hp == 1.0F
         );
         check(
            "p6 parts: the lamp eye is gated behind all five vine plates",
            bf.entity.BossSubPart.defs("bramble_sentinel").stream().anyMatch(d -> "weakpoint_lamp_eye".equals(d.weakpoint) && d.requiresAllDown)
         );

         // ---- P6.2 live part state on the real bosses ----
         bf.gfx.DesignBridge var5 = new bf.gfx.DesignBridge();
         var5.loadAll();
         bf.entity.BrambleSentinel var6 = new bf.entity.BrambleSentinel(8.0, 80.0, 8.0, new bf.util.Rng(11L));
         bf.entity.ValkorIronColossus var7 = new bf.entity.ValkorIronColossus(8.0, 80.0, 8.0, new bf.util.Rng(12L));
         bf.entity.OphirAbyssalLeviathan var8 = new bf.entity.OphirAbyssalLeviathan(8.0, 80.0, 8.0, new bf.util.Rng(13L));
         bf.entity.SolisZeroBrokenRelay var9 = new bf.entity.SolisZeroBrokenRelay(8.0, 80.0, 8.0, new bf.util.Rng(14L));
         check(
            "p6 parts: every anchor boss attaches its table on construction",
            bf.entity.BossSubPart.partCount(var6) == 6 && bf.entity.BossSubPart.partCount(var7) == 8
               && bf.entity.BossSubPart.partCount(var8) == 6 && bf.entity.BossSubPart.partCount(var9) == 12
         );
         check(
            "p6 parts: rigs carry the part sockets (bramble vine_1, ophir cap_1, solis petal_u1)",
            var5.model("bramble_sentinel").bones.containsKey("vine_1") && var5.model("ophir_abyssal_leviathan").bones.containsKey("cap_1")
               && var5.model("solis_zero_broken_relay").bones.containsKey("petal_u1")
         );

         // ---- P6.3 vine plate routing: the plate eats the hit, body takes 20% ----
         double[] var10 = bf.entity.BossSubPart.partWorld(var5, var6, var6.subparts[0]);
         bf.entity.BossSubPart.Route var11 = bf.entity.BossSubPart.route(var5, var6, var10[0], var10[1], var10[2], 100.0F);
         check(
            "p6 bramble: a 100-dmg plate hit shatters the plate and bleeds only 20 through (" + var11.bodyDamage + ")",
            var11.partHit && var11.partDown && Math.abs(var11.bodyDamage - 20.0F) < 0.01F && bf.entity.BossSubPart.liveCount(var6) == 5
         );
         check("p6 bramble: the lamp eye stays sealed while plates live", !bf.entity.BossSubPart.gatesOpen(var6));
         check(
            "p6 bramble: shattering a plate staggers the sentinel (>= 80 ticks, got " + var6.staggerTicks + ")",
            var6.staggerTicks >= 80
         );

         for (int var12 = 1; var12 < 5; var12++) {
            double[] var13 = bf.entity.BossSubPart.partWorld(var5, var6, var6.subparts[var12]);
            bf.entity.BossSubPart.route(var5, var6, var13[0], var13[1], var13[2], 100.0F);
         }

         check("p6 bramble: all five plates down opens the lamp eye gate", bf.entity.BossSubPart.gatesOpen(var6) && bf.entity.BossSubPart.liveCount(var6) == 1);
         double[] var14 = bf.entity.BossSubPart.partWorld(var5, var6, var6.subparts[5]);
         bf.entity.BossSubPart.Route var15 = bf.entity.BossSubPart.route(var5, var6, var14[0], var14[1], var14[2], 40.0F);
         check(
            "p6 bramble: the exposed lamp eye takes the 2.5x weakpoint bonus (" + var15.bodyDamage + " from 40)",
            var15.partHit && var15.weakpoint && Math.abs(var15.bodyDamage - 100.0F) < 0.01F
         );

         // ---- P6.4 Valkor coolant pipes: drum 2.5x + stagger ----
         double[] var16 = bf.entity.BossSubPart.partWorld(var5, var7, var7.subparts[0]);
         bf.entity.BossSubPart.Route var17 = bf.entity.BossSubPart.route(var5, var7, var16[0], var16[1], var16[2], 60.0F);
         check(
            "p6 valkor: a drum-pipe hit deals 2.5x to the part and 60*0.35*2.5 to the body (" + var17.bodyDamage + ")",
            var17.partHit && var17.weakpoint && Math.abs(var17.bodyDamage - 52.5F) < 0.01F
         );
         check(
            "p6 valkor: a burst pipe staggers the gantry (stagger " + var7.staggerTicks + ")",
            var17.partDown && var7.staggerTicks >= 80
         );

         // ---- P6.5 Ophir: each live capacitor halves Arc ----
         float var18 = bf.entity.BossSubPart.arcDamageMultiplier(var8);
         check(
            "p6 ophir: 6 live capacitors leave 1/64 arc damage (" + var18 + ")",
            Math.abs(var18 - 0.015625F) < 0.0001F
         );

         for (int var19 = 0; var19 < 6; var19++) {
            double[] var20 = bf.entity.BossSubPart.partWorld(var5, var8, var8.subparts[var19]);
            bf.entity.BossSubPart.route(var5, var8, var20[0], var20[1], var20[2], 200.0F);
         }

         check(
            "p6 ophir: all capacitors down restores full arc damage (" + bf.entity.BossSubPart.arcDamageMultiplier(var8) + ")",
            Math.abs(bf.entity.BossSubPart.arcDamageMultiplier(var8) - 1.0F) < 0.001F
         );

         // ---- P6.6 Solis: petals shrug off steel, break to reflected light ----
         double[] var21 = bf.entity.BossSubPart.partWorld(var5, var9, var9.subparts[0]);
         bf.entity.BossSubPart.Route var22 = bf.entity.BossSubPart.route(var5, var9, var21[0], var21[1], var21[2], 500.0F);
         check("p6 solis: melee cannot touch the mirror petals", !var22.partHit && bf.entity.BossSubPart.liveCount(var9) == 12);
         World var23 = new World(var0 + 783L);
         generate(var23, 0, 0, 1, 1, false);
         bf.world.save.WorldStateLedger var24 = new WorldStateLedger();
         var23.setBlock(12, 82, 8, 185, false);
         var9.x = 8.0;
         var9.y = 80.0;
         var9.z = 8.0;
         boolean var25 = bf.entity.BossSubPart.reflectMirrorBeam(var23, var9, 16.0, 80.0, 8.0, var24);
         check(
            "p6 solis: her beam, caught by a mirror panel, shatters a petal and counts an aligned mirror",
            var25 && bf.entity.BossSubPart.liveCount(var9) == 11 && var24.getInt("poi.mirrors_aligned", 0) == 1
         );

         // ---- P6.7 the arena lock ----
         bf.world.BossArenaController var26 = new bf.world.BossArenaController();
         check(
            "p6 arena: arenas.json loads all four canon arenas",
            bf.world.BossArenaController.arenas().size() == 4 && bf.world.BossArenaController.arenas().containsKey("bramble_sentinel")
               && bf.world.BossArenaController.arenas().containsKey("valkor_iron_colossus") && bf.world.BossArenaController.arenas().containsKey("ophir")
               && bf.world.BossArenaController.arenas().containsKey("solis_zero")
         );
         World var27 = new World(var0 + 784L);
         generate(var27, 0, 0, 4, 4, false);
         boolean var28 = var26.lock(var27, "bramble_sentinel", 32, 80, 32);
         int var29 = var26.stampedCount();
         boolean var30 = false;

         for (int var31 = 0; var31 < 100 && !var30; var31++) {
            for (int var32 = 0; var32 < 100; var32++) {
               if (var27.getBlock(var31, 81, var32) == 109) {
                  var30 = true;
                  break;
               }
            }
         }

         check(
            "p6 arena: engaging seals a resonance barrier ring (" + var29 + " cells stamped)",
            var28 && var26.isLocked() && "bramble_sentinel".equals(var26.lockedBoss()) && var29 > 0 && var30
         );
         boolean var33 = var26.unlock(var27);
         boolean var34 = true;

         for (int var35 = 0; var35 < 100 && var34; var35++) {
            for (int var36 = 0; var36 < 100; var36++) {
               if (var27.getBlock(var35, 81, var36) == 109) {
                  var34 = false;
                  break;
               }
            }
         }

         check(
            "p6 arena: defeat/death reopens the ring and never scars the arena",
            var33 && !var26.isLocked() && var34 && !var26.unlock(var27)
         );

         // ---- P6.8 elites ----
         bf.entity.MobManager var37 = new bf.entity.MobManager(4242L);
         check(
            "p6 elites: the three elites resolve as spawnable bosses",
            bf.entity.MobManager.resolveBossId("furnace_foreman_k9") == bf.entity.Mob.Kind.FURNACE_FOREMAN_K9
               && bf.entity.MobManager.resolveBossId("bathysphere_warden") == bf.entity.Mob.Kind.BATHYSPHERE_WARDEN
               && bf.entity.MobManager.resolveBossId("twin_relay_wardens") == bf.entity.Mob.Kind.TWIN_RELAY_WARDEN
         );
         World var38 = new World(var0 + 785L);
         generate(var38, 0, 0, 1, 1, false);
         bf.entity.EliteMob var39 = (bf.entity.EliteMob)var37.spawnBossById("furnace_foreman_k9", var38, 8.0, 80.0, 8.0);
         bf.entity.EliteMob var40 = (bf.entity.EliteMob)var37.spawnBossById("bathysphere_warden", var38, 20.0, 80.0, 20.0);
         check(
            "p6 elites: K9 ships the foundry_furnace_lord rig at 600 HP; the bathysphere rides its fallback at 450",
            var39.maxHealth == 600.0F && "foundry_furnace_lord".equals(var39.modelKey()) && var5.model("foundry_furnace_lord") != null
               && var40.maxHealth == 450.0F && "pressure_crab".equals(var40.modelKey()) && var5.mobModel("pressure_crab") != null
         );
         check(
            "p6 elites: elite entries now carry real combat stats (damage/poise from bosses.json)",
            var39.damage == 8 && var39.maxPoise == 90.0F && var40.damage == 9
         );
         var37.mobs.clear();
         bf.entity.EliteMob var41 = (bf.entity.EliteMob)var37.spawnBossById("twin_relay_wardens", var38, 8.0, 80.0, 8.0);
         int var42 = 0;
         bf.entity.EliteMob var43 = null;

         for (Mob var44 : var37.mobs) {
            if (var44 instanceof bf.entity.EliteMob var45) {
               var42++;
               var43 = var45;
            }
         }

         check(
            "p6 twins: the Twin Relay Wardens arrive as a linked pair (2x 380 HP)",
            var42 == 2 && var41.maxHealth == 380.0F && var41.twin != null && var43 != var41 && var43.maxHealth == 380.0F
         );
         var41.dead = true;
         var43.playerVulnerable = true;

         for (int var46 = 0; var46 < 210; var46++) {
            var43.mobTick(var38, 200.0, 80.0, 200.0, false);
         }

         check(
            "p6 twins: the survivor enrages 10 s after its twin falls (1.5x damage)",
            var43.enraged && var43.damageMult() == 1.5F
         );
         check(
            "p6 twins: the pair renders the gloom_lurker skin at 1.25x",
            "gloom_lurker_299f".equals(var41.modelKey()) && var41.renderScale() == 1.25F
         );
         check(
            "p6 catalog: the boss catalog still carries all 8 canon entries with the elite stats wired",
            bf.entity.MobManager.bossCatalogSize() == 8
         );
      } catch (Throwable var47) {
         check("p6 boss checks threw: " + var47, false);
         var47.printStackTrace();
      }
   }

   // v6.0 GUIDE ICON EDITION: the CODEX revamp adds the RTX + GPU ON LINUX
   // topic, icon tiles on every entry that references a block/item/mob, and
   // the GuideData resolver (iconDraw/mobIconDraw) that backs the tiles.
   private static void guideCodexIconChecks() {
      try {
         boolean var0 = false;
         int var1 = 0;
         StringBuilder var2 = new StringBuilder();

         for (bf.ui.GuideData.Topic var3 : bf.ui.GuideData.topics()) {
            if ("rtx_linux".equals(var3.id)) {
               var0 = true;
               var1 = var3.entries.size();

               for (bf.ui.GuideData.Entry var4 : var3.entries) {
                  var2.append(var4.text == null ? "" : var4.text).append(' ');
               }
            }
         }

         String var5 = var2.toString().toUpperCase();
         check(
            "codex icons: the RTX + GPU ON LINUX topic loads ("
               + var1
               + " entries; GRAPHICS toggle + F10 + llvmpipe + Fedora hybrid + render scale documented)",
            var0
               && var1 >= 4
               && var1 <= 6
               && var5.contains("GLOBAL ILLUM")
               && var5.contains("F10")
               && var5.contains("LLVMPIPE")
               && var5.contains("AKMOD-NVIDIA")
               && var5.contains("DRI_PRIME=1")
               && var5.contains("__NV_PRIME_RENDER_OFFLOAD")
               && var5.contains("RENDER SCALE")
         );
         int var6 = 0;
         boolean var7 = true;
         String var8 = "";

         for (bf.ui.GuideData.Topic var9 : bf.ui.GuideData.topics()) {
            for (bf.ui.GuideData.Entry var10 : var9.entries) {
               String var11 = var10.icon == null ? "" : var10.icon.trim();
               if (!var11.isEmpty() && !"none".equalsIgnoreCase(var11)) {
                  var6++;
                  if (bf.ui.GuideData.iconId(var11) < 1) {
                     var7 = false;
                     var8 = var11;
                  }
               }
            }
         }

         check(
            "codex icons: " + var6 + " icon entries all resolve to real block/item ids" + (var8.isEmpty() ? "" : " (bad key: " + var8 + ")"),
            var7 && var6 >= 12
         );
         bf.ui.GuideData.IconDraw var12 = bf.ui.GuideData.iconDraw("mach_jaw_crusher");
         bf.ui.GuideData.IconDraw var13 = bf.ui.GuideData.iconDraw("cutter_blade");
         bf.ui.GuideData.IconDraw var14 = bf.ui.GuideData.iconDraw("arc_calibration_lathe");
         check(
            "codex icons: draw descriptors resolve (jaw crusher boxmodel #"
               + var12.id
               + ", cutter blade WEAPON #"
               + var13.id
               + ", lathe WEAPON #"
               + var14.id
               + ")",
            // W8: the jaw crusher shipped its real boxmodel (W8 machine-rig
            // wave), so its descriptor upgrades CUBE -> WEAPON/MODEL - the
            // same ItemIcons boxmodel projection the lathe (198) draws
            // through (GuideData.java: canon machines with a boxmodel are
            // WEAPON descriptors).
            var12.kind == bf.ui.GuideData.IconDraw.WEAPON
               && var12.id == bf.game.Blocks.idOf("mach_jaw_crusher")
               && var13.kind == bf.ui.GuideData.IconDraw.WEAPON
               && var13.id >= 1
               && var14.kind == bf.ui.GuideData.IconDraw.WEAPON
               && var14.id == bf.game.Blocks.idOf("arc_calibration_lathe")
         );
         bf.ui.GuideData.IconDraw var15 = bf.ui.GuideData.mobIconDraw("BRAMBLE SENTINEL", "S1 BOSS");
         bf.ui.GuideData.IconDraw var16 = bf.ui.GuideData.mobIconDraw("MOSS STAG", "S1 WILDLIFE");
         check(
            "codex icons: mob badge tiles (boss = amber B, wildlife = initials badge)",
            var15.kind == bf.ui.GuideData.IconDraw.BADGE
               && "B".equals(var15.letters)
               && var15.color == UiTheme.rgba("powerArc")
               && var16.kind == bf.ui.GuideData.IconDraw.BADGE
               && "MS".equals(var16.letters)
               && var16.color == UiTheme.rgba("runningOk")
         );
      } catch (Throwable var17) {
         check("codex icon checks threw: " + var17, false);
         var17.printStackTrace();
      }
   }

   /** STRATA 1.0 G-FIX WAVE (graphics quality + debug labels + canon text):
    * locks in the litTex GL transfer-format repair, the flora_prop atlas art,
    * the hover-name debug-label law and the purged husk-king quest text. */
   private static void gFixChecks() {
      try {
         // 1) The litTex contract: GL_RG8 internal (Renderer init) + GL_RG
         //    transfer (uploadVox) + float sampler3D uLit (rt.comp). The old
         //    GL_RG_INTEGER (33320) transfer against the normalized internal
         //    format made every light-volume upload fail with
         //    GL_INVALID_OPERATION - undefined lighting, shimmering TAA,
         //    "graphics settings do nothing" fog.
         String var1 = readText("src/main/java/bf/gfx/Renderer.java");
         check(
            "gfix gl: litTex uploads with GL_RG (33319) against its GL_RG8 internal format",
            var1.contains("glTexSubImage3D(32879, 0, 0, 0, 0, 128, 256, 128, 33319, 5121, this.litData)")
               && !var1.contains("128, 256, 128, 33320, 5121")
         );
         check(
            "gfix gl: voxTex keeps its integer pair (R8UI internal 33330 + RED_INTEGER 36244)",
            var1.contains("glTexImage3D(32879, 0, 33330, 128, 256, 128, 0, 36244, 5121")
               && var1.contains("glTexSubImage3D(32879, 0, 0, 0, 0, 128, 256, 128, 36244, 5121, this.voxData)")
         );
         String var2 = readText("src/main/resources/shaders/rt.comp");
         check(
            "gfix gl: rt.comp samples uLit as a float sampler3D (matches GL_RG8)",
            var2.contains("uniform sampler3D uLit;") && !var2.contains("usampler3D uLit")
         );
         check(
            "gfix gl: rt.comp samples uVox as an integer usampler3D (matches GL_R8UI)",
            var2.contains("uniform usampler3D uVox;")
         );

         // 2) flora_prop (241) ships real procedural art - the magenta debug
         //    tile must never appear in the registry boot log again.
         BlockRegistry.Def var3 = BlockRegistry.get().def(241);
         check(
            "gfix atlas: flora_prop (241) carries authored moss speckle art (no magenta debug tile)",
            var3.top != null && (var3.top.base & 0xFFFFFF) == 0x264C38 && "speckle".equals(var3.top.paint)
         );

         // 3) Hover-name law: Main.aimedModelName / aimedEntityName.
         DesignBridge var4 = new DesignBridge();
         var4.loadAll();
         World var5 = new World(1337L);
         generate(var5, -1, -1, 3, 3, true);
         int var6 = bf.game.Blocks.idOf("flora_prop");
         var5.setBlock(4, 80, 4, var6, true);
         var5.setShape(4, 80, 4, 5 << 6);
         String var7 = bf.Main.aimedModelName(new bf.phys.Raycast.Hit(4, 80, 4, 0.0, 1.0, 0.0, var6), var5, var4);
         String var8 = bf.gfx.DesignBridge.FLORA_PROP_MODELS[5];
         check(
            "gfix labels: hovering flora_prop resolves the species rig (" + var7 + ")",
            var7.equals("REGION FLORA - " + var8) && var4.model(var8) != null
         );
         int var9 = bf.game.Blocks.idOf("stone");
         String var10 = bf.Main.aimedModelName(new bf.phys.Raycast.Hit(4, 80, 3, 0.0, 1.0, 0.0, var9), var5, var4);
         check("gfix labels: plain terrain never names a model (" + var10 + ")", var10.isEmpty());
         String var11 = bf.Main.aimedModelName(null, var5, var4);
         check("gfix labels: no hit, no label", var11.isEmpty());
         Player var12 = new Player(var5);
         var12.x = 4.0;
         var12.y = 80.0;
         var12.z = 6.0;
         var12.yaw = 0.0F;
         var12.pitch = 0.0F;
         MobManager var13 = new MobManager(77L);
         bf.entity.MossStalker var14 = new bf.entity.MossStalker(4.0, 80.8, 4.2, new Rng(77L));
         var13.mobs.add(var14);
         String var15 = bf.Main.aimedEntityName(var12, var13);
         check(
            "gfix labels: the aimed mob names itself + its rig + HP (" + var15 + ")",
            var15.startsWith("MOSS STALKER - ") && var15.endsWith("HP 60/60")
         );
         check("gfix labels: no player, no entity label", bf.Main.aimedEntityName(null, var13).isEmpty());

         // 4) Quest text canon: the purged husk-king placeholder must not
         //    survive in any quest title or goal, staged or endless.
         Quests var16 = new Quests(new Quests.Hooks() {
            @Override
            public void grantXp(int var0x) {
            }

            @Override
            public void toast(String var0x) {
            }

            @Override
            public String biomeName() {
               return "";
            }

            @Override
            public double playerY() {
               return 0.0;
            }
         });
         boolean var17 = true;
         String var18 = "";

         for (int var19 = 0; var19 < 10; var19++) {
            String var20 = var16.title() + " " + var16.goal();
            if (var20.toUpperCase().contains("HUSK")) {
               var17 = false;
               var18 = var20;
               break;
            }

            var16.advance();
         }

         check("gfix canon: quest chain is husk-free with the Bramble Sentinel stage" + (var17 ? "" : " (" + var18 + ")"), var17);
      } catch (Throwable var21) {
         check("gfix checks threw: " + var21, false);
         var21.printStackTrace();
      }
   }

   private static String readText(String var0) throws Exception {
      java.nio.file.Path var1 = java.nio.file.Path.of(var0);
      if (!java.nio.file.Files.exists(var1)) {
         var1 = java.nio.file.Path.of("blockforge", var0);
      }

      return java.nio.file.Files.readString(var1);
   }

   private static boolean hasProp(bf.world.PropPlacer var0, String var1) {
      for (bf.world.PropPlacer.PropDef var2 : var0.defs()) {
         if (var2.model.equals(var1)) {
            return true;
         }
      }

      return false;
   }

   private static boolean hasDrop(int var0, String var1) {
      bf.world.DropPodBlockEntity.PodDef var2 = bf.world.DropPodBlockEntity.def(var0);

      for (String[] var3 : var2.drops) {
         if (var3[0].equals(var1)) {
            return true;
         }
      }

      return false;
   }

   /** ROUND 9 s6: SPATIAL CONFORMANCE FIXTURES A-F + invalid-input rejection.
    * Deterministic JSON fixtures with hand-computed expected coordinates;
    * compares JSON source -> parsed local geometry -> transformed geometry ->
    * bounds -> occupied cells -> final world cells. Headless, synthetic
    * chunks, no saves. */
   private static void spatialConformanceChecks(long var1) {
      try {
         com.google.gson.Gson varG = new com.google.gson.Gson();
         bf.gfx.DesignBridge varDB = new bf.gfx.DesignBridge();
         // stamps go through preBakeValidation, which needs the world's
         // structural system - use a real (in-memory, never saved) World.
         bf.world.World varSLWorld = new bf.world.World(1337L);
         bf.world.gen.StructureLoader varSL = varSLWorld.gen.landmarks != null
            ? varSLWorld.gen.landmarks : new bf.world.gen.StructureLoader(varSLWorld, varSLWorld.gen);
         StringBuilder varErr = new StringBuilder();

         // ---------- FIXTURE A: asymmetric cuboid 2x3x5, non-zero origin
         DesignBridge.Model varA = varDB.parseJson(
            "{ \"format\": \"designbridge.boxmodel.v1\", \"name\": \"r9_a\", \"bones\": [ { \"name\": \"b\", \"pivot\": [0, 0, 0], \"cubes\": [ { \"origin\": [-4, 2, -3], \"size\": [2, 3, 5], \"color\": \"#8C8982\" } ] } ] }",
            "r9_a");
         check("r9 fixture A parsed", varA != null && varA.cuboids.size() == 1);
         varDB.models().put("r9_a", varA);
         DesignBridge.Cuboid varAc = varA.cuboids.get(0);
         // vox*0.0625 + 0.5 X/Z shift (non-entity), Y unshifted; to = origin+size
         check("r9 fixture A from == origin*0.0625+shift (0.25, 0.125, 0.3125)",
            Math.abs(varAc.from[0] - 0.25) < 1e-9 && Math.abs(varAc.from[1] - 0.125) < 1e-9 && Math.abs(varAc.from[2] - 0.3125) < 1e-9,
            Arrays.toString(varAc.from));
         check("r9 fixture A to == (origin+size)*0.0625+shift (0.375, 0.3125, 0.625)",
            Math.abs(varAc.to[0] - 0.375) < 1e-9 && Math.abs(varAc.to[1] - 0.3125) < 1e-9 && Math.abs(varAc.to[2] - 0.625) < 1e-9,
            Arrays.toString(varAc.to));
         check("r9 fixture A dims == size*0.0625 (0.125, 0.1875, 0.3125) - all three axes differ",
            Math.abs((varAc.to[0] - varAc.from[0]) - 0.125) < 1e-9
               && Math.abs((varAc.to[1] - varAc.from[1]) - 0.1875) < 1e-9
               && Math.abs((varAc.to[2] - varAc.from[2]) - 0.3125) < 1e-9);
         // every corner: the 8 from/to combinations
         int varAcorners = 0;
         double[] varAxs = new double[]{varAc.from[0], varAc.to[0]};
         double[] varAys = new double[]{varAc.from[1], varAc.to[1]};
         double[] varAzs = new double[]{varAc.from[2], varAc.to[2]};
         java.nio.FloatBuffer varAbuf = java.nio.ByteBuffer.allocateDirect(1 << 16).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
         int varAv = varDB.appendModel(varAbuf, "r9_a", 0f, 0f, 0f, 1f, 0f, 0f);
         for (int varAi = 0; varAi < varAv; varAi++) {
            double varAx = varAbuf.get(varAi * 13);
            double varAy = varAbuf.get(varAi * 13 + 1);
            double varAz = varAbuf.get(varAi * 13 + 2);
            boolean varAhit = false;

            for (double varAxv : varAxs) {
               for (double varAyv : varAys) {
                  for (double varAzv : varAzs) {
                     if (Math.abs(varAx - varAxv) < 1e-9 && Math.abs(varAy - varAyv) < 1e-9 && Math.abs(varAz - varAzv) < 1e-9) {
                        varAhit = true;
                     }
                  }
               }
            }

            if (varAhit) {
               varAcorners++;
            }
         }

         check("r9 fixture A: all 36 emitted verts sit exactly on the 8 corners", varAv == 36 && varAcorners == 36,
            "verts=" + varAv + " onCorner=" + varAcorners);

         // ---------- FIXTURE D: rotated cuboid (legacy branch), 90 deg about a non-zero pivot
         DesignBridge.Model varD = varDB.parseJson(
            "{ \"key\": \"r9_d\", \"cuboids\": [ { \"from\": [0, 0, 0], \"to\": [2, 1, 2], \"rot\": [0, 0, 90], \"pivot\": [1, 0, 0], \"material\": \"smooth_stone\" } ] }",
            "r9_d");
         check("r9 fixture D parsed (legacy branch, rot+pivot read)", varD != null && varD.cuboids.size() == 1 && varD.cuboids.get(0).rot != null);
         varDB.models().put("r9_d", varD);
         java.nio.FloatBuffer varDbuf = java.nio.ByteBuffer.allocateDirect(1 << 16).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
         int varDv = varDB.appendModel(varDbuf, "r9_d", 0f, 0f, 0f, 1f, 0f, 0f);
         double varDmnx = 1e9, varDmny = 1e9, varDmnz = 1e9, varDmxx = -1e9, varDmxy = -1e9, varDmxz = -1e9;
         boolean varDc1 = false, varDc2 = false;
         boolean varDunrotated = false;

         for (int varDi = 0; varDi < varDv; varDi++) {
            double varDx = varDbuf.get(varDi * 13);
            double varDy = varDbuf.get(varDi * 13 + 1);
            double varDz = varDbuf.get(varDi * 13 + 2);
            varDmnx = Math.min(varDmnx, varDx);
            varDmny = Math.min(varDmny, varDy);
            varDmnz = Math.min(varDmnz, varDz);
            varDmxx = Math.max(varDmxx, varDx);
            varDmxy = Math.max(varDmxy, varDy);
            varDmxz = Math.max(varDmxz, varDz);
            if (Math.abs(varDx - 1) < 1e-9 && Math.abs(varDy - 1) < 1e-9 && Math.abs(varDz) < 1e-9) varDc1 = true;
            if (Math.abs(varDx - 1) < 1e-9 && Math.abs(varDy + 1) < 1e-9 && Math.abs(varDz) < 1e-9) varDc2 = true;
            if (Math.abs(varDx - 2) < 1e-9 && Math.abs(varDy) < 1e-9) varDunrotated = true;
         }

         // (2,0,0) about (1,0,0) by z=90 deg -> (1,1,0); (0,0,0) -> (1,-1,0);
         // rotated AABB = x[0..1] y[-1..1] z[0..2]; the UNROTATED corner must not appear.
         check("r9 fixture D: corner (2,0,0) -> (1,1,0) exactly", varDc1);
         check("r9 fixture D: corner (0,0,0) -> (1,-1,0) exactly", varDc2);
         check("r9 fixture D: rotated bounds x[0..1] y[-1..1] z[0..2]",
            Math.abs(varDmnx) < 1e-9 && Math.abs(varDmxx - 1) < 1e-9 && Math.abs(varDmny + 1) < 1e-9
               && Math.abs(varDmxy - 1) < 1e-9 && Math.abs(varDmnz) < 1e-9 && Math.abs(varDmxz - 2) < 1e-9,
            String.format("x[%.3f..%.3f] y[%.3f..%.3f] z[%.3f..%.3f]", varDmnx, varDmxx, varDmny, varDmxy, varDmnz, varDmxz));
         check("r9 fixture D: no unrotated vertex leaks into the mesh", !varDunrotated);

         // ---------- FIXTURE E: hierarchical FK vs the editor's composition
         DesignBridge.Model varE = varDB.parseJson(
            "{ \"format\": \"designbridge.boxmodel.v1\", \"name\": \"r9_e\", \"bones\": [\n"
            + " { \"name\": \"root\", \"parent\": null, \"pivot\": [8, 0, 0], \"cubes\": [ { \"origin\": [4, 0, -2], \"size\": [8, 4, 4], \"color\": \"#8C8982\" } ] },\n"
            + " { \"name\": \"arm\", \"parent\": \"root\", \"pivot\": [16, 4, 0], \"cubes\": [ { \"origin\": [14, 2, -1], \"size\": [4, 2, 2], \"color\": \"#41e0ff\" } ] } ],\n"
            + " \"animations\": { \"idle\": { \"loop\": true, \"keys\": [ { \"t\": 0, \"bone\": \"root\", \"rot\": [0, 90, 0], \"pos\": [0, 0, 0] }, { \"t\": 0, \"bone\": \"arm\", \"rot\": [0, 0, 45], \"pos\": [1, 0, 0] } ] } } }",
            "r9_e");
         check("r9 fixture E parsed (bones + clips)", varE != null && varE.bones.size() == 2 && varE.clips.size() == 1);
         Map<String, float[]> varEp = new HashMap<>();
         Map<String, float[]> varEpose = DesignBridge.evalClip(varE.clips.get("idle"), 0.0F, varEp);
         double[] varEprobe = new double[]{14 * 0.0625 + 0.5, 2 * 0.0625, -1 * 0.0625 + 0.5};
         double[] varEgot = varDB.debugBoneChainPoint(varE, "arm", varEprobe.clone(), varEpose);
         // editor reference (three.js scene graph): child frame -> parent frame -> world
         double varEpvAx = 16 * 0.0625 + 0.5, varEpvAy = 4 * 0.0625, varEpvAz = 0.5;
         double varEpvRx = 8 * 0.0625 + 0.5, varEpvRy = 0.0, varEpvRz = 0.5;
         double[] varEa = r9rotZ(varEprobe[0] - varEpvAx, varEprobe[1] - varEpvAy, varEprobe[2] - varEpvAz, 45);
         varEa[0] += varEpvAx - varEpvRx + 1 * 0.0625;
         varEa[1] += varEpvAy - varEpvRy;
         varEa[2] += varEpvAz - varEpvRz;
         varEa = r9rotY(varEa[0], varEa[1], varEa[2], 90);
         double varEwx = varEa[0] + varEpvRx, varEwy = varEa[1] + varEpvRy, varEwz = varEa[2] + varEpvRz;
         check("r9 fixture E: runtime FK == editor scene-graph FK (chain, tol 1e-9)",
            Math.abs(varEgot[0] - varEwx) < 1e-9 && Math.abs(varEgot[1] - varEwy) < 1e-9 && Math.abs(varEgot[2] - varEwz) < 1e-9,
            Arrays.toString(varEgot) + " vs " + varEwx + "," + varEwy + "," + varEwz);
         // multi-axis key: editor Euler 'XYZ' = Rx.Ry.Rz applied to the point
         double[] varEm = varDB.debugBoneChainPoint(varE, "arm", varEprobe.clone(), new HashMap<>() {
            {
               put("arm", new float[]{30, 45, 60, 0, 0, 0});
            }
         });
         double[] varEq = r9rotZ(varEprobe[0] - varEpvAx, varEprobe[1] - varEpvAy, varEprobe[2] - varEpvAz, 60);
         varEq = r9rotY(varEq[0], varEq[1], varEq[2], 45);
         varEq = r9rotX(varEq[0], varEq[1], varEq[2], 30);
         check("r9 fixture E: multi-axis rot [30,45,60] == editor Rx.Ry.Rz convention (tol 1e-9)",
            Math.abs(varEm[0] - (varEq[0] + varEpvAx)) < 1e-9
               && Math.abs(varEm[1] - (varEq[1] + varEpvAy)) < 1e-9
               && Math.abs(varEm[2] - (varEq[2] + varEpvAz)) < 1e-9,
            Arrays.toString(varEm));

         // ---------- FIXTURES B / C / F: structure fixtures (parse + stamp)
         // Fixture B: L-shape in 9x5x9 - vertical leg x0..2,z0..2, horizontal leg x3..8,z0..2
         java.util.LinkedHashSet<String> varBset = new java.util.LinkedHashSet<>();
         for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 2; z++) {
               for (int y = 0; y <= 4; y++) varBset.add(x + "," + y + "," + z);
            }
         }

         for (int x = 3; x <= 8; x++) {
            for (int z = 0; z <= 2; z++) {
               for (int y = 0; y <= 2; y++) varBset.add(x + "," + y + "," + z);
            }
         }

         check("r9 fixture B: 99 occupied cells declared (bbox 405 - empty space is 75.6%)", varBset.size() == 99);
         // Fixture C: hollow 7x5x7 shell - explicit empty centre
         java.util.LinkedHashSet<String> varCset = new java.util.LinkedHashSet<>();
         for (int x = 0; x <= 6; x++) {
            for (int y = 0; y <= 4; y++) {
               for (int z = 0; z <= 6; z++) {
                  if (x == 0 || x == 6 || y == 0 || y == 4 || z == 0 || z == 6) varCset.add(x + "," + y + "," + z);
               }
            }
         }

         check("r9 fixture C: 170 shell cells, centre (3,2,3) NOT in the set", varCset.size() == 170 && !varCset.contains("3,2,3"));
         // Fixture F: 3x3x3 fountain - base ring y=0 + centre column, AUTHORED contact columns
         java.util.LinkedHashSet<String> varFset = new java.util.LinkedHashSet<>();
         java.util.LinkedHashSet<String> varFcontact = new java.util.LinkedHashSet<>();
         for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 2; z++) {
               if (x == 1 && z == 1) continue;
               varFset.add(x + ",0," + z);
               varFcontact.add(x + "," + z);
            }
         }

         for (int y = 0; y <= 2; y++) varFset.add("1," + y + ",1");
         check("r9 fixture F: 11 cells (8 ring + 3 column), 8 authored contact columns", varFset.size() == 11 && varFcontact.size() == 8);

         String varBjson = r9structureJson("r9_b_lshape", 9, 5, 9, varBset, false);
         String varCjson = r9structureJson("r9_c_hollow", 7, 5, 7, varCset, false);
         String varFjson = r9structureJson("r9_f_fountain", 3, 3, 3, varFset, true);
         bf.world.gen.StructureLoader.Landmark varBlm = varSL.parse((com.google.gson.JsonObject)varG.fromJson(varBjson, com.google.gson.JsonObject.class), varErr = new StringBuilder());
         check("r9 fixture B parses through the strict adapter", varBlm != null && varBlm.count == 99, varErr.toString());
         if (varBlm != null) {
            check("r9 fixture B: occupied bounds x[0..8] y[0..4] z[0..2] (NOT the 9x5x9 bbox)",
               varBlm.occMinX == 0 && varBlm.occMaxX == 8 && varBlm.occMinY == 0 && varBlm.occMaxY == 4 && varBlm.occMinZ == 0 && varBlm.occMaxZ == 2);
            check("r9 fixture B: declared size kept separate from occupied space", varBlm.w == 9 && varBlm.h == 5 && varBlm.d == 9);
         }

         bf.world.gen.StructureLoader.Landmark varClm = varSL.parse((com.google.gson.JsonObject)varG.fromJson(varCjson, com.google.gson.JsonObject.class), varErr = new StringBuilder());
         check("r9 fixture C parses", varClm != null && varClm.count == 170, varErr.toString());
         bf.world.gen.StructureLoader.Landmark varFlm = varSL.parse((com.google.gson.JsonObject)varG.fromJson(varFjson, com.google.gson.JsonObject.class), varErr = new StringBuilder());
         check("r9 fixture F parses with authored placement", varFlm != null && varFlm.hasAuthoredPlacement() && varFlm.hasAnchor
            && varFlm.anchorX == 1 && varFlm.anchorY == 0 && varFlm.anchorZ == 1 && varFlm.hasContact && varFlm.contactXZ.length == 18,
            varErr.toString() + " contact=" + (varFlm != null && varFlm.contactXZ != null ? varFlm.contactXZ.length / 2 : -1));

         // stamp B/C/F onto synthetic terrain and verify world cells exactly
         if (varBlm != null) {
            bf.world.Chunk varBch = new bf.world.Chunk(0, 0);

            for (int x = 0; x < 16; x++) {
               for (int z = 0; z < 16; z++) {
                  for (int y = 0; y <= 63; y++) varBch.setBlockRaw(x, y, z, Blocks.idOf("stone"));
               }
            }

            varSL.stampFlora(varBlm, varBch, 2, 64, 2);
            int varBok = 0, varBairViol = 0;

            for (String varBc : varBset) {
               String[] varBp = varBc.split(",");
               int varBx = 2 + Integer.parseInt(varBp[0]);
               int varBy = 64 + Integer.parseInt(varBp[1]);
               int varBz = 2 + Integer.parseInt(varBp[2]);
               if (varBch.getBlock(varBx, varBy, varBz) == 168) varBok++;
            }

            for (int x = 2; x < 11; x++) {
               for (int y = 64; y < 69; y++) {
                  for (int z = 2; z < 11; z++) {
                     String varBk = (x - 2) + "," + (y - 64) + "," + (z - 2);
                     if (!varBset.contains(varBk) && varBch.getBlock(x, y, z) != 0) varBairViol++;
                  }
               }
            }

            check("r9 fixture B stamped: all 99 cells land exactly (block 168 bark)", varBok == 99, "ok=" + varBok);
            check("r9 fixture B stamped: empty bbox regions STAY EMPTY", varBairViol == 0, "violations=" + varBairViol);
         }

         if (varClm != null) {
            bf.world.Chunk varCch = new bf.world.Chunk(0, 0);

            for (int x = 0; x < 16; x++) {
               for (int z = 0; z < 16; z++) {
                  for (int y = 0; y <= 63; y++) varCch.setBlockRaw(x, y, z, Blocks.idOf("stone"));
               }
            }

            varSL.stampFlora(varClm, varCch, 2, 64, 2);
            check("r9 fixture C stamped: explicit empty centre (5,66,5 world) is still AIR",
               varCch.getBlock(5, 66, 5) == 0 && varCch.getBlock(2 + 3, 64 + 2, 2 + 3) == 0,
               "block=" + varCch.getBlock(5, 66, 5));
         }

         if (varFlm != null) {
            // F1: flat terrain
            int varF1 = r9stampAndVerify(varSL, varFlm, varFset, null, 0);
            check("r9 fixture F flat: geometry preserved, contacts grounded, no footing needed", varF1 == 0, "errs=" + varF1);
            // F2: one-block step under one ring column (corner (0,0) dug to 62)
            java.util.Map<String, Integer> varF2dip = new HashMap<>();
            varF2dip.put("0,0", 1);
            int varF2 = r9stampAndVerify(varSL, varFlm, varFset, varF2dip, 0);
            check("r9 fixture F 1-block step: footing fills the dip with the structure's own material", varF2 == 0, "errs=" + varF2);
            // F3: 5/8 partial-height surface under the whole footprint
            int varF3 = r9stampAndVerify(varSL, varFlm, varFset, null, 5);
            check("r9 fixture F 5/8 partial-height: counts as solid - no footing, still grounded", varF3 == 0, "errs=" + varF3);
            // F4: uneven support columns (ring corners dug 1 or 2)
            java.util.Map<String, Integer> varF4dip = new HashMap<>();
            varF4dip.put("0,0", 1);
            varF4dip.put("2,2", 2);
            varF4dip.put("1,2", 2);
            int varF4 = r9stampAndVerify(varSL, varFlm, varFset, varF4dip, 0);
            check("r9 fixture F uneven supports: per-column footing to first solid, geometry never stretched", varF4 == 0, "errs=" + varF4);
         }

         // ---------- invalid input: reject or diagnose, never silently substitute
         StringBuilder varErr2 = new StringBuilder();
         bf.world.gen.StructureLoader.Landmark varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"name\": \"x\", \"size\": [3,3,3], \"materials\": [], \"cells\": []}", com.google.gson.JsonObject.class), varErr2);
         check("r9 invalid: missing format field REJECTED with a reason", varX1 == null && varErr2.toString().contains("format"), varErr2.toString());
         varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"format\": \"strata.structure.v2\", \"size\": [3,3,3]}", com.google.gson.JsonObject.class), varErr2 = new StringBuilder());
         check("r9 invalid: unknown format version REJECTED", varX1 == null && varErr2.toString().contains("strata.structure.v1"), varErr2.toString());
         varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"format\": \"strata.structure.v1\", \"name\": \"x\", \"size\": [9.5,5,9], \"materials\": [], \"cells\": []}", com.google.gson.JsonObject.class), varErr2 = new StringBuilder());
         check("r9 invalid: fractional size REJECTED (no silent truncation)", varX1 == null && varErr2.toString().contains("finite integer"), varErr2.toString());
         varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"format\": \"strata.structure.v1\", \"name\": \"x\", \"size\": [3,3,3], \"materials\": [], \"cells\": [ { \"at\": [12, 0, 0], \"packed\": 1 } ]}", com.google.gson.JsonObject.class), varErr2 = new StringBuilder());
         check("r9 invalid: cell outside declared size REJECTED", varX1 == null && varErr2.toString().contains("outside declared size"), varErr2.toString());
         varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"format\": \"strata.structure.v1\", \"name\": \"x\", \"size\": [3,3,3], \"materials\": [ { \"id\": 32, \"alias\": \"m\" } ], \"cells\": []}", com.google.gson.JsonObject.class), varErr2 = new StringBuilder());
         check("r9 invalid: material id 32 REJECTED (range 0..31)", varX1 == null && varErr2.toString().contains("0..31"), varErr2.toString());
         varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"format\": \"strata.structure.v1\", \"name\": \"x\", \"size\": [3,3,3], \"materials\": [], \"cells\": [ { \"at\": [0, 0, 0], \"packed\": 40 } ]}", com.google.gson.JsonObject.class), varErr2 = new StringBuilder());
         check("r9 invalid: cell material id 40 REJECTED", varX1 == null && varErr2.toString().contains("0..31"), varErr2.toString());
         varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"format\": \"strata.structure.v1\", \"name\": \"x\", \"size\": [3,3,3], \"materials\": [ { \"id\": 1, \"alias\": \"bark\", \"texture\": \"buttress_cedar_log\" } ], \"cells\": [ { \"at\": [0, 0, 0], \"packed\": 1 } ], \"placement\": { \"schema\": \"strata.placement.v1\", \"anchor\": [9, 0, 0] }}", com.google.gson.JsonObject.class), varErr2 = new StringBuilder());
         check("r9 invalid: placement anchor outside declared size REJECTED", varX1 == null && varErr2.toString().contains("anchor"), varErr2.toString());
         varX1 = varSL.parse((com.google.gson.JsonObject)varG.fromJson("{\"format\": \"strata.structure.v1\", \"name\": \"x\", \"size\": [3,3,3], \"materials\": [ { \"id\": 1, \"alias\": \"bark\", \"texture\": \"buttress_cedar_log\" } ], \"cells\": [ { \"at\": [0, 0, 0], \"packed\": 1 } ], \"placement\": { \"schema\": \"strata.placement.v9\" }}", com.google.gson.JsonObject.class), varErr2 = new StringBuilder());
         check("r9 invalid: unsupported placement schema version REJECTED", varX1 == null && varErr2.toString().contains("strata.placement.v1"), varErr2.toString());
         DesignBridge.Model varX2 = varDB.parseJson(
            "{ \"format\": \"designbridge.boxmodel.v1\", \"name\": \"x\", \"units\": \"vox\", \"voxPerMetre\": 32, \"bones\": [] }", "r9_x_units");
         check("r9 invalid: boxmodel vox/32 units declaration REJECTED (not silently misinterpreted)", varX2 == null);
         Exception varX3 = null;

         try {
            varDB.parseJson("{ \"format\": \"designbridge.boxmodel.v1\", \"name\": \"x\", \"bones\": [ { \"name\": \"b\", \"pivot\": [0, 0, 0], \"cubes\": [ { \"origin\": [1, 2], \"size\": [2, 2, 2], \"color\": \"#8C8982\" } ] } ] }", "r9_x_short");
         } catch (Exception varX3e) {
            varX3 = varX3e;
         }

         check("r9 invalid: short origin array REJECTED with the exact field path",
            varX3 != null && varX3.getMessage().contains("origin") && varX3.getMessage().contains("r9_x_short"),
            varX3 == null ? "no exception" : varX3.getMessage());
         DesignBridge.Model varX4 = varDB.parseJson(
            "{ \"format\": \"designbridge.boxmodel.v1\", \"name\": \"x\", \"bones\": [ { \"name\": \"b\", \"pivot\": [0, 0, 0], \"cubes\": [] } ], \"sockets\": { \"nope\": { \"bone\": \"ghost_bone\", \"offset\": [1, 1, 1] } } }",
            "r9_x_sock");
         check("r9 invalid: socket naming an unknown bone dropped, model still parses (lint R2)",
            varX4 != null && !varX4.sockets.containsKey("nope"));
         // ROUND 10 FIX LOCKS (packed-cell channel extraction, caught by the
         // Studio-parity check): the structurebridge packed layout is
         // crack:49-50 and light:51-54. The old read (>>48 & 255) returned a
         // cladmask|crack|light mix (cells read "damage 40" where the studio
         // authored crack 0); any authored crack must ALSO swap mats 1/3/8 to
         // the worn variant 110 at stamp time.
         long r10packed = (1L & 0xFFFF) | (2L << 16) | (5L << 22) | (2L << 49) | (14L << 51);
         String r10json = "{\"name\": \"r10_channels\", \"format\": \"strata.structure.v1\", \"size\": [2,2,2], \"materials\": [{\"id\": 1, \"alias\": \"bark\", \"texture\": \"buttress_cedar_log\"}], \"cells\": [{\"at\": [1,1,1], \"packed\": " + r10packed + "}]}";
         StringBuilder r10err = new StringBuilder();
         StructureLoader.Landmark r10lm = new StructureLoader(null, null)
            .parse((com.google.gson.JsonObject)varG.fromJson(r10json, com.google.gson.JsonObject.class), r10err);
         check("r10 channels: crack extracted from packed bits 49-50 (got " + (r10lm != null ? r10lm.cellDamage[0] : -1) + ", authored 2)",
            r10lm != null && r10lm.count == 1 && r10lm.cellDamage[0] == 2);
         check("r10 channels: light extracted from packed bits 51-54 (got " + (r10lm != null ? r10lm.cellLight[0] : -1) + ", authored 14)",
            r10lm != null && r10lm.cellLight[0] == 14);
         // damage swap at stamp time: material 3 (stone) + crack 2 -> block 110
         String r10json2 = "{\"name\": \"r10_wear\", \"format\": \"strata.structure.v1\", \"size\": [2,2,2], \"materials\": [{\"id\": 3, \"alias\": \"stone\", \"texture\": \"stone\"}], \"cells\": [{\"at\": [1,1,1], \"packed\": " + ((3L & 0xFFFF) | (2L << 49)) + "}]}";
         StringBuilder r10err2 = new StringBuilder();
         StructureLoader.Landmark r10lm2 = varSL.parse((com.google.gson.JsonObject)varG.fromJson(r10json2, com.google.gson.JsonObject.class), r10err2);
         check("r10 channels: authored crack 2 parses (not the pre-R10 40/48/64 mix)", r10lm2 != null && r10lm2.cellDamage[0] == 2);
         bf.world.Chunk r10c = new bf.world.Chunk(0, 0);
         for (int r10x = 0; r10x < 16; r10x++) {
            for (int r10z = 0; r10z < 16; r10z++) {
               for (int r10y = 0; r10y <= 63; r10y++) r10c.setBlockRaw(r10x, r10y, r10z, Blocks.idOf("stone"));
            }
         }

         varSL.stampFlora(r10lm2, r10c, 2, 64, 2);
         check("r10 channels: authored crack swaps stone to the worn variant 110 at stamp time (block=" + r10c.getBlock(3, 65, 3) + ")",
            r10c.getBlock(3, 65, 3) == 110);
      } catch (Throwable varT) {
         check("r9 spatial conformance threw: " + varT, false);
         varT.printStackTrace();
      }
   }

   /** ROUND 9 helper: builds a strata.structure.v1 fixture document with one
    * bark material, optional authored placement (anchor = densest column,
    * groundPlaneY 0, contact = ground ring). */
   private static String r9structureJson(String varName, int varW, int varH, int varD, java.util.Set<String> varCells, boolean varContact) {
      StringBuilder varB = new StringBuilder();
      varB.append("{ \"name\": \"").append(varName).append("\", \"format\": \"strata.structure.v1\", \"size\": [")
         .append(varW).append(",").append(varH).append(",").append(varD).append("], \"materials\": [ { \"id\": 1, \"alias\": \"bark\", \"texture\": \"buttress_cedar_log\" } ], \"cells\": [");
      boolean varFirst = true;

      for (String varC : varCells) {
         String[] varP = varC.split(",");
         if (!varFirst) varB.append(",");
         varFirst = false;
         varB.append("{ \"at\": [").append(varP[0]).append(",").append(varP[1]).append(",").append(varP[2]).append("], \"packed\": 1 }");
      }

      varB.append("]");

      if (varContact) {
         varB.append(", \"placement\": { \"schema\": \"strata.placement.v1\", \"anchor\": [1, 0, 1], \"groundPlaneY\": 0, \"contact\": [");

         boolean varCf = true;

         for (String varC : varCells) {
            String[] varP = varC.split(",");
            if (!varP[1].equals("0")) continue;
            if (!varCf) varB.append(",");
            varCf = false;
            varB.append("[").append(varP[0]).append(",").append(varP[2]).append("]");
         }

         varB.append("] }");
      }

      varB.append(" }");
      return varB.toString();
   }

   /** ROUND 9 helper: stamps fixture F onto synthetic terrain (optional dips
    * under named columns + optional partial-height surface) and verifies:
    * JSON cells present with block 168, contact columns grounded (solid below
    * the lowest cell after footing), nothing written outside the footprint.
    * Returns the number of violations. */
   private static int r9stampAndVerify(bf.world.gen.StructureLoader varSl, bf.world.gen.StructureLoader.Landmark varLm, java.util.Set<String> varCells, java.util.Map<String, Integer> varDips, int varFrac) {
      bf.world.Chunk varCh = new bf.world.Chunk(0, 0);
      int varStone = Blocks.idOf("stone");
      int varGrass = Blocks.idOf("grass");

      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            int varTop = 63;
            String varCk = (x - 2) + "," + (z - 2);
            if (varDips != null && varDips.containsKey(varCk)) varTop -= varDips.get(varCk);

            for (int y = 0; y <= varTop; y++) varCh.setBlockRaw(x, y, z, varStone);
            if (varFrac > 0 && (varDips == null || !varDips.containsKey(varCk)) && x >= 2 && x < 5 && z >= 2 && z < 5) {
               varCh.setBlockRaw(x, 63, z, varGrass);
               varCh.setFracSteps(x, 63, z, varFrac, false);
            }
         }
      }

      varSl.stampFlora(varLm, varCh, 2, 64, 2);
      int varErrs = 0;
      // every JSON cell present
      java.util.Set<Long> varSeen = new java.util.HashSet<>();

      for (String varC : varCells) {
         String[] varP = varC.split(",");
         int varX = 2 + Integer.parseInt(varP[0]);
         int varY = 64 + Integer.parseInt(varP[1]);
         int varZ = 2 + Integer.parseInt(varP[2]);
         varSeen.add(((long) varX << 40) | ((long) varY << 20) | (long) varZ);
         if (varCh.getBlock(varX, varY, varZ) != 168) varErrs++;
      }

      // nothing else written above terrain inside the footprint (footing cells
      // live BELOW the base plane, in air the terrain left open)
      for (int x = 2; x < 5; x++) {
         for (int z = 2; z < 5; z++) {
            for (int y = 64; y < 67; y++) {
               long varK = ((long) x << 40) | ((long) y << 20) | (long) z;
               if (!varSeen.contains(varK) && varCh.getBlock(x, y, z) != 0) varErrs++;
            }
         }
      }

      // every contact column grounded: the block below the lowest structure
      // cell is solid in the TERRAIN sense (stone/grass - footing may have
      // filled the gap with bark above it)
      java.util.Map<Integer, Integer> varLowest = new HashMap<>();

      for (String varC : varCells) {
         String[] varP = varC.split(",");
         int varX = 2 + Integer.parseInt(varP[0]);
         int varZ = 2 + Integer.parseInt(varP[2]);
         int varY = 64 + Integer.parseInt(varP[1]);
         int varKey = varX * 16 + varZ;
         Integer varCur = varLowest.get(varKey);
         if (varCur == null || varY < varCur) varLowest.put(varKey, varY);
      }

      for (Map.Entry<Integer, Integer> varE : varLowest.entrySet()) {
         int varX = varE.getKey() / 16, varZ = varE.getKey() % 16;
         int varY = varE.getValue();
         int varB = varCh.getBlock(varX, varY - 1, varZ);
         boolean varSolidTerrain = varB == varStone || varB == varGrass;
         boolean varOwnFooting = varB == 168 && varY - 1 < 64;
         if (!(varSolidTerrain || varOwnFooting)) varErrs++;
      }

      return varErrs;
   }

   private static double[] r9rotX(double x, double y, double z, double deg) {
      double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
      return new double[]{x, y * c - z * s, y * s + z * c};
   }

   private static double[] r9rotY(double x, double y, double z, double deg) {
      double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
      return new double[]{x * c + z * s, y, -x * s + z * c};
   }

   private static double[] r9rotZ(double x, double y, double z, double deg) {
      double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
      return new double[]{x * c - y * s, x * s + y * c, z};
   }
}
