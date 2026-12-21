package bf.debug;

import bf.entity.Player;
import bf.entity.PlayerActions;
import bf.ui.a7.HudAccessibility;
import bf.ui.a7.HudImmersionState;
import bf.ui.a7.HudSnapshot;
import bf.water.WaterOxygenAndTraversal;
import bf.water.WaterPhysics;
import bf.water.WaterRegion;
import bf.water.WaterRegionRegistry;
import bf.water.WaterRuntime;
import bf.world.Chunk;
import bf.world.World;
import java.util.Locale;

/**
 * STRATA R19 W3 battery — the WATER SYSTEM contract, measured against the
 * live tree (bf.water place layer + the engine integration), never asserted
 * from the spec text. Mirrors A1's standalone gates (WaterA1ContractTest)
 * so the suite covers them without running A1's main().
 *
 *   registryChecks()          — packaged water_regions.json + radial annulus + memo
 *   tierChecks()              — depth->tier boundaries + the region cap
 *   capabilityChecks()        — the C1 traversal capability bitmask
 *   currentKernelChecks()     — curl gyre / Hydro-Traction / Mag-Boot / undertow (pure)
 *   pressureKernelChecks()    — the 20 m hydrostatic step + heavy-water buffer (pure)
 *   heavyWaterChecks()        — the consumable heavy-water cell economy
 *   o2ProjectionChecks(w)     — the ENGINE-WINS breath projection (10 s canon)
 *   waterLungeChecks(w)       — the fifth movement verb + Q preservation
 *   anchorUndertowChecks(w)   — Mag-Boot anchoring + draining-column undertow
 *   audioDuckChecks()         — the single-owner surface-crossing audio duck
 *   a1MirrorChecks()          — the A1 standalone gates mirrored (buoyancy/LUT)
 *
 * Honest by construction: a red check here is a real defect, never a skipped
 * assertion. The static WaterRuntime binding is restored to null on exit so
 * later batteries — and Main's boot bind — see a clean slate.
 */
public final class W3WaterChecks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   public static void w3WaterChecks(long seed) {
      World pool = null;
      try {
         pool = poolWorld(seed);
      } catch (Throwable t) {
         check("r19/w3: pool world construction threw: " + t, false);
      }
      try {
         registryChecks();
      } catch (Throwable t) {
         check("r19/w3: registry battery threw: " + t, false);
      }
      try {
         tierChecks();
      } catch (Throwable t) {
         check("r19/w3: tier battery threw: " + t, false);
      }
      try {
         capabilityChecks();
      } catch (Throwable t) {
         check("r19/w3: capability battery threw: " + t, false);
      }
      try {
         currentKernelChecks();
      } catch (Throwable t) {
         check("r19/w3: current-kernel battery threw: " + t, false);
      }
      try {
         pressureKernelChecks();
      } catch (Throwable t) {
         check("r19/w3: pressure-kernel battery threw: " + t, false);
      }
      try {
         heavyWaterChecks();
      } catch (Throwable t) {
         check("r19/w3: heavy-water battery threw: " + t, false);
      }
      try {
         o2ProjectionChecks(pool);
      } catch (Throwable t) {
         check("r19/w3: O2-projection battery threw: " + t, false);
      }
      try {
         waterLungeChecks(pool);
      } catch (Throwable t) {
         check("r19/w3: water-lunge battery threw: " + t, false);
      }
      try {
         anchorUndertowChecks(pool);
      } catch (Throwable t) {
         check("r19/w3: anchor/undertow battery threw: " + t, false);
      }
      try {
         audioDuckChecks();
      } catch (Throwable t) {
         check("r19/w3: audio-duck battery threw: " + t, false);
      }
      try {
         a1MirrorChecks();
      } catch (Throwable t) {
         check("r19/w3: A1-mirror battery threw: " + t, false);
      }
      // SAFER (per the lane brief): restore the pre-battery binding so the
      // later batteries and Main's own boot bind are unaffected.
      WaterRuntime.bind(null);
   }

   private static String fmt(double v) {
      return String.format(Locale.ROOT, "%.3f", v);
   }

   /**
    * A controlled 16x16 pool world (the R15 flatWorld + R14 water-pool
    * pattern): a stone bed to y=56, a 9x9 water pool at y=57..59 over
    * columns [2..10], open air above. No fluid ticks are run — the water
    * stays a static CA snapshot (flow 8), which is exactly what
    * deriveFluidState / surfaceYOf read.
    */
   private static World poolWorld(long seed) {
      World w = new World(seed + 471337L);
      Chunk c = new Chunk(0, 0);
      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            for (int y = 0; y <= 56; y++) {
               c.setBlockRaw(x, y, z, 3);
            }
         }
      }
      c.stage = Chunk.Stage.TERRAIN;
      w.map.put(Chunk.key(0, 0), c);
      // flood the pool through the live setBlock (water cells get flow 8)
      for (int x = 2; x <= 10; x++) {
         for (int z = 2; z <= 10; z++) {
            w.setBlock(x, 57, z, 9, true);
            w.setBlock(x, 58, z, 9, true);
            w.setBlock(x, 59, z, 9, true);
         }
      }
      return w;
   }

   // ================================================================ A
   private static void registryChecks() {
      WaterRegionRegistry reg = new WaterRuntime().registry();
      check("r19/w3: the packaged /data/water_regions.json loads 2 regions (count="
            + reg.getRegionCount() + ")", reg.getRegionCount() == 2);
      check("r19/w3: default_shallows resolves at index 0",
            reg.findIndexById(WaterRegion.DEFAULT_SHALLOWS_ID) == 0);
      check("r19/w3: stratum3_abyssal_trench resolves at index 1",
            reg.findIndexById("stratum3_abyssal_trench") == 1);
      check("r19/w3: the origin samples the default shallows (idx 0 at y=80)",
            reg.sampleRegion(0.0, 80.0, 0.0) == 0);
      check("r19/w3: the radial annulus owns (0, 30, 2000) — 1200 < r 2000 < 2600, y 4..62",
            reg.sampleRegion(0.0, 30.0, 2000.0) == 1);
      check("r19/w3: the trench Y cap rejects (0, 70, 2000)",
            reg.sampleRegion(0.0, 70.0, 2000.0) != 1);
      int first = reg.sampleRegion(1500.5, 30.0, 2000.5);
      int again = reg.sampleRegion(1500.5, 30.0, 2000.5);
      check("r19/w3: the voxel memo is deterministic (repeat sample identical, idx "
            + first + ")", first == again && first == 1);
      reg.invalidateMemo();
      int after = reg.sampleRegion(1500.5, 30.0, 2002.5);
      int afterTrench = reg.sampleRegion(1500.5, 30.0, 2000.5);
      check("r19/w3: invalidateMemo() re-samples the same regions",
            afterTrench == first && after == 1);
   }

   // ================================================================ B
   private static void tierChecks() {
      check("r19/w3: depth 2.0 m -> TIER_0_SHALLOWS",
            WaterRegion.tierFromDepth(2.0f) == WaterRegion.TIER_0_SHALLOWS);
      check("r19/w3: depth 2.001 m -> TIER_1_SUBMERGED",
            WaterRegion.tierFromDepth(2.001f) == WaterRegion.TIER_1_SUBMERGED);
      check("r19/w3: depth 20.0 m -> TIER_1_SUBMERGED",
            WaterRegion.tierFromDepth(20.0f) == WaterRegion.TIER_1_SUBMERGED);
      check("r19/w3: depth 20.001 m -> TIER_2_ABYSSAL",
            WaterRegion.tierFromDepth(20.001f) == WaterRegion.TIER_2_ABYSSAL);
      check("r19/w3: effectiveTier — the region cap wins (max tier 0 at 25 m)",
            WaterRegion.effectiveTier(0, 25.0f) == WaterRegion.TIER_0_SHALLOWS);
      check("r19/w3: effectiveTier — an uncapped 25 m depth reaches TIER_2_ABYSSAL",
            WaterRegion.effectiveTier(2, 25.0f) == WaterRegion.TIER_2_ABYSSAL);
   }

   // ================================================================ C
   private static void capabilityChecks() {
      int wade = WaterOxygenAndTraversal.CAP_WADE | WaterOxygenAndTraversal.CAP_SURFACE_SWIM;
      int bare = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 0, false, 0, false, 0.0f, false, 0.0f, false, false);
      check("r19/w3: a bare shallow rig carries only WADE|SURFACE_SWIM", bare == wade);

      int bathy4 = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 4, 0, false, 0, false, 0.0f, false, 0.0f, false, false);
      check("r19/w3: bathysphere 4pc adds DIVE_3D_SWIM|TIER1_VIABLE",
            bathy4 == (wade | WaterOxygenAndTraversal.CAP_DIVE_3D_SWIM
                  | WaterOxygenAndTraversal.CAP_TIER1_VIABLE));

      int bathy3 = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 3, 0, false, 0, false, 0.0f, false, 0.0f, false, false);
      check("r19/w3: bathysphere 3pc grants NO dive cap (partial sets give nothing)",
            (bathy3 & WaterOxygenAndTraversal.CAP_DIVE_3D_SWIM) == 0 && bathy3 == wade);

      int rigCell = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 1, 0, 0, false, 0, false, 0.0f, false, 0.0f, false, false);
      check("r19/w3: one rig O2 cell also grants DIVE_3D_SWIM",
            (rigCell & WaterOxygenAndTraversal.CAP_DIVE_3D_SWIM) != 0);

      int mag180 = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 0, true, WaterRegion.BLOCK_RIVETED_HULL_PLATE, false, 0.0f, false, 0.0f, false, false);
      check("r19/w3: mag boots on the riveted hull plate (180) add ANCHOR|EQUIPPED",
            mag180 == (wade | WaterOxygenAndTraversal.CAP_MAG_BOOT_ANCHOR
                  | WaterOxygenAndTraversal.CAP_MAG_BOOT_EQUIPPED));

      int mag188 = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 0, true, WaterRegion.BLOCK_MAG_RAIL_PLATE, false, 0.0f, false, 0.0f, false, false);
      check("r19/w3: the mag rail plate (188) anchors too",
            mag188 == (wade | WaterOxygenAndTraversal.CAP_MAG_BOOT_ANCHOR
                  | WaterOxygenAndTraversal.CAP_MAG_BOOT_EQUIPPED));

      int sluice4 = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 4, false, 0, false, 0.0f, false, 0.0f, false, false);
      check("r19/w3: vanguard_sluice 4pc adds CROSS_CURRENT|CURRENT_RESIST",
            sluice4 == (wade | WaterOxygenAndTraversal.CAP_CROSS_CURRENT
                  | WaterOxygenAndTraversal.CAP_CURRENT_RESIST));

      int lens = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 0, false, 0, true, 0.0f, false, 0.0f, false, false);
      check("r19/w3: the abyssal lens adds ABYSSAL_LENS_PING",
            lens == (wade | WaterOxygenAndTraversal.CAP_ABYSSAL_LENS_PING));

      int buffered = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 0, false, 0, false, 10.0f, false, 0.0f, false, false);
      check("r19/w3: an active heavy-water buffer adds PRESSURE_BUFFERED",
            buffered == (wade | WaterOxygenAndTraversal.CAP_PRESSURE_BUFFERED));

      int choking = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 0, false, 0, false, 0.0f, false, 0.0f, true, false);
      check("r19/w3: suffocating latches CAP_SUFFOCATING",
            choking == (wade | WaterOxygenAndTraversal.CAP_SUFFOCATING));

      int inUndertow = WaterOxygenAndTraversal.queryTraversalCapabilities(
            0, 0, 0, 0, false, 0, false, 0.0f, true, 0.0f, false, false);
      check("r19/w3: undertow latches CAP_UNDERTOW_ACTIVE",
            inUndertow == (wade | WaterOxygenAndTraversal.CAP_UNDERTOW_ACTIVE));

      int warned = WaterOxygenAndTraversal.queryTraversalCapabilities(
            2, 0, 0, 0, false, 0, false, 0.0f, false, 0.25f, false, false);
      int quietTier2 = WaterOxygenAndTraversal.queryTraversalCapabilities(
            2, 0, 0, 0, false, 0, false, 0.0f, false, 0.0f, false, false);
      int quietTier1 = WaterOxygenAndTraversal.queryTraversalCapabilities(
            1, 0, 0, 0, false, 0, false, 0.0f, false, 0.25f, false, false);
      check("r19/w3: tier 2 + a stress cue latches CAP_PRESSURE_WARNING (and only then)",
            warned == (wade | WaterOxygenAndTraversal.CAP_PRESSURE_WARNING)
                  && (quietTier2 & WaterOxygenAndTraversal.CAP_PRESSURE_WARNING) == 0
                  && (quietTier1 & WaterOxygenAndTraversal.CAP_PRESSURE_WARNING) == 0);
   }

   // ================================================================ D
   private static void currentKernelChecks() {
      WaterRegionRegistry reg = new WaterRuntime().registry();
      int shallows = reg.findIndexById(WaterRegion.DEFAULT_SHALLOWS_ID);
      WaterPhysics.CurrentResult bare = new WaterPhysics.CurrentResult();
      WaterPhysics.CurrentResult hydro = new WaterPhysics.CurrentResult();
      WaterPhysics.CurrentResult anchored = new WaterPhysics.CurrentResult();
      // zero ambient base (HydroField owns the drift floor) — the field is
      // purely the shallows curl gyre (curlAmpMs 0.05, wave len 48 m)
      WaterPhysics.computeCurrentField(reg, shallows, WaterPhysics.STATE_STATIC_POOL, 0,
            0.0f, 0.0f, 0.0f, 100.0, 200.0, 1.0, 0, false, bare);
      WaterPhysics.computeCurrentField(reg, shallows, WaterPhysics.STATE_STATIC_POOL, 0,
            0.0f, 0.0f, 0.0f, 100.0, 200.0, 1.0, 4, false, hydro);
      WaterPhysics.computeCurrentField(reg, shallows, WaterPhysics.STATE_STATIC_POOL, 0,
            0.0f, 0.0f, 0.0f, 100.0, 200.0, 1.0, 4, true, anchored);
      check("r19/w3: the shallows curl gyre produces a real current ("
            + fmt(bare.horizontalSpeedMs) + " m/s > 0.01)", bare.horizontalSpeedMs > 0.01f);
      check("r19/w3: vanguard_sluice 4pc cuts the current to 60% (bare "
            + fmt(bare.horizontalSpeedMs) + " -> hydro " + fmt(hydro.horizontalSpeedMs) + " m/s)",
            hydro.horizontalSpeedMs < bare.horizontalSpeedMs
                  && Math.abs(hydro.horizontalSpeedMs - 0.6f * bare.horizontalSpeedMs) < 1.0e-5f);
      check("r19/w3: Mag-Boot anchoring zeroes the field completely",
            anchored.zeroedByMagBoot && anchored.velX == 0.0f && anchored.velY == 0.0f
                  && anchored.velZ == 0.0f && anchored.horizontalSpeedMs == 0.0f);

      WaterPhysics.CurrentResult under = new WaterPhysics.CurrentResult();
      WaterPhysics.CurrentResult mild = new WaterPhysics.CurrentResult();
      WaterPhysics.computeCurrentField(reg, shallows, WaterPhysics.STATE_STATIC_POOL, 0,
            0.0f, WaterRuntime.UNDERTOW_FALL_VELOCITY_MS, 0.0f, 100.0, 200.0, 1.0, 0, false, under);
      WaterPhysics.computeCurrentField(reg, shallows, WaterPhysics.STATE_STATIC_POOL, 0,
            0.0f, -0.5f, 0.0f, 100.0, 200.0, 1.0, 0, false, mild);
      check("r19/w3: waterVy -0.75 trips the undertow (velY "
            + fmt(under.velY) + " < 0)", under.undertowActive && under.velY < 0.0f);
      check("r19/w3: waterVy -0.50 stays below the -0.6 undertow threshold",
            !mild.undertowActive && mild.velY == 0.0f);
   }

   // ================================================================ E
   private static void pressureKernelChecks() {
      WaterRegionRegistry reg = new WaterRuntime().registry();
      int shallows = reg.findIndexById(WaterRegion.DEFAULT_SHALLOWS_ID);
      WaterPhysics.PressureResult pr = new WaterPhysics.PressureResult();

      WaterPhysics.computePressure(reg, shallows, 20.0f, 0.0f, false, pr);
      check("r19/w3: pressure is identity at exactly 20 m (mult 1.0, stamina 1.0, stress 0)",
            pr.o2DrainMult == 1.0f && pr.staminaCostMult == 1.0f
                  && pr.helmetStressCue01 == 0.0f && pr.excessDepthM == 0.0f);

      WaterPhysics.computePressure(reg, shallows, 30.0f, 0.0f, false, pr);
      check("r19/w3: 30 m -> o2DrainMult 2.2 (2.0 tier-2 base + 10 m excess x 0.02/m)",
            Math.abs(pr.o2DrainMult - (2.0f + 10.0f * 0.02f)) < 1.0e-4f);
      check("r19/w3: 30 m -> staminaCostMult 1.15 (1.0 + 10 m x 0.015/m)",
            Math.abs(pr.staminaCostMult - (1.0f + 10.0f * 0.015f)) < 1.0e-4f);
      check("r19/w3: 30 m -> helmet stress cue 0.25 (10 m excess / 40 m span)",
            Math.abs(pr.helmetStressCue01 - 0.25f) < 1.0e-4f);

      WaterPhysics.computePressure(reg, shallows, 30.0f, 25.0f, true, pr);
      check("r19/w3: a 25 m heavy-water buffer absorbs the whole excess (effectiveExcess 0)",
            pr.excessDepthM == 10.0f && pr.effectiveExcessDepthM == 0.0f);
      check("r19/w3: buffered + suppressed: the tier-2 step collapses to identity (mult 1.0, stress 0)",
            pr.o2DrainMult == 1.0f && pr.staminaCostMult == 1.0f && pr.helmetStressCue01 == 0.0f);
   }

   // ================================================================ F
   private static void heavyWaterChecks() {
      WaterOxygenAndTraversal.WaterOxygenController ctrl =
            new WaterOxygenAndTraversal.WaterOxygenController();
      boolean first = ctrl.tryConsumeHeavyWaterCell(25.0f, 60.0f);
      check("r19/w3: the first heavy-water cell consume succeeds (25 m buffer, 60 s)",
            first && ctrl.getActiveHeavyWaterBufferDepthM() == 25.0f);
      boolean reConsume = ctrl.tryConsumeHeavyWaterCell(25.0f, 60.0f);
      check("r19/w3: an equal-or-stronger re-consume is refused (the item is never destroyed)",
            !reConsume && ctrl.getActiveHeavyWaterBufferDepthM() == 25.0f);
      // drain the full 60 s at 20 TPS; poll so float drift cannot hide expiry
      int ticksUsed = 0;
      while (ctrl.getActiveHeavyWaterBufferDepthM() > 0.0f && ticksUsed < 1300) {
         ctrl.tickHeavyWaterBuffer(0.05f);
         ticksUsed++;
      }
      check("r19/w3: the buffer expires after 60 s (expired at tick " + ticksUsed
            + " of the 1200-tick window)",
            ctrl.getActiveHeavyWaterBufferDepthM() == 0.0f && ticksUsed >= 1180 && ticksUsed <= 1260);
      boolean afterExpiry = ctrl.tryConsumeHeavyWaterCell(25.0f, 60.0f);
      check("r19/w3: a fresh cell consumes again after expiry", afterExpiry);
   }

   // ================================================================ G
   /**
    * THE RECONCILIATION PIN: the engine's 10 s breath canon (air 200,
    * 1/tick headUnder, armour-INDEPENDENT — R18/W5) overrides A1's 20 s
    * default O2 economy. WaterRuntime PROJECTS the authoritative air into
    * A1's OxygenResult shape (40 units, 1 unit = 5 air ticks) — bare drain
    * 20 air/s = 4.0 units/s = 10 s of the 40-unit pool.
    */
   private static void o2ProjectionChecks(World w) {
      Player p = new Player(w);
      p.setPosition(5.5, 57.02, 5.5);
      p.air = 200; // the canon full breath
      WaterRuntime rt = new WaterRuntime();
      WaterRuntime.bind(rt);
      rt.tick(p);
      check("r19/w3: the pool player reads feet+head submerged",
            rt.feetSubmerged && rt.headSubmerged && p.inWater() && p.headUnder());
      check("r19/w3: the origin pool samples the default shallows (region idx 0, tier 0)",
            rt.regionIdx == 0 && rt.tier == WaterRegion.TIER_0_SHALLOWS);
      check("r19/w3: depthM > 0 under the live surface plane (" + fmt(rt.depthM) + " m)",
            rt.depthM > 0.0f);
      check("r19/w3: the static pool column derives STATE_STATIC_POOL for the runtime",
            rt.fluidState == WaterPhysics.STATE_STATIC_POOL);
      check("r19/w3: O2 units project the engine air 1:5 (air " + p.air + " -> "
            + fmt(rt.o2.o2Units) + " of " + fmt(rt.o2.maxO2Units) + " u)",
            rt.o2.o2Units == p.air / WaterRuntime.AIR_TICKS_PER_O2_UNIT
                  && rt.o2.maxO2Units == 40.0f);
      check("r19/w3: O2 projection = engine 10 s breath canon (engine-wins over A1 20 s default)",
            Math.abs(rt.o2.o2DrainPerSec - 4.0f) < 1.0e-4f
                  && Math.abs(rt.o2.o2SecondsRemaining - 10.0f) < 0.01f
                  && rt.o2.draining);
      // negative control: a dry player standing on the pad is not draining
      Player dry = new Player(w);
      dry.setPosition(14.5, 57.02, 14.5);
      rt.tick(dry);
      check("r19/w3: a dry player on the pad projects no drain (drainPerSec 0, depth 0)",
            !rt.feetSubmerged && !rt.headSubmerged && rt.depthM == 0.0f
                  && rt.o2.o2DrainPerSec == 0.0f && !rt.o2.draining);
   }

   // ================================================================ H
   private static void waterLungeChecks(World w) {
      WaterRuntime rt = new WaterRuntime();
      WaterRuntime.bind(rt);

      // -- bare rig: no dive caps; Q keeps its established dodge
      Player bare = new Player(w);
      bare.setPosition(5.5, 57.02, 5.5);
      rt.tick(bare);
      check("r19/w3: the bare pool rig carries no CAP_DIVE_3D_SWIM",
            (rt.caps & WaterOxygenAndTraversal.CAP_DIVE_3D_SWIM) == 0);
      boolean bareLunge = bare.actions.tryWaterLunge(bare, 0.0, -1.0);
      check("r19/w3: a bare rig cannot water-lunge (the request falls through)", !bareLunge);
      bare.stamina = 100.0F;
      boolean dodgeKept = bare.actions.tryDodge(bare, 0.0, -1.0);
      check("r19/w3: Q stays the dash-stroke dodge for a bare rig (Q preserved; R2/T3: directional dodge = DASH state)",
            dodgeKept && bare.actions.state() == PlayerActions.State.DASH);

      // -- 4-piece bathysphere through the LIVE armor registry (R18 pattern)
      Player diver = new Player(w);
      diver.setPosition(5.5, 57.02, 5.5);
      int worn = 0;
      try {
         bf.game.ArmorRegistry.registerArmor();
         for (bf.game.ArmorRegistry.Piece piece : bf.game.ArmorRegistry.all()) {
            if ("bathysphere".equals(piece.set) && !piece.broken
                  && diver.equipment.equip(piece.itemId)) {
               worn++;
            }
         }
      } catch (Throwable t) {
         check("r19/w3: the bathysphere equip threw: " + t, false);
      }
      int bathyPieces = diver.equipment.piecesOfSet("bathysphere");
      check("r19/w3: the bathysphere set equips 4+ pieces through the live armor registry ("
            + worn + " equips, " + bathyPieces + " worn)", bathyPieces >= 4);

      rt.tick(diver);
      check("r19/w3: 4pc bathysphere grants CAP_DIVE_3D_SWIM through the runtime",
            (rt.caps & WaterOxygenAndTraversal.CAP_DIVE_3D_SWIM) != 0);

      diver.stamina = 100.0F;
      float staminaBefore = diver.stamina;
      boolean lunged = diver.actions.tryWaterLunge(diver, 0.0, -1.0);
      check("r19/w3: the 4pc bathysphere water-lunge is accepted (state WATER_LUNGE)",
            lunged && diver.actions.state() == PlayerActions.State.WATER_LUNGE);
      check("r19/w3: the lunge costs exactly the A4 canon 18.0 stamina ("
            + fmt(diver.stamina) + " left)",
            diver.stamina == staminaBefore - Player.WATER_LUNGE_STAMINA);
      check("r19/w3: the lunge window is 8 ticks (" + diver.lungeTicks + ")",
            diver.lungeTicks == Player.WATER_LUNGE_TICKS);
      boolean reLunge = diver.actions.tryWaterLunge(diver, 0.0, -1.0);
      check("r19/w3: a second lunge inside the window is refused", !reLunge);

      diver.forward = diver.back = diver.left = diver.right = false;
      diver.jump = diver.sneak = false;
      int ticksBefore = diver.lungeTicks;
      diver.tick();
      check("r19/w3: lungeTicks counts down through player.tick() (" + ticksBefore
            + " -> " + diver.lungeTicks + ")",
            diver.lungeTicks == ticksBefore - 1);
   }

   // ================================================================ I
   private static void anchorUndertowChecks(World w) {
      WaterRuntime rt = new WaterRuntime();
      WaterRuntime.bind(rt);

      // -- Mag-Boot anchoring on the hull plate (block 180)
      w.setBlock(4, 56, 4, WaterRegion.BLOCK_RIVETED_HULL_PLATE, false);
      Player anchored = new Player(w);
      anchored.setPosition(4.5, 57.02, 4.5);
      anchored.magBoots = true;
      rt.tick(anchored);
      check("r19/w3: mag boots anchor on the riveted hull plate (180) in water",
            rt.magBootAnchored && rt.contactedBlockId == WaterRegion.BLOCK_RIVETED_HULL_PLATE
                  && (rt.caps & WaterOxygenAndTraversal.CAP_MAG_BOOT_ANCHOR) != 0
                  && (rt.caps & WaterOxygenAndTraversal.CAP_MAG_BOOT_EQUIPPED) != 0);
      check("r19/w3: the anchored rig reads a fully zeroed current field",
            rt.current.zeroedByMagBoot && rt.current.velX == 0.0f
                  && rt.current.velY == 0.0f && rt.current.velZ == 0.0f
                  && rt.current.horizontalSpeedMs == 0.0f);

      // the same boots on plain stone (3) do NOT anchor
      w.setBlock(4, 56, 4, 3, false);
      rt.tick(anchored);
      check("r19/w3: the same boots do NOT anchor on plain stone",
            !rt.magBootAnchored && !rt.current.zeroedByMagBoot);

      // -- fluid-state derivation over the real CA
      check("r19/w3: deriveFluidState — the static pool floor reads STATE_STATIC_POOL",
            WaterRuntime.deriveFluidState(w, 3, 57, 3) == WaterPhysics.STATE_STATIC_POOL);
      // a 1x1 water well walled by stone: flow 4, no open neighbour -> spreading
      w.setBlock(11, 57, 12, 3, false);
      w.setBlock(13, 57, 12, 3, false);
      w.setBlock(12, 57, 11, 3, false);
      w.setBlock(12, 57, 13, 3, false);
      w.setBlock(12, 57, 12, 9, true);
      w.chunk(0, 0).setFlow(12, 57, 12, 4);
      check("r19/w3: deriveFluidState — flow 4 enclosed by stone reads STATE_SPREADING_SHEET",
            WaterRuntime.deriveFluidState(w, 12, 57, 12) == WaterPhysics.STATE_SPREADING_SHEET);
      // flow 3 with one open (air) horizontal neighbour -> advective
      w.setBlock(10, 57, 3, 0, false);
      w.chunk(0, 0).setFlow(9, 57, 3, 3);
      check("r19/w3: deriveFluidState — flow 3 with an open neighbour reads STATE_ADVECTIVE_CURRENT",
            WaterRuntime.deriveFluidState(w, 9, 57, 3) == WaterPhysics.STATE_ADVECTIVE_CURRENT);

      // -- the draining column: water at y, air at y-1, feet in the water cell
      w.setBlock(8, 56, 8, 0, false);
      check("r19/w3: deriveFluidState — water over air reads STATE_DRAINING_FALL",
            WaterRuntime.deriveFluidState(w, 8, 57, 8) == WaterPhysics.STATE_DRAINING_FALL);
      Player drainer = new Player(w);
      drainer.setPosition(8.5, 57.02, 8.5);
      rt.tick(drainer);
      check("r19/w3: a diver over an air gap reads undertow through the runtime (velY "
            + fmt(rt.current.velY) + ")",
            rt.undertowActive && rt.current.velY < 0.0f
                  && (rt.caps & WaterOxygenAndTraversal.CAP_UNDERTOW_ACTIVE) != 0);
   }

   // ================================================================ J
   private static void audioDuckChecks() {
      HudImmersionState immersion = new HudImmersionState();
      HudAccessibility access = new HudAccessibility();
      HudSnapshot snap = new HudSnapshot();
      snap.headSubmerged = false;
      immersion.update(snap, access, 16.6f); // first frame initializes the edge detector
      check("r19/w3: no duck request is pending before any crossing",
            !immersion.hasPendingAudioDuck());
      snap.headSubmerged = true; // the crossing: the head goes under
      immersion.update(snap, access, 16.6f);
      check("r19/w3: a surface crossing raises exactly ONE pending duck request",
            immersion.hasPendingAudioDuck());
      float[] duck = new float[2];
      boolean first = immersion.consumeAudioDuckRequest(duck);
      boolean second = immersion.consumeAudioDuckRequest(duck);
      check("r19/w3: the duck request is one-shot (first consume true, second false)",
            first && !second);
      check("r19/w3: the request carries the canon 0.55 amount / 500 ms duration",
            duck[0] == HudImmersionState.SURFACE_DUCK_AMOUNT_01
                  && duck[1] == HudImmersionState.SURFACE_DUCK_DURATION_MS);
      // the AUDIO BUS executes the handoff (SilentBackend default — headless-safe)
      try {
         bf.audio.AudioBus bus = new bf.audio.AudioBus();
         bus.duck(0.55f, 500.0f);
         bus.duck(0.55f, 500.0f);
         check("r19/w3: AudioBus.duck accepts A7's request twice without throwing (single-owner handoff)",
               true);
      } catch (Throwable t) {
         check("r19/w3: AudioBus.duck threw headlessly: " + t, false);
      }
   }

   // ================================================================ K
   /** Mirrors A1's standalone gates (WaterA1ContractTest G-A1.2) — pure kernels. */
   private static void a1MirrorChecks() {
      WaterPhysics.BuoyancyResult buoy = new WaterPhysics.BuoyancyResult();
      WaterPhysics.computeBuoyancy(40.0f, 39.0f, 0.0f, WaterPhysics.DEFAULT_CAPSULE_HEIGHT_M,
            0.0, 0.0f, buoy);
      check("r19/w3: buoyancy submergedFraction stays in [0,1] (" + fmt(buoy.submergedFraction)
            + ")", buoy.submergedFraction >= 0.0f && buoy.submergedFraction <= 1.0f);

      WaterPhysics.computeBuoyancy(40.0f, 30.0f, 0.0f, WaterPhysics.DEFAULT_CAPSULE_HEIGHT_M,
            0.0, 0.0f, buoy);
      float expectedDeep = WaterPhysics.GRAVITY * (1.0f / WaterPhysics.NEUTRAL_SUBMERGED_FRAC)
            - WaterPhysics.GRAVITY;
      check("r19/w3: deep-submerged accel = -G + the full buoyant term (" + fmt(buoy.accelY)
            + " m/s^2, positive)", Math.abs(buoy.accelY - expectedDeep) < 1.0e-3f
                  && buoy.accelY > 0.0f);

      // G-A1.2 mirror: 3 m drop, 400 ticks @ dt 0.05 s, 20 TPS
      float surfaceY = 40.0f;
      float eqFeetY = surfaceY
            - WaterPhysics.NEUTRAL_SUBMERGED_FRAC * WaterPhysics.DEFAULT_CAPSULE_HEIGHT_M;
      float feetY = surfaceY + 3.0f;
      float velY = 0.0f;
      float maxOvershoot = 0.0f;
      for (int t = 0; t < 400; t++) {
         WaterPhysics.computeBuoyancy(surfaceY, feetY, velY,
               WaterPhysics.DEFAULT_CAPSULE_HEIGHT_M, t * 0.05, 0.0f, buoy);
         velY += buoy.accelY * 0.05f;
         feetY += velY * 0.05f;
         float belowEq = eqFeetY - feetY;
         if (belowEq > maxOvershoot) {
            maxOvershoot = belowEq;
         }
      }
      check("r19/w3: G-A1.2 mirror — a 3 m drop settles at the neutral equilibrium in 400 ticks (feet "
            + fmt(feetY) + " vs eq " + fmt(eqFeetY) + ")",
            Math.abs(feetY - eqFeetY) < 0.5f);
      check("r19/w3: G-A1.2 mirror — the settle overshoot below equilibrium < 1.0 m ("
            + fmt(maxOvershoot) + ")", maxOvershoot < 1.0f);

      float sinA = WaterPhysics.sinLut(0.3);
      float sinB = WaterPhysics.sinLut(0.3);
      check("r19/w3: sinLut is deterministic across repeated calls", sinA == sinB);
      check("r19/w3: cosLut(0.3) == sinLut(0.3 + PI/2) within 1e-5",
            Math.abs(WaterPhysics.cosLut(0.3) - WaterPhysics.sinLut(0.3 + Math.PI * 0.5)) < 1.0e-5);
   }
}
