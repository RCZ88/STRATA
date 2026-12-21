package bf.debug;

import bf.entity.Player;
import bf.gfx.NatureFx;
import bf.world.World;
import java.util.ArrayList;
import java.util.List;

/**
 * R20.2 (2026.12.19-2 + 2026.12.19-4): THE NATURE SHOWCASE - an in-game scene
 * placing the four block-form XL titans (S1..S4, S4 tagged POST-1.0), the
 * four converted flora props (variants 44..47) and the v2 nature FX, on a
 * flat display plaza with a WATERLINE BAY for the S2 mangrove (stilt arches
 * over water, waterline=8 honored exactly as the open-water worldgen law).
 *
 * Entry: the console command /nature (build + teleport), /nature mode N
 * switches the display mode. The float_props/ studio folder was NOT
 * delivered to this repo - the showcase reports that honestly and places
 * zero model-track float props (they drop in beside the carrier row when
 * they arrive).
 *
 * DISPLAY MODES (the single switcher, 2026.12.19-4):
 *   0 LIT                          - the normal lit render
 *   1 ORTHO SILHOUETTE             - orthographic projection sized to the
 *                                    studio 6 px/cell check (view height =
 *                                    screenH/6 blocks), flat unlit shading
 *   2 BLOCK IDS / EMISSIVES / COLLIDERS - wireframe collider bounds per
 *                                    titan + the HUD prints each target's
 *                                    material->block table + emissive cells
 *   3 FX CULL RADII                - wireframe rings at each FX emitter's
 *                                    cull radius + FX/SFX telemetry
 *
 * The Renderer consults mode() for the ortho projection + the silhouette
 * uniform; the Hud draws the telemetry panel; this class owns the scene.
 */
public final class NatureShowcase {
   public static final String[] MODES = {
      "LIT",
      "ORTHO SILHOUETTE (6 px/cell)",
      "BLOCK IDS / EMISSIVES / COLLIDERS",
      "FX CULL RADII",
   };

   private static boolean active;
   private static int mode;
   private static int originX, originZ, plazaTop;
   private static final List<int[]> targets = new ArrayList<>(); // {x, y, z, w, h, d} per titan
   private static final List<String> targetLines = new ArrayList<>();
   private static String buildReport = "not built";

   private NatureShowcase() {
   }

   public static boolean active() {
      return active;
   }

   public static int mode() {
      return mode;
   }

   public static String modeName() {
      return MODES[mode];
   }

   public static String buildReport() {
      return buildReport;
   }

   /** Collider/wireframe boxes for mode 2: {x0,y0,z0,x1,y1,z1} per target. */
   public static List<float[]> colliderBoxes() {
      List<float[]> out = new ArrayList<>();
      if (!active) {
         return out;
      }
      for (int[] t : targets) {
         out.add(new float[]{
            (float)(t[0] - t[3] / 2.0), (float)t[1], (float)(t[2] - t[5] / 2.0),
            (float)(t[0] + t[3] / 2.0), (float)(t[1] + t[4]), (float)(t[2] + t[5] / 2.0)});
      }
      return out;
   }

   /** Cull-radius ground rings for mode 3: {cx, cy, cz, r} per emitter. */
   public static List<float[]> cullRings() {
      List<float[]> out = new ArrayList<>();
      if (!active) {
         return out;
      }
      for (String key : NatureFx.ambientEffects().keySet()) {
         NatureFx.Effect fx = NatureFx.ambientEffects().get(key);
         for (int[] t : targets) {
            out.add(new float[]{(float)t[0], (float)(t[1] + 1), (float)t[2], (float)fx.cull});
         }
      }
      return out;
   }

   // ====================================================================
   // SCENE BUILD
   // ====================================================================
   private static int surfaceAt(World w, int x, int z) {
      for (int y = 200; y > 1; y--) {
         if (w.getBlock(x, y, z) > 0) {
            return y + 1;
         }
      }
      return 64;
   }

   /** Force-generate the site's chunks synchronously (the same primitives the
    * headless battery's generate() helper uses - new Chunk + generateTerrain +
    * decorate): /nature must never depend on the async ChunkManager having
    * reached the site, or the whole build silently no-ops on null chunks. */
   private static void ensureSiteChunks(World world, int wx0, int wz0, int wx1, int wz1) {
      int cx0 = Math.floorDiv(wx0, 16), cx1 = Math.floorDiv(wx1, 16);
      int cz0 = Math.floorDiv(wz0, 16), cz1 = Math.floorDiv(wz1, 16);
      for (int cx = cx0; cx <= cx1; cx++) {
         for (int cz = cz0; cz <= cz1; cz++) {
            if (world.chunk(cx, cz) != null) {
               continue;
            }
            bf.world.Chunk c = new bf.world.Chunk(cx, cz);
            world.gen.generateTerrain(c);
            world.map.put(bf.world.Chunk.key(cx, cz), c);
         }
      }
      for (int cx = cx0; cx <= cx1; cx++) {
         for (int cz = cz0; cz <= cz1; cz++) {
            bf.world.Chunk c = world.chunk(cx, cz);
            if (c != null && c.stage == bf.world.Chunk.Stage.TERRAIN) {
               world.gen.decorate(c);
               world.initLight(c);
            }
         }
      }
   }

   /** Build the showcase: plaza (flat ground plane) + waterline bay + S1..S4
    * + the converted prop row, then teleport the player to the viewing deck. */
   public static String enter(World world, Player player) {
      if (world == null || player == null) {
         return "showcase needs a live world + player";
      }
      // the site: 96 blocks +z of the player, on the natural surface (the
      // BenchMode convention - never inside the player's builds)
      int sx = (int)Math.floor(player.x);
      int sz = (int)Math.floor(player.z) + 96;
      // generate the whole site footprint FIRST (plaza + bay + margin) so no
      // build step ever lands on a null chunk
      ensureSiteChunks(world, sx - 16, sz - 48, sx + 128, sz + 48);
      int top = surfaceAt(world, sx, sz);
      targets.clear();
      targetLines.clear();

      // ---- plaza: flat display floor 128x80 (cast_concrete_brut 231),
      //      cleared 48 high, honoring the "flat y=0" ground plane relative
      //      to which the bay's waterline sits 8+ lower (the S2 contract)
      for (int x = sx - 8; x <= sx + 119; x++) {
         for (int z = sz - 40; z <= sz + 39; z++) {
            for (int y = top; y < top + 48; y++) {
               world.setBlock(x, y, z, 0, false);
            }
            world.setBlock(x, top - 1, z, 231, false);
         }
      }

      // ---- the bay: 32x24 basin 10 deep, water-filled to the surface block
      //      (top-1 is the surface water block - the waterline plane is `top`)
      int bayX0 = sx + 88, bayX1 = sx + 119, bayZ0 = sz - 12, bayZ1 = sz + 11;
      for (int x = bayX0; x <= bayX1; x++) {
         for (int z = bayZ0; z <= bayZ1; z++) {
            for (int y = top - 1; y < top + 48; y++) {
               world.setBlock(x, y, z, 0, false);
            }
            world.setBlock(x, top - 11, z, 231, false);
            for (int y = top - 10; y <= top - 1; y++) {
               world.setBlock(x, y, z, 9, false);
            }
         }
      }

      // ---- S1 sluice cedar titan: 24x28x24, 772 cells (anchored stamp)
      int s1x = sx + 20, s1z = sz - 16;
      String s1 = world.gen.landmarks.spawnAtAnchored("tree_sluice_cedar_xl", s1x, top, s1z);
      // ---- S3 conduit strangler titan: 26x30x26, 1571 cells, seed 3307
      int s3x = sx + 52, s3z = sz - 16;
      String s3 = world.gen.landmarks.spawnAtAnchored("tree_conduit_strangler_xl", s3x, top, s3z);
      // ---- S4 rift helix banyan titan: 31x31x31, 2179 cells - POST-1.0,
      //      showcase-only (its stratum plan is postRelease-gated; this stamp
      //      is the ONLY way it appears in a 1.0 world)
      int s4x = sx + 24, s4z = sz + 20;
      String s4 = world.gen.landmarks.spawnAtAnchored("tree_rift_helix_banyan_xl", s4x, top, s4z);
      // ---- S2 abyssal mangrove titan: 28x26x28, 1074 cells, stilt arches
      //      OVER WATER - the authored waterline=8 lands at the bay surface
      //      block (top-1), stilts submerged, flare at the waterline plane
      int s2x = sx + 104, s2z = sz;
      int s2ay = (top - 1) - 8;
      String s2 = world.gen.landmarks.spawnAtAnchored("tree_abyssal_mangrove_xl", s2x, s2ay, s2z);

      bf.world.gen.StructureLoader.Landmark lm;
      lm = world.gen.landmarks.get("tree_sluice_cedar_xl");
      if (lm != null) {
         targets.add(new int[]{s1x, top, s1z, lm.w, lm.h, lm.d});
      }
      lm = world.gen.landmarks.get("tree_conduit_strangler_xl");
      if (lm != null) {
         targets.add(new int[]{s3x, top, s3z, lm.w, lm.h, lm.d});
      }
      lm = world.gen.landmarks.get("tree_rift_helix_banyan_xl");
      if (lm != null) {
         targets.add(new int[]{s4x, top, s4z, lm.w, lm.h, lm.d});
      }
      lm = world.gen.landmarks.get("tree_abyssal_mangrove_xl");
      if (lm != null) {
         targets.add(new int[]{s2x, s2ay, s2z, lm.w, lm.h, lm.d});
      }

      targetLines.add("S1 tree_sluice_cedar_xl      24x28x24  772 cells  mats 168/168/169/169/170/188  POST-1.0: no");
      targetLines.add("S3 tree_conduit_strangler_xl 26x30x26 1571 cells  HOLLOW COURT open, 4 emissive sap conduits (155, light 15)  POST-1.0: no");
      targetLines.add("S4 tree_rift_helix_banyan_xl  31x31x31 2179 cells  HELIX banyan  POST-1.0: YES - showcase-only (stratum 5 gated)");
      targetLines.add("S2 tree_abyssal_mangrove_xl  28x26x28 1074 cells  waterline=8 AT the bay surface, biolum pods (68, light 10)  POST-1.0: no");

      // ---- the 4 converted flora props (variants 44..47) on the plaza rim
      String[] props = {"flora_grove_duskcap_fern", "flora_ashen_bloomthorn_shrub",
         "flora_cap_shelf_mosslet", "flora_cedar_refinery_stand"};
      int propY = top;
      for (int i = 0; i < props.length; i++) {
         int px = sx - 4 + i * 4;
         int pz = sz - 36;
         world.setBlock(px, propY, pz, bf.game.Blocks.FLORA_PROP, false);
         world.setShape(px, propY, pz, (44 + i) << 6);
      }
      targetLines.add("props flora_* (converted, variants 44..47): 4 placed on the plaza rim - "
         + "duskcap fern 108 tris / bloomthorn 108 / mosslet 72 / cedar stand 120 (cap 400)");

      // float_props/: the studio folder was not delivered - honest report
      targetLines.add("float_props/: NOT DELIVERED to this repo - 0 model-track float props placed (drop-in when they arrive)");

      // ---- teleport the player to the viewing deck, FRAMED on the plaza
      // (the engine yaw law: view dir = (sin(yaw), -cos(yaw)), so
      // yaw = atan2(dx, -dz) toward the display center)
      player.x = sx - 6.0;
      player.y = top + 3.0;
      player.z = sz + 36.0;
      player.vx = 0.0;
      player.vy = 0.0;
      player.vz = 0.0;
      double r20dx = (sx + 44.0) - player.x;
      double r20dz = (sz - 10.0) - player.z;
      player.yaw = (float)Math.atan2(r20dx, -r20dz);
      player.pitch = -0.18F;

      active = true;
      mode = 0;
      originX = sx;
      originZ = sz;
      plazaTop = top;
      NatureFx.refreshAmbient(world, player.x, player.y, player.z);
      buildReport = "nature showcase built at " + sx + "," + top + "," + sz
         + " | S1: " + s1 + " | S3: " + s3 + " | S4(gated): " + s4 + " | S2(waterline): " + s2;
      return "[nature] " + MODES[mode] + " - built. /nature mode 0..3 switches the display. "
         + "S4 is POST-1.0 (showcase-only). " + NatureFx.telemetryLine();
   }

   /** /nature mode N - the single display-mode switcher. */
   public static String setMode(int m) {
      if (!active) {
         return "[nature] build first: /nature";
      } else if (m < 0 || m >= MODES.length) {
         return "[nature] mode must be 0.." + (MODES.length - 1) + " (got " + m + ")";
      } else {
         mode = m;
         return "[nature] display mode " + m + ": " + MODES[m];
      }
   }

   /** The telemetry panel lines (Hud draws them; GLGate captures them). */
   public static List<String> hudLines() {
      List<String> out = new ArrayList<>();
      if (!active) {
         return out;
      }
      out.add("NATURE SHOWCASE - mode " + mode + ": " + MODES[mode]);
      for (String t : targetLines) {
         out.add(t);
      }
      out.add(NatureFx.telemetryLine());
      out.add(bf.audio.SfxV2.telemetryLine());
      if (mode == 1) {
         out.add("ortho view height = screenH/6 blocks (the studio 6 px/cell silhouette check)");
      }
      if (mode == 2) {
         out.add("colliders: " + targets.size() + " titan bounds drawn; emissives render lit (S2 pods, S3 conduits, S4 shear)");
      }
      if (mode == 3) {
         out.add("cull rings: " + cullRings().size() + " emitter radii drawn");
      }
      return out;
   }
}
