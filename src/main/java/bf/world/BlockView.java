package bf.world;

import bf.game.Blocks;

public interface BlockView {
   int getBlock(int var1, int var2, int var3);

   int getSky(int var1, int var2, int var3);

   int getBlk(int var1, int var2, int var3);

   int getFlowAt(int var1, int var2, int var3);

   default int shapeAt(int var1, int var2, int var3) {
      return 0;
   }

   default float stressAt(int var1, int var2, int var3) {
      return 0.0F;
   }

   default float powerAt(int var1, int var2, int var3) {
      return 0.0F;
   }

   default boolean isSolidAt(int var1, int var2, int var3) {
      if (var2 < 0) {
         return true;
      } else if (var2 >= 256) {
         return false;
      } else {
         int var4 = this.getBlock(var1, var2, var3);
         return var4 < 0 ? true : var4 > 0 && Blocks.solid(var4);
      }
   }

   default int fracStepsAt(int var1, int var2, int var3) {
      return 8;
   }

   default float surfaceTopAt(int var1, int var2, int var3) {
      return (float)var2 + (float)this.fracStepsAt(var1, var2, var3) / 8.0F;
   }

   static boolean loadedSolid(BlockView var0, int var1, int var2, int var3) {
      int var4 = var0.getBlock(var1, var2, var3);
      return var4 > 0 && Blocks.solid(var4);
   }
}
