package bf.gfx;

public final class DynamicLights {
   public static final int MAX_LIGHTS = 16;
   public static final int MAX_CANDIDATES = 64;
   public final float[] x = new float[16];
   public final float[] y = new float[16];
   public final float[] z = new float[16];
   public final float[] r = new float[16];
   public final float[] g = new float[16];
   public final float[] b = new float[16];
   public final float[] intensity = new float[16];
   public final float[] radius = new float[16];
   public final float[] dirX = new float[16];
   public final float[] dirY = new float[16];
   public final float[] dirZ = new float[16];
   public final float[] coneCos = new float[16];
   public int count;
   private final float[] cX = new float[64];
   private final float[] cY = new float[64];
   private final float[] cZ = new float[64];
   private final float[] cR = new float[64];
   private final float[] cG = new float[64];
   private final float[] cB = new float[64];
   private final float[] cI = new float[64];
   private final float[] cRad = new float[64];
   private final float[] cDx = new float[64];
   private final float[] cDy = new float[64];
   private final float[] cDz = new float[64];
   private final float[] cCone = new float[64];
   private final float[] cDistSq = new float[64];
   /** STRATA 1.0 perf: preallocated candidate index scratch - commitBudget's
    * selection runs allocation-free (was: boxed Integer[] + capturing lambda
    * per frame). */
   private final int[] cOrder = new int[64];
   private int candidates;
   private boolean lanternStaged;
   private float lX;
   private float lY;
   private float lZ;
   private float lR;
   private float lG;
   private float lB;
   private float lI;
   private float lRad;
   private float eyeX;
   private float eyeY;
   private float eyeZ;
   public static final float[] THERMAL = new float[]{1.0F, 0.36F, 0.08F};
   public static final float[] VOLTAGE = new float[]{1.0F, 0.62F, 0.15F};
   public static final float[] OPTIC = new float[]{0.25F, 0.85F, 1.0F};
   public static final float RADIUS_FLOODLIGHT = 26.0F;
   public static final float RADIUS_BRAZIER = 9.0F;
   public static final float RADIUS_MACHINE = 5.0F;

   public void beginFrame(float var1, float var2, float var3) {
      this.candidates = 0;
      this.lanternStaged = false;
      this.count = 0;
      this.eyeX = var1;
      this.eyeY = var2;
      this.eyeZ = var3;
   }

   public void clear() {
      this.count = 0;
      this.candidates = 0;
      this.lanternStaged = false;
   }

   public void addLantern(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8) {
      this.lX = var1;
      this.lY = var2;
      this.lZ = var3;
      this.lR = var4;
      this.lG = var5;
      this.lB = var6;
      this.lI = var7;
      this.lRad = var8;
      this.lanternStaged = true;
   }

   public boolean add(
      float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, float var10, float var11, float var12
   ) {
      if (this.candidates >= 64) {
         return false;
      } else {
         int var13 = this.candidates++;
         this.cX[var13] = var1;
         this.cY[var13] = var2;
         this.cZ[var13] = var3;
         this.cR[var13] = var4;
         this.cG[var13] = var5;
         this.cB[var13] = var6;
         this.cI[var13] = var7;
         this.cRad[var13] = var8;
         this.cDx[var13] = var9;
         this.cDy[var13] = var10;
         this.cDz[var13] = var11;
         this.cCone[var13] = var12;
         float var14 = var1 - this.eyeX;
         float var15 = var2 - this.eyeY;
         float var16 = var3 - this.eyeZ;
         this.cDistSq[var13] = var14 * var14 + var15 * var15 + var16 * var16;
         return true;
      }
   }

   public void commitBudget() {
      this.count = 0;
      if (this.lanternStaged) {
         this.x[0] = this.lX;
         this.y[0] = this.lY;
         this.z[0] = this.lZ;
         this.r[0] = this.lR;
         this.g[0] = this.lG;
         this.b[0] = this.lB;
         this.intensity[0] = this.lI;
         this.radius[0] = this.lRad;
         this.dirX[0] = 0.0F;
         this.dirY[0] = 0.0F;
         this.dirZ[0] = 0.0F;
         this.coneCos[0] = -1.0F;
         this.count = 1;
      }

      if (this.candidates != 0) {
         // STRATA 1.0 perf: primitive insertion sort over the index scratch -
         // same order as the old boxed comparator (distSq ascending, ties by
         // candidate index ascending, a total order), zero per-frame garbage.
         int n = this.candidates;
         int[] var1 = this.cOrder;

         for (int var2 = 0; var2 < n; var2++) {
            var1[var2] = var2;
         }

         for (int var5 = 1; var5 < n; var5++) {
            int var6 = var1[var5];
            float var7 = this.cDistSq[var6];
            int var8 = var5 - 1;

            while (var8 >= 0) {
               int var9 = var1[var8];
               float var10 = this.cDistSq[var9];
               if (var10 < var7 || var10 == var7 && var9 < var6) {
                  break;
               }

               var1[var8 + 1] = var9;
               var8--;
            }

            var1[var8 + 1] = var6;
         }

         for (int var5 = 0; var5 < n && this.count < 16; var5++) {
            int var3 = var1[var5];
            int var4 = this.count++;
            this.x[var4] = this.cX[var3];
            this.y[var4] = this.cY[var3];
            this.z[var4] = this.cZ[var3];
            this.r[var4] = this.cR[var3];
            this.g[var4] = this.cG[var3];
            this.b[var4] = this.cB[var3];
            this.intensity[var4] = this.cI[var3];
            this.radius[var4] = this.cRad[var3];
            this.dirX[var4] = this.cDx[var3];
            this.dirY[var4] = this.cDy[var3];
            this.dirZ[var4] = this.cDz[var3];
            this.coneCos[var4] = this.cCone[var3];
         }
      }
   }

   public int stagedCandidates() {
      return this.candidates;
   }

   public static float falloff(float var0, float var1) {
      if (!(var1 <= 1.0E-4F) && !(var0 >= var1)) {
         float var2 = var0 / var1;
         float var3 = 1.0F - var2 * var2;
         return var3 * var3;
      } else {
         return 0.0F;
      }
   }

   public float illuminationAt(float var1, float var2, float var3) {
      float var4 = 0.0F;

      for (int var5 = 0; var5 < this.count; var5++) {
         float var6 = var1 - this.x[var5];
         float var7 = var2 - this.y[var5];
         float var8 = var3 - this.z[var5];
         float var9 = (float)Math.sqrt((double)(var6 * var6 + var7 * var7 + var8 * var8));
         float var10 = falloff(var9, this.radius[var5]);
         if (!(var10 <= 0.0F)) {
            if (this.coneCos[var5] > -1.0F) {
               float var11 = 1.0F / Math.max(var9, 1.0E-4F);
               float var12 = (var6 * this.dirX[var5] + var7 * this.dirY[var5] + var8 * this.dirZ[var5]) * var11;
               if (var12 < this.coneCos[var5]) {
                  continue;
               }

               var10 *= (var12 - this.coneCos[var5]) / Math.max(0.001F, 1.0F - this.coneCos[var5]) * 0.6F + 0.4F;
            }

            var4 += this.intensity[var5] * var10;
         }
      }

      return var4;
   }

   public boolean inAnyCone(float var1, float var2, float var3) {
      for (int var4 = 0; var4 < this.count; var4++) {
         if (!(this.coneCos[var4] <= -1.0F)) {
            float var5 = var1 - this.x[var4];
            float var6 = var2 - this.y[var4];
            float var7 = var3 - this.z[var4];
            float var8 = (float)Math.sqrt((double)(var5 * var5 + var6 * var6 + var7 * var7));
            if (!(falloff(var8, this.radius[var4]) <= 0.0F)) {
               float var9 = 1.0F / Math.max(var8, 1.0E-4F);
               float var10 = (var5 * this.dirX[var4] + var6 * this.dirY[var4] + var7 * this.dirZ[var4]) * var9;
               if (var10 >= this.coneCos[var4]) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public float[] strongestLightAt(float var1, float var2, float var3) {
      float[] var4arr = new float[3];
      this.strongestLightAtInto(var1, var2, var3, var4arr);
      return var4arr;
   }

   /** STRATA 1.0 perf: allocation-free variant of strongestLightAt - writes
    * {x, z, intensity} of the strongest light into out[0..2]. */
   public void strongestLightAtInto(float var1, float var2, float var3, float[] var4) {
      float var5i = 0.0F;
      float var5 = 0.0F;
      float var6 = 0.0F;

      for (int var7 = 0; var7 < this.count; var7++) {
         float var8 = var1 - this.x[var7];
         float var9 = var2 - this.y[var7];
         float var10 = var3 - this.z[var7];
         float var11 = (float)Math.sqrt((double)(var8 * var8 + var9 * var9 + var10 * var10));
         float var12 = falloff(var11, this.radius[var7]);
         if (!(var12 <= 0.0F)) {
            if (this.coneCos[var7] > -1.0F) {
               float var13 = 1.0F / Math.max(var11, 1.0E-4F);
               float var14 = (var8 * this.dirX[var7] + var9 * this.dirY[var7] + var10 * this.dirZ[var7]) * var13;
               if (var14 < this.coneCos[var7]) {
                  continue;
               }

               var12 *= (var14 - this.coneCos[var7]) / Math.max(0.001F, 1.0F - this.coneCos[var7]) * 0.6F + 0.4F;
            }

            float var15 = this.intensity[var7] * var12;
            if (var15 > var5i) {
               var5i = var15;
               var5 = this.x[var7];
               var6 = this.z[var7];
            }
         }
      }

      var4[0] = var5;
      var4[1] = var6;
      var4[2] = var5i;
   }
}
