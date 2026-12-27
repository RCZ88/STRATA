package bf.util;

/** Minimal unboxed open-addressed long set (linear probing, tombstone
 * deletion). Used for small hot membership checks where boxing a HashSet<Long>
 * would churn. Not thread-safe. */
public final class LongOpenHashSet {
   private static final long EMPTY = Long.MIN_VALUE;
   private long[] keys = new long[16];
   private byte[] state = new byte[16];
   private boolean hasEmpty;
   private int count;
   private int tombs;

   /** Returns slot index if found; otherwise ~insertSlot. */
   private static int find(long[] var0, byte[] var1, long var2) {
      int var4 = (int)((var2 ^ var2 >>> 32) & var0.length - 1);
      int var5 = var4;
      int var6 = -1;

      while (true) {
         byte var7 = var1[var5];
         if (var7 == 0) {
            return var6 >= 0 ? ~var6 : ~var5;
         }

         if (var7 == 1 && var0[var5] == var2) {
            return var5;
         }

         if (var7 == 2 && var6 < 0) {
            var6 = var5;
         }

         var5 = var5 + 1 & var0.length - 1;
      }
   }

   private void rehash() {
      long[] var1 = new long[this.keys.length * 2];
      byte[] var2 = new byte[this.keys.length * 2];

      for (int var3 = 0; var3 < this.keys.length; var3++) {
         if (this.state[var3] == 1) {
            int var4 = find(var1, var2, this.keys[var3]);
            if (var4 < 0) {
               var4 = ~var4;
            }

            var1[var4] = this.keys[var3];
            var2[var4] = 1;
         }
      }

      this.keys = var1;
      this.state = var2;
      this.tombs = 0;
   }

   public boolean contains(long var1) {
      if (var1 == EMPTY) {
         return this.hasEmpty;
      } else {
         int var3 = find(this.keys, this.state, var1);
         return var3 >= 0;
      }
   }

   public boolean add(long var1) {
      if (var1 == EMPTY) {
         if (this.hasEmpty) {
            return false;
         } else {
            this.hasEmpty = true;
            this.count++;
            return true;
         }
      } else {
         int var3 = find(this.keys, this.state, var1);
         if (var3 >= 0) {
            return false;
         } else {
            var3 = ~var3;
            if (this.state[var3] == 2) {
               this.tombs--;
            }

            this.state[var3] = 1;
            this.keys[var3] = var1;
            this.count++;
            if (this.count + this.tombs > this.keys.length * 3 / 4) {
               this.rehash();
            }

            return true;
         }
      }
   }

   public boolean remove(long var1) {
      if (var1 == EMPTY) {
         if (!this.hasEmpty) {
            return false;
         } else {
            this.hasEmpty = false;
            this.count--;
            return true;
         }
      } else {
         int var3 = find(this.keys, this.state, var1);
         if (var3 < 0) {
            return false;
         } else {
            this.state[var3] = 2;
            this.count--;
            this.tombs++;
            return true;
         }
      }
   }

   public int size() {
      return this.count;
   }

   /** R38: snapshot of the live keys in insertion-independent order (bulk
    * flush helpers - World.addAllVoxelDirty, the FluidSystem tick batch). */
   public long[] toArray() {
      long[] var1 = new long[this.count];
      if (this.hasEmpty) {
         var1[0] = EMPTY;
      }

      int var2 = this.hasEmpty ? 1 : 0;
      for (int var3 = 0; var3 < this.keys.length && var2 < var1.length; var3++) {
         if (this.state[var3] == 1) {
            var1[var2++] = this.keys[var3];
         }
      }

      return var1;
   }

   public boolean isEmpty() {
      return this.count == 0;
   }

   public void clear() {
      java.util.Arrays.fill(this.state, (byte)0);
      this.hasEmpty = false;
      this.count = 0;
      this.tombs = 0;
   }
}
