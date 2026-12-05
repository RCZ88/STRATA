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

   public boolean onBlockDestroyed(int var1, int var2, int var3, int var4, Cause var5) {
      if (var4 > 0 && var5 != Cause.MINING && var5 != Cause.FLUID) {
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

      for (int var5 = -var3; var5 <= var3; var5++) {
         for (int var6 = -var3; var6 <= var3; var6++) {
            Chunk var7 = this.world.chunk(var1 + var5, var2 + var6);
            if (var7 != null) {
               for (int[] var9 : var7.ghosts) {
                  var4.add(new int[]{var7.cx * 16 + var9[0], var9[1], var7.cz * 16 + var9[2], var9[3]});
               }
            }
         }
      }

      return var4;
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
