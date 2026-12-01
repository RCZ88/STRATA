package bf.world.gen;

import bf.game.Blocks;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;

/**
 * STRATA Stage C: CAMP SOCKETS become SPAWNABLE ENEMY CAMPS. Stage B's
 * MacroSiteRegistry already computes the deterministic per-stratum camp
 * socket rings (30 sockets); this pass stamps each socket's footprint as a
 * real raider camp during decorate():
 *   - a 13x13 graded pad with a gravel/stone yard,
 *   - a sentry turret on a weathered-iron pedestal + a camp transformer box
 *     (the ElectricalSystem's machine cells - the camp's own gear),
 *   - two plank/log crew tents with slab roofs,
 *   - a girder fence ring + torch posts,
 *   - an orbital loot pod stash at the center,
 * and registers the camp center into world.campCenters {x, y, z, stratum,
 * socketIdx} for the runtime CampSystem (guard spawns + poi.cleared.camp_<n>
 * ledger keys on clear). Sockets whose structure field names a shipped
 * landmark (per macro_sites.json) keep the region placement system's stamp
 * instead - the socket only stamps when the region roll didn't place the
 * structure there.
 */
public final class CampSpawner {

    private final WorldGen gen;
    private final World world;
    /** Telemetry: stamped camps per stratum. */
    public final java.util.Map<Integer, Integer> stamped = new java.util.LinkedHashMap<>();

    public CampSpawner(World world, WorldGen gen) {
        this.world = world;
        this.gen = gen;
    }

    /** Called from WorldGen.decorate AFTER macro prefabs: stamps every camp
     *  socket whose disk intersects this chunk. */
    public void stampForChunk(Chunk c) {
        int bx = c.cx * 16, bz = c.cz * 16;
        for (Integer stratum : new int[]{1, 2}) {
            java.util.List<MacroSiteRegistry.CampSocket> sockets = gen.macroSites.campSockets(stratum);
            for (int idx = 0; idx < sockets.size(); idx++) {
                MacroSiteRegistry.CampSocket s = sockets.get(idx);
                int cx = (int) Math.round(s.cx), cz = (int) Math.round(s.cz);
                int r = (int) Math.ceil(s.radius) + 3;
                if (cx + r < bx || cx - r > bx + 15 || cz + r < bz || cz - r > bz + 15) continue;
                stampCamp(s, idx, c);
            }
        }
    }

    private void stampCamp(MacroSiteRegistry.CampSocket s, int idx, Chunk c) {
        int cx = (int) Math.round(s.cx), cz = (int) Math.round(s.cz);
        int bx = c.cx * 16, bz = c.cz * 16;
        // camp pad at the socket's median terrain height (graded pad)
        int padY = Math.max(WorldGen.SEA + 2, gen.heightAt(cx, cz));
        Rng rng = Rng.seed2(gen.seed(), 0xC4A9, siteSalt(s.cx), siteSalt(s.cz));
        boolean stampedAny = false;

        for (int x = bx; x < bx + 16; x++)
            for (int z = bz; z < bz + 16; z++) {
                int lx = x - cx, lz = z - cz;
                double d = Math.hypot(lx, lz);
                if (d > s.radius + 4) continue;
                noFeature(c, x, z);
                stampedAny = true;
                // ---- Wave 4 skirt: a 4-block ring blends the flat padY into the
                // natural fractional terrain with smoothstep(0,1,t); pure (wx,wz)
                // math (no per-chunk state) so the blend is seam-free across the
                // camp's boundary chunks.
                if (d > s.radius) {
                    double t = Math.clamp((d - s.radius) / 4.0, 0, 1);
                    t = t * t * (3 - 2 * t);
                    skirtColumn(c, x, z, padY * (1 - t) + gen.exactHeightAt(x, z) * t);
                    continue;
                }

                // graded pad + gravel yard
                put(c, x, padY, z, d < 6.5 ? Blocks.INDUSTRIAL_FLOOR_GRATE : Blocks.COBBLESTONE);
                foundation(c, x, padY, z, Blocks.COBBLESTONE);

                // girder fence ring (posts every 3 m) + torch posts every 6
                if (d > s.radius - 2 && d < s.radius) {
                    if ((lx + lz) % 3 == 0) putForm(c, x, padY + 1, z, Blocks.WEATHERED_IRON, 8, 0);
                    else if ((lx + lz) % 6 == 3) put(c, x, padY + 1, z, Blocks.TORCH);
                }

                // sentry turret on a 3-high pedestal at the pad edge
                if (Math.abs(lx - 5) < 2 && Math.abs(lz - 5) < 2) {
                    for (int y = padY + 1; y <= padY + 3; y++)
                        put(c, x, y, z, Blocks.WEATHERED_IRON);
                    if (lx == 5 && lz == 5) {
                        put(c, x, padY + 4, z, Blocks.CAMP_SENTRY_TURRET);
                        // G3.4: register the turret cell for the runtime system
                        if (ownsCell(c, x, z)) {
                            boolean known = false;
                            for (int[] t : world.campTurrets)
                                if (t[0] == x && t[1] == padY + 4 && t[2] == z) { known = true; break; }
                            if (!known) world.campTurrets.add(new int[]{x, padY + 4, z, s.stratum, idx});
                        }
                    }
                }
                // camp transformer box behind the turret
                if (lx == 6 && lz == 6) put(c, x, padY + 1, z, Blocks.CAMP_TRANSFORMER_BOX);
                // G3.4: buried-conduit riser linking the transformer box into
                // the sentry turret cell - the camp's defense circuit. Break
                // the conduit or the transformer and the turret disarms.
                if (lx == 5 && lz == 6)
                    for (int y = padY + 1; y <= padY + 4; y++) put(c, x, y, z, Blocks.BURIED_CONDUIT);

                // two crew tents (planks + log ridge, slab roofs)
                if (inTent(lx, lz, -6, -3) || inTent(lx, lz, -6, 3)) {
                    for (int y = padY + 1; y <= padY + 3; y++) {
                        boolean wall = y == padY + 1 || Math.abs(lz % 5) == 2 || y == padY + 3;
                        put(c, x, y, z, wall ? Blocks.PLANKS : 0);
                    }
                    putForm(c, x, padY + 3, z, Blocks.PLANKS, 1, 0);            // slab tent roof
                }
                // log ridge beams
                if ((lz == -3 || lz == 3) && Math.abs(lx + 6) <= 1 && lx % 2 == 0)
                    put(c, x, padY + 4, z, Blocks.LOG);

                // orbital loot pod stash at the center
                if (lx == 0 && lz == 0) put(c, x, padY + 1, z, Blocks.ORBITAL_LOOT_POD);
                // soot weathering (S2 camps read ash-stained)
                if (s.stratum == 2 && d < 6 && rng.chance(0.2))
                    putIfAir(c, x, padY + 1, z, Blocks.WET_SOOT);
            }

        // register the camp center once for the runtime guard system
        if (stampedAny && ownsCell(c, cx, cz)) {
            boolean known = false;
            for (int[] cc : world.campCenters)
                if (cc[4] == idx && cc[3] == s.stratum) { known = true; break; }
            if (!known) {
                world.campCenters.add(new int[]{cx, padY + 1, cz, s.stratum, idx});
                stamped.merge(s.stratum, 1, Integer::sum);
            }
        }
    }

    /** Deterministic site salt from a double coordinate. */
    private static int siteSalt(double v) {
        return (int) (Double.doubleToLongBits(v) & 0xFFFF);
    }

    private static boolean inTent(int lx, int lz, int tx, int tz) {
        return lx >= tx && lx <= tx + 4 && lz >= tz - 2 && lz <= tz + 2;
    }

    // ------------------------------------------------------------------ helpers (same contracts as MacroPrefabStamper)

    private void put(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY - 1) return;
        c.setBlockRaw(lx, wy, lz, id);
        // Wave 4: rigid camp material is a full cube - pin the fractional word
        // so pads stamped onto fractional terrain read flat everywhere.
        if (id != 0) c.setFracRaw(lx, wy, lz, Chunk.FLAG_PINNED_FULL);
        else c.setFracRaw(lx, wy, lz, (byte) 0);
    }

    private void putForm(Chunk c, int wx, int wy, int wz, int id, int form, int yawQuarter) {
        put(c, wx, wy, wz, id);
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY - 1) return;
        if (id != 0 && form > 0 && form <= 12) c.setShape(lx, wy, lz, form | (yawQuarter << 6));
    }

    private void putIfAir(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY - 1) return;
        if (c.getBlock(lx, wy, lz) == 0) c.setBlockRaw(lx, wy, lz, id);
    }

    private void foundation(Chunk c, int wx, int wy, int wz, int material) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15) return;
        int ground = gen.heightAt(wx, wz);
        for (int y = Math.min(wy - 1, Math.max(ground, 1)); y > 0; y--) {
            int cur = c.getBlock(lx, y, lz);
            if (cur != 0 && Blocks.solid(cur) && !Blocks.liquid(cur)) break;
            c.setBlockRaw(lx, y, lz, material);
            c.setFracRaw(lx, y, lz, Chunk.FLAG_PINNED_FULL);   // Wave 4: pinned full under pads
        }
    }

    /** Wave 4: rebuilds one skirt column's surface at the blended height with
     *  the column's own natural material and the exact fractional top - the
     *  visual + physics edge between a rigid pad and fractional terrain. */
    private void skirtColumn(Chunk c, int wx, int wz, double targetH) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15) return;
        int te = (int) Math.round(targetH * 8);
        int topY = Math.max(1, (te - 1) >> 3);
        int steps = Math.max(1, Math.min(8, te - (topY << 3)));
        int scanTop = Math.min(Chunk.SY - 2, topY + 12);
        int oldTop = -1;
        int surfId = Blocks.DIRT;
        for (int y = scanTop; y > 0; y--) {
            int id = c.getBlock(lx, y, lz);
            if (id != 0 && Blocks.solid(id)) {
                oldTop = y;
                if (Blocks.isNatural(id)) surfId = id;
                break;
            }
        }
        if (oldTop < 0) return;
        if (topY >= oldTop) {
            for (int y = oldTop + 1; y < topY; y++) c.setBlockRaw(lx, y, lz, Blocks.STONE);
        } else {
            for (int y = topY + 1; y <= oldTop; y++) c.setBlockRaw(lx, y, lz, 0);
        }
        c.setBlockRaw(lx, topY, lz, surfId);
        c.setFracSteps(lx, topY, lz, steps, false);
    }

    private void noFeature(Chunk c, int wx, int wz) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx >= 0 && lx <= 15 && lz >= 0 && lz <= 15) c.markNoFeature(lx, lz);
    }

    private boolean ownsCell(Chunk c, int wx, int wz) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        return lx >= 0 && lx <= 15 && lz >= 0 && lz <= 15;
    }
}
