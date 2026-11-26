package bf.world;

import bf.game.Blocks;

import java.util.ArrayList;
import java.util.List;

/**
 * STRATA Phase 3A: Blueprint Reconstruction Ghosts (v3.0 audit fix #2 - no
 * silent base deletion).
 *
 * Every block the player places is tracked per chunk ({@link Chunk#playerPlaced}
 * BitSet). When a player-placed block is destroyed by structural collapse,
 * combat or explosions (NOT by intentional mining), a translucent cyan/amber
 * Reconstruction Ghost is recorded at (x, y, z, blockId) so the build can be
 * restored: right-clicking a ghost while holding the matching block snaps it
 * back into place and consumes one item (Phase 6 Repair Welders auto-rebuild
 * from the same records).
 *
 * This class is the query/mutation facade; ghost DATA lives on Chunk so the
 * SQLite v3 save layer can persist it verbatim.
 */
public final class BlueprintGhostManager {

    /** How the block was destroyed - decides whether a ghost is recorded. */
    public enum Cause { COLLAPSE, COMBAT, EXPLOSION, MINING, FLUID }

    private final World world;
    /** UI feedback (set by Main): "RECONSTRUCTION GHOST PLACED" etc. */
    public java.util.function.Consumer<String> toastSink;

    public BlueprintGhostManager(World world) { this.world = world; }

    // ------------------------------------------------------------------ recording

    /** Marks a freshly placed cell as player-placed (InputController calls this). */
    public void notePlayerPlaced(int x, int y, int z) {
        Chunk c = world.chunkAt(x, z);
        if (c == null || y < 0 || y >= Chunk.SY) return;
        c.setPlayerPlaced(x & 15, y, z & 15, true);
    }

    /** Clears the player-placed flag (the cell came back or was mined away). */
    public void notePlayerRemoved(int x, int y, int z) {
        Chunk c = world.chunkAt(x, z);
        if (c == null) return;
        c.setPlayerPlaced(x & 15, y, z & 15, false);
        c.takeGhost(x & 15, y, z & 15);
    }

    /**
     * Called by the engine when a block is destroyed by a non-mining cause.
     * Player-placed blocks leave a Reconstruction Ghost with their blockId.
     * Returns true when a ghost was recorded.
     */
    public boolean onBlockDestroyed(int x, int y, int z, int oldBlockId, Cause cause) {
        if (oldBlockId <= 0 || cause == Cause.MINING || cause == Cause.FLUID) return false;
        Chunk c = world.chunkAt(x, z);
        if (c == null || y < 0 || y >= Chunk.SY) return false;
        if (!c.isPlayerPlaced(x & 15, y, z & 15)) return false;
        boolean added = c.addGhost(x & 15, y, z & 15, oldBlockId);
        c.setPlayerPlaced(x & 15, y, z & 15, false);
        if (added && toastSink != null) toastSink.accept("RECONSTRUCTION GHOST RECORDED - SNAP BACK WITH " + Blocks.name(oldBlockId).toUpperCase());
        return added;
    }

    // ------------------------------------------------------------------ restore

    /**
     * Attempts to snap-restore the ghost at (x, y, z) using the given held block id.
     * Returns true when the ghost was rebuilt (the caller consumes the item).
     */
    public boolean trySnap(int x, int y, int z, int heldBlockId) {
        Chunk c = world.chunkAt(x, z);
        if (c == null || y < 0 || y >= Chunk.SY) return false;
        int ghostId = c.ghostAt(x & 15, y, z & 15);
        if (ghostId <= 0) return false;
        if (heldBlockId != ghostId) return false;
        int cur = world.getBlock(x, y, z);
        if (cur != 0 && !Blocks.replaceable(cur)) return false;
        world.setBlock(x, y, z, ghostId, true);
        c.setPlayerPlaced(x & 15, y, z & 15, true);
        c.takeGhost(x & 15, y, z & 15);
        if (toastSink != null) toastSink.accept("BLUEPRINT RECONSTRUCTED - " + Blocks.name(ghostId));
        return true;
    }

    /** Ghosts within the given box (for the renderer). Returns {x,y,z,blockId} world coords. */
    public List<int[]> ghostsNear(int cx, int cz, int radius) {
        List<int[]> out = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++) {
                Chunk c = world.chunk(cx + dx, cz + dz);
                if (c == null) continue;
                for (int[] g : c.ghosts)
                    out.add(new int[]{c.cx * 16 + g[0], g[1], c.cz * 16 + g[2], g[3]});
            }
        return out;
    }

    public int totalGhosts() {
        int n = 0;
        for (Chunk c : world.map.values()) n += c.ghosts.size();
        return n;
    }

    /** Restores ghost + playerPlaced records saved by the v3 database (per chunk). */
    public void restoreChunk(Chunk c, java.util.BitSet placed, List<int[]> ghosts) {
        if (placed != null) c.playerPlaced.or(placed);
        if (ghosts != null) c.ghosts.addAll(ghosts);
    }
}
