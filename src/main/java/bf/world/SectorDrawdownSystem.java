package bf.world;

import bf.game.Blocks;
import bf.game.RegionSectorState;
import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * STRATA Stage C1 -> D1: the ANIMATED SECTOR DRAWDOWN + the deterministic
 * staged RESERVOIRS.
 *
 * Stage C1 (unchanged behavior): a ledger listener enqueues a drain on every
 * {@code sector.<ID>.waterLevel} write; {@code tick()} sinks the surface ONE
 * CELL PER COLUMN PER TICK through {@code World.setBlock} (relight + remesh +
 * fluid wake fire) until a full sweep runs dry. {@code WorldGen}'s
 * WaterPlane provider floods chunks generated AFTER a drain to the drained
 * level.
 *
 * Stage D1 (v5.2 §3.5 - the drawdown is AUTHORED, never simulated):
 *  - Named {@link Reservoir} definitions (worldgen/reservoirs.json) with an
 *    explicit AABB footprint and authored stage heights (62 -> 50 -> 39 -> 28
 *    for the West Valve trench), keyed {@code reservoir.<id>.stage} in the
 *    ledger. A stage write enqueues a bounded, budgeted drain of the
 *    footprint; {@code sector.<ID>.waterLevel} writes keep their legacy
 *    sector-wide path (milestone-5 back-compat stays green);
 *  - the cellular-automaton {@code FluidSystem} wakes and propagation are
 *    DISABLED strictly inside an active Reservoir's AABB - draining a canyon
 *    never triggers a CA fluid storm (the CA keeps handling local water);
 *  - a strict per-tick chunk + block-edit budget
 *    ({@link #maxChunksPerTick} / {@link #maxBlockEditsPerTick}) keeps the
 *    animation smooth without frame spikes;
 *  - entity safety: a drain only ever REMOVES WATER CELLS (never solids),
 *    so players/mobs standing or swimming inside a draining Reservoir can
 *    never clip or fall through newly exposed solid floor layers;
 *  - mid-drain persistence: {@code configure()} scans the footprint for the
 *    live water surface and RESUMES the drain toward the ledger stage
 *    deterministically - no phantom water sheets, no stalling cursor.
 */
public final class SectorDrawdownSystem {

    // ------------------------------------------------------------------ reservoirs (Stage D1)

    /** One named reservoir: an AABB footprint + authored stage heights. */
    public static final class Reservoir {
        public String id = "";
        /** Optional owning sector id (documentation + water-plane back-compat). */
        public String sector = "";
        public int minX, maxX, minZ, maxZ;
        public int[] stageHeights = {62, 50, 39, 28};
        /** True while a drain of this reservoir is animating (CA suppressed). */
        boolean draining;

        public boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        public int stageCount() { return stageHeights.length; }

        /** Stage height for an index (clamped), or -1 when the index is invalid. */
        public int stageHeight(int stage) {
            if (stage < 0 || stage >= stageHeights.length) return -1;
            return stageHeights[stage];
        }

        @Override public String toString() { return id + " [" + minX + ".." + maxX + " x " + minZ + ".." + maxZ + "]"; }
    }

    /** The loaded named reservoirs (worldgen/reservoirs.json + addReservoir). */
    private final List<Reservoir> reservoirs = new ArrayList<>();
    /** Active reservoir drains: id -> {cursorY, targetY}. */
    private final Map<String, int[]> reservoirDrains = new HashMap<>();
    /** Live per-reservoir stage index view (ledger is the authority). */
    private final Map<String, Integer> reservoirStage = new HashMap<>();

    /** Strict per-tick block-edit budget across every drain (frame-spike guard). */
    public int maxBlockEditsPerTick = 4096;
    /** Block edits performed this tick (telemetry + tests). */
    public int editsThisTick;

    // ------------------------------------------------------------------ sector drains (Stage C1, unchanged)

    /** One active drain: {startLevel, targetLevel}. */
    private final Map<String, int[]> draining = new HashMap<>();
    /** Live plane per sector (animation cursor; configure() seeds it from the
     *  ledger override, the listener animates it toward new targets). */
    private final Map<String, Integer> current = new HashMap<>();
    private final World world;
    private RegionSectorState sectors;
    private StrataLayout layout;
    private WorldStateLedger ledger;

    /** Max member chunks processed per tick (bounded work per frame). */
    public int maxChunksPerTick = 16;

    public SectorDrawdownSystem(World world) { this.world = world; }

    /** Telemetry: total water cells removed by the animation. */
    public long removedCells;

    /** Stage-C/D wiring: sector state + ledger access + change listeners. */
    public void configure(RegionSectorState sectors, StrataLayout layout, WorldStateLedger ledger) {
        this.sectors = sectors;
        this.layout = layout;
        this.ledger = ledger;
        loadReservoirs();
        if (ledger == null) return;
        // restored saves: honour persisted overrides with NO animation (the
        // plane is already where the ledger left it)
        for (RegionSectorState.Sector s : sectors.all()) {
            Integer o = sectors.waterLevelOverride(ledger, s.id);
            current.put(s.id, o != null ? o : s.waterLevelDefault);
            if (o != null && o < s.waterLevelDefault)
                draining.put(s.id, new int[]{o, o});          // already at target
        }
        ledger.addListener((k, t, v, s) -> {
            if (k.startsWith("sector.") && k.endsWith(".waterLevel")) {
                String id = k.substring("sector.".length(), k.length() - ".waterLevel".length());
                int target = (int) v;
                RegionSectorState.Sector sec = sectors.sector(id);
                if (sec == null) return;
                // IMPORTANT: the milestone writes the override BEFORE this listener
                // runs, so the previous plane must come from the ANIMATION cursor -
                // never from the (already-new) ledger override.
                int cur = current.getOrDefault(id, sec.waterLevelDefault);
                if (target != cur) draining.put(id, new int[]{cur, target});
            } else if (k.startsWith("reservoir.") && k.endsWith(".stage")) {
                // ---- Stage D1: a reservoir stage write enqueues the bounded
                //      staged drain of its footprint
                String id = k.substring("reservoir.".length(), k.length() - ".stage".length());
                int stage = (int) v;
                Reservoir r = reservoir(id);
                if (r != null) enqueueReservoirStage(r, stage);
            }
        });
        // ---- Stage D1 mid-drain persistence: resume any reservoir whose
        //      live water surface sits above its persisted stage target
        //      (deterministic self-heal - no phantom sheets, no stalling)
        reconcileReservoirs();
    }

    // ------------------------------------------------------------------ reservoir API

    /** The reservoir with this id, or null. */
    public Reservoir reservoir(String id) {
        for (Reservoir r : reservoirs) if (r.id.equals(id)) return r;
        return null;
    }

    /** All loaded reservoirs (tests + telemetry). */
    public List<Reservoir> reservoirs() { return reservoirs; }

    /** Registers a runtime reservoir (tests stamp isolated test reservoirs). */
    public void addReservoir(Reservoir r) {
        if (reservoir(r.id) == null) reservoirs.add(r);
    }

    /** Loads worldgen/reservoirs.json (the shipped named reservoirs). */
    private void loadReservoirs() {
        try (InputStream in = SectorDrawdownSystem.class.getResourceAsStream("/worldgen/reservoirs.json")) {
            if (in == null) return;    // no shipped reservoirs: pure sector mode
            JsonObject root = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            if (!root.has("reservoirs")) return;
            for (JsonElement el : root.getAsJsonArray("reservoirs")) {
                JsonObject o = el.getAsJsonObject();
                Reservoir r = new Reservoir();
                r.id = o.get("id").getAsString();
                if (o.has("sector")) r.sector = o.get("sector").getAsString();
                JsonObject fp = o.getAsJsonObject("footprint");
                r.minX = fp.get("minX").getAsInt();
                r.maxX = fp.get("maxX").getAsInt();
                r.minZ = fp.get("minZ").getAsInt();
                r.maxZ = fp.get("maxZ").getAsInt();
                if (o.has("stageHeights")) {
                    var arr = o.getAsJsonArray("stageHeights");
                    r.stageHeights = new int[arr.size()];
                    for (int i = 0; i < arr.size(); i++) r.stageHeights[i] = arr.get(i).getAsInt();
                }
                addReservoir(r);
            }
            System.out.println("[reservoir] " + reservoirs.size() + " named reservoir(s) loaded");
        } catch (Exception e) {
            System.err.println("[reservoir] reservoirs.json failed: " + e);
        }
    }

    /** Ledger stage key for a reservoir. */
    public static String stageKey(Reservoir r) { return "reservoir." + r.id + ".stage"; }

    /** The persisted stage index of a reservoir (ledger authority). */
    public int reservoirStage(Reservoir r) {
        return reservoirStage.getOrDefault(r.id, ledger != null ? ledger.getInt(stageKey(r), 0) : 0);
    }

    /** True when (x,z) sits inside a reservoir that is actively draining -
     *  the FluidSystem CA suppresses wakes/propagation strictly inside it. */
    public boolean caSuppressed(int x, int z) {
        for (Reservoir r : reservoirs)
            if (r.draining && r.contains(x, z)) return true;
        return false;
    }

    /** The effective water plane at a column: the RESERVOIR stage plane when
     *  inside a footprint with a persisted stage > 0, else the sector rule.
     *  Main's WorldGen WaterPlane provider consults this so chunks generated
     *  during/after a staged drain flood to the authored stage level. */
    public int effectiveWaterPlane(RegionSectorState sectors, StrataLayout layout,
                                   WorldStateLedger ledger, int x, int z) {
        for (Reservoir r : reservoirs) {
            if (!r.contains(x, z)) continue;
            int stage = reservoirStage(r);
            if (stage > 0) {
                int h = r.stageHeight(stage);
                if (h > 0) return h;
            }
        }
        return sectors.waterLevelAt(layout, ledger, x, z);
    }

    /** Enqueues the drain toward a reservoir's stage height from the live
     *  water surface, then records the stage index. Returns true when a drain
     *  was actually enqueued. */
    public boolean enqueueReservoirStage(Reservoir r, int stage) {
        if (r == null || stage < 0 || stage >= r.stageCount()) return false;
        reservoirStage.put(r.id, stage);
        int target = r.stageHeight(stage);
        int top = liveWaterSurface(r);
        if (top <= target) return false;
        reservoirDrains.put(r.id, new int[]{top, target});
        r.draining = true;
        return true;
    }

    /** The live topmost water level inside a reservoir's loaded footprint. */
    public int liveWaterSurface(Reservoir r) {
        int top = 0;
        for (Chunk c : world.map.values()) {
            if (c.stage == Chunk.Stage.EMPTY) continue;
            // intersect the chunk box with the reservoir AABB
            int x0 = Math.max(c.cx * 16, r.minX), x1 = Math.min(c.cx * 16 + 15, r.maxX);
            int z0 = Math.max(c.cz * 16, r.minZ), z1 = Math.min(c.cz * 16 + 15, r.maxZ);
            if (x0 > x1 || z0 > z1) continue;
            for (int x = x0; x <= x1; x += 2)
                for (int z = z0; z <= z1; z += 2)
                    for (int y = Chunk.SY - 1; y > 0; y--)
                        if (c.getBlock(x & 15, y, z & 15) == Blocks.WATER) {
                            top = Math.max(top, y);
                            y = 0;
                        }
        }
        return top;
    }

    /** Post-load reconciliation: resumes any reservoir drain left mid-flight
     *  by a save (the live surface sits above the persisted stage target). */
    private void reconcileReservoirs() {
        for (Reservoir r : reservoirs) {
            int stage = ledger.getInt(stageKey(r), 0);
            reservoirStage.put(r.id, stage);
            if (stage <= 0) continue;
            int target = r.stageHeight(stage);
            int top = liveWaterSurface(r);
            if (top > target) {
                reservoirDrains.put(r.id, new int[]{top, target});
                r.draining = true;
                System.out.println("[reservoir] " + r.id + " resuming drain " + top + " -> " + target);
            }
        }
    }

    // ------------------------------------------------------------------ queries

    /** Current animated plane of a sector (override, animation level or default). */
    public int currentLevel(String sectorId, RegionSectorState.Sector fallback) {
        int[] d = draining.get(sectorId);
        if (d != null) return d[0];
        Integer o = ledger == null ? null : sectors.waterLevelOverride(ledger, sectorId);
        return o != null ? o : fallback.waterLevelDefault;
    }

    /** True while the sector's drain animation is still running. */
    public boolean isDraining(String sectorId) {
        int[] d = draining.get(sectorId);
        return d != null && d[0] > d[1];
    }

    /** True while any reservoir drain is animating. */
    public boolean anyReservoirDraining() { return !reservoirDrains.isEmpty(); }

    /** True while the named reservoir drain is animating. */
    public boolean isReservoirDraining(String id) {
        int[] d = reservoirDrains.get(id);
        return d != null && d[0] > d[1];
    }

    // ------------------------------------------------------------------ tick

    /** Runs once per game tick. Sinks every column of a draining sector or
     *  reservoir by one water cell (bounded by the chunk + block-edit
     *  budgets), completing when a full sweep runs dry. */
    public void tick() {
        editsThisTick = 0;
        if (sectors == null || layout == null) { reservoirTick(); return; }
        if (draining.isEmpty() && reservoirDrains.isEmpty()) return;
        // ---- Stage C1: sector drains (legacy behavior, now budget-limited)
        Iterator<Map.Entry<String, int[]>> it = draining.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, int[]> e = it.next();
            int[] d = e.getValue();
            if (d[0] <= d[1]) { it.remove(); continue; }
            int removed = 0, members = 0, processed = 0;
            for (Chunk c : world.map.values()) {
                if (c.stage == Chunk.Stage.EMPTY) continue;
                int bx = c.cx * 16, bz = c.cz * 16;
                if (!e.getKey().equals(idAt(bx + 8, bz + 8))) continue;
                members++;
                if (processed >= maxChunksPerTick) continue;
                processed++;
                for (int lx = 0; lx < 16; lx++)
                    for (int lz = 0; lz < 16; lz++) {
                        // sink the topmost water cell above the target (1 cell/column/tick)
                        for (int y = d[0]; y > d[1]; y--) {
                            if (c.getBlock(lx, y, lz) == Blocks.WATER) {
                                if (editsThisTick >= maxBlockEditsPerTick) return;
                                world.setBlock(bx + lx, y, bz + lz, 0, true);
                                removedCells++;
                                removed++;
                                editsThisTick++;
                                break;
                            }
                        }
                    }
            }
            // track the animation cursor (the live plane as it sinks)
            if (d[0] > d[1]) current.put(e.getKey(), d[0] - 1);
            // a full sweep that removed nothing above the target: complete
            if (removed == 0 && members > 0 && members <= processed) it.remove();
        }
        reservoirTick();
    }

    /** Stage D1: the reservoir drains - bounded to the AABB footprint, one
     *  cell per column per sweep, under the strict block-edit budget. Only
     *  WATER cells are ever removed (entity safety: the solid floor stays).
     *  The plane cursor sinks ONE cell only after a FULL unthrottled sweep -
     *  when the budget pauses mid-sweep the cursor HOLDS, so no column is ever
     *  skipped above the cursor (no phantom water sheets, no stalling). */
    private void reservoirTick() {
        Iterator<Map.Entry<String, int[]>> it = reservoirDrains.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, int[]> e = it.next();
            Reservoir r = reservoir(e.getKey());
            int[] d = e.getValue();
            if (r == null || d[0] <= d[1]) { finishReservoir(r); it.remove(); continue; }
            int removed = 0;
            boolean budgetHit = false;
            sweep:
            for (Chunk c : world.map.values()) {
                if (c.stage == Chunk.Stage.EMPTY) continue;
                int bx = c.cx * 16, bz = c.cz * 16;
                // chunk-box / reservoir-AABB intersection (strictly inside)
                int x0 = Math.max(bx, r.minX), x1 = Math.min(bx + 15, r.maxX);
                int z0 = Math.max(bz, r.minZ), z1 = Math.min(bz + 15, r.maxZ);
                if (x0 > x1 || z0 > z1) continue;
                for (int x = x0; x <= x1; x++)
                    for (int z = z0; z <= z1; z++) {
                        // sink the topmost water cell above the target (1 cell/column/sweep)
                        for (int y = d[0]; y > d[1]; y--) {
                            if (c.getBlock(x & 15, y, z & 15) == Blocks.WATER) {
                                if (editsThisTick >= maxBlockEditsPerTick) { budgetHit = true; break sweep; }
                                world.setBlock(x, y, z, 0, true);
                                removedCells++;
                                removed++;
                                editsThisTick++;
                                break;
                            }
                        }
                    }
            }
            // the animation cursor sinks one cell only after a FULL sweep;
            // a budget-paused sweep holds the cursor until the next tick
            if (!budgetHit && d[0] > d[1]) d[0] = d[0] - 1;
            // completion: the cursor passed the target OR the live surface is
            // dry above it (the real footprint scan - catches chunks generated
            // mid-drain too)
            if (d[0] <= d[1] || liveWaterSurface(r) <= d[1]) { finishReservoir(r); it.remove(); }
        }
    }

    private void finishReservoir(Reservoir r) {
        if (r != null) r.draining = false;
    }

    private String idAt(int x, int z) {
        RegionSectorState.Sector s = sectors.sectorAt(layout, x, z);
        return s == null ? "" : s.id;
    }
}
