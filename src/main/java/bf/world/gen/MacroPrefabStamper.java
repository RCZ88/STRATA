package bf.world.gen;

import bf.game.Blocks;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;

/**
 * STRATA Stage C: the four .strata_prefab MACRO LANDMARKS - Great Sluice Dam,
 * Excavator-09, the Abyssal Sump-Cathedral and the Crown Tether Drum.
 *
 * Stage B reserved + carved the sites (MacroSiteRegistry); this pass STAMPS
 * the authored geometry chunk-slice by chunk-slice during decorate(), exactly
 * like StructureLoader: every prefab is a per-column predicate evaluated
 * against the chunk's own 16x16 slice, so a 200 m dam spans a dozen chunks
 * with no cross-chunk state. Each prefab carries its campaign anchors:
 *   - the Dam stamps 3 sluice turbine machine cells registered into
 *     world.macroTurbines (repair gameplay increments poi.turbines_repaired),
 *     plus a retained reservoir of generated water inside the ring wall;
 *   - the Sump-Cathedral stamps a loot pod + lore anchor (Dr. Okafor's dome);
 *   - the Drum stamps the Split Mirror Hall pillars (poi.mirrors_aligned)
 *     around the tether spool;
 *   - Excavator-09 stamps the transformer + floodlight anchors.
 *
 * Weathering overlay follows the Region Bible's per-stratum rules (S1 moss
 * + vines, S2 soot, S3 barnacle chitin, S4 gloom veins), seeded per site so
 * every world has the same decay pattern. Foundation extrusion guarantees no
 * floating geometry; every footprint column marks noFeature so flora never
 * punches through the prefabs. Core-12 sub-voxel forms (slab walkways, 45
 * booms, chamfer faces, girder cables, corbel buttresses, columns) are
 * stamped through the Phase-9 shape sidecar at full fidelity.
 */
public final class MacroPrefabStamper {

    private final WorldGen gen;
    private final World world;

    /** Telemetry: stamped cells per prefab id. */
    public final java.util.Map<String, Long> stampedCells = new java.util.LinkedHashMap<>();

    public MacroPrefabStamper(World world, WorldGen gen) {
        this.world = world;
        this.gen = gen;
        for (String id : new String[]{"great_sluice_dam", "excavator_09",
                "abyssal_sump_cathedral", "crown_tether_drum"})
            stampedCells.put(id, 0L);
    }

    /** Called from WorldGen.decorate AFTER landmarks: stamps every macro
     *  prefab whose site disk intersects this chunk. */
    public void stampForChunk(Chunk c) {
        int bx = c.cx * 16, bz = c.cz * 16;
        for (MacroSiteRegistry.ReservedSite s : gen.macroSites.sites()) {
            int cxI = (int) Math.round(s.cx), czI = (int) Math.round(s.cz);
            int r = (int) Math.ceil(s.radius);
            if (cxI + r < bx || cxI - r > bx + 15 || czI + r < bz || czI - r > bz + 15) continue;
            long before = cellCount(c);
            switch (s.id) {
                case "great_sluice_dam" -> stampDam(s, c);
                case "excavator_09" -> stampExcavator(s, c);
                case "abyssal_sump_cathedral" -> stampCathedral(s, c);
                case "crown_tether_drum" -> stampDrum(s, c);
                default -> { }
            }
            long delta = cellCount(c) - before;
            if (delta > 0) stampedCells.merge(s.id, delta, Long::sum);
        }
    }

    /** Total non-air cell count of a chunk (telemetry). */
    private static long cellCount(Chunk c) {
        long n = 0;
        for (int i = 0; i < c.blocks.length; i++) if (c.blocks[i] != 0) n++;
        return n;
    }

    // ------------------------------------------------------------------ helpers

    /** Chunk-slice write with footprint accounting + noFeature marking.
     *  Wave 4: rigid prefab material is ALWAYS a full cube - the fractional word
     *  of the cell is pinned to 8/8+FLAG_PINNED_FULL so a pad stamped onto
     *  fractional terrain reads (mesh, physics, raycast, save) as flat floor
     *  and no later pass can re-fractionalize it. */
    private void put(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY - 1) return;
        if (id != 0) {
            c.setBlockRaw(lx, wy, lz, id);
            c.setFracRaw(lx, wy, lz, Chunk.FLAG_PINNED_FULL);
        } else {
            c.setBlockRaw(lx, wy, lz, 0);
            c.setFracRaw(lx, wy, lz, (byte) 0);
        }
    }

    /** Chunk-slice write + non-cube form word (form bits 0..5, yaw quarter 6..7). */
    private void putForm(Chunk c, int wx, int wy, int wz, int id, int form, int yawQuarter) {
        put(c, wx, wy, wz, id);
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY - 1) return;
        if (id != 0 && form > 0 && form <= 12) c.setShape(lx, wy, lz, form | (yawQuarter << 6));
    }

    /** Only overwrites air (fixture-safe placement). */
    private void putIfAir(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY - 1) return;
        if (c.getBlock(lx, wy, lz) == 0) c.setBlockRaw(lx, wy, lz, id);
    }

    /** Foundation extrusion: load-bearing fill down to solid ground (no floating
     *  geometry). Wave 4: the fill beneath a rigid pad is pinned full-height so
     *  fractional terrain can never leave a slit under the pad. */
    private void foundation(Chunk c, int wx, int wy, int wz, int material) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15) return;
        int ground = gen.heightAt(wx, wz);
        for (int y = Math.min(wy - 1, Math.max(ground, 1)); y > 0; y--) {
            int cur = c.getBlock(lx, y, lz);
            if (cur != 0 && Blocks.solid(cur) && !Blocks.liquid(cur)) break;
            c.setBlockRaw(lx, y, lz, material);
            c.setFracRaw(lx, y, lz, Chunk.FLAG_PINNED_FULL);   // Wave 4: pinned full
        }
    }

    /** Marks the footprint column so trees/flora never punch through the prefab. */
    private void noFeature(Chunk c, int wx, int wz) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx >= 0 && lx <= 15 && lz >= 0 && lz <= 15) c.markNoFeature(lx, lz);
    }

    /** Per-stratum weathering replacement block (Region-Bible decay rules). */
    private int weather(MacroSiteRegistry.ReservedSite s, Rng rng, int base) {
        if (base == 0) return 0;
        return switch (s.stratum) {
            case 1 -> rng.chance(0.16) ? (rng.chance(0.5) ? Blocks.MOSSY_STONE_BRICKS : Blocks.MOSS_BLOCK) : base;
            case 2 -> rng.chance(0.24) ? (rng.chance(0.5) ? Blocks.SOOT_BASALT_STEEL : Blocks.WET_SOOT) : base;
            case 3 -> rng.chance(0.10) ? Blocks.ABYSSAL_CHITIN : base;
            case 4, 5 -> rng.chance(0.12) ? Blocks.GLOOM_VEIN_STONE : base;
            default -> base;
        };
    }

    /** Registers a macro-turbine position once (the 3 dam sluice turbines). */
    private void registerTurbine(int wx, int wy, int wz) {
        for (int[] t : world.macroTurbines)
            if (t[0] == wx && t[1] == wy && t[2] == wz) return;
        world.macroTurbines.add(new int[]{wx, wy, wz});
    }

    /** Lore loot anchor (consumed by Main's proximity materializer). */
    private void registerLoot(int wx, int wy, int wz, String lore) {
        bf.game.ItemRegistry ir = bf.game.ItemRegistry.get();
        int tablet = ir.resolve("archive_tablet");
        if (tablet > 0) world.pendingLoot.add(new long[]{wx, wy, wz, tablet, 1, 0});
        world.pendingLootLore.put(StructureLoader.posKey(wx, wy, wz), lore);
    }

    private boolean ownsCell(Chunk c, int wx, int wz) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        return lx >= 0 && lx <= 15 && lz >= 0 && lz <= 15;
    }

    /** Deterministic site salt from a double coordinate. */
    private static int siteSalt(double v) {
        return (int) (Double.doubleToLongBits(v) & 0xFFFF);
    }

    /** Absolute angular distance between two compass degrees (0..180). */
    private static double angDist(double a, double b) {
        double d = Math.abs(a - b) % 360.0;
        return Math.min(d, 360.0 - d);
    }

    // ------------------------------------------------------------------ 1. The Great Sluice Dam

    /**
     * A circular gravity retention dam around the Dam Valley: ring wall R=64,
     * thickness 16 -> 10 tapering with height, base padY-4 to crest padY+30,
     * three sluice-gate tunnels bored through the wall at 120-degree spacing
     * (grate floor + turbine machine cell + sodium lintel), a slab crest road
     * with hazard parapet + sodium floodlights every 60 degrees, and moss
     * overgrowth draping the inner face (the retained water itself is the
     * worldgen spillway pools - stamped water above a flat pad would spill).
     */
    private void stampDam(MacroSiteRegistry.ReservedSite s, Chunk c) {
        int cx = (int) Math.round(s.cx), cz = (int) Math.round(s.cz);
        int R = 64, baseY = s.padY - 4, crestY = s.padY + 30;
        int bx = c.cx * 16, bz = c.cz * 16;
        Rng rng = Rng.seed2(gen.seed(), 0xD4A1, siteSalt(s.cx), siteSalt(s.cz));

        for (int x = bx; x < bx + 16; x++)
            for (int z = bz; z < bz + 16; z++) {
                double d = Math.hypot(x - s.cx, z - s.cz);
                if (d > R + 10) continue;
                noFeature(c, x, z);
                double ang = Math.toDegrees(Math.atan2(z - s.cz, x - s.cx));
                double a2 = ((ang % 360.0) + 360.0) % 360.0;
                // three sluice gates at 60/180/300 degrees (120-degree spacing)
                double dGate = Math.min(Math.min(angDist(a2, 60), angDist(a2, 180)), angDist(a2, 300));
                boolean inGate = dGate < 6.5 && d > R - 14 && d < R + 14;

                // ---- ring wall ----
                if (d > R - 9 && d < R + 9) {
                    for (int y = baseY; y <= crestY; y++) {
                        double t = (y - baseY) / (double) (crestY - baseY);
                        double half = 8 - 3 * t;                       // taper 16 -> 10 thick
                        if (Math.abs(d - R) <= half) {
                            boolean carve = inGate && y > baseY + 1 && y < baseY + 16;  // sluice tunnel bore
                            if (!carve) {
                                int mat = weather(s, rng, y < baseY + 6 ? Blocks.STONE_BRICKS : Blocks.POURED_CONCRETE);
                                put(c, x, y, z, mat);
                            } else {
                                put(c, x, y, z, 0);                    // the gate tunnel bore
                            }
                        }
                    }
                    foundation(c, x, baseY, z, Blocks.STONE_BRICKS);
                    // crest road: slab walkway + hazard parapet on the outer lip
                    putForm(c, x, crestY + 1, z, Blocks.POURED_CONCRETE, 1, 0);      // slab crest road
                    if (d >= R + 5.2) putForm(c, x, crestY + 1, z, Blocks.HAZARD_ENAMEL, 11, 0); // trim parapet
                // ---- gate tunnel floor + lintel lighting ----
                    if (inGate) {
                        put(c, x, baseY, z, Blocks.INDUSTRIAL_FLOOR_GRATE);          // tunnel grate floor
                        put(c, x, baseY + 1, z, 0);                                  // bore clearance
                        if (d > R + 5) putIfAir(c, x, baseY + 16, z, Blocks.HIGHBAY_SODIUM_PANEL);
                    }
                }

                // ---- sodium floodlights every 60 degrees on the crest ----
                if (d > R + 4 && d < R + 8) {
                    if (Math.abs(a2 % 60.0) < 1.6 || Math.abs(a2 % 60.0 - 60.0) < 1.6)
                        putIfAir(c, x, crestY + 2, z, Blocks.HIGHBAY_SODIUM_PANEL);
                }

                // mossy apron ring + vines under the crest (S1 overgrowth)
                if (s.stratum == 1 && d > R - 10 && d < R - 8.6 && rng.chance(0.10))
                    putIfAir(c, x, baseY + 12, z, Blocks.VINE);
            }

        // ---- the 3 sluice turbines: explicit cells on each gate centerline
        //      (inner bore end) - repair gameplay reads them as a fixed trio ----
        for (int gate : new int[]{60, 180, 300}) {
            double rad = Math.toRadians(gate);
            int tx = cx + (int) Math.round(Math.cos(rad) * (R - 6));
            int tz = cz + (int) Math.round(Math.sin(rad) * (R - 6));
            put(c, tx, baseY + 1, tz, Blocks.WATERWHEEL_GENERATOR);
            if (ownsCell(c, tx, tz)) registerTurbine(tx, baseY + 1, tz);
        }
        // lore anchor: the Dam's own vignette
        if (ownsCell(c, cx, cz + R - 6))
            registerLoot(cx, s.padY + 1, cz + R - 6,
                    "GREAT SLUICE DAM: 'THREE TURBINES HELD THE VALLEY'S POWER. REPAIR THEM AND THE GLOOM RECEDES.'");
    }

    // ------------------------------------------------------------------ 2. Excavator-09

    /**
     * The 120 m frozen bucket-wheel excavator on the canyon rim: twin girder
     * track beds 64 long, a riveted-steel hull with ceramic cab, an inclined
     * 45-degree bucket boom with wheel + teeth, a counterweight house and a
     * conveyor spine. Transformer + floodlight anchors live at the hull.
     */
    private void stampExcavator(MacroSiteRegistry.ReservedSite s, Chunk c) {
        int cx = (int) Math.round(s.cx), cz = (int) Math.round(s.cz);
        int padY = s.padY;
        int bx = c.cx * 16, bz = c.cz * 16;
        Rng rng = Rng.seed2(gen.seed(), 0xE2C9, siteSalt(s.cx), siteSalt(s.cz));

        for (int x = bx; x < bx + 16; x++)
            for (int z = bz; z < bz + 16; z++) {
                int lx = x - cx, lz = z - cz;                 // rig-local frame, tracks along X
                if (Math.abs(lx) > 44 || Math.abs(lz) > 16) continue;
                noFeature(c, x, z);

                // twin track beds (girder runs + pad plates every 6 m)
                if ((Math.abs(lz - 12) < 2 || Math.abs(lz + 12) < 2) && Math.abs(lx) <= 32) {
                    putForm(c, x, padY, z, Blocks.WEATHERED_IRON, 8, 0);       // girder track
                    if (Math.floorMod(lx, 6) == 0) put(c, x, padY + 1, z, Blocks.MONOLITH_PLATING);
                    foundation(c, x, padY, z, Blocks.SMOOTH_STONE);
                }

                // hull box 24 x 16 x 12, hollow interior
                if (Math.abs(lx) <= 12 && Math.abs(lz) <= 8) {
                    for (int y = padY + 2; y <= padY + 13; y++) {
                        boolean shell = Math.abs(lx) >= 11 || Math.abs(lz) >= 7 || y == padY + 2 || y == padY + 13;
                        int mat = shell
                                ? weather(s, rng, y == padY + 13 ? Blocks.CUSHIONED_BULKHEAD : Blocks.FOUNDRY_RIVETED_STEEL)
                                : 0;
                        put(c, x, y, z, mat);
                        if (shell && y == padY + 7 && Math.floorMod(lx + 12, 4) == 2)
                            putIfAir(c, x, y + 1, z, Blocks.BULKHEAD_CAGE_LAMP);       // hull band lighting
                    }
                    if (Math.abs(lx) <= 12 && Math.abs(lz) <= 8) foundation(c, x, padY + 2, z, Blocks.STONE_BRICKS);
                    // interior deck grate on the mid course
                    if (Math.abs(lx) <= 10 && Math.abs(lz) <= 6)
                        put(c, x, padY + 5, z, Blocks.INDUSTRIAL_FLOOR_GRATE);
                }

                // ceramic control cab on the forward hull
                if (lx >= 9 && lx <= 15 && Math.abs(lz) <= 4) {
                    for (int y = padY + 14; y <= padY + 19; y++) {
                        boolean shell = lx == 9 || lx == 15 || Math.abs(lz) == 4 || y == padY + 14 || y == padY + 19;
                        int mat = shell ? (y == padY + 19 ? Blocks.HAZARD_ENAMEL : Blocks.SPIRE_CERAMIC) : 0;
                        if (shell && y > padY + 15 && y < padY + 19 && (lx == 15 || Math.abs(lz) == 4))
                            mat = Blocks.PRESSURE_GLASS;                     // cab windows
                        put(c, x, y, z, mat);
                    }
                }

                // inclined bucket boom (45-degree spine + lattice) toward +X
                if (lx > 12 && lx <= 40) {
                    int dz2 = lz * lz;
                    if (dz2 <= 9) {
                        int rise = (lx - 12) / 2;                              // 1 up per 2 out (26-degree reach)
                        for (int y = padY + 13 + rise; y <= padY + 14 + rise; y++)
                            putForm(c, x, y, z, Blocks.RUSTED_PIPES, 4, 0);   // sloped boom spine
                        if ((lx % 3 == 0) && Math.abs(lz) == 3)
                            putForm(c, x, padY + 13 + rise + 1, z, Blocks.CONDUIT_TRIM, 8, 0); // lattice ties
                    }
                    // bucket wheel head at the boom end
                    if (lx >= 36) {
                        double dw = Math.hypot(lx - 39, lz);
                        if (dw < 6.5 && dw > 4.5)
                            put(c, x, padY + 13 + ((36 - 12) / 2) + 2, z,
                                    weather(s, rng, Blocks.WEATHERED_IRON));
                        if (dw <= 4.5 && Math.abs(dw - 3.0) < 1.2)
                            putForm(c, x, padY + 13 + 12 + 2, z, Blocks.FOUNDRY_RIVETED_STEEL, 6, 0); // teeth
                    }
                }

                // counterweight house behind the hull
                if (lx <= -12 && lx >= -18 && Math.abs(lz) <= 7) {
                    for (int y = padY + 2; y <= padY + 9; y++)
                        put(c, x, y, z, weather(s, rng, Blocks.OXIDIZED_COPPER_PLATE));
                    if (ownsCell(c, x, z)) foundation(c, x, padY + 2, z, Blocks.STONE_BRICKS);
                }

                // conveyor spine off the +Z side
                if (lz >= 9 && lz <= 15 && Math.abs(lx) <= 14) {
                    int rise = (lz - 9) / 3;
                    putForm(c, x, padY + 2 + rise, z, Blocks.CONDUIT_TRIM, 4, 1);
                }
            }

        // anchors: transformer + field console + floodlights at the hull flanks
        int[][] fixtures = {
                {cx - 14, padY + 1, cz + 10, Blocks.CAMP_TRANSFORMER_BOX},
                {cx + 2, padY + 14, cz - 9, Blocks.OSCILLOSCOPE_FIELD_CONSOLE},
                {cx + 26, padY + 1, cz - 14, Blocks.FLOODLIGHT_TOWER},
                {cx + 26, padY + 1, cz + 14, Blocks.FLOODLIGHT_TOWER},
        };
        for (int[] f : fixtures) {
            put(c, f[0], f[1], f[2], f[3]);
            foundation(c, f[0], f[1], f[2], Blocks.STONE_BRICKS);
        }
        if (ownsCell(c, cx, cz))
            registerLoot(cx, padY + 14, cz,
                    "EXCAVATOR-09: 'THE RIG FROZE MID-CUT. THE ORE IT CAME FOR IS STILL DOWN THERE.'");
    }

    // ------------------------------------------------------------------ 3. Abyssal Sump-Cathedral

    /**
     * The submerged cathedral in the flooded basin (floor padY=30, water to
     * 62): a basalt nave with corbel-arch buttresses and glowing cyan window
     * veins, a verdigris roof, a bell tower with a pressure-glass lantern,
     * an altar dynamo + loot pod, and barnacled weathering. Interior carves
     * into a dry air pocket beneath the flooded basin.
     */
    private void stampCathedral(MacroSiteRegistry.ReservedSite s, Chunk c) {
        int cx = (int) Math.round(s.cx), cz = (int) Math.round(s.cz);
        int floorY = s.padY;
        int bx = c.cx * 16, bz = c.cz * 16;
        Rng rng = Rng.seed2(gen.seed(), 0x5A7C, siteSalt(s.cx), siteSalt(s.cz));
        int naveHalf = 19, naveLen = 34, wallTop = floorY + 14, ridgeY = floorY + 20;

        for (int x = bx; x < bx + 16; x++)
            for (int z = bz; z < bz + 16; z++) {
                int lx = x - cx, lz = z - cz;                 // nave axis along Z
                if (Math.abs(lx) > naveHalf + 6 || Math.abs(lz) > naveLen + 8) continue;
                noFeature(c, x, z);
                boolean inNave = Math.abs(lx) <= naveHalf && Math.abs(lz) <= naveLen;

                // The nave stays FLOODED (submerged cathedral - the worldgen
                // flood fill owns the interior; a carved air pocket under the
                // water table would slowly drain through the fluid solver).
                // Walls/columns/altar replace water; the bell tower below keeps
                // its SEALED air shaft (fully enclosed by basalt + glass).

                // floor: basalt with grate inlay down the aisle
                if (inNave) {
                    put(c, x, floorY, z, weather(s, rng, Blocks.BASALT));
                    if (Math.abs(lx) <= 1) put(c, x, floorY, z, Blocks.INDUSTRIAL_FLOOR_GRATE);
                    foundation(c, x, floorY, z, Blocks.STONE_BRICKS);
                }

                // side walls with buttresses + arched glowing windows
                if (inNave && (Math.abs(lx) == naveHalf || Math.abs(lz) == naveLen)) {
                    boolean buttress = Math.floorMod(lz + 100, 8) < 2 || Math.floorMod(lx + 100, 8) < 2;
                    for (int y = floorY + 1; y <= wallTop; y++) {
                        boolean window = y >= floorY + 6 && y <= floorY + 10
                                && !buttress && Math.floorMod(lz + lx + 100, 6) >= 3;
                        int mat;
                        if (window) mat = Blocks.ARC_CONDUIT_CORE;          // glowing cyan window veins
                        else if (buttress) mat = weather(s, rng, Blocks.BASALT);
                        else mat = weather(s, rng, Blocks.STONE_BRICKS);
                        put(c, x, y, z, mat);
                    }
                    if (buttress) putForm(c, x, wallTop, z, Blocks.BASALT, 9, 0);   // corbel arch crown
                }
                // freestanding buttress arches outside the walls
                if (!inNave && Math.abs(lx) == naveHalf + 3 && Math.abs(lz) <= naveLen
                        && Math.floorMod(lz + 100, 8) < 2) {
                    for (int y = floorY + 1; y <= wallTop - 2; y++)
                        put(c, x, y, z, weather(s, rng, Blocks.BASALT));
                }

                // verdigris roof: two slopes rising to the ridge
                if (inNave && Math.abs(lz) <= naveLen - 1) {
                    int rise = Math.max(0, naveHalf - Math.abs(lx));   // 0 at eave, ~19 at ridge
                    int roofY = wallTop + Math.round(rise * 0.30f);
                    putForm(c, x, roofY, z, Blocks.OXIDIZED_COPPER, 4, lx > 0 ? 3 : 1);  // slope roof pans
                    if (Math.abs(lx) == 0) put(c, x, ridgeY - 1, z, Blocks.BRUSHED_BRASS);  // ridge finial
                }

                // interior column rows
                if (inNave && (Math.abs(lx) == 8) && Math.floorMod(lz + 100, 6) == 0)
                    for (int y = floorY + 1; y <= wallTop - 2; y++)
                        putForm(c, x, y, z, Blocks.BASALT, 7, 0);              // columns

                // altar + optic ring at the apse
                if (Math.abs(lx) <= 3 && lz == naveLen - 4) {
                    put(c, x, floorY + 1, z, Blocks.OXIDIZED_COPPER_PLATE);
                    if (lx == 0) put(c, x, floorY + 2, z, Blocks.DYNAMO_CORE);
                    if (Math.abs(lx) == 2) put(c, x, floorY + 2, z, Blocks.OPTIC_CYAN);
                }
            }

        // bell tower + lantern at the entry facade
        for (int x = bx; x < bx + 16; x++)
            for (int z = bz; z < bz + 16; z++) {
                int lx = x - cx, lz = z - cz;
                if (Math.abs(lx) > 6 || lz < -naveLen - 10 || lz > -naveLen - 1) continue;
                noFeature(c, x, z);
                for (int y = floorY + 1; y <= floorY + 30; y++) {
                    boolean shell = Math.abs(lx) == 6 || lz == -naveLen - 1 || lz == -naveLen - 10 || y == floorY + 30;
                    int mat = shell ? weather(s, rng, Blocks.BASALT) : 0;
                    if (y > floorY + 24 && (Math.abs(lx) == 6 || lz == -naveLen - 1 || lz == -naveLen - 10))
                        mat = Blocks.PRESSURE_GLASS;                     // lantern glazing
                    put(c, x, y, z, mat);
                }
                put(c, x, floorY, z, Blocks.BASALT);
                foundation(c, x, floorY, z, Blocks.STONE_BRICKS);
            }
        // lantern cage lamps + loot pod + lore
        putIfAir(c, cx - 2, floorY + 26, cz - naveLen - 5, Blocks.BULKHEAD_CAGE_LAMP);
        putIfAir(c, cx + 2, floorY + 26, cz - naveLen - 5, Blocks.BULKHEAD_CAGE_LAMP);
        put(c, cx, floorY + 1, cz - naveLen - 6, Blocks.ORBITAL_LOOT_POD);
        foundation(c, cx, floorY + 1, cz - naveLen - 6, Blocks.STONE_BRICKS);
        if (ownsCell(c, cx, cz - naveLen - 6))
            registerLoot(cx, floorY + 2, cz - naveLen - 6,
                    "ABYSSAL SUMP-CATHEDRAL: 'DR. OKAFOR SEALED HIMSELF IN WHEN THE VALVES FAILED. POWER THE PUMP; DRAIN THE TRENCH.'");
    }

    // ------------------------------------------------------------------ 4. Crown Tether Drum

    /**
     * The Act IV finale setpiece atop the Fractured Spire crown: a 40 m
     * ceramic tether drum on a brass spine, four cat's-cradle cable ties, the
     * Split Mirror Hall (four optic mirror pillars around the spool) and
     * transformer/floodlight/console anchors.
     */
    private void stampDrum(MacroSiteRegistry.ReservedSite s, Chunk c) {
        int cx = (int) Math.round(s.cx), cz = (int) Math.round(s.cz);
        int padY = s.padY;
        int bx = c.cx * 16, bz = c.cz * 16;
        Rng rng = Rng.seed2(gen.seed(), 0xC40D, siteSalt(s.cx), siteSalt(s.cz));
        int R = 16, topY = padY + 24;

        for (int x = bx; x < bx + 16; x++)
            for (int z = bz; z < bz + 16; z++) {
                int lx = x - cx, lz = z - cz;
                if (Math.abs(lx) > 22 || Math.abs(lz) > 22) continue;
                noFeature(c, x, z);
                double d = Math.hypot(lx, lz);

                // crown platform
                if (d <= 21) {
                    put(c, x, padY, z, weather(s, rng, Math.abs(lx) % 6 == 0 || Math.abs(lz) % 6 == 0
                            ? Blocks.BRUSHED_BRASS : Blocks.SPIRE_CERAMIC));
                    foundation(c, x, padY, z, Blocks.STONE_BRICKS);
                }

                // drum shell + brass rims + hollow core
                if (d <= R + 1) {
                    for (int y = padY + 4; y <= topY; y++) {
                        boolean shell = d > R - 3;
                        boolean rim = y == padY + 4 || y == topY || y == padY + 14;
                        if (shell) {
                            int mat = rim ? Blocks.BRUSHED_BRASS : weather(s, rng, Blocks.SPIRE_CERAMIC);
                            put(c, x, y, z, mat);
                        } else if (y < topY - 1) {
                            put(c, x, y, z, 0);                          // hollow drum interior
                        }
                    }
                    if (d <= 2) put(c, x, padY + 4 + (topY - padY - 4) / 2, z, Blocks.DYNAMO_CORE);
                    if (d <= 1 && lz == 0 && lx == 0) put(c, x, topY - 2, z, Blocks.CAMP_TRANSFORMER_BOX);
                }

                // cat's-cradle tether cables: girder lines from the drum top
                // corners to the platform corners
                int h = topY + 1 - padY;
                if (Math.abs(lx) == 21 || Math.abs(lz) == 21) {
                    // diagonal cable: parametric from (0,topY+1) to (±21, padY+1)
                    double k = (21.0 - d) / 21.0;                        // 0 at corner, 1 at center
                    int cableY = padY + 1 + (int) Math.round((topY + 1 - padY - 1) * (1.0 - k));
                    if ((Math.abs(lx) == Math.abs(lz)) && cableY > padY)
                        putForm(c, x, cableY, z, Blocks.WEATHERED_IRON, 8, Math.abs(lx) == Math.abs(lz) ? (lx > 0 ? 0 : 1) : 0);
                }

                // Split Mirror Hall: four optic mirror pillars around the drum
                if ((Math.abs(lx) == 12) && (Math.abs(lz) == 12)) {
                    for (int y = padY + 1; y <= padY + 10; y++)
                        putForm(c, x, y, z, Blocks.OPTIC_CYAN, 7, 0);    // mirror pillars
                }
                // mirror pylon bases
                if (Math.abs(lx) == 12 && Math.abs(lz) == 12)
                    foundation(c, x, padY, z, Blocks.STONE_BRICKS);

                // sodium floodlight ring at the platform edge
                if (d > 19 && d < 21 && ((lx + lz) % 10 == 0))
                    putIfAir(c, x, padY + 1, z, Blocks.HIGHBAY_SODIUM_PANEL);
            }

        // console + loot anchors
        put(c, cx + 4, padY + 1, cz, Blocks.OSCILLOSCOPE_FIELD_CONSOLE);
        if (ownsCell(c, cx, cz))
            registerLoot(cx + 4, padY + 2, cz,
                    "CROWN TETHER DRUM: 'ALIGN THE MIRROR HALL. BURN THE SEAL. SOLIS-ZERO WAITS ABOVE.'");
    }
}
