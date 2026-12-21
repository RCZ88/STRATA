package bf.gfx;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL45C;

public final class ShaderUniformManager {
   public static final int BINDING = 0;
   public static final int BLOCK_SIZE = 80;
   public static final int BINDING_LIGHTS = 1;
   public static final int BLOCK_SIZE_LIGHTS = 784;
   public static final int MAX_LIGHTS = 16;
   /**
    * STAGE-3A: UBO Binding 2 - the per-stratum biome atmosphere block
    * (u_biomeFogColorDensity: rgb = the stratum fog palette color, a = the
    * density multiplier). VERIFIED COLLISION-FREE against every other
    * indexed buffer bind in the engine:
    *   - Bindings 0 (GameplayStateUBO) and 1 (DynamicLightsUBO) are FROZEN
    *     and untouched (see the constructor - identical code paths).
    *   - Renderer.runEyeAdaptation's SSBO binds (Renderer.java:5045-5055) use
    *     GL_SHADER_STORAGE_BUFFER (37074) at indices 0/1 - a SEPARATE GL
    *     binding namespace from GL_UNIFORM_BUFFER (35345); their shaders
    *     (eye_histogram.comp / eye_adapt.comp) declare std430 buffer blocks
    *     at those indices, not uniform blocks at 2.
    *   - No other code path calls glBindBufferBase(35345, 2, ...) and no
    *     shader declares a uniform block with binding = 2.
    */
   public static final int BINDING_BIOME = 2;
   public static final int BLOCK_SIZE_BIOME = 16;
   private final int ubo;
   private final int lightsUbo;
   private final int biomeUbo;
   private final FloatBuffer data = ByteBuffer.allocateDirect(80).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private final FloatBuffer lightData = ByteBuffer.allocateDirect(784).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private final FloatBuffer biomeData = ByteBuffer.allocateDirect(BLOCK_SIZE_BIOME).order(ByteOrder.nativeOrder()).asFloatBuffer();
   /** The per-stratum fog palette written by Renderer.updateBiomeAtmosphere:
    * [0..2] = rgb fog color, [3] = density multiplier. */
   public final float[] biomeFogColorDensity = new float[4];
   public float time;
   public float gloomDensity;
   public final Vector3f sunDir = new Vector3f(0.4F, 0.8F, 0.2F);
   public float worldGravity = 0.08F;
   public final float[] shockwaveOriginTime = new float[4];
   public final float[] combatFeedback = new float[4];
   public int visorLensMode;
   public int activePointLights;

   public ShaderUniformManager() {
      this.ubo = GL45C.glGenBuffers();
      GL45C.glBindBuffer(35345, this.ubo);
      GL45C.glBufferData(35345, this.data.clear().limit(20), 35048);
      GL45C.glBindBufferBase(35345, 0, this.ubo);
      GL45C.glBindBuffer(35345, 0);
      this.lightsUbo = GL45C.glGenBuffers();
      GL45C.glBindBuffer(35345, this.lightsUbo);
      GL45C.glBufferData(35345, 784L, 35048);
      GL45C.glBindBufferBase(35345, 1, this.lightsUbo);
      GL45C.glBindBuffer(35345, 0);
      this.biomeUbo = GL45C.glGenBuffers();
      GL45C.glBindBuffer(35345, this.biomeUbo);
      GL45C.glBufferData(35345, BLOCK_SIZE_BIOME, 35048);
      GL45C.glBindBufferBase(35345, BINDING_BIOME, this.biomeUbo);
      GL45C.glBindBuffer(35345, 0);
   }

   public void update() {
      this.data.clear();
      this.data.put(0, this.time);
      this.data.put(1, this.gloomDensity);
      this.data.put(4, this.sunDir.x);
      this.data.put(5, this.sunDir.y);
      this.data.put(6, this.sunDir.z);
      this.data.put(7, this.worldGravity);
      this.data.put(8, this.shockwaveOriginTime[0]);
      this.data.put(9, this.shockwaveOriginTime[1]);
      this.data.put(10, this.shockwaveOriginTime[2]);
      this.data.put(11, this.shockwaveOriginTime[3]);
      this.data.put(12, this.combatFeedback[0]);
      this.data.put(13, this.combatFeedback[1]);
      this.data.put(14, this.combatFeedback[2]);
      this.data.put(15, this.combatFeedback[3]);
      this.data.put(16, Float.intBitsToFloat(this.visorLensMode));
      this.data.put(17, Float.intBitsToFloat(this.activePointLights));
      GL45C.glBindBuffer(35345, this.ubo);
      GL45C.glBufferSubData(35345, 0L, this.data.position(0).limit(20));
      GL45C.glBindBuffer(35345, 0);
   }

   /** Upload the biome atmosphere block (binding 2) from
    * {@link #biomeFogColorDensity}. Called once per frame after the
    * Renderer resolves the camera's blended stratum palette. */
   public void updateBiome() {
      this.biomeData.clear();
      this.biomeData.put(0, this.biomeFogColorDensity[0]);
      this.biomeData.put(1, this.biomeFogColorDensity[1]);
      this.biomeData.put(2, this.biomeFogColorDensity[2]);
      this.biomeData.put(3, this.biomeFogColorDensity[3]);
      GL45C.glBindBuffer(35345, this.biomeUbo);
      GL45C.glBufferSubData(35345, 0L, this.biomeData.position(0).limit(4));
      GL45C.glBindBuffer(35345, 0);
   }

   /** STAGE-3A gate probe: the GL name of the binding-2 biome block, so the
    * windowed gate can read the LIVE uploaded palette back off the GPU and
    * verify it matches the stratum the camera stands in. */
   public int biomeUboId() {
      return this.biomeUbo;
   }

   public void updateLights(DynamicLights var1) {
      int var2 = 0;

      for (int var3 = 0; var3 < 16; var3++) {
         boolean var4 = var3 < var1.count;
         this.lightData.put(var2++, var4 ? var1.x[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.y[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.z[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.radius[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.r[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.g[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.b[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.intensity[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.dirX[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.dirY[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.dirZ[var3] : 0.0F);
         this.lightData.put(var2++, var4 ? var1.coneCos[var3] : -2.0F);
      }

      this.lightData.put(var2, Float.intBitsToFloat(var1.count));
      GL45C.glBindBuffer(35345, this.lightsUbo);
      GL45C.glBufferSubData(35345, 0L, this.lightData.position(0).limit(var2 + 1));
      GL45C.glBindBuffer(35345, 0);
      this.activePointLights = var1.count;
   }

   public void shutdown() {
      GL45C.glDeleteBuffers(this.ubo);
      GL45C.glDeleteBuffers(this.lightsUbo);
      GL45C.glDeleteBuffers(this.biomeUbo);
   }
}
