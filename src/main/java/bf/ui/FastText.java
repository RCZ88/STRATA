package bf.ui;

/**
 * v5.7 (spec 6.2): UE5 "Slate Retainer" pattern half - FastText formats ints
 * and floats into ONE reusable StringBuilder (never String.format, never
 * concatenation on the hot path) so live gauges never jitter and never
 * allocate.
 *
 * All output flows through the shared builder; callers read it (toString only
 * when the glyph atlas upload actually changed - gated by FieldNotify bits).
 */
public final class FastText {
   private static final StringBuilder SB = new StringBuilder(64);
   private static final char[] DIGITS = new char[]{'0', '1', '2', '3', '4', '5', '6', '7', '8', '9'};
   private static final float[] POW10 = new float[]{1.0F, 10.0F, 100.0F, 1000.0F, 10000.0F};

   private FastText() {
   }

   /** the shared builder - read it immediately; it is reused next call. */
   public static StringBuilder sb() {
      SB.setLength(0);
      return SB;
   }

   public static StringBuilder int_(int var0) {
      SB.setLength(0);
      return appendInt(SB, var0);
   }

   public static StringBuilder float1(float var0) {
      SB.setLength(0);
      return appendFloat(SB, var0, 1);
   }

   public static StringBuilder float2(float var0) {
      SB.setLength(0);
      return appendFloat(SB, var0, 2);
   }

   /** "+%.1f kW DEBT" style badges without String.format. */
   public static StringBuilder signedFloat1(float var0) {
      SB.setLength(0);
      if (var0 >= 0.0F) {
         SB.append('+');
      }

      return appendFloat(SB, var0, 1);
   }

   /** "%.1f / %.1f" bar readouts. */
   public static StringBuilder over(float var0, float var1) {
      SB.setLength(0);
      appendFloat(SB, var0, 1).append(" / ");
      return appendFloat(SB, var1, 1);
   }

   /** "123/300" style int bars. */
   public static StringBuilder intOverInt(int var0, int var1) {
      SB.setLength(0);
      appendInt(SB, var0).append('/');
      return appendInt(SB, var1);
   }

   /** percent with the given decimals: 87.5% */
   public static StringBuilder pct(float var0, int var1) {
      SB.setLength(0);
      return appendFloat(SB, var0, var1).append('%');
   }

   public static StringBuilder appendInt(StringBuilder var0, int var1) {
      if (var1 < 0) {
         var0.append('-');
      }

      int var2 = Math.abs(var1);
      if (var2 == 0) {
         var0.append('0');
         return var0;
      } else {
         int var3 = 10;

         int var4;
         for (var4 = 1; var2 / var3 > 0; var4++) {
            var3 *= 10;
         }

         var3 /= 10;

         while (var3 > 0) {
            var0.append(DIGITS[var2 / var3 % 10]);
            var3 /= 10;
         }

         return var0;
      }
   }

   /** fixed-decimal float append; correct within 1 ulp for HUD ranges. */
   public static StringBuilder appendFloat(StringBuilder var0, float var1, int var2) {
      if (var1 < 0.0F) {
         var0.append('-');
      }

      float var3 = Math.abs(var1);
      float var4 = POW10[var2];
      long var5 = (long)(var3 * var4 + 0.5F);
      long var7 = var5 / (long)var4 * (long)var4;
      appendInt(var0, (int)(var5 / (long)var4));
      if (var2 > 0) {
         var0.append('.');
         long var9 = var5 - var7;

         for (int var11 = var2 - 1; var11 >= 0; var11--) {
            var0.append(DIGITS[(int)(var9 / (long)POW10[var11] % 10L)]);
         }
      }

      return var0;
   }
}
