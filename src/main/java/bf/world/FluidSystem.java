package bf.world;

import bf.game.Blocks;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * STRATA Phase 3B: the volumetric fluid simulation, extracted from World.
 *
 * Owns the deterministic update queue (level 1..8 flow, falling columns, lazy
 * source repair, lava/water interaction) exactly as it behaved inside World -
 * same schedule ticks, same budgets, same rules - so v3.0 §3.1 hydrostatics
 * could be layered on without entangling the lighting/relight machinery.
 *
 * NEW in Phase 3B:
 *  - {@link #getHeadPressure(int, int, int)}: the vertical connected liquid
 *    column height above a cell, 1..32 - the Phase 4 Hydroelectric Turbine
 *    contract and F3 telemetry hook.
 *  - fluid movement now feeds the StructuralSystem (erosion hooks): cells a
 *    fluid fills or drains are enqueued for structural revalidation.
 */
public final class FluidSystem {
    private final World world;

    private final PriorityQueue<long[]> fluidQ = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
    private final Set<Long> fluidScheduled = new HashSet<>();
    private long fluidTick;

    FluidSystem(World world) { this.world = world; }

    public void reset() {
        fluidQ.clear();
        fluidScheduled.clear();
        fluidTick = 0;
    }

    public int queueSize() { return fluidQ.size(); }

    // ------------------------------------------------------------------ head pressure (v3.0 §3.1)

    /**
     * Hydrostatic head pressure: the height of the vertically CONNECTED liquid
     * column above (and including) this cell, clamped 1..32. 0 = not liquid.
     * Phase 4 Hydroelectric Turbines read this; F3 shows it via /stress.
     */
    public int getHeadPressure(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        if (id <= 0 || !Blocks.liquid(id)) return 0;
        int head = 0;
        for (int yy = y; yy < Chunk.SY && head < 32; yy++) {
            int b = world.getBlock(x, yy, z);
            if (b == id) head++;
            else break;
        }
        return Math.max(1, head);
    }

    // ------------------------------------------------------------------ queue (moved verbatim from World)

    public void scheduleFluid(int x, int y, int z, int delay) {
        if (y < 0 || y >= Chunk.SY || !world.isLoaded(x, z)) return;
        long p = World.pack(x, y, z);
        if (fluidScheduled.contains(p)) return;
        fluidScheduled.add(p);
        fluidQ.add(new long[]{fluidTick + delay, p});
    }

    /** Runs once per game tick (20 TPS). Water spreads every 5 ticks, lava 14. */
    public void tick() {
        fluidTick++;
        int budget = 4000;
        while (budget-- > 0 && !fluidQ.isEmpty() && fluidQ.peek()[0] <= fluidTick) {
            long[] e = fluidQ.poll();
            fluidScheduled.remove(e[1]);
            int x = World.unpackX(e[1]), y = World.unpackY(e[1]), z = World.unpackZ(e[1]);
            updateFluid(x, y, z);
        }
    }

    void setFluid(int x, int y, int z, int liquid, int level) {
        Chunk c = world.chunkAt(x, z);
        if (c == null) return;
        int lx = x & 15, lz = z & 15;
        int cur = c.getBlock(lx, y, lz);
        if (cur != 0 && !Blocks.replaceable(cur) && !(Blocks.liquid(cur) && cur == liquid)) return;
        if (Blocks.liquid(cur) && cur != liquid) return; // don't overwrite other liquid here
        c.setBlockRaw(lx, y, lz, liquid);
        c.setFlow(lx, y, lz, level);
        c.markDirty();
        world.voxelDirty.add(Chunk.key(c.cx, c.cz));
        world.enqueueRelight(x, y, z);
        // Phase 3B erosion hook: filling a former solid/air cell can load or
        // unload support around it (dams, drained pools)
        world.enqueueStructural(x, y, z);
        // Phase 4: fluid movement next to a machine wakes the grid (turbine head)
        if (world.electrical.isGridBlock(world.getBlock(x, y + 1, z))
                || world.electrical.isGridBlock(world.getBlock(x, y - 1, z)))
            world.electrical.enqueueSeed(x, y, z);
    }

    void removeFluid(int x, int y, int z) {
        Chunk c = world.chunkAt(x, z);
        if (c == null) return;
        int lx = x & 15, lz = z & 15;
        if (!Blocks.liquid(c.getBlock(lx, y, lz))) return;
        c.setBlockRaw(lx, y, lz, 0);
        c.setFlow(lx, y, lz, 0);
        c.markDirty();
        world.voxelDirty.add(Chunk.key(c.cx, c.cz));
        world.enqueueRelight(x, y, z);
        world.enqueueStructural(x, y, z);
        // Phase 4: draining next to a machine wakes the grid too
        if (world.electrical.isGridBlock(world.getBlock(x, y + 1, z))
                || world.electrical.isGridBlock(world.getBlock(x, y - 1, z)))
            world.electrical.enqueueSeed(x, y, z);
        scheduleFluid(x, y - 1, z, 1);
        scheduleFluid(x + 1, y, z, 1); scheduleFluid(x - 1, y, z, 1);
        scheduleFluid(x, y, z + 1, 1); scheduleFluid(x, y, z - 1, 1);
    }

    private void updateFluid(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        if (id == -1) return;

        if (id == 0) {
            // empty cell: can receive falling liquid
            int above = world.getBlock(x, y + 1, z);
            if (Blocks.liquid(above)) {
                setFluid(x, y, z, above, 8);
                scheduleFluid(x, y, z, 2);
            }
            return;
        }
        if (!Blocks.liquid(id)) return;

        int flowTicks = Blocks.flowTicks(id);
        int lvl = world.getFlowAt(x, y, z);
        boolean falling = Blocks.liquid(world.getBlock(x, y + 1, z));
        // LAZY SOURCE: any liquid with no recorded level (generation paths that
        // skipped setFlow, pre-upgrade chunks) behaves as a source instead of
        // being judged "un-fed" and deleted. This is what made generated ocean
        // water vanish or refuse to flow when you dug next to it.
        if (lvl <= 0) {
            Chunk lc = world.chunkAt(x, z);
            if (lc != null) { lc.setFlow(x & 15, y, z & 15, 8); lc.markDirty(); }
            lvl = 8;
        }
        boolean source = lvl == 8 && !falling;

        // lava + water interactions
        if (id == Blocks.LAVA || id == Blocks.WATER) {
            int other = id == Blocks.LAVA ? Blocks.WATER : Blocks.LAVA;
            for (int[] d : DIRS6) {
                if (world.getBlock(x + d[0], y + d[1], z + d[2]) == other) {
                    if (id == Blocks.LAVA) {
                        // lava touched by water: source -> obsidian, flowing -> stone
                        world.setBlock(x, y, z, lvl == 8 ? Blocks.OBSIDIAN : Blocks.STONE, true);
                        return;
                    } else {
                        // flowing water hardens the lava it touches
                        world.setBlock(x + d[0], y + d[1], z + d[2], lvl == 8 ? Blocks.OBSIDIAN : Blocks.COBBLESTONE, true);
                    }
                }
            }
        }

        // compute the level this cell is actually justified to keep
        int wanted;
        if (falling) wanted = 8;
        else if (source) wanted = 8;
        else {
            int best = 0;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nb = world.getBlock(x + d[0], y, z + d[1]);
                if (nb == id) best = Math.max(best, world.getFlowAt(x + d[0], y, z + d[1]));
            }
            wanted = Math.max(0, best - 1);
        }
        if (!source && wanted <= 0) {
            removeFluid(x, y, z);
            return;
        }
        if (wanted != lvl) {
            // unfed: drop a level, do NOT spread outward while draining
            Chunk c = world.chunkAt(x, z);
            c.setFlow(x & 15, y, z & 15, wanted);
            c.markDirty();
            scheduleFluid(x, y - 1, z, 2);
            scheduleFluid(x + 1, y, z, flowTicks); scheduleFluid(x - 1, y, z, flowTicks);
            scheduleFluid(x, y, z + 1, flowTicks); scheduleFluid(x, y, z - 1, flowTicks);
            lvl = wanted;
            if (!source && !falling) return;
        }

        // flow down first
        int below = world.getBlock(x, y - 1, z);
        if (below == 0 || Blocks.replaceable(below)) {
            setFluid(x, y - 1, z, id, 8);
            scheduleFluid(x, y - 1, z, 2);
            return; // falls instead of spreading
        } else if (Blocks.liquid(below) && below == id && world.getFlowAt(x, y - 1, z) < 8 && world.getBlock(x, y + 1, z) == id) {
            Chunk c = world.chunkAt(x, z);
            c.setFlow((x & 15), y - 1, z & 15, 8);
            c.markDirty();
            scheduleFluid(x, y - 1, z, 2);
            return;
        } else if (below != -1 && Blocks.solid(below)) {
            // spread horizontally with decreasing level (only when this cell's level is justified)
            int spread = source ? 7 : lvl - 1;
            if (spread > 0) {
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = x + d[0], nz = z + d[1];
                    int nb = world.getBlock(nx, y, nz);
                    if (nb == id) {
                        if (world.getFlowAt(nx, y, nz) < spread) {
                            Chunk nc = world.chunkAt(nx, nz);
                            nc.setFlow(nx & 15, y, nz & 15, spread);
                            nc.markDirty();
                            scheduleFluid(nx, y, nz, flowTicks);
                        }
                    } else if (nb == 0 || (Blocks.replaceable(nb) && !Blocks.liquid(nb))) {
                        setFluid(nx, y, nz, id, spread);
                        scheduleFluid(nx, y, nz, flowTicks);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ generated water wake-up (moved from World)

    /**
     * EDGE-AWARE generated water scheduling. World-generated oceans/lakes/rivers
     * are STATIC by construction: only liquid cells bordering open air or a
     * lower-level liquid cell are enqueued (hash-staggered); everything else
     * stays dormant until a player edit wakes it through World.setBlock().
     */
    public void wakeGeneratedWater(Chunk c, boolean includeNeighbors) {
        if (c == null || c.stage == Chunk.Stage.EMPTY) return;
        scanGeneratedWater(c, 0, 16, 0, 16);
        if (!includeNeighbors) return;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            Chunk n = world.chunk(c.cx + d[0], c.cz + d[1]);
            if (n == null || n.stage == Chunk.Stage.EMPTY) continue;
            if (d[0] == 1) scanGeneratedWater(n, 0, 1, 0, 16);
            else if (d[0] == -1) scanGeneratedWater(n, 15, 16, 0, 16);
            else if (d[1] == 1) scanGeneratedWater(n, 0, 16, 0, 1);
            else scanGeneratedWater(n, 0, 16, 15, 16);
        }
    }

    private void scanGeneratedWater(Chunk c, int lx0, int lx1, int lz0, int lz1) {
        int bx = c.cx * 16, bz = c.cz * 16;
        for (int lx = lx0; lx < lx1; lx++)
            for (int lz = lz0; lz < lz1; lz++)
                for (int y = 0; y < Chunk.SY; y++) {
                    int id = c.blocks[Chunk.idx(lx, y, lz)] & 0xFF;
                    if (id == 0 || !Blocks.liquid(id)) continue;
                    int x = bx + lx, z = bz + lz;
                    if (borderActiveLiquid(x, y, z, id)) {
                        scheduleFluid(x, y, z, 5 + (int) (Math.abs(World.hash2(x, z)) * 20.0));
                    }
                }
    }

    private boolean borderActiveLiquid(int x, int y, int z, int id) {
        int my = world.getFlowAt(x, y, z);
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] d : dirs) {
            int nb = world.getBlock(x + d[0], y + d[1], z + d[2]);
            if (nb == 0) return true;
            if (nb == -1) continue;
            if (Blocks.liquid(nb) && nb == id) {
                int fl = world.getFlowAt(x + d[0], y + d[1], z + d[2]);
                if (fl < my) return true;
            }
        }
        return false;
    }

    private static final int[][] DIRS6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
}
