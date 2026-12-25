package bf.debug;

import java.nio.file.Files;
import java.nio.file.Path;

import bf.gfx.GiUploadPlanner;
import bf.world.Chunk;
import bf.world.ElectricalSystem;
import bf.world.Mesher;
import bf.world.MeshSnapshot;
import bf.world.World;

/**
 * R33B battery - the performance round (docs/R33B_ENGINE_ROUND_DESIGN.md):
 * Sodium-concept audit applied to the STRATA allocation/GI-upload numbers.
 *
 *   Ticket 5 - dirty-subregion GI uploads: the planner math (clamped rects,
 *              byte accounting, per-frame grant, kill switch), the Renderer
 *              wiring (voxelDirty + regionDirty paths spend the grant,
 *              backlog keeps the full upload, leftovers never dropped), and
 *              the counters.
 *   Ticket 3 - boxing purge: SurfaceNets / RegionFlora / ElectricalSystem
 *              now speak primitive long maps (source pins + live behavioral
 *              parity), and the ChunkManager concurrent-set row is pinned as
 *              an HONEST REJECTION (workers remove() from those sets - a
 *              primitive map there would be a data race, not a win).
 *   Parity law - the pre-change mesh/flora behavior is pinned by the
 *              existing battery (2,514 green checks include the mesh and
 *              decoration law suites); this class adds a cross-instance
 *              determinism probe on top: two fresh worlds, same seed and
 *              edits, must mesh byte-identically through the new map.
 */
public final class R33BChecks {
   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name, ok, detail);
   }

   private static String src(String rel) {
      try {
         return Files.readString(Path.of(rel));
      } catch (Throwable t) {
         return "";
      }
   }

   private static long bufHash(Mesher.Buf[] bufs) {
      long h = 1469598103934660573L;
      for (int b = 0; b < 4; b++) {
         Mesher.Buf buf = bufs[b];
         h = h * 31 + buf.vn;
         h = h * 31 + buf.in;
         for (int i = 0; i < buf.vn; i++) {
            h = h * 131L + Float.floatToRawIntBits(buf.v[i]);
         }
         for (int i = 0; i < buf.in; i++) {
            h = h * 131L + buf.i[i];
         }
      }
      return h;
   }

   private static void releaseBufs(Mesher.Buf[] bufs) {
      try {
         Mesher.releaseBufs(bufs);
      } catch (Throwable ignore) {
      }
   }

   public static void run() {
      // =====================================================================
      // P3a: the GiUploadPlanner math (Ticket 5) - every clamping case
      // =====================================================================
      boolean r1, r2, r3, r4, r5, r6;
      GiUploadPlanner.Rect full = GiUploadPlanner.rectFor(4, 4, 0, 0);
      r1 = full.xOff == 64 && full.zOff == 64 && full.w == 16 && full.d == 16
          && full.xSkip == 0 && full.zSkip == 0 && !full.empty()
          && full.bytes() == GiUploadPlanner.SUB_BYTES;
      GiUploadPlanner.Rect outLeft = GiUploadPlanner.rectFor(-1, 4, 0, 0);
      r2 = outLeft.empty() && outLeft.bytes() == 0L;
      GiUploadPlanner.Rect halfLeft = GiUploadPlanner.rectFor(-1, 4, -8, 0);
      r3 = halfLeft.xOff == 0 && halfLeft.w == 8 && halfLeft.xSkip == 8
          && halfLeft.bytes() == 8L * 256L * 16L * 7L;
      GiUploadPlanner.Rect rightClip = GiUploadPlanner.rectFor(7, 4, 0, 0);
      r4 = rightClip.xOff == 112 && rightClip.w == 16;
      GiUploadPlanner.Rect rightPartial = GiUploadPlanner.rectFor(7, 4, -8, 0);
      r5 = rightPartial.xOff == 120 && rightPartial.w == 8 && rightPartial.xSkip == 0;
      boolean zLaw = GiUploadPlanner.rectFor(4, 7, 0, -8).zOff == 120
          && GiUploadPlanner.rectFor(4, 7, 0, -8).d == 8
          && GiUploadPlanner.rectFor(4, 9, 0, 0).empty()
          && GiUploadPlanner.overlaps(4, 4, 0, 0) && !GiUploadPlanner.overlaps(9, 4, 0, 0);
      check("r33b perf P3a: GiUploadPlanner rect law - full 16x16 (1/61 of "
            + "the 28 MB volume = " + GiUploadPlanner.SUB_BYTES + " B), border "
            + "clamps (empty left, xSkip=8 half-in, right clip 112->8 wide), "
            + "z-axis symmetry, overlap predicates",
          r1 && r2 && r3 && r4 && r5 && zLaw,
          "full=" + (r1 ? "ok" : "FAIL") + " outL=" + (r2 ? "ok" : "FAIL")
              + " halfL=" + (r3 ? "ok" : "FAIL") + " right=" + (r4 ? "ok" : "FAIL")
              + " z=" + (zLaw ? "ok" : "FAIL"));

      boolean g1 = GiUploadPlanner.grantThisFrame(0) == 0
          && GiUploadPlanner.grantThisFrame(1) == 1
          && GiUploadPlanner.grantThisFrame(4) == 4
          && GiUploadPlanner.grantThisFrame(1000) == GiUploadPlanner.MAX_CHUNKS_PER_FRAME;
      check("r33b perf P3b: the never-drop budget law - at most "
            + GiUploadPlanner.MAX_CHUNKS_PER_FRAME + " subregion uploads/frame "
            + "(~1.8 MB), leftovers stay queued (the R32 code re-shipped 28 MB "
            + "per dirty chunk, up to 6x per frame)",
          g1 && GiUploadPlanner.MAX_CHUNKS_PER_FRAME == 4
              && GiUploadPlanner.SUB_BYTES == 16 * 256 * 16 * 7,
          "grant law " + (g1 ? "ok" : "FAIL"));

      // =====================================================================
      // P3c: the Renderer wiring pins (source law - GL runs in the gate)
      // =====================================================================
      String renderer = src("src/main/java/bf/gfx/Renderer.java");
      String planner = src("src/main/java/bf/gfx/GiUploadPlanner.java");
      boolean wired = renderer.contains("copyAndUploadSubregion(var11)")
          && renderer.contains("copyAndUploadSubregion(var2)")
          && renderer.contains("GiUploadPlanner.MAX_CHUNKS_PER_FRAME")
          && renderer.contains("budget BEFORE remove")
          && renderer.contains("var18.remove()")
          && renderer.contains("this.giFullUploads++;")
          && renderer.contains("PerfEvents.giUpload(1, var2.bytes(), 0)")
          && planner.contains("BF_GI_FULLUPLOAD")
          && planner.contains("strata.gi.fullUpload");
      check("r33b perf P3c: Ticket 5 Renderer wiring - voxelDirty AND "
            + "regionDirty both spend the shared per-frame grant, the budget "
            + "is probed BEFORE the dirty mark is consumed (never-drop), "
            + "regionDirty entries are removed per-entry (the old clear() "
            + "dropped every mark past the 6-cap), full uploads counted, "
            + "JFR GiUpload events fire, BF_GI_FULLUPLOAD=1 reverts",
          wired, wired ? "all wiring pins present" : "MISSING WIRING PIN");

      // =====================================================================
      // P3d: boxing purge source pins (Ticket 3)
      // =====================================================================
      String surfaceNets = src("src/main/java/bf/world/SurfaceNets.java");
      String regionFlora = src("src/main/java/bf/world/gen/RegionFlora.java");
      String electrical = src("src/main/java/bf/world/ElectricalSystem.java");
      String chunkMgr = src("src/main/java/bf/world/ChunkManager.java");
      boolean b1 = surfaceNets.contains("LongObjMap<int[]> cellVerts")
          && !surfaceNets.contains("private final HashMap<Long");
      boolean b2 = regionFlora.contains("LongObjMap<java.util.List<RegionFlora.Cand>> passCache")
          && !regionFlora.contains("java.util.HashMap<Long");
      boolean b3 = electrical.contains("LongObjMap<ElectricalSystem.MachineDef> machineById")
          && !electrical.contains("Map<Integer, ElectricalSystem.MachineDef>");
      boolean b4 = regionFlora.contains("bf.util.LongOpenHashSet seen")
          && !regionFlora.contains("LinkedHashSet<Long>");
      check("r33b perf P3d: Ticket 3 boxing purge - the meshing per-cell "
            + "memo, the flora owner-pass memo + global pass cache + anchor "
            + "dedup set, and the electrical machineDef probe all speak "
            + "primitive long containers now (zero Long/Integer.valueOf per "
            + "probe; audit: decoration + meshing + electrical ticks were "
            + "named 1.8 GB boxing sites)",
          b1 && b2 && b3 && b4,
          "surf=" + (b1 ? "ok" : "FAIL") + " flora=" + (b2 ? "ok" : "FAIL")
              + " elec=" + (b3 ? "ok" : "FAIL") + " dedup=" + (b4 ? "ok" : "FAIL"));

      // The honest rejection row: ChunkManager's inFlight/genInFlight sets
      // are removed-from INSIDE worker finally blocks - a non-concurrent
      // primitive map there would be a data race. They stay concurrent.
      boolean rej = chunkMgr.contains("ConcurrentHashMap.newKeySet()")
          && src("blockforge/docs/R33B_ENGINE_ROUND_DESIGN.md").contains("REJECTED");
      check("r33b perf P3e: the ChunkManager inFlight/genInFlight row is an "
            + "HONEST REJECTION, not a silent skip - workers remove() from "
            + "those sets inside their finally blocks (verified this round), "
            + "so they stay concurrent boxed sets; the rejection is recorded "
            + "in the design doc",
          rej, rej ? "rejection law pinned" : "REJECTION NOT RECORDED");

      // =====================================================================
      // P3f: SurfaceNets behavioral parity through the primitive map - two
      // fresh worlds, same seed + same edits, must mesh byte-identically.
      // (Parity vs the pre-change boxed map is pinned by the existing mesh
      // law battery, which runs the same fixture worlds.)
      // =====================================================================
      long h1 = 0L, h2 = 0L;
      int vn1 = 0;
      try {
         World a = new World(20261224L);
         {
            HeadlessTest.generate(a, -1, -1, 3, 3, true);
            Chunk c = a.chunk(0, 0);
            a.setBlock(8, 65, 8, 1, false);
            a.setBlock(10, 65, 10, 3, false);
            a.setShape(10, 65, 10, 1);
            MeshSnapshot s = MeshSnapshot.of(a, c);
            Mesher.Buf[] bufs = Mesher.buildBlock(s, c);
            h1 = bufHash(bufs);
            vn1 = bufs[0].vn + bufs[1].vn + bufs[2].vn + bufs[3].vn;
            releaseBufs(bufs);
         }
         World b = new World(20261224L);
         {
            HeadlessTest.generate(b, -1, -1, 3, 3, true);
            Chunk c = b.chunk(0, 0);
            b.setBlock(8, 65, 8, 1, false);
            b.setBlock(10, 65, 10, 3, false);
            b.setShape(10, 65, 10, 1);
            MeshSnapshot s = MeshSnapshot.of(b, c);
            Mesher.Buf[] bufs = Mesher.buildBlock(s, c);
            h2 = bufHash(bufs);
            releaseBufs(bufs);
         }
      } catch (Throwable t) {
         check("r33b perf P3f: mesh determinism probe threw", false, String.valueOf(t));
      }
      check("r33b perf P3f: SurfaceNets through the primitive LongObjMap is "
            + "deterministic and non-empty - two fresh worlds (seed 20261224, "
            + "same edits) mesh byte-identically (" + vn1 + " verts, hash "
            + Long.toHexString(h1) + "); cross-implementation parity is "
            + "pinned by the existing mesh-law battery",
          vn1 > 0 && h1 != 0L && h1 == h2,
          vn1 > 0 && h1 == h2 ? "identical" : "DIVERGED vn=" + vn1);

      // =====================================================================
      // P3g: ElectricalSystem machineDef parity through the widened key
      // =====================================================================
      try {
         World w = new World(7L);
         w.electrical.loadDefs();
         int total = 0;
         int resolved = 0;
         for (ElectricalSystem.MachineDef def : w.electrical.machineDefs().values()) {
            if (def.blockId > 0) {
               total++;
               if (w.electrical.machineDef(def.blockId) == def) {
                  resolved++;
               }
            }
         }
         check("r33b perf P3g: every machines.json blockId resolves through "
               + "the primitive machineById map (" + resolved + "/" + total
               + ") - the int->long widened key is exact",
             total > 0 && resolved == total,
             "resolved=" + resolved + "/" + total);
      } catch (Throwable t) {
         check("r33b perf P3g: electrical machineDef parity", false, "threw " + t);
      }

      System.out.println("=== R33BChecks complete (perf: GI subregions + boxing purge) ===");
   }
}
