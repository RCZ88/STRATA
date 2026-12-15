package bf.world;

public final class ShapeStitcher {
   private static final int[][] QUARTER_DIR = new int[][]{{0, 1}, {1, 0}, {0, -1}, {-1, 0}};
   private static final int[] PLUS_X = new int[]{1, 0};
   private static final int[] PLUS_Z = new int[]{0, 1};

   private ShapeStitcher() {
   }

   public static int resolveCornerWord(BlockView var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      int var7 = var4 | var5 << 6;
      if (var4 != 3 && var4 != 4) {
         return var7;
      } else {
         int var8 = var5 & 3;
         int[] var9 = QUARTER_DIR[var8];
         int[][] var10 = new int[][]{{var9[1], -var9[0]}, {-var9[1], var9[0]}};

         for (int[] var14 : var10) {
            int var15 = var1 + var14[0];
            int var16 = var3 + var14[1];
            int var17 = var0.shapeAt(var15, var2, var16);
            int var18 = var17 & 63;
            if ((var18 == 3 || var18 == 4 || var18 == 5) && var0.fracStepsAt(var15, var2, var16) == var6) {
               int var19 = var17 >> 6 & 3;
               int[] var20 = QUARTER_DIR[var19];
               boolean var21 = var20[0] == -var14[0] && var20[1] == -var14[1];
               int[] var22 = var9;
               int[] var23 = var14;
               if (!var21) {
                  var22 = var9;
                  var23 = new int[]{-var14[0], -var14[1]};
               }

               int var24 = cornerQuarter(var22, var23);
               return 5 | var24 << 6;
            }
         }

         return var7;
      }
   }

   private static int cornerQuarter(int[] var0, int[] var1) {
      for (int var2 = 0; var2 < 4; var2++) {
         int[] var3 = rotate(PLUS_X, var2);
         int[] var4 = rotate(PLUS_Z, var2);
         if (var3[0] == var0[0] && var3[1] == var0[1] && var4[0] == var1[0] && var4[1] == var1[1]) {
            return var2;
         }
      }

      for (int var5 = 0; var5 < 4; var5++) {
         int[] var6 = rotate(PLUS_X, var5);
         int[] var7 = rotate(PLUS_Z, var5);
         if (var6[0] == var1[0] && var6[1] == var1[1] && var7[0] == var0[0] && var7[1] == var0[1]) {
            return var5;
         }
      }

      return 0;
   }

   private static int[] rotate(int[] var0, int var1) {
      int var2 = var0[0];
      int var3 = var0[1];

      for (int var4 = 0; var4 < var1; var4++) {
         int var5 = var2;
         var2 = var3;
         var3 = -var5;
      }

      return new int[]{var2, var3};
   }
}
