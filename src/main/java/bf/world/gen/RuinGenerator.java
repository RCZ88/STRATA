package bf.world.gen;

import bf.game.Blocks;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * STRATA Phase 3C: physics-verified procedural ruin & dungeon engine (v3.0 §7).
 *
 * Templates are data-driven JSON in src/main/resources/ruins/*.json (palette,
 * footprint, biomes, per-chunk chance, loot table, lore vignette). Geometry is
 * built by five archetype builders parameterized by the template.
 *
 * The two hard rules of the ruin engine:
 *  1. FOUNDATION EXTRUSION - before a ruin stamps anything, every footprint
 *     column casts load-bearing stone columns down to solid ground, so no
 *     structure ever floats over cliffs or rivers.
 *  2. PRE-BAKE STRUCTURAL VALIDATION - during WorldGen decoration the finished
 *     ruin is stress-checked by the StructuralSystem and every overloaded span
 *     crumbles into rubble BEFORE the chunk reaches Stage.DECORATED: no
 *     chunk-load collapse storms, ever.
 *
 * Multi-chunk ruins (meso/macro) stamp per-chunk intersections deterministically
 * from a region Rng, exactly like the WorldGen Building system.
 */
public final class RuinGenerator {

    public static final class Template {
        public String id, name, tier;
        public float chance;
        public String[] biomes;
        public int[] size;             // [w, h, d] footprint
        public Map<String, String> palette = new HashMap<>();
        public String lore = "";
        public List<Loot> loot = new ArrayList<>();
        public float damage = 0.3f;
        public boolean skirt;          // Phase 5C: rubble transition ring at the wall/terrain seam

        public static final class Loot { public String item; public int count; }
    }

    private final WorldGen gen;
    private final World world;
    private final List<Template> templates = new ArrayList<>();
    private long stampCount, crumbledCells, foundationCells;

    public RuinGenerator(World world, WorldGen gen) {
        this.world = world;
        this.gen = gen;
        loadTemplates();
    }

    private void loadTemplates() {
        String[] files = {
                "vanguard_stasis_pod", "lattice_relay_pylon", "stone_aqueduct",
                "collapsed_smelter_hall", "cold_forge_monolith", "cold_forge_foundry"};
        Gson gson = new Gson();
        for (String f : files) {
            try (InputStream in = RuinGenerator.class.getResourceAsStream("/ruins/" + f + ".json")) {
                if (in == null) { System.err.println("[ruins] missing template " + f); continue; }
                templates.add(gson.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), Template.class));
            } catch (Exception e) {
                System.err.println("[ruins] template " + f + " failed: " + e);
            }
        }
        System.out.println("[ruins] " + templates.size() + " templates loaded");
    }

    public List<Template> all() { return templates; }
    public long stampCount() { return stampCount; }
    public long crumbledCells() { return crumbledCells; }
    public long foundationCells() { return foundationCells; }

    public Template template(String id) {
        for (Template t : templates) if (t.id.equals(id)) return t;
        return null;
    }

    // ------------------------------------------------------------------ per-chunk stamping

    /** Called from WorldGen.decorate AFTER regular features: rolls each template
     *  deterministically per chunk and stamps the intersection with this chunk. */
    public void stampForChunk(Chunk c, Rng r) {
        int bx = c.cx * 16, bz = c.cz * 16;
        for (Template t : templates) {
            if (r.nextFloat() >= t.chance) continue;
            int biome = c.biomeAt(8, 8);
            if (!biomeAllowed(t, WorldGen.name(biome))) continue;
            // deterministic anchor for multi-chunk ruins: the NW corner of the footprint
            int anchorX = bx + r.nextInt(Math.max(1, 17 - Math.min(16, t.size[0])));
            int anchorZ = bz + r.nextInt(Math.max(1, 17 - Math.min(16, t.size[2])));
            int anchorY = Math.max(WorldGen.SEA + 2, Math.min(Chunk.SY - t.size[1] - 2, gen.heightAt(anchorX + t.size[0] / 2, anchorZ + t.size[2] / 2) + 1));
            stampIntersection(t, c, anchorX, anchorY, anchorZ, r);
        }
    }

    /** QA command: force a specific ruin at the player position. */
    public String spawnAt(String id, int ax, int ay, int az) {
        Template t = template(id);
        if (t == null) return "unknown ruin id (try /ruin list)";
        Chunk c = world.chunkAt(ax, az);
        if (c == null) return "chunk not loaded";
        Rng r = Rng.seed2(world.seed, 0x2EED, ax, az);
        stampIntersection(t, c, ax - t.size[0] / 2, ay, az - t.size[2] / 2, r);
        return "stamped " + t.name + " at " + ax + "," + ay + "," + az;
    }

    private boolean biomeAllowed(Template t, String biome) {
        for (String b : t.biomes) if (b.equalsIgnoreCase(biome)) return true;
        return false;
    }

    /** Stamps the part of the ruin that intersects chunk c, with foundation
     *  extrusion + pre-bake structural validation. */
    private void stampIntersection(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        stampCount++;
        int bx = c.cx * 16, bz = c.cz * 16;
        int w = t.size[0], d = t.size[2];
        int x0 = Math.max(ax, bx), x1 = Math.min(ax + w - 1, bx + 15);
        int z0 = Math.max(az, bz), z1 = Math.min(az + d - 1, bz + 15);
        if (x0 > x1 || z0 > z1) return;

        // foundation extrusion covers the FULL footprint columns owned by this chunk
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                int lx = x - bx, lz = z - bz;
                int ground = gen.heightAt(x, z);
                int baseY = Math.max(WorldGen.SEA, ground);
                for (int y = Math.min(baseY, ay - 1); y > 0; y--) {
                    int cur = c.getBlock(lx, y, lz);
                    if (cur != 0 && Blocks.solid(cur) && !Blocks.liquid(cur)) break;
                    c.setBlockRaw(lx, y, lz, Blocks.SMOOTH_STONE);
                    foundationCells++;
                }
            }

        switch (t.id) {
            case "vanguard_stasis_pod" -> stampPod(t, c, ax, ay, az, r);
            case "lattice_relay_pylon" -> stampPylon(t, c, ax, ay, az, r);
            case "stone_aqueduct" -> stampAqueduct(t, c, ax, ay, az, r);
            case "collapsed_smelter_hall" -> stampSmelter(t, c, ax, ay, az, r);
            case "cold_forge_monolith" -> stampMonolith(t, c, ax, ay, az, r);
            case "cold_forge_foundry" -> stampFoundry(t, c, ax, ay, az, r);
            default -> stampGenericShell(t, c, ax, ay, az, r);
        }

        // Phase 7: foundry halls + smelter interiors light themselves - an
        // ARC BRAZIER keeps the interior warm and readable, and big rooms also
        // carry a FLOODLIGHT TOWER on the perimeter (its sweeping beam + socket
        // light make the ruin interior a Phase 7 screenshot subject). Fixtures
        // NEVER touch the 5x5 boss pad (it must stay clear for Valkor).
        if (t.id.equals("cold_forge_foundry") || t.id.equals("collapsed_smelter_hall")) {
            // brazier: mid-edge cell off the center pad
            stampFixture(c, ax + w / 2 + 3, ay + 1, az + d / 2, Blocks.ARC_BRAZIER);
            if (w >= 8 && d >= 8)
                stampFixture(c, ax + 1, ay + 1, az + d - 2, Blocks.FLOODLIGHT_TOWER);
        }

        // Phase 5C: smooth-to-voxel transition kit - a rubble skirt ring where
        // the ruin walls meet terrain + scattered embedded fragments nearby
        rubbleSkirt(t, c, x0, x1, z0, z1, r);

        // noFeature: keep flora from punching through ruin floors
        for (int lx = Math.max(0, x0 - bx); lx <= Math.min(15, x1 - bx); lx++)
            for (int lz = Math.max(0, z0 - bz); lz <= Math.min(15, z1 - bz); lz++)
                c.markNoFeature(lx, lz);

        preBakeValidation(t, c, ax, ay, az);
    }

    // ------------------------------------------------------------------ archetype builders

    private int pal(Template t, String key, int fallback) {
        String k = t.palette.getOrDefault(key, "");
        int id = k.isEmpty() ? fallback : Blocks.idOf(k);
        return id > 0 ? id : fallback;
    }

    private void lootCache(Template t, Chunk c, int lx, int ly, int lz) {
        // a sea-lantern cache marker + loot registered for first proximity spawn
        if (lx >= 0 && lx < 16 && lz >= 0 && lz < 16 && ly > 0 && ly < Chunk.SY)
            c.setBlockRaw(lx, ly, lz, Blocks.SEA_LANTERN);
        bf.game.ItemRegistry ir = bf.game.ItemRegistry.get();
        int wx = c.cx * 16 + lx, wz = c.cz * 16 + lz;
        for (Template.Loot l : t.loot) {
            int itemId = ir.resolve(l.item);
            if (itemId > 0)
                world.pendingLoot.add(new long[]{wx, ly, wz, itemId, Math.max(1, l.count), 0});
        }
        if (!t.lore.isEmpty())
            world.pendingLoot.add(new long[]{wx, ly, wz, -1, 0, 0});   // lore tablet payload marker
    }

    /** Phase 7: places one light fixture cell inside the owning chunk (bounds
     *  checked, existing interior cell replaced - they are renderType-3
     *  non-occluders, so no seam or light-baking concerns). */
    private void stampFixture(Chunk c, int wx, int wy, int wz, int id) {
        int lx = wx - c.cx * 16, lz = wz - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || wy <= 0 || wy >= Chunk.SY) return;
        if (c.getBlock(lx, wy, lz) != 0) return;          // only into open interior cells
        c.setBlockRaw(lx, wy, lz, id);
    }

    /** Micro-POI: crashed Vanguard stasis pod - a dented capsule with a loot core. */
    private void stampPod(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        int wall = pal(t, "wall", Blocks.IRON_BLOCK), glass = pal(t, "glass", Blocks.GLASS);
        int floor = pal(t, "floor", Blocks.SMOOTH_STONE), core = pal(t, "core", Blocks.MONOLITH_PLATING);
        int w = t.size[0], d = t.size[2];
        for (int x = 0; x < w; x++)
            for (int z = 0; z < d; z++) {
                // ellipse-ish footprint
                double nx = (x - (w - 1) / 2.0) / (w / 2.0), nz = (z - (d - 1) / 2.0) / (d / 2.0);
                double e = nx * nx + nz * nz;
                if (e > 1.0) continue;
                int lx = ax - c.cx * 16 + x, lz = az - c.cz * 16 + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                boolean shell = e > 0.42;
                for (int y = 0; y < t.size[1]; y++) {
                    int id;
                    if (y == 0) id = floor;
                    else if (y == t.size[1] - 1 && !shell) id = glass;
                    else if (shell) id = wall;
                    else if (y == 2 && x == w / 2 && z == d / 2) id = core;
                    else id = 0;
                    if (id != 0 && r.nextFloat() < t.damage * 0.25f) id = Blocks.RUBBLE;
                    c.setBlockRaw(lx, ay + y, lz, id);
                }
            }
        lootCache(t, c, Math.floorMod(ax + w / 2 - c.cx * 16, 16), ay + 1, Math.floorMod(az + d / 2 - c.cz * 16, 16));
    }

    /** Micro-POI: fallen lattice relay pylon - a snapped lattice mast. */
    private void stampPylon(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        int frame = pal(t, "frame", Blocks.IRON_BLOCK), tip = pal(t, "tip", Blocks.GLOWSTONE);
        int floor = pal(t, "floor", Blocks.SMOOTH_STONE);
        int lx = ax - c.cx * 16, lz = az - c.cz * 16;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15) return;
        int h = t.size[1];
        int breakAt = 2 + r.nextInt(Math.max(2, h - 4));   // snapped somewhere up the mast
        for (int y = 0; y <= breakAt; y++) {
            c.setBlockRaw(lx, ay + y, lz, y == 0 ? floor : frame);
            // guy-wire stubs near the base
            if (y > 0 && y < 4) {
                if (lx + 1 < 16) c.setBlockRaw(lx + 1, ay + y, lz, r.nextFloat() < 0.4f ? frame : 0);
                if (lx - 1 >= 0) c.setBlockRaw(lx - 1, ay + y, lz, r.nextFloat() < 0.4f ? frame : 0);
            }
        }
        // toppled upper mast lying beside the stump
        int fallLen = h - breakAt;
        for (int i = 0; i < fallLen; i++) {
            int fx = lx + 1 + i;
            if (fx > 15) break;
            c.setBlockRaw(fx, ay + 1, lz, i == fallLen - 1 ? tip : r.nextFloat() < 0.3f ? Blocks.RUBBLE : frame);
        }
        lootCache(t, c, lx, ay + 1, Math.min(15, lz + 2));
    }

    /** Meso-dungeon: vaulted stone aqueduct - deck on arches with a live water channel. */
    private void stampAqueduct(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        int wall = pal(t, "wall", Blocks.STONE_BRICKS), deck = pal(t, "deck", Blocks.SMOOTH_STONE);
        int pillar = pal(t, "pillar", Blocks.SANDSTONE), water = Blocks.WATER;
        int w = t.size[0], d = t.size[2];
        int deckY = ay + t.size[1] - 4;
        for (int z = 0; z < d; z++) {
            for (int x = 0; x < w; x++) {
                int lx = ax - c.cx * 16 + x, lz = az - c.cz * 16 + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                boolean pier = x == 0 || x == w - 1;
                boolean archWall = pier || z % 5 == 0;
                // deck slab + side walls + water channel
                c.setBlockRaw(lx, deckY, lz, deck);
                if (pier) {
                    c.setBlockRaw(lx, deckY + 1, lz, wall);
                    c.setBlockRaw(lx, deckY + 2, lz, wall);
                } else if (x == 1 || x == w - 2) {
                    c.setBlockRaw(lx, deckY + 1, lz, wall);
                } else {
                    c.setBlockRaw(lx, deckY + 1, lz, water);   // channel
                    c.setFlow(lx, deckY + 1, lz, 8);
                }
                // vaulted underside: arch braces every 5 rows, piers down to ground
                if (archWall) {
                    int ground = gen.heightAt(c.cx * 16 + lx, c.cz * 16 + lz);
                    int base = Math.max(WorldGen.SEA, ground);
                    int archTop = deckY - 2;
                    for (int y = archTop; y >= Math.min(base, ay - 2); y--) {
                        // arch profile: full wall low, thin near the top
                        double f = (double) (archTop - y) / Math.max(1, archTop - Math.min(base, ay - 2));
                        boolean solidHere = f < 0.55 || pier || (x >= 2 && x <= w - 3 && z % 10 < 2);
                        if (solidHere) c.setBlockRaw(lx, y, lz, f > 0.8 ? pillar : wall);
                    }
                }
                if (r.nextFloat() < t.damage * 0.3f) {
                    int dy = deckY + 1 + r.nextInt(2);
                    if (c.getBlock(lx, dy, lz) != 0) c.setBlockRaw(lx, dy, lz, Blocks.RUBBLE);
                }
            }
        }
        lootCache(t, c, Math.floorMod(ax + w / 2 - c.cx * 16, 16), deckY + 3, Math.floorMod(az + d / 2 - c.cz * 16, 16));
    }

    /** Meso-dungeon: collapsed smelter hall - ribbed arches, scorched pillars, coal heat beds. */
    private void stampSmelter(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        int wall = pal(t, "wall", Blocks.STONE_BRICKS), arch = pal(t, "arch", Blocks.GRANITE);
        int pillar = pal(t, "pillar", Blocks.IRON_BLOCK), scorched = pal(t, "scorched", Blocks.BLACKSTONE);
        int floor = pal(t, "floor", Blocks.CRACKED_STONE_BRICKS), heat = pal(t, "heat", Blocks.COAL_BLOCK);
        int w = t.size[0], d = t.size[2], h = t.size[1];
        for (int z = 0; z < d; z++)
            for (int x = 0; x < w; x++) {
                int lx = ax - c.cx * 16 + x, lz = az - c.cz * 16 + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                c.setBlockRaw(lx, ay, lz, r.nextFloat() < t.damage * 0.5f ? Blocks.RUBBLE : floor);
                boolean perimeter = x == 0 || x == w - 1 || z == 0 || z == d - 1;
                boolean rib = (z % 3 == 0) && (x % 4 == 0 || x == w / 2);
                for (int y = 1; y < h; y++) {
                    int id = 0;
                    if (perimeter) id = y == h - 1 ? arch : (r.nextFloat() < t.damage * 0.4f ? Blocks.RUBBLE : wall);
                    else if (rib) id = scorched;
                    else if (x % 6 == 3 && z % 4 == 2) id = pillar;
                    if (id != 0) c.setBlockRaw(lx, ay + y, lz, id);
                }
                // heat beds: coal seams in the floor center
                if (!perimeter && x > 2 && x < w - 3 && z % 3 == 1 && r.nextFloat() < 0.35f)
                    c.setBlockRaw(lx, ay, lz, heat);
            }
        lootCache(t, c, Math.floorMod(ax + w / 2 - c.cx * 16, 16), ay + 1, Math.floorMod(az + 2 - c.cz * 16, 16));
    }

    /** Macro-landmark: The Cold Forge Monolith - resonance-locked Boss 1 arena shell. */
    private void stampMonolith(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        int plate = pal(t, "plate", Blocks.MONOLITH_PLATING), pillar = pal(t, "pillar", Blocks.STONE_BRICKS);
        int accent = pal(t, "accent", Blocks.AMETHYST), light = pal(t, "light", Blocks.SEA_LANTERN);
        int w = t.size[0], d = t.size[2], h = t.size[1];
        for (int z = 0; z < d; z++)
            for (int x = 0; x < w; x++) {
                int lx = ax - c.cx * 16 + x, lz = az - c.cz * 16 + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                boolean perimeter = x < 2 || x >= w - 2 || z < 2 || z >= d - 2;
                boolean centerPad = Math.abs(x - w / 2) < 3 && Math.abs(z - d / 2) < 3;
                // resonance-locked floor: the WHOLE arena floor is plating
                c.setBlockRaw(lx, ay, lz, plate);
                // foundation plating skirt one below too (anti-dig cheese)
                c.setBlockRaw(lx, ay - 1, lz, plate);
                if (perimeter) {
                    // perimeter wall, 3 high, with light notches
                    for (int y = 1; y <= 3; y++)
                        c.setBlockRaw(lx, ay + y, lz, y == 2 && (x + z) % 6 == 0 ? light : plate);
                } else if (centerPad) {
                    c.setBlockRaw(lx, ay + 1, lz, accent);
                } else if (x % 6 == 3 && z % 6 == 3) {
                    // interior DESTRUCTIBLE stone pillars (climbable, breakable)
                    for (int y = 1; y <= h - 2; y++)
                        c.setBlockRaw(lx, ay + y, lz, pillar);
                    c.setBlockRaw(lx, ay + h - 1, lz, accent);
                }
            }
        lootCache(t, c, Math.floorMod(ax + 2 - c.cx * 16, 16), ay + 1, Math.floorMod(az + 2 - c.cz * 16, 16));
    }

    /**
     * Phase 5 macro-arena: The Cold Forge Foundry - Valkor's home (Boss 2).
     *
     *  - indestructible monolith_plating floor (two deep, anti-dig) + a CLEAR
     *    boss spawn pad in the exact center (World registers the arena center
     *    + pad Y so Main can raise Valkor when the player closes in),
     *  - destructible stone_bricks cover pillars inside (Valkor's slams knock
     *    them loose through the StructuralSystem),
     *  - four elevated COOLANT TANKS on the perimeter mid-edges: a hazard
     *    enamel shell around sealed water sources. The water is dormant
     *    until a player breaks the shell - then the existing FluidSystem
     *    floods the arena floor (the THERMAL SHOCK counterplay: phase 2
     *    Valkor standing in that water is quenched + stunned),
     *  - no artificial fill lights: recessed optic notches only (the same
     *    sea-lantern/amethyst accents as the monolith) + Valkor's own
     *    thermal core once he rises.
     */
    private void stampFoundry(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        int plate = pal(t, "plate", Blocks.MONOLITH_PLATING), pillar = pal(t, "pillar", Blocks.STONE_BRICKS);
        int accent = pal(t, "accent", Blocks.AMETHYST), light = pal(t, "light", Blocks.SEA_LANTERN);
        int shell = pal(t, "tank", Blocks.HAZARD_ENAMEL);
        int w = t.size[0], d = t.size[2], h = t.size[1];
        for (int z = 0; z < d; z++)
            for (int x = 0; x < w; x++) {
                int lx = ax - c.cx * 16 + x, lz = az - c.cz * 16 + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                boolean perimeter = x < 2 || x >= w - 2 || z < 2 || z >= d - 2;
                boolean centerPad = Math.abs(x - w / 2) < 3 && Math.abs(z - d / 2) < 3;
                // resonance-locked floor, two deep (anti-dig cheese)
                c.setBlockRaw(lx, ay, lz, plate);
                c.setBlockRaw(lx, ay - 1, lz, plate);
                if (perimeter) {
                    // perimeter wall 3 high with recessed optic notches
                    for (int y = 1; y <= 3; y++)
                        c.setBlockRaw(lx, ay + y, lz, y == 2 && (x + z) % 6 == 0 ? light : plate);
                } else if (centerPad) {
                    // the boss pad stays CLEAR (Valkor spawns here) - one
                    // amethyst floor inlay marks the resonance pad center
                    if (x == w / 2 && z == d / 2) c.setBlockRaw(lx, ay, lz, accent);
                } else if (x % 6 == 3 && z % 6 == 3) {
                    // interior DESTRUCTIBLE stone-brick cover pillars
                    for (int y = 1; y <= h - 2; y++)
                        c.setBlockRaw(lx, ay + y, lz, pillar);
                    c.setBlockRaw(lx, ay + h - 1, lz, accent);
                }
            }
        // 4 elevated coolant tanks at the perimeter mid-edges: a 5x4x3 hazard
        // enamel shell sitting on the wall top, holding a 3x2x1 water core
        // that rests ON the tank base. Every shell cell adjacent to the water
        // row ruptures the tank through the existing FluidSystem (side breaks
        // pour sideways into the arena, base breaks dump the core downward)
        for (int i = 0; i < 4; i++) {
            int tx, tz;   // 5 wide along the wall, 4 deep into the arena
            if (i < 2) { tx = ax + w / 2 - 2; tz = az + (i == 0 ? 0 : d - 4); }
            else      { tx = ax + (i == 2 ? 0 : w - 4); tz = az + d / 2 - 2; }
            for (int x = 0; x < 5; x++)
                for (int z = 0; z < 4; z++)
                    for (int y = 0; y < 3; y++) {
                        int lx = tx - c.cx * 16 + x, lz = tz - c.cz * 16 + z, ly = ay + 4 + y;
                        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || ly >= Chunk.SY) continue;
                        boolean border = x == 0 || x == 4 || z == 0 || z == 3 || y == 0 || y == 2;
                        if (border) {
                            c.setBlockRaw(lx, ly, lz, shell);
                        } else {
                            // sealed water source cells (dormant until the shell
                            // is broken - the same path aqueduct channels use)
                            c.setBlockRaw(lx, ly, lz, Blocks.WATER);
                            c.setFlow(lx, ly, lz, 8);
                        }
                    }
        }
        // register the arena center + pad Y (dedup: only one chunk stamps a
        // foundry this small, but QA /ruin + worldgen may overlap)
        int cxCenter = ax + w / 2, czCenter = az + d / 2;
        boolean known = false;
        for (int[] f : world.foundryCenters)
            if (f[0] == cxCenter && f[2] == czCenter) { known = true; break; }
        if (!known) world.foundryCenters.add(new int[]{cxCenter, ay, czCenter});
        lootCache(t, c, Math.floorMod(ax + 2 - c.cx * 16, 16), ay + 1, Math.floorMod(az + 2 - c.cz * 16, 16));
    }

    /**
     * Phase 5C/6: the smooth-to-voxel transition kit ("the grid is the mark of
     * hands"). Templates flagged "skirt": true get a 1-2 cell ring where the
     * ruin walls meet the natural terrain, plus sparse pieces 3-5 cells out:
     *  - dist 1: broken_edge_block (masonry stubs that read as wall remains,
     *    render-time yaw aligns to the neighboring wall normal) or rubble_skirt;
     *  - dist 2: rubble_skirt / sediment_fill mounds;
     *  - dist 3..5: sparse embedded_fragment pieces.
     * All four are renderType 3 DesignBridge boxmodels (non-occluders - never a
     * void seam behind them) that replace the surface cell (never stacked).
     * Deterministic via the stamping Rng; ring cells outside the owning chunk
     * are skipped (each chunk only writes its own cells).
     */
    private void rubbleSkirt(Template t, Chunk c, int x0, int x1, int z0, int z1, Rng r) {
        if (!t.skirt) return;
        int bx = c.cx * 16, bz = c.cz * 16;
        for (int x = x0 - 5; x <= x1 + 5; x++)
            for (int z = z0 - 5; z <= z1 + 5; z++) {
                int lx = x - bx, lz = z - bz;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                if (x >= x0 && x <= x1 && z >= z0 && z <= z1) continue;   // inside the footprint
                int dist = Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1));
                if (dist < 1 || dist > 5) continue;
                // embedded: replace the natural surface cell (bounded, no stacking)
                int surface = c.heightAt(lx, lz) - 1;
                if (surface < 1 || surface + 1 >= Chunk.SY) continue;
                int cur = c.getBlock(lx, surface, lz);
                boolean kit = cur >= Blocks.RUBBLE_SKIRT && cur <= Blocks.EMBEDDED_FRAGMENT;
                if (cur <= 0 || kit || !Blocks.solid(cur) || Blocks.liquid(cur) || cur == Blocks.RUBBLE) continue;
                if (c.getBlock(lx, surface + 1, lz) != 0) continue;       // buried under flora/cover
                if (dist <= 2) {
                    if (r.nextFloat() >= 0.55f) continue;
                    // dist 1 against the wall: broken masonry stubs; further out:
                    // rubble mounds and sediment drifts
                    int id = (dist == 1 && r.nextFloat() < 0.4f) ? Blocks.BROKEN_EDGE_BLOCK
                            : (r.nextFloat() < 0.6f ? Blocks.RUBBLE_SKIRT : Blocks.SEDIMENT_FILL);
                    c.setBlockRaw(lx, surface, lz, id);
                } else if (r.nextFloat() < 0.08f) {
                    c.setBlockRaw(lx, surface, lz, Blocks.EMBEDDED_FRAGMENT);
                }
            }
    }

    /** Fallback: data-driven generic shell for future templates. */
    private void stampGenericShell(Template t, Chunk c, int ax, int ay, int az, Rng r) {
        int wall = pal(t, "wall", Blocks.STONE_BRICKS), floor = pal(t, "floor", Blocks.SMOOTH_STONE);
        int w = t.size[0], d = t.size[2], h = t.size[1];
        for (int z = 0; z < d; z++)
            for (int x = 0; x < w; x++) {
                int lx = ax - c.cx * 16 + x, lz = az - c.cz * 16 + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                c.setBlockRaw(lx, ay, lz, floor);
                if (x == 0 || x == w - 1 || z == 0 || z == d - 1)
                    for (int y = 1; y < h; y++)
                        c.setBlockRaw(lx, ay + y, lz, r.nextFloat() < t.damage ? Blocks.RUBBLE : wall);
            }
        lootCache(t, c, Math.floorMod(ax + w / 2 - c.cx * 16, 16), ay + 1, Math.floorMod(az + d / 2 - c.cz * 16, 16));
    }

    // ------------------------------------------------------------------ pre-bake structural validation

    /**
     * THE COLLAPSE-STORM KILLER: validates the freshly stamped ruin with the
     * StructuralSystem during decoration and converts every overloaded cell
     * (stressRatio >= 1) into rubble BEFORE the chunk finishes DECORATED.
     */
    private void preBakeValidation(Template t, Chunk c, int ax, int ay, int az) {
        int cx0 = c.cx * 16 + 8, cz0 = c.cz * 16 + 8;
        world.structural.validateNow(cx0, ay + t.size[1] / 2, cz0);
        int bx = c.cx * 16, bz = c.cz * 16;
        int w = t.size[0], d = t.size[2], h = t.size[1];
        for (int z = 0; z < d; z++)
            for (int x = 0; x < w; x++) {
                int lx = ax - c.cx * 16 + x, lz = az - c.cz * 16 + z;
                if (lx < 0 || lx > 15 || lz < 0 || lz > 15) continue;
                for (int y = 1; y < h + 4; y++) {
                    int wy = ay + y;
                    if (wy < 0 || wy >= Chunk.SY) break;
                    int id = c.getBlock(lx, wy, lz);
                    if (id <= 0 || !Blocks.structural(id)) continue;
                    float stress = world.stressAt(bx + lx, wy, bz + lz);
                    if (stress >= 1.0f) {
                        c.setBlockRaw(lx, wy, lz, Blocks.RUBBLE);
                        c.stress[Chunk.idx(lx, wy, lz)] = 0;
                        crumbledCells++;
                    }
                }
            }
        world.structural.validateNow(cx0, ay + t.size[1] / 2, cz0);   // settle the pass
    }
}
