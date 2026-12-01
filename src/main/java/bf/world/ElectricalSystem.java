package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.game.ItemStack;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * STRATA Phase 4: hydroelectric + electrical grid ("Current").
 *
 * Event-driven like StructuralSystem - ZERO idle CPU when nothing changes.
 * World.setBlock enqueues seeds whenever a machine/conduit cell (or a
 * neighbor) changes; fluid mutations adjacent to machines wake the grid too
 * (a turbine's head pressure depends on the water column above it).
 *
 * Topology: 6-neighbor adjacency over machine cells (hydro_turbine,
 * relay_pylon, ore_crusher, thermal_smelter). Conduction hop range is
 * bounded; each hop loses lossPerHop of wattage (I2R).
 *
 * Sources: hydro_turbine -> watts = headPressure(1..32) * wattsPerHead.
 * Consumers: ore_crusher (240W), thermal_smelter (480W) while loaded.
 * Brownout: supply < demand -> machines throttle to supply/demand fraction.
 *
 * Per-cell load 0..15 is cached in Chunk.power (drives the visor lens
 * mode 1 heatmap + machine emissive pulse + processing speed).
 * Machine buffers (input/progress/output) live in machineState, keyed by
 * packed cell; right-click inserts recipe inputs, right-click-empty
 * extracts outputs. Finished goods eject as physical ItemEntities when the
 * player is close, or store in the output slot for extraction.
 */
public final class ElectricalSystem {

    /** Packed cell key: (x,y,z) -> long (public for diagnostics/tests). */
    public static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) ^ ((long) (z & 0x3FFFFFF) << 12) ^ (y & 0xFFF);
    }

    // ------------------------------------------------------------------ machine defs (machines.json)

    public static final class MachineDef {
        public final String key;
        public int blockId;
        public int watts;          // consumers: draw while working; sources: unused
        /** Phase 7: light fixtures (floodlight_tower, arc_brazier) draw
         *  CONSTANTLY while connected - they count toward demand even with
         *  no recipe buffer, so brownouts genuinely dim the lights. */
        public boolean alwaysDraw;
        public final List<Recipe> recipes = new ArrayList<>();
        MachineDef(String key) { this.key = key; this.blockId = -1; this.watts = 0; }
    }

    public static final class Recipe {
        public final String inKey, outKey;
        public final int inCount, outCount, ticks;
        Recipe(String inKey, int inCount, String outKey, int outCount, int ticks) {
            this.inKey = inKey; this.outKey = outKey;
            this.inCount = inCount; this.outCount = outCount; this.ticks = ticks;
        }
    }

    private final Map<String, MachineDef> machineDefs = new HashMap<>();
    /** block id -> machine def (machines only; pylon/turbine are not recipe machines). */
    private final Map<Integer, MachineDef> machineById = new HashMap<>();
    private final Set<Integer> gridBlocks = new HashSet<>();   // turbines + pylons + machines
    /** Stage D1 LIGHT LAW: grid-fed lamp blocks - machine blocks whose authored
     *  voxel light sits in the 12-15 band (floodlight_tower 15, arc_brazier 13).
     *  Their emission is power-gated by the grid: full while energized,
     *  0 while dark. Unpowered player lights (torch et al) are authored <= 7
     *  in blocks.json and are NOT gated (they cost nothing, they see nothing). */
    private final Set<Integer> gridLampIds = new HashSet<>();
    private int turbineId = -1, pylonId = -1;
    /** G3.4: camp transformer (raider generator source) + sentry turret ids. */
    public int campTransformerId = -1, campSentryTurretId = -1;
    /** G3.4: fixed watts each live camp transformer feeds its local network. */
    public float campTransformerWatts = 150f;
    /** Phase 7: head-pressure SOURCES (hydro_turbine + waterwheel_gen). */
    private final Set<Integer> sourceIds = new HashSet<>();
    public float wattsPerHead = 45f;
    public float lossPerHop = 0.03f;
    public int maxHops = 24;

    public Map<String, MachineDef> machineDefs() { return machineDefs; }
    public MachineDef machineDef(int blockId) { return machineById.get(blockId); }
    public boolean isGridBlock(int id) { return id > 0 && gridBlocks.contains(id); }
    /** Stage D1 LIGHT LAW: is this machine block a grid-fed lamp (12-15 band)? */
    public boolean isGridLamp(int id) { return id > 0 && gridLampIds.contains(id); }
    /** Stage D1 LIGHT LAW: is this cell energized right now (power band > 0)? */
    public boolean isCellEnergized(int x, int y, int z) { return powerAt(x, y, z) > 0.01f; }
    public int turbineId() { return turbineId; }
    public int pylonId() { return pylonId; }
    /** Phase 7: is this block a head-pressure source cell? */
    public boolean isSource(int id) { return id > 0 && sourceIds.contains(id); }

    private final Set<String> o_alwaysDraw = Set.of(
            "floodlight_tower", "arc_brazier", "oscilloscope_field_console");
    /** Sprint 3A: ESSENTIAL loads that survive a breaker trip (safety lighting
     *  + the diagnostic console you need DURING the brownout). */
    private static final Set<String> ESSENTIAL =
            Set.of("floodlight_tower", "arc_brazier", "oscilloscope_field_console");

    /** Sprint 3A: grid event listener (HUD/Oscilloscope notification bus). */
    public interface GridListener {
        /** The auto-breaker TRIPPED after 40 sustained brownout ticks. */
        default void onBreakerTripped(float supply, float demand) { }
        /** Manual breaker reset (command / transformer interaction). */
        default void onBreakerReset() { }
    }

    private GridListener gridListener;

    public void setGridListener(GridListener l) { this.gridListener = l; }

    /** Loads machines.json (id assignments happen after BlockRegistry.load). */
    public void loadDefs() throws Exception {
        String json;
        Path local = Path.of("machines.json");
        if (Files.exists(local)) json = Files.readString(local);
        else {
            try (InputStream in = ElectricalSystem.class.getResourceAsStream("/machines.json")) {
                if (in == null) throw new IllegalStateException("machines.json not found");
                json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        JsonObject root = new Gson().fromJson(json, JsonObject.class);
        machineDefs.clear(); machineById.clear(); gridBlocks.clear();
        JsonObject cfg = root.has("grid") ? root.getAsJsonObject("grid") : new JsonObject();
        wattsPerHead = cfg.has("wattsPerHead") ? cfg.get("wattsPerHead").getAsFloat() : 45f;
        lossPerHop = cfg.has("lossPerHop") ? cfg.get("lossPerHop").getAsFloat() : 0.03f;
        maxHops = cfg.has("maxHops") ? cfg.get("maxHops").getAsInt() : 24;

        JsonArray machines = root.has("machines") ? root.getAsJsonArray("machines") : new JsonArray();
        for (JsonElement e : machines) {
            JsonObject o = e.getAsJsonObject();
            String key = o.get("key").getAsString();
            MachineDef d = new MachineDef(key);
            if (o.has("power")) d.watts = o.get("power").getAsInt();
            if (o.has("recipes")) {
                for (JsonElement r : o.getAsJsonArray("recipes")) {
                    JsonObject ro = r.getAsJsonObject();
                    d.recipes.add(new Recipe(
                            ro.get("in").getAsString(),
                            ro.has("count") ? ro.get("count").getAsInt() : 1,
                            ro.get("out").getAsString(),
                            ro.has("outCount") ? ro.get("outCount").getAsInt() : 1,
                            ro.has("ticks") ? ro.get("ticks").getAsInt() : 60));
                }
            }
            machineDefs.put(key, d);
        }
        // resolve block ids
        gridLampIds.clear();
        for (String k : machineDefs.keySet()) {
            MachineDef d = machineDefs.get(k);
            d.blockId = BlockRegistry.get().id(k);
            if (o_alwaysDraw.contains(k)) d.alwaysDraw = true;
            if (d.blockId > 0) {
                machineById.put(d.blockId, d);
                gridBlocks.add(d.blockId);
                int lit = Blocks.light(d.blockId);
                if (lit >= 12 && lit <= 15) gridLampIds.add(d.blockId);
            }
        }
        turbineId = BlockRegistry.get().id("hydro_turbine");
        pylonId = BlockRegistry.get().id("relay_pylon");
        if (turbineId > 0) gridBlocks.add(turbineId);
        if (pylonId > 0) gridBlocks.add(pylonId);
        // Phase 7: waterwheel_gen is a second head-pressure source
        sourceIds.clear();
        if (turbineId > 0) sourceIds.add(turbineId);
        int waterwheel = BlockRegistry.get().id("waterwheel_gen");
        if (waterwheel > 0) { sourceIds.add(waterwheel); gridBlocks.add(waterwheel); }
        // Phase 8: the landmark waterwheel_generator block is the third
        // head-pressure source (Hydro Substation valve-vault turbine)
        int waterwheelGen = BlockRegistry.get().id("waterwheel_generator");
        if (waterwheelGen > 0) { sourceIds.add(waterwheelGen); gridBlocks.add(waterwheelGen); }
        // G3.4: the camp transformer box is the RAIDERS' on-site generator -
        // a fixed-watt source (150 W) that arms the camp's sentry turret
        // (120 W) and its floodlights. Break it and the defenses go dark.
        campTransformerId = BlockRegistry.get().id("camp_transformer_box");
        if (campTransformerId > 0) { sourceIds.add(campTransformerId); gridBlocks.add(campTransformerId); }
        campSentryTurretId = BlockRegistry.get().id("camp_sentry_turret");
        // PART 1: the Design Bridge electrical kit joins the GRID - grid_lamp
        // (powered light 14 vs grid_lamp_off light 0), buried_conduit (the
        // relay channel) and mag_rail_plate (draws while climbing) are grid
        // cells now: proximity wiring works like every machine.
        for (String k : new String[]{"grid_lamp", "grid_lamp_off", "charter_lamp",
                "buried_conduit", "mag_rail_plate"}) {
            int id = BlockRegistry.get().id(k);
            if (id > 0) {
                gridBlocks.add(id);
                if (k.equals("grid_lamp")) gridLampIds.add(id);
            }
        }
        gridLampOn = BlockRegistry.get().id("grid_lamp");
        gridLampOff = BlockRegistry.get().id("grid_lamp_off");
    }

    /** PART 1: the grid-lamp powered/unpowered block pair (Light Law: the
     *  powered state emits light 14; the unpowered state is dark metal). */
    int gridLampOn, gridLampOff;
    /** PART 1: lamp swap counter for this tick (telemetry + tests). */
    public int lampSwapsThisTick;

    /** PART 1: true when the powered/unpowered lamp pair resolved to these ids. */
    public boolean lampPair(int on, int off) { return gridLampOn == on && gridLampOff == off; }

    /**
     * PART 1: the POWERED vs UNPOWERED grid-lamp state swap. A grid_lamp
     * cell whose band drops to zero becomes grid_lamp_off (dark); a dark
     * grid_lamp_off that receives power relights as grid_lamp. Hysteresis at
     * 0.05 band; bounded to 4 swaps/tick so a blackout never storms the
     * relight queue.
     */
    private void tickLampStates() {
        lampSwapsThisTick = 0;
        if (gridLampOn <= 0 || gridLampOff <= 0) return;
        for (int[] c : knownCells.values()) {
            if (lampSwapsThisTick >= 4) return;
            int x = c[0], y = c[1], z = c[2];
            int id = world.getBlock(x, y, z);
            if (id != gridLampOn && id != gridLampOff) continue;
            float band = powerAt(x, y, z);
            if (id == gridLampOn && band < 0.05f) {
                world.setBlock(x, y, z, gridLampOff, true);
                lampSwapsThisTick++;
                System.out.println("[grid] lamp at " + x + "," + y + "," + z + " went DARK (no power)");
            } else if (id == gridLampOff && band >= 0.05f) {
                world.setBlock(x, y, z, gridLampOn, true);
                lampSwapsThisTick++;
                System.out.println("[grid] lamp at " + x + "," + y + "," + z + " RELIT (grid power restored)");
            }
        }
    }

    // ------------------------------------------------------------------ live machine state

    public static final class MachineState {
        public String inKey = "";        // pending input item key
        public int inCount;
        public String outKey = "";       // finished output awaiting extraction
        public int outCount;
        public int progress;             // ticks processed toward the active recipe
        public Recipe active;           // null = idle
        public int powerLevel;           // 0..15 while running
    }

    public final Map<Long, MachineState> machineState = new HashMap<>();
    /** Every live grid cell {x,y,z,blockId} discovered so far (renderer list +
     *  visor telemetry source). Self-heals on save/load via chunk scans. */
    public final Map<Long, int[]> knownCells = new HashMap<>();
    /** Chunk keys already scanned for grid blocks (bounded 4/tick in tick()). */
    private final Set<Long> scannedChunks = new HashSet<>();

    private final World world;
    private final Set<Long> pendingSeeds = new HashSet<>();

    public ElectricalSystem(World world) { this.world = world; }

    /** Grid cells within `radius` of (x,z) for the renderer (machine boxmodels). */
    public List<int[]> visibleMachines(double x, double z, double radius) {
        List<int[]> out = new ArrayList<>();
        for (int[] c : knownCells.values()) {
            double dx = c[0] + 0.5 - x, dz = c[2] + 0.5 - z;
            if (dx * dx + dz * dz <= radius * radius) out.add(c);
        }
        return out;
    }

    /** Enqueue a grid revalidation around a changed cell. */
    public void enqueueSeed(int x, int y, int z) {
        if (machineState.size() + pendingSeeds.size() > 4096) return;  // hard bound
        pendingSeeds.add(key(x, y, z));
    }

    // ------------------------------------------------------------------ solver

    /** Live telemetry for HUD/F3. */
    public float totalSupply, totalDemand;
    /** Stage D1 NIGHT DEBT: the watts the grid actually SERVES to loads (the
     *  Conservation of Night input). Aggregate min(supply, demand) while both
     *  are live - the I2R-adjusted delivered sum the solver computes; a shed
     *  grid (breaker tripped) delivers only what the essential loads draw. */
    public float totalDelivered;
    public boolean brownout;
    private double lastBrownoutToast = -10;

    // ---- Sprint 3A: scalar brownout auto-breaker ----
    /** Supply/demand ratio under which the breaker streak counts up. */
    public static final float BREAKER_RATIO = 0.60f;
    /** Consecutive brownout ticks (2.0 s at 20 TPS) before the breaker trips. */
    public static final int BREAKER_TICKS = 40;
    /** True while the grid breaker is TRIPPED (non-essential load shed). */
    public boolean breakerTripped;
    /** Current consecutive-tick brownout streak (diagnostics/tests). */
    public int brownoutStreak;
    /** Demand snapshot at the trip instant (telemetry line only). */
    private float shedDemandBefore;

    /** Manual breaker reset: clears the trip + re-solves every known cell. */
    public void resetBreaker() {
        if (!breakerTripped) { brownoutStreak = 0; return; }
        breakerTripped = false;
        brownoutStreak = 0;
        for (int[] c : knownCells.values()) enqueueSeed(c[0], c[1], c[2]);
        if (gridListener != null) gridListener.onBreakerReset();
    }

    // ---- GROUP 6: grid supply query + Overclock Surge (gear forge coupling) ----

    /** GROUP 6: live grid supply in watts (the Calibration Lathe tiers off this). */
    public float gridSupply() { return totalSupply; }

    /** GROUP 6: surge demand the Calibration Lathe is drawing right now
     *  (2.5x spike for 3 s); counts toward total demand in telemetry. */
    public float surgeDemand;
    /** GROUP 6: ticks left on the active surge (0 = none). */
    public int surgeTicks;

    /** GROUP 6: the Arc Calibration Lathe's Overclock Surge. Requests a
     *  `watts` spike: if the grid has no headroom the physical Auto-Breaker
     *  TRIPS immediately (the loud solenoid THUNK canon) and returns false;
     *  otherwise the surge holds for 60 ticks (3 s). */
    public boolean requestSurge(float watts) {
        if (totalSupply < watts) {
            if (!breakerTripped) tripBreaker();
            return false;
        }
        surgeDemand = watts;
        surgeTicks = SURGE_HOLD_TICKS;
        return true;
    }

    /** GROUP 6: surge hold duration (3 s at 20 TPS). */
    public static final int SURGE_HOLD_TICKS = 60;

    private void tripBreaker() {
        breakerTripped = true;
        shedDemandBefore = totalDemand;
        // shed non-essential machine load to restore grid stability
        for (int[] c : knownCells.values()) {
            MachineDef md = machineById.get(world.getBlock(c[0], c[1], c[2]));
            if (md != null && !ESSENTIAL.contains(md.key)) zeroPowerAt(c[0], c[1], c[2]);
        }
        if (gridListener != null) gridListener.onBreakerTripped(totalSupply, totalDemand);
    }

    /** True when this machine def is an essential (non-sheddable) load. */
    public boolean isEssential(MachineDef md) { return md != null && ESSENTIAL.contains(md.key); }

    /** 20 TPS tick: drain seeds (bounded), scan newly loaded chunks for grid
     *  blocks (save/load self-healing), prune dead cells, advance machines. */
    public void tick() {
        // Stage D1 FIX: the per-tick solve dedup must actually be per-TICK.
        // The shipped set was never cleared, so any network whose cell-set
        // hash was seen once could never be re-solved - removing and
        // replacing a turbine/source left that grid dead for the session.
        solvedNetworks.clear();
        // telemetry is recomputed from live knownCells at the END of the tick,
        // so any caller reading after tick() sees the current grid state even
        // on ticks where no network needed re-solving
        // scan up to 4 newly loaded chunks per tick for machines (restores the
        // grid + boxmodel visibility after a save/load without DB plumbing)
        int scans = 0;
        for (Chunk c : world.map.values()) {
            if (scans >= 4) break;
            long ck = Chunk.key(c.cx, c.cz);
            if (!scannedChunks.add(ck)) continue;
            scans++;
            boolean any = false;
            for (int i = 0; i < Chunk.SIZE; i++) {
                int id = c.blocks[i] & 0xFF;
                if (gridBlocks.contains(id)) {
                    int lx = i & 15, lz = (i >> 4) & 15, y = i >> 8;
                    pendingSeeds.add(key(c.cx * 16 + lx, y, c.cz * 16 + lz));
                    any = true;
                }
            }
            if (any) System.out.println("[grid] machines found in chunk " + c.cx + "," + c.cz);
        }
        if (!pendingSeeds.isEmpty()) {
            // bound work: recompute from each seed; networks re-merge naturally
            int budget = 32;
            Iterator<Long> it = pendingSeeds.iterator();
            while (it.hasNext() && budget-- > 0) {
                long k = it.next();
                it.remove();
                int[] c = unpack(k);
                revalidateNetworkAt(c[0], c[1], c[2]);
            }
        }
        // prune known cells that stopped being grid blocks
        Iterator<Map.Entry<Long, int[]>> kc = knownCells.entrySet().iterator();
        while (kc.hasNext()) {
            int[] c = kc.next().getValue();
            if (!isGridCell(c[0], c[1], c[2])) {
                kc.remove();
                zeroPowerAt(c[0], c[1], c[2]);
            }
        }
        advanceMachines();
        tickLampStates();
        // GROUP 6: the Overclock Surge drains after 3 s
        if (surgeTicks > 0 && --surgeTicks == 0) surgeDemand = 0f;
        computeTelemetry();
    }

    /** Live grid telemetry from knownCells - always current, no solve needed. */
    private void computeTelemetry() {
        totalSupply = 0f;
        totalDemand = surgeDemand;   // GROUP 6: the active Overclock Surge counts
        for (int[] c : knownCells.values()) {
            int id = world.getBlock(c[0], c[1], c[2]);
            if (sourceIds.contains(id)) {
                // G3.4/G6: the camp transformer is a fixed-watt on-site
                // generator (no water head) - telemetry must count it the
                // same way solveNetwork does, or the Calibration Lathe tiers
                // off a supply the grid actually delivers.
                if (id == campTransformerId) {
                    totalSupply += campTransformerWatts;
                } else {
                    float head = world.fluid.getHeadPressure(c[0], c[1] + 1, c[2]);
                    if (head > 0) totalSupply += head * wattsPerHead;
                }
            } else {
                MachineDef md = machineById.get(id);
                if (md != null) {
                    if (breakerTripped && !ESSENTIAL.contains(md.key)) continue;   // shed load draws nothing
                    MachineState st = machineState.get(key(c[0], c[1], c[2]));
                    if (st != null && (st.active != null || !st.inKey.isEmpty())) totalDemand += md.watts;
                    else if (md.alwaysDraw) totalDemand += md.watts;
                }
            }
        }
        brownout = totalSupply > 1e-3f && totalDemand > 1e-3f && totalSupply < totalDemand && !breakerTripped;
        // Stage D1 NIGHT DEBT: delivered = the watts actually served
        totalDelivered = (totalSupply > 1e-3f && totalDemand > 1e-3f)
                ? Math.min(totalSupply, totalDemand) : 0f;
        // ---- Sprint 3A: scalar brownout auto-breaker ----
        // a supply/demand ratio < 0.60 held for 40 consecutive ticks trips the
        // grid breaker (shedding non-essential load; HUD/Oscilloscope notify;
        // manual reset via /breaker reset or the transformer interaction).
        float ratio = totalDemand > 1e-3f ? totalSupply / totalDemand : 1f;
        if (!breakerTripped && totalDemand > 1e-3f && ratio < BREAKER_RATIO) {
            if (++brownoutStreak >= BREAKER_TICKS) tripBreaker();
        } else {
            brownoutStreak = 0;
        }
    }

    private static int[] unpack(long k) {
        int x = (int) (k >> 38) & 0x3FFFFFF, z = (int) (k >> 12) & 0x3FFFFFF, y = (int) k & 0xFFF;
        return new int[]{x, y, z};
    }

    /** BFS the connected grid component containing (x,y,z) and re-solve it. */
    private void revalidateNetworkAt(int x, int y, int z) {
        // find any grid cell at/around the seed
        List<int[]> cells = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        if (isGridCell(x, y, z)) queue.add(new int[]{x, y, z});
        else for (int[] d : NEIGHBORS) if (isGridCell(x + d[0], y + d[1], z + d[2]))
            queue.add(new int[]{x + d[0], y + d[1], z + d[2]});
        if (queue.isEmpty()) {
            // the seed may be where a machine was REMOVED: zero the cell + heal neighbors
            zeroPowerAt(x, y, z);
            for (int[] d : NEIGHBORS) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (isGridCell(nx, ny, nz)) revalidateNetworkAt(nx, ny, nz);   // rare, bounded by removals
            }
            return;
        }
        while (!queue.isEmpty() && cells.size() < 512) {
            int[] c = queue.poll();
            long k = key(c[0], c[1], c[2]);
            if (!seen.add(k)) continue;
            cells.add(c);
            for (int[] d : NEIGHBORS) {
                int nx = c[0] + d[0], ny = c[1] + d[1], nz = c[2] + d[2];
                if (isGridCell(nx, ny, nz) && !seen.contains(key(nx, ny, nz)))
                    queue.add(new int[]{nx, ny, nz});
            }
        }
        // dedupe: multiple seeds commonly hit the SAME network in one tick -
        // solving it once keeps the telemetry exact (no double-counted watts)
        long hash = 0;
        for (int[] c : cells) hash ^= key(c[0], c[1], c[2]) * 0x9E3779B97F4A7C15L;
        if (!solvedNetworks.add(hash)) return;
        solveNetwork(cells);
    }

    /** Networks already solved this tick (XOR-hash of the cell set). */
    private final Set<Long> solvedNetworks = new HashSet<>();

    private static final int[][] NEIGHBORS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private boolean isGridCell(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        return id > 0 && gridBlocks.contains(id);
    }

    /** Solve one connected component: supply (turbines, with hop loss), demand, per-cell load. */
    private void solveNetwork(List<int[]> cells) {
        Set<Long> member = new HashSet<>(cells.size() * 2);
        for (int[] c : cells) member.add(key(c[0], c[1], c[2]));
        // per-cell hop distance from the nearest turbine (BFS from all turbines at once)
        Map<Long, Integer> hops = new HashMap<>();
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        float supply = 0f;
        for (int[] c : cells) {
            int cid = world.getBlock(c[0], c[1], c[2]);
            if (sourceIds.contains(cid)) {
                // G3.4: camp transformer = fixed-watt on-site generator (no
                // water head needed); every other source is head-pressure.
                if (cid == campTransformerId) {
                    supply += campTransformerWatts;
                    hops.put(key(c[0], c[1], c[2]), 0);
                    queue.add(c);
                    continue;
                }
                float head = world.fluid.getHeadPressure(c[0], c[1] + 1, c[2]);
                if (head > 0) {
                    supply += head * wattsPerHead;
                    hops.put(key(c[0], c[1], c[2]), 0);
                    queue.add(c);
                }
            }
        }
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            int h = hops.get(key(c[0], c[1], c[2]));
            for (int[] d : NEIGHBORS) {
                int nx = c[0] + d[0], ny = c[1] + d[1], nz = c[2] + d[2];
                long k = key(nx, ny, nz);
                if (hops.containsKey(k) || !member.contains(k)) continue;
                hops.put(k, h + 1);
                queue.add(new int[]{nx, ny, nz});
            }
        }

        // demand + per-machine effective watts (I2R hop loss applies to the
        // SUPPLY arriving at the machine; demand is the machine's raw draw)
        float demand = 0f;
        Map<Long, Float> effWatts = new HashMap<>();
        for (int[] c : cells) {
            int id = world.getBlock(c[0], c[1], c[2]);
            MachineDef md = machineById.get(id);
            if (md == null) continue;
            MachineState st = machineState.computeIfAbsent(key(c[0], c[1], c[2]), k -> new MachineState());
            if (st.active != null || !st.inKey.isEmpty() || md.alwaysDraw) {
                Integer h = hops.get(key(c[0], c[1], c[2]));
                float w = (h != null) ? md.watts * (float) Math.pow(1f - lossPerHop, h) : 0f;
                effWatts.put(key(c[0], c[1], c[2]), w);
                demand += md.watts;   // brownout math: raw draw vs delivered supply
            }
        }

        float ratio = demand > 1e-3f ? Math.min(1f, supply / demand) : (supply > 0 ? 1f : 0f);
        boolean powered = supply > 1e-3f;
        brownout = powered && ratio < 0.999f;

        // per-cell load 0..15 into the chunk cache; remesh only on band change
        for (int[] c : cells) {
            int x = c[0], y = c[1], z = c[2];
            knownCells.put(key(x, y, z), new int[]{x, y, z, world.getBlock(x, y, z)});
            int lvl;
            int id = world.getBlock(x, y, z);
            if (sourceIds.contains(id)) {
                lvl = powered ? 15 : 0;
            } else if (id == pylonId) {
                Integer h = hops.get(key(x, y, z));
                if (h == null) lvl = 0;
                else if (demand > 1e-3f) lvl = Math.round(15f * Math.min(1f, ratio));
                else lvl = Math.round(15f * (float) Math.pow(1f - lossPerHop, h)); // idle carrying voltage
            } else {
                Integer h = hops.get(key(x, y, z));
                lvl = (h != null && powered) ? Math.max(1, Math.round(15f * Math.min(1f, ratio))) : 0;
            }
            setCellPower(x, y, z, lvl);
        }
        // zero power on machine cells that lost connection? handled by cell loop above.

        // telemetry: aggregates across every network solved this tick
        this.totalSupply += supply;
        this.totalDemand += demand;
        netRatio = Math.min(netRatio, ratio);
    }

    private float netRatio = 1f;

    private void setCellPower(int x, int y, int z, int lvl) {
        Chunk c = world.chunkAt(x, z);
        if (c == null) return;
        int lx = x - c.cx * 16, lz = z - c.cz * 16;
        int was = c.powerLevel(lx, y, lz);
        if (was != lvl) {
            c.setPowerLevel(lx, y, lz, lvl);
            c.markDirty();
            // Stage D1 LIGHT LAW: a grid-fed lamp's voxel emission is gated by
            // its power band. When the cell crosses the energized boundary the
            // light BFS must re-propagate from that cell (12-15 on, 0 off) -
            // enqueue a relight seed so the world darkens/brightens live.
            if ((was == 0) != (lvl == 0)) {
                int id = world.getBlock(x, y, z);
                if (isGridLamp(id)) world.enqueueRelight(x, y, z);
            }
        } else {
            c.setPowerLevel(lx, y, lz, lvl);
        }
    }

    private void zeroPowerAt(int x, int y, int z) {
        setCellPower(x, y, z, 0);
    }

    /** Cached load ratio 0..1 for the mesher + visor. */
    public float powerAt(int x, int y, int z) {
        Chunk c = world.chunkAt(x, z);
        if (c == null) return 0f;
        return c.powerLevel(x - c.cx * 16, y, z - c.cz * 16) / 15f;
    }

    // ------------------------------------------------------------------ machine processing

    /** Advances every machine with a live buffer (called from tick()). */
    private void advanceMachines() {
        Iterator<Map.Entry<Long, MachineState>> it = machineState.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, MachineState> e = it.next();
            MachineState st = e.getValue();
            int[] c = unpack(e.getKey());
            int id = world.getBlock(c[0], c[1], c[2]);
            MachineDef md = machineById.get(id);
            if (md == null) {
                // machine GONE: drop state + zero the dead cell
                it.remove();
                setCellPower(c[0], c[1], c[2], 0);
                continue;
            }
            if (md.recipes.isEmpty()) continue;   // Stage D1 FIX: recipe-less
            // always-draw fixtures (floodlight_tower / arc_brazier /
            // oscilloscope_field_console / waterwheel_generator) hold their
            // power band + buffer state - the shipped advanceMachines dropped
            // them EVERY tick after the solve, zeroing the lamp power cells
            // (grid-fed lamps rendered dark after the first tick forever).
            // start a job when input matches a recipe
            if (st.active == null && !st.inKey.isEmpty()) {
                for (Recipe r : md.recipes) {
                    if (r.inKey.equals(st.inKey) && st.inCount >= r.inCount) {
                        st.active = r;
                        st.progress = 0;
                        break;
                    }
                }
            }
            if (st.active != null) {
                Chunk ch = world.chunkAt(c[0], c[2]);
                int lvl = ch != null ? ch.powerLevel(c[0] - ch.cx * 16, c[1], c[2] - ch.cz * 16) : 0;
                if (lvl > 0) {
                    // processing speed scales with power level (brownout = slower)
                    st.progress += Math.max(1, (int) Math.round(lvl / 8f));
                    if (st.progress >= st.active.ticks) {
                        st.outKey = st.active.outKey;
                        st.outCount += st.active.outCount;
                        st.inCount -= st.active.inCount;
                        if (st.inCount <= 0) st.inKey = "";
                        st.active = null;
                        st.progress = 0;
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ interaction (right-click)

    /** Phase 5 v4 persistence: snapshot every live machine buffer for SaveManager. */
    public List<bf.world.save.SaveManager.MachineRow> machineRows() {
        List<bf.world.save.SaveManager.MachineRow> out = new ArrayList<>(machineState.size());
        for (Map.Entry<Long, MachineState> e : machineState.entrySet()) {
            int[] c = unpack(e.getKey());
            MachineState st = e.getValue();
            out.add(new bf.world.save.SaveManager.MachineRow(c[0], c[1], c[2],
                    st.inKey, st.inCount, st.outKey, st.outCount, st.progress));
        }
        return out;
    }

    /** Phase 5 v4 persistence: restore machine buffers after /load. The chunk
     *  scan self-heals knownCells + power bands on the next ticks; restoring
     *  the buffers here means in-flight recipes resume exactly where they
     *  stopped (progress survives the reload). */
    public void restoreMachines(List<bf.world.save.SaveManager.MachineRow> rows) {
        if (rows == null) return;
        for (bf.world.save.SaveManager.MachineRow r : rows) {
            MachineState st = machineState.computeIfAbsent(key(r.x, r.y, r.z), k -> new MachineState());
            st.inKey = r.inKey;
            st.inCount = r.inCount;
            st.outKey = r.outKey;
            st.outCount = r.outCount;
            // progress only applies while a recipe is running; advanceMachines
            // re-arms st.active from (inKey, inCount) on the next tick and the
            // stored progress carries over so a mid-smelt reload resumes.
            if (r.progress > 0 && !st.inKey.isEmpty()) st.progress = r.progress;
            enqueueSeed(r.x, r.y, r.z);   // wake the grid so demand re-solves
        }
        if (!rows.isEmpty())
            System.out.println("[grid] restored " + rows.size() + " machine buffer(s) from save");
    }

    /** Right-click a machine cell with the held item id: inserts `count` units
     *  when the id matches a recipe input (whole-stack load, one gesture).
     *  Loading wakes the grid: the machine's draw changes the network solve. */
    public boolean tryInsert(int x, int y, int z, int itemId, int count) {
        int id = world.getBlock(x, y, z);
        MachineDef md = machineById.get(id);
        if (md == null || itemId <= 0 || count <= 0) return false;
        String key = ItemRegistry.get().key(itemId);
        if (key == null || key.isEmpty()) return false;
        for (Recipe r : md.recipes) {
            if (r.inKey.equals(key)) {
                MachineState st = machineState.computeIfAbsent(key(x, y, z), k -> new MachineState());
                if (!st.inKey.isEmpty() && !st.inKey.equals(key)) return false;
                st.inKey = key;
                st.inCount += count;
                enqueueSeed(x, y, z);   // demand changed -> re-solve the network
                return true;
            }
        }
        return false;
    }

    /** Right-click a machine cell with an empty hand: extract finished output (0..count). */
    public ItemStack tryExtract(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        MachineDef md = machineById.get(id);
        if (md == null) return null;
        MachineState st = machineState.get(key(x, y, z));
        if (st == null || st.outKey.isEmpty() || st.outCount <= 0) return null;
        // capture the output key BEFORE the count math clears it
        String outKey = st.outKey;
        int n = Math.min(st.outCount, ItemRegistry.maxStack(ItemRegistry.get().resolve(outKey)));
        st.outCount -= n;
        if (st.outCount <= 0) st.outKey = "";
        int iid = ItemRegistry.get().resolve(outKey);
        return iid > 0 ? new ItemStack(iid, n) : null;
    }

    /** Machine status line for toasts / /power. */
    public String status(int x, int y, int z) {
        MachineState st = machineState.get(key(x, y, z));
        if (st == null) return "idle";
        StringBuilder sb = new StringBuilder();
        if (st.active != null) sb.append("WORKING ").append(st.progress).append('/').append(st.active.ticks);
        else if (!st.inKey.isEmpty()) sb.append("LOADED ").append(st.inKey).append(' ').append(st.inCount);
        else sb.append("idle");
        if (!st.outKey.isEmpty() && st.outCount > 0) sb.append("  OUT ").append(st.outKey).append(' ').append(st.outCount);
        return sb.toString();
    }

    /** Grid telemetry line. */
    public String telemetry() {
        if (totalSupply <= 0 && totalDemand <= 0) return "grid dead";
        if (breakerTripped) return String.format(
                "supply %.0fW  demand %.0fW (shed from %.0fW)  BREAKER TRIPPED - /breaker reset",
                totalSupply, totalDemand, shedDemandBefore);
        return String.format("supply %.0fW  demand %.0fW  delivered %.0fW  %s  ratio %.2f", totalSupply, totalDemand,
                totalDelivered, brownout ? "BROWNOUT (" + brownoutStreak + ")" : "nominal",
                totalDemand > 1e-3f ? totalSupply / totalDemand : 1f);
    }
}
