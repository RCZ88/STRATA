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
 * NEW in Phase 8: the tick rules are a MASS-CONSERVING FINITE CELLULAR
 * AUTOMATA solver (playtest fix: "broken water simulation"):
 *  - gravity transfer first (clean vertical waterfalls; falling water is
 *    FLOWING mass that drains its source cell - no more infinite sources),
 *  - horizontal 4-neighbor equalization (hydrostatic leveling across basins;
 *    impermeable solids block + hold pressure, permeable flora washes away),
 *  - thin-film evaporation below the minimum mass threshold,
 *  - sources (level 8 with no liquid above = generated/placed taps) are the
 *    only infinite cells; every other cell's level IS its fluid mass (0..7),
 *    so a sealed box conserves its total mass exactly.
 * The Chunk.flow byte contract (0 none, 1..7 flowing mass, 8 source) and
 * getHeadPressure stay identical - saves, the mesher and the hydroelectric
 * grid keep working untouched.
 */
public final class FluidSystem {
    private final World world;

    // G5.4: deterministic TOP-DOWN processing - same-due-tick cells resolve
    // highest-Y first (gravity always wins the tick), then x/z for full order
    // determinism. The old due-only comparator let heap order decide, so a
    // basin could equalize sideways before the column above ever fell.
    private final PriorityQueue<long[]> fluidQ = new PriorityQueue<>((a, b) -> {
        int c = Long.compare(a[0], b[0]);
        if (c != 0) return c;
        int ya = World.unpackY(a[1]), yb = World.unpackY(b[1]);
        if (ya != yb) return Integer.compare(yb, ya);
        return Long.compare(a[1], b[1]);
    });
    private final Set<Long> fluidScheduled = new HashSet<>();
    private long fluidTick;

    /** Phase 8 CA telemetry: total mass units moved by the solver (mass
     *  conservation tests assert movement while total mass stays constant). */
    public long movedMass;

    FluidSystem(World world) { this.world = world; }

    public void reset() {
        fluidQ.clear();
        fluidScheduled.clear();
        fluidTick = 0;
    }

    public int queueSize() { return fluidQ.size(); }

    /** Phase 9 wake rule: ANY edit (break/place/fluid/explosion) wakes the cell
     *  itself, all 6 ORTHOGONAL neighbors AND the 4 horizontal DIAGONALS - the
     *  old 6-orthogonal-only wake let diagonal flow paths sleep through breaches
     *  (the "water never flows into my dug channel" playtest report). */
    public void wake(int x, int y, int z) {
        scheduleFluid(x, y, z, 1);
        for (int[] d : DIRS6) scheduleFluid(x + d[0], y + d[1], z + d[2], 1);
        for (int[] d : DIAG4) scheduleFluid(x + d[0], y, z + d[1], 2);
        // gravity path: the column below the edit may now be free
        scheduleFluid(x, y - 1, z, 1);
    }

    private static final int[][] DIAG4 = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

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
        // Stage D1 (v5.2 §3.5): the CA is DISABLED strictly inside an ACTIVE
        // Reservoir's AABB footprint - draining a canyon never triggers a CA
        // fluid storm. The authored drawdown owns those cells; the CA keeps
        // handling local water everywhere else.
        if (y >= 0 && world.drawdown != null && world.drawdown.caSuppressed(x, z)) return;
        if (y < 0 || y >= Chunk.SY || !world.isLoaded(x, z)) return;
        long p = World.pack(x, y, z);
        if (fluidScheduled.contains(p)) return;
        fluidScheduled.add(p);
        fluidQ.add(new long[]{fluidTick + delay, p});

    }

    /** Runs once per game tick (20 TPS). Water spreads every 5 ticks, lava 14.
     *  Phase 9: budget 4000 -> 1024 cells/tick (fair bounded work - a huge ocean
     *  breach can no longer stall the tick loop; the queue keeps draining). */
    public void tick() {
        fluidTick++;
        int budget = 1024;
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
        // Phase 8 stone-gravity fix: fluid fills no longer wake the structural
        // solver - ocean/lake churn constantly revalidated pristine coasts and
        // carved unrequested holes into solid terrain. Fluid only wakes
        // structural when it REPLACES a solid support cell (handled by
        // setBlock paths); water flowing into open cells is neutral.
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
        // Phase 8: drained-fluid cells no longer wake the structural solver
        // (same coastal-churn fix as the fill path)
        // Phase 4: draining next to a machine wakes the grid too
        if (world.electrical.isGridBlock(world.getBlock(x, y + 1, z))
                || world.electrical.isGridBlock(world.getBlock(x, y - 1, z)))
            world.electrical.enqueueSeed(x, y, z);
        scheduleFluid(x, y - 1, z, 1);
        scheduleFluid(x + 1, y, z, 1); scheduleFluid(x - 1, y, z, 1);
        scheduleFluid(x, y, z + 1, 1); scheduleFluid(x, y, z - 1, 1);
    }

    // ------------------------------------------------------------------ Phase 8 finite CA

    /** Phase 8: flow SPEED at a cell - the largest level gradient toward the
     *  4 neighbors + downward (a proxy for |flow_vector| used by water audio,
     *  the waterwheel spin rate and telemetry). 0 = still water. */
    public float getFlowSpeed(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        if (id <= 0 || !Blocks.liquid(id)) return 0f;
        int lvl = world.getFlowAt(x, y, z);
        if (lvl <= 0) lvl = 8;
        float best = 0;
        int below = world.getBlock(x, y - 1, z);
        if (below == 0 || (Blocks.replaceable(below) && !Blocks.liquid(below)))
            best = lvl;                                   // free fall = fastest
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int nb = world.getBlock(x + d[0], y, z + d[1]);
            if (nb == id) {
                int nl = world.getFlowAt(x + d[0], y, z + d[1]);
                if (nl <= 0) nl = 8;
                best = Math.max(best, lvl - nl);
            } else if (nb == 0 || (Blocks.replaceable(nb) && !Blocks.liquid(nb))) {
                best = Math.max(best, lvl * 0.5f);          // spreading into open cells
            }
        }
        return best;
    }

    /** Phase 9: live FLOW VECTOR at a cell (normalized outflow direction +
     *  speed magnitude in the w component) - player current push + item drift. */
    public float[] flowVector(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        if (id <= 0 || !Blocks.liquid(id)) return new float[]{0, 0, 0, 0};
        int lvl = world.getFlowAt(x, y, z);
        if (lvl <= 0) lvl = 8;
        // gradient toward open/lower neighbors (the mesher's own recipe)
        float fx = 0, fz = 0;
        int below = world.getBlock(x, y - 1, z);
        float best = 0;
        if (below == 0 || (Blocks.replaceable(below) && !Blocks.liquid(below))) best = lvl;
        for (int[] d : H4) {
            int nx = x + d[0], nz = z + d[1];
            int nb = world.getBlock(nx, y, nz);
            if (nb == id) {
                int nl = world.getFlowAt(nx, y, nz);
                if (nl <= 0) nl = 8;
                if (lvl - nl > 0) { fx += d[0] * (lvl - nl); fz += d[1] * (lvl - nl); best = Math.max(best, lvl - nl); }
            } else if (nb == 0 || (Blocks.replaceable(nb) && !Blocks.liquid(nb))) {
                fx += d[0] * lvl * 0.5f; fz += d[1] * lvl * 0.5f; best = Math.max(best, lvl * 0.5f);
            }
        }
        float len = (float) Math.sqrt(fx * fx + fz * fz);
        if (len > 1e-4f) { fx /= len; fz /= len; }
        return new float[]{fx, 0, fz, best};
    }

    /** Reads the liquid level byte (lazy source repair for legacy cells). */
    private int levelAt(int x, int y, int z) {
        int lvl = world.getFlowAt(x, y, z);
        if (lvl <= 0) {
            Chunk lc = world.chunkAt(x, z);
            if (lc != null && Blocks.liquid(world.getBlock(x, y, z))) {
                lc.setFlow(x & 15, y, z & 15, 8);
                lc.markDirty();
                lvl = 8;
            }
        }
        return lvl;
    }

    /** Writes just the level byte (mass move inside an existing liquid cell). */
    private void setLevel(int x, int y, int z, int lvl) {
        Chunk c = world.chunkAt(x, z);
        if (c == null) return;
        c.setFlow(x & 15, y, z & 15, lvl);
        c.markDirty();
        world.voxelDirty.add(Chunk.key(c.cx, c.cz));
    }

    /** True when the cell can accept this liquid (air / replaceable / same
     *  liquid with room). Permeability contract: impermeable solids block,
     *  permeable flora is washed away by the pour. */
    private boolean canEnter(int x, int y, int z, int liquid) {
        int b = world.getBlock(x, y, z);
        if (b == 0 || b == -1) return b == 0;
        if (Blocks.liquid(b)) return b == liquid;
        return Blocks.replaceable(b) && !Blocks.liquid(b);
    }

    /** Mass-conserving pour: moves `give` units from (x,y,z) into (tx,ty,tz).
     *  Source cells (level 8 with no liquid above) never debit - they are the
     *  infinite generated/placed taps. Everything else transfers its mass.
     *  Returns the mass actually moved. */
    private int pour(int x, int y, int z, int tx, int ty, int tz, int give) {
        if (give <= 0) return 0;
        int id = world.getBlock(x, y, z);
        int lvl = levelAt(x, y, z);
        boolean source = lvl == 8 && !Blocks.liquid(world.getBlock(x, y + 1, z));
        int moved = source ? give : Math.min(give, lvl);
        if (moved <= 0) return 0;
        // target: extend an existing same-liquid cell or create a new one
        int tb = world.getBlock(tx, ty, tz);
        int tCur = Blocks.liquid(tb) && tb == id ? levelAt(tx, ty, tz) : 0;
        int room = 7 - tCur;                    // flowing mass caps at 7: level 8 is SOURCES ONLY
        if (room <= 0) return 0;
        int amt = Math.min(moved, room);
        if (tCur == 0) setFluid(tx, ty, tz, id, Math.min(7, amt));
        else setLevel(tx, ty, tz, tCur + amt);
        movedMass += amt;
        if (!source) {
            int left = lvl - amt;
            if (left <= 0) removeFluid(x, y, z);
            else setLevel(x, y, z, left);
        }
        scheduleFluid(tx, ty, tz, 2);
        return amt;
    }

    private void updateFluid(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        if (id == -1) return;

        // ---- empty cell: fall-through receiver from the cell above ----
        if (id == 0) {
            int above = world.getBlock(x, y + 1, z);
            if (Blocks.liquid(above)) {
                int aLvl = levelAt(x, y + 1, z);
                if (aLvl < 8) {
                    // flowing mass above: move the WHOLE mass down (mass conserving)
                    removeFluid(x, y + 1, z);
                    setFluid(x, y, z, above, Math.min(7, aLvl));
                    movedMass += Math.min(7, aLvl);
                    scheduleFluid(x, y, z, 2);
                } else {
                    // source above: infinite feed (generated/placed taps)
                    setFluid(x, y, z, above, 7);
                    scheduleFluid(x, y, z, 2);
                }
            }
            return;
        }
        if (!Blocks.liquid(id)) return;

        int flowTicks = Blocks.flowTicks(id);
        int lvl = levelAt(x, y, z);
        boolean falling = Blocks.liquid(world.getBlock(x, y + 1, z));
        boolean source = lvl == 8 && !falling;

        // ---- thermal interaction (kept from the Phase 3 rules) ----
        if (id == Blocks.LAVA || id == Blocks.WATER) {
            int other = id == Blocks.LAVA ? Blocks.WATER : Blocks.LAVA;
            for (int[] d : DIRS6) {
                if (world.getBlock(x + d[0], y + d[1], z + d[2]) == other) {
                    if (id == Blocks.LAVA) {
                        world.setBlock(x, y, z, lvl == 8 ? Blocks.OBSIDIAN : Blocks.STONE, true);
                        return;
                    } else {
                        world.setBlock(x + d[0], y + d[1], z + d[2], lvl == 8 ? Blocks.OBSIDIAN : Blocks.COBBLESTONE, true);
                    }
                }
            }
        }

        // ---- rule 1: GRAVITY transfer first (clean vertical waterfalls) ----
        int below = world.getBlock(x, y - 1, z);
        if (below == 0 || (Blocks.replaceable(below) && !Blocks.liquid(below))) {
            pour(x, y, z, x, y - 1, z, source ? 7 : lvl);
            return;                                    // falls instead of spreading
        }
        if (Blocks.liquid(below) && below == id) {
            // top up the liquid column below (bounded, conserved); a flowing
            // cell that actually moved mass down this tick is done, one that
            // found the column full falls through to sideways equalization
            int mv = pour(x, y, z, x, y - 1, z, source ? 7 : lvl);
            if (!source && mv > 0) return;
        }

        // ---- rule 2: horizontal 4-neighbor equalization (hydrostatic) ----
        if (lvl > 1 || (source && lvl >= 8)) {
            int bestDir = -1, bestLvl = Integer.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                int[] d = H4[i];
                int nx = x + d[0], nz = z + d[1];
                int nb = world.getBlock(nx, y, nz);
                int nLvl;
                if (nb == id) nLvl = levelAt(nx, y, nz);
                else if (canEnter(nx, y, nz, id)) nLvl = 0;
                else continue;                          // impermeable: blocks flow + holds pressure
                if (nLvl < bestLvl) { bestLvl = nLvl; bestDir = i; }
            }
            if (bestDir >= 0 && bestLvl < lvl - 1) {
                // transfer half the height delta (fast equalization, bounded)
                int give = Math.max(1, (lvl - bestLvl) / 2);
                if (source) give = Math.min(7, Math.max(give, 2));   // sources push a strong stream
                int[] d = H4[bestDir];
                pour(x, y, z, x + d[0], y, z + d[1], give);
                // wake the rest of the local basin
                scheduleFluid(x + 1, y, z, flowTicks); scheduleFluid(x - 1, y, z, flowTicks);
                scheduleFluid(x, y, z + 1, flowTicks); scheduleFluid(x, y, z - 1, flowTicks);
                return;
            }
        }

        // ---- rule 3: thin-film evaporation below the minimum mass threshold ----
        if (!source && lvl <= 1 && !falling && !Blocks.liquid(below)) {
            // no higher neighbor can feed it: the film evaporates
            boolean fed = false;
            for (int[] d : H4) {
                int nb = world.getBlock(x + d[0], y, z + d[1]);
                if (nb == id) {
                    int nl = levelAt(x + d[0], y, z + d[1]);
                    if (nl > 1) { fed = true; break; }
                }
            }
            if (!fed) { removeFluid(x, y, z); return; }
            scheduleFluid(x, y, z, 80);   // re-check later
            return;
        }

        // ---- Phase 9 SLEEP GUARD: a cell that can still MOVE mass (horizontal
        // air / lower-level neighbor, or free fall below) must NEVER stay asleep.
        // Air ABOVE a full cell does nothing, so ocean surfaces stay dormant. ----
        if (canMoveMass(x, y, z, id, lvl)) {
            scheduleFluid(x, y, z, flowTicks + 10);
        }
    }

    /** Phase 9: true when this cell still has a live escape route (horizontal
     *  spill into air/permeable, a lower-level neighbor, or free fall below). */
    private boolean canMoveMass(int x, int y, int z, int id, int lvl) {
        int below = world.getBlock(x, y - 1, z);
        if (below == 0 || (Blocks.replaceable(below) && !Blocks.liquid(below))) return true;   // free fall
        for (int[] d : H4) {
            int nb = world.getBlock(x + d[0], y, z + d[1]);
            if (nb == 0 || (Blocks.replaceable(nb) && !Blocks.liquid(nb))) return true;        // spill edge
            if (nb == id) {
                int nl = world.getFlowAt(x + d[0], y, z + d[1]);
                if (nl < lvl - 1) return true;                                                 // gradient
            }
        }
        return false;
    }

    private static final int[][] H4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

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
