package bf.util;

public final class Bearing {
   public static float relative(double var0, double var2, double var4) {
      double var6 = Math.sin(var0);
      double var8 = -Math.cos(var0);
      double var10 = Math.cos(var0);
      double var12 = Math.sin(var0);
      double var14 = Math.sqrt(var2 * var2 + var4 * var4);
      if (var14 < 1.0E-9) {
         return 0.0F;
      } else {
         var2 /= var14;
         var4 /= var14;
         double var16 = var2 * var6 + var4 * var8;
         double var18 = var2 * var10 + var4 * var12;
         return (float)Math.toDegrees(Math.atan2(var18, var16));
      }
   }

   public static float heading(double var0) {
      double var2 = Math.toDegrees(var0);
      double var4 = var2 - Math.floor(var2 / 360.0) * 360.0;
      return (float)(var4 < 0.0 ? var4 + 360.0 : var4);
   }

   public static float worldBearing(double var0, double var2) {
      return (float)Math.toDegrees(Math.atan2(var0, -var2));
   }

   public static String cardinal(float var0) {
      String[] var1 = new String[]{"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
      int var2 = Math.floorMod(Math.round(var0 / 45.0F), 8);
      return var1[var2];
   }

   private Bearing() {
   }
}
