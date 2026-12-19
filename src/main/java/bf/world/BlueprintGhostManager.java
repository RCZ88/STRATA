package bf.world;

import bf.game.Blocks;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.Consumer;

public final class BlueprintGhostManager {
   private final World world;
   public Consumer<String> toastSink;

   public BlueprintGhostManager(World var1) {
      this.world = var1;
   }

   public void notePlayerPlaced(int var1, int var2, int var3) {
      Chunk var4 = this.world.chunkAt(var1, var3);
      if (var4 != null && var2 >= 0 && var2 < 256) {
         var4.setPlayerPlaced(var1 & 15, var2, var3 & 15, true);
      }
   }

   public void notePlayerRemoved(int var1, int var2, int var3) {
      Chunk var4 = this.world.chunkAt(var1, var3);
      if (var4 != null) {
         var4.setPlayerPlaced(var1 & 15, var2, var3 & 15, false);
         var4.takeGhost(var1 & 15, var2, var3 & 15);
      }
   }

   public boolean onBlockDestroyed(int var1, int var2, int var3, int var4, BlueprintGhostManager.Cause var5) {
      if (var4 > 0 && var5 != BlueprintGhostManager.Cause.MINING && var5 != BlueprintGhostManager.Cause.FLUID) {
         Chunk var6 = this.world.chunkAt(var1, var3);
         if (var6 != null && var2 >= 0 && var2 < 256) {
            if (!var6.isPlayerPlaced(var1 & 15, var2, var3 & 15)) {
               return false;
            } else {
               boolean var7 = var6.addGhost(var1 & 15, var2, var3 & 15, var4);
               var6.setPlayerPlaced(var1 & 15, var2, var3 & 15, false);
               if (var7 && this.toastSink != null) {
                  this.toastSink.accept("RECONSTRUCTION GHOST RECORDED - SNAP BACK WITH " + Blocks.name(var4).toUpperCase());
               }

               return var7;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public boolean trySnap(int var1, int var2, int var3, int var4) {
      Chunk var5 = this.world.chunkAt(var1, var3);
      if (var5 != null && var2 >= 0 && var2 < 256) {
         int var6 = var5.ghostAt(var1 & 15, var2, var3 & 15);
         if (var6 <= 0) {
            return false;
         } else if (var4 != var6) {
            return false;
         } else {
            int var7 = this.world.getBlock(var1, var2, var3);
            if (var7 != 0 && !Blocks.replaceable(var7)) {
               return false;
            } else {
               this.world.setBlock(var1, var2, var3, var6, true);
               var5.setPlayerPlaced(var1 & 15, var2, var3 & 15, true);
               var5.takeGhost(var1 & 15, var2, var3 & 15);
               if (this.toastSink != null) {
                  this.toastSink.accept("BLUEPRINT RECONSTRUCTED - " + Blocks.name(var6));
               }

               return true;
            }
         }
      } else {
         return false;
      }
   }

   public List<int[]> ghostsNear(int var1, int var2, int var3) {
      ArrayList var4 = new ArrayList();
      this.ghostsNearInto(var1, var2, var3, var4);
      return var4;
   }

   /** STRATA 1.0 perf: fill-into overload - reuses the provided list AND its
    * int[4] cells (world coords written into the same arrays), so the
    * per-frame ghost pass allocates nothing at steady state. Trims the list
    * down to the live ghost count; capacity is retained. */
   public void ghostsNearInto(int var1, int var2, int var3, List<int[]> var4) {
      int var5 = 0;
      int var6 = var4.size();

      for (int var7 = -var3; var7 <= var3; var7++) {
         for (int var8 = -var3; var8 <= var3; var8++) {
            Chunk var9 = this.world.chunk(var1 + var7, var2 + var8);
            if (var9 != null) {
               for (int[] var10 : var9.ghosts) {
                  int[] var11;
                  if (var5 < var6) {
                     var11 = var4.get(var5);
                     if (var11.length < 4) {
                        var11 = new int[4];
                        var4.set(var5, var11);
                     }
                  } else {
                     var11 = new int[4];
                     var4.add(var11);
                     var6++;
                  }

                  var11[0] = var9.cx * 16 + var10[0];
                  var11[1] = var10[1];
                  var11[2] = var9.cz * 16 + var10[2];
                  var11[3] = var10[3];
                  var5++;
               }
            }
         }
      }

      for (int var12 = var4.size() - 1; var12 >= var5; var12--) {
         var4.remove(var12);
      }
   }

   public int totalGhosts() {
      int var1 = 0;

      for (Chunk var3 : this.world.map.values()) {
         var1 += var3.ghosts.size();
      }

      return var1;
   }

   public void restoreChunk(Chunk var1, BitSet var2, List<int[]> var3) {
      if (var2 != null) {
         var1.playerPlaced.or(var2);
      }

      if (var3 != null) {
         var1.ghosts.addAll(var3);
      }
   }

   public static enum Cause {
      COLLAPSE,
      COMBAT,
      EXPLOSION,
      MINING,
      FLUID;
   }
}
