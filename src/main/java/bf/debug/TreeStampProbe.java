package bf.debug;

import bf.world.Chunk;
import bf.world.World;

/**
 * R14B P2: headless canon-tree stamping audit. Answers, WITHOUT GL:
 *  1. do the accepted region-flora anchors of a freshly generated world have
 *     actual tree cells stamped at their trunk columns (floating check)?
 *  2. what does the terrain profile look like around each (flat/slope/uneven)?
 *  3. are the structures grounded (lowest tree cell vs surface)?
 * Run: java -cp ... bf.debug.TreeStampProbe [seed]
 */
public final class TreeStampProbe {
    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 4242L;
        bf.game.BlockRegistry.load();
        bf.game.ItemRegistry.load();
        bf.game.Crafting.load();
        System.out.println("[treeprobe] seed=" + seed + " generating 9x9 decorated chunks...");
        World w = new World(seed);
        int n = 0, stamped = 0, grounded = 0, floating = 0, missing = 0;
        java.util.List<String> fragments = new java.util.ArrayList<>();
        java.util.Map<String, Integer> bySpecies = new java.util.TreeMap<>();
        for (int cx = -4; cx <= 4; cx++) {
            for (int cz = -4; cz <= 4; cz++) {
                Chunk c = new Chunk(cx, cz);
                w.gen.generateTerrain(c);
                w.map.put(Chunk.key(cx, cz), c);
            }
        }
        for (int cx = -4; cx <= 4; cx++) {
            for (int cz = -4; cz <= 4; cz++) {
                Chunk c = w.chunk(cx, cz);
                if (c.stage == Chunk.Stage.TERRAIN) {
                    w.gen.decorate(c);
                    w.initLight(c);
                }
            }
        }
        System.out.println("[treeprobe] chunks decorated; scanning accepted anchors...");
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        for (int cx = -3; cx <= 3; cx++) {
            for (int cz = -3; cz <= 3; cz++) {
                bf.world.gen.RegionFlora.Anchor[] anchors = w.gen.regionFlora.debugAnchorsNear(cx, cz);
                for (bf.world.gen.RegionFlora.Anchor a : anchors) {
                    if (a == null || a.key == null || a.key.endsWith("_s")) continue;
                    if (!a.key.startsWith("tree_")) continue;
                    String id = a.key + "@" + a.x + "," + a.z;
                    if (!seen.add(id)) continue;
                    n++;
                    int h0 = (int)Math.floor(w.gen.exactHeightAt(a.x, a.z));
                    int expectBase = h0 + 1;
                    int firstTree = -1, top = -1;
                    for (int y = expectBase; y < expectBase + 44; y++) {
                        int b = w.getBlock(a.x, y, a.z);
                        if (b != 0 && b != 9) {
                            if (firstTree < 0) firstTree = y;
                            top = y;
                        }
                    }
                    String verdict;
                    if (firstTree < 0) {
                        missing++;
                        verdict = "NOT STAMPED";
                        // mirror stampOne's own rejects to name the killer
                        try {
                            if (w.gen.reservedAt(a.x, a.z) || w.gen.reservedAt(a.x + 1, a.z)
                                || w.gen.reservedAt(a.x - 1, a.z) || w.gen.reservedAt(a.x, a.z + 1)
                                || w.gen.reservedAt(a.x, a.z - 1)) {
                                verdict += " [REJECT: RESERVED]";
                            } else {
                                bf.world.gen.StructureLoader.Landmark lm = w.gen.landmarks.get(a.key);
                                if (lm == null) verdict += " [REJECT: STRUCTURE NOT LOADED]";
                                else {
                                    int lax = lm.anchorX, laz = lm.anchorZ; // authored local anchor
                                    int ox = a.x - lax, oz = a.z - laz;
                                    int mn = Integer.MAX_VALUE, mx = Integer.MIN_VALUE;
                                    int[][] pts = { {a.x, a.z}, {ox, oz}, {ox + lm.w - 1, oz},
                                        {ox, oz + lm.d - 1}, {ox + lm.w - 1, oz + lm.d - 1} };
                                    for (int[] pt : pts) {
                                        int hh = (int)Math.floor(w.gen.exactHeightAt(pt[0], pt[1]));
                                        mn = Math.min(mn, hh); mx = Math.max(mx, hh);
                                    }
                                    int spread = mx - mn;
                                    verdict += spread > 12
                                        ? " [REJECT: TERRAIN RANGE " + spread + " > 12 over " + lm.w + "x" + lm.d + "]"
                                        : " [NO REJECT MATCHED: range=" + spread + " occ=" + lm.occMaxX + "x" + lm.occMaxZ + "]";
                                }
                            }
                        } catch (Throwable t) { verdict += " [diag threw " + t + "]"; }
                        // where did it go? scan a +-8 box for tree cells
                        int found = 0; int fx = 0, fy = 0, fz = 0;
                        for (int dx = -8; dx <= 8 && found < 3; dx++) {
                            for (int dz = -8; dz <= 8 && found < 3; dz++) {
                                int surf = (int)Math.floor(w.gen.exactHeightAt(a.x + dx, a.z + dz));
                                for (int y = surf + 1; y < surf + 36 && found < 3; y++) {
                                    int b = w.getBlock(a.x + dx, y, a.z + dz);
                                    if (b != 0 && b != 9) { found++; fx = dx; fy = y - surf; fz = dz; }
                                }
                            }
                        }
                        if (found > 0) verdict += " - BUT " + found + "+ cells at offset like (" + fx + ",+" + fy + "," + fz + ")";
                    } else {
                        stamped++;
                        int gap = firstTree - expectBase;
                        if (gap <= 0) {
                            grounded++;
                            int h = top - firstTree + 1;
                            verdict = "GROUNDED base y=" + firstTree + " top y=" + top + " h=" + h;
                            if (h < 4) {
                                verdict += "  <-- FRAGMENT: " + a.key + " should be 7-32m - corruption case";
                                fragments.add(a.key + "@" + a.x + "," + a.z);
                                // where are the OTHER cells?
                                int found = 0; int fx = 0, fy = 0, fz = 0;
                                for (int dx = -8; dx <= 8 && found < 3; dx++) {
                                    for (int dz = -8; dz <= 8 && found < 3; dz++) {
                                        int surf = (int)Math.floor(w.gen.exactHeightAt(a.x + dx, a.z + dz));
                                        for (int y = surf + 1; y < surf + 36 && found < 3; y++) {
                                            int b = w.getBlock(a.x + dx, y, a.z + dz);
                                            if (b != 0 && b != 9) { found++; fx = dx; fy = y - surf; fz = dz; }
                                        }
                                    }
                                }
                                verdict += " (nearby cells: " + found + "+ e.g. offset (" + fx + ",+" + fy + "," + fz + "))";
                            }
                        }
                        else { floating++; verdict = "FLOATING gap=" + gap + " base y=" + firstTree + " top y=" + top; }
                    }
                    bySpecies.merge(a.key, 1, Integer::sum);
                    System.out.printf("  %-28s (%4d,%4d) surface=%3d  %s%n", a.key, a.x, a.z, h0, verdict);
                }
            }
        }
        System.out.println("[treeprobe] anchors=" + n + " stamped=" + stamped
            + " grounded=" + grounded + " floating=" + floating + " missing=" + missing);
        System.out.println("[treeprobe] species: " + bySpecies);
        System.out.println("[treeprobe] fragments: " + fragments);
        // R14B P2 deep dive: for up to 2 fragments, dump the exact stamped
        // geometry vs the expected origin+cells so the transform error is
        // visible in one place.
        int dives = 0;
        for (String f : fragments) {
            if (dives >= 2) break;
            String[] part = f.split("@")[1].split(",");
            int fx = Integer.parseInt(part[0]), fz = Integer.parseInt(part[1]);
            String skey = f.split("@")[0];
            bf.world.gen.StructureLoader.Landmark lm = w.gen.landmarks.get(skey);
            int surf = (int)Math.floor(w.gen.exactHeightAt(fx, fz));
            System.out.println("[treeprobe] DIVE " + skey + " anchor=(" + fx + "," + fz + ") surface=" + surf
                + " declared=" + (lm == null ? "?" : lm.w + "x" + lm.h + "x" + lm.d)
                + " occ=" + (lm == null ? "?" : lm.occMinX + ".." + lm.occMaxX + " y" + lm.occMinY + ".." + lm.occMaxY + " z" + lm.occMinZ + ".." + lm.occMaxZ));
            // dump all non-air/non-liquid cells above surface in a 20x20 box
            java.util.List<String> rows = new java.util.ArrayList<>();
            for (int x = fx - 10; x <= fx + 10; x++) {
                StringBuilder sb = new StringBuilder(String.format("%4d ", x));
                for (int z = fz - 10; z <= fz + 10; z++) {
                    int sh = (int)Math.floor(w.gen.exactHeightAt(x, z));
                    int colTop = -1;
                    int colBlock = 0;
                    for (int y = sh + 1; y < sh + 34; y++) {
                        int b = w.getBlock(x, y, z);
                        if (b != 0 && b != 9) { colTop = y; colBlock = b; }
                    }
                    if (colTop < 0) {
                        sb.append("....");
                    } else {
                        sb.append(String.format("%3d@", colBlock)).append(colTop - sh <= 9 ? String.valueOf(colTop - sh) : "M");
                    }
                    rows.add(0, null); // placeholder, not used
                    rows.remove(0);
                }
                System.out.println(sb);
            }
            dives++;
        }
        System.exit(missing > 0 || floating > 0 ? 2 : 0);
    }
}
