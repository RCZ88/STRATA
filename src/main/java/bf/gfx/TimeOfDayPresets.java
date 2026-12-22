package bf.gfx;

import org.joml.Vector3f;

public final class TimeOfDayPresets {
   private static final TimeOfDayPresets.Keyframe[] KEYS = new TimeOfDayPresets.Keyframe[]{
      new TimeOfDayPresets.Keyframe(
         0.0F, new float[]{2.4F, 1.05F, 0.45F}, new float[]{0.35F, 0.45F, 0.72F}, new float[]{0.14F, 0.11F, 0.1F}, new float[]{0.55F, 0.4F, 0.34F}, 0.55F, 2.8F
      ),
      new TimeOfDayPresets.Keyframe(
         0.08F, new float[]{4.1F, 3.0F, 1.8F}, new float[]{0.5F, 0.74F, 1.18F}, new float[]{0.26F, 0.21F, 0.15F}, new float[]{0.5F, 0.62F, 0.8F}, 0.45F, 2.4F
      ),
      new TimeOfDayPresets.Keyframe(
         0.25F,
         new float[]{4.75F, 4.2F, 3.45F},
         new float[]{0.58F, 0.84F, 1.38F},
         new float[]{0.36F, 0.3F, 0.22F},
         new float[]{0.42F, 0.66F, 0.94F},
         0.4F,
         2.2F
      ),
      new TimeOfDayPresets.Keyframe(
         0.42F,
         new float[]{3.95F, 2.75F, 1.65F},
         new float[]{0.5F, 0.68F, 1.05F},
         new float[]{0.25F, 0.2F, 0.16F},
         new float[]{0.56F, 0.56F, 0.68F},
         0.45F,
         2.4F
      ),
      new TimeOfDayPresets.Keyframe(
         0.5F,
         new float[]{2.65F, 0.95F, 0.38F},
         new float[]{0.32F, 0.36F, 0.64F},
         new float[]{0.14F, 0.1F, 0.11F},
         new float[]{0.58F, 0.32F, 0.26F},
         0.55F,
         2.9F
      ),
      new TimeOfDayPresets.Keyframe(
         0.56F,
         new float[]{0.55F, 0.6F, 0.88F},
         new float[]{0.18F, 0.25F, 0.48F},
         new float[]{0.08F, 0.09F, 0.14F},
         new float[]{0.14F, 0.19F, 0.33F},
         0.85F,
         3.4F
      ),
      new TimeOfDayPresets.Keyframe(
         0.75F,
         new float[]{0.36F, 0.45F, 0.72F},
         new float[]{0.11F, 0.16F, 0.3F},
         new float[]{0.055F, 0.065F, 0.1F},
         new float[]{0.05F, 0.075F, 0.15F},
         1.0F,
         3.6F
      ),
      new TimeOfDayPresets.Keyframe(
         0.94F,
         new float[]{0.55F, 0.52F, 0.78F},
         new float[]{0.17F, 0.22F, 0.42F},
         new float[]{0.07F, 0.08F, 0.12F},
         new float[]{0.15F, 0.18F, 0.3F},
         0.85F,
         3.4F
      )
   };

   private TimeOfDayPresets() {
   }

   public static void sample(float var0, TimeOfDayPresets.Sample var1) {
      float var2 = var0 - (float)Math.floor((double)var0);
      int var3 = KEYS.length - 1;
      boolean var4 = false;

      for (int var5 = 0; var5 < KEYS.length; var5++) {
         int var6 = (var5 + 1) % KEYS.length;
         float var7 = KEYS[var5].t;
         float var8 = var6 == 0 ? 1.0F : KEYS[var6].t;
         if (var2 >= var7 && var2 < var8) {
            float var9 = (var2 - var7) / Math.max(var8 - var7, 1.0E-5F);
            var9 = var9 * var9 * (3.0F - 2.0F * var9);
            lerpVec(KEYS[var5].sunRGB, KEYS[var6].sunRGB, var9, var1.sunColor);
            lerpVec(KEYS[var5].skyRGB, KEYS[var6].skyRGB, var9, var1.skyAmbient);
            lerpVec(KEYS[var5].groundRGB, KEYS[var6].groundRGB, var9, var1.groundBounce);
            lerpVec(KEYS[var5].fogRGB, KEYS[var6].fogRGB, var9, var1.fogColor);
            var1.minExposure = KEYS[var5].minExposure + (KEYS[var6].minExposure - KEYS[var5].minExposure) * var9;
            var1.maxExposure = KEYS[var5].maxExposure + (KEYS[var6].maxExposure - KEYS[var5].maxExposure) * var9;
            return;
         }
      }

      TimeOfDayPresets.Keyframe var10 = KEYS[0];
      var1.sunColor.set(var10.sunRGB[0], var10.sunRGB[1], var10.sunRGB[2]);
      var1.skyAmbient.set(var10.skyRGB[0], var10.skyRGB[1], var10.skyRGB[2]);
      var1.groundBounce.set(var10.groundRGB[0], var10.groundRGB[1], var10.groundRGB[2]);
      var1.fogColor.set(var10.fogRGB[0], var10.fogRGB[1], var10.fogRGB[2]);
      var1.minExposure = var10.minExposure;
      var1.maxExposure = var10.maxExposure;
   }

   public static int keyframeCount() {
      return KEYS.length;
   }

   private static void lerpVec(float[] var0, float[] var1, float var2, Vector3f var3) {
      var3.set(var0[0] + (var1[0] - var0[0]) * var2, var0[1] + (var1[1] - var0[1]) * var2, var0[2] + (var1[2] - var0[2]) * var2);
   }

   public static final class Keyframe {
      public final float t;
      public final float[] sunRGB;
      public final float[] skyRGB;
      public final float[] groundRGB;
      public final float[] fogRGB;
      public final float minExposure;
      public final float maxExposure;

      Keyframe(float var1, float[] var2, float[] var3, float[] var4, float[] var5, float var6, float var7) {
         this.t = var1;
         this.sunRGB = var2;
         this.skyRGB = var3;
         this.groundRGB = var4;
         this.fogRGB = var5;
         this.minExposure = var6;
         this.maxExposure = var7;
      }
   }

   public static final class Sample {
      public final Vector3f sunColor = new Vector3f();
      public final Vector3f skyAmbient = new Vector3f();
      public final Vector3f groundBounce = new Vector3f();
      public final Vector3f fogColor = new Vector3f();
      public float minExposure;
      public float maxExposure;
   }
}
