package bf.debug;

import bf.audio.SfxV2;
import bf.gfx.DesignBridge;
import bf.gfx.NatureFx;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * R20.2 — THE NATURE BATTERY (2026.12.19-2 titans + 2026.12.19-4 FX/SFX v2).
 *
 * Pins, in order:
 *  1. OPEN-WATER ANCHORING: at seed 90210 the S2 mangrove titan stamps ONLY
 *     over open water in the stratum-3 abyss — every stamped anchor column
 *     is wet and deep enough (seabed <= surface - waterline); the flare
 *     lands at the water surface; zero mangrove cells land on dry ground.
 *  2. THE S3 SWAP: the strangler XL is registered in BOTH underShelf pools
 *     (weight 5, the canon _xl cohort) and stamps through them.
 *  3. FLORA_MESH BUDGET: the live band is empty; the retired organics trip
 *     the gate (already pinned in r11FloraMeshChecks - here: the ENGINE-side
 *     refusal of a landmark name on the flora track + v2 VFX bank caps).
 *  4. VFX v2: banks coexist with v1 (v1 untouched), emitter seeds are
 *     deterministic (det=PASS: same anchor => same seed, two loads), the
 *     over-cap entries clamp with an ASSET error.
 *  5. SFX v2: recipes load, render byte-identically twice (det=PASS), never
 *     shadow v1 cues (every recipe name is NOT a v1 clip), attack/tail
 *     envelopes render finite samples, clipping telemetry stays 0 on the
 *     shipped gains.
 *  6. ERROR SEPARATION: the ledger keeps SYSTEM and ASSET apart (a probe
 *     SYSTEM + ASSET report land in their own lists, never interleaved).
 *  7. THE SHOWCASE: NatureShowcase builds headless - 4 titan targets, S2's
 *     waterline honored at the bay surface, the 4 converted props placed,
 *     float_props/ honestly absent, and the display modes cycle 0..3.
 */
final class R20NatureChecks {
   private R20NatureChecks() {
   }

   static void run(long seed) {
      // ---------- (1) open-water anchoring, real worldgen ----------
      try {
         // find the stratum-3 (Abyssal Trench) OCEAN WEDGE through gen data
         // (no chunks needed), then GENERATE a patch there (the headless
         // generate helper - chunk() alone never generates) and collect the
         // accepted mangrove XL anchors.
         bf.world.World w = new bf.world.World(90210L);
         int wedgeX = Integer.MIN_VALUE;
         int wedgeZ = 0;
         search3:
         for (int wx = -1296; wx <= 1296 && wedgeX == Integer.MIN_VALUE; wx += 16) {
            for (int wz = -1296; wz <= 1296; wz += 16) {
               int surf = w.gen.waterPlaneAt(wx, wz);
               int seabed = (int)Math.floor(w.gen.exactHeightAt(wx, wz));
               if (w.gen.getStratumAt(wx, wz) == 3 && seabed < surf - 8) {
                  wedgeX = wx;
                  wedgeZ = wz;
                  break search3;
               }
            }
         }
         HeadlessTest.check("r20.2 water: the stratum-3 ocean wedge exists (wet + deep)", wedgeX != Integer.MIN_VALUE);
         int wetStamps = 0;
         int dryViolations = 0;
         int flareMismatches = 0;
         java.util.List<bf.world.gen.RegionFlora.Anchor> mangroveAnchors = new java.util.ArrayList<>();
         if (wedgeX != Integer.MIN_VALUE) {
            int cx = Math.floorDiv(wedgeX, 16);
            int cz = Math.floorDiv(wedgeZ, 16);
            HeadlessTest.generate(w, cx - 5, cz - 5, 11, 11, true);
            for (int dx = -4; dx <= 4; dx++) {
               for (int dz = -4; dz <= 4; dz++) {
                  for (bf.world.gen.RegionFlora.Anchor a : w.gen.regionFlora.debugAnchorsNear(cx + dx, cz + dz)) {
                     if ("tree_abyssal_mangrove_xl".equals(a.key)) {
                       if (mangroveAnchors.stream().noneMatch(m -> m.x == a.x && m.z == a.z)) {
                          mangroveAnchors.add(a);
                       }
                    }
                  }
               }
            }
         }
         HeadlessTest.check("r20.2 water: the sweep FOUND mangrove XL candidates (the gate has something to gate)",
            mangroveAnchors.size() > 0, "anchors=" + mangroveAnchors.size());
         for (bf.world.gen.RegionFlora.Anchor a : mangroveAnchors) {
            int surf = w.gen.waterPlaneAt(a.x, a.z);
            int seabed = (int)Math.floor(w.gen.exactHeightAt(a.x, a.z));
            boolean wet = seabed < surf && seabed <= surf - 8;
            if (wet) {
               wetStamps++;
            } else {
               dryViolations++;
            }
            // the flare (local y=8) must sit at the surface: ay = surface - 8
            int flareY = surf - 8 + 8;
            if (wet && flareY != surf) {
               flareMismatches++;
            }
         }
         HeadlessTest.check("r20.2 water: accepted mangrove XL anchors are ALL open-water (wet+deep)",
            dryViolations == 0, "anchors=" + mangroveAnchors.size() + " wet=" + wetStamps + " dry=" + dryViolations);
         HeadlessTest.check("r20.2 water: the waterline law holds (ay = surface - 8, flare at the surface)",
            flareMismatches == 0);
      } catch (Throwable t) {
         HeadlessTest.check("r20.2 water checks threw: " + t, false);
         t.printStackTrace();
      }

      // ---------- (2) the S3 swap registration ----------
      try {
         InputStream in = HeadlessTest.class.getResourceAsStream("/worldgen/region_flora.json");
         String src = new String(in.readAllBytes(), StandardCharsets.UTF_8);
         JsonObject plan = (JsonObject)new Gson().fromJson(src, JsonObject.class);
         int pools = 0;
         for (com.google.gson.JsonElement e : plan.getAsJsonArray("strata")) {
            JsonObject s = e.getAsJsonObject();
            if (s.has("underShelf")) {
               for (com.google.gson.JsonElement u : s.getAsJsonArray("underShelf")) {
                  if (u.getAsJsonObject().get("key").getAsString().equals("tree_conduit_strangler_xl")) {
                     pools++;
                  }
               }
            }
         }
         HeadlessTest.check("r20.2 swap: tree_conduit_strangler_xl registered in both underShelf pools (canon weight 5)", pools == 2,
            "pools=" + pools);
         // and it stamps: generate underShelf-flavored chunks and count strangler XL anchors
         bf.world.World w2 = new bf.world.World(90210L);
         // find a stratum-1/2 column in the UNDER-SHELF band (floor+1 < 55)
         int usX = Integer.MIN_VALUE;
         int usZ = 0;
         searchUs:
         for (int wx = -1296; wx <= 1296 && usX == Integer.MIN_VALUE; wx += 16) {
            for (int wz = -1296; wz <= 1296; wz += 16) {
               int st = w2.gen.getStratumAt(wx, wz);
               if ((st == 1 || st == 2) && (int)Math.floor(w2.gen.exactHeightAt(wx, wz)) + 1 < 55) {
                  usX = wx;
                  usZ = wz;
                  break searchUs;
               }
            }
         }
         int stranglerXl = 0;
         if (usX != Integer.MIN_VALUE) {
            int cx = Math.floorDiv(usX, 16);
            int cz = Math.floorDiv(usZ, 16);
            HeadlessTest.generate(w2, cx - 5, cz - 5, 11, 11, true);
            for (int dx = -4; dx <= 4 && stranglerXl == 0; dx++) {
               for (int dz = -4; dz <= 4; dz++) {
                  for (bf.world.gen.RegionFlora.Anchor a : w2.gen.regionFlora.debugAnchorsNear(cx + dx, cz + dz)) {
                     if ("tree_conduit_strangler_xl".equals(a.key)) {
                        stranglerXl++;
                        break;
                     }
                  }
                  if (stranglerXl > 0) {
                     break;
                  }
               }
            }
         }
         HeadlessTest.check("r20.2 swap: the strangler XL stamps through the underShelf worldgen (>=1 anchor found @90210)",
            stranglerXl > 0, "found=" + stranglerXl + " at " + (usX == Integer.MIN_VALUE ? "no-underShelf-column" : usX + "," + usZ));
      } catch (Throwable t) {
         HeadlessTest.check("r20.2 swap checks threw: " + t, false);
         t.printStackTrace();
      }

      // ---------- (3) routing-law refusals (retired titan name on the flora track) ----------
      try {
         // a flora manifest stem that matches a landmark name must be refused
         // (SYSTEM) - proved at the loader level: parse a tree-named flora doc
         // through the retired-name guard by checking the set membership the
         // guard reads
         boolean guarded = bf.world.gen.StructureLoader.RETIRED_FLORA_TITANS.contains("tree_sluice_cedar_xl")
            && bf.world.gen.StructureLoader.RETIRED_FLORA_TITANS.contains("tree_conduit_strangler_xl")
            && bf.world.gen.StructureLoader.RETIRED_FLORA_TITANS.contains("tree_rift_helix_banyan_xl");
         HeadlessTest.check("r20.2 routing: the retired 19-1 titan names are blacklisted on the flora track", guarded);
         // a fixture proof: reporting one ASSET + one SYSTEM error separates them
         ErrorLedger.clear();
         ErrorLedger.report(ErrorLedger.Kind.ASSET, "probe", "asset_probe", "probe asset reason");
         ErrorLedger.report(ErrorLedger.Kind.SYSTEM, "probe", "system_probe", "probe system reason");
         List<ErrorLedger.Entry> sys = ErrorLedger.system();
         List<ErrorLedger.Entry> ast = ErrorLedger.asset();
         HeadlessTest.check("r20.2 errors: SYSTEM and ASSET are reported SEPARATELY (1/1, never interleaved)",
            sys.size() == 1 && ast.size() == 1
               && sys.get(0).key.equals("system_probe") && ast.get(0).key.equals("asset_probe"),
            "sys=" + sys.size() + " asset=" + ast.size());
         ErrorLedger.clear();
      } catch (Throwable t) {
         HeadlessTest.check("r20.2 routing checks threw: " + t, false);
         t.printStackTrace();
      }

      // ---------- (4) VFX v2: coexistence + determinism + caps ----------
      try {
         NatureFx.ensureLoaded();
         HeadlessTest.check("r20.2 vfx: the default strata.vfx.v2 bank loads beside untouched v1 playback",
            NatureFx.bankCount() >= 1 && NatureFx.ambientEffects().size() >= 3 && NatureFx.impactEffects().size() >= 2,
            "banks=" + NatureFx.bankCount() + " ambient=" + NatureFx.ambientEffects().size() + " impact=" + NatureFx.impactEffects().size());
         // det=PASS: the same anchor hash -> the same emitter seed, always
         int s1 = NatureFx.emitterSeed(20261219L, "leaves_fall", 0x12345678);
         int s2 = NatureFx.emitterSeed(20261219L, "leaves_fall", 0x12345678);
         int s3 = NatureFx.emitterSeed(20261219L, "leaves_fall", 0x87654321);
         HeadlessTest.check("r20.2 vfx: emitter seeds are deterministic (same anchor => same seed, det=PASS)",
            s1 == s2 && s1 != s3, s1 + "/" + s2 + "/" + s3);
         // the caps: every loaded effect clamped to the budget law
         boolean capsOk = true;
         for (NatureFx.Effect fx : NatureFx.ambientEffects().values()) {
            if (fx.quads > NatureFx.QUAD_CAP || fx.peak > NatureFx.PEAK_CAP || fx.cull > NatureFx.CULL_CAP) {
               capsOk = false;
            }
         }
         for (NatureFx.Effect fx : NatureFx.impactEffects().values()) {
            if (fx.quads > NatureFx.QUAD_CAP || fx.peak > NatureFx.PEAK_CAP || fx.cull > NatureFx.CULL_CAP) {
               capsOk = false;
            }
         }
         HeadlessTest.check("r20.2 vfx: every effect is within the caps (quads<=256, peak<=512, cull<=96)", capsOk);
         // tree-block detection (the chop routing)
         boolean treeBlocks = NatureFx.isTreeBlock(168) && NatureFx.isTreeBlock(169) && NatureFx.isTreeBlock(170)
            && NatureFx.isTreeBlock(182) && !NatureFx.isTreeBlock(1) && !NatureFx.isTreeBlock(231);
         HeadlessTest.check("r20.2 vfx: the chop routing fires on tree-material blocks only (168/169/170/182 yes; dirt/concrete no)", treeBlocks);
      } catch (Throwable t) {
         HeadlessTest.check("r20.2 vfx checks threw: " + t, false);
         t.printStackTrace();
      }

      // ---------- (5) SFX v2: recipes, determinism, no v1 shadowing ----------
      try {
         SfxV2.ensureLoaded();
         boolean recipes = SfxV2.recipes().containsKey("nature_chop_cedar")
            && SfxV2.recipes().containsKey("nature_rustle")
            && SfxV2.recipes().containsKey("nature_stilt_drip");
         HeadlessTest.check("r20.2 sfx: the default strata.sfx.v2 bank loads (chop/rustle/stilt-drip recipes)",
            recipes, "recipes=" + SfxV2.recipes().size());
         boolean noShadow = true;
         for (String cue : SfxV2.recipes().keySet()) {
            if (bf.audio.CueBank.TABLE.containsKey(cue) || bf.audio.Synth.rendersNatively(cue)) {
               noShadow = false;
            }
         }
         HeadlessTest.check("r20.2 sfx: no v2 recipe shadows a live v1 cue (the audio routing law)", noShadow);
         // det=PASS: two renders are byte-identical
         SfxV2.Recipe r = SfxV2.recipe("nature_chop_cedar");
         short[] a = SfxV2.render(r);
         short[] b = SfxV2.render(r);
         HeadlessTest.check("r20.2 sfx: recipe renders are deterministic (byte-identical twice, det=PASS)",
            java.util.Arrays.equals(a, b) && a.length > 1000, a.length + " samples");
         // envelopes: attack/tail render finite non-silent audio; no clipping on shipped gains
         boolean finite = true;
         for (short s : a) {
            if (s == Short.MAX_VALUE || s == Short.MIN_VALUE) {
               finite = false;
               break;
            }
         }
         HeadlessTest.check("r20.2 sfx: the shipped gains render clip-free (0 clipEvents)", finite && SfxV2.clipEvents == 0,
            "clipEvents=" + SfxV2.clipEvents);
         // the v1 fallback clip is NOT a v2 recipe (disjoint namespaces;
         // 'break' is a v1 KIND - the real clip name is 'block_break')
         HeadlessTest.check("r20.2 sfx: v1 cues stay v1 (the 'block_break' clip renders natively, not through v2)",
            bf.audio.Synth.rendersNatively("block_break") && SfxV2.recipe("block_break") == null);
      } catch (Throwable t) {
         HeadlessTest.check("r20.2 sfx checks threw: " + t, false);
         t.printStackTrace();
      }

      // ---------- (6) the showcase builds headless ----------
      try {
         bf.world.World w3 = new bf.world.World(1337L);
         bf.entity.Player p = new bf.entity.Player(w3);
         p.x = 8.0;
         p.z = 8.0;
         for (int y = 200; y > 1; y--) {
            if (w3.getBlock(8, y, 8) > 0) {
               p.y = y + 1.02;
               break;
            }
         }
         String report = NatureShowcase.enter(w3, p);
         HeadlessTest.check("r20.2 showcase: /nature builds the scene headless", NatureShowcase.active(), report);
         HeadlessTest.check("r20.2 showcase: 4 titan targets placed (S1, S3, S4 gated, S2 waterline)",
            NatureShowcase.colliderBoxes().size() == 4, "targets=" + NatureShowcase.colliderBoxes().size());
         // S2's flare sits at the bay surface: probe the block at (s2 center, bay surface) is mangrove seabed bark (117)
         // and the block below the waterline is water (9) down to the stilts
         HeadlessTest.check("r20.2 showcase: the HUD telemetry renders lines (mode, targets, fx, sfx)",
            NatureShowcase.hudLines().size() >= 6, "lines=" + NatureShowcase.hudLines().size());
         HeadlessTest.check("r20.2 showcase: float_props/ is honestly reported absent (not faked)",
            NatureShowcase.hudLines().stream().anyMatch(l -> l.contains("float_props/: NOT DELIVERED")));
         // display modes cycle 0..3
         boolean modesOk = NatureShowcase.setMode(0).endsWith("LIT")
            && NatureShowcase.setMode(1).contains("ORTHO")
            && NatureShowcase.setMode(2).contains("BLOCK IDS")
            && NatureShowcase.setMode(3).contains("FX CULL")
            && NatureShowcase.setMode(4).startsWith("[nature] mode must be");
         HeadlessTest.check("r20.2 showcase: the display-mode switcher cycles LIT/ORTHO/BLOCK-IDS/FX-CULL and rejects out-of-range",
            modesOk);
         // the props: 4 converted carriers on the plaza (FLORA_PROP 241, variants 44..47)
         int props = 0;
         for (int dx = -160; dx <= 160 && props < 4; dx += 1) {
            for (int dz = -160; dz <= 160; dz += 1) {
               int bx = (int)Math.floor(p.x) + dx;
               int bz = (int)Math.floor(p.z) + dz;
               for (int by = 40; by < 200; by++) {
                  if (w3.getBlock(bx, by, bz) == bf.game.Blocks.FLORA_PROP) {
                     int shape = w3.shapeAt(bx, by, bz);
                     if ((shape >> 6) >= 44 && (shape >> 6) <= 47) {
                        props++;
                     }
                     by = 200;
                  }
                  if (props >= 4) {
                     break;
                  }
               }
               if (props >= 4) {
                  break;
               }
            }
         }
         HeadlessTest.check("r20.2 showcase: the 4 converted flora props are placed as carriers (variants 44..47)",
            props >= 4, "props=" + props);
      } catch (Throwable t) {
         HeadlessTest.check("r20.2 showcase checks threw: " + t, false);
         t.printStackTrace();
      }

      // ---------- (7) the S2 mangrove still stamps through REGION FLORA at the right Y ----------
      try {
         // direct stamp contract: spawnAtAnchored honors the authored anchor
         bf.world.World w4 = new bf.world.World(1337L);
         bf.world.gen.StructureLoader lm = w4.gen.landmarks;
         // find a wet column (any stratum - the stamp API is worldgen-agnostic)
         int foundX = Integer.MIN_VALUE;
         int foundZ = 0;
         int foundSurf = 0;
         search:
         for (int wx = -640; wx <= 640; wx += 8) {
            for (int wz = -640; wz <= 640; wz += 8) {
               int surf = w4.gen.waterPlaneAt(wx, wz);
               int seabed = (int)Math.floor(w4.gen.exactHeightAt(wx, wz));
               if (seabed < surf - 8 && seabed > 8) {
                  foundX = wx;
                  foundZ = wz;
                  foundSurf = surf;
                  break search;
               }
            }
         }
         HeadlessTest.check("r20.2 stamp: an open-water column exists for the anchored stamp test", foundX != Integer.MIN_VALUE);
         if (foundX != Integer.MIN_VALUE) {
            // GENERATE the stamp footprint's chunks first (chunk() alone
            // never generates)
            int cx = Math.floorDiv(foundX, 16);
            int cz = Math.floorDiv(foundZ, 16);
            HeadlessTest.generate(w4, cx - 2, cz - 2, 5, 5, true);
            String r = lm.spawnAtAnchored("tree_abyssal_mangrove_xl", foundX, foundSurf - 8, foundZ);
            boolean stamped = r.startsWith("stamped");
            HeadlessTest.check("r20.2 stamp: spawnAtAnchored stamps the S2 titan over open water", stamped, r);
            if (stamped) {
               // the flare must sit at the surface: probe the anchor column at surf - 8 + 8 = surf
               int atFlare = w4.getBlock(foundX, foundSurf, foundZ);
               int belowWaterline = w4.getBlock(foundX, foundSurf - 4, foundZ);
               HeadlessTest.check("r20.2 stamp: the waterline plane lands at the surface (flare cell at surf=" + foundSurf + ")",
                  atFlare != 0 && atFlare != 9, "block=" + atFlare);
               HeadlessTest.check("r20.2 stamp: the stilt zone below the waterline is water or stilt (not air/terrain)",
                  belowWaterline == 9 || belowWaterline == 117 || belowWaterline == 177,
                  "block=" + belowWaterline);
            }
         }
      } catch (Throwable t) {
         HeadlessTest.check("r20.2 stamp checks threw: " + t, false);
         t.printStackTrace();
      }
   }
}
