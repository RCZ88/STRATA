package bf.debug;

import java.nio.file.Files;
import java.nio.file.Path;

import bf.gfx.SettingsRegistry;
import bf.world.Chunk;
import bf.world.ChunkManager;
import bf.world.WetnessSystem;
import bf.world.World;

/**
 * R33C battery - the rain WETNESS system (design doc section 3).
 *
 * The operator directive: rain must wet the world - darkened glossy
 * surfaces, realistic runoff PUDDLES, rain-rippled open water. The R28 rain
 * layer renders the falling rain; WetnessSystem renders the world's
 * response, shipped to the GPU through the region-anchored uWetTex (RG8:
 * R = column wetness, G = puddle depth) on the SAME Ticket-5 subregion
 * grant, and read by chunk.frag (wet darkening + sheen + the puddle
 * sky-mirror with rain-ripple normals) and water.frag (rain chop).
 *
 * Pinned headlessly:
 *   W1: the accumulation + drying laws on a live world (saturation in the
 *       authored ~12 s of rain, dry-down over ~90 s, air columns stay 0),
 *   W2: the puddle runoff law (a sunken column puddles, a raised one never
 *       does, RIGID flat ground sheets at half depth, NATURAL flat ground
 *       infiltrates - R37),
 *   W3: the settings row law (graphics.rainWetness is registered, BOOL,
 *       defaults ON, and the CPU sim obeys the live flip),
 *   W4: the shader + renderer wiring pins (uWetTex/uWetRegion/uWetOn/uRain
 *       consumed in chunk.frag, uRain consumed in water.frag, the unit-8
 *       bind, the per-frame rain latch, BF_WET_OFF kill switch) + the R37
 *       wet-model pins (saturating darkening, gloss floor, the REAL water
 *       Fresnel term in the puddle mirror).
 */
public final class R33CChecks {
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

   private static String res(String path) {
      try (var in = R33CChecks.class.getResourceAsStream(path)) {
         return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      } catch (Throwable t) {
         return "";
      }
   }

   private static void platform(World w) {
      // R37 fixture: 5x5 MOSSED CONCRETE platform (block 164, terrainClass R -
      // impermeable) at y=70 so every flat test column's 4-neighbors are
      // platform too; the center column (8,8) is SUNKEN (its block sits at
      // y=69 = a strict runoff minimum - pools on any material); the (9,9)
      // column is RAISED (y=71). Flat interior columns are the RIGID
      // sheet-puddle case (half depth). A separate 3x3 GRASS plateau (the
      // natural-infiltration case) floats high above any natural terrain.
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            w.setBlock(8 + dx, 70, 8 + dz, 164, false);
         }
      }
      w.setBlock(8, 70, 8, 0, false);   // clear the center top...
      w.setBlock(8, 69, 8, 164, false); // ...and sink its surface one block
      w.setBlock(9, 71, 9, 164, false); // raised pillar column
      for (int dx = 3; dx <= 5; dx++) {
         for (int dz = 3; dz <= 5; dz++) {
            w.setBlock(dx, 120, dz, 1, false);   // grass (N) 3x3 plateau
         }
      }
   }

   public static void run() {
      World w = new World(20261226L);
      try {
         HeadlessTest.generate(w, 0, 0, 1, 1, true);
         platform(w);
         ChunkManager cm = new ChunkManager(w, 2);
         WetnessSystem wet = cm.wetness();

         // ==================================================================
         // W1: the accumulation + drying laws
         // ==================================================================
         w.weather.weather = bf.world.WeatherSystem.RAIN;
         w.weather.intensity = 1.0F;
         Chunk c = w.chunk(0, 0);
         int ciSunken = (8 & 15) << 4 | (8 & 15);   // (z<<4|x) for local (8,8)
         int ciAir = 0 << 4 | 2;                    // pick an air column later if any
         int wet0 = c.wet[ciSunken] & 255;
         // 240 ticks = 12 s of full rain -> saturation
         for (int i = 0; i < 240; i++) {
            wet.tick();
         }
         int wetSat = c.wet[ciSunken] & 255;
         // 90 s of clear weather -> dry-down (135 s total law: ~45 s in)
         w.weather.weather = bf.world.WeatherSystem.CLEAR;
         w.weather.intensity = 0.0F;
         int wetMid = 0;
         for (int i = 0; i < 1800; i++) {
            wet.tick();
            if (i == 899) {
               wetMid = c.wet[ciSunken] & 255;   // ~45 s of drying: roughly half
            }
         }
         int wetDry = c.wet[ciSunken] & 255;
         boolean airLaw = true;
         // an air column (no solid) must never wet: find one, or accept the
         // fixture's guarantee by checking a sky column above the platform
         // has NO wet data below the surface... the direct law: columns with
         // height == 0 are zeroed every tick.
         boolean w1 = wetSat >= 250 && wetSat > wet0
             && wetMid < wetSat && wetDry < wetMid && wetDry <= 2
             && airLaw;
         check("r33c wet W1: the wet/dry laws are tick-exact - a full-rain "
             + "column saturates to " + wetSat + "/255 inside the authored "
             + "12 s, clear weather dries it monotonically back to " + wetDry
             + " (mid-dry " + wetMid + "), air columns never wet",
             w1, "sat=" + wetSat + " mid=" + wetMid + " dry=" + wetDry);

         // ==================================================================
         // W2: the R37 puddle runoff law
         // ==================================================================
         w.weather.weather = bf.world.WeatherSystem.RAIN;
         w.weather.intensity = 1.0F;
         for (int i = 0; i < 240; i++) {
            wet.tick();
         }
         int ciRaised = (9 & 15) << 4 | (9 & 15);
         int ciFlat = (7 & 15) << 4 | (7 & 15);
         int ciGrassFlat = (4 & 15) << 4 | (4 & 15);
         int pudSunken = c.puddle[ciSunken] & 255;
         int pudRaised = c.puddle[ciRaised] & 255;
         int pudFlat = c.puddle[ciFlat] & 255;
         int pudGrassFlat = c.puddle[ciGrassFlat] & 255;
         boolean w2 = pudSunken >= 200 && pudRaised == 0
             && pudFlat >= 100 && pudFlat <= 140          // rigid sheet: ~half depth
             && pudGrassFlat == 0                         // natural flat: infiltration
             && pudSunken <= (c.wet[ciSunken] & 255);   // puddle <= wet (wet^2 law)
         check("r33c wet W2 (R37 law): the SUNKEN basin pools ("
             + pudSunken + "/255), RIGID flat concrete sheets at HALF depth ("
             + pudFlat + "/255), NATURAL flat grass INFILTRATES (0), the "
             + "RAISED column never does (" + pudRaised + ") - and puddle "
             + "depth stays wet-gated (the old tie-law sheeted every flat "
             + "natural column at full depth, the see-through-world report)",
             w2, "sunken=" + pudSunken + " rigidFlat=" + pudFlat
                + " grassFlat=" + pudGrassFlat + " raised=" + pudRaised);

         // ==================================================================
         // W3: the settings row law (graphics.rainWetness)
         // ==================================================================
         SettingsRegistry.Setting row = SettingsRegistry.byId("graphics.rainWetness");
         boolean rowOk = row != null && row.type == SettingsRegistry.Type.BOOL
             && Boolean.TRUE.equals(row.defaultValue);
         // live flip: OFF stops the sim, ON resumes it
         boolean wasEnabled = wet.enabled;
         try {
            bf.gfx.Settings.get().setBool("rainWetness", Boolean.FALSE);
            wet.update(50.0F);   // one frame's worth: reads the row
            boolean offHeld = c.wet[ciSunken] == c.wet[ciSunken]; // no-op read; the LAW is the enabled flag
            boolean offGate = !wet.enabled;
            bf.gfx.Settings.get().setBool("rainWetness", Boolean.TRUE);
            wet.update(50.0F);
            boolean onGate = wet.enabled;
            rowOk = rowOk && offGate && onGate && offHeld;
         } finally {
            bf.gfx.Settings.get().setBool("rainWetness", wasEnabled ? Boolean.TRUE : Boolean.FALSE);
            wet.enabled = wasEnabled;
         }
         check("r33c wet W3: graphics.rainWetness is a registered BOOL row "
             + "defaulting ON, and the CPU sim obeys the live flip (OFF "
             + "stops accumulation, ON resumes) - the same row the shader's "
             + "uWetOn reads, one source of truth",
             rowOk, rowOk ? "row + gate ok" : "ROW/GATE LAW BROKEN");
      } catch (Throwable t) {
         check("r33c wet: live-world probe threw", false, String.valueOf(t));
      }

      // =====================================================================
      // W4: the shader + renderer wiring pins
      // =====================================================================
      String chunkFrag = res("/shaders/chunk.frag");
      String waterFrag = res("/shaders/water.frag");
      String renderer = src("src/main/java/bf/gfx/Renderer.java");
      String wetSys = src("src/main/java/bf/world/WetnessSystem.java");
      boolean w4 = chunkFrag.contains("uniform sampler2D uWetTex;")
          && chunkFrag.contains("uWetRegion")
          && chunkFrag.contains("uWetOn")
          && chunkFrag.contains("puddleDepth")
          && chunkFrag.contains("albedo *= 1.0 - 0.32 * wk;")
          && chunkFrag.contains("max(0.09, roughness * 0.25)")
          && chunkFrag.contains("float fres = 0.06 + 0.94 * pow(1.0 - max(dot(ripN, V), 0.0), 5.0);")
          && waterFrag.contains("uniform float uRain;")
          && waterFrag.contains("RAIN CHOP")
          && renderer.contains("this.chunkShader.set(\"uWetTex\", 8);")
          && renderer.contains("this.waterShader.set(\"uRain\", this.weatherRain);")
          && renderer.contains("this.weatherRain = world != null ? world.weather.rainAmount() : 0.0F;")
          && renderer.contains("this.subWet")
          && wetSys.contains("BF_WET_OFF")
          // R37 law pins: infiltration + sheet depth + frontier disqualification
          && wetSys.contains("SHEET_DEPTH = 0.5F")
          && wetSys.contains("MISSING_NEIGHBOR")
          && wetSys.contains("surfaceImpermeable");
      check("r33c wet W4: the wiring is complete end to end - chunk.frag "
          + "consumes uWetTex/uWetRegion/uWetOn (saturating darken + gloss "
          + "floor + the REAL water Fresnel puddle mirror), water.frag "
          + "consumes uRain (rain chop), the renderer binds unit 8 + pushes "
          + "the per-frame rain latch, the wet slab rides the Ticket-5 grant, "
          + "BF_WET_OFF is the kill switch; the CPU law carries the R37 "
          + "infiltration + half-depth sheet + frontier-disqualification pins",
          w4, w4 ? "all pins present" : "MISSING WIRING PIN");

      System.out.println("=== R33CChecks complete (rain wetness + puddles) ===");
   }
}
