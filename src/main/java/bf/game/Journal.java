package bf.game;

import bf.world.World;

/**
 * Chronoshard rewind journal. Records every player-caused edit per tick and can
 * roll the world back tick-by-tick. Held Z rewinds, release restores.
 */
public final class Journal {
    private static final class Rec {
        final long tick;
        final java.util.ArrayList<int[]> changes = new java.util.ArrayList<>(); // {x,y,z,prev}
        Rec(long t) { tick = t; }
    }

    private final World world;
    private final java.util.ArrayDeque<Rec> recs = new java.util.ArrayDeque<>();
    private static final int MAX_TICKS = 12000;

    public long tick;

    public Journal(World world) { this.world = world; }

    public void advance() {
        tick++;
        while (!recs.isEmpty() && tick - recs.peekFirst().tick > MAX_TICKS) recs.pollFirst();
    }

    /** Player-caused edit: record previous state and apply. */
    public void set(int x, int y, int z, int id) {
        int prev = world.getBlock(x, y, z);
        if (prev == -1 || prev == id) return;
        world.setBlock(x, y, z, id, true);
        Rec last = recs.peekLast();
        if (last == null || last.tick != tick) { last = new Rec(tick); recs.addLast(last); }
        last.changes.add(new int[]{x, y, z, prev});
    }

    public long oldestTick() { return recs.isEmpty() ? tick : recs.peekFirst().tick; }

    /** Rolls back to the given tick. Returns number of restored blocks. */
    public int rewindTo(long target) {
        int n = 0;
        while (!recs.isEmpty() && recs.peekLast().tick >= target && tick >= target) {
            Rec r = recs.pollLast();
            for (int i = r.changes.size() - 1; i >= 0; i--) {
                int[] c = r.changes.get(i);
                world.setBlock(c[0], c[1], c[2], c[3], true);
                n++;
            }
            tick = r.tick - 1;
            if (tick < target) break;
        }
        if (tick < target) tick = target;
        return n;
    }

    public void clear() { recs.clear(); }

    public int recordedTicks() { return recs.size(); }
}
