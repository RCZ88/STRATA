package bf.world;

public final class HydroField {
   private static final float[][] WAVES = new float[][]{{0.83F, 0.55F, 0.1F, 14.0F}, {-0.44F, 0.9F, 0.05F, 6.0F}};
   private static final float MS_TO_BT = 0.05F;
   private static final float G = 9.81F;

   private HydroField() {
   }

   public static HydroField.Sample sample(World var0, double var1, double var3, double var5, double var7) {
      HydroField.Sample var9 = new HydroField.Sample();
      int var10 = (int)Math.floor(var1);
      int var11 = (int)Math.floor(var3);
      int var12 = (int)Math.floor(var5);
      float[] var13 = var0.fluid.flowVector(var10, var11, var12);
      if (var13[3] > 0.01F) {
         var9.vx = var9.vx + var13[0] * var13[3] * 0.12F;
         var9.vz = var9.vz + var13[2] * var13[3] * 0.12F;
         var9.turbulence = var9.turbulence + var13[3] * 0.8F;
      }

      double var14 = var7 * 1200.0;

      for (float[] var19 : WAVES) {
         float var20 = var19[0];
         float var21 = var19[1];
         float var22 = var19[2];
         float var23 = var19[3];
         float var24 = (float)((Math.PI * 2) / (double)var23);
         float var25 = (float)Math.sqrt((double)(9.81F * var24));
         float var26 = var24 * (var20 * (float)var1 + var21 * (float)var5) - var25 * (float)var14;
         var9.surfaceY = var9.surfaceY + var22 * (float)Math.cos((double)var26) * 1.0F;
         float var27 = (float)(var3 - (double)var9.surfaceY);
         float var28 = var27 < 0.0F ? (float)Math.exp((double)(var24 * var27)) : 0.0F;
         float var29 = var22 * var25 * var28 * 0.05F;
         var9.vx = var9.vx + var20 * var29 * (float)Math.cos((double)var26);
         var9.vz = var9.vz + var21 * var29 * (float)Math.cos((double)var26);
         var9.vy = var9.vy + var29 * (float)Math.sin((double)var26) * 0.6F;
         float var30 = var22 * var22 * var24 * var25 * (float)Math.exp((double)(2.0F * var24 * Math.min(0.0F, var27))) * 0.05F;
         var9.vx += var20 * var30;
         var9.vz += var21 * var30;
         var9.turbulence += var22 * var24 * var22 * var25 * var28;
      }

      float var31 = var9.vx * var9.vx + var9.vz * var9.vz;
      if (var31 < 1.21E-4F) {
         float var32 = 0.35F * (float)Math.sin(var1 * 0.07 + var14 * 0.15) + 0.35F * (float)Math.cos(var5 * 0.07 - var14 * 0.11);
         // ROUND 10 (v6.0 hydro spec s2, state 2): AMBIENT CIRCULATION FLOOR.
         // A still FULL cell (CA level 8: oceans, wide lakes, generated
         // sources - no outflow, no swell shear reaching this depth) keeps a
         // 0.20 m/s basin drift so big water never reads as a dead mirror:
         // floating items idle-drift, boats creep, foam lanes stay alive
         // ("flowing like real water"). Shallow/thin cells (level < 8) get
         // the old gentle 0.02 floor - a puddle must not push the player.
         int var34 = var0.getFlowAt(var10, var11, var12);
         // flow 0 = unset (the CA reads unset as full source), 8 = full body;
         // 1..7 = shallow flowing cells.
         float var33 = (var34 <= 0 || var34 >= 8) ? 0.20F : 0.02F;
         var9.vx = var9.vx + var33 * (float)Math.cos((double)var32);
         var9.vz = var9.vz + var33 * (float)Math.sin((double)var32);
      }

      var9.submerged = var0.fluid.isLiquid(var10, var11, var12);
      return var9;
   }

   public static float[] dragImpulse(HydroField.Sample var0, double var1, double var3, double var5, float var7) {
      double var8 = var1 - (double)var0.vx;
      double var10 = var3 - (double)var0.vz;
      double var12 = Math.sqrt(var8 * var8 + var10 * var10);
      if (!(var12 < 1.0E-4) && !(var5 <= 0.0)) {
         double var14 = Math.min(0.35, (double)var7 * var12) * var5;
         return new float[]{(float)(-var8 * var14), (float)(-var10 * var14)};
      } else {
         return new float[]{0.0F, 0.0F};
      }
   }

   public static final class Sample {
      public float vx;
      public float vy;
      public float vz;
      public float turbulence;
      public float surfaceY;
      public boolean submerged;
   }
}
