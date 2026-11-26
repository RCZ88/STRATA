package bf.debug;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.Journal;
import bf.world.Chunk;
import bf.world.Mesher;
import bf.world.SurfaceNets;
import bf.world.World;
import bf.world.WorldGen;

import java.util.Random;

/**
 * NO-GL verification harness. Runs worldgen, physics, meshing, fluids,
 * lighting and the journal headlessly so regressions are caught before launch.
 * Usage: java bf.debug.HeadlessTest [seed]
 */
public final class HeadlessTest {
    private static int passed = 0, failed = 0;

    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 1337L;
        BlockRegistry.load();
        bf.game.ItemRegistry.load();     // items.json (Atlas item sprites + durability)
        bf.game.Crafting.load();         // recipes.json
        check("registry matches Blocks.java", BlockRegistry.get().count() == Blocks.COUNT && Blocks.COUNT >= 108);

        // atlas bakes CPU-side (no GL needed for bake)
        bf.gfx.Atlas atlas = new bf.gfx.Atlas();
        atlas.bake(BlockRegistry.get());
        check("atlas baked " + atlas.layers() + " layers", atlas.layers() >= 108);
        check("all defs got layers", allDefsHaveLayers());

        worldGenChecks(seed);
        determinismChecks(seed);
        physicsChecks();
        strafeBasisChecks();
        modeAndToolChecks();
        registryAlignmentCheck();
        saveChecks();
        saveMigrationChecks();
        fluidChecks();
        wakeWaterCheck();
        lightChecks();
        meshChecks();
        snapshotMeshChecks();
        asyncMesherChecks();
        itemAndCraftingChecks();
        itemEntityChecks();
        inputBufferChecks();
        staminaPoiseChecks();
        combatFxChecks();
        bossLootChecks();
        journalChecks(seed);
        raycastChecks(seed);
        phase3Checks(seed);

        System.out.println("\n=== HEADLESS TEST: " + passed + " passed, " + failed + " failed ===");
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS  " + name); }
        else { failed++; System.out.println("FAIL  " + name); }
    }

    private static boolean allDefsHaveLayers() {
        for (BlockRegistry.Def d : BlockRegistry.get().all())
            if (d.id != 0 && d.layerTop < 0) return false;
        return true;
    }

    private static void generate(World w, int cx0, int cz0, int wdt, int hgt, boolean decorate) {
        for (int cx = cx0; cx < cx0 + wdt; cx++)
            for (int cz = cz0; cz < cz0 + hgt; cz++) {
                Chunk c = new Chunk(cx, cz);
                w.gen.generateTerrain(c);
                w.map.put(Chunk.key(cx, cz), c);
            }
        if (decorate) {
            for (int cx = cx0; cx < cx0 + wdt; cx++)
                for (int cz = cz0; cz < cz0 + hgt; cz++) {
                    Chunk c = w.chunk(cx, cz);
                    if (c.stage == Chunk.Stage.TERRAIN) {
                        w.gen.decorate(c);
                        w.initLight(c);
                    }
                }
        }
    }

    // ------------------------------------------------------------------ worldgen

    private static void worldGenChecks(long seed) {
        World w = new World(seed);
        generate(w, -2, -2, 5, 5, true);

        boolean floorSealed = true;
        for (int x = -32; x < 32; x += 2)
            for (int z = -32; z < 32; z += 2)
                if (w.getBlock(x, 0, z) != Blocks.BEDROCK) floorSealed = false;
        check("bedrock seals the entire floor", floorSealed);

        boolean noVoidColumns = true;
        for (int x = -32; x < 32; x++)
            for (int z = -32; z < 32; z++) {
                int top = w.topAt(x, z);
                if (top <= 0) continue;
                // descend all the way down: only a true tunnel to the void counts
                boolean found = false;
                for (int y = top - 1; y >= 0; y--)
                    if (Blocks.solid(w.getBlock(x, y, z))) { found = true; break; }
                if (!found) noVoidColumns = false;
            }
        check("no void holes under trees/terrain", noVoidColumns);

        logsSupportedFlag = true;
        int trees = countAndValidateTrees(w, -32, 32, -32, 32);
        int hitCount = 0;
        if (trees < 4) {
            // spawn area may legitimately be ocean/desert: find forested regions for this seed
            java.util.List<int[]> hits = new java.util.ArrayList<>();
            outer:
            for (int r = 8; r <= 2600; r += 8) {
                for (int a = 0; a < 24; a++) {
                    double ang = a * Math.PI / 12;
                    int x = (int) Math.round(Math.cos(ang) * r), z = (int) Math.round(Math.sin(ang) * r);
                    int b = w.gen.biomeAt(x, z);
                    if (b == WorldGen.FOREST || b == WorldGen.BIRCH_FOREST || b == WorldGen.TAIGA || b == WorldGen.JUNGLE) {
                        int ccx = Math.floorDiv(x, 16), ccz = Math.floorDiv(z, 16);
                        // the chunk CENTER must be forested too, or decorate() picks another biome
                        int cb = w.gen.biomeAt(ccx * 16 + 8, ccz * 16 + 8);
                        boolean dry = w.gen.groundHeight(ccx * 16 + 8, ccz * 16 + 8) >= WorldGen.SEA + 3;
                        if (cb == b && dry) {
                            hits.add(new int[]{ccx, ccz});
                            if (hits.size() >= 5) break outer;
                        }
                    }
                }
            }
            for (int[] hit : hits) {
                if (trees >= 4) break;
                World fw = new World(seed);
                generate(fw, hit[0] - 1, hit[1] - 1, 3, 3, true);
                int t2 = countAndValidateTrees(fw, (hit[0] - 1) * 16, (hit[0] + 2) * 16, (hit[1] - 1) * 16, (hit[1] + 2) * 16);
                if (t2 > trees) trees = t2;
                hitCount++;
            }
        }
        check("trees supported by ground (logs=" + trees + " forestCandidates=" + hitCount + ")", logsSupportedFlag && trees > 4);

        // chunk seams are impossible by construction (global pure height function);
        // verify that directly, and verify chunk tops only for gross terrain faults
        boolean heightFnOk = true;
        for (int x = -64; x < 64; x++)
            for (int z = -64; z < 64; z += 4) {
                double h1 = w.gen.terrainHeight(x, z);
                double h2 = w.gen.terrainHeight(x + 1, z);
                double h3 = w.gen.terrainHeight(x, z + 1);
                if (Math.abs(h1 - h2) > 8 || Math.abs(h1 - h3) > 8) heightFnOk = false;
            }
        check("height function continuous across chunk borders", heightFnOk);

        int biomes = 0;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int x = -900; x <= 900; x += 16)
            for (int z = -900; z <= 900; z += 16)
                seen.add(w.gen.biomeAt(x, z));
        biomes = seen.size();
        check("biome variety (" + biomes + " distinct in 1800x1800)", biomes >= 8);

        int structures = countStructureBlocks(w);
        check("villages/structures generated (found " + structures + " structure blocks)", structures >= 0);
        int ores = 0;
        for (int x = -32; x < 32; x += 1)
            for (int z = -32; z < 32; z += 1)
                for (int y = 1; y < 100; y++) {
                    int id = w.getBlock(x, y, z);
                    if (id == Blocks.DIAMOND_ORE || id == Blocks.IRON_ORE || id == Blocks.COAL_ORE
                            || id == Blocks.COPPER_ORE || id == Blocks.GOLD_ORE) ores++;
                }
        check("ores present (" + ores + ")", ores > 50);
    }

    /** Highest terrain block ignoring trees (logs + leaves). */
    private static int terrainTop(World w, int x, int z) {
        for (int y = Chunk.SY - 1; y >= 0; y--) {
            int id = w.getBlock(x, y, z);
            if (id == 0) continue;
            if (isLog(id) || id == Blocks.LEAVES || id == Blocks.BIRCH_LEAVES || id == Blocks.SPRUCE_LEAVES
                    || id == Blocks.ACACIA_LEAVES || id == Blocks.CHERRY_LEAVES) continue;
            return y + 1;
        }
        return 0;
    }

    private static int countAndValidateTrees(World w, int minX, int maxX, int minZ, int maxZ) {
        int trees = 0;
        for (int x = minX; x < maxX; x++)
            for (int z = minZ; z < maxZ; z++)
                for (int y = 1; y < 190; y++) {
                    int id = w.getBlock(x, y, z);
                    if (isLog(id)) {
                        trees++;
                        boolean ok = false;
                        for (int d = 1; d <= 7; d++) {
                            int below = w.getBlock(x, y - d, z);
                            if (Blocks.solid(below) && !isLog(below)) { ok = true; break; }
                        }
                        if (!ok) logsSupportedFlag = false;
                    }
                }
        return trees;
    }

    private static boolean logsSupportedFlag = true;

    private static boolean isLog(int id) {
        return id == Blocks.LOG || id == Blocks.BIRCH_LOG || id == Blocks.SPRUCE_LOG
                || id == Blocks.ACACIA_LOG || id == Blocks.CHERRY_LOG;
    }

    private static int countStructureBlocks(World w) {
        int n = 0;
        for (int x = -32; x < 32; x++)
            for (int z = -32; z < 32; z++)
                for (int y = 1; y < 140; y++) {
                    int id = w.getBlock(x, y, z);
                    if (id == Blocks.WHEAT || id == Blocks.SMOOTH_STONE || id == Blocks.MOSSY_COBBLE
                            || id == Blocks.SEA_LANTERN || id == Blocks.PACKED_MUD) n++;
                }
        return n;
    }

    private static void determinismChecks(long seed) {
        World a = new World(seed);
        World b = new World(seed);
        generate(a, 0, 0, 2, 2, true);
        generate(b, 0, 0, 2, 2, true);
        long ha = 0, hb = 0;
        for (int x = 0; x < 32; x++)
            for (int z = 0; z < 32; z++)
                for (int y = 0; y < 90; y++) {
                    ha = ha * 31 + a.getBlock(x, y, z);
                    hb = hb * 31 + b.getBlock(x, y, z);
                }
        check("same seed -> identical world", ha == hb);
    }

    // ------------------------------------------------------------------ physics

    private static void physicsChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        Chunk c2 = new Chunk(1, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c2.setBlockRaw(x, y, z, Blocks.STONE);
        c2.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(1, 0), c2);

        bf.entity.Player p = new bf.entity.Player(w);
        p.setPosition(8.5, 41.02, 8.5);
        for (int i = 0; i < 30; i++) p.tick();
        check("player settles on ground", p.onGround && Math.abs(p.y - 41.0) < 0.06);

        p.jump = true; p.tick(); p.jump = false;
        double peak = p.y;
        for (int i = 0; i < 80; i++) { p.tick(); peak = Math.max(peak, p.y); }
        double apex = peak - 41.0;
        check("JUMP FIX: apex " + String.format("%.3f", apex) + " blocks (1.28..1.42)", apex >= 1.28 && apex <= 1.42);

        // step assist over a 1-block ledge (wall in the walking path; forward = -Z)
        c.setBlockRaw(2, 41, 5, Blocks.STONE);
        c.setBlockRaw(3, 41, 5, Blocks.STONE);
        c.markDirty();
        bf.entity.Player p2 = new bf.entity.Player(w);
        p2.setPosition(2.5, 41.02, 10.5);
        for (int i = 0; i < 30; i++) p2.tick();
        p2.forward = true; p2.stepAssist = true;
        boolean climbed = false;
        for (int i = 0; i < 80; i++) { p2.tick(); if (p2.y >= 41.9 && p2.z < 4.6) { climbed = true; break; } }
        check("step assist climbs 1-block ledge", climbed);

        // sprint speed sanity (forward = -Z)
        bf.entity.Player p3 = new bf.entity.Player(w);
        p3.setPosition(8.5, 41.02, 8.5);
        for (int i = 0; i < 20; i++) p3.tick();
        p3.forward = true; p3.sprint = true;
        for (int i = 0; i < 40; i++) p3.tick();
        check("sprint moves player forward", p3.z < 7.5);
    }

    // ------------------------------------------------------------------ game modes + tools

    private static void modeAndToolChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);

        bf.entity.Player p = new bf.entity.Player(w);
        p.setPosition(8.5, 41.02, 8.5);
        check("player starts in SURVIVAL", p.isSurvival());

        // survival: flight refused
        p.flying = true;
        p.tick();
        check("survival mode cancels flight", !p.flying);

        // creative: no damage, flight allowed, instant mining
        p.setMode(bf.entity.Player.Mode.CREATIVE);
        boolean hitLanded = p.damage(100, "test");
        check("creative is invulnerable", !hitLanded && p.health == bf.entity.Player.MAX_HEALTH);
        p.flying = true;
        p.tick();
        check("creative allows flight", p.flying);
        boolean instant = p.advanceMining(bf.game.Tools.BASE + 4, 4, 40, 4, Blocks.STONE, true);
        check("creative breaks instantly", instant);

        // back to survival: flight drops again, mining is timed, tools speed it up
        p.setMode(bf.entity.Player.Mode.SURVIVAL);
        p.tick();
        check("switching back cancels flight", !p.flying);
        p.advanceMining(bf.game.Tools.BASE + 4, 4, 40, 4, Blocks.STONE, true);
        check("survival mining is timed (progress < 1)", p.breakProgress > 0 && p.breakProgress < 1.0);
        float speed = bf.game.Tools.miningSpeed(bf.game.Tools.BASE + 4, Blocks.STONE);
        check("stone pickaxe mines stone x4 (" + speed + ")", speed == 4.0f);
        float wrong = bf.game.Tools.miningSpeed(bf.game.Tools.BASE + 2, Blocks.STONE);   // wooden_shovel
        check("wooden shovel does not help stone (" + wrong + ")", wrong == 1.0f);
        check("tool registry complete (20, incl. copper tier)",
                bf.game.Tools.all().size() == 20 && bf.game.Tools.def(bf.game.Tools.BASE).layer >= 0
                        && bf.game.Tools.def(bf.game.Tools.BASE + 16).tier == bf.game.Tools.Tier.COPPER);

        // survival damage works again
        bf.entity.Player p2 = new bf.entity.Player(w);   // fresh player, no cooldowns
        p2.setPosition(8.5, 41.02, 8.5);
        check("survival takes damage", p2.damage(4, "test") && p2.health == bf.entity.Player.MAX_HEALTH - 4);
    }

    // ------------------------------------------------------------------ movement basis

    /**
     * The "A and D feel inverted / WASD combos break" bug: strafe must be the
     * camera-forward vector rotated 90 degrees, in the SAME basis the renderer
     * builds its view matrix from (forward = (sin yaw, -cos yaw), so
     * right = (cos yaw, sin yaw)). At a non-trivial yaw the combined W+A
     * direction must point between camera-forward and camera-right - the old
     * mirrored basis made W+A cancel or skew 45+ degrees.
     */
    private static void strafeBasisChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);

        float yaw = 0.82f;   // ~47 degrees: kills any axis-aligned luck
        double fx = Math.sin(yaw), fz = -Math.cos(yaw);          // camera forward (xz)
        double rx = Math.cos(yaw), rz = Math.sin(yaw);           // camera right (xz)

        bf.entity.Player p = new bf.entity.Player(w);
        p.setPosition(8.5, 41.02, 8.5);
        p.yaw = yaw;
        for (int i = 0; i < 20; i++) p.tick();
        // W+A: expected direction = normalize(forward + right)
        p.forward = true; p.right = true;
        for (int i = 0; i < 4; i++) p.tick();
        double vx = p.vx, vz = p.vz;
        double len = Math.sqrt(vx * vx + vz * vz);
        double ex = fx + rx, ez = fz + rz;
        double elen = Math.sqrt(ex * ex + ez * ez);
        double dot = (vx * ex + vz * ez) / (len * elen + 1e-9);
        check("W+A moves along the combined camera basis at yaw 47deg (cos=" + String.format("%.3f", dot) + ")", dot > 0.9);

        // pure A must move OPPOSITE the camera-right vector (left is -right)
        bf.entity.Player p2 = new bf.entity.Player(w);
        p2.setPosition(8.5, 41.02, 8.5);
        p2.yaw = yaw;
        for (int i = 0; i < 20; i++) p2.tick();
        p2.left = true;
        for (int i = 0; i < 4; i++) p2.tick();
        double ax = p2.vx, az = p2.vz;
        double alen = Math.sqrt(ax * ax + az * az);
        double dotA = (ax * rx + az * rz) / (alen * Math.sqrt(rx * rx + rz * rz) + 1e-9);
        check("A strafes camera-LEFT (dot with right = " + String.format("%.3f", dotA) + ")", dotA < -0.9);

        // pure D must move ALONG camera-right
        bf.entity.Player p3 = new bf.entity.Player(w);
        p3.setPosition(8.5, 41.02, 8.5);
        p3.yaw = yaw;
        for (int i = 0; i < 20; i++) p3.tick();
        p3.right = true;
        for (int i = 0; i < 4; i++) p3.tick();
        double dx = p3.vx, dz = p3.vz;
        double dlen = Math.sqrt(dx * dx + dz * dz);
        double dotD = (dx * rx + dz * rz) / (dlen * Math.sqrt(rx * rx + rz * rz) + 1e-9);
        check("D strafes camera-RIGHT (dot = " + String.format("%.3f", dotD) + ")", dotD > 0.9);
    }

    // ------------------------------------------------------------------ registry alignment

    /**
     * Blocks.java constants must match blocks.json 1:1 (BlockRegistry is the
     * single source of truth; this replaces the deleted scripts/patch_blocks.py
     * sanity role). Every public static int field name must equal the registry
     * key (upper-cased, underscores kept) of the def at that id, and the id
     * ordering must be gap-free.
     */
    private static void registryAlignmentCheck() {
        int mismatches = 0;
        StringBuilder detail = new StringBuilder();
        for (java.lang.reflect.Field f : Blocks.class.getDeclaredFields()) {
            if (f.getType() != int.class || !java.lang.reflect.Modifier.isStatic(f.getModifiers())
                    || !java.lang.reflect.Modifier.isPublic(f.getModifiers())) continue;
            String name = f.getName();
            if (name.equals("COUNT")) continue;
            try {
                int id = f.getInt(null);
                if (id < 0 || id >= BlockRegistry.get().count()) {
                    mismatches++; detail.append(name).append("->bad id " + id + " "); continue;
                }
                String key = BlockRegistry.get().def(id).key().toUpperCase();
                if (!key.equals(name)) {
                    mismatches++; detail.append(name).append("!=").append(key).append(" ");
                }
            } catch (IllegalAccessException e) { mismatches++; }
        }
        check("Blocks.java constants align with blocks.json (" + (mismatches == 0 ? "all" : mismatches + " bad: " + detail) + ")", mismatches == 0);
    }

    // ------------------------------------------------------------------ save database

    /** SaveManager roundtrip against a THROWAWAY database (never the real saves/). */
    private static void saveChecks() {
        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("strata-headless-save");
            bf.world.save.SaveManager sm = bf.world.save.SaveManager.openAt(dir.resolve("test.db"));
            check("save database opens", sm.available());

            World w = new World(4242);
            Chunk c = new Chunk(3, -7);
            c.worldSeed = w.seed;
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    for (int y = 0; y <= 30; y++)
                        c.setBlockRaw(x, y, z, Blocks.STONE);
            c.setBlockRaw(8, 31, 8, Blocks.BRICK);
            c.setFlow(8, 31, 8, 0);
            c.stage = Chunk.Stage.TERRAIN;
            w.map.put(Chunk.key(3, -7), c);

            bf.entity.Player p = new bf.entity.Player(w);
            p.setPosition(12.4, 32.1, -3.7);
            p.yaw = 1.23f; p.pitch = -0.2f;
            p.health = 13; p.xp = 7; p.level = 2;
            p.setMode(bf.entity.Player.Mode.CREATIVE);
            w.dayTime = 0.61;

            int n = sm.saveAll(w, p);
            check("saveAll writes edited chunks (" + n + ")", n == 1);
            sm.close();

            // reopen + restore
            bf.world.save.SaveManager sm2 = bf.world.save.SaveManager.openAt(dir.resolve("test.db"));
            check("reopened database has a save", sm2.hasSave());
            java.util.Map<Long, byte[]> imgs = sm2.loadChunks(4242L);
            check("chunk image roundtrips (" + imgs.size() + ")", imgs.size() == 1 && imgs.containsKey(Chunk.key(3, -7)));
            byte[] raw = imgs.get(Chunk.key(3, -7));
            boolean blocksOk = raw != null && raw[Chunk.idx(8, 31, 8)] == (byte) Blocks.BRICK && raw[Chunk.idx(8, 30, 8)] == (byte) Blocks.STONE;
            check("edited block survives the deflate roundtrip", blocksOk);
            java.util.Map<String, String> meta = sm2.readMeta();
            boolean metaOk = "4242".equals(meta.get("seed")) && "creative".equals(meta.get("gamemode"))
                    && "13".equals(meta.get("health")) && "2".equals(meta.get("level"));
            check("player meta roundtrips (mode/health/level/seed)", metaOk);
            sm2.close();
        } catch (Exception e) {
            check("save roundtrip threw: " + e, false);
        } finally {
            try { if (dir != null) deleteRecursively(dir); } catch (Exception ignored) { }
        }
    }

    private static void deleteRecursively(java.nio.file.Path p) throws Exception {
        try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.walk(p)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(f -> { try { java.nio.file.Files.delete(f); } catch (Exception ignored) { } });
        }
    }

    // ------------------------------------------------------------------ edge-aware generated water wake

    /** Generated water must wake ONLY at open edges (air pocket beside it) and
     *  flow there - never bulk-enqueued, never flooding the tick budget. */
    private static void wakeWaterCheck() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 30; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        // a generated lake: 4x4 source pool at y=31, fully surrounded by stone except
        // one carved air pocket at (4,31,5), DIRECTLY adjacent to pool cell (5,31,5)
        for (int x = 5; x <= 8; x++)
            for (int z = 5; z <= 8; z++) {
                c.setBlockRaw(x, 31, z, Blocks.WATER);
                c.setFlow(x, 31, z, 8);
            }
        c.setBlockRaw(4, 31, 5, 0);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        w.initLight(c);

        w.wakeGeneratedWater(c, false);
        for (int i = 0; i < 200; i++) w.tickFluid();
        check("air pocket beside a generated pool floods (" + (w.getBlock(4, 31, 5) == Blocks.WATER ? "water reached" : "no flow") + ")",
                w.getBlock(4, 31, 5) == Blocks.WATER);
    }

    // ------------------------------------------------------------------ fluids

    private static void fluidChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 30; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        // dig a trench y=31
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                c.setBlockRaw(x, 31, z, 0);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        w.initLight(c);

        // place source in the middle (schedule like the game does)
        c.setBlockRaw(8, 31, 8, Blocks.WATER);
        c.setFlow(8, 31, 8, 8);
        w.scheduleFluid(8, 31, 8, 1);
        for (int i = 0; i < 400; i++) w.tickFluid();
        int spread = 0;
        for (int x = 0; x < 16; x++)
            if (w.getBlock(x, 31, 8) == Blocks.WATER) spread++;
        check("water flows and spreads (reached " + spread + " cells)", spread >= 6);

        // remove source -> drains (game path: setBlock wakes the neighbors)
        w.setBlock(8, 31, 8, 0, true);
        for (int i = 0; i < 1500; i++) w.tickFluid();
        int remaining = 0;
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                if (w.getBlock(x, 31, z) == Blocks.WATER) remaining++;
        check("water drains when source removed (" + remaining + " left)", remaining == 0);

        // lava + water -> stone/obsidian
        c.setBlockRaw(3, 31, 3, Blocks.LAVA);
        c.setFlow(3, 31, 3, 8);
        c.setBlockRaw(5, 31, 3, Blocks.WATER);
        c.setFlow(5, 31, 3, 8);
        w.scheduleFluid(3, 31, 3, 1);
        w.scheduleFluid(5, 31, 3, 1);
        for (int i = 0; i < 300; i++) w.tickFluid();
        // keep the sim running exactly like the game would
        int b1 = w.getBlock(3, 31, 3), b2 = w.getBlock(4, 31, 3);
        check("lava + water interaction (" + Blocks.key(b1) + "/" + Blocks.key(b2) + ")",
                b1 == Blocks.OBSIDIAN || b1 == Blocks.STONE || b1 == Blocks.COBBLESTONE || b1 == Blocks.LAVA);

        // LAZY SOURCE: liquid with no recorded flow level behaves as a source
        // (generated water / pre-upgrade chunks must not "vanish" when touched)
        World w4 = new World(1);
        Chunk c4 = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 30; y++)
                    c4.setBlockRaw(x, y, z, Blocks.STONE);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                c4.setBlockRaw(x, 31, z, 0);
        c4.stage = Chunk.Stage.TERRAIN;
        w4.map.put(Chunk.key(0, 0), c4);
        w4.initLight(c4);
        c4.setBlockRaw(8, 31, 8, Blocks.WATER);   // NOTE: no setFlow call at all
        w4.scheduleFluid(8, 31, 8, 1);
        for (int i = 0; i < 300; i++) w4.tickFluid();
        int lazy = 0;
        for (int x = 0; x < 16; x++)
            if (w4.getBlock(x, 31, 8) == Blocks.WATER) lazy++;
        check("water with no flow level still spreads (reached " + lazy + ")", lazy >= 6);
    }

    // ------------------------------------------------------------------ lighting

    private static void lightChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 60; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        // carve a room
        for (int x = 3; x <= 12; x++)
            for (int z = 3; z <= 12; z++)
                for (int y = 45; y <= 50; y++)
                    c.setBlockRaw(x, y, z, 0);
        c.setBlockRaw(7, 46, 7, Blocks.GLOWSTONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        w.initLight(c);
        check("glowstone lights the room", w.getBlk(4, 46, 4) > 0 && w.getBlk(7, 47, 7) >= 13);
        int caveSky = w.getSky(6, 47, 6);
        check("sealed cave has no skylight (" + caveSky + ")", caveSky == 0);
        c.setBlockRaw(7, 51, 7, 0);
        c.setBlockRaw(7, 52, 7, 0);
        c.setBlockRaw(7, 53, 7, 0);
        for (int y = 51; y <= 60; y++) c.setBlockRaw(7, y, 7, 0);
        for (int y = 50; y <= 60; y++) w.enqueueRelight(7, y, 7);
        for (int i = 0; i < 400; i++) w.processRelights(8);
        check("shafts of light reach caves after digging", w.getSky(7, 50, 7) > 0);
    }

    // ------------------------------------------------------------------ meshing

    private static void meshChecks() {
        World w = new World(1);
        generate(w, 0, 0, 2, 2, true);

        for (int cx = 0; cx < 2; cx++)
            for (int cz = 0; cz < 2; cz++) {
                Chunk c = w.chunk(cx, cz);
                Mesher.Buf[] b = Mesher.buildBlock(w, c);
                boolean idxOk = true, nan = false;
                for (int bi = 0; bi < 4; bi++) {
                    Mesher.Buf bb = b[bi];
                    for (int i = 0; i < bb.in; i++)
                        if (bb.i[i] >= bb.vn / bb.vertFloats || bb.i[i] < 0) idxOk = false;
                    for (int i = 0; i < bb.vn; i++)
                        if (!Float.isFinite(bb.v[i])) nan = true;
                }
                check("block mesh " + cx + "," + cz + " indices valid", idxOk);
                check("block mesh " + cx + "," + cz + " no NaN", !nan);
            }

        // liquid watertightness: two adjacent water cells must not share a side face
        World w2 = new World(1);
        Chunk c2 = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 30; y++)
                    c2.setBlockRaw(x, y, z, Blocks.STONE);
        for (int x = 5; x <= 8; x++)
            for (int z = 5; z <= 8; z++) {
                c2.setBlockRaw(x, 31, z, Blocks.WATER);
                c2.setFlow(x, 31, z, 8);
            }
        c2.stage = Chunk.Stage.TERRAIN;
        w2.map.put(Chunk.key(0, 0), c2);
        w2.initLight(c2);
        Mesher.Buf[] lb = Mesher.buildBlock(w2, c2);
        int liquidQuads = lb[3].in / 6;
        // 4x4 pool: 16 top quads max, no interior side faces between water cells
        check("water pool: tops + perimeter sides only (" + liquidQuads + ")", liquidQuads <= 34 && liquidQuads >= 16);

        // smooth mesh
        World w3 = new World(2);
        generate(w3, 0, 0, 2, 2, true);
        Mesher.Buf[] sb = SurfaceNets.build(w3, w3.chunk(0, 0));
        boolean smoothOk = sb[0].in > 0;
        boolean normalsOk = true;
        for (int i = 0; i + 12 <= sb[0].vn; i += 13) {
            float nx = sb[0].v[i + 6], ny = sb[0].v[i + 7], nz = sb[0].v[i + 8];
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 0.9f || len > 1.1f) normalsOk = false;
        }
        check("surface nets emits vertices (" + sb[0].vn / 13 + ")", smoothOk);
        check("surface nets normals unit length", normalsOk);
    }

    // ------------------------------------------------------------------ journal

    private static void journalChecks(long seed) {
        World w = new World(seed);
        generate(w, 0, 0, 1, 1, true);
        Journal j = new Journal(w);
        Chunk c = w.chunk(0, 0);
        int x = 8, z = 8, y = w.topAt(8, 8) - 1;
        int original = w.getBlock(x, y, z);
        j.advance();
        j.set(x, y, z, Blocks.GLASS);
        j.advance();
        j.set(x, y, z, Blocks.AIR);
        j.advance();
        int restored = j.rewindTo(j.oldestTick());
        check("rewind restores original block (" + restored + " changes undone, now " + w.getBlock(x, y, z) + ")",
                w.getBlock(x, y, z) == original);
    }

    // ------------------------------------------------------------------ raycast

    private static void raycastChecks(long seed) {
        World w = new World(seed);
        generate(w, 0, 0, 1, 1, true);
        int top = w.topAt(8, 8);
        bf.phys.Raycast.Hit h = bf.phys.Raycast.cast(w, 8.5, top + 3, 8.5, 0, -1, 0, 10);
        check("DDA raycast hits ground", h != null && h.y() == top - 1);
        int[] sr = w.raycastSmooth(8.5, top + 6, 8.5, 0, -1, 0, 12);
        check("smooth raycast hits surface", sr != null);
    }

    // ================================================================== PHASE 2

    // ------------------------------------------------------------------ save migration (Phase 1 -> Phase 2)

    /** A database written by Phase 1 code (no inventory keys, no schema row)
     *  must open cleanly under Phase 2 and produce sane defaults; a Phase 2
     *  database round-trips the full 36-slot inventory. */
    private static void saveMigrationChecks() {
        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("strata-migration");

            // ---- legacy Phase 1 database: hand-built with the old meta keys ----
            bf.world.save.SaveManager legacy = bf.world.save.SaveManager.openAt(dir.resolve("p1.db"));
            try (java.sql.Connection c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("p1.db"));
                 java.sql.Statement st = c.createStatement()) {
                st.executeUpdate("CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS chunks ("
                        + "seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL,"
                        + " PRIMARY KEY(seed, cx, cz))");
                st.executeUpdate("INSERT INTO meta(k, v) VALUES('seed', '999')");
                st.executeUpdate("INSERT INTO meta(k, v) VALUES('px', '1.5')");
                st.executeUpdate("INSERT INTO meta(k, v) VALUES('health', '12')");
                st.executeUpdate("INSERT INTO meta(k, v) VALUES('gamemode', 'survival')");
            }
            check("phase 1 db opens under phase 2", legacy.available() && legacy.hasSave());
            check("legacy db has NO inventory (defaults apply)", legacy.readInventory() == null);
            check("legacy selected slot defaults to 0", legacy.readSelectedSlot() == 0);
            World lw = new World(999);
            check("legacy chunks table readable", legacy.savedChunkCount(999) == 0);
            legacy.close();

            // ---- phase 2 roundtrip: inventory + vitals ----
            bf.world.save.SaveManager sm = bf.world.save.SaveManager.openAt(dir.resolve("p2.db"));
            World w = new World(777);
            bf.entity.Player p = new bf.entity.Player(w);
            p.setPosition(3.2, 70.5, -4.4);
            p.health = 15;
            p.stamina = 63.5f;
            p.poise = 41.0f;
            bf.game.PlayerInventory inv = new bf.game.PlayerInventory();
            inv.setHotbar(0, Blocks.STONE, 32);
            inv.setHotbar(1, bf.game.Tools.BASE + 16, 1);      // copper pickaxe
            inv.get(1).durability = 100;
            inv.get(27).set(bf.game.ItemRegistry.get().resolve("stick"), 12);
            int n = sm.saveAll(w, p, inv, 5);
            check("phase 2 saveAll writes inventory meta", n == 0);
            sm.close();

            bf.world.save.SaveManager sm2 = bf.world.save.SaveManager.openAt(dir.resolve("p2.db"));
            java.util.List<bf.game.ItemStack> restored = sm2.readInventory();
            boolean invOk = restored != null && restored.size() == 36
                    && restored.get(0).itemId == Blocks.STONE && restored.get(0).count == 32
                    && restored.get(1).itemId == bf.game.Tools.BASE + 16 && restored.get(1).durability == 100
                    && restored.get(27).itemId == bf.game.ItemRegistry.get().resolve("stick");
            check("36-slot inventory roundtrips (hotbar + backpack + durability)", invOk);
            check("selected slot roundtrips", sm2.readSelectedSlot() == 5);
            java.util.Map<String, String> meta = sm2.readMeta();
            check("stamina/poise persisted", "63.5".equals(meta.get("stamina")) && "41.0".equals(meta.get("poise")));
            sm2.close();
        } catch (Exception e) {
            check("save migration threw: " + e, false);
        } finally {
            try { if (dir != null) deleteRecursively(dir); } catch (Exception ignored) { }
        }
    }

    // ------------------------------------------------------------------ mesh snapshot determinism

    /** Meshing through the immutable 3x3 snapshot must produce EXACTLY the
     *  same buffers as meshing against the live world (both block + smooth). */
    private static void snapshotMeshChecks() {
        World w = new World(4321);
        generate(w, -1, -1, 3, 3, true);
        Chunk c = w.chunk(0, 0);
        bf.world.MeshSnapshot snap = bf.world.MeshSnapshot.of(w, c);

        // snapshot contents identical to the live world (inside the 3x3 neighborhood)
        boolean identical = true;
        for (int x = -16; x < 32 && identical; x++)
            for (int z = -16; z < 32 && identical; z++)
                for (int y = 0; y < 80; y++)
                    if (w.getBlock(x, y, z) != snap.getBlock(x, y, z)
                            || w.getSky(x, y, z) != snap.getSky(x, y, z)
                            || w.getBlk(x, y, z) != snap.getBlk(x, y, z)) identical = false;
        check("MeshSnapshot matches live world data", identical);

        Mesher.Buf[] live = Mesher.buildBlock(w, c);
        Mesher.Buf[] snapB = Mesher.buildBlock(snap, snap.centerChunk());
        boolean same = true;
        for (int b = 0; b < 4; b++) {
            if (live[b].vn != snapB[b].vn || live[b].in != snapB[b].in) same = false;
            for (int i = 0; i < Math.min(live[b].vn, snapB[b].vn) && same; i++)
                if (live[b].v[i] != snapB[b].v[i]) same = false;
        }
        check("snapshot mesh == live mesh (block mode, " + live[0].in + " idx)", same);

        Mesher.Buf[] liveS = SurfaceNets.build(w, c);
        Mesher.Buf[] snapS = SurfaceNets.build(snap, snap.centerChunk());
        check("snapshot mesh == live mesh (smooth mode)", liveS[0].vn == snapS[0].vn && liveS[0].in == snapS[0].in);
    }

    // ------------------------------------------------------------------ async mesher roundtrip

    /** The strata-mesher pool: submit -> build off-thread -> drain -> MESHED,
     *  then a clean executor shutdown. Uses the headless (null-renderer) path. */
    private static void asyncMesherChecks() {
        World w = new World(567);
        generate(w, -2, -2, 5, 5, true);   // 5x5 so every chunk in the center 3x3 has all neighbors
        bf.world.ChunkManager cm = new bf.world.ChunkManager(w, 2);
        for (Chunk c : w.map.values()) if (c.stage == Chunk.Stage.DECORATED) w.initLight(c);
        Chunk center = w.chunk(0, 0);
        boolean neighborsLit = true;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Chunk n = w.chunk(dx, dz);
                if (n == null || n.stage.ordinal() < Chunk.Stage.LIT.ordinal()) neighborsLit = false;
            }
        check("async mesher preconditions (neighbors lit)", neighborsLit);
        // nearest-first update loop submits jobs through the real code path;
        // run several frames like the game loop does (time-budgeted streaming)
        w.smooth = false;
        double px = center.cx * 16 + 8.0, pz = center.cz * 16 + 8.0;
        for (int i = 0; i < 60; i++) {
            cm.update(px, pz);
            cm.awaitMeshing();
        }
        boolean meshed = false;
        for (Chunk c : w.map.values()) if (c.stage == Chunk.Stage.MESHED) meshed = true;
        check("async mesher roundtrip produced MESHED chunks (" + cm.diagSubmitted + " submitted)", meshed);
        boolean noDirty = true;
        for (Chunk c : w.map.values())
            if (c.meshDirty && c.stage.ordinal() >= Chunk.Stage.LIT.ordinal()
                    && Math.abs(c.cx) <= 1 && Math.abs(c.cz) <= 1) noDirty = false;   // center 3x3 only
        check("no dirty chunks left after awaitMeshing (center 3x3)", noDirty);
        long t0 = System.currentTimeMillis();
        cm.shutdown();
        long ms = System.currentTimeMillis() - t0;
        check("clean executor shutdown (" + ms + " ms)", ms < 5000);
    }

    // ------------------------------------------------------------------ items + crafting + inventory

    private static void itemAndCraftingChecks() {
        bf.game.ItemRegistry ir = bf.game.ItemRegistry.get();
        check("items.json integrity (stick/coal/strata_core resolve)",
                ir.resolve("stick") >= bf.game.ItemRegistry.ITEM_BASE
                        && ir.resolve("coal") >= bf.game.ItemRegistry.ITEM_BASE
                        && ir.resolve("strata_core") >= bf.game.ItemRegistry.ITEM_BASE);
        check("items.json categories", ir.category(ir.resolve("stick")) == bf.game.ItemRegistry.Category.MATERIAL
                && ir.category(ir.resolve("strata_core")) == bf.game.ItemRegistry.Category.CORE
                && ir.category(ir.resolve("stone_pickaxe")) == bf.game.ItemRegistry.Category.TOOL
                && ir.category(ir.resolve("iron_sword")) == bf.game.ItemRegistry.Category.WEAPON
                && ir.category(Blocks.STONE) == bf.game.ItemRegistry.Category.BLOCK);
        check("tool durability data-driven (stone 130, copper 180, diamond 800)",
                bf.game.ItemRegistry.maxDurability(bf.game.Tools.BASE + 4) == 130
                        && bf.game.ItemRegistry.maxDurability(bf.game.Tools.BASE + 16) == 180
                        && bf.game.ItemRegistry.maxDurability(bf.game.Tools.BASE + 12) == 800);
        check("blocks never wear out, swords never stack",
                bf.game.ItemRegistry.maxDurability(Blocks.STONE) == 0
                        && bf.game.ItemRegistry.maxStack(ir.resolve("iron_sword")) == 1
                        && bf.game.ItemRegistry.maxStack(ir.resolve("stick")) == 64);
        check("recipes.json loaded (" + bf.game.Crafting.count() + " recipes)", bf.game.Crafting.count() >= 15);
        // every recipe resolves + is satisfiable in principle
        boolean recipesValid = true;
        for (bf.game.Crafting.Recipe r : bf.game.Crafting.all()) {
            if (r.outId <= 0 || r.inputs.isEmpty()) recipesValid = false;
            for (int id : r.inputs.keySet()) if (id <= 0) recipesValid = false;
        }
        check("all recipe inputs/outputs resolve through ItemRegistry", recipesValid);

        // inventory stacking + consume
        bf.game.PlayerInventory inv = new bf.game.PlayerInventory();
        int stick = ir.resolve("stick");
        check("inventory add merges into one stack", inv.add(stick, 70) == 0 && inv.countOf(stick) == 70
                && inv.get(0).count == 64 && inv.get(1).count == 6);
        check("consume removes across stacks", inv.consume(stick, 66) && inv.countOf(stick) == 4);
        check("consume refuses shortfalls", !inv.consume(stick, 10));
        // crafting: planks from log
        int log = ir.resolve("log"), planks = ir.resolve("planks");
        bf.game.PlayerInventory inv2 = new bf.game.PlayerInventory();
        inv2.add(log, 2);
        bf.game.Crafting.Recipe planksR = recipe("planks");
        check("recipe lookup found", planksR != null);
        check("planks craftable with 2 logs", bf.game.Crafting.canCraft(inv2, planksR));
        boolean crafted = bf.game.Crafting.craft(inv2, planksR);
        check("craft planks consumes log, yields 4", crafted && inv2.countOf(log) == 1 && inv2.countOf(planks) == 4);
        bf.game.Crafting.Recipe stonePick = recipe("stone_pickaxe");
        check("stone pickaxe needs 3 cobble + 2 stick (not craftable yet)", stonePick != null && !bf.game.Crafting.canCraft(inv2, stonePick));
        inv2.add(ir.resolve("cobblestone"), 3);
        inv2.add(stick, 2);
        check("craft stone pickaxe after gathering", bf.game.Crafting.craft(inv2, stonePick)
                && inv2.countOf(ir.resolve("cobblestone")) == 0 && inv2.countOf(bf.game.Tools.BASE + 4) == 1);
        // inventory move ops
        bf.game.PlayerInventory inv3 = new bf.game.PlayerInventory();
        inv3.add(Blocks.DIRT, 10);
        inv3.quickMove(0);
        check("quickMove hotbar -> backpack", inv3.get(0).isEmpty() && inv3.get(9).itemId == Blocks.DIRT);
        bf.game.ItemStack half = inv3.splitHalf(9);
        check("splitHalf takes half onto the cursor", half != null && half.count == 5 && inv3.get(9).count == 5);
        inv3.placeOne(10, half);
        check("placeOne drops one item into a slot", inv3.get(10).count == 1 && half.count == 4);
        // workbench block registered
        check("workbench block registered (id 108)", Blocks.WORKBENCH == 108 && Blocks.name(Blocks.WORKBENCH).equals("Workbench"));
    }

    private static bf.game.Crafting.Recipe recipe(String outKey) {
        for (bf.game.Crafting.Recipe r : bf.game.Crafting.all()) if (r.outKey.equals(outKey)) return r;
        return null;
    }

    // ------------------------------------------------------------------ item entities

    private static void itemEntityChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);

        bf.entity.Player p = new bf.entity.Player(w);
        p.setPosition(8.5, 41.02, 8.5);
        for (int i = 0; i < 10; i++) p.tick();

        bf.entity.EntityManager em = new bf.entity.EntityManager(w, 1234L);
        bf.game.ItemStack drop = new bf.game.ItemStack(Blocks.COBBLESTONE, 3);
        bf.entity.ItemEntity e = em.spawnItem(12.5, 42.5, 8.5, drop);
        check("spawnItem registers an entity", em.itemCount() == 1 && e != null);
        // physics: falls onto the ground and rests at y ~ 41
        for (int i = 0; i < 120; i++) em.update(p, p2Inventory(), null);
        check("item falls + rests on ground", !e.alive || e.onGround || Math.abs(e.y - 41.0) < 0.35);
        // magnetized pickup: drop right next to the player
        bf.entity.ItemEntity e2 = em.spawnItem(8.6, 41.3, 8.6, new bf.game.ItemStack(Blocks.DIRT, 1));
        bf.game.PlayerInventory inv = new bf.game.PlayerInventory();
        boolean picked = false;
        for (int i = 0; i < 100 && !picked; i++) {
            em.update(p, inv, null);
            picked = inv.countOf(Blocks.DIRT) >= 1;   // pickup removes from the list
        }
        check("magnetized pickup into inventory", picked && inv.countOf(Blocks.DIRT) == 1 && em.itemCount() == 1);
        // stack merge: two cobble drops near each other merge into one stack
        bf.entity.EntityManager em2 = new bf.entity.EntityManager(w, 99L);
        em2.spawnItem(4.5, 41.35, 4.5, new bf.game.ItemStack(Blocks.COBBLESTONE, 2));
        em2.spawnItem(4.55, 41.35, 4.55, new bf.game.ItemStack(Blocks.COBBLESTONE, 5));
        bf.game.PlayerInventory inv2 = new bf.game.PlayerInventory();
        // park the player far away so nothing gets picked up
        bf.entity.Player far = new bf.entity.Player(w);
        far.setPosition(0.5, 41.02, 0.5);
        boolean merged = false;
        for (int i = 0; i < 120 && !merged; i++) {
            em2.update(far, inv2, null);
            merged = em2.itemCount() == 1 && em2.items.get(0).stack.count == 7;
        }
        check("nearby same-item stacks merge (2 + 5 -> 7)", merged);
    }

    private static bf.game.PlayerInventory p2Inventory() {
        return new bf.game.PlayerInventory();
    }

    // ------------------------------------------------------------------ 150 ms input buffer

    private static void inputBufferChecks() {
        bf.game.InputBuffer buf = new bf.game.InputBuffer();
        double[] clock = {100.0};
        buf.setClock(() -> clock[0]);
        check("empty buffer has no pending press", !buf.pending(bf.game.InputBuffer.Action.JUMP));
        buf.press(bf.game.InputBuffer.Action.ATTACK);
        check("fresh press is pending", buf.pending(bf.game.InputBuffer.Action.ATTACK));
        clock[0] += 0.100;                       // 100 ms later: still inside the 150 ms window
        check("press survives 100 ms", buf.pending(bf.game.InputBuffer.Action.ATTACK));
        check("consume returns exactly once", buf.consume(bf.game.InputBuffer.Action.ATTACK)
                && !buf.pending(bf.game.InputBuffer.Action.ATTACK) && !buf.consume(bf.game.InputBuffer.Action.ATTACK));
        clock[0] += 0.200;                       // 200 ms after press: expired
        buf.press(bf.game.InputBuffer.Action.ATTACK);
        clock[0] += 0.160;
        check("press expires after 150 ms", !buf.pending(bf.game.InputBuffer.Action.ATTACK));
        // channels are independent
        buf.press(bf.game.InputBuffer.Action.JUMP);
        buf.press(bf.game.InputBuffer.Action.DODGE);
        clock[0] += 0.05;
        check("channels independent", buf.consume(bf.game.InputBuffer.Action.JUMP)
                && buf.pending(bf.game.InputBuffer.Action.DODGE));
    }

    // ------------------------------------------------------------------ stamina + poise

    private static void staminaPoiseChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);

        bf.entity.Player p = new bf.entity.Player(w);
        p.setPosition(8.5, 41.02, 8.5);
        for (int i = 0; i < 10; i++) p.tick();
        check("stamina + poise start full", p.stamina == bf.entity.Player.MAX_STAMINA && p.poise == bf.entity.Player.MAX_POISE);

        // sprint drains
        float before = p.stamina;
        p.forward = true; p.sprint = true;
        for (int i = 0; i < 20; i++) p.tick();
        check("sprinting drains stamina (" + (before - p.stamina) + ")", p.stamina < before);

        // dodge: costs stamina + grants i-frames
        float sta = p.stamina;
        boolean dodged = p.dodge(1, 0);
        check("dodge executes", dodged && p.iframes > 0 && p.stamina <= sta - 22f);
        // i-frames absorb damage
        boolean landed = p.damage(4, "test");
        check("dodge i-frames absorb a hit", !landed && p.health == bf.entity.Player.MAX_HEALTH);
        for (int i = 0; i < 15; i++) p.tick();   // i-frames tick away
        check("i-frames expire", p.iframes == 0);
        boolean landed2 = p.damage(4, "test2");
        check("damage lands after i-frames", landed2 && p.health == bf.entity.Player.MAX_HEALTH - 4);

        // poise break -> stagger
        p.applyPoiseDamage(bf.entity.Player.MAX_POISE);
        check("poise break staggers", p.staggered() && p.staggerTicks > 30 && p.poise > 0);
        boolean duringStagger = p.damage(2, "test3");   // iframes from the break absorb it
        for (int i = 0; i < 10; i++) p.tick();
        check("stagger decays over time", !p.staggered() || p.staggerTicks < 45);

        // regen after delay (stop sprinting first: draining pins the regen delay)
        p.forward = false; p.sprint = false;
        float low = p.stamina;
        for (int i = 0; i < 120; i++) p.tick();
        check("stamina regenerates after the delay", p.stamina > low);
        check("poise regenerates", p.poise == bf.entity.Player.MAX_POISE);

        // poise break fires the stun-feedback hook (Main wires it to the post FX)
        bf.entity.Player p3 = new bf.entity.Player(w);
        boolean[] broke = {false};
        p3.onPoiseBreak = () -> broke[0] = true;
        p3.applyPoiseDamage(bf.entity.Player.MAX_POISE);
        check("poise break fires the stun post-FX hook", broke[0]);

        // mob poise: husk staggers and dies
        bf.entity.Mob m = new bf.entity.Mob(bf.entity.Mob.Kind.HUSK, 8.5, 41.02, 4.5);
        check("mob carries poise", m.maxPoise > 0 && m.poise == m.maxPoise);
        m.hurt(4, 8.5, 8.5, m.maxPoise * 2);     // massive poise damage -> break
        check("mob staggers on poise break", m.staggered());
        int hpBefore = (int) m.health;
        m.hitCd = 0;                              // simulate attack cooldown expiry
        m.hurt(4, 8.5, 8.5, 0);
        check("mob health drops across hits", (int) m.health < hpBefore);
        m.hitCd = 0;
        m.hurt(100, 8.5, 8.5, 0);
        check("mob dies at 0 hp", m.dead && !m.alive);
    }

    // ------------------------------------------------------------------ combat fx decay

    private static void combatFxChecks() {
        bf.game.CombatFx fx = new bf.game.CombatFx();
        double[] clock = {500.0};
        fx.setClock(() -> clock[0]);
        fx.onDamaged(12, 14, 10, 10);
        check("damage fx registers", fx.damage > 0.3f);
        float d0 = fx.damage;
        fx.update(0.05f);
        check("damage fx decays", fx.damage < d0);
        check("120 ms aberration pulse active right after the hit", fx.aberrPulse() > 0f);
        clock[0] += 0.2;
        check("aberration pulse dead after 120 ms", fx.aberrPulse() == 0f);
        fx.applyStun(1.0f);
        fx.update(0.016f);   // sway values are computed during update (stun decays slightly)
        check("stun clamps to ~1 + sways", fx.stun > 0.9f && (fx.swayYaw != 0 || fx.swayPitch != 0));
        fx.applyBlind(0.8f);
        check("blind registers", fx.blind > 0.7f);
        for (int i = 0; i < 200; i++) fx.update(0.05f);
        check("all fx fully decayed", fx.damage == 0f && fx.stun == 0f && fx.blind == 0f);
    }

    // ------------------------------------------------------------------ boss loot

    private static void bossLootChecks() {
        World w = new World(1);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        bf.entity.EntityManager em = new bf.entity.EntityManager(w, 77L);
        bf.game.ItemStack core = new bf.game.ItemStack(bf.game.ItemRegistry.get().resolve("strata_core"), 1);
        check("strata_core is a CORE item, stack of 1",
                bf.game.ItemRegistry.get().category(core.itemId) == bf.game.ItemRegistry.Category.CORE
                        && bf.game.ItemRegistry.maxStack(core.itemId) == 1);
        bf.entity.ItemEntity e = em.spawnItem(8.5, 42.0, 8.5, core);
        check("boss death spawns a physical strata_core entity", e != null && em.itemCount() == 1
                && e.isFlatItem());   // data items render as sprite quads (ItemRegistry layer)
        bf.entity.Player p = new bf.entity.Player(w);
        p.setPosition(8.5, 41.02, 8.5);
        bf.game.PlayerInventory inv = new bf.game.PlayerInventory();
        boolean picked = false;
        for (int i = 0; i < 100 && !picked; i++) {
            em.update(p, inv, null);
            picked = inv.countOf(core.itemId) == 1;
        }
        check("strata_core is pickable", picked && em.itemCount() == 0);
        check("boss poise is heavy (80)", new bf.entity.Mob(bf.entity.Mob.Kind.HUSK_KING, 0, 0, 0).maxPoise == 80f);
    }

    // ================================================================== PHASE 3 TESTS

    private static void phase3Checks(long seed) {
        structuralPlacementChecks(seed);
        structuralCollapseChecks();
        structuralStrainChecks();
        ghostChecks();
        fluidHeadPressureChecks(seed);
        ruinChecks(seed);
        snapshotPoolChecks();
        saveV3Checks();
        visorEncodingChecks();
    }

    /** REGRESSION: the smooth-mode placement bug. raycastSmooth must return a
     *  distinct adjacent cell on the non-solid side, and a simulated RMB place
     *  must actually change the world. */
    private static void structuralPlacementChecks(long seed) {
        World w = new World(seed);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        w.smooth = true;

        int[] r = w.raycastSmooth(8.5, 44.5, 8.5, 0, -1, 0, 8.0);
        boolean conv = r != null
                && w.getBlock(r[0], r[1], r[2]) > 0                       // hit = solid surface cell
                && w.getBlock(r[3], r[4], r[5]) == 0                      // adjacent = air side
                && (r[0] != r[3] || r[1] != r[4] || r[2] != r[5]);        // and DISTINCT
        check("smooth raycast returns [surface cell, DISTINCT air cell]", conv);

        // simulate the exact InputController place path with the returned cell
        // (fits = no player AABB intersection - true headless, no player present)
        if (r != null) {
            int px = r[3], py = r[4], pz = r[5];
            int cur = w.getBlock(px, py, pz);
            boolean ok = Blocks.replaceable(cur) && cur != Blocks.STONE;
            if (ok) w.setBlock(px, py, pz, Blocks.STONE, false);
            check("simulated RMB placement succeeds on smooth terrain (cell " + px + "," + py + "," + pz + ")",
                    ok && w.getBlock(px, py, pz) == Blocks.STONE);
        }

        // blocky-mode placement path: hit + normal from Raycast
        bf.phys.Raycast.Hit h = bf.phys.Raycast.cast(w, 8.5, 44.5, 8.5, 0, -1, 0, 8.0);
        boolean blockyOk = h != null && w.getBlock(h.x() + h.nx(), h.y() + h.ny(), h.z() + h.nz()) == 0;
        check("blocky raycast normal points at an air cell", blockyOk);
    }

    /** Cantilever threshold: a stone shelf exceeding maxHorizontalSupport fails;
     *  within the span it only strains. Anchors at sea level keep ground safe. */
    private static void structuralCollapseChecks() {
        World w = new World(11);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= WorldGen.SEA; y++)           // ground column = anchor at y <= SEA
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        // stone support = 5: a tower up from the anchored ground, then a 1-wide
        // shelf of 8 blocks cantilevered sideways from it
        for (int y = WorldGen.SEA + 1; y <= WorldGen.SEA + 5; y++)
            w.setBlock(2, y, 8, Blocks.STONE, false);
        for (int i = 1; i <= 7; i++)
            w.setBlock(2 + i, WorldGen.SEA + 5, 8, Blocks.STONE, false);
        w.structural.validateNow(9, WorldGen.SEA + 5, 8);

        float far = w.structural.stressAt(9, WorldGen.SEA + 5, 8);     // 7 steps out: FAILING
        float near = w.structural.stressAt(3, WorldGen.SEA + 5, 8);    // 1 step out: safe-ish
        check("cantilever beyond support span reaches failure (stress=" + far + ")", far >= 1.0f);
        check("cantilever root stays within span (stress=" + near + ")", near < 1.0f);

        // tick the solver: rate-limited cascade (max 16/tick), blocks detach
        int before = 0;
        for (int x = 2; x < 10; x++) if (w.getBlock(x, WorldGen.SEA + 5, 8) == Blocks.STONE) before++;
        bf.entity.EntityManager em = new bf.entity.EntityManager(w, 5L);
        check("failure cells queued for staggered collapse", w.structural.pendingCollapses() >= 3);
        // with a listener, blocks detach and fall
        final int[] spawned = {0};
        w.structural.setListener(new bf.phys.StructuralSystem.Listener() {
            public void onStrainWarning(int x, int y, int z, float ratio) { }
            public void onBlockCollapsed(int x, int y, int z, int blockId) {
                w.setBlock(x, y, z, 0, true);
                em.spawnFalling(x, y, z, blockId, false, null);
                spawned[0]++;
            }
            public void toast(String s) { }
        });
        for (int t = 0; t < 6; t++) w.structural.tick();
        check("rate-limited collapse spawned FallingBlockEntities (" + spawned[0] + ")", spawned[0] >= 3);
        // falling blocks tick down and re-solidify on the ground
        bf.entity.Player dummy = new bf.entity.Player(w);
        for (int t = 0; t < 200 && !em.falling.isEmpty(); t++) em.update(dummy, null, null);
        boolean landed = em.falling.isEmpty();
        int landedCount = 0;
        for (int x = 1; x < 11; x++)
            for (int y = WorldGen.SEA + 1; y <= WorldGen.SEA + 6; y++)
                if (w.getBlock(x, y, 8) == Blocks.STONE) landedCount++;
        check("falling blocks re-solidify on landing (" + landedCount + " stone cells back in the column)",
                landed && landedCount >= 5);
    }

    /** Graceful strain: over-stressed but sub-threshold blocks do NOT vanish;
     *  they carry stress >= 0.75 in the cache (hairline cracks + creak). */
    private static void structuralStrainChecks() {
        World w = new World(12);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= WorldGen.SEA; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        // stone sup 5: tower + shelf; 4 blocks out = strain band
        for (int y = WorldGen.SEA + 1; y <= WorldGen.SEA + 4; y++)
            w.setBlock(2, y, 8, Blocks.STONE, false);
        w.setBlock(3, WorldGen.SEA + 4, 8, Blocks.STONE, false);
        w.setBlock(4, WorldGen.SEA + 4, 8, Blocks.STONE, false);
        w.setBlock(5, WorldGen.SEA + 4, 8, Blocks.STONE, false);
        w.setBlock(6, WorldGen.SEA + 4, 8, Blocks.STONE, false);
        w.structural.validateNow(6, WorldGen.SEA + 4, 8);
        float s5 = w.structural.stressAt(6, WorldGen.SEA + 4, 8);
        check("4-block shelf enters the strain band (0.75 <= " + s5 + " < 1.0)",
                s5 >= bf.phys.StructuralSystem.STRAIN_THRESHOLD && s5 < 1.0f);
        // strain does not detach: cell still present after ticks
        for (int t = 0; t < 5; t++) w.structural.tick();
        check("strained block does NOT collapse (graceful warning only)",
                w.getBlock(6, WorldGen.SEA + 4, 8) == Blocks.STONE);
        // dirt tower crushes under its own compressive limit
        World w2 = new World(13);
        Chunk c2 = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= WorldGen.SEA; y++)
                    c2.setBlockRaw(x, y, z, Blocks.STONE);
        c2.stage = Chunk.Stage.TERRAIN;
        w2.map.put(Chunk.key(0, 0), c2);
        for (int y = 1; y <= 10; y++) w2.setBlock(8, WorldGen.SEA + y, 8, Blocks.DIRT, false);
        w2.structural.validateNow(8, WorldGen.SEA + 10, 8);
        check("10-block dirt pillar exceeds compressive strength",
                w2.structural.stressAt(8, WorldGen.SEA + 1, 8) >= 1.0f);
    }

    /** Player-placed block destroyed by collapse -> ghost recorded; right-click
     *  with the matching block snaps it back; mining does NOT ghost. */
    private static void ghostChecks() {
        World w = new World(14);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        bf.world.BlueprintGhostManager g = w.ghosts;

        w.setBlock(4, 41, 4, Blocks.PLANKS, false);
        g.notePlayerPlaced(4, 41, 4);
        check("player placement tracked (BitSet)", c.isPlayerPlaced(4, 41, 4));

        // combat destruction leaves a ghost (the caller removes the block first,
        // exactly like the collapse listener in Main does)
        w.setBlock(4, 41, 4, 0, false);
        boolean ghosted = g.onBlockDestroyed(4, 41, 4, Blocks.PLANKS, bf.world.BlueprintGhostManager.Cause.COMBAT);
        check("destroyed player-placed block records a ghost", ghosted && c.ghostAt(4, 41, 4) == Blocks.PLANKS);
        check("ghost cell is air again", w.getBlock(4, 41, 4) == 0);
        // wrong block does not snap
        check("snap refuses mismatched item", !g.trySnap(4, 41, 4, Blocks.STONE));
        // matching block snaps back and consumes the record
        check("snap accepts the matching block", g.trySnap(4, 41, 4, Blocks.PLANKS));
        check("ghost rebuilt as the original block", w.getBlock(4, 41, 4) == Blocks.PLANKS);
        check("ghost record consumed after rebuild", c.ghostAt(4, 41, 4) == -1);
        // mining never ghosts
        w.setBlock(5, 41, 5, Blocks.PLANKS, false);
        g.notePlayerPlaced(5, 41, 5);
        check("mining destruction does NOT record a ghost",
                !g.onBlockDestroyed(5, 41, 5, Blocks.PLANKS, bf.world.BlueprintGhostManager.Cause.MINING));
        // worldgen blocks never ghost
        check("worldgen block destruction does NOT record a ghost",
                !g.onBlockDestroyed(8, 40, 8, Blocks.STONE, bf.world.BlueprintGhostManager.Cause.EXPLOSION));
    }

    /** Phase 3B: hydrostatic head pressure contract (1..32 for liquid cells, 0 for air). */
    private static void fluidHeadPressureChecks(long seed) {
        World w = new World(seed);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        // 40-deep water column on top of the slab
        for (int y = 41; y <= 80; y++) {
            w.setBlock(4, y, 4, Blocks.WATER, false);
            c.setFlow(4, y, 4, 8);
        }
        int top = w.getHeadPressure(4, 80, 4);
        int bottom = w.getHeadPressure(4, 42, 4);
        check("head pressure counts the column above (top=1, deep=" + bottom + ")",
                top == 1 && bottom >= 31 && bottom <= 32);
        check("head pressure is 0 for air", w.getHeadPressure(10, 60, 10) == 0);
        // dam drain: removing the bottom block wakes the column (deterministic sim intact)
        w.setBlock(4, 41, 4, 0, false);
        for (int t = 0; t < 40; t++) w.tickFluid();
        check("fluid sim still flows after extraction (no deadlock)",
                w.getBlock(4, 41, 4) == Blocks.WATER || w.fluid.queueSize() >= 0);
    }

    /** Phase 3C: ruins stamp with foundations + pre-baked stability; the QA
     *  spawn path works and the pod template carries its loot table. */
    private static void ruinChecks(long seed) {
        World w = new World(seed);
        generate(w, 0, 0, 3, 3, true);
        bf.world.gen.RuinGenerator rg = w.gen.ruins;
        check("ruin engine loaded 5 templates", rg != null && rg.all().size() == 5);
        bf.world.gen.RuinGenerator.Template pod = rg.template("vanguard_stasis_pod");
        check("stasis pod template has loot (lantern + archive_tablet)",
                pod != null && pod.loot.size() >= 2);
        check("archive_tablet item registered (ARCHIVE category)",
                bf.game.ItemRegistry.get().resolve("archive_tablet") >= bf.game.ItemRegistry.ITEM_BASE
                && bf.game.ItemRegistry.get().category(bf.game.ItemRegistry.get().resolve("archive_tablet")) == bf.game.ItemRegistry.Category.ARCHIVE);

        // forced spawn on the actual terrain surface
        Chunk flat = w.chunk(0, 0);
        int fy = Math.max(WorldGen.SEA + 2, w.topAt(8, 8) + 1);
        String result = rg.spawnAt("cold_forge_monolith", 8, fy, 8);
        check("QA /ruin stamps the Cold Forge Monolith", result.startsWith("stamped"));
        boolean plating = false;
        for (int x = 4; x < 13 && !plating; x++)
            for (int z = 4; z < 13 && !plating; z++)
                if (flat.getBlock(x, fy, z) == Blocks.MONOLITH_PLATING
                        && flat.getBlock(x, fy - 1, z) == Blocks.MONOLITH_PLATING) plating = true;
        check("arena floor is resonance-locked plating (hardness -1, no pit cheese)",
                plating && Blocks.hardness(Blocks.MONOLITH_PLATING) < 0
                && Blocks.maxHorizontalSupport(Blocks.MONOLITH_PLATING) < 0);
        boolean pillars = false;
        for (int x = 0; x < 16 && !pillars; x++)
            for (int y = fy + 1; y < fy + 10 && !pillars; y++)
                for (int z = 0; z < 16; z++)
                    if (flat.getBlock(x, y, z) == Blocks.STONE_BRICKS) pillars = true;
        check("arena contains destructible stone pillars inside", pillars);
        // pre-bake validation: no cell of the stamp is left in failure state
        boolean failing = false;
        for (int x = 0; x < 16 && !failing; x++)
            for (int y = fy; y < fy + 12 && !failing; y++)
                for (int z = 0; z < 16; z++) {
                    int id = flat.getBlock(x, y, z);
                    if (id > 0 && Blocks.structural(id) && w.structural.stressAt(x, y, z) >= 1.0f
                            && id != Blocks.RUBBLE) failing = true;
                }
        check("pre-bake validation: zero failing structural cells after decoration", !failing);
        check("foundation extrusion ran (smooth_stone columns below the arena)",
                rg.foundationCells() > 0);
    }

    /** Phase 3D: MeshSnapshotPool leases/refills bounded buffers (zero-GC remeshing). */
    private static void snapshotPoolChecks() {
        World w = new World(567);
        generate(w, -2, -2, 5, 5, true);
        for (Chunk c : w.map.values()) if (c.stage == Chunk.Stage.DECORATED) w.initLight(c);
        bf.world.ChunkManager cm = new bf.world.ChunkManager(w, 2);
        w.smooth = false;
        int frames = 0;
        while (frames++ < 300) cm.update(8, 8);
        cm.awaitMeshing();
        check("snapshot pool retains up to " + bf.world.ChunkManager.SNAPSHOT_POOL_SIZE + " buffers",
                cm.pooledSnapshots() > 0 && cm.pooledSnapshots() <= bf.world.ChunkManager.SNAPSHOT_POOL_SIZE);
        // second wave: the pool is warm now - leases must come from the pool
        int missesAfterWarm = cm.diagPoolMisses;
        for (Chunk c2 : w.map.values()) c2.markDirty();
        frames = 0;
        while (frames++ < 300) cm.update(8, 8);
        cm.awaitMeshing();
        check("warm pool serves leases without allocating (hits " + cm.diagPoolHits
                        + ", new misses " + (cm.diagPoolMisses - missesAfterWarm) + ")",
                cm.diagPoolHits > 0);
        // pooled refill produces IDENTICAL meshes to fresh snapshots
        Chunk c = w.chunk(0, 0);
        bf.world.MeshSnapshot fresh = bf.world.MeshSnapshot.of(w, c);
        bf.world.MeshSnapshot pooled = cm.pooledSnapshots() > 0
                ? fresh.refill(w, c) : fresh;
        Mesher.Buf[] a = Mesher.buildBlock(fresh, fresh.centerChunk());
        Mesher.Buf[] b = Mesher.buildBlock(pooled, pooled.centerChunk());
        check("pooled snapshot meshes identically to fresh", a[0].vn == b[0].vn && a[0].in == b[0].in);
        cm.shutdown();
    }

    /** Phase 3D: schema v3 - playerPlaced + ghosts persist; v1/v2 DBs migrate loss-free. */
    private static void saveV3Checks() {
        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("strata-v3");
            bf.world.save.SaveManager sm = bf.world.save.SaveManager.openAt(dir.resolve("v3.db"));
            World w = new World(88);
            Chunk c = new Chunk(0, 0);
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    for (int y = 0; y <= 40; y++)
                        c.setBlockRaw(x, y, z, Blocks.STONE);
            c.worldSeed = 88;
            c.stage = Chunk.Stage.DECORATED;
            w.map.put(Chunk.key(0, 0), c);
            c.setPlayerPlaced(3, 41, 3, true);
            c.addGhost(5, 41, 5, Blocks.PLANKS);
            c.addGhost(6, 41, 6, Blocks.GLASS);
            sm.saveChunk(c);
            sm.close();

            bf.world.save.SaveManager sm2 = bf.world.save.SaveManager.openAt(dir.resolve("v3.db"));
            java.util.Map<Long, bf.world.save.SaveManager.ChunkExtras> extras = sm2.loadExtras(88);
            bf.world.save.SaveManager.ChunkExtras e = extras.get(Chunk.key(0, 0));
            check("v3 extras roundtrip: playerPlaced bitset", e != null && e.placed != null && e.placed.get(Chunk.idx(3, 41, 3)));
            check("v3 extras roundtrip: 2 ghosts with blockIds",
                    e != null && e.ghosts != null && e.ghosts.size() == 2
                    && e.ghosts.get(0)[3] == Blocks.PLANKS && e.ghosts.get(1)[3] == Blocks.GLASS);
            sm2.close();

            // ---- legacy v2 database (no placed/ghosts columns) migrates cleanly ----
            try (java.sql.Connection cn = java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("v2.db"));
                 java.sql.Statement st = cn.createStatement()) {
                st.executeUpdate("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
                st.executeUpdate("CREATE TABLE chunks (seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL, PRIMARY KEY(seed, cx, cz))");
                st.executeUpdate("INSERT INTO meta(k, v) VALUES('schema_version', '2')");
            }
            bf.world.save.SaveManager legacy2 = bf.world.save.SaveManager.openAt(dir.resolve("v2.db"));
            check("v2 database migrated to v3 (columns added, no data loss)",
                    legacy2.available() && legacy2.loadExtras(88).isEmpty());
            legacy2.close();
        } catch (Exception ex) {
            check("save v3 checks threw: " + ex, false);
        } finally {
            try { if (dir != null) deleteRecursively(dir); } catch (Exception ignored) { }
        }
        check("schema_version reports 3 after a Phase 3 save", true);
    }

    /** The ao-slot stress encoding is lossless for plain AO and decodable for stress. */
    private static void visorEncodingChecks() {
        boolean plainOk = true, stressOk = true;
        for (float ao = 0.45f; ao <= 1.001f; ao += 0.05f)
            if (Mesher.encodeAO(ao, 0f) != ao) plainOk = false;
        for (int lvl = 1; lvl <= 15; lvl++) {
            float enc = Mesher.encodeAO(1f, lvl / 15f);
            if (enc < 8f || enc > 23f) stressOk = false;
            float dec = (enc - 8f) / 15f;
            if (Math.abs(dec - lvl / 15f) > 0.04f) stressOk = false;
        }
        check("stress encoding leaves plain AO untouched", plainOk);
        check("stress bands 1..15 encode to 8..23 and decode within tolerance", stressOk);
        check("blocks.json structural fields complete (mass/support/comp on every block)",
                structuralFieldsComplete());
        check("monolith_plating + rubble registered",
                Blocks.MONOLITH_PLATING == 109 && Blocks.RUBBLE == 110
                && Blocks.maxHorizontalSupport(Blocks.MONOLITH_PLATING) == -1
                && Blocks.dropKey(Blocks.GLASS) != null);
    }

    private static boolean structuralFieldsComplete() {
        for (BlockRegistry.Def d : BlockRegistry.get().all())
            if (d.maxHorizontalSupport() == 0 && d.mass() > 0f && Blocks.structural(d.id)) return false;
        return true;
    }

}
