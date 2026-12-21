package bf.water;

import bf.game.Blocks;
import bf.game.ItemRegistry;

/**
 * R19 W3 — the SINGLE seam between the live STRATA engine and Agent A1's
 * bf.water "place layer" (regions / currents / pressure / traversal caps).
 *
 * AUTHORITY RULINGS (engine-wins precedence, per the consolidated order §6):
 *
 *  - BREATH: the engine's {@code Player.air} (200 ticks, 1/tick while the head
 *    is under, armour-INDEPENDENT — R18/W5 pin "breath drains 1/tick headUnder
 *    (canon 10 s curve, armor-independent)") stays the single authoritative
 *    breath store. This runtime PROJECTS it into A1's OxygenResult shape
 *    (40 units, 1 unit = 5 air ticks) for the HUD / observe lane. It never
 *    mutates air and never deals damage (no second damage resolver, §5).
 *
 *  - RIG O2: the engine's armour-aware rig drain (bathysphere 4pc x0.5,
 *    2pc x0.75, SPEC-01) stays authoritative; the region pressure multiplier
 *    from {@link WaterPhysics#computePressure} MULTIPLIES it in Tier 2
 *    (> 20 m) only — a pure addition, no pinned value changes.
 *
 *  - AMBIENT DRIFT: HydroField owns the 0.20 m/s ambient circulation floor
 *    and the quadratic drag (g7.4 pins). This runtime does NOT re-apply the
 *    floor — A1's {@link WaterPhysics#computeCurrentField} is fed a zero
 *    ambient base so its output contains ONLY the region curl gyre, the
 *    undertow term, Hydro-Traction scaling and Mag-Boot anchoring.
 *
 *  - FLUID STATE: A1's FluidDirtyContract bit-packing (state/depth/azimuth)
 *    describes a sidecar that does not exist in the live tree (the flow byte
 *    is a 0..8 CA water level). Per §4 the bridge ADAPTS to the real fluid
 *    API: state is derived from {@code World.getFlowAt} + neighbour solidity,
 *    the azimuth path stays unused (documented, not silently wired).
 *
 *  - BUOYANCY: the engine's swim controller (auto-level, dive/ascend clamps,
 *    R14/R18 pins) owns vertical swim feel; A1's buoyancy kernel remains the
 *    reference math for the future boat/entity lane and is exercised by the
 *    standalone contract test.
 *
 * Law 7: per-tick work reuses caller-owned result structs; the registry memo
 * is primitive-keyed; no allocation on this path.
 */
public final class WaterRuntime {

    // ── Engine ⇄ A1 unit mapping ────────────────────────────────────────────
    /** 200 air ticks = 40 A1 O2 units (engine breath canon: 10 s). */
    public static final float AIR_TICKS_PER_O2_UNIT = 5.0F;
    /** Engine breath drain while head-under: 1 air tick per 20 TPS tick = 20/s. */
    public static final float AIR_DRAIN_TICKS_PER_SEC = 20.0F;
    /** Resulting bare drain in A1 units: 20 / 5 = 4.0 units/s (10 s of 40 u). */
    public static final float ENGINE_BARE_DRAIN_UNITS_PER_SEC =
            AIR_DRAIN_TICKS_PER_SEC / AIR_TICKS_PER_O2_UNIT;

    // ── PROPOSAL constants (non-canon, named + tunable — §4 protocol) ──────
    /**
     * PROPOSAL: vertical water velocity (m/s) fed to the current kernel while
     * the body cell sits over air/replaceable (a draining fall — spillway
     * chutes, sluice gates, siphons). Below A1's -0.6 m/s undertow threshold,
     * so draining columns read as undertow. No prior engine value exists.
     */
    public static final float UNDERTOW_FALL_VELOCITY_MS = -0.75F;
    /** PROPOSAL: per-tick blend toward the region current's horizontal target. */
    public static final float CURRENT_HORIZONTAL_BLEND = 0.08F;
    /** PROPOSAL: per-tick blend toward the undertow's vertical target. */
    public static final float CURRENT_VERTICAL_BLEND = 0.10F;
    /** m/s -> blocks-per-tick at 20 TPS (engine velocity unit). */
    public static final float MPS_TO_BLOCKS_PER_TICK = 0.05F;

    // ── R21 LOCAL RIVER FLOW (the "visibly flowing water must push me" fix) ──
    /** The region curl gyre above is a WATER-REGIONS.json field - it only
     * exists where a region defines one. The fluid CA's own height gradient
     * (the same neighbour-level difference the mesher bakes into the water
     * mesh's aFlowX/aFlowZ outflow direction) IS the visually flowing river:
     * every sloped channel pushes the swimmer downstream. Speed cap. */
    public static final float CA_FLOW_MAX_MS = 2.2F;
    /** Gradient (level units) to speed: mag 1 ~ a one-level drop across the
     * body cell -> 0.45 m/s; steep rapids (mag 4+) clamp at CA_FLOW_MAX_MS. */
    public static final float CA_FLOW_MS_PER_LEVEL = 0.45F;

    // ── Reused, caller-owned results (Law 7) ────────────────────────────────
    public final WaterPhysics.BuoyancyResult buoyancy = new WaterPhysics.BuoyancyResult();
    public final WaterPhysics.CurrentResult current = new WaterPhysics.CurrentResult();
    public final WaterPhysics.PressureResult pressure = new WaterPhysics.PressureResult();
    public final WaterOxygenAndTraversal.OxygenResult o2 =
            new WaterOxygenAndTraversal.OxygenResult();

    /** Heavy-water cell buffer state (consumable; no item ships yet). */
    public final WaterOxygenAndTraversal.WaterOxygenController controller =
            new WaterOxygenAndTraversal.WaterOxygenController();

    // ── Per-tick published state (read by Player, HUD, Observe) ─────────────
    public long simTicks;
    public int regionIdx;
    public int tier;
    public int caps;
    public float depthM;
    public float surfaceY;
    public boolean headSubmerged;
    public boolean feetSubmerged;
    public boolean magBootAnchored;
    public boolean undertowActive;
    public int fluidState;
    public int contactedBlockId;
    public int bathyspherePieces;
    public int vanguardSluicePieces;

    // ── R21: the live CA flow at the body cell (m/s; the visual river push) ──
    public float caFlowXMs;
    public float caFlowZMs;
    public float caFlowMagMs;

    // ── Registry (lazy, operator-overridable) ────────────────────────────────
    private WaterRegionRegistry registry;
    private boolean registryLoaded;
    private String registryWarning = "";

    // ── Static active binding (Observe/CombatClock engine pattern) ─────────
    private static volatile WaterRuntime active;

    public static void bind(WaterRuntime r) {
        active = r;
    }

    public static WaterRuntime active() {
        return active;
    }

    public WaterRegionRegistry registry() {
        ensureRegistry();
        return registry;
    }

    public String registryWarning() {
        ensureRegistry();
        return registryWarning;
    }

    private void ensureRegistry() {
        if (registryLoaded) {
            return;
        }
        registryLoaded = true;
        registry = new WaterRegionRegistry(WaterRegionRegistry.DEFAULT_CAPACITY);
        // Operator override first (A1's default load path), then the packaged
        // resource — both additive-safe with a SHALLOWS fallback.
        java.nio.file.Path local = java.nio.file.Path.of("data/water_regions.json");
        if (java.nio.file.Files.isRegularFile(local)) {
            try {
                registry.loadFromFile(local);
            } catch (RuntimeException var4) {
                registry.resetToDefaults();
                registryWarning = "local data/water_regions.json failed: " + var4;
            }
        } else {
            try {
                java.io.InputStream var0 = WaterRuntime.class
                        .getResourceAsStream("/data/water_regions.json");
                if (var0 != null) {
                    byte[] var1 = var0.readAllBytes();
                    var0.close();
                    registry.loadFromJson(new String(var1, java.nio.charset.StandardCharsets.UTF_8));
                } else {
                    registry.resetToDefaults();
                    registryWarning = "packaged /data/water_regions.json missing";
                }
            } catch (RuntimeException var2) {
                registry.resetToDefaults();
                registryWarning = "packaged water_regions.json failed: " + var2;
            } catch (java.io.IOException var3) {
                registry.resetToDefaults();
                registryWarning = "packaged water_regions.json unreadable";
            }
        }
        String var5 = registry.getLastLoadWarning();
        if (var5 != null && !var5.isEmpty()) {
            registryWarning = registryWarning.isEmpty() ? var5 : registryWarning + "; " + var5;
        }
        if (!registryWarning.isEmpty()) {
            System.out.println("[water] region registry: " + registryWarning
                    + " (regions=" + registry.getRegionCount() + ")");
        }
    }

    /** Deterministic reset for world reload / tests. */
    public void reset() {
        controller.heavyWaterRemainingSec = 0.0F;
        controller.heavyWaterBufferDepthM = 0.0F;
        regionIdx = 0;
        tier = 0;
        caps = 0;
        depthM = 0.0F;
        headSubmerged = false;
        feetSubmerged = false;
        undertowActive = false;
        if (registryLoaded) {
            registry.invalidateMemo();
        }
    }

    // ── The authoritative per-tick step (20 TPS, sim lane) ───────────────────
    // Called by Main once per sim tick BEFORE player.tick() so the player's
    // water branch reads THIS tick's currents. Also valid standalone in tests.
    public void tick(bf.entity.Player p) {
        bf.world.World w = p.world();
        if (w == null) {
            return;
        }
        ensureRegistry();

        int var6 = (int) Math.floor(p.x);
        int var7 = (int) Math.floor(p.z);
        this.feetSubmerged = p.inWater();
        this.headSubmerged = p.headUnder();

        // Region lookup through the primitive-keyed memo (zero alloc).
        this.regionIdx = registry.sampleRegion(p.x, p.y, p.z);

        // Live water column: scan up for the surface plane (the same
        // column-scan pattern as SectorDrawdownSystem.liveWaterSurface). Head
        // under -> scan from the eye cell; wading -> scan from the feet cell.
        if (this.feetSubmerged || this.headSubmerged) {
            float var8 = this.headSubmerged
                    ? (float) (p.y + (double) p.eyeH())
                    : (float) (p.y + 0.2);
            int var9 = this.headSubmerged
                    ? (int) Math.floor(p.y + (double) p.eyeH())
                    : (int) Math.floor(p.y + 0.2);
            this.surfaceY = surfaceYOf(w, var6, var9, var7);
            this.depthM = Math.max(0.0F, this.surfaceY - var8);
        } else {
            this.surfaceY = 0.0F;
            this.depthM = 0.0F;
        }

        this.tier = WaterRegion.effectiveTier(registry.maxTraversalTier[regionIdx], depthM);

        // Contacted block (under the feet) for the Mag-Boot anchor capability.
        this.contactedBlockId = w.getBlock(var6, (int) Math.floor(p.y - 0.1), var7);
        this.magBootAnchored = p.magBoots
                && (contactedBlockId == WaterRegion.BLOCK_RIVETED_HULL_PLATE
                        || contactedBlockId == WaterRegion.BLOCK_MAG_RAIL_PLATE);

        // Gear counts (single source: the live armor registry).
        this.bathyspherePieces = p.equipment != null ? p.equipment.piecesOfSet("bathysphere") : 0;
        this.vanguardSluicePieces = p.equipment != null ? p.equipment.piecesOfSet("vanguard_sluice") : 0;

        // Fluid state from the REAL CA (adapted per §4 — no phantom sidecar).
        int var10 = (int) Math.floor(p.y + 0.2);
        this.fluidState = deriveFluidState(w, var6, var10, var7);

        // Undertow candidate: a draining column (air/replaceable below).
        int var11 = w.getBlock(var6, var10 - 1, var7);
        boolean var12 = var11 == 0 || Blocks.replaceable(var11);
        float var13 = var12 ? UNDERTOW_FALL_VELOCITY_MS : 0.0F;

        // R21: LOCAL CA FLOW at the body cell - the same neighbour height
        // gradient the mesher bakes into the water mesh's outflow attribute
        // (Mesher.liquidCells), so what PUSHES the player is exactly what the
        // surface LOOKS like it is doing. Only while actually in water.
        if (this.feetSubmerged) {
            computeCaFlow(w, var6, var10, var7);
        } else {
            this.caFlowXMs = 0.0F;
            this.caFlowZMs = 0.0F;
            this.caFlowMagMs = 0.0F;
        }

        // Region current: curl gyre + undertow + Hydro-Traction + anchor
        // zeroing. Ambient base is ZERO — HydroField owns the drift floor.
        WaterPhysics.computeCurrentField(
                registry, regionIdx, fluidState, 0,
                0.0F, var13, 0.0F,
                p.x, p.z, (double) this.simTicks * MPS_TO_BLOCKS_PER_TICK,
                vanguardSluicePieces, magBootAnchored, current);
        this.simTicks++;
        this.undertowActive = current.undertowActive;
        // Mag-Boot anchoring zeroes the CA flow with the region field (the
        // anchor gate is applied where the two combine, in Player).
        if (this.magBootAnchored) {
            this.caFlowXMs = 0.0F;
            this.caFlowZMs = 0.0F;
            this.caFlowMagMs = 0.0F;
        }

        // Pressure (identity below 20 m; heavy-water cell buffers the excess).
        WaterPhysics.computePressure(
                registry, regionIdx, depthM,
                controller.getActiveHeavyWaterBufferDepthM(),
                controller.heavyWaterSuppressesTier2Step, pressure);
        controller.tickHeavyWaterBuffer(0.05F);

        // O2 projection of the authoritative engine breath (see class doc).
        boolean var14 = headSubmerged && p.air <= 0;
        o2.maxO2Units = WaterOxygenAndTraversal.WaterOxygenController.computeMaxO2Units(0);
        o2.o2Units = Math.max(0.0F, p.air / AIR_TICKS_PER_O2_UNIT);
        o2.draining = headSubmerged;
        o2.suffocating = var14;
        o2.suffocationHpDelta = 0.0F; // damage stays in Player.damage (Drown path)
        o2.o2DrainPerSec = headSubmerged
                ? ENGINE_BARE_DRAIN_UNITS_PER_SEC * pressure.o2DrainMult
                : 0.0F;
        o2.o2SecondsRemaining = o2.o2DrainPerSec > 0.0F
                ? o2.o2Units / o2.o2DrainPerSec
                : o2.o2Units / ENGINE_BARE_DRAIN_UNITS_PER_SEC;

        // C1 — the single allocation-free traversal capability query.
        this.caps = WaterOxygenAndTraversal.queryTraversalCapabilities(
                tier, 0, bathyspherePieces, vanguardSluicePieces,
                p.magBoots, contactedBlockId,
                "abyssal_lens".equals(ItemRegistry.relic(p.relicId)),
                controller.heavyWaterRemainingSec,
                undertowActive, pressure.helmetStressCue01,
                var14, false);
    }

    // ── Fluid state derivation from the live CA (allocation-free) ───────────
    public static int deriveFluidState(bf.world.World w, int bx, int by, int bz) {
        int var4 = w.getBlock(bx, by - 1, bz);
        if (var4 == 0 || Blocks.replaceable(var4)) {
            return WaterPhysics.STATE_DRAINING_FALL;
        }
        int var5 = w.getFlowAt(bx, by, bz);
        if (var5 > 0 && var5 < 8) {
            // Flowing level 1..7: advective when an open horizontal neighbour
            // exists, spreading otherwise.
            for (int var6 = 0; var6 < 4; var6++) {
                int var7 = bx + (var6 == 0 ? 1 : (var6 == 2 ? -1 : 0));
                int var8 = bz + (var6 == 1 ? 1 : (var6 == 3 ? -1 : 0));
                int var9 = w.getBlock(var7, by, var8);
                if (var9 == 0 || Blocks.replaceable(var9)) {
                    return WaterPhysics.STATE_ADVECTIVE_CURRENT;
                }
            }
            return WaterPhysics.STATE_SPREADING_SHEET;
        }
        return WaterPhysics.STATE_STATIC_POOL;
    }

    /** Column scan for the live water surface plane (1 block = 1 m). */
    public static float surfaceYOf(bf.world.World w, int bx, int fromY, int bz) {
        int var4 = Math.min(255, Math.max(0, fromY));
        int var5 = var4;
        for (int var6 = 0; var6 < 32 && w.getBlock(bx, var5, bz) == 9 && var5 < 255; var6++) {
            var5++;
        }
        // var5 now rests on the first non-water cell at/above the start cell;
        // the surface plane is the bottom face of that cell.
        return (float) var5;
    }

    // ── R21: the CA flow gradient ─────────────────────────────────────────
    /** Neighbour level in the mesher's units: same-liquid cells report their
     * flow level (8 for a full source), solid/occluding cells report the
     * local level as a wall, open cells report 0. Pure port of
     * Mesher.neighborLevel so physics and visuals cannot disagree. */
    private static float neighborLevel(bf.world.World w, int bx, int by, int bz, int liquidId, int ownLevel) {
        int b = w.getBlock(bx, by, bz);
        if (b == liquidId) {
            int f = w.getFlowAt(bx, by, bz);
            return f <= 0 ? 8.0F : (float) f;
        }
        if (b != 0 && (!Blocks.replaceable(b) || Blocks.liquid(b))) {
            return (float) ownLevel;
        }
        return 0.0F;
    }

    /** Measures the live outflow direction + speed at the body cell and
     * publishes it as m/s on caFlowXMs/caFlowZMs (allocation-free). */
    public void computeCaFlow(bf.world.World w, int bx, int by, int bz) {
        int liquid = w.getBlock(bx, by, bz);
        int own = w.getFlowAt(bx, by, bz);
        int ownLevel = own > 0 ? own : 8;
        if (liquid != 9) {
            // the body cell itself may be above the surface film - sample the
            // feet cell instead of drifting on air
            liquid = w.getBlock(bx, by - 1, bz);
            own = w.getFlowAt(bx, by - 1, bz);
            ownLevel = own > 0 ? own : 8;
            if (liquid != 9) {
                this.caFlowXMs = 0.0F;
                this.caFlowZMs = 0.0F;
                this.caFlowMagMs = 0.0F;
                return;
            }
            by--;
        }
        float gx = neighborLevel(w, bx - 1, by, bz, liquid, ownLevel)
                 - neighborLevel(w, bx + 1, by, bz, liquid, ownLevel);
        float gz = neighborLevel(w, bx, by, bz - 1, liquid, ownLevel)
                 - neighborLevel(w, bx, by, bz + 1, liquid, ownLevel);
        float mag = (float) Math.sqrt((double) (gx * gx + gz * gz));
        float speed = Math.min(CA_FLOW_MAX_MS, mag * CA_FLOW_MS_PER_LEVEL);
        if (mag > 1.0E-4F && speed > 0.02F) {
            this.caFlowXMs = gx / mag * speed;
            this.caFlowZMs = gz / mag * speed;
            this.caFlowMagMs = speed;
        } else {
            this.caFlowXMs = 0.0F;
            this.caFlowZMs = 0.0F;
            this.caFlowMagMs = 0.0F;
        }
    }
}
