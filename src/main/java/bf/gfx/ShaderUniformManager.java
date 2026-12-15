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
   private final int ubo;
   private final int lightsUbo;
   private final FloatBuffer data = ByteBuffer.allocateDirect(80).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private final FloatBuffer lightData = ByteBuffer.allocateDirect(784).order(ByteOrder.nativeOrder()).asFloatBuffer();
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
   }
}
