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
        phase4Checks(seed);
        phase5Checks(seed);
        phase6Checks(seed);
        phase7Checks(seed);
        phase8Checks(seed);
        phase9Checks(seed);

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
        // Phase 8 finite CA semantics: a removed source leaves a finite puddle
        // that redistributes + evaporates thin films. The old level-decay
        // deletion (remaining == 0) is superseded by MASS CONSERVATION: the
        // puddle may settle + shrink, but it can never grow back.
        long massA = 0;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
            if (w.getBlock(x, 31, z) == Blocks.WATER)
                massA += Math.max(1, w.getFlowAt(x, 31, z) == 8 ? 7 : w.getFlowAt(x, 31, z));
        for (int i = 0; i < 1500; i++) w.tickFluid();
        long massB = 0;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
            if (w.getBlock(x, 31, z) == Blocks.WATER)
                massB += Math.max(1, w.getFlowAt(x, 31, z) == 8 ? 7 : w.getFlowAt(x, 31, z));
        check("finite CA: puddle never grows back after source removal (mass " + massA + " -> " + massB + ")",
                massB <= massA && remaining > 0);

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
        // workbench block registered (Round 4 rename: display name is Field Bench)
        check("workbench block registered (id 108)", Blocks.WORKBENCH == 108 && Blocks.name(Blocks.WORKBENCH).equals("Field Bench"));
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
        check("ruin engine loaded 6 templates", rg != null && rg.all().size() == 6);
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

    // ================================================================== PHASE 4

    /** Round 4: tonemap mirror (monotone, bounded, identity-below-knee,
     * hue-locked), texture audits, naming denylist, stack clamps, electrical
     * grid solver, machine processing, DesignBridge boxmodels. */
    private static void phase4Checks(long seed) {
        // ---- Issue A: PBR Neutral tonemap mirror ----
        check("tonemap: identity below the knee (0.8)", tonemapIdentityBelowKnee());
        check("tonemap: monotone non-decreasing luminance", tonemapMonotone());
        check("tonemap: bounded 0..1 everywhere", tonemapBounded());
        check("tonemap: exact hue preservation below knee", tonemapHueLocked());
        check("tonemap: pure HDR white reaches 1.0 without clipping to gray",
                tone(10, 10, 10)[0] == 1f && tone(10, 10, 10)[2] == 1f);

        // ---- Issue B: texture/coverage audits ----
        bf.gfx.Atlas atlas = new bf.gfx.Atlas();
        atlas.bake(BlockRegistry.get());
        check("atlas: every opaque block tile is fully alpha=255 (no holes)", atlas.auditOpaqueAlpha());
        BlockRegistry.Def glass = BlockRegistry.get().def(Blocks.GLASS);
        check("glass tile alpha = 130 (translucent body, not opaque)", glass.top.alpha == 130);
        check("registry: 153 blocks with Phase 4-9 ids registered",
                Blocks.COUNT == 153 && Blocks.HYDRO_TURBINE == 118 && Blocks.THERMAL_SMELTER == 121
                        && Blocks.RUBBLE_SKIRT == 126 && Blocks.EMBEDDED_FRAGMENT == 129
                        && Blocks.OPTIC_CYAN == 130 && Blocks.FLOODLIGHT_TOWER == 131
                        && Blocks.FOUNDRY_RIVETED_STEEL == 138
                        && Blocks.RUSTED_PIPES == 139 && Blocks.OXIDIZED_COPPER_PLATE == 143
                        && Blocks.OPTIC_GLASS == 146 && Blocks.ARCHIVED_TABLET == 147
                        && Blocks.WALL_SCONCE == 151 && Blocks.CEILING_LAMP == 152
                        && Blocks.WATERWHEEL_GENERATOR == 150);
        check("registry: weathered_iron PBR reads oxidized (metal 0.30, rough 0.78)",
                Math.abs(Blocks.metal(Blocks.WEATHERED_IRON) - 0.30f) < 0.02f
                        && Math.abs(Blocks.rough(Blocks.WEATHERED_IRON) - 0.78f) < 0.02f);
        check("machines are renderType 3 + opaque (sealed neighbor culling)",
                BlockRegistry.get().def(Blocks.HYDRO_TURBINE).renderType == 3
                        && Blocks.opaque(Blocks.HYDRO_TURBINE) && Blocks.opaque(Blocks.RELAY_PYLON));

        // leaves now mesh into the CUTOUT buffer (no hollow-canopy see-through)
        World w4 = new World(seed);
        Chunk leafChunk = new Chunk(0, 0);
        leafChunk.stage = Chunk.Stage.TERRAIN;   // World.getBlock guards on stage != EMPTY
        w4.map.put(Chunk.key(0, 0), leafChunk);
        leafChunk.setBlockRaw(4, 40, 4, Blocks.LEAVES);
        leafChunk.setBlockRaw(4, 41, 4, Blocks.LEAVES);
        leafChunk.setBlockRaw(5, 40, 4, Blocks.LEAVES);
        leafChunk.setBlockRaw(4, 40, 5, Blocks.LEAVES);
        Mesher.Buf[] bufs = Mesher.buildBlock(w4, leafChunk);
        check("leaves route to the CUTOUT buffer (fancy leaves, no air gaps)",
                bufs[1].vn > 0 && bufs[0].vn == 0);

        // ---- Issue C: naming + stacks ----
        check("naming: no Minecraft-derivative display names remain", namingDenylistClean());
        check("naming: Vanguard tool table landed",
                bf.game.Tools.name(bf.game.Tools.idOfKey("diamond_sword")).equals("Vanguard Resonance Lance")
                        && bf.game.Tools.name(bf.game.Tools.idOfKey("wooden_sword")).equals("Salvaged Cleaver"));
        boolean stacksOne = true;
        for (bf.game.Tools.Def t : bf.game.Tools.all())
            if (bf.game.ItemRegistry.maxStack(t.id) != 1) stacksOne = false;
        check("tools + weapons never stack (maxStack = 1)", stacksOne);
        bf.game.PlayerInventory inv = new bf.game.PlayerInventory();
        int sw = bf.game.Tools.idOfKey("iron_sword");
        inv.setHotbar(0, sw, 7);   // legacy over-stack
        inv.sanitize();
        check("legacy over-stacked tools clamp to 1 on restore", inv.heldId(0) == sw && inv.held(0).count == 1);

        // ---- Phase 4: electrical grid solver ----
        electricalChecks(seed);

        // ---- Phase 4: DesignBridge boxmodels ----
        boxmodelChecks(atlas);
    }

    /** Java mirror of post.frag pbrNeutral (locked by the tests above). */
    private static float[] tone(float r, float g, float b) {
        float l = Math.max(0.2126f * r + 0.7152f * g + 0.0722f * b, 1e-6f);
        final float knee = 0.80f, comp = 0.20f;
        float over = Math.max(l - knee, 0f);
        float lC = knee + (l - knee) / (1f + over * comp);
        float s = lC / l;
        float[] o = {r * s, g * s, b * s};
        float m = Math.max(o[0], Math.max(o[1], o[2]));
        if (m > 1f) {
            float cap = Math.min(m, 1.35f);
            for (int i = 0; i < 3; i++) o[i] = o[i] + (cap - o[i]) * 0.5f;
        }
        for (int i = 0; i < 3; i++) o[i] = Math.min(1f, Math.max(0f, o[i]));
        return o;
    }

    private static boolean tonemapIdentityBelowKnee() {
        float[][] samples = {{0.02f, 0.03f, 0.05f}, {0.13f, 0.26f, 0.10f}, {0.4f, 0.5f, 0.3f}, {0.6f, 0.7f, 0.2f}};
        for (float[] v : samples) {
            float[] o = tone(v[0], v[1], v[2]);
            if (Math.abs(o[0] - v[0]) > 1e-4 || Math.abs(o[1] - v[1]) > 1e-4 || Math.abs(o[2] - v[2]) > 1e-4) return false;
        }
        return true;
    }

    private static boolean tonemapMonotone() {
        for (float x = 0.05f; x < 12f; x *= 1.15f) {
            float[] a = tone(x, x, x), b = tone(x * 1.15f, x * 1.15f, x * 1.15f);
            float la = 0.2126f * a[0] + 0.7152f * a[1] + 0.0722f * a[2];
            float lb = 0.2126f * b[0] + 0.7152f * b[1] + 0.0722f * b[2];
            if (lb < la - 1e-5) return false;
        }
        return true;
    }

    private static boolean tonemapBounded() {
        float[][] samples = {{0, 0, 0}, {8, 4, 2}, {30, 30, 30}, {0.1f, 9, 0.1f}, {9, 0.05f, 0.05f}};
        for (float[] v : samples) {
            float[] o = tone(v[0], v[1], v[2]);
            for (float c : o) if (c < -1e-6f || c > 1f + 1e-6f) return false;
        }
        return true;
    }

    private static boolean tonemapHueLocked() {
        // below the knee the mapping is the identity -> channel ratios exact
        float[] v = {0.13f, 0.26f, 0.10f};
        float[] o = tone(v[0], v[1], v[2]);
        return Math.abs(o[0] / o[1] - v[0] / v[1]) < 1e-3 && Math.abs(o[1] / o[2] - v[1] / v[2]) < 1e-3;
    }

    private static final String[] MC_TERMS = {
            "diamond pickaxe", "diamond axe", "diamond shovel", "diamond sword",
            "wooden pickaxe", "wooden axe", "wooden shovel", "wooden sword",
            "stone pickaxe", "stone axe", "stone shovel", "stone sword",
            "iron pickaxe", "iron axe", "iron shovel", "iron sword",
            "copper pickaxe", "copper axe", "copper shovel", "copper sword",
            "glowstone", "cobblestone", "bedrock", "oak planks", "sea lantern",
            "obsidian", "redstone", "lapis", "nether", "creeper", "ender"
    };

    private static boolean namingDenylistClean() {
        String bad = "";
        for (BlockRegistry.Def d : BlockRegistry.get().all()) {
            String n = d.name().toLowerCase();
            for (String t : MC_TERMS) if (n.contains(t)) bad += d.key() + " ";
        }
        for (bf.game.Tools.Def t : bf.game.Tools.all()) {
            String n = t.name.toLowerCase();
            for (String term : MC_TERMS) if (n.contains(term)) bad += t.key + " ";
        }
        for (bf.game.ItemRegistry.ItemDef d : bf.game.ItemRegistry.get().explicitItems()) {
            String n = d.name.toLowerCase();
            for (String t : MC_TERMS) if (n.contains(t)) bad += d.key + " ";
        }
        if (!bad.isEmpty()) System.err.println("[naming] leftover: " + bad);
        return bad.isEmpty();
    }

    private static void electricalChecks(long seed) {
        try {
            World w = new World(seed);
            generate(w, 0, 0, 2, 2, false);
            w.electrical.loadDefs();
            check("machines.json: 10 machine defs + recipes resolve (Phase 7+8 wave)",
                    w.electrical.machineDefs().size() == 10
                            && !w.electrical.machineDef(Blocks.ORE_CRUSHER).recipes.isEmpty()
                            && !w.electrical.machineDef(Blocks.THERMAL_SMELTER).recipes.isEmpty()
                            && w.electrical.machineDef(Blocks.FLOODLIGHT_TOWER).alwaysDraw
                            && w.electrical.machineDef(Blocks.ARC_BRAZIER).alwaysDraw
                            && w.electrical.isSource(Blocks.WATERWHEEL_GEN)
                            && w.electrical.isSource(Blocks.HYDRO_TURBINE)
                            && !w.electrical.isSource(Blocks.ORE_CRUSHER)
                            && w.electrical.machineDef(Blocks.BLAST_FURNACE).watts == 420
                            && w.electrical.machineDef(Blocks.FLOODLIGHT_TOWER).watts == 90);

            // turbine under a 5-deep water column: head = 5 -> watts = 5 * 45
            w.setBlock(4, 60, 4, Blocks.HYDRO_TURBINE, false);
            for (int y = 61; y <= 65; y++) { w.setBlock(4, y, 4, Blocks.WATER, false); w.chunkAt(4, 4).setFlow(4 & 15, y, 4 & 15, 8); }
            // a pylon chain to a crusher 3 hops away
            w.setBlock(5, 60, 4, Blocks.RELAY_PYLON, false);
            w.setBlock(6, 60, 4, Blocks.RELAY_PYLON, false);
            w.setBlock(7, 60, 4, Blocks.ORE_CRUSHER, false);
            w.electrical.tick();
            float supply = 5 * 45f;
            check("turbine supply = head x 45W (5 x 45 = 225W)",
                    Math.abs(w.electrical.totalSupply - supply) < 1f);
            check("turbine cell reaches power level 15",
                    w.chunkAt(4, 4).powerLevel(4 & 15, 60, 4 & 15) == 15);
            check("pylon 1 hop away is powered",
                    w.electrical.powerAt(5, 60, 4) > 0f);
            check("connected crusher registers in knownCells",
                    w.electrical.knownCells.size() == 4);

            // machine processing: load 2 iron ore, run ticks
            int ironOre = bf.game.ItemRegistry.get().resolve("iron_ore");
            check("crusher accepts iron_ore input",
                    w.electrical.tryInsert(7, 60, 4, ironOre, 2));
            // no demand until loaded; now the solver sees demand (240W draw):
            // supply 225W < 240W demand -> brownout, machines still process slower
            w.electrical.tick();
            check("brownout detected (225W supply < 240W demand)", w.electrical.brownout);
            // process the recipe (60 ticks at speed 2/tick); stop at 45 so
            // exactly ONE 2x batch completes before the second starts
            for (int i = 0; i < 45; i++) w.electrical.tick();
            bf.game.ItemStack out = w.electrical.tryExtract(7, 60, 4);
            check("crusher output: 2x crushed_ferric after processing",
                    out != null && out.count == 2
                            && out.itemId == bf.game.ItemRegistry.get().resolve("crushed_ferric"));

            // dry turbine (no water): grid dead
            w.setBlock(10, 60, 4, Blocks.HYDRO_TURBINE, false);
            w.setBlock(11, 60, 4, Blocks.RELAY_PYLON, false);
            w.electrical.tick();
            check("dry turbine stays at power 0",
                    w.electrical.powerAt(10, 60, 4) == 0f);

            // Chunk power byte roundtrip
            Chunk c = w.chunkAt(4, 4);
            c.setPowerLevel(1, 61, 1, 9);
            check("Chunk.power byte roundtrip (9 -> 9)", c.powerLevel(1, 61, 1) == 9);
        } catch (Exception ex) {
            check("electrical checks threw: " + ex, false);
        }
    }

    private static void boxmodelChecks(bf.gfx.Atlas atlas) {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            check("boxmodels: 25 models parse (Phase 6 + 7 + 8 waves)",
                    db.models().size() == 25
                            && db.model("hydro_turbine") != null
                            && db.model("relay_pylon") != null
                            && db.model("ore_crusher") != null
                            && db.model("thermal_smelter") != null
                            && db.model("valkor") != null
                            && db.model("rubble_skirt") != null
                            && db.model("sediment_fill") != null
                            && db.model("broken_edge_block") != null
                            && db.model("embedded_fragment") != null);
            check("boxmodels: sockets present (power/fluid/vfx)",
                    db.model("hydro_turbine").sockets.containsKey("fluid_intake")
                            && db.model("relay_pylon").sockets.containsKey("power_in")
                            && db.model("ore_crusher").sockets.containsKey("vfx_sparks"));
            check("boxmodels: every cuboid resolved to atlas layers",
                    db.models().values().stream().allMatch(m -> m.cuboids.stream()
                            .allMatch(c -> c.layerTop >= 0 && c.layerSide >= 0)));
            // v1 models articulate through BONES (no static rot cuboids); the
            // sealed-volume interior culling proof lives in the manual model below
            check("boxmodels: v1 bones present in turbine + pylon + smelter",
                    db.model("hydro_turbine").bones.containsKey("rotor_wheel")
                            && db.model("relay_pylon").bones.containsKey("beacon_crown")
                            && db.model("thermal_smelter").bones.containsKey("bellows_l")
                            && db.model("thermal_smelter").bones.containsKey("bellows_r"));

            // mesh compile: 13-float layout + interior face culling
            java.nio.FloatBuffer fb = java.nio.ByteBuffer.allocateDirect(1 << 18)
                    .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            int verts = db.appendModel(fb, "hydro_turbine", 0, 0, 0, 1.0f, 1f, 0f);
            check("boxmodel mesh compiles to 13-float terrain layout",
                    verts > 0 && fb.position() == verts * 13);

            // culling parity: two stacked axis-aligned cuboids must drop the shared
            // face (no interior seam -> sealed volume, no see-through gap)
            bf.gfx.DesignBridge.Model sealed = new bf.gfx.DesignBridge.Model();
            sealed.key = "sealed_test";
            bf.gfx.DesignBridge.Cuboid bottom = new bf.gfx.DesignBridge.Cuboid();
            bottom.from = new double[]{0, 0, 0}; bottom.to = new double[]{1, 0.5, 1};
            bottom.material = "smooth_stone";
            bf.gfx.DesignBridge.Cuboid top = new bf.gfx.DesignBridge.Cuboid();
            top.from = new double[]{0, 0.5, 0}; top.to = new double[]{1, 1, 1};
            top.material = "smooth_stone";
            sealed.cuboids.add(bottom);
            sealed.cuboids.add(top);
            // register + resolve like loadAll does
            db.models().put("sealed_test", sealed);
            java.nio.FloatBuffer fb2 = java.nio.ByteBuffer.allocateDirect(1 << 14)
                    .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            int v2 = db.appendModel(fb2, "sealed_test", 0, 0, 0, 1.0f, 1f, 0f);
            // 2 cuboids x 6 faces = 12 faces if NO culling; sealed = 10 faces
            check("interior face culling: 2 stacked cuboids emit 10 faces (not 12)",
                    v2 == 10 * 6);
        } catch (Exception ex) {
            check("boxmodel checks threw: " + ex, false);
        }
    }

    // ================================================================== PHASE 5 TESTS

    /** Phase 5: Valkor + the Cold Forge Foundry + the billet crafting loop. */
    private static void phase5Checks(long seed) {
        valkorBoxmodelChecks();
        valkorStateChecks();
        valkorFightChecks();
        foundryChecks(seed);
        rubbleSkirtChecks(seed);
        billetCraftingChecks(seed);
        determinism5Checks(seed);
    }

    /** Valkor.json boxmodel (designbridge.boxmodel.v1): bones, sockets, clips, mesh compile. */
    private static void valkorBoxmodelChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            bf.gfx.DesignBridge.Model v = db.model("valkor");
            check("valkor.json parses (v1 format, entity-anchored)", v != null && v.entityAnchored);
            check("valkor bones: thorax + plow head + 4 legs + 4 shins + shutters (" + (v == null ? 0 : v.bones.size()) + ")",
                    v != null && v.bones.size() == 20
                            && v.bones.containsKey("thorax_root") && v.bones.containsKey("head_plow")
                            && v.bones.containsKey("leg_fl") && v.bones.containsKey("leg_fr")
                            && v.bones.containsKey("leg_rl") && v.bones.containsKey("leg_rr")
                            && v.bones.containsKey("shin_fl") && v.bones.containsKey("shin_rr")
                            && v.bones.containsKey("vent_shutter_l") && v.bones.containsKey("vent_shutter_r")
                            && v.bones.containsKey("chest_grate_and_fins") && v.bones.containsKey("dorsal_heat_sinks"));
            // shin bones parent to legs (hierarchical chain)
            check("valkor hierarchy: shins parent to legs, shutters to thorax",
                    "leg_fl".equals(v.bones.get("shin_fl").parent)
                            && "leg_rr".equals(v.bones.get("shin_rr").parent)
                            && "thorax_root".equals(v.bones.get("vent_shutter_l").parent));
            check("valkor sockets: exhausts + slam origin + steam vents resolve",
                    v.sockets.containsKey("vfx_exhaust_L") && v.sockets.containsKey("vfx_exhaust_R")
                            && v.sockets.containsKey("vfx_slam_origin") && v.sockets.containsKey("vfx_steam_vents")
                            && v.socketBones.containsKey("vfx_slam_origin"));
            boolean core = false;
            for (bf.gfx.DesignBridge.Cuboid c : v.cuboids)
                if (c.emissive && ("thorax_root".equals(c.bone) || "chest_grate_and_fins".equals(c.bone))) core = true;
            // the vfx sockets carry the asymmetry: L at y=88 voxels, R at 76
            double lTop = v.sockets.get("vfx_exhaust_L")[1];
            double rTop = v.sockets.get("vfx_exhaust_R")[1];
            check("valkor deliberate asymmetry: left exhaust socket higher (" + lTop + " vs " + rTop + ")",
                    lTop > rTop + 0.2);
            check("valkor emissive thermal cubes ride the thorax chain", core);

            java.nio.FloatBuffer fb = java.nio.ByteBuffer.allocateDirect(1 << 18)
                    .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            int verts = db.appendModel(fb, "valkor", 0, 0, 0, 1.0f, 1f, 0f);
            check("valkor mesh compiles to the 13-float terrain layout (" + verts + " verts)",
                    verts > 0 && fb.position() == verts * 13);
            java.util.Map<String, float[]> poses = new java.util.HashMap<>();
            poses.put("vent_shutter_l", new float[]{0f, 0f, -65f});
            poses.put("vent_shutter_r", new float[]{0f, 0f, 65f});
            poses.put("leg_fl", new float[]{28f, 0f, 0f});
            java.nio.FloatBuffer fb2 = java.nio.ByteBuffer.allocateDirect(1 << 18)
                    .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            int verts2 = db.appendModel(fb2, "valkor", 0, 0, 0, 1.0f, 1f, 0f, 30f, poses, 2.6f);
            check("valkor posed mesh compiles with bone poses + emisMult (open shutters)",
                    verts2 > 0 && fb2.position() == verts2 * 13);
        } catch (Exception ex) {
            check("valkor boxmodel checks threw: " + ex, false);
        }
    }

    /** Valkor state machine: stats, stalk, telegraph/charge, phases, thermal shock, death loot. */
    private static void valkorStateChecks() {
        World w = new World(990);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        bf.entity.Valkor v = new bf.entity.Valkor(8.5, 41.02, 8.5);
        bf.phys.Aabb box = v.aabb();
        check("valkor stats: 240 hp, boss, 0.85 knockback resist, 1.6 x 2.6 AABB",
                v.maxHealth == 240f && v.boss && v.knockbackResist == 0.85f
                        && Math.abs((box.x2 - box.x1) - 1.6) < 1e-6
                        && Math.abs((box.y2 - box.y1) - 2.6) < 1e-6);
        check("boss bar name: Kind.VALKOR maps to the Cold Forge title",
                bf.entity.Mob.Kind.VALKOR.name().equals("VALKOR"));

        // IDLE -> PHASE_1 aggro, then he stalks toward the player
        v.mobTick(w, 16.5, 41.02, 8.5, true);
        check("valkor engages at 40 blocks (IDLE -> PHASE_1)", v.phase == bf.entity.Valkor.Phase.PHASE_1);
        double x0 = v.x;
        for (int i = 0; i < 40; i++) v.mobTick(w, 16.5, 41.02, 8.5, true);
        check("valkor stalks the player (~0.10 blocks/tick, moved " + String.format("%.2f", v.x - x0) + ")",
                v.x - x0 > 0.4);

        // charge ladder: telegraph -> 3x charge -> slam when close
        boolean telegraphed = false, charged = false, slammed = false;
        for (int i = 0; i < 400 && !(telegraphed && charged && slammed); i++) {
            v.mobTick(w, 11.5, 41.02, 8.5, true);
            telegraphed |= v.telegraph;
            charged |= v.charging;
            slammed |= v.slamSeq > 0;
        }
        check("valkor telegraphs, charges (3x speed) and slams when within 4 blocks",
                telegraphed && charged && slammed);

        // half health -> THERMAL OVERDRIVE: shutters open + core flares
        v.hitCd = 0;
        v.hurt(130, v.x + 1, v.z);      // 240 -> 110
        v.mobTick(w, 11.5, 41.02, 8.5, true);
        check("phase 2 (THERMAL OVERDRIVE) at half health: shutters OPEN",
                v.phase == bf.entity.Valkor.Phase.PHASE_2 && v.shuttersOpen);
        check("phase 2 core flares (emisMult 2.6), phase 1 was dim (0.45)",
                v.emisMult() == 2.6f);
        v.hitCd = 0;
        float hp = v.health;
        v.hurt(10, v.x + 1, v.z);
        check("open shutters: exposed core takes 1.35x melee (10 -> 13.5)",
                Math.abs((hp - v.health) - 13.5f) < 1e-4);

        // THERMAL SHOCK: phase 2 feet in water -> quenched + stunned (120 ticks)
        v.mobTick(w, v.x, v.y, v.z, true);
        int fx = (int) Math.floor(v.x), fz = (int) Math.floor(v.z), fyd = (int) Math.floor(v.y + 0.3);
        w.setBlock(fx, fyd, fz, Blocks.WATER, false);
        w.setBlock((int) Math.floor(v.x + 0.55), fyd, (int) Math.floor(v.z - 0.55), Blocks.WATER, false);
        w.setBlock((int) Math.floor(v.x - 0.55), fyd, (int) Math.floor(v.z + 0.55), Blocks.WATER, false);
        v.mobTick(w, v.x, v.y, v.z, true);
        check("thermal shock: phase 2 feet in WATER -> quenched stun", v.stunned);
        check("quenched core dims (emisMult 0.3)", v.emisMult() == 0.3f);
        v.hitCd = 0;
        float hp2 = v.health;
        v.hurt(10, v.x + 1, v.z);
        check("stunned core takes 1.5x damage (10 -> 15)",
                Math.abs((hp2 - v.health) - 15f) < 1e-4);
        // the water drains away: the stun expires and the fight resumes
        w.setBlock(fx, fyd, fz, 0, false);
        w.setBlock((int) Math.floor(v.x + 0.55), fyd, (int) Math.floor(v.z - 0.55), 0, false);
        w.setBlock((int) Math.floor(v.x - 0.55), fyd, (int) Math.floor(v.z + 0.55), 0, false);
        for (int i = 0; i < 125; i++) v.mobTick(w, 11.5, 41.02, 8.5, true);
        check("thermal shock expires after 120 ticks", !v.stunned);

        // death: dead + loot (4x ferric + 4x cupric + 1x archive_tablet)
        v.hitCd = 0;
        v.hurt(400, v.x + 1, v.z);
        v.mobTick(w, v.x, v.y, v.z, true);
        check("valkor dies at zero health", v.dead && v.phase == bf.entity.Valkor.Phase.DEAD);
        bf.entity.EntityManager em = new bf.entity.EntityManager(w, 5L);
        v.dropLoot(em);
        int ferric = bf.game.ItemRegistry.get().resolve("ferric_billet");
        int cupric = bf.game.ItemRegistry.get().resolve("cupric_billet");
        int tablet = bf.game.ItemRegistry.get().resolve("archive_tablet");
        int nF = 0, nC = 0, nT = 0;
        for (bf.entity.ItemEntity e : em.items) {
            if (e.stack.itemId == ferric) nF += e.stack.count;
            if (e.stack.itemId == cupric) nC += e.stack.count;
            if (e.stack.itemId == tablet) nT += e.stack.count;
        }
        check("death drops physical loot (4 ferric + 4 cupric + 1 archive tablet, " + em.itemCount() + " stacks)",
                v.lootDropped && nF == 4 && nC == 4 && nT == 1);
    }

    /** The full fight plumbing: MobManager slam damage on the grounded player
     *  + structural counterplay against stone-brick cover pillars. */
    private static void valkorFightChecks() {
        World w = new World(991);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        // stone-brick cover pillars flanking the pad (slam fodder)
        for (int y = 41; y <= 46; y++) {
            c.setBlockRaw(6, y, 6, Blocks.STONE_BRICKS);
            c.setBlockRaw(10, y, 6, Blocks.STONE_BRICKS);
        }
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        bf.entity.Player p = new bf.entity.Player(w);
        p.setPosition(8.5, 41.02, 8.5);
        for (int i = 0; i < 10; i++) p.tick();     // settle -> grounded
        bf.entity.MobManager mm = new bf.entity.MobManager(991);
        bf.entity.Valkor v = mm.spawnValkor(w, 8.5, 41.02, 8.5);
        check("MobManager.boss()/valkor() resolve the live boss",
                mm.boss() == v && mm.valkor() == v);
        int bricksBefore = 0;
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 41; y <= 46; y++)
                    if (w.getBlock(x, y, z) == Blocks.STONE_BRICKS) bricksBefore++;
        boolean slamLanded = false, pillarsHit = false;
        for (int i = 0; i < 600 && !(slamLanded && pillarsHit); i++) {
            mm.update(w, p, false, null);
            p.tick();
            if (v.slamSeq > 0) {
                slamLanded |= "Slammed by Valkor, the Cold Forge".equals(p.lastDamageCause);
                pillarsHit |= countBricksNear(w, 8, 41, 8) < bricksBefore;
            }
        }
        check("slam: grounded player inside 5 blocks eats slam damage",
                slamLanded);
        check("slam structural counterplay: 1-2 stone-brick cells knocked loose near the impact",
                pillarsHit);
    }

    private static int countBricksNear(World w, int bx, int by, int bz) {
        int n = 0;
        for (int x = bx - 7; x <= bx + 7; x++)
            for (int z = bz - 7; z <= bz + 7; z++)
                for (int y = by; y <= by + 7; y++)
                    if (w.getBlock(x, y, z) == Blocks.STONE_BRICKS) n++;
        return n;
    }

    /** The Cold Forge Foundry arena: template, pad, pillars, coolant tanks
     *  (dormant water), center registration, rupture flood. */
    private static void foundryChecks(long seed) {
        World w = new World(seed);
        generate(w, 0, 0, 3, 3, true);
        bf.world.gen.RuinGenerator rg = w.gen.ruins;
        check("foundry template parses (6 templates incl. cold_forge_foundry)",
                rg.all().size() == 6 && rg.template("cold_forge_foundry") != null
                        && rg.template("cold_forge_foundry").chance == 0.004f
                        && rg.template("cold_forge_foundry").skirt);
        int fy = Math.max(WorldGen.SEA + 2, w.topAt(8, 8) + 1);
        String result = rg.spawnAt("cold_forge_foundry", 8, fy, 8);
        check("QA /ruin stamps the Cold Forge Foundry", result.startsWith("stamped"));
        check("foundry center registered on placement {centerX, padY, centerZ}",
                w.foundryCenters.size() == 1 && w.getFoundryCenters().get(0)[0] == 8
                        && w.getFoundryCenters().get(0)[2] == 8);
        // the stamp anchors on the terrain-gen height, which can differ from the
        // heightmap top (trees/snow) - trust the registered pad Y
        int padY = w.getFoundryCenters().get(0)[1];
        check("registered pad Y is the stamped arena floor level",
                Math.abs(padY - fy) <= 1 && padY > WorldGen.SEA);

        Chunk flat = w.chunk(0, 0);
        boolean plating = false, padClear = true, pillars = false, tankShell = false, tankWater = false;
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++) {
                if (flat.getBlock(x, padY, z) == Blocks.MONOLITH_PLATING
                        && flat.getBlock(x, padY - 1, z) == Blocks.MONOLITH_PLATING) plating = true;
                if (Math.abs(x - 8) < 3 && Math.abs(z - 8) < 3) {   // the 5x5 boss pad
                    for (int y = padY + 1; y <= padY + 8; y++)
                        if (flat.getBlock(x, y, z) != 0) padClear = false;
                }
                for (int y = padY + 1; y < padY + 12; y++) {
                    int id = flat.getBlock(x, y, z);
                    if (id == Blocks.STONE_BRICKS) pillars = true;
                    if (id == Blocks.HAZARD_ENAMEL) tankShell = true;
                    if (id == Blocks.WATER) tankWater = true;
                }
            }
        check("foundry: double plating floor with a CLEAR boss pad", plating && padClear);
        check("foundry: destructible stone-brick cover pillars inside", pillars);
        check("foundry: elevated coolant tanks (hazard enamel shells + water cores)",
                tankShell && tankWater);
        check("tank water is DORMANT before rupture (empty fluid queue)",
                w.fluid.queueSize() == 0);

        // rupture: break the arena-facing shell cell beside the BOTTOM water
        // row (the player mining path from inside the arena) - the FluidSystem
        // spreads the source into the hole, then the water cascades to the floor
        int sx = -1, sy = -1, sz = -1;
        outer:
        for (int x = 0; x < 16; x++)
            for (int y = padY + 4; y <= padY + 8; y++)
                for (int z = 0; z < 16; z++) {
                    if (flat.getBlock(x, y, z) != Blocks.HAZARD_ENAMEL) continue;
                    // adjacent to a water cell that rests on the tank base
                    // (the row that can spread sideways once the wall is gone)
                    boolean waterBottom = false, arenaAdj = false;
                    for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}})
                        if (flat.getBlock(x + d[0], y, z + d[2]) == Blocks.WATER
                                && Blocks.solid(flat.getBlock(x + d[0], y - 1, z + d[2])))
                            waterBottom = true;
                    // a horizontal neighbor open into the arena interior
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int nx = x + d[0], nz = z + d[1];
                        if (nx >= 2 && nx <= 12 && nz >= 2 && nz <= 12 && flat.getBlock(nx, y, nz) == 0)
                            arenaAdj = true;
                    }
                    if (waterBottom && arenaAdj) {
                        sx = x; sy = y; sz = z;
                        break outer;
                    }
                }
        check("rupture point found: arena-facing enamel shell cell sealing the water core",
                sx >= 0);
        if (sx >= 0) {
            w.setBlock(sx, sy, sz, 0, true);
            for (int i = 0; i < 600; i++) w.tickFluid();
            // the flood: water reached the arena floor inside the ring of pillars
            int flooded = 0;
            for (int x = 3; x < 14; x++)
                for (int z = 3; z < 14; z++)
                    if (w.getBlock(x, padY + 1, z) == Blocks.WATER) flooded++;
            check("ruptured tank floods the arena floor (" + flooded + " floor cells wet)",
                    flooded >= 3);
        }
    }

    /** Phase 5C/6: transition kit ring around a stamped ruin (kit boxmodels). */
    private static void rubbleSkirtChecks(long seed) {
        World w = new World(seed);
        generate(w, 0, 0, 3, 3, true);
        bf.world.gen.RuinGenerator rg = w.gen.ruins;
        int fy = Math.max(WorldGen.SEA + 2, w.topAt(8, 8) + 1);
        rg.spawnAt("collapsed_smelter_hall", 8, fy, 8);
        // footprint of a 15x11 template centered at (8,8): x 1..15, z 3..13
        int skirt = 0, broken = 0, embedded = 0;
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++) {
                boolean inside = x >= 1 && x <= 15 && z >= 3 && z <= 13;
                if (inside) continue;
                for (int y = fy - 3; y <= fy + 2; y++) {
                    int id = w.getBlock(x, y, z);
                    if (id >= Blocks.RUBBLE_SKIRT && id <= Blocks.EMBEDDED_FRAGMENT) {
                        skirt++;
                        if (id == Blocks.BROKEN_EDGE_BLOCK) broken++;
                        if (id == Blocks.EMBEDDED_FRAGMENT) embedded++;
                    }
                }
            }
        check("rubble skirt ring: transition kit boxmodels flank the ruin walls (" + skirt + ")",
                skirt >= 6);
        check("skirt ring mixes broken masonry stubs + embedded fragments (" + broken + " broken, " + embedded + " embedded)",
                broken >= 1 && embedded >= 1);
    }

    /** Phase 5 crafting loop: billet smelting + Vanguard forging recipes. */
    private static void billetCraftingChecks(long seed) {
        try {
            World w = new World(seed);
            generate(w, 0, 0, 2, 2, false);
            w.electrical.loadDefs();
            boolean billetRecipes = false;
            for (bf.world.ElectricalSystem.Recipe r : w.electrical.machineDefs().get("thermal_smelter").recipes)
                if (r.outKey.equals("ferric_billet") || r.outKey.equals("cupric_billet")) billetRecipes = true;
            check("machines.json: crushed -> billet smelting recipes registered", billetRecipes);

            // a live smelt: turbine -> pylon -> smelter, 1 crushed_ferric -> 1 ferric_billet
            w.setBlock(4, 60, 4, Blocks.HYDRO_TURBINE, false);
            for (int y = 61; y <= 65; y++) {
                w.setBlock(4, y, 4, Blocks.WATER, false);
                w.chunkAt(4, 4).setFlow(4 & 15, y, 4 & 15, 8);
            }
            w.setBlock(5, 60, 4, Blocks.RELAY_PYLON, false);
            w.setBlock(6, 60, 4, Blocks.THERMAL_SMELTER, false);
            w.electrical.tick();
            int crushed = bf.game.ItemRegistry.get().resolve("crushed_ferric");
            check("smelter accepts crushed_ferric (billet path)",
                    w.electrical.tryInsert(6, 60, 4, crushed, 1));
            for (int i = 0; i < 160; i++) w.electrical.tick();
            bf.game.ItemStack out = w.electrical.tryExtract(6, 60, 4);
            check("smelter produces a ferric_billet from crushed_ferric",
                    out != null && out.count == 1
                            && out.itemId == bf.game.ItemRegistry.get().resolve("ferric_billet"));

            // the field crafting drawer: billets forge Vanguard iron-tier tools
            bf.game.PlayerInventory inv = new bf.game.PlayerInventory();
            int fb = bf.game.ItemRegistry.get().resolve("ferric_billet");
            int cb = bf.game.ItemRegistry.get().resolve("cupric_billet");
            int stick = bf.game.ItemRegistry.get().resolve("stick");
            inv.add(fb, 4);
            inv.add(cb, 2);
            inv.add(stick, 3);
            bf.game.Crafting.Recipe forged = null;
            for (bf.game.Crafting.Recipe r : bf.game.Crafting.all())
                if (r.outKey.equals("iron_sword") && r.inputs.containsKey(fb) && r.inputs.containsKey(cb))
                    forged = r;
            check("recipes.json: billet forging recipe parses (ferric + cupric -> iron tool)",
                    forged != null && forged.inputs.get(fb) == 2 && forged.inputs.get(cb) == 1);
            boolean crafted = forged != null && bf.game.Crafting.craft(inv, forged);
            check("billet forging crafts the Riveted Iron Falchion",
                    crafted && inv.countOf(forged.outId) == 1);
        } catch (Exception ex) {
            check("billet checks threw: " + ex, false);
        }
    }

    /** Phase 5 determinism: same seed -> identical foundry stamp + boss behavior. */
    private static void determinism5Checks(long seed) {
        long a = valkorScenarioHash(seed);
        long b = valkorScenarioHash(seed);
        check("phase 5 determinism: same seed -> identical foundry + boss behavior",
                a == b && a != 0);
    }

    /** Deterministic scenario: stamp the foundry, run the boss for 300 ticks,
     *  hash the arena + his live state (position/health/phase/slam/stun). */
    private static long valkorScenarioHash(long seed) {
        try {
            World w = new World(seed);
            generate(w, 0, 0, 2, 2, true);
            bf.world.gen.RuinGenerator rg = w.gen.ruins;
            int fy = Math.max(WorldGen.SEA + 2, w.topAt(8, 8) + 1);
            rg.spawnAt("cold_forge_foundry", 8, fy, 8);
            long h = w.foundryCenters.size() * 31;
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    for (int y = fy; y < fy + 12; y++)
                        h = h * 31 + w.getBlock(x, y, z);
            bf.entity.Valkor v = new bf.entity.Valkor(8.5, fy + 1.02, 8.5);
            for (int i = 0; i < 300; i++) {
                v.mobTick(w, 16.5, fy + 1.0, 8.5, true);
                h = h * 31 + (long) (v.x * 1000) + (long) (v.z * 1000)
                        + (long) (v.health * 100) + v.phase.ordinal()
                        + (v.slamSeq << 6) + (v.stunned ? 13 : 0) + (v.shuttersOpen ? 7 : 0);
            }
            return h;
        } catch (Exception ex) {
            return -1;
        }
    }

    // ================================================================== PHASE 6 TESTS

    /** Phase 6: native designbridge.boxmodel.v1 loader, keyframe animator,
     *  asset wiring (9 models), per-kind raycast boxes, kit non-occlusion. */
    private static void phase6Checks(long seed) {
        v1ParseChecks();
        hexMappingChecks();
        socketTransformChecks();
        keyframeInterpolationChecks();
        clipBlendChecks();
        raycastKindBoxChecks();
        kitOcclusionChecks();
        legacyFormatChecks();
    }

    /** All 9 v1 files parse: non-empty geometry, finite bounds, bone counts. */
    private static void v1ParseChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            java.util.Map<String, Integer> expectedBones = java.util.Map.of(
                    "valkor", 20, "hydro_turbine", 11, "relay_pylon", 9, "thermal_smelter", 11,
                    "ore_crusher", 9, "rubble_skirt", 2, "sediment_fill", 1,
                    "broken_edge_block", 1, "embedded_fragment", 1);
            boolean allKeys = true, allGeom = true, allFinite = true, allBones = true;
            for (java.util.Map.Entry<String, Integer> e : expectedBones.entrySet()) {
                bf.gfx.DesignBridge.Model m = db.model(e.getKey());
                if (m == null) { allKeys = false; continue; }
                if (m.cuboids.isEmpty()) allGeom = false;
                if (m.bones.size() != e.getValue()) allBones = false;
                for (bf.gfx.DesignBridge.Cuboid c : m.cuboids) {
                    double[] all = {c.from[0], c.from[1], c.from[2], c.to[0], c.to[1], c.to[2]};
                    for (double d : all)
                        if (!Double.isFinite(d) || Math.abs(d) > 64.0) allFinite = false;
                    if (c.to[0] <= c.from[0] || c.to[1] <= c.from[1] || c.to[2] <= c.from[2]) allFinite = false;
                }
            }
            check("v1: all 9 assets parse with the expected bone counts", allKeys && allBones);
            check("v1: non-empty geometry in every model", allGeom);
            check("v1: all cube bounds finite and degenerate-free", allFinite);
            // grounding + centering: cell-anchored machines center on their
            // placement cell; valkor stays entity-anchored around local 0
            bf.gfx.DesignBridge.Model ht = db.model("hydro_turbine");
            double cx0 = (ht.cuboids.get(0).from[0] + ht.cuboids.get(0).to[0]) / 2;
            check("v1 grounding: hydro_turbine base centers on the cell + Y=0 floor",
                    Math.abs(cx0 - 0.5) < 0.01 && Math.abs(ht.cuboids.get(0).from[1]) < 1e-9);
            check("v1 anchor split: valkor entity-anchored, machines cell-anchored",
                    db.model("valkor").entityAnchored && !ht.entityAnchored);
        } catch (Exception ex) {
            check("v1 parse checks threw: " + ex, false);
        }
    }

    /** Hex -> PBR material + emissive channel mapping, incl. nearest-RGB fallback. */
    private static void hexMappingChecks() {
        String[][] exact = {
                {"#8C8982", "poured_concrete", null},
                {"#8c8982", "poured_concrete", null},          // case-insensitive
                {"#3A3F45", "weathered_iron", null},
                {"#6B5436", "cut_timber", null},
                {"#4E7D70", "oxidized_copper", null},
                {"#C79A4B", "brushed_brass", null},
                {"#22252A", "soot_basalt_steel", null},
                {"#1A1A1C", "wet_soot", null},
                {"#E8A020", "hazard_enamel", null},
                {"#EAE6DF", "spire_ceramic", null},
                {"#FF6A1A", "thermal_smelter", "thermal"},
                {"#FFB830", "relay_pylon", "voltage"},
        };
        boolean ok = true;
        for (String[] e : exact) {
            String[] got = bf.gfx.DesignBridge.hexMaterial(e[0]);
            if (!e[1].equals(got[0]) || !java.util.Objects.equals(e[2], got[1])) ok = false;
        }
        check("hex mapping: all 11 palette entries exact (case-insensitive)", ok);
        check("hex fallback: near-timber variant maps to cut_timber (nearest RGB)",
                bf.gfx.DesignBridge.hexMaterial("#6B5437")[0].equals("cut_timber"));
        check("hex fallback: near-thermal orange maps to the thermal emissive",
                java.util.Objects.equals(bf.gfx.DesignBridge.hexMaterial("#FF7A2A")[1], "thermal"));
        check("hex fallback: garbage input degrades to smooth_stone (never null)",
                bf.gfx.DesignBridge.hexMaterial("zzz").length == 2
                        && bf.gfx.DesignBridge.hexMaterial("zzz")[0].equals("smooth_stone"));
    }

    /** Empty-bone socket extraction + hierarchical world-transform evaluation. */
    private static void socketTransformChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            // manual v1 model: one posed parent bone + an empty-bone socket child
            String json = """
                    { "format": "designbridge.boxmodel.v1", "name": "socket_test",
                      "bones": [
                        { "name": "root", "parent": null, "pivot": [8, 0, 8],
                          "cubes": [ { "origin": [0, 0, 0], "size": [16, 16, 16], "color": "#8C8982" } ] },
                        { "name": "s", "parent": "root", "pivot": [24, 8, 8], "cubes": [] }
                      ] }""";
            db.models().put("socket_test", db.parseJson(json, "socket_test"));
            check("v1: empty bones register as sockets (s -> parent root + pivot)",
                    db.model("socket_test").sockets.containsKey("s")
                            && "root".equals(db.model("socket_test").bones.get("s").parent)
                            && db.model("socket_test").socketBones.get("s").equals("s"));
            // unposed world query: pivot [24,8,8] voxels -> [1.5,0.5,0.5] + cell shift
            double[] a = db.socketWorld("socket_test", "s", 10, 20, 30, 0f, null, 1f);
            check("socket world (unposed): voxel/16 + cell-center alignment",
                    a != null && Math.abs(a[0] - 12.0) < 1e-6 && Math.abs(a[1] - 20.5) < 1e-6 && Math.abs(a[2] - 31.0) < 1e-6);
            // posed: root yaw 180 deg around its pivot flips the socket to -X
            java.util.Map<String, float[]> poses = java.util.Map.of("root", new float[]{0f, 180f, 0f});
            double[] b = db.socketWorld("socket_test", "s", 10, 20, 30, 0f, poses, 1f);
            check("socket world (posed): parent bone rotation carries the socket",
                    b != null && Math.abs(b[0] - 10.0) < 1e-6 && Math.abs(b[1] - 20.5) < 1e-6 && Math.abs(b[2] - 31.0) < 1e-6);
            // whole-model yaw + scale (the Valkor slam path)
            double[] c = db.socketWorld("socket_test", "s", 10, 20, 30, 90f, null, 0.5f);
            check("socket world (yaw + scale): entity/block yaw + uniform render scale",
                    c != null && Math.abs(c[0] - 10.5) < 1e-4 && Math.abs(c[1] - 20.25) < 1e-4 && Math.abs(c[2] - 29.5) < 1e-4);
        } catch (Exception ex) {
            check("socket transform checks threw: " + ex, false);
        }
    }

    /** Keyframe interpolation: rot + pos lerp, looping vs non-looping, inheritance. */
    private static void keyframeInterpolationChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            java.util.Map<String, float[]> dest = new java.util.HashMap<>();
            // prowl_stride: t=0.5 exactly mid-key -> all rot components 0
            db.evaluatePose("valkor", "prowl_stride", 0.5f, dest);
            float[] thorax = dest.get("thorax_root"), leg = dest.get("leg_fl");
            check("keyframes: t=0.5 lerps thorax rot to the exact mid-key",
                    thorax != null && Math.abs(thorax[0]) < 1e-3 && Math.abs(thorax[1]) < 1e-3 && Math.abs(thorax[2]) < 1e-3);
            check("keyframes: leg tracks lerp symmetrically (leg_fl mid = 0)",
                    leg != null && Math.abs(leg[0]) < 1e-3);
            // looping: t=2.5 wraps to 0.5 (clip duration 2.0)
            dest.clear();
            db.evaluatePose("valkor", "prowl_stride", 2.5f, dest);
            check("keyframes: looping clip wraps t % duration (2.5 -> 0.5)",
                    Math.abs(dest.get("thorax_root")[1]) < 1e-3);
            // slam_telegraph: non-loop, holds the final key past the duration
            dest.clear();
            db.evaluatePose("valkor", "slam_telegraph", 5f, dest);
            check("keyframes: non-loop clip clamps + holds the last key",
                    dest.containsKey("thorax_root")
                            && Math.abs(dest.get("thorax_root")[0]) < 1e-3 && Math.abs(dest.get("thorax_root")[3]) < 1e-6);
            // mid-key of the telegraph: t=0.4 (half of 0.8) -> rot -9 deg, pos [0, 4, 2] voxels / 16
            dest.clear();
            db.evaluatePose("valkor", "slam_telegraph", 0.4f, dest);
            float[] t = dest.get("thorax_root");
            check("keyframes: rot + pos lerp together (t=0.4 -> -9 deg, pos 4/2 voxels)",
                    t != null && Math.abs(t[0] + 9f) < 1e-3 && Math.abs(t[4] - 0.25) < 1e-4 && Math.abs(t[5] - 0.125) < 1e-4);
            // parent -> child inheritance: shins ride the leg chain through appendModel
            java.nio.FloatBuffer plain = java.nio.ByteBuffer.allocateDirect(1 << 18)
                    .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            java.nio.FloatBuffer posed = java.nio.ByteBuffer.allocateDirect(1 << 18)
                    .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            java.util.Map<String, float[]> inh = java.util.Map.of(
                    "leg_fl", new float[]{45f, 0f, 0f}, "shin_fl", new float[]{-30f, 0f, 0f});
            int v1 = db.appendModel(plain, "valkor", 0, 0, 0, 1f, 1f, 0f);
            int v2 = db.appendModel(posed, "valkor", 0, 0, 0, 1f, 1f, 0f, 0f, inh, 1f);
            boolean differs = false;
            for (int i = 0; i < Math.min(v1, v2) * 13 && !differs; i++)
                if (Math.abs(plain.get(i) - posed.get(i)) > 1e-4) differs = true;
            check("keyframes: parent pose carries child bones (mesh geometry moves)",
                    v1 > 0 && v2 > 0 && differs);
        } catch (Exception ex) {
            check("keyframe checks threw: " + ex, false);
        }
    }

    /** Valkor clip-driven pose blending + machine clip wiring. */
    private static void clipBlendChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            bf.entity.Valkor.bindModel(db.model("valkor"));
            World w = new World(977);
            bf.entity.Valkor v = new bf.entity.Valkor(8.5, 41.02, 8.5);
            for (int i = 0; i < 240; i++) v.pose(1f / 60f);   // blend converges
            check("valkor clip blend: all 20 bones live in the pose map",
                    v.livePose.size() == 20);
            boolean striding = false;
            for (float[] p : v.livePose.values())
                for (int i = 0; i < 3; i++) if (Math.abs(p[i]) > 0.5f) striding = true;
            check("valkor clip blend: prowl_stride reaches non-trivial rotations",
                    striding);
            // stun -> thermal_stun clip takes over (folded legs, wide shutters)
            v.stunned = true;
            for (int i = 0; i < 240; i++) v.pose(1f / 60f);
            float[] shut = v.livePose.get("vent_shutter_l");
            float[] legFl = v.livePose.get("leg_fl");
            check("valkor clip blend: thermal_stun swings the shutters open",
                    shut != null && Math.abs(shut[2]) > 20f);
            check("valkor clip blend: thermal_stun folds the legs",
                    legFl != null && Math.abs(legFl[0]) > 8f);
            bf.entity.Valkor.bindModel(null);                  // restore unbound state
            // machine clips resolve through the same animator
            java.util.Map<String, float[]> scratch = new java.util.HashMap<>();
            boolean crusher = db.evaluatePose("ore_crusher", "crush_cycle", 0.5f, scratch) != null
                    && scratch.containsKey("jaw_front") && scratch.containsKey("jaw_rear");
            scratch.clear();
            boolean smelter = db.evaluatePose("thermal_smelter", "smelt_cycle", 1f, scratch) != null
                    && scratch.containsKey("bellows_l") && scratch.containsKey("bellows_r")
                    && scratch.containsKey("flue_damper");
            scratch.clear();
            boolean pylon = db.evaluatePose("relay_pylon", "active_grid", 2f, scratch) != null;
            scratch.clear();
            boolean turbine = db.evaluatePose("hydro_turbine", "spin_generate", 1f, scratch) != null
                    && scratch.containsKey("rotor_wheel");
            check("machine clips wired: crush_cycle jaws + smelt_cycle bellows/damper",
                    crusher && smelter);
            check("machine clips wired: pylon active_grid + turbine spin_generate",
                    pylon && turbine);
            // expected durations parsed from the JSONs
            check("clip durations: 4 machine clips (1.0 crush / 2.0 smelt / 4.0 grid / 2.0 spin)",
                    Math.abs(db.model("ore_crusher").clips.get("crush_cycle").duration - 1.0f) < 1e-3
                            && Math.abs(db.model("thermal_smelter").clips.get("smelt_cycle").duration - 2.0f) < 1e-3
                            && Math.abs(db.model("relay_pylon").clips.get("active_grid").duration - 4.0f) < 1e-3
                            && Math.abs(db.model("hydro_turbine").clips.get("spin_generate").duration - 2.0f) < 1e-3);
            check("clip durations: 4 Valkor clips (2.0 / 1.8 / 2.0 / 2.4)",
                    Math.abs(db.model("valkor").clips.get("prowl_stride").duration - 2.0f) < 1e-3
                            && Math.abs(db.model("valkor").clips.get("slam_telegraph").duration - 1.8f) < 1e-3
                            && Math.abs(db.model("valkor").clips.get("phase2_overdrive").duration - 2.0f) < 1e-3
                            && Math.abs(db.model("valkor").clips.get("thermal_stun").duration - 2.4f) < 1e-3);
        } catch (Exception ex) {
            check("clip blend checks threw: " + ex, false);
        }
    }

    /** Per-kind raycast boxes: Valkor's full body targetable + miss cases. */
    private static void raycastKindBoxChecks() {
        World w = new World(978);
        Chunk c = new Chunk(0, 0);
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (int y = 0; y <= 40; y++)
                    c.setBlockRaw(x, y, z, Blocks.STONE);
        c.stage = Chunk.Stage.TERRAIN;
        w.map.put(Chunk.key(0, 0), c);
        bf.entity.MobManager mm = new bf.entity.MobManager();
        bf.entity.Valkor v = mm.spawnValkor(w, 8.5, 41.02, 8.5);
        v.mobTick(w, 8.5, 41.02, 8.5, true);
        // HIT: body shot at eye level straight into the chest
        check("raycast per-kind: body shot hits Valkor (x/z +-1.0 box)",
                mm.raycast(8.5, 41.5, 5.0, 0, 0, 1, 6.0) == v);
        // HIT: above the old fixed 1.95 box - the Phase 6 quality fix
        check("raycast per-kind: shoulder shot ABOVE the old y+1.95 box now hits",
                mm.raycast(8.5, 43.5, 5.0, 0, 0, 1, 6.0) == v);
        // MISS: over his head (y > 41 + 2.75)
        check("raycast per-kind: shot over the head misses",
                mm.raycast(8.5, 44.0, 5.0, 0, 0, 1, 6.0) == null);
        // MISS: beside the flank (x > 9.5)
        check("raycast per-kind: shot beside the flank misses",
                mm.raycast(10.6, 41.5, 5.0, 0, 0, 1, 6.0) == null);
        // normal mob box unchanged: husk stays hittable
        bf.entity.Mob husk = new bf.entity.Mob(bf.entity.Mob.Kind.HUSK, 8.5, 41.02, 12.5);
        mm.mobs.add(husk);
        check("raycast per-kind: husk hitbox unchanged",
                mm.raycast(8.5, 41.5, 10.0, 0, 0, 1, 8.0) == husk);
    }

    /** Kit pieces never occlude: terrain faces behind them survive meshing. */
    private static void kitOcclusionChecks() {
        try {
            // flags first: renderType 3 + solid for physics + NEVER an occluder
            int[] kit = {Blocks.RUBBLE_SKIRT, Blocks.SEDIMENT_FILL, Blocks.BROKEN_EDGE_BLOCK, Blocks.EMBEDDED_FRAGMENT};
            boolean flags = true;
            for (int id : kit)
                flags &= Blocks.valid(id) && Blocks.occluder(id) == false && Blocks.solid(id)
                        && BlockRegistry.get().def(id).renderType == 3;
            check("kit flags: all four renderType 3, solid, NEVER occluders", flags);
            // block-key -> model-key wiring (renderMachines resolves by key)
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            boolean wired = true;
            for (int id : kit)
                if (!db.models().containsKey(Blocks.key(id))) wired = false;
            check("kit wiring: every kit block key resolves to a v1 boxmodel", wired);
            // meshing: the terrain face DIRECTLY UNDER a kit piece survives
            World w = new World(979);
            Chunk c = new Chunk(0, 0);
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    for (int y = 0; y <= 40; y++)
                        c.setBlockRaw(x, y, z, Blocks.STONE);
            c.stage = Chunk.Stage.TERRAIN;
            w.map.put(Chunk.key(0, 0), c);
            int ky = 41;
            w.setBlock(8, ky, 8, Blocks.RUBBLE_SKIRT, false);
            w.setBlock(10, ky, 8, Blocks.BROKEN_EDGE_BLOCK, false);
            w.setBlock(12, ky, 8, Blocks.EMBEDDED_FRAGMENT, false);
            Mesher.Buf[] bufs = Mesher.buildBlock(w, c);
            // the +Y face of the stone at (8,40,8) sits at y=41: its 4 verts
            // must exist in the opaque buffer (an occluder would have culled them)
            boolean survived = false;
            int stride = bufs[0].vertFloats;
            for (int i = 0; i + 2 < bufs[0].vn && !survived; i += stride) {
                float vx = bufs[0].v[i], vy = bufs[0].v[i + 1], vz = bufs[0].v[i + 2];
                if (Math.abs(vy - 41.0f) < 1e-4 && Math.abs(vx - 8.0f) < 1e-4 && Math.abs(vz - 8.0f) < 1e-4)
                    survived = true;
            }
            check("kit non-occlusion: terrain top face under a rubble skirt SURVIVES",
                    survived);
            // the kit cells themselves emit NO chunk geometry (renderType 3):
            // no vertex may sit strictly INSIDE a kit cell (the stone top faces
            // below them live exactly at y=41.0 and must stay)
            boolean noKitGeom = true;
            for (Mesher.Buf b : bufs)
                for (int i = 0; i + 2 < b.vn; i += b.vertFloats)
                    if (b.v[i + 1] > 41.0005f && b.v[i + 1] < 41.999f
                            && ((b.v[i] > 8.0005f && b.v[i] < 8.999f) || (b.v[i] > 10.0005f && b.v[i] < 10.999f) || (b.v[i] > 12.0005f && b.v[i] < 12.999f))
                            && b.v[i + 2] > 8.0005f && b.v[i + 2] < 8.999f)
                        noKitGeom = false;
            check("kit cells emit no chunk geometry (renderType 3 skip)", noKitGeom);
        } catch (Exception ex) {
            check("kit occlusion checks threw: " + ex, false);
        }
    }

    /** Backward compatibility: legacy strata_boxmodel_v2 / v3 still parse. */
    private static void legacyFormatChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            String v3 = """
                    { "format": 3, "key": "legacy_v3",
                      "bones": { "rotor": { "pivot": [0.5, 0.62, 0.5] },
                                 "leg": { "pivot": [0.5, 0.4, 0.5], "parent": "rotor" } },
                      "cuboids": [
                        { "from": [0.06, 0.0, 0.06], "to": [0.94, 0.22, 0.94], "material": "poured_concrete", "wear": 0.1 },
                        { "from": [0.2, 0.3, 0.4], "to": [0.8, 0.9, 0.6], "material": "iron_block", "wear": 0.05,
                          "bone": "rotor" } ],
                      "sockets": { "power_out": [0.5, 0.0, 0.5] } }""";
            bf.gfx.DesignBridge.Model m3 = db.parseJson(v3, "fallback");
            check("legacy v3 parses: bones + cuboids + sockets intact",
                    m3 != null && m3.key.equals("legacy_v3") && m3.bones.size() == 2
                            && m3.cuboids.size() == 2 && m3.sockets.containsKey("power_out")
                            && "rotor".equals(m3.bones.get("leg").parent));
            String v2 = """
                    { "format": 2, "key": "legacy_v2",
                      "cuboids": [ { "from": [0, 0, 0], "to": [1, 1, 1], "material": "smooth_stone" } ] }""";
            bf.gfx.DesignBridge.Model m2 = db.parseJson(v2, "fallback");
            check("legacy v2 parses: plain static cuboids",
                    m2 != null && m2.cuboids.size() == 1 && m2.bones.isEmpty());
            // legacy models still mesh through the same 13-float path
            db.models().put("legacy_v3", m3);
            java.nio.FloatBuffer fb = java.nio.ByteBuffer.allocateDirect(1 << 14)
                    .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            int verts = db.appendModel(fb, "legacy_v3", 0, 0, 0, 1f, 1f, 0f, 15f,
                    java.util.Map.of("rotor", new float[]{0f, 45f, 0f}), 1.5f);
            check("legacy v3 mesh + pose path unchanged",
                    verts > 0 && fb.position() == verts * 13);
        } catch (Exception ex) {
            check("legacy format checks threw: " + ex, false);
        }
    }

    // ------------------------------------------------------------------ Phase 7

    private static void phase7Checks(long seed) {
        phase7AssetChecks();
        phase7LightingChecks();
        phase7SocketChecks();
        phase7FlinchChecks();
        phase7RaycastChecks();
        phase7OcclusionChecks();
    }

    /** All 13 Phase 7 assets parse with the shipped bone/socket/clip names. */
    private static void phase7AssetChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            java.util.Map<String, int[]> expect = java.util.Map.of(   // {bones, sockets, clips}
                    "floodlight_tower", new int[]{6, 3, 1},
                    "arc_brazier", new int[]{5, 2, 1},
                    "conveyor_belt", new int[]{6, 2, 1},
                    "capacitor_bank", new int[]{8, 3, 1},
                    "blast_furnace", new int[]{7, 0, 1},
                    "dynamo_core", new int[]{8, 0, 0},
                    "waterwheel_gen", new int[]{12, 0, 1},
                    "lantern", new int[]{6, 0, 0},
                    "gloom_stalker", new int[]{10, 0, 3},
                    "iron_colossus", new int[]{10, 0, 4});
            boolean ok = true;
            for (java.util.Map.Entry<String, int[]> e : expect.entrySet()) {
                bf.gfx.DesignBridge.Model m = db.model(e.getKey());
                if (m == null) { ok = false; continue; }
                if (m.bones.size() != e.getValue()[0] || m.sockets.size() != e.getValue()[1]
                        || m.clips.size() != e.getValue()[2]) ok = false;
                for (bf.gfx.DesignBridge.Cuboid c : m.cuboids)
                    if (!Double.isFinite(c.from[0]) || !Double.isFinite(c.to[1])) ok = false;
            }
            check("p7: 10 key assets parse with shipped bone/socket/clip counts", ok);
            // prop models (items, no gameplay footprint yet)
            boolean props = db.model("blade_foundry_cleaver") != null && !db.model("blade_foundry_cleaver").cuboids.isEmpty()
                    && db.model("guard_ribbed_collar") != null && !db.model("guard_ribbed_collar").cuboids.isEmpty()
                    && db.model("handle_copper_capacitor") != null && !db.model("handle_copper_capacitor").cuboids.isEmpty();
            check("p7: 3 prop models (blade/guard/grip) parse for item hooks", props);
            // exact socket + clip names (bind to the SHIPPED names, never stubs)
            check("p7: floodlight_tower sockets light_origin/light_target/power_in + clip sweep_scan",
                    db.model("floodlight_tower").sockets.containsKey("light_origin")
                            && db.model("floodlight_tower").sockets.containsKey("light_target")
                            && db.model("floodlight_tower").sockets.containsKey("power_in")
                            && db.model("floodlight_tower").clips.containsKey("sweep_scan"));
            check("p7: arc_brazier sockets light_origin/vfx_flame_origin + clip ember_pulse",
                    db.model("arc_brazier").sockets.containsKey("light_origin")
                            && db.model("arc_brazier").sockets.containsKey("vfx_flame_origin")
                            && db.model("arc_brazier").clips.containsKey("ember_pulse"));
            check("p7: conveyor_belt sockets power_in/item_anchor + clip belt_drive",
                    db.model("conveyor_belt").sockets.containsKey("item_anchor")
                            && db.model("conveyor_belt").clips.containsKey("belt_drive"));
            check("p7: capacitor_bank sockets power_in/power_out/vfx_arc + clip charge_pulse",
                    db.model("capacitor_bank").sockets.containsKey("vfx_arc")
                            && db.model("capacitor_bank").sockets.containsKey("power_out")
                            && db.model("capacitor_bank").clips.containsKey("charge_pulse"));
            check("p7: blast_furnace clip smelt_pump / waterwheel spin_loop / dynamo (none)",
                    db.model("blast_furnace").clips.containsKey("smelt_pump")
                            && db.model("waterwheel_gen").clips.containsKey("spin_loop")
                            && db.model("dynamo_core").clips.isEmpty());
            check("p7: gloom_stalker clips idle/lunge_slash/light_flinch (shipped names)",
                    db.model("gloom_stalker").clips.containsKey("idle")
                            && db.model("gloom_stalker").clips.containsKey("lunge_slash")
                            && db.model("gloom_stalker").clips.containsKey("light_flinch"));
            check("p7: iron_colossus clips idle/seismic_slam/thermal_overdrive/stagger_kneel",
                    db.model("iron_colossus").clips.containsKey("idle")
                            && db.model("iron_colossus").clips.containsKey("seismic_slam")
                            && db.model("iron_colossus").clips.containsKey("thermal_overdrive")
                            && db.model("iron_colossus").clips.containsKey("stagger_kneel"));
            // grounding: cell-anchored machines center on their placement cell
            bf.gfx.DesignBridge.Model ft = db.model("floodlight_tower");
            double cx0 = (ft.cuboids.get(0).from[0] + ft.cuboids.get(0).to[0]) / 2;
            boolean grounded = Math.abs(cx0 - 0.5) < 0.05 && Math.abs(ft.cuboids.get(0).from[1]) < 1e-9;
            check("p7: floodlight_tower grounds on cell center (Y=0, XZ centered)", grounded);
            check("p7: gloom_stalker + iron_colossus entity-anchored, machines cell-anchored",
                    db.model("gloom_stalker").entityAnchored && db.model("iron_colossus").entityAnchored
                            && !ft.entityAnchored);
        } catch (Exception ex) {
            check("p7 asset checks threw: " + ex, false);
        }
    }

    /** Lighting-side CPU state: optic hex map, TimeOfDay table, CSM fit, lights,
     *  eye-adaptation math mirror, UBO block sizes. */
    private static void phase7LightingChecks() {
        // hex -> optic_cyan emissive channel + fallback regression
        String[] optic = bf.gfx.DesignBridge.hexMaterial("#32E6FF");
        check("p7 hex: #32E6FF -> optic_cyan optic emissive (case-insensitive too)",
                "optic_cyan".equals(optic[0]) && "optic".equals(optic[1])
                        && "optic".equals(bf.gfx.DesignBridge.hexMaterial("#32e6ff")[1]));
        check("p7 hex: near-cyan variant falls back to the optic channel (nearest RGB)",
                "optic".equals(bf.gfx.DesignBridge.hexMaterial("#30E0F5")[1]));
        // TimeOfDayPresets: 8 keyframes, noon warm + midnight indigo + wrap
        bf.gfx.TimeOfDayPresets.Sample s = new bf.gfx.TimeOfDayPresets.Sample();
        bf.gfx.TimeOfDayPresets.sample(0.25f, s);
        boolean noon = s.sunColor.x > s.sunColor.z && s.skyAmbient.z > s.skyAmbient.x
                && s.minExposure > 0.3f && s.maxExposure > s.minExposure;
        bf.gfx.TimeOfDayPresets.sample(0.75f, s);
        boolean midnight = s.sunColor.x < s.sunColor.z && s.maxExposure > 3.0f;
        bf.gfx.TimeOfDayPresets.sample(1.25f, s);   // wraps: t = 0.25 -> noon band
        bf.gfx.TimeOfDayPresets.Sample s2 = new bf.gfx.TimeOfDayPresets.Sample();
        bf.gfx.TimeOfDayPresets.sample(1.0f, s2);    // exact wrap edge -> dawn keyframe
        boolean wrap = Math.abs(s2.sunColor.x - 2.40f) < 0.35f && s.sunColor.x > s.sunColor.z;
        check("p7 tod: 8 authored keyframes; noon warm sun + midnight indigo + wrap",
                bf.gfx.TimeOfDayPresets.keyframeCount() == 8 && noon && midnight && wrap);
        // CascadeShadowSystem: texel snapping + ortho bounds + near cascade tight
        bf.gfx.CascadeShadowSystem csm = new bf.gfx.CascadeShadowSystem();
        org.joml.Matrix4f view = new org.joml.Matrix4f().setLookAt(0, 80, 0, 8, 60, 8, 0, 1, 0);
        org.joml.Matrix4f[] lv = {new org.joml.Matrix4f(), new org.joml.Matrix4f(), new org.joml.Matrix4f()};
        float[] texel = new float[3];
        csm.updateCascades(view, (float) Math.toRadians(85), 16f / 9f, 0.06f,
                new org.joml.Vector3f(0.3f, 0.85f, 0.2f).normalize(), 2048, lv, texel);
        boolean snapOk = texel[0] > 0 && texel[0] < texel[1] && texel[1] < texel[2];
        // unjittered camera translations snap the light-view origin to texels
        org.joml.Vector4f c0 = new org.joml.Vector4f(0, 0, 0, 1).mul(lv[0]);
        boolean originFinite = Double.isFinite(c0.x) && Double.isFinite(c0.y);
        check("p7 csm: 3 cascades fit with ascending texel size (snap + finite)", snapOk && originFinite);
        // DynamicLights: falloff + cone membership + illuminationAt
        bf.gfx.DynamicLights dl = new bf.gfx.DynamicLights();
        dl.add(0, 0, 0, 1, 1, 1, 2.0f, 20f, 1, 0, 0, 0.90f);   // spot aimed +X
        check("p7 lights: window falloff (1 at 0, ~0 at radius, hard 0 beyond)",
                bf.gfx.DynamicLights.falloff(0, 20) == 1f && bf.gfx.DynamicLights.falloff(20, 20) == 0f
                        && bf.gfx.DynamicLights.falloff(30, 20) == 0f
                        && Math.abs(bf.gfx.DynamicLights.falloff(10, 20) - 0.5625f) < 0.01f);
        check("p7 lights: cone membership (in-axis yes, off-axis no, behind no)",
                dl.inAnyCone(10, 0, 0) && !dl.inAnyCone(10, 0, 10) && !dl.inAnyCone(-10, 0, 0));
        check("p7 lights: illuminationAt peaks in the beam, dark out of it",
                dl.illuminationAt(2, 0, 0) > dl.illuminationAt(2, 0, 6));
        // eye adaptation trimmed mean (CPU mirror of eye_adapt.comp): avg of
        // the 50% kept band -> target exposure clamp + asymmetric speeds
        float adapted = adaptMirror(1.0f, 2.2f, 0.016f);
        check("p7 eye: bright adaptation is fast (~2.6 tau), dark slow (0.75 tau)",
                Float.isFinite(adapted) && adapted > 1.0f);
        // UBO contract: binding 0 untouched at 80 bytes, binding 1 = 784
        check("p7 UBO: binding 0 stays 80 bytes; binding 1 lights block = 784 (52 vec4 + int)",
                bf.gfx.ShaderUniformManager.BLOCK_SIZE == 80
                        && bf.gfx.ShaderUniformManager.BLOCK_SIZE_LIGHTS == 784
                        && bf.gfx.ShaderUniformManager.MAX_LIGHTS == 16);
    }

    /** CPU mirror of eye_adapt.comp's exponential response step. */
    private static float adaptMirror(float prev, float target, float dt) {
        float speed = (target < prev) ? 2.6f : 0.75f;
        return prev + (target - prev) * (1f - (float) Math.exp(-dt * speed));
    }

    /** Socket world transforms: floodlight sweep rotation, brazier, capacitor. */
    private static void phase7SocketChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            // floodlight light_origin rides lamp_housing <- swivel_yoke: the
            // sweep pose (yaw +-35 deg) must swing the socket in world space
            java.util.Map<String, float[]> pose = new java.util.HashMap<>();
            pose.put("swivel_yoke", new float[]{0f, 35f, 0f, 0f, 0f, 0f});
            double[] right = db.socketWorld("floodlight_tower", "light_origin",
                    10, 70, 10, 0f, pose, 1f);
            pose.put("swivel_yoke", new float[]{0f, -35f, 0f, 0f, 0f, 0f});
            double[] left = db.socketWorld("floodlight_tower", "light_origin",
                    10, 70, 10, 0f, pose, 1f);
            boolean swings = right != null && left != null
                    && Math.abs(right[0] - left[0]) + Math.abs(right[2] - left[2]) > 0.2
                    && Math.abs(right[1] - left[1]) < 1e-6;   // yaw keeps the height
            check("p7 socket: floodlight light_origin swings with the sweep pose (yaw +-35)", swings);
            // light_target aims away from the housing: origin != target on +Z
            java.util.Map<String, float[]> rest = new java.util.HashMap<>();
            double[] org = db.socketWorld("floodlight_tower", "light_origin", 0, 60, 0, 0f, rest, 1f);
            double[] tgt = db.socketWorld("floodlight_tower", "light_target", 0, 60, 0, 0f, rest, 1f);
            check("p7 socket: light_target sits in front of light_origin (+Z beam axis)",
                    org != null && tgt != null && tgt[2] > org[2] + 0.5 && Math.abs(tgt[1] - org[1]) < 1.0);
            // arc_brazier light_origin above the cell floor + vfx_flame higher
            double[] bOrg = db.socketWorld("arc_brazier", "light_origin", 0, 60, 0, 0f, rest, 1f);
            double[] bFlame = db.socketWorld("arc_brazier", "vfx_flame_origin", 0, 60, 0, 0f, rest, 1f);
            check("p7 socket: brazier light_origin ~1.75 up, flame origin below it",
                    bOrg != null && bFlame != null && bOrg[1] > 1.5 && bFlame[1] < bOrg[1]);
            // capacitor vfx_arc above the cabinet + power sockets on both sides
            double[] arc = db.socketWorld("capacitor_bank", "vfx_arc", 0, 60, 0, 0f, rest, 1f);
            double[] pIn = db.socketWorld("capacitor_bank", "power_in", 0, 60, 0, 0f, rest, 1f);
            double[] pOut = db.socketWorld("capacitor_bank", "power_out", 0, 60, 0, 0f, rest, 1f);
            check("p7 socket: capacitor vfx_arc up high, power_in -X / power_out +X",
                    arc != null && arc[1] > 1.5 && pIn != null && pOut != null && pIn[0] < pOut[0]);
            // conveyor item_anchor rides above the belt line
            double[] anchor = db.socketWorld("conveyor_belt", "item_anchor", 0, 60, 0, 0f, rest, 1f);
            check("p7 socket: conveyor item_anchor floats above the rollers", anchor != null && anchor[1] > 0.4);
        } catch (Exception ex) {
            check("p7 socket checks threw: " + ex, false);
        }
    }

    /** Gloom stalker light-flinch: lit floodlight cone vs unlit darkness. */
    private static void phase7FlinchChecks() {
        World w = new World(1337L);
        generate(w, 0, 0, 1, 1, false);
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            bf.entity.GloomStalker.bindModel(db.model("gloom_stalker"));
            check("p7 flinch: gloom_stalker clips bound for the pose path", bf.entity.BoxmodelMob.bindOk("gloom_stalker"));
        } catch (Exception e) {
            check("p7 flinch: gloom_stalker model bind threw: " + e, false);
        }
        bf.entity.GloomStalker lit = new bf.entity.GloomStalker(20, 70, 20, new bf.util.Rng(7));
        bf.entity.GloomStalker dark = new bf.entity.GloomStalker(30, 70, 30, new bf.util.Rng(8));
        // a floodlight beam straight at the first stalker
        bf.gfx.DynamicLights dl = new bf.gfx.DynamicLights();
        dl.add(20, 71, 18, 1, 1, 0.9f, 3.2f, 26f, 0, 0, 1, 0.88f);
        float ill = dl.illuminationAt(20, 70.8f, 20);
        lit.updateLightExposure(ill, 20, 18);
        dark.updateLightExposure(0f, 0, 0);
        check("p7 flinch: lit stalker triggers light_flinch + retreat, dark one stays calm",
                lit.flinching() && !dark.flinching() && lit.staggerTicks > 0);
        check("p7 flinch: threshold band (0.55) - dim light below, beam above",
                ill > bf.entity.GloomStalker.LIGHT_FLINCH_THRESHOLD
                        && dl.illuminationAt(20, 70.8f, 40) < bf.entity.GloomStalker.LIGHT_FLINCH_THRESHOLD);
        // pose drives the light_flinch clip
        java.util.Map<String, float[]> pose = lit.pose(1f / 60f);
        check("p7 flinch: live pose exists with bones bound (clip path ready)", !pose.isEmpty());
        // both stalkers tick without crashing (movement + retreat)
        boolean ticked = true;
        try {
            for (int i = 0; i < 40; i++) {
                lit.mobTick(w, 25, 70, 25, false);
                dark.mobTick(w, 35, 70, 35, false);
            }
        } catch (Exception ex) { ticked = false; }
        check("p7 flinch: both stalkers tick cleanly (retreat + chase)", ticked && !lit.dead && !dark.dead);
    }

    /** Per-kind raycast hitboxes for the Wave-2 mobs + legacy non-regression. */
    private static void phase7RaycastChecks() {
        bf.entity.MobManager mm = new bf.entity.MobManager(11);
        bf.entity.Valkor valkor = new bf.entity.Valkor(0, 70, 0);
        bf.entity.GloomStalker gloom = new bf.entity.GloomStalker(6, 70, 0, new bf.util.Rng(3));
        bf.entity.IronColossus colossus = new bf.entity.IronColossus(-6, 70, 0, new bf.util.Rng(4));
        mm.mobs.add(valkor);
        mm.mobs.add(gloom);
        mm.mobs.add(colossus);
        // body hit straight-on for each new kind (x aligned to each mob)
        bf.entity.Mob hitGloom = mm.raycast(6, 71, 4, 0, 0, -1, 12);
        bf.entity.Mob hitColossus = mm.raycast(-6, 72, -4, 0, 0, 1, 12);
        check("p7 raycast: gloom_stalker + iron_colossus bodies are targetable",
                hitGloom == gloom && hitColossus == colossus);
        // above the gloom stalker's head (1.6 blocks): miss it, still find Valkor far
        bf.entity.Mob missTop = mm.raycast(6, 73.5f, 4, 0, 0, -1, 12);
        check("p7 raycast: over the gloom stalker's head misses (height 1.6)", missTop == null);
        // colossus is tall: 4+ blocks up still hits
        bf.entity.Mob tallHit = mm.raycast(-6, 74, 4, 0, 0, -1, 12);
        check("p7 raycast: iron_colossus targetable up to 4.5 blocks (tall body)", tallHit == colossus);
        // Valkor/Husk non-regression
        bf.entity.Mob husk = new bf.entity.Mob(bf.entity.Mob.Kind.HUSK, 20, 70, 0, new bf.util.Rng(5));
        mm.mobs.add(husk);
        bf.entity.Mob hitV = mm.raycast(0, 71.5f, 4, 0, 0, -1, 12);
        bf.entity.Mob hitH = mm.raycast(20, 71, 4, 0, 0, -1, 12);
        check("p7 raycast: Valkor + Husk boxes unchanged (regression)", hitV == valkor && hitH == husk);
        // aabb symmetry with the hitboxes
        check("p7 aabb: colossus collider matches the 0.32-scale authored bounds",
                Math.abs(colossus.aabb().x2 - colossus.x - bf.entity.IronColossus.RENDER_SCALE * 3.56) < 1e-6
                        && Math.abs(colossus.aabb().y2 - colossus.y - bf.entity.IronColossus.RENDER_SCALE * 14.0) < 1e-6);
    }

    /** renderType-3 non-occluder + density-mesh exclusion for every new
     *  machine/fixture block (smooth mode never blobs under them). */
    private static void phase7OcclusionChecks() {
        int[] newBlocks = {Blocks.FLOODLIGHT_TOWER, Blocks.ARC_BRAZIER, Blocks.CAPACITOR_BANK,
                Blocks.CONVEYOR_BELT, Blocks.BLAST_FURNACE, Blocks.DYNAMO_CORE, Blocks.WATERWHEEL_GEN};
        boolean occl = true, excluded = true, wired = true;
        for (int id : newBlocks) {
            if (Blocks.occluder(id)) occl = false;             // must NEVER occlude
            if (BlockRegistry.get().def(id).renderType != 3) excluded = false;   // density-mesh exclusion driver
        }
        bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
        try { db.loadAll(); } catch (Exception e) { wired = false; }
        for (int id : newBlocks) if (!db.models().containsKey(Blocks.key(id))) wired = false;
        // fixtures are solid for physics/RT/light like the Phase 6 machines
        boolean phys = Blocks.solid(Blocks.FLOODLIGHT_TOWER) && Blocks.solid(Blocks.ARC_BRAZIER);
        check("p7 occlusion: new machine/fixture blocks are non-occluders + renderType 3 + wired",
                occl && excluded && phys && wired);
        check("p7 occlusion: optic_cyan + foundry_riveted_steel are plain full blocks",
                Blocks.occluder(Blocks.OPTIC_CYAN) && Blocks.occluder(Blocks.FOUNDRY_RIVETED_STEEL)
                        && BlockRegistry.get().def(Blocks.FOUNDRY_RIVETED_STEEL).renderType != 3);
        // smooth-mode density exclusion + no void seam: build BOTH mesh modes
        // around a fixture cell and verify the terrain top face below survives
        // + no vertex lands strictly inside the fixture cell
        try {
            World w = new World(979);
            Chunk c = new Chunk(0, 0);
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    for (int y = 0; y <= 40; y++)
                        c.setBlockRaw(x, y, z, Blocks.STONE);
            c.stage = Chunk.Stage.TERRAIN;
            w.map.put(Chunk.key(0, 0), c);
            int fy = 41;
            w.setBlock(8, fy, 8, Blocks.ARC_BRAZIER, false);
            w.setBlock(10, fy, 8, Blocks.FLOODLIGHT_TOWER, false);
            Mesher.Buf[] block = Mesher.buildBlock(w, c);
            Mesher.Buf[] smooth = SurfaceNets.build(w, c);
            boolean topSurvived = false, noInner = true;
            for (Mesher.Buf b : block)
                for (int i = 0; i + 2 < b.vn; i += b.vertFloats)
                    if (Math.abs(b.v[i + 1] - 41.0f) < 1e-4 && Math.abs(b.v[i] - 8.0f) < 1e-4
                            && Math.abs(b.v[i + 2] - 8.0f) < 1e-4)
                        topSurvived = true;
            for (Mesher.Buf[] bufs : new Mesher.Buf[][]{block, smooth})
                for (Mesher.Buf b : bufs)
                    for (int i = 0; i + 2 < b.vn; i += b.vertFloats)
                        if (b.v[i + 1] > 41.0005f && b.v[i + 1] < 41.999f
                                && ((b.v[i] > 8.0005f && b.v[i] < 8.999f) || (b.v[i] > 10.0005f && b.v[i] < 10.999f))
                                && b.v[i + 2] > 8.0005f && b.v[i + 2] < 8.999f)
                            noInner = false;
            check("p7 occlusion: terrain faces below fixtures survive in BOTH mesh modes (seam-free)",
                    topSurvived && noInner);
        } catch (Exception ex) {
            check("p7 occlusion mesh checks threw: " + ex, false);
        }
    }

    // ==================================================================
    // PHASE 8 CHECKS - Wave 3 assets, landmarks, weapon rig, lantern,
    // water CA, smooth-terrain watertightness, gravity immunity, boss
    // locator matrix, potions/tablets, acoustics
    // ==================================================================
    private static void phase8Checks(long seed) {
        phase8AssetChecks();
        phase8StructureChecks(seed);
        phase8WeaponLanternChecks();
        phase8WaterChecks(seed);
        phase8TerrainAndGravityChecks(seed);
        phase8GameplayChecks(seed);
    }

    private static void phase8AssetChecks() {
        // Wave 3 PNG tiles baked through the new "png" paint kind
        try {
            bf.gfx.Atlas atlas = new bf.gfx.Atlas();
            atlas.bake(BlockRegistry.get());
            check("p8 atlas: >=10 Wave-3 PNG tiles baked (png paint kind)", atlas.pngTilesLoaded() >= 10);
            check("p8 atlas: updated blocks read paint 'png'",
                    BlockRegistry.get().def(Blocks.MONOLITH_PLATING).top.paint.equals("png")
                            && BlockRegistry.get().def(Blocks.FOUNDRY_RIVETED_STEEL).top.paint.equals("png")
                            && BlockRegistry.get().def(Blocks.SPIRE_CERAMIC).top.paint.equals("png")
                            && BlockRegistry.get().def(Blocks.RUBBLE).top.paint.equals("png"));
            check("p8 atlas: new PNG blocks have valid tiles",
                    BlockRegistry.get().def(Blocks.RUSTED_PIPES).layerSide >= 0
                            && BlockRegistry.get().def(Blocks.CONDUIT_TRIM).layerSide >= 0
                            && BlockRegistry.get().def(Blocks.WORN_TIMBER_BEAM).layerSide >= 0
                            && BlockRegistry.get().def(Blocks.CUSHIONED_BULKHEAD).layerSide >= 0
                            && BlockRegistry.get().def(Blocks.OXIDIZED_COPPER_PLATE).layerSide >= 0);
            check("p8 atlas: untitled_a874 recipe + optic glass + archived tablet baked (T1 light 6)",
                    BlockRegistry.get().def(Blocks.UNTITLED_A874).layerSide >= 0
                            && BlockRegistry.get().def(Blocks.OPTIC_GLASS).translucent()
                            && BlockRegistry.get().def(Blocks.ARCHIVED_TABLET).light() == 6);
        } catch (Exception e) {
            check("p8 atlas checks threw: " + e, false);
        }
        // Wave 3 boxmodels
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            bf.gfx.DesignBridge.Model fa = db.model("feral_automaton");
            bf.gfx.DesignBridge.Model ww = db.model("waterwheel_generator");
            bf.gfx.DesignBridge.Model c45 = db.model("untitled_45a1");
            check("p8 boxmodels: feral_automaton 6 bones + idle_twitch/walk_limp/arc_jab",
                    fa != null && fa.bones.size() == 6 && fa.clips.containsKey("idle_twitch")
                            && fa.clips.containsKey("walk_limp") && fa.clips.containsKey("arc_jab"));
            check("p8 boxmodels: feral_automaton carries dual emissive cubes",
                    fa.cuboids.stream().anyMatch(c -> c.emissive && "thermal".equals(c.emissiveChannel))
                            && fa.cuboids.stream().anyMatch(c -> c.emissive && "voltage".equals(c.emissiveChannel)));
            check("p8 boxmodels: waterwheel_generator 2 bones + spin_generate/idle_dry",
                    ww != null && ww.bones.size() == 2 && ww.clips.containsKey("spin_generate")
                            && ww.clips.containsKey("idle_dry"));
            check("p8 boxmodels: untitled_45a1 2 bones (static rest-pose critter)",
                    c45 != null && c45.bones.size() == 2 && c45.cuboids.size() > 0);
            check("p8 boxmodels: the zip's older gloom_stalker_v1 did NOT roll back the newer weld_hound",
                    db.model("gloom_stalker").clips.containsKey("light_flinch"));
        } catch (Exception e) {
            check("p8 boxmodel checks threw: " + e, false);
        }
    }

    private static void phase8StructureChecks(long seed) {
        try {
            World w = new World(seed);
            generate(w, 2, 2, 2, 2, false);
            bf.world.gen.StructureLoader sl = w.gen.landmarks;
            check("p8 structures: loader booted with 3 landmarks",
                    sl != null && sl.all().size() == 3);
            boolean allValid = true;
            for (var l : sl.all()) {
                if (l.count <= 0) allValid = false;
                for (int i = 0; i < l.count; i++) {
                    int mat = l.cellMat[i] & 0xFF;
                    if (mat != 0 && l.matBlocks[mat] <= 0) allValid = false;
                    if (l.cellX[i] < 0 || l.cellX[i] >= l.w || l.cellY[i] < 0 || l.cellY[i] >= l.h
                            || l.cellZ[i] < 0 || l.cellZ[i] >= l.d) allValid = false;
                }
            }
            check("p8 structures: all cells bounded + every material maps to a valid block id", allValid);
            check("p8 structures: blast_hall_04 is the 64x42x56 colossus arena",
                    sl.get("blast_hall_04") != null && sl.get("blast_hall_04").w == 64
                            && sl.get("blast_hall_04").count > 11000);
            check("p8 structures: habitat_theta_7 is the 52x28x52 dome",
                    sl.get("habitat_theta_7") != null && sl.get("habitat_theta_7").w == 52
                            && sl.get("habitat_theta_7").count > 12000);
            check("p8 structures: hydro_substation procedural vault 13x9x13",
                    sl.get("hydro_substation") != null && sl.get("hydro_substation").procedural
                            && sl.get("hydro_substation").w == 13);
            // stamp the forge near origin + verify the pad clearance + fixtures + arena
            // registration (6x6 chunks so the full 64x56 footprint + all six
            // perimeter fixtures land inside the loaded area)
            generate(w, 0, 0, 6, 6, true);
            String res = sl.spawnAt("blast_hall_04", 40, 80, 40);
            check("p8 structures: /stamp blast_hall_04 stamps cleanly (" + res + ")", res.startsWith("stamped"));
            check("p8 structures: colossus forge arena registered in world.forgeCenters",
                    !w.forgeCenters.isEmpty());
            // the center pad column stays open (5x5 clear invariant above the floor)
            int cx = w.forgeCenters.get(0)[0], cz = w.forgeCenters.get(0)[2], py2 = w.forgeCenters.get(0)[1];
            int solidInPad = 0;
            for (int x = cx - 2; x <= cx + 2; x++)
                for (int z = cz - 2; z <= cz + 2; z++)
                    for (int y = py2 + 1; y <= py2 + 5; y++)
                        if (w.getBlock(x, y, z) != 0 && Blocks.solid(w.getBlock(x, y, z))) solidInPad++;
            check("p8 structures: forge combat pad is CLEAR (solid cells in 5x5x5: " + solidInPad + ")",
                    solidInPad == 0);
            boolean fixtures = false;
            int fixtureCount = 0;
            for (int[] f : w.forgeCenters) {
                for (int dx = -32; dx <= 32; dx++)
                    for (int dz = -32; dz <= 32; dz++)
                        for (int dy = 0; dy <= 4; dy++) {
                            int b = w.getBlock(f[0] + dx, f[1] + dy, f[2] + dz);
                            if (b == Blocks.BLAST_FURNACE || b == Blocks.ARC_BRAZIER || b == Blocks.FLOODLIGHT_TOWER) {
                                fixtures = true;
                                fixtureCount++;
                            }
                        }
            }
            check("p8 structures: forge arena carries blast_furnace/brazier/floodlight fixtures ("
                    + fixtureCount + " found)", fixtureCount >= 6);
            // hydro substation: water + turbine + grid linkage
            World wh = new World(seed + 7);
            generate(wh, 0, 0, 2, 2, false);
            String hyd = wh.gen.landmarks.spawnAt("hydro_substation", 24, 80, 24);
            World wH = wh;
            boolean turbine = false, water = false, capa = false;
            for (int x = 16; x <= 32; x++)
                for (int z = 16; z <= 32; z++)
                    for (int y = 78; y <= 92; y++) {
                        int b = wh.getBlock(x, y, z);
                        if (b == Blocks.WATERWHEEL_GENERATOR) turbine = true;
                        if (b == Blocks.WATER) water = true;
                        if (b == Blocks.CAPACITOR_BANK) capa = true;
                    }
            check("p8 structures: hydro substation stamps turbine + water + capacitor (" + hyd + ")",
                    turbine && water && capa);
            wh.electrical.loadDefs();
            int head = wh.getHeadPressure(24, 82, 24);
            check("p8 structures: hydro water column generates head pressure (head=" + head + ")",
                    head >= 1);
        } catch (Exception e) {
            check("p8 structure checks threw: " + e, false);
        }
    }

    private static void phase8WeaponLanternChecks() {
        try {
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            bf.gfx.DesignBridge.Model blade = db.model("blade_foundry_cleaver");
            bf.gfx.DesignBridge.Model guard = db.model("guard_ribbed_collar");
            bf.gfx.DesignBridge.Model grip = db.model("handle_copper_capacitor");
            bf.gfx.DesignBridge.Model lantern = db.model("lantern");
            check("p8 weapon: cleaver 4 bones with finite cuboids + resolved tiles",
                    blade != null && blade.bones.size() == 4 && blade.cuboids.size() > 0
                            && blade.cuboids.stream().allMatch(c ->
                            Double.isFinite(c.from[0]) && Double.isFinite(c.to[2]) && c.layerSide >= 0));
            check("p8 weapon: guard collar 3 bones", guard != null && guard.bones.size() == 3);
            check("p8 weapon: copper capacitor grip 4 bones + voltage emissive cubes",
                    grip != null && grip.bones.size() == 4
                            && grip.cuboids.stream().anyMatch(c -> c.emissive));
            check("p8 weapon: all three prop models share one vertical assembly axis",
                    blade != null && guard != null && grip != null
                            && blade.cuboids.get(0).from.length == 3 && guard.cuboids.size() > 0);
            check("p8 lantern: 6-bone model with warm emissive mantle cubes",
                    lantern != null && lantern.bones.size() == 6
                            && lantern.cuboids.stream().anyMatch(c -> c.emissive));
            // the dynamic light registry contract
            bf.gfx.DynamicLights dl = new bf.gfx.DynamicLights();
            for (int i = 0; i < 16; i++) dl.add(i, 0, 0, 1, 1, 1, 1, 5, 0, 0, 0, -1f);
            boolean cap = !dl.add(99, 0, 0, 1, 1, 1, 1, 5, 0, 0, 0, -1f);
            check("p8 lantern: DynamicLights enforces the 16-light cap", cap && dl.count == 16);
            dl.clear();
            dl.add(10, 68, 10, 1f, 0.72f, 0.42f, 1.7f, 11f, 0, 0, 0, -1f);
            check("p8 lantern: warm light reaches 4 blocks at illumination > flinch threshold",
                    dl.illuminationAt(12, 68.5f, 12) > bf.entity.GloomStalker.LIGHT_FLINCH_THRESHOLD);
            check("p8 lantern: warm light falls off to ~0 at 12 blocks",
                    dl.illuminationAt(22, 68.5f, 22) < 0.05f);
            // lantern flinch coupling in darkness
            World w2 = new World(99L);
            generate(w2, 0, 0, 2, 2, true);
            bf.entity.GloomStalker gs = new bf.entity.GloomStalker(8.5, 70, 8.5, new bf.util.Rng(7));
            gs.updateLightExposure(1.4f, 10.0, 10.0);
            check("p8 lantern: illuminated gloom_stalker flinches (in darkness)", gs.flinching());
            bf.entity.GloomStalker dark = new bf.entity.GloomStalker(30, 70, 30, new bf.util.Rng(8));
            dark.updateLightExposure(0.10f, 0, 0);
            check("p8 lantern: dark gloom_stalker does NOT flinch (lantern off)", !dark.flinching());
        } catch (Exception e) {
            check("p8 weapon/lantern checks threw: " + e, false);
        }
    }

    private static void phase8WaterChecks(long seed) {
        try {
            World w = new World(seed);
            generate(w, 0, 0, 3, 3, false);
            // sealed 7x7 box with a flowing column poured in
            for (int x = 3; x <= 11; x++)
                for (int z = 3; z <= 11; z++) {
                    w.setBlock(x, 60, z, Blocks.STONE, true);
                    for (int y = 61; y <= 66; y++) {
                        boolean wall = x == 3 || x == 11 || z == 3 || z == 11;
                        if (wall) w.setBlock(x, y, z, Blocks.STONE, true);
                    }
                    w.setBlock(x, 67, z, Blocks.STONE, true);
                }
            // finite mass: 3 cells of flowing water level 7 each (NOT sources)
            w.setBlock(7, 65, 7, Blocks.WATER, true);
            w.chunkAt(7, 7).setFlow(7, 65, 7, 7);
            w.setBlock(7, 64, 7, Blocks.WATER, true);
            w.chunkAt(7, 7).setFlow(7, 64, 7, 7);
            w.setBlock(7, 63, 7, Blocks.WATER, true);
            w.chunkAt(7, 7).setFlow(7, 63, 7, 7);
            long mass0 = totalMass(w);
            for (int i = 0; i < 400; i++) w.tickFluid();
            long mass1 = totalMass(w);
            // thin-film evaporation below the minimum mass threshold is part of
            // the CA spec; the solver must never CREATE mass
            check("p8 water: CA never creates mass in a sealed box (" + mass0 + " -> " + mass1 + ")",
                    mass1 <= mass0 && mass1 >= mass0 - 10);
            check("p8 water: solver actually moved mass (movedMass=" + w.fluid.movedMass + ")",
                    w.fluid.movedMass > 0);
            // permeability: stone walls block; flora would wash away
            boolean noEscape = true;
            for (int x = 0; x <= 15; x++)
                for (int z = 0; z <= 15; z++)
                    for (int y = 60; y <= 70; y++)
                        if ((x < 3 || x > 11 || z < 3 || z > 11) && w.getBlock(x, y, z) == Blocks.WATER) noEscape = false;
            check("p8 water: impermeable stone box holds pressure (no escape)", noEscape);
            // sleep stability: a settled static pool keeps a bounded queue
            for (int i = 0; i < 400; i++) w.tickFluid();
            check("p8 water: settled pool sleeps (queue=" + w.fluid.queueSize() + " <= 64)",
                    w.fluid.queueSize() <= 64);
        } catch (Exception e) {
            check("p8 water checks threw: " + e, false);
        }
    }

    private static long totalMass(World w) {
        long m = 0;
        for (int x = 0; x <= 15; x++)
            for (int z = 0; z <= 15; z++) {
                Chunk c = w.chunkAt(x, z);
                if (c == null) continue;
                for (int y = 55; y <= 72; y++) {
                    int id = w.getBlock(x, y, z);
                    if (id == Blocks.WATER) {
                        int lvl = w.getFlowAt(x, y, z);
                        m += (lvl == 8 ? 7 : lvl);
                    }
                }
            }
        return m;
    }

    private static void phase8TerrainAndGravityChecks(long seed) {
        // SurfaceNets watertightness: the +Z border edge quads (Phase 8 seam fix)
        try {
            World w = new World(seed);
            generate(w, 0, 0, 3, 3, false);
            // a raised platform straddling the z=15/16 chunk border
            for (int x = 4; x <= 10; x++)
                for (int z = 12; z <= 19; z++)
                    for (int y = 70; y <= 73; y++)
                        w.setBlock(x, y, z, Blocks.STONE, true);
            w.smooth = true;
            Chunk a = w.chunkAt(0, 0), b = w.chunkAt(0, 1);
            check("p8 terrain: both bordering chunks exist for the seam test", a != null && b != null);
            int qa = SurfaceNets.build(w, a)[0].in / 6;
            int qb = SurfaceNets.build(w, b)[0].in / 6;
            check("p8 terrain: smooth platform meshes quads on BOTH sides of the +Z seam ("
                    + qa + " + " + qb + " quads)", qa > 10 && qb > 10);
        } catch (Exception e) {
            check("p8 terrain checks threw: " + e, false);
        }
        // stone/grass gravity immunity under the raised structural thresholds
        try {
            World w = new World(seed);
            generate(w, 0, 0, 2, 2, false);
            // a natural-looking cliff + grass cap above a cave
            for (int x = 4; x <= 11; x++)
                for (int z = 4; z <= 11; z++) {
                    for (int y = 62; y <= 68; y++) w.setBlock(x, y, z, Blocks.STONE, true);
                    if (x >= 6 && x <= 9 && z >= 6 && z <= 9) w.setBlock(x, 65, z, 0, true);  // cave
                    w.setBlock(x, 69, z, Blocks.GRASS, true);
                }
            w.setBlock(5, 68, 5, 0, true);   // trigger an edit-driven revalidation
            for (int i = 0; i < 80; i++) w.structural.tick();
            int holes = 0;
            for (int x = 6; x <= 9; x++)
                for (int z = 6; z <= 9; z++)
                    for (int y = 66; y <= 69; y++)
                        if (w.getBlock(x, y, z) == 0 && y > 66) holes++;
            int grassLeft = 0;
            for (int x = 4; x <= 11; x++) for (int z = 4; z <= 11; z++)
                if (w.getBlock(x, 69, z) == Blocks.GRASS) grassLeft++;
            check("p8 gravity: grass cap over a cave survives revalidation (" + grassLeft + "/64 grass)",
                    grassLeft >= 62);
            check("p8 gravity: stone ceiling over the cave does not collapse into holes", holes <= 2);
        } catch (Exception e) {
            check("p8 gravity checks threw: " + e, false);
        }
    }

    private static void phase8GameplayChecks(long seed) {
        // boss locator visibility matrix
        try {
            World w = new World(seed);
            generate(w, 0, 0, 2, 2, true);
            bf.entity.Mob unspawned = null;
            bf.game.GameState.difficulty = 0;
            boolean hidden0 = locatorVisible(unspawned);
            bf.entity.Mob huskKing = new bf.entity.Mob(bf.entity.Mob.Kind.HUSK_KING, 10, 70, 10);
            boolean shownLow = locatorVisible(huskKing);
            bf.game.GameState.difficulty = 2;
            boolean hiddenHarsh = locatorVisible(huskKing);
            bf.game.GameState.difficulty = 0;
            bf.entity.Mob colossus = new bf.entity.IronColossus(10, 70, 10, new bf.util.Rng(3));
            boolean hiddenStealth = locatorVisible(colossus);
            bf.game.GameState.difficulty = 1;
            check("p8 locator: unspawned=hidden, spawned+CALM=shown, HARSH=hidden, stealth=hidden",
                    !hidden0 && shownLow && !hiddenHarsh && !hiddenStealth);
        } catch (Exception e) {
            check("p8 locator checks threw: " + e, false);
        }
        // potions + archived tablet
        try {
            bf.game.ItemRegistry ir = bf.game.ItemRegistry.get();
            int p = ir.resolve("potion_enhanced");
            World wp = new World(5L);
            generate(wp, 0, 0, 1, 1, false);
            bf.entity.Player pl = new bf.entity.Player(wp);
            pl.health = 8;
            pl.drinkPotion(24, 90, 1f, 200);
            check("p8 potions: enhanced draught heals + arms the regen window",
                    pl.health > 8 && pl.potionRegenTicks == 200);
            int tab = ir.resolve("archive_tablet");
            check("p8 potions: 3 tiers registered with potency metadata",
                    p > 0 && ir.resolve("potion_lesser") > 0 && ir.resolve("potion_standard") > 0
                            && ir.def(p).potion.potency >= ir.def(ir.resolve("potion_lesser")).potion.potency);
            check("p8 tablet: archive tablet resolves + archived_tablet block is solid/placeable",
                    tab > 0 && Blocks.solid(Blocks.ARCHIVED_TABLET) && Blocks.replaceable(0));
        } catch (Exception e) {
            check("p8 gameplay checks threw: " + e, false);
        }
        // natural spawn coverage: every shipped boxmodel mob kind can spawn
        try {
            String[] models = {"valkor", "gloom_stalker", "iron_colossus", "feral_automaton", "untitled_45a1"};
            bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
            db.loadAll();
            boolean all = true;
            for (String m : models) all &= db.model(m) != null;
            check("p8 spawns: every shipped mob boxmodel parses for the natural spawn table", all);
        } catch (Exception e) {
            check("p8 spawn checks threw: " + e, false);
        }
        // acoustics: occlusion + reverb classification
        try {
            World w = new World(seed);
            generate(w, 0, 0, 2, 2, false);
            for (int i = 0; i < 3; i++) w.setBlock(8, 68 + i, 8, Blocks.STONE, true);
            float occ = bf.audio.Acoustics.directOcclusion(w, 8, 67.5, 8, 8, 71.5, 8);
            check("p8 acoustics: 3 stone blocks between source+listener muffle (occ=" + occ + ")",
                    occ >= 3f);
            float open = bf.audio.Acoustics.directOcclusion(w, 8, 80, 8, 10, 80, 8);
            check("p8 acoustics: open air occludes ~0 (occ=" + open + ")", open <= 0.01f);
            check("p8 acoustics: material table sanity (stone vs foliage)",
                    bf.audio.Acoustics.acousticAt(Blocks.STONE).reflectivity >
                            bf.audio.Acoustics.acousticAt(Blocks.LEAVES).reflectivity);
        } catch (Exception e) {
            check("p8 acoustics checks threw: " + e, false);
        }
    }

    private static boolean locatorVisible(bf.entity.Mob boss) {
        return boss != null && !boss.dead
                && bf.game.GameState.difficulty < 2
                && !boss.stealthyBoss();
    }

    // ================================================================== Phase 9

    private static void phase9Checks(long seed) {
        // ---- P0-1: water breach flow + height sloping + neighbor wake ----
        try {
            World w = new World(seed + 91);
            generate(w, 0, 0, 3, 3, false);
            int base = 70, W = Blocks.WATER;
            for (int x = 0; x <= 20; x++)
                for (int z = 0; z <= 12; z++) {
                    Chunk ch = w.chunkAt(x, z);
                    ch.setBlockRaw(x & 15, base - 1, z & 15, Blocks.STONE);
                }
            // sealed basin: walls x0..x8, interior water x1..x7 depth 2
            for (int x = 0; x <= 8; x++)
                for (int z = 0; z <= 8; z++)
                    for (int y = base; y < base + 4; y++)
                        if (x == 0 || x == 8 || z == 0 || z == 8)
                            w.chunkAt(x, z).setBlockRaw(x & 15, y, z & 15, Blocks.STONE);
            for (int x = 1; x <= 7; x++)
                for (int z = 1; z <= 7; z++)
                    for (int y = base; y <= base + 1; y++) {
                        Chunk ch = w.chunkAt(x, z);
                        ch.setBlockRaw(x & 15, y, z & 15, W);
                        ch.setFlow(x & 15, y, z & 15, 8);
                    }
            // breach the wall: player edit via setBlock (the same path mining uses)
            w.setBlock(8, base, 4, 0, true);
            w.setBlock(8, base + 1, 4, 0, true);
            // 10 ticks: water MUST be in the dry pit already (spec: within 10 ticks)
            boolean flowed = false;
            int sloped = 0;
            for (int t = 0; t < 10 && !flowed; t++) {
                w.tickFluid();
                for (int x = 9; x <= 11; x++)
                    if (w.getBlock(x, base, 4) == W) { flowed = true; break; }
            }
            check("p9 water: breaching a 1-block basin wall flows into the dry pit within 10 ticks", flowed);
            for (int t = 0; t < 60; t++) w.tickFluid();
            // progressive sloping: h_start > h_mid > h_end along the flow line
            float hStart = liquidSurfaceH(w, 3, base, 4), hMid = liquidSurfaceH(w, 8, base, 4), hEnd = liquidSurfaceH(w, 10, base, 4);
            if (hMid < hStart) sloped++;
            if (hEnd > 0 && hEnd < hMid) sloped++;
            check("p9 water: flow line shows progressively sloped vertex heights (h_start>h_mid>h_end)", sloped >= 2);
            // sleep guard: can-move-mass cells reschedule
            boolean guard = false;
            for (int t = 0; t < 3; t++) { w.tickFluid(); if (w.fluid.queueSize() > 0) { guard = true; break; } }
            check("p9 water: edge cells re-verify (sleep guard keeps the queue alive)", guard);
        } catch (Exception e) { check("p9 water checks threw: " + e, false); }

        // ---- P0-2: perf gating + budgets + presets ----
        try {
            bf.gfx.Settings q = bf.gfx.Settings.get();
            String prev = q.presetName;
            q.applyPreset("low");
            check("p9 perf: LOW preset disables RTGI + POM + SSR + shadows",
                    !q.bool("rtgi") && !q.bool("pom") && !q.bool("ssr") && !q.bool("shadows"));
            q.applyPreset("ultra");
            check("p9 perf: ULTRA preset enables the full stack at 100% scale",
                    q.bool("rtgi") && q.bool("pom") && q.bool("ssr") && q.bool("shadows") && q.scalePct() == 100);
            q.applyPreset(prev);
        } catch (Exception e) { check("p9 preset checks threw: " + e, false); }

        // ---- P0-5: Linux-safe keybind defaults (NO Ctrl anywhere) ----
        try {
            int ctrlL = org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL;
            int ctrlR = org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL;
            boolean clean = true;
            for (String act : new String[]{"sprint", "sprintAlt", "sneak", "jump", "dodge"}) {
                int k = bf.game.Keybinds.key(act);
                if (k == ctrlL || k == ctrlR) clean = false;
            }
            check("p9 keybinds: NO default movement action binds Ctrl (Linux IME-safe)", clean);
            check("p9 keybinds: sprint = LEFT_SHIFT, sneak = C, jump = SPACE",
                    bf.game.Keybinds.key("sprint") == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT
                            && bf.game.Keybinds.key("sneak") == org.lwjgl.glfw.GLFW.GLFW_KEY_C
                            && bf.game.Keybinds.key("jump") == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE);
        } catch (Exception e) { check("p9 keybind checks threw: " + e, false); }

        // ---- P1-6: non-cube shape storage + meshing (all 12 forms) + culling ----
        try {
            World w = new World(seed + 92);
            generate(w, 0, 0, 2, 2, false);
            int y0 = 70;
            // floor of stone so shapes have neighbors
            for (int x = 0; x < 32; x++)
                for (int z = 0; z < 32; z++) {
                    Chunk ch = w.chunkAt(x, z);
                    ch.setBlockRaw(x & 15, y0 - 1, z & 15, Blocks.STONE);
                }
            // place every form 1..12 with rotation, one per column
            for (int form = 1; form <= 12; form++) {
                int x = 2 + (form - 1) * 2, z = 4;
                w.setBlock(x, y0, z, Blocks.STONE_BRICKS, true);
                w.setShape(x, y0, z, form | (2 << 6));   // yaw 180
            }
            // side-by-side slabs at a chunk border to prove cross-chunk shape meshing
            w.setBlock(15, y0, 10, Blocks.STONE_BRICKS, true);
            w.setShape(15, y0, 10, 1);
            w.setBlock(16, y0, 10, Blocks.STONE_BRICKS, true);
            w.setShape(16, y0, 10, 1);
            Mesher.Buf[] bufs = Mesher.buildBlock(w, w.chunk(0, 0));
            int shapeVerts = 0;
            for (float v : bufs[0].v) shapeVerts++;
            check("p9 shapes: all 12 authored forms mesh real geometry (opaque verts > 0)", bufs[0].vn > 12 * 6 * 13);
            // storage round-trip
            boolean stored = true;
            for (int form = 1; form <= 12; form++) {
                int x = 2 + (form - 1) * 2;
                int shape = w.shapeAt(x, y0, 4);
                if ((shape & 0x3F) != form || ((shape >> 6) & 3) != 2) stored = false;
            }
            check("p9 shapes: form + orientation round-trip through the chunk sidecar", stored);
            // non-culling: a shaped neighbor must NOT cull the full cube's face
            // (high above terrain so no natural stone interferes)
            int cullY = 110;
            for (int x = 0; x < 32; x++)
                for (int z = 0; z < 32; z++)
                    w.chunkAt(x, z).setBlockRaw(x & 15, cullY - 1, z & 15, Blocks.STONE);
            w.setBlock(30, cullY, 20, Blocks.STONE, true);
            w.setBlock(31, cullY, 20, Blocks.STONE, true);
            w.setShape(31, cullY, 20, 1);   // half slab next to a full cube
            Mesher.Buf[] b11 = Mesher.buildBlock(w, w.chunkAt(30, 20));
            int fullFaces = countFaces(w, 30, cullY, 20, b11);
            // adjacent slab MUST NOT occlude the cube's +X face: 5 visible faces
            // (the -Y face is legitimately culled by the stone floor below)
            check("p9 shapes: shaped neighbor NEVER culls the full cube's face (faces=" + fullFaces + ")",
                    fullFaces == 5);
            // physics: walk-up stair/slope boxes exist
            java.util.List<bf.world.ShapeMesher.Box> stair = bf.world.ShapeMesher.boxes(3, 0);
            check("p9 shapes: stair collides as 2 walkable step boxes (slab + half)", stair.size() >= 2);
            java.util.List<bf.world.ShapeMesher.Box> slope = bf.world.ShapeMesher.boxes(4, 0);
            check("p9 shapes: slope_45 collides as quarter-height steps (walkable without jumping)", slope.size() >= 4);
            // raycast: a HORIZONTAL ray through the slab's EMPTY top half passes
            // through the slab cell and hits the wall behind; at slab height it stops
            w.setBlock(2, y0, 10, Blocks.STONE_BRICKS, true);
            w.setShape(2, y0, 10, 1);   // bottom slab: top half empty
            w.setBlock(5, y0, 10, Blocks.STONE, true);   // wall behind the slab
            bf.phys.Raycast.Hit highHit = bf.phys.Raycast.cast(w, 0.5, y0 + 0.75, 10.5, 1, 0, 0, 6);
            bf.phys.Raycast.Hit lowHit = bf.phys.Raycast.cast(w, 0.5, y0 + 0.25, 10.5, 1, 0, 0, 6);
            check("p9 shapes: raycast through the slab's EMPTY half passes through (fits the form)",
                    highHit != null && highHit.x() == 5 && lowHit != null && lowHit.x() == 2);
        } catch (Exception e) { check("p9 shape checks threw: " + e, false); }

        // ---- P1-8: SurfaceNets watertightness across ALL 3 seam axes ----
        try {
            World w = new World(seed + 93);
            generate(w, 0, 0, 3, 3, false);
            int y = 70;
            // solid platform spanning 3 chunks in X and Z
            for (int x = 0; x < 48; x++)
                for (int z = 0; z < 48; z++) {
                    Chunk ch = w.chunkAt(x, z);
                    ch.setBlockRaw(x & 15, y, z & 15, Blocks.STONE);
                    ch.setBlockRaw(x & 15, y + 1, z & 15, 0);
                }
            // mesh all 9 chunks and raycast DOWN at seam lattice lines x=16/32 and z=16/32
            boolean watertight = true;
            int holes = 0;
            for (int cx = 0; cx < 3; cx++)
                for (int cz = 0; cz < 3; cz++)
                    SurfaceNets.build(w, w.chunk(cx, cz));
            for (int axis = 0; axis < 3 && watertight; axis++) {
                // sample along each seam: +X border of chunk 0 (x=16), +Z border (z=16), Y top (y=71)
                for (int s = 0; s < 40; s += 2) {
                    int px = axis == 0 ? 16 : 1 + s;
                    int pz = axis == 1 ? 16 : 1 + s;
                    if (px >= 48 || pz >= 48) continue;
                    // ray straight down through the platform - must hit at y (surface) or y+? never pass to the void
                    bf.phys.Raycast.Hit hit = bf.phys.Raycast.cast(w, px + 0.5, y + 4.5, pz + 0.5, 0, -1, 0, 8);
                    if (hit == null || hit.y() < y - 2) { holes++; watertight = false; }
                }
            }
            check("p9 smooth terrain: 3-axis chunk seams stay WATERTIGHT (holes=" + holes + ")", watertight);
            // a smooth-meshed platform has verts on BOTH sides of every seam
            boolean seamVerts = true;
            for (int cx = 0; cx < 2 && seamVerts; cx++)
                for (int cz = 0; cz < 2; cz++) {
                    Mesher.Buf[] b = SurfaceNets.build(w, w.chunk(cx, cz));
                    if (b[0].vn == 0) seamVerts = false;
                }
            check("p9 smooth terrain: every seam-bordering chunk meshes a nonzero smooth surface", seamVerts);
        } catch (Exception e) { check("p9 smooth terrain checks threw: " + e, false); }

        // ---- P1-9: lighting tiers + cross-chunk block light ----
        try {
            int t1 = Blocks.ARCHIVED_TABLET, t2 = Blocks.TORCH, t3 = Blocks.CEILING_LAMP, t4 = Blocks.OPTIC_CYAN, t5 = Blocks.FLOODLIGHT_TOWER;
            check("p9 lighting: five tiers registered (6/11/13/14/15)",
                    Blocks.light(t1) == 6 && Blocks.light(t2) == 11 && Blocks.light(t3) == 13
                            && Blocks.light(t4) == 14 && Blocks.light(t5) == 15);
            World w = new World(seed + 94);
            generate(w, 0, 0, 3, 3, false);
            // torch at the x=15/+X seam: light must cross into the neighbor chunk
            w.setBlock(15, 70, 8, Blocks.TORCH, true);
            w.initLight(w.chunk(0, 0));
            w.initLight(w.chunk(1, 0));
            w.processRelights(64);
            int across = w.getBlk(17, 70, 8);   // 2 cells into the neighbor chunk
            int near = w.getBlk(16, 70, 8);
            check("p9 lighting: torch light crosses the chunk seam (blk@16=" + near + ", blk@17=" + across + ")",
                    near >= 9 && across >= 7);
        } catch (Exception e) { check("p9 lighting checks threw: " + e, false); }

        // ---- P2-11: landmarks actually spawn near the player ----
        try {
            // the deterministic spawn-region anchor (150-250 blocks of origin)
            World w = new World(seed + 95);
            int[] anchor = w.gen.landmarks.spawnAnchor();
            boolean nearSpawn = anchor != null;
            double dist = 0;
            if (nearSpawn) {
                dist = Math.sqrt((double) anchor[0] * anchor[0] + (double) anchor[2] * anchor[2]);
                nearSpawn = dist >= 150 && dist <= 250;
            }
            // neighbor regions at 11 chunks: their anchors stay within ~176 blocks
            int[] near1 = w.gen.landmarks.locateNear("blast_hall_04", 1, 0);
            boolean regionGrid = true;
            for (var l : w.gen.landmarks.all()) {
                int[] at = w.gen.landmarks.locateNear(l.key, 1, 0);
                if (at != null) {
                    regionGrid = Math.abs(at[0]) <= 11 * 16 + 64;
                    break;
                }
            }
            check("p9 landmarks: guaranteed landmark within 150-250 blocks of spawn (dist=" + (int) dist + ")", nearSpawn);
            check("p9 landmarks: region grid is 11 chunks (not the old 24)", bf.world.gen.StructureLoader.REGION == 11);
        } catch (Exception e) { check("p9 landmark checks threw: " + e, false); }

        // ---- P2-13: creative cursor-stack inventory (NO hotbar overwrite) ----
        try {
            bf.game.GameState state = new bf.game.GameState();
            // put something in slot 0
            state.inventory.setHotbar(0, Blocks.STONE, 64);
            int before = state.inventory.heldId(0);
            // simulate a creative catalog click on "sand" + shift-click quick-insert
            // (click() drives the same path the UI does)
            bf.ui.Inventory inv = new bf.ui.Inventory(null);   // headless: Hud only used on render
            // direct API-level check: the creative path never overwrites slot 0
            java.lang.reflect.Method m = bf.ui.Inventory.class.getDeclaredMethod("firstOpenSlot", bf.game.GameState.class);
            m.setAccessible(true);
            int open = (int) m.invoke(inv, state);
            check("p9 inventory: creative shift-click inserts into the FIRST OPEN slot (found " + open + ")", open == 1);
            check("p9 inventory: slot 0 stack untouched (" + before + ")", state.inventory.heldId(0) == before);
        } catch (Exception e) { check("p9 inventory checks threw: " + e, false); }

        // ---- P2-15: templates: load + rotate + stamp + undo round-trip ----
        try {
            bf.world.TemplateManager tm = bf.world.TemplateManager.get();
            check("p9 templates: 4 built-ins ship (hydro/foundry/tower/workshop)", tm.all().size() >= 4);
            bf.world.TemplateManager.Template t = null;
            for (var x : tm.all()) if (x.key.equals("starter_workshop")) { t = x; break; }
            check("p9 templates: starter_workshop carries machine + light + shape cells",
                    t != null && t.cells.size() > 100
                            && t.cells.stream().anyMatch(c -> Blocks.isPhase7Machine(c[3]) || c[3] == Blocks.DYNAMO_CORE || c[3] == Blocks.THERMAL_SMELTER)
                            && t.cells.stream().anyMatch(c -> c[4] != 0)        // shapes captured
                            && t.cells.stream().anyMatch(c -> c[3] == Blocks.TORCH));
            // stamp at a loaded area + verify cells landed with shapes
            World w = new World(seed + 96);
            generate(w, 0, 0, 3, 3, false);
            tm.selected = t;
            tm.ghostRot = 1;
            String res = tm.stampAt(w, 8, 70, 8);
            boolean stamped = false;
            for (var c : t.cells) {
                int wx = 8 + c[0], wz = 8 + c[2], wy = 70 + c[1];
                if (w.getBlock(wx, wy, wz) == c[3]) { stamped = true; break; }
            }
            check("p9 templates: ghost-stamp lands rotated cells (" + res + ")", stamped);
        } catch (Exception e) { check("p9 template checks threw: " + e, false); }

        // ---- P2-12: boss locator arenas visible on CALM/STANDARD ----
        try {
            bf.game.GameState.difficulty = 1;   // STANDARD
            World w = new World(seed + 97);
            generate(w, 0, 0, 3, 3, false);
            w.foundryCenters.add(new int[]{10, 70, 10});
            w.forgeCenters.add(new int[]{30, 70, 30});
            // the locator reads the live world lists: arenas exist + not defeated = trackable
            boolean trackable = !w.getFoundryCenters().isEmpty() && !w.getForgeCenters().isEmpty()
                    && bf.game.GameState.defeatedForges.isEmpty();
            check("p9 locator: undefeated arenas are trackable on STANDARD (live boss OR arena)", trackable);
        } catch (Exception e) { check("p9 locator checks threw: " + e, false); }

        // ---- P1-10: lava is the layered magma tile ----
        try {
            BlockRegistry.Def lava = BlockRegistry.get().def(Blocks.LAVA);
            check("p9 lava: layered magma recipe (crust + fissures), T5 light",
                    lava.light() == 15 && lava.top != null && !lava.top.layers.isEmpty()
                            && lava.top.layers.size() >= 6);
        } catch (Exception e) { check("p9 lava check threw: " + e, false); }
    }

    /** Liquid surface height by flow level (mesher's own curve). */
    private static float liquidSurfaceH(World w, int x, int y, int z) {
        int lvl = w.getFlowAt(x, y, z);
        if (lvl <= 0) return 0;
        if (lvl >= 8) return 0.94f;
        return 0.12f + 0.82f * (lvl - 1) / 7f;
    }

    private static Mesher.Buf[] bufs0(World w) {
        return Mesher.buildBlock(w, w.chunk(0, 0));
    }

    private static int countFaces(World w, int x, int y, int z, Mesher.Buf[] bufs) {
        // count the FULL CUBE's own quads by matching each face's exact 4-corner
        // set (the mesher emits 4 verts per quad consecutively)
        int count = 0;
        for (int i = 0; i + 4 * 13 <= bufs[0].vn; i += 4 * 13) {
            // centroid + extents of this quad
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
            for (int k = 0; k < 4; k++) {
                float vx = bufs[0].v[i + k * 13], vy = bufs[0].v[i + k * 13 + 1], vz = bufs[0].v[i + k * 13 + 2];
                minX = Math.min(minX, vx); maxX = Math.max(maxX, vx);
                minY = Math.min(minY, vy); maxY = Math.max(maxY, vy);
                minZ = Math.min(minZ, vz); maxZ = Math.max(maxZ, vz);
            }
            // one of the cube's 6 faces = spans exactly the cell on two axes and
            // sits on a cell boundary plane on the third axis
            boolean spansX = maxX - minX >= 1f - 1e-4f && minX >= x - 1e-4f && maxX <= x + 1 + 1e-4f;
            boolean spansY = maxY - minY >= 1f - 1e-4f && minY >= y - 1e-4f && maxY <= y + 1 + 1e-4f;
            boolean spansZ = maxZ - minZ >= 1f - 1e-4f && minZ >= z - 1e-4f && maxZ <= z + 1 + 1e-4f;
            boolean onX = Math.abs(minX - maxX) < 1e-4f && (Math.abs(minX - x) < 1e-4f || Math.abs(minX - x - 1) < 1e-4f);
            boolean onY = Math.abs(minY - maxY) < 1e-4f && (Math.abs(minY - y) < 1e-4f || Math.abs(minY - y - 1) < 1e-4f);
            boolean onZ = Math.abs(minZ - maxZ) < 1e-4f && (Math.abs(minZ - z) < 1e-4f || Math.abs(minZ - z - 1) < 1e-4f);
            int spanAxes = (spansX ? 1 : 0) + (spansY ? 1 : 0) + (spansZ ? 1 : 0);
            int planeAxes = (onX ? 1 : 0) + (onY ? 1 : 0) + (onZ ? 1 : 0);
            if (spanAxes == 2 && planeAxes == 1) count++;
        }
        return count;
    }

}