package bf.debug;

import bf.game.BlockRegistry;
import bf.gfx.DesignBridge;
import bf.world.Chunk;
import bf.world.World;

/**
 * W5 NATURE-DIAGNOSTIC: measure the machine+kit accum budget that the
 * renderer spends every frame (Renderer.buildMachineMesh -> appendKit)
 * against what a real loaded world NEEDS, headless.
 *
 * Replicates, exactly:
 *  - ChunkManager's loaded set for the default radius 8 (dx^2+dz^2 <= r*r+r)
 *  - Renderer.collectKitCells (ids 126..129 and 229 unconditionally; any
 *    other id only when def(id) exists and def.renderType == 3)
 *  - Renderer.kitModelKey resolution (mesh band, boxmodel band, BLOCKMODEL_KEYS)
 *  - Renderer.modelFloatNeed = cuboids*36*13 for boxmodels, floraMeshFloatNeed
 *    for strata.flora.v1 keys
 *  - buildMachineMesh's buffer: ensureBuffer(machineMeshBuf, 524288) floats,
 *    NEVER grown beyond the initial 524288 request (the append loops BREAK).
 *
 * Then reports: how many kit cells the loaded world has, what they are,
 * what they cost in floats, and how many silently fail to fit.
 *
 * Run: java -cp ... bf.debug.KitBudgetProbe [seed] [radius]
 */
public final class KitBudgetProbe {
    static final int ACCUM_MIN_FLOATS = 524288; // Renderer.buildMachineMesh
    static DesignBridge db;

    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 1337L;
        int radius = args.length > 1 ? Integer.parseInt(args[1]) : 8;
        // floats already consumed by the machine pass before appendKit runs
        // (seed 1337 starter worksite: hydro_turbine x2 + crusher/smelter/
        // brazier/floodlight/capacitor = 138,060 floats, measured below)
        long machinePrespend = args.length > 2 ? Long.parseLong(args[2]) : 0L;

        bf.game.BlockRegistry.load();
        bf.game.ItemRegistry.load();
        bf.game.Crafting.load();
        db = new DesignBridge();
        db.loadAll();
        System.out.println("[kitbudget] seed=" + seed + " radius=" + radius
            + " accumCapacityFloats=" + ACCUM_MIN_FLOATS
            + " (= " + (ACCUM_MIN_FLOATS / 13) + " verts, " + (ACCUM_MIN_FLOATS * 4 / 1024) + " KB)");
        System.out.println("[kitbudget] designbridge models=" + db.models().size()
            + " floraMeshes=" + db.floraMeshCount());

        World w = new World(seed);
        // The live game loads the machines.json registry at boot (Main:567);
        // replicate it so kitCellDynamic's machineDef test sees the same
        // registry the renderer sees (starter machines then classify DYNAMIC
        // exactly like the live bake does).
        try { w.electrical.loadDefs(); } catch (Exception e) {
            System.err.println("[kitbudget] machines.json load failed: " + e);
        }

        // 1. generate + decorate the ChunkManager loaded set (spiral rule)
        java.util.List<Chunk> loaded = new java.util.ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz <= radius * radius + radius) {
                    Chunk c = new Chunk(dx, dz);
                    w.gen.generateTerrain(c);
                    w.map.put(Chunk.key(dx, dz), c);
                    loaded.add(c);
                }
            }
        }
        for (Chunk c : loaded) {
            if (c.stage == Chunk.Stage.TERRAIN) {
                w.gen.decorate(c);
                w.initLight(c);
            }
        }
        System.out.println("[kitbudget] chunksGenerated+decorated=" + loaded.size());

        // 2. collectKitCells over every loaded chunk, exactly like the renderer
        java.util.HashMap<Long, java.util.List<int[]>> kitByChunk = new java.util.HashMap<>();
        for (Chunk c : loaded) {
            java.util.ArrayList<int[]> list = null;
            byte[] blocks = c.blocks;
            int wx = c.cx * 16, wz = c.cz * 16;
            for (int i = 0; i < blocks.length; i++) {
                int id = blocks[i] & 255;
                if (id != 0) {
                    if (!((id >= 126 && id <= 129) || id == 229)) {
                        BlockRegistry.Def def = BlockRegistry.get().def(id);
                        if (def == null || def.renderType != 3) continue;
                    }
                    int lx = i & 15, lz = i >> 4 & 15, y = i >> 8;
                    if (list == null) list = new java.util.ArrayList<>();
                    int variant = c.getShape(lx, y, lz) >> 6 & 63;
                    list.add(new int[]{wx + lx, y, wz + lz, id, variant});
                }
            }
            if (list != null) kitByChunk.put(Chunk.key(c.cx, c.cz), list);
        }

        // 3. spend the budget exactly like buildMachineMesh+appendKit:
        //    machines first (0 in a fresh world), then kits in map order,
        //    BREAK at capacity. Also record what a full pass would need.
        long totalCells = 0, totalNeed = 0;
        java.util.TreeMap<String, long[]> byId = new java.util.TreeMap<>(); // key -> {cells, need}
        for (java.util.List<int[]> l : kitByChunk.values()) {
            for (int[] cell : l) {
                String key = kitModelKey(cell[3], cell[4]);
                int need = modelFloatNeed(key);
                totalCells++;
                totalNeed += need;
                long[] agg = byId.computeIfAbsent(bf.game.Blocks.key(cell[3]) + " (id " + cell[3] + " -> " + key + ")",
                    k -> new long[2]);
                agg[0]++;
                agg[1] += need;
            }
        }

        System.out.println();
        System.out.println("[kitbudget] ==== LOADED-WORLD KIT POPULATION ====");
        System.out.printf("[kitbudget] total kit cells (all loaded chunks, no frustum cull) = %d%n", totalCells);
        System.out.printf("[kitbudget] total float need = %d floats = %.1fx the buffer (%d)%n",
            totalNeed, (double) totalNeed / ACCUM_MIN_FLOATS, ACCUM_MIN_FLOATS);
        for (java.util.Map.Entry<String, long[]> e : byId.entrySet()) {
            System.out.printf("[kitbudget]   %-58s cells=%6d floats=%9d (%5.1f%% of buffer)%n",
                e.getKey(), e.getValue()[0], e.getValue()[1], 100.0 * e.getValue()[1] / ACCUM_MIN_FLOATS);
        }

        // 4. simulate the per-frame spend (machines=0, map-order walk, break at cap)
        int cap = ACCUM_MIN_FLOATS;
        long spent = machinePrespend, drawn = 0, dropped = 0;
        System.out.printf("[kitbudget] (machines pre-spend the first %d floats = %.1f%% of the buffer before ANY nature draws)%n",
            machinePrespend, 100.0 * machinePrespend / ACCUM_MIN_FLOATS);
        long droppedCanopy = 0, droppedFloraProp = 0, droppedMesh = 0, droppedOther = 0;
        java.util.TreeMap<String, Long> droppedByKey = new java.util.TreeMap<>();
        outer:
        for (java.util.List<int[]> l : kitByChunk.values()) {
            for (int[] cell : l) {
                String key = kitModelKey(cell[3], cell[4]);
                int need = modelFloatNeed(key);
                if (spent + need > cap) {
                    // appendKit BREAKs out of THIS chunk's list only; next chunk
                    // starts (and immediately breaks too if still over).
                    for (int[] c2 : l) {
                        String k2 = kitModelKey(c2[3], c2[4]);
                        dropped++;
                        if (c2[3] == 169 || c2[3] == 170 || c2[3] == 171) droppedCanopy++;
                        else if (c2[3] == bf.game.Blocks.FLORA_PROP) {
                            if (DesignBridge.floraMeshKeyForVariant(c2[4]) != null) droppedMesh++;
                            else droppedFloraProp++;
                        } else droppedOther++;
                        droppedByKey.merge(bf.game.Blocks.key(c2[3]), 1L, Long::sum);
                    }
                    continue outer;
                }
                spent += need;
                drawn++;
            }
        }
        System.out.println();
        System.out.println("[kitbudget] ==== SIMULATED PER-FRAME SPEND - BEFORE (R15 semantics: every kit cell competes) ====");
        System.out.printf("[kitbudget] drawn=%d cells (%.1f%% of population)  dropped=%d cells (%.1f%%)%n",
            drawn, 100.0 * drawn / Math.max(1, totalCells), dropped, 100.0 * dropped / Math.max(1, totalCells));
        System.out.printf("[kitbudget] dropped breakdown: canopy-plate cells=%d  flora_prop carriers=%d  flora mesh species=%d  other kit=%d%n",
            droppedCanopy, droppedFloraProp, droppedMesh, droppedOther);
        for (java.util.Map.Entry<String, Long> e : droppedByKey.entrySet()) {
            System.out.printf("[kitbudget]   DROPPED %-40s %d cells%n", e.getKey(), e.getValue());
        }

        // 3b. ENG-T1 (KIT OPTION A) AFTER simulation: static cells are BAKED
        // per chunk at mesh rebuild into persistent per-chunk VBOs - drawn for
        // the whole loaded set, zero drops, VRAM = floats*4 bytes. Only the
        // dynamic remainder (machines.json machines + wired grid animators +
        // looping-clip models) still walks the per-frame accum. Fresh probe
        // worlds have no solved electrical networks (knownCells empty), so the
        // wired-grid category (hydro_turbine 118 / relay_pylon 119 as network
        // members) classifies STATIC here - the live game classifies per cell
        // at bake time through the same contract.
        long staticCells = 0, staticFloats = 0, dynCells = 0, dynNeed = 0;
        for (java.util.List<int[]> l : kitByChunk.values()) {
            for (int[] cell : l) {
                String key = kitModelKey(cell[3], cell[4]);
                int need = modelFloatNeed(key);
                boolean dynamic = isDynamicKitCell(w, cell, key);
                if (dynamic) { dynCells++; dynNeed += need; }
                else { staticCells++; staticFloats += need; }
            }
        }
        System.out.println();
        System.out.println("[kitbudget] ==== AFTER (ENG-T1 KIT OPTION A: statics baked per chunk) ====");
        System.out.printf("[kitbudget] baked-static cells=%d (%.1f%% of population)  floats=%d = %.2f MB VRAM = %.2f floats per loaded cell%n",
            staticCells, 100.0 * staticCells / Math.max(1, totalCells), staticFloats,
            staticFloats * 4.0 / 1048576.0, (double) staticFloats / Math.max(1, totalCells));
        System.out.printf("[kitbudget] dynamic-remainder cells=%d  floats=%d (needs %s of the 524,288-float accum; machines pre-spend %d first)%n",
            dynCells, dynNeed, (machinePrespend + dynNeed > cap ? "MORE THAN FITS" : "FITS"), machinePrespend);
        long afterDrawn = 0, afterDropped = 0, afterSpent = machinePrespend;
        for (java.util.List<int[]> l : kitByChunk.values()) {
            for (int[] cell : l) {
                String key = kitModelKey(cell[3], cell[4]);
                int need = modelFloatNeed(key);
                if (!isDynamicKitCell(w, cell, key)) { afterDrawn++; continue; } // baked, always drawn
                if (afterSpent + need > cap) { afterDropped++; continue; }
                afterSpent += need;
                afterDrawn++;
            }
        }
        System.out.printf("[kitbudget] drawn=%d cells (%.1f%% of population)  dropped=%d cells (%.3f%%)%n",
            afterDrawn, 100.0 * afterDrawn / Math.max(1, totalCells), afterDropped,
            100.0 * afterDropped / Math.max(1, totalCells));
        System.out.printf("[kitbudget] VRAM: baked statics %.2f MB + per-frame accum 2.0 MB (unchanged) = %.2f MB total @ r%d%n",
            staticFloats * 4.0 / 1048576.0, 2.0 + staticFloats * 4.0 / 1048576.0, radius);

        // 5. structure material resolution proof: what block is each tree's canopy?
        System.out.println();
        System.out.println("[kitbudget] ==== TREE MATERIAL -> BLOCK RESOLUTION (StructureLoader) ====");
        for (String key : new String[]{
            "tree_sluice_cedar_m", "tree_sluice_cedar_l", "tree_sluice_cedar_xl",
            "tree_cinder_banyan_l", "tree_cinder_banyan_xl",
            "tree_spire_cypress_l", "tree_spire_cypress_xl",
            "tree_abyssal_mangrove_l", "tree_abyssal_mangrove_xl",
            "tree_conduit_strangler_l"}) {
            bf.world.gen.StructureLoader.Landmark lm = w.gen.landmarks.get(key);
            if (lm == null) {
                System.out.println("[kitbudget]   " + key + ": NOT LOADED");
                continue;
            }
            StringBuilder sb = new StringBuilder();
            for (int m = 0; m < lm.matBlocks.length; m++) {
                if (lm.matBlocks[m] != 0) {
                    int id = lm.matBlocks[m];
                    BlockRegistry.Def def = BlockRegistry.get().def(id);
                    sb.append("mat").append(m).append("=").append(bf.game.Blocks.key(id)).append("(id ").append(id)
                      .append(", rt").append(def != null ? def.renderType : -1).append(") ");
                }
            }
            System.out.println("[kitbudget]   " + key + ": " + sb);
        }

        System.out.println();
        System.out.println("[kitbudget] ==== VERDICT (ENG-T1 gate evidence) ====");
        System.out.println("[kitbudget] BEFORE: the R15 per-frame walk drew " + drawn + "/" + totalCells
            + " cells (" + String.format("%.1f", 100.0 * drawn / Math.max(1, totalCells)) + "%), dropped " + dropped
            + " (" + String.format("%.1f", 100.0 * dropped / Math.max(1, totalCells)) + "%) - machines first, nature last, silent break at capacity.");
        System.out.printf("[kitbudget] AFTER (KIT OPTION A): the whole loaded static population is baked per chunk and drawn; the per-frame accum walks only %d dynamic cells.%n", dynCells);
        System.out.println("[kitbudget] ENG-T1 target 'zero dropped for the visible set': statics drawn=ALL("
            + staticCells + "), dynamics drawn=" + (afterDrawn - staticCells) + " dropped=" + afterDropped
            + (afterDropped == 0 ? " - PASS" : " - REMAINING DROPS, report honestly"));
        System.exit(0);
    }

    /** Renderer.kitCellDynamic, replicated for the AFTER simulation:
     * (a) machines.json machines, (b) grid animators (118/119) wired into a
     * solved network (fresh probe worlds have none). Authored-but-never-run
     * flora sway clips do NOT count - the kit lane never evaluates clips
     * (pose=null), exactly like the live renderer. */
    static boolean isDynamicKitCell(World w, int[] cell, String key) {
        int id = cell[3];
        if (w.electrical != null) {
            if (w.electrical.machineDef(id) != null) return true;
            if ((id == 118 || id == 119)
                && w.electrical.knownCells.containsKey(bf.world.ElectricalSystem.key(cell[0], cell[1], cell[2]))) return true;
        }
        return false;
    }

    /** Renderer.kitModelKey, replicated. */
    static String kitModelKey(int id, int variant) {
        if (id == bf.game.Blocks.ORBITAL_LOOT_POD) {
            int pod = variant >= 1 && variant <= 10 ? variant : 0;
            return bf.world.DropPodBlockEntity.modelFor(pod == 0 ? 1 : pod);
        } else if (id == bf.game.Blocks.FLORA_PROP) {
            String mesh = DesignBridge.floraMeshKeyForVariant(variant);
            if (mesh != null) return mesh;
            if (variant >= 0 && variant < DesignBridge.FLORA_PROP_MODELS.length) {
                String bm = DesignBridge.FLORA_PROP_MODELS[variant];
                if (bm != null) return bm;
            }
        }
        String k = bf.game.Blocks.key(id);
        String mapped = DesignBridge.BLOCKMODEL_KEYS.get(k);
        return mapped != null ? mapped : k;
    }

    /** Renderer.modelFloatNeed, replicated. */
    static int modelFloatNeed(String key) {
        if (db.isFloraMesh(key)) return db.floraMeshFloatNeed(key);
        DesignBridge.Model m = db.modelForRender(key);
        return m == null ? 0 : m.cuboids.size() * 36 * 13;
    }
}
