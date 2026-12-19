package bf.game;

import bf.world.World;
import java.util.ArrayDeque;
import java.util.ArrayList;

public final class Journal {
   private final World world;
   private final ArrayDeque<Journal.Rec> recs = new ArrayDeque<>();
   private static final int MAX_TICKS = 12000;
   public long tick;

   public Journal(World var1) {
      this.world = var1;
   }

   public void advance() {
      this.tick++;

      while (!this.recs.isEmpty() && this.tick - this.recs.peekFirst().tick > 12000L) {
         this.recs.pollFirst();
      }
   }

   public void set(int var1, int var2, int var3, int var4) {
      int var5 = this.world.getBlock(var1, var2, var3);
      if (var5 != -1 && var5 != var4) {
         this.world.setBlock(var1, var2, var3, var4, true);
         Journal.Rec var6 = this.recs.peekLast();
         if (var6 == null || var6.tick != this.tick) {
            var6 = new Journal.Rec(this.tick);
            this.recs.addLast(var6);
         }

         var6.changes.add(new int[]{var1, var2, var3, var5});
      }
   }

   public long oldestTick() {
      return this.recs.isEmpty() ? this.tick : this.recs.peekFirst().tick;
   }

   public int rewindTo(long var1) {
      int var3 = 0;

      while (!this.recs.isEmpty() && this.recs.peekLast().tick >= var1 && this.tick >= var1) {
         Journal.Rec var4 = this.recs.pollLast();

         for (int var5 = var4.changes.size() - 1; var5 >= 0; var5--) {
            int[] var6 = var4.changes.get(var5);
            this.world.setBlock(var6[0], var6[1], var6[2], var6[3], true);
            var3++;
         }

         this.tick = var4.tick - 1L;
         if (this.tick < var1) {
            break;
         }
      }

      if (this.tick < var1) {
         this.tick = var1;
      }

      return var3;
   }

   public void clear() {
      this.recs.clear();
   }

   public int recordedTicks() {
      return this.recs.size();
   }

   private static final class Rec {
      final long tick;
      final ArrayList<int[]> changes = new ArrayList<>();

      Rec(long var1) {
         this.tick = var1;
      }
   }
}
