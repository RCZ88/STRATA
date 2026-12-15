package bf.util;

public final class Noise {
   private final long seed;
   private static final double G3 = 2.5;

   public Noise(long var1) {
      this.seed = var1;
   }

   private static long mix(long var0) {
      var0 ^= var0 >>> 33;
      var0 *= -49064778989728563L;
      var0 ^= var0 >>> 33;
      var0 *= -4265267296055464877L;
      return var0 ^ var0 >>> 33;
   }

   private static long hcomb(long var0, long var2, long var4, long var6, int var8) {
      return mix(var0 ^ var2 * -7046029254386353131L ^ var4 * -4417276706812531889L ^ var6 * 1609587929392839161L ^ (long)var8 * 2870177450012600261L);
   }

   private long h2(int var1, int var2, int var3) {
      return hcomb(this.seed, (long)var1, (long)var2, 0L, var3);
   }

   private long h3(int var1, int var2, int var3, int var4) {
      return hcomb(this.seed, (long)var1, (long)var2, (long)var3, var4);
   }

   private static double f01(long var0) {
      return (double)(var0 >>> 40 & 16777215L) / 1.6777215E7;
   }

   private static double s(double var0) {
      return var0 * var0 * var0 * (var0 * (var0 * 6.0 - 15.0) + 10.0);
   }

   private static double lerp(double var0, double var2, double var4) {
      return var0 + (var2 - var0) * var4;
   }

   public double value2(double var1, double var3, int var5) {
      int var6 = (int)Math.floor(var1);
      int var7 = (int)Math.floor(var3);
      double var8 = s(var1 - (double)var6);
      double var10 = s(var3 - (double)var7);
      double var12 = f01(this.h2(var6, var7, var5)) * 2.0 - 1.0;
      double var14 = f01(this.h2(var6 + 1, var7, var5)) * 2.0 - 1.0;
      double var16 = f01(this.h2(var6, var7 + 1, var5)) * 2.0 - 1.0;
      double var18 = f01(this.h2(var6 + 1, var7 + 1, var5)) * 2.0 - 1.0;
      return lerp(lerp(var12, var14, var8), lerp(var16, var18, var8), var10);
   }

   public double value3(double var1, double var3, double var5, int var7) {
      int var8 = (int)Math.floor(var1);
      int var9 = (int)Math.floor(var3);
      int var10 = (int)Math.floor(var5);
      double var11 = s(var1 - (double)var8);
      double var13 = s(var3 - (double)var9);
      double var15 = s(var5 - (double)var10);
      double var17 = f01(this.h3(var8, var9, var10, var7)) * 2.0 - 1.0;
      double var19 = f01(this.h3(var8 + 1, var9, var10, var7)) * 2.0 - 1.0;
      double var21 = f01(this.h3(var8, var9 + 1, var10, var7)) * 2.0 - 1.0;
      double var23 = f01(this.h3(var8 + 1, var9 + 1, var10, var7)) * 2.0 - 1.0;
      double var25 = f01(this.h3(var8, var9, var10 + 1, var7)) * 2.0 - 1.0;
      double var27 = f01(this.h3(var8 + 1, var9, var10 + 1, var7)) * 2.0 - 1.0;
      double var29 = f01(this.h3(var8, var9 + 1, var10 + 1, var7)) * 2.0 - 1.0;
      double var31 = f01(this.h3(var8 + 1, var9 + 1, var10 + 1, var7)) * 2.0 - 1.0;
      return lerp(lerp(lerp(var17, var19, var11), lerp(var21, var23, var11), var13), lerp(lerp(var25, var27, var11), lerp(var29, var31, var11), var13), var15);
   }

   private static double g2(long var0, double var2, double var4) {
      int var6 = (int)(var0 >>> 8 & 15L);
      double var7 = (var6 & 1) == 0 ? var2 : var4;
      double var9 = (var6 & 2) == 0 ? var4 : var2;
      return (var7 + ((var6 & 4) != 0 ? -var9 : var9)) * 0.70710678;
   }

   private static double g3(long var0, double var2, double var4, double var6) {
      int var8 = (int)(var0 >>> 8 & 31L) % 12;

      return switch (var8) {
         case 0 -> var2 + var4;
         case 1 -> -var2 + var4;
         case 2 -> var2 - var4;
         case 3 -> -var2 - var4;
         case 4 -> var2 + var6;
         case 5 -> -var2 + var6;
         case 6 -> var2 - var6;
         case 7 -> -var2 - var6;
         case 8 -> var4 + var6;
         case 9 -> -var4 + var6;
         case 10 -> var4 - var6;
         default -> -var4 - var6;
      } * 2.5;
   }

   public double grad2(double var1, double var3, int var5) {
      int var6 = (int)Math.floor(var1);
      int var7 = (int)Math.floor(var3);
      double var8 = var1 - (double)var6;
      double var10 = var3 - (double)var7;
      double var12 = s(var8);
      double var14 = s(var10);
      double var16 = g2(this.h2(var6, var7, var5), var8, var10);
      double var18 = g2(this.h2(var6 + 1, var7, var5), var8 - 1.0, var10);
      double var20 = g2(this.h2(var6, var7 + 1, var5), var8, var10 - 1.0);
      double var22 = g2(this.h2(var6 + 1, var7 + 1, var5), var8 - 1.0, var10 - 1.0);
      return lerp(lerp(var16, var18, var12), lerp(var20, var22, var12), var14) * 1.6;
   }

   public double grad3(double var1, double var3, double var5, int var7) {
      int var8 = (int)Math.floor(var1);
      int var9 = (int)Math.floor(var3);
      int var10 = (int)Math.floor(var5);
      double var11 = var1 - (double)var8;
      double var13 = var3 - (double)var9;
      double var15 = var5 - (double)var10;
      double var17 = s(var11);
      double var19 = s(var13);
      double var21 = s(var15);
      double var23 = g3(this.h3(var8, var9, var10, var7), var11, var13, var15);
      double var25 = g3(this.h3(var8 + 1, var9, var10, var7), var11 - 1.0, var13, var15);
      double var27 = g3(this.h3(var8, var9 + 1, var10, var7), var11, var13 - 1.0, var15);
      double var29 = g3(this.h3(var8 + 1, var9 + 1, var10, var7), var11 - 1.0, var13 - 1.0, var15);
      double var31 = g3(this.h3(var8, var9, var10 + 1, var7), var11, var13, var15 - 1.0);
      double var33 = g3(this.h3(var8 + 1, var9, var10 + 1, var7), var11 - 1.0, var13, var15 - 1.0);
      double var35 = g3(this.h3(var8, var9 + 1, var10 + 1, var7), var11, var13 - 1.0, var15 - 1.0);
      double var37 = g3(this.h3(var8 + 1, var9 + 1, var10 + 1, var7), var11 - 1.0, var13 - 1.0, var15 - 1.0);
      return lerp(lerp(lerp(var23, var25, var17), lerp(var27, var29, var17), var19), lerp(lerp(var31, var33, var17), lerp(var35, var37, var17), var19), var21)
         * 0.9;
   }

   public double fbm2(double var1, double var3, int var5, int var6) {
      return this.fbm2(var1, var3, var5, var6, 2.0, 0.5);
   }

   public double fbm2(double var1, double var3, int var5, int var6, double var7, double var9) {
      double var11 = 1.0;
      double var13 = 1.0;
      double var15 = 0.0;
      double var17 = 0.0;

      for (int var19 = 0; var19 < var6; var19++) {
         var15 += this.grad2(var1 * var13, var3 * var13, var5 + var19 * 17) * var11;
         var17 += var11;
         var11 *= var9;
         var13 *= var7;
      }

      return var15 / var17;
   }

   public double fbm3(double var1, double var3, double var5, int var7, int var8) {
      double var9 = 1.0;
      double var11 = 1.0;
      double var13 = 0.0;
      double var15 = 0.0;

      for (int var17 = 0; var17 < var8; var17++) {
         var13 += this.grad3(var1 * var11, var3 * var11, var5 * var11, var7 + var17 * 17) * var9;
         var15 += var9;
         var9 *= 0.5;
         var11 *= 2.0;
      }

      return var13 / var15;
   }

   public double ridged2(double var1, double var3, int var5, int var6) {
      double var7 = 1.0;
      double var9 = 1.0;
      double var11 = 0.0;
      double var13 = 0.0;

      for (int var15 = 0; var15 < var6; var15++) {
         double var16 = 1.0 - Math.abs(this.grad2(var1 * var9, var3 * var9, var5 + var15 * 17));
         var11 += var16 * var16 * var7;
         var13 += var7;
         var7 *= 0.5;
         var9 *= 2.0;
      }

      return var11 / var13;
   }

   public double value1(double var1, int var3) {
      int var4 = (int)Math.floor(var1);
      double var5 = s(var1 - (double)var4);
      double var7 = f01(this.h2(var4, 0, var3)) * 2.0 - 1.0;
      double var9 = f01(this.h2(var4 + 1, 0, var3)) * 2.0 - 1.0;
      return lerp(var7, var9, var5);
   }
}
