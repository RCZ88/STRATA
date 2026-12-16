package bf.util;

/** STRATA 1.0 perf: minimal primitive long->int map (open addressing, linear
 *  probing, tombstone removal, grows x2 from 64). Replaces the boxed
 *  HashMap<Long,Integer> on the per-tick turret/tether paths - zero Long/
 *  Integer garbage, zero iterator allocation (iterate via capacity() +
 *  hasSlot(i)/keyAt(i)/valueAt(i)). get() returns 0 on a miss so the old
 *  getOrDefault(key, 0) call sites keep their exact semantics. Not
 *  thread-safe (single sim thread, like the maps it replaces). */
public final class LongIntMap {
   private long[] keys;
   private int[] vals;
   private boolean[] used;
   private boolean[] dead;
   private int cap;
   private int size;
   private int tombs;

   public LongIntMap() {
      this(64);
   }

   public LongIntMap(int var1) {
      this.cap = 64;

      while (this.cap < var1) {
         this.cap <<= 1;
      }

      this.keys = new long[this.cap];
      this.vals = new int[this.cap];
      this.used = new boolean[this.cap];
      this.dead = new boolean[this.cap];
   }

   private static int hash(long var0) {
      long var2 = var0 * -7046029254386353131L;
      var2 ^= var2 >>> 32;
      return (int)(var2 & 2147483647L);
   }

   private int find(long var1) {
      if (this.size == 0 && this.tombs == 0) {
         return -1;
      } else {
         int var3 = hash(var1) % this.cap;
         int var4 = 0;

         while (this.used[var3]) {
            if (!this.dead[var3] && this.keys[var3] == var1) {
               return var3;
            }

            var3 = var3 + 1 == this.cap ? 0 : var3 + 1;
            if (++var4 >= this.cap) {
               return -1;
            }
         }

         return -1;
      }
   }

   public int size() {
      return this.size;
   }

   public boolean contains(long var1) {
      return this.find(var1) >= 0;
   }

   public int get(long var1) {
      return this.getOrDefault(var1, 0);
   }

   public int getOrDefault(long var1, int var3) {
      int var5 = this.find(var1);
      return var5 < 0 ? var3 : this.vals[var5];
   }

   public int put(long var1, int var3) {
      int var5 = this.find(var1);
      if (var5 >= 0) {
         int var6 = this.vals[var5];
         this.vals[var5] = var3;
         return var6;
      } else {
         if ((this.size + this.tombs) * 2 >= this.cap) {
            this.rehash(this.cap * 2);
         }

         int var7 = hash(var1) % this.cap;

         while (this.used[var7] && !this.dead[var7]) {
            var7 = var7 + 1 == this.cap ? 0 : var7 + 1;
         }

         if (this.used[var7]) {
            this.tombs--;
         }

         this.used[var7] = true;
         this.dead[var7] = false;
         this.keys[var7] = var1;
         this.vals[var7] = var3;
         this.size++;
         return 0;
      }
   }

   public int remove(long var1) {
      int var3 = this.find(var1);
      if (var3 < 0) {
         return 0;
      } else {
         int var4 = this.vals[var3];
         this.dead[var3] = true;
         this.size--;
         this.tombs++;
         if (this.tombs * 4 >= this.cap) {
            this.rehash(this.cap);
         } else if (this.size * 8 <= this.cap && this.cap > 64) {
            this.rehash(Math.max(64, this.cap / 2));
         }

         return var4;
      }
   }

   public void clear() {
      java.util.Arrays.fill(this.used, false);
      java.util.Arrays.fill(this.dead, false);
      this.size = 0;
      this.tombs = 0;
   }

   private void rehash(int var1) {
      long[] var5x = this.keys;
      int[] var6 = this.vals;
      boolean[] var7 = this.used;
      boolean[] var8 = this.dead;
      this.cap = var1;
      this.keys = new long[var1];
      this.vals = new int[var1];
      this.used = new boolean[var1];
      this.dead = new boolean[var1];
      this.size = 0;
      this.tombs = 0;

      for (int var9 = 0; var9 < var7.length; var9++) {
         if (var7[var9] && !var8[var9]) {
            this.put(var5x[var9], var6[var9]);
         }
      }
   }

   /** iteration API (allocation-free): for (int i = 0; i < m.capacity(); i++) if (m.hasSlot(i)) ... */
   public int capacity() {
      return this.cap;
   }

   public boolean hasSlot(int var1) {
      return var1 >= 0 && var1 < this.cap && this.used[var1] && !this.dead[var1];
   }

   public long keyAt(int var1) {
      return this.keys[var1];
   }

   public int valueAt(int var1) {
      return this.vals[var1];
   }
}
