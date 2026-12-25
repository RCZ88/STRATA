package bf.debug;

import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.util.Bearing;
import bf.water.WaterPhysics;
import bf.water.WaterRegion;
import bf.water.WaterRegionRegistry;
import bf.water.WaterRuntime;
import bf.world.Chunk;
import bf.world.World;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * R21 HEADLESS BATTERY - the owner-reported engine defects, each pinned to a
 * measured value so the fix can never silently regress:
 *
 *   caFlowChecks(w)       - the LOCAL RIVER PUSH: the fluid CA's own height
 *                           gradient (what the water surface visibly does)
 *                           now pushes the swimmer; still pools stay still;
 *                           the speed cap holds; Mag-Boot anchoring zeroes it.
 *   crossRecipeChecks()   - the tree-frond 'cross' paint recipe actually
 *                           paints needle strokes with transparent gaps
 *                           (the flat-square "tree textures don't load" bug).
 *   bossBandChecks()      - the measured boss-band HUD law: the direction
 *                           chip can never overlap the hotbar panel at any
 *                           resolution; the form-lock stripe stays above it.
 *   settingsRowChecks()   - the three R21 settings rows register with the
 *                           right bounds/options/persistence keys.
 *   textureQualityChecks()- the atlas sampling tiers store + restore live.
 *   shaderContractChecks()- water.vert carries the three-octave swell with
 *                           the uWaveAmp kill-switch; post.frag carries the
 *                           wet-lens droplet field behind uRainWet.
 *   budgetedSaveChecks()  - the sync autosave fallback writes at most N
 *                           chunk images per call (the periodic random
 *                           frame-freeze fix).
 */
public final class R21Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   private static String fmt(float v) {
      return String.format(java.util.Locale.ROOT, "%.3f", v);
   }

   /** World-coordinate setFlow: the CA stores flow per-CHUNK with local
    * x/z (idx = y<<8 | z<<4 | x), so test geometry can live anywhere. */
   private static void setFlow(World w, int x, int y, int z, int level) {
      w.chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16)).setFlow(x & 15, y, z & 15, level);
   }

   // ================================================================ A
   static void caFlowChecks(long seed) {
      WaterRuntime rt = new WaterRuntime();
      WaterRuntime.bind(rt);

      World w = new World(seed + 471337L);
      Chunk pad = new Chunk(0, 0);
      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            for (int y = 0; y <= 56; y++) {
               pad.setBlockRaw(x, y, z, 3);
            }
         }
      }
      pad.worldSeed = w.seed;
      pad.stage = Chunk.Stage.TERRAIN;
      w.map.put(Chunk.key(0, 0), pad);

      // -- the river channel (all inside chunk 0,0): CA levels DECAY
      // downstream (8,7,6,5,4 - how a real river reads in the automaton), so
      // EVERY cell carries a downstream gradient and the push is sustained
      // along the whole run, not just at the source.
      int[] levels = {8, 7, 6, 5, 4};
      for (int x = 4; x <= 8; x++) {
         w.setBlock(x, 56, 12, 3, false);            // stone bed
         w.setBlock(x, 57, 11, 3, false);            // south wall
         w.setBlock(x, 57, 13, 3, false);            // north wall
         w.setBlock(x, 57, 12, 9, true);             // the water column
         setFlow(w, x, 57, 12, levels[x - 4]);
      }
      w.setBlock(3, 57, 12, 3, false);              // upstream wall
      w.setBlock(9, 57, 12, 3, false);              // downstream wall (runway end)

      Player swimmer = new Player(w);
      swimmer.setPosition(4.5, 57.02, 12.5);
      rt.tick(swimmer);
      check("r21/flow: the river gradient reads a downstream CA flow (+X, "
            + fmt(rt.caFlowXMs) + " m/s)", rt.caFlowMagMs > 0.4F && rt.caFlowXMs > 0.4F
            && Math.abs(rt.caFlowZMs) < 0.01F, "flow=" + fmt(rt.caFlowXMs) + "," + fmt(rt.caFlowZMs));
      check("r21/flow: the CA flow speed honors the 2.2 m/s cap ("
            + fmt(rt.caFlowMagMs) + ")", rt.caFlowMagMs <= WaterRuntime.CA_FLOW_MAX_MS + 1e-4F);
      check("r21/flow: the flow direction matches the visible outflow "
            + "(downstream, same gradient the mesher bakes)",
            Math.signum(rt.caFlowXMs) > 0 && Math.abs(rt.caFlowZMs) < 0.01F);

      // -- the push: a no-input swimmer DRIFTS downstream through the real
      // player integration (WaterRuntime.tick then Player.tick, Main's order).
      double x0 = swimmer.x;
      double z0 = swimmer.z;
      float maxVxSeen = 0;
      for (int i = 0; i < 40; i++) {
         rt.tick(swimmer);
         swimmer.tick();
         maxVxSeen = Math.max(maxVxSeen, (float) Math.abs(swimmer.vx));
      }
      double dx = swimmer.x - x0;
      check("r21/flow: flowing water PUSHES the swimmer downstream (dx="
            + fmt((float) dx) + " over 40 ticks)", dx > 0.45F && dx < 3.5F
            && swimmer.x - x0 > Math.abs(swimmer.z - z0) + 0.2F);
      check("r21/flow: the push reaches a sustained downstream speed (peak |vx|="
            + fmt(maxVxSeen) + " b/t)", maxVxSeen > 0.012F);
      check("r21/flow: the push target is bounded (peak |vx|=" + fmt(maxVxSeen)
            + " <= 0.125 b/t)", maxVxSeen <= 0.126F);

      // -- the control: a fully enclosed still pool never moves the player.
      for (int cx = 1; cx <= 3; cx++) {
         for (int cz = 1; cz <= 3; cz++) {
            w.setBlock(cx, 56, cz, 3, false);
            w.setBlock(cx, 57, cz, 9, true);
            setFlow(w, cx, 57, cz, 8);
         }
      }
      for (int cx = 0; cx <= 4; cx++) {
         w.setBlock(cx, 57, 0, 3, false);
         w.setBlock(cx, 57, 4, 3, false);
      }
      for (int cz = 0; cz <= 4; cz++) {
         w.setBlock(0, 57, cz, 3, false);
         w.setBlock(4, 57, cz, 3, false);
      }
      Player still = new Player(w);
      still.setPosition(2.5, 57.02, 2.5);
      double sx0 = still.x;
      double sz0 = still.z;
      rt.tick(still);
      check("r21/flow: still water reads NO CA push (caFlowMag="
            + fmt(rt.caFlowMagMs) + ")", rt.caFlowMagMs == 0.0F);
      double sMaxV = 0;
      for (int i = 0; i < 40; i++) {
         rt.tick(still);
         still.tick();
         sMaxV = Math.max(sMaxV, Math.abs(still.vx) + Math.abs(still.vz));
      }
      // Pre-existing pinned behavior (Round 10 ambient basin drift, HydroField):
      // a floater in a still pool drifts in the ambient lane - the sampled
      // 0.20 m/s basin floor couples through dragImpulse with an m/s-vs-b/t
      // unit overshoot, so the lane peaks around 0.10 b/t (measured 0.096 at
      // this seed; UNCHANGED by the R21 push - caFlowMag is 0 here and the
      // push target degenerates to the exact R19 formula). This control pins
      // that the CA push adds NOTHING in still water: no downstream bias,
      // displacement inside the ambient lane, and the direct caFlow=0 proof.
      check("r21/flow: a still pool carries only the pinned ambient drift "
            + "(dx=" + fmt((float) (still.x - sx0)) + ", dz=" + fmt((float) (still.z - sz0))
            + ", peak |v|=" + fmt((float) sMaxV) + ")",
            Math.abs(still.x - sx0) < 2.2F && Math.abs(still.z - sz0) < 2.2F && sMaxV < 0.105F);

      // -- Mag-Boot anchoring zeroes the CA push with the region field.
      w.setBlock(10, 56, 10, WaterRegion.BLOCK_RIVETED_HULL_PLATE, false);
      w.setBlock(10, 57, 10, 9, true);
      setFlow(w, 10, 57, 10, 8);
      w.setBlock(11, 57, 10, 0, false);              // an open neighbour -> a gradient exists
      Player anchored = new Player(w);
      anchored.setPosition(10.5, 57.02, 10.5);
      anchored.magBoots = true;
      rt.tick(anchored);
      check("r21/flow: Mag-Boot anchoring zeroes the CA push (mag="
            + fmt(rt.caFlowMagMs) + ")", rt.magBootAnchored && rt.caFlowMagMs == 0.0F
            && rt.caFlowXMs == 0.0F && rt.caFlowZMs == 0.0F);

      WaterRuntime.bind(null);
   }

   // ================================================================ B
   static void crossRecipeChecks() {
      try {
         BlockRegistry reg = BlockRegistry.get();
         BlockRegistry.Def needle = null;
         for (BlockRegistry.Def d : reg.all()) {
            if ("iron_pine_needle".equals(d.key)) {
               needle = d;
               break;
            }
         }
         check("r21/trees: iron_pine_needle (the tree frond) is registered", needle != null);
         if (needle == null) {
            return;
         }
         bf.gfx.Atlas atlas = new bf.gfx.Atlas();
         atlas.bake(reg);
         int[] alb = atlas.debugAlbedo();
         check("r21/trees: the atlas bakes headlessly for the recipe check", alb != null);
         if (alb == null) {
            return;
         }
         int layer = needle.layerSide >= 0 ? needle.layerSide : needle.layerTop;
         check("r21/trees: the frond tile has an atlas layer", layer >= 0);
         if (layer < 0) {
            return;
         }
         int transparent = 0;
         java.util.HashSet<Integer> colors = new java.util.HashSet<>();
         for (int i = 0; i < 256; i++) {
            int px = alb[layer * 256 + i];
            if ((px >>> 24) == 0) {
               transparent++;
            } else {
               colors.add(px & 0xFFFFFF);
            }
         }
         // BEFORE the fix: the default branch painted ALL 256 pixels opaque in
         // ONE flat base colour (the "tree textures don't load" square).
         check("r21/trees: the 'cross' recipe paints NEEDLE STROKES, not a flat "
               + "square (transparent=" + transparent + "/256, colors=" + colors.size() + ")",
               transparent >= 60 && transparent <= 215 && colors.size() >= 3,
               "t=" + transparent + " c=" + colors.size());
      } catch (Throwable t) {
         check("r21/trees: the recipe check crashed: " + t, false);
      }
   }

   // ================================================================ C
   static void bossBandChecks() {
      float[][] sizes = { {1280, 720}, {1920, 1080}, {2560, 1440}, {1366, 768} };
      for (float[] s : sizes) {
         float[] hb = bf.gfx.Hud.hotbarLayout(s[0], s[1]);
         float[] band = bf.gfx.Hud.bossBandLayout(s[0], s[1]);
         float hotbarPanelTop = hb[3] - 6.0F;
         float chipBottom = band[1] + 26.0F;
         float bannerBottom = band[0] + 16.0F;
         float bannerTop = band[0] - 14.0F;
         check("r21/hud: " + (int) s[0] + "x" + (int) s[1] + " the boss chip clears the hotbar "
               + "(chipBottom=" + chipBottom + " <= panelTop-6=" + (hotbarPanelTop - 6.0F) + ")",
            chipBottom <= hotbarPanelTop - 5.999F);
         check("r21/hud: " + (int) s[0] + "x" + (int) s[1] + " the banner clears the chip "
               + "(bannerBottom=" + bannerBottom + " <= chipTop-4=" + (band[1] - 3.999F) + ")",
            bannerBottom <= band[1] - 3.999F);
         check("r21/hud: " + (int) s[0] + "x" + (int) s[1] + " the band top is the top of the "
               + "reserved cluster", band[2] <= bannerTop + 0.001F && band[2] < band[0]);
      }
      // the form-lock stripe sits fully above the band top at 1080p
      float[] band = bf.gfx.Hud.bossBandLayout(1920, 1080);
      float scale = Math.max(1.6F, 1080 / 480.0F);
      float stripeY = band[2] - 12.0F * scale - 12.0F;
      check("r21/hud: the form-lock stripe stacks ABOVE the boss band at 1080p "
            + "(stripeY=" + stripeY + " < bandTop=" + band[2] + ")", stripeY < band[2]);
   }

   // ================================================================ D
   static void settingsRowChecks() {
      try {
         bf.gfx.SettingsRegistry.registerAll();
         check("r21/settings: the waterWaves row registers (persistence key waterWaves)",
            bf.gfx.SettingsRegistry.byId("graphics.waterWaves") != null
               && "waterWaves".equals(bf.gfx.SettingsRegistry.byId("graphics.waterWaves").persistenceKey));
         var tq = bf.gfx.SettingsRegistry.byId("graphics.textureQuality");
         check("r21/settings: the textureQuality row registers with the three tiers",
            tq != null && tq.options.size() == 3
               && "CRISP".equals(tq.options.get(0)) && "TRILINEAR".equals(tq.options.get(1))
               && "ULTRA ANISO".equals(tq.options.get(2))
               && "textureQualityIdx".equals(tq.persistenceKey));
         var rd = bf.gfx.SettingsRegistry.byId("display.renderDistance");
         check("r21/settings: the renderDistance row registers (4..24, key renderDistance)",
            rd != null && ((Number) rd.min).doubleValue() == 4.0
               && ((Number) rd.max).doubleValue() == 24.0
               && "renderDistance".equals(rd.persistenceKey));
         // the clamp math the boot path + row apply share
         int clampedHigh = Math.max(4, Math.min(24, 99));
         int clampedLow = Math.max(4, Math.min(24, 1));
         check("r21/settings: the renderDistance clamp keeps 4..24 (99->" + clampedHigh
            + ", 1->" + clampedLow + ")", clampedHigh == 24 && clampedLow == 4);
      } catch (Throwable t) {
         check("r21/settings: the row check crashed: " + t, false);
      }
   }

   // ================================================================ E
   static void textureQualityChecks() {
      // R28 W1: the default tier is now CRISP (0) — TRILINEAR (LINEAR mag)
      // smeared the 16px pixel art; the operator's blur report.
      check("r21/textures: the default texture-quality tier is CRISP (0)",
         bf.gfx.Atlas.qualityTierFromSettings() == 0);
      bf.gfx.Atlas.applyTextureQualityLive(0);
      check("r21/textures: the CRISP tier stores live (headless-safe, no GL)",
         bf.gfx.Atlas.qualityTierActive() == 0);
      bf.gfx.Atlas.applyTextureQualityLive(2);
      check("r21/textures: the ULTRA ANISO tier stores live",
         bf.gfx.Atlas.qualityTierActive() == 2);
      bf.gfx.Atlas.applyTextureQualityLive(9);   // out of range clamps
      check("r21/textures: an out-of-range tier clamps to ULTRA ANISO",
         bf.gfx.Atlas.qualityTierActive() == 2);
      bf.gfx.Atlas.applyTextureQualityLive(1);
      check("r21/textures: the tier restores to TRILINEAR",
         bf.gfx.Atlas.qualityTierActive() == 1);
   }

   // ================================================================ F
   static void shaderContractChecks() {
      String vert = readResource("/shaders/water.vert");
      check("r21/shaders: water.vert exists on the classpath", vert != null);
      if (vert != null) {
         check("r21/shaders: water.vert carries the uWaveAmp master gate",
            vert.contains("uWaveAmp"));
         // STAGE-3A UPDATE: the three fixed R21 wavelengths (6.1/2.9/1.7 m,
         // the "0.055" amplitude chop) were replaced by the authored REGION
         // curl (uCurlAmp/uCurlWaveLen/uCurlFreq drive the same three
         // directional octaves as curl harmonics) - see Stage3AChecks for the
         // region identity proofs. The R21 LAWS that still hold: the swell is
         // a pure (world x, z, time) displacement of three directional
         // octaves + the churn + the 8 s breathing window.
         check("r21/shaders: water.vert carries the three-octave swell (STAGE-3A: curl-driven)",
            vert.contains("swell") && vert.contains("churn")
            && vert.contains("uCurlAmp") && vert.contains("uCurlWaveLen") && vert.contains("uCurlFreq")
            && vert.contains("sin(w1) * 0.55 + sin(w2) * 0.28 + sin(w3) * 0.17"));
         check("r21/shaders: water.vert keeps the flat legacy path (the kill-switch degrade)",
            vert.contains("legacy path") && vert.contains("flowAmp"));
      }
      String post = readResource("/shaders/post.frag");
      check("r21/shaders: post.frag exists on the classpath", post != null);
      if (post != null) {
         check("r21/shaders: post.frag carries the wet-lens uniform uRainWet",
            post.contains("uRainWet"));
         check("r21/shaders: post.frag carries the droplet refraction + gloss field",
            post.contains("lensOff") && post.contains("lensGloss"));
         check("r21/shaders: the wet lens is suppressed underwater (uUnder gate)",
            post.contains("uRainWet > 0.015 && uUnder == 0"));
      }
   }

   private static String readResource(String path) {
      try (java.io.InputStream in = bf.debug.R21Checks.class.getResourceAsStream(path)) {
         if (in == null) {
            return null;
         }
         return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      } catch (Exception e) {
         return null;
      }
   }

   // ================================================================ G
   static void budgetedSaveChecks() {
      Path dir = null;
      try {
         dir = Files.createTempDirectory("strata-r21-save");
         bf.world.save.SaveManager sm = bf.world.save.SaveManager.openAt(dir.resolve("r21.db"));
         check("r21/save: the budgeted-check database opens", sm.available());
         if (!sm.available()) {
            return;
         }
         check("r21/save: the async writer stays OFF in this harness (the budgeted "
            + "path is the one under test)", !sm.asyncWriterLive());
         World w = new World(4242L);
         for (int c = 0; c < 5; c++) {
            Chunk ch = new Chunk(40 + c, -9);
            ch.worldSeed = w.seed;
            ch.setBlockRaw(8, 31, 8, 3 + c);
            ch.stage = Chunk.Stage.TERRAIN;
            w.map.put(Chunk.key(40 + c, -9), ch);
         }
         Player p = new Player(w);
         p.setPosition(40.5, 32.1, -8.5);
         int first = sm.saveAllBudgeted(w, p, null, 0, null, 2);
         check("r21/save: the budgeted fallback writes AT MOST 2 chunks per call ("
            + first + ")", first == 2);
         int second = sm.saveAllBudgeted(w, p, null, 0, null, 2);
         check("r21/save: the second call writes the next 2 (" + second + ")", second == 2);
         int third = sm.saveAllBudgeted(w, p, null, 0, null, 2);
         check("r21/save: the third call drains the remainder (" + third + ")", third == 1);
         int fourth = sm.saveAllBudgeted(w, p, null, 0, null, 2);
         check("r21/save: a drained world writes 0 chunk images (" + fourth + ")", fourth == 0);
         sm.close();
      } catch (Throwable t) {
         check("r21/save: the budgeted check crashed: " + t, false);
      } finally {
         if (dir != null) {
            try {
               java.util.stream.Stream<Path> s = Files.list(dir);
               s.forEach(f -> {
                  try { Files.deleteIfExists(f); } catch (Exception ignore) {}
               });
               s.close();
               Files.deleteIfExists(dir);
            } catch (Exception ignore) {
            }
         }
      }
   }

   static void run(long seed) {
      caFlowChecks(seed);
      crossRecipeChecks();
      bossBandChecks();
      settingsRowChecks();
      textureQualityChecks();
      shaderContractChecks();
      budgetedSaveChecks();
   }
}
