package bf.world;

import bf.game.Blocks;
import bf.util.Noise;
import bf.util.Rng;
import bf.world.gen.MacroSiteRegistry;
import bf.world.gen.StrataLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic world generation: 18 biomes, mountain ridges, rivers, caves,
 * ore veins, biome-specific trees/flora, oceans with kelp and coral, and
 * naturally generated infrastructure (villages, farms, wells, paths, ruins,
 * desert pyramids, underground vaults, witch huts).
 *
 * Two-stage design kills the classic "void hole" bug: terrain is generated
 * chunk-by-chunk independently; features (trees etc.) and structures are
 * stamped only after all 8 neighbors have terrain, and features never
 * overwrite existing blocks - so nothing can ever punch a hole through the
 * bottom of the world.
 */
public final class WorldGen {

    /** Phase 3C: physics-verified ruin engine (wired by World after construction). */
    public bf.world.gen.RuinGenerator ruins;
    /** Phase 8: macro-region landmark structure loader (boot-parsed, stamped per chunk). */
    public bf.world.gen.StructureLoader landmarks;
    /** Stage B: concentric strata topology + alien landform shaping (strata_layout.json). */
    public StrataLayout strata;
    /** Stage B: macro-landmark / sump / camp-socket reservation pre-pass (macro_sites.json). */
    public MacroSiteRegistry macroSites;
    /** Stage C3: the four .strata_prefab macro landmarks (wired by World). */
    public bf.world.gen.MacroPrefabStamper macroPrefabs;
    /** Stage C6: enemy-camp socket stamping (wired by World). */
    public bf.world.gen.CampSpawner campSpawner;
    /** Stage C1: per-column water plane override (drained sectors flood to
     *  the ledger's waterLevel, not the global sea level). Wired by Main from
     *  the RegionSectorState; null = the classic global SEA plane. */
    private WaterPlane waterPlane;

    /** Stage C1: per-column water plane provider (see setWaterPlane). */
    public interface WaterPlane { int at(int x, int z); }

    /** Installs the sector-aware water plane (null restores the global SEA). */
    public void setWaterPlane(WaterPlane p) { this.waterPlane = p; }

    public static final int SEA = 62;
    public static final int WORLD_BOTTOM = 0;

    // Biome ids (keep in sync with NAMES)
    public static final int DEEP_OCEAN = 0, OCEAN = 1, RIVER = 2, BEACH = 3, STONY_SHORE = 4,
            PLAINS = 5, FOREST = 6, BIRCH_FOREST = 7, TAIGA = 8, SNOWY_PLAINS = 9,
            DESERT = 10, BADLANDS = 11, SAVANNA = 12, SWAMP = 13, JUNGLE = 14,
            MOUNTAINS = 15, SNOWY_PEAKS = 16, CHERRY_GROVE = 17;

    public static final String[] NAMES = {
            "Deep Ocean", "Ocean", "River", "Beach", "Stony Shore",
            "Plains", "Forest", "Birch Forest", "Taiga", "Snowy Plains",
            "Desert", "Badlands", "Savanna", "Swamp", "Jungle",
            "Mountains", "Snowy Peaks", "Cherry Grove"};

    private final long seed;
    private final Noise nCont, nEros, nRidge, nMount, nDetail, nTemp, nHumid, nRiver,
            nBad, nPatch, nCaveA, nCaveB, nCheese, nClay, nCherry;

    /** Region -> stamped building list cache (deterministic structure layout). */
    private static final int REGION = 24;
    private final Map<Long, List<Building>> regionCache = new LinkedHashMap<>();

    private static final class Building {
        final int type; // 0 hut, 1 farm, 2 well, 3 lamp, 4 ruins, 5 pyramid, 6 vault, 7 witch hut
        final int x, z, w, d;   // world footprint (x,z = min corner)
        final int y;            // ground/floor level
        final int variant;
        Building(int type, int x, int z, int w, int d, int y, int variant) {
            this.type = type; this.x = x; this.z = z; this.w = w; this.d = d; this.y = y; this.variant = variant;
        }
    }

    public WorldGen(long seed) {
        this.seed = seed;
        // Stage B (Sprint 3B): the concentric-strata topology + alien landform
        // math and the macro-site reservation pre-pass. Both load their data
        // from resources/worldgen/*.json and are deterministic per seed.
        this.strata = StrataLayout.load(seed);
        this.macroSites = MacroSiteRegistry.load(seed);
        nCont = new Noise(seed ^ 0xC0FFE);
        nEros = new Noise(seed ^ 0xE405);
        nRidge = new Noise(seed ^ 0x21D6E);
        nMount = new Noise(seed ^ 0x4E0A7);
        nDetail = new Noise(seed ^ 0xDE1A1);
        nTemp = new Noise(seed ^ 0x7E4D);
        nHumid = new Noise(seed ^ 0x481D);
        nRiver = new Noise(seed ^ 0x21EE2);
        nBad = new Noise(seed ^ 0xBA11);
        nPatch = new Noise(seed ^ 0x9A7C4);
        nCaveA = new Noise(seed ^ 0xCA2E1);
        nCaveB = new Noise(seed ^ 0xCA2E2);
        nCheese = new Noise(seed ^ 0xC4EE5);
        nClay = new Noise(seed ^ 0xC1A7);
        nCherry = new Noise(seed ^ 0xC4E27);
    }

    public long seed() { return seed; }

    private static double ss(double a, double b, double x) {
        double t = Math.clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    // ------------------------------------------------------------------ terrain

    public double terrainHeight(int x, int z) {
        // Stage B pipeline: legacy eroded-core mass -> strata landforms
        // (tilted slabs / hex benches / trench / spires / rift faults, with
        // ring-boundary Hermite blends) -> macro-site carve profiles. The
        // whole chain is pure + continuous, so chunk seams stay impossible.
        double h = legacyTerrainHeight(x, z);
        h = strata.shape(x, z, h);
        h = macroSites.carve(x, z, h);
        return Math.clamp(h, 8.0, 190.0);
    }

    /** The pre-Stage-B eroded-core heightfield (continents, ridges, rivers,
     *  badlands) - still the mass every landform recipe shapes. */
    private double legacyTerrainHeight(int x, int z) {
        double cont = nCont.fbm2(x / 950.0, z / 950.0, 11, 5);
        double ero = nEros.fbm2(x / 520.0, z / 520.0, 12, 4);
        double ridge = nRidge.ridged2(x / 300.0, z / 300.0, 13, 5);
        double hills = nDetail.fbm2(x / 95.0, z / 95.0, 14, 4);
        double mMask = ss(0.0, 0.45, nMount.fbm2(x / 600.0, z / 600.0, 15, 3)) * ss(-0.05, 0.3, cont);

        double h;
        if (cont < 0) {
            h = 63 + cont * 34 + hills * 3.5;
        } else {
            h = 63 + cont * 26 + hills * 7 * (0.6 + 0.4 * ero * 0.5 + 0.4);
            h += ridge * 95 * mMask;
        }
        // rivers carve down to just below sea level
        if (h > SEA - 1) {
            double rv = nRiver.fbm2(x / 760.0, z / 760.0, 16, 3);
            double river = 1.0 - ss(0.015, 0.055, Math.abs(rv));
            if (river > 0) {
                double target = SEA - 2 - 2 * river;
                h = lerp(h, target, Math.min(1.0, river * 1.8) * ss(SEA + 1, SEA + 12, h));
            }
        }
        // badlands mesa lift
        double bad = nBad.fbm2(x / 420.0, z / 420.0, 17, 3);
        if (bad > 0.55 && h > SEA) h += (bad - 0.55) * 34 * ss(0.45, 0.75, nTemp.fbm2(x / 750.0, z / 750.0, 18, 3));

        return h;
    }

    public int groundHeight(int x, int z) { return (int) Math.round(terrainHeight(x, z)); }

    /** Wave 4: the exact continuous terrain height (the fractional generator's
     *  source of truth; groundHeight/heightAt remain the rounded legacy alias). */
    public double exactHeightAt(int x, int z) { return terrainHeight(x, z); }

    /** Terrain height alias used by the density field builder. */
    public int heightAt(int x, int z) { return groundHeight(x, z); }

    // ---- smooth-mode field API (consumed by bf.world.DensityField) ----

    /**
     * Corner density at a lattice point, in [0, 1]: values >= 0.5 are the solid
     * side, 0.5 is the surface, small detail noise keeps smooth terrain organic,
     * caves carve to 0. The 4-arg form reuses a precomputed terrain height.
     */
    public float cornerDensity(int x, int y, int z) { return cornerDensity(x, y, z, groundHeight(x, z)); }

    public float cornerDensity(int x, int y, int z, int h) {
        if (y < 0) return 1f;
        if (y >= Chunk.SY) return 0f;
        int dist = h - y; // >0 below ground, <0 above
        float d;
        if (dist > 2) d = 1f;
        else if (dist < -2) d = 0f;
        else d = 0.5f + dist * 0.25f;
        if (Math.abs(dist) <= 3) {
            double n = nDetail.fbm3(x / 33.0, y / 24.0, z / 33.0, 31, 2);
            d += (float) (n * 0.16);
        }
        if (y > 5 && y <= h && caveAt(x, y, z) > 0.5f) d = 0f;
        return (float) Math.clamp(d, 0f, 1f);
    }

    public int biomeAt(int x, int z) {
        int h = groundHeight(x, z);
        return biomeAt(x, z, h);
    }

    public int biomeAt(int x, int z, int h) {
        double t = nTemp.fbm2(x / 750.0, z / 750.0, 18, 3) * 0.5 + 0.5;
        double hu = nHumid.fbm2(x / 620.0, z / 620.0, 19, 3) * 0.5 + 0.5;
        double bad = nBad.fbm2(x / 420.0, z / 420.0, 17, 3);
        double rv = nRiver.fbm2(x / 760.0, z / 760.0, 16, 3);
        boolean river = Math.abs(rv) < 0.035 && h >= SEA - 3 && h < 90;

        if (h < SEA - 14) return DEEP_OCEAN;
        if (h < SEA) return OCEAN;
        if (river) return RIVER;
        if (h <= SEA + 1) return t < 0.22 ? SNOWY_PLAINS : (ss(0.3, 0.55, nMount.fbm2(x / 600.0, z / 600.0, 15, 3)) > 0.5 ? STONY_SHORE : BEACH);
        if (h > 142) return SNOWY_PEAKS;
        if (h > 108) return MOUNTAINS;
        if (bad > 0.62 && t > 0.45) return BADLANDS;
        if (t < 0.22) return hu > 0.5 ? TAIGA : SNOWY_PLAINS;
        if (t > 0.72) return hu < 0.35 ? DESERT : SAVANNA;
        if (hu > 0.72) return t > 0.55 ? JUNGLE : SWAMP;
        if (hu > 0.5) return FOREST;
        if (hu > 0.36) return BIRCH_FOREST;
        if (nCherry.fbm2(x / 340.0, z / 340.0, 20, 3) > 0.52) return CHERRY_GROVE;
        return PLAINS;
    }

    public static String name(int biome) { return NAMES[Math.floorMod(biome, NAMES.length)]; }

    // ------------------------------------------------------------------ G4.1: stratum classification (HUD-facing)

    /**
     * The STRATUM the world position sits in (1..5, canon numbering):
     * S1 Spillway Shelf (spawn / river valley), S2 Slag Foundry and Basalt
     * Quarry, S3 Abyssal Trench, S4 Cloud Spire, S5 Rift Strata. Delegates to
     * the deterministic StrataLayout classification (ring bands + trench
     * wedges) - identical answer on every query for the same seed.
     */
    public int getStratumAt(int x, int z) {
        return strata != null ? strata.stratumAt(x, z) : 1;
    }

    /** Canon display name of a stratum id (the HUD region badge). */
    public static String stratumLabel(int stratum) {
        return switch (stratum) {
            case 1 -> "SPILLWAY SHELF";
            case 2 -> "SLAG FOUNDRY + BASALT QUARRY";
            case 3 -> "ABYSSAL TRENCH";
            case 4 -> "CLOUD SPIRE";
            default -> "RIFT STRATA";
        };
    }

    /** Convenience for the HUD badge: "STRATUM 1 · SPILLWAY SHELF". */
    public String stratumBadgeAt(int x, int z) {
        int s = getStratumAt(x, z);
        return "STRATUM " + s + " \u00b7 " + stratumLabel(s);
    }

    // ------------------------------------------------------------------ terrain fill

    public void generateTerrain(Chunk c) {
        int bx = c.cx * 16, bz = c.cz * 16;
        c.worldSeed = seed;      // save-database grouping key
        c.modified = false;      // everything below is pristine worldgen, not a player edit
        // cave density grid (step 4 in x/z, 8 in y) with trilinear interpolation
        int gxN = 5, gzN = 5, gyN = 33;
        float[][][] grid = new float[gxN][gyN][gzN];
        for (int gx = 0; gx < gxN; gx++)
            for (int gz = 0; gz < gzN; gz++)
                for (int gy = 0; gy < gyN; gy++)
                    grid[gx][gy][gz] = caveAt(bx + gx * 4, gy * 8, bz + gz * 4);

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = bx + lx, wz = bz + lz;
                // ---- Wave 4: the exact continuous height now DRIVES the column.
                // totalEighths = round(exactH*8) quantizes the surface onto the
                // 1/8 m grid; topY = the cell carrying that surface; fracSteps =
                // the remainder in 1/8 units (1..8, 8 stored as 0 = full cube).
                // The legacy integer aliases groundHeight/heightAt stay untouched
                // (biome, caves and callers keep their old meaning).
                double exactH = terrainHeight(wx, wz);
                int totalEighths = (int) Math.round(exactH * 8);
                int topY = (totalEighths - 1) >> 3;
                int fracSteps = totalEighths - (topY << 3);
                int h = groundHeight(wx, wz);
                int biome = biomeAt(wx, wz, h);
                c.setBiome(lx, lz, biome);
                boolean swamp = biome == SWAMP;
                int localH = topY;
                if (swamp) localH = Math.min(localH, 60 + (int) Math.round(nDetail.fbm2(wx / 60.0, wz / 60.0, 14, 2) * 1.6));
                fracSteps = Math.max(1, Math.min(8, totalEighths - (localH << 3)));   // re-derive after the swamp clamp

                for (int y = 0; y <= localH; y++) {
                    int id = stoneOr(y, wx, wz);
                    if (y == 0) id = Blocks.BEDROCK;
                    else if (y <= 3 && Rng.seed2(seed, 0xBE02, wx * 31 + y, wz).chance(0.4)) id = Blocks.BEDROCK;
                    else if (y < 11) id = (stoneOr(y, wx, wz) == Blocks.TUFF) ? Blocks.TUFF : Blocks.DEEPSLATE;
                    // carve caves (never below y=6, keeps the world floor sealed)
                    if (y > 5 && y <= localH) {
                        float cave = interpGrid(grid, lx, y, lz, gxN, gyN, gzN);
                        if (cave > 0.5f) continue;
                    }
                    c.setBlockRaw(lx, y, lz, id);
                }
                // surface layers (skip if a cave entrance carved the top away)
                if (c.getBlock(lx, localH, lz) == Blocks.STONE || c.getBlock(lx, localH, lz) == Blocks.DEEPSLATE) {
                    applySurface(c, lx, lz, wx, wz, localH, biome);
                }
                // ---- Wave 4: pin the fractional surface onto its cell, but ONLY
                // when the surface survived carving AND is N-class (natural
                // generator terrain - the class World.cellBoxes, Physics, Raycast
                // and the Mesher all agree on). Rigid/machine/caved tops stay
                // full cubes (fracHeight 0).
                int surfId = c.getBlock(lx, localH, lz);
                if (surfId > 0 && Blocks.isNatural(surfId))
                    c.setFracSteps(lx, localH, lz, fracSteps, false);
                // water fill: underwater columns (terrain below sea level) flood DOWNWARD
                // from the surface until the first solid - cave breaches in the ocean
                // floor become deep water instead of dry holes. Stage C1: the plane is
                // the SECTOR's effective level when a drained override is live (the
                // animated drawdown + worldgen agree through RegionSectorState).
                int plane = waterPlane != null ? waterPlane.at(wx, wz) : SEA;
                int waterTop = biome == SWAMP ? Math.min(61, plane) : plane;
                // flood any column whose surface is at or below the water plane (ocean
                // floors, cave breaches, coastal pits); land columns never flood
                if (localH <= waterTop) {
                    boolean cold = biome == SNOWY_PLAINS || biome == TAIGA || biome == SNOWY_PEAKS;
                    for (int y = waterTop; y >= 1; y--) {
                        int cur = c.getBlock(lx, y, lz);
                        if (cur == 0) {
                            c.setBlockRaw(lx, y, lz, (cold && y == waterTop && y >= SEA - 1) ? Blocks.ICE : Blocks.WATER);
                            c.setFlow(lx, y, lz, 8);
                        } else if (cur != Blocks.WATER) {
                            break; // first solid below the surface
                        }
                    }
                }
                c.computeHeight(lx, lz);
            }
        }
        placeOres(c);
        c.stage = Chunk.Stage.TERRAIN;
        c.markDirty();
    }

    private int stoneOr(int y, int wx, int wz) {
        // stone variant patches via low-freq 3D noise
        double p = nPatch.fbm3(wx / 90.0, y / 60.0, wz / 90.0, 21, 2);
        if (y > 11 && p > 0.62) return Blocks.GRANITE;
        if (y > 11 && p < -0.68) return Blocks.DIORITE;
        if (y > 11 && Math.abs(p) < 0.045) return Blocks.ANDESITE;
        return Blocks.STONE;
    }

    private float caveAt(int x, int y, int z) {
        double a = nCaveA.fbm3(x / 130.0, y / 62.0, z / 130.0, 22, 3);
        double b = nCaveB.fbm3(x / 130.0, y / 62.0, z / 130.0, 23, 3);
        double tunnel = (a * a + b * b) < 0.012 ? 1.0 : 0.0;
        // cheese caverns: deep only, smaller and rarer than before (they used to
        // swallow whole regions below the sea floor)
        double cheese = (y >= 8 && y < 34 && nCheese.fbm3(x / 240.0, y / 150.0, z / 240.0, 24, 3) > 0.68) ? 1.0 : 0.0;
        // fade caves near surface so entrances are rare but dramatic
        double fade = 1.0;
        if (y > 100) fade = Math.max(0, 1.0 - (y - 100) / 30.0);
        return (float) Math.clamp(Math.max(tunnel, cheese) * fade, 0, 1);
    }

    private static float interpGrid(float[][][] g, int lx, int y, int lz, int gxN, int gyN, int gzN) {
        double fx = Math.clamp(lx / 4.0, 0, gxN - 1.001), fy = Math.clamp(y / 8.0, 0, gyN - 1.001),
                fz = Math.clamp(lz / 4.0, 0, gzN - 1.001);
        int x0 = (int) fx, y0 = (int) fy, z0 = (int) fz;
        double tx = fx - x0, ty = fy - y0, tz = fz - z0;
        float v = 0;
        for (int dx = 0; dx <= 1; dx++)
            for (int dy = 0; dy <= 1; dy++)
                for (int dz = 0; dz <= 1; dz++) {
                    double w = (dx == 0 ? 1 - tx : tx) * (dy == 0 ? 1 - ty : ty) * (dz == 0 ? 1 - tz : tz);
                    v += g[x0 + dx][y0 + dy][z0 + dz] * w;
                }
        return v;
    }

    private void applySurface(Chunk c, int lx, int lz, int wx, int wz, int h, int biome) {
        // ---- G5.5b: STRATUM-KEYED REGIONAL SURFACES ----
        // S1-S5 paint their canon regional caps (moss concrete terraces,
        // quarry basalt benches, abyssal seabed, spire ceramic, rift shear) in
        // the interior of each stratum; a ~24 m soft ring near a stratum
        // boundary keeps the natural biome surface so the border blends
        // instead of hard-switching.
        if (applyStratumSurface(c, lx, lz, wx, wz, h)) return;
        switch (biome) {
            case DEEP_OCEAN, OCEAN -> {
                double cl = nClay.fbm2(wx / 50.0, wz / 50.0, 25, 2);
                int top = cl > 0.55 ? Blocks.CLAY : (biome == DEEP_OCEAN ? Blocks.GRAVEL : Blocks.SAND);
                c.setBlockRaw(lx, h, lz, top);
                if (c.getBlock(lx, h - 1, lz) == Blocks.STONE || c.getBlock(lx, h - 1, lz) == Blocks.DEEPSLATE)
                    c.setBlockRaw(lx, h - 1, lz, top);
            }
            case RIVER, BEACH -> {
                c.setBlockRaw(lx, h, lz, Blocks.SAND);
                if (h - 1 > 4) c.setBlockRaw(lx, h - 1, lz, Blocks.SAND);
            }
            case STONY_SHORE -> {
                c.setBlockRaw(lx, h, lz, Rng.seed2(seed, 0x5702, wx, wz).chance(0.4) ? Blocks.GRAVEL : Blocks.STONE);
            }
            case DESERT -> {
                c.setBlockRaw(lx, h, lz, Blocks.SAND);
                for (int i = 1; i <= 3; i++) c.setBlockRaw(lx, h - i, lz, i == 3 ? Blocks.SANDSTONE : Blocks.SAND);
            }
            case BADLANDS -> {
                c.setBlockRaw(lx, h, lz, Blocks.RED_SAND);
                for (int i = 1; i <= 6; i++) {
                    int band = Math.floorMod(h - i, 8);
                    int t = band < 2 ? Blocks.ORANGE_TERRACOTTA : band < 4 ? Blocks.TERRACOTTA
                            : band < 5 ? Blocks.YELLOW_TERRACOTTA : band < 7 ? Blocks.RED_TERRACOTTA : Blocks.TERRACOTTA;
                    c.setBlockRaw(lx, h - i, lz, t);
                }
            }
            case SNOWY_PLAINS -> {
                c.setBlockRaw(lx, h, lz, Blocks.SNOW_GRASS);
                if (h - 1 > 4) c.setBlockRaw(lx, h - 1, lz, Blocks.DIRT);
            }
            case TAIGA -> {
                c.setBlockRaw(lx, h, lz, Rng.seed2(seed, 0x9D01, wx, wz).chance(0.25) ? Blocks.PODZOL : Blocks.GRASS);
                if (h - 1 > 4) c.setBlockRaw(lx, h - 1, lz, Blocks.DIRT);
            }
            case SNOWY_PEAKS -> {
                c.setBlockRaw(lx, h, lz, Blocks.SNOW_BLOCK);
                if (h - 1 > 4) c.setBlockRaw(lx, h - 1, lz, Blocks.STONE);
            }
            case MOUNTAINS -> {
                if (h > 120) c.setBlockRaw(lx, h, lz, Blocks.SNOW_BLOCK);
                else if (h > 100) c.setBlockRaw(lx, h, lz, Rng.seed2(seed, 0x6121, wx, wz).chance(0.35) ? Blocks.GRAVEL : Blocks.STONE);
                else {
                    c.setBlockRaw(lx, h, lz, Blocks.GRASS);
                    if (h - 1 > 4) c.setBlockRaw(lx, h - 1, lz, Blocks.DIRT);
                }
            }
            case SWAMP -> {
                int under = c.getBlock(lx, h + 1, lz);
                boolean wet = h < 61 || under == Blocks.WATER;
                c.setBlockRaw(lx, h, lz, wet ? Blocks.MUD : (Rng.seed2(seed, 0x33A1, wx, wz).chance(0.2) ? Blocks.MUD : Blocks.GRASS));
            }
            case JUNGLE -> {
                c.setBlockRaw(lx, h, lz, Rng.seed2(seed, 0x901D, wx, wz).chance(0.3) ? Blocks.PODZOL : Blocks.GRASS);
                if (h - 1 > 4) c.setBlockRaw(lx, h - 1, lz, Blocks.DIRT);
            }
            default -> { // grassy family
                c.setBlockRaw(lx, h, lz, Blocks.GRASS);
                if (h - 1 > 4) c.setBlockRaw(lx, h - 1, lz, Blocks.DIRT);
            }
        }
    }

    private void placeOres(Chunk c) {
        Rng r = Rng.seed2(seed, 0x0BE5, c.cx, c.cz);
        oreVein(c, r, Blocks.COAL_ORE, 14, 40, 130, 5, 9);
        oreVein(c, r, Blocks.IRON_ORE, 10, 20, 90, 4, 7);
        oreVein(c, r, Blocks.COPPER_ORE, 8, 30, 80, 4, 7);
        oreVein(c, r, Blocks.GOLD_ORE, 4, 5, 40, 3, 6);
        oreVein(c, r, Blocks.REDSTONE_ORE, 5, 3, 30, 4, 7);
        oreVein(c, r, Blocks.LAPIS_ORE, 3, 5, 45, 3, 5);
        oreVein(c, r, Blocks.DIAMOND_ORE, 3, 3, 20, 2, 5);
        oreVein(c, r, Blocks.DIRT, 6, 20, 90, 6, 10);
        oreVein(c, r, Blocks.GRAVEL, 5, 20, 90, 6, 10);
        // mountains-only emerald singles
        if (biomeAt(c.cx * 16 + 8, c.cz * 16 + 8) == MOUNTAINS) {
            for (int i = 0; i < 6; i++) {
                int x = r.nextInt(16), z = r.nextInt(16), y = 40 + r.nextInt(70);
                if (c.getBlock(x, y, z) == Blocks.STONE) c.setBlockRaw(x, y, z, Blocks.EMERALD_ORE);
            }
        }
    }

    private void oreVein(Chunk c, Rng r, int ore, int tries, int yMin, int yMax, int sMin, int sMax) {
        for (int t = 0; t < tries; t++) {
            int x = r.nextInt(16), z = r.nextInt(16);
            int y = yMin + r.nextInt(Math.max(1, yMax - yMin));
            int n = sMin + r.nextInt(Math.max(1, sMax - sMin));
            int cx2 = x, cy = y, cz2 = z;
            for (int i = 0; i < n; i++) {
                int cur = c.getBlock(cx2, cy, cz2);
                if (cur == Blocks.STONE || cur == Blocks.DEEPSLATE) c.setBlockRaw(cx2, cy, cz2, ore);
                cx2 = Math.clamp(cx2 + r.nextInt(3) - 1, 0, 15);
                cz2 = Math.clamp(cz2 + r.nextInt(3) - 1, 0, 15);
                cy = Math.clamp(cy + r.nextInt(3) - 1, 1, Chunk.SY - 2);
            }
        }
    }

    // ------------------------------------------------------------------ decorate (stage 2: safe cross-chunk)

    /** Called once all 8 neighbors have TERRAIN. Trees/flora never overwrite blocks. */

    // ------------------------------------------------------------------ G5.5b strata worldgen

    /** True when the stratum painted this column (biome painting skipped). */
    private boolean applyStratumSurface(Chunk c, int lx, int lz, int wx, int wz, int h) {
        int st = getStratumAt(wx, wz);
        if (st < 1 || st > 5) return false;
        // soft border ring: within ~24 m of another stratum the natural biome
        // surface stays (blend band instead of a hard seam)
        int stE = getStratumAt(wx + 24, wz), stW = getStratumAt(wx - 24, wz);
        int stN = getStratumAt(wx, wz + 24), stS = getStratumAt(wx, wz - 24);
        if (stE != st || stW != st || stN != st || stS != st) return false;
        int cap, sub;
        switch (st) {
            case 1 -> { cap = Blocks.MOSS_CONCRETE_DECK; sub = Blocks.MOSSED_CONCRETE; }
            case 2 -> { cap = Blocks.QUARRY_BASALT_BENCH; sub = Blocks.SLAG_CRUST; }
            case 3 -> { cap = Blocks.ABYSSAL_SEABED_ROCK; sub = Blocks.DEEPSLATE; }
            case 4 -> { cap = Blocks.SPIRE_CERAMIC_SLAB; sub = Blocks.SPIRE_CERAMIC_TRIM; }
            default -> { cap = Blocks.RIFT_SHEAR_ROCK; sub = Blocks.DEEPSLATE; }
        }
        if (h < 1 || h >= Chunk.SY) return false;
        int capCur = c.getBlock(lx, h, lz);
        // LIQUID surfaces (lava pools, water planes, sea floors already
        // flooded) keep their liquid - the painter never overwrites them
        if (Blocks.liquid(capCur)) return false;
        c.setBlockRaw(lx, h, lz, cap);
        for (int d = 1; d <= 3; d++) {
            int y = h - d;
            if (y < 1) break;
            int cur = c.getBlock(lx, y, lz);
            if (cur == Blocks.STONE || cur == Blocks.DEEPSLATE || cur == 0) c.setBlockRaw(lx, y, lz, sub);
        }
        return true;
    }

    /**
     * G5.5b: the regional FLORA pass - Poisson-ish deterministic rates per
     * stratum (spec: cedar 0.35/chunk, iron pine 0.28, kelp clusters 1.8,
     * tuning tree 0.22) with ZERO-FLOAT grounding: every trunk/root column
     * extrudes down until it meets solid terrain, so no flora ever floats.
     */
    private void strataFlora(Chunk c, Rng r) {
        int st = getStratumAt(c.cx * 16 + 8, c.cz * 16 + 8);
        if (c.noFeatureAt(8, 8)) return;   // structure reservation: stay clear
        // (c.modified is set by even rubble scatter - the REAL protection is
        // the insideAnyReservation distance check + setGen's air-only writes)
        switch (st) {
            case 1 -> { if (r.chance(0.35)) stampButtressCedar(c, r); }
            case 2 -> { if (r.chance(0.28)) stampIronPine(c, r); }
            case 3 -> { if (r.chance(0.60)) stampKelpCluster(c, r); }
            case 4 -> { if (r.chance(0.22)) stampTuningTree(c, r); }
            default -> { }
        }
    }

    /** Deterministic in-chunk flora spot (2..13 keeps clear of chunk seams).
     *  REFUSES spots inside any registered structure reservation (Stage 5
     *  bitmask equivalent: foundries, forges, camps, arenas, landmarks). */
    private int[] floraSpot(Chunk c, Rng r) {
        for (int tries = 0; tries < 8; tries++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            int wx = c.cx * 16 + lx, wz = c.cz * 16 + lz;
            if (insideAnyReservation(wx, wz)) continue;
            int h = c.heightAt(lx, lz);
            if (h > 6 && h < Chunk.SY - 20) return new int[]{lx, h, lz};
        }
        return null;
    }

    /** The world this generator is wired to (via the structure loaders). */
    private World wRef() { return landmarks != null ? landmarks.world() : null; }

    /** True within 12 m of any registered structure center (flora stays out). */
    private boolean insideAnyReservation(int wx, int wz) {
        World w = wRef();
        if (w == null) return false;
        for (int[] fc : w.foundryCenters) if (Math.abs(fc[0] - wx) <= 12 && Math.abs(fc[2] - wz) <= 12) return true;
        for (int[] fc : w.forgeCenters) if (Math.abs(fc[0] - wx) <= 12 && Math.abs(fc[2] - wz) <= 12) return true;
        for (int[] cc : w.campCenters) if (Math.abs(cc[0] - wx) <= 12 && Math.abs(cc[2] - wz) <= 12) return true;
        for (int[] ba : w.bossArenas) if (Math.abs(ba[1] - wx) <= 12 && Math.abs(ba[3] - wz) <= 12) return true;
        // G5.5b: stamped landmark footprints + the 6 m margin (Stage-5 mask)
        for (int[] lb : w.landmarkBoxes) if (wx >= lb[0] && wx <= lb[2] && wz >= lb[1] && wz <= lb[3]) return true;
        return false;
    }

    /** Extrudes a root column down from LOCAL (lx, y, lz) until solid - zero float. */
    private void rootDown(Chunk c, int lx, int y, int lz, int rootBlock, int maxDepth) {
        for (int d = 0; d < maxDepth; d++) {
            int yy = y - d;
            if (yy <= 1) return;
            int cur = c.getBlock(lx, yy, lz);
            if (cur != 0 && cur != Blocks.WATER) return;   // met solid terrain
            setGen(c, c.cx * 16 + lx, yy, c.cz * 16 + lz, rootBlock);
        }
    }

    /** S1 flora_buttress_cable_cedar: trunk + canopy + splayed grounded roots. */
    private void stampButtressCedar(Chunk c, Rng r) {
        int[] at = floraSpot(c, r);
        if (at == null) return;
        int lx = at[0], h = at[1], lz = at[2];
        int trunk = 5 + r.nextInt(3);
        for (int i = 0; i < trunk; i++) setGen(c, c.cx * 16 + lx, h + i, c.cz * 16 + lz, Blocks.BUTTRESS_CEDAR_LOG);
        // canopy plates
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) + Math.abs(dz) > 3) continue;
            if (r.chance(0.75)) setGen(c, c.cx * 16 + lx + dx, h + trunk, c.cz * 16 + lz + dz, Blocks.CEDAR_CANOPY_PLATE);
        }
        // splayed diagonal roots - all four tips GROUND into the shelf
        int[][] roots = {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
        for (int[] d : roots) {
            setGen(c, c.cx * 16 + lx + d[0], h - 1, c.cz * 16 + lz + d[1], Blocks.BUTTRESS_CEDAR_ROOT);
            rootDown(c, lx + d[0], h - 2, lz + d[1], Blocks.BUTTRESS_CEDAR_ROOT, 4);
        }
        rootDown(c, lx, h - 1, lz, Blocks.BUTTRESS_CEDAR_LOG, 6);
    }

    /** S2 flora_wind_iron_pine: leaning trunk + needle fronds (zero green). */
    private void stampIronPine(Chunk c, Rng r) {
        int[] at = floraSpot(c, r);
        if (at == null) return;
        int lx = at[0], h = at[1], lz = at[2];
        int trunk = 6 + r.nextInt(4);
        // 20-deg wind lean along (+X, +Z)
        for (int i = 0; i < trunk; i++) {
            int ox = i / 5, oz = i / 5;
            setGen(c, c.cx * 16 + lx + ox, h + i, c.cz * 16 + lz + oz, Blocks.IRON_PINE_TRUNK);
            if (i > trunk - 3) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if (r.chance(0.7)) setGen(c, c.cx * 16 + lx + ox + dx, h + i + 1, c.cz * 16 + lz + oz + dz, Blocks.IRON_PINE_NEEDLE);
        }
        rootDown(c, lx, h - 1, lz, Blocks.IRON_PINE_TRUNK, 6);
    }

    /** S3 flora_cable_kelp_stalk cluster: glowing kelp under the water cap. */
    private void stampKelpCluster(Chunk c, Rng r) {
        for (int n = 0; n < 3 + r.nextInt(4); n++) {
            int[] at = floraSpot(c, r);
            if (at == null) return;
            int lx = at[0], h = at[1], lz = at[2];
            int stalk = 4 + r.nextInt(6);
            for (int i = 0; i < stalk; i++) setGen(c, c.cx * 16 + lx, h + i, c.cz * 16 + lz, Blocks.CABLE_KELP_STEM);
            setGen(c, c.cx * 16 + lx, h + stalk, c.cz * 16 + lz, Blocks.KELP_GLOW_TIP);
            rootDown(c, lx, h - 1, lz, Blocks.CABLE_KELP_STEM, 4);
        }
    }

    /** S4 flora_resonant_tuning_tree: ceramic pedestal + tuning-fork vanes. */
    private void stampTuningTree(Chunk c, Rng r) {
        int[] at = floraSpot(c, r);
        if (at == null) return;
        int lx = at[0], h = at[1], lz = at[2];
        setGen(c, c.cx * 16 + lx, h - 1, c.cz * 16 + lz, Blocks.SPIRE_CERAMIC_TRIM);   // flush pedestal
        int pole = 5 + r.nextInt(3);
        for (int i = 0; i < pole; i++) setGen(c, c.cx * 16 + lx, h + i, c.cz * 16 + lz, Blocks.IRON_PINE_TRUNK);
        setGen(c, c.cx * 16 + lx, h + pole, c.cz * 16 + lz, Blocks.TUNING_FORK_VANE);
        setGen(c, c.cx * 16 + lx + 1, h + pole - 1, c.cz * 16 + lz, Blocks.TUNING_FORK_VANE);
        setGen(c, c.cx * 16 + lx - 1, h + pole - 1, c.cz * 16 + lz, Blocks.TUNING_FORK_VANE);
        rootDown(c, lx, h - 2, lz, Blocks.SPIRE_CARBON_TRUSS, 5);
    }
    public void decorate(Chunk c) {
        Rng r = Rng.seed2(seed, 0xC0DEC, c.cx, c.cz);
        int biome = c.biomeAt(8, 8);
        stampStructures(c, r);

        if (!c.noFeatureAt(8, 8)) {
            switch (biome) {
                case FOREST -> { treesOak(c, r, 6); grassPatch(c, r, 16); flowers(c, r, 4); }
                case BIRCH_FOREST -> { treesBirch(c, r, 6); grassPatch(c, r, 14); flowers(c, r, 3); }
                case TAIGA -> { treesSpruce(c, r, 6); ferns(c, r, 8); }
                case SNOWY_PLAINS -> { treesSpruce(c, r, 1); }
                case JUNGLE -> { treesJungle(c, r, 4); grassPatch(c, r, 20); ferns(c, r, 10); melonPatch(c, r); }
                case SWAMP -> { treesSwampOak(c, r, 3); lilyPads(c, r, 8); blueOrchid(c, r, 4); sugarCane(c, r, 4); }
                case SAVANNA -> { treesAcacia(c, r, 2); grassPatch(c, r, 22); }
                case CHERRY_GROVE -> { treesCherry(c, r, 4); grassPatch(c, r, 12); flowers(c, r, 6); }
                case PLAINS -> { if (r.chance(0.35)) treesOak(c, r, 1); grassPatch(c, r, 18); flowers(c, r, 5); pumpkinPatch(c, r); }
                case DESERT -> { cactus(c, r, 3); deadBush(c, r, 3); }
                case BADLANDS -> { deadBush(c, r, 3); cactus(c, r, 1); }
                case MOUNTAINS -> { if (r.chance(0.4)) treesSpruce(c, r, 2); }
                case OCEAN, DEEP_OCEAN -> oceanFeatures(c, r);
                case RIVER, BEACH -> sugarCane(c, r, 3);
                default -> { }
            }
            if (r.chance(0.12) && biome != OCEAN && biome != DEEP_OCEAN) mushroomSpot(c, r);
        }
        // Phase 3C: data-driven ruins with foundation extrusion + pre-bake
        // structural validation (collapses happen at WORLDGEN time, not on load)
        if (ruins != null) ruins.stampForChunk(c, r);
        // Phase 8: macro-region landmark structures (Cold Forge blast hall /
        // Bathyal dome / Hydro substation) - stamped AFTER ruins with their own
        // foundation extrusion + pre-bake validation
        if (landmarks != null) landmarks.stampForChunk(c, r);
        // Stage C3: the four .strata_prefab MACRO LANDMARKS at their reserved
        // sites (Dam / Excavator-09 / Sump-Cathedral / Crown Tether Drum)
        if (macroPrefabs != null) macroPrefabs.stampForChunk(c);
        // Stage C6: enemy camps at the camp sockets (turret + transformer +
        // tents + loot pod + world.campCenters registration)
        if (campSpawner != null) campSpawner.stampForChunk(c);
        // G5.5b: the regional FLORA pass stamps LAST (the spec's Stage 5 ->
        // Stage 6 order): every structure center is known by now, so the
        // reservation check keeps trees out of footprints + boss pads.
        strataFlora(c, r);
        c.modified = false;   // decoration is worldgen too: pristine, not a player edit
        c.stage = Chunk.Stage.DECORATED;
        c.markDirty();
    }

    /** Place block only into air; leaves never replace logs or terrain. */
    private void setGen(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy < 0 || wy >= Chunk.SY) return;
        int cur = c.getBlock(lx, wy, lz);
        if (cur == 0 || cur == Blocks.WATER && id == Blocks.WATER) c.setBlockRaw(lx, wy, lz, id);
        else if (id == Blocks.LOG || id == Blocks.BIRCH_LOG || id == Blocks.SPRUCE_LOG
                || id == Blocks.ACACIA_LOG || id == Blocks.CHERRY_LOG) {
            if (cur == Blocks.LEAVES || cur == Blocks.BIRCH_LEAVES || cur == Blocks.SPRUCE_LEAVES
                    || cur == Blocks.ACACIA_LEAVES || cur == Blocks.CHERRY_LEAVES) c.setBlockRaw(lx, wy, lz, id);
        }
    }

    private boolean groundOk(Chunk c, int lx, int h, int lz) {
        int g = c.getBlock(lx, h, lz);
        return g == Blocks.GRASS || g == Blocks.DIRT || g == Blocks.PODZOL || g == Blocks.MUD
                || g == Blocks.MYCELIUM || g == Blocks.MOSS_BLOCK
                // G5.5b: the regional stratum surfaces host the overgrown flora too
                || g == Blocks.MOSS_CONCRETE_DECK || g == Blocks.QUARRY_BASALT_BENCH
                || g == Blocks.SPIRE_CERAMIC_SLAB || g == Blocks.ABYSSAL_SEABED_ROCK
                || g == Blocks.RIFT_SHEAR_ROCK;
    }

    private void tree(Chunk c, Rng r, int wx, int h, int wz, int log, int leaf, int trunkH, boolean conical, int canopyR, boolean vines) {
        for (int i = 1; i <= trunkH; i++) setGen(c, wx, h + i, wz, log);
        int top = h + trunkH;
        if (conical) {
            int[] ring = {2, 1, 2, 1, 1, 0};
            for (int i = 0; i < 6 && top - i > h + 2; i++) {
                int rad = ring[i];
                for (int dx = -rad; dx <= rad; dx++)
                    for (int dz = -rad; dz <= rad; dz++) {
                        if (Math.abs(dx) + Math.abs(dz) > rad + (rad > 1 ? 1 : 0)) continue;
                        if (dx == 0 && dz == 0 && i > 0) continue;
                        setGen(c, wx + dx, top - i, wz + dz, leaf);
                    }
            }
            setGen(c, wx, top + 1, wz, leaf);
        } else {
            for (int dy = -2; dy <= 1; dy++) {
                int rad = dy <= -1 ? canopyR : (dy == 0 ? canopyR - 1 : canopyR - 2);
                if (rad < 0) rad = 0;
                for (int dx = -rad; dx <= rad; dx++)
                    for (int dz = -rad; dz <= rad; dz++) {
                        if (Math.abs(dx) == rad && Math.abs(dz) == rad && r.chance(0.6)) continue;
                        setGen(c, wx + dx, top + dy, wz + dz, leaf);
                    }
            }
        }
        if (vines) {
            for (int i = 0; i < 5; i++) {
                int dx = r.nextInt(5) - 2, dz = r.nextInt(5) - 2;
                if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
                int len = 1 + r.nextInt(3);
                for (int dy = 0; dy < len; dy++) setGen(c, wx + dx, top - dy, wz + dz, Blocks.VINE);
            }
        }
        setGen(c, wx, h, wz, Blocks.DIRT);
    }

    private boolean treeSpot(Chunk c, int lx, int lz) {
        if (c.noFeatureAt(lx, lz)) return false;
        int h = c.heightAt(lx, lz);
        if (h <= SEA || h >= Chunk.SY - 12) return false;
        if (!groundOk(c, lx, h - 1, lz)) return false;
        return true;
    }

    private void treesOak(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            if (!treeSpot(c, lx, lz)) continue;
            tree(c, r, c.cx * 16 + lx, c.heightAt(lx, lz) - 1, c.cz * 16 + lz,
                    Blocks.LOG, Blocks.LEAVES, 4 + r.nextInt(3), false, 2, false);
        }
    }

    private void treesBirch(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            if (!treeSpot(c, lx, lz)) continue;
            tree(c, r, c.cx * 16 + lx, c.heightAt(lx, lz) - 1, c.cz * 16 + lz,
                    Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 5 + r.nextInt(3), false, 2, false);
        }
    }

    private void treesSpruce(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            if (!treeSpot(c, lx, lz)) continue;
            tree(c, r, c.cx * 16 + lx, c.heightAt(lx, lz) - 1, c.cz * 16 + lz,
                    Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 6 + r.nextInt(4), true, 2, false);
        }
    }

    private void treesAcacia(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            if (!treeSpot(c, lx, lz)) continue;
            tree(c, r, c.cx * 16 + lx, c.heightAt(lx, lz) - 1, c.cz * 16 + lz,
                    Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, 5 + r.nextInt(2), false, 3, false);
        }
    }

    private void treesCherry(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            if (!treeSpot(c, lx, lz)) continue;
            tree(c, r, c.cx * 16 + lx, c.heightAt(lx, lz) - 1, c.cz * 16 + lz,
                    Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES, 5 + r.nextInt(3), false, 3, false);
        }
    }

    private void treesJungle(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            if (!treeSpot(c, lx, lz)) continue;
            tree(c, r, c.cx * 16 + lx, c.heightAt(lx, lz) - 1, c.cz * 16 + lz,
                    Blocks.LOG, Blocks.LEAVES, 8 + r.nextInt(5), false, 3, true);
        }
    }

    private void treesSwampOak(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
            if (c.noFeatureAt(lx, lz)) continue;
            int h = c.heightAt(lx, lz);
            if (h <= SEA + 1 || !groundOk(c, lx, h - 1, lz)) continue;
            tree(c, r, c.cx * 16 + lx, h - 1, c.cz * 16 + lz,
                    Blocks.LOG, Blocks.LEAVES, 4 + r.nextInt(2), false, 3, true);
        }
    }

    private void grassPatch(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = r.nextInt(16), lz = r.nextInt(16);
            int h = c.heightAt(lx, lz);
            if (h <= SEA || !groundOk(c, lx, h - 1, lz) || c.noFeatureAt(lx, lz)) continue;
            if (c.getBlock(lx, h, lz) == 0) c.setBlockRaw(lx, h, lz, Blocks.TALL_GRASS);
        }
    }

    private void flowers(Chunk c, Rng r, int n) {
        int[] pick = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.WHITE_TULIP};
        for (int i = 0; i < n; i++) {
            int lx = r.nextInt(16), lz = r.nextInt(16);
            int h = c.heightAt(lx, lz);
            if (h <= SEA || !groundOk(c, lx, h - 1, lz) || c.noFeatureAt(lx, lz)) continue;
            if (c.getBlock(lx, h, lz) == 0) c.setBlockRaw(lx, h, lz, pick[r.nextInt(pick.length)]);
        }
    }

    private void blueOrchid(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = r.nextInt(16), lz = r.nextInt(16);
            int h = c.heightAt(lx, lz);
            if (h <= SEA || !groundOk(c, lx, h - 1, lz) || c.noFeatureAt(lx, lz)) continue;
            if (c.getBlock(lx, h, lz) == 0) c.setBlockRaw(lx, h, lz, Blocks.BLUE_ORCHID);
        }
    }

    private void ferns(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = r.nextInt(16), lz = r.nextInt(16);
            int h = c.heightAt(lx, lz);
            if (h <= SEA || !groundOk(c, lx, h - 1, lz) || c.noFeatureAt(lx, lz)) continue;
            if (c.getBlock(lx, h, lz) == 0) c.setBlockRaw(lx, h, lz, Blocks.FERN);
        }
    }

    private void deadBush(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = r.nextInt(16), lz = r.nextInt(16);
            int h = c.heightAt(lx, lz);
            int g = c.getBlock(lx, h - 1, lz);
            if (h <= SEA || c.noFeatureAt(lx, lz)) continue;
            if ((g == Blocks.SAND || g == Blocks.RED_SAND || g == Blocks.TERRACOTTA) && c.getBlock(lx, h, lz) == 0)
                c.setBlockRaw(lx, h, lz, Blocks.DEAD_BUSH);
        }
    }

    private void cactus(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 1 + r.nextInt(14), lz = 1 + r.nextInt(14);
            int h = c.heightAt(lx, lz);
            int g = c.getBlock(lx, h - 1, lz);
            if (h <= SEA || c.noFeatureAt(lx, lz) || g != Blocks.SAND && g != Blocks.RED_SAND) continue;
            int tall = 1 + r.nextInt(3);
            boolean free = true;
            for (int dy = 0; dy < tall; dy++) if (c.getBlock(lx, h + dy, lz) != 0) free = false;
            if (!free) continue;
            for (int dy = 0; dy < tall; dy++) c.setBlockRaw(lx, h + dy, lz, Blocks.CACTUS);
        }
    }

    private void sugarCane(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = 1 + r.nextInt(14), lz = 1 + r.nextInt(14);
            int h = c.heightAt(lx, lz);
            if (h <= SEA + 1 || c.noFeatureAt(lx, lz)) continue;
            int g = c.getBlock(lx, h - 1, lz);
            if (g != Blocks.GRASS && g != Blocks.SAND && g != Blocks.DIRT && g != Blocks.MUD) continue;
            boolean nearWater = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nb = c.getBlock(Math.clamp(lx + d[0], 0, 15), h - 1, Math.clamp(lz + d[1], 0, 15));
                if (nb == Blocks.WATER || nb == Blocks.ICE) nearWater = true;
            }
            if (!nearWater) continue;
            int tall = 2 + r.nextInt(3);
            for (int dy = 0; dy < tall && h + dy < Chunk.SY; dy++)
                if (c.getBlock(lx, h + dy, lz) == 0) c.setBlockRaw(lx, h + dy, lz, Blocks.SUGAR_CANE);
        }
    }

    private void lilyPads(Chunk c, Rng r, int n) {
        for (int i = 0; i < n; i++) {
            int lx = r.nextInt(16), lz = r.nextInt(16);
            int h = c.heightAt(lx, lz);
            if (h != 62 || c.getBlock(lx, h - 1, lz) != Blocks.WATER || c.noFeatureAt(lx, lz)) continue;
            if (c.getBlock(lx, h, lz) == 0) c.setBlockRaw(lx, h, lz, Blocks.LILY_PAD);
        }
    }

    private void pumpkinPatch(Chunk c, Rng r) {
        if (!r.chance(0.06)) return;
        int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
        int h = c.heightAt(lx, lz);
        if (h <= SEA || !groundOk(c, lx, h - 1, lz) || c.noFeatureAt(lx, lz)) return;
        if (c.getBlock(lx, h, lz) == 0) c.setBlockRaw(lx, h, lz, Blocks.PUMPKIN);
    }

    private void melonPatch(Chunk c, Rng r) {
        if (!r.chance(0.1)) return;
        int lx = 2 + r.nextInt(12), lz = 2 + r.nextInt(12);
        int h = c.heightAt(lx, lz);
        if (h <= SEA || !groundOk(c, lx, h - 1, lz) || c.noFeatureAt(lx, lz)) return;
        if (c.getBlock(lx, h, lz) == 0) c.setBlockRaw(lx, h, lz, Blocks.MELON);
    }

    private void mushroomSpot(Chunk c, Rng r) {
        int lx = r.nextInt(16), lz = r.nextInt(16);
        int h = c.heightAt(lx, lz);
        if (h <= SEA + 2 || !groundOk(c, lx, h - 1, lz) || c.noFeatureAt(lx, lz)) return;
        int sky = c.getSky(lx, h, lz);
        if (sky > 7) return; // mushrooms like shade
        if (c.getBlock(lx, h, lz) == 0)
            c.setBlockRaw(lx, h, lz, r.chance(0.5) ? Blocks.MUSHROOM_RED : Blocks.MUSHROOM_BROWN);
    }

    private void oceanFeatures(Chunk c, Rng r) {
        Rng cl = Rng.seed2(seed, 0xCE1A7, c.cx, c.cz);
        boolean warm = biomeAt(c.cx * 16 + 8, c.cz * 16 + 8) == OCEAN
                && nTemp.fbm2((c.cx * 16 + 8) / 750.0, (c.cz * 16 + 8) / 750.0, 18, 3) * 0.5 + 0.5 > 0.62;
        for (int i = 0; i < 10; i++) {
            int lx = r.nextInt(16), lz = r.nextInt(16);
            int h = c.heightAt(lx, lz);
            if (h >= SEA - 1) continue;
            int floor = c.getBlock(lx, h - 1, lz);
            if (floor == Blocks.WATER) continue;
            if (warm && cl.chance(0.18)) {
                // coral cluster
                for (int k = 0; k < 3 + cl.nextInt(4); k++) {
                    int dx = cl.nextInt(3) - 1, dz = cl.nextInt(3) - 1, dy = cl.nextInt(2);
                    if (c.getBlock(Math.floorMod(lx + dx, 16), h + dy, Math.floorMod(lz + dz, 16)) == 0)
                        c.setBlockRaw(Math.floorMod(lx + dx, 16), h + dy, Math.floorMod(lz + dz, 16),
                                cl.chance(0.5) ? Blocks.CORAL_PINK : Blocks.CORAL_BLUE);
                }
                if (cl.chance(0.08)) c.setBlockRaw(lx, h, lz, Blocks.SEA_LANTERN);
            } else if (cl.chance(0.4)) {
                int tall = 2 + cl.nextInt(5);
                for (int dy = 0; dy < tall && h + dy < SEA; dy++)
                    if (c.getBlock(lx, h + dy, lz) == Blocks.WATER) c.setBlockRaw(lx, h + dy, lz, Blocks.KELP);
            } else if (cl.chance(0.5)) {
                if (c.getBlock(lx, h, lz) == Blocks.WATER) c.setBlockRaw(lx, h, lz, Blocks.SEAGRASS);
            }
        }
    }

    // ------------------------------------------------------------------ structures

    private List<Building> regionBuildings(int rx, int rz) {
        long key = ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
        List<Building> cached = regionCache.get(key);
        if (cached != null) return cached;
        List<Building> out = new ArrayList<>();
        Rng r = Rng.seed2(seed, 0x57AC, rx, rz);
        // PHASE 3.2 REMOVED (the playtest "WHY ARE THERE SO MANY USELESS BOX
        // RECTANGULAR BUILDINGS?? THEY SERVE NO PURPOSE"): the ENTIRE legacy
        // Minecraft-era Building roll set - the village cluster (huts + farms
        // + wells + door lamps), the desert pyramid, the underground vault
        // and the witch hut. The world now populates exclusively through the
        // authored systems: StructureLoader landmarks (blast_hall_04,
        // habitat_theta_7, ruined_gloom_vault...), the data-driven
        // RuinGenerator (loot, interiors, weathering, foundation extrusion),
        // MacroPrefabStamper sites and enemy camps. Phase 9 already removed
        // the type-4 box "ruins" roll; this cut finishes the job.
        r.nextInt(4);   // keep the stream deterministic-compatible for the cache

        if (regionCache.size() > 96) regionCache.remove(regionCache.keySet().iterator().next());
        regionCache.put(key, out);
        return out;
    }

    private void stampStructures(Chunk c, Rng r) {
        int rx = Math.floorDiv(c.cx, REGION), rz = Math.floorDiv(c.cz, REGION);
        boolean stamped = false;
        for (Building b : regionBuildings(rx, rz)) {
            if (b.x > c.cx * 16 + 15 || b.z > c.cz * 16 + 15 || b.x + b.w < c.cx * 16 || b.z + b.d < c.cz * 16) continue;
            stamped = true;
            switch (b.type) {
                case 0 -> hut(c, b);
                case 1 -> farm(c, b);
                case 2 -> well(c, b);
                case 3 -> lamp(c, b);
                case 4 -> ruins(c, b);
                case 5 -> pyramid(c, b);
                case 6 -> vault(c, b);
                case 7 -> witchHut(c, b);
            }
        }
        // only chunks that actually contain a building are flora-free
        if (stamped) {
            for (int lx = 0; lx < 16; lx++)
                for (int lz = 0; lz < 16; lz++)
                    c.noFeature[(lz << 4) | lx] = true;
        }
    }

    private static boolean inChunk(Chunk c, int wx, int wz) {
        return wx >= c.cx * 16 && wx <= c.cx * 16 + 15 && wz >= c.cz * 16 && wz <= c.cz * 16 + 15;
    }

    /** Structure-grade set: fills, clears and replaces deliberately. */
    private void put(Chunk c, int wx, int wy, int wz, int id, boolean replaceSolid) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy < 1 || wy >= Chunk.SY) return;
        int cur = c.getBlock(lx, wy, lz);
        if (cur == Blocks.BEDROCK) return;
        if (!replaceSolid && cur != 0 && cur != Blocks.WATER && !Blocks.replaceable(cur)) return;
        c.setBlockRaw(lx, wy, lz, id);
    }

    private void box(Chunk c, int x1, int y1, int z1, int x2, int y2, int z2, int id, boolean hollow, boolean replaceSolid) {
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) {
                    boolean edge = x == x1 || x == x2 || y == y1 || y == y2 || z == z1 || z == z2;
                    if (!hollow || edge) put(c, x, y, z, id, replaceSolid);
                }
    }

    private void hut(Chunk c, Building b) {
        int walls = b.variant == 0 ? Blocks.PLANKS : b.variant == 1 ? Blocks.ACACIA_PLANKS : Blocks.SANDSTONE;
        int corner = b.variant == 0 ? Blocks.LOG : b.variant == 1 ? Blocks.ACACIA_LOG : Blocks.SANDSTONE;
        int floor = b.variant == 2 ? Blocks.SMOOTH_STONE : Blocks.PLANKS;
        int roof = b.variant == 1 ? Blocks.ACACIA_PLANKS : Blocks.SPRUCE_PLANKS;
        int x1 = b.x, z1 = b.z, x2 = b.x + b.w - 1, z2 = b.z + b.d - 1;
        int y0 = b.y;
        // foundation: fill dirt below, flatten
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                int g = groundHeight(x, z);
                for (int y = Math.min(g, y0); y <= Math.max(g, y0); y++)
                    put(c, x, y, z, y == y0 ? floor : Blocks.DIRT, y >= Math.min(g, y0));
                for (int y = y0 + 1; y <= y0 + 8; y++) put(c, x, y, z, 0, true);
            }
        box(c, x1, y0 + 1, z1, x2, y0 + 3, z2, walls, true, false);
        // corners
        for (int x : new int[]{x1, x2}) for (int z : new int[]{z1, z2})
            box(c, x, y0 + 1, z, x, y0 + 3, z, corner, false, false);
        box(c, x1, y0 + 4, z1, x2, y0 + 4, z2, roof, false, false);
        // door + windows
        int mx = (x1 + x2) / 2;
        put(c, mx, y0 + 1, z2, 0, true);
        put(c, mx, y0 + 2, z2, 0, true);
        put(c, x1, y0 + 2, (z1 + z2) / 2, Blocks.GLASS, true);
        put(c, x2, y0 + 2, (z1 + z2) / 2, Blocks.GLASS, true);
        put(c, x1 + 1, y0 + 3, z1 + 1, Blocks.TORCH, true);
        put(c, x2 - 1, y0 + 3, z2 - 1, Blocks.LANTERN, true);
    }

    private void farm(Chunk c, Building b) {
        int x1 = b.x, z1 = b.z, x2 = b.x + b.w - 1, z2 = b.z + b.d - 1, y0 = b.y;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                int g = groundHeight(x, z);
                for (int y = Math.min(g, y0); y <= Math.max(g, y0); y++) put(c, x, y, z, y == y0 ? Blocks.DIRT : Blocks.DIRT, true);
                for (int y = y0 + 1; y <= y0 + 3; y++) put(c, x, y, z, 0, true);
            }
        box(c, x1, y0, z1, x2, y0, z2, Blocks.LOG, false, false);
        int mx = (x1 + x2) / 2;
        for (int z = z1 + 1; z <= z2 - 1; z++) {
            put(c, mx, y0, z, Blocks.WATER, true);
            int flx = mx - c.cx * 16, flz = z - c.cz * 16;
            if (flx >= 0 && flx < 16 && flz >= 0 && flz < 16) c.setFlow(flx, y0, flz, 8);
        }
        for (int x = x1 + 1; x <= x2 - 1; x++)
            for (int z = z1 + 1; z <= z2 - 1; z++) {
                if (x == mx) continue;
                put(c, x, y0, z, Blocks.DIRT, true);
                put(c, x, y0 + 1, z, Blocks.WHEAT, false);
            }
    }

    private void well(Chunk c, Building b) {
        int y0 = b.y;
        box(c, b.x, y0, b.z, b.x + 2, y0, b.z + 2, Blocks.COBBLESTONE, false, true);
        put(c, b.x + 1, y0, b.z + 1, Blocks.WATER, true);
        int lx = b.x + 1 - c.cx * 16, lz = b.z + 1 - c.cz * 16;
        if (lx >= 0 && lx < 16 && lz >= 0 && lz < 16) c.setFlow(lx, y0, lz, 8);
        for (int x : new int[]{b.x, b.x + 2}) for (int z : new int[]{b.z, b.z + 2})
            box(c, x, y0 + 1, z, x, y0 + 2, z, Blocks.COBBLESTONE, false, false);
        box(c, b.x, y0 + 3, b.z, b.x + 2, y0 + 3, b.z + 2, Blocks.SPRUCE_PLANKS, false, false);
        put(c, b.x + 1, y0 + 2, b.z + 1, Blocks.LANTERN, false);
    }

    private void lamp(Chunk c, Building b) {
        int y0 = groundHeight(b.x, b.z);
        put(c, b.x, y0, b.z, Blocks.LOG, true);
        put(c, b.x, y0 + 1, b.z, Blocks.LOG, false);
        put(c, b.x, y0 + 2, b.z, Blocks.LANTERN, false);
    }

    private void ruins(Chunk c, Building b) {
        Rng rr = Rng.seed2(seed, 0x2E17, b.x, b.z);
        box(c, b.x, b.y, b.z, b.x + 6, b.y, b.z + 6, Blocks.COBBLESTONE, false, true);
        for (int x = b.x; x <= b.x + 6; x++)
            for (int z = b.z; z <= b.z + 6; z++) {
                boolean wall = x == b.x || x == b.x + 6 || z == b.z || z == b.z + 6;
                if (!wall) continue;
                int h = 1 + rr.nextInt(3);
                for (int y = 1; y <= h; y++)
                    put(c, x, b.y + y, z, rr.chance(0.5) ? Blocks.MOSSY_COBBLE : Blocks.COBBLESTONE, false);
            }
        if (rr.chance(0.6)) put(c, b.x + 3, b.y + 1, b.z + 3, Blocks.LANTERN, false);
    }

    private void pyramid(Chunk c, Building b) {
        for (int lv = 0; lv < 5; lv++) {
            int half = 5 - lv;
            box(c, b.x + 5 - half, b.y + lv, b.z + 5 - half,
                    b.x + 5 + half, b.y + lv, b.z + 5 + half, Blocks.SANDSTONE, false, true);
        }
        // chamber + treasure
        box(c, b.x + 3, b.y, b.z + 3, b.x + 7, b.y + 2, b.z + 7, Blocks.SANDSTONE, true, true);
        put(c, b.x + 5, b.y + 1, b.z + 5, Blocks.GOLD_BLOCK, true);
        put(c, b.x + 4, b.y + 1, b.z + 5, Blocks.DIAMOND_BLOCK, true);
        put(c, b.x + 6, b.y + 1, b.z + 5, Blocks.LANTERN, true);
        put(c, b.x + 5, b.y + 1, b.z + 3, 0, true); // entrance
        put(c, b.x + 5, b.y + 2, b.z + 3, 0, true);
    }

    private void vault(Chunk c, Building b) {
        box(c, b.x, b.y, b.z, b.x + 6, b.y + 4, b.z + 6, Blocks.DEEPSLATE, true, true);
        box(c, b.x + 1, b.y + 1, b.z + 1, b.x + 5, b.y + 3, b.z + 5, 0, false, true);
        for (int x : new int[]{b.x + 1, b.x + 5}) for (int z : new int[]{b.z + 1, b.z + 5})
            box(c, x, b.y + 1, z, x, b.y + 2, z, Blocks.AMETHYST, false, false);
        put(c, b.x + 3, b.y + 4, b.z + 3, Blocks.SEA_LANTERN, true);
        put(c, b.x + 3, b.y + 1, b.z + 3, Blocks.DIAMOND_ORE, true);
        put(c, b.x + 3, b.y + 1, b.z + 2, Blocks.GOLD_BLOCK, true);
    }

    private void witchHut(Chunk c, Building b) {
        int y0 = Math.max(b.y, SEA + 1);
        for (int x = b.x; x <= b.x + 4; x++)
            for (int z = b.z; z <= b.z + 4; z++) {
                for (int y = groundHeight(x, z); y < y0; y++) put(c, x, y, z, Blocks.LOG, true);
                box(c, x, y0, z, x, y0, z, Blocks.SPRUCE_PLANKS, false, true);
                for (int y = y0 + 1; y <= y0 + 8; y++) put(c, x, y, z, 0, true);
            }
        box(c, b.x, y0 + 1, b.z, b.x + 4, y0 + 3, b.z + 4, Blocks.SPRUCE_PLANKS, true, false);
        box(c, b.x, y0 + 4, b.z, b.x + 4, y0 + 4, b.z + 4, Blocks.SPRUCE_PLANKS, false, false);
        put(c, b.x + 2, y0 + 1, b.z + 4, 0, true);
        put(c, b.x + 2, y0 + 2, b.z + 4, 0, true);
        put(c, b.x + 1, y0 + 3, b.z + 1, Blocks.TORCH, false);
    }
}
