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
    private int turbineId = -1, pylonId = -1;
    /** Phase 7: head-pressure SOURCES (hydro_turbine + waterwheel_gen). */
    private final Set<Integer> sourceIds = new HashSet<>();
    public float wattsPerHead = 45f;
    public float lossPerHop = 0.03f;
    public int maxHops = 24;

    public Map<String, MachineDef> machineDefs() { return machineDefs; }
    public MachineDef machineDef(int blockId) { return machineById.get(blockId); }
    public boolean isGridBlock(int id) { return id > 0 && gridBlocks.contains(id); }
    public int turbineId() { return turbineId; }
    public int pylonId() { return pylonId; }
    /** Phase 7: is this block a head-pressure source cell? */
    public boolean isSource(int id) { return id > 0 && sourceIds.contains(id); }

    private final Set<String> o_alwaysDraw = Set.of("floodlight_tower", "arc_brazier");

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
        for (String k : machineDefs.keySet()) {
            MachineDef d = machineDefs.get(k);
            d.blockId = BlockRegistry.get().id(k);
            if (o_alwaysDraw.contains(k)) d.alwaysDraw = true;
            if (d.blockId > 0) {
                machineById.put(d.blockId, d);
                gridBlocks.add(d.blockId);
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
    public boolean brownout;
    private double lastBrownoutToast = -10;

    /** 20 TPS tick: drain seeds (bounded), scan newly loaded chunks for grid
     *  blocks (save/load self-healing), prune dead cells, advance machines. */
    public void tick() {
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
        computeTelemetry();
    }

    /** Live grid telemetry from knownCells - always current, no solve needed. */
    private void computeTelemetry() {
        totalSupply = 0f;
        totalDemand = 0f;
        for (int[] c : knownCells.values()) {
            int id = world.getBlock(c[0], c[1], c[2]);
            if (sourceIds.contains(id)) {
                float head = world.fluid.getHeadPressure(c[0], c[1] + 1, c[2]);
                if (head > 0) totalSupply += head * wattsPerHead;
            } else {
                MachineDef md = machineById.get(id);
                if (md != null) {
                    MachineState st = machineState.get(key(c[0], c[1], c[2]));
                    if (st != null && (st.active != null || !st.inKey.isEmpty())) totalDemand += md.watts;
                    else if (md.alwaysDraw) totalDemand += md.watts;
                }
            }
        }
        brownout = totalSupply > 1e-3f && totalDemand > 1e-3f && totalSupply < totalDemand;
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
        if (c.powerLevel(lx, y, lz) != lvl) {
            c.setPowerLevel(lx, y, lz, lvl);
            c.markDirty();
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
            if (md == null || md.recipes.isEmpty()) {
                // machine gone: eject leftovers as items? keep simple: drop state
                it.remove();
                setCellPower(c[0], c[1], c[2], 0);
                continue;
            }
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
        return String.format("supply %.0fW  demand %.0fW  %s", totalSupply, totalDemand,
                brownout ? "BROWNOUT" : "nominal");
    }
}
