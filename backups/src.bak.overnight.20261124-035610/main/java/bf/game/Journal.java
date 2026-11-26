package bf.game;

import bf.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Delta journal powering 60-second world rewind. Also the backbone of incremental saving. */
public final class Journal {
    public record Change(long tick, int x, int y, int z, int before, int after) {}

    private final ArrayDeque<Change> log = new ArrayDeque<>();
    private final World world;
    public long tick;
    public static final int WINDOW_TICKS = 20 * 60;
    private boolean replaying;

    public Journal(World world) { this.world = world; }

    public void advance() {
        tick++;
        while (!log.isEmpty() && tick - log.peekFirst().tick() > WINDOW_TICKS) log.pollFirst();
    }

    public void set(int x, int y, int z, int id) {
        int before = world.getBlock(x, y, z);
        if (before == -1 || before == id) return;
        world.setBlock(x, y, z, id);
        if (!replaying) {
            log.addLast(new Change(tick, x, y, z, before, id));
            while (log.size() > 200_000) log.pollFirst();
        }
    }

    public void clear() { log.clear(); tick = 0; }
    public int size() { return log.size(); }
    public long oldestTick() { return log.isEmpty() ? tick : log.peekFirst().tick(); }
    public double spanSeconds() { return (tick - oldestTick()) / 20.0; }

    /** Rewind everything after targetTick. Returns number of restored blocks. */
    public int rewindTo(long targetTick) {
        List<Change> undo = new ArrayList<>();
        for (Change c : log) if (c.tick() > targetTick) undo.add(c);
        replaying = true;
        try {
            for (int i = undo.size() - 1; i >= 0; i--) {
                Change c = undo.get(i);
                world.setBlock(c.x(), c.y(), c.z(), c.before());
            }
        } finally { replaying = false; }
        while (!log.isEmpty() && log.peekLast().tick() > targetTick) log.pollLast();
        return undo.size();
    }
}