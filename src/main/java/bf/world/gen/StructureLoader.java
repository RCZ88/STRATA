package bf.world.gen;

import bf.game.Blocks;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * STRATA Phase 8: boot-time landmark STRUCTURE LOADER + stamper.
 *
 * Parses the shipped DesignBridge Studio structure exports
 * (src/main/resources/structures/*.json, format "strata.structure.v1") into
 * reusable voxel stamp templates and integrates them as deliberate, spaced
 * macro-region landmarks:
 *
 *  - blast_hall_04  - the Cold Forge / Foundry BOSS ARENA (iron_colossus):
 *    the 64x42x56 user-modified hall stamps as the colossus arena with a
 *    CLEAR 5x5 combat pad, blast_furnace / arc_brazier / floodlight_tower
 *    fixtures and the colossus `seismic_slam` -> u_shockwaveOriginTime path
 *    working inside the hall.
 *  - habitat_theta_7 - the Bathyal Research Dome (52x28x52, user-modified):
 *    dynamo_core + an optic_cyan floor ring + floodlight towers cast live
 *    optic-cyan dynamic light through Binding-1 inside the dome.
 *  - hydro_substation - the Hydro Substation valve-vault is BUILT
 *    procedurally here (the studio export manifest skipped it: "struct 3-1 -
 *    does not compile"): waterwheel_generator + capacitor_bank + relay_pylon
 *    + a sealed water column driving live head-pressure power.
 *
 * File format decode (verified against the shipped JSONs):
 *  - materials[]: {id, alias, texture, color} resolved to block ids through
 *    ALIAS_MAP below (the shipped texture keys match the Wave 3 PNG block
 *    keys: monolith_plating, foundry_riveted_steel, rusted_pipes,
 *    conduit_trim, worn_timber_beam, spire_ceramic, cushioned_bulkhead,
 *    oxidized_copper_plate).
 *  - forms[]: 12 authored forms (cube, slab_half, plate_quarter, stair,
 *    slope_45, slope_corner, chamfer_edge, column, girder, corbel_arch,
 *    channel_trough, trim_edge). DEVIATION (documented): the engine renders
 *    full-cube voxels only, so non-cube forms stamp as their material's full
 *    block; the authored hollow interiors / arches ARE preserved by the
 *    absent cells (massing + interior volume stay authentic).
 *  - cells[]: {"at":[x,y,z], "packed":N} with bits 0..15 material,
 *    bits 16..21 form, bits 22..31 orientation, bits 49/50 damage/weather
 *    flags (values 2/4/6 observed on ~3.5% of the cells). Damage bit 49 set
 *    stamps that cell as `rubble` (the authored weathering channel) instead
 *    of the pristine material.
 *
 * Placement (macro-region determinism, mirrors WorldGen.regionBuildings):
 *  24-chunk REGION grid, hash(worldSeed, regionX, regionZ) decides
 *  presence/landmark/anchor; each chunk queries its own + 8 neighbor regions
 *  so the 4-chunk-wide halls NEVER slice at chunk borders; slope gating
 *  (4 corners + center, max-min > 12 rejects); AABB carve for hollow
 *  interiors; foundation extrusion under every stamped column so corners
 *  never float in EITHER mesh mode; pre-bake structural validation.
 *
 * Stage B (Sprint 3B) upgrades:
 *  - the shipped landmark pool grows from 3 to 11 (the eight v5 Studio
 *    structure exports: outpost_field_workshop, security_gatehouse_bunker,
 *    industrial_kiln_foundry, perimeter_watchtower, raider_camp_outpost,
 *    ruined_gloom_vault + two untitled micro-ruins) - all in the same
 *    strata.structure.v1 format;
 *  - material resolution goes through the CANONICAL ASSET REGISTRY
 *    (worldgen/asset_registry.json) first, so Studio texture stems
 *    (dressed_basalt_masonry, patina_copper_sheet, ...) resolve to real
 *    engine blocks and the old alias table is only the fallback;
 *  - region placement refuses (after deterministic re-rolls) any footprint
 *    that lands on a reserved macro site - ruins never bury the Dam.
 */
public final class StructureLoader {

    /** Region grid width in chunks (Phase 9: 24 -> 11 chunks - the old
     *  384-block spacing meant players crossed whole biomes between ANY two
     *  landmarks and usually never found one: "WHERE ARE THE BUILDINGS??"). */
    public static final int REGION = 11;
    /** Max terrain height delta across the footprint (soft gate - terrain
     *  GRADING flattens a terrace rather than rejecting; only cliffs this
     *  steep still refuse). */
    static final int MAX_SLOPE_DELTA = 22;

    public static final class Landmark {
        public String key, name;
        public int w, h, d, count;
        public boolean procedural;
        public int[] matBlocks = new int[32];        // material id -> block id
        public String[] matAlias = new String[32];
        public int[] cellX, cellY, cellZ;            // local coords
        public byte[] cellMat, cellForm, cellOrient, cellDamage;
        public String lore = "";
    }

    private final WorldGen gen;
    private final World world;

    /** G5.5b: the world this loader stamps into (flora reservation checks). */
    public World world() { return world; }
    private final List<Landmark> landmarks = new ArrayList<>();
    private long stampCount, foundationCells, carvedCells;

    public StructureLoader(World world, WorldGen gen) {
        this.world = world;
        this.gen = gen;
        loadAll();
    }

    // ------------------------------------------------------------------ loading

    /** Boot: parse every structures/*.json (disk dir "structures" or /structures/). */
    public void loadAll() {
        landmarks.clear();
        Gson gson = new Gson();
        List<String> sources = new ArrayList<>();
        try {
            Path dir = Path.of("structures");
            if (Files.isDirectory(dir)) {
                try (var s = Files.list(dir)) {
                    s.filter(p -> p.toString().endsWith(".json")).forEach(p -> {
                        try { sources.add(Files.readString(p)); } catch (Exception ignored) { }
                    });
                }
            }
        } catch (Exception e) { /* dev dir absent - classpath set below */ }
        for (String f : new String[]{"blast_hall_04", "habitat_theta_7",
                "outpost_field_workshop", "security_gatehouse_bunker", "industrial_kiln_foundry",
                "perimeter_watchtower", "raider_camp_outpost", "ruined_gloom_vault"}) {
            try (InputStream in = StructureLoader.class.getResourceAsStream("/structures/" + f + ".json")) {
                if (in != null) sources.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (Exception e) { System.err.println("[structures] " + f + " failed: " + e); }
        }
        for (String json : sources) {
            try {
                Landmark l = parse(gson.fromJson(json, JsonObject.class));
                if (l != null && l.count > 0) landmarks.add(l);
            } catch (Exception bad) {
                System.err.println("[structures] skipping bad template: " + bad);
            }
        }
        // The Hydro Substation: procedural (the studio export skipped it)
        landmarks.add(buildHydroSubstation());
        List<String> names = new ArrayList<>();
        for (Landmark l : landmarks) names.add(l.key);
        System.out.println("[structures] " + landmarks.size() + " landmarks loaded: " + names);
    }

    /** Alias -> block-key resolution for the shipped material table (legacy
     *  fallback - the canonical path is AssetRegistry texture aliases). */
    private static final Map<String, String> ALIAS_MAP = Map.of(
            "basalt", "monolith_plating",
            "debris", "rubble",
            "steel", "foundry_riveted_steel",
            "pipes", "rusted_pipes",
            "bus", "conduit_trim",
            "timber", "worn_timber_beam",
            "ceramic", "spire_ceramic",
            "bulkhead", "cushioned_bulkhead",
            "copper", "oxidized_copper_plate");

    private Landmark parse(JsonObject root) {
        Landmark l = new Landmark();
        l.key = root.has("name") ? root.get("name").getAsString() : "structure";
        l.name = l.key;
        JsonArray size = root.getAsJsonArray("size");
        l.w = size.get(0).getAsInt(); l.h = size.get(1).getAsInt(); l.d = size.get(2).getAsInt();
        for (JsonElement me : root.getAsJsonArray("materials")) {
            JsonObject m = me.getAsJsonObject();
            int id = m.get("id").getAsInt();
            if (id < 0 || id >= 32) continue;
            String alias = m.has("alias") ? m.get("alias").getAsString() : "";
            String texture = m.has("texture") ? m.get("texture").getAsString() : "";
            // Stage B: canonical path first - the asset registry maps Studio
            // texture stems to engine block keys; the legacy alias table and
            // the raw texture field remain fallbacks, stone bricks the floor.
            int block = 0;
            String texKey = bf.game.AssetRegistry.get().blockKeyForTexture(texture);
            if (!texKey.isEmpty()) block = Blocks.idOf(texKey);
            if (block <= 0) {
                String a = ALIAS_MAP.get(alias);
                if (a != null) block = Blocks.idOf(a);
            }
            if (block <= 0) block = Blocks.idOf(texture);
            if (block <= 0) block = Blocks.STONE_BRICKS;
            l.matBlocks[id] = block;
            l.matAlias[id] = alias;
        }
        JsonArray cells = root.getAsJsonArray("cells");
        int n = cells.size();
        l.count = n;
        l.cellX = new int[n]; l.cellY = new int[n]; l.cellZ = new int[n];
        l.cellMat = new byte[n]; l.cellForm = new byte[n];
        l.cellOrient = new byte[n]; l.cellDamage = new byte[n];
        for (int i = 0; i < n; i++) {
            JsonObject c = cells.get(i).getAsJsonObject();
            JsonArray at = c.getAsJsonArray("at");
            long packed = c.get("packed").getAsLong();
            l.cellX[i] = at.get(0).getAsInt(); l.cellY[i] = at.get(1).getAsInt(); l.cellZ[i] = at.get(2).getAsInt();
            l.cellMat[i] = (byte) (packed & 0xFFFF);
            l.cellForm[i] = (byte) ((packed >> 16) & 0x3F);
            l.cellOrient[i] = (byte) ((packed >> 22) & 0xFF);
            l.cellDamage[i] = (byte) ((packed >> 48) & 0xFF);
        }
        return l;
    }

    public List<Landmark> all() { return landmarks; }
    public Landmark get(String key) {
        for (Landmark l : landmarks) if (l.key.equals(key)) return l;
        return null;
    }

    /** Phase 9 (/locate + tests): the deterministic {ax, ay, az} a region hosts for a
     *  wanted landmark, or null when that region rolled a different/no one. */
    public int[] locateNear(String key, int rx, int rz) {
        Placement pl = regionPlacement(rx, rz);
        if (pl != null && pl.landmark.key.equals(key))
            return new int[]{pl.ax, pl.ay, pl.az};
        return null;
    }

    /** Phase 9 (tests): the guaranteed spawn-region landmark anchor (150-250 blocks
     *  from world origin, deterministic per seed). Null when terrain refuses. */
    public int[] spawnAnchor() {
        Placement pl = regionPlacement(0, 0);
        return pl == null ? null : new int[]{pl.ax, pl.ay, pl.az, pl.landmark != null ? 1 : 0};
    }
    public long stampCount() { return stampCount; }
    public long foundationCells() { return foundationCells; }
    public long carvedCells() { return carvedCells; }

    // ------------------------------------------------------------------ macro-region placement

    private static final class Placement {
        Landmark landmark; int ax, ay, az;
        /** Phase 9: graded terrace height the stamp flattens to (terrain grading). */
        int medianY;
    }

    /** Per-region landmark plan (deterministic - every querying chunk
     *  recomputes the identical decision from the same region hash).
     *  Phase 9: guaranteed occupancy (0.60 -> 0.85) + the region containing
     *  world spawn ALWAYS hosts one (a landmark within 150-250 blocks of spawn). */
    private Placement regionPlacement(int rx, int rz) {
        Rng r = Rng.seed2(world.seed, 0x57C7, rx, rz);
        boolean spawnRegion = rx == 0 && rz == 0;
        if (!spawnRegion && !r.chance(0.85)) return null;
        Landmark l = landmarks.get(Math.floorMod(r.nextInt(), landmarks.size()));
        if (spawnRegion) {
            // guarantee ALL THREE landmarks cycle near spawn across the four
            // spawn-adjacent regions so exploration actually FINDS them
            int pick = Math.floorMod(r.nextInt(), landmarks.size());
            l = landmarks.get(pick);
        }
        int span = Math.max(l.w, l.d);
        int ax = rx * REGION * 16 + 32 + r.nextInt(REGION * 16 - 64 - span);
        int az = rz * REGION * 16 + 32 + r.nextInt(REGION * 16 - 64 - span);
        if (spawnRegion) {   // guaranteed landmark within 150-250 blocks of spawn
            double ang = Math.abs(r.nextDouble()) * Math.PI * 2.0;
            double rad = 150.0 + Math.abs(r.nextDouble()) * 100.0;
            ax = (int) Math.round(Math.cos(ang) * rad);
            az = (int) Math.round(Math.sin(ang) * rad);
        }
        // Stage B: keep stamped landmarks OFF the reserved macro sites
        // (Great Sluice Dam, sumps, ...). Deterministic re-rolls first - the
        // spawn guarantee survives - and a site that cannot dodge is refused.
        if (gen.macroSites != null) {
            for (int attempt = 0; attempt < 6 && gen.macroSites.reservedNear(ax, az, span); attempt++) {
                if (spawnRegion) {
                    double ang = Math.abs(r.nextDouble()) * Math.PI * 2.0;
                    double rad = 150.0 + Math.abs(r.nextDouble()) * 100.0;
                    ax = (int) Math.round(Math.cos(ang) * rad);
                    az = (int) Math.round(Math.sin(ang) * rad);
                } else {
                    ax = rx * REGION * 16 + 32 + r.nextInt(REGION * 16 - 64 - span);
                    az = rz * REGION * 16 + 32 + r.nextInt(REGION * 16 - 64 - span);
                }
            }
            if (gen.macroSites.reservedNear(ax, az, span)) return null;
        }
        // terrain grading: sample 4 corners + center; the stamp flattens a
        // terrace at the MEDIAN height (foundation skirts absorb the residual)
        int mn = Integer.MAX_VALUE, mx = Integer.MIN_VALUE, sum = 0;
        int[][] probes = {{ax, az}, {ax + l.w - 1, az}, {ax, az + l.d - 1},
                {ax + l.w - 1, az + l.d - 1}, {ax + l.w / 2, az + l.d / 2}};
        for (int[] p : probes) {
            int h = gen.heightAt(p[0], p[1]);
            mn = Math.min(mn, h); mx = Math.max(mx, h); sum += h;
        }
        if (mx - mn > MAX_SLOPE_DELTA) return null;   // true cliffs still refuse
        int median = sum / probes.length;
        int ay = Math.max(WorldGen.SEA + 2, Math.min(Chunk.SY - l.h - 2, median + 1));
        if (ay + l.h + 2 >= Chunk.SY) return null;
        Placement pl = new Placement();
        pl.landmark = l; pl.ax = ax; pl.ay = ay; pl.az = az;
        pl.medianY = median;
        return pl;
    }

    /** Called from WorldGen.decorate AFTER ruins: stamps every landmark whose
     *  AABB intersects this chunk (own + 8 neighbor regions queried). */
    public void stampForChunk(Chunk c, Rng r) {
        int bx = c.cx * 16, bz = c.cz * 16;
        int homeRegion = Math.floorDiv(bx, REGION * 16);
        int homeRegionZ = Math.floorDiv(bz, REGION * 16);
        for (int drx = -1; drx <= 1; drx++)
            for (int drz = -1; drz <= 1; drz++) {
                Placement pl = regionPlacement(homeRegion + drx, homeRegionZ + drz);
                if (pl == null) continue;
                if (!intersectsChunk(pl, bx, bz)) continue;
                stampIntersection(pl, c);
            }
    }

    private boolean intersectsChunk(Placement pl, int bx, int bz) {
        return pl.ax < bx + 16 && pl.ax + pl.landmark.w > bx
                && pl.az < bz + 16 && pl.az + pl.landmark.d > bz;
    }

    /** QA/testing: force a landmark at a world position (the /stamp command).
     *  Multi-chunk landmarks stamp EVERY intersecting chunk's slice (the
     *  4-chunk-wide blast hall spans up to 5x5 chunks). */
    public String spawnAt(String key, int ax, int ay, int az) {
        Landmark l = get(key);
        if (l == null) return "unknown structure (try /stamp list)";
        int ax0 = ax - l.w / 2, az0 = az - l.d / 2;
        int stamped = 0;
        for (int cx = Math.floorDiv(ax0, 16); cx <= Math.floorDiv(ax0 + l.w - 1, 16); cx++)
            for (int cz = Math.floorDiv(az0, 16); cz <= Math.floorDiv(az0 + l.d - 1, 16); cz++) {
                Chunk c = world.chunk(cx, cz);
                if (c == null) continue;
                Placement pl = new Placement();
                pl.landmark = l; pl.ax = ax0; pl.ay = ay; pl.az = az0; pl.medianY = ay - 1;
                stampIntersection(pl, c);
                stamped++;
            }
        if (stamped == 0) return "chunk not loaded";
        return "stamped " + l.name + " at " + ax + "," + ay + "," + az + " (" + stamped + " chunks)";
    }

    // ------------------------------------------------------------------ stamping

    private void stampIntersection(Landmark l, Chunk c, int ax, int ay, int az) {
        // G5.5b: the Stage-5 reservation record - the flora pass refuses
        // spots inside this box (+6 m margin), so trees never clip into
        // landmarks, boss pads or doorways.
        boolean known = false;
        for (int[] b : world.landmarkBoxes)
            if (b[0] == ax && b[1] == az) { known = true; break; }
        if (!known)
            world.landmarkBoxes.add(new int[]{ax - 6, az - 6, ax + l.w + 6, az + l.d + 6});
        Placement legacy = new Placement();
        legacy.landmark = l; legacy.ax = ax; legacy.ay = ay; legacy.az = az; legacy.medianY = ay - 1;
        stampIntersection(legacy, c);
    }

    /** Phase 9: stamps with terrain GRADING - terrain columns inside the
     *  footprint flatten to a clean terrace at the graded median height (fill
     *  up / cut down), then the landmark floors onto it with foundation skirts. */
    private void stampIntersection(Placement pl, Chunk c) {
        Landmark l = pl.landmark;
        int ax = pl.ax, ay = pl.ay, az = pl.az;
        stampCount++;
        int bx = c.cx * 16, bz = c.cz * 16;
        int x0 = Math.max(ax, bx), x1 = Math.min(ax + l.w - 1, bx + 15);
        int z0 = Math.max(az, bz), z1 = Math.min(az + l.d - 1, bz + 15);
        if (x0 > x1 || z0 > z1) return;

        // 0. Phase 9 TERRAIN GRADING: flatten the footprint ring to the graded
        //    terrace height (fill below median, cut above it) so landmarks read
        //    as deliberately SITED instead of half-buried / floating on slopes
        int gradeY = Math.max(WorldGen.SEA, pl.medianY);
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                int lx = x - bx, lz = z - bz;
                int h = gen.heightAt(x, z);
                if (h < gradeY) {
                    // fill up to the terrace with packed terrain
                    for (int y = h; y < gradeY; y++) {
                        if (c.getBlock(lx, y, lz) == 0) c.setBlockRaw(lx, y, lz, Blocks.COBBLESTONE);
                    }
                } else if (h > gradeY + 2) {
                    // cut the terrace down (keep a 2-block natural skin)
                    for (int y = gradeY + 2; y < h + 3 && y < Chunk.SY - 1; y++) {
                        if (c.getBlock(lx, y, lz) != 0) { c.setBlockRaw(lx, y, lz, 0); carvedCells++; }
                    }
                }
            }

        // 1. carve the AABB (hollow interiors; terrain never merges in)
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++)
                for (int y = Math.max(1, ay); y < Math.min(Chunk.SY - 1, ay + l.h); y++) {
                    int lx = x - bx, lz = z - bz;
                    if (c.getBlock(lx, y, lz) != 0) { c.setBlockRaw(lx, y, lz, 0); carvedCells++; }
                }

        // 2. foundation extrusion: every column with a stamped cell gets
        //    load-bearing smooth stone down to solid ground (no floating corners)
        int[] minYInCol = new int[l.w * l.d];
        java.util.Arrays.fill(minYInCol, Integer.MAX_VALUE);
        for (int i = 0; i < l.count; i++) {
            int ci = l.cellX[i] * l.d + l.cellZ[i];
            if (ci >= 0 && ci < minYInCol.length)
                minYInCol[ci] = Math.min(minYInCol[ci], l.cellY[i]);
        }
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                int lx = x - bx, lz = z - bz;
                int ci = (x - ax) * l.d + (z - az);
                if (ci < 0 || ci >= minYInCol.length || minYInCol[ci] == Integer.MAX_VALUE) continue;
                int ground = gen.heightAt(x, z);
                int baseY = Math.max(WorldGen.SEA, ground);
                for (int y = Math.min(baseY, ay + minYInCol[ci] - 1); y > 0; y--) {
                    int cur = c.getBlock(lx, y, lz);
                    if (cur != 0 && Blocks.solid(cur) && !Blocks.liquid(cur)) break;
                    c.setBlockRaw(lx, y, lz, Blocks.SMOOTH_STONE);
                    foundationCells++;
                }
            }

        // 3. cells (material 0 = carve/air; damage bit 49 -> rubble weathering)
        //    Phase 9: the decoded FORM (bits 16..21) + ORIENTATION (bits 22..31)
        //    now STAMP into the chunk shape sidecar instead of collapsing to a
        //    full cube - the authored stairs/slopes/arches finally mesh as authored.
        for (int i = 0; i < l.count; i++) {
            int wx = ax + l.cellX[i], wy = ay + l.cellY[i], wz = az + l.cellZ[i];
            int lx = wx - bx, lz = wz - bz;
            if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY) continue;
            int mat = l.cellMat[i] & 0xFF;
            if (mat == 0) continue;                              // carve marker (already air)
            int block = (mat < l.matBlocks.length) ? l.matBlocks[mat] : Blocks.STONE_BRICKS;
            if ((l.cellDamage[i] & 0x02) != 0 && (mat == 3 || mat == 1 || mat == 8))
                block = Blocks.RUBBLE;                            // steel/basalt/bulkhead weathering
            if (block != 0) {
                c.setBlockRaw(lx, wy, lz, block);
                int form = l.cellForm[i] & 0x3F;
                if (form > 0 && form <= 12 && block != Blocks.RUBBLE) {
                    int orient = l.cellOrient[i] & 0x3F;
                    c.setShape(lx, wy, lz, form | (orient << 6));
                }
            }
        }

        // 4. fixtures + arena/pad registration (each goes to its owning chunk)
        placeFixtures(l, c, ax, ay, az);

        // 5. noFeature: flora never punches through landmark floors
        for (int lx = Math.max(0, x0 - bx); lx <= Math.min(15, x1 - bx); lx++)
            for (int lz = Math.max(0, z0 - bz); lz <= Math.min(15, z1 - bz); lz++)
                c.markNoFeature(lx, lz);

        // 6. pre-bake structural validation (the collapse-storm killer)
        preBakeValidation(l, c, ax, ay, az);
    }

    /** Landmark-specific fixture wiring + boss-pad/arena registration. */
    private void placeFixtures(Landmark l, Chunk c, int ax, int ay, int az) {
        int w = l.w, d = l.d;
        switch (l.key) {
            case "blast_hall_04" -> {
                // Cold Forge boss arena: CLEAR 5x5 combat pad dead-center
                int pcx = ax + w / 2, pcz = az + d / 2;
                clearPad(c, pcx, ay + 1, pcz, 2, 5);
                if (ownsCell(c, pcx, pcz)) {
                    boolean known = false;
                    for (int[] f : world.forgeCenters)
                        if (f[0] == pcx && f[2] == pcz) { known = true; break; }
                    if (!known) world.forgeCenters.add(new int[]{pcx, ay + 1, pcz});
                }
                // fixtures off the pad: 2 blast furnaces, 2 braziers, 2 floodlights
                stampCell(c, ax + 6, ay + 1, az + 6, Blocks.BLAST_FURNACE);
                stampCell(c, ax + w - 7, ay + 1, az + d - 7, Blocks.BLAST_FURNACE);
                stampCell(c, ax + w / 2, ay + 1, az + 3, Blocks.ARC_BRAZIER);
                stampCell(c, ax + w / 2, ay + 1, az + d - 4, Blocks.ARC_BRAZIER);
                stampCell(c, ax + 3, ay + 1, az + d / 2, Blocks.FLOODLIGHT_TOWER);
                stampCell(c, ax + w - 4, ay + 1, az + d / 2, Blocks.FLOODLIGHT_TOWER);
                registerLoot(pcx, ay + 2, pcz,
                        "COLD FORGE BLAST HALL: 'THE OVENS KEPT BURNING LONG AFTER THE KEEPERS LEFT. SOMETHING STILL STOKES THEM.'");
            }
            case "habitat_theta_7" -> {
                // Bathyal Research Dome: dynamo + optic-cyan ring + floodlights
                int pcx = ax + w / 2, pcz = az + d / 2;
                stampCell(c, pcx, ay + 1, pcz, Blocks.DYNAMO_CORE);
                stampCell(c, ax + 4, ay + 1, az + 4, Blocks.FLOODLIGHT_TOWER);
                stampCell(c, ax + w - 5, ay + 1, az + d - 5, Blocks.FLOODLIGHT_TOWER);
                int ringR = Math.max(4, w / 5);
                for (int a = 0; a < 24; a++) {
                    double t = a * Math.PI * 2 / 24;
                    stampCell(c, pcx + (int) Math.round(Math.cos(t) * ringR), ay + 1,
                            pcz + (int) Math.round(Math.sin(t) * ringR), Blocks.OPTIC_CYAN);
                }
                registerLoot(pcx + 2, ay + 2, pcz,
                        "BATHYAL DOME: 'WE SURVEYED THE DEEP STRATA FROM HERE. THE DYNAMO STILL REMEMBERS THE TIDE.'");
                // PART 1: Solis Zero's arena (Act IV apex - the dome's split-light hall)
                registerBossArena(c, "solis_zero", pcx, ay + 1, pcz);
            }
            case "ruined_gloom_vault" -> {
                // (fixtures handled below like every landmark; the vault is
                // OPHIR's arena - Act III apex - the flooded vault crypt)
                registerBossArena(c, "ophir", ax + w / 2, ay + 1, az + d / 2);
            }
            case "industrial_kiln_foundry" -> {
                // PART 1: Valkor Iron Colossus' arena (Act II apex - the
                // kiln foundry spans; fixtures flow from the standard passes)
                registerBossArena(c, "valkor_iron_colossus", ax + w / 2, ay + 1, az + d / 2);
            }
            case "hydro_substation" -> placeHydroFixtures(c, ax, ay, az);
            default -> { }
        }
        // ---- Phase 9: ARCHITECTURAL LIGHTING PASS (every landmark) ----
        // entry beacons + wall torches every 8-10 blocks along the perimeter +
        // interior floor lamps - interiors are never pitch dark again.
        placeArchitecturalLighting(l, c, ax, ay, az);
    }

    /** Phase 9: deliberate in-landmark light layout: 2 entry beacons at the
     *  facade midpoints, perimeter sconces every ~9 blocks at floor+3 height,
     *  and interior torches on a coarse 10-block grid. Only cells that are AIR
     *  (visible interior space) receive fixtures. */
    private void placeArchitecturalLighting(Landmark l, Chunk c, int ax, int ay, int az) {
        int w = l.w, d = l.d;
        // entry beacons (midpoints of the north + south facades)
        stampCellIfAir(c, ax + w / 2, ay + 1, az + 1, Blocks.TORCH);
        stampCellIfAir(c, ax + w / 2, ay + 1, az + d - 2, Blocks.TORCH);
        // perimeter sconces every ~9 blocks (T2 warm light, both side walls)
        for (int x = 4; x < w - 3; x += 9) {
            stampCellIfAir(c, ax + x, ay + 3, az + 1, Blocks.TORCH);
            stampCellIfAir(c, ax + x, ay + 3, az + d - 2, Blocks.TORCH);
        }
        for (int z = 4; z < d - 3; z += 9) {
            stampCellIfAir(c, ax + 1, ay + 3, az + z, Blocks.TORCH);
            stampCellIfAir(c, ax + w - 2, ay + 3, az + z, Blocks.TORCH);
        }
        // interior ceiling-level floor lamps on a coarse grid (tier-3 warm)
        for (int x = 5; x < w - 4; x += 10)
            for (int z = 5; z < d - 4; z += 10)
                stampCellIfAir(c, ax + x, ay + 2, az + z, Blocks.GLOWSTONE != 0 ? Blocks.GLOWSTONE : Blocks.TORCH);
    }

    /** Stamps a light fixture only when the target cell is currently AIR. */
    private void stampCellIfAir(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY) return;
        if (c.getBlock(lx, wy, lz) != 0) return;
        c.setBlockRaw(lx, wy, lz, id);
    }

    /** PART 1: registers an apex-boss ARENA center (bossId, x, y, z) when this
     *  chunk owns the pad cell; Main rises the boss when the player closes
     *  within 26 blocks of an UNDEFEATED arena. */
    private void registerBossArena(Chunk c, String bossId, int pcx, int py, int pcz) {
        if (!ownsCell(c, pcx, pcz)) return;
        for (int[] a : world.bossArenas)
            if (a[1] == pcx && a[3] == pcz) return;   // already known
        world.bossArenas.add(new int[]{bossId.hashCode(), pcx, py, pcz});
        world.bossArenaIds.put(bossId.hashCode(), bossId);
    }

    /** Clears a square pad of blocks above floor level (boss combat pad). */
    private void clearPad(Chunk c, int pcx, int padY, int pcz, int half, int height) {
        for (int x = pcx - half; x <= pcx + half; x++)
            for (int z = pcz - half; z <= pcz + half; z++)
                for (int y = padY; y < padY + height; y++)
                    stampCell(c, x, y, z, 0);
    }

    private boolean ownsCell(Chunk c, int wx, int wz) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        return lx >= 0 && lx <= 15 && lz >= 0 && lz <= 15;
    }

    /** Writes one world cell if it falls in this chunk (fixture placement). */
    private void stampCell(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY) return;
        c.setBlockRaw(lx, wy, lz, id);
    }

    /** Loot cache + lore-tablet marker (consumed by Main when materializing drops). */
    private void registerLoot(int wx, int wy, int wz, String lore) {
        bf.game.ItemRegistry ir = bf.game.ItemRegistry.get();
        int tablet = ir.resolve("archive_tablet");
        if (tablet > 0)
            world.pendingLoot.add(new long[]{wx, wy, wz, tablet, 1, 0});
        int lantern = ir.resolve("lantern");
        if (lantern > 0)
            world.pendingLoot.add(new long[]{wx, wy + 1, wz, lantern, 1, 0});
        world.pendingLootLore.put(posKey(wx, wy, wz), lore);
    }

    public static String posKey(long wx, long wy, long wz) {
        return wx + "," + wy + "," + wz;
    }

    // ------------------------------------------------------------------ procedural Hydro Substation

    /**
     * The Hydro Substation (Aqueduct / Valve-Vault): a compact valve chamber
     * built procedurally - the studio export skipped this structure
     * ("struct 3-1 - does not compile"), so it is constructed from the
     * repo's own aqueduct-kit conventions:
     *  - a riveted-steel valve vault (13x9x13) on a basalt plating floor,
     *  - a sealed WATER BASIN (sources, flow 8) above a WATERWHEEL_GENERATOR
     *    turbine - live head pressure feeds the grid,
     *  - a CAPACITOR_BANK + RELAY_PYLON pair distributing the wattage,
     *  - conduit-trim floor dressing + copper trim.
     */
    private Landmark buildHydroSubstation() {
        Landmark l = new Landmark();
        l.key = "hydro_substation";
        l.name = "Hydro Substation";
        l.w = 13; l.h = 9; l.d = 13;
        l.procedural = true;
        l.lore = "HYDRO SUBSTATION: 'HEAD PRESSURE IS PATIENCE. THE VAULT LEARNS IT FASTER THAN WE DID.'";
        List<int[]> cells = new ArrayList<>();
        List<Integer> mats = new ArrayList<>();
        int W = 13, D = 13, H = 9;
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++) {
                boolean perimeter = x == 0 || x == W - 1 || z == 0 || z == D - 1;
                cells.add(new int[]{x, 0, z}); mats.add(1);                     // basalt floor
                if (perimeter) {
                    for (int y = 1; y < H; y++) { cells.add(new int[]{x, y, z}); mats.add(3); }  // steel walls
                } else if ((x + z) % 2 == 0 && x > 1 && x < W - 2 && z > 1 && z < D - 2) {
                    if (!(x >= 4 && x <= 8 && z >= 4 && z <= 8)) {              // keep the basin bay open
                        cells.add(new int[]{x, 1, z}); mats.add(5);             // conduit trim dressing
                    }
                }
            }
        // water basin: steel shell ring x/z 4..8, y 1..6 (floor of the basin is
        // the vault floor; the turbine well opens at the center)
        for (int x = 4; x <= 8; x++)
            for (int z = 4; z <= 8; z++) {
                boolean ring = x == 4 || x == 8 || z == 4 || z == 8;
                for (int y = 1; y <= 6; y++)
                    if (ring) { cells.add(new int[]{x, y, z}); mats.add(3); }
            }
        l.count = cells.size();
        l.cellX = new int[l.count]; l.cellY = new int[l.count]; l.cellZ = new int[l.count];
        l.cellMat = new byte[l.count]; l.cellForm = new byte[l.count];
        l.cellOrient = new byte[l.count]; l.cellDamage = new byte[l.count];
        for (int i = 0; i < l.count; i++) {
            int[] at = cells.get(i);
            l.cellX[i] = at[0]; l.cellY[i] = at[1]; l.cellZ[i] = at[2];
            l.cellMat[i] = (byte) (mats.get(i) & 0xFF);
        }
        l.matBlocks[1] = Blocks.MONOLITH_PLATING;  l.matAlias[1] = "basalt";
        l.matBlocks[3] = Blocks.FOUNDRY_RIVETED_STEEL; l.matAlias[3] = "steel";
        l.matBlocks[5] = Blocks.CONDUIT_TRIM;      l.matAlias[5] = "bus";
        return l;
    }

    /** Hydro-specific live wiring stamped per chunk intersection: the turbine
     *  at the chamber center under the sealed water column (head = 5), the
     *  capacitor bank + relay pylon flanking it on the grid. */
    private void placeHydroFixtures(Chunk c, int ax, int ay, int az) {
        stampCell(c, ax + 6, ay + 1, az + 6, Blocks.WATERWHEEL_GENERATOR);
        stampCell(c, ax + 2, ay + 1, az + 6, Blocks.CAPACITOR_BANK);
        stampCell(c, ax + 10, ay + 1, az + 6, Blocks.RELAY_PYLON);
        // G5.2b: the four BOSS TETHER pylons on the pad corners - the Bramble
        // Sentinel stays SHIELDED while any of them stands (destroy them to
        // drop the invulnerability). Matches BrambleSentinel.TETHER_OFFSETS.
        stampCell(c, ax + 1, ay + 1, az + 1, Blocks.FLOODLIGHT_TOWER);
        stampCell(c, ax + 11, ay + 1, az + 1, Blocks.FLOODLIGHT_TOWER);
        stampCell(c, ax + 1, ay + 1, az + 11, Blocks.FLOODLIGHT_TOWER);
        stampCell(c, ax + 11, ay + 1, az + 11, Blocks.FLOODLIGHT_TOWER);
        // sealed water sources above the wheel (the live head-pressure column)
        for (int x = 5; x <= 7; x++)
            for (int z = 5; z <= 7; z++) {
                int lx = ax + x - c.cx * 16, lz = az + z - c.cz * 16;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                for (int y = 2; y <= 6; y++) {
                    c.setBlockRaw(lx, ay + y, lz, Blocks.WATER);
                    c.setFlow(lx, ay + y, lz, 8);
                }
            }
        registerLoot(ax + 6, ay + 2, az + 8,
                "HYDRO SUBSTATION: 'HEAD PRESSURE IS PATIENCE. THE VAULT LEARNS IT FASTER THAN WE DID.'");
        // G5.2b: the S1 anchor-boss arena (the moss_stalker rig, worldScale ~9 m)
        registerBossArena(c, "bramble_sentinel", ax + 6, ay + 1, az + 6);
    }

    // ------------------------------------------------------------------ pre-bake validation

    private void preBakeValidation(Landmark l, Chunk c, int ax, int ay, int az) {
        int cx0 = c.cx * 16 + 8, cz0 = c.cz * 16 + 8;
        world.structural.validateNow(cx0, ay + l.h / 2, cz0);
        int bx = c.cx * 16, bz = c.cz * 16;
        for (int z = 0; z < l.d; z++)
            for (int x = 0; x < l.w; x++) {
                int lx = ax - bx + x, lz = az - bz + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                for (int y = 1; y < l.h + 4; y++) {
                    int wy = ay + y;
                    if (wy < 0 || wy >= Chunk.SY) break;
                    int id = c.getBlock(lx, wy, lz);
                    if (id <= 0 || !Blocks.structural(id)) continue;
                    float stress = world.stressAt(bx + lx, wy, bz + lz);
                    if (stress >= 1.0f) {
                        c.setBlockRaw(lx, wy, lz, Blocks.RUBBLE);
                        c.stress[Chunk.idx(lx, wy, lz)] = 0;
                    }
                }
            }
        world.structural.validateNow(cx0, ay + l.h / 2, cz0);
    }
}
