package bf.debug;

import bf.world.World;
import bf.world.gen.MacroSiteRegistry;
import bf.world.gen.StructureLoader;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * STAGE-3A battery (HeadlessTest): the per-stratum atmosphere UBO (binding 2),
 * the region water curl wiring, the Gloom-zone density channel
 * (u_glassAndChamfer.w), the stratum-scoped landmark placement and the
 * campSockets structure honoring - every check HEADLESS-SAFE (pure Java +
 * source-law scans; the GL-side read-backs live in the windowed
 * STRATA_GLGATE_MODE=rmlui gate, which reads the live binding-2 UBO off the
 * GPU at four stratum vantages).
 *
 * The one law this battery pins end to end for each contract:
 *   UBO 2     - bindings 0/1 frozen, binding 2 the ONLY uniform block at 2,
 *               the pure palette resolver reproduces the authored spec at
 *               S1/S2/S3/S4 + Under-Shelf + neutral, and the neutral case
 *               walks the shader composite back to the EXACT stock fog.
 *   CURL      - the registry's authored curl (shallows 0.05/48/0.06, trench
 *               0.35/64/0.08) is what the Renderer resolves and the water
 *               program consumes; the fixed R21 analytical wave is gone.
 *   GLOOM     - the Gloom-ZONE density rides u_glassAndChamfer.w into both
 *               fog shaders; UBO binding 0 keeps the player EXPOSURE and
 *               binding 1 keeps the lights, untouched.
 *   SCOPING   - every landmark placement is legal at its own anchor
 *               (stratum + median law); blast_hall_04 never surfaces.
 *   CAMPS     - every socket's authored `structure` pick stamps its FULL
 *               template beside the camp, and the camp core stays intact.
 */
public final class Stage3AChecks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   /** Same resolver as the gfix group: the battery runs from a scratch CWD
    * with a read-through blockforge symlink, so source reads fall back to
    * blockforge/<path> (HeadlessTest.readText's law). */
   private static String readText(String path) throws Exception {
      java.nio.file.Path var1 = java.nio.file.Path.of(path);
      if (!java.nio.file.Files.exists(var1)) {
         var1 = java.nio.file.Path.of("blockforge", path);
      }

      return java.nio.file.Files.readString(var1);
   }

   public static void run(long var0) {
      World var1 = new World(var0);
      stage3aUboChecks(var1);
      stage3aCurlChecks();
      stage3aGloomChannelChecks();
      stage3aScopingChecks(var1);
      stage3aCampChecks(var1);
   }

   // =====================================================================
   // A. UBO binding 2 - the per-stratum atmosphere carrier
   // =====================================================================
   private static void stage3aUboChecks(World var1) {
      // A1. the frozen contract: binding 2 = the biome block, 16 bytes; the
      //     legacy bindings 0/1 keep their identity.
      check("stage3a ubo: binding 2 is the biome atmosphere block (BINDING_BIOME=2, 16 bytes)",
            bf.gfx.ShaderUniformManager.BINDING_BIOME == 2 && bf.gfx.ShaderUniformManager.BLOCK_SIZE_BIOME == 16);
      check("stage3a ubo: legacy bindings frozen (0 = gameplay state, 1 = lights)",
            bf.gfx.ShaderUniformManager.BINDING == 0 && bf.gfx.ShaderUniformManager.BINDING_LIGHTS == 1
            && bf.gfx.ShaderUniformManager.BLOCK_SIZE == 80 && bf.gfx.ShaderUniformManager.BLOCK_SIZE_LIGHTS == 784);

      // A2. the single bind: exactly ONE glBindBufferBase into the UBO
      //     namespace at index 2, and it targets the biome buffer.
      try {
         String var2 = readText("src/main/java/bf/gfx/ShaderUniformManager.java");
         int var3 = 0;

         for (int var4 = 0; (var4 = var2.indexOf("glBindBufferBase(35345", var4)) >= 0; var4 += 10) {
            String var5 = var2.substring(var4, Math.min(var2.length(), var4 + 40));
            if (var5.contains("BINDING_BIOME")) {
               var3++;
            }
         }

         check("stage3a ubo: exactly one GL_UNIFORM_BUFFER bind at index 2 (the biome block)", var3 == 1);
         check("stage3a ubo: the manager frees the biome buffer at shutdown",
               var2.contains("glDeleteBuffers(this.biomeUbo)"));
      } catch (Exception var14) {
         check("stage3a ubo: ShaderUniformManager source readable", false);
      }

      // A3. the collision-free proof: chunk.frag + water.frag declare the
      //     binding-2 block; NO other shader declares binding = 2; the eye
      //     adaptation compute shaders bind std430 SSBO buffers (a separate
      //     GL namespace) at 0/1 only.
      try {
         String var6 = readText("src/main/resources/shaders/chunk.frag");
         String var7 = readText("src/main/resources/shaders/water.frag");
         String var8 = readText("src/main/resources/shaders/eye_histogram.comp");
         String var9 = readText("src/main/resources/shaders/eye_adapt.comp");
         check("stage3a ubo: chunk.frag + water.frag declare the BiomeAtmosphereUBO at binding 2",
               var6.contains("layout(std140, binding = 2) uniform BiomeAtmosphereUBO")
               && var7.contains("layout(std140, binding = 2) uniform BiomeAtmosphereUBO"));
         boolean var10 = true;
         String[] var11 = {
            "blur.frag", "box.frag", "boxprepass.frag", "bright.frag", "hud.frag",
            "line.frag", "particle.frag", "post.frag", "prepass.frag", "rain.frag",
            "sky.frag", "taas.frag", "chunk.vert", "water.vert", "sky.vert",
            "rt.comp", "rt_denoise.comp", "gtao.comp", "gtao_blur.comp", "shadow.frag",
         };

         for (String var12 : var11) {
            try {
               String var13 = readText("src/main/resources/shaders/" + var12);
               if (var13 != null && var13.contains("binding = 2")) {
                  var10 = false;
               }
            } catch (Exception ignore) {
            }
         }

         check("stage3a ubo: no other shader declares binding = 2 (collision-free namespace)", var10);
         check("stage3a ubo: the eye-adaptation SSBOs live in the std430 namespace at 0/1 (not UBO 2)",
               var8.contains("layout(std430, binding = 0) buffer HistBuffer")
               && var9.contains("layout(std430, binding = 0) buffer HistBuffer")
               && var9.contains("layout(std430, binding = 1) buffer ExpoBuffer"));
      } catch (Exception var15) {
         check("stage3a ubo: shader sources readable", false);
      }

      // A4. the pure palette resolver - the authored spec, blended per the
      //     terrain shape() law. Real seed layout, no GL.
      long var16 = var1.gen.seed();
      bf.world.gen.StrataLayout var17 = var1.gen.strata;
      float[] var18 = new float[4];

      // S1 Overgrown Shelf (inside ring 1, above the under-shelf band)
      bf.gfx.Renderer.biomeFogFor(var1.gen, 100.0, 90.0, 0.0, 0.5F, 0.6F, 0.7F, 0.0F, false, var18);
      check("stage3a fog: S1 resolves the authored mossy shelf palette #A9C2B8 @ density 1.0",
            Math.abs(var18[0] - 0.663F) < 0.002F && Math.abs(var18[1] - 0.761F) < 0.002F
            && Math.abs(var18[2] - 0.722F) < 0.002F && Math.abs(var18[3] - 1.0F) < 0.001F,
            String.format(java.util.Locale.ROOT, "%.3f/%.3f/%.3f a=%.2f", var18[0], var18[1], var18[2], var18[3]));

      // S2 Ashen Foundry Basin (inside ring 2)
      bf.gfx.Renderer.biomeFogFor(var1.gen, 1500.0, 90.0, 0.0, 0.5F, 0.6F, 0.7F, 0.0F, false, var18);
      check("stage3a fog: S2 resolves the authored ash murk #2E2421 @ density 1.6",
            Math.abs(var18[0] - 0.180F) < 0.002F && Math.abs(var18[1] - 0.141F) < 0.002F
            && Math.abs(var18[2] - 0.129F) < 0.002F && Math.abs(var18[3] - 1.6F) < 0.001F,
            String.format(java.util.Locale.ROOT, "%.3f/%.3f/%.3f a=%.2f", var18[0], var18[1], var18[2], var18[3]));

      // S4 Fractured Spire (inside ring 4, above the spire band)
      bf.gfx.Renderer.biomeFogFor(var1.gen, 2700.0, 170.0, 0.0, 0.5F, 0.6F, 0.7F, 0.0F, false, var18);
      check("stage3a fog: S4 resolves the authored thin spire air #D8E2EE @ density 0.6",
            Math.abs(var18[0] - 0.847F) < 0.002F && Math.abs(var18[1] - 0.886F) < 0.002F
            && Math.abs(var18[2] - 0.933F) < 0.002F && Math.abs(var18[3] - 0.6F) < 0.001F,
            String.format(java.util.Locale.ROOT, "%.3f/%.3f/%.3f a=%.2f", var18[0], var18[1], var18[2], var18[3]));

      // Under-Shelf (Y < 47+ band: full damp shadow tint)
      bf.gfx.Renderer.biomeFogFor(var1.gen, 100.0, 40.0, 0.0, 0.5F, 0.6F, 0.7F, 0.0F, false, var18);
      check("stage3a fog: the Under-Shelf band resolves the damp shadow tint #2A343C @ density 1.5",
            Math.abs(var18[0] - 0.165F) < 0.002F && Math.abs(var18[1] - 0.204F) < 0.002F
            && Math.abs(var18[2] - 0.235F) < 0.002F && Math.abs(var18[3] - 1.5F) < 0.001F,
            String.format(java.util.Locale.ROOT, "%.3f/%.3f/%.3f a=%.2f", var18[0], var18[1], var18[2], var18[3]));

      // the blend window: mid-band (Y=51) sits strictly between the two laws
      bf.gfx.Renderer.biomeFogFor(var1.gen, 100.0, 51.0, 0.0, 0.5F, 0.6F, 0.7F, 0.0F, false, var18);
      check("stage3a fog: the Under-Shelf blend window (Y 55..47) is smooth, not a snap",
            var18[0] > 0.166F && var18[0] < 0.663F && var18[3] > 1.001F && var18[3] < 1.499F,
            String.format(java.util.Locale.ROOT, "r=%.3f a=%.2f", var18[0], var18[3]));

      // S3 trench sector: find a point inside the authored angular sectors
      double[] var19 = null;

      for (int var20 = 0; var20 < 720 && var19 == null; var20++) {
         double var21 = Math.toRadians((double)var20 * 0.5);
         double var22 = 1900.0;

         for (double var23 = 1250.0; var23 < 2560.0 && var19 == null; var23 += 50.0) {
            double var25 = Math.cos(var21) * var23;
            double var27 = Math.sin(var21) * var23;
            if (var17.trenchMask((int)Math.floor(var25), (int)Math.floor(var27), Math.hypot(var25, var27)) > 0.999) {
               var19 = new double[]{var25, 90.0, var27};
            }
         }
      }

      boolean var28 = var19 != null;

      float[] var29 = new float[4];
      if (var28) {
         bf.gfx.Renderer.biomeFogFor(var1.gen, var19[0], var19[1], var19[2], 0.5F, 0.6F, 0.7F, 0.0F, false, var29);
      }

      check("stage3a fog: the S3 trench sector resolves the muted overcast slate #46525C @ density 2.2 (the air identity)",
            var28 && Math.abs(var29[0] - 0.275F) < 0.002F && Math.abs(var29[1] - 0.322F) < 0.002F
            && Math.abs(var29[2] - 0.361F) < 0.002F && Math.abs(var29[3] - 2.2F) < 0.001F,
            var28 ? String.format(java.util.Locale.ROOT, "%.3f/%.3f/%.3f a=%.2f", var29[0], var29[1], var29[2], var29[3]) : "no trench point found");

      // A5. the neutral law: a post-1.0 stratum walks the shader composite
      //     (palette x tod-luma, then the Gloom lerp) back to the EXACT stock
      //     fog color - the composite must reproduce the INPUT (post-gloom)
      //     fogColor bit-exactly, which IS what the stock shader rendered.
      float var30 = 0.5F;
      float var31 = 0.6F;
      float var32 = 0.7F;
      float var33 = 0.3F;
      bf.gfx.Renderer.biomeFogFor(var1.gen, 3500.0, 90.0, 0.0, var30, var31, var32, var33, false, var18);
      // the in-shader composite, evaluated on the CPU exactly as chunk.frag does
      float var34 = Math.clamp((var30 * 0.299F + var31 * 0.587F + var32 * 0.114F) * 2.2F, 0.12F, 1.3F);
      float var35 = 0.72F * var33;
      float var36 = var18[0] * var34;
      float var37 = var18[1] * var34;
      float var38 = var18[2] * var34;
      var36 += (0.048F - var36) * var35;
      var37 += (0.062F - var37) * var35;
      var38 += (0.075F - var38) * var35;
      check("stage3a fog: neutral strata reproduce the STOCK fog bit-exactly through the shader composite (inversion proof)",
            Math.abs(var36 - var30) < 0.0005F && Math.abs(var37 - var31) < 0.0005F && Math.abs(var38 - var32) < 0.0005F,
            String.format(java.util.Locale.ROOT, "composite %.5f/%.5f/%.5f vs stock %.5f/%.5f/%.5f", var36, var37, var38, var30, var31, var32));
      // the underwater gate: underwater the neutral payload skips the gloom
      // inversion (computeSky never shifts the underwater fog color)
      bf.gfx.Renderer.biomeFogFor(var1.gen, 3500.0, 90.0, 0.0, var30, var31, var32, var33, true, var18);
      float var42 = Math.clamp((var30 * 0.299F + var31 * 0.587F + var32 * 0.114F) * 2.2F, 0.12F, 1.3F);
      check("stage3a fog: the neutral payload carries density 1.0 (stock Beer-Lambert)",
            Math.abs(var18[3] - 1.0F) < 0.001F);
      check("stage3a fog: underwater neutral payload skips the gloom inversion (the dive identity is never double-corrected)",
            Math.abs(var18[0] * var42 - var30) < 0.0005F && Math.abs(var18[1] * var42 - var31) < 0.0005F
            && Math.abs(var18[2] * var42 - var32) < 0.0005F,
            String.format(java.util.Locale.ROOT, "%.5f/%.5f/%.5f a=%.2f", var18[0], var18[1], var18[2], var18[3]));

      // A6. the ring-boundary blend: at the S1->S2 boundary the palette sits
      //     strictly between the two authored palettes (smoothstep, no snap)
      bf.gfx.Renderer.biomeFogFor(var1.gen, 900.0, 90.0, 0.0, 0.5F, 0.6F, 0.7F, 0.0F, false, var18);
      check("stage3a fog: the S1/S2 ring boundary blends smoothly (palette strictly between the authored rows)",
            var18[0] > 0.181F && var18[0] < 0.662F && var18[3] > 1.001F && var18[3] < 1.599F,
            String.format(java.util.Locale.ROOT, "r=%.3f a=%.2f", var18[0], var18[3]));

      // A7. the upload runs BEFORE the rendering passes: the resolver is
      //     invoked in the frame prologue, ahead of the sky / chunk binds.
      try {
         String var43 = readText("src/main/java/bf/gfx/Renderer.java");
         int var44 = var43.indexOf("this.updateBiomeAtmosphere(var1, var19, var21, var23, var17)");
         int var46 = var43.indexOf("this.ubo.updateBiome();", var43.indexOf("private void updateBiomeAtmosphere"));
         int var48 = var43.indexOf("this.skyShader.bind()", var44);
         int var45 = var43.indexOf("this.chunkShader.bind()", var44);
         check("stage3a fog: updateBiomeAtmosphere resolves + uploads UBO 2 before any fog-bearing pass renders",
               var44 > 0 && var46 > 0 && var48 > var44 && var45 > var48);
         check("stage3a fog: the sky pass pushes the biome mirror (biomeSkyFog) as the horizon fog band",
               var43.contains("this.skyShader.set(\"uFogColor\", var17 ? this.fogColor : this.biomeSkyFog)"));
      } catch (Exception var47) {
         check("stage3a fog: Renderer source readable", false);
      }
   }

   // =====================================================================
   // B. The region water curl (WaterRegionRegistry -> water.vert/.frag)
   // =====================================================================
   private static void stage3aCurlChecks() {
      // B1. the registry parses the authored curl for BOTH regions (the same
      //     classpath document the game loads)
      bf.water.WaterRegionRegistry var1 = new bf.water.WaterRegionRegistry(8);

      try {
         String var100 = new String(
            bf.water.WaterRegionRegistry.class.getResourceAsStream("/data/water_regions.json").readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8);
         var1.loadFromJson(var100);
      } catch (Exception var14) {
         check("stage3a curl: water_regions.json readable from the classpath", false);
         return;
      }

      check("stage3a curl: default_shallows carries the authored shelf ripple (0.05 m @ 48 m @ 0.06 Hz)",
            var1.getRegionCount() >= 1 && Math.abs(var1.curlAmpMs[0] - 0.05F) < 1.0E-4F
            && Math.abs(var1.curlWaveLenM[0] - 48.0F) < 1.0E-3F && Math.abs(var1.curlFreqHz[0] - 0.06F) < 1.0E-4F);
      int var2 = var1.findIndexById("stratum3_abyssal_trench");
      check("stage3a curl: stratum3_abyssal_trench carries the authored rollers (0.35 m @ 64 m @ 0.08 Hz)",
            var2 > 0 && Math.abs(var1.curlAmpMs[var2] - 0.35F) < 1.0E-4F
            && Math.abs(var1.curlWaveLenM[var2] - 64.0F) < 1.0E-3F && Math.abs(var1.curlFreqHz[var2] - 0.08F) < 1.0E-4F);

      // B2. the Renderer resolves the camera region's curl once per frame and
      //     pushes it to the water program (both stages share the program)
      try {
         String var3 = readText("src/main/java/bf/gfx/Renderer.java");
         check("stage3a curl: the Renderer resolves the live region curl (curlAmpMs/curlWaveLenM/curlFreqHz) at the camera",
               var3.contains("this.waterCurlAmp = varWrReg.curlAmpMs[varWrIdx]")
               && var3.contains("this.waterCurlWaveLen = Math.max(4.0F, varWrReg.curlWaveLenM[varWrIdx])")
               && var3.contains("this.waterCurlFreq = Math.max(0.005F, varWrReg.curlFreqHz[varWrIdx])"));
         check("stage3a curl: the water program receives uCurlAmp/uCurlWaveLen/uCurlFreq + the uCamUnder gate",
               var3.contains("this.waterShader.set(\"uCurlAmp\", this.waterCurlAmp)")
               && var3.contains("this.waterShader.set(\"uCurlWaveLen\", this.waterCurlWaveLen)")
               && var3.contains("this.waterShader.set(\"uCurlFreq\", this.waterCurlFreq)")
               && var3.contains("this.waterShader.set(\"uCamUnder\", var17 ? 1 : 0)"));
      } catch (Exception var15) {
         check("stage3a curl: Renderer source readable", false);
      }

      // B3. the shaders: the vertex swell is curl-driven (the fixed R21
      //     wavelengths are GONE), and the fragment folds the curl slope
      try {
         String var4 = readText("src/main/resources/shaders/water.vert");
         String var5 = readText("src/main/resources/shaders/water.frag");
         check("stage3a curl: water.vert drives the three-octave swell off the authored curl",
               var4.contains("uniform float uCurlAmp") && var4.contains("uniform float uCurlWaveLen")
               && var4.contains("uniform float uCurlFreq") && var4.contains("k1 = 6.2831853 / uCurlWaveLen")
               && var4.contains("sin(w1) * 0.55 + sin(w2) * 0.28 + sin(w3) * 0.17")
               && var4.contains("swell *= uCurlAmp"));
         check("stage3a curl: the fixed R21 analytical wave is gone from water.vert (no hardcoded 6.1/2.9/1.7 m chop)",
               !var4.contains("p.x * 1.03 + p.z * 0.52") && !var4.contains("w1 * 0.055"));
         check("stage3a curl: water.frag folds the curl's analytic slope into the wave normal",
               var5.contains("float curlSlope = cos(curlPh) * uCurlAmp * curlK * 0.55")
               && var5.contains("N = normalize(N + vec3(0.894, 0.0, 0.447) * curlSlope)"));
         check("stage3a curl: water.frag gates the biome surface fog to the above-water camera (the dive identity untouched)",
               var5.contains("if (uCamUnder == 1)") && var5.contains("u_biomeFogColorDensity.a"));
      } catch (Exception var16) {
         check("stage3a curl: water shader sources readable", false);
      }
   }

   // =====================================================================
   // C. u_glassAndChamfer.w - the Gloom-ZONE density channel
   // =====================================================================
   private static void stage3aGloomChannelChecks() {
      try {
         String var1 = readText("src/main/java/bf/gfx/Renderer.java");
         String var2 = readText("src/main/resources/shaders/chunk.frag");
         String var3 = readText("src/main/resources/shaders/water.frag");
         check("stage3a gloom: u_glassAndChamfer is declared by BOTH fog-bearing shaders",
               var2.contains("uniform vec4 u_glassAndChamfer") && var3.contains("uniform vec4 u_glassAndChamfer"));
         check("stage3a gloom: the Renderer pushes the Gloom-ZONE density on .w through pushGlassChamfer (never a UBO grow)",
               var1.contains("s.set(\"u_glassAndChamfer\", glass, 0.0F, 0.0F, this.gloom)")
               && var1.contains("this.pushGlassChamfer(this.chunkShader, 0.0F)")
               && var1.contains("this.pushGlassChamfer(this.chunkShader, 1.0F)")
               && var1.contains("this.pushGlassChamfer(this.waterShader, 0.0F)"));
         check("stage3a gloom: the fog composites lerp through the zone density toward the gloom tint (the computeSky law)",
               var2.contains("biomeFog = mix(biomeFog, vec3(0.048, 0.062, 0.075), gk)")
               && var2.contains("float gk = 0.72 * u_glassAndChamfer.w")
               && var3.contains("float gk = 0.72 * u_glassAndChamfer.w"));
         check("stage3a gloom: the ZONE density source is Main.gloomAt (the per-stratum exposure), not the player meter",
               readText("src/main/java/bf/Main.java").contains("renderer.gloom = gloomAt(player.x, player.z)"));
      } catch (Exception var4) {
         check("stage3a gloom: sources readable", false);
      }
   }

   // =====================================================================
   // D. Stratum-scoped landmark placement (the flat 34-list is dead)
   // =====================================================================
   private static void stage3aScopingChecks(World var1) {
      // D1. the scope law, table-level
      check("stage3a scope: blast_hall_04 is pinned to the Under-Shelf band (surface, never Y >= 54)",
            bf.world.gen.StructureLoader.landmarkAllowedIn("blast_hall_04", 1, 53)
            && !bf.world.gen.StructureLoader.landmarkAllowedIn("blast_hall_04", 1, 54)
            && !bf.world.gen.StructureLoader.landmarkAllowedIn("blast_hall_04", 1, 80)
            && !bf.world.gen.StructureLoader.landmarkAllowedIn("blast_hall_04", 3, 30)
            && !bf.world.gen.StructureLoader.landmarkAllowedIn("blast_hall_04", 4, 30));
      check("stage3a scope: the surface cohort is stratum-pinned (S1 camps / S2 industry / S5 rift flora)",
            bf.world.gen.StructureLoader.landmarkAllowedIn("habitat_theta_7", 1, 80)
            && !bf.world.gen.StructureLoader.landmarkAllowedIn("habitat_theta_7", 2, 80)
            && bf.world.gen.StructureLoader.landmarkAllowedIn("industrial_kiln_foundry", 2, 80)
            && !bf.world.gen.StructureLoader.landmarkAllowedIn("industrial_kiln_foundry", 1, 80)
            && bf.world.gen.StructureLoader.landmarkAllowedIn("tree_rift_helix_banyan_m", 5, 80)
            && !bf.world.gen.StructureLoader.landmarkAllowedIn("tree_rift_helix_banyan_m", 1, 80));
      check("stage3a scope: the flora canon mirrors region_flora.json (cedar=S1, banyan=S2, mangrove=S3, cypress=S4)",
            bf.world.gen.StructureLoader.landmarkAllowedIn("tree_sluice_cedar_m", 1, 80)
            && bf.world.gen.StructureLoader.landmarkAllowedIn("tree_cinder_banyan_m", 2, 80)
            && bf.world.gen.StructureLoader.landmarkAllowedIn("tree_abyssal_mangrove_m", 3, 80)
            && bf.world.gen.StructureLoader.landmarkAllowedIn("tree_spire_cypress_m", 4, 80)
            && bf.world.gen.StructureLoader.stratumScopeOf("tree_conduit_strangler_m").equals("under"));

      // D2. the behavioral law: across a radial sweep of regions spanning all
      //     five strata, EVERY primary placement is in-scope at its own
      //     anchor (stratum at the footprint center + the median law) - and
      //     blast_hall_04 never appears with a surface median.
      int var2 = 0;
      int var3 = 0;
      boolean var4 = true;
      boolean var5 = false;
      boolean var6 = false;

      for (int var7 = -8; var7 <= 12; var7++) {
         for (int var8 = -6; var8 <= 8; var8++) {
            StructureLoader.Placement var9 = var1.gen.landmarks.placementForRegion(var7, var8);
            if (var9 != null) {
               var2++;
               int var10 = var1.gen.getStratumAt(var9.ax + var9.landmark.w / 2, var9.az + var9.landmark.d / 2);
               boolean var11 = bf.world.gen.StructureLoader.landmarkAllowedIn(var9.landmark.key, var10, var9.medianY);
               var4 &= var11;
               if (!var11) {
                  var3++;
               }

               if ("blast_hall_04".equals(var9.landmark.key)) {
                  var5 = true;
                  if (var9.medianY + 1 >= bf.world.gen.StructureLoader.UNDER_SHELF_Y) {
                     var6 = true;
                  }
               }
            }
         }
      }

      check("stage3a scope: every region landmark is in-scope at its own anchor (" + var2 + " placements, " + var3 + " violations)",
            var2 >= 20 && var4);
      check("stage3a scope: blast_hall_04 only ever stamps inside the Under-Shelf band",
            var5 && !var6, var5 ? "hall placed at least once, none at surface" : "hall not in sweep");
   }

   // =====================================================================
   // E. CampSpawner honors the socket's authored structure
   // =====================================================================
   private static void stage3aCampChecks(World var1) {
      // E1. the registry: every socket's pick belongs to its authored list
      java.util.List<MacroSiteRegistry.CampSocket> var2 = var1.gen.macroSites.campSockets(1);
      java.util.List<String> var3 = java.util.List.of(
         "raider_camp_outpost", "outpost_field_workshop", "perimeter_watchtower", "habitat_theta_7");
      boolean var4 = !var2.isEmpty();

      for (MacroSiteRegistry.CampSocket var5 : var2) {
         var4 &= var5.structure != null && var3.contains(var5.structure);
      }

      java.util.List<MacroSiteRegistry.CampSocket> var6 = var1.gen.macroSites.campSockets(2);
      java.util.List<String> var7 = java.util.List.of(
         "industrial_kiln_foundry", "security_gatehouse_bunker", "ruined_gloom_vault");
      boolean var8 = !var6.isEmpty();

      for (MacroSiteRegistry.CampSocket var9 : var6) {
         var8 &= var9.structure != null && var7.contains(var9.structure);
      }

      check("stage3a camps: every S1 socket honors the authored structures list (habitat/watchtower/raider/workshop)", var4);
      check("stage3a camps: every S2 socket honors the authored structures list (kiln/gatehouse/vault)", var8);

      // E2. behavioral: generate ONE window covering the camp disc AND every
      //     chunk the honored structure's push-out footprint can touch (the
      //     anchor lands within radius + 6 + half the template + the template
      //     extent of the socket center), then account the FULL template -
      //     every authored cell stamped exactly once across the chunks.
      MacroSiteRegistry.CampSocket var10 = var2.get(0);
      String var11 = "1#0";
      boolean var12 = false;

      try {
         int var13 = (int)Math.round(var10.cx);
         int var14 = (int)Math.round(var10.cz);
         // one generate pass: HeadlessTest.generate re-creates chunks it
         // covers, so a second overlapping call would DOUBLE-STAMP and
         // double-count - the window must cover everything in one go.
         int var15 = Math.floorDiv(var13 - 150, 16);
         int var16 = Math.floorDiv(var13 + 150, 16);
         int var17 = Math.floorDiv(var14 - 150, 16);
         int var18 = Math.floorDiv(var14 + 150, 16);
         HeadlessTest.generate(var1, var15, var17, var16 - var15 + 1, var18 - var17 + 1, true);
         String var19 = var1.gen.campSpawner.campStructures.get(var11);
         var12 = var19 != null && var3.contains(var19);
         check("stage3a camps: socket 1#0's chosen structure is a real authored pick (" + var19 + ")",
               var12);

         if (var12) {
            int[] var20 = var1.gen.campSpawner.campStructureAnchor.get(var11);
            StructureLoader.Landmark var21 = var1.gen.landmarks.get(var19);
            // the expected count: every template cell that resolves to a
            // real block (material set + mapped block non-zero)
            int var22 = 0;

            for (int var23 = 0; var23 < var21.count; var23++) {
               int var24 = var21.cellMat[var23] & 255;
               int var25 = var24 < var21.matBlocks.length ? var21.matBlocks[var24] : 35;
               if (var24 != 0 && var25 != 0) {
                  var22++;
               }
            }

            long var26 = var1.gen.campSpawner.campStructureCells.getOrDefault(var11 + "|" + var19, 0L);
            check("stage3a camps: the honored structure stamps its FULL template beside the camp ("
                  + var26 + " cells written vs " + var22 + " authored)",
                  var26 == (long)var22, var19);
            // the camp core stays intact: the sentry turret, transformer and
            // loot pod law is owned by the sC battery; here prove the disc
            // still centers (campCenters registered for this socket's stratum)
            boolean var27 = false;

            for (int[] var28 : var1.campCenters) {
               if (var28[3] == 1 && Math.abs(var28[0] - var13) <= 8 && Math.abs(var28[2] - var14) <= 8) {
                  var27 = true;
               }
            }

            check("stage3a camps: the camp core still registers its center (the structure adds to, never replaces, the camp)", var27);
         }
      } catch (Throwable var29) {
         check("stage3a camps: socket structure battery threw: " + var29, false);
      }
   }
}
