package bf.debug;

import bf.gfx.DesignBridge;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R28 battery — the live-defect round (W1..W6). Every fix from the round is
 * pinned the way the established batteries do: live constants where the code
 * runs headless, source/resource scans where the fix lives in a shader, an
 * .rml document, or a structure JSON (the KingTideChecks/R27Checks pattern).
 *
 *  W1  the blur stack: CRISP default tier (R21Checks), RCAS sharpen 0.20,
 *      TAA blend window, POM texel budget, boot resolution log, boot
 *      display-mode re-apply.
 *  W2  the water hole: frustum AABB walks every buffer, double-sided N,
 *      underwater ceiling + Snell window, depth-aware alpha, Beer-Lambert
 *      extinction on the transmitted scene, camera-keyed underwater flags.
 *  W3  rain: wall-clock droplet lifecycle, tail-below, inverted refraction,
 *      density ramp, wet-lens blur, streak head/tail + storm density.
 *  W4  UI: inventory slot highlight bound to the sel channel, gate probes
 *      for the value-flip/apply/persist chain.
 *  W5  camera: 5.0 m default boom, 3..8 row+wheel law, 1.2 m arm floor,
 *      sprung collision arm, real-dt easing.
 *  W6  actions: PLACE/GLIDE/CLIMB/FLY states, climb branch + glide clamp,
 *      the authored clips, the pose mapping, the place commit hook.
 *  TX  the wood/texture glitch: solid trunk blocks out of the sway band +
 *      out of the cutout pass, kit sway softened + mag-rail rigid, prepass
 *      wind sync + kit lane depth, glass trunk species re-pointed.
 *  W3S the two kit-vs-mesher mispaints from the W3 textures audit (A4b): the
 *      missing mirror_panel_upright #EAE6DF and grid_lamp #FFB830 sidecar
 *      slots, which made the pane/lamp-head fall through to the HEX_PALETTE
 *      anchor tile (spire_ceramic / relay_pylon) instead of the blocks.json
 *      png contract the chunk mesher draws (mirror_reflector / warm_lantern_glass).
 *  W2IC the R28 VERIFY icon staging fix (W2 audit D1+D2): 12 tier tools +
 *      10 weapon families now stage real engine-math PNGs at the exact
 *      resolver key paths, and the tool ids 1000-1015 are walked by
 *      buildIconIndex via new display-only items.json defs.
 */
public final class R28Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   private static String src(String rel) {
      try {
         return Files.readString(Path.of(rel));
      } catch (Throwable t) {
         return "";
      }
   }

   private static String res(String path) {
      try (var in = R28Checks.class.getResourceAsStream(path)) {
         return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      } catch (Throwable t) {
         return "";
      }
   }

   public static void run() {
      // =========================================================================
      // W1 — the blur stack
      // =========================================================================
      String rnd = src("src/main/java/bf/gfx/Renderer.java");
      check("r28 w1: the RCAS sharpen strength is 0.20 at native scale (was the 0.12 smear)",
          rnd.contains("(var136 ? 0.3F : 0.20F)"));
      check("r28 w1: boot/apply logs the internal-vs-window resolution, change-gated",
          rnd.contains("[gfx] internal render ")
              && rnd.contains("this.sceneW != this.lastLoggedSceneW"));
      String main = src("src/main/java/bf/Main.java");
      check("r28 w1/w4: the display service attaches under ANY host + persisted mode re-applies at boot",
          main.contains("r28ds.attach(window)")
              && main.contains("applyPersistedAtBoot()")
              && main.contains("STRATA_GLGATE_MODE") );
      String taa = res("/shaders/taa.frag");
      check("r28 w1: the TAA history blend window tightened (0.05..0.16, was 0.08..0.22)",
          taa.contains("mix(0.05, 0.16,"));
      String chunkFrag = res("/shaders/chunk.frag");
      String chunkVert = res("/shaders/chunk.vert");
      check("r28 w1: the POM texel budget halved for 16px pixel art (0.045 -> 0.022)",
          chunkFrag.contains("* 0.022 * pomFade"));
      // =========================================================================
      // R32 — regression A (the blur report): the runtime sampler proof.
      // The CRISP tier code was already correct (NEAREST mag verified by the
      // recon); what was MISSING was any read-back of the actual GL state,
      // so a stale textureQualityIdx or a stray filter clobber read as
      // mystery blur. Atlas now logs the real MAG/MIN pair off the texture
      // object after every upload + every live tier change.
      // =========================================================================
      String atlas = src("src/main/java/bf/gfx/Atlas.java");
      check("r32 tex A1: CRISP applies NEAREST magnification + NEAREST_MIPMAP_LINEAR minification (the no-blur law)",
          atlas.contains("GL45C.glTexParameteri(35866, 10240, 9728);   // MAG nearest")
              && atlas.contains("GL45C.glTexParameteri(35866, 10241, 9986);   // MIN nearest_mipmap_linear"));
      check("r32 tex A2: the runtime sampler proof reads the ACTUAL GL state back (DSA) after every apply",
          atlas.contains("GL45C.glGetTextureParameteri(tex, 10240)")
              && atlas.contains("GL45C.glGetTextureParameteri(tex, 10241)")
              && atlas.contains("[atlas] sampler-proof")
              && atlas.contains("logSamplerProof(tex);"));
      check("r32 tex A3: a CLOBBERED filter pair is flagged loudly in the proof line",
          atlas.contains("CLOBBERED - expected"));
      String settingsSrc = src("src/main/java/bf/gfx/Settings.java");
      check("r32 tex A4: the POM missing-key default now matches the settings row default (engine = UI on fresh installs)",
          settingsSrc.contains("public boolean bool(String var1, boolean var2)")
              && settingsSrc.contains("this.bool(\"pom\", false)"));
      check("r28 tx: the stress/power band passes through to the chunk.frag decoder (was clamp-dead)",
          chunkVert.contains("(aAO > 6.0) ? aAO : min(aAO, 1.0)"));

      // =========================================================================
      // W2 — the water hole
      // =========================================================================
      // R32: the liquid layout grew 9 -> 11 floats (the water-body
      // eligibility pair); the stride pin follows the layout, the
      // all-four-buffers intent is unchanged.
      check("r28 w2: the frustum AABB walks ALL FOUR buffers (the opaque-only walk culled open water; R32: liquid stride 9 -> 11)",
          rnd.contains("for (int var8b = 0; var8b < 4; var8b++)")
              && rnd.contains("int r28Stride = var8b == 3 ? 11 : 13;"));
      check("r28 w2: the underwater flags follow the RENDER CAMERA too (spectator boom under = dive fog)",
          rnd.contains("int r28CamBlk = var1.getBlock((int)Math.floor(var19), (int)Math.floor(var21), (int)Math.floor(var23))")
              && rnd.contains("r28CamBlk == bf.game.Blocks.WATER && var18 == 0"));
      String waterFrag = res("/shaders/water.frag");
      check("r28 w2: water shades DOUBLE-SIDED (N flips toward the viewer - no more sky-lit underside)",
          waterFrag.contains("if (dot(N, V) < 0.0) N = -N;"));
      check("r28 w2: the reflection-up hack is gated to above-water cameras",
          waterFrag.contains("if (uCamUnder == 0 && reflDir.y < 0.02)"));
      check("r28 w2: the underwater ceiling identity + Snell window (surface reads as a ceiling from below)",
          waterFrag.contains("r28Ceil") && waterFrag.contains("r28Window"));
      check("r28 w2: opacity is depth-aware (deep pools dense, was fresnel-only ~0.56)",
          waterFrag.contains("max(alpha, 0.55 + dBelow * 0.045)"));
      check("r28 w2: Beer-Lambert extinction composites the transmitted scene (red dies first)",
          waterFrag.contains("exp(-dBelow * vec3(0.34, 0.14, 0.10))"));

      // =========================================================================
      // W3 — the rain lens
      // =========================================================================
      String postFrag = res("/shaders/post.frag");
      check("r28 w3: the droplet field runs on the wall-clock uRainTime (was the frozen frame-count clock)",
          postFrag.contains("uniform float uRainTime")
              && postFrag.contains("fract(uRainTime * (0.12 + 0.38 * r3)")
              && rnd.contains("this.postShader.set(\"uRainTime\", this.rainClock)"));
      check("r28 w3: drops trail BELOW the slide (the tail was inverted above the drop)",
          postFrag.contains("step(-dv.y, 0.0) * (1.0 - smoothstep(0.0, 0.42, -dv.y))"));
      check("r28 w3: per-drop INVERTED refraction (a droplet magnifies, not smears)",
          postFrag.contains("lensOff += (dpos - f) * droplet"));
      check("r28 w3: the wet-lens defocus blur grows with wetness + coverage",
          postFrag.contains("r28WetBlur") && postFrag.contains("rb = vec2(r28WetBlur)"));
      String rainVert = res("/shaders/rain.vert");
      check("r28 w3: streaks carry a head/tail alpha gradient + storm-scaled density + closer fade-in",
          rainVert.contains("float headTail = 0.35 + 0.65 * c.y;")
              && rainVert.contains("step(h2, 0.25 + 0.75 * uAmount)")
              && rainVert.contains("smoothstep(span * 0.45, span * 0.5, d)"));

      // =========================================================================
      // W4 — the UI chain
      // =========================================================================
      String invRml = res("/rmlui_prod/inventory.rml");
      check("r28 w4: the inventory slot highlight binds the per-row sel channel (was list-position vs boolean)",
          invRml.contains("data-class-sel=\"r.i1 == 1\"")
              && invRml.contains("data-class-st-slot--sel=\"r.i1 == 1\"")
              && !invRml.contains("data-class-sel=\"it_index == r.i1\""));
      String gate = src("src/main/java/bf/debug/GLGate.java");
      check("r28 w4: the gate probes the settings VALUE chain (flip -> apply -> live -> persist -> restore)",
          gate.contains("set_row.toggle") && gate.contains("set_row.slider")
              && gate.contains("set_row.option") && gate.contains("ui_search"));
      check("r28 w4: the gate probes the inventory slot chain (lift/place/select/return + count conservation)",
          gate.contains("inv_hotbarSlot") && gate.contains("inv_packSlot"));

      // =========================================================================
      // W5 — the third-person camera
      // =========================================================================
      check("r28 w5: the default boom is a comfortable 5.0 m (row 3.0..8.0)",
          bf.gfx.FeelSettings.tpDistance == 5.0F
              && ((Number) bf.gfx.SettingsRegistry.byId("camera.tpDistance").min).doubleValue() == 3.0
              && ((Number) bf.gfx.SettingsRegistry.byId("camera.tpDistance").max).doubleValue() == 8.0,
          "tpDistance=" + bf.gfx.FeelSettings.tpDistance);
      check("r28 w5: the wheel zoom law matches the row ([3.0, 8.0])",
          bf.gfx.ThirdPersonFeel.ZOOM_MIN_M == 3.0F && bf.gfx.ThirdPersonFeel.ZOOM_MAX_M == 8.0F
              && bf.gfx.ThirdPersonFeel.zoomClampMeters(99.0F) == 8.0F
              && bf.gfx.ThirdPersonFeel.zoomClampMeters(0.1F) == 3.0F);
      check("r28 w5: the collision pull-in is SPRUNG (retract fast, extend slow) + eased on real frame dt",
          rnd.contains("this.tpArmDist += (varSafeDist - this.tpArmDist)")
              && rnd.contains("r27FrameDt * r28ArmRate")
              && rnd.contains("(double)bf.gfx.PresentClock.frameDt()"));

      // =========================================================================
      // W6 — the three actions + flight pose
      // =========================================================================
      check("r28 w6: the FSM carries the PLACE/GLIDE/CLIMB/FLY states",
          enumHas("PLACE") && enumHas("GLIDE") && enumHas("CLIMB") && enumHas("FLY"));
      String pa = src("src/main/java/bf/entity/PlayerActions.java");
      check("r28 w6: the climb/glide/fly postures mirror the tick flags in classify()",
          pa.contains("var0.climbing") && pa.contains("var0.gliding") && pa.contains("var0.flying"));
      check("r28 w6: the place pose is a sim-clock 500 ms one-shot",
          pa.contains("placeStartMs") && pa.contains("<= 500.0"));
      String player = src("src/main/java/bf/entity/Player.java");
      check("r28 w6: the climb branch owns vines/bramble (55/170) with the mag-rail contract",
          player.contains("climbAdjacent() && !this.flying")
              && player.contains("var9 == 55 || var9 == 170"));
      check("r28 w6: the glide clamps the fall to a gentle sink (GLIDE_FALL_CLAMP_BPT = -0.055 b/t)",
          bf.entity.Player.GLIDE_FALL_CLAMP_BPT == -0.055F
              && player.contains("this.vy = Math.max(this.vy, (double)GLIDE_FALL_CLAMP_BPT)"));
      check("r28 w6: the place commit fires the pose + the clip map routes the four clips",
          src("src/main/java/bf/game/InputController.java").contains("this.player.actions.beginPlace();")
              && rnd.contains("case PLACE:") && rnd.contains("case GLIDE:")
              && rnd.contains("case CLIMB:") && rnd.contains("case FLY:"));

      // =========================================================================
      // TX — the wood/texture glitch
      // =========================================================================
      String mesher = src("src/main/java/bf/world/Mesher.java");
      check("r28 tx: sway is a PREDICATE (non-solid plants + leaf canopies; solid trunks rigid)",
          mesher.contains("boolean r28Sways = var5.cutout && var5.renderType == 0")
              && mesher.contains("var5.key.endsWith(\"_leaves\")"));
      check("r28 tx: the solid trunk/root/outcrop blocks left the cutout pass (opaque, light-blocking)",
          !bf.game.Blocks.cutout(214) && !bf.game.Blocks.cutout(215) && !bf.game.Blocks.cutout(219)
              && !bf.game.Blocks.cutout(221) && !bf.game.Blocks.cutout(222)
              && bf.game.Blocks.occluder(215) && bf.game.Blocks.opacity(215) == 15);
      check("r28 tx: leaves stay swayable + cutout (the canopy still bends)",
          bf.game.Blocks.cutout(7) && bf.game.Blocks.cutout(46) && bf.game.Blocks.cutout(80));
      check("r28 tx: the kit sway marker softened (3.0 -> 2.4) + mag-rail kit cells rigid",
          rnd.contains("KIT_SWAY_AO_MARKER = 2.4F")
              && rnd.contains("var2 == bf.game.Blocks.MAG_RAIL_PLATE"));
      String prepassVert = res("/shaders/prepass.vert");
      check("r28 tx: the depth prepass sways by the SAME wind clock + axis as the color pass",
          prepassVert.contains("uniform vec2 uWindDir;")
              && prepassVert.contains("+ uWindPhase")
              && prepassVert.contains("windPerp = vec2(-uWindDir.y, uWindDir.x)")
              && rnd.contains("this.prepassShader.set(\"uWindPhase\", this.windPhase)"));
      check("r28 tx: the kit lane (canopies/props) contributes depth+normals to the prepass",
          rnd.contains("var105k.kitVerts > 0") && rnd.contains("bf.debug.Observe.countDraw()"));
      check("r28 tx: the crack overlay stops POM-shifting against the block it reads",
          rnd.contains("this.chunkShader.set(\"uPom\", 0.0F)"));
      for (String sp : new String[] { "l", "m", "xl" }) {
         String tree = res("/structures/tree_rift_helix_banyan_" + sp + ".json");
         check("r28 tx: the rift banyan trunk (" + sp + ") is OBSIDIAN, not translucent cinder glass",
             tree.contains("\"obsidian\"") && !tree.contains("cinder_glass"));
      }

      // =========================================================================
      // W3S — the kit-vs-mesher mispaint pair (A4b sidecar slot fix)
      // =========================================================================
      // The W3 textures audit (evidence/r28_verify/w3_textures_report.md s6
      // D1/D2): two renderType-3 kit props shipped a boxmodel face colour with
      // NO strata.materials.v1 slot, so the kit lane fell through
      // resolveModelMaterials' block binding to the HEX_PALETTE anchor tile
      // (#eae6df -> lumen_white -> spire_ceramic pane on mirror_panel_upright,
      // #ffb830 -> hv_arc_amber -> relay_pylon head on grid_lamp) while the
      // chunk mesher draws the blocks.json png contract (block 232
      // mirror_reflector, block 190 warm_lantern_glass). The two added slots
      // bind exactly those stems; both pins drive the LIVE resolution the
      // draw lane applies at load (sidecar lookup + Atlas.textureLayerAny on
      // a freshly loaded DesignBridge), asserting both the precedence winner
      // AND the per-cuboid layers resolveModelMaterials actually applied.
      // =========================================================================
      try {
         bf.gfx.DesignBridge r28db = new bf.gfx.DesignBridge();
         r28db.loadAll();
         int r28Mirror = bf.gfx.Atlas.textureLayerAny("mirror_reflector");
         String r28PaneOld = null;
         int r28PaneLayer = -1;
         boolean r28PaneWon = false;
         for (bf.gfx.DesignBridge.MaterialPrecedence mp : r28db.materialPrecedenceReport("mirror_panel_upright")) {
            if ("#eae6df".equals(mp.hexColor)) {
               r28PaneOld = mp.blockBindingTexture;
               r28PaneLayer = mp.resolvedTexture != null ? bf.gfx.Atlas.textureLayerAny(mp.resolvedTexture) : -1;
               r28PaneWon = "sidecar".equals(mp.wonChannel) && "mirror_reflector".equals(mp.resolvedTexture);
            }
         }
         boolean r28PaneApplied = false;
         bf.gfx.DesignBridge.Model r28Mpu = r28db.model("mirror_panel_upright");
         if (r28Mpu != null) {
            for (bf.gfx.DesignBridge.Cuboid c : r28Mpu.cuboids) {
               if ("eae6df".equals(c.hexColor)) {
                  r28PaneApplied = c.layerTop == r28Mirror && c.layerSide == r28Mirror && c.layerBottom == r28Mirror;
               }
            }
         }
         check("r28 w3s: mirror_panel_upright pane #eae6df draws mirror_reflector (block 232's png contract, was the spire_ceramic palette anchor)",
             r28PaneWon && r28PaneApplied && r28Mirror >= 0,
             "won=" + (r28PaneWon ? "sidecar" : "blockBinding") + " layer " + r28PaneLayer + ", old binding " + r28PaneOld);

         int r28Lit = bf.gfx.Atlas.textureLayerAny("warm_lantern_glass");
         String r28HeadOld = null;
         int r28HeadLayer = -1;
         boolean r28HeadWon = false;
         for (bf.gfx.DesignBridge.MaterialPrecedence mp : r28db.materialPrecedenceReport("grid_lamp")) {
            if ("#ffb830".equals(mp.hexColor)) {
               r28HeadOld = mp.blockBindingTexture;
               r28HeadLayer = mp.resolvedTexture != null ? bf.gfx.Atlas.textureLayerAny(mp.resolvedTexture) : -1;
               r28HeadWon = "sidecar".equals(mp.wonChannel) && "warm_lantern_glass".equals(mp.resolvedTexture);
            }
         }
         boolean r28HeadApplied = false;
         bf.gfx.DesignBridge.Model r28Gl = r28db.model("grid_lamp");
         if (r28Gl != null) {
            for (bf.gfx.DesignBridge.Cuboid c : r28Gl.cuboids) {
               if ("ffb830".equals(c.hexColor)) {
                  r28HeadApplied = c.layerTop == r28Lit && c.layerSide == r28Lit && c.layerBottom == r28Lit;
               }
            }
         }
         // charter_lamp shows the intended pattern: the lit-glass colour of
         // the same palette family sidecar-binds the SAME warm_lantern_glass
         // texture, so the two lamps now agree layer-for-layer.
         boolean r28CharterSame = false;
         for (bf.gfx.DesignBridge.MaterialPrecedence mp : r28db.materialPrecedenceReport("charter_lamp")) {
            if ("warm_lantern_glass".equals(mp.sidecarTexture)) {
               r28CharterSame = mp.sidecarLayer == r28Lit;
            }
         }
         check("r28 w3s: grid_lamp lit head #ffb830 draws warm_lantern_glass (block 190's png contract, was the relay_pylon palette anchor)",
             r28HeadWon && r28HeadApplied && r28Lit >= 0 && r28CharterSame,
             "won=" + (r28HeadWon ? "sidecar" : "blockBinding") + " layer " + r28HeadLayer + ", old binding " + r28HeadOld
                + ", charter_lamp glass layer " + r28Lit);
      } catch (Throwable t) {
         check("r28 w3s: sidecar slot pins crashed: " + t, false);
      }

      // =========================================================================
      // W2IC - the R28 VERIFY icon staging fix (W2 audit D1+D2): the 12
      //        craftable tier tools (wood/stone/iron/diamond x pick/axe/
      //        shovel, tool ids 1000-1015) had NO staged PNG AND were absent
      //        from ItemRegistry.defs, so buildIconIndex never walked them
      //        (iconless craft/inventory/held slots); the 10 weapons.json
      //        family keys (ids 5000-5009) were walked but had no staged PNG.
      //        Fix: 22 engine-math PNGs at the exact resolver key paths
      //        (scripts/r28_verify/paint_w2_icons.py) + the 12 tool display
      //        defs in items.json (icon-presence only, zero gameplay drift).
      // =========================================================================
      String[] r28ToolKeys = {
          "wooden_pickaxe", "wooden_axe", "wooden_shovel",
          "stone_pickaxe", "stone_axe", "stone_shovel",
          "iron_pickaxe", "iron_axe", "iron_shovel",
          "diamond_pickaxe", "diamond_axe", "diamond_shovel" };
      int[] r28ToolIds = {1000, 1001, 1002, 1004, 1005, 1006, 1008, 1009, 1010, 1012, 1013, 1014};
      int[] r28ToolDurs = {60, 60, 60, 130, 130, 130, 250, 250, 250, 800, 800, 800};
      String[] r28ToolPaints = {"#7a5938", "#7a5938", "#7a5938", "#6b6b75", "#6b6b75", "#6b6b75",
          "#93939e", "#93939e", "#93939e", "#9ee0ff", "#9ee0ff", "#9ee0ff"};
      boolean r28ToolIcons = true;
      boolean r28ToolWalked = true;
      boolean r28ToolNoDrift = true;
      StringBuilder r28ToolBad = new StringBuilder();
      for (int i = 0; i < r28ToolKeys.length; i++) {
         String k = r28ToolKeys[i];
         if (!("tex/items/" + k + ".png").equals(bf.ui.rml.RmlUi.iconPathForKey(k))) {
            r28ToolIcons = false;
            r28ToolBad.append(k).append(' ');
         }
         var d = bf.game.ItemRegistry.get().def(r28ToolIds[i]);
         // the exact buildIconIndex walk rule (RmlUi.java:449-461):
         // def(id) found -> iconPathForKey(def.key) non-empty -> staged
         if (d == null || !k.equals(d.key)
             || bf.ui.rml.RmlUi.iconPathForKey(d.key).isEmpty()) {
            r28ToolWalked = false;
            r28ToolBad.append('#').append(r28ToolIds[i]).append(' ');
         }
         if (d != null) {
            // icon-presence ONLY - the items.json bridge must not drift any
            // gameplay stat the registry served before (fallback law)
            if (d.category != bf.game.ItemRegistry.Category.TOOL
                || bf.game.ItemRegistry.maxStack(r28ToolIds[i]) != 1
                || bf.game.ItemRegistry.maxDurability(r28ToolIds[i]) != r28ToolDurs[i]
                || bf.game.ItemRegistry.weapon(r28ToolIds[i]) != null
                || !bf.game.Tools.name(r28ToolIds[i]).equals(d.name)
                // the in-game glyph palette law (ItemIcons.glyph reads the def
                // paint when present): the tier hex keeps the hotbar tier look
                || !r28ToolPaints[i].equals(d.paintBase)) {
               r28ToolNoDrift = false;
               r28ToolBad.append("stat").append(r28ToolIds[i]).append(' ');
            }
         }
      }
      check("r28 w2ic (D1): the 12 tier tools stage PNG icons named by their exact registry keys (wood..diamond x pick/axe/shovel)",
          r28ToolIcons, r28ToolIcons ? "12/12 staged" : "missing " + r28ToolBad);
      check("r28 w2ic (D1): tool ids 1000-1015 live in ItemRegistry.defs via the items.json bridge so buildIconIndex walks them",
          r28ToolWalked, r28ToolWalked ? "12/12 walked" : "absent " + r28ToolBad);
      check("r28 w2ic (D1): the tool bridge is icon-presence only (TOOL cat, stack 1, Tools.name, tier durability, no weapon stats, tier paint)",
          r28ToolNoDrift, r28ToolNoDrift ? "no gameplay drift" : "drift " + r28ToolBad);

      String[] r28WpnKeys = { "kinetic_rim_caster", "seam_pinner", "induction_arc_bola", "crucible_vacuum_forge",
          "hydraulic_anvil_clamp", "cavitation_implosion_bell", "ballast_winch_pendulum", "heliostat_prism_loom",
          "harmonic_gyro_vane", "fold_axis_singularity" };
      boolean r28WpnIcons = true;
      boolean r28WpnChained = true;
      r28ToolBad.setLength(0);
      for (String k : r28WpnKeys) {
         if (!("tex/items/" + k + ".png").equals(bf.ui.rml.RmlUi.iconPathForKey(k))) {
            r28WpnIcons = false;
            r28ToolBad.append(k).append(' ');
         }
         int id = bf.game.ItemRegistry.get().resolve(k);
         var d = bf.game.ItemRegistry.get().def(id);
         if (id < 5000 || d == null || !k.equals(d.key)
             || bf.ui.rml.RmlUi.iconPathForKey(d.key).isEmpty()) {
            r28WpnChained = false;
            r28ToolBad.append('#').append(id).append(' ');
         }
      }
      check("r28 w2ic (D2): the 10 weapons.json family keys stage PNG icons at the resolver path",
          r28WpnIcons, r28WpnIcons ? "10/10 staged" : "missing " + r28ToolBad);
      check("r28 w2ic (D2): the 10 weapon family ids (5000+) chain icon paths through the ItemRegistry defs walk",
          r28WpnChained, r28WpnChained ? "10/10 chained" : "unchained " + r28ToolBad);

      // the headless mirror of the boot icon-index build (the R25Checks
      // probe): the resolved count grew 361 -> 383 (361 + 12 + 10)
      int r28Resolved = bf.ui.rml.RmlUi.headlessResolvedIconCount();
      check("r28 w2ic: the headless icon-index build now covers the fix (>= 383 = 361 + 12 tools + 10 weapons)",
          r28Resolved >= 383, "resolved=" + r28Resolved);

      // pixel sanity on every new PNG (the classpath file the resolver
      // stages, read headless): 64x64, real alpha coverage, shading variety -
      // never a flat grey block, never a transparent dud
      String[] r28NewIcons = new String[r28ToolKeys.length + r28WpnKeys.length];
      System.arraycopy(r28ToolKeys, 0, r28NewIcons, 0, r28ToolKeys.length);
      System.arraycopy(r28WpnKeys, 0, r28NewIcons, r28ToolKeys.length, r28WpnKeys.length);
      int r28BadPng = 0;
      for (String k : r28NewIcons) {
         try (var in = R28Checks.class.getResourceAsStream("/rmlui_prod/tex/items/" + k + ".png")) {
            java.awt.image.BufferedImage bi = in == null ? null : javax.imageio.ImageIO.read(in);
            if (bi == null || bi.getWidth() != 64 || bi.getHeight() != 64) {
               r28BadPng++;
               continue;
            }
            int solid = 0;
            java.util.HashSet<Integer> cols = new java.util.HashSet<>();
            for (int y = 0; y < 64; y++) {
               for (int x = 0; x < 64; x++) {
                  int argb = bi.getRGB(x, y);
                  if ((argb >>> 24) > 0) {
                     solid++;
                     cols.add(argb & 0xFFFFFF);
                  }
               }
            }
            if (solid < 4096 * 3 / 100 || cols.size() < 3) r28BadPng++;
         } catch (Throwable t) {
            r28BadPng++;
         }
      }
      check("r28 w2ic: all 22 new PNGs are real 64x64 icons (coverage >= 3%, >= 3 shaded colours)",
          r28BadPng == 0, "bad=" + r28BadPng);

      // packaged-build staging parity: stageTree stages zips from this list
      String r28Man = res("/rmlui_prod/MANIFEST.txt");
      int r28ManHits = 0;
      for (String k : r28NewIcons) {
         if (r28Man.contains("rmlui_prod/tex/items/" + k + ".png")) r28ManHits++;
      }
      check("r28 w2ic: all 22 new PNGs are listed in rmlui_prod/MANIFEST.txt (packaged-build staging parity)",
          r28ManHits == r28NewIcons.length, "listed=" + r28ManHits + "/" + r28NewIcons.length);

      // =========================================================================
      // F3 — the 12 display-only keybind remaps (W1 audit defect): ATTACK,
      //      USE, PICK (raw mouse 0/1/2), SLOT_1..9 (raw number row) and
      //      REWIND (raw Z) polled hardcoded inputs while the controls
      //      screen showed the remap. Every poll now resolves through the
      //      LIVE Keybinds map (int cache + int compares - Law L7).
      // =========================================================================
      String ic = src("src/main/java/bf/game/InputController.java");
      check("r28 f3: the raw hardcoded polls are gone (mouse 0/1, key 90, number row) and the 12 polls read the resolved live codes",
          !ic.contains("glfwGetMouseButton(this.window, 0)")
              && !ic.contains("glfwGetMouseButton(this.window, 1)")
              && !ic.contains("glfwGetKey(this.window, 90)")
              && !ic.contains("var3 >= 49 && var3 <= 57")
              && ic.contains("this.bindHeld(this.f3Binds[F3_ATTACK])")
              && ic.contains("this.bindHeld(this.f3Binds[F3_USE])")
              && ic.contains("this.bindHeld(this.f3Binds[F3_REWIND])")
              && ic.contains("var5 == this.f3Binds[F3_ATTACK]")
              && ic.contains("var5 == this.f3Binds[F3_PICK]")
              && ic.contains("f3Slot >= 0")
              && ic.contains("slotBindIndex(var5)"));
      // live contract: drive the EXACT resolution the polls read (Keybinds is
      // GL-free, InputController's resolver is static + pure). controls.json
      // is snapshotted + restored around the remaps (the HeadlessTest ROUND
      // 11 pattern) so the pin never leaves durable state behind.
      byte[] f3Kb = null;
      try {
         f3Kb = Files.readAllBytes(Path.of("controls.json"));
      } catch (Throwable varF3Kb) {
      }

      int[] f3 = new int[bf.game.InputController.F3_BIND_COUNT];
      bf.game.InputController.resolveLiveBinds(f3);
      check("r28 f3: with no remap saved the poll resolution is the byte-identical defaults (ATTACK=0 USE=1 PICK=2 REWIND=90 SLOTS=49..57)",
          f3[bf.game.InputController.F3_ATTACK] == 0
              && f3[bf.game.InputController.F3_USE] == 1
              && f3[bf.game.InputController.F3_PICK] == 2
              && f3[bf.game.InputController.F3_REWIND] == 90
              && f3[bf.game.InputController.F3_SLOT0] == 49
              && f3[bf.game.InputController.F3_SLOT0 + 8] == 57
              && bf.game.InputController.slotIndexFor(f3, 49) == 0
              && bf.game.InputController.slotIndexFor(f3, 51) == 2
              && bf.game.InputController.slotIndexFor(f3, 57) == 8
              && bf.game.InputController.slotIndexFor(f3, 48) == -1
              && bf.game.InputController.slotIndexFor(f3, 0) == -1);
      int f3AtkDef = f3[bf.game.InputController.F3_ATTACK];
      int f3Slot3Def = f3[bf.game.InputController.F3_SLOT0 + 2];

      try {
         bf.game.Keybinds.remap(bf.game.Keybinds.InputAction.ATTACK, 80); // 'P'
         bf.game.Keybinds.remap(bf.game.Keybinds.InputAction.SLOT_3, 81); // 'Q'
         bf.game.InputController.resolveLiveBinds(f3);
         check("r28 f3: remapped ATTACK + SLOT_3 are honored by the poll resolver and the old default codes stop firing",
             f3[bf.game.InputController.F3_ATTACK] == 80
                 && f3[bf.game.InputController.F3_ATTACK] != f3AtkDef
                 && bf.game.InputController.slotIndexFor(f3, 81) == 2
                 && bf.game.InputController.slotIndexFor(f3, f3Slot3Def) == -1
                 && bf.game.InputController.slotIndexFor(f3, 49) == 0
                 && bf.game.InputController.slotIndexFor(f3, 57) == 8);
      } finally {
         // restore the live map first (remap re-saves), then the byte-exact file
         bf.game.Keybinds.remap(bf.game.Keybinds.InputAction.ATTACK, f3AtkDef);
         bf.game.Keybinds.remap(bf.game.Keybinds.InputAction.SLOT_3, f3Slot3Def);
         if (f3Kb != null) {
            try {
               Files.write(Path.of("controls.json"), f3Kb);
            } catch (Throwable varF3Kb2) {
            }
         }
      }

      // =========================================================================
      // F4/F5 — the dropped Kit-host controls restored to the production RML
      // documents (W1 audit §6 F4/F5: the action router kept every handler
      // but the production host never showed the control). Each pin proves
      // BOTH severed halves: the DOCUMENT now carries the element whose
      // data-action routes the action (resource scan) AND the handler still
      // resolves when the bridge forwards it (headless Screens.onAction,
      // the R14 production-UI battery pattern).
      // =========================================================================
      String f4ArmRml = res("/rmlui_prod/armor.rml");
      check("r28 f4: every rig rack row carries the per-slot UNEQUIP control (armor_unequip, data-index = slot, hidden while empty)",
          f4ArmRml.contains("data-action=\"armor_unequip\"")
              && f4ArmRml.contains("data-attr-data-index=\"it_index\"")
              && f4ArmRml.contains("data-if=\"r.i0 == 0\"")
              && f4ArmRml.contains("data-action=\"armor_slotClick\""));
      check("r28 f4: the fitting picker carries the Kit UNEQUIP SLOT button (armor_unequipSlot) beside EQUIP SELECTED",
          f4ArmRml.contains("data-action=\"armor_unequipSlot\"")
              && f4ArmRml.contains("data-action=\"armor_equipSelected\""));
      String f5CraftRml = res("/rmlui_prod/crafting.rml");
      check("r28 f5: the crafting chip row carries the Kit MACHINES + SPECIAL tag filters (craft_tag.machines / craft_tag.special)",
          f5CraftRml.contains("data-action=\"craft_tag.machines\"")
              && f5CraftRml.contains("data-action=\"craft_tag.special\"")
              && f5CraftRml.contains("data-action=\"craft_tag.grid\""));
      String f5SetRml = res("/rmlui_prod/settings.rml");
      check("r28 f5: the audio tab carries the Kit AUDIO TEST + MUTE ALL pair next to the last-dispatch readout",
          f5SetRml.contains("data-action=\"audio_test\"")
              && f5SetRml.contains("data-action=\"audio_mute\"")
              && f5SetRml.contains("audio_lastDispatch"));
      check("r28 f5: the display tab carries the Kit GPU restart entry (quiet button, pending-gated like the Kit display doc)",
          f5SetRml.contains("data-action=\"gpu_restartNow\"")
              && f5SetRml.contains("data-if=\"disp_gpuRestartPending == 1\""));
      String f9Mach = src("src/main/java/bf/ui/prod/MachineScreens.java");
      check("r28 f9: the dead MachineScreens screenId API is gone; bind()'s registration check stays live",
          !f9Mach.contains("screenId(") && f9Mach.contains("SCREEN_BY_KEY.containsKey(key)"));

      try {
         // a self-contained headless Services (the R14Checks pattern) over
         // the real Equipment / PlayerInventory / GameState / AudioBus.
         final java.util.List<String> f4Toasts = new java.util.ArrayList<>();
         final bf.game.PlayerInventory f4Inv = new bf.game.PlayerInventory();
         final bf.item.Equipment f4Eq = new bf.item.Equipment();
         final bf.game.GameState f4State = new bf.game.GameState();
         final bf.world.World f4World = new bf.world.World(990041L);
         try {
            HeadlessTest.generate(f4World, 0, 0, 1, 1, false);
         } catch (Throwable f4Gen) {
         }
         final bf.entity.Player f4Player = new bf.entity.Player(f4World);
         final int[] f4GpuRestarts = {0};
         final boolean[] f4GpuOk = {true};
         final int[] f4Dropped = {0};
         bf.ui.prod.Screens.attachServices(new bf.ui.kit.KitApp.Services() {
            @Override public bf.game.GameState state() { return f4State; }
            @Override public bf.entity.Player player() { return f4Player; }
            @Override public bf.game.PlayerInventory inventory() { return f4Inv; }
            @Override public bf.item.Equipment equipment() { return f4Eq; }
            @Override public bf.item.WeaponLoadout loadout() { return new bf.item.WeaponLoadout(); }
            @Override public boolean creativeMode() { return false; }
            @Override public boolean benchNear() { return false; }
            @Override public void toast(String msg) { f4Toasts.add(msg); }
            @Override public void regenerate(long seed) { }
            @Override public int saveNow() { return 0; }
            @Override public void quit() { }
            @Override public void dropStack(bf.game.ItemStack stack) {
               if (stack != null && !stack.isEmpty()) f4Dropped[0] += stack.count;
            }
            @Override public boolean equipPiece(int itemId) {
               var piece = bf.game.ArmorRegistry.pieceFor(itemId);
               return piece != null && !piece.broken && f4Eq.equip(itemId);
            }
            @Override public int unequipPiece(int slotIdx) {
               int removed = f4Eq.unequip(slotIdx);
               if (removed > 0 && f4Inv.add(removed, 1) > 0) {
                  f4Eq.equip(removed); // pack full: keep it on the doll
                  return 0;
               }
               return removed;
            }
            @Override public boolean gpuRestart() {
               f4GpuRestarts[0]++;
               return f4GpuOk[0];
            }
            @Override public bf.ui.kit.KitApp.DesignBridgeHandle designBridge() {
               return (x, y, w, h, resW, resH, eq) -> { };
            }
            @Override public int atlasTexture() { return 0; }
         });

         // -- F4: the armor unequip pair --------------------------------------
         bf.game.ArmorRegistry.Piece f4Chest = null;
         bf.game.ArmorRegistry.Piece f4Legs = null;
         for (bf.game.ArmorRegistry.Piece p : bf.game.ArmorRegistry.all()) {
            if (p.broken) continue;
            if (f4Chest == null && "chest".equals(p.slot)) f4Chest = p;
            if (f4Legs == null && "legs".equals(p.slot)) f4Legs = p;
         }
         check("r28 f4: the armor registry carries chest + legs pieces for the unequip pins",
             f4Chest != null && f4Legs != null,
             "chest=" + (f4Chest == null ? "-" : f4Chest.itemId)
                 + " legs=" + (f4Legs == null ? "-" : f4Legs.itemId));
         if (f4Chest != null && f4Legs != null) {
            // armor.unequip (the per-row control): data-index = rig slot
            f4Eq.equip(f4Chest.itemId);
            check("r28 f4: precondition - the chest piece sits at rig slot 1",
                f4Eq.slot(1) == f4Chest.itemId,
                "slot1=" + f4Eq.slot(1));
            f4Toasts.clear();
            bf.ui.prod.Screens.onAction("armor.unequip", null, 1, 0, 0);
            check("r28 f4: the row's UNEQUIP returns the worn chest piece to the pack",
                f4Eq.slot(1) == 0 && f4Inv.countOf(f4Chest.itemId) >= 1
                    && f4Toasts.contains("UNEQUIPPED TO PACK"),
                "slot1=" + f4Eq.slot(1) + " pack=" + f4Inv.countOf(f4Chest.itemId));

            // armor.unequipSlot (the picker's UNEQUIP SLOT): fits armorPickerSlot
            bf.ui.prod.Screens.onAction("armor.slotClick", null, 2, 0, 0);
            f4Eq.equip(f4Legs.itemId);
            check("r28 f4: precondition - the legs piece sits at rig slot 2 with the picker open on it",
                f4Eq.slot(2) == f4Legs.itemId,
                "slot2=" + f4Eq.slot(2));
            f4Toasts.clear();
            bf.ui.prod.Screens.onAction("armor.unequipSlot", null, -1, 0, 0);
            check("r28 f4: the picker's UNEQUIP SLOT clears the fitted slot back to the pack",
                f4Eq.slot(2) == 0 && f4Inv.countOf(f4Legs.itemId) >= 1
                    && !f4Toasts.isEmpty() && f4Toasts.get(f4Toasts.size() - 1).startsWith("UNEQUIPPED:"),
                "slot2=" + f4Eq.slot(2)
                    + " last=" + (f4Toasts.isEmpty() ? "-" : f4Toasts.get(f4Toasts.size() - 1)));
            bf.ui.prod.Screens.onAction("armor.unequipSlot", null, -1, 0, 0);
            check("r28 f4: UNEQUIP SLOT on an empty slot speaks the honest EMPTY toast",
                f4Toasts.contains("SLOT ALREADY EMPTY"));
            bf.ui.prod.Screens.onAction("armor.pickerClose", null, -1, 0, 0);
         }

         // -- F5: the crafting tag chips --------------------------------------
         bf.game.Crafting.load();
         java.util.Set<Integer> f5MachIcons = new java.util.HashSet<>();
         java.util.Set<Integer> f5SpecIcons = new java.util.HashSet<>();
         for (bf.game.Crafting.Recipe r : bf.game.Crafting.all()) {
            if ("machines".equals(r.tag)) f5MachIcons.add(r.outId);
            if ("special".equals(r.tag)) f5SpecIcons.add(r.outId);
         }
         check("r28 f5: the recipe registry really carries machines + special recipes to filter",
             !f5MachIcons.isEmpty() && !f5SpecIcons.isEmpty(),
             "machines=" + f5MachIcons.size() + " special=" + f5SpecIcons.size());
         bf.ui.prod.Screens.onAction("craft.tag.machines", null, -1, 0, 0);
         bf.ui.prod.Screens.bindFrame("crafting");
         java.util.Set<Integer> f5Shown = rowIcons("craft.recipes");
         check("r28 f5: the MACHINES chip filters the bound list to exactly the machines recipes",
             f5Shown.equals(f5MachIcons),
             "shown=" + f5Shown.size() + " expected=" + f5MachIcons.size());
         bf.ui.prod.Screens.onAction("craft.tag.special", null, -1, 0, 0);
         bf.ui.prod.Screens.bindFrame("crafting");
         f5Shown = rowIcons("craft.recipes");
         check("r28 f5: the SPECIAL chip filters the bound list to exactly the special recipes",
             f5Shown.equals(f5SpecIcons),
             "shown=" + f5Shown.size() + " expected=" + f5SpecIcons.size());

         // -- F5: the audio pair ----------------------------------------------
         final bf.audio.AudioBus f5Bus = f4State.audio;
         f5Bus.masterGain = 1.0F;
         f5Bus.uiGain = 1.0F;
         f5Bus.sfxGain = 1.0F;
         f5Bus.ambientGain = 1.0F;
         final int[] f5Plays = {0};
         f5Bus.setBackend(new bf.audio.AudioBus.Backend() {
            @Override public void play(String clip, double x, double y, double z, float pitch,
                float gain, float occ, int slot, Double cx, Double cy, Double cz, boolean uw) {
               f5Plays[0]++;
            }
         });
         f4Toasts.clear();
         bf.ui.prod.Screens.onAction("audio.test", null, -1, 0, 0);
         check("r28 f5: AUDIO TEST dispatches the known ui + sfx events through the live bus",
             f5Plays[0] >= 2 && f4Toasts.contains("AUDIO TEST: 3 KNOWN EVENTS DISPATCHED"),
             "backendPlays=" + f5Plays[0]);

         // audio.mute: the toggle + the registry stage/apply (settings.json
         // snapshotted + restored around it - the F3 controls.json law).
         bf.gfx.SettingsRegistry.all(); // register the rows (idempotent)
         byte[] f5SettingsJson = null;
         try {
            f5SettingsJson = Files.readAllBytes(Path.of("settings.json"));
         } catch (Throwable f5Cfg) {
         }
         float f5MasterBefore = f5Bus.masterGain;
         f4Toasts.clear();
         bf.ui.prod.Screens.onAction("audio.mute", null, -1, 0, 0);
         check("r28 f5: MUTE ALL floors the master fader + stages the registry row at 0",
             f5Bus.masterGain <= 0.001F && f4Toasts.contains("MUTED (SLIDER SHOWS 0)")
                 && ((Number) bf.gfx.SettingsRegistry.byId("audio.masterGain").pending).doubleValue() == 0.0,
             "master=" + f5Bus.masterGain);
         bf.ui.prod.Screens.onAction("audio.mute", null, -1, 0, 0);
         check("r28 f5: MUTE ALL toggles back to unity + restages the row at 100",
             f5Bus.masterGain >= 0.999F && f4Toasts.contains("UNMUTED (MASTER RESTORED)")
                 && ((Number) bf.gfx.SettingsRegistry.byId("audio.masterGain").pending).doubleValue() == 100.0,
             "master=" + f5Bus.masterGain);
         if (f5SettingsJson != null) {
            try {
               Files.write(Path.of("settings.json"), f5SettingsJson);
            } catch (Throwable f5Cfg2) {
            }
         }
         f5Bus.masterGain = f5MasterBefore;

         // -- F5: the GPU restart entry ---------------------------------------
         f4Toasts.clear();
         bf.ui.prod.Screens.onAction("gpu.restartNow", null, -1, 0, 0);
         check("r28 f5: RESTART GPU NOW reaches the gpuRestart service (the save-first relaunch)",
             f4GpuRestarts[0] == 1 && f4Toasts.isEmpty(),
             "restarts=" + f4GpuRestarts[0]);
         f4GpuOk[0] = false;
         bf.ui.prod.Screens.onAction("gpu.restartNow", null, -1, 0, 0);
         check("r28 f5: a failed gpuRestart reports the honest manual-relaunch toast",
             f4GpuRestarts[0] == 2 && f4Toasts.contains("RESTART FAILED - CLOSE AND RELAUNCH MANUALLY"),
             "restarts=" + f4GpuRestarts[0]);
      } catch (Throwable f4f5) {
         check("r28 f4/f5: the restored-controls battery threw: " + f4f5, false);
      }

      // =========================================================================
      // W4FX (A5b) — the fx EVENT CHAIN. The W4 chain audit found BOTH
      // consumer hops dead: the player-lane DefaultSink read the authored
      // fx name and dropped it (AnimRuntime.java:457-459 pre-fix - a
      // generic 39-particle burst at entity center+1 whatever the clip
      // asked for), and BoxmodelMob's cosmetic dispatch had NO "fx" branch
      // at all (BoxmodelMob.java:160-165 pre-fix handled sfx/camera only -
      // 116/141 corpus fx events spawned nothing). These pins drive BOTH
      // lanes headless exactly the way the R15/R18 event batteries do: the
      // real AnimRuntime.Player + DefaultSink over a parsed vanguard rig
      // with a live Particles (the real spawn path), and the real
      // BoxmodelMob pose cursor with the pendingFx* mailbox.
      // =========================================================================
      try {
         DesignBridge w4db = new DesignBridge();
         java.lang.reflect.Field w4modelsF = DesignBridge.class.getDeclaredField("models");
         w4modelsF.setAccessible(true);
         java.util.Map<String, DesignBridge.Model> w4models =
            (java.util.Map<String, DesignBridge.Model>) w4modelsF.get(w4db);
         DesignBridge.Model w4vrig = w4db.parseJson(res("/boxmodels/vanguard_base_rig.json"), "vanguard_base_rig");
         w4models.put("vanguard_base_rig", w4vrig);
         bf.gfx.Atlas w4at = new bf.gfx.Atlas();
         w4at.bake(bf.game.BlockRegistry.get());
         bf.gfx.Particles w4ps = new bf.gfx.Particles(w4at);

         // -- (hop 1) the player lane consumes the AUTHORED name: the dodge
         //    clip's fx (params.fx = dodge_puff, bone body) spawns the
         //    RECIPE's 8 smoke particles - the pre-fix path spawned the
         //    name-dropped material-39 burst of 10.
         bf.gfx.AnimRuntime.DefaultSink w4sink =
            new bf.gfx.AnimRuntime.DefaultSink(null, null, null, w4ps, false);
         bf.gfx.AnimRuntime.Player w4ap = new bf.gfx.AnimRuntime.Player("vanguard_base_rig", w4db);
         w4ap.sink(w4sink);
         w4ap.play("dodge", 1.0F);
         for (int i = 0; i < 120; i++) {
            w4ap.advancePres(1.0 / 60.0);
         }
         check("r28 w4fx: the player fx event spawns its AUTHORED recipe (dodge_puff: 8 smoke particles, was the name-dropped 39-burst)",
            w4sink.fxEventCount == 1 && "dodge_puff".equals(w4sink.lastFxName)
               && w4sink.lastFxHasRecipe && w4ps.live() == 8,
            "live=" + w4ps.live() + " name=" + w4sink.lastFxName);

         // -- (hop 1) the anchor: the named fx resolves to the EVENT's own
         //    bone/socket through the same socketWorldInto the held-item
         //    grip uses - never the entity-center+1 fallback.
         DesignBridge.ClipEvent w4dev = null;
         for (DesignBridge.ClipEvent c : w4vrig.clips.get("dodge").events) {
            if ("fx".equals(c.type)) w4dev = c;
         }
         java.util.Map<String, float[]> w4dpose = new java.util.HashMap<>();
         DesignBridge.evalClip(w4vrig.clips.get("dodge"), 0.1F, w4dpose);
         bf.gfx.AnimRuntime.FxSpawn w4dsp = new bf.gfx.AnimRuntime.FxSpawn();
         bf.gfx.AnimRuntime.resolveFx(w4db, "vanguard_base_rig", w4dev.paramS("fx", w4dev.name),
            w4dev, 10.0, 64.0, -50.0, 90.0F, bf.gfx.PaperDollRenderer.PLAYER_TP_RIG_SCALE,
            w4dpose, w4dsp, new double[3]);
         double[] w4dexp = w4db.socketWorldInto("vanguard_base_rig",
            w4dev.socket != null ? w4dev.socket : w4dev.bone,
            10.0, 64.0, -50.0, 90.0F, w4dpose, bf.gfx.PaperDollRenderer.PLAYER_TP_RIG_SCALE, new double[3]);
         check("r28 w4fx: the named fx anchors at the EVENT's bone/socket (socketWorldInto agreement, not center+1)",
            w4dsp.anchored && w4dexp != null
               && Math.abs(w4dsp.x - w4dexp[0]) < 1.0E-9
               && Math.abs(w4dsp.y - w4dexp[1]) < 1.0E-9
               && Math.abs(w4dsp.z - w4dexp[2]) < 1.0E-9
               && Math.abs(w4dsp.y - 65.0) > 0.01,
            "anchor=(" + w4dsp.x + "," + w4dsp.y + "," + w4dsp.z + ")");
         check("r28 w4fx: the recipe color parses + latches (#8c8982 for dodge_puff)",
            Math.abs(w4dsp.r - 0x8C / 255.0F) < 0.01 && Math.abs(w4dsp.g - 0x89 / 255.0F) < 0.01
               && Math.abs(w4dsp.b - 0x82 / 255.0F) < 0.01,
            String.format("(%.3f,%.3f,%.3f)", w4dsp.r, w4dsp.g, w4dsp.b));

         // -- (hop 1) the generic fallback keeps today's exact shape: a
         //    legacy drive (a sink the runtime NEVER fed context - how the
         //    sink looked before the Player handoff, e.g. a recipe-less
         //    name) still bursts material 39 at entity center+1 with the
         //    event count law.
         int w4before = w4ps.live();
         DesignBridge.ClipEvent w4ipev = null;
         for (DesignBridge.ClipEvent c : w4vrig.clips.get("item_place").events) {
            if ("fx".equals(c.type)) w4ipev = c;
         }
         bf.gfx.AnimRuntime.DefaultSink w4legacy =
            new bf.gfx.AnimRuntime.DefaultSink(null, null, null, w4ps, false);
         w4legacy.onClipEvent(w4ipev, "vanguard_base_rig", "item_place", 42L);
         check("r28 w4fx: the no-recipe/legacy drive keeps today's generic burst (material 39, center+1, event count)",
            w4legacy.fxEventCount == 1 && w4ps.live() - w4before == 10 && !w4legacy.lastFxHasRecipe
               && Math.abs(w4legacy.lastFxX) < 1.0E-9 && Math.abs(w4legacy.lastFxY - 1.0) < 1.0E-9
               && Math.abs(w4legacy.lastFxZ) < 1.0E-9,
            "delta=" + (w4ps.live() - w4before) + " y=" + w4legacy.lastFxY);

         // -- (hop 2) the mob lane: the furnace lord's Overheat_Transition
         //    authors fx furnace_soot on the smokestack bone (event t=0.7);
         //    the model's fx bank carries furnace_soot {kind smoke, color
         //    #171b20, count 22} and the event carries NO count param - so
         //    22 can only come from the recipe.
         DesignBridge.Model w4fm = w4db.parseJson(res("/boxmodels/foundry_furnace_lord.json"), "foundry_furnace_lord");
         w4models.put("foundry_furnace_lord", w4fm);
         bf.entity.BoxmodelMob.ensureBound(w4db, "foundry_furnace_lord");
         bf.entity.EliteMob w4em = new bf.entity.EliteMob("furnace_foreman_k9", "foundry_furnace_lord",
            1.0F, 10.0, 64.0, -50.0, new bf.util.Rng(3L));
         w4em.staggerTicks = 100;
         for (int i = 0; i < 46; i++) {
            w4em.pose(0.05F); // clipTime 0.69 < 0.7: the event has not fired
         }
         java.util.Map<String, float[]> w4snap = new java.util.HashMap<>();
         for (java.util.Map.Entry<String, float[]> en : w4em.livePose.entrySet()) {
            w4snap.put(en.getKey(), en.getValue().clone());
         }
         double w4mx = w4em.x, w4my = w4em.y, w4mz = w4em.z;
         w4em.pose(0.05F); // clipTime 0.705 >= 0.7: the fx event fires
         check("r28 w4fx: the MOB lane consumes its authored fx (furnace_soot: the RECIPE drives count 22 + color #171b20)",
            "furnace_soot".equals(w4em.pendingFxCue) && w4em.pendingFxFromRecipe && w4em.pendingFxCount == 22
               && Math.abs(w4em.pendingFxR - 0x17 / 255.0F) < 0.01
               && Math.abs(w4em.pendingFxG - 0x1B / 255.0F) < 0.01
               && Math.abs(w4em.pendingFxB - 0x20 / 255.0F) < 0.01,
            "cue=" + w4em.pendingFxCue + " count=" + w4em.pendingFxCount);
         double[] w4mexp = w4db.socketWorldInto("foundry_furnace_lord", "smokestack",
            w4mx, w4my, w4mz, 0.0F, w4snap, 1.0F, new double[3]);
         check("r28 w4fx: the mob fx anchors at the event's BONE through the live pose (smokestack socketWorldInto agreement)",
            w4mexp != null
               && Math.abs(w4em.pendingFxX - w4mexp[0]) < 1.0E-9
               && Math.abs(w4em.pendingFxY - w4mexp[1]) < 1.0E-9
               && Math.abs(w4em.pendingFxZ - w4mexp[2]) < 1.0E-9
               && Math.abs(w4em.pendingFxY - (w4my + 1.0)) > 0.01,
            "anchor=(" + w4em.pendingFxX + "," + w4em.pendingFxY + "," + w4em.pendingFxZ + ")");

         // -- (hop 2) the mob generic law: bramble's root_burst authors fx
         //    dirt_burst (params.count 14) but bramble ships NO fx bank -
         //    today's generic count law must hold, anchored at the event's
         //    bone (body), which is the entity base - not center+1.
         DesignBridge.Model w4bm = w4db.parseJson(res("/boxmodels/bramble_sentinel.json"), "bramble_sentinel");
         w4models.put("bramble_sentinel", w4bm);
         bf.entity.BoxmodelMob.ensureBound(w4db, "bramble_sentinel");
         bf.entity.BrambleSentinel w4b = new bf.entity.BrambleSentinel(10.0, 64.0, -50.0, new bf.util.Rng(7L));
         w4b.attackState = 3;
         w4b.attackT = 18;
         w4b.shielded = false;
         for (int i = 0; i < 53; i++) {
            w4b.pose(0.05F); // clipTime 0.795 < 0.8: not yet
         }
         java.util.Map<String, float[]> w4bsnap = new java.util.HashMap<>();
         for (java.util.Map.Entry<String, float[]> en : w4b.livePose.entrySet()) {
            w4bsnap.put(en.getKey(), en.getValue().clone());
         }
         double w4bx = w4b.x, w4by = w4b.y, w4bz = w4b.z;
         w4b.pose(0.05F); // clipTime 0.81 >= 0.8: the fx event fires
         double[] w4bexp = w4db.socketWorldInto("bramble_sentinel", "body",
            w4bx, w4by, w4bz, 0.0F, w4bsnap, 1.5F, new double[3]);
         check("r28 w4fx: a named fx WITHOUT a recipe keeps the generic law (dirt_burst: event count 14, bone-anchored, not center+1)",
            "dirt_burst".equals(w4b.pendingFxCue) && !w4b.pendingFxFromRecipe && w4b.pendingFxCount == 14
               && w4bexp != null
               && Math.abs(w4b.pendingFxX - w4bexp[0]) < 1.0E-9
               && Math.abs(w4b.pendingFxY - w4bexp[1]) < 1.0E-9
               && Math.abs(w4b.pendingFxZ - w4bexp[2]) < 1.0E-9
               && Math.abs(w4b.pendingFxY - (w4by + 1.0)) > 0.01,
            "cue=" + w4b.pendingFxCue + " count=" + w4b.pendingFxCount + " y=" + w4b.pendingFxY);

         // -- the EXACTLY-ONCE law survives the new consumption: one fire
         //    per action id at 1x and at 2x, no tail double-fires once the
         //    cursor completes, and stop() kills the un-fired remainder.
         bf.gfx.Particles w4ps2 = new bf.gfx.Particles(w4at);
         bf.gfx.AnimRuntime.DefaultSink w4sink2 =
            new bf.gfx.AnimRuntime.DefaultSink(null, null, null, w4ps2, false);
         bf.gfx.AnimRuntime.Player w4p2 = new bf.gfx.AnimRuntime.Player("vanguard_base_rig", w4db);
         w4p2.sink(w4sink2);
         w4p2.play("dodge", 1.0F);
         for (int i = 0; i < 60; i++) {
            w4p2.advancePres(1.0 / 60.0);
         }
         int w4one = w4ps2.live();
         w4p2.restart("dodge", 2.0F);
         for (int i = 0; i < 60; i++) {
            w4p2.advancePres(1.0 / 60.0);
         }
         int w4two = w4ps2.live();
         for (int i = 0; i < 240; i++) {
            w4p2.advancePres(1.0 / 60.0);
         }
         int w4tail = w4ps2.live();
         w4p2.restart("dodge", 1.0F);
         w4p2.advancePres(0.02); // sfx@0.02 fires; fx@0.06 has NOT
         w4p2.stop();
         for (int i = 0; i < 60; i++) {
            w4p2.advancePres(1.0 / 60.0);
         }
         check("r28 w4fx: fx exactly-once at 1x and 2x (8 particles per fire, no tail double-fires, stop kills the rest)",
            w4sink2.fxEventCount == 2 && w4one == 8 && w4two == 16 && w4tail == 16 && w4ps2.live() == 16,
            "one=" + w4one + " two=" + w4two + " tail=" + w4tail + " final=" + w4ps2.live()
               + " evts=" + w4sink2.fxEventCount);
      } catch (Throwable w4fx) {
         check("r28 w4fx: the fx-chain battery threw: " + w4fx, false);
      }

      // =========================================================================
      // W8 (A4-MACH) - the 15 canon mach_* machine rigs. Boot printed
      // "[designbridge] MISSING MODEL 'mach_*'" for every non-aliased key and
      // fell back to the animated placeholderV1 rig; the two MODEL_ALIASES
      // keys (mach_hv_relay_transformer, mach_floodlight_pylon) rendered the
      // shipped bespoke exports. All 15 authored rigs now ship on the
      // classpath, register through boxmodels/_manifest.txt (the loader's
      // data-driven key list - the only path that loads the two aliased keys'
      // OWN rigs) and bind their strata.materials.v1 sidecars through the
      // MANIFEST_STEMS registration (the WO2 silent-sidecar law).
      // =========================================================================
      try {
         DesignBridge w8db = new DesignBridge();
         w8db.loadAll();
         String[] w8Keys = {
             "mach_rotary_drill", "mach_fluid_pump_refinery", "mach_jaw_crusher",
             "mach_blast_furnace", "mach_assembler", "mach_robotics_bay", "mach_waterwheel_gen",
             "mach_steam_geothermal", "mach_optical_relay_solar", "mach_aether_reactor",
             "mach_battery_bank", "mach_hv_relay_transformer", "mach_floodlight_pylon",
             "mach_protocol_stash", "mach_research_terminal" };

         // -- (a) all 15 parse through the REAL loader with ZERO rejections:
         //    every key lands in models() after loadAll(), every file also
         //    re-parses clean through parseJson (the loader's own parser), and
         //    the loader's private r9Rejected counter (the ROUND 9 contract
         //    line) stays 0 - read the way the W4FX battery reads private
         //    state.
         int w8Rejected = -1;
         try {
            java.lang.reflect.Field w8r = DesignBridge.class.getDeclaredField("r9Rejected");
            w8r.setAccessible(true);
            w8Rejected = w8r.getInt(null);
         } catch (Throwable t) {
         }
         int w8Loaded = 0;
         int w8ReparseBad = 0;
         for (String w8k : w8Keys) {
            if (w8db.model(w8k) != null) {
               w8Loaded++;
            }
            if (w8db.parseJson(res("/boxmodels/" + w8k + ".json"), w8k) == null) {
               w8ReparseBad++;
            }
         }
         check("r28 w8 (a): all 15 mach_* rigs parse through the REAL DesignBridge loader with zero rejections",
             w8Loaded == 15 && w8ReparseBad == 0 && w8Rejected == 0,
             "loaded=" + w8Loaded + "/15 reparseBad=" + w8ReparseBad + " r9Rejected=" + w8Rejected);

         // -- (b) >= 4 cuboids per rig - the HeadlessTest pylon battery's
         //    floor now holds against the REAL rigs (it passed via the
         //    placeholder + alias pair before).
         int w8MinCuboids = Integer.MAX_VALUE;
         boolean w8AllFour = true;
         for (String w8k : w8Keys) {
            DesignBridge.Model w8m = w8db.model(w8k);
            int n = w8m == null ? 0 : w8m.cuboids.size();
            if (n < 4) {
               w8AllFour = false;
            }
            w8MinCuboids = Math.min(w8MinCuboids, n);
         }
         // the two MODEL_ALIASES keys must resolve their OWN exact rig now -
         // modelAny's exact lookup wins over the shipped-export alias.
         boolean w8ExactBeatsAlias = w8db.modelAny("mach_hv_relay_transformer") == w8db.model("mach_hv_relay_transformer")
             && w8db.modelAny("mach_floodlight_pylon") == w8db.model("mach_floodlight_pylon");
         check("r28 w8 (b): every mach_* rig carries >= 4 cuboids and the two aliased keys bind their OWN rigs (exact beats MODEL_ALIASES)",
             w8AllFour && w8ExactBeatsAlias,
             "minCuboids=" + w8MinCuboids + " exactBeatsAlias=" + w8ExactBeatsAlias);

         // -- (c) boot-log absence: placeholderV1 marks its fallback rigs
         //    with the " (PLACEHOLDER)" name suffix. The MISSING MODEL path
         //    is gone - assert ZERO placeholder rigs resolve corpus-wide.
         int w8Placeholders = 0;
         for (DesignBridge.Model w8m : w8db.models().values()) {
            if (w8m.name != null && w8m.name.contains("PLACEHOLDER")) {
               w8Placeholders++;
            }
         }
         check("r28 w8 (c): no mach_* key takes the placeholder path - ZERO placeholder rigs in the loaded corpus (the boot MISSING MODEL fallback is gone)",
             w8Placeholders == 0, "placeholderRigs=" + w8Placeholders);

         // -- (d) every sidecar slot resolves a real atlas texture layer and
         //    the draw lane APPLIED it (the W3S textureLayerAny drives): each
         //    manifest stem bakes to a layer, each precedence row for an
         //    authored hex WON via the sidecar channel, and every cuboid
         //    carries resolved top/side/bottom layers.
         int w8Stems = 0;
         int w8StemLayers = 0;
         int w8StemBad = 0;
         int w8Slots = 0;
         int w8SidecarWins = 0;
         int w8CuboidsBound = 0;
         int w8CuboidBad = 0;
         for (String w8k : w8Keys) {
            java.util.Map<String, String> w8mm = w8db.materialManifest(w8k);
            if (w8mm == null) {
               w8StemBad += 100;
               continue;
            }
            for (String w8stem : w8mm.values()) {
               w8Stems++;
               if (bf.gfx.Atlas.textureLayerAny(w8stem) >= 0) {
                  w8StemLayers++;
               } else {
                  w8StemBad++;
               }
            }
            for (DesignBridge.MaterialPrecedence w8mp : w8db.materialPrecedenceReport(w8k)) {
               if (w8mp.sidecarTexture != null) {
                  w8Slots++;
                  if ("sidecar".equals(w8mp.wonChannel) && w8mp.sidecarLayer >= 0
                      && w8mp.sidecarTexture.equals(w8mp.resolvedTexture)) {
                     w8SidecarWins++;
                  }
               }
            }
            for (DesignBridge.Cuboid w8c : w8db.model(w8k).cuboids) {
               if (w8c.layerTop >= 0 && w8c.layerSide >= 0 && w8c.layerBottom >= 0) {
                  w8CuboidsBound++;
               } else {
                  w8CuboidBad++;
               }
            }
         }
         check("r28 w8 (d): every mach_* sidecar slot resolves a real atlas texture layer and the draw lane applied it",
             w8StemBad == 0 && w8StemLayers == w8Stems && w8SidecarWins == w8Slots && w8CuboidBad == 0,
             "stems=" + w8Stems + " layers=" + w8StemLayers + " slots=" + w8Slots
                + " sidecarWins=" + w8SidecarWins + " cuboidsBound=" + w8CuboidsBound + "/" + (w8CuboidsBound + w8CuboidBad));

         // -- (e) the machine lane's data-driven fallback (Renderer
         //    firstLoopingClip: canon machines 193-208 have no hardcoded
         //    switch case) plays the model's FIRST LOOPING clip; evalClip
         //    consumes rot/pos only (color/scale/visible ride evalVisual,
         //    which the machine lane never calls), so each rig authors
         //    exactly ONE looping idle clip of rot/pos keys, <= 8 keys per
         //    bone, and the evaluated pose actually MOVES (sampled at the
         //    clip quarter - every bob/spin peaks off the t=0 base).
         int w8ClipBad = 0;
         int w8MaxKeys = 0;
         boolean w8PoseMoves = true;
         for (String w8k : w8Keys) {
            DesignBridge.Model w8m = w8db.model(w8k);
            String w8cn = w8db.firstLoopingClip(w8k);
            if (w8cn == null || w8m.clips.size() != 1 || !w8m.clips.get(w8cn).loop) {
               w8ClipBad++;
               continue;
            }
            DesignBridge.Clip w8clip = w8m.clips.get(w8cn);
            java.util.Map<String, float[]> w8p0 = new java.util.HashMap<>();
            java.util.Map<String, float[]> w8p1 = new java.util.HashMap<>();
            w8db.evaluatePose(w8k, w8cn, 0.0F, w8p0);
            w8db.evaluatePose(w8k, w8cn, w8clip.duration * 0.25F, w8p1);
            boolean w8Moved = false;
            for (DesignBridge.Track w8t : w8clip.tracks.values()) {
               w8MaxKeys = Math.max(w8MaxKeys, w8t.ts.length);
               if (w8t.ts.length > 8) {
                  w8ClipBad++;
               }
               // the machine lane consumes rot/pos only - visual grammar keys
               // (color/scale/visible) would silently never play there.
               for (int w8ki = 0; w8ki < w8t.ts.length; w8ki++) {
                  if (w8t.color != null && w8t.color[w8ki] != null) w8ClipBad++;
                  if (w8t.scale != null && w8t.scale[w8ki] != null) w8ClipBad++;
                  if (w8t.visible != null && w8t.visible[w8ki] != null) w8ClipBad++;
               }
               float[] w8a = w8p0.get(w8t.bone);
               float[] w8b = w8p1.get(w8t.bone);
               if (w8a != null && w8b != null) {
                  for (int w8ci = 0; w8ci < 6; w8ci++) {
                     if (Math.abs(w8a[w8ci] - w8b[w8ci]) > 1.0E-4F) {
                        w8Moved = true;
                     }
                  }
               }
            }
            if (!w8Moved) {
               w8PoseMoves = false;
            }
         }
         check("r28 w8 (e): each rig ships ONE looping rot/pos idle clip (<=8 keys/bone, no visual-grammar keys) that firstLoopingClip hands the machine lane a MOVING pose",
             w8ClipBad == 0 && w8PoseMoves,
             "bad=" + w8ClipBad + " maxKeysPerBone=" + w8MaxKeys + " allMove=" + w8PoseMoves);
      } catch (Throwable w8) {
         check("r28 w8: the machine-rig battery threw: " + w8, false);
      }
   }

   /** the out-item ids ("icon" fields) of a packed model row list - the
    *  F4/F5 pins compare the crafting bind's filtered rows against the
    *  registry's own tag sets through it. */
   private static java.util.Set<Integer> rowIcons(String modelPath) {
      java.util.Set<Integer> out = new java.util.HashSet<>();
      Object v = bf.ui.kit.KitDocument.MODEL.get(modelPath);
      if (v instanceof java.util.List<?> rows) {
         for (Object o : rows) {
            if (o instanceof java.util.Map<?, ?> m && m.get("icon") instanceof Number n) {
               out.add(n.intValue());
            }
         }
      }
      return out;
   }

   private static boolean enumHas(String name) {
      try {
         bf.entity.PlayerActions.State.valueOf(name);
         return true;
      } catch (Throwable t) {
         return false;
      }
   }
}
